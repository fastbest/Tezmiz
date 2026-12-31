using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Linq;
using System.Threading;
using System.Windows.Forms;

namespace Gravity
{
    /// Windows Gezgini gibi bir klasör paneli: adres çubuğu, sütunlu ayrıntı listesi ve altta seçili öğenin bilgisi.
    sealed class Panel : Control
    {
        public const string PC = "pc:", COP = "cop:", SON = "son:", ARA = "ara:", SIS = "sis:";
        public readonly int No; public volatile string Yer = PC; public string Baslik = "Bu bilgisayar"; public List<Dugum> Oge = new List<Dugum>();
        public readonly HashSet<Dugum> Secim = new HashSet<Dugum>(); public Dugum Odak; public bool Etkin, Yukleniyor; string hata;
        public event Action Etkinlesti, Degisti; public event Action<Dugum> DosyaAc; public event Action<Dugum, Point> MenuIste; public event Action<string[], string, bool> Birakildi;
        readonly Stack<string> geri = new Stack<string>(), ileri = new Stack<string>(); List<KeyValuePair<string, string>> kirinti = new List<KeyValuePair<string, string>>();
        int kay, uzeri = -1, capa = -1, nesil, cubukFark, birakHedef = -1; bool cubukTut, tekSec; Point basim; Dugum surukle; string sicak, ara_ = ""; DateTime araZaman;
        readonly TextBox adres = new TextBox { Visible = false, BorderStyle = BorderStyle.None, BackColor = Tema.Bg, ForeColor = Tema.Yazi }; FileSystemWatcher izle;
        readonly System.Windows.Forms.Timer yenile = new System.Windows.Forms.Timer { Interval = 1500 }, diz = new System.Windows.Forms.Timer { Interval = 900 };
        static readonly Isci arka = new Isci(true); static readonly Dictionary<string, Bitmap> kucuk = new Dictionary<string, Bitmap>();
        public string Sira; public bool Ters;

        public Panel(int no)
        {
            No = no; SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.Selectable | ControlStyles.ResizeRedraw, true);
            BackColor = Tema.Bg; AllowDrop = true; Sira = Ayar.Al("sira" + no, "ad"); Ters = Ayar.Acik("ters" + no, false); adres.Font = Tema.F(13.5f); Controls.Add(adres);
            adres.KeyDown += (s, e) => { if (e.KeyCode == Keys.Escape) { e.SuppressKeyPress = true; Focus(); } else if (e.KeyCode == Keys.Enter) { e.SuppressKeyPress = true; AdresGit(adres.Text.Trim().Trim('"')); } };
            adres.LostFocus += (s, e) => adres.Visible = false;
            yenile.Tick += (s, e) => { yenile.Stop(); if (GercekMi) Boyutlar.Bayat(Yer); Yenile(); };
            diz.Tick += (s, e) => { diz.Stop(); if (Sira == "boyut") Diz(); };
            Boyutlar.Degisti += () => Post(() => { Invalidate(); if (Sira == "boyut" && !diz.Enabled) diz.Start(); });
        }

        static int RH => Tema.D(28); static int AH => Tema.D(40); static int BH => Tema.D(26); static int DH => Tema.D(68); static int CG => Tema.D(11);
        Rectangle L => new Rectangle(0, AH + BH, Width, Math.Max(1, Height - AH - BH - DH));
        int EnCok => Math.Max(0, Oge.Count * RH - L.Height);
        int LG => Width - (EnCok > 0 ? CG : 0);
        public bool GercekMi => Yer.Length > 1 && !Yer.EndsWith(":") && !Yer.StartsWith(ARA) && !Yer.StartsWith(SIS);
        public string AcikKlasor() { return GercekMi ? Yer : null; }
        public List<Dugum> Hedefler() { return Oge.Where(Secim.Contains).ToList(); }
        void Post(Action a) { try { if (IsHandleCreated && !IsDisposed) BeginInvoke(a); } catch (InvalidOperationException) { } }
        void Bildir() { Invalidate(); if (Degisti != null) Degisti(); }

        // ---------------------------------------------------------------- gezinme

        public void Git(string yer, string sec = null, bool gecmis = true)
        {
            if (yer != Yer) { if (gecmis && !Yer.StartsWith(ARA)) { geri.Push(Yer); ileri.Clear(); } Oge = new List<Dugum>(); Secim.Clear(); Odak = null; kay = 0; capa = -1; uzeri = -1; }
            Yer = yer; hata = null; Oku(sec); Bildir();
        }
        public void Geri() { if (geri.Count == 0) return; string e = Yer; if (!e.StartsWith(ARA)) ileri.Push(e); Git(geri.Pop(), e, false); }
        public void Ileri() { if (ileri.Count == 0) return; geri.Push(Yer); Git(ileri.Pop(), null, false); }
        public void Yukari() { if (Yer == PC) return; string e = Yer; if (e.StartsWith(SIS)) { Git(e.Substring(SIS.Length), e); return; } if (GercekMi && Ayar.Acik("sistemAyir", true) && Listele.SistemMi(e)) { Git(SIS + Path.GetPathRoot(e), e); return; } Git(GercekMi ? Path.GetDirectoryName(Yer.TrimEnd('\\').Length <= 2 ? Yer : Yer.TrimEnd('\\')) ?? PC : PC, e); }
        void AdresGit(string y)
        {
            Focus(); try { y = Environment.ExpandEnvironmentVariables(y); if (y.Length == 2 && y[1] == ':') y += "\\"; if (Directory.Exists(y)) Git(Path.GetFullPath(y)); else if (File.Exists(y)) Git(Path.GetDirectoryName(Path.GetFullPath(y)), Path.GetFullPath(y)); else { hata = "Bulunamadı: " + y; Invalidate(); } }
            catch (Exception e) when (e is ArgumentException || e is NotSupportedException || e is IOException) { hata = "Geçersiz adres"; Invalidate(); }
        }
        public void Yenile() { if (!Yer.StartsWith(ARA)) Oku(null); else { Oge.RemoveAll(x => !File.Exists(x.Yol) && !Directory.Exists(x.Yol)); Secim.IntersectWith(Oge); kay = Math.Min(kay, EnCok); Bildir(); } }
        public void AramaGoster(string soz, string nerede, List<Dugum> l)
        {
            if (!Yer.StartsWith(ARA)) { geri.Push(Yer); ileri.Clear(); } nesil++; Yukleniyor = false; Yer = ARA + soz; hata = null; Baslik = "Arama: " + soz;
            kirinti = new List<KeyValuePair<string, string>> { new KeyValuePair<string, string>(nerede, "‹ " + nerede), new KeyValuePair<string, string>(Yer, l.Count + " sonuç: " + soz) };
            Izle(); Oge = l; Secim.Clear(); Odak = null; kay = 0; Diz();
        }

