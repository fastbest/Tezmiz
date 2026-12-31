using System;
using System.Collections.Generic;
using System.Drawing;
using System.Linq;
using System.Windows.Forms;

namespace Gravity
{
    /// Koyu renkli küçük soru pencereleri.
    class Soru : Form
    {
        protected readonly FlowLayoutPanel Ic, Alt;
        public static int G => Tema.D(420);
        public Soru(string baslik)
        {
            AutoScaleMode = AutoScaleMode.None;
            Text = baslik; BackColor = Tema.Yuzey; ForeColor = Tema.Yazi; Font = Tema.F(14); FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = MinimizeBox = ShowInTaskbar = false; ShowIcon = false; StartPosition = FormStartPosition.CenterParent; AutoSize = true; AutoSizeMode = AutoSizeMode.GrowAndShrink;
            var dis = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, Padding = new Padding(Tema.D(16)) };
            Ic = new FlowLayoutPanel { FlowDirection = FlowDirection.TopDown, WrapContents = false, AutoSize = true, AutoSizeMode = AutoSizeMode.GrowAndShrink, Margin = Padding.Empty };
            Alt = new FlowLayoutPanel { FlowDirection = FlowDirection.RightToLeft, WrapContents = false, Width = G, Height = Tema.D(42), Margin = new Padding(0, Tema.D(12), 0, 0) };
            dis.Controls.Add(Ic); dis.Controls.Add(Alt); Controls.Add(dis);
        }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Tema.KoyuBaslik(Handle); }
        public Label Yazi(string s, bool soluk = false) { var l = new Label { Text = s, UseMnemonic = false, AutoSize = true, MaximumSize = new Size(G, Tema.D(360)), ForeColor = soluk ? Tema.Alt : Tema.Yazi, Margin = new Padding(0, 0, 0, Tema.D(8)) }; Ic.Controls.Add(l); return l; }
        public TextBox Kutu(string s, bool salt = false)
        {
            var t = new TextBox { Text = s, Width = G, BackColor = Tema.Alan, ForeColor = Tema.Yazi, BorderStyle = BorderStyle.FixedSingle, ReadOnly = salt, Margin = new Padding(0, 0, 0, Tema.D(8)) }; Ic.Controls.Add(t); return t;
        }
        public CheckBox Onay(string s, bool v) { var c = new CheckBox { Text = s, UseMnemonic = false, Checked = v, AutoSize = true, FlatStyle = FlatStyle.Flat, Margin = new Padding(0, Tema.D(2), 0, Tema.D(2)) }; Ic.Controls.Add(c); return c; }
        public Button Dugme(string s, DialogResult r, bool ana = false)
        {
            var b = new Button { Text = s, DialogResult = r, FlatStyle = FlatStyle.Flat, AutoSize = true, MinimumSize = new Size(Tema.D(92), Tema.D(34)), BackColor = ana ? Tema.Vurgu : Tema.Baslik, ForeColor = ana ? Color.Black : Tema.Yazi };
            b.FlatAppearance.BorderSize = 0; Alt.Controls.Add(b); if (ana) AcceptButton = b; if (r == DialogResult.Cancel) CancelButton = b; return b;
        }
        public void Tamamla(string evet, string hayir = "Vazgeç") { Dugme(evet, DialogResult.OK, true); if (hayir != null) Dugme(hayir, DialogResult.Cancel); }

        /// Büyük ve kopyalanabilir değer (adres, kod).
        public void Deger(string ad, string v) { Yazi(ad, true).Margin = Padding.Empty; var t = Kutu(v, true); t.Font = Tema.F(18, true); t.ForeColor = Tema.Vurgu; t.BorderStyle = BorderStyle.None; t.BackColor = Tema.Yuzey; t.TabStop = false; }

        public static bool Sor(IWin32Window w, string baslik, string yazi, string evet) { using (var s = new Soru(baslik)) { s.Yazi(yazi); s.Tamamla(evet); return s.ShowDialog(w) == DialogResult.OK; } }
        public static void Bilgi(IWin32Window w, string baslik, string yazi) { using (var s = new Soru(baslik)) { s.Yazi(yazi); s.Tamamla("Tamam", null); s.ShowDialog(w); } }
        public static string Gir(IWin32Window w, string baslik, string yazi, string v, int sec = -1, Func<string, string> hata = null)
        {
            using (var s = new Soru(baslik))
            {
                if (yazi != null) s.Yazi(yazi); var t = s.Kutu(v); var h = s.Yazi(""); h.ForeColor = Color.FromArgb(0xFF, 0x7A, 0x7A); s.Tamamla("Tamam");
                s.Shown += (a, b) => { t.Focus(); if (sec > 0) t.Select(0, sec); else t.SelectAll(); };
                s.FormClosing += (a, b) => { if (s.DialogResult != DialogResult.OK) return; string e = hata == null ? null : hata(t.Text.Trim()); if (e != null) { h.Text = e; b.Cancel = true; } };
                return s.ShowDialog(w) == DialogResult.OK ? t.Text.Trim() : null;
            }
        }
        public static bool[] Secenek(IWin32Window w, string baslik, IList<string> ad, IList<bool> v)
        {
            using (var s = new Soru(baslik)) { var c = ad.Select((a, i) => s.Onay(a, v[i])).ToArray(); s.Tamamla("Tamam"); return s.ShowDialog(w) == DialogResult.OK ? c.Select(x => x.Checked).ToArray() : null; }
        }
        public static void HashGoster(IWin32Window w, string ad, string[] h)
        {
            using (var s = new Soru("Hash — " + ad))
            {
                string[] n = { "MD5", "SHA-1", "SHA-256" };
                for (int i = 0; i < 3; i++) { s.Yazi(n[i], true).Margin = Padding.Empty; s.Kutu(h[i], true).Font = Tema.F(12); }
                s.Yazi("Karşılaştırmak için buraya yapıştır:", true).Margin = Padding.Empty; var k = s.Kutu(""); var r = s.Yazi(" ");
                k.TextChanged += (a, b) => { var t = k.Text.Trim().ToLowerInvariant(); int i = Array.IndexOf(h, t); r.Text = t.Length == 0 ? " " : i >= 0 ? "Aynı (" + n[i] + ")" : "Farklı"; r.ForeColor = i >= 0 ? Color.FromArgb(0x66, 0xBB, 0x6A) : Color.FromArgb(0xFF, 0x7A, 0x7A); };
                s.Tamamla("Kapat", null); s.Shown += (a, b) => k.Focus(); s.ShowDialog(w);
            }
        }
    }
}
