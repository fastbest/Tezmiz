using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Threading;

namespace Gravity
{
    static class Islem
    {
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        struct SHFILEOPSTRUCT
        {
            public IntPtr hwnd; public uint wFunc; [MarshalAs(UnmanagedType.LPWStr)] public string pFrom; [MarshalAs(UnmanagedType.LPWStr)] public string pTo;
            public ushort fFlags; [MarshalAs(UnmanagedType.Bool)] public bool fAnyOperationsAborted; public IntPtr hNameMappings; [MarshalAs(UnmanagedType.LPWStr)] public string lpszProgressTitle;
        }
        [DllImport("shell32.dll", CharSet = CharSet.Unicode)] static extern int SHFileOperationW(ref SHFILEOPSTRUCT s);
        [DllImport("shell32.dll", CharSet = CharSet.Unicode)] public static extern int SHEmptyRecycleBin(IntPtr h, string kok, uint f);
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool MoveFileW(string a, string b);

        /// Kopyala / taşı / sil işini Windows'un kendi motoru yapar: ilerleme, çakışma sorusu ve yönetici izni oradan gelir.
        /// Dönüş: null = tamam, "" = kullanıcı vazgeçti, diğer = hata yazısı
        static string Yaptir(IntPtr sahip, uint is_, IEnumerable<string> kaynak, string hedef, ushort bayrak)
        {
            var s = new SHFILEOPSTRUCT { hwnd = sahip, wFunc = is_, pFrom = string.Join("\0", kaynak) + "\0\0", pTo = hedef == null ? null : hedef + "\0\0", fFlags = bayrak };
            int r = SHFileOperationW(ref s);
            if (s.fAnyOperationsAborted || r == 1223 || r == 0x75) return "";
            return r == 0 ? null : "İşlem tamamlanamadı (Windows kodu 0x" + r.ToString("X") + ")";
        }

        public static string Denetle(IEnumerable<string> kaynak, string hedef, bool tasi)
        {
            string h = Uc(Path.GetFullPath(hedef));
            foreach (var k in kaynak)
            {
                string t = Uc(Path.GetFullPath(k));
                if (Directory.Exists(k) && h.StartsWith(t, StringComparison.OrdinalIgnoreCase)) return "\"" + Path.GetFileName(k) + "\" kendi içine kopyalanamaz.";
                if (tasi && string.Equals(Uc(Path.GetDirectoryName(Path.GetFullPath(k)) ?? ""), h, StringComparison.OrdinalIgnoreCase)) return "Öğe zaten bu klasörde.";
            }
            return null;
        }
        static string Uc(string s) { return s.TrimEnd('\\') + "\\"; }

        const ushort GERIAL = 0x40, KLASORSORMA = 0x200, SORMA = 0x10, ADVER = 0x8, KALICIUYAR = 0x4000;
        public static string Kopyala(IntPtr s, IList<string> k, string h, bool sessiz = false)
        {
            string e = Denetle(k, h, false); if (e != null) return e;
            // aynı klasöre kopyalanıyorsa "- Kopya" adı verilir, üzerine yazılmaz
            bool ayni = k.Any(x => string.Equals(Uc(Path.GetDirectoryName(Path.GetFullPath(x)) ?? ""), Uc(Path.GetFullPath(h)), StringComparison.OrdinalIgnoreCase));
            return Yaptir(s, 2, k, h, (ushort)(GERIAL | KLASORSORMA | (ayni ? ADVER : 0) | (sessiz ? 0x414 : 0)));
        }
        public static string Tasi(IntPtr s, IList<string> k, string h, bool sessiz = false)
        {
            return Denetle(k, h, true) ?? Yaptir(s, 1, k, h, (ushort)(GERIAL | KLASORSORMA | (sessiz ? 0x414 : 0)));
        }
        /// Çöp kutusuna gönderir; çöp kutusu olmayan yerde (USB bellek) Windows kalıcı silmeyi ayrıca sorar.
        public static string Sil(IntPtr s, IList<string> k, bool sessiz = false)
        {
            return Yaptir(s, 3, k, null, (ushort)(GERIAL | SORMA | (sessiz ? 0x404 : KALICIUYAR)));
        }

