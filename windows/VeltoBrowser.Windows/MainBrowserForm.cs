using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Text.Json;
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
        public WebView2 WebView { get; } = new() { Dock = DockStyle.Fill, Visible = false };
        public bool IsIncognito { get; }
        public string CurrentUrl { get; set; } = "velto://start";
        public string PageTitle { get; set; } = "New Tab";
        public int TrackersBlocked { get; set; }
        public bool Initialized { get; set; }

        public BrowserTabSession(bool isIncognito)
        {
            IsIncognito = isIncognito;
            PageTitle = isIncognito ? "Incognito" : "New Tab";
        }

        public void Dispose()
        {
            WebView.Dispose();
        }
    }

    private sealed class BufferedContainerPanel : Panel
    {
        public BufferedContainerPanel()
        {
            DoubleBuffered = true;
            SetStyle(ControlStyles.OptimizedDoubleBuffer | ControlStyles.AllPaintingInWmPaint | ControlStyles.ResizeRedraw, true);
        }
    }

    private readonly BrowserSettingsData _settings;
    private readonly List<BookmarkEntry> _bookmarks;
    private readonly List<HistoryEntry> _history;
    private readonly List<DownloadRecord> _downloads;
    private readonly List<BrowserExtensionEntry> _extensions;
    private readonly List<SavedPasswordEntry> _passwords;
    private readonly List<BrowserTabSession> _tabs = new();
    private readonly Stack<ClosedTabRecord> _closedTabs = new();
    private readonly ToolTip _toolTip = new() { InitialDelay = 350, AutoPopDelay = 4000 };

    private BrowserTabSession? _activeTab;
    private CoreWebView2Environment? _sharedEnv;
    private VeltoThemePalette _palette;

    // Top chrome controls
    private readonly BufferedContainerPanel _tabStripRow = new() { Dock = DockStyle.Top, Height = 40 };
    private readonly VeltoChromeTabStrip _tabStrip = new() { Dock = DockStyle.Fill };
    private readonly FlowLayoutPanel _tabRightActions = new() { Dock = DockStyle.Right, Width = 78, Padding = new Padding(4, 5, 8, 4), WrapContents = false };
    private readonly VeltoIconButton _incognitoQuickBtn = new() { IconKind = VeltoIconKind.Incognito, Size = new Size(30, 30), IconSize = 15 };
    private readonly VeltoIconButton _themeQuickBtn = new() { IconKind = VeltoIconKind.Moon, Size = new Size(30, 30), IconSize = 15 };

    private readonly BufferedContainerPanel _toolbarRow = new() { Dock = DockStyle.Top, Height = 48, Padding = new Padding(10, 6, 10, 6) };
    private readonly BufferedContainerPanel _omniboxPill = new() { Dock = DockStyle.Fill, Margin = new Padding(6, 1, 8, 1), Padding = new Padding(10, 4, 8, 4) };
    private readonly TextBox _omnibox = new() { BorderStyle = BorderStyle.None, Dock = DockStyle.Fill, Font = new Font("Segoe UI", 10f) };

    private readonly VeltoIconButton _backBtn = new() { IconKind = VeltoIconKind.Back, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _fwdBtn = new() { IconKind = VeltoIconKind.Forward, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _reloadBtn = new() { IconKind = VeltoIconKind.Reload, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _homeBtn = new() { IconKind = VeltoIconKind.Home, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _securityBtn = new() { IconKind = VeltoIconKind.Lock, Size = new Size(24, 24), IconSize = 13 };
    private readonly VeltoIconButton _shieldBtn = new() { IconKind = VeltoIconKind.Shield, PillText = "0", Size = new Size(50, 24), IconSize = 13 };
    private readonly VeltoIconButton _autofillBtn = new() { IconKind = VeltoIconKind.Key, PillText = "Fill", Size = new Size(58, 24), IconSize = 13, Visible = false };
    private readonly VeltoIconButton _bookmarkBtn = new() { IconKind = VeltoIconKind.Star, Size = new Size(26, 26), IconSize = 14 };

    private readonly VeltoIconButton _passwordsBtn = new() { IconKind = VeltoIconKind.Key, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _downloadsBtn = new() { IconKind = VeltoIconKind.Download, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _extBtn = new() { IconKind = VeltoIconKind.Extension, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _speedTestBtn = new() { IconKind = VeltoIconKind.SpeedTest, Size = new Size(34, 34), IconSize = 15 };
    private readonly VeltoIconButton _menuBtn = new() { IconKind = VeltoIconKind.MoreDots, Size = new Size(34, 34), IconSize = 16 };

    private readonly FlowLayoutPanel _bookmarksBar = new() { Dock = DockStyle.Top, Height = 32, Padding = new Padding(10, 3, 10, 3), AutoScroll = false, WrapContents = false };
    private readonly BufferedContainerPanel _findBar = new() { Dock = DockStyle.Top, Height = 40, Visible = false, Padding = new Padding(12, 5, 12, 5) };
    private readonly BufferedContainerPanel _savePasswordBar = new() { Dock = DockStyle.Top, Height = 42, Visible = false, Padding = new Padding(12, 6, 12, 6) };
    private readonly BufferedContainerPanel _contentHost = new() { Dock = DockStyle.Fill };

    private readonly TextBox _findTxt = new() { Width = 240, PlaceholderText = "Find in page..." };
    private readonly Label _savePwPromptLbl = new() { AutoSize = true, Font = new Font("Segoe UI", 9.5f, FontStyle.Bold) };
    private readonly Button _savePwYesBtn = new() { Text = "Save Password", AutoSize = true, Tag = "primary" };
    private readonly Button _savePwNoBtn = new() { Text = "Not Now", AutoSize = true };
    private (string Url, string Domain, string User, string Pass)? _pendingPassword;

    public MainBrowserForm(string? initialUrl = null)
    {
        _settings = VeltoStorage.LoadSettings();
        _bookmarks = VeltoStorage.LoadBookmarks();
        _history = VeltoStorage.LoadHistory();
        _downloads = VeltoStorage.LoadDownloads();
        _extensions = VeltoStorage.LoadExtensions();
        _passwords = PasswordVaultManager.LoadPasswords();
        _palette = VeltoThemePalette.For(_settings.DarkMode);

        AutoScaleMode = AutoScaleMode.Dpi;
        DoubleBuffered = true;
        Font = new Font("Segoe UI", 9.5f);
        Text = "Velto-Browser Desktop";
        Size = new Size(1280, 820);
        MinimumSize = new Size(640, 480);
        StartPosition = FormStartPosition.CenterScreen;
        KeyPreview = true;

        BuildUiLayout();
        ApplyThemePalette();
        RebuildBookmarksBar();

        Resize += (_, _) => UpdateResponsiveToolbarVisibility();
        KeyDown += OnFormKeyDown;
        Shown += async (_, _) =>
        {
            VeltoThemePalette.ApplyWindowTitleBarTheme(this, _palette.IsDark);
            UpdateResponsiveToolbarVisibility();
            await CreateTabAsync(initialUrl ?? "velto://start");
        };
    }

    private void BuildUiLayout()
    {
        // 1. Tab Strip Row (Custom Chrome Tab Strip + Incognito/Theme quick buttons)
        _tabRightActions.Controls.Add(_incognitoQuickBtn);
        _tabRightActions.Controls.Add(_themeQuickBtn);
        _tabStripRow.Controls.Add(_tabStrip);
        _tabStripRow.Controls.Add(_tabRightActions);

        _toolTip.SetToolTip(_incognitoQuickBtn, "New Incognito Tab (Ctrl+Shift+N)");
        _toolTip.SetToolTip(_themeQuickBtn, "Toggle Light / Dark Theme");
        _toolTip.SetToolTip(_backBtn, "Back");
        _toolTip.SetToolTip(_fwdBtn, "Forward");
        _toolTip.SetToolTip(_reloadBtn, "Reload (F5)");
        _toolTip.SetToolTip(_homeBtn, "Start Page");
        _toolTip.SetToolTip(_shieldBtn, "Velto Shield & Privacy Settings");
        _toolTip.SetToolTip(_autofillBtn, "Autofill Saved Credentials");
        _toolTip.SetToolTip(_bookmarkBtn, "Bookmark This Page");
        _toolTip.SetToolTip(_passwordsBtn, "Password Manager");
        _toolTip.SetToolTip(_downloadsBtn, "Downloads Manager");
        _toolTip.SetToolTip(_extBtn, "Chrome & Custom Extensions");
        _toolTip.SetToolTip(_speedTestBtn, "Network Speed Test");
        _toolTip.SetToolTip(_menuBtn, "Customize and Control Velto-Browser");

        // 2. Omnibox Rounded Pill Layout
        var omniboxLayout = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 5,
            RowCount = 1,
            Margin = Padding.Empty,
            Padding = Padding.Empty,
            BackColor = Color.Transparent
        };
        omniboxLayout.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Lock
        omniboxLayout.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Shield
        omniboxLayout.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f)); // Input
        omniboxLayout.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Autofill
        omniboxLayout.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Bookmark

        var textHost = new Panel { Dock = DockStyle.Fill, Padding = new Padding(6, 5, 6, 0), BackColor = Color.Transparent };
        textHost.Controls.Add(_omnibox);

        _securityBtn.Margin = new Padding(0, 2, 4, 0);
        _shieldBtn.Margin = new Padding(0, 2, 4, 0);
        _autofillBtn.Margin = new Padding(4, 2, 4, 0);
        _bookmarkBtn.Margin = new Padding(2, 1, 0, 0);

        omniboxLayout.Controls.Add(_securityBtn, 0, 0);
        omniboxLayout.Controls.Add(_shieldBtn, 1, 0);
        omniboxLayout.Controls.Add(textHost, 2, 0);
        omniboxLayout.Controls.Add(_autofillBtn, 3, 0);
        omniboxLayout.Controls.Add(_bookmarkBtn, 4, 0);
        _omniboxPill.Controls.Add(omniboxLayout);

        _omniboxPill.Paint += (_, e) =>
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            var r = new RectangleF(0.5f, 0.5f, _omniboxPill.Width - 2f, _omniboxPill.Height - 2f);
            using var path = VeltoGeometry.RoundedRect(r, r.Height / 2f);
            bool focused = _omnibox.Focused;
            using var bgBrush = new SolidBrush(focused ? _palette.OmniboxFocusBg : _palette.OmniboxBg);
            using var borderPen = new Pen(focused ? _palette.Accent : _palette.Border, focused ? 1.5f : 1f);
            e.Graphics.FillPath(bgBrush, path);
            e.Graphics.DrawPath(borderPen, path);
        };
        _omnibox.GotFocus += (_, _) =>
        {
            _omnibox.BackColor = _palette.OmniboxFocusBg;
            _omniboxPill.Invalidate();
            _omnibox.SelectAll();
        };
        _omnibox.LostFocus += (_, _) =>
        {
            _omnibox.BackColor = _palette.OmniboxBg;
            _omniboxPill.Invalidate();
        };

        // 3. Main Toolbar Row
        var navRow = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 10,
            RowCount = 1,
            Margin = Padding.Empty,
            BackColor = Color.Transparent
        };
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Back
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Forward
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Reload
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Home
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f)); // Omnibox
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Passwords
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Downloads
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Extensions
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Speed Test
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // Menu

        navRow.Controls.Add(_backBtn, 0, 0);
        navRow.Controls.Add(_fwdBtn, 1, 0);
        navRow.Controls.Add(_reloadBtn, 2, 0);
        navRow.Controls.Add(_homeBtn, 3, 0);
        navRow.Controls.Add(_omniboxPill, 4, 0);
        navRow.Controls.Add(_passwordsBtn, 5, 0);
        navRow.Controls.Add(_downloadsBtn, 6, 0);
        navRow.Controls.Add(_extBtn, 7, 0);
        navRow.Controls.Add(_speedTestBtn, 8, 0);
        navRow.Controls.Add(_menuBtn, 9, 0);
        _toolbarRow.Controls.Add(navRow);

        _toolbarRow.Paint += (_, e) =>
        {
            using var p = new Pen(_palette.Border, 1f);
            e.Graphics.DrawLine(p, 0, _toolbarRow.Height - 1, _toolbarRow.Width, _toolbarRow.Height - 1);
        };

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

        // 6. Dock Stacking Order
        Controls.Add(_contentHost);
        Controls.Add(_savePasswordBar);
        Controls.Add(_findBar);
        Controls.Add(_bookmarksBar);
        Controls.Add(_toolbarRow);
        Controls.Add(_tabStripRow);

        // 7. Wire Actions
        _tabStrip.TabSelected += SelectTab;
        _tabStrip.TabCloseRequested += CloseTabById;
        _tabStrip.NewTabRequested += async () => await CreateTabAsync("velto://start");
        _incognitoQuickBtn.Click += async (_, _) => await CreateTabAsync("velto://incognito", incognito: true);
        _themeQuickBtn.Click += (_, _) =>
        {
            _settings.DarkMode = !_settings.DarkMode;
            VeltoStorage.SaveSettings(_settings);
            ApplyThemePalette();
            RebuildBookmarksBar();
            if (_activeTab != null && _activeTab.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
            {
                _activeTab.WebView.NavigateToString(BuildStartPageHtml(_activeTab.IsIncognito));
            }
        };

        _backBtn.Click += (_, _) =>
        {
            if (_activeTab?.WebView.CoreWebView2?.CanGoBack == true) _activeTab.WebView.CoreWebView2.GoBack();
        };
        _fwdBtn.Click += (_, _) =>
        {
            if (_activeTab?.WebView.CoreWebView2?.CanGoForward == true) _activeTab.WebView.CoreWebView2.GoForward();
        };
        _reloadBtn.Click += (_, _) => _activeTab?.WebView.Reload();
        _homeBtn.Click += async (_, _) =>
        {
            if (_activeTab != null) await NavigateTabAsync(_activeTab, "velto://start");
        };
        _shieldBtn.Click += (_, _) => OpenSettingsDialog();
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
        _passwordsBtn.Click += (_, _) => OpenPasswordsDialog();
        _downloadsBtn.Click += (_, _) => OpenDownloadsDialog();
        _extBtn.Click += (_, _) => OpenExtensionsDialog();
        _speedTestBtn.Click += (_, _) => OpenSpeedTestDialog();
        _menuBtn.Click += (_, _) => ShowMainMenu();
    }

    private void UpdateResponsiveToolbarVisibility()
    {
        bool wide = Width >= 880;
        _passwordsBtn.Visible = wide;
        _extBtn.Visible = wide;
        _speedTestBtn.Visible = Width >= 980;
    }

    private void RefreshTabStrip()
    {
        var visuals = _tabs.Select(t => new VeltoTabVisual
        {
            TabId = t.TabId,
            Title = string.IsNullOrWhiteSpace(t.PageTitle) ? "New Tab" : t.PageTitle,
            IsIncognito = t.IsIncognito
        });
        _tabStrip.SetTabs(visuals, _activeTab?.TabId);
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
        ApplyThemePalette();
        RefreshTabStrip();
        SyncToolbarFromActiveTab();
    }

    private async Task EnsureEnvironmentAsync()
    {
        if (_sharedEnv != null) return;
        string userDataFolder = Path.Combine(VeltoStorage.AppDataDirectory, "WebView2Profile");
        var envOpts = new CoreWebView2EnvironmentOptions();
        if (!string.IsNullOrWhiteSpace(_settings.CustomProxyAddress))
        {
            envOpts.AdditionalBrowserArguments = $"--proxy-server={_settings.CustomProxyAddress}";
        }
        _sharedEnv = await CoreWebView2Environment.CreateAsync(null, userDataFolder, envOpts);
    }

    private async Task CreateTabAsync(string initialUrl, bool incognito = false)
    {
        await EnsureEnvironmentAsync();
        var tab = new BrowserTabSession(incognito);
        _tabs.Add(tab);
        _contentHost.Controls.Add(tab.WebView);
        SelectTab(tab.TabId);

        var ctrlOpts = _sharedEnv!.CreateCoreWebView2ControllerOptions();
        ctrlOpts.IsInPrivateModeEnabled = incognito;
        await tab.WebView.EnsureCoreWebView2Async(_sharedEnv, ctrlOpts);
        tab.Initialized = true;

        var core = tab.WebView.CoreWebView2;
        core.Settings.AreDevToolsEnabled = true;
        core.Settings.IsStatusBarEnabled = true;
        tab.WebView.ZoomFactor = _settings.ZoomPercent / 100.0;

        core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);
        core.WebResourceRequested += (_, e) =>
        {
            if (ExtensionsEngine.ShouldBlockRequest(e.Request.Uri, _settings.AdBlockerEnabled, _settings.YouTubeAdBlockEnabled))
            {
                e.Response = core.Environment.CreateWebResourceResponse(Stream.Null, 200, "OK", "Content-Type: text/plain");
                tab.TrackersBlocked++;
                if (ReferenceEquals(_activeTab, tab))
                {
                    BeginInvoke(() =>
                    {
                        _shieldBtn.PillText = tab.TrackersBlocked.ToString();
                        _shieldBtn.Invalidate();
                    });
                }
            }
        };

        core.NewWindowRequested += async (_, e) =>
        {
            e.Handled = true;
            await CreateTabAsync(e.Uri, incognito);
        };

        core.DownloadStarting += (_, e) =>
        {
            string url = e.DownloadOperation.Uri;
            if (url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                url.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
            {
                e.Cancel = true;
                string fileName = Path.GetFileName(e.ResultFilePath);
                if (string.IsNullOrWhiteSpace(fileName)) fileName = "velto_download.bin";
                var rec = new DownloadRecord
                {
                    FileName = fileName,
                    Url = url,
                    LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, fileName)
                };
                DownloadsManagerDialog.StartOrResumeDownload(rec, _downloads);
                BeginInvoke(() => SyncToolbarFromActiveTab());
            }
        };

        core.NavigationStarting += (_, e) =>
        {
            if (e.Uri.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                tab.CurrentUrl = e.Uri;
                if (ReferenceEquals(_activeTab, tab)) _omnibox.Text = e.Uri;
            }
        };

        core.NavigationCompleted += async (_, _) =>
        {
            string realUrl = core.Source ?? tab.CurrentUrl;
            if (!realUrl.StartsWith("data:", StringComparison.OrdinalIgnoreCase))
            {
                tab.CurrentUrl = realUrl;
            }
            tab.PageTitle = string.IsNullOrWhiteSpace(core.DocumentTitle) ? tab.CurrentUrl : core.DocumentTitle;

            if (!tab.IsIncognito && tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                RecordHistory(tab.PageTitle, tab.CurrentUrl);
            }

            if (!tab.IsIncognito && tab.CurrentUrl.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                await core.ExecuteScriptAsync(PasswordVaultManager.PasswordCaptureScript);
            }

            foreach (string script in ExtensionsEngine.BuildInjectionScripts(tab.CurrentUrl, _extensions))
            {
                await core.ExecuteScriptAsync(script);
            }
            RefreshTabStrip();
            SyncToolbarFromActiveTab();
        };

        core.WebMessageReceived += async (_, e) =>
        {
            try
            {
                string raw = e.TryGetWebMessageAsString();
                using var doc = JsonDocument.Parse(raw);
                string type = doc.RootElement.TryGetProperty("type", out var tEl) ? tEl.GetString() ?? "" : "";
                if (type == "velto_pw_capture" && !tab.IsIncognito)
                {
                    string user = doc.RootElement.GetProperty("username").GetString() ?? "";
                    string pass = doc.RootElement.GetProperty("password").GetString() ?? "";
                    string url = doc.RootElement.GetProperty("url").GetString() ?? tab.CurrentUrl;
                    HandleCapturedLogin(url, user, pass);
                }
                else if (type == "velto_search")
                {
                    string q = doc.RootElement.GetProperty("query").GetString() ?? "";
                    string resolved = VeltoStorage.ResolveOmniboxInput(q, _settings.SearchEngine, _settings.HttpsOnlyEnabled);
                    await NavigateTabAsync(tab, resolved);
                }
                else if (type == "velto_nav")
                {
                    string target = doc.RootElement.GetProperty("url").GetString() ?? "";
                    await NavigateTabAsync(tab, target);
                }
            }
            catch { }
        };

        await NavigateTabAsync(tab, initialUrl);
    }

    private async Task NavigateTabAsync(BrowserTabSession tab, string url)
    {
        if (url.Equals("velto://passwords", StringComparison.OrdinalIgnoreCase))
        {
            OpenPasswordsDialog();
            return;
        }
        if (url.Equals("velto://extensions", StringComparison.OrdinalIgnoreCase))
        {
            OpenExtensionsDialog();
            return;
        }
        if (url.Equals("velto://downloads", StringComparison.OrdinalIgnoreCase))
        {
            OpenDownloadsDialog();
            return;
        }
        if (url.Equals("velto://speedtest", StringComparison.OrdinalIgnoreCase))
        {
            OpenSpeedTestDialog();
            return;
        }
        if (url.Equals("velto://history", StringComparison.OrdinalIgnoreCase))
        {
            ShowHistoryDialog();
            return;
        }
        if (url.Equals("velto://settings", StringComparison.OrdinalIgnoreCase))
        {
            OpenSettingsDialog();
            return;
        }

        tab.CurrentUrl = url;
        if (url.Equals("velto://start", StringComparison.OrdinalIgnoreCase) ||
            url.Equals("velto://incognito", StringComparison.OrdinalIgnoreCase))
        {
            tab.PageTitle = tab.IsIncognito ? "Private Incognito" : "Start Page";
            tab.WebView.NavigateToString(BuildStartPageHtml(tab.IsIncognito));
        }
        else
        {
            tab.WebView.CoreWebView2?.Navigate(url);
        }
        RefreshTabStrip();
        SyncToolbarFromActiveTab();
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
            _activeTab = null;
            RefreshTabStrip();
            _ = CreateTabAsync("velto://start");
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
            MessageBox.Show(this, "No recently closed tabs available.", "Velto-Browser", MessageBoxButtons.OK, MessageBoxIcon.Information);
            return;
        }
        var rec = _closedTabs.Pop();
        await CreateTabAsync(rec.Url, rec.IsIncognito);
    }

    private void SyncToolbarFromActiveTab()
    {
        var t = _activeTab;
        if (t == null) return;
        if (!_omnibox.Focused) _omnibox.Text = t.CurrentUrl;

        _securityBtn.IconKind = t.IsIncognito ? VeltoIconKind.Incognito : VeltoIconKind.Lock;
        _securityBtn.IconColor = t.IsIncognito ? _palette.Accent : _palette.Emerald;
        _securityBtn.Invalidate();

        _shieldBtn.PillText = t.TrackersBlocked.ToString();
        _shieldBtn.Width = Math.Max(46, 32 + _shieldBtn.PillText.Length * 7);
        _shieldBtn.Invalidate();

        _backBtn.Enabled = t.WebView.CoreWebView2?.CanGoBack == true;
        _fwdBtn.Enabled = t.WebView.CoreWebView2?.CanGoForward == true;

        bool isBm = _bookmarks.Any(b => b.Url.Equals(t.CurrentUrl, StringComparison.OrdinalIgnoreCase));
        _bookmarkBtn.IconKind = isBm ? VeltoIconKind.StarFilled : VeltoIconKind.Star;
        _bookmarkBtn.IconColor = isBm ? _palette.Amber : _palette.TextMuted;
        _bookmarkBtn.Invalidate();

        var matching = PasswordVaultManager.FindMatchingCredentials(_passwords, t.CurrentUrl);
        _autofillBtn.Visible = !t.IsIncognito && matching.Count > 0;
        _autofillBtn.PillText = matching.Count > 1 ? $"Fill ({matching.Count})" : "Fill";
        _autofillBtn.Width = matching.Count > 1 ? 74 : 56;
        _autofillBtn.Invalidate();

        bool hasActiveDl = _downloads.Any(d => d.Status == "Downloading");
        _downloadsBtn.BadgeDotColor = hasActiveDl ? _palette.Accent : null;
        _downloadsBtn.Invalidate();
    }

    private void HandleCapturedLogin(string url, string username, string password)
    {
        if (string.IsNullOrEmpty(password)) return;
        string domain = PasswordVaultManager.NormalizeDomain(url);
        if (string.IsNullOrEmpty(domain)) return;
        bool exists = _passwords.Any(p =>
            PasswordVaultManager.NormalizeDomain(p.SiteUrl) == domain &&
            p.Username.Equals(username, StringComparison.OrdinalIgnoreCase) &&
            p.Password == password);
        if (exists) return;

        _pendingPassword = (url, domain, username, password);
        _savePwPromptLbl.Text = $"Save login for {domain} ({username}) to encrypted vault?";
        _savePasswordBar.Visible = true;
    }

    private void ConfirmSavePendingPassword()
    {
        if (_pendingPassword == null) return;
        var p = _pendingPassword.Value;
        var existing = _passwords.FirstOrDefault(x =>
            PasswordVaultManager.NormalizeDomain(x.SiteUrl) == p.Domain &&
            x.Username.Equals(p.User, StringComparison.OrdinalIgnoreCase));
        if (existing != null)
        {
            existing.Password = p.Pass;
            existing.UpdatedAt = DateTime.Now.ToString("MMM d, yyyy");
        }
        else
        {
            _passwords.Insert(0, new SavedPasswordEntry
            {
                SiteName = char.ToUpper(p.Domain[0]) + p.Domain[1..],
                SiteUrl = p.Url,
                Username = p.User,
                Password = p.Pass
            });
        }
        PasswordVaultManager.SavePasswords(_passwords);
        _pendingPassword = null;
        _savePasswordBar.Visible = false;
        SyncToolbarFromActiveTab();
    }

    private void ShowAutofillPopup()
    {
        var t = _activeTab;
        if (t == null) return;
        var matches = PasswordVaultManager.FindMatchingCredentials(_passwords, t.CurrentUrl);
        if (matches.Count == 0) return;

        if (matches.Count == 1)
        {
            var m = matches[0];
            _ = t.WebView.CoreWebView2?.ExecuteScriptAsync(PasswordVaultManager.BuildAutofillScript(m.Username, m.Password));
            return;
        }

        var menu = new ContextMenuStrip();
        foreach (var entry in matches)
        {
            var captured = entry;
            menu.Items.Add($"{captured.Username} ({captured.SiteName})", null, (_, _) =>
                _ = t.WebView.CoreWebView2?.ExecuteScriptAsync(PasswordVaultManager.BuildAutofillScript(captured.Username, captured.Password)));
        }
        menu.Show(_autofillBtn, new Point(0, _autofillBtn.Height));
    }

    private void ToggleActiveBookmark()
    {
        var t = _activeTab;
        if (t == null) return;
        var existing = _bookmarks.FirstOrDefault(b => b.Url.Equals(t.CurrentUrl, StringComparison.OrdinalIgnoreCase));
        if (existing != null) _bookmarks.Remove(existing);
        else _bookmarks.Insert(0, new BookmarkEntry { Title = string.IsNullOrWhiteSpace(t.PageTitle) ? t.CurrentUrl : t.PageTitle, Url = t.CurrentUrl });
        VeltoStorage.SaveBookmarks(_bookmarks);
        RebuildBookmarksBar();
        SyncToolbarFromActiveTab();
    }

    private void RebuildBookmarksBar()
    {
        _bookmarksBar.Visible = _settings.ShowBookmarksBar && _bookmarks.Count > 0;
        _bookmarksBar.Controls.Clear();
        foreach (var bm in _bookmarks.Take(12))
        {
            var captured = bm;
            var btn = new Button
            {
                Text = captured.Title.Length > 20 ? captured.Title[..20] + "…" : captured.Title,
                AutoSize = true,
                FlatStyle = FlatStyle.Flat,
                Height = 24,
                Font = new Font("Segoe UI", 8.5f),
                BackColor = _palette.ToolbarBg,
                ForeColor = _palette.TextMuted,
                Cursor = Cursors.Hand,
                Margin = new Padding(0, 0, 6, 0),
                Padding = new Padding(8, 0, 8, 0)
            };
            btn.FlatAppearance.BorderColor = _palette.Border;
            btn.FlatAppearance.BorderSize = 1;
            btn.FlatAppearance.MouseOverBackColor = _palette.HoverOverlay;
            btn.Click += async (_, _) =>
            {
                if (_activeTab != null) await NavigateTabAsync(_activeTab, captured.Url);
            };
            _bookmarksBar.Controls.Add(btn);
        }
    }

    private void RecordHistory(string title, string url)
    {
        _history.Insert(0, new HistoryEntry { Title = title, Url = url });
        if (_history.Count > 300) _history.RemoveRange(300, _history.Count - 300);
        VeltoStorage.SaveHistory(_history);
    }

    private async Task FindInActiveTabAsync(string query, bool forward)
    {
        var core = _activeTab?.WebView.CoreWebView2;
        if (core == null || string.IsNullOrEmpty(query)) return;
        await core.ExecuteScriptAsync($"window.find({JsonSerializer.Serialize(query)}, false, {(forward ? "false" : "true")}, true);");
    }

    private void OpenPasswordsDialog()
    {
        using var dlg = new PasswordManagerDialog(_passwords, _palette);
        dlg.ShowDialog(this);
        SyncToolbarFromActiveTab();
    }

    private void OpenExtensionsDialog()
    {
        using var dlg = new ExtensionsManagerDialog(_extensions, _palette, async url => await CreateTabAsync(url));
        dlg.ShowDialog(this);
    }

    private void OpenDownloadsDialog()
    {
        using var dlg = new DownloadsManagerDialog(_downloads, _palette);
        dlg.ShowDialog(this);
        SyncToolbarFromActiveTab();
    }

    private void OpenSpeedTestDialog()
    {
        using var dlg = new SpeedTestDialog(_palette);
        dlg.ShowDialog(this);
    }

    private void OpenSettingsDialog()
    {
        using var dlg = new SettingsAndUpdaterDialog(_settings, _palette, () =>
        {
            ApplyThemePalette();
            RebuildBookmarksBar();
        });
        dlg.ShowDialog(this);
    }

    private void ShowMainMenu()
    {
        var menu = new ContextMenuStrip();
        menu.Items.Add("New Tab (Ctrl+T)", null, async (_, _) => await CreateTabAsync("velto://start"));
        menu.Items.Add("New Incognito Tab (Ctrl+Shift+N)", null, async (_, _) => await CreateTabAsync("velto://incognito", true));
        if (_closedTabs.Count > 0)
        {
            menu.Items.Add("Reopen Closed Tab (Ctrl+Shift+T)", null, async (_, _) => await ReopenLastClosedTabAsync());
        }
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Password Manager", null, (_, _) => OpenPasswordsDialog());
        menu.Items.Add("Extensions (Chrome & Custom JS/CSS)", null, (_, _) => OpenExtensionsDialog());
        menu.Items.Add("Downloads Manager", null, (_, _) => OpenDownloadsDialog());
        menu.Items.Add("Browsing History", null, (_, _) => ShowHistoryDialog());
        menu.Items.Add("Network Speed Test", null, (_, _) => OpenSpeedTestDialog());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Find in Page (Ctrl+F)", null, (_, _) => { _findBar.Visible = true; _findTxt.Focus(); });
        menu.Items.Add("Print / Save as PDF (Ctrl+P)", null, (_, _) => _activeTab?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser));
        menu.Items.Add($"Zoom In (+10% · {_settings.ZoomPercent}%)", null, (_, _) => AdjustZoom(10));
        menu.Items.Add("Zoom Out (-10%)", null, (_, _) => AdjustZoom(-10));
        menu.Items.Add("Reset Zoom (100%)", null, (_, _) => { _settings.ZoomPercent = 100; ApplyZoomAll(); });
        menu.Items.Add("Developer Tools (F12)", null, (_, _) => _activeTab?.WebView.CoreWebView2?.OpenDevToolsWindow());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Settings, Proxy & Check Updates", null, (_, _) => OpenSettingsDialog());
        menu.Show(_menuBtn, new Point(_menuBtn.Width - 220, _menuBtn.Height));
    }

    private void ShowHistoryDialog()
    {
        using var dlg = new Form
        {
            Text = "Browsing History",
            Size = new Size(760, 480),
            MinimumSize = new Size(560, 360),
            StartPosition = FormStartPosition.CenterParent,
            Padding = new Padding(12)
        };
        var searchTxt = new TextBox { Dock = DockStyle.Top, PlaceholderText = "Search browsing history..." };
        var lv = new ListView { View = View.Details, FullRowSelect = true, GridLines = false, Dock = DockStyle.Fill };
        lv.Columns.Add("Title", 240);
        lv.Columns.Add("URL", 320);
        lv.Columns.Add("Visited", 140);
        VeltoThemePalette.BindProportionalColumns(lv, 0.34, 0.46, 0.20);

        void Populate()
        {
            string q = searchTxt.Text.Trim();
            lv.BeginUpdate();
            lv.Items.Clear();
            foreach (var h in _history.Where(x =>
                string.IsNullOrEmpty(q) ||
                x.Title.Contains(q, StringComparison.OrdinalIgnoreCase) ||
                x.Url.Contains(q, StringComparison.OrdinalIgnoreCase)))
            {
                var item = new ListViewItem(h.Title) { Tag = h.Url };
                item.SubItems.Add(h.Url);
                item.SubItems.Add(h.VisitedAt);
                lv.Items.Add(item);
            }
            lv.EndUpdate();
        }

        var bottomRow = new FlowLayoutPanel
        {
            Dock = DockStyle.Bottom,
            Height = 44,
            FlowDirection = FlowDirection.RightToLeft,
            Padding = new Padding(0, 8, 0, 0)
        };
        var clearBtn = new Button { Text = "Clear All History", AutoSize = true, Height = 32, Tag = "danger" };
        var openBtn = new Button { Text = "Open Selected", AutoSize = true, Height = 32, Tag = "primary" };
        bottomRow.Controls.AddRange(new Control[] { clearBtn, openBtn });

        searchTxt.TextChanged += (_, _) => Populate();
        clearBtn.Click += (_, _) => { _history.Clear(); VeltoStorage.SaveHistory(_history); Populate(); };
        openBtn.Click += async (_, _) =>
        {
            if (lv.SelectedItems.Count > 0 && lv.SelectedItems[0].Tag is string url)
            {
                await CreateTabAsync(url);
                dlg.Close();
            }
        };
        lv.DoubleClick += async (_, _) =>
        {
            if (lv.SelectedItems.Count > 0 && lv.SelectedItems[0].Tag is string url)
            {
                await CreateTabAsync(url);
                dlg.Close();
            }
        };

        var listWrap = new Panel { Dock = DockStyle.Fill, Padding = new Padding(0, 10, 0, 4) };
        listWrap.Controls.Add(lv);
        dlg.Controls.Add(listWrap);
        dlg.Controls.Add(searchTxt);
        dlg.Controls.Add(bottomRow);
        VeltoThemePalette.StyleDialog(dlg, _palette);
        Populate();
        dlg.ShowDialog(this);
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
        bool incognito = _activeTab?.IsIncognito == true;
        _palette = VeltoThemePalette.For(_settings.DarkMode, incognito);

        BackColor = _palette.WindowBg;
        ForeColor = _palette.TextPrimary;
        _tabStripRow.BackColor = _palette.TabStripBg;
        _tabStrip.Palette = _palette;
        _tabStrip.Invalidate();

        _toolbarRow.BackColor = _palette.ToolbarBg;
        _toolbarRow.Invalidate();
        _bookmarksBar.BackColor = _palette.ToolbarBg;
        _findBar.BackColor = _palette.CardBg;
        _savePasswordBar.BackColor = _palette.AccentSoft;
        _savePwPromptLbl.ForeColor = _palette.TextPrimary;
        _contentHost.BackColor = _palette.WindowBg;

        _omnibox.BackColor = _omnibox.Focused ? _palette.OmniboxFocusBg : _palette.OmniboxBg;
        _omnibox.ForeColor = _palette.TextPrimary;
        _omniboxPill.Invalidate();

        _themeQuickBtn.IconKind = _settings.DarkMode ? VeltoIconKind.Sun : VeltoIconKind.Moon;
        _themeQuickBtn.IconColor = _palette.TextPrimary;
        _themeQuickBtn.HoverColor = _palette.HoverOverlay;
        _incognitoQuickBtn.IconColor = incognito ? _palette.Accent : _palette.TextPrimary;
        _incognitoQuickBtn.HoverColor = _palette.HoverOverlay;

        foreach (var btn in new[] { _backBtn, _fwdBtn, _reloadBtn, _homeBtn, _passwordsBtn, _downloadsBtn, _extBtn, _speedTestBtn, _menuBtn })
        {
            btn.IconColor = _palette.TextPrimary;
            btn.HoverColor = _palette.HoverOverlay;
            btn.DisabledColor = _palette.TextMuted;
            btn.Invalidate();
        }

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
        else if (e.Control && e.Shift && e.KeyCode == Keys.N) { e.SuppressKeyPress = true; await CreateTabAsync("velto://incognito", true); }
        else if (e.Control && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await CreateTabAsync("velto://start"); }
        else if (e.Control && e.KeyCode == Keys.W) { e.SuppressKeyPress = true; CloseActiveTab(); }
        else if (e.Control && e.KeyCode == Keys.L) { e.SuppressKeyPress = true; _omnibox.Focus(); _omnibox.SelectAll(); }
        else if (e.Control && e.KeyCode == Keys.F) { e.SuppressKeyPress = true; _findBar.Visible = true; _findTxt.Focus(); }
        else if (e.Control && e.KeyCode == Keys.P) { e.SuppressKeyPress = true; _activeTab?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser); }
        else if (e.KeyCode == Keys.F5 || (e.Control && e.KeyCode == Keys.R)) { e.SuppressKeyPress = true; _activeTab?.WebView.Reload(); }
        else if (e.KeyCode == Keys.F12) { e.SuppressKeyPress = true; _activeTab?.WebView.CoreWebView2?.OpenDevToolsWindow(); }
    }

    private string BuildStartPageHtml(bool incognito)
    {
        bool dark = _settings.DarkMode || incognito;
        string bg = incognito ? "#13111e" : (dark ? "#0f172a" : "#f8fafc");
        string cardBg = incognito ? "#241f38" : (dark ? "#1e293b" : "#ffffff");
        string border = incognito ? "rgba(168,85,247,.28)" : "rgba(148,163,184,.22)";
        string textColor = dark ? "#f1f5f9" : "#0f172a";
        string subColor = dark ? "#94a3b8" : "#64748b";
        string tiles = string.Join("", _bookmarks.Take(10).Select(b =>
        {
            string letter = string.IsNullOrWhiteSpace(b.Title) ? "V" : b.Title[..1].ToUpperInvariant();
            return $"<a class='tile' href='{System.Net.WebUtility.HtmlEncode(b.Url)}'><div class='badge'>{System.Net.WebUtility.HtmlEncode(letter)}</div><div class='label'>{System.Net.WebUtility.HtmlEncode(b.Title)}</div></a>";
        }));

        return $@"<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><style>
            * {{ box-sizing:border-box; }}
            body {{ margin:0; padding:32px 24px; font-family:'Segoe UI',system-ui,sans-serif; background:{bg}; color:{textColor}; display:flex; flex-direction:column; align-items:center; justify-content:center; min-height:100vh; }}
            .hero {{ display:flex; align-items:center; gap:12px; margin-bottom:8px; }}
            .logo {{ font-size:clamp(30px, 4vw, 44px); font-weight:800; background:linear-gradient(135deg,#2563eb,#06b6d4); -webkit-background-clip:text; -webkit-text-fill-color:transparent; }}
            .sub {{ color:{subColor}; font-size:14px; margin-bottom:26px; text-align:center; }}
            form {{ display:flex; width:min(680px, 92vw); background:{cardBg}; border-radius:28px; padding:6px 8px 6px 18px; box-shadow:0 8px 28px rgba(0,0,0,.14); border:1px solid {border}; }}
            input {{ flex:1; border:none; outline:none; background:transparent; color:{textColor}; font-size:15px; padding:10px 6px; }}
            button.go {{ border:none; background:linear-gradient(135deg,#2563eb,#0284c7); color:#fff; border-radius:22px; padding:10px 24px; font-weight:600; cursor:pointer; font-size:14px; }}
            .tools {{ display:grid; grid-template-columns:repeat(auto-fit, minmax(140px, 1fr)); gap:12px; width:min(680px, 92vw); margin-top:24px; }}
            .tool-btn {{ border:1px solid {border}; background:{cardBg}; color:{textColor}; border-radius:14px; padding:12px 14px; display:flex; align-items:center; gap:10px; cursor:pointer; font-weight:600; font-size:13px; transition:transform .12s; }}
            .tool-btn:hover {{ transform:translateY(-2px); border-color:#3b82f6; }}
            .grid {{ display:grid; grid-template-columns:repeat(auto-fill, minmax(126px, 1fr)); gap:12px; width:min(680px, 92vw); margin-top:24px; }}
            .tile {{ text-decoration:none; color:{textColor}; background:{cardBg}; border:1px solid {border}; border-radius:16px; padding:16px 10px; text-align:center; display:flex; flex-direction:column; align-items:center; transition:transform .12s; }}
            .tile:hover {{ transform:translateY(-2px); border-color:#3b82f6; }}
            .badge {{ width:40px; height:40px; border-radius:12px; background:linear-gradient(135deg,rgba(37,99,235,.18),rgba(6,182,212,.18)); color:#3b82f6; font-weight:800; font-size:17px; display:flex; align-items:center; justify-content:center; margin-bottom:9px; }}
            .label {{ font-size:13px; font-weight:600; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; max-width:100%; }}
        </style></head><body>
            <div class='hero'>
                <svg width='38' height='38' viewBox='0 0 24 24' fill='none' stroke='#2563eb' stroke-width='2.1' stroke-linecap='round' stroke-linejoin='round'><circle cx='12' cy='12' r='10'/><polygon points='16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76' fill='rgba(37,99,235,0.22)'/></svg>
                <div class='logo'>{(incognito ? "Velto Incognito" : "Velto-Browser")}</div>
            </div>
            <div class='sub'>{(incognito ? "Private Chromium Tab · History & password capture paused" : $"Desktop Chromium · {_extensions.Count(e => e.Enabled)} Extensions Active · {_passwords.Count} Saved Logins")}</div>
            <form onsubmit=""event.preventDefault(); window.chrome.webview.postMessage(JSON.stringify({{type:'velto_search', query:document.getElementById('q').value}}));"">
                <input id='q' placeholder='Search {_settings.SearchEngine} or enter website URL...' autofocus />
                <button class='go' type='submit'>Search</button>
            </form>
            <div class='tools'>
                <button class='tool-btn' onclick=""window.chrome.webview.postMessage(JSON.stringify({{type:'velto_nav',url:'velto://passwords'}}))"">
                    <svg width='18' height='18' viewBox='0 0 24 24' fill='none' stroke='#3b82f6' stroke-width='2'><circle cx='7.5' cy='15.5' r='5.5'/><path d='m21 2-9.6 9.6'/><path d='m15.5 7.5 3 3L22 7l-3-3'/></svg>
                    <span>Passwords</span>
                </button>
                <button class='tool-btn' onclick=""window.chrome.webview.postMessage(JSON.stringify({{type:'velto_nav',url:'velto://extensions'}}))"">
                    <svg width='18' height='18' viewBox='0 0 24 24' fill='none' stroke='#10b981' stroke-width='2'><path d='M19.439 7.85c-.049.322.059.648.289.878l1.568 1.568c.47.47.706 1.087.706 1.704s-.235 1.233-.706 1.704l-1.611 1.611a.98.98 0 0 1-.837.276c-.47-.07-.802-.48-.968-.925a2.501 2.501 0 1 0-3.214 3.214c.446.166.855.497.925.968a.979.979 0 0 1-.276.837l-1.61 1.61a2.404 2.404 0 0 1-1.705.707 2.402 2.402 0 0 1-1.704-.706l-1.568-1.568a1.026 1.026 0 0 0-.877-.29c-.493.074-.84.504-1.02.968a2.5 2.5 0 1 1-3.237-3.237c.464-.18.894-.527.967-1.02a1.026 1.026 0 0 0-.289-.877l-1.568-1.568A2.402 2.402 0 0 1 1.998 12c0-.617.236-1.234.706-1.704L4.23 8.77c.24-.24.581-.353.917-.303.515.077.877.528 1.073 1.01a2.5 2.5 0 1 0 3.259-3.259c-.482-.196-.933-.558-1.01-1.073-.05-.336.062-.676.303-.917l1.525-1.525A2.402 2.402 0 0 1 12 2c.617 0 1.234.236 1.704.706l1.568 1.568c.23.23.556.338.877.29.493-.074.84-.504 1.02-.968a2.5 2.5 0 1 1 3.237 3.237c-.464.18-.894.527-.967 1.02Z'/></svg>
                    <span>Extensions</span>
                </button>
                <button class='tool-btn' onclick=""window.chrome.webview.postMessage(JSON.stringify({{type:'velto_nav',url:'velto://downloads'}}))"">
                    <svg width='18' height='18' viewBox='0 0 24 24' fill='none' stroke='#f59e0b' stroke-width='2'><path d='M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4'/><polyline points='7 10 12 15 17 10'/><line x1='12' y1='15' x2='12' y2='3'/></svg>
                    <span>Downloads</span>
                </button>
                <button class='tool-btn' onclick=""window.chrome.webview.postMessage(JSON.stringify({{type:'velto_nav',url:'velto://speedtest'}}))"">
                    <svg width='18' height='18' viewBox='0 0 24 24' fill='none' stroke='#06b6d4' stroke-width='2'><path d='m12 14 4-4'/><path d='M3.34 19a10 10 0 1 1 17.32 0'/></svg>
                    <span>Speed Test</span>
                </button>
            </div>
            <div class='grid'>{tiles}</div>
        </body></html>";
    }
}
