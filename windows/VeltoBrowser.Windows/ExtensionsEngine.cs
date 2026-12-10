using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net.Http;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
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

    public static List<string> BuildInjectionScripts(string pageUrl, List<BrowserExtensionEntry> extensions)
    {
        var scripts = new List<string>();
        foreach (var ext in extensions)
        {
            if (!ext.Enabled) continue;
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
            }

            if (!ext.BuiltIn && MatchesUrlPattern(pageUrl, ext.UrlPattern))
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
            UrlPattern = matches.Count > 0 ? string.Join(", ", matches.Distinct()) : "*",
            CustomJs = jsBundle.ToString(),
            CustomCss = cssBundle.ToString(),
            SourceLabel = sourceLabel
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
        for (int i = 0; i <= Math.Min(bytes.Length - 4, 65536); i++)
        {
            if (bytes[i] == 0x50 && bytes[i + 1] == 0x4B && bytes[i + 2] == 0x03 && bytes[i + 3] == 0x04)
                return i;
        }
        return -1;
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
}
