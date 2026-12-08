package com.example.vpn

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RelayProtocol(val label: String) {
    HTTP("HTTPS"),
    SOCKS5("SOCKS5"),
    SOCKS4("SOCKS4")
}

data class ProxyRelayEndpoint(
    val host: String,
    val port: Int,
    val protocol: RelayProtocol = RelayProtocol.HTTP,
    val exitIp: String = "",
    val countryCode: String = ""
) {
    val displayLabel: String
        get() = buildString {
            if (exitIp.isNotBlank()) {
                append(exitIp)
                append(" · ")
            }
            append("$host:$port")
            append(" (${protocol.label})")
        }
}

/**
 * Lightweight local HTTP / HTTPS CONNECT proxy running on 127.0.0.1.
 * Forwards traffic upstream across HTTP CONNECT, SOCKS5 (RFC 1928), and SOCKS4a exit relays
 * with instant failover across all active endpoints.
 */
class LocalVpnProxyServer(
    private val protectSocket: (Socket) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val upstreamEndpoints = CopyOnWriteArrayList<ProxyRelayEndpoint>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    val localPort: Int
        get() = serverSocket?.localPort ?: 0

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    fun startOrUpdate(relays: List<Pair<String, Int>>): Int {
        return startOrUpdateEndpoints(
            relays.map { (host, port) -> ProxyRelayEndpoint(host, port, RelayProtocol.HTTP) }
        )
    }

    fun startOrUpdateEndpoints(relays: List<ProxyRelayEndpoint>): Int {
        upstreamEndpoints.clear()
        upstreamEndpoints.addAll(
            relays
                .filter { it.host.isNotBlank() && it.port in 1..65535 }
                .distinctBy { "${it.protocol.name}:${it.host}:${it.port}" }
        )

        val existing = serverSocket
        if (existing != null && !existing.isClosed) {
            return existing.localPort
        }

        val boundSocket = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        serverSocket = boundSocket
        acceptJob?.cancel()
        acceptJob = scope.launch {
            while (isActive && !boundSocket.isClosed) {
                try {
                    val client = boundSocket.accept()
                    launch { handleClient(client) }
                } catch (_: Exception) {
                    if (boundSocket.isClosed) break
                }
            }
        }
        return boundSocket.localPort
    }

    fun stop() {
        upstreamEndpoints.clear()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(client: Socket) {
        client.use { localSocket ->
            runCatching { localSocket.soTimeout = 20_000 }
            val relays = upstreamEndpoints.toList()
            if (relays.isEmpty()) {
                sendError(localSocket.getOutputStream(), 502, "No active VPN exit relay")
                return
            }

            val clientIn = localSocket.getInputStream()
            val headerBlock = readHeaderBlock(clientIn) ?: return
            val headerText = headerBlock.headerBytes.toString(Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
            if (lines.isEmpty()) return

            val requestLine = lines.first()
            val parts = requestLine.split(' ', limit = 3)
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val target = parts[1]

            if (method == "CONNECT") {
                handleHttpsConnect(
                    clientSocket = localSocket,
                    clientIn = clientIn,
                    target = target,
                    trailingBytes = headerBlock.trailingBytes,
                    relays = relays
                )
            } else {
                handleHttpForward(
                    clientSocket = localSocket,
                    clientIn = clientIn,
                    requestLine = requestLine,
                    headerLines = lines.drop(1),
                    trailingBytes = headerBlock.trailingBytes,
                    relays = relays
                )
            }
        }
    }

    private fun handleHttpsConnect(
        clientSocket: Socket,
        clientIn: InputStream,
        target: String,
        trailingBytes: ByteArray,
        relays: List<ProxyRelayEndpoint>
    ) {
        val (targetHost, targetPort) = parseTargetHostPort(target, defaultPort = 443)
        if (targetHost.isBlank()) {
            sendError(clientSocket.getOutputStream(), 400, "Invalid CONNECT target")
            return
        }

        var established: TunnelConnection? = null
        for (endpoint in relays) {
            established = openTunnelThroughRelay(
                endpoint = endpoint,
                targetHost = targetHost,
                targetPort = targetPort,
                protectSocket = protectSocket
            )
            if (established != null) break
        }

        val upstream = established
        if (upstream == null) {
            runCatching {
                sendError(clientSocket.getOutputStream(), 502, "Country exit relay unreachable")
            }
            return
        }

        upstream.socket.use { remote ->
            runCatching {
                clientSocket.soTimeout = 30_000
                remote.soTimeout = 30_000
                val clientOut = clientSocket.getOutputStream()
                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                if (upstream.trailingBytes.isNotEmpty()) {
                    clientOut.write(upstream.trailingBytes)
                }
                clientOut.flush()

                val remoteOut = remote.getOutputStream()
                if (trailingBytes.isNotEmpty()) {
                    remoteOut.write(trailingBytes)
                    remoteOut.flush()
                }

                pumpBidirectional(clientIn, clientOut, remote.getInputStream(), remoteOut)
            }
        }
    }

    private fun handleHttpForward(
        clientSocket: Socket,
        clientIn: InputStream,
        requestLine: String,
        headerLines: List<String>,
        trailingBytes: ByteArray,
        relays: List<ProxyRelayEndpoint>
    ) {
        val parts = requestLine.split(' ', limit = 3)
        val method = parts[0]
        val rawUrl = parts[1]
        val version = parts.getOrNull(2) ?: "HTTP/1.1"
        val hostHeader = headerLines.firstOrNull {
            it.startsWith("Host:", ignoreCase = true)
        }?.substringAfter(':')?.trim().orEmpty()

        val absoluteTarget = if (rawUrl.startsWith("http://", ignoreCase = true) ||
            rawUrl.startsWith("https://", ignoreCase = true)
        ) {
            rawUrl
        } else if (hostHeader.isNotBlank()) {
            "http://$hostHeader$rawUrl"
        } else {
            rawUrl
        }

        val parsedUri = runCatching { URI(absoluteTarget) }.getOrNull()
        val destHost = parsedUri?.host?.takeIf { it.isNotBlank() }
            ?: hostHeader.substringBefore(':').trim()
        val destPort = parsedUri?.port?.takeIf { it in 1..65535 } ?: 80
        val pathWithQuery = buildString {
            append(parsedUri?.rawPath?.ifBlank { "/" } ?: "/")
            if (!parsedUri?.rawQuery.isNullOrBlank()) {
                append('?')
                append(parsedUri?.rawQuery)
            }
        }

        val sanitizedHeaders = headerLines.filterNot {
            it.startsWith("Proxy-Connection:", ignoreCase = true)
        }

        var connectedSocket: Socket? = null
        var headerBytesToSend: ByteArray? = null
        var prebufferedFromUpstream = ByteArray(0)

        for (endpoint in relays) {
            if (endpoint.protocol == RelayProtocol.HTTP) {
                val candidate = Socket()
                try {
                    protectSocket(candidate)
                    candidate.soTimeout = 15_000
                    candidate.connect(InetSocketAddress(endpoint.host, endpoint.port), 4_000)
                    connectedSocket = candidate
                    headerBytesToSend = buildString {
                        append("$method $absoluteTarget $version\r\n")
                        sanitizedHeaders.forEach { append(it).append("\r\n") }
                        append("Connection: close\r\n\r\n")
                    }.toByteArray(Charsets.ISO_8859_1)
                    break
                } catch (_: Exception) {
                    runCatching { candidate.close() }
                }
            } else if (destHost.isNotBlank()) {
                val tunnel = openTunnelThroughRelay(
                    endpoint = endpoint,
                    targetHost = destHost,
                    targetPort = destPort,
                    protectSocket = protectSocket
                )
                if (tunnel != null) {
                    connectedSocket = tunnel.socket
                    prebufferedFromUpstream = tunnel.trailingBytes
                    headerBytesToSend = buildString {
                        append("$method $pathWithQuery $version\r\n")
                        if (sanitizedHeaders.none { it.startsWith("Host:", ignoreCase = true) }) {
                            append("Host: $destHost\r\n")
                        }
                        sanitizedHeaders.forEach { append(it).append("\r\n") }
                        append("Connection: close\r\n\r\n")
                    }.toByteArray(Charsets.ISO_8859_1)
                    break
                }
            }
        }

        val upstream = connectedSocket
        val requestBytes = headerBytesToSend
        if (upstream == null || requestBytes == null) {
            runCatching {
                sendError(clientSocket.getOutputStream(), 502, "Country exit relay unreachable")
            }
            return
        }

        upstream.use { remote ->
            runCatching {
                val clientOut = clientSocket.getOutputStream()
                if (prebufferedFromUpstream.isNotEmpty()) {
                    clientOut.write(prebufferedFromUpstream)
                    clientOut.flush()
                }
                val remoteOut = remote.getOutputStream()
                remoteOut.write(requestBytes)
                if (trailingBytes.isNotEmpty()) {
                    remoteOut.write(trailingBytes)
                }
                remoteOut.flush()
                pumpBidirectional(
                    clientIn = clientIn,
                    clientOut = clientOut,
                    remoteIn = remote.getInputStream(),
                    remoteOut = remoteOut
                )
            }
        }
    }

    private fun parseTargetHostPort(target: String, defaultPort: Int): Pair<String, Int> {
        val clean = target.trim()
        val lastColon = clean.lastIndexOf(':')
        return if (lastColon > 0 && clean.indexOf(']') < lastColon) {
            val host = clean.substring(0, lastColon).removePrefix("[").removeSuffix("]")
            val port = clean.substring(lastColon + 1).toIntOrNull() ?: defaultPort
            host to port
        } else {
            clean to defaultPort
        }
    }

    private fun pumpBidirectional(
        clientIn: InputStream,
        clientOut: OutputStream,
        remoteIn: InputStream,
        remoteOut: OutputStream
    ) {
        val uploadThread = Thread {
            copyStream(clientIn, remoteOut)
        }.apply {
            isDaemon = true
            start()
        }
        copyStream(remoteIn, clientOut)
        runCatching { uploadThread.join(1_500L) }
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        try {
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                output.flush()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val MAX_HEADER_BYTES = 64 * 1024

        data class TunnelConnection(
            val socket: Socket,
            val trailingBytes: ByteArray = ByteArray(0)
        )

        private data class HeaderBlock(
            val headerBytes: ByteArray,
            val trailingBytes: ByteArray
        )

        fun openTunnelThroughRelay(
            endpoint: ProxyRelayEndpoint,
            targetHost: String,
            targetPort: Int,
            protectSocket: (Socket) -> Unit = {}
        ): TunnelConnection? {
            val socket = Socket()
            return try {
                protectSocket(socket)
                socket.tcpNoDelay = true
                socket.soTimeout = 7_500
                socket.connect(InetSocketAddress(endpoint.host, endpoint.port), 3_800)

                val ok = when (endpoint.protocol) {
                    RelayProtocol.HTTP -> {
                        val connectReq =
                            "CONNECT $targetHost:$targetPort HTTP/1.1\r\nHost: $targetHost:$targetPort\r\nProxy-Connection: Keep-Alive\r\n\r\n"
                                .toByteArray(Charsets.ISO_8859_1)
                        val out = socket.getOutputStream()
                        out.write(connectReq)
                        out.flush()
                        val reply = readHeaderBlock(socket.getInputStream())
                        val statusLine = reply?.headerBytes
                            ?.toString(Charsets.ISO_8859_1)
                            ?.lineSequence()
                            ?.firstOrNull()
                            .orEmpty()
                        val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                        if (code in 200..299) {
                            return TunnelConnection(socket, reply?.trailingBytes ?: ByteArray(0))
                        }
                        false
                    }
                    RelayProtocol.SOCKS5 -> performSocks5Connect(socket, targetHost, targetPort)
                    RelayProtocol.SOCKS4 -> performSocks4Connect(socket, targetHost, targetPort)
                }

                if (ok) {
                    TunnelConnection(socket)
                } else {
                    runCatching { socket.close() }
                    null
                }
            } catch (_: Exception) {
                runCatching { socket.close() }
                null
            }
        }

        private fun performSocks5Connect(socket: Socket, host: String, port: Int): Boolean {
            val out = socket.getOutputStream()
            val input = socket.getInputStream()

            // Greeting: VER=5, NMETHODS=1, METHOD=NO AUTH (0x00)
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()

            val greeting = readExactBytes(input, 2) ?: return false
            if (greeting[0] != 0x05.toByte() || greeting[1] != 0x00.toByte()) {
                return false
            }

            val hostBytes = host.toByteArray(Charsets.UTF_8)
            val ipv4 = runCatching {
                InetAddress.getByName(host) as? Inet4Address
            }.getOrNull()?.takeIf {
                // Only use literal IPv4 header when caller supplied an IPv4 string, else send domain ATYP=0x03
                host.count { ch -> ch == '.' } == 3 && host.all { ch -> ch.isDigit() || ch == '.' }
            }

            val req = ByteArrayOutputStream(32)
            req.write(0x05) // VER
            req.write(0x01) // CMD = CONNECT
            req.write(0x00) // RSV
            if (ipv4 != null) {
                req.write(0x01) // ATYP = IPv4
                req.write(ipv4.address)
            } else {
                if (hostBytes.size > 255) return false
                req.write(0x03) // ATYP = DOMAINNAME
                req.write(hostBytes.size)
                req.write(hostBytes)
            }
            req.write((port ushr 8) and 0xFF)
            req.write(port and 0xFF)
            out.write(req.toByteArray())
            out.flush()

            val head = readExactBytes(input, 4) ?: return false
            if (head[0] != 0x05.toByte() || head[1] != 0x00.toByte()) {
                return false
            }

            // Drain BND.ADDR + BND.PORT
            when (head[3].toInt() and 0xFF) {
                0x01 -> readExactBytes(input, 4 + 2) ?: return false
                0x04 -> readExactBytes(input, 16 + 2) ?: return false
                0x03 -> {
                    val lenByte = readExactBytes(input, 1)?.get(0)?.toInt()?.and(0xFF) ?: return false
                    readExactBytes(input, lenByte + 2) ?: return false
                }
                else -> return false
            }
            return true
        }

        private fun performSocks4Connect(socket: Socket, host: String, port: Int): Boolean {
            val out = socket.getOutputStream()
            val input = socket.getInputStream()

            val literalIpv4 = if (host.count { ch -> ch == '.' } == 3 && host.all { ch -> ch.isDigit() || ch == '.' }) {
                runCatching { InetAddress.getByName(host) as? Inet4Address }.getOrNull()?.address
            } else null

            val req = ByteArrayOutputStream(64)
            req.write(0x04) // VN
            req.write(0x01) // CD = CONNECT
            req.write((port ushr 8) and 0xFF)
            req.write(port and 0xFF)
            if (literalIpv4 != null) {
                req.write(literalIpv4)
                req.write(0x00) // USERID = ""
            } else {
                // SOCKS4a: DSTIP = 0.0.0.1, followed by null-terminated hostname
                req.write(byteArrayOf(0x00, 0x00, 0x00, 0x01))
                req.write(0x00) // USERID = ""
                req.write(host.toByteArray(Charsets.UTF_8))
                req.write(0x00)
            }
            out.write(req.toByteArray())
            out.flush()

            val reply = readExactBytes(input, 8) ?: return false
            return reply[1] == 0x5A.toByte()
        }

        private fun readExactBytes(input: InputStream, count: Int): ByteArray? {
            val buf = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(buf, offset, count - offset)
                if (read <= 0) return null
                offset += read
            }
            return buf
        }

        private fun readHeaderBlock(input: InputStream): HeaderBlock? {
            val out = ByteArrayOutputStream(1024)
            val buf = ByteArray(1024)
            var total = 0
            while (total < MAX_HEADER_BYTES) {
                val read = input.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                total += read
                val current = out.toByteArray()
                val sepIdx = findHeaderEnd(current)
                if (sepIdx >= 0) {
                    val bodyStart = sepIdx + 4
                    return HeaderBlock(
                        headerBytes = current.copyOfRange(0, sepIdx),
                        trailingBytes = if (bodyStart < current.size) {
                            current.copyOfRange(bodyStart, current.size)
                        } else {
                            ByteArray(0)
                        }
                    )
                }
            }
            val raw = out.toByteArray()
            return if (raw.isEmpty()) null else HeaderBlock(raw, ByteArray(0))
        }

        private fun findHeaderEnd(bytes: ByteArray): Int {
            for (i in 0..bytes.size - 4) {
                if (bytes[i] == 13.toByte() &&
                    bytes[i + 1] == 10.toByte() &&
                    bytes[i + 2] == 13.toByte() &&
                    bytes[i + 3] == 10.toByte()
                ) {
                    return i
                }
            }
            return -1
        }

        private fun sendError(output: OutputStream, code: Int, message: String) {
            runCatching {
                val body = message.toByteArray(Charsets.UTF_8)
                val resp = "HTTP/1.1 $code $message\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    .toByteArray(Charsets.ISO_8859_1)
                output.write(resp)
                output.write(body)
                output.flush()
            }
        }
    }
}
