using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;

namespace VeltoBrowser.Windows;

public enum SearchEngineKind
{
    Google,
    DuckDuckGo,
    Brave,
    Bing,
    YouTube,
    Perplexity,
    Custom
}

public sealed class BrowserSettingsData
{
    public bool DarkMode { get; set; } = true;
    public string ThemeId { get; set; } = "aurora";
    public string UiLayoutId { get; set; } = "glass"; // glass, zen, cockpit, classic
    public string CustomWallpaperFile { get; set; } = "";
    public int WallpaperBlurPx { get; set; } = 0;
    public int WallpaperDimPercent { get; set; } = 32;
    public string AccentPreset { get; set; } = "auto";
    public bool SidebarExpanded { get; set; } = false;
    public bool ShowBookmarksBar { get; set; } = true;
    public bool AdBlockerEnabled { get; set; } = true;
    public bool YouTubeAdBlockEnabled { get; set; } = true;
    public bool HttpsOnlyEnabled { get; set; } = true;
    public int ZoomPercent { get; set; } = 100;
    public SearchEngineKind SearchEngine { get; set; } = SearchEngineKind.Google;
    public string CustomProxyAddress { get; set; } = "";
    public bool ExtensionDeveloperMode { get; set; } = true;

    // Chrome-parity browser settings
    public bool SearchSuggestionsEnabled { get; set; } = true;
    public string CustomSearchUrlTemplate { get; set; } = "";
    public string StartupBehavior { get; set; } = "continue"; // newtab, continue, specific
    public string StartupUrl { get; set; } = "velto://start";
    public bool ShowHomeButton { get; set; } = true;
    public string HomepageUrl { get; set; } = "velto://start";
    public bool AskDownloadLocation { get; set; } = false;
    public bool SendDoNotTrack { get; set; } = false;
    public bool BlockThirdPartyCookies { get; set; } = false;
    public bool SafeBrowsingEnabled { get; set; } = true;

    public void CopyFrom(BrowserSettingsData src)
    {
        if (src == null) return;
        DarkMode = src.DarkMode;
        ThemeId = src.ThemeId;
        UiLayoutId = src.UiLayoutId;
        CustomWallpaperFile = src.CustomWallpaperFile;
        WallpaperBlurPx = src.WallpaperBlurPx;
        WallpaperDimPercent = src.WallpaperDimPercent;
        AccentPreset = src.AccentPreset;
        SidebarExpanded = src.SidebarExpanded;
        ShowBookmarksBar = src.ShowBookmarksBar;
        AdBlockerEnabled = src.AdBlockerEnabled;
        YouTubeAdBlockEnabled = src.YouTubeAdBlockEnabled;
        HttpsOnlyEnabled = src.HttpsOnlyEnabled;
        ZoomPercent = src.ZoomPercent;
        SearchEngine = src.SearchEngine;
        CustomProxyAddress = src.CustomProxyAddress;
        ExtensionDeveloperMode = src.ExtensionDeveloperMode;
        SearchSuggestionsEnabled = src.SearchSuggestionsEnabled;
        CustomSearchUrlTemplate = src.CustomSearchUrlTemplate ?? "";
        StartupBehavior = string.IsNullOrWhiteSpace(src.StartupBehavior) ? "continue" : src.StartupBehavior;
        StartupUrl = string.IsNullOrWhiteSpace(src.StartupUrl) ? "velto://start" : src.StartupUrl;
        ShowHomeButton = src.ShowHomeButton;
        HomepageUrl = string.IsNullOrWhiteSpace(src.HomepageUrl) ? "velto://start" : src.HomepageUrl;
        AskDownloadLocation = src.AskDownloadLocation;
        SendDoNotTrack = src.SendDoNotTrack;
        BlockThirdPartyCookies = src.BlockThirdPartyCookies;
        SafeBrowsingEnabled = src.SafeBrowsingEnabled;
    }
}

public sealed class BookmarkEntry
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N")[..8];
    public string Title { get; set; } = "";
    public string Url { get; set; } = "";
    public string CreatedAt { get; set; } = DateTime.Now.ToString("MMM d, yyyy");
}

