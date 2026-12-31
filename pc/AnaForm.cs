using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.ComponentModel;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;

namespace Gravity
{
    sealed class AnaForm : Form
    {
        public const string Surum = "2.2.0";
        public readonly Panel[] P = { new Panel(0), new Panel(1) };
        readonly Serit serit = new Serit(); readonly Durum durum = new Durum(); readonly SolMenu sol = new SolMenu(); int etkin; bool mesgul; CancellationTokenSource iptal;
        DateTime sonYenile = DateTime.UtcNow; readonly System.Windows.Forms.Timer aygit = new System.Windows.Forms.Timer { Interval = 800 };
        Panel A => P[etkin]; Panel B => P[1 - etkin];

        public static string VarsayilanSik() { return string.Join("|", Kabuk.Bilinen); }

        public AnaForm()
        {
            AutoScaleMode = AutoScaleMode.None; Text = "Gravity Manager"; BackColor = Tema.Cubuk; DoubleBuffered = true; ResizeRedraw = true; KeyPreview = true;
            Icon = Icon.ExtractAssociatedIcon(typeof(AnaForm).Assembly.Location); StartPosition = FormStartPosition.CenterScreen; MinimumSize = new Size(Tema.D(640), Tema.D(420));
            var ea = Screen.PrimaryScreen.WorkingArea; Size = new Size(Math.Min(ea.Width, Tema.D(1180)), Math.Min(ea.Height, Tema.D(740))); normalBoy = Size;
            if (Ayar.Acik("buyuk", ea.Width <= 1100)) WindowState = FormWindowState.Maximized;
            foreach (var p in P)
            {
                var q = p; Controls.Add(p);
                p.Etkinlesti += () => Etkinles(q.No); p.Degisti += DurumYaz; p.DosyaAc += Ac; p.MenuIste += OgeMenusu; p.Birakildi += Birakildi;
            }
            Controls.Add(serit); Controls.Add(durum); Controls.Add(sol);
            sol.AgAcik = y => y == SolMenu.WIFI ? wifi != null : ftp != null;
            sol.Git += y => { if (y == SolMenu.WIFI) { WifiAc(); return; } if (y == SolMenu.FTP) { FtpAc(); return; } A.Git(y); A.Focus(); }; sol.MenuIste += SolMenusu; durum.Iptal = () => { if (iptal != null) iptal.Cancel(); };
            aygit.Tick += (s, e) => { aygit.Stop(); SolKur(); foreach (var p in P) if (p.Yer == Panel.PC || p.GercekMi && !Directory.Exists(p.Yer)) p.Git(Panel.PC); };
            SeritKur(); Etkinles(0);
        }

        // ---------------------------------------------------------------- pencere: başlık çubuğu programın içinde

        [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr h, IntPtr a, int x, int y, int cx, int cy, uint f);
        [DllImport("user32.dll")] static extern int GetSystemMetrics(int i);
        [DllImport("user32.dll")] static extern bool IsZoomed(IntPtr h);
        int Ust_ => Tema.D(38);
        int ustUzeri = -1;
        static readonly string[] ustSimge = { "m_search", "m_sort", "m_menu", null, null, null };
        Rectangle UstD(int i) { int g = Tema.D(42); return new Rectangle(ClientSize.Width - g * (6 - i), 0, g, Ust_); }
        int UstBul(Point p) { for (int i = 0; i < 6; i++) if (UstD(i).Contains(p)) return i; return -1; }