        static List<Dugum> Getir(string y)
        {
            if (y == SON) return Listele.SonDosyalar();
            if (y == COP) return Listele.Cop();
            if (y == PC) { var l = Listele.Diskler(); l.AddRange(Listele.Yollar(Kabuk.Bilinen)); foreach (var n in l) n.Yer = null; return l; }
            if (y.StartsWith(SIS)) return Listele.Oku(y.Substring(SIS.Length), Ayar.Acik("gizli", false)).Where(x => Listele.SistemMi(x.Yol)).ToList();
            return Listele.Ayir(y, Listele.Oku(y, Ayar.Acik("gizli", false)));
        }
        static List<KeyValuePair<string, string>> Kirinti(string y)
        {
            var l = new List<KeyValuePair<string, string>>(); Action<string, string> e = (a, b) => l.Add(new KeyValuePair<string, string>(a, b));
            if (y == SON) { e(y, "Son dosyalar"); return l; } if (y == COP) { e(y, "Geri Dönüşüm Kutusu"); return l; }
            e(PC, "Bu bilgisayar"); if (y == PC) return l;
            string sis = null; if (y.StartsWith(SIS)) { sis = y; y = y.Substring(SIS.Length); }
            for (string p = y; p != null; p = Path.GetDirectoryName(p)) l.Insert(1, new KeyValuePair<string, string>(p, Kabuk.Ad(p, p)));
            if (sis != null) e(sis, "Windows (sistem)");
            return l;
        }

        void Oku(string sec)
        {
            int g = ++nesil; string y = Yer; Yukleniyor = true;
            var t = new Thread(() =>
            {
                List<Dugum> l = null; List<KeyValuePair<string, string>> kr = null; string h = null;
                try { l = Getir(y); kr = Kirinti(y); }
                catch (UnauthorizedAccessException) { h = "Bu klasörü açma iznin yok."; } catch (DirectoryNotFoundException) { h = "Bu klasör artık yok."; } catch (Exception e) { h = e.Message; }
                try { if (kr == null) kr = Kirinti(y); } catch (Exception) { kr = new List<KeyValuePair<string, string>> { new KeyValuePair<string, string>(PC, "Bu bilgisayar") }; }
                Post(() =>
                {
                    if (g != nesil) return; Yukleniyor = false; hata = h; kirinti = kr; Baslik = kr[kr.Count - 1].Value;
                    if (l == null) { Oge = new List<Dugum>(); Secim.Clear(); Odak = null; Izle(); Bildir(); return; }
                    var eski = new Dictionary<string, Dugum>(StringComparer.OrdinalIgnoreCase); foreach (var x in Oge) eski[x.Yol] = x;
                    foreach (var n in l) { Dugum o; if (eski.TryGetValue(n.Yol, out o) && o.Tarih == n.Tarih && o.Boyut == n.Boyut) { n.Ikon = o.Ikon; n.IkonIstendi = o.Ikon != null; n.KlasorSay = o.KlasorSay; n.DosyaSay = o.DosyaSay; } }
                    var s = new HashSet<string>(Secim.Select(x => x.Yol), StringComparer.OrdinalIgnoreCase); string od = Odak == null ? null : Odak.Yol; if (sec != null) { s.Clear(); s.Add(sec); od = sec; }
                    Oge = l; Secim.Clear(); foreach (var n in l) if (s.Contains(n.Yol)) Secim.Add(n);
                    Odak = l.FirstOrDefault(x => string.Equals(x.Yol, od, StringComparison.OrdinalIgnoreCase)); Izle(); Diz(); if (sec != null && Odak != null) Gorunur(Oge.IndexOf(Odak));
                });
            }) { IsBackground = true };
            t.SetApartmentState(ApartmentState.STA); t.Start();
        }
        public void Diz() { if (Yer != PC && Yer != SON && Yer != COP) Listele.Sirala(Oge, Sira, Ters, Ayar.Acik("klasorOnce", true)); capa = Odak == null ? -1 : Oge.IndexOf(Odak); kay = Math.Max(0, Math.Min(kay, EnCok)); Bildir(); }
        public void SiraSec(string s) { if (Sira == s) Ters = !Ters; else { Sira = s; Ters = s == "boyut" || s == "tarih"; } Ayar.Yaz("sira" + No, Sira); Ayar.Yaz("ters" + No, Ters); kay = 0; Diz(); }

        /// Açık klasörde bir şey değişince liste kendiliğinden yenilenir (USB'de yapılmaz, çıkarmayı engellemesin).
        void Izle()
        {
            string y = GercekMi && hata == null ? Yer : null; if (izle != null && izle.Path == y) return; if (izle != null) { izle.Dispose(); izle = null; } if (y == null) return;
            try
            {
                if (new DriveInfo(y.Substring(0, 1)).DriveType != DriveType.Fixed) return;
                var w = new FileSystemWatcher(y) { NotifyFilter = NotifyFilters.FileName | NotifyFilters.DirectoryName | NotifyFilters.Size | NotifyFilters.LastWrite };
                FileSystemEventHandler f = (s, e) => Post(() => { if (izle == w && !yenile.Enabled) yenile.Start(); }); w.Created += f; w.Deleted += f; w.Changed += f; w.Renamed += (s, e) => f(s, e); izle = w; w.EnableRaisingEvents = true;
            }
            catch (Exception e) when (e is IOException || e is ArgumentException || e is UnauthorizedAccessException) { }
        }
        protected override void Dispose(bool d) { if (d && izle != null) izle.Dispose(); base.Dispose(d); }

        void Gorunur(int i) { if (i < 0) return; int y = i * RH; if (y < kay) kay = y; else if (y + RH > kay + L.Height) kay = y + RH - L.Height; kay = Math.Max(0, Math.Min(EnCok, kay)); Invalidate(); }
        public void TumunuSec() { foreach (var n in Oge) if (n.Tur != Tur.Grup) Secim.Add(n); Bildir(); }

        // ---------------------------------------------------------------- çizim

