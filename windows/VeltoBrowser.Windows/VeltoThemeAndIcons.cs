using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace VeltoBrowser.Windows;

public enum VeltoIconKind
{
    Back,
    Forward,
    Reload,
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
    Restore
}

public sealed class VeltoThemePalette
{
    public bool IsDark { get; init; }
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
    public Color AccentSoft { get; init; }
    public Color Emerald { get; init; }
    public Color Amber { get; init; }
    public Color Rose { get; init; }
    public Color HoverOverlay { get; init; }

    public static VeltoThemePalette For(bool dark, bool incognito = false)
    {
        if (incognito)
        {
            return new VeltoThemePalette
            {
                IsDark = true,
                WindowBg = Color.FromArgb(19, 17, 30),
                TabStripBg = Color.FromArgb(14, 12, 24),
                ToolbarBg = Color.FromArgb(30, 26, 46),
                CardBg = Color.FromArgb(36, 31, 56),
                OmniboxBg = Color.FromArgb(22, 19, 36),
                OmniboxFocusBg = Color.FromArgb(28, 24, 46),
                Border = Color.FromArgb(62, 54, 92),
                TextPrimary = Color.FromArgb(241, 245, 249),
                TextMuted = Color.FromArgb(167, 158, 196),
                Accent = Color.FromArgb(168, 85, 247),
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
                WindowBg = Color.FromArgb(15, 23, 42),
                TabStripBg = Color.FromArgb(11, 17, 32),
                ToolbarBg = Color.FromArgb(24, 34, 56),
                CardBg = Color.FromArgb(30, 41, 59),
                OmniboxBg = Color.FromArgb(15, 23, 42),
                OmniboxFocusBg = Color.FromArgb(20, 30, 52),
                Border = Color.FromArgb(51, 65, 85),
                TextPrimary = Color.FromArgb(241, 245, 249),
                TextMuted = Color.FromArgb(148, 163, 184),
                Accent = Color.FromArgb(59, 130, 246),
                AccentSoft = Color.FromArgb(30, 58, 110),
                Emerald = Color.FromArgb(52, 211, 153),
                Amber = Color.FromArgb(251, 191, 36),
                Rose = Color.FromArgb(251, 113, 133),
                HoverOverlay = Color.FromArgb(42, 55, 82)
            };
        }

        return new VeltoThemePalette
        {
            IsDark = false,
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

    public static void StyleDialog(Form form, VeltoThemePalette palette)
    {
        form.AutoScaleMode = AutoScaleMode.Dpi;
        form.Font = new Font("Segoe UI", 9.5f);
        form.BackColor = palette.WindowBg;
        form.ForeColor = palette.TextPrimary;
        ApplyWindowTitleBarTheme(form, palette.IsDark);
        form.HandleCreated += (_, _) => ApplyWindowTitleBarTheme(form, palette.IsDark);
        ApplyControlPaletteRecursive(form, palette);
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
                    else if (btn.Tag as string == "danger")
                    {
                        btn.BackColor = p.IsDark ? Color.FromArgb(65, 25, 36) : Color.FromArgb(255, 228, 230);
                        btn.ForeColor = p.Rose;
                        btn.FlatAppearance.BorderColor = p.Rose;
                        btn.FlatAppearance.BorderSize = 1;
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
                case ComboBox cb:
                    cb.BackColor = p.OmniboxFocusBg;
                    cb.ForeColor = p.TextPrimary;
                    break;
                case ListView lv:
                    lv.BackColor = p.ToolbarBg;
                    lv.ForeColor = p.TextPrimary;
                    lv.BorderStyle = BorderStyle.FixedSingle;
                    break;
                case CheckBox chk:
                    chk.ForeColor = p.TextPrimary;
                    break;
                case Label lbl:
                    if (lbl.Tag as string == "muted") lbl.ForeColor = p.TextMuted;
                    else if (lbl.Tag as string != "preserve_color") lbl.ForeColor = p.TextPrimary;
                    break;
                default:
                    if (c is Panel or TableLayoutPanel or FlowLayoutPanel)
                    {
                        if (c.Tag as string == "card") c.BackColor = p.CardBg;
                        else c.BackColor = Color.Transparent;
                    }
                    break;
            }
            if (c.HasChildren)
            {
                ApplyControlPaletteRecursive(c, p);
            }
        }
    }

    public static void BindProportionalColumns(ListView lv, params double[] weights)
    {
        void ResizeColumns()
        {
            if (lv.Columns.Count == 0 || lv.ClientSize.Width <= 40) return;
            int available = lv.ClientSize.Width - 6;
            double sum = 0;
            for (int i = 0; i < Math.Min(lv.Columns.Count, weights.Length); i++) sum += weights[i];
            if (sum <= 0) return;
            for (int i = 0; i < Math.Min(lv.Columns.Count, weights.Length); i++)
            {
                lv.Columns[i].Width = Math.Max(48, (int)Math.Floor(available * (weights[i] / sum)));
            }
        }
        lv.Resize += (_, _) => ResizeColumns();
        lv.HandleCreated += (_, _) => ResizeColumns();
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
    public static void Draw(Graphics g, VeltoIconKind kind, RectangleF b, Color color, float strokeWidth = 1.7f)
    {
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

            case VeltoIconKind.Home:
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.16f, b.Y + h * 0.46f),
                    new PointF(cx, b.Y + h * 0.16f),
                    new PointF(b.X + w * 0.84f, b.Y + h * 0.46f)
                });
                g.DrawLines(pen, new[]
                {
                    new PointF(b.X + w * 0.26f, b.Y + h * 0.44f),
                    new PointF(b.X + w * 0.26f, b.Y + h * 0.82f),
                    new PointF(b.X + w * 0.74f, b.Y + h * 0.82f),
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

            case VeltoIconKind.Close:
                g.DrawLine(pen, b.X + w * 0.26f, b.Y + h * 0.26f, b.X + w * 0.74f, b.Y + h * 0.74f);
                g.DrawLine(pen, b.X + w * 0.74f, b.Y + h * 0.26f, b.X + w * 0.26f, b.Y + h * 0.74f);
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
                using (var puzzle = VeltoGeometry.RoundedRect(new RectangleF(b.X + w * 0.20f, b.Y + h * 0.28f, w * 0.54f, h * 0.54f), 2.5f))
                {
                    g.DrawPath(pen, puzzle);
                }
                g.DrawArc(pen, b.X + w * 0.37f, b.Y + h * 0.14f, w * 0.20f, h * 0.18f, 180, 180);
                g.DrawArc(pen, b.X + w * 0.70f, b.Y + h * 0.45f, w * 0.16f, h * 0.20f, -90, 180);
                break;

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
                g.FillEllipse(brush, cx - dotR, b.Y + h * 0.25f - dotR, dotR * 2, dotR * 2);
                g.FillEllipse(brush, cx - dotR, cy - dotR, dotR * 2, dotR * 2);
                g.FillEllipse(brush, cx - dotR, b.Y + h * 0.75f - dotR, dotR * 2, dotR * 2);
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
                g.DrawArc(pen, b.X + w * 0.22f, b.Y + h * 0.18f, w * 0.56f, h * 0.56f, 45, 220);
                g.DrawArc(pen, b.X + w * 0.36f, b.Y + h * 0.20f, w * 0.44f, h * 0.44f, 65, 175);
                break;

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
    public int IconSize { get; set; } = 16;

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
            Color bg = _pressed
                ? Color.FromArgb(180, HoverColor)
                : HoverColor;
            using var bgBrush = new SolidBrush(bg);
            float radius = string.IsNullOrEmpty(PillText) ? bounds.Height / 2f : bounds.Height / 2f;
            using var path = VeltoGeometry.RoundedRect(bounds, radius);
            e.Graphics.FillPath(bgBrush, path);
        }

        Color fg = Enabled ? IconColor : DisabledColor;
        if (string.IsNullOrEmpty(PillText))
        {
            float iconLeft = (Width - IconSize) / 2f;
            float iconTop = (Height - IconSize) / 2f;
            VeltoVectorIcons.Draw(e.Graphics, IconKind, new RectangleF(iconLeft, iconTop, IconSize, IconSize), fg);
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

public sealed class VeltoTabVisual
{
    public required string TabId { get; init; }
    public string Title { get; set; } = "New Tab";
    public bool IsIncognito { get; set; }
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
        Height = 40;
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

        int leftPad = 8;
        int addBtnSize = 28;
        int rightReserve = 12 + addBtnSize;
        int avail = Math.Max(140, Width - leftPad - rightReserve);

        float tabWidth = _tabs.Count == 0
            ? 180f
            : Math.Clamp((float)avail / _tabs.Count, 84f, 224f);

        float x = leftPad;
        float y = 6f;
        float h = Height - 6f;

        for (int i = 0; i < _tabs.Count; i++)
        {
            var r = new RectangleF(x, y, tabWidth - 3f, h);
            _tabRects.Add(r);
            _closeRects.Add(new RectangleF(r.Right - 22f, r.Y + (r.Height - 16f) / 2f, 16f, 16f));
            x += tabWidth;
        }

        _addTabRect = new RectangleF(Math.Min(x + 4f, Width - addBtnSize - 6f), 7f, addBtnSize, addBtnSize);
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
                }
            }
            else if (i + 1 < _tabs.Count && _tabs[i + 1].TabId != _activeTabId)
            {
                using var divPen = new Pen(Palette.Border, 1f);
                g.DrawLine(divPen, rect.Right + 1f, rect.Y + 8f, rect.Right + 1f, rect.Bottom - 8f);
            }

            // Left icon (Incognito or Globe)
            var iconRect = new RectangleF(rect.X + 9f, rect.Y + (rect.Height - 13f) / 2f, 13f, 13f);
            Color iconColor = tab.IsIncognito ? Palette.Accent : (active ? Palette.Accent : Palette.TextMuted);
            VeltoVectorIcons.Draw(g, tab.IsIncognito ? VeltoIconKind.Incognito : VeltoIconKind.Globe, iconRect, iconColor, 1.4f);

            // Title text
            var textRect = new Rectangle((int)(rect.X + 26f), (int)rect.Y, Math.Max(10, (int)(rect.Width - 48f)), (int)rect.Height);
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
