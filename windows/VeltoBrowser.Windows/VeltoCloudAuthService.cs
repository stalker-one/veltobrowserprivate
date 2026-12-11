using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace VeltoBrowser.Windows;

public sealed class VeltoAuthSession
{
    public string LocalId { get; set; } = "";
    public string Email { get; set; } = "";
    public string DisplayName { get; set; } = "";
    public string PhotoUrl { get; set; } = "";
    public string IdToken { get; set; } = "";
    public string RefreshToken { get; set; } = "";
    public DateTimeOffset ExpiresAtUtc { get; set; } = DateTimeOffset.MinValue;

    public bool IsValid => !string.IsNullOrWhiteSpace(LocalId) && !string.IsNullOrWhiteSpace(RefreshToken);
    public bool IsTokenFresh => !string.IsNullOrWhiteSpace(IdToken) && ExpiresAtUtc > DateTimeOffset.UtcNow.AddMinutes(5);
}

public static class VeltoCloudAuthService
{
    public const string FirebaseProjectId = "gen-lang-client-0724859608";
    public const string FirestoreDatabaseId = "ai-studio-android-veltobro-4b0ac021-f822-423e-8d44-c78731216921";
    public const string FirebaseApiKey = "AIzaSyDgodzeBy-yUBPhqZfZaRC-PcymurYbhK0";
    public const string GoogleWebClientId = "164950357423-ifl4s3b59ht8mnrl8fledpfmmpiqsas3.apps.googleusercontent.com";
    public const string FirebaseAuthHandlerUri = "https://gen-lang-client-0724859608.firebaseapp.com/__/auth/handler";

    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(25) };
    private static readonly byte[] Entropy = Encoding.UTF8.GetBytes("VeltoBrowser.FirebaseSession.DPAPI.v1");
    private static string SessionPath => Path.Combine(VeltoStorage.AppDataDirectory, "auth_session.dat");

    static VeltoCloudAuthService()
    {
        Http.DefaultRequestHeaders.UserAgent.ParseAdd("VeltoBrowser-Windows/1.1");
    }

    public static VeltoAuthSession? LoadSession()
    {
        try
        {
            if (!File.Exists(SessionPath)) return null;
            byte[] encrypted = File.ReadAllBytes(SessionPath);
            byte[] raw = ProtectedData.Unprotect(encrypted, Entropy, DataProtectionScope.CurrentUser);
            var session = JsonSerializer.Deserialize<VeltoAuthSession>(Encoding.UTF8.GetString(raw));
            return session is { IsValid: true } ? session : null;
        }
        catch
        {
            return null;
        }
    }

    public static void SaveSession(VeltoAuthSession? session)
    {
        try
        {
            if (session == null || !session.IsValid)
            {
                if (File.Exists(SessionPath)) File.Delete(SessionPath);
                return;
            }
            string json = JsonSerializer.Serialize(session);
            byte[] encrypted = ProtectedData.Protect(Encoding.UTF8.GetBytes(json), Entropy, DataProtectionScope.CurrentUser);
            File.WriteAllBytes(SessionPath, encrypted);
        }
        catch
        {
            // Ignore transient DPAPI write failure safely
        }
    }

    public static void SignOut() => SaveSession(null);

    public static async Task<bool> EnsureValidIdTokenAsync(VeltoAuthSession session)
    {
        if (!session.IsValid) return false;
        if (session.IsTokenFresh) return true;

        try
        {
            string url = $"https://securetoken.googleapis.com/v1/token?key={FirebaseApiKey}";
            using var content = new FormUrlEncodedContent(new Dictionary<string, string>
            {
                ["grant_type"] = "refresh_token",
                ["refresh_token"] = session.RefreshToken
            });
            using var resp = await Http.PostAsync(url, content);
            if (!resp.IsSuccessStatusCode) return false;
            string body = await resp.Content.ReadAsStringAsync();
            using var doc = JsonDocument.Parse(body);
            var root = doc.RootElement;
            string idToken = root.TryGetProperty("id_token", out var idEl) ? idEl.GetString() ?? "" : "";
            string refresh = root.TryGetProperty("refresh_token", out var rfEl) ? rfEl.GetString() ?? session.RefreshToken : session.RefreshToken;
            string userId = root.TryGetProperty("user_id", out var uidEl) ? uidEl.GetString() ?? session.LocalId : session.LocalId;
            int expiresIn = 3600;
            if (root.TryGetProperty("expires_in", out var expEl) && int.TryParse(expEl.GetString(), out int parsed))
            {
                expiresIn = parsed;
            }
            if (string.IsNullOrWhiteSpace(idToken)) return false;

            session.IdToken = idToken;
            session.RefreshToken = refresh;
            session.LocalId = userId;
            session.ExpiresAtUtc = DateTimeOffset.UtcNow.AddSeconds(Math.Max(60, expiresIn));
            SaveSession(session);
            return true;
        }
        catch
        {
            return false;
        }
    }

    public static async Task<(bool Ok, VeltoAuthSession? Session, string Error)> SignInWithGoogleAsync(
        IWin32Window owner,
        CoreWebView2Environment? sharedEnv,
        VeltoThemePalette palette)
    {
        try
        {
            using var dialog = new GoogleSignInDialog(sharedEnv, palette);
            if (dialog.ShowDialog(owner) != DialogResult.OK || string.IsNullOrWhiteSpace(dialog.GoogleIdToken))
            {
                return (false, null, dialog.ErrorMessage ?? "Sign-in cancelled");
            }

            string endpoint = $"https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key={FirebaseApiKey}";
            string payloadJson = JsonSerializer.Serialize(new
            {
                postBody = $"id_token={Uri.EscapeDataString(dialog.GoogleIdToken)}&providerId=google.com",
                requestUri = FirebaseAuthHandlerUri,
                returnIdpCredential = true,
                returnSecureToken = true
            });
            using var content = new StringContent(payloadJson, Encoding.UTF8, "application/json");
            using var resp = await Http.PostAsync(endpoint, content);
            string body = await resp.Content.ReadAsStringAsync();
            if (!resp.IsSuccessStatusCode)
            {
                return (false, null, $"Firebase authentication failed ({(int)resp.StatusCode})");
            }

            using var doc = JsonDocument.Parse(body);
            var root = doc.RootElement;
            string localId = root.TryGetProperty("localId", out var lEl) ? lEl.GetString() ?? "" : "";
            string idToken = root.TryGetProperty("idToken", out var tEl) ? tEl.GetString() ?? "" : "";
            string refresh = root.TryGetProperty("refreshToken", out var rEl) ? rEl.GetString() ?? "" : "";
            string email = root.TryGetProperty("email", out var eEl) ? eEl.GetString() ?? "" : "";
            string displayName = root.TryGetProperty("displayName", out var dEl) ? dEl.GetString() ?? "" : "";
            string photoUrl = root.TryGetProperty("photoUrl", out var pEl) ? pEl.GetString() ?? "" : "";
            int expiresIn = 3600;
            if (root.TryGetProperty("expiresIn", out var xEl) && int.TryParse(xEl.GetString(), out int parsed))
            {
                expiresIn = parsed;
            }

            if (string.IsNullOrWhiteSpace(localId) || string.IsNullOrWhiteSpace(idToken))
            {
                return (false, null, "Firebase response did not contain a valid session token");
            }

            var session = new VeltoAuthSession
            {
                LocalId = localId,
                Email = email,
                DisplayName = string.IsNullOrWhiteSpace(displayName) ? email : displayName,
                PhotoUrl = photoUrl,
                IdToken = idToken,
                RefreshToken = refresh,
                ExpiresAtUtc = DateTimeOffset.UtcNow.AddSeconds(Math.Max(60, expiresIn))
            };
            SaveSession(session);
            return (true, session, "");
        }
        catch (Exception ex)
        {
            return (false, null, ex.Message);
        }
    }

    private sealed class GoogleSignInDialog : Form
    {
        private readonly CoreWebView2Environment? _env;
        private readonly WebView2 _webView = new() { Dock = DockStyle.Fill };
        private readonly Panel _headerBar = new()
        {
            Dock = DockStyle.Top,
            Height = 46,
            Padding = new Padding(12, 6, 12, 6)
        };
        private readonly Panel _logoBox = new() { Size = new Size(30, 30), Location = new Point(12, 8) };
        private readonly Label _titleLbl = new()
        {
            AutoSize = true,
            Location = new Point(50, 6),
            Font = new Font("Segoe UI", 9.5f, FontStyle.Bold),
            Text = "Velto-Browser · Sign in with Google"
        };
        private readonly Label _subLbl = new()
        {
            AutoSize = true,
            Location = new Point(50, 24),
            Font = new Font("Segoe UI", 8f, FontStyle.Regular),
            Text = "Cloud sync across Windows & Android"
        };

        public string? GoogleIdToken { get; private set; }
        public string? ErrorMessage { get; private set; }

        public GoogleSignInDialog(CoreWebView2Environment? env, VeltoThemePalette palette)
        {
            _env = env;
            Text = "Sign in with Google — Velto-Browser";
            Size = new Size(540, 690);
            MinimumSize = new Size(440, 560);
            StartPosition = FormStartPosition.CenterParent;
            FormBorderStyle = FormBorderStyle.Sizable;
            ShowInTaskbar = false;
            Icon = VeltoThemePalette.LoadAppIcon();
            BackColor = palette.WindowBg;
            ForeColor = palette.TextPrimary;
            _headerBar.BackColor = palette.ToolbarBg;
            _headerBar.Paint += (_, e) =>
            {
                using var borderPen = new Pen(palette.Border, 1f);
                e.Graphics.DrawLine(borderPen, 0, _headerBar.Height - 1, _headerBar.Width, _headerBar.Height - 1);
            };
            _logoBox.BackColor = Color.Transparent;
            _logoBox.Paint += (_, e) =>
            {
                VeltoVectorIcons.DrawBrandCompass(e.Graphics, new RectangleF(1, 1, 28, 28), isIncognito: false, withLauncherBadge: true);
            };
            _titleLbl.ForeColor = palette.TextPrimary;
            _titleLbl.BackColor = Color.Transparent;
            _subLbl.ForeColor = palette.TextMuted;
            _subLbl.BackColor = Color.Transparent;
            _headerBar.Controls.AddRange(new Control[] { _logoBox, _titleLbl, _subLbl });
            _webView.DefaultBackgroundColor = palette.WindowBg;
            VeltoThemePalette.ApplyWindowTitleBarTheme(this, palette.IsDark);

            Controls.Add(_webView);
            Controls.Add(_headerBar);

            Shown += async (_, _) => await InitializeOAuthWebViewAsync();
        }

        private async Task InitializeOAuthWebViewAsync()
        {
            try
            {
                if (_env != null)
                {
                    await _webView.EnsureCoreWebView2Async(_env);
                }
                else
                {
                    await _webView.EnsureCoreWebView2Async();
                }

                var core = _webView.CoreWebView2;
                core.Settings.UserAgent =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

                core.NavigationStarting += (_, e) =>
                {
                    if (TryCaptureRedirect(e.Uri))
                    {
                        e.Cancel = true;
                    }
                };
                core.SourceChanged += (_, _) =>
                {
                    TryCaptureRedirect(core.Source);
                };

                string nonce = Guid.NewGuid().ToString("N");
                string oauthUrl =
                    "https://accounts.google.com/o/oauth2/v2/auth" +
                    $"?client_id={Uri.EscapeDataString(GoogleWebClientId)}" +
                    $"&redirect_uri={Uri.EscapeDataString(FirebaseAuthHandlerUri)}" +
                    "&response_type=id_token" +
                    $"&scope={Uri.EscapeDataString("openid email profile")}" +
                    $"&nonce={Uri.EscapeDataString(nonce)}" +
                    "&prompt=select_account";

                core.Navigate(oauthUrl);
            }
            catch (Exception ex)
            {
                ErrorMessage = ex.Message;
                DialogResult = DialogResult.Cancel;
                Close();
            }
        }

        private bool TryCaptureRedirect(string? uri)
        {
            if (string.IsNullOrWhiteSpace(uri)) return false;
            if (!uri.StartsWith(FirebaseAuthHandlerUri, StringComparison.OrdinalIgnoreCase)) return false;

            string? token = ExtractParam(uri, "id_token");
            string? err = ExtractParam(uri, "error");
            if (!string.IsNullOrWhiteSpace(token))
            {
                GoogleIdToken = token;
                BeginInvoke(() =>
                {
                    DialogResult = DialogResult.OK;
                    Close();
                });
                return true;
            }
            if (!string.IsNullOrWhiteSpace(err))
            {
                ErrorMessage = err;
                BeginInvoke(() =>
                {
                    DialogResult = DialogResult.Cancel;
                    Close();
                });
                return true;
            }
            return false;
        }

        private static string? ExtractParam(string uri, string key)
        {
            int hashIdx = uri.IndexOf('#');
            int queryIdx = uri.IndexOf('?');
            foreach (string? segment in new[]
            {
                hashIdx >= 0 && hashIdx + 1 < uri.Length ? uri[(hashIdx + 1)..] : null,
                queryIdx >= 0 && queryIdx + 1 < uri.Length ? uri[(queryIdx + 1)..].Split('#')[0] : null
            })
            {
                if (string.IsNullOrEmpty(segment)) continue;
                foreach (string pair in segment.Split('&', StringSplitOptions.RemoveEmptyEntries))
                {
                    int eq = pair.IndexOf('=');
                    if (eq <= 0) continue;
                    string k = Uri.UnescapeDataString(pair[..eq]);
                    if (string.Equals(k, key, StringComparison.OrdinalIgnoreCase))
                    {
                        return Uri.UnescapeDataString(pair[(eq + 1)..]);
                    }
                }
            }
            return null;
        }
    }
}
