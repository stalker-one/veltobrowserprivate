using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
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
    BrandCompassPlain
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

    public static VeltoThemePalette For(bool dark, bool incognito = false)
    {
        if (incognito)
        {
            return new VeltoThemePalette
            {
                IsDark = true,
                IsIncognito = true,
                WindowBg = Color.FromArgb(15, 13, 26),
                TabStripBg = Color.FromArgb(11, 9, 20),
                ToolbarBg = Color.FromArgb(26, 22, 42),
                CardBg = Color.FromArgb(34, 29, 54),
                OmniboxBg = Color.FromArgb(18, 15, 32),
                OmniboxFocusBg = Color.FromArgb(24, 20, 42),
                Border = Color.FromArgb(62, 54, 92),
                TextPrimary = Color.FromArgb(241, 245, 249),
                TextMuted = Color.FromArgb(167, 158, 196),
                Accent = Color.FromArgb(168, 85, 247),
                Cyan = Color.FromArgb(99, 102, 241),
                AccentSoft = Color.FromArgb(46, 32, 74),
                Emerald = Color.FromArgb(52, 211, 153),
                Amber = Color.FromArgb(251, 191, 36),
                Rose = Color.FromArgb(251, 113, 133),
                HoverOverlay = Color.FromArgb(48, 42, 72)
            };
        }

        if (dark)
        {
            return new VeltoThemePalette
            {
                IsDark = true,
                IsIncognito = false,
                WindowBg = Color.FromArgb(11, 18, 32),
                TabStripBg = Color.FromArgb(8, 13, 24),
                ToolbarBg = Color.FromArgb(20, 30, 48),
                CardBg = Color.FromArgb(26, 38, 60),
                OmniboxBg = Color.FromArgb(13, 21, 38),
                OmniboxFocusBg = Color.FromArgb(17, 27, 48),
                Border = Color.FromArgb(45, 62, 89),
                TextPrimary = Color.FromArgb(241, 245, 249),
                TextMuted = Color.FromArgb(148, 163, 184),
                Accent = Color.FromArgb(59, 130, 246),
                Cyan = Color.FromArgb(6, 182, 212),
                AccentSoft = Color.FromArgb(26, 52, 98),
                Emerald = Color.FromArgb(52, 211, 153),
                Amber = Color.FromArgb(251, 191, 36),
                Rose = Color.FromArgb(251, 113, 133),
                HoverOverlay = Color.FromArgb(38, 52, 78)
            };
        }

        return new VeltoThemePalette
        {
            IsDark = false,
            IsIncognito = false,
            WindowBg = Color.FromArgb(248, 250, 252),
            TabStripBg = Color.FromArgb(226, 232, 240),
            ToolbarBg = Color.FromArgb(255, 255, 255),
            CardBg = Color.FromArgb(241, 245, 249),
            OmniboxBg = Color.FromArgb(241, 245, 249),
            OmniboxFocusBg = Color.FromArgb(255, 255, 255),
            Border = Color.FromArgb(203, 213, 225),
            TextPrimary = Color.FromArgb(15, 23, 42),
            TextMuted = Color.FromArgb(100, 116, 139),
            Accent = Color.FromArgb(37, 99, 235),
            Cyan = Color.FromArgb(6, 182, 212),
            AccentSoft = Color.FromArgb(219, 234, 254),
            Emerald = Color.FromArgb(5, 150, 105),
            Amber = Color.FromArgb(217, 119, 6),
            Rose = Color.FromArgb(225, 29, 72),
            HoverOverlay = Color.FromArgb(226, 232, 240)
        };
    }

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
            }
        }
        catch
        {
            // Older Windows builds ignore attribute 20 safely.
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
    /// <summary>
    /// Draws the exact Android Velto-Browser launcher / compass emblem matching img_velto_icon_fg.jpg and VeltoCompassLogo.
    /// </summary>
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
            using var badgePath = VeltoGeometry.RoundedRect(badgeRect, size * 0.24f);
            using var badgeBg = new SolidBrush(isIncognito ? Color.FromArgb(24, 16, 48) : Color.FromArgb(11, 18, 32));
            g.FillPath(badgeBg, badgePath);
        }

        Color cStart = isIncognito ? Color.FromArgb(168, 85, 247) : Color.FromArgb(37, 99, 235);
        Color cEnd = isIncognito ? Color.FromArgb(99, 102, 241) : Color.FromArgb(6, 214, 242);

        var gradRect = new RectangleF(cx - size * 0.45f, cy - size * 0.45f, size * 0.9f, size * 0.9f);
        using var gradBrush = new LinearGradientBrush(
            new PointF(gradRect.Left, gradRect.Bottom),
            new PointF(gradRect.Right, gradRect.Top),
            cStart,
            cEnd);

        float outerR = size * (withLauncherBadge ? 0.34f : 0.42f);
        float ringStroke = Math.Max(1.4f, size * (withLauncherBadge ? 0.085f : 0.11f));

        // Outer compass ring
        using (var ringPen = new Pen(gradBrush, ringStroke))
        {
            g.DrawEllipse(ringPen, cx - outerR, cy - outerR, outerR * 2f, outerR * 2f);
        }

        // Compass needle (NE-SW sharp diamond matching Android Velto icon)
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

        // Crisp white inner needle highlight & center jewel matching img_velto_icon_fg.jpg
        float innerTip = outerR * 0.48f;
        using (var whitePen = new Pen(Color.White, Math.Max(1.1f, size * 0.07f))
        {
            StartCap = LineCap.Round,
            EndCap = LineCap.Round
        })
        {
            g.DrawLine(whitePen, cx - innerTip * 0.65f, cy + innerTip * 0.65f, cx + innerTip * 0.8f, cy - innerTip * 0.8f);
        }
    }

    public static void Draw(Graphics g, VeltoIconKind kind, RectangleF b, Color color, float strokeWidth = 1.85f)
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
                var arc = new RectangleF(b.X + w * 0.18f, b.Y + h * 0.18f, w * 0.64f, h * 0.64f);
                g.DrawArc(pen, arc, -45, 290);
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.66f, b.Y + h * 0.18f),
                    new PointF(b.X + w * 0.80f, b.Y + h * 0.30f),
                    new PointF(b.X + w * 0.64f, b.Y + h * 0.38f)
                });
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
                using var fillShield = new SolidBrush(Color.FromArgb(42, color));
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
                // Clean unified puzzle-piece outline with top & right connectors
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
        // Keep clean flat background across whole menu width
    }

    protected override void OnRenderSeparator(ToolStripSeparatorRenderEventArgs e)
    {
        int y = e.Item.Height / 2;
        using var pen = new Pen(_p.Border, 1f);
        e.Graphics.DrawLine(pen, 10, y, e.Item.Width - 10, y);
    }

    protected override void OnRenderMenuItemBackground(ToolStripItemRenderEventArgs e)
    {
        var rect = new RectangleF(6, 2, e.Item.Width - 12, e.Item.Height - 4);
        if (e.Item.Selected || e.Item.Pressed)
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using var brush = new SolidBrush(_p.HoverOverlay);
            using var path = VeltoGeometry.RoundedRect(rect, 7f);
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
            VeltoVectorIcons.Draw(g, icon, new RectangleF(1, 1, 16, 16), palette.Accent, 1.6f);
        }
        var item = new ToolStripMenuItem(text, bmp, onClick)
        {
            Font = new Font("Segoe UI", 9.5f),
            Padding = new Padding(4, 4, 12, 4),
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
    public Color DisabledColor { get; set; } = Color.Gray;
    public Color? PillColor { get; set; }
    public Color? BadgeDotColor { get; set; }
    public string? PillText { get; set; }
    public int IconSize { get; set; } = 17;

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

        var bounds = new RectangleF(1, 1, Width - 2, Height - 2);
        if (PillColor.HasValue)
        {
            using var pillBrush = new SolidBrush(PillColor.Value);
            using var path = VeltoGeometry.RoundedRect(bounds, bounds.Height / 2f);
            e.Graphics.FillPath(pillBrush, path);
        }
        if ((_hovered || _pressed) && Enabled)
        {
            Color bg = _pressed ? Color.FromArgb(180, HoverColor) : HoverColor;
            using var bgBrush = new SolidBrush(bg);
            using var path = VeltoGeometry.RoundedRect(bounds, bounds.Height / 2f);
            e.Graphics.FillPath(bgBrush, path);
        }

        Color fg = Enabled ? IconColor : DisabledColor;
        if (string.IsNullOrEmpty(PillText))
        {
            float iconLeft = (Width - IconSize) / 2f;
            float iconTop = (Height - IconSize) / 2f;
            VeltoVectorIcons.Draw(e.Graphics, IconKind, new RectangleF(iconLeft, iconTop, IconSize, IconSize), fg, 1.9f);
        }
        else
        {
            float iconLeft = 9f;
            float iconTop = (Height - IconSize) / 2f;
            VeltoVectorIcons.Draw(e.Graphics, IconKind, new RectangleF(iconLeft, iconTop, IconSize, IconSize), fg, 1.6f);
            using var font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            var textRect = new Rectangle((int)(iconLeft + IconSize + 4), 0, Width - (int)(iconLeft + IconSize + 8), Height);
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
            using var dotBrush = new SolidBrush(BadgeDotColor.Value);
            e.Graphics.FillEllipse(dotBrush, Width - 10, 6, 7, 7);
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
        Height = 3;
        Dock = DockStyle.Top;
        _animTimer = new System.Windows.Forms.Timer { Interval = 24 };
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

        float barW = Math.Max(90f, Width * 0.28f);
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

    public event Action<string>? TabSelected;
    public event Action<string>? TabCloseRequested;
    public event Action? NewTabRequested;

    public VeltoChromeTabStrip()
    {
        SetStyle(
            ControlStyles.UserPaint |
            ControlStyles.AllPaintingInWmPaint |
            ControlStyles.OptimizedDoubleBuffer,
            true);
        DoubleBuffered = true;
        Height = 42;
        Resize += (_, _) => RecalculateLayout();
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

        int leftPad = 42; // Brand emblem anchor on far left matching Android top-left brand logo
        int addBtnSize = 28;
        int rightReserve = 12 + addBtnSize;
        int avail = Math.Max(140, Width - leftPad - rightReserve);

        float tabWidth = _tabs.Count == 0
            ? 190f
            : Math.Clamp((float)avail / _tabs.Count, 88f, 232f);

        float x = leftPad;
        float y = 6f;
        float h = Height - 6f;

        for (int i = 0; i < _tabs.Count; i++)
        {
            var r = new RectangleF(x, y, tabWidth - 4f, h);
            _tabRects.Add(r);
            _closeRects.Add(new RectangleF(r.Right - 22f, r.Y + (r.Height - 16f) / 2f, 16f, 16f));
            x += tabWidth;
        }

        _addTabRect = new RectangleF(Math.Min(x + 4f, Width - addBtnSize - 6f), 8f, addBtnSize, addBtnSize);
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
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        base.OnPaint(e);
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.Clear(Palette.TabStripBg);

        // Subtle bottom separator under inactive tabs
        using (var bottomPen = new Pen(Palette.Border, 1f))
        {
            g.DrawLine(bottomPen, 0, Height - 1, Width, Height - 1);
        }

        // Exact Android Velto-Browser app icon emblem on left of tab strip
        var brandBox = new RectangleF(9f, (Height - 24f) / 2f + 1f, 24f, 24f);
        VeltoVectorIcons.DrawBrandCompass(g, brandBox, Palette.IsIncognito, withLauncherBadge: true);

        using var tabFont = new Font("Segoe UI", 9f, FontStyle.Regular);
        using var activeTabFont = new Font("Segoe UI", 9f, FontStyle.Bold);

        for (int i = 0; i < _tabs.Count; i++)
        {
            var tab = _tabs[i];
            var rect = _tabRects[i];
            bool active = tab.TabId == _activeTabId;
            bool hovered = i == _hoveredTabIndex;

            if (active || hovered)
            {
                Color bg = active ? Palette.ToolbarBg : Palette.HoverOverlay;
                using var fill = new SolidBrush(bg);
                using var path = VeltoGeometry.TopRoundedRect(rect, 9f);
                g.FillPath(fill, path);
                if (active)
                {
                    using var borderPen = new Pen(Palette.Border, 1f);
                    g.DrawPath(borderPen, path);
                    // Blend bottom edge into toolbar and draw top accent stripe
                    using var blendPen = new Pen(Palette.ToolbarBg, 2f);
                    g.DrawLine(blendPen, rect.X + 1, Height - 1, rect.Right - 1, Height - 1);
                    using var accentPen = new Pen(Palette.Accent, 2f);
                    g.DrawLine(accentPen, rect.X + 10, rect.Y + 1, rect.Right - 10, rect.Y + 1);
                }
            }
            else if (i + 1 < _tabs.Count && _tabs[i + 1].TabId != _activeTabId)
            {
                using var divPen = new Pen(Palette.Border, 1f);
                g.DrawLine(divPen, rect.Right + 1f, rect.Y + 9f, rect.Right + 1f, rect.Bottom - 9f);
            }

            // Tab Icon: Incognito, exact Android Velto Compass (for velto:// pages), or Globe
            var iconRect = new RectangleF(rect.X + 9f, rect.Y + (rect.Height - 14f) / 2f, 14f, 14f);
            if (tab.IsIncognito)
            {
                VeltoVectorIcons.Draw(g, VeltoIconKind.Incognito, iconRect, Palette.Accent, 1.4f);
            }
            else if (tab.IsVeltoPage)
            {
                VeltoVectorIcons.DrawBrandCompass(g, iconRect, isIncognito: false, withLauncherBadge: false);
            }
            else
            {
                VeltoVectorIcons.Draw(g, VeltoIconKind.Globe, iconRect, active ? Palette.Accent : Palette.TextMuted, 1.4f);
            }

            // Title text
            var textRect = new Rectangle((int)(rect.X + 27f), (int)rect.Y, Math.Max(10, (int)(rect.Width - 50f)), (int)rect.Height);
            TextRenderer.DrawText(
                g,
                tab.Title,
                active ? activeTabFont : tabFont,
                textRect,
                active ? Palette.TextPrimary : Palette.TextMuted,
                TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix);

            // Close button (X)
            var closeR = _closeRects[i];
            if (i == _hoveredCloseIndex)
            {
                using var hoverBrush = new SolidBrush(Color.FromArgb(40, Palette.Rose));
                g.FillEllipse(hoverBrush, closeR);
            }
            var closeIconR = new RectangleF(closeR.X + 3.5f, closeR.Y + 3.5f, closeR.Width - 7f, closeR.Height - 7f);
            VeltoVectorIcons.Draw(
                g,
                VeltoIconKind.Close,
                closeIconR,
                i == _hoveredCloseIndex ? Palette.Rose : Palette.TextMuted,
                1.4f);
        }

        // "+" Add New Tab Button
        if (_hoveredAddTab)
        {
            using var addBg = new SolidBrush(Palette.HoverOverlay);
            g.FillEllipse(addBg, _addTabRect);
        }
        var plusIconR = new RectangleF(_addTabRect.X + 7f, _addTabRect.Y + 7f, _addTabRect.Width - 14f, _addTabRect.Height - 14f);
        VeltoVectorIcons.Draw(g, VeltoIconKind.Plus, plusIconR, Palette.TextPrimary, 1.7f);
    }
}