        int[] Sutun() // tarih, içerik/tür, boyut genişlikleri
        {
            int w = LG; int b = Tema.D(84), t = Tema.D(116), i = Tema.D(142);
            if (w < Tema.D(520)) t = Tema.D(80); if (w < Tema.D(430)) i = 0; if (w < Tema.D(300)) t = 0; return new[] { t, i, b };
        }
        static readonly string[] sutunId = { "ad", "tarih", "tur", "boyut" };
        string[] SutunAd => Yer == PC ? new[] { "Ad", "Boş yer / Tarih", "Doluluk / İçerik", "Boyut" } : Yer == COP ? new[] { "Ad", "Silinme", "Eski yeri", "Boyut" } : Yer == SON || Yer.StartsWith(ARA) ? new[] { "Ad", "Değiştirme", "Bulunduğu yer", "Boyut" } : new[] { "Ad", "Değiştirme", "Tür / İçerik", "Boyut" };
        Rectangle SutunD(int k) { var s = Sutun(); int w = LG, x3 = w - s[2], x2 = x3 - s[1], x1 = x2 - s[0]; return k == 0 ? new Rectangle(0, AH, x1, BH) : k == 1 ? new Rectangle(x1, AH, s[0], BH) : k == 2 ? new Rectangle(x2, AH, s[1], BH) : new Rectangle(x3, AH, s[2], BH); }
        static Rectangle DugmeD(int i) { return new Rectangle(Tema.D(4) + i * Tema.D(30), Tema.D(5), Tema.D(30), Tema.D(30)); }
        Rectangle AdresD => new Rectangle(Tema.D(98), Tema.D(5), Math.Max(1, Width - Tema.D(104)), Tema.D(30));
        List<KeyValuePair<Rectangle, KeyValuePair<string, string>>> KirintiD()
        {
            var r = AdresD; int g = Tema.D(16), bos = r.Width - Tema.D(30); var l = new List<KeyValuePair<Rectangle, KeyValuePair<string, string>>>(); var en = kirinti.Select(k => Tema.En(k.Value, Tema.F(13.5f)) + Tema.D(10)).ToList();
            int b = kirinti.Count - 1, top = b >= 0 ? en[b] : 0; while (b > 0 && top + en[b - 1] + g <= bos) { b--; top += en[b] + g; }
            int x = r.X + Tema.D(6); for (int i = Math.Max(0, b); i < kirinti.Count; i++) { int w = Math.Min(en[i], r.Right - x - Tema.D(4)); l.Add(new KeyValuePair<Rectangle, KeyValuePair<string, string>>(new Rectangle(x, r.Y + 1, w, r.Height - 2), kirinti[i])); x += w + g; }
            return l;
        }

        public static string TarihYaz(DateTime t, bool saat) { return t.Year < 1981 ? "" : t.ToString(saat ? "dd.MM.yyyy HH:mm" : "dd.MM.yyyy"); }
        public static string BoyutYaz(Dugum n)
        {
            if (n.Tur == Tur.Cop && n.Boyut < 0) return ""; if (n.Tur == Tur.Grup) { if (!Ayar.Acik("klasorBoyut", true)) return ""; long t = n.Boyut; bool tam = true; foreach (var y in n.Alt) { var c = Boyutlar.Al(y); if (c == null || !c.Bitti) tam = false; if (c != null) t += c.B; } return t == 0 && !tam ? "…" : Listele.BoyutYaz(t) + (tam ? "" : "…"); }
            if (n.Tur != Tur.Klasor) return Listele.BoyutYaz(n.Boyut);
            if (!Ayar.Acik("klasorBoyut", true)) return ""; var b = Boyutlar.Al(n.Yol); return b == null ? "…" : Listele.BoyutYaz(b.B) + (b.Bitti ? "" : "…");
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; g.Clear(Tema.Bg); var alan = L; int w = LG, h = RH; var f = Tema.F(13.5f); var fk = Tema.F(13); var s = Sutun(); bool saat = s[0] >= Tema.D(100), boy = Ayar.Acik("klasorBoyut", true);
            using (var cizgi = new Pen(Tema.Cizgi)) using (var vur = new Pen(Tema.Vurgu, Math.Max(1, Tema.Olcek))) using (var uz = new SolidBrush(Tema.Uzeri)) using (var sc = new SolidBrush(Etkin ? Tema.Secili : Tema.Alan))
            {
                g.SetClip(alan); string y0 = Yer; Func<bool> gerek = () => Yer == y0 && !IsDisposed;
                for (int i = kay / h; i < Oge.Count && i * h - kay < alan.Height; i++)
                {
                    var n = Oge[i]; int y = alan.Y + i * h - kay, orta = y + h / 2; var sat = new Rectangle(0, y, w, h); bool se = Secim.Contains(n);
                    if (se || i == birakHedef) g.FillRectangle(sc, sat); else if (i == uzeri) g.FillRectangle(uz, sat);
                    if (se && Etkin || i == birakHedef) g.DrawRectangle(vur, 0, y, w - 1, h - 1); else if (n == Odak && Etkin && Focused) using (var p = new Pen(Tema.Cerceve) { DashStyle = DashStyle.Dot }) g.DrawRectangle(p, 0, y, w - 1, h - 1);
                    if (n.Tur == Tur.Klasor) { if (n.KlasorSay < 0 && !n.SayimIstendi) Say(n); if (boy) Boyutlar.Iste(n.Yol, gerek); } else if (n.Tur == Tur.Grup && boy) foreach (var c in n.Alt) Boyutlar.Iste(c, gerek);
                    int ib = Tema.D(20), x = Tema.D(8); var ik = Resim(n); if (ik != null) { float o = Math.Min((float)ib / ik.Width, (float)ib / ik.Height); int kw = (int)(ik.Width * o), kh = (int)(ik.Height * o); g.InterpolationMode = InterpolationMode.HighQualityBicubic; g.DrawImage(ik, x + (ib - kw) / 2, orta - kh / 2, kw, kh); }
                    x += ib + Tema.D(8); int x1 = w - s[2] - s[1] - s[0], b = Tema.D(8);
                    Tema.Yaz(g, n.Baslik, f, new Rectangle(x, y, x1 - x - b, h), Tema.Yazi);
                    if (s[0] > 0) Tema.Yaz(g, n.Tur == Tur.Disk ? Listele.BoyutYaz(n.Bos) + " boş" : TarihYaz(n.Tarih, saat), fk, new Rectangle(x1, y, s[0] - b, h), Tema.Alt);
                    if (s[1] > 0)
                    {
                        var r = new Rectangle(x1 + s[0], y, s[1] - b, h);
                        if (n.Tur == Tur.Disk) { var c = new Rectangle(r.X, orta - Tema.D(5), r.Width, Tema.D(10)); using (var bb = new SolidBrush(Tema.Iz)) g.FillRectangle(bb, c); float dol = n.Boyut > 0 ? 1f - (float)n.Bos / n.Boyut : 0; c.Width = (int)(c.Width * dol); using (var bb = new SolidBrush(dol > .9f ? Color.FromArgb(0xE5, 0x39, 0x35) : Tema.Vurgu)) g.FillRectangle(bb, c); }
                        else Tema.Yaz(g, n.Yer ?? (n.KlasorMu ? n.KlasorSay < 0 ? "" : n.Icerik : Kabuk.Turu(n.Uzanti, false).Tip), fk, r, Tema.Alt);
                    }
                    Tema.Yaz(g, BoyutYaz(n), fk, new Rectangle(w - s[2], y, s[2] - Tema.D(10), h), n.KlasorMu ? Tema.Yazi : Tema.Alt, TextFormatFlags.Right | TextFormatFlags.VerticalCenter);
                }
                string bilgi = hata ?? (Oge.Count > 0 ? null : Yukleniyor ? "Yükleniyor…" : Yer == COP ? "Geri Dönüşüm Kutusu boş." : "Bu klasör boş.");
                if (bilgi != null) TextRenderer.DrawText(g, bilgi, Tema.F(14), new Rectangle(Tema.D(12), alan.Y + Tema.D(14), Width - Tema.D(24), Tema.D(60)), Tema.Alt, TextFormatFlags.HorizontalCenter | TextFormatFlags.WordBreak | TextFormatFlags.NoPrefix);
                if (EnCok > 0) using (var b = new SolidBrush(cubukTut ? Tema.Cerceve : Tema.Iz)) { var r = Tutamak(); r.Inflate(-Tema.D(2), 0); g.FillRectangle(b, r); }
                g.ResetClip();

                // adres çubuğu
                using (var b = new SolidBrush(Tema.KokSatir)) { g.FillRectangle(b, 0, 0, Width, AH + BH); g.FillRectangle(b, 0, alan.Bottom, Width, DH); }
                string[] ok = { "\uE72B", "\uE72A", "\uE74A" }; bool[] var_ = { geri.Count > 0, ileri.Count > 0, Yer != PC }; using (var of = new Font("Segoe MDL2 Assets", Tema.D(13), GraphicsUnit.Pixel))
                    for (int i = 0; i < 3; i++) { if (sicak == "d" + i && var_[i]) using (var b = new SolidBrush(Tema.Baslik)) g.FillRectangle(b, DugmeD(i)); TextRenderer.DrawText(g, ok[i], of, DugmeD(i), var_[i] ? Tema.Yazi : Tema.Cerceve, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding); }
                var ad = AdresD; using (var b = new SolidBrush(Tema.Bg)) g.FillRectangle(b, ad); using (var p = new Pen(Etkin ? Tema.Vurgu : Tema.Iz)) g.DrawRectangle(p, ad.X, ad.Y, ad.Width - 1, ad.Height - 1);
                if (!adres.Visible) { var kl = KirintiD(); for (int i = 0; i < kl.Count; i++) { if (sicak == "k" + i) using (var b = new SolidBrush(Tema.Baslik)) g.FillRectangle(b, kl[i].Key); Tema.Yaz(g, kl[i].Value.Value, f, new Rectangle(kl[i].Key.X + Tema.D(5), kl[i].Key.Y, kl[i].Key.Width - Tema.D(7), kl[i].Key.Height), Tema.Yazi); if (i < kl.Count - 1) Tema.Yaz(g, "›", f, new Rectangle(kl[i].Key.Right + Tema.D(5), ad.Y, Tema.D(12), ad.Height), Tema.Alt); } }
                // sütun başlıkları
                var sa = SutunAd; bool sir = Yer != PC && Yer != SON && Yer != COP;
                for (int i = 0; i < 4; i++) { var r = SutunD(i); if (r.Width <= 0) continue; if (sicak == "s" + i && sir) g.FillRectangle(uz, r); string t = sa[i] + (sir && Sira == sutunId[i] ? Ters ? "  ▾" : "  ▴" : ""); bool sag = i == 3; Tema.Yaz(g, t, Tema.F(12.5f), new Rectangle(r.X + (i == 0 ? Tema.D(10) : 0), r.Y, r.Width - Tema.D(i == 0 ? 14 : 10), r.Height), sir && Sira == sutunId[i] ? Tema.Vurgu : Tema.Alt, TextFormatFlags.VerticalCenter | (sag ? TextFormatFlags.Right : 0)); }
                g.DrawLine(cizgi, 0, alan.Y - 1, Width, alan.Y - 1); g.DrawLine(cizgi, 0, alan.Bottom, Width, alan.Bottom);
                Ayrinti(g, alan.Bottom, gerek);
            }
        }

