package uz.fastbest.kartformat;

import java.io.IOException;
import java.io.InputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;

/** Windows kurulum ISO'sundan UEFI ile açılan FAT32 kurulum kartı hazırlar. */
public final class WindowsUsb {

    /** FAT32'de bir dosya en çok 4 GB - 1 bayt olabilir; parçalar biraz daha küçük tutulur. */
    static final long PART_LIMIT = 4000L * 1024 * 1024;

    public static final class Info {
        UdfReader.Node root;
        String label;
        String arch;
        long contentBytes;
        boolean split;
        int parts;
        boolean hasUnattend;
        long installBytes;
        /** FAT32'ye sığmayan (4 GB üstü, bölünemeyen) dosya; null ise yok. */
        String tooBigForFat;
        private List<Content> swm;
        private UdfReader.Node install;
    }

    /** Kullanıcının ISO yazma ekranında seçtikleri. */
    public static final class Options {
        boolean gpt = true;
        boolean exfat;
        int clusterBytes;          // 0: otomatik (yalnız exFAT)
        String label;
        boolean bypassChecks = true;
        boolean localAccount = true;
        boolean skipPrivacy;
        String userName;           // null/boş: sorulur
        boolean verify = true;
        byte[] uefiNtfs;           // exFAT için UEFI:NTFS bölüm imajı
    }

    private WindowsUsb() {
    }

    public static Info inspect(RandomSource iso) throws IOException {
        UdfReader.Volume vol = UdfReader.read(iso);
        UdfReader.Node root = vol.root;
        UdfReader.Node sources = root.child("sources");
        if (sources == null || !sources.dir) {
            throw new IOException("Bu bir Windows kurulum ISO'su değil (sources klasörü yok)");
        }
        UdfReader.Node install = sources.child("install.wim");
        if (install == null) install = sources.child("install.esd");
        if (install == null) install = sources.child("install.swm");
        if (install == null || install.dir) {
            throw new IOException("ISO'da install.wim / install.esd bulunamadı");
        }
        UdfReader.Node efiBoot = root.path("efi", "boot");
        String arch = null;
        if (efiBoot != null) {
            if (efiBoot.child("bootx64.efi") != null) arch = "amd64";
            else if (efiBoot.child("bootaa64.efi") != null) arch = "arm64";
            else if (efiBoot.child("bootia32.efi") != null) arch = "x86";
        }
        if (arch == null) {
            throw new IOException("Bu ISO UEFI ile açılmayı desteklemiyor (efi\\boot dosyası yok)");
        }

        Info info = new Info();
        info.root = root;
        info.label = vol.label;
        info.arch = arch;
        info.install = install;
        info.hasUnattend = root.child("autounattend.xml") != null;
        info.contentBytes = total(root);
        info.installBytes = install.size;
        info.tooBigForFat = bigFile(root, install);

        if (install.size > Fat32Builder.MAX_FILE) {
            if (!install.name.equalsIgnoreCase("install.wim")) {
                info.tooBigForFat = install.name;
            } else {
                info.swm = WimSplitter.plan(new UdfReader.FileView(iso, install), PART_LIMIT);
                info.split = true;
                info.parts = info.swm.size();
            }
        }
        return info;
    }

    private static long total(UdfReader.Node n) {
        long s = n.dir ? 0 : n.size;
        for (UdfReader.Node k : n.kids) s += total(k);
        return s;
    }

    private static String bigFile(UdfReader.Node n, UdfReader.Node install) {
        for (UdfReader.Node k : n.kids) {
            if (k.dir) {
                String b = bigFile(k, install);
                if (b != null) return b;
            } else if (k != install && k.size > Fat32Builder.MAX_FILE) {
                return k.name;
            }
        }
        return null;
    }

