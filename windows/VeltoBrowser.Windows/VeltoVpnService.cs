using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Security;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace VeltoBrowser.Windows;

public enum ProxyProtocol
{
    Http,
    Socks5,
    Socks4
}

public sealed record VpnRelayEndpoint(
    string Host,
    int Port,
    ProxyProtocol Protocol,
    string CountryCode,
    string ExitIp = "",
    int LatencyMs = 0
)
{
    public string DisplayLabel => $"{(Protocol == ProxyProtocol.Socks5 ? "SOCKS5" : Protocol == ProxyProtocol.Socks4 ? "SOCKS4" : "HTTP")} · {Host}:{Port}";
}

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
    IReadOnlyList<VpnServerInfo> Servers,
    string DirectIp = "",
    string ProtocolLabel = "Direct",
    int ActiveRelayCount = 0,
    int LocalProxyPort = 0,
    bool IsExitRelayActive = false,
    bool IsError = false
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
            StatusNote: "Connect to route all WebView2 tabs through a verified live country relay or your custom HTTP/SOCKS5 proxy.",
            IsBusy: false,
            Servers: VeltoVpnService.Servers,
            DirectIp: "",
            ProtocolLabel: "Direct",
            ActiveRelayCount: 0,
            LocalProxyPort: 0,
            IsExitRelayActive: false,
            IsError: false
        );
    }
}

public sealed record LiveVpnIpResult(string Ip, string Location, string Isp, string CountryCode, bool Ok);

/// <summary>
/// High-performance loopback HTTP/HTTPS-CONNECT forwarding proxy used by WebView2.
/// Always bound strictly to 127.0.0.1:0 so no LAN device can access it.
/// Allows instant VPN connect/disconnect/server switching with zero browser restarts.
/// </summary>
public sealed class VeltoLocalProxyServer : IDisposable
{
    private readonly object _gate = new();
    private TcpListener? _listener;
    private CancellationTokenSource? _cts;
    private volatile VpnRelayEndpoint[] _relays = Array.Empty<VpnRelayEndpoint>();
    private int _roundRobin;
    private bool _disposed;

    public int Port { get; private set; }
    public bool IsRunning => Port > 0 && _listener != null;
    public int ActiveRelayCount => _relays.Length;
    public bool IsRelayActive => _relays.Length > 0;

    public int Start()
    {
        lock (_gate)
        {
            if (_disposed) throw new ObjectDisposedException(nameof(VeltoLocalProxyServer));
            if (IsRunning) return Port;

            var listener = new TcpListener(IPAddress.Loopback, 0);
            listener.Server.NoDelay = true;
            listener.Start(128);
            Port = ((IPEndPoint)listener.LocalEndpoint).Port;
            _listener = listener;
            _cts = new CancellationTokenSource();
            var ct = _cts.Token;
            _ = Task.Run(() => AcceptLoopAsync(listener, ct), ct);
            return Port;
        }
    }

    public void SetRelays(IReadOnlyList<VpnRelayEndpoint> relays)
    {
        _relays = relays.Where(r => !string.IsNullOrWhiteSpace(r.Host) && r.Port is > 0 and <= 65535).ToArray();
        Interlocked.Exchange(ref _roundRobin, -1);
    }

    public void ClearRelays()
    {
        _relays = Array.Empty<VpnRelayEndpoint>();
    }

