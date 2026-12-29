using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Imaging;
using System.IO;
using System.Net.NetworkInformation;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace VeltoBrowser.Windows;

public enum VeltoIconKind
{
    Back,
    Forward,
    Reload,
    Stop,
    Home,
    Search,
    Lock,
    Shield,
    Key,
    Star,
    StarFilled,
    Plus,
    Close,
    Download,
    Extension,
    SpeedTest,
    History,
    Settings,
    MoreDots,
    Sun,
    Moon,
    Incognito,
    Globe,
    Menu,
    Find,
    Print,
    Restore,
    Bookmark,
    BrandCompass,
    BrandCompassPlain,
    Palette,
    ImageUpload,
    Unlock,
    Sidebar,
    LayoutGrid,
    ArrowGo,
    WindowMinimize,
    WindowMaximize,
    WindowRestore,
    UserAccount,
    CloudSync,
    QrScan,
    Pin,
    PinFilled,
    VpnShield,
    FakeFill
}

public sealed class VeltoThemePalette
{
    public bool IsDark { get; init; }
    public bool IsIncognito { get; init; }
    public Color WindowBg { get; init; }
    public Color TabStripBg { get; init; }
    public Color ToolbarBg { get; init; }
    public Color CardBg { get; init; }
    public Color OmniboxBg { get; init; }
    public Color OmniboxFocusBg { get; init; }
    public Color Border { get; init; }
    public Color TextPrimary { get; init; }
    public Color TextMuted { get; init; }
    public Color Accent { get; init; }
    public Color Cyan { get; init; }
    public Color AccentSoft { get; init; }
    public Color Emerald { get; init; }
    public Color Amber { get; init; }
    public Color Rose { get; init; }
    public Color HoverOverlay { get; init; }

    public string ThemeId { get; init; } = "aurora";
    public Color GlowSecondary { get; init; }

    public static Icon? LoadAppIcon()
    {
        try
        {
            var asm = Assembly.GetExecutingAssembly();
            using Stream? stream = asm.GetManifestResourceStream("VeltoBrowser.Windows.velto.ico");
            if (stream != null)
            {
                return new Icon(stream);
            }
            string? exePath = Environment.ProcessPath;
            if (!string.IsNullOrEmpty(exePath) && File.Exists(exePath))
            {
                return Icon.ExtractAssociatedIcon(exePath);
            }
        }
        catch
        {
            // Ignore icon load failure safely
        }
        return null;
    }

    public static VeltoThemePalette For(bool dark, bool incognito = false, string themeId = "aurora", string accentPreset = "auto")
    {
        if (incognito)
        {
            return new VeltoThemePalette
            {
                ThemeId = "incognito",
                IsDark = true,
                IsIncognito = true,
                WindowBg = Color.FromArgb(11, 9, 20),
                TabStripBg = Color.FromArgb(8, 6, 16),
                ToolbarBg = Color.FromArgb(20, 17, 36),
                CardBg = Color.FromArgb(29, 24, 50),
                OmniboxBg = Color.FromArgb(13, 10, 24),
                OmniboxFocusBg = Color.FromArgb(24, 19, 44),
                Border = Color.FromArgb(62, 50, 98),
                TextPrimary = Color.FromArgb(244, 244, 255),
                TextMuted = Color.FromArgb(168, 158, 204),
                Accent = Color.FromArgb(168, 85, 247),
                Cyan = Color.FromArgb(129, 140, 248),
                GlowSecondary = Color.FromArgb(217, 70, 239),
                AccentSoft = Color.FromArgb(46, 28, 78),
                Emerald = Color.FromArgb(52, 211, 153),
                Amber = Color.FromArgb(251, 191, 36),
                Rose = Color.FromArgb(251, 113, 133),
                HoverOverlay = Color.FromArgb(44, 37, 72)
            };
        }

        string normalized = (themeId ?? "aurora").Trim().ToLowerInvariant();
        if (normalized == "daylight" || (!dark && normalized is "custom" or "obsidian"))
        {
            var (acc, cya, glo) = ResolveAccentColors(accentPreset, Color.FromArgb(37, 99, 235), Color.FromArgb(6, 182, 212), Color.FromArgb(99, 102, 241));
            return new VeltoThemePalette
            {
                ThemeId = normalized == "custom" ? "custom" : "daylight",
                IsDark = false,
                IsIncognito = false,
                WindowBg = Color.FromArgb(248, 249, 250),
                TabStripBg = Color.FromArgb(222, 225, 230),
                ToolbarBg = Color.FromArgb(255, 255, 255),
                CardBg = Color.FromArgb(241, 243, 244),
                OmniboxBg = Color.FromArgb(241, 243, 244),
                OmniboxFocusBg = Color.FromArgb(255, 255, 255),
                Border = Color.FromArgb(218, 220, 224),
                TextPrimary = Color.FromArgb(32, 33, 36),
                TextMuted = Color.FromArgb(95, 99, 104),
                Accent = acc,
                Cyan = cya,
                GlowSecondary = glo,
                AccentSoft = Color.FromArgb(232, 240, 254),
                Emerald = Color.FromArgb(19, 115, 51),
                Amber = Color.FromArgb(217, 119, 6),
                Rose = Color.FromArgb(217, 48, 37),
                HoverOverlay = Color.FromArgb(232, 234, 237)
            };
        }

        return normalized switch
        {
            "cyberpunk" => BuildDarkPalette("cyberpunk",
                Color.FromArgb(14, 9, 22), Color.FromArgb(10, 7, 17), Color.FromArgb(22, 14, 34),
                Color.FromArgb(32, 21, 48), Color.FromArgb(14, 10, 22), Color.FromArgb(64, 38, 84),
                ResolveAccentColors(accentPreset, Color.FromArgb(244, 63, 94), Color.FromArgb(245, 158, 11), Color.FromArgb(168, 85, 247))),
            "emerald" => BuildDarkPalette("emerald",
                Color.FromArgb(7, 16, 15), Color.FromArgb(5, 12, 11), Color.FromArgb(13, 25, 23),
                Color.FromArgb(20, 36, 33), Color.FromArgb(9, 19, 17), Color.FromArgb(32, 62, 56),
                ResolveAccentColors(accentPreset, Color.FromArgb(16, 185, 129), Color.FromArgb(6, 214, 242), Color.FromArgb(52, 211, 153))),
            "crimson" => BuildDarkPalette("crimson",
                Color.FromArgb(15, 10, 14), Color.FromArgb(11, 7, 10), Color.FromArgb(24, 16, 22),
                Color.FromArgb(34, 22, 31), Color.FromArgb(16, 10, 15), Color.FromArgb(68, 36, 48),
                ResolveAccentColors(accentPreset, Color.FromArgb(239, 68, 68), Color.FromArgb(168, 85, 247), Color.FromArgb(251, 113, 133))),
            "obsidian" => BuildDarkPalette("obsidian",
                Color.FromArgb(32, 33, 36), Color.FromArgb(24, 25, 28), Color.FromArgb(41, 42, 45),
                Color.FromArgb(48, 49, 52), Color.FromArgb(32, 33, 36), Color.FromArgb(60, 64, 67),
                ResolveAccentColors(accentPreset, Color.FromArgb(138, 180, 248), Color.FromArgb(120, 217, 236), Color.FromArgb(129, 201, 149))),
            "glass_gradient" => dark
                ? BuildDarkPalette("glass_gradient",
                    Color.FromArgb(11, 16, 32), Color.FromArgb(8, 12, 25), Color.FromArgb(19, 27, 50),
                    Color.FromArgb(28, 40, 72), Color.FromArgb(14, 21, 41), Color.FromArgb(68, 92, 146),
                    ResolveAccentColors(accentPreset, Color.FromArgb(56, 189, 248), Color.FromArgb(192, 132, 252), Color.FromArgb(96, 165, 250)))
                : new VeltoThemePalette
                {
                    ThemeId = "glass_gradient",
                    IsDark = false,
                    IsIncognito = false,
                    WindowBg = Color.FromArgb(236, 244, 255),
                    TabStripBg = Color.FromArgb(219, 232, 252),
                    ToolbarBg = Color.FromArgb(245, 249, 255),
                    CardBg = Color.FromArgb(234, 242, 255),
                    OmniboxBg = Color.FromArgb(234, 242, 255),
                    OmniboxFocusBg = Color.FromArgb(255, 255, 255),
                    Border = Color.FromArgb(182, 206, 242),
                    TextPrimary = Color.FromArgb(15, 23, 42),
                    TextMuted = Color.FromArgb(75, 93, 126),
                    Accent = Color.FromArgb(14, 165, 233),
                    Cyan = Color.FromArgb(139, 92, 246),
                    GlowSecondary = Color.FromArgb(217, 70, 239),
                    AccentSoft = Color.FromArgb(218, 236, 255),
                    Emerald = Color.FromArgb(5, 150, 105),
                    Amber = Color.FromArgb(217, 119, 6),
                    Rose = Color.FromArgb(225, 29, 72),
                    HoverOverlay = Color.FromArgb(216, 230, 250)
                },
            _ => BuildDarkPalette(normalized == "custom" ? "custom" : "aurora",
                Color.FromArgb(10, 11, 20), Color.FromArgb(8, 9, 16), Color.FromArgb(18, 20, 34),
                Color.FromArgb(26, 28, 48), Color.FromArgb(13, 16, 28), Color.FromArgb(54, 52, 88),
                ResolveAccentColors(accentPreset, Color.FromArgb(217, 70, 239), Color.FromArgb(6, 214, 242), Color.FromArgb(139, 92, 246)))
        };
    }

    private static (Color Accent, Color Cyan, Color Glow) ResolveAccentColors(string preset, Color defAccent, Color defCyan, Color defGlow)
    {
        return (preset ?? "auto").ToLowerInvariant() switch
        {
            "aurora" => (Color.FromArgb(217, 70, 239), Color.FromArgb(6, 214, 242), Color.FromArgb(139, 92, 246)),
            "blue" => (Color.FromArgb(59, 130, 246), Color.FromArgb(6, 214, 242), Color.FromArgb(99, 102, 241)),
            "emerald" => (Color.FromArgb(16, 185, 129), Color.FromArgb(6, 214, 242), Color.FromArgb(52, 211, 153)),
            "rose" => (Color.FromArgb(244, 63, 94), Color.FromArgb(168, 85, 247), Color.FromArgb(251, 113, 133)),
            "amber" => (Color.FromArgb(245, 158, 11), Color.FromArgb(244, 63, 94), Color.FromArgb(251, 191, 36)),
            "violet" => (Color.FromArgb(139, 92, 246), Color.FromArgb(56, 189, 248), Color.FromArgb(217, 70, 239)),
            _ => (defAccent, defCyan, defGlow)
        };
    }

    private static VeltoThemePalette BuildDarkPalette(
        string themeId,
        Color winBg, Color tabBg, Color barBg, Color cardBg, Color omniBg, Color border,
        (Color Accent, Color Cyan, Color Glow) colors) => new()
    {
        ThemeId = themeId,
        IsDark = true,
        IsIncognito = false,
        WindowBg = winBg,
        TabStripBg = tabBg,
        ToolbarBg = barBg,
        CardBg = cardBg,
        OmniboxBg = omniBg,
        OmniboxFocusBg = barBg,
        Border = border,
        TextPrimary = Color.FromArgb(245, 247, 255),
        TextMuted = Color.FromArgb(162, 171, 196),
        Accent = colors.Accent,
        Cyan = colors.Cyan,
        GlowSecondary = colors.Glow,
        AccentSoft = Color.FromArgb(40, colors.Accent),
        Emerald = Color.FromArgb(52, 211, 153),
        Amber = Color.FromArgb(251, 191, 36),
        Rose = Color.FromArgb(251, 113, 133),
        HoverOverlay = Color.FromArgb(38, 42, 68)
    };

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

