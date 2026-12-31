using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Threading;
using System.Windows.Forms;

namespace Gravity
{
    /// Ağaç görünümlü bir dosya paneli. Yalnız görünen satırları çizer.
    sealed class Panel : Control
    {
        public readonly int No; public readonly List<Dugum> Kok = new List<Dugum>();
        public List<Dugum> Satir = new List<Dugum>();
        public readonly HashSet<Dugum> Isaretli = new HashSet<Dugum>();
        public Dugum Secili; public bool Etkin;
        public event Action Etkinlesti, Degisti;
        public event Action<Dugum> DosyaAc; public event Action<Dugum, Point> MenuIste;
        int kay, uzeri = -1, aralikBas = -1; bool cubukTut; int cubukFark;
        static readonly Dictionary<string, Bitmap> kucuk = new Dictionary<string, Bitmap>();
        static readonly object kilit = new object();
        static readonly LinkedList<Action> arka = new LinkedList<Action>();

        static Panel()
        {
            var t = new Thread(() =>
            {
                for (; ; )
                {
                    Action a;
                    lock (arka) { while (arka.Count == 0) Monitor.Wait(arka); a = arka.Last.Value; arka.RemoveLast(); }
                    try { a(); } catch (Exception) { }
                }
            }) { IsBackground = true, Priority = ThreadPriority.BelowNormal };
            t.SetApartmentState(ApartmentState.STA); t.Start();
        }
        static void Arka(Action a) { lock (arka) { arka.AddLast(a); while (arka.Count > 400) arka.RemoveFirst(); Monitor.Pulse(arka); } }

        public Panel(int no)
        {
            No = no; SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.Selectable | ControlStyles.ResizeRedraw, true);
            BackColor = Tema.Bg; TabStop = true;
        }

        int H => Tema.D(Ayar.Al("satir", "1") == "0" ? 34 : Ayar.Al("satir", "1") == "2" ? 48 : 40);
        int CubukG => Tema.D(10);
        int EnCok => Math.Max(0, Satir.Count * H - Height);
        void Post(Action a) { try { if (IsHandleCreated && !IsDisposed) BeginInvoke(a); } catch (InvalidOperationException) { } }

        // ---------------------------------------------------------------- ağaç

        public void KokAyarla(List<Dugum> yeni)
        {
            var eski = Kok.ToDictionary(x => x.Anahtar); Kok.Clear();
            foreach (var n in yeni)
            {
                Dugum o;
                if (eski.TryGetValue(n.Anahtar, out o)) { o.Ad = n.Ad; o.AltYazi = n.AltYazi; o.Sag1 = n.Sag1; o.Sag2 = n.Sag2; o.Doluluk = n.Doluluk; o.Simge = n.Simge; Kok.Add(o); }
                else Kok.Add(n);
            }
            Kur();
        }

        /// Görünen satırları yeniden dizer; artık görünmeyen işaretleri düşürür (görünmeyen dosya silinmesin).
        public void Kur()
        {
            var l = new List<Dugum>(); Action<List<Dugum>, Dugum, int> y = null;
            y = (c, u, d) => { foreach (var n in c) { n.Ust = u; n.Derinlik = d; l.Add(n); if (n.Acik) y(n.Cocuk, n, d + 1); } };
            y(Kok, null, 0); Satir = l;
            var var_ = new HashSet<Dugum>(l); Isaretli.RemoveWhere(x => !var_.Contains(x));
            while (Secili != null && !var_.Contains(Secili)) Secili = Secili.Ust;
            aralikBas = -1; kay = Math.Min(kay, EnCok); Invalidate(); if (Degisti != null) Degisti();
        }

        static List<Dugum> Getir(Dugum n)
        {
            if (n.KlasorMu)
            {
                var l = Listele.Oku(n.Yol, Ayar.Acik("gizli", false)); Sirala(l); return l;
            }
            switch (n.Anahtar)
            {
                case "sik": return Listele.Yollar(Ayar.Liste("sik", AnaForm.VarsayilanSik()));
                case "son": return Listele.SonDosyalar();
                case "cop": return Listele.Cop();
                default: return n.Cocuk.Where(x => x.Yol != null && (File.Exists(x.Yol) || Directory.Exists(x.Yol))).ToList();
            }
        }
        static void Sirala(List<Dugum> l) { Listele.Sirala(l, Ayar.Al("sira", "ad"), Ayar.Acik("ters", false), Ayar.Acik("klasorOnce", true)); }