    private async Task AcceptLoopAsync(TcpListener listener, CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            TcpClient client;
            try
            {
                client = await listener.AcceptTcpClientAsync(ct).ConfigureAwait(false);
            }
            catch
            {
                break;
            }
            client.NoDelay = true;
            _ = Task.Run(() => HandleClientAsync(client, ct), ct);
        }
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        using (client)
        {
            try
            {
                client.ReceiveTimeout = 25_000;
                client.SendTimeout = 25_000;
                await using var clientStream = client.GetStream();

                // Read HTTP request header block (up to 64 KB)
                var headerBytes = await ReadHttpHeaderAsync(clientStream, ct).ConfigureAwait(false);
                if (headerBytes == null || headerBytes.Length == 0) return;

                string headerText = Encoding.ASCII.GetString(headerBytes);
                int firstLineEnd = headerText.IndexOf("\r\n", StringComparison.Ordinal);
                if (firstLineEnd <= 0) return;

                string requestLine = headerText[..firstLineEnd];
                string[] parts = requestLine.Split(' ', 3, StringSplitOptions.RemoveEmptyEntries);
                if (parts.Length < 2) return;

                string method = parts[0];
                string target = parts[1];
                string httpVersion = parts.Length >= 3 ? parts[2] : "HTTP/1.1";
                var relays = _relays;

                if (string.Equals(method, "CONNECT", StringComparison.OrdinalIgnoreCase))
                {
                    if (!TryParseHostPort(target, 443, out string host, out int port))
                    {
                        await WriteSimpleResponseAsync(clientStream, "400 Bad Request", ct).ConfigureAwait(false);
                        return;
                    }

                    TcpClient? upstream = null;
                    if (relays.Length == 0 || IsLocalHost(host))
                    {
                        upstream = await ConnectDirectAsync(host, port, ct).ConfigureAwait(false);
                    }
                    else
                    {
                        upstream = await ConnectViaRelayPoolAsync(relays, host, port, ct).ConfigureAwait(false);
                    }

                    if (upstream == null)
                    {
                        await WriteSimpleResponseAsync(clientStream, "502 Bad Gateway", ct).ConfigureAwait(false);
                        return;
                    }

                    using (upstream)
                    {
                        byte[] ok = Encoding.ASCII.GetBytes($"{httpVersion} 200 Connection Established\r\nProxy-Agent: VeltoTunnel\r\n\r\n");
                        await clientStream.WriteAsync(ok, ct).ConfigureAwait(false);
                        await clientStream.FlushAsync(ct).ConfigureAwait(false);

                        await using var upStream = upstream.GetStream();
                        await RelayBidirectionalAsync(clientStream, upStream, ct).ConfigureAwait(false);
                    }
                }
                else
                {
                    // Plain HTTP proxy request (absolute URI or Host header)
                    if (!Uri.TryCreate(target, UriKind.Absolute, out var uri))
                    {
                        await WriteSimpleResponseAsync(clientStream, "400 Bad Request", ct).ConfigureAwait(false);
                        return;
                    }

                    string host = uri.Host;
                    int port = uri.Port > 0 ? uri.Port : (uri.Scheme.Equals("https", StringComparison.OrdinalIgnoreCase) ? 443 : 80);

                    if (relays.Length == 0 || IsLocalHost(host))
                    {
                        using var upstream = await ConnectDirectAsync(host, port, ct).ConfigureAwait(false);
                        if (upstream == null)
                        {
                            await WriteSimpleResponseAsync(clientStream, "502 Bad Gateway", ct).ConfigureAwait(false);
                            return;
                        }
                        await using var upStream = upstream.GetStream();
                        byte[] rewritten = RewriteHttpRequestForOrigin(method, uri, httpVersion, headerText[(firstLineEnd + 2)..]);
                        await upStream.WriteAsync(rewritten, ct).ConfigureAwait(false);
                        await upStream.FlushAsync(ct).ConfigureAwait(false);
                        await RelayBidirectionalAsync(clientStream, upStream, ct).ConfigureAwait(false);
                    }
                    else
                    {
                        using var upstream = await ConnectHttpViaRelayPoolAsync(relays, method, uri, httpVersion, headerText[(firstLineEnd + 2)..], host, port, ct).ConfigureAwait(false);
                        if (upstream == null)
                        {
                            await WriteSimpleResponseAsync(clientStream, "502 Bad Gateway", ct).ConfigureAwait(false);
                            return;
                        }
                        await using var upStream = upstream.GetStream();
                        await RelayBidirectionalAsync(clientStream, upStream, ct).ConfigureAwait(false);
                    }
                }
            }
            catch
            {
                // Normal for canceled tabs or closed sockets
            }
        }
    }

    private async Task<TcpClient?> ConnectViaRelayPoolAsync(VpnRelayEndpoint[] relays, string destHost, int destPort, CancellationToken ct)
    {
        int start = (int)(((uint)Interlocked.Increment(ref _roundRobin)) % (uint)relays.Length);
        int attempts = Math.Min(relays.Length, 5);
        for (int i = 0; i < attempts; i++)
        {
            var relay = relays[(start + i) % relays.Length];
            var client = await TryOpenTunnelAsync(relay, destHost, destPort, 7500, ct).ConfigureAwait(false);
            if (client != null) return client;
        }
        return null;
    }

    private async Task<TcpClient?> ConnectHttpViaRelayPoolAsync(
        VpnRelayEndpoint[] relays,
        string method,
        Uri uri,
        string httpVersion,
        string restHeaders,
        string destHost,
        int destPort,
        CancellationToken ct)
    {
        int start = Math.Abs(Interlocked.Increment(ref _roundRobin)) % relays.Length;
        int attempts = Math.Min(relays.Length, 4);
        for (int i = 0; i < attempts; i++)
        {
            var relay = relays[(start + i) % relays.Length];
            try
            {
                if (relay.Protocol is ProxyProtocol.Socks5 or ProxyProtocol.Socks4)
                {
                    var sock = await TryOpenTunnelAsync(relay, destHost, destPort, 7000, ct).ConfigureAwait(false);
                    if (sock == null) continue;
                    var s = sock.GetStream();
                    byte[] rewritten = RewriteHttpRequestForOrigin(method, uri, httpVersion, restHeaders);
                    await s.WriteAsync(rewritten, ct).ConfigureAwait(false);
                    await s.FlushAsync(ct).ConfigureAwait(false);
                    return sock;
                }
                else
                {
                    var client = new TcpClient { NoDelay = true };
                    using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                    tCts.CancelAfter(6000);
                    await client.ConnectAsync(relay.Host, relay.Port, tCts.Token).ConfigureAwait(false);
                    var s = client.GetStream();
                    byte[] forwarded = Encoding.ASCII.GetBytes($"{method} {uri.AbsoluteUri} {httpVersion}\r\n{SanitizeProxyHeaders(restHeaders)}\r\n");
                    await s.WriteAsync(forwarded, tCts.Token).ConfigureAwait(false);
                    await s.FlushAsync(tCts.Token).ConfigureAwait(false);
                    return client;
                }
            }
            catch
            {
                // Try next relay
            }
        }
        return null;
    }

    public static async Task<TcpClient?> TryOpenTunnelAsync(
        VpnRelayEndpoint relay,
        string destHost,
        int destPort,
        int timeoutMs,
        CancellationToken ct)
    {
        return relay.Protocol switch
        {
            ProxyProtocol.Socks5 => await TryOpenSocks5TunnelAsync(relay.Host, relay.Port, destHost, destPort, timeoutMs, ct).ConfigureAwait(false),
            ProxyProtocol.Socks4 => await TryOpenSocks4TunnelAsync(relay.Host, relay.Port, destHost, destPort, timeoutMs, ct).ConfigureAwait(false),
            _ => await TryOpenHttpConnectTunnelAsync(relay.Host, relay.Port, destHost, destPort, timeoutMs, ct).ConfigureAwait(false)
        };
    }

    private static async Task<TcpClient?> TryOpenSocks4TunnelAsync(
        string proxyHost,
        int proxyPort,
        string destHost,
        int destPort,
        int timeoutMs,
        CancellationToken ct)
    {
        TcpClient? client = null;
        try
        {
            client = new TcpClient { NoDelay = true };
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(timeoutMs);
            await client.ConnectAsync(proxyHost, proxyPort, tCts.Token).ConfigureAwait(false);

            var stream = client.GetStream();
            byte[] req;
            if (IPAddress.TryParse(destHost, out var ipAddr) && ipAddr.AddressFamily == AddressFamily.InterNetwork)
            {
                var ipBytes = ipAddr.GetAddressBytes();
                req = new byte[9];
                req[0] = 0x04; req[1] = 0x01;
                req[2] = (byte)(destPort >> 8); req[3] = (byte)(destPort & 0xFF);
                Array.Copy(ipBytes, 0, req, 4, 4);
                req[8] = 0x00;
            }
            else
            {
                // SOCKS4a domain name resolution on proxy side
                byte[] hostBytes = Encoding.ASCII.GetBytes(destHost);
                req = new byte[10 + hostBytes.Length];
                req[0] = 0x04; req[1] = 0x01;
                req[2] = (byte)(destPort >> 8); req[3] = (byte)(destPort & 0xFF);
                req[4] = 0x00; req[5] = 0x00; req[6] = 0x00; req[7] = 0x01;
                req[8] = 0x00;
                Array.Copy(hostBytes, 0, req, 9, hostBytes.Length);
                req[9 + hostBytes.Length] = 0x00;
            }

            await stream.WriteAsync(req, tCts.Token).ConfigureAwait(false);
            await stream.FlushAsync(tCts.Token).ConfigureAwait(false);

            byte[] resp = new byte[8];
            if (!await ReadExactAsync(stream, resp, 8, tCts.Token).ConfigureAwait(false) || resp[1] != 0x5A)
            {
                client.Dispose();
                return null;
            }
            return client;
        }
        catch
        {
            client?.Dispose();
            return null;
        }
    }

    private static async Task<TcpClient?> TryOpenHttpConnectTunnelAsync(
        string proxyHost,
        int proxyPort,
        string destHost,
        int destPort,
        int timeoutMs,
        CancellationToken ct)
    {
        TcpClient? client = null;
        try
        {
            client = new TcpClient { NoDelay = true };
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(timeoutMs);
            await client.ConnectAsync(proxyHost, proxyPort, tCts.Token).ConfigureAwait(false);

            var stream = client.GetStream();
            string req = $"CONNECT {destHost}:{destPort} HTTP/1.1\r\nHost: {destHost}:{destPort}\r\nProxy-Connection: keep-alive\r\n\r\n";
            await stream.WriteAsync(Encoding.ASCII.GetBytes(req), tCts.Token).ConfigureAwait(false);
            await stream.FlushAsync(tCts.Token).ConfigureAwait(false);

            var respBytes = await ReadHttpHeaderAsync(stream, tCts.Token).ConfigureAwait(false);
            if (respBytes == null || respBytes.Length == 0)
            {
                client.Dispose();
                return null;
            }
            string respLine = Encoding.ASCII.GetString(respBytes);
            int nl = respLine.IndexOf("\r\n", StringComparison.Ordinal);
            string statusLine = nl > 0 ? respLine[..nl] : respLine;
            if (!statusLine.Contains(" 200 ", StringComparison.Ordinal) && !statusLine.EndsWith(" 200", StringComparison.Ordinal))
            {
                client.Dispose();
                return null;
            }
            return client;
        }
        catch
        {
            client?.Dispose();
            return null;
        }
    }

    private static async Task<TcpClient?> TryOpenSocks5TunnelAsync(
        string proxyHost,
        int proxyPort,
        string destHost,
        int destPort,
        int timeoutMs,
        CancellationToken ct)
    {
        TcpClient? client = null;
        try
        {
            client = new TcpClient { NoDelay = true };
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(timeoutMs);
            await client.ConnectAsync(proxyHost, proxyPort, tCts.Token).ConfigureAwait(false);

            var stream = client.GetStream();
            // Greeting: VER=5, NMETHODS=1, METHOD=0 (No Auth)
            await stream.WriteAsync(new byte[] { 0x05, 0x01, 0x00 }, tCts.Token).ConfigureAwait(false);
            await stream.FlushAsync(tCts.Token).ConfigureAwait(false);

            byte[] greetResp = new byte[2];
            if (!await ReadExactAsync(stream, greetResp, 2, tCts.Token).ConfigureAwait(false) || greetResp[0] != 0x05 || greetResp[1] != 0x00)
            {
                client.Dispose();
                return null;
            }

            // CONNECT request
            byte[] req;
            if (IPAddress.TryParse(destHost, out var ipAddr) && ipAddr.AddressFamily == AddressFamily.InterNetwork)
            {
                byte[] ipBytes = ipAddr.GetAddressBytes();
                req = new byte[10];
                req[0] = 0x05; req[1] = 0x01; req[2] = 0x00; req[3] = 0x01;
                Array.Copy(ipBytes, 0, req, 4, 4);
                req[8] = (byte)(destPort >> 8);
                req[9] = (byte)(destPort & 0xFF);
            }
            else if (ipAddr != null && ipAddr.AddressFamily == AddressFamily.InterNetworkV6)
            {
                byte[] ipBytes = ipAddr.GetAddressBytes();
                req = new byte[22];
                req[0] = 0x05; req[1] = 0x01; req[2] = 0x00; req[3] = 0x04;
                Array.Copy(ipBytes, 0, req, 4, 16);
                req[20] = (byte)(destPort >> 8);
                req[21] = (byte)(destPort & 0xFF);
            }
            else
            {
                byte[] hostBytes = Encoding.ASCII.GetBytes(destHost);
                if (hostBytes.Length > 255) { client.Dispose(); return null; }
                req = new byte[7 + hostBytes.Length];
                req[0] = 0x05; req[1] = 0x01; req[2] = 0x00; req[3] = 0x03;
                req[4] = (byte)hostBytes.Length;
                Array.Copy(hostBytes, 0, req, 5, hostBytes.Length);
                req[5 + hostBytes.Length] = (byte)(destPort >> 8);
                req[6 + hostBytes.Length] = (byte)(destPort & 0xFF);
            }

            await stream.WriteAsync(req, tCts.Token).ConfigureAwait(false);
            await stream.FlushAsync(tCts.Token).ConfigureAwait(false);

            byte[] head = new byte[4];
            if (!await ReadExactAsync(stream, head, 4, tCts.Token).ConfigureAwait(false) || head[0] != 0x05 || head[1] != 0x00)
            {
                client.Dispose();
                return null;
            }

            int remain = head[3] switch
            {
                0x01 => 4 + 2,
                0x04 => 16 + 2,
                0x03 => -1,
                _ => -2
            };
            if (remain == -2) { client.Dispose(); return null; }
            if (remain == -1)
            {
                byte[] lenBuf = new byte[1];
                if (!await ReadExactAsync(stream, lenBuf, 1, tCts.Token).ConfigureAwait(false)) { client.Dispose(); return null; }
                remain = lenBuf[0] + 2;
            }
            byte[] drain = new byte[remain];
            if (!await ReadExactAsync(stream, drain, remain, tCts.Token).ConfigureAwait(false)) { client.Dispose(); return null; }

            return client;
        }
        catch
        {
            client?.Dispose();
            return null;
        }
    }

    private static async Task<TcpClient?> ConnectDirectAsync(string host, int port, CancellationToken ct)
    {
        try
        {
            var client = new TcpClient { NoDelay = true };
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(10_000);
            await client.ConnectAsync(host, port, tCts.Token).ConfigureAwait(false);
            return client;
        }
        catch
        {
            return null;
        }
    }

    private static async Task RelayBidirectionalAsync(Stream a, Stream b, CancellationToken ct)
    {
        var t1 = CopySafeAsync(a, b, ct);
        var t2 = CopySafeAsync(b, a, ct);
        try
        {
            await Task.WhenAll(t1, t2).ConfigureAwait(false);
        }
        catch
        {
            // Expected on tunnel close
        }
    }

    private static async Task CopySafeAsync(Stream src, Stream dst, CancellationToken ct)
    {
        var buffer = new byte[32 * 1024];
        try
        {
            while (!ct.IsCancellationRequested)
            {
                int read = await src.ReadAsync(buffer, ct).ConfigureAwait(false);
                if (read <= 0) break;
                await dst.WriteAsync(buffer.AsMemory(0, read), ct).ConfigureAwait(false);
            }
            if (dst is NetworkStream ns)
            {
                try { ns.Socket.Shutdown(SocketShutdown.Send); } catch { }
            }
        }
        catch
        {
            // Expected on tunnel close
        }
    }

    private static async Task<byte[]?> ReadHttpHeaderAsync(Stream stream, CancellationToken ct)
    {
        var ms = new MemoryStream(1024);
        var one = new byte[1];
        int match = 0;
        const int maxHeader = 64 * 1024;
        while (ms.Length < maxHeader)
        {
            int n = await stream.ReadAsync(one.AsMemory(0, 1), ct).ConfigureAwait(false);
            if (n <= 0) return null;
            byte b = one[0];
            ms.WriteByte(b);
            if ((match == 0 || match == 2) && b == '\r') match++;
            else if ((match == 1 || match == 3) && b == '\n') match++;
            else match = b == '\r' ? 1 : 0;
            if (match == 4) return ms.ToArray();
        }
        return null;
    }

    private static async Task<bool> ReadExactAsync(Stream stream, byte[] buf, int count, CancellationToken ct)
    {
        int offset = 0;
        while (offset < count)
        {
            int n = await stream.ReadAsync(buf.AsMemory(offset, count - offset), ct).ConfigureAwait(false);
            if (n <= 0) return false;
            offset += n;
        }
        return true;
    }

    private static byte[] RewriteHttpRequestForOrigin(string method, Uri uri, string httpVersion, string rawHeaders)
    {
        string pathAndQuery = string.IsNullOrEmpty(uri.PathAndQuery) ? "/" : uri.PathAndQuery;
        string cleaned = SanitizeProxyHeaders(rawHeaders);
        return Encoding.ASCII.GetBytes($"{method} {pathAndQuery} {httpVersion}\r\n{cleaned}\r\n");
    }

    private static string SanitizeProxyHeaders(string rawHeaders)
    {
        var sb = new StringBuilder(rawHeaders.Length);
        foreach (var line in rawHeaders.Split("\r\n", StringSplitOptions.RemoveEmptyEntries))
        {
            if (line.StartsWith("Proxy-Connection:", StringComparison.OrdinalIgnoreCase)) continue;
            if (line.StartsWith("Proxy-Authorization:", StringComparison.OrdinalIgnoreCase)) continue;
            sb.Append(line).Append("\r\n");
        }
        return sb.ToString();
    }

    private static async Task WriteSimpleResponseAsync(Stream stream, string status, CancellationToken ct)
    {
        byte[] bytes = Encoding.ASCII.GetBytes($"HTTP/1.1 {status}\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");
        try
        {
            await stream.WriteAsync(bytes, ct).ConfigureAwait(false);
            await stream.FlushAsync(ct).ConfigureAwait(false);
        }
        catch { }
    }

    private static bool TryParseHostPort(string target, int defaultPort, out string host, out int port)
    {
        host = "";
        port = defaultPort;
        if (string.IsNullOrWhiteSpace(target)) return false;
        string s = target.Trim();
        if (s.StartsWith("[", StringComparison.Ordinal))
        {
            int end = s.IndexOf(']');
            if (end <= 1) return false;
            host = s[1..end];
            if (end + 1 < s.Length && s[end + 1] == ':')
                return int.TryParse(s[(end + 2)..], out port) && port is > 0 and <= 65535;
            return true;
        }
        int colon = s.LastIndexOf(':');
        if (colon > 0 && colon < s.Length - 1)
        {
            host = s[..colon];
            return int.TryParse(s[(colon + 1)..], out port) && port is > 0 and <= 65535;
        }
        host = s;
        return host.Length > 0;
    }

    private static bool IsLocalHost(string host)
    {
        if (host.Equals("localhost", StringComparison.OrdinalIgnoreCase) || host.Equals("velto.themes", StringComparison.OrdinalIgnoreCase))
            return true;
        if (IPAddress.TryParse(host, out var ip))
            return IPAddress.IsLoopback(ip);
        return false;
    }

    public void Dispose()
    {
        lock (_gate)
        {
            if (_disposed) return;
            _disposed = true;
            _cts?.Cancel();
            try { _listener?.Stop(); } catch { }
            _listener = null;
            _cts?.Dispose();
            _cts = null;
            Port = 0;
            _relays = Array.Empty<VpnRelayEndpoint>();
        }
    }
}

