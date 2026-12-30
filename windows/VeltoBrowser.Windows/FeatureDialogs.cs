using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;
using Microsoft.Win32;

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

    public static string SanitizeFileName(string name)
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
            if (resp.IsSuccessStatusCode)
            {
                string json = await resp.Content.ReadAsStringAsync();
                using var doc = JsonDocument.Parse(json);
                var root = doc.RootElement;
                bool ok = !root.TryGetProperty("success", out var succEl) || succEl.ValueKind != JsonValueKind.False;
                if (ok)
                {
                    string ip = root.TryGetProperty("ip", out var p1) ? p1.GetString() ?? "--" : "--";
                    string city = root.TryGetProperty("city", out var p2) ? p2.GetString() ?? "" : "";
                    string country = root.TryGetProperty("country", out var p3) ? p3.GetString() ?? "" : "";
                    string isp = root.TryGetProperty("connection", out var conn) && conn.TryGetProperty("isp", out var iEl)
                        ? iEl.GetString() ?? "--"
                        : (root.TryGetProperty("isp", out var ispEl) ? ispEl.GetString() ?? "--" : "--");
                    string loc = $"{city}, {country}".Trim(' ', ',');
                    if (ip != "--")
                        return GetLocalDiagnostics(ip, isp, string.IsNullOrEmpty(loc) ? "--" : loc);
                }
            }
        }
        catch { }

        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://ipapi.co/json/");
            req.Headers.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
            using var resp = await VeltoHttpPool.Client.SendAsync(req);
            if (resp.IsSuccessStatusCode)
            {
                string json = await resp.Content.ReadAsStringAsync();
                using var doc = JsonDocument.Parse(json);
                var root = doc.RootElement;
                string ip = root.TryGetProperty("ip", out var p1) ? p1.GetString() ?? "--" : "--";
                string city = root.TryGetProperty("city", out var p2) ? p2.GetString() ?? "" : "";
                string country = root.TryGetProperty("country_name", out var p3) ? p3.GetString() ?? "" : "";
                string isp = root.TryGetProperty("org", out var orgEl) ? orgEl.GetString() ?? "--" : "--";
                string loc = $"{city}, {country}".Trim(' ', ',');
                return GetLocalDiagnostics(ip, isp, string.IsNullOrEmpty(loc) ? "--" : loc);
            }
        }
        catch { }

        return GetLocalDiagnostics("--", "Unavailable", "--");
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
                using var resp = await VeltoHttpPool.DownloadClient.SendAsync(req, ct);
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
    string ReleaseNotes,
    string? ExeUrl,
    long ExeSizeBytes,
    string? ApkUrl,
    bool IsUpdateAvailable,
    string Message
);

public sealed record UpdateDownloadSnapshot(
    string State,
    long DownloadedBytes,
    long TotalBytes,
    double SpeedMbps,
    string? StagedExePath,
    string? ErrorMessage
);

public static class VeltoPcInstaller
{
    public static string InstallDir => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "VeltoBrowser",
        "App");

    public static string InstalledExePath => Path.Combine(InstallDir, "Velto-Browser-Windows.exe");
    public static string InstalledIcoPath => Path.Combine(InstallDir, "velto.ico");

    public static bool IsInstalled()
    {
        return File.Exists(InstalledExePath);
    }

    public static bool IsRunningFromInstallDir()
    {
        string? running = Environment.ProcessPath;
        if (string.IsNullOrEmpty(running)) return false;
        return string.Equals(
            Path.GetFullPath(running),
            Path.GetFullPath(InstalledExePath),
            StringComparison.OrdinalIgnoreCase);
    }

    public static void EnsureAutoInstalledOnStartup()
    {
        try
        {
            if (IsRunningFromInstallDir()) return;
            if (!IsInstalled() || !Directory.Exists(InstallDir))
            {
                InstallToPc();
                return;
            }
            // Keep runtime dependencies synced in InstallDir if any companion DLLs are missing
            string sourceDir = AppContext.BaseDirectory;
            if (!string.IsNullOrEmpty(sourceDir) && Directory.Exists(sourceDir))
            {
                string? runningExe = Environment.ProcessPath;
                if (!string.IsNullOrEmpty(runningExe) && File.Exists(runningExe))
                {
                    var srcInfo = new FileInfo(runningExe);
                    var dstInfo = new FileInfo(InstalledExePath);
                    if (!dstInfo.Exists || srcInfo.LastWriteTimeUtc > dstInfo.LastWriteTimeUtc || srcInfo.Length != dstInfo.Length)
                    {
                        InstallToPc();
                    }
                }
            }
        }
        catch
        {
            // Never crash startup on silent background PC install
        }
    }

    public static (bool Ok, string Message) InstallToPc()
    {
        try
        {
            Directory.CreateDirectory(InstallDir);

            string? runningExe = Environment.ProcessPath;
            if (string.IsNullOrEmpty(runningExe) || !File.Exists(runningExe))
            {
                return (false, "Could not locate running Velto-Browser executable.");
            }

            if (!IsRunningFromInstallDir())
            {
                string sourceDir = Path.GetDirectoryName(runningExe) ?? AppContext.BaseDirectory;
                if (!string.IsNullOrEmpty(sourceDir) && Directory.Exists(sourceDir))
                {
                    CopyDirectoryRuntimeFiles(sourceDir, InstallDir, Path.GetFullPath(runningExe));
                }
                File.Copy(runningExe, InstalledExePath, overwrite: true);
            }

            // Extract embedded velto.ico cleanly for Windows shortcuts & Control Panel entry
            using (Stream? icoStream = Assembly.GetExecutingAssembly().GetManifestResourceStream("VeltoBrowser.Windows.velto.ico"))
            {
                if (icoStream != null)
                {
                    using var fs = File.Create(InstalledIcoPath);
                    icoStream.CopyTo(fs);
                }
            }

            string iconRef = File.Exists(InstalledIcoPath) ? InstalledIcoPath : InstalledExePath;

            // Desktop & Start Menu shortcuts
            string desktopLnk = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                "Velto-Browser.lnk");
            string startMenuDir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                "Velto-Browser");
            Directory.CreateDirectory(startMenuDir);
            string startMenuLnk = Path.Combine(startMenuDir, "Velto-Browser.lnk");

            CreateShortcut(desktopLnk, InstalledExePath, InstallDir, iconRef, "Velto-Browser Desktop");
            CreateShortcut(startMenuLnk, InstalledExePath, InstallDir, iconRef, "Velto-Browser Desktop");

            // Register HKCU App Paths & Installed Apps entry (no UAC admin required)
            using (RegistryKey? appPath = Registry.CurrentUser.CreateSubKey(
                @"Software\Microsoft\Windows\CurrentVersion\App Paths\Velto-Browser-Windows.exe"))
            {
                appPath?.SetValue("", InstalledExePath);
                appPath?.SetValue("Path", InstallDir);
            }

            using (RegistryKey? uninstall = Registry.CurrentUser.CreateSubKey(
                @"Software\Microsoft\Windows\CurrentVersion\Uninstall\VeltoBrowser"))
            {
                uninstall?.SetValue("DisplayName", "Velto-Browser");
                uninstall?.SetValue("Publisher", "Velto");
                uninstall?.SetValue("DisplayVersion", VeltoUpdaterService.GetCurrentVersionLabel());
                uninstall?.SetValue("DisplayIcon", iconRef);
                uninstall?.SetValue("InstallLocation", InstallDir);
                uninstall?.SetValue("UninstallString", $"cmd /c rd /s /q \"{InstallDir}\"");
                uninstall?.SetValue("NoModify", 1, RegistryValueKind.DWord);
                uninstall?.SetValue("NoRepair", 1, RegistryValueKind.DWord);
            }

            return (true, $"Installed persistently to {InstallDir} (safe to delete installer/download).");
        }
        catch (Exception ex)
        {
            return (false, "PC install error: " + ex.Message);
        }
    }

    private static void CopyDirectoryRuntimeFiles(string srcDir, string dstDir, string runningExeFullPath)
    {
        Directory.CreateDirectory(dstDir);
        foreach (string file in Directory.EnumerateFiles(srcDir))
        {
            string ext = Path.GetExtension(file);
            if (ext.Equals(".pdb", StringComparison.OrdinalIgnoreCase) ||
                ext.Equals(".log", StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }
            string fullSrc = Path.GetFullPath(file);
            if (string.Equals(fullSrc, runningExeFullPath, StringComparison.OrdinalIgnoreCase)) continue;
            string destFile = Path.Combine(dstDir, Path.GetFileName(file));
            try
            {
                File.Copy(file, destFile, overwrite: true);
            }
            catch
            {
                // Skip locked or transient files safely
            }
        }
        foreach (string subDir in Directory.EnumerateDirectories(srcDir))
        {
            string name = Path.GetFileName(subDir);
            if (name.Equals("Updates", StringComparison.OrdinalIgnoreCase) ||
                name.Equals("WebView2Profile", StringComparison.OrdinalIgnoreCase) ||
                name.Equals("Logs", StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }
            CopyDirectoryRuntimeFiles(subDir, Path.Combine(dstDir, name), runningExeFullPath);
        }
    }

    private static void CreateShortcut(string lnkPath, string targetExe, string workDir, string iconPath, string desc)
    {
        Type? shellType = Type.GetTypeFromProgID("WScript.Shell");
        if (shellType == null) return;
        object? shell = Activator.CreateInstance(shellType);
        if (shell == null) return;
        try
        {
            object? sc = shellType.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, shell, new object[] { lnkPath });
            if (sc == null) return;
            Type scType = sc.GetType();
            scType.InvokeMember("TargetPath", BindingFlags.SetProperty, null, sc, new object[] { targetExe });
            scType.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, sc, new object[] { workDir });
            scType.InvokeMember("IconLocation", BindingFlags.SetProperty, null, sc, new object[] { iconPath + ",0" });
            scType.InvokeMember("Description", BindingFlags.SetProperty, null, sc, new object[] { desc });
            scType.InvokeMember("Save", BindingFlags.InvokeMethod, null, sc, null);
            if (Marshal.IsComObject(sc)) Marshal.ReleaseComObject(sc);
        }
        finally
        {
            if (Marshal.IsComObject(shell)) Marshal.ReleaseComObject(shell);
        }
    }
}

