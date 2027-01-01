package com.example.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.example.model.LiveIpInfo
import com.example.model.VpnConnectionStatus
import com.example.model.VpnCountryServer
import com.example.model.VpnServerNode
import com.example.model.VpnState
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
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
        VpnCountryServer(
            code = "US", countryName = "United States", city = "New York", flagEmoji = "🇺🇸",
            dnsPrimary = "1.1.1.1", dnsSecondary = "8.8.8.8", virtualIpLabel = "104.28.42.19", latencyMs = 28,
            nodes = listOf(
                VpnServerNode("us_nyc", "New York · East", "104.28.42.19", "1.1.1.1", 28),
                VpnServerNode("us_lax", "Los Angeles · West", "172.67.188.41", "8.8.8.8", 34),
                VpnServerNode("us_ord", "Chicago · Central", "198.41.209.112", "1.0.0.1", 31),
                VpnServerNode("us_mia", "Miami · South", "162.159.135.42", "9.9.9.9", 37)
            )
        ),
        VpnCountryServer(
            code = "GB", countryName = "United Kingdom", city = "London", flagEmoji = "🇬🇧",
            dnsPrimary = "9.9.9.9", dnsSecondary = "1.1.1.1", virtualIpLabel = "185.86.151.11", latencyMs = 44,
            nodes = listOf(
                VpnServerNode("gb_lhr", "London · Core", "185.86.151.11", "9.9.9.9", 44),
                VpnServerNode("gb_man", "Manchester", "185.199.109.153", "1.1.1.1", 49),
                VpnServerNode("gb_edi", "Edinburgh", "195.206.105.78", "9.9.9.10", 53)
            )
        ),
        VpnCountryServer(
            code = "DE", countryName = "Germany", city = "Frankfurt", flagEmoji = "🇩🇪",
            dnsPrimary = "9.9.9.10", dnsSecondary = "1.0.0.1", virtualIpLabel = "185.199.108.153", latencyMs = 52,
            nodes = listOf(
                VpnServerNode("de_fra", "Frankfurt · IX", "185.199.108.153", "9.9.9.10", 52),
                VpnServerNode("de_ber", "Berlin", "141.98.10.220", "1.0.0.1", 56),
                VpnServerNode("de_muc", "Munich", "194.36.26.84", "9.9.9.9", 59)
            )
        ),
        VpnCountryServer(
            code = "JP", countryName = "Japan", city = "Tokyo", flagEmoji = "🇯🇵",
            dnsPrimary = "1.1.1.1", dnsSecondary = "8.8.4.4", virtualIpLabel = "103.21.244.8", latencyMs = 68,
            nodes = listOf(
                VpnServerNode("jp_nrt", "Tokyo · Shinjuku", "103.21.244.8", "1.1.1.1", 68),
                VpnServerNode("jp_kix", "Osaka · West", "103.22.200.14", "8.8.4.4", 74),
                VpnServerNode("jp_fuk", "Fukuoka", "133.167.42.91", "1.0.0.1", 79)
            )
        ),
        VpnCountryServer(
            code = "SG", countryName = "Singapore", city = "Singapore", flagEmoji = "🇸🇬",
            dnsPrimary = "1.0.0.1", dnsSecondary = "9.9.9.9", virtualIpLabel = "103.249.101.42", latencyMs = 49,
            nodes = listOf(
                VpnServerNode("sg_sin1", "Singapore · Central", "103.249.101.42", "1.0.0.1", 49),
                VpnServerNode("sg_sin2", "Singapore · Marina", "103.168.144.22", "9.9.9.9", 52),
                VpnServerNode("sg_sin3", "Singapore · Jurong", "175.41.158.99", "1.1.1.1", 56)
            )
        ),
        VpnCountryServer(
            code = "CA", countryName = "Canada", city = "Toronto", flagEmoji = "🇨🇦",
            dnsPrimary = "1.1.1.1", dnsSecondary = "8.8.8.8", virtualIpLabel = "192.206.151.131", latencyMs = 36,
            nodes = listOf(
                VpnServerNode("ca_yyz", "Toronto", "192.206.151.131", "1.1.1.1", 36),
                VpnServerNode("ca_yvr", "Vancouver", "199.167.29.66", "8.8.8.8", 43),
                VpnServerNode("ca_yul", "Montreal", "158.69.118.42", "9.9.9.9", 39)
            )
        ),
        VpnCountryServer(
            code = "NL", countryName = "Netherlands", city = "Amsterdam", flagEmoji = "🇳🇱",
            dnsPrimary = "9.9.9.9", dnsSecondary = "1.0.0.1", virtualIpLabel = "185.220.101.4", latencyMs = 55,
            nodes = listOf(
                VpnServerNode("nl_ams1", "Amsterdam · AMS-IX", "185.220.101.4", "9.9.9.9", 55),
                VpnServerNode("nl_ams2", "Amsterdam · North", "185.107.56.210", "1.0.0.1", 58),
                VpnServerNode("nl_rtm", "Rotterdam", "193.29.187.44", "1.1.1.1", 61)
            )
        ),
        VpnCountryServer(
            code = "FR", countryName = "France", city = "Paris", flagEmoji = "🇫🇷",
            dnsPrimary = "1.1.1.1", dnsSecondary = "9.9.9.10", virtualIpLabel = "51.158.111.24", latencyMs = 58,
            nodes = listOf(
                VpnServerNode("fr_cdg", "Paris · Seine", "51.158.111.24", "1.1.1.1", 58),
                VpnServerNode("fr_mrs", "Marseille", "163.172.168.77", "9.9.9.10", 64),
                VpnServerNode("fr_lys", "Lyon", "51.91.110.18", "1.0.0.1", 62)
            )
        ),
        VpnCountryServer(
            code = "AU", countryName = "Australia", city = "Sydney", flagEmoji = "🇦🇺",
            dnsPrimary = "1.0.0.1", dnsSecondary = "8.8.8.8", virtualIpLabel = "103.4.96.18", latencyMs = 94,
            nodes = listOf(
                VpnServerNode("au_syd", "Sydney · Harbour", "103.4.96.18", "1.0.0.1", 94),
                VpnServerNode("au_mel", "Melbourne", "103.252.115.60", "8.8.8.8", 99),
                VpnServerNode("au_per", "Perth", "139.99.210.81", "1.1.1.1", 112)
            )
        ),
        VpnCountryServer(
            code = "IN", countryName = "India", city = "Mumbai", flagEmoji = "🇮🇳",
            dnsPrimary = "1.1.1.1", dnsSecondary = "8.8.8.8", virtualIpLabel = "103.102.166.224", latencyMs = 39,
            nodes = listOf(
                VpnServerNode("in_bom", "Mumbai · West", "103.102.166.224", "1.1.1.1", 39),
                VpnServerNode("in_del", "New Delhi · NCR", "103.151.108.90", "8.8.8.8", 46),
                VpnServerNode("in_blr", "Bengaluru", "103.133.214.12", "1.0.0.1", 43)
            )
        ),
        VpnCountryServer(
            code = "CH", countryName = "Switzerland", city = "Zurich", flagEmoji = "🇨🇭",
            dnsPrimary = "9.9.9.9", dnsSecondary = "1.1.1.1", virtualIpLabel = "185.107.80.92", latencyMs = 54,
            nodes = listOf(
                VpnServerNode("ch_zrh", "Zurich · Vault", "185.107.80.92", "9.9.9.9", 54),
                VpnServerNode("ch_gva", "Geneva", "194.230.148.55", "1.1.1.1", 59)
            )
        ),
        VpnCountryServer(
            code = "BR", countryName = "Brazil", city = "Sao Paulo", flagEmoji = "🇧🇷",
            dnsPrimary = "1.1.1.1", dnsSecondary = "8.8.8.8", virtualIpLabel = "177.54.148.32", latencyMs = 88,
            nodes = listOf(
                VpnServerNode("br_gru", "Sao Paulo", "177.54.148.32", "1.1.1.1", 88),
                VpnServerNode("br_gig", "Rio de Janeiro", "191.243.197.14", "8.8.8.8", 95)
            )
        )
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
        ConcurrentHashMap<String, List<ProxyRelayEndpoint>>()
    }

    private val _state = MutableStateFlow(
        VpnState(
            selectedCountry = availableCountries.first(),
            selectedNodeId = availableCountries.first().nodes.firstOrNull()?.id.orEmpty()
        )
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

    private const val PREFS_NAME = "velto_vpn_prefs"
    private const val KEY_BYPASS_DOMAINS = "bypass_domains"

    @Volatile
    private var bypassDomainSet: Set<String> = emptySet()

    fun initBypassRules(context: Context) {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_BYPASS_DOMAINS, emptySet())
            .orEmpty()
        val normalized = raw.mapNotNull { normalizeBypassDomain(it) }.distinct().sorted()
        bypassDomainSet = normalized.toSet()
        _state.update { it.copy(bypassDomains = normalized) }
    }

    fun addBypassDomain(rawDomain: String, context: Context? = null): Boolean {
        val clean = normalizeBypassDomain(rawDomain) ?: return false
        val next = (bypassDomainSet + clean).sorted()
        bypassDomainSet = next.toSet()
        _state.update { it.copy(bypassDomains = next) }
        context?.applicationContext
            ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putStringSet(KEY_BYPASS_DOMAINS, bypassDomainSet)
            ?.apply()
        return true
    }

    fun removeBypassDomain(rawDomain: String, context: Context? = null) {
        val clean = normalizeBypassDomain(rawDomain) ?: rawDomain.trim().lowercase(Locale.US)
        val next = bypassDomainSet.filterNot { it == clean }.sorted()
        bypassDomainSet = next.toSet()
        _state.update { it.copy(bypassDomains = next) }
        context?.applicationContext
            ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putStringSet(KEY_BYPASS_DOMAINS, bypassDomainSet)
            ?.apply()
    }

    fun setBypassDomainsForTest(domains: List<String>) {
        val normalized = domains.mapNotNull { normalizeBypassDomain(it) }.distinct().sorted()
        bypassDomainSet = normalized.toSet()
        _state.update { it.copy(bypassDomains = normalized) }
    }

    fun isHostBypassed(host: String): Boolean {
        val cleanHost = host.trim().lowercase(Locale.US).removePrefix("www.")
        if (cleanHost.isEmpty() || bypassDomainSet.isEmpty()) return false
        return bypassDomainSet.any { rule ->
            cleanHost == rule || cleanHost.endsWith(".$rule")
        }
    }

    private fun normalizeBypassDomain(raw: String): String? {
        val stripped = raw.trim().lowercase(Locale.US)
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore(':')
            .removePrefix("www.")
            .trim('.')
        if (stripped.length < 3 || !stripped.contains('.') || stripped.contains(' ')) return null
        return stripped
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
            val defaultNode = country.nodes.firstOrNull()
            val nextNodeId = if (switchingCountry || country.nodes.none { it.id == current.selectedNodeId }) {
                defaultNode?.id.orEmpty()
            } else {
                current.selectedNodeId
            }
            current.copy(
                selectedCountry = country,
                selectedNodeId = nextNodeId,
                customProxyHost = if (clearAutoRelay) "" else current.customProxyHost,
                customProxyPort = if (clearAutoRelay) "" else current.customProxyPort,
                isAutoDiscoveredRelay = if (clearAutoRelay) false else current.isAutoDiscoveredRelay,
                relayProtocolLabel = if (clearAutoRelay) "" else current.relayProtocolLabel,
                discoveredRelays = if (switchingCountry) {
                    cachedCountryRelays[country.code].orEmpty().map { it.displayLabel }
                } else {
                    current.discoveredRelays
                },
                statusNote = if (current.status == VpnConnectionStatus.CONNECTED) {
                    "Switching tunnel to ${country.flagEmoji} ${country.countryName}..."
                } else {
                    "Ready to connect via ${country.flagEmoji} ${country.countryName} (${defaultNode?.city ?: country.city})"
                }
            )
        }
    }

    fun selectServerNode(context: Context, country: VpnCountryServer, node: VpnServerNode) {
        val updatedCountry = country.copy(
            city = node.city,
            dnsPrimary = node.dnsPrimary,
            virtualIpLabel = node.ipLabel,
            latencyMs = node.latencyMs
        )
        _state.update { current ->
            current.copy(
                selectedCountry = updatedCountry,
                selectedNodeId = node.id,
                customProxyHost = if (current.selectedCountry.code != country.code && current.isAutoDiscoveredRelay) "" else current.customProxyHost,
                customProxyPort = if (current.selectedCountry.code != country.code && current.isAutoDiscoveredRelay) "" else current.customProxyPort,
                statusNote = "Selected ${country.flagEmoji} ${node.city} (${node.ipLabel})"
            )
        }
        val activeStatus = _state.value.status
        if (activeStatus == VpnConnectionStatus.CONNECTED || activeStatus == VpnConnectionStatus.CONNECTING) {
            startVpn(context, countryOverride = updatedCountry)
        }
    }

    fun activateDiscoveredRelay(context: Context, relayLabel: String) {
        val selectedCode = _state.value.selectedCountry.code
        val pool = cachedCountryRelays[selectedCode].orEmpty() +
            cachedCountryRelays.values.flatten()
        val chosen = pool.firstOrNull { it.displayLabel == relayLabel } ?: return
        val reordered = listOf(chosen) + pool.filterNot {
            it.protocol == chosen.protocol && it.host == chosen.host && it.port == chosen.port
        }.distinctBy { "${it.protocol.name}:${it.host}:${it.port}" }.take(5)

        managerScope.launch {
            val country = availableCountries.firstOrNull { it.code.equals(chosen.countryCode, true) }
                ?: _state.value.selectedCountry
            val localPort = localProxyServer.startOrUpdateEndpoints(reordered)
            applyProcessProxy("127.0.0.1", localPort)
            _state.update {
                it.copy(
                    selectedCountry = country,
                    customProxyHost = chosen.host,
                    customProxyPort = chosen.port.toString(),
                    isAutoDiscoveredRelay = true,
                    isExitRelayActive = true,
                    activeRelayCount = reordered.size,
                    localProxyPort = localPort,
                    relayProtocolLabel = chosen.protocol.label,
                    statusNote = "Switched exit IP to ${chosen.exitIp.ifBlank { chosen.host }} (${chosen.protocol.label})"
                )
            }
            if (_state.value.status == VpnConnectionStatus.CONNECTED) {
                launchVpnService(
                    context = context.applicationContext,
                    country = country,
                    proxyHost = "127.0.0.1",
                    proxyPort = localPort,
                    relayCount = reordered.size,
                    exitHostLabel = "${chosen.exitIp.ifBlank { chosen.host }} (${chosen.protocol.label})"
                )
                delay(400L)
                refreshLivePublicIp()
            }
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
                relayProtocolLabel = "",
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
                    "Scanning SOCKS5 / SOCKS4 / HTTPS exit relays in ${country.flagEmoji} ${country.countryName}..."
                }
            )
        }

        connectJob = managerScope.launch {
            try {
                // Capture true direct ISP IP first so we guarantee exit relays change the public IP
                val baselineDirectIp = ensureDirectBaselineIp()
                val relays: List<ProxyRelayEndpoint>
                val isAutoRelay: Boolean
                var resolvedCountry = country

                if (hasManualCustomProxy) {
                    val host = initialSnapshot.customProxyHost.trim()
                    val port = initialSnapshot.customProxyPort.toInt()
                    val probeCandidates = listOf(
                        ProxyRelayEndpoint(host, port, RelayProtocol.HTTP, countryCode = country.code),
                        ProxyRelayEndpoint(host, port, RelayProtocol.SOCKS5, countryCode = country.code),
                        ProxyRelayEndpoint(host, port, RelayProtocol.SOCKS4, countryCode = country.code)
                    )
                    val verified = verifyRelayEndpointsConcurrently(
                        candidates = probeCandidates,
                        directPublicIp = baselineDirectIp,
                        maxSuccess = 1
                    )
                    relays = verified
                    isAutoRelay = false
                    if (relays.isEmpty()) {
                        localProxyServer.stop()
                        clearProcessProxy()
                        _state.update {
                            it.copy(
                                status = VpnConnectionStatus.DISCONNECTED,
                                isFetchingRelay = false,
                                isExitRelayActive = false,
                                activeRelayCount = 0,
                                localProxyPort = 0,
                                statusNote = "Gateway $host:$port failed verification or did not change your public IP. Check host/port or try Global Fast Relay."
                            )
                        }
                        return@launch
                    }
                } else {
                    val countryRelays = discoverVerifiedCountryRelays(
                        countryCode = country.code,
                        directPublicIp = baselineDirectIp
                    )
                    if (countryRelays.isNotEmpty()) {
                        relays = countryRelays
                        isAutoRelay = true
                    } else {
                        relays = emptyList()
                        isAutoRelay = false
                    }
                }

                if (relays.isNotEmpty()) {
                    val localPort = localProxyServer.startOrUpdateEndpoints(relays)
                    applyProcessProxy("127.0.0.1", localPort)
                    val primary = relays.first()
                    val relayLabels = relays.map { it.displayLabel }
                    _state.update {
                        it.copy(
                            selectedCountry = resolvedCountry,
                            isFetchingRelay = false,
                            customProxyHost = primary.host,
                            customProxyPort = primary.port.toString(),
                            isAutoDiscoveredRelay = isAutoRelay,
                            isExitRelayActive = true,
                            activeRelayCount = relays.size,
                            localProxyPort = localPort,
                            relayProtocolLabel = primary.protocol.label,
                            discoveredRelays = relayLabels
                        )
                    }
                    val exitLabel = if (primary.exitIp.isNotBlank()) {
                        "${primary.exitIp} (${primary.protocol.label})"
                    } else {
                        "${primary.host}:${primary.port} (${primary.protocol.label})"
                    }
                    launchVpnService(
                        context = appContext,
                        country = resolvedCountry,
                        proxyHost = "127.0.0.1",
                        proxyPort = localPort,
                        relayCount = relays.size,
                        exitHostLabel = exitLabel
                    )
                } else {
                    localProxyServer.stop()
                    clearProcessProxy()
                    _state.update {
                        it.copy(
                            status = VpnConnectionStatus.DISCONNECTED,
                            isFetchingRelay = false,
                            customProxyHost = "",
                            customProxyPort = "",
                            isAutoDiscoveredRelay = false,
                            isExitRelayActive = false,
                            activeRelayCount = 0,
                            localProxyPort = 0,
                            relayProtocolLabel = "",
                            discoveredRelays = emptyList(),
                            statusNote = "No verified ${resolvedCountry.countryName} exit relay responded. Tap Fast Global Relay or enter a custom proxy to change your IP."
                        )
                    }
                    return@launch
                }

                delay(650L)
                refreshLivePublicIp()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onServiceError(e.localizedMessage ?: "Failed to establish VPN tunnel.")
            }
        }
    }

    fun connectAnyFastRelay(context: Context) {
        val appContext = context.applicationContext
        connectJob?.cancel()
        _state.update {
            it.copy(
                status = VpnConnectionStatus.CONNECTING,
                isFetchingRelay = true,
                statusNote = "Scanning global SOCKS5 / HTTPS exit nodes across all regions..."
            )
        }

        connectJob = managerScope.launch {
            try {
                val baselineDirectIp = ensureDirectBaselineIp()
                val probeOrder = listOf(
                    _state.value.selectedCountry.code,
                    "US", "DE", "GB", "SG", "NL", "JP", "CA", "FR"
                ).distinct()

                var bestRelays: List<ProxyRelayEndpoint> = emptyList()
                var matchedCountry = _state.value.selectedCountry
                for (code in probeOrder) {
                    val found = discoverVerifiedCountryRelays(code, baselineDirectIp)
                    if (found.isNotEmpty()) {
                        bestRelays = found
                        matchedCountry = availableCountries.firstOrNull { it.code == code } ?: matchedCountry
                        break
                    }
                }

                if (bestRelays.isNotEmpty()) {
                    val localPort = localProxyServer.startOrUpdateEndpoints(bestRelays)
                    applyProcessProxy("127.0.0.1", localPort)
                    val primary = bestRelays.first()
                    _state.update {
                        it.copy(
                            selectedCountry = matchedCountry,
                            selectedNodeId = matchedCountry.nodes.firstOrNull()?.id.orEmpty(),
                            isFetchingRelay = false,
                            customProxyHost = primary.host,
                            customProxyPort = primary.port.toString(),
                            isAutoDiscoveredRelay = true,
                            isExitRelayActive = true,
                            activeRelayCount = bestRelays.size,
                            localProxyPort = localPort,
                            relayProtocolLabel = primary.protocol.label,
                            discoveredRelays = bestRelays.map { ep -> ep.displayLabel }
                        )
                    }
                    val exitLabel = if (primary.exitIp.isNotBlank()) {
                        "${primary.exitIp} (${primary.protocol.label})"
                    } else {
                        "${primary.host}:${primary.port} (${primary.protocol.label})"
                    }
                    launchVpnService(
                        context = appContext,
                        country = matchedCountry,
                        proxyHost = "127.0.0.1",
                        proxyPort = localPort,
                        relayCount = bestRelays.size,
                        exitHostLabel = exitLabel
                    )
                    delay(650L)
                    refreshLivePublicIp()
                } else {
                    _state.update {
                        it.copy(
                            status = VpnConnectionStatus.DISCONNECTED,
                            isFetchingRelay = false,
                            isExitRelayActive = false,
                            statusNote = "No public exit relay responded on this network. Enter a custom proxy or retry later."
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onServiceError(e.localizedMessage ?: "Global relay scan failed.")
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
        _state.update {
            val matched = if (it.selectedCountry.code == countryCode) {
                it.selectedCountry
            } else {
                availableCountries.firstOrNull { c -> c.code == countryCode } ?: it.selectedCountry
            }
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
                relayProtocolLabel = "",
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
                relayProtocolLabel = "",
                connectedSinceMs = 0L,
                statusNote = message
            )
        }
    }

    private fun ensureDirectBaselineIp(): String {
        val cached = _state.value.directPublicIp
        if (cached.isNotBlank() && cached != "Checking..." && cached != "Offline") {
            return cached
        }
        val direct = queryIpViaCloudflareTrace(Proxy.NO_PROXY)?.ip
            ?: queryIpAcrossEndpoints(Proxy.NO_PROXY)?.ipAddress.orEmpty()
        if (direct.isNotBlank()) {
            _state.update { it.copy(directPublicIp = direct) }
        }
        return direct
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
            if (snapshot.directPublicIp.isBlank() && tunnelProxy == null) {
                val directInfo = queryIpViaCloudflareTrace(Proxy.NO_PROXY)
                if (directInfo != null && directInfo.ip.isNotBlank()) {
                    _state.update { it.copy(directPublicIp = directInfo.ip) }
                }
            }

            val primaryResult = if (tunnelProxy != null) {
                val traceIp = queryIpViaCloudflareTrace(tunnelProxy)
                val geoInfo = queryIpAcrossEndpoints(tunnelProxy)
                when {
                    geoInfo != null -> geoInfo
                    traceIp != null -> LiveIpInfo(
                        ipAddress = traceIp.ip,
                        country = countryDisplayName(traceIp.loc),
                        city = "Exit Relay",
                        isp = snapshot.relayProtocolLabel.ifBlank { "Velto Exit Tunnel" },
                        isLoading = false
                    )
                    else -> null
                }
            } else {
                queryIpAcrossEndpoints(Proxy.NO_PROXY)
            }

            if (primaryResult != null) {
                if (tunnelProxy == null && primaryResult.ipAddress.isNotBlank()) {
                    _state.update { it.copy(directPublicIp = primaryResult.ipAddress) }
                }
                primaryResult
            } else if (tunnelProxy != null) {
                val direct = queryIpAcrossEndpoints(Proxy.NO_PROXY)
                direct?.copy(
                    errorMessage = "Exit relay ${snapshot.customProxyHost}:${snapshot.customProxyPort} timed out. Tap Scan ${snapshot.selectedCountry.code} IPs or Global Fast Relay."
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

    private data class TraceIpResult(val ip: String, val loc: String)

    private fun queryIpViaCloudflareTrace(proxy: Proxy): TraceIpResult? {
        return try {
            val conn = (URL("https://speed.cloudflare.com/cdn-cgi/trace").openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 4_500
                readTimeout = 4_500
                useCaches = false
                setRequestProperty("User-Agent", "VeltoBrowser/1.2")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val map = hashMapOf<String, String>()
            conn.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) {
                        map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                    }
                }
            }
            conn.disconnect()
            val ip = map["ip"].orEmpty().trim()
            if (ip.isBlank()) null else TraceIpResult(ip, map["loc"].orEmpty().trim())
        } catch (_: Exception) {
            null
        }
    }

    private fun countryDisplayName(code: String): String {
        if (code.isBlank()) return ""
        return runCatching {
            Locale("", code.uppercase(Locale.US)).displayCountry.ifBlank { code }
        }.getOrDefault(code)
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
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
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
                countryDisplayName(rawCountry)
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
            conn.connectTimeout = 4_000
            conn.readTimeout = 4_000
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
                statusNote = "Scanning live ${country.flagEmoji} ${country.countryName} SOCKS5 / HTTPS IPs..."
            )
        }

        val verified = withContext(Dispatchers.IO) {
            val baseline = ensureDirectBaselineIp()
            discoverVerifiedCountryRelays(country.code, baseline, skipCache = true)
        }

        return if (verified.isNotEmpty()) {
            val primary = verified.first()
            val exitLabel = primary.exitIp.ifBlank { primary.host }
            val message = "Found ${verified.size} live ${country.flagEmoji} IP(s) · Exit $exitLabel (${primary.protocol.label})"
            val labels = verified.map { it.displayLabel }
            val currentStatus = _state.value.status
            if (currentStatus == VpnConnectionStatus.CONNECTED) {
                val localPort = localProxyServer.startOrUpdateEndpoints(verified)
                applyProcessProxy("127.0.0.1", localPort)
                _state.update {
                    it.copy(
                        isFetchingRelay = false,
                        customProxyHost = primary.host,
                        customProxyPort = primary.port.toString(),
                        isAutoDiscoveredRelay = true,
                        isExitRelayActive = true,
                        activeRelayCount = verified.size,
                        localProxyPort = localPort,
                        relayProtocolLabel = primary.protocol.label,
                        discoveredRelays = labels,
                        statusNote = message
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isFetchingRelay = false,
                        customProxyHost = primary.host,
                        customProxyPort = primary.port.toString(),
                        isAutoDiscoveredRelay = true,
                        activeRelayCount = verified.size,
                        relayProtocolLabel = primary.protocol.label,
                        discoveredRelays = labels,
                        statusNote = message
                    )
                }
            }
            message
        } else {
            val message = "No live ${country.countryName} exit IP responded right now. Try Fast Global Relay or another country."
            _state.update {
                it.copy(
                    isFetchingRelay = false,
                    discoveredRelays = emptyList(),
                    statusNote = message
                )
            }
            message
        }
    }

    private suspend fun discoverVerifiedCountryRelays(
        countryCode: String,
        directPublicIp: String,
        skipCache: Boolean = false
    ): List<ProxyRelayEndpoint> = coroutineScope {
        val codeUpper = countryCode.uppercase(Locale.US)
        if (!skipCache) {
            val cached = cachedCountryRelays[codeUpper].orEmpty()
            if (cached.isNotEmpty()) {
                val quickVerified = verifyRelayEndpointsConcurrently(
                    candidates = cached,
                    directPublicIp = directPublicIp,
                    maxSuccess = 4
                )
                if (quickVerified.isNotEmpty()) {
                    cachedCountryRelays[codeUpper] = quickVerified
                    return@coroutineScope quickVerified
                }
            }
        }

        val sourceJobs = listOf(
            async(Dispatchers.IO) {
                fetchPlainTextProxyList(
                    "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=5000&country=$codeUpper",
                    RelayProtocol.SOCKS5,
                    codeUpper
                )
            },
            async(Dispatchers.IO) {
                fetchPlainTextProxyList(
                    "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=$codeUpper&ssl=yes&anonymity=all",
                    RelayProtocol.HTTP,
                    codeUpper
                )
            },
            async(Dispatchers.IO) {
                fetchPlainTextProxyList(
                    "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks4&timeout=5000&country=$codeUpper",
                    RelayProtocol.SOCKS4,
                    codeUpper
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
            .distinctBy { "${it.protocol.name}:${it.host}:${it.port}" }
            .take(48)

        val verified = verifyRelayEndpointsConcurrently(
            candidates = candidates,
            directPublicIp = directPublicIp,
            maxSuccess = 4
        )
        if (verified.isNotEmpty()) {
            cachedCountryRelays[codeUpper] = verified
        }
        verified
    }

    private fun fetchPlainTextProxyList(
        urlString: String,
        protocol: RelayProtocol,
        countryCode: String
    ): List<ProxyRelayEndpoint> {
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
            lines.mapNotNull { line ->
                parseHostPort(line)?.let { (h, p) ->
                    ProxyRelayEndpoint(host = h, port = p, protocol = protocol, countryCode = countryCode)
                }
            }.take(20)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchGeonodeProxyList(countryCode: String): List<ProxyRelayEndpoint> {
        return try {
            val url =
                "https://proxylist.geonode.com/api/proxy-list?limit=25&page=1&sort_by=lastChecked&sort_type=desc&country=$countryCode&protocols=socks5%2Csocks4%2Chttp%2Chttps"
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
                    val protArr = item.optJSONArray("protocols")
                    val protStr = protArr?.optString(0).orEmpty().lowercase(Locale.US)
                    val prot = when (protStr) {
                        "socks5" -> RelayProtocol.SOCKS5
                        "socks4" -> RelayProtocol.SOCKS4
                        else -> RelayProtocol.HTTP
                    }
                    if (ip.isNotBlank() && port in 1..65535) {
                        add(ProxyRelayEndpoint(host = ip, port = port, protocol = prot, countryCode = countryCode))
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchProxiflyCountryList(countryCode: String): List<ProxyRelayEndpoint> {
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
                    val protocolStr = item.optString("protocol", "").lowercase(Locale.US)
                    val protocol = when (protocolStr) {
                        "socks5" -> RelayProtocol.SOCKS5
                        "socks4" -> RelayProtocol.SOCKS4
                        "http", "https" -> RelayProtocol.HTTP
                        else -> null
                    } ?: continue
                    val ip = item.optString("ip", "").trim()
                    val port = item.optInt("port", 0)
                    if (ip.isNotBlank() && port in 1..65535) {
                        add(ProxyRelayEndpoint(host = ip, port = port, protocol = protocol, countryCode = countryCode))
                    }
                }
            }.take(24)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseHostPort(rawLine: String): Pair<String, Int>? {
        val clean = rawLine.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .removePrefix("socks5://")
            .removePrefix("socks4://")
            .substringBefore("/")
        val parts = clean.split(":")
        val host = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
        return if (host.isNotBlank() && port != null && port in 1..65535) host to port else null
    }

    private suspend fun verifyRelayEndpointsConcurrently(
        candidates: List<ProxyRelayEndpoint>,
        directPublicIp: String,
        maxSuccess: Int
    ): List<ProxyRelayEndpoint> = coroutineScope {
        if (candidates.isEmpty()) return@coroutineScope emptyList()
        val gate = Semaphore(20)
        val probeResults = candidates.map { endpoint ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val start = System.currentTimeMillis()
                    val verified = probeRelayWithRealTlsExitIp(endpoint, directPublicIp)
                    if (verified != null) {
                        verified to (System.currentTimeMillis() - start)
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
            .distinctBy { it.exitIp.ifBlank { "${it.host}:${it.port}" } }
            .take(maxSuccess)
    }

    /**
     * Proves the candidate relay works end-to-end by tunneling TLS to speed.cloudflare.com/cdn-cgi/trace,
     * reading the resulting external exit IP, and confirming it actually differs from the user's ISP IP.
     */
    private fun probeRelayWithRealTlsExitIp(
        endpoint: ProxyRelayEndpoint,
        directPublicIp: String
    ): ProxyRelayEndpoint? {
        val tunnel = LocalVpnProxyServer.openTunnelThroughRelay(
            endpoint = endpoint,
            targetHost = "speed.cloudflare.com",
            targetPort = 443,
            protectSocket = { sock -> VeltoVpnService.protectSocket(sock) }
        ) ?: return null

        return try {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = sslFactory.createSocket(tunnel.socket, "speed.cloudflare.com", 443, true) as SSLSocket
            ssl.use { tlsSocket ->
                tlsSocket.soTimeout = 4_200
                tlsSocket.startHandshake()

                val req = (
                    "GET /cdn-cgi/trace HTTP/1.1\r\n" +
                        "Host: speed.cloudflare.com\r\n" +
                        "User-Agent: VeltoBrowser/1.2\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(Charsets.ISO_8859_1)
                tlsSocket.outputStream.write(req)
                tlsSocket.outputStream.flush()

                val reader = BufferedReader(InputStreamReader(tlsSocket.inputStream, Charsets.UTF_8))
                var exitIp = ""
                var exitLoc = ""
                var statusOk = false
                var lineCount = 0
                while (lineCount < 40) {
                    val line = reader.readLine() ?: break
                    lineCount++
                    if (lineCount == 1 && (line.contains("200") || line.contains("HTTP/"))) {
                        statusOk = line.contains("200")
                    }
                    if (line.startsWith("ip=")) {
                        exitIp = line.substringAfter("ip=").trim()
                    } else if (line.startsWith("loc=")) {
                        exitLoc = line.substringAfter("loc=").trim()
                    }
                }
                if (!statusOk || exitIp.isBlank()) return null
                if (directPublicIp.isNotBlank() && exitIp == directPublicIp) {
                    return null
                }
                endpoint.copy(
                    exitIp = exitIp,
                    countryCode = exitLoc.ifBlank { endpoint.countryCode }
                )
            }
        } catch (_: Exception) {
            runCatching { tunnel.socket.close() }
            null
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