    public static String write(BlockDevice dev, RandomSource iso, Info info, boolean gpt,
                               boolean bypassChecks, boolean localAccount,
                               Fat32Formatter.Progress p, DiskOps.Cancel c) throws IOException {
        Options o = new Options();
        o.gpt = gpt;
        o.bypassChecks = bypassChecks;
        o.localAccount = localAccount;
        o.verify = false;
        return write(dev, iso, info, o, p, c);
    }

    public static String write(BlockDevice dev, RandomSource iso, Info info, Options o,
                               Fat32Formatter.Progress p, DiskOps.Cancel c) throws IOException {
        if (!o.exfat && info.tooBigForFat != null) {
            throw new IOException(info.tooBigForFat + " 4 GB'tan büyük; FAT32'ye yazılamaz. exFAT seçin.");
        }
        if (o.exfat && (o.uefiNtfs == null || o.uefiNtfs.length % 512 != 0)) {
            throw new IOException("UEFI:NTFS açılış bölümü bulunamadı");
        }
        Fat32Builder.Node root = copy(iso, info.root, info, !o.exfat);
        boolean user = o.userName != null && !o.userName.trim().isEmpty();
        boolean wroteUnattend = false;
        if ((o.bypassChecks || o.localAccount || o.skipPrivacy || user) && !info.hasUnattend) {
            byte[] xml = unattend(info.arch, o.bypassChecks, o.localAccount, o.skipPrivacy,
                    user ? o.userName.trim() : null).getBytes(StandardCharsets.UTF_8);
            root.kids.add(Fat32Builder.Node.file("autounattend.xml", new Content.Bytes(xml)));
            wroteUnattend = true;
        }

        String want = o.label != null && !o.label.trim().isEmpty() ? o.label : info.label;
        String label = writeTree(dev, root, o, want, p, c);
        boolean bios = false;
        if (!o.exfat && !o.gpt && BootCode.windowsBios() && root.child("bootmgr") != null) {
            BootCode.install(dev, false);
            bios = true;
        }

        int checked = -1;
        if (o.verify) checked = verify(dev, root, p, c);
        return message(info, o, label, bios, checked, wroteUnattend, user);
    }

    /** Kartı bölümleyip ağacı yazar; kullanılan etiketi döndürür. */
    static String writeTree(BlockDevice dev, Fat32Builder.Node root, Options o, String want,
                            Fat32Formatter.Progress p, DiskOps.Cancel c) throws IOException {
        String label;
        if (o.exfat) {
            label = exfatLabel(want);
            if (label.isEmpty()) label = "WINDOWS";
            final byte[] img = o.uefiNtfs;
            DiskFormatter.VolumeWriter efi = new DiskFormatter.VolumeWriter() {
                @Override
                public long estimateBlocks(long sectors) {
                    return img.length / 512;
                }

                @Override
                public void write(BlockDevice d, long start, long sectors, DiskFormatter.Tracker t)
                        throws IOException {
                    DiskFormatter.writeData(d, start, img, img.length / 512, t);
                }
            };
            DiskFormatter.layoutWithTail(dev, o.gpt, 0x07, label,
                    new ExFatTree(root, label, o.clusterBytes / 512, c), efi, img.length / 512, "UEFI_NTFS", p);
        } else {
            label = Fat32Formatter.cleanLabel(want);
            if (label.isEmpty()) label = "WINDOWS";
            DiskFormatter.layout(dev, o.gpt, 0x0C, label, new Fat32Builder(root, label, c), p);
        }
        return label;
    }

