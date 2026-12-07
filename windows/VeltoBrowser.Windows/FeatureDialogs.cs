using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text.Json;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace VeltoBrowser.Windows;

public sealed class PasswordManagerDialog : Form
{
    private readonly List<SavedPasswordEntry> _passwords;
    private readonly TextBox _searchBox = new() { PlaceholderText = "Search websites, usernames, or notes...", Width = 340 };
    private readonly ListView _listView = new()
    {
        View = View.Details,
        FullRowSelect = true,
        GridLines = true,
        Dock = DockStyle.Fill
    };
    private readonly Label _healthLabel = new() { AutoSize = true, Font = new Font("Segoe UI", 9.5f, FontStyle.Bold) };
    private bool _revealPasswords = false;

    public PasswordManagerDialog(List<SavedPasswordEntry> passwords)
    {
        _passwords = passwords;
        Text = "Velto Password Manager (DPAPI AES Encrypted)";
        Size = new Size(820, 540);
        StartPosition = FormStartPosition.CenterParent;

        var topPanel = new FlowLayoutPanel
        {
            Dock = DockStyle.Top,
            Height = 48,
            Padding = new Padding(10, 8, 10, 6),
            AutoSize = false
        };
        var addBtn = new Button { Text = "+ Add Password", AutoSize = true };
        var genBtn = new Button { Text = "Generator", AutoSize = true };
        var importBtn = new Button { Text = "Import CSV", AutoSize = true };
        var exportBtn = new Button { Text = "Export CSV", AutoSize = true };
        var revealChk = new CheckBox { Text = "Show Passwords", AutoSize = true, Margin = new Padding(8, 5, 0, 0) };

        topPanel.Controls.AddRange(new Control[] { _searchBox, addBtn, genBtn, importBtn, exportBtn, revealChk });

        var healthBar = new Panel { Dock = DockStyle.Top, Height = 30, Padding = new Padding(12, 4, 12, 4) };
        healthBar.Controls.Add(_healthLabel);

        _listView.Columns.Add("Website", 170);
        _listView.Columns.Add("URL", 200);
        _listView.Columns.Add("Username", 170);
        _listView.Columns.Add("Password", 140);
        _listView.Columns.Add("Strength", 80);

        var bottomBar = new FlowLayoutPanel { Dock = DockStyle.Bottom, Height = 44, Padding = new Padding(10, 6, 10, 6) };
        var copyUserBtn = new Button { Text = "Copy Username", AutoSize = true };
        var copyPassBtn = new Button { Text = "Copy Password", AutoSize = true };
        var editBtn = new Button { Text = "Edit", AutoSize = true };
        var deleteBtn = new Button { Text = "Delete", AutoSize = true };
        bottomBar.Controls.AddRange(new Control[] { copyUserBtn, copyPassBtn, editBtn, deleteBtn });

        Controls.Add(_listView);
        Controls.Add(healthBar);
        Controls.Add(topPanel);
        Controls.Add(bottomBar);

        _searchBox.TextChanged += (_, _) => RefreshList();
        revealChk.CheckedChanged += (_, _) => { _revealPasswords = revealChk.Checked; RefreshList(); };
        addBtn.Click += (_, _) => ShowAddEditDialog(null);
        genBtn.Click += (_, _) =>
        {
            string generated = PasswordVaultManager.GenerateStrongPassword(16);
            Clipboard.SetText(generated);
            MessageBox.Show(this, $"Generated strong 16-char password (copied to clipboard):\n\n{generated}",
                "Strong Password Generator", MessageBoxButtons.OK, MessageBoxIcon.Information);
        };
        importBtn.Click += (_, _) => ImportChromeCsv();
        exportBtn.Click += (_, _) => ExportChromeCsv();
        copyUserBtn.Click += (_, _) => CopySelected(copyPass: false);
        copyPassBtn.Click += (_, _) => CopySelected(copyPass: true);
        editBtn.Click += (_, _) =>
        {
            var item = SelectedEntry();
            if (item != null) ShowAddEditDialog(item);
        };
        deleteBtn.Click += (_, _) =>
        {
            var item = SelectedEntry();
            if (item != null && MessageBox.Show(this, $"Delete saved login for {item.SiteName}?", "Confirm Delete",
                MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes)
            {
                _passwords.Remove(item);
                PasswordVaultManager.SavePasswords(_passwords);
                RefreshList();
            }
        };

        RefreshList();
    }

    private SavedPasswordEntry? SelectedEntry()
    {
        if (_listView.SelectedItems.Count == 0) return null;
        return _listView.SelectedItems[0].Tag as SavedPasswordEntry;
    }

    private void CopySelected(bool copyPass)
    {
        var entry = SelectedEntry();
        if (entry == null) return;
        Clipboard.SetText(copyPass ? entry.Password : entry.Username);
        MessageBox.Show(this, copyPass ? "Password copied to clipboard." : "Username copied to clipboard.",
            "Velto Passwords", MessageBoxButtons.OK, MessageBoxIcon.Information);
    }

    private void RefreshList()
    {
        string q = _searchBox.Text.Trim();
        int weakCount = _passwords.Count(p => PasswordVaultManager.PasswordStrengthLabel(p.Password) == "Weak");
        _healthLabel.Text = weakCount > 0
            ? $"Security Check: {_passwords.Count} saved logins · {weakCount} weak password(s) detected"
            : $"Security Check: {_passwords.Count} saved logins · All passwords strong or fair";
        _healthLabel.ForeColor = weakCount > 0 ? Color.DarkOrange : Color.SeaGreen;

        _listView.BeginUpdate();
        _listView.Items.Clear();
        foreach (var p in _passwords.Where(x =>
            string.IsNullOrEmpty(q) ||
            x.SiteName.Contains(q, StringComparison.OrdinalIgnoreCase) ||
            x.SiteUrl.Contains(q, StringComparison.OrdinalIgnoreCase) ||
            x.Username.Contains(q, StringComparison.OrdinalIgnoreCase)))
        {
            var row = new ListViewItem(p.SiteName);
            row.SubItems.Add(p.SiteUrl);
            row.SubItems.Add(p.Username);
            row.SubItems.Add(_revealPasswords ? p.Password : new string('•', Math.Min(12, Math.Max(6, p.Password.Length))));
            row.SubItems.Add(PasswordVaultManager.PasswordStrengthLabel(p.Password));
            row.Tag = p;
            _listView.Items.Add(row);
        }
        _listView.EndUpdate();
    }

    private void ShowAddEditDialog(SavedPasswordEntry? existing)
    {
        using var dlg = new Form
        {
            Text = existing == null ? "Add Saved Password" : "Edit Saved Password",
            Size = new Size(440, 320),
            StartPosition = FormStartPosition.CenterParent,
            FormBorderStyle = FormBorderStyle.FixedDialog,
            MaximizeBox = false,
            MinimizeBox = false
        };
        var siteTxt = new TextBox { Left = 120, Top = 20, Width = 280, Text = existing?.SiteName ?? "" };
        var urlTxt = new TextBox { Left = 120, Top = 55, Width = 280, Text = existing?.SiteUrl ?? "" };
        var userTxt = new TextBox { Left = 120, Top = 90, Width = 280, Text = existing?.Username ?? "" };
        var passTxt = new TextBox { Left = 120, Top = 125, Width = 195, Text = existing?.Password ?? "" };
        var genBtn = new Button { Left = 322, Top = 124, Width = 78, Text = "Generate" };
        var notesTxt = new TextBox { Left = 120, Top = 160, Width = 280, Text = existing?.Notes ?? "" };
        var saveBtn = new Button { Left = 230, Top = 220, Width = 80, Text = "Save", DialogResult = DialogResult.OK };
        var cancelBtn = new Button { Left = 320, Top = 220, Width = 80, Text = "Cancel", DialogResult = DialogResult.Cancel };

        genBtn.Click += (_, _) => passTxt.Text = PasswordVaultManager.GenerateStrongPassword(16);

        dlg.Controls.AddRange(new Control[]
        {
            new Label { Left = 20, Top = 23, Text = "Site Name:", AutoSize = true }, siteTxt,
            new Label { Left = 20, Top = 58, Text = "URL:", AutoSize = true }, urlTxt,
            new Label { Left = 20, Top = 93, Text = "Username:", AutoSize = true }, userTxt,
            new Label { Left = 20, Top = 128, Text = "Password:", AutoSize = true }, passTxt, genBtn,
            new Label { Left = 20, Top = 163, Text = "Notes:", AutoSize = true }, notesTxt,
            saveBtn, cancelBtn
        });
        dlg.AcceptButton = saveBtn;

        if (dlg.ShowDialog(this) != DialogResult.OK) return;
        if (string.IsNullOrWhiteSpace(passTxt.Text)) return;

        string cleanUrl = urlTxt.Text.Trim();
        if (!cleanUrl.StartsWith("http://", StringComparison.OrdinalIgnoreCase) &&
            !cleanUrl.StartsWith("https://", StringComparison.OrdinalIgnoreCase))
        {
            cleanUrl = "https://" + (string.IsNullOrWhiteSpace(cleanUrl) ? siteTxt.Text.Trim() : cleanUrl);
        }

        if (existing != null)
        {
            existing.SiteName = string.IsNullOrWhiteSpace(siteTxt.Text) ? PasswordVaultManager.NormalizeDomain(cleanUrl) : siteTxt.Text.Trim();
            existing.SiteUrl = cleanUrl;
            existing.Username = userTxt.Text.Trim();
            existing.Password = passTxt.Text;
            existing.Notes = notesTxt.Text.Trim();
            existing.UpdatedAt = DateTime.Now.ToString("MMM d, yyyy");
        }
        else
        {
            _passwords.Insert(0, new SavedPasswordEntry
            {
                SiteName = string.IsNullOrWhiteSpace(siteTxt.Text) ? PasswordVaultManager.NormalizeDomain(cleanUrl) : siteTxt.Text.Trim(),
                SiteUrl = cleanUrl,
                Username = userTxt.Text.Trim(),
                Password = passTxt.Text,
                Notes = notesTxt.Text.Trim()
            });
        }
        PasswordVaultManager.SavePasswords(_passwords);
        RefreshList();
    }

    private void ImportChromeCsv()
    {
        using var ofd = new OpenFileDialog { Filter = "Chrome Passwords CSV (*.csv)|*.csv|All Files (*.*)|*.*" };
        if (ofd.ShowDialog(this) != DialogResult.OK) return;
        var imported = PasswordVaultManager.ParseChromeCsv(File.ReadAllText(ofd.FileName));
        var keys = _passwords.Select(x => $"{PasswordVaultManager.NormalizeDomain(x.SiteUrl)}|{x.Username.ToLowerInvariant()}").ToHashSet();
        int count = 0;
        foreach (var item in imported)
        {
            if (keys.Add($"{PasswordVaultManager.NormalizeDomain(item.SiteUrl)}|{item.Username.ToLowerInvariant()}"))
            {
                _passwords.Insert(0, item);
                count++;
            }
        }
        PasswordVaultManager.SavePasswords(_passwords);
        RefreshList();
        MessageBox.Show(this, $"Imported {count} password(s) from CSV.", "Import Complete", MessageBoxButtons.OK, MessageBoxIcon.Information);
    }

    private void ExportChromeCsv()
    {
        using var sfd = new SaveFileDialog { Filter = "Chrome Passwords CSV (*.csv)|*.csv", FileName = "velto_passwords.csv" };
        if (sfd.ShowDialog(this) != DialogResult.OK) return;
        File.WriteAllText(sfd.FileName, PasswordVaultManager.ExportChromeCsv(_passwords));
        MessageBox.Show(this, "Exported passwords to Chrome-compatible CSV.", "Export Complete", MessageBoxButtons.OK, MessageBoxIcon.Information);
    }
}

public sealed class ExtensionsManagerDialog : Form
{
    private readonly List<BrowserExtensionEntry> _extensions;
    private readonly Action<string> _openUrl;
    private readonly ListView _listView = new()
    {
        View = View.Details,
        FullRowSelect = true,
        CheckBoxes = true,
        GridLines = true,
        Dock = DockStyle.Fill
    };

