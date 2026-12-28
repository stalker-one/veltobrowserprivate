using System;
using System.Collections.Generic;
using System.Linq;
using System.Net.Http;
using System.Net.Sockets;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace VeltoBrowser.Windows;

public sealed record VpnServerInfo(
    string Code,
    string CountryName,
    string City,
    string DnsPrimary,
    string DnsSecondary,
    string VirtualIpLabel,
    int LatencyMs
);

public sealed record VpnStateSnapshot(
    string Status,
    string CountryCode,
    string CountryName,
    string City,
    string DnsPrimary,
    string DnsSecondary,
    int LatencyMs,
    string CustomProxyHost,
    string CustomProxyPort,
    string PublicIp,
    string IpLocation,
    string Isp,
    string StatusNote,
    bool IsBusy,
    IReadOnlyList<VpnServerInfo> Servers
)
{
    public static VpnStateSnapshot CreateInitial()
    {
        var first = VeltoVpnService.Servers[0];
        return new VpnStateSnapshot(
            Status: "disconnected",
            CountryCode: first.Code,
            CountryName: first.CountryName,
            City: first.City,
            DnsPrimary: first.DnsPrimary,
            DnsSecondary: first.DnsSecondary,
            LatencyMs: first.LatencyMs,
            CustomProxyHost: "",
            CustomProxyPort: "",
            PublicIp: "Checking...",
            IpLocation: "Detecting location...",
            Isp: "—",
            StatusNote: "Select a country server or enter an HTTP/SOCKS proxy to protect Velto.",
            IsBusy: false,
            Servers: VeltoVpnService.Servers
        );
    }
}

public sealed record LiveVpnIpResult(string Ip, string Location, string Isp, bool Ok);

public static class VeltoVpnService
{
    public static readonly IReadOnlyList<VpnServerInfo> Servers = new List<VpnServerInfo>
    {
        new("US", "United States", "New York", "1.1.1.1", "1.0.0.1", "104.244.42.19", 34),
        new("GB", "United Kingdom", "London", "1.1.1.1", "9.9.9.9", "185.199.108.42", 42),
        new("DE", "Germany", "Frankfurt", "9.9.9.9", "149.112.112.112", "194.25.0.68", 48),
        new("NL", "Netherlands", "Amsterdam", "1.1.1.1", "1.0.0.1", "185.220.101.24", 46),
        new("CA", "Canada", "Toronto", "1.1.1.1", "8.8.8.8", "142.250.64.78", 38),
        new("JP", "Japan", "Tokyo", "1.1.1.1", "1.0.0.1", "103.4.96.18", 86),
        new("SG", "Singapore", "Singapore", "1.1.1.1", "8.8.4.4", "139.99.48.20", 62),
        new("AU", "Australia", "Sydney", "1.1.1.1", "1.0.0.1", "139.130.4.5", 104),
        new("CH", "Switzerland", "Zurich", "9.9.9.9", "1.1.1.1", "193.134.255.12", 52),
        new("FR", "France", "Paris", "9.9.9.9", "1.0.0.1", "185.60.216.35", 50),
        new("IN", "India", "Mumbai", "1.1.1.1", "8.8.8.8", "103.21.244.10", 28),
        new("SE", "Sweden", "Stockholm", "9.9.9.9", "149.112.112.112", "194.14.179.6", 54)
    };

    private static readonly HttpClient SharedClient = new()
    {
        Timeout = TimeSpan.FromSeconds(8)
    };

    public static VpnServerInfo FindServer(string? code)
    {
        if (string.IsNullOrWhiteSpace(code)) return Servers[0];
        return Servers.FirstOrDefault(s => string.Equals(s.Code, code.Trim(), StringComparison.OrdinalIgnoreCase))
               ?? Servers[0];
    }

    public static async Task<LiveVpnIpResult> FetchLiveIpAsync(CancellationToken ct = default)
    {
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://ipwho.is/");
            req.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
            using var resp = await SharedClient.SendAsync(req, ct);
            if (resp.IsSuccessStatusCode)
            {
                string json = await resp.Content.ReadAsStringAsync(ct);
                using var doc = JsonDocument.Parse(json);
                var root = doc.RootElement;
                bool success = !root.TryGetProperty("success", out var okEl) || okEl.ValueKind != JsonValueKind.False;
                if (success)
                {
                    string ip = root.TryGetProperty("ip", out var ipEl) ? (ipEl.GetString() ?? "Unknown") : "Unknown";
                    string city = root.TryGetProperty("city", out var cityEl) ? (cityEl.GetString() ?? "") : "";
                    string country = root.TryGetProperty("country", out var cEl) ? (cEl.GetString() ?? "") : "";
                    string isp = "Unknown ISP";
                    if (root.TryGetProperty("connection", out var connEl) && connEl.ValueKind == JsonValueKind.Object)
                    {
                        if (connEl.TryGetProperty("isp", out var ispEl) && !string.IsNullOrWhiteSpace(ispEl.GetString()))
                            isp = ispEl.GetString()!;
                        else if (connEl.TryGetProperty("org", out var orgEl) && !string.IsNullOrWhiteSpace(orgEl.GetString()))
                            isp = orgEl.GetString()!;
                    }
                    string loc = string.Join(", ", new[] { city, country }.Where(x => !string.IsNullOrWhiteSpace(x)));
                    return new LiveVpnIpResult(ip, string.IsNullOrWhiteSpace(loc) ? "Detected" : loc, isp, true);
                }
            }
        }
        catch
        {
            // Fallback below
        }

        try
        {
            using var req2 = new HttpRequestMessage(HttpMethod.Get, "https://ipapi.co/json/");
            req2.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
            using var resp2 = await SharedClient.SendAsync(req2, ct);
            if (resp2.IsSuccessStatusCode)
            {
                string json = await resp2.Content.ReadAsStringAsync(ct);
                using var doc = JsonDocument.Parse(json);
                var root = doc.RootElement;
                string ip = root.TryGetProperty("ip", out var ipEl) ? (ipEl.GetString() ?? "Unknown") : "Unknown";
                string city = root.TryGetProperty("city", out var cityEl) ? (cityEl.GetString() ?? "") : "";
                string country = root.TryGetProperty("country_name", out var cEl) ? (cEl.GetString() ?? "") : "";
                string isp = root.TryGetProperty("org", out var orgEl) ? (orgEl.GetString() ?? "Unknown ISP") : "Unknown ISP";
                string loc = string.Join(", ", new[] { city, country }.Where(x => !string.IsNullOrWhiteSpace(x)));
                return new LiveVpnIpResult(ip, string.IsNullOrWhiteSpace(loc) ? "Detected" : loc, isp, true);
            }
        }
        catch
        {
            // Offline or blocked
        }

        return new LiveVpnIpResult("Unavailable", "Offline / Blocked", "—", false);
    }

    public static async Task<bool> ProbeProxyAsync(string host, int port, CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(host) || port <= 0 || port > 65535) return false;
        try
        {
            using var client = new TcpClient();
            using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            timeoutCts.CancelAfter(TimeSpan.FromSeconds(4));
            await client.ConnectAsync(host.Trim(), port, timeoutCts.Token);
            return client.Connected;
        }
        catch
        {
            return false;
        }
    }
}
