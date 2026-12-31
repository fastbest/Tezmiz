using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;

namespace Gravity
{
    enum Tur { Disk, Klasor, Dosya, Cop, Grup }

    sealed class Dugum
    {
        public Tur Tur; public string Ad, Gorunen, Yol, Yer, Fs; public long Boyut, Bos; public DateTime Tarih, Olusma;
        public bool Ozel, IkonIstendi, SayimIstendi; public System.Drawing.Bitmap Ikon; public int KlasorSay = -1, DosyaSay; public string[] Alt;
        public bool DosyaMi => Tur == Tur.Klasor || Tur == Tur.Dosya;
        public bool KlasorMu => Tur == Tur.Klasor || Tur == Tur.Disk || Tur == Tur.Grup;
        public string Baslik => Gorunen ?? Ad;
        public string Uzanti => Ad == null ? "" : Path.GetExtension(Ad).TrimStart('.').ToLowerInvariant();
        public string Icerik => (KlasorSay == 0 && DosyaSay == 0) ? "Boş" : KlasorSay == 0 ? DosyaSay + " dosya" : DosyaSay == 0 ? KlasorSay + " klasör" : KlasorSay + " klasör, " + DosyaSay + " dosya";
    }

    static class Ayar
    {
        static readonly Dictionary<string, string> d = new Dictionary<string, string>();
        public static string Klasor = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "GravityManager");
        static string Dosya => Path.Combine(Klasor, "ayarlar.txt");
        public static void Yukle()
        {
            d.Clear();
            try { foreach (var s in File.ReadAllLines(Dosya, Encoding.UTF8)) { int i = s.IndexOf('='); if (i > 0) d[s.Substring(0, i)] = s.Substring(i + 1); } }
            catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
        public static string Al(string k, string v = "") { string s; return d.TryGetValue(k, out s) ? s : v; }
        public static bool Acik(string k, bool v) { return Al(k, v ? "1" : "0") == "1"; }
        public static List<string> Liste(string k, string v = "") { return Al(k, v).Split('|').Where(x => x.Length > 0).ToList(); }
        public static void Yaz(string k, string v)
        {
            d[k] = v;
            try
            {
                Directory.CreateDirectory(Klasor); string g = Dosya + ".yeni";
                File.WriteAllLines(g, d.Select(x => x.Key + "=" + x.Value), Encoding.UTF8);
                if (File.Exists(Dosya)) File.Replace(g, Dosya, null); else File.Move(g, Dosya);
            }
            catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
        public static void Yaz(string k, bool v) { Yaz(k, v ? "1" : "0"); }
        public static void Yaz(string k, IEnumerable<string> v) { Yaz(k, string.Join("|", v)); }
    }

    static class Listele
    {
        [DllImport("shlwapi.dll", CharSet = CharSet.Unicode)] static extern int StrCmpLogicalW(string a, string b);

        public static string BoyutYaz(long b)
        {
            if (b < 1024) return b + " B";
            string[] u = { "KB", "MB", "GB", "TB" }; double x = b; int i = -1;
            do { x /= 1024; i++; } while (x >= 1024 && i < 3);
            return x.ToString(x < 10 ? "0.0" : "0") + " " + u[i];
        }

        public static bool Gizli(FileAttributes a) { return (a & (FileAttributes.Hidden | FileAttributes.System)) != 0; }

        public static Dugum Yap(FileSystemInfo i)
        {
            bool k = (i.Attributes & FileAttributes.Directory) != 0;
            var n = new Dugum { Ad = i.Name, Yol = i.FullName, Tur = k ? Tur.Klasor : Tur.Dosya, Tarih = i.LastWriteTime, Olusma = i.CreationTime };
            if (!k) n.Boyut = ((FileInfo)i).Length;
            // Windows bazı klasörlere Türkçe ad ve özel simge verir (Downloads -> İndirilenler)
            if (k && (i.Attributes & (FileAttributes.ReadOnly | FileAttributes.System)) != 0) { n.Ozel = true; n.Gorunen = Kabuk.Ad(n.Yol, n.Ad); }
            if (!k) { string u = n.Uzanti; n.Ozel = u == "exe" || u == "lnk" || u == "ico" || u == "url"; if (u == "lnk" || u == "url") n.Gorunen = Path.GetFileNameWithoutExtension(n.Ad); }
            return n;
        }

        public static List<Dugum> Oku(string yol, bool gizli)
        {
            var l = new List<Dugum>();
            foreach (var i in new DirectoryInfo(yol).EnumerateFileSystemInfos())
                try { if (gizli || !Gizli(i.Attributes)) l.Add(Yap(i)); } catch (IOException) { }
            return l;
        }

        /// sira: ad, boyut, tarih, tur
        public static void Sirala(List<Dugum> l, string sira, bool ters, bool klasorOnce)
        {
            var boy = new Dictionary<Dugum, long>(); if (sira == "boyut") foreach (var n in l) boy[n] = n.Tur == Tur.Klasor ? Boyutlar.Bilinen(n.Yol) : n.Boyut;
            l.Sort((a, b) =>
            {
                if ((a.Tur == Tur.Grup) != (b.Tur == Tur.Grup)) return a.Tur == Tur.Grup ? 1 : -1;
                if (klasorOnce && a.KlasorMu != b.KlasorMu) return a.KlasorMu ? -1 : 1;
                int c = 0;
                if (sira == "boyut") c = boy[a].CompareTo(boy[b]);
                else if (sira == "tarih") c = a.Tarih.CompareTo(b.Tarih);
                else if (sira == "tur") c = a.Tur == Tur.Klasor && b.Tur == Tur.Klasor ? (a.KlasorSay + a.DosyaSay).CompareTo(b.KlasorSay + b.DosyaSay) : string.Compare(a.Uzanti, b.Uzanti, StringComparison.Ordinal);
                if (c != 0) return ters ? -c : c;
                c = StrCmpLogicalW(a.Baslik, b.Baslik); if (c == 0) c = string.CompareOrdinal(a.Yol, b.Yol);
                return ters && sira == "ad" ? -c : c;
            });
        }

        static readonly string SistemDisk = Path.GetPathRoot(Environment.GetFolderPath(Environment.SpecialFolder.Windows));
        static readonly HashSet<string> sistem = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { "Windows", "Windows.old", "Program Files", "Program Files (x86)", "Program Files (Arm)", "ProgramData", "PerfLogs", "Intel", "AMD", "NVIDIA", "Recovery", "Config.Msi", "System Volume Information", "Documents and Settings", "MSOCache", "ESD", "inetpub", "OneDriveTemp",
            "pagefile.sys", "hiberfil.sys", "swapfile.sys", "bootmgr", "BOOTNXT", "bootTel.dat", "DumpStack.log", "DumpStack.log.tmp", "vfcompat.dll", "msdia80.dll" };
        /// Windows'un kurulu olduğu diskin kökünde, Windows'a ya da programlara ait öğe mi? Kullanıcılar klasörü sayılmaz (kişisel dosyalar orada).
        public static bool SistemMi(string yol)
        {
            yol = yol.TrimEnd('\\'); string ust = Path.GetDirectoryName(yol), ad = Path.GetFileName(yol); if (!string.Equals(ust, SistemDisk, StringComparison.OrdinalIgnoreCase)) return false;
            return sistem.Contains(ad) || ad.StartsWith("$") || ad.StartsWith("found.", StringComparison.OrdinalIgnoreCase) || System.Text.RegularExpressions.Regex.IsMatch(ad, @"^DUMP[0-9a-f]{4}\.tmp$", System.Text.RegularExpressions.RegexOptions.IgnoreCase);
        }
        /// Sistem öğelerini listeden çıkarıp en alta tek satır olarak koyar.
        public static List<Dugum> Ayir(string yer, List<Dugum> l)
        {
            if (!string.Equals(yer, SistemDisk, StringComparison.OrdinalIgnoreCase) || !Ayar.Acik("sistemAyir", true)) return l;
            var s = l.Where(x => SistemMi(x.Yol)).ToList(); if (s.Count == 0) return l; l = l.Except(s).ToList();
            l.Add(new Dugum { Tur = Tur.Grup, Yol = Panel.SIS + yer, Ad = "Windows (sistem)", KlasorSay = s.Count(x => x.KlasorMu), DosyaSay = s.Count(x => !x.KlasorMu), Boyut = s.Where(x => !x.KlasorMu).Sum(x => x.Boyut), Tarih = s.Max(x => x.Tarih), Alt = s.Where(x => x.KlasorMu).Select(x => x.Yol).ToArray() });
            return l;
        }

        public static List<Dugum> Diskler()
        {
            var l = new List<Dugum>();
            foreach (var d in DriveInfo.GetDrives())
                try
                {
                    if (!d.IsReady) continue;
                    string ad = d.VolumeLabel.Length > 0 ? d.VolumeLabel : d.DriveType == DriveType.Removable ? "USB bellek" : d.DriveType == DriveType.CDRom ? "CD / DVD" : d.DriveType == DriveType.Network ? "Ağ sürücüsü" : "Yerel Disk";
                    l.Add(new Dugum { Tur = Tur.Disk, Yol = d.Name, Ad = d.Name, Gorunen = ad + " (" + d.Name.TrimEnd('\\') + ")", Fs = d.DriveFormat, Boyut = d.TotalSize, Bos = d.AvailableFreeSpace, Ozel = true });
                }
                catch (IOException) { } catch (UnauthorizedAccessException) { }
            return l;
        }

        public static List<Dugum> Yollar(IEnumerable<string> yollar)
        {
            var l = new List<Dugum>();
            foreach (var y in yollar)
                try
                {
                    FileSystemInfo i = Directory.Exists(y) ? new DirectoryInfo(y) : File.Exists(y) ? (FileSystemInfo)new FileInfo(y) : null;
                    if (i == null) continue;
                    var n = Yap(i); n.Yer = Path.GetDirectoryName(y); l.Add(n);
                }
                catch (Exception e) when (e is IOException || e is UnauthorizedAccessException || e is ArgumentException || e is NotSupportedException) { }
            return l;
        }

        /// Windows'un "son kullanılanlar" kısayolları. STA iş parçacığında çağrılmalı.
        public static List<Dugum> SonDosyalar()
        {
            var yollar = new List<string>();
            try
            {
                dynamic sh = Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell"));
                foreach (var f in new DirectoryInfo(Environment.GetFolderPath(Environment.SpecialFolder.Recent)).GetFiles("*.lnk").OrderByDescending(x => x.LastWriteTime).Take(80))
                    try
                    {
                        string t = sh.CreateShortcut(f.FullName).TargetPath;
                        if (!string.IsNullOrEmpty(t) && !t.StartsWith("\\\\") && File.Exists(t) && !yollar.Contains(t)) yollar.Add(t);
                    }
                    catch (COMException) { }
            }
            catch (Exception e) when (e is COMException || e is IOException || e is UnauthorizedAccessException) { }
            return Yollar(yollar.Take(40));
        }

        /// Geri dönüşüm kutusu. STA iş parçacığında çağrılmalı.
        public static List<Dugum> Cop()
        {
            var l = new List<Dugum>();
            dynamic sh = Activator.CreateInstance(Type.GetTypeFromProgID("Shell.Application"));
            foreach (dynamic i in sh.NameSpace(10).Items())
            {
                string y = (string)i.Path; bool k = i.IsFolder && Directory.Exists(y);
                var n = new Dugum { Tur = Tur.Cop, Ad = (string)i.Name, Yol = y, Yer = Convert.ToString(i.ExtendedProperty("System.Recycle.DeletedFrom")), Ozel = true };
                try { object t = i.ExtendedProperty("System.Recycle.DateDeleted"); if (t is DateTime) n.Tarih = ((DateTime)t).ToLocalTime(); } catch (COMException) { }
                try { n.Boyut = k ? -1 : new FileInfo(y).Length; } catch (IOException) { }
                l.Add(n);
            }
            l.Sort((a, b) => b.Tarih.CompareTo(a.Tarih));
            return l;
        }
    }
}