    private static String message(Info info, Options o, String label, boolean bios, int checked,
                                  boolean wroteUnattend, boolean user) {
        StringBuilder sb = new StringBuilder("Tamamlandı. Windows kurulum kartı hazır.\n\n");
        sb.append("Dosya sistemi: ").append(o.exfat ? "exFAT + UEFI:NTFS açılış bölümü" : "FAT32")
                .append(" • ").append(o.gpt ? "GPT" : "MBR").append(" • etiket ").append(label).append('\n');
        if (!o.exfat && info.split) {
            sb.append("install.wim ").append(info.parts).append(" parçaya bölündü (install.swm).\n");
        }
        if (checked >= 0) sb.append("✓ Doğrulandı: ").append(checked).append(" dosyanın hepsi kaynakla birebir aynı.\n");
        if (wroteUnattend) {
            if (o.bypassChecks) sb.append("Windows 11 donanım denetimleri atlanacak.\n");
            if (o.localAccount) sb.append("Kurulumda internetsiz/yerel hesap seçilebilecek.\n");
            if (o.skipPrivacy) sb.append("Gizlilik/veri toplama soruları atlanacak.\n");
            if (user) sb.append("Yerel hesap: ").append(o.userName.trim()).append(" (parolasız; sonra parola koyun).\n");
        } else if (o.bypassChecks || o.localAccount || o.skipPrivacy || user) {
            sb.append("ISO'da zaten autounattend.xml olduğu için Windows ayarları eklenmedi.\n");
        }
        if (o.exfat) {
            sb.append("\nÖNEMLİ: exFAT kart, bilgisayarın BIOS ayarlarında Güvenli Önyükleme (Secure Boot) "
                    + "KAPALIYKEN açılır. Açılmazsa önce onu kapatın.\n");
        } else {
            sb.append(bios ? "\nKart hem UEFI hem eski BIOS'lu bilgisayarlarda açılır.\n"
                    : "\nKart yalnızca UEFI ile açılır.\n");
        }
        sb.append("Bilgisayarı karttan açmak için açılış menüsünü (F12, F11, F9 ya da Esc) kullanın.");
        return sb.toString();
    }

    /** exFAT etiketi: en çok 11 karakter, yasak karakterler atılır. */
    static String exfatLabel(String l) {
        if (l == null) return "";
        StringBuilder b = new StringBuilder();
        for (char ch : l.trim().toCharArray()) {
            if (b.length() >= 11) break;
            if (ch < 0x20 || "\"*/:<>?\\|".indexOf(ch) >= 0) continue;
            b.append(ch);
        }
        return b.toString().trim();
    }

    /** Boş exFAT'ı biçimlendirip ağaçtaki dosyaları içine yazar. */
    private static final class ExFatTree implements DiskFormatter.VolumeWriter {
        private final Fat32Builder.Node root;
        private final String label;
        private final int spc;
        private final DiskOps.Cancel cancel;

        ExFatTree(Fat32Builder.Node root, String label, int spc, DiskOps.Cancel cancel) {
            this.root = root;
            this.label = label;
            this.spc = spc;
            this.cancel = cancel;
        }

        @Override
        public long estimateBlocks(long sectors) throws IOException {
            long data = bytes(root);
            if (data > sectors * 512L / 100 * 97) {
                throw new IOException("Kart bu ISO için küçük: " + DiskOps.sizeText(data) + " gerekli");
            }
            return ExFatFormatter.estimateBlocks(sectors, spc) + (data + 511) / 512;
        }

        @Override
        public void write(BlockDevice dev, long start, long sectors, DiskFormatter.Tracker t) throws IOException {
            ExFatFormatter.formatVolume(dev, start, sectors, label, t, spc);
            ExFatVolume v = new ExFatVolume(new CardVolume.OffsetDevice(dev, start, sectors));
            put(v, v.root(), root, t);
        }

        private void put(ExFatVolume v, CardVolume.Entry dir, Fat32Builder.Node n, final DiskFormatter.Tracker t)
                throws IOException {
            for (Fat32Builder.Node k : n.kids) {
                if (cancel != null && cancel.isCancelled()) throw new DiskOps.CancelledException();
                if (k.dir) {
                    put(v, v.mkdir(dir, k.name), k, t);
                    continue;
                }
                final long[] last = {0};
                try (InputStream in = stream(k.content)) {
                    v.create(dir, k.name, in, k.content.size(), (done, total) -> {
                        long blocks = done / 512 - last[0];
                        if (blocks > 0) {
                            t.add(blocks);
                            last[0] += blocks;
                        }
                    }, cancel);
                }
            }
        }
    }