    public ExtensionsManagerDialog(List<BrowserExtensionEntry> extensions, Action<string> openUrl)
    {
        _extensions = extensions;
        _openUrl = openUrl;
        Text = "Velto Extensions (Chrome Web Store, .CRX/.ZIP & Custom JS/CSS)";
        Size = new Size(860, 520);
        StartPosition = FormStartPosition.CenterParent;

        var topPanel = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 46, Padding = new Padding(10, 8, 10, 6) };
        var chromeUrlBtn = new Button { Text = "+ Add Chrome Ext (URL / ID)", AutoSize = true };
        var importFileBtn = new Button { Text = "Import .zip / .crx / .user.js", AutoSize = true };
        var customBtn = new Button { Text = "+ Custom JS / CSS Ext", AutoSize = true };
        var webStoreBtn = new Button { Text = "Open Chrome Web Store", AutoSize = true };
        topPanel.Controls.AddRange(new Control[] { chromeUrlBtn, importFileBtn, customBtn, webStoreBtn });

        _listView.Columns.Add("Enabled", 65);
        _listView.Columns.Add("Extension Name", 230);
        _listView.Columns.Add("Version", 75);
        _listView.Columns.Add("Source", 130);
        _listView.Columns.Add("URL Match Pattern", 160);
        _listView.Columns.Add("Description", 250);

