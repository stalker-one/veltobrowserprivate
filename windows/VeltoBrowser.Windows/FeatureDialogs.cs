using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;

namespace VeltoBrowser.Windows;

internal static class VeltoHttpPool
{
    internal static readonly HttpClient Client = new(new SocketsHttpHandler
    {
        PooledConnectionLifetime = TimeSpan.FromMinutes(10),
        AutomaticDecompression = System.Net.DecompressionMethods.GZip | System.Net.DecompressionMethods.Deflate
    })
    {
        Timeout = TimeSpan.FromSeconds(30)
    };

    internal static readonly HttpClient DownloadClient = new(new SocketsHttpHandler
    {
        PooledConnectionLifetime = TimeSpan.FromMinutes(10)
    })
    {
        Timeout = Timeout.InfiniteTimeSpan
    };
}

public static class VeltoDownloadEngine
{
    private static readonly object TokenLock = new();
    private static readonly Dictionary<string, CancellationTokenSource> ActiveTokens = new();

    public static void StartOrResume(DownloadRecord record, List<DownloadRecord> storeList, Action onProgress)
    {
        if (!storeList.Contains(record)) storeList.Insert(0, record);
        if (string.IsNullOrEmpty(record.LocalPath))
        {
            record.LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, SanitizeFileName(record.FileName));
        }

        CancellationTokenSource cts;
        lock (TokenLock)
        {
            if (ActiveTokens.TryGetValue(record.Id, out var existingCts))
            {
                existingCts.Cancel();
                existingCts.Dispose();
            }
            cts = new CancellationTokenSource();
            ActiveTokens[record.Id] = cts;
        }

        record.Status = "Downloading";
        record.SpeedLabel = "Connecting...";
        VeltoStorage.SaveDownloads(storeList);
        onProgress();

        _ = Task.Run(async () =>
        {
            string partPath = record.LocalPath + ".part";
            try
            {
                long existingLen = File.Exists(partPath) ? new FileInfo(partPath).Length : 0L;
                using var req = new HttpRequestMessage(HttpMethod.Get, record.Url);
                req.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
                if (existingLen > 0)
                {
                    req.Headers.Range = new RangeHeaderValue(existingLen, null);
                }

                using var resp = await VeltoHttpPool.DownloadClient.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, cts.Token);
                if (!resp.IsSuccessStatusCode && (int)resp.StatusCode != 206)
                {
                    throw new HttpRequestException($"HTTP {(int)resp.StatusCode}");
                }

                if ((int)resp.StatusCode == 206)
                {
                    record.TotalBytes = existingLen + (resp.Content.Headers.ContentLength ?? 0L);
                    record.DownloadedBytes = existingLen;
                }
                else
                {
                    existingLen = 0;
                    record.TotalBytes = resp.Content.Headers.ContentLength ?? 0L;
                    record.DownloadedBytes = 0;
                }

                Directory.CreateDirectory(Path.GetDirectoryName(record.LocalPath) ?? VeltoStorage.DownloadsDirectory);
                await using var input = await resp.Content.ReadAsStreamAsync(cts.Token);
                await using (var output = new FileStream(partPath, existingLen > 0 ? FileMode.Append : FileMode.Create, FileAccess.Write, FileShare.None))
                {
                    byte[] buffer = new byte[65536];
                    var sw = Stopwatch.StartNew();
                    long bytesSince = 0;
                    int read;
                    while ((read = await input.ReadAsync(buffer, cts.Token)) > 0)
                    {
                        await output.WriteAsync(buffer.AsMemory(0, read), cts.Token);
                        record.DownloadedBytes += read;
                        bytesSince += read;
                        if (sw.ElapsedMilliseconds >= 350)
                        {
                            double mbps = (bytesSince / (1024.0 * 1024.0)) / Math.Max(0.05, sw.ElapsedMilliseconds / 1000.0);
                            record.SpeedLabel = $"{mbps:0.0} MB/s";
                            sw.Restart();
                            bytesSince = 0;
                            onProgress();
                        }
                    }
                }

                if (File.Exists(record.LocalPath)) File.Delete(record.LocalPath);
                File.Move(partPath, record.LocalPath);
                record.Status = "Completed";
                record.SpeedLabel = "Completed";
            }
            catch (OperationCanceledException)
            {
                if (record.Status != "Deleted")
                {
                    record.Status = "Paused";
                    record.SpeedLabel = "Paused";
                }
            }
            catch
            {
                record.Status = "Failed";
                record.SpeedLabel = "Failed";
            }
            finally
            {
                lock (TokenLock)
                {
                    if (ActiveTokens.TryGetValue(record.Id, out var cur) && ReferenceEquals(cur, cts))
                    {
                        ActiveTokens.Remove(record.Id);
                    }
                }
                cts.Dispose();
                VeltoStorage.SaveDownloads(storeList);
                onProgress();
            }
        });
    }

    public static void Pause(DownloadRecord record, List<DownloadRecord> storeList, Action onChanged)
    {
        lock (TokenLock)
        {
            if (ActiveTokens.TryGetValue(record.Id, out var cts))
            {
                cts.Cancel();
            }
        }
        if (record.Status == "Downloading")
        {
            record.Status = "Paused";
            record.SpeedLabel = "Paused";
            VeltoStorage.SaveDownloads(storeList);
            onChanged();
        }
    }

    public static void DeleteFromDisk(DownloadRecord record, List<DownloadRecord> storeList, Action onChanged)
    {
        record.Status = "Deleted";
        lock (TokenLock)
        {
            if (ActiveTokens.TryGetValue(record.Id, out var cts))
            {
                cts.Cancel();
            }
        }
        try { if (!string.IsNullOrEmpty(record.LocalPath) && File.Exists(record.LocalPath)) File.Delete(record.LocalPath); } catch { }
        try { if (!string.IsNullOrEmpty(record.LocalPath) && File.Exists(record.LocalPath + ".part")) File.Delete(record.LocalPath + ".part"); } catch { }
        storeList.Remove(record);
        VeltoStorage.SaveDownloads(storeList);
        onChanged();
    }

    public static void OpenFile(DownloadRecord record)
    {
        if (!string.IsNullOrEmpty(record.LocalPath) && File.Exists(record.LocalPath))
        {
            Process.Start(new ProcessStartInfo(record.LocalPath) { UseShellExecute = true });
        }
    }

    public static void OpenFolder()
    {
        Process.Start(new ProcessStartInfo(VeltoStorage.DownloadsDirectory) { UseShellExecute = true });
    }

    private static string SanitizeFileName(string name)
    {
        if (string.IsNullOrWhiteSpace(name)) return "velto_download.bin";
        foreach (char c in Path.GetInvalidFileNameChars()) name = name.Replace(c, '_');
        return name;
    }
}