public sealed class HistoryEntry
{
    public string Id { get; set; } = Guid.NewGuid().ToString("N")[..8];
    public string Title { get; set; } = "";
    public string Url { get; set; } = "";
    public string VisitedAt { get; set; } = DateTime.Now.ToString("MMM d, h:mm tt");
    public long VisitedAtMs { get; set; } = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
    public string GroupName { get; set; } = "TODAY";
    public string Domain { get; set; } = "";

    public static string ExtractDomain(string url)
    {
        if (string.IsNullOrWhiteSpace(url)) return "";
        string raw = url.Trim();
        if (!raw.Contains("://", StringComparison.Ordinal)) raw = "https://" + raw;
        if (Uri.TryCreate(raw, UriKind.Absolute, out Uri? u) && !string.IsNullOrWhiteSpace(u.Host))
        {
            string host = u.Host.ToLowerInvariant();
            if (host.StartsWith("www.")) host = host[4..];
            if (host.StartsWith("m.")) host = host[2..];
            return host;
        }
        return "";
    }

    public static string ResolveHistoryGroupName(long visitedAtMs)
    {
        if (visitedAtMs <= 0) return "OLDER";
        var localVisit = DateTimeOffset.FromUnixTimeMilliseconds(visitedAtMs).ToLocalTime().Date;
        var today = DateTime.Now.Date;
        int diffDays = (int)(today - localVisit).TotalDays;
        return diffDays switch
        {
            <= 0 => "TODAY",
            1 => "YESTERDAY",
            <= 7 => "THIS_WEEK",
            _ => "OLDER"
        };
    }

    public static string NormalizeGroupName(string? groupName, long visitedAtMs)
    {
        string up = (groupName ?? "").Trim().ToUpperInvariant();
        return up switch
        {
            "TODAY" or "YESTERDAY" or "THIS_WEEK" or "OLDER" => up,
            "EARLIER" => "OLDER",
            _ => ResolveHistoryGroupName(visitedAtMs)
        };
    }
}

public sealed class ClosedTabRecord
{
    public string Title { get; set; } = "";
    public string Url { get; set; } = "";
    public bool IsIncognito { get; set; }
}

public sealed class SavedPasswordEntry
{
    public string Id { get; set; } = "pw_" + Guid.NewGuid().ToString("N")[..8];
    public string SiteName { get; set; } = "";
    public string SiteUrl { get; set; } = "";
    public string Username { get; set; } = "";
    public string Password { get; set; } = "";
    public string Notes { get; set; } = "";
    public string UpdatedAt { get; set; } = DateTime.Now.ToString("MMM d, yyyy");
}

public sealed class BrowserExtensionEntry
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string Version { get; set; } = "1.0.0";
    public string Description { get; set; } = "";
    public string Category { get; set; } = "General";
    public bool Enabled { get; set; } = true;
    public bool BuiltIn { get; set; } = false;
    public string ScriptKey { get; set; } = "custom_inline";
    public string UrlPattern { get; set; } = "*";
    public string CustomJs { get; set; } = "";
    public string CustomCss { get; set; } = "";
    public string SourceLabel { get; set; } = "Velto Built-in";
    public bool IsUnpacked { get; set; } = false;
    public string LocalFolderPath { get; set; } = "";
    public string RuntimeExtensionId { get; set; } = "";
    public int ManifestVersion { get; set; } = 0;
    public string PopupPath { get; set; } = "";
    public string OptionsPath { get; set; } = "";
    public bool PinnedToToolbar { get; set; } = false;
    public string IconPath { get; set; } = "";
    public List<string> Permissions { get; set; } = new();
    public bool AllowInIncognito { get; set; } = false;
    public bool AllowFileUrls { get; set; } = false;
    public string SiteAccessMode { get; set; } = "all"; // all, specific, click
}

public sealed class DownloadRecord
{
    public string Id { get; set; } = "dl_" + Guid.NewGuid().ToString("N")[..8];
    public string FileName { get; set; } = "";
    public string Url { get; set; } = "";
    public string LocalPath { get; set; } = "";
    public long TotalBytes { get; set; }
    public long DownloadedBytes { get; set; }
    public string Status { get; set; } = "Downloading"; // Downloading, Paused, Completed, Failed
    public string SpeedLabel { get; set; } = "";
}

