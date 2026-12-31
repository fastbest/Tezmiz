using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;

namespace Gravity
{
    enum Tur { Disk, Grup, Klasor, Dosya, Bilgi, Cop }

    sealed class Dugum
    {
        public Tur Tur; public string Ad, Yol, AltYazi, Simge, Anahtar, Sag1, Sag2;
        public long Boyut; public DateTime Tarih; public float Doluluk = -1;
        public int KlasorSay = -1, DosyaSay; public bool SayimIstendi;
        public bool Acik, Yukleniyor; public int Nesil;
        public List<Dugum> Cocuk = new List<Dugum>(); public Dugum Ust; public int Derinlik;
        public object Kabuk; // geri dönüşüm kutusu öğesinin gerçek yolu
        public bool DosyaMi => Tur == Tur.Klasor || Tur == Tur.Dosya;
        public bool KlasorMu => Tur == Tur.Klasor || Tur == Tur.Disk;
        public bool Acilir => Tur == Tur.Klasor || Tur == Tur.Disk || Tur == Tur.Grup;
        public string Uzanti => Ad == null ? "" : Path.GetExtension(Ad).TrimStart('.').ToLowerInvariant();
        public bool Icinde(Dugum a) { for (var t = this; t != null; t = t.Ust) if (t == a) return true; return false; }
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

        static readonly Dictionary<string, string> tur = new Dictionary<string, string>();
        static Listele()
        {
            Action<string, string> e = (s, l) => { foreach (var x in l.Split(' ')) tur[x] = s; };
            e("file_image", "jpg jpeg png gif bmp webp heic svg ico tif tiff"); e("file_video", "mp4 mkv avi mov webm 3gp m4v wmv ts mpg mpeg flv");
            e("file_audio", "mp3 m4a ogg opus wav flac aac wma amr mid"); e("file_archive", "zip rar 7z tar gz xz bz2 tgz iso cab img");
            e("file_doc", "doc docx odt rtf"); e("file_pdf", "pdf"); e("file_sheet", "xls xlsx ods csv"); e("file_apk", "apk apks xapk");
            e("file_text", "txt md log ini json xml html htm css js cs java py kt c cpp h bat cmd ps1 yml yaml srt"); e("apps", "exe msi");
        }
        public static string SimgeBul(string uzanti) { string s; return tur.TryGetValue(uzanti, out s) ? s : "file"; }

        public static bool Gizli(FileAttributes a) { return (a & (FileAttributes.Hidden | FileAttributes.System)) != 0; }

        public static Dugum Yap(FileSystemInfo i)
        {
            bool k = (i.Attributes & FileAttributes.Directory) != 0;
            var n = new Dugum { Ad = i.Name, Yol = i.FullName, Tur = k ? Tur.Klasor : Tur.Dosya, Tarih = i.LastWriteTime };
            if (!k) { n.Boyut = ((FileInfo)i).Length; n.Sag1 = BoyutYaz(n.Boyut); n.Sag2 = n.Tarih.ToString("dd.MM.yyyy"); }
            n.Simge = k ? "folder" : SimgeBul(n.Uzanti);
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
            l.Sort((a, b) =>
            {
                if (klasorOnce && a.KlasorMu != b.KlasorMu) return a.KlasorMu ? -1 : 1;
                int c = 0;
                if (sira == "boyut") c = a.Boyut.CompareTo(b.Boyut);
                else if (sira == "tarih") c = a.Tarih.CompareTo(b.Tarih);
                else if (sira == "tur") c = string.Compare(a.Uzanti, b.Uzanti, StringComparison.Ordinal);
                if (c == 0) c = StrCmpLogicalW(a.Ad, b.Ad);
                if (c == 0) c = string.CompareOrdinal(a.Yol, b.Yol);
                return ters ? -c : c;
            });
        }

        public static List<Dugum> Diskler()
        {
            var l = new List<Dugum>();
            foreach (var d in DriveInfo.GetDrives())
            {
                var n = new Dugum { Tur = Tur.Disk, Yol = d.Name, Anahtar = "disk:" + d.Name, AltYazi = d.Name, Simge = "sdcard" };
                try
                {
                    if (d.DriveType == DriveType.Removable) n.Simge = "usb"; else if (d.DriveType == DriveType.Network) n.Simge = "lan";
                    if (!d.IsReady) continue;
                    n.Ad = d.VolumeLabel.Length > 0 ? d.VolumeLabel : d.DriveType == DriveType.Removable ? "USB bellek" : d.DriveType == DriveType.CDRom ? "CD / DVD" : d.DriveType == DriveType.Network ? "Ağ sürücüsü" : "Yerel Disk";
                    n.AltYazi = d.Name + " • " + d.DriveFormat;
                    n.Sag1 = BoyutYaz(d.AvailableFreeSpace) + " boş"; n.Sag2 = BoyutYaz(d.TotalSize);
                    n.Doluluk = d.TotalSize > 0 ? 1f - (float)d.TotalFreeSpace / d.TotalSize : 0;
                    l.Add(n);
                }
                catch (IOException) { } catch (UnauthorizedAccessException) { }
            }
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
                    var n = Yap(i); if (i.FullName.Length <= 3) n.Ad = i.FullName;
                    n.AltYazi = Path.GetDirectoryName(y); l.Add(n);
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
                string nereden = Convert.ToString(i.ExtendedProperty("System.Recycle.DeletedFrom"));
                bool k = i.IsFolder && Directory.Exists((string)i.Path);
                var n = new Dugum { Tur = Tur.Cop, Ad = (string)i.Name, Yol = (string)i.Path, Kabuk = (string)i.Path, AltYazi = nereden };
                try { object t = i.ExtendedProperty("System.Recycle.DateDeleted"); if (t is DateTime) { n.Tarih = ((DateTime)t).ToLocalTime(); n.Sag2 = n.Tarih.ToString("dd.MM.yyyy"); } } catch (COMException) { }
                if (!k) { try { n.Boyut = new FileInfo(n.Yol).Length; n.Sag1 = BoyutYaz(n.Boyut); } catch (IOException) { } }
                n.Simge = k ? "folder" : SimgeBul(Path.GetExtension(n.Yol).TrimStart('.').ToLowerInvariant());
                l.Add(n);
            }
            l.Sort((a, b) => b.Tarih.CompareTo(a.Tarih));
            return l;
        }
    }
}
