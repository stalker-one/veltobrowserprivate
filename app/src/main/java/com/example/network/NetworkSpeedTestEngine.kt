package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.example.model.NetworkSpeedTestState
import com.example.model.SpeedTestHistoryEntry
import com.example.model.SpeedTestPhase
import com.example.vpn.VpnManager
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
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
import org.json.JSONArray
import org.json.JSONObject

object NetworkSpeedTestEngine {

    private val engineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    private var activeTestJob: Job? = null
    private var diagnosticsJob: Job? = null
    private var liveHeartbeatJob: Job? = null
    private val observerCount = AtomicInteger(0)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var observedConnectivityManager: ConnectivityManager? = null
    @Volatile
    private var onTestCompletedCallback: ((SpeedTestHistoryEntry) -> Unit)? = null
    @Volatile
    private var activeHistoryScope: String = "local_device"

    fun setTestCompletedListener(listener: ((SpeedTestHistoryEntry) -> Unit)?) {
        onTestCompletedCallback = listener
    }

    fun attachHistoryScope(context: Context, userId: String) {
        val safeUid = userId.trim().ifBlank { "local_device" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        activeHistoryScope = safeUid
        val localItems = loadHistoryFromPrefs(context.applicationContext, safeUid)
        _state.update { it.copy(history = localItems) }
    }

    fun replaceHistory(items: List<SpeedTestHistoryEntry>) {
        val sorted = items.distinctBy { it.id }
            .sortedByDescending { it.testedAtMs }
            .take(200)
        _state.update { it.copy(history = sorted) }
    }

    fun persistHistoryLocally(context: Context, userId: String, items: List<SpeedTestHistoryEntry>) {
        val safeUid = userId.trim().ifBlank { "local_device" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        saveHistoryToPrefs(context.applicationContext, safeUid, items.take(200))
    }

    fun removeHistoryEntry(context: Context, userId: String, id: String) {
        val safeUid = userId.trim().ifBlank { "local_device" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val updated = _state.value.history.filterNot { it.id == id }
        _state.update { it.copy(history = updated) }
        saveHistoryToPrefs(context.applicationContext, safeUid, updated)
    }

    fun clearAllHistoryLocally(context: Context, userId: String) {
        val safeUid = userId.trim().ifBlank { "local_device" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        _state.update { it.copy(history = emptyList()) }
        saveHistoryToPrefs(context.applicationContext, safeUid, emptyList())
    }

    private fun loadHistoryFromPrefs(appContext: Context, safeUid: String): List<SpeedTestHistoryEntry> {
        return runCatching {
            val prefs = appContext.getSharedPreferences("velto_network_history_$safeUid", Context.MODE_PRIVATE)
            val raw = prefs.getString("entries_json", null) ?: return emptyList()
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                SpeedTestHistoryEntry(
                    id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                    networkLabel = obj.optString("networkLabel", "Network"),
                    pingMs = obj.optInt("pingMs", 0),
                    jitterMs = obj.optInt("jitterMs", 0),
                    downloadMbps = obj.optDouble("downloadMbps", 0.0),
                    uploadMbps = obj.optDouble("uploadMbps", 0.0),
                    timestampLabel = obj.optString("timestampLabel", ""),
                    dateKey = obj.optString("dateKey", ""),
                    dateLabel = obj.optString("dateLabel", ""),
                    testedAtMs = obj.optLong("testedAtMs", 0L),
                    ispName = obj.optString("ispName", ""),
                    publicIp = obj.optString("publicIp", ""),
                    locationLabel = obj.optString("locationLabel", ""),
                    serverLabel = obj.optString("serverLabel", ""),
                    packetLossPercent = obj.optInt("packetLossPercent", 0),
                    syncedToCloud = obj.optBoolean("syncedToCloud", false)
                )
            }.sortedByDescending { it.testedAtMs }.take(200)
        }.getOrDefault(emptyList())
    }

    private fun saveHistoryToPrefs(appContext: Context, safeUid: String, items: List<SpeedTestHistoryEntry>) {
        runCatching {
            val arr = JSONArray()
            items.take(200).forEach { e ->
                arr.put(JSONObject().apply {
                    put("id", e.id)
                    put("networkLabel", e.networkLabel)
                    put("pingMs", e.pingMs)
                    put("jitterMs", e.jitterMs)
                    put("downloadMbps", e.downloadMbps)
                    put("uploadMbps", e.uploadMbps)
                    put("timestampLabel", e.timestampLabel)
                    put("dateKey", e.dateKey)
                    put("dateLabel", e.dateLabel)
                    put("testedAtMs", e.testedAtMs)
                    put("ispName", e.ispName)
                    put("publicIp", e.publicIp)
                    put("locationLabel", e.locationLabel)
                    put("serverLabel", e.serverLabel)
                    put("packetLossPercent", e.packetLossPercent)
                    put("syncedToCloud", e.syncedToCloud)
                })
            }
            appContext.getSharedPreferences("velto_network_history_$safeUid", Context.MODE_PRIVATE)
                .edit()
                .putString("entries_json", arr.toString())
                .apply()
        }
    }

    private val _state = MutableStateFlow(
        NetworkSpeedTestState(
            deviceName = resolveDeviceName(),
            deviceOsLabel = resolveDeviceOsLabel()
        )
    )
    val state: StateFlow<NetworkSpeedTestState> = _state.asStateFlow()

    private data class SpeedServerEndpoint(
        val url: String,
        val label: String,
        val host: String
    )

    private val downloadEndpoints = listOf(
        SpeedServerEndpoint(
            url = "https://speed.cloudflare.com/__down?bytes=25000000",
            label = "Cloudflare Edge Anycast",
            host = "speed.cloudflare.com"
        ),
        SpeedServerEndpoint(
            url = "https://proof.ovh.net/files/10Mb.dat",
            label = "OVH Europe Edge",
            host = "proof.ovh.net"
        ),
        SpeedServerEndpoint(
            url = "https://ash-speed.hetzner.com/10MB.bin",
            label = "Hetzner US East",
            host = "ash-speed.hetzner.com"
        )
    )

    private val uploadEndpoints = listOf(
        "https://speed.cloudflare.com/__up",
        "https://httpbin.org/post"
    )

    private data class LocalNetworkSnapshot(
        val transportLabel: String,
        val interfaceName: String,
        val localIp: String,
        val dnsServers: String,
        val linkSpecsLabel: String,
        val isOnline: Boolean
    )

    fun refreshNetworkInfo(context: Context) {
        val appContext = context.applicationContext
        val localNet = inspectLocalNetwork(appContext)
        val deviceName = resolveDeviceName()
        val deviceOs = resolveDeviceOsLabel()
        val proxy = VpnManager.activeHttpProxy()
        val protocol = if (proxy != null) "HTTPS · Velto VPN Proxy" else "HTTPS · Direct Multi-Stream"

        _state.update {
            it.copy(
                networkTypeLabel = localNet.transportLabel,
                networkInterfaceName = localNet.interfaceName,
                localIp = localNet.localIp,
                dnsServers = localNet.dnsServers,
                linkSpecsLabel = localNet.linkSpecsLabel,
                deviceName = deviceName,
                deviceOsLabel = deviceOs,
                protocolLabel = protocol,
                isFetchingDiagnostics = localNet.isOnline,
                publicIp = if (localNet.isOnline) it.publicIp else "Offline",
                ispName = if (localNet.isOnline) it.ispName else "No Internet",
                locationLabel = if (localNet.isOnline) it.locationLabel else "Offline"
            )
        }

        if (!localNet.isOnline) return

        diagnosticsJob?.cancel()
        diagnosticsJob = engineScope.launch {
            fetchAndPublishLiveDiagnostics(proxy)
        }
    }

    fun startLiveObserving(context: Context) {
        val appContext = context.applicationContext
        val count = observerCount.incrementAndGet()
        refreshNetworkInfo(appContext)
        if (count != 1) return

        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null && networkCallback == null) {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    refreshNetworkInfo(appContext)
                }

                override fun onLost(network: Network) {
                    refreshNetworkInfo(appContext)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val snap = inspectLocalNetwork(appContext)
                    _state.update {
                        it.copy(
                            networkTypeLabel = snap.transportLabel,
                            networkInterfaceName = snap.interfaceName,
                            localIp = snap.localIp,
                            dnsServers = snap.dnsServers,
                            linkSpecsLabel = snap.linkSpecsLabel
                        )
                    }
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                    val snap = inspectLocalNetwork(appContext)
                    _state.update {
                        it.copy(
                            networkTypeLabel = snap.transportLabel,
                            networkInterfaceName = snap.interfaceName,
                            localIp = snap.localIp,
                            dnsServers = snap.dnsServers,
                            linkSpecsLabel = snap.linkSpecsLabel
                        )
                    }
                }
            }
            if (runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess) {
                observedConnectivityManager = cm
                networkCallback = callback
            }
        }

        liveHeartbeatJob?.cancel()
        liveHeartbeatJob = engineScope.launch {
            while (isActive && observerCount.get() > 0) {
                val snap = inspectLocalNetwork(appContext)
                val proxy = VpnManager.activeHttpProxy()
                _state.update {
                    it.copy(
                        networkTypeLabel = snap.transportLabel,
                        networkInterfaceName = snap.interfaceName,
                        localIp = snap.localIp,
                        dnsServers = snap.dnsServers,
                        linkSpecsLabel = snap.linkSpecsLabel,
                        deviceName = resolveDeviceName(),
                        deviceOsLabel = resolveDeviceOsLabel()
                    )
                }
                if (snap.isOnline && !_state.value.isRunning) {
                    val livePing = if (proxy == null) {
                        probeTcpLatency("1.1.1.1", 443) ?: probeTcpLatency("8.8.8.8", 443)
                    } else {
                        probeHttpLatency("https://speed.cloudflare.com/__down?bytes=0", proxy)
                    }
                    if (livePing != null) {
                        _state.update { current ->
                            if (!current.isRunning) current.copy(pingMs = livePing) else current
                        }
                    }
                }
                delay(4_000L)
            }
        }
    }