        static readonly Environment.SpecialFolder[] ozel = { Environment.SpecialFolder.Windows, Environment.SpecialFolder.ProgramFiles, Environment.SpecialFolder.ProgramFilesX86, Environment.SpecialFolder.UserProfile, Environment.SpecialFolder.CommonApplicationData, Environment.SpecialFolder.System };
        /// Silinmesi / taşınması bilgisayarı bozacak yerler.
        public static bool Korunan(string yol)
        {
            string y = Uc(Path.GetFullPath(yol));
            if (y.Length <= 3) return true;
            string win = Uc(Environment.GetFolderPath(Environment.SpecialFolder.Windows));
            if (y.StartsWith(win, StringComparison.OrdinalIgnoreCase)) return true;
            return ozel.Select(x => Environment.GetFolderPath(x)).Concat(Gravity.Kabuk.Bilinen).Where(x => x.Length > 0).Any(x => Uc(x).StartsWith(y, StringComparison.OrdinalIgnoreCase));
        }

        public static string AdHatasi(string ad)
        {
            if (string.IsNullOrWhiteSpace(ad) || ad.Trim('.', ' ').Length == 0) return "Ad boş olamaz.";
            if (ad.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0) return "Adda şu işaretler olamaz:  \\ / : * ? \" < > |";
            if (ad.EndsWith(".") || ad.EndsWith(" ")) return "Ad nokta veya boşlukla bitemez.";
            return null;
        }
        public static string AdDegistir(string yol, string yeni)
        {
            string e = AdHatasi(yeni); if (e != null) return e;
            string h = Path.Combine(Path.GetDirectoryName(yol), yeni);
            if (string.Equals(h, yol, StringComparison.Ordinal)) return null;
            if (!string.Equals(h, yol, StringComparison.OrdinalIgnoreCase) && (File.Exists(h) || Directory.Exists(h))) return "\"" + yeni + "\" zaten var.";
            return MoveFileW(yol, h) ? null : new System.ComponentModel.Win32Exception(Marshal.GetLastWin32Error()).Message;
        }
        /// * = eski ad (uzantısız), # = sıra numarası; uzantı korunur
        public static string Kalip(string kalip, string yol, int sira, int basamak)
        {
            bool k = Directory.Exists(yol); string ad = Path.GetFileName(yol), uz = k ? "" : Path.GetExtension(ad);
            return kalip.Replace("#", sira.ToString().PadLeft(basamak, '0')).Replace("*", k ? ad : Path.GetFileNameWithoutExtension(ad)) + uz;
        }

        public static string Bos(string klasor, string ad)
        {
            string g = Path.GetFileNameWithoutExtension(ad), u = Path.GetExtension(ad), y = Path.Combine(klasor, ad);
            for (int i = 2; File.Exists(y) || Directory.Exists(y); i++) y = Path.Combine(klasor, g + " (" + i + ")" + u);
            return y;
        }

        static void Topla(string yol, string goreli, List<KeyValuePair<string, string>> c, List<string> atlanan, CancellationToken t)
        {
            t.ThrowIfCancellationRequested();
            var a = File.GetAttributes(yol);
            if ((a & FileAttributes.Directory) == 0) { c.Add(new KeyValuePair<string, string>(yol, goreli)); return; }
            if ((a & FileAttributes.ReparsePoint) != 0) { atlanan.Add(yol); return; }
            c.Add(new KeyValuePair<string, string>(null, goreli + "/"));
            string[] ic; try { ic = Directory.GetFileSystemEntries(yol); } catch (UnauthorizedAccessException) { atlanan.Add(yol); return; }
            foreach (var x in ic) Topla(x, goreli + "/" + Path.GetFileName(x), c, atlanan, t);
        }