    public static void ApplyWindowTitleBarTheme(Form form, bool dark)
    {
        try
        {
            if (form.IsHandleCreated)
            {
                int useDark = dark ? 1 : 0;
                _ = DwmSetWindowAttribute(form.Handle, 20, ref useDark, sizeof(int));
                int cornerPref = 2; // DWMWCP_ROUND for Windows 11 crisp corners
                _ = DwmSetWindowAttribute(form.Handle, 33, ref cornerPref, sizeof(int));
            }
        }
        catch
        {
            // Older Windows builds ignore attributes 20/33 safely.
        }
    }

    public static void ApplyControlPaletteRecursive(Control root, VeltoThemePalette p)
    {
        foreach (Control c in root.Controls)
        {
            switch (c)
            {
                case Button btn:
                    btn.FlatStyle = FlatStyle.Flat;
                    btn.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
                    btn.Cursor = Cursors.Hand;
                    if (btn.Tag as string == "primary")
                    {
                        btn.BackColor = p.Accent;
                        btn.ForeColor = Color.White;
                        btn.FlatAppearance.BorderSize = 0;
                    }
                    else
                    {
                        btn.BackColor = p.CardBg;
                        btn.ForeColor = p.TextPrimary;
                        btn.FlatAppearance.BorderColor = p.Border;
                        btn.FlatAppearance.BorderSize = 1;
                    }
                    break;
                case TextBox tb:
                    tb.BackColor = p.OmniboxFocusBg;
                    tb.ForeColor = p.TextPrimary;
                    tb.BorderStyle = BorderStyle.FixedSingle;
                    break;
                case Label lbl:
                    lbl.ForeColor = p.TextPrimary;
                    break;
            }
            if (c.HasChildren)
            {
                ApplyControlPaletteRecursive(c, p);
            }
        }
    }
}

public static class VeltoGeometry
{
    public static GraphicsPath RoundedRect(RectangleF r, float radius)
    {
        float d = Math.Min(radius * 2f, Math.Min(r.Width, r.Height));
        var path = new GraphicsPath();
        if (d <= 0.5f)
        {
            path.AddRectangle(r);
            return path;
        }
        path.AddArc(r.X, r.Y, d, d, 180, 90);
        path.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        path.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
        path.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
        path.CloseFigure();
        return path;
    }

    public static GraphicsPath TopRoundedRect(RectangleF r, float radius)
    {
        float d = Math.Min(radius * 2f, Math.Min(r.Width, r.Height));
        var path = new GraphicsPath();
        if (d <= 0.5f)
        {
            path.AddRectangle(r);
            return path;
        }
        path.AddArc(r.X, r.Y, d, d, 180, 90);
        path.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        path.AddLine(r.Right, r.Bottom, r.X, r.Bottom);
        path.CloseFigure();
        return path;
    }
}

