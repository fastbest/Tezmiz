#if TESTLI
using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;

namespace Gravity
{
    /// GitHub'da, Windows üzerinde çalışan otomatik deneme. Yalnız -p:Testli=true derlemesine girer.
    static class Test
    {
        static readonly List<string> r = new List<string>(); static int kotu; static string cikti;
        static void T(string ad, bool ok, string ek = "") { r.Add((ok ? "TAMAM  " : "HATA   ") + ad + (ok ? "" : "  " + ek)); if (!ok) kotu++; }
        static void Yaz(string y, string s) { Directory.CreateDirectory(Path.GetDirectoryName(y)); File.WriteAllText(y, s); }
        static void Bekle(int ms, Func<bool> k = null) { var s = DateTime.UtcNow; while ((DateTime.UtcNow - s).TotalMilliseconds < ms && (k == null || !k())) { Application.DoEvents(); Thread.Sleep(15); } }
        static void Cek(string ad) { Bekle(500); var e = Screen.PrimaryScreen.Bounds; using (var b = new Bitmap(e.Width, e.Height)) { using (var g = Graphics.FromImage(b)) g.CopyFromScreen(0, 0, 0, 0, e.Size); b.Save(Path.Combine(cikti, ad + ".png")); } }
        static void Cagir(object o, string m, params object[] a) { o.GetType().GetMethod(m, BindingFlags.Instance | BindingFlags.NonPublic | BindingFlags.Public).Invoke(o, a); }

