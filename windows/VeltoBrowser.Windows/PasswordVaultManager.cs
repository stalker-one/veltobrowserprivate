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
    private static string ProfileVaultDirectory()
    {
        string dir = VeltoStorage.ProfileDataDirectory;
        if (VeltoStorage.ActiveProfileKey == "local_device")
        {
            MigrateLegacyVaultFilesToLocalProfile(dir);
        }
        return dir;
    }

    private static void MigrateLegacyVaultFilesToLocalProfile(string localProfileDir)
    {
        string[] files = { "vault.dat", "vault_lock.dat", "vault_meta.json" };
        foreach (string name in files)
        {
            try
            {
                string src = Path.Combine(VeltoStorage.AppDataDirectory, name);
                string dst = Path.Combine(localProfileDir, name);
                if (File.Exists(src) && !File.Exists(dst))
                {
                    File.Move(src, dst);
                }
            }
            catch
            {
                // Best-effort local migration
            }
        }
    }

    private static string VaultPath => Path.Combine(ProfileVaultDirectory(), "vault.dat");
    private static string LockPath => Path.Combine(ProfileVaultDirectory(), "vault_lock.dat");
    private static string MetaPath => Path.Combine(ProfileVaultDirectory(), "vault_meta.json");

    private static readonly byte[] V2Magic = Encoding.ASCII.GetBytes("VLT2");
    private static readonly byte[] VaultKeyPurpose = Encoding.UTF8.GetBytes("VeltoVaultKeyV2");
    private static readonly byte[] LockPurpose = Encoding.UTF8.GetBytes("VeltoVaultPinV1");

    private static bool _pinVerifiedThisSession;
    private static bool _helloVerifiedThisSession;
    private static string _unlockedProfileKey = "";
    private static bool _sysVerifyInFlight;
    private static long _lastSysVerifyCompletedTick;

    public static bool IsVerificationInProgress => _sysVerifyInFlight;

    public static bool HasVerifiedSystemLockThisSession =>
        _helloVerifiedThisSession &&
        string.Equals(_unlockedProfileKey, VeltoStorage.ActiveProfileKey, StringComparison.OrdinalIgnoreCase);

    public static void ResetSessionState(string? nextProfileKey = null)
    {
        if (!string.IsNullOrWhiteSpace(nextProfileKey) &&
            !string.IsNullOrWhiteSpace(_unlockedProfileKey) &&
            string.Equals(_unlockedProfileKey, VeltoStorage.SanitizeProfileKey(nextProfileKey), StringComparison.OrdinalIgnoreCase))
        {
            return;
        }
        _pinVerifiedThisSession = false;
        _helloVerifiedThisSession = false;
        _unlockedProfileKey = "";
    }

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
                _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
            }
            else if (!HasMasterPin)
            {
                _pinVerifiedThisSession = false;
                _helloVerifiedThisSession = false;
                _unlockedProfileKey = "";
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

    [DllImport("combase.dll", PreserveSig = true)]
    private static extern int WindowsCreateString(
        [MarshalAs(UnmanagedType.LPWStr)] string sourceString,
        int length,
        out IntPtr hstring);

    [DllImport("combase.dll", PreserveSig = true)]
    private static extern int WindowsDeleteString(IntPtr hstring);

    [DllImport("combase.dll", PreserveSig = true)]
    private static extern int RoGetActivationFactory(
        IntPtr activatableClassId,
        [In] ref Guid iid,
        [MarshalAs(UnmanagedType.IUnknown)] out object factory);

    [ComImport]
    [Guid("39E050C3-4E74-441A-8DC0-B81104DF949C")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IUserConsentVerifierInterop
    {
        [PreserveSig]
        int GetIids(out uint iidCount, out IntPtr iids);
        [PreserveSig]
        int GetRuntimeClassName(out IntPtr className);
        [PreserveSig]
        int GetTrustLevel(out int trustLevel);

        [PreserveSig]
        int RequestVerificationForWindowAsync(
            IntPtr appWindow,
            IntPtr message,
            [In] ref Guid riid,
            out IntPtr asyncOperation);
    }

    [ComImport]
    [Guid("00000036-0000-0000-C000-000000000046")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IAsyncInfoWinRt
    {
        [PreserveSig]
        int GetIids(out uint iidCount, out IntPtr iids);
        [PreserveSig]
        int GetRuntimeClassName(out IntPtr className);
        [PreserveSig]
        int GetTrustLevel(out int trustLevel);
        [PreserveSig]
        int get_Id(out uint id);
        [PreserveSig]
        int get_Status(out int status);
        [PreserveSig]
        int get_ErrorCode(out int errorCode);
        [PreserveSig]
        int Cancel();
        [PreserveSig]
        int Close();
    }

    [ComImport]
    [Guid("d391ed2c-8c48-5889-a568-417cb13618d1")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IAsyncOperationUserConsentVerificationResult
    {
        [PreserveSig]
        int GetIids(out uint iidCount, out IntPtr iids);
        [PreserveSig]
        int GetRuntimeClassName(out IntPtr className);
        [PreserveSig]
        int GetTrustLevel(out int trustLevel);
        [PreserveSig]
        int put_Completed(IntPtr handler);
        [PreserveSig]
        int get_Completed(out IntPtr handler);
        [PreserveSig]
        int GetResults(out int result);
    }

    private static (bool Handled, bool Verified, string Detail) TryVerifyWithWindowsHello(IntPtr ownerHwnd, string message)
    {
        IntPtr hClass = IntPtr.Zero;
        IntPtr hMessage = IntPtr.Zero;
        IntPtr asyncOpPtr = IntPtr.Zero;
        object? factoryObj = null;
        object? asyncObj = null;
        bool helloPromptAttempted = false;

        try
        {
            const string className = "Windows.Security.Credentials.UI.UserConsentVerifier";
            if (WindowsCreateString(className, className.Length, out hClass) != 0 || hClass == IntPtr.Zero)
            {
                return (false, false, "");
            }

            Guid interopIid = new("39E050C3-4E74-441A-8DC0-B81104DF949C");
            if (RoGetActivationFactory(hClass, ref interopIid, out factoryObj) != 0 ||
                factoryObj is not IUserConsentVerifierInterop interop)
            {
                return (false, false, "");
            }

            string msg = string.IsNullOrWhiteSpace(message)
                ? "Verify your identity to unlock the Velto Password Vault"
                : message;
            if (WindowsCreateString(msg, msg.Length, out hMessage) != 0)
            {
                return (false, false, "");
            }

            Guid opIid = new("d391ed2c-8c48-5889-a568-417cb13618d1");
            int hr = interop.RequestVerificationForWindowAsync(ownerHwnd, hMessage, ref opIid, out asyncOpPtr);
            if (hr != 0 || asyncOpPtr == IntPtr.Zero)
            {
                return (false, false, "");
            }

            helloPromptAttempted = true;
            asyncObj = Marshal.GetObjectForIUnknown(asyncOpPtr);
            if (asyncObj is not IAsyncInfoWinRt asyncInfo ||
                asyncObj is not IAsyncOperationUserConsentVerificationResult typedOp)
            {
                return (true, false, "Windows Hello verification interface mismatch");
            }

            var deadline = Environment.TickCount64 + 60_000;
            while (Environment.TickCount64 < deadline)
            {
                if (asyncInfo.get_Status(out int status) != 0) break;
                if (status != 0) break; // 0 = Started
                System.Windows.Forms.Application.DoEvents();
                System.Threading.Thread.Sleep(25);
            }

            if (asyncInfo.get_Status(out int finalStatus) != 0)
            {
                return (true, false, "Windows Hello status unavailable");
            }
            if (finalStatus == 2)
            {
                return (true, false, "Windows Hello verification cancelled");
            }
            if (finalStatus != 1)
            {
                return (true, false, "Windows Hello verification did not complete");
            }

            if (typedOp.GetResults(out int result) != 0)
            {
                return (true, false, "Windows Hello result could not be read");
            }

            return result switch
            {
                0 => (true, true, "Verified with Windows Hello"),
                6 => (true, false, "Windows Hello verification cancelled"),
                1 or 2 or 3 => (false, false, "Windows Hello unavailable — trying Windows credential prompt"),
                4 => (true, false, "Windows Hello biometric device is busy"),
                5 => (true, false, "Windows Hello verification retries exhausted"),
                _ => (true, false, "Windows Hello verification failed")
            };
        }
        catch
        {
            return helloPromptAttempted
                ? (true, false, "Windows Hello verification interrupted")
                : (false, false, "");
        }
        finally
        {
            try { (asyncObj as IAsyncInfoWinRt)?.Close(); } catch { }
            if (asyncOpPtr != IntPtr.Zero) Marshal.Release(asyncOpPtr);
            if (asyncObj != null && Marshal.IsComObject(asyncObj)) Marshal.ReleaseComObject(asyncObj);
            if (factoryObj != null && Marshal.IsComObject(factoryObj)) Marshal.ReleaseComObject(factoryObj);
            if (hMessage != IntPtr.Zero) WindowsDeleteString(hMessage);
            if (hClass != IntPtr.Zero) WindowsDeleteString(hClass);
        }
    }

    public static (bool Verified, string StatusMessage) VerifySystemLockDetailed(
        IntPtr ownerHwnd,
        string caption = "Velto-Browser Password Vault",
        string message = "Verify with Windows Hello, fingerprint, PIN, or Windows password to access saved passwords.")
    {
        if (_sysVerifyInFlight)
        {
            return (false, "Windows verification already in progress");
        }
        if (Environment.TickCount64 - _lastSysVerifyCompletedTick < 2000)
        {
            bool verifiedRecently = HasVerifiedSystemLockThisSession;
            return (verifiedRecently, verifiedRecently ? "Verified with Windows Hello" : "Verification just completed");
        }

        _sysVerifyInFlight = true;
        try
        {
            if (ownerHwnd != IntPtr.Zero)
            {
                var hello = TryVerifyWithWindowsHello(ownerHwnd, message);
                if (hello.Handled)
                {
                    if (hello.Verified)
                    {
                        _pinVerifiedThisSession = true;
                        _helloVerifiedThisSession = true;
                        _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
                    }
                    return (hello.Verified, hello.Detail);
                }
            }

            var info = new CREDUI_INFO
            {
                cbSize = Marshal.SizeOf<CREDUI_INFO>(),
                hwndParent = ownerHwnd,
                pszCaptionText = caption,
                pszMessageText = message,
                hbmBanner = IntPtr.Zero
            };
            const int CREDUIWIN_GENERIC = 0x1;
            const int CREDUIWIN_ENUMERATE_CURRENT_USER = 0x200;
            const int ERROR_CANCELLED = 1223;
            const int ERROR_INVALID_PARAMETER = 87;
            const int ERROR_NOT_FOUND = 1168;

            int PromptWithFlags(int flags)
            {
                uint authPkg = 0;
                bool save = false;
                int r = CredUIPromptForWindowsCredentialsW(
                    ref info,
                    0,
                    ref authPkg,
                    IntPtr.Zero,
                    0,
                    out IntPtr outBuf,
                    out uint _,
                    ref save,
                    flags);
                if (outBuf != IntPtr.Zero)
                {
                    Marshal.FreeCoTaskMem(outBuf);
                }
                return r;
            }

            int res = PromptWithFlags(CREDUIWIN_ENUMERATE_CURRENT_USER);
            if (res == ERROR_INVALID_PARAMETER || res == ERROR_NOT_FOUND)
            {
                res = PromptWithFlags(CREDUIWIN_GENERIC | CREDUIWIN_ENUMERATE_CURRENT_USER);
            }

            if (res == 0)
            {
                _pinVerifiedThisSession = true;
                _helloVerifiedThisSession = true;
                _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
                return (true, "Verified with Windows Security");
            }
            if (res == ERROR_CANCELLED)
            {
                return (false, "Windows Lock verification cancelled");
            }
            return (false, $"Windows Lock unavailable (code {res})");
        }
        catch (Exception ex)
        {
            return (false, $"Windows Lock error: {ex.Message}");
        }
        finally
        {
            _sysVerifyInFlight = false;
            _lastSysVerifyCompletedTick = Environment.TickCount64;
        }
    }

    public static bool VerifySystemLock(
        IntPtr ownerHwnd,
        string caption = "Velto-Browser Password Vault",
        string message = "Verify with Windows Hello, fingerprint, PIN, or Windows password to access saved passwords.")
        => VerifySystemLockDetailed(ownerHwnd, caption, message).Verified;

    public static (bool Verified, string StatusMessage) UnlockWithSystemLockDetailed(IntPtr ownerHwnd)
    {
        if (IsUnlocked || HasVerifiedSystemLockThisSession)
        {
            _pinVerifiedThisSession = true;
            _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
            return (true, "Vault already unlocked");
        }
        if (!UseSystemLock && !HasMasterPin)
        {
            _pinVerifiedThisSession = true;
            _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
            return (true, "Vault unlocked");
        }
        return VerifySystemLockDetailed(ownerHwnd);
    }

    public static bool UnlockWithSystemLock(IntPtr ownerHwnd) =>
        UnlockWithSystemLockDetailed(ownerHwnd).Verified;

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
            _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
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
            _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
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

            if (ok)
            {
                _pinVerifiedThisSession = true;
                _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
            }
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
            _helloVerifiedThisSession = false;
            _unlockedProfileKey = "";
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
            _unlockedProfileKey = VeltoStorage.ActiveProfileKey;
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
            function isVis(el) {{
                if (!el) return false;
                var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                return (el.offsetParent !== null || (r && r.width > 0 && r.height > 0)) && getComputedStyle(el).visibility !== 'hidden' && getComputedStyle(el).display !== 'none';
            }}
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
            function queryDeep(sel) {{
                var found = [];
                for (var r = 0; r < roots.length; r++) {{
                    try {{
                        var list = roots[r].querySelectorAll(sel);
                        for (var i = 0; i < list.length; i++) found.push(list[i]);
                    }} catch (_) {{}}
                }}
                return found;
            }}
            function isUsableText(el) {{
                if (!el || el.tagName !== 'INPUT' || el.disabled || el.readOnly) return false;
                var t = (el.type || 'text').toLowerCase();
                return t === 'text' || t === 'email' || t === 'tel' || t === 'url' || t === '';
            }}
            function modalRoot(el) {{
                return el && el.closest ? el.closest('[role=""dialog""],dialog,[aria-modal=""true""],[class*=""modal"" i],[class*=""dialog"" i]') : null;
            }}
            function inFooter(el) {{
                return !!(el && el.closest && el.closest('footer,[role=""contentinfo""],[class*=""footer"" i],[id*=""footer"" i]'));
            }}
            function labelText(el) {{
                var txt = '';
                try {{
                    if (el.labels && el.labels.length) {{
                        for (var i = 0; i < el.labels.length; i++) txt += ' ' + (el.labels[i].textContent || '');
                    }}
                    if (el.id) {{
                        var lbl = document.querySelector('label[for=""' + el.id.replace(/""/g, '\\""') + '""]');
                        if (lbl) txt += ' ' + (lbl.textContent || '');
                    }}
                    var wrap = el.parentElement;
                    if (wrap) txt += ' ' + (wrap.textContent || '').slice(0, 120);
                }} catch (_) {{}}
                return txt.toLowerCase();
            }}
            function fieldHint(el) {{
                return ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + labelText(el)).toLowerCase();
            }}
            var pwList = queryDeep('input[type=""password""], input[autocomplete=""current-password""], input[autocomplete=""new-password""]').filter(function(el) {{
                return !el.disabled && !el.readOnly;
            }});
            var pwEl = null;
            var bestPwScore = -9999;
            var lastActive = window.__veltoLastLoginEl || document.activeElement;
            for (var pi = 0; pi < pwList.length; pi++) {{
                var pe = pwList[pi];
                var ps = 0;
                if (isVis(pe)) ps += 100;
                if (pe === lastActive) ps += 120;
                if (modalRoot(pe)) ps += 80;
                if (!inFooter(pe)) ps += 40;
                var pr = pe.getBoundingClientRect ? pe.getBoundingClientRect() : null;
                if (pr && pr.top >= 0 && pr.bottom <= (window.innerHeight || 9999)) ps += 25;
                if (ps > bestPwScore) {{ bestPwScore = ps; pwEl = pe; }}
            }}
            function scoreUser(el, refPw) {{
                if (!isUsableText(el)) return -9999;
                var t = (el.type || 'text').toLowerCase();
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                var own = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                var hint = fieldHint(el);
                var s = 0;
                if (isVis(el)) s += 90; else s -= 80;
                if (el === lastActive) s += 110;
                if (ac === 'username' || ac === 'email') s += 65;
                if (t === 'email' || (el.getAttribute('inputmode') || '').toLowerCase() === 'email') s += 45;
                if (/user|username|email|e-mail|login|account|identifier|phone|mobile|uid|uname/.test(own)) s += 50;
                else if (/user|username|email|e-mail|login|account|identifier/.test(hint)) s += 30;
                if (/search|newsletter|subscribe|unsubscribe|coupon|promo|voucher|comment|captcha/.test(hint) && !/user|username|login|sign.?in/.test(own)) s -= 260;
                if (t === 'search' || el.getAttribute('role') === 'searchbox') s -= 300;
                if (refPw) {{
                    var pwInFooter = inFooter(refPw);
                    if (inFooter(el) && !pwInFooter) s -= 500;
                    if (refPw.form && el.form === refPw.form) s += 120;
                    var pm = modalRoot(refPw), um = modalRoot(el);
                    if (pm && um === pm) s += 110;
                    else if (pm && um !== pm) s -= 250;
                    try {{
                        if ((refPw.compareDocumentPosition(el) & 2) !== 0) s += 60;
                        var pr2 = refPw.getBoundingClientRect(), ur = el.getBoundingClientRect();
                        if (ur && pr2 && ur.top <= pr2.top + 8) {{
                            var dist = pr2.top - ur.bottom;
                            if (dist >= -10 && dist < 340) s += Math.max(10, 70 - Math.round(dist / 6));
                        }}
                    }} catch (_) {{}}
                }} else {{
                    if (inFooter(el) && el !== lastActive) s -= 320;
                    if (modalRoot(el)) s += 60;
                }}
                return s;
            }}
            var candidates = [];
            if (pwEl) {{
                if (pwEl.form) {{
                    var fi = pwEl.form.querySelectorAll('input');
                    for (var i = 0; i < fi.length; i++) if (isUsableText(fi[i])) candidates.push(fi[i]);
                }}
                if (candidates.length === 0) {{
                    var ancestor = pwEl.parentElement;
                    for (var depth = 0; depth < 8 && ancestor && ancestor !== document.body && ancestor !== document.documentElement; depth++) {{
                        var ai = ancestor.querySelectorAll('input');
                        var usable = [];
                        for (var j = 0; j < ai.length; j++) if (isUsableText(ai[j])) usable.push(ai[j]);
                        if (usable.length > 0) {{ candidates = usable; break; }}
                        ancestor = ancestor.parentElement;
                    }}
                }}
            }}
            if (candidates.length === 0) {{
                candidates = queryDeep('input').filter(isUsableText);
            }}
            var userEl = null;
            var bestUScore = -120;
            for (var ui = 0; ui < candidates.length; ui++) {{
                var sc = scoreUser(candidates[ui], pwEl);
                if (sc > bestUScore) {{ bestUScore = sc; userEl = candidates[ui]; }}
            }}
            function setVal(el, v) {{
                if (!el || !v) return false;
                try {{ el.focus({{ preventScroll: true }}); }} catch (_) {{ try {{ el.focus(); }} catch (__) {{}} }}
                var win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                var proto = (win.HTMLInputElement && win.HTMLInputElement.prototype) || window.HTMLInputElement.prototype;
                var prev = el.value;
                var d = Object.getOwnPropertyDescriptor(proto, 'value');
                if (d && d.set) d.set.call(el, v); else el.value = v;
                var tracker = el._valueTracker;
                if (tracker && typeof tracker.setValue === 'function') tracker.setValue(prev);
                try {{ el.dispatchEvent(new InputEvent('input', {{ bubbles: true, cancelable: true, inputType: 'insertText', data: v }})); }}
                catch (_) {{ el.dispatchEvent(new Event('input', {{ bubbles: true }})); }}
                el.dispatchEvent(new Event('change', {{ bubbles: true }}));
                el.dispatchEvent(new KeyboardEvent('keyup', {{ bubbles: true, key: 'a' }}));
                el.dispatchEvent(new Event('blur', {{ bubbles: true }}));
                return true;
            }}
            if (userEl) {{
                setVal(userEl, {userJson});
                try {{ if ({userJson}) sessionStorage.setItem('__velto_last_user', {userJson}); }} catch (_) {{}}
            }}
            if (pwEl) setVal(pwEl, {passJson});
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
                        if (window.__veltoUnlockBusy) return;
                        window.__veltoUnlockBusy = true;
                        setTimeout(function() {{ window.__veltoUnlockBusy = false; }}, 2500);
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
        function isUserField(el) {
            if (!el || el.tagName !== 'INPUT') return false;
            var t = (el.type || '').toLowerCase();
            if (t === 'password' || t === 'hidden' || t === 'submit' || t === 'button' || t === 'checkbox' || t === 'radio' || t === 'search') return false;
            var ac = (el.autocomplete || '').toLowerCase();
            var nm = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '')).toLowerCase();
            if (/search|newsletter|subscribe|coupon|promo/.test(nm) && !/user|login|sign/.test(nm)) return false;
            return t === 'email' || ac === 'username' || ac === 'email' || nm.indexOf('email') >= 0 || nm.indexOf('user') >= 0 || nm.indexOf('login') >= 0 || nm.indexOf('phone') >= 0 || nm.indexOf('account') >= 0 || t === 'text';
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
        function findUserNearPassword(pwEl, roots) {
            if (pwEl && pwEl.form) {
                var fi = pwEl.form.querySelectorAll('input');
                for (var i = 0; i < fi.length; i++) {
                    if (fi[i] !== pwEl && isUserField(fi[i]) && fi[i].value && fi[i].value.trim()) return fi[i].value.trim();
                }
            }
            if (pwEl) {
                var anc = pwEl.parentElement;
                for (var d = 0; d < 7 && anc && anc !== document.body; d++) {
                    var ai = anc.querySelectorAll('input');
                    for (var j = 0; j < ai.length; j++) {
                        if (ai[j] !== pwEl && isUserField(ai[j]) && ai[j].value && ai[j].value.trim()) return ai[j].value.trim();
                    }
                    anc = anc.parentElement;
                }
            }
            for (var r = 0; r < roots.length; r++) {
                try {
                    var list = roots[r].querySelectorAll('input');
                    for (var k = 0; k < list.length; k++) {
                        var el = list[k];
                        if (el !== pwEl && !(el.closest && el.closest('footer')) && isUserField(el) && el.value && el.value.trim()) {
                            return el.value.trim();
                        }
                    }
                } catch (_) {}
            }
            return '';
        }
        function reportCreds(root) {
            var roots = root && root !== document ? [root].concat(collectRoots(document)) : collectRoots(document);
            var pwEl = null;
            for (var r = 0; r < roots.length; r++) {
                try {
                    var p = roots[r].querySelector('input[type=""password""]');
                    if (p && p.value) { pwEl = p; break; }
                } catch (_) {}
            }
            if (!pwEl || !pwEl.value) return;
            var userVal = findUserNearPassword(pwEl, roots);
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
            var nm = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '')).toLowerCase();
            var isLoginField = t === 'password' || t === 'email' || ac === 'username' || ac === 'email' || ac === 'current-password' || nm.indexOf('user') >= 0 || nm.indexOf('login') >= 0 || nm.indexOf('email') >= 0;
            if (!isLoginField) return;
            window.__veltoLastLoginEl = el;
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