public static class VeltoVectorIcons
{
    public static void DrawBrandCompass(Graphics g, RectangleF b, bool isIncognito = false, bool withLauncherBadge = true)
    {
        g.SmoothingMode = SmoothingMode.AntiAlias;
        float w = b.Width;
        float h = b.Height;
        float size = Math.Min(w, h);
        float cx = b.X + w / 2f;
        float cy = b.Y + h / 2f;

        if (withLauncherBadge)
        {
            var badgeRect = new RectangleF(cx - size * 0.48f, cy - size * 0.48f, size * 0.96f, size * 0.96f);
            using var badgePath = VeltoGeometry.RoundedRect(badgeRect, size * 0.25f);
            using var badgeBg = new LinearGradientBrush(
                new PointF(badgeRect.Left, badgeRect.Top),
                new PointF(badgeRect.Right, badgeRect.Bottom),
                isIncognito ? Color.FromArgb(30, 20, 58) : Color.FromArgb(14, 23, 42),
                isIncognito ? Color.FromArgb(18, 12, 38) : Color.FromArgb(7, 11, 21));
            g.FillPath(badgeBg, badgePath);
            using var rimPen = new Pen(Color.FromArgb(55, 255, 255, 255), 1f);
            g.DrawPath(rimPen, badgePath);
        }

        Color cStart = isIncognito ? Color.FromArgb(168, 85, 247) : Color.FromArgb(37, 99, 235);
        Color cEnd = isIncognito ? Color.FromArgb(129, 140, 248) : Color.FromArgb(6, 214, 242);

        var gradRect = new RectangleF(cx - size * 0.45f, cy - size * 0.45f, size * 0.9f, size * 0.9f);
        using var gradBrush = new LinearGradientBrush(
            new PointF(gradRect.Left, gradRect.Bottom),
            new PointF(gradRect.Right, gradRect.Top),
            cStart,
            cEnd);

        float outerR = size * (withLauncherBadge ? 0.33f : 0.42f);
        float ringStroke = Math.Max(1.4f, size * (withLauncherBadge ? 0.085f : 0.11f));

        using (var ringPen = new Pen(gradBrush, ringStroke))
        {
            g.DrawEllipse(ringPen, cx - outerR, cy - outerR, outerR * 2f, outerR * 2f);
        }

        float tip = outerR * 0.72f;
        float side = outerR * 0.24f;
        var northPts = new[]
        {
            new PointF(cx + tip, cy - tip),
            new PointF(cx - side, cy - side),
            new PointF(cx + side, cy + side)
        };
        g.FillPolygon(gradBrush, northPts);

        using (var southBrush = new SolidBrush(Color.FromArgb(135, cStart)))
        {
            var southPts = new[]
            {
                new PointF(cx - tip, cy + tip),
                new PointF(cx - side, cy - side),
                new PointF(cx + side, cy + side)
            };
            g.FillPolygon(southBrush, southPts);
        }

        float innerTip = outerR * 0.48f;
        using var whitePen = new Pen(Color.White, Math.Max(1.1f, size * 0.07f))
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round
        };
        g.DrawLine(whitePen, cx - innerTip * 0.65f, cy + innerTip * 0.65f, cx + innerTip * 0.8f, cy - innerTip * 0.8f);
    }

    public static void Draw(Graphics g, VeltoIconKind kind, RectangleF b, Color color, float strokeWidth = 1.75f)
    {
        if (kind == VeltoIconKind.BrandCompass)
        {
            DrawBrandCompass(g, b, isIncognito: false, withLauncherBadge: true);
            return;
        }
        if (kind == VeltoIconKind.BrandCompassPlain)
        {
            DrawBrandCompass(g, b, isIncognito: false, withLauncherBadge: false);
            return;
        }

        g.SmoothingMode = SmoothingMode.AntiAlias;
        using var pen = new Pen(color, strokeWidth)
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round,
            LineJoin = LineJoin.Round
        };
        using var brush = new SolidBrush(color);

        float w = b.Width;
        float h = b.Height;
        float cx = b.X + w / 2f;
        float cy = b.Y + h / 2f;

        switch (kind)
        {
            case VeltoIconKind.Back:
                g.DrawLine(pen, b.X + w * 0.78f, cy, b.X + w * 0.22f, cy);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.48f, b.Y + h * 0.24f),
                    new PointF(b.X + w * 0.22f, cy),
                    new PointF(b.X + w * 0.48f, b.Y + h * 0.76f)
                });
                break;

            case VeltoIconKind.Forward:
                g.DrawLine(pen, b.X + w * 0.22f, cy, b.X + w * 0.78f, cy);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.52f, b.Y + h * 0.24f),
                    new PointF(b.X + w * 0.78f, cy),
                    new PointF(b.X + w * 0.52f, b.Y + h * 0.76f)
                });
                break;

            case VeltoIconKind.Reload:
            {
                var arc = new RectangleF(b.X + w * 0.17f, b.Y + h * 0.17f, w * 0.66f, h * 0.66f);
                g.DrawArc(pen, arc, -35f, 305f);
                var arrowPts = new[]
                {
                    new PointF(b.X + w * 0.88f, b.Y + h * 0.36f),
                    new PointF(b.X + w * 0.64f, b.Y + h * 0.33f),
                    new PointF(b.X + w * 0.79f, b.Y + h * 0.15f)
                };
                g.FillPolygon(brush, arrowPts);
                g.DrawPolygon(pen, arrowPts);
                break;
            }

            case VeltoIconKind.Stop:
            case VeltoIconKind.Close:
                g.DrawLine(pen, b.X + w * 0.25f, b.Y + h * 0.25f, b.X + w * 0.75f, b.Y + h * 0.75f);
                g.DrawLine(pen, b.X + w * 0.75f, b.Y + h * 0.25f, b.X + w * 0.25f, b.Y + h * 0.75f);
                break;

            case VeltoIconKind.Home:
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.15f, b.Y + h * 0.46f),
                    new PointF(cx, b.Y + h * 0.15f),
                    new PointF(b.X + w * 0.85f, b.Y + h * 0.46f)
                });
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.26f, b.Y + h * 0.44f),
                    new PointF(b.X + w * 0.26f, b.Y + h * 0.83f),
                    new PointF(b.X + w * 0.74f, b.Y + h * 0.83f),
                    new PointF(b.X + w * 0.74f, b.Y + h * 0.44f)
                });
                break;

            case VeltoIconKind.Search:
            case VeltoIconKind.Find:
                g.DrawEllipse(pen, b.X + w * 0.16f, b.Y + h * 0.16f, w * 0.48f, h * 0.48f);
                g.DrawLine(pen, b.X + w * 0.58f, b.Y + h * 0.58f, b.X + w * 0.84f, b.Y + h * 0.84f);
                break;

            case VeltoIconKind.Lock:
                g.DrawArc(pen, b.X + w * 0.31f, b.Y + h * 0.14f, w * 0.38f, h * 0.36f, 180, 180);
                g.DrawLine(pen, b.X + w * 0.31f, b.Y + h * 0.32f, b.X + w * 0.31f, b.Y + h * 0.44f);
                g.DrawLine(pen, b.X + w * 0.69f, b.Y + h * 0.32f, b.X + w * 0.69f, b.Y + h * 0.44f);
                using (var body = VeltoGeometry.RoundedRect(new RectangleF(b.X + w * 0.22f, b.Y + h * 0.44f, w * 0.56f, h * 0.40f), 2.5f))
                {
                    g.DrawPath(pen, body);
                }
                break;

            case VeltoIconKind.Shield:
            {
                var pts = new[]
                {
                    new PointF(cx, b.Y + h * 0.12f),
                    new PointF(b.X + w * 0.82f, b.Y + h * 0.26f),
                    new PointF(b.X + w * 0.78f, b.Y + h * 0.58f),
                    new PointF(cx, b.Y + h * 0.88f),
                    new PointF(b.X + w * 0.22f, b.Y + h * 0.58f),
                    new PointF(b.X + w * 0.18f, b.Y + h * 0.26f)
                };
                using var fillShield = new SolidBrush(Color.FromArgb(40, color));
                g.FillPolygon(fillShield, pts);
                g.DrawPolygon(pen, pts);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.36f, b.Y + h * 0.50f),
                    new PointF(b.X + w * 0.46f, b.Y + h * 0.61f),
                    new PointF(b.X + w * 0.65f, b.Y + h * 0.38f)
                });
                break;
            }

            case VeltoIconKind.Key:
                g.DrawEllipse(pen, b.X + w * 0.14f, b.Y + h * 0.30f, w * 0.34f, h * 0.34f);
                g.DrawLine(pen, b.X + w * 0.48f, b.Y + h * 0.47f, b.X + w * 0.86f, b.Y + h * 0.47f);
                g.DrawLine(pen, b.X + w * 0.72f, b.Y + h * 0.47f, b.X + w * 0.72f, b.Y + h * 0.65f);
                g.DrawLine(pen, b.X + w * 0.86f, b.Y + h * 0.47f, b.X + w * 0.86f, b.Y + h * 0.62f);
                break;

            case VeltoIconKind.Star:
            case VeltoIconKind.StarFilled:
            case VeltoIconKind.Bookmark:
            {
                var starPts = new PointF[10];
                double rOuter = Math.Min(w, h) * 0.40;
                double rInner = rOuter * 0.44;
                for (int i = 0; i < 10; i++)
                {
                    double angle = -Math.PI / 2 + i * Math.PI / 5.0;
                    double rad = i % 2 == 0 ? rOuter : rInner;
                    starPts[i] = new PointF(cx + (float)(rad * Math.Cos(angle)), cy + (float)(rad * Math.Sin(angle)));
                }
                if (kind == VeltoIconKind.StarFilled) g.FillPolygon(brush, starPts);
                g.DrawPolygon(pen, starPts);
                break;
            }

            case VeltoIconKind.Plus:
                g.DrawLine(pen, cx, b.Y + h * 0.22f, cx, b.Y + h * 0.78f);
                g.DrawLine(pen, b.X + w * 0.22f, cy, b.X + w * 0.78f, cy);
                break;

            case VeltoIconKind.Download:
                g.DrawLine(pen, cx, b.Y + h * 0.16f, cx, b.Y + h * 0.64f);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.30f, b.Y + h * 0.46f),
                    new PointF(cx, b.Y + h * 0.66f),
                    new PointF(b.X + w * 0.70f, b.Y + h * 0.46f)
                });
                g.DrawLine(pen, b.X + w * 0.20f, b.Y + h * 0.82f, b.X + w * 0.80f, b.Y + h * 0.82f);
                break;

            case VeltoIconKind.Extension:
            {
                float x0 = b.X + w * 0.16f;
                float x1 = b.X + w * 0.72f;
                float y0 = b.Y + h * 0.28f;
                float y1 = b.Y + h * 0.84f;
                float r = w * 0.08f;
                using var path = new GraphicsPath();
                path.AddLine(x0, y0 + r, x0, y1 - r);
                path.AddLine(x0, y1, x1, y1);
                path.AddLine(x1, y1, x1, b.Y + h * 0.65f);
                path.AddArc(x1 - w * 0.02f, b.Y + h * 0.45f, w * 0.18f, h * 0.20f, 90, -180);
                path.AddLine(x1, b.Y + h * 0.45f, x1, y0);
                path.AddLine(x1, y0, b.X + w * 0.54f, y0);
                path.AddArc(b.X + w * 0.34f, b.Y + h * 0.12f, w * 0.20f, h * 0.18f, 0, -180);
                path.AddLine(b.X + w * 0.34f, y0, x0, y0);
                path.CloseFigure();
                using var fillPuzzle = new SolidBrush(Color.FromArgb(24, color));
                g.FillPath(fillPuzzle, path);
                g.DrawPath(pen, path);
                break;
            }

            case VeltoIconKind.SpeedTest:
                g.DrawArc(pen, b.X + w * 0.15f, b.Y + h * 0.20f, w * 0.70f, h * 0.70f, 190, 160);
                g.DrawLine(pen, cx, b.Y + h * 0.62f, b.X + w * 0.70f, b.Y + h * 0.34f);
                g.FillEllipse(brush, cx - 2.2f, b.Y + h * 0.62f - 2.2f, 4.4f, 4.4f);
                break;

            case VeltoIconKind.History:
            case VeltoIconKind.Restore:
                g.DrawArc(pen, b.X + w * 0.18f, b.Y + h * 0.18f, w * 0.64f, h * 0.64f, -60, 290);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.20f, b.Y + h * 0.22f),
                    new PointF(b.X + w * 0.20f, b.Y + h * 0.40f),
                    new PointF(b.X + w * 0.36f, b.Y + h * 0.40f)
                });
                g.DrawLine(pen, cx, b.Y + h * 0.34f, cx, cy);
                g.DrawLine(pen, cx, cy, b.X + w * 0.62f, b.Y + h * 0.58f);
                break;

            case VeltoIconKind.Settings:
                g.DrawEllipse(pen, b.X + w * 0.32f, b.Y + h * 0.32f, w * 0.36f, h * 0.36f);
                for (int i = 0; i < 8; i++)
                {
                    double a = i * Math.PI / 4.0;
                    g.DrawLine(pen,
                        cx + (float)(w * 0.27 * Math.Cos(a)), cy + (float)(h * 0.27 * Math.Sin(a)),
                        cx + (float)(w * 0.39 * Math.Cos(a)), cy + (float)(h * 0.39 * Math.Sin(a)));
                }
                break;

            case VeltoIconKind.MoreDots:
                float dotR = 1.6f;
                g.FillEllipse(brush, cx - dotR, b.Y + h * 0.24f - dotR, dotR * 2, dotR * 2);
                g.FillEllipse(brush, cx - dotR, cy - dotR, dotR * 2, dotR * 2);
                g.FillEllipse(brush, cx - dotR, b.Y + h * 0.76f - dotR, dotR * 2, dotR * 2);
                break;

            case VeltoIconKind.Sun:
                g.DrawEllipse(pen, b.X + w * 0.30f, b.Y + h * 0.30f, w * 0.40f, h * 0.40f);
                for (int i = 0; i < 8; i++)
                {
                    double a = i * Math.PI / 4.0;
                    g.DrawLine(pen,
                        cx + (float)(w * 0.29 * Math.Cos(a)), cy + (float)(h * 0.29 * Math.Sin(a)),
                        cx + (float)(w * 0.40 * Math.Cos(a)), cy + (float)(h * 0.40 * Math.Sin(a)));
                }
                break;

            case VeltoIconKind.Moon:
            {
                using var moonPath = new GraphicsPath();
                moonPath.AddArc(b.X + w * 0.18f, b.Y + h * 0.16f, w * 0.64f, h * 0.64f, 65, 215);
                moonPath.AddArc(b.X + w * 0.38f, b.Y + h * 0.14f, w * 0.48f, h * 0.48f, 235, -155);
                moonPath.CloseFigure();
                using var moonFill = new SolidBrush(Color.FromArgb(28, color));
                g.FillPath(moonFill, moonPath);
                g.DrawPath(pen, moonPath);
                break;
            }

            case VeltoIconKind.Incognito:
                g.DrawLine(pen, b.X + w * 0.14f, b.Y + h * 0.48f, b.X + w * 0.86f, b.Y + h * 0.48f);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.28f, b.Y + h * 0.46f),
                    new PointF(b.X + w * 0.36f, b.Y + h * 0.22f),
                    new PointF(b.X + w * 0.64f, b.Y + h * 0.22f),
                    new PointF(b.X + w * 0.72f, b.Y + h * 0.46f)
                });
                g.DrawEllipse(pen, b.X + w * 0.24f, b.Y + h * 0.56f, w * 0.20f, h * 0.20f);
                g.DrawEllipse(pen, b.X + w * 0.56f, b.Y + h * 0.56f, w * 0.20f, h * 0.20f);
                g.DrawLine(pen, b.X + w * 0.44f, b.Y + h * 0.65f, b.X + w * 0.56f, b.Y + h * 0.65f);
                break;

            case VeltoIconKind.Globe:
                g.DrawEllipse(pen, b.X + w * 0.16f, b.Y + h * 0.16f, w * 0.68f, h * 0.68f);
                g.DrawEllipse(pen, b.X + w * 0.34f, b.Y + h * 0.16f, w * 0.32f, h * 0.68f);
                g.DrawLine(pen, b.X + w * 0.17f, cy, b.X + w * 0.83f, cy);
                break;

            case VeltoIconKind.Menu:
                g.DrawLine(pen, b.X + w * 0.20f, b.Y + h * 0.28f, b.X + w * 0.80f, b.Y + h * 0.28f);
                g.DrawLine(pen, b.X + w * 0.20f, cy, b.X + w * 0.80f, cy);
                g.DrawLine(pen, b.X + w * 0.20f, b.Y + h * 0.72f, b.X + w * 0.80f, b.Y + h * 0.72f);
                break;

            case VeltoIconKind.Print:
                g.DrawRectangle(pen, b.X + w * 0.28f, b.Y + h * 0.16f, w * 0.44f, h * 0.20f);
                g.DrawRectangle(pen, b.X + w * 0.18f, b.Y + h * 0.36f, w * 0.64f, h * 0.32f);
                g.DrawRectangle(pen, b.X + w * 0.28f, b.Y + h * 0.56f, w * 0.44f, h * 0.26f);
                break;

            case VeltoIconKind.Palette:
                g.DrawArc(pen, b.X + w * 0.14f, b.Y + h * 0.14f, w * 0.72f, h * 0.72f, 20, 300);
                g.FillEllipse(brush, b.X + w * 0.30f, b.Y + h * 0.32f, 3f, 3f);
                g.FillEllipse(brush, b.X + w * 0.50f, b.Y + h * 0.26f, 3f, 3f);
                g.FillEllipse(brush, b.X + w * 0.66f, b.Y + h * 0.42f, 3f, 3f);
                g.DrawEllipse(pen, b.X + w * 0.52f, b.Y + h * 0.60f, w * 0.16f, h * 0.16f);
                break;

            case VeltoIconKind.ImageUpload:
                using (var frame = VeltoGeometry.RoundedRect(new RectangleF(b.X + w * 0.14f, b.Y + h * 0.18f, w * 0.72f, h * 0.64f), 3f))
                {
                    g.DrawPath(pen, frame);
                }
                g.FillEllipse(brush, b.X + w * 0.28f, b.Y + h * 0.30f, 3.2f, 3.2f);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.20f, b.Y + h * 0.70f),
                    new PointF(b.X + w * 0.42f, b.Y + h * 0.48f),
                    new PointF(b.X + w * 0.56f, b.Y + h * 0.62f),
                    new PointF(b.X + w * 0.70f, b.Y + h * 0.44f),
                    new PointF(b.X + w * 0.80f, b.Y + h * 0.62f)
                });
                break;

            case VeltoIconKind.Unlock:
                g.DrawArc(pen, b.X + w * 0.34f, b.Y + h * 0.14f, w * 0.38f, h * 0.36f, 180, 175);
                g.DrawLine(pen, b.X + w * 0.34f, b.Y + h * 0.32f, b.X + w * 0.34f, b.Y + h * 0.44f);
                using (var uBody = VeltoGeometry.RoundedRect(new RectangleF(b.X + w * 0.22f, b.Y + h * 0.44f, w * 0.56f, h * 0.40f), 2.5f))
                {
                    g.DrawPath(pen, uBody);
                }
                break;

            case VeltoIconKind.Sidebar:
                using (var sFrame = VeltoGeometry.RoundedRect(new RectangleF(b.X + w * 0.14f, b.Y + h * 0.18f, w * 0.72f, h * 0.64f), 2.5f))
                {
                    g.DrawPath(pen, sFrame);
                }
                g.DrawLine(pen, b.X + w * 0.38f, b.Y + h * 0.19f, b.X + w * 0.38f, b.Y + h * 0.81f);
                break;

            case VeltoIconKind.LayoutGrid:
            {
                float pad = w * 0.16f;
                float cell = w * 0.28f;
                float gap = w * 0.12f;
                using var r1 = VeltoGeometry.RoundedRect(new RectangleF(b.X + pad, b.Y + pad, cell, cell), 1.8f);
                using var r2 = VeltoGeometry.RoundedRect(new RectangleF(b.X + pad + cell + gap, b.Y + pad, cell, cell), 1.8f);
                using var r3 = VeltoGeometry.RoundedRect(new RectangleF(b.X + pad, b.Y + pad + cell + gap, cell, cell), 1.8f);
                using var r4 = VeltoGeometry.RoundedRect(new RectangleF(b.X + pad + cell + gap, b.Y + pad + cell + gap, cell, cell), 1.8f);
                g.DrawPath(pen, r1);
                g.DrawPath(pen, r2);
                g.DrawPath(pen, r3);
                g.DrawPath(pen, r4);
                break;
            }

            case VeltoIconKind.ArrowGo:
                g.DrawLine(pen, b.X + w * 0.20f, cy, b.X + w * 0.78f, cy);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.54f, b.Y + h * 0.26f),
                    new PointF(b.X + w * 0.80f, cy),
                    new PointF(b.X + w * 0.54f, b.Y + h * 0.74f)
                });
                break;

            case VeltoIconKind.WindowMinimize:
                g.DrawLine(pen, b.X + w * 0.20f, cy, b.X + w * 0.80f, cy);
                break;

            case VeltoIconKind.WindowMaximize:
                g.DrawRectangle(pen, b.X + w * 0.20f, b.Y + h * 0.20f, w * 0.60f, h * 0.60f);
                break;

            case VeltoIconKind.WindowRestore:
            {
                float s = w * 0.46f;
                float x1 = b.X + w * 0.20f;
                float y1 = b.Y + h * 0.34f;
                g.DrawRectangle(pen, x1, y1, s, s);
                float x2 = b.X + w * 0.34f;
                float y2 = b.Y + h * 0.20f;
                g.DrawLines(pen, new[]
                {
                    new PointF(x2, y1),
                    new PointF(x2, y2),
                    new PointF(x2 + s, y2),
                    new PointF(x2 + s, y2 + s),
                    new PointF(x1 + s, y2 + s)
                });
                break;
            }

            case VeltoIconKind.UserAccount:
                g.DrawEllipse(pen, b.X + w * 0.31f, b.Y + h * 0.16f, w * 0.38f, h * 0.38f);
                g.DrawArc(pen, b.X + w * 0.16f, b.Y + h * 0.56f, w * 0.68f, h * 0.46f, 195f, 150f);
                break;

            case VeltoIconKind.CloudSync:
                g.DrawArc(pen, b.X + w * 0.14f, b.Y + h * 0.34f, w * 0.38f, h * 0.38f, 90f, 180f);
                g.DrawArc(pen, b.X + w * 0.26f, b.Y + h * 0.20f, w * 0.44f, h * 0.44f, 190f, 165f);
                g.DrawArc(pen, b.X + w * 0.52f, b.Y + h * 0.36f, w * 0.34f, h * 0.36f, 270f, 180f);
                g.DrawLine(pen, b.X + w * 0.32f, b.Y + h * 0.72f, b.X + w * 0.70f, b.Y + h * 0.72f);
                break;

            case VeltoIconKind.QrScan:
            {
                // Top-left, top-right, bottom-left finder squares + bottom-right code dots
                float sq = w * 0.24f;
                g.DrawRectangle(pen, b.X + w * 0.16f, b.Y + h * 0.16f, sq, sq);
                g.DrawRectangle(pen, b.X + w * 0.60f, b.Y + h * 0.16f, sq, sq);
                g.DrawRectangle(pen, b.X + w * 0.16f, b.Y + h * 0.60f, sq, sq);
                g.FillRectangle(brush, b.X + w * 0.24f, b.Y + h * 0.24f, w * 0.08f, h * 0.08f);
                g.FillRectangle(brush, b.X + w * 0.68f, b.Y + h * 0.24f, w * 0.08f, h * 0.08f);
                g.FillRectangle(brush, b.X + w * 0.24f, b.Y + h * 0.68f, w * 0.08f, h * 0.08f);
                g.DrawLine(pen, b.X + w * 0.60f, b.Y + h * 0.60f, b.X + w * 0.84f, b.Y + h * 0.60f);
                g.DrawLine(pen, b.X + w * 0.60f, b.Y + h * 0.60f, b.X + w * 0.60f, b.Y + h * 0.72f);
                g.DrawLine(pen, b.X + w * 0.74f, b.Y + h * 0.72f, b.X + w * 0.84f, b.Y + h * 0.72f);
                g.DrawLine(pen, b.X + w * 0.84f, b.Y + h * 0.72f, b.X + w * 0.84f, b.Y + h * 0.84f);
                g.DrawLine(pen, b.X + w * 0.60f, b.Y + h * 0.84f, b.X + w * 0.72f, b.Y + h * 0.84f);
                break;
            }

            case VeltoIconKind.Pin:
            case VeltoIconKind.PinFilled:
            {
                var body = new[]
                {
                    new PointF(b.X + w * 0.36f, b.Y + h * 0.16f),
                    new PointF(b.X + w * 0.64f, b.Y + h * 0.16f),
                    new PointF(b.X + w * 0.59f, b.Y + h * 0.44f),
                    new PointF(b.X + w * 0.74f, b.Y + h * 0.58f),
                    new PointF(b.X + w * 0.26f, b.Y + h * 0.58f),
                    new PointF(b.X + w * 0.41f, b.Y + h * 0.44f)
                };
                if (kind == VeltoIconKind.PinFilled)
                {
                    g.FillPolygon(brush, body);
                }
                else
                {
                    using var fillPin = new SolidBrush(Color.FromArgb(24, color));
                    g.FillPolygon(fillPin, body);
                }
                g.DrawPolygon(pen, body);
                g.DrawLine(pen, cx, b.Y + h * 0.58f, cx, b.Y + h * 0.88f);
                break;
            }

            case VeltoIconKind.VpnShield:
            {
                // Sleek encrypted tunnel shield-lock emblem
                using var path = new GraphicsPath();
                path.AddLines(new[]
                {
                    new PointF(cx, b.Y + h * 0.08f),
                    new PointF(b.X + w * 0.85f, b.Y + h * 0.24f),
                    new PointF(b.X + w * 0.85f, b.Y + h * 0.52f)
                });
                path.AddBezier(
                    b.X + w * 0.85f, b.Y + h * 0.72f,
                    b.X + w * 0.70f, b.Y + h * 0.86f,
                    cx, b.Y + h * 0.93f,
                    cx, b.Y + h * 0.93f);
                path.AddBezier(
                    cx, b.Y + h * 0.93f,
                    b.X + w * 0.30f, b.Y + h * 0.86f,
                    b.X + w * 0.15f, b.Y + h * 0.72f,
                    b.X + w * 0.15f, b.Y + h * 0.52f);
                path.CloseFigure();
                using var fillVpn = new SolidBrush(Color.FromArgb(30, color));
                g.FillPath(fillVpn, path);
                g.DrawPath(pen, path);
                // Inner tunnel padlock
                var lockRect = new RectangleF(cx - w * 0.15f, b.Y + h * 0.48f, w * 0.30f, h * 0.22f);
                g.FillRectangle(brush, lockRect);
                g.DrawArc(pen, cx - w * 0.11f, b.Y + h * 0.33f, w * 0.22f, h * 0.24f, 180f, 180f);
                break;
            }

            case VeltoIconKind.FakeFill:
            {
                // Distinct form-filler document + sparkle autofill wand
                var docRect = new RectangleF(b.X + w * 0.12f, b.Y + h * 0.16f, w * 0.62f, h * 0.70f);
                using var fillForm = new SolidBrush(Color.FromArgb(24, color));
                g.FillRectangle(fillForm, docRect);
                g.DrawRectangle(pen, docRect.X, docRect.Y, docRect.Width, docRect.Height);
                g.DrawLine(pen, b.X + w * 0.24f, b.Y + h * 0.36f, b.X + w * 0.58f, b.Y + h * 0.36f);
                g.DrawLine(pen, b.X + w * 0.24f, b.Y + h * 0.52f, b.X + w * 0.50f, b.Y + h * 0.52f);
                g.DrawLine(pen, b.X + w * 0.24f, b.Y + h * 0.68f, b.X + w * 0.44f, b.Y + h * 0.68f);
                // Sparkle wand star in top-right
                float sx = b.X + w * 0.78f;
                float sy = b.Y + h * 0.26f;
                float sr = w * 0.14f;
                g.DrawLine(pen, sx - sr, sy, sx + sr, sy);
                g.DrawLine(pen, sx, sy - sr, sx, sy + sr);
                // Diagonal quick-fill arrow/stroke
                g.DrawLine(pen, b.X + w * 0.56f, b.Y + h * 0.78f, b.X + w * 0.88f, b.Y + h * 0.46f);
                break;
            }
        }
    }
}