        public static int Calistir(string c)
        {
            cikti = Path.GetFullPath(c); Directory.CreateDirectory(cikti);
            try { Cekirdek(); Ag(); Arayuz(); } catch (Exception e) { T("beklenmeyen hata", false, e.ToString()); }
            r.Add(kotu == 0 ? "HEPSİ TAMAM" : kotu + " HATA"); File.WriteAllLines(Path.Combine(cikti, "sonuc.txt"), r); return kotu == 0 ? 0 : 1;
        }
        static string k0;
        static void Cekirdek()
        {
            string k = k0 = Path.Combine(@"C:\", "gm-" + Guid.NewGuid().ToString("N").Substring(0, 6)); var h = IntPtr.Zero; Action<float> il = f => { }; var t = CancellationToken.None;
            Yaz(k + @"\a\şiir ğü.txt", "merhaba"); Yaz(k + @"\a\alt\iki.txt", "iki"); Yaz(k + @"\a\dosya10.txt", "x"); Yaz(k + @"\a\dosya2.txt", "xyz"); Directory.CreateDirectory(k + @"\a\boş"); Directory.CreateDirectory(k + @"\b");
            var l = Listele.Oku(k + @"\a", false); Listele.Sirala(l, "ad", false, true);
            T("sıralama: klasör önce, sayı sırası", string.Join(",", l.Select(x => x.Ad)) == "alt,boş,dosya2.txt,dosya10.txt,şiir ğü.txt", string.Join(",", l.Select(x => x.Ad)));
            T("kopyala", Islem.Kopyala(h, new[] { k + @"\a" }, k + @"\b", true) == null && File.ReadAllText(k + @"\b\a\alt\iki.txt") == "iki");
            T("aynı klasöre kopya üzerine yazmaz", Islem.Kopyala(h, new[] { k + @"\a\dosya2.txt" }, k + @"\a", true) == null && Directory.GetFiles(k + @"\a").Length == 4 && File.ReadAllText(k + @"\a\dosya2.txt") == "xyz");
            T("kendi içine kopyalama engeli", !string.IsNullOrEmpty(Islem.Kopyala(h, new[] { k + @"\a" }, k + @"\a\alt", true)));
            T("benzer adlı klasör engellenmez", Islem.Denetle(new[] { k + @"\a" }, k + @"\ab", false) == null);
            T("taşı", Islem.Tasi(h, new[] { k + @"\b\a\alt" }, k + @"\b", true) == null && File.Exists(k + @"\b\alt\iki.txt") && !Directory.Exists(k + @"\b\a\alt"));
            T("ad değiştir", Islem.AdDegistir(k + @"\b\alt", "yeni ad") == null && Directory.Exists(k + @"\b\yeni ad")); T("yalnız harf büyüklüğü", Islem.AdDegistir(k + @"\b\yeni ad", "YENİ AD") == null || Islem.AdDegistir(k + @"\b\yeni ad", "Yeni ad") == null);
            T("var olan ada engel", Islem.AdDegistir(k + @"\a\dosya2.txt", "dosya10.txt") != null && File.ReadAllText(k + @"\a\dosya2.txt") == "xyz"); T("geçersiz ad", Islem.AdHatasi("a:b") != null && Islem.AdHatasi("..") != null && Islem.AdHatasi("a.txt") == null);
            T("toplu ad kalıbı", Islem.Kalip("* #", k + @"\a\dosya2.txt", 3, 2) == "dosya2 03.txt");
            string z = k + @"\t.zip"; T("zip yap", Islem.ZipYap(new[] { k + @"\a" }, z, il, t).Count == 0 && File.Exists(z)); Islem.ZipAc(z, k + @"\c", il, t);
            T("zip aç: Türkçe ad ve boş klasör", File.ReadAllText(k + @"\c\a\şiir ğü.txt") == "merhaba" && Directory.Exists(k + @"\c\a\boş"));
            string kz = k + @"\kotu.zip"; using (var a = ZipFile.Open(kz, ZipArchiveMode.Create)) using (var w = new StreamWriter(a.CreateEntry("../../kacak.txt").Open())) w.Write("x");
            bool red = false; try { Islem.ZipAc(kz, k + @"\d", il, t); } catch (InvalidDataException) { red = true; } T("kötü zip dışarı yazamaz", red && !Directory.Exists(k + @"\d") && !File.Exists(Path.Combine(Path.GetDirectoryName(k), "kacak.txt")));
            var ip = new CancellationTokenSource(); ip.Cancel(); bool ipt = false; try { Islem.ZipYap(new[] { k + @"\a" }, k + @"\i.zip", il, ip.Token); } catch (OperationCanceledException) { ipt = true; } T("iptal yarım dosya bırakmaz", ipt && !File.Exists(k + @"\i.zip") && !File.Exists(k + @"\i.zip.yarim"));
            var hs = Islem.Hash(k + @"\a\alt\iki.txt", il, t); T("hash", hs[0] == BitConverter.ToString(System.Security.Cryptography.MD5.Create().ComputeHash(System.Text.Encoding.UTF8.GetBytes("iki"))).Replace("-", "").ToLowerInvariant() && hs[2].Length == 64);
            T("ara", Islem.Ara(k, "ŞİİR", false, 100, t).Count >= 1 || Islem.Ara(k, "şiir", false, 100, t).Count == 3); T("ara sınırı", Islem.Ara(k, "txt", false, 2, t).Count == 2);
            T("korunan yerler", Islem.Korunan(@"C:\") && Islem.Korunan(@"C:\Windows\System32") && Islem.Korunan(@"C:\Users") && Islem.Korunan(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile)) && Kabuk.Bilinen.All(Islem.Korunan) && !Islem.Korunan(k));
            var bo = Boyutlar.Hesapla(k + @"\a", () => true); T("klasör boyutu", bo.B == new DirectoryInfo(k + @"\a").GetFiles("*", SearchOption.AllDirectories).Sum(x => x.Length) && bo.K == 2 && bo.D == 5 && bo.Bitti, bo.B + " " + bo.K + " " + bo.D);
            string cs = k + @"\b\cop-" + Path.GetFileName(k) + ".txt"; Yaz(cs, "geri gel"); T("sil: çöp kutusuna", Islem.Sil(h, new[] { cs }, true) == null && !File.Exists(cs));
            var cp = Listele.Cop(); var cn = cp.FirstOrDefault(x => string.Equals(x.Yer, k + @"\b", StringComparison.OrdinalIgnoreCase)); T("çöp kutusunda görünüyor", cn != null, string.Join(";", cp.Select(x => x.Ad + "<" + x.Yer)));
            if (cn != null) { Islem.GeriYukle(new[] { cn.Yol }); Bekle(5000, () => File.Exists(cs)); T("çöpten geri yükle", File.Exists(cs) && File.ReadAllText(cs) == "geri gel"); }
            Ayar.Klasor = k + @"\ayar"; Ayar.Yaz("x", "a=b"); Ayar.Yaz("y", new[] { "1", "2" }); Ayar.Yukle(); T("ayarlar kalıcı", Ayar.Al("x") == "a=b" && Ayar.Liste("y").Count == 2);
        }
        /// Pencere iş parçacığı beklerken de cevap versin (gerçek programdaki gibi).
        static string Arkada(Func<string> f) { string c = null; Exception h = null; var t = new Thread(() => { try { c = f(); } catch (Exception e) { h = e; } }) { IsBackground = true }; t.Start(); while (t.IsAlive) { Application.DoEvents(); Thread.Sleep(5); } if (h != null) throw new Exception(h.Message, h); return c; }
        static string Al(string url, string kip = "GET", byte[] g = null, string aralik = null) { return Arkada(() => Al_(url, kip, g, aralik)); }
        static string Ftp(string url, string kip, string parola, byte[] g = null, string yeni = null) { return Arkada(() => Ftp_(url, kip, parola, g, yeni)); }
        static string Al_(string url, string kip, byte[] g, string aralik)
        {
            var w = (System.Net.HttpWebRequest)System.Net.WebRequest.Create(url); w.Method = kip; w.Timeout = 15000; w.AllowAutoRedirect = false; w.Proxy = null; if (aralik != null) w.AddRange(2, 3); if (g != null) { w.ContentLength = g.Length; using (var s = w.GetRequestStream()) s.Write(g, 0, g.Length); }
            try { using (var r = (System.Net.HttpWebResponse)w.GetResponse()) using (var o = new StreamReader(r.GetResponseStream())) return (int)r.StatusCode + "|" + o.ReadToEnd(); } catch (System.Net.WebException e) when (e.Response != null) { using (var o = new StreamReader(e.Response.GetResponseStream())) return (int)((System.Net.HttpWebResponse)e.Response).StatusCode + "|" + o.ReadToEnd(); }
        }
        static string Ftp_(string url, string kip, string parola, byte[] g, string yeni)
        {
            var w = (System.Net.FtpWebRequest)System.Net.WebRequest.Create(url); w.Method = kip; w.Credentials = new System.Net.NetworkCredential("kart", parola); w.UsePassive = true; w.KeepAlive = false; w.Proxy = null; w.Timeout = 15000; if (yeni != null) w.RenameTo = yeni; 
            try { if (g != null) using (var s = w.GetRequestStream()) s.Write(g, 0, g.Length); using (var r = (System.Net.FtpWebResponse)w.GetResponse()) using (var o = new StreamReader(r.GetResponseStream())) return o.ReadToEnd(); } catch (System.Net.WebException e) { return "HATA " + (int)((System.Net.FtpWebResponse)e.Response).StatusCode; }
        }
        static void Ag()
        {
            string k = k0, d = k + @"\ag\Paylaş"; Yaz(d + @"\alt\iki.txt", "0123456789"); Yaz(k + @"\ag\gizli.txt", "x"); Yaz(d + @"\sakli.txt", "x"); File.SetAttributes(d + @"\sakli.txt", FileAttributes.Hidden); Ayar.Yaz("paylas", new[] { d }); var utf = System.Text.Encoding.UTF8;
            T("paylaşılabilir yer", !Paylasim.Uygun(@"C:\") && !Paylasim.Uygun(@"C:\Windows") && !Paylasim.Uygun(@"C:\Windows\Temp") && !Paylasim.Uygun(@"C:\Program Files") && Paylasim.Uygun(d) && Kabuk.Bilinen.All(Paylasim.Uygun));
            bool izin = false; string kim = null; var w = new WifiSunucu("123456", (a, i) => { kim = a + "/" + i; return izin; }); string u = "http://127.0.0.1:" + w.Port + "/", q = "?k=123456&p=" + Uri.EscapeDataString("Paylaş"), h = Uri.EscapeDataString("Paylaş");
            T("wifi: tanışma", Al(u + "hello") == "200|hujjat"); T("wifi: izin reddi", Al(u + "pair?n=Tel%201&i=ab") == "403|reddedildi" && kim == "Tel 1/ab"); izin = true; T("wifi: izin verince kod", Al(u + "pair?n=T&i=ab") == "200|123456");
            T("wifi: kodsuz liste yok", Al(u + "ls").Contains("Telefonda görünen kodu girin") && !Al(u + "ls").Contains("Paylaş")); T("wifi: kök", Al(u + "ls?k=123456&p=").StartsWith("200|d\tPaylaş\t0\t"));
            string l = Al(u + "ls" + q); T("wifi: liste, gizli dosya yok", l.Contains("d\talt\t0\t") && !l.Contains("sakli"), l); T("wifi: indir", Al(u + "get" + q + "/alt/iki.txt") == "200|0123456789"); T("wifi: parça indir", Al(u + "get" + q + "/alt/iki.txt", "GET", null, "x") == "206|23");
            T("wifi: dışarı çıkılamaz", new[] { "/../gizli.txt", "/..%5Cgizli.txt", "/C:%5CWindows%5Cwin.ini", "/alt/../../gizli.txt", "/iki.txt:x", "/nul" }.All(x => Al(u + "get" + q + x).StartsWith("400|"))); T("wifi: paylaşılmayan kök yok", Al(u + "get?k=123456&p=gizli.txt").StartsWith("400|"));
            var buyuk = new byte[5000000]; new Random(1).NextBytes(buyuk); T("wifi: gönder (Türkçe ad)", Al(u + "put" + q + "&n=" + Uri.EscapeDataString("şiir ğ.bin"), "PUT", buyuk) == "200|şiir ğ.bin" && File.ReadAllBytes(d + @"\şiir ğ.bin").SequenceEqual(buyuk));
            T("wifi: aynı ad üzerine yazmaz", Al(u + "put" + q + "&n=" + Uri.EscapeDataString("şiir ğ.bin"), "PUT", utf.GetBytes("kisa")) == "200|şiir ğ (2).bin" && new FileInfo(d + @"\şiir ğ.bin").Length == 5000000); T("wifi: kötü ad", Al(u + "put" + q + "&n=..%5Cx", "PUT", new byte[3]).StartsWith("400|") && Al(u + "put?k=123456&p=&n=x", "PUT", new byte[3]).StartsWith("400|"));
            using (var c = new System.Net.Sockets.TcpClient("127.0.0.1", w.Port)) { var b = utf.GetBytes("PUT /put" + q + "&n=yarim.bin HTTP/1.1\r\nContent-Length: 1000\r\n\r\nabc"); c.GetStream().Write(b, 0, b.Length); Thread.Sleep(400); } Bekle(3000, () => !Directory.GetFiles(d).Any(x => x.EndsWith(Paylasim.YARIM))); T("wifi: yarım kalan iz bırakmaz", !File.Exists(d + @"\yarim.bin") && !Directory.GetFiles(d).Any(x => x.EndsWith(Paylasim.YARIM)));
            T("wifi: klasör yap", Al(u + "mkdir" + q + "&n=yeni").StartsWith("303|") && Directory.Exists(d + @"\yeni")); T("wifi: taşı", Al(u + "mv?k=123456&p=" + h + "/alt/iki.txt&to=" + h + "/yeni/uc.txt") == "200|ok" && File.Exists(d + @"\yeni\uc.txt")); T("wifi: sil çöpe gider", Al(u + "rm" + q + "/yeni") == "200|ok" && !Directory.Exists(d + @"\yeni") && Listele.Cop().Any(x => x.Yer == d), string.Join(";", Listele.Cop().Select(x => x.Yer)));
            T("wifi: paylaşım kökü silinemez", Al(u + "rm" + q).StartsWith("400|") && Directory.Exists(d)); string sy = Al(u + q); T("wifi: tarayıcı sayfası", sy.Contains("/get?p=") && sy.Contains("Gönder")); T("wifi: sesli arama meşgul", Al(u + "call?k=123456&port=1").StartsWith("486|"));
            Bekle(4000, () => w.Duyurulan.Durum != -1); r.Add("BİLGİ  ağda duyuru durumu: " + w.Duyurulan.Durum + "  adres: " + AgBilgi.Adres()); r.Add("BİLGİ  mDNS cevabı: " + Mdns());
            for (int i = 0; i < 8; i++) Al(u + "ls?k=99999" + i); T("wifi: çok yanlış kod engellenir", Al(u + "ls?k=123456").StartsWith("429|")); w.Durdur(); bool kapali = false; try { using (new System.Net.Sockets.TcpClient("127.0.0.1", w.Port)) { } } catch (System.Net.Sockets.SocketException) { kapali = true; } T("wifi: kapanınca erişim yok", kapali);

            var f = new FtpSunucu("4321"); string t = "ftp://127.0.0.1:" + f.Port + "/", y = t + h; T("ftp: yanlış parola", Ftp(t, "NLST", "0000").StartsWith("HATA 530")); T("ftp: kök", Ftp(t, "NLST", "4321").Trim() == "Paylaş", Ftp(t, "NLST", "4321"));
            T("ftp: gönder", Ftp(y + "/a.bin", "STOR", "4321", buyuk) != null && File.ReadAllBytes(d + @"\a.bin").SequenceEqual(buyuk)); T("ftp: liste", Ftp(y + "/", "LIST", "4321").Contains("5000000")); T("ftp: boyut", new FileInfo(d + @"\a.bin").Length == 5000000 && Ftp(y + "/yok.bin", "SIZE", "4321") == "HATA 550");
            Ftp(y + "/k.txt", "STOR", "4321", utf.GetBytes("merhaba")); T("ftp: indir", Ftp(y + "/k.txt", "RETR", "4321") == "merhaba"); Ftp(y + "/k.txt", "RENAME", "4321", null, "m.txt"); T("ftp: ad değiştir", File.Exists(d + @"\m.txt")); Ftp(y + "/m.txt", "DELE", "4321"); T("ftp: sil", !File.Exists(d + @"\m.txt"));
            Ftp(y + "/kl", "MKD", "4321"); T("ftp: klasör", Directory.Exists(d + @"\kl")); T("ftp: dışarı çıkılamaz", Ftp(y + "/%2E%2E/%2E%2E/gizli.txt", "RETR", "4321").StartsWith("HATA") && Ftp(t + "x.txt", "STOR", "4321", new byte[2]).StartsWith("HATA") ); f.Durdur(); Ayar.Yaz("paylas", string.Join("|", Kabuk.Bilinen));
        }
        /// Telefonun sorduğu gibi ağa "_hujjatboss._tcp" sorar.
        static string Mdns()
        {
            try
            {
                using (var c = new System.Net.Sockets.UdpClient { ExclusiveAddressUse = false })
                {
                    c.Client.SetSocketOption(System.Net.Sockets.SocketOptionLevel.Socket, System.Net.Sockets.SocketOptionName.ReuseAddress, true); c.Client.Bind(new System.Net.IPEndPoint(System.Net.IPAddress.Any, 5353)); c.JoinMulticastGroup(System.Net.IPAddress.Parse("224.0.0.251"), System.Net.IPAddress.Parse(AgBilgi.Adres()));
                    var b = new List<byte> { 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0 }; foreach (var x in new[] { "_hujjatboss", "_tcp", "local" }) { b.Add((byte)x.Length); b.AddRange(System.Text.Encoding.ASCII.GetBytes(x)); } b.AddRange(new byte[] { 0, 0, 12, 0, 1 });
                    c.Client.ReceiveTimeout = 4000; c.Send(b.ToArray(), b.Count, "224.0.0.251", 5353); System.Net.IPEndPoint e = null; var son = DateTime.UtcNow.AddSeconds(6); int say = 0; while (DateTime.UtcNow < son) { var g = c.Receive(ref e); say++; if (g.Length > 2 && (g[2] & 0x80) != 0 && System.Text.Encoding.ASCII.GetString(g).IndexOf(Environment.MachineName, StringComparison.OrdinalIgnoreCase) >= 0) return "bilgisayar bulundu (" + e + ", " + g.Length + " bayt)"; } return say + " paket geldi, cevap yok";
                }
            }
            catch (Exception e) { return e.Message; }
        }
        static void Arayuz()
        {
            string k = k0; using (var b = new Bitmap(640, 480)) { using (var g = Graphics.FromImage(b)) g.Clear(Color.SeaGreen); b.Save(k + @"\a\resim.jpg", System.Drawing.Imaging.ImageFormat.Jpeg); }
            Yaz(k + @"\a\ozel\desktop.ini", "[.ShellClassInfo]\r\nLocalizedResourceName=Benim Adim\r\n"); File.SetAttributes(k + @"\a\ozel\desktop.ini", FileAttributes.Hidden | FileAttributes.System); new DirectoryInfo(k + @"\a\ozel").Attributes |= FileAttributes.ReadOnly; File.WriteAllBytes(k + @"\a\alt\buyuk.bin", new byte[3000000]); File.Copy(Application.ExecutablePath, k + @"\a\program.exe");
            Ayar.Yaz("yol0", k + @"\a"); Ayar.Yaz("yol1", k + @"\b"); Ayar.Yaz("buyuk", false); Exception yak = null; Application.ThreadException += (s, e) => yak = e.Exception;
            var f = new AnaForm(); f.Show(); f.Activate(); var p = f.P[0]; var q = f.P[1];
            Bekle(8000, () => p.Oge.Count > 4 && q.Oge.Count > 0); T("açılışta son klasörler", p.AcikKlasor() == k + @"\a" && q.AcikKlasor() == k + @"\b" && p.Oge.Count > 4);
            T("Windows'un klasör adı", p.Oge.Any(x => x.Ad == "ozel" && x.Baslik == "Benim Adim"), string.Join(",", p.Oge.Select(x => x.Baslik)));
            Bekle(8000, () => { var b = Boyutlar.Al(k + @"\a\alt"); return b != null && b.Bitti; }); T("girmeden klasör boyutu", Panel.BoyutYaz(p.Oge.First(x => x.Ad == "alt")).StartsWith("2"), Panel.BoyutYaz(p.Oge.First(x => x.Ad == "alt")));
            var n = p.Oge.First(x => x.Ad == "alt"); p.Secim.Clear(); p.Secim.Add(n); p.Odak = n; p.Invalidate(); Bekle(1200); T("içindeki sayılar", n.KlasorSay == 0 && n.DosyaSay == 2, n.Icerik); r.Add("BİLGİ  " + string.Join(" | ", p.AyrintiYaz())); Cek("1-ana");
            var boy = f.Size; f.WindowState = FormWindowState.Minimized; Bekle(400); f.WindowState = FormWindowState.Normal; Bekle(400); T("küçült / geri aç boyutu bozmaz", f.Size == boy, boy + " -> " + f.Size);
            p.Git(k + @"\a\alt"); Bekle(3000, () => p.Oge.Any(x => x.Ad == "iki.txt")); T("klasöre gir", p.Oge.Count == 2 && p.Secim.Count == 0); p.Geri(); Bekle(3000, () => p.Oge.Count > 4); T("geri: çıkılan klasör seçili", p.Yer == k + @"\a" && p.Secim.Count == 1 && p.Secim.First().Ad == "alt");
            p.Ileri(); Bekle(3000, () => p.Oge.Any(x => x.Ad == "iki.txt")); T("ileri", p.Yer == k + @"\a\alt"); p.Yukari(); Bekle(3000, () => p.Oge.Count > 4); T("yukarı", p.Yer == k + @"\a");
            p.SiraSec("boyut"); T("boyuta göre: en büyük klasör üstte", p.Oge[0].Ad == "alt", string.Join(",", p.Oge.Select(x => x.Ad))); p.SiraSec("ad"); T("ada göre", string.Join(",", p.Oge.Where(x => x.Tur == Tur.Dosya).Take(3).Select(x => x.Ad)).StartsWith("dosya2"), string.Join(",", p.Oge.Select(x => x.Ad)));
            n = p.Oge.First(x => x.Ad == "dosya10.txt"); p.Secim.Clear(); p.Secim.Add(n); File.Delete(n.Yol); Bekle(6000, () => p.Secim.Count == 0); T("silinen dosya kendiliğinden listeden düşer", p.Secim.Count == 0 && !p.Oge.Any(x => x.Ad == "dosya10.txt"));
            n = p.Oge.First(x => x.Ad == "resim.jpg"); p.Secim.Clear(); p.Secim.Add(n); p.Odak = n; p.Invalidate(); Cagir(f, "OgeMenusu", n, f.PointToScreen(new Point(400, 170))); Cek("2-menu"); Menuler.Son.Close(); Bekle(200);
            Cagir(f, "Pano", false); q.Focus(); Bekle(100); Cagir(f, "Yapistir"); Bekle(8000, () => File.Exists(k + @"\b\resim.jpg")); T("pano ile kopyala-yapıştır", File.Exists(k + @"\b\resim.jpg") && File.Exists(k + @"\a\resim.jpg")); Bekle(1500);
            Cagir(f, "Birakildi", new[] { k + @"\b\resim.jpg" }, k + @"\a\alt", true); Bekle(8000, () => File.Exists(k + @"\a\alt\resim.jpg")); T("sürükleyip taşıma", File.Exists(k + @"\a\alt\resim.jpg") && !File.Exists(k + @"\b\resim.jpg")); Bekle(1500);
            p.AramaGoster("txt", k, Listele.Yollar(Islem.Ara(k, "txt", false, 50, CancellationToken.None))); T("arama sonucu", p.Oge.Count > 3 && p.AcikKlasor() == null && p.Oge.All(x => x.Yer != null)); p.Geri(); Bekle(2000, () => p.Yer == k + @"\a" && p.Oge.Count > 3); T("aramadan geri", p.Yer == k + @"\a");
            p.Git(Panel.PC); q.Git(Panel.COP); Bekle(4000, () => p.Oge.Count > 1); T("bu bilgisayar: diskler", p.Oge.Any(x => x.Tur == Tur.Disk && x.Boyut > 0)); f.WindowState = FormWindowState.Maximized; Bekle(2500); Cek("3-bilgisayar");
            q.Git(@"C:\"); Bekle(8000, () => q.Oge.Any(x => x.Tur == Tur.Grup)); var gp = q.Oge.Last();
            T("sistem klasörleri tek satırda, en altta", gp.Tur == Tur.Grup && gp.Alt.Contains(@"C:\Windows") && !q.Oge.Any(x => x.Ad == "Windows" || x.Ad == "Program Files") && q.Oge.Any(x => x.Ad == "Users") && q.Oge.Any(x => x.Yol == k), string.Join(",", q.Oge.Select(x => x.Ad)));
            q.SiraSec("boyut"); bool alt1 = q.Oge.Last().Tur == Tur.Grup; q.SiraSec("boyut"); T("sıralama değişse de en altta", alt1 && q.Oge.Last().Tur == Tur.Grup); q.SiraSec("ad");
            q.TumunuSec(); T("tümünü seç sistem satırını almaz", q.Secim.Count == q.Oge.Count - 1); q.Secim.Clear(); q.Git(gp.Yol); Bekle(5000, () => q.Oge.Any(x => x.Ad == "Windows")); T("sistem satırı açılır", q.Oge.Any(x => x.Ad == "Windows") && q.Oge.All(x => x.Yol != k) && q.AcikKlasor() == null); Bekle(800); Cek("8-sistem");
            q.Git(@"C:\Windows"); Bekle(5000, () => q.Oge.Count > 10); q.Yukari(); Bekle(5000, () => q.Secim.Count == 1); T("Windows'tan yukarı", q.Yer == gp.Yol && q.Secim.First().Ad == "Windows"); q.Yukari(); Bekle(5000, () => q.Secim.Count == 1); T("gruptan yukarı", q.Yer == @"C:\" && q.Secim.First().Tur == Tur.Grup);
            T("çökme kaydı sistemden sayılır", Listele.SistemMi(@"C:\DUMP0bb8.tmp") && !Listele.SistemMi(@"C:\Dump notlari.tmp") && !Listele.SistemMi(@"C:\Download"));
            T("ayrı tutulan yer hâlâ korunuyor", Islem.Korunan(@"C:\Program Files") && Islem.Korunan(@"C:\Windows")); Bekle(15000, () => q.Oge.Count > 3 && Boyutlar.Al(q.Oge.First(x => x.KlasorMu).Yol) != null); Bekle(3000); Cek("4-c-diski");
            p.Git(@"C:\Windows\System32"); var bas = DateTime.UtcNow; Bekle(15000, () => p.Oge.Count > 1000); r.Add("BİLGİ  System32 (" + p.Oge.Count + " öğe) " + (DateTime.UtcNow - bas).TotalMilliseconds.ToString("0") + " ms"); Bekle(2500); Cek("5-cok-dosya");
            var z = new System.Windows.Forms.Timer { Interval = 1500 }; int adim = 0; z.Tick += (s, e) => { if (adim++ == 0) { Cek(Application.OpenForms.Cast<Form>().Any(x => x.Text.StartsWith("Bağlantı")) ? "10-istek" : "9-wifi"); foreach (Form x in Application.OpenForms.Cast<Form>().ToList()) if (x is Soru) x.Close(); } }; z.Start();
            Cagir(f, "WifiAc"); T("wifi açıldı, pencere kapanınca çalışıyor", f.GetType().GetField("wifi", BindingFlags.NonPublic | BindingFlags.Instance).GetValue(f) != null); adim = 0; bool cevap = true; var th = new Thread(() => cevap = (bool)f.GetType().GetMethod("Eslestir", BindingFlags.NonPublic | BindingFlags.Instance).Invoke(f, new object[] { "Samsung A54", "abcdef123456" })) { IsBackground = true }; th.Start();
            Bekle(6000, () => !th.IsAlive); T("istek penceresi kapanınca izin yok", !th.IsAlive && !cevap); z.Stop(); Cagir(f, "WifiKapat");
            p.Git(k + @"\a"); Bekle(2000); q.Visible = false; p.SetBounds(p.Left, p.Top, 568, p.Height); p.BringToFront(); Bekle(1200); Cek("6-genis"); p.Git(Panel.PC); Bekle(1500); Cek("7-genis-pc"); p.Git(@"C:\Windows\System32"); Bekle(500);
            T("arayüzde hata yok", yak == null, "" + yak); f.Close(); T("kapanış klasörü kaydeder", Ayar.Al("yol0").EndsWith("System32", StringComparison.OrdinalIgnoreCase)); new DirectoryInfo(k + @"\a\ozel").Attributes &= ~FileAttributes.ReadOnly; Directory.Delete(k, true);
        }
    }
}
#endif
