using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace VeltoBrowser.Windows;

public static class PasswordVaultManager
{
    private static string VaultPath => Path.Combine(VeltoStorage.AppDataDirectory, "vault.dat");
    private static string LockPath => Path.Combine(VeltoStorage.AppDataDirectory, "vault_lock.dat");
    private static string MetaPath => Path.Combine(VeltoStorage.AppDataDirectory, "vault_meta.json");

    private static readonly byte[] V2Magic = Encoding.ASCII.GetBytes("VLT2");
    private static readonly byte[] VaultKeyPurpose = Encoding.UTF8.GetBytes("VeltoVaultKeyV2");
    private static readonly byte[] LockPurpose = Encoding.UTF8.GetBytes("VeltoVaultPinV1");

    private static bool _pinVerifiedThisSession;

    private sealed class VaultMeta
    {
        public bool UseSystemLock { get; set; }
    }

    public static bool HasMasterPin => File.Exists(LockPath);

    public static bool UseSystemLock
    {
        get
        {
            try
            {
                if (!File.Exists(MetaPath)) return false;
                var meta = JsonSerializer.Deserialize<VaultMeta>(File.ReadAllText(MetaPath));
                return meta?.UseSystemLock == true;
            }
            catch
            {
                return false;
            }
        }
    }

    public static bool IsProtected => HasMasterPin || UseSystemLock;

    public static bool IsUnlocked => !IsProtected || _pinVerifiedThisSession;