        public void Yukle(Dugum n, Action bitti = null)
        {
            int g = ++n.Nesil; n.Yukleniyor = true;
            if (n.Cocuk.Count == 0) { n.Cocuk.Add(new Dugum { Tur = Tur.Bilgi, Ad = "Yükleniyor…" }); Kur(); }
            var t = new Thread(() =>
            {
                List<Dugum> l = null; string h = null;
                try { l = Getir(n); }
                catch (UnauthorizedAccessException) { h = "Bu klasörü açma izni yok"; }
                catch (DirectoryNotFoundException) { h = "Klasör artık yok"; }
                catch (Exception e) { h = e.Message; }
                Post(() =>
                {
                    if (g != n.Nesil) return; n.Yukleniyor = false;
                    if (h != null) { n.Cocuk = new List<Dugum> { new Dugum { Tur = Tur.Bilgi, Ad = h, Simge = "warning" } }; Kur(); if (bitti != null) bitti(); return; }
                    // Açık alt klasörler, işaretler ve seçim korunur
                    var eski = new Dictionary<string, Dugum>(StringComparer.OrdinalIgnoreCase);
                    foreach (var x in n.Cocuk) if (x.Yol != null) eski[x.Yol] = x;
                    var acik = new List<Dugum>();
                    for (int i = 0; i < l.Count; i++)
                    {
                        Dugum o, y = l[i];
                        if (!eski.TryGetValue(y.Yol, out o) || o.Tur != y.Tur) continue;
                        if (o.Tarih != y.Tarih) { o.KlasorSay = -1; o.SayimIstendi = false; }
                        o.Ad = y.Ad; o.Boyut = y.Boyut; o.Tarih = y.Tarih; o.Sag1 = y.Sag1; o.Sag2 = y.Sag2; o.AltYazi = y.AltYazi; o.Simge = y.Simge; l[i] = o;
                        if (o.Acik) acik.Add(o);
                    }
                    if (n.KlasorMu) { n.KlasorSay = l.Count(x => x.KlasorMu); n.DosyaSay = l.Count - n.KlasorSay; }
                    if (l.Count == 0) l.Add(new Dugum { Tur = Tur.Bilgi, Ad = "Boş" });
                    n.Cocuk = l; Kur(); foreach (var o in acik) Yukle(o); if (bitti != null) bitti();
                });
            }) { IsBackground = true };
            t.SetApartmentState(ApartmentState.STA); t.Start();
        }

        public void Ac(Dugum n, Action bitti = null) { if (!n.Acilir) return; n.Acik = true; Yukle(n, bitti); }
        public void Kapat(Dugum n) { n.Acik = false; n.Nesil++; n.Yukleniyor = false; if (n.Tur != Tur.Grup || !n.Anahtar.StartsWith("ara:")) n.Cocuk = new List<Dugum>(); Kur(); }
        public void Yenile() { foreach (var n in Satir.Where(x => x.Acik && !x.Yukleniyor && (x.Ust == null || !x.Ust.Acik || x.Ust.Tur != Tur.Klasor && x.Ust.Tur != Tur.Disk)).ToList()) Yukle(n); }

        /// Diskten başlayarak klasörleri tek tek açıp yolu gösterir.
        public void Goster(string yol, bool ac = false)
        {
            var d = Kok.FirstOrDefault(x => x.Tur == Tur.Disk && yol.StartsWith(x.Yol, StringComparison.OrdinalIgnoreCase)); if (d == null) return;
            var p = new Queue<string>(yol.Substring(d.Yol.Length).Split(new[] { '\\' }, StringSplitOptions.RemoveEmptyEntries));
            Action<Dugum> git = null;
            git = n =>
            {
                Secili = n;
                if (p.Count == 0) { Gorunur(n, true); if (ac && n.Acilir && !n.Acik) Ac(n); if (Degisti != null) Degisti(); Invalidate(); return; }
                Action sonra = () => { string ad = p.Dequeue(); var c = n.Cocuk.FirstOrDefault(x => string.Equals(x.Ad, ad, StringComparison.OrdinalIgnoreCase)); if (c != null) git(c); else Gorunur(n, true); };
                if (n.Acik && !n.Yukleniyor && n.Cocuk.Any(x => x.Yol != null && string.Equals(x.Ad, p.Peek(), StringComparison.OrdinalIgnoreCase))) sonra(); else Ac(n, sonra);
            };
            git(d);
        }

