using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Runtime.InteropServices;
using System.Windows.Forms;

namespace Gravity
{
    /// Telefon uygulamasındaki X-plore teması (Theme.java) ile aynı renkler.
    static class Tema
    {
        public static readonly Color Bg = Color.Black, Cubuk = Color.FromArgb(0x1B, 0x1B, 0x1B), Yuzey = Color.FromArgb(0x26, 0x26, 0x26),
            Vurgu = Color.FromArgb(0xE1, 0x78, 0x00), Yazi = Color.White, Alt = Color.FromArgb(0xB4, 0xB4, 0xB4),
            Cizgi = Color.FromArgb(0x2C, 0x2C, 0x2C), KokSatir = Color.FromArgb(0x16, 0x16, 0x16), Alan = Color.FromArgb(0x2A, 0x2A, 0x2A),
            Cerceve = Color.FromArgb(0x5A, 0x5A, 0x5A), Iz = Color.FromArgb(0x4A, 0x4A, 0x4A), Baslik = Color.FromArgb(0x3C, 0x3C, 0x3C),
            Uzeri = Color.FromArgb(0x22, 0x22, 0x22), Secili = Color.FromArgb(0x3C, 0x20, 0x00), Kilavuz = Color.FromArgb(0xC4, 0x7A, 0x26);

        public static float Olcek = 1f;
        public static int D(float x) { return (int)Math.Round(x * Olcek); }

        static readonly Dictionary<string, Font> fontlar = new Dictionary<string, Font>();
        public static Font F(float px, bool kalin = false)
        {
            string k = px + "/" + kalin; Font f;
            if (!fontlar.TryGetValue(k, out f))
                fontlar[k] = f = new Font("Segoe UI", px * Olcek, kalin ? FontStyle.Bold : FontStyle.Regular, GraphicsUnit.Pixel);
            return f;
        }

        static readonly Dictionary<string, Bitmap> simgeler = new Dictionary<string, Bitmap>();
        public static Bitmap Simge(string ad, float boy, float saydam = 1f, int don = 0)
        {
            int px = Math.Max(1, D(boy)); string k = ad + "/" + px + "/" + saydam + "/" + don; Bitmap b;
            if (simgeler.TryGetValue(k, out b)) return b;
            b = new Bitmap(px, px, System.Drawing.Imaging.PixelFormat.Format32bppPArgb);
            using (var s = typeof(Tema).Assembly.GetManifestResourceStream(ad))
                if (s != null)
                    using (var kaynak = new Bitmap(s))
                    using (var g = Graphics.FromImage(b))
                    using (var ia = new System.Drawing.Imaging.ImageAttributes())
                    {
                        if (don == 90) kaynak.RotateFlip(RotateFlipType.Rotate90FlipNone);
                        ia.SetWrapMode(WrapMode.TileFlipXY);
                        var m = new System.Drawing.Imaging.ColorMatrix(); m.Matrix33 = saydam; ia.SetColorMatrix(m);
                        g.InterpolationMode = InterpolationMode.HighQualityBicubic; g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                        g.DrawImage(kaynak, new Rectangle(0, 0, px, px), 0, 0, kaynak.Width, kaynak.Height, GraphicsUnit.Pixel, ia);
                    }
            return simgeler[k] = b;
        }

        public const TextFormatFlags Tek = TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPadding;
        public static int En(string s, Font f) { return TextRenderer.MeasureText(s, f, new Size(int.MaxValue, int.MaxValue), TextFormatFlags.NoPrefix | TextFormatFlags.SingleLine | TextFormatFlags.NoPadding).Width + 2; }
        public static void Yaz(Graphics g, string s, Font f, Rectangle r, Color c, TextFormatFlags ek = TextFormatFlags.VerticalCenter)
        {
            if (r.Width > 0 && r.Height > 0) TextRenderer.DrawText(g, s, f, r, c, Tek | ek);
        }