    public static void SetUseSystemLock(bool enabled)
    {
        try
        {
            File.WriteAllText(MetaPath, JsonSerializer.Serialize(new VaultMeta { UseSystemLock = enabled }));
            if (enabled)
            {
                _pinVerifiedThisSession = true;
            }
        }
        catch
        {
            // Ignore transient metadata write failure
        }
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct CREDUI_INFO
    {
        public int cbSize;
        public IntPtr hwndParent;
        public string pszMessageText;
        public string pszCaptionText;
        public IntPtr hbmBanner;
    }

    [DllImport("credui.dll", CharSet = CharSet.Unicode)]
    private static extern int CredUIPromptForWindowsCredentialsW(
        ref CREDUI_INFO creditUR,
        int authError,
        ref uint authPackage,
        IntPtr inAuthBuffer,
        uint inAuthBufferSize,
        out IntPtr outAuthBuffer,
        out uint outAuthBufferSize,
        ref bool save,
        int flags);

    public static bool VerifySystemLock(IntPtr ownerHwnd, string caption = "Velto-Browser Password Vault", string message = "Verify with Windows Hello, PIN, or account password to access saved passwords.")
    {
        try
        {
            var info = new CREDUI_INFO
            {
                cbSize = Marshal.SizeOf<CREDUI_INFO>(),
                hwndParent = ownerHwnd,
                pszCaptionText = caption,
                pszMessageText = message,
                hbmBanner = IntPtr.Zero
            };
            uint authPkg = 0;
            bool save = false;
            const int CREDUIWIN_GENERIC = 0x1;
            const int CREDUIWIN_ENUMERATE_CURRENT_USER = 0x200;
            int res = CredUIPromptForWindowsCredentialsW(
                ref info,
                0,
                ref authPkg,
                IntPtr.Zero,
                0,
                out IntPtr outBuf,
                out uint _,
                ref save,
                CREDUIWIN_GENERIC | CREDUIWIN_ENUMERATE_CURRENT_USER);
            if (outBuf != IntPtr.Zero)
            {
                Marshal.FreeCoTaskMem(outBuf);
            }
            if (res == 0)
            {
                _pinVerifiedThisSession = true;
                return true;
            }
            return false;
        }
        catch
        {
            return false;
        }
    }

    public static bool UnlockWithSystemLock(IntPtr ownerHwnd)
    {
        if (!UseSystemLock && !HasMasterPin)
        {
            _pinVerifiedThisSession = true;
            return true;
        }
        return VerifySystemLock(ownerHwnd);
    }

    public static bool SetMasterPin(string pin)
    {
        if (string.IsNullOrWhiteSpace(pin) || pin.Trim().Length < 4) return false;
        string clean = pin.Trim();
        byte[] salt = RandomNumberGenerator.GetBytes(16);
        byte[] hash = Rfc2898DeriveBytes.Pbkdf2(clean, salt, 120_000, HashAlgorithmName.SHA256, 32);
        byte[] blob = new byte[48];
        Buffer.BlockCopy(salt, 0, blob, 0, 16);
        Buffer.BlockCopy(hash, 0, blob, 16, 32);
        try
        {
            byte[] protectedBlob = ProtectedData.Protect(blob, LockPurpose, DataProtectionScope.CurrentUser);
            File.WriteAllBytes(LockPath, protectedBlob);
            _pinVerifiedThisSession = true;
            return true;
        }
        catch
        {
            return false;
        }
        finally
        {
            Array.Clear(salt);
            Array.Clear(hash);
            Array.Clear(blob);
        }
    }

    public static bool UnlockWithPin(string pin)
    {
        if (!HasMasterPin)
        {
            _pinVerifiedThisSession = true;
            return true;
        }
        if (string.IsNullOrWhiteSpace(pin)) return false;
        string clean = pin.Trim();
        try
        {
            byte[] protectedBlob = File.ReadAllBytes(LockPath);
            byte[] blob = ProtectedData.Unprotect(protectedBlob, LockPurpose, DataProtectionScope.CurrentUser);
            if (blob.Length != 48) return false;

            byte[] salt = new byte[16];
            byte[] expectedHash = new byte[32];
            Buffer.BlockCopy(blob, 0, salt, 0, 16);
            Buffer.BlockCopy(blob, 16, expectedHash, 0, 32);

            byte[] actualHash = Rfc2898DeriveBytes.Pbkdf2(clean, salt, 120_000, HashAlgorithmName.SHA256, 32);
            bool ok = CryptographicOperations.FixedTimeEquals(actualHash, expectedHash);
            Array.Clear(blob);
            Array.Clear(salt);
            Array.Clear(expectedHash);
            Array.Clear(actualHash);

            if (ok) _pinVerifiedThisSession = true;
            return ok;
        }
        catch
        {
            return false;
        }
    }

    public static void LockVault()
    {
        if (IsProtected)
        {
            _pinVerifiedThisSession = false;
        }
    }

    public static bool RemoveMasterPin(string currentPin)
    {
        if (!HasMasterPin) return true;
        if (!UnlockWithPin(currentPin)) return false;
        try
        {
            if (File.Exists(LockPath)) File.Delete(LockPath);
            _pinVerifiedThisSession = true;
            return true;
        }
        catch
        {
            return false;
        }
    }

    public static List<SavedPasswordEntry> LoadPasswords()
    {
        try
        {
            if (!File.Exists(VaultPath)) return new List<SavedPasswordEntry>();
            byte[] raw = File.ReadAllBytes(VaultPath);
            if (raw.Length > 4 && raw.AsSpan(0, 4).SequenceEqual(V2Magic))
            {
                return DecryptV2(raw);
            }

            // Legacy DPAPI v1 transparent migration -> upgrade cleanly to AES-256-GCM + DPAPI
            byte[] plainBytes = ProtectedData.Unprotect(raw, null, DataProtectionScope.CurrentUser);
            string json = Encoding.UTF8.GetString(plainBytes);
            var migrated = JsonSerializer.Deserialize<List<SavedPasswordEntry>>(json) ?? new List<SavedPasswordEntry>();
            if (migrated.Count > 0)
            {
                SavePasswords(migrated);
            }
            return migrated;
        }
        catch
        {
            return new List<SavedPasswordEntry>();
        }
    }

    public static void SavePasswords(List<SavedPasswordEntry> items)
    {
        byte[]? dek = null;
        byte[]? plainBytes = null;
        try
        {
            string json = JsonSerializer.Serialize(items);
            plainBytes = Encoding.UTF8.GetBytes(json);

            dek = RandomNumberGenerator.GetBytes(32);
            byte[] nonce = RandomNumberGenerator.GetBytes(12);
            byte[] cipher = new byte[plainBytes.Length];
            byte[] tag = new byte[16];

            using (var gcm = new AesGcm(dek, 16))
            {
                gcm.Encrypt(nonce, plainBytes, cipher, tag, V2Magic);
            }

            byte[] wrappedKey = ProtectedData.Protect(dek, VaultKeyPurpose, DataProtectionScope.CurrentUser);
            using var ms = new MemoryStream();
            using var bw = new BinaryWriter(ms);
            bw.Write(V2Magic);
            bw.Write(wrappedKey.Length);
            bw.Write(wrappedKey);
            bw.Write(nonce);
            bw.Write(tag);
            bw.Write(cipher);
            bw.Flush();

            File.WriteAllBytes(VaultPath, ms.ToArray());
        }
        catch
        {
            // Never silently write unencrypted credentials to disk
        }
        finally
        {
            if (dek != null) Array.Clear(dek);
            if (plainBytes != null) Array.Clear(plainBytes);
        }
    }

    private static List<SavedPasswordEntry> DecryptV2(byte[] raw)
    {
        byte[]? dek = null;
        byte[]? plain = null;
        try
        {
            using var ms = new MemoryStream(raw);
            using var br = new BinaryReader(ms);
            byte[] magic = br.ReadBytes(4);
            if (!magic.AsSpan().SequenceEqual(V2Magic)) return new List<SavedPasswordEntry>();

            int wrappedLen = br.ReadInt32();
            if (wrappedLen <= 0 || wrappedLen > 8192) return new List<SavedPasswordEntry>();
            byte[] wrappedKey = br.ReadBytes(wrappedLen);
            byte[] nonce = br.ReadBytes(12);
            byte[] tag = br.ReadBytes(16);
            int cipherLen = (int)(ms.Length - ms.Position);
            if (cipherLen < 0) return new List<SavedPasswordEntry>();
            byte[] cipher = br.ReadBytes(cipherLen);

            dek = ProtectedData.Unprotect(wrappedKey, VaultKeyPurpose, DataProtectionScope.CurrentUser);
            plain = new byte[cipher.Length];
            using (var gcm = new AesGcm(dek, 16))
            {
                gcm.Decrypt(nonce, cipher, tag, plain, V2Magic);
            }

            string json = Encoding.UTF8.GetString(plain);
            return JsonSerializer.Deserialize<List<SavedPasswordEntry>>(json) ?? new List<SavedPasswordEntry>();
        }
        finally
        {
            if (dek != null) Array.Clear(dek);
            if (plain != null) Array.Clear(plain);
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
            function isVis(el) {{ return el && (el.offsetParent !== null || el.getClientRects().length > 0); }}
            function collectRoots(doc) {{
                var roots = [doc];
                var queue = [doc];
                while (queue.length > 0) {{
                    var cur = queue.shift();
                    var all = cur.querySelectorAll ? cur.querySelectorAll('*') : [];
                    for (var i = 0; i < all.length; i++) {{
                        if (all[i].shadowRoot) {{
                            roots.push(all[i].shadowRoot);
                            queue.push(all[i].shadowRoot);
                        }}
                    }}
                    if (cur === doc) {{
                        var frames = doc.querySelectorAll('iframe');
                        for (var f = 0; f < frames.length; f++) {{
                            try {{
                                if (frames[f].contentDocument) {{
                                    roots.push(frames[f].contentDocument);
                                    queue.push(frames[f].contentDocument);
                                }}
                            }} catch (_) {{}}
                        }}
                    }}
                }}
                return roots;
            }}
            var roots = collectRoots(document);
            function pick(sel) {{
                var found = [];
                for (var r = 0; r < roots.length; r++) {{
                    try {{
                        var list = roots[r].querySelectorAll(sel);
                        for (var i = 0; i < list.length; i++) found.push(list[i]);
                    }} catch (_) {{}}
                }}
                return found.find(isVis) || found[0] || null;
            }}
            function setVal(el, v) {{
                if (!el || !v) return;
                el.focus();
                var prev = el.value;
                var d = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (d && d.set) d.set.call(el, v); else el.value = v;
                var tracker = el._valueTracker;
                if (tracker && typeof tracker.setValue === 'function') tracker.setValue(prev);
                try {{ el.dispatchEvent(new InputEvent('input', {{ bubbles: true, cancelable: true, inputType: 'insertText', data: v }})); }}
                catch (_) {{ el.dispatchEvent(new Event('input', {{ bubbles: true }})); }}
                el.dispatchEvent(new Event('change', {{ bubbles: true }}));
                el.dispatchEvent(new KeyboardEvent('keyup', {{ bubbles: true, key: 'a' }}));
                el.dispatchEvent(new Event('blur', {{ bubbles: true }}));
            }}
            var u = pick('input[autocomplete=""username""], input[autocomplete=""email""], input[type=""email""], input[name*=""user"" i], input[name*=""email"" i], input[name*=""login"" i], input[id*=""email"" i], input[id*=""user"" i], input[type=""text""]');
            var p = pick('input[type=""password""]');
            if (u) {{
                setVal(u, {userJson});
                try {{ if ({userJson}) sessionStorage.setItem('__velto_last_user', {userJson}); }} catch (_) {{}}
            }}
            if (p) setVal(p, {passJson});
            var pop = document.getElementById('velto-inline-autofill-bar');
            if (pop) pop.remove();
        }})();";
    }

    public static string BuildInlineAutofillBannerScript(string domain, List<SavedPasswordEntry> matches, bool vaultLocked, bool useSystemLock = false)
    {
        var items = vaultLocked
            ? Array.Empty<object>()
            : matches.Take(4).Select(m => (object)new { id = m.Id, user = m.Username, site = m.SiteName }).ToArray();
        string itemsJson = JsonSerializer.Serialize(items);
        string domainJson = JsonSerializer.Serialize(domain);
        string lockedJs = vaultLocked ? "true" : "false";
        string sysLockJs = useSystemLock ? "true" : "false";

        return $@"(function() {{
            if (document.getElementById('velto-inline-autofill-bar')) return;
            var host = document.createElement('div');
            host.id = 'velto-inline-autofill-bar';
            host.style.cssText = 'position:fixed;right:18px;top:16px;z-index:2147483647;font-family:Segoe UI,system-ui,sans-serif;';
            var shadow = host.attachShadow({{ mode: 'closed' }});
            var items = {itemsJson};
            var locked = {lockedJs};
            var useSysLock = {sysLockJs};
            var domain = {domainJson};
            var box = document.createElement('div');
            box.style.cssText = 'background:#111827;color:#f8fafc;border:1px solid rgba(56,189,248,0.42);border-radius:14px;padding:10px 12px;box-shadow:0 16px 38px rgba(0,0,0,0.45);min-width:240px;max-width:320px;';
            var hdr = document.createElement('div');
            hdr.style.cssText = 'display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:8px;font-size:12px;font-weight:700;color:#38bdf8;';
            hdr.textContent = locked ? ('Vault Locked (' + domain + ')') : ('Velto Vault · ' + domain);
            var cls = document.createElement('button');
            cls.textContent = '✕';
            cls.style.cssText = 'background:transparent;border:none;color:#94a3b8;cursor:pointer;font-size:13px;padding:0 4px;';
            cls.onclick = function() {{ host.remove(); }};
            hdr.appendChild(cls);
            box.appendChild(hdr);
            if (locked) {{
                if (useSysLock) {{
                    var sb = document.createElement('button');
                    sb.textContent = 'Unlock with Windows Lock';
                    sb.style.cssText = 'width:100%;border:none;border-radius:9px;padding:8px 10px;background:linear-gradient(135deg,#2563eb,#06b6d4);color:#fff;font-weight:700;font-size:12px;cursor:pointer;margin-bottom:6px;';
                    sb.onclick = function() {{
                        window.chrome && window.chrome.webview && window.chrome.webview.postMessage(JSON.stringify({{ type: 'velto_pw_unlock_system' }}));
                        host.remove();
                    }};
                    box.appendChild(sb);
                }}
                var ub = document.createElement('button');
                ub.textContent = useSysLock ? 'Open Password Vault' : 'Unlock Vault PIN to Autofill';
                ub.style.cssText = 'width:100%;border:none;border-radius:9px;padding:8px 10px;background:' + (useSysLock ? 'rgba(30,41,59,0.95)' : 'linear-gradient(135deg,#2563eb,#06b6d4)') + ';color:#fff;font-weight:700;font-size:12px;cursor:pointer;';
                ub.onclick = function() {{
                    window.chrome && window.chrome.webview && window.chrome.webview.postMessage(JSON.stringify({{ type: 'velto_nav', url: 'velto://passwords' }}));
                    host.remove();
                }};
                box.appendChild(ub);
            }} else {{
                items.forEach(function(it) {{
                    var btn = document.createElement('button');
                    btn.style.cssText = 'width:100%;text-align:left;border:1px solid rgba(255,255,255,0.12);border-radius:9px;padding:7px 10px;margin-top:5px;background:rgba(30,41,59,0.9);color:#f8fafc;cursor:pointer;display:flex;justify-content:space-between;align-items:center;font-size:12px;';
                    var u = document.createElement('span');
                    u.textContent = it.user || it.site;
                    u.style.cssText = 'font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;';
                    var tag = document.createElement('span');
                    tag.textContent = 'Autofill';
                    tag.style.cssText = 'color:#34d399;font-weight:700;margin-left:8px;';
                    btn.appendChild(u);
                    btn.appendChild(tag);
                    btn.onclick = function() {{
                        window.chrome && window.chrome.webview && window.chrome.webview.postMessage(JSON.stringify({{ type: 'velto_pw_autofill_pick', id: it.id }}));
                        host.remove();
                    }};
                    box.appendChild(btn);
                }});
            }}
            shadow.appendChild(box);
            (document.body || document.documentElement).appendChild(host);
            setTimeout(function() {{ if (host.parentNode) host.remove(); }}, 9000);
        }})();";
    }

    public const string PasswordCaptureScript = @"(function() {
        if (window.__veltoPwHookInstalled) return;
        window.__veltoPwHookInstalled = true;
        var lastFocusPost = 0;
        var USER_SEL = 'input[autocomplete=""username""], input[autocomplete=""email""], input[type=""email""], input[name*=""user"" i], input[name*=""email"" i], input[name*=""login"" i], input[id*=""email"" i], input[id*=""user"" i], input[type=""text""]';
        function isUserField(el) {
            if (!el || el.tagName !== 'INPUT') return false;
            var t = (el.type || '').toLowerCase();
            if (t === 'password' || t === 'hidden' || t === 'submit' || t === 'button' || t === 'checkbox' || t === 'radio') return false;
            var ac = (el.autocomplete || '').toLowerCase();
            var nm = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '')).toLowerCase();
            return t === 'email' || ac === 'username' || ac === 'email' || nm.indexOf('email') >= 0 || nm.indexOf('user') >= 0 || nm.indexOf('login') >= 0 || nm.indexOf('phone') >= 0 || t === 'text';
        }
        function collectRoots(doc) {
            var roots = [doc];
            var q = [doc];
            while (q.length > 0) {
                var cur = q.shift();
                var all = cur.querySelectorAll ? cur.querySelectorAll('*') : [];
                for (var i = 0; i < all.length; i++) {
                    if (all[i].shadowRoot) { roots.push(all[i].shadowRoot); q.push(all[i].shadowRoot); }
                }
                if (cur === doc) {
                    var frames = doc.querySelectorAll('iframe');
                    for (var f = 0; f < frames.length; f++) {
                        try { if (frames[f].contentDocument) { roots.push(frames[f].contentDocument); q.push(frames[f].contentDocument); } } catch (_) {}
                    }
                }
            }
            return roots;
        }
        function saveLastUser(val) {
            var v = (val || '').trim();
            if (v && v.length < 256) {
                try { sessionStorage.setItem('__velto_last_user', v); } catch (_) {}
            }
        }
        function reportCreds(root) {
            var roots = root && root !== document ? [root].concat(collectRoots(document)) : collectRoots(document);
            var pwEl = null;
            var userVal = '';
            for (var r = 0; r < roots.length; r++) {
                try {
                    if (!pwEl) {
                        var p = roots[r].querySelector('input[type=""password""]');
                        if (p && p.value) pwEl = p;
                    }
                    if (!userVal) {
                        var u = roots[r].querySelector(USER_SEL);
                        if (u && u.value && u.value.trim()) userVal = u.value.trim();
                    }
                } catch (_) {}
            }
            if (!pwEl || !pwEl.value) return;
            if (!userVal) {
                try { userVal = sessionStorage.getItem('__velto_last_user') || ''; } catch (_) {}
            }
            if (userVal) saveLastUser(userVal);
            if (window.chrome && window.chrome.webview) {
                window.chrome.webview.postMessage(JSON.stringify({
                    type: 'velto_pw_capture',
                    username: userVal,
                    password: pwEl.value,
                    url: location.href
                }));
            }
        }
        document.addEventListener('input', function(e) {
            if (isUserField(e.target)) saveLastUser(e.target.value);
        }, true);
        document.addEventListener('change', function(e) {
            if (isUserField(e.target)) saveLastUser(e.target.value);
        }, true);
        document.addEventListener('blur', function(e) {
            if (isUserField(e.target)) saveLastUser(e.target.value);
        }, true);
        document.addEventListener('focusin', function(e) {
            var el = e.target;
            if (!el || el.tagName !== 'INPUT') return;
            var t = (el.type || '').toLowerCase();
            var ac = (el.autocomplete || '').toLowerCase();
            var nm = ((el.name || '') + ' ' + (el.id || '')).toLowerCase();
            var isLoginField = t === 'password' || t === 'email' || ac === 'username' || ac === 'email' || ac === 'current-password' || nm.indexOf('user') >= 0 || nm.indexOf('login') >= 0 || nm.indexOf('email') >= 0;
            if (!isLoginField) return;
            var now = Date.now();
            if (now - lastFocusPost < 1200) return;
            lastFocusPost = now;
            if (window.chrome && window.chrome.webview) {
                window.chrome.webview.postMessage(JSON.stringify({
                    type: 'velto_pw_focus',
                    url: location.href,
                    isPassword: t === 'password'
                }));
            }
        }, true);
        document.addEventListener('submit', function(e) {
            try { reportCreds(e.target); } catch (_) {}
        }, true);
        document.addEventListener('click', function(e) {
            var btn = e.target && e.target.closest ? e.target.closest('button, input[type=""submit""]') : null;
            if (btn) {
                var u = (btn.form || document).querySelector(USER_SEL);
                if (u && u.value) saveLastUser(u.value);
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
