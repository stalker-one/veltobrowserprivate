using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace VeltoBrowser.Windows;

public static class PasswordVaultManager
{
    private static string VaultPath => Path.Combine(VeltoStorage.AppDataDirectory, "vault.dat");

    public static List<SavedPasswordEntry> LoadPasswords()
    {
        try
        {
            if (!File.Exists(VaultPath)) return new List<SavedPasswordEntry>();
            byte[] protectedBytes = File.ReadAllBytes(VaultPath);
            byte[] plainBytes = ProtectedData.Unprotect(protectedBytes, null, DataProtectionScope.CurrentUser);
            string json = Encoding.UTF8.GetString(plainBytes);
            return JsonSerializer.Deserialize<List<SavedPasswordEntry>>(json) ?? new List<SavedPasswordEntry>();
        }
        catch
        {
            return new List<SavedPasswordEntry>();
        }
    }

    public static void SavePasswords(List<SavedPasswordEntry> items)
    {
        try
        {
            string json = JsonSerializer.Serialize(items);
            byte[] plainBytes = Encoding.UTF8.GetBytes(json);
            byte[] protectedBytes = ProtectedData.Protect(plainBytes, null, DataProtectionScope.CurrentUser);
            File.WriteAllBytes(VaultPath, protectedBytes);
        }
        catch
        {
            // Ignore write error cleanly
        }
    }

    public static string NormalizeDomain(string urlOrHost)
    {
        string trimmed = urlOrHost.Trim();
        if (string.IsNullOrEmpty(trimmed)) return "";
        if (!trimmed.Contains("://")) trimmed = "https://" + trimmed;
        if (Uri.TryCreate(trimmed, UriKind.Absolute, out Uri? uri) && !string.IsNullOrEmpty(uri.Host))
        {
            string h = uri.Host.ToLowerInvariant();
            if (h.StartsWith("www.")) h = h[4..];
            if (h.StartsWith("m.")) h = h[2..];
            return h;
        }
        return urlOrHost.Trim().ToLowerInvariant();
    }

    public static List<SavedPasswordEntry> FindMatchingCredentials(List<SavedPasswordEntry> items, string pageUrl)
    {
        string domain = NormalizeDomain(pageUrl);
        if (string.IsNullOrEmpty(domain)) return new List<SavedPasswordEntry>();
        return items.Where(item =>
        {
            string saved = NormalizeDomain(string.IsNullOrWhiteSpace(item.SiteUrl) ? item.SiteName : item.SiteUrl);
            return !string.IsNullOrEmpty(saved) &&
                   (domain == saved || domain.EndsWith("." + saved) || saved.EndsWith("." + domain));
        }).ToList();
    }

    public static string GenerateStrongPassword(int length = 16, bool upper = true, bool digits = true, bool symbols = true)
    {
        const string lowerPool = "abcdefghijkmnopqrstuvwxyz";
        const string upperPool = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        const string digitPool = "23456789";
        const string symbolPool = "!@#$%^&*_-+=?";

        var pool = new StringBuilder(lowerPool);
        var required = new List<char> { lowerPool[RandomNumberGenerator.GetInt32(lowerPool.Length)] };
        if (upper) { pool.Append(upperPool); required.Add(upperPool[RandomNumberGenerator.GetInt32(upperPool.Length)]); }
        if (digits) { pool.Append(digitPool); required.Add(digitPool[RandomNumberGenerator.GetInt32(digitPool.Length)]); }
        if (symbols) { pool.Append(symbolPool); required.Add(symbolPool[RandomNumberGenerator.GetInt32(symbolPool.Length)]); }

        int len = Math.Clamp(length, 8, 32);
        char[] chars = new char[len];
        string all = pool.ToString();
        for (int i = 0; i < len; i++)
        {
            chars[i] = i < required.Count ? required[i] : all[RandomNumberGenerator.GetInt32(all.Length)];
        }
        for (int i = len - 1; i > 0; i--)
        {
            int swap = RandomNumberGenerator.GetInt32(i + 1);
            (chars[i], chars[swap]) = (chars[swap], chars[i]);
        }
        return new string(chars);
    }

    public static string PasswordStrengthLabel(string password)
    {
        int score = 0;
        if (password.Length >= 10) score++;
        if (password.Length >= 14) score++;
        if (password.Any(char.IsUpper) && password.Any(char.IsLower)) score++;
        if (password.Any(char.IsDigit)) score++;
        if (password.Any(c => !char.IsLetterOrDigit(c))) score++;
        return score switch
        {
            >= 4 => "Strong",
            >= 2 => "Fair",
            _ => "Weak"
        };
    }