        var bottomBar = new FlowLayoutPanel { Dock = DockStyle.Bottom, Height = 44, Padding = new Padding(10, 6, 10, 6) };
        var editBtn = new Button { Text = "Edit Custom JS / CSS", AutoSize = true };
        var removeBtn = new Button { Text = "Uninstall Selected", AutoSize = true };
        bottomBar.Controls.AddRange(new Control[] { editBtn, removeBtn });

        Controls.Add(_listView);
        Controls.Add(topPanel);
        Controls.Add(bottomBar);

        _listView.ItemChecked += (_, e) =>
        {
            if (e.Item.Tag is BrowserExtensionEntry ext)
            {
                ext.Enabled = e.Item.Checked;
                VeltoStorage.SaveExtensions(_extensions);
            }
        };

        chromeUrlBtn.Click += async (_, _) => await AddChromeExtensionByUrlAsync();
        importFileBtn.Click += async (_, _) => await ImportLocalPackageAsync();
        customBtn.Click += (_, _) => ShowCustomExtensionEditor(null);
        webStoreBtn.Click += (_, _) => { _openUrl("https://chromewebstore.google.com"); Close(); };
        editBtn.Click += (_, _) =>
        {
            if (_listView.SelectedItems.Count > 0 && _listView.SelectedItems[0].Tag is BrowserExtensionEntry ext && !ext.BuiltIn)
            {
                ShowCustomExtensionEditor(ext);
            }
        };
        removeBtn.Click += (_, _) =>
        {
            if (_listView.SelectedItems.Count == 0) return;
            if (_listView.SelectedItems[0].Tag is not BrowserExtensionEntry ext) return;
            if (ext.BuiltIn)
            {
                MessageBox.Show(this, "Built-in core extensions can be unchecked instead of deleted.", "Core Extension", MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }
            _extensions.Remove(ext);
            VeltoStorage.SaveExtensions(_extensions);
            RefreshList();
        };

        RefreshList();
    }