        public string[] AyrintiYaz()
        {
            var l = Hedefler();
            if (l.Count > 1)
            {
                int k = l.Count(x => x.KlasorMu); long t = 0; bool eksik = false; foreach (var x in l) { if (x.Tur == Tur.Klasor) { var b = Boyutlar.Al(x.Yol); if (b == null || !b.Bitti) eksik = true; if (b != null) t += b.B; } else t += Math.Max(0, x.Boyut); }
                return new[] { l.Count + " öğe seçili", (k > 0 ? k + " klasör, " : "") + (l.Count - k) + " dosya", "Toplam boyut: " + Listele.BoyutYaz(t) + (eksik ? "…" : "") };
            }
            var n = l.Count == 1 ? l[0] : null;
            if (n == null)
            {
                int k = Oge.Count(x => x.Tur == Tur.Klasor), gr = Oge.Count(x => x.Tur == Tur.Grup); var b = GercekMi ? Boyutlar.Al(Yer) : null;
                if (Yer == PC) return new[] { "Bu bilgisayar", Oge.Count(x => x.Tur == Tur.Disk) + " disk", "Toplam boş yer: " + Listele.BoyutYaz(Oge.Where(x => x.Tur == Tur.Disk).Sum(x => x.Bos)) };
                return new[] { Baslik, (k > 0 ? k + " klasör, " : "") + (Oge.Count - k - gr) + (Yer == COP ? " öğe" : " dosya") + "  •  Buradaki dosyalar: " + Listele.BoyutYaz(Oge.Where(x => !x.KlasorMu).Sum(x => Math.Max(0, x.Boyut))), b == null ? "" : "Klasörlerle birlikte toplam: " + Listele.BoyutYaz(b.B) + (b.Bitti ? "" : "…") };
            }
            if (n.Tur == Tur.Grup) return new[] { n.Baslik, BoyutYaz(n) + "  •  " + n.Icerik, "Windows'a ve programlara ait. Silme, taşıma ya da değiştirme." };
            if (n.Tur == Tur.Disk) return new[] { n.Baslik, Listele.BoyutYaz(n.Boyut) + "  •  Dolu: " + Listele.BoyutYaz(n.Boyut - n.Bos) + "  •  Boş: " + Listele.BoyutYaz(n.Bos), "Dosya sistemi: " + n.Fs };
            if (n.Tur == Tur.Cop) return new[] { n.Baslik, "Eski yeri: " + n.Yer, "Silinme: " + TarihYaz(n.Tarih, true) };
            string tar = "Değiştirme: " + TarihYaz(n.Tarih, true) + "  •  Oluşturma: " + TarihYaz(n.Olusma, true);
            if (n.Tur == Tur.Dosya) return new[] { n.Baslik, Kabuk.Turu(n.Uzanti, false).Tip + "  •  " + Listele.BoyutYaz(n.Boyut) + " (" + n.Boyut.ToString("N0") + " bayt)", tar };
            var c = Boyutlar.Al(n.Yol); return new[] { n.Baslik, (c == null ? "Boyut hesaplanıyor…" : Listele.BoyutYaz(c.B) + (c.Bitti ? "" : "… (hesaplanıyor)") + "  •  Toplam " + c.K.ToString("N0") + " klasör, " + c.D.ToString("N0") + " dosya" + (c.Bitti && c.Eksik ? "  •  Bazı yerler okunamadı" : "")), tar };
        }
        void Ayrinti(Graphics g, int y, Func<bool> gerek)
        {
            if (GercekMi && hata == null && Secim.Count == 0 && Yer.Length > 3 && Ayar.Acik("klasorBoyut", true)) Boyutlar.Iste(Yer, gerek);
            var a = AyrintiYaz(); var n = Secim.Count == 1 ? Secim.First() : null; int ib = Tema.D(36), x = Tema.D(10); var ik = n != null ? Resim(n) : GercekMi ? Kabuk.Turu("", true).Ikon : null;
            if (ik != null) { float o = Math.Min((float)ib / ik.Width, (float)ib / ik.Height); g.InterpolationMode = InterpolationMode.HighQualityBicubic; g.DrawImage(ik, x + (ib - ik.Width * o) / 2, y + (DH - ik.Height * o) / 2, ik.Width * o, ik.Height * o); x += ib + Tema.D(10); }
            Tema.Yaz(g, a[0], Tema.F(14, true), new Rectangle(x, y + Tema.D(6), Width - x - Tema.D(8), Tema.D(20)), Tema.Yazi);
            Tema.Yaz(g, a[1], Tema.F(12.5f), new Rectangle(x, y + Tema.D(26), Width - x - Tema.D(8), Tema.D(18)), Tema.Yazi); Tema.Yaz(g, a[2], Tema.F(12.5f), new Rectangle(x, y + Tema.D(44), Width - x - Tema.D(8), Tema.D(18)), Tema.Alt);
        }