public sealed record NetworkDiagnosticsInfo(
    string PublicIp,
    string Isp,
    string Location,
    string Server,
    string LocalIp,
    string InterfaceName,
    string DeviceOs
);

public sealed record SpeedTestSnapshot(
    string Phase,
    double PingMs,
    double JitterMs,
    double DownloadMbps,
    double UploadMbps,
    double GaugeMbps,
    bool IsRunning,
    bool Completed,
    string? ErrorMessage
);

public static class VeltoSpeedTestService
{
    public static NetworkDiagnosticsInfo GetLocalDiagnostics(string pubIp = "Detecting...", string isp = "Detecting...", string location = "Detecting...")
    {
        string localIp = "Unavailable";
        string ifaceName = "Default";
        try
        {
            foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (ni.OperationalStatus != OperationalStatus.Up || ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                var ip = ni.GetIPProperties().UnicastAddresses
                    .FirstOrDefault(a => a.Address.AddressFamily == AddressFamily.InterNetwork)?.Address.ToString();
                if (!string.IsNullOrEmpty(ip))
                {
                    localIp = ip;
                    ifaceName = $"{ni.Name} ({ni.NetworkInterfaceType})";
                    break;
                }
            }
        }
        catch { }

        return new NetworkDiagnosticsInfo(
            PublicIp: pubIp,
            Isp: isp,
            Location: location,
            Server: "speed.cloudflare.com (Anycast Edge)",
            LocalIp: localIp,
            InterfaceName: ifaceName,
            DeviceOs: $"{Environment.MachineName} · Windows {Environment.OSVersion.Version}"
        );
    }