    private void RefreshList()
    {
        _listView.BeginUpdate();
        _listView.Items.Clear();
        foreach (var ext in _extensions)
        {
            var item = new ListViewItem("") { Checked = ext.Enabled, Tag = ext };
            item.SubItems.Add(ext.Name);
            item.SubItems.Add(ext.Version);
            item.SubItems.Add(ext.SourceLabel);
            item.SubItems.Add(ext.UrlPattern);
            item.SubItems.Add(ext.Description);
            _listView.Items.Add(item);
        }
        _listView.EndUpdate();
    }

    private async Task AddChromeExtensionByUrlAsync()
    {
        using var dlg = new Form
        {
            Text = "Add Any Chrome Extension",
            Size = new Size(500, 175),
            StartPosition = FormStartPosition.CenterParent,
            FormBorderStyle = FormBorderStyle.FixedDialog
        };
        var inputTxt = new TextBox
        {
            Left = 18,
            Top = 42,
            Width = 445,
            PlaceholderText = "https://chromewebstore.google.com/detail/... or 32-char ID or .user.js URL"
        };
        var okBtn = new Button { Left = 300, Top = 85, Width = 80, Text = "Install", DialogResult = DialogResult.OK };
        var cancelBtn = new Button { Left = 385, Top = 85, Width = 78, Text = "Cancel", DialogResult = DialogResult.Cancel };
        dlg.Controls.AddRange(new Control[]
        {
            new Label { Left = 18, Top = 16, Text = "Paste Chrome Web Store URL, Extension ID, or Userscript URL:", AutoSize = true },
            inputTxt, okBtn, cancelBtn
        });
        dlg.AcceptButton = okBtn;
        if (dlg.ShowDialog(this) != DialogResult.OK) return;

        var (ok, ext, err) = await ExtensionsEngine.ImportFromUrlOrChromeIdAsync(inputTxt.Text);
        if (!ok || ext == null)
        {
            MessageBox.Show(this, err, "Extension Import Failed", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return;
        }
        _extensions.RemoveAll(e => e.Id == ext.Id);
        _extensions.Add(ext);
        VeltoStorage.SaveExtensions(_extensions);
        RefreshList();
    }

    private async Task ImportLocalPackageAsync()
    {
        using var ofd = new OpenFileDialog { Filter = "Extension Packages (*.zip;*.crx;*.user.js;*.js)|*.zip;*.crx;*.user.js;*.js|All Files (*.*)|*.*" };
        if (ofd.ShowDialog(this) != DialogResult.OK) return;
        var (ok, ext, err) = await ExtensionsEngine.ImportFromLocalFileAsync(ofd.FileName);
        if (!ok || ext == null)
        {
            MessageBox.Show(this, err, "Import Error", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return;
        }
        _extensions.Add(ext);
        VeltoStorage.SaveExtensions(_extensions);
        RefreshList();
    }

    private void ShowCustomExtensionEditor(BrowserExtensionEntry? existing)
    {
        using var dlg = new Form
        {
            Text = existing == null ? "Create Custom JS / CSS Extension" : $"Edit {existing.Name}",
            Size = new Size(560, 480),
            StartPosition = FormStartPosition.CenterParent
        };
        var nameTxt = new TextBox { Left = 130, Top = 15, Width = 390, Text = existing?.Name ?? "" };
        var patternTxt = new TextBox { Left = 130, Top = 48, Width = 390, Text = existing?.UrlPattern ?? "*" };
        var descTxt = new TextBox { Left = 130, Top = 81, Width = 390, Text = existing?.Description ?? "Custom user extension" };
        var jsTxt = new TextBox
        {
            Left = 18,
            Top = 135,
            Width = 502,
            Height = 130,
            Multiline = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 9.5f),
            Text = existing?.CustomJs ?? ""
        };
        var cssTxt = new TextBox
        {
            Left = 18,
            Top = 290,
            Width = 502,
            Height = 95,
            Multiline = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 9.5f),
            Text = existing?.CustomCss ?? ""
        };
        var saveBtn = new Button { Left = 350, Top = 400, Width = 85, Text = "Save", DialogResult = DialogResult.OK };
        var cancelBtn = new Button { Left = 440, Top = 400, Width = 80, Text = "Cancel", DialogResult = DialogResult.Cancel };

        dlg.Controls.AddRange(new Control[]
        {
            new Label { Left = 18, Top = 18, Text = "Name:", AutoSize = true }, nameTxt,
            new Label { Left = 18, Top = 51, Text = "URL Match:", AutoSize = true }, patternTxt,
            new Label { Left = 18, Top = 84, Text = "Description:", AutoSize = true }, descTxt,
            new Label { Left = 18, Top = 115, Text = "JavaScript (runs on matching pages):", AutoSize = true }, jsTxt,
            new Label { Left = 18, Top = 270, Text = "Custom CSS:", AutoSize = true }, cssTxt,
            saveBtn, cancelBtn
        });

        if (dlg.ShowDialog(this) != DialogResult.OK) return;
        string cleanName = string.IsNullOrWhiteSpace(nameTxt.Text) ? "Custom Extension" : nameTxt.Text.Trim();
        if (existing != null)
        {
            existing.Name = cleanName;
            existing.UrlPattern = string.IsNullOrWhiteSpace(patternTxt.Text) ? "*" : patternTxt.Text.Trim();
            existing.Description = descTxt.Text.Trim();
            existing.CustomJs = jsTxt.Text;
            existing.CustomCss = cssTxt.Text;
        }
        else
        {
            _extensions.Add(new BrowserExtensionEntry
            {
                Id = "ext_custom_" + Guid.NewGuid().ToString("N")[..8],
                Name = cleanName,
                Version = "1.0.0",
                Description = descTxt.Text.Trim(),
                Category = "Custom Script",
                Enabled = true,
                BuiltIn = false,
                ScriptKey = "custom_inline",
                UrlPattern = string.IsNullOrWhiteSpace(patternTxt.Text) ? "*" : patternTxt.Text.Trim(),
                CustomJs = jsTxt.Text,
                CustomCss = cssTxt.Text,
                SourceLabel = "Custom Extension"
            });
        }
        VeltoStorage.SaveExtensions(_extensions);
        RefreshList();
    }
}

public sealed class DownloadsManagerDialog : Form
{
    private readonly List<DownloadRecord> _downloads;
    private readonly ListView _listView = new()
    {
        View = View.Details,
        FullRowSelect = true,
        GridLines = true,
        Dock = DockStyle.Fill
    };
    private static readonly Dictionary<string, CancellationTokenSource> ActiveTokens = new();