        Rectangle Tutamak() { var a = L; int top = Oge.Count * RH, b = Math.Max(Tema.D(30), (int)((long)a.Height * a.Height / Math.Max(1, top))); return new Rectangle(Width - CG, a.Y + (int)((long)(a.Height - b) * kay / Math.Max(1, EnCok)), CG, b); }
        void Say(Dugum n)
        {
            n.SayimIstendi = true; string y0 = Yer; bool giz = Ayar.Acik("gizli", false);
            arka.Ekle(() => { if (Yer != y0) { n.SayimIstendi = false; return; } int k = 0, d = 0; foreach (var i in new DirectoryInfo(n.Yol).EnumerateFileSystemInfos()) if (giz || !Listele.Gizli(i.Attributes)) { if ((i.Attributes & FileAttributes.Directory) != 0) k++; else d++; } Post(() => { n.DosyaSay = d; n.KlasorSay = k; Invalidate(); }); });
        }
        public void SayimSifirla() { foreach (var n in Oge) { n.KlasorSay = -1; n.SayimIstendi = false; } }
        Bitmap Resim(Dugum n)
        {
            if (n.Tur == Tur.Grup) return Tema.Simge("c_settings", 36); if (n.Ikon != null) return n.Ikon;
            if (!n.IkonIstendi)
            {
                n.IkonIstendi = true; string u = n.Uzanti, y0 = Yer, k = n.Yol + "|" + n.Tarih.Ticks; bool res = n.Tur == Tur.Dosya && Ayar.Acik("kucukResim", true) && Array.IndexOf(resimli, u) >= 0;
                if (res) lock (kucuk) { Bitmap b; if (kucuk.TryGetValue(k, out b)) return n.Ikon = b; }
                if (res || n.Ozel) arka.Ekle(() => { if (Yer != y0) { n.IkonIstendi = false; return; } var r = res ? Kucuk.Al(n.Yol, Tema.D(40)) : Kabuk.Oz(n.Yol); if (r == null) return; if (res) lock (kucuk) { if (kucuk.Count > 600) kucuk.Clear(); kucuk[k] = r; } Post(() => { n.Ikon = r; Invalidate(); }); });
            }
            return Kabuk.Turu(n.Uzanti, n.KlasorMu).Ikon;
        }
        static readonly string[] resimli = "jpg jpeg png gif bmp webp heic tif tiff mp4 mkv avi mov webm 3gp m4v wmv".Split(' ');

        // ---------------------------------------------------------------- fare, sürükleme, klavye

        int Bul(Point p) { var a = L; if (!a.Contains(p) || p.X >= LG) return -1; int i = (p.Y - a.Y + kay) / RH; return i < Oge.Count ? i : -1; }
        string Sicak(Point p)
        {
            for (int i = 0; i < 3; i++) if (DugmeD(i).Contains(p)) return "d" + i; if (AdresD.Contains(p)) { var k = KirintiD(); for (int i = 0; i < k.Count; i++) if (k[i].Key.Contains(p)) return "k" + i; return "a"; }
            for (int i = 0; i < 4; i++) if (SutunD(i).Contains(p)) return "s" + i; return null;
        }
        protected override void OnGotFocus(EventArgs e) { base.OnGotFocus(e); if (Etkinlesti != null) Etkinlesti(); Invalidate(); }
        protected override void OnLostFocus(EventArgs e) { base.OnLostFocus(e); Invalidate(); }
        void Tek(int i) { Secim.Clear(); Odak = i < 0 ? null : Oge[i]; if (i >= 0) Secim.Add(Odak); capa = i; Bildir(); }
        void Aralik(int i) { if (capa < 0 || capa >= Oge.Count) capa = i; Secim.Clear(); for (int k = Math.Min(i, capa); k <= Math.Max(i, capa); k++) Secim.Add(Oge[k]); Odak = Oge[i]; Bildir(); }
        void Ac(Dugum n) { if (n.KlasorMu) Git(n.Yol); else if (n.Tur == Tur.Dosya) DosyaAc(n); }

