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
    private readonly VeltoThemePalette _palette;
    private readonly TextBox _searchBox = new() { PlaceholderText = "Search websites, usernames, or notes...", Dock = DockStyle.Fill };
    private readonly ListView _listView = new()
    {
        View = View.Details,
        FullRowSelect = true,
        GridLines = false,
        Dock = DockStyle.Fill
    };
    private readonly Label _healthLabel = new()
    {
        AutoSize = true,
        Tag = "preserve_color",
        Font = new Font("Segoe UI", 9.5f, FontStyle.Bold)
    };
    private bool _revealPasswords;

    public PasswordManagerDialog(List<SavedPasswordEntry> passwords, VeltoThemePalette palette)
    {
        _passwords = passwords;
        _palette = palette;
        Text = "Velto Password Manager (DPAPI Encrypted)";
        Size = new Size(880, 560);
        MinimumSize = new Size(640, 420);
        StartPosition = FormStartPosition.CenterParent;
        Padding = new Padding(14);

        var root = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, RowCount = 4 };
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize)); // Toolbar
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize)); // Health banner
        root.RowStyles.Add(new RowStyle(SizeType.Percent, 100f)); // List
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize)); // Bottom actions

        var topGrid = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, RowCount = 1, AutoSize = true, Margin = new Padding(0, 0, 0, 8) };
        topGrid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));
        topGrid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));

        var searchWrap = new Panel { Dock = DockStyle.Fill, Padding = new Padding(0, 3, 10, 0), Height = 32 };
        searchWrap.Controls.Add(_searchBox);

        var topButtons = new FlowLayoutPanel { AutoSize = true, WrapContents = true, Margin = Padding.Empty };
        var addBtn = new Button { Text = "Add Password", AutoSize = true, Height = 30, Tag = "primary" };
        var genBtn = new Button { Text = "Generator", AutoSize = true, Height = 30 };
        var importBtn = new Button { Text = "Import CSV", AutoSize = true, Height = 30 };
        var exportBtn = new Button { Text = "Export CSV", AutoSize = true, Height = 30 };
        var revealChk = new CheckBox { Text = "Show Passwords", AutoSize = true, Margin = new Padding(8, 6, 0, 0) };
        topButtons.Controls.AddRange(new Control[] { addBtn, genBtn, importBtn, exportBtn, revealChk });

        topGrid.Controls.Add(searchWrap, 0, 0);
        topGrid.Controls.Add(topButtons, 1, 0);

        var healthBar = new Panel { Dock = DockStyle.Fill, AutoSize = true, Padding = new Padding(2, 2, 2, 8) };
        healthBar.Controls.Add(_healthLabel);

        _listView.Columns.Add("Website", 160);
        _listView.Columns.Add("URL", 210);
        _listView.Columns.Add("Username", 170);
        _listView.Columns.Add("Password", 140);
        _listView.Columns.Add("Strength", 90);
        VeltoThemePalette.BindProportionalColumns(_listView, 0.20, 0.28, 0.22, 0.18, 0.12);

        var bottomBar = new FlowLayoutPanel
        {
            Dock = DockStyle.Fill,
            AutoSize = true,
            WrapContents = true,
            Padding = new Padding(0, 10, 0, 0)
        };
        var copyUserBtn = new Button { Text = "Copy Username", AutoSize = true, Height = 32 };
        var copyPassBtn = new Button { Text = "Copy Password", AutoSize = true, Height = 32 };
        var editBtn = new Button { Text = "Edit", AutoSize = true, Height = 32 };
        var deleteBtn = new Button { Text = "Delete", AutoSize = true, Height = 32, Tag = "danger" };
        bottomBar.Controls.AddRange(new Control[] { copyUserBtn, copyPassBtn, editBtn, deleteBtn });

        root.Controls.Add(topGrid, 0, 0);
        root.Controls.Add(healthBar, 0, 1);
        root.Controls.Add(_listView, 0, 2);
        root.Controls.Add(bottomBar, 0, 3);
        Controls.Add(root);

        VeltoThemePalette.StyleDialog(this, _palette);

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
        _listView.DoubleClick += (_, _) =>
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

    private SavedPasswordEntry? SelectedEntry() => _listView.SelectedItems.Count > 0 ? _listView.SelectedItems[0].Tag as SavedPasswordEntry : null;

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
        _healthLabel.ForeColor = weakCount > 0 ? _palette.Amber : _palette.Emerald;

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
            Size = new Size(480, 340),
            MinimumSize = new Size(400, 310),
            StartPosition = FormStartPosition.CenterParent,
            MaximizeBox = false,
            Padding = new Padding(16)
        };

        var grid = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 3, RowCount = 6 };
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));

        var siteTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.SiteName ?? "" };
        var urlTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.SiteUrl ?? "" };
        var userTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.Username ?? "" };
        var passTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.Password ?? "" };
        var genBtn = new Button { Text = "Generate", AutoSize = true, Height = 26 };
        var notesTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.Notes ?? "" };

        grid.Controls.Add(new Label { Text = "Site Name:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 0);
        grid.Controls.Add(siteTxt, 1, 0);
        grid.SetColumnSpan(siteTxt, 2);

        grid.Controls.Add(new Label { Text = "URL:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 1);
        grid.Controls.Add(urlTxt, 1, 1);
        grid.SetColumnSpan(urlTxt, 2);

        grid.Controls.Add(new Label { Text = "Username:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 2);
        grid.Controls.Add(userTxt, 1, 2);
        grid.SetColumnSpan(userTxt, 2);

        grid.Controls.Add(new Label { Text = "Password:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 3);
        grid.Controls.Add(passTxt, 1, 3);
        grid.Controls.Add(genBtn, 2, 3);

        grid.Controls.Add(new Label { Text = "Notes:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 4);
        grid.Controls.Add(notesTxt, 1, 4);
        grid.SetColumnSpan(notesTxt, 2);

        var actions = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.RightToLeft, AutoSize = true, Padding = new Padding(0, 12, 0, 0) };
        var saveBtn = new Button { Text = "Save", AutoSize = true, Height = 32, DialogResult = DialogResult.OK, Tag = "primary" };
        var cancelBtn = new Button { Text = "Cancel", AutoSize = true, Height = 32, DialogResult = DialogResult.Cancel };
        actions.Controls.AddRange(new Control[] { cancelBtn, saveBtn });
        grid.Controls.Add(actions, 0, 5);
        grid.SetColumnSpan(actions, 3);

        genBtn.Click += (_, _) => passTxt.Text = PasswordVaultManager.GenerateStrongPassword(16);
        dlg.Controls.Add(grid);
        dlg.AcceptButton = saveBtn;
        VeltoThemePalette.StyleDialog(dlg, _palette);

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
    private readonly VeltoThemePalette _palette;
    private readonly Action<string> _openUrl;
    private readonly ListView _listView = new()
    {
        View = View.Details,
        FullRowSelect = true,
        CheckBoxes = true,
        GridLines = false,
        Dock = DockStyle.Fill
    };

    public ExtensionsManagerDialog(List<BrowserExtensionEntry> extensions, VeltoThemePalette palette, Action<string> openUrl)
    {
        _extensions = extensions;
        _palette = palette;
        _openUrl = openUrl;
        Text = "Velto Extensions (Chrome Web Store, .CRX/.ZIP & Custom JS/CSS)";
        Size = new Size(920, 540);
        MinimumSize = new Size(660, 400);
        StartPosition = FormStartPosition.CenterParent;
        Padding = new Padding(14);

        var root = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, RowCount = 3 };
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        root.RowStyles.Add(new RowStyle(SizeType.Percent, 100f));
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize));

        var topPanel = new FlowLayoutPanel { Dock = DockStyle.Fill, AutoSize = true, WrapContents = true, Padding = new Padding(0, 0, 0, 10) };
        var chromeUrlBtn = new Button { Text = "Add Chrome Ext (URL / ID)", AutoSize = true, Height = 32, Tag = "primary" };
        var importFileBtn = new Button { Text = "Import .zip / .crx / .user.js", AutoSize = true, Height = 32 };
        var customBtn = new Button { Text = "New Custom JS / CSS Ext", AutoSize = true, Height = 32 };
        var webStoreBtn = new Button { Text = "Open Chrome Web Store", AutoSize = true, Height = 32 };
        topPanel.Controls.AddRange(new Control[] { chromeUrlBtn, importFileBtn, customBtn, webStoreBtn });

        _listView.Columns.Add("On", 48);
        _listView.Columns.Add("Extension Name", 220);
        _listView.Columns.Add("Version", 70);
        _listView.Columns.Add("Source", 130);
        _listView.Columns.Add("Match Pattern", 150);
        _listView.Columns.Add("Description", 250);
        VeltoThemePalette.BindProportionalColumns(_listView, 0.06, 0.25, 0.09, 0.15, 0.16, 0.29);

        var bottomBar = new FlowLayoutPanel { Dock = DockStyle.Fill, AutoSize = true, WrapContents = true, Padding = new Padding(0, 10, 0, 0) };
        var editBtn = new Button { Text = "Edit Custom JS / CSS", AutoSize = true, Height = 32 };
        var removeBtn = new Button { Text = "Uninstall Selected", AutoSize = true, Height = 32, Tag = "danger" };
        bottomBar.Controls.AddRange(new Control[] { editBtn, removeBtn });

        root.Controls.Add(topPanel, 0, 0);
        root.Controls.Add(_listView, 0, 1);
        root.Controls.Add(bottomBar, 0, 2);
        Controls.Add(root);

        VeltoThemePalette.StyleDialog(this, _palette);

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
            Size = new Size(520, 190),
            MinimumSize = new Size(420, 180),
            StartPosition = FormStartPosition.CenterParent,
            MaximizeBox = false,
            Padding = new Padding(16)
        };
        var layout = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, RowCount = 3 };
        layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));

        var lbl = new Label { Text = "Paste Chrome Web Store URL, 32-char Extension ID, or Userscript URL:", AutoSize = true, Margin = new Padding(0, 0, 0, 8) };
        var inputTxt = new TextBox
        {
            Dock = DockStyle.Fill,
            PlaceholderText = "https://chromewebstore.google.com/detail/... or Extension ID"
        };
        var actions = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.RightToLeft, AutoSize = true, Padding = new Padding(0, 14, 0, 0) };
        var okBtn = new Button { Text = "Install", AutoSize = true, Height = 32, DialogResult = DialogResult.OK, Tag = "primary" };
        var cancelBtn = new Button { Text = "Cancel", AutoSize = true, Height = 32, DialogResult = DialogResult.Cancel };
        actions.Controls.AddRange(new Control[] { cancelBtn, okBtn });

        layout.Controls.Add(lbl, 0, 0);
        layout.Controls.Add(inputTxt, 0, 1);
        layout.Controls.Add(actions, 0, 2);
        dlg.Controls.Add(layout);
        dlg.AcceptButton = okBtn;
        VeltoThemePalette.StyleDialog(dlg, _palette);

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
            Size = new Size(620, 520),
            MinimumSize = new Size(480, 420),
            StartPosition = FormStartPosition.CenterParent,
            Padding = new Padding(16)
        };

        var grid = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, RowCount = 8 };
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));
        grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent, 58f));
        grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent, 42f));
        grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));

        var nameTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.Name ?? "" };
        var patternTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.UrlPattern ?? "*" };
        var descTxt = new TextBox { Dock = DockStyle.Fill, Text = existing?.Description ?? "Custom user extension" };
        var jsTxt = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 9.5f),
            Text = existing?.CustomJs ?? ""
        };
        var cssTxt = new TextBox
        {
            Dock = DockStyle.Fill,
            Multiline = true,
            ScrollBars = ScrollBars.Vertical,
            Font = new Font("Consolas", 9.5f),
            Text = existing?.CustomCss ?? ""
        };

        grid.Controls.Add(new Label { Text = "Name:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 0);
        grid.Controls.Add(nameTxt, 1, 0);
        grid.Controls.Add(new Label { Text = "URL Match:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 1);
        grid.Controls.Add(patternTxt, 1, 1);
        grid.Controls.Add(new Label { Text = "Description:", AutoSize = true, Anchor = AnchorStyles.Left }, 0, 2);
        grid.Controls.Add(descTxt, 1, 2);

        var jsLbl = new Label { Text = "JavaScript (runs on matching pages):", AutoSize = true, Padding = new Padding(0, 8, 0, 4) };
        grid.Controls.Add(jsLbl, 0, 3);
        grid.SetColumnSpan(jsLbl, 2);
        grid.Controls.Add(jsTxt, 0, 4);
        grid.SetColumnSpan(jsTxt, 2);

        var cssLbl = new Label { Text = "Custom CSS:", AutoSize = true, Padding = new Padding(0, 8, 0, 4) };
        grid.Controls.Add(cssLbl, 0, 5);
        grid.SetColumnSpan(cssLbl, 2);
        grid.Controls.Add(cssTxt, 0, 6);
        grid.SetColumnSpan(cssTxt, 2);

        var actions = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.RightToLeft, AutoSize = true, Padding = new Padding(0, 10, 0, 0) };
        var saveBtn = new Button { Text = "Save Extension", AutoSize = true, Height = 32, DialogResult = DialogResult.OK, Tag = "primary" };
        var cancelBtn = new Button { Text = "Cancel", AutoSize = true, Height = 32, DialogResult = DialogResult.Cancel };
        actions.Controls.AddRange(new Control[] { cancelBtn, saveBtn });
        grid.Controls.Add(actions, 0, 7);
        grid.SetColumnSpan(actions, 2);

        dlg.Controls.Add(grid);
        VeltoThemePalette.StyleDialog(dlg, _palette);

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
        GridLines = false,
        Dock = DockStyle.Fill
    };
    private static readonly Dictionary<string, CancellationTokenSource> ActiveTokens = new();

    public DownloadsManagerDialog(List<DownloadRecord> downloads, VeltoThemePalette palette)
    {
        _downloads = downloads;
        Text = "Velto Turbo Downloads (Pausable & Local File Manager)";
        Size = new Size(840, 500);
        MinimumSize = new Size(600, 380);
        StartPosition = FormStartPosition.CenterParent;
        Padding = new Padding(14);

        var root = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 1, RowCount = 3 };
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        root.RowStyles.Add(new RowStyle(SizeType.Percent, 100f));
        root.RowStyles.Add(new RowStyle(SizeType.AutoSize));

        var topGrid = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 3, RowCount = 1, AutoSize = true, Margin = new Padding(0, 0, 0, 10) };
        topGrid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));
        topGrid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
        topGrid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));

        var urlTxt = new TextBox { Dock = DockStyle.Fill, PlaceholderText = "Paste direct https:// file URL to download..." };
        var urlWrap = new Panel { Dock = DockStyle.Fill, Padding = new Padding(0, 3, 8, 0), Height = 30 };
        urlWrap.Controls.Add(urlTxt);
        var downloadBtn = new Button { Text = "Download", AutoSize = true, Height = 30, Tag = "primary" };
        var refreshBtn = new Button { Text = "Refresh", AutoSize = true, Height = 30 };
        topGrid.Controls.Add(urlWrap, 0, 0);
        topGrid.Controls.Add(downloadBtn, 1, 0);
        topGrid.Controls.Add(refreshBtn, 2, 0);

        _listView.Columns.Add("File Name", 220);
        _listView.Columns.Add("Progress", 140);
        _listView.Columns.Add("Status", 100);
        _listView.Columns.Add("Speed", 100);
        _listView.Columns.Add("Local Path", 220);
        VeltoThemePalette.BindProportionalColumns(_listView, 0.27, 0.17, 0.13, 0.13, 0.30);

        var bottomBar = new FlowLayoutPanel { Dock = DockStyle.Fill, AutoSize = true, WrapContents = true, Padding = new Padding(0, 10, 0, 0) };
        var pauseResumeBtn = new Button { Text = "Pause / Resume", AutoSize = true, Height = 32, Tag = "primary" };
        var openBtn = new Button { Text = "Open File", AutoSize = true, Height = 32 };
        var folderBtn = new Button { Text = "Open Folder", AutoSize = true, Height = 32 };
        var deleteBtn = new Button { Text = "Delete from PC", AutoSize = true, Height = 32, Tag = "danger" };
        bottomBar.Controls.AddRange(new Control[] { pauseResumeBtn, openBtn, folderBtn, deleteBtn });

        root.Controls.Add(topGrid, 0, 0);
        root.Controls.Add(_listView, 0, 1);
        root.Controls.Add(bottomBar, 0, 2);
        Controls.Add(root);

        VeltoThemePalette.StyleDialog(this, palette);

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
        string? selectedId = Selected()?.Id;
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
            if (selectedId == d.Id) item.Selected = true;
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
    private readonly Label _statusLabel = new() { AutoSize = true, Font = new Font("Segoe UI", 11.5f, FontStyle.Bold) };
    private readonly Label _metricsLabel = new() { AutoSize = true, Font = new Font("Segoe UI", 10.5f, FontStyle.Bold), Tag = "preserve_color" };
    private readonly Label _detailsLabel = new() { AutoSize = true, Font = new Font("Consolas", 9.5f), Tag = "muted" };
    private readonly Button _startBtn = new() { Text = "Run Native Speed Test", Width = 190, Height = 36, Tag = "primary" };
    private readonly VeltoThemePalette _palette;
    private CancellationTokenSource? _cts;

    public SpeedTestDialog(VeltoThemePalette palette)
    {
        _palette = palette;
        Text = "Velto Native Network Speed Test";
        Size = new Size(580, 420);
        MinimumSize = new Size(460, 360);
        StartPosition = FormStartPosition.CenterParent;
        MaximizeBox = false;
        Padding = new Padding(18);

        var layout = new TableLayoutPanel
        {
            Dock = DockStyle.Fill,
            RowCount = 4,
            ColumnCount = 1
        };
        layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        layout.RowStyles.Add(new RowStyle(SizeType.Percent, 100f));
        layout.RowStyles.Add(new RowStyle(SizeType.AutoSize));

        var detailsCard = new Panel { Dock = DockStyle.Fill, Padding = new Padding(12), Tag = "card", Margin = new Padding(0, 12, 0, 12) };
        _detailsLabel.Dock = DockStyle.Fill;
        detailsCard.Controls.Add(_detailsLabel);

        _metricsLabel.ForeColor = palette.Accent;
        _metricsLabel.Padding = new Padding(0, 8, 0, 0);

        layout.Controls.Add(_statusLabel, 0, 0);
        layout.Controls.Add(_metricsLabel, 0, 1);
        layout.Controls.Add(detailsCard, 0, 2);
        layout.Controls.Add(_startBtn, 0, 3);
        Controls.Add(layout);

        VeltoThemePalette.StyleDialog(this, palette);

        _statusLabel.Text = "Ready to test connection to Cloudflare Edge";
        _metricsLabel.Text = "Ping: -- ms   |   Download: -- Mbps   |   Upload: -- Mbps";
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
            _metricsLabel.Text = $"Ping: {avgPing:0} ms (Jitter {jitter:0} ms)   |   Download: {dlMbps:0.0} Mbps   |   Upload: ...";

            _statusLabel.Text = "Testing Upload Speed...";
            byte[] payload = new byte[4 * 1024 * 1024];
            new Random(42).NextBytes(payload);
            var ulSw = Stopwatch.StartNew();
            await http.PostAsync("https://speed.cloudflare.com/__up", new ByteArrayContent(payload), _cts.Token);
            ulSw.Stop();
            double ulMbps = (payload.Length * 8.0 / 1_000_000.0) / Math.Max(0.05, ulSw.Elapsed.TotalSeconds);

            _statusLabel.Text = "Speed Test Complete";
            _metricsLabel.ForeColor = _palette.Emerald;
            _metricsLabel.Text = $"Ping: {avgPing:0} ms   |   Download: {dlMbps:0.0} Mbps   |   Upload: {ulMbps:0.0} Mbps";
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
    public SettingsAndUpdaterDialog(BrowserSettingsData settings, VeltoThemePalette palette, Action onApply)
    {
        Text = "Velto-Browser Settings, Proxy & GitHub Releases";
        Size = new Size(560, 470);
        MinimumSize = new Size(460, 420);
        StartPosition = FormStartPosition.CenterParent;
        MaximizeBox = false;
        Padding = new Padding(18);

        var grid = new TableLayoutPanel { Dock = DockStyle.Fill, ColumnCount = 2, RowCount = 10 };
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 100f));

        var darkChk = new CheckBox { Text = "Dark Mode Chrome", Checked = settings.DarkMode, AutoSize = true, Margin = new Padding(0, 4, 0, 4) };
        var bmChk = new CheckBox { Text = "Show Bookmarks Bar", Checked = settings.ShowBookmarksBar, AutoSize = true, Margin = new Padding(0, 4, 0, 4) };
        var adChk = new CheckBox { Text = "Enable Velto Ad & Tracker Blocker", Checked = settings.AdBlockerEnabled, AutoSize = true, Margin = new Padding(0, 4, 0, 4) };
        var ytChk = new CheckBox { Text = "Enable YouTube Ad & Sponsor Skipper", Checked = settings.YouTubeAdBlockEnabled, AutoSize = true, Margin = new Padding(0, 4, 0, 4) };
        var httpsChk = new CheckBox { Text = "HTTPS-Only Mode", Checked = settings.HttpsOnlyEnabled, AutoSize = true, Margin = new Padding(0, 4, 0, 8) };

        var engineBox = new ComboBox { Dock = DockStyle.Fill, DropDownStyle = ComboBoxStyle.DropDownList };
        engineBox.Items.AddRange(Enum.GetNames(typeof(SearchEngineKind)));
        engineBox.SelectedItem = settings.SearchEngine.ToString();

        var proxyTxt = new TextBox
        {
            Dock = DockStyle.Fill,
            PlaceholderText = "http://host:port (optional)",
            Text = settings.CustomProxyAddress
        };

        var checkUpdateBtn = new Button { Text = "Check GitHub Releases (.exe)", AutoSize = true, Height = 34, Margin = new Padding(0, 12, 0, 4) };
        var updateInfoLbl = new Label { Text = "Repo: stalker-one/veltobrowserprivate", AutoSize = true, Tag = "muted", Margin = new Padding(0, 4, 0, 10) };

        grid.Controls.Add(darkChk, 0, 0); grid.SetColumnSpan(darkChk, 2);
        grid.Controls.Add(bmChk, 0, 1); grid.SetColumnSpan(bmChk, 2);
        grid.Controls.Add(adChk, 0, 2); grid.SetColumnSpan(adChk, 2);
        grid.Controls.Add(ytChk, 0, 3); grid.SetColumnSpan(ytChk, 2);
        grid.Controls.Add(httpsChk, 0, 4); grid.SetColumnSpan(httpsChk, 2);

        grid.Controls.Add(new Label { Text = "Search Engine:", AutoSize = true, Anchor = AnchorStyles.Left, Margin = new Padding(0, 6, 12, 6) }, 0, 5);
        grid.Controls.Add(engineBox, 1, 5);

        grid.Controls.Add(new Label { Text = "HTTP Proxy:", AutoSize = true, Anchor = AnchorStyles.Left, Margin = new Padding(0, 6, 12, 6) }, 0, 6);
        grid.Controls.Add(proxyTxt, 1, 6);

        grid.Controls.Add(checkUpdateBtn, 0, 7); grid.SetColumnSpan(checkUpdateBtn, 2);
        grid.Controls.Add(updateInfoLbl, 0, 8); grid.SetColumnSpan(updateInfoLbl, 2);

        var actions = new FlowLayoutPanel { Dock = DockStyle.Fill, FlowDirection = FlowDirection.RightToLeft, AutoSize = true, Padding = new Padding(0, 10, 0, 0) };
        var saveBtn = new Button { Text = "Save Settings", AutoSize = true, Height = 34, DialogResult = DialogResult.OK, Tag = "primary" };
        var cancelBtn = new Button { Text = "Cancel", AutoSize = true, Height = 34, DialogResult = DialogResult.Cancel };
        actions.Controls.AddRange(new Control[] { cancelBtn, saveBtn });
        grid.Controls.Add(actions, 0, 9);
        grid.SetColumnSpan(actions, 2);

        Controls.Add(grid);
        VeltoThemePalette.StyleDialog(this, palette);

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