    public DownloadsManagerDialog(List<DownloadRecord> downloads)
    {
        _downloads = downloads;
        Text = "Velto Turbo Downloads (Pausable & Local File Manager)";
        Size = new Size(780, 480);
        StartPosition = FormStartPosition.CenterParent;

        var topPanel = new FlowLayoutPanel { Dock = DockStyle.Top, Height = 46, Padding = new Padding(10, 8, 10, 6) };
        var urlTxt = new TextBox { Width = 470, PlaceholderText = "Paste direct https:// file URL to download..." };
        var downloadBtn = new Button { Text = "Download", AutoSize = true };
        var refreshBtn = new Button { Text = "Refresh", AutoSize = true };
        topPanel.Controls.AddRange(new Control[] { urlTxt, downloadBtn, refreshBtn });

        _listView.Columns.Add("File Name", 230);
        _listView.Columns.Add("Progress", 150);
        _listView.Columns.Add("Status", 110);
        _listView.Columns.Add("Speed", 110);
        _listView.Columns.Add("Local Path", 220);

        var bottomBar = new FlowLayoutPanel { Dock = DockStyle.Bottom, Height = 44, Padding = new Padding(10, 6, 10, 6) };
        var pauseResumeBtn = new Button { Text = "Pause / Resume", AutoSize = true };
        var openBtn = new Button { Text = "Open File", AutoSize = true };
        var folderBtn = new Button { Text = "Open Folder", AutoSize = true };
        var deleteBtn = new Button { Text = "Delete from PC", AutoSize = true };
        bottomBar.Controls.AddRange(new Control[] { pauseResumeBtn, openBtn, folderBtn, deleteBtn });

        Controls.Add(_listView);
        Controls.Add(topPanel);
        Controls.Add(bottomBar);

        var timer = new System.Windows.Forms.Timer { Interval = 600 };
        timer.Tick += (_, _) => RefreshList();
        FormClosed += (_, _) => timer.Stop();
        timer.Start();

        downloadBtn.Click += (_, _) =>
        {
            string url = urlTxt.Text.Trim();
            if (!url.StartsWith("http", StringComparison.OrdinalIgnoreCase)) return;
            StartOrResumeDownload(new DownloadRecord
            {
                Url = url,
                FileName = Path.GetFileName(new Uri(url).LocalPath) is { Length: > 0 } n ? n : "download.bin"
            }, _downloads);
            urlTxt.Clear();
            RefreshList();
        };
        refreshBtn.Click += (_, _) => RefreshList();
        pauseResumeBtn.Click += (_, _) =>
        {
            var rec = Selected();
            if (rec == null) return;
            if (rec.Status == "Downloading")
            {
                if (ActiveTokens.TryGetValue(rec.Id, out var cts)) cts.Cancel();
                rec.Status = "Paused";
                rec.SpeedLabel = "Paused";
                VeltoStorage.SaveDownloads(_downloads);
            }
            else if (rec.Status is "Paused" or "Failed")
            {
                StartOrResumeDownload(rec, _downloads);
            }
            RefreshList();
        };
        openBtn.Click += (_, _) =>
        {
            var rec = Selected();
            if (rec != null && File.Exists(rec.LocalPath))
            {
                Process.Start(new ProcessStartInfo(rec.LocalPath) { UseShellExecute = true });
            }
        };
        folderBtn.Click += (_, _) => Process.Start(new ProcessStartInfo(VeltoStorage.DownloadsDirectory) { UseShellExecute = true });
        deleteBtn.Click += (_, _) =>
        {
            var rec = Selected();
            if (rec == null) return;
            if (ActiveTokens.TryGetValue(rec.Id, out var cts)) cts.Cancel();
            try { if (File.Exists(rec.LocalPath)) File.Delete(rec.LocalPath); } catch { }
            try { if (File.Exists(rec.LocalPath + ".part")) File.Delete(rec.LocalPath + ".part"); } catch { }
            _downloads.Remove(rec);
            VeltoStorage.SaveDownloads(_downloads);
            RefreshList();
        };

        RefreshList();
    }

