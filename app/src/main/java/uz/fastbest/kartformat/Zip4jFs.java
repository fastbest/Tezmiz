package uz.fastbest.kartformat;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.AesKeyStrength;
import net.lingala.zip4j.model.enums.CompressionLevel;
import net.lingala.zip4j.model.enums.EncryptionMethod;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Parolalı (AES-256) ZIP dosyası: kasa olarak kullanılır. Bilgisayarda 7-Zip / WinRAR ile
 * aynı parolayla açılabilir. İçine dosya eklenir, silinir, yeniden adlandırılır.
 */
public final class Zip4jFs implements Vfs {

    /** Parolayı doğrulamak için kasanın içine konan küçük şifreli dosya. */
    static final String MARKER = ".kasa";

    private final File file;
    private final char[] pass;
    private final String title;
    private ZipFile zip;
    private VNode root;
    private final Map<String, List<VNode>> kids = new HashMap<>();

    private Zip4jFs(File file, char[] pass, String title) {
        this.file = file;
        this.pass = pass;
        this.title = title;
    }

    /** Yeni boş kasa oluşturur. */
    public static Zip4jFs create(File file, String password, String title) throws IOException {
        if (file.exists()) throw new IOException("Bu adda bir dosya zaten var: " + file.getName());
        Zip4jFs fs = new Zip4jFs(file, password.toCharArray(), title);
        fs.zip = new ZipFile(file, fs.pass);
        fs.zip.addStream(new ByteArrayInputStream("Gravity Manager".getBytes(StandardCharsets.UTF_8)),
                fs.params(MARKER, true));
        fs.reload();
        return fs;
    }

    /** Var olan parolalı ZIP'i açar; parola yanlışsa IOException("Parola yanlış"). */
    public static Zip4jFs open(File file, String password, String title) throws IOException {
        Zip4jFs fs = new Zip4jFs(file, password.toCharArray(), title);
        fs.zip = new ZipFile(file, fs.pass);
        if (!fs.zip.isValidZipFile()) throw new IOException("Geçerli bir ZIP dosyası değil");
        fs.verify();
        fs.reload();
        return fs;
    }

    public static boolean isEncrypted(File f) {
        try {
            ZipFile z = new ZipFile(f);
            return z.isValidZipFile() && z.isEncrypted();
        } catch (Exception e) {
            return false;
        }
    }

    /** En küçük şifreli dosyadan birkaç bayt okuyarak parolayı sınar. */
    private void verify() throws IOException {
        FileHeader best = null;
        for (FileHeader h : zip.getFileHeaders()) {
            if (h.isDirectory() || !h.isEncrypted()) continue;
            if (best == null || h.getUncompressedSize() < best.getUncompressedSize()) best = h;
        }
        if (best == null) return;
        try (InputStream in = zip.getInputStream(best)) {
            byte[] b = new byte[64];
            //noinspection StatementWithEmptyBody
            while (in.read(b) > 0) {
                if (best.getUncompressedSize() > 1 << 20) break;
            }
        } catch (ZipException e) {
            if (e.getType() == ZipException.Type.WRONG_PASSWORD
                    || e.getType() == ZipException.Type.CHECKSUM_MISMATCH) {
                throw new IOException("Parola yanlış");
            }
            throw new IOException(e.getMessage(), e);
        } catch (IOException e) {
            String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if (m.contains("password") || m.contains("crc")) throw new IOException("Parola yanlış");
            throw e;
        }
    }

    private static boolean alreadyCompressed(String name) {
        int d = name.lastIndexOf('.');
        if (d < 0) return false;
        switch (name.substring(d + 1).toLowerCase(Locale.ROOT)) {
            case "mp4": case "mkv": case "webm": case "mov": case "avi": case "3gp": case "m4v": case "ts":
            case "jpg": case "jpeg": case "png": case "webp": case "heic": case "gif":
            case "mp3": case "m4a": case "aac": case "ogg": case "opus": case "flac":
            case "zip": case "7z": case "rar": case "apk": case "gz": case "xz": case "pdf":
                return true;
            default:
                return false;
        }
    }