        [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int a, ref int v, int n);
        [DllImport("uxtheme.dll", CharSet = CharSet.Unicode)] static extern int SetWindowTheme(IntPtr h, string a, string b);
        public static void KoyuBaslik(IntPtr h) { try { int v = 1; DwmSetWindowAttribute(h, 20, ref v, 4); } catch { } }
        public static void KoyuKaydirma(Control c) { try { SetWindowTheme(c.Handle, "DarkMode_Explorer", null); } catch { } }
    }

    sealed class KoyuRenk : ProfessionalColorTable
    {
        public KoyuRenk() { UseSystemColors = false; }
        public override Color ToolStripDropDownBackground => Tema.Yuzey;
        public override Color ImageMarginGradientBegin => Tema.Yuzey;
        public override Color ImageMarginGradientMiddle => Tema.Yuzey;
        public override Color ImageMarginGradientEnd => Tema.Yuzey;
        public override Color MenuBorder => Tema.Cerceve;
        public override Color MenuItemBorder => Tema.Baslik;
        public override Color MenuItemSelected => Tema.Baslik;
        public override Color SeparatorDark => Tema.Iz;
        public override Color SeparatorLight => Tema.Yuzey;
    }

    sealed class KoyuCizer : ToolStripProfessionalRenderer
    {
        public KoyuCizer() : base(new KoyuRenk()) { RoundedEdges = false; }
        protected override void OnRenderItemText(ToolStripItemTextRenderEventArgs e)
        {
            e.TextColor = e.Item.Enabled ? Tema.Yazi : Tema.Alt;
            base.OnRenderItemText(e);
        }
        protected override void OnRenderToolStripBackground(ToolStripRenderEventArgs e)
        {
            base.OnRenderToolStripBackground(e);
            using (var y = new SolidBrush(Tema.Yuzey)) e.Graphics.FillRectangle(y, e.AffectedBounds);
        }
        protected override void OnRenderImageMargin(ToolStripRenderEventArgs e)
        {
            var i = e.ToolStrip.Items; if (i.Count == 0 || !(i[0] is ToolStripLabel)) return;
            using (var b = new SolidBrush(Tema.Baslik)) e.Graphics.FillRectangle(b, 1, 1, e.ToolStrip.Width - 2, i[0].Bounds.Bottom);
        }
    }

    sealed class Oge
    {
        public string Simge, Ad; public Action Is;
        public Oge(string s, string a, Action i) { Simge = s; Ad = a; Is = i; }
    }

    static class Menuler
    {
        public static ContextMenuStrip Son;
        /// Başlıklı, renkli simgeli menü (telefondaki showIconMenu).
        public static void Goster(Control sahip, Point ekran, string baslik, IEnumerable<Oge> ogeler)
        {
            var m = new ContextMenuStrip
            {
                Renderer = new KoyuCizer(), Font = Tema.F(14), ImageScalingSize = new Size(Tema.D(24), Tema.D(24)),
                BackColor = Tema.Yuzey, ForeColor = Tema.Yazi, ShowCheckMargin = false
            };
            if (baslik != null)
            {
                string kisa = baslik.Length > 38 ? baslik.Substring(0, 24) + "…" + baslik.Substring(baslik.Length - 12) : baslik;
                m.Items.Add(new ToolStripLabel(kisa.Replace("&", "&&")) { Font = Tema.F(14, true), ForeColor = Tema.Yazi, Padding = new Padding(Tema.D(6)), TextAlign = ContentAlignment.MiddleLeft });
            }
            foreach (var o in ogeler)
            {
                var is_ = o.Is;
                var i = new ToolStripMenuItem(o.Ad.Replace("&", "&&"), o.Simge == null ? null : Tema.Simge(o.Simge, 24))
                { Padding = new Padding(0, Tema.D(3), Tema.D(10), Tema.D(3)), ForeColor = Tema.Yazi };
                i.Click += (s, e) => sahip.BeginInvoke(is_);
                m.Items.Add(i);
            }
            var eski = Son; Son = m; if (eski != null) eski.Dispose();
            m.Show(ekran);
        }
    }
}