    private DownloadRecord? Selected() => _listView.SelectedItems.Count > 0 ? _listView.SelectedItems[0].Tag as DownloadRecord : null;

    private void RefreshList()
    {
        _listView.BeginUpdate();
        _listView.Items.Clear();
        foreach (var d in _downloads)
        {
            double dlMb = d.DownloadedBytes / (1024.0 * 1024.0);
            double totMb = d.TotalBytes / (1024.0 * 1024.0);
            string prog = d.TotalBytes > 0 ? $"{dlMb:0.0} / {totMb:0.0} MB" : $"{dlMb:0.0} MB";
            var item = new ListViewItem(d.FileName) { Tag = d };
            item.SubItems.Add(prog);
            item.SubItems.Add(d.Status);
            item.SubItems.Add(d.SpeedLabel);
            item.SubItems.Add(d.LocalPath);
            _listView.Items.Add(item);
        }
        _listView.EndUpdate();
    }

    public static void StartOrResumeDownload(DownloadRecord record, List<DownloadRecord> storeList)
    {
        if (!storeList.Contains(record)) storeList.Insert(0, record);
        if (string.IsNullOrEmpty(record.LocalPath))
        {
            record.LocalPath = Path.Combine(VeltoStorage.DownloadsDirectory, record.FileName);
        }
        record.Status = "Downloading";
        record.SpeedLabel = "Connecting...";
        VeltoStorage.SaveDownloads(storeList);

        var cts = new CancellationTokenSource();
        ActiveTokens[record.Id] = cts;

        Task.Run(async () =>
        {
            string partPath = record.LocalPath + ".part";
            try
            {
                using var http = new HttpClient();
                http.DefaultRequestHeaders.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
                long existingLen = File.Exists(partPath) ? new FileInfo(partPath).Length : 0L;
                var req = new HttpRequestMessage(HttpMethod.Get, record.Url);
                if (existingLen > 0) req.Headers.Range = new System.Net.Http.Headers.RangeHeaderValue(existingLen, null);

                using var resp = await http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, cts.Token);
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
                        if (sw.ElapsedMilliseconds >= 500)
                        {
                            double mbps = (bytesSince / (1024.0 * 1024.0)) / (sw.ElapsedMilliseconds / 1000.0);
                            record.SpeedLabel = $"{mbps:0.0} MB/s";
                            sw.Restart();
                            bytesSince = 0;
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
                record.Status = "Paused";
                record.SpeedLabel = "Paused";
            }
            catch
            {
                record.Status = "Failed";
                record.SpeedLabel = "Failed";
            }
            finally
            {
                ActiveTokens.Remove(record.Id);
                VeltoStorage.SaveDownloads(storeList);
            }
        });
    }
}

public sealed class SpeedTestDialog : Form
{
    private readonly Label _statusLabel = new() { AutoSize = true, Font = new Font("Segoe UI", 11f, FontStyle.Bold) };
    private readonly Label _metricsLabel = new() { AutoSize = true, Font = new Font("Segoe UI", 10f) };
    private readonly Label _detailsLabel = new() { AutoSize = true, Font = new Font("Consolas", 9f) };
    private readonly Button _startBtn = new() { Text = "Run Native Speed Test", Width = 180, Height = 36 };
    private CancellationTokenSource? _cts;