        // WinForms küçültme/büyütmeden dönerken boya başlık çubuğu ekler; bizde başlık olmadığı için son normal boy geri verilir
        Size normalBoy; FormWindowState sonDurum = FormWindowState.Normal; bool boyDuzelt;
        protected override void OnSizeChanged(EventArgs e)
        {
            base.OnSizeChanged(e); if (!IsHandleCreated || boyDuzelt) return; var d = WindowState;
            if (d != FormWindowState.Normal) { sonDurum = d; return; }
            if (sonDurum == FormWindowState.Normal) { normalBoy = Size; return; }
            boyDuzelt = true; BeginInvoke(new Action(() => { if (WindowState == FormWindowState.Normal) { if (!normalBoy.IsEmpty) Size = normalBoy; sonDurum = FormWindowState.Normal; } boyDuzelt = false; }));
        }
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Tema.KoyuBaslik(Handle); SetWindowPos(Handle, IntPtr.Zero, 0, 0, 0, 0, 0x37); }
        protected override void WndProc(ref Message m)
        {
            if (m.Msg == 0x83 && m.WParam != IntPtr.Zero)
            {
                int ust = Marshal.ReadInt32(m.LParam, 4); base.WndProc(ref m);
                Marshal.WriteInt32(m.LParam, 4, ust + (IsZoomed(Handle) ? GetSystemMetrics(33) + GetSystemMetrics(92) : 0)); return;
            }
            if (m.Msg == 0x84)
            {
                base.WndProc(ref m); if (m.Result != (IntPtr)1) return;
                var p = PointToClient(new Point((short)((long)m.LParam & 0xFFFF), (short)(((long)m.LParam >> 16) & 0xFFFF)));
                if (WindowState != FormWindowState.Maximized && p.Y < Tema.D(5)) m.Result = (IntPtr)12; else if (p.Y < Ust_ && UstBul(p) < 0) m.Result = (IntPtr)2;
                return;
            }
            if (m.Msg == 0x219) { aygit.Stop(); aygit.Start(); }
            base.WndProc(ref m);
        }
        protected override void OnLayout(LayoutEventArgs e)
        {
            base.OnLayout(e); if (sol == null || ClientSize.Height < Tema.D(120)) return;
            int w = ClientSize.Width, ah = Tema.D(56), dh = Tema.D(26), y = Ust_ + ah, h = ClientSize.Height - y - dh, sg = w < Tema.D(820) ? 0 : Tema.D(w < Tema.D(1100) ? 190 : 226), a = Tema.D(3), pw = (w - sg - a) / 2;
            serit.SetBounds(0, Ust_, w, ah); sol.Visible = sg > 0; sol.SetBounds(0, y, sg, h); P[0].SetBounds(sg, y, pw, h); P[1].SetBounds(sg + pw + a, y, w - sg - pw - a, h); durum.SetBounds(0, y + h, w, dh);
        }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; g.DrawImageUnscaled(Tema.Simge("logo", 24), Tema.D(10), (Ust_ - Tema.D(24)) / 2);
            Tema.Yaz(g, "Gravity Manager", Tema.F(15), new Rectangle(Tema.D(42), 0, UstD(0).X - Tema.D(50), Ust_), Tema.Yazi);
            for (int i = 0; i < 6; i++)
            {
                var r = UstD(i); if (i == ustUzeri) using (var b = new SolidBrush(i == 5 ? Color.FromArgb(0xC6, 0x28, 0x28) : Color.FromArgb(0x33, 0x33, 0x33))) g.FillRectangle(b, r);
                int cx = r.X + r.Width / 2, cy = r.Height / 2, k = Tema.D(5);
                if (ustSimge[i] != null) { g.DrawImageUnscaled(Tema.Simge(ustSimge[i], 22), cx - Tema.D(11), cy - Tema.D(11)); continue; }
                using (var p = new Pen(Tema.Alt, Math.Max(1f, Tema.Olcek)))
                    if (i == 3) g.DrawLine(p, cx - k, cy, cx + k, cy);
                    else if (i == 4) { if (WindowState == FormWindowState.Maximized) { g.DrawRectangle(p, cx - k, cy - k + 2, 2 * k - 2, 2 * k - 2); g.DrawLines(p, new[] { new Point(cx - k + 2, cy - k + 2), new Point(cx - k + 2, cy - k), new Point(cx + k, cy - k), new Point(cx + k, cy + k - 2), new Point(cx + k - 2, cy + k - 2) }); } else g.DrawRectangle(p, cx - k, cy - k, 2 * k, 2 * k); }
                    else { g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias; g.DrawLine(p, cx - k, cy - k, cx + k, cy + k); g.DrawLine(p, cx - k, cy + k, cx + k, cy - k); g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.Default; }
            }
        }
        protected override void OnMouseMove(MouseEventArgs e) { base.OnMouseMove(e); int i = UstBul(e.Location); if (i != ustUzeri) { ustUzeri = i; Invalidate(new Rectangle(0, 0, Width, Ust_)); } }
        protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); ustUzeri = -1; Invalidate(new Rectangle(0, 0, Width, Ust_)); }
        protected override void OnMouseClick(MouseEventArgs e)
        {
            base.OnMouseClick(e); if (e.Button != MouseButtons.Left) return; int i = UstBul(e.Location);
            if (i == 0) Ara(); else if (i == 1) SiralaMenu(PointToScreen(new Point(UstD(1).X, Ust_))); else if (i == 2) AnaMenu(PointToScreen(new Point(UstD(2).X, Ust_)));
            else if (i == 3) WindowState = FormWindowState.Minimized; else if (i == 4) WindowState = WindowState == FormWindowState.Maximized ? FormWindowState.Normal : FormWindowState.Maximized; else if (i == 5) Close();
        }

        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e); SolKur(); bool son = Ayar.Acik("sonKlasor", true);
            for (int i = 0; i < 2; i++) { string y = son ? Ayar.Al("yol" + i) : ""; P[i].Git(y.Length > 3 && !Directory.Exists(y) || y.Length == 0 ? i == 0 ? Panel.PC : Kabuk.Bilinen.FirstOrDefault() ?? Panel.PC : y, null, false); }
            P[0].Focus();
        }
        protected override void OnActivated(EventArgs e) { base.OnActivated(e); if (!mesgul && (DateTime.UtcNow - sonYenile).TotalSeconds > 3) Yenile(); }
        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            base.OnFormClosing(e);
            if (mesgul && e.CloseReason == CloseReason.UserClosing) { e.Cancel = true; durum.Yaz("Bir işlem sürüyor. Önce bitmesini bekle ya da İptal'e bas."); return; }
            if (e.CloseReason == CloseReason.UserClosing && (wifi != null && wifi.Aktif > 0 || ftp != null && ftp.Aktif > 0) && !Soru.Sor(this, "Kapat", "Telefon şu an bağlı. Program kapanırsa paylaşım ve süren aktarım durur.", "Yine de kapat")) { e.Cancel = true; return; }
            WifiKapat(); FtpKapat();
            for (int i = 0; i < 2; i++) { string y = P[i].Yer; Ayar.Yaz("yol" + i, P[i].GercekMi ? y : Panel.PC); }
            if (WindowState != FormWindowState.Minimized) Ayar.Yaz("buyuk", WindowState == FormWindowState.Maximized);
        }

        void SolKur() { sol.Kur(Ayar.Liste("sik", VarsayilanSik())); }
        void Yenile() { sonYenile = DateTime.UtcNow; SolKur(); foreach (var p in P) p.Yenile(); }
        void Degisen(IEnumerable<string> y) { foreach (var x in y) Boyutlar.Bayat(x); }
        void Etkinles(int i) { etkin = i; for (int k = 0; k < 2; k++) if (P[k].Etkin != (k == i)) { P[k].Etkin = k == i; P[k].Invalidate(); } DurumYaz(); }
        void DurumYaz()
        {
            if (sol.Yer != A.Yer) { sol.Yer = A.Yer; sol.Invalidate(); } if (mesgul) return; int n = A.Secim.Count;
            durum.Yaz(A.Oge.Count + " öğe" + (n > 0 ? "   •   " + n + " öğe seçili" : ""));
        }

        // ---------------------------------------------------------------- işlemler

        /// İşi arka planda çalıştırır. is_: sonuç yazısı döndürür (null = sessiz)
        void Calistir(string ad, Func<Action<float>, CancellationToken, string> is_, Action sonra = null, bool cubuk = true)
        {
            if (mesgul) { durum.Yaz("Bir işlem sürüyor, bitmesini bekle."); return; }
            mesgul = true; iptal = new CancellationTokenSource(); var t = iptal.Token; durum.Yaz(ad + "…"); if (cubuk) durum.Ilerle(0);
            int sonYuzde = -1;
            Action<float> il = f => { int y = (int)(f * 200); if (y == Interlocked.Exchange(ref sonYuzde, y)) return; BeginInvoke(new Action(() => { if (mesgul) durum.Ilerle(f); })); };
            var th = new Thread(() =>
            {
                string s = null, h = null;
                try { s = is_(il, t); } catch (OperationCanceledException) { s = "İptal edildi"; } catch (Exception e) { h = e.Message; }
                try
                {
                    BeginInvoke(new Action(() =>
                    {
                        mesgul = false; durum.Ilerle(-1); DurumYaz();
                        if (h != null) Soru.Bilgi(this, ad, "Olmadı: " + h); else { if (s != null) durum.Yaz(s); if (sonra != null) sonra(); }
                        Yenile();
                    }));
                }
                catch (InvalidOperationException) { }
            }) { IsBackground = false };
            th.SetApartmentState(ApartmentState.STA); th.Start();
        }

        List<Dugum> Hedef(bool degistir = false)
        {
            var l = A.Hedefler().Where(x => x.DosyaMi).ToList();
            // hem klasör hem içindeki dosya işaretliyse yalnız klasör yeter
            l = l.Where(x => !l.Any(y => y != x && y.Tur == Tur.Klasor && x.Yol.StartsWith(y.Yol + "\\", StringComparison.OrdinalIgnoreCase))).GroupBy(x => x.Yol, StringComparer.OrdinalIgnoreCase).Select(x => x.First()).ToList();
            if (l.Count == 0) { durum.Yaz("Önce bir dosya ya da klasör seç."); return l; }
            if (degistir) { var k = l.FirstOrDefault(x => Islem.Korunan(x.Yol)); if (k != null) { Soru.Bilgi(this, "Korunan yer", "\"" + k.Baslik + "\" Windows için gerekli. Bilgisayar bozulmasın diye buna izin verilmiyor."); return new List<Dugum>(); } }
            return l;
        }
        static string Ozet(List<Dugum> l) { return l.Count == 1 ? "\"" + l[0].Baslik + "\"" : l.Count + " öğe:\n" + string.Join("\n", l.Take(6).Select(x => "   " + x.Baslik)) + (l.Count > 6 ? "\n   … ve " + (l.Count - 6) + " tane daha" : ""); }
        static string Sonuc(string r, string tamam) { if (r == null) return tamam; if (r == "") return "İptal edildi"; throw new IOException(r); }

        void Kopyala(bool tasi)
        {
            var l = Hedef(tasi); if (l.Count == 0) return; string h = B.AcikKlasor();
            if (h == null) { Soru.Bilgi(this, tasi ? "Taşı" : "Kopyala", "Önce diğer panelde hedef klasörü seç."); return; }
            string e = Islem.Denetle(l.Select(x => x.Yol), h, tasi); if (e != null) { Soru.Bilgi(this, tasi ? "Taşı" : "Kopyala", e); return; }
            if (!Soru.Sor(this, tasi ? "Taşı" : "Kopyala", Ozet(l) + "\n\nHedef:  " + h, tasi ? "Taşı" : "Kopyala")) return;
            var y = l.Select(x => x.Yol).ToList(); var w = Handle;
            Calistir(tasi ? "Taşınıyor" : "Kopyalanıyor", (i, t) => Sonuc(tasi ? Islem.Tasi(w, y, h) : Islem.Kopyala(w, y, h), y.Count + (tasi ? " öğe taşındı" : " öğe kopyalandı")), () => Degisen(y.Concat(new[] { h })), false);
        }
        void Sil()
        {
            var c = A.Hedefler(); if (c.Count > 0 && c.All(x => x.Tur == Tur.Cop)) { durum.Yaz("Bu öğe zaten çöp kutusunda. Sağ tıkla geri yükleyebilirsin."); return; }
            var l = Hedef(true); if (l.Count == 0 || !Soru.Sor(this, "Sil", Ozet(l) + "\n\nÇöp kutusuna gönderilecek.", "Sil")) return;
            var y = l.Select(x => x.Yol).ToList(); var w = Handle; Calistir("Siliniyor", (i, t) => Sonuc(Islem.Sil(w, y), y.Count + " öğe silindi"), () => Degisen(y), false);
        }
        void Yeni()
        {
            string k = A.AcikKlasor(); if (k == null) { durum.Yaz("Önce bir klasör seç."); return; }
            var p = A; string ad = Soru.Gir(this, "Yeni klasör", "Yer:  " + k, "Yeni klasör", -1, s => Islem.AdHatasi(s) ?? (Directory.Exists(Path.Combine(k, s)) || File.Exists(Path.Combine(k, s)) ? "Bu ad zaten var." : null));
            if (ad == null) return;
            try { Directory.CreateDirectory(Path.Combine(k, ad)); p.Git(k, Path.Combine(k, ad)); P[1 - p.No].Yenile(); durum.Yaz("Klasör oluşturuldu: " + ad); }
            catch (Exception e) when (e is IOException || e is UnauthorizedAccessException) { Soru.Bilgi(this, "Yeni klasör", "Oluşturulamadı: " + e.Message); }
        }
        void AdDegistir()
        {
            var l = Hedef(true); if (l.Count == 0) return;
            if (l.Count == 1)
            {
                var n = l[0]; string e = null; int sec = n.Tur == Tur.Dosya ? Path.GetFileNameWithoutExtension(n.Ad).Length : -1;
                string ad = Soru.Gir(this, "Yeniden adlandır", null, n.Ad, sec, s => Islem.AdHatasi(s)); if (ad == null || ad == n.Ad) return;
                e = Islem.AdDegistir(n.Yol, ad); if (e != null) Soru.Bilgi(this, "Yeniden adlandır", "Olmadı: " + e); else if (A.GercekMi) A.Git(A.Yer, Path.Combine(Path.GetDirectoryName(n.Yol), ad)); Yenile(); return;
            }
            string k = Soru.Gir(this, "Toplu yeniden adlandır", l.Count + " öğe.   * = eski ad,   # = sıra numarası\nUzantılar değişmez.", "* #", -1, s => s.Contains("#") || s.Contains("*") ? Islem.AdHatasi(s.Replace("*", "a")) : "İçinde * ya da # olmalı."); if (k == null) return;
            int b = l.Count.ToString().Length; var yeni = l.Select((x, i) => Islem.Kalip(k, x.Yol, i + 1, b)).ToList();
            if (!Soru.Sor(this, "Toplu yeniden adlandır", string.Join("\n", l.Take(6).Select((x, i) => x.Ad + "   →   " + yeni[i])) + (l.Count > 6 ? "\n…" : ""), "Değiştir")) return;
            var hata = new List<string>(); for (int i = 0; i < l.Count; i++) { string e = Islem.AdDegistir(l[i].Yol, yeni[i]); if (e != null) hata.Add(l[i].Ad + ": " + e); }
            Yenile(); durum.Yaz(l.Count - hata.Count + " öğenin adı değişti"); if (hata.Count > 0) Soru.Bilgi(this, "Bazıları değişmedi", string.Join("\n", hata.Take(10)));
        }
        void ZipYap()
        {
            var l = Hedef(); if (l.Count == 0) return; string k = Path.GetDirectoryName(l[0].Yol), on = (l.Count == 1 ? Path.GetFileNameWithoutExtension(l[0].Ad) : Path.GetFileName(k.TrimEnd('\\'))); if (string.IsNullOrEmpty(on)) on = "Arşiv";
            string ad = Soru.Gir(this, "ZIP oluştur", Ozet(l), on + ".zip", on.Length, s => Islem.AdHatasi(s)); if (ad == null) return;
            if (!ad.EndsWith(".zip", StringComparison.OrdinalIgnoreCase)) ad += ".zip"; string h = Islem.Bos(k, ad); var y = l.Select(x => x.Yol).ToList();
            Calistir("ZIP yapılıyor", (i, t) => { var a = Islem.ZipYap(y, h, i, t); if (a.Count > 0) BeginInvoke(new Action(() => Soru.Bilgi(this, "ZIP", "Bu öğeler okunamadığı için eklenmedi:\n" + string.Join("\n", a.Take(10))))); return "ZIP hazır: " + Path.GetFileName(h); }, () => Degisen(new[] { k }));
        }
        void Cikar(Dugum n)
        {
            string h = Islem.Bos(Path.GetDirectoryName(n.Yol), Path.GetFileNameWithoutExtension(n.Ad)), z = n.Yol;
            Calistir("Arşiv açılıyor", (i, t) => { try { Islem.ZipAc(z, h, i, t); } catch (InvalidDataException e) { throw new IOException(e.Message + " (Arşiv bozuk ya da parolalı olabilir.)"); } return "Çıkarıldı: " + Path.GetFileName(h); }, () => Degisen(new[] { h }));
        }
        void HashYap(Dugum n) { string[] h = null; Calistir("Hash hesaplanıyor", (i, t) => { h = Islem.Hash(n.Yol, i, t); return null; }, () => { if (h != null) Soru.HashGoster(this, n.Ad, h); }); }
        void Ara()
        {
            var p = A; string k = p.AcikKlasor(); if (k == null) { durum.Yaz("Önce aranacak klasörü ya da diski seç."); return; }
            string s = Soru.Gir(this, "Ara", "Yer:  " + k, "", -1, x => x.Length == 0 ? "Aranacak sözcüğü yaz." : null); if (s == null) return;
            List<Dugum> l = null; bool g = Ayar.Acik("gizli", false);
            Calistir("Aranıyor: " + s, (i, t) => { l = Listele.Yollar(Islem.Ara(k, s, g, 2000, t)); return l.Count == 0 ? "Bulunamadı: " + s : l.Count + " sonuç" + (l.Count >= 2000 ? " (ilk 2000)" : ""); }, () =>
            {
                if (l != null && l.Count > 0) p.AramaGoster(s, k, l);
            });
        }
        void Pano(bool kes)
        {
            var l = Hedef(kes); if (l.Count == 0) return; var c = new StringCollection(); c.AddRange(l.Select(x => x.Yol).ToArray());
            var d = new DataObject(); d.SetFileDropList(c); d.SetData("Preferred DropEffect", new MemoryStream(BitConverter.GetBytes(kes ? 2 : 5)));
            try { Clipboard.SetDataObject(d, true); durum.Yaz(l.Count + (kes ? " öğe kesildi" : " öğe panoya kopyalandı") + ". Yapıştırmak için klasörü seçip Ctrl+V."); } catch (ExternalException) { durum.Yaz("Pano şu an meşgul, tekrar dene."); }
        }
        void Yapistir()
        {
            string h = A.AcikKlasor(); if (h == null || !Clipboard.ContainsFileDropList()) { durum.Yaz(h == null ? "Önce bir klasör seç." : "Panoda dosya yok."); return; }
            var y = Clipboard.GetFileDropList().Cast<string>().ToList(); bool kes = false; var m = Clipboard.GetData("Preferred DropEffect") as MemoryStream;
            if (m != null && m.Length >= 1) kes = (m.ToArray()[0] & 2) != 0;
            string e = Islem.Denetle(y, h, kes); if (kes && e == null && y.Any(Islem.Korunan)) e = "Windows için gerekli bir yer taşınamaz."; if (e != null) { Soru.Bilgi(this, "Yapıştır", e); return; }
            var w = Handle; Calistir(kes ? "Taşınıyor" : "Kopyalanıyor", (i, t) => { string r = kes ? Islem.Tasi(w, y, h) : Islem.Kopyala(w, y, h); if (kes && r == null) Clipboard.Clear(); return Sonuc(r, y.Count + " öğe yapıştırıldı"); }, () => Degisen(y.Concat(new[] { h })), false);
        }
        void Birakildi(string[] y, string h, bool tasi)
        {
            string e = Islem.Denetle(y, h, tasi); if (e == null && tasi && y.Any(Islem.Korunan)) e = "Windows için gerekli bir yer taşınamaz."; if (e != null) { Soru.Bilgi(this, tasi ? "Taşı" : "Kopyala", e); return; }
            var w = Handle; Calistir(tasi ? "Taşınıyor" : "Kopyalanıyor", (i, t) => Sonuc(tasi ? Islem.Tasi(w, y, h) : Islem.Kopyala(w, y, h), y.Length + (tasi ? " öğe taşındı" : " öğe kopyalandı")), () => Degisen(y.Concat(new[] { h })), false);
        }
        void Ac(Dugum n)
        {
            try { Process.Start(new ProcessStartInfo(n.Yol) { UseShellExecute = true, WorkingDirectory = Path.GetDirectoryName(n.Yol) }); }
            catch (Win32Exception e) { if (e.NativeErrorCode == 1155) SununlaAc(n); else if (e.NativeErrorCode != 1223) Soru.Bilgi(this, "Aç", "Açılamadı: " + e.Message); }
        }
        void SununlaAc(Dugum n) { Process.Start("rundll32.exe", "shell32.dll,OpenAs_RunDLL " + n.Yol); }
        void SikDegistir(string yol) { var l = Ayar.Liste("sik", VarsayilanSik()); int i = l.FindIndex(x => string.Equals(x, yol, StringComparison.OrdinalIgnoreCase)); if (i >= 0) l.RemoveAt(i); else l.Add(yol); Ayar.Yaz("sik", l); Yenile(); }
        void GeriYukle(List<Dugum> l) { var y = l.Select(x => x.Yol).ToList(); Calistir("Geri yükleniyor", (i, t) => { int c = Islem.GeriYukle(y); Thread.Sleep(400); return c + " öğe eski yerine döndü"; }, () => Degisen(l.Select(x => x.Yer)), false); }
        void CopBosalt() { var w = Handle; Calistir("Çöp kutusu boşaltılıyor", (i, t) => { int r = Islem.SHEmptyRecycleBin(w, null, 0); return r == 0 ? "Çöp kutusu boşaltıldı" : null; }, null, false); }

        // ---------------------------------------------------------------- telefonla paylaşım

        WifiSunucu wifi; FtpSunucu ftp; int soruluyor;
        void AgDegisti() { AgBilgi.UyanikTut(wifi != null || ftp != null); sol.Invalidate(); }
        void WifiKapat() { if (wifi == null) return; wifi.Durdur(); wifi = null; AgDegisti(); }
        void FtpKapat() { if (ftp == null) return; ftp.Durdur(); ftp = null; AgDegisti(); }
        void Olay(string s) { try { BeginInvoke(new Action(() => { if (!mesgul) durum.Yaz(s); })); } catch (InvalidOperationException) { } }
        static string Paylasilan() { return "Paylaşılan klasörler:  " + string.Join(", ", Paylasim.Adlar) + "\n(Klasöre sağ tıklayıp ekleyebilir ya da çıkarabilirsin.)"; }
        bool AgVar(string ad) { if (AgBilgi.Adres() != null) return true; Soru.Bilgi(this, ad, "Laptop bir ağa bağlı değil. Önce telefonla aynı WiFi'ye bağlan."); return false; }

        void WifiAc()
        {
            const string ad = "WiFi paylaşımı"; if (!AgVar(ad)) return;
            if (wifi == null)
            {
                // Kod kalıcı: eşleşmiş telefonlar her açılışta yeniden sormasın
                string kod = Ayar.Al("wifiKod"); if (kod.Length != 6) Ayar.Yaz("wifiKod", kod = AgBilgi.RastgeleKod(100000, 1000000));
                try { wifi = new WifiSunucu(kod, Eslestir) { Olay = Olay }; } catch (IOException e) { Soru.Bilgi(this, ad, e.Message); return; }
                AgDegisti();
            }
            using (var s = new Soru("WiFi paylaşımı açık"))
            {
                s.Yazi("Telefonda Gravity Manager'ı aç:\nWiFi dosya paylaşımı  ›  Tara  ›  " + Environment.MachineName); s.Yazi("Başka bir cihazda tarayıcıyı açıp şu adrese git:", true);
                s.Deger("Adres", "http://" + AgBilgi.Adres() + ":" + wifi.Port); s.Deger("Kod", wifi.Kod); s.Yazi(Paylasilan(), true); s.Yazi("Telefon ve laptop aynı WiFi'de olmalı. Windows izin sorarsa \"Erişime izin ver\" de. Program açık kaldıkça çalışır.", true);
                s.Tamamla("Tamam", null); s.Dugme("Paylaşımı kapat", DialogResult.Abort); if (s.ShowDialog(this) == DialogResult.Abort) { WifiKapat(); durum.Yaz("WiFi paylaşımı kapatıldı"); }
            }
        }
        void FtpAc()
        {
            const string ad = "FTP sunucusu"; if (!AgVar(ad)) return;
            if (ftp == null) { try { ftp = new FtpSunucu(AgBilgi.RastgeleKod(100000, 1000000)) { Olay = Olay }; } catch (IOException e) { Soru.Bilgi(this, ad, e.Message); return; } AgDegisti(); }
            using (var s = new Soru("FTP sunucusu açık"))
            {
                s.Yazi("Telefonda Gravity Manager › FTP › Ekle, ya da FileZilla gibi bir programla bağlan:"); s.Deger("Adres", "ftp://" + AgBilgi.Adres() + ":" + ftp.Port); s.Deger("Kullanıcı", FtpSunucu.Kullanici); s.Deger("Parola", ftp.Parola);
                s.Yazi(Paylasilan(), true); s.Yazi("Parola her açılışta değişir. FTP şifrelenmez, yalnız güvendiğin WiFi'de kullan.", true);
                s.Tamamla("Tamam", null); s.Dugme("Sunucuyu kapat", DialogResult.Abort); if (s.ShowDialog(this) == DialogResult.Abort) { FtpKapat(); durum.Yaz("FTP sunucusu kapatıldı"); }
            }
        }
        /// Telefon "Tara" ile bulup bağlanmak istediğinde sorar (sunucu iş parçacığından çağrılır, en çok 45 saniye bekler).
        bool Eslestir(string kim, string kimlik)
        {
            if (kimlik.Length >= 8 && Ayar.Liste("guvenilen").Contains(kimlik)) { Olay(kim + " bağlandı"); return true; }
            if (Interlocked.Exchange(ref soruluyor, 1) == 1) return false; bool ok = false, hep = false; Soru s = null;
            using (var bitti = new ManualResetEvent(false))
                try
                {
                    BeginInvoke(new Action(() =>
                    {
                        try
                        {
                            s = new Soru("Bağlantı isteği"); s.Yazi("\"" + kim + "\" bu bilgisayarda paylaşılan klasörlere erişmek istiyor. İzin verilsin mi?"); s.Yazi(Paylasilan(), true); var c = s.Onay("Bu telefona hep izin ver (bir daha sorma)", false); s.Tamamla("İzin ver", "Reddet");
                            if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal; Activate(); ok = s.ShowDialog(this) == DialogResult.OK; hep = c.Checked;
                        }
                        finally { try { bitti.Set(); } catch (ObjectDisposedException) { } }
                    }));
                    if (!bitti.WaitOne(45000)) { BeginInvoke(new Action(() => { if (s != null) s.Close(); })); bitti.WaitOne(3000); return false; }
                    if (ok && hep && kimlik.Length >= 8 && kimlik.Length < 64 && kimlik.All(char.IsLetterOrDigit)) Invoke(new Action(() => Ayar.Yaz("guvenilen", Ayar.Liste("guvenilen").Concat(new[] { kimlik }).Distinct())));
                    if (ok) Olay(kim + " bağlandı"); return ok;
                }
                catch (InvalidOperationException) { return false; }
                finally { Interlocked.Exchange(ref soruluyor, 0); }
        }
        void PaylasDegistir(string y) { var l = Paylasim.Yollar(); int i = l.FindIndex(x => string.Equals(x.TrimEnd('\\'), y.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase)); if (i >= 0) l.RemoveAt(i); else l.Add(y); Ayar.Yaz("paylas", l); Paylasim.Kur(); durum.Yaz(i >= 0 ? "Artık paylaşılmıyor: " + y : "Telefonla paylaşılıyor: " + y); }

        // ---------------------------------------------------------------- menüler

        List<Oge> OgeListe(Dugum n)
        {
            var l = new List<Oge>(); var p = A; bool cok = p.Secim.Count > 1, pano = false; try { pano = Clipboard.ContainsFileDropList(); } catch (ExternalException) { }
            if (p.Yer == Panel.COP) { if (n != null) l.Add(new Oge("t_refresh", "Geri yükle", () => GeriYukle(p.Hedefler()))); l.Add(new Oge("t_delete", "Kutuyu boşalt", CopBosalt)); return l; }
            if (n == null)
            {
                if (p.GercekMi) { l.Add(new Oge("c_new", "Yeni klasör", Yeni)); if (pano) l.Add(new Oge("c_clipboard", "Yapıştır", Yapistir)); l.Add(new Oge("search_file", "Burada ara", Ara)); }
                l.Add(new Oge("t_selectall", "Tümünü seç", p.TumunuSec)); l.Add(new Oge("t_refresh", "Yenile", TamYenile)); if (p.GercekMi) l.Add(new Oge("t_info", "Özellikler", () => Islem.Ozellik(Handle, p.Yer))); return l;
            }
            if (n.Tur == Tur.Grup) { l.Add(new Oge("folder", "Aç", () => p.Git(n.Yol))); l.Add(new Oge("c_panes", p.No == 0 ? "Sağ panelde aç" : "Sol panelde aç", () => P[1 - p.No].Git(n.Yol))); l.Add(new Oge("c_hidden", "Ayırma, hepsini göster", () => { Ayar.Yaz("sistemAyir", false); Yenile(); })); return l; }
            if (!cok)
            {
                if (n.Tur == Tur.Dosya) { l.Add(new Oge("file", "Aç", () => Ac(n))); l.Add(new Oge("t_openwith", "Birlikte aç…", () => SununlaAc(n))); } else l.Add(new Oge("folder", "Aç", () => p.Git(n.Yol)));
                if (n.KlasorMu) l.Add(new Oge("c_panes", p.No == 0 ? "Sağ panelde aç" : "Sol panelde aç", () => P[1 - p.No].Git(n.Yol)));
                if (n.Yer != null) l.Add(new Oge("folder", "Bulunduğu klasörü aç", () => p.Git(n.Yer, n.Yol)));
            }
            if (n.DosyaMi)
            {
                l.Add(new Oge("t_move", "Kes", () => Pano(true))); l.Add(new Oge("c_clipboard", "Kopyala", () => Pano(false)));
                l.Add(new Oge("t_copy", "Diğer panele kopyala", () => Kopyala(false))); l.Add(new Oge("t_move", "Diğer panele taşı", () => Kopyala(true)));
                l.Add(new Oge("t_rename", cok ? "Toplu yeniden adlandır" : "Yeniden adlandır", AdDegistir)); l.Add(new Oge("t_delete", "Sil", Sil));
                if (n.Uzanti == "zip" && n.Tur == Tur.Dosya && !cok) l.Add(new Oge("t_extract", "Arşivi çıkar", () => Cikar(n))); l.Add(new Oge("t_zip", "ZIP yap", ZipYap));
                if (n.Tur == Tur.Dosya && !cok) l.Add(new Oge("c_hash", "Hash (SHA-256/MD5)", () => HashYap(n)));
            }
            if (n.KlasorMu && !cok) { bool v = Ayar.Liste("sik", VarsayilanSik()).Any(x => string.Equals(x, n.Yol, StringComparison.OrdinalIgnoreCase)); l.Add(new Oge("star", v ? "Hızlı erişimden çıkar" : "Hızlı erişime ekle", () => SikDegistir(n.Yol))); }
            if (n.KlasorMu && !cok && Paylasim.Uygun(n.Yol)) { bool v = Paylasim.Yollar().Any(x => string.Equals(x.TrimEnd('\\'), n.Yol.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase)); l.Add(new Oge("t_wifi", v ? "Telefonla paylaşımdan çıkar" : "Telefonla paylaş", () => PaylasDegistir(n.Yol))); }
            if (!cok) l.Add(new Oge("t_info", "Özellikler", () => Islem.Ozellik(Handle, n.Yol)));
            return l;
        }
        void SolMenusu(string y, bool sik, Point e)
        {
            if (y == SolMenu.WIFI || y == SolMenu.FTP) { bool w = y == SolMenu.WIFI, a = w ? wifi != null : ftp != null; var m = new List<Oge> { new Oge(w ? "t_wifi" : "ftp", a ? "Adresi göster" : "Aç", w ? (Action)WifiAc : FtpAc) }; if (a) m.Add(new Oge("t_delete", "Kapat", w ? (Action)WifiKapat : FtpKapat)); if (w) m.Add(new Oge("t_refresh", "Kodu ve izinleri sıfırla", () => { WifiKapat(); Ayar.Yaz("wifiKod", ""); Ayar.Yaz("guvenilen", ""); durum.Yaz("Eski kod ve izinli telefonlar silindi"); })); Menuler.Goster(this, e, null, m); return; }
            var l = new List<Oge>(); for (int i = 0; i < 2; i++) { var q = P[i]; l.Add(new Oge("folder", i == 0 ? "Sol panelde aç" : "Sağ panelde aç", () => { q.Git(y); q.Focus(); })); }
            if (sik) l.Add(new Oge("star", "Hızlı erişimden çıkar", () => SikDegistir(y))); if (y == Panel.COP) l.Add(new Oge("t_delete", "Kutuyu boşalt", CopBosalt)); if (Directory.Exists(y)) l.Add(new Oge("t_info", "Özellikler", () => Islem.Ozellik(Handle, y))); Menuler.Goster(this, e, null, l);
        }
        void TamYenile() { foreach (var p in P) if (p.GercekMi) Boyutlar.Bayat(p.Yer); Yenile(); }
        void OgeMenusu(Dugum n, Point e) { Menuler.Goster(this, e, n == null ? A.Baslik : A.Secim.Count > 1 ? A.Secim.Count + " öğe" : n.Baslik, OgeListe(n)); }

        void SiralaMenu(Point e)
        {
            var p = A; Func<string, string, Oge> o = (id, ad) => new Oge(p.Sira == id ? "c_mark" : null, ad, () => { if (p.Sira != id) p.SiraSec(id); });
            Menuler.Goster(this, e, "Sırala", new[] { o("ad", "Ada göre"), o("boyut", "Boyuta göre"), o("tarih", "Tarihe göre"), o("tur", "Türe göre"), new Oge(p.Ters ? "c_mark" : null, "Tersten", () => p.SiraSec(p.Sira)), new Oge(Ayar.Acik("klasorOnce", true) ? "c_mark" : null, "Klasörler önce", () => { Ayar.Yaz("klasorOnce", !Ayar.Acik("klasorOnce", true)); foreach (var q in P) q.Diz(); }) });
        }
        void AnaMenu(Point e)
        {
            Menuler.Goster(this, e, null, new[] { new Oge("c_settings", "Ayarlar", Ayarlar), new Oge("apps", "Düğmeleri ayarla", DugmeAyarla), new Oge("t_extract", "Yapıştır", Yapistir), new Oge("t_selectall", "Tümünü seç", () => A.TumunuSec()),
                new Oge("c_panes", "Panelleri değiştir", () => { string a = P[0].Yer, b = P[1].Yer; if (a.StartsWith(Panel.ARA) || b.StartsWith(Panel.ARA)) return; P[0].Git(b); P[1].Git(a); }), new Oge("t_refresh", "Yenile", TamYenile),
                new Oge("t_info", "Hakkında", () => Soru.Bilgi(this, "Gravity Manager", "Gravity Manager PC " + Surum + "\n\nÜcretsiz, reklamsız dosya yöneticisi.\n\nKısayollar:\nEnter aç, Backspace / Alt+Sol geri, Alt+Yukarı üst klasör\nF2 ad değiştir, F5 yenile, Del sil, Ctrl+Shift+N yeni klasör\nCtrl+C / X / V, Ctrl+A tümü, Ctrl+F ara, Ctrl+H gizli dosyalar\nTab diğer panel. Dosyaları fareyle sürükleyebilirsin (Ctrl kopyalar, Shift taşır).")) });
        }
        void Ayarlar()
        {
            string[] k = { "gizli", "klasorOnce", "sistemAyir", "klasorBoyut", "kucukResim", "sonKlasor" }, a = { "Gizli dosyaları göster", "Klasörler önce", "Windows sistem klasörlerini ayrı tut", "Klasörlerin boyutunu hesapla", "Resim ve videolarda küçük resim", "Açılışta son klasörler" };
            var r = Soru.Secenek(this, "Ayarlar", a, k.Select(x => Ayar.Acik(x, x != "gizli")).ToList()); if (r == null) return;
            for (int i = 0; i < k.Length; i++) Ayar.Yaz(k[i], r[i]); SayimSifirla(); SeritKur(); Yenile();
        }
        void SayimSifirla() { foreach (var p in P) p.SayimSifirla(); }
        void Gizli() { bool g = !Ayar.Acik("gizli", false); Ayar.Yaz("gizli", g); SayimSifirla(); SeritKur(); Yenile(); durum.Yaz(g ? "Gizli dosyalar gösteriliyor" : "Gizli dosyalar gizlendi"); }

        const string VarSerit = "yeni|kopya|tasi|ad|sil|zip|sirala|gizli|ara|wifi|ftp|ayar";
        Dictionary<string, Oge> Araclar()
        {
            return new Dictionary<string, Oge> {
                { "zip", new Oge("t_zip", "ZIP yap", ZipYap) }, { "sil", new Oge("t_delete", "Sil", Sil) }, { "yeni", new Oge("c_new", "Yeni klasör", Yeni) }, { "kopya", new Oge("t_copy", "Kopyala", () => Kopyala(false)) }, { "tasi", new Oge("t_move", "Taşı", () => Kopyala(true)) },
                { "gizli", new Oge("c_hidden", Ayar.Acik("gizli", false) ? "Gizle" : "Gizliler", Gizli) }, { "sirala", new Oge("c_sort", "Sırala", () => SiralaMenu(Cursor.Position)) }, { "ara", new Oge("search_file", "Ara", Ara) }, { "ayar", new Oge("c_settings", "Ayarlar", Ayarlar) },
                { "wifi", new Oge("t_wifi", "WiFi paylaş", WifiAc) }, { "ftp", new Oge("ftp", "FTP", FtpAc) }, { "ust", new Oge("t_up", "Üst klasör", () => A.Yukari()) }, { "ad", new Oge("t_rename", "Ad değiştir", AdDegistir) }, { "tumu", new Oge("t_selectall", "Tümünü seç", () => A.TumunuSec()) }, { "yenile", new Oge("t_refresh", "Yenile", TamYenile) }, { "yapistir", new Oge("t_extract", "Yapıştır", Yapistir) } };
        }
        void SeritKur() { var a = Araclar(); serit.Ogeler = Ayar.Liste("arac", VarSerit).Where(a.ContainsKey).Select(x => a[x]).ToList(); serit.Invalidate(); }
        void DugmeAyarla()
        {
            var a = Araclar(); var v = Ayar.Liste("arac", VarSerit).Where(a.ContainsKey).ToList(); var k = v.Concat(a.Keys.Where(x => !v.Contains(x))).ToList();
            var r = Soru.Secenek(this, "Düğmeleri ayarla", k.Select(x => a[x].Ad).ToList(), k.Select(v.Contains).ToList()); if (r != null) { Ayar.Yaz("arac", k.Where((x, i) => r[i])); SeritKur(); }
        }

        protected override bool ProcessCmdKey(ref Message m, Keys k)
        {
            if (ActiveControl is TextBox) return base.ProcessCmdKey(ref m, k);
            Action i = null;
            switch (k)
            {
                case Keys.F2: i = AdDegistir; break;
                case Keys.F5: case Keys.Control | Keys.R: i = TamYenile; break;
                case Keys.Control | Keys.Shift | Keys.N: i = Yeni; break;
                case Keys.Delete: i = Sil; break;
                case Keys.Tab: i = () => B.Focus(); break;
                case Keys.Control | Keys.C: i = () => Pano(false); break;
                case Keys.Control | Keys.X: i = () => Pano(true); break;
                case Keys.Control | Keys.V: i = Yapistir; break;
                case Keys.Control | Keys.A: i = () => A.TumunuSec(); break;
                case Keys.Control | Keys.F: case Keys.F3: i = Ara; break;
                case Keys.Control | Keys.H: i = Gizli; break;
            }
            if (i == null) return base.ProcessCmdKey(ref m, k); i(); return true;
        }
    }

    static class Program
    {
        [STAThread]
        static int Main(string[] a)
        {
            Application.EnableVisualStyles(); Application.SetCompatibleTextRenderingDefault(false);
            using (var g = Graphics.FromHwnd(IntPtr.Zero)) Tema.Olcek = g.DpiX / 96f;
#if TESTLI
            return Test.Calistir(a[0]);
#else
            Application.ThreadException += (s, e) => { try { Directory.CreateDirectory(Ayar.Klasor); File.AppendAllText(Path.Combine(Ayar.Klasor, "hata.txt"), DateTime.Now + "\r\n" + e.Exception + "\r\n\r\n"); } catch (IOException) { } Soru.Bilgi(null, "Gravity Manager", "Beklenmeyen bir hata oldu, program çalışmaya devam ediyor.\n\n" + e.Exception.Message); };
            Ayar.Yukle(); Application.Run(new AnaForm()); return 0;
#endif
        }
    }
}
