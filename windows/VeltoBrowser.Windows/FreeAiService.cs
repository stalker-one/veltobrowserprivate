using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;

namespace VeltoBrowser.Windows;

/// <summary>
/// Permanently free, zero-API-key AI client for Velto-Browser Desktop.
/// Matches the Android FreeAiClient pipeline: Pollinations OpenAI-compatible &amp; direct GET
/// with automatic fallback to DuckDuckGo Instant Answer and Wikipedia REST summaries.
/// </summary>
public static class FreeAiService
{
    private static readonly HttpClient Http = new()
    {
        Timeout = TimeSpan.FromSeconds(28)
    };

    static FreeAiService()
    {
        Http.DefaultRequestHeaders.UserAgent.ParseAdd("VeltoBrowser-Desktop/1.1");
    }

    public sealed class FreeAiResult
    {
        public bool Ok { get; init; }
        public string Text { get; init; } = "";
        public string Engine { get; init; } = "Velto Free AI";
        public List<string> FollowUps { get; init; } = new();
    }

    public static async Task<FreeAiResult> AskAsync(string query, CancellationToken ct = default)
    {
        string clean = (query ?? "").Trim();
        if (clean.Length == 0)
        {
            return new FreeAiResult { Ok = false, Text = "Enter a question or topic to analyze." };
        }

        string? answer = await TryPollinationsOpenAiAsync(
            "https://text.pollinations.ai/openai",
            clean,
            "openai",
            usePlaceholderBearer: false,
            ct);

        if (string.IsNullOrWhiteSpace(answer))
        {
            answer = await TryPollinationsOpenAiAsync(
                "https://gen.pollinations.ai/v1/chat/completions",
                clean,
                "openai",
                usePlaceholderBearer: true,
                ct);
        }

        if (string.IsNullOrWhiteSpace(answer))
        {
            answer = await TryPollinationsDirectGetAsync(clean, "openai", ct)
                ?? await TryPollinationsDirectGetAsync(clean, "mistral", ct);
        }

        if (!string.IsNullOrWhiteSpace(answer))
        {
            return new FreeAiResult
            {
                Ok = true,
                Text = answer.Trim(),
                Engine = "Velto Free AI · Zero Key",
                FollowUps = ExtractFollowUps(answer)
            };
        }

        var webFallback = await LookupLiveWebAsync(clean, ct);
        if (webFallback.Ok) return webFallback;

        return new FreeAiResult
        {
            Ok = false,
            Text = "Free AI servers are temporarily unreachable. Check your internet connection or try a shorter query.",
            Engine = "Velto Free AI"
        };
    }

    public static async Task<FreeAiResult> LookupLiveWebAsync(string query, CancellationToken ct = default)
    {
        string clean = (query ?? "").Trim();
        if (clean.Length == 0)
        {
            return new FreeAiResult { Ok = false, Text = "Enter a search topic for live web detail." };
        }

        string? ddg = await TryDuckDuckGoInstantAnswerAsync(clean, ct);
        if (!string.IsNullOrWhiteSpace(ddg))
        {
            return new FreeAiResult
            {
                Ok = true,
                Text = ddg,
                Engine = "DuckDuckGo Instant Answer (Free Live Web)",
                FollowUps = new List<string>
                {
                    $"Predict future trends for {clean}",
                    $"Pros and cons of {clean}",
                    $"Compare alternatives to {clean}"
                }
            };
        }

        string? wiki = await TryWikipediaSummaryAsync(clean, ct);
        if (!string.IsNullOrWhiteSpace(wiki))
        {
            return new FreeAiResult
            {
                Ok = true,
                Text = wiki,
                Engine = "Wikipedia Summary (Free Live Web)",
                FollowUps = new List<string>
                {
                    $"Key takeaways and history of {clean}",
                    $"Explain {clean} simply",
                    $"What is predicted next for {clean}?"
                }
            };
        }

        return new FreeAiResult
        {
            Ok = false,
            Text = $"No instant web answer found for \"{clean}\".",
            Engine = "Live Web Lookup"
        };
    }