    public SpeedTestDialog()
    {
        Text = "Velto Native Network Speed Test";
        Size = new Size(540, 420);
        StartPosition = FormStartPosition.CenterParent;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;

        var layout = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            Padding = new Padding(18),
            RowCount = 4,
            ColumnCount = 1
        };
        layout.Controls.Add(_statusLabel);
        layout.Controls.Add(_metricsLabel);
        layout.Controls.Add(_detailsLabel);
        layout.Controls.Add(_startBtn);
        Controls.Add(layout);

        _statusLabel.Text = "Ready to test connection to Cloudflare Edge";
        _metricsLabel.Text = "Ping: -- ms  |  Download: -- Mbps  |  Upload: -- Mbps";
        _detailsLabel.Text = GatherLocalNetworkSummary("Detecting...", "Detecting...", "Detecting...");

        _startBtn.Click += async (_, _) => await RunSpeedTestAsync();
        FormClosed += (_, _) => _cts?.Cancel();
        Load += async (_, _) => await LoadIpInfoAsync();
    }

    private async Task LoadIpInfoAsync()
    {
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(6) };
            string json = await http.GetStringAsync("https://ipwho.is/");
            using var doc = JsonDocument.Parse(json);
            var root = doc.RootElement;
            string ip = root.TryGetProperty("ip", out var p1) ? p1.GetString() ?? "--" : "--";
            string city = root.TryGetProperty("city", out var p2) ? p2.GetString() ?? "" : "";
            string country = root.TryGetProperty("country", out var p3) ? p3.GetString() ?? "" : "";
            string isp = root.TryGetProperty("connection", out var conn) && conn.TryGetProperty("isp", out var iEl) ? iEl.GetString() ?? "--" : "--";
            _detailsLabel.Text = GatherLocalNetworkSummary(ip, isp, $"{city}, {country}".Trim(' ', ','));
        }
        catch { }
    }

    private async Task RunSpeedTestAsync()
    {
        _startBtn.Enabled = false;
        _cts = new CancellationTokenSource();
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(25) };
            _statusLabel.Text = "Measuring Ping & Jitter...";
            var pings = new List<double>();
            for (int i = 0; i < 5; i++)
            {
                var sw = Stopwatch.StartNew();
                await http.GetAsync("https://speed.cloudflare.com/__down?bytes=0", _cts.Token);
                sw.Stop();
                pings.Add(sw.Elapsed.TotalMilliseconds);
            }
            double avgPing = pings.Average();
            double jitter = pings.Zip(pings.Skip(1), (a, b) => Math.Abs(a - b)).DefaultIfEmpty(0).Average();

            _statusLabel.Text = "Testing Multi-Stream Download...";
            var dlSw = Stopwatch.StartNew();
            byte[] dlBytes = await http.GetByteArrayAsync("https://speed.cloudflare.com/__down?bytes=15000000", _cts.Token);
            dlSw.Stop();
            double dlMbps = (dlBytes.Length * 8.0 / 1_000_000.0) / Math.Max(0.05, dlSw.Elapsed.TotalSeconds);
            _metricsLabel.Text = $"Ping: {avgPing:0} ms (Jitter {jitter:0} ms)  |  Download: {dlMbps:0.0} Mbps  |  Upload: ...";

            _statusLabel.Text = "Testing Upload Speed...";
            byte[] payload = new byte[4 * 1024 * 1024];
            new Random(42).NextBytes(payload);
            var ulSw = Stopwatch.StartNew();
            await http.PostAsync("https://speed.cloudflare.com/__up", new ByteArrayContent(payload), _cts.Token);
            ulSw.Stop();
            double ulMbps = (payload.Length * 8.0 / 1_000_000.0) / Math.Max(0.05, ulSw.Elapsed.TotalSeconds);

            _statusLabel.Text = "Speed Test Complete";
            _metricsLabel.Text = $"Ping: {avgPing:0} ms  |  Download: {dlMbps:0.0} Mbps  |  Upload: {ulMbps:0.0} Mbps";
        }
        catch (Exception ex)
        {
            _statusLabel.Text = "Test Interrupted: " + ex.Message;
        }
        finally
        {
            _startBtn.Enabled = true;
        }
    }

    private static string GatherLocalNetworkSummary(string pubIp, string isp, string location)
    {
        string localIp = "Unavailable";
        string ifaceName = "Default";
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
        return $"Public IP : {pubIp}\r\nISP       : {isp}\r\nLocation  : {location}\r\nServer    : speed.cloudflare.com (Anycast Edge)\r\nLocal IP  : {localIp}\r\nInterface : {ifaceName}\r\nDevice/OS : {Environment.MachineName} · Windows {Environment.OSVersion.Version}";
    }
}