    private static long bytes(Fat32Builder.Node n) {
        if (!n.dir) return n.content.size();
        long s = 0;
        for (Fat32Builder.Node k : n.kids) s += bytes(k);
        return s;
    }

    /** İçeriği okunabilir akışa çevirir (yazan ayrı iş parçacığında). */
    private static InputStream stream(final Content content) throws IOException {
        final PipedInputStream in = new PipedInputStream(1 << 20);
        final PipedOutputStream out = new PipedOutputStream(in);
        final IOException[] err = {null};
        Thread th = new Thread(() -> {
            try {
                content.writeTo((b, off, len) -> out.write(b, off, len));
            } catch (IOException e) {
                err[0] = e;
            } finally {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
            }
        }, "icerik");
        th.start();
        return new java.io.FilterInputStream(in) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int r = super.read(b, off, len);
                if (r < 0 && err[0] != null) throw err[0];
                return r;
            }
        };
    }

    // ---------------------------------------------------------------- doğrulama

    /** Karttaki dosyaları geri okuyup kaynakla SHA-256 karşılaştırır; doğrulanan dosya sayısını döndürür. */
    static int verify(BlockDevice dev, Fat32Builder.Node root, final Fat32Formatter.Progress p,
                      final DiskOps.Cancel c) throws IOException {
        CardVolume vol = CardVolume.openAll(dev).get(0);
        final long total = bytes(root) * 2 / 512 + 1;
        final long[] done = {0};
        return verifyDir(vol, vol.root(), root, "", p, c, done, total);
    }

    private static int verifyDir(CardVolume vol, CardVolume.Entry dir, Fat32Builder.Node n, String path,
                                 final Fat32Formatter.Progress p, final DiskOps.Cancel c, final long[] done,
                                 final long total) throws IOException {
        List<CardVolume.Entry> list = vol.list(dir);
        int count = 0;
        for (Fat32Builder.Node k : n.kids) {
            if (c != null && c.isCancelled()) throw new DiskOps.CancelledException();
            CardVolume.Entry e = null;
            for (CardVolume.Entry x : list) {
                if (x.name.equalsIgnoreCase(k.name)) {
                    e = x;
                    break;
                }
            }
            String kp = path + "/" + k.name;
            if (e == null) throw new IOException("Doğrulama hatası: kartta yok: " + kp);
            if (k.dir) {
                count += verifyDir(vol, e, k, kp, p, c, done, total);
                continue;
            }
            if (e.size != k.content.size()) throw new IOException("Doğrulama hatası: boyut farklı: " + kp);
            final MessageDigest a = sha(), b = sha();
            k.content.writeTo((buf, off, len) -> {
                a.update(buf, off, len);
                done[0] += len;
                if (p != null) p.onProgress(Math.min(done[0] / 512, total), total);
            });
            vol.read(e, (buf, off, len) -> {
                b.update(buf, off, len);
                done[0] += len;
                if (p != null) p.onProgress(Math.min(done[0] / 512, total), total);
            }, null, c);
            if (!MessageDigest.isEqual(a.digest(), b.digest())) {
                throw new IOException("Doğrulama hatası: içerik farklı: " + kp
                        + "\nKart bozuk ya da sahte olabilir; başka kartla deneyin.");
            }
            count++;
        }
        return count;
    }

    private static MessageDigest sha() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e.getMessage());
        }
    }

    private static Fat32Builder.Node copy(RandomSource iso, UdfReader.Node n, Info info, boolean split) {
        Fat32Builder.Node out = Fat32Builder.Node.dir(n.name);
        for (UdfReader.Node k : n.kids) {
            if (k.dir) {
                out.kids.add(copy(iso, k, info, split));
            } else if (k == info.install && info.split && split) {
                for (int i = 0; i < info.swm.size(); i++) {
                    String name = i == 0 ? "install.swm" : "install" + (i + 1) + ".swm";
                    out.kids.add(Fat32Builder.Node.file(name, info.swm.get(i)));
                }
            } else {
                out.kids.add(Fat32Builder.Node.file(k.name,
                        new Content.Range(new UdfReader.FileView(iso, k), 0, k.size)));
            }
        }
        return out;
    }

    static String unattend(String arch, boolean bypassChecks, boolean localAccount) {
        return unattend(arch, bypassChecks, localAccount, false, null);
    }

    private static String xmlEsc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String unattend(String arch, boolean bypassChecks, boolean localAccount, boolean skipPrivacy,
                           String userName) {
        String comp = " processorArchitecture=\"" + arch + "\" publicKeyToken=\"31bf3856ad364e35\""
                + " language=\"neutral\" versionScope=\"nonSxS\""
                + " xmlns:wcm=\"http://schemas.microsoft.com/WMIConfig/2002/State\""
                + " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"";
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\r\n");
        x.append("<unattend xmlns=\"urn:schemas-microsoft-com:unattend\">\r\n");
        if (bypassChecks) {
            x.append("  <settings pass=\"windowsPE\">\r\n");
            x.append("    <component name=\"Microsoft-Windows-Setup\"").append(comp).append(">\r\n");
            x.append("      <RunSynchronous>\r\n");
            String[] keys = {"BypassTPMCheck", "BypassSecureBootCheck", "BypassRAMCheck"};
            for (int i = 0; i < keys.length; i++) {
                x.append("        <RunSynchronousCommand wcm:action=\"add\"><Order>").append(i + 1)
                        .append("</Order><Path>reg add HKLM\\SYSTEM\\Setup\\LabConfig /v ")
                        .append(keys[i]).append(" /t REG_DWORD /d 1 /f</Path>"
                        + "</RunSynchronousCommand>\r\n");
            }
            x.append("      </RunSynchronous>\r\n");
            x.append("    </component>\r\n");
            x.append("  </settings>\r\n");
        }
        if (localAccount) {
            x.append("  <settings pass=\"specialize\">\r\n");
            x.append("    <component name=\"Microsoft-Windows-Deployment\"").append(comp)
                    .append(">\r\n");
            x.append("      <RunSynchronous>\r\n");
            x.append("        <RunSynchronousCommand wcm:action=\"add\"><Order>1</Order>"
                    + "<Path>reg add HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\OOBE"
                    + " /v BypassNRO /t REG_DWORD /d 1 /f</Path></RunSynchronousCommand>\r\n");
            x.append("      </RunSynchronous>\r\n");
            x.append("    </component>\r\n");
            x.append("  </settings>\r\n");
        }
        if (skipPrivacy || userName != null) {
            x.append("  <settings pass=\"oobeSystem\">\r\n");
            x.append("    <component name=\"Microsoft-Windows-Shell-Setup\"").append(comp).append(">\r\n");
            x.append("      <OOBE>\r\n");
            x.append("        <HideEULAPage>true</HideEULAPage>\r\n");
            if (skipPrivacy) x.append("        <ProtectYourPC>3</ProtectYourPC>\r\n");
            if (userName != null) {
                x.append("        <HideOnlineAccountScreens>true</HideOnlineAccountScreens>\r\n");
                x.append("        <HideLocalAccountScreen>true</HideLocalAccountScreen>\r\n");
            }
            x.append("      </OOBE>\r\n");
            if (userName != null) {
                String u = xmlEsc(userName);
                x.append("      <UserAccounts><LocalAccounts><LocalAccount wcm:action=\"add\">")
                        .append("<Name>").append(u).append("</Name><DisplayName>").append(u)
                        .append("</DisplayName><Group>Administrators</Group>")
                        .append("<Password><Value></Value><PlainText>true</PlainText></Password>")
                        .append("</LocalAccount></LocalAccounts></UserAccounts>\r\n");
            }
            x.append("    </component>\r\n");
            x.append("  </settings>\r\n");
        }
        x.append("</unattend>\r\n");
        return x.toString();
    }
}