    public static async Task<NetworkDiagnosticsInfo> FetchRemoteDiagnosticsAsync()
    {
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://ipwho.is/");
            req.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
            using var resp = await VeltoHttpPool.Client.SendAsync(req);
            string json = await resp.Content.ReadAsStringAsync();
            using var doc = JsonDocument.Parse(json);
            var root = doc.RootElement;
            string ip = root.TryGetProperty("ip", out var p1) ? p1.GetString() ?? "--" : "--";
            string city = root.TryGetProperty("city", out var p2) ? p2.GetString() ?? "" : "";
            string country = root.TryGetProperty("country", out var p3) ? p3.GetString() ?? "" : "";
            string isp = root.TryGetProperty("connection", out var conn) && conn.TryGetProperty("isp", out var iEl)
                ? iEl.GetString() ?? "--"
                : (root.TryGetProperty("isp", out var ispEl) ? ispEl.GetString() ?? "--" : "--");
            string loc = $"{city}, {country}".Trim(' ', ',');
            return GetLocalDiagnostics(ip, isp, string.IsNullOrEmpty(loc) ? "--" : loc);
        }
        catch
        {
            return GetLocalDiagnostics("--", "Unavailable", "--");
        }
    }

    public static async Task RunLiveTestAsync(CancellationToken ct, Action<SpeedTestSnapshot> onUpdate)
    {
        double avgPing = 0;
        double jitter = 0;
        double dlMbps = 0;
        double ulMbps = 0;

        try
        {
            onUpdate(new SpeedTestSnapshot("Measuring Ping & Jitter...", 0, 0, 0, 0, 0, true, false, null));
            var pings = new List<double>();
            for (int i = 0; i < 6; i++)
            {
                var sw = Stopwatch.StartNew();
                using var req = new HttpRequestMessage(HttpMethod.Get, "https://speed.cloudflare.com/__down?bytes=0");
                using var resp = await VeltoHttpPool.Client.SendAsync(req, ct);
                resp.EnsureSuccessStatusCode();
                sw.Stop();
                pings.Add(sw.Elapsed.TotalMilliseconds);
                avgPing = pings.Average();
                jitter = pings.Count > 1
                    ? pings.Zip(pings.Skip(1), (a, b) => Math.Abs(a - b)).Average()
                    : 0;
                onUpdate(new SpeedTestSnapshot($"Ping sample {i + 1}/6...", avgPing, jitter, 0, 0, 0, true, false, null));
            }

            onUpdate(new SpeedTestSnapshot("Testing Multi-Chunk Download...", avgPing, jitter, 0, 0, 0, true, false, null));
            var dlSw = Stopwatch.StartNew();
            using (var req = new HttpRequestMessage(HttpMethod.Get, "https://speed.cloudflare.com/__down?bytes=20000000"))
            using (var resp = await VeltoHttpPool.Client.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct))
            {
                resp.EnsureSuccessStatusCode();
                await using var stream = await resp.Content.ReadAsStreamAsync(ct);
                byte[] buffer = new byte[65536];
                long totalRead = 0;
                var pushSw = Stopwatch.StartNew();
                int read;
                while ((read = await stream.ReadAsync(buffer, ct)) > 0)
                {
                    totalRead += read;
                    if (pushSw.ElapsedMilliseconds >= 160)
                    {
                        double liveMbps = (totalRead * 8.0 / 1_000_000.0) / Math.Max(0.05, dlSw.Elapsed.TotalSeconds);
                        dlMbps = liveMbps;
                        onUpdate(new SpeedTestSnapshot("Testing Download Speed...", avgPing, jitter, liveMbps, 0, liveMbps, true, false, null));
                        pushSw.Restart();
                    }
                }
                dlSw.Stop();
                dlMbps = (totalRead * 8.0 / 1_000_000.0) / Math.Max(0.05, dlSw.Elapsed.TotalSeconds);
            }

            onUpdate(new SpeedTestSnapshot("Testing Upload Speed...", avgPing, jitter, dlMbps, 0, dlMbps, true, false, null));
            byte[] payload = new byte[5 * 1024 * 1024];
            new Random(42).NextBytes(payload);
            var ulSw = Stopwatch.StartNew();
            using (var req = new HttpRequestMessage(HttpMethod.Post, "https://speed.cloudflare.com/__up")
            {
                Content = new ByteArrayContent(payload)
            })
            {
                using var resp = await VeltoHttpPool.Client.SendAsync(req, ct);
                resp.EnsureSuccessStatusCode();
            }
            ulSw.Stop();
            ulMbps = (payload.Length * 8.0 / 1_000_000.0) / Math.Max(0.05, ulSw.Elapsed.TotalSeconds);

            onUpdate(new SpeedTestSnapshot("Speed Test Complete", avgPing, jitter, dlMbps, ulMbps, dlMbps, false, true, null));
        }
        catch (OperationCanceledException)
        {
            onUpdate(new SpeedTestSnapshot("Speed Test Stopped", avgPing, jitter, dlMbps, ulMbps, 0, false, false, null));
        }
        catch (Exception ex)
        {
            onUpdate(new SpeedTestSnapshot("Speed Test Interrupted", avgPing, jitter, dlMbps, ulMbps, 0, false, false, ex.Message));
        }
    }
}

public sealed record ReleaseCheckResult(
    bool Ok,
    string TagName,
    string? ExeUrl,
    string? ApkUrl,
    string Message
);

public static class VeltoUpdaterService
{
    public static async Task<ReleaseCheckResult> CheckLatestGitHubReleaseAsync()
    {
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://api.github.com/repos/stalker-one/veltobrowserprivate/releases/latest");
            req.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
            using var resp = await VeltoHttpPool.Client.SendAsync(req);
            resp.EnsureSuccessStatusCode();
            string json = await resp.Content.ReadAsStringAsync();
            using var doc = JsonDocument.Parse(json);
            string tag = doc.RootElement.TryGetProperty("tag_name", out var t) ? t.GetString() ?? "Unknown" : "Unknown";
            string? exeUrl = null;
            string? apkUrl = null;

            if (doc.RootElement.TryGetProperty("assets", out var assets))
            {
                foreach (var a in assets.EnumerateArray())
                {
                    string name = a.GetProperty("name").GetString() ?? "";
                    string url = a.GetProperty("browser_download_url").GetString() ?? "";
                    if (name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) exeUrl = url;
                    else if (name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase)) apkUrl = url;
                }
            }

            string msg = exeUrl != null
                ? $"Latest release {tag} is ready with Velto-Browser-Windows.exe."
                : $"Latest release is {tag}.";
            return new ReleaseCheckResult(true, tag, exeUrl, apkUrl, msg);
        }
        catch (Exception ex)
        {
            return new ReleaseCheckResult(false, "", null, null, "Check failed: " + ex.Message);
        }
    }
}
