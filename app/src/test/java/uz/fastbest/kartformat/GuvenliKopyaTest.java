package uz.fastbest.kartformat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * Kopyalama/taşımada dosya kaybı olmamalı: yarım dosya asıl adıyla kalmamalı, bozuk kopya yakalanmalı,
 * taşımada asıl ancak kopyası doğrulanınca silinmeli, yarıda kalan işlem sürdürülebilmeli.
 */
public class GuvenliKopyaTest {

    /** Hedefe yazarken arıza çıkaran dosya sistemi (telefonun işlemi kesmesi / bozuk kart benzetimi). */
    static final class Arizali extends LocalFs {
        int failAfterFiles = -1;   // bu kadar dosyadan sonra yazma kesilir
        boolean corrupt;           // yazılan veride bir bayt bozulur
        int created;

        Arizali(File root) {
            super("hedef", root);
        }

        @Override
        public VNode create(VNode dir, String name, InputStream in, long size, Fat32Formatter.Progress p,
                            DiskOps.Cancel c) throws IOException {
            if (failAfterFiles >= 0 && created >= failAfterFiles) {
                InputStream cut = new FilterInputStream(in) {
                    long n;

                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        if (n > 1000) throw new IOException("kesildi");
                        int r = super.read(b, off, Math.min(len, 500));
                        n += Math.max(0, r);
                        return r;
                    }
                };
                return super.create(dir, name, cut, size, p, c);
            }
            created++;
            if (corrupt) {
                InputStream bad = new FilterInputStream(in) {
                    boolean done;

                    @Override
                    public int read(byte[] b, int off, int len) throws IOException {
                        int r = super.read(b, off, len);
                        if (r > 10 && !done) {
                            b[off + 5] ^= 1;
                            done = true;
                        }
                        return r;
                    }
                };
                return super.create(dir, name, bad, size, p, c);
            }
            return super.create(dir, name, in, size, p, c);
        }
    }

    private static File dir(String n) {
        File d = new File(System.getProperty("java.io.tmpdir"), n + "-" + System.nanoTime());
        assertTrue(d.mkdirs());
        return d;
    }

    private static byte[] rnd(int n, int seed) {
        byte[] b = new byte[n];
        new Random(seed).nextBytes(b);
        return b;
    }

    private static File kaynak() throws IOException {
        File src = dir("kaynak");
        File d = new File(src, "Videolar");
        assertTrue(d.mkdirs());
        for (int i = 1; i <= 5; i++) {
            try (FileOutputStream o = new FileOutputStream(new File(d, "v" + i + ".mp4"))) {
                o.write(rnd(50_000 + i * 1000, i));
            }
        }
        return d;
    }

    private static List<File> parts(File d) {
        List<File> out = new java.util.ArrayList<>();
        File[] k = d.listFiles();
        if (k != null) for (File f : k) {
            if (f.isDirectory()) out.addAll(parts(f));
            else if (f.getName().endsWith(FileOps.PART)) out.add(f);
        }
        return out;
    }

    @Test
    public void kopyalaVeDogrula() throws Exception {
        File d = kaynak();
        File tgt = dir("hedef");
        LocalFs a = new LocalFs("a", d.getParentFile());
        LocalFs b = new LocalFs("b", tgt);
        FileOps ops = new FileOps(null, null, null);
        String msg = ops.copy(Collections.singletonList(a.node(d)), b.root(), false);
        assertEquals(5, ops.verifiedCount());
        assertTrue(msg, msg.contains("5/5 doğrulandı"));
        for (int i = 1; i <= 5; i++) {
            assertTrue(Arrays.equals(Files.readAllBytes(new File(d, "v" + i + ".mp4").toPath()),
                    Files.readAllBytes(new File(tgt, "Videolar/v" + i + ".mp4").toPath())));
        }
        assertTrue(parts(tgt).isEmpty());
    }

    @Test
    public void tasimaKesilirseAsilKaybolmaz() throws Exception {
        File d = kaynak();
        File tgt = dir("hedef");
        LocalFs a = new LocalFs("a", d.getParentFile());
        Arizali b = new Arizali(tgt);
        b.failAfterFiles = 2; // 3. dosyada telefon işlemi keser
        try {
            new FileOps(null, null, null).copy(Collections.singletonList(a.node(d)), b.root(), true);
            fail("hata bekleniyordu");
        } catch (IOException expected) {
        }
        // Taşınan 2 dosya hedefte sağlam, kaynaktan silinmiş; kalan 3 asıl yerinde
        int atSource = d.listFiles().length, atTarget = 0;
        File tv = new File(tgt, "Videolar");
        for (File f : tv.listFiles()) if (!f.getName().endsWith(FileOps.PART)) atTarget++;
        assertEquals(5, atSource + atTarget);
        assertEquals(2, atTarget);
        assertTrue("yarım dosya asıl adıyla kalmamalı", parts(tgt).isEmpty());

        // Devam et: kalanlar taşınır, zaten taşınanlar tekrarlanmaz
        b.failAfterFiles = -1;
        FileOps again = new FileOps(null, null, null).resume(true);
        again.copy(Collections.singletonList(a.node(d)), b.root(), true);
        assertFalse("kaynak klasör taşındıktan sonra silinmeli", d.exists());
        assertEquals(5, tv.listFiles().length);
        for (int i = 1; i <= 5; i++) {
            assertTrue(Arrays.equals(rnd(50_000 + i * 1000, i), Files.readAllBytes(new File(tv, "v" + i + ".mp4").toPath())));
        }
    }

    @Test
    public void bozukKopyaYakalanir() throws Exception {
        File d = kaynak();
        File tgt = dir("hedef");
        LocalFs a = new LocalFs("a", d.getParentFile());
        Arizali b = new Arizali(tgt);
        b.corrupt = true;
        try {
            new FileOps(null, null, null).copy(Collections.singletonList(a.node(new File(d, "v1.mp4"))), b.root(), true);
            fail("bozuk kopya fark edilmedi");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("Doğrulama başarısız"));
        }
        assertTrue("asıl silinmemeli", new File(d, "v1.mp4").isFile());
        assertFalse("bozuk kopya asıl adıyla kalmamalı", new File(tgt, "v1.mp4").exists());
        assertTrue(parts(tgt).isEmpty());
    }

    @Test
    public void telefonKapanincaKalanYarimDosyaTemizlenir() throws Exception {
        File d = kaynak();
        File tgt = dir("hedef");
        File tv = new File(tgt, "Videolar");
        assertTrue(tv.mkdirs());
        // Önceki çalışmadan kalmış yarım dosya (uygulama öldürüldüğünde temizlenemez)
        try (FileOutputStream o = new FileOutputStream(new File(tv, "v3.mp4" + FileOps.PART))) {
            o.write(new byte[123]);
        }
        LocalFs a = new LocalFs("a", d.getParentFile());
        LocalFs b = new LocalFs("b", tgt);
        new FileOps(null, null, null).resume(true).copy(Collections.singletonList(a.node(d)), b.root(), false);
        assertTrue(parts(tgt).isEmpty());
        assertEquals(5, tv.listFiles().length);
        assertEquals(new File(d, "v3.mp4").length(), new File(tv, "v3.mp4").length());
    }

    @Test
    public void zipDenetimi() throws Exception {
        File d = kaynak();
        File tgt = dir("hedef");
        LocalFs a = new LocalFs("a", d.getParentFile());
        LocalFs b = new LocalFs("b", tgt);
        VNode z = new FileOps(null, null, null).zip(Collections.singletonList(a.node(d)), b.root(), "Arsiv.zip", tgt);
        assertEquals("Arsiv.zip", z.name);
        assertEquals(5, FileOps.checkZip(new File(tgt, "Arsiv.zip")));
        assertTrue(parts(tgt).isEmpty());
        // bozuk ZIP yakalanır
        File bad = new File(tgt, "bozuk.zip");
        byte[] zb = Files.readAllBytes(new File(tgt, "Arsiv.zip").toPath());
        zb[zb.length / 2] ^= 0x55;
        Files.write(bad.toPath(), zb);
        try {
            FileOps.checkZip(bad);
            fail("bozuk zip fark edilmedi");
        } catch (IOException expected) {
        }
    }
}