    public static List<SavedPasswordEntry> ParseChromeCsv(string csvText)
    {
        var rows = ParseCsvRows(csvText);
        if (rows.Count == 0) return new List<SavedPasswordEntry>();

        var header = rows[0].Select(c => c.Trim().ToLowerInvariant()).ToList();
        bool hasHeader = header.Any(c => c == "url" || c == "username" || c == "password");
        var dataRows = hasHeader ? rows.Skip(1) : rows;

        int nameIdx = hasHeader ? Math.Max(0, header.IndexOf("name")) : 0;
        int urlIdx = hasHeader ? Math.Max(1, header.IndexOf("url")) : 1;
        int userIdx = hasHeader ? Math.Max(2, header.IndexOf("username")) : 2;
        int passIdx = hasHeader ? Math.Max(3, header.IndexOf("password")) : 3;
        int noteIdx = hasHeader ? Math.Max(4, header.IndexOf("note")) : 4;

        string now = DateTime.Now.ToString("MMM d, yyyy");
        var list = new List<SavedPasswordEntry>();
        foreach (var cols in dataRows)
        {
            string url = urlIdx < cols.Count ? cols[urlIdx].Trim() : "";
            string user = userIdx < cols.Count ? cols[userIdx].Trim() : "";
            string pass = passIdx < cols.Count ? cols[passIdx] : "";
            if (string.IsNullOrWhiteSpace(user) && string.IsNullOrWhiteSpace(pass)) continue;
            string name = nameIdx < cols.Count ? cols[nameIdx].Trim() : "";
            if (string.IsNullOrEmpty(name)) name = NormalizeDomain(url);
            if (string.IsNullOrEmpty(name)) name = "Saved Login";

            list.Add(new SavedPasswordEntry
            {
                SiteName = name,
                SiteUrl = string.IsNullOrEmpty(url) ? $"https://{name}" : url,
                Username = user,
                Password = pass,
                Notes = noteIdx < cols.Count ? cols[noteIdx].Trim() : "",
                UpdatedAt = now
            });
        }
        return list;
    }

    public static string ExportChromeCsv(List<SavedPasswordEntry> items)
    {
        var sb = new StringBuilder("name,url,username,password,note\n");
        foreach (var item in items)
        {
            sb.Append(CsvEscape(item.SiteName)).Append(',')
              .Append(CsvEscape(item.SiteUrl)).Append(',')
              .Append(CsvEscape(item.Username)).Append(',')
              .Append(CsvEscape(item.Password)).Append(',')
              .Append(CsvEscape(item.Notes)).Append('\n');
        }
        return sb.ToString();
    }

    public static string BuildAutofillScript(string username, string password)
    {
        string userJson = JsonSerializer.Serialize(username);
        string passJson = JsonSerializer.Serialize(password);
        return $@"(function() {{
            function setVal(el, v) {{
                if (!el) return;
                var d = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (d && d.set) d.set.call(el, v); else el.value = v;
                el.dispatchEvent(new Event('input', {{ bubbles: true }}));
                el.dispatchEvent(new Event('change', {{ bubbles: true }}));
            }}
            var u = document.querySelector('input[type=""email""], input[autocomplete=""username""], input[name*=""user"" i], input[name*=""email"" i], input[name*=""login"" i], input[type=""text""]');
            var p = document.querySelector('input[type=""password""]');
            setVal(u, {userJson});
            setVal(p, {passJson});
        }})();";
    }

    public const string PasswordCaptureScript = @"(function() {
        if (window.__veltoPwHookInstalled) return;
        window.__veltoPwHookInstalled = true;
        function reportCreds(root) {
            var scope = root || document;
            var pwEl = scope.querySelector('input[type=""password""]');
            if (!pwEl || !pwEl.value) return;
            var userEl = scope.querySelector('input[type=""email""], input[autocomplete=""username""], input[name*=""user"" i], input[name*=""email"" i], input[name*=""login"" i], input[type=""text""]');
            var username = userEl ? (userEl.value || '') : '';
            if (window.chrome && window.chrome.webview) {
                window.chrome.webview.postMessage(JSON.stringify({
                    type: 'velto_pw_capture',
                    username: username,
                    password: pwEl.value,
                    url: location.href
                }));
            }
        }
        document.addEventListener('submit', function(e) {
            try { reportCreds(e.target); } catch (_) {}
        }, true);
        document.addEventListener('click', function(e) {
            var btn = e.target && e.target.closest ? e.target.closest('button, input[type=""submit""]') : null;
            if (btn) {
                setTimeout(function() { try { reportCreds(btn.form || document); } catch (_) {} }, 120);
            }
        }, true);
    })();";

    private static string CsvEscape(string v)
    {
        string escaped = v.Replace("\"", "\"\"");
        return escaped.Contains(',') || escaped.Contains('"') || escaped.Contains('\n')
            ? $"\"{escaped}\""
            : escaped;
    }

    private static List<List<string>> ParseCsvRows(string input)
    {
        var rows = new List<List<string>>();
        var row = new List<string>();
        var field = new StringBuilder();
        bool inQuotes = false;
        string clean = input.TrimStart('\uFEFF');
        for (int i = 0; i < clean.Length; i++)
        {
            char ch = clean[i];
            if (inQuotes)
            {
                if (ch == '"')
                {
                    if (i + 1 < clean.Length && clean[i + 1] == '"') { field.Append('"'); i++; }
                    else inQuotes = false;
                }
                else field.Append(ch);
            }
            else if (ch == '"') inQuotes = true;
            else if (ch == ',') { row.Add(field.ToString()); field.Clear(); }
            else if (ch == '\r') { }
            else if (ch == '\n')
            {
                row.Add(field.ToString());
                field.Clear();
                if (row.Any(c => !string.IsNullOrWhiteSpace(c))) rows.Add(new List<string>(row));
                row.Clear();
            }
            else field.Append(ch);
        }
        if (field.Length > 0 || row.Count > 0)
        {
            row.Add(field.ToString());
            if (row.Any(c => !string.IsNullOrWhiteSpace(c))) rows.Add(row);
        }
        return rows;
    }
}