public sealed class ShieldDomainStat
{
    public string Domain { get; set; } = "";
    public string Category { get; set; } = "Ad"; // Ad, YouTubeAd, Tracker
    public int Count { get; set; }
    public long SavedBytes { get; set; }
}

public sealed class ShieldStatsData
{
    private readonly object _gate = new();

    public int AdsBlocked { get; set; }
    public int YouTubeAdsBlocked { get; set; }
    public int TrackersBlocked { get; set; }
    public long SavedBytes { get; set; }
    public List<ShieldDomainStat> TopDomains { get; set; } = new();

    public int TotalBlocked => AdsBlocked + YouTubeAdsBlocked + TrackersBlocked;

    public void RecordBlock(string category, string host, long bytesSaved)
    {
        lock (_gate)
        {
            switch (category)
            {
                case "YouTubeAd":
                    YouTubeAdsBlocked++;
                    break;
                case "Tracker":
                    TrackersBlocked++;
                    break;
                default:
                    AdsBlocked++;
                    break;
            }
            SavedBytes += Math.Max(0, bytesSaved);

            string cleanHost = (host ?? "").Trim().ToLowerInvariant();
            if (!string.IsNullOrEmpty(cleanHost))
            {
                var existing = TopDomains.FirstOrDefault(d =>
                    string.Equals(d.Domain, cleanHost, StringComparison.OrdinalIgnoreCase));
                if (existing != null)
                {
                    existing.Count++;
                    existing.SavedBytes += Math.Max(0, bytesSaved);
                    existing.Category = category;
                }
                else
                {
                    TopDomains.Add(new ShieldDomainStat
                    {
                        Domain = cleanHost,
                        Category = category,
                        Count = 1,
                        SavedBytes = Math.Max(0, bytesSaved)
                    });
                }
                TopDomains = TopDomains
                    .OrderByDescending(d => d.Count)
                    .Take(25)
                    .ToList();
            }
        }
    }

    public ShieldStatsData CreateSnapshot()
    {
        lock (_gate)
        {
            return new ShieldStatsData
            {
                AdsBlocked = AdsBlocked,
                YouTubeAdsBlocked = YouTubeAdsBlocked,
                TrackersBlocked = TrackersBlocked,
                SavedBytes = SavedBytes,
                TopDomains = TopDomains
                    .OrderByDescending(d => d.Count)
                    .Take(15)
                    .Select(d => new ShieldDomainStat
                    {
                        Domain = d.Domain,
                        Category = d.Category,
                        Count = d.Count,
                        SavedBytes = d.SavedBytes
                    })
                    .ToList()
            };
        }
    }

    public void Reset()
    {
        lock (_gate)
        {
            AdsBlocked = 0;
            YouTubeAdsBlocked = 0;
            TrackersBlocked = 0;
            SavedBytes = 0;
            TopDomains.Clear();
        }
    }

    public void CopyFrom(ShieldStatsData src)
    {
        if (src == null) return;
        var snap = src.CreateSnapshot();
        lock (_gate)
        {
            AdsBlocked = snap.AdsBlocked;
            YouTubeAdsBlocked = snap.YouTubeAdsBlocked;
            TrackersBlocked = snap.TrackersBlocked;
            SavedBytes = snap.SavedBytes;
            TopDomains = snap.TopDomains;
        }
    }

    public static string FormatBytes(long bytes)
    {
        if (bytes < 1024) return $"{bytes} B";
        if (bytes < 1024L * 1024L) return $"{bytes / 1024.0:F1} KB";
        if (bytes < 1024L * 1024L * 1024L) return $"{bytes / (1024.0 * 1024.0):F2} MB";
        return $"{bytes / (1024.0 * 1024.0 * 1024.0):F2} GB";
    }
}

