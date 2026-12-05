package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.model.NetworkSpeedTestState
import com.example.model.SpeedTestHistoryEntry
import com.example.model.SpeedTestPhase
import com.example.vpn.VpnManager
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object NetworkSpeedTestEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeTestJob: Job? = null

    private val _state = MutableStateFlow(NetworkSpeedTestState())
    val state: StateFlow<NetworkSpeedTestState> = _state.asStateFlow()

    private val downloadEndpoints = listOf(
        "https://speed.cloudflare.com/__down?bytes=25000000" to "Cloudflare Edge Anycast",
        "https://proof.ovh.net/files/10Mb.dat" to "OVH Europe Edge",
        "https://ash-speed.hetzner.com/10MB.bin" to "Hetzner US East"
    )

    private val uploadEndpoints = listOf(
        "https://speed.cloudflare.com/__up",
        "https://httpbin.org/post"
    )

    fun refreshNetworkInfo(context: Context) {
        val label = detectNetworkTypeLabel(context)
        _state.update { it.copy(networkTypeLabel = label) }
    }

    fun startTest(context: Context) {
        val appContext = context.applicationContext
        activeTestJob?.cancel()

        val networkLabel = detectNetworkTypeLabel(appContext)
        if (networkLabel == "Offline") {
            _state.update {
                it.copy(
                    phase = SpeedTestPhase.ERROR,
                    progress = 0f,
                    liveSpeedMbps = 0.0,
                    networkTypeLabel = "Offline",
                    errorMessage = "No active internet connection. Connect to Wi-Fi or mobile data and try again."
                )
            }
            return
        }

        _state.update {
            it.copy(
                phase = SpeedTestPhase.PING,
                progress = 0.02f,
                liveSpeedMbps = 0.0,
                pingMs = null,
                jitterMs = null,
                packetLossPercent = 0,
                downloadMbps = null,
                uploadMbps = null,
                bytesTransferredMb = 0.0,
                networkTypeLabel = networkLabel,
                serverLabel = "Auto · Cloudflare Edge",
                downloadSamplesMbps = emptyList(),
                uploadSamplesMbps = emptyList(),
                errorMessage = null
            )
        }

        activeTestJob = engineScope.launch {
            try {
                val proxy = VpnManager.activeHttpProxy()
                val pingResult = measurePingAndJitter(proxy)
                if (pingResult.pingMs == null) {
                    _state.update {
                        it.copy(
                            phase = SpeedTestPhase.ERROR,
                            progress = 0f,
                            liveSpeedMbps = 0.0,
                            packetLossPercent = 100,
                            errorMessage = "Unable to reach test server. Check your internet connection or VPN relay."
                        )
                    }
                    return@launch
                }

                _state.update {
                    it.copy(
                        pingMs = pingResult.pingMs,
                        jitterMs = pingResult.jitterMs,
                        packetLossPercent = pingResult.packetLossPercent,
                        phase = SpeedTestPhase.DOWNLOAD,
                        progress = 0.14f,
                        liveSpeedMbps = 0.0
                    )
                }

                val downloadResult = measureDownloadMbps(proxy)
                if (downloadResult.finalMbps <= 0.0) {
                    _state.update {
                        it.copy(
                            phase = SpeedTestPhase.ERROR,
                            progress = 0f,
                            liveSpeedMbps = 0.0,
                            errorMessage = "Download test received no data from the speed server."
                        )
                    }
                    return@launch
                }

                _state.update {
                    it.copy(
                        downloadMbps = downloadResult.finalMbps,
                        serverLabel = downloadResult.serverLabel,
                        phase = SpeedTestPhase.UPLOAD,
                        progress = 0.58f,
                        liveSpeedMbps = 0.0
                    )
                }

                val uploadMbps = measureUploadMbps(proxy)
                val timestamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                val completedEntry = SpeedTestHistoryEntry(
                    id = UUID.randomUUID().toString().take(8),
                    networkLabel = networkLabel,
                    pingMs = pingResult.pingMs,
                    jitterMs = pingResult.jitterMs,
                    downloadMbps = downloadResult.finalMbps,
                    uploadMbps = uploadMbps,
                    timestampLabel = timestamp
                )

                _state.update { current ->
                    current.copy(
                        phase = SpeedTestPhase.COMPLETED,
                        progress = 1f,
                        liveSpeedMbps = downloadResult.finalMbps,
                        downloadMbps = downloadResult.finalMbps,
                        uploadMbps = uploadMbps,
                        history = (listOf(completedEntry) + current.history).take(6)
                    )
                }
            } catch (_: CancellationException) {
                _state.update {
                    it.copy(
                        phase = SpeedTestPhase.IDLE,
                        progress = 0f,
                        liveSpeedMbps = 0.0
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        phase = SpeedTestPhase.ERROR,
                        progress = 0f,
                        liveSpeedMbps = 0.0,
                        errorMessage = e.localizedMessage ?: "Network speed test failed."
                    )
                }
            }
        }
    }

    fun stopTest() {
        activeTestJob?.cancel()
        activeTestJob = null
        _state.update {
            it.copy(
                phase = SpeedTestPhase.IDLE,
                progress = 0f,
                liveSpeedMbps = 0.0
            )
        }
    }

    private data class PingStats(
        val pingMs: Int?,
        val jitterMs: Int,
        val packetLossPercent: Int
    )

    private suspend fun measurePingAndJitter(proxy: Proxy?): PingStats = coroutineScope {
        val samples = mutableListOf<Int>()
        var failures = 0
        val probeCount = 6

        // Warm up DNS/route once without counting TLS cold handshake
        runCatching {
            if (proxy == null) {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("1.1.1.1", 443), 2_000)
                }
            } else {
                probeHttpLatency("https://speed.cloudflare.com/__down?bytes=0", proxy)
            }
        }

        for (idx in 0 until probeCount) {
            if (!isActive) throw CancellationException("Cancelled")
            val rtt = if (proxy == null) {
                probeTcpLatency("1.1.1.1", 443) ?: probeTcpLatency("8.8.8.8", 443)
            } else {
                probeHttpLatency("https://speed.cloudflare.com/__down?bytes=0", proxy)
                    ?: probeHttpLatency("https://www.google.com/generate_204", proxy)
            }
            if (rtt != null) {
                samples.add(rtt)
                _state.update {
                    it.copy(
                        pingMs = samples.minOrNull(),
                        progress = 0.02f + ((idx + 1).toFloat() / probeCount) * 0.10f
                    )
                }
            } else {
                failures++
            }
            delay(65L)
        }

        if (samples.isEmpty()) {
            return@coroutineScope PingStats(null, 0, 100)
        }

        val sorted = samples.sorted()
        val medianPing = sorted[sorted.size / 2]
        val jitter = if (samples.size >= 2) {
            val diffs = (1 until samples.size).map { i -> abs(samples[i] - samples[i - 1]) }
            (diffs.sum().toDouble() / diffs.size).toInt().coerceAtLeast(1)
        } else {
            1
        }
        val lossPct = ((failures * 100.0) / probeCount).toInt().coerceIn(0, 100)
        PingStats(medianPing, jitter, lossPct)
    }

    private fun probeTcpLatency(host: String, port: Int): Int? {
        return try {
            val startNs = System.nanoTime()
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, port), 2_200)
            }
            val ms = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            ms
        } catch (_: Exception) {
            null
        }
    }

    private fun probeHttpLatency(url: String, proxy: Proxy): Int? {
        var conn: HttpURLConnection? = null
        return try {
            val startNs = System.nanoTime()
            conn = (URL(url).openConnection(proxy) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_500
                readTimeout = 2_500
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "VeltoBrowser-SpeedTest/1.0")
            }
            val code = conn.responseCode
            conn.inputStream?.use { it.readBytes() }
            if (code in 200..399) {
                ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private data class DownloadOutcome(
        val finalMbps: Double,
        val serverLabel: String
    )

    private suspend fun measureDownloadMbps(proxy: Proxy?): DownloadOutcome = coroutineScope {
        for ((endpointUrl, serverName) in downloadEndpoints) {
            val outcome = runDownloadPass(endpointUrl, serverName, proxy)
            if (outcome.finalMbps > 0.0) {
                return@coroutineScope outcome
            }
        }
        DownloadOutcome(0.0, "Auto · Cloudflare Edge")
    }

    private suspend fun runDownloadPass(
        endpointUrl: String,
        serverLabel: String,
        proxy: Proxy?
    ): DownloadOutcome = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val stopSignal = AtomicBoolean(false)
        val startNs = System.nanoTime()
        val durationMs = 6_500L
        val warmUpMs = 700L
        var steadyStartNs = 0L
        var steadyStartBytes = 0L
        val samples = mutableListOf<Double>()

        val workerJobs = (0 until 3).map { workerIdx ->
            async(Dispatchers.IO) {
                val buffer = ByteArray(32 * 1024)
                while (isActive && !stopSignal.get()) {
                    var conn: HttpURLConnection? = null
                    try {
                        val cacheBust = if ('?' in endpointUrl) "&cb=${System.nanoTime()}_$workerIdx"
                        else "?cb=${System.nanoTime()}_$workerIdx"
                        val url = URL(endpointUrl + cacheBust)
                        conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection(Proxy.NO_PROXY)) as HttpURLConnection
                        conn.requestMethod = "GET"
                        conn.connectTimeout = 4_500
                        conn.readTimeout = 5_000
                        conn.useCaches = false
                        conn.setRequestProperty("Cache-Control", "no-store")
                        conn.setRequestProperty("Accept-Encoding", "identity")
                        conn.setRequestProperty("User-Agent", "VeltoBrowser-SpeedTest/1.0")

                        if (conn.responseCode !in 200..299) {
                            break
                        }

                        conn.inputStream.use { input ->
                            while (isActive && !stopSignal.get()) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                totalBytes.addAndGet(read.toLong())
                            }
                        }
                    } catch (_: Exception) {
                        if (totalBytes.get() == 0L) break
                    } finally {
                        runCatching { conn?.disconnect() }
                    }
                }
            }
        }

        var prevTickNs = startNs
        var prevTickBytes = 0L
        while (isActive) {
            delay(140L)
            val nowNs = System.nanoTime()
            val elapsedMs = (nowNs - startNs) / 1_000_000L
            val curBytes = totalBytes.get()

            if (steadyStartNs == 0L && elapsedMs >= warmUpMs && curBytes > 0L) {
                steadyStartNs = nowNs
                steadyStartBytes = curBytes
            }

            val intervalSec = ((nowNs - prevTickNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            val deltaBytes = (curBytes - prevTickBytes).coerceAtLeast(0L)
            val instantMbps = (deltaBytes * 8.0) / intervalSec / 1_000_000.0

            val smoothedMbps = if (samples.isEmpty()) {
                instantMbps
            } else {
                samples.last() * 0.45 + instantMbps * 0.55
            }
            if (curBytes > 0L) {
                samples.add(smoothedMbps)
            }

            prevTickNs = nowNs
            prevTickBytes = curBytes

            val fraction = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)
            _state.update {
                it.copy(
                    liveSpeedMbps = smoothedMbps,
                    progress = 0.14f + fraction * 0.42f,
                    bytesTransferredMb = curBytes / (1024.0 * 1024.0),
                    serverLabel = serverLabel,
                    downloadSamplesMbps = samples.takeLast(45)
                )
            }

            if (elapsedMs >= durationMs || workerJobs.all { it.isCompleted }) {
                break
            }
        }

        stopSignal.set(true)
        workerJobs.forEach { it.cancel() }
        runCatching { workerJobs.awaitAll() }

        val endNs = System.nanoTime()
        val finalBytes = totalBytes.get()
        if (finalBytes <= 0L) {
            return@coroutineScope DownloadOutcome(0.0, serverLabel)
        }

        val finalMbps = if (steadyStartNs > 0L && finalBytes > steadyStartBytes && endNs > steadyStartNs) {
            val sec = (endNs - steadyStartNs) / 1_000_000_000.0
            ((finalBytes - steadyStartBytes) * 8.0) / sec / 1_000_000.0
        } else {
            val sec = ((endNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            (finalBytes * 8.0) / sec / 1_000_000.0
        }

        DownloadOutcome(finalMbps.coerceAtLeast(0.01), serverLabel)
    }

    private suspend fun measureUploadMbps(proxy: Proxy?): Double = coroutineScope {
        for (endpoint in uploadEndpoints) {
            val measured = runUploadPass(endpoint, proxy)
            if (measured > 0.0) {
                return@coroutineScope measured
            }
        }
        0.0
    }

    private suspend fun runUploadPass(endpointUrl: String, proxy: Proxy?): Double = coroutineScope {
        val totalSentBytes = AtomicLong(0L)
        val stopSignal = AtomicBoolean(false)
        val startNs = System.nanoTime()
        val durationMs = 5_800L
        val warmUpMs = 600L
        var steadyStartNs = 0L
        var steadyStartBytes = 0L
        val samples = mutableListOf<Double>()

        // Pre-fill reusable 32KB pattern chunk once
        val chunk = ByteArray(32 * 1024) { idx -> (idx * 31 + 7).toByte() }
        val burstBytes = 512 * 1024 // 512 KB fixed streaming bursts per request

        val workerJobs = (0 until 2).map {
            async(Dispatchers.IO) {
                while (isActive && !stopSignal.get()) {
                    var conn: HttpURLConnection? = null
                    try {
                        val url = URL(endpointUrl)
                        conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection(Proxy.NO_PROXY)) as HttpURLConnection
                        conn.requestMethod = "POST"
                        conn.doOutput = true
                        conn.connectTimeout = 4_500
                        conn.readTimeout = 5_000
                        conn.useCaches = false
                        conn.setFixedLengthStreamingMode(burstBytes)
                        conn.setRequestProperty("Content-Type", "application/octet-stream")
                        conn.setRequestProperty("User-Agent", "VeltoBrowser-SpeedTest/1.0")

                        conn.outputStream.use { out ->
                            var remaining = burstBytes
                            while (remaining > 0 && isActive && !stopSignal.get()) {
                                val toWrite = minOf(chunk.size, remaining)
                                out.write(chunk, 0, toWrite)
                                remaining -= toWrite
                                totalSentBytes.addAndGet(toWrite.toLong())
                            }
                            out.flush()
                        }
                        if (conn.responseCode !in 200..399) {
                            break
                        }
                        conn.inputStream?.use { it.readBytes() }
                    } catch (_: Exception) {
                        if (totalSentBytes.get() == 0L) break
                    } finally {
                        runCatching { conn?.disconnect() }
                    }
                }
            }
        }

        var prevTickNs = startNs
        var prevTickBytes = 0L
        val baseTransferredMb = _state.value.bytesTransferredMb

        while (isActive) {
            delay(140L)
            val nowNs = System.nanoTime()
            val elapsedMs = (nowNs - startNs) / 1_000_000L
            val curBytes = totalSentBytes.get()

            if (steadyStartNs == 0L && elapsedMs >= warmUpMs && curBytes > 0L) {
                steadyStartNs = nowNs
                steadyStartBytes = curBytes
            }

            val intervalSec = ((nowNs - prevTickNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            val deltaBytes = (curBytes - prevTickBytes).coerceAtLeast(0L)
            val instantMbps = (deltaBytes * 8.0) / intervalSec / 1_000_000.0

            val smoothedMbps = if (samples.isEmpty()) {
                instantMbps
            } else {
                samples.last() * 0.45 + instantMbps * 0.55
            }
            if (curBytes > 0L) {
                samples.add(smoothedMbps)
            }

            prevTickNs = nowNs
            prevTickBytes = curBytes

            val fraction = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)
            _state.update {
                it.copy(
                    liveSpeedMbps = smoothedMbps,
                    progress = 0.58f + fraction * 0.40f,
                    bytesTransferredMb = baseTransferredMb + curBytes / (1024.0 * 1024.0),
                    uploadSamplesMbps = samples.takeLast(45)
                )
            }

            if (elapsedMs >= durationMs) {
                break
            }
        }

        stopSignal.set(true)
        workerJobs.forEach { it.cancel() }
        runCatching { workerJobs.awaitAll() }

        val endNs = System.nanoTime()
        val finalBytes = totalSentBytes.get()
        if (finalBytes <= 0L) return@coroutineScope 0.0

        val finalMbps = if (steadyStartNs > 0L && finalBytes > steadyStartBytes && endNs > steadyStartNs) {
            val sec = (endNs - steadyStartNs) / 1_000_000_000.0
            ((finalBytes - steadyStartBytes) * 8.0) / sec / 1_000_000.0
        } else {
            val sec = ((endNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            (finalBytes * 8.0) / sec / 1_000_000.0
        }

        finalMbps.coerceAtLeast(0.01)
    }

    private fun detectNetworkTypeLabel(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Unknown"
        val network = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return "Offline"

        val baseTransport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN Tunnel"
            else -> "Connected"
        }
        return if (VpnManager.isExitProxyActive) "$baseTransport · Velto VPN" else baseTransport
    }

    fun formatMbps(mbps: Double?): String {
        if (mbps == null) return "—"
        return when {
            mbps >= 100.0 -> String.format(Locale.US, "%.0f", mbps)
            mbps >= 10.0 -> String.format(Locale.US, "%.1f", mbps)
            else -> String.format(Locale.US, "%.2f", mbps)
        }
    }

    fun qualityLabel(downloadMbps: Double?, pingMs: Int?): String {
        val dl = downloadMbps ?: return "Tap Start to measure real-time speed"
        val ping = pingMs ?: 99
        return when {
            dl >= 100.0 && ping <= 40 -> "Ultra Fast · 4K Streaming & Low-Ping Gaming"
            dl >= 35.0 && ping <= 80 -> "Fast · Multi-Device HD & Smooth Calls"
            dl >= 10.0 -> "Good · Smooth Browsing & 1080p Video"
            dl >= 3.0 -> "Moderate · Standard Web & 720p Video"
            else -> "Slow · Limited Bandwidth"
        }
    }
}