    fun stopLiveObserving() {
        val remaining = observerCount.decrementAndGet().coerceAtLeast(0)
        if (remaining > 0) return
        observerCount.set(0)
        liveHeartbeatJob?.cancel()
        liveHeartbeatJob = null
        val cb = networkCallback
        val cm = observedConnectivityManager
        if (cb != null && cm != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        observedConnectivityManager = null
    }

    fun startTest(context: Context) {
        val appContext = context.applicationContext
        activeTestJob?.cancel()

        val localNet = inspectLocalNetwork(appContext)
        val deviceName = resolveDeviceName()
        val deviceOs = resolveDeviceOsLabel()
        if (!localNet.isOnline) {
            _state.update {
                it.copy(
                    phase = SpeedTestPhase.ERROR,
                    progress = 0f,
                    liveSpeedMbps = 0.0,
                    networkTypeLabel = "Offline",
                    networkInterfaceName = localNet.interfaceName,
                    localIp = localNet.localIp,
                    dnsServers = localNet.dnsServers,
                    linkSpecsLabel = localNet.linkSpecsLabel,
                    deviceName = deviceName,
                    deviceOsLabel = deviceOs,
                    publicIp = "Offline",
                    ispName = "No Internet",
                    locationLabel = "Offline",
                    isFetchingDiagnostics = false,
                    errorMessage = "No active internet connection. Connect to Wi-Fi or mobile data and try again."
                )
            }
            return
        }

        val proxy = VpnManager.activeHttpProxy()
        _state.update {
            it.copy(
                phase = SpeedTestPhase.PING,
                progress = 0.02f,
                liveSpeedMbps = 0.0,
                peakDownloadMbps = 0.0,
                peakUploadMbps = 0.0,
                pingMs = null,
                jitterMs = null,
                packetLossPercent = 0,
                downloadMbps = null,
                uploadMbps = null,
                bytesTransferredMb = 0.0,
                networkTypeLabel = localNet.transportLabel,
                networkInterfaceName = localNet.interfaceName,
                localIp = localNet.localIp,
                dnsServers = localNet.dnsServers,
                linkSpecsLabel = localNet.linkSpecsLabel,
                deviceName = deviceName,
                deviceOsLabel = deviceOs,
                protocolLabel = if (proxy != null) "HTTPS · Velto VPN Proxy" else "HTTPS · 6-Stream Turbo",
                isFetchingDiagnostics = true,
                serverLabel = "Cloudflare Edge Anycast",
                serverHost = "speed.cloudflare.com",
                downloadSamplesMbps = emptyList(),
                uploadSamplesMbps = emptyList(),
                errorMessage = null
            )
        }

        activeTestJob = engineScope.launch {
            try {
                // Refresh live IP, ISP, Location, Server IP & Edge Node concurrently during Ping phase
                val diagJob = async { fetchAndPublishLiveDiagnostics(proxy) }

                val pingResult = measurePingAndJitter(proxy)
                runCatching { diagJob.await() }

                if (pingResult.pingMs == null) {
                    _state.update {
                        it.copy(
                            phase = SpeedTestPhase.ERROR,
                            progress = 0f,
                            liveSpeedMbps = 0.0,
                            packetLossPercent = 100,
                            isFetchingDiagnostics = false,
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
                        serverHost = downloadResult.serverHost,
                        phase = SpeedTestPhase.UPLOAD,
                        progress = 0.58f,
                        liveSpeedMbps = 0.0
                    )
                }

                val uploadMbps = measureUploadMbps(proxy)
                val nowMs = System.currentTimeMillis()
                val nowDate = Date(nowMs)
                val timestamp = SimpleDateFormat("h:mm a", Locale.getDefault()).format(nowDate)
                val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(nowDate)
                val dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(nowDate)
                val currentSnap = _state.value
                val completedEntry = SpeedTestHistoryEntry(
                    id = "st_${nowMs}_${UUID.randomUUID().toString().take(6)}",
                    networkLabel = localNet.transportLabel,
                    pingMs = pingResult.pingMs,
                    jitterMs = pingResult.jitterMs,
                    downloadMbps = downloadResult.finalMbps,
                    uploadMbps = uploadMbps,
                    timestampLabel = timestamp,
                    dateKey = dateKey,
                    dateLabel = dateLabel,
                    testedAtMs = nowMs,
                    ispName = currentSnap.ispName.takeUnless { it == "Detecting..." }.orEmpty(),
                    publicIp = currentSnap.publicIp.takeUnless { it == "Detecting..." }.orEmpty(),
                    locationLabel = currentSnap.locationLabel.takeUnless { it == "Detecting..." }.orEmpty(),
                    serverLabel = downloadResult.serverLabel,
                    packetLossPercent = pingResult.packetLossPercent,
                    syncedToCloud = false
                )

                val mergedHistory = (listOf(completedEntry) + currentSnap.history)
                    .distinctBy { it.id }
                    .take(200)
                saveHistoryToPrefs(appContext, activeHistoryScope, mergedHistory)

                _state.update { current ->
                    current.copy(
                        phase = SpeedTestPhase.COMPLETED,
                        progress = 1f,
                        liveSpeedMbps = downloadResult.finalMbps,
                        downloadMbps = downloadResult.finalMbps,
                        uploadMbps = uploadMbps,
                        history = mergedHistory
                    )
                }
                onTestCompletedCallback?.invoke(completedEntry)
            } catch (_: CancellationException) {
                _state.update {
                    it.copy(
                        phase = SpeedTestPhase.IDLE,
                        progress = 0f,
                        liveSpeedMbps = 0.0,
                        isFetchingDiagnostics = false
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        phase = SpeedTestPhase.ERROR,
                        progress = 0f,
                        liveSpeedMbps = 0.0,
                        isFetchingDiagnostics = false,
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
                liveSpeedMbps = 0.0,
                isFetchingDiagnostics = false
            )
        }
    }

    private suspend fun fetchAndPublishLiveDiagnostics(proxy: Proxy?) = coroutineScope {
        val traceDeferred = async(Dispatchers.IO) { fetchCloudflareTrace(proxy) }
        val ipGeoDeferred = async(Dispatchers.IO) { fetchPublicIpDetails(proxy) }
        val serverIpDeferred = async(Dispatchers.IO) { resolveHostIp("speed.cloudflare.com") }

        val trace = traceDeferred.await()
        val ipGeo = ipGeoDeferred.await()
        val resolvedServerIp = serverIpDeferred.await()

        val publicIp = ipGeo?.publicIp?.takeIf { it.isNotBlank() }
            ?: trace?.ip?.takeIf { it.isNotBlank() }
            ?: "Unavailable"

        val location = ipGeo?.location?.takeIf { it.isNotBlank() }
            ?: trace?.loc?.takeIf { it.isNotBlank() }?.let { countryDisplayName(it) }
            ?: "Unknown Location"

        val isp = ipGeo?.isp?.takeIf { it.isNotBlank() } ?: "Standard ISP"

        val edgeNode = trace?.colo?.takeIf { it.isNotBlank() }?.let { colo ->
            val tlsPart = trace.tls?.takeIf { it.isNotBlank() } ?: "TLS"
            "$colo Edge POP · $tlsPart"
        } ?: "Cloudflare Anycast"

        val proto = buildString {
            append(trace?.http?.uppercase(Locale.US)?.takeIf { it.isNotBlank() } ?: "HTTPS")
            if (trace?.tls?.isNotBlank() == true) {
                append(" · ")
                append(trace.tls)
            }
            if (proxy != null) {
                append(" · Velto VPN")
            }
        }

        _state.update { current ->
            current.copy(
                publicIp = publicIp,
                ispName = isp,
                locationLabel = location,
                serverIp = resolvedServerIp ?: current.serverIp,
                serverEdgeNode = edgeNode,
                protocolLabel = proto,
                isFetchingDiagnostics = false
            )
        }
    }

    private data class CloudflareTrace(
        val ip: String?,
        val loc: String?,
        val colo: String?,
        val http: String?,
        val tls: String?
    )

    private fun fetchCloudflareTrace(proxy: Proxy?): CloudflareTrace? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://speed.cloudflare.com/cdn-cgi/trace")
            conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection(Proxy.NO_PROXY)) as HttpURLConnection
            conn.connectTimeout = 4_000
            conn.readTimeout = 4_000
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", "VeltoBrowser-SpeedTest/1.0")
            if (conn.responseCode !in 200..299) return null

            val map = linkedMapOf<String, String>()
            conn.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) {
                        map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                    }
                }
            }
            CloudflareTrace(
                ip = map["ip"],
                loc = map["loc"],
                colo = map["colo"],
                http = map["http"],
                tls = map["tls"]
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private data class IpGeoDetails(
        val publicIp: String,
        val location: String,
        val isp: String
    )

    private fun fetchPublicIpDetails(proxy: Proxy?): IpGeoDetails? {
        return queryIpEndpoint("https://ipwho.is/", proxy)
            ?: queryIpEndpoint("https://ipinfo.io/json", proxy)
            ?: queryIpifyOnly(proxy)
    }

    private fun queryIpEndpoint(endpoint: String, proxy: Proxy?): IpGeoDetails? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(endpoint)
            conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection(Proxy.NO_PROXY)) as HttpURLConnection
            conn.connectTimeout = 4_500
            conn.readTimeout = 4_500
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "VeltoBrowser-SpeedTest/1.0")
            if (conn.responseCode !in 200..299) return null

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (json.has("success") && !json.optBoolean("success", true)) return null
            val ip = json.optString("ip", "").trim()
            if (ip.isBlank()) return null

            val rawCountry = json.optString("country", json.optString("country_name", "")).trim()
            val countryName = if (rawCountry.length == 2 && rawCountry.all { it.isLetter() }) {
                countryDisplayName(rawCountry)
            } else {
                rawCountry
            }
            val city = json.optString("city", "").trim()
            val region = json.optString("region", "").trim()
            val location = listOf(city, region, countryName)
                .filter { it.isNotBlank() }
                .distinct()
                .take(2)
                .joinToString(", ")

            val isp = json.optJSONObject("connection")?.optString("isp", "")
                ?.takeIf { it.isNotBlank() }
                ?: json.optString("org", "").trim()

            IpGeoDetails(
                publicIp = ip,
                location = location,
                isp = isp
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun queryIpifyOnly(proxy: Proxy?): IpGeoDetails? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://api.ipify.org?format=json")
            conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection(Proxy.NO_PROXY)) as HttpURLConnection
            conn.connectTimeout = 4_000
            conn.readTimeout = 4_000
            conn.useCaches = false
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val ip = JSONObject(body).optString("ip", "").trim()
            if (ip.isBlank()) null else IpGeoDetails(ip, "", "")
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun resolveHostIp(host: String): String? {
        return runCatching {
            val addresses = InetAddress.getAllByName(host)
            addresses.firstOrNull { it is Inet4Address }?.hostAddress
                ?: addresses.firstOrNull()?.hostAddress
        }.getOrNull()
    }

    private fun countryDisplayName(code: String): String {
        return runCatching {
            Locale("", code.uppercase(Locale.US)).displayCountry.ifBlank { code }
        }.getOrDefault(code)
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
            ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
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
        val serverLabel: String,
        val serverHost: String
    )

    private suspend fun measureDownloadMbps(proxy: Proxy?): DownloadOutcome = coroutineScope {
        for (endpoint in downloadEndpoints) {
            val resolvedIp = resolveHostIp(endpoint.host)
            _state.update {
                it.copy(
                    serverLabel = endpoint.label,
                    serverHost = endpoint.host,
                    serverIp = resolvedIp ?: it.serverIp
                )
            }
            val outcome = runDownloadPass(endpoint.url, endpoint.label, endpoint.host, proxy)
            if (outcome.finalMbps > 0.0) {
                return@coroutineScope outcome
            }
        }
        DownloadOutcome(0.0, "Cloudflare Edge Anycast", "speed.cloudflare.com")
    }

    private suspend fun runDownloadPass(
        endpointUrl: String,
        serverLabel: String,
        serverHost: String,
        proxy: Proxy?
    ): DownloadOutcome = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val stopSignal = AtomicBoolean(false)
        val startNs = System.nanoTime()
        val durationMs = 6_000L
        val warmUpMs = 550L
        var steadyStartNs = 0L
        var steadyStartBytes = 0L
        var peakMbps = 0.0
        val samples = mutableListOf<Double>()

        val workerJobs = (0 until 6).map { workerIdx ->
            async(Dispatchers.IO) {
                val buffer = ByteArray(64 * 1024)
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
            delay(75L)
            val nowNs = System.nanoTime()
            val elapsedMs = (nowNs - startNs) / 1_000_000L
            val curBytes = totalBytes.get()

            if (steadyStartNs == 0L && elapsedMs >= warmUpMs && curBytes > 0L) {
                steadyStartNs = nowNs
                steadyStartBytes = curBytes
            }

            val intervalSec = ((nowNs - prevTickNs) / 1_000_000_000.0).coerceAtLeast(0.035)
            val deltaBytes = (curBytes - prevTickBytes).coerceAtLeast(0L)
            val instantMbps = (deltaBytes * 8.0) / intervalSec / 1_000_000.0

            val smoothedMbps = if (samples.isEmpty()) {
                instantMbps
            } else {
                samples.last() * 0.30 + instantMbps * 0.70
            }
            if (curBytes > 0L) {
                samples.add(smoothedMbps)
                if (smoothedMbps > peakMbps) peakMbps = smoothedMbps
            }

            prevTickNs = nowNs
            prevTickBytes = curBytes

            val fraction = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)
            _state.update {
                it.copy(
                    liveSpeedMbps = smoothedMbps,
                    peakDownloadMbps = maxOf(it.peakDownloadMbps, peakMbps),
                    progress = 0.14f + fraction * 0.42f,
                    bytesTransferredMb = curBytes / (1024.0 * 1024.0),
                    serverLabel = serverLabel,
                    serverHost = serverHost,
                    downloadSamplesMbps = samples.takeLast(60)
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
            return@coroutineScope DownloadOutcome(0.0, serverLabel, serverHost)
        }

        val finalMbps = if (steadyStartNs > 0L && finalBytes > steadyStartBytes && endNs > steadyStartNs) {
            val sec = (endNs - steadyStartNs) / 1_000_000_000.0
            ((finalBytes - steadyStartBytes) * 8.0) / sec / 1_000_000.0
        } else {
            val sec = ((endNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            (finalBytes * 8.0) / sec / 1_000_000.0
        }

        DownloadOutcome(finalMbps.coerceAtLeast(0.01), serverLabel, serverHost)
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
        val durationMs = 5_500L
        val warmUpMs = 500L
        var steadyStartNs = 0L
        var steadyStartBytes = 0L
        var peakMbps = 0.0
        val samples = mutableListOf<Double>()

        val chunk = ByteArray(64 * 1024) { idx -> (idx * 31 + 7).toByte() }
        val burstBytes = 1024 * 1024

        val workerJobs = (0 until 4).map {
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
            delay(75L)
            val nowNs = System.nanoTime()
            val elapsedMs = (nowNs - startNs) / 1_000_000L
            val curBytes = totalSentBytes.get()

            if (steadyStartNs == 0L && elapsedMs >= warmUpMs && curBytes > 0L) {
                steadyStartNs = nowNs
                steadyStartBytes = curBytes
            }

            val intervalSec = ((nowNs - prevTickNs) / 1_000_000_000.0).coerceAtLeast(0.035)
            val deltaBytes = (curBytes - prevTickBytes).coerceAtLeast(0L)
            val instantMbps = (deltaBytes * 8.0) / intervalSec / 1_000_000.0

            val smoothedMbps = if (samples.isEmpty()) {
                instantMbps
            } else {
                samples.last() * 0.30 + instantMbps * 0.70
            }
            if (curBytes > 0L) {
                samples.add(smoothedMbps)
                if (smoothedMbps > peakMbps) peakMbps = smoothedMbps
            }

            prevTickNs = nowNs
            prevTickBytes = curBytes

            val fraction = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)
            _state.update {
                it.copy(
                    liveSpeedMbps = smoothedMbps,
                    peakUploadMbps = maxOf(it.peakUploadMbps, peakMbps),
                    progress = 0.58f + fraction * 0.40f,
                    bytesTransferredMb = baseTransferredMb + curBytes / (1024.0 * 1024.0),
                    uploadSamplesMbps = samples.takeLast(60)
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

    private fun inspectLocalNetwork(context: Context): LocalNetworkSnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return LocalNetworkSnapshot("Unknown", "—", "—", "—", "—", isOnline = false)
        val network = cm.activeNetwork
            ?: return LocalNetworkSnapshot("Offline", "—", "—", "—", "—", isOnline = false)
        val caps = cm.getNetworkCapabilities(network)
            ?: return LocalNetworkSnapshot("Offline", "—", "—", "—", "—", isOnline = false)
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) {
            return LocalNetworkSnapshot("Offline", "—", "—", "—", "—", isOnline = false)
        }

        val baseTransport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN Tunnel"
            else -> "Connected"
        }
        val transportLabel = if (VpnManager.isExitProxyActive) "$baseTransport · Velto VPN" else baseTransport

        val meteredLabel = if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) {
            "Unmetered"
        } else {
            "Metered"
        }
        val downCapMbps = (caps.linkDownstreamBandwidthKbps / 1000).takeIf { it > 0 }
        val upCapMbps = (caps.linkUpstreamBandwidthKbps / 1000).takeIf { it > 0 }
        val linkSpecs = buildString {
            append(meteredLabel)
            if (downCapMbps != null && upCapMbps != null) {
                append(" · Link ↓$downCapMbps / ↑$upCapMbps Mbps")
            }
        }

        val linkProps = runCatching { cm.getLinkProperties(network) }.getOrNull()
        val iface = linkProps?.interfaceName?.takeIf { it.isNotBlank() } ?: "—"
        val addresses = linkProps?.linkAddresses?.mapNotNull { it.address }.orEmpty()
        val localIp = addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
            ?: addresses.firstOrNull { !it.isLoopbackAddress }?.hostAddress
            ?: "—"
        val dns = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.distinct()
            ?.take(2)
            ?.joinToString(", ")
            ?.ifBlank { "Auto" }
            ?: "Auto"

        return LocalNetworkSnapshot(
            transportLabel = transportLabel,
            interfaceName = iface,
            localIp = localIp,
            dnsServers = dns,
            linkSpecsLabel = linkSpecs,
            isOnline = true
        )
    }

    private fun resolveDeviceName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { it.uppercase(Locale.US) }
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }.ifBlank { "Android Device" }
    }

    private fun resolveDeviceOsLabel(): String {
        val abi = Build.SUPPORTED_ABIS?.firstOrNull().orEmpty()
        val release = Build.VERSION.RELEASE ?: "Android"
        return if (abi.isNotBlank()) {
            "Android $release (API ${Build.VERSION.SDK_INT}) · $abi"
        } else {
            "Android $release (API ${Build.VERSION.SDK_INT})"
        }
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