public sealed class CloudAccountState
{
    public bool IsSignedIn { get; set; }
    public string Uid { get; set; } = "";
    public string Email { get; set; } = "";
    public string DisplayName { get; set; } = "";
    public bool IsSyncing { get; set; }
    public string LastSyncLabel { get; set; } = "Not synced";
    public string SyncStatusText { get; set; } = "Sign in with Google to sync bookmarks, history, themes, Shield stats & passwords";
}

public static class VeltoStorage
{
    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = true };
    private static readonly object ProfileGate = new();
    private static string _activeProfileKey = "local_device";

    public static string ActiveProfileKey
    {
        get { lock (ProfileGate) return _activeProfileKey; }
    }

    public static string SanitizeProfileKey(string? uid)
    {
        if (string.IsNullOrWhiteSpace(uid)) return "local_device";
        var sb = new System.Text.StringBuilder();
        foreach (char c in uid.Trim())
        {
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c is '_' or '-')
            {
                sb.Append(c);
            }
            else
            {
                sb.Append('_');
            }
            if (sb.Length >= 96) break;
        }
        string clean = sb.ToString();
        return string.IsNullOrEmpty(clean) ? "local_device" : clean;
    }

    public static void SetActiveProfile(string? uid)
    {
        lock (ProfileGate)
        {
            _activeProfileKey = SanitizeProfileKey(uid);
        }
        _ = ProfileDataDirectory;
    }

    public static string AppDataDirectory
    {
        get
        {
            string dir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "VeltoBrowser"
            );
            Directory.CreateDirectory(dir);
            return dir;
        }
    }

    public static string ProfileDataDirectory
    {
        get
        {
            string key;
            lock (ProfileGate)
            {
                key = _activeProfileKey;
            }
            string dir = Path.Combine(AppDataDirectory, "Profiles", key);
            Directory.CreateDirectory(dir);
            if (key == "local_device")
            {
                MigrateLegacyRootFilesToLocalProfile(dir);
            }
            return dir;
        }
    }

    private static void MigrateLegacyRootFilesToLocalProfile(string localProfileDir)
    {
        string[] files =
        {
            "settings.json",
            "shield_stats.json",
            "bookmarks.json",
            "history.json",
            "downloads.json",
            "extensions.json"
        };
        foreach (string name in files)
        {
            try
            {
                string src = Path.Combine(AppDataDirectory, name);
                string dst = Path.Combine(localProfileDir, name);
                if (File.Exists(src) && !File.Exists(dst))
                {
                    File.Move(src, dst);
                }
            }
            catch
            {
                // Best-effort migration
            }
        }
    }

    public static string ThemesDirectory
    {
        get
        {
            string dir = Path.Combine(AppDataDirectory, "Themes");
            Directory.CreateDirectory(dir);
            return dir;
        }
    }

    public static List<string> ListUploadedWallpapers()
    {
        try
        {
            return Directory.EnumerateFiles(ThemesDirectory)
                .Where(f =>
                {
                    string ext = Path.GetExtension(f).ToLowerInvariant();
                    return ext is ".jpg" or ".jpeg" or ".png" or ".webp" or ".bmp";
                })
                .OrderByDescending(File.GetLastWriteTimeUtc)
                .Select(Path.GetFileName)
                .Where(n => !string.IsNullOrEmpty(n))
                .Cast<string>()
                .Take(12)
                .ToList();
        }
        catch
        {
            return new List<string>();
        }
    }

    public static string DownloadsDirectory
    {
        get
        {
            string userDownloads = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
                "Downloads",
                "VeltoBrowser"
            );
            Directory.CreateDirectory(userDownloads);
            return userDownloads;
        }
    }

    public static BrowserSettingsData LoadSettings()
    {
        return ReadJson<BrowserSettingsData>("settings.json") ?? new BrowserSettingsData();
    }

    public static void SaveSettings(BrowserSettingsData settings) => WriteJson("settings.json", settings);

    public static ShieldStatsData LoadShieldStats()
    {
        return ReadJson<ShieldStatsData>("shield_stats.json") ?? new ShieldStatsData();
    }

    private static readonly object ShieldWriteLock = new();

    public static void SaveShieldStats(ShieldStatsData stats)
    {
        var snap = stats.CreateSnapshot();
        lock (ShieldWriteLock)
        {
            WriteJson("shield_stats.json", snap);
        }
    }

    public static List<BookmarkEntry> LoadBookmarks()
    {
        return ReadJson<List<BookmarkEntry>>("bookmarks.json") ?? new List<BookmarkEntry>
        {
            new() { Title = "Google", Url = "https://www.google.com" },
            new() { Title = "YouTube", Url = "https://www.youtube.com" },
            new() { Title = "GitHub", Url = "https://github.com" },
            new() { Title = "Chrome Web Store", Url = "https://chromewebstore.google.com" }
        };
    }

    public static void SaveBookmarks(List<BookmarkEntry> bookmarks) => WriteJson("bookmarks.json", bookmarks);

    private static readonly object HistoryWriteLock = new();

    public static List<HistoryEntry> LoadHistory() => ReadJson<List<HistoryEntry>>("history.json") ?? new List<HistoryEntry>();

    public static void SaveHistory(List<HistoryEntry> history)
    {
        lock (HistoryWriteLock)
        {
            WriteJson("history.json", history.Take(300).ToList());
        }
    }

    public static void SaveHistoryBackground(List<HistoryEntry> history)
    {
        var snapshot = history.Take(300).ToList();
        string targetDir = ProfileDataDirectory;
        System.Threading.Tasks.Task.Run(() =>
        {
            lock (HistoryWriteLock)
            {
                WriteJsonToDirectory(targetDir, "history.json", snapshot);
            }
        });
    }

    public static List<DownloadRecord> LoadDownloads() => ReadJson<List<DownloadRecord>>("downloads.json") ?? new List<DownloadRecord>();

    public static void SaveDownloads(List<DownloadRecord> downloads) => WriteJson("downloads.json", downloads);

    public static List<BrowserExtensionEntry> LoadExtensions()
    {
        var saved = ReadJson<List<BrowserExtensionEntry>>("extensions.json");
        var builtIns = DefaultBuiltInExtensions();
        if (saved == null || saved.Count == 0)
        {
            SaveExtensions(builtIns);
            return builtIns;
        }

        var map = saved.ToDictionary(e => e.Id, StringComparer.OrdinalIgnoreCase);
        foreach (var b in builtIns)
        {
            if (!map.ContainsKey(b.Id))
            {
                saved.Insert(0, b);
            }
        }
        return saved;
    }

    public static void SaveExtensions(List<BrowserExtensionEntry> extensions) => WriteJson("extensions.json", extensions);

    public static List<BrowserExtensionEntry> DefaultBuiltInExtensions() => new()
    {
        new BrowserExtensionEntry
        {
            Id = "ext_adblock",
            Name = "Velto Shield Ad & Tracker Blocker",
            Version = "3.4.0",
            Description = "Blocks network ads, analytics trackers, and third-party popups.",
            Category = "Privacy",
            Enabled = true,
            BuiltIn = true,
            ScriptKey = "adblock"
        },
        new BrowserExtensionEntry
        {
            Id = "ext_youtube_total_adblock",
            Name = "YouTube Ad & Sponsor Skipper",
            Version = "2.9.0",
            Description = "Automatically mutes/skips YouTube video ads and hides promoted overlays.",
            Category = "Video & AdBlock",
            Enabled = true,
            BuiltIn = true,
            ScriptKey = "youtube_total_adblock",
            UrlPattern = "*youtube.com*"
        },
        new BrowserExtensionEntry
        {
            Id = "ext_dark_reader",
            Name = "Dark Reader Anywhere",
            Version = "2.4.0",
            Description = "Applies instant nocturnal dark theme to bright websites.",
            Category = "Themes & Style",
            Enabled = false,
            BuiltIn = true,
            ScriptKey = "dark_reader"
        },
        new BrowserExtensionEntry
        {
            Id = "ext_cookie_hider",
            Name = "Cookie Consent Banner Hider",
            Version = "1.8.0",
            Description = "Hides annoying GDPR and cookie consent overlays cleanly.",
            Category = "Privacy",
            Enabled = true,
            BuiltIn = true,
            ScriptKey = "cookie_hider"
        },
        new BrowserExtensionEntry
        {
            Id = "ext_video_boost",
            Name = "HTML5 Video Speed Controller",
            Version = "1.5.0",
            Description = "Adds 1x / 1.5x / 2x quick playback speed controls on videos.",
            Category = "Media",
            Enabled = false,
            BuiltIn = true,
            ScriptKey = "video_boost"
        },
        new BrowserExtensionEntry
        {
            Id = "ext_fake_fill",
            Name = "Fake Fill · Auto Form Filler",
            Version = "2.1.0",
            Description = "Instantly populates all form inputs, dropdowns, checkboxes, and signup modals with realistic demo data (Alt+Shift+F).",
            Category = "Developer & Forms",
            Enabled = true,
            BuiltIn = true,
            ScriptKey = "fake_fill",
            PinnedToToolbar = true
        }
    };

    public static List<string> LoadSessionTabs() =>
        ReadJson<List<string>>("session_tabs.json") ?? new List<string>();

    public static void SaveSessionTabs(IEnumerable<string> urls)
    {
        var clean = urls
            .Where(u => !string.IsNullOrWhiteSpace(u) && !u.Equals("velto://incognito", StringComparison.OrdinalIgnoreCase))
            .Take(20)
            .ToList();
        WriteJson("session_tabs.json", clean);
    }

    public static string SearchUrl(SearchEngineKind engine, string query, string? customTemplate = null)
    {
        string encoded = Uri.EscapeDataString(query);
        if (engine == SearchEngineKind.Custom && !string.IsNullOrWhiteSpace(customTemplate))
        {
            string tpl = customTemplate.Trim();
            if (tpl.Contains("%s", StringComparison.Ordinal))
            {
                return tpl.Replace("%s", encoded);
            }
            return tpl + encoded;
        }
        return engine switch
        {
            SearchEngineKind.DuckDuckGo => $"https://duckduckgo.com/?q={encoded}",
            SearchEngineKind.Brave => $"https://search.brave.com/search?q={encoded}",
            SearchEngineKind.Bing => $"https://www.bing.com/search?q={encoded}",
            SearchEngineKind.YouTube => $"https://www.youtube.com/results?search_query={encoded}",
            SearchEngineKind.Perplexity => $"https://www.perplexity.ai/search?q={encoded}",
            _ => $"https://www.google.com/search?q={encoded}"
        };
    }

    public static string ResolveOmniboxInput(string rawInput, SearchEngineKind engine, bool httpsOnly, string? customTemplate = null)
    {
        string input = rawInput.Trim();
        if (string.IsNullOrEmpty(input)) return "velto://start";
        if (input.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) ||
            input.StartsWith("chrome-extension://", StringComparison.OrdinalIgnoreCase) ||
            input.StartsWith("file://", StringComparison.OrdinalIgnoreCase))
        {
            return input;
        }
        if (input.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
        {
            return httpsOnly ? "https://" + input[7..] : input;
        }
        if (input.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            return input;
        }
        if (!input.Contains(' ') && input.Contains('.') && input.Length >= 3)
        {
            return httpsOnly ? $"https://{input}" : $"http://{input}";
        }
        return SearchUrl(engine, input, customTemplate);
    }

    private static T? ReadJson<T>(string fileName)
    {
        try
        {
            string path = Path.Combine(ProfileDataDirectory, fileName);
            if (!File.Exists(path)) return default;
            string json = File.ReadAllText(path);
            return JsonSerializer.Deserialize<T>(json, JsonOpts);
        }
        catch
        {
            return default;
        }
    }

    private static void WriteJson<T>(string fileName, T value) =>
        WriteJsonToDirectory(ProfileDataDirectory, fileName, value);

    private static void WriteJsonToDirectory<T>(string directory, string fileName, T value)
    {
        try
        {
            Directory.CreateDirectory(directory);
            string path = Path.Combine(directory, fileName);
            string json = JsonSerializer.Serialize(value, JsonOpts);
            File.WriteAllText(path, json);
        }
        catch
        {
            // Ignore write errors cleanly
        }
    }
}