public static class VeltoUpdaterService
{
    public static string UpdatesDirectory => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "VeltoBrowser",
        "Updates");

    public static string GetCurrentVersionLabel()
    {
        var v = Assembly.GetExecutingAssembly().GetName().Version;
        if (v == null) return "1.1.0";
        int build = Math.Max(0, v.Build);
        return $"{v.Major}.{v.Minor}.{build}";
    }

    public static bool IsRemoteVersionNewer(string remoteTag)
    {
        var cur = Assembly.GetExecutingAssembly().GetName().Version ?? new Version(1, 1, 0);
        string cleaned = (remoteTag ?? "").Trim().TrimStart('v', 'V');
        var parts = cleaned.Split('.', '-', '_');
        int[] r = new int[3];
        for (int i = 0; i < Math.Min(3, parts.Length); i++)
        {
            int.TryParse(parts[i], out r[i]);
        }
        int[] l = { cur.Major, cur.Minor, Math.Max(0, cur.Build) };
        for (int i = 0; i < 3; i++)
        {
            if (r[i] > l[i]) return true;
            if (r[i] < l[i]) return false;
        }
        return false;
    }

    private const string RepoSlug = "stalker-one/veltobrowserprivate";
    private static readonly object CacheGate = new();
    private static ReleaseCheckResult? _cachedResult;
    private static string? _cachedEtag;
    private static long _cachedAtTick;

    public static async Task<ReleaseCheckResult> CheckLatestGitHubReleaseAsync(bool forceRefresh = false)
    {
        ReleaseCheckResult? snapshotCached;
        string? snapshotEtag;
        long snapshotTick;
        lock (CacheGate)
        {
            snapshotCached = _cachedResult;
            snapshotEtag = _cachedEtag;
            snapshotTick = _cachedAtTick;
        }

        if (!forceRefresh &&
            snapshotCached != null &&
            snapshotCached.Ok &&
            Environment.TickCount64 - snapshotTick < 120_000)
        {
            return snapshotCached;
        }

        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, $"https://api.github.com/repos/{RepoSlug}/releases/latest");
            req.Headers.UserAgent.ParseAdd($"VeltoBrowser-Windows/{GetCurrentVersionLabel()}");
            req.Headers.Accept.ParseAdd("application/vnd.github+json");
            if (!string.IsNullOrWhiteSpace(snapshotEtag) && snapshotCached != null && snapshotCached.Ok)
            {
                req.Headers.TryAddWithoutValidation("If-None-Match", snapshotEtag);
            }

            using var resp = await VeltoHttpPool.Client.SendAsync(req);

            if (resp.StatusCode == HttpStatusCode.NotModified && snapshotCached != null && snapshotCached.Ok)
            {
                lock (CacheGate)
                {
                    _cachedAtTick = Environment.TickCount64;
                }
                return snapshotCached;
            }

            if (resp.StatusCode == HttpStatusCode.Forbidden ||
                resp.StatusCode == HttpStatusCode.TooManyRequests ||
                !resp.IsSuccessStatusCode)
            {
                var webFallback = await TryCheckViaGitHubWebAsync();
                if (webFallback != null && webFallback.Ok)
                {
                    lock (CacheGate)
                    {
                        _cachedResult = webFallback;
                        _cachedAtTick = Environment.TickCount64;
                    }
                    return webFallback;
                }

                if (snapshotCached != null && snapshotCached.Ok)
                {
                    return snapshotCached;
                }

                string statusDetail = resp.StatusCode == HttpStatusCode.Forbidden || resp.StatusCode == HttpStatusCode.TooManyRequests
                    ? "GitHub API rate limit reached and release page fallback could not connect."
                    : $"GitHub returned HTTP {(int)resp.StatusCode} ({resp.ReasonPhrase}).";
                return new ReleaseCheckResult(false, "", "", null, 0L, null, false, $"Update check failed: {statusDetail}");
            }

            string json = await resp.Content.ReadAsStringAsync();
            string? nextEtag = resp.Headers.ETag?.Tag;
            using var doc = JsonDocument.Parse(json);
            var root = doc.RootElement;

            string tag = root.TryGetProperty("tag_name", out var t) ? t.GetString() ?? "Unknown" : "Unknown";
            string rawBody = root.TryGetProperty("body", out var b) ? b.GetString() ?? "" : "";
            string notes = CleanReleaseNotes(rawBody);

            string? exeUrl = null;
            long exeSize = 0L;
            string? apkUrl = null;

            if (root.TryGetProperty("assets", out var assets))
            {
                foreach (var a in assets.EnumerateArray())
                {
                    string name = a.GetProperty("name").GetString() ?? "";
                    string url = a.GetProperty("browser_download_url").GetString() ?? "";
                    long sz = a.TryGetProperty("size", out var sEl) ? sEl.GetInt64() : 0L;
                    if (exeUrl == null && name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                    {
                        exeUrl = url;
                        exeSize = sz;
                    }
                    else if (apkUrl == null && name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
                    {
                        apkUrl = url;
                    }
                }
            }

            var okResult = BuildReadyReleaseResult(tag, notes, exeUrl, exeSize, apkUrl);
            lock (CacheGate)
            {
                _cachedResult = okResult;
                if (!string.IsNullOrWhiteSpace(nextEtag)) _cachedEtag = nextEtag;
                _cachedAtTick = Environment.TickCount64;
            }
            return okResult;
        }
        catch (Exception ex)
        {
            try
            {
                var webFallback = await TryCheckViaGitHubWebAsync();
                if (webFallback != null && webFallback.Ok)
                {
                    lock (CacheGate)
                    {
                        _cachedResult = webFallback;
                        _cachedAtTick = Environment.TickCount64;
                    }
                    return webFallback;
                }
            }
            catch
            {
                // Fall through to cached or error state
            }

            if (snapshotCached != null && snapshotCached.Ok)
            {
                return snapshotCached;
            }
            return new ReleaseCheckResult(false, "", "", null, 0L, null, false, "Update check failed: " + ex.Message);
        }
    }

    private static ReleaseCheckResult BuildReadyReleaseResult(
        string tag,
        string notes,
        string? exeUrl,
        long exeSize,
        string? apkUrl)
    {
        bool isNewer = IsRemoteVersionNewer(tag) && !string.IsNullOrEmpty(exeUrl);
        string msg = isNewer
            ? $"Velto-Browser {tag} is ready to download and install in-app."
            : $"You are running the latest version (v{GetCurrentVersionLabel()} / {tag}).";
        return new ReleaseCheckResult(true, tag, notes, exeUrl, exeSize, apkUrl, isNewer, msg);
    }

    private static string CleanReleaseNotes(string rawBody)
    {
        string notes = string.Join("\n", (rawBody ?? "")
            .Split('\n')
            .Select(line => line.Trim().TrimStart('-', '*', '•').Replace("`", "").Trim())
            .Where(line => !string.IsNullOrEmpty(line))
            .Take(6));
        return string.IsNullOrWhiteSpace(notes)
            ? "Includes latest Chromium WebView2 improvements, icon polish, and stability fixes."
            : notes;
    }

    private static async Task<ReleaseCheckResult?> TryCheckViaGitHubWebAsync()
    {
        try
        {
            using var pageReq = new HttpRequestMessage(HttpMethod.Get, $"https://github.com/{RepoSlug}/releases/latest");
            pageReq.Headers.UserAgent.ParseAdd("Mozilla/5.0 (Windows NT 10.0; Win64; x64) VeltoBrowser/1.1");
            pageReq.Headers.Accept.ParseAdd("text/html,application/xhtml+xml");
            using var pageResp = await VeltoHttpPool.Client.SendAsync(pageReq);
            if (!pageResp.IsSuccessStatusCode) return null;

            string finalUrl = pageResp.RequestMessage?.RequestUri?.AbsoluteUri ?? "";
            string html = await pageResp.Content.ReadAsStringAsync();

            string? tag = ExtractTagFromUrlOrHtml(finalUrl, html);
            if (string.IsNullOrWhiteSpace(tag))
            {
                tag = await TryExtractTagFromAtomAsync();
            }
            if (string.IsNullOrWhiteSpace(tag)) return null;

            string notes = ExtractNotesFromGitHubHtml(html);

            string? exeUrl = null;
            long exeSize = 0L;
            string? apkUrl = null;

            try
            {
                string expandedUrl = $"https://github.com/{RepoSlug}/releases/expanded_assets/{Uri.EscapeDataString(tag)}";
                using var expReq = new HttpRequestMessage(HttpMethod.Get, expandedUrl);
                expReq.Headers.UserAgent.ParseAdd("Mozilla/5.0 (Windows NT 10.0; Win64; x64) VeltoBrowser/1.1");
                expReq.Headers.TryAddWithoutValidation("X-Requested-With", "XMLHttpRequest");
                using var expResp = await VeltoHttpPool.Client.SendAsync(expReq);
                if (expResp.IsSuccessStatusCode)
                {
                    string expHtml = await expResp.Content.ReadAsStringAsync();
                    ParseAssetsFromGitHubHtml(expHtml, ref exeUrl, ref apkUrl);
                }
            }
            catch
            {
                // Fallback to direct download path verification below
            }

            if (string.IsNullOrEmpty(exeUrl) && string.IsNullOrEmpty(apkUrl))
            {
                ParseAssetsFromGitHubHtml(html, ref exeUrl, ref apkUrl);
            }

            if (string.IsNullOrEmpty(exeUrl))
            {
                string candidateExe = $"https://github.com/{RepoSlug}/releases/download/{Uri.EscapeDataString(tag)}/Velto-Browser-Windows.exe";
                var (exists, len) = await ProbeAssetUrlAsync(candidateExe);
                if (exists)
                {
                    exeUrl = candidateExe;
                    exeSize = len;
                }
            }
            else
            {
                var (_, len) = await ProbeAssetUrlAsync(exeUrl);
                if (len > 0) exeSize = len;
            }

            if (string.IsNullOrEmpty(apkUrl))
            {
                string candidateApk = $"https://github.com/{RepoSlug}/releases/download/{Uri.EscapeDataString(tag)}/Velto-Browser.apk";
                var (exists, _) = await ProbeAssetUrlAsync(candidateApk);
                if (exists) apkUrl = candidateApk;
            }

            return BuildReadyReleaseResult(tag, notes, exeUrl, exeSize, apkUrl);
        }
        catch
        {
            return null;
        }
    }

    private static string? ExtractTagFromUrlOrHtml(string finalUrl, string html)
    {
        var urlMatch = Regex.Match(finalUrl, @"/releases/tag/([^/?#\s]+)", RegexOptions.IgnoreCase);
        if (urlMatch.Success)
        {
            return Uri.UnescapeDataString(urlMatch.Groups[1].Value.Trim());
        }
        var htmlMatch = Regex.Match(html, $@"/{Regex.Escape(RepoSlug)}/releases/tag/([^""'?#\s<>]+)", RegexOptions.IgnoreCase);
        if (htmlMatch.Success)
        {
            return Uri.UnescapeDataString(htmlMatch.Groups[1].Value.Trim());
        }
        return null;
    }

    private static async Task<string?> TryExtractTagFromAtomAsync()
    {
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, $"https://github.com/{RepoSlug}/releases.atom");
            req.Headers.UserAgent.ParseAdd($"VeltoBrowser-Windows/{GetCurrentVersionLabel()}");
            using var resp = await VeltoHttpPool.Client.SendAsync(req);
            if (!resp.IsSuccessStatusCode) return null;
            string xml = await resp.Content.ReadAsStringAsync();
            var m = Regex.Match(xml, @"/releases/tag/([^""'<\s]+)", RegexOptions.IgnoreCase);
            return m.Success ? Uri.UnescapeDataString(m.Groups[1].Value.Trim()) : null;
        }
        catch
        {
            return null;
        }
    }

    private static void ParseAssetsFromGitHubHtml(string html, ref string? exeUrl, ref string? apkUrl)
    {
        if (string.IsNullOrEmpty(html)) return;
        foreach (Match m in Regex.Matches(html, @"href=[""']([^""']*?/releases/download/[^""']+)[""']", RegexOptions.IgnoreCase))
        {
            string rawHref = WebUtility.HtmlDecode(m.Groups[1].Value);
            string fullUrl = rawHref.StartsWith("http", StringComparison.OrdinalIgnoreCase)
                ? rawHref
                : "https://github.com" + rawHref;
            string cleanPath = fullUrl.Split('?')[0];
            if (exeUrl == null && cleanPath.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
            {
                exeUrl = fullUrl;
            }
            else if (apkUrl == null && cleanPath.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
            {
                apkUrl = fullUrl;
            }
        }
    }

    private static string ExtractNotesFromGitHubHtml(string html)
    {
        if (string.IsNullOrWhiteSpace(html)) return CleanReleaseNotes("");
        var m = Regex.Match(html, @"<div[^>]*class=[""'][^""']*markdown-body[^""']*[""'][^>]*>([\s\S]*?)</div>", RegexOptions.IgnoreCase);
        if (!m.Success) return CleanReleaseNotes("");
        string withBreaks = Regex.Replace(m.Groups[1].Value, @"<(br|/p|/li|/h\d)\b[^>]*>", "\n", RegexOptions.IgnoreCase);
        string plain = WebUtility.HtmlDecode(Regex.Replace(withBreaks, @"<[^>]+>", " "));
        return CleanReleaseNotes(plain);
    }

    private static async Task<(bool Exists, long ContentLength)> ProbeAssetUrlAsync(string assetUrl)
    {
        try
        {
            using var headReq = new HttpRequestMessage(HttpMethod.Head, assetUrl);
            headReq.Headers.UserAgent.ParseAdd($"VeltoBrowser-Windows/{GetCurrentVersionLabel()}");
            using var headResp = await VeltoHttpPool.Client.SendAsync(headReq, HttpCompletionOption.ResponseHeadersRead);
            if (!headResp.IsSuccessStatusCode) return (false, 0L);
            return (true, headResp.Content.Headers.ContentLength ?? 0L);
        }
        catch
        {
            return (false, 0L);
        }
    }

    public static async Task DownloadExeWithProgressAsync(
        string exeUrl,
        CancellationToken ct,
        Action<UpdateDownloadSnapshot> onProgress)
    {
        Directory.CreateDirectory(UpdatesDirectory);
        string finalPath = Path.Combine(UpdatesDirectory, "Velto-Browser-Windows-Update.exe");
        string partPath = finalPath + ".part";

        try
        {
            if (File.Exists(partPath)) File.Delete(partPath);
            onProgress(new UpdateDownloadSnapshot("Downloading", 0, 0, 0, null, null));

            using var req = new HttpRequestMessage(HttpMethod.Get, exeUrl);
            req.Headers.UserAgent.ParseAdd($"VeltoBrowser-Windows/{GetCurrentVersionLabel()}");
            using var resp = await VeltoHttpPool.DownloadClient.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct);
            resp.EnsureSuccessStatusCode();

            long total = resp.Content.Headers.ContentLength ?? 0L;
            long downloaded = 0L;

            await using var input = await resp.Content.ReadAsStreamAsync(ct);
            await using (var output = new FileStream(partPath, FileMode.Create, FileAccess.Write, FileShare.None))
            {
                byte[] buffer = new byte[65536];
                var sw = Stopwatch.StartNew();
                long bytesSince = 0L;
                int read;
                while ((read = await input.ReadAsync(buffer, ct)) > 0)
                {
                    await output.WriteAsync(buffer.AsMemory(0, read), ct);
                    downloaded += read;
                    bytesSince += read;
                    if (sw.ElapsedMilliseconds >= 180)
                    {
                        double mbps = (bytesSince / (1024.0 * 1024.0)) / Math.Max(0.05, sw.ElapsedMilliseconds / 1000.0);
                        sw.Restart();
                        bytesSince = 0;
                        onProgress(new UpdateDownloadSnapshot("Downloading", downloaded, total, mbps, null, null));
                    }
                }
            }

            if (File.Exists(finalPath)) File.Delete(finalPath);
            File.Move(partPath, finalPath);
            onProgress(new UpdateDownloadSnapshot("Ready", downloaded, total > 0 ? total : downloaded, 0, finalPath, null));
        }
        catch (OperationCanceledException)
        {
            try { if (File.Exists(partPath)) File.Delete(partPath); } catch { }
            onProgress(new UpdateDownloadSnapshot("Idle", 0, 0, 0, null, "Download cancelled."));
        }
        catch (Exception ex)
        {
            try { if (File.Exists(partPath)) File.Delete(partPath); } catch { }
            onProgress(new UpdateDownloadSnapshot("Failed", 0, 0, 0, null, ex.Message));
        }
    }

    public static (bool Ok, string Error) LaunchSelfUpdateAndRestart(string stagedExePath)
    {
        try
        {
            if (string.IsNullOrWhiteSpace(stagedExePath) || !File.Exists(stagedExePath))
                return (false, "Update package missing on disk.");

            string? currentExe = Environment.ProcessPath;
            if (string.IsNullOrWhiteSpace(currentExe) || !File.Exists(currentExe))
                return (false, "Current executable path unavailable.");

            int pid = Environment.ProcessId;
            string installedExe = VeltoPcInstaller.InstalledExePath;
            bool alsoUpdateInstalled = VeltoPcInstaller.IsInstalled() &&
                !string.Equals(Path.GetFullPath(currentExe), Path.GetFullPath(installedExe), StringComparison.OrdinalIgnoreCase);

            string scriptPath = Path.Combine(Path.GetTempPath(), $"velto_update_{pid}.cmd");
            var sb = new StringBuilder();
            sb.AppendLine("@echo off");
            sb.AppendLine(":waitloop");
            sb.AppendLine($"tasklist /fi \"PID eq {pid}\" | find \"{pid}\" >nul");
            sb.AppendLine("if not errorlevel 1 (");
            sb.AppendLine("  ping -n 2 127.0.0.1 >nul");
            sb.AppendLine("  goto waitloop");
            sb.AppendLine(")");
            sb.AppendLine($"copy /y \"{stagedExePath}\" \"{currentExe}\" >nul");
            if (alsoUpdateInstalled)
            {
                sb.AppendLine($"copy /y \"{stagedExePath}\" \"{installedExe}\" >nul");
            }
            sb.AppendLine($"del /f /q \"{stagedExePath}\" >nul 2>&1");
            sb.AppendLine($"start \"\" \"{currentExe}\"");
            sb.AppendLine($"del /f /q \"%~f0\" >nul 2>&1");

            File.WriteAllText(scriptPath, sb.ToString(), Encoding.Default);

            Process.Start(new ProcessStartInfo("cmd.exe", $"/c \"{scriptPath}\"")
            {
                CreateNoWindow = true,
                UseShellExecute = false
            });

            return (true, "");
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }
}

public sealed class ShieldStatisticsModalDialog : Form
{
    public ShieldStatisticsModalDialog(
        VeltoThemePalette palette,
        ShieldStatsData stats,
        BrowserSettingsData settings,
        int tabBlockedCount,
        string activeHost,
        Action<bool, bool, bool> onTogglesChanged,
        Action onResetStats,
        Action onOpenFullPage)
    {
        var snap = stats.CreateSnapshot();
        int total = snap.TotalBlocked;
        int score = settings.AdBlockerEnabled
            ? (settings.YouTubeAdBlockEnabled && settings.HttpsOnlyEnabled ? 99 : 88)
            : (settings.HttpsOnlyEnabled ? 62 : 40);
        double estSecSaved = Math.Round(total * 0.14, 1);

        Text = "Velto Shield · Detailed Statistics & Insights";
        Size = new Size(640, 680);
        MinimumSize = new Size(540, 560);
        StartPosition = FormStartPosition.CenterParent;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        BackColor = palette.WindowBg;
        ForeColor = palette.TextPrimary;
        Font = new Font("Segoe UI", 9.5f);
        Icon = VeltoThemePalette.LoadAppIcon();

        Shown += (_, _) => VeltoThemePalette.ApplyWindowTitleBarTheme(this, palette.IsDark);

        var root = new Panel
        {
            Dock = DockStyle.Fill,
            Padding = new Padding(18),
            AutoScroll = true,
            BackColor = palette.WindowBg
        };
        Controls.Add(root);

        var header = new Panel { Dock = DockStyle.Top, Height = 58, BackColor = Color.Transparent };
        var badge = new Panel { Size = new Size(42, 42), Location = new Point(0, 6), BackColor = Color.Transparent };
        badge.Paint += (_, e) =>
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using var bg = new SolidBrush(Color.FromArgb(34, palette.Emerald));
            using var path = VeltoGeometry.RoundedRect(new RectangleF(0, 0, 41, 41), 12f);
            e.Graphics.FillPath(bg, path);
            VeltoVectorIcons.Draw(e.Graphics, VeltoIconKind.Shield, new RectangleF(9, 9, 24, 24), palette.Emerald, 1.85f);
        };
        var titleLbl = new Label
        {
            Text = "Velto Shield Statistics",
            Font = new Font("Segoe UI", 14f, FontStyle.Bold),
            ForeColor = palette.TextPrimary,
            AutoSize = true,
            Location = new Point(52, 4)
        };
        string hostSub = string.IsNullOrWhiteSpace(activeHost)
            ? $"Protection Score: {score}% · Real-time tracker & ad filtering"
            : $"Site: {activeHost} ({tabBlockedCount} blocked this visit) · Score: {score}%";
        var subLbl = new Label
        {
            Text = hostSub,
            Font = new Font("Segoe UI", 9f),
            ForeColor = palette.TextMuted,
            AutoSize = true,
            Location = new Point(52, 31)
        };
        header.Controls.AddRange(new Control[] { badge, titleLbl, subLbl });

        // KPI Grid (2x2)
        var kpiGrid = new TableLayoutPanel
        {
            Dock = DockStyle.Top,
            Height = 148,
            ColumnCount = 2,
            RowCount = 2,
            Margin = new Padding(0, 8, 0, 12)
        };
        kpiGrid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50f));
        kpiGrid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50f));
        kpiGrid.RowStyles.Add(new RowStyle(SizeType.Percent, 50f));
        kpiGrid.RowStyles.Add(new RowStyle(SizeType.Percent, 50f));

        Panel MakeKpi(string label, string val, Color accent)
        {
            var card = new Panel
            {
                Dock = DockStyle.Fill,
                Margin = new Padding(4),
                Padding = new Padding(12, 8, 12, 8),
                BackColor = palette.CardBg
            };
            card.Paint += (_, e) =>
            {
                using var pen = new Pen(palette.Border, 1f);
                e.Graphics.DrawRectangle(pen, 0, 0, card.Width - 1, card.Height - 1);
            };
            var l1 = new Label { Text = label, Dock = DockStyle.Top, Height = 18, ForeColor = palette.TextMuted, Font = new Font("Segoe UI", 8.5f, FontStyle.Bold) };
            var l2 = new Label { Text = val, Dock = DockStyle.Fill, ForeColor = accent, Font = new Font("Segoe UI", 15f, FontStyle.Bold) };
            card.Controls.Add(l2);
            card.Controls.Add(l1);
            return card;
        }

        kpiGrid.Controls.Add(MakeKpi("TOTAL REQUESTS BLOCKED", total.ToString("N0"), palette.Emerald), 0, 0);
        kpiGrid.Controls.Add(MakeKpi("BANDWIDTH SAVED", ShieldStatsData.FormatBytes(snap.SavedBytes), palette.Accent), 1, 0);
        kpiGrid.Controls.Add(MakeKpi("TRACKERS & ANALYTICS", snap.TrackersBlocked.ToString("N0"), palette.Cyan), 0, 1);
        kpiGrid.Controls.Add(MakeKpi("ADS & YOUTUBE BLOCKED", (snap.AdsBlocked + snap.YouTubeAdsBlocked).ToString("N0"), palette.Amber), 1, 1);

        // Distribution Bar + Security Insights Panel
        var insightCard = new Panel
        {
            Dock = DockStyle.Top,
            Height = 148,
            Padding = new Padding(14),
            Margin = new Padding(4, 6, 4, 10),
            BackColor = palette.CardBg
        };
        insightCard.Paint += (_, e) =>
        {
            using var pen = new Pen(palette.Border, 1f);
            e.Graphics.DrawRectangle(pen, 0, 0, insightCard.Width - 1, insightCard.Height - 1);
        };
        var insightTitle = new Label
        {
            Text = "Security & Speed Insights",
            Dock = DockStyle.Top,
            Height = 24,
            Font = new Font("Segoe UI", 10.5f, FontStyle.Bold),
            ForeColor = palette.TextPrimary
        };
        var barHost = new Panel { Dock = DockStyle.Top, Height = 22, Padding = new Padding(0, 4, 0, 4) };
        barHost.Paint += (_, e) =>
        {
            var r = new Rectangle(0, 5, Math.Max(10, barHost.Width), 10);
            using var track = new SolidBrush(palette.OmniboxBg);
            e.Graphics.FillRectangle(track, r);
            if (total > 0)
            {
                int wAds = (int)Math.Round(r.Width * (snap.AdsBlocked / (double)total));
                int wYt = (int)Math.Round(r.Width * (snap.YouTubeAdsBlocked / (double)total));
                int wTrk = Math.Max(0, r.Width - wAds - wYt);
                using var bAds = new SolidBrush(palette.Amber);
                using var bYt = new SolidBrush(palette.Rose);
                using var bTrk = new SolidBrush(palette.Cyan);
                if (wAds > 0) e.Graphics.FillRectangle(bAds, r.X, r.Y, wAds, r.Height);
                if (wYt > 0) e.Graphics.FillRectangle(bYt, r.X + wAds, r.Y, wYt, r.Height);
                if (wTrk > 0) e.Graphics.FillRectangle(bTrk, r.X + wAds + wYt, r.Y, wTrk, r.Height);
            }
        };
        string insightBodyText =
            $"• Protection Posture: {(settings.AdBlockerEnabled ? "Full Shield Active" : "Shield Paused")} · YouTube Skip {(settings.YouTubeAdBlockEnabled ? "ON" : "OFF")} · HTTPS-Only {(settings.HttpsOnlyEnabled ? "ON" : "OFF")}\r\n" +
            $"• Estimated Page Load Time Saved: ~{estSecSaved}s across {snap.TopDomains.Count} tracked threat domain(s)\r\n" +
            $"• Breakdown: {snap.AdsBlocked} Display Ads · {snap.YouTubeAdsBlocked} YouTube Ads · {snap.TrackersBlocked} Trackers";
        var insightBody = new Label
        {
            Text = insightBodyText,
            Dock = DockStyle.Fill,
            ForeColor = palette.TextMuted,
            Font = new Font("Segoe UI", 9f)
        };
        insightCard.Controls.Add(insightBody);
        insightCard.Controls.Add(barHost);
        insightCard.Controls.Add(insightTitle);

        // Live Toggles Panel
        var togglesPanel = new FlowLayoutPanel
        {
            Dock = DockStyle.Top,
            Height = 42,
            WrapContents = true,
            Padding = new Padding(4, 6, 4, 4),
            BackColor = Color.Transparent
        };
        var chkAd = new CheckBox { Text = "Ad & Tracker Blocker", Checked = settings.AdBlockerEnabled, AutoSize = true, ForeColor = palette.TextPrimary, Margin = new Padding(0, 4, 14, 0) };
        var chkYt = new CheckBox { Text = "YouTube Ad Skipper", Checked = settings.YouTubeAdBlockEnabled, AutoSize = true, ForeColor = palette.TextPrimary, Margin = new Padding(0, 4, 14, 0) };
        var chkHttps = new CheckBox { Text = "HTTPS-Only Mode", Checked = settings.HttpsOnlyEnabled, AutoSize = true, ForeColor = palette.TextPrimary, Margin = new Padding(0, 4, 0, 0) };
        void EmitToggle() => onTogglesChanged(chkAd.Checked, chkYt.Checked, chkHttps.Checked);
        chkAd.CheckedChanged += (_, _) => EmitToggle();
        chkYt.CheckedChanged += (_, _) => EmitToggle();
        chkHttps.CheckedChanged += (_, _) => EmitToggle();
        togglesPanel.Controls.AddRange(new Control[] { chkAd, chkYt, chkHttps });

        // Top Blocked Domains List
        var domHeader = new Label
        {
            Text = $"Top Blocked Domains ({snap.TopDomains.Count})",
            Dock = DockStyle.Top,
            Height = 26,
            Padding = new Padding(4, 4, 0, 0),
            Font = new Font("Segoe UI", 10f, FontStyle.Bold),
            ForeColor = palette.TextPrimary
        };
        var domList = new ListView
        {
            Dock = DockStyle.Top,
            Height = 154,
            View = View.Details,
            FullRowSelect = true,
            BackColor = palette.CardBg,
            ForeColor = palette.TextPrimary,
            BorderStyle = BorderStyle.FixedSingle
        };
        domList.Columns.Add("Domain", 240);
        domList.Columns.Add("Category", 110);
        domList.Columns.Add("Hits", 80);
        domList.Columns.Add("Saved", 110);
        foreach (var d in snap.TopDomains.Take(15))
        {
            var li = new ListViewItem(d.Domain);
            li.SubItems.Add(d.Category);
            li.SubItems.Add(d.Count.ToString());
            li.SubItems.Add(ShieldStatsData.FormatBytes(d.SavedBytes));
            domList.Items.Add(li);
        }
        if (snap.TopDomains.Count == 0)
        {
            domList.Items.Add(new ListViewItem("No blocked hosts recorded yet — browse to collect telemetry"));
        }

        // Bottom Buttons
        var footer = new FlowLayoutPanel
        {
            Dock = DockStyle.Bottom,
            Height = 46,
            FlowDirection = FlowDirection.RightToLeft,
            Padding = new Padding(0, 8, 0, 0),
            BackColor = Color.Transparent
        };
        var closeBtn = new Button { Text = "Close", Width = 88, Height = 32, DialogResult = DialogResult.OK };
        var fullBtn = new Button { Text = "Open Full Shield Page", Width = 172, Height = 32, Tag = "primary" };
        var resetBtn = new Button { Text = "Reset Stats", Width = 110, Height = 32 };
        fullBtn.Click += (_, _) => { onOpenFullPage(); Close(); };
        resetBtn.Click += (_, _) => { onResetStats(); Close(); };
        footer.Controls.AddRange(new Control[] { closeBtn, fullBtn, resetBtn });

        root.Controls.Add(domList);
        root.Controls.Add(domHeader);
        root.Controls.Add(togglesPanel);
        root.Controls.Add(insightCard);
        root.Controls.Add(kpiGrid);
        root.Controls.Add(header);
        Controls.Add(footer);

        VeltoThemePalette.ApplyControlPaletteRecursive(this, palette);
    }
}