        public static List<string> ZipYap(IList<string> kaynak, string hedef, Action<float> ilerle, CancellationToken t)
        {
            var c = new List<KeyValuePair<string, string>>(); var atlanan = new List<string>();
            foreach (var k in kaynak) Topla(k, Path.GetFileName(k), c, atlanan, t);
            long top = 0, bit = 0; foreach (var x in c) if (x.Key != null) try { top += new FileInfo(x.Key).Length; } catch (IOException) { }
            string g = hedef + ".yarim"; byte[] b = new byte[1 << 17]; bool tamam = false;
            var fs = new FileStream(g, FileMode.CreateNew, FileAccess.Write);
            try
            {
                using (fs) using (var z = new ZipArchive(fs, ZipArchiveMode.Create))
                    foreach (var x in c)
                    {
                        t.ThrowIfCancellationRequested();
                        if (x.Key == null) { z.CreateEntry(x.Value); continue; }
                        if (string.Equals(x.Key, g, StringComparison.OrdinalIgnoreCase)) continue;
                        FileStream f;
                        try { f = new FileStream(x.Key, FileMode.Open, FileAccess.Read, FileShare.ReadWrite); }
                        catch (Exception e) when (e is IOException || e is UnauthorizedAccessException) { atlanan.Add(x.Key); continue; }
                        using (f)
                        {
                            var en = z.CreateEntry(x.Value, CompressionLevel.Optimal);
                            var d = File.GetLastWriteTime(x.Key); if (d.Year >= 1980 && d.Year < 2107) en.LastWriteTime = d;
                            using (var o = en.Open()) { int n; while ((n = f.Read(b, 0, b.Length)) > 0) { t.ThrowIfCancellationRequested(); o.Write(b, 0, n); bit += n; ilerle(top > 0 ? (float)bit / top : 0); } }
                        }
                    }
                File.Move(g, hedef); tamam = true;
            }
            finally { if (!tamam) File.Delete(g); }
            return atlanan;
        }

        /// Yeni, boş bir klasöre çıkarır; arşivdeki "..\" gibi yollar dışarı yazamaz.
        public static void ZipAc(string zip, string klasor, Action<float> ilerle, CancellationToken t)
        {
            string kok = Uc(Path.GetFullPath(klasor)); byte[] b = new byte[1 << 17];
            using (var z = ZipFile.OpenRead(zip))
            {
                Directory.CreateDirectory(klasor); bool tamam = false;
                try
                {
                    long top = z.Entries.Sum(x => x.Length), bit = 0;
                    foreach (var e in z.Entries)
                    {
                        t.ThrowIfCancellationRequested();
                        string h = Path.GetFullPath(Path.Combine(kok, e.FullName.Replace('/', '\\')));
                        if (!Uc(h).StartsWith(kok, StringComparison.OrdinalIgnoreCase)) throw new InvalidDataException("Arşivde güvensiz bir dosya yolu var: " + e.FullName);
                        if (e.FullName.EndsWith("/") || e.FullName.EndsWith("\\")) { Directory.CreateDirectory(h); continue; }
                        Directory.CreateDirectory(Path.GetDirectoryName(h));
                        using (var i = e.Open()) using (var o = new FileStream(h, FileMode.CreateNew))
                        { int n; while ((n = i.Read(b, 0, b.Length)) > 0) { t.ThrowIfCancellationRequested(); o.Write(b, 0, n); bit += n; ilerle(top > 0 ? Math.Min(1f, (float)bit / top) : 0); } }
                        try { File.SetLastWriteTime(h, e.LastWriteTime.DateTime); } catch (ArgumentException) { }
                    }
                    tamam = true;
                }
                finally { if (!tamam) Directory.Delete(klasor, true); }
            }
        }

        public static string[] Hash(string yol, Action<float> ilerle, CancellationToken t)
        {
            using (var m = MD5.Create()) using (var s1 = SHA1.Create()) using (var s2 = SHA256.Create())
            using (var f = new FileStream(yol, FileMode.Open, FileAccess.Read, FileShare.ReadWrite, 1 << 20, FileOptions.SequentialScan))
            {
                HashAlgorithm[] h = { m, s1, s2 }; byte[] b = new byte[1 << 20]; long bit = 0; int n;
                while ((n = f.Read(b, 0, b.Length)) > 0)
                {
                    t.ThrowIfCancellationRequested();
                    foreach (var x in h) x.TransformBlock(b, 0, n, null, 0);
                    bit += n; ilerle((float)bit / Math.Max(1, f.Length));
                }
                return h.Select(x => { x.TransformFinalBlock(b, 0, 0); return BitConverter.ToString(x.Hash).Replace("-", "").ToLowerInvariant(); }).ToArray();
            }
        }

