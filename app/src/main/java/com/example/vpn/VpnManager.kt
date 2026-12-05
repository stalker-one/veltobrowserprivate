package com.example.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.example.model.LiveIpInfo
import com.example.model.VpnConnectionStatus
import com.example.model.VpnCountryServer
import com.example.model.VpnState
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.SocketAddress
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object VpnManager {

    val availableCountries: List<VpnCountryServer> = listOf(
        VpnCountryServer("US", "United States", "New York", "🇺🇸", "1.1.1.1", "8.8.8.8", "104.28.42.19", 28),
        VpnCountryServer("GB", "United Kingdom", "London", "🇬🇧", "9.9.9.9", "1.1.1.1", "185.86.151.11", 44),
        VpnCountryServer("DE", "Germany", "Frankfurt", "🇩🇪", "9.9.9.10", "1.0.0.1", "185.199.108.153", 52),
        VpnCountryServer("JP", "Japan", "Tokyo", "🇯🇵", "1.1.1.1", "8.8.4.4", "103.21.244.8", 68),
        VpnCountryServer("SG", "Singapore", "Singapore", "🇸🇬", "1.0.0.1", "9.9.9.9", "103.249.101.42", 49),
        VpnCountryServer("CA", "Canada", "Toronto", "🇨🇦", "1.1.1.1", "8.8.8.8", "192.206.151.131", 36),
        VpnCountryServer("NL", "Netherlands", "Amsterdam", "🇳🇱", "9.9.9.9", "1.0.0.1", "185.220.101.4", 55),
        VpnCountryServer("FR", "France", "Paris", "🇫🇷", "1.1.1.1", "9.9.9.10", "51.158.111.24", 58),
        VpnCountryServer("AU", "Australia", "Sydney", "🇦🇺", "1.0.0.1", "8.8.8.8", "103.4.96.18", 94),
        VpnCountryServer("IN", "India", "Mumbai", "🇮🇳", "1.1.1.1", "8.8.8.8", "103.102.166.224", 39)
    )

    private val managerScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    private var connectJob: Job? = null

    private val localProxyServer by lazy {
        LocalVpnProxyServer { socket ->
            VeltoVpnService.protectSocket(socket)
        }
    }
    private val defaultProxySelector: ProxySelector? by lazy {
        runCatching { ProxySelector.getDefault() }.getOrNull()
    }
    private val cachedCountryRelays by lazy {
        ConcurrentHashMap<String, List<Pair<String, Int>>>()
    }

    private val _state = MutableStateFlow(
        VpnState(selectedCountry = availableCountries.first())
    )
    val state: StateFlow<VpnState> = _state.asStateFlow()

    val isExitProxyActive: Boolean
        get() {
            val s = _state.value
            return s.status == VpnConnectionStatus.CONNECTED &&
                s.isExitRelayActive &&
                localProxyServer.isRunning &&
                localProxyServer.localPort in 1..65535
        }

    fun activeHttpProxy(): Proxy? {
        if (!isExitProxyActive) return null
        val port = localProxyServer.localPort
        return if (port in 1..65535) {
            Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port))
        } else {
            null
        }
    }

    fun selectCountry(country: VpnCountryServer) {
        _state.update { current ->
            val switchingCountry = current.selectedCountry.code != country.code
            val clearAutoRelay = switchingCountry && current.isAutoDiscoveredRelay
            current.copy(
                selectedCountry = country,
                customProxyHost = if (clearAutoRelay) "" else current.customProxyHost,
                customProxyPort = if (clearAutoRelay) "" else current.customProxyPort,
                isAutoDiscoveredRelay = if (clearAutoRelay) false else current.isAutoDiscoveredRelay,
                statusNote = if (current.status == VpnConnectionStatus.CONNECTED) {
                    "Switching tunnel to ${country.countryName}..."
                } else {
                    "Ready to connect via ${country.countryName} (${country.city})"
                }
            )
        }
    }

    fun updateCustomProxy(host: String, port: String) {
        _state.update {
            it.copy(
                customProxyHost = host.trim(),
                customProxyPort = port.filter { ch -> ch.isDigit() }.take(5),
                isAutoDiscoveredRelay = false
            )
        }
    }

    fun clearCustomProxy() {
        _state.update {
            it.copy(
                customProxyHost = "",
                customProxyPort = "",
                isAutoDiscoveredRelay = false,
                isExitRelayActive = false,
                activeRelayCount = 0,
                statusNote = "Gateway cleared. Connect to auto-discover ${it.selectedCountry.countryName} relay."
            )
        }
    }

    fun prepareVpnIntent(context: Context): Intent? =
        runCatching { VpnService.prepare(context) }.getOrNull()

    fun startVpn(context: Context, countryOverride: VpnCountryServer? = null) {
        val appContext = context.applicationContext
        connectJob?.cancel()

        if (countryOverride != null) {
            selectCountry(countryOverride)
        }

        val initialSnapshot = _state.value
        val country = countryOverride ?: initialSnapshot.selectedCountry
        val hasManualCustomProxy = !initialSnapshot.isAutoDiscoveredRelay &&
            initialSnapshot.customProxyHost.isNotBlank() &&
            (initialSnapshot.customProxyPort.toIntOrNull() ?: 0) in 1..65535

        _state.update {
            it.copy(
                selectedCountry = country,
                status = VpnConnectionStatus.CONNECTING,
                isFetchingRelay = !hasManualCustomProxy,
                statusNote = if (hasManualCustomProxy) {
                    "Verifying gateway ${initialSnapshot.customProxyHost}:${initialSnapshot.customProxyPort}..."
                } else {
                    "Discovering fastest ${country.countryName} HTTPS exit relay..."
                }
            )
        }

        connectJob = managerScope.launch {
            try {
                val relays: List<Pair<String, Int>>
                val isAutoRelay: Boolean

                if (hasManualCustomProxy) {
                    val host = initialSnapshot.customProxyHost.trim()
                    val port = initialSnapshot.customProxyPort.toInt()
                    val verified = verifyProxyRelaysConcurrently(listOf(host to port), maxSuccess = 1)
                    relays = verified.ifEmpty { listOf(host to port) }
                    isAutoRelay = false
                } else {
                    val discovered = discoverVerifiedCountryRelays(country)
                    relays = discovered
                    isAutoRelay = discovered.isNotEmpty()
                }

                if (relays.isNotEmpty()) {
                    val localPort = localProxyServer.startOrUpdate(relays)
                    applyProcessProxy("127.0.0.1", localPort)
                    val primary = relays.first()
                    _state.update {
                        it.copy(
                            isFetchingRelay = false,
                            customProxyHost = primary.first,
                            customProxyPort = primary.second.toString(),
                            isAutoDiscoveredRelay = isAutoRelay,
                            isExitRelayActive = true,
                            activeRelayCount = relays.size,
                            localProxyPort = localPort
                        )
                    }
                    launchVpnService(
                        context = appContext,
                        country = country,
                        proxyHost = "127.0.0.1",
                        proxyPort = localPort,
                        relayCount = relays.size,
                        exitHostLabel = "${primary.first}:${primary.second}"
                    )
                } else {
                    localProxyServer.stop()
                    clearProcessProxy()
                    _state.update {
                        it.copy(
                            isFetchingRelay = false,
                            customProxyHost = "",
                            customProxyPort = "",
                            isAutoDiscoveredRelay = false,
                            isExitRelayActive = false,
                            activeRelayCount = 0,
                            localProxyPort = 0
                        )
                    }
                    launchVpnService(
                        context = appContext,
                        country = country,
                        proxyHost = "",
                        proxyPort = 0,
                        relayCount = 0,
                        exitHostLabel = ""
                    )
                }

                delay(700L)
                refreshLivePublicIp()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onServiceError(e.localizedMessage ?: "Failed to establish VPN tunnel.")
            }
        }
    }

    private fun launchVpnService(
        context: Context,
        country: VpnCountryServer,
        proxyHost: String,
        proxyPort: Int,
        relayCount: Int,
        exitHostLabel: String
    ) {
        val intent = Intent(context, VeltoVpnService::class.java).apply {
            action = VeltoVpnService.ACTION_CONNECT
            putExtra(VeltoVpnService.EXTRA_COUNTRY_CODE, country.code)
            putExtra(VeltoVpnService.EXTRA_COUNTRY_NAME, country.countryName)
            putExtra(VeltoVpnService.EXTRA_CITY, country.city)
            putExtra(VeltoVpnService.EXTRA_DNS_PRIMARY, country.dnsPrimary)
            putExtra(VeltoVpnService.EXTRA_DNS_SECONDARY, country.dnsSecondary)
            putExtra(VeltoVpnService.EXTRA_PROXY_HOST, proxyHost)
            putExtra(VeltoVpnService.EXTRA_PROXY_PORT, proxyPort)
            putExtra(VeltoVpnService.EXTRA_RELAY_COUNT, relayCount)
            putExtra(VeltoVpnService.EXTRA_EXIT_HOST_LABEL, exitHostLabel)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopVpn(context: Context) {
        connectJob?.cancel()
        connectJob = null
        val intent = Intent(context, VeltoVpnService::class.java).apply {
            action = VeltoVpnService.ACTION_DISCONNECT
        }
        runCatching { context.startService(intent) }
        onServiceDisconnected()
    }

    internal fun onServiceConnected(countryCode: String, note: String) {
        val matched = availableCountries.firstOrNull { it.code == countryCode } ?: _state.value.selectedCountry
        _state.update {
            it.copy(
                status = VpnConnectionStatus.CONNECTED,
                selectedCountry = matched,
                isFetchingRelay = false,
                connectedSinceMs = if (it.connectedSinceMs > 0L) it.connectedSinceMs else System.currentTimeMillis(),
                statusNote = note
            )
        }
    }

    internal fun onServiceDisconnected() {
        localProxyServer.stop()
        clearProcessProxy()
        _state.update {
            it.copy(
                status = VpnConnectionStatus.DISCONNECTED,
                isFetchingRelay = false,
                isExitRelayActive = false,
                activeRelayCount = 0,
                localProxyPort = 0,
                connectedSinceMs = 0L,
                statusNote = "VPN disconnected. Direct device connection active."
            )
        }
    }

    internal fun onServiceError(message: String) {
        localProxyServer.stop()
        clearProcessProxy()
        _state.update {
            it.copy(
                status = VpnConnectionStatus.DISCONNECTED,
                isFetchingRelay = false,
                isExitRelayActive = false,
                activeRelayCount = 0,
                localProxyPort = 0,
                connectedSinceMs = 0L,
                statusNote = message
            )
        }
    }

    suspend fun refreshLivePublicIp() {
        val snapshot = _state.value
        _state.update {
            it.copy(
                liveIpInfo = (it.liveIpInfo ?: LiveIpInfo("Checking...", "", "", "")).copy(
                    isLoading = true,
                    errorMessage = null
                )
            )
        }

        val tunnelProxy = activeHttpProxy()
        val info = withContext(Dispatchers.IO) {
            val primaryResult = queryIpAcrossEndpoints(tunnelProxy ?: Proxy.NO_PROXY)
            if (primaryResult != null) {
                primaryResult
            } else if (tunnelProxy != null) {
                // Retry once directly so user gets accurate diagnostic instead of blank error
                val direct = queryIpAcrossEndpoints(Proxy.NO_PROXY)
                direct?.copy(
                    errorMessage = "Exit relay ${snapshot.customProxyHost}:${snapshot.customProxyPort} timed out on IP lookup. Tap Find Live ${snapshot.selectedCountry.code} Relay to rotate."
                ) ?: LiveIpInfo(
                    ipAddress = snapshot.liveIpInfo?.ipAddress ?: "Unavailable",
                    country = snapshot.liveIpInfo?.country ?: "",
                    city = snapshot.liveIpInfo?.city ?: "",
                    isp = snapshot.liveIpInfo?.isp ?: "",
                    isLoading = false,
                    errorMessage = "Gateway did not respond and direct lookup failed."
                )
            } else {
                LiveIpInfo(
                    ipAddress = snapshot.liveIpInfo?.ipAddress ?: "Offline",
                    country = snapshot.liveIpInfo?.country ?: "",
                    city = snapshot.liveIpInfo?.city ?: "",
                    isp = snapshot.liveIpInfo?.isp ?: "",
                    isLoading = false,
                    errorMessage = "Unable to reach IP lookup service. Check your internet connection."
                )
            }
        }

        _state.update { it.copy(liveIpInfo = info) }
    }

    private fun queryIpAcrossEndpoints(proxy: Proxy): LiveIpInfo? {
        return fetchIpFromEndpoint("https://ipwho.is/", proxy)
            ?: fetchIpFromEndpoint("https://ipinfo.io/json", proxy)
            ?: fetchIpFromEndpoint("https://ipapi.co/json/", proxy)
            ?: fetchIpFromIpify(proxy)
    }

    private fun fetchIpFromEndpoint(endpoint: String, proxy: Proxy): LiveIpInfo? {
        return try {
            val url = URL(endpoint)
            val conn = url.openConnection(proxy) as HttpURLConnection
            conn.connectTimeout = 5_500
            conn.readTimeout = 5_500
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val json = JSONObject(body)
            if (json.has("success") && !json.optBoolean("success", true)) return null
            val ip = json.optString("ip", "").trim()
            if (ip.isBlank()) return null

            val rawCountry = json.optString("country_name", json.optString("country", "")).trim()
            val countryName = if (rawCountry.length == 2 && rawCountry.all { it.isLetter() }) {
                Locale("", rawCountry.uppercase(Locale.US)).displayCountry.ifBlank { rawCountry }
            } else {
                rawCountry
            }
            val isp = json.optJSONObject("connection")?.optString("isp", "")
                ?.takeIf { it.isNotBlank() }
                ?: json.optString("org", "").trim()

            LiveIpInfo(
                ipAddress = ip,
                country = countryName,
                city = json.optString("city", "").trim(),
                isp = isp,
                isLoading = false
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchIpFromIpify(proxy: Proxy): LiveIpInfo? {
        return try {
            val url = URL("https://api.ipify.org?format=json")
            val conn = url.openConnection(proxy) as HttpURLConnection
            conn.connectTimeout = 4_500
            conn.readTimeout = 4_500
            conn.setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val ip = JSONObject(body).optString("ip", "").trim()
            if (ip.isBlank()) return null
            LiveIpInfo(ipAddress = ip, country = "Public IP", city = "", isp = "", isLoading = false)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun findLiveCountryRelay(country: VpnCountryServer): String {
        _state.update {
            it.copy(
                selectedCountry = country,
                isFetchingRelay = true,
                statusNote = "Scanning live ${country.countryName} HTTPS relays..."
            )
        }

        val verified = withContext(Dispatchers.IO) {
            discoverVerifiedCountryRelays(country, skipCache = true)
        }

        return if (verified.isNotEmpty()) {
            val primary = verified.first()
            val message = "Verified ${verified.size} ${country.countryName} relay(s): ${primary.first}:${primary.second}"
            val currentStatus = _state.value.status
            if (currentStatus == VpnConnectionStatus.CONNECTED) {
                val localPort = localProxyServer.startOrUpdate(verified)
                applyProcessProxy("127.0.0.1", localPort)
                _state.update {
                    it.copy(
                        isFetchingRelay = false,
                        customProxyHost = primary.first,
                        customProxyPort = primary.second.toString(),
                        isAutoDiscoveredRelay = true,
                        isExitRelayActive = true,
                        activeRelayCount = verified.size,
                        localProxyPort = localPort,
                        statusNote = message
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isFetchingRelay = false,
                        customProxyHost = primary.first,
                        customProxyPort = primary.second.toString(),
                        isAutoDiscoveredRelay = true,
                        activeRelayCount = verified.size,
                        statusNote = message
                    )
                }
            }
            message
        } else {
            val message = "No public ${country.countryName} HTTPS relay responded right now. Try another country or enter a custom gateway."
            _state.update {
                it.copy(
                    isFetchingRelay = false,
                    statusNote = message
                )
            }
            message
        }
    }

    private suspend fun discoverVerifiedCountryRelays(
        country: VpnCountryServer,
        skipCache: Boolean = false
    ): List<Pair<String, Int>> = coroutineScope {
        if (!skipCache) {
            val cached = cachedCountryRelays[country.code].orEmpty()
            if (cached.isNotEmpty()) {
                val quickVerified = verifyProxyRelaysConcurrently(cached, maxSuccess = 3)
                if (quickVerified.isNotEmpty()) {
                    cachedCountryRelays[country.code] = quickVerified
                    return@coroutineScope quickVerified
                }
            }
        }

        val codeUpper = country.code.uppercase(Locale.US)
        val sourceJobs = listOf(
            async(Dispatchers.IO) {
                fetchPlainTextProxyList(
                    "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=$codeUpper&ssl=yes&anonymity=all"
                )
            },
            async(Dispatchers.IO) {
                fetchPlainTextProxyList(
                    "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=$codeUpper"
                )
            },
            async(Dispatchers.IO) {
                fetchGeonodeProxyList(codeUpper)
            },
            async(Dispatchers.IO) {
                fetchProxiflyCountryList(codeUpper)
            }
        )

        val candidates = sourceJobs.awaitAll()
            .flatten()
            .distinct()
            .take(36)

        val verified = verifyProxyRelaysConcurrently(candidates, maxSuccess = 3)
        if (verified.isNotEmpty()) {
            cachedCountryRelays[country.code] = verified
        }
        verified
    }

    private fun fetchPlainTextProxyList(urlString: String): List<Pair<String, Int>> {
        return try {
            val conn = (URL(urlString).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                connectTimeout = 4_500
                readTimeout = 4_500
                setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return emptyList()
            }
            val lines = conn.inputStream.bufferedReader().use { it.readLines() }
            conn.disconnect()
            lines.mapNotNull { line -> parseHostPort(line) }.take(20)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchGeonodeProxyList(countryCode: String): List<Pair<String, Int>> {
        return try {
            val url =
                "https://proxylist.geonode.com/api/proxy-list?limit=25&page=1&sort_by=lastChecked&sort_type=desc&country=$countryCode&protocols=http%2Chttps"
            val conn = (URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                connectTimeout = 4_500
                readTimeout = 4_500
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
            buildList {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val ip = item.optString("ip", "").trim()
                    val port = item.optString("port", "").toIntOrNull() ?: item.optInt("port", 0)
                    if (ip.isNotBlank() && port in 1..65535) {
                        add(ip to port)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchProxiflyCountryList(countryCode: String): List<Pair<String, Int>> {
        return try {
            val url = "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/countries/$countryCode/data.json"
            val conn = (URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                connectTimeout = 4_500
                readTimeout = 4_500
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val arr = JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val protocol = item.optString("protocol", "").lowercase(Locale.US)
                    if (protocol == "http" || protocol == "https") {
                        val ip = item.optString("ip", "").trim()
                        val port = item.optInt("port", 0)
                        if (ip.isNotBlank() && port in 1..65535) {
                            add(ip to port)
                        }
                    }
                }
            }.take(20)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseHostPort(rawLine: String): Pair<String, Int>? {
        val clean = rawLine.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
        val parts = clean.split(":")
        val host = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
        return if (host.isNotBlank() && port != null && port in 1..65535) host to port else null
    }

    private suspend fun verifyProxyRelaysConcurrently(
        candidates: List<Pair<String, Int>>,
        maxSuccess: Int
    ): List<Pair<String, Int>> = coroutineScope {
        if (candidates.isEmpty()) return@coroutineScope emptyList()
        val gate = Semaphore(12)
        val probeResults = candidates.map { pair ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val start = System.currentTimeMillis()
                    if (probeHttpsRelay(pair.first, pair.second)) {
                        pair to (System.currentTimeMillis() - start)
                    } else {
                        null
                    }
                }
            }
        }.awaitAll()

        probeResults
            .filterNotNull()
            .sortedBy { it.second }
            .map { it.first }
            .take(maxSuccess)
    }

    private fun probeHttpsRelay(host: String, port: Int): Boolean {
        if (!isTcpReachable(host, port)) return false
        return try {
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
            val conn = URL("https://api.ipify.org?format=json").openConnection(proxy) as HttpURLConnection
            conn.connectTimeout = 3_000
            conn.readTimeout = 3_000
            conn.setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            val ok = conn.responseCode in 200..299
            conn.disconnect()
            ok
        } catch (_: Exception) {
            false
        }
    }

    private fun isTcpReachable(host: String, port: Int): Boolean {
        return try {
            Socket().use { socket ->
                VeltoVpnService.protectSocket(socket)
                socket.connect(InetSocketAddress(host, port), 1_600)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun applyProcessProxy(host: String, port: Int) {
        if (host.isBlank() || port !in 1..65535) return
        runCatching {
            System.setProperty("http.proxyHost", host)
            System.setProperty("http.proxyPort", port.toString())
            System.setProperty("https.proxyHost", host)
            System.setProperty("https.proxyPort", port.toString())
            System.setProperty("http.nonProxyHosts", "localhost|127.0.0.1")

            ProxySelector.setDefault(object : ProxySelector() {
                private val localHttpProxy = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))

                override fun select(uri: URI?): List<Proxy> {
                    val scheme = uri?.scheme?.lowercase(Locale.US).orEmpty()
                    val targetHost = uri?.host?.lowercase(Locale.US).orEmpty()
                    if (targetHost == "127.0.0.1" || targetHost == "localhost" ||
                        targetHost.contains("proxyscrape.com") ||
                        targetHost.contains("geonode.com") ||
                        targetHost.contains("jsdelivr.net")
                    ) {
                        return listOf(Proxy.NO_PROXY)
                    }
                    return if (scheme == "http" || scheme == "https") {
                        localHttpProxy
                    } else {
                        defaultProxySelector?.select(uri) ?: listOf(Proxy.NO_PROXY)
                    }
                }

                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: java.io.IOException?) {
                    defaultProxySelector?.connectFailed(uri, sa, ioe)
                }
            })
        }
    }

    private fun clearProcessProxy() {
        runCatching {
            System.clearProperty("http.proxyHost")
            System.clearProperty("http.proxyPort")
            System.clearProperty("https.proxyHost")
            System.clearProperty("https.proxyPort")
            System.clearProperty("http.nonProxyHosts")
            ProxySelector.setDefault(defaultProxySelector)
        }
    }
}