public static class VeltoVpnService
{
    public static readonly VeltoLocalProxyServer LocalProxy = new();

    public static readonly IReadOnlyList<VpnServerInfo> Servers = new List<VpnServerInfo>
    {
        // Americas
        new("US", "United States", "New York / Dallas", "1.1.1.1", "1.0.0.1", "Auto Exit", 34),
        new("CA", "Canada", "Toronto / Montreal", "1.1.1.1", "8.8.8.8", "Auto Exit", 38),
        new("BR", "Brazil", "São Paulo", "1.1.1.1", "9.9.9.9", "Auto Exit", 118),
        new("MX", "Mexico", "Mexico City", "1.1.1.1", "8.8.4.4", "Auto Exit", 92),
        new("AR", "Argentina", "Buenos Aires", "1.1.1.1", "1.0.0.1", "Auto Exit", 142),
        new("CL", "Chile", "Santiago", "1.1.1.1", "9.9.9.9", "Auto Exit", 136),
        // Europe
        new("GB", "United Kingdom", "London", "1.1.1.1", "9.9.9.9", "Auto Exit", 42),
        new("DE", "Germany", "Frankfurt", "9.9.9.9", "149.112.112.112", "Auto Exit", 48),
        new("NL", "Netherlands", "Amsterdam", "1.1.1.1", "1.0.0.1", "Auto Exit", 46),
        new("CH", "Switzerland", "Zurich", "9.9.9.9", "1.1.1.1", "Auto Exit", 52),
        new("FR", "France", "Paris", "9.9.9.9", "1.0.0.1", "Auto Exit", 50),
        new("SE", "Sweden", "Stockholm", "9.9.9.9", "149.112.112.112", "Auto Exit", 54),
        new("NO", "Norway", "Oslo", "1.1.1.1", "9.9.9.9", "Auto Exit", 58),
        new("FI", "Finland", "Helsinki", "1.1.1.1", "1.0.0.1", "Auto Exit", 60),
        new("ES", "Spain", "Madrid", "1.1.1.1", "8.8.8.8", "Auto Exit", 62),
        new("IT", "Italy", "Milan", "1.1.1.1", "9.9.9.9", "Auto Exit", 56),
        new("PL", "Poland", "Warsaw", "9.9.9.9", "1.1.1.1", "Auto Exit", 52),
        new("IE", "Ireland", "Dublin", "1.1.1.1", "1.0.0.1", "Auto Exit", 49),
        new("AT", "Austria", "Vienna", "9.9.9.9", "1.1.1.1", "Auto Exit", 55),
        new("BE", "Belgium", "Brussels", "1.1.1.1", "8.8.8.8", "Auto Exit", 51),
        new("RO", "Romania", "Bucharest", "1.1.1.1", "9.9.9.9", "Auto Exit", 64),
        new("CZ", "Czechia", "Prague", "9.9.9.9", "1.0.0.1", "Auto Exit", 57),
        // Asia-Pacific
        new("SG", "Singapore", "Singapore", "1.1.1.1", "8.8.4.4", "Auto Exit", 62),
        new("JP", "Japan", "Tokyo", "1.1.1.1", "1.0.0.1", "Auto Exit", 86),
        new("HK", "Hong Kong", "Hong Kong", "1.1.1.1", "8.8.8.8", "Auto Exit", 72),
        new("KR", "South Korea", "Seoul", "1.1.1.1", "1.0.0.1", "Auto Exit", 94),
        new("TW", "Taiwan", "Taipei", "1.1.1.1", "8.8.4.4", "Auto Exit", 88),
        new("IN", "India", "Mumbai", "1.1.1.1", "8.8.8.8", "Auto Exit", 28),
        new("AU", "Australia", "Sydney", "1.1.1.1", "1.0.0.1", "Auto Exit", 104),
        // Middle East & Africa
        new("AE", "UAE", "Dubai", "1.1.1.1", "8.8.8.8", "Auto Exit", 44),
        new("TR", "Turkey", "Istanbul", "1.1.1.1", "9.9.9.9", "Auto Exit", 59),
        new("ZA", "South Africa", "Johannesburg", "1.1.1.1", "1.0.0.1", "Auto Exit", 128)
    };

