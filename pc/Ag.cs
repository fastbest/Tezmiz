using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;

namespace Gravity
{
    /// Ağda görünen klasörler. Diskin tamamı değil, yalnız seçilen klasörler paylaşılır.
    static class Paylasim
    {
        public static List<string> Yollar() { return Ayar.Liste("paylas", string.Join("|", Kabuk.Bilinen)).Where(Directory.Exists).ToList(); }
        public static bool Uygun(string y) { return y.TrimEnd('\\').Length > 2 ? !Listele.SistemMi(y) && !Uc(y).StartsWith(Uc(Environment.GetFolderPath(Environment.SpecialFolder.Windows)), StringComparison.OrdinalIgnoreCase) : !Environment.GetFolderPath(Environment.SpecialFolder.Windows).StartsWith(y.Substring(0, 2), StringComparison.OrdinalIgnoreCase); }
        static string Uc(string s) { return s.TrimEnd('\\') + "\\"; }
        static Dictionary<string, string> kok = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        /// Görünen ad -> gerçek klasör
        public static void Kur()
        {
            var d = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (var y in Yollar())
            {
                string ad = y.TrimEnd('\\').Length <= 2 ? "Disk " + y[0] : Kabuk.Ad(y, Path.GetFileName(y.TrimEnd('\\'))); if (Islem.AdHatasi(ad) != null) ad = "Klasör";
                string a = ad; for (int i = 2; d.ContainsKey(a); i++) a = ad + " (" + i + ")"; d[a] = y;
            }
            kok = d;
        }
        public static IEnumerable<string> Adlar => kok.Keys;

        static readonly Regex aygit = new Regex(@"^(con|prn|aux|nul|com\d|lpt\d|conin\$|conout\$)(\.|$)", RegexOptions.IgnoreCase);
        /// "Belgeler/a/b" -> gerçek yol. Boş yol = kök (null döner). Paylaşılan klasörün dışına çıkılamaz.
        public static string Coz(string p, out bool paylasimKoku)
        {
            paylasimKoku = false; var b = (p ?? "").Replace('\\', '/').Split('/').Where(x => x.Length > 0 && x != ".").ToList(); if (b.Count == 0) return null;
            foreach (var x in b) if (x == ".." || Islem.AdHatasi(x) != null || aygit.IsMatch(x)) throw new IOException("izin yok");
            string k; if (!kok.TryGetValue(b[0], out k)) throw new IOException("klasör yok"); paylasimKoku = b.Count == 1;
            string y = Path.GetFullPath(b.Count == 1 ? k : Path.Combine(k, string.Join("\\", b.Skip(1)))); if (!Uc(y).StartsWith(Uc(Path.GetFullPath(k)), StringComparison.OrdinalIgnoreCase)) throw new IOException("izin yok"); return y;
        }
        public static string Coz(string p) { bool k; return Coz(p, out k); }