public sealed class QrBarcodeScannerDialog : Form
{
    public string? SelectedPayload { get; private set; }
    public bool ShouldCopyOnly { get; private set; }

    private readonly WebView2 _webView = new() { Dock = DockStyle.Fill };
    private string? _scannerFolder;

    public QrBarcodeScannerDialog(VeltoThemePalette palette, Func<Task<CoreWebView2Environment>> ensureEnv)
    {
        Text = "QR Code & Barcode Scanner";
        StartPosition = FormStartPosition.CenterParent;
        ClientSize = new Size(760, 620);
        MinimumSize = new Size(560, 480);
        FormBorderStyle = FormBorderStyle.Sizable;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        BackColor = palette.WindowBg;
        ForeColor = palette.TextPrimary;
        Icon = VeltoThemePalette.LoadAppIcon();
        VeltoThemePalette.ApplyWindowTitleBarTheme(this, palette.IsDark);

        _webView.DefaultBackgroundColor = palette.WindowBg;
        Controls.Add(_webView);

        Shown += async (_, _) => await InitScannerAsync(palette, ensureEnv);
        FormClosing += (_, _) =>
        {
            try
            {
                _webView.CoreWebView2?.ExecuteScriptAsync("if(window.__stopVeltoCamera) window.__stopVeltoCamera();");
            }
            catch { }
            try { _webView.Dispose(); } catch { }
        };
    }

