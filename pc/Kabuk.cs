using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;

namespace Gravity
{
    /// Windows'un kendi simgeleri, klasör adları ve tür yazıları.
    static class Kabuk
    {
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        struct SHFILEINFO { public IntPtr hIcon; public int iIcon; public uint attr; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)] public string ad; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 80)] public string tip; }
        [DllImport("shell32.dll", CharSet = CharSet.Unicode)] static extern IntPtr SHGetFileInfoW(string y, uint a, ref SHFILEINFO i, int n, uint f);
        [DllImport("user32.dll")] static extern bool DestroyIcon(IntPtr h);
        [DllImport("shell32.dll")] static extern int SHGetKnownFolderPath([MarshalAs(UnmanagedType.LPStruct)] Guid g, uint f, IntPtr t, out IntPtr p);

        public static string Ad(string yol, string yoksa) { var i = new SHFILEINFO(); return SHGetFileInfoW(yol, 0, ref i, Marshal.SizeOf(i), 0x200) != IntPtr.Zero && !string.IsNullOrEmpty(i.ad) ? i.ad : yoksa; }
        static Bitmap Al(string yol, uint a, uint f, out string tip)
        {
            var i = new SHFILEINFO(); tip = ""; if (SHGetFileInfoW(yol, a, ref i, Marshal.SizeOf(i), f) == IntPtr.Zero) return null; tip = i.tip;
            if (i.hIcon == IntPtr.Zero) return null; try { using (var k = Icon.FromHandle(i.hIcon)) return k.ToBitmap(); } finally { DestroyIcon(i.hIcon); }
        }
        public static Bitmap Oz(string yol) { string t; return Al(yol, 0, 0x100, out t); }

        public sealed class Bilgi { public Bitmap Ikon; public string Tip; }
        static readonly Dictionary<string, Bilgi> turler = new Dictionary<string, Bilgi>();
        public static Bilgi Turu(string uzanti, bool klasor)
        {
            string k = klasor ? "/" : uzanti; Bilgi b; lock (turler) if (turler.TryGetValue(k, out b)) return b;
            b = new Bilgi(); b.Ikon = Al(klasor ? "x" : "x." + uzanti, klasor ? 0x10u : 0x80u, 0x510, out b.Tip);
            if (klasor) b.Tip = "Dosya klasörü"; else if (string.IsNullOrEmpty(b.Tip)) b.Tip = uzanti.ToUpperInvariant() + " Dosyası";
            lock (turler) turler[k] = b; return b;
        }

        static string Klasor(string g) { IntPtr p; if (SHGetKnownFolderPath(new Guid(g), 0, IntPtr.Zero, out p) != 0) return null; try { return Marshal.PtrToStringUni(p); } finally { Marshal.FreeCoTaskMem(p); } }
        /// Masaüstü, İndirilenler, Belgeler, Resimler, Videolar, Müzik
        public static readonly string[] Bilinen = new[] { "B4BFCC3A-DB2C-424C-B029-7FE99A87C641", "374DE290-123F-4565-9164-39C4925E467B", "FDD39AD0-238F-46AF-ADB4-6C85480369C7", "33E28130-4E1E-4676-835A-98395C3BC3BB", "18989B1D-99B5-455B-841C-AB7C74E4DDFC", "4BD8D571-6D19-48D3-BE97-422220080E43" }.Select(Klasor).Where(x => !string.IsNullOrEmpty(x)).ToArray();
    }

    /// Sıraya konan küçük işleri arka planda yapar; en son istenen önce.
    sealed class Isci
    {
        readonly LinkedList<Action> l = new LinkedList<Action>(); readonly bool sondan;
        public Isci(bool sondan) { this.sondan = sondan; var t = new Thread(Don) { IsBackground = true, Priority = ThreadPriority.BelowNormal }; t.SetApartmentState(ApartmentState.STA); t.Start(); }
        void Don() { for (; ; ) { Action a; lock (l) { while (l.Count == 0) Monitor.Wait(l); a = sondan ? l.Last.Value : l.First.Value; if (sondan) l.RemoveLast(); else l.RemoveFirst(); } try { a(); } catch (Exception) { } } }
        public void Ekle(Action a) { lock (l) { l.AddLast(a); Monitor.Pulse(l); } }
    }

    sealed class Boyut { public long B; public int K, D; public bool Bitti, Eksik, Bayat; }

    /// Klasörlerin içindekilerle birlikte toplam boyutu. Arka planda hesaplanır, sonuç saklanır.
    static class Boyutlar
    {
        static readonly Dictionary<string, Boyut> d = new Dictionary<string, Boyut>(StringComparer.OrdinalIgnoreCase);
        static readonly HashSet<string> sirada = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        static readonly Isci[] isci = { new Isci(false), new Isci(false) }; static int sira;
        public static event Action Degisti;

        public static Boyut Al(string y) { Boyut b; lock (d) return d.TryGetValue(y, out b) ? b : null; }
        public static long Bilinen(string y) { var b = Al(y); return b == null ? -1 : b.B; }
        public static bool Bosta { get { lock (d) return sirada.Count == 0; } }
        /// yol'un kendisi, üstleri ve altları yeniden hesaplanacak (eski sayı o sırada görünmeye devam eder)
        public static void Bayat(string yol)
        {
            if (yol == null) return; string y = yol.TrimEnd('\\') + "\\";
            lock (d) foreach (var k in d) { string x = k.Key.TrimEnd('\\') + "\\"; if (y.StartsWith(x, StringComparison.OrdinalIgnoreCase) || x.StartsWith(y, StringComparison.OrdinalIgnoreCase)) k.Value.Bayat = true; }
        }
        public static void Iste(string y, Func<bool> gerekli)
        {
            lock (d) { Boyut b; if (d.TryGetValue(y, out b) && b.Bitti && !b.Bayat || !sirada.Add(y)) return; }
            isci[Interlocked.Increment(ref sira) & 1].Ekle(() => { try { if (gerekli()) Hesapla(y, gerekli); } finally { lock (d) sirada.Remove(y); } });
        }
        public static Boyut Hesapla(string y, Func<bool> gerekli)
        {
            var b = new Boyut(); bool goster; lock (d) { Boyut e; goster = !(d.TryGetValue(y, out e) && e.Bitti); if (goster) d[y] = b; else e.Bayat = false; }
            var s = new Stack<string>(); s.Push(y); var son = DateTime.UtcNow;
            while (s.Count > 0)
            {
                if (!gerekli()) { lock (d) { Boyut e; if (d.TryGetValue(y, out e)) { if (e == b) d.Remove(y); else e.Bayat = true; } } if (Degisti != null) Degisti(); return null; }
                try
                {
                    foreach (var i in new DirectoryInfo(s.Pop()).EnumerateFileSystemInfos())
                        if ((i.Attributes & FileAttributes.Directory) == 0) { b.B += ((FileInfo)i).Length; b.D++; }
                        else { b.K++; if ((i.Attributes & FileAttributes.ReparsePoint) == 0) s.Push(i.FullName); }
                }
                catch (Exception e) when (e is IOException || e is UnauthorizedAccessException || e is System.Security.SecurityException) { b.Eksik = true; }
                if (goster && (DateTime.UtcNow - son).TotalMilliseconds > 500) { son = DateTime.UtcNow; if (Degisti != null) Degisti(); }
            }
            lock (d) { Boyut e; b.Bayat = d.TryGetValue(y, out e) && e.Bayat; b.Bitti = true; d[y] = b; }
            if (Degisti != null) Degisti(); return b;
        }
    }
}