    private static readonly HttpClient DirectClient = new()
    {
        Timeout = TimeSpan.FromSeconds(8)
    };

    public static VpnServerInfo FindServer(string? code)
    {
        if (string.IsNullOrWhiteSpace(code)) return Servers[0];
        return Servers.FirstOrDefault(s => string.Equals(s.Code, code.Trim(), StringComparison.OrdinalIgnoreCase))
               ?? Servers[0];
    }

    private static HttpClient CreateClient(bool useLocalProxy)
    {
        if (!useLocalProxy || !LocalProxy.IsRunning) return DirectClient;
        var handler = new HttpClientHandler
        {
            Proxy = new WebProxy($"http://127.0.0.1:{LocalProxy.Port}"),
            UseProxy = true
        };
        return new HttpClient(handler, disposeHandler: true)
        {
            Timeout = TimeSpan.FromSeconds(10)
        };
    }

    public static async Task<LiveVpnIpResult> FetchLiveIpAsync(bool useLocalProxy = false, CancellationToken ct = default)
    {
        bool ownsClient = useLocalProxy && LocalProxy.IsRunning;
        var client = CreateClient(useLocalProxy);
        try
        {
            try
            {
                using var req = new HttpRequestMessage(HttpMethod.Get, "https://ipwho.is/");
                req.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/2.0");
                using var resp = await client.SendAsync(req, ct).ConfigureAwait(false);
                if (resp.IsSuccessStatusCode)
                {
                    string json = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                    using var doc = JsonDocument.Parse(json);
                    var root = doc.RootElement;
                    bool success = !root.TryGetProperty("success", out var okEl) || okEl.ValueKind != JsonValueKind.False;
                    if (success)
                    {
                        string ip = root.TryGetProperty("ip", out var ipEl) ? (ipEl.GetString() ?? "Unknown") : "Unknown";
                        string city = root.TryGetProperty("city", out var cityEl) ? (cityEl.GetString() ?? "") : "";
                        string country = root.TryGetProperty("country", out var cEl) ? (cEl.GetString() ?? "") : "";
                        string cc = root.TryGetProperty("country_code", out var ccEl) ? (ccEl.GetString() ?? "") : "";
                        string isp = "Unknown ISP";
                        if (root.TryGetProperty("connection", out var connEl) && connEl.ValueKind == JsonValueKind.Object)
                        {
                            if (connEl.TryGetProperty("isp", out var ispEl) && !string.IsNullOrWhiteSpace(ispEl.GetString()))
                                isp = ispEl.GetString()!;
                            else if (connEl.TryGetProperty("org", out var orgEl) && !string.IsNullOrWhiteSpace(orgEl.GetString()))
                                isp = orgEl.GetString()!;
                        }
                        string loc = string.Join(", ", new[] { city, country }.Where(x => !string.IsNullOrWhiteSpace(x)));
                        return new LiveVpnIpResult(ip, string.IsNullOrWhiteSpace(loc) ? "Detected" : loc, isp, cc.ToUpperInvariant(), true);
                    }
                }
            }
            catch { }

            try
            {
                using var req2 = new HttpRequestMessage(HttpMethod.Get, "https://ipapi.co/json/");
                req2.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/2.0");
                using var resp2 = await client.SendAsync(req2, ct).ConfigureAwait(false);
                if (resp2.IsSuccessStatusCode)
                {
                    string json = await resp2.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                    using var doc = JsonDocument.Parse(json);
                    var root = doc.RootElement;
                    string ip = root.TryGetProperty("ip", out var ipEl) ? (ipEl.GetString() ?? "Unknown") : "Unknown";
                    string city = root.TryGetProperty("city", out var cityEl) ? (cityEl.GetString() ?? "") : "";
                    string country = root.TryGetProperty("country_name", out var cEl) ? (cEl.GetString() ?? "") : "";
                    string cc = root.TryGetProperty("country_code", out var ccEl) ? (ccEl.GetString() ?? "") : "";
                    string isp = root.TryGetProperty("org", out var orgEl) ? (orgEl.GetString() ?? "Unknown ISP") : "Unknown ISP";
                    string loc = string.Join(", ", new[] { city, country }.Where(x => !string.IsNullOrWhiteSpace(x)));
                    return new LiveVpnIpResult(ip, string.IsNullOrWhiteSpace(loc) ? "Detected" : loc, isp, cc.ToUpperInvariant(), true);
                }
            }
            catch { }

            try
            {
                using var req3 = new HttpRequestMessage(HttpMethod.Get, "https://www.cloudflare.com/cdn-cgi/trace");
                using var resp3 = await client.SendAsync(req3, ct).ConfigureAwait(false);
                if (resp3.IsSuccessStatusCode)
                {
                    string trace = await resp3.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                    string ip = ExtractTraceField(trace, "ip");
                    string loc = ExtractTraceField(trace, "loc");
                    if (IPAddress.TryParse(ip, out _))
                        return new LiveVpnIpResult(ip, string.IsNullOrWhiteSpace(loc) ? "Edge Verified" : loc, "Verified Exit Relay", loc.ToUpperInvariant(), true);
                }
            }
            catch { }

            return new LiveVpnIpResult("Unavailable", "Offline / Blocked", "—", "", false);
        }
        finally
        {
            if (ownsClient) client.Dispose();
        }
    }

