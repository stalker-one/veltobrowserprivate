using System;
using System.Collections.Generic;
using System.Drawing;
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
    private sealed class BrowserTabPage : TabPage
    {
        public string TabId { get; } = "tab_" + Guid.NewGuid().ToString("N")[..8];
        public WebView2 WebView { get; } = new() { Dock = DockStyle.Fill };
        public bool IsIncognito { get; }
        public string CurrentUrl { get; set; } = "velto://start";
        public string PageTitle { get; set; } = "New Tab";
        public int TrackersBlocked { get; set; } = 0;
        public bool Initialized { get; set; } = false;

        public BrowserTabPage(bool isIncognito)
        {
            IsIncognito = isIncognito;
            Text = isIncognito ? "🕵 Incognito" : "New Tab";
            Controls.Add(WebView);
        }
    }

    private readonly BrowserSettingsData _settings;
    private readonly List<BookmarkEntry> _bookmarks;
    private readonly List<HistoryEntry> _history;
    private readonly List<DownloadRecord> _downloads;
    private readonly List<BrowserExtensionEntry> _extensions;
    private readonly List<SavedPasswordEntry> _passwords;
    private readonly Stack<ClosedTabRecord> _closedTabs = new();

    private CoreWebView2Environment? _sharedEnv;
    private readonly TabControl _tabControl = new() { Dock = DockStyle.Fill };

    private readonly Panel _topToolbar = new() { Dock = DockStyle.Top, Height = 46, Padding = new Padding(8, 6, 8, 6) };
    private readonly FlowLayoutPanel _bookmarksBar = new() { Dock = DockStyle.Top, Height = 30, Padding = new Padding(8, 2, 8, 2), AutoScroll = false };
    private readonly Panel _findBar = new() { Dock = DockStyle.Top, Height = 38, Visible = false, Padding = new Padding(10, 5, 10, 5) };
    private readonly Panel _savePasswordBar = new() { Dock = DockStyle.Top, Height = 40, Visible = false, Padding = new Padding(12, 6, 12, 6) };

    private readonly Button _backBtn = new() { Text = "◀", Width = 34, Height = 30 };
    private readonly Button _fwdBtn = new() { Text = "▶", Width = 34, Height = 30 };
    private readonly Button _reloadBtn = new() { Text = "↻", Width = 34, Height = 30 };
    private readonly Button _homeBtn = new() { Text = "⌂", Width = 34, Height = 30 };
    private readonly TextBox _omnibox = new() { Height = 28, Font = new Font("Segoe UI", 10f) };
    private readonly Label _shieldLbl = new() { AutoSize = true, Text = "🛡 0", Font = new Font("Segoe UI", 9f, FontStyle.Bold), ForeColor = Color.SeaGreen };
    private readonly Button _autofillBtn = new() { Text = "🔑 Fill", AutoSize = true, Height = 30, Visible = false };
    private readonly Button _bookmarkBtn = new() { Text = "☆", Width = 34, Height = 30 };
    private readonly Button _newTabBtn = new() { Text = "+ Tab", AutoSize = true, Height = 30 };
    private readonly Button _passwordsBtn = new() { Text = "🔑 Vault", AutoSize = true, Height = 30 };
    private readonly Button _downloadsBtn = new() { Text = "⬇ Downloads", AutoSize = true, Height = 30 };
    private readonly Button _extBtn = new() { Text = "🧩 Extensions", AutoSize = true, Height = 30 };
    private readonly Button _menuBtn = new() { Text = "⋮ Menu", AutoSize = true, Height = 30 };

    private readonly TextBox _findTxt = new() { Width = 240, PlaceholderText = "Find in page..." };
    private readonly Label _savePwPromptLbl = new() { AutoSize = true, Font = new Font("Segoe UI", 9.5f, FontStyle.Bold) };
    private (string Url, string Domain, string User, string Pass)? _pendingPassword;

    public MainBrowserForm(string? initialUrl = null)
    {
        _settings = VeltoStorage.LoadSettings();
        _bookmarks = VeltoStorage.LoadBookmarks();
        _history = VeltoStorage.LoadHistory();
        _downloads = VeltoStorage.LoadDownloads();
        _extensions = VeltoStorage.LoadExtensions();
        _passwords = PasswordVaultManager.LoadPasswords();

        Text = "Velto-Browser Desktop (Chromium Engine)";
        Size = new Size(1280, 820);
        MinimumSize = new Size(860, 560);
        StartPosition = FormStartPosition.CenterScreen;
        KeyPreview = true;

        BuildUiLayout();
        ApplyThemePalette();
        RebuildBookmarksBar();

        KeyDown += OnFormKeyDown;
        Shown += async (_, _) => await CreateTabAsync(initialUrl ?? "velto://start");
    }

    private void BuildUiLayout()
    {
        // Toolbar using TableLayoutPanel for responsive omnibox resizing
        var navRow = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            ColumnCount = 13,
            RowCount = 1,
            Margin = Padding.Empty
        };
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // back
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // fwd
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // reload
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // home
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // shield
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f)); // omnibox
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // autofill
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // bookmark star
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // + tab
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // passwords
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // downloads
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // extensions
        navRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize)); // menu

        _omnibox.Dock = DockStyle.Fill;
        _shieldLbl.Padding = new Padding(6, 7, 6, 0);

        navRow.Controls.Add(_backBtn, 0, 0);
        navRow.Controls.Add(_fwdBtn, 1, 0);
        navRow.Controls.Add(_reloadBtn, 2, 0);
        navRow.Controls.Add(_homeBtn, 3, 0);
        navRow.Controls.Add(_shieldLbl, 4, 0);
        navRow.Controls.Add(_omnibox, 5, 0);
        navRow.Controls.Add(_autofillBtn, 6, 0);
        navRow.Controls.Add(_bookmarkBtn, 7, 0);
        navRow.Controls.Add(_newTabBtn, 8, 0);
        navRow.Controls.Add(_passwordsBtn, 9, 0);
        navRow.Controls.Add(_downloadsBtn, 10, 0);
        navRow.Controls.Add(_extBtn, 11, 0);
        navRow.Controls.Add(_menuBtn, 12, 0);
        _topToolbar.Controls.Add(navRow);

        // Find Bar
        var findRow = new FlowLayoutPanel { Dock = DockStyle.Fill };
        var findPrevBtn = new Button { Text = "▲ Prev", AutoSize = true };
        var findNextBtn = new Button { Text = "▼ Next", AutoSize = true };
        var findCloseBtn = new Button { Text = "✕", Width = 30 };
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

        // Save Password Bar
        var savePwRow = new FlowLayoutPanel { Dock = DockStyle.Fill };
        var saveYesBtn = new Button { Text = "Save Password", AutoSize = true, BackColor = Color.RoyalBlue, ForeColor = Color.White };
        var saveNoBtn = new Button { Text = "Never", AutoSize = true };
        savePwRow.Controls.AddRange(new Control[] { _savePwPromptLbl, saveYesBtn, saveNoBtn });
        _savePasswordBar.Controls.Add(savePwRow);
        _savePasswordBar.BackColor = Color.FromArgb(224, 242, 254);

        saveYesBtn.Click += (_, _) => ConfirmSavePendingPassword();
        saveNoBtn.Click += (_, _) => { _pendingPassword = null; _savePasswordBar.Visible = false; };

        // Tab Strip context menu for closing tabs
        var tabMenu = new ContextMenuStrip();
        tabMenu.Items.Add("Close Tab", null, (_, _) => CloseActiveTab());
        tabMenu.Items.Add("New Tab", null, async (_, _) => await CreateTabAsync("velto://start"));
        tabMenu.Items.Add("New Incognito Tab", null, async (_, _) => await CreateTabAsync("velto://incognito", incognito: true));
        tabMenu.Items.Add("Reopen Closed Tab", null, async (_, _) => await ReopenLastClosedTabAsync());
        _tabControl.ContextMenuStrip = tabMenu;

        // Dock stacking order (Bottom-most added first for Top dock)
        Controls.Add(_tabControl);
        Controls.Add(_savePasswordBar);
        Controls.Add(_findBar);
        Controls.Add(_bookmarksBar);
        Controls.Add(_topToolbar);

        // Events
        _tabControl.SelectedIndexChanged += (_, _) => SyncToolbarFromActiveTab();
        _tabControl.MouseDoubleClick += (_, e) =>
        {
            if (_tabControl.SelectedTab is BrowserTabPage) CloseActiveTab();
        };
        _backBtn.Click += (_, _) =>
        {
            var t = ActiveTab();
            if (t?.WebView.CoreWebView2?.CanGoBack == true) t.WebView.CoreWebView2.GoBack();
        };
        _fwdBtn.Click += (_, _) =>
        {
            var t = ActiveTab();
            if (t?.WebView.CoreWebView2?.CanGoForward == true) t.WebView.CoreWebView2.GoForward();
        };
        _reloadBtn.Click += (_, _) => ActiveTab()?.WebView.Reload();
        _homeBtn.Click += async (_, _) =>
        {
            var t = ActiveTab();
            if (t != null) await NavigateTabAsync(t, "velto://start");
        };
        _omnibox.KeyDown += async (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                var t = ActiveTab();
                if (t != null)
                {
                    string resolved = VeltoStorage.ResolveOmniboxInput(_omnibox.Text, _settings.SearchEngine, _settings.HttpsOnlyEnabled);
                    await NavigateTabAsync(t, resolved);
                }
            }
        };
        _bookmarkBtn.Click += (_, _) => ToggleActiveBookmark();
        _autofillBtn.Click += (_, _) => ShowAutofillPopup();
        _newTabBtn.Click += async (_, _) => await CreateTabAsync("velto://start");
        _passwordsBtn.Click += (_, _) => OpenPasswordsDialog();
        _downloadsBtn.Click += (_, _) => { using var d = new DownloadsManagerDialog(_downloads); d.ShowDialog(this); };
        _extBtn.Click += (_, _) => OpenExtensionsDialog();
        _menuBtn.Click += (_, _) => ShowMainMenu();
    }

    private BrowserTabPage? ActiveTab() => _tabControl.SelectedTab as BrowserTabPage;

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
        var tab = new BrowserTabPage(incognito);
        _tabControl.TabPages.Add(tab);
        _tabControl.SelectedTab = tab;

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
                if (ActiveTab() == tab)
                {
                    BeginInvoke(() => _shieldLbl.Text = $"🛡 {tab.TrackersBlocked}");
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
                var rec = new DownloadRecord { FileName = fileName, Url = url, LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, fileName) };
                DownloadsManagerDialog.StartOrResumeDownload(rec, _downloads);
            }
        };

        core.NavigationStarting += (_, e) =>
        {
            if (e.Uri.StartsWith("http", StringComparison.OrdinalIgnoreCase))
            {
                tab.CurrentUrl = e.Uri;
                if (ActiveTab() == tab) _omnibox.Text = e.Uri;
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
            tab.Text = (tab.IsIncognito ? "🕵 " : "") + (tab.PageTitle.Length > 20 ? tab.PageTitle[..20] + "…" : tab.PageTitle);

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
            }
            catch { }
        };

        await NavigateTabAsync(tab, initialUrl);
    }

    private async Task NavigateTabAsync(BrowserTabPage tab, string url)
    {
        tab.CurrentUrl = url;
        if (url.Equals("velto://start", StringComparison.OrdinalIgnoreCase) ||
            url.Equals("velto://incognito", StringComparison.OrdinalIgnoreCase))
        {
            tab.PageTitle = tab.IsIncognito ? "Private Incognito" : "Start Page";
            tab.Text = tab.IsIncognito ? "🕵 Incognito" : "Start Page";
            tab.WebView.NavigateToString(BuildStartPageHtml(tab.IsIncognito));
        }
        else if (url.Equals("velto://passwords", StringComparison.OrdinalIgnoreCase))
        {
            OpenPasswordsDialog();
            return;
        }
        else if (url.Equals("velto://extensions", StringComparison.OrdinalIgnoreCase))
        {
            OpenExtensionsDialog();
            return;
        }
        else if (url.Equals("velto://downloads", StringComparison.OrdinalIgnoreCase))
        {
            using var dlg = new DownloadsManagerDialog(_downloads);
            dlg.ShowDialog(this);
            return;
        }
        else
        {
            tab.WebView.CoreWebView2?.Navigate(url);
        }
        SyncToolbarFromActiveTab();
        await Task.CompletedTask;
    }

    private void CloseActiveTab()
    {
        var t = ActiveTab();
        if (t == null) return;
        if (!t.IsIncognito && !t.CurrentUrl.StartsWith("velto://", StringComparison.OrdinalIgnoreCase))
        {
            _closedTabs.Push(new ClosedTabRecord { Title = t.PageTitle, Url = t.CurrentUrl, IsIncognito = t.IsIncognito });
        }
        int idx = _tabControl.SelectedIndex;
        _tabControl.TabPages.Remove(t);
        t.WebView.Dispose();
        t.Dispose();
        if (_tabControl.TabPages.Count == 0)
        {
            _ = CreateTabAsync("velto://start");
        }
        else
        {
            _tabControl.SelectedIndex = Math.Max(0, idx - 1);
        }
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
        var t = ActiveTab();
        if (t == null) return;
        _omnibox.Text = t.CurrentUrl;
        _shieldLbl.Text = $"🛡 {t.TrackersBlocked}";
        _backBtn.Enabled = t.WebView.CoreWebView2?.CanGoBack == true;
        _fwdBtn.Enabled = t.WebView.CoreWebView2?.CanGoForward == true;
        bool isBm = _bookmarks.Any(b => b.Url.Equals(t.CurrentUrl, StringComparison.OrdinalIgnoreCase));
        _bookmarkBtn.Text = isBm ? "★" : "☆";
        _bookmarkBtn.ForeColor = isBm ? Color.Goldenrod : SystemColors.ControlText;

        var matching = PasswordVaultManager.FindMatchingCredentials(_passwords, t.CurrentUrl);
        _autofillBtn.Visible = !t.IsIncognito && matching.Count > 0;
        _autofillBtn.Text = matching.Count > 1 ? $"🔑 Fill ({matching.Count})" : "🔑 Fill";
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
        _savePwPromptLbl.Text = $"Save password for {domain} ({username})?";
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
        var t = ActiveTab();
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
        var t = ActiveTab();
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
                Text = "★ " + (captured.Title.Length > 18 ? captured.Title[..18] + "…" : captured.Title),
                AutoSize = true,
                FlatStyle = FlatStyle.Flat,
                Height = 24,
                Font = new Font("Segoe UI", 8.5f)
            };
            btn.FlatAppearance.BorderSize = 0;
            btn.Click += async (_, _) =>
            {
                var t = ActiveTab();
                if (t != null) await NavigateTabAsync(t, captured.Url);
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
        var core = ActiveTab()?.WebView.CoreWebView2;
        if (core == null || string.IsNullOrEmpty(query)) return;
        await core.ExecuteScriptAsync($"window.find({JsonSerializer.Serialize(query)}, false, {(forward ? "false" : "true")}, true);");
    }

    private void OpenPasswordsDialog()
    {
        using var dlg = new PasswordManagerDialog(_passwords);
        dlg.ShowDialog(this);
        SyncToolbarFromActiveTab();
    }

    private void OpenExtensionsDialog()
    {
        using var dlg = new ExtensionsManagerDialog(_extensions, async url => await CreateTabAsync(url));
        dlg.ShowDialog(this);
    }

    private void ShowMainMenu()
    {
        var menu = new ContextMenuStrip();
        menu.Items.Add("New Tab (Ctrl+T)", null, async (_, _) => await CreateTabAsync("velto://start"));
        menu.Items.Add("New Incognito Window (Ctrl+Shift+N)", null, async (_, _) => await CreateTabAsync("velto://incognito", true));
        if (_closedTabs.Count > 0)
        {
            menu.Items.Add("Reopen Closed Tab (Ctrl+Shift+T)", null, async (_, _) => await ReopenLastClosedTabAsync());
        }
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Password Manager", null, (_, _) => OpenPasswordsDialog());
        menu.Items.Add("Extensions (Chrome & Custom JS/CSS)", null, (_, _) => OpenExtensionsDialog());
        menu.Items.Add("Downloads Manager", null, (_, _) => { using var d = new DownloadsManagerDialog(_downloads); d.ShowDialog(this); });
        menu.Items.Add("History", null, (_, _) => ShowHistoryDialog());
        menu.Items.Add("Network Speed Test", null, (_, _) => { using var s = new SpeedTestDialog(); s.ShowDialog(this); });
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Find in Page (Ctrl+F)", null, (_, _) => { _findBar.Visible = true; _findTxt.Focus(); });
        menu.Items.Add("Print / Save as PDF (Ctrl+P)", null, (_, _) => ActiveTab()?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser));
        menu.Items.Add($"Zoom In (+10% · {_settings.ZoomPercent}%)", null, (_, _) => AdjustZoom(10));
        menu.Items.Add("Zoom Out (-10%)", null, (_, _) => AdjustZoom(-10));
        menu.Items.Add("Reset Zoom (100%)", null, (_, _) => { _settings.ZoomPercent = 100; ApplyZoomAll(); });
        menu.Items.Add("Developer Tools (F12)", null, (_, _) => ActiveTab()?.WebView.CoreWebView2?.OpenDevToolsWindow());
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Settings, Proxy & Check Updates", null, (_, _) =>
        {
            using var s = new SettingsAndUpdaterDialog(_settings, () =>
            {
                ApplyThemePalette();
                RebuildBookmarksBar();
            });
            s.ShowDialog(this);
        });
        menu.Show(_menuBtn, new Point(0, _menuBtn.Height));
    }

    private void ShowHistoryDialog()
    {
        using var dlg = new Form { Text = "Browsing History", Size = new Size(720, 440), StartPosition = FormStartPosition.CenterParent };
        var lv = new ListView { View = View.Details, FullRowSelect = true, Dock = DockStyle.Fill };
        lv.Columns.Add("Title", 250);
        lv.Columns.Add("URL", 310);
        lv.Columns.Add("Visited", 130);
        foreach (var h in _history)
        {
            var item = new ListViewItem(h.Title) { Tag = h.Url };
            item.SubItems.Add(h.Url);
            item.SubItems.Add(h.VisitedAt);
            lv.Items.Add(item);
        }
        var clearBtn = new Button { Text = "Clear All History", Dock = DockStyle.Bottom, Height = 34 };
        clearBtn.Click += (_, _) => { _history.Clear(); VeltoStorage.SaveHistory(_history); lv.Items.Clear(); };
        lv.DoubleClick += async (_, _) =>
        {
            if (lv.SelectedItems.Count > 0 && lv.SelectedItems[0].Tag is string url)
            {
                await CreateTabAsync(url);
                dlg.Close();
            }
        };
        dlg.Controls.Add(lv);
        dlg.Controls.Add(clearBtn);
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
        foreach (TabPage p in _tabControl.TabPages)
        {
            if (p is BrowserTabPage bt) bt.WebView.ZoomFactor = _settings.ZoomPercent / 100.0;
        }
    }

    private void ApplyThemePalette()
    {
        bool dark = _settings.DarkMode;
        Color bg = dark ? Color.FromArgb(15, 23, 42) : SystemColors.Control;
        Color fg = dark ? Color.WhiteSmoke : SystemColors.ControlText;
        BackColor = bg;
        ForeColor = fg;
        _topToolbar.BackColor = bg;
        _bookmarksBar.BackColor = dark ? Color.FromArgb(30, 41, 59) : Color.WhiteSmoke;
        _omnibox.BackColor = dark ? Color.FromArgb(30, 41, 59) : Color.White;
        _omnibox.ForeColor = fg;
    }

    private async void OnFormKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Control && e.Shift && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await ReopenLastClosedTabAsync(); }
        else if (e.Control && e.Shift && e.KeyCode == Keys.N) { e.SuppressKeyPress = true; await CreateTabAsync("velto://incognito", true); }
        else if (e.Control && e.KeyCode == Keys.T) { e.SuppressKeyPress = true; await CreateTabAsync("velto://start"); }
        else if (e.Control && e.KeyCode == Keys.W) { e.SuppressKeyPress = true; CloseActiveTab(); }
        else if (e.Control && e.KeyCode == Keys.L) { e.SuppressKeyPress = true; _omnibox.Focus(); _omnibox.SelectAll(); }
        else if (e.Control && e.KeyCode == Keys.F) { e.SuppressKeyPress = true; _findBar.Visible = true; _findTxt.Focus(); }
        else if (e.Control && e.KeyCode == Keys.P) { e.SuppressKeyPress = true; ActiveTab()?.WebView.CoreWebView2?.ShowPrintUI(CoreWebView2PrintDialogKind.Browser); }
        else if (e.KeyCode == Keys.F5 || (e.Control && e.KeyCode == Keys.R)) { e.SuppressKeyPress = true; ActiveTab()?.WebView.Reload(); }
        else if (e.KeyCode == Keys.F12) { e.SuppressKeyPress = true; ActiveTab()?.WebView.CoreWebView2?.OpenDevToolsWindow(); }
    }

    private string BuildStartPageHtml(bool incognito)
    {
        bool dark = _settings.DarkMode || incognito;
        string bg = incognito ? "#141021" : (dark ? "#0f172a" : "#f8fafc");
        string cardBg = dark ? "#1e293b" : "#ffffff";
        string textColor = dark ? "#f1f5f9" : "#0f172a";
        string subColor = dark ? "#94a3b8" : "#64748b";
        string tiles = string.Join("", _bookmarks.Take(8).Select(b =>
            $"<a class='tile' href='{System.Net.WebUtility.HtmlEncode(b.Url)}'><span>★</span><div>{System.Net.WebUtility.HtmlEncode(b.Title)}</div></a>"));

        return $@"<!doctype html><html><head><meta charset='utf-8'><style>
            body {{ margin:0; font-family:'Segoe UI',sans-serif; background:{bg}; color:{textColor}; display:flex; flex-direction:column; align-items:center; justify-content:center; min-height:90vh; }}
            .logo {{ font-size:44px; font-weight:800; background:linear-gradient(135deg,#2563eb,#06b6d4); -webkit-background-clip:text; -webkit-text-fill-color:transparent; margin-bottom:8px; }}
            .sub {{ color:{subColor}; font-size:14px; margin-bottom:26px; }}
            form {{ display:flex; width:min(620px,90vw); background:{cardBg}; border-radius:28px; padding:6px 14px; box-shadow:0 6px 24px rgba(0,0,0,.12); border:1px solid rgba(148,163,184,.25); }}
            input {{ flex:1; border:none; outline:none; background:transparent; color:{textColor}; font-size:16px; padding:10px; }}
            button {{ border:none; background:#2563eb; color:#fff; border-radius:22px; padding:10px 22px; font-weight:600; cursor:pointer; }}
            .grid {{ display:flex; flex-wrap:wrap; gap:14px; justify-content:center; max-width:680px; margin-top:32px; }}
            .tile {{ text-decoration:none; color:{textColor}; background:{cardBg}; border:1px solid rgba(148,163,184,.22); border-radius:14px; width:136px; padding:14px 10px; text-align:center; font-size:13px; font-weight:600; }}
            .tile span {{ font-size:20px; display:block; margin-bottom:6px; color:#f59e0b; }}
        </style></head><body>
            <div class='logo'>{(incognito ? "Velto Incognito" : "Velto-Browser")}</div>
            <div class='sub'>{(incognito ? "Private Chromium Tab · History & passwords paused" : $"Desktop Chromium · {_extensions.Count(e => e.Enabled)} Extensions Active · {_passwords.Count} Saved Logins")}</div>
            <form onsubmit=""event.preventDefault(); window.chrome.webview.postMessage(JSON.stringify({{type:'velto_search', query:document.getElementById('q').value}}));"">
                <input id='q' placeholder='Search {_settings.SearchEngine} or enter website URL...' autofocus />
                <button type='submit'>Go</button>
            </form>
            <div class='grid'>{tiles}</div>
        </body></html>";
    }
}