    private async Task InitScannerAsync(VeltoThemePalette palette, Func<Task<CoreWebView2Environment>> ensureEnv)
    {
        try
        {
            var env = await ensureEnv();
            await _webView.EnsureCoreWebView2Async(env);
            if (IsDisposed || _webView.IsDisposed || _webView.CoreWebView2 == null) return;

            var core = _webView.CoreWebView2;
            core.Settings.AreDevToolsEnabled = false;
            core.Settings.IsStatusBarEnabled = false;
            core.Settings.AreDefaultContextMenusEnabled = false;

            core.PermissionRequested += (_, e) =>
            {
                if (e.PermissionKind == CoreWebView2PermissionKind.Camera &&
                    e.Uri.StartsWith("https://velto-scanner.local/", StringComparison.OrdinalIgnoreCase))
                {
                    e.State = CoreWebView2PermissionState.Allow;
                    e.Handled = true;
                }
            };

            core.WebMessageReceived += (_, e) =>
            {
                try
                {
                    string raw = e.TryGetWebMessageAsString();
                    using var doc = JsonDocument.Parse(raw);
                    var root = doc.RootElement;
                    string action = root.TryGetProperty("action", out var a) ? (a.GetString() ?? "") : "";
                    string value = root.TryGetProperty("value", out var v) ? (v.GetString() ?? "").Trim() : "";
                    if (action == "close")
                    {
                        BeginInvoke(new Action(() =>
                        {
                            if (!IsDisposed) DialogResult = DialogResult.Cancel;
                        }));
                        return;
                    }
                    if (!string.IsNullOrWhiteSpace(value) && (action == "open" || action == "copy"))
                    {
                        SelectedPayload = value;
                        ShouldCopyOnly = action == "copy";
                        BeginInvoke(new Action(() =>
                        {
                            if (!IsDisposed) DialogResult = DialogResult.OK;
                        }));
                    }
                }
                catch { }
            };

            _scannerFolder = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "VeltoBrowser",
                "ScannerHost");
            Directory.CreateDirectory(_scannerFolder);
            string htmlPath = Path.Combine(_scannerFolder, "index.html");
            await File.WriteAllTextAsync(htmlPath, BuildScannerHtml(palette), Encoding.UTF8);
            core.SetVirtualHostNameToFolderMapping(
                "velto-scanner.local",
                _scannerFolder,
                CoreWebView2HostResourceAccessKind.Allow);
            core.Navigate("https://velto-scanner.local/index.html");
        }
        catch (Exception ex)
        {
            MessageBox.Show(this, "Could not start QR scanner: " + ex.Message, "QR & Barcode Scanner", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            Close();
        }
    }

    private static string Hex(Color c) => $"#{c.R:X2}{c.G:X2}{c.B:X2}";

