package com.example.vpn

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight local HTTP / HTTPS CONNECT proxy running on 127.0.0.1.
 * Automatically forwards browser, IP-check, and download traffic through
 * verified country exit relays with instant failover across backup relays.
 */
class LocalVpnProxyServer(
    private val protectSocket: (Socket) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val upstreamRelays = CopyOnWriteArrayList<Pair<String, Int>>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    val localPort: Int
        get() = serverSocket?.localPort ?: 0

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    fun startOrUpdate(relays: List<Pair<String, Int>>): Int {
        upstreamRelays.clear()
        upstreamRelays.addAll(relays.distinct().filter { it.first.isNotBlank() && it.second in 1..65535 })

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
        upstreamRelays.clear()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(client: Socket) {
        client.use { localSocket ->
            runCatching { localSocket.soTimeout = 20_000 }
            val relays = upstreamRelays.toList()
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
        relays: List<Pair<String, Int>>
    ) {
        val hostPort = target.trim()
        val connectHeader = "CONNECT $hostPort HTTP/1.1\r\nHost: $hostPort\r\nProxy-Connection: Keep-Alive\r\n\r\n"
            .toByteArray(Charsets.ISO_8859_1)

        var connectedUpstream: Socket? = null
        var upstreamTrailing = ByteArray(0)

        for ((relayHost, relayPort) in relays) {
            val candidate = Socket()
            try {
                protectSocket(candidate)
                candidate.soTimeout = 12_000
                candidate.connect(InetSocketAddress(relayHost, relayPort), 4_000)
                val upOut = candidate.getOutputStream()
                upOut.write(connectHeader)
                upOut.flush()

                val upIn = candidate.getInputStream()
                val reply = readHeaderBlock(upIn)
                val statusLine = reply?.headerBytes
                    ?.toString(Charsets.ISO_8859_1)
                    ?.lineSequence()
                    ?.firstOrNull()
                    .orEmpty()
                val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
                if (statusCode in 200..299) {
                    connectedUpstream = candidate
                    upstreamTrailing = reply?.trailingBytes ?: ByteArray(0)
                    break
                } else {
                    runCatching { candidate.close() }
                }
            } catch (_: Exception) {
                runCatching { candidate.close() }
            }
        }

        val upstream = connectedUpstream
        if (upstream == null) {
            runCatching {
                sendError(clientSocket.getOutputStream(), 502, "Country exit relay unreachable")
            }
            return
        }

        upstream.use { remote ->
            runCatching {
                clientSocket.soTimeout = 30_000
                remote.soTimeout = 30_000
                val clientOut = clientSocket.getOutputStream()
                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                if (upstreamTrailing.isNotEmpty()) {
                    clientOut.write(upstreamTrailing)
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
        relays: List<Pair<String, Int>>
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

        val sanitizedHeaders = headerLines.filterNot {
            it.startsWith("Proxy-Connection:", ignoreCase = true)
        }
        val rebuiltHeader = buildString {
            append("$method $absoluteTarget $version\r\n")
            sanitizedHeaders.forEach { append(it).append("\r\n") }
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.ISO_8859_1)

        var connectedUpstream: Socket? = null
        for ((relayHost, relayPort) in relays) {
            val candidate = Socket()
            try {
                protectSocket(candidate)
                candidate.soTimeout = 15_000
                candidate.connect(InetSocketAddress(relayHost, relayPort), 4_000)
                connectedUpstream = candidate
                break
            } catch (_: Exception) {
                runCatching { candidate.close() }
            }
        }

        val upstream = connectedUpstream
        if (upstream == null) {
            runCatching {
                sendError(clientSocket.getOutputStream(), 502, "Country exit relay unreachable")
            }
            return
        }

        upstream.use { remote ->
            runCatching {
                val remoteOut = remote.getOutputStream()
                remoteOut.write(rebuiltHeader)
                if (trailingBytes.isNotEmpty()) {
                    remoteOut.write(trailingBytes)
                }
                remoteOut.flush()
                pumpBidirectional(
                    clientIn = clientIn,
                    clientOut = clientSocket.getOutputStream(),
                    remoteIn = remote.getInputStream(),
                    remoteOut = remoteOut
                )
            }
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

    private data class HeaderBlock(
        val headerBytes: ByteArray,
        val trailingBytes: ByteArray
    )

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

    companion object {
        private const val TAG = "LocalVpnProxyServer"
        private const val MAX_HEADER_BYTES = 64 * 1024
    }
}