public sealed class VeltoMenuRenderer : ToolStripProfessionalRenderer
{
    private readonly VeltoThemePalette _p;

    public VeltoMenuRenderer(VeltoThemePalette palette) : base(new VeltoMenuColorTable(palette))
    {
        _p = palette;
        RoundedEdges = true;
    }

    protected override void OnRenderToolStripBackground(ToolStripRenderEventArgs e)
    {
        e.Graphics.Clear(_p.ToolbarBg);
    }

    protected override void OnRenderToolStripBorder(ToolStripRenderEventArgs e)
    {
        using var pen = new Pen(_p.Border, 1f);
        e.Graphics.DrawRectangle(pen, 0, 0, e.AffectedBounds.Width - 1, e.AffectedBounds.Height - 1);
    }

    protected override void OnRenderImageMargin(ToolStripRenderEventArgs e)
    {
    }

    protected override void OnRenderSeparator(ToolStripSeparatorRenderEventArgs e)
    {
        int y = e.Item.Height / 2;
        using var pen = new Pen(_p.Border, 1f);
        e.Graphics.DrawLine(pen, 12, y, e.Item.Width - 12, y);
    }

    protected override void OnRenderMenuItemBackground(ToolStripItemRenderEventArgs e)
    {
        var rect = new RectangleF(6, 2, e.Item.Width - 12, e.Item.Height - 4);
        if (e.Item.Selected || e.Item.Pressed)
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using var brush = new SolidBrush(_p.HoverOverlay);
            using var path = VeltoGeometry.RoundedRect(rect, 8f);
            e.Graphics.FillPath(brush, path);
        }
    }

    protected override void OnRenderItemText(ToolStripItemTextRenderEventArgs e)
    {
        e.TextColor = e.Item.Enabled ? _p.TextPrimary : _p.TextMuted;
        base.OnRenderItemText(e);
    }

    private sealed class VeltoMenuColorTable : ProfessionalColorTable
    {
        private readonly VeltoThemePalette _p;
        public VeltoMenuColorTable(VeltoThemePalette p) => _p = p;
        public override Color ToolStripDropDownBackground => _p.ToolbarBg;
        public override Color MenuBorder => _p.Border;
        public override Color MenuItemSelected => _p.HoverOverlay;
        public override Color MenuItemBorder => _p.Border;
        public override Color ImageMarginGradientBegin => _p.ToolbarBg;
        public override Color ImageMarginGradientMiddle => _p.ToolbarBg;
        public override Color ImageMarginGradientEnd => _p.ToolbarBg;
    }
}

public static class VeltoMenuFactory
{
    public static ToolStripMenuItem Item(string text, VeltoIconKind icon, VeltoThemePalette palette, EventHandler onClick)
    {
        var bmp = new Bitmap(18, 18);
        using (var g = Graphics.FromImage(bmp))
        {
            g.Clear(Color.Transparent);
            VeltoVectorIcons.Draw(g, icon, new RectangleF(1, 1, 16, 16), palette.Accent, 1.65f);
        }
        var item = new ToolStripMenuItem(text, bmp, onClick)
        {
            Font = new Font("Segoe UI", 9.5f),
            Padding = new Padding(6, 5, 16, 5),
            ForeColor = palette.TextPrimary
        };
        return item;
    }
}

