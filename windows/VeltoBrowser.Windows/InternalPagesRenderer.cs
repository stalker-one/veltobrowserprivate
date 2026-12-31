using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.Json;

namespace VeltoBrowser.Windows;

public sealed class VeltoInternalStatePayload
{
    public string Route { get; init; } = "start";
    public bool DarkMode { get; init; }
    public bool IsIncognito { get; init; }
    public string UiLayoutId { get; init; } = "glass";
    public string ThemeId { get; init; } = "aurora";
    public string CustomWallpaperFile { get; init; } = "";
    public string CustomWallpaperUrl { get; init; } = "";
    public string CustomWallpaperDataUri { get; init; } = "";
    public List<string> UploadedWallpapers { get; init; } = new();
    public int WallpaperBlurPx { get; init; }
    public int WallpaperDimPercent { get; init; } = 32;
    public string AccentPreset { get; init; } = "auto";
    public bool SidebarExpanded { get; init; }
    public PcTelemetrySnapshot PcTelemetry { get; init; } = VeltoPcTelemetry.GetSnapshot();
    public string SearchEngine { get; init; } = "Google";
    public bool ShowBookmarksBar { get; init; }
    public bool AdBlockerEnabled { get; init; }
    public bool YouTubeAdBlockEnabled { get; init; }
    public bool HttpsOnlyEnabled { get; init; }
    public int ZoomPercent { get; init; } = 100;
    public string CustomProxyAddress { get; init; } = "";
    public bool ExtensionDeveloperMode { get; init; } = true;
    public bool SearchSuggestionsEnabled { get; init; } = true;
    public string CustomSearchUrlTemplate { get; init; } = "";
    public string StartupBehavior { get; init; } = "newtab";
    public string StartupUrl { get; init; } = "velto://start";
    public bool ShowHomeButton { get; init; } = true;
    public string HomepageUrl { get; init; } = "velto://start";
    public bool AskDownloadLocation { get; init; }
    public bool SendDoNotTrack { get; init; }
    public bool BlockThirdPartyCookies { get; init; }
    public bool SafeBrowsingEnabled { get; init; } = true;
    public Dictionary<string, string> ExtensionIcons { get; init; } = new();
    public string CurrentVersion { get; init; } = VeltoUpdaterService.GetCurrentVersionLabel();
    public bool PcInstalled { get; init; }
    public bool RunningFromInstallDir { get; init; }
    public string InstalledExePath { get; init; } = VeltoPcInstaller.InstalledExePath;
    public bool ShowUpdateModal { get; init; }
    public bool IsCheckingUpdate { get; init; }
    public UpdateDownloadSnapshot UpdateDownload { get; init; } = new("Idle", 0, 0, 0, null, null);
    public List<BookmarkEntry> Bookmarks { get; init; } = new();
    public List<HistoryEntry> History { get; init; } = new();
    public bool VaultHasPin { get; init; }
    public bool VaultUseSystemLock { get; init; }
    public bool VaultUnlocked { get; init; } = true;
    public List<SavedPasswordEntry> Passwords { get; init; } = new();
    public List<BrowserExtensionEntry> Extensions { get; init; } = new();
    public List<DownloadRecord> Downloads { get; init; } = new();
    public NetworkDiagnosticsInfo Diagnostics { get; init; } = VeltoSpeedTestService.GetLocalDiagnostics();
    public SpeedTestSnapshot SpeedTest { get; init; } = new("Ready to test connection to Cloudflare Edge", 0, 0, 0, 0, 0, false, false, null);
    public VpnStateSnapshot Vpn { get; init; } = VpnStateSnapshot.CreateInitial();
    public ReleaseCheckResult? ReleaseInfo { get; init; }
    public CloudAccountState Account { get; init; } = new();
    public ShieldStatsData ShieldStats { get; init; } = new();
}

public static class InternalPagesRenderer
{
    private static readonly JsonSerializerOptions WebJsonOpts = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase
    };

    public static string SerializeForScript<T>(T data)
    {
        return JsonSerializer.Serialize(data, WebJsonOpts).Replace("</", "<\\/");
    }

    public static string NormalizeRoute(string url)
    {
        if (string.IsNullOrWhiteSpace(url)) return "start";
        string trimmed = url.Trim().ToLowerInvariant();
        if (!trimmed.StartsWith("velto://")) return "start";
        string host = trimmed["velto://".Length..].Split('/', '?')[0];
        return host switch
        {
            "incognito" => "incognito",
            "shield" => "shield",
            "passwords" => "passwords",
            "extensions" => "extensions",
            "downloads" => "downloads",
            "bookmarks" => "bookmarks",
            "history" => "history",
            "vpn" => "vpn",
            "speedtest" => "speedtest",
            "settings" => "settings",
            _ => "start"
        };
    }

    public static string BuildPageTitle(string route, bool incognito) => route switch
    {
        "incognito" => "Velto Incognito",
        "shield" => "Velto Shield Breakdown",
        "passwords" => "Password Manager",
        "extensions" => "Extensions",
        "downloads" => "Downloads",
        "bookmarks" => "Bookmarks",
        "history" => "History",
        "vpn" => "Velto VPN & IP",
        "speedtest" => "Network Speed Test",
        "settings" => "Settings",
        _ => incognito ? "Velto Incognito" : "New Tab"
    };

    public static string BuildHtml(VeltoInternalStatePayload state)
    {
        string stateJson = SerializeForScript(state);
        return HtmlTemplate.Replace("/*__VELTO_INITIAL_STATE__*/", stateJson);
    }

    public static string BuildErrorPageHtml(
        string url,
        string codeLabel,
        string title,
        string message,
        bool isDark,
        bool isSslError = false,
        bool isNotFound = false)
    {
        string safeUrl = System.Net.WebUtility.HtmlEncode(url ?? "");
        string safeCode = System.Net.WebUtility.HtmlEncode(codeLabel ?? "ERROR");
        string safeTitle = System.Net.WebUtility.HtmlEncode(title ?? "Unable to Open Page");
        string safeMsg = System.Net.WebUtility.HtmlEncode(message ?? "This page could not be reached.");
        string bg = isDark ? "#0b1120" : "#f4f7fb";
        string cardBg = isDark ? "#111a2e" : "#ffffff";
        string border = isDark ? "rgba(148,163,184,0.2)" : "rgba(15,23,42,0.1)";
        string textMain = isDark ? "#f8fafc" : "#0f172a";
        string textSub = isDark ? "#94a3b8" : "#475569";
        string urlBg = isDark ? "rgba(30,41,59,0.8)" : "#f1f5f9";
        string accent = isSslError ? "#ef4444" : (isNotFound ? "#2563eb" : "#0ea5e9");
        string primaryBtnLabel = isSslError ? "Back to Safety" : "Retry";
        string primaryBtnAction = isSslError ? "back" : "retry";
        string urlJson = SerializeForScript(url ?? "");

        return $@"<!DOCTYPE html>
<html lang=""en"">
<head>
<meta charset=""utf-8"">
<meta name=""viewport"" content=""width=device-width,initial-scale=1"">
<title>{safeTitle} · Velto-Browser</title>
<style>
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  body {{
    font-family: 'Segoe UI', system-ui, -apple-system, sans-serif;
    background: radial-gradient(circle at top, {accent}22 0%, {bg} 55%);
    color: {textMain};
    min-height: 100vh;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 24px;
  }}
  .card {{
    width: 100%;
    max-width: 560px;
    background: {cardBg};
    border: 1px solid {border};
    border-radius: 26px;
    padding: 36px 32px;
    text-align: center;
    box-shadow: 0 24px 64px rgba(0,0,0,{(isDark ? "0.45" : "0.08")});
  }}
  .brand {{
    display: inline-flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    font-weight: 800;
    letter-spacing: 0.16em;
    color: {textSub};
    margin-bottom: 24px;
  }}
  .logo {{
    width: 24px;
    height: 24px;
    border-radius: 50%;
    background: linear-gradient(135deg, #2563eb, #06b6d4);
    display: inline-flex;
    align-items: center;
    justify-content: center;
    color: #fff;
    font-size: 13px;
    font-weight: 900;
  }}
  .hero {{
    width: 78px;
    height: 78px;
    border-radius: 50%;
    background: {accent}20;
    border: 1px solid {accent}44;
    color: {accent};
    display: flex;
    align-items: center;
    justify-content: center;
    margin: 0 auto 18px;
    font-size: 32px;
    font-weight: 800;
  }}
  .code {{
    display: inline-block;
    font-family: 'Cascadia Code', Consolas, monospace;
    font-size: 12px;
    font-weight: 700;
    color: {accent};
    background: {accent}1a;
    border: 1px solid {accent}40;
    border-radius: 999px;
    padding: 5px 14px;
    margin-bottom: 14px;
  }}
  h1 {{ font-size: 26px; font-weight: 800; margin-bottom: 10px; }}
  p {{ font-size: 15px; line-height: 1.6; color: {textSub}; margin-bottom: 18px; }}
  .url-box {{
    font-family: 'Cascadia Code', Consolas, monospace;
    font-size: 12px;
    color: {textSub};
    background: {urlBg};
    border-radius: 12px;
    padding: 10px 14px;
    margin-bottom: 24px;
    word-break: break-all;
  }}
  .actions {{
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
    justify-content: center;
  }}
  button {{
    border: none;
    border-radius: 12px;
    padding: 12px 20px;
    font-size: 14px;
    font-weight: 700;
    cursor: pointer;
    transition: transform 0.12s ease, opacity 0.15s ease;
  }}
  button:hover {{ transform: translateY(-1px); opacity: 0.94; }}
  .primary {{ background: {accent}; color: #fff; min-width: 140px; }}
  .secondary {{
    background: transparent;
    color: {textMain};
    border: 1px solid {border};
    min-width: 120px;
  }}
</style>
</head>
<body>
  <div class=""card"">
    <div class=""brand""><span class=""logo"">V</span> VELTO-BROWSER</div>
    <div class=""hero"">{(isSslError ? "!" : (isNotFound ? "404" : "✕"))}</div>
    <div class=""code"">{safeCode}</div>
    <h1>{safeTitle}</h1>
    <p>{safeMsg}</p>
    <div class=""url-box"">{safeUrl}</div>
    <div class=""actions"">
      <button class=""primary"" onclick=""sendAction('{primaryBtnAction}')"">{primaryBtnLabel}</button>
      <button class=""secondary"" onclick=""sendAction('home')"">Start Page</button>
      <button class=""secondary"" onclick=""sendAction('speedtest')"">Speed Test</button>
    </div>
  </div>
  <script>
    function sendAction(action) {{
      if (window.chrome && window.chrome.webview) {{
        window.chrome.webview.postMessage(JSON.stringify({{ type: 'velto_error_action', action: action, url: {urlJson} }}));
      }}
    }}
  </script>
</body>
</html>";
    }

    private const string HtmlTemplate = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Velto-Browser</title>
<style>
  :root {
    color-scheme: light;
    --bg: #f8f9fa;
    --bg-elevated: #ffffff;
    --sidebar: #f1f3f4;
    --card: #ffffff;
    --card-soft: #f1f3f4;
    --border: #dadce0;
    --border-strong: rgba(26,115,232,0.42);
    --text: #202124;
    --muted: #5f6368;
    --accent: #1a73e8;
    --cyan: #0891b2;
    --glow2: #1967d2;
    --emerald: #137333;
    --amber: #d97706;
    --rose: #d93025;
    --shadow: 0 1px 3px rgba(60,64,67,0.12), 0 1px 2px rgba(60,64,67,0.08);
    --shadow-hover: 0 4px 12px rgba(60,64,67,0.16), 0 1px 3px rgba(60,64,67,0.10);
    --inset-highlight: none;
    --theme-scene: linear-gradient(180deg, #f8f9fa 0%, #f1f3f4 100%);
  }
  body.dark {
    color-scheme: dark;
    --bg: #202124;
    --bg-elevated: #292a2d;
    --sidebar: #1f2023;
    --card: #292a2d;
    --card-soft: #35363a;
    --border: #3c4043;
    --border-strong: rgba(138,180,248,0.45);
    --text: #e8eaed;
    --muted: #9aa0a6;
    --accent: #8ab4f8;
    --cyan: #78d9ec;
    --glow2: #81c995;
    --emerald: #81c995;
    --amber: #fdd663;
    --rose: #f28b82;
    --shadow: 0 2px 6px rgba(0,0,0,0.32);
    --shadow-hover: 0 6px 16px rgba(0,0,0,0.44);
    --inset-highlight: none;
    --theme-scene: linear-gradient(180deg, #202124 0%, #1a1b1e 100%);
  }
  body.theme-obsidian {
    --accent: #8ab4f8;
    --cyan: #78d9ec;
    --glow2: #81c995;
    --border-strong: rgba(138,180,248,0.45);
    --theme-scene: linear-gradient(180deg, #202124 0%, #18191c 100%);
  }
  body.theme-cyberpunk {
    --accent: #f43f5e;
    --cyan: #f59e0b;
    --glow2: #a855f7;
    --border-strong: rgba(244,63,94,0.52);
    --theme-scene:
      radial-gradient(ellipse 68% 52% at 22% 20%, rgba(244,63,94,0.38), transparent 58%),
      radial-gradient(ellipse 64% 48% at 82% 28%, rgba(245,158,11,0.28), transparent 56%),
      radial-gradient(ellipse 70% 50% at 50% 88%, rgba(168,85,247,0.34), transparent 60%),
      linear-gradient(155deg, #13081f 0%, #240c2b 50%, #100818 100%);
  }
  body.theme-emerald {
    --accent: #10b981;
    --cyan: #06d6f2;
    --glow2: #34d399;
    --border-strong: rgba(16,185,129,0.52);
    --theme-scene:
      radial-gradient(ellipse 70% 52% at 20% 20%, rgba(16,185,129,0.36), transparent 58%),
      radial-gradient(ellipse 62% 48% at 78% 26%, rgba(6,214,242,0.30), transparent 56%),
      radial-gradient(ellipse 68% 50% at 50% 88%, rgba(5,150,105,0.28), transparent 60%),
      linear-gradient(150deg, #05110f 0%, #0b2220 52%, #061210 100%);
  }
  body.theme-crimson {
    --accent: #ef4444;
    --cyan: #a855f7;
    --glow2: #fb7185;
    --border-strong: rgba(239,68,68,0.52);
    --theme-scene:
      radial-gradient(ellipse 68% 50% at 24% 20%, rgba(239,68,68,0.36), transparent 58%),
      radial-gradient(ellipse 62% 48% at 80% 30%, rgba(168,85,247,0.32), transparent 58%),
      radial-gradient(ellipse 70% 50% at 50% 88%, rgba(225,29,72,0.22), transparent 60%),
      linear-gradient(152deg, #12090e 0%, #230f18 50%, #0e080d 100%);
  }
  body.theme-glass_gradient {
    --accent: #0ea5e9;
    --cyan: #8b5cf6;
    --glow2: #ec4899;
    --card: rgba(255,255,255,0.62);
    --card-soft: rgba(238,245,255,0.70);
    --border: rgba(255,255,255,0.65);
    --border-strong: rgba(14,165,233,0.48);
    --theme-scene:
      radial-gradient(ellipse 75% 58% at 15% 15%, rgba(56,189,248,0.38), transparent 60%),
      radial-gradient(ellipse 68% 55% at 85% 22%, rgba(167,139,250,0.34), transparent 58%),
      radial-gradient(ellipse 74% 52% at 52% 90%, rgba(244,114,182,0.22), transparent 60%),
      linear-gradient(148deg, #edf6ff 0%, #e4ecff 48%, #f3e8ff 100%);
  }
  body.dark.theme-glass_gradient {
    --accent: #38bdf8;
    --cyan: #c084fc;
    --glow2: #f472b6;
    --card: rgba(22,32,62,0.46);
    --card-soft: rgba(34,48,88,0.52);
    --border: rgba(148,197,255,0.22);
    --border-strong: rgba(56,189,248,0.52);
    --theme-scene:
      radial-gradient(ellipse 72% 55% at 16% 18%, rgba(14,165,233,0.38), transparent 58%),
      radial-gradient(ellipse 66% 52% at 84% 24%, rgba(168,85,247,0.42), transparent 56%),
      radial-gradient(ellipse 70% 50% at 48% 88%, rgba(236,72,153,0.26), transparent 60%),
      linear-gradient(148deg, #070d1d 0%, #101936 48%, #161030 100%);
  }
  body.incognito {
    color-scheme: dark;
    --bg: #0b0816;
    --bg-elevated: rgba(20,15,38,0.94);
    --sidebar: rgba(17,12,33,0.88);
    --card: rgba(28,21,54,0.62);
    --card-soft: rgba(42,32,78,0.68);
    --border: rgba(168,85,247,0.26);
    --border-strong: rgba(168,85,247,0.56);
    --text: #f5f3ff;
    --muted: #b5a9d6;
    --accent: #a855f7;
    --cyan: #818cf8;
    --glow2: #d946ef;
    --theme-scene:
      radial-gradient(ellipse 80% 52% at 50% -10%, rgba(168,85,247,0.34), transparent 64%),
      radial-gradient(ellipse 55% 40% at 85% 22%, rgba(99,102,241,0.22), transparent 60%),
      linear-gradient(155deg, #0b0816 0%, #170f2e 55%, #090612 100%);
  }

  * { box-sizing: border-box; }
  html { scroll-behavior: smooth; }
  html, body {
    margin: 0;
    padding: 0;
    min-height: 100vh;
    font-family: 'Segoe UI Variable Display', 'Segoe UI Variable', 'Segoe UI', system-ui, -apple-system, sans-serif;
    background: var(--bg);
    color: var(--text);
    -webkit-font-smoothing: antialiased;
    font-variant-numeric: tabular-nums;
    overflow-x: hidden;
  }
  ::-webkit-scrollbar { width: 9px; height: 9px; }
  ::-webkit-scrollbar-track { background: transparent; }
  ::-webkit-scrollbar-thumb {
    background: rgba(148,163,184,0.28);
    border-radius: 999px;
    border: 2px solid transparent;
    background-clip: content-box;
  }
  ::-webkit-scrollbar-thumb:hover { background: rgba(148,163,184,0.48); background-clip: content-box; }
  @keyframes veltoPageIn {
    from { opacity: 0; transform: translate3d(0, 8px, 0); }
    to { opacity: 1; transform: translate3d(0, 0, 0); }
  }
  @keyframes veltoPulseRing {
    0%, 100% { box-shadow: 0 0 0 0 rgba(52,211,153,0.42); }
    50% { box-shadow: 0 0 0 10px rgba(52,211,153,0); }
  }
  @keyframes veltoAmberPulse {
    0%, 100% { box-shadow: 0 0 0 0 rgba(245,158,11,0.45); }
    50% { box-shadow: 0 0 0 10px rgba(245,158,11,0); }
  }
  .velto-enter { animation: veltoPageIn .2s cubic-bezier(.22,1,.36,1) both; }
  button, input, textarea, select { font-family: inherit; }
  select, select option { background-color: var(--bg-elevated); color: var(--text); }

  /* FIXED AMBIENT WALLPAPER & PROCEDURAL CLOUDS BACKDROP */
  .theme-backdrop {
    position: fixed;
    inset: 0;
    z-index: 0;
    background: var(--theme-scene);
    pointer-events: none;
    overflow: hidden;
  }
  .theme-photo {
    position: absolute;
    inset: -24px;
    width: calc(100% + 48px);
    height: calc(100% + 48px);
    object-fit: cover;
    pointer-events: none;
    transition: opacity .25s ease;
  }
  .theme-aurora-svg {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    opacity: 0.92;
    pointer-events: none;
  }
  .theme-veil {
    position: absolute;
    inset: 0;
    pointer-events: none;
  }
  #app { position: relative; z-index: 1; }

  /* SHARED BUTTONS & CONTROLS */
  .btn-primary {
    border: none;
    background: linear-gradient(135deg, var(--accent), var(--cyan));
    color: #fff;
    border-radius: 11px;
    padding: 9px 18px;
    font-weight: 700;
    font-size: 13px;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    gap: 7px;
    box-shadow: 0 6px 18px rgba(37,99,235,0.28);
    transition: transform .15s cubic-bezier(.22,1,.36,1), filter .15s, box-shadow .15s;
  }
  .btn-primary:hover { transform: translateY(-1px); filter: brightness(1.06); box-shadow: 0 10px 24px rgba(37,99,235,0.36); }
  .btn-primary:active { transform: translateY(0); }
  .btn-primary:disabled { opacity: .55; cursor: default; transform: none; }

  .btn-soft {
    border: 1px solid var(--border);
    background: var(--card);
    color: var(--text);
    border-radius: 10px;
    padding: 8px 14px;
    font-weight: 600;
    font-size: 13px;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    gap: 7px;
    box-shadow: var(--inset-highlight);
    transition: background .15s, border-color .15s, transform .15s;
  }
  .btn-soft:hover { border-color: var(--accent); background: var(--card-soft); transform: translateY(-1px); }

  .btn-danger {
    border: 1px solid rgba(225,29,72,0.30);
    background: rgba(225,29,72,0.10);
    color: var(--rose);
    border-radius: 10px;
    padding: 8px 13px;
    font-weight: 600;
    font-size: 13px;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    transition: background .15s, border-color .15s;
  }
  .btn-danger:hover { background: rgba(225,29,72,0.18); border-color: rgba(225,29,72,0.48); }

  /* UNIFIED PERSISTENT FIXED SIDEBAR + SHELL (NO WIDTH JUMP, STAYS PINNED ON SCROLL) */
  .velto-shell {
    --sb-width: 64px;
    min-height: 100vh;
    width: 100%;
    padding-left: var(--sb-width);
    display: flex;
    transition: padding-left .18s cubic-bezier(.22,1,.36,1);
  }
  .velto-shell.sb-expanded {
    --sb-width: 232px;
  }
  .velto-sidebar {
    position: fixed;
    left: 0;
    top: 0;
    bottom: 0;
    width: 64px;
    height: 100vh;
    min-height: 0;
    flex-shrink: 0;
    background: var(--sidebar);
    border-right: 1px solid var(--border);
    box-shadow: 1px 0 0 rgba(255,255,255,0.03);
    display: flex;
    flex-direction: column;
    padding: 14px 10px;
    gap: 6px;
    overflow-y: auto;
    overflow-x: hidden;
    overscroll-behavior: contain;
    scrollbar-width: thin;
    scrollbar-color: var(--border-strong) transparent;
    transition: width .18s cubic-bezier(.22,1,.36,1);
    z-index: 30;
  }
  .velto-sidebar::-webkit-scrollbar { width: 5px; }
  .velto-sidebar::-webkit-scrollbar-thumb { background: var(--border-strong); border-radius: 999px; }
  .velto-sidebar::-webkit-scrollbar-track { background: transparent; }
  .velto-sidebar.expanded {
    width: 232px;
    padding: 16px 12px;
  }
  .sb-header-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding: 2px 2px 10px;
    border-bottom: 1px solid var(--border);
    margin-bottom: 6px;
  }
  .velto-sidebar:not(.expanded) .sb-header-row {
    flex-direction: column;
    justify-content: center;
    padding-bottom: 10px;
  }
  .sb-brand-trigger {
    display: flex;
    align-items: center;
    gap: 10px;
    cursor: pointer;
    min-width: 0;
  }
  .sb-brand-meta { display: none; min-width: 0; }
  .velto-sidebar.expanded .sb-brand-meta { display: block; }
  .sb-brand-name { font-weight: 800; font-size: 14.5px; letter-spacing: -0.01em; white-space: nowrap; }
  .sb-brand-sub { font-size: 11px; color: var(--muted); font-weight: 600; white-space: nowrap; }
  .sb-toggle-btn {
    width: 34px;
    height: 34px;
    flex-shrink: 0;
    border-radius: 10px;
    border: 1px solid transparent;
    background: transparent;
    color: var(--muted);
    display: flex;
    align-items: center;
    justify-content: center;
    cursor: pointer;
    transition: background .14s, color .14s, border-color .14s;
  }
  .sb-toggle-btn:hover { background: var(--card-soft); color: var(--text); border-color: var(--border); }
  .sb-divider { height: 1px; background: var(--border); margin: 4px 4px; }
  .sb-nav-item {
    position: relative;
    border: 1px solid transparent;
    background: transparent;
    color: var(--muted);
    border-radius: 11px;
    height: 40px;
    padding: 0 11px;
    display: flex;
    align-items: center;
    gap: 11px;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    text-align: left;
    white-space: nowrap;
    transition: background .14s, color .14s, border-color .14s;
  }
  .velto-sidebar:not(.expanded) .sb-nav-item {
    justify-content: center;
    padding: 0;
    width: 44px;
    height: 40px;
  }
  .sb-nav-item:hover { background: var(--card-soft); color: var(--text); border-color: var(--border); }
  .sb-nav-item.active {
    background: linear-gradient(135deg, rgba(37,99,235,0.20), rgba(6,182,212,0.14));
    border-color: var(--border-strong);
    color: var(--accent);
    font-weight: 700;
  }
  .velto-sidebar.expanded .sb-nav-item.active::before {
    content: "";
    position: absolute;
    left: 2px;
    top: 8px;
    bottom: 8px;
    width: 3px;
    border-radius: 3px;
    background: linear-gradient(180deg, var(--accent), var(--cyan));
  }
  .sb-nav-label { display: none; overflow: hidden; text-overflow: ellipsis; }
  .velto-sidebar.expanded .sb-nav-label { display: inline; }
  .sb-nav-badge {
    display: none;
    margin-left: auto;
    font-size: 11px;
    font-weight: 700;
    padding: 2px 7px;
    border-radius: 999px;
    background: var(--card-soft);
    color: var(--muted);
  }
  .velto-sidebar.expanded .sb-nav-badge { display: inline-flex; }
  .sb-bottom {
    margin-top: auto;
    padding-top: 8px;
    border-top: 1px solid var(--border);
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  .start-page {
    flex: 1;
    min-width: 0;
    min-height: 100vh;
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    padding: 20px 36px 18px;
  }
  .start-topbar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 12px;
    max-width: 1180px;
    width: 100%;
    margin: 0 auto;
  }
  .greet-pill {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    font-size: 13px;
    font-weight: 600;
    color: var(--muted);
    padding: 6px 12px;
    border-radius: 999px;
    background: var(--card);
    border: 1px solid var(--border);
    box-shadow: var(--inset-highlight);
  }
  .top-actions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
  }
  .top-chip {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 6px 12px;
    border-radius: 999px;
    font-size: 12px;
    font-weight: 700;
    background: var(--card);
    border: 1px solid var(--border);
    color: var(--text);
    cursor: pointer;
    transition: border-color .15s, transform .15s;
  }
  .top-chip:hover { border-color: var(--accent); transform: translateY(-1px); }
  .top-chip.ok { color: var(--emerald); border-color: rgba(5,150,105,0.28); }
  .top-chip.alert { background: linear-gradient(135deg, rgba(37,99,235,0.16), rgba(6,214,242,0.16)); border-color: var(--border-strong); color: var(--accent); }

  .start-center {
    max-width: 820px;
    width: 100%;
    margin: 28px auto;
    display: flex;
    flex-direction: column;
    align-items: center;
  }
  .hero-header {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
    margin-bottom: 26px;
    text-align: center;
  }
  .brand-row {
    display: flex;
    align-items: center;
    gap: 15px;
  }
  .brand-title {
    font-size: clamp(30px, 4.2vw, 44px);
    font-weight: 800;
    letter-spacing: -0.03em;
    background: linear-gradient(135deg, var(--text) 15%, var(--accent) 62%, var(--cyan));
    -webkit-background-clip: text;
    -webkit-text-fill-color: transparent;
  }
  .hero-sub {
    font-size: 13.5px;
    color: var(--muted);
    font-weight: 500;
  }
  .hero-badges {
    display: flex;
    flex-wrap: wrap;
    justify-content: center;
    gap: 8px;
    margin-top: 2px;
  }
  .status-pill {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 5px 12px;
    border-radius: 999px;
    font-size: 12px;
    font-weight: 600;
    background: var(--card);
    border: 1px solid var(--border);
    color: var(--muted);
    box-shadow: var(--inset-highlight);
  }
  .status-pill.ok { color: var(--emerald); }

  /* GLASS SEARCH CAPSULE + LIVE GOOGLE SUGGESTIONS */
  .search-wrap {
    position: relative;
    width: min(760px, 100%);
    z-index: 40;
  }
  .search-box {
    display: flex;
    align-items: center;
    gap: 10px;
    width: 100%;
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 999px;
    padding: 7px 8px 7px 20px;
    box-shadow: var(--shadow), var(--inset-highlight);
    transition: border-color .18s, box-shadow .18s;
  }
  .search-box:focus-within {
    border-color: var(--accent);
    box-shadow: 0 0 0 4px rgba(59,130,246,0.16), var(--shadow);
  }
  .suggest-drop {
    position: absolute;
    left: 14px;
    right: 14px;
    top: calc(100% + 8px);
    background: var(--bg-elevated);
    border: 1px solid var(--border-strong);
    border-radius: 18px;
    padding: 6px;
    box-shadow: 0 18px 42px rgba(2,6,23,0.28);
    display: none;
    flex-direction: column;
    gap: 2px;
    max-height: 360px;
    overflow-y: auto;
    z-index: 60;
  }
  .suggest-drop.open { display: flex; }
  .suggest-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 9px 13px;
    border-radius: 11px;
    cursor: pointer;
    border: none;
    background: transparent;
    color: var(--text);
    text-align: left;
    font-size: 13.5px;
    width: 100%;
  }
  .suggest-row:hover, .suggest-row.active {
    background: var(--card-soft);
  }
  .suggest-kind {
    font-size: 10.5px;
    font-weight: 700;
    padding: 2px 8px;
    border-radius: 999px;
    background: rgba(59,130,246,0.14);
    color: var(--accent);
    flex-shrink: 0;
  }
  .ext-perm-chip {
    display: inline-flex;
    align-items: center;
    padding: 4px 10px;
    border-radius: 999px;
    font-size: 11.5px;
    font-weight: 600;
    background: var(--card-soft);
    border: 1px solid var(--border);
    color: var(--text);
  }
  .search-box input {
    flex: 1;
    border: none;
    outline: none;
    background: transparent;
    color: var(--text);
    font-size: 15px;
    padding: 9px 4px;
    min-width: 120px;
  }
  .engine-select {
    border: 1px solid var(--border);
    background: var(--card-soft);
    color: var(--text);
    border-radius: 999px;
    padding: 6px 11px;
    font-size: 12px;
    font-weight: 700;
    outline: none;
    cursor: pointer;
  }
  .kbd-hint {
    font-size: 11px;
    font-weight: 700;
    color: var(--muted);
    padding: 3px 7px;
    border-radius: 6px;
    border: 1px solid var(--border);
    background: var(--card-soft);
  }

  .quick-tools {
    display: grid;
    grid-template-columns: repeat(6, minmax(0, 1fr));
    gap: 11px;
    width: 100%;
    margin-top: 22px;
  }
  .quick-card {
    border: 1px solid var(--border);
    background: var(--card);
    color: var(--text);
    border-radius: 16px;
    padding: 15px 10px 13px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 7px;
    cursor: pointer;
    box-shadow: var(--shadow), var(--inset-highlight);
    transition: transform .16s cubic-bezier(.22,1,.36,1), border-color .16s, box-shadow .16s;
  }
  .quick-card:hover { transform: translateY(-3px); border-color: var(--border-strong); box-shadow: var(--shadow-hover); }
  .quick-card-title { font-size: 12.5px; font-weight: 700; }
  .quick-card-sub { font-size: 11px; color: var(--muted); font-weight: 600; }
  .quick-icon {
    width: 38px;
    height: 38px;
    border-radius: 12px;
    display: flex;
    align-items: center;
    justify-content: center;
    background: var(--card-soft);
  }

  /* SPEED DIAL BAR + LIVE TELEMETRY CHIPS */
  .section-bar {
    width: 100%;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    margin-top: 24px;
    margin-bottom: 12px;
  }
  .section-title {
    font-size: 12px;
    font-weight: 800;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.08em;
  }
  .telemetry-strip {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px;
  }
  .tele-chip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 4px 10px;
    border-radius: 999px;
    font-size: 11.5px;
    font-weight: 700;
    background: var(--card);
    border: 1px solid var(--border);
    color: var(--text);
    box-shadow: var(--inset-highlight);
  }
  .tele-chip.ok { border-color: rgba(52,211,153,0.38); color: var(--emerald); }

  .dial-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(136px, 1fr));
    gap: 12px;
    width: 100%;
  }
  .dial-tile {
    position: relative;
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 18px;
    padding: 17px 12px 14px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 8px;
    cursor: pointer;
    text-decoration: none;
    color: var(--text);
    box-shadow: var(--shadow), var(--inset-highlight);
    transition: transform .16s cubic-bezier(.22,1,.36,1), border-color .16s, box-shadow .16s;
  }
  .dial-tile:hover { transform: translateY(-3px); border-color: var(--border-strong); box-shadow: var(--shadow-hover); }
  .dial-tile.add-tile {
    border-style: dashed;
    background: var(--card);
    opacity: 0.88;
    justify-content: center;
    color: var(--text);
  }
  .dial-tile.add-tile:hover { border-color: var(--accent); opacity: 1; }

  /* THEME PRESET SWATCH CARDS */
  .theme-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(148px, 1fr));
    gap: 10px;
    margin: 12px 0 16px;
  }
  .theme-option {
    position: relative;
    border-radius: 14px;
    border: 1.5px solid var(--border);
    background: var(--card-soft);
    padding: 8px;
    cursor: pointer;
    text-align: left;
    color: var(--text);
    transition: border-color .15s, transform .15s;
  }
  .theme-option:hover { border-color: var(--accent); transform: translateY(-1px); }
  .theme-option.active { border-color: var(--accent); box-shadow: 0 0 0 2px rgba(217,70,239,0.24); }
  .theme-preview {
    height: 62px;
    border-radius: 9px;
    margin-bottom: 7px;
    position: relative;
    overflow: hidden;
    border: 1px solid rgba(255,255,255,0.14);
  }
  .theme-swatch-row {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 6px;
  }
  .accent-dot {
    width: 28px;
    height: 28px;
    border-radius: 999px;
    border: 2px solid transparent;
    cursor: pointer;
    transition: transform .14s, border-color .14s;
  }
  .accent-dot:hover { transform: scale(1.1); }
  .accent-dot.active { border-color: #fff; box-shadow: 0 0 0 2px var(--accent); }
  .thumb-item {
    position: relative;
    width: 86px;
    height: 54px;
    border-radius: 10px;
    overflow: hidden;
    border: 2px solid var(--border);
    cursor: pointer;
  }
  .thumb-item.active { border-color: var(--accent); }
  .thumb-item img { width: 100%; height: 100%; object-fit: cover; display: block; }
  .thumb-del {
    position: absolute;
    top: 2px;
    right: 2px;
    width: 18px;
    height: 18px;
    border-radius: 999px;
    border: none;
    background: rgba(0,0,0,0.72);
    color: #fff;
    font-size: 10px;
    cursor: pointer;
  }
  .dial-del {
    position: absolute;
    top: 7px;
    right: 7px;
    width: 22px;
    height: 22px;
    border-radius: 999px;
    border: 1px solid var(--border);
    background: var(--bg-elevated);
    color: var(--muted);
    cursor: pointer;
    display: none;
    align-items: center;
    justify-content: center;
    font-size: 11px;
  }
  .dial-tile:hover .dial-del { display: flex; }
  .dial-del:hover { color: var(--rose); border-color: var(--rose); }
  .dial-label {
    font-size: 13px;
    font-weight: 700;
    max-width: 100%;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .dial-domain {
    font-size: 11px;
    color: var(--muted);
    max-width: 100%;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    margin-top: -4px;
  }

  .start-footer {
    max-width: 1180px;
    width: 100%;
    margin: 16px auto 0;
    display: flex;
    justify-content: space-between;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
    font-size: 12px;
    color: var(--muted);
  }
  .start-footer span { display: inline-flex; align-items: center; gap: 6px; }

  .main-pane {
    flex: 1;
    min-width: 0;
    padding: 28px 36px 54px;
    max-width: 1180px;
  }
  .page-header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    margin-bottom: 22px;
  }
  .page-title {
    margin: 0;
    font-size: 26px;
    font-weight: 800;
    letter-spacing: -0.025em;
  }
  .page-sub {
    margin: 5px 0 0;
    font-size: 13.5px;
    color: var(--muted);
  }

  /* KPI BENTO ROW */
  .kpi-strip {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
    gap: 12px;
    margin-bottom: 20px;
  }
  .kpi-card {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 16px;
    padding: 14px 18px;
    display: flex;
    align-items: center;
    gap: 13px;
    box-shadow: var(--shadow), var(--inset-highlight);
  }
  .kpi-val { font-size: 21px; font-weight: 800; letter-spacing: -0.02em; }
  .kpi-lbl { font-size: 12px; font-weight: 600; color: var(--muted); }

  .toolbar-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 10px;
    margin-bottom: 18px;
  }
  .input-field {
    background: var(--card);
    border: 1px solid var(--border);
    color: var(--text);
    border-radius: 11px;
    padding: 10px 14px;
    font-size: 13.5px;
    outline: none;
    transition: border-color .15s, box-shadow .15s;
  }
  .input-field:focus { border-color: var(--accent); box-shadow: 0 0 0 3px rgba(59,130,246,0.14); }
  .search-flex { flex: 1; min-width: 220px; }

  .cards-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
    gap: 14px;
  }
  .card {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 18px;
    padding: 18px 20px;
    box-shadow: var(--shadow), var(--inset-highlight);
    display: flex;
    flex-direction: column;
    gap: 11px;
    transition: border-color .15s, transform .15s;
  }
  .card:hover { border-color: var(--border-strong); }

  .row-card {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 16px;
    padding: 15px 18px;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 14px;
    margin-bottom: 10px;
    box-shadow: var(--shadow), var(--inset-highlight);
    content-visibility: auto;
    contain-intrinsic-size: auto 72px;
    transition: border-color .15s, transform .14s;
  }
  .row-card:hover { border-color: var(--border-strong); }

  .pill {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 3px 10px;
    border-radius: 999px;
    font-size: 11.5px;
    font-weight: 700;
    background: var(--card-soft);
    color: var(--muted);
  }
  .pill.ok { background: rgba(5,150,105,0.14); color: var(--emerald); }
  .pill.warn { background: rgba(217,119,6,0.15); color: var(--amber); }
  .pill.bad { background: rgba(225,29,72,0.14); color: var(--rose); }
  .pill.accent { background: rgba(37,99,235,0.14); color: var(--accent); }

  /* SWITCH */
  .switch { position: relative; width: 44px; height: 24px; flex-shrink: 0; }
  .switch input { opacity: 0; width: 0; height: 0; }
  .slider {
    position: absolute;
    inset: 0;
    background: var(--card-soft);
    border: 1px solid var(--border);
    border-radius: 999px;
    cursor: pointer;
    transition: .18s;
  }
  .slider::before {
    content: "";
    position: absolute;
    width: 18px;
    height: 18px;
    left: 2px;
    top: 2px;
    border-radius: 50%;
    background: #fff;
    box-shadow: 0 2px 6px rgba(0,0,0,0.28);
    transition: .18s;
  }
  .switch input:checked + .slider { background: linear-gradient(135deg, var(--accent), var(--cyan)); border-color: transparent; }
  .switch input:checked + .slider::before { transform: translateX(20px); }

  /* PROGRESS */
  .prog-track {
    width: 100%;
    height: 7px;
    border-radius: 999px;
    background: var(--card-soft);
    overflow: hidden;
  }
  .prog-fill {
    height: 100%;
    border-radius: 999px;
    background: linear-gradient(90deg, var(--accent), var(--cyan));
    transition: width .2s;
  }

  /* SPEED TEST */
  .speed-hero {
    display: grid;
    grid-template-columns: minmax(320px, 410px) 1fr;
    gap: 20px;
    align-items: stretch;
  }
  .gauge-card {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 24px;
    padding: 26px 22px 22px;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    text-align: center;
    box-shadow: var(--shadow), var(--inset-highlight);
    position: relative;
  }
  .st-gauge-wrap {
    position: relative;
    width: 310px;
    height: 244px;
    display: flex;
    align-items: center;
    justify-content: center;
  }
  .st-center-readout {
    position: absolute;
    left: 0;
    right: 0;
    top: 132px;
    display: flex;
    flex-direction: column;
    align-items: center;
    pointer-events: none;
  }
  .st-phase-steps {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    margin-top: 14px;
    flex-wrap: wrap;
  }
  .st-step {
    font-size: 10.5px;
    font-weight: 800;
    letter-spacing: 0.06em;
    padding: 4px 10px;
    border-radius: 999px;
    border: 1px solid var(--border);
    background: var(--card-soft);
    color: var(--muted);
    transition: background .16s, color .16s, border-color .16s;
  }
  .st-step.active {
    background: rgba(59,130,246,0.16);
    border-color: var(--accent);
    color: var(--accent);
  }
  .st-step.done {
    background: rgba(16,185,129,0.14);
    border-color: rgba(16,185,129,0.42);
    color: var(--emerald);
  }
  .metrics-grid {
    display: grid;
    grid-template-columns: repeat(2, 1fr);
    gap: 12px;
    margin-bottom: 14px;
  }
  .metric-box {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 18px;
    padding: 15px 18px;
    box-shadow: var(--shadow), var(--inset-highlight);
  }
  .metric-lbl { font-size: 11.5px; font-weight: 700; color: var(--muted); text-transform: uppercase; letter-spacing: 0.04em; }
  .metric-val { font-size: 24px; font-weight: 800; margin-top: 5px; letter-spacing: -0.02em; }
  .diag-list {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 18px;
    padding: 16px 20px;
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(210px, 1fr));
    gap: 12px 18px;
    box-shadow: var(--shadow), var(--inset-highlight);
  }
  .diag-item small { display: block; font-size: 10.5px; color: var(--muted); font-weight: 700; text-transform: uppercase; letter-spacing: 0.05em; }
  .diag-item strong { font-size: 13.5px; word-break: break-word; }

  /* VELTO VPN TUNNEL COMMAND UI */
  .vpn-hero {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 18px;
    padding: 22px 24px;
    border-radius: 22px;
    background: var(--card);
    border: 1px solid var(--border);
    box-shadow: var(--shadow), var(--inset-highlight);
    margin-bottom: 16px;
  }
  .vpn-hero.connected {
    border-color: rgba(16,185,129,0.48);
    background: linear-gradient(135deg, rgba(16,185,129,0.12), var(--card) 58%);
  }
  .vpn-hero.connecting {
    border-color: rgba(245,158,11,0.46);
    background: linear-gradient(135deg, rgba(245,158,11,0.10), var(--card) 58%);
  }
  .vpn-hero.error {
    border-color: rgba(244,63,94,0.46);
    background: linear-gradient(135deg, rgba(244,63,94,0.10), var(--card) 58%);
  }
  .vpn-orb {
    width: 60px;
    height: 60px;
    border-radius: 18px;
    display: flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
    background: var(--card-soft);
    border: 1px solid var(--border);
  }
  .vpn-orb.connected { background: rgba(16,185,129,0.18); border-color: rgba(16,185,129,0.52); animation: veltoPulseRing 2.2s infinite; }
  .vpn-orb.connecting { background: rgba(245,158,11,0.18); border-color: rgba(245,158,11,0.52); animation: veltoAmberPulse 1.5s infinite; }
  .vpn-orb.error { background: rgba(244,63,94,0.16); border-color: rgba(244,63,94,0.48); }
  .vpn-compare {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
    gap: 12px;
    margin-bottom: 16px;
  }
  .vpn-server-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(215px, 1fr));
    gap: 10px;
  }
  .vpn-server-card {
    border: 1px solid var(--border);
    background: var(--card);
    color: var(--text);
    border-radius: 15px;
    padding: 13px 15px;
    text-align: left;
    cursor: pointer;
    box-shadow: var(--inset-highlight);
    transition: border-color .15s, transform .14s, background .15s;
  }
  .vpn-server-card:hover { border-color: var(--accent); transform: translateY(-2px); }
  .vpn-server-card.selected {
    border-color: var(--emerald);
    background: rgba(16,185,129,0.10);
  }
  .vpn-cc-pill {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    min-width: 34px;
    height: 24px;
    padding: 0 7px;
    border-radius: 8px;
    background: var(--card-soft);
    border: 1px solid var(--border);
    font-size: 11px;
    font-weight: 800;
    letter-spacing: 0.04em;
  }
  .vpn-server-card.selected .vpn-cc-pill {
    background: rgba(16,185,129,0.20);
    border-color: rgba(16,185,129,0.45);
    color: var(--emerald);
  }

  /* MODALS */
  .modal-backdrop {
    position: fixed;
    inset: 0;
    background: rgba(3, 7, 18, 0.65);
    backdrop-filter: blur(8px);
    display: none;
    align-items: center;
    justify-content: center;
    padding: 20px;
    z-index: 999;
  }
  .modal-backdrop.open { display: flex; }
  .modal-box {
    width: min(560px, 95vw);
    max-height: 90vh;
    overflow-y: auto;
    background: var(--bg-elevated);
    border: 1px solid var(--border);
    border-radius: 22px;
    padding: 24px 26px;
    box-shadow: 0 28px 70px rgba(0,0,0,0.52), var(--inset-highlight);
  }
  .form-group { display: flex; flex-direction: column; gap: 6px; margin-bottom: 14px; }
  .form-group label { font-size: 12.5px; font-weight: 700; color: var(--muted); }
  .code-area {
    font-family: 'Cascadia Code', 'Consolas', monospace;
    font-size: 12.5px;
    min-height: 110px;
    resize: vertical;
  }

  /* TOAST */
  #toast {
    position: fixed;
    right: 24px;
    bottom: 24px;
    background: var(--text);
    color: var(--bg);
    padding: 11px 18px;
    border-radius: 12px;
    font-size: 13px;
    font-weight: 700;
    box-shadow: 0 14px 32px rgba(0,0,0,0.34);
    opacity: 0;
    transform: translateY(10px);
    pointer-events: none;
    transition: opacity .2s, transform .2s;
    z-index: 1200;
  }
  #toast.show { opacity: 1; transform: translateY(0); }

  /* DESKTOP UI LAYOUT MODES (GLASS / ZEN / COCKPIT / CLASSIC) */
  .ui-pill-switcher {
    display: inline-flex;
    align-items: center;
    gap: 2px;
    padding: 3px;
    border-radius: 999px;
    background: var(--card);
    border: 1px solid var(--border);
    box-shadow: var(--inset-highlight);
  }
  .ui-pill-btn {
    border: none;
    background: transparent;
    color: var(--muted);
    border-radius: 999px;
    padding: 5px 11px;
    font-size: 11.5px;
    font-weight: 700;
    cursor: pointer;
    transition: background .15s, color .15s, box-shadow .15s;
  }
  .ui-pill-btn:hover { color: var(--text); }
  .ui-pill-btn.active {
    background: linear-gradient(135deg, var(--accent), var(--cyan));
    color: #fff;
    box-shadow: 0 3px 10px rgba(37,99,235,0.28);
  }

  /* Layout Preview Cards (Theme Studio & Settings) */
  .layout-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(156px, 1fr));
    gap: 10px;
    margin: 10px 0 18px;
  }
  .layout-option {
    border-radius: 14px;
    border: 1.5px solid var(--border);
    background: var(--card-soft);
    padding: 9px;
    cursor: pointer;
    text-align: left;
    color: var(--text);
    transition: border-color .15s, transform .15s, box-shadow .15s;
  }
  .layout-option:hover { border-color: var(--accent); transform: translateY(-1px); }
  .layout-option.active {
    border-color: var(--accent);
    box-shadow: 0 0 0 2px rgba(59,130,246,0.24);
  }
  .layout-wireframe {
    height: 60px;
    border-radius: 9px;
    margin-bottom: 8px;
    background: rgba(15,23,42,0.22);
    border: 1px solid var(--border);
    padding: 7px;
    display: flex;
    flex-direction: column;
    justify-content: center;
    gap: 4px;
    overflow: hidden;
  }
  body:not(.dark) .layout-wireframe { background: rgba(255,255,255,0.62); }
  .wf-bar { height: 7px; border-radius: 99px; background: var(--accent); opacity: 0.72; }
  .wf-row { display: flex; gap: 4px; }
  .wf-box { flex: 1; height: 14px; border-radius: 4px; background: var(--border-strong); opacity: 0.52; }

  /* UI: ARC ZEN FOCUS */
  body.ui-zen .velto-shell {
    --sb-width: 76px;
  }
  body.ui-zen .velto-shell.sb-expanded {
    --sb-width: 244px;
  }
  body.ui-zen .velto-sidebar {
    left: 12px;
    top: 12px;
    bottom: 12px;
    margin: 0;
    height: calc(100vh - 24px);
    border-radius: 20px;
    border: 1px solid var(--border);
    box-shadow: var(--shadow), var(--inset-highlight);
  }
  .zen-center {
    max-width: 720px;
    width: 100%;
    margin: auto;
    display: flex;
    flex-direction: column;
    align-items: center;
    text-align: center;
    gap: 18px;
    padding: 18px 0 28px;
  }
  .zen-clock {
    font-size: clamp(46px, 7vw, 72px);
    font-weight: 800;
    letter-spacing: -0.04em;
    line-height: 1;
    background: linear-gradient(135deg, var(--text) 35%, var(--accent) 80%, var(--cyan));
    -webkit-background-clip: text;
    -webkit-text-fill-color: transparent;
  }
  .zen-date {
    font-size: 13.5px;
    font-weight: 600;
    color: var(--muted);
    letter-spacing: 0.04em;
    text-transform: uppercase;
  }
  .zen-dock {
    display: flex;
    flex-wrap: wrap;
    justify-content: center;
    gap: 8px;
    padding: 7px 10px;
    border-radius: 999px;
    background: var(--card);
    border: 1px solid var(--border);
    box-shadow: var(--shadow), var(--inset-highlight);
  }
  .zen-dock-btn {
    border: 1px solid transparent;
    background: transparent;
    color: var(--text);
    border-radius: 999px;
    padding: 7px 13px;
    font-size: 12.5px;
    font-weight: 600;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    cursor: pointer;
    transition: background .15s, border-color .15s;
  }
  .zen-dock-btn:hover { background: var(--card-soft); border-color: var(--border); color: var(--accent); }

  /* UI: PRO COCKPIT HUD */
  body.ui-cockpit .card,
  body.ui-cockpit .row-card,
  body.ui-cockpit .kpi-card,
  body.ui-cockpit .metric-box,
  body.ui-cockpit .gauge-card,
  body.ui-cockpit .diag-list,
  body.ui-cockpit .quick-card,
  body.ui-cockpit .dial-tile {
    border-radius: 11px;
  }
  body.ui-cockpit .search-box {
    border-radius: 12px;
    width: 100%;
  }
  .cockpit-shell {
    max-width: 1220px;
    width: 100%;
    margin: 18px auto;
    display: grid;
    grid-template-columns: minmax(0, 1.55fr) minmax(300px, 1fr);
    gap: 18px;
    align-items: start;
  }
  .cockpit-panel {
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 13px;
    padding: 18px 20px;
    box-shadow: var(--shadow), var(--inset-highlight);
  }
  .hud-stat-grid {
    display: grid;
    grid-template-columns: repeat(2, 1fr);
    gap: 9px;
    margin: 12px 0;
  }
  .hud-stat-cell {
    background: var(--card-soft);
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 10px 12px;
  }
  .hud-stat-cell small {
    display: block;
    font-size: 10.5px;
    font-weight: 700;
    color: var(--muted);
    text-transform: uppercase;
    letter-spacing: 0.05em;
  }
  .hud-stat-cell strong {
    display: block;
    font-size: 16px;
    font-weight: 800;
    margin-top: 3px;
  }

  /* UI: CHROME CLEAN CLASSIC */
  body.ui-classic .theme-aurora-svg { opacity: 0.28; }
  body.ui-classic .dial-tile {
    background: transparent;
    border-color: transparent;
    box-shadow: none;
    backdrop-filter: none;
  }
  body.ui-classic .dial-tile:hover {
    background: var(--card);
    border-color: var(--border);
    box-shadow: var(--shadow);
  }
  body.ui-classic .classic-avatar {
    border-radius: 999px !important;
  }
  body.ui-classic .search-box {
    background: var(--bg-elevated);
    box-shadow: 0 6px 24px rgba(0,0,0,0.16);
  }

  @media (max-width: 980px) {
    .cockpit-shell { grid-template-columns: 1fr; }
  }
  @media (max-width: 900px) {
    .quick-tools { grid-template-columns: repeat(3, minmax(0, 1fr)); }
    .main-pane { padding: 22px 18px 40px; }
    .speed-hero { grid-template-columns: 1fr; }
  }
  @media (max-width: 720px) {
    .velto-shell { --sb-width: 54px; }
    .velto-shell.sb-expanded { --sb-width: 204px; }
    body.ui-zen .velto-shell { --sb-width: 66px; }
    body.ui-zen .velto-shell.sb-expanded { --sb-width: 216px; }
    .velto-sidebar { width: 54px; padding: 12px 6px; }
    .velto-sidebar.expanded { width: 204px; }
    .start-page { padding: 16px 18px 18px; }
  }
  @media (max-width: 560px) {
    .quick-tools { grid-template-columns: repeat(2, minmax(0, 1fr)); }
    .kbd-hint { display: none; }
  }