    private ZipParameters params(String name, boolean encrypt) {
        ZipParameters p = new ZipParameters();
        p.setFileNameInZip(name);
        p.setCompressionLevel(CompressionLevel.NORMAL);
        if (alreadyCompressed(name)) {
            // video/resim/müzik zaten sıkıştırılmış: yeniden sıkıştırmak yalnız yavaşlatır
            p.setCompressionMethod(net.lingala.zip4j.model.enums.CompressionMethod.STORE);
        }
        if (encrypt) {
            p.setEncryptFiles(true);
            p.setEncryptionMethod(EncryptionMethod.AES);
            p.setAesKeyStrength(AesKeyStrength.KEY_STRENGTH_256);
        }
        p.setLastModifiedFileTime(System.currentTimeMillis());
        return p;
    }

    /** ZIP içindeki adları (a/b/c.txt) klasör ağacına çevirir. */
    private synchronized void reload() throws IOException {
        kids.clear();
        root = new VNode(this, null, title, true, 0, file.lastModified(), "", null);
        kids.put("", new ArrayList<VNode>());
        Map<String, VNode> dirs = new HashMap<>();
        dirs.put("", root);
        for (FileHeader h : zip.getFileHeaders()) {
            String name = h.getFileName().replace('\\', '/');
            while (name.startsWith("/")) name = name.substring(1);
            boolean isDir = h.isDirectory() || name.endsWith("/");
            while (name.endsWith("/")) name = name.substring(0, name.length() - 1);
            if (name.isEmpty() || name.equals(MARKER)) continue;
            String[] parts = name.split("/");
            String path = "";
            VNode parent = root;
            for (int i = 0; i < parts.length; i++) {
                String child = path.isEmpty() ? parts[i] : path + "/" + parts[i];
                boolean last = i == parts.length - 1;
                if (!last || isDir) {
                    VNode d = dirs.get(child);
                    if (d == null) {
                        d = new VNode(this, parent, parts[i], true, 0, h.getLastModifiedTimeEpoch(), child, null);
                        dirs.put(child, d);
                        kids.put(child, new ArrayList<VNode>());
                        kids.get(path).add(d);
                    }
                    parent = d;
                } else {
                    kids.get(path).add(new VNode(this, parent, parts[i], false, h.getUncompressedSize(),
                            h.getLastModifiedTimeEpoch(), child, h.getFileName()));
                }
                path = child;
            }
        }
    }

    @Override public String title() { return title; }

    @Override public synchronized VNode root() { return root; }

    public File zipFile() {
        return file;
    }

    @Override
    public synchronized List<VNode> list(VNode dir) {
        List<VNode> l = kids.get(dir.path);
        return l == null ? new ArrayList<VNode>() : new ArrayList<>(l);
    }

