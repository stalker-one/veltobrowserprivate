using System;
using System.Collections.Generic;
using System.Linq;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace VeltoBrowser.Windows;

public sealed class BackupSummaryCounts
{
    [JsonPropertyName("bookmarks")]
    public int Bookmarks { get; set; }

    [JsonPropertyName("history")]
    public int History { get; set; }

    [JsonPropertyName("passwords")]
    public int Passwords { get; set; }
}

public sealed class EncryptedBackupEnvelope
{
    [JsonPropertyName("format")]
    public string Format { get; set; } = "velto-encrypted-backup";

    [JsonPropertyName("version")]
    public int Version { get; set; } = 1;

    [JsonPropertyName("exportedAtUtc")]
    public string ExportedAtUtc { get; set; } = "";

    [JsonPropertyName("accountEmail")]
    public string AccountEmail { get; set; } = "";

    [JsonPropertyName("kdf")]
    public string Kdf { get; set; } = "PBKDF2WithHmacSHA256";

    [JsonPropertyName("iterations")]
    public int Iterations { get; set; } = 120_000;

    [JsonPropertyName("cipher")]
    public string Cipher { get; set; } = "AES-256-GCM";

    [JsonPropertyName("salt")]
    public string Salt { get; set; } = "";

    [JsonPropertyName("iv")]
    public string Iv { get; set; } = "";

    [JsonPropertyName("ciphertext")]
    public string Ciphertext { get; set; } = "";

    [JsonPropertyName("summary")]
    public BackupSummaryCounts Summary { get; set; } = new();
}

public sealed class BackupBookmarkDto
{
    [JsonPropertyName("id")]
    public string Id { get; set; } = "";

    [JsonPropertyName("title")]
    public string Title { get; set; } = "";

    [JsonPropertyName("url")]
    public string Url { get; set; } = "";

    [JsonPropertyName("folder")]
    public string Folder { get; set; } = "Bookmarks Bar";

    [JsonPropertyName("createdAt")]
    public string CreatedAt { get; set; } = "";
}

public sealed class BackupHistoryDto
{
    [JsonPropertyName("id")]
    public string Id { get; set; } = "";

    [JsonPropertyName("title")]
    public string Title { get; set; } = "";

    [JsonPropertyName("url")]
    public string Url { get; set; } = "";

    [JsonPropertyName("timeLabel")]
    public string TimeLabel { get; set; } = "";

    [JsonPropertyName("visitedAt")]
    public string VisitedAt { get; set; } = "";

    [JsonPropertyName("visitedAtMs")]
    public long VisitedAtMs { get; set; }

    [JsonPropertyName("group")]
    public string Group { get; set; } = "TODAY";

    [JsonPropertyName("domain")]
    public string Domain { get; set; } = "";
}

public sealed class BackupPasswordDto
{
    [JsonPropertyName("id")]
    public string Id { get; set; } = "";

    [JsonPropertyName("siteName")]
    public string SiteName { get; set; } = "";

    [JsonPropertyName("siteUrl")]
    public string SiteUrl { get; set; } = "";

    [JsonPropertyName("username")]
    public string Username { get; set; } = "";

    [JsonPropertyName("password")]
    public string Password { get; set; } = "";

    [JsonPropertyName("notes")]
    public string Notes { get; set; } = "";

    [JsonPropertyName("updatedAt")]
    public string UpdatedAt { get; set; } = "";
}

public sealed class DecryptedBackupPayload
{
    [JsonPropertyName("exportedAtUtc")]
    public string ExportedAtUtc { get; set; } = "";

    [JsonPropertyName("accountEmail")]
    public string AccountEmail { get; set; } = "";

    [JsonPropertyName("bookmarks")]
    public List<BackupBookmarkDto> Bookmarks { get; set; } = new();

    [JsonPropertyName("history")]
    public List<BackupHistoryDto> History { get; set; } = new();

    [JsonPropertyName("passwords")]
    public List<BackupPasswordDto> Passwords { get; set; } = new();
}