    public static bool TryParseCustomProxy(string rawHostOrUrl, string rawPort, out VpnRelayEndpoint? endpoint, out string error)
    {
        endpoint = null;
        error = "";
        string raw = (rawHostOrUrl ?? "").Trim();
        string portText = (rawPort ?? "").Trim();
        if (string.IsNullOrWhiteSpace(raw))
        {
            error = "Enter a proxy host or URL (e.g. socks5://1.2.3.4:1080).";
            return false;
        }

        ProxyProtocol proto = ProxyProtocol.Http;
        if (raw.StartsWith("socks5://", StringComparison.OrdinalIgnoreCase) || raw.StartsWith("socks5h://", StringComparison.OrdinalIgnoreCase))
        {
            proto = ProxyProtocol.Socks5;
            raw = raw[(raw.IndexOf("://", StringComparison.Ordinal) + 3)..];
        }
        else if (raw.StartsWith("socks4://", StringComparison.OrdinalIgnoreCase) || raw.StartsWith("socks4a://", StringComparison.OrdinalIgnoreCase))
        {
            proto = ProxyProtocol.Socks4;
            raw = raw[(raw.IndexOf("://", StringComparison.Ordinal) + 3)..];
        }
        else if (raw.StartsWith("http://", StringComparison.OrdinalIgnoreCase) || raw.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            proto = ProxyProtocol.Http;
            raw = raw[(raw.IndexOf("://", StringComparison.Ordinal) + 3)..];
        }

        int slash = raw.IndexOf('/');
        if (slash >= 0) raw = raw[..slash];

        string host = raw;
        int port = 0;

        int colon = raw.LastIndexOf(':');
        if (colon > 0 && !raw.Contains(']'))
        {
            host = raw[..colon].Trim();
            int.TryParse(raw[(colon + 1)..].Trim(), out port);
        }
        if (port == 0 && !string.IsNullOrWhiteSpace(portText))
        {
            int.TryParse(portText, out port);
        }

        if (string.IsNullOrWhiteSpace(host) || port is <= 0 or > 65535)
        {
            error = "Invalid proxy host or port. Example: 185.199.108.42 and port 8080, or socks5://host:1080.";
            return false;
        }

        endpoint = new VpnRelayEndpoint(host, port, proto, "CUSTOM");
        return true;
    }

