using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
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
    private string _lastSyncLabel = "Not synced";
    private string _syncStatusText = "Sign in with Google to sync bookmarks, history, themes, Shield stats & passwords";

    private BrowserTabSession? _activeTab;
    private CoreWebView2Environment? _sharedEnv;
    private Task<CoreWebView2Environment>? _envPrewarmTask;
    private WebView2? _warmSpareWebView;
    private bool _warmSpareReady;
    private bool _prewarmingSpare;
    private long _lastShieldSyncMs;
    private long _lastShieldDiskSaveMs;
    private VeltoThemePalette _palette;

    private NetworkDiagnosticsInfo _diagnostics = VeltoSpeedTestService.GetLocalDiagnostics();
    private bool _diagnosticsFetched;
    private SpeedTestSnapshot _speedTest = new("Ready to test connection to Cloudflare Edge", 0, 0, 0, 0, 0, false, false, null);
    private CancellationTokenSource? _speedTestCts;
    private ReleaseCheckResult? _releaseInfo;
    private bool _showUpdateModal;
    private bool _isCheckingUpdate;
    private bool _pendingThemeStudioModal;
    private UpdateDownloadSnapshot _updateDownload = new("Idle", 0, 0, 0, null, null);
    private CancellationTokenSource? _updateDownloadCts;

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
    private readonly VeltoIconButton _autofillBtn = new() { IconKind = VeltoIconKind.Key, PillText = "Fill", Size = new Size(60, 26), IconSize = 13, Visible = false };
    private readonly VeltoIconButton _bookmarkBtn = new() { IconKind = VeltoIconKind.Star, Size = new Size(26, 26), IconSize = 15 };

    private readonly VeltoIconButton _shieldBtn = new() { IconKind = VeltoIconKind.Shield, PillText = "0", Size = new Size(54, 30), IconSize = 14 };
    private readonly VeltoIconButton _passwordsBtn = new() { IconKind = VeltoIconKind.Key, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _downloadsBtn = new() { IconKind = VeltoIconKind.Download, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _extBtn = new() { IconKind = VeltoIconKind.Extension, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _speedTestBtn = new() { IconKind = VeltoIconKind.SpeedTest, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _accountBtn = new() { IconKind = VeltoIconKind.UserAccount, Size = new Size(32, 32), IconSize = 15 };
    private readonly VeltoIconButton _menuBtn = new() { IconKind = VeltoIconKind.MoreDots, Size = new Size(32, 32), IconSize = 15 };

    private readonly FlowLayoutPanel _bookmarksBar = new() { Dock = DockStyle.Top, Height = 34, Padding = new Padding(14, 4, 14, 4), AutoScroll = false, WrapContents = false };
    private readonly BufferedContainerPanel _findBar = new() { Dock = DockStyle.Top, Height = 40, Visible = false, Padding = new Padding(12, 5, 12, 5) };
    private readonly BufferedContainerPanel _savePasswordBar = new() { Dock = DockStyle.Top, Height = 42, Visible = false, Padding = new Padding(12, 6, 12, 6) };
    private readonly BufferedContainerPanel _contentHost = new() { Dock = DockStyle.Fill };
    private readonly VeltoStatusBubble _statusBubble = new();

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
        _settings = VeltoStorage.LoadSettings();
        _shieldStats = VeltoStorage.LoadShieldStats();
        _authSession = isIncognitoWindow ? null : VeltoCloudAuthService.LoadSession();
        if (_authSession != null)
        {
            _syncStatusText = $"Signed in as {_authSession.Email}";
        }
        _bookmarks = VeltoStorage.LoadBookmarks();
        _history = VeltoStorage.LoadHistory();
        _downloads = VeltoStorage.LoadDownloads();
        _extensions = VeltoStorage.LoadExtensions();
        _passwords = PasswordVaultManager.LoadPasswords();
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

        _telemetryTimer.Tick += async (_, _) => await PushTelemetryToStartTabsAsync();
        _telemetryTimer.Start();

        Resize += (_, _) =>
        {
            UpdateResponsiveToolbarVisibility();
            UpdateWindowControlIcons();
            LayoutToolbar();
        };
        KeyDown += OnFormKeyDown;
        FormClosed += (_, _) =>
        {
            VeltoStorage.SaveShieldStats(_shieldStats);
            _telemetryTimer.Stop();
            _telemetryTimer.Dispose();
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
            string startUrl = initialUrl ?? (IsIncognitoWindow ? "velto://incognito" : "velto://start");
            await CreateTabAsync(startUrl, incognito: IsIncognitoWindow);
            _ = PrewarmSpareWebViewAsync();
            _ = RunStartupUpdateCheckAsync();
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
            foreach (var navBtn in new[] { _backBtn, _fwdBtn, _reloadBtn, _homeBtn })
            {
                navBtn.SetBounds(lx, navY, btnSize, btnSize);
                lx += navStep;
            }

            int rx = w - marginX;
            var rightBtns = new[] { _menuBtn, _accountBtn, _speedTestBtn, _extBtn, _downloadsBtn, _passwordsBtn, _shieldBtn };
            foreach (var rBtn in rightBtns)
            {
                if (!rBtn.Visible) continue;
                if (rBtn == _shieldBtn)
                {
                    int sw = rBtn.AutoMeasurePillWidth(52);
                    rx -= sw;
                    rBtn.SetBounds(rx, Math.Max(Dpi(2), (h - shieldH) / 2), sw, shieldH);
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

            if (_autofillBtn.Visible)
            {
                int aw = _autofillBtn.AutoMeasurePillWidth(54);
                rx -= aw;
                _autofillBtn.SetBounds(rx, (h - secH) / 2, aw, secH);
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
        _toolTip.SetToolTip(_autofillBtn, "Autofill Saved Credentials");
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
            _securityBtn, _omnibox, _clearUrlBtn, _goUrlBtn, _autofillBtn, _bookmarkBtn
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
        };
        _omnibox.TextChanged += (_, _) => RefreshOmniboxActionButtons();

        // 3. Main Chrome/Firefox Toolbar Row
        _toolbarRow.Controls.AddRange(new Control[]
        {
            _backBtn, _fwdBtn, _reloadBtn, _homeBtn, _omniboxPill,
            _shieldBtn, _passwordsBtn, _downloadsBtn, _extBtn, _speedTestBtn, _accountBtn, _menuBtn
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

        // 6. Content host bottom-left Chrome-style loading/link status pill
        _contentHost.Controls.Add(_statusBubble);
        _contentHost.Resize += (_, _) => PositionStatusBubble();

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
            if (_activeTab != null) await NavigateTabAsync(_activeTab, _activeTab.IsIncognito ? "velto://incognito" : "velto://start");
        };
        _securityBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield");
        _shieldBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield");
        _clearUrlBtn.Click += (_, _) =>
        {
            _omnibox.Clear();
            _omnibox.Focus();
        };
        _goUrlBtn.Click += async (_, _) =>
        {
            if (_activeTab != null)
            {
                string resolved = VeltoStorage.ResolveOmniboxInput(_omnibox.Text, _settings.SearchEngine, _settings.HttpsOnlyEnabled);
                await NavigateTabAsync(_activeTab, resolved);
            }
        };
        _omnibox.KeyDown += async (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                if (_activeTab != null)
                {
                    string resolved = VeltoStorage.ResolveOmniboxInput(_omnibox.Text, _settings.SearchEngine, _settings.HttpsOnlyEnabled);
                    await NavigateTabAsync(_activeTab, resolved);
                }
            }
        };
        _bookmarkBtn.Click += (_, _) => ToggleActiveBookmark();
        _autofillBtn.Click += (_, _) => ShowAutofillPopup();
        _passwordsBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://passwords");
        _downloadsBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://downloads");
        _extBtn.Click += async (_, _) => await OpenOrFocusInternalTabAsync("velto://extensions");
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
        _extBtn.Visible = wide;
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
            IsVeltoPage = t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)
        });
        _tabStrip.SetTabs(visuals, _activeTab?.TabId);
    }

    private void PositionStatusBubble()
    {
        if (_contentHost.IsDisposed || _statusBubble.IsDisposed) return;
        _statusBubble.Location = new Point(10, Math.Max(4, _contentHost.ClientSize.Height - _statusBubble.Height - 8));
        _statusBubble.BringToFront();
    }

    private void UpdateBottomStatusPill(string? text, bool isLoading)
    {
        if (IsDisposed || _contentHost.IsDisposed) return;
        _statusBubble.Palette = _palette;
        _statusBubble.UpdateStatus(text, isLoading, _contentHost.ClientSize.Width);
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
            else _contentHost.Focus();
        }

        ApplyThemePalette();
        RefreshTabStrip();
        SyncToolbarFromActiveTab(forceOmniboxSync: true);

        string? hoverText = target.Initialized && !target.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase)
            ? target.WebView.CoreWebView2?.StatusBarText
            : null;
        UpdateBottomStatusPill(hoverText, target.IsLoading);
    }

    private async Task<CoreWebView2Environment> EnsureEnvironmentCoreAsync()
    {
        if (_sharedEnv != null) return _sharedEnv;
        string userDataFolder = Path.Combine(VeltoStorage.AppDataDirectory, "WebView2Profile");
        var envOpts = new CoreWebView2EnvironmentOptions();
        var args = new List<string>
        {
            "--enable-gpu-rasterization",
            "--enable-zero-copy",
            "--enable-quic",
            "--enable-parallel-downloading",
            "--disable-background-timer-throttling",
            "--disable-renderer-backgrounding"
        };
        if (!string.IsNullOrWhiteSpace(_settings.CustomProxyAddress))
        {
            args.Add($"--proxy-server={_settings.CustomProxyAddress}");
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
            _contentHost.Controls.Add(spare);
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
        }
        else
        {
            var env = await EnsureEnvironmentAsync();
            tab = new BrowserTabSession(incognito);
            tab.WebView.DefaultBackgroundColor = _palette.WindowBg;
            _tabs.Add(tab);
            _contentHost.Controls.Add(tab.WebView);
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
        core.SetVirtualHostNameToFolderMapping(
            "velto.themes",
            VeltoStorage.ThemesDirectory,
            CoreWebView2HostResourceAccessKind.Allow
        );
        tab.WebView.ZoomFactor = _settings.ZoomPercent / 100.0;

        core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);
        core.WebResourceRequested += (_, e) =>
        {
            var eval = ExtensionsEngine.EvaluateRequest(e.Request.Uri, _settings.AdBlockerEnabled, _settings.YouTubeAdBlockEnabled);
            if (eval.Blocked)
            {
                e.Response = core.Environment.CreateWebResourceResponse(Stream.Null, 200, "OK", "Content-Type: text/plain");
                tab.TrackersBlocked++;
                _shieldStats.RecordBlock(eval.Category, eval.Host, eval.EstimatedBytesSaved);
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
                var rec = new DownloadRecord
                {
                    FileName = fileName,
                    Url = url,
                    LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, fileName)
                };
                VeltoDownloadEngine.StartOrResume(rec, _downloads, NotifyDownloadsChanged);
                BeginInvoke(() => SyncToolbarFromActiveTab());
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

        core.NavigationCompleted += async (_, _) =>
        {
            tab.IsLoading = false;
            tab.ExpectingInternalRender = false;
            string realUrl = core.Source ?? tab.CurrentUrl;
            bool isInternal = tab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase) &&
                              (realUrl.StartsWith("about:", StringComparison.OrdinalIgnoreCase) ||
                               realUrl.StartsWith("data:", StringComparison.OrdinalIgnoreCase) ||
                               realUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase));

            if (!isInternal && !realUrl.StartsWith("data:", StringComparison.OrdinalIgnoreCase) && !realUrl.StartsWith("about:", StringComparison.OrdinalIgnoreCase))
            {
                tab.CurrentUrl = realUrl;
                tab.PageTitle = string.IsNullOrWhiteSpace(core.DocumentTitle) ? tab.CurrentUrl : core.DocumentTitle;
            }
            else if (tab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
            {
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
            }

            if (!tab.IsIncognito && tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                RecordHistory(tab.PageTitle, tab.CurrentUrl);
                await core.ExecuteScriptAsync(PasswordVaultManager.PasswordCaptureScript);
            }

            if (tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                foreach (string script in ExtensionsEngine.BuildInjectionScripts(tab.CurrentUrl, _extensions))
                {
                    await core.ExecuteScriptAsync(script);
                }
            }

            RefreshTabStrip();
            if (ReferenceEquals(_activeTab, tab))
            {
                SyncToolbarFromActiveTab();
                UpdateBottomStatusPill(isInternal ? null : core.StatusBarText, false);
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
                            PasswordVaultManager.BuildInlineAutofillBannerScript(domain, new List<SavedPasswordEntry>(), vaultLocked: true));
                    }
                    else
                    {
                        var matches = PasswordVaultManager.FindMatchingCredentials(_passwords, url);
                        if (matches.Count > 0)
                        {
                            await tab.WebView.CoreWebView2.ExecuteScriptAsync(
                                PasswordVaultManager.BuildInlineAutofillBannerScript(domain, matches, vaultLocked: false));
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
            case "velto_search":
            {
                string q = GetStr(root, "query");
                string resolved = VeltoStorage.ResolveOmniboxInput(q, _settings.SearchEngine, _settings.HttpsOnlyEnabled);
                await NavigateTabAsync(tab, resolved);
                break;
            }
            case "velto_nav":
            {
                string target = GetStr(root, "url");
                if (!string.IsNullOrWhiteSpace(target)) await NavigateTabAsync(tab, target);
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

            case "velto_ext_toggle":
            {
                string id = GetStr(root, "id");
                bool enabled = root.TryGetProperty("enabled", out var en) && en.GetBoolean();
                var ext = _extensions.FirstOrDefault(x => x.Id == id);
                if (ext != null)
                {
                    ext.Enabled = enabled;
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
                    await PushStateToOpenInternalTabsAsync();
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
                await PushStateToOpenInternalTabsAsync();
                break;
            }
            case "velto_ext_remove":
            {
                string id = GetStr(root, "id");
                _extensions.RemoveAll(e => e.Id == id && !e.BuiltIn);
                VeltoStorage.SaveExtensions(_extensions);
                _cloudSync.DeleteSubDocument(_authSession, "extensions", id);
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
                foreach (string id in ids.Take(60))
                {
                    _cloudSync.DeleteSubDocument(_authSession, "history", id);
                }
                await PushStateToOpenInternalTabsAsync();
                break;
            }

            case "velto_speedtest_start":
                StartSpeedTest();
                break;
            case "velto_speedtest_stop":
                _speedTestCts?.Cancel();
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
                    }
                    VeltoStorage.SaveSettings(_settings);
                    _cloudSync.QueueSettingsSync(_authSession, _settings, _shieldStats.TotalBlocked);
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
        }
    }

    private void SyncExtensionShieldFlag(string extId, bool enabled)
    {
        var ext = _extensions.FirstOrDefault(e => string.Equals(e.Id, extId, StringComparison.OrdinalIgnoreCase));
        if (ext != null && ext.Enabled != enabled)
        {
            ext.Enabled = enabled;
            VeltoStorage.SaveExtensions(_extensions);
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
        VaultUnlocked = PasswordVaultManager.IsUnlocked,
        Passwords = PasswordVaultManager.IsUnlocked ? _passwords : new List<SavedPasswordEntry>(),
        Extensions = _extensions,
        Downloads = _downloads,
        Diagnostics = _diagnostics,
        SpeedTest = _speedTest,
        ReleaseInfo = _releaseInfo,
        Account = BuildAccountState(),
        ShieldStats = _shieldStats.CreateSnapshot()
        };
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
        SyncToolbarFromActiveTab();
        await PushStateToOpenInternalTabsAsync();
        if (showToastTab != null)
        {
            await ShowWebToastAsync(showToastTab, ok ? $"Synced across devices ({_authSession.Email})" : statusText);
        }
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
            menu.Items.Add(VeltoMenuFactory.Item("Velto Shield Breakdown", VeltoIconKind.Shield, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield")));
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add(VeltoMenuFactory.Item("Sign Out", VeltoIconKind.Close, _palette, async (_, _) => await SignOutGoogleAsync(_activeTab)));
        }
        else
        {
            menu.Items.Add(VeltoMenuFactory.Item("Sign in with Google", VeltoIconKind.UserAccount, _palette, async (_, _) => await SignInWithGoogleAndSyncAsync(_activeTab)));
            menu.Items.Add(VeltoMenuFactory.Item("Velto Shield Breakdown", VeltoIconKind.Shield, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield")));
            menu.Items.Add(VeltoMenuFactory.Item("Sync Settings", VeltoIconKind.Settings, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://settings")));
        }
        menu.Show(_accountBtn, new Point(_accountBtn.Width - 230, _accountBtn.Height + 4));
    }

    private async Task PushTelemetryToStartTabsAsync()
    {
        if (IsDisposed || _activeTab == null || !_activeTab.Initialized || _activeTab.WebView.CoreWebView2 == null) return;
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
        _releaseInfo = await VeltoUpdaterService.CheckLatestGitHubReleaseAsync();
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
        tab.CurrentUrl = url;
        if (url.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            string route = InternalPagesRenderer.NormalizeRoute(url);
            tab.PageTitle = InternalPagesRenderer.BuildPageTitle(route, tab.IsIncognito);
            tab.IsLoading = false;
            tab.ExpectingInternalRender = true;
            tab.WebView.NavigateToString(InternalPagesRenderer.BuildHtml(BuildInternalState(route, tab.IsIncognito)));
            if (route == "speedtest") _ = EnsureDiagnosticsAsync();
            if (ReferenceEquals(_activeTab, tab))
            {
                if (_omnibox.Focused && tab.Initialized && tab.WebView.CanFocus) tab.WebView.Focus();
                UpdateBottomStatusPill(null, false);
            }
        }
        else
        {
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
        _contentHost.Controls.Remove(t.WebView);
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
        if (forceOmniboxSync || !_omnibox.Focused)
        {
            _omnibox.Text = t.CurrentUrl;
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
        var entry = new HistoryEntry { Title = title, Url = url };
        _history.Insert(0, entry);
        if (_history.Count > 300) _history.RemoveRange(300, _history.Count - 300);
        VeltoStorage.SaveHistoryBackground(_history);
        _cloudSync.PushHistoryCreate(_authSession, entry);
    }

    private async Task FindInActiveTabAsync(string query, bool forward)
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || string.IsNullOrEmpty(query)) return;
        await core.ExecuteScriptAsync($"window.find({JsonSerializer.Serialize(query)}, false, {(forward ? "false" : "true")}, true);");
    }

    private void ShowMainMenu()
    {
        var menu = new ContextMenuStrip
        {
            Renderer = new VeltoMenuRenderer(_palette),
            ShowImageMargin = true,
            Padding = new Padding(4)
        };
        if (_authSession != null && _authSession.IsValid)
        {
            menu.Items.Add(VeltoMenuFactory.Item($"Google Sync: {_authSession.Email}", VeltoIconKind.CloudSync, _palette, async (_, _) => await RunCloudSyncAsync(showToastTab: _activeTab)));
        }
        else
        {
            menu.Items.Add(VeltoMenuFactory.Item("Sign in with Google (Cloud Sync)", VeltoIconKind.UserAccount, _palette, async (_, _) => await SignInWithGoogleAndSyncAsync(_activeTab)));
        }
        menu.Items.Add(VeltoMenuFactory.Item($"Velto Shield Breakdown ({_shieldStats.TotalBlocked} blocked)", VeltoIconKind.Shield, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://shield")));
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("New Tab (Ctrl+T)", VeltoIconKind.Plus, _palette, async (_, _) => await CreateTabAsync(IsIncognitoWindow ? "velto://incognito" : "velto://start", IsIncognitoWindow)));
        menu.Items.Add(VeltoMenuFactory.Item("New Window (Ctrl+N)", VeltoIconKind.Globe, _palette, (_, _) => Program.LaunchWindow("velto://start", isIncognito: false)));
        menu.Items.Add(VeltoMenuFactory.Item("New Incognito Window (Ctrl+Shift+N)", VeltoIconKind.Incognito, _palette, (_, _) => Program.LaunchWindow("velto://incognito", isIncognito: true)));
        if (_closedTabs.Count > 0)
        {
            menu.Items.Add(VeltoMenuFactory.Item("Reopen Closed Tab (Ctrl+Shift+T)", VeltoIconKind.Restore, _palette, async (_, _) => await ReopenLastClosedTabAsync()));
        }
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("Password Manager", VeltoIconKind.Key, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://passwords")));
        menu.Items.Add(VeltoMenuFactory.Item("Extensions (Chrome & Custom JS/CSS)", VeltoIconKind.Extension, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://extensions")));
        menu.Items.Add(VeltoMenuFactory.Item("Downloads Manager", VeltoIconKind.Download, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://downloads")));
        menu.Items.Add(VeltoMenuFactory.Item("Bookmarks", VeltoIconKind.Bookmark, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://bookmarks")));
        menu.Items.Add(VeltoMenuFactory.Item("Browsing History", VeltoIconKind.History, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://history")));
        menu.Items.Add(VeltoMenuFactory.Item("Network Speed Test", VeltoIconKind.SpeedTest, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://speedtest")));
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add(VeltoMenuFactory.Item("Find in Page (Ctrl+F)", VeltoIconKind.Find, _palette, (_, _) => { _findBar.Visible = true; _findTxt.Focus(); }));
        menu.Items.Add(VeltoMenuFactory.Item("Print / Save as PDF (Ctrl+P)", VeltoIconKind.Print, _palette, (_, _) => _activeTab?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser)));
        menu.Items.Add(VeltoMenuFactory.Item($"Zoom In (+10% · {_settings.ZoomPercent}%)", VeltoIconKind.Plus, _palette, (_, _) => AdjustZoom(10)));
        menu.Items.Add(VeltoMenuFactory.Item("Zoom Out (-10%)", VeltoIconKind.Search, _palette, (_, _) => AdjustZoom(-10)));
        menu.Items.Add(VeltoMenuFactory.Item("Developer Tools (F12)", VeltoIconKind.Globe, _palette, (_, _) => _activeTab?.WebView.CoreWebView2?.OpenDevToolsWindow()));
        menu.Items.Add(new ToolStripSeparator());
        if (!VeltoPcInstaller.IsInstalled())
        {
            menu.Items.Add(VeltoMenuFactory.Item("Install Velto-Browser on PC", VeltoIconKind.Download, _palette, async (_, _) =>
            {
                var (_, msg) = VeltoPcInstaller.InstallToPc();
                await PushStateToOpenInternalTabsAsync();
                if (_activeTab != null) await ShowWebToastAsync(_activeTab, msg);
            }));
        }
        string updateLabel = _releaseInfo?.IsUpdateAvailable == true
            ? $"Install Update ({_releaseInfo.TagName}) In-App"
            : "Check for Updates In-App";
        menu.Items.Add(VeltoMenuFactory.Item(updateLabel, VeltoIconKind.Reload, _palette, async (_, _) => await OpenAndCheckUpdateModalAsync()));
        menu.Items.Add(VeltoMenuFactory.Item("Switch Desktop UI Style", VeltoIconKind.LayoutGrid, _palette, (_, _) => ShowUiLayoutQuickMenu()));
        menu.Items.Add(VeltoMenuFactory.Item("Theme Studio & Upload Wallpaper", VeltoIconKind.Palette, _palette, async (_, _) => await OpenThemeStudioAsync()));
        menu.Items.Add(VeltoMenuFactory.Item("Settings & PC Install", VeltoIconKind.Settings, _palette, async (_, _) => await OpenOrFocusInternalTabAsync("velto://settings")));
        menu.Show(_menuBtn, new Point(_menuBtn.Width - 260, _menuBtn.Height + 4));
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

        _autofillBtn.IconColor = _palette.Accent;
        _autofillBtn.PillColor = _palette.AccentSoft;
        _autofillBtn.HoverColor = _palette.HoverOverlay;

        _bookmarkBtn.HoverColor = _palette.HoverOverlay;

        VeltoThemePalette.ApplyControlPaletteRecursive(_findBar, _palette);
        VeltoThemePalette.ApplyControlPaletteRecursive(_savePasswordBar, _palette);
        VeltoThemePalette.ApplyWindowTitleBarTheme(this, _palette.IsDark);
    }

    private async void OnFormKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Control && e.Shift && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await ReopenLastClosedTabAsync(); }
        else if (e.Control && e.Shift && e.KeyCode == Keys.N) { e.SuppressKeyPress = true; Program.LaunchWindow("velto://incognito", isIncognito: true); }
        else if (e.Control && e.KeyCode == Keys.N) { e.SuppressKeyPress = true; Program.LaunchWindow("velto://start", isIncognito: false); }
        else if (e.Control && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await CreateTabAsync(IsIncognitoWindow ? "velto://incognito" : "velto://start", IsIncognitoWindow); }
        else if (e.Control && e.KeyCode == Keys.W) { e.SuppressKeyPress = true; CloseActiveTab(); }
        else if (e.Control && e.KeyCode == Keys.L) { e.SuppressKeyPress = true; _omnibox.Focus(); _omnibox.SelectAll(); }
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
        else if (e.KeyCode == Keys.F12) { e.SuppressKeyPress = true; _activeTab?.WebView.CoreWebView2?.OpenDevToolsWindow(); }
    }
}
