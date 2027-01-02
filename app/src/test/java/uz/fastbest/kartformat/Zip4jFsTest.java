package uz.fastbest.kartformat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.Test;

/** Kasa (parolalı ZIP): ekleme, klasör, ad değiştirme, taşıma, silme, parola. */
public class Zip4jFsTest {

    private static String read(Vfs fs, VNode n) throws IOException {
        try (InputStream in = fs.open(n)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int r;
            while ((r = in.read(b)) > 0) o.write(b, 0, r);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static VNode find(Vfs fs, VNode dir, String name) throws IOException {
        for (VNode k : fs.list(dir)) if (k.name.equals(name)) return k;
        return null;
    }

    private static VNode add(Vfs fs, VNode dir, String name, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        return fs.create(dir, name, new ByteArrayInputStream(b), b.length, null, null);
    }

    @Test
    public void vaultOperations() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "kasa-test-" + System.nanoTime());
        assertTrue(dir.mkdirs());
        File z = new File(dir, "Kasa.zip");
        Zip4jFs fs = Zip4jFs.create(z, "1234", "Kasa");
        VNode root = fs.root();
        assertEquals(0, fs.list(root).size());

        add(fs, root, "a.txt", "merhaba");
        add(fs, root, "ğüş çalışma.txt", "türkçe");
        VNode d = fs.mkdir(root, "Belgeler");
        assertNotNull(find(fs, fs.root(), "Belgeler"));
        add(fs, find(fs, fs.root(), "Belgeler"), "b.txt", "ikinci");
        assertEquals(3, fs.list(fs.root()).size());
        assertEquals("ikinci", read(fs, find(fs, find(fs, fs.root(), "Belgeler"), "b.txt")));

        // ad değiştir
        fs.rename(find(fs, fs.root(), "a.txt"), "c.txt");
        assertNotNull(find(fs, fs.root(), "c.txt"));
        assertEquals("merhaba", read(fs, find(fs, fs.root(), "c.txt")));

        // kasa içinde taşı
        VNode moved = fs.move(find(fs, fs.root(), "c.txt"), find(fs, fs.root(), "Belgeler"));
        assertNotNull(moved);
        assertEquals(null, find(fs, fs.root(), "c.txt"));
        assertEquals("merhaba", read(fs, find(fs, find(fs, fs.root(), "Belgeler"), "c.txt")));

        // dosya sil
        fs.delete(find(fs, fs.root(), "ğüş çalışma.txt"), null);
        assertEquals(null, find(fs, fs.root(), "ğüş çalışma.txt"));

        // klasör ad değiştir, sonra sil
        fs.rename(find(fs, fs.root(), "Belgeler"), "Evrak");
        VNode ev = find(fs, fs.root(), "Evrak");
        assertNotNull(ev);
        assertEquals(2, fs.list(ev).size());
        fs.delete(ev, null);
        assertEquals(0, fs.list(fs.root()).size());
        add(fs, fs.root(), "son.txt", "kalıcı");
        fs.close();

        // yeniden aç: doğru parola
        Zip4jFs again = Zip4jFs.open(z, "1234", "Kasa");
        List<VNode> l = again.list(again.root());
        assertEquals(1, l.size());
        assertEquals("kalıcı", read(again, l.get(0)));
        again.close();
        assertTrue(Zip4jFs.isEncrypted(z));

        // yanlış parola
        try {
            Zip4jFs.open(z, "9999", "Kasa");
            fail("yanlış parola kabul edildi");
        } catch (IOException e) {
            assertEquals("Parola yanlış", e.getMessage());
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[7777];
        int r;
        while ((r = in.read(b)) > 0) o.write(b, 0, r);
        return o.toByteArray();
    }

    /** Kasadaki videonun istenen yerinden okuma (AES-CTR) düz okumayla birebir aynı olmalı. */
    @Test
    public void seekableMatchesSequential() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "kasa-seek-" + System.nanoTime());
        assertTrue(dir.mkdirs());
        Zip4jFs fs = Zip4jFs.create(new File(dir, "K.zip"), "parola ğ1", "K");
        byte[] data = new byte[300_001];
        new java.util.Random(7).nextBytes(data);
        VNode v = fs.create(fs.root(), "film.mp4", new ByteArrayInputStream(data), data.length, null, null);
        byte[] all = readAll(fs.open(v));
        assertTrue(java.util.Arrays.equals(data, all));
        Zip4jFs.Seekable sk = fs.seekable(v);
        assertNotNull("video sıkıştırılmadan saklanmalı", sk);
        assertEquals(data.length, sk.size);
        long[][] cases = {{0, data.length}, {1, 100}, {15, 17}, {16, 16}, {4095, 9000}, {299_990, 11}, {123_457, 50_000}};
        for (long[] c : cases) {
            byte[] got = readAll(sk.from(c[0], c[1]));
            byte[] want = java.util.Arrays.copyOfRange(data, (int) c[0], (int) Math.min(data.length, c[0] + c[1]));
            assertTrue("konum " + c[0], java.util.Arrays.equals(want, got));
        }
        sk.close();
        // metin dosyası sıkıştırılır: rastgele erişim yok, düz okuma çalışır
        VNode t = add(fs, fs.root(), "not.txt", "merhaba merhaba merhaba");
        assertEquals(null, fs.seekable(t));
        fs.close();