public sealed class VeltoIconButton : Control
{
    private bool _hovered;
    private bool _pressed;

    public VeltoIconKind IconKind { get; set; } = VeltoIconKind.Home;
    public Color IconColor { get; set; } = Color.Black;
    public Color HoverColor { get; set; } = Color.FromArgb(226, 232, 240);
    public Color? HoverIconColor { get; set; }
    public Color DisabledColor { get; set; } = Color.Gray;
    public Color? PillColor { get; set; }
    public Color? BadgeDotColor { get; set; }
    public string? PillText { get; set; }
    public int IconSize { get; set; } = 16;
    public bool SharpCorners { get; set; }

    public int AutoMeasurePillWidth(int minWidth = 52)
    {
        if (string.IsNullOrEmpty(PillText)) return Math.Max(minWidth, Width);
        float dpiScale = Math.Max(1f, DeviceDpi / 96f);
        int scaledIcon = (int)Math.Round(IconSize * dpiScale);
        int leftPad = (int)Math.Round(9f * dpiScale);
        int gap = (int)Math.Round(4f * dpiScale);
        int rightPad = (int)Math.Round(10f * dpiScale);
        using var font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
        var sz = TextRenderer.MeasureText(PillText, font, new Size(400, Math.Max(24, Height)), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
        int target = Math.Max((int)Math.Round(minWidth * dpiScale), leftPad + scaledIcon + gap + sz.Width + rightPad);
        if (Width != target)
        {
            Width = target;
        }
        return target;
    }

    public VeltoIconButton()
    {
        SetStyle(
            ControlStyles.UserPaint |
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.SupportsTransparentBackColor,
            true);
        DoubleBuffered = true;
        BackColor = Color.Transparent;
        Size = new Size(34, 34);
        Cursor = Cursors.Hand;
    }

    protected override void OnMouseEnter(EventArgs e)
    {
        base.OnMouseEnter(e);
        _hovered = true;
        Invalidate();
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        _hovered = false;
        _pressed = false;
        Invalidate();
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        base.OnMouseDown(e);
        if (e.Button == MouseButtons.Left && Enabled)
        {
            _pressed = true;
            Invalidate();
        }
    }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        _pressed = false;
        Invalidate();
    }

    protected override void OnEnabledChanged(EventArgs e)
    {
        base.OnEnabledChanged(e);
        Cursor = Enabled ? Cursors.Hand : Cursors.Default;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;

        var bounds = SharpCorners
            ? new RectangleF(0f, 0f, Width, Height)
            : new RectangleF(1.5f, 1.5f, Width - 3f, Height - 3f);
        float radius = SharpCorners ? 0f : (string.IsNullOrEmpty(PillText) ? 9f : bounds.Height / 2f);

        if (PillColor.HasValue)
        {
            using var pillBrush = new SolidBrush(PillColor.Value);
            using var path = VeltoGeometry.RoundedRect(bounds, radius);
            e.Graphics.FillPath(pillBrush, path);
        }
        if ((_hovered || _pressed) && Enabled)
        {
            Color bg = _pressed ? Color.FromArgb(215, HoverColor) : HoverColor;
            using var bgBrush = new SolidBrush(bg);
            if (SharpCorners)
            {
                e.Graphics.FillRectangle(bgBrush, bounds);
            }
            else
            {
                using var path = VeltoGeometry.RoundedRect(bounds, radius);
                e.Graphics.FillPath(bgBrush, path);
            }
        }

        float dpiScale = Math.Max(1f, DeviceDpi / 96f);
        float drawIconSize = IconSize * dpiScale;
        Color fg = !Enabled
            ? DisabledColor
            : ((_hovered && HoverIconColor.HasValue) ? HoverIconColor.Value : IconColor);
        if (string.IsNullOrEmpty(PillText))
        {
            float iconLeft = (Width - drawIconSize) / 2f;
            float iconTop = (Height - drawIconSize) / 2f;
            VeltoVectorIcons.Draw(e.Graphics, IconKind, new RectangleF(iconLeft, iconTop, drawIconSize, drawIconSize), fg, SharpCorners ? 1.35f : 1.75f);
        }
        else
        {
            float iconLeft = 9f * dpiScale;
            float iconTop = (Height - drawIconSize) / 2f;
            VeltoVectorIcons.Draw(e.Graphics, IconKind, new RectangleF(iconLeft, iconTop, drawIconSize, drawIconSize), fg, 1.65f);
            using var font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            int textStart = (int)Math.Round(iconLeft + drawIconSize + 4f * dpiScale);
            var textRect = new Rectangle(textStart, 0, Math.Max(8, Width - textStart - (int)Math.Round(6f * dpiScale)), Height);
            TextRenderer.DrawText(
                e.Graphics,
                PillText,
                font,
                textRect,
                fg,
                TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.NoPrefix);
        }

        if (BadgeDotColor.HasValue)
        {
            int dotSize = (int)Math.Round(7f * dpiScale);
            int dotX = Width - (int)Math.Round(10f * dpiScale);
            int dotY = (int)Math.Round(6f * dpiScale);
            using var dotBrush = new SolidBrush(BadgeDotColor.Value);
            e.Graphics.FillEllipse(dotBrush, dotX, dotY, dotSize, dotSize);
        }
    }
}

public sealed class VeltoPinnedExtButton : Control
{
    private bool _hovered;
    private bool _pressed;
    private Image? _customImage;

    public string ExtensionId { get; }
    public string Monogram { get; set; } = "EX";
    public VeltoIconKind FallbackIcon { get; set; } = VeltoIconKind.Extension;
    public bool UseMonogramBadge { get; set; }
    public bool ExtensionEnabled { get; set; } = true;
    public Color AccentColor { get; set; } = Color.FromArgb(59, 130, 246);
    public Color IconColor { get; set; } = Color.Black;
    public Color DisabledColor { get; set; } = Color.Gray;
    public Color HoverColor { get; set; } = Color.FromArgb(226, 232, 240);
    public Color StatusDotColor { get; set; } = Color.FromArgb(16, 185, 129);
    public bool ShowStatusDot { get; set; }

    public VeltoPinnedExtButton(string extensionId)
    {
        ExtensionId = extensionId;
        SetStyle(
            ControlStyles.UserPaint |
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer |
            ControlStyles.SupportsTransparentBackColor,
            true);
        DoubleBuffered = true;
        BackColor = Color.Transparent;
        Size = new Size(32, 32);
        Cursor = Cursors.Hand;
    }

    public void SetCustomIconFromFile(string? iconPath)
    {
        _customImage?.Dispose();
        _customImage = null;
        if (string.IsNullOrWhiteSpace(iconPath) || !File.Exists(iconPath)) return;
        try
        {
            byte[] bytes = File.ReadAllBytes(iconPath);
            using var ms = new MemoryStream(bytes);
            using var loaded = Image.FromStream(ms);
            _customImage = new Bitmap(loaded, new Size(20, 20));
        }
        catch
        {
            _customImage?.Dispose();
            _customImage = null;
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _customImage?.Dispose();
            _customImage = null;
        }
        base.Dispose(disposing);
    }

    protected override void OnMouseEnter(EventArgs e)
    {
        base.OnMouseEnter(e);
        _hovered = true;
        Invalidate();
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        _hovered = false;
        _pressed = false;
        Invalidate();
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        base.OnMouseDown(e);
        if (e.Button == MouseButtons.Left)
        {
            _pressed = true;
            Invalidate();
        }
    }

    protected override void OnMouseUp(MouseEventArgs e)
    {
        base.OnMouseUp(e);
        _pressed = false;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
        e.Graphics.InterpolationMode = InterpolationMode.HighQualityBicubic;

        var bounds = new RectangleF(1.5f, 1.5f, Width - 3f, Height - 3f);
        if (_hovered || _pressed)
        {
            Color bg = _pressed ? Color.FromArgb(215, HoverColor) : HoverColor;
            using var bgBrush = new SolidBrush(bg);
            using var path = VeltoGeometry.RoundedRect(bounds, 9f);
            e.Graphics.FillPath(bgBrush, path);
        }

        float dpiScale = Math.Max(1f, DeviceDpi / 96f);
        if (_customImage != null)
        {
            int imgSz = (int)Math.Round(18f * dpiScale);
            int ix = (Width - imgSz) / 2;
            int iy = (Height - imgSz) / 2;
            if (ExtensionEnabled)
            {
                e.Graphics.DrawImage(_customImage, new Rectangle(ix, iy, imgSz, imgSz));
            }
            else
            {
                using var ia = new ImageAttributes();
                var cm = new ColorMatrix(new[]
                {
                    new[] { 0.30f, 0.30f, 0.30f, 0f, 0f },
                    new[] { 0.59f, 0.59f, 0.59f, 0f, 0f },
                    new[] { 0.11f, 0.11f, 0.11f, 0f, 0f },
                    new[] { 0f,    0f,    0f,    0.55f, 0f },
                    new[] { 0f,    0f,    0f,    0f, 1f }
                });
                ia.SetColorMatrix(cm);
                e.Graphics.DrawImage(_customImage, new Rectangle(ix, iy, imgSz, imgSz), 0, 0, _customImage.Width, _customImage.Height, GraphicsUnit.Pixel, ia);
            }
        }
        else if (UseMonogramBadge)
        {
            float badgeSz = 20f * dpiScale;
            var badgeRect = new RectangleF((Width - badgeSz) / 2f, (Height - badgeSz) / 2f, badgeSz, badgeSz);
            Color badgeFill = ExtensionEnabled ? Color.FromArgb(46, AccentColor) : Color.FromArgb(28, DisabledColor);
            Color badgeStroke = ExtensionEnabled ? Color.FromArgb(140, AccentColor) : Color.FromArgb(90, DisabledColor);
            using var badgePath = VeltoGeometry.RoundedRect(badgeRect, 6f * dpiScale);
            using var fillBrush = new SolidBrush(badgeFill);
            using var strokePen = new Pen(badgeStroke, 1f);
            e.Graphics.FillPath(fillBrush, badgePath);
            e.Graphics.DrawPath(strokePen, badgePath);
            using var font = new Font("Segoe UI", 7.5f, FontStyle.Bold);
            TextRenderer.DrawText(
                e.Graphics,
                Monogram,
                font,
                Rectangle.Round(badgeRect),
                ExtensionEnabled ? AccentColor : DisabledColor,
                TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPrefix);
        }
        else
        {
            float iconSz = 15f * dpiScale;
            Color fg = ExtensionEnabled ? IconColor : DisabledColor;
            VeltoVectorIcons.Draw(
                e.Graphics,
                FallbackIcon,
                new RectangleF((Width - iconSz) / 2f, (Height - iconSz) / 2f, iconSz, iconSz),
                fg,
                1.7f);
        }

        if (ShowStatusDot)
        {
            int dotSz = Math.Max(5, (int)Math.Round(6f * dpiScale));
            int dotX = Width - (int)Math.Round(8f * dpiScale);
            int dotY = Height - (int)Math.Round(9f * dpiScale);
            using var dotBrush = new SolidBrush(ExtensionEnabled ? StatusDotColor : DisabledColor);
            e.Graphics.FillEllipse(dotBrush, dotX, dotY, dotSz, dotSz);
        }
    }
}

public sealed class VeltoLoadingBar : Control
{
    private readonly System.Windows.Forms.Timer _animTimer;
    private float _phase;
    private bool _loading;

    public VeltoThemePalette Palette { get; set; } = VeltoThemePalette.For(false);