    @Override
    /**
     * Rastgele erişimli okuyucu (video ileri/geri sarma için): yalnız sıkıştırılmamış (STORE) girdiler.
     * WinZip AES şifresi CTR kipindedir, her 16 baytlık blok tek başına çözülebilir.
     * null: girdi sıkıştırılmış, baştan sona okumak gerekir.
     */
    public synchronized Seekable seekable(VNode f) throws IOException {
        FileHeader h = zip.getFileHeader((String) f.handle);
        if (h == null || h.isDirectory()) return null;
        net.lingala.zip4j.model.enums.CompressionMethod m = h.getCompressionMethod();
        AesKeyStrength ks = null;
        if (h.isEncrypted()) {
            if (h.getEncryptionMethod() != EncryptionMethod.AES || h.getAesExtraDataRecord() == null) return null;
            m = h.getAesExtraDataRecord().getCompressionMethod();
            ks = h.getAesExtraDataRecord().getAesKeyStrength();
        }
        if (m != net.lingala.zip4j.model.enums.CompressionMethod.STORE) return null;
        long lho = h.getOffsetLocalHeader();
        if (h.getZip64ExtendedInfo() != null && h.getZip64ExtendedInfo().getOffsetLocalHeader() >= 0) {
            lho = h.getZip64ExtendedInfo().getOffsetLocalHeader();
        }
        java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r");
        try {
            byte[] lh = new byte[30];
            raf.seek(lho);
            raf.readFully(lh);
            if (lh[0] != 'P' || lh[1] != 'K' || lh[2] != 3 || lh[3] != 4) throw new IOException("Yerel başlık bozuk");
            int n = (lh[26] & 0xFF) | (lh[27] & 0xFF) << 8;
            int x = (lh[28] & 0xFF) | (lh[29] & 0xFF) << 8;
            long data = lho + 30 + n + x;
            net.lingala.zip4j.crypto.engine.AESEngine engine = null;
            if (ks != null) {
                byte[] salt = new byte[ks.getSaltLength()];
                byte[] ver = new byte[2];
                raf.seek(data);
                raf.readFully(salt);
                raf.readFully(ver);
                byte[] dk = net.lingala.zip4j.crypto.AesCipherUtil.derivePasswordBasedKey(salt, pass, ks,
                        zip.isUseUtf8CharsetForPasswords());
                if (!java.util.Arrays.equals(ver, net.lingala.zip4j.crypto.AesCipherUtil.derivePasswordVerifier(dk, ks))) {
                    throw new IOException("Parola yanlış");
                }
                engine = net.lingala.zip4j.crypto.AesCipherUtil.getAESEngine(dk, ks);
                data += salt.length + 2;
            }
            return new Seekable(raf, data, h.getUncompressedSize(), engine);
        } catch (IOException | RuntimeException e) {
            raf.close();
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage(), e);
        }
    }

    /** Kasadaki bir dosyanın istenen yerinden okuyan akış. */
    static final class Seekable implements java.io.Closeable {
        private final java.io.RandomAccessFile raf;
        private final long data;
        final long size;
        private final net.lingala.zip4j.crypto.engine.AESEngine aes;

        Seekable(java.io.RandomAccessFile raf, long data, long size, net.lingala.zip4j.crypto.engine.AESEngine aes) {
            this.raf = raf;
            this.data = data;
            this.size = size;
            this.aes = aes;
        }

        /** pos'tan başlayıp len bayt veren akış. */
        InputStream from(final long pos, final long len) {
            return new InputStream() {
                long p = pos;
                final long end = Math.min(size, pos + len);
                final byte[] iv = new byte[16];
                final byte[] ks = new byte[16];
                long ksBlock = -1;

                @Override
                public int read() throws IOException {
                    byte[] one = new byte[1];
                    return read(one, 0, 1) <= 0 ? -1 : one[0] & 0xFF;
                }

                @Override
                public int read(byte[] b, int off, int l) throws IOException {
                    if (p >= end) return -1;
                    int want = (int) Math.min(l, end - p);
                    int got;
                    synchronized (raf) {
                        raf.seek(data + p);
                        got = raf.read(b, off, want);
                    }
                    if (got <= 0) return -1;
                    if (aes != null) {
                        for (int i = 0; i < got; i++) {
                            long q = p + i;
                            long blk = q >>> 4;
                            if (blk != ksBlock) {
                                net.lingala.zip4j.crypto.AesCipherUtil.prepareBuffAESIVBytes(iv, (int) (blk + 1));
                                aes.processBlock(iv, ks);
                                ksBlock = blk;
                            }
                            b[off + i] ^= ks[(int) (q & 15)];
                        }
                    }
                    p += got;
                    return got;
                }

                @Override
                public int available() {
                    return (int) Math.min(Integer.MAX_VALUE, end - p);
                }
            };
        }

        @Override
        public void close() throws IOException {
            raf.close();
        }
    }

    /** Videoların anında oynaması için sıkıştırılmış olarak saklanan medya var mı? */
    public synchronized int slowMediaCount() throws IOException {
        int n = 0;
        for (FileHeader h : zip.getFileHeaders()) {
            if (h.isDirectory() || !alreadyCompressed(h.getFileName())) continue;
            net.lingala.zip4j.model.enums.CompressionMethod m = h.getCompressionMethod();
            if (h.isEncrypted() && h.getAesExtraDataRecord() != null) m = h.getAesExtraDataRecord().getCompressionMethod();
            if (m != net.lingala.zip4j.model.enums.CompressionMethod.STORE) n++;
        }
        return n;
    }

    /**
     * Kasayı yeniden yazar: medya sıkıştırılmadan (yalnız şifreli) saklanır, böylece videolar
     * anında açılır ve sarılır. Aynı parola. Eski dosya ancak yenisi tamamlanınca değiştirilir.
     */
    public synchronized void repack(Fat32Formatter.Progress p, DiskOps.Cancel c) throws IOException {
        File tmp = new File(file.getParentFile(), file.getName() + ".yeni");
        if (tmp.exists() && !tmp.delete()) throw new IOException("Geçici dosya silinemedi: " + tmp);
        long total = 0, done = 0;
        List<FileHeader> hs = new ArrayList<>(zip.getFileHeaders());
        for (FileHeader h : hs) total += h.getUncompressedSize();
        if (file.getParentFile() != null && file.getParentFile().getUsableSpace() < file.length() + (50L << 20)) {
            throw new IOException("Yer yetmiyor: kasa kadar boş alan gerekli ("
                    + DiskOps.sizeText(file.length()) + ")");
        }
        ZipFile out = new ZipFile(tmp, pass);
        try {
            byte[] buf = new byte[1 << 16];
            for (FileHeader h : hs) {
                if (c != null && c.isCancelled()) throw new DiskOps.CancelledException();
                String name = h.getFileName();
                ZipParameters zp = params(name, h.isEncrypted() || !h.isDirectory());
                if (h.isDirectory()) {
                    zp = params(name, false);
                    out.addStream(new ByteArrayInputStream(new byte[0]), zp);
                    continue;
                }
                zp.setLastModifiedFileTime(h.getLastModifiedTimeEpoch());
                final long base = done;
                final long tot = total;
                try (InputStream in = zip.getInputStream(h)) {
                    InputStream counting = new FilterInputStream(in) {
                        long d;

                        @Override
                        public int read(byte[] b, int off, int len) throws IOException {
                            if (c != null && c.isCancelled()) throw new DiskOps.CancelledException();
                            int r = super.read(b, off, len);
                            if (r > 0) {
                                d += r;
                                if (p != null) p.onProgress(base + d, Math.max(tot, base + d));
                            }
                            return r;
                        }
                    };
                    out.addStream(counting, zp);
                }
                done += h.getUncompressedSize();
            }
        } catch (IOException | RuntimeException e) {
            try {
                out.close();
            } catch (IOException ignored) {
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw e;
        }
        out.close();
        zip.close();
        File old = new File(file.getParentFile(), file.getName() + ".eski");
        //noinspection ResultOfMethodCallIgnored
        old.delete();
        if (!file.renameTo(old)) throw new IOException("Eski kasa yeniden adlandırılamadı");
        if (!tmp.renameTo(file)) {
            //noinspection ResultOfMethodCallIgnored
            old.renameTo(file);
            zip = new ZipFile(file, pass);
            throw new IOException("Yeni kasa yerine konamadı");
        }
        zip = new ZipFile(file, pass);
        reload();
        //noinspection ResultOfMethodCallIgnored
        old.delete();
    }

    public synchronized InputStream open(VNode f) throws IOException {
        FileHeader h = zip.getFileHeader((String) f.handle);
        if (h == null) throw new IOException("Kasada bulunamadı: " + f.name);
        final InputStream in = zip.getInputStream(h);
        return new FilterInputStream(in) { };
    }

    private String join(VNode dir, String name) {
        return dir.path.isEmpty() ? name : dir.path + "/" + name;
    }

    private String unique(VNode dir, String name) {
        Set<String> names = new HashSet<>();
        for (VNode k : list(dir)) names.add(k.name.toLowerCase(Locale.ROOT));
        if (!names.contains(name.toLowerCase(Locale.ROOT))) return name;
        int dot = name.lastIndexOf('.');
        String b = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; ; i++) {
            String c = b + " (" + i + ")" + ext;
            if (!names.contains(c.toLowerCase(Locale.ROOT))) return c;
        }
    }

    @Override
    public synchronized VNode create(VNode dir, String name, InputStream in, long size,
                                     Fat32Formatter.Progress p, DiskOps.Cancel c) throws IOException {
        name = unique(dir, CardVolume.checkName(name));
        String path = join(dir, name);
        final long[] done = {0};
        InputStream counting = new FilterInputStream(in) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (c != null && c.isCancelled()) throw new DiskOps.CancelledException();
                int r = super.read(b, off, len);
                if (r > 0) {
                    done[0] += r;
                    if (p != null) p.onProgress(done[0], Math.max(done[0], size));
                }
                return r;
            }
        };
        zip.addStream(counting, params(path, true));
        reload();
        return find(path);
    }

    private VNode find(String path) {
        int slash = path.lastIndexOf('/');
        String parent = slash < 0 ? "" : path.substring(0, slash);
        List<VNode> l = kids.get(parent);
        if (l != null) for (VNode v : l) if (v.path.equals(path)) return v;
        return new VNode(this, root, path, false, 0, System.currentTimeMillis(), path, path);
    }

    @Override
    public synchronized VNode mkdir(VNode dir, String name) throws IOException {
        name = unique(dir, CardVolume.checkName(name));
        String path = join(dir, name);
        zip.addStream(new ByteArrayInputStream(new byte[0]), params(path + "/", false));
        reload();
        VNode d = find(path);
        return d;
    }

    /** Öğenin ZIP'teki tüm kayıt adları (klasörse içindekilerle birlikte). */
    private List<String> entries(VNode n) throws IOException {
        List<String> out = new ArrayList<>();
        for (FileHeader h : zip.getFileHeaders()) {
            String name = h.getFileName().replace('\\', '/');
            String clean = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
            if (clean.equals(n.path) || (n.dir && clean.startsWith(n.path + "/"))) out.add(h.getFileName());
        }
        return out;
    }

    @Override
    public synchronized void delete(VNode n, DiskOps.Cancel c) throws IOException {
        List<String> e = entries(n);
        if (!e.isEmpty()) zip.removeFiles(e);
        reload();
    }

    private VNode moveTo(VNode n, VNode parent, String newName) throws IOException {
        String to = join(parent, newName);
        Map<String, String> m = new HashMap<>();
        for (String e : entries(n)) {
            String clean = e.replace('\\', '/');
            m.put(e, to + clean.substring(n.path.length()));
        }
        if (!m.isEmpty()) zip.renameFiles(m);
        reload();
        return find(to);
    }

    @Override
    public synchronized VNode rename(VNode n, String newName) throws IOException {
        return moveTo(n, n.parent == null ? root : n.parent, unique(n.parent == null ? root : n.parent,
                CardVolume.checkName(newName)));
    }

    @Override
    public synchronized VNode move(VNode n, VNode dir) {
        if (dir.fs != this) return null;
        try {
            return moveTo(n, dir, unique(dir, n.name));
        } catch (IOException e) {
            return null;
        }
    }

    @Override public boolean writable() { return true; }

    @Override public long freeBytes() { return -1; }

    @Override public long totalBytes() { return -1; }

    @Override public File localFile(VNode n) { return null; }

    @Override
    public synchronized void close() {
        try {
            if (zip != null) zip.close();
        } catch (IOException ignored) {
        }
        java.util.Arrays.fill(pass, '\0');
    }
}