    private static string BuildScannerHtml(VeltoThemePalette p)
    {
        string bg = Hex(p.WindowBg);
        string card = Hex(p.CardBg);
        string border = Hex(p.Border);
        string text = Hex(p.TextPrimary);
        string muted = Hex(p.TextMuted);
        string accent = Hex(p.Accent);
        string cyan = Hex(p.Cyan);
        string emerald = Hex(p.Emerald);

        return $@"<!doctype html>
<html lang=""en"">
<head>
<meta charset=""utf-8"" />
<meta name=""viewport"" content=""width=device-width,initial-scale=1"" />
<style>
:root {{
  --bg: {bg}; --card: {card}; --border: {border}; --text: {text}; --muted: {muted};
  --accent: {accent}; --cyan: {cyan}; --emerald: {emerald};
}}
* {{ box-sizing: border-box; font-family: 'Segoe UI', system-ui, sans-serif; }}
body {{ margin: 0; padding: 18px; background: var(--bg); color: var(--text); display: flex; flex-direction: column; gap: 14px; min-height: 100vh; }}
.head {{ display: flex; align-items: center; justify-content: space-between; gap: 12px; }}
.title h2 {{ margin: 0; font-size: 18px; font-weight: 700; }}
.title p {{ margin: 2px 0 0; font-size: 12px; color: var(--muted); }}
.btn {{ border: 1px solid var(--border); background: var(--card); color: var(--text); border-radius: 10px; padding: 8px 14px; font-size: 12.5px; font-weight: 600; cursor: pointer; display: inline-flex; align-items: center; gap: 6px; }}
.btn:hover {{ filter: brightness(1.12); }}
.btn.primary {{ background: linear-gradient(135deg, var(--accent), var(--cyan)); color: #fff; border: none; }}
.stage {{ position: relative; border-radius: 16px; border: 1px solid var(--border); background: #070b14; overflow: hidden; height: 280px; display: flex; align-items: center; justify-content: center; }}
video {{ width: 100%; height: 100%; object-fit: cover; display: block; }}
.reticle {{ position: absolute; width: 200px; height: 200px; border: 2px solid rgba(255,255,255,0.28); border-radius: 16px; box-shadow: 0 0 0 9999px rgba(0,0,0,0.42); pointer-events: none; overflow: hidden; }}
.scanline {{ position: absolute; left: 8px; right: 8px; height: 2px; background: linear-gradient(90deg, transparent, var(--cyan), transparent); animation: sweep 2.1s ease-in-out infinite; }}
@keyframes sweep {{ 0% {{ top: 10%; }} 50% {{ top: 88%; }} 100% {{ top: 10%; }} }}
.cam-fallback {{ position: absolute; inset: 0; display: none; flex-direction: column; align-items: center; justify-content: center; gap: 10px; padding: 20px; text-align: center; background: rgba(7,11,20,0.92); color: #e2e8f0; }}
.tools {{ display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }}
.input {{ flex: 1; min-width: 180px; background: var(--card); color: var(--text); border: 1px solid var(--border); border-radius: 10px; padding: 9px 12px; font-size: 13px; outline: none; }}
.result {{ display: none; padding: 14px; border-radius: 14px; background: var(--card); border: 1px solid var(--emerald); flex-direction: column; gap: 10px; }}
.badge {{ display: inline-block; padding: 3px 9px; border-radius: 999px; font-size: 11px; font-weight: 700; background: rgba(16,185,129,0.16); color: var(--emerald); }}
.payload {{ font-size: 13.5px; font-weight: 600; word-break: break-all; }}
.status {{ font-size: 12px; color: var(--muted); }}
</style>
</head>
<body>
<div class=""head"">
  <div class=""title"">
    <h2>QR Code &amp; Barcode Scanner</h2>
    <p>Live webcam detection, image drop/upload, or paste barcode payload</p>
  </div>
  <div class=""tools"">
    <button id=""restartCamBtn"" class=""btn"" type=""button"">Restart Camera</button>
    <button id=""uploadImgBtn"" class=""btn"" type=""button"">Scan Image File</button>
    <input id=""fileInput"" type=""file"" accept=""image/*"" style=""display:none"" />
  </div>
</div>

<div id=""stage"" class=""stage"">
  <video id=""video"" autoplay muted playsinline></video>
  <div class=""reticle""><div class=""scanline""></div></div>
  <div id=""camFallback"" class=""cam-fallback"">
    <div id=""fallbackMsg"" style=""font-size:13px;font-weight:600"">Starting camera...</div>
    <div style=""font-size:12px;color:#94a3b8"">Drop any QR/barcode image here, click Scan Image File, or press Ctrl+V to paste a screenshot.</div>
  </div>
</div>

<div class=""tools"">
  <input id=""manualInput"" class=""input"" type=""text"" placeholder=""Paste or type a QR URL / barcode number and press Enter..."" />
  <button id=""decodeManualBtn"" class=""btn"" type=""button"">Decode</button>
</div>

<div id=""resultCard"" class=""result"">
  <div style=""display:flex;justify-content:space-between;align-items:center;gap:8px"">
    <span id=""fmtBadge"" class=""badge"">QR Code</span>
    <span class=""status"" id=""scanSource"">Detected</span>
  </div>
  <div id=""payloadText"" class=""payload""></div>
  <div class=""tools"">
    <button id=""openBtn"" class=""btn primary"" type=""button"">Open Link</button>
    <button id=""copyBtn"" class=""btn"" type=""button"">Copy Code</button>
    <button id=""scanAgainBtn"" class=""btn"" type=""button"">Scan Another</button>
  </div>
</div>

<div id=""statusLine"" class=""status"">Initializing Chromium BarcodeDetector...</div>

<script>
(() => {{
  const video = document.getElementById('video');
  const stage = document.getElementById('stage');
  const fallback = document.getElementById('camFallback');
  const fallbackMsg = document.getElementById('fallbackMsg');
  const statusLine = document.getElementById('statusLine');
  const resultCard = document.getElementById('resultCard');
  const fmtBadge = document.getElementById('fmtBadge');
  const scanSource = document.getElementById('scanSource');
  const payloadText = document.getElementById('payloadText');
  const openBtn = document.getElementById('openBtn');
  const copyBtn = document.getElementById('copyBtn');
  const scanAgainBtn = document.getElementById('scanAgainBtn');
  const manualInput = document.getElementById('manualInput');
  const decodeManualBtn = document.getElementById('decodeManualBtn');
  const uploadImgBtn = document.getElementById('uploadImgBtn');
  const restartCamBtn = document.getElementById('restartCamBtn');
  const fileInput = document.getElementById('fileInput');

  let activeStream = null;
  let rafId = 0;
  let detector = null;
  let paused = false;
  let currentValue = '';

  function send(action, value) {{
    if (window.chrome && window.chrome.webview) {{
      window.chrome.webview.postMessage(JSON.stringify({{ action: action, value: value || '' }}));
    }}
  }}

  function isNavigableUrl(raw) {{
    const s = (raw || '').trim();
    if (/^(https?:\/\/|velto:\/\/)/i.test(s)) return true;
    return !/\s/.test(s) && /^[a-zA-Z0-9.-]+\.[a-zA-Z]{{2,}}(\/.*)?$/.test(s);
  }}

  function showDetection(rawValue, formatLabel, sourceLabel) {{
    const clean = (rawValue || '').trim();
    if (!clean) return;
    currentValue = clean;
    paused = true;
    fmtBadge.textContent = formatLabel || 'Code';
    scanSource.textContent = sourceLabel || 'Detected';
    payloadText.textContent = clean;
    openBtn.textContent = isNavigableUrl(clean) ? 'Open Link' : 'Search Web';
    resultCard.style.display = 'flex';
    statusLine.textContent = 'Detected ' + (formatLabel || 'code') + '. Ready to open or search.';
  }}

  async function initDetector() {{
    if ('BarcodeDetector' in window) {{
      try {{
        const supported = await window.BarcodeDetector.getSupportedFormats();
        detector = new window.BarcodeDetector({{ formats: supported.length ? supported : ['qr_code', 'ean_13', 'ean_8', 'upc_a', 'upc_e', 'code_128', 'code_39', 'aztec', 'data_matrix', 'pdf417'] }});
        return true;
      }} catch (e) {{
        detector = new window.BarcodeDetector();
        return true;
      }}
    }}
    return false;
  }}

  window.__stopVeltoCamera = () => {{
    if (rafId) {{
      cancelAnimationFrame(rafId);
      rafId = 0;
    }}
    if (activeStream) {{
      activeStream.getTracks().forEach(t => t.stop());
      activeStream = null;
    }}
  }};

  async function scanLoop() {{
    if (!paused && detector && video.readyState >= 2) {{
      try {{
        const codes = await detector.detect(video);
        if (codes && codes.length > 0 && codes[0].rawValue) {{
          showDetection(codes[0].rawValue, (codes[0].format || 'code').toUpperCase().replace(/_/g, ' '), 'Live Camera');
        }}
      }} catch (e) {{}}
    }}
    rafId = requestAnimationFrame(() => {{
      setTimeout(scanLoop, 140);
    }});
  }}

  async function startCamera() {{
    window.__stopVeltoCamera();
    const okDetector = await initDetector();
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {{
      fallback.style.display = 'flex';
      fallbackMsg.textContent = 'Camera preview unavailable on this device.';
      statusLine.textContent = 'Camera unavailable — drop/upload an image or enter a code below.';
      return;
    }}
    try {{
      activeStream = await navigator.mediaDevices.getUserMedia({{ video: {{ facingMode: 'environment' }}, audio: false }});
      video.srcObject = activeStream;
      fallback.style.display = 'none';
      statusLine.textContent = okDetector
        ? 'Point a QR code or barcode at your webcam...'
        : 'Camera active; BarcodeDetector unsupported here — paste/enter code manually.';
      scanLoop();
    }} catch (err) {{
      fallback.style.display = 'flex';
      fallbackMsg.textContent = 'Camera not available or permission denied.';
      statusLine.textContent = 'Use Scan Image File, paste an image, or enter a code manually.';
    }}
  }}

  async function decodeImageBlob(blob, label) {{
    if (!detector) {{
      await initDetector();
    }}
    if (!detector) {{
      statusLine.textContent = 'Image BarcodeDetector is unavailable on this WebView runtime.';
      return;
    }}
    try {{
      const bmp = await createImageBitmap(blob);
      const codes = await detector.detect(bmp);
      if (codes && codes.length > 0 && codes[0].rawValue) {{
        showDetection(codes[0].rawValue, (codes[0].format || 'code').toUpperCase().replace(/_/g, ' '), label);
      }} else {{
        statusLine.textContent = 'No QR code or barcode found in that image.';
      }}
    }} catch (err) {{
      statusLine.textContent = 'Could not decode selected image.';
    }}
  }}

  uploadImgBtn.addEventListener('click', () => fileInput.click());
  restartCamBtn.addEventListener('click', () => {{ paused = false; resultCard.style.display = 'none'; startCamera(); }});
  fileInput.addEventListener('change', (e) => {{
    const f = e.target.files && e.target.files[0];
    if (f) decodeImageBlob(f, 'Image File');
    fileInput.value = '';
  }});

  stage.addEventListener('dragover', (e) => {{ e.preventDefault(); }});
  stage.addEventListener('drop', (e) => {{
    e.preventDefault();
    const f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
    if (f) decodeImageBlob(f, 'Dropped Image');
  }});

  window.addEventListener('paste', (e) => {{
    const items = e.clipboardData && e.clipboardData.items;
    if (!items) return;
    for (const item of items) {{
      if (item.type && item.type.startsWith('image/')) {{
        const blob = item.getAsFile();
        if (blob) decodeImageBlob(blob, 'Pasted Image');
        return;
      }}
    }}
  }});

  decodeManualBtn.addEventListener('click', () => {{
    const v = manualInput.value.trim();
    if (v) showDetection(v, isNavigableUrl(v) ? 'URL' : 'Manual Code', 'Manual Entry');
  }});
  manualInput.addEventListener('keydown', (e) => {{
    if (e.key === 'Enter') decodeManualBtn.click();
  }});

  openBtn.addEventListener('click', () => {{
    if (currentValue) send('open', currentValue);
  }});
  copyBtn.addEventListener('click', () => {{
    if (currentValue) send('copy', currentValue);
  }});
  scanAgainBtn.addEventListener('click', () => {{
    currentValue = '';
    resultCard.style.display = 'none';
    paused = false;
    statusLine.textContent = 'Ready for next QR code or barcode.';
  }});

  startCamera();
}})();
</script>
</body>
</html>";
    }
}

public sealed class VeltoExtensionsPopover : Form
{
    private readonly VeltoThemePalette _palette;
    private readonly Func<List<BrowserExtensionEntry>> _getExtensions;
    private readonly Func<BrowserExtensionEntry, Action, ContextMenuStrip> _buildManageMenu;
    private readonly Action<BrowserExtensionEntry, Control> _onPrimaryAction;
    private readonly Action<BrowserExtensionEntry, bool> _onTogglePin;
    private readonly Action<BrowserExtensionEntry, bool> _onToggleEnabled;
    private readonly Action _onLoadUnpacked;
    private readonly Action _onPackExtension;
    private readonly Action _onOpenManagePage;
    private readonly Func<bool> _getDevMode;
    private readonly Action<bool> _onToggleDevMode;

    private readonly Panel _listPanel;
    private readonly Label _subtitleLabel;
    private readonly CheckBox _devModeCheck;

    private bool _suppressDeactivateClose;
    private bool _closingExplicitly;

    public VeltoExtensionsPopover(
        VeltoThemePalette palette,
        Func<List<BrowserExtensionEntry>> getExtensions,
        Func<BrowserExtensionEntry, Action, ContextMenuStrip> buildManageMenu,
        Action<BrowserExtensionEntry, Control> onPrimaryAction,
        Action<BrowserExtensionEntry, bool> onTogglePin,
        Action<BrowserExtensionEntry, bool> onToggleEnabled,
        Action onLoadUnpacked,
        Action onPackExtension,
        Action onOpenManagePage,
        Func<bool> getDevMode,
        Action<bool> onToggleDevMode)
    {
        _palette = palette;
        _getExtensions = getExtensions;
        _buildManageMenu = buildManageMenu;
        _onPrimaryAction = onPrimaryAction;
        _onTogglePin = onTogglePin;
        _onToggleEnabled = onToggleEnabled;
        _onLoadUnpacked = onLoadUnpacked;
        _onPackExtension = onPackExtension;
        _onOpenManagePage = onOpenManagePage;
        _getDevMode = getDevMode;
        _onToggleDevMode = onToggleDevMode;

        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        ShowInTaskbar = false;
        DoubleBuffered = true;
        KeyPreview = true;
        BackColor = palette.ToolbarBg;
        ForeColor = palette.TextPrimary;
        Font = new Font("Segoe UI", 9f);
        Size = new Size(ScaleDpi(454), ScaleDpi(520));
        Padding = new Padding(1);

        Paint += (_, e) =>
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using var bgBrush = new SolidBrush(palette.ToolbarBg);
            using var pen = new Pen(palette.Border, 1.2f);
            var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
            e.Graphics.FillRectangle(bgBrush, rect);
            e.Graphics.DrawRectangle(pen, 0, 0, Width - 1, Height - 1);
        };

        var root = new Panel
        {
            Dock = DockStyle.Fill,
            BackColor = palette.ToolbarBg,
            Padding = new Padding(ScaleDpi(12), ScaleDpi(10), ScaleDpi(12), ScaleDpi(10))
        };
        Controls.Add(root);

        // Header
        var header = new Panel { Dock = DockStyle.Top, Height = ScaleDpi(44), BackColor = Color.Transparent };
        var headerIcon = new VeltoIconButton
        {
            IconKind = VeltoIconKind.Extension,
            IconColor = palette.Accent,
            HoverColor = Color.Transparent,
            IconSize = 18,
            Size = new Size(ScaleDpi(30), ScaleDpi(30)),
            Location = new Point(0, ScaleDpi(6)),
            Cursor = Cursors.Default
        };
        var titleLbl = new Label
        {
            Text = "Extensions",
            Font = new Font("Segoe UI", 11.5f, FontStyle.Bold),
            ForeColor = palette.TextPrimary,
            AutoSize = true,
            Location = new Point(ScaleDpi(34), ScaleDpi(2))
        };
        _subtitleLabel = new Label
        {
            Text = "",
            Font = new Font("Segoe UI", 8.25f),
            ForeColor = palette.TextMuted,
            AutoSize = true,
            Location = new Point(ScaleDpi(35), ScaleDpi(23))
        };
        var closeBtn = new VeltoIconButton
        {
            IconKind = VeltoIconKind.Close,
            IconColor = palette.TextMuted,
            HoverColor = palette.HoverOverlay,
            IconSize = 12,
            Size = new Size(ScaleDpi(28), ScaleDpi(28)),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Location = new Point(root.ClientSize.Width - ScaleDpi(28), ScaleDpi(6))
        };
        closeBtn.Click += (_, _) => SafeClose();
        header.Controls.AddRange(new Control[] { headerIcon, titleLbl, _subtitleLabel, closeBtn });

        // Footer
        var footer = new Panel
        {
            Dock = DockStyle.Bottom,
            Height = ScaleDpi(82),
            BackColor = Color.Transparent,
            Padding = new Padding(0, ScaleDpi(6), 0, 0)
        };
        footer.Paint += (_, e) =>
        {
            using var pen = new Pen(palette.Border, 1f);
            e.Graphics.DrawLine(pen, 0, 0, footer.Width, 0);
        };

        var devRow = new Panel { Dock = DockStyle.Top, Height = ScaleDpi(28), BackColor = Color.Transparent };
        _devModeCheck = new CheckBox
        {
            Text = "Developer mode (Load unpacked & Pack)",
            UseMnemonic = false,
            Checked = _getDevMode(),
            AutoSize = true,
            ForeColor = palette.TextMuted,
            Font = new Font("Segoe UI", 8.6f, FontStyle.Bold),
            Cursor = Cursors.Hand,
            Location = new Point(ScaleDpi(2), ScaleDpi(4))
        };
        _devModeCheck.CheckedChanged += (_, _) => _onToggleDevMode(_devModeCheck.Checked);
        devRow.Controls.Add(_devModeCheck);

        var actionsBar = new FlowLayoutPanel
        {
            Dock = DockStyle.Bottom,
            Height = ScaleDpi(40),
            FlowDirection = FlowDirection.LeftToRight,
            WrapContents = false,
            BackColor = Color.Transparent,
            Padding = new Padding(0, ScaleDpi(4), 0, 0)
        };

        Button MakeFootBtn(string text, bool primary = false, int width = 108)
        {
            var b = new Button
            {
                Text = text,
                Width = ScaleDpi(width),
                Height = ScaleDpi(32),
                FlatStyle = FlatStyle.Flat,
                Font = new Font("Segoe UI", 8.5f, FontStyle.Bold),
                Cursor = Cursors.Hand,
                Margin = new Padding(0, 0, ScaleDpi(6), 0)
            };
            if (primary)
            {
                b.BackColor = palette.Accent;
                b.ForeColor = Color.White;
                b.FlatAppearance.BorderSize = 0;
            }
            else
            {
                b.BackColor = palette.CardBg;
                b.ForeColor = palette.TextPrimary;
                b.FlatAppearance.BorderColor = palette.Border;
                b.FlatAppearance.BorderSize = 1;
            }
            return b;
        }

        var loadBtn = MakeFootBtn("Load unpacked", primary: false, width: 124);
        var packBtn = MakeFootBtn("Pack...", primary: false, width: 84);
        var manageBtn = MakeFootBtn("Manage extensions", primary: true, width: 164);
        loadBtn.Click += (_, _) => { SafeClose(); _onLoadUnpacked(); };
        packBtn.Click += (_, _) => { SafeClose(); _onPackExtension(); };
        manageBtn.Click += (_, _) => { SafeClose(); _onOpenManagePage(); };
        actionsBar.Controls.AddRange(new Control[] { loadBtn, packBtn, manageBtn });

        footer.Controls.Add(actionsBar);
        footer.Controls.Add(devRow);

        // Scrollable Extensions List
        _listPanel = new Panel
        {
            Dock = DockStyle.Fill,
            AutoScroll = true,
            BackColor = palette.ToolbarBg,
            Padding = new Padding(0, ScaleDpi(6), ScaleDpi(4), ScaleDpi(6))
        };

        root.Controls.Add(_listPanel);
        root.Controls.Add(footer);
        root.Controls.Add(header);

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape)
            {
                e.SuppressKeyPress = true;
                SafeClose();
            }
        };
        Deactivate += (_, _) =>
        {
            if (!_suppressDeactivateClose && !_closingExplicitly)
            {
                SafeClose();
            }
        };

        RefreshList();
    }

    private int ScaleDpi(int px) => (int)Math.Round(px * Math.Max(1f, DeviceDpi / 96f));

    public void PositionNear(Control anchorControl)
    {
        var screenPt = anchorControl.PointToScreen(new Point(anchorControl.Width, anchorControl.Height + ScaleDpi(6)));
        var workArea = Screen.FromControl(anchorControl).WorkingArea;
        int x = Math.Clamp(screenPt.X - Width, workArea.Left + 8, workArea.Right - Width - 8);
        int y = Math.Clamp(screenPt.Y, workArea.Top + 8, workArea.Bottom - Height - 8);
        Location = new Point(x, y);
    }

    public void SafeClose()
    {
        if (_closingExplicitly || IsDisposed) return;
        _closingExplicitly = true;
        try { Close(); } catch { }
    }

    public void RefreshList()
    {
        if (IsDisposed) return;
        _listPanel.SuspendLayout();
        var oldControls = _listPanel.Controls.Cast<Control>().ToList();
        _listPanel.Controls.Clear();
        foreach (var old in oldControls) old.Dispose();

        var all = _getExtensions();
        var ordered = all
            .OrderByDescending(e => e.PinnedToToolbar)
            .ThenByDescending(e => e.IsUnpacked)
            .ThenBy(e => e.BuiltIn ? 1 : 0)
            .ThenBy(e => e.Name, StringComparer.OrdinalIgnoreCase)
            .ToList();

        int activeCount = ordered.Count(e => e.Enabled);
        int pinnedCount = ordered.Count(e => e.PinnedToToolbar);
        _subtitleLabel.Text = $"{activeCount} active · {pinnedCount} pinned to toolbar";

        if (ordered.Count == 0)
        {
            var empty = new Label
            {
                Text = "No extensions installed yet.",
                ForeColor = _palette.TextMuted,
                Dock = DockStyle.Top,
                Height = ScaleDpi(44),
                TextAlign = ContentAlignment.MiddleCenter
            };
            _listPanel.Controls.Add(empty);
        }
        else
        {
            int targetHeight = Math.Clamp(ScaleDpi(152) + (ordered.Count * ScaleDpi(58)), ScaleDpi(260), ScaleDpi(520));
            Height = targetHeight;

            // Add in reverse order for DockStyle.Top stacking
            for (int i = ordered.Count - 1; i >= 0; i--)
            {
                var ext = ordered[i];
                _listPanel.Controls.Add(BuildRow(ext));
            }
        }

        _listPanel.ResumeLayout();
    }

    private Control BuildRow(BrowserExtensionEntry ext)
    {
        var row = new Panel
        {
            Dock = DockStyle.Top,
            Height = ScaleDpi(56),
            Padding = new Padding(ScaleDpi(8), ScaleDpi(6), ScaleDpi(6), ScaleDpi(6)),
            Margin = new Padding(0, 0, 0, ScaleDpi(4)),
            BackColor = _palette.ToolbarBg,
            Cursor = Cursors.Hand
        };

        bool rowHovered = false;
        row.Paint += (_, e) =>
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            var r = new RectangleF(1, 1, row.Width - 3, row.Height - 4);
            using var path = VeltoGeometry.RoundedRect(r, 10f);
            using var bg = new SolidBrush(rowHovered ? _palette.HoverOverlay : _palette.CardBg);
            using var border = new Pen(ext.PinnedToToolbar ? Color.FromArgb(115, _palette.Accent) : _palette.Border, 1f);
            e.Graphics.FillPath(bg, path);
            e.Graphics.DrawPath(border, path);
        };

        var iconCtrl = new VeltoPinnedExtButton(ext.Id)
        {
            Size = new Size(ScaleDpi(32), ScaleDpi(32)),
            Location = new Point(ScaleDpi(8), ScaleDpi(11)),
            ExtensionEnabled = ext.Enabled,
            AccentColor = _palette.Accent,
            IconColor = ext.Enabled ? _palette.Accent : _palette.TextMuted,
            DisabledColor = _palette.TextMuted,
            HoverColor = _palette.HoverOverlay,
            FallbackIcon = ResolveExtensionIconKind(ext),
            UseMonogramBadge = string.IsNullOrWhiteSpace(ext.IconPath) && !ext.BuiltIn,
            Monogram = BuildMonogram(ext.Name),
            ShowStatusDot = ext.IsUnpacked || ext.ScriptKey == "fake_fill",
            StatusDotColor = _palette.Emerald
        };
        if (!string.IsNullOrWhiteSpace(ext.IconPath))
        {
            iconCtrl.SetCustomIconFromFile(ext.IconPath);
        }

        string siteAccessNote = ext.SiteAccessMode switch
        {
            "click" => "On click",
            "specific" => "Specific sites",
            _ => "Can read & change site data"
        };
        string statusSub = ext.IsUnpacked
            ? $"MV{Math.Max(2, ext.ManifestVersion)} · {(ext.Enabled ? (!string.IsNullOrWhiteSpace(ext.PopupPath) ? $"Popup · {siteAccessNote}" : siteAccessNote) : "Disabled")}"
            : $"{(ext.Enabled ? "Active" : "Disabled")} · {(ext.ScriptKey == "fake_fill" ? "Click to fill tab" : (ext.BuiltIn ? "No extra access needed" : siteAccessNote))}";

        var nameLbl = new Label
        {
            Text = ext.Name,
            UseMnemonic = false,
            Font = new Font("Segoe UI", 9.3f, FontStyle.Bold),
            ForeColor = ext.Enabled ? _palette.TextPrimary : _palette.TextMuted,
            AutoEllipsis = true,
            Bounds = new Rectangle(ScaleDpi(48), ScaleDpi(7), ScaleDpi(248), ScaleDpi(20)),
            BackColor = Color.Transparent,
            Cursor = Cursors.Hand
        };
        var subLbl = new Label
        {
            Text = statusSub,
            UseMnemonic = false,
            Font = new Font("Segoe UI", 8.0f),
            ForeColor = _palette.TextMuted,
            AutoEllipsis = true,
            Bounds = new Rectangle(ScaleDpi(48), ScaleDpi(28), ScaleDpi(248), ScaleDpi(17)),
            BackColor = Color.Transparent,
            Cursor = Cursors.Hand
        };

        var toggleBtn = new Button
        {
            Text = ext.Enabled ? "ON" : "OFF",
            Size = new Size(ScaleDpi(42), ScaleDpi(24)),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Location = new Point(ScaleDpi(304), ScaleDpi(15)),
            FlatStyle = FlatStyle.Flat,
            Font = new Font("Segoe UI", 7.6f, FontStyle.Bold),
            BackColor = ext.Enabled ? Color.FromArgb(32, _palette.Emerald) : _palette.OmniboxBg,
            ForeColor = ext.Enabled ? _palette.Emerald : _palette.TextMuted,
            Cursor = Cursors.Hand
        };
        toggleBtn.FlatAppearance.BorderSize = 1;
        toggleBtn.FlatAppearance.BorderColor = ext.Enabled ? Color.FromArgb(128, _palette.Emerald) : _palette.Border;
        toggleBtn.Click += (_, _) =>
        {
            _onToggleEnabled(ext, !ext.Enabled);
            RefreshList();
        };

        var pinBtn = new VeltoIconButton
        {
            IconKind = ext.PinnedToToolbar ? VeltoIconKind.PinFilled : VeltoIconKind.Pin,
            IconColor = ext.PinnedToToolbar ? _palette.Accent : _palette.TextMuted,
            HoverColor = _palette.HoverOverlay,
            IconSize = 14,
            Size = new Size(ScaleDpi(30), ScaleDpi(30)),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Location = new Point(ScaleDpi(350), ScaleDpi(12))
        };
        pinBtn.Click += (_, _) =>
        {
            _onTogglePin(ext, !ext.PinnedToToolbar);
            RefreshList();
        };

        var moreBtn = new VeltoIconButton
        {
            IconKind = VeltoIconKind.MoreDots,
            IconColor = _palette.TextPrimary,
            HoverColor = _palette.HoverOverlay,
            IconSize = 14,
            Size = new Size(ScaleDpi(30), ScaleDpi(30)),
            Anchor = AnchorStyles.Top | AnchorStyles.Right,
            Location = new Point(ScaleDpi(382), ScaleDpi(12))
        };
        moreBtn.Click += (_, _) =>
        {
            _suppressDeactivateClose = true;
            var menu = _buildManageMenu(ext, SafeClose);
            menu.Closed += (_, _) =>
            {
                if (!IsDisposed)
                {
                    BeginInvoke(new Action(() =>
                    {
                        _suppressDeactivateClose = false;
                        if (!IsDisposed && Visible && !_closingExplicitly)
                        {
                            RefreshList();
                            Activate();
                        }
                    }));
                }
            };
            menu.Show(moreBtn, new Point(moreBtn.Width - ScaleDpi(220), moreBtn.Height + 2));
        };

        void TriggerPrimary(object? s, EventArgs e)
        {
            _onPrimaryAction(ext, row);
            if (!IsDisposed && Visible) SafeClose();
        }
        row.Click += TriggerPrimary;
        iconCtrl.Click += TriggerPrimary;
        nameLbl.Click += TriggerPrimary;
        subLbl.Click += TriggerPrimary;

        void SetHover(bool h)
        {
            if (rowHovered != h)
            {
                rowHovered = h;
                row.Invalidate();
            }
        }
        row.MouseEnter += (_, _) => SetHover(true);
        row.MouseLeave += (_, _) => SetHover(false);
        nameLbl.MouseEnter += (_, _) => SetHover(true);
        subLbl.MouseEnter += (_, _) => SetHover(true);

        row.Controls.AddRange(new Control[] { iconCtrl, nameLbl, subLbl, toggleBtn, pinBtn, moreBtn });
        return row;
    }

    public static VeltoIconKind ResolveExtensionIconKind(BrowserExtensionEntry ext)
    {
        return (ext.ScriptKey ?? "").ToLowerInvariant() switch
        {
            "adblock" or "youtube_total_adblock" or "cookie_hider" => VeltoIconKind.Shield,
            "dark_reader" => VeltoIconKind.Palette,
            "video_boost" => VeltoIconKind.SpeedTest,
            "fake_fill" => VeltoIconKind.FakeFill,
            _ => VeltoIconKind.Extension
        };
    }

    public static string BuildMonogram(string? name)
    {
        string clean = (name ?? "EX").Trim();
        if (clean.Length == 0) return "EX";
        var parts = clean.Split(new[] { ' ', '-', '_', '.' }, StringSplitOptions.RemoveEmptyEntries);
        if (parts.Length >= 2)
        {
            return (char.ToUpperInvariant(parts[0][0]).ToString() + char.ToUpperInvariant(parts[1][0]));
        }
        return clean.Length >= 2
            ? clean[..2].ToUpperInvariant()
            : char.ToUpperInvariant(clean[0]).ToString();
    }
}

public sealed class ExtensionPopupHostDialog : Form
{
    private readonly WebView2 _webView = new() { Dock = DockStyle.Fill };
    private readonly Control? _anchorControl;
    private bool _closingExplicitly;
    private bool _pinnedState;

    public ExtensionPopupHostDialog(
        VeltoThemePalette palette,
        BrowserExtensionEntry ext,
        Func<Task<CoreWebView2Environment>> ensureEnv,
        Control? anchorControl,
        Action<string> onOpenInTab,
        Action onReload,
        Action<BrowserExtensionEntry, bool>? onTogglePin = null,
        Action<string>? onOpenDetails = null)
    {
        _anchorControl = anchorControl;
        _pinnedState = ext.PinnedToToolbar;

        Text = ext.Name;
        StartPosition = FormStartPosition.Manual;
        FormBorderStyle = FormBorderStyle.None;
        ShowInTaskbar = false;
        DoubleBuffered = true;
        KeyPreview = true;
        Padding = new Padding(1);
        BackColor = palette.WindowBg;
        ForeColor = palette.TextPrimary;
        ClientSize = new Size(ScaleDpi(460), ScaleDpi(520));
        MinimumSize = new Size(ScaleDpi(380), ScaleDpi(240));
        MaximumSize = new Size(ScaleDpi(800), ScaleDpi(680));

        Paint += (_, e) =>
        {
            using var borderPen = new Pen(palette.Border, 1f);
            e.Graphics.DrawRectangle(borderPen, 0, 0, Width - 1, Height - 1);
        };

        var topBar = new TableLayoutPanel
        {
            Dock = DockStyle.Top,
            Height = ScaleDpi(38),
            ColumnCount = 2,
            RowCount = 1,
            BackColor = palette.ToolbarBg,
            Padding = new Padding(ScaleDpi(8), ScaleDpi(4), ScaleDpi(6), ScaleDpi(4)),
            Margin = Padding.Empty
        };
        topBar.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));
        topBar.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
        topBar.RowStyles.Add(new RowStyle(SizeType.Percent, 100f));
        topBar.Paint += (_, e) =>
        {
            using var pen = new Pen(palette.Border, 1f);
            e.Graphics.DrawLine(pen, 0, topBar.Height - 1, topBar.Width, topBar.Height - 1);
        };

        var titleGroup = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 2,
            RowCount = 1,
            BackColor = Color.Transparent,
            Margin = Padding.Empty,
            Padding = Padding.Empty
        };
        titleGroup.ColumnStyles.Add(new ColumnStyle(SizeType.Absolute, ScaleDpi(26)));
        titleGroup.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));
        titleGroup.RowStyles.Add(new RowStyle(SizeType.Percent, 100f));

        var iconCtrl = new VeltoPinnedExtButton(ext.Id)
        {
            Size = new Size(ScaleDpi(22), ScaleDpi(22)),
            Anchor = AnchorStyles.Left,
            Margin = new Padding(0, ScaleDpi(3), ScaleDpi(4), 0),
            ExtensionEnabled = ext.Enabled,
            AccentColor = palette.Accent,
            IconColor = palette.Accent,
            DisabledColor = palette.TextMuted,
            HoverColor = Color.Transparent,
            FallbackIcon = VeltoExtensionsPopover.ResolveExtensionIconKind(ext),
            UseMonogramBadge = string.IsNullOrWhiteSpace(ext.IconPath) && !ext.BuiltIn,
            Monogram = VeltoExtensionsPopover.BuildMonogram(ext.Name),
            Cursor = Cursors.Default
        };
        if (!string.IsNullOrWhiteSpace(ext.IconPath))
        {
            iconCtrl.SetCustomIconFromFile(ext.IconPath);
        }

        var titleLbl = new Label
        {
            Text = string.IsNullOrWhiteSpace(ext.Version) ? ext.Name : $"{ext.Name} v{ext.Version}",
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleLeft,
            AutoEllipsis = true,
            Font = new Font("Segoe UI", 8.75f, FontStyle.Bold),
            ForeColor = palette.TextPrimary,
            BackColor = Color.Transparent,
            Margin = new Padding(ScaleDpi(2), 0, ScaleDpi(6), 0)
        };
        titleGroup.Controls.Add(iconCtrl, 0, 0);
        titleGroup.Controls.Add(titleLbl, 1, 0);

        var btnHost = new FlowLayoutPanel
        {
            AutoSize = true,
            AutoSizeMode = AutoSizeMode.GrowAndShrink,
            FlowDirection = FlowDirection.LeftToRight,
            WrapContents = false,
            Dock = DockStyle.Fill,
            BackColor = Color.Transparent,
            Margin = Padding.Empty,
            Padding = Padding.Empty
        };

        Button MakeMiniBtn(string txt, string tooltip, EventHandler click)
        {
            var b = new Button
            {
                Text = txt,
                AutoSize = true,
                AutoSizeMode = AutoSizeMode.GrowAndShrink,
                Height = ScaleDpi(25),
                MinimumSize = new Size(0, ScaleDpi(25)),
                FlatStyle = FlatStyle.Flat,
                Font = new Font("Segoe UI", 7.8f, FontStyle.Bold),
                BackColor = palette.CardBg,
                ForeColor = palette.TextPrimary,
                Cursor = Cursors.Hand,
                Padding = new Padding(ScaleDpi(6), 0, ScaleDpi(6), 0),
                Margin = new Padding(ScaleDpi(3), ScaleDpi(2), 0, 0)
            };
            b.FlatAppearance.BorderColor = palette.Border;
            b.FlatAppearance.BorderSize = 1;
            b.AccessibleName = tooltip;
            b.Click += click;
            return b;
        }

        string cleanPopup = (ext.PopupPath ?? "").TrimStart('/', '\\');
        string popupUrl = $"chrome-extension://{ext.RuntimeExtensionId}/{cleanPopup}";

        if (onTogglePin != null)
        {
            var pinBtn = new VeltoIconButton
            {
                IconKind = _pinnedState ? VeltoIconKind.PinFilled : VeltoIconKind.Pin,
                IconColor = _pinnedState ? palette.Accent : palette.TextMuted,
                HoverColor = palette.HoverOverlay,
                IconSize = 13,
                Size = new Size(ScaleDpi(26), ScaleDpi(26)),
                Margin = new Padding(ScaleDpi(2), ScaleDpi(1), 0, 0)
            };
            pinBtn.Click += (_, _) =>
            {
                _pinnedState = !_pinnedState;
                pinBtn.IconKind = _pinnedState ? VeltoIconKind.PinFilled : VeltoIconKind.Pin;
                pinBtn.IconColor = _pinnedState ? palette.Accent : palette.TextMuted;
                pinBtn.Invalidate();
                onTogglePin(ext, _pinnedState);
            };
            btnHost.Controls.Add(pinBtn);
        }

        if (onOpenDetails != null)
        {
            btnHost.Controls.Add(MakeMiniBtn("Details", "Extension Details & Settings", (_, _) =>
            {
                SafeClose();
                onOpenDetails(ext.Id);
            }));
        }

        btnHost.Controls.Add(MakeMiniBtn("Reload", "Reload Extension", (_, _) =>
        {
            onReload();
            _webView.Reload();
        }));

        if (!string.IsNullOrWhiteSpace(ext.OptionsPath))
        {
            string optUrl = $"chrome-extension://{ext.RuntimeExtensionId}/{ext.OptionsPath.TrimStart('/', '\\')}";
            btnHost.Controls.Add(MakeMiniBtn("Options", "Extension Options", (_, _) =>
            {
                SafeClose();
                onOpenInTab(optUrl);
            }));
        }

        btnHost.Controls.Add(MakeMiniBtn("Tab", "Open Popup in Tab", (_, _) =>
        {
            SafeClose();
            onOpenInTab(popupUrl);
        }));

        var closeBtn = new VeltoIconButton
        {
            IconKind = VeltoIconKind.Close,
            IconColor = palette.TextMuted,
            HoverColor = palette.HoverOverlay,
            IconSize = 11,
            Size = new Size(ScaleDpi(26), ScaleDpi(26)),
            Margin = new Padding(ScaleDpi(3), ScaleDpi(1), 0, 0)
        };
        closeBtn.Click += (_, _) => SafeClose();
        btnHost.Controls.Add(closeBtn);

        topBar.Controls.Add(titleGroup, 0, 0);
        topBar.Controls.Add(btnHost, 1, 0);

        _webView.DefaultBackgroundColor = palette.WindowBg;
        Controls.Add(_webView);
        Controls.Add(topBar);

        PositionAnchored();

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape)
            {
                e.SuppressKeyPress = true;
                SafeClose();
            }
        };
        Deactivate += (_, _) =>
        {
            if (!_closingExplicitly) SafeClose();
        };
        Shown += async (_, _) =>
        {
            try
            {
                var env = await ensureEnv();
                await _webView.EnsureCoreWebView2Async(env);
                if (!IsDisposed && _webView.CoreWebView2 != null)
                {
                    _webView.CoreWebView2.NavigationCompleted += async (_, args) =>
                    {
                        if (!args.IsSuccess || IsDisposed || _webView.CoreWebView2 == null) return;
                        await MeasureAndFitPopupAsync();
                        await Task.Delay(220);
                        if (!IsDisposed && _webView.CoreWebView2 != null)
                        {
                            await MeasureAndFitPopupAsync();
                        }
                    };
                    _webView.CoreWebView2.Navigate(popupUrl);
                }
            }
            catch (Exception ex)
            {
                if (!IsDisposed)
                {
                    MessageBox.Show(this, "Could not open extension popup: " + ex.Message, ext.Name, MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    SafeClose();
                }
            }
        };
        FormClosing += (_, _) =>
        {
            _closingExplicitly = true;
            try { _webView.Dispose(); } catch { }
        };
    }

    private int ScaleDpi(int px) => (int)Math.Round(px * Math.Max(1f, DeviceDpi / 96f));

    private void PositionAnchored()
    {
        if (_anchorControl != null && !_anchorControl.IsDisposed)
        {
            var pt = _anchorControl.PointToScreen(new Point(_anchorControl.Width - Width, _anchorControl.Height + ScaleDpi(6)));
            var area = Screen.FromControl(_anchorControl).WorkingArea;
            Location = new Point(
                Math.Clamp(pt.X, area.Left + 8, area.Right - Width - 8),
                Math.Clamp(pt.Y, area.Top + 8, area.Bottom - Height - 8));
        }
    }

    private async Task MeasureAndFitPopupAsync()
    {
        if (IsDisposed || _closingExplicitly || _webView.CoreWebView2 == null) return;
        try
        {
            string raw = await _webView.CoreWebView2.ExecuteScriptAsync(
                @"(() => {
                    var b = document.body, de = document.documentElement;
                    var w = Math.max(de ? de.scrollWidth : 0, b ? b.scrollWidth : 0, b ? Math.ceil(b.getBoundingClientRect().width) : 0);
                    var h = Math.max(de ? de.scrollHeight : 0, b ? b.scrollHeight : 0, b ? Math.ceil(b.getBoundingClientRect().height) : 0);
                    return JSON.stringify({ w: w, h: h });
                })()");
            string? unquoted = JsonSerializer.Deserialize<string>(raw);
            if (string.IsNullOrWhiteSpace(unquoted)) return;
            using var doc = JsonDocument.Parse(unquoted);
            int contentW = doc.RootElement.TryGetProperty("w", out var wEl) ? wEl.GetInt32() : 440;
            int contentH = doc.RootElement.TryGetProperty("h", out var hEl) ? hEl.GetInt32() : 460;

            if (contentW <= 0 && contentH <= 0) return;

            int minW = ScaleDpi(420);
            int maxW = ScaleDpi(760);
            int minH = ScaleDpi(240);
            int maxH = ScaleDpi(620);

            int targetW = Math.Clamp(ScaleDpi(contentW + 16), minW, maxW);
            int targetH = Math.Clamp(ScaleDpi(contentH + 10) + ScaleDpi(40), minH, maxH);

            if (Math.Abs(ClientSize.Width - targetW) > 6 || Math.Abs(ClientSize.Height - targetH) > 6)
            {
                ClientSize = new Size(targetW, targetH);
                PositionAnchored();
            }
        }
        catch
        {
            // Keep initial dimensions if DOM sizing fails
        }
    }

    public void SafeClose()
    {
        if (_closingExplicitly || IsDisposed) return;
        _closingExplicitly = true;
        try { Close(); } catch { }
    }
}

public sealed record OmniboxSuggestionItem(string Title, string Subtitle, string ActionValue, string Kind);

public sealed class VeltoOmniboxSuggestPopup : Form
{
    private VeltoThemePalette _palette;
    private readonly List<OmniboxSuggestionItem> _items = new();
    private int _selectedIndex = -1;
    private int _hoverIndex = -1;
    private int _rowHeight = 40;

    public event Action<OmniboxSuggestionItem>? ItemActivated;

    protected override bool ShowWithoutActivation => true;

    protected override CreateParams CreateParams
    {
        get
        {
            const int WS_EX_NOACTIVATE = 0x08000000;
            const int WS_EX_TOOLWINDOW = 0x00000080;
            var cp = base.CreateParams;
            cp.ExStyle |= WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW;
            return cp;
        }
    }

    public VeltoOmniboxSuggestPopup(VeltoThemePalette palette)
    {
        _palette = palette;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        ShowInTaskbar = false;
        DoubleBuffered = true;
        SetStyle(ControlStyles.OptimizedDoubleBuffer | ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint, true);
        BackColor = palette.ToolbarBg;
        ForeColor = palette.TextPrimary;
        _rowHeight = ScaleDpi(40);
        Size = new Size(ScaleDpi(520), ScaleDpi(48));

        MouseMove += (_, e) =>
        {
            int idx = HitTest(e.Location);
            if (idx != _hoverIndex)
            {
                _hoverIndex = idx;
                Invalidate();
            }
        };
        MouseLeave += (_, _) =>
        {
            if (_hoverIndex != -1)
            {
                _hoverIndex = -1;
                Invalidate();
            }
        };
        MouseDown += (_, e) =>
        {
            if (e.Button != MouseButtons.Left) return;
            int idx = HitTest(e.Location);
            if (idx >= 0 && idx < _items.Count)
            {
                ItemActivated?.Invoke(_items[idx]);
            }
        };
    }

    private int ScaleDpi(int px) => (int)Math.Round(px * Math.Max(1f, DeviceDpi / 96f));

    public void UpdatePalette(VeltoThemePalette palette)
    {
        _palette = palette;
        BackColor = palette.ToolbarBg;
        ForeColor = palette.TextPrimary;
        Invalidate();
    }

    public OmniboxSuggestionItem? SelectedItem =>
        _selectedIndex >= 0 && _selectedIndex < _items.Count ? _items[_selectedIndex] : null;

    public void SetItems(List<OmniboxSuggestionItem> items, Control anchorPill)
    {
        _items.Clear();
        _items.AddRange(items.Take(8));
        _selectedIndex = -1;
        _hoverIndex = -1;

        if (_items.Count == 0)
        {
            if (Visible) Hide();
            return;
        }

        _rowHeight = ScaleDpi(40);
        int pad = ScaleDpi(6);
        int width = Math.Max(ScaleDpi(320), anchorPill.Width);
        int height = (_items.Count * _rowHeight) + (pad * 2);
        var pt = anchorPill.PointToScreen(new Point(0, anchorPill.Height + ScaleDpi(4)));
        var area = Screen.FromControl(anchorPill).WorkingArea;
        int x = Math.Clamp(pt.X, area.Left + 4, Math.Max(area.Left + 4, area.Right - width - 4));
        int y = Math.Clamp(pt.Y, area.Top + 4, Math.Max(area.Top + 4, area.Bottom - height - 4));

        Bounds = new Rectangle(x, y, width, height);
        Invalidate();
        if (!Visible)
        {
            Show();
        }
    }

    public void MoveSelection(int delta)
    {
        if (_items.Count == 0) return;
        if (_selectedIndex < 0)
        {
            _selectedIndex = delta > 0 ? 0 : _items.Count - 1;
        }
        else
        {
            _selectedIndex = (_selectedIndex + delta + _items.Count) % _items.Count;
        }
        Invalidate();
    }

    private int HitTest(Point pt)
    {
        int pad = ScaleDpi(6);
        int idx = (pt.Y - pad) / _rowHeight;
        return idx >= 0 && idx < _items.Count ? idx : -1;
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;

        using (var bgBrush = new SolidBrush(_palette.ToolbarBg))
        using (var borderPen = new Pen(_palette.Border, 1.2f))
        {
            var outer = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
            using var path = VeltoGeometry.RoundedRect(outer, ScaleDpi(12));
            g.Clear(_palette.ToolbarBg);
            g.FillPath(bgBrush, path);
            g.DrawPath(borderPen, path);
        }

        int pad = ScaleDpi(6);
        using var titleFont = new Font("Segoe UI", 9.2f, FontStyle.Regular);
        using var boldTitleFont = new Font("Segoe UI", 9.2f, FontStyle.Bold);
        using var subFont = new Font("Segoe UI", 8f, FontStyle.Regular);

        for (int i = 0; i < _items.Count; i++)
        {
            var item = _items[i];
            var rowRect = new Rectangle(pad, pad + (i * _rowHeight), Width - (pad * 2), _rowHeight - 2);
            bool active = i == _selectedIndex || i == _hoverIndex;
            if (active)
            {
                using var hiBrush = new SolidBrush(i == _selectedIndex ? Color.FromArgb(46, _palette.Accent) : _palette.HoverOverlay);
                using var hiPath = VeltoGeometry.RoundedRect(rowRect, ScaleDpi(8));
                g.FillPath(hiBrush, hiPath);
            }

            VeltoIconKind kindIcon = item.Kind switch
            {
                "bookmark" => VeltoIconKind.StarFilled,
                "history" => VeltoIconKind.History,
                "url" => VeltoIconKind.Globe,
                "internal" => VeltoIconKind.Settings,
                _ => VeltoIconKind.Search
            };
            Color iconColor = item.Kind switch
            {
                "bookmark" => _palette.Amber,
                "history" => _palette.Cyan,
                "url" => _palette.Emerald,
                _ => active ? _palette.Accent : _palette.TextMuted
            };

            var iconRect = new Rectangle(rowRect.Left + ScaleDpi(10), rowRect.Top + (rowRect.Height - ScaleDpi(15)) / 2, ScaleDpi(15), ScaleDpi(15));
            VeltoVectorIcons.Draw(g, kindIcon, iconRect, iconColor, 1.55f);

            int textX = iconRect.Right + ScaleDpi(10);
            int rightPad = ScaleDpi(12);
            int availW = Math.Max(60, rowRect.Right - textX - rightPad);

            string badge = item.Kind switch
            {
                "bookmark" => "Bookmark",
                "history" => "History",
                "url" => "Open URL",
                "internal" => "Velto Page",
                _ => "Search"
            };
            var badgeSize = TextRenderer.MeasureText(badge, subFont);
            int titleW = Math.Max(60, availW - badgeSize.Width - ScaleDpi(10));

            bool hasSub = !string.IsNullOrWhiteSpace(item.Subtitle);
            var titleRect = hasSub
                ? new Rectangle(textX, rowRect.Top + ScaleDpi(3), titleW, ScaleDpi(18))
                : new Rectangle(textX, rowRect.Top + ScaleDpi(9), titleW, ScaleDpi(20));

            TextRenderer.DrawText(
                g,
                item.Title,
                i == _selectedIndex ? boldTitleFont : titleFont,
                titleRect,
                _palette.TextPrimary,
                TextFormatFlags.EndEllipsis | TextFormatFlags.NoPadding | TextFormatFlags.SingleLine);

            if (hasSub)
            {
                var subRect = new Rectangle(textX, rowRect.Top + ScaleDpi(20), titleW, ScaleDpi(15));
                TextRenderer.DrawText(
                    g,
                    item.Subtitle,
                    subFont,
                    subRect,
                    _palette.TextMuted,
                    TextFormatFlags.EndEllipsis | TextFormatFlags.NoPadding | TextFormatFlags.SingleLine);
            }

            var badgeRect = new Rectangle(rowRect.Right - badgeSize.Width - rightPad, rowRect.Top + (rowRect.Height - badgeSize.Height) / 2, badgeSize.Width + 2, badgeSize.Height);
            TextRenderer.DrawText(
                g,
                badge,
                subFont,
                badgeRect,
                active ? _palette.Accent : _palette.TextMuted,
                TextFormatFlags.NoPadding | TextFormatFlags.SingleLine);
        }
    }
}

public sealed class VeltoPageQrDialog : Form
{
    private readonly WebView2 _webView = new() { Dock = DockStyle.Fill };

    public VeltoPageQrDialog(VeltoThemePalette palette, string initialUrl, Func<Task<CoreWebView2Environment>> ensureEnv)
    {
        Text = "Create QR Code";
        StartPosition = FormStartPosition.CenterParent;
        ClientSize = new Size(410, 490);
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        ShowInTaskbar = false;
        KeyPreview = true;
        BackColor = palette.WindowBg;
        ForeColor = palette.TextPrimary;
        Icon = VeltoThemePalette.LoadAppIcon();
        VeltoThemePalette.ApplyWindowTitleBarTheme(this, palette.IsDark);

        _webView.DefaultBackgroundColor = palette.WindowBg;
        Controls.Add(_webView);

        KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape) Close();
        };

        Shown += async (_, _) =>
        {
            try
            {
                var env = await ensureEnv();
                await _webView.EnsureCoreWebView2Async(env);
                if (IsDisposed || _webView.CoreWebView2 == null) return;
                _webView.CoreWebView2.WebMessageReceived += (_, e) =>
                {
                    try
                    {
                        using var doc = JsonDocument.Parse(e.TryGetWebMessageAsString());
                        var root = doc.RootElement;
                        string t = root.TryGetProperty("type", out var tEl) ? tEl.GetString() ?? "" : "";
                        if (t == "close") BeginInvoke(Close);
                        else if (t == "copy" && root.TryGetProperty("text", out var txtEl))
                        {
                            string s = txtEl.GetString() ?? "";
                            if (!string.IsNullOrEmpty(s)) BeginInvoke(() => Clipboard.SetText(s));
                        }
                        else if (t == "save_png" && root.TryGetProperty("dataUrl", out var dEl))
                        {
                            string dataUrl = dEl.GetString() ?? "";
                            int comma = dataUrl.IndexOf(',');
                            if (comma > 0)
                            {
                                byte[] png = Convert.FromBase64String(dataUrl[(comma + 1)..]);
                                BeginInvoke(() =>
                                {
                                    using var sfd = new SaveFileDialog
                                    {
                                        Title = "Save QR Code PNG",
                                        Filter = "PNG Image (*.png)|*.png",
                                        FileName = "velto-qr-code.png"
                                    };
                                    if (sfd.ShowDialog(this) == DialogResult.OK)
                                    {
                                        File.WriteAllBytes(sfd.FileName, png);
                                    }
                                });
                            }
                        }
                    }
                    catch { }
                };
                _webView.NavigateToString(BuildQrHtml(palette.IsDark, initialUrl));
            }
            catch (Exception ex)
            {
                if (!IsDisposed)
                {
                    MessageBox.Show(this, "Could not open QR dialog: " + ex.Message, "Velto-Browser", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    Close();
                }
            }
        };

        FormClosing += (_, _) =>
        {
            try { _webView.Dispose(); } catch { }
        };
    }

    private static string BuildQrHtml(bool dark, string initialUrl)
    {
        string bg = dark ? "#0f172a" : "#f8fafc";
        string card = dark ? "#1e293b" : "#ffffff";
        string text = dark ? "#f8fafc" : "#0f172a";
        string muted = dark ? "#94a3b8" : "#475569";
        string border = dark ? "rgba(148,163,184,0.22)" : "rgba(15,23,42,0.14)";
        string urlJson = JsonSerializer.Serialize(initialUrl ?? "https://velto-browser.app");

        return $$"""
<!doctype html>
<html>
<head>
<meta charset="utf-8">
<style>
  *{box-sizing:border-box;font-family:"Segoe UI",system-ui,sans-serif;}
  body{margin:0;background:{{bg}};color:{{text}};padding:18px;display:flex;flex-direction:column;gap:14px;align-items:center;}
  .card{width:100%;background:{{card}};border:1px solid {{border}};border-radius:16px;padding:16px;display:flex;flex-direction:column;align-items:center;gap:12px;}
  canvas{background:#fff;border-radius:12px;padding:10px;border:1px solid {{border}};}
  input{width:100%;padding:9px 12px;border-radius:10px;border:1px solid {{border}};background:{{bg}};color:{{text}};font-size:13px;outline:none;}
  input:focus{border-color:#2563eb;}
  .row{width:100%;display:flex;gap:8px;}
  button{flex:1;padding:9px 12px;border-radius:10px;border:1px solid {{border}};background:{{card}};color:{{text}};font-weight:700;font-size:12.5px;cursor:pointer;}
  button.primary{background:#2563eb;border-color:#2563eb;color:#fff;}
  .sub{font-size:12px;color:{{muted}};text-align:center;}
</style>
</head>
<body>
  <div class="card">
    <div style="font-weight:800;font-size:16px">Scan QR Code</div>
    <canvas id="qr" width="232" height="232"></canvas>
    <div id="qr-err" class="sub" style="display:none;color:#f43f5e"></div>
    <input id="qr-input" placeholder="Enter URL or text..." />
    <div class="row">
      <button type="button" onclick="window.chrome.webview.postMessage(JSON.stringify({type:'copy',text:inp.value})); this.textContent='Copied!'; setTimeout(()=>this.textContent='Copy Link',1200);">Copy Link</button>
      <button type="button" class="primary" onclick="window.chrome.webview.postMessage(JSON.stringify({type:'save_png',dataUrl:canvas.toDataURL('image/png')}))">Download PNG</button>
    </div>
    <button type="button" style="width:100%" onclick="window.chrome.webview.postMessage(JSON.stringify({type:'close'}))">Done</button>
  </div>
<script>
// Compact ISO/IEC 18004 Byte-mode QR Matrix Generator (Versions 1..10, EC Level L)
const QR_VER = [
  null,
  {sz:21,dc:19,ec:7,align:[]},
  {sz:25,dc:34,ec:10,align:[6,18]},
  {sz:29,dc:55,ec:15,align:[6,22]},
  {sz:33,dc:80,ec:20,align:[6,26]},
  {sz:37,dc:108,ec:26,align:[6,30]},
  {sz:41,dc:136,ec:18,align:[6,34],blocks:2},
  {sz:45,dc:156,ec:20,align:[6,22,38],blocks:2},
  {sz:49,dc:194,ec:24,align:[6,24,42],blocks:2},
  {sz:53,dc:232,ec:30,align:[6,26,46],blocks:2},
  {sz:57,dc:274,ec:18,align:[6,28,50],blocks:4,b2:[2,68,2,69]}
];
const GF_EXP = new Uint8Array(512), GF_LOG = new Uint8Array(256);
(()=>{let x=1;for(let i=0;i<255;i++){GF_EXP[i]=x;GF_LOG[x]=i;x<<=1;if(x&0x100)x^=0x11d;}for(let i=255;i<512;i++)GF_EXP[i]=GF_EXP[i-255];})();
const gfMul=(a,b)=>(a===0||b===0)?0:GF_EXP[GF_LOG[a]+GF_LOG[b]];
function rsPoly(ecLen){
  let p=[1];
  for(let i=0;i<ecLen;i++){
    const next=new Array(p.length+1).fill(0);
    for(let j=0;j<p.length;j++){ next[j]^=p[j]; next[j+1]^=gfMul(p[j],GF_EXP[i]); }
    p=next;
  }
  return p;
}
function rsRemainder(data, ecLen){
  const gen=rsPoly(ecLen), res=new Uint8Array(data.length+ecLen);
  res.set(data);
  for(let i=0;i<data.length;i++){
    const c=res[i];
    if(c!==0) for(let j=0;j<gen.length;j++) res[i+j]^=gfMul(gen[j],c);
  }
  return Array.from(res.slice(data.length));
}
function buildQrMatrix(str){
  const bytes=Array.from(new TextEncoder().encode(str));
  let ver=1;
  for(;ver<=10;ver++){
    const cap=QR_VER[ver].dc-(ver<10?2:3);
    if(bytes.length<=cap) break;
  }
  if(ver>10) return null;
  const spec=QR_VER[ver], n=spec.sz;
  const bits=[];
  const pushBits=(val,len)=>{for(let i=len-1;i>=0;i--) bits.push((val>>i)&1);};
  pushBits(0b0100,4);
  pushBits(bytes.length, ver<10?8:16);
  for(const b of bytes) pushBits(b,8);
  while(bits.length<spec.dc*8 && bits.length<spec.dc*8) {
    if(bits.length+4<=spec.dc*8){pushBits(0,4);break;}else bits.push(0);
  }
  while(bits.length%8!==0) bits.push(0);
  let padI=0;
  while(bits.length<spec.dc*8){pushBits(padI%2===0?0xEC:0x11,8);padI++;}
  const dataCW=[];
  for(let i=0;i<bits.length;i+=8){let v=0;for(let b=0;b<8;b++)v=(v<<1)|bits[i+b];dataCW.push(v);}

  const blkSpecs = spec.b2 ? [[spec.b2[0],spec.b2[1]],[spec.b2[2],spec.b2[3]]]
    : [[spec.blocks||1, Math.floor(spec.dc/(spec.blocks||1))]];
  const dataBlocks=[], ecBlocks=[];
  let off=0;
  for(const [cnt,len] of blkSpecs){
    for(let k=0;k<cnt;k++){
      const db=dataCW.slice(off,off+len); off+=len;
      dataBlocks.push(db);
      ecBlocks.push(rsRemainder(db,spec.ec));
    }
  }
  const finalBits=[];
  const maxD=Math.max(...dataBlocks.map(b=>b.length));
  for(let i=0;i<maxD;i++) for(const b of dataBlocks) if(i<b.length) for(let k=7;k>=0;k--) finalBits.push((b[i]>>k)&1);
  for(let i=0;i<spec.ec;i++) for(const b of ecBlocks) for(let k=7;k>=0;k--) finalBits.push((b[i]>>k)&1);

  const m=Array.from({length:n},()=>new Int8Array(n).fill(-1));
  const fx=Array.from({length:n},()=>new Uint8Array(n));
  const setF=(r,c,v)=>{ if(r>=0&&r<n&&c>=0&&c<n){m[r][c]=v?1:0;fx[r][c]=1;} };
  const finder=(r,c)=>{
    for(let dr=-1;dr<=7;dr++) for(let dc=-1;dc<=7;dc++){
      const inB=dr>=0&&dr<=6&&dc>=0&&dc<=6;
      const dark=inB&&(dr===0||dr===6||dc===0||dc===6||(dr>=2&&dr<=4&&dc>=2&&dc<=4));
      setF(r+dr,c+dc,dark);
    }
  };
  finder(0,0); finder(0,n-7); finder(n-7,0);
  const ap=spec.align;
  for(const ar of ap) for(const ac of ap){
    if((ar<8&&ac<8)||(ar<8&&ac>n-9)||(ar>n-9&&ac<8)) continue;
    for(let dr=-2;dr<=2;dr++) for(let dc=-2;dc<=2;dc++){
      setF(ar+dr,ac+dc,Math.abs(dr)===2||Math.abs(dc)===2||(dr===0&&dc===0));
    }
  }
  for(let i=8;i<n-8;i++){ setF(6,i,i%2===0); setF(i,6,i%2===0); }
  setF(n-8,8,1);
  for(let i=0;i<=8;i++){ if(!fx[8][i]) setF(8,i,0); if(!fx[i][8]) setF(i,8,0); }
  for(let i=n-8;i<n;i++){ if(!fx[8][i]) setF(8,i,0); if(!fx[i][8]) setF(i,8,0); }
  if(ver>=7){
    const vInfo=[0,0,0,0,0,0,0,0x07c94,0x085bc,0x09a99,0x0a4d3][ver];
    for(let i=0;i<18;i++){
      const bit=(vInfo>>i)&1, a=Math.floor(i/3), b=n-11+(i%3);
      setF(a,b,bit); setF(b,a,bit);
    }
  }

  let bi=0, dir=-1;
  for(let col=n-1;col>0;col-=2){
    if(col===6) col--;
    for(let step=0;step<n;step++){
      const row=dir===-1?n-1-step:step;
      for(let dc=0;dc<2;dc++){
        const c=col-dc;
        if(!fx[row][c]){
          const bit=bi<finalBits.length?finalBits[bi++]:0;
          m[row][c]=bit^(((row+c)%2===0)?1:0);
        }
      }
    }
    dir=-dir;
  }
  // Format string for Level L (01) + Mask 0 (000) => 01000 => BCH + XOR 101010000010010 = 111011111000100
  const fmt=0b111011111000100;
  for(let i=0;i<6;i++) m[8][i]=(fmt>>(14-i))&1;
  m[8][7]=(fmt>>8)&1; m[8][8]=(fmt>>7)&1; m[7][8]=(fmt>>6)&1;
  for(let i=0;i<6;i++) m[5-i][8]=(fmt>>(5-i))&1;
  for(let i=0;i<7;i++) m[n-1-i][8]=(fmt>>(14-i))&1;
  for(let i=0;i<8;i++) m[8][n-8+i]=(fmt>>(7-i))&1;
  return m;
}
const canvas=document.getElementById('qr'), ctx=canvas.getContext('2d'), inp=document.getElementById('qr-input'), err=document.getElementById('qr-err');
function draw(){
  const val=inp.value.trim()||'https://velto-browser.app';
  const mat=buildQrMatrix(val);
  if(!mat){ err.style.display='block'; err.textContent='URL is too long for compact QR (max ~270 chars)'; return; }
  err.style.display='none';
  const n=mat.length, quiet=2, total=n+quiet*2, scale=Math.floor(canvas.width/total), pad=Math.floor((canvas.width-scale*n)/2);
  ctx.fillStyle='#ffffff'; ctx.fillRect(0,0,canvas.width,canvas.height);
  ctx.fillStyle='#0f172a';
  for(let r=0;r<n;r++) for(let c=0;c<n;c++) if(mat[r][c]===1) ctx.fillRect(pad+c*scale,pad+r*scale,scale,scale);
}
inp.value={{urlJson}};
inp.addEventListener('input',draw);
draw();
</script>
</body>
</html>
""";
    }
}