    public VeltoLoadingBar()
    {
        SetStyle(
            ControlStyles.UserPaint |
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer,
            true);
        DoubleBuffered = true;
        Height = 2;
        Dock = DockStyle.Top;
        _animTimer = new System.Windows.Forms.Timer { Interval = 22 };
        _animTimer.Tick += (_, _) =>
        {
            _phase = (_phase + 0.032f) % 1.4f;
            Invalidate();
        };
    }

    public void SetLoading(bool loading)
    {
        if (_loading == loading) return;
        _loading = loading;
        if (_loading)
        {
            _phase = 0f;
            _animTimer.Start();
        }
        else
        {
            _animTimer.Stop();
        }
        Invalidate();
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _animTimer.Stop();
            _animTimer.Dispose();
        }
        base.Dispose(disposing);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        e.Graphics.Clear(Palette.ToolbarBg);
        using var borderPen = new Pen(Palette.Border, 1f);
        e.Graphics.DrawLine(borderPen, 0, Height - 1, Width, Height - 1);

        if (!_loading || Width <= 0) return;

        float barW = Math.Max(110f, Width * 0.30f);
        float x = (_phase * (Width + barW)) - barW;
        var rect = new RectangleF(x, 0, barW, Height);
        using var grad = new LinearGradientBrush(
            new PointF(Math.Max(0, x), 0),
            new PointF(Math.Max(1, x + barW), 0),
            Palette.Accent,
            Palette.Cyan);
        e.Graphics.FillRectangle(grad, rect);
    }
}

public sealed class VeltoTabVisual
{
    public required string TabId { get; init; }
    public string Title { get; set; } = "New Tab";
    public bool IsIncognito { get; set; }
    public bool IsVeltoPage { get; set; }
    public bool IsPinned { get; set; }
    public bool IsMuted { get; set; }
}

public sealed class VeltoChromeTabStrip : Control
{
    private readonly List<VeltoTabVisual> _tabs = new();
    private readonly List<RectangleF> _tabRects = new();
    private readonly List<RectangleF> _closeRects = new();
    private RectangleF _addTabRect;
    private string? _activeTabId;
    private int _hoveredTabIndex = -1;
    private int _hoveredCloseIndex = -1;
    private bool _hoveredAddTab;

    public VeltoThemePalette Palette { get; set; } = VeltoThemePalette.For(false);
    public string UiLayoutId { get; set; } = "glass";

    public event Action<string>? TabSelected;
    public event Action<string>? TabCloseRequested;
    public event Action<string, Point>? TabContextMenuRequested;
    public event Action? NewTabRequested;
    public event Action? CaptionDragRequested;
    public event Action? CaptionDoubleClickRequested;

    public VeltoChromeTabStrip()
    {
        SetStyle(
            ControlStyles.UserPaint |
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer,
            true);
        DoubleBuffered = true;
        Height = 40;
        Resize += (_, _) => RecalculateLayout();
    }

    protected override void OnDpiChangedAfterParent(EventArgs e)
    {
        base.OnDpiChangedAfterParent(e);
        RecalculateLayout();
        Invalidate();
    }

    protected override void WndProc(ref Message m)
    {
        const int WM_NCHITTEST = 0x0084;
        const int HTTRANSPARENT = -1;
        if (m.Msg == WM_NCHITTEST && FindForm() is { WindowState: FormWindowState.Normal })
        {
            int sy = (short)((m.LParam.ToInt64() >> 16) & 0xFFFF);
            int sx = (short)(m.LParam.ToInt64() & 0xFFFF);
            var pt = PointToClient(new Point(sx, sy));
            int topBorder = (int)Math.Round(5f * Math.Max(1f, DeviceDpi / 96f));
            if (pt.Y >= 0 && pt.Y < topBorder)
            {
                m.Result = (IntPtr)HTTRANSPARENT;
                return;
            }
        }
        base.WndProc(ref m);
    }

    public void SetTabs(IEnumerable<VeltoTabVisual> tabs, string? activeTabId)
    {
        _tabs.Clear();
        _tabs.AddRange(tabs);
        _activeTabId = activeTabId;
        RecalculateLayout();
        Invalidate();
    }

    private void RecalculateLayout()
    {
        _tabRects.Clear();
        _closeRects.Clear();

        float s = Math.Max(1f, DeviceDpi / 96f);
        string layoutMode = (UiLayoutId ?? "glass").Trim().ToLowerInvariant();
        int leftPad = (int)Math.Round(42 * s);
        int addBtnSize = (int)Math.Round(28 * s);
        int rightReserve = (int)Math.Round(12 * s) + addBtnSize;
        int avail = Math.Max((int)Math.Round(140 * s), Width - leftPad - rightReserve);

        float tabWidth = _tabs.Count == 0
            ? 200f * s
            : Math.Clamp((float)avail / _tabs.Count, 100f * s, 236f * s);

        float x = leftPad;
        float y = 6f * s;
        float h = layoutMode == "zen" ? Math.Max(24f, Height - 11f * s) : Math.Max(26f, Height - 6f * s);
        float closeSize = 18f * s;

        for (int i = 0; i < _tabs.Count; i++)
        {
            var r = new RectangleF(x, y, tabWidth - 5f * s, h);
            _tabRects.Add(r);
            _closeRects.Add(new RectangleF(r.Right - 24f * s, r.Y + (r.Height - closeSize) / 2f, closeSize, closeSize));
            x += tabWidth;
        }

        _addTabRect = new RectangleF(Math.Min(x + 3f * s, Width - addBtnSize - 4f * s), y + (h - addBtnSize) / 2f, addBtnSize, addBtnSize);
    }