public sealed class SettingsAndUpdaterDialog : Form
{
    public SettingsAndUpdaterDialog(BrowserSettingsData settings, Action onApply)
    {
        Text = "Velto-Browser Settings, Proxy & GitHub Releases";
        Size = new Size(520, 430);
        StartPosition = FormStartPosition.CenterParent;
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;

        var darkChk = new CheckBox { Left = 22, Top = 20, Width = 300, Text = "Dark Mode Chrome", Checked = settings.DarkMode };
        var bmChk = new CheckBox { Left = 22, Top = 48, Width = 300, Text = "Show Bookmarks Bar", Checked = settings.ShowBookmarksBar };
        var adChk = new CheckBox { Left = 22, Top = 76, Width = 300, Text = "Enable Velto Ad & Tracker Blocker", Checked = settings.AdBlockerEnabled };
        var ytChk = new CheckBox { Left = 22, Top = 104, Width = 320, Text = "Enable YouTube Ad & Sponsor Skipper", Checked = settings.YouTubeAdBlockEnabled };
        var httpsChk = new CheckBox { Left = 22, Top = 132, Width = 300, Text = "HTTPS-Only Mode", Checked = settings.HttpsOnlyEnabled };

        var engineBox = new ComboBox { Left = 150, Top = 168, Width = 220, DropDownStyle = ComboBoxStyle.DropDownList };
        engineBox.Items.AddRange(Enum.GetNames(typeof(SearchEngineKind)));
        engineBox.SelectedItem = settings.SearchEngine.ToString();

        var proxyTxt = new TextBox
        {
            Left = 150,
            Top = 205,
            Width = 310,
            PlaceholderText = "http://host:port (optional)",
            Text = settings.CustomProxyAddress
        };

        var checkUpdateBtn = new Button { Left = 22, Top = 255, Width = 220, Height = 34, Text = "Check GitHub Releases (.exe)" };
        var updateInfoLbl = new Label { Left = 22, Top = 298, Width = 450, Height = 36, Text = "Repo: stalker-one/veltobrowserprivate" };

        var saveBtn = new Button { Left = 290, Top = 345, Width = 85, Text = "Save", DialogResult = DialogResult.OK };
        var cancelBtn = new Button { Left = 385, Top = 345, Width = 85, Text = "Cancel", DialogResult = DialogResult.Cancel };

        checkUpdateBtn.Click += async (_, _) =>
        {
            checkUpdateBtn.Enabled = false;
            updateInfoLbl.Text = "Checking latest GitHub release...";
            try
            {
                using var http = new HttpClient();
                http.DefaultRequestHeaders.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
                string json = await http.GetStringAsync("https://api.github.com/repos/stalker-one/veltobrowserprivate/releases/latest");
                using var doc = JsonDocument.Parse(json);
                string tag = doc.RootElement.TryGetProperty("tag_name", out var t) ? t.GetString() ?? "" : "";
                string? exeUrl = null;
                if (doc.RootElement.TryGetProperty("assets", out var assets))
                {
                    foreach (var a in assets.EnumerateArray())
                    {
                        string name = a.GetProperty("name").GetString() ?? "";
                        if (name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                        {
                            exeUrl = a.GetProperty("browser_download_url").GetString();
                            break;
                        }
                    }
                }
                updateInfoLbl.Text = $"Latest release: {tag}" + (exeUrl != null ? " (Windows .exe available!)" : "");
                if (exeUrl != null && MessageBox.Show(this, $"Download latest {tag} Windows executable?", "Velto Update", MessageBoxButtons.YesNo) == DialogResult.Yes)
                {
                    Process.Start(new ProcessStartInfo(exeUrl) { UseShellExecute = true });
                }
            }
            catch (Exception ex)
            {
                updateInfoLbl.Text = "Release check failed: " + ex.Message;
            }
            finally
            {
                checkUpdateBtn.Enabled = true;
            }
        };

        Controls.AddRange(new Control[]
        {
            darkChk, bmChk, adChk, ytChk, httpsChk,
            new Label { Left = 22, Top = 171, Text = "Search Engine:", AutoSize = true }, engineBox,
            new Label { Left = 22, Top = 208, Text = "HTTP Proxy:", AutoSize = true }, proxyTxt,
            checkUpdateBtn, updateInfoLbl,
            saveBtn, cancelBtn
        });

        saveBtn.Click += (_, _) =>
        {
            settings.DarkMode = darkChk.Checked;
            settings.ShowBookmarksBar = bmChk.Checked;
            settings.AdBlockerEnabled = adChk.Checked;
            settings.YouTubeAdBlockEnabled = ytChk.Checked;
            settings.HttpsOnlyEnabled = httpsChk.Checked;
            if (Enum.TryParse<SearchEngineKind>(engineBox.SelectedItem?.ToString(), out var eng)) settings.SearchEngine = eng;
            settings.CustomProxyAddress = proxyTxt.Text.Trim();
            VeltoStorage.SaveSettings(settings);
            onApply();
        };
    }
}