    public static async Task<VpnRelayEndpoint?> VerifyCustomProxyAsync(
        string rawHostOrUrl,
        string rawPort,
        string directIp,
        CancellationToken ct = default)
    {
        if (!TryParseCustomProxy(rawHostOrUrl, rawPort, out var candidate, out _) || candidate == null)
            return null;

        var verified = await ProbeRelayExitIpAsync(candidate, directIp, 7000, ct).ConfigureAwait(false);
        if (verified != null) return verified;

        // If user entered bare host:port without scheme, auto-probe SOCKS5 fallback
        bool explicitScheme = rawHostOrUrl.Contains("://", StringComparison.Ordinal);
        if (!explicitScheme && candidate.Protocol == ProxyProtocol.Http)
        {
            var socksCandidate = candidate with { Protocol = ProxyProtocol.Socks5 };
            return await ProbeRelayExitIpAsync(socksCandidate, directIp, 7000, ct).ConfigureAwait(false);
        }
        return null;
    }

    private static readonly ConcurrentDictionary<string, (DateTime ExpiresUtc, List<VpnRelayEndpoint> Items)> CandidateCache = new(StringComparer.OrdinalIgnoreCase);

    public static async Task<IReadOnlyList<VpnRelayEndpoint>> DiscoverVerifiedRelaysAsync(
        string countryCode,
        string directIp,
        CancellationToken ct = default)
    {
        string cc = string.IsNullOrWhiteSpace(countryCode) ? "US" : countryCode.Trim().ToUpperInvariant();
        var candidates = await FetchCandidatesForCountryAsync(cc, ct).ConfigureAwait(false);
        if (candidates.Count == 0) return Array.Empty<VpnRelayEndpoint>();
        return await VerifyPoolAsync(candidates, directIp, maxVerified: 4, maxCandidates: 84, ct).ConfigureAwait(false);
    }

    public static async Task<IReadOnlyList<VpnRelayEndpoint>> DiscoverFastestRelaysAsync(
        string preferredCode,
        string directIp,
        CancellationToken ct = default)
    {
        var order = new List<string>();
        if (!string.IsNullOrWhiteSpace(preferredCode)) order.Add(preferredCode.Trim().ToUpperInvariant());
        foreach (var fallback in new[] { "DE", "NL", "GB", "US", "SG", "FR" })
        {
            if (!order.Contains(fallback, StringComparer.OrdinalIgnoreCase)) order.Add(fallback);
        }

        // First pull preferred country + global pool concurrently
        var tasks = new List<Task<List<VpnRelayEndpoint>>>
        {
            FetchCandidatesForCountryAsync(order[0], ct),
            FetchGlobalFastCandidatesAsync(ct)
        };
        var lists = await Task.WhenAll(tasks).ConfigureAwait(false);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var merged = new List<VpnRelayEndpoint>();
        foreach (var list in lists)
        {
            foreach (var r in list)
            {
                string key = $"{r.Protocol}:{r.Host}:{r.Port}";
                if (seen.Add(key)) merged.Add(r);
            }
        }
        if (merged.Count == 0) return Array.Empty<VpnRelayEndpoint>();
        return await VerifyPoolAsync(merged, directIp, maxVerified: 5, maxCandidates: 108, ct).ConfigureAwait(false);
    }

    private static async Task<IReadOnlyList<VpnRelayEndpoint>> VerifyPoolAsync(
        List<VpnRelayEndpoint> candidates,
        string directIp,
        int maxVerified,
        int maxCandidates,
        CancellationToken ct)
    {
        var verified = new ConcurrentBag<VpnRelayEndpoint>();
        using var gate = new SemaphoreSlim(36);
        using var poolCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
        poolCts.CancelAfter(TimeSpan.FromSeconds(14));

        var batch = candidates.Take(maxCandidates).ToList();
        var tasks = batch.Select(async c =>
        {
            try
            {
                await gate.WaitAsync(poolCts.Token).ConfigureAwait(false);
            }
            catch
            {
                return;
            }
            try
            {
                if (verified.Count >= maxVerified || poolCts.IsCancellationRequested) return;
                var ok = await ProbeRelayExitIpAsync(c, directIp, 4800, poolCts.Token).ConfigureAwait(false);
                if (ok != null)
                {
                    verified.Add(ok);
                    if (verified.Count >= maxVerified)
                    {
                        poolCts.Cancel();
                    }
                }
            }
            finally
            {
                gate.Release();
            }
        });

        try { await Task.WhenAll(tasks).ConfigureAwait(false); } catch { }
        return verified.OrderBy(v => v.LatencyMs).ToList();
    }

    private static async Task<VpnRelayEndpoint?> ProbeRelayExitIpAsync(
        VpnRelayEndpoint candidate,
        string directIp,
        int timeoutMs,
        CancellationToken ct)
    {
        var sw = System.Diagnostics.Stopwatch.StartNew();
        // Try Cloudflare trace first (fast & rarely blocked), then api.ipify.org, then plain HTTP ip-api fallback
        string? exitIp = await ProbeHttpsTraceAsync(candidate, "www.cloudflare.com", "/cdn-cgi/trace", true, timeoutMs, ct).ConfigureAwait(false);
        if (string.IsNullOrEmpty(exitIp))
        {
            exitIp = await ProbeHttpsTraceAsync(candidate, "api.ipify.org", "/?format=text", false, timeoutMs, ct).ConfigureAwait(false);
        }
        if (string.IsNullOrEmpty(exitIp) && candidate.Protocol == ProxyProtocol.Http)
        {
            exitIp = await ProbeHttpPlainIpAsync(candidate, timeoutMs, ct).ConfigureAwait(false);
        }

        if (string.IsNullOrEmpty(exitIp)) return null;
        if (!string.IsNullOrWhiteSpace(directIp) && string.Equals(exitIp, directIp.Trim(), StringComparison.OrdinalIgnoreCase))
            return null; // Reject transparent proxies that leak the real IP!

        sw.Stop();
        return candidate with { ExitIp = exitIp, LatencyMs = (int)Math.Max(1, sw.ElapsedMilliseconds) };
    }