    protected override void OnMouseMove(MouseEventArgs e)
    {
        base.OnMouseMove(e);
        int tabIdx = -1;
        int closeIdx = -1;
        for (int i = 0; i < _tabRects.Count; i++)
        {
            if (_closeRects[i].Contains(e.Location))
            {
                tabIdx = i;
                closeIdx = i;
                break;
            }
            if (_tabRects[i].Contains(e.Location))
            {
                tabIdx = i;
                break;
            }
        }
        bool overAdd = _addTabRect.Contains(e.Location);
        if (tabIdx != _hoveredTabIndex || closeIdx != _hoveredCloseIndex || overAdd != _hoveredAddTab)
        {
            _hoveredTabIndex = tabIdx;
            _hoveredCloseIndex = closeIdx;
            _hoveredAddTab = overAdd;
            Cursor = (tabIdx >= 0 || overAdd) ? Cursors.Hand : Cursors.Default;
            Invalidate();
        }
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        _hoveredTabIndex = -1;
        _hoveredCloseIndex = -1;
        _hoveredAddTab = false;
        Cursor = Cursors.Default;
        Invalidate();
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        base.OnMouseDown(e);
        if (e.Button == MouseButtons.Left)
        {
            if (_addTabRect.Contains(e.Location))
            {
                NewTabRequested?.Invoke();
                return;
            }
            for (int i = 0; i < _tabRects.Count; i++)
            {
                if (_closeRects[i].Contains(e.Location))
                {
                    TabCloseRequested?.Invoke(_tabs[i].TabId);
                    return;
                }
                if (_tabRects[i].Contains(e.Location))
                {
                    TabSelected?.Invoke(_tabs[i].TabId);
                    return;
                }
            }
            if (e.Clicks >= 2)
            {
                CaptionDoubleClickRequested?.Invoke();
            }
            else
            {
                CaptionDragRequested?.Invoke();
            }
        }
        else if (e.Button == MouseButtons.Middle)
        {
            for (int i = 0; i < _tabRects.Count; i++)
            {
                if (_tabRects[i].Contains(e.Location))
                {
                    TabCloseRequested?.Invoke(_tabs[i].TabId);
                    return;
                }
            }
        }
        else if (e.Button == MouseButtons.Right)
        {
            for (int i = 0; i < _tabRects.Count; i++)
            {
                if (_tabRects[i].Contains(e.Location))
                {
                    TabContextMenuRequested?.Invoke(_tabs[i].TabId, PointToScreen(e.Location));
                    return;
                }
            }
        }
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.Clear(Palette.TabStripBg);

        float s = Math.Max(1f, DeviceDpi / 96f);
        string layoutMode = (UiLayoutId ?? "glass").Trim().ToLowerInvariant();
        int activeIndex = _tabs.FindIndex(t => t.TabId == _activeTabId);

        // Crisp Velto-Browser Emblem on top-left
        float brandSize = 22f * s;
        var brandBox = new RectangleF(10f * s, (Height - brandSize) / 2f + 1f * s, brandSize, brandSize);
        VeltoVectorIcons.DrawBrandCompass(g, brandBox, Palette.IsIncognito, withLauncherBadge: true);

        using var tabFont = new Font("Segoe UI", 9f, FontStyle.Regular);
        using var activeTabFont = new Font("Segoe UI", 9f, FontStyle.Bold);

        for (int i = 0; i < _tabs.Count; i++)
        {
            var tab = _tabs[i];
            var rect = _tabRects[i];
            bool active = tab.TabId == _activeTabId;
            bool hovered = i == _hoveredTabIndex;

            // Subtle Chrome-like vertical divider between adjacent inactive tabs
            if (!active && !hovered && i > 0 && (i - 1) != activeIndex && (i - 1) != _hoveredTabIndex)
            {
                using var divPen = new Pen(Color.FromArgb(95, Palette.Border), 1f);
                g.DrawLine(divPen, rect.X - 2f * s, rect.Y + 7f * s, rect.X - 2f * s, rect.Bottom - 8f * s);
            }

            if (layoutMode == "zen")
            {
                float rZen = 11f * s;
                if (active)
                {
                    using var fill = new SolidBrush(Palette.ToolbarBg);
                    using var path = VeltoGeometry.RoundedRect(rect, rZen);
                    g.FillPath(fill, path);
                    using var borderPen = new Pen(Color.FromArgb(90, Palette.Border), 1f);
                    g.DrawPath(borderPen, path);
                }
                else if (hovered)
                {
                    using var fill = new SolidBrush(Color.FromArgb(145, Palette.HoverOverlay));
                    using var path = VeltoGeometry.RoundedRect(rect, rZen);
                    g.FillPath(fill, path);
                }
            }
            else if (layoutMode == "cockpit")
            {
                float rCockpit = 6f * s;
                if (active)
                {
                    using var fill = new SolidBrush(Palette.ToolbarBg);
                    using var path = VeltoGeometry.TopRoundedRect(rect, rCockpit);
                    g.FillPath(fill, path);

                    using var borderPen = new Pen(Palette.Border, 1f);
                    g.DrawLine(borderPen, rect.X, rect.Bottom, rect.X, rect.Y + rCockpit);
                    g.DrawArc(borderPen, rect.X, rect.Y, rCockpit * 2f, rCockpit * 2f, 180, 90);
                    g.DrawLine(borderPen, rect.X + rCockpit, rect.Y, rect.Right - rCockpit, rect.Y);
                    g.DrawArc(borderPen, rect.Right - rCockpit * 2f, rect.Y, rCockpit * 2f, rCockpit * 2f, 270, 90);
                    g.DrawLine(borderPen, rect.Right, rect.Y + rCockpit, rect.Right, rect.Bottom);

                    var topAccent = new RectangleF(rect.X + 8f * s, rect.Y + 1f, Math.Max(14f * s, rect.Width - 16f * s), 2.4f * s);
                    using var grad = new LinearGradientBrush(
                        new PointF(topAccent.Left, topAccent.Top),
                        new PointF(topAccent.Right, topAccent.Bottom),
                        Palette.Accent,
                        Palette.Cyan);
                    g.FillRectangle(grad, topAccent);
                }
                else if (hovered)
                {
                    using var fill = new SolidBrush(Palette.HoverOverlay);
                    using var path = VeltoGeometry.RoundedRect(new RectangleF(rect.X, rect.Y + 2f * s, rect.Width, rect.Height - 5f * s), rCockpit);
                    g.FillPath(fill, path);
                }
            }
            else if (layoutMode == "classic")
            {
                float rClassic = 9f * s;
                if (active)
                {
                    using var fill = new SolidBrush(Palette.ToolbarBg);
                    using var path = VeltoGeometry.TopRoundedRect(rect, rClassic);
                    g.FillPath(fill, path);

                    using var borderPen = new Pen(Palette.Border, 1f);
                    g.DrawLine(borderPen, rect.X, rect.Bottom, rect.X, rect.Y + rClassic);
                    g.DrawArc(borderPen, rect.X, rect.Y, rClassic * 2f, rClassic * 2f, 180, 90);
                    g.DrawLine(borderPen, rect.X + rClassic, rect.Y, rect.Right - rClassic, rect.Y);
                    g.DrawArc(borderPen, rect.Right - rClassic * 2f, rect.Y, rClassic * 2f, rClassic * 2f, 270, 90);
                    g.DrawLine(borderPen, rect.Right, rect.Y + rClassic, rect.Right, rect.Bottom);
                }
                else if (hovered)
                {
                    using var fill = new SolidBrush(Palette.HoverOverlay);
                    using var path = VeltoGeometry.RoundedRect(new RectangleF(rect.X, rect.Y + 2f * s, rect.Width, rect.Height - 5f * s), 8f * s);
                    g.FillPath(fill, path);
                }
            }
            else
            {
                // Glass mode: Chrome/Firefox seamless top-rounded connected tab with luminous top accent bar
                float rGlass = 10f * s;
                if (active)
                {
                    using var fill = new SolidBrush(Palette.ToolbarBg);
                    using var path = VeltoGeometry.TopRoundedRect(rect, rGlass);
                    g.FillPath(fill, path);

                    using var borderPen = new Pen(Color.FromArgb(145, Palette.Border), 1f);
                    g.DrawLine(borderPen, rect.X, rect.Bottom, rect.X, rect.Y + rGlass);
                    g.DrawArc(borderPen, rect.X, rect.Y, rGlass * 2f, rGlass * 2f, 180, 90);
                    g.DrawLine(borderPen, rect.X + rGlass, rect.Y, rect.Right - rGlass, rect.Y);
                    g.DrawArc(borderPen, rect.Right - rGlass * 2f, rect.Y, rGlass * 2f, rGlass * 2f, 270, 90);
                    g.DrawLine(borderPen, rect.Right, rect.Y + rGlass, rect.Right, rect.Bottom);

                    var topBarRect = new RectangleF(rect.X + 12f * s, rect.Y + 1f, Math.Max(14f * s, rect.Width - 24f * s), 2.2f * s);
                    using var topGrad = new LinearGradientBrush(
                        new PointF(topBarRect.Left, topBarRect.Top),
                        new PointF(topBarRect.Right, topBarRect.Bottom),
                        Palette.Accent,
                        Palette.Cyan);
                    using var topPath = VeltoGeometry.RoundedRect(topBarRect, 1.1f * s);
                    g.FillPath(topGrad, topPath);
                }
                else if (hovered)
                {
                    using var fill = new SolidBrush(Palette.HoverOverlay);
                    using var path = VeltoGeometry.RoundedRect(new RectangleF(rect.X, rect.Y + 2f * s, rect.Width, rect.Height - 5f * s), 9f * s);
                    g.FillPath(fill, path);
                }
            }

            // Tab Icon
            float tabIconSize = 14f * s;
            var iconRect = new RectangleF(rect.X + (active ? 12f : 10f) * s, rect.Y + (rect.Height - tabIconSize) / 2f, tabIconSize, tabIconSize);
            if (tab.IsIncognito)
            {
                VeltoVectorIcons.Draw(g, VeltoIconKind.Incognito, iconRect, Palette.Accent, 1.45f);
            }
            else if (tab.IsVeltoPage)
            {
                VeltoVectorIcons.DrawBrandCompass(g, iconRect, isIncognito: false, withLauncherBadge: false);
            }
            else
            {
                VeltoVectorIcons.Draw(g, VeltoIconKind.Globe, iconRect, active ? Palette.Accent : Palette.TextMuted, 1.45f);
            }

            float rightPad = (active || hovered) ? 27f * s : 10f * s;
            if (tab.IsPinned)
            {
                float pinSize = 6f * s;
                using var pinBrush = new SolidBrush(Palette.Accent);
                g.FillEllipse(pinBrush, rect.Right - rightPad - pinSize - 2f * s, rect.Y + (rect.Height - pinSize) / 2f, pinSize, pinSize);
                rightPad += pinSize + 5f * s;
            }
            if (tab.IsMuted)
            {
                float muteW = 12f * s;
                var muteRect = new RectangleF(rect.Right - rightPad - muteW, rect.Y + (rect.Height - 10f * s) / 2f, muteW, 10f * s);
                using var mutePen = new Pen(Palette.Rose, 1.4f * s) { StartCap = LineCap.Round, EndCap = LineCap.Round };
                g.DrawLine(mutePen, muteRect.X + 2f * s, muteRect.Y + 3f * s, muteRect.X + 2f * s, muteRect.Bottom - 3f * s);
                g.DrawLine(mutePen, muteRect.X + 2f * s, muteRect.Y + 3f * s, muteRect.X + 6f * s, muteRect.Y + 1f * s);
                g.DrawLine(mutePen, muteRect.X + 2f * s, muteRect.Bottom - 3f * s, muteRect.X + 6f * s, muteRect.Bottom - 1f * s);
                g.DrawLine(mutePen, muteRect.X + 6f * s, muteRect.Y + 1f * s, muteRect.X + 6f * s, muteRect.Bottom - 1f * s);
                g.DrawLine(mutePen, muteRect.X + 7.5f * s, muteRect.Y + 2f * s, muteRect.Right - 1f * s, muteRect.Bottom - 2f * s);
                g.DrawLine(mutePen, muteRect.Right - 1f * s, muteRect.Y + 2f * s, muteRect.X + 7.5f * s, muteRect.Bottom - 2f * s);
                rightPad += muteW + 4f * s;
            }

            // Title text
            float textLeft = rect.X + (active ? 31f : 29f) * s;
            var textRect = new Rectangle((int)textLeft, (int)rect.Y, Math.Max(10, (int)(rect.Right - rightPad - textLeft)), (int)rect.Height);
            TextRenderer.DrawText(
                g,
                tab.Title,
                active ? activeTabFont : tabFont,
                textRect,
                active ? Palette.TextPrimary : Palette.TextMuted,
                TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);

            // Close button (X) — shown on active or hovered tab
            if (active || hovered)
            {
                var closeR = _closeRects[i];
                if (i == _hoveredCloseIndex)
                {
                    using var hoverBrush = new SolidBrush(Color.FromArgb(46, Palette.Rose));
                    g.FillEllipse(hoverBrush, closeR);
                }
                float cPad = 4.5f * s;
                var closeIconR = new RectangleF(closeR.X + cPad, closeR.Y + cPad, closeR.Width - cPad * 2f, closeR.Height - cPad * 2f);
                VeltoVectorIcons.Draw(
                    g,
                    VeltoIconKind.Close,
                    closeIconR,
                    i == _hoveredCloseIndex ? Palette.Rose : Palette.TextMuted,
                    1.45f);
            }
        }

        // Bottom hairline border everywhere EXCEPT under the active connected tab (Chrome/Firefox look)
        if (layoutMode == "zen")
        {
            using var bottomPen = new Pen(Palette.Border, 1f);
            g.DrawLine(bottomPen, 0, Height - 1, Width, Height - 1);
        }
        else
        {
            using var bottomPen = new Pen(Palette.Border, 1f);
            if (activeIndex >= 0 && activeIndex < _tabRects.Count)
            {
                var activeR = _tabRects[activeIndex];
                if (activeR.X > 0) g.DrawLine(bottomPen, 0, Height - 1, activeR.X, Height - 1);
                if (activeR.Right < Width) g.DrawLine(bottomPen, activeR.Right, Height - 1, Width, Height - 1);
            }
            else
            {
                g.DrawLine(bottomPen, 0, Height - 1, Width, Height - 1);
            }
        }

        // "+" New Tab Capsule Button
        if (_hoveredAddTab)
        {
            using var addBg = new SolidBrush(Palette.HoverOverlay);
            using var addPath = VeltoGeometry.RoundedRect(_addTabRect, 9f * s);
            g.FillPath(addBg, addPath);
        }
        float pPad = 7f * s;
        var plusIconR = new RectangleF(_addTabRect.X + pPad, _addTabRect.Y + pPad, _addTabRect.Width - pPad * 2f, _addTabRect.Height - pPad * 2f);
        VeltoVectorIcons.Draw(g, VeltoIconKind.Plus, plusIconR, Palette.TextPrimary, 1.75f);
    }
}

public sealed class VeltoStatusBubble : Control
{
    private string _statusText = "";
    private bool _isLoading;
    private float _pulsePhase;
    private readonly System.Windows.Forms.Timer _pulseTimer;

    public VeltoThemePalette Palette { get; set; } = VeltoThemePalette.For(true);

    public VeltoStatusBubble()
    {
        SetStyle(
            ControlStyles.UserPaint |
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer,
            true);
        DoubleBuffered = true;
        Visible = false;
        Height = 26;
        Width = 220;
        _pulseTimer = new System.Windows.Forms.Timer { Interval = 60 };
        _pulseTimer.Tick += (_, _) =>
        {
            _pulsePhase = (_pulsePhase + 0.18f) % ((float)(Math.PI * 2));
            Invalidate();
        };
    }

    public void UpdateStatus(string? text, bool isLoading, int maxContainerWidth)
    {
        string clean = (text ?? "").Trim();
        if (string.IsNullOrEmpty(clean) && !isLoading)
        {
            _statusText = "";
            _isLoading = false;
            _pulseTimer.Stop();
            Visible = false;
            return;
        }

        if (string.IsNullOrEmpty(clean))
        {
            clean = "Loading page...";
        }

        _statusText = clean;
        _isLoading = isLoading;
        if (_isLoading && !_pulseTimer.Enabled) _pulseTimer.Start();
        else if (!_isLoading && _pulseTimer.Enabled) _pulseTimer.Stop();

        int capWidth = Math.Max(220, maxContainerWidth - 24);
        int extraW = _isLoading ? 34 : 24;
        int maxTextW = Math.Max(120, capWidth - extraW);
        Size measuredSingle;
        Size measuredWrap;
        using (var font = new Font("Segoe UI", 8.5f, FontStyle.Regular))
        {
            measuredSingle = TextRenderer.MeasureText(clean, font, new Size(int.MaxValue, 40), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine);
            measuredWrap = TextRenderer.MeasureText(clean, font, new Size(maxTextW, 64), TextFormatFlags.NoPrefix | TextFormatFlags.WordBreak);
        }
        bool multiLine = measuredSingle.Width > maxTextW;
        int targetW = multiLine ? capWidth : Math.Clamp(measuredSingle.Width + extraW, 120, capWidth);
        int targetH = multiLine ? Math.Clamp(measuredWrap.Height + 10, 28, 42) : 26;
        if (Width != targetW || Height != targetH)
        {
            Size = new Size(targetW, targetH);
            ApplyRoundedRegion();
        }
        BackColor = Palette.ToolbarBg;
        Visible = true;
        BringToFront();
        Invalidate();
    }

    private void ApplyRoundedRegion()
    {
        if (Width <= 4 || Height <= 4) return;
        using var path = VeltoGeometry.RoundedRect(new RectangleF(0, 0, Width, Height), 9f);
        var prev = Region;
        Region = new Region(path);
        prev?.Dispose();
    }