        public static List<string> Ara(string kok, string soz, bool gizli, int sinir, CancellationToken t)
        {
            var c = new List<string>(); var y = new Stack<string>(); y.Push(kok);
            var kul = System.Globalization.CultureInfo.CurrentCulture.CompareInfo;
            while (y.Count > 0 && c.Count < sinir)
            {
                t.ThrowIfCancellationRequested();
                try
                {
                    foreach (var i in new DirectoryInfo(y.Pop()).EnumerateFileSystemInfos())
                    {
                        if (t.IsCancellationRequested) break;
                        if (!gizli && Listele.Gizli(i.Attributes)) continue;
                        if (kul.IndexOf(i.Name, soz, System.Globalization.CompareOptions.IgnoreCase) >= 0) { c.Add(i.FullName); if (c.Count >= sinir) break; }
                        if ((i.Attributes & FileAttributes.Directory) != 0 && (i.Attributes & FileAttributes.ReparsePoint) == 0) y.Push(i.FullName);
                    }
                }
                catch (Exception e) when (e is IOException || e is UnauthorizedAccessException || e is System.Security.SecurityException) { }
            }
            return c;
        }

        /// Çöp kutusundaki öğeleri eski yerine döndürür (STA).
        public static int GeriYukle(ICollection<string> yollar)
        {
            int n = 0; dynamic sh = Activator.CreateInstance(Type.GetTypeFromProgID("Shell.Application"));
            var l = new List<dynamic>(); foreach (dynamic i in sh.NameSpace(10).Items()) if (yollar.Contains((string)i.Path)) l.Add(i);
            foreach (var i in l) { i.InvokeVerb("undelete"); n++; }
            return n;
        }

        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        struct SHELLEXECUTEINFO
        {
            public int cbSize; public uint fMask; public IntPtr hwnd; [MarshalAs(UnmanagedType.LPWStr)] public string lpVerb, lpFile, lpParameters, lpDirectory;
            public int nShow; public IntPtr hInstApp, lpIDList; [MarshalAs(UnmanagedType.LPWStr)] public string lpClass; public IntPtr hkeyClass; public uint dwHotKey; public IntPtr hIcon, hProcess;
        }
        [DllImport("shell32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool ShellExecuteExW(ref SHELLEXECUTEINFO s);
        public static void Ozellik(IntPtr h, string yol)
        {
            var s = new SHELLEXECUTEINFO { hwnd = h, lpVerb = "properties", lpFile = yol, nShow = 5, fMask = 0xC }; s.cbSize = Marshal.SizeOf(s); ShellExecuteExW(ref s);
        }
    }

    /// Windows'un kendi küçük resim önbelleğinden önizleme alır.
    static class Kucuk
    {
        [ComImport, Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IFabrika { [PreserveSig] int GetImage(SIZE s, int f, out IntPtr h); }
        [StructLayout(LayoutKind.Sequential)] struct SIZE { public int cx, cy; }
        [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)] static extern void SHCreateItemFromParsingName(string p, IntPtr c, [MarshalAs(UnmanagedType.LPStruct)] Guid g, out IFabrika o);
        [DllImport("gdi32.dll")] static extern bool DeleteObject(IntPtr h);
        public static System.Drawing.Bitmap Al(string yol, int boy)
        {
            IntPtr h = IntPtr.Zero;
            try
            {
                IFabrika f; SHCreateItemFromParsingName(yol, IntPtr.Zero, typeof(IFabrika).GUID, out f);
                if (f.GetImage(new SIZE { cx = boy, cy = boy }, 8, out h) != 0 || h == IntPtr.Zero) return null;
                return System.Drawing.Image.FromHbitmap(h);
            }
            catch (Exception) { return null; }
            finally { if (h != IntPtr.Zero) DeleteObject(h); }
        }
    }
}
