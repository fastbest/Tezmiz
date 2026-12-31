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
            try { Cekirdek(); Arayuz(); } catch (Exception e) { T("beklenmeyen hata", false, e.ToString()); }
            r.Add(kotu == 0 ? "HEPSİ TAMAM" : kotu + " HATA"); File.WriteAllLines(Path.Combine(cikti, "sonuc.txt"), r); return kotu == 0 ? 0 : 1;
        }
        static string k0;
        static void Cekirdek()
        {
            string k = k0 = Path.Combine(Path.GetTempPath(), "gm-" + Guid.NewGuid().ToString("N").Substring(0, 6)); var h = IntPtr.Zero; Action<float> il = f => { }; var t = CancellationToken.None;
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
            T("korunan yerler", Islem.Korunan(@"C:\") && Islem.Korunan(@"C:\Windows\System32") && Islem.Korunan(@"C:\Users") && Islem.Korunan(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile)) && !Islem.Korunan(k));
            string cs = k + @"\b\cop-" + Path.GetFileName(k) + ".txt"; Yaz(cs, "geri gel"); T("sil: çöp kutusuna", Islem.Sil(h, new[] { cs }, true) == null && !File.Exists(cs));
            var cp = Listele.Cop(); var cn = cp.FirstOrDefault(x => string.Equals(x.AltYazi, k + @"\b", StringComparison.OrdinalIgnoreCase)); T("çöp kutusunda görünüyor", cn != null, string.Join(";", cp.Select(x => x.Ad + "<" + x.AltYazi)));
            if (cn != null) { Islem.GeriYukle(new[] { (string)cn.Kabuk }); Bekle(5000, () => File.Exists(cs)); T("çöpten geri yükle", File.Exists(cs) && File.ReadAllText(cs) == "geri gel"); }
            Ayar.Klasor = k + @"\ayar"; Ayar.Yaz("x", "a=b"); Ayar.Yaz("y", new[] { "1", "2" }); Ayar.Yukle(); T("ayarlar kalıcı", Ayar.Al("x") == "a=b" && Ayar.Liste("y").Count == 2);
        }
        static void Arayuz()
        {
            string k = k0; using (var b = new Bitmap(640, 480)) { using (var g = Graphics.FromImage(b)) g.Clear(Color.SeaGreen); b.Save(k + @"\a\resim.jpg", System.Drawing.Imaging.ImageFormat.Jpeg); }
            Ayar.Yaz("yol0", k + @"\a"); Ayar.Yaz("yol1", k + @"\b"); Ayar.Yaz("buyuk", false); Exception yak = null; Application.ThreadException += (s, e) => yak = e.Exception;
            var f = new AnaForm(); f.Show(); f.Activate(); var p = f.P[0];
            Bekle(8000, () => p.Secili != null && p.Secili.Yol == k + @"\a" && p.Secili.Cocuk.Count > 3 && f.P[1].Secili != null && f.P[1].Secili.Yol == k + @"\b" && !f.P[1].Secili.Yukleniyor);
            T("açılışta son klasörler", p.AcikKlasor() == k + @"\a" && f.P[1].AcikKlasor() == k + @"\b", p.AcikKlasor() + " / " + f.P[1].AcikKlasor()); Bekle(1500); Cek("1-ana");
            var boy = f.Size; f.WindowState = FormWindowState.Minimized; Bekle(400); f.WindowState = FormWindowState.Normal; Bekle(400); T("küçült / geri aç boyutu bozmaz", f.Size == boy, boy + " -> " + f.Size);
            f.WindowState = FormWindowState.Maximized; Cek("2-buyuk"); f.WindowState = FormWindowState.Normal; Bekle(300); T("büyüt / geri al boyutu bozmaz", f.Size == boy, boy + " -> " + f.Size);
            var n = p.Satir.First(x => x.Ad == "dosya10.txt"); p.Isaretli.Add(n); File.Delete(n.Yol); p.Yenile(); Bekle(2500, () => p.Isaretli.Count == 0); T("kaybolan dosyanın işareti düşer", p.Isaretli.Count == 0);
            n = p.Satir.First(x => x.Ad == "alt"); p.Ac(n); Bekle(2000, () => !n.Yukleniyor); var c = n.Cocuk[0]; p.Isaretli.Add(c); p.Kapat(n); T("kapanan klasördeki işaret düşer", p.Isaretli.Count == 0);
            n = p.Satir.First(x => x.Ad == "resim.jpg"); p.Secili = n; p.Invalidate(); Cagir(f, "OgeMenusu", n, f.PointToScreen(new Point(200, 120))); Cek("3-menu"); Menuler.Son.Close(); Bekle(200);
            Cagir(f, "Pano", false); f.P[1].Secili = f.P[1].Satir.First(x => x.Yol == k + @"\b"); f.P[1].Focus(); Bekle(100); Cagir(f, "Yapistir"); Bekle(8000, () => File.Exists(k + @"\b\resim.jpg")); T("pano ile kopyala-yapıştır", File.Exists(k + @"\b\resim.jpg") && File.Exists(k + @"\a\resim.jpg")); Bekle(1500);
            var z = new System.Windows.Forms.Timer { Interval = 900 }; z.Tick += (s, e) => { z.Stop(); Cek("4-ayarlar"); foreach (Form q in Application.OpenForms.Cast<Form>().ToList()) if (q is Soru) q.Close(); }; z.Start(); Cagir(f, "Ayarlar");
            p.Goster(@"C:\Windows\System32", true); var bas = DateTime.UtcNow; Bekle(15000, () => p.Secili != null && p.Secili.Yol.EndsWith("System32", StringComparison.OrdinalIgnoreCase) && !p.Secili.Yukleniyor && p.Secili.Cocuk.Count > 1000); r.Add("BİLGİ  System32 (" + p.Satir.Count + " satır) " + (DateTime.UtcNow - bas).TotalMilliseconds.ToString("0") + " ms"); Cek("5-cok-dosya");
            T("arayüzde hata yok", yak == null, "" + yak); f.Close(); T("kapanış klasörü kaydeder", Ayar.Al("yol0").EndsWith("System32", StringComparison.OrdinalIgnoreCase)); Directory.Delete(k, true);
        }
    }
}
#endif
