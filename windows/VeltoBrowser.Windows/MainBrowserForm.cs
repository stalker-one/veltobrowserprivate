using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace VeltoBrowser.Windows;

public sealed class MainBrowserForm : Form
{
    private sealed class BrowserTabSession : IDisposable
    {
        public string TabId { get; } = "tab_" + Guid.NewGuid().ToString("N")[..8];
        public WebView2 WebView { get; }
        public bool IsIncognito { get; }
        public string CurrentUrl { get; set; } = "velto://start";
        public string PageTitle { get; set; } = "New Tab";
        public int TrackersBlocked { get; set; }
        public bool Initialized { get; set; }
        public bool IsLoading { get; set; }
        public bool ExpectingInternalRender { get; set; }
        public bool InternalPageLoaded { get; set; }
        public int LastMainFrameHttpStatus { get; set; }
        public string LastMainFrameHttpUrl { get; set; } = "";
        public bool IsPinned { get; set; }
        public bool IsMuted { get; set; }
        public Stack<string> BackHistory { get; } = new();
        public Stack<string> ForwardHistory { get; } = new();

        public BrowserTabSession(bool isIncognito, WebView2? prewarmed = null)
        {
            IsIncognito = isIncognito;
            PageTitle = isIncognito ? "Velto Incognito" : "New Tab";
            if (prewarmed != null)
            {
                WebView = prewarmed;
                Initialized = true;
            }
            else
            {
                WebView = new WebView2 { Dock = DockStyle.Fill, Visible = false };
            }
        }

        public void Dispose()
        {
            WebView.Dispose();
        }
    }

    private sealed class BufferedContainerPanel : Panel
    {
        public bool TopResizePassThrough { get; set; }

        public BufferedContainerPanel()
        {
            DoubleBuffered = true;
            SetStyle(ControlStyles.OptimizedDoubleBuffer | ControlStyles.AllPaintingInWmPaint | ControlStyles.ResizeRedraw, true);
        }

        protected override void WndProc(ref Message m)
        {
            const int HTTRANSPARENT = -1;
            if (TopResizePassThrough && m.Msg == WM_NCHITTEST && FindForm() is { WindowState: FormWindowState.Normal })
            {
                int sx = (short)(m.LParam.ToInt64() & 0xFFFF);
                int sy = (short)((m.LParam.ToInt64() >> 16) & 0xFFFF);
                var pt = PointToClient(new Point(sx, sy));
                int topEdge = (int)Math.Round(5f * Math.Max(1f, DeviceDpi / 96f));
                if (pt.Y >= 0 && pt.Y < topEdge)
                {
                    m.Result = (IntPtr)HTTRANSPARENT;
                    return;
                }
            }
            base.WndProc(ref m);
        }
    }

    private readonly BrowserSettingsData _settings;
    private readonly ShieldStatsData _shieldStats;
    private readonly List<BookmarkEntry> _bookmarks;
    private readonly List<HistoryEntry> _history;
    private readonly List<DownloadRecord> _downloads;
    private readonly List<BrowserExtensionEntry> _extensions;
    private readonly List<SavedPasswordEntry> _passwords;
    private readonly List<BrowserTabSession> _tabs = new();
    private readonly Stack<ClosedTabRecord> _closedTabs = new();
    private readonly ToolTip _toolTip = new() { InitialDelay = 350, AutoPopDelay = 4000 };
    private readonly VeltoCloudSyncService _cloudSync = new();

    public bool IsIncognitoWindow { get; }

    private VeltoAuthSession? _authSession;
    private bool _isCloudSyncing;
    private bool _isVerifyingSystemLock;
    private string _lastSyncLabel = "Not synced";
    private string _syncStatusText = "Sign in with Google to sync bookmarks, history, themes, Shield stats & passwords";

    private BrowserTabSession? _activeTab;
    private CoreWebView2Environment? _sharedEnv;
    private Task<CoreWebView2Environment>? _envPrewarmTask;
    private WebView2? _warmSpareWebView;
    private bool _warmSpareReady;
    private bool _prewarmingSpare;
    private bool _nativeExtensionsSynced;
    private long _lastShieldSyncMs;
    private long _lastShieldDiskSaveMs;
    private VeltoThemePalette _palette;

    private NetworkDiagnosticsInfo _diagnostics = VeltoSpeedTestService.GetLocalDiagnostics();
    private bool _diagnosticsFetched;
    private SpeedTestSnapshot _speedTest = new("Ready to test connection to Cloudflare Edge", 0, 0, 0, 0, 0, false, false, null);
    private CancellationTokenSource? _speedTestCts;
    private VpnStateSnapshot _vpnState = VpnStateSnapshot.CreateInitial();
    private bool _vpnIpFetched;
    private ReleaseCheckResult? _releaseInfo;
    private bool _showUpdateModal;
    private bool _isCheckingUpdate;
    private bool _pendingThemeStudioModal;
    private bool _pendingClearHistoryModal;
    private bool _pendingPackExtensionModal;
    private string? _pendingPackPrefillDir;
    private string? _pendingEditExtensionId;
    private string? _pendingDetailsExtensionId;
    private UpdateDownloadSnapshot _updateDownload = new("Idle", 0, 0, 0, null, null);
    private CancellationTokenSource? _updateDownloadCts;

    private bool _isFullscreen;
    private FormWindowState _preFullscreenState = FormWindowState.Normal;
    private Rectangle _preFullscreenBounds;

    // Top chrome controls (Single Chrome/Firefox integrated tab + window caption bar)
    private readonly BufferedContainerPanel _tabStripRow = new() { Dock = DockStyle.Top, Height = 40, TopResizePassThrough = true };
    private readonly VeltoChromeTabStrip _tabStrip = new() { Dock = DockStyle.Fill };
    private readonly BufferedContainerPanel _tabRightActions = new() { Dock = DockStyle.Right, Width = 282, TopResizePassThrough = true };
    private readonly VeltoIconButton _incognitoQuickBtn = new() { IconKind = VeltoIconKind.Incognito, Size = new Size(30, 28), IconSize = 15 };
    private readonly VeltoIconButton _uiLayoutQuickBtn = new() { IconKind = VeltoIconKind.LayoutGrid, Size = new Size(30, 28), IconSize = 15 };
    private readonly VeltoIconButton _paletteQuickBtn = new() { IconKind = VeltoIconKind.Palette, Size = new Size(30, 28), IconSize = 15 };
    private readonly VeltoIconButton _themeQuickBtn = new() { IconKind = VeltoIconKind.Moon, Size = new Size(30, 28), IconSize = 15 };
    private readonly VeltoIconButton _winMinBtn = new() { IconKind = VeltoIconKind.WindowMinimize, Size = new Size(44, 40), IconSize = 11, SharpCorners = true };
    private readonly VeltoIconButton _winMaxBtn = new() { IconKind = VeltoIconKind.WindowMaximize, Size = new Size(44, 40), IconSize = 11, SharpCorners = true };
    private readonly VeltoIconButton _winCloseBtn = new() { IconKind = VeltoIconKind.Close, Size = new Size(46, 40), IconSize = 11, SharpCorners = true };
    private bool _layingOutToolbar;
    private bool _layingOutOmnibox;

    private readonly System.Windows.Forms.Timer _telemetryTimer = new() { Interval = 2500 };

    // 48px Chrome/Firefox-style toolbar row with crisp 36px centered URL box
    private readonly BufferedContainerPanel _toolbarRow = new() { Dock = DockStyle.Top, Height = 48, Padding = Padding.Empty };
    private readonly VeltoLoadingBar _loadingBar = new();
    private readonly BufferedContainerPanel _omniboxPill = new() { Size = new Size(360, 36), Margin = Padding.Empty, Padding = Padding.Empty };
    private readonly TextBox _omnibox = new()
    {
        BorderStyle = BorderStyle.None,
        Font = new Font("Segoe UI", 10f),
        PlaceholderText = "Search Google or type a website address..."
    };

    private readonly VeltoIconButton _backBtn = new() { IconKind = VeltoIconKind.Back, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _fwdBtn = new() { IconKind = VeltoIconKind.Forward, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _reloadBtn = new() { IconKind = VeltoIconKind.Reload, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _homeBtn = new() { IconKind = VeltoIconKind.Home, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _securityBtn = new() { IconKind = VeltoIconKind.Lock, PillText = "Velto", Size = new Size(72, 26), IconSize = 13 };
    private readonly VeltoIconButton _clearUrlBtn = new() { IconKind = VeltoIconKind.Close, Size = new Size(24, 24), IconSize = 11, Visible = false };
    private readonly VeltoIconButton _goUrlBtn = new() { IconKind = VeltoIconKind.ArrowGo, Size = new Size(28, 26), IconSize = 13, Visible = false };
    private readonly VeltoIconButton _zoomBadgeBtn = new() { IconKind = VeltoIconKind.Search, PillText = "100%", Size = new Size(56, 26), IconSize = 12, Visible = false };
    private readonly VeltoIconButton _autofillBtn = new() { IconKind = VeltoIconKind.Key, PillText = "Fill", Size = new Size(60, 26), IconSize = 13, Visible = false };
    private readonly VeltoIconButton _qrBtn = new() { IconKind = VeltoIconKind.QrScan, Size = new Size(26, 26), IconSize = 15 };
    private readonly VeltoIconButton _bookmarkBtn = new() { IconKind = VeltoIconKind.Star, Size = new Size(26, 26), IconSize = 15 };

    private readonly VeltoIconButton _shieldBtn = new() { IconKind = VeltoIconKind.Shield, PillText = "0", Size = new Size(54, 30), IconSize = 14 };
    private readonly VeltoIconButton _vpnBtn = new() { IconKind = VeltoIconKind.VpnShield, PillText = "VPN", Size = new Size(64, 30), IconSize = 14 };
    private readonly VeltoIconButton _passwordsBtn = new() { IconKind = VeltoIconKind.Key, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _downloadsBtn = new() { IconKind = VeltoIconKind.Download, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _extBtn = new() { IconKind = VeltoIconKind.Extension, Size = new Size(32, 32), IconSize = 15 };
    private readonly List<VeltoPinnedExtButton> _pinnedExtButtons = new();
    private VeltoExtensionsPopover? _extensionsPopover;
    private ExtensionPopupHostDialog? _extPopupDialog;
    private VeltoOmniboxSuggestPopup? _omniboxSuggestPopup;
    private readonly System.Windows.Forms.Timer _omniboxSuggestTimer = new() { Interval = 135 };
    private CancellationTokenSource? _omniboxSuggestCts;
    private bool _suppressOmniboxSuggest;
    private readonly VeltoIconButton _speedTestBtn = new() { IconKind = VeltoIconKind.SpeedTest, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _accountBtn = new() { IconKind = VeltoIconKind.UserAccount, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _menuBtn = new() { IconKind = VeltoIconKind.MoreDots, Size = new Size(32, 32), IconSize = 15 };

    private readonly FlowLayoutPanel _bookmarksBar = new() { Dock = DockStyle.Top, Height = 34, Padding = new Padding(14, 4, 14, 4), AutoScroll = false, WrapContents = false };
    private readonly BufferedContainerPanel _findBar = new() { Dock = DockStyle.Top, Height = 40, Visible = false, Padding = new Padding(12, 5, 12, 5) };
    private readonly BufferedContainerPanel _savePasswordBar = new() { Dock = DockStyle.Top, Height = 42, Visible = false, Padding = new Padding(12, 6, 12, 6) };
    private readonly BufferedContainerPanel _contentHost = new() { Dock = DockStyle.Fill };
    private readonly BufferedContainerPanel _webHost = new() { Dock = DockStyle.Fill };
    private readonly Splitter _devToolsSplitter = new() { Dock = DockStyle.Bottom, Height = 5, Width = 5, Visible = false };
    private readonly BufferedContainerPanel _devToolsPanel = new() { Dock = DockStyle.Bottom, Height = 290, Width = 420, Visible = false };
    private readonly VeltoStatusBubble _statusBubble = new();

    private sealed class DevToolsNetworkEntry
    {
        public string Time { get; init; } = "";
        public string Method { get; init; } = "GET";
        public string Status { get; set; } = "Pending";
        public string ResourceType { get; init; } = "Other";
        public string Url { get; init; } = "";
        public bool Blocked { get; init; }
    }

    private sealed class DevToolsConsoleEntry
    {
        public string Time { get; init; } = "";
        public string Level { get; init; } = "LOG";
        public string Message { get; init; } = "";
    }

    private readonly object _networkLogsLock = new();
    private readonly List<DevToolsNetworkEntry> _networkLogs = new();
    private readonly object _consoleLogsLock = new();
    private readonly List<DevToolsConsoleEntry> _consoleLogs = new();
    private readonly List<string> _consoleReplHistory = new();
    private int _consoleReplHistoryIndex = -1;
    private bool _devToolsOpen;
    private bool _devToolsDockRight;
    private bool _dtInspectActive;
    private string _devToolsActiveTab = "console";
    private string _devicePreset = "full";
    private int _deviceCustomWidth = 390;
    private int _deviceCustomHeight = 844;
    private bool _deviceRotated;
    private string _deviceColorScheme = "auto";
    private string _lastInspectedSelector = "";
    private bool _isUpdatingDevToolsSettingsUi;
    private readonly Dictionary<string, Button> _devToolsTabBtns = new();
    private readonly BufferedContainerPanel _devToolsHeader = new() { Dock = DockStyle.Top, Height = 36, Padding = new Padding(8, 4, 8, 4) };
    private readonly BufferedContainerPanel _devToolsBody = new() { Dock = DockStyle.Fill, Padding = new Padding(8) };
    private Button? _dtInspectBtn;
    private Button? _dtDockToggleBtn;
    private Button? _dtPopOutBtn;
    private Button? _dtRefreshBtn;
    private Button? _dtClearBtn;
    private Button? _dtCloseBtn;
    private Panel? _dtElementsView;
    private Panel? _dtConsoleView;
    private Panel? _dtNetworkView;
    private Panel? _dtSourcesView;
    private Panel? _dtStorageView;
    private Panel? _dtDeviceView;
    private Panel? _dtSettingsView;
    private Label? _dtElementsSummaryLbl;
    private Label? _dtElemSelectedLbl;
    private Label? _dtElemBoxModelLbl;
    private TextBox? _dtElemInlineStyleInput;
    private TextBox? _dtElemClassInput;
    private TextBox? _dtElemStylesBox;
    private TextBox? _dtElementsBox;
    private ComboBox? _dtConsoleLevelCombo;
    private Label? _dtConsoleCountLbl;
    private TextBox? _dtConsoleLogBox;
    private TextBox? _dtConsoleInputBox;
    private TextBox? _dtNetworkFilterBox;
    private ComboBox? _dtNetworkTypeCombo;
    private ListView? _dtNetworkList;
    private TextBox? _dtNetworkDetailsBox;
    private Label? _dtSourcesSummaryLbl;
    private TextBox? _dtSourcesBox;
    private ComboBox? _dtStorageTargetCombo;
    private TextBox? _dtStorageKeyInput;
    private TextBox? _dtStorageValInput;
    private TextBox? _dtStorageBox;
    private Label? _dtDeviceInfoLbl;
    private NumericUpDown? _dtDeviceWidthNum;
    private NumericUpDown? _dtDeviceHeightNum;
    private Button? _dtDeviceRotateBtn;
    private ComboBox? _dtDeviceSchemeCombo;
    private FlowLayoutPanel? _dtSettingsControlsPanel;
    private TextBox? _dtSettingsJsonBox;

    private readonly TextBox _findTxt = new() { Width = 240, PlaceholderText = "Find in page..." };
    private readonly Label _savePwPromptLbl = new() { AutoSize = true, Font = new Font("Segoe UI", 9.5f, FontStyle.Bold) };
    private readonly Button _savePwYesBtn = new() { Text = "Save Password", AutoSize = true, Tag = "primary" };
    private readonly Button _savePwNoBtn = new() { Text = "Not Now", AutoSize = true };
    private (string Url, string Domain, string User, string Pass)? _pendingPassword;

    private const int WM_NCCALCSIZE = 0x0083;
    private const int WM_NCHITTEST = 0x0084;
    private const int WM_NCLBUTTONDOWN = 0x00A1;
    private const int HTCAPTION = 2;
    private const int HTTOP = 12;
    private const int HTTOPLEFT = 13;
    private const int HTTOPRIGHT = 14;
    private const int SM_CXSIZEFRAME = 32;
    private const int SM_CYSIZEFRAME = 33;
    private const int SM_CXPADDEDBORDER = 92;

    [StructLayout(LayoutKind.Sequential)]
    private struct RECT
    {
        public int Left, Top, Right, Bottom;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct NCCALCSIZE_PARAMS
    {
        public RECT rgrc0;
        public RECT rgrc1;
        public RECT rgrc2;
        public IntPtr lppos;
    }

    [DllImport("user32.dll")]
    private static extern bool ReleaseCapture();

    [DllImport("user32.dll")]
    private static extern IntPtr SendMessage(IntPtr hWnd, int msg, int wParam, int lParam);

    [DllImport("user32.dll")]
    private static extern int GetSystemMetrics(int nIndex);

    [DllImport("user32.dll")]
    private static extern int GetSystemMetricsForDpi(int nIndex, uint dpi);

    [DllImport("user32.dll")]
    private static extern uint GetDpiForWindow(IntPtr hwnd);

    private (int BorderX, int BorderY) GetFrameMetrics()
    {
        try
        {
            if (IsHandleCreated)
            {
                uint dpi = GetDpiForWindow(Handle);
                if (dpi > 0)
                {
                    int bx = GetSystemMetricsForDpi(SM_CXSIZEFRAME, dpi) + GetSystemMetricsForDpi(SM_CXPADDEDBORDER, dpi);
                    int by = GetSystemMetricsForDpi(SM_CYSIZEFRAME, dpi) + GetSystemMetricsForDpi(SM_CXPADDEDBORDER, dpi);
                    return (bx, by);
                }
            }
        }
        catch
        {
            // Fallback to standard metrics on older builds
        }
        return (
            GetSystemMetrics(SM_CXSIZEFRAME) + GetSystemMetrics(SM_CXPADDEDBORDER),
            GetSystemMetrics(SM_CYSIZEFRAME) + GetSystemMetrics(SM_CXPADDEDBORDER));
    }

    private float DpiScale => Math.Max(1f, Math.Max(96, DeviceDpi) / 96f);
    private int Dpi(int px) => (int)Math.Round(px * DpiScale);

    protected override void WndProc(ref Message m)
    {
        if (m.Msg == WM_NCCALCSIZE && m.WParam != IntPtr.Zero)
        {
            var nccsp = Marshal.PtrToStructure<NCCALCSIZE_PARAMS>(m.LParam);
            var (bx, by) = GetFrameMetrics();
            if (WindowState == FormWindowState.Maximized)
            {
                nccsp.rgrc0.Left += bx;
                nccsp.rgrc0.Top += by;
                nccsp.rgrc0.Right -= bx;
                nccsp.rgrc0.Bottom -= by;
            }
            else
            {
                nccsp.rgrc0.Left += bx;
                nccsp.rgrc0.Right -= bx;
                nccsp.rgrc0.Bottom -= by;
            }
            Marshal.StructureToPtr(nccsp, m.LParam, false);
            m.Result = IntPtr.Zero;
            return;
        }

        if (m.Msg == WM_NCHITTEST)
        {
            base.WndProc(ref m);
            if ((int)m.Result == 1 && WindowState == FormWindowState.Normal)
            {
                int sx = (short)(m.LParam.ToInt64() & 0xFFFF);
                int sy = (short)((m.LParam.ToInt64() >> 16) & 0xFFFF);
                var pt = PointToClient(new Point(sx, sy));
                int topEdge = Dpi(5);
                int cornerEdge = Dpi(10);
                if (pt.Y >= 0 && pt.Y < topEdge)
                {
                    if (pt.X < cornerEdge) m.Result = (IntPtr)HTTOPLEFT;
                    else if (pt.X >= ClientSize.Width - cornerEdge) m.Result = (IntPtr)HTTOPRIGHT;
                    else m.Result = (IntPtr)HTTOP;
                }
            }
            return;
        }

        base.WndProc(ref m);
    }

    private void BeginCaptionDrag()
    {
        if (!IsHandleCreated) return;
        ReleaseCapture();
        SendMessage(Handle, WM_NCLBUTTONDOWN, HTCAPTION, 0);
    }

    private void ToggleMaximizeWindow()
    {
        WindowState = WindowState == FormWindowState.Maximized
            ? FormWindowState.Normal
            : FormWindowState.Maximized;
        UpdateWindowControlIcons();
    }

    private void UpdateWindowControlIcons()
    {
        _winMaxBtn.IconKind = WindowState == FormWindowState.Maximized
            ? VeltoIconKind.WindowRestore
            : VeltoIconKind.WindowMaximize;
        _winMaxBtn.Invalidate();
    }

    public MainBrowserForm(string? initialUrl = null, bool isIncognitoWindow = false)
    {
        IsIncognitoWindow = isIncognitoWindow;
        _authSession = isIncognitoWindow ? null : VeltoCloudAuthService.LoadSession();
        VeltoStorage.SetActiveProfile(_authSession?.LocalId);
        _settings = VeltoStorage.LoadSettings();
        _shieldStats = VeltoStorage.LoadShieldStats();
        if (_authSession != null)
        {
            _syncStatusText = $"Signed in as {_authSession.Email}";
        }
        _bookmarks = VeltoStorage.LoadBookmarks();
        _history = VeltoStorage.LoadHistory();
        _downloads = VeltoStorage.LoadDownloads();
        _extensions = VeltoStorage.LoadExtensions();
        _passwords = PasswordVaultManager.IsUnlocked
            ? PasswordVaultManager.LoadPasswords()
            : new List<SavedPasswordEntry>();
        _palette = VeltoThemePalette.For(_settings.DarkMode, isIncognitoWindow, _settings.ThemeId, _settings.AccentPreset);

        // Pre-warm WebView2 environment with GPU/QUIC acceleration flags
        _envPrewarmTask = EnsureEnvironmentCoreAsync();

        AutoScaleMode = AutoScaleMode.Dpi;
        FormBorderStyle = FormBorderStyle.Sizable;
        DoubleBuffered = true;
        Font = new Font("Segoe UI", 9.5f);
        Text = isIncognitoWindow ? "Velto-Browser (Incognito)" : "Velto-Browser";
        Icon = VeltoThemePalette.LoadAppIcon();
        Size = new Size(1340, 860);
        MinimumSize = new Size(640, 480);
        StartPosition = FormStartPosition.CenterScreen;
        KeyPreview = true;

        BuildUiLayout();
        ApplyUiLayoutChrome();
        ApplyThemePalette();
        RebuildBookmarksBar();
        RebuildPinnedExtensionsToolbar();

        _telemetryTimer.Tick += async (_, _) => await PushTelemetryToStartTabsAsync();
        _telemetryTimer.Start();

        _omniboxSuggestTimer.Tick += async (_, _) =>
        {
            _omniboxSuggestTimer.Stop();
            await FetchAndShowOmniboxSuggestionsAsync();
        };

        Move += (_, _) => _omniboxSuggestPopup?.Hide();
        Resize += (_, _) =>
        {
            _omniboxSuggestPopup?.Hide();
            UpdateResponsiveToolbarVisibility();
            UpdateWindowControlIcons();
            LayoutToolbar();
        };
        KeyDown += OnFormKeyDown;
        FormClosing += (_, _) =>
        {
            if (!IsIncognitoWindow && _tabs.Count > 0)
            {
                VeltoStorage.SaveSessionTabs(_tabs.Select(t => t.CurrentUrl));
            }
        };
        FormClosed += (_, _) =>
        {
            VeltoStorage.SaveShieldStats(_shieldStats);
            _telemetryTimer.Stop();
            _telemetryTimer.Dispose();
            _omniboxSuggestTimer.Stop();
            _omniboxSuggestTimer.Dispose();
            _omniboxSuggestCts?.Cancel();
            _omniboxSuggestPopup?.Dispose();
            _speedTestCts?.Cancel();
            _updateDownloadCts?.Cancel();
            _warmSpareWebView?.Dispose();
            _warmSpareWebView = null;
        };
        DpiChanged += (_, _) =>
        {
            ApplyUiLayoutChrome();
            ApplyThemePalette();
            RebuildBookmarksBar();
            UpdateResponsiveToolbarVisibility();
        };
        Shown += async (_, _) =>
        {
            VeltoThemePalette.ApplyWindowTitleBarTheme(this, _palette.IsDark);
            UpdateWindowControlIcons();
            ApplyUiLayoutChrome();
            UpdateResponsiveToolbarVisibility();

            if (initialUrl == null && !IsIncognitoWindow &&
                string.Equals(_settings.StartupBehavior, "continue", StringComparison.OrdinalIgnoreCase))
            {
                var sessionUrls = VeltoStorage.LoadSessionTabs();
                if (sessionUrls.Count > 0)
                {
                    foreach (string sUrl in sessionUrls.Take(10))
                    {
                        await CreateTabAsync(sUrl, incognito: false);
                    }
                }
                else
                {
                    await CreateTabAsync("velto://start", incognito: false);
                }
            }
            else if (initialUrl == null && !IsIncognitoWindow &&
                string.Equals(_settings.StartupBehavior, "specific", StringComparison.OrdinalIgnoreCase) &&
                !string.IsNullOrWhiteSpace(_settings.StartupUrl))
            {
                string specific = VeltoStorage.ResolveOmniboxInput(_settings.StartupUrl, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
                await CreateTabAsync(specific, incognito: false);
            }
            else
            {
                string startUrl = initialUrl ?? (IsIncognitoWindow ? "velto://incognito" : "velto://start");
                await CreateTabAsync(startUrl, incognito: IsIncognitoWindow);
            }

            _ = PrewarmSpareWebViewAsync();
            _ = RunStartupUpdateCheckAsync();
            _ = Task.Run(() => VeltoPcInstaller.EnsureAutoInstalledOnStartup());
            if (_authSession != null && !IsIncognitoWindow)
            {
                _ = RunCloudSyncAsync();
            }
        };
    }

    private void LayoutTabRightActions()
    {
        if (_tabRightActions.IsDisposed) return;

        int closeW = Dpi(46);
        int capW = Dpi(44);
        int sepGap = Dpi(10);
        int qStep = Dpi(32);
        int qW = Dpi(30);
        int qH = Dpi(28);
        int desiredWidth = closeW + (capW * 2) + sepGap + (qStep * 4) + Dpi(4);
        if (_tabRightActions.Width != desiredWidth)
        {
            _tabRightActions.Width = desiredWidth;
        }

        int w = _tabRightActions.ClientSize.Width;
        int h = _tabRightActions.ClientSize.Height;
        if (w <= 0 || h <= 0) return;

        int rx = w;
        int minCapH = Dpi(28);
        foreach (var winBtn in new[] { _winCloseBtn, _winMaxBtn, _winMinBtn })
        {
            int bw = winBtn == _winCloseBtn ? closeW : capW;
            rx -= bw;
            winBtn.SetBounds(rx, 0, bw, Math.Max(minCapH, h - 1));
        }

        rx -= sepGap;
        int btnY = Math.Max(Dpi(4), (h - qH) / 2);
        foreach (var qBtn in new[] { _themeQuickBtn, _paletteQuickBtn, _uiLayoutQuickBtn, _incognitoQuickBtn })
        {
            rx -= qStep;
            qBtn.SetBounds(rx, btnY, qW, qH);
        }
    }

    private void LayoutToolbar()
    {
        if (_toolbarRow.IsDisposed || _layingOutToolbar) return;
        int w = _toolbarRow.ClientSize.Width;
        int h = _toolbarRow.ClientSize.Height;
        if (w <= 0 || h <= 0) return;

        _layingOutToolbar = true;
        try
        {
            int marginX = Dpi(10);
            int btnSize = Dpi(32);
            int navStep = Dpi(34);
            int rightGap = Dpi(2);
            int shieldH = Dpi(30);
            int shieldGap = Dpi(4);
            int pillGap = Dpi(6);

            int lx = marginX;
            int navY = Math.Max(Dpi(2), (h - btnSize) / 2);
            _homeBtn.Visible = _settings.ShowHomeButton;
            foreach (var navBtn in new[] { _backBtn, _fwdBtn, _reloadBtn, _homeBtn })
            {
                if (!navBtn.Visible) continue;
                navBtn.SetBounds(lx, navY, btnSize, btnSize);
                lx += navStep;
            }

            int rx = w - marginX;
            var fixedRightBtns = new[] { _menuBtn, _accountBtn, _speedTestBtn, _extBtn };
            foreach (var rBtn in fixedRightBtns)
            {
                if (!rBtn.Visible) continue;
                rx -= btnSize;
                rBtn.SetBounds(rx, navY, btnSize, btnSize);
                rx -= rightGap;
            }

            // Reserve space for _downloadsBtn, _passwordsBtn, _shieldBtn + minimum omnibox width before placing pinned extensions
            int leftClusterReserve = Dpi(160) + (pillGap * 2);
            if (_downloadsBtn.Visible) leftClusterReserve += btnSize + rightGap;
            if (_passwordsBtn.Visible) leftClusterReserve += btnSize + rightGap;
            if (_vpnBtn.Visible) leftClusterReserve += _vpnBtn.AutoMeasurePillWidth(64) + shieldGap;
            if (_shieldBtn.Visible) leftClusterReserve += _shieldBtn.AutoMeasurePillWidth(52) + shieldGap;

            for (int i = _pinnedExtButtons.Count - 1; i >= 0; i--)
            {
                var pBtn = _pinnedExtButtons[i];
                if (rx - btnSize - rightGap - leftClusterReserve >= lx)
                {
                    rx -= btnSize;
                    pBtn.Visible = true;
                    pBtn.SetBounds(rx, navY, btnSize, btnSize);
                    rx -= rightGap;
                }
                else
                {
                    pBtn.Visible = false;
                }
            }

            if (_pinnedExtButtons.Any(b => b.Visible))
            {
                rx -= Dpi(2);
            }

            foreach (var rBtn in new[] { _downloadsBtn, _passwordsBtn, _vpnBtn, _shieldBtn })
            {
                if (!rBtn.Visible) continue;
                if (rBtn == _shieldBtn)
                {
                    int sw = rBtn.AutoMeasurePillWidth(52);
                    rx -= sw;
                    rBtn.SetBounds(rx, Math.Max(Dpi(2), (h - shieldH) / 2), sw, shieldH);
                    rx -= shieldGap;
                }
                else if (rBtn == _vpnBtn)
                {
                    int vw = rBtn.AutoMeasurePillWidth(64);
                    rx -= vw;
                    rBtn.SetBounds(rx, Math.Max(Dpi(2), (h - shieldH) / 2), vw, shieldH);
                    rx -= shieldGap;
                }
                else
                {
                    rx -= btnSize;
                    rBtn.SetBounds(rx, navY, btnSize, btnSize);
                    rx -= rightGap;
                }
            }

            int pillX = lx + pillGap;
            int pillH = Math.Clamp(h - Dpi(12), Dpi(32), Dpi(38));
            int pillY = Math.Max(Dpi(3), (h - pillH) / 2);
            int pillW = Math.Max(Dpi(140), rx - pillX - pillGap);
            _omniboxPill.SetBounds(pillX, pillY, pillW, pillH);
            LayoutOmnibox();
        }
        finally
        {
            _layingOutToolbar = false;
        }
    }

    private void LayoutOmnibox()
    {
        if (_omniboxPill.IsDisposed || _omnibox.IsDisposed || _layingOutOmnibox) return;
        int w = _omniboxPill.ClientSize.Width;
        int h = _omniboxPill.ClientSize.Height;
        if (w <= 0 || h <= 0) return;

        _layingOutOmnibox = true;
        try
        {
            int secW = _securityBtn.AutoMeasurePillWidth(56);
            int secH = Math.Clamp(h - Dpi(8), Dpi(22), Dpi(28));
            _securityBtn.SetBounds(Dpi(5), (h - secH) / 2, secW, secH);

            int rx = w - Dpi(6);
            int bmSize = Dpi(26);
            _bookmarkBtn.SetBounds(rx - bmSize, (h - bmSize) / 2, bmSize, bmSize);
            rx -= bmSize + Dpi(2);
            _qrBtn.SetBounds(rx - bmSize, (h - bmSize) / 2, bmSize, bmSize);
            rx -= bmSize + Dpi(2);

            if (_autofillBtn.Visible)
            {
                int aw = _autofillBtn.AutoMeasurePillWidth(54);
                rx -= aw;
                _autofillBtn.SetBounds(rx, (h - secH) / 2, aw, secH);
                rx -= Dpi(4);
            }
            if (_zoomBadgeBtn.Visible)
            {
                int zw = _zoomBadgeBtn.AutoMeasurePillWidth(48);
                rx -= zw;
                _zoomBadgeBtn.SetBounds(rx, (h - secH) / 2, zw, secH);
                rx -= Dpi(4);
            }
            if (_goUrlBtn.Visible)
            {
                int goW = Dpi(28);
                rx -= goW;
                _goUrlBtn.SetBounds(rx, (h - secH) / 2, goW, secH);
                rx -= Dpi(3);
            }
            if (_clearUrlBtn.Visible)
            {
                int clrSize = Dpi(24);
                rx -= clrSize;
                _clearUrlBtn.SetBounds(rx, (h - clrSize) / 2, clrSize, clrSize);
                rx -= Dpi(3);
            }

            int tbH = Math.Clamp(_omnibox.PreferredHeight, Dpi(18), Math.Max(Dpi(18), h - Dpi(6)));
            int tbY = Math.Max(Dpi(2), (h - tbH) / 2);
            int tbX = _securityBtn.Right + Dpi(8);
            int tbW = Math.Max(Dpi(40), rx - tbX - Dpi(4));
            _omnibox.SetBounds(tbX, tbY, tbW, tbH);
        }
        finally
        {
            _layingOutOmnibox = false;
        }
    }

    private void BuildUiLayout()
    {
        // 1. Unified Chrome/Firefox Top Tab + Window Caption Strip
        _tabRightActions.Controls.AddRange(new Control[]
        {
            _incognitoQuickBtn, _uiLayoutQuickBtn, _paletteQuickBtn, _themeQuickBtn,
            _winMinBtn, _winMaxBtn, _winCloseBtn
        });
        _tabRightActions.Layout += (_, _) => LayoutTabRightActions();
        _tabRightActions.Resize += (_, _) => { LayoutTabRightActions(); _tabRightActions.Invalidate(); };
        _tabRightActions.Paint += (_, e) =>
        {
            using var bottomPen = new Pen(_palette.Border, 1f);
            e.Graphics.DrawLine(bottomPen, 0, _tabRightActions.Height - 1, _tabRightActions.Width, _tabRightActions.Height - 1);
            int sepX = _winMinBtn.Left - Dpi(5);
            if (sepX > Dpi(8))
            {
                using var sepPen = new Pen(Color.FromArgb(110, _palette.Border), 1f);
                e.Graphics.DrawLine(sepPen, sepX, Dpi(9), sepX, Math.Max(Dpi(12), _tabRightActions.Height - Dpi(10)));
            }
        };
        _tabRightActions.MouseDown += (_, e) =>
        {
            if (e.Button == MouseButtons.Left)
            {
                if (e.Clicks >= 2) ToggleMaximizeWindow();
                else BeginCaptionDrag();
            }
        };

        _tabStripRow.Controls.Add(_tabStrip);
        _tabStripRow.Controls.Add(_tabRightActions);

        _toolTip.SetToolTip(_incognitoQuickBtn, "New Incognito Window (Ctrl+Shift+N)");
        _toolTip.SetToolTip(_uiLayoutQuickBtn, "Switch Desktop UI Style (Glass, Zen, Cockpit, Classic)");
        _toolTip.SetToolTip(_paletteQuickBtn, "Theme Studio & Upload PC Wallpaper");
        _toolTip.SetToolTip(_themeQuickBtn, "Toggle Light / Dark Theme");
        _toolTip.SetToolTip(_winMinBtn, "Minimize");
        _toolTip.SetToolTip(_winMaxBtn, "Maximize / Restore");
        _toolTip.SetToolTip(_winCloseBtn, "Close");
        _toolTip.SetToolTip(_backBtn, "Back");
        _toolTip.SetToolTip(_fwdBtn, "Forward");
        _toolTip.SetToolTip(_reloadBtn, "Reload (F5)");
        _toolTip.SetToolTip(_homeBtn, "Start Page");
        _toolTip.SetToolTip(_securityBtn, "Connection Security & Site Info");
        _toolTip.SetToolTip(_clearUrlBtn, "Clear address bar");
        _toolTip.SetToolTip(_goUrlBtn, "Go to address or search");
        _toolTip.SetToolTip(_shieldBtn, "Velto Shield — Live Blocked Ads, Trackers & Data Saved");
        _toolTip.SetToolTip(_vpnBtn, "Velto VPN & IP — Server Locations & Proxy Tunnel");
        _toolTip.SetToolTip(_zoomBadgeBtn, "Reset Page Zoom to 100% (Ctrl+0)");
        _toolTip.SetToolTip(_autofillBtn, "Autofill Saved Credentials");
        _toolTip.SetToolTip(_qrBtn, "Scan QR Code or Barcode");
        _toolTip.SetToolTip(_bookmarkBtn, "Bookmark This Page");
        _toolTip.SetToolTip(_passwordsBtn, "Password Manager");
        _toolTip.SetToolTip(_downloadsBtn, "Downloads Manager");
        _toolTip.SetToolTip(_extBtn, "Chrome & Custom Extensions");
        _toolTip.SetToolTip(_speedTestBtn, "Network Speed Test");
        _toolTip.SetToolTip(_accountBtn, _authSession != null ? $"Google Sync Active ({_authSession.Email})" : "Sign in with Google & Cloud Sync");
        _toolTip.SetToolTip(_menuBtn, "Customize and Control Velto-Browser");

        // 2. Properly Redesigned Omnibox URL Box (DPI-proof explicit positioning, zero clipping)
        _omniboxPill.Controls.AddRange(new Control[]
        {
            _securityBtn, _omnibox, _clearUrlBtn, _goUrlBtn, _zoomBadgeBtn, _autofillBtn, _qrBtn, _bookmarkBtn
        });
        _omniboxPill.Layout += (_, _) => LayoutOmnibox();
        _omniboxPill.Resize += (_, _) => { _omniboxPill.Invalidate(); LayoutOmnibox(); };
        _omniboxPill.Paint += (_, e) =>
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            bool focused = _omnibox.Focused;
            string layout = (_settings.UiLayoutId ?? "glass").Trim().ToLowerInvariant();
            float s = DpiScale;
            var outer = new RectangleF(1f, 1f, _omniboxPill.Width - 2.5f, _omniboxPill.Height - 2.5f);
            float radius = layout == "cockpit" ? 9f * s : outer.Height / 2f;

            using var path = VeltoGeometry.RoundedRect(outer, radius);
            using var bgBrush = new SolidBrush(focused ? _palette.OmniboxFocusBg : _palette.OmniboxBg);
            using var borderPen = new Pen(focused ? _palette.Accent : _palette.Border, focused ? 1.65f : 1.0f);
            e.Graphics.FillPath(bgBrush, path);

            if (outer.Width > 24f * s && outer.Height > 10f * s)
            {
                var sheen = new RectangleF(outer.X + 2f, outer.Y + 1f, outer.Width - 4f, outer.Height - 2f);
                using var sheenPath = VeltoGeometry.RoundedRect(sheen, Math.Max(4f * s, radius - 1f));
                using var sheenPen = new Pen(Color.FromArgb(_palette.IsDark ? 18 : 110, Color.White), 1f);
                e.Graphics.DrawPath(sheenPen, sheenPath);
            }

            if (focused)
            {
                var haloRect = new RectangleF(0.25f, 0.25f, _omniboxPill.Width - 1.0f, _omniboxPill.Height - 1.0f);
                using var haloPath = VeltoGeometry.RoundedRect(haloRect, layout == "cockpit" ? 10f * s : haloRect.Height / 2f);
                using var haloPen = new Pen(Color.FromArgb(52, _palette.Accent), 2.1f);
                e.Graphics.DrawPath(haloPen, haloPath);
            }
            e.Graphics.DrawPath(borderPen, path);
        };
        void RefreshOmniboxActionButtons()
        {
            bool focused = _omnibox.Focused;
            bool hasText = _omnibox.TextLength > 0;
            _clearUrlBtn.Visible = focused && hasText;
            _goUrlBtn.Visible = focused && hasText;
            LayoutOmnibox();
        }
        _omnibox.GotFocus += (_, _) =>
        {
            _omnibox.BackColor = _palette.OmniboxFocusBg;
            _omniboxPill.Invalidate();
            _omnibox.SelectAll();
            RefreshOmniboxActionButtons();
        };
        _omnibox.LostFocus += (_, _) =>
        {
            _omnibox.BackColor = _palette.OmniboxBg;
            _omniboxPill.Invalidate();
            RefreshOmniboxActionButtons();
            _omniboxSuggestTimer.Stop();
            if (_omniboxSuggestPopup is { Visible: true } pop)
            {
                BeginInvoke(() =>
                {
                    if (!IsDisposed && !_omnibox.Focused && !pop.IsDisposed && !pop.Bounds.Contains(Cursor.Position))
                    {
                        pop.Hide();
                    }
                });
            }
        };
        _omnibox.TextChanged += (_, _) =>
        {
            RefreshOmniboxActionButtons();
            if (!_suppressOmniboxSuggest && _omnibox.Focused)
            {
                _omniboxSuggestTimer.Stop();
                _omniboxSuggestTimer.Start();
            }
        };

        // 3. Main Chrome/Firefox Toolbar Row
        _toolbarRow.Controls.AddRange(new Control[]
        {
            _backBtn, _fwdBtn, _reloadBtn, _homeBtn, _omniboxPill,
            _shieldBtn, _vpnBtn, _passwordsBtn, _downloadsBtn, _extBtn, _speedTestBtn, _accountBtn, _menuBtn
        });
        _toolbarRow.Layout += (_, _) => LayoutToolbar();
        _toolbarRow.Resize += (_, _) => LayoutToolbar();

        // 4. Find Bar
        var findRow = new FlowLayoutPanel { Dock = DockStyle.Fill, WrapContents = false };
        var findPrevBtn = new Button { Text = "Prev", AutoSize = true, Height = 28 };
        var findNextBtn = new Button { Text = "Next", AutoSize = true, Height = 28 };
        var findCloseBtn = new VeltoIconButton { IconKind = VeltoIconKind.Close, Size = new Size(28, 28), IconSize = 13 };
        findRow.Controls.AddRange(new Control[] { _findTxt, findPrevBtn, findNextBtn, findCloseBtn });
        _findBar.Controls.Add(findRow);

        findNextBtn.Click += async (_, _) => await FindInActiveTabAsync(_findTxt.Text, forward: true);
        findPrevBtn.Click += async (_, _) => await FindInActiveTabAsync(_findTxt.Text, forward: false);
        _findTxt.KeyDown += async (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                await FindInActiveTabAsync(_findTxt.Text, forward: true);
            }
            else if (e.KeyCode == Keys.Escape)
            {
                _findBar.Visible = false;
            }
        };
        findCloseBtn.Click += (_, _) => _findBar.Visible = false;

        // 5. Save Password Prompt Bar
        var savePwRow = new FlowLayoutPanel { Dock = DockStyle.Fill, WrapContents = false };
        _savePwPromptLbl.Padding = new Padding(0, 5, 8, 0);
        savePwRow.Controls.AddRange(new Control[] { _savePwPromptLbl, _savePwYesBtn, _savePwNoBtn });
        _savePasswordBar.Controls.Add(savePwRow);

        _savePwYesBtn.Click += (_, _) => ConfirmSavePendingPassword();
        _savePwNoBtn.Click += (_, _) => { _pendingPassword = null; _savePasswordBar.Visible = false; };

        // 6. Content host: web viewport container + floating bottom-left status pill + docked in-page DevTools
        _webHost.Controls.Add(_statusBubble);
        _webHost.Resize += (_, _) =>
        {
            ApplyDevicePresetLayout();
            PositionStatusBubble();
        };
        BuildDevToolsUi();
        _contentHost.Controls.Add(_webHost);
        _contentHost.Controls.Add(_devToolsSplitter);
        _contentHost.Controls.Add(_devToolsPanel);

        // 7. Dock Stacking Order (Last added docks closest to top edge)
        Controls.Add(_contentHost);
        Controls.Add(_savePasswordBar);
        Controls.Add(_findBar);
        Controls.Add(_bookmarksBar);
        Controls.Add(_loadingBar);
        Controls.Add(_toolbarRow);
        Controls.Add(_tabStripRow);

        // 8. Wire Actions (all internal features render smoothly inside tabs!)
        _tabStrip.TabSelected += SelectTab;
        _tabStrip.TabCloseRequested += CloseTabById;
        _tabStrip.TabContextMenuRequested += ShowTabContextMenu;
        _tabStrip.NewTabRequested += async () => await CreateTabAsync(IsIncognitoWindow ? "velto://incognito" : "velto://start", incognito: IsIncognitoWindow);
        _tabStrip.CaptionDragRequested += BeginCaptionDrag;
        _tabStrip.CaptionDoubleClickRequested += ToggleMaximizeWindow;
        _winMinBtn.Click += (_, _) => WindowState = FormWindowState.Minimized;
        _winMaxBtn.Click += (_, _) => ToggleMaximizeWindow();
        _winCloseBtn.Click += (_, _) => Close();
        _incognitoQuickBtn.Click += (_, _) => Program.LaunchWindow("velto://incognito", isIncognito: true);
        _uiLayoutQuickBtn.Click += (_, _) => ShowUiLayoutQuickMenu();
        _paletteQuickBtn.Click += async (_, _) => await OpenThemeStudioAsync();
        _themeQuickBtn.Click += (_, _) => ToggleDarkMode();

        _backBtn.Click += async (_, _) => await GoBackActiveTabAsync();
        _fwdBtn.Click += async (_, _) => await GoForwardActiveTabAsync();
        _reloadBtn.Click += (_, _) =>
        {
            if (_activeTab == null) return;
            if (_activeTab.IsLoading) _activeTab.WebView.CoreWebView2?.Stop();
            else if (_activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)) _ = NavigateTabAsync(_activeTab, _activeTab.CurrentUrl);
            else _activeTab.WebView.Reload();
        };
        _homeBtn.Click += async (_, _) =>
        {
            if (_activeTab != null)
            {
                string home = _activeTab.IsIncognito
                    ? "velto://incognito"
                    : VeltoStorage.ResolveOmniboxInput(_settings.HomepageUrl, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
                await NavigateTabAsync(_activeTab, home);
            }
        };
        _securityBtn.Click += (_, _) => ShowShieldStatisticsModal();
        _shieldBtn.Click += (_, _) => ShowShieldStatisticsModal();
        _clearUrlBtn.Click += (_, _) =>
        {
            _omnibox.Clear();
            _omniboxSuggestPopup?.Hide();
            _omnibox.Focus();
        };
        _goUrlBtn.Click += async (_, _) =>
        {
            _omniboxSuggestPopup?.Hide();
            if (_activeTab != null)
            {
                string resolved = VeltoStorage.ResolveOmniboxInput(_omnibox.Text, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
                await NavigateTabAsync(_activeTab, resolved);
            }
        };
        _zoomBadgeBtn.Click += async (_, _) =>
        {
            _settings.ZoomPercent = 100;
            VeltoStorage.SaveSettings(_settings);
            ApplyZoomAll();
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
            await PushStateToOpenInternalTabsAsync();
        };
        _omnibox.KeyDown += async (_, e) =>
        {
            if (e.KeyCode == Keys.Down && _omniboxSuggestPopup is { Visible: true })
            {
                e.SuppressKeyPress = true;
                _omniboxSuggestPopup.MoveSelection(1);
                return;
            }
            if (e.KeyCode == Keys.Up && _omniboxSuggestPopup is { Visible: true })
            {
                e.SuppressKeyPress = true;
                _omniboxSuggestPopup.MoveSelection(-1);
                return;
            }
            if (e.KeyCode == Keys.Escape && _omniboxSuggestPopup is { Visible: true })
            {
                e.SuppressKeyPress = true;
                _omniboxSuggestPopup.Hide();
                return;
            }
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                var chosen = _omniboxSuggestPopup is { Visible: true } ? _omniboxSuggestPopup.SelectedItem : null;
                _omniboxSuggestPopup?.Hide();
                if (_activeTab != null)
                {
                    string target = chosen != null
                        ? chosen.ActionValue
                        : VeltoStorage.ResolveOmniboxInput(_omnibox.Text, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
                    await NavigateTabAsync(_activeTab, target);
                }
            }
        };
        _qrBtn.Click += async (_, _) => await OpenQrBarcodeScannerAsync();
        _bookmarkBtn.Click += (_, _) => ToggleActiveBookmark();
        _autofillBtn.Click += (_, _) => ShowAutofillPopup();
        _passwordsBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://passwords");
        _downloadsBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://downloads");
        _extBtn.Click += (_, _) => ToggleExtensionsPopover();
        _extBtn.MouseUp += (_, e) =>
        {
            if (e.Button == MouseButtons.Right)
            {
                ShowExtensionsButtonQuickMenu();
            }
        };
        _vpnBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://vpn");
        _speedTestBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://speedtest");
        _accountBtn.Click += (_, _) => ShowAccountMenu();
        _menuBtn.Click += (_, _) => ShowMainMenu();
    }

    private void ShowUiLayoutQuickMenu()
    {
        var menu = new ContextMenuStrip { Renderer = new VeltoMenuRenderer(_palette), ShowImageMargin = true, Padding = new Padding(4) };
        void AddLayout(string id, string label)
        {
            string prefix = string.Equals(_settings.UiLayoutId, id, StringComparison.OrdinalIgnoreCase) ? "✓ " : "";
            menu.Items.Add(VeltoMenuFactory.Item(prefix + label, VeltoIconKind.LayoutGrid, _palette, async (_, _) =>
            {
                _settings.UiLayoutId = id;
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                ApplyUiLayoutChrome();
                await PushStateToOpenInternalTabsAsync();
            }));
        }
        AddLayout("glass", "Aurora Glass Bento UI");
        AddLayout("zen", "Arc Zen Minimal UI");
        AddLayout("cockpit", "Pro Cockpit HUD UI");
        AddLayout("classic", "Chrome Clean Classic UI");
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("Open Theme & UI Studio...", VeltoIconKind.Palette, _palette, async (_, _) => await OpenThemeStudioAsync()));
        menu.Show(_uiLayoutQuickBtn, new Point(_uiLayoutQuickBtn.Width - 220, _uiLayoutQuickBtn.Height + 4));
    }

    private void ApplyUiLayoutChrome()
    {
        string layout = (_settings.UiLayoutId ?? "glass").Trim().ToLowerInvariant();
        _tabStrip.UiLayoutId = layout;
        switch (layout)
        {
            case "zen":
                _tabStripRow.Height = Dpi(38);
                _toolbarRow.Height = Dpi(46);
                _bookmarksBar.Height = Dpi(30);
                break;
            case "cockpit":
                _tabStripRow.Height = Dpi(40);
                _toolbarRow.Height = Dpi(48);
                _bookmarksBar.Height = Dpi(32);
                break;
            case "classic":
                _tabStripRow.Height = Dpi(39);
                _toolbarRow.Height = Dpi(47);
                _bookmarksBar.Height = Dpi(32);
                break;
            default:
                _tabStripRow.Height = Dpi(40);
                _toolbarRow.Height = Dpi(48);
                _bookmarksBar.Height = Dpi(33);
                break;
        }
        _loadingBar.Height = Math.Max(2, Dpi(2));
        _bookmarksBar.Padding = new Padding(Dpi(14), Dpi(4), Dpi(14), Dpi(4));
        _tabStrip.Invalidate();
        LayoutTabRightActions();
        LayoutToolbar();
        _omniboxPill.Invalidate();
        _toolbarRow.Invalidate();
    }

    private void ToggleDarkMode()
    {
        bool goingLight = _settings.DarkMode;
        _settings.DarkMode = !goingLight;
        if (goingLight && _settings.ThemeId != "custom")
        {
            _settings.ThemeId = "daylight";
        }
        else if (!goingLight && (_settings.ThemeId == "daylight" || string.IsNullOrWhiteSpace(_settings.ThemeId)))
        {
            _settings.ThemeId = "aurora";
        }
        VeltoStorage.SaveSettings(_settings);
        _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
        ApplyThemePalette();
        RebuildBookmarksBar();
        _ = PushStateToOpenInternalTabsAsync();
    }

    private async Task OpenThemeStudioAsync()
    {
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            _activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync("if(window.__openThemeStudio) window.__openThemeStudio();");
            return;
        }
        _pendingThemeStudioModal = true;
        await OpenOrFocusInternalTabAsync("velto://settings");
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            _activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) && _pendingThemeStudioModal)
        {
            _pendingThemeStudioModal = false;
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync("if(window.__openThemeStudio) window.__openThemeStudio();");
        }
    }

    private void UpdateResponsiveToolbarVisibility()
    {
        bool wide = Width >= Dpi(880);
        _passwordsBtn.Visible = wide;
        _extBtn.Visible = true;
        _speedTestBtn.Visible = Width >= Dpi(980);
        _downloadsBtn.Visible = Width >= Dpi(760);
        LayoutToolbar();
    }

    private void RefreshTabStrip()
    {
        var visuals = _tabs.Select(t => new VeltoTabVisual
        {
            TabId = t.TabId,
            Title = string.IsNullOrWhiteSpace(t.PageTitle) ? "New Tab" : t.PageTitle,
            IsIncognito = t.IsIncognito,
            IsVeltoPage = t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase),
            IsPinned = t.IsPinned,
            IsMuted = t.IsMuted
        });
        _tabStrip.SetTabs(visuals, _activeTab?.TabId);
    }

    private void PositionStatusBubble()
    {
        if (_webHost.IsDisposed || _statusBubble.IsDisposed) return;
        _statusBubble.Location = new Point(10 + _webHost.Padding.Left, Math.Max(4, _webHost.ClientSize.Height - _statusBubble.Height - 8));
        _statusBubble.BringToFront();
    }

    private void UpdateBottomStatusPill(string? text, bool isLoading)
    {
        if (IsDisposed || _webHost.IsDisposed) return;
        _statusBubble.Palette = _palette;
        _statusBubble.UpdateStatus(text, isLoading, Math.Max(240, _webHost.ClientSize.Width - _webHost.Padding.Horizontal));
        PositionStatusBubble();
    }

    private void SelectTab(string tabId)
    {
        var target = _tabs.FirstOrDefault(t => t.TabId == tabId);
        if (target == null) return;
        _activeTab = target;
        foreach (var tab in _tabs)
        {
            tab.WebView.Visible = ReferenceEquals(tab, target);
        }
        target.WebView.BringToFront();
        _statusBubble.BringToFront();

        // Ensure clicking + or switching tabs blurs the omnibox so previous tab URL never stays stuck
        if (_omnibox.Focused)
        {
            if (target.Initialized && target.WebView.CanFocus) target.WebView.Focus();
            else _webHost.Focus();
        }

        ApplyThemePalette();
        RefreshTabStrip();
        SyncToolbarFromActiveTab(forceOmniboxSync: true);
        if (_devToolsOpen) _ = RefreshDevToolsActiveViewAsync();

        string? hoverText = target.Initialized && !target.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)
            ? target.WebView.CoreWebView2?.StatusBarText
            : null;
        UpdateBottomStatusPill(hoverText, target.IsLoading);
    }

    private async Task<CoreWebView2Environment> EnsureEnvironmentCoreAsync()
    {
        if (_sharedEnv != null) return _sharedEnv;
        string userDataFolder = Path.Combine(VeltoStorage.AppDataDirectory, "WebView2Profile");
        var envOpts = new CoreWebView2EnvironmentOptions
        {
            AreBrowserExtensionsEnabled = true
        };
        var args = new List<string>
        {
            "--enable-gpu-rasterization",
            "--enable-zero-copy",
            "--disable-quic",
            "--force-webrtc-ip-handling-policy=disable_non_proxied_udp",
            "--enable-parallel-downloading",
            "--disk-cache-size=524288000",
            "--disable-background-timer-throttling",
            "--disable-renderer-backgrounding"
        };
        if (!string.IsNullOrWhiteSpace(_settings.CustomProxyAddress))
        {
            args.Add($"--proxy-server={_settings.CustomProxyAddress}");
        }
        else
        {
            try
            {
                int localPort = VeltoVpnService.LocalProxy.Start();
                if (localPort > 0)
                {
                    args.Add($"--proxy-server=http://127.0.0.1:{localPort}");
                    args.Add("--proxy-bypass-list=localhost;127.0.0.1;::1;velto.themes;<local>");
                }
            }
            catch
            {
                // Fall back to direct WebView2 networking if loopback listener cannot bind
            }
        }
        envOpts.AdditionalBrowserArguments = string.Join(" ", args);
        _sharedEnv = await CoreWebView2Environment.CreateAsync(null, userDataFolder, envOpts);
        return _sharedEnv;
    }

    private Task<CoreWebView2Environment> EnsureEnvironmentAsync()
    {
        _envPrewarmTask ??= EnsureEnvironmentCoreAsync();
        return _envPrewarmTask;
    }

    private async Task PrewarmSpareWebViewAsync()
    {
        if (IsDisposed || _prewarmingSpare || (_warmSpareReady && _warmSpareWebView != null && !_warmSpareWebView.IsDisposed)) return;
        _prewarmingSpare = true;
        try
        {
            var env = await EnsureEnvironmentAsync();
            if (IsDisposed) return;

            var spare = new WebView2
            {
                Dock = DockStyle.Fill,
                Visible = false,
                DefaultBackgroundColor = _palette.WindowBg
            };
            _webHost.Controls.Add(spare);
            var ctrlOpts = env.CreateCoreWebView2ControllerOptions();
            ctrlOpts.IsInPrivateModeEnabled = IsIncognitoWindow;
            await spare.EnsureCoreWebView2Async(env, ctrlOpts);
            if (IsDisposed)
            {
                spare.Dispose();
                return;
            }
            _warmSpareWebView = spare;
            _warmSpareReady = true;
        }
        catch
        {
            _warmSpareReady = false;
        }
        finally
        {
            _prewarmingSpare = false;
        }
    }

    private async Task OpenOrFocusInternalTabAsync(string veltoUrl)
    {
        string targetRoute = InternalPagesRenderer.NormalizeRoute(veltoUrl);
        var existing = _tabs.FirstOrDefault(t =>
            t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) &&
            InternalPagesRenderer.NormalizeRoute(t.CurrentUrl) == targetRoute);
        if (existing != null)
        {
            SelectTab(existing.TabId);
            await PushStateToTabAsync(existing);
            return;
        }
        if (_activeTab != null &&
            (_activeTab.CurrentUrl.Equals("velto://start", StringComparison.OrdinalIgnoreCase) ||
             _activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)))
        {
            await NavigateTabAsync(_activeTab, veltoUrl);
            return;
        }
        await CreateTabAsync(veltoUrl, incognito: IsIncognitoWindow);
    }

    private async Task CreateTabAsync(string initialUrl, bool incognito = false)
    {
        BrowserTabSession tab;
        if (incognito == IsIncognitoWindow &&
            _warmSpareReady &&
            _warmSpareWebView != null &&
            !_warmSpareWebView.IsDisposed &&
            _warmSpareWebView.CoreWebView2 != null)
        {
            var spare = _warmSpareWebView;
            _warmSpareWebView = null;
            _warmSpareReady = false;
            spare.DefaultBackgroundColor = _palette.WindowBg;
            tab = new BrowserTabSession(incognito, spare);
            _tabs.Add(tab);
            SelectTab(tab.TabId);
            PersistSessionTabsNow();
        }
        else
        {
            var env = await EnsureEnvironmentAsync();
            tab = new BrowserTabSession(incognito);
            tab.WebView.DefaultBackgroundColor = _palette.WindowBg;
            _tabs.Add(tab);
            _webHost.Controls.Add(tab.WebView);
            SelectTab(tab.TabId);

            var ctrlOpts = env.CreateCoreWebView2ControllerOptions();
            ctrlOpts.IsInPrivateModeEnabled = incognito;
            await tab.WebView.EnsureCoreWebView2Async(env, ctrlOpts);
            tab.Initialized = true;
        }

        // Prepare next warm spare tab in background for instant future "+" clicks
        _ = PrewarmSpareWebViewAsync();

        var core = tab.WebView.CoreWebView2;
        core.Settings.AreDevToolsEnabled = true;
        core.Settings.IsStatusBarEnabled = false;
        core.IsMuted = tab.IsMuted;
        core.SetVirtualHostNameToFolderMapping(
            "velto.themes",
            VeltoStorage.ThemesDirectory,
            CoreWebView2HostResourceAccessKind.Allow
        );
        tab.WebView.ZoomFactor = _settings.ZoomPercent / 100.0;
        await core.AddScriptToExecuteOnDocumentCreatedAsync(DevToolsDocumentHookScript);
        if (!incognito && !_nativeExtensionsSynced)
        {
            _nativeExtensionsSynced = true;
            _ = SyncNativeUnpackedExtensionsAsync(core);
        }

        core.ContextMenuRequested += (_, e) =>
        {
            try
            {
                bool isHttp = tab.CurrentUrl.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                              tab.CurrentUrl.StartsWith("https://", StringComparison.OrdinalIgnoreCase);

                var inspectItem = core.Environment.CreateContextMenuItem("Inspect Element", null, CoreWebView2ContextMenuItemKind.Command);
                inspectItem.CustomItemSelected += (_, _) => BeginInvoke(async () => await InspectContextTargetAsync(tab, e.Location.X, e.Location.Y));
                e.MenuItems.Add(core.Environment.CreateContextMenuItem("", null, CoreWebView2ContextMenuItemKind.Separator));
                e.MenuItems.Add(inspectItem);

                if (isHttp)
                {
                    var fillExtEnabled = _extensions.Any(x => string.Equals(x.ScriptKey, "fake_fill", StringComparison.OrdinalIgnoreCase) && x.Enabled);
                    if (fillExtEnabled)
                    {
                        var fakeFillItem = core.Environment.CreateContextMenuItem("Fake Fill All Forms", null, CoreWebView2ContextMenuItemKind.Command);
                        fakeFillItem.CustomItemSelected += (_, _) => BeginInvoke(async () => await RunFakeFillOnActiveTabAsync(tab));
                        e.MenuItems.Add(fakeFillItem);
                    }
                    if (!tab.IsIncognito && PasswordVaultManager.IsUnlocked)
                    {
                        var pwMatches = PasswordVaultManager.FindMatchingCredentials(_passwords, tab.CurrentUrl);
                        if (pwMatches.Count > 0)
                        {
                            var chosen = pwMatches[0];
                            var autofillItem = core.Environment.CreateContextMenuItem($"Autofill Login ({chosen.Username})", null, CoreWebView2ContextMenuItemKind.Command);
                            autofillItem.CustomItemSelected += (_, _) => BeginInvoke(async () =>
                            {
                                if (tab.WebView.CoreWebView2 != null)
                                {
                                    await tab.WebView.CoreWebView2.ExecuteScriptAsync(PasswordVaultManager.BuildAutofillScript(chosen.Username, chosen.Password));
                                }
                            });
                            e.MenuItems.Add(autofillItem);
                        }
                    }
                }
            }
            catch
            {
                // Ignore WebView2 context menu registration failures cleanly
            }
        };

        core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);
        core.WebResourceRequested += (_, e) =>
        {
            var eval = ExtensionsEngine.EvaluateRequest(e.Request.Uri, _settings.AdBlockerEnabled, _settings.YouTubeAdBlockEnabled);
            if (eval.Blocked)
            {
                e.Response = core.Environment.CreateWebResourceResponse(Stream.Null, 200, "OK", "Content-Type: text/plain");
                tab.TrackersBlocked++;
                _shieldStats.RecordBlock(eval.Category, eval.Host, eval.EstimatedBytesSaved);
                RecordDevToolsNetwork(e.Request.Method, "BLOCKED (Shield)", e.ResourceContext.ToString(), e.Request.Uri, blocked: true);
                long nowMs = Environment.TickCount64;
                long prevDiskMs = Interlocked.Read(ref _lastShieldDiskSaveMs);
                if (nowMs - prevDiskMs >= 2000)
                {
                    Interlocked.Exchange(ref _lastShieldDiskSaveMs, nowMs);
                    _ = Task.Run(() => VeltoStorage.SaveShieldStats(_shieldStats));
                    _cloudSync.QueueShieldStatsSync(_authSession, _settings, _shieldStats);
                }
                long prevMs = Interlocked.Read(ref _lastShieldSyncMs);
                if (nowMs - prevMs >= 120 && !IsDisposed)
                {
                    Interlocked.Exchange(ref _lastShieldSyncMs, nowMs);
                    BeginInvoke(() =>
                    {
                        if (ReferenceEquals(_activeTab, tab))
                        {
                            _shieldBtn.PillText = _shieldStats.TotalBlocked.ToString();
                            _shieldBtn.AutoMeasurePillWidth(52);
                            _shieldBtn.Invalidate();
                            _toolTip.SetToolTip(
                                _shieldBtn,
                                $"Velto Shield · {_shieldStats.TotalBlocked} blocked ({ShieldStatsData.FormatBytes(_shieldStats.SavedBytes)} saved) · Click for Breakdown");
                            LayoutToolbar();
                        }
                        PushShieldStatsToOpenTabs();
                    });
                }
            }
            else if (e.Request.Uri.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                if (_settings.SendDoNotTrack)
                {
                    try
                    {
                        e.Request.Headers.SetHeader("DNT", "1");
                        e.Request.Headers.SetHeader("Sec-GPC", "1");
                    }
                    catch { }
                }
                if (_settings.BlockThirdPartyCookies && e.ResourceContext != CoreWebView2WebResourceContext.Document)
                {
                    try
                    {
                        if (Uri.TryCreate(tab.CurrentUrl, UriKind.Absolute, out Uri? pageUri) &&
                            Uri.TryCreate(e.Request.Uri, UriKind.Absolute, out Uri? reqUri) &&
                            !string.Equals(pageUri.Host, reqUri.Host, StringComparison.OrdinalIgnoreCase) &&
                            !reqUri.Host.EndsWith("." + pageUri.Host, StringComparison.OrdinalIgnoreCase) &&
                            e.Request.Headers.Contains("Cookie"))
                        {
                            e.Request.Headers.RemoveHeader("Cookie");
                        }
                    }
                    catch { }
                }
                RecordDevToolsNetwork(e.Request.Method, "Pending", e.ResourceContext.ToString(), e.Request.Uri, blocked: false);
            }
        };

        core.WebResourceResponseReceived += (_, e) =>
        {
            if (IsDisposed) return;
            string reqUrl = e.Request?.Uri ?? "";
            if (reqUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                int statusCode = e.Response != null ? (int)e.Response.StatusCode : 200;
                string statusText = statusCode.ToString();
                RecordDevToolsNetwork(e.Request?.Method ?? "GET", statusText, "HTTP", reqUrl, blocked: false, updateExisting: true);
                if (statusCode >= 400 && string.Equals(reqUrl, tab.CurrentUrl, StringComparison.OrdinalIgnoreCase))
                {
                    tab.LastMainFrameHttpStatus = statusCode;
                    tab.LastMainFrameHttpUrl = reqUrl;
                }
            }
        };

        core.StatusBarTextChanged += (_, _) =>
        {
            if (!ReferenceEquals(_activeTab, tab) || IsDisposed) return;
            string status = core.StatusBarText;
            BeginInvoke(() => UpdateBottomStatusPill(status, tab.IsLoading));
        };

        core.NewWindowRequested += async (_, e) =>
        {
            e.Handled = true;
            if (!string.IsNullOrWhiteSpace(e.Uri) && !e.Uri.Equals("about:blank", StringComparison.OrdinalIgnoreCase))
            {
                await CreateTabAsync(e.Uri, tab.IsIncognito);
            }
        };

        core.SourceChanged += (_, _) =>
        {
            if (IsDisposed) return;
            string src = core.Source ?? "";
            if (string.IsNullOrWhiteSpace(src) ||
                src.Equals("about:blank", StringComparison.OrdinalIgnoreCase) ||
                src.StartsWith("data:", StringComparison.OrdinalIgnoreCase) ||
                src.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
            {
                return;
            }
            if (!string.Equals(tab.CurrentUrl, src, StringComparison.OrdinalIgnoreCase))
            {
                tab.CurrentUrl = src;
                if (!tab.IsIncognito && src.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    RecordHistory(tab.PageTitle, src);
                }
                BeginInvoke(() =>
                {
                    RefreshTabStrip();
                    if (ReferenceEquals(_activeTab, tab))
                    {
                        SyncToolbarFromActiveTab(forceOmniboxSync: true);
                    }
                });
            }
        };

        core.DownloadStarting += (_, e) =>
        {
            string url = e.DownloadOperation.Uri;
            if (url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                url.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            {
                e.Cancel = true;
                string fileName = VeltoDownloadEngine.SanitizeFileName(Path.GetFileName(e.ResultFilePath));
                if (string.IsNullOrWhiteSpace(fileName)) fileName = "velto_download.bin";

                if (_settings.AskDownloadLocation)
                {
                    BeginInvoke(() =>
                    {
                        if (IsDisposed) return;
                        using var sfd = new SaveFileDialog
                        {
                            Title = "Save Download As",
                            InitialDirectory = VeltoStorage.DownloadsDirectory,
                            FileName = fileName,
                            Filter = "All Files (*.*)|*.*"
                        };
                        if (sfd.ShowDialog(this) == DialogResult.OK && !string.IsNullOrWhiteSpace(sfd.FileName))
                        {
                            var rec = new DownloadRecord
                            {
                                FileName = Path.GetFileName(sfd.FileName),
                                Url = url,
                                LocalPath = sfd.FileName
                            };
                            VeltoDownloadEngine.StartOrResume(rec, _downloads, NotifyDownloadsChanged);
                            SyncToolbarFromActiveTab();
                        }
                    });
                }
                else
                {
                    var rec = new DownloadRecord
                    {
                        FileName = fileName,
                        Url = url,
                        LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, fileName)
                    };
                    VeltoDownloadEngine.StartOrResume(rec, _downloads, NotifyDownloadsChanged);
                    BeginInvoke(() => SyncToolbarFromActiveTab());
                }
            }
        };

        core.NavigationStarting += (_, e) =>
        {
            bool isBlankOrData = e.Uri.Equals("about:blank", StringComparison.OrdinalIgnoreCase) ||
                                 e.Uri.StartsWith("data:", StringComparison.OrdinalIgnoreCase);
            if (isBlankOrData && !tab.ExpectingInternalRender)
            {
                e.Cancel = true;
                if (tab.BackHistory.Count > 0 && !IsDisposed)
                {
                    BeginInvoke(async () =>
                    {
                        if (tab.BackHistory.Count == 0) return;
                        tab.ForwardHistory.Push(tab.CurrentUrl);
                        string prev = tab.BackHistory.Pop();
                        await NavigateTabAsync(tab, prev, pushHistory: false);
                    });
                }
                return;
            }

            if (e.Uri.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                tab.ExpectingInternalRender = false;
                tab.InternalPageLoaded = false;
                tab.LastMainFrameHttpStatus = 0;
                tab.LastMainFrameHttpUrl = "";
                if (!string.Equals(tab.CurrentUrl, e.Uri, StringComparison.OrdinalIgnoreCase))
                {
                    if (!tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                    {
                        tab.BackHistory.Push(tab.CurrentUrl);
                        tab.ForwardHistory.Clear();
                    }
                    tab.TrackersBlocked = 0;
                }
                tab.CurrentUrl = e.Uri;
                tab.IsLoading = true;
                if (ReferenceEquals(_activeTab, tab))
                {
                    SyncToolbarFromActiveTab(forceOmniboxSync: true);
                    string host = PasswordVaultManager.NormalizeDomain(e.Uri);
                    UpdateBottomStatusPill(string.IsNullOrEmpty(host) ? "Loading..." : $"Connecting to {host}...", true);
                }
            }
        };

        core.ProcessFailed += (_, e) =>
        {
            if (IsDisposed) return;
            if (e.ProcessFailedKind == CoreWebView2ProcessFailedKind.RenderProcessExited ||
                e.ProcessFailedKind == CoreWebView2ProcessFailedKind.RenderProcessUnresponsive ||
                e.ProcessFailedKind == CoreWebView2ProcessFailedKind.FrameRenderProcessExited)
            {
                tab.InternalPageLoaded = false;
                tab.ExpectingInternalRender = false;
                string recoverUrl = string.IsNullOrWhiteSpace(tab.CurrentUrl) ? "velto://start" : tab.CurrentUrl;
                BeginInvoke(async () =>
                {
                    if (!IsDisposed && _tabs.Contains(tab))
                    {
                        await NavigateTabAsync(tab, recoverUrl, pushHistory: false);
                    }
                });
            }
        };

        core.NavigationCompleted += async (_, args) =>
        {
            tab.IsLoading = false;
            tab.ExpectingInternalRender = false;
            string realUrl = core.Source ?? tab.CurrentUrl;
            bool isInternal = tab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) &&
                              (realUrl.StartsWith("about:", StringComparison.OrdinalIgnoreCase) ||
                               realUrl.StartsWith("data:", StringComparison.OrdinalIgnoreCase) ||
                               realUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase));

            // Render custom branded Velto-Browser error/404/SSL page instead of default Edge/Chromium errors
            if (!isInternal &&
                !realUrl.StartsWith("data:", StringComparison.OrdinalIgnoreCase) &&
                !realUrl.StartsWith("about:", StringComparison.OrdinalIgnoreCase) &&
                (!args.IsSuccess || (tab.LastMainFrameHttpStatus >= 400 && string.Equals(tab.LastMainFrameHttpUrl, tab.CurrentUrl, StringComparison.OrdinalIgnoreCase))))
            {
                bool isSsl = false;
                bool isNotFound = tab.LastMainFrameHttpStatus == 404;
                string codeLabel;
                string title;
                string message;
                if (tab.LastMainFrameHttpStatus >= 400)
                {
                    int sc = tab.LastMainFrameHttpStatus;
                    codeLabel = sc == 404 ? "404 NOT FOUND" : $"HTTP {sc}";
                    title = sc switch
                    {
                        404 => "This Page Isn't Here",
                        403 => "Access Denied",
                        401 => "Sign-In Required",
                        >= 500 => "Server Temporarily Unavailable",
                        _ => "Page Returned an Error"
                    };
                    message = sc == 404
                        ? "The requested page doesn't exist on this server anymore or the link may have moved."
                        : "Velto-Browser received an error response from this website. You can retry, switch VPN region, or return home.";
                }
                else
                {
                    var errStatus = args.WebErrorStatus;
                    isSsl = errStatus == CoreWebView2WebErrorStatus.CertificateCommonNameIsIncorrect ||
                            errStatus == CoreWebView2WebErrorStatus.CertificateExpired ||
                            errStatus == CoreWebView2WebErrorStatus.CertificateRevoked ||
                            errStatus == CoreWebView2WebErrorStatus.CertificateIsInvalid ||
                            errStatus == CoreWebView2WebErrorStatus.ClientCertificateContainsErrors;
                    codeLabel = isSsl ? "VELTO-SSL-01" : $"VELTO-{errStatus.ToString().ToUpperInvariant()}";
                    title = isSsl ? "Connection Not Secure" :
                        errStatus == CoreWebView2WebErrorStatus.HostNameNotResolved ? "Site Address Not Found" :
                        errStatus == CoreWebView2WebErrorStatus.Timeout ? "Connection Timed Out" :
                        "Unable to Open Page";
                    message = isSsl
                        ? "Velto Shield stopped loading this site because its security certificate could not be verified."
                        : "Velto-Browser couldn't reach this server. Check the address, your internet connection, or your active VPN relay.";
                }
                if (args.WebErrorStatus != CoreWebView2WebErrorStatus.OperationCanceled || tab.LastMainFrameHttpStatus >= 400)
                {
                    tab.LastMainFrameHttpStatus = 0;
                    tab.PageTitle = title;
                    core.NavigateToString(InternalPagesRenderer.BuildErrorPageHtml(tab.CurrentUrl, codeLabel, title, message, _settings.DarkMode, isSsl, isNotFound));
                    RefreshTabStrip();
                    if (ReferenceEquals(_activeTab, tab)) SyncToolbarFromActiveTab();
                    return;
                }
            }

            if (!isInternal && !realUrl.StartsWith("data:", StringComparison.OrdinalIgnoreCase) && !realUrl.StartsWith("about:", StringComparison.OrdinalIgnoreCase))
            {
                tab.InternalPageLoaded = false;
                tab.CurrentUrl = realUrl;
                tab.PageTitle = string.IsNullOrWhiteSpace(core.DocumentTitle) ? tab.CurrentUrl : core.DocumentTitle;
            }
            else if (tab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
            {
                tab.InternalPageLoaded = true;
                string r = InternalPagesRenderer.NormalizeRoute(tab.CurrentUrl);
                tab.PageTitle = InternalPagesRenderer.BuildPageTitle(r, tab.IsIncognito);
                if (_showUpdateModal)
                {
                    await SyncUpdateModalToInternalTabsAsync();
                }
                if (_pendingThemeStudioModal && ReferenceEquals(_activeTab, tab))
                {
                    _pendingThemeStudioModal = false;
                    await core.ExecuteScriptAsync("if(window.__openThemeStudio) window.__openThemeStudio();");
                }
                if (_pendingClearHistoryModal && ReferenceEquals(_activeTab, tab) && r == "history")
                {
                    _pendingClearHistoryModal = false;
                    await core.ExecuteScriptAsync("if(window.__openClearHistModal) window.__openClearHistModal();");
                }
                if (_pendingPackExtensionModal && ReferenceEquals(_activeTab, tab) && r == "extensions")
                {
                    _pendingPackExtensionModal = false;
                    string dirJson = InternalPagesRenderer.SerializeForScript(_pendingPackPrefillDir ?? "");
                    _pendingPackPrefillDir = null;
                    await core.ExecuteScriptAsync($"if(window.__openPackExtModal) window.__openPackExtModal({dirJson});");
                }
                if (!string.IsNullOrEmpty(_pendingEditExtensionId) && ReferenceEquals(_activeTab, tab) && r == "extensions")
                {
                    string idJson = InternalPagesRenderer.SerializeForScript(_pendingEditExtensionId);
                    _pendingEditExtensionId = null;
                    await core.ExecuteScriptAsync($"if(window.__openExtEditor) window.__openExtEditor({idJson});");
                }
                if (!string.IsNullOrEmpty(_pendingDetailsExtensionId) && ReferenceEquals(_activeTab, tab) && r == "extensions")
                {
                    string idJson = InternalPagesRenderer.SerializeForScript(_pendingDetailsExtensionId);
                    _pendingDetailsExtensionId = null;
                    await core.ExecuteScriptAsync($"if(window.__openExtDetails) window.__openExtDetails({idJson});");
                }
            }

            if (!tab.IsIncognito && tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                RecordHistory(tab.PageTitle, tab.CurrentUrl);
                await core.ExecuteScriptAsync(PasswordVaultManager.PasswordCaptureScript);
            }

            if (tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase) ||
                tab.CurrentUrl.StartsWith("file://", StringComparison.OrdinalIgnoreCase))
            {
                foreach (string script in ExtensionsEngine.BuildInjectionScripts(tab.CurrentUrl, _extensions, tab.IsIncognito))
                {
                    await core.ExecuteScriptAsync(script);
                }
            }

            RefreshTabStrip();
            if (ReferenceEquals(_activeTab, tab))
            {
                SyncToolbarFromActiveTab();
                UpdateBottomStatusPill(isInternal ? null : core.StatusBarText, false);
                if (_devToolsOpen) _ = RefreshDevToolsActiveViewAsync();
            }
        };

        core.WebMessageReceived += async (_, e) =>
        {
            try
            {
                string raw = e.TryGetWebMessageAsString();
                using var doc = JsonDocument.Parse(raw);
                await HandleWebMessageAsync(tab, doc.RootElement);
            }
            catch
            {
                // Ignore malformed messages safely
            }
        };

        await NavigateTabAsync(tab, initialUrl);
    }

    private async Task HandleWebMessageAsync(BrowserTabSession tab, JsonElement root)
    {
        string type = root.TryGetProperty("type", out var tEl) ? tEl.GetString() ?? "" : "";
        switch (type)
        {
            case "velto_error_action":
            {
                string action = GetStr(root, "action");
                string targetUrl = GetStr(root, "url", tab.CurrentUrl);
                if (action == "retry" && targetUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
                {
                    await NavigateTabAsync(tab, targetUrl, pushHistory: false);
                }
                else if (action == "back")
                {
                    if (tab.BackHistory.Count > 0)
                    {
                        string prev = tab.BackHistory.Pop();
                        await NavigateTabAsync(tab, prev, pushHistory: false);
                    }
                    else
                    {
                        await NavigateTabAsync(tab, "velto://start", pushHistory: false);
                    }
                }
                else if (action == "speedtest")
                {
                    await NavigateTabAsync(tab, "velto://speedtest");
                }
                else
                {
                    await NavigateTabAsync(tab, "velto://start");
                }
                break;
            }
            case "velto_pw_capture" when !tab.IsIncognito:
            {
                string user = GetStr(root, "username");
                string pass = GetStr(root, "password");
                string url = GetStr(root, "url", tab.CurrentUrl);
                HandleCapturedLogin(url, user, pass);
                break;
            }
            case "velto_pw_focus" when !tab.IsIncognito:
            {
                string url = GetStr(root, "url", tab.CurrentUrl);
                string domain = PasswordVaultManager.NormalizeDomain(url);
                if (!string.IsNullOrEmpty(domain) && tab.WebView.CoreWebView2 != null)
                {
                    if (!PasswordVaultManager.IsUnlocked)
                    {
                        await tab.WebView.CoreWebView2.ExecuteScriptAsync(
                            PasswordVaultManager.BuildInlineAutofillBannerScript(domain, new List<SavedPasswordEntry>(), vaultLocked: true, useSystemLock: PasswordVaultManager.UseSystemLock));
                    }
                    else
                    {
                        var matches = PasswordVaultManager.FindMatchingCredentials(_passwords, url);
                        if (matches.Count > 0)
                        {
                            await tab.WebView.CoreWebView2.ExecuteScriptAsync(
                                PasswordVaultManager.BuildInlineAutofillBannerScript(domain, matches, vaultLocked: false, useSystemLock: PasswordVaultManager.UseSystemLock));
                        }
                    }
                }
                break;
            }
            case "velto_pw_autofill_pick" when !tab.IsIncognito:
            {
                if (!PasswordVaultManager.IsUnlocked)
                {
                    await OpenOrFocusInternalTabAsync("velto://passwords");
                    break;
                }
                string pwId = GetStr(root, "id");
                var match = _passwords.FirstOrDefault(p => p.Id == pwId);
                if (match != null && tab.WebView.CoreWebView2 != null)
                {
                    await tab.WebView.CoreWebView2.ExecuteScriptAsync(
                        PasswordVaultManager.BuildAutofillScript(match.Username, match.Password));
                }
                break;
            }
            case "velto_pw_unlock_system":
            {
                if (PasswordVaultManager.IsUnlocked)
                {
                    _passwords.Clear();
                    _passwords.AddRange(PasswordVaultManager.LoadPasswords());
                    if (tab.WebView.CoreWebView2 != null)
                    {
                        _ = tab.WebView.CoreWebView2.ExecuteScriptAsync(
                            "var b=document.getElementById('velto-inline-autofill-bar');if(b)b.remove();");
                    }
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                    break;
                }
                if (_isVerifyingSystemLock || PasswordVaultManager.IsVerificationInProgress) break;
                _isVerifyingSystemLock = true;
                try
                {
                    var (ok, statusMsg) = await PasswordVaultManager.UnlockWithSystemLockDetailedAsync(Handle);
                    if (ok)
                    {
                        _passwords.Clear();
                        _passwords.AddRange(PasswordVaultManager.LoadPasswords());
                        if (tab.WebView.CoreWebView2 != null)
                        {
                            _ = tab.WebView.CoreWebView2.ExecuteScriptAsync(
                                "var b=document.getElementById('velto-inline-autofill-bar');if(b)b.remove();");
                        }
                        SyncToolbarFromActiveTab();
                        await PushStateToOpenInternalTabsAsync();
                        await ShowWebToastAsync(tab, statusMsg);
                        if (_authSession != null && !IsIncognitoWindow)
                        {
                            _ = RunCloudSyncAsync();
                        }
                    }
                    else
                    {
                        await PushStateToOpenInternalTabsAsync();
                        await ShowWebToastAsync(tab, statusMsg);
                    }
                }
                finally
                {
                    _isVerifyingSystemLock = false;
                }
                break;
            }
            case "velto_pw_toggle_system_lock":
            {
                bool enabled = root.TryGetProperty("enabled", out var enEl) && enEl.ValueKind == JsonValueKind.True;
                if (_isVerifyingSystemLock || PasswordVaultManager.IsVerificationInProgress || PasswordVaultManager.UseSystemLock == enabled)
                {
                    await PushStateToOpenInternalTabsAsync();
                    break;
                }
                if (PasswordVaultManager.HasVerifiedSystemLockThisSession)
                {
                    PasswordVaultManager.SetUseSystemLock(enabled);
                    if (!enabled && !PasswordVaultManager.HasMasterPin)
                    {
                        _passwords.Clear();
                        _passwords.AddRange(PasswordVaultManager.LoadPasswords());
                    }
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, enabled
                        ? "Windows Lock protection enabled"
                        : "Windows Lock protection disabled");
                    break;
                }
                _isVerifyingSystemLock = true;
                try
                {
                    if (enabled)
                    {
                        var (ok, statusMsg) = await PasswordVaultManager.VerifySystemLockDetailedAsync(
                            Handle,
                            "Velto-Browser System Lock",
                            "Verify Windows Hello, fingerprint, PIN, or Windows password to protect your Password Vault.");
                        if (ok)
                        {
                            PasswordVaultManager.SetUseSystemLock(true);
                            await ShowWebToastAsync(tab, $"Windows Lock protection enabled ({statusMsg})");
                        }
                        else
                        {
                            await ShowWebToastAsync(tab, statusMsg);
                        }
                    }
                    else
                    {
                        var (ok, statusMsg) = await PasswordVaultManager.VerifySystemLockDetailedAsync(
                            Handle,
                            "Velto-Browser System Lock",
                            "Verify Windows Hello, fingerprint, PIN, or Windows password to turn off system lock protection.");
                        if (ok)
                        {
                            PasswordVaultManager.SetUseSystemLock(false);
                            await ShowWebToastAsync(tab, "Windows Lock protection disabled");
                        }
                        else
                        {
                            await ShowWebToastAsync(tab, statusMsg);
                        }
                    }
                }
                finally
                {
                    _isVerifyingSystemLock = false;
                }
                SyncToolbarFromActiveTab();
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_search":
            {
                string q = GetStr(root, "query");
                string resolved = VeltoStorage.ResolveOmniboxInput(q, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
                await NavigateTabAsync(tab, resolved);
                PersistSessionTabsNow();
                break;
            }
            case "velto_ai_ask":
            case "velto_ai_web_lookup":
            {
                string q = GetStr(root, "query");
                bool webOnly = string.Equals(type, "velto_ai_web_lookup", StringComparison.Ordinal);
                _ = Task.Run(async () =>
                {
                    var result = webOnly
                        ? await FreeAiService.LookupLiveWebAsync(q)
                        : await FreeAiService.AskAsync(q);
                    if (IsDisposed || !IsHandleCreated) return;
                    BeginInvoke(async () =>
                    {
                        if (tab.WebView.CoreWebView2 == null) return;
                        string json = InternalPagesRenderer.SerializeForScript(new
                        {
                            ok = result.Ok,
                            text = result.Text,
                            engine = result.Engine,
                            followUps = result.FollowUps
                        });
                        await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoReceiveAi) window.veltoReceiveAi({json});");
                    });
                });
                break;
            }
            case "velto_search_suggest":
            {
                string q = GetStr(root, "query");
                if (!_settings.SearchSuggestionsEnabled)
                {
                    if (tab.WebView.CoreWebView2 != null)
                        await tab.WebView.CoreWebView2.ExecuteScriptAsync("if(window.veltoReceiveSuggestions) window.veltoReceiveSuggestions([]);");
                    break;
                }
                var items = await BuildUnifiedSearchSuggestionsAsync(q, includeWeb: true, CancellationToken.None);
                string payloadJson = InternalPagesRenderer.SerializeForScript(items);
                if (tab.WebView.CoreWebView2 != null)
                {
                    await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoReceiveSuggestions) window.veltoReceiveSuggestions({payloadJson});");
                }
                break;
            }
            case "velto_nav":
            {
                string target = GetStr(root, "url");
                if (!string.IsNullOrWhiteSpace(target)) await NavigateTabAsync(tab, target);
                break;
            }
            case "velto_nav_new_tab":
            {
                string target = GetStr(root, "url");
                if (!string.IsNullOrWhiteSpace(target)) await CreateTabAsync(target, tab.IsIncognito);
                break;
            }
            case "velto_copy":
            {
                string txt = GetStr(root, "text");
                if (!string.IsNullOrEmpty(txt)) Clipboard.SetText(txt);
                break;
            }
            case "velto_toggle_theme":
                ToggleDarkMode();
                break;

            case "velto_theme_select":
            {
                string themeId = GetStr(root, "themeId", "aurora").Trim().ToLowerInvariant();
                _settings.ThemeId = themeId;
                _settings.DarkMode = themeId != "daylight";
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                ApplyThemePalette();
                RebuildBookmarksBar();
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_layout_select":
            {
                string layoutId = GetStr(root, "uiLayoutId", "glass").Trim().ToLowerInvariant();
                if (layoutId is "glass" or "zen" or "cockpit" or "classic")
                {
                    _settings.UiLayoutId = layoutId;
                    VeltoStorage.SaveSettings(_settings);
                    _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                    ApplyUiLayoutChrome();
                    await PushStateToOpenInternalTabsAsync();
                }
                break;
            }
            case "velto_theme_upload_image":
            {
                using var ofd = new OpenFileDialog
                {
                    Title = "Choose Background Image for Velto Theme",
                    Filter = "Image Files (*.png;*.jpg;*.jpeg;*.webp;*.bmp)|*.png;*.jpg;*.jpeg;*.webp;*.bmp|All Files (*.*)|*.*"
                };
                if (ofd.ShowDialog(this) == DialogResult.OK)
                {
                    var (ok, savedFile, err) = VeltoWallpaperManager.SaveUploadedWallpaper(ofd.FileName);
                    if (ok)
                    {
                        _settings.CustomWallpaperFile = savedFile;
                        _settings.ThemeId = "custom";
                        _settings.DarkMode = true;
                        VeltoStorage.SaveSettings(_settings);
                        _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                        ApplyThemePalette();
                        RebuildBookmarksBar();
                        await PushStateToOpenInternalTabsAsync();
                        await ShowWebToastAsync(tab, "Custom theme image uploaded & applied!");
                    }
                    else
                    {
                        await ShowWebToastAsync(tab, "Could not load image: " + err);
                    }
                }
                break;
            }
            case "velto_theme_pick_wallpaper":
            {
                string fileName = GetStr(root, "fileName");
                if (!string.IsNullOrWhiteSpace(fileName))
                {
                    _settings.CustomWallpaperFile = fileName;
                    _settings.ThemeId = "custom";
                    _settings.DarkMode = true;
                    VeltoStorage.SaveSettings(_settings);
                    _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                    ApplyThemePalette();
                    RebuildBookmarksBar();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, "Wallpaper applied");
                }
                break;
            }
            case "velto_theme_delete_wallpaper":
            {
                string fileName = GetStr(root, "fileName");
                VeltoWallpaperManager.DeleteWallpaper(fileName);
                if (string.Equals(_settings.CustomWallpaperFile, fileName, StringComparison.OrdinalIgnoreCase))
                {
                    _settings.CustomWallpaperFile = VeltoStorage.ListUploadedWallpapers().FirstOrDefault() ?? "";
                    if (string.IsNullOrEmpty(_settings.CustomWallpaperFile) && _settings.ThemeId == "custom")
                    {
                        _settings.ThemeId = "aurora";
                    }
                    VeltoStorage.SaveSettings(_settings);
                    _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                    ApplyThemePalette();
                    RebuildBookmarksBar();
                }
                await PushStateToOpenInternalTabsAsync();
                break;
            }

            case "velto_bm_add":
            {
                string url = GetStr(root, "url");
                string title = GetStr(root, "title");
                if (!string.IsNullOrWhiteSpace(url))
                {
                    if (!url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                        !url.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                    {
                        url = "https://" + url;
                    }
                    var newBm = new BookmarkEntry
                    {
                        Title = string.IsNullOrWhiteSpace(title) ? PasswordVaultManager.NormalizeDomain(url) : title.Trim(),
                        Url = url.Trim()
                    };
                    _bookmarks.Insert(0, newBm);
                    VeltoStorage.SaveBookmarks(_bookmarks);
                    _cloudSync.PushBookmarkUpsert(_authSession, newBm);
                    RebuildBookmarksBar();
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                }
                break;
            }
            case "velto_bm_edit":
            {
                string id = GetStr(root, "id");
                string url = GetStr(root, "url");
                string title = GetStr(root, "title");
                var bm = _bookmarks.FirstOrDefault(b => b.Id == id);
                if (bm != null && !string.IsNullOrWhiteSpace(url))
                {
                    if (!url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                        !url.StartsWith("https://", StringComparison.OrdinalIgnoreCase) &&
                        !url.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
                    {
                        url = "https://" + url;
                    }
                    bm.Url = url.Trim();
                    bm.Title = string.IsNullOrWhiteSpace(title) ? PasswordVaultManager.NormalizeDomain(bm.Url) : title.Trim();
                    VeltoStorage.SaveBookmarks(_bookmarks);
                    _cloudSync.PushBookmarkUpsert(_authSession, bm);
                    RebuildBookmarksBar();
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                }
                break;
            }
            case "velto_bm_delete":
            {
                string id = GetStr(root, "id");
                _bookmarks.RemoveAll(b => b.Id == id);
                VeltoStorage.SaveBookmarks(_bookmarks);
                _cloudSync.DeleteSubDocument(_authSession, "bookmarks", id);
                RebuildBookmarksBar();
                SyncToolbarFromActiveTab();
                await PushStateToOpenInternalTabsAsync();
                break;
            }

            case "velto_pw_set_pin":
            {
                string pin = GetStr(root, "pin");
                if (PasswordVaultManager.SetMasterPin(pin))
                {
                    await PushStateToOpenInternalTabsAsync();
                    SyncToolbarFromActiveTab();
                    await ShowWebToastAsync(tab, "Vault Master PIN enabled (AES-256-GCM protected)");
                }
                else
                {
                    await ShowWebToastAsync(tab, "PIN must be at least 4 characters");
                }
                break;
            }
            case "velto_pw_unlock":
            {
                string pin = GetStr(root, "pin");
                if (PasswordVaultManager.UnlockWithPin(pin))
                {
                    _passwords.Clear();
                    _passwords.AddRange(PasswordVaultManager.LoadPasswords());
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, "Password Vault unlocked");
                    if (_authSession != null && !IsIncognitoWindow)
                    {
                        _ = RunCloudSyncAsync();
                    }
                }
                else
                {
                    await ShowWebToastAsync(tab, "Incorrect Vault PIN");
                }
                break;
            }
            case "velto_pw_lock":
            {
                PasswordVaultManager.LockVault();
                _passwords.Clear();
                SyncToolbarFromActiveTab();
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, "Vault locked");
                break;
            }
            case "velto_pw_remove_pin":
            {
                string pin = GetStr(root, "pin");
                if (PasswordVaultManager.RemoveMasterPin(pin))
                {
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, "Vault Master PIN removed");
                }
                else
                {
                    await ShowWebToastAsync(tab, "Incorrect current PIN");
                }
                break;
            }
            case "velto_pw_upsert":
            {
                if (!PasswordVaultManager.IsUnlocked)
                {
                    await ShowWebToastAsync(tab, "Unlock Vault first");
                    break;
                }
                string? id = root.TryGetProperty("id", out var idEl) && idEl.ValueKind == JsonValueKind.String ? idEl.GetString() : null;
                string siteName = GetStr(root, "siteName");
                string siteUrl = GetStr(root, "siteUrl");
                string user = GetStr(root, "username");
                string pass = GetStr(root, "password");
                string notes = GetStr(root, "notes");
                if (string.IsNullOrWhiteSpace(pass)) break;

                if (!siteUrl.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
                    !siteUrl.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
                {
                    siteUrl = "https://" + (string.IsNullOrWhiteSpace(siteUrl) ? siteName : siteUrl);
                }

                var ex = !string.IsNullOrEmpty(id) ? _passwords.FirstOrDefault(p => p.Id == id) : null;
                SavedPasswordEntry savedPw;
                if (ex != null)
                {
                    ex.SiteName = string.IsNullOrWhiteSpace(siteName) ? PasswordVaultManager.NormalizeDomain(siteUrl) : siteName.Trim();
                    ex.SiteUrl = siteUrl.Trim();
                    ex.Username = user.Trim();
                    ex.Password = pass;
                    ex.Notes = notes.Trim();
                    ex.UpdatedAt = DateTime.Now.ToString("MMM d, yyyy");
                    savedPw = ex;
                }
                else
                {
                    savedPw = new SavedPasswordEntry
                    {
                        SiteName = string.IsNullOrWhiteSpace(siteName) ? PasswordVaultManager.NormalizeDomain(siteUrl) : siteName.Trim(),
                        SiteUrl = siteUrl.Trim(),
                        Username = user.Trim(),
                        Password = pass,
                        Notes = notes.Trim()
                    };
                    _passwords.Insert(0, savedPw);
                }
                PasswordVaultManager.SavePasswords(_passwords);
                _cloudSync.PushPasswordUpsert(_authSession, savedPw);
                SyncToolbarFromActiveTab();
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_pw_delete":
            {
                if (!PasswordVaultManager.IsUnlocked)
                {
                    await ShowWebToastAsync(tab, "Unlock Vault first");
                    break;
                }
                string id = GetStr(root, "id");
                _passwords.RemoveAll(p => p.Id == id);
                PasswordVaultManager.SavePasswords(_passwords);
                _cloudSync.DeleteSubDocument(_authSession, "passwords", id);
                SyncToolbarFromActiveTab();
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_pw_import_csv":
            {
                if (!PasswordVaultManager.IsUnlocked)
                {
                    await ShowWebToastAsync(tab, "Unlock Vault first");
                    break;
                }
                using var ofd = new OpenFileDialog { Filter = "Chrome Passwords CSV (*.csv)|*.csv|All Files (*.*)|*.*" };
                if (ofd.ShowDialog(this) == DialogResult.OK)
                {
                    var imported = PasswordVaultManager.ParseChromeCsv(File.ReadAllText(ofd.FileName));
                    var keys = _passwords.Select(x => $"{PasswordVaultManager.NormalizeDomain(x.SiteUrl)}|{x.Username.ToLowerInvariant()}").ToHashSet();
                    int count = 0;
                    foreach (var item in imported)
                    {
                        if (keys.Add($"{PasswordVaultManager.NormalizeDomain(item.SiteUrl)}|{item.Username.ToLowerInvariant()}"))
                        {
                            _passwords.Insert(0, item);
                            _cloudSync.PushPasswordUpsert(_authSession, item);
                            count++;
                        }
                    }
                    PasswordVaultManager.SavePasswords(_passwords);
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, $"Imported {count} password(s) from CSV");
                }
                break;
            }
            case "velto_pw_export_csv":
            {
                if (!PasswordVaultManager.IsUnlocked)
                {
                    await ShowWebToastAsync(tab, "Unlock Vault first");
                    break;
                }
                using var sfd = new SaveFileDialog { Filter = "Chrome Passwords CSV (*.csv)|*.csv", FileName = "velto_passwords.csv" };
                if (sfd.ShowDialog(this) == DialogResult.OK)
                {
                    File.WriteAllText(sfd.FileName, PasswordVaultManager.ExportChromeCsv(_passwords));
                    await ShowWebToastAsync(tab, "Exported passwords CSV");
                }
                break;
            }
            case "velto_backup_export":
            {
                string passphrase = GetStr(root, "passphrase");
                bool incBm = !root.TryGetProperty("includeBookmarks", out var bmEl) || bmEl.ValueKind != JsonValueKind.False;
                bool incHist = !root.TryGetProperty("includeHistory", out var histEl) || histEl.ValueKind != JsonValueKind.False;
                bool incPw = !root.TryGetProperty("includePasswords", out var pwEl) || pwEl.ValueKind != JsonValueKind.False;

                if (passphrase.Length < 6)
                {
                    await ShowWebToastAsync(tab, "Passphrase must be at least 6 characters");
                    break;
                }
                if (incPw && !PasswordVaultManager.IsUnlocked)
                {
                    await ShowWebToastAsync(tab, "Unlock Password Vault first to include passwords in backup");
                    break;
                }
                if (!incBm && !incHist && !incPw)
                {
                    await ShowWebToastAsync(tab, "Select at least one category to back up");
                    break;
                }

                string defaultName = $"velto-backup-{DateTime.Now:yyyy-MM-dd}.json";
                using var sfd = new SaveFileDialog
                {
                    Filter = "Velto Encrypted Backup (*.json)|*.json|All Files (*.*)|*.*",
                    FileName = defaultName,
                    Title = "Save Encrypted Velto Backup"
                };
                if (sfd.ShowDialog(this) == DialogResult.OK)
                {
                    try
                    {
                        string encryptedJson = VeltoBackupService.ExportEncryptedJson(
                            passphrase,
                            _authSession?.Email ?? "",
                            _bookmarks,
                            _history,
                            _passwords,
                            includeBookmarks: incBm,
                            includeHistory: incHist,
                            includePasswords: incPw);
                        File.WriteAllText(sfd.FileName, encryptedJson, System.Text.Encoding.UTF8);
                        int bmCnt = incBm ? _bookmarks.Count : 0;
                        int hCnt = incHist ? _history.Count : 0;
                        int pCnt = incPw ? _passwords.Count : 0;
                        await ShowWebToastAsync(tab, $"Saved AES-256 encrypted backup ({bmCnt} bookmarks, {hCnt} history, {pCnt} passwords)");
                    }
                    catch (Exception ex)
                    {
                        await ShowWebToastAsync(tab, $"Backup export failed: {ex.Message}");
                    }
                }
                break;
            }
            case "velto_backup_import":
            {
                string passphrase = GetStr(root, "passphrase");
                if (string.IsNullOrEmpty(passphrase))
                {
                    await ShowWebToastAsync(tab, "Enter your backup passphrase first");
                    break;
                }
                using var ofd = new OpenFileDialog
                {
                    Filter = "Velto Encrypted Backup (*.json)|*.json|All Files (*.*)|*.*",
                    Title = "Restore Encrypted Velto Backup"
                };
                if (ofd.ShowDialog(this) == DialogResult.OK)
                {
                    try
                    {
                        string rawJson = File.ReadAllText(ofd.FileName, System.Text.Encoding.UTF8);
                        var payload = VeltoBackupService.DecryptEncryptedJson(rawJson, passphrase);

                        int addedBm = 0;
                        var bmUrls = _bookmarks.Select(b => b.Url.Trim().ToLowerInvariant()).ToHashSet();
                        foreach (var b in payload.Bookmarks)
                        {
                            if (string.IsNullOrWhiteSpace(b.Url)) continue;
                            string norm = b.Url.Trim();
                            if (bmUrls.Add(norm.ToLowerInvariant()))
                            {
                                var entry = new BookmarkEntry
                                {
                                    Id = string.IsNullOrWhiteSpace(b.Id) ? Guid.NewGuid().ToString("N")[..8] : b.Id,
                                    Title = string.IsNullOrWhiteSpace(b.Title) ? PasswordVaultManager.NormalizeDomain(norm) : b.Title.Trim(),
                                    Url = norm,
                                    CreatedAt = string.IsNullOrWhiteSpace(b.CreatedAt) ? DateTime.Now.ToString("MMM d, yyyy") : b.CreatedAt
                                };
                                _bookmarks.Add(entry);
                                _cloudSync.PushBookmarkUpsert(_authSession, entry);
                                addedBm++;
                            }
                        }
                        if (addedBm > 0)
                        {
                            VeltoStorage.SaveBookmarks(_bookmarks);
                            RebuildBookmarksBar();
                        }

                        int addedHist = 0;
                        var histKeys = _history.Select(h => $"{h.Url.Trim().ToLowerInvariant()}|{h.VisitedAtMs}").ToHashSet();
                        foreach (var h in payload.History)
                        {
                            if (string.IsNullOrWhiteSpace(h.Url)) continue;
                            long ms = h.VisitedAtMs > 0 ? h.VisitedAtMs : DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                            string url = h.Url.Trim();
                            if (histKeys.Add($"{url.ToLowerInvariant()}|{ms}"))
                            {
                                var entry = new HistoryEntry
                                {
                                    Id = string.IsNullOrWhiteSpace(h.Id) ? Guid.NewGuid().ToString("N")[..8] : h.Id,
                                    Title = string.IsNullOrWhiteSpace(h.Title) ? url : h.Title.Trim(),
                                    Url = url,
                                    VisitedAt = !string.IsNullOrWhiteSpace(h.VisitedAt) ? h.VisitedAt : (!string.IsNullOrWhiteSpace(h.TimeLabel) ? h.TimeLabel : DateTime.Now.ToString("MMM d, h:mm tt")),
                                    VisitedAtMs = ms,
                                    GroupName = HistoryEntry.NormalizeGroupName(h.Group, ms),
                                    Domain = string.IsNullOrWhiteSpace(h.Domain) ? HistoryEntry.ExtractDomain(url) : h.Domain
                                };
                                _history.Add(entry);
                                _cloudSync.PushHistoryCreate(_authSession, entry);
                                addedHist++;
                            }
                        }
                        if (addedHist > 0)
                        {
                            _history.Sort((a, b) => b.VisitedAtMs.CompareTo(a.VisitedAtMs));
                            if (_history.Count > 300) _history.RemoveRange(300, _history.Count - 300);
                            VeltoStorage.SaveHistory(_history);
                        }

                        int addedPw = 0;
                        bool skippedLockedPw = false;
                        if (payload.Passwords.Count > 0)
                        {
                            if (!PasswordVaultManager.IsUnlocked)
                            {
                                skippedLockedPw = true;
                            }
                            else
                            {
                                var pwKeys = _passwords.Select(x => $"{PasswordVaultManager.NormalizeDomain(x.SiteUrl)}|{x.Username.ToLowerInvariant()}").ToHashSet();
                                foreach (var p in payload.Passwords)
                                {
                                    if (string.IsNullOrWhiteSpace(p.Password) && string.IsNullOrWhiteSpace(p.Username)) continue;
                                    string siteUrl = string.IsNullOrWhiteSpace(p.SiteUrl) ? $"https://{p.SiteName}" : p.SiteUrl.Trim();
                                    string key = $"{PasswordVaultManager.NormalizeDomain(siteUrl)}|{p.Username.Trim().ToLowerInvariant()}";
                                    if (pwKeys.Add(key))
                                    {
                                        var entry = new SavedPasswordEntry
                                        {
                                            Id = string.IsNullOrWhiteSpace(p.Id) ? "pw_" + Guid.NewGuid().ToString("N")[..8] : p.Id,
                                            SiteName = string.IsNullOrWhiteSpace(p.SiteName) ? PasswordVaultManager.NormalizeDomain(siteUrl) : p.SiteName.Trim(),
                                            SiteUrl = siteUrl,
                                            Username = p.Username.Trim(),
                                            Password = p.Password,
                                            Notes = p.Notes?.Trim() ?? "",
                                            UpdatedAt = string.IsNullOrWhiteSpace(p.UpdatedAt) ? DateTime.Now.ToString("MMM d, yyyy") : p.UpdatedAt
                                        };
                                        _passwords.Insert(0, entry);
                                        _cloudSync.PushPasswordUpsert(_authSession, entry);
                                        addedPw++;
                                    }
                                }
                                if (addedPw > 0)
                                {
                                    PasswordVaultManager.SavePasswords(_passwords);
                                }
                            }
                        }

                        SyncToolbarFromActiveTab();
                        await PushStateToOpenInternalTabsAsync();
                        string msg = skippedLockedPw
                            ? $"Restored {addedBm} bookmarks, {addedHist} history (unlock Vault to import {payload.Passwords.Count} passwords)"
                            : $"Restored {addedBm} bookmarks, {addedHist} history, {addedPw} passwords";
                        await ShowWebToastAsync(tab, msg);
                    }
                    catch (Exception ex)
                    {
                        await ShowWebToastAsync(tab, ex.Message);
                    }
                }
                break;
            }

            case "velto_ext_toggle":
            {
                string id = GetStr(root, "id");
                bool enabled = root.TryGetProperty("enabled", out var en) && en.GetBoolean();
                var ext = _extensions.FirstOrDefault(x => x.Id == id);
                if (ext != null)
                {
                    ext.Enabled = enabled;
                    await SetNativeBrowserExtensionEnabledAsync(tab.WebView.CoreWebView2, ext.RuntimeExtensionId, enabled);
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, ext);
                    if (string.Equals(ext.Id, "ext_adblock", StringComparison.OrdinalIgnoreCase))
                    {
                        _settings.AdBlockerEnabled = enabled;
                        VeltoStorage.SaveSettings(_settings);
                        _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                    }
                    else if (string.Equals(ext.Id, "ext_youtube_total_adblock", StringComparison.OrdinalIgnoreCase))
                    {
                        _settings.YouTubeAdBlockEnabled = enabled;
                        VeltoStorage.SaveSettings(_settings);
                        _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                    }
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                }
                break;
            }
            case "velto_ext_pin":
            {
                string id = GetStr(root, "id");
                bool pinned = root.TryGetProperty("pinned", out var pEl) && pEl.ValueKind == JsonValueKind.True;
                var ext = _extensions.FirstOrDefault(x => x.Id == id);
                if (ext != null)
                {
                    ext.PinnedToToolbar = pinned;
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, ext);
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                }
                break;
            }
            case "velto_ext_update_prefs":
            {
                string id = GetStr(root, "id");
                var ext = _extensions.FirstOrDefault(x => x.Id == id);
                if (ext != null)
                {
                    if (root.TryGetProperty("allowInIncognito", out var incEl) &&
                        (incEl.ValueKind == JsonValueKind.True || incEl.ValueKind == JsonValueKind.False))
                    {
                        ext.AllowInIncognito = incEl.GetBoolean();
                    }
                    if (root.TryGetProperty("allowFileUrls", out var fileEl) &&
                        (fileEl.ValueKind == JsonValueKind.True || fileEl.ValueKind == JsonValueKind.False))
                    {
                        ext.AllowFileUrls = fileEl.GetBoolean();
                    }
                    if (root.TryGetProperty("siteAccessMode", out var saEl) && saEl.ValueKind == JsonValueKind.String)
                    {
                        string mode = (saEl.GetString() ?? "all").Trim().ToLowerInvariant();
                        if (mode is "all" or "specific" or "click") ext.SiteAccessMode = mode;
                    }
                    if (root.TryGetProperty("urlPattern", out var patEl) && patEl.ValueKind == JsonValueKind.String)
                    {
                        string pat = (patEl.GetString() ?? "*").Trim();
                        ext.UrlPattern = string.IsNullOrEmpty(pat) ? "*" : pat;
                    }
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, ext);
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                }
                break;
            }
            case "velto_ext_open_details":
            {
                string id = GetStr(root, "id");
                if (!string.IsNullOrWhiteSpace(id)) await OpenExtensionDetailsAsync(id);
                break;
            }
            case "velto_ext_dev_mode":
            {
                bool enabled = root.TryGetProperty("enabled", out var en) && en.GetBoolean();
                _settings.ExtensionDeveloperMode = enabled;
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_ext_load_unpacked":
            {
                string requestedPath = GetStr(root, "folderPath");
                string? chosenPath = string.IsNullOrWhiteSpace(requestedPath) ? null : requestedPath;
                if (chosenPath == null)
                {
                    using var fbd = new FolderBrowserDialog
                    {
                        Description = "Select unpacked Chrome extension folder (containing manifest.json)",
                        UseDescriptionForTitle = true,
                        ShowNewFolderButton = false
                    };
                    if (fbd.ShowDialog(this) != DialogResult.OK) break;
                    chosenPath = fbd.SelectedPath;
                }

                var (ok, ext, err) = ExtensionsEngine.ParseUnpackedFolder(chosenPath);
                if (!ok || ext == null)
                {
                    await ShowWebToastAsync(tab, string.IsNullOrWhiteSpace(err) ? "Could not load unpacked extension" : err);
                    break;
                }

                var existingPrev = _extensions.FirstOrDefault(x =>
                    x.IsUnpacked &&
                    string.Equals(x.LocalFolderPath, ext.LocalFolderPath, StringComparison.OrdinalIgnoreCase));
                ext.PinnedToToolbar = existingPrev?.PinnedToToolbar ?? true;

                string runtimeNote = "";
                if (tab.WebView.CoreWebView2 != null)
                {
                    try
                    {
                        if (existingPrev != null && !string.IsNullOrWhiteSpace(existingPrev.RuntimeExtensionId))
                        {
                            await RemoveNativeBrowserExtensionAsync(tab.WebView.CoreWebView2, existingPrev.RuntimeExtensionId);
                        }

                        var nativeExt = await tab.WebView.CoreWebView2.Profile.AddBrowserExtensionAsync(ext.LocalFolderPath);
                        ext.RuntimeExtensionId = nativeExt.Id;
                        ext.SourceLabel = "Unpacked (Chromium Runtime)";
                        if (string.IsNullOrWhiteSpace(ext.Name) && !string.IsNullOrWhiteSpace(nativeExt.Name))
                        {
                            ext.Name = nativeExt.Name;
                        }
                    }
                    catch (Exception ex)
                    {
                        runtimeNote = $" (Script fallback: {ex.Message})";
                    }
                }

                _extensions.RemoveAll(e =>
                    e.Id == ext.Id ||
                    (e.IsUnpacked && string.Equals(e.LocalFolderPath, ext.LocalFolderPath, StringComparison.OrdinalIgnoreCase)));
                _extensions.Add(ext);
                VeltoStorage.SaveExtensions(_extensions);
                _cloudSync.PushExtensionUpsert(_authSession, ext);
                RebuildPinnedExtensionsToolbar();
                _extensionsPopover?.RefreshList();
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, $"Loaded unpacked: {ext.Name} v{ext.Version}{runtimeNote}");
                break;
            }
            case "velto_ext_reload_unpacked":
            {
                string id = GetStr(root, "id");
                var ext = _extensions.FirstOrDefault(e => e.Id == id && e.IsUnpacked);
                if (ext == null || string.IsNullOrWhiteSpace(ext.LocalFolderPath)) break;
                var (ok, refreshed, err) = await ReloadUnpackedExtensionCoreAsync(tab.WebView.CoreWebView2, ext);
                if (ok && refreshed != null)
                {
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, refreshed);
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, $"Reloaded {refreshed.Name} v{refreshed.Version}");
                }
                else
                {
                    await ShowWebToastAsync(tab, string.IsNullOrWhiteSpace(err) ? "Reload failed" : err);
                }
                break;
            }
            case "velto_ext_reload_all_unpacked":
            {
                var unpackedList = _extensions.Where(e => e.IsUnpacked && !string.IsNullOrWhiteSpace(e.LocalFolderPath)).ToList();
                if (unpackedList.Count == 0)
                {
                    await ShowWebToastAsync(tab, "No unpacked extensions loaded yet");
                    break;
                }
                int okCount = 0;
                foreach (var ext in unpackedList)
                {
                    var (ok, _, _) = await ReloadUnpackedExtensionCoreAsync(tab.WebView.CoreWebView2, ext);
                    if (ok) okCount++;
                }
                VeltoStorage.SaveExtensions(_extensions);
                RebuildPinnedExtensionsToolbar();
                _extensionsPopover?.RefreshList();
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, $"Reloaded {okCount} unpacked extension(s)");
                break;
            }
            case "velto_ext_open_page":
            {
                string runtimeId = GetStr(root, "runtimeId");
                string relPath = GetStr(root, "relPath").TrimStart('/', '\\');
                if (string.IsNullOrWhiteSpace(runtimeId) || string.IsNullOrWhiteSpace(relPath))
                {
                    await ShowWebToastAsync(tab, "Extension page unavailable — load extension into Chromium Runtime first");
                    break;
                }
                await CreateTabAsync($"chrome-extension://{runtimeId}/{relPath}", incognito: tab.IsIncognito);
                break;
            }
            case "velto_ext_browse_pack_dir":
            {
                using var fbd = new FolderBrowserDialog
                {
                    Description = "Select extension root directory to pack (containing manifest.json)",
                    UseDescriptionForTitle = true,
                    ShowNewFolderButton = false
                };
                if (fbd.ShowDialog(this) == DialogResult.OK && tab.WebView.CoreWebView2 != null)
                {
                    string pathJson = InternalPagesRenderer.SerializeForScript(fbd.SelectedPath);
                    await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoSetPackField) window.veltoSetPackField('dir', {pathJson});");
                }
                break;
            }
            case "velto_ext_browse_pack_pem":
            {
                using var ofd = new OpenFileDialog
                {
                    Title = "Select Existing Private Key (.pem) — Optional",
                    Filter = "PEM Private Key (*.pem)|*.pem|All Files (*.*)|*.*"
                };
                if (ofd.ShowDialog(this) == DialogResult.OK && tab.WebView.CoreWebView2 != null)
                {
                    string pathJson = InternalPagesRenderer.SerializeForScript(ofd.FileName);
                    await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoSetPackField) window.veltoSetPackField('pem', {pathJson});");
                }
                break;
            }
            case "velto_ext_pack":
            {
                string rootDir = GetStr(root, "rootDir");
                string pemPath = GetStr(root, "pemPath");
                bool alsoZip = !root.TryGetProperty("alsoZip", out var zipEl) || zipEl.ValueKind != JsonValueKind.False;
                var packRes = await ExtensionsEngine.PackExtensionAsync(rootDir, pemPath, alsoZip);
                if (tab.WebView.CoreWebView2 != null)
                {
                    string resJson = InternalPagesRenderer.SerializeForScript(packRes);
                    await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoShowPackResult) window.veltoShowPackResult({resJson});");
                }
                if (packRes.Success)
                {
                    await ShowWebToastAsync(tab, $"Packed {packRes.ExtensionName} (.crx + .pem)");
                }
                else
                {
                    await ShowWebToastAsync(tab, packRes.Error);
                }
                break;
            }
            case "velto_ext_import_crx_path":
            {
                string filePath = GetStr(root, "filePath");
                if (string.IsNullOrWhiteSpace(filePath) || !File.Exists(filePath))
                {
                    await ShowWebToastAsync(tab, "Packed file not found on disk");
                    break;
                }
                var (ok, ext, err) = await ExtensionsEngine.ImportFromLocalFileAsync(filePath);
                if (ok && ext != null)
                {
                    _extensions.RemoveAll(e => e.Id == ext.Id);
                    _extensions.Add(ext);
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, ext);
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, $"Installed packed package: {ext.Name}");
                }
                else
                {
                    await ShowWebToastAsync(tab, string.IsNullOrWhiteSpace(err) ? "Could not install package" : err);
                }
                break;
            }
            case "velto_ext_open_folder":
            {
                string targetPath = GetStr(root, "path");
                try
                {
                    if (File.Exists(targetPath))
                    {
                        System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                        {
                            FileName = "explorer.exe",
                            Arguments = $"/select,\"{targetPath}\"",
                            UseShellExecute = true
                        });
                    }
                    else if (Directory.Exists(targetPath))
                    {
                        System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                        {
                            FileName = "explorer.exe",
                            Arguments = $"\"{targetPath}\"",
                            UseShellExecute = true
                        });
                    }
                }
                catch
                {
                    await ShowWebToastAsync(tab, "Could not open folder in Explorer");
                }
                break;
            }
            case "velto_ext_add_url":
            {
                string input = GetStr(root, "input");
                var (ok, ext, err) = await ExtensionsEngine.ImportFromUrlOrChromeIdAsync(input);
                if (ok && ext != null)
                {
                    _extensions.RemoveAll(e => e.Id == ext.Id);
                    _extensions.Add(ext);
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, ext);
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                    await ShowWebToastAsync(tab, $"Installed {ext.Name}");
                }
                else
                {
                    await ShowWebToastAsync(tab, string.IsNullOrWhiteSpace(err) ? "Extension import failed" : err);
                }
                break;
            }
            case "velto_ext_import_file":
            {
                using var ofd = new OpenFileDialog { Filter = "Extension Packages (*.zip;*.crx;*.user.js;*.js)|*.zip;*.crx;*.user.js;*.js|All Files (*.*)|*.*" };
                if (ofd.ShowDialog(this) == DialogResult.OK)
                {
                    var (ok, ext, err) = await ExtensionsEngine.ImportFromLocalFileAsync(ofd.FileName);
                    if (ok && ext != null)
                    {
                        _extensions.Add(ext);
                        VeltoStorage.SaveExtensions(_extensions);
                        _cloudSync.PushExtensionUpsert(_authSession, ext);
                        RebuildPinnedExtensionsToolbar();
                        _extensionsPopover?.RefreshList();
                        await PushStateToOpenInternalTabsAsync();
                        await ShowWebToastAsync(tab, $"Imported {ext.Name}");
                    }
                    else
                    {
                        await ShowWebToastAsync(tab, err);
                    }
                }
                break;
            }
            case "velto_ext_upsert":
            {
                string? id = root.TryGetProperty("id", out var idEl) && idEl.ValueKind == JsonValueKind.String ? idEl.GetString() : null;
                string name = GetStr(root, "name", "Custom Extension");
                string pattern = GetStr(root, "urlPattern", "*");
                string desc = GetStr(root, "description", "Custom user script");
                string js = GetStr(root, "customJs");
                string css = GetStr(root, "customCss");
                var ex = !string.IsNullOrEmpty(id) ? _extensions.FirstOrDefault(e => e.Id == id) : null;
                BrowserExtensionEntry savedExt;
                if (ex != null)
                {
                    ex.Name = string.IsNullOrWhiteSpace(name) ? "Custom Extension" : name.Trim();
                    ex.UrlPattern = string.IsNullOrWhiteSpace(pattern) ? "*" : pattern.Trim();
                    ex.Description = desc.Trim();
                    ex.CustomJs = js;
                    ex.CustomCss = css;
                    savedExt = ex;
                }
                else
                {
                    savedExt = new BrowserExtensionEntry
                    {
                        Id = "ext_custom_" + Guid.NewGuid().ToString("N")[..8],
                        Name = string.IsNullOrWhiteSpace(name) ? "Custom Extension" : name.Trim(),
                        Version = "1.0.0",
                        Description = desc.Trim(),
                        Category = "Custom Script",
                        Enabled = true,
                        BuiltIn = false,
                        ScriptKey = "custom_inline",
                        UrlPattern = string.IsNullOrWhiteSpace(pattern) ? "*" : pattern.Trim(),
                        CustomJs = js,
                        CustomCss = css,
                        SourceLabel = "Custom Extension"
                    };
                    _extensions.Add(savedExt);
                }
                VeltoStorage.SaveExtensions(_extensions);
                _cloudSync.PushExtensionUpsert(_authSession, savedExt);
                RebuildPinnedExtensionsToolbar();
                _extensionsPopover?.RefreshList();
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_ext_remove":
            {
                string id = GetStr(root, "id");
                var targetExt = _extensions.FirstOrDefault(e => e.Id == id && !e.BuiltIn);
                if (targetExt != null && !string.IsNullOrWhiteSpace(targetExt.RuntimeExtensionId))
                {
                    await RemoveNativeBrowserExtensionAsync(tab.WebView.CoreWebView2, targetExt.RuntimeExtensionId);
                }
                _extensions.RemoveAll(e => e.Id == id && !e.BuiltIn);
                VeltoStorage.SaveExtensions(_extensions);
                _cloudSync.DeleteSubDocument(_authSession, "extensions", id);
                RebuildPinnedExtensionsToolbar();
                _extensionsPopover?.RefreshList();
                await PushStateToOpenInternalTabsAsync();
                break;
            }

            case "velto_dl_start":
            {
                string url = GetStr(root, "url");
                if (Uri.TryCreate(url, UriKind.Absolute, out Uri? dlUri) &&
                    (dlUri.Scheme.Equals("http", StringComparison.OrdinalIgnoreCase) ||
                     dlUri.Scheme.Equals("https", StringComparison.OrdinalIgnoreCase)))
                {
                    string rawName = Path.GetFileName(dlUri.LocalPath);
                    string fileName = VeltoDownloadEngine.SanitizeFileName(rawName);
                    var rec = new DownloadRecord
                    {
                        FileName = fileName,
                        Url = dlUri.AbsoluteUri,
                        LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, fileName)
                    };
                    VeltoDownloadEngine.StartOrResume(rec, _downloads, NotifyDownloadsChanged);
                }
                else
                {
                    await ShowWebToastAsync(tab, "Enter a valid http:// or https:// download URL");
                }
                break;
            }
            case "velto_dl_pause":
            {
                var rec = _downloads.FirstOrDefault(d => d.Id == GetStr(root, "id"));
                if (rec != null) VeltoDownloadEngine.Pause(rec, _downloads, NotifyDownloadsChanged);
                break;
            }
            case "velto_dl_resume":
            {
                var rec = _downloads.FirstOrDefault(d => d.Id == GetStr(root, "id"));
                if (rec != null) VeltoDownloadEngine.StartOrResume(rec, _downloads, NotifyDownloadsChanged);
                break;
            }
            case "velto_dl_open":
            {
                var rec = _downloads.FirstOrDefault(d => d.Id == GetStr(root, "id"));
                if (rec != null) VeltoDownloadEngine.OpenFile(rec);
                break;
            }
            case "velto_dl_delete":
            {
                string id = GetStr(root, "id");
                var rec = _downloads.FirstOrDefault(d => d.Id == id);
                if (rec != null)
                {
                    VeltoDownloadEngine.DeleteFromDisk(rec, _downloads, NotifyDownloadsChanged);
                    _cloudSync.DeleteSubDocument(_authSession, "downloads", id);
                }
                break;
            }
            case "velto_dl_open_folder":
                VeltoDownloadEngine.OpenFolder();
                break;

            case "velto_hist_delete":
            {
                string id = GetStr(root, "id");
                _history.RemoveAll(h => h.Id == id);
                VeltoStorage.SaveHistory(_history);
                _cloudSync.DeleteSubDocument(_authSession, "history", id);
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_hist_clear":
            {
                var ids = _history.Select(h => h.Id).ToList();
                _history.Clear();
                VeltoStorage.SaveHistory(_history);
                _cloudSync.DeleteHistoryDocumentsAsync(_authSession, ids);
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_hist_clear_range":
            {
                double hours = 0;
                if (root.TryGetProperty("hours", out var hEl))
                {
                    if (hEl.ValueKind == JsonValueKind.Number) hours = hEl.GetDouble();
                    else if (hEl.ValueKind == JsonValueKind.String) double.TryParse(hEl.GetString(), out hours);
                }
                List<string> ids;
                if (hours <= 0)
                {
                    ids = _history.Select(h => h.Id).ToList();
                    _history.Clear();
                }
                else
                {
                    long cutoffMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() - (long)(hours * 3600_000.0);
                    var toRemove = _history.Where(h => h.VisitedAtMs >= cutoffMs || h.VisitedAtMs <= 0).ToList();
                    ids = toRemove.Select(h => h.Id).ToList();
                    var idSet = ids.ToHashSet(StringComparer.Ordinal);
                    _history.RemoveAll(h => idSet.Contains(h.Id));
                }
                VeltoStorage.SaveHistory(_history);
                _cloudSync.DeleteHistoryDocumentsAsync(_authSession, ids);
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, $"Cleared {ids.Count} browsing history item(s)");
                break;
            }

            case "velto_speedtest_start":
                StartSpeedTest();
                break;
            case "velto_speedtest_stop":
                _speedTestCts?.Cancel();
                break;

            case "velto_vpn_select_country":
            {
                string code = GetStr(root, "code");
                var srv = VeltoVpnService.FindServer(code);
                _vpnState = _vpnState with
                {
                    CountryCode = srv.Code,
                    CountryName = srv.CountryName,
                    City = srv.City,
                    DnsPrimary = srv.DnsPrimary,
                    DnsSecondary = srv.DnsSecondary,
                    LatencyMs = srv.LatencyMs,
                    IsError = false,
                    StatusNote = _vpnState.IsExitRelayActive
                        ? $"Selected {srv.CountryName} ({srv.City}). Click Connect to switch exit tunnel."
                        : $"Selected {srv.CountryName} ({srv.City}) · Click Connect to route traffic through a verified {srv.Code} relay."
                };
                BroadcastVpnState();
                break;
            }
            case "velto_vpn_refresh_ip":
                await RefreshVpnLiveIpAsync(force: true);
                break;
            case "velto_vpn_connect":
            {
                string code = GetStr(root, "code");
                string proxyHost = GetStr(root, "proxyHost").Trim();
                string proxyPort = GetStr(root, "proxyPort").Trim();
                await ConnectVpnAsync(code, proxyHost, proxyPort);
                break;
            }
            case "velto_vpn_connect_auto":
                await ConnectAutoFastVpnAsync();
                break;
            case "velto_vpn_reload_active":
                ReloadExternalTabs(onlyIpCheckSites: false);
                break;
            case "velto_vpn_disconnect":
                DisconnectVpn();
                break;

            case "velto_setting_update":
            {
                string key = GetStr(root, "key");
                bool silent = root.TryGetProperty("silent", out var sEl) && sEl.ValueKind == JsonValueKind.True;
                if (root.TryGetProperty("value", out var vEl))
                {
                    switch (key)
                    {
                        case "darkMode":
                            _settings.DarkMode = vEl.GetBoolean();
                            if (!_settings.DarkMode && _settings.ThemeId != "custom") _settings.ThemeId = "daylight";
                            else if (_settings.DarkMode && _settings.ThemeId == "daylight") _settings.ThemeId = "aurora";
                            ApplyThemePalette();
                            RebuildBookmarksBar();
                            break;
                        case "themeId":
                            _settings.ThemeId = (vEl.GetString() ?? "aurora").Trim().ToLowerInvariant();
                            if (_settings.ThemeId == "daylight") _settings.DarkMode = false;
                            else if (_settings.ThemeId != "custom") _settings.DarkMode = true;
                            ApplyThemePalette();
                            RebuildBookmarksBar();
                            break;
                        case "uiLayoutId":
                            _settings.UiLayoutId = (vEl.GetString() ?? "glass").Trim().ToLowerInvariant();
                            ApplyUiLayoutChrome();
                            break;
                        case "accentPreset":
                            _settings.AccentPreset = (vEl.GetString() ?? "auto").Trim().ToLowerInvariant();
                            ApplyThemePalette();
                            break;
                        case "wallpaperBlurPx":
                            _settings.WallpaperBlurPx = Math.Clamp(vEl.GetInt32(), 0, 24);
                            break;
                        case "wallpaperDimPercent":
                            _settings.WallpaperDimPercent = Math.Clamp(vEl.GetInt32(), 10, 85);
                            break;
                        case "sidebarExpanded":
                            _settings.SidebarExpanded = vEl.GetBoolean();
                            break;
                        case "showBookmarksBar":
                            _settings.ShowBookmarksBar = vEl.GetBoolean();
                            RebuildBookmarksBar();
                            break;
                        case "adBlockerEnabled":
                            _settings.AdBlockerEnabled = vEl.GetBoolean();
                            SyncExtensionShieldFlag("ext_adblock", _settings.AdBlockerEnabled);
                            break;
                        case "youTubeAdBlockEnabled":
                            _settings.YouTubeAdBlockEnabled = vEl.GetBoolean();
                            SyncExtensionShieldFlag("ext_youtube_total_adblock", _settings.YouTubeAdBlockEnabled);
                            break;
                        case "httpsOnlyEnabled":
                            _settings.HttpsOnlyEnabled = vEl.GetBoolean();
                            break;
                        case "searchEngine":
                            if (Enum.TryParse<SearchEngineKind>(vEl.GetString(), out var eng)) _settings.SearchEngine = eng;
                            break;
                        case "customProxyAddress":
                            _settings.CustomProxyAddress = (vEl.GetString() ?? "").Trim();
                            break;
                        case "searchSuggestionsEnabled":
                            _settings.SearchSuggestionsEnabled = vEl.GetBoolean();
                            break;
                        case "customSearchUrlTemplate":
                            _settings.CustomSearchUrlTemplate = (vEl.GetString() ?? "").Trim();
                            break;
                        case "startupBehavior":
                        {
                            string sb = (vEl.GetString() ?? "newtab").Trim().ToLowerInvariant();
                            if (sb is "newtab" or "continue" or "specific") _settings.StartupBehavior = sb;
                            break;
                        }
                        case "startupUrl":
                            _settings.StartupUrl = (vEl.GetString() ?? "velto://start").Trim();
                            break;
                        case "showHomeButton":
                            _settings.ShowHomeButton = vEl.GetBoolean();
                            LayoutToolbar();
                            break;
                        case "homepageUrl":
                            _settings.HomepageUrl = (vEl.GetString() ?? "velto://start").Trim();
                            break;
                        case "askDownloadLocation":
                            _settings.AskDownloadLocation = vEl.GetBoolean();
                            break;
                        case "sendDoNotTrack":
                            _settings.SendDoNotTrack = vEl.GetBoolean();
                            break;
                        case "blockThirdPartyCookies":
                            _settings.BlockThirdPartyCookies = vEl.GetBoolean();
                            break;
                        case "safeBrowsingEnabled":
                            _settings.SafeBrowsingEnabled = vEl.GetBoolean();
                            break;
                    }
                    VeltoStorage.SaveSettings(_settings);
                    _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                    RefreshDevToolsSettingsView();
                    SyncToolbarFromActiveTab();
                    await PushStateToOpenInternalTabsAsync(excludeTab: silent ? tab : null);
                }
                break;
            }
            case "velto_zoom":
            {
                if (root.TryGetProperty("reset", out var rEl) && rEl.GetBoolean())
                {
                    _settings.ZoomPercent = 100;
                    VeltoStorage.SaveSettings(_settings);
                    ApplyZoomAll();
                }
                else if (root.TryGetProperty("delta", out var dEl))
                {
                    AdjustZoom(dEl.GetInt32());
                }
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_pc_install":
            {
                var (ok, msg) = VeltoPcInstaller.InstallToPc();
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, msg);
                break;
            }
            case "velto_open_update_modal":
            {
                await OpenAndCheckUpdateModalAsync();
                break;
            }
            case "velto_update_download":
            {
                StartUpdateDownload();
                break;
            }
            case "velto_update_cancel":
            {
                _updateDownloadCts?.Cancel();
                break;
            }
            case "velto_update_apply":
            {
                string? staged = _updateDownload.StagedExePath;
                if (!string.IsNullOrEmpty(staged))
                {
                    var (ok, err) = VeltoUpdaterService.LaunchSelfUpdateAndRestart(staged);
                    if (ok)
                    {
                        Application.Exit();
                    }
                    else
                    {
                        await ShowWebToastAsync(tab, "Update install failed: " + err);
                    }
                }
                break;
            }
            case "velto_update_dismiss":
            {
                _showUpdateModal = false;
                await SyncUpdateModalToInternalTabsAsync();
                break;
            }
            case "velto_check_update":
            {
                await OpenAndCheckUpdateModalAsync();
                break;
            }
            case "velto_auth_signin":
            {
                await SignInWithGoogleAndSyncAsync(tab);
                break;
            }
            case "velto_auth_signout":
            {
                await SignOutGoogleAsync(tab);
                break;
            }
            case "velto_auth_sync_now":
            {
                await RunCloudSyncAsync(showToastTab: tab);
                break;
            }
            case "velto_shield_reset":
            {
                _shieldStats.Reset();
                VeltoStorage.SaveShieldStats(_shieldStats);
                foreach (var t in _tabs) t.TrackersBlocked = 0;
                _cloudSync.PushShieldStatsImmediate(_authSession, _settings, _shieldStats);
                SyncToolbarFromActiveTab();
                PushShieldStatsToOpenTabs();
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, "Velto Shield statistics cleared");
                break;
            }
            case "velto_dt_console":
            {
                string level = GetStr(root, "level", "LOG").ToUpperInvariant();
                string msg = GetStr(root, "text", "");
                if (!string.IsNullOrEmpty(msg))
                {
                    RecordDevToolsConsole(level, msg);
                }
                break;
            }
            case "velto_dt_inspect_hit":
            {
                _dtInspectActive = false;
                ApplyDevToolsInspectPayload(root);
                break;
            }
            case "velto_dt_inspect_cancel":
            {
                _dtInspectActive = false;
                UpdateInspectButtonState();
                break;
            }
            case "velto_fake_fill_run":
            {
                await RunFakeFillOnActiveTabAsync();
                break;
            }
            case "velto_open_devtools":
            {
                ToggleInPageDevTools("elements");
                break;
            }
            case "velto_open_clear_history":
            {
                await OpenClearBrowsingDataModalAsync();
                break;
            }
            case "velto_setting_reset":
            {
                ResetSettingsToDefaults();
                await PushStateToOpenInternalTabsAsync();
                await ShowWebToastAsync(tab, "Settings reset to defaults");
                break;
            }
            case "velto_feature_screenshot":
            {
                await CaptureActiveTabScreenshotAsync();
                break;
            }
            case "velto_feature_pip":
            {
                await TogglePictureInPictureAsync();
                break;
            }
            case "velto_feature_translate":
            {
                await TranslateActivePageAsync();
                break;
            }
            case "velto_feature_qr_page":
            {
                OpenPageQrGeneratorDialog();
                break;
            }
            case "velto_feature_reader_mode":
            {
                await ToggleReaderModeAsync();
                break;
            }
        }
    }

    private void SyncExtensionShieldFlag(string extId, bool enabled)
    {
        var ext = _extensions.FirstOrDefault(e => string.Equals(e.Id, extId, StringComparison.OrdinalIgnoreCase));
        if (ext != null && ext.Enabled != enabled)
        {
            ext.Enabled = enabled;
            VeltoStorage.SaveExtensions(_extensions);
            RebuildPinnedExtensionsToolbar();
            _extensionsPopover?.RefreshList();
        }
    }

    private static string GetStr(JsonElement root, string prop, string fallback = "")
    {
        return root.TryGetProperty(prop, out var el) && el.ValueKind == JsonValueKind.String
            ? el.GetString() ?? fallback
            : fallback;
    }

    private void NotifyDownloadsChanged()
    {
        if (IsDisposed) return;
        foreach (var d in _downloads.Where(x => x.Status is "Completed" or "Failed" or "Paused").Take(10).ToList())
        {
            _cloudSync.PushDownloadUpsert(_authSession, d);
        }
        BeginInvoke(() =>
        {
            SyncToolbarFromActiveTab();
            string dlJson = InternalPagesRenderer.SerializeForScript(_downloads);
            foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
            {
                if (t.WebView.CoreWebView2 != null)
                {
                    _ = t.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateDownloads) window.veltoUpdateDownloads({dlJson});");
                }
            }
        });
    }

    private void StartSpeedTest()
    {
        _speedTestCts?.Cancel();
        _speedTestCts?.Dispose();
        _speedTestCts = new CancellationTokenSource();
        var token = _speedTestCts.Token;

        _ = EnsureDiagnosticsAsync();
        _ = Task.Run(async () =>
        {
            await VeltoSpeedTestService.RunLiveTestAsync(token, snap =>
            {
                _speedTest = snap;
                if (IsDisposed) return;
                BeginInvoke(() =>
                {
                    string snapJson = InternalPagesRenderer.SerializeForScript(snap);
                    string diagJson = InternalPagesRenderer.SerializeForScript(_diagnostics);
                    foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
                    {
                        if (t.WebView.CoreWebView2 != null)
                        {
                            _ = t.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateSpeedTest) window.veltoUpdateSpeedTest({snapJson}, {diagJson});");
                        }
                    }
                });
            });
        });
    }

    private async Task EnsureDiagnosticsAsync()
    {
        if (_diagnosticsFetched) return;
        _diagnosticsFetched = true;
        _diagnostics = await VeltoSpeedTestService.FetchRemoteDiagnosticsAsync();
        if (!IsDisposed)
        {
            BeginInvoke(() =>
            {
                string snapJson = InternalPagesRenderer.SerializeForScript(_speedTest);
                string diagJson = InternalPagesRenderer.SerializeForScript(_diagnostics);
                foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
                {
                    if (t.WebView.CoreWebView2 != null)
                    {
                        _ = t.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateSpeedTest) window.veltoUpdateSpeedTest({snapJson}, {diagJson});");
                    }
                }
            });
        }
    }

    private void UpdateVpnToolbarButton()
    {
        if (IsDisposed) return;
        bool connected = _vpnState.Status == "connected" && _vpnState.IsExitRelayActive;
        bool connecting = _vpnState.Status == "connecting";
        bool hasError = _vpnState.IsError && !connected && !connecting;
        Color tint = connected ? _palette.Emerald : connecting ? Color.FromArgb(245, 158, 11) : hasError ? _palette.Rose : _palette.Accent;
        _vpnBtn.PillText = connected ? _vpnState.CountryCode : connecting ? "..." : "VPN";
        _vpnBtn.IconColor = tint;
        _vpnBtn.PillColor = Color.FromArgb(connected || connecting || hasError ? 42 : 24, tint);
        _vpnBtn.HoverColor = Color.FromArgb(64, tint);
        _vpnBtn.AutoMeasurePillWidth(64);
        _vpnBtn.Invalidate();
        _toolTip.SetToolTip(_vpnBtn, connected
            ? $"Velto VPN — Tunneled ({_vpnState.CountryName} · {_vpnState.PublicIp})"
            : connecting
                ? "Velto VPN — Verifying exit relay..."
                : hasError
                    ? $"Velto VPN — {_vpnState.StatusNote}"
                    : "Velto VPN & IP — Direct connection (Click to tunnel)");
    }

    private void BroadcastVpnState()
    {
        if (IsDisposed) return;
        BeginInvoke(() =>
        {
            UpdateVpnToolbarButton();
            LayoutToolbar();
            string vpnJson = InternalPagesRenderer.SerializeForScript(_vpnState);
            foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
            {
                if (t.WebView.CoreWebView2 != null)
                {
                    _ = t.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateVpn) window.veltoUpdateVpn({vpnJson});");
                }
            }
        });
    }

    private async Task RefreshVpnLiveIpAsync(bool force = false)
    {
        if (_vpnIpFetched && !force) return;
        _vpnIpFetched = true;
        bool throughProxy = VeltoVpnService.LocalProxy.IsRelayActive;
        _vpnState = _vpnState with
        {
            IsBusy = true,
            IsError = false,
            LocalProxyPort = VeltoVpnService.LocalProxy.Port,
            ActiveRelayCount = VeltoVpnService.LocalProxy.ActiveRelayCount,
            IsExitRelayActive = throughProxy,
            StatusNote = throughProxy ? "Verifying masked exit IP through tunnel..." : "Checking direct public IP & ISP..."
        };
        BroadcastVpnState();

        var res = await VeltoVpnService.FetchLiveIpAsync(useLocalProxy: throughProxy);
        string directIp = !throughProxy && res.Ok ? res.Ip : _vpnState.DirectIp;
        _vpnState = _vpnState with
        {
            PublicIp = res.Ip,
            DirectIp = directIp,
            IpLocation = res.Location,
            Isp = res.Isp,
            IsBusy = false,
            IsError = !res.Ok,
            StatusNote = res.Ok
                ? (throughProxy ? $"Exit IP verified through tunnel ({res.Ip} · {res.Location})" : $"Direct IP detected ({res.Ip} · {res.Location})")
                : "Could not reach IP lookup service. Check your internet connection or try Auto Fastest Relay."
        };
        BroadcastVpnState();
    }

    private async Task<string> EnsureDirectIpBaselineAsync()
    {
        if (!string.IsNullOrWhiteSpace(_vpnState.DirectIp) &&
            !_vpnState.DirectIp.StartsWith("Checking", StringComparison.OrdinalIgnoreCase) &&
            !_vpnState.DirectIp.Equals("Unavailable", StringComparison.OrdinalIgnoreCase))
        {
            return _vpnState.DirectIp;
        }
        var direct = await VeltoVpnService.FetchLiveIpAsync(useLocalProxy: false);
        if (direct.Ok)
        {
            _vpnState = _vpnState with { DirectIp = direct.Ip };
            return direct.Ip;
        }
        return "";
    }

    private async Task ActivateVerifiedRelaysAsync(IReadOnlyList<VpnRelayEndpoint> relays, VpnServerInfo srv, string customHost, string customPort)
    {
        if (relays.Count == 0)
        {
            VeltoVpnService.LocalProxy.ClearRelays();
            _vpnState = _vpnState with
            {
                Status = "disconnected",
                IsBusy = false,
                IsExitRelayActive = false,
                ActiveRelayCount = 0,
                ProtocolLabel = "Direct",
                IsError = true,
                StatusNote = $"No responsive {srv.CountryName} relay answered right now. Try Auto Fastest Relay or enter a working HTTP/SOCKS5 proxy."
            };
            BroadcastVpnState();
            return;
        }

        if (!string.IsNullOrWhiteSpace(_settings.CustomProxyAddress))
        {
            VeltoVpnService.LocalProxy.ClearRelays();
            _vpnState = _vpnState with
            {
                Status = "disconnected",
                IsBusy = false,
                IsExitRelayActive = false,
                ActiveRelayCount = 0,
                ProtocolLabel = "Startup Proxy",
                IsError = true,
                StatusNote = "A startup proxy flag is set in Settings. Clear Custom Proxy Address in Settings and restart Velto to use dynamic VPN switching."
            };
            BroadcastVpnState();
            return;
        }

        VeltoVpnService.LocalProxy.Start();
        VeltoVpnService.LocalProxy.SetRelays(relays);

        var primary = relays[0];
        string protoLabel = primary.Protocol switch
        {
            ProxyProtocol.Socks5 => "SOCKS5 Tunnel",
            ProxyProtocol.Socks4 => "SOCKS4 Tunnel",
            _ => "HTTP/CONNECT Tunnel"
        };

        _vpnState = _vpnState with
        {
            Status = "connecting",
            CountryCode = primary.CountryCode.Length == 2 ? primary.CountryCode : srv.Code,
            CountryName = srv.CountryName,
            City = srv.City,
            DnsPrimary = srv.DnsPrimary,
            DnsSecondary = srv.DnsSecondary,
            LatencyMs = primary.LatencyMs > 0 ? primary.LatencyMs : srv.LatencyMs,
            CustomProxyHost = customHost,
            CustomProxyPort = customPort,
            ProtocolLabel = protoLabel,
            ActiveRelayCount = relays.Count,
            LocalProxyPort = VeltoVpnService.LocalProxy.Port,
            IsExitRelayActive = true,
            IsError = false,
            IsBusy = true,
            StatusNote = $"Verifying real WebView2 exit IP through {primary.DisplayLabel}..."
        };
        BroadcastVpnState();

        var exitRes = await VeltoVpnService.FetchLiveIpAsync(useLocalProxy: true);
        bool ipActuallyChanged = exitRes.Ok &&
                                 (string.IsNullOrWhiteSpace(_vpnState.DirectIp) ||
                                  !string.Equals(exitRes.Ip, _vpnState.DirectIp, StringComparison.OrdinalIgnoreCase));

        if (!exitRes.Ok || !ipActuallyChanged)
        {
            VeltoVpnService.LocalProxy.ClearRelays();
            _vpnState = _vpnState with
            {
                Status = "disconnected",
                IsBusy = false,
                IsExitRelayActive = false,
                ActiveRelayCount = 0,
                ProtocolLabel = "Direct",
                IsError = true,
                StatusNote = !exitRes.Ok
                    ? "Selected relay dropped during IP verification. Try Auto Fastest Relay or another country."
                    : "Relay leaked your real IP (transparent proxy rejected). Try Auto Fastest Relay or a custom SOCKS5 proxy."
            };
            BroadcastVpnState();
            return;
        }

        var matchedCountry = exitRes.CountryCode.Length == 2
            ? VeltoVpnService.Servers.FirstOrDefault(s => string.Equals(s.Code, exitRes.CountryCode, StringComparison.OrdinalIgnoreCase))
            : null;

        _vpnState = _vpnState with
        {
            Status = "connected",
            CountryCode = exitRes.CountryCode.Length == 2 ? exitRes.CountryCode : srv.Code,
            CountryName = matchedCountry?.CountryName ?? (exitRes.Location.Contains(',') ? exitRes.Location.Split(',').Last().Trim() : srv.CountryName),
            City = exitRes.Location.Contains(',') ? exitRes.Location.Split(',')[0].Trim() : srv.City,
            PublicIp = exitRes.Ip,
            IpLocation = exitRes.Location,
            Isp = exitRes.Isp,
            LatencyMs = primary.LatencyMs > 0 ? primary.LatencyMs : srv.LatencyMs,
            ProtocolLabel = protoLabel,
            ActiveRelayCount = relays.Count,
            LocalProxyPort = VeltoVpnService.LocalProxy.Port,
            IsExitRelayActive = true,
            IsBusy = false,
            IsError = false,
            StatusNote = $"WebView2 tunneled via {primary.DisplayLabel} · {relays.Count} active relay(s). Exit IP changed to {exitRes.Ip}."
        };
        BroadcastVpnState();
        ReloadExternalTabs(onlyIpCheckSites: true);
    }

    private async Task ConnectVpnAsync(string? code, string proxyHost, string proxyPortText)
    {
        var srv = VeltoVpnService.FindServer(string.IsNullOrWhiteSpace(code) ? _vpnState.CountryCode : code);
        _vpnState = _vpnState with
        {
            Status = "connecting",
            CountryCode = srv.Code,
            CountryName = srv.CountryName,
            City = srv.City,
            DnsPrimary = srv.DnsPrimary,
            DnsSecondary = srv.DnsSecondary,
            CustomProxyHost = proxyHost,
            CustomProxyPort = proxyPortText,
            IsBusy = true,
            IsError = false,
            StatusNote = !string.IsNullOrWhiteSpace(proxyHost)
                ? $"Testing custom proxy {proxyHost}..."
                : $"Finding & verifying live {srv.CountryName} ({srv.Code}) relays..."
        };
        BroadcastVpnState();

        string directIp = await EnsureDirectIpBaselineAsync();

        if (!string.IsNullOrWhiteSpace(proxyHost))
        {
            if (!VeltoVpnService.TryParseCustomProxy(proxyHost, proxyPortText, out _, out string parseErr))
            {
                _vpnState = _vpnState with
                {
                    Status = "disconnected",
                    IsBusy = false,
                    IsError = true,
                    StatusNote = parseErr
                };
                BroadcastVpnState();
                return;
            }

            var verifiedCustom = await VeltoVpnService.VerifyCustomProxyAsync(proxyHost, proxyPortText, directIp);
            if (verifiedCustom == null)
            {
                VeltoVpnService.LocalProxy.ClearRelays();
                _vpnState = _vpnState with
                {
                    Status = "disconnected",
                    IsBusy = false,
                    IsExitRelayActive = false,
                    ActiveRelayCount = 0,
                    ProtocolLabel = "Direct",
                    IsError = true,
                    StatusNote = $"Custom proxy {proxyHost} failed verification or leaked your real IP. Check host, port, and protocol (http:// or socks5://)."
                };
                BroadcastVpnState();
                return;
            }

            await ActivateVerifiedRelaysAsync(new[] { verifiedCustom }, srv, proxyHost, proxyPortText);
            return;
        }

        var relays = await VeltoVpnService.DiscoverVerifiedRelaysAsync(srv.Code, directIp);
        if (relays.Count == 0)
        {
            _vpnState = _vpnState with
            {
                StatusNote = $"No {srv.CountryName} relay answered — auto-scanning fastest global HTTP & SOCKS5 relays..."
            };
            BroadcastVpnState();
            relays = await VeltoVpnService.DiscoverFastestRelaysAsync(srv.Code, directIp);
        }
        await ActivateVerifiedRelaysAsync(relays, srv, "", "");
    }

    private async Task ConnectAutoFastVpnAsync()
    {
        var srv = VeltoVpnService.FindServer(_vpnState.CountryCode);
        _vpnState = _vpnState with
        {
            Status = "connecting",
            IsBusy = true,
            IsError = false,
            StatusNote = "Scanning global HTTP & SOCKS5 relays for the fastest verified exit IP..."
        };
        BroadcastVpnState();

        string directIp = await EnsureDirectIpBaselineAsync();
        var relays = await VeltoVpnService.DiscoverFastestRelaysAsync(srv.Code, directIp);
        await ActivateVerifiedRelaysAsync(relays, srv, "", "");
    }

    private void ReloadExternalTabs(bool onlyIpCheckSites)
    {
        string[] ipMarkers = { "whatismyip", "ipleak", "whoer", "myip", "ipinfo", "ifconfig", "icanhazip", "ipify", "browserleaks" };
        foreach (var t in _tabs.Where(x => x.Initialized && !x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
        {
            if (onlyIpCheckSites && !ipMarkers.Any(m => t.CurrentUrl.Contains(m, StringComparison.OrdinalIgnoreCase)))
                continue;
            try { t.WebView.CoreWebView2?.Reload(); } catch { }
        }
    }

    private void DisconnectVpn()
    {
        VeltoVpnService.LocalProxy.ClearRelays();
        _vpnState = _vpnState with
        {
            Status = "disconnected",
            IsBusy = false,
            IsExitRelayActive = false,
            ActiveRelayCount = 0,
            ProtocolLabel = "Direct",
            IsError = false,
            StatusNote = "VPN disconnected. Direct connection restored."
        };
        BroadcastVpnState();
        _ = RefreshVpnLiveIpAsync(force: true);
    }

    private async Task ShowWebToastAsync(BrowserTabSession tab, string message)
    {
        if (tab.WebView.CoreWebView2 == null) return;
        await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoToast) window.veltoToast({JsonSerializer.Serialize(message)});");
    }

    private VeltoInternalStatePayload BuildInternalState(string route, bool incognito)
    {
        string rawUri = VeltoWallpaperManager.GetWallpaperDataUri(_settings.CustomWallpaperFile);
        string safeInlineUri = rawUri.Length <= 350_000 ? rawUri : "";
        string wallpaperUrl = string.IsNullOrWhiteSpace(_settings.CustomWallpaperFile)
            ? ""
            : "https://velto.themes/" + Uri.EscapeDataString(Path.GetFileName(_settings.CustomWallpaperFile));

        return new VeltoInternalStatePayload
        {
            Route = route,
            DarkMode = _settings.DarkMode,
            IsIncognito = incognito,
            ThemeId = _settings.ThemeId,
            UiLayoutId = _settings.UiLayoutId,
            CustomWallpaperFile = _settings.CustomWallpaperFile,
            CustomWallpaperUrl = wallpaperUrl,
            CustomWallpaperDataUri = safeInlineUri,
            UploadedWallpapers = VeltoStorage.ListUploadedWallpapers(),
            WallpaperBlurPx = _settings.WallpaperBlurPx,
            WallpaperDimPercent = _settings.WallpaperDimPercent,
            AccentPreset = _settings.AccentPreset,
            SidebarExpanded = _settings.SidebarExpanded,
            PcTelemetry = VeltoPcTelemetry.GetSnapshot(),
        SearchEngine = _settings.SearchEngine.ToString(),
        ShowBookmarksBar = _settings.ShowBookmarksBar,
        AdBlockerEnabled = _settings.AdBlockerEnabled,
        YouTubeAdBlockEnabled = _settings.YouTubeAdBlockEnabled,
        HttpsOnlyEnabled = _settings.HttpsOnlyEnabled,
        ZoomPercent = _settings.ZoomPercent,
        CustomProxyAddress = _settings.CustomProxyAddress,
        ExtensionDeveloperMode = _settings.ExtensionDeveloperMode,
        SearchSuggestionsEnabled = _settings.SearchSuggestionsEnabled,
        CustomSearchUrlTemplate = _settings.CustomSearchUrlTemplate,
        StartupBehavior = _settings.StartupBehavior,
        StartupUrl = _settings.StartupUrl,
        ShowHomeButton = _settings.ShowHomeButton,
        HomepageUrl = _settings.HomepageUrl,
        AskDownloadLocation = _settings.AskDownloadLocation,
        SendDoNotTrack = _settings.SendDoNotTrack,
        BlockThirdPartyCookies = _settings.BlockThirdPartyCookies,
        SafeBrowsingEnabled = _settings.SafeBrowsingEnabled,
        ExtensionIcons = _extensions
            .Where(x => !string.IsNullOrWhiteSpace(x.IconPath))
            .Select(x => new { x.Id, Data = ExtensionsEngine.ResolveExtensionIconDataUri(x.IconPath) })
            .Where(x => !string.IsNullOrEmpty(x.Data))
            .ToDictionary(x => x.Id, x => x.Data),
        CurrentVersion = VeltoUpdaterService.GetCurrentVersionLabel(),
        PcInstalled = VeltoPcInstaller.IsInstalled(),
        RunningFromInstallDir = VeltoPcInstaller.IsRunningFromInstallDir(),
        InstalledExePath = VeltoPcInstaller.InstalledExePath,
        ShowUpdateModal = _showUpdateModal,
        IsCheckingUpdate = _isCheckingUpdate,
        UpdateDownload = _updateDownload,
        Bookmarks = _bookmarks,
        History = _history,
        VaultHasPin = PasswordVaultManager.HasMasterPin,
        VaultUseSystemLock = PasswordVaultManager.UseSystemLock,
        VaultUnlocked = PasswordVaultManager.IsUnlocked,
        Passwords = PasswordVaultManager.IsUnlocked ? _passwords : new List<SavedPasswordEntry>(),
        Extensions = _extensions,
        Downloads = _downloads,
        Diagnostics = _diagnostics,
        SpeedTest = _speedTest,
        Vpn = _vpnState,
        ReleaseInfo = _releaseInfo,
        Account = BuildAccountState(),
        ShieldStats = _shieldStats.CreateSnapshot()
        };
    }

    private async Task SyncNativeUnpackedExtensionsAsync(CoreWebView2 core)
    {
        try
        {
            var installed = await core.Profile.GetBrowserExtensionsAsync();
            bool changed = false;
            foreach (var ext in _extensions.Where(e => e.IsUnpacked).ToList())
            {
                var matched = !string.IsNullOrWhiteSpace(ext.RuntimeExtensionId)
                    ? installed.FirstOrDefault(n => string.Equals(n.Id, ext.RuntimeExtensionId, StringComparison.OrdinalIgnoreCase))
                    : null;

                if (matched == null && !string.IsNullOrWhiteSpace(ext.LocalFolderPath) && Directory.Exists(ext.LocalFolderPath))
                {
                    try
                    {
                        var added = await core.Profile.AddBrowserExtensionAsync(ext.LocalFolderPath);
                        ext.RuntimeExtensionId = added.Id;
                        ext.SourceLabel = "Unpacked (Chromium Runtime)";
                        if (!ext.Enabled)
                        {
                            await added.EnableAsync(false);
                        }
                        changed = true;
                    }
                    catch
                    {
                        // Keep content-script fallback if runtime rejects manifest
                    }
                }
                else if (matched != null && matched.IsEnabled != ext.Enabled)
                {
                    try { await matched.EnableAsync(ext.Enabled); } catch { }
                }
            }
            if (changed)
            {
                VeltoStorage.SaveExtensions(_extensions);
                RebuildPinnedExtensionsToolbar();
                await PushStateToOpenInternalTabsAsync();
            }
        }
        catch
        {
            // Ignore when WebView2 runtime extensions are unavailable
        }
    }

    private static async Task SetNativeBrowserExtensionEnabledAsync(CoreWebView2? core, string runtimeExtId, bool enabled)
    {
        if (core == null || string.IsNullOrWhiteSpace(runtimeExtId)) return;
        try
        {
            var list = await core.Profile.GetBrowserExtensionsAsync();
            var match = list.FirstOrDefault(x => string.Equals(x.Id, runtimeExtId, StringComparison.OrdinalIgnoreCase));
            if (match != null)
            {
                await match.EnableAsync(enabled);
            }
        }
        catch
        {
            // Best-effort runtime sync
        }
    }

    private static async Task RemoveNativeBrowserExtensionAsync(CoreWebView2? core, string runtimeExtId)
    {
        if (core == null || string.IsNullOrWhiteSpace(runtimeExtId)) return;
        try
        {
            var list = await core.Profile.GetBrowserExtensionsAsync();
            var match = list.FirstOrDefault(x => string.Equals(x.Id, runtimeExtId, StringComparison.OrdinalIgnoreCase));
            if (match != null)
            {
                await match.RemoveAsync();
            }
        }
        catch
        {
            // Best-effort runtime removal
        }
    }

    private async Task<(bool Ok, BrowserExtensionEntry? Entry, string Error)> ReloadUnpackedExtensionCoreAsync(
        CoreWebView2? core,
        BrowserExtensionEntry existing)
    {
        var (ok, refreshed, err) = ExtensionsEngine.ParseUnpackedFolder(existing.LocalFolderPath, existing.RuntimeExtensionId);
        if (!ok || refreshed == null) return (false, null, err);

        if (core != null)
        {
            try
            {
                if (!string.IsNullOrWhiteSpace(existing.RuntimeExtensionId))
                {
                    await RemoveNativeBrowserExtensionAsync(core, existing.RuntimeExtensionId);
                }
                var added = await core.Profile.AddBrowserExtensionAsync(existing.LocalFolderPath);
                refreshed.RuntimeExtensionId = added.Id;
                refreshed.SourceLabel = "Unpacked (Chromium Runtime)";
                if (!existing.Enabled)
                {
                    await added.EnableAsync(false);
                }
            }
            catch
            {
                refreshed.RuntimeExtensionId = "";
                refreshed.SourceLabel = "Unpacked Folder";
            }
        }

        existing.Name = refreshed.Name;
        existing.Version = refreshed.Version;
        existing.Description = refreshed.Description;
        existing.Category = refreshed.Category;
        existing.UrlPattern = refreshed.UrlPattern;
        existing.CustomJs = refreshed.CustomJs;
        existing.CustomCss = refreshed.CustomCss;
        existing.SourceLabel = refreshed.SourceLabel;
        existing.RuntimeExtensionId = refreshed.RuntimeExtensionId;
        existing.ManifestVersion = refreshed.ManifestVersion;
        existing.PopupPath = refreshed.PopupPath;
        existing.OptionsPath = refreshed.OptionsPath;
        existing.IconPath = refreshed.IconPath;
        return (true, existing, "");
    }

    private CloudAccountState BuildAccountState() => new()
    {
        IsSignedIn = _authSession != null && _authSession.IsValid,
        Uid = _authSession?.LocalId ?? "",
        Email = _authSession?.Email ?? "",
        DisplayName = _authSession?.DisplayName ?? "",
        IsSyncing = _isCloudSyncing,
        LastSyncLabel = _lastSyncLabel,
        SyncStatusText = _syncStatusText
    };

    private void PushShieldStatsToOpenTabs()
    {
        if (IsDisposed) return;
        string json = InternalPagesRenderer.SerializeForScript(_shieldStats.CreateSnapshot());
        foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
        {
            if (t.WebView.CoreWebView2 != null)
            {
                _ = t.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateShieldStats) window.veltoUpdateShieldStats({json});");
            }
        }
    }

    private void ReloadActiveProfileState()
    {
        _cloudSync.ResetSessionCache();
        string nextProfileKey = VeltoStorage.SanitizeProfileKey(_authSession?.LocalId);
        PasswordVaultManager.ResetSessionState(nextProfileKey);
        VeltoStorage.SetActiveProfile(_authSession?.LocalId);

        _pendingPassword = null;
        _savePasswordBar.Visible = false;

        _settings.CopyFrom(VeltoStorage.LoadSettings());
        _shieldStats.CopyFrom(VeltoStorage.LoadShieldStats());

        _bookmarks.Clear();
        _bookmarks.AddRange(VeltoStorage.LoadBookmarks());

        _history.Clear();
        _history.AddRange(VeltoStorage.LoadHistory());

        _downloads.Clear();
        _downloads.AddRange(VeltoStorage.LoadDownloads());

        _extensions.Clear();
        _extensions.AddRange(VeltoStorage.LoadExtensions());

        _passwords.Clear();
        if (PasswordVaultManager.IsUnlocked)
        {
            _passwords.AddRange(PasswordVaultManager.LoadPasswords());
        }

        foreach (var t in _tabs)
        {
            t.TrackersBlocked = 0;
        }

        ApplyUiLayoutChrome();
        ApplyThemePalette();
        ApplyZoomAll();
        RebuildBookmarksBar();
        RebuildPinnedExtensionsToolbar();
        RefreshDevToolsSettingsView();
        SyncToolbarFromActiveTab();
    }

    private async Task SignInWithGoogleAndSyncAsync(BrowserTabSession? toastTab = null)
    {
        if (IsIncognitoWindow)
        {
            if (toastTab != null) await ShowWebToastAsync(toastTab, "Google Sign-In is disabled in Incognito windows");
            return;
        }
        var env = await EnsureEnvironmentAsync();
        var (ok, session, err) = await VeltoCloudAuthService.SignInWithGoogleAsync(this, env, _palette);
        if (!ok || session == null)
        {
            if (!string.IsNullOrWhiteSpace(err) && toastTab != null)
            {
                await ShowWebToastAsync(toastTab, err);
            }
            return;
        }
        _authSession = session;
        ReloadActiveProfileState();
        _syncStatusText = $"Signed in as {session.Email}";
        SyncToolbarFromActiveTab();
        await PushStateToOpenInternalTabsAsync();
        await RunCloudSyncAsync(showToastTab: toastTab ?? _activeTab);
    }

    private async Task SignOutGoogleAsync(BrowserTabSession? toastTab = null)
    {
        VeltoCloudAuthService.SignOut();
        _authSession = null;
        _isCloudSyncing = false;
        _lastSyncLabel = "Not synced";
        ReloadActiveProfileState();
        _syncStatusText = "Signed out — local mode active";
        SyncToolbarFromActiveTab();
        await PushStateToOpenInternalTabsAsync();
        if (toastTab != null) await ShowWebToastAsync(toastTab, "Signed out of Google Account");
    }

    private async Task RunCloudSyncAsync(BrowserTabSession? showToastTab = null)
    {
        if (_authSession == null || !_authSession.IsValid || IsDisposed) return;
        _isCloudSyncing = true;
        _syncStatusText = "Syncing with Google Cloud...";
        await PushStateToOpenInternalTabsAsync();

        var (ok, settingsChanged, layoutChanged, statusText) = await _cloudSync.FullSyncAsync(
            _authSession,
            _settings,
            _shieldStats,
            _bookmarks,
            _history,
            _extensions,
            _passwords,
            _downloads,
            PasswordVaultManager.IsUnlocked,
            act =>
            {
                if (IsDisposed) return;
                if (InvokeRequired) Invoke(act);
                else act();
            });

        if (IsDisposed) return;
        _isCloudSyncing = false;
        if (ok) _lastSyncLabel = DateTime.Now.ToString("h:mm tt");
        _syncStatusText = statusText;

        if (layoutChanged) ApplyUiLayoutChrome();
        if (settingsChanged)
        {
            ApplyThemePalette();
            ApplyZoomAll();
        }
        RebuildBookmarksBar();
        RebuildPinnedExtensionsToolbar();
        SyncToolbarFromActiveTab();
        await PushStateToOpenInternalTabsAsync();
        if (showToastTab != null)
        {
            await ShowWebToastAsync(showToastTab, ok ? $"Synced across devices ({_authSession.Email})" : statusText);
        }
    }

    private void ShowShieldStatisticsModal()
    {
        string rawUrl = _activeTab?.CurrentUrl ?? "";
        string activeHost = rawUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)
            ? ""
            : PasswordVaultManager.NormalizeDomain(rawUrl);
        int tabBlocked = _activeTab?.TrackersBlocked ?? 0;

        using var dlg = new ShieldStatisticsModalDialog(
            _palette,
            _shieldStats,
            _settings,
            tabBlocked,
            activeHost,
            onTogglesChanged: (adEnabled, ytEnabled, httpsOnly) =>
            {
                _settings.AdBlockerEnabled = adEnabled;
                _settings.YouTubeAdBlockEnabled = ytEnabled;
                _settings.HttpsOnlyEnabled = httpsOnly;
                SyncExtensionShieldFlag("ext_adblock", adEnabled);
                SyncExtensionShieldFlag("ext_youtube_total_adblock", ytEnabled);
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                RefreshDevToolsSettingsView();
                SyncToolbarFromActiveTab();
                _ = PushStateToOpenInternalTabsAsync();
            },
            onResetStats: () =>
            {
                _shieldStats.Reset();
                VeltoStorage.SaveShieldStats(_shieldStats);
                _cloudSync.PushShieldStatsImmediate(_authSession, _settings, _shieldStats);
                SyncToolbarFromActiveTab();
                _ = PushStateToOpenInternalTabsAsync();
            },
            onOpenFullPage: () => { _ = OpenOrFocusInternalTabAsync("velto://shield"); }
        );
        dlg.ShowDialog(this);
    }

    private void ShowAccountMenu()
    {
        var menu = new ContextMenuStrip
        {
            Renderer = new VeltoMenuRenderer(_palette),
            ShowImageMargin = true,
            Padding = new Padding(4)
        };
        if (_authSession != null && _authSession.IsValid)
        {
            string label = string.IsNullOrWhiteSpace(_authSession.DisplayName) ? _authSession.Email : $"{_authSession.DisplayName} ({_authSession.Email})";
            menu.Items.Add(VeltoMenuFactory.Item(label, VeltoIconKind.UserAccount, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://settings")));
            menu.Items.Add(VeltoMenuFactory.Item($"Sync Now · {_lastSyncLabel}", VeltoIconKind.CloudSync, _palette, async (_, _) => await RunCloudSyncAsync(showToastTab: _activeTab)));
            menu.Items.Add(VeltoMenuFactory.Item("Velto Shield Statistics", VeltoIconKind.Shield, _palette, (_, _) => ShowShieldStatisticsModal()));
            menu.Items.Add(VeltoMenuFactory.Item("Velto Shield Full Page", VeltoIconKind.Shield, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield")));
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add(VeltoMenuFactory.Item("Sign Out", VeltoIconKind.Close, _palette, async (_, _) => await SignOutGoogleAsync(_activeTab)));
        }
        else
        {
            menu.Items.Add(VeltoMenuFactory.Item("Sign in with Google", VeltoIconKind.UserAccount, _palette, async (_, _) => await SignInWithGoogleAndSyncAsync(_activeTab)));
            menu.Items.Add(VeltoMenuFactory.Item("Velto Shield Statistics", VeltoIconKind.Shield, _palette, (_, _) => ShowShieldStatisticsModal()));
            menu.Items.Add(VeltoMenuFactory.Item("Velto Shield Full Page", VeltoIconKind.Shield, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield")));
            menu.Items.Add(VeltoMenuFactory.Item("Sync Settings", VeltoIconKind.Settings, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://settings")));
        }
        menu.Show(_accountBtn, new Point(_accountBtn.Width - 230, _accountBtn.Height + 4));
    }

    private async Task PushTelemetryToStartTabsAsync()
    {
        if (IsDisposed || WindowState == FormWindowState.Minimized || _activeTab == null || !_activeTab.Initialized || _activeTab.WebView.CoreWebView2 == null) return;
        string url = _activeTab.CurrentUrl;
        if (!url.StartsWith("velto://start", StringComparison.OrdinalIgnoreCase) &&
            !url.StartsWith("velto://incognito", StringComparison.OrdinalIgnoreCase))
        {
            return;
        }
        try
        {
            var snap = VeltoPcTelemetry.GetSnapshot();
            string json = InternalPagesRenderer.SerializeForScript(snap);
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateTelemetry) window.veltoUpdateTelemetry({json});");
        }
        catch
        {
            // Ignore transient navigation state safely
        }
    }

    private async Task PushStateToTabAsync(BrowserTabSession tab)
    {
        if (!tab.Initialized || tab.WebView.CoreWebView2 == null) return;
        if (!tab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)) return;
        string route = InternalPagesRenderer.NormalizeRoute(tab.CurrentUrl);
        string json = InternalPagesRenderer.SerializeForScript(BuildInternalState(route, tab.IsIncognito));
        await tab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.veltoUpdateState) window.veltoUpdateState({json});");
    }

    private async Task PushStateToOpenInternalTabsAsync(BrowserTabSession? excludeTab = null)
    {
        foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
        {
            if (excludeTab != null && ReferenceEquals(t, excludeTab)) continue;
            await PushStateToTabAsync(t);
        }
    }

    private async Task SyncUpdateModalToInternalTabsAsync()
    {
        string relJson = InternalPagesRenderer.SerializeForScript(_releaseInfo);
        string dlJson = InternalPagesRenderer.SerializeForScript(_updateDownload);
        string showJs = _showUpdateModal ? "true" : "false";
        string chkJs = _isCheckingUpdate ? "true" : "false";
        foreach (var t in _tabs.Where(x => x.Initialized && x.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)).ToList())
        {
            if (t.WebView.CoreWebView2 != null)
            {
                await t.WebView.CoreWebView2.ExecuteScriptAsync(
                    $"if(window.veltoSyncUpdateModal) window.veltoSyncUpdateModal({showJs}, {chkJs}, {relJson}, {dlJson});");
            }
        }
    }

    private async Task RunStartupUpdateCheckAsync()
    {
        try
        {
            await Task.Delay(1500);
            if (IsDisposed) return;
            var res = await VeltoUpdaterService.CheckLatestGitHubReleaseAsync();
            if (IsDisposed) return;
            _releaseInfo = res;
            if (res.IsUpdateAvailable)
            {
                _showUpdateModal = true;
                BeginInvoke(() =>
                {
                    _menuBtn.BadgeDotColor = _palette.Accent;
                    _menuBtn.Invalidate();
                    _ = SyncUpdateModalToInternalTabsAsync();
                });
            }
        }
        catch
        {
            // Ignore silent background update check failure
        }
    }

    private async Task OpenAndCheckUpdateModalAsync()
    {
        _showUpdateModal = true;
        _isCheckingUpdate = true;
        if (_activeTab == null || !_activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            await OpenOrFocusInternalTabAsync("velto://settings");
        }
        else
        {
            await SyncUpdateModalToInternalTabsAsync();
        }
        _releaseInfo = await VeltoUpdaterService.CheckLatestGitHubReleaseAsync(forceRefresh: true);
        _isCheckingUpdate = false;
        _menuBtn.BadgeDotColor = _releaseInfo.IsUpdateAvailable ? _palette.Accent : null;
        _menuBtn.Invalidate();
        await SyncUpdateModalToInternalTabsAsync();
    }

    private void StartUpdateDownload()
    {
        string? exeUrl = _releaseInfo?.ExeUrl;
        if (string.IsNullOrEmpty(exeUrl)) return;
        _updateDownloadCts?.Cancel();
        _updateDownloadCts?.Dispose();
        _updateDownloadCts = new CancellationTokenSource();
        var token = _updateDownloadCts.Token;

        _ = Task.Run(async () =>
        {
            await VeltoUpdaterService.DownloadExeWithProgressAsync(exeUrl, token, snap =>
            {
                _updateDownload = snap;
                if (IsDisposed) return;
                BeginInvoke(() => _ = SyncUpdateModalToInternalTabsAsync());
            });
        });
    }

    private async Task GoBackActiveTabAsync()
    {
        var t = _activeTab;
        if (t == null) return;
        if (!t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) &&
            t.WebView.CoreWebView2?.CanGoBack == true)
        {
            t.WebView.CoreWebView2.GoBack();
            return;
        }
        if (t.BackHistory.Count > 0)
        {
            t.ForwardHistory.Push(t.CurrentUrl);
            string prev = t.BackHistory.Pop();
            await NavigateTabAsync(t, prev, pushHistory: false);
        }
    }

    private async Task GoForwardActiveTabAsync()
    {
        var t = _activeTab;
        if (t == null) return;
        if (!t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) &&
            t.WebView.CoreWebView2?.CanGoForward == true)
        {
            t.WebView.CoreWebView2.GoForward();
            return;
        }
        if (t.ForwardHistory.Count > 0)
        {
            t.BackHistory.Push(t.CurrentUrl);
            string next = t.ForwardHistory.Pop();
            await NavigateTabAsync(t, next, pushHistory: false);
        }
    }

    private async Task NavigateTabAsync(BrowserTabSession tab, string url, bool pushHistory = true)
    {
        if (pushHistory && !string.Equals(tab.CurrentUrl, url, StringComparison.OrdinalIgnoreCase) && tab.Initialized)
        {
            tab.BackHistory.Push(tab.CurrentUrl);
            tab.ForwardHistory.Clear();
        }
        if (!string.Equals(tab.CurrentUrl, url, StringComparison.OrdinalIgnoreCase))
        {
            tab.TrackersBlocked = 0;
        }
        string previousUrl = tab.CurrentUrl;
        tab.CurrentUrl = url;
        if (url.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            string route = InternalPagesRenderer.NormalizeRoute(url);
            tab.PageTitle = InternalPagesRenderer.BuildPageTitle(route, tab.IsIncognito);
            tab.IsLoading = false;
            bool canInstantSwitch = tab.Initialized &&
                                    tab.InternalPageLoaded &&
                                    !tab.ExpectingInternalRender &&
                                    previousUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) &&
                                    tab.WebView.CoreWebView2 != null;
            bool switched = false;
            if (canInstantSwitch)
            {
                try
                {
                    string stateJson = InternalPagesRenderer.SerializeForScript(BuildInternalState(route, tab.IsIncognito));
                    string res = await tab.WebView.CoreWebView2!.ExecuteScriptAsync(
                        $"(() => {{ if (typeof window.veltoSwitchRoute === 'function') {{ window.veltoSwitchRoute({JsonSerializer.Serialize(route)}, {stateJson}); return 'OK'; }} return 'MISS'; }})()");
                    switched = res != null && res.Contains("OK", StringComparison.Ordinal);
                }
                catch
                {
                    switched = false;
                }
            }
            if (!switched)
            {
                tab.InternalPageLoaded = false;
                tab.ExpectingInternalRender = true;
                tab.WebView.NavigateToString(InternalPagesRenderer.BuildHtml(BuildInternalState(route, tab.IsIncognito)));
            }
            if (route == "speedtest") _ = EnsureDiagnosticsAsync();
            if (route == "vpn") _ = RefreshVpnLiveIpAsync(force: false);
            if (ReferenceEquals(_activeTab, tab))
            {
                if (_omnibox.Focused && tab.Initialized && tab.WebView.CanFocus) tab.WebView.Focus();
                UpdateBottomStatusPill(null, false);
            }
        }
        else
        {
            tab.InternalPageLoaded = false;
            tab.ExpectingInternalRender = false;
            tab.IsLoading = true;
            tab.WebView.CoreWebView2?.Navigate(url);
            if (ReferenceEquals(_activeTab, tab))
            {
                string host = PasswordVaultManager.NormalizeDomain(url);
                UpdateBottomStatusPill(string.IsNullOrEmpty(host) ? "Loading..." : $"Connecting to {host}...", true);
            }
        }
        RefreshTabStrip();
        if (ReferenceEquals(_activeTab, tab))
        {
            SyncToolbarFromActiveTab(forceOmniboxSync: true);
        }
        await Task.CompletedTask;
    }

    private void CloseTabById(string tabId)
    {
        int idx = _tabs.FindIndex(t => t.TabId == tabId);
        if (idx < 0) return;
        var t = _tabs[idx];
        if (!t.IsIncognito && !t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            _closedTabs.Push(new ClosedTabRecord { Title = t.PageTitle, Url = t.CurrentUrl, IsIncognito = t.IsIncognito });
        }

        _tabs.RemoveAt(idx);
        _webHost.Controls.Remove(t.WebView);
        t.Dispose();

        if (_tabs.Count == 0)
        {
            if (IsIncognitoWindow)
            {
                Close();
                return;
            }
            _activeTab = null;
            RefreshTabStrip();
            _ = CreateTabAsync("velto://start", incognito: false);
        }
        else
        {
            int nextIdx = Math.Min(idx, _tabs.Count - 1);
            SelectTab(_tabs[nextIdx].TabId);
        }
        PersistSessionTabsNow();
    }

    private void PersistSessionTabsNow()
    {
        if (IsIncognitoWindow || _tabs.Count == 0) return;
        try
        {
            VeltoStorage.SaveSessionTabs(_tabs.Select(t => t.CurrentUrl));
        }
        catch { }
    }

    private void CloseActiveTab()
    {
        if (_activeTab != null) CloseTabById(_activeTab.TabId);
    }

    private async Task ReopenLastClosedTabAsync()
    {
        if (_closedTabs.Count == 0)
        {
            if (_activeTab != null) await ShowWebToastAsync(_activeTab, "No recently closed tabs available");
            return;
        }
        var rec = _closedTabs.Pop();
        await CreateTabAsync(rec.Url, rec.IsIncognito);
    }

    private void SyncToolbarFromActiveTab(bool forceOmniboxSync = false)
    {
        var t = _activeTab;
        if (t == null) return;
        _omnibox.PlaceholderText = _settings.SearchEngine == SearchEngineKind.Custom
            ? "Search custom engine or type a website address..."
            : $"Search {_settings.SearchEngine} or type a website address...";
        if (forceOmniboxSync || !_omnibox.Focused)
        {
            _suppressOmniboxSuggest = true;
            try
            {
                _omnibox.Text = t.CurrentUrl;
            }
            finally
            {
                _suppressOmniboxSuggest = false;
            }
        }

        _loadingBar.SetLoading(t.IsLoading);
        _reloadBtn.IconKind = t.IsLoading ? VeltoIconKind.Stop : VeltoIconKind.Reload;
        _reloadBtn.Invalidate();

        bool isVelto = t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase);
        bool isHttps = t.CurrentUrl.StartsWith("https://", StringComparison.OrdinalIgnoreCase);
        _securityBtn.IconKind = t.IsIncognito
            ? VeltoIconKind.Incognito
            : (isVelto ? VeltoIconKind.BrandCompassPlain : VeltoIconKind.Lock);
        _securityBtn.PillText = t.IsIncognito ? "Private" : (isVelto ? "Velto" : (isHttps ? "HTTPS" : "Site"));
        _securityBtn.AutoMeasurePillWidth(56);
        _securityBtn.IconColor = t.IsIncognito ? _palette.Accent : (isHttps || isVelto ? _palette.Emerald : _palette.Amber);
        _securityBtn.PillColor = Color.FromArgb(26, _securityBtn.IconColor);
        _securityBtn.HoverColor = Color.FromArgb(50, _securityBtn.IconColor);
        _securityBtn.Invalidate();

        _shieldBtn.PillText = _shieldStats.TotalBlocked.ToString();
        _shieldBtn.AutoMeasurePillWidth(52);
        _shieldBtn.Invalidate();
        _toolTip.SetToolTip(
            _shieldBtn,
            $"Velto Shield · {_shieldStats.TotalBlocked} blocked ({ShieldStatsData.FormatBytes(_shieldStats.SavedBytes)} saved) · Click for Breakdown");

        _accountBtn.BadgeDotColor = _authSession != null && _authSession.IsValid ? _palette.Emerald : null;
        _toolTip.SetToolTip(
            _accountBtn,
            _authSession != null && _authSession.IsValid
                ? $"Google Sync Active ({_authSession.Email}) · {_lastSyncLabel}"
                : "Sign in with Google & Cloud Sync");
        _accountBtn.Invalidate();

        _backBtn.Enabled = (!isVelto && t.WebView.CoreWebView2?.CanGoBack == true) || t.BackHistory.Count > 0;
        _fwdBtn.Enabled = (!isVelto && t.WebView.CoreWebView2?.CanGoForward == true) || t.ForwardHistory.Count > 0;

        bool isBm = _bookmarks.Any(b => b.Url.Equals(t.CurrentUrl, StringComparison.OrdinalIgnoreCase));
        _bookmarkBtn.IconKind = isBm ? VeltoIconKind.StarFilled : VeltoIconKind.Star;
        _bookmarkBtn.IconColor = isBm ? _palette.Amber : _palette.TextMuted;
        _bookmarkBtn.Invalidate();

        bool locked = !PasswordVaultManager.IsUnlocked;
        if (locked && !t.IsIncognito && !isVelto)
        {
            _autofillBtn.Visible = true;
            _autofillBtn.IconKind = VeltoIconKind.Lock;
            _autofillBtn.PillText = "Unlock";
            _autofillBtn.AutoMeasurePillWidth(64);
        }
        else
        {
            var matching = PasswordVaultManager.FindMatchingCredentials(_passwords, t.CurrentUrl);
            _autofillBtn.Visible = !t.IsIncognito && !isVelto && matching.Count > 0;
            _autofillBtn.IconKind = VeltoIconKind.Key;
            _autofillBtn.PillText = matching.Count > 1 ? $"Fill ({matching.Count})" : "Fill";
            _autofillBtn.AutoMeasurePillWidth(54);
        }
        _autofillBtn.Invalidate();
        _zoomBadgeBtn.Visible = _settings.ZoomPercent != 100;
        _zoomBadgeBtn.PillText = $"{_settings.ZoomPercent}%";
        _zoomBadgeBtn.AutoMeasurePillWidth(48);
        _zoomBadgeBtn.Invalidate();
        LayoutToolbar();

        bool hasActiveDl = _downloads.Any(d => d.Status == "Downloading");
        _downloadsBtn.BadgeDotColor = hasActiveDl ? _palette.Accent : null;
        _downloadsBtn.Invalidate();
    }

    private void HandleCapturedLogin(string url, string username, string password)
    {
        if (string.IsNullOrEmpty(password)) return;
        string domain = PasswordVaultManager.NormalizeDomain(url);
        if (string.IsNullOrEmpty(domain)) return;
        bool exists = PasswordVaultManager.IsUnlocked && _passwords.Any(p =>
            PasswordVaultManager.NormalizeDomain(p.SiteUrl) == domain &&
            p.Username.Equals(username, StringComparison.OrdinalIgnoreCase) &&
            p.Password == password);
        if (exists) return;

        _pendingPassword = (url, domain, username, password);
        _savePwPromptLbl.Text = $"Save login for {domain} ({username}) to AES-256 encrypted vault?";
        _savePasswordBar.Visible = true;
    }

    private async void ConfirmSavePendingPassword()
    {
        if (_pendingPassword == null) return;
        if (!PasswordVaultManager.IsUnlocked)
        {
            await OpenOrFocusInternalTabAsync("velto://passwords");
            if (_activeTab != null) await ShowWebToastAsync(_activeTab, "Unlock vault PIN to save login");
            return;
        }
        var p = _pendingPassword.Value;
        var existing = _passwords.FirstOrDefault(x =>
            PasswordVaultManager.NormalizeDomain(x.SiteUrl) == p.Domain &&
            x.Username.Equals(p.User, StringComparison.OrdinalIgnoreCase));
        SavedPasswordEntry savedEntry;
        if (existing != null)
        {
            existing.Password = p.Pass;
            existing.UpdatedAt = DateTime.Now.ToString("MMM d, yyyy");
            savedEntry = existing;
        }
        else
        {
            savedEntry = new SavedPasswordEntry
            {
                SiteName = char.ToUpper(p.Domain[0]) + p.Domain[1..],
                SiteUrl = p.Url,
                Username = p.User,
                Password = p.Pass
            };
            _passwords.Insert(0, savedEntry);
        }
        PasswordVaultManager.SavePasswords(_passwords);
        _cloudSync.PushPasswordUpsert(_authSession, savedEntry);
        _pendingPassword = null;
        _savePasswordBar.Visible = false;
        SyncToolbarFromActiveTab();
        await PushStateToOpenInternalTabsAsync();
    }

    private async void ShowAutofillPopup()
    {
        var t = _activeTab;
        if (t == null) return;
        if (!PasswordVaultManager.IsUnlocked)
        {
            await OpenOrFocusInternalTabAsync("velto://passwords");
            return;
        }
        var matches = PasswordVaultManager.FindMatchingCredentials(_passwords, t.CurrentUrl);
        if (matches.Count == 0) return;

        if (matches.Count == 1)
        {
            var m = matches[0];
            _ = t.WebView.CoreWebView2?.ExecuteScriptAsync(PasswordVaultManager.BuildAutofillScript(m.Username, m.Password));
            return;
        }

        var menu = new ContextMenuStrip { Renderer = new VeltoMenuRenderer(_palette), ShowImageMargin = true };
        foreach (var entry in matches)
        {
            var captured = entry;
            menu.Items.Add(VeltoMenuFactory.Item($"{captured.Username} ({captured.SiteName})", VeltoIconKind.Key, _palette, (_, _) =>
                _ = t.WebView.CoreWebView2?.ExecuteScriptAsync(PasswordVaultManager.BuildAutofillScript(captured.Username, captured.Password))));
        }
        menu.Show(_autofillBtn, new Point(0, _autofillBtn.Height));
    }

    private async void ToggleActiveBookmark()
    {
        var t = _activeTab;
        if (t == null) return;
        var existing = _bookmarks.FirstOrDefault(b => b.Url.Equals(t.CurrentUrl, StringComparison.OrdinalIgnoreCase));
        if (existing != null)
        {
            _bookmarks.Remove(existing);
            _cloudSync.DeleteSubDocument(_authSession, "bookmarks", existing.Id);
        }
        else
        {
            var added = new BookmarkEntry { Title = string.IsNullOrWhiteSpace(t.PageTitle) ? t.CurrentUrl : t.PageTitle, Url = t.CurrentUrl };
            _bookmarks.Insert(0, added);
            _cloudSync.PushBookmarkUpsert(_authSession, added);
        }
        VeltoStorage.SaveBookmarks(_bookmarks);
        RebuildBookmarksBar();
        SyncToolbarFromActiveTab();
        await PushStateToOpenInternalTabsAsync();
    }

    private void RebuildBookmarksBar()
    {
        _bookmarksBar.Visible = _settings.ShowBookmarksBar && _bookmarks.Count > 0;
        _bookmarksBar.Controls.Clear();
        var prefixLbl = new Label
        {
            Text = "Bookmarks:",
            AutoSize = true,
            Font = new Font("Segoe UI", 8.5f, FontStyle.Bold),
            ForeColor = _palette.TextMuted,
            Padding = new Padding(0, Dpi(5), Dpi(6), 0),
            BackColor = Color.Transparent
        };
        _bookmarksBar.Controls.Add(prefixLbl);

        foreach (var bm in _bookmarks.Take(14))
        {
            var captured = bm;
            var iconBmp = VeltoPcTelemetry.CreateBookmarkBrandIcon(captured.Title, captured.Url);
            var btn = new Button
            {
                Text = " " + (captured.Title.Length > 20 ? captured.Title[..20] + "…" : captured.Title),
                Image = iconBmp,
                ImageAlign = ContentAlignment.MiddleLeft,
                TextImageRelation = TextImageRelation.ImageBeforeText,
                AutoSize = true,
                FlatStyle = FlatStyle.Flat,
                Height = Dpi(25),
                Font = new Font("Segoe UI", 8.5f, FontStyle.Regular),
                BackColor = _palette.ToolbarBg,
                ForeColor = _palette.TextPrimary,
                Cursor = Cursors.Hand,
                Margin = new Padding(0, 0, Dpi(6), 0),
                Padding = new Padding(Dpi(7), 0, Dpi(9), 0)
            };
            btn.FlatAppearance.BorderSize = 0;
            btn.FlatAppearance.MouseOverBackColor = _palette.HoverOverlay;
            btn.MouseEnter += (_, _) => btn.ForeColor = _palette.Accent;
            btn.MouseLeave += (_, _) => btn.ForeColor = _palette.TextPrimary;
            btn.Click += async (_, _) =>
            {
                if (_activeTab != null) await NavigateTabAsync(_activeTab, captured.Url);
            };
            _bookmarksBar.Controls.Add(btn);
        }
    }

    private void RecordHistory(string title, string url)
    {
        if (string.IsNullOrWhiteSpace(url) || !url.StartsWith("http", StringComparison.OrdinalIgnoreCase)) return;
        long nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        if (_history.Count > 0 &&
            string.Equals(_history[0].Url, url, StringComparison.OrdinalIgnoreCase) &&
            (nowMs - _history[0].VisitedAtMs) < 2500L)
        {
            if (!string.IsNullOrWhiteSpace(title) && title != url)
            {
                _history[0].Title = title;
                VeltoStorage.SaveHistoryBackground(_history);
            }
            return;
        }
        var entry = new HistoryEntry
        {
            Title = string.IsNullOrWhiteSpace(title) ? HistoryEntry.ExtractDomain(url) : title,
            Url = url,
            VisitedAt = DateTime.Now.ToString("MMM d, h:mm tt"),
            VisitedAtMs = nowMs,
            GroupName = HistoryEntry.ResolveHistoryGroupName(nowMs),
            Domain = HistoryEntry.ExtractDomain(url)
        };
        _history.Insert(0, entry);
        if (_history.Count > 1000) _history.RemoveRange(1000, _history.Count - 1000);
        VeltoStorage.SaveHistoryBackground(_history);
        _cloudSync.PushHistoryCreate(_authSession, entry);
    }

    private async Task FindInActiveTabAsync(string query, bool forward)
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || string.IsNullOrEmpty(query)) return;
        await core.ExecuteScriptAsync($"window.find({JsonSerializer.Serialize(query)}, false, {(forward ? "false" : "true")}, true);");
    }

    private Form? _chromeMenuPopup;

    private sealed class VeltoChromeMenuPopupForm : Form
    {
        protected override CreateParams CreateParams
        {
            get
            {
                var cp = base.CreateParams;
                cp.ClassStyle |= 0x20000; // CS_DROPSHADOW
                return cp;
            }
        }
    }

    private void ShowMainMenu()
    {
        if (_chromeMenuPopup != null && !_chromeMenuPopup.IsDisposed)
        {
            _chromeMenuPopup.Close();
            _chromeMenuPopup = null;
            return;
        }

        float dpi = DeviceDpi > 0 ? DeviceDpi / 96f : 1f;
        int S(int v) => Math.Max(1, (int)Math.Round(v * dpi));

        int menuWidth = S(312);
        int padX = S(6);
        int padY = S(6);
        int rowHeight = S(36);
        int rowGap = S(1);
        int sepHeight = S(11);
        int sbWidth = SystemInformation.VerticalScrollBarWidth;
        int contentWidth = menuWidth - (padX * 2) - sbWidth - S(4);

        var screenArea = Screen.FromControl(_menuBtn).WorkingArea;
        var btnScreen = _menuBtn.PointToScreen(new Point(_menuBtn.Width, _menuBtn.Height + S(4)));
        int maxMenuHeight = Math.Max(S(300), Math.Min(S(660), screenArea.Bottom - btnScreen.Y - S(12)));
        if (maxMenuHeight < S(360))
        {
            maxMenuHeight = Math.Max(S(320), Math.Min(S(640), screenArea.Height - S(40)));
        }

        var menuFont = new Font("Segoe UI", 9.5f, FontStyle.Regular);
        var shortcutFont = new Font("Segoe UI", 8.5f, FontStyle.Regular);
        var zoomValFont = new Font("Segoe UI", 8.75f, FontStyle.Bold);
        var btnFont = new Font("Segoe UI Symbol", 9.5f, FontStyle.Regular);

        var popup = new VeltoChromeMenuPopupForm
        {
            FormBorderStyle = FormBorderStyle.None,
            StartPosition = FormStartPosition.Manual,
            ShowInTaskbar = false,
            TopMost = true,
            BackColor = _palette.ToolbarBg,
            ForeColor = _palette.TextPrimary,
            Width = menuWidth,
            Height = maxMenuHeight,
            KeyPreview = true,
            Padding = new Padding(1)
        };
        popup.Paint += (_, e) =>
        {
            using var borderPen = new Pen(_palette.Border, 1f);
            e.Graphics.DrawRectangle(borderPen, 0, 0, popup.Width - 1, popup.Height - 1);
        };
        popup.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Escape) popup.Close();
        };
        popup.Deactivate += (_, _) =>
        {
            if (!popup.IsDisposed) popup.BeginInvoke(new Action(() => { if (!popup.IsDisposed) popup.Close(); }));
        };
        popup.FormClosed += (_, _) =>
        {
            if (ReferenceEquals(_chromeMenuPopup, popup)) _chromeMenuPopup = null;
            menuFont.Dispose();
            shortcutFont.Dispose();
            zoomValFont.Dispose();
            btnFont.Dispose();
            popup.Dispose();
        };

        var scrollHost = new Panel
        {
            Dock = DockStyle.Fill,
            AutoScroll = true,
            BackColor = _palette.ToolbarBg,
            Padding = new Padding(0)
        };
        var content = new Panel
        {
            Location = new Point(padX, padY),
            Width = contentWidth,
            Height = 10,
            BackColor = _palette.ToolbarBg
        };
        scrollHost.Controls.Add(content);
        popup.Controls.Add(scrollHost);

        int nextY = 0;

        void CloseThen(Action action)
        {
            popup.Close();
            if (!IsDisposed) BeginInvoke(action);
        }

        void ForwardWheel(object? s, MouseEventArgs e)
        {
            int cur = -scrollHost.AutoScrollPosition.Y;
            int step = Math.Max(S(36), Math.Abs(e.Delta) / 2);
            int next = e.Delta > 0 ? Math.Max(0, cur - step) : cur + step;
            scrollHost.AutoScrollPosition = new Point(0, next);
        }

        void AddSep()
        {
            var sep = new Panel
            {
                Location = new Point(S(8), nextY + sepHeight / 2),
                Size = new Size(contentWidth - S(16), 1),
                BackColor = _palette.Border
            };
            sep.MouseWheel += ForwardWheel;
            content.Controls.Add(sep);
            nextY += sepHeight;
        }

        void AddMenuRow(string label, VeltoIconKind iconKind, string shortcut, Action onClick, Color? iconTint = null)
        {
            var row = new Panel
            {
                Location = new Point(0, nextY),
                Size = new Size(contentWidth, rowHeight),
                Cursor = Cursors.Hand,
                BackColor = _palette.ToolbarBg
            };
            bool hovered = false;
            int iconSize = S(16);
            int iconX = S(10);
            int iconY = (rowHeight - iconSize) / 2;
            int textX = S(36);
            int rightPad = S(10);
            int shortcutReserve = string.IsNullOrEmpty(shortcut) ? 0 : S(86);

            row.Paint += (_, e) =>
            {
                e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
                e.Graphics.Clear(_palette.ToolbarBg);
                if (hovered)
                {
                    using var hb = new SolidBrush(_palette.HoverOverlay);
                    using var gp = VeltoGeometry.RoundedRect(new RectangleF(0, 1, row.Width - 1, row.Height - 2), S(8));
                    e.Graphics.FillPath(hb, gp);
                }
                VeltoVectorIcons.Draw(e.Graphics, iconKind, new RectangleF(iconX, iconY, iconSize, iconSize), iconTint ?? _palette.TextPrimary, 1.55f);

                var labelRect = new Rectangle(textX, 0, Math.Max(10, row.Width - textX - rightPad - shortcutReserve), row.Height);
                TextRenderer.DrawText(
                    e.Graphics,
                    label,
                    menuFont,
                    labelRect,
                    _palette.TextPrimary,
                    TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);

                if (!string.IsNullOrEmpty(shortcut))
                {
                    var scRect = new Rectangle(Math.Max(textX, row.Width - shortcutReserve - rightPad), 0, shortcutReserve, row.Height);
                    TextRenderer.DrawText(
                        e.Graphics,
                        shortcut,
                        shortcutFont,
                        scRect,
                        _palette.TextMuted,
                        TextFormatFlags.VerticalCenter | TextFormatFlags.Right | TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
                }
            };
            row.MouseEnter += (_, _) => { hovered = true; row.Invalidate(); };
            row.MouseLeave += (_, _) => { hovered = false; row.Invalidate(); };
            row.Click += (_, _) => CloseThen(onClick);
            row.MouseWheel += ForwardWheel;
            content.Controls.Add(row);
            nextY += rowHeight + rowGap;
        }

        // Top Account & Shield
        if (_authSession != null && _authSession.IsValid)
        {
            AddMenuRow($"Google Sync: {_authSession.Email}", VeltoIconKind.CloudSync, "", async () => await RunCloudSyncAsync(showToastTab: _activeTab), _palette.Emerald);
        }
        else
        {
            AddMenuRow("Sign in with Google", VeltoIconKind.UserAccount, "", async () => await SignInWithGoogleAndSyncAsync(_activeTab), _palette.Accent);
        }
        AddMenuRow($"Velto Shield ({_shieldStats.TotalBlocked} blocked)", VeltoIconKind.Shield, "", async () => await OpenOrFocusInternalTabAsync("velto://shield"), _palette.Emerald);
        AddSep();

        // Tabs & Windows
        AddMenuRow("New tab", VeltoIconKind.Plus, "Ctrl+T", async () => await CreateTabAsync(IsIncognitoWindow ? "velto://incognito" : "velto://start", IsIncognitoWindow));
        AddMenuRow("New window", VeltoIconKind.Globe, "Ctrl+N", () => Program.LaunchWindow("velto://start", isIncognito: false));
        AddMenuRow("New Incognito window", VeltoIconKind.Incognito, "Ctrl+Shift+N", () => Program.LaunchWindow("velto://incognito", isIncognito: true));
        if (_closedTabs.Count > 0)
        {
            AddMenuRow("Reopen closed tab", VeltoIconKind.Restore, "Ctrl+Shift+T", async () => await ReopenLastClosedTabAsync());
        }
        AddSep();

        // Inline Chrome-style Zoom Row
        int zH = S(38);
        var zoomRow = new Panel
        {
            Location = new Point(0, nextY),
            Size = new Size(contentWidth, zH),
            BackColor = _palette.ToolbarBg
        };
        int fullW = S(30);
        int zBtnW = S(30);
        int zValW = S(46);
        int zGap = S(4);
        int zRight = contentWidth - S(6);
        int fullX = zRight - fullW;
        int plusX = fullX - zGap - zBtnW;
        int valX = plusX - zValW;
        int minusX = valX - zBtnW;
        int zBtnH = S(26);
        int zBtnY = (zH - zBtnH) / 2;

        var zoomLbl = new Label
        {
            Text = "Zoom",
            AutoSize = false,
            Location = new Point(S(36), 0),
            Size = new Size(Math.Max(S(40), minusX - S(40)), zH),
            TextAlign = ContentAlignment.MiddleLeft,
            Font = menuFont,
            ForeColor = _palette.TextPrimary,
            BackColor = _palette.ToolbarBg
        };
        var zoomOutBtn = new Button
        {
            Text = "−",
            Location = new Point(minusX, zBtnY),
            Size = new Size(zBtnW, zBtnH),
            FlatStyle = FlatStyle.Flat,
            Font = btnFont,
            ForeColor = _palette.TextPrimary,
            BackColor = _palette.CardBg,
            Cursor = Cursors.Hand
        };
        zoomOutBtn.FlatAppearance.BorderColor = _palette.Border;
        var zoomValLbl = new Label
        {
            Text = $"{_settings.ZoomPercent}%",
            AutoSize = false,
            Location = new Point(valX, zBtnY),
            Size = new Size(zValW, zBtnH),
            TextAlign = ContentAlignment.MiddleCenter,
            Font = zoomValFont,
            ForeColor = _palette.TextPrimary,
            BackColor = _palette.ToolbarBg
        };
        var zoomInBtn = new Button
        {
            Text = "+",
            Location = new Point(plusX, zBtnY),
            Size = new Size(zBtnW, zBtnH),
            FlatStyle = FlatStyle.Flat,
            Font = btnFont,
            ForeColor = _palette.TextPrimary,
            BackColor = _palette.CardBg,
            Cursor = Cursors.Hand
        };
        zoomInBtn.FlatAppearance.BorderColor = _palette.Border;
        var fullBtn = new Button
        {
            Text = _isFullscreen ? "⤡" : "⛶",
            Location = new Point(fullX, zBtnY),
            Size = new Size(fullW, zBtnH),
            FlatStyle = FlatStyle.Flat,
            Font = btnFont,
            ForeColor = _palette.TextPrimary,
            BackColor = _palette.CardBg,
            Cursor = Cursors.Hand
        };
        fullBtn.FlatAppearance.BorderColor = _palette.Border;
        zoomOutBtn.Click += (_, _) => { AdjustZoom(-10); zoomValLbl.Text = $"{_settings.ZoomPercent}%"; };
        zoomInBtn.Click += (_, _) => { AdjustZoom(10); zoomValLbl.Text = $"{_settings.ZoomPercent}%"; };
        fullBtn.Click += (_, _) => CloseThen(ToggleFullscreen);
        zoomRow.Paint += (_, e) => VeltoVectorIcons.Draw(e.Graphics, VeltoIconKind.Search, new RectangleF(S(10), (zH - S(16)) / 2f, S(16), S(16)), _palette.TextMuted, 1.55f);
        zoomRow.Controls.AddRange(new Control[] { zoomLbl, zoomOutBtn, zoomValLbl, zoomInBtn, fullBtn });
        zoomRow.MouseWheel += ForwardWheel;
        foreach (Control zc in zoomRow.Controls) zc.MouseWheel += ForwardWheel;
        content.Controls.Add(zoomRow);
        nextY += zH + rowGap;
        AddSep();

        // Core Pages
        AddMenuRow("History", VeltoIconKind.History, "Ctrl+H", async () => await OpenOrFocusInternalTabAsync("velto://history"));
        AddMenuRow("Downloads", VeltoIconKind.Download, "Ctrl+J", async () => await OpenOrFocusInternalTabAsync("velto://downloads"));
        AddMenuRow("Bookmarks", VeltoIconKind.Bookmark, "", async () => await OpenOrFocusInternalTabAsync("velto://bookmarks"));
        AddMenuRow("Passwords & vault", VeltoIconKind.Key, "", async () => await OpenOrFocusInternalTabAsync("velto://passwords"));
        AddMenuRow("Extensions", VeltoIconKind.Extension, "", async () => await OpenOrFocusInternalTabAsync("velto://extensions"));
        AddMenuRow($"Velto VPN ({(_vpnState.Status == "connected" ? _vpnState.CountryCode : "Off")})", VeltoIconKind.VpnShield, "", async () => await OpenOrFocusInternalTabAsync("velto://vpn"), _vpnState.Status == "connected" ? _palette.Emerald : _palette.Accent);
        AddMenuRow("Network Speed Test", VeltoIconKind.SpeedTest, "", async () => await OpenOrFocusInternalTabAsync("velto://speedtest"));
        AddMenuRow("Clear browsing data", VeltoIconKind.History, "Ctrl+Shift+Del", async () => await OpenClearBrowsingDataModalAsync());
        AddSep();

        // Page Tools
        AddMenuRow("Find in page", VeltoIconKind.Find, "Ctrl+F", () => { _findBar.Visible = true; _findTxt.Focus(); });
        AddMenuRow("Print / Save as PDF", VeltoIconKind.Print, "Ctrl+P", () => _activeTab?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser));
        AddMenuRow("Fake Fill All Forms", VeltoIconKind.FakeFill, "Alt+Shift+F", async () => await RunFakeFillOnActiveTabAsync(), _palette.Accent);
        AddMenuRow("Create QR code", VeltoIconKind.QrScan, "", OpenPageQrGeneratorDialog);
        AddMenuRow("Take screenshot", VeltoIconKind.Palette, "", async () => await CaptureActiveTabScreenshotAsync());
        AddMenuRow("Picture-in-Picture", VeltoIconKind.SpeedTest, "", async () => await TogglePictureInPictureAsync());
        AddMenuRow("Translate page", VeltoIconKind.Globe, "", async () => await TranslateActivePageAsync());
        AddMenuRow("Toggle reader mode", VeltoIconKind.Bookmark, "", async () => await ToggleReaderModeAsync());
        AddSep();

        // Developer & Appearance
        AddMenuRow(_devToolsOpen ? "Hide Developer Tools" : "Developer Tools", VeltoIconKind.Globe, "F12", () => ToggleInPageDevTools());
        AddMenuRow("Inspect element", VeltoIconKind.Find, "Ctrl+Shift+C", async () => await StartInspectElementPickerAsync());
        if (!VeltoPcInstaller.IsInstalled())
        {
            AddMenuRow("Install Velto on PC", VeltoIconKind.Download, "", async () =>
            {
                var (_, msg) = VeltoPcInstaller.InstallToPc();
                await PushStateToOpenInternalTabsAsync();
                if (_activeTab != null) await ShowWebToastAsync(_activeTab, msg);
            });
        }
        string updateLabel = _releaseInfo?.IsUpdateAvailable == true
            ? $"Install update ({_releaseInfo.TagName})"
            : "Check for updates";
        AddMenuRow(updateLabel, VeltoIconKind.Reload, "", async () => await OpenAndCheckUpdateModalAsync());
        AddMenuRow("Switch UI style", VeltoIconKind.LayoutGrid, "", ShowUiLayoutQuickMenu);
        AddMenuRow("Themes & wallpaper", VeltoIconKind.Palette, "", async () => await OpenThemeStudioAsync());
        AddMenuRow("Settings", VeltoIconKind.Settings, "", async () => await OpenOrFocusInternalTabAsync("velto://settings"));

        content.Height = nextY + padY;
        scrollHost.AutoScrollMinSize = new Size(0, nextY + padY * 2);
        scrollHost.MouseWheel += ForwardWheel;
        content.MouseWheel += ForwardWheel;
        popup.MouseWheel += ForwardWheel;

        int desiredHeight = Math.Min(maxMenuHeight, nextY + padY * 2 + 4);
        popup.Height = desiredHeight;
        int x = Math.Max(screenArea.Left + 6, Math.Min(btnScreen.X - menuWidth, screenArea.Right - menuWidth - 6));
        int y = Math.Max(screenArea.Top + 6, Math.Min(btnScreen.Y, screenArea.Bottom - desiredHeight - 6));
        popup.Location = new Point(x, y);
        _chromeMenuPopup = popup;
        popup.Show(this);
        scrollHost.Focus();
    }

    private void ShowTabContextMenu(string tabId, Point screenPoint)
    {
        var tab = _tabs.FirstOrDefault(t => t.TabId == tabId);
        if (tab == null) return;
        var menu = new ContextMenuStrip
        {
            Renderer = new VeltoMenuRenderer(_palette),
            ShowImageMargin = true,
            Padding = new Padding(4)
        };
        menu.Items.Add(VeltoMenuFactory.Item(tab.IsPinned ? "Unpin Tab" : "Pin Tab", VeltoIconKind.Bookmark, _palette, (_, _) =>
        {
            tab.IsPinned = !tab.IsPinned;
            _tabs.Remove(tab);
            int pinnedCount = _tabs.Count(t => t.IsPinned);
            _tabs.Insert(pinnedCount, tab);
            RefreshTabStrip();
        }));
        menu.Items.Add(VeltoMenuFactory.Item("Duplicate Tab", VeltoIconKind.Plus, _palette, async (_, _) =>
        {
            await CreateTabAsync(tab.CurrentUrl, tab.IsIncognito);
        }));
        menu.Items.Add(VeltoMenuFactory.Item(tab.IsMuted ? "Unmute Tab" : "Mute Tab", VeltoIconKind.Shield, _palette, (_, _) =>
        {
            tab.IsMuted = !tab.IsMuted;
            if (tab.WebView.CoreWebView2 != null)
            {
                tab.WebView.CoreWebView2.IsMuted = tab.IsMuted;
            }
            RefreshTabStrip();
        }));
        menu.Items.Add(VeltoMenuFactory.Item("Reload Tab", VeltoIconKind.Reload, _palette, async (_, _) =>
        {
            if (tab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)) await NavigateTabAsync(tab, tab.CurrentUrl);
            else tab.WebView.Reload();
        }));
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("Close Tab", VeltoIconKind.Close, _palette, (_, _) => CloseTabById(tab.TabId)));
        if (_tabs.Count > 1)
        {
            menu.Items.Add(VeltoMenuFactory.Item("Close Other Tabs", VeltoIconKind.Close, _palette, (_, _) =>
            {
                var toClose = _tabs.Where(t => !ReferenceEquals(t, tab) && !t.IsPinned).ToList();
                foreach (var other in toClose)
                {
                    if (!other.IsIncognito && !other.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
                    {
                        _closedTabs.Push(new ClosedTabRecord { Title = other.PageTitle, Url = other.CurrentUrl, IsIncognito = other.IsIncognito });
                    }
                    _tabs.Remove(other);
                    _webHost.Controls.Remove(other.WebView);
                    other.Dispose();
                }
                if (_activeTab == null || !_tabs.Contains(_activeTab)) SelectTab(tab.TabId);
                else RefreshTabStrip();
            }));
        }
        menu.Show(screenPoint);
    }

    private void AdjustZoom(int delta)
    {
        _settings.ZoomPercent = Math.Clamp(_settings.ZoomPercent + delta, 50, 200);
        VeltoStorage.SaveSettings(_settings);
        ApplyZoomAll();
    }

    private void ApplyZoomAll()
    {
        foreach (var tab in _tabs)
        {
            tab.WebView.ZoomFactor = _settings.ZoomPercent / 100.0;
        }
        _zoomBadgeBtn.Visible = _settings.ZoomPercent != 100;
        _zoomBadgeBtn.PillText = $"{_settings.ZoomPercent}%";
        _zoomBadgeBtn.AutoMeasurePillWidth(48);
        _zoomBadgeBtn.Invalidate();
        LayoutOmnibox();
    }

    private void ToggleFullscreen()
    {
        if (_isFullscreen)
        {
            _isFullscreen = false;
            FormBorderStyle = FormBorderStyle.Sizable;
            WindowState = _preFullscreenState;
            if (_preFullscreenState == FormWindowState.Normal)
            {
                Bounds = _preFullscreenBounds;
            }
            _tabStripRow.Visible = true;
            _toolbarRow.Visible = true;
            _loadingBar.Visible = true;
            RebuildBookmarksBar();
        }
        else
        {
            _isFullscreen = true;
            _preFullscreenState = WindowState;
            _preFullscreenBounds = Bounds;
            _tabStripRow.Visible = false;
            _toolbarRow.Visible = false;
            _loadingBar.Visible = false;
            _bookmarksBar.Visible = false;
            FormBorderStyle = FormBorderStyle.None;
            WindowState = FormWindowState.Normal;
            Bounds = Screen.FromControl(this).Bounds;
        }
        ApplyDevicePresetLayout();
        PositionStatusBubble();
    }

    private async Task OpenClearBrowsingDataModalAsync()
    {
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            _activeTab.CurrentUrl.StartsWith("velto://history", StringComparison.OrdinalIgnoreCase))
        {
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync("if(window.__openClearHistModal) window.__openClearHistModal();");
            return;
        }
        _pendingClearHistoryModal = true;
        await OpenOrFocusInternalTabAsync("velto://history");
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            _activeTab.CurrentUrl.StartsWith("velto://history", StringComparison.OrdinalIgnoreCase) && _pendingClearHistoryModal)
        {
            _pendingClearHistoryModal = false;
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync("if(window.__openClearHistModal) window.__openClearHistModal();");
        }
    }

    private void RecordDevToolsNetwork(string method, string status, string resourceType, string url, bool blocked, bool updateExisting = false)
    {
        lock (_networkLogsLock)
        {
            if (updateExisting)
            {
                for (int i = _networkLogs.Count - 1; i >= 0; i--)
                {
                    if (!_networkLogs[i].Blocked && string.Equals(_networkLogs[i].Url, url, StringComparison.OrdinalIgnoreCase) && _networkLogs[i].Status == "Pending")
                    {
                        _networkLogs[i].Status = status;
                        goto RefreshUi;
                    }
                }
            }
            _networkLogs.Add(new DevToolsNetworkEntry
            {
                Time = DateTime.Now.ToString("HH:mm:ss"),
                Method = string.IsNullOrWhiteSpace(method) ? "GET" : method,
                Status = status,
                ResourceType = resourceType,
                Url = url,
                Blocked = blocked
            });
            if (_networkLogs.Count > 200)
            {
                _networkLogs.RemoveRange(0, _networkLogs.Count - 200);
            }
        }
    RefreshUi:
        if (_devToolsOpen && _devToolsActiveTab == "network" && !IsDisposed)
        {
            BeginInvoke(() => RefreshDevToolsNetworkList());
        }
    }

    private const string DevToolsDocumentHookScript = """
(function(){
  if (window.__veltoDtHookInstalled) return;
  window.__veltoDtHookInstalled = true;

  document.addEventListener('contextmenu', function(ev) {
    window.__veltoLastCtxTarget = ev.target || null;
  }, true);

  function postDt(obj) {
    try {
      if (window.chrome && window.chrome.webview && window.chrome.webview.postMessage) {
        window.chrome.webview.postMessage(JSON.stringify(obj));
      }
    } catch (_) {}
  }

  function fmtArgs(args) {
    var out = [];
    for (var i = 0; i < args.length; i++) {
      var a = args[i];
      if (a instanceof Error) {
        out.push(a.stack || (a.name + ': ' + a.message));
      } else if (typeof a === 'object' && a !== null) {
        try { out.push(JSON.stringify(a)); } catch (_) { out.push(String(a)); }
      } else {
        out.push(String(a));
      }
    }
    return out.join(' ').slice(0, 1200);
  }

  ['log', 'info', 'warn', 'error', 'debug'].forEach(function(lvl) {
    var orig = console[lvl];
    if (typeof orig !== 'function') return;
    console[lvl] = function() {
      try { postDt({ type: 'velto_dt_console', level: lvl.toUpperCase(), text: fmtArgs(arguments) }); } catch (_) {}
      return orig.apply(console, arguments);
    };
  });

  window.addEventListener('error', function(ev) {
    var loc = ev.filename ? (' (' + ev.filename + ':' + ev.lineno + ')') : '';
    postDt({ type: 'velto_dt_console', level: 'ERROR', text: (ev.message || 'Script error') + loc });
  });

  window.addEventListener('unhandledrejection', function(ev) {
    var r = ev.reason;
    var txt = (r && r.stack) ? r.stack : String(r || 'Unhandled promise rejection');
    postDt({ type: 'velto_dt_console', level: 'ERROR', text: 'UnhandledRejection: ' + txt });
  });

  function uniqueSelector(el) {
    if (!el || el.nodeType !== 1) return '';
    if (el.id) return '#' + CSS.escape(el.id);
    var parts = [];
    var cur = el;
    var depth = 0;
    while (cur && cur.nodeType === 1 && depth < 6) {
      var tag = cur.tagName.toLowerCase();
      if (cur.id) { parts.unshift('#' + CSS.escape(cur.id)); break; }
      var part = tag;
      var cls = (typeof cur.className === 'string' ? cur.className.trim() : '');
      if (cls) {
        var tokens = cls.split(/\s+/).filter(Boolean).slice(0, 2);
        if (tokens.length) part += '.' + tokens.map(function(c){ return CSS.escape(c); }).join('.');
      }
      var parent = cur.parentElement;
      if (parent) {
        var sibs = Array.prototype.filter.call(parent.children, function(ch){ return ch.tagName === cur.tagName; });
        if (sibs.length > 1) {
          part += ':nth-of-type(' + (sibs.indexOf(cur) + 1) + ')';
        }
      }
      parts.unshift(part);
      if (tag === 'body' || tag === 'html') break;
      cur = parent;
      depth++;
    }
    return parts.join(' > ');
  }

  window.__veltoInspectElement = function(el) {
    if (!el || el.nodeType !== 1) return;
    if (el.id && el.id.indexOf('__velto_inspect_') === 0) return;
    var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : { width: 0, height: 0, left: 0, top: 0 };
    var cs = window.getComputedStyle ? window.getComputedStyle(el) : null;
    var attrs = [];
    if (el.attributes) {
      for (var i = 0; i < Math.min(el.attributes.length, 16); i++) {
        attrs.push(el.attributes[i].name + '="' + el.attributes[i].value + '"');
      }
    }
    var styles = cs ? [
      'display: ' + cs.display,
      'position: ' + cs.position,
      'width x height: ' + Math.round(rect.width) + 'px × ' + Math.round(rect.height) + 'px',
      'color: ' + cs.color,
      'background: ' + cs.backgroundColor,
      'font: ' + cs.fontSize + ' ' + cs.fontFamily,
      'margin: ' + cs.marginTop + ' ' + cs.marginRight + ' ' + cs.marginBottom + ' ' + cs.marginLeft,
      'padding: ' + cs.paddingTop + ' ' + cs.paddingRight + ' ' + cs.paddingBottom + ' ' + cs.paddingLeft,
      'border: ' + cs.borderTopWidth + ' ' + cs.borderTopStyle + ' ' + cs.borderTopColor,
      'box-sizing: ' + cs.boxSizing + ' | z-index: ' + cs.zIndex
    ].join('\n') : '';

    var boxSummary = cs ? (
      Math.round(rect.width) + '×' + Math.round(rect.height) + 'px' +
      ' · Margin(' + cs.marginTop + ',' + cs.marginRight + ',' + cs.marginBottom + ',' + cs.marginLeft + ')' +
      ' · Padding(' + cs.paddingTop + ',' + cs.paddingRight + ',' + cs.paddingBottom + ',' + cs.paddingLeft + ')'
    ) : '';

    postDt({
      type: 'velto_dt_inspect_hit',
      selector: uniqueSelector(el),
      tag: el.tagName.toLowerCase(),
      idAttr: el.id || '',
      classAttr: typeof el.className === 'string' ? el.className : '',
      inlineStyle: el.getAttribute('style') || '',
      attributesSummary: attrs.join(' '),
      boxModel: boxSummary,
      computedStyles: styles,
      outerHtml: (el.outerHTML || '').slice(0, 65000)
    });
  };

  window.__veltoInspectAt = function(x, y) {
    var el = window.__veltoLastCtxTarget;
    if (!el || !document.contains(el)) {
      el = document.elementFromPoint(x, y);
    }
    if (!el) el = document.body || document.documentElement;
    window.__veltoInspectElement(el);
  };

  window.__veltoStopInspectPicker = function(notify) {
    if (window.__veltoPickerCleanup) {
      window.__veltoPickerCleanup();
      window.__veltoPickerCleanup = null;
    }
    if (notify) postDt({ type: 'velto_dt_inspect_cancel' });
  };

  window.__veltoStartInspectPicker = function() {
    window.__veltoStopInspectPicker(false);
    var box = document.createElement('div');
    box.id = '__velto_inspect_box';
    box.style.cssText = 'position:fixed;pointer-events:none;z-index:2147483646;border:2px solid #38bdf8;background:rgba(56,189,248,0.16);border-radius:3px;display:none;box-shadow:0 0 0 1px rgba(15,23,42,0.5);';
    var tip = document.createElement('div');
    tip.id = '__velto_inspect_tip';
    tip.style.cssText = 'position:fixed;pointer-events:none;z-index:2147483647;background:#0f172a;color:#f8fafc;border:1px solid #38bdf8;border-radius:6px;padding:3px 8px;font:600 11px Consolas,monospace;display:none;white-space:nowrap;';
    (document.body || document.documentElement).appendChild(box);
    (document.body || document.documentElement).appendChild(tip);

    function onMove(ev) {
      var t = document.elementFromPoint(ev.clientX, ev.clientY);
      if (!t || (t.id && t.id.indexOf('__velto_inspect_') === 0)) return;
      var r = t.getBoundingClientRect();
      box.style.display = 'block';
      box.style.left = r.left + 'px';
      box.style.top = r.top + 'px';
      box.style.width = Math.max(2, r.width) + 'px';
      box.style.height = Math.max(2, r.height) + 'px';
      var lbl = t.tagName.toLowerCase() + (t.id ? '#' + t.id : '') + (typeof t.className === 'string' && t.className.trim() ? '.' + t.className.trim().split(/\s+/).slice(0, 2).join('.') : '') + ' · ' + Math.round(r.width) + '×' + Math.round(r.height);
      tip.textContent = lbl;
      tip.style.display = 'block';
      tip.style.left = Math.min(window.innerWidth - 260, Math.max(6, ev.clientX + 10)) + 'px';
      tip.style.top = (r.top > 30 ? r.top - 26 : Math.min(window.innerHeight - 28, r.bottom + 6)) + 'px';
    }
    function onClick(ev) {
      ev.preventDefault();
      ev.stopPropagation();
      var t = document.elementFromPoint(ev.clientX, ev.clientY) || ev.target;
      window.__veltoStopInspectPicker(false);
      window.__veltoInspectElement(t);
    }
    function onKey(ev) {
      if (ev.key === 'Escape') {
        ev.preventDefault();
        ev.stopPropagation();
        window.__veltoStopInspectPicker(true);
      }
    }
    document.addEventListener('mousemove', onMove, true);
    document.addEventListener('click', onClick, true);
    document.addEventListener('keydown', onKey, true);
    window.__veltoPickerCleanup = function() {
      document.removeEventListener('mousemove', onMove, true);
      document.removeEventListener('click', onClick, true);
      document.removeEventListener('keydown', onKey, true);
      if (box.parentNode) box.parentNode.removeChild(box);
      if (tip.parentNode) tip.parentNode.removeChild(tip);
    };
  };
})();
""";

    private async Task StartInspectElementPickerAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null) return;
        if (_dtInspectActive)
        {
            _dtInspectActive = false;
            UpdateInspectButtonState();
            await core.ExecuteScriptAsync("if(window.__veltoStopInspectPicker) window.__veltoStopInspectPicker(false);");
            return;
        }
        _dtInspectActive = true;
        ToggleInPageDevTools("elements");
        UpdateInspectButtonState();
        await core.ExecuteScriptAsync(DevToolsDocumentHookScript + "\nif(window.__veltoStartInspectPicker) window.__veltoStartInspectPicker();");
    }

    private async Task InspectContextTargetAsync(BrowserTabSession tab, int clientX, int clientY)
    {
        var core = tab.WebView.CoreWebView2;
        if (core == null) return;
        if (!ReferenceEquals(_activeTab, tab)) SelectTab(tab.TabId);
        ToggleInPageDevTools("elements");
        await core.ExecuteScriptAsync(DevToolsDocumentHookScript + $"\nif(window.__veltoInspectAt) window.__veltoInspectAt({clientX} / (window.devicePixelRatio || 1), {clientY} / (window.devicePixelRatio || 1));");
    }

    private async Task RunFakeFillOnActiveTabAsync(BrowserTabSession? specificTab = null)
    {
        var extEnabled = _extensions.Any(x => string.Equals(x.ScriptKey, "fake_fill", StringComparison.OrdinalIgnoreCase) && x.Enabled);
        var targetTab = specificTab;
        if (targetTab == null)
        {
            if (_activeTab != null && _activeTab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                targetTab = _activeTab;
            }
            else
            {
                targetTab = _tabs.FirstOrDefault(t => t.Initialized && t.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase));
            }
        }
        if (targetTab == null || targetTab.WebView.CoreWebView2 == null)
        {
            if (_activeTab != null) await ShowWebToastAsync(_activeTab, "Open a website tab with a form first to run Fake Fill");
            return;
        }
        if (!extEnabled)
        {
            if (_activeTab != null) await ShowWebToastAsync(_activeTab, "Enable Fake Fill extension in velto://extensions first");
            return;
        }
        if (!ReferenceEquals(_activeTab, targetTab)) SelectTab(targetTab.TabId);
        string rawCount = await targetTab.WebView.CoreWebView2.ExecuteScriptAsync(ExtensionsEngine.BuildFakeFillRunScript());
        int count = int.TryParse(rawCount.Trim('"'), out int c) ? c : 0;
        RecordDevToolsConsole("INFO", $"Fake Fill populated {count} form field(s) on {PasswordVaultManager.NormalizeDomain(targetTab.CurrentUrl)}");
    }

    private void UpdateInspectButtonState()
    {
        if (_dtInspectBtn == null || _dtInspectBtn.IsDisposed) return;
        _dtInspectBtn.Text = _dtInspectActive ? "↖ Picking (Esc)" : "↖ Inspect";
        _dtInspectBtn.BackColor = _dtInspectActive ? _palette.Accent : Color.Transparent;
        _dtInspectBtn.ForeColor = _dtInspectActive ? Color.White : _palette.TextPrimary;
    }

    private void RecordDevToolsConsole(string level, string message)
    {
        lock (_consoleLogsLock)
        {
            _consoleLogs.Add(new DevToolsConsoleEntry
            {
                Time = DateTime.Now.ToString("HH:mm:ss"),
                Level = level,
                Message = message
            });
            if (_consoleLogs.Count > 500)
            {
                _consoleLogs.RemoveRange(0, _consoleLogs.Count - 500);
            }
        }
        if (_devToolsOpen && _devToolsActiveTab == "console" && !IsDisposed)
        {
            BeginInvoke(() => RefreshDevToolsConsoleBox());
        }
    }

    private void RefreshDevToolsConsoleBox()
    {
        if (_dtConsoleLogBox == null || _dtConsoleLogBox.IsDisposed) return;
        string levelFilter = _dtConsoleLevelCombo?.SelectedItem?.ToString() ?? "All";
        List<DevToolsConsoleEntry> snap;
        lock (_consoleLogsLock)
        {
            snap = _consoleLogs.ToList();
        }
        var lines = new List<string>();
        foreach (var e in snap)
        {
            if (levelFilter != "All" && !string.Equals(e.Level, levelFilter.ToUpperInvariant(), StringComparison.OrdinalIgnoreCase))
            {
                if (!(levelFilter == "Log" && (e.Level == "LOG" || e.Level == "INFO" || e.Level == "DEBUG")))
                {
                    continue;
                }
            }
            lines.Add($"[{e.Time}] [{e.Level}] {e.Message}");
        }
        _dtConsoleLogBox.Text = string.Join(Environment.NewLine, lines);
        _dtConsoleLogBox.SelectionStart = _dtConsoleLogBox.TextLength;
        _dtConsoleLogBox.ScrollToCaret();
        if (_dtConsoleCountLbl != null)
        {
            _dtConsoleCountLbl.Text = $"{lines.Count} message(s)";
        }
    }

    private void ApplyDevToolsInspectPayload(JsonElement root)
    {
        string selector = GetStr(root, "selector");
        string tag = GetStr(root, "tag");
        string classAttr = GetStr(root, "classAttr");
        string inlineStyle = GetStr(root, "inlineStyle");
        string boxModel = GetStr(root, "boxModel");
        string computed = GetStr(root, "computedStyles");
        string outerHtml = GetStr(root, "outerHtml");

        _lastInspectedSelector = selector;
        UpdateInspectButtonState();
        ToggleInPageDevTools("elements");

        if (_dtElemSelectedLbl != null) _dtElemSelectedLbl.Text = string.IsNullOrEmpty(selector) ? "Selected: <" + tag + ">" : "Selected: " + selector;
        if (_dtElemBoxModelLbl != null) _dtElemBoxModelLbl.Text = string.IsNullOrEmpty(boxModel) ? "Box Model: --" : "Box: " + boxModel;
        if (_dtElemInlineStyleInput != null) _dtElemInlineStyleInput.Text = inlineStyle;
        if (_dtElemClassInput != null) _dtElemClassInput.Text = classAttr;
        if (_dtElemStylesBox != null) _dtElemStylesBox.Text = computed;
        if (_dtElementsBox != null) _dtElementsBox.Text = outerHtml;
        if (_dtElementsSummaryLbl != null) _dtElementsSummaryLbl.Text = $"Inspected <{tag}>";
    }

    private async Task ApplyInspectedElementMutationAsync(string action)
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || string.IsNullOrWhiteSpace(_lastInspectedSelector)) return;
        string selJson = JsonSerializer.Serialize(_lastInspectedSelector);
        string script = action switch
        {
            "style" => $"(function(){{ var el=document.querySelector({selJson}); if(!el) return; el.setAttribute('style', {JsonSerializer.Serialize(_dtElemInlineStyleInput?.Text ?? "")}); if(window.__veltoInspectElement) window.__veltoInspectElement(el); }})()",
            "class" => $"(function(){{ var el=document.querySelector({selJson}); if(!el) return; el.className={JsonSerializer.Serialize(_dtElemClassInput?.Text ?? "")}; if(window.__veltoInspectElement) window.__veltoInspectElement(el); }})()",
            "scroll" => $"(function(){{ var el=document.querySelector({selJson}); if(el){{ el.scrollIntoView({{behavior:'smooth',block:'center'}}); var o=el.style.outline; el.style.outline='2px solid #38bdf8'; setTimeout(function(){{ el.style.outline=o; }}, 1200); }} }})()",
            "hide" => $"(function(){{ var el=document.querySelector({selJson}); if(!el) return; el.style.display=(el.style.display==='none'?'':'none'); if(window.__veltoInspectElement) window.__veltoInspectElement(el); }})()",
            "remove" => $"(function(){{ var el=document.querySelector({selJson}); if(el) el.remove(); }})()",
            _ => ""
        };
        if (string.IsNullOrEmpty(script)) return;
        await core.ExecuteScriptAsync(script);
        if (action == "remove")
        {
            _lastInspectedSelector = "";
            if (_dtElemSelectedLbl != null) _dtElemSelectedLbl.Text = "Element removed from DOM";
            await RefreshDevToolsActiveViewAsync();
        }
    }

    private void BuildDevToolsUi()
    {
        var leftTabs = new FlowLayoutPanel { Dock = DockStyle.Left, AutoSize = true, WrapContents = false, Padding = Padding.Empty, Margin = Padding.Empty };
        var rightBtns = new FlowLayoutPanel { Dock = DockStyle.Right, AutoSize = true, WrapContents = false, FlowDirection = FlowDirection.RightToLeft, Padding = Padding.Empty, Margin = Padding.Empty };

        Button MakeHeaderBtn(string text, bool isTab, string? tabKey = null)
        {
            var b = new Button
            {
                Text = text,
                AutoSize = true,
                Height = 26,
                FlatStyle = FlatStyle.Flat,
                Cursor = Cursors.Hand,
                Font = new Font("Segoe UI", isTab ? 8.8f : 8.4f, isTab ? FontStyle.Bold : FontStyle.Regular),
                Margin = new Padding(0, 1, 4, 1),
                Padding = new Padding(8, 0, 8, 0)
            };
            b.FlatAppearance.BorderSize = 0;
            if (isTab && tabKey != null)
            {
                _devToolsTabBtns[tabKey] = b;
                b.Click += async (_, _) =>
                {
                    _devToolsActiveTab = tabKey;
                    ShowDevToolsSubView(tabKey);
                    await RefreshDevToolsActiveViewAsync();
                };
            }
            return b;
        }

        _dtInspectBtn = MakeHeaderBtn("↖ Inspect", false);
        _dtInspectBtn.Click += async (_, _) => await StartInspectElementPickerAsync();
        leftTabs.Controls.Add(_dtInspectBtn);
        leftTabs.Controls.Add(MakeHeaderBtn("Elements", true, "elements"));
        leftTabs.Controls.Add(MakeHeaderBtn("Console", true, "console"));
        leftTabs.Controls.Add(MakeHeaderBtn("Network", true, "network"));
        leftTabs.Controls.Add(MakeHeaderBtn("Sources", true, "sources"));
        leftTabs.Controls.Add(MakeHeaderBtn("Application", true, "storage"));
        leftTabs.Controls.Add(MakeHeaderBtn("Device", true, "device"));
        leftTabs.Controls.Add(MakeHeaderBtn("Settings", true, "settings"));

        _dtCloseBtn = MakeHeaderBtn("✕", false);
        _dtCloseBtn.Click += (_, _) => ToggleInPageDevTools();
        _dtPopOutBtn = MakeHeaderBtn("Pop Out Chrome DevTools", false);
        _dtPopOutBtn.Click += (_, _) => _activeTab?.WebView.CoreWebView2?.OpenDevToolsWindow();
        _dtClearBtn = MakeHeaderBtn("Clear", false);
        _dtClearBtn.Click += (_, _) =>
        {
            if (_devToolsActiveTab == "console")
            {
                lock (_consoleLogsLock) { _consoleLogs.Clear(); }
                RefreshDevToolsConsoleBox();
            }
            else if (_devToolsActiveTab == "network")
            {
                lock (_networkLogsLock) { _networkLogs.Clear(); }
                RefreshDevToolsNetworkList();
                if (_dtNetworkDetailsBox != null) _dtNetworkDetailsBox.Text = "";
            }
        };
        _dtRefreshBtn = MakeHeaderBtn("Refresh", false);
        _dtRefreshBtn.Click += async (_, _) => await RefreshDevToolsActiveViewAsync(forceDomRefresh: true);
        _dtDockToggleBtn = MakeHeaderBtn("Dock Right", false);
        _dtDockToggleBtn.Click += (_, _) =>
        {
            _devToolsDockRight = !_devToolsDockRight;
            ApplyDevToolsDockPlacement();
        };

        rightBtns.Controls.AddRange(new Control[] { _dtCloseBtn, _dtPopOutBtn, _dtClearBtn, _dtRefreshBtn, _dtDockToggleBtn });
        _devToolsHeader.Controls.Add(leftTabs);
        _devToolsHeader.Controls.Add(rightBtns);

        // Elements view (DOM + Selected Element Inspector + Box Model + Live CSS/Class Editor)
        _dtElementsView = new Panel { Dock = DockStyle.Fill, Visible = false };
        var elemTop = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 32, WrapContents = false };
        var elemPickBtn = new Button { Text = "↖ Pick Element", AutoSize = true, Height = 26, FlatStyle = FlatStyle.Flat };
        elemPickBtn.FlatAppearance.BorderColor = _palette.Border;
        var elemInspectBtn = new Button { Text = "↻ Format DOM", AutoSize = true, Height = 26, FlatStyle = FlatStyle.Flat };
        elemInspectBtn.FlatAppearance.BorderColor = _palette.Border;
        var elemCopyBtn = new Button { Text = "Copy HTML", AutoSize = true, Height = 26, FlatStyle = FlatStyle.Flat };
        elemCopyBtn.FlatAppearance.BorderColor = _palette.Border;
        var elemCopySelBtn = new Button { Text = "Copy Selector", AutoSize = true, Height = 26, FlatStyle = FlatStyle.Flat };
        elemCopySelBtn.FlatAppearance.BorderColor = _palette.Border;
        _dtElementsSummaryLbl = new Label { AutoSize = true, Padding = new Padding(8, 6, 0, 0), Text = "Ready", ForeColor = _palette.TextMuted };
        elemPickBtn.Click += async (_, _) => await StartInspectElementPickerAsync();
        elemInspectBtn.Click += async (_, _) => await RefreshDevToolsActiveViewAsync(forceDomRefresh: true);
        elemCopyBtn.Click += (_, _) => { if (!string.IsNullOrEmpty(_dtElementsBox?.Text)) Clipboard.SetText(_dtElementsBox.Text); };
        elemCopySelBtn.Click += (_, _) => { if (!string.IsNullOrEmpty(_lastInspectedSelector)) Clipboard.SetText(_lastInspectedSelector); };
        elemTop.Controls.AddRange(new Control[] { elemPickBtn, elemInspectBtn, elemCopyBtn, elemCopySelBtn, _dtElementsSummaryLbl });

        var elemSplit = new SplitContainer { Dock = DockStyle.Fill, Orientation = Orientation.Vertical, SplitterDistance = 520 };
        _dtElementsBox = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Both,
            WordWrap = false,
            Font = new Font("Cascadia Mono", 9.0f)
        };
        elemSplit.Panel1.Controls.Add(_dtElementsBox);

        var inspHost = new Panel { Dock = DockStyle.Fill, Padding = new Padding(8, 4, 4, 4) };
        _dtElemSelectedLbl = new Label { Dock = DockStyle.Top, Height = 22, Text = "Styles · Select an element to inspect", Font = new Font("Segoe UI", 8.8f, FontStyle.Bold), AutoEllipsis = true, UseMnemonic = false };
        _dtElemBoxModelLbl = new Label { Dock = DockStyle.Top, Height = 22, Text = "Box Model: margin · border · padding · content", Font = new Font("Consolas", 8.2f), AutoEllipsis = true, UseMnemonic = false };

        var styleEditRow = new Panel { Dock = DockStyle.Top, Height = 28, Padding = new Padding(0, 2, 0, 2) };
        var applyStyleBtn = new Button { Dock = DockStyle.Right, Width = 78, Text = "Apply", FlatStyle = FlatStyle.Flat };
        applyStyleBtn.FlatAppearance.BorderColor = _palette.Border;
        _dtElemInlineStyleInput = new TextBox { Dock = DockStyle.Fill, Font = new Font("Consolas", 8.6f), PlaceholderText = "element.style { color: #1a73e8; }" };
        applyStyleBtn.Click += async (_, _) => await ApplyInspectedElementMutationAsync("style");
        _dtElemInlineStyleInput.KeyDown += async (_, e) => { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; await ApplyInspectedElementMutationAsync("style"); } };
        styleEditRow.Controls.Add(_dtElemInlineStyleInput);
        styleEditRow.Controls.Add(applyStyleBtn);

        var classEditRow = new Panel { Dock = DockStyle.Top, Height = 28, Padding = new Padding(0, 2, 0, 2) };
        var applyClassBtn = new Button { Dock = DockStyle.Right, Width = 78, Text = "Set Class", FlatStyle = FlatStyle.Flat };
        applyClassBtn.FlatAppearance.BorderColor = _palette.Border;
        _dtElemClassInput = new TextBox { Dock = DockStyle.Fill, Font = new Font("Consolas", 8.6f), PlaceholderText = "classList (e.g. card active)..." };
        applyClassBtn.Click += async (_, _) => await ApplyInspectedElementMutationAsync("class");
        _dtElemClassInput.KeyDown += async (_, e) => { if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; await ApplyInspectedElementMutationAsync("class"); } };
        classEditRow.Controls.Add(_dtElemClassInput);
        classEditRow.Controls.Add(applyClassBtn);

        var elemActRow = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 30, WrapContents = false };
        var elScrollBtn = new Button { Text = "Scroll into view", AutoSize = true, Height = 24, FlatStyle = FlatStyle.Flat };
        elScrollBtn.FlatAppearance.BorderColor = _palette.Border;
        var elHideBtn = new Button { Text = "Hide element", AutoSize = true, Height = 24, FlatStyle = FlatStyle.Flat };
        elHideBtn.FlatAppearance.BorderColor = _palette.Border;
        var elDeleteBtn = new Button { Text = "Delete element", AutoSize = true, Height = 24, FlatStyle = FlatStyle.Flat };
        elDeleteBtn.FlatAppearance.BorderColor = _palette.Border;
        elScrollBtn.Click += async (_, _) => await ApplyInspectedElementMutationAsync("scroll");
        elHideBtn.Click += async (_, _) => await ApplyInspectedElementMutationAsync("hide");
        elDeleteBtn.Click += async (_, _) => await ApplyInspectedElementMutationAsync("remove");
        elemActRow.Controls.AddRange(new Control[] { elScrollBtn, elHideBtn, elDeleteBtn });

        _dtElemStylesBox = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 8.6f),
            PlaceholderText = "Computed styles appear here when you inspect an element..."
        };
        inspHost.Controls.Add(_dtElemStylesBox);
        inspHost.Controls.Add(elemActRow);
        inspHost.Controls.Add(classEditRow);
        inspHost.Controls.Add(styleEditRow);
        inspHost.Controls.Add(_dtElemBoxModelLbl);
        inspHost.Controls.Add(_dtElemSelectedLbl);
        elemSplit.Panel2.Controls.Add(inspHost);

        _dtElementsView.Controls.Add(elemSplit);
        _dtElementsView.Controls.Add(elemTop);

        // Console view
        _dtConsoleView = new Panel { Dock = DockStyle.Fill, Visible = true };
        var consoleTopRow = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 30, WrapContents = false };
        _dtConsoleLevelCombo = new ComboBox { Width = 96, DropDownStyle = ComboBoxStyle.DropDownList };
        _dtConsoleLevelCombo.Items.AddRange(new object[] { "All", "Log", "Warn", "Error" });
        _dtConsoleLevelCombo.SelectedIndex = 0;
        _dtConsoleLevelCombo.SelectedIndexChanged += (_, _) => RefreshDevToolsConsoleBox();
        var conFakeFillBtn = new Button { Text = "⚡ Fake Fill Forms", AutoSize = true, Height = 25 };
        conFakeFillBtn.Click += async (_, _) => await RunFakeFillOnActiveTabAsync();
        _dtConsoleCountLbl = new Label { AutoSize = true, Padding = new Padding(8, 5, 0, 0), Text = "0 message(s)" };
        consoleTopRow.Controls.AddRange(new Control[] { _dtConsoleLevelCombo, conFakeFillBtn, _dtConsoleCountLbl });

        var consoleInputRow = new Panel { Dock = DockStyle.Bottom, Height = 32, Padding = new Padding(0, 4, 0, 0) };
        var promptLbl = new Label { Dock = DockStyle.Left, Width = 20, Text = ">", TextAlign = ContentAlignment.MiddleCenter, Font = new Font("Consolas", 10f, FontStyle.Bold) };
        var runJsBtn = new Button { Dock = DockStyle.Right, Width = 64, Text = "Run" };
        _dtConsoleInputBox = new TextBox { Dock = DockStyle.Fill, Font = new Font("Consolas", 9.5f), PlaceholderText = "Evaluate JavaScript expression on active page (Up/Down for history, Enter to run)..." };
        runJsBtn.Click += async (_, _) => await RunConsoleExpressionAsync();
        _dtConsoleInputBox.KeyDown += async (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                await RunConsoleExpressionAsync();
            }
            else if (e.KeyCode == Keys.Up && _consoleReplHistory.Count > 0)
            {
                e.SuppressKeyPress = true;
                _consoleReplHistoryIndex = Math.Max(0, _consoleReplHistoryIndex - 1);
                _dtConsoleInputBox.Text = _consoleReplHistory[_consoleReplHistoryIndex];
                _dtConsoleInputBox.SelectionStart = _dtConsoleInputBox.TextLength;
            }
            else if (e.KeyCode == Keys.Down && _consoleReplHistory.Count > 0)
            {
                e.SuppressKeyPress = true;
                if (_consoleReplHistoryIndex < _consoleReplHistory.Count - 1)
                {
                    _consoleReplHistoryIndex++;
                    _dtConsoleInputBox.Text = _consoleReplHistory[_consoleReplHistoryIndex];
                }
                else
                {
                    _consoleReplHistoryIndex = _consoleReplHistory.Count;
                    _dtConsoleInputBox.Clear();
                }
                _dtConsoleInputBox.SelectionStart = _dtConsoleInputBox.TextLength;
            }
        };
        consoleInputRow.Controls.Add(_dtConsoleInputBox);
        consoleInputRow.Controls.Add(promptLbl);
        consoleInputRow.Controls.Add(runJsBtn);
        _dtConsoleLogBox = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 9.2f)
        };
        _dtConsoleView.Controls.Add(_dtConsoleLogBox);
        _dtConsoleView.Controls.Add(consoleInputRow);
        _dtConsoleView.Controls.Add(consoleTopRow);

        // Network view
        _dtNetworkView = new Panel { Dock = DockStyle.Fill, Visible = false };
        var netTop = new Panel { Dock = DockStyle.Top, Height = 30, Padding = new Padding(0, 0, 0, 4) };
        _dtNetworkTypeCombo = new ComboBox { Dock = DockStyle.Left, Width = 115, DropDownStyle = ComboBoxStyle.DropDownList };
        _dtNetworkTypeCombo.Items.AddRange(new object[] { "All Types", "Document", "XHR/Fetch", "Script", "Stylesheet", "Image", "Blocked" });
        _dtNetworkTypeCombo.SelectedIndex = 0;
        _dtNetworkTypeCombo.SelectedIndexChanged += (_, _) => RefreshDevToolsNetworkList();
        _dtNetworkFilterBox = new TextBox { Dock = DockStyle.Fill, PlaceholderText = "Filter network requests by URL, method, or status..." };
        _dtNetworkFilterBox.TextChanged += (_, _) => RefreshDevToolsNetworkList();
        netTop.Controls.Add(_dtNetworkFilterBox);
        netTop.Controls.Add(_dtNetworkTypeCombo);

        var netSplit = new SplitContainer { Dock = DockStyle.Fill, Orientation = Orientation.Horizontal, SplitterDistance = 140 };
        _dtNetworkList = new ListView
        {
            Dock = DockStyle.Fill,
            View = View.Details,
            FullRowSelect = true,
            Font = new Font("Consolas", 8.8f)
        };
        _dtNetworkList.Columns.Add("Time", 72);
        _dtNetworkList.Columns.Add("Method", 60);
        _dtNetworkList.Columns.Add("Status", 115);
        _dtNetworkList.Columns.Add("Type", 92);
        _dtNetworkList.Columns.Add("URL", 540);
        _dtNetworkList.SelectedIndexChanged += (_, _) =>
        {
            if (_dtNetworkDetailsBox == null || _dtNetworkList.SelectedItems.Count == 0) return;
            var it = _dtNetworkList.SelectedItems[0];
            _dtNetworkDetailsBox.Text = $"Time:   {it.SubItems[0].Text}{Environment.NewLine}Method: {it.SubItems[1].Text}{Environment.NewLine}Status: {it.SubItems[2].Text}{Environment.NewLine}Type:   {it.SubItems[3].Text}{Environment.NewLine}URL:    {it.SubItems[4].Text}";
        };
        _dtNetworkList.DoubleClick += (_, _) =>
        {
            if (_dtNetworkList.SelectedItems.Count > 0)
            {
                string u = _dtNetworkList.SelectedItems[0].SubItems[4].Text;
                if (!string.IsNullOrEmpty(u)) Clipboard.SetText(u);
            }
        };
        netSplit.Panel1.Controls.Add(_dtNetworkList);

        var netDetailPanel = new Panel { Dock = DockStyle.Fill };
        var netDetailBtns = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 28, WrapContents = false };
        var netCopyUrlBtn = new Button { Text = "Copy Selected URL", AutoSize = true, Height = 24 };
        var netOpenTabBtn = new Button { Text = "Open in New Tab", AutoSize = true, Height = 24 };
        netCopyUrlBtn.Click += (_, _) => { if (_dtNetworkList.SelectedItems.Count > 0) Clipboard.SetText(_dtNetworkList.SelectedItems[0].SubItems[4].Text); };
        netOpenTabBtn.Click += async (_, _) =>
        {
            if (_dtNetworkList.SelectedItems.Count > 0)
            {
                string u = _dtNetworkList.SelectedItems[0].SubItems[4].Text;
                if (u.StartsWith("http", StringComparison.OrdinalIgnoreCase)) await CreateTabAsync(u, _activeTab?.IsIncognito ?? false);
            }
        };
        netDetailBtns.Controls.AddRange(new Control[] { netCopyUrlBtn, netOpenTabBtn });
        _dtNetworkDetailsBox = new TextBox { Dock = DockStyle.Fill, Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, Font = new Font("Consolas", 8.6f) };
        netDetailPanel.Controls.Add(_dtNetworkDetailsBox);
        netDetailPanel.Controls.Add(netDetailBtns);
        netSplit.Panel2.Controls.Add(netDetailPanel);

        _dtNetworkView.Controls.Add(netSplit);
        _dtNetworkView.Controls.Add(netTop);

        // Sources & Performance Audit view
        _dtSourcesView = new Panel { Dock = DockStyle.Fill, Visible = false };
        var srcTop = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 32, WrapContents = false };
        var srcRefreshBtn = new Button { Text = "Scan Scripts, CSS & Timing", AutoSize = true, Height = 26 };
        var srcCopyBtn = new Button { Text = "Copy Report", AutoSize = true, Height = 26 };
        _dtSourcesSummaryLbl = new Label { AutoSize = true, Padding = new Padding(8, 6, 0, 0), Text = "Ready" };
        srcRefreshBtn.Click += async (_, _) => await RefreshDevToolsSourcesAsync();
        srcCopyBtn.Click += (_, _) => { if (!string.IsNullOrEmpty(_dtSourcesBox?.Text)) Clipboard.SetText(_dtSourcesBox.Text); };
        srcTop.Controls.AddRange(new Control[] { srcRefreshBtn, srcCopyBtn, _dtSourcesSummaryLbl });
        _dtSourcesBox = new TextBox { Dock = DockStyle.Fill, Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Both, WordWrap = false, Font = new Font("Consolas", 9f) };
        _dtSourcesView.Controls.Add(_dtSourcesBox);
        _dtSourcesView.Controls.Add(srcTop);

        // Storage view (Cookies + localStorage/sessionStorage CRUD)
        _dtStorageView = new Panel { Dock = DockStyle.Fill, Visible = false };
        var storTop = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 32, WrapContents = false };
        var storRefreshBtn = new Button { Text = "Refresh", AutoSize = true, Height = 26 };
        var storClearLocalBtn = new Button { Text = "Clear localStorage", AutoSize = true, Height = 26 };
        var storClearSessBtn = new Button { Text = "Clear sessionStorage", AutoSize = true, Height = 26 };
        var storClearCookiesBtn = new Button { Text = "Clear Cookies", AutoSize = true, Height = 26 };
        storRefreshBtn.Click += async (_, _) => await RefreshDevToolsActiveViewAsync();
        storClearLocalBtn.Click += async (_, _) => { if (_activeTab?.WebView.CoreWebView2 != null) { await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync("try{localStorage.clear();}catch(e){}"); await RefreshDevToolsActiveViewAsync(); } };
        storClearSessBtn.Click += async (_, _) => { if (_activeTab?.WebView.CoreWebView2 != null) { await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync("try{sessionStorage.clear();}catch(e){}"); await RefreshDevToolsActiveViewAsync(); } };
        storClearCookiesBtn.Click += async (_, _) => { if (_activeTab?.WebView.CoreWebView2 != null) { _activeTab.WebView.CoreWebView2.CookieManager.DeleteAllCookies(); await RefreshDevToolsActiveViewAsync(); } };
        storTop.Controls.AddRange(new Control[] { storRefreshBtn, storClearLocalBtn, storClearSessBtn, storClearCookiesBtn });

        var storCrudRow = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 32, WrapContents = false };
        _dtStorageTargetCombo = new ComboBox { Width = 120, DropDownStyle = ComboBoxStyle.DropDownList };
        _dtStorageTargetCombo.Items.AddRange(new object[] { "localStorage", "sessionStorage" });
        _dtStorageTargetCombo.SelectedIndex = 0;
        _dtStorageKeyInput = new TextBox { Width = 140, PlaceholderText = "Key" };
        _dtStorageValInput = new TextBox { Width = 200, PlaceholderText = "Value" };
        var storSetBtn = new Button { Text = "Set Key", AutoSize = true, Height = 25 };
        var storDelBtn = new Button { Text = "Remove Key", AutoSize = true, Height = 25 };
        storSetBtn.Click += async (_, _) => await MutateStorageKeyAsync(remove: false);
        storDelBtn.Click += async (_, _) => await MutateStorageKeyAsync(remove: true);
        storCrudRow.Controls.AddRange(new Control[] { _dtStorageTargetCombo, _dtStorageKeyInput, _dtStorageValInput, storSetBtn, storDelBtn });

        _dtStorageBox = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 9.2f)
        };
        _dtStorageView.Controls.Add(_dtStorageBox);
        _dtStorageView.Controls.Add(storCrudRow);
        _dtStorageView.Controls.Add(storTop);

        // Device viewport presets & custom dimensions view
        _dtDeviceView = new Panel { Dock = DockStyle.Fill, Visible = false };
        var devFlow = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 38, WrapContents = true, Padding = new Padding(4) };
        void AddPresetBtn(string label, string key, int w, int h)
        {
            var pb = new Button { Text = label, AutoSize = true, Height = 28 };
            pb.Click += (_, _) =>
            {
                _devicePreset = key;
                _deviceRotated = false;
                if (w > 0 && h > 0)
                {
                    _deviceCustomWidth = w;
                    _deviceCustomHeight = h;
                    if (_dtDeviceWidthNum != null) _dtDeviceWidthNum.Value = w;
                    if (_dtDeviceHeightNum != null) _dtDeviceHeightNum.Value = h;
                }
                ApplyDevicePresetLayout();
                PositionStatusBubble();
            };
            devFlow.Controls.Add(pb);
        }
        AddPresetBtn("Responsive Full", "full", 0, 0);
        AddPresetBtn("Mobile (390×844)", "mobile", 390, 844);
        AddPresetBtn("Tablet (768×1024)", "tablet", 768, 1024);
        AddPresetBtn("Desktop (1280×800)", "desktop", 1280, 800);

        var devCustomFlow = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 36, WrapContents = false, Padding = new Padding(4, 2, 4, 2) };
        _dtDeviceWidthNum = new NumericUpDown { Minimum = 240, Maximum = 2560, Value = _deviceCustomWidth, Width = 72 };
        _dtDeviceHeightNum = new NumericUpDown { Minimum = 320, Maximum = 1600, Value = _deviceCustomHeight, Width = 72 };
        var devApplyBtn = new Button { Text = "Apply Size", AutoSize = true, Height = 26 };
        _dtDeviceRotateBtn = new Button { Text = "↻ Rotate", AutoSize = true, Height = 26 };
        _dtDeviceSchemeCombo = new ComboBox { Width = 140, DropDownStyle = ComboBoxStyle.DropDownList };
        _dtDeviceSchemeCombo.Items.AddRange(new object[] { "Scheme: Auto", "Scheme: Dark", "Scheme: Light" });
        _dtDeviceSchemeCombo.SelectedIndex = 0;
        devApplyBtn.Click += (_, _) =>
        {
            _devicePreset = "custom";
            _deviceCustomWidth = (int)_dtDeviceWidthNum.Value;
            _deviceCustomHeight = (int)_dtDeviceHeightNum.Value;
            ApplyDevicePresetLayout();
            PositionStatusBubble();
        };
        _dtDeviceRotateBtn.Click += (_, _) =>
        {
            if (_devicePreset == "full") _devicePreset = "custom";
            _deviceRotated = !_deviceRotated;
            ApplyDevicePresetLayout();
            PositionStatusBubble();
        };
        _dtDeviceSchemeCombo.SelectedIndexChanged += async (_, _) =>
        {
            _deviceColorScheme = _dtDeviceSchemeCombo.SelectedIndex switch { 1 => "dark", 2 => "light", _ => "auto" };
            await ApplyDeviceColorSchemeAsync();
        };
        devCustomFlow.Controls.AddRange(new Control[]
        {
            new Label { Text = "W:", AutoSize = true, Padding = new Padding(2, 6, 0, 0) },
            _dtDeviceWidthNum,
            new Label { Text = "H:", AutoSize = true, Padding = new Padding(6, 6, 0, 0) },
            _dtDeviceHeightNum,
            devApplyBtn,
            _dtDeviceRotateBtn,
            _dtDeviceSchemeCombo
        });
        _dtDeviceInfoLbl = new Label { Dock = DockStyle.Top, Height = 28, Padding = new Padding(6, 6, 0, 0), Text = "Viewport: Full Responsive" };
        _dtDeviceView.Controls.Add(_dtDeviceInfoLbl);
        _dtDeviceView.Controls.Add(devCustomFlow);
        _dtDeviceView.Controls.Add(devFlow);

        // Settings view (All BrowserSettingsData options + JSON view + Reset Defaults)
        _dtSettingsView = new Panel { Dock = DockStyle.Fill, Visible = false };
        var dtSettingsSplit = new SplitContainer { Dock = DockStyle.Fill, Orientation = Orientation.Vertical, SplitterDistance = 540 };
        _dtSettingsControlsPanel = new FlowLayoutPanel
        {
            Dock = DockStyle.Fill,
            AutoScroll = true,
            FlowDirection = FlowDirection.LeftToRight,
            WrapContents = true,
            Padding = new Padding(4)
        };
        _dtSettingsJsonBox = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ReadOnly = true,
            ScrollBars = ScrollBars.Both,
            WordWrap = false,
            Font = new Font("Consolas", 8.5f)
        };
        dtSettingsSplit.Panel1.Controls.Add(_dtSettingsControlsPanel);
        dtSettingsSplit.Panel2.Controls.Add(_dtSettingsJsonBox);
        _dtSettingsView.Controls.Add(dtSettingsSplit);
        BuildDevToolsSettingsControls();

        _devToolsBody.Controls.AddRange(new Control[] { _dtElementsView, _dtConsoleView, _dtNetworkView, _dtSourcesView, _dtStorageView, _dtDeviceView, _dtSettingsView });
        _devToolsPanel.Controls.Add(_devToolsBody);
        _devToolsPanel.Controls.Add(_devToolsHeader);
        ShowDevToolsSubView(_devToolsActiveTab);
    }

    private void BuildDevToolsSettingsControls()
    {
        if (_dtSettingsControlsPanel == null) return;
        _dtSettingsControlsPanel.Controls.Clear();

        void AddToggle(string label, Func<bool> getter, Action<bool> setter)
        {
            var cb = new CheckBox { Text = label, Checked = getter(), AutoSize = true, Margin = new Padding(4, 4, 14, 4) };
            cb.CheckedChanged += async (_, _) =>
            {
                if (_isUpdatingDevToolsSettingsUi) return;
                setter(cb.Checked);
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                RefreshDevToolsSettingsView();
                await PushStateToOpenInternalTabsAsync();
            };
            _dtSettingsControlsPanel.Controls.Add(cb);
        }

        AddToggle("Dark Mode", () => _settings.DarkMode, v =>
        {
            _settings.DarkMode = v;
            if (!v && _settings.ThemeId != "custom") _settings.ThemeId = "daylight";
            else if (v && _settings.ThemeId == "daylight") _settings.ThemeId = "aurora";
            ApplyThemePalette();
            RebuildBookmarksBar();
        });
        AddToggle("Show Bookmarks Bar", () => _settings.ShowBookmarksBar, v => { _settings.ShowBookmarksBar = v; RebuildBookmarksBar(); });
        AddToggle("Sidebar Expanded", () => _settings.SidebarExpanded, v => { _settings.SidebarExpanded = v; });
        AddToggle("Ad & Tracker Shield", () => _settings.AdBlockerEnabled, v => { _settings.AdBlockerEnabled = v; SyncExtensionShieldFlag("ext_adblock", v); });
        AddToggle("YouTube Ad Skipper", () => _settings.YouTubeAdBlockEnabled, v => { _settings.YouTubeAdBlockEnabled = v; SyncExtensionShieldFlag("ext_youtube_total_adblock", v); });
        AddToggle("HTTPS-Only Mode", () => _settings.HttpsOnlyEnabled, v => { _settings.HttpsOnlyEnabled = v; });
        AddToggle("Fake Fill Extension", () => _extensions.Any(e => e.ScriptKey == "fake_fill" && e.Enabled), v =>
        {
            var ext = _extensions.FirstOrDefault(e => e.ScriptKey == "fake_fill");
            if (ext != null)
            {
                ext.Enabled = v;
                VeltoStorage.SaveExtensions(_extensions);
                _cloudSync.PushExtensionUpsert(_authSession, ext);
            }
        });

        ComboBox MakeSettingDropdown(string title, string[] options, Func<string> getter, Action<string> setter)
        {
            var wrap = new FlowLayoutPanel { AutoSize = true, WrapContents = false, Margin = new Padding(4, 4, 12, 4) };
            wrap.Controls.Add(new Label { Text = title + ":", AutoSize = true, Padding = new Padding(0, 5, 4, 0) });
            var box = new ComboBox { Width = 112, DropDownStyle = ComboBoxStyle.DropDownList };
            box.Items.AddRange(options);
            int idx = Array.FindIndex(options, o => string.Equals(o, getter(), StringComparison.OrdinalIgnoreCase));
            box.SelectedIndex = Math.Max(0, idx);
            box.SelectedIndexChanged += async (_, _) =>
            {
                if (_isUpdatingDevToolsSettingsUi || box.SelectedItem == null) return;
                setter(box.SelectedItem.ToString() ?? options[0]);
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                RefreshDevToolsSettingsView();
                await PushStateToOpenInternalTabsAsync();
            };
            wrap.Controls.Add(box);
            _dtSettingsControlsPanel.Controls.Add(wrap);
            return box;
        }

        MakeSettingDropdown("Theme", new[] { "aurora", "obsidian", "cyberpunk", "emerald", "sunset", "crimson", "daylight", "custom" }, () => _settings.ThemeId, v =>
        {
            _settings.ThemeId = v;
            if (v == "daylight") _settings.DarkMode = false;
            else if (v != "custom") _settings.DarkMode = true;
            ApplyThemePalette();
            RebuildBookmarksBar();
        });
        MakeSettingDropdown("Layout", new[] { "glass", "zen", "cockpit", "classic" }, () => _settings.UiLayoutId, v => { _settings.UiLayoutId = v; ApplyUiLayoutChrome(); });
        MakeSettingDropdown("Accent", new[] { "auto", "electric", "violet", "cyan", "emerald", "amber", "rose" }, () => _settings.AccentPreset, v => { _settings.AccentPreset = v; ApplyThemePalette(); });
        MakeSettingDropdown("Search", new[] { "Google", "DuckDuckGo", "Brave", "Bing", "YouTube", "Perplexity", "Custom" }, () => _settings.SearchEngine.ToString(), v => { if (Enum.TryParse<SearchEngineKind>(v, out var eng)) _settings.SearchEngine = eng; });

        var zoomWrap = new FlowLayoutPanel { AutoSize = true, WrapContents = false, Margin = new Padding(4, 4, 12, 4) };
        zoomWrap.Controls.Add(new Label { Text = "Zoom %:", AutoSize = true, Padding = new Padding(0, 5, 4, 0) });
        var zoomNum = new NumericUpDown { Minimum = 50, Maximum = 200, Increment = 10, Value = Math.Clamp(_settings.ZoomPercent, 50, 200), Width = 64 };
        zoomNum.ValueChanged += async (_, _) =>
        {
            if (_isUpdatingDevToolsSettingsUi) return;
            _settings.ZoomPercent = (int)zoomNum.Value;
            VeltoStorage.SaveSettings(_settings);
            ApplyZoomAll();
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
            RefreshDevToolsSettingsView();
            await PushStateToOpenInternalTabsAsync();
        };
        zoomWrap.Controls.Add(zoomNum);
        _dtSettingsControlsPanel.Controls.Add(zoomWrap);

        var openFullBtn = new Button { Text = "Open velto://settings", AutoSize = true, Height = 26, Margin = new Padding(4, 4, 8, 4) };
        openFullBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://settings");
        var resetBtn = new Button { Text = "Reset Defaults", AutoSize = true, Height = 26, Margin = new Padding(4, 4, 8, 4) };
        resetBtn.Click += async (_, _) =>
        {
            ResetSettingsToDefaults();
            await PushStateToOpenInternalTabsAsync();
            if (_activeTab != null) await ShowWebToastAsync(_activeTab, "Settings reset to defaults");
        };
        _dtSettingsControlsPanel.Controls.Add(openFullBtn);
        _dtSettingsControlsPanel.Controls.Add(resetBtn);
    }

    private void RefreshDevToolsSettingsView()
    {
        if (_dtSettingsControlsPanel == null || _dtSettingsControlsPanel.IsDisposed) return;
        _isUpdatingDevToolsSettingsUi = true;
        try
        {
            BuildDevToolsSettingsControls();
            if (_dtSettingsJsonBox != null && !_dtSettingsJsonBox.IsDisposed)
            {
                _dtSettingsJsonBox.Text = JsonSerializer.Serialize(_settings, new JsonSerializerOptions { WriteIndented = true });
            }
            VeltoThemePalette.ApplyControlPaletteRecursive(_dtSettingsControlsPanel, _palette);
        }
        finally
        {
            _isUpdatingDevToolsSettingsUi = false;
        }
    }

    private void ResetSettingsToDefaults()
    {
        var fresh = new BrowserSettingsData();
        _settings.CopyFrom(fresh);

        VeltoStorage.SaveSettings(_settings);
        SyncExtensionShieldFlag("ext_adblock", _settings.AdBlockerEnabled);
        SyncExtensionShieldFlag("ext_youtube_total_adblock", _settings.YouTubeAdBlockEnabled);
        ApplyThemePalette();
        ApplyUiLayoutChrome();
        ApplyZoomAll();
        RebuildBookmarksBar();
        LayoutToolbar();
        SyncToolbarFromActiveTab();
        _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
        RefreshDevToolsSettingsView();
    }

    private void ShowDevToolsSubView(string tabKey)
    {
        if (_dtElementsView != null) _dtElementsView.Visible = tabKey == "elements";
        if (_dtConsoleView != null) _dtConsoleView.Visible = tabKey == "console";
        if (_dtNetworkView != null) _dtNetworkView.Visible = tabKey == "network";
        if (_dtSourcesView != null) _dtSourcesView.Visible = tabKey == "sources";
        if (_dtStorageView != null) _dtStorageView.Visible = tabKey == "storage";
        if (_dtDeviceView != null) _dtDeviceView.Visible = tabKey == "device";
        if (_dtSettingsView != null) _dtSettingsView.Visible = tabKey == "settings";
        ApplyDevToolsTheme();
    }

    private void ApplyDevToolsDockPlacement()
    {
        _devToolsPanel.Dock = _devToolsDockRight ? DockStyle.Right : DockStyle.Bottom;
        _devToolsSplitter.Dock = _devToolsDockRight ? DockStyle.Right : DockStyle.Bottom;
        if (_devToolsDockRight) _devToolsPanel.Width = Math.Clamp(_devToolsPanel.Width, 380, Math.Max(420, ClientSize.Width / 2));
        else _devToolsPanel.Height = Math.Clamp(_devToolsPanel.Height, 250, Math.Max(290, ClientSize.Height / 2));

        if (_dtDockToggleBtn != null) _dtDockToggleBtn.Text = _devToolsDockRight ? "Dock Bottom" : "Dock Right";
        _devToolsPanel.SendToBack();
        _webHost.BringToFront();
        ApplyDevicePresetLayout();
        PositionStatusBubble();
    }

    private void ToggleInPageDevTools(string? focusTab = null)
    {
        if (!string.IsNullOrEmpty(focusTab))
        {
            _devToolsActiveTab = focusTab;
            _devToolsOpen = true;
        }
        else
        {
            _devToolsOpen = !_devToolsOpen;
        }
        _devToolsPanel.Visible = _devToolsOpen;
        _devToolsSplitter.Visible = _devToolsOpen;
        if (_devToolsOpen)
        {
            ApplyDevToolsDockPlacement();
            ShowDevToolsSubView(_devToolsActiveTab);
            _ = RefreshDevToolsActiveViewAsync();
            if (_devToolsActiveTab == "console") _dtConsoleInputBox?.Focus();
        }
        else
        {
            _dtInspectActive = false;
            UpdateInspectButtonState();
            _devicePreset = "full";
            ApplyDevicePresetLayout();
        }
        PositionStatusBubble();
    }

    private static string FormatHtmlForInspector(string rawHtml)
    {
        if (string.IsNullOrWhiteSpace(rawHtml)) return "<!-- Empty document -->";
        // Collapse huge inline <style> and <script> blocks so the DOM tree reads like Chrome DevTools
        string compact = System.Text.RegularExpressions.Regex.Replace(
            rawHtml,
            @"<style\b([^>]*)>[\s\S]*?</style>",
            m => $"<style{m.Groups[1].Value}>/* ... styles ({m.Length} chars) ... */</style>",
            System.Text.RegularExpressions.RegexOptions.IgnoreCase);
        compact = System.Text.RegularExpressions.Regex.Replace(
            compact,
            @"<script\b([^>]*)>([\s\S]*?)</script>",
            m => string.IsNullOrWhiteSpace(m.Groups[2].Value)
                ? m.Value
                : $"<script{m.Groups[1].Value}>/* ... script ({m.Groups[2].Length} chars) ... */</script>",
            System.Text.RegularExpressions.RegexOptions.IgnoreCase);

        var voidTags = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr"
        };

        var tokens = System.Text.RegularExpressions.Regex.Split(compact, @"(?=<)|(?<=>)");
        var sb = new StringBuilder(compact.Length + 512);
        sb.AppendLine("<!DOCTYPE html>");
        int indent = 0;
        foreach (var rawTok in tokens)
        {
            string tok = rawTok.Trim();
            if (tok.Length == 0) continue;
            if (tok.StartsWith("<!DOCTYPE", StringComparison.OrdinalIgnoreCase)) continue;
            if (tok.StartsWith("</", StringComparison.Ordinal))
            {
                indent = Math.Max(0, indent - 1);
                sb.Append(' ', indent * 2).AppendLine(tok);
            }
            else if (tok.StartsWith("<", StringComparison.Ordinal))
            {
                sb.Append(' ', indent * 2).AppendLine(tok);
                if (!tok.EndsWith("/>", StringComparison.Ordinal) &&
                    !tok.StartsWith("<!--", StringComparison.Ordinal) &&
                    !tok.StartsWith("<!", StringComparison.Ordinal))
                {
                    var m = System.Text.RegularExpressions.Regex.Match(tok, @"^<([a-zA-Z0-9\-]+)");
                    if (m.Success && !voidTags.Contains(m.Groups[1].Value))
                    {
                        string tag = m.Groups[1].Value;
                        if (!tok.Contains($"</{tag}>", StringComparison.OrdinalIgnoreCase))
                            indent = Math.Min(indent + 1, 18);
                    }
                }
            }
            else
            {
                string singleLine = System.Text.RegularExpressions.Regex.Replace(tok, @"\s+", " ");
                if (singleLine.Length > 120) singleLine = singleLine[..117] + "...";
                sb.Append(' ', indent * 2).AppendLine(singleLine);
            }
        }
        return sb.ToString();
    }

    private async Task RefreshDevToolsActiveViewAsync(bool forceDomRefresh = false)
    {
        if (!_devToolsOpen || IsDisposed) return;
        var core = _activeTab?.WebView.CoreWebView2;
        if (_devToolsActiveTab == "elements" && core != null && _dtElementsBox != null && _dtElementsSummaryLbl != null)
        {
            if (!forceDomRefresh && !string.IsNullOrEmpty(_lastInspectedSelector))
            {
                return;
            }
            try
            {
                string res = await core.ExecuteScriptAsync(
                    "JSON.stringify({ nodes: document.querySelectorAll('*').length, scripts: document.scripts.length, links: document.links.length, images: document.images.length, html: (document.documentElement ? document.documentElement.outerHTML : '').slice(0, 65000) })");
                using var doc = JsonDocument.Parse(res);
                string inner = doc.RootElement.ValueKind == JsonValueKind.String ? (doc.RootElement.GetString() ?? "{}") : res;
                using var data = JsonDocument.Parse(inner);
                int nodes = data.RootElement.TryGetProperty("nodes", out var nEl) ? nEl.GetInt32() : 0;
                int scripts = data.RootElement.TryGetProperty("scripts", out var sEl) ? sEl.GetInt32() : 0;
                int links = data.RootElement.TryGetProperty("links", out var lEl) ? lEl.GetInt32() : 0;
                int imgs = data.RootElement.TryGetProperty("images", out var iEl) ? iEl.GetInt32() : 0;
                string html = data.RootElement.TryGetProperty("html", out var hEl) ? (hEl.GetString() ?? "") : "";
                _dtElementsSummaryLbl.Text = $"Elements: {nodes} nodes · {scripts} scripts · {links} links · {imgs} images";
                _dtElementsBox.Text = FormatHtmlForInspector(html);
            }
            catch (Exception ex)
            {
                _dtElementsBox.Text = "// Could not inspect DOM: " + ex.Message;
            }
        }
        else if (_devToolsActiveTab == "console")
        {
            RefreshDevToolsConsoleBox();
        }
        else if (_devToolsActiveTab == "network")
        {
            RefreshDevToolsNetworkList();
        }
        else if (_devToolsActiveTab == "sources")
        {
            await RefreshDevToolsSourcesAsync();
        }
        else if (_devToolsActiveTab == "storage" && core != null && _dtStorageBox != null)
        {
            try
            {
                string res = await core.ExecuteScriptAsync("""
                    JSON.stringify({
                        cookies: document.cookie || '(none)',
                        local: Object.keys(localStorage).map(k => k + ' = ' + String(localStorage.getItem(k)).slice(0, 140)),
                        session: Object.keys(sessionStorage).map(k => k + ' = ' + String(sessionStorage.getItem(k)).slice(0, 140))
                    })
                    """);
                using var doc = JsonDocument.Parse(res);
                string inner = doc.RootElement.ValueKind == JsonValueKind.String ? (doc.RootElement.GetString() ?? "{}") : res;
                using var data = JsonDocument.Parse(inner);
                var lines = new List<string>
                {
                    "=== document.cookie ===",
                    data.RootElement.TryGetProperty("cookies", out var cEl) ? (cEl.GetString() ?? "(none)") : "(none)",
                    "",
                    "=== localStorage ==="
                };
                if (data.RootElement.TryGetProperty("local", out var lEl) && lEl.ValueKind == JsonValueKind.Array && lEl.GetArrayLength() > 0)
                {
                    foreach (var item in lEl.EnumerateArray()) lines.Add("  " + item.GetString());
                }
                else lines.Add("  (empty)");
                lines.Add("");
                lines.Add("=== sessionStorage ===");
                if (data.RootElement.TryGetProperty("session", out var sEl) && sEl.ValueKind == JsonValueKind.Array && sEl.GetArrayLength() > 0)
                {
                    foreach (var item in sEl.EnumerateArray()) lines.Add("  " + item.GetString());
                }
                else lines.Add("  (empty)");
                _dtStorageBox.Text = string.Join(Environment.NewLine, lines);
            }
            catch (Exception ex)
            {
                _dtStorageBox.Text = "// Could not read site storage: " + ex.Message;
            }
        }
        else if (_devToolsActiveTab == "device")
        {
            ApplyDevicePresetLayout();
        }
        else if (_devToolsActiveTab == "settings")
        {
            RefreshDevToolsSettingsView();
        }
    }

    private async Task MutateStorageKeyAsync(bool remove)
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _dtStorageKeyInput == null) return;
        string key = _dtStorageKeyInput.Text.Trim();
        if (string.IsNullOrEmpty(key)) return;
        string target = _dtStorageTargetCombo?.SelectedItem?.ToString() == "sessionStorage" ? "sessionStorage" : "localStorage";
        string keyJson = JsonSerializer.Serialize(key);
        if (remove)
        {
            await core.ExecuteScriptAsync($"try{{{target}.removeItem({keyJson});}}catch(e){{}}");
        }
        else
        {
            string valJson = JsonSerializer.Serialize(_dtStorageValInput?.Text ?? "");
            await core.ExecuteScriptAsync($"try{{{target}.setItem({keyJson}, {valJson});}}catch(e){{}}");
        }
        await RefreshDevToolsActiveViewAsync();
    }

    private async Task RefreshDevToolsSourcesAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _dtSourcesBox == null || _dtSourcesSummaryLbl == null) return;
        try
        {
            string res = await core.ExecuteScriptAsync("""
                (function(){
                  var scripts = Array.prototype.map.call(document.scripts, function(s){ return s.src || '[inline script: ' + (s.textContent || '').length + ' chars]'; });
                  var styles = Array.prototype.map.call(document.querySelectorAll('link[rel~="stylesheet"]'), function(l){ return l.href; });
                  var metas = Array.prototype.map.call(document.querySelectorAll('meta'), function(m){ return (m.name || m.getAttribute('property') || m.httpEquiv || 'meta') + '=' + (m.content || ''); });
                  var nav = performance && performance.getEntriesByType ? performance.getEntriesByType('navigation')[0] : null;
                  var ttfb = nav ? Math.round(nav.responseStart - nav.requestStart) : 0;
                  var domReady = nav ? Math.round(nav.domContentLoadedEventEnd) : 0;
                  var fullLoad = nav ? Math.round(nav.loadEventEnd) : 0;
                  return JSON.stringify({
                    title: document.title || '',
                    url: location.href || '',
                    ttfbMs: ttfb,
                    domMs: domReady,
                    loadMs: fullLoad,
                    scripts: scripts.slice(0, 60),
                    styles: styles.slice(0, 60),
                    metas: metas.slice(0, 30)
                  });
                })()
                """);
            using var doc = JsonDocument.Parse(res);
            string inner = doc.RootElement.ValueKind == JsonValueKind.String ? (doc.RootElement.GetString() ?? "{}") : res;
            using var data = JsonDocument.Parse(inner);
            int ttfb = data.RootElement.TryGetProperty("ttfbMs", out var t1) ? t1.GetInt32() : 0;
            int domMs = data.RootElement.TryGetProperty("domMs", out var t2) ? t2.GetInt32() : 0;
            int loadMs = data.RootElement.TryGetProperty("loadMs", out var t3) ? t3.GetInt32() : 0;
            _dtSourcesSummaryLbl.Text = $"TTFB: {ttfb} ms · DOMContentLoaded: {domMs} ms · Load: {loadMs} ms";

            var lines = new List<string>
            {
                $"URL:   {GetStr(data.RootElement, "url")}",
                $"Title: {GetStr(data.RootElement, "title")}",
                $"Timing: TTFB {ttfb} ms | DOMContentLoaded {domMs} ms | Load {loadMs} ms",
                "",
                "=== Stylesheets ==="
            };
            if (data.RootElement.TryGetProperty("styles", out var stArr))
            {
                foreach (var s in stArr.EnumerateArray()) lines.Add("  " + s.GetString());
            }
            lines.Add("");
            lines.Add("=== Scripts ===");
            if (data.RootElement.TryGetProperty("scripts", out var scArr))
            {
                foreach (var s in scArr.EnumerateArray()) lines.Add("  " + s.GetString());
            }
            lines.Add("");
            lines.Add("=== Meta Tags ===");
            if (data.RootElement.TryGetProperty("metas", out var mArr))
            {
                foreach (var m in mArr.EnumerateArray()) lines.Add("  " + m.GetString());
            }
            _dtSourcesBox.Text = string.Join(Environment.NewLine, lines);
        }
        catch (Exception ex)
        {
            _dtSourcesBox.Text = "// Could not inspect sources: " + ex.Message;
        }
    }

    private void RefreshDevToolsNetworkList()
    {
        if (_dtNetworkList == null || _dtNetworkList.IsDisposed) return;
        string filter = (_dtNetworkFilterBox?.Text ?? "").Trim();
        string typeFilter = _dtNetworkTypeCombo?.SelectedItem?.ToString() ?? "All Types";
        List<DevToolsNetworkEntry> snap;
        lock (_networkLogsLock)
        {
            snap = _networkLogs.AsEnumerable().Reverse().ToList();
        }
        _dtNetworkList.BeginUpdate();
        _dtNetworkList.Items.Clear();
        foreach (var entry in snap)
        {
            if (typeFilter == "Blocked" && !entry.Blocked) continue;
            if (typeFilter is "Document" or "Script" or "Stylesheet" or "Image" &&
                !entry.ResourceType.Contains(typeFilter, StringComparison.OrdinalIgnoreCase)) continue;
            if (typeFilter == "XHR/Fetch" &&
                !entry.ResourceType.Contains("Xhr", StringComparison.OrdinalIgnoreCase) &&
                !entry.ResourceType.Contains("Fetch", StringComparison.OrdinalIgnoreCase) &&
                !entry.ResourceType.Equals("HTTP", StringComparison.OrdinalIgnoreCase)) continue;

            if (!string.IsNullOrEmpty(filter) &&
                !entry.Url.Contains(filter, StringComparison.OrdinalIgnoreCase) &&
                !entry.Status.Contains(filter, StringComparison.OrdinalIgnoreCase) &&
                !entry.Method.Contains(filter, StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }
            var item = new ListViewItem(entry.Time);
            item.SubItems.Add(entry.Method);
            item.SubItems.Add(entry.Status);
            item.SubItems.Add(entry.ResourceType);
            item.SubItems.Add(entry.Url);
            if (entry.Blocked)
            {
                item.ForeColor = _palette.Rose;
            }
            _dtNetworkList.Items.Add(item);
        }
        _dtNetworkList.EndUpdate();
    }

    private async Task RunConsoleExpressionAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _dtConsoleInputBox == null || _dtConsoleLogBox == null) return;
        string expr = _dtConsoleInputBox.Text.Trim();
        if (string.IsNullOrEmpty(expr)) return;
        _dtConsoleInputBox.Clear();
        if (_consoleReplHistory.Count == 0 || _consoleReplHistory[^1] != expr)
        {
            _consoleReplHistory.Add(expr);
            if (_consoleReplHistory.Count > 100) _consoleReplHistory.RemoveAt(0);
        }
        _consoleReplHistoryIndex = _consoleReplHistory.Count;
        RecordDevToolsConsole("REPL", "> " + expr);
        try
        {
            string wrapped = @"(function(){
                try {
                    var __r = (0, eval)(" + JsonSerializer.Serialize(expr) + @");
                    return JSON.stringify({ ok: true, out: __r === undefined ? 'undefined' : (typeof __r === 'string' ? __r : JSON.stringify(__r, null, 2)) });
                } catch(e) {
                    return JSON.stringify({ ok: false, out: String(e) });
                }
            })()";
            string raw = await core.ExecuteScriptAsync(wrapped);
            using var doc = JsonDocument.Parse(raw);
            string inner = doc.RootElement.ValueKind == JsonValueKind.String ? (doc.RootElement.GetString() ?? raw) : raw;
            using var res = JsonDocument.Parse(inner);
            bool ok = res.RootElement.TryGetProperty("ok", out var okEl) && okEl.GetBoolean();
            string output = res.RootElement.TryGetProperty("out", out var outEl) ? (outEl.GetString() ?? "undefined") : "undefined";
            RecordDevToolsConsole(ok ? "OUT" : "ERR", (ok ? "← " : "✕ ") + output);
        }
        catch (Exception ex)
        {
            RecordDevToolsConsole("ERR", "✕ " + ex.Message);
        }
    }

    private void ApplyDevicePresetLayout()
    {
        if (_webHost.IsDisposed) return;
        int availW = _webHost.ClientSize.Width;
        int availH = _webHost.ClientSize.Height;
        int baseW = _devicePreset switch
        {
            "mobile" => 390,
            "tablet" => 768,
            "desktop" => 1280,
            "custom" => _deviceCustomWidth,
            _ => 0
        };
        int baseH = _devicePreset switch
        {
            "mobile" => 844,
            "tablet" => 1024,
            "desktop" => 800,
            "custom" => _deviceCustomHeight,
            _ => 0
        };
        int targetLogicalW = _deviceRotated && baseH > 0 ? baseH : baseW;
        int targetLogicalH = _deviceRotated && baseW > 0 ? baseW : baseH;

        if (targetLogicalW <= 0)
        {
            if (_webHost.Padding != Padding.Empty) _webHost.Padding = Padding.Empty;
            if (_dtDeviceInfoLbl != null)
            {
                _dtDeviceInfoLbl.Text = $"Viewport: Full Responsive ({availW} × {availH} px)";
            }
            return;
        }
        int scaledW = Dpi(targetLogicalW);
        int scaledH = Dpi(targetLogicalH);
        int sidePad = availW > scaledW + 8 ? Math.Max(0, (availW - scaledW) / 2) : 0;
        int vertPad = availH > scaledH + 8 ? Math.Max(0, (availH - scaledH) / 2) : 0;
        var nextPad = new Padding(sidePad, vertPad, sidePad, vertPad);
        if (_webHost.Padding != nextPad) _webHost.Padding = nextPad;
        if (_dtDeviceInfoLbl != null)
        {
            string rotLbl = _deviceRotated ? " Landscape" : "";
            _dtDeviceInfoLbl.Text = $"Viewport Emulation: {_devicePreset}{rotLbl} ({targetLogicalW} × {targetLogicalH} px · Host {availW} × {availH} px)";
        }
    }

    private async Task ApplyDeviceColorSchemeAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null) return;
        core.Profile.PreferredColorScheme = _deviceColorScheme switch
        {
            "dark" => CoreWebView2PreferredColorScheme.Dark,
            "light" => CoreWebView2PreferredColorScheme.Light,
            _ => CoreWebView2PreferredColorScheme.Auto
        };
        string csVal = _deviceColorScheme == "auto" ? "" : _deviceColorScheme;
        await core.ExecuteScriptAsync($"try{{document.documentElement.style.colorScheme={JsonSerializer.Serialize(csVal)};}}catch(e){{}}");
    }

    private void ApplyDevToolsTheme()
    {
        _devToolsPanel.BackColor = _palette.ToolbarBg;
        _devToolsPanel.ForeColor = _palette.TextPrimary;
        _devToolsSplitter.BackColor = _palette.Border;
        _devToolsHeader.BackColor = _palette.TabStripBg;
        _devToolsBody.BackColor = _palette.ToolbarBg;
        VeltoThemePalette.ApplyControlPaletteRecursive(_devToolsPanel, _palette);

        foreach (var kv in _devToolsTabBtns)
        {
            bool active = kv.Key == _devToolsActiveTab;
            kv.Value.BackColor = active ? _palette.AccentSoft : Color.Transparent;
            kv.Value.ForeColor = active ? _palette.Accent : _palette.TextMuted;
        }
        UpdateInspectButtonState();
        if (_dtNetworkList != null)
        {
            _dtNetworkList.BackColor = _palette.WindowBg;
            _dtNetworkList.ForeColor = _palette.TextPrimary;
        }
    }

    private void ApplyThemePalette()
    {
        bool incognito = IsIncognitoWindow || _activeTab?.IsIncognito == true;
        _palette = VeltoThemePalette.For(_settings.DarkMode, incognito, _settings.ThemeId, _settings.AccentPreset);

        BackColor = _palette.WindowBg;
        ForeColor = _palette.TextPrimary;
        _tabStripRow.BackColor = _palette.TabStripBg;
        _tabRightActions.BackColor = _palette.TabStripBg;
        _tabStrip.Palette = _palette;
        _tabStrip.Invalidate();
        _tabRightActions.Invalidate();

        _toolbarRow.BackColor = _palette.ToolbarBg;
        _toolbarRow.Invalidate();
        _loadingBar.Palette = _palette;
        _loadingBar.Invalidate();
        _statusBubble.Palette = _palette;
        _statusBubble.BackColor = _palette.ToolbarBg;
        _statusBubble.Invalidate();

        _bookmarksBar.BackColor = _palette.ToolbarBg;
        _findBar.BackColor = _palette.CardBg;
        _savePasswordBar.BackColor = _palette.AccentSoft;
        _savePwPromptLbl.ForeColor = _palette.TextPrimary;
        _contentHost.BackColor = _palette.WindowBg;
        _webHost.BackColor = _palette.WindowBg;

        _omnibox.BackColor = _omnibox.Focused ? _palette.OmniboxFocusBg : _palette.OmniboxBg;
        _omnibox.ForeColor = _palette.TextPrimary;
        _omniboxPill.BackColor = _palette.ToolbarBg;
        _omniboxPill.Invalidate();

        foreach (var t in _tabs)
        {
            t.WebView.DefaultBackgroundColor = _palette.WindowBg;
        }

        _themeQuickBtn.IconKind = _palette.IsDark ? VeltoIconKind.Sun : VeltoIconKind.Moon;
        _themeQuickBtn.IconColor = _palette.TextPrimary;
        _themeQuickBtn.HoverColor = _palette.HoverOverlay;
        _uiLayoutQuickBtn.IconColor = _palette.Cyan;
        _uiLayoutQuickBtn.HoverColor = _palette.HoverOverlay;
        _paletteQuickBtn.IconColor = _palette.Accent;
        _paletteQuickBtn.HoverColor = _palette.HoverOverlay;
        _incognitoQuickBtn.IconColor = incognito ? _palette.Accent : _palette.TextPrimary;
        _incognitoQuickBtn.HoverColor = _palette.HoverOverlay;

        foreach (var winBtn in new[] { _winMinBtn, _winMaxBtn })
        {
            winBtn.IconColor = _palette.TextPrimary;
            winBtn.HoverColor = _palette.HoverOverlay;
            winBtn.HoverIconColor = null;
            winBtn.Invalidate();
        }
        _winCloseBtn.IconColor = _palette.TextPrimary;
        _winCloseBtn.HoverColor = Color.FromArgb(232, 17, 35);
        _winCloseBtn.HoverIconColor = Color.White;
        _winCloseBtn.Invalidate();

        foreach (var btn in new[] { _backBtn, _fwdBtn, _reloadBtn, _homeBtn, _passwordsBtn, _downloadsBtn, _extBtn, _speedTestBtn, _accountBtn, _menuBtn, _clearUrlBtn })
        {
            btn.IconColor = _palette.TextPrimary;
            btn.HoverColor = _palette.HoverOverlay;
            btn.DisabledColor = _palette.TextMuted;
            btn.Invalidate();
        }

        _goUrlBtn.IconColor = Color.White;
        _goUrlBtn.PillColor = _palette.Accent;
        _goUrlBtn.HoverColor = _palette.Cyan;
        _goUrlBtn.Invalidate();

        _shieldBtn.IconColor = _palette.Emerald;
        _shieldBtn.PillColor = Color.FromArgb(30, _palette.Emerald);
        _shieldBtn.HoverColor = Color.FromArgb(60, _palette.Emerald);
        UpdateVpnToolbarButton();

        _zoomBadgeBtn.IconColor = _palette.Accent;
        _zoomBadgeBtn.PillColor = _palette.AccentSoft;
        _zoomBadgeBtn.HoverColor = _palette.HoverOverlay;
        _zoomBadgeBtn.Invalidate();

        _autofillBtn.IconColor = _palette.Accent;
        _autofillBtn.PillColor = _palette.AccentSoft;
        _autofillBtn.HoverColor = _palette.HoverOverlay;

        _qrBtn.IconColor = _palette.TextMuted;
        _qrBtn.HoverColor = _palette.HoverOverlay;
        _qrBtn.Invalidate();
        _bookmarkBtn.HoverColor = _palette.HoverOverlay;

        ApplyPinnedExtensionsTheme();
        _omniboxSuggestPopup?.UpdatePalette(_palette);

        VeltoThemePalette.ApplyControlPaletteRecursive(_findBar, _palette);
        VeltoThemePalette.ApplyControlPaletteRecursive(_savePasswordBar, _palette);
        ApplyDevToolsTheme();
        VeltoThemePalette.ApplyWindowTitleBarTheme(this, _palette.IsDark);
    }

    private void RebuildPinnedExtensionsToolbar()
    {
        if (IsDisposed || _toolbarRow.IsDisposed) return;

        foreach (var oldBtn in _pinnedExtButtons)
        {
            _toolbarRow.Controls.Remove(oldBtn);
            oldBtn.Dispose();
        }
        _pinnedExtButtons.Clear();

        foreach (var ext in _extensions.Where(e => e.PinnedToToolbar))
        {
            var captured = ext;
            var btn = new VeltoPinnedExtButton(captured.Id)
            {
                Size = new Size(Dpi(32), Dpi(32)),
                ExtensionEnabled = captured.Enabled,
                FallbackIcon = VeltoExtensionsPopover.ResolveExtensionIconKind(captured),
                UseMonogramBadge = string.IsNullOrWhiteSpace(captured.IconPath) && !captured.BuiltIn,
                Monogram = VeltoExtensionsPopover.BuildMonogram(captured.Name),
                ShowStatusDot = captured.IsUnpacked || captured.ScriptKey == "fake_fill" || !captured.Enabled
            };
            if (!string.IsNullOrWhiteSpace(captured.IconPath))
            {
                btn.SetCustomIconFromFile(captured.IconPath);
            }

            string tipAction = !captured.Enabled
                ? "Disabled — Click to manage"
                : (captured.ScriptKey == "fake_fill"
                    ? "Click to fill forms (Alt+Shift+F)"
                    : (captured.IsUnpacked && !string.IsNullOrWhiteSpace(captured.PopupPath)
                        ? "Click to open extension popup"
                        : "Click to run / manage"));
            _toolTip.SetToolTip(btn, $"{captured.Name} ({tipAction} · Right-click for options)");

            btn.Click += async (_, _) => await ExecuteExtensionPrimaryActionAsync(captured, btn);
            btn.MouseUp += (_, e) =>
            {
                if (e.Button == MouseButtons.Right)
                {
                    var menu = BuildExtensionManageMenu(captured, closeHost: null);
                    menu.Show(btn, new Point(btn.Width - Dpi(210), btn.Height + 4));
                }
            };

            _pinnedExtButtons.Add(btn);
            _toolbarRow.Controls.Add(btn);
        }

        ApplyPinnedExtensionsTheme();
        LayoutToolbar();
    }

    private void ApplyPinnedExtensionsTheme()
    {
        foreach (var btn in _pinnedExtButtons)
        {
            var ext = _extensions.FirstOrDefault(e => e.Id == btn.ExtensionId);
            btn.ExtensionEnabled = ext?.Enabled ?? true;
            btn.AccentColor = _palette.Accent;
            btn.IconColor = ext?.ScriptKey is "adblock" or "youtube_total_adblock" ? _palette.Emerald : _palette.TextPrimary;
            btn.HoverColor = _palette.HoverOverlay;
            btn.DisabledColor = _palette.TextMuted;
            btn.StatusDotColor = _palette.Emerald;
            btn.Invalidate();
        }
    }

    private void ToggleExtensionsPopover()
    {
        if (_extensionsPopover != null && !_extensionsPopover.IsDisposed && _extensionsPopover.Visible)
        {
            _extensionsPopover.SafeClose();
            _extensionsPopover = null;
            return;
        }

        var pop = new VeltoExtensionsPopover(
            _palette,
            getExtensions: () => _extensions.ToList(),
            buildManageMenu: BuildExtensionManageMenu,
            onPrimaryAction: (ext, anchor) => _ = ExecuteExtensionPrimaryActionAsync(ext, anchor),
            onTogglePin: (ext, pinned) => _ = ToggleExtensionPinnedStateAsync(ext, pinned),
            onToggleEnabled: (ext, enabled) => _ = ToggleExtensionEnabledStateAsync(ext, enabled),
            onLoadUnpacked: () => _ = LoadUnpackedExtensionInteractiveAsync(),
            onPackExtension: () => _ = OpenPackExtensionModalAsync(),
            onOpenManagePage: () => _ = OpenOrFocusInternalTabAsync("velto://extensions"),
            getDevMode: () => _settings.ExtensionDeveloperMode,
            onToggleDevMode: enabled =>
            {
                _settings.ExtensionDeveloperMode = enabled;
                VeltoStorage.SaveSettings(_settings);
                _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
                _ = PushStateToOpenInternalTabsAsync();
            });
        pop.FormClosed += (_, _) =>
        {
            if (ReferenceEquals(_extensionsPopover, pop))
            {
                _extensionsPopover = null;
            }
            pop.Dispose();
        };
        _extensionsPopover = pop;
        pop.PositionNear(_extBtn);
        pop.Show(this);
    }

    private void ShowExtensionsButtonQuickMenu()
    {
        var menu = new ContextMenuStrip
        {
            Renderer = new VeltoMenuRenderer(_palette),
            ShowImageMargin = true,
            Padding = new Padding(4)
        };
        menu.Items.Add(VeltoMenuFactory.Item("Open Extensions Panel", VeltoIconKind.Extension, _palette, (_, _) => ToggleExtensionsPopover()));
        menu.Items.Add(VeltoMenuFactory.Item("Manage All Extensions (velto://extensions)", VeltoIconKind.Settings, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://extensions")));
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("Load Unpacked Chrome Extension...", VeltoIconKind.Plus, _palette, async (_, _) => await LoadUnpackedExtensionInteractiveAsync()));
        menu.Items.Add(VeltoMenuFactory.Item("Pack Extension (.crx + .pem)...", VeltoIconKind.Lock, _palette, async (_, _) => await OpenPackExtensionModalAsync()));
        menu.Show(_extBtn, new Point(_extBtn.Width - Dpi(230), _extBtn.Height + 4));
    }

    private ContextMenuStrip BuildExtensionManageMenu(BrowserExtensionEntry ext, Action? closeHost)
    {
        var menu = new ContextMenuStrip
        {
            Renderer = new VeltoMenuRenderer(_palette),
            ShowImageMargin = true,
            Padding = new Padding(4)
        };

        if (ext.ScriptKey == "fake_fill")
        {
            menu.Items.Add(VeltoMenuFactory.Item("Fill Active Tab Forms (Alt+Shift+F)", VeltoIconKind.Extension, _palette, async (_, _) =>
            {
                closeHost?.Invoke();
                await RunFakeFillOnActiveTabAsync();
            }));
        }
        else if (ext.ScriptKey is "adblock" or "youtube_total_adblock")
        {
            menu.Items.Add(VeltoMenuFactory.Item("View Velto Shield Statistics", VeltoIconKind.Shield, _palette, (_, _) =>
            {
                closeHost?.Invoke();
                ShowShieldStatisticsModal();
            }));
        }
        else if (ext.IsUnpacked && !string.IsNullOrWhiteSpace(ext.RuntimeExtensionId) && !string.IsNullOrWhiteSpace(ext.PopupPath))
        {
            menu.Items.Add(VeltoMenuFactory.Item("Open Extension Popup", VeltoIconKind.Extension, _palette, (_, _) =>
            {
                closeHost?.Invoke();
                ShowExtensionPopupDialog(ext, _extBtn);
            }));
        }
        else if (!ext.BuiltIn && !ext.IsUnpacked)
        {
            menu.Items.Add(VeltoMenuFactory.Item("Run Script on Active Tab", VeltoIconKind.ArrowGo, _palette, async (_, _) =>
            {
                closeHost?.Invoke();
                await RunCustomExtensionOnActiveTabAsync(ext);
            }));
        }

        if (ext.IsUnpacked && !string.IsNullOrWhiteSpace(ext.RuntimeExtensionId) && !string.IsNullOrWhiteSpace(ext.OptionsPath))
        {
            string optUrl = $"chrome-extension://{ext.RuntimeExtensionId}/{ext.OptionsPath.TrimStart('/', '\\')}";
            menu.Items.Add(VeltoMenuFactory.Item("Options", VeltoIconKind.Settings, _palette, async (_, _) =>
            {
                closeHost?.Invoke();
                await CreateTabAsync(optUrl, incognito: _activeTab?.IsIncognito ?? IsIncognitoWindow);
            }));
        }

        if (menu.Items.Count > 0)
        {
            menu.Items.Add(new ToolStripSeparator());
        }

        menu.Items.Add(VeltoMenuFactory.Item(
            ext.PinnedToToolbar ? "Unpin from Toolbar" : "Pin to Toolbar",
            ext.PinnedToToolbar ? VeltoIconKind.PinFilled : VeltoIconKind.Pin,
            _palette,
            async (_, _) => await ToggleExtensionPinnedStateAsync(ext, !ext.PinnedToToolbar)));

        menu.Items.Add(VeltoMenuFactory.Item(
            ext.Enabled ? "Disable Extension" : "Enable Extension",
            ext.Enabled ? VeltoIconKind.Unlock : VeltoIconKind.Shield,
            _palette,
            async (_, _) => await ToggleExtensionEnabledStateAsync(ext, !ext.Enabled)));

        if (ext.IsUnpacked && !string.IsNullOrWhiteSpace(ext.LocalFolderPath))
        {
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add(VeltoMenuFactory.Item("Reload from Disk", VeltoIconKind.Reload, _palette, async (_, _) =>
            {
                var core = _activeTab?.WebView.CoreWebView2;
                var (ok, refreshed, err) = await ReloadUnpackedExtensionCoreAsync(core, ext);
                if (ok && refreshed != null)
                {
                    VeltoStorage.SaveExtensions(_extensions);
                    _cloudSync.PushExtensionUpsert(_authSession, refreshed);
                    RebuildPinnedExtensionsToolbar();
                    _extensionsPopover?.RefreshList();
                    await PushStateToOpenInternalTabsAsync();
                    if (_activeTab != null) await ShowWebToastAsync(_activeTab, $"Reloaded {refreshed.Name} v{refreshed.Version}");
                }
                else if (_activeTab != null)
                {
                    await ShowWebToastAsync(_activeTab, string.IsNullOrWhiteSpace(err) ? "Reload failed" : err);
                }
            }));
            menu.Items.Add(VeltoMenuFactory.Item("Pack Extension (.crx + .pem)...", VeltoIconKind.Lock, _palette, async (_, _) =>
            {
                closeHost?.Invoke();
                await OpenPackExtensionModalAsync(ext.LocalFolderPath);
            }));
            menu.Items.Add(VeltoMenuFactory.Item("Open Extension Folder", VeltoIconKind.Globe, _palette, (_, _) =>
            {
                closeHost?.Invoke();
                try
                {
                    if (Directory.Exists(ext.LocalFolderPath))
                    {
                        System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                        {
                            FileName = "explorer.exe",
                            Arguments = $"\"{ext.LocalFolderPath}\"",
                            UseShellExecute = true
                        });
                    }
                }
                catch { }
            }));
        }

        if (!ext.BuiltIn)
        {
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add(VeltoMenuFactory.Item("Edit Code / Match Pattern...", VeltoIconKind.Palette, _palette, async (_, _) =>
            {
                closeHost?.Invoke();
                await OpenEditExtensionModalAsync(ext.Id);
            }));
            menu.Items.Add(VeltoMenuFactory.Item("Remove Extension", VeltoIconKind.Close, _palette, async (_, _) =>
            {
                var core = _activeTab?.WebView.CoreWebView2;
                if (!string.IsNullOrWhiteSpace(ext.RuntimeExtensionId))
                {
                    await RemoveNativeBrowserExtensionAsync(core, ext.RuntimeExtensionId);
                }
                _extensions.RemoveAll(e => e.Id == ext.Id && !e.BuiltIn);
                VeltoStorage.SaveExtensions(_extensions);
                _cloudSync.DeleteSubDocument(_authSession, "extensions", ext.Id);
                RebuildPinnedExtensionsToolbar();
                _extensionsPopover?.RefreshList();
                await PushStateToOpenInternalTabsAsync();
            }));
        }

        menu.Items.Add(VeltoMenuFactory.Item("Manage Extension (Details & Permissions)", VeltoIconKind.Settings, _palette, async (_, _) =>
        {
            closeHost?.Invoke();
            await OpenExtensionDetailsAsync(ext.Id);
        }));
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("Manage All Extensions", VeltoIconKind.Extension, _palette, async (_, _) =>
        {
            closeHost?.Invoke();
            await OpenOrFocusInternalTabAsync("velto://extensions");
        }));

        return menu;
    }

    private async Task ExecuteExtensionPrimaryActionAsync(BrowserExtensionEntry ext, Control? anchor)
    {
        if (!ext.Enabled)
        {
            var menu = BuildExtensionManageMenu(ext, closeHost: null);
            var target = anchor ?? _extBtn;
            menu.Show(target, new Point(target.Width - Dpi(210), target.Height + 4));
            return;
        }

        if (ext.ScriptKey == "fake_fill")
        {
            await RunFakeFillOnActiveTabAsync();
            return;
        }

        if (ext.ScriptKey is "adblock" or "youtube_total_adblock")
        {
            ShowShieldStatisticsModal();
            return;
        }

        if (ext.IsUnpacked && !string.IsNullOrWhiteSpace(ext.RuntimeExtensionId))
        {
            if (!string.IsNullOrWhiteSpace(ext.PopupPath))
            {
                ShowExtensionPopupDialog(ext, anchor ?? _extBtn);
                return;
            }
            if (!string.IsNullOrWhiteSpace(ext.OptionsPath))
            {
                string optUrl = $"chrome-extension://{ext.RuntimeExtensionId}/{ext.OptionsPath.TrimStart('/', '\\')}";
                await CreateTabAsync(optUrl, incognito: _activeTab?.IsIncognito ?? IsIncognitoWindow);
                return;
            }
        }

        if (!ext.BuiltIn && (!string.IsNullOrWhiteSpace(ext.CustomJs) || !string.IsNullOrWhiteSpace(ext.CustomCss)))
        {
            await RunCustomExtensionOnActiveTabAsync(ext);
            return;
        }

        await OpenOrFocusInternalTabAsync("velto://extensions");
    }

    private void ShowExtensionPopupDialog(BrowserExtensionEntry ext, Control? anchor)
    {
        try
        {
            if (_extPopupDialog != null && !_extPopupDialog.IsDisposed)
            {
                _extPopupDialog.Close();
                _extPopupDialog.Dispose();
            }
        }
        catch { }

        _extPopupDialog = new ExtensionPopupHostDialog(
            _palette,
            ext,
            EnsureEnvironmentAsync,
            anchor,
            onOpenInTab: url => _ = CreateTabAsync(url, incognito: _activeTab?.IsIncognito ?? IsIncognitoWindow),
            onReload: () => _ = ReloadUnpackedExtensionCoreAsync(_activeTab?.WebView.CoreWebView2, ext),
            onTogglePin: (targetExt, pinned) => _ = ToggleExtensionPinnedStateAsync(targetExt, pinned),
            onOpenDetails: id => _ = OpenExtensionDetailsAsync(id));
        _extPopupDialog.Show(this);
    }

    private async Task RunCustomExtensionOnActiveTabAsync(BrowserExtensionEntry ext)
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _activeTab == null) return;

        if (!string.IsNullOrWhiteSpace(ext.CustomCss))
        {
            string cssJson = JsonSerializer.Serialize(ext.CustomCss);
            string idJson = JsonSerializer.Serialize("velto-css-" + ext.Id);
            await core.ExecuteScriptAsync($@"(function(){{
                var el = document.getElementById({idJson});
                if (!el) {{ el = document.createElement('style'); el.id = {idJson}; (document.head || document.documentElement).appendChild(el); }}
                el.textContent = {cssJson};
            }})();");
        }
        if (!string.IsNullOrWhiteSpace(ext.CustomJs))
        {
            await core.ExecuteScriptAsync($"try {{ {ext.CustomJs} }} catch(e) {{ console.warn('Velto ext error:', e); }}");
        }
        await ShowWebToastAsync(_activeTab, $"Ran {ext.Name} on active tab");
    }

    private async Task ToggleExtensionPinnedStateAsync(BrowserExtensionEntry ext, bool pinned)
    {
        ext.PinnedToToolbar = pinned;
        VeltoStorage.SaveExtensions(_extensions);
        _cloudSync.PushExtensionUpsert(_authSession, ext);
        RebuildPinnedExtensionsToolbar();
        _extensionsPopover?.RefreshList();
        await PushStateToOpenInternalTabsAsync();
    }

    private async Task ToggleExtensionEnabledStateAsync(BrowserExtensionEntry ext, bool enabled)
    {
        ext.Enabled = enabled;
        await SetNativeBrowserExtensionEnabledAsync(_activeTab?.WebView.CoreWebView2, ext.RuntimeExtensionId, enabled);
        VeltoStorage.SaveExtensions(_extensions);
        _cloudSync.PushExtensionUpsert(_authSession, ext);

        if (string.Equals(ext.Id, "ext_adblock", StringComparison.OrdinalIgnoreCase))
        {
            _settings.AdBlockerEnabled = enabled;
            VeltoStorage.SaveSettings(_settings);
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
        }
        else if (string.Equals(ext.Id, "ext_youtube_total_adblock", StringComparison.OrdinalIgnoreCase))
        {
            _settings.YouTubeAdBlockEnabled = enabled;
            VeltoStorage.SaveSettings(_settings);
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
        }

        RebuildPinnedExtensionsToolbar();
        _extensionsPopover?.RefreshList();
        await PushStateToOpenInternalTabsAsync();
    }

    private async Task LoadUnpackedExtensionInteractiveAsync()
    {
        using var fbd = new FolderBrowserDialog
        {
            Description = "Select unpacked Chrome extension folder (containing manifest.json)",
            UseDescriptionForTitle = true,
            ShowNewFolderButton = false
        };
        if (fbd.ShowDialog(this) != DialogResult.OK) return;

        var (ok, ext, err) = ExtensionsEngine.ParseUnpackedFolder(fbd.SelectedPath);
        if (!ok || ext == null)
        {
            MessageBox.Show(this, string.IsNullOrWhiteSpace(err) ? "Could not load unpacked extension." : err, "Load Unpacked Extension", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return;
        }

        var existingPrev = _extensions.FirstOrDefault(x =>
            x.IsUnpacked &&
            string.Equals(x.LocalFolderPath, ext.LocalFolderPath, StringComparison.OrdinalIgnoreCase));
        ext.PinnedToToolbar = existingPrev?.PinnedToToolbar ?? true;

        var core = _activeTab?.WebView.CoreWebView2;
        if (core != null)
        {
            try
            {
                if (existingPrev != null && !string.IsNullOrWhiteSpace(existingPrev.RuntimeExtensionId))
                {
                    await RemoveNativeBrowserExtensionAsync(core, existingPrev.RuntimeExtensionId);
                }
                var nativeExt = await core.Profile.AddBrowserExtensionAsync(ext.LocalFolderPath);
                ext.RuntimeExtensionId = nativeExt.Id;
                ext.SourceLabel = "Unpacked (Chromium Runtime)";
            }
            catch { }
        }

        _extensions.RemoveAll(e =>
            e.Id == ext.Id ||
            (e.IsUnpacked && string.Equals(e.LocalFolderPath, ext.LocalFolderPath, StringComparison.OrdinalIgnoreCase)));
        _extensions.Add(ext);
        VeltoStorage.SaveExtensions(_extensions);
        _cloudSync.PushExtensionUpsert(_authSession, ext);
        RebuildPinnedExtensionsToolbar();
        _extensionsPopover?.RefreshList();
        await PushStateToOpenInternalTabsAsync();
        if (_activeTab != null) await ShowWebToastAsync(_activeTab, $"Loaded & pinned: {ext.Name} v{ext.Version}");
    }

    private async Task OpenPackExtensionModalAsync(string? prefillDir = null)
    {
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            string.Equals(InternalPagesRenderer.NormalizeRoute(_activeTab.CurrentUrl), "extensions", StringComparison.OrdinalIgnoreCase))
        {
            string dirJson = InternalPagesRenderer.SerializeForScript(prefillDir ?? "");
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.__openPackExtModal) window.__openPackExtModal({dirJson});");
            return;
        }
        _pendingPackPrefillDir = prefillDir;
        _pendingPackExtensionModal = true;
        await OpenOrFocusInternalTabAsync("velto://extensions");
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            string.Equals(InternalPagesRenderer.NormalizeRoute(_activeTab.CurrentUrl), "extensions", StringComparison.OrdinalIgnoreCase) &&
            _pendingPackExtensionModal)
        {
            _pendingPackExtensionModal = false;
            string dirJson = InternalPagesRenderer.SerializeForScript(_pendingPackPrefillDir ?? "");
            _pendingPackPrefillDir = null;
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.__openPackExtModal) window.__openPackExtModal({dirJson});");
        }
    }

    private async Task OpenEditExtensionModalAsync(string extId)
    {
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            string.Equals(InternalPagesRenderer.NormalizeRoute(_activeTab.CurrentUrl), "extensions", StringComparison.OrdinalIgnoreCase))
        {
            string idJson = InternalPagesRenderer.SerializeForScript(extId);
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.__openExtEditor) window.__openExtEditor({idJson});");
            return;
        }
        _pendingEditExtensionId = extId;
        await OpenOrFocusInternalTabAsync("velto://extensions");
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            string.Equals(InternalPagesRenderer.NormalizeRoute(_activeTab.CurrentUrl), "extensions", StringComparison.OrdinalIgnoreCase) &&
            !string.IsNullOrEmpty(_pendingEditExtensionId))
        {
            string idJson = InternalPagesRenderer.SerializeForScript(_pendingEditExtensionId);
            _pendingEditExtensionId = null;
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.__openExtEditor) window.__openExtEditor({idJson});");
        }
    }

    private async Task OpenExtensionDetailsAsync(string extId)
    {
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            string.Equals(InternalPagesRenderer.NormalizeRoute(_activeTab.CurrentUrl), "extensions", StringComparison.OrdinalIgnoreCase))
        {
            string idJson = InternalPagesRenderer.SerializeForScript(extId);
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.__openExtDetails) window.__openExtDetails({idJson});");
            return;
        }
        _pendingDetailsExtensionId = extId;
        await OpenOrFocusInternalTabAsync("velto://extensions");
        if (_activeTab != null && _activeTab.Initialized && _activeTab.WebView.CoreWebView2 != null &&
            string.Equals(InternalPagesRenderer.NormalizeRoute(_activeTab.CurrentUrl), "extensions", StringComparison.OrdinalIgnoreCase) &&
            !string.IsNullOrEmpty(_pendingDetailsExtensionId))
        {
            string idJson = InternalPagesRenderer.SerializeForScript(_pendingDetailsExtensionId);
            _pendingDetailsExtensionId = null;
            await _activeTab.WebView.CoreWebView2.ExecuteScriptAsync($"if(window.__openExtDetails) window.__openExtDetails({idJson});");
        }
    }

    private async Task FetchAndShowOmniboxSuggestionsAsync()
    {
        if (IsDisposed || !_omnibox.Focused) return;
        string raw = _omnibox.Text.Trim();
        if (string.IsNullOrEmpty(raw))
        {
            _omniboxSuggestPopup?.Hide();
            return;
        }

        _omniboxSuggestCts?.Cancel();
        _omniboxSuggestCts?.Dispose();
        _omniboxSuggestCts = new CancellationTokenSource();
        var ct = _omniboxSuggestCts.Token;

        var items = await BuildUnifiedSearchSuggestionsAsync(raw, includeWeb: _settings.SearchSuggestionsEnabled, ct);
        if (ct.IsCancellationRequested || IsDisposed || !_omnibox.Focused) return;

        if (_omniboxSuggestPopup == null || _omniboxSuggestPopup.IsDisposed)
        {
            _omniboxSuggestPopup = new VeltoOmniboxSuggestPopup(_palette);
            _omniboxSuggestPopup.ItemActivated += item =>
            {
                _omniboxSuggestPopup.Hide();
                if (_activeTab != null)
                {
                    _ = NavigateTabAsync(_activeTab, item.ActionValue);
                }
            };
        }
        _omniboxSuggestPopup.SetItems(items, _omniboxPill);
    }

    private async Task<List<OmniboxSuggestionItem>> BuildUnifiedSearchSuggestionsAsync(string rawQuery, bool includeWeb, CancellationToken ct)
    {
        var items = new List<OmniboxSuggestionItem>();
        string q = (rawQuery ?? "").Trim();
        if (string.IsNullOrEmpty(q)) return items;

        bool looksLikeUrl = q.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                            q.StartsWith("https://", StringComparison.OrdinalIgnoreCase) ||
                            q.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) ||
                            (!q.Contains(' ') && q.Contains('.') && q.Length >= 3);

        string directUrl = VeltoStorage.ResolveOmniboxInput(q, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
        items.Add(new OmniboxSuggestionItem(
            looksLikeUrl ? q : $"{q} — Search {_settings.SearchEngine}",
            looksLikeUrl ? directUrl : $"{_settings.SearchEngine} Search",
            directUrl,
            looksLikeUrl ? "url" : "search"));

        // Match internal Velto chrome routes
        var routes = new[]
        {
            ("velto://settings", "Settings & Chrome Preferences"),
            ("velto://extensions", "Extensions Manager"),
            ("velto://passwords", "Password Manager"),
            ("velto://bookmarks", "Bookmarks"),
            ("velto://history", "Browsing History"),
            ("velto://downloads", "Downloads"),
            ("velto://shield", "Velto Shield Breakdown"),
            ("velto://vpn", "Velto VPN & IP"),
            ("velto://speedtest", "Network Speed Test")
        };
        foreach (var (rUrl, rTitle) in routes)
        {
            if (rUrl.Contains(q, StringComparison.OrdinalIgnoreCase) || rTitle.Contains(q, StringComparison.OrdinalIgnoreCase))
            {
                items.Add(new OmniboxSuggestionItem(rTitle, rUrl, rUrl, "internal"));
                if (items.Count >= 4) break;
            }
        }

        // Match bookmarks
        foreach (var bm in _bookmarks)
        {
            if (items.Count >= 5) break;
            if (bm.Title.Contains(q, StringComparison.OrdinalIgnoreCase) || bm.Url.Contains(q, StringComparison.OrdinalIgnoreCase))
            {
                items.Add(new OmniboxSuggestionItem(string.IsNullOrWhiteSpace(bm.Title) ? bm.Url : bm.Title, bm.Url, bm.Url, "bookmark"));
            }
        }

        // Match recent history (deduplicated)
        foreach (var h in _history.Take(120))
        {
            if (items.Count >= 6) break;
            if ((h.Title.Contains(q, StringComparison.OrdinalIgnoreCase) || h.Url.Contains(q, StringComparison.OrdinalIgnoreCase)) &&
                !items.Any(existing => existing.ActionValue.Equals(h.Url, StringComparison.OrdinalIgnoreCase)))
            {
                items.Add(new OmniboxSuggestionItem(string.IsNullOrWhiteSpace(h.Title) ? h.Url : h.Title, h.Url, h.Url, "history"));
            }
        }

        if (includeWeb && !looksLikeUrl)
        {
            var webSuggests = await ExtensionsEngine.FetchSearchSuggestionsAsync(q, _settings.SearchEngine, ct);
            foreach (string s in webSuggests)
            {
                if (items.Count >= 8) break;
                string searchTarget = VeltoStorage.SearchUrl(_settings.SearchEngine, s, _settings.CustomSearchUrlTemplate);
                if (!items.Any(existing => existing.Title.Equals(s, StringComparison.OrdinalIgnoreCase)))
                {
                    items.Add(new OmniboxSuggestionItem(s, $"Search {_settings.SearchEngine}", searchTarget, "search"));
                }
            }
        }

        return items.Take(8).ToList();
    }

    private void OpenPageQrGeneratorDialog()
    {
        string targetUrl = _activeTab?.CurrentUrl ?? "https://velto-browser.app";
        using var dlg = new VeltoPageQrDialog(_palette, targetUrl, EnsureEnvironmentAsync);
        dlg.ShowDialog(this);
    }

    private async Task CaptureActiveTabScreenshotAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _activeTab == null) return;
        try
        {
            string stamp = DateTime.Now.ToString("yyyyMMdd-HHmmss");
            string fileName = $"velto-screenshot-{stamp}.png";
            string outPath = Path.Combine(VeltoStorage.DownloadsDirectory, fileName);
            await using (var fs = new FileStream(outPath, FileMode.Create, FileAccess.Write, FileShare.None))
            {
                await core.CapturePreviewAsync(CoreWebView2CapturePreviewImageFormat.Png, fs);
            }
            var rec = new DownloadRecord
            {
                FileName = fileName,
                Url = _activeTab.CurrentUrl,
                LocalPath = outPath,
                TotalBytes = new FileInfo(outPath).Length,
                DownloadedBytes = new FileInfo(outPath).Length,
                Status = "Completed",
                SpeedLabel = "Screenshot PNG"
            };
            _downloads.Insert(0, rec);
            VeltoStorage.SaveDownloads(_downloads);
            NotifyDownloadsChanged();
            UpdateBottomStatusPill($"Screenshot saved: {fileName}", false);
            await ShowWebToastAsync(_activeTab, $"Screenshot saved to Downloads: {fileName}");
        }
        catch (Exception ex)
        {
            UpdateBottomStatusPill("Screenshot failed: " + ex.Message, false);
        }
    }

    private async Task TogglePictureInPictureAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _activeTab == null) return;
        string res = await core.ExecuteScriptAsync(ExtensionsEngine.BuildPiPToggleScript());
        if (res.Contains("none", StringComparison.OrdinalIgnoreCase))
        {
            UpdateBottomStatusPill("No active video found for Picture-in-Picture", false);
        }
        else if (res.Contains("entered", StringComparison.OrdinalIgnoreCase))
        {
            UpdateBottomStatusPill("Picture-in-Picture enabled", false);
        }
        else if (res.Contains("exited", StringComparison.OrdinalIgnoreCase))
        {
            UpdateBottomStatusPill("Picture-in-Picture closed", false);
        }
    }

    private async Task TranslateActivePageAsync()
    {
        if (_activeTab == null) return;
        string cur = _activeTab.CurrentUrl;
        if (!cur.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
            !cur.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            await ShowWebToastAsync(_activeTab, "Open a website first to translate it");
            return;
        }
        string trUrl = $"https://translate.google.com/translate?sl=auto&tl=en&u={Uri.EscapeDataString(cur)}";
        await CreateTabAsync(trUrl, _activeTab.IsIncognito);
    }

    private async Task ToggleReaderModeAsync()
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || _activeTab == null) return;
        if (_activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            await ShowWebToastAsync(_activeTab, "Open an article or webpage to use Reader Mode");
            return;
        }
        await core.ExecuteScriptAsync(ExtensionsEngine.BuildReaderModeToggleScript());
    }

    private async void OnFormKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.KeyCode == Keys.F11)
        {
            e.SuppressKeyPress = true;
            ToggleFullscreen();
        }
        else if (e.KeyCode == Keys.Escape && _isFullscreen && !_findBar.Visible)
        {
            e.SuppressKeyPress = true;
            ToggleFullscreen();
        }
        else if (e.Control && e.Shift && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await ReopenLastClosedTabAsync(); }
        else if (e.Control && e.Shift && e.KeyCode == Keys.N) { e.SuppressKeyPress = true; Program.LaunchWindow("velto://incognito", isIncognito: true); }
        else if (e.Control && e.Shift && e.KeyCode == Keys.I) { e.SuppressKeyPress = true; ToggleInPageDevTools(); }
        else if (e.Control && e.Shift && e.KeyCode == Keys.C) { e.SuppressKeyPress = true; await StartInspectElementPickerAsync(); }
        else if (e.Alt && e.Shift && e.KeyCode == Keys.F) { e.SuppressKeyPress = true; await RunFakeFillOnActiveTabAsync(); }
        else if (e.Control && e.Shift && e.KeyCode == Keys.Delete) { e.SuppressKeyPress = true; await OpenClearBrowsingDataModalAsync(); }
        else if (e.Control && e.KeyCode == Keys.Tab)
        {
            if (_tabs.Count > 1 && _activeTab != null)
            {
                e.SuppressKeyPress = true;
                int cur = _tabs.IndexOf(_activeTab);
                int next = e.Shift ? (cur - 1 + _tabs.Count) % _tabs.Count : (cur + 1) % _tabs.Count;
                SelectTab(_tabs[next].TabId);
            }
        }
        else if (e.Control && !e.Shift && !e.Alt && e.KeyCode >= Keys.D1 && e.KeyCode <= Keys.D9)
        {
            e.SuppressKeyPress = true;
            int idx = e.KeyCode == Keys.D9 ? _tabs.Count - 1 : (int)(e.KeyCode - Keys.D1);
            if (idx >= 0 && idx < _tabs.Count) SelectTab(_tabs[idx].TabId);
        }
        else if (e.Control && !e.Shift && !e.Alt && (e.KeyCode == Keys.D0 || e.KeyCode == Keys.NumPad0))
        {
            e.SuppressKeyPress = true;
            _settings.ZoomPercent = 100;
            VeltoStorage.SaveSettings(_settings);
            ApplyZoomAll();
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
            await PushStateToOpenInternalTabsAsync();
        }
        else if (e.Control && (e.KeyCode == Keys.Oemplus || e.KeyCode == Keys.Add))
        {
            e.SuppressKeyPress = true;
            AdjustZoom(10);
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
            await PushStateToOpenInternalTabsAsync();
        }
        else if (e.Control && (e.KeyCode == Keys.OemMinus || e.KeyCode == Keys.Subtract))
        {
            e.SuppressKeyPress = true;
            AdjustZoom(-10);
            _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
            await PushStateToOpenInternalTabsAsync();
        }
        else if (e.Control && e.KeyCode == Keys.N) { e.SuppressKeyPress = true; Program.LaunchWindow("velto://start", isIncognito: false); }
        else if (e.Control && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await CreateTabAsync(IsIncognitoWindow ? "velto://incognito" : "velto://start", IsIncognitoWindow); }
        else if (e.Control && e.KeyCode == Keys.W) { e.SuppressKeyPress = true; CloseActiveTab(); }
        else if (e.Control && e.KeyCode == Keys.L) { e.SuppressKeyPress = true; _omnibox.Focus(); _omnibox.SelectAll(); }
        else if (e.Control && e.KeyCode == Keys.D) { e.SuppressKeyPress = true; ToggleActiveBookmark(); }
        else if (e.Control && e.KeyCode == Keys.H) { e.SuppressKeyPress = true; await OpenOrFocusInternalTabAsync("velto://history"); }
        else if (e.Control && e.KeyCode == Keys.J) { e.SuppressKeyPress = true; await OpenOrFocusInternalTabAsync("velto://downloads"); }
        else if (e.Control && e.KeyCode == Keys.F) { e.SuppressKeyPress = true; _findBar.Visible = true; _findTxt.Focus(); }
        else if (e.Control && e.KeyCode == Keys.P) { e.SuppressKeyPress = true; _activeTab?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser); }
        else if (e.KeyCode == Keys.F5 || (e.Control && e.KeyCode == Keys.R))
        {
            e.SuppressKeyPress = true;
            if (_activeTab != null)
            {
                if (_activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)) await NavigateTabAsync(_activeTab, _activeTab.CurrentUrl);
                else _activeTab.WebView.Reload();
            }
        }
        else if (e.KeyCode == Keys.F12) { e.SuppressKeyPress = true; ToggleInPageDevTools(); }
    }

    private async Task OpenQrBarcodeScannerAsync()
    {
        try
        {
            using var dlg = new QrBarcodeScannerDialog(_palette, EnsureEnvironmentAsync);
            if (dlg.ShowDialog(this) != DialogResult.OK || string.IsNullOrWhiteSpace(dlg.SelectedPayload))
            {
                return;
            }
            string payload = dlg.SelectedPayload.Trim();
            if (dlg.ShouldCopyOnly)
            {
                Clipboard.SetText(payload);
                UpdateBottomStatusPill("Copied scanned code to clipboard", false);
                return;
            }
            string resolved = VeltoStorage.ResolveOmniboxInput(payload, _settings.SearchEngine, _settings.HttpsOnlyEnabled, _settings.CustomSearchUrlTemplate);
            if (_activeTab != null)
            {
                await NavigateTabAsync(_activeTab, resolved);
            }
        }
        catch (Exception ex)
        {
            MessageBox.Show(this, "QR scanner error: " + ex.Message, "Velto-Browser", MessageBoxButtons.OK, MessageBoxIcon.Warning);
        }
    }
}
