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
    Bing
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

public static class VeltoStorage
{
    private static readonly JsonSerializerOptions JsonOpts = new() { WriteIndented = true };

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
        System.Threading.Tasks.Task.Run(() =>
        {
            lock (HistoryWriteLock)
            {
                WriteJson("history.json", snapshot);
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
        }
    };

    public static string SearchUrl(SearchEngineKind engine, string query)
    {
        string encoded = Uri.EscapeDataString(query);
        return engine switch
        {
            SearchEngineKind.DuckDuckGo => $"https://duckduckgo.com/?q={encoded}",
            SearchEngineKind.Brave => $"https://search.brave.com/search?q={encoded}",
            SearchEngineKind.Bing => $"https://www.bing.com/search?q={encoded}",
            _ => $"https://www.google.com/search?q={encoded}"
        };
    }

    public static string ResolveOmniboxInput(string rawInput, SearchEngineKind engine, bool httpsOnly)
    {
        string input = rawInput.Trim();
        if (string.IsNullOrEmpty(input)) return "velto://start";
        if (input.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)) return input.ToLowerInvariant();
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
        return SearchUrl(engine, input);
    }

    private static T? ReadJson<T>(string fileName)
    {
        try
        {
            string path = Path.Combine(AppDataDirectory, fileName);
            if (!File.Exists(path)) return default;
            string json = File.ReadAllText(path);
            return JsonSerializer.Deserialize<T>(json, JsonOpts);
        }
        catch
        {
            return default;
        }
    }

    private static void WriteJson<T>(string fileName, T value)
    {
        try
        {
            string path = Path.Combine(AppDataDirectory, fileName);
            string json = JsonSerializer.Serialize(value, JsonOpts);
            File.WriteAllText(path, json);
        }
        catch
        {
            // Ignore write errors cleanly
        }
    }
}