        public void BasaDon() { kay = 0; Invalidate(); }
        void Gorunur(Dugum n, bool uste = false)
        {
            int i = Satir.IndexOf(n); if (i < 0) return; int y = i * H;
            if (uste && n.Acilir) kay = y - H; else if (y < kay) kay = y; else if (y + H > kay + Height) kay = y + H - Height;
            kay = Math.Max(0, Math.Min(EnCok, kay)); Invalidate();
        }

        /// İşaretli öğeler; işaret yoksa seçili satır.
        public List<Dugum> Hedefler()
        {
            if (Isaretli.Count > 0) return Satir.Where(Isaretli.Contains).ToList();
            return Secili != null && (Secili.DosyaMi || Secili.Tur == Tur.Cop) ? new List<Dugum> { Secili } : new List<Dugum>();
        }
        /// Panelde açık duran klasör: seçili klasör ya da seçili dosyanın klasörü.
        public string AcikKlasor()
        {
            for (var n = Secili; n != null; n = n.Ust)
            {
                if (n.KlasorMu) return n.Yol;
                if (n.Tur == Tur.Dosya && (n.Ust == null || !n.Ust.KlasorMu)) return Path.GetDirectoryName(n.Yol);
            }
            return null;
        }
        public void TumunuSec()
        {
            var u = Secili != null && Secili.Acik ? Secili : Secili == null ? null : Secili.Ust; if (u == null) return;
            foreach (var n in u.Cocuk) if (n.DosyaMi || n.Tur == Tur.Cop) Isaretli.Add(n);
            Invalidate(); if (Degisti != null) Degisti();
        }
        public void IsaretKaldir() { Isaretli.Clear(); Invalidate(); if (Degisti != null) Degisti(); }
        void Isaretle(Dugum n) { if (!n.DosyaMi && n.Tur != Tur.Cop) return; if (!Isaretli.Remove(n)) Isaretli.Add(n); }
        public void Uste()
        {
            if (Secili == null) return;
            if (Secili.Acik) Kapat(Secili); else if (Secili.Ust != null) { Secili = Secili.Ust; Gorunur(Secili); }
            Invalidate(); if (Degisti != null) Degisti();
        }

        // ---------------------------------------------------------------- çizim