    private static async Task<string?> TryPollinationsOpenAiAsync(
        string endpoint,
        string prompt,
        string model,
        bool usePlaceholderBearer,
        CancellationToken ct)
    {
        try
        {
            var payload = JsonSerializer.Serialize(new
            {
                model,
                messages = new[]
                {
                    new
                    {
                        role = "system",
                        content = "You are Velto Free AI inside Velto-Browser Desktop (100% free, zero API key). Provide structured detail: Quick Answer, Key Facts, Predictions/What to Expect Next, and 2-3 follow-up questions starting with '? '."
                    },
                    new { role = "user", content = prompt }
                },
                @private = true
            });

            using var req = new HttpRequestMessage(HttpMethod.Post, endpoint)
            {
                Content = new StringContent(payload, Encoding.UTF8, "application/json")
            };
            req.Headers.Accept.Add(new MediaTypeWithQualityHeaderValue("application/json"));
            if (usePlaceholderBearer)
            {
                req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", "not-needed");
            }

            using var resp = await Http.SendAsync(req, ct);
            if (!resp.IsSuccessStatusCode) return null;
            string body = (await resp.Content.ReadAsStringAsync(ct)).Trim();
            return ParseCompletionBody(body);
        }
        catch
        {
            return null;
        }
    }

    private static async Task<string?> TryPollinationsDirectGetAsync(string prompt, string model, CancellationToken ct)
    {
        try
        {
            string trimmed = prompt.Length > 900 ? prompt[..900] : prompt;
            string encoded = Uri.EscapeDataString(trimmed);
            string url = $"https://text.pollinations.ai/{encoded}?model={Uri.EscapeDataString(model)}";
            using var resp = await Http.GetAsync(url, ct);
            if (!resp.IsSuccessStatusCode) return null;
            string body = (await resp.Content.ReadAsStringAsync(ct)).Trim();
            return ParseCompletionBody(body);
        }
        catch
        {
            return null;
        }
    }

    private static string? ParseCompletionBody(string body)
    {
        if (string.IsNullOrWhiteSpace(body)) return null;
        string head = body.Length > 120 ? body[..120].ToLowerInvariant() : body.ToLowerInvariant();
        if (head.Contains("<!doctype html") || head.Contains("<html")) return null;

        if (body.StartsWith('{'))
        {
            try
            {
                using var doc = JsonDocument.Parse(body);
                var root = doc.RootElement;
                if (root.TryGetProperty("choices", out var choices) &&
                    choices.ValueKind == JsonValueKind.Array &&
                    choices.GetArrayLength() > 0)
                {
                    var first = choices[0];
                    if (first.TryGetProperty("message", out var msg) &&
                        msg.TryGetProperty("content", out var content))
                    {
                        string? s = content.GetString()?.Trim();
                        if (!string.IsNullOrWhiteSpace(s)) return s;
                    }
                    if (first.TryGetProperty("text", out var txt))
                    {
                        string? s = txt.GetString()?.Trim();
                        if (!string.IsNullOrWhiteSpace(s)) return s;
                    }
                }
                if (root.TryGetProperty("response", out var direct))
                {
                    string? s = direct.GetString()?.Trim();
                    if (!string.IsNullOrWhiteSpace(s)) return s;
                }
            }
            catch
            {
                // Fall back to plain text
            }
        }
        return body.Length < 24000 ? body : body[..24000];
    }

