using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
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

    public static async Task<ReleaseCheckResult> CheckLatestGitHubReleaseAsync()
    {
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, "https://api.github.com/repos/stalker-one/veltobrowserprivate/releases/latest");
            req.Headers.UserAgent.ParseAdd($"VeltoBrowser-Windows/{GetCurrentVersionLabel()}");
            using var resp = await VeltoHttpPool.Client.SendAsync(req);
            resp.EnsureSuccessStatusCode();
            string json = await resp.Content.ReadAsStringAsync();
            using var doc = JsonDocument.Parse(json);
            var root = doc.RootElement;

            string tag = root.TryGetProperty("tag_name", out var t) ? t.GetString() ?? "Unknown" : "Unknown";
            string rawBody = root.TryGetProperty("body", out var b) ? b.GetString() ?? "" : "";
            string notes = string.Join("\n", rawBody
                .Split('\n')
                .Select(line => line.Trim().TrimStart('-', '*').Replace("`", "").Trim())
                .Where(line => !string.IsNullOrEmpty(line))
                .Take(6));
            if (string.IsNullOrWhiteSpace(notes))
            {
                notes = "Includes latest Chromium WebView2 improvements, icon polish, and stability fixes.";
            }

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
                    if (name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                    {
                        exeUrl = url;
                        exeSize = sz;
                    }
                    else if (name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase))
                    {
                        apkUrl = url;
                    }
                }
            }

            bool isNewer = IsRemoteVersionNewer(tag) && !string.IsNullOrEmpty(exeUrl);
            string msg = isNewer
                ? $"Velto-Browser {tag} is ready to download and install in-app."
                : $"You are running the latest version (v{GetCurrentVersionLabel()} / {tag}).";

            return new ReleaseCheckResult(true, tag, notes, exeUrl, exeSize, apkUrl, isNewer, msg);
        }
        catch (Exception ex)
        {
            return new ReleaseCheckResult(false, "", "", null, 0L, null, false, "Update check failed: " + ex.Message);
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
