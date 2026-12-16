using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Threading;
using System.Threading.Tasks;

namespace VeltoBrowser.Windows;

public sealed class VeltoCloudSyncService
{
    private const string FirestoreBaseUrl =
        $"https://firestore.googleapis.com/v1/projects/{VeltoCloudAuthService.FirebaseProjectId}/databases/{VeltoCloudAuthService.FirestoreDatabaseId}";

    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(25) };

    // Tracks original cloud createdAt timestamps so updates satisfy `data.createdAt == resource.data.createdAt`
    private readonly ConcurrentDictionary<string, string> _knownCreatedAt = new(StringComparer.Ordinal);
    private readonly SemaphoreSlim _syncLock = new(1, 1);

    private CancellationTokenSource? _settingsDebounceCts;
    private CancellationTokenSource? _shieldDebounceCts;

    static VeltoCloudSyncService()
    {
        Http.DefaultRequestHeaders.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
    }

    public void ResetSessionCache()
    {
        try { _settingsDebounceCts?.Cancel(); } catch { }
        try { _settingsDebounceCts?.Dispose(); } catch { }
        _settingsDebounceCts = null;

        try { _shieldDebounceCts?.Cancel(); } catch { }
        try { _shieldDebounceCts?.Dispose(); } catch { }
        _shieldDebounceCts = null;

        _knownCreatedAt.Clear();
    }

    // -------------------------------------------------------------------------
    // Cross-platform AES-256-GCM encryption (exact byte parity with Android)
    // -------------------------------------------------------------------------

    private static byte[] DeriveSyncKey(string uid)
    {
        byte[] passwordBytes = Encoding.UTF8.GetBytes($"velto-sync-key:{uid}:v1");
        byte[] saltBytes = Encoding.UTF8.GetBytes($"velto-salt:{uid}:{VeltoCloudAuthService.FirebaseProjectId}");
        return Rfc2898DeriveBytes.Pbkdf2(passwordBytes, saltBytes, 100_000, HashAlgorithmName.SHA256, 32);
    }

    public static string EncryptPasswordForCloud(string uid, string plaintext)
    {
        byte[] key = DeriveSyncKey(uid);
        byte[] nonce = RandomNumberGenerator.GetBytes(12);
        byte[] plainBytes = Encoding.UTF8.GetBytes(plaintext);
        byte[] cipher = new byte[plainBytes.Length];
        byte[] tag = new byte[16];
        byte[] aad = Encoding.UTF8.GetBytes(uid);

        using var aes = new AesGcm(key, 16);
        aes.Encrypt(nonce, plainBytes, cipher, tag, aad);

        byte[] combined = new byte[nonce.Length + cipher.Length + tag.Length];
        Buffer.BlockCopy(nonce, 0, combined, 0, nonce.Length);
        Buffer.BlockCopy(cipher, 0, combined, nonce.Length, cipher.Length);
        Buffer.BlockCopy(tag, 0, combined, nonce.Length + cipher.Length, tag.Length);
        return "v1:" + Convert.ToBase64String(combined);
    }

    public static string? DecryptPasswordFromCloud(string uid, string encryptedPayload)
    {
        if (string.IsNullOrWhiteSpace(encryptedPayload) || !encryptedPayload.StartsWith("v1:", StringComparison.Ordinal))
        {
            return null;
        }
        try
        {
            byte[] combined = Convert.FromBase64String(encryptedPayload[3..]);
            if (combined.Length < 12 + 16) return null;

            byte[] nonce = new byte[12];
            byte[] tag = new byte[16];
            byte[] cipher = new byte[combined.Length - 28];

            Buffer.BlockCopy(combined, 0, nonce, 0, 12);
            Buffer.BlockCopy(combined, 12, cipher, 0, cipher.Length);
            Buffer.BlockCopy(combined, 12 + cipher.Length, tag, 0, 16);

            byte[] key = DeriveSyncKey(uid);
            byte[] plain = new byte[cipher.Length];
            byte[] aad = Encoding.UTF8.GetBytes(uid);

            using var aes = new AesGcm(key, 16);
            aes.Decrypt(nonce, cipher, tag, plain, aad);
            return Encoding.UTF8.GetString(plain);
        }
        catch
        {
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // Full bidirectional pull + merge + push
    // -------------------------------------------------------------------------

    public async Task<(bool Ok, bool SettingsChanged, bool UiLayoutChanged, string StatusText)> FullSyncAsync(
        VeltoAuthSession session,
        BrowserSettingsData settings,
        ShieldStatsData shieldStats,
        List<BookmarkEntry> bookmarks,
        List<HistoryEntry> history,
        List<BrowserExtensionEntry> extensions,
        List<SavedPasswordEntry> passwords,
        List<DownloadRecord> downloads,
        bool vaultUnlocked,
        Action<Action> marshalToUi)
    {
        if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session))
        {
            return (false, false, false, "Google session expired — please sign in again");
        }

        await _syncLock.WaitAsync();
        try
        {
            bool settingsChanged = false;
            bool layoutChanged = false;

            // 1. User Profile (/users/{uid})
            string profilePath = $"users/{SafeId(session.LocalId)}";
            var profileDoc = await GetDocumentAsync(session.IdToken, profilePath);
            if (profileDoc.HasValue)
            {
                var fields = ExtractFields(profileDoc.Value);
                marshalToUi(() =>
                {
                    if (TryGetBool(fields, "darkMode", out bool dm) && settings.DarkMode != dm) { settings.DarkMode = dm; settingsChanged = true; }
                    if (TryGetBool(fields, "showBookmarksBar", out bool sbb) && settings.ShowBookmarksBar != sbb) { settings.ShowBookmarksBar = sbb; settingsChanged = true; }
                    if (TryGetInt(fields, "zoomPercent", out int zp) && zp is >= 50 and <= 200 && settings.ZoomPercent != zp) { settings.ZoomPercent = zp; settingsChanged = true; }
                    if (TryGetBool(fields, "adBlockerEnabled", out bool ab) && settings.AdBlockerEnabled != ab) { settings.AdBlockerEnabled = ab; settingsChanged = true; }
                    if (TryGetBool(fields, "httpsOnlyEnabled", out bool ho) && settings.HttpsOnlyEnabled != ho) { settings.HttpsOnlyEnabled = ho; settingsChanged = true; }
                    if (TryGetStr(fields, "searchEngine", out string se) && TryParseSearchEngine(se, out var parsedEng) && settings.SearchEngine != parsedEng)
                    {
                        settings.SearchEngine = parsedEng;
                        settingsChanged = true;
                    }
                    if (TryGetStr(fields, "themeStyle", out string ts))
                    {
                        string mapped = MapAndroidThemeToWindows(ts, settings.DarkMode);
                        if (!string.IsNullOrEmpty(mapped) && settings.ThemeId != mapped && settings.ThemeId != "custom")
                        {
                            settings.ThemeId = mapped;
                            settingsChanged = true;
                        }
                    }
                    if (TryGetInt(fields, "totalTrackersBlocked", out int totalBlocked) && totalBlocked > shieldStats.TotalBlocked)
                    {
                        int delta = totalBlocked - shieldStats.TotalBlocked;
                        shieldStats.TrackersBlocked += delta;
                        shieldStats.SavedBytes += delta * 28_000L;
                    }
                    VeltoStorage.SaveSettings(settings);
                });
            }
            else
            {
                await UpsertUserProfileAsync(session, settings, shieldStats.TotalBlocked);
            }

            // 2. Desktop Config (/users/{uid}/desktopConfig/windows)
            string desktopPath = $"users/{SafeId(session.LocalId)}/desktopConfig/windows";
            var desktopDoc = await GetDocumentAsync(session.IdToken, desktopPath);
            if (desktopDoc.HasValue)
            {
                var fields = ExtractFields(desktopDoc.Value);
                marshalToUi(() =>
                {
                    if (TryGetStr(fields, "themeId", out string tid) && !string.IsNullOrWhiteSpace(tid) && settings.ThemeId != tid)
                    {
                        settings.ThemeId = tid;
                        if (tid == "daylight") settings.DarkMode = false;
                        else if (tid != "custom") settings.DarkMode = true;
                        settingsChanged = true;
                    }
                    if (TryGetStr(fields, "uiLayoutId", out string lid) && lid is "glass" or "zen" or "cockpit" or "classic" && settings.UiLayoutId != lid)
                    {
                        settings.UiLayoutId = lid;
                        layoutChanged = true;
                    }
                    if (TryGetStr(fields, "accentPreset", out string ap) && !string.IsNullOrWhiteSpace(ap) && settings.AccentPreset != ap)
                    {
                        settings.AccentPreset = ap;
                        settingsChanged = true;
                    }
                    if (TryGetInt(fields, "wallpaperBlurPx", out int blur) && settings.WallpaperBlurPx != blur) { settings.WallpaperBlurPx = Math.Clamp(blur, 0, 24); settingsChanged = true; }
                    if (TryGetInt(fields, "wallpaperDimPercent", out int dim) && settings.WallpaperDimPercent != dim) { settings.WallpaperDimPercent = Math.Clamp(dim, 10, 85); settingsChanged = true; }
                    if (TryGetBool(fields, "sidebarExpanded", out bool sbe)) settings.SidebarExpanded = sbe;
                    if (TryGetBool(fields, "youTubeAdBlockEnabled", out bool yt)) settings.YouTubeAdBlockEnabled = yt;
                    if (TryGetStr(fields, "customProxyAddress", out string proxy)) settings.CustomProxyAddress = proxy;
                    VeltoStorage.SaveSettings(settings);
                });
            }
            else
            {
                await UpsertDesktopConfigAsync(session, settings);
            }

            // 3. Shield Stats (/users/{uid}/shieldStats/summary)
            string shieldPath = $"users/{SafeId(session.LocalId)}/shieldStats/summary";
            var shieldDoc = await GetDocumentAsync(session.IdToken, shieldPath);
            if (shieldDoc.HasValue)
            {
                var fields = ExtractFields(shieldDoc.Value);
                marshalToUi(() =>
                {
                    TryGetInt(fields, "adsBlocked", out int cAds);
                    TryGetInt(fields, "youtubeAdsBlocked", out int cYt);
                    TryGetInt(fields, "trackersBlocked", out int cTrk);
                    TryGetLong(fields, "savedBytes", out long cBytes);

                    if (cAds > shieldStats.AdsBlocked) shieldStats.AdsBlocked = cAds;
                    if (cYt > shieldStats.YouTubeAdsBlocked) shieldStats.YouTubeAdsBlocked = cYt;
                    if (cTrk > shieldStats.TrackersBlocked) shieldStats.TrackersBlocked = cTrk;
                    if (cBytes > shieldStats.SavedBytes) shieldStats.SavedBytes = cBytes;

                    if (TryGetStr(fields, "topDomainsJson", out string json) && !string.IsNullOrWhiteSpace(json))
                    {
                        try
                        {
                            var cloudDomains = JsonSerializer.Deserialize<List<ShieldDomainStat>>(json);
                            if (cloudDomains != null)
                            {
                                foreach (var cd in cloudDomains)
                                {
                                    if (string.IsNullOrWhiteSpace(cd.Domain)) continue;
                                    var local = shieldStats.TopDomains.FirstOrDefault(x =>
                                        string.Equals(x.Domain, cd.Domain, StringComparison.OrdinalIgnoreCase));
                                    if (local == null)
                                    {
                                        shieldStats.TopDomains.Add(cd);
                                    }
                                    else if (cd.Count > local.Count)
                                    {
                                        local.Count = cd.Count;
                                        local.SavedBytes = Math.Max(local.SavedBytes, cd.SavedBytes);
                                    }
                                }
                                shieldStats.TopDomains = shieldStats.TopDomains
                                    .OrderByDescending(x => x.Count)
                                    .Take(25)
                                    .ToList();
                            }
                        }
                        catch { /* Ignore malformed domain JSON safely */ }
                    }
                    VeltoStorage.SaveShieldStats(shieldStats);
                });
            }
            await UpsertShieldStatsAsync(session, shieldStats);

            // 4. Bookmarks (/users/{uid}/bookmarks)
            var cloudBookmarks = await ListDocumentsAsync(session.IdToken, $"users/{SafeId(session.LocalId)}/bookmarks");
            var localBmUrls = new HashSet<string>(bookmarks.Select(b => b.Url.Trim()), StringComparer.OrdinalIgnoreCase);
            var cloudBmUrls = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var addedBms = new List<BookmarkEntry>();
            foreach (var doc in cloudBookmarks)
            {
                var f = ExtractFields(doc);
                if (TryGetStr(f, "url", out string bUrl) && !string.IsNullOrWhiteSpace(bUrl))
                {
                    cloudBmUrls.Add(bUrl.Trim());
                    if (localBmUrls.Add(bUrl.Trim()))
                    {
                        TryGetStr(f, "title", out string bTitle);
                        TryGetStr(f, "createdAtLabel", out string bDate);
                        addedBms.Add(new BookmarkEntry
                        {
                            Id = DocIdFromName(doc),
                            Title = string.IsNullOrWhiteSpace(bTitle) ? bUrl : bTitle,
                            Url = bUrl.Trim(),
                            CreatedAt = string.IsNullOrWhiteSpace(bDate) ? DateTime.Now.ToString("MMM d, yyyy") : bDate
                        });
                    }
                }
            }
            if (addedBms.Count > 0)
            {
                marshalToUi(() =>
                {
                    bookmarks.InsertRange(0, addedBms);
                    VeltoStorage.SaveBookmarks(bookmarks);
                });
            }
            foreach (var bm in bookmarks.Where(b => !cloudBmUrls.Contains(b.Url.Trim())).Take(40).ToList())
            {
                await UpsertBookmarkAsync(session, bm);
            }

            // 5. History (/users/{uid}/history)
            var cloudHist = await ListDocumentsAsync(session.IdToken, $"users/{SafeId(session.LocalId)}/history");
            var localHistUrls = new HashSet<string>(history.Select(h => $"{h.Url.Trim()}|{h.VisitedAt.Trim()}"), StringComparer.OrdinalIgnoreCase);
            var cloudHistKeys = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var addedHist = new List<HistoryEntry>();
            foreach (var doc in cloudHist)
            {
                var f = ExtractFields(doc);
                if (TryGetStr(f, "url", out string hUrl) && !string.IsNullOrWhiteSpace(hUrl))
                {
                    TryGetStr(f, "title", out string hTitle);
                    TryGetStr(f, "timeLabel", out string hTime);
                    TryGetStr(f, "groupName", out string hGroup);
                    TryGetStr(f, "domain", out string hDom);
                    long vMs = TryGetLong(f, "visitedAtMs", out long parsedMs) && parsedMs > 0
                        ? parsedMs
                        : DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                    string key = $"{hUrl.Trim()}|{hTime.Trim()}";
                    cloudHistKeys.Add(key);
                    if (localHistUrls.Add(key))
                    {
                        string cleanUrl = hUrl.Trim();
                        addedHist.Add(new HistoryEntry
                        {
                            Id = DocIdFromName(doc),
                            Title = string.IsNullOrWhiteSpace(hTitle) ? cleanUrl : hTitle,
                            Url = cleanUrl,
                            VisitedAt = string.IsNullOrWhiteSpace(hTime) ? DateTime.Now.ToString("MMM d, h:mm tt") : hTime,
                            VisitedAtMs = vMs,
                            Domain = string.IsNullOrWhiteSpace(hDom) ? HistoryEntry.ExtractDomain(cleanUrl) : hDom,
                            GroupName = HistoryEntry.NormalizeGroupName(hGroup, vMs)
                        });
                    }
                }
            }
            if (addedHist.Count > 0)
            {
                marshalToUi(() =>
                {
                    history.AddRange(addedHist);
                    var ordered = history.OrderByDescending(x => x.VisitedAtMs).Take(300).ToList();
                    history.Clear();
                    history.AddRange(ordered);
                    VeltoStorage.SaveHistory(history);
                });
            }
            foreach (var h in history.Take(40).ToList())
            {
                if (!cloudHistKeys.Contains($"{h.Url.Trim()}|{h.VisitedAt.Trim()}"))
                {
                    await CreateHistoryAsync(session, h);
                }
            }

            // 6. Extensions (/users/{uid}/extensions)
            var cloudExtDocs = await ListDocumentsAsync(session.IdToken, $"users/{SafeId(session.LocalId)}/extensions");
            var cloudExtIds = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var extUpdates = new List<(string Id, BrowserExtensionEntry CloudEntry)>();
            foreach (var doc in cloudExtDocs)
            {
                string id = DocIdFromName(doc);
                cloudExtIds.Add(id);
                var f = ExtractFields(doc);
                TryGetStr(f, "name", out string eName);
                TryGetStr(f, "version", out string eVer);
                TryGetStr(f, "description", out string eDesc);
                TryGetStr(f, "category", out string eCat);
                TryGetStr(f, "scriptKey", out string eScriptKey);
                TryGetStr(f, "urlPattern", out string ePat);
                TryGetStr(f, "customJs", out string eJs);
                TryGetStr(f, "customCss", out string eCss);
                TryGetStr(f, "sourceLabel", out string eSrc);
                TryGetBool(f, "enabled", out bool eEnabled);
                TryGetBool(f, "builtIn", out bool eBuiltIn);
                bool hasPinned = TryGetBool(f, "pinnedToToolbar", out bool ePinned);

                extUpdates.Add((id, new BrowserExtensionEntry
                {
                    Id = id,
                    Name = string.IsNullOrWhiteSpace(eName) ? id : eName,
                    Version = string.IsNullOrWhiteSpace(eVer) ? "1.0.0" : eVer,
                    Description = string.IsNullOrWhiteSpace(eDesc) ? "Synced extension" : eDesc,
                    Category = string.IsNullOrWhiteSpace(eCat) ? "General" : eCat,
                    Enabled = eEnabled,
                    BuiltIn = eBuiltIn,
                    ScriptKey = string.IsNullOrWhiteSpace(eScriptKey) ? "custom_inline" : eScriptKey,
                    UrlPattern = string.IsNullOrWhiteSpace(ePat) ? "*" : ePat,
                    CustomJs = eJs ?? "",
                    CustomCss = eCss ?? "",
                    SourceLabel = string.IsNullOrWhiteSpace(eSrc) ? "Velto Cloud" : eSrc,
                    PinnedToToolbar = hasPinned && ePinned
                }));
            }
            if (extUpdates.Count > 0)
            {
                marshalToUi(() =>
                {
                    foreach (var (id, ce) in extUpdates)
                    {
                        var local = extensions.FirstOrDefault(x => string.Equals(x.Id, id, StringComparison.OrdinalIgnoreCase));
                        if (local != null)
                        {
                            local.Enabled = ce.Enabled;
                            if (ce.PinnedToToolbar) local.PinnedToToolbar = true;
                            if (!local.BuiltIn)
                            {
                                local.CustomJs = string.IsNullOrEmpty(ce.CustomJs) ? local.CustomJs : ce.CustomJs;
                                local.CustomCss = string.IsNullOrEmpty(ce.CustomCss) ? local.CustomCss : ce.CustomCss;
                                local.UrlPattern = ce.UrlPattern;
                            }
                        }
                        else if (!string.IsNullOrWhiteSpace(ce.Name))
                        {
                            extensions.Add(ce);
                        }
                    }
                    VeltoStorage.SaveExtensions(extensions);
                });
            }
            foreach (var ext in extensions.ToList())
            {
                if (!cloudExtIds.Contains(SafeId(ext.Id)))
                {
                    await UpsertExtensionAsync(session, ext);
                }
            }

            // 7. Encrypted Passwords (/users/{uid}/passwords) — strictly gated behind unlocked local vault!
            if (vaultUnlocked)
            {
                var cloudPwDocs = await ListDocumentsAsync(session.IdToken, $"users/{SafeId(session.LocalId)}/passwords");
                var localKeys = new HashSet<string>(
                    passwords.Select(p => $"{PasswordVaultManager.NormalizeDomain(p.SiteUrl)}|{p.Username.Trim().ToLowerInvariant()}"),
                    StringComparer.OrdinalIgnoreCase);
                var cloudKeys = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
                var addedPws = new List<SavedPasswordEntry>();

                foreach (var doc in cloudPwDocs)
                {
                    var f = ExtractFields(doc);
                    TryGetStr(f, "siteUrl", out string sUrl);
                    TryGetStr(f, "username", out string sUser);
                    TryGetStr(f, "encryptedPassword", out string encPw);
                    if (string.IsNullOrWhiteSpace(encPw)) continue;

                    string? plainPw = DecryptPasswordFromCloud(session.LocalId, encPw);
                    if (string.IsNullOrEmpty(plainPw)) continue;

                    string k = $"{PasswordVaultManager.NormalizeDomain(sUrl)}|{sUser.Trim().ToLowerInvariant()}";
                    cloudKeys.Add(k);
                    if (localKeys.Add(k))
                    {
                        TryGetStr(f, "siteName", out string sName);
                        TryGetStr(f, "notes", out string sNotes);
                        TryGetStr(f, "updatedAtLabel", out string sUpd);
                        addedPws.Add(new SavedPasswordEntry
                        {
                            Id = DocIdFromName(doc),
                            SiteName = string.IsNullOrWhiteSpace(sName) ? PasswordVaultManager.NormalizeDomain(sUrl) : sName,
                            SiteUrl = sUrl,
                            Username = sUser,
                            Password = plainPw,
                            Notes = sNotes ?? "",
                            UpdatedAt = string.IsNullOrWhiteSpace(sUpd) ? DateTime.Now.ToString("MMM d, yyyy") : sUpd
                        });
                    }
                }
                if (addedPws.Count > 0)
                {
                    marshalToUi(() =>
                    {
                        passwords.InsertRange(0, addedPws);
                        PasswordVaultManager.SavePasswords(passwords);
                    });
                }
                foreach (var pw in passwords.Take(80).ToList())
                {
                    string k = $"{PasswordVaultManager.NormalizeDomain(pw.SiteUrl)}|{pw.Username.Trim().ToLowerInvariant()}";
                    if (!cloudKeys.Contains(k))
                    {
                        await UpsertPasswordAsync(session, pw);
                    }
                }
            }

            // 8. Downloads metadata (/users/{uid}/downloads)
            foreach (var dl in downloads.Take(25).ToList())
            {
                await UpsertDownloadAsync(session, dl);
            }

            return (true, settingsChanged, layoutChanged, $"Synced at {DateTime.Now:h:mm tt}");
        }
        catch (Exception ex)
        {
            return (false, false, false, $"Sync paused: {ex.Message}");
        }
        finally
        {
            _syncLock.Release();
        }
    }

    // -------------------------------------------------------------------------
    // Debounced / Fire-and-Forget Mutation Hooks
    // -------------------------------------------------------------------------

    public void QueueSettingsSync(VeltoAuthSession? session, BrowserSettingsData settings, int totalBlocked)
    {
        if (session == null || !session.IsValid) return;
        _settingsDebounceCts?.Cancel();
        var cts = new CancellationTokenSource();
        _settingsDebounceCts = cts;
        var token = cts.Token;

        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(450, token);
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertUserProfileAsync(session, settings, totalBlocked);
                await UpsertDesktopConfigAsync(session, settings);
            }
            catch { /* Ignore transient offline errors cleanly */ }
        }, token);
    }

    public void QueueShieldStatsSync(VeltoAuthSession? session, BrowserSettingsData settings, ShieldStatsData stats)
    {
        if (session == null || !session.IsValid) return;
        _shieldDebounceCts?.Cancel();
        var cts = new CancellationTokenSource();
        _shieldDebounceCts = cts;
        var token = cts.Token;
        var snap = stats.CreateSnapshot();

        _ = Task.Run(async () =>
        {
            try
            {
                await Task.Delay(2500, token);
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertShieldStatsAsync(session, snap);
                await UpsertUserProfileAsync(session, settings, snap.TotalBlocked);
            }
            catch { /* Ignore transient offline errors cleanly */ }
        }, token);
    }

    public void PushShieldStatsImmediate(VeltoAuthSession? session, BrowserSettingsData settings, ShieldStatsData stats)
    {
        if (session == null || !session.IsValid) return;
        var snap = stats.CreateSnapshot();
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertShieldStatsAsync(session, snap);
                await UpsertUserProfileAsync(session, settings, snap.TotalBlocked);
            }
            catch { }
        });
    }

    public void PushBookmarkUpsert(VeltoAuthSession? session, BookmarkEntry entry)
    {
        if (session == null || !session.IsValid) return;
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertBookmarkAsync(session, entry);
            }
            catch { }
        });
    }

    public void PushHistoryCreate(VeltoAuthSession? session, HistoryEntry entry)
    {
        if (session == null || !session.IsValid) return;
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await CreateHistoryAsync(session, entry);
            }
            catch { }
        });
    }

    public void PushExtensionUpsert(VeltoAuthSession? session, BrowserExtensionEntry entry)
    {
        if (session == null || !session.IsValid) return;
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertExtensionAsync(session, entry);
            }
            catch { }
        });
    }

    public void PushPasswordUpsert(VeltoAuthSession? session, SavedPasswordEntry entry)
    {
        if (session == null || !session.IsValid) return;
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertPasswordAsync(session, entry);
            }
            catch { }
        });
    }

    public void PushDownloadUpsert(VeltoAuthSession? session, DownloadRecord entry)
    {
        if (session == null || !session.IsValid) return;
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                await UpsertDownloadAsync(session, entry);
            }
            catch { }
        });
    }

    public void DeleteSubDocument(VeltoAuthSession? session, string subcollection, string docId)
    {
        if (session == null || !session.IsValid || string.IsNullOrWhiteSpace(docId)) return;
        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                string path = $"users/{SafeId(session.LocalId)}/{subcollection}/{SafeId(docId)}";
                using var req = new HttpRequestMessage(HttpMethod.Delete, $"{FirestoreBaseUrl}/documents/{path}");
                req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", session.IdToken);
                using var _ = await Http.SendAsync(req);
            }
            catch { }
        });
    }

    public void DeleteHistoryDocumentsAsync(VeltoAuthSession? session, IEnumerable<string> docIds)
    {
        if (session == null || !session.IsValid) return;
        var ids = docIds.Where(id => !string.IsNullOrWhiteSpace(id)).Distinct(StringComparer.OrdinalIgnoreCase).Take(200).ToList();
        if (ids.Count == 0) return;

        _ = Task.Run(async () =>
        {
            try
            {
                if (!await VeltoCloudAuthService.EnsureValidIdTokenAsync(session)) return;
                foreach (var batch in ids.Chunk(40))
                {
                    var writes = new JsonArray();
                    foreach (string id in batch)
                    {
                        string fullDocName = $"projects/{VeltoCloudAuthService.FirebaseProjectId}/databases/{VeltoCloudAuthService.FirestoreDatabaseId}/documents/users/{SafeId(session.LocalId)}/history/{SafeId(id, "hist_")}";
                        writes.Add(new JsonObject { ["delete"] = fullDocName });
                    }
                    var bodyObj = new JsonObject { ["writes"] = writes };
                    using var req = new HttpRequestMessage(HttpMethod.Post, $"{FirestoreBaseUrl}/documents:commit");
                    req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", session.IdToken);
                    req.Content = new StringContent(bodyObj.ToJsonString(), Encoding.UTF8, "application/json");
                    using var _ = await Http.SendAsync(req);
                }
            }
            catch { }
        });
    }

    // -------------------------------------------------------------------------
    // Entity Upserts
    // -------------------------------------------------------------------------

    private async Task UpsertUserProfileAsync(VeltoAuthSession session, BrowserSettingsData s, int totalBlocked)
    {
        string path = $"users/{SafeId(session.LocalId)}";
        var fields = new JsonObject
        {
            ["userId"] = StrVal(session.LocalId),
            ["displayName"] = StrVal(Truncate(session.DisplayName, 120)),
            ["email"] = StrVal(Truncate(session.Email, 180)),
            ["darkMode"] = BoolVal(s.DarkMode),
            ["showBookmarksBar"] = BoolVal(s.ShowBookmarksBar),
            ["zoomPercent"] = IntVal(Math.Clamp(s.ZoomPercent, 50, 200)),
            ["bottomAddressBar"] = BoolVal(false),
            ["desktopSite"] = BoolVal(false),
            ["adBlockerEnabled"] = BoolVal(s.AdBlockerEnabled),
            ["trackerShieldEnabled"] = BoolVal(s.YouTubeAdBlockEnabled),
            ["httpsOnlyEnabled"] = BoolVal(s.HttpsOnlyEnabled),
            ["searchEngine"] = StrVal(s.SearchEngine.ToString().ToUpperInvariant()),
            ["wallpaperIndex"] = IntVal(0),
            ["themeStyle"] = StrVal(MapWindowsThemeToAndroid(s.ThemeId)),
            ["fontStyle"] = StrVal("INTER_MODERN"),
            ["cornerStyle"] = StrVal("ROUNDED"),
            ["totalTrackersBlocked"] = IntVal(Math.Max(0, totalBlocked))
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    private async Task UpsertDesktopConfigAsync(VeltoAuthSession session, BrowserSettingsData s)
    {
        string path = $"users/{SafeId(session.LocalId)}/desktopConfig/windows";
        var fields = new JsonObject
        {
            ["themeId"] = StrVal(Truncate(string.IsNullOrWhiteSpace(s.ThemeId) ? "aurora" : s.ThemeId, 64)),
            ["uiLayoutId"] = StrVal(Truncate(string.IsNullOrWhiteSpace(s.UiLayoutId) ? "glass" : s.UiLayoutId, 64)),
            ["accentPreset"] = StrVal(Truncate(string.IsNullOrWhiteSpace(s.AccentPreset) ? "auto" : s.AccentPreset, 64)),
            ["customWallpaperFile"] = StrVal(Truncate(s.CustomWallpaperFile, 512)),
            ["wallpaperBlurPx"] = IntVal(Math.Clamp(s.WallpaperBlurPx, 0, 50)),
            ["wallpaperDimPercent"] = IntVal(Math.Clamp(s.WallpaperDimPercent, 0, 95)),
            ["sidebarExpanded"] = BoolVal(s.SidebarExpanded),
            ["youTubeAdBlockEnabled"] = BoolVal(s.YouTubeAdBlockEnabled),
            ["customProxyAddress"] = StrVal(Truncate(s.CustomProxyAddress, 256))
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    private async Task UpsertShieldStatsAsync(VeltoAuthSession session, ShieldStatsData stats)
    {
        string path = $"users/{SafeId(session.LocalId)}/shieldStats/summary";
        string domainsJson = JsonSerializer.Serialize(stats.TopDomains.Take(15).ToList());
        if (domainsJson.Length > 8000) domainsJson = "[]";
        var fields = new JsonObject
        {
            ["adsBlocked"] = IntVal(Math.Max(0, stats.AdsBlocked)),
            ["youtubeAdsBlocked"] = IntVal(Math.Max(0, stats.YouTubeAdsBlocked)),
            ["trackersBlocked"] = IntVal(Math.Max(0, stats.TrackersBlocked)),
            ["totalBlocked"] = IntVal(Math.Max(0, stats.TotalBlocked)),
            ["savedBytes"] = IntVal(Math.Max(0L, stats.SavedBytes)),
            ["topDomainsJson"] = StrVal(domainsJson)
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    private async Task UpsertBookmarkAsync(VeltoAuthSession session, BookmarkEntry bm)
    {
        string id = SafeId(bm.Id, "bm_");
        string path = $"users/{SafeId(session.LocalId)}/bookmarks/{id}";
        string title = string.IsNullOrWhiteSpace(bm.Title) ? bm.Url : bm.Title;
        var fields = new JsonObject
        {
            ["title"] = StrVal(Truncate(title, 240)),
            ["url"] = StrVal(Truncate(bm.Url, 2048)),
            ["folder"] = StrVal("Bar"),
            ["createdAtLabel"] = StrVal(Truncate(bm.CreatedAt, 64))
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    private async Task CreateHistoryAsync(VeltoAuthSession session, HistoryEntry h)
    {
        string id = SafeId(h.Id, "hist_");
        string path = $"users/{SafeId(session.LocalId)}/history/{id}";
        string title = string.IsNullOrWhiteSpace(h.Title) ? h.Url : h.Title;
        string time = string.IsNullOrWhiteSpace(h.VisitedAt) ? DateTime.Now.ToString("MMM d, h:mm tt") : h.VisitedAt;
        long visitedAtMs = h.VisitedAtMs > 0 ? h.VisitedAtMs : DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        string domain = !string.IsNullOrWhiteSpace(h.Domain) ? h.Domain : HistoryEntry.ExtractDomain(h.Url);
        string group = HistoryEntry.NormalizeGroupName(h.GroupName, visitedAtMs);
        var fields = new JsonObject
        {
            ["title"] = StrVal(Truncate(title, 240)),
            ["url"] = StrVal(Truncate(h.Url, 2048)),
            ["timeLabel"] = StrVal(Truncate(time, 64)),
            ["groupName"] = StrVal(group),
            ["visitedAtMs"] = IntVal(visitedAtMs),
            ["domain"] = StrVal(Truncate(domain, 128))
        };
        await CommitCreateOnlyAsync(session.IdToken, path, fields);
    }

    private async Task UpsertExtensionAsync(VeltoAuthSession session, BrowserExtensionEntry ext)
    {
        string id = SafeId(ext.Id, "ext_");
        string path = $"users/{SafeId(session.LocalId)}/extensions/{id}";
        var fields = new JsonObject
        {
            ["name"] = StrVal(Truncate(string.IsNullOrWhiteSpace(ext.Name) ? id : ext.Name, 120)),
            ["version"] = StrVal(Truncate(string.IsNullOrWhiteSpace(ext.Version) ? "1.0.0" : ext.Version, 32)),
            ["description"] = StrVal(Truncate(string.IsNullOrWhiteSpace(ext.Description) ? "Velto extension" : ext.Description, 600)),
            ["capabilitySummary"] = StrVal(Truncate(string.IsNullOrWhiteSpace(ext.Category) ? "General" : ext.Category, 200)),
            ["category"] = StrVal(Truncate(string.IsNullOrWhiteSpace(ext.Category) ? "General" : ext.Category, 64)),
            ["accentIndex"] = IntVal(2),
            ["enabled"] = BoolVal(ext.Enabled),
            ["builtIn"] = BoolVal(ext.BuiltIn),
            ["scriptKey"] = StrVal(Truncate(string.IsNullOrWhiteSpace(ext.ScriptKey) ? "custom_inline" : ext.ScriptKey, 64)),
            ["urlPattern"] = StrVal(Truncate(ext.UrlPattern, 500)),
            ["customJs"] = StrVal(Truncate(ext.CustomJs, 20000)),
            ["customCss"] = StrVal(Truncate(ext.CustomCss, 10000)),
            ["sourceLabel"] = StrVal(Truncate(ext.SourceLabel, 120)),
            ["pinnedToToolbar"] = BoolVal(ext.PinnedToToolbar)
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    private async Task UpsertPasswordAsync(VeltoAuthSession session, SavedPasswordEntry pw)
    {
        if (string.IsNullOrEmpty(pw.Password)) return;
        string id = SafeId(pw.Id, "pw_");
        string path = $"users/{SafeId(session.LocalId)}/passwords/{id}";
        string enc = EncryptPasswordForCloud(session.LocalId, pw.Password);
        var fields = new JsonObject
        {
            ["siteName"] = StrVal(Truncate(string.IsNullOrWhiteSpace(pw.SiteName) ? "Saved Site" : pw.SiteName, 160)),
            ["siteUrl"] = StrVal(Truncate(string.IsNullOrWhiteSpace(pw.SiteUrl) ? "https://example.com" : pw.SiteUrl, 2048)),
            ["username"] = StrVal(Truncate(pw.Username, 320)),
            ["encryptedPassword"] = StrVal(Truncate(enc, 4096)),
            ["notes"] = StrVal(Truncate(pw.Notes, 2048)),
            ["updatedAtLabel"] = StrVal(Truncate(pw.UpdatedAt, 64))
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    private async Task UpsertDownloadAsync(VeltoAuthSession session, DownloadRecord dl)
    {
        if (string.IsNullOrWhiteSpace(dl.FileName) || string.IsNullOrWhiteSpace(dl.Url)) return;
        string id = SafeId(dl.Id, "dl_");
        string path = $"users/{SafeId(session.LocalId)}/downloads/{id}";
        var fields = new JsonObject
        {
            ["fileName"] = StrVal(Truncate(dl.FileName, 256)),
            ["url"] = StrVal(Truncate(dl.Url, 2048)),
            ["totalBytes"] = IntVal(Math.Max(0L, dl.TotalBytes)),
            ["downloadedBytes"] = IntVal(Math.Max(0L, dl.DownloadedBytes)),
            ["status"] = StrVal(Truncate(string.IsNullOrWhiteSpace(dl.Status) ? "Completed" : dl.Status, 32)),
            ["speedLabel"] = StrVal(Truncate(dl.SpeedLabel, 64))
        };
        await CommitUpsertAsync(session.IdToken, path, fields);
    }

    // -------------------------------------------------------------------------
    // Low-Level Firestore REST Helpers
    // -------------------------------------------------------------------------

    private async Task<JsonElement?> GetDocumentAsync(string idToken, string docPath)
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, $"{FirestoreBaseUrl}/documents/{docPath}");
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", idToken);
        using var resp = await Http.SendAsync(req);
        if (resp.StatusCode == HttpStatusCode.NotFound) return null;
        if (!resp.IsSuccessStatusCode) return null;

        string json = await resp.Content.ReadAsStringAsync();
        using var doc = JsonDocument.Parse(json);
        var root = doc.RootElement.Clone();
        RecordCreatedAtFromDoc(docPath, root);
        return root;
    }

    private async Task<List<JsonElement>> ListDocumentsAsync(string idToken, string collectionPath)
    {
        var result = new List<JsonElement>();
        using var req = new HttpRequestMessage(HttpMethod.Get, $"{FirestoreBaseUrl}/documents/{collectionPath}?pageSize=120");
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", idToken);
        using var resp = await Http.SendAsync(req);
        if (!resp.IsSuccessStatusCode) return result;

        string json = await resp.Content.ReadAsStringAsync();
        using var doc = JsonDocument.Parse(json);
        if (doc.RootElement.TryGetProperty("documents", out var docsEl) && docsEl.ValueKind == JsonValueKind.Array)
        {
            foreach (var item in docsEl.EnumerateArray())
            {
                var cloned = item.Clone();
                string docPath = RelativeDocPath(cloned);
                if (!string.IsNullOrEmpty(docPath))
                {
                    RecordCreatedAtFromDoc(docPath, cloned);
                }
                result.Add(cloned);
            }
        }
        return result;
    }

    private async Task CommitUpsertAsync(string idToken, string docPath, JsonObject fields)
    {
        string? existingCreatedAt = _knownCreatedAt.TryGetValue(docPath, out string? cached) ? cached : null;
        if (string.IsNullOrEmpty(existingCreatedAt))
        {
            var probe = await GetDocumentAsync(idToken, docPath);
            if (probe.HasValue && _knownCreatedAt.TryGetValue(docPath, out string? fetched))
            {
                existingCreatedAt = fetched;
            }
        }

        var transforms = new JsonArray
        {
            new JsonObject { ["fieldPath"] = "updatedAt", ["setToServerValue"] = "REQUEST_TIME" }
        };

        if (!string.IsNullOrEmpty(existingCreatedAt))
        {
            fields["createdAt"] = new JsonObject { ["timestampValue"] = existingCreatedAt };
        }
        else
        {
            transforms.Add(new JsonObject { ["fieldPath"] = "createdAt", ["setToServerValue"] = "REQUEST_TIME" });
        }

        string fullDocName = $"projects/{VeltoCloudAuthService.FirebaseProjectId}/databases/{VeltoCloudAuthService.FirestoreDatabaseId}/documents/{docPath}";
        var writeObj = new JsonObject
        {
            ["update"] = new JsonObject
            {
                ["name"] = fullDocName,
                ["fields"] = fields
            },
            ["updateTransforms"] = transforms
        };

        var bodyObj = new JsonObject
        {
            ["writes"] = new JsonArray { writeObj }
        };

        using var req = new HttpRequestMessage(HttpMethod.Post, $"{FirestoreBaseUrl}/documents:commit");
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", idToken);
        req.Content = new StringContent(bodyObj.ToJsonString(), Encoding.UTF8, "application/json");
        using var resp = await Http.SendAsync(req);
        if (resp.IsSuccessStatusCode && string.IsNullOrEmpty(existingCreatedAt))
        {
            string respText = await resp.Content.ReadAsStringAsync();
            try
            {
                using var rDoc = JsonDocument.Parse(respText);
                if (rDoc.RootElement.TryGetProperty("commitTime", out var ctEl) && ctEl.ValueKind == JsonValueKind.String)
                {
                    _knownCreatedAt[docPath] = ctEl.GetString() ?? "";
                }
            }
            catch { }
        }
    }

    private async Task CommitCreateOnlyAsync(string idToken, string docPath, JsonObject fields)
    {
        string fullDocName = $"projects/{VeltoCloudAuthService.FirebaseProjectId}/databases/{VeltoCloudAuthService.FirestoreDatabaseId}/documents/{docPath}";
        var writeObj = new JsonObject
        {
            ["update"] = new JsonObject
            {
                ["name"] = fullDocName,
                ["fields"] = fields
            },
            ["currentDocument"] = new JsonObject { ["exists"] = false },
            ["updateTransforms"] = new JsonArray
            {
                new JsonObject { ["fieldPath"] = "createdAt", ["setToServerValue"] = "REQUEST_TIME" },
                new JsonObject { ["fieldPath"] = "updatedAt", ["setToServerValue"] = "REQUEST_TIME" }
            }
        };
        var bodyObj = new JsonObject { ["writes"] = new JsonArray { writeObj } };
        using var req = new HttpRequestMessage(HttpMethod.Post, $"{FirestoreBaseUrl}/documents:commit");
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", idToken);
        req.Content = new StringContent(bodyObj.ToJsonString(), Encoding.UTF8, "application/json");
        using var _ = await Http.SendAsync(req);
    }

    private void RecordCreatedAtFromDoc(string docPath, JsonElement docEl)
    {
        if (docEl.TryGetProperty("fields", out var fEl) &&
            fEl.TryGetProperty("createdAt", out var caEl) &&
            caEl.TryGetProperty("timestampValue", out var tsEl) &&
            tsEl.ValueKind == JsonValueKind.String)
        {
            string? val = tsEl.GetString();
            if (!string.IsNullOrWhiteSpace(val))
            {
                _knownCreatedAt[docPath] = val;
            }
        }
    }

    private static string RelativeDocPath(JsonElement docEl)
    {
        if (!docEl.TryGetProperty("name", out var nEl)) return "";
        string full = nEl.GetString() ?? "";
        const string marker = "/documents/";
        int idx = full.IndexOf(marker, StringComparison.Ordinal);
        return idx >= 0 ? full[(idx + marker.Length)..] : "";
    }

    private static string DocIdFromName(JsonElement docEl)
    {
        string rel = RelativeDocPath(docEl);
        int slash = rel.LastIndexOf('/');
        return slash >= 0 ? rel[(slash + 1)..] : rel;
    }

    private static Dictionary<string, JsonElement> ExtractFields(JsonElement docEl)
    {
        var dict = new Dictionary<string, JsonElement>(StringComparer.Ordinal);
        if (docEl.TryGetProperty("fields", out var fEl) && fEl.ValueKind == JsonValueKind.Object)
        {
            foreach (var prop in fEl.EnumerateObject())
            {
                dict[prop.Name] = prop.Value;
            }
        }
        return dict;
    }

    private static JsonObject StrVal(string val) => new() { ["stringValue"] = val ?? "" };
    private static JsonObject BoolVal(bool val) => new() { ["booleanValue"] = val };
    private static JsonObject IntVal(long val) => new() { ["integerValue"] = val.ToString() };

    private static bool TryGetStr(Dictionary<string, JsonElement> f, string key, out string value)
    {
        if (f.TryGetValue(key, out var el) && el.TryGetProperty("stringValue", out var sv))
        {
            value = sv.GetString() ?? "";
            return true;
        }
        value = "";
        return false;
    }

    private static bool TryGetBool(Dictionary<string, JsonElement> f, string key, out bool value)
    {
        if (f.TryGetValue(key, out var el) && el.TryGetProperty("booleanValue", out var bv))
        {
            value = bv.GetBoolean();
            return true;
        }
        value = false;
        return false;
    }

    private static bool TryGetInt(Dictionary<string, JsonElement> f, string key, out int value)
    {
        if (TryGetLong(f, key, out long lv))
        {
            value = (int)Math.Clamp(lv, int.MinValue, int.MaxValue);
            return true;
        }
        value = 0;
        return false;
    }

    private static bool TryGetLong(Dictionary<string, JsonElement> f, string key, out long value)
    {
        if (f.TryGetValue(key, out var el) && el.TryGetProperty("integerValue", out var iv))
        {
            if (iv.ValueKind == JsonValueKind.String && long.TryParse(iv.GetString(), out long p))
            {
                value = p;
                return true;
            }
            if (iv.ValueKind == JsonValueKind.Number && iv.TryGetInt64(out long n))
            {
                value = n;
                return true;
            }
        }
        value = 0;
        return false;
    }

    private static string SafeId(string raw, string fallbackPrefix = "id_")
    {
        var sb = new StringBuilder();
        foreach (char c in raw ?? "")
        {
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c is '_' or '.' or '-')
            {
                sb.Append(c);
            }
            else
            {
                sb.Append('_');
            }
            if (sb.Length >= 120) break;
        }
        string clean = sb.ToString();
        return string.IsNullOrEmpty(clean) ? fallbackPrefix + Guid.NewGuid().ToString("N")[..8] : clean;
    }

    private static string Truncate(string? value, int maxLen)
    {
        if (string.IsNullOrEmpty(value)) return "";
        return value.Length <= maxLen ? value : value[..maxLen];
    }

    private static bool TryParseSearchEngine(string raw, out SearchEngineKind engine)
    {
        switch ((raw ?? "").Trim().ToUpperInvariant())
        {
            case "DUCKDUCKGO":
                engine = SearchEngineKind.DuckDuckGo;
                return true;
            case "BRAVE":
                engine = SearchEngineKind.Brave;
                return true;
            case "BING":
                engine = SearchEngineKind.Bing;
                return true;
            case "YOUTUBE":
                engine = SearchEngineKind.YouTube;
                return true;
            case "PERPLEXITY":
                engine = SearchEngineKind.Perplexity;
                return true;
            case "CUSTOM":
                engine = SearchEngineKind.Custom;
                return true;
            case "GOOGLE":
                engine = SearchEngineKind.Google;
                return true;
            default:
                engine = SearchEngineKind.Google;
                return false;
        }
    }

    private static string MapWindowsThemeToAndroid(string themeId) => (themeId ?? "").ToLowerInvariant() switch
    {
        "glass_gradient" => "GLASS_GRADIENT",
        "emerald" => "EMERALD_CYBER",
        "sunset" or "cyberpunk" => "SUNSET_CORAL",
        "midnight" or "crimson" => "MIDNIGHT_GOLD",
        "daylight" => "ARCTIC_FROST",
        _ => "VELTO_OCEAN"
    };

    private static string MapAndroidThemeToWindows(string themeStyle, bool darkMode) => (themeStyle ?? "").ToUpperInvariant() switch
    {
        "GLASS_GRADIENT" => "glass_gradient",
        "EMERALD_CYBER" => "emerald",
        "SUNSET_CORAL" => "cyberpunk",
        "MIDNIGHT_GOLD" => "crimson",
        "ARCTIC_FROST" => darkMode ? "obsidian" : "daylight",
        "VELTO_OCEAN" => darkMode ? "aurora" : "daylight",
        _ => ""
    };
}