        int X(int derinlik) { return Tema.D(4) + derinlik * Tema.D(16); }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; int h = H, w = Width - (EnCok > 0 ? CubukG : 0); g.Clear(Tema.Bg);
            using (var cizgi = new Pen(Tema.Cizgi)) using (var vurgu = new Pen(Etkin ? Tema.Vurgu : Color.FromArgb(0xA0, 0x58, 0x08), Tema.D(2))) using (var kil = new Pen(Tema.Kilavuz, Math.Max(1, Tema.Olcek)))
                for (int i = kay / h; i < Satir.Count && i * h - kay < Height; i++)
                {
                    var n = Satir[i]; int y = i * h - kay; bool is_ = Isaretli.Contains(n), ic = Secili != null && n.Icinde(Secili);
                    Color bg = is_ ? Tema.Secili : i == uzeri ? Tema.Uzeri : n.Derinlik == 0 ? Tema.KokSatir : Tema.Bg;
                    using (var b = new SolidBrush(bg)) g.FillRectangle(b, 0, y, w, h);
                    g.DrawLine(cizgi, 0, y + h - 1, w, y + h - 1);
                    int x = X(n.Derinlik), ok = Tema.D(20), orta = y + h / 2;
                    if (ic && n != Secili && Ayar.Acik("kilavuz", true))
                        for (var a = n; a != Secili && a.Ust != null; a = a.Ust)
                        {
                            int gx = X(a.Derinlik - 1) + ok / 2; bool son = a.Ust.Cocuk[a.Ust.Cocuk.Count - 1] == a;
                            if (a == n) { g.DrawLine(kil, gx, y, gx, son ? orta : y + h); g.DrawLine(kil, gx, orta, x + (n.Acilir ? Tema.D(4) : ok), orta); }
                            else if (!son) g.DrawLine(kil, gx, y, gx, y + h);
                        }
                    if (n.Acilir) g.DrawImageUnscaled(Tema.Simge("tree_closed", 18, 1, n.Acik ? 90 : 0), x + Tema.D(1), orta - Tema.D(9));
                    x += ok;
                    Bitmap kr = Resim(n); int sb = Tema.D(28);
                    if (kr != null) { float o = Math.Min((float)sb / kr.Width, (float)sb / kr.Height); int kw = (int)(kr.Width * o), kh = (int)(kr.Height * o); g.DrawImage(kr, x + (sb - kw) / 2, orta - kh / 2, kw, kh); }
                    else if (n.Simge != null) g.DrawImageUnscaled(Tema.Simge(n.Simge, 28), x, orta - sb / 2);
                    x += (n.Tur == Tur.Bilgi && n.Simge == null ? 0 : sb) + Tema.D(9);

                    int sag = w - Tema.D(8);
                    if (n.DosyaMi || n.Tur == Tur.Cop) { g.DrawImageUnscaled(Tema.Simge("check", 18, is_ ? 1f : .4f), w - Tema.D(26), orta - Tema.D(9)); sag = w - Tema.D(34); }
                    if (n.Sag1 != null || n.Sag2 != null)
                    {
                        int rg = Tema.D(n.Tur == Tur.Disk ? 96 : 76); var f = Tema.F(12);
                        if (sag - rg - x > Tema.D(70))
                        {
                            int yh = Tema.D(15), uy = orta - (n.Doluluk >= 0 ? Tema.D(17) : yh);
                            Tema.Yaz(g, n.Sag1 ?? "", f, new Rectangle(sag - rg, uy, rg, yh), Tema.Alt, TextFormatFlags.Right);
                            Tema.Yaz(g, n.Sag2 ?? "", f, new Rectangle(sag - rg, uy + yh, rg, yh), n.Tur == Tur.Disk ? Tema.Yazi : Tema.Alt, TextFormatFlags.Right);
                            if (n.Doluluk >= 0)
                            {
                                var r = new Rectangle(sag - Tema.D(90), uy + yh * 2 + Tema.D(1), Tema.D(90), Tema.D(3));
                                using (var b = new SolidBrush(Tema.Iz)) g.FillRectangle(b, r);
                                r.Width = (int)(r.Width * Math.Min(1f, n.Doluluk)); using (var b = new SolidBrush(Tema.Vurgu)) g.FillRectangle(b, r);
                            }
                            sag -= rg + Tema.D(6);
                        }
                    }
                    bool say = n.Tur == Tur.Klasor && n.KlasorSay >= 0; string alt = say ? null : n.AltYazi; bool iki = say || !string.IsNullOrEmpty(alt);
                    var af = Tema.F(14, n.Tur != Tur.Dosya && n.Tur != Tur.Bilgi && n.Tur != Tur.Cop); int ah = Tema.D(19);
                    Tema.Yaz(g, n.Ad ?? "", af, new Rectangle(x, iki ? orta - ah + Tema.D(1) : orta - ah / 2, sag - x, ah), n.Tur == Tur.Bilgi ? Tema.Alt : Tema.Yazi);
                    if (say)
                    {
                        int sy = orta + Tema.D(2), sx = x; var f = Tema.F(12);
                        g.DrawImageUnscaled(Tema.Simge("meta_folder", 12), sx, sy + Tema.D(2)); Tema.Yaz(g, n.KlasorSay.ToString(), f, new Rectangle(sx + Tema.D(16), sy, Tema.D(34), Tema.D(16)), Tema.Alt);
                        sx += Tema.D(50); g.DrawImageUnscaled(Tema.Simge("meta_file", 12), sx, sy + Tema.D(2)); Tema.Yaz(g, n.DosyaSay.ToString(), f, new Rectangle(sx + Tema.D(16), sy, Tema.D(50), Tema.D(16)), Tema.Alt);
                    }
                    else if (iki) Tema.Yaz(g, alt, Tema.F(12), new Rectangle(x, orta + Tema.D(2), sag - x, Tema.D(16)), Tema.Alt);
                    if (n.Tur == Tur.Klasor && n.KlasorSay < 0 && !n.SayimIstendi) SayimIste(n);

                    if (ic)
                    {
                        int k = Tema.D(1); g.DrawLine(vurgu, k, y, k, y + h); g.DrawLine(vurgu, w - k, y, w - k, y + h);
                        if (n == Secili) g.DrawLine(vurgu, 0, y + k, w, y + k);
                        if (i + 1 >= Satir.Count || !Satir[i + 1].Icinde(Secili)) g.DrawLine(vurgu, 0, y + h - k, w, y + h - k);
                    }
                }
            if (EnCok > 0) using (var b = new SolidBrush(cubukTut ? Tema.Cerceve : Tema.Iz)) { var r = Tutamak(); r.Inflate(-Tema.D(2), 0); g.FillRectangle(b, r); }
        }

        Rectangle Tutamak()
        {
            int top = Satir.Count * H, b = Math.Max(Tema.D(30), (int)((long)Height * Height / Math.Max(1, top)));
            return new Rectangle(Width - CubukG, (int)((long)(Height - b) * kay / Math.Max(1, EnCok)), CubukG, b);
        }

        void SayimIste(Dugum n)
        {
            n.SayimIstendi = true; string y = n.Yol; bool giz = Ayar.Acik("gizli", false);
            Arka(() =>
            {
                int k = 0, d = 0;
                foreach (var i in new DirectoryInfo(y).EnumerateFileSystemInfos()) if (giz || !Listele.Gizli(i.Attributes)) { if ((i.Attributes & FileAttributes.Directory) != 0) k++; else d++; }
                Post(() => { if (n.KlasorSay < 0) { n.KlasorSay = k; n.DosyaSay = d; Invalidate(); } });
            });
        }

        Bitmap Resim(Dugum n)
        {
            if (n.Tur != Tur.Dosya || (n.Simge != "file_image" && n.Simge != "file_video") || !Ayar.Acik("kucukResim", true)) return null;
            string k = n.Yol + "|" + n.Tarih.Ticks; Bitmap b;
            lock (kilit) { if (kucuk.TryGetValue(k, out b)) return b; if (kucuk.Count > 600) kucuk.Clear(); kucuk[k] = null; }
            string y = n.Yol; int boy = Tema.D(32);
            Arka(() => { var r = Kucuk.Al(y, boy); if (r == null) return; lock (kilit) kucuk[k] = r; Post(Invalidate); });
            return null;
        }

        // ---------------------------------------------------------------- fare ve klavye

        protected override void OnGotFocus(EventArgs e) { base.OnGotFocus(e); if (Etkinlesti != null) Etkinlesti(); }
        Dugum Bul(int y, out int i) { i = (y + kay) / H; return y >= 0 && i < Satir.Count ? Satir[i] : null; }

        protected override void OnMouseDown(MouseEventArgs e)
        {
            base.OnMouseDown(e); Focus(); if (Etkinlesti != null) Etkinlesti();
            if (EnCok > 0 && e.X >= Width - CubukG && e.Button == MouseButtons.Left)
            {
                var r = Tutamak(); cubukTut = true; cubukFark = r.Contains(e.Location) ? e.Y - r.Y : r.Height / 2; Surukle(e.Y); return;
            }
            int i; var n = Bul(e.Y, out i); if (n == null) return;
            if (e.Button == MouseButtons.Right)
            {
                if (!Isaretli.Contains(n)) Isaretli.Clear();
                if (n.Tur == Tur.Bilgi) n = n.Ust; Secili = n; Invalidate(); Degisti(); MenuIste(n, PointToScreen(e.Location)); return;
            }
            if (e.Button != MouseButtons.Left || n.Tur == Tur.Bilgi) return;
            int w = Width - (EnCok > 0 ? CubukG : 0), ox = X(n.Derinlik); bool tik = e.X >= w - Tema.D(32) && (n.DosyaMi || n.Tur == Tur.Cop);
            if ((ModifierKeys & Keys.Shift) != 0 && aralikBas >= 0) { for (int k = Math.Min(i, aralikBas); k <= Math.Max(i, aralikBas); k++) if (Satir[k].Ust == n.Ust && (Satir[k].DosyaMi || Satir[k].Tur == Tur.Cop)) Isaretli.Add(Satir[k]); }
            else if (tik || (ModifierKeys & Keys.Control) != 0) { Isaretle(n); aralikBas = i; }
            else if (n.Acilir && e.X >= ox - Tema.D(2) && e.X < ox + Tema.D(20)) { Secili = n; if (n.Acik) Kapat(n); else Ac(n); }
            else if (e.Clicks >= 2) { if (n.Tur == Tur.Dosya) DosyaAc(n); }
            else
            {
                bool ayni = Secili == n; Secili = n; aralikBas = i;
                if (n.Acilir) { if (!n.Acik) { Ac(n); } else if (ayni) Kapat(n); aralikBas = Satir.IndexOf(n); }
            }
            Invalidate(); Degisti();
        }
        void Surukle(int y) { var r = Tutamak(); kay = (int)Math.Max(0, Math.Min(EnCok, (long)(y - cubukFark) * EnCok / Math.Max(1, Height - r.Height))); Invalidate(); }
        protected override void OnMouseMove(MouseEventArgs e) { base.OnMouseMove(e); if (cubukTut) { Surukle(e.Y); return; } int i; if (Bul(e.Y, out i) == null || EnCok > 0 && e.X >= Width - CubukG) i = -1; if (i != uzeri) { uzeri = i; Invalidate(); } }
        protected override void OnMouseUp(MouseEventArgs e) { base.OnMouseUp(e); if (cubukTut) { cubukTut = false; Invalidate(); } }
        protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); uzeri = -1; Invalidate(); }
        protected override void OnMouseWheel(MouseEventArgs e) { base.OnMouseWheel(e); kay = Math.Max(0, Math.Min(EnCok, kay - e.Delta * H * 3 / 120)); Invalidate(); }
        protected override void OnResize(EventArgs e) { base.OnResize(e); kay = Math.Max(0, Math.Min(kay, EnCok)); }

        protected override bool IsInputKey(Keys k) { switch (k & Keys.KeyCode) { case Keys.Up: case Keys.Down: case Keys.Left: case Keys.Right: case Keys.Enter: return true; } return base.IsInputKey(k); }
        protected override void OnKeyDown(KeyEventArgs e)
        {
            base.OnKeyDown(e); if (e.Handled || e.Control || e.Alt) return;
            int i = Secili == null ? -1 : Satir.IndexOf(Secili), s = Math.Max(1, Height / H - 1), yeni = -1; var n = Secili; e.Handled = true;
            switch (e.KeyCode)
            {
                case Keys.Down: yeni = i + 1; break;
                case Keys.Up: yeni = i - 1; break;
                case Keys.PageDown: yeni = i + s; break;
                case Keys.PageUp: yeni = i - s; break;
                case Keys.Home: yeni = 0; break;
                case Keys.End: yeni = Satir.Count - 1; break;
                case Keys.Right: if (n != null && n.Acilir && !n.Acik) Ac(n); else yeni = i + 1; break;
                case Keys.Left: case Keys.Back: Uste(); return;
                case Keys.Enter: if (n == null) return; if (n.Tur == Tur.Dosya) DosyaAc(n); else if (n.Acilir) { if (n.Acik) Kapat(n); else Ac(n); } break;
                case Keys.Space: case Keys.Insert: if (n != null) Isaretle(n); yeni = i + 1; break;
                case Keys.Escape: IsaretKaldir(); return;
                case Keys.Apps: if (n != null) MenuIste(n, PointToScreen(new Point(X(n.Derinlik) + Tema.D(40), i * H - kay + H))); return;
                default: e.Handled = false; return;
            }
            if (yeni != -1 || e.KeyCode == Keys.Up || e.KeyCode == Keys.PageUp) if (Satir.Count > 0) { yeni = Math.Max(0, Math.Min(Satir.Count - 1, yeni)); Secili = Satir[yeni]; aralikBas = yeni; Gorunur(Secili); }
            Invalidate(); Degisti();
        }
    }

    /// Ortadaki araç şeridi.
    sealed class Serit : Control
    {
        public List<Oge> Ogeler = new List<Oge>(); int kay, uzeri = -1; bool basili;
        public Serit() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); SetStyle(ControlStyles.Selectable, false); BackColor = Tema.Cubuk; }
        int H { get { if (!Ayar.Acik("seritYazi", true)) return Tema.D(44); int s = Ogeler.Count == 0 ? 0 : Height / Ogeler.Count; return Math.Max(Tema.D(50), Math.Min(Tema.D(64), s)); } }
        int EnCok => Math.Max(0, Ogeler.Count * H - Height);
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; int h = H; bool yazi = Ayar.Acik("seritYazi", true); kay = Math.Min(kay, EnCok);
            using (var p = new Pen(Tema.Cizgi)) using (var b = new SolidBrush(basili ? Tema.Iz : Color.FromArgb(0x33, 0x33, 0x33)))
                for (int i = 0; i < Ogeler.Count; i++)
                {
                    int y = i * h - kay; if (y > Height || y + h < 0) continue; var o = Ogeler[i];
                    if (i == uzeri) g.FillRectangle(b, 0, y, Width, h);
                    int s = Tema.D(26); g.DrawImageUnscaled(Tema.Simge(o.Simge, 26), (Width - s) / 2, yazi ? y + Tema.D(4) : y + (h - s) / 2);
                    if (yazi) TextRenderer.DrawText(g, o.Ad, Tema.F(11), new Rectangle(1, y + Tema.D(31), Width - 2, h - Tema.D(31)), Tema.Yazi, TextFormatFlags.HorizontalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.NoPadding | TextFormatFlags.SingleLine | TextFormatFlags.EndEllipsis);
                    g.DrawLine(p, 0, y + h - 1, Width, y + h - 1);
                }
        }
        void Uz(int y) { int i = (y + kay) / H; if (i >= Ogeler.Count) i = -1; if (i != uzeri) { uzeri = i; Invalidate(); } }
        protected override void OnMouseMove(MouseEventArgs e) { Uz(e.Y); }
        protected override void OnMouseLeave(EventArgs e) { uzeri = -1; basili = false; Invalidate(); }
        protected override void OnMouseDown(MouseEventArgs e) { Uz(e.Y); basili = e.Button == MouseButtons.Left; Invalidate(); }
        protected override void OnMouseUp(MouseEventArgs e) { bool b = basili; basili = false; Invalidate(); Uz(e.Y); if (b && uzeri >= 0 && ClientRectangle.Contains(e.Location)) BeginInvoke(Ogeler[uzeri].Is); }
        protected override void OnMouseWheel(MouseEventArgs e) { kay = Math.Max(0, Math.Min(EnCok, kay - e.Delta / 2)); Uz(e.Y); Invalidate(); }
    }

    /// Alt bilgi çubuğu: yazı, ilerleme ve İptal.
    sealed class Durum : Control
    {
        string yazi = ""; float ilerle = -1; public Action Iptal;
        public const string Ipucu = "F2 Ad değiştir    F5 Kopyala    F6 Taşı    Del Sil";
        public Durum() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); SetStyle(ControlStyles.Selectable, false); }
        public void Yaz(string s) { yazi = s; Invalidate(); }
        public void Ilerle(float f) { ilerle = f; Invalidate(); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; g.Clear(Tema.Cubuk); int b = Tema.D(12), ig = ilerle >= 0 ? Tema.D(70) : TextRenderer.MeasureText(Ipucu, Tema.F(12)).Width;
            if (ilerle < 0 && Width < ig * 2) ig = 0;
            Tema.Yaz(g, yazi, Tema.F(13), new Rectangle(b, 0, Width - ig - b * 3, Height), Tema.Yazi);
            if (ig > 0) Tema.Yaz(g, ilerle >= 0 ? "İptal" : Ipucu, ilerle >= 0 ? Tema.F(14) : Tema.F(12), new Rectangle(Width - ig - b, 0, ig, Height), ilerle >= 0 ? Color.FromArgb(0xFF, 0x7A, 0x7A) : Tema.Alt, TextFormatFlags.Right | TextFormatFlags.VerticalCenter);
            if (ilerle >= 0) using (var f = new SolidBrush(Tema.Vurgu)) g.FillRectangle(f, 0, 0, (int)(Width * Math.Min(1, ilerle)), Tema.D(3));
        }
        protected override void OnMouseMove(MouseEventArgs e) { Cursor = ilerle >= 0 && e.X > Width - Tema.D(90) ? Cursors.Hand : Cursors.Default; }
        protected override void OnMouseClick(MouseEventArgs e) { if (ilerle >= 0 && e.X > Width - Tema.D(90) && Iptal != null) Iptal(); }
    }
}