</style>
</head>
<body>
<div id="theme-backdrop" class="theme-backdrop"></div>
<div id="app"></div>
<div id="toast"></div>
<div id="modal-root" class="modal-backdrop"></div>
<div id="update-modal" class="modal-backdrop"></div>

<script>
(() => {
  let state = /*__VELTO_INITIAL_STATE__*/;
  let pwFilter = "";
  let pwRevealAll = false;
  let pwShownIds = new Set();
  let extFilter = "";
  let extDetailId = null;
  let dlFilter = "All";
  let bmFilter = "";
  let histFilter = "";
  let histGroupFilter = "ALL";
  let histDomainFilter = "";
  let startSuggestItems = [];
  let startSuggestIdx = -1;
  let startSuggestTimer = null;

  const send = (type, payload = {}) => {
    window.chrome.webview.postMessage(JSON.stringify({ type, ...payload }));
  };
  window.send = send;

  const esc = (s) => String(s ?? "").replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));

  const toast = (msg) => {
    const el = document.getElementById("toast");
    el.textContent = msg;
    el.classList.add("show");
    clearTimeout(window.__toastT);
    window.__toastT = setTimeout(() => el.classList.remove("show"), 2600);
  };

  const copyText = async (txt, label) => {
    try { await navigator.clipboard.writeText(txt); toast(label + " copied!"); }
    catch { send("velto_copy", { text: txt }); toast(label + " copied!"); }
  };

  let svgSeq = 0;
  const veltoBrandSvg = (px = 42, withBadge = true) => {
    const gid = `vg-${++svgSeq}`;
    const badge = withBadge ? `<rect x="2" y="2" width="60" height="60" rx="16" fill="#0B1220" stroke="rgba(255,255,255,0.12)" stroke-width="1.5"/>` : "";
    return `<svg width="${px}" height="${px}" viewBox="0 0 64 64" fill="none">
      <defs>
        <linearGradient id="${gid}" x1="8" y1="56" x2="56" y2="8" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stop-color="#2563EB"/>
          <stop offset="100%" stop-color="#06D6F2"/>
        </linearGradient>
      </defs>
      ${badge}
      <circle cx="32" cy="32" r="20" stroke="url(#${gid})" stroke-width="5.2" stroke-linecap="round"/>
      <polygon points="43.5,20.5 27.5,27.5 36.5,36.5" fill="url(#${gid})"/>
      <polygon points="20.5,43.5 27.5,27.5 36.5,36.5" fill="#06D6F2" fill-opacity="0.45"/>
      <line x1="24" y1="40" x2="40" y2="24" stroke="#FFFFFF" stroke-width="2.5" stroke-linecap="round"/>
      <circle cx="32" cy="32" r="2.6" fill="#FFFFFF"/>
    </svg>`;
  };

  const iconSvg = (name, size = 17, color = "currentColor") => {
    const map = {
      key: `<circle cx="7.5" cy="15.5" r="5.5"/><path d="m21 2-9.6 9.6"/><path d="m15.5 7.5 3 3L22 7l-3-3"/>`,
      ext: `<path d="M19.44 7.85c-.05.32.06.65.29.88l1.57 1.57c.47.47.7 1.09.7 1.7s-.23 1.23-.7 1.7l-1.61 1.61a.98.98 0 0 1-.84.28c-.47-.07-.8-.48-.97-.93a2.5 2.5 0 1 0-3.21 3.21c.45.17.85.5.92.97a.98.98 0 0 1-.28.84l-1.61 1.61a2.4 2.4 0 0 1-3.41 0l-1.57-1.57a1.03 1.03 0 0 0-.88-.29c-.49.07-.84.5-1.02.97a2.5 2.5 0 1 1-3.24-3.24c.46-.18.89-.53.97-1.02.07-.32-.04-.65-.29-.88L2.7 13.7A2.4 2.4 0 0 1 2 12c0-.62.24-1.23.71-1.7L4.23 8.77c.24-.24.58-.35.92-.3.51.08.87.53 1.07 1.01a2.5 2.5 0 1 0 3.26-3.26c-.48-.2-.93-.56-1.01-1.07-.05-.34.06-.68.3-.92L10.3 2.7A2.4 2.4 0 0 1 12 2c.62 0 1.23.24 1.7.71l1.57 1.57c.23.23.56.34.88.29.49-.07.84-.5 1.02-.97a2.5 2.5 0 1 1 3.24 3.24c-.46.18-.89.53-.97 1.01Z"/>`,
      dl: `<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/>`,
      bm: `<polygon points="12 2 15.09 8.26 22 9.27 17 14.14 18.18 21.02 12 17.77 5.82 21.02 7 14.14 2 9.27 8.91 8.26 12 2"/>`,
      hist: `<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l4 2"/>`,
      speed: `<path d="m12 14 4-4"/><path d="M3.34 19a10 10 0 1 1 17.32 0"/>`,
      gear: `<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.85 1 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1Z"/>`,
      home: `<path d="M3 10.5 12 3l9 7.5"/><path d="M5 10v10h14V10"/>`,
      shield: `<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10Z"/><path d="m9 12 2 2 4-4"/>`,
      search: `<circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>`,
      plus: `<line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/>`,
      eye: `<path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8Z"/><circle cx="12" cy="12" r="3"/>`,
      copy: `<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>`,
      trash: `<polyline points="3 6 5 6 21 6"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>`,
      update: `<path d="M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/><path d="M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16"/><path d="M16 16h5v5"/>`,
      desktop: `<rect x="2" y="3" width="20" height="14" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/>`,
      sun: `<circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="m17.66 17.66 1.41 1.41"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.34 17.66-1.41 1.41"/><path d="m19.07 4.93-1.41 1.41"/>`,
      moon: `<path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/>`,
      palette: `<circle cx="13.5" cy="6.5" r=".5" fill="currentColor"/><circle cx="17.5" cy="10.5" r=".5" fill="currentColor"/><circle cx="8.5" cy="7.5" r=".5" fill="currentColor"/><circle cx="6.5" cy="12.5" r=".5" fill="currentColor"/><path d="M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.926 0 1.648-.746 1.648-1.688 0-.437-.18-.835-.437-1.125-.29-.289-.438-.652-.438-1.125a1.64 1.64 0 0 1 1.668-1.668h1.996c3.051 0 5.555-2.503 5.555-5.554C21.965 6.012 17.461 2 12 2Z"/>`,
      upload: `<rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8.5" cy="8.5" r="1.5"/><path d="m21 15-5-5L5 21"/>`,
      cpu: `<rect x="4" y="4" width="16" height="16" rx="2"/><rect x="9" y="9" width="6" height="6"/><path d="M15 2v2"/><path d="M15 20v2"/><path d="M2 15h2"/><path d="M20 15h2"/><path d="M9 2v2"/><path d="M9 20v2"/><path d="M2 9h2"/><path d="M20 9h2"/>`,
      lock: `<rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>`,
      unlock: `<rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 9.9-1"/>`,
      sidebar: `<rect x="3" y="3" width="18" height="18" rx="3"/><line x1="9" y1="3" x2="9" y2="21"/>`,
      user: `<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>`,
      cloud: `<path d="M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z"/>`,
      folder: `<path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/>`,
      refresh: `<path d="M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/><path d="M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16"/><path d="M16 16h5v5"/>`,
      pin: `<path d="M12 17v5"/><path d="M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z"/>`,
      pinFilled: `<path fill="currentColor" d="M16 2a2 2 0 0 1 0 4 1 1 0 0 0-1 1v3.76a2 2 0 0 0 1.11 1.79l1.78.9A2 2 0 0 1 19 15.24V16a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-.76a2 2 0 0 1 1.11-1.79l1.78-.9A2 2 0 0 0 9 10.76V7a1 1 0 0 0-1-1 2 2 0 0 1 0-4h8Z"/><path d="M12 17v5"/>`,
      vpn: `<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10Z"/><rect x="9" y="11" width="6" height="5" rx="1"/><path d="M10 11V9a2 2 0 1 1 4 0v2"/>`,
      fakefill: `<rect x="3" y="4" width="13" height="16" rx="2"/><line x1="6" y1="9" x2="13" y2="9"/><line x1="6" y1="13" x2="11" y2="13"/><path d="m14 19 7-7"/><path d="M19 4v4M17 6h4"/>`
    };
    return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="${color}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${map[name] || ""}</svg>`;
  };

  const fmtSavedBytes = (bytes) => {
    const b = Number(bytes || 0);
    if (b < 1024) return b + " B";
    if (b < 1024 * 1024) return (b / 1024).toFixed(1) + " KB";
    if (b < 1024 * 1024 * 1024) return (b / (1024 * 1024)).toFixed(2) + " MB";
    return (b / (1024 * 1024 * 1024)).toFixed(2) + " GB";
  };

  const hostOf = (url) => {
    try { return new URL(url).hostname.toLowerCase().replace(/^www\./, "").replace(/^m\./, ""); }
    catch { return ""; }
  };

  const brandBadge = (title, url) => {
    const host = hostOf(url);
    const u = (url || "").toLowerCase();

    if (host.includes("chromewebstore") || u.includes("chrome.google.com/webstore")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:linear-gradient(135deg,#2563eb,#10b981);display:flex;align-items:center;justify-content:center;color:#fff;box-shadow:0 6px 14px rgba(37,99,235,0.28)">${iconSvg("ext", 22, "#fff")}</div>`;
    }
    if (host === "google.com" || host.endsWith(".google.com")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#fff;border:1px solid #e2e8f0;display:flex;align-items:center;justify-content:center">
        <svg width="24" height="24" viewBox="0 0 24 24">
          <path fill="#4285F4" d="M23.49 12.27c0-.79-.07-1.54-.19-2.27H12v4.51h6.47c-.29 1.48-1.14 2.73-2.4 3.58v3h3.86c2.26-2.09 3.56-5.17 3.56-8.82z"/>
          <path fill="#34A853" d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.86-3c-1.08.72-2.45 1.16-4.07 1.16-3.13 0-5.78-2.11-6.73-4.96H1.29v3.09C3.26 21.3 7.31 24 12 24z"/>
          <path fill="#FBBC05" d="M5.27 14.29c-.25-.72-.38-1.49-.38-2.29s.14-1.57.38-2.29V6.62H1.29C.47 8.24 0 10.06 0 12s.47 3.76 1.29 5.38l3.98-3.09z"/>
          <path fill="#EA4335" d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.7 1.29 6.62l3.98 3.09c.95-2.85 3.6-4.96 6.73-4.96z"/>
        </svg>
      </div>`;
    }
    if (host === "youtube.com" || host.endsWith(".youtube.com") || host === "youtu.be") {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#FF0000;display:flex;align-items:center;justify-content:center;box-shadow:0 6px 14px rgba(255,0,0,0.24)">
        <svg width="22" height="22" viewBox="0 0 24 24"><polygon points="7,4 20,12 7,20" fill="#FFFFFF"/></svg>
      </div>`;
    }
    if (host === "github.com" || host.endsWith(".github.com")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#161B22;border:1px solid rgba(255,255,255,0.14);display:flex;align-items:center;justify-content:center">
        <svg width="24" height="24" viewBox="0 0 24 24" fill="#FFFFFF"><path d="M12 .5C5.65.5.5 5.65.5 12c0 5.08 3.29 9.39 7.86 10.91.57.11.78-.25.78-.55v-2.17c-3.2.7-3.87-1.36-3.87-1.36-.52-1.33-1.28-1.68-1.28-1.68-1.05-.72.08-.7.08-.7 1.16.08 1.77 1.19 1.77 1.19 1.03 1.77 2.7 1.26 3.36.96.1-.75.4-1.26.73-1.55-2.55-.29-5.24-1.28-5.24-5.68 0-1.25.45-2.28 1.19-3.08-.12-.29-.52-1.46.11-3.04 0 0 .97-.31 3.17 1.18a10.9 10.9 0 0 1 5.78 0c2.2-1.49 3.16-1.18 3.16-1.18.63 1.58.23 2.75.11 3.04.74.8 1.19 1.83 1.19 3.08 0 4.41-2.69 5.39-5.25 5.67.41.36.78 1.06.78 2.14v3.17c0 .31.21.67.79.55A11.51 11.51 0 0 0 23.5 12C23.5 5.65 18.35.5 12 .5z"/></svg>
      </div>`;
    }
    if (host.includes("wikipedia.org")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#F8FAFC;border:1px solid #CBD5E1;display:flex;align-items:center;justify-content:center;font-family:Georgia,serif;font-weight:800;font-size:22px;color:#0F172A">W</div>`;
    }
    if (host.includes("reddit.com")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#FF4500;display:flex;align-items:center;justify-content:center;color:#fff;font-weight:900;font-size:20px">r/</div>`;
    }
    if (host.includes("stackoverflow.com")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#2B2D30;display:flex;align-items:center;justify-content:center;color:#F48024;font-weight:900;font-size:18px">SO</div>`;
    }
    if (host === "x.com" || host === "twitter.com") {
      return `<div style="width:44px;height:44px;border-radius:14px;background:#090D16;border:1px solid rgba(255,255,255,0.14);display:flex;align-items:center;justify-content:center;color:#fff;font-weight:800;font-size:21px">𝕏</div>`;
    }
    if (host.includes("instagram.com")) {
      return `<div style="width:44px;height:44px;border-radius:14px;background:linear-gradient(135deg,#F58529,#DD2A7B,#8134AF);display:flex;align-items:center;justify-content:center;color:#fff;font-weight:800;font-size:18px">IG</div>`;
    }

    const ch = esc((title || host || "V").trim().slice(0, 2).toUpperCase());
    if (host) {
      const fav = `https://www.google.com/s2/favicons?domain=${encodeURIComponent(host)}&sz=128`;
      return `<div style="width:44px;height:44px;border-radius:14px;background:linear-gradient(135deg,rgba(37,99,235,0.16),rgba(6,182,212,0.16));border:1px solid rgba(59,130,246,0.28);display:flex;align-items:center;justify-content:center;overflow:hidden">
        <img src="${fav}" width="26" height="26" style="border-radius:6px;object-fit:contain" onerror="this.style.display='none';this.nextElementSibling.style.display='block'" />
        <span style="display:none;font-weight:800;font-size:16px;color:var(--accent)">${ch}</span>
      </div>`;
    }
    return `<div style="width:44px;height:44px;border-radius:14px;background:linear-gradient(135deg,rgba(37,99,235,0.18),rgba(6,182,212,0.18));color:var(--accent);display:flex;align-items:center;justify-content:center;font-weight:800;font-size:16px">${ch}</div>`;
  };

  const strengthOf = (pw) => {
    if (!pw || pw.length < 8) return { label: "Weak", cls: "bad" };
    let score = 0;
    if (pw.length >= 12) score++;
    if (/[A-Z]/.test(pw)) score++;
    if (/[0-9]/.test(pw)) score++;
    if (/[^A-Za-z0-9]/.test(pw)) score++;
    return score >= 3 ? { label: "Strong", cls: "ok" } : { label: "Fair", cls: "warn" };
  };

  const greetingText = () => {
    const h = new Date().getHours();
    if (h < 12) return "Good morning";
    if (h < 18) return "Good afternoon";
    return "Good evening";
  };

  const THEME_PRESETS = [
    { id: "aurora", name: "Aurora Nebula", sub: "Violet & cyan clouds", grad: "linear-gradient(135deg,#0f1636,#6d28d9 48%,#06b6d4)", dark: true },
    { id: "glass_gradient", name: "Glass Gradient", sub: "Frosted translucent glass", grad: "linear-gradient(135deg,#0ea5e9,#8b5cf6 52%,#ec4899)", dark: true },
    { id: "obsidian", name: "Obsidian Night", sub: "Deep sapphire", grad: "linear-gradient(135deg,#070b14,#1e3a8a 52%,#06b6d4)", dark: true },
    { id: "cyberpunk", name: "Cyber Sunset", sub: "Crimson & gold", grad: "linear-gradient(135deg,#13081f,#be123c 50%,#f59e0b)", dark: true },
    { id: "emerald", name: "Emerald Aurora", sub: "Pine & northern lights", grad: "linear-gradient(135deg,#05110f,#059669 52%,#06d6f2)", dark: true },
    { id: "crimson", name: "Crimson Eclipse", sub: "Ruby & violet dusk", grad: "linear-gradient(135deg,#12090e,#dc2626 50%,#7c3aed)", dark: true },
    { id: "daylight", name: "Daylight Glass", sub: "Clean luminous sky", grad: "linear-gradient(135deg,#f3f7ff,#bfdbfe 52%,#67e8f9)", dark: false }
  ];

  const UI_LAYOUTS = [
    { id: "glass", name: "Aurora Glass", sub: "Frosted Bento workspace" },
    { id: "zen", name: "Arc Zen Focus", sub: "Live clock & floating dock" },
    { id: "cockpit", name: "Pro Cockpit HUD", sub: "Split command & live speed" },
    { id: "classic", name: "Chrome Classic", sub: "Clean search & shortcuts" }
  ];

  const ACCENT_PRESETS = [
    { id: "auto", label: "Theme Auto", c1: "var(--accent)", c2: "var(--cyan)" },
    { id: "aurora", label: "Aurora Pink", c1: "#d946ef", c2: "#06d6f2" },
    { id: "blue", label: "Electric Blue", c1: "#3b82f6", c2: "#06d6f2" },
    { id: "emerald", label: "Emerald Teal", c1: "#10b981", c2: "#06d6f2" },
    { id: "rose", label: "Cyber Rose", c1: "#f43f5e", c2: "#a855f7" },
    { id: "amber", label: "Solar Gold", c1: "#f59e0b", c2: "#f43f5e" },
    { id: "violet", label: "Royal Violet", c1: "#8b5cf6", c2: "#38bdf8" }
  ];

  const ACCENT_MAP = {
    aurora: ["#d946ef", "#06d6f2"],
    blue: ["#3b82f6", "#06d6f2"],
    emerald: ["#10b981", "#06d6f2"],
    rose: ["#f43f5e", "#a855f7"],
    amber: ["#f59e0b", "#f43f5e"],
    violet: ["#8b5cf6", "#38bdf8"]
  };

  const wallpaperUrlFor = (fname) => {
    if (!fname) return "";
    if (fname === state.customWallpaperFile && state.customWallpaperUrl) return state.customWallpaperUrl;
    return `https://velto.themes/${encodeURIComponent(fname)}`;
  };

  const renderBackdropLayer = () => {
    const bd = document.getElementById("theme-backdrop");
    if (!bd) return;
    const activeSrc = state.customWallpaperUrl || state.customWallpaperDataUri;
    const isCustomPhoto = state.themeId === "custom" && !!activeSrc && !state.isIncognito;
    const blur = Math.max(0, Math.min(24, state.wallpaperBlurPx || 0));
    const dim = Math.max(10, Math.min(85, state.wallpaperDimPercent ?? 32)) / 100;

    if (isCustomPhoto) {
      const veilColor = state.darkMode
        ? `linear-gradient(180deg, rgba(6,9,18,${(dim * 0.88).toFixed(2)}) 0%, rgba(8,10,20,${Math.min(0.88, dim + 0.14).toFixed(2)}) 100%)`
        : `linear-gradient(180deg, rgba(244,248,255,${Math.min(0.86, dim * 0.72 + 0.25).toFixed(2)}) 0%, rgba(232,240,252,${Math.min(0.92, dim * 0.78 + 0.32).toFixed(2)}) 100%)`;
      const fallback = state.customWallpaperDataUri && state.customWallpaperDataUri !== activeSrc ? state.customWallpaperDataUri : "";
      bd.innerHTML = `
        <img class="theme-photo" src="${esc(activeSrc)}" data-fallback="${esc(fallback)}" onerror="if(this.dataset.fallback && this.src!==this.dataset.fallback){this.src=this.dataset.fallback;}" style="filter:blur(${blur}px) saturate(1.1)" alt="" />
        <div class="theme-veil" style="background:${veilColor}"></div>
      `;
      return;
    }

    const showStars = !!(state.darkMode || state.isIncognito || state.themeId !== "daylight");
    bd.innerHTML = `
      <svg class="theme-aurora-svg" viewBox="0 0 1440 900" preserveAspectRatio="xMidYMid slice">
        <defs>
          <radialGradient id="cloudL" cx="25%" cy="35%" r="55%">
            <stop offset="0%" stop-color="var(--cyan)" stop-opacity="${showStars ? "0.35" : "0.24"}"/>
            <stop offset="100%" stop-color="var(--cyan)" stop-opacity="0"/>
          </radialGradient>
          <radialGradient id="cloudR" cx="72%" cy="32%" r="52%">
            <stop offset="0%" stop-color="var(--accent)" stop-opacity="${showStars ? "0.44" : "0.20"}"/>
            <stop offset="100%" stop-color="var(--accent)" stop-opacity="0"/>
          </radialGradient>
          <linearGradient id="ribbon" x1="0%" y1="100%" x2="100%" y2="0%">
            <stop offset="0%" stop-color="var(--cyan)" stop-opacity="0.22"/>
            <stop offset="50%" stop-color="var(--accent)" stop-opacity="0.34"/>
            <stop offset="100%" stop-color="var(--glow2)" stop-opacity="0.20"/>
          </linearGradient>
        </defs>
        <rect width="1440" height="900" fill="url(#cloudL)"/>
        <rect width="1440" height="900" fill="url(#cloudR)"/>
        <path d="M-80,690 C240,460 520,210 880,290 C1160,350 1320,110 1560,180 L1560,920 L-80,920 Z" fill="url(#ribbon)"/>
        <ellipse cx="220" cy="830" rx="420" ry="180" fill="rgba(255,255,255,${showStars ? "0.06" : "0.45"})"/>
        <ellipse cx="1220" cy="840" rx="460" ry="200" fill="rgba(255,255,255,${showStars ? "0.06" : "0.45"})"/>
        <ellipse cx="720" cy="880" rx="520" ry="160" fill="rgba(255,255,255,${showStars ? "0.05" : "0.42"})"/>
        ${showStars ? `
          <circle cx="190" cy="140" r="1.8" fill="#fff" opacity="0.65"/>
          <circle cx="420" cy="95" r="1.4" fill="#fff" opacity="0.5"/>
          <circle cx="670" cy="180" r="2.1" fill="#fff" opacity="0.6"/>
          <circle cx="960" cy="110" r="1.6" fill="#fff" opacity="0.7"/>
          <circle cx="1180" cy="175" r="2.2" fill="#fff" opacity="0.55"/>
          <circle cx="1310" cy="80" r="1.5" fill="#fff" opacity="0.6"/>
          <circle cx="310" cy="390" r="1.5" fill="#fff" opacity="0.4"/>
          <circle cx="1120" cy="420" r="1.8" fill="#fff" opacity="0.45"/>
        ` : ""}
      </svg>
    `;
  };

  const activeLayoutId = () => {
    const raw = (state.uiLayoutId || "glass").toLowerCase();
    return ["glass", "zen", "cockpit", "classic"].includes(raw) ? raw : "glass";
  };

  const applyBodyClass = () => {
    const tid = (state.themeId || "aurora").toLowerCase();
    const lid = activeLayoutId();
    const isLightTheme = tid === "daylight" || (!state.darkMode && (tid === "custom" || tid === "obsidian" || tid === "glass_gradient"));
    const useDark = state.isIncognito || (!isLightTheme && (state.darkMode || tid !== "daylight"));
    document.body.classList.toggle("dark", useDark);
    document.body.classList.toggle("incognito", !!state.isIncognito);
    ["aurora", "glass_gradient", "obsidian", "cyberpunk", "emerald", "crimson", "daylight", "custom"].forEach(k => {
      document.body.classList.toggle("theme-" + k, tid === k && !state.isIncognito);
    });
    ["glass", "zen", "cockpit", "classic"].forEach(k => {
      document.body.classList.toggle("ui-" + k, lid === k);
    });

    const preset = ACCENT_MAP[(state.accentPreset || "auto").toLowerCase()];
    if (preset && !state.isIncognito) {
      document.body.style.setProperty("--accent", preset[0]);
      document.body.style.setProperty("--cyan", preset[1]);
    } else {
      document.body.style.removeProperty("--accent");
      document.body.style.removeProperty("--cyan");
    }
    renderBackdropLayer();
  };

  const closeModal = () => {
    const m = document.getElementById("modal-root");
    m.classList.remove("open");
    m.innerHTML = "";
  };

  const openModal = (html) => {
    const m = document.getElementById("modal-root");
    m.innerHTML = `<div class="modal-box">${html}</div>`;
    m.classList.add("open");
    m.onclick = (e) => { if (e.target === m) closeModal(); };
  };

  const renderTelemetryStrip = (t) => {
    const pt = t || state.pcTelemetry || { cpuPercent: 8, ramUsedGb: 4.1, ramTotalGb: 16, batteryPercent: 100, hasBattery: false, isCharging: true, isOnline: true, localTimeLabel: "" };
    const sh = state.shieldStats || { adsBlocked: 0, youTubeAdsBlocked: 0, trackersBlocked: 0, totalBlocked: 0, savedBytes: 0, topDomains: [] };
    const totalBlocked = (sh.totalBlocked ?? ((sh.adsBlocked || 0) + (sh.youTubeAdsBlocked || 0) + (sh.trackersBlocked || 0)));
    const batChip = pt.hasBattery ? `<span class="tele-chip">🔋 ${pt.batteryPercent}%${pt.isCharging ? " ⚡" : ""}</span>` : `<span class="tele-chip">⚡ AC Power</span>`;
    return `
      <span class="tele-chip ok" style="cursor:pointer" onclick="window.__openShieldStatsModal()">${iconSvg("shield", 12, "currentColor")} Shield ${totalBlocked} (${fmtSavedBytes(sh.savedBytes)} saved)</span>
      <span class="tele-chip">${iconSvg("key", 12, "currentColor")} Vault Active</span>
      <span class="tele-chip">${iconSvg("cpu", 12, "currentColor")} CPU ${pt.cpuPercent}%</span>
      <span class="tele-chip">RAM ${Number(pt.ramUsedGb || 0).toFixed(1)} GB</span>
      ${batChip}
      <span class="tele-chip ${pt.isOnline ? "ok" : ""}">● ${pt.isOnline ? "Online" : "Offline"} · ${esc(pt.localTimeLabel || "")}</span>
    `;
  };

  const isSidebarExpanded = () => !!state.sidebarExpanded;

  const renderUnifiedSidebar = () => {
    const expanded = isSidebarExpanded();
    const hasUpdate = !!(state.releaseInfo && state.releaseInfo.isUpdateAvailable);
    const cur = (state.route === "incognito") ? "start" : state.route;
    const vaultBadge = ((state.vaultHasPin || state.vaultUseSystemLock) && !state.vaultUnlocked) ? "Locked" : (state.passwords.length || "");
    const sh = state.shieldStats || {};
    const shieldTotal = sh.totalBlocked ?? ((sh.adsBlocked || 0) + (sh.youTubeAdsBlocked || 0) + (sh.trackersBlocked || 0));
    const acc = state.account || {};
    const navItems = [
      { id: "start", label: "Start Page", icon: "home", badge: "" },
      { id: "shield", label: "Velto Shield", icon: "shield", badge: shieldTotal > 0 ? shieldTotal : "" },
      { id: "passwords", label: "Passwords", icon: "key", badge: vaultBadge },
      { id: "extensions", label: "Extensions", icon: "ext", badge: state.extensions.filter(e => e.enabled).length || "" },
      { id: "downloads", label: "Downloads", icon: "dl", badge: state.downloads.length || "" },
      { id: "bookmarks", label: "Bookmarks", icon: "bm", badge: state.bookmarks.length || "" },
      { id: "history", label: "History", icon: "hist", badge: state.history.length || "" },
      { id: "vpn", label: "Velto VPN", icon: "shield", badge: (state.vpn && state.vpn.status === "connected" && state.vpn.isExitRelayActive) ? state.vpn.countryCode : "" },
      { id: "speedtest", label: "Speed Test", icon: "speed", badge: "" },
      { id: "settings", label: "Settings", icon: "gear", badge: "" }
    ];

    return `
      <aside class="velto-sidebar ${expanded ? "expanded" : "compact"}" aria-label="Velto navigation">
        <div class="sb-header-row">
          <div class="sb-brand-trigger" onclick="window.__nav('velto://start')" title="Velto-Browser Start">
            ${veltoBrandSvg(30, true)}
            <div class="sb-brand-meta">
              <div class="sb-brand-name">Velto-Browser</div>
              <div class="sb-brand-sub">${state.isIncognito ? "Incognito Window" : "Desktop Suite"}</div>
            </div>
          </div>
          <button class="sb-toggle-btn" title="${expanded ? "Collapse Sidebar" : "Expand Sidebar"}" onclick="window.__toggleSidebar()">
            ${iconSvg("sidebar", 16, "currentColor")}
          </button>
        </div>

        ${navItems.map(n => `
          <button class="sb-nav-item ${cur === n.id ? "active" : ""}" title="${n.label}" data-route="velto://${n.id}" onclick="window.__nav(this.dataset.route)">
            ${iconSvg(n.icon, 16, "currentColor")}
            <span class="sb-nav-label">${n.label}</span>
            ${n.badge !== "" ? `<span id="sb-badge-${n.id}" class="sb-nav-badge">${esc(n.badge)}</span>` : `<span id="sb-badge-${n.id}" class="sb-nav-badge" style="display:none"></span>`}
          </button>
        `).join("")}

        <div class="sb-divider"></div>
        <button class="sb-nav-item" title="UI Styles & Theme Studio" onclick="window.__openThemeStudio()" style="color:var(--accent)">
          ${iconSvg("palette", 16, "var(--accent)")}
          <span class="sb-nav-label">UI &amp; Themes</span>
        </button>

        <div class="sb-bottom">
          <button class="sb-nav-item" title="${acc.isSignedIn ? "Synced: " + esc(acc.email) : "Sign in with Google for Cloud Sync"}" onclick="${acc.isSignedIn ? "window.__nav('velto://settings')" : "send('velto_auth_signin')"}" style="color:${acc.isSignedIn ? "var(--emerald)" : "var(--text)"}">
            ${iconSvg(acc.isSignedIn ? "cloud" : "user", 16, "currentColor")}
            <span class="sb-nav-label">${acc.isSignedIn ? esc(acc.displayName || acc.email || "Google Sync") : "Google Sign-In"}</span>
          </button>
          <button class="sb-nav-item" title="Switch Light / Dark Appearance" onclick="send('velto_toggle_theme')">
            ${iconSvg(state.darkMode ? "sun" : "moon", 16, "currentColor")}
            <span class="sb-nav-label">${state.darkMode ? "Light Theme" : "Dark Theme"}</span>
          </button>
          <button class="sb-nav-item" title="Check & Install Updates In-App" onclick="send('velto_open_update_modal')" style="color:${hasUpdate ? "var(--cyan)" : "var(--muted)"}">
            ${iconSvg("update", 16, "currentColor")}
            <span class="sb-nav-label">${hasUpdate ? "Update Ready" : "v" + esc(state.currentVersion)}</span>
          </button>
        </div>
      </aside>
    `;
  };

  const renderCockpitHudPanel = () => {
    const s = state.speedTest || {};
    const d = state.diagnostics || {};
    const pt = state.pcTelemetry || { cpuPercent: 8, ramUsedGb: 4.1, ramTotalGb: 16, batteryPercent: 100, hasBattery: false, isCharging: true, isOnline: true };
    const dlTxt = s.downloadMbps > 0 ? s.downloadMbps.toFixed(1) + " Mbps" : "-- Mbps";
    const ulTxt = s.uploadMbps > 0 ? s.uploadMbps.toFixed(1) + " Mbps" : "-- Mbps";
    const pingTxt = s.pingMs > 0 ? s.pingMs.toFixed(0) + " ms" : "-- ms";
    return `
      <div class="cockpit-panel">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:6px">
          <div style="display:flex;align-items:center;gap:8px">
            <div class="quick-icon" style="width:32px;height:32px;border-radius:9px;background:rgba(52,211,153,0.16)">${iconSvg("speed", 16, "var(--emerald)")}</div>
            <div>
              <div style="font-weight:800;font-size:14px">Live Network &amp; System HUD</div>
              <div id="hud-st-phase" style="font-size:11px;color:var(--muted)">${esc(s.phase || "Ready for speed test")}</div>
            </div>
          </div>
          <button class="btn-soft" style="padding:5px 10px;font-size:11.5px" onclick="window.__nav('velto://speedtest')">Full View</button>
        </div>

        <div class="hud-stat-grid">
          <div class="hud-stat-cell"><small>Download</small><strong id="hud-st-dl" style="color:var(--accent)">${dlTxt}</strong></div>
          <div class="hud-stat-cell"><small>Upload</small><strong id="hud-st-ul" style="color:var(--emerald)">${ulTxt}</strong></div>
          <div class="hud-stat-cell"><small>Ping / Jitter</small><strong id="hud-st-ping">${pingTxt}</strong></div>
          <div class="hud-stat-cell"><small>PC CPU · RAM</small><strong>${pt.cpuPercent}% · ${Number(pt.ramUsedGb || 0).toFixed(1)}G</strong></div>
        </div>

        <div style="display:flex;flex-direction:column;gap:5px;font-size:12px;color:var(--muted);background:var(--card-soft);border:1px solid var(--border);border-radius:10px;padding:10px 12px;margin-bottom:12px">
          <div style="display:flex;justify-content:space-between;gap:8px"><span>Public IP</span><strong style="color:var(--text)">${esc(d.publicIp || "Detecting...")}</strong></div>
          <div style="display:flex;justify-content:space-between;gap:8px"><span>Interface</span><strong style="color:var(--text)">${esc(d.interfaceName || "Adapter")}</strong></div>
          <div style="display:flex;justify-content:space-between;gap:8px"><span>Edge Server</span><strong style="color:var(--text)">${esc(d.server || "Cloudflare Anycast")}</strong></div>
        </div>

        <div style="display:flex;gap:8px">
          ${s.isRunning
            ? `<button class="btn-danger" style="flex:1;justify-content:center" onclick="send('velto_speedtest_stop')">Stop Test</button>`
            : `<button class="btn-primary" style="flex:1;justify-content:center" onclick="send('velto_speedtest_start')">${iconSvg("speed", 14, "#fff")} Quick Speed Test</button>`}
          <button class="btn-soft" onclick="window.__openThemeStudio()" title="Customize UI & Wallpaper">${iconSvg("palette", 14, "currentColor")}</button>
        </div>
      </div>
    `;
  };

  const formatZenTime = () => {
    const now = new Date();
    return now.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  };
  const formatZenDate = () => {
    const now = new Date();
    return now.toLocaleDateString([], { weekday: "long", month: "long", day: "numeric" });
  };

  const renderStartPage = () => {
    const layoutId = activeLayoutId();
    const activeExt = state.extensions.filter(e => e.enabled).length;
    const hasUpdate = !!(state.releaseInfo && state.releaseInfo.isUpdateAvailable);
    const activeThemeObj = THEME_PRESETS.find(t => t.id === state.themeId) || { name: state.themeId === "custom" ? "Custom Image" : "Aurora Nebula" };
    const vaultLabel = ((state.vaultHasPin || state.vaultUseSystemLock) && !state.vaultUnlocked)
      ? "Vault Locked"
      : `${state.passwords.length} Saved Logins`;

    const dialHtml = state.bookmarks.slice(0, 11).map(b => `
      <div class="dial-tile" data-url="${esc(b.url)}" onclick="window.__nav(this.dataset.url)">
        <button class="dial-del" title="Remove shortcut" data-id="${esc(b.id)}" onclick="event.stopPropagation(); window.__delBm(this.dataset.id)">✕</button>
        ${brandBadge(b.title, b.url)}
        <div class="dial-label">${esc(b.title)}</div>
        <div class="dial-domain">${esc(hostOf(b.url) || "bookmark")}</div>
      </div>
    `).join("");

    const searchBoxHtml = `
      <div class="search-wrap">
        <form class="search-box" onsubmit="event.preventDefault(); window.__hideStartSuggest(); window.__search(document.getElementById('start-q').value);">
          ${iconSvg("search", 18, "var(--muted)")}
          <input id="start-q" autocomplete="off" placeholder="Search ${esc(state.searchEngine)} or enter any URL..." oninput="window.__onStartSearchInput(this.value)" onkeydown="return window.__onStartSearchKey(event)" onfocus="if(this.value.trim()) window.__onStartSearchInput(this.value)" onblur="setTimeout(()=>window.__hideStartSuggest(), 170)" autofocus />
          <span class="kbd-hint">Ctrl+L</span>
          <select class="engine-select" aria-label="Search engine" onchange="window.__saveSetting('searchEngine', this.value)">
            ${["Google", "DuckDuckGo", "Brave", "Bing", "YouTube", "Perplexity", "Custom"].map(eng => `<option value="${eng}" ${state.searchEngine === eng ? "selected" : ""}>${eng}</option>`).join("")}
          </select>
          <button class="btn-primary" type="submit" style="border-radius:999px;padding:10px 22px">Search</button>
          <button class="btn-soft" type="button" style="border-radius:999px;padding:10px 16px;white-space:nowrap;font-weight:700" onclick="window.__openFreeAi(document.getElementById('start-q').value)">&#10024; Free AI</button>
        </form>
        <div id="start-suggest-box" class="suggest-drop"></div>
      </div>
    `;

    const quickToolsHtml = `
      <div class="quick-tools">
        <button class="quick-card" onclick="window.__nav('velto://passwords')">
          <div class="quick-icon" style="background:rgba(217,70,239,0.18)">${iconSvg("key", 18, "var(--accent)")}</div>
          <div class="quick-card-title">Passwords</div>
          <div class="quick-card-sub">${(state.vaultHasPin || state.vaultUseSystemLock) && !state.vaultUnlocked ? "Locked" : state.passwords.length + " saved"}</div>
        </button>
        <button class="quick-card" onclick="window.__nav('velto://extensions')">
          <div class="quick-icon" style="background:rgba(59,130,246,0.18)">${iconSvg("ext", 18, "#60a5fa")}</div>
          <div class="quick-card-title">Extensions</div>
          <div class="quick-card-sub">${activeExt} active</div>
        </button>
        <button class="quick-card" onclick="window.__nav('velto://downloads')">
          <div class="quick-icon" style="background:rgba(56,189,248,0.18)">${iconSvg("dl", 18, "var(--cyan)")}</div>
          <div class="quick-card-title">Downloads</div>
          <div class="quick-card-sub">${state.downloads.length} files</div>
        </button>
        <button class="quick-card" onclick="window.__nav('velto://speedtest')">
          <div class="quick-icon" style="background:rgba(52,211,153,0.18)">${iconSvg("speed", 18, "var(--emerald)")}</div>
          <div class="quick-card-title">Speed Test</div>
          <div class="quick-card-sub">Live Mbps</div>
        </button>
        <button class="quick-card" onclick="window.__nav('velto://history')">
          <div class="quick-icon" style="background:rgba(168,85,247,0.18)">${iconSvg("hist", 18, "#c084fc")}</div>
          <div class="quick-card-title">History</div>
          <div class="quick-card-sub">${state.history.length} visits</div>
        </button>
        <button class="quick-card" onclick="window.__nav('velto://settings')">
          <div class="quick-icon" style="background:rgba(251,191,36,0.18)">${iconSvg("gear", 18, "var(--amber)")}</div>
          <div class="quick-card-title">Settings</div>
          <div class="quick-card-sub">Preferences</div>
        </button>
      </div>
    `;

    const layoutSwitcherHtml = `
      <div class="ui-pill-switcher" role="group" aria-label="Desktop UI layout">
        ${UI_LAYOUTS.map(l => `
          <button class="ui-pill-btn ${layoutId === l.id ? "active" : ""}" onclick="window.__setUiLayout('${l.id}')" title="${esc(l.sub)}">
            ${esc(l.id === "glass" ? "Glass" : l.id === "zen" ? "Zen" : l.id === "cockpit" ? "Cockpit" : "Classic")}
          </button>
        `).join("")}
      </div>
    `;

    let bodySection = "";
    if (layoutId === "zen") {
      bodySection = `
        <div class="zen-center">
          <div>
            <div id="zen-clock" class="zen-clock">${esc(formatZenTime())}</div>
            <div class="zen-date">${esc(formatZenDate())} · ${state.isIncognito ? "Private Incognito" : greetingText()}</div>
          </div>

          ${searchBoxHtml}

          <div class="zen-dock">
            <button class="zen-dock-btn" onclick="window.__nav('velto://passwords')">${iconSvg("key", 14, "var(--accent)")} Passwords</button>
            <button class="zen-dock-btn" onclick="window.__nav('velto://extensions')">${iconSvg("ext", 14, "#60a5fa")} Extensions</button>
            <button class="zen-dock-btn" onclick="window.__nav('velto://downloads')">${iconSvg("dl", 14, "var(--cyan)")} Downloads</button>
            <button class="zen-dock-btn" onclick="window.__nav('velto://speedtest')">${iconSvg("speed", 14, "var(--emerald)")} Speed Test</button>
            <button class="zen-dock-btn" onclick="window.__nav('velto://settings')">${iconSvg("gear", 14, "var(--amber)")} Settings</button>
          </div>

          <div class="dial-grid" style="margin-top:6px">
            ${dialHtml}
            <div class="dial-tile add-tile" onclick="window.__openAddShortcut()">
              <div style="width:44px;height:44px;border-radius:14px;border:1px dashed var(--border);display:flex;align-items:center;justify-content:center">${iconSvg("plus", 20, "currentColor")}</div>
              <div class="dial-label">+ Add Site</div>
            </div>
          </div>
        </div>
      `;
    } else if (layoutId === "cockpit") {
      bodySection = `
        <div class="cockpit-shell">
          <div style="display:flex;flex-direction:column;gap:16px">
            <div class="cockpit-panel">
              <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:12px;margin-bottom:14px">
                <div class="brand-row">
                  ${veltoBrandSvg(44, true)}
                  <div>
                    <div class="brand-title" style="font-size:26px">${state.isIncognito ? "Velto Incognito" : "Velto-Browser Cockpit"}</div>
                    <div class="hero-sub">${state.isIncognito ? "Isolated Incognito session · Shield active" : "Command Deck · Chromium Engine, Extensions & DPAPI Vault"}</div>
                  </div>
                </div>
                <div style="display:flex;gap:6px;flex-wrap:wrap">
                  <span class="status-pill ok">${iconSvg("shield", 13, "currentColor")} ${state.adBlockerEnabled ? "Shield ON" : "Paused"}</span>
                  <span class="status-pill">${iconSvg("ext", 13, "currentColor")} ${activeExt} Ext</span>
                  <span class="status-pill">${iconSvg(state.vaultHasPin && !state.vaultUnlocked ? "lock" : "key", 13, "currentColor")} ${esc(vaultLabel)}</span>
                </div>
              </div>
              ${searchBoxHtml}
            </div>

            ${quickToolsHtml}

            <div class="section-bar" style="margin-top:6px">
              <span class="section-title">Speed Dial &amp; Pinned Sites</span>
              <div id="live-telemetry-strip" class="telemetry-strip">${renderTelemetryStrip(state.pcTelemetry)}</div>
            </div>
            <div class="dial-grid">
              ${dialHtml}
              <div class="dial-tile add-tile" onclick="window.__openAddShortcut()">
                <div style="width:44px;height:44px;border-radius:10px;border:1px dashed var(--border);display:flex;align-items:center;justify-content:center">${iconSvg("plus", 20, "currentColor")}</div>
                <div class="dial-label">+ Add Site</div>
              </div>
            </div>
          </div>

          <div id="cockpit-hud-wrap" style="position:sticky;top:20px">
            ${renderCockpitHudPanel()}
          </div>
        </div>
      `;
    } else if (layoutId === "classic") {
      bodySection = `
        <div class="start-center" style="max-width:760px;margin-top:44px">
          <div class="hero-header" style="margin-bottom:22px">
            <div class="brand-row">
              ${veltoBrandSvg(52, true)}
              <div class="brand-title" style="font-size:38px">${state.isIncognito ? "Velto Incognito" : "Velto-Browser"}</div>
            </div>
            <div class="hero-badges">
              <span class="status-pill ok">${iconSvg("shield", 13, "currentColor")} ${state.adBlockerEnabled ? "Velto Shield" : "Shield Paused"}</span>
              <span class="status-pill">${iconSvg("ext", 13, "currentColor")} ${activeExt} Extensions</span>
              <span class="status-pill">${iconSvg("key", 13, "currentColor")} ${esc(vaultLabel)}</span>
            </div>
          </div>

          ${searchBoxHtml}

          <div class="dial-grid" style="margin-top:26px;grid-template-columns:repeat(auto-fill,minmax(112px,1fr))">
            ${dialHtml}
            <div class="dial-tile add-tile" onclick="window.__openAddShortcut()">
              <div class="classic-avatar" style="width:44px;height:44px;border-radius:999px;border:1px dashed var(--border);display:flex;align-items:center;justify-content:center">${iconSvg("plus", 20, "currentColor")}</div>
              <div class="dial-label">Add site</div>
            </div>
          </div>
        </div>
      `;
    } else {
      bodySection = `
        <div class="start-center">
          <div class="hero-header">
            <div class="brand-row">
              ${veltoBrandSvg(56, true)}
              <div>
                <div class="brand-title">${state.isIncognito ? "Velto Incognito" : "Velto-Browser"}</div>
                <div class="hero-sub">${state.isIncognito ? "Zero browsing history saved · Isolated cookies & shield active" : "Fast Chromium Engine · Built-in Ad Shield, Extensions & Encrypted Vault"}</div>
              </div>
            </div>
            <div class="hero-badges">
              <span class="status-pill ok">${iconSvg("shield", 14, "currentColor")} ${state.adBlockerEnabled ? "Velto Shield Active" : "Shield Paused"}</span>
              <span class="status-pill">${iconSvg("ext", 14, "currentColor")} ${activeExt} Extensions Active</span>
              <span class="status-pill">${iconSvg((state.vaultHasPin || state.vaultUseSystemLock) && !state.vaultUnlocked ? "lock" : "key", 14, "currentColor")} ${esc(vaultLabel)}</span>
            </div>
          </div>

          ${searchBoxHtml}
          ${quickToolsHtml}

          <div class="section-bar">
            <span class="section-title">Speed Dial &amp; Pinned Sites</span>
            <div id="live-telemetry-strip" class="telemetry-strip">
              ${renderTelemetryStrip(state.pcTelemetry)}
            </div>
          </div>
          <div class="dial-grid">
            ${dialHtml}
            <div class="dial-tile add-tile" onclick="window.__openAddShortcut()">
              <div style="width:44px;height:44px;border-radius:14px;border:1px dashed var(--border);display:flex;align-items:center;justify-content:center">${iconSvg("plus", 20, "currentColor")}</div>
              <div class="dial-label">+ Add Site</div>
            </div>
          </div>
        </div>
      `;
    }

    return `
      <div class="start-page">
        <div class="start-topbar">
          <div class="greet-pill">
            <span style="width:8px;height:8px;border-radius:50%;background:${state.isIncognito ? "var(--accent)" : "var(--cyan)"}"></span>
            <span>${state.isIncognito ? "Private Incognito Window · Isolated Session" : greetingText() + " · Velto Desktop"}</span>
          </div>
          <div class="top-actions">
            ${layoutSwitcherHtml}
            ${!state.isIncognito ? `
              <button class="top-chip ${(state.account && state.account.isSignedIn) ? "ok" : ""}" onclick="${(state.account && state.account.isSignedIn) ? "window.__nav('velto://settings')" : "send('velto_auth_signin')"}" title="${(state.account && state.account.isSignedIn) ? esc(state.account.syncStatusText || state.account.email) : "Sign in with Google to sync data across PC & Android"}">
                ${iconSvg((state.account && state.account.isSignedIn) ? "cloud" : "user", 14, "currentColor")}
                <span>${(state.account && state.account.isSignedIn) ? esc(state.account.displayName || state.account.email) : "Sign in"}</span>
              </button>
            ` : ""}
            <button class="top-chip ok" onclick="window.__openShieldStatsModal()" title="View Detailed Velto Shield Statistics &amp; Insights">
              ${iconSvg("shield", 14, "currentColor")}
              <span id="start-shield-chip">${(state.shieldStats && state.shieldStats.totalBlocked) || 0} Blocked · ${fmtSavedBytes(state.shieldStats && state.shieldStats.savedBytes)}</span>
            </button>
            <button class="top-chip ${state.pcInstalled ? "ok" : "alert"}" onclick="${state.pcInstalled ? "window.__nav('velto://settings')" : "send('velto_pc_install')"}">
              ${iconSvg("desktop", 14, "currentColor")}
              <span>${state.pcInstalled ? "Installed on PC" : "Install on PC"}</span>
            </button>
            <button class="top-chip ${hasUpdate ? "alert" : ""}" onclick="send('velto_open_update_modal')">
              ${iconSvg("update", 14, "currentColor")}
              <span>${hasUpdate ? "Update " + esc(state.releaseInfo.tagName) : "v" + esc(state.currentVersion)}</span>
            </button>
            <button class="top-chip" onclick="window.__openThemeStudio()" title="Choose UI Layout, Theme or Upload Image from PC">
              ${iconSvg("palette", 14, "var(--accent)")}
              <span>${esc(activeThemeObj.name)}</span>
            </button>
            <button class="top-chip" onclick="send('velto_theme_upload_image')" title="Upload Wallpaper Image from PC">
              ${iconSvg("upload", 14, "var(--cyan)")}
              <span>Wallpaper</span>
            </button>
          </div>
        </div>

        ${bodySection}

        <div class="start-footer">
          <span>${iconSvg("shield", 13, "var(--accent)")} Velto-Browser Desktop v${esc(state.currentVersion)} · AES-256-GCM + DPAPI Vault</span>
          <span>Ctrl+T New Tab · Ctrl+N New Window · Ctrl+Shift+N Incognito</span>
        </div>
      </div>
    `;
  };

  const renderPwItems = () => {
    const q = pwFilter.trim().toLowerCase();
    const list = state.passwords.filter(p =>
      !q || (p.siteName + " " + p.siteUrl + " " + p.username + " " + p.notes).toLowerCase().includes(q));

    if (list.length === 0) {
      return `<div class="card"><div style="color:var(--muted)">No saved passwords match your filter. Click <strong>Add Password</strong> or <strong>Import CSV</strong>.</div></div>`;
    }
    return list.map(p => {
      const st = strengthOf(p.password);
      const shown = pwRevealAll || pwShownIds.has(p.id);
      return `
        <div class="row-card">
          <div style="display:flex;align-items:center;gap:14px;min-width:220px;flex:1">
            ${brandBadge(p.siteName, p.siteUrl)}
            <div style="min-width:0">
              <div style="font-weight:700;font-size:14.5px;display:flex;align-items:center;gap:8px">
                <span>${esc(p.siteName)}</span>
                <span class="pill ${st.cls}">${st.label}</span>
              </div>
              <div style="font-size:12.5px;color:var(--muted);overflow:hidden;text-overflow:ellipsis">${esc(p.username || "(no username)")} · ${esc(p.siteUrl)}</div>
            </div>
          </div>
          <div style="font-family:Consolas,monospace;font-size:13px;background:var(--card-soft);padding:6px 12px;border-radius:9px">
            ${shown ? esc(p.password) : "•".repeat(Math.min(14, Math.max(8, (p.password || "").length)))}
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:6px">
            <button class="btn-soft" data-id="${esc(p.id)}" onclick="window.__togglePwEye(this.dataset.id)" title="Show/Hide">${iconSvg("eye", 14)}</button>
            <button class="btn-soft" data-id="${esc(p.id)}" onclick="window.__copyPwField(this.dataset.id,'username')">Copy User</button>
            <button class="btn-soft" data-id="${esc(p.id)}" onclick="window.__copyPwField(this.dataset.id,'password')">${iconSvg("copy", 14)} Copy Pass</button>
            <button class="btn-soft" data-id="${esc(p.id)}" onclick="window.__openPwModal(this.dataset.id)">Edit</button>
            <button class="btn-danger" data-id="${esc(p.id)}" onclick="window.__delPw(this.dataset.id)">${iconSvg("trash", 14)}</button>
          </div>
        </div>
      `;
    }).join("");
  };

  const renderPasswords = () => {
    const isProtected = !!(state.vaultHasPin || state.vaultUseSystemLock);
    if (isProtected && !state.vaultUnlocked) {
      return `
        <div class="page-header">
          <div>
            <h1 class="page-title">Password Manager</h1>
            <p class="page-sub">Protected by AES-256-GCM + Windows DPAPI hardware envelope${state.vaultUseSystemLock ? " &amp; Windows System Lock" : ""}${state.vaultHasPin ? " &amp; Master PIN" : ""}.</p>
          </div>
          <span class="pill accent">${iconSvg("lock", 13, "currentColor")} Encrypted Vault Locked</span>
        </div>

        <div class="card" style="max-width:460px;margin:28px auto;padding:28px 26px;text-align:center;align-items:center">
          <div class="quick-icon" style="width:56px;height:56px;border-radius:16px;background:rgba(59,130,246,0.16);margin-bottom:4px">
            ${iconSvg("lock", 26, "var(--accent)")}
          </div>
          <h2 style="margin:0;font-size:20px;font-weight:800">Unlock Encrypted Vault</h2>
          <p style="margin:4px 0 12px;font-size:13px;color:var(--muted);line-height:1.5">
            Verify with ${state.vaultUseSystemLock ? "Windows Hello / System Lock" : ""}${state.vaultUseSystemLock && state.vaultHasPin ? " or " : ""}${state.vaultHasPin ? "your Master Vault PIN" : ""} to view credentials, export CSV, or use 1-click autofill.
          </p>
          ${state.vaultUseSystemLock ? `
            <button class="btn-primary" style="width:100%;justify-content:center;padding:11px 18px;margin-bottom:${state.vaultHasPin ? "12px" : "0"}" onclick="if(window.__veltoUnlockPending)return;window.__veltoUnlockPending=true;this.disabled=true;this.style.opacity='0.72';send('velto_pw_unlock_system')">
              ${iconSvg("unlock", 15, "#fff")} Unlock with Windows Hello (Biometric / PIN)
            </button>
          ` : ""}
          ${state.vaultHasPin ? `
            <form style="width:100%;display:flex;flex-direction:column;gap:10px" onsubmit="event.preventDefault(); const p=document.getElementById('vault-unlock-pin').value; if(!p){toast('Enter your Vault PIN');return;} send('velto_pw_unlock',{pin:p});">
              <input id="vault-unlock-pin" type="password" class="input-field" style="width:100%;text-align:center;font-size:16px;letter-spacing:0.18em" placeholder="Enter Vault PIN" ${state.vaultUseSystemLock ? "" : "autofocus"} />
              <button class="${state.vaultUseSystemLock ? "btn-soft" : "btn-primary"}" type="submit" style="justify-content:center;padding:11px 18px">
                ${iconSvg("unlock", 15, state.vaultUseSystemLock ? "currentColor" : "#fff")} Unlock with Vault PIN
              </button>
            </form>
          ` : ""}
        </div>
      `;
    }

    const weakCount = state.passwords.filter(p => strengthOf(p.password).label === "Weak").length;
    const strongCount = state.passwords.filter(p => strengthOf(p.password).label === "Strong").length;
    const guardLabel = state.vaultHasPin && state.vaultUseSystemLock
      ? "PIN + System Lock"
      : (state.vaultUseSystemLock ? "Windows System Lock" : (state.vaultHasPin ? "PIN Active" : "DPAPI Auto"));
    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Password Manager</h1>
          <p class="page-sub">AES-256-GCM + DPAPI hardware-encrypted vault synced with Google Account &amp; automatic login capture.</p>
        </div>
        <div style="display:flex;flex-wrap:wrap;gap:8px">
          <button class="btn-primary" onclick="window.__openPwModal(null)">${iconSvg("plus", 15, "#fff")} Add Password</button>
          <button class="btn-soft" onclick="window.__openPwGenerator()">Generator</button>
          <button class="btn-soft" onclick="send('velto_pw_import_csv')">Import CSV</button>
          <button class="btn-soft" onclick="send('velto_pw_export_csv')">Export CSV</button>
          <button class="btn-soft" onclick="window.__openBackupModal('export')">${iconSvg("lock", 14, "var(--accent)")} Encrypted Backup</button>
          ${isProtected ? `<button class="btn-soft" onclick="send('velto_pw_lock')">${iconSvg("lock", 14, "var(--accent)")} Lock Now</button>` : ""}
          ${state.vaultHasPin
            ? `<button class="btn-danger" onclick="window.__openRemovePinModal()">Remove PIN</button>`
            : `<button class="btn-soft" onclick="window.__openSetPinModal()">${iconSvg("lock", 14, "var(--emerald)")} Set Vault PIN</button>`}
        </div>
      </div>

      <div class="kpi-strip">
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(59,130,246,0.14)">${iconSvg("key", 18, "var(--accent)")}</div>
          <div><div class="kpi-val">${state.passwords.length}</div><div class="kpi-lbl">Saved Logins</div></div>
        </div>
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(5,150,105,0.14)">${iconSvg("shield", 18, "var(--emerald)")}</div>
          <div><div class="kpi-val">${strongCount}</div><div class="kpi-lbl">Strong Passwords</div></div>
        </div>
        <div class="kpi-card">
          <div class="quick-icon" style="background:${weakCount > 0 ? "rgba(217,119,6,0.14)" : "rgba(5,150,105,0.14)"}">${iconSvg("eye", 18, weakCount > 0 ? "var(--amber)" : "var(--emerald)")}</div>
          <div><div class="kpi-val">${weakCount}</div><div class="kpi-lbl">Weak / Needs Update</div></div>
        </div>
        <div class="kpi-card" style="justify-content:space-between;gap:12px">
          <div style="display:flex;align-items:center;gap:12px">
            <div class="quick-icon" style="background:rgba(168,85,247,0.14)">${iconSvg(isProtected ? "lock" : "unlock", 18, "var(--accent)")}</div>
            <div><div class="kpi-val" style="font-size:15px">${guardLabel}</div><div class="kpi-lbl">Windows Hello / Lock Auth</div></div>
          </div>
          <label class="switch" title="Require Windows Lock / Hello before viewing or autofilling passwords">
            <input type="checkbox" ${state.vaultUseSystemLock ? "checked" : ""} onchange="send('velto_pw_toggle_system_lock', { enabled: this.checked })" />
            <span class="slider"></span>
          </label>
        </div>
      </div>

      <div class="toolbar-row">
        <input class="input-field search-flex" placeholder="Search websites, usernames, or notes..." value="${esc(pwFilter)}" oninput="window.__setPwFilter(this.value)" />
        <label class="btn-soft" style="cursor:pointer">
          <input type="checkbox" ${pwRevealAll ? "checked" : ""} onchange="window.__setRevealAll(this.checked)"/> Show All Passwords
        </label>
      </div>
      <div id="pw-list">${renderPwItems()}</div>
    `;
  };

  const extIconHtml = (ext, size = 38) => {
    const uri = state.extensionIcons && state.extensionIcons[ext.id];
    if (uri) {
      return `<img src="${esc(uri)}" style="width:${size}px;height:${size}px;border-radius:10px;object-fit:cover;background:var(--card-soft);border:1px solid var(--border);flex-shrink:0" alt="" />`;
    }
    return `<div class="quick-icon" style="width:${size}px;height:${size}px;background:${ext.enabled ? "rgba(59,130,246,0.14)" : "var(--card-soft)"};flex-shrink:0">${iconSvg(ext.builtIn ? "shield" : "ext", Math.round(size * 0.48), ext.enabled ? "var(--accent)" : "var(--muted)")}</div>`;
  };

  const siteAccessLabel = (ext) => {
    const mode = (ext.siteAccessMode || "all").toLowerCase();
    if (mode === "click") return "On click";
    if (mode === "specific") return `Specific: ${ext.urlPattern || "*"}`;
    return ext.urlPattern && ext.urlPattern !== "*" ? `Match: ${ext.urlPattern}` : "On all sites";
  };

  const renderExtItems = () => {
    const q = extFilter.trim().toLowerCase();
    const list = state.extensions.filter(e =>
      !q || (e.name + " " + e.description + " " + e.sourceLabel + " " + (e.runtimeExtensionId || "") + " " + (e.localFolderPath || "")).toLowerCase().includes(q));
    if (list.length === 0) {
      return `<div class="card" style="grid-column:1/-1"><div style="color:var(--muted)">No extensions match your filter.</div></div>`;
    }
    return list.map(ext => `
      <div class="card">
        <div style="display:flex;align-items:flex-start;justify-content:space-between;gap:12px">
          <div style="display:flex;gap:12px;align-items:center;min-width:0">
            ${extIconHtml(ext, 38)}
            <div style="min-width:0">
              <div style="font-weight:700;font-size:14.5px;display:flex;align-items:center;gap:6px;flex-wrap:wrap">
                <span>${esc(ext.name)}</span>
                ${ext.isUnpacked && ext.manifestVersion ? `<span class="pill accent" style="font-size:10px;padding:2px 7px">MV${ext.manifestVersion}</span>` : ""}
                ${ext.pinnedToToolbar ? `<span class="pill ok" style="font-size:10px;padding:2px 7px">Pinned</span>` : ""}
                ${ext.allowInIncognito ? `<span class="pill" style="font-size:10px;padding:2px 7px">Incognito</span>` : ""}
              </div>
              <div style="font-size:11.5px;color:var(--muted)">v${esc(ext.version)} · ${esc(ext.sourceLabel)}</div>
            </div>
          </div>
          <div style="display:flex;align-items:center;gap:8px">
            <button class="btn-soft" style="padding:5px 9px;font-size:11.5px;${ext.pinnedToToolbar ? "border-color:var(--accent);color:var(--accent);" : ""}" data-id="${esc(ext.id)}" data-pin="${ext.pinnedToToolbar ? "0" : "1"}" onclick="send('velto_ext_pin', { id: this.dataset.id, pinned: this.dataset.pin === '1' })" title="${ext.pinnedToToolbar ? "Unpin from top-right toolbar" : "Pin to top-right toolbar"}">
              ${iconSvg(ext.pinnedToToolbar ? "pinFilled" : "pin", 13, "currentColor")} ${ext.pinnedToToolbar ? "Pinned" : "Pin"}
            </button>
            <label class="switch">
              <input type="checkbox" ${ext.enabled ? "checked" : ""} data-id="${esc(ext.id)}" onchange="send('velto_ext_toggle', { id: this.dataset.id, enabled: this.checked })">
              <span class="slider"></span>
            </label>
          </div>
        </div>
        <div style="font-size:13px;color:var(--muted);line-height:1.48">${esc(ext.description)}</div>
        ${state.extensionDeveloperMode && (ext.isUnpacked || ext.runtimeExtensionId) ? `
          <div style="padding:8px 10px;border-radius:10px;background:var(--card-soft);border:1px solid var(--border);font-size:11.5px;line-height:1.45;color:var(--muted);display:flex;flex-direction:column;gap:3px">
            ${ext.runtimeExtensionId ? `<div><strong style="color:var(--text)">ID:</strong> <span style="font-family:Consolas,monospace;user-select:all">${esc(ext.runtimeExtensionId)}</span></div>` : ""}
            ${ext.localFolderPath ? `<div style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap" title="${esc(ext.localFolderPath)}"><strong style="color:var(--text)">Folder:</strong> ${esc(ext.localFolderPath)}</div>` : ""}
          </div>
        ` : ""}
        <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;margin-top:auto;padding-top:6px;flex-wrap:wrap">
          <span class="pill accent">${esc(siteAccessLabel(ext))}</span>
          <div style="display:flex;gap:6px;flex-wrap:wrap">
            <button class="btn-soft" style="padding:5px 10px;font-size:12px" data-id="${esc(ext.id)}" onclick="window.__openExtDetails(this.dataset.id)">Details</button>
            ${ext.scriptKey === "fake_fill" ? `<button class="btn-primary" style="padding:5px 12px;font-size:12px" onclick="send('velto_fake_fill_run')" title="Populate all form inputs on your active web tab (Alt+Shift+F)">⚡ Fill Active Tab</button>` : ""}
            ${ext.isUnpacked && ext.runtimeExtensionId && ext.popupPath ? `<button class="btn-soft" style="padding:5px 10px;font-size:12px" data-rid="${esc(ext.runtimeExtensionId)}" data-rel="${esc(ext.popupPath)}" onclick="send('velto_ext_open_page', { runtimeId: this.dataset.rid, relPath: this.dataset.rel })">Popup</button>` : ""}
            ${ext.isUnpacked && ext.runtimeExtensionId && ext.optionsPath ? `<button class="btn-soft" style="padding:5px 10px;font-size:12px" data-rid="${esc(ext.runtimeExtensionId)}" data-rel="${esc(ext.optionsPath)}" onclick="send('velto_ext_open_page', { runtimeId: this.dataset.rid, relPath: this.dataset.rel })">Options</button>` : ""}
            ${ext.isUnpacked && ext.localFolderPath ? `<button class="btn-soft" style="padding:5px 10px;font-size:12px" data-id="${esc(ext.id)}" onclick="send('velto_ext_reload_unpacked', { id: this.dataset.id })" title="Reload manifest and files from disk">${iconSvg("refresh", 12, "currentColor")} Reload</button>` : ""}
            ${!ext.builtIn ? `<button class="btn-danger" style="padding:5px 10px;font-size:12px" data-id="${esc(ext.id)}" onclick="send('velto_ext_remove', { id: this.dataset.id })">Remove</button>` : ""}
          </div>
        </div>
      </div>
    `).join("");
  };

  const renderExtensionDetailPage = (ext) => {
    const perms = Array.isArray(ext.permissions) ? ext.permissions : [];
    const mode = (ext.siteAccessMode || "all").toLowerCase();
    return `
      <div class="page-header" style="margin-bottom:14px">
        <div style="display:flex;align-items:center;gap:12px">
          <button class="btn-soft" onclick="window.__openExtDetails(null)" style="padding:8px 14px">← Extensions</button>
          <div>
            <h1 class="page-title" style="font-size:24px">${esc(ext.name)}</h1>
            <p class="page-sub">v${esc(ext.version)} · ${esc(ext.sourceLabel)}${ext.manifestVersion ? " · Manifest V" + ext.manifestVersion : ""}</p>
          </div>
        </div>
        <div style="display:flex;align-items:center;gap:12px">
          <span style="font-size:13px;font-weight:700;color:${ext.enabled ? "var(--emerald)" : "var(--muted)"}">${ext.enabled ? "Enabled" : "Disabled"}</span>
          <label class="switch">
            <input type="checkbox" ${ext.enabled ? "checked" : ""} data-id="${esc(ext.id)}" onchange="send('velto_ext_toggle', { id: this.dataset.id, enabled: this.checked })" />
            <span class="slider"></span>
          </label>
        </div>
      </div>

      <div class="cards-grid">
        <div class="card" style="grid-column:1/-1">
          <div style="display:flex;align-items:center;gap:14px;flex-wrap:wrap">
            ${extIconHtml(ext, 52)}
            <div style="flex:1;min-width:220px">
              <div style="font-weight:800;font-size:16px">Description</div>
              <div style="font-size:13.5px;color:var(--muted);margin-top:4px;line-height:1.5">${esc(ext.description || "Chrome Extension package installed in Velto-Browser.")}</div>
            </div>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Chrome Toolbar &amp; Runtime Controls</div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Pin to toolbar</div><div style="font-size:12px;color:var(--muted)">Keep icon pinned in top-right browser bar</div></div>
            <label class="switch"><input type="checkbox" ${ext.pinnedToToolbar ? "checked" : ""} data-id="${esc(ext.id)}" onchange="send('velto_ext_pin',{id:this.dataset.id,pinned:this.checked})"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Allow in Incognito</div><div style="font-size:12px;color:var(--muted)">Run scripts and popup actions in private tabs</div></div>
            <label class="switch"><input type="checkbox" ${ext.allowInIncognito ? "checked" : ""} data-id="${esc(ext.id)}" onchange="send('velto_ext_update_prefs',{id:this.dataset.id,allowInIncognito:this.checked});toast('Incognito setting updated');"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Allow access to file URLs</div><div style="font-size:12px;color:var(--muted)">Permit reading local file:// pages opened in tabs</div></div>
            <label class="switch"><input type="checkbox" ${ext.allowFileUrls ? "checked" : ""} data-id="${esc(ext.id)}" onchange="send('velto_ext_update_prefs',{id:this.dataset.id,allowFileUrls:this.checked});toast('File URL access updated');"><span class="slider"></span></label>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Site Access</div>
          <div style="font-size:12.5px;color:var(--muted);margin-bottom:4px">Choose which websites can read and change data using this extension.</div>
          <div class="form-group">
            <label>Site access mode</label>
            <select id="ext-det-mode" class="input-field" data-id="${esc(ext.id)}" onchange="send('velto_ext_update_prefs',{id:this.dataset.id,siteAccessMode:this.value});toast('Site access updated');">
              <option value="all" ${mode === "all" ? "selected" : ""}>On all sites</option>
              <option value="specific" ${mode === "specific" ? "selected" : ""}>On specific sites</option>
              <option value="click" ${mode === "click" ? "selected" : ""}>On click (manual popup only)</option>
            </select>
          </div>
          <div class="form-group" style="margin-bottom:0">
            <label>Site match pattern (* or domain filter)</label>
            <div style="display:flex;gap:8px">
              <input id="ext-det-pat" class="input-field" style="flex:1" value="${esc(ext.urlPattern || "*")}" placeholder="* or *youtube.com*" />
              <button class="btn-soft" data-id="${esc(ext.id)}" onclick="send('velto_ext_update_prefs',{id:this.dataset.id,siteAccessMode:document.getElementById('ext-det-mode').value,urlPattern:document.getElementById('ext-det-pat').value});toast('Pattern saved');">Save</button>
            </div>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Permissions</div>
          <div style="font-size:12.5px;color:var(--muted)">Declared Chrome manifest permissions &amp; host scopes:</div>
          <div style="display:flex;flex-wrap:wrap;gap:6px;margin-top:4px">
            ${perms.length === 0
              ? `<span class="ext-perm-chip">No special permissions requested</span>`
              : perms.map(p => `<span class="ext-perm-chip">${esc(p)}</span>`).join("")}
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Inspect Views &amp; Package</div>
          <div style="font-size:12.5px;color:var(--muted);line-height:1.6">
            <div><strong style="color:var(--text)">Extension ID:</strong> <span style="font-family:Consolas,monospace;user-select:all">${esc(ext.runtimeExtensionId || ext.id)}</span></div>
            <div><strong style="color:var(--text)">Source:</strong> ${esc(ext.localFolderPath || ext.sourceLabel)}</div>
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:auto">
            ${ext.isUnpacked && ext.runtimeExtensionId && ext.popupPath ? `<button class="btn-primary" data-rid="${esc(ext.runtimeExtensionId)}" data-rel="${esc(ext.popupPath)}" onclick="send('velto_ext_open_page',{runtimeId:this.dataset.rid,relPath:this.dataset.rel})">Open Popup</button>` : ""}
            ${ext.isUnpacked && ext.runtimeExtensionId && ext.optionsPath ? `<button class="btn-soft" data-rid="${esc(ext.runtimeExtensionId)}" data-rel="${esc(ext.optionsPath)}" onclick="send('velto_ext_open_page',{runtimeId:this.dataset.rid,relPath:this.dataset.rel})">Extension Options</button>` : ""}
            ${ext.isUnpacked && ext.localFolderPath ? `<button class="btn-soft" data-id="${esc(ext.id)}" onclick="send('velto_ext_reload_unpacked',{id:this.dataset.id})">${iconSvg("refresh", 13, "currentColor")} Reload</button>` : ""}
            ${ext.isUnpacked && ext.localFolderPath ? `<button class="btn-soft" data-path="${esc(ext.localFolderPath)}" onclick="send('velto_ext_open_folder',{path:this.dataset.path})">Open Folder</button>` : ""}
            ${ext.isUnpacked && ext.localFolderPath ? `<button class="btn-soft" data-dir="${esc(ext.localFolderPath)}" onclick="window.__openPackExtModal(this.dataset.dir)">Pack Extension</button>` : ""}
            ${!ext.builtIn ? `<button class="btn-soft" data-id="${esc(ext.id)}" onclick="window.__openExtEditor(this.dataset.id)">Edit Script / CSS</button>` : ""}
            ${!ext.builtIn ? `<button class="btn-danger" data-id="${esc(ext.id)}" onclick="send('velto_ext_remove',{id:this.dataset.id});window.__openExtDetails(null);">Remove Extension</button>` : ""}
          </div>
        </div>
      </div>
    `;
  };

  const renderExtensions = () => {
    if (extDetailId) {
      const targetExt = state.extensions.find(e => e.id === extDetailId || e.runtimeExtensionId === extDetailId);
      if (targetExt) return renderExtensionDetailPage(targetExt);
      extDetailId = null;
    }
    const activeCount = state.extensions.filter(e => e.enabled).length;
    const customCount = state.extensions.filter(e => !e.builtIn).length;
    const unpackedCount = state.extensions.filter(e => e.isUnpacked).length;
    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Extensions</h1>
          <p class="page-sub">Chrome-compatible Extension Manager · Manage permissions, toolbar pins, unpacked folders, .crx/.pem packing &amp; scripts.</p>
        </div>
        <div style="display:flex;flex-wrap:wrap;gap:10px;align-items:center">
          <div class="btn-soft" style="gap:8px;padding:6px 12px" title="Show Chrome Developer Mode tools for loading and packing local extensions">
            <span style="font-size:12.5px;font-weight:700">Developer mode</span>
            <label class="switch" style="transform:scale(0.86);margin:-2px 0">
              <input type="checkbox" ${state.extensionDeveloperMode ? "checked" : ""} onchange="send('velto_ext_dev_mode', { enabled: this.checked })" />
              <span class="slider"></span>
            </label>
          </div>
          <button class="btn-soft" onclick="send('velto_ext_import_file')">Import .zip / .crx / .user.js</button>
          <button class="btn-soft" onclick="window.__openExtEditor(null)">New Custom JS / CSS</button>
          <button class="btn-primary" onclick="window.__nav('https://chromewebstore.google.com')">Chrome Web Store</button>
        </div>
      </div>

      ${state.extensionDeveloperMode ? `
        <div class="row-card" style="justify-content:space-between;flex-wrap:wrap;gap:12px;margin-bottom:16px;background:linear-gradient(135deg, rgba(59,130,246,0.12), rgba(6,182,212,0.08));border-color:rgba(59,130,246,0.34)">
          <div style="display:flex;flex-wrap:wrap;gap:8px;align-items:center">
            <button class="btn-primary" onclick="send('velto_ext_load_unpacked')">${iconSvg("folder", 14, "#fff")} Load unpacked</button>
            <button class="btn-soft" onclick="window.__openPackExtModal('')">${iconSvg("lock", 14, "var(--accent)")} Pack extension</button>
            ${unpackedCount > 0 ? `<button class="btn-soft" onclick="send('velto_ext_reload_all_unpacked')">${iconSvg("refresh", 14, "var(--emerald)")} Update (${unpackedCount})</button>` : ""}
          </div>
          <div style="font-size:12px;color:var(--muted)">
            Chromium Extension Runtime enabled · Select any folder with <strong style="color:var(--text)">manifest.json</strong> or pack to signed <strong style="color:var(--text)">.crx + .pem</strong>.
          </div>
        </div>
      ` : ""}

      <div class="kpi-strip">
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(59,130,246,0.14)">${iconSvg("ext", 18, "var(--accent)")}</div>
          <div><div class="kpi-val">${activeCount}</div><div class="kpi-lbl">Active Extensions</div></div>
        </div>
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(5,150,105,0.14)">${iconSvg("shield", 18, "var(--emerald)")}</div>
          <div><div class="kpi-val">${state.adBlockerEnabled ? "ON" : "PAUSED"}</div><div class="kpi-lbl">Velto Shield Engine</div></div>
        </div>
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(6,182,212,0.14)">${iconSvg("plus", 18, "var(--cyan)")}</div>
          <div><div class="kpi-val">${customCount}</div><div class="kpi-lbl">Unpacked &amp; Custom (${unpackedCount} local)</div></div>
        </div>
      </div>

      <form class="toolbar-row" onsubmit="event.preventDefault(); const v=document.getElementById('quick-ext-url').value.trim(); if(!v){toast('Paste Chrome Web Store URL, Extension ID, or .user.js URL');return;} send('velto_ext_add_url',{input:v}); document.getElementById('quick-ext-url').value='';">
        <input id="quick-ext-url" class="input-field search-flex" placeholder="Paste Chrome Web Store URL, 32-char Extension ID, or Userscript URL..." />
        <button class="btn-primary" type="submit">${iconSvg("plus", 15, "#fff")} Install Chrome Ext</button>
      </form>

      <div class="toolbar-row">
        <input class="input-field search-flex" placeholder="Filter installed extensions..." value="${esc(extFilter)}" oninput="window.__setExtFilter(this.value)" />
      </div>

      <div id="ext-list" class="cards-grid">${renderExtItems()}</div>
    `;
  };

  const renderDownloadItems = () => {
    const filtered = state.downloads.filter(d => {
      if (dlFilter === "Active") return d.status === "Downloading" || d.status === "Paused";
      if (dlFilter === "Completed") return d.status === "Completed";
      return true;
    });
    if (filtered.length === 0) {
      return `<div class="card"><div style="color:var(--muted)">No downloads in this view yet. Paste a direct download link above or download files while browsing.</div></div>`;
    }
    return filtered.map(d => {
      const dlMb = (d.downloadedBytes / (1024 * 1024)).toFixed(1);
      const totMb = d.totalBytes > 0 ? (d.totalBytes / (1024 * 1024)).toFixed(1) : "?";
      const pct = d.status === "Completed"
        ? 100
        : (d.totalBytes > 0
            ? Math.min(100, Math.round(d.downloadedBytes * 100 / d.totalBytes))
            : (d.status === "Downloading" ? 18 : 0));
      const stCls = d.status === "Completed" ? "ok" : (d.status === "Failed" ? "bad" : (d.status === "Paused" ? "warn" : "accent"));
      const extLbl = esc((d.fileName.split('.').pop() || 'FILE').slice(0, 4).toUpperCase());
      return `
        <div class="row-card">
          <div style="width:42px;height:42px;border-radius:12px;background:rgba(59,130,246,0.12);color:var(--accent);font-weight:800;font-size:11px;display:flex;align-items:center;justify-content:center">${extLbl}</div>
          <div style="flex:1;min-width:240px">
            <div style="display:flex;align-items:center;gap:8px;margin-bottom:6px;flex-wrap:wrap">
              <strong style="font-size:14px">${esc(d.fileName)}</strong>
              <span class="pill ${stCls}">${esc(d.status)}</span>
              ${d.speedLabel && d.speedLabel !== d.status ? `<span style="font-size:12px;color:var(--muted)">${esc(d.speedLabel)}</span>` : ""}
            </div>
            <div class="prog-track"><div class="prog-fill" style="width:${pct}%"></div></div>
            <div style="font-size:12px;color:var(--muted);margin-top:6px">${dlMb} / ${totMb} MB · ${esc(d.localPath)}</div>
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:6px">
            ${d.status === "Downloading" ? `<button class="btn-soft" data-id="${esc(d.id)}" onclick="send('velto_dl_pause',{id:this.dataset.id})">Pause</button>` : ""}
            ${(d.status === "Paused" || d.status === "Failed") ? `<button class="btn-primary" data-id="${esc(d.id)}" onclick="send('velto_dl_resume',{id:this.dataset.id})">${d.status === "Failed" ? "Retry" : "Resume"}</button>` : ""}
            ${d.status === "Completed" ? `<button class="btn-primary" data-id="${esc(d.id)}" onclick="send('velto_dl_open',{id:this.dataset.id})">Open File</button>` : ""}
            <button class="btn-danger" data-id="${esc(d.id)}" onclick="send('velto_dl_delete',{id:this.dataset.id})">Delete</button>
          </div>
        </div>
      `;
    }).join("");
  };

  const renderDownloads = () => {
    const activeDl = state.downloads.filter(d => d.status === "Downloading").length;
    const completedDl = state.downloads.filter(d => d.status === "Completed").length;
    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Downloads</h1>
          <p class="page-sub">Pausable multi-chunk downloads with instant local open &amp; disk cleanup.</p>
        </div>
        <button class="btn-soft" onclick="send('velto_dl_open_folder')">Open Downloads Folder</button>
      </div>

      <div class="kpi-strip">
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(59,130,246,0.14)">${iconSvg("dl", 18, "var(--accent)")}</div>
          <div><div id="dl-kpi-total" class="kpi-val">${state.downloads.length}</div><div class="kpi-lbl">Total Downloads</div></div>
        </div>
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(217,119,6,0.14)">${iconSvg("speed", 18, "var(--amber)")}</div>
          <div><div id="dl-kpi-active" class="kpi-val">${activeDl}</div><div class="kpi-lbl">Active Transfers</div></div>
        </div>
        <div class="kpi-card">
          <div class="quick-icon" style="background:rgba(5,150,105,0.14)">${iconSvg("shield", 18, "var(--emerald)")}</div>
          <div><div id="dl-kpi-done" class="kpi-val">${completedDl}</div><div class="kpi-lbl">Ready on Disk</div></div>
        </div>
      </div>

      <form class="toolbar-row" onsubmit="event.preventDefault(); const inp=document.getElementById('dl-url'); const u=inp.value.trim(); if(!/^https?:\/\//i.test(u)){toast('Enter a valid http:// or https:// file URL');return;} send('velto_dl_start',{url:u}); inp.value='';">
        <input id="dl-url" class="input-field search-flex" placeholder="Paste direct https:// file URL to start download..." />
        <button class="btn-primary" type="submit">${iconSvg("dl", 15, "#fff")} Start Download</button>
      </form>

      <div class="toolbar-row">
        ${["All", "Active", "Completed"].map(tab => `
          <button class="${dlFilter === tab ? 'btn-primary' : 'btn-soft'}" style="padding:7px 14px" onclick="window.__setDlFilter('${tab}')">${tab}</button>
        `).join("")}
      </div>

      <div id="dl-list">${renderDownloadItems()}</div>
    `;
  };

  const renderBmItems = () => {
    const q = bmFilter.trim().toLowerCase();
    const list = state.bookmarks.filter(b => !q || (b.title + " " + b.url).toLowerCase().includes(q));
    if (list.length === 0) {
      return `<div class="card" style="grid-column:1/-1"><div style="color:var(--muted)">No bookmarks match your search. Click <strong>Add Bookmark</strong> to save a site.</div></div>`;
    }
    return list.map(b => `
      <div class="card">
        <div style="display:flex;align-items:center;gap:12px">
          ${brandBadge(b.title, b.url)}
          <div style="min-width:0;flex:1">
            <div style="font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(b.title)}</div>
            <div style="font-size:12px;color:var(--muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(b.url)}</div>
          </div>
        </div>
        <div style="display:flex;gap:8px;margin-top:4px">
          <button class="btn-primary" style="flex:1;justify-content:center" data-url="${esc(b.url)}" onclick="window.__nav(this.dataset.url)">Open</button>
          <button class="btn-soft" data-id="${esc(b.id)}" onclick="window.__openEditBookmark(this.dataset.id)">Edit</button>
          <button class="btn-danger" data-id="${esc(b.id)}" onclick="window.__delBm(this.dataset.id)">${iconSvg("trash", 14)}</button>
        </div>
      </div>
    `).join("");
  };

  const renderBookmarks = () => `
    <div class="page-header">
      <div>
        <h1 class="page-title">Bookmarks</h1>
        <p class="page-sub">Syncs automatically with your Speed Dial &amp; top Bookmarks Bar.</p>
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap">
        <button class="btn-soft" onclick="window.__openBackupModal('export')">${iconSvg("lock", 14, "var(--accent)")} Encrypted Backup</button>
        <button class="btn-primary" onclick="window.__openAddShortcut()">${iconSvg("plus", 15, "#fff")} Add Bookmark</button>
      </div>
    </div>
    <div class="toolbar-row">
      <input class="input-field search-flex" placeholder="Search bookmarks..." value="${esc(bmFilter)}" oninput="window.__setBmFilter(this.value)" />
    </div>
    <div id="bm-list" class="cards-grid">${renderBmItems()}</div>
  `;

  const HIST_GROUPS = [
    { id: "TODAY", label: "Today" },
    { id: "YESTERDAY", label: "Yesterday" },
    { id: "THIS_WEEK", label: "Last 7 Days" },
    { id: "OLDER", label: "Older" }
  ];

  const histGroupOf = (h) => {
    const raw = (h.groupName || "").toUpperCase();
    if (raw === "TODAY" || raw === "YESTERDAY" || raw === "THIS_WEEK" || raw === "OLDER") return raw;
    if (raw === "EARLIER") return "OLDER";
    const ms = Number(h.visitedAtMs || 0);
    if (!ms) return "TODAY";
    const vDate = new Date(ms);
    const today = new Date();
    const dayStart = new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime();
    const visitStart = new Date(vDate.getFullYear(), vDate.getMonth(), vDate.getDate()).getTime();
    const diff = Math.round((dayStart - visitStart) / 86400000);
    if (diff <= 0) return "TODAY";
    if (diff === 1) return "YESTERDAY";
    if (diff <= 7) return "THIS_WEEK";
    return "OLDER";
  };

  const renderHistItems = () => {
    const q = histFilter.trim().toLowerCase();
    const filtered = state.history.filter(h => {
      const dom = (h.domain || hostOf(h.url)).toLowerCase();
      if (histDomainFilter && dom !== histDomainFilter.toLowerCase()) return false;
      if (histGroupFilter !== "ALL" && histGroupOf(h) !== histGroupFilter) return false;
      if (!q) return true;
      return (h.title + " " + h.url + " " + dom).toLowerCase().includes(q);
    });
    if (filtered.length === 0) {
      return `<div class="card"><div style="color:var(--muted)">No browsing history matches your current search or filter.</div></div>`;
    }

    const grouped = new Map();
    HIST_GROUPS.forEach(g => grouped.set(g.id, []));
    filtered.slice(0, 150).forEach(h => {
      const gid = histGroupOf(h);
      if (!grouped.has(gid)) grouped.set(gid, []);
      grouped.get(gid).push(h);
    });

    let html = "";
    HIST_GROUPS.forEach(g => {
      const rows = grouped.get(g.id) || [];
      if (rows.length === 0) return;
      html += `
        <div style="display:flex;align-items:center;justify-content:space-between;margin:14px 2px 8px">
          <span class="section-title" style="margin:0">${g.label}</span>
          <span class="pill" style="font-size:11px;padding:2px 8px">${rows.length} visit${rows.length === 1 ? "" : "s"}</span>
        </div>
      `;
      html += rows.map(h => `
        <div class="row-card">
          ${brandBadge(h.title || "", h.url)}
          <div style="min-width:0;flex:1;cursor:pointer" data-url="${esc(h.url)}" onclick="window.__nav(this.dataset.url)">
            <div style="font-weight:700;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(h.title || h.url)}</div>
            <div style="font-size:12px;color:var(--muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(h.domain || hostOf(h.url) || "")} · ${esc(h.url)}</div>
          </div>
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap">
            <span style="font-size:12px;color:var(--muted);margin-right:4px">${esc(h.visitedAt)}</span>
            <button class="btn-soft" data-url="${esc(h.url)}" onclick="window.__nav(this.dataset.url)">Open</button>
            <button class="btn-soft" data-url="${esc(h.url)}" onclick="send('velto_nav_new_tab',{url:this.dataset.url})" title="Open in New Tab">+ Tab</button>
            <button class="btn-soft" data-url="${esc(h.url)}" onclick="window.__copyStr(this.dataset.url,'URL')" title="Copy URL">${iconSvg("copy", 14)}</button>
            <button class="btn-danger" data-id="${esc(h.id)}" onclick="send('velto_hist_delete',{id:this.dataset.id})" title="Delete Entry">${iconSvg("trash", 14)}</button>
          </div>
        </div>
      `).join("");
    });
    return html;
  };

  const renderHistory = () => {
    const acc = state.account || {};
    const counts = { ALL: state.history.length, TODAY: 0, YESTERDAY: 0, THIS_WEEK: 0, OLDER: 0 };
    const domCounts = new Map();
    state.history.forEach(h => {
      counts[histGroupOf(h)] = (counts[histGroupOf(h)] || 0) + 1;
      const d = (h.domain || hostOf(h.url)).toLowerCase();
      if (d) domCounts.set(d, (domCounts.get(d) || 0) + 1);
    });
    const topDomains = Array.from(domCounts.entries()).sort((a, b) => b[1] - a[1]).slice(0, 6);

    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Browsing History</h1>
          <p class="page-sub">Search, date-grouped timeline, domain filters &amp; Firestore sync across devices (Incognito never leaves traces).</p>
        </div>
        <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center">
          <span class="status-pill ${acc.isSignedIn ? "ok" : ""}">
            ${iconSvg(acc.isSignedIn ? "cloud" : "hist", 13, "currentColor")}
            ${acc.isSignedIn ? "Cloud Synced · " + esc(acc.email || "") : "Local Only"}
          </span>
          <button class="btn-soft" onclick="window.__openBackupModal('export')">${iconSvg("lock", 14, "var(--accent)")} Encrypted Backup</button>
          <button class="btn-danger" onclick="window.__openClearHistModal()">${iconSvg("trash", 14, "#fff")} Clear History</button>
        </div>
      </div>

      <div class="toolbar-row">
        <input class="input-field search-flex" placeholder="Search visited titles, domains, or URLs..." value="${esc(histFilter)}" oninput="window.__setHistFilter(this.value)" />
        ${histFilter || histDomainFilter || histGroupFilter !== "ALL"
          ? `<button class="btn-soft" onclick="window.__setHistFilter('');window.__setHistDomain('');window.__setHistGroup('ALL');">Reset Filters</button>`
          : ""}
      </div>

      <div style="display:flex;flex-wrap:wrap;gap:6px;margin-bottom:10px">
        ${[{ id: "ALL", label: "All (" + counts.ALL + ")" }]
          .concat(HIST_GROUPS.map(g => ({ id: g.id, label: g.label + " (" + (counts[g.id] || 0) + ")" })))
          .map(ch => `
            <button class="${histGroupFilter === ch.id ? "btn-primary" : "btn-soft"}" style="padding:6px 12px;font-size:12px" onclick="window.__setHistGroup('${ch.id}')">${esc(ch.label)}</button>
          `).join("")}
      </div>

      ${topDomains.length > 0 ? `
        <div style="display:flex;flex-wrap:wrap;align-items:center;gap:6px;margin-bottom:12px">
          <span style="font-size:11.5px;font-weight:700;color:var(--muted);margin-right:2px">Top Sites:</span>
          ${topDomains.map(([dom, cnt]) => {
            const active = histDomainFilter.toLowerCase() === dom;
            return `<button class="${active ? "btn-primary" : "btn-soft"}" style="padding:4px 10px;font-size:11.5px" data-dom="${esc(dom)}" onclick="window.__setHistDomain(this.dataset.dom)">${esc(dom)} · ${cnt}</button>`;
          }).join("")}
        </div>
      ` : ""}

      <div id="hist-list">${renderHistItems()}</div>
    `;
  };

  const drawSpeedGauge = (mbps, isDark) => {
    const canvas = document.getElementById("speed-canvas");
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    const dpr = window.devicePixelRatio || 1;
    const W = 310, H = 244;
    canvas.width = W * dpr;
    canvas.height = H * dpr;
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, W, H);

    const cx = W / 2, cy = 148, r = 112;
    const startA = Math.PI * (140 / 180);
    const sweep = Math.PI * (260 / 180);
    const endA = startA + sweep;

    // Background track
    ctx.lineCap = "round";
    ctx.lineWidth = 14;
    ctx.strokeStyle = isDark ? "rgba(148,163,184,0.14)" : "rgba(15,23,42,0.08)";
    ctx.beginPath();
    ctx.arc(cx, cy, r, startA, endA);
    ctx.stroke();

    // 40 radial ticks (Speedtest-style)
    const ticks = 40;
    const maxScale = Math.max(100, Math.ceil((mbps || 0) / 50) * 50);
    const pct = Math.min(1, Math.max(0, (mbps || 0) / maxScale));
    for (let i = 0; i <= ticks; i++) {
      const f = i / ticks;
      const a = startA + sweep * f;
      const major = i % 10 === 0;
      const rIn = major ? r - 25 : r - 19;
      const rOut = r - 11;
      ctx.strokeStyle = f <= pct
        ? (isDark ? "rgba(56,189,248,0.92)" : "rgba(37,99,235,0.88)")
        : (isDark ? "rgba(148,163,184,0.22)" : "rgba(15,23,42,0.16)");
      ctx.lineWidth = major ? 2.2 : 1.2;
      ctx.beginPath();
      ctx.moveTo(cx + rIn * Math.cos(a), cy + rIn * Math.sin(a));
      ctx.lineTo(cx + rOut * Math.cos(a), cy + rOut * Math.sin(a));
      ctx.stroke();

      if (major) {
        const lbl = Math.round(maxScale * f);
        const lx = cx + (r - 40) * Math.cos(a);
        const ly = cy + (r - 40) * Math.sin(a);
        ctx.fillStyle = isDark ? "rgba(148,163,184,0.72)" : "rgba(71,85,105,0.78)";
        ctx.font = "700 10.5px 'Segoe UI', system-ui, sans-serif";
        ctx.textAlign = "center";
        ctx.textBaseline = "middle";
        ctx.fillText(String(lbl), lx, ly);
      }
    }

    // Glowing active sweep arc
    if (pct > 0.004) {
      const grad = ctx.createLinearGradient(cx - r, cy + 40, cx + r, cy - 40);
      grad.addColorStop(0, "#2563eb");
      grad.addColorStop(0.55, "#06d6f2");
      grad.addColorStop(1, "#34d399");
      ctx.save();
      ctx.strokeStyle = grad;
      ctx.lineWidth = 14;
      ctx.lineCap = "round";
      ctx.shadowColor = "rgba(6,214,242,0.45)";
      ctx.shadowBlur = 14;
      ctx.beginPath();
      ctx.arc(cx, cy, r, startA, startA + sweep * pct);
      ctx.stroke();
      ctx.restore();
    }

    // Tapered needle + glowing tip orb
    const needleA = startA + sweep * pct;
    const perpA = needleA + Math.PI / 2;
    const tipX = cx + (r - 12) * Math.cos(needleA);
    const tipY = cy + (r - 12) * Math.sin(needleA);
    ctx.fillStyle = isDark ? "rgba(248,250,252,0.92)" : "rgba(15,23,42,0.88)";
    ctx.beginPath();
    ctx.moveTo(cx + 4.5 * Math.cos(perpA), cy + 4.5 * Math.sin(perpA));
    ctx.lineTo(tipX, tipY);
    ctx.lineTo(cx - 4.5 * Math.cos(perpA), cy - 4.5 * Math.sin(perpA));
    ctx.closePath();
    ctx.fill();

    ctx.fillStyle = "#06d6f2";
    ctx.beginPath();
    ctx.arc(tipX, tipY, 4.2, 0, Math.PI * 2);
    ctx.fill();

    // Center hub ring
    ctx.fillStyle = isDark ? "#0f172a" : "#ffffff";
    ctx.strokeStyle = "#3b82f6";
    ctx.lineWidth = 3;
    ctx.beginPath();
    ctx.arc(cx, cy, 8, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
  };

  const renderPhaseSteps = (s) => {
    const p = String(s.phase || "").toLowerCase();
    const isErr = !!s.errorMessage;
    const step = p.includes("ping") || p.includes("latency") ? 1
      : p.includes("down") ? 2
      : p.includes("up") ? 3
      : (p.includes("done") || p.includes("complete") || (!s.isRunning && s.uploadMbps > 0 && !isErr)) ? 4
      : 0;
    const cls = (idx) => step > idx || step === 4 ? "done" : (step === idx ? "active" : "");
    return `
      <span class="st-step ${cls(1)}">PING</span>
      <span class="st-step ${cls(2)}">DOWNLOAD</span>
      <span class="st-step ${cls(3)}">UPLOAD</span>
      <span class="st-step ${step === 4 ? "done" : ""}">COMPLETE</span>
    `;
  };

  const renderDiagnosticsGrid = (d) => `
    <div class="diag-item"><small>Public IP</small><strong>${esc(d.publicIp)}</strong></div>
    <div class="diag-item"><small>ISP / Carrier</small><strong>${esc(d.isp)}</strong></div>
    <div class="diag-item"><small>Location</small><strong>${esc(d.location)}</strong></div>
    <div class="diag-item"><small>Edge Server</small><strong>${esc(d.server)}</strong></div>
    <div class="diag-item"><small>Local IP</small><strong>${esc(d.localIp)}</strong></div>
    <div class="diag-item"><small>Network Interface</small><strong>${esc(d.interfaceName)}</strong></div>
    <div class="diag-item" style="grid-column:1/-1"><small>Device &amp; OS</small><strong>${esc(d.deviceOs)}</strong></div>
  `;

  const renderSpeedTest = () => {
    const s = state.speedTest;
    const d = state.diagnostics || state.Diagnostics || {};
    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Network Speed Test</h1>
          <p class="page-sub">Live multi-stream throughput, ping, jitter &amp; interface diagnostics.</p>
        </div>
        <div id="st-action-wrap">
          ${s.isRunning
            ? `<button class="btn-danger" onclick="send('velto_speedtest_stop')">Stop Test</button>`
            : `<button class="btn-primary" onclick="send('velto_speedtest_start')">${iconSvg("speed", 15, "#fff")} Run Speed Test</button>`}
        </div>
      </div>

      <div class="speed-hero" style="grid-template-columns:minmax(330px,430px) 1fr;gap:20px;align-items:stretch">
        <div class="gauge-card" style="background:linear-gradient(180deg,#061B22 0%,#0A2730 56%,#051318 100%);border:1px solid rgba(34,211,238,0.22);color:#f8fafc;padding:28px 22px;display:flex;flex-direction:column;align-items:center;justify-content:center;border-radius:26px">
          <div style="font-size:11px;font-weight:800;letter-spacing:0.14em;color:#22d3ee;margin-bottom:6px;text-transform:uppercase">Velto Speed Engine</div>
          <div class="st-gauge-wrap" style="margin-bottom:8px">
            <canvas id="speed-canvas" style="width:316px;height:248px"></canvas>
            <div class="st-center-readout">
              <div id="st-mbps" style="font-size:48px;font-weight:800;line-height:1;letter-spacing:-0.03em;color:#f8fafc;font-variant-numeric:tabular-nums">${s.gaugeMbps > 0 ? s.gaugeMbps.toFixed(1) : "0.0"}</div>
              <div style="font-size:11.5px;color:#94a3b8;font-weight:700;letter-spacing:0.14em;margin-top:6px">MBPS</div>
            </div>
          </div>
          <div id="st-phase" style="font-size:13px;font-weight:700;color:${s.errorMessage ? '#fb7185' : '#22d3ee'};margin-top:2px">${esc(s.errorMessage ? s.errorMessage : (s.phase || "Ready to measure"))}</div>
          <div id="st-steps" class="st-phase-steps" style="margin-top:10px">${renderPhaseSteps(s)}</div>
          <div style="margin-top:18px">
            ${s.isRunning
              ? `<button class="btn-danger" style="min-width:146px;height:46px;border-radius:999px;font-size:14px;font-weight:800;justify-content:center;letter-spacing:0.05em" onclick="send('velto_speedtest_stop')">Stop</button>`
              : `<button style="min-width:146px;height:46px;border-radius:999px;border:none;background:linear-gradient(135deg,#06b6d4,#10b981);color:#04151a;font-size:15px;font-weight:900;cursor:pointer;letter-spacing:0.08em;box-shadow:0 8px 24px rgba(6,182,212,0.32)" onclick="send('velto_speedtest_start')">GO</button>`}
          </div>
        </div>

        <div style="display:flex;flex-direction:column;gap:14px;justify-content:center">
          <div class="metrics-grid" style="grid-template-columns:repeat(2,minmax(145px,1fr));gap:12px">
            <div class="metric-box" style="border-radius:20px;padding:18px"><div class="metric-lbl">PING</div><div id="st-ping" class="metric-val" style="font-size:30px;font-variant-numeric:tabular-nums">${s.pingMs > 0 ? s.pingMs.toFixed(0) : "--"}<span style="font-size:13px;color:var(--muted);font-weight:600;margin-left:4px">ms</span></div></div>
            <div class="metric-box" style="border-radius:20px;padding:18px"><div class="metric-lbl">JITTER</div><div id="st-jitter" class="metric-val" style="font-size:30px;font-variant-numeric:tabular-nums">${s.jitterMs > 0 ? s.jitterMs.toFixed(1) : "--"}<span style="font-size:13px;color:var(--muted);font-weight:600;margin-left:4px">ms</span></div></div>
            <div class="metric-box" style="border-radius:20px;padding:18px"><div class="metric-lbl">DOWNLOAD</div><div id="st-dl" class="metric-val" style="font-size:30px;color:#06b6d4;font-variant-numeric:tabular-nums">${s.downloadMbps > 0 ? s.downloadMbps.toFixed(1) : "--"}<span style="font-size:13px;color:var(--muted);font-weight:600;margin-left:4px">Mbps</span></div></div>
            <div class="metric-box" style="border-radius:20px;padding:18px"><div class="metric-lbl">UPLOAD</div><div id="st-ul" class="metric-val" style="font-size:30px;color:var(--emerald);font-variant-numeric:tabular-nums">${s.uploadMbps > 0 ? s.uploadMbps.toFixed(1) : "--"}<span style="font-size:13px;color:var(--muted);font-weight:600;margin-left:4px">Mbps</span></div></div>
          </div>

          <div class="diag-list" id="st-diag">
            ${renderDiagnosticsGrid(d)}
          </div>
        </div>
      </div>
    `;
  };

  let __vpnRegionFilter = "all";
  let __vpnSearchQuery = "";
  const VPN_REGION_MAP = {
    US:"americas", CA:"americas", BR:"americas", MX:"americas", AR:"americas", CL:"americas",
    GB:"europe", DE:"europe", NL:"europe", CH:"europe", FR:"europe", SE:"europe", NO:"europe", FI:"europe",
    ES:"europe", IT:"europe", PL:"europe", IE:"europe", AT:"europe", BE:"europe", RO:"europe", CZ:"europe",
    SG:"apac", JP:"apac", HK:"apac", KR:"apac", TW:"apac", IN:"apac", AU:"apac",
    AE:"mea", TR:"mea", ZA:"mea"
  };

  window.__setVpnFilter = (f) => { __vpnRegionFilter = f; render(); };
  window.__setVpnSearch = (q) => {
    __vpnSearchQuery = String(q || "");
    render();
    const inp = document.getElementById("vpn-region-search");
    if (inp) { inp.focus(); const len = inp.value.length; inp.setSelectionRange(len, len); }
  };

  const renderVpn = () => {
    const v = state.vpn || { status: "disconnected", countryCode: "US", countryName: "United States", city: "New York", dnsPrimary: "1.1.1.1", dnsSecondary: "1.0.0.1", latencyMs: 34, customProxyHost: "", customProxyPort: "", publicIp: "Checking...", directIp: "", ipLocation: "Detecting...", isp: "—", statusNote: "", protocolLabel: "Direct", activeRelayCount: 0, localProxyPort: 0, isExitRelayActive: false, isError: false, isBusy: false, servers: [] };
    const isConnected = v.status === "connected" && !!v.isExitRelayActive;
    const isConnecting = v.status === "connecting";
    const isError = !!v.isError && !isConnected && !isConnecting;
    const ringColor = isConnected ? "#10b981" : isConnecting ? "#f59e0b" : isError ? "#fb7185" : "#22d3ee";
    const statusLabel = isConnected ? "Connected · IP Protected" : isConnecting ? "Connecting & Verifying..." : isError ? "Relay Unavailable" : "Ready to Protect";
    const directLabel = v.directIp || (!isConnected && v.publicIp && v.publicIp !== "Checking..." ? v.publicIp : "Detecting...");
    const exitLabel = isConnected ? (v.publicIp || "Verified") : "Not Active";
    const ipChanged = isConnected && v.directIp && v.publicIp && v.directIp !== v.publicIp;

    const allServers = v.servers || [];
    const q = (__vpnSearchQuery || "").trim().toLowerCase();
    const filteredServers = allServers.filter(s => {
      if (q && !String(s.countryName).toLowerCase().includes(q) && !String(s.code).toLowerCase().includes(q) && !String(s.city).toLowerCase().includes(q)) return false;
      if (__vpnRegionFilter === "fast") return Number(s.latencyMs || 999) < 60;
      if (__vpnRegionFilter === "all") return true;
      return VPN_REGION_MAP[String(s.code || "").toUpperCase()] === __vpnRegionFilter;
    });

    const chipBtn = (id, label) => {
      const active = __vpnRegionFilter === id;
      return `<button onclick="window.__setVpnFilter('${id}')" style="padding:7px 14px;border-radius:999px;font-size:12px;font-weight:700;cursor:pointer;border:1px solid ${active ? "#06b6d4" : "var(--border)"};background:${active ? "rgba(6,182,212,0.14)" : "var(--card)"};color:${active ? "#0891b2" : "var(--muted)"}">${label}</button>`;
    };

    const serverCards = filteredServers.map(s => {
      const selected = s.code === v.countryCode;
      return `
        <button class="vpn-server-card ${selected ? "selected" : ""}" onclick="send('velto_vpn_select_country',{code:'${esc(s.code)}'})">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;width:100%">
            <span style="display:inline-flex;align-items:center;gap:8px;min-width:0">
              <span class="vpn-cc-pill">${esc(s.code)}</span>
              <span style="font-weight:700;font-size:13px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(s.countryName)}</span>
            </span>
            <span style="font-size:11px;font-weight:700;color:${selected ? "var(--emerald)" : (s.latencyMs < 60 ? "#10b981" : "var(--muted)")}">${s.latencyMs} ms</span>
          </div>
          <div style="font-size:11.5px;color:var(--muted);margin-top:6px">${esc(s.city)} · DNS ${esc(s.dnsPrimary)}</div>
        </button>
      `;
    }).join("");

    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Velto VPN</h1>
          <p class="page-sub">Encrypted browser tunnel with QUIC/WebRTC leak protection and live exit-IP verification.</p>
        </div>
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap">
          <button class="btn-soft" onclick="send('velto_vpn_refresh_ip')">Refresh IP</button>
          <button class="btn-soft" onclick="send('velto_vpn_reload_active')">Reload Tabs</button>
        </div>
      </div>

      <div style="background:linear-gradient(180deg,#061B22 0%,#0A2730 56%,#051318 100%);border:1px solid ${isConnected ? "rgba(16,185,129,0.45)" : isError ? "rgba(251,113,133,0.45)" : "rgba(34,211,238,0.25)"};border-radius:28px;padding:30px 24px;display:flex;flex-direction:column;align-items:center;text-align:center;gap:14px;color:#f8fafc;margin-bottom:16px">
        <div style="display:inline-flex;align-items:center;gap:8px;padding:5px 12px;border-radius:999px;background:rgba(14,43,53,0.85);border:1px solid rgba(255,255,255,0.12);font-size:11.5px;font-weight:700;letter-spacing:0.06em">
          <span style="width:8px;height:8px;border-radius:99px;background:${ringColor}"></span>
          <span>${esc(v.countryName)} (${esc(v.countryCode)}) · ${esc(v.protocolLabel || "Direct")}</span>
        </div>

        <button onclick="${isConnected ? "send('velto_vpn_disconnect')" : `send('velto_vpn_connect',{code:'${esc(v.countryCode)}',proxyHost:(document.getElementById('vpn-proxy-host')?.value||''),proxyPort:(document.getElementById('vpn-proxy-port')?.value||'')})`}" ${isConnecting ? "disabled" : ""} style="width:128px;height:128px;border-radius:999px;border:3px solid ${ringColor};box-shadow:0 0 0 10px ${isConnected ? "rgba(16,185,129,0.12)" : isError ? "rgba(251,113,133,0.10)" : "rgba(34,211,238,0.10)"},0 0 0 22px rgba(255,255,255,0.03);background:#0E2B35;display:inline-flex;flex-direction:column;align-items:center;justify-content:center;gap:6px;cursor:pointer;transition:transform .16s ease,border-color .16s ease">
          ${iconSvg("vpn", 40, ringColor)}
          <span style="font-size:11px;font-weight:900;letter-spacing:0.1em;color:${ringColor}">${isConnected ? "PROTECTED" : isConnecting ? "CONNECTING" : "TAP"}</span>
        </button>

        <div>
          <div style="font-size:24px;font-weight:800;color:${ringColor}">${statusLabel}</div>
          <div style="font-size:13px;color:#cbd5e1;margin-top:6px;max-width:600px;line-height:1.45">${esc(v.statusNote || "Tap the shield button or choose Auto Fastest Relay to route all browser tabs through a verified exit IP.")}</div>
        </div>

        <div style="display:flex;gap:10px;flex-wrap:wrap;justify-content:center">
          ${isConnected
            ? `<button class="btn-danger" style="border-radius:999px;padding:11px 26px;font-weight:800" onclick="send('velto_vpn_disconnect')">Disconnect</button>`
            : `<button style="border-radius:999px;padding:11px 26px;border:none;background:linear-gradient(135deg,#06b6d4,#10b981);color:#04151a;font-size:13.5px;font-weight:900;cursor:pointer" ${isConnecting ? "disabled" : ""} onclick="send('velto_vpn_connect',{code:'${esc(v.countryCode)}',proxyHost:(document.getElementById('vpn-proxy-host')?.value||''),proxyPort:(document.getElementById('vpn-proxy-port')?.value||'')})">${isConnecting ? "Verifying..." : "Connect " + esc(v.countryCode)}</button>`}
          <button style="border-radius:999px;padding:11px 20px;border:1px solid rgba(255,255,255,0.2);background:rgba(14,43,53,0.75);color:#f8fafc;font-size:13px;font-weight:700;cursor:pointer" ${isConnecting ? "disabled" : ""} onclick="send('velto_vpn_connect_auto')">⚡ Auto Fastest Relay</button>
        </div>
      </div>

      <div class="vpn-compare">
        <div class="metric-box">
          <div class="metric-lbl">Direct (Real) IP</div>
          <div class="metric-val" style="font-size:19px;font-variant-numeric:tabular-nums">${esc(directLabel)}</div>
          <div style="font-size:11.5px;color:var(--muted);margin-top:4px">${isConnected ? "Hidden from websites while tunneled" : esc(v.ipLocation)}</div>
        </div>
        <div class="metric-box" style="border-color:${isConnected ? "rgba(16,185,129,0.5)" : "var(--border)"}">
          <div class="metric-lbl">WebView2 Exit IP</div>
          <div class="metric-val" style="font-size:19px;color:${isConnected ? "var(--emerald)" : "var(--muted)"};font-variant-numeric:tabular-nums">${esc(exitLabel)}</div>
          <div style="font-size:11.5px;color:${ipChanged ? "var(--emerald)" : "var(--muted)"};margin-top:4px">${ipChanged ? "Verified different from your real IP" : (isConnected ? esc(v.ipLocation) : "Websites see your direct IP")}</div>
        </div>
        <div class="metric-box">
          <div class="metric-lbl">Active Location / ISP</div>
          <div class="metric-val" style="font-size:15px">${esc(v.ipLocation)}</div>
          <div style="font-size:11.5px;color:var(--muted);margin-top:4px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(v.isp)}</div>
        </div>
      </div>

      <div class="card" style="margin-bottom:16px">
        <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px">
          <div>
            <div style="font-weight:800;font-size:14px">Custom HTTP / SOCKS5 / SOCKS4 Proxy (Optional)</div>
            <div style="font-size:12px;color:var(--muted);margin-top:2px">Paste your own <code style="color:var(--accent)">socks5://host:port</code>, <code style="color:var(--accent)">socks4://host:port</code>, or <code style="color:var(--accent)">http://host:port</code> for dedicated fast speed.</div>
          </div>
          ${v.localProxyPort > 0 ? `<span class="pill accent">Tunnel Port 127.0.0.1:${v.localProxyPort}</span>` : ""}
        </div>
        <div style="display:flex;gap:10px;flex-wrap:wrap;margin-top:6px">
          <input id="vpn-proxy-host" class="input-field" style="flex:2;min-width:210px" placeholder="e.g. socks5://185.199.108.42:1080 or http://host:8080" value="${esc(v.customProxyHost || "")}" />
          <input id="vpn-proxy-port" class="input-field" style="flex:1;min-width:110px" placeholder="Port (if omitted)" value="${esc(v.customProxyPort || "")}" />
          <button class="btn-primary" ${isConnecting ? "disabled" : ""} onclick="send('velto_vpn_connect',{code:'${esc(v.countryCode)}',proxyHost:(document.getElementById('vpn-proxy-host')?.value||''),proxyPort:(document.getElementById('vpn-proxy-port')?.value||'')})">Test &amp; Connect</button>
        </div>
      </div>

      <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;margin:12px 0">
        <div style="font-weight:800;font-size:14px">Global Relay Regions (${filteredServers.length} / ${allServers.length})</div>
        <input id="vpn-region-search" class="input-field" style="max-width:260px;padding:7px 12px;font-size:12.5px" placeholder="Search country, city, or code..." value="${esc(__vpnSearchQuery)}" oninput="window.__setVpnSearch(this.value)" />
      </div>
      <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:12px">
        ${chipBtn("all", `All (${allServers.length})`)}
        ${chipBtn("fast", "Fast <60ms")}
        ${chipBtn("americas", "Americas")}
        ${chipBtn("europe", "Europe")}
        ${chipBtn("apac", "Asia-Pacific")}
        ${chipBtn("mea", "ME & Africa")}
      </div>
      <div class="vpn-server-grid">
        ${serverCards || `<div style="grid-column:1/-1;padding:24px;text-align:center;color:var(--muted);background:var(--card);border-radius:16px;border:1px solid var(--border)">No matching regions found.</div>`}
      </div>
    `;
  };

  const renderThemeStudioBody = (compact = false) => {
    const presetCards = THEME_PRESETS.map(p => `
      <button class="theme-option ${state.themeId === p.id ? "active" : ""}" onclick="send('velto_theme_select',{themeId:'${p.id}'})">
        <div class="theme-preview" style="background:${p.grad}"></div>
        <div style="font-weight:700;font-size:12.5px">${esc(p.name)}</div>
        <div style="font-size:11px;color:var(--muted)">${esc(p.sub)}</div>
      </button>
    `).join("");

    const activeCustomSrc = state.customWallpaperUrl || state.customWallpaperDataUri;
    const customActive = state.themeId === "custom" && !!activeCustomSrc;
    const accentDots = ACCENT_PRESETS.map(a => `
      <button class="accent-dot ${(state.accentPreset || "auto") === a.id ? "active" : ""}" title="${esc(a.label)}"
        style="background:linear-gradient(135deg,${a.c1},${a.c2})"
        onclick="window.__saveSetting('accentPreset','${a.id}')"></button>
    `).join("");

    const savedThumbs = (state.uploadedWallpapers || []).map(fname => {
      const isCur = state.customWallpaperFile === fname && state.themeId === "custom";
      const thumbUrl = wallpaperUrlFor(fname);
      return `
        <div class="thumb-item ${isCur ? "active" : ""}" data-file="${esc(fname)}" onclick="send('velto_theme_pick_wallpaper',{fileName:this.dataset.file})" title="${esc(fname)}">
          <img src="${esc(thumbUrl)}" alt="${esc(fname)}" onerror="this.style.display='none';this.nextElementSibling.style.display='flex'" />
          <div style="display:none;width:100%;height:100%;align-items:center;justify-content:center;background:var(--card);font-size:10px;padding:4px;text-align:center">${esc(fname)}</div>
          <button class="thumb-del" title="Delete wallpaper" data-file="${esc(fname)}" onclick="event.stopPropagation(); send('velto_theme_delete_wallpaper',{fileName:this.dataset.file})">✕</button>
        </div>
      `;
    }).join("");

    const lid = activeLayoutId();
    const wireframeFor = (id) => {
      if (id === "zen") return `<div class="layout-wireframe" style="align-items:center"><div class="wf-bar" style="width:42%"></div><div class="wf-bar" style="width:74%;height:9px;opacity:.45"></div><div class="wf-bar" style="width:58%;height:6px;opacity:.3"></div></div>`;
      if (id === "cockpit") return `<div class="layout-wireframe"><div class="wf-row"><div style="flex:1.5;display:flex;flex-direction:column;gap:4px"><div class="wf-bar"></div><div class="wf-row"><div class="wf-box"></div><div class="wf-box"></div></div></div><div class="wf-box" style="flex:1;height:42px"></div></div></div>`;
      if (id === "classic") return `<div class="layout-wireframe" style="align-items:center"><div class="wf-bar" style="width:30%"></div><div class="wf-bar" style="width:78%;height:10px"></div><div class="wf-row" style="gap:6px"><div class="wf-box" style="width:12px;height:12px;border-radius:99px"></div><div class="wf-box" style="width:12px;height:12px;border-radius:99px"></div><div class="wf-box" style="width:12px;height:12px;border-radius:99px"></div></div></div>`;
      return `<div class="layout-wireframe"><div class="wf-bar" style="width:68%;margin:0 auto"></div><div class="wf-row"><div class="wf-box"></div><div class="wf-box"></div><div class="wf-box"></div></div></div>`;
    };

    const layoutCards = UI_LAYOUTS.map(l => `
      <button class="layout-option ${lid === l.id ? "active" : ""}" onclick="window.__setUiLayout('${l.id}')">
        ${wireframeFor(l.id)}
        <div style="font-weight:700;font-size:12.5px">${esc(l.name)}</div>
        <div style="font-size:11px;color:var(--muted)">${esc(l.sub)}</div>
      </button>
    `).join("");

    const blurId = compact ? "m-blur-lbl" : "s-blur-lbl";
    const dimId = compact ? "m-dim-lbl" : "s-dim-lbl";
    return `
      <div style="margin-bottom:6px">
        <div style="font-weight:800;font-size:15px">Desktop UI Style</div>
        <div style="font-size:12px;color:var(--muted)">Switch the browser shell, tab bar style, URL omnibox look &amp; start workspace.</div>
      </div>
      <div class="layout-grid">${layoutCards}</div>

      <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:10px;margin-bottom:8px">
        <div>
          <div style="font-weight:800;font-size:16px">Themes &amp; Custom PC Wallpaper</div>
          <div style="font-size:12px;color:var(--muted)">Switch built-in aurora themes or upload any image from your computer.</div>
        </div>
        <button class="btn-primary" onclick="send('velto_theme_upload_image')">${iconSvg("upload", 15, "#fff")} Upload Image from PC</button>
      </div>

      <div class="theme-grid">
        ${presetCards}
        ${activeCustomSrc ? `
          <button class="theme-option ${customActive ? "active" : ""}" onclick="send('velto_theme_select',{themeId:'custom'})">
            <div class="theme-preview" style="background:url('${esc(activeCustomSrc)}') center/cover no-repeat"></div>
            <div style="font-weight:700;font-size:12.5px">Custom PC Image</div>
            <div style="font-size:11px;color:var(--muted)">Uploaded photo</div>
          </button>
        ` : ""}
      </div>

      ${savedThumbs ? `
        <div style="margin-bottom:14px">
          <div style="font-size:11.5px;font-weight:700;color:var(--muted);margin-bottom:6px">SAVED PC WALLPAPERS</div>
          <div style="display:flex;flex-wrap:wrap;gap:8px">${savedThumbs}</div>
        </div>
      ` : ""}

      <div style="display:grid;grid-template-columns:${compact ? "1fr" : "1fr 1fr"};gap:12px;margin-bottom:12px">
        <div class="form-group" style="margin:0">
          <label>Backdrop Blur (<span id="${blurId}">${state.wallpaperBlurPx || 0}px</span>)</label>
          <input type="range" min="0" max="24" value="${state.wallpaperBlurPx || 0}"
            oninput="window.__previewSlider('wallpaperBlurPx', Number(this.value), '${blurId}', 'px')"
            onchange="window.__commitSlider('wallpaperBlurPx', Number(this.value))" />
        </div>
        <div class="form-group" style="margin:0">
          <label>Overlay Dimming (<span id="${dimId}">${state.wallpaperDimPercent ?? 32}%</span>)</label>
          <input type="range" min="10" max="85" value="${state.wallpaperDimPercent ?? 32}"
            oninput="window.__previewSlider('wallpaperDimPercent', Number(this.value), '${dimId}', '%')"
            onchange="window.__commitSlider('wallpaperDimPercent', Number(this.value))" />
        </div>
      </div>

      <div>
        <div style="font-size:11.5px;font-weight:700;color:var(--muted);margin-bottom:6px">ACCENT GLOW COLOR</div>
        <div class="theme-swatch-row">${accentDots}</div>
      </div>
    `;
  };

  const renderShieldDashboard = () => {
    const sh = state.shieldStats || { adsBlocked: 0, youTubeAdsBlocked: 0, trackersBlocked: 0, savedBytes: 0, topDomains: [] };
    const ads = sh.adsBlocked || 0;
    const yt = sh.youTubeAdsBlocked || 0;
    const trk = sh.trackersBlocked || 0;
    const total = Math.max(0, sh.totalBlocked ?? (ads + yt + trk));
    const safeDenom = Math.max(1, total);
    const pAds = Math.round((ads * 100) / safeDenom);
    const pYt = Math.round((yt * 100) / safeDenom);
    const pTrk = Math.max(0, 100 - pAds - pYt);
    const domains = Array.isArray(sh.topDomains) ? sh.topDomains : [];
    const maxDom = Math.max(1, domains.length > 0 ? (domains[0].count || 1) : 1);

    const domRows = domains.length === 0
      ? `<div style="padding:18px 0;color:var(--muted);font-size:13px">No blocked requests recorded yet. Browse any website or YouTube video to watch live protection metrics populate in real time.</div>`
      : domains.map(d => {
          const pct = Math.max(6, Math.round(((d.count || 0) * 100) / maxDom));
          const catColor = d.category === "YouTubeAd" ? "var(--rose)" : (d.category === "Tracker" ? "var(--cyan)" : "var(--amber)");
          const catLabel = d.category === "YouTubeAd" ? "YouTube Ad" : (d.category === "Tracker" ? "Tracker" : "Display Ad");
          return `
            <div style="display:flex;flex-direction:column;gap:6px;padding:10px 12px;border-radius:12px;background:var(--card-soft);border:1px solid var(--border)">
              <div style="display:flex;align-items:center;justify-content:space-between;gap:10px">
                <div style="display:flex;align-items:center;gap:8px;min-width:0">
                  <span style="width:9px;height:9px;border-radius:50%;background:${catColor};flex-shrink:0"></span>
                  <strong style="font-size:13.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${esc(d.domain)}</strong>
                  <span class="pill" style="font-size:10.5px;padding:2px 8px;color:${catColor};border-color:var(--border)">${catLabel}</span>
                </div>
                <div style="display:flex;align-items:center;gap:12px;flex-shrink:0;font-size:12.5px">
                  <span style="color:var(--emerald);font-weight:700">${fmtSavedBytes(d.savedBytes)}</span>
                  <strong>${d.count} hits</strong>
                </div>
              </div>
              <div style="height:5px;border-radius:999px;background:rgba(148,163,184,0.16);overflow:hidden">
                <div style="height:100%;width:${pct}%;background:${catColor};border-radius:999px"></div>
              </div>
            </div>
          `;
        }).join("");

    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Velto Shield Live Breakdown</h1>
          <p class="page-sub">Real-time network filtering across Display Ads, YouTube Video Ads, Trackers &amp; saved data bandwidth.</p>
        </div>
        <div style="display:flex;gap:8px;flex-wrap:wrap">
          <span class="status-pill ok">${iconSvg("shield", 14, "currentColor")} ${state.adBlockerEnabled ? "Shield Active" : "Shield Paused"}</span>
          <button class="btn-soft" onclick="send('velto_shield_reset')">${iconSvg("trash", 14, "currentColor")} Reset Stats</button>
        </div>
      </div>

      <div class="kpi-row" style="grid-template-columns:repeat(auto-fit,minmax(170px,1fr));margin-bottom:18px">
        <div class="kpi">
          <small>Total Blocked</small>
          <strong id="sh-kpi-total" style="color:var(--emerald)">${total}</strong>
        </div>
        <div class="kpi">
          <small>Display &amp; Banner Ads</small>
          <strong id="sh-kpi-ads" style="color:var(--amber)">${ads}</strong>
        </div>
        <div class="kpi">
          <small>YouTube / Video Ads</small>
          <strong id="sh-kpi-yt" style="color:var(--rose)">${yt}</strong>
        </div>
        <div class="kpi">
          <small>Trackers &amp; Analytics</small>
          <strong id="sh-kpi-trk" style="color:var(--cyan)">${trk}</strong>
        </div>
        <div class="kpi">
          <small>Data Bandwidth Saved</small>
          <strong id="sh-kpi-bytes" style="color:var(--accent)">${fmtSavedBytes(sh.savedBytes)}</strong>
        </div>
      </div>

      <div class="cards-grid" style="margin-bottom:16px">
        <div class="card">
          <div style="font-weight:800;font-size:16px">Threat Category Distribution</div>
          <div style="font-size:12.5px;color:var(--muted)">Live split of filtered ad networks, YouTube ad streams, and telemetry beacons.</div>
          <div id="sh-bar-wrap" style="height:14px;border-radius:999px;background:var(--card-soft);border:1px solid var(--border);overflow:hidden;display:flex;margin:6px 0">
            ${total > 0 ? `
              <div style="width:${pAds}%;background:var(--amber)" title="Ads ${pAds}%"></div>
              <div style="width:${pYt}%;background:var(--rose)" title="YouTube Ads ${pYt}%"></div>
              <div style="width:${pTrk}%;background:var(--cyan)" title="Trackers ${pTrk}%"></div>
            ` : `<div style="width:100%;background:rgba(148,163,184,0.2)"></div>`}
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:14px;font-size:12.5px">
            <span><strong style="color:var(--amber)">● Ads</strong> ${ads} (${total > 0 ? pAds : 0}%)</span>
            <span><strong style="color:var(--rose)">● YouTube</strong> ${yt} (${total > 0 ? pYt : 0}%)</span>
            <span><strong style="color:var(--cyan)">● Trackers</strong> ${trk} (${total > 0 ? pTrk : 0}%)</span>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Protection Engine Controls</div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Ad &amp; Tracker Shield</div><div style="font-size:12px;color:var(--muted)">Blocks ad networks &amp; telemetry scripts</div></div>
            <label class="switch"><input type="checkbox" ${state.adBlockerEnabled ? "checked" : ""} onchange="window.__saveSetting('adBlockerEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">YouTube Ad &amp; Sponsor Skipper</div><div style="font-size:12px;color:var(--muted)">Blocks video ad streams &amp; auto-skips overlays</div></div>
            <label class="switch"><input type="checkbox" ${state.youTubeAdBlockEnabled ? "checked" : ""} onchange="window.__saveSetting('youTubeAdBlockEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">HTTPS-Only Mode</div><div style="font-size:12px;color:var(--muted)">Upgrade insecure connections automatically</div></div>
            <label class="switch"><input type="checkbox" ${state.httpsOnlyEnabled ? "checked" : ""} onchange="window.__saveSetting('httpsOnlyEnabled', this.checked)"><span class="slider"></span></label>
          </div>
        </div>
      </div>

      <div class="card">
        <div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px;margin-bottom:6px">
          <div>
            <div style="font-weight:800;font-size:16px">Top Blocked Domains</div>
            <div style="font-size:12px;color:var(--muted)">Most active ad servers and tracker hosts blocked across your tabs</div>
          </div>
          <span class="pill ok">${domains.length} hosts tracked</span>
        </div>
        <div id="sh-domains-list" style="display:flex;flex-direction:column;gap:8px">${domRows}</div>
      </div>
    `;
  };

  const renderSettings = () => {
    const r = state.releaseInfo;
    const acc = state.account || {};
    const sh = state.shieldStats || {};
    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">Settings</h1>
          <p class="page-sub">Google Account sync, themes, custom wallpaper uploads, Velto Shield protection &amp; in-app updates.</p>
        </div>
      </div>

      <div class="card" style="margin-bottom:16px">
        ${renderThemeStudioBody(false)}
      </div>

      <div class="cards-grid">
        <div class="card">
          <div style="display:flex;align-items:center;gap:12px">
            <div class="quick-icon" style="background:${acc.isSignedIn ? "rgba(16,185,129,0.16)" : "rgba(59,130,246,0.14)"}">
              ${iconSvg(acc.isSignedIn ? "cloud" : "user", 20, acc.isSignedIn ? "var(--emerald)" : "var(--accent)")}
            </div>
            <div style="min-width:0;flex:1">
              <div style="font-weight:800;font-size:16px">${acc.isSignedIn ? esc(acc.displayName || "Google Account") : "Google Account &amp; Cloud Sync"}</div>
              <div style="font-size:12px;color:var(--muted);overflow:hidden;text-overflow:ellipsis">${acc.isSignedIn ? esc(acc.email) : "Sign in to sync passwords, themes, bookmarks, history &amp; Shield stats across PC and Android"}</div>
            </div>
          </div>
          <div style="font-size:12.5px;color:${acc.isSignedIn ? "var(--emerald)" : "var(--muted)"}">
            ${esc(acc.syncStatusText || "")}${acc.isSignedIn && acc.lastSyncLabel ? " · Last sync: " + esc(acc.lastSyncLabel) : ""}
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:auto">
            ${acc.isSignedIn ? `
              <button class="btn-primary" onclick="send('velto_auth_sync_now')" ${acc.isSyncing ? "disabled" : ""}>${iconSvg("cloud", 14, "#fff")} ${acc.isSyncing ? "Syncing..." : "Sync Now"}</button>
              <button class="btn-soft" onclick="send('velto_auth_signout')">Sign Out</button>
            ` : `
              <button class="btn-primary" onclick="send('velto_auth_signin')">${iconSvg("user", 14, "#fff")} Sign in with Google</button>
            `}
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Appearance &amp; Shell</div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Dark Mode Chrome</div><div style="font-size:12px;color:var(--muted)">Dark frame &amp; glass contrast across tabs</div></div>
            <label class="switch"><input type="checkbox" ${state.darkMode ? "checked" : ""} onchange="window.__saveSetting('darkMode', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Show Bookmarks Bar</div><div style="font-size:12px;color:var(--muted)">Pin quick-access bookmark bar below omnibox</div></div>
            <label class="switch"><input type="checkbox" ${state.showBookmarksBar ? "checked" : ""} onchange="window.__saveSetting('showBookmarksBar', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Keep Sidebar Expanded</div><div style="font-size:12px;color:var(--muted)">Show full labels alongside navigation icons</div></div>
            <label class="switch"><input type="checkbox" ${state.sidebarExpanded ? "checked" : ""} onchange="window.__saveSetting('sidebarExpanded', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:6px 0">
            <div><div style="font-weight:600">Default Page Zoom</div><div style="font-size:12px;color:var(--muted)">Current scale: ${state.zoomPercent}%</div></div>
            <div style="display:flex;gap:6px">
              <button class="btn-soft" onclick="send('velto_zoom',{delta:-10})">−</button>
              <button class="btn-soft" onclick="send('velto_zoom',{reset:true})">${state.zoomPercent}%</button>
              <button class="btn-soft" onclick="send('velto_zoom',{delta:10})">+</button>
            </div>
          </div>
        </div>

        <div class="card">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;flex-wrap:wrap">
            <div style="font-weight:800;font-size:16px">Velto Shield, Privacy &amp; Security</div>
            <div style="display:flex;gap:6px;flex-wrap:wrap">
              <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="window.__openShieldStatsModal()">${sh.totalBlocked || 0} blocked · Stats</button>
              <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="send('velto_open_clear_history')">${iconSvg("trash", 12, "currentColor")} Clear Data</button>
            </div>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Ad &amp; Tracker Blocker</div><div style="font-size:12px;color:var(--muted)">Filter analytics &amp; ad-network requests</div></div>
            <label class="switch"><input type="checkbox" ${state.adBlockerEnabled ? "checked" : ""} onchange="window.__saveSetting('adBlockerEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">YouTube Ad &amp; Sponsor Skipper</div><div style="font-size:12px;color:var(--muted)">Fast-skip pre-roll &amp; overlay ads</div></div>
            <label class="switch"><input type="checkbox" ${state.youTubeAdBlockEnabled ? "checked" : ""} onchange="window.__saveSetting('youTubeAdBlockEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">HTTPS-Only Mode</div><div style="font-size:12px;color:var(--muted)">Upgrade insecure HTTP navigations</div></div>
            <label class="switch"><input type="checkbox" ${state.httpsOnlyEnabled ? "checked" : ""} onchange="window.__saveSetting('httpsOnlyEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Send &quot;Do Not Track&quot; &amp; GPC</div><div style="font-size:12px;color:var(--muted)">Attach DNT &amp; Sec-GPC privacy headers</div></div>
            <label class="switch"><input type="checkbox" ${state.sendDoNotTrack ? "checked" : ""} onchange="window.__saveSetting('sendDoNotTrack', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Block Third-Party Cookies</div><div style="font-size:12px;color:var(--muted)">Prevent cross-site cookie tracking on subresources</div></div>
            <label class="switch"><input type="checkbox" ${state.blockThirdPartyCookies ? "checked" : ""} onchange="window.__saveSetting('blockThirdPartyCookies', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Safe Browsing Check</div><div style="font-size:12px;color:var(--muted)">Guard against deceptive &amp; malicious sites</div></div>
            <label class="switch"><input type="checkbox" ${state.safeBrowsingEnabled ? "checked" : ""} onchange="window.__saveSetting('safeBrowsingEnabled', this.checked)"><span class="slider"></span></label>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Search Engine, Suggestions &amp; Proxy</div>
          <div class="form-group">
            <label>Default Search Engine</label>
            <select class="input-field" onchange="window.__saveSetting('searchEngine', this.value)">
              ${["Google", "DuckDuckGo", "Brave", "Bing", "YouTube", "Perplexity", "Custom"].map(eng => `<option value="${eng}" ${state.searchEngine === eng ? "selected" : ""}>${eng}</option>`).join("")}
            </select>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0;margin-bottom:8px">
            <div><div style="font-weight:600">Live Search Suggestions</div><div style="font-size:12px;color:var(--muted)">Autocomplete queries, history &amp; bookmarks in Omnibox and Start page</div></div>
            <label class="switch"><input type="checkbox" ${state.searchSuggestionsEnabled ? "checked" : ""} onchange="window.__saveSetting('searchSuggestionsEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div class="form-group">
            <label>Custom Search URL Template (use %s for query)</label>
            <div style="display:flex;gap:8px">
              <input id="custom-eng-inp" class="input-field" style="flex:1" placeholder="https://kagi.com/search?q=%s" value="${esc(state.customSearchUrlTemplate || "")}" />
              <button class="btn-soft" onclick="window.__saveSetting('customSearchUrlTemplate', document.getElementById('custom-eng-inp').value)">Save</button>
            </div>
          </div>
          <div class="form-group" style="margin-bottom:4px">
            <label>Custom HTTP Proxy (restart browser to apply)</label>
            <div style="display:flex;gap:8px">
              <input id="proxy-inp" class="input-field" style="flex:1" placeholder="http://host:port" value="${esc(state.customProxyAddress)}" />
              <button class="btn-soft" onclick="window.__saveSetting('customProxyAddress', document.getElementById('proxy-inp').value)">Save</button>
            </div>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">On Startup, Home &amp; Downloads</div>
          <div class="form-group">
            <label>On Startup</label>
            <select class="input-field" onchange="window.__saveSetting('startupBehavior', this.value)">
              <option value="newtab" ${state.startupBehavior === "newtab" ? "selected" : ""}>Open the New Tab page</option>
              <option value="continue" ${state.startupBehavior === "continue" ? "selected" : ""}>Continue where you left off</option>
              <option value="specific" ${state.startupBehavior === "specific" ? "selected" : ""}>Open a specific page</option>
            </select>
          </div>
          <div class="form-group">
            <label>Startup Page URL</label>
            <div style="display:flex;gap:8px">
              <input id="startup-url-inp" class="input-field" style="flex:1" placeholder="https://..." value="${esc(state.startupUrl || "velto://start")}" />
              <button class="btn-soft" onclick="window.__saveSetting('startupUrl', document.getElementById('startup-url-inp').value)">Save</button>
            </div>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Show Home Button</div><div style="font-size:12px;color:var(--muted)">Display Home icon on the top toolbar</div></div>
            <label class="switch"><input type="checkbox" ${state.showHomeButton ? "checked" : ""} onchange="window.__saveSetting('showHomeButton', this.checked)"><span class="slider"></span></label>
          </div>
          <div class="form-group" style="margin-top:6px">
            <label>Home Button Destination</label>
            <div style="display:flex;gap:8px">
              <input id="home-url-inp" class="input-field" style="flex:1" placeholder="velto://start or https://..." value="${esc(state.homepageUrl || "velto://start")}" />
              <button class="btn-soft" onclick="window.__saveSetting('homepageUrl', document.getElementById('home-url-inp').value)">Save</button>
            </div>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;padding:4px 0">
            <div><div style="font-weight:600">Ask where to save each file</div><div style="font-size:12px;color:var(--muted)">Open Save As prompt before downloading</div></div>
            <label class="switch"><input type="checkbox" ${state.askDownloadLocation ? "checked" : ""} onchange="window.__saveSetting('askDownloadLocation', this.checked)"><span class="slider"></span></label>
          </div>
        </div>

        <div class="card">
          <div style="display:flex;align-items:center;gap:12px">
            <div class="quick-icon" style="background:rgba(59,130,246,0.14)">${iconSvg("desktop", 20, "var(--accent)")}</div>
            <div>
              <div style="font-weight:800;font-size:16px">Windows PC Installation</div>
              <div style="font-size:12px;color:var(--muted)">${state.pcInstalled ? "Installed in Windows AppData & Start Menu" : "Running portable — install to pin on Desktop & Apps"}</div>
            </div>
          </div>
          <div style="font-size:12.5px;color:var(--muted);word-break:break-all">${esc(state.installedExePath)}</div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:auto">
            <button class="${state.pcInstalled ? "btn-soft" : "btn-primary"}" onclick="send('velto_pc_install')">${state.pcInstalled ? "Refresh Shortcuts & Repair Install" : "Install Velto-Browser on PC"}</button>
          </div>
        </div>

        <div class="card">
          <div style="font-weight:800;font-size:16px">Chrome Tools, DevTools &amp; Shortcuts</div>
          <div style="font-size:12.5px;color:var(--muted);line-height:1.65">
            <div><strong style="color:var(--text)">F12 / Ctrl+Shift+I</strong> DevTools · <strong style="color:var(--text)">Ctrl+Shift+C</strong> Element Picker</div>
            <div><strong style="color:var(--text)">Alt+Shift+F</strong> Fake Fill · <strong style="color:var(--text)">Ctrl+L</strong> Omnibox · <strong style="color:var(--text)">Ctrl+Shift+N</strong> Incognito</div>
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:6px;margin-top:4px">
            <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="send('velto_feature_qr_page')">Create Page QR</button>
            <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="send('velto_feature_screenshot')">Screenshot</button>
            <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="send('velto_feature_pip')">Picture-in-Picture</button>
            <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="send('velto_feature_translate')">Translate Page</button>
            <button class="btn-soft" style="padding:5px 10px;font-size:12px" onclick="send('velto_feature_reader_mode')">Reader Mode</button>
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:auto">
            <button class="btn-primary" onclick="send('velto_open_devtools')">Open DevTools</button>
            <button class="btn-soft" onclick="window.__nav('velto://extensions')">Extensions</button>
            <button class="btn-danger" onclick="send('velto_setting_reset')">Reset Defaults</button>
          </div>
        </div>

        <div class="card">
          <div style="display:flex;align-items:center;gap:12px">
            <div class="quick-icon" style="background:rgba(16,185,129,0.16)">${iconSvg("lock", 20, "var(--emerald)")}</div>
            <div>
              <div style="font-weight:800;font-size:16px">Encrypted JSON Backup</div>
              <div style="font-size:12px;color:var(--muted)">AES-256-GCM + PBKDF2-SHA256 portable archive</div>
            </div>
          </div>
          <div style="font-size:12.5px;color:var(--muted);line-height:1.55">
            Export or restore your bookmarks, browsing history, and saved passwords as a passphrase-encrypted <strong style="color:var(--text)">.json</strong> file compatible with both Velto-Browser Android and Windows.
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:auto">
            <button class="btn-primary" onclick="window.__openBackupModal('export')">${iconSvg("lock", 14, "#fff")} Export Encrypted JSON</button>
            <button class="btn-soft" onclick="window.__openBackupModal('import')">Restore Backup</button>
          </div>
        </div>

        <div class="card">
          <div style="display:flex;align-items:center;gap:12px">
            ${veltoBrandSvg(44, true)}
            <div>
              <div style="font-weight:800;font-size:16px">Velto-Browser Desktop v${esc(state.currentVersion)}</div>
              <div style="font-size:12px;color:var(--muted)">Chromium WebView2 Engine · In-App Self-Updater</div>
            </div>
          </div>
          <div style="font-size:13px;color:var(--muted)">${r ? esc(r.message) : "Check for updates, download, and install cleanly inside this window."}</div>
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:auto">
            <button class="btn-primary" onclick="send('velto_open_update_modal')">${iconSvg("update", 15, "#fff")} Check &amp; Update In-App</button>
          </div>
        </div>
      </div>
    `;
  };

  const renderUpdateModal = () => {
    const um = document.getElementById("update-modal");
    if (!um) return;
    if (!state.showUpdateModal) {
      um.classList.remove("open");
      um.innerHTML = "";
      return;
    }

    const r = state.releaseInfo;
    const dl = state.updateDownload || { state: "Idle", downloadedBytes: 0, totalBytes: 0, speedMbps: 0, stagedExePath: null, errorMessage: null };
    const dlMb = (dl.downloadedBytes / (1024 * 1024)).toFixed(1);
    const totMb = dl.totalBytes > 0 ? (dl.totalBytes / (1024 * 1024)).toFixed(1) : (r && r.exeSizeBytes > 0 ? (r.exeSizeBytes / (1024 * 1024)).toFixed(1) : "?");
    const pct = dl.state === "Ready" ? 100 : (dl.totalBytes > 0 ? Math.min(100, Math.round(dl.downloadedBytes * 100 / dl.totalBytes)) : 0);

    let bodyHtml = "";
    if (state.isCheckingUpdate) {
      bodyHtml = `<div style="padding:18px 0;color:var(--accent);font-weight:600">Checking latest release v1.1.x from Velto release channel...</div>`;
    } else if (!r) {
      bodyHtml = `<div style="padding:12px 0;color:var(--muted)">Click Check Again to fetch release details cleanly inside Velto-Browser.</div>`;
    } else if (!r.ok) {
      bodyHtml = `<div class="pill bad" style="margin:8px 0">${esc(r.message)}</div>`;
    } else {
      const sizeStr = r.exeSizeBytes > 0 ? ` · ${(r.exeSizeBytes / (1024 * 1024)).toFixed(1)} MB` : "";
      bodyHtml = `
        <div style="display:flex;align-items:center;gap:8px;margin-bottom:10px;flex-wrap:wrap">
          <span class="pill ${r.isUpdateAvailable ? "accent" : "ok"}">${r.isUpdateAvailable ? "Update Ready: " + esc(r.tagName) : "Up to Date: " + esc(r.tagName)}</span>
          <span style="font-size:12.5px;color:var(--muted)">Installed: v${esc(state.currentVersion)}${sizeStr}</span>
        </div>
        <div style="background:var(--card-soft);border:1px solid var(--border);border-radius:14px;padding:13px 15px;font-size:12.5px;line-height:1.55;color:var(--text);white-space:pre-line;max-height:170px;overflow-y:auto;margin-bottom:14px">${esc(r.releaseNotes || r.message)}</div>
      `;

      if (dl.state === "Downloading") {
        bodyHtml += `
          <div style="margin-bottom:14px">
            <div style="display:flex;justify-content:space-between;font-size:12.5px;font-weight:600;margin-bottom:6px">
              <span>Downloading inside Velto-Browser... ${pct}%</span>
              <span>${dlMb} / ${totMb} MB · ${dl.speedMbps.toFixed(1)} MB/s</span>
            </div>
            <div class="prog-track"><div class="prog-fill" style="width:${pct}%"></div></div>
          </div>
        `;
      } else if (dl.state === "Ready") {
        bodyHtml += `<div class="pill ok" style="margin-bottom:12px;padding:8px 12px;font-size:12.5px">Package downloaded (${dlMb} MB). Ready to install &amp; relaunch!</div>`;
      } else if (dl.state === "Failed" && dl.errorMessage) {
        bodyHtml += `<div class="pill bad" style="margin-bottom:12px">${esc(dl.errorMessage)}</div>`;
      }
    }

    let footerHtml = `<button class="btn-soft" onclick="send('velto_update_dismiss')">Close</button>`;
    if (!state.isCheckingUpdate) {
      if (dl.state === "Downloading") {
        footerHtml += `<button class="btn-danger" onclick="send('velto_update_cancel')">Cancel Download</button>`;
      } else if (dl.state === "Ready") {
        footerHtml += `<button class="btn-primary" onclick="send('velto_update_apply')">Install Update &amp; Restart</button>`;
      } else if (r && r.ok && r.exeUrl) {
        footerHtml += `<button class="btn-soft" onclick="send('velto_open_update_modal')">Re-check</button>`;
        footerHtml += `<button class="btn-primary" onclick="send('velto_update_download')">${r.isUpdateAvailable ? "Download Update (" + esc(r.tagName) + ")" : "Re-download & Install (" + esc(r.tagName) + ")"}</button>`;
      } else {
        footerHtml += `<button class="btn-primary" onclick="send('velto_open_update_modal')">Check Again</button>`;
      }
    }

    um.innerHTML = `
      <div class="modal-box">
        <div style="display:flex;align-items:center;gap:13px;margin-bottom:16px">
          ${veltoBrandSvg(44, true)}
          <div>
            <h3 style="margin:0;font-size:18px;font-weight:800">Velto-Browser In-App Update</h3>
            <div style="font-size:12px;color:var(--muted)">Downloads &amp; installs directly — stays inside Velto-Browser</div>
          </div>
        </div>
        ${bodyHtml}
        <div style="display:flex;justify-content:flex-end;gap:8px;flex-wrap:wrap">${footerHtml}</div>
      </div>
    `;
    um.classList.add("open");
    um.onclick = (e) => { if (e.target === um) send("velto_update_dismiss"); };
  };

  const render = (animate = false) => {
    applyBodyClass();
    let mainContent = "";
    const animCls = animate ? " velto-enter" : "";
    if (state.route === "start" || state.route === "incognito") {
      mainContent = renderStartPage();
    } else {
      let body = "";
      if (state.route === "shield") body = renderShieldDashboard();
      else if (state.route === "passwords") body = renderPasswords();
      else if (state.route === "extensions") body = renderExtensions();
      else if (state.route === "downloads") body = renderDownloads();
      else if (state.route === "bookmarks") body = renderBookmarks();
      else if (state.route === "history") body = renderHistory();
      else if (state.route === "vpn") body = renderVpn();
      else if (state.route === "speedtest") body = renderSpeedTest();
      else if (state.route === "settings") body = renderSettings();
      mainContent = `<main class="main-pane${animCls}">${body}</main>`;
    }
    const html = `<div class="velto-shell ${isSidebarExpanded() ? "sb-expanded" : ""}">${renderUnifiedSidebar()}${mainContent}</div>`;
    document.getElementById("app").innerHTML = html;
    renderUpdateModal();
    if (state.route === "speedtest") {
      drawSpeedGauge(state.speedTest.gaugeMbps || 0, document.body.classList.contains("dark"));
    }
  };

  window.veltoSwitchRoute = (route, nextState) => {
    if (nextState) state = { ...state, ...nextState };
    state.route = route || state.route;
    extDetailId = null;
    window.__hideStartSuggest && window.__hideStartSuggest();
    render(true);
    window.scrollTo({ top: 0, behavior: "auto" });
  };

  window.__setUiLayout = (layoutId) => {
    state.uiLayoutId = layoutId;
    send("velto_layout_select", { uiLayoutId: layoutId });
    render();
    const mr = document.getElementById("modal-root");
    if (mr && mr.classList.contains("open") && mr.querySelector(".theme-grid")) {
      window.__openThemeStudio();
    }
    const found = UI_LAYOUTS.find(l => l.id === layoutId);
    toast((found ? found.name : "UI Style") + " applied");
  };

  window.__toggleSidebar = () => {
    const next = !isSidebarExpanded();
    state.sidebarExpanded = next;
    const sb = document.querySelector(".velto-sidebar");
    if (sb) sb.classList.toggle("expanded", next);
    const sh = document.querySelector(".velto-shell");
    if (sh) sh.classList.toggle("sb-expanded", next);
    send("velto_setting_update", { key: "sidebarExpanded", value: next, silent: true });
  };

  window.__previewSlider = (key, val, labelId, suffix) => {
    state[key] = val;
    const lbl = document.getElementById(labelId);
    if (lbl) lbl.textContent = val + suffix;
    renderBackdropLayer();
  };

  window.__commitSlider = (key, val) => {
    state[key] = val;
    send("velto_setting_update", { key, value: val, silent: true });
    renderBackdropLayer();
  };

  window.__openSetPinModal = () => {
    openModal(`
      <h3 style="margin:0 0 8px">Protect Vault with Master PIN</h3>
      <p style="margin:0 0 14px;font-size:12.5px;color:var(--muted)">Your passwords remain encrypted with AES-256-GCM + DPAPI. Requiring a PIN prevents unauthorized viewing or autofill.</p>
      <div class="form-group"><label>New Master PIN (4+ characters)</label><input id="m-pin-1" type="password" class="input-field" placeholder="Enter PIN" autofocus /></div>
      <div class="form-group"><label>Confirm Master PIN</label><input id="m-pin-2" type="password" class="input-field" placeholder="Repeat PIN" /></div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-primary" onclick="const p1=document.getElementById('m-pin-1').value, p2=document.getElementById('m-pin-2').value; if(p1.length<4){toast('PIN must be 4+ characters');return;} if(p1!==p2){toast('PINs do not match');return;} send('velto_pw_set_pin',{pin:p1}); document.getElementById('modal-root').classList.remove('open');">Enable Vault PIN</button>
      </div>
    `);
  };

  window.__openRemovePinModal = () => {
    openModal(`
      <h3 style="margin:0 0 8px">Remove Master Vault PIN</h3>
      <p style="margin:0 0 14px;font-size:12.5px;color:var(--muted)">Confirm your current Vault PIN to remove PIN locking. Passwords stay AES-256-GCM + DPAPI encrypted.</p>
      <div class="form-group"><label>Current Master PIN</label><input id="m-pin-cur" type="password" class="input-field" placeholder="Enter current PIN" autofocus /></div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-danger" onclick="const p=document.getElementById('m-pin-cur').value; if(!p){toast('Enter current PIN');return;} send('velto_pw_remove_pin',{pin:p}); document.getElementById('modal-root').classList.remove('open');">Remove PIN</button>
      </div>
    `);
  };

  window.__nav = (url) => { extDetailId = null; window.__hideStartSuggest && window.__hideStartSuggest(); send("velto_nav", { url }); };
  window.__search = (query) => { window.__hideStartSuggest && window.__hideStartSuggest(); send("velto_search", { query }); };
  window.__openExtDetails = (id) => {
    extDetailId = id || null;
    if (state.route !== "extensions") {
      if (extDetailId) send("velto_ext_open_details", { id: extDetailId });
      else window.__nav("velto://extensions");
      return;
    }
    render();
    window.scrollTo(0, 0);
  };
  window.__hideStartSuggest = () => {
    startSuggestItems = [];
    startSuggestIdx = -1;
    const box = document.getElementById("start-suggest-box");
    if (box) { box.classList.remove("open"); box.innerHTML = ""; }
  };
  window.__pickStartSuggest = (idx) => {
    const item = startSuggestItems[idx];
    if (!item) return;
    const inp = document.getElementById("start-q");
    if (inp) inp.value = item.actionValue || item.title || "";
    window.__hideStartSuggest();
    send("velto_search", { query: item.actionValue || item.title || "" });
  };
  window.__onStartSearchInput = (q) => {
    clearTimeout(startSuggestTimer);
    if (!state.searchSuggestionsEnabled || !q || !q.trim()) {
      window.__hideStartSuggest();
      return;
    }
    startSuggestTimer = setTimeout(() => {
      send("velto_search_suggest", { query: q.trim() });
    }, 130);
  };
  window.__onStartSearchKey = (ev) => {
    const box = document.getElementById("start-suggest-box");
    if (!box || !box.classList.contains("open") || startSuggestItems.length === 0) return true;
    if (ev.key === "ArrowDown") {
      ev.preventDefault();
      startSuggestIdx = Math.min(startSuggestItems.length - 1, startSuggestIdx + 1);
      window.__renderStartSuggestRows();
      return false;
    }
    if (ev.key === "ArrowUp") {
      ev.preventDefault();
      startSuggestIdx = Math.max(-1, startSuggestIdx - 1);
      window.__renderStartSuggestRows();
      return false;
    }
    if (ev.key === "Escape") {
      window.__hideStartSuggest();
      return false;
    }
    if (ev.key === "Enter" && startSuggestIdx >= 0) {
      ev.preventDefault();
      window.__pickStartSuggest(startSuggestIdx);
      return false;
    }
    return true;
  };
  window.__renderStartSuggestRows = () => {
    const box = document.getElementById("start-suggest-box");
    if (!box) return;
    if (!startSuggestItems.length) { box.classList.remove("open"); box.innerHTML = ""; return; }
    box.innerHTML = startSuggestItems.map((it, idx) => `
      <button type="button" class="suggest-row ${idx === startSuggestIdx ? "active" : ""}" onmousedown="event.preventDefault(); window.__pickStartSuggest(${idx})">
        <div style="display:flex;align-items:center;gap:10px;min-width:0;flex:1">
          ${iconSvg(it.kind === "bookmark" ? "star" : (it.kind === "history" ? "hist" : "search"), 14, "var(--accent)")}
          <div style="min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">
            <span style="font-weight:600">${esc(it.title)}</span>
            ${it.subtitle ? `<span style="font-size:12px;color:var(--muted);margin-left:8px">${esc(it.subtitle)}</span>` : ""}
          </div>
        </div>
        <span class="suggest-kind">${esc(it.kind || "Search")}</span>
      </button>
    `).join("");
    box.classList.add("open");
  };
  window.veltoReceiveSuggestions = (items) => {
    startSuggestItems = Array.isArray(items) ? items : [];
    startSuggestIdx = -1;
    window.__renderStartSuggestRows();
  };
  window.__copyStr = (txt, lbl) => copyText(txt, lbl);
  window.__copyPwField = (id, field) => {
    const entry = state.passwords.find(p => p.id === id);
    if (entry) copyText(entry[field] || "", field === "password" ? "Password" : "Username");
  };
  window.__delBm = (id) => send("velto_bm_delete", { id });
  window.__setPwFilter = (v) => { pwFilter = v; const el = document.getElementById("pw-list"); if (el) el.innerHTML = renderPwItems(); };
  window.__setRevealAll = (v) => { pwRevealAll = v; const el = document.getElementById("pw-list"); if (el) el.innerHTML = renderPwItems(); };
  window.__togglePwEye = (id) => { if (pwShownIds.has(id)) pwShownIds.delete(id); else pwShownIds.add(id); const el = document.getElementById("pw-list"); if (el) el.innerHTML = renderPwItems(); };
  window.__delPw = (id) => { send("velto_pw_delete", { id }); toast("Password deleted"); };
  window.__setExtFilter = (v) => { extFilter = v; const el = document.getElementById("ext-list"); if (el) el.innerHTML = renderExtItems(); };
  window.__setDlFilter = (v) => { dlFilter = v; render(); };
  window.__setBmFilter = (v) => { bmFilter = v; const el = document.getElementById("bm-list"); if (el) el.innerHTML = renderBmItems(); };
  window.__setHistFilter = (v) => { histFilter = v; const el = document.getElementById("hist-list"); if (el) el.innerHTML = renderHistItems(); };
  window.__setHistGroup = (g) => { histGroupFilter = g; if (state.route === "history") render(); };
  window.__setHistDomain = (d) => { histDomainFilter = (histDomainFilter.toLowerCase() === d.toLowerCase()) ? "" : d; if (state.route === "history") render(); };
  window.__openClearHistModal = () => {
    openModal(`
      <h3 style="margin:0 0 8px">Clear Browsing History</h3>
      <p style="margin:0 0 14px;font-size:12.5px;color:var(--muted)">Choose the timeframe to remove from this PC${state.account && state.account.isSignedIn ? " and your synced Google cloud account" : ""}.</p>
      <div class="form-group">
        <label>Time Range</label>
        <select id="m-hist-range" class="input-field">
          <option value="1">Last Hour</option>
          <option value="24" selected>Last 24 Hours</option>
          <option value="168">Last 7 Days</option>
          <option value="-1">All Time (${state.history.length} visits)</option>
        </select>
      </div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-danger" onclick="const h=Number(document.getElementById('m-hist-range').value); send('velto_hist_clear_range',{hours:h}); document.getElementById('modal-root').classList.remove('open'); toast('Clearing history...');">Clear History</button>
      </div>
    `);
  };

  window.__genPw = (len) => {
    const chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*-_";
    let out = "";
    const arr = new Uint32Array(len);
    crypto.getRandomValues(arr);
    for (let i = 0; i < len; i++) out += chars[arr[i] % chars.length];
    return out;
  };

  window.__saveSetting = (key, val) => {
    state[key] = val;
    send("velto_setting_update", { key, value: val });
    if (key === "darkMode" || key === "themeId" || key === "accentPreset" || key === "wallpaperBlurPx" || key === "wallpaperDimPercent") {
      applyBodyClass();
    }
    if (key === "sidebarExpanded") {
      const sb = document.querySelector(".velto-sidebar");
      if (sb) sb.classList.toggle("expanded", !!val);
      const sh = document.querySelector(".velto-shell");
      if (sh) sh.classList.toggle("sb-expanded", !!val);
    }
    if (key === "searchEngine" && (state.route === "start" || state.route === "incognito")) render();
    if (key === "darkMode" && state.route === "speedtest") drawSpeedGauge(state.speedTest.gaugeMbps || 0, document.body.classList.contains("dark"));
    if (key !== "wallpaperBlurPx" && key !== "wallpaperDimPercent") toast("Settings saved");
  };

  window.__openThemeStudio = () => {
    openModal(`
      ${renderThemeStudioBody(true)}
      <div style="display:flex;justify-content:flex-end;margin-top:16px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Done</button>
      </div>
    `);
  };

  window.__openShieldStatsModal = () => {
    const sh = state.shieldStats || { adsBlocked: 0, youTubeAdsBlocked: 0, trackersBlocked: 0, savedBytes: 0, topDomains: [] };
    const ads = sh.adsBlocked || 0;
    const yt = sh.youTubeAdsBlocked || 0;
    const trk = sh.trackersBlocked || 0;
    const total = Math.max(0, sh.totalBlocked ?? (ads + yt + trk));
    const denom = Math.max(1, total);
    const pAds = Math.round((ads * 100) / denom);
    const pYt = Math.round((yt * 100) / denom);
    const pTrk = Math.max(0, 100 - pAds - pYt);
    const domains = Array.isArray(sh.topDomains) ? sh.topDomains.slice(0, 8) : [];
    const score = state.adBlockerEnabled
      ? (state.youTubeAdBlockEnabled && state.httpsOnlyEnabled ? 99 : 88)
      : (state.httpsOnlyEnabled ? 62 : 40);
    const latencySaved = (total * 0.14).toFixed(1);
    const domHtml = domains.length === 0
      ? `<div style="font-size:12.5px;color:var(--muted);padding:10px 0">Browse any website to populate live blocked tracker &amp; ad domain statistics.</div>`
      : domains.map(d => {
          const catColor = d.category === "YouTubeAd" ? "var(--rose)" : (d.category === "Tracker" ? "var(--cyan)" : "var(--amber)");
          return `
            <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;padding:7px 10px;border-radius:10px;background:var(--card-soft);border:1px solid var(--border);font-size:12.5px">
              <div style="display:flex;align-items:center;gap:8px;min-width:0">
                <span style="width:8px;height:8px;border-radius:50%;background:${catColor};flex-shrink:0"></span>
                <strong style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap">${esc(d.domain)}</strong>
              </div>
              <div style="display:flex;gap:10px;flex-shrink:0">
                <span style="color:var(--emerald);font-weight:700">${fmtSavedBytes(d.savedBytes)}</span>
                <strong>${d.count}</strong>
              </div>
            </div>
          `;
        }).join("");

    openModal(`
      <div id="shield-stats-modal-body">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;margin-bottom:14px">
          <div style="display:flex;align-items:center;gap:12px">
            <div class="quick-icon" style="background:rgba(16,185,129,0.16)">${iconSvg("shield", 22, "var(--emerald)")}</div>
            <div>
              <h3 style="margin:0;font-size:18px;font-weight:800">Velto Shield Statistics</h3>
              <div style="font-size:12px;color:var(--muted)">Blocked trackers, saved bandwidth &amp; security insights</div>
            </div>
          </div>
          <span class="pill ok">Score ${score}%</span>
        </div>

        <div class="kpi-row" style="grid-template-columns:repeat(auto-fit,minmax(130px,1fr));margin-bottom:14px">
          <div class="kpi"><small>Total Blocked</small><strong style="color:var(--emerald)">${total}</strong></div>
          <div class="kpi"><small>Bandwidth Saved</small><strong style="color:var(--accent)">${fmtSavedBytes(sh.savedBytes)}</strong></div>
          <div class="kpi"><small>Trackers</small><strong style="color:var(--cyan)">${trk}</strong></div>
          <div class="kpi"><small>Ads + YouTube</small><strong style="color:var(--amber)">${ads + yt}</strong></div>
        </div>

        <div style="padding:12px 14px;border-radius:14px;background:var(--card-soft);border:1px solid var(--border);margin-bottom:14px">
          <div style="font-weight:700;font-size:13px;margin-bottom:6px">Security &amp; Speed Insights</div>
          <div style="height:10px;border-radius:999px;background:var(--card);border:1px solid var(--border);overflow:hidden;display:flex;margin-bottom:8px">
            ${total > 0
              ? `<div style="width:${pAds}%;background:var(--amber)"></div><div style="width:${pYt}%;background:var(--rose)"></div><div style="width:${pTrk}%;background:var(--cyan)"></div>`
              : `<div style="width:100%;background:rgba(148,163,184,0.2)"></div>`}
          </div>
          <div style="font-size:12px;color:var(--muted);line-height:1.55">
            Estimated <strong style="color:var(--text)">~${latencySaved}s</strong> page-load overhead eliminated ·
            Shield <strong style="color:var(--text)">${state.adBlockerEnabled ? "ON" : "PAUSED"}</strong> ·
            HTTPS-Only <strong style="color:var(--text)">${state.httpsOnlyEnabled ? "ON" : "OFF"}</strong>
          </div>
        </div>

        <div style="display:flex;flex-direction:column;gap:8px;margin-bottom:14px">
          <div style="display:flex;align-items:center;justify-content:space-between;font-size:13px">
            <span>Ad &amp; Tracker Blocker</span>
            <label class="switch"><input type="checkbox" ${state.adBlockerEnabled ? "checked" : ""} onchange="window.__saveSetting('adBlockerEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;font-size:13px">
            <span>YouTube Ad &amp; Sponsor Skipper</span>
            <label class="switch"><input type="checkbox" ${state.youTubeAdBlockEnabled ? "checked" : ""} onchange="window.__saveSetting('youTubeAdBlockEnabled', this.checked)"><span class="slider"></span></label>
          </div>
          <div style="display:flex;align-items:center;justify-content:space-between;font-size:13px">
            <span>HTTPS-Only Mode</span>
            <label class="switch"><input type="checkbox" ${state.httpsOnlyEnabled ? "checked" : ""} onchange="window.__saveSetting('httpsOnlyEnabled', this.checked)"><span class="slider"></span></label>
          </div>
        </div>

        <div style="font-weight:700;font-size:12.5px;margin-bottom:6px">Top Blocked Domains</div>
        <div style="display:flex;flex-direction:column;gap:6px;max-height:175px;overflow-y:auto;margin-bottom:14px">${domHtml}</div>

        <div style="display:flex;justify-content:flex-end;gap:8px;flex-wrap:wrap">
          <button class="btn-soft" onclick="send('velto_shield_reset'); closeModal();">Reset Stats</button>
          <button class="btn-soft" onclick="closeModal(); window.__nav('velto://shield')">Full Dashboard</button>
          <button class="btn-primary" onclick="closeModal()">Done</button>
        </div>
      </div>
    `);
  };

  window.__openAddShortcut = () => {
    openModal(`
      <h3 style="margin:0 0 14px">Add Shortcut / Bookmark</h3>
      <div class="form-group"><label>Title</label><input id="m-bm-t" class="input-field" placeholder="GitHub" autofocus /></div>
      <div class="form-group"><label>Website URL</label><input id="m-bm-u" class="input-field" placeholder="https://github.com" /></div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-primary" onclick="const t=document.getElementById('m-bm-t').value, u=document.getElementById('m-bm-u').value.trim(); if(!u){toast('Enter a valid URL');return;} send('velto_bm_add',{title:t,url:u}); document.getElementById('modal-root').classList.remove('open');">Save</button>
      </div>
    `);
  };

  window.__openEditBookmark = (id) => {
    const bm = state.bookmarks.find(b => b.id === id);
    if (!bm) return;
    openModal(`
      <h3 style="margin:0 0 14px">Edit Bookmark</h3>
      <div class="form-group"><label>Title</label><input id="m-bm-et" class="input-field" value="${esc(bm.title)}" autofocus /></div>
      <div class="form-group"><label>Website URL</label><input id="m-bm-eu" class="input-field" value="${esc(bm.url)}" /></div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-primary" data-id="${esc(bm.id)}" onclick="const t=document.getElementById('m-bm-et').value, u=document.getElementById('m-bm-eu').value.trim(); if(!u){toast('Enter a valid URL');return;} send('velto_bm_edit',{id:this.dataset.id,title:t,url:u}); document.getElementById('modal-root').classList.remove('open'); toast('Bookmark updated');">Update</button>
      </div>
    `);
  };

  window.__openPwGenerator = () => {
    const initial = window.__genPw(18);
    openModal(`
      <h3 style="margin:0 0 12px">Strong Password Generator</h3>
      <input id="m-gen-out" class="input-field" style="width:100%;font-family:Consolas,monospace;font-size:15px;margin-bottom:12px" value="${esc(initial)}" readonly />
      <div class="form-group">
        <label>Length: <span id="m-gen-len-lbl">18</span> characters</label>
        <input id="m-gen-range" type="range" min="12" max="32" value="18" oninput="document.getElementById('m-gen-len-lbl').textContent=this.value; document.getElementById('m-gen-out').value=window.__genPw(Number(this.value));" />
      </div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('m-gen-out').value=window.__genPw(Number(document.getElementById('m-gen-range').value))">Regenerate</button>
        <button class="btn-primary" onclick="window.__copyStr(document.getElementById('m-gen-out').value,'Generated Password'); document.getElementById('modal-root').classList.remove('open');">Copy Password</button>
      </div>
    `);
  };

  window.__openPwModal = (id) => {
    const ex = id ? state.passwords.find(x => x.id === id) : null;
    openModal(`
      <h3 style="margin:0 0 14px">${ex ? "Edit Saved Login" : "Add Saved Password"}</h3>
      <div class="form-group"><label>Site Name</label><input id="m-pw-s" class="input-field" value="${esc(ex?.siteName || "")}" placeholder="GitHub" autofocus /></div>
      <div class="form-group"><label>Site URL</label><input id="m-pw-u" class="input-field" value="${esc(ex?.siteUrl || "")}" placeholder="https://github.com" /></div>
      <div class="form-group"><label>Username / Email</label><input id="m-pw-usr" class="input-field" value="${esc(ex?.username || "")}" /></div>
      <div class="form-group">
        <label>Password</label>
        <div style="display:flex;gap:6px">
          <input id="m-pw-p" type="password" class="input-field" style="flex:1" value="${esc(ex?.password || "")}" />
          <button type="button" class="btn-soft" onclick="const i=document.getElementById('m-pw-p'); i.type=(i.type==='password'?'text':'password');">${iconSvg("eye", 14)}</button>
          <button type="button" class="btn-soft" onclick="const i=document.getElementById('m-pw-p'); i.value=window.__genPw(16); i.type='text';">Generate</button>
        </div>
      </div>
      <div class="form-group"><label>Notes</label><input id="m-pw-n" class="input-field" value="${esc(ex?.notes || "")}" /></div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-primary" onclick="const u=document.getElementById('m-pw-u').value.trim(), s=document.getElementById('m-pw-s').value.trim(), p=document.getElementById('m-pw-p').value; if(!p){toast('Enter a password');return;} if(!u && !s){toast('Enter Site Name or URL');return;} send('velto_pw_upsert',{id:${JSON.stringify(id)},siteName:s,siteUrl:u,username:document.getElementById('m-pw-usr').value,password:p,notes:document.getElementById('m-pw-n').value}); document.getElementById('modal-root').classList.remove('open'); toast('Saved to vault');">Save</button>
      </div>
    `);
  };

  window.__openExtEditor = (id) => {
    const ex = id ? state.extensions.find(x => x.id === id) : null;
    openModal(`
      <h3 style="margin:0 0 14px">${ex ? "Edit Custom Extension" : "New Custom JS / CSS Extension"}</h3>
      <div class="form-group"><label>Extension Name</label><input id="m-ex-n" class="input-field" value="${esc(ex?.name || "")}" placeholder="Dark Enhancer" autofocus /></div>
      <div class="form-group"><label>URL Match Pattern</label><input id="m-ex-p" class="input-field" value="${esc(ex?.urlPattern || "*")}" placeholder="* or *youtube.com*" /></div>
      <div class="form-group"><label>Description</label><input id="m-ex-d" class="input-field" value="${esc(ex?.description || "Custom script extension")}" /></div>
      <div class="form-group"><label>JavaScript</label><textarea id="m-ex-js" class="input-field code-area">${esc(ex?.customJs || "")}</textarea></div>
      <div class="form-group"><label>Custom CSS</label><textarea id="m-ex-css" class="input-field code-area">${esc(ex?.customCss || "")}</textarea></div>
      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
        <button class="btn-primary" onclick="send('velto_ext_upsert',{id:${JSON.stringify(id)},name:document.getElementById('m-ex-n').value,urlPattern:document.getElementById('m-ex-p').value,description:document.getElementById('m-ex-d').value,customJs:document.getElementById('m-ex-js').value,customCss:document.getElementById('m-ex-css').value}); document.getElementById('modal-root').classList.remove('open'); toast('Extension saved');">Save Extension</button>
      </div>
    `);
  };

  window.__openPackExtModal = (prefillDir = "") => {
    openModal(`
      <div style="display:flex;align-items:center;gap:10px;margin-bottom:12px">
        <div class="quick-icon" style="width:36px;height:36px;border-radius:10px;background:rgba(59,130,246,0.16)">${iconSvg("ext", 18, "var(--accent)")}</div>
        <div>
          <h3 style="margin:0;font-size:17px">Pack Chrome Extension</h3>
          <div style="font-size:11.5px;color:var(--muted)">Creates a CRX3 signed <strong style="color:var(--text)">.crx</strong> package + RSA-2048 <strong style="color:var(--text)">.pem</strong> private key</div>
        </div>
      </div>

      <div class="form-group">
        <label>Extension root directory</label>
        <div style="display:flex;gap:6px">
          <input id="pack-root-dir" class="input-field" style="flex:1" value="${esc(prefillDir || "")}" placeholder="C:\\path\\to\\extension-folder (containing manifest.json)" />
          <button type="button" class="btn-soft" onclick="send('velto_ext_browse_pack_dir')">Browse</button>
        </div>
      </div>

      <div class="form-group">
        <label>Private key file (.pem, optional)</label>
        <div style="display:flex;gap:6px">
          <input id="pack-pem-file" class="input-field" style="flex:1" placeholder="Leave blank to generate/reuse <folder>.pem automatically" />
          <button type="button" class="btn-soft" onclick="send('velto_ext_browse_pack_pem')">Browse</button>
        </div>
      </div>

      <label style="display:flex;align-items:center;gap:8px;font-size:12.5px;color:var(--muted);margin-bottom:14px;cursor:pointer">
        <input id="pack-also-zip" type="checkbox" checked />
        <span>Also export portable <strong style="color:var(--text)">.zip</strong> archive alongside <strong style="color:var(--text)">.crx</strong> and <strong style="color:var(--text)">.pem</strong></span>
      </label>

      <div id="pack-result-box" style="display:none;padding:12px;border-radius:12px;background:var(--card-soft);border:1px solid var(--border);margin-bottom:14px;font-size:12px;line-height:1.5"></div>

      <div style="display:flex;justify-content:flex-end;gap:8px">
        <button type="button" class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Close</button>
        <button id="pack-submit-btn" type="button" class="btn-primary" onclick="
          const rootDir=document.getElementById('pack-root-dir').value.trim();
          const pemPath=document.getElementById('pack-pem-file').value.trim();
          const alsoZip=document.getElementById('pack-also-zip').checked;
          if(!rootDir){toast('Select the extension root directory');return;}
          this.disabled=true; this.textContent='Packing...';
          send('velto_ext_pack',{rootDir,pemPath,alsoZip});
        ">Pack extension</button>
      </div>
    `);
  };

  window.veltoSetPackField = (kind, value) => {
    const el = document.getElementById(kind === "pem" ? "pack-pem-file" : "pack-root-dir");
    if (el) el.value = value || "";
  };

  window.veltoShowPackResult = (res) => {
    const btn = document.getElementById("pack-submit-btn");
    if (btn) {
      btn.disabled = false;
      btn.textContent = "Pack extension";
    }
    const box = document.getElementById("pack-result-box");
    if (!box || !res) return;
    box.style.display = "block";
    if (!res.success) {
      box.style.borderColor = "rgba(239,68,68,0.45)";
      box.innerHTML = `<div style="color:var(--rose);font-weight:700">${esc(res.error || "Pack failed")}</div>`;
      return;
    }
    box.style.borderColor = "rgba(16,185,129,0.45)";
    box.innerHTML = `
      <div style="color:var(--emerald);font-weight:800;margin-bottom:6px">Packed ${esc(res.extensionName)} v${esc(res.version)} (${res.fileCount} files)</div>
      <div style="color:var(--muted);margin-bottom:4px"><strong style="color:var(--text)">Extension ID:</strong> <span style="font-family:Consolas,monospace;user-select:all">${esc(res.extensionId)}</span></div>
      <div style="color:var(--muted);word-break:break-all;margin-bottom:3px"><strong style="color:var(--text)">CRX Package:</strong> ${esc(res.crxPath)}</div>
      <div style="color:var(--muted);word-break:break-all;margin-bottom:3px"><strong style="color:var(--text)">Private Key${res.reusedPem ? " (Reused)" : " (New)"}:</strong> ${esc(res.pemPath)}</div>
      ${res.zipPath ? `<div style="color:var(--muted);word-break:break-all;margin-bottom:8px"><strong style="color:var(--text)">ZIP Archive:</strong> ${esc(res.zipPath)}</div>` : ""}
      <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:8px">
        <button type="button" class="btn-soft" style="padding:5px 10px;font-size:11.5px" data-path="${esc(res.crxPath)}" onclick="send('velto_ext_open_folder',{path:this.dataset.path})">Show in Folder</button>
        <button type="button" class="btn-primary" style="padding:5px 10px;font-size:11.5px" data-path="${esc(res.crxPath)}" onclick="send('velto_ext_import_crx_path',{filePath:this.dataset.path})">Install Packed .crx</button>
      </div>
    `;
  };

  window.__openBackupModal = (mode = "export") => {
    const isExport = mode !== "import";
    const vaultLocked = !!(state.vaultHasPin || state.vaultUseSystemLock) && !state.vaultUnlocked;
    const bmCount = (state.bookmarks || []).length;
    const histCount = (state.history || []).length;
    const pwCount = (state.passwords || []).length;
    openModal(`
      <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:12px">
        <div style="display:flex;align-items:center;gap:10px">
          <div class="quick-icon" style="width:36px;height:36px;border-radius:10px;background:rgba(16,185,129,0.16)">${iconSvg("lock", 18, "var(--emerald)")}</div>
          <div>
            <h3 style="margin:0;font-size:17px">Encrypted JSON Backup</h3>
            <div style="font-size:11.5px;color:var(--muted)">AES-256-GCM · PBKDF2-HMAC-SHA256 (120,000 iterations)</div>
          </div>
        </div>
      </div>

      <div style="display:flex;gap:8px;margin-bottom:14px">
        <button type="button" class="${isExport ? "btn-primary" : "btn-soft"}" style="flex:1;justify-content:center" onclick="window.__openBackupModal('export')">Export Backup</button>
        <button type="button" class="${!isExport ? "btn-primary" : "btn-soft"}" style="flex:1;justify-content:center" onclick="window.__openBackupModal('import')">Restore Backup</button>
      </div>

      ${isExport ? `
        <div style="display:flex;flex-direction:column;gap:8px;padding:12px;border-radius:12px;background:var(--card-soft);border:1px solid var(--border);margin-bottom:14px">
          <div style="font-size:12px;font-weight:700;color:var(--muted)">INCLUDE IN ENCRYPTED FILE</div>
          <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer">
            <span>Bookmarks (${bmCount})</span>
            <input id="bk-inc-bm" type="checkbox" checked />
          </label>
          <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer">
            <span>Browsing History (${histCount})</span>
            <input id="bk-inc-hist" type="checkbox" checked />
          </label>
          <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:${vaultLocked ? "not-allowed" : "pointer"};opacity:${vaultLocked ? "0.6" : "1"}">
            <span>Saved Passwords (${vaultLocked ? "Unlock Vault first" : pwCount})</span>
            <input id="bk-inc-pw" type="checkbox" ${vaultLocked ? "disabled" : "checked"} />
          </label>
        </div>
        <div class="form-group">
          <label>Encryption Passphrase (min. 6 characters)</label>
          <div style="display:flex;gap:6px">
            <input id="bk-pass-1" type="password" class="input-field" style="flex:1" placeholder="Enter strong backup passphrase" autofocus />
            <button type="button" class="btn-soft" onclick="const i=document.getElementById('bk-pass-1');i.type=(i.type==='password'?'text':'password');">${iconSvg("eye", 14)}</button>
          </div>
        </div>
        <div class="form-group">
          <label>Confirm Passphrase</label>
          <input id="bk-pass-2" type="password" class="input-field" placeholder="Repeat passphrase" />
        </div>
        <div style="display:flex;justify-content:flex-end;gap:8px">
          <button type="button" class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
          <button type="button" class="btn-primary" onclick="
            const p1=document.getElementById('bk-pass-1').value;
            const p2=document.getElementById('bk-pass-2').value;
            const b=document.getElementById('bk-inc-bm').checked;
            const h=document.getElementById('bk-inc-hist').checked;
            const pw=document.getElementById('bk-inc-pw').checked;
            if(!b&&!h&&!pw){toast('Select at least one category');return;}
            if(p1.length<6){toast('Passphrase must be at least 6 characters');return;}
            if(p1!==p2){toast('Passphrases do not match');return;}
            send('velto_backup_export',{passphrase:p1,includeBookmarks:b,includeHistory:h,includePasswords:pw});
            document.getElementById('modal-root').classList.remove('open');
          ">Save Encrypted JSON</button>
        </div>
      ` : `
        <p style="margin:0 0 12px;font-size:12.5px;color:var(--muted);line-height:1.5">
          Select a Velto encrypted backup <strong style="color:var(--text)">.json</strong> file created on Windows or Android and enter the passphrase used to encrypt it.
          ${vaultLocked ? "<br/><strong style=\"color:var(--amber)\">Note: Password Vault is locked — unlock it first if your backup includes passwords.</strong>" : ""}
        </p>
        <div class="form-group">
          <label>Decryption Passphrase</label>
          <div style="display:flex;gap:6px">
            <input id="bk-imp-pass" type="password" class="input-field" style="flex:1" placeholder="Enter backup passphrase" autofocus />
            <button type="button" class="btn-soft" onclick="const i=document.getElementById('bk-imp-pass');i.type=(i.type==='password'?'text':'password');">${iconSvg("eye", 14)}</button>
          </div>
        </div>
        <div style="display:flex;justify-content:flex-end;gap:8px">
          <button type="button" class="btn-soft" onclick="document.getElementById('modal-root').classList.remove('open')">Cancel</button>
          <button type="button" class="btn-primary" onclick="
            const p=document.getElementById('bk-imp-pass').value;
            if(!p){toast('Enter decryption passphrase');return;}
            send('velto_backup_import',{passphrase:p});
            document.getElementById('modal-root').classList.remove('open');
          ">Choose JSON &amp; Restore</button>
        </div>
      `}
    `);
  };

  window.veltoUpdateState = (nextState) => {
    window.__veltoUnlockPending = false;
    state = { ...state, ...nextState };
    render();
    const mr = document.getElementById("modal-root");
    if (mr && mr.classList.contains("open") && mr.querySelector(".theme-grid")) {
      window.__openThemeStudio();
    }
  };

  window.veltoUpdateTelemetry = (pcTelemetry) => {
    state.pcTelemetry = pcTelemetry;
    const strip = document.getElementById("live-telemetry-strip");
    if (strip) strip.innerHTML = renderTelemetryStrip(pcTelemetry);
    const hudWrap = document.getElementById("cockpit-hud-wrap");
    if (hudWrap) hudWrap.innerHTML = renderCockpitHudPanel();
  };

  window.veltoUpdateShieldStats = (shieldStats) => {
    if (!shieldStats) return;
    state.shieldStats = shieldStats;
    const total = shieldStats.totalBlocked ?? ((shieldStats.adsBlocked || 0) + (shieldStats.youTubeAdsBlocked || 0) + (shieldStats.trackersBlocked || 0));
    const sbBadge = document.getElementById("sb-badge-shield");
    if (sbBadge) {
      sbBadge.textContent = total > 0 ? total : "";
      sbBadge.style.display = total > 0 ? "" : "none";
    }
    const startChip = document.getElementById("start-shield-chip");
    if (startChip) {
      startChip.textContent = `${total} Blocked · ${fmtSavedBytes(shieldStats.savedBytes)}`;
    }
    const strip = document.getElementById("live-telemetry-strip");
    if (strip) strip.innerHTML = renderTelemetryStrip(state.pcTelemetry);
    if (state.route === "shield") {
      const mainPane = document.querySelector(".main-pane");
      if (mainPane) mainPane.innerHTML = renderShieldDashboard();
      else render();
    }
    const mr = document.getElementById("modal-root");
    if (mr && mr.classList.contains("open") && mr.querySelector("#shield-stats-modal-body")) {
      window.__openShieldStatsModal();
    }
  };

  window.veltoToast = (msg) => {
    window.__veltoUnlockPending = false;
    toast(msg);
  };

  window.veltoUpdateDownloads = (downloads) => {
    state.downloads = downloads || [];
    const sbBadge = document.getElementById("sb-badge-downloads");
    if (sbBadge) {
      sbBadge.textContent = state.downloads.length || "";
      sbBadge.style.display = state.downloads.length > 0 ? "" : "none";
    }
    if (state.route === "downloads") {
      const tEl = document.getElementById("dl-kpi-total");
      const aEl = document.getElementById("dl-kpi-active");
      const dEl = document.getElementById("dl-kpi-done");
      if (tEl) tEl.textContent = state.downloads.length;
      if (aEl) aEl.textContent = state.downloads.filter(d => d.status === "Downloading").length;
      if (dEl) dEl.textContent = state.downloads.filter(d => d.status === "Completed").length;
      const el = document.getElementById("dl-list");
      if (el) el.innerHTML = renderDownloadItems();
      else render();
    }
  };

  window.veltoUpdateSpeedTest = (speedTest, diagnostics) => {
    if (speedTest) state.speedTest = speedTest;
    if (diagnostics) state.diagnostics = diagnostics;

    const hudWrap = document.getElementById("cockpit-hud-wrap");
    if (hudWrap) hudWrap.innerHTML = renderCockpitHudPanel();

    if (state.route !== "speedtest") return;

    const s = state.speedTest;
    const mbpsEl = document.getElementById("st-mbps");
    const phaseEl = document.getElementById("st-phase");
    const pingEl = document.getElementById("st-ping");
    const jitterEl = document.getElementById("st-jitter");
    const dlEl = document.getElementById("st-dl");
    const ulEl = document.getElementById("st-ul");
    const diagEl = document.getElementById("st-diag");
    const actEl = document.getElementById("st-action-wrap");

    if (!mbpsEl) {
      render();
      return;
    }

    mbpsEl.textContent = s.gaugeMbps > 0 ? s.gaugeMbps.toFixed(1) : "0.0";
    const stepsEl = document.getElementById("st-steps");
    if (stepsEl) stepsEl.innerHTML = renderPhaseSteps(s);
    if (phaseEl) {
      phaseEl.style.color = s.errorMessage ? "var(--rose)" : "var(--accent)";
      phaseEl.textContent = s.errorMessage ? s.errorMessage : (s.phase || "Ready to measure");
    }
    if (pingEl) pingEl.textContent = s.pingMs > 0 ? s.pingMs.toFixed(0) + " ms" : "-- ms";
    if (jitterEl) jitterEl.textContent = s.jitterMs > 0 ? s.jitterMs.toFixed(1) + " ms" : "-- ms";
    if (dlEl) dlEl.textContent = s.downloadMbps > 0 ? s.downloadMbps.toFixed(1) + " Mbps" : "-- Mbps";
    if (ulEl) ulEl.textContent = s.uploadMbps > 0 ? s.uploadMbps.toFixed(1) + " Mbps" : "-- Mbps";
    if (diagEl && state.diagnostics) diagEl.innerHTML = renderDiagnosticsGrid(state.diagnostics);
    if (actEl) {
      actEl.innerHTML = s.isRunning
        ? `<button class="btn-danger" onclick="send('velto_speedtest_stop')">Stop Test</button>`
        : `<button class="btn-primary" onclick="send('velto_speedtest_start')">${iconSvg("speed", 15, "#fff")} Run Speed Test</button>`;
    }
    drawSpeedGauge(s.gaugeMbps || 0, document.body.classList.contains("dark"));
  };

  window.veltoUpdateVpn = (vpn) => {
    if (!vpn) return;
    state.vpn = vpn;
    const badge = document.getElementById("sb-badge-vpn");
    if (badge) {
      const ok = vpn.status === "connected" && !!vpn.isExitRelayActive;
      badge.textContent = ok ? (vpn.countryCode || "ON") : "";
      badge.style.display = ok ? "" : "none";
    }
    if (state.route === "vpn") {
      const hEl = document.getElementById("vpn-proxy-host");
      const pEl = document.getElementById("vpn-proxy-port");
      const savedHost = hEl ? hEl.value : null;
      const savedPort = pEl ? pEl.value : null;
      const focusId = document.activeElement ? document.activeElement.id : "";
      render(false);
      if (savedHost !== null) {
        const nh = document.getElementById("vpn-proxy-host");
        if (nh && !nh.value) nh.value = savedHost;
      }
      if (savedPort !== null) {
        const np = document.getElementById("vpn-proxy-port");
        if (np && !np.value) np.value = savedPort;
      }
      if (focusId === "vpn-proxy-host" || focusId === "vpn-proxy-port") {
        const fe = document.getElementById(focusId);
        if (fe) fe.focus();
      }
    }
  };

  window.veltoSyncUpdateModal = (showUpdateModal, isCheckingUpdate, releaseInfo, updateDownload) => {
    state.showUpdateModal = showUpdateModal;
    state.isCheckingUpdate = isCheckingUpdate;
    if (releaseInfo !== undefined) state.releaseInfo = releaseInfo;
    if (updateDownload) state.updateDownload = updateDownload;
    renderUpdateModal();
  };

  setInterval(() => {
    const zc = document.getElementById("zen-clock");
    if (zc) zc.textContent = formatZenTime();
  }, 15000);

  const ensureFreeAiModal = () => {
    let el = document.getElementById("velto-free-ai-modal");
    if (el) return el;
    el = document.createElement("div");
    el.id = "velto-free-ai-modal";
    el.style.cssText = "position:fixed;inset:0;z-index:9999;background:rgba(9,13,26,0.58);backdrop-filter:blur(8px);display:none;align-items:center;justify-content:center;padding:20px";
    el.innerHTML = `
      <div style="width:min(660px,96vw);max-height:86vh;display:flex;flex-direction:column;gap:12px;background:var(--card);border:1px solid var(--border-strong);border-radius:20px;padding:20px;box-shadow:0 24px 60px rgba(0,0,0,0.45);color:var(--text)">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:10px">
          <div>
            <div style="font-size:18px;font-weight:800">Velto Free AI <span style="font-size:11px;padding:2px 8px;border-radius:999px;background:rgba(16,185,129,0.18);color:var(--emerald);margin-left:6px">100% Free</span></div>
            <div id="free-ai-engine" style="font-size:12px;color:var(--muted)">Zero API key · Predict, detail &amp; live web facts</div>
          </div>
          <button class="btn-soft" onclick="document.getElementById('velto-free-ai-modal').style.display='none'">Close</button>
        </div>
        <div style="display:flex;gap:8px;flex-wrap:wrap">
          <button class="btn-soft" onclick="window.__runFreeAi('Predict key trends and give detailed facts about modern browser privacy and speed', false)">Predict &amp; Detail</button>
          <button class="btn-soft" onclick="window.__runFreeAi(document.getElementById('free-ai-input').value || 'web privacy', true)">Live Web Detail</button>
          <button class="btn-soft" onclick="window.__runFreeAi('Compare Fiber, 5G, and Wi-Fi 6E latency and speeds with pros and cons', false)">Compare &amp; Explain</button>
        </div>
        <div id="free-ai-output" style="min-height:140px;max-height:360px;overflow-y:auto;white-space:pre-wrap;line-height:1.5;font-size:13.5px;padding:14px;border-radius:14px;background:var(--card-soft);border:1px solid var(--border)">Ask anything below to get structured details, predictions, and follow-up suggestions — always free.</div>
        <div id="free-ai-followups" style="display:flex;gap:6px;flex-wrap:wrap"></div>
        <form style="display:flex;gap:8px" onsubmit="event.preventDefault(); window.__runFreeAi(document.getElementById('free-ai-input').value, false)">
          <input id="free-ai-input" class="input-field" style="flex:1" placeholder="Ask Free AI to predict, explain or detail..." />
          <button class="btn-primary" type="submit">Ask</button>
        </form>
      </div>
    `;
    el.addEventListener("click", (e) => { if (e.target === el) el.style.display = "none"; });
    document.body.appendChild(el);
    return el;
  };

  window.__openFreeAi = (initialQuery) => {
    const modal = ensureFreeAiModal();
    modal.style.display = "flex";
    const inp = document.getElementById("free-ai-input");
    if (inp) {
      inp.value = (initialQuery || "").trim();
      inp.focus();
    }
    if (initialQuery && initialQuery.trim()) {
      window.__runFreeAi(initialQuery.trim(), false);
    }
  };

  window.__runFreeAi = (query, webOnly) => {
    const q = (query || "").trim();
    if (!q) return;
    const modal = ensureFreeAiModal();
    modal.style.display = "flex";
    const out = document.getElementById("free-ai-output");
    const eng = document.getElementById("free-ai-engine");
    const fu = document.getElementById("free-ai-followups");
    if (out) out.textContent = "Velto Free AI is thinking...";
    if (eng) eng.textContent = webOnly ? "Fetching free live web detail..." : "Querying Velto Free AI (zero key)...";
    if (fu) fu.innerHTML = "";
    send(webOnly ? "velto_ai_web_lookup" : "velto_ai_ask", { query: q });
  };

  window.veltoReceiveAi = (res) => {
    if (!res) return;
    const out = document.getElementById("free-ai-output");
    const eng = document.getElementById("free-ai-engine");
    const fu = document.getElementById("free-ai-followups");
    if (out) out.textContent = res.text || "No response received.";
    if (eng) eng.textContent = res.engine || "Velto Free AI · Zero Key";
    if (fu) {
      fu.innerHTML = (res.followUps || []).map(s =>
        `<button class="btn-soft" style="font-size:11.5px;padding:5px 10px" data-q="${esc(s)}" onclick="window.__runFreeAi(this.dataset.q, false)">${esc(s)}</button>`
      ).join("");
    }
  };

  render();
})();
</script>
</body>
</html>
""";
}