    private static async Task<string?> TryDuckDuckGoInstantAnswerAsync(string query, CancellationToken ct)
    {
        try
        {
            string url = $"https://api.duckduckgo.com/?q={Uri.EscapeDataString(query)}&format=json&no_html=1&skip_disambig=1";
            using var resp = await Http.GetAsync(url, ct);
            if (!resp.IsSuccessStatusCode) return null;
            using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync(ct));
            var root = doc.RootElement;

            string answer = root.TryGetProperty("Answer", out var a) ? a.GetString()?.Trim() ?? "" : "";
            string abs = root.TryGetProperty("AbstractText", out var ab) ? ab.GetString()?.Trim() ?? "" : "";
            string def = root.TryGetProperty("Definition", out var d) ? d.GetString()?.Trim() ?? "" : "";
            string heading = root.TryGetProperty("Heading", out var h) ? h.GetString()?.Trim() ?? query : query;

            var related = new List<string>();
            if (root.TryGetProperty("RelatedTopics", out var topics) && topics.ValueKind == JsonValueKind.Array)
            {
                foreach (var item in topics.EnumerateArray())
                {
                    if (item.TryGetProperty("Text", out var t))
                    {
                        string? text = t.GetString()?.Trim();
                        if (!string.IsNullOrWhiteSpace(text)) related.Add(text);
                    }
                    if (related.Count >= 4) break;
                }
            }

            string summary = !string.IsNullOrEmpty(answer) ? answer
                : !string.IsNullOrEmpty(abs) ? abs
                : !string.IsNullOrEmpty(def) ? def : "";

            if (string.IsNullOrEmpty(summary) && related.Count == 0) return null;

            var sb = new StringBuilder();
            sb.AppendLine(string.IsNullOrWhiteSpace(heading) ? query : heading);
            sb.AppendLine();
            sb.AppendLine(string.IsNullOrWhiteSpace(summary) ? $"Related details for \"{query}\":" : summary);
            if (related.Count > 0)
            {
                sb.AppendLine();
                sb.AppendLine("Key points:");
                foreach (string point in related) sb.AppendLine($"• {point}");
            }
            return sb.ToString().Trim();
        }
        catch
        {
            return null;
        }
    }

    private static async Task<string?> TryWikipediaSummaryAsync(string query, CancellationToken ct)
    {
        try
        {
            string searchUrl = $"https://en.wikipedia.org/w/api.php?action=opensearch&search={Uri.EscapeDataString(query)}&limit=3&namespace=0&format=json";
            using var sResp = await Http.GetAsync(searchUrl, ct);
            if (!sResp.IsSuccessStatusCode) return null;
            using var sDoc = JsonDocument.Parse(await sResp.Content.ReadAsStringAsync(ct));
            if (sDoc.RootElement.GetArrayLength() < 2) return null;
            var titles = sDoc.RootElement[1];
            if (titles.ValueKind != JsonValueKind.Array || titles.GetArrayLength() == 0) return null;
            string? topTitle = titles[0].GetString()?.Trim();
            if (string.IsNullOrWhiteSpace(topTitle)) return null;

            string slug = Uri.EscapeDataString(topTitle.Replace(' ', '_'));
            using var resp = await Http.GetAsync($"https://en.wikipedia.org/api/rest_v1/page/summary/{slug}", ct);
            if (!resp.IsSuccessStatusCode) return null;
            using var doc = JsonDocument.Parse(await resp.Content.ReadAsStringAsync(ct));
            string extract = doc.RootElement.TryGetProperty("extract", out var e) ? e.GetString()?.Trim() ?? "" : "";
            if (string.IsNullOrWhiteSpace(extract)) return null;
            string title = doc.RootElement.TryGetProperty("title", out var t) ? t.GetString()?.Trim() ?? topTitle : topTitle;
            return $"{title}\n\n{extract}";
        }
        catch
        {
            return null;
        }
    }

    private static List<string> ExtractFollowUps(string text)
    {
        return text.Split('\n')
            .Select(l => l.Trim())
            .Where(l => l.StartsWith("? ", StringComparison.Ordinal) || (l.EndsWith('?') && l.Length is >= 14 and <= 96))
            .Select(l => l.TrimStart('?', '•', '-', ' ').Trim())
            .Where(l => l.Length > 0)
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .Take(3)
            .ToList();
    }
}