    protected override void OnSizeChanged(EventArgs e)
    {
        base.OnSizeChanged(e);
        ApplyRoundedRegion();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.Clear(Palette.ToolbarBg);

        var rect = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
        using var path = VeltoGeometry.RoundedRect(rect, 8.5f);
        using var bgBrush = new SolidBrush(Palette.CardBg);
        using var borderPen = new Pen(Palette.Border, 1f);
        g.FillPath(bgBrush, path);
        g.DrawPath(borderPen, path);

        int textLeft = 10;
        if (_isLoading)
        {
            int alpha = (int)(135 + 120 * ((Math.Sin(_pulsePhase) + 1.0) * 0.5));
            using var dotBrush = new SolidBrush(Color.FromArgb(alpha, Palette.Cyan));
            g.FillEllipse(dotBrush, 9f, (Height - 7f) / 2f, 7f, 7f);
            textLeft = 21;
        }

        using var font = new Font("Segoe UI", 8.5f, FontStyle.Regular);
        var textRect = new Rectangle(textLeft, 2, Math.Max(10, Width - textLeft - 8), Math.Max(16, Height - 4));
        TextRenderer.DrawText(
            g,
            _statusText,
            font,
            textRect,
            Palette.TextMuted,
            TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.WordBreak | TextFormatFlags.NoPrefix);
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing)
        {
            _pulseTimer.Stop();
            _pulseTimer.Dispose();
            Region?.Dispose();
        }
        base.Dispose(disposing);
    }
}

public static class VeltoWallpaperManager
{
    private static string _cachedKey = "";
    private static string _cachedDataUri = "";

    public static (bool Ok, string SavedFileName, string Error) SaveUploadedWallpaper(string sourceFilePath)
    {
        try
        {
            if (string.IsNullOrWhiteSpace(sourceFilePath) || !File.Exists(sourceFilePath))
            {
                return (false, "", "Selected file not found.");
            }

            string ext = Path.GetExtension(sourceFilePath).ToLowerInvariant();
            string stamp = DateTime.UtcNow.ToString("yyyyMMdd_HHmmss");
            string safeBase = "wallpaper_" + stamp;

            // Keep WebP/small PNG as-is; optimize large JPEG/PNG/BMP safely for instant WebView2 rendering
            if (ext == ".webp")
            {
                string destName = safeBase + ".webp";
                File.Copy(sourceFilePath, Path.Combine(VeltoStorage.ThemesDirectory, destName), true);
                return (true, destName, "");
            }

            using var img = Image.FromFile(sourceFilePath);
            int maxDim = 1920;
            int w = img.Width;
            int h = img.Height;
            if (w > maxDim || h > maxDim)
            {
                double scale = Math.Min((double)maxDim / w, (double)maxDim / h);
                w = Math.Max(1, (int)(w * scale));
                h = Math.Max(1, (int)(h * scale));
            }

            using var bmp = new Bitmap(w, h);
            using (var g = Graphics.FromImage(bmp))
            {
                g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                g.SmoothingMode = SmoothingMode.HighQuality;
                g.DrawImage(img, 0, 0, w, h);
            }

            string outName = safeBase + ".jpg";
            string outPath = Path.Combine(VeltoStorage.ThemesDirectory, outName);
            var jpgCodec = Array.Find(ImageCodecInfo.GetImageEncoders(), c => c.FormatID == ImageFormat.Jpeg.Guid);
            if (jpgCodec != null)
            {
                using var ep = new EncoderParameters(1);
                ep.Param[0] = new EncoderParameter(Encoder.Quality, 88L);
                bmp.Save(outPath, jpgCodec, ep);
            }
            else
            {
                bmp.Save(outPath, ImageFormat.Jpeg);
            }
            return (true, outName, "");
        }
        catch (Exception ex)
        {
            return (false, "", ex.Message);
        }
    }

    public static string GetWallpaperDataUri(string? fileName)
    {
        if (string.IsNullOrWhiteSpace(fileName)) return "";
        try
        {
            string safeName = Path.GetFileName(fileName);
            string fullPath = Path.Combine(VeltoStorage.ThemesDirectory, safeName);
            if (!File.Exists(fullPath)) return "";

            var info = new FileInfo(fullPath);
            string key = $"{safeName}:{info.Length}:{info.LastWriteTimeUtc.Ticks}";
            if (key == _cachedKey && !string.IsNullOrEmpty(_cachedDataUri))
            {
                return _cachedDataUri;
            }

            string mime = Path.GetExtension(safeName).ToLowerInvariant() switch
            {
                ".png" => "image/png",
                ".webp" => "image/webp",
                ".bmp" => "image/bmp",
                _ => "image/jpeg"
            };
            byte[] bytes = File.ReadAllBytes(fullPath);
            _cachedDataUri = $"data:{mime};base64,{Convert.ToBase64String(bytes)}";
            _cachedKey = key;
            return _cachedDataUri;
        }
        catch
        {
            return "";
        }
    }

    public static void DeleteWallpaper(string? fileName)
    {
        if (string.IsNullOrWhiteSpace(fileName)) return;
        try
        {
            string fullPath = Path.Combine(VeltoStorage.ThemesDirectory, Path.GetFileName(fileName));
            if (File.Exists(fullPath)) File.Delete(fullPath);
            _cachedKey = "";
            _cachedDataUri = "";
        }
        catch
        {
            // Ignore delete failure safely
        }
    }
}

public sealed record PcTelemetrySnapshot(
    int CpuPercent,
    double RamUsedGb,
    double RamTotalGb,
    int BatteryPercent,
    bool HasBattery,
    bool IsCharging,
    bool IsOnline,
    string LocalTimeLabel);

public static class VeltoPcTelemetry
{
    [StructLayout(LayoutKind.Sequential)]
    private struct FILETIME
    {
        public uint dwLowDateTime;
        public uint dwHighDateTime;
        public ulong ToUInt64() => ((ulong)dwHighDateTime << 32) | dwLowDateTime;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Auto)]
    private struct MEMORYSTATUSEX
    {
        public uint dwLength;
        public uint dwMemoryLoad;
        public ulong ullTotalPhys;
        public ulong ullAvailPhys;
        public ulong ullTotalPageFile;
        public ulong ullAvailPageFile;
        public ulong ullTotalVirtual;
        public ulong ullAvailVirtual;
        public ulong ullAvailExtendedVirtual;
    }

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GetSystemTimes(out FILETIME idleTime, out FILETIME kernelTime, out FILETIME userTime);

    [DllImport("kernel32.dll", CharSet = CharSet.Auto, SetLastError = true)]
    private static extern bool GlobalMemoryStatusEx(ref MEMORYSTATUSEX lpBuffer);

    private static ulong _prevIdle;
    private static ulong _prevKernel;
    private static ulong _prevUser;
    private static int _lastCpu = 8;

    public static PcTelemetrySnapshot GetSnapshot()
    {
        int cpu = _lastCpu;
        try
        {
            if (GetSystemTimes(out var idleF, out var kernelF, out var userF))
            {
                ulong idle = idleF.ToUInt64();
                ulong kernel = kernelF.ToUInt64();
                ulong user = userF.ToUInt64();

                if (_prevKernel != 0)
                {
                    ulong dIdle = idle - _prevIdle;
                    ulong dTotal = (kernel - _prevKernel) + (user - _prevUser);
                    if (dTotal > 0)
                    {
                        cpu = (int)Math.Clamp(Math.Round((1.0 - (double)dIdle / dTotal) * 100.0), 1, 100);
                        _lastCpu = cpu;
                    }
                }
                _prevIdle = idle;
                _prevKernel = kernel;
                _prevUser = user;
            }
        }
        catch { }

        double ramUsed = 0, ramTotal = 0;
        try
        {
            var mem = new MEMORYSTATUSEX { dwLength = (uint)Marshal.SizeOf<MEMORYSTATUSEX>() };
            if (GlobalMemoryStatusEx(ref mem))
            {
                ramTotal = Math.Round(mem.ullTotalPhys / (1024.0 * 1024.0 * 1024.0), 1);
                ramUsed = Math.Round((mem.ullTotalPhys - mem.ullAvailPhys) / (1024.0 * 1024.0 * 1024.0), 1);
            }
        }
        catch { }

        int batteryPct = 100;
        bool hasBattery = false;
        bool isCharging = false;
        try
        {
            var ps = SystemInformation.PowerStatus;
            hasBattery = ps.BatteryChargeStatus != BatteryChargeStatus.NoSystemBattery &&
                         ps.BatteryChargeStatus != BatteryChargeStatus.Unknown;
            if (hasBattery)
            {
                batteryPct = Math.Clamp((int)Math.Round(ps.BatteryLifePercent * 100f), 0, 100);
                isCharging = ps.PowerLineStatus == PowerLineStatus.Online;
            }
        }
        catch { }

        bool online = true;
        try { online = NetworkInterface.GetIsNetworkAvailable(); }
        catch { }

        return new PcTelemetrySnapshot(
            cpu,
            ramUsed,
            ramTotal,
            batteryPct,
            hasBattery,
            isCharging,
            online,
            DateTime.Now.ToString("hh:mm tt"));
    }

    public static Bitmap CreateBookmarkBrandIcon(string title, string url)
    {
        var bmp = new Bitmap(16, 16);
        using var g = Graphics.FromImage(bmp);
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.Clear(Color.Transparent);
        string u = (url ?? "").ToLowerInvariant();
        if (u.Contains("google.com") && !u.Contains("chromewebstore"))
        {
            using var bg = new SolidBrush(Color.White);
            g.FillEllipse(bg, 1, 1, 14, 14);
            using var f = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            TextRenderer.DrawText(g, "G", f, new Rectangle(0, -1, 16, 16), Color.FromArgb(66, 133, 244), TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
            return bmp;
        }
        if (u.Contains("youtube.com") || u.Contains("youtu.be"))
        {
            using var bg = new SolidBrush(Color.FromArgb(255, 0, 0));
            using var path = VeltoGeometry.RoundedRect(new RectangleF(1, 2.5f, 14, 11), 3f);
            g.FillPath(bg, path);
            using var wb = new SolidBrush(Color.White);
            g.FillPolygon(wb, new[] { new PointF(6.5f, 5f), new PointF(11.5f, 8f), new PointF(6.5f, 11f) });
            return bmp;
        }
        if (u.Contains("github.com"))
        {
            using var bg = new SolidBrush(Color.FromArgb(36, 41, 47));
            g.FillEllipse(bg, 1, 1, 14, 14);
            using var f = new Font("Segoe UI", 6.8f, FontStyle.Bold);
            TextRenderer.DrawText(g, "GH", f, new Rectangle(0, 0, 16, 16), Color.White, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
            return bmp;
        }
        if (u.Contains("chromewebstore") || u.Contains("webstore"))
        {
            VeltoVectorIcons.Draw(g, VeltoIconKind.Extension, new RectangleF(1, 1, 14, 14), Color.FromArgb(16, 185, 129), 1.6f);
            return bmp;
        }

        string ch = string.IsNullOrWhiteSpace(title) ? "V" : title.Trim()[..1].ToUpperInvariant();
        using var tileBg = new SolidBrush(Color.FromArgb(59, 130, 246));
        using var tilePath = VeltoGeometry.RoundedRect(new RectangleF(1, 1, 14, 14), 4f);
        g.FillPath(tileBg, tilePath);
        using var chFont = new Font("Segoe UI", 7.5f, FontStyle.Bold);
        TextRenderer.DrawText(g, ch, chFont, new Rectangle(0, 0, 16, 16), Color.White, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
        return bmp;
    }
}