        public sealed class Oge { public bool Klasor; public string Ad; public long Boyut; public DateTime Utc; }
        public static List<Oge> Listele_(string p)
        {
            string y = Coz(p); if (y == null) return kok.Select(x => new Oge { Klasor = true, Ad = x.Key, Utc = Directory.GetLastWriteTimeUtc(x.Value) }).ToList();
            var l = new List<Oge>(); foreach (var i in new DirectoryInfo(y).EnumerateFileSystemInfos()) { if (Listele.Gizli(i.Attributes) || i.Name.EndsWith(YARIM)) continue; bool k = (i.Attributes & FileAttributes.Directory) != 0; l.Add(new Oge { Klasor = k, Ad = i.Name, Boyut = k ? 0 : ((FileInfo)i).Length, Utc = i.LastWriteTimeUtc }); }
            return l;
        }
        public const string YARIM = ".gm-yarim";
        static string Yazilir(string p, string ne) { bool k; string y = Coz(p, out k); if (y == null || k || Islem.Korunan(y)) throw new IOException(ne); return y; }
        public static string Klasor(string p) { string y = Coz(p); if (y == null) throw new IOException("önce bir klasöre gir"); if (!Directory.Exists(y)) throw new IOException("klasör yok"); return y; }
        /// Uzaktan silinen her şey çöp kutusuna gider.
        public static void Sil(string p)
        {
            string y = Yazilir(p, "bu silinemez"), h = null; if (!File.Exists(y) && !Directory.Exists(y)) throw new IOException("bulunamadı");
            var t = new Thread(() => { try { h = Islem.Sil(IntPtr.Zero, new[] { y }, true); } catch (Exception e) { h = e.Message; } }); t.SetApartmentState(ApartmentState.STA); t.IsBackground = true; t.Start(); if (!t.Join(90000)) throw new IOException("silme çok uzun sürdü"); if (h != null) throw new IOException("silinemedi");
        }
        public static void Tasi(string p, string hedef)
        {
            string a = Yazilir(p, "bu taşınamaz"), b = Yazilir(hedef, "buraya taşınamaz"); if (File.Exists(b) || Directory.Exists(b)) throw new IOException("bu ad zaten var");
            if (Uc(b).StartsWith(Uc(a), StringComparison.OrdinalIgnoreCase)) throw new IOException("kendi içine taşınamaz"); if (Directory.Exists(a)) Directory.Move(a, b); else File.Move(a, b);
        }
        static readonly object adKilit = new object();
        /// Gelen veriyi önce yarım dosyaya yazar; tam gelince gerçek adını verir. Var olan dosyanın üzerine yazmaz.
        public static string Al(string klasor, string ad, Stream g, long boy, bool uzerine = false)
        {
            string e = Islem.AdHatasi(ad); if (e != null || aygit.IsMatch(ad)) throw new IOException("geçersiz ad");
            if (boy > 0 && new DriveInfo(Path.GetPathRoot(klasor)).AvailableFreeSpace < boy + (100L << 20)) throw new IOException("bilgisayarda yer yok");
            string t = Path.Combine(klasor, Guid.NewGuid().ToString("N") + YARIM);
            try
            {
                using (var f = new FileStream(t, FileMode.CreateNew)) { var b = new byte[1 << 16]; long k = boy; int n; while ((boy < 0 || k > 0) && (n = g.Read(b, 0, boy < 0 ? b.Length : (int)Math.Min(b.Length, k))) > 0) { f.Write(b, 0, n); k -= n; } if (boy >= 0 && k > 0) throw new IOException("aktarım yarım kaldı"); }
                lock (adKilit) { string h = Path.Combine(klasor, ad); if (uzerine && File.Exists(h)) File.Replace(t, h, null); else { h = Islem.Bos(klasor, ad); File.Move(t, h); } return Path.GetFileName(h); }
            }
            finally { try { File.Delete(t); } catch (IOException) { } }
        }
    }

