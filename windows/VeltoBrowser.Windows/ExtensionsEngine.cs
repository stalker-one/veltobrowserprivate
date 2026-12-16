using System;
using System.Buffers.Binary;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace VeltoBrowser.Windows;

public static class ExtensionsEngine
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(20) };
    private static readonly Regex ChromeIdRegex = new("([a-p]{32})", RegexOptions.Compiled);

    private static readonly HashSet<string> AdHosts = new(StringComparer.OrdinalIgnoreCase)
    {
        "doubleclick.net", "g.doubleclick.net", "googleads.g.doubleclick.net", "static.doubleclick.net",
        "googlesyndication.com", "pagead2.googlesyndication.com", "tpc.googlesyndication.com",
        "googleadservices.com", "pagead2.googleadservices.com", "adservice.google.com",
        "taboola.com", "outbrain.com", "criteo.com", "pubmatic.com", "rubiconproject.com",
        "ads.yahoo.com", "amazon-adsystem.com", "adnxs.com", "s0.2mdn.net",
        "media.net", "openx.net", "casalemedia.com", "adsrvr.org", "moatads.com", "adsafeprotected.com"
    };

    private static readonly HashSet<string> YouTubeAdHosts = new(StringComparer.OrdinalIgnoreCase)
    {
        "ads.youtube.com", "ad.youtube.com"
    };

    private static readonly HashSet<string> TrackerHosts = new(StringComparer.OrdinalIgnoreCase)
    {
        "google-analytics.com", "googletagmanager.com", "connect.facebook.net",
        "scorecardresearch.com", "quantserve.com", "branch.io", "adjust.com",
        "appsflyer.com", "hotjar.com", "mixpanel.com", "segment.io",
        "amplitude.com", "demdex.net", "krxd.net", "bluekai.com", "bat.bing.com"
    };

    static ExtensionsEngine()
    {
        Http.DefaultRequestHeaders.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
    }

    public static bool ShouldBlockRequest(string url, bool adBlockEnabled, bool youtubeAdBlockEnabled)
    {
        return EvaluateRequest(url, adBlockEnabled, youtubeAdBlockEnabled).Blocked;
    }

    public static (bool Blocked, string Category, string Host, long EstimatedBytesSaved) EvaluateRequest(
        string url,
        bool adBlockEnabled,
        bool youtubeAdBlockEnabled)
    {
        if (!adBlockEnabled && !youtubeAdBlockEnabled) return (false, "", "", 0);
        if (!Uri.TryCreate(url, UriKind.Absolute, out Uri? uri)) return (false, "", "", 0);
        string host = uri.Host.ToLowerInvariant();
        if (host.StartsWith("www.")) host = host[4..];

        if ((adBlockEnabled || youtubeAdBlockEnabled) && MatchesHostSet(host, YouTubeAdHosts, out string ytMatch))
        {
            return (true, "YouTubeAd", ytMatch, 420_000L);
        }

        if (youtubeAdBlockEnabled)
        {
            string lower = url.ToLowerInvariant();
            if (host.Contains("youtube.com") || host.Contains("youtu.be"))
            {
                if (lower.Contains("/pagead/") || lower.Contains("/api/stats/ads") ||
                    lower.Contains("/ptracking") || lower.Contains("/get_midroll_") ||
                    lower.Contains("/pcs/activeview") || lower.Contains("youtubei/v1/player/ad_break"))
                {
                    return (true, "YouTubeAd", host, 420_000L);
                }
            }
            if (host.Contains("googlevideo.com") &&
                (lower.Contains("&oad=") || lower.Contains("&ctier=l") || lower.Contains("adformat=")))
            {
                return (true, "YouTubeAd", "googlevideo.com", 480_000L);
            }
        }

        if (adBlockEnabled)
        {
            if (MatchesHostSet(host, AdHosts, out string adMatch))
            {
                return (true, "Ad", adMatch, 85_000L);
            }
            if (MatchesHostSet(host, TrackerHosts, out string trkMatch))
            {
                return (true, "Tracker", trkMatch, 28_000L);
            }
        }

        return (false, "", "", 0);
    }

    private static bool MatchesHostSet(string host, HashSet<string> set, out string matchedHost)
    {
        if (set.Contains(host))
        {
            matchedHost = host;
            return true;
        }
        int dot = host.IndexOf('.');
        while (dot >= 0 && dot + 1 < host.Length)
        {
            string parent = host[(dot + 1)..];
            if (set.Contains(parent))
            {
                matchedHost = parent;
                return true;
            }
            dot = host.IndexOf('.', dot + 1);
        }
        matchedHost = "";
        return false;
    }

    public static bool MatchesUrlPattern(string pageUrl, string pattern)
    {
        string clean = (pattern ?? "").Trim();
        if (string.IsNullOrEmpty(clean) || clean == "*" || clean == "<all_urls>" || clean == "*://*/*")
            return true;

        string lowerUrl = pageUrl.ToLowerInvariant();
        var tokens = clean.Split(new[] { ',', ' ', ';' }, StringSplitOptions.RemoveEmptyEntries);
        foreach (string rawToken in tokens)
        {
            string token = rawToken.Trim().ToLowerInvariant();
            if (token == "*" || token == "<all_urls>" || token == "*://*/*") return true;
            string stripped = token
                .Replace("*://", "")
                .Replace("https://", "")
                .Replace("http://", "")
                .TrimStart('*', '.')
                .TrimEnd('/', '*')
                .Trim();
            if (string.IsNullOrEmpty(stripped) || lowerUrl.Contains(stripped)) return true;
        }
        return false;
    }

    public static List<string> BuildInjectionScripts(string pageUrl, List<BrowserExtensionEntry> extensions, bool isIncognito = false)
    {
        var scripts = new List<string>();
        bool isFileUrl = pageUrl.StartsWith("file://", StringComparison.OrdinalIgnoreCase);
        foreach (var ext in extensions)
        {
            if (!ext.Enabled) continue;
            if (isIncognito && !ext.BuiltIn && !ext.AllowInIncognito) continue;
            if (isFileUrl && !ext.BuiltIn && !ext.AllowFileUrls) continue;
            if (!ext.BuiltIn && string.Equals(ext.SiteAccessMode, "click", StringComparison.OrdinalIgnoreCase)) continue;

            switch (ext.ScriptKey)
            {
                case "youtube_total_adblock":
                    if (pageUrl.Contains("youtube.com", StringComparison.OrdinalIgnoreCase) ||
                        pageUrl.Contains("youtu.be", StringComparison.OrdinalIgnoreCase))
                    {
                        scripts.Add(YouTubeAdSkipScript);
                    }
                    break;
                case "dark_reader":
                    scripts.Add(DarkReaderScript);
                    break;
                case "cookie_hider":
                    scripts.Add(CookieHiderScript);
                    break;
                case "video_boost":
                    scripts.Add(VideoBoostScript);
                    break;
                case "fake_fill":
                    scripts.Add(FakeFillAutoHookScript);
                    break;
            }

            if (!ext.BuiltIn && !(ext.IsUnpacked && !string.IsNullOrWhiteSpace(ext.RuntimeExtensionId)))
            {
                bool siteMatches = string.Equals(ext.SiteAccessMode, "all", StringComparison.OrdinalIgnoreCase)
                    ? MatchesUrlPattern(pageUrl, ext.UrlPattern)
                    : MatchesUrlPattern(pageUrl, ext.UrlPattern);
                if (siteMatches)
                {
                    if (!string.IsNullOrWhiteSpace(ext.CustomCss))
                    {
                        string cssJson = JsonSerializer.Serialize(ext.CustomCss);
                        string idJson = JsonSerializer.Serialize("velto-css-" + ext.Id);
                        scripts.Add($@"(function(){{
                            var el = document.getElementById({idJson});
                            if (!el) {{ el = document.createElement('style'); el.id = {idJson}; (document.head || document.documentElement).appendChild(el); }}
                            el.textContent = {cssJson};
                        }})();");
                    }
                    if (!string.IsNullOrWhiteSpace(ext.CustomJs))
                    {
                        scripts.Add($"try {{ {ext.CustomJs} }} catch(e) {{ console.warn('Velto ext error:', e); }}");
                    }
                }
            }
        }
        return scripts;
    }

    public static async Task<(bool Ok, BrowserExtensionEntry? Extension, string Error)> ImportFromUrlOrChromeIdAsync(string rawInput)
    {
        string input = rawInput.Trim();
        if (string.IsNullOrEmpty(input))
            return (false, null, "Enter a Chrome Web Store URL, 32-character Extension ID, or .user.js URL.");

        if (input.EndsWith(".user.js", StringComparison.OrdinalIgnoreCase) ||
            (input.StartsWith("http", StringComparison.OrdinalIgnoreCase) && input.EndsWith(".js", StringComparison.OrdinalIgnoreCase)))
        {
            try
            {
                string code = await Http.GetStringAsync(input);
                var ext = ParseUserScript(code, Path.GetFileName(new Uri(input).LocalPath));
                return (true, ext, "");
            }
            catch (Exception ex)
            {
                return (false, null, ex.Message);
            }
        }

        string? chromeId = ExtractChromeExtensionId(input);
        if (chromeId == null)
            return (false, null, "Could not find a valid 32-character Chrome Extension ID in the input.");

        try
        {
            string crxUrl = $"https://clients2.google.com/service/update2/crx?response=redirect&prodversion=126.0.0.0&acceptformat=crx2,crx3&x=id%3D{chromeId}%26uc";
            byte[] crxBytes = await Http.GetByteArrayAsync(crxUrl);
            int zipOffset = FindZipHeaderOffset(crxBytes);
            if (zipOffset >= 0)
            {
                using var ms = new MemoryStream(crxBytes, zipOffset, crxBytes.Length - zipOffset);
                var ext = ParseChromeZipArchive(ms, chromeId + ".crx", "Chrome Web Store", "ext_chrome_" + chromeId[..10]);
                return (true, ext, "");
            }
        }
        catch
        {
            // Fallback to Web Store metadata entry
        }

        string fallback = new(chromeId.Take(10).ToArray());
        return (true, new BrowserExtensionEntry
        {
            Id = "ext_chrome_" + fallback,
            Name = $"Chrome Extension ({chromeId[..8]}...)",
            Version = "1.0.0",
            Description = $"Added from Chrome Web Store ({chromeId}). Note: Chrome extensions requiring native desktop APIs can have custom JS/CSS added via Edit.",
            Category = "Chrome Web Store",
            Enabled = true,
            BuiltIn = false,
            ScriptKey = "custom_inline",
            UrlPattern = "*",
            SourceLabel = "Chrome Web Store"
        }, "");
    }

    public static async Task<(bool Ok, BrowserExtensionEntry? Extension, string Error)> ImportFromLocalFileAsync(string filePath)
    {
        try
        {
            string fileName = Path.GetFileName(filePath);
            byte[] bytes = await File.ReadAllBytesAsync(filePath);
            if (fileName.EndsWith(".js", StringComparison.OrdinalIgnoreCase) ||
                fileName.EndsWith(".user.js", StringComparison.OrdinalIgnoreCase))
            {
                var ext = ParseUserScript(Encoding.UTF8.GetString(bytes), fileName);
                return (true, ext, "");
            }

            int zipOffset = FindZipHeaderOffset(bytes);
            if (zipOffset >= 0)
            {
                using var ms = new MemoryStream(bytes, zipOffset, bytes.Length - zipOffset);
                string source = fileName.EndsWith(".crx", StringComparison.OrdinalIgnoreCase) ? "Chrome .crx Package" : "Chrome .zip Package";
                var ext = ParseChromeZipArchive(ms, fileName, source, "ext_pkg_" + Guid.NewGuid().ToString("N")[..8]);
                return (true, ext, "");
            }

            return (false, null, "Unsupported file format. Please choose a Chrome .zip, .crx, or .user.js file.");
        }
        catch (Exception ex)
        {
            return (false, null, ex.Message);
        }
    }

    private static BrowserExtensionEntry ParseChromeZipArchive(Stream zipStream, string fileName, string sourceLabel, string extId)
    {
        var files = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        using (var archive = new ZipArchive(zipStream, ZipArchiveMode.Read))
        {
            foreach (var entry in archive.Entries)
            {
                if (string.IsNullOrEmpty(entry.Name) || entry.Length > 512_000) continue;
                string lower = entry.FullName.Replace('\\', '/').ToLowerInvariant();
                if (lower == "manifest.json" || lower.EndsWith(".js") || lower.EndsWith(".css"))
                {
                    using var sr = new StreamReader(entry.Open(), Encoding.UTF8);
                    files[entry.FullName.Replace('\\', '/')] = sr.ReadToEnd();
                }
            }
        }

        string name = Path.GetFileNameWithoutExtension(fileName);
        string version = "1.0.0";
        string description = "Imported Chrome Manifest package.";
        var matches = new List<string>();
        var jsBundle = new StringBuilder();
        var cssBundle = new StringBuilder();

        var permissions = new List<string>();
        var hostPermissions = new List<string>();
        string? manifestText = files.FirstOrDefault(kv => kv.Key.Equals("manifest.json", StringComparison.OrdinalIgnoreCase)).Value;
        if (!string.IsNullOrEmpty(manifestText))
        {
            using var doc = JsonDocument.Parse(manifestText);
            var root = doc.RootElement;
            if (root.TryGetProperty("name", out var nEl))
            {
                string rawName = nEl.GetString() ?? "";
                if (!string.IsNullOrWhiteSpace(rawName) && !rawName.StartsWith("__MSG_")) name = rawName;
            }
            if (root.TryGetProperty("version", out var vEl)) version = vEl.GetString() ?? version;
            if (root.TryGetProperty("description", out var dEl))
            {
                string rawDesc = dEl.GetString() ?? "";
                if (!string.IsNullOrWhiteSpace(rawDesc) && !rawDesc.StartsWith("__MSG_")) description = rawDesc;
            }
            ExtractManifestPermissions(root, permissions, hostPermissions);
            if (root.TryGetProperty("content_scripts", out var csArr) && csArr.ValueKind == JsonValueKind.Array)
            {
                foreach (var cs in csArr.EnumerateArray())
                {
                    if (cs.TryGetProperty("matches", out var mArr) && mArr.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var m in mArr.EnumerateArray())
                        {
                            string? pat = m.GetString();
                            if (!string.IsNullOrWhiteSpace(pat)) matches.Add(pat);
                        }
                    }
                    if (cs.TryGetProperty("js", out var jsArr) && jsArr.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var j in jsArr.EnumerateArray())
                        {
                            string path = (j.GetString() ?? "").TrimStart('.', '/');
                            string? code = files.FirstOrDefault(kv => kv.Key.TrimStart('.', '/').Equals(path, StringComparison.OrdinalIgnoreCase)).Value;
                            if (!string.IsNullOrEmpty(code)) jsBundle.AppendLine(code);
                        }
                    }
                    if (cs.TryGetProperty("css", out var cssArr) && cssArr.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var c in cssArr.EnumerateArray())
                        {
                            string path = (c.GetString() ?? "").TrimStart('.', '/');
                            string? css = files.FirstOrDefault(kv => kv.Key.TrimStart('.', '/').Equals(path, StringComparison.OrdinalIgnoreCase)).Value;
                            if (!string.IsNullOrEmpty(css)) cssBundle.AppendLine(css);
                        }
                    }
                }
            }
        }

        string effectivePattern = matches.Count > 0
            ? string.Join(", ", matches.Distinct())
            : (hostPermissions.Count > 0 ? string.Join(", ", hostPermissions.Distinct()) : "*");

        return new BrowserExtensionEntry
        {
            Id = extId,
            Name = name,
            Version = version,
            Description = description,
            Category = "Chrome Extension",
            Enabled = true,
            BuiltIn = false,
            ScriptKey = "custom_inline",
            UrlPattern = effectivePattern,
            CustomJs = jsBundle.ToString(),
            CustomCss = cssBundle.ToString(),
            SourceLabel = sourceLabel,
            Permissions = permissions.Concat(hostPermissions).Distinct(StringComparer.OrdinalIgnoreCase).ToList()
        };
    }

    private static BrowserExtensionEntry ParseUserScript(string scriptText, string fileName)
    {
        string name = Path.GetFileNameWithoutExtension(fileName);
        string version = "1.0.0";
        string description = "Imported Userscript.";
        var matches = new List<string>();
        foreach (string line in scriptText.Split('\n'))
        {
            string t = line.Trim();
            if (t.StartsWith("// @name ")) name = t[9..].Trim();
            else if (t.StartsWith("// @version ")) version = t[12..].Trim();
            else if (t.StartsWith("// @description ")) description = t[16..].Trim();
            else if (t.StartsWith("// @match ")) matches.Add(t[10..].Trim());
            else if (t.StartsWith("// @include ")) matches.Add(t[12..].Trim());
        }
        return new BrowserExtensionEntry
        {
            Id = "ext_us_" + Guid.NewGuid().ToString("N")[..8],
            Name = name,
            Version = version,
            Description = description,
            Category = "Userscript",
            Enabled = true,
            BuiltIn = false,
            ScriptKey = "custom_inline",
            UrlPattern = matches.Count > 0 ? string.Join(", ", matches) : "*",
            CustomJs = scriptText,
            SourceLabel = "Userscript (.user.js)"
        };
    }

    private static string? ExtractChromeExtensionId(string input)
    {
        if (Regex.IsMatch(input, "^[a-p]{32}$")) return input;
        if (input.Contains("chromewebstore.google.com", StringComparison.OrdinalIgnoreCase) ||
            input.Contains("chrome.google.com/webstore", StringComparison.OrdinalIgnoreCase))
        {
            var m = ChromeIdRegex.Match(input);
            if (m.Success) return m.Groups[1].Value;
        }
        var m2 = ChromeIdRegex.Match(input);
        return m2.Success ? m2.Groups[1].Value : null;
    }

    private static int FindZipHeaderOffset(byte[] bytes)
    {
        for (int i = 0; i <= Math.Min(bytes.Length - 4, 262144); i++)
        {
            if (bytes[i] == 0x50 && bytes[i + 1] == 0x4B && bytes[i + 2] == 0x03 && bytes[i + 3] == 0x04)
                return i;
        }
        return -1;
    }

    public sealed class PackExtensionResult
    {
        public bool Success { get; init; }
        public string Error { get; init; } = "";
        public string ExtensionName { get; init; } = "";
        public string Version { get; init; } = "";
        public string ExtensionId { get; init; } = "";
        public string CrxPath { get; init; } = "";
        public string PemPath { get; init; } = "";
        public string ZipPath { get; init; } = "";
        public int FileCount { get; init; }
        public bool ReusedPem { get; init; }
    }

    public static (bool Ok, BrowserExtensionEntry? Extension, string Error) ParseUnpackedFolder(
        string folderPath,
        string? runtimeExtensionId = null,
        string? runtimeName = null)
    {
        try
        {
            if (string.IsNullOrWhiteSpace(folderPath))
                return (false, null, "Select an extension folder containing manifest.json.");

            string fullDir = Path.GetFullPath(folderPath.Trim().TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar));
            if (!Directory.Exists(fullDir))
                return (false, null, "Selected folder does not exist.");

            string manifestPath = Path.Combine(fullDir, "manifest.json");
            if (!File.Exists(manifestPath))
                return (false, null, "Manifest file missing or unreadable (manifest.json not found in selected folder).");

            string manifestText = File.ReadAllText(manifestPath, Encoding.UTF8);
            using var doc = JsonDocument.Parse(manifestText);
            var root = doc.RootElement;
            if (root.ValueKind != JsonValueKind.Object)
                return (false, null, "manifest.json must be a JSON object.");

            var localeMessages = LoadUnpackedLocaleMessages(fullDir, root);
            string dirName = new DirectoryInfo(fullDir).Name;
            string rawName = root.TryGetProperty("name", out var nEl) && nEl.ValueKind == JsonValueKind.String ? nEl.GetString() ?? "" : "";
            string name = ResolveManifestMsg(rawName, localeMessages);
            if (string.IsNullOrWhiteSpace(name))
                name = !string.IsNullOrWhiteSpace(runtimeName) ? runtimeName : dirName;

            string version = root.TryGetProperty("version", out var vEl) && vEl.ValueKind == JsonValueKind.String
                ? (vEl.GetString() ?? "1.0.0")
                : "1.0.0";

            string rawDesc = root.TryGetProperty("description", out var dEl) && dEl.ValueKind == JsonValueKind.String ? dEl.GetString() ?? "" : "";
            string description = ResolveManifestMsg(rawDesc, localeMessages);
            if (string.IsNullOrWhiteSpace(description))
                description = "Unpacked Chrome extension loaded from local folder.";

            int manifestVersion = root.TryGetProperty("manifest_version", out var mvEl) && mvEl.TryGetInt32(out int mvVal) ? mvVal : 3;

            string popupPath = "";
            if (root.TryGetProperty("action", out var actionEl) && actionEl.ValueKind == JsonValueKind.Object &&
                actionEl.TryGetProperty("default_popup", out var dpEl) && dpEl.ValueKind == JsonValueKind.String)
            {
                popupPath = (dpEl.GetString() ?? "").TrimStart('/', '\\');
            }
            else if (root.TryGetProperty("browser_action", out var baEl) && baEl.ValueKind == JsonValueKind.Object &&
                baEl.TryGetProperty("default_popup", out var bdpEl) && bdpEl.ValueKind == JsonValueKind.String)
            {
                popupPath = (bdpEl.GetString() ?? "").TrimStart('/', '\\');
            }

            string optionsPath = "";
            if (root.TryGetProperty("options_ui", out var optUiEl) && optUiEl.ValueKind == JsonValueKind.Object &&
                optUiEl.TryGetProperty("page", out var optPageEl) && optPageEl.ValueKind == JsonValueKind.String)
            {
                optionsPath = (optPageEl.GetString() ?? "").TrimStart('/', '\\');
            }
            else if (root.TryGetProperty("options_page", out var optPgEl) && optPgEl.ValueKind == JsonValueKind.String)
            {
                optionsPath = (optPgEl.GetString() ?? "").TrimStart('/', '\\');
            }

            var matches = new List<string>();
            var jsBundle = new StringBuilder();
            var cssBundle = new StringBuilder();
            if (root.TryGetProperty("content_scripts", out var csArr) && csArr.ValueKind == JsonValueKind.Array)
            {
                foreach (var cs in csArr.EnumerateArray())
                {
                    if (cs.TryGetProperty("matches", out var mArr) && mArr.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var m in mArr.EnumerateArray())
                        {
                            string? pat = m.GetString();
                            if (!string.IsNullOrWhiteSpace(pat)) matches.Add(pat);
                        }
                    }
                    if (cs.TryGetProperty("js", out var jsArr) && jsArr.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var j in jsArr.EnumerateArray())
                        {
                            string rel = (j.GetString() ?? "").TrimStart('.', '/', '\\').Replace('/', Path.DirectorySeparatorChar);
                            string fullFile = Path.Combine(fullDir, rel);
                            if (File.Exists(fullFile) && new FileInfo(fullFile).Length <= 512_000)
                            {
                                jsBundle.AppendLine(File.ReadAllText(fullFile, Encoding.UTF8));
                            }
                        }
                    }
                    if (cs.TryGetProperty("css", out var cssArr) && cssArr.ValueKind == JsonValueKind.Array)
                    {
                        foreach (var c in cssArr.EnumerateArray())
                        {
                            string rel = (c.GetString() ?? "").TrimStart('.', '/', '\\').Replace('/', Path.DirectorySeparatorChar);
                            string fullFile = Path.Combine(fullDir, rel);
                            if (File.Exists(fullFile) && new FileInfo(fullFile).Length <= 512_000)
                            {
                                cssBundle.AppendLine(File.ReadAllText(fullFile, Encoding.UTF8));
                            }
                        }
                    }
                }
            }

            var permissions = new List<string>();
            var hostPermissions = new List<string>();
            ExtractManifestPermissions(root, permissions, hostPermissions);

            string iconPath = ResolveUnpackedIconPath(fullDir, root);
            string folderHash = Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(fullDir.ToLowerInvariant())))[..10].ToLowerInvariant();
            string cleanRuntimeId = (runtimeExtensionId ?? "").Trim();
            string effectivePattern = matches.Count > 0
                ? string.Join(", ", matches.Distinct())
                : (hostPermissions.Count > 0 ? string.Join(", ", hostPermissions.Distinct()) : "*");

            return (true, new BrowserExtensionEntry
            {
                Id = "ext_unpacked_" + folderHash,
                Name = name,
                Version = version,
                Description = description,
                Category = $"Chrome MV{manifestVersion}",
                Enabled = true,
                BuiltIn = false,
                ScriptKey = "custom_inline",
                UrlPattern = effectivePattern,
                CustomJs = jsBundle.ToString(),
                CustomCss = cssBundle.ToString(),
                SourceLabel = !string.IsNullOrEmpty(cleanRuntimeId) ? "Unpacked (Chromium Runtime)" : "Unpacked Folder",
                IsUnpacked = true,
                LocalFolderPath = fullDir,
                RuntimeExtensionId = cleanRuntimeId,
                ManifestVersion = manifestVersion,
                PopupPath = popupPath,
                OptionsPath = optionsPath,
                IconPath = iconPath,
                Permissions = permissions.Concat(hostPermissions).Distinct(StringComparer.OrdinalIgnoreCase).ToList(),
                SiteAccessMode = effectivePattern is "*" or "<all_urls>" or "*://*/*" ? "all" : "specific"
            }, "");
        }
        catch (Exception ex)
        {
            return (false, null, $"Failed to load unpacked extension: {ex.Message}");
        }
    }

    public static async Task<PackExtensionResult> PackExtensionAsync(
        string extensionDir,
        string? privateKeyPemPath = null,
        bool alsoCreateZip = true)
    {
        try
        {
            if (string.IsNullOrWhiteSpace(extensionDir))
                return new PackExtensionResult { Success = false, Error = "Select the extension root directory to pack." };

            string fullDir = Path.GetFullPath(extensionDir.Trim().TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar));
            if (!Directory.Exists(fullDir))
                return new PackExtensionResult { Success = false, Error = "Extension root directory does not exist." };

            string manifestPath = Path.Combine(fullDir, "manifest.json");
            if (!File.Exists(manifestPath))
                return new PackExtensionResult { Success = false, Error = "manifest.json was not found inside the extension root directory." };

            string manifestText = await File.ReadAllTextAsync(manifestPath, Encoding.UTF8);
            string extName = new DirectoryInfo(fullDir).Name;
            string extVersion = "1.0.0";
            using (var doc = JsonDocument.Parse(manifestText))
            {
                var root = doc.RootElement;
                var locales = LoadUnpackedLocaleMessages(fullDir, root);
                if (root.TryGetProperty("name", out var nEl) && nEl.ValueKind == JsonValueKind.String)
                {
                    string resolved = ResolveManifestMsg(nEl.GetString() ?? "", locales);
                    if (!string.IsNullOrWhiteSpace(resolved)) extName = resolved;
                }
                if (root.TryGetProperty("version", out var vEl) && vEl.ValueKind == JsonValueKind.String && !string.IsNullOrWhiteSpace(vEl.GetString()))
                {
                    extVersion = vEl.GetString()!;
                }
            }

            string dirName = new DirectoryInfo(fullDir).Name;
            string parentDir = Directory.GetParent(fullDir)?.FullName ?? fullDir;
            string baseOut = Path.Combine(parentDir, dirName);
            string crxPath = baseOut + ".crx";
            string zipPath = alsoCreateZip ? (baseOut + ".zip") : "";
            string pemPath = string.IsNullOrWhiteSpace(privateKeyPemPath)
                ? (baseOut + ".pem")
                : Path.GetFullPath(privateKeyPemPath.Trim());

            using RSA rsa = RSA.Create(2048);
            bool reusedPem = false;
            if (!string.IsNullOrWhiteSpace(privateKeyPemPath))
            {
                if (!File.Exists(pemPath))
                    return new PackExtensionResult { Success = false, Error = "Specified private key (.pem) file was not found." };
                string pemContent = await File.ReadAllTextAsync(pemPath, Encoding.UTF8);
                rsa.ImportFromPem(pemContent);
                reusedPem = true;
            }
            else if (File.Exists(pemPath))
            {
                string existingPem = await File.ReadAllTextAsync(pemPath, Encoding.UTF8);
                rsa.ImportFromPem(existingPem);
                reusedPem = true;
            }
            else
            {
                string generatedPem = rsa.ExportPkcs8PrivateKeyPem();
                await File.WriteAllTextAsync(pemPath, generatedPem, Encoding.ASCII);
            }

            byte[] zipBytes;
            int fileCount = 0;
            using (var zipMs = new MemoryStream())
            {
                using (var archive = new ZipArchive(zipMs, ZipArchiveMode.Create, leaveOpen: true))
                {
                    foreach (string file in Directory.EnumerateFiles(fullDir, "*", SearchOption.AllDirectories))
                    {
                        string fileFull = Path.GetFullPath(file);
                        if (string.Equals(fileFull, crxPath, StringComparison.OrdinalIgnoreCase) ||
                            string.Equals(fileFull, pemPath, StringComparison.OrdinalIgnoreCase) ||
                            (!string.IsNullOrEmpty(zipPath) && string.Equals(fileFull, zipPath, StringComparison.OrdinalIgnoreCase)))
                        {
                            continue;
                        }
                        string rel = Path.GetRelativePath(fullDir, fileFull).Replace('\\', '/');
                        if (rel.StartsWith(".git/", StringComparison.OrdinalIgnoreCase) ||
                            rel.StartsWith(".vs/", StringComparison.OrdinalIgnoreCase) ||
                            rel.StartsWith(".vscode/", StringComparison.OrdinalIgnoreCase) ||
                            rel.Equals(".DS_Store", StringComparison.OrdinalIgnoreCase) ||
                            rel.EndsWith("/.DS_Store", StringComparison.OrdinalIgnoreCase) ||
                            rel.Equals("Thumbs.db", StringComparison.OrdinalIgnoreCase) ||
                            rel.EndsWith("/Thumbs.db", StringComparison.OrdinalIgnoreCase))
                        {
                            continue;
                        }
                        archive.CreateEntryFromFile(fileFull, rel, CompressionLevel.Optimal);
                        fileCount++;
                    }
                }
                zipBytes = zipMs.ToArray();
            }

            if (fileCount == 0)
                return new PackExtensionResult { Success = false, Error = "No extension files found to pack." };

            byte[] spkiBytes = rsa.ExportSubjectPublicKeyInfo();
            byte[] crxIdBytes = SHA256.HashData(spkiBytes)[..16];
            string extensionId = FormatChromeExtensionId(crxIdBytes);

            byte[] signedDataBytes = EncodeProtoBytesField(1, crxIdBytes);
            byte[] prefix = Encoding.ASCII.GetBytes("CRX3 SignedData\0");
            byte[] signedDataLenLe = new byte[4];
            BinaryPrimitives.WriteUInt32LittleEndian(signedDataLenLe, (uint)signedDataBytes.Length);

            byte[] toSign = new byte[prefix.Length + signedDataLenLe.Length + signedDataBytes.Length + zipBytes.Length];
            int offset = 0;
            Buffer.BlockCopy(prefix, 0, toSign, offset, prefix.Length); offset += prefix.Length;
            Buffer.BlockCopy(signedDataLenLe, 0, toSign, offset, signedDataLenLe.Length); offset += signedDataLenLe.Length;
            Buffer.BlockCopy(signedDataBytes, 0, toSign, offset, signedDataBytes.Length); offset += signedDataBytes.Length;
            Buffer.BlockCopy(zipBytes, 0, toSign, offset, zipBytes.Length);

            byte[] signature = rsa.SignData(toSign, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
            byte[] proofBytes = ConcatBytes(
                EncodeProtoBytesField(1, spkiBytes),
                EncodeProtoBytesField(2, signature));
            byte[] headerBytes = ConcatBytes(
                EncodeProtoBytesField(2, proofBytes),
                EncodeProtoBytesField(10000, signedDataBytes));

            using (var fs = new FileStream(crxPath, FileMode.Create, FileAccess.Write, FileShare.None))
            {
                await fs.WriteAsync(Encoding.ASCII.GetBytes("Cr24"));
                byte[] meta = new byte[8];
                BinaryPrimitives.WriteUInt32LittleEndian(meta.AsSpan(0, 4), 3u);
                BinaryPrimitives.WriteUInt32LittleEndian(meta.AsSpan(4, 4), (uint)headerBytes.Length);
                await fs.WriteAsync(meta);
                await fs.WriteAsync(headerBytes);
                await fs.WriteAsync(zipBytes);
            }

            if (alsoCreateZip && !string.IsNullOrEmpty(zipPath))
            {
                await File.WriteAllBytesAsync(zipPath, zipBytes);
            }

            return new PackExtensionResult
            {
                Success = true,
                ExtensionName = extName,
                Version = extVersion,
                ExtensionId = extensionId,
                CrxPath = crxPath,
                PemPath = pemPath,
                ZipPath = zipPath,
                FileCount = fileCount,
                ReusedPem = reusedPem
            };
        }
        catch (Exception ex)
        {
            return new PackExtensionResult { Success = false, Error = $"Pack failed: {ex.Message}" };
        }
    }

    private static Dictionary<string, string> LoadUnpackedLocaleMessages(string folderPath, JsonElement manifestRoot)
    {
        var map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        try
        {
            string defaultLocale = manifestRoot.TryGetProperty("default_locale", out var dlEl) && dlEl.ValueKind == JsonValueKind.String
                ? (dlEl.GetString() ?? "en")
                : "en";
            string[] candidates =
            {
                Path.Combine(folderPath, "_locales", defaultLocale, "messages.json"),
                Path.Combine(folderPath, "_locales", "en", "messages.json"),
                Path.Combine(folderPath, "_locales", "en_US", "messages.json")
            };
            string? msgPath = candidates.FirstOrDefault(File.Exists);
            if (msgPath == null) return map;
            using var doc = JsonDocument.Parse(File.ReadAllText(msgPath, Encoding.UTF8));
            if (doc.RootElement.ValueKind != JsonValueKind.Object) return map;
            foreach (var prop in doc.RootElement.EnumerateObject())
            {
                if (prop.Value.ValueKind == JsonValueKind.Object &&
                    prop.Value.TryGetProperty("message", out var mEl) &&
                    mEl.ValueKind == JsonValueKind.String)
                {
                    map[prop.Name] = mEl.GetString() ?? "";
                }
            }
        }
        catch
        {
            // Ignore malformed locale messages cleanly
        }
        return map;
    }

    private static string ResolveManifestMsg(string value, Dictionary<string, string> messages)
    {
        if (string.IsNullOrWhiteSpace(value)) return "";
        if (value.StartsWith("__MSG_", StringComparison.Ordinal) && value.EndsWith("__", StringComparison.Ordinal) && value.Length > 8)
        {
            string key = value[6..^2];
            if (messages.TryGetValue(key, out string? localized) && !string.IsNullOrWhiteSpace(localized))
            {
                return localized;
            }
            return "";
        }
        return value;
    }

    private static string ResolveUnpackedIconPath(string fullDir, JsonElement root)
    {
        static string? PickFromIconElement(string dir, JsonElement el)
        {
            if (el.ValueKind == JsonValueKind.String)
            {
                string rel = (el.GetString() ?? "").TrimStart('.', '/', '\\').Replace('/', Path.DirectorySeparatorChar);
                if (!string.IsNullOrEmpty(rel))
                {
                    string candidate = Path.Combine(dir, rel);
                    if (File.Exists(candidate) && IsSupportedBitmapExt(candidate)) return candidate;
                }
            }
            else if (el.ValueKind == JsonValueKind.Object)
            {
                foreach (string sizeKey in new[] { "48", "32", "64", "128", "24", "16" })
                {
                    if (el.TryGetProperty(sizeKey, out var szEl) && szEl.ValueKind == JsonValueKind.String)
                    {
                        string rel = (szEl.GetString() ?? "").TrimStart('.', '/', '\\').Replace('/', Path.DirectorySeparatorChar);
                        if (!string.IsNullOrEmpty(rel))
                        {
                            string candidate = Path.Combine(dir, rel);
                            if (File.Exists(candidate) && IsSupportedBitmapExt(candidate)) return candidate;
                        }
                    }
                }
                foreach (var prop in el.EnumerateObject())
                {
                    if (prop.Value.ValueKind == JsonValueKind.String)
                    {
                        string rel = (prop.Value.GetString() ?? "").TrimStart('.', '/', '\\').Replace('/', Path.DirectorySeparatorChar);
                        if (!string.IsNullOrEmpty(rel))
                        {
                            string candidate = Path.Combine(dir, rel);
                            if (File.Exists(candidate) && IsSupportedBitmapExt(candidate)) return candidate;
                        }
                    }
                }
            }
            return null;
        }

        static bool IsSupportedBitmapExt(string path)
        {
            string ext = Path.GetExtension(path).ToLowerInvariant();
            return ext is ".png" or ".jpg" or ".jpeg" or ".ico" or ".bmp" or ".gif";
        }

        if (root.TryGetProperty("icons", out var iconsEl))
        {
            string? found = PickFromIconElement(fullDir, iconsEl);
            if (!string.IsNullOrEmpty(found)) return found;
        }
        if (root.TryGetProperty("action", out var actEl) && actEl.ValueKind == JsonValueKind.Object &&
            actEl.TryGetProperty("default_icon", out var actIconEl))
        {
            string? found = PickFromIconElement(fullDir, actIconEl);
            if (!string.IsNullOrEmpty(found)) return found;
        }
        if (root.TryGetProperty("browser_action", out var baEl) && baEl.ValueKind == JsonValueKind.Object &&
            baEl.TryGetProperty("default_icon", out var baIconEl))
        {
            string? found = PickFromIconElement(fullDir, baIconEl);
            if (!string.IsNullOrEmpty(found)) return found;
        }
        return "";
    }

    private static string FormatChromeExtensionId(byte[] crxId16)
    {
        Span<char> chars = stackalloc char[32];
        for (int i = 0; i < 16; i++)
        {
            byte b = crxId16[i];
            chars[i * 2] = (char)('a' + ((b >> 4) & 0x0F));
            chars[i * 2 + 1] = (char)('a' + (b & 0x0F));
        }
        return new string(chars);
    }

    private static byte[] EncodeProtoBytesField(int fieldNumber, byte[] payload)
    {
        using var ms = new MemoryStream();
        WriteProtoVarint(ms, ((ulong)fieldNumber << 3) | 2UL);
        WriteProtoVarint(ms, (ulong)payload.Length);
        ms.Write(payload, 0, payload.Length);
        return ms.ToArray();
    }

    private static void WriteProtoVarint(Stream stream, ulong value)
    {
        while (value >= 0x80)
        {
            stream.WriteByte((byte)((value & 0x7F) | 0x80));
            value >>= 7;
        }
        stream.WriteByte((byte)value);
    }

    private static byte[] ConcatBytes(byte[] first, byte[] second)
    {
        byte[] result = new byte[first.Length + second.Length];
        Buffer.BlockCopy(first, 0, result, 0, first.Length);
        Buffer.BlockCopy(second, 0, result, first.Length, second.Length);
        return result;
    }

    private const string YouTubeAdSkipScript = @"(function(){
        if (window.__veltoYtBlock) return; window.__veltoYtBlock = true;
        setInterval(function(){
            var skip = document.querySelector('.ytp-ad-skip-button, .ytp-skip-ad-button, .ytp-ad-skip-button-modern');
            if (skip) skip.click();
            var adShowing = document.querySelector('.ad-showing video');
            if (adShowing && isFinite(adShowing.duration) && adShowing.duration > 0) {
                adShowing.muted = true;
                adShowing.currentTime = adShowing.duration;
            }
        }, 400);
    })();";

    private const string DarkReaderScript = @"(function(){
        var id = 'velto-dark-reader-style';
        if (!document.getElementById(id)) {
            var s = document.createElement('style'); s.id = id;
            s.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background:#0f172a !important; } img,video,canvas,svg { filter: invert(1) hue-rotate(180deg) !important; }';
            (document.head || document.documentElement).appendChild(s);
        }
    })();";

    private const string CookieHiderScript = @"(function(){
        var id = 'velto-cookie-hider-style';
        if (!document.getElementById(id)) {
            var s = document.createElement('style'); s.id = id;
            s.textContent = '[id*=""cookie"" i],[class*=""cookie"" i],[id*=""consent"" i],[class*=""consent"" i],.fc-consent-root,#onetrust-banner-sdk { display:none !important; }';
            (document.head || document.documentElement).appendChild(s);
        }
    })();";

    private const string VideoBoostScript = @"(function(){
        if (document.getElementById('velto-vid-boost')) return;
        var v = document.querySelectorAll('video'); if (!v.length) return;
        var bar = document.createElement('div'); bar.id = 'velto-vid-boost';
        bar.style.cssText = 'position:fixed;bottom:14px;right:14px;z-index:2147483647;background:rgba(15,23,42,.88);color:#fff;padding:6px 10px;border-radius:16px;display:flex;gap:6px;font:12px sans-serif;';
        [1, 1.5, 2].forEach(function(r){
            var b = document.createElement('button'); b.textContent = r + 'x';
            b.style.cssText = 'background:#2563eb;color:#fff;border:none;border-radius:10px;padding:3px 8px;cursor:pointer;';
            b.onclick = function(){ document.querySelectorAll('video').forEach(function(x){ x.playbackRate = r; }); };
            bar.appendChild(b);
        });
        document.body.appendChild(bar);
    })();";

    public const string FakeFillCoreScript = @"(function(){
        function isVis(el) {
            if (!el || el.disabled || el.readOnly) return false;
            var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            return (el.offsetParent !== null || (r && r.width > 0 && r.height > 0)) && getComputedStyle(el).visibility !== 'hidden' && getComputedStyle(el).display !== 'none';
        }
        function setNative(el, val) {
            try { el.focus({ preventScroll: true }); } catch (_) { try { el.focus(); } catch (__) {} }
            var win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            var tag = el.tagName === 'TEXTAREA' ? 'HTMLTextAreaElement' : (el.tagName === 'SELECT' ? 'HTMLSelectElement' : 'HTMLInputElement');
            var proto = (win[tag] && win[tag].prototype) || win.HTMLInputElement.prototype;
            var desc = Object.getOwnPropertyDescriptor(proto, 'value');
            var prev = el.value;
            if (desc && desc.set) desc.set.call(el, val); else el.value = val;
            try { if (el._valueTracker && typeof el._valueTracker.setValue === 'function') el._valueTracker.setValue(prev); } catch (_) {}
            try { el.dispatchEvent(new InputEvent('input', { bubbles: true, cancelable: true, inputType: 'insertText', data: String(val) })); }
            catch (_) { el.dispatchEvent(new Event('input', { bubbles: true })); }
            el.dispatchEvent(new Event('change', { bubbles: true }));
            el.dispatchEvent(new Event('blur', { bubbles: true }));
        }
        function collectRoots(doc) {
            var roots = [doc], q = [doc];
            while (q.length > 0) {
                var cur = q.shift();
                var all = cur.querySelectorAll ? cur.querySelectorAll('*') : [];
                for (var i = 0; i < all.length; i++) {
                    if (all[i].shadowRoot) { roots.push(all[i].shadowRoot); q.push(all[i].shadowRoot); }
                    if (all[i].tagName === 'IFRAME') {
                        try { if (all[i].contentDocument) { roots.push(all[i].contentDocument); q.push(all[i].contentDocument); } } catch (_) {}
                    }
                }
            }
            return roots;
        }
        function hintFor(el) {
            var lbl = '';
            try {
                if (el.labels && el.labels.length) lbl = Array.prototype.map.call(el.labels, function(l){ return l.textContent || ''; }).join(' ');
            } catch (_) {}
            return ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('autocomplete') || '') + ' ' + lbl).toLowerCase();
        }
        var seed = Math.floor(100 + Math.random() * 899);
        var firstNames = ['Alex', 'Jordan', 'Taylor', 'Ahsan', 'Morgan', 'Sam'];
        var lastNames = ['Carter', 'Khan', 'Bennett', 'Parker', 'Hayes', 'Reed'];
        var fn = firstNames[seed % firstNames.length];
        var ln = lastNames[(seed + 2) % lastNames.length];
        var fullName = fn + ' ' + ln;
        var userHandle = (fn + '.' + ln + seed).toLowerCase();
        var demoEmail = userHandle + '@example.com';
        var demoPw = 'VeltoDemo!' + seed + '#9';
        var filledCount = 0;
        var roots = collectRoots(document);
        var radioGroups = {};
        for (var r = 0; r < roots.length; r++) {
            var controls = roots[r].querySelectorAll ? roots[r].querySelectorAll('input, textarea, select') : [];
            for (var i = 0; i < controls.length; i++) {
                var el = controls[i];
                if (!isVis(el)) continue;
                var tag = el.tagName;
                if (tag === 'SELECT') {
                    var picked = -1;
                    for (var oi = 0; oi < el.options.length; oi++) {
                        if (!el.options[oi].disabled && el.options[oi].value !== '') { picked = oi; break; }
                    }
                    if (picked >= 0) {
                        el.selectedIndex = picked;
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                        filledCount++;
                    }
                    continue;
                }
                var t = (el.type || (tag === 'TEXTAREA' ? 'textarea' : 'text')).toLowerCase();
                if (t === 'hidden' || t === 'submit' || t === 'button' || t === 'reset' || t === 'image' || t === 'file') continue;
                if (t === 'search' || el.getAttribute('role') === 'searchbox') continue;
                var h = hintFor(el);
                if (t === 'checkbox') {
                    if (!el.checked && (/agree|terms|consent|accept|privacy|confirm/.test(h) || el.required)) { el.click(); filledCount++; }
                    continue;
                }
                if (t === 'radio') {
                    var rg = el.name || ('__rg_' + r + '_' + i);
                    if (!radioGroups[rg]) { radioGroups[rg] = true; if (!el.checked) el.click(); filledCount++; }
                    continue;
                }
                var val = '';
                if (t === 'password') val = demoPw;
                else if (t === 'email' || (/e-?mail/.test(h) && !/user/.test(h))) val = demoEmail;
                else if (/user|username|login|handle|account/.test(h)) val = /email/.test(h) ? demoEmail : userHandle;
                else if (t === 'tel' || /phone|mobile|whatsapp|cell|contact/.test(h)) val = '+1 555 014 ' + (1000 + seed);
                else if (/first.?name|given.?name|fname/.test(h)) val = fn;
                else if (/last.?name|family.?name|surname|lname/.test(h)) val = ln;
                else if (/full.?name|your.?name|\bname\b/.test(h)) val = fullName;
                else if (/company|org|business|school|academy/.test(h)) val = 'Velto Studio Labs';
                else if (t === 'url' || /website|url|domain|site|link/.test(h)) val = 'https://demo.velto.example.com';
                else if (/street|address|addr/.test(h)) val = seed + ' Aurora Avenue, Suite 4B';
                else if (/city|town/.test(h)) val = 'London';
                else if (/state|province|region|county/.test(h)) val = 'Greater London';
                else if (/zip|postal|postcode/.test(h)) val = 'SW1A 1AA';
                else if (/country/.test(h)) val = 'United Kingdom';
                else if (t === 'date') val = '1998-06-15';
                else if (t === 'time') val = '10:30';
                else if (t === 'number' || /age|qty|quantity|amount|price|year/.test(h)) {
                    var minV = Number(el.min), maxV = Number(el.max);
                    var num = /year/.test(h) ? 2026 : (/age/.test(h) ? 26 : 12);
                    if (!isNaN(minV) && el.min !== '') num = Math.max(num, minV);
                    if (!isNaN(maxV) && el.max !== '') num = Math.min(num, maxV);
                    val = String(num);
                } else if (tag === 'TEXTAREA' || /bio|message|comment|desc|about|notes/.test(h)) {
                    val = 'Sample demo inquiry generated by Velto Fake Fill for quick form testing.';
                } else {
                    val = 'Demo ' + fn + ' ' + seed;
                }
                setNative(el, val);
                filledCount++;
            }
        }
        return filledCount;
    })();";

    public static string BuildFakeFillRunScript() => FakeFillCoreScript;

    private static readonly string FakeFillAutoHookScript = $@"(function(){{
        if (window.__veltoFakeFillReady) return;
        window.__veltoFakeFillReady = true;
        window.__veltoRunFakeFill = function() {{
            var count = {FakeFillCoreScript};
            var badge = document.getElementById('velto-fake-fill-pill-btn');
            if (badge) {{
                badge.textContent = 'Filled ' + count + ' fields';
                setTimeout(function(){{ badge.textContent = '⚡ Fake Fill'; }}, 1800);
            }}
            return count;
        }};
        document.addEventListener('keydown', function(e) {{
            if (e.altKey && e.shiftKey && (e.key === 'F' || e.key === 'f')) {{
                e.preventDefault();
                window.__veltoRunFakeFill();
            }}
        }}, true);
        function showQuickPill() {{
            if (document.getElementById('velto-fake-fill-pill')) return;
            var inputs = document.querySelectorAll('form input, input[type=""email""], input[type=""password""], input[type=""text""], textarea, select');
            var vis = 0;
            for (var i = 0; i < inputs.length; i++) {{
                var t = (inputs[i].type || 'text').toLowerCase();
                if (t === 'hidden' || t === 'submit' || t === 'button' || t === 'search') continue;
                var r = inputs[i].getBoundingClientRect ? inputs[i].getBoundingClientRect() : null;
                if (r && r.width > 0 && r.height > 0) vis++;
                if (vis >= 2) break;
            }}
            if (vis < 2) return;
            var host = document.createElement('div');
            host.id = 'velto-fake-fill-pill';
            host.style.cssText = 'position:fixed;right:16px;bottom:16px;z-index:2147483645;display:flex;align-items:center;gap:6px;background:rgba(15,23,42,.92);color:#f8fafc;border:1px solid rgba(56,189,248,.48);border-radius:999px;padding:6px 12px;font:600 12px Segoe UI,sans-serif;box-shadow:0 10px 28px rgba(0,0,0,.38);backdrop-filter:blur(8px);';
            var btn = document.createElement('button');
            btn.id = 'velto-fake-fill-pill-btn';
            btn.type = 'button';
            btn.textContent = '⚡ Fake Fill';
            btn.title = 'Fill all visible form fields with demo data (Alt+Shift+F)';
            btn.style.cssText = 'background:transparent;border:none;color:#38bdf8;font:700 12px Segoe UI,sans-serif;cursor:pointer;padding:0;';
            btn.onclick = function() {{ window.__veltoRunFakeFill(); }};
            var x = document.createElement('button');
            x.type = 'button';
            x.textContent = '✕';
            x.style.cssText = 'background:transparent;border:none;color:#94a3b8;font:600 11px Segoe UI,sans-serif;cursor:pointer;padding:0 2px;';
            x.onclick = function() {{ host.remove(); }};
            host.appendChild(btn);
            host.appendChild(x);
            (document.body || document.documentElement).appendChild(host);
        }}
        setTimeout(showQuickPill, 500);
    }})();";

    private static readonly ConcurrentDictionary<string, string> IconDataUriCache = new(StringComparer.OrdinalIgnoreCase);

    private static void ExtractManifestPermissions(JsonElement root, List<string> permissions, List<string> hostPermissions)
    {
        static void ReadStrArray(JsonElement obj, string prop, List<string> target, List<string>? hostFallback = null)
        {
            if (!obj.TryGetProperty(prop, out var arr) || arr.ValueKind != JsonValueKind.Array) return;
            foreach (var item in arr.EnumerateArray())
            {
                if (item.ValueKind != JsonValueKind.String) continue;
                string val = (item.GetString() ?? "").Trim();
                if (string.IsNullOrEmpty(val)) continue;
                if (hostFallback != null && (val.Contains("://") || val == "<all_urls>"))
                {
                    hostFallback.Add(val);
                }
                else
                {
                    target.Add(val);
                }
            }
        }

        ReadStrArray(root, "permissions", permissions, hostPermissions);
        ReadStrArray(root, "optional_permissions", permissions, hostPermissions);
        ReadStrArray(root, "host_permissions", hostPermissions);
    }

    public static string ResolveExtensionIconDataUri(string? iconPath)
    {
        if (string.IsNullOrWhiteSpace(iconPath)) return "";
        if (IconDataUriCache.TryGetValue(iconPath, out string? cached)) return cached;
        try
        {
            if (!File.Exists(iconPath)) return "";
            var info = new FileInfo(iconPath);
            if (info.Length <= 0 || info.Length > 262_144) return "";
            string mime = Path.GetExtension(iconPath).ToLowerInvariant() switch
            {
                ".png" => "image/png",
                ".jpg" or ".jpeg" => "image/jpeg",
                ".ico" => "image/x-icon",
                ".gif" => "image/gif",
                ".bmp" => "image/bmp",
                ".svg" => "image/svg+xml",
                _ => ""
            };
            if (string.IsNullOrEmpty(mime)) return "";
            string uri = $"data:{mime};base64,{Convert.ToBase64String(File.ReadAllBytes(iconPath))}";
            if (IconDataUriCache.Count < 128)
            {
                IconDataUriCache[iconPath] = uri;
            }
            return uri;
        }
        catch
        {
            return "";
        }
    }

    public static async Task<List<string>> FetchSearchSuggestionsAsync(
        string query,
        SearchEngineKind engine,
        CancellationToken ct = default)
    {
        var results = new List<string>();
        string clean = (query ?? "").Trim();
        if (clean.Length < 2 || clean.Contains("://", StringComparison.Ordinal)) return results;

        string encoded = Uri.EscapeDataString(clean);
        string endpoint = engine switch
        {
            SearchEngineKind.DuckDuckGo => $"https://duckduckgo.com/ac/?q={encoded}&type=list",
            SearchEngineKind.Bing => $"https://api.bing.com/osjson.aspx?query={encoded}",
            SearchEngineKind.Brave => $"https://search.brave.com/api/suggest?q={encoded}",
            SearchEngineKind.YouTube => $"https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q={encoded}",
            _ => $"https://suggestqueries.google.com/complete/search?client=firefox&q={encoded}"
        };

        try
        {
            using var linked = CancellationTokenSource.CreateLinkedTokenSource(ct);
            linked.CancelAfter(TimeSpan.FromMilliseconds(2200));
            using var req = new HttpRequestMessage(HttpMethod.Get, endpoint);
            req.Headers.TryAddWithoutValidation("Accept", "application/json");
            using var resp = await Http.SendAsync(req, linked.Token);
            if (!resp.IsSuccessStatusCode) return results;

            string body = await resp.Content.ReadAsStringAsync(linked.Token);
            using var doc = JsonDocument.Parse(body);
            if (doc.RootElement.ValueKind == JsonValueKind.Array && doc.RootElement.GetArrayLength() >= 2)
            {
                var arr = doc.RootElement[1];
                if (arr.ValueKind == JsonValueKind.Array)
                {
                    foreach (var item in arr.EnumerateArray())
                    {
                        if (item.ValueKind == JsonValueKind.String)
                        {
                            string s = (item.GetString() ?? "").Trim();
                            if (!string.IsNullOrEmpty(s) && !results.Contains(s, StringComparer.OrdinalIgnoreCase))
                            {
                                results.Add(s);
                                if (results.Count >= 7) break;
                            }
                        }
                    }
                }
            }
        }
        catch
        {
            // Ignore transient offline or cancelled suggest calls
        }
        return results;
    }

    public static string BuildReaderModeToggleScript() => @"(function(){
        var existing = document.getElementById('velto-reader-overlay');
        if (existing) { existing.remove(); document.documentElement.style.overflow = ''; return 'off'; }
        var title = (document.querySelector('h1') && document.querySelector('h1').innerText) || document.title || location.hostname;
        var root = document.querySelector('article, main, [role=""main""], .post-content, .article-content') || document.body;
        var clone = root ? root.cloneNode(true) : document.createElement('div');
        clone.querySelectorAll('script,style,nav,aside,header,footer,iframe,form,button').forEach(function(n){ n.remove(); });
        var paras = Array.from(clone.querySelectorAll('p, h2, h3, li, blockquote')).map(function(el){
            var t = (el.innerText || '').trim();
            if (t.length < 24 && el.tagName === 'P') return '';
            var tag = el.tagName.toLowerCase();
            return '<' + tag + '>' + t.replace(/[&<>]/g, function(c){ return {'&':'&amp;','<':'&lt;','>':'&gt;'}[c]; }) + '</' + tag + '>';
        }).filter(Boolean).join('');
        var ov = document.createElement('div');
        ov.id = 'velto-reader-overlay';
        ov.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#0f172a;color:#e2e8f0;overflow-y:auto;padding:42px 24px;font-family:Georgia,Segoe UI,serif;';
        var box = document.createElement('div');
        box.style.cssText = 'max-width:740px;margin:0 auto;line-height:1.78;font-size:18px;';
        var top = document.createElement('div');
        top.style.cssText = 'display:flex;justify-content:space-between;align-items:center;margin-bottom:24px;font-family:Segoe UI,sans-serif;font-size:13px;color:#94a3b8;';
        top.innerHTML = '<span>Velto Reader Mode · ' + location.hostname + '</span>';
        var closeBtn = document.createElement('button');
        closeBtn.textContent = '✕ Exit Reader';
        closeBtn.style.cssText = 'background:#2563eb;color:#fff;border:none;border-radius:999px;padding:7px 14px;font-weight:700;cursor:pointer;';
        closeBtn.onclick = function(){ ov.remove(); document.documentElement.style.overflow = ''; };
        top.appendChild(closeBtn);
        var h1 = document.createElement('h1');
        h1.textContent = title;
        h1.style.cssText = 'font-size:32px;line-height:1.25;margin:0 0 22px;color:#f8fafc;font-family:Segoe UI,sans-serif;';
        var body = document.createElement('div');
        body.innerHTML = paras || ('<p>' + ((clone.innerText || '').slice(0, 12000).replace(/\n+/g, '</p><p>')) + '</p>');
        box.appendChild(top); box.appendChild(h1); box.appendChild(body);
        ov.appendChild(box);
        document.documentElement.style.overflow = 'hidden';
        document.body.appendChild(ov);
        return 'on';
    })();";

    public static string BuildPiPToggleScript() => @"(async function(){
        try {
            if (document.pictureInPictureElement) {
                await document.exitPictureInPicture();
                return 'exited';
            }
            var vids = Array.from(document.querySelectorAll('video')).filter(function(v){ return v.readyState > 0 && !v.disablePictureInPicture; });
            var playing = vids.find(function(v){ return !v.paused; }) || vids[0];
            if (!playing) return 'none';
            await playing.requestPictureInPicture();
            return 'entered';
        } catch(e) { return 'err:' + (e && e.message ? e.message : e); }
    })();";
}