    private static async Task<string?> ProbeHttpsTraceAsync(
        VpnRelayEndpoint candidate,
        string host,
        string path,
        bool isCloudflareTrace,
        int timeoutMs,
        CancellationToken ct)
    {
        TcpClient? tcp = null;
        try
        {
            tcp = await VeltoLocalProxyServer.TryOpenTunnelAsync(candidate, host, 443, timeoutMs, ct).ConfigureAwait(false);
            if (tcp == null) return null;

            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(timeoutMs);
            await using var ssl = new SslStream(tcp.GetStream(), leaveInnerStreamOpen: false);
            await ssl.AuthenticateAsClientAsync(new SslClientAuthenticationOptions
            {
                TargetHost = host
            }, tCts.Token).ConfigureAwait(false);

            byte[] req = Encoding.ASCII.GetBytes($"GET {path} HTTP/1.1\r\nHost: {host}\r\nConnection: close\r\nUser-Agent: VeltoBrowser/2.0\r\n\r\n");
            await ssl.WriteAsync(req, tCts.Token).ConfigureAwait(false);
            await ssl.FlushAsync(tCts.Token).ConfigureAwait(false);

            var sb = new StringBuilder(512);
            var buf = new byte[1024];
            while (sb.Length < 4096)
            {
                int n = await ssl.ReadAsync(buf, tCts.Token).ConfigureAwait(false);
                if (n <= 0) break;
                sb.Append(Encoding.ASCII.GetString(buf, 0, n));
                string raw = sb.ToString();
                int split = raw.IndexOf("\r\n\r\n", StringComparison.Ordinal);
                if (split >= 0)
                {
                    string header = raw[..split];
                    int lineEnd = header.IndexOf("\r\n", StringComparison.Ordinal);
                    string statusLine = lineEnd > 0 ? header[..lineEnd] : header;
                    if (!statusLine.Contains(" 200", StringComparison.Ordinal)) return null;

                    string body = raw[(split + 4)..];
                    string token = isCloudflareTrace
                        ? ExtractTraceField(body, "ip")
                        : body.Trim().Split(new[] { '\r', '\n', ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries).FirstOrDefault() ?? "";
                    if (IPAddress.TryParse(token, out var parsed) && !IPAddress.IsLoopback(parsed))
                        return token;
                }
            }
            return null;
        }
        catch
        {
            return null;
        }
        finally
        {
            tcp?.Dispose();
        }
    }

    private static async Task<string?> ProbeHttpPlainIpAsync(VpnRelayEndpoint candidate, int timeoutMs, CancellationToken ct)
    {
        TcpClient? tcp = null;
        try
        {
            tcp = new TcpClient { NoDelay = true };
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(timeoutMs);
            await tcp.ConnectAsync(candidate.Host, candidate.Port, tCts.Token).ConfigureAwait(false);
            var stream = tcp.GetStream();
            byte[] req = Encoding.ASCII.GetBytes("GET http://icanhazip.com/ HTTP/1.1\r\nHost: icanhazip.com\r\nConnection: close\r\nUser-Agent: VeltoBrowser/2.0\r\n\r\n");
            await stream.WriteAsync(req, tCts.Token).ConfigureAwait(false);
            await stream.FlushAsync(tCts.Token).ConfigureAwait(false);

            var sb = new StringBuilder(512);
            var buf = new byte[1024];
            while (sb.Length < 2048)
            {
                int n = await stream.ReadAsync(buf, tCts.Token).ConfigureAwait(false);
                if (n <= 0) break;
                sb.Append(Encoding.ASCII.GetString(buf, 0, n));
                string raw = sb.ToString();
                int split = raw.IndexOf("\r\n\r\n", StringComparison.Ordinal);
                if (split >= 0)
                {
                    string header = raw[..split];
                    int lineEnd = header.IndexOf("\r\n", StringComparison.Ordinal);
                    string statusLine = lineEnd > 0 ? header[..lineEnd] : header;
                    if (!statusLine.Contains(" 200", StringComparison.Ordinal)) return null;
                    string token = raw[(split + 4)..].Trim().Split(new[] { '\r', '\n', ' ', '\t' }, StringSplitOptions.RemoveEmptyEntries).FirstOrDefault() ?? "";
                    if (IPAddress.TryParse(token, out var parsed) && !IPAddress.IsLoopback(parsed))
                        return token;
                }
            }
            return null;
        }
        catch
        {
            return null;
        }
        finally
        {
            tcp?.Dispose();
        }
    }

    private static async Task<List<VpnRelayEndpoint>> FetchCandidatesForCountryAsync(string cc, CancellationToken ct)
    {
        string cacheKey = $"cc:{cc}";
        if (CandidateCache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow && cached.Items.Count > 0)
            return cached.Items;

        var t1 = FetchProxyScrapeAsync($"https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=9000&country={cc}", ProxyProtocol.Http, cc, ct);
        var t2 = FetchProxyScrapeAsync($"https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=9000&country={cc}", ProxyProtocol.Socks5, cc, ct);
        var t3 = FetchProxyScrapeAsync($"https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks4&timeout=9000&country={cc}", ProxyProtocol.Socks4, cc, ct);
        var t4 = FetchGeonodeAsync($"https://proxylist.geonode.com/api/proxy-list?limit=60&page=1&sort_by=lastChecked&sort_type=desc&country={cc}&protocols=socks5%2Csocks4%2Chttp%2Chttps", cc, ct);
        var t5 = FetchProxiflyCountryJsonAsync(cc, ct);
        var t6 = FetchProxyScrapeV4Async($"https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=text&timeout=9000&country={cc}", cc, ct);

        var all = await Task.WhenAll(t1, t2, t3, t4, t5, t6).ConfigureAwait(false);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var results = new List<VpnRelayEndpoint>();
        foreach (var list in new[] { all[3], all[4], all[5], all[1], all[2], all[0] })
        {
            foreach (var r in list)
            {
                if (IsUnsafeProxyHost(r.Host)) continue;
                string key = $"{r.Protocol}:{r.Host}:{r.Port}";
                if (seen.Add(key)) results.Add(r);
            }
        }
        if (results.Count > 0)
            CandidateCache[cacheKey] = (DateTime.UtcNow.AddSeconds(90), results);
        return results;
    }

    private static async Task<List<VpnRelayEndpoint>> FetchGlobalFastCandidatesAsync(CancellationToken ct)
    {
        const string cacheKey = "global:fast";
        if (CandidateCache.TryGetValue(cacheKey, out var cached) && cached.ExpiresUtc > DateTime.UtcNow && cached.Items.Count > 0)
            return cached.Items;

        var t1 = FetchGeonodeAsync("https://proxylist.geonode.com/api/proxy-list?limit=60&page=1&sort_by=lastChecked&sort_type=desc&protocols=socks5%2Csocks4%2Chttp%2Chttps", "AUTO", ct);
        var t2 = FetchProxyScrapeV4Async("https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=text&timeout=8000&country=all", "AUTO", ct);
        var t3 = FetchProxyScrapeAsync("https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=8000&country=all", ProxyProtocol.Socks5, "AUTO", ct);
        var t4 = FetchProxyScrapeAsync("https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks4&timeout=8000&country=all", ProxyProtocol.Socks4, "AUTO", ct);
        var t5 = FetchPlainProxyListAsync("https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/socks5.txt", ProxyProtocol.Socks5, "AUTO", 28, ct);
        var t6 = FetchPlainProxyListAsync("https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/http.txt", ProxyProtocol.Http, "AUTO", 28, ct);
        var t7 = FetchPlainProxyListAsync("https://raw.githubusercontent.com/TheSpeedX/SOCKS-List/master/socks5.txt", ProxyProtocol.Socks5, "AUTO", 24, ct);
        var t8 = FetchPlainProxyListAsync("https://raw.githubusercontent.com/TheSpeedX/SOCKS-List/master/socks4.txt", ProxyProtocol.Socks4, "AUTO", 24, ct);
        var t9 = FetchPlainProxyListAsync("https://raw.githubusercontent.com/hookzof/socks5_list/master/proxy.txt", ProxyProtocol.Socks5, "AUTO", 24, ct);

        var all = await Task.WhenAll(t1, t2, t3, t4, t5, t6, t7, t8, t9).ConfigureAwait(false);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var results = new List<VpnRelayEndpoint>();
        foreach (var list in all)
        {
            foreach (var r in list.Take(24))
            {
                if (IsUnsafeProxyHost(r.Host)) continue;
                string key = $"{r.Protocol}:{r.Host}:{r.Port}";
                if (seen.Add(key)) results.Add(r);
            }
        }
        if (results.Count > 0)
            CandidateCache[cacheKey] = (DateTime.UtcNow.AddSeconds(90), results);
        return results;
    }

    private static async Task<List<VpnRelayEndpoint>> FetchProxyScrapeAsync(string url, ProxyProtocol proto, string cc, CancellationToken ct)
    {
        return await FetchPlainProxyListAsync(url, proto, cc, 40, ct).ConfigureAwait(false);
    }

    private static async Task<List<VpnRelayEndpoint>> FetchPlainProxyListAsync(string url, ProxyProtocol proto, string cc, int limit, CancellationToken ct)
    {
        var list = new List<VpnRelayEndpoint>();
        try
        {
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(4500);
            string body = await DirectClient.GetStringAsync(url, tCts.Token).ConfigureAwait(false);
            foreach (var line in body.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
            {
                string trimmed = line.Trim();
                int colon = trimmed.LastIndexOf(':');
                if (colon <= 0) continue;
                string host = trimmed[..colon].Trim();
                if (!int.TryParse(trimmed[(colon + 1)..].Trim(), out int port) || port is <= 0 or > 65535) continue;
                list.Add(new VpnRelayEndpoint(host, port, proto, cc));
                if (list.Count >= limit) break;
            }
        }
        catch { }
        return list;
    }

    private static async Task<List<VpnRelayEndpoint>> FetchProxyScrapeV4Async(string url, string fallbackCc, CancellationToken ct)
    {
        var list = new List<VpnRelayEndpoint>();
        try
        {
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(4500);
            string body = await DirectClient.GetStringAsync(url, tCts.Token).ConfigureAwait(false);
            foreach (var line in body.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
            {
                string s = line.Trim();
                if (TryParseCustomProxy(s, "", out var ep, out _) && ep != null)
                {
                    list.Add(ep with { CountryCode = fallbackCc });
                    if (list.Count >= 40) break;
                }
            }
        }
        catch { }
        return list;
    }

    private static async Task<List<VpnRelayEndpoint>> FetchGeonodeAsync(string url, string fallbackCc, CancellationToken ct)
    {
        var list = new List<VpnRelayEndpoint>();
        try
        {
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(5000);
            string json = await DirectClient.GetStringAsync(url, tCts.Token).ConfigureAwait(false);
            using var doc = JsonDocument.Parse(json);
            if (!doc.RootElement.TryGetProperty("data", out var dataEl) || dataEl.ValueKind != JsonValueKind.Array)
                return list;
            foreach (var item in dataEl.EnumerateArray())
            {
                string ip = item.TryGetProperty("ip", out var ipEl) ? (ipEl.GetString() ?? "") : "";
                string portStr = item.TryGetProperty("port", out var pEl) ? (pEl.ValueKind == JsonValueKind.Number ? pEl.GetInt32().ToString() : (pEl.GetString() ?? "")) : "";
                string cc = item.TryGetProperty("country", out var cEl) ? (cEl.GetString() ?? fallbackCc) : fallbackCc;
                if (string.IsNullOrWhiteSpace(ip) || !int.TryParse(portStr, out int port) || port is <= 0 or > 65535) continue;
                ProxyProtocol proto = ProxyProtocol.Http;
                bool supported = false;
                if (item.TryGetProperty("protocols", out var prEl) && prEl.ValueKind == JsonValueKind.Array)
                {
                    foreach (var p in prEl.EnumerateArray())
                    {
                        string ps = p.GetString() ?? "";
                        if (ps.Equals("socks5", StringComparison.OrdinalIgnoreCase))
                        {
                            proto = ProxyProtocol.Socks5;
                            supported = true;
                            break;
                        }
                        if (ps.Equals("socks4", StringComparison.OrdinalIgnoreCase))
                        {
                            proto = ProxyProtocol.Socks4;
                            supported = true;
                        }
                        else if (ps.Equals("http", StringComparison.OrdinalIgnoreCase) || ps.Equals("https", StringComparison.OrdinalIgnoreCase))
                        {
                            if (!supported) proto = ProxyProtocol.Http;
                            supported = true;
                        }
                    }
                }
                if (!supported) continue;
                list.Add(new VpnRelayEndpoint(ip.Trim(), port, proto, cc.ToUpperInvariant()));
            }
        }
        catch { }
        return list;
    }

    private static async Task<List<VpnRelayEndpoint>> FetchProxiflyCountryJsonAsync(string cc, CancellationToken ct)
    {
        var list = new List<VpnRelayEndpoint>();
        try
        {
            using var tCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            tCts.CancelAfter(4500);
            string url = $"https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/countries/{cc.ToUpperInvariant()}/data.json";
            string json = await DirectClient.GetStringAsync(url, tCts.Token).ConfigureAwait(false);
            using var doc = JsonDocument.Parse(json);
            if (doc.RootElement.ValueKind != JsonValueKind.Array) return list;
            foreach (var item in doc.RootElement.EnumerateArray())
            {
                string protoStr = item.TryGetProperty("protocol", out var prEl) ? (prEl.GetString() ?? "") : "";
                if (!protoStr.Equals("socks5", StringComparison.OrdinalIgnoreCase) &&
                    !protoStr.Equals("socks4", StringComparison.OrdinalIgnoreCase) &&
                    !protoStr.Equals("http", StringComparison.OrdinalIgnoreCase) &&
                    !protoStr.Equals("https", StringComparison.OrdinalIgnoreCase))
                    continue;
                ProxyProtocol proto = protoStr.Equals("socks5", StringComparison.OrdinalIgnoreCase)
                    ? ProxyProtocol.Socks5
                    : protoStr.Equals("socks4", StringComparison.OrdinalIgnoreCase)
                        ? ProxyProtocol.Socks4
                        : ProxyProtocol.Http;
                string ip = item.TryGetProperty("ip", out var ipEl) ? (ipEl.GetString() ?? "") : "";
                int port = item.TryGetProperty("port", out var portEl) && portEl.ValueKind == JsonValueKind.Number ? portEl.GetInt32() : 0;
                if (string.IsNullOrWhiteSpace(ip) || port is <= 0 or > 65535) continue;
                list.Add(new VpnRelayEndpoint(ip.Trim(), port, proto, cc.ToUpperInvariant()));
                if (list.Count >= 40) break;
            }
        }
        catch { }
        return list;
    }

    private static bool IsUnsafeProxyHost(string host)
    {
        if (string.IsNullOrWhiteSpace(host)) return true;
        if (host.Equals("localhost", StringComparison.OrdinalIgnoreCase)) return true;
        if (IPAddress.TryParse(host, out var ip))
        {
            if (IPAddress.IsLoopback(ip) || ip.Equals(IPAddress.Any) || ip.Equals(IPAddress.IPv6Any)) return true;
            if (ip.AddressFamily == AddressFamily.InterNetwork)
            {
                var b = ip.GetAddressBytes();
                if (b[0] == 10 || b[0] == 127 || (b[0] == 192 && b[1] == 168) || (b[0] == 172 && b[1] >= 16 && b[1] <= 31) || (b[0] == 169 && b[1] == 254))
                    return true;
            }
        }
        return false;
    }

    private static string ExtractTraceField(string trace, string key)
    {
        string prefix = key + "=";
        foreach (var line in trace.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries))
        {
            if (line.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                return line[prefix.Length..].Trim();
        }
        return "";
    }
}