    static class AgBilgi
    {
        /// Laptopun ev ağındaki adresi (önce WiFi).
        public static string Adres()
        {
            try
            {
                return NetworkInterface.GetAllNetworkInterfaces().Where(n => n.OperationalStatus == OperationalStatus.Up && n.NetworkInterfaceType != NetworkInterfaceType.Loopback && n.NetworkInterfaceType != NetworkInterfaceType.Tunnel)
                    .Select(n => new { n, p = n.GetIPProperties() }).SelectMany(x => x.p.UnicastAddresses.Where(a => a.Address.AddressFamily == AddressFamily.InterNetwork && Yerel(a.Address)).Select(a => new { a.Address, puan = (x.p.GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any)) ? 0 : 2) + (x.n.NetworkInterfaceType == NetworkInterfaceType.Wireless80211 ? 0 : 1) }))
                    .OrderBy(x => x.puan).Select(x => x.Address.ToString()).FirstOrDefault();
            }
            catch (NetworkInformationException) { return null; }
        }
        public static bool Yerel(IPAddress a)
        {
            if (a.IsIPv4MappedToIPv6) a = a.MapToIPv4(); if (IPAddress.IsLoopback(a)) return true; var b = a.GetAddressBytes(); if (b.Length != 4) return a.IsIPv6LinkLocal;
            return b[0] == 10 || b[0] == 192 && b[1] == 168 || b[0] == 172 && b[1] >= 16 && b[1] < 32;
        }
        public static string RastgeleKod(int en, int cok) { using (var r = System.Security.Cryptography.RandomNumberGenerator.Create()) { var b = new byte[4]; r.GetBytes(b); return (en + (int)(BitConverter.ToUInt32(b, 0) % (uint)(cok - en))).ToString(); } }
        [DllImport("kernel32.dll")] static extern uint SetThreadExecutionState(uint f);
        /// Sunucu açıkken laptop uykuya geçmesin (arayüz iş parçacığından çağrılır).
        public static void UyanikTut(bool e) { SetThreadExecutionState(e ? 0x80000001u : 0x80000000u); }
    }

    /// Yanlış kodu tekrar tekrar deneyen cihazı bir süre engeller.
    sealed class Deneme
    {
        readonly Dictionary<string, KeyValuePair<int, DateTime>> d = new Dictionary<string, KeyValuePair<int, DateTime>>(); const int SINIR = 8; static readonly TimeSpan sure = TimeSpan.FromMinutes(5);
        public bool Engelli(string ip) { lock (d) { KeyValuePair<int, DateTime> k; if (!d.TryGetValue(ip, out k)) return false; if (DateTime.UtcNow - k.Value > sure) { d.Remove(ip); return false; } return k.Key >= SINIR; } }
        public void Yanlis(string ip) { lock (d) { KeyValuePair<int, DateTime> k; d.TryGetValue(ip, out k); d[ip] = new KeyValuePair<int, DateTime>(k.Key + 1, DateTime.UtcNow); } }
        public void Dogru(string ip) { lock (d) d.Remove(ip); }
    }

    abstract class Sunucu
    {
        TcpListener l; protected volatile bool Acik; int aktif; readonly HashSet<TcpClient> bagli = new HashSet<TcpClient>(); protected readonly Deneme Deneme = new Deneme();
        public int Port; public Action<string> Olay = s => { }; public int Aktif => aktif;
        protected void Dinle(int ilk, int son)
        {
            Paylasim.Kur(); SocketException h = null;
            for (int p = ilk; p < son; p++) try { var t = new TcpListener(IPAddress.Any, p) { ExclusiveAddressUse = true }; t.Start(); l = t; Port = p; break; } catch (SocketException e) { h = e; }
            if (l == null) throw new IOException("Sunucu başlatılamadı: " + h.Message); Acik = true;
            new Thread(() =>
            {
                while (Acik)
                {
                    TcpClient c; try { c = l.AcceptTcpClient(); } catch (SocketException) { continue; } catch (InvalidOperationException) { break; }
                    if (!AgBilgi.Yerel(((IPEndPoint)c.Client.RemoteEndPoint).Address) || aktif >= 40) { c.Close(); continue; }
                    lock (bagli) bagli.Add(c); Interlocked.Increment(ref aktif);
                    new Thread(() => { try { c.NoDelay = true; c.ReceiveTimeout = c.SendTimeout = Bekle; Isle(c, ((IPEndPoint)c.Client.RemoteEndPoint).Address.ToString()); } catch (Exception e) when (e is IOException || e is SocketException || e is ObjectDisposedException || e is InvalidOperationException) { } finally { Interlocked.Decrement(ref aktif); lock (bagli) bagli.Remove(c); c.Close(); } }) { IsBackground = true }.Start();
                }
            }) { IsBackground = true }.Start();
        }
        protected virtual int Bekle => 60000; protected abstract void Isle(TcpClient c, string ip);
        public virtual void Durdur() { Acik = false; l.Stop(); lock (bagli) foreach (var c in bagli) c.Close(); }
    }

    /// Telefondaki Gravity Manager'ın WiFi paylaşımıyla (WifiShare.java / WifiFs.java) aynı dili konuşan sunucu; tarayıcıyla da açılır.
    sealed class WifiSunucu : Sunucu
    {
        public readonly string Kod; readonly Func<string, string, bool> eslestir; Duyuru duyuru;
        public WifiSunucu(string kod, Func<string, string, bool> eslestir, bool duyur = true) { Kod = kod; this.eslestir = eslestir; Dinle(8080, 8090); if (duyur) duyuru = new Duyuru(Environment.MachineName, Port); }
        public Duyuru Duyurulan => duyuru;
        public override void Durdur() { if (duyuru != null) duyuru.Kapat(); base.Durdur(); }

        static string E(string s) { return WebUtility.HtmlEncode(s); }
        static string U(string s) { return Uri.EscapeDataString(s).Replace("'", "%27"); }
        static void Yanit(Stream s, string durum, string tip, byte[] g, string ek = "") { var b = Encoding.UTF8.GetBytes("HTTP/1.1 " + durum + "\r\nContent-Type: " + tip + "\r\nContent-Length: " + g.Length + "\r\nX-Content-Type-Options: nosniff\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n" + ek + "\r\n"); s.Write(b, 0, b.Length); s.Write(g, 0, g.Length); s.Flush(); }
        static void Metin(Stream s, string durum, string y, string ek = "") { Yanit(s, durum, "text/plain; charset=utf-8", Encoding.UTF8.GetBytes(y), ek); }
        static void Sayfa(Stream s, string g, string ek = "")
        {
            Yanit(s, "200 OK", "text/html; charset=utf-8", Encoding.UTF8.GetBytes("<!DOCTYPE html><html lang=tr><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>Gravity Manager</title><style>body{font:16px sans-serif;background:#000;color:#fff;margin:0;padding:16px;max-width:900px;margin:auto}a{color:#fff;text-decoration:none;display:block;overflow-wrap:anywhere}h2{color:#e17800;font-size:20px}table{width:100%;border-collapse:collapse}td{padding:11px 6px;border-bottom:1px solid #2c2c2c}td.s{text-align:right;color:#b4b4b4;white-space:nowrap;font-size:14px}.box{background:#262626;padding:12px;border-radius:8px;margin:12px 0}input,button{font-size:16px;padding:9px;border-radius:6px;border:1px solid #5a5a5a;background:#1b1b1b;color:#fff;max-width:100%}button{background:#e17800;color:#000;border:0}form{margin-top:10px}</style></head><body>" + g + "</body></html>"), ek);
        }

        static string Satir(Stream s, ref int kalan) { var b = new List<byte>(); int c; while ((c = s.ReadByte()) >= 0) { if (--kalan < 0) throw new IOException("başlık uzun"); if (c == '\n') break; if (c != '\r') b.Add((byte)c); } if (c < 0 && b.Count == 0) return null; return Encoding.UTF8.GetString(b.ToArray()); }

        protected override void Isle(TcpClient c, string ip)
        {
            var ns = c.GetStream(); var gir = new BufferedStream(new YalnizOku(ns), 1 << 16); int kalan = 32768;
            var ilk = (Satir(gir, ref kalan) ?? "").Split(' '); if (ilk.Length < 3) return; string kip = ilk[0], adres = ilk[1]; var bas = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase); string st;
            while (!string.IsNullOrEmpty(st = Satir(gir, ref kalan))) { int i = st.IndexOf(':'); if (i > 0) bas[st.Substring(0, i).Trim()] = st.Substring(i + 1).Trim(); }
            int q = adres.IndexOf('?'); string yol = q < 0 ? adres : adres.Substring(0, q); var p = new Dictionary<string, string>();
            if (q >= 0) foreach (var x in adres.Substring(q + 1).Split('&')) { int i = x.IndexOf('='); if (i > 0) p[x.Substring(0, i)] = Uri.UnescapeDataString(x.Substring(i + 1).Replace('+', ' ')); }
            Func<string, string> al = k => { string v; return p.TryGetValue(k, out v) ? v : ""; }; string bd; long boy; if (!bas.TryGetValue("Content-Length", out bd) || !long.TryParse(bd, out boy) || boy < 0) boy = -1;

            if (yol == "/hello") { Metin(ns, "200 OK", "hujjat"); return; }
            if (yol == "/favicon.ico") { Metin(ns, "404 Not Found", ""); return; }
            if (Deneme.Engelli(ip)) { Metin(ns, "429 Too Many Requests", "Çok fazla yanlış kod denendi. 5 dakika sonra tekrar dene."); return; }
            if (yol == "/pair") { string ad = al("n"); if (ad.Length > 60) ad = ad.Substring(0, 60); if (eslestir(ad.Length == 0 ? "Telefon" : ad, al("i"))) Metin(ns, "200 OK", Kod); else Metin(ns, "403 Forbidden", "reddedildi"); return; }
            string kod = al("k"); if (kod.Length == 0 && bas.ContainsKey("Cookie")) foreach (var x in bas["Cookie"].Split(';')) if (x.Trim().StartsWith("k=")) kod = x.Trim().Substring(2);
            if (kod != Kod)
            {
                if (kod.Length > 0) { Deneme.Yanlis(ip); }
                // Gizli yazı: telefon uygulaması kodun yanlış olduğunu bu cümleden anlıyor
                Sayfa(ns, "<!--Telefonda görünen kodu girin--><h2>Gravity Manager</h2><form action=/><p>Bilgisayarda görünen kodu yaz:</p><input name=k inputmode=numeric autocomplete=off autofocus> <button>Gir</button></form>"); return;
            }
            Deneme.Dogru(ip); string cerez = "Set-Cookie: k=" + Kod + "; Path=/; HttpOnly; SameSite=Strict\r\n";
            try
            {
                switch (yol)
                {
                    case "/ls": { var sb = new StringBuilder(); foreach (var o in Paylasim.Listele_(al("p"))) sb.Append(o.Klasor ? 'd' : 'f').Append('\t').Append(o.Ad).Append('\t').Append(o.Boyut).Append('\t').Append((long)(o.Utc - new DateTime(1970, 1, 1)).TotalMilliseconds).Append('\n'); Metin(ns, "200 OK", sb.ToString()); break; }
                    case "/get": Gonder(ns, al("p"), bas); break;
                    case "/put":
                        {
                            if (kip != "PUT") throw new IOException("PUT gerekli"); if (boy < 0) throw new IOException("boyut bilinmiyor"); string d = Paylasim.Klasor(al("p"));
                            string bek; if (bas.TryGetValue("Expect", out bek)) { var y = Encoding.ASCII.GetBytes("HTTP/1.1 100 Continue\r\n\r\n"); ns.Write(y, 0, y.Length); }
                            string ad = Paylasim.Al(d, al("n").Trim().TrimEnd('.'), gir, boy); Olay("Alındı: " + ad); Metin(ns, "200 OK", ad); break;
                        }
                    case "/mkdir":
                        {
                            string d = Paylasim.Klasor(al("p")), n = al("n").Trim(), h = Islem.AdHatasi(n); if (h != null) throw new IOException(h);
                            Directory.CreateDirectory(Islem.Bos(d, n)); Metin(ns, "303 See Other", "", "Location: /?p=" + U(al("p")) + "\r\n"); break;
                        }
                    case "/rm": Paylasim.Sil(al("p")); Olay("Telefondan silindi (çöp kutusunda): " + al("p")); Metin(ns, "200 OK", "ok"); break;
                    case "/mv": Paylasim.Tasi(al("p"), al("to")); Metin(ns, "200 OK", "ok"); break;
                    case "/call": Metin(ns, "486 Busy Here", "Bilgisayarda sesli arama yok"); break;
                    case "/callend": Metin(ns, "200 OK", "ok"); break;
                    case "/": Klasor(ns, al("p").Trim('/'), cerez); break;
                    default: Metin(ns, "404 Not Found", "Bulunamadı"); break;
                }
            }
            catch (Exception e) when (e is IOException && !(e.InnerException is SocketException) || e is UnauthorizedAccessException || e is ArgumentException || e is NotSupportedException)
            {
                Metin(ns, "400 Bad Request", "Hata: " + (e is UnauthorizedAccessException ? "izin yok" : e.Message));
                // İstemci gövdeyi yollamayı sürdürüyorsa cevabı görebilsin
                if (boy > 0) { var b = new byte[1 << 16]; c.ReceiveTimeout = 2000; long t = 0; int n; while (t < (32L << 20) && (n = gir.Read(b, 0, b.Length)) > 0) t += n; }
            }
        }

        void Gonder(Stream s, string p, Dictionary<string, string> bas)
        {
            string y = Paylasim.Coz(p); if (y == null || !File.Exists(y)) throw new IOException("dosya yok");
            using (var f = new FileStream(y, FileMode.Open, FileAccess.Read, FileShare.ReadWrite, 1 << 16, FileOptions.SequentialScan))
            {
                long a = 0, z = f.Length - 1; string r; bool parca = false; var m = bas.TryGetValue("Range", out r) ? Regex.Match(r, @"^bytes=(\d+)-(\d*)$") : Match.Empty;
                if (m.Success) { long x; if (long.TryParse(m.Groups[1].Value, out x) && x < f.Length) { a = x; parca = true; if (m.Groups[2].Length > 0 && long.TryParse(m.Groups[2].Value, out x) && x >= a) z = Math.Min(z, x); } }
                var h = Encoding.ASCII.GetBytes("HTTP/1.1 " + (parca ? "206 Partial Content" : "200 OK") + "\r\nContent-Type: application/octet-stream\r\nContent-Length: " + (z - a + 1) + "\r\nAccept-Ranges: bytes\r\n" + (parca ? "Content-Range: bytes " + a + "-" + z + "/" + f.Length + "\r\n" : "") + "Content-Disposition: attachment; filename*=UTF-8''" + U(Path.GetFileName(y)) + "\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n");
                s.Write(h, 0, h.Length); f.Position = a; long k = z - a + 1; var b = new byte[1 << 16]; int n; while (k > 0 && (n = f.Read(b, 0, (int)Math.Min(b.Length, k))) > 0) { s.Write(b, 0, n); k -= n; } s.Flush();
                if (k == 0 && !parca) Olay("Gönderildi: " + Path.GetFileName(y));
            }
        }

        void Klasor(Stream s, string p, string cerez)
        {
            var l = Paylasim.Listele_(p).OrderBy(x => !x.Klasor).ThenBy(x => x.Ad, StringComparer.CurrentCultureIgnoreCase); var g = new StringBuilder("<h2>" + E(p.Length == 0 ? Environment.MachineName : p) + "</h2>");
            if (p.Length > 0)
            {
                int i = p.LastIndexOf('/'); g.Append("<a href='/?p=" + U(i < 0 ? "" : p.Substring(0, i)) + "'>⬆ Üst klasör</a><div class=box><input type=file id=f multiple> <button onclick=up()>Gönder</button> <div id=st></div><form action=/mkdir><input type=hidden name=p value=\"" + E(p) + "\"><input name=n placeholder='Yeni klasör adı' required> <button>Oluştur</button></form></div>");
                g.Append("<script>async function up(){var fs=document.getElementById('f').files,st=document.getElementById('st');for(let i=0;i<fs.length;i++){let e=await new Promise(r=>{let x=new XMLHttpRequest();x.open('PUT','/put?p=" + U(p) + "&n='+encodeURIComponent(fs[i].name));x.upload.onprogress=v=>st.textContent=(i+1)+'/'+fs.length+' '+fs[i].name+' %'+Math.round(v.loaded*100/v.total);x.onload=()=>r(x.status==200?'':x.responseText);x.onerror=()=>r('Bağlantı kesildi');x.send(fs[i])});if(e){st.textContent=e;return}}location.reload()}</script>");
            }
            g.Append("<table>"); foreach (var o in l) { string r = U(p.Length == 0 ? o.Ad : p + "/" + o.Ad); g.Append("<tr><td><a href='/" + (o.Klasor ? "" : "get") + "?p=" + r + "'>" + (o.Klasor ? "📁 " : "📄 ") + E(o.Ad) + "</a></td><td class=s>" + (o.Klasor ? "" : Listele.BoyutYaz(o.Boyut)) + "</td></tr>"); }
            Sayfa(s, g + "</table>", cerez);
        }

        /// BufferedStream'in yazma tarafına karışmaması için
        sealed class YalnizOku : Stream
        {
            readonly Stream s; public YalnizOku(Stream s) { this.s = s; } public override int Read(byte[] b, int o, int n) { return s.Read(b, o, n); }
            public override bool CanRead => true; public override bool CanSeek => false; public override bool CanWrite => false; public override long Length => throw new NotSupportedException(); public override long Position { get => throw new NotSupportedException(); set => throw new NotSupportedException(); }
            public override void Flush() { } public override long Seek(long o, SeekOrigin k) { throw new NotSupportedException(); } public override void SetLength(long v) { throw new NotSupportedException(); } public override void Write(byte[] b, int o, int n) { throw new NotSupportedException(); }
        }
    }

    /// Laptopu ağda duyurur ki telefondaki "Tara" bulsun (Windows'un kendi mDNS hizmeti).
    sealed class Duyuru
    {
        [StructLayout(LayoutKind.Sequential)] struct ISTEK { public uint Surum, Arayuz; public IntPtr Ornek; public Tamam Geri; public IntPtr Baglam, Kimlik; [MarshalAs(UnmanagedType.Bool)] public bool Tekil; }
        [UnmanagedFunctionPointer(CallingConvention.Winapi)] delegate void Tamam(uint durum, IntPtr b, IntPtr o);
        [DllImport("dnsapi.dll", CharSet = CharSet.Unicode)] static extern IntPtr DnsServiceConstructInstance(string ad, string ev, IntPtr ip4, IntPtr ip6, ushort port, ushort o, ushort a, uint say, IntPtr k, IntPtr v);
        [DllImport("dnsapi.dll")] static extern uint DnsServiceRegister(IntPtr i, IntPtr iptal); [DllImport("dnsapi.dll")] static extern uint DnsServiceDeRegister(IntPtr i, IntPtr iptal);
        ISTEK i; IntPtr bellek; bool var_; public volatile int Durum = -1; static readonly List<Duyuru> canli = new List<Duyuru>(); // geri çağırma sürerken toplanmasın
        public Duyuru(string ad, int port)
        {
            try
            {
                IntPtr o = DnsServiceConstructInstance(ad + "._hujjatboss._tcp.local", ad + ".local", IntPtr.Zero, IntPtr.Zero, (ushort)port, 0, 0, 0, IntPtr.Zero, IntPtr.Zero); if (o == IntPtr.Zero) return;
                i = new ISTEK { Surum = 1, Ornek = o, Geri = (d, b, x) => Durum = (int)d }; lock (canli) canli.Add(this); bellek = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(ISTEK))); Marshal.StructureToPtr(i, bellek, false); var_ = DnsServiceRegister(bellek, IntPtr.Zero) == 9506;
            }
            catch (EntryPointNotFoundException) { }
        }
        public void Kapat() { if (var_) { var_ = false; DnsServiceDeRegister(bellek, IntPtr.Zero); } }
    }

    /// Küçük FTP sunucusu (yalnız pasif kip) — telefondaki MiniFtpServer.java ile aynı.
    sealed class FtpSunucu : Sunucu
    {
        public const string Kullanici = "kart"; public readonly string Parola; public FtpSunucu(string p) { Parola = p; Dinle(2121, 2131); } protected override int Bekle => 300000;
        protected override void Isle(TcpClient c, string ip) { new Oturum(this, c, ip).Calis(); }

        sealed class Oturum
        {
            readonly FtpSunucu f; readonly TcpClient c; readonly string ip; readonly Stream s; string yer = "/", eski; bool ad, giris; TcpListener pasif; long devam;
            public Oturum(FtpSunucu f, TcpClient c, string ip) { this.f = f; this.c = c; this.ip = ip; s = c.GetStream(); }
            void Y(string x) { var b = new UTF8Encoding(false).GetBytes(x + "\r\n"); s.Write(b, 0, b.Length); }
            public void Calis()
            {
                try
                {
                    Y("220 Gravity Manager FTP"); var g = new StreamReader(s, new UTF8Encoding(false)); string l;
                    while ((l = g.ReadLine()) != null) { if (l.Length > 4096) break; int i = l.IndexOf(' '); if (!Komut((i > 0 ? l.Substring(0, i) : l).ToUpperInvariant(), i > 0 ? l.Substring(i + 1) : "")) break; }
                }
                finally { PasifKapat(); }
            }
            string N(string a)
            {
                var st = new List<string>(); foreach (var x in (a.StartsWith("/") ? a : yer + "/" + a).Split('/')) { if (x.Length == 0 || x == ".") continue; if (x == "..") { if (st.Count > 0) st.RemoveAt(st.Count - 1); } else st.Add(x); } return "/" + string.Join("/", st);
            }
            bool Komut(string k, string a)
            {
                switch (k)
                {
                    case "USER": ad = a == Kullanici; Y("331 Parola gerekli"); return true;
                    case "PASS": if (f.Deneme.Engelli(ip)) { Y("421 Cok fazla yanlis deneme"); return false; } if (ad && a == f.Parola) { giris = true; f.Deneme.Dogru(ip); Y("230 Giriş yapıldı"); f.Olay("FTP ile bağlandı: " + ip); } else { f.Deneme.Yanlis(ip); Thread.Sleep(300); Y("530 Kullanıcı adı ya da parola yanlış"); } return true;
                    case "QUIT": Y("221 Güle güle"); return false;
                    case "SYST": Y("215 UNIX Type: L8"); return true;
                    case "FEAT": Y("211-Özellikler\r\n UTF8\r\n MLSD\r\n SIZE\r\n MDTM\r\n REST STREAM\r\n EPSV\r\n PASV"); Y("211 Son"); return true;
                    case "OPTS": case "NOOP": Y("200 Tamam"); return true;
                }
                if (!giris) { Y("530 Önce giriş yapın"); return true; }
                try { Is(k, a); }
                catch (Exception e) when (e is IOException && !(e.InnerException is SocketException) || e is UnauthorizedAccessException || e is ArgumentException || e is NotSupportedException) { Y("550 " + (e is UnauthorizedAccessException ? "izin yok" : e.Message.Replace("\r", " ").Replace("\n", " "))); }
                return true;
            }
            static string Tarih(DateTime t) { return t.ToString("yyyyMMddHHmmss", CultureInfo.InvariantCulture); }
            static string M(Paylasim.Oge o) { return "type=" + (o.Klasor ? "dir" : "file") + ";size=" + o.Boyut + ";modify=" + Tarih(o.Utc) + "; " + o.Ad; }
            static string Ux(Paylasim.Oge o) { var t = o.Utc.ToLocalTime(); return (o.Klasor ? "drwxr-xr-x" : "-rw-r--r--") + " 1 owner group " + o.Boyut.ToString(CultureInfo.InvariantCulture).PadLeft(13) + " " + t.ToString(DateTime.Now - t < TimeSpan.FromDays(180) && t <= DateTime.Now.AddDays(1) ? "MMM dd HH:mm" : "MMM dd  yyyy", CultureInfo.InvariantCulture) + " " + o.Ad; }
            static string Dosya(string n) { string y = Paylasim.Coz(n); if (y == null || !File.Exists(y)) throw new IOException("Bulunamadı"); return y; }

            void Is(string k, string a)
            {
                switch (k)
                {
                    case "PWD": case "XPWD": Y("257 \"" + yer.Replace("\"", "\"\"") + "\""); break;
                    case "CWD": case "XCWD": { string n = N(a), y = Paylasim.Coz(n); if (y != null && !Directory.Exists(y)) throw new IOException("Klasör yok"); yer = n; Y("250 Tamam"); break; }
                    case "CDUP": yer = N(".."); Y("250 Tamam"); break;
                    case "TYPE": case "MODE": case "STRU": Y("200 Tamam"); break;
                    case "PASV": { PasifAc(); var b = ((IPEndPoint)c.Client.LocalEndPoint).Address.GetAddressBytes(); int p = ((IPEndPoint)pasif.LocalEndpoint).Port; Y("227 Entering Passive Mode (" + string.Join(",", b) + "," + (p >> 8) + "," + (p & 255) + ")"); break; }
                    case "EPSV": PasifAc(); Y("229 Entering Extended Passive Mode (|||" + ((IPEndPoint)pasif.LocalEndpoint).Port + "|)"); break;
                    case "PORT": case "EPRT": Y("502 Yalnız pasif kip desteklenir"); break;
                    case "LIST": case "NLST": case "MLSD":
                        {
                            string n = N(a.StartsWith("-") ? "" : a), y = Paylasim.Coz(n); List<Paylasim.Oge> l; if (y != null && File.Exists(y)) { var i = new FileInfo(y); l = new List<Paylasim.Oge> { new Paylasim.Oge { Ad = i.Name, Boyut = i.Length, Utc = i.LastWriteTimeUtc } }; } else l = Paylasim.Listele_(n);
                            var v = new UTF8Encoding(false).GetBytes(string.Concat(l.Select(o => (k == "NLST" ? o.Ad : k == "MLSD" ? M(o) : Ux(o)) + "\r\n"))); Veri(d => { d.Write(v, 0, v.Length); return null; }); break;
                        }
                    case "SIZE": Y("213 " + new FileInfo(Dosya(N(a))).Length); break;
                    case "MDTM": { string y = Paylasim.Coz(N(a)); if (y == null || !File.Exists(y) && !Directory.Exists(y)) throw new IOException("Bulunamadı"); Y("213 " + Tarih(File.GetLastWriteTimeUtc(y))); break; }
                    case "REST": if (long.TryParse(a.Trim(), out devam) && devam >= 0) Y("350 Konum " + devam); else { devam = 0; Y("501 Geçersiz"); } break;
                    case "RETR": { long bas = devam; devam = 0; using (var o = new FileStream(Dosya(N(a)), FileMode.Open, FileAccess.Read, FileShare.ReadWrite)) { o.Position = Math.Min(bas, o.Length); Veri(d => { o.CopyTo(d, 1 << 16); return "Gönderildi: " + Path.GetFileName(o.Name); }); } break; }
                    case "STOR":
                    case "APPE":
                        {
                            string n = N(a); int i = n.LastIndexOf('/'); string d = Paylasim.Klasor(n.Substring(0, i)), h = Paylasim.Coz(n), isim = n.Substring(i + 1); long bas = devam; devam = 0; if (Directory.Exists(h)) throw new IOException("Bu adda klasör var");
                            if (k == "STOR" && bas == 0) Veri(v => "Alındı: " + Paylasim.Al(d, isim, v, -1, true));
                            else using (var o = new FileStream(h, FileMode.OpenOrCreate, FileAccess.Write)) { if (k == "APPE") bas = o.Length; if (bas > o.Length) throw new IOException("Konum geçersiz"); o.SetLength(bas); o.Position = bas; Veri(v => { v.CopyTo(o, 1 << 16); return "Alındı: " + isim; }); }
                            break;
                        }
                    case "MKD": case "XMKD": { string n = N(a), y = Paylasim.Coz(n); Paylasim.Klasor(n.Substring(0, n.LastIndexOf('/'))); if (File.Exists(y) || Directory.Exists(y)) throw new IOException("Zaten var"); Directory.CreateDirectory(y); Y("257 \"" + n.Replace("\"", "\"\"") + "\" oluşturuldu"); break; }
                    case "DELE": Dosya(N(a)); Paylasim.Sil(N(a)); Y("250 Silindi"); break;
                    case "RMD": case "XRMD": { string y = Paylasim.Klasor(N(a)); if (Directory.EnumerateFileSystemEntries(y).Any()) throw new IOException("Klasör boş değil"); Paylasim.Sil(N(a)); Y("250 Silindi"); break; }
                    case "RNFR": { string y = Paylasim.Coz(N(a)); if (y == null || !File.Exists(y) && !Directory.Exists(y)) throw new IOException("Bulunamadı"); eski = N(a); Y("350 Yeni adı bekleniyor"); break; }
                    case "RNTO": { string e = eski; eski = null; if (e == null) { Y("503 Önce RNFR"); break; } Paylasim.Tasi(e, N(a)); Y("250 Tamam"); break; }
                    default: Y("502 Desteklenmiyor"); break;
                }
            }
            void PasifAc() { PasifKapat(); pasif = new TcpListener(((IPEndPoint)c.Client.LocalEndPoint).Address, 0); pasif.Start(1); }
            void PasifKapat() { if (pasif != null) pasif.Stop(); pasif = null; }
            void Veri(Func<Stream, string> w)
            {
                if (pasif == null) { Y("425 Önce PASV kullanın"); return; } Y("150 Veri bağlantısı açılıyor"); TcpClient d = null; var son = DateTime.UtcNow.AddSeconds(20);
                while (d == null && DateTime.UtcNow < son) { if (!pasif.Pending()) { Thread.Sleep(10); continue; } d = pasif.AcceptTcpClient(); if (((IPEndPoint)d.Client.RemoteEndPoint).Address.ToString() != ip) { d.Close(); d = null; } }
                PasifKapat(); if (d == null) { Y("425 Veri bağlantısı kurulamadı"); return; } string r;
                try { using (d) { d.ReceiveTimeout = d.SendTimeout = 60000; r = w(d.GetStream()); } } catch (Exception e) when (e is IOException || e is SocketException || e is UnauthorizedAccessException) { Y("426 Aktarım kesildi: " + e.Message.Replace("\r", " ").Replace("\n", " ")); return; }
                Y("226 Tamam"); if (r != null) f.Olay(r);
            }
        }
    }
}
