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
import java.net.Socket
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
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

    private val _state = MutableStateFlow(
        VpnState(selectedCountry = availableCountries.first())
    )
    val state: StateFlow<VpnState> = _state.asStateFlow()

    fun selectCountry(country: VpnCountryServer) {
        _state.update {
            it.copy(
                selectedCountry = country,
                statusNote = if (it.status == VpnConnectionStatus.CONNECTED) {
                    "Tap Reconnect to switch tunnel to ${country.countryName}"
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
                customProxyPort = port.filter { ch -> ch.isDigit() }.take(5)
            )
        }
    }

    fun clearCustomProxy() {
        _state.update {
            it.copy(
                customProxyHost = "",
                customProxyPort = "",
                statusNote = "Using direct Velto Shield Tunnel + Country DNS"
            )
        }
    }

    fun prepareVpnIntent(context: Context): Intent? =
        runCatching { VpnService.prepare(context) }.getOrNull()

    fun startVpn(context: Context) {
        val snapshot = _state.value
        val country = snapshot.selectedCountry
        val portInt = snapshot.customProxyPort.toIntOrNull() ?: country.proxyPort
        val host = snapshot.customProxyHost.ifBlank { country.proxyHost }

        _state.update {
            it.copy(
                status = VpnConnectionStatus.CONNECTING,
                statusNote = "Establishing Android VPN tunnel to ${country.countryName}..."
            )
        }

        val intent = Intent(context, VeltoVpnService::class.java).apply {
            action = VeltoVpnService.ACTION_CONNECT
            putExtra(VeltoVpnService.EXTRA_COUNTRY_CODE, country.code)
            putExtra(VeltoVpnService.EXTRA_COUNTRY_NAME, country.countryName)
            putExtra(VeltoVpnService.EXTRA_CITY, country.city)
            putExtra(VeltoVpnService.EXTRA_DNS_PRIMARY, country.dnsPrimary)
            putExtra(VeltoVpnService.EXTRA_DNS_SECONDARY, country.dnsSecondary)
            putExtra(VeltoVpnService.EXTRA_PROXY_HOST, host)
            putExtra(VeltoVpnService.EXTRA_PROXY_PORT, portInt)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopVpn(context: Context) {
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
                connectedSinceMs = System.currentTimeMillis(),
                statusNote = note
            )
        }
    }

    internal fun onServiceDisconnected() {
        _state.update {
            it.copy(
                status = VpnConnectionStatus.DISCONNECTED,
                connectedSinceMs = 0L,
                statusNote = "VPN disconnected. Direct device connection active."
            )
        }
    }

    internal fun onServiceError(message: String) {
        _state.update {
            it.copy(
                status = VpnConnectionStatus.DISCONNECTED,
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

        val proxyHost = snapshot.customProxyHost.trim()
        val proxyPort = snapshot.customProxyPort.toIntOrNull() ?: 0
        val useProxy = snapshot.status == VpnConnectionStatus.CONNECTED &&
            proxyHost.isNotBlank() && proxyPort in 1..65535

        val info = withContext(Dispatchers.IO) {
            val proxy = if (useProxy) {
                Proxy(Proxy.Type.HTTP, InetSocketAddress(proxyHost, proxyPort))
            } else null

            fetchIpFromEndpoint("https://ipwho.is/", proxy)
                ?: fetchIpFromEndpoint("https://ipapi.co/json/", proxy)
                ?: fetchIpFromIpify(proxy)
                ?: LiveIpInfo(
                    ipAddress = snapshot.liveIpInfo?.ipAddress ?: "Offline",
                    country = snapshot.liveIpInfo?.country ?: "",
                    city = snapshot.liveIpInfo?.city ?: "",
                    isp = snapshot.liveIpInfo?.isp ?: "",
                    isLoading = false,
                    errorMessage = if (useProxy) {
                        "Gateway $proxyHost:$proxyPort did not respond. Tap Clear or find another relay."
                    } else {
                        "Unable to reach IP lookup service. Check your internet connection."
                    }
                )
        }

        _state.update { it.copy(liveIpInfo = info) }
    }

    private fun fetchIpFromEndpoint(endpoint: String, proxy: Proxy?): LiveIpInfo? {
        return try {
            val url = URL(endpoint)
            val conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "VeltoBrowser/1.1")
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (json.has("success") && !json.optBoolean("success", true)) return null
            val ip = json.optString("ip", "").trim()
            if (ip.isBlank()) return null
            LiveIpInfo(
                ipAddress = ip,
                country = json.optString("country_name", json.optString("country", "")),
                city = json.optString("city", ""),
                isp = json.optJSONObject("connection")?.optString("isp", "")
                    ?: json.optString("org", ""),
                isLoading = false
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchIpFromIpify(proxy: Proxy?): LiveIpInfo? {
        return try {
            val url = URL("https://api.ipify.org?format=json")
            val conn = (if (proxy != null) url.openConnection(proxy) else url.openConnection()) as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            conn.setRequestProperty("User-Agent", "VeltoBrowser/1.1")
            if (conn.responseCode !in 200..299) return null
            val ip = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("ip", "").trim()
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
                statusNote = "Searching reachable ${country.countryName} relay..."
            )
        }

        val found: Pair<String, Int>? = withContext(Dispatchers.IO) {
            val candidates = mutableListOf<Pair<String, Int>>()
            try {
                val apiUrl =
                    "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=3000&country=${country.code}&ssl=yes&anonymity=elite"
                val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    setRequestProperty("User-Agent", "VeltoBrowser/1.1")
                }
                conn.inputStream.bufferedReader().use { it.readLines() }
                    .map { it.trim() }
                    .filter { it.contains(":") }
                    .take(12)
                    .forEach { line ->
                        val parts = line.split(":")
                        val host = parts.getOrNull(0)?.trim().orEmpty()
                        val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
                        if (host.isNotBlank() && port != null && port in 1..65535) {
                            candidates.add(host to port)
                        }
                    }
            } catch (_: Exception) {
            }

            candidates.firstOrNull { (host, port) ->
                isTcpReachable(host, port) && fetchIpFromIpify(
                    Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
                ) != null
            }
        }

        return if (found != null) {
            val (host, port) = found
            val message = "Verified ${country.countryName} gateway: $host:$port"
            _state.update {
                it.copy(
                    isFetchingRelay = false,
                    customProxyHost = host,
                    customProxyPort = port.toString(),
                    statusNote = message
                )
            }
            message
        } else {
            val message = "No public ${country.countryName} relay responded right now. Connected tunnel uses fast Country DNS, or enter a custom proxy gateway."
            _state.update {
                it.copy(
                    isFetchingRelay = false,
                    statusNote = message
                )
            }
            message
        }
    }

    private fun isTcpReachable(host: String, port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1_400)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