        // yanlış parolayla açılmamalı
        try {
            Zip4jFs.open(new File(dir, "K.zip"), "yanlis", "K");
            fail("yanlış parola kabul edildi");
        } catch (IOException expected) {
        }
    }

    /** Eski kasa (video sıkıştırılmış): "Videoları hızlandır" sonrası içerik aynı, parola aynı, video rastgele erişimli. */
    @Test
    public void repackOldVault() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "kasa-repack-" + System.nanoTime());
        assertTrue(dir.mkdirs());
        File z = new File(dir, "Eski.zip");
        Zip4jFs.create(z, "1234", "Eski").close();
        byte[] data = new byte[200_000];
        new java.util.Random(3).nextBytes(data);
        net.lingala.zip4j.ZipFile raw = new net.lingala.zip4j.ZipFile(z, "1234".toCharArray());
        net.lingala.zip4j.model.ZipParameters p = new net.lingala.zip4j.model.ZipParameters();
        p.setFileNameInZip("Klasör/eski film.mp4");
        p.setEncryptFiles(true);
        p.setEncryptionMethod(net.lingala.zip4j.model.enums.EncryptionMethod.AES);
        p.setAesKeyStrength(net.lingala.zip4j.model.enums.AesKeyStrength.KEY_STRENGTH_256);
        raw.addStream(new ByteArrayInputStream(data), p);
        raw.close();

        Zip4jFs fs = Zip4jFs.open(z, "1234", "Eski");
        assertEquals(1, fs.slowMediaCount());
        VNode old = find(fs, find(fs, fs.root(), "Klasör"), "eski film.mp4");
        assertEquals(null, fs.seekable(old));
        fs.repack(null, null);
        assertEquals(0, fs.slowMediaCount());
        VNode v = find(fs, find(fs, fs.root(), "Klasör"), "eski film.mp4");
        assertTrue(java.util.Arrays.equals(data, readAll(fs.open(v))));
        Zip4jFs.Seekable sk = fs.seekable(v);
        assertNotNull(sk);
        assertTrue(java.util.Arrays.equals(java.util.Arrays.copyOfRange(data, 99_999, 100_099),
                readAll(sk.from(99_999, 100))));
        sk.close();
        fs.close();
        assertTrue(!new File(dir, "Eski.zip.yeni").exists());
        assertTrue(!new File(dir, "Eski.zip.eski").exists());
        Zip4jFs again = Zip4jFs.open(z, "1234", "Eski");
        assertEquals(0, again.slowMediaCount());
        again.close();
    }
}