public static class VeltoBackupService
{
    private const int SaltLength = 16;
    private const int IvLength = 12;
    private const int TagLength = 16;
    private const int KeyLength = 32;
    private const int DefaultIterations = 120_000;

    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        WriteIndented = true,
        PropertyNameCaseInsensitive = true
    };

    public static string ExportEncryptedJson(
        string passphrase,
        string accountEmail,
        IReadOnlyList<BookmarkEntry> bookmarks,
        IReadOnlyList<HistoryEntry> history,
        IReadOnlyList<SavedPasswordEntry> passwords,
        bool includeBookmarks = true,
        bool includeHistory = true,
        bool includePasswords = true)
    {
        if (string.IsNullOrEmpty(passphrase) || passphrase.Length < 6)
        {
            throw new ArgumentException("Passphrase must be at least 6 characters.");
        }

        string nowIso = DateTimeOffset.UtcNow.ToString("O");
        var payload = new DecryptedBackupPayload
        {
            ExportedAtUtc = nowIso,
            AccountEmail = accountEmail ?? "",
            Bookmarks = includeBookmarks
                ? bookmarks.Select(b => new BackupBookmarkDto
                {
                    Id = b.Id,
                    Title = b.Title,
                    Url = b.Url,
                    Folder = "Bookmarks Bar",
                    CreatedAt = b.CreatedAt
                }).ToList()
                : new List<BackupBookmarkDto>(),
            History = includeHistory
                ? history.Select(h => new BackupHistoryDto
                {
                    Id = h.Id,
                    Title = h.Title,
                    Url = h.Url,
                    TimeLabel = h.VisitedAt,
                    VisitedAt = h.VisitedAt,
                    VisitedAtMs = h.VisitedAtMs,
                    Group = HistoryEntry.NormalizeGroupName(h.GroupName, h.VisitedAtMs),
                    Domain = string.IsNullOrWhiteSpace(h.Domain) ? HistoryEntry.ExtractDomain(h.Url) : h.Domain
                }).ToList()
                : new List<BackupHistoryDto>(),
            Passwords = includePasswords
                ? passwords.Select(p => new BackupPasswordDto
                {
                    Id = p.Id,
                    SiteName = p.SiteName,
                    SiteUrl = p.SiteUrl,
                    Username = p.Username,
                    Password = p.Password,
                    Notes = p.Notes,
                    UpdatedAt = p.UpdatedAt
                }).ToList()
                : new List<BackupPasswordDto>()
        };

        byte[] plainBytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(payload, JsonOptions));
        byte[] salt = RandomNumberGenerator.GetBytes(SaltLength);
        byte[] iv = RandomNumberGenerator.GetBytes(IvLength);
        byte[] key = Array.Empty<byte>();
        try
        {
            key = Rfc2898DeriveBytes.Pbkdf2(
                Encoding.UTF8.GetBytes(passphrase),
                salt,
                DefaultIterations,
                HashAlgorithmName.SHA256,
                KeyLength);

            byte[] cipher = new byte[plainBytes.Length];
            byte[] tag = new byte[TagLength];
            using (var gcm = new AesGcm(key, TagLength))
            {
                gcm.Encrypt(iv, plainBytes, cipher, tag);
            }

            byte[] combined = new byte[cipher.Length + TagLength];
            Buffer.BlockCopy(cipher, 0, combined, 0, cipher.Length);
            Buffer.BlockCopy(tag, 0, combined, cipher.Length, TagLength);

            var envelope = new EncryptedBackupEnvelope
            {
                Format = "velto-encrypted-backup",
                Version = 1,
                ExportedAtUtc = nowIso,
                AccountEmail = accountEmail ?? "",
                Kdf = "PBKDF2WithHmacSHA256",
                Iterations = DefaultIterations,
                Cipher = "AES-256-GCM",
                Salt = Convert.ToBase64String(salt),
                Iv = Convert.ToBase64String(iv),
                Ciphertext = Convert.ToBase64String(combined),
                Summary = new BackupSummaryCounts
                {
                    Bookmarks = payload.Bookmarks.Count,
                    History = payload.History.Count,
                    Passwords = payload.Passwords.Count
                }
            };
            return JsonSerializer.Serialize(envelope, JsonOptions);
        }
        finally
        {
            Array.Clear(plainBytes);
            if (key.Length > 0) Array.Clear(key);
        }
    }

    public static DecryptedBackupPayload DecryptEncryptedJson(string backupJson, string passphrase)
    {
        if (string.IsNullOrWhiteSpace(backupJson))
        {
            throw new ArgumentException("Backup file is empty.");
        }
        if (string.IsNullOrEmpty(passphrase))
        {
            throw new ArgumentException("Enter your backup passphrase.");
        }

        var envelope = JsonSerializer.Deserialize<EncryptedBackupEnvelope>(backupJson, JsonOptions)
            ?? throw new InvalidOperationException("Unrecognized backup JSON format.");
        if (!string.Equals(envelope.Format, "velto-encrypted-backup", StringComparison.Ordinal))
        {
            throw new InvalidOperationException("This file is not a Velto encrypted backup.");
        }
        if (envelope.Version != 1)
        {
            throw new InvalidOperationException($"Unsupported backup version: {envelope.Version}.");
        }

        byte[] salt = Convert.FromBase64String(envelope.Salt);
        byte[] iv = Convert.FromBase64String(envelope.Iv);
        byte[] combined = Convert.FromBase64String(envelope.Ciphertext);
        if (salt.Length != SaltLength || iv.Length != IvLength || combined.Length < TagLength)
        {
            throw new InvalidOperationException("Encrypted backup payload is corrupted.");
        }

        int iterations = Math.Clamp(envelope.Iterations <= 0 ? DefaultIterations : envelope.Iterations, 10_000, 1_000_000);
        int cipherLen = combined.Length - TagLength;
        byte[] cipher = new byte[cipherLen];
        byte[] tag = new byte[TagLength];
        Buffer.BlockCopy(combined, 0, cipher, 0, cipherLen);
        Buffer.BlockCopy(combined, cipherLen, tag, 0, TagLength);

        byte[] key = Array.Empty<byte>();
        byte[] plain = new byte[cipherLen];
        try
        {
            key = Rfc2898DeriveBytes.Pbkdf2(
                Encoding.UTF8.GetBytes(passphrase),
                salt,
                iterations,
                HashAlgorithmName.SHA256,
                KeyLength);

            using (var gcm = new AesGcm(key, TagLength))
            {
                gcm.Decrypt(iv, cipher, tag, plain);
            }

            string json = Encoding.UTF8.GetString(plain);
            return JsonSerializer.Deserialize<DecryptedBackupPayload>(json, JsonOptions)
                ?? new DecryptedBackupPayload();
        }
        catch (CryptographicException)
        {
            throw new InvalidOperationException("Incorrect passphrase or tampered backup file.");
        }
        finally
        {
            if (key.Length > 0) Array.Clear(key);
            Array.Clear(plain);
        }
    }
}