        protected override void OnMouseDown(MouseEventArgs e)
        {
            base.OnMouseDown(e); Focus(); if (Etkinlesti != null) Etkinlesti(); surukle = null; tekSec = false;
            if (e.Button == MouseButtons.XButton1) { Geri(); return; } if (e.Button == MouseButtons.XButton2) { Ileri(); return; }
            string s = Sicak(e.Location);
            if (s != null)
            {
                if (e.Button != MouseButtons.Left) return; int k = s.Length > 1 ? s[1] - '0' : 0; if (s.Length > 2) k = k * 10 + s[2] - '0';
                if (s[0] == 'd') { if (k == 0) Geri(); else if (k == 1) Ileri(); else Yukari(); } else if (s[0] == 's') { if (Yer != PC && Yer != SON && Yer != COP) SiraSec(sutunId[k]); }
                else if (s[0] == 'k' && KirintiD()[k].Value.Key != Yer) Git(KirintiD()[k].Value.Key); else { var a = AdresD; adres.Text = GercekMi ? Yer : ""; adres.SetBounds(a.X + Tema.D(8), a.Y + (a.Height - adres.PreferredHeight) / 2, a.Width - Tema.D(14), adres.PreferredHeight); adres.Visible = true; adres.Focus(); adres.SelectAll(); }
                return;
            }
            if (EnCok > 0 && e.X >= Width - CG && L.Contains(e.Location)) { if (e.Button != MouseButtons.Left) return; var r = Tutamak(); cubukTut = true; cubukFark = r.Contains(e.Location) ? e.Y - r.Y : r.Height / 2; Kaydir(e.Y); return; }
            int i = Bul(e.Location); var n = i < 0 ? null : Oge[i]; if (!L.Contains(e.Location)) return;
            if (e.Button == MouseButtons.Right) { if (n == null) Tek(-1); else if (!Secim.Contains(n)) Tek(i); else Odak = n; MenuIste(n, PointToScreen(e.Location)); return; }
            if (e.Button != MouseButtons.Left) return; bool ctrl = (ModifierKeys & Keys.Control) != 0, sh = (ModifierKeys & Keys.Shift) != 0;
            if (n == null) { if (!ctrl && !sh) Tek(-1); return; }
            if (e.Clicks >= 2 && !ctrl && !sh) { Tek(i); Ac(n); return; }
            if (sh) Aralik(i); else if (ctrl) { if (!Secim.Remove(n)) Secim.Add(n); Odak = n; capa = i; Bildir(); } else if (Secim.Contains(n)) { tekSec = true; Odak = n; } else Tek(i);
            surukle = n; basim = e.Location;
        }
        protected override void OnMouseMove(MouseEventArgs e)
        {
            base.OnMouseMove(e); if (cubukTut) { Kaydir(e.Y); return; }
            if (surukle != null && e.Button == MouseButtons.Left && (Math.Abs(e.X - basim.X) > SystemInformation.DragSize.Width || Math.Abs(e.Y - basim.Y) > SystemInformation.DragSize.Height) && Secim.Contains(surukle))
            {
                surukle = null; tekSec = false; var l = Hedefler().Where(x => x.DosyaMi).Select(x => x.Yol).ToArray(); if (l.Length == 0) return; var c = new StringCollection(); c.AddRange(l); var d = new DataObject(); d.SetFileDropList(c);
                DoDragDrop(d, l.Any(Islem.Korunan) ? DragDropEffects.Copy : DragDropEffects.Copy | DragDropEffects.Move); yenile.Start(); return;
            }
            string s = Sicak(e.Location); int i = Bul(e.Location); if (i != uzeri || s != sicak) { uzeri = i; sicak = s; Invalidate(); }
        }
        protected override void OnMouseUp(MouseEventArgs e) { base.OnMouseUp(e); if (cubukTut) { cubukTut = false; Invalidate(); } if (tekSec && e.Button == MouseButtons.Left && Odak != null) Tek(Oge.IndexOf(Odak)); tekSec = false; surukle = null; }
        protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); uzeri = -1; sicak = null; Invalidate(); }
        protected override void OnMouseWheel(MouseEventArgs e) { base.OnMouseWheel(e); kay = Math.Max(0, Math.Min(EnCok, kay - e.Delta * RH * 3 / 120)); Invalidate(); }
        protected override void OnResize(EventArgs e) { base.OnResize(e); kay = Math.Max(0, Math.Min(kay, EnCok)); }
        void Kaydir(int y) { var r = Tutamak(); kay = (int)Math.Max(0, Math.Min(EnCok, (long)(y - L.Y - cubukFark) * EnCok / Math.Max(1, L.Height - r.Height))); Invalidate(); }

        string BirakYeri(DragEventArgs e, out int i) { i = Bul(PointToClient(new Point(e.X, e.Y))); if (i >= 0 && Oge[i].KlasorMu && Oge[i].Tur != Tur.Grup) return Oge[i].Yol; i = -1; return AcikKlasor(); }
        protected override void OnDragOver(DragEventArgs e)
        {
            int i; string h = BirakYeri(e, out i); e.Effect = DragDropEffects.None; var y = e.Data.GetData(DataFormats.FileDrop) as string[];
            if (h != null && y != null && y.Length > 0)
            {
                bool tasi = (e.KeyState & 8) != 0 ? false : (e.KeyState & 4) != 0 || string.Equals(Path.GetPathRoot(y[0]), Path.GetPathRoot(h), StringComparison.OrdinalIgnoreCase); if ((e.AllowedEffect & DragDropEffects.Move) == 0) tasi = false;
                if (Islem.Denetle(y, h, tasi) == null && (tasi || i >= 0 || !string.Equals(Path.GetDirectoryName(y[0]), h.TrimEnd('\\'), StringComparison.OrdinalIgnoreCase) || (e.KeyState & 8) != 0)) e.Effect = tasi ? DragDropEffects.Move : DragDropEffects.Copy;
            }
            if (e.Effect == DragDropEffects.None) i = -1; if (i != birakHedef) { birakHedef = i; Invalidate(); }
        }
        protected override void OnDragLeave(EventArgs e) { birakHedef = -1; Invalidate(); }
        protected override void OnDragDrop(DragEventArgs e) { int i; string h = BirakYeri(e, out i); birakHedef = -1; Invalidate(); var y = e.Data.GetData(DataFormats.FileDrop) as string[]; bool t = e.Effect == DragDropEffects.Move; if (h != null && y != null && e.Effect != DragDropEffects.None) { e.Effect = DragDropEffects.Copy; BeginInvoke(new Action(() => Birakildi(y, h, t))); } }

        protected override bool IsInputKey(Keys k) { switch (k & Keys.KeyCode) { case Keys.Up: case Keys.Down: case Keys.Left: case Keys.Right: case Keys.Enter: return true; } return base.IsInputKey(k); }
        protected override void OnKeyDown(KeyEventArgs e)
        {
            base.OnKeyDown(e); int i = Odak == null ? -1 : Oge.IndexOf(Odak), s = Math.Max(1, L.Height / RH - 1), y; e.Handled = true;
            if (e.Alt) { if (e.KeyCode == Keys.Left) Geri(); else if (e.KeyCode == Keys.Right) Ileri(); else if (e.KeyCode == Keys.Up) Yukari(); else e.Handled = false; return; }
            switch (e.KeyCode)
            {
                case Keys.Down: y = i + 1; break; case Keys.Up: y = i < 0 ? 0 : i - 1; break; case Keys.PageDown: y = i + s; break; case Keys.PageUp: y = i - s; break; case Keys.Home: y = 0; break; case Keys.End: y = Oge.Count - 1; break;
                case Keys.Back: Geri(); e.SuppressKeyPress = true; return;
                case Keys.Enter: e.SuppressKeyPress = true; if (Odak != null) Ac(Odak); return;
                case Keys.Space: if (e.Control && Odak != null) { e.SuppressKeyPress = true; if (!Secim.Remove(Odak)) Secim.Add(Odak); Bildir(); } else e.Handled = false; return;
                case Keys.Escape: e.SuppressKeyPress = true; Tek(-1); return;
                case Keys.Apps: MenuIste(Secim.Count == 0 ? null : Odak, PointToScreen(new Point(Tema.D(60), L.Y + Math.Max(0, i * RH - kay + RH)))); return;
                default: e.Handled = false; return;
            }
            if (Oge.Count == 0) return; y = Math.Max(0, Math.Min(Oge.Count - 1, y)); if (e.Shift) Aralik(y); else Tek(y); Gorunur(y);
        }
        /// Harf yazınca o harflerle başlayan öğeye gider.
        protected override void OnKeyPress(KeyPressEventArgs e)
        {
            base.OnKeyPress(e); if (char.IsControl(e.KeyChar) || Oge.Count == 0) return; bool yeni = (DateTime.UtcNow - araZaman).TotalSeconds > 1; araZaman = DateTime.UtcNow; ara_ = yeni ? "" + e.KeyChar : ara_ + e.KeyChar;
            int b = Odak == null ? 0 : Oge.IndexOf(Odak) + (yeni ? 1 : 0); for (int k = 0; k < Oge.Count; k++) { int i = (b + k) % Oge.Count; if (Oge[i].Baslik.StartsWith(ara_, StringComparison.CurrentCultureIgnoreCase)) { Tek(i); Gorunur(i); return; } }
        }
    }

    /// Soldaki menü: Hızlı erişim, Bu bilgisayar, diskler, Geri Dönüşüm Kutusu.
    sealed class SolMenu : Control
    {
        sealed class Satir { public string Yer, Ad; public Dugum N; public bool Bas, Sik; public Rectangle R; public Bitmap Ikon; public string Simge; public Func<bool> Acik; }
        public Func<string, bool> AgAcik = y => false; public const string WIFI = "wifi:", FTP = "ftp:";
        List<Satir> l = new List<Satir>(); int uzeri = -1, kay; public string Yer = ""; public event Action<string> Git; public event Action<string, bool, Point> MenuIste; static readonly Isci arka = new Isci(false); int nesil;
        public SolMenu() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); SetStyle(ControlStyles.Selectable, false); BackColor = Tema.KokSatir; Boyutlar.Degisti += () => Post(Invalidate); }
        void Post(Action a) { try { if (IsHandleCreated && !IsDisposed) BeginInvoke(a); } catch (InvalidOperationException) { } }
        public void Kur(List<string> sik)
        {
            int g = ++nesil;
            arka.Ekle(() =>
            {
                var y = new List<Satir> { new Satir { Bas = true, Ad = "Hızlı erişim", Simge = "star" } };
                foreach (var n in Listele.Yollar(sik)) y.Add(new Satir { Yer = n.Yol, Ad = n.Baslik, N = n, Sik = true, Ikon = (n.Ozel ? Kabuk.Oz(n.Yol) : null) ?? Kabuk.Turu("", true).Ikon });
                y.Add(new Satir { Yer = Panel.SON, Ad = "Son dosyalar", Simge = "clock" }); y.Add(new Satir { Bas = true, Yer = Panel.PC, Ad = "Bu bilgisayar", Simge = "sdcard" });
                foreach (var n in Listele.Diskler()) y.Add(new Satir { Yer = n.Yol, Ad = n.Baslik, N = n, Ikon = Kabuk.Oz(n.Yol) });
                y.Add(new Satir { Bas = true, Ad = "Telefonla paylaşım", Simge = "file_apk" }); y.Add(new Satir { Yer = WIFI, Ad = "WiFi paylaşımı", Simge = "t_wifi", Acik = () => AgAcik(WIFI) }); y.Add(new Satir { Yer = FTP, Ad = "FTP sunucusu", Simge = "ftp", Acik = () => AgAcik(FTP) });
                y.Add(new Satir { Bas = true, Yer = Panel.COP, Ad = "Geri Dönüşüm Kutusu", Simge = "t_delete" });
                Post(() => { if (g == nesil) { l = y; Invalidate(); } });
            });
        }
        public int SatirSay => l.Count;
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; int y = Tema.D(6) - kay, w = Width - 1; using (var p = new Pen(Tema.Cizgi)) g.DrawLine(p, w, 0, w, Height); bool boy = Ayar.Acik("klasorBoyut", true);
            for (int i = 0; i < l.Count; i++)
            {
                var s = l[i]; bool d = s.N != null && s.N.Tur == Tur.Disk; int h = Tema.D(d ? 46 : 28); if (s.Bas && i > 0) y += Tema.D(8); s.R = new Rectangle(0, y, w, h); bool ac = s.Yer != null && string.Equals(s.Yer, Yer, StringComparison.OrdinalIgnoreCase);
                if (ac || i == uzeri && s.Yer != null) using (var b = new SolidBrush(ac ? Tema.Secili : Tema.Alan)) g.FillRectangle(b, s.R); if (ac) using (var b = new SolidBrush(Tema.Vurgu)) g.FillRectangle(b, 0, y, Tema.D(3), h);
                int x = Tema.D(s.Bas ? 10 : 24), ib = Tema.D(18), sag = Tema.D(8); var r = new Rectangle(x, y + (Tema.D(28) - ib) / 2, ib, ib); g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                if (s.Ikon != null) g.DrawImage(s.Ikon, r); else if (s.Simge != null) g.DrawImageUnscaled(Tema.Simge(s.Simge, 18), r.Location); x += ib + Tema.D(7);
                if (s.Sik && boy) { string yol = s.Yer; Boyutlar.Iste(yol, () => true); string t = Panel.BoyutYaz(s.N); int tg = Tema.En(t, Tema.F(12)); Tema.Yaz(g, t, Tema.F(12), new Rectangle(w - tg - sag, y, tg + 2, h), Tema.Alt); sag += tg + Tema.D(6); }
                if (s.Acik != null) { bool ak = s.Acik(); string t = ak ? "Açık" : "Kapalı"; int tg = Tema.En(t, Tema.F(12)); Tema.Yaz(g, t, Tema.F(12, ak), new Rectangle(w - tg - sag, y, tg + 2, h), ak ? Color.FromArgb(0x66, 0xBB, 0x6A) : Tema.Alt); sag += tg + Tema.D(6); }
                Tema.Yaz(g, s.Ad, Tema.F(13.5f, s.Bas), new Rectangle(x, y, w - x - sag, Tema.D(28)), Tema.Yazi);
                if (d) { var c = new Rectangle(x, y + Tema.D(26), w - x - Tema.D(10), Tema.D(4)); float dol = s.N.Boyut > 0 ? 1f - (float)s.N.Bos / s.N.Boyut : 0; using (var b = new SolidBrush(Tema.Iz)) g.FillRectangle(b, c); c.Width = (int)(c.Width * dol); using (var b = new SolidBrush(dol > .9f ? Color.FromArgb(0xE5, 0x39, 0x35) : Tema.Vurgu)) g.FillRectangle(b, c); Tema.Yaz(g, Listele.BoyutYaz(s.N.Bos) + " boş / " + Listele.BoyutYaz(s.N.Boyut), Tema.F(11.5f), new Rectangle(x, y + Tema.D(30), w - x - Tema.D(6), Tema.D(15)), Tema.Alt); }
                y += h;
            }
            top = y + kay + Tema.D(6);
        }
        int top;
        int Bul(Point p) { return l.FindIndex(x => x.R.Contains(p)); }
        protected override void OnMouseMove(MouseEventArgs e) { int i = Bul(e.Location); if (i != uzeri) { uzeri = i; Invalidate(); } }
        protected override void OnMouseLeave(EventArgs e) { uzeri = -1; Invalidate(); }
        protected override void OnMouseWheel(MouseEventArgs e) { kay = Math.Max(0, Math.Min(Math.Max(0, top - Height), kay - e.Delta / 2)); Invalidate(); }
        protected override void OnMouseClick(MouseEventArgs e) { int i = Bul(e.Location); if (i < 0 || l[i].Yer == null) return; if (e.Button == MouseButtons.Left) Git(l[i].Yer); else if (e.Button == MouseButtons.Right) MenuIste(l[i].Yer, l[i].Sik, PointToScreen(e.Location)); }
    }

    /// Üstteki araç çubuğu.
    sealed class Serit : Control
    {
        public List<Oge> Ogeler = new List<Oge>(); int uzeri = -1; bool basili;
        public Serit() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); SetStyle(ControlStyles.Selectable, false); BackColor = Tema.Cubuk; }
        Rectangle D(int i) { int x = Tema.D(4); for (int k = 0; ; k++) { int w = Math.Max(Tema.D(54), Tema.En(Ogeler[k].Ad, Tema.F(12)) + Tema.D(16)); if (k == i) return new Rectangle(x, Tema.D(3), w, Height - Tema.D(6)); x += w; } }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; using (var b = new SolidBrush(basili ? Tema.Iz : Color.FromArgb(0x33, 0x33, 0x33)))
                for (int i = 0; i < Ogeler.Count; i++) { var r = D(i); if (i == uzeri) g.FillRectangle(b, r); int s = Tema.D(22); g.DrawImageUnscaled(Tema.Simge(Ogeler[i].Simge, 22), r.X + (r.Width - s) / 2, r.Y + Tema.D(5)); TextRenderer.DrawText(g, Ogeler[i].Ad, Tema.F(12), new Rectangle(r.X, r.Y + Tema.D(30), r.Width, Tema.D(18)), Tema.Yazi, TextFormatFlags.HorizontalCenter | TextFormatFlags.NoPrefix | TextFormatFlags.NoPadding | TextFormatFlags.SingleLine); }
            using (var p = new Pen(Tema.Cizgi)) g.DrawLine(p, 0, Height - 1, Width, Height - 1);
        }
        void Uz(Point p) { int i = -1; for (int k = 0; k < Ogeler.Count; k++) if (D(k).Contains(p)) i = k; if (i != uzeri) { uzeri = i; Invalidate(); } }
        protected override void OnMouseMove(MouseEventArgs e) { Uz(e.Location); }
        protected override void OnMouseLeave(EventArgs e) { uzeri = -1; basili = false; Invalidate(); }
        protected override void OnMouseDown(MouseEventArgs e) { Uz(e.Location); basili = e.Button == MouseButtons.Left; Invalidate(); }
        protected override void OnMouseUp(MouseEventArgs e) { bool b = basili; basili = false; Invalidate(); Uz(e.Location); if (b && uzeri >= 0) BeginInvoke(Ogeler[uzeri].Is); }
    }

    /// Alt bilgi çubuğu: yazı, ilerleme ve İptal.
    sealed class Durum : Control
    {
        string yazi = ""; float ilerle = -1; public Action Iptal; const string Ipucu = "F2 Ad değiştir    Ctrl+C Kopyala    Ctrl+V Yapıştır    F5 Yenile    Del Sil";
        public Durum() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); SetStyle(ControlStyles.Selectable, false); }
        public void Yaz(string s) { yazi = s; Invalidate(); }
        public void Ilerle(float f) { ilerle = f; Invalidate(); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; g.Clear(Tema.Cubuk); int b = Tema.D(12), ig = ilerle >= 0 ? Tema.D(70) : Tema.En(Ipucu, Tema.F(12)); if (ilerle < 0 && Width < ig * 2) ig = 0;
            Tema.Yaz(g, yazi, Tema.F(13), new Rectangle(b, 0, Width - ig - b * 3, Height), Tema.Yazi);
            if (ig > 0) Tema.Yaz(g, ilerle >= 0 ? "İptal" : Ipucu, ilerle >= 0 ? Tema.F(14) : Tema.F(12), new Rectangle(Width - ig - b, 0, ig, Height), ilerle >= 0 ? Color.FromArgb(0xFF, 0x7A, 0x7A) : Tema.Alt, TextFormatFlags.Right | TextFormatFlags.VerticalCenter);
            if (ilerle >= 0) using (var f = new SolidBrush(Tema.Vurgu)) g.FillRectangle(f, 0, 0, (int)(Width * Math.Min(1, ilerle)), Tema.D(3));
        }
        protected override void OnMouseMove(MouseEventArgs e) { Cursor = ilerle >= 0 && e.X > Width - Tema.D(90) ? Cursors.Hand : Cursors.Default; }
        protected override void OnMouseClick(MouseEventArgs e) { if (ilerle >= 0 && e.X > Width - Tema.D(90) && Iptal != null) Iptal(); }
    }
}
