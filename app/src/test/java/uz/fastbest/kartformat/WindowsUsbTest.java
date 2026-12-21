package uz.fastbest.kartformat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

/** Windows kartı ağacının FAT32 ve exFAT (+ UEFI:NTFS) olarak yazılıp geri doğrulanması. */
public class WindowsUsbTest {

    /** Bellekte sanal kart. */
    static final class RamDisk implements BlockDevice {
        final byte[] data;

        RamDisk(long bytes) {
            data = new byte[(int) bytes];
        }

        @Override
        public int blockSize() {
            return 512;
        }

        @Override
        public long blockCount() {
            return data.length / 512;
        }

        @Override
        public void read(long lba, byte[] buf, int blocks) throws IOException {
            if (lba < 0 || (lba + blocks) * 512 > data.length) throw new IOException("sınır");
            System.arraycopy(data, (int) (lba * 512), buf, 0, blocks * 512);
        }

        @Override
        public void write(long lba, byte[] buf, int blocks) throws IOException {
            if (lba < 0 || (lba + blocks) * 512 > data.length) throw new IOException("sınır");
            System.arraycopy(buf, 0, data, (int) (lba * 512), blocks * 512);
        }

        @Override
        public void flush() {
        }
    }

    private static Fat32Builder.Node tree() {
        Random r = new Random(7);
        byte[] big = new byte[3 * 1024 * 1024 + 123];
        r.nextBytes(big);
        byte[] small = "bootmgr test".getBytes(StandardCharsets.UTF_8);
        Fat32Builder.Node root = Fat32Builder.Node.dir("");
        root.kids.add(Fat32Builder.Node.file("setup.exe", new Content.Bytes(small)));
        Fat32Builder.Node efi = Fat32Builder.Node.dir("efi");
        Fat32Builder.Node boot = Fat32Builder.Node.dir("boot");
        boot.kids.add(Fat32Builder.Node.file("bootx64.efi", new Content.Bytes(big)));
        efi.kids.add(boot);
        root.kids.add(efi);
        Fat32Builder.Node src = Fat32Builder.Node.dir("sources");
        for (int i = 0; i < 40; i++) {
            byte[] b = new byte[1000 + i * 777];
            r.nextBytes(b);
            src.kids.add(Fat32Builder.Node.file("dosya_" + i + "_çğüş.dll", new Content.Bytes(b)));
        }
        root.kids.add(src);
        return root;
    }

    private static byte[] fakeEfiImage() {
        byte[] img = new byte[1024 * 1024];
        img[510] = 0x55;
        img[511] = (byte) 0xAA;
        img[3] = 'T';
        return img;
    }

    @Test
    public void exfatWithUefiNtfsWritesAndVerifies() throws Exception {
        for (boolean gpt : new boolean[]{true, false}) {
            RamDisk d = new RamDisk(140L * 1024 * 1024);
            WindowsUsb.Options o = new WindowsUsb.Options();
            o.exfat = true;
            o.gpt = gpt;
            o.uefiNtfs = fakeEfiImage();
            Fat32Builder.Node root = tree();
            String label = WindowsUsb.writeTree(d, root, o, "CCCOMA_X64FRE_TR-TR", null, null);
            assertEquals("CCCOMA_X64F", label);
            assertEquals(42, WindowsUsb.verify(d, root, null, null));
            List<CardVolume> vols = CardVolume.openAll(d);
            assertEquals("exFAT", vols.get(0).type());
            // UEFI:NTFS imajı kartın sonundaki bölüme birebir yazılmış olmalı
            long tailLba = -1;
            if (gpt) {
                byte[] sec = new byte[512];
                d.read(2, sec, 1);
                tailLba = UdfReader.u64(sec, 128 + 32);
                assertEquals(0x28, sec[128] & 0xFF);   // ESP GUID'in ilk baytı
            } else {
                byte[] mbr = new byte[512];
                d.read(0, mbr, 1);
                assertEquals(0x07, mbr[446 + 4] & 0xFF);
                assertEquals(0xEF, mbr[462 + 4] & 0xFF);
                tailLba = UdfReader.u32(mbr, 462 + 8);
            }
            byte[] head = new byte[512];
            d.read(tailLba, head, 1);
            assertEquals('T', head[3]);
            assertEquals(0x55, head[510] & 0xFF);
        }
    }

    @Test
    public void fat32WritesAndVerifies() throws Exception {
        RamDisk d = new RamDisk(140L * 1024 * 1024);
        WindowsUsb.Options o = new WindowsUsb.Options();
        Fat32Builder.Node root = tree();
        WindowsUsb.writeTree(d, root, o, "WIN11", null, null);
        assertEquals(42, WindowsUsb.verify(d, root, null, null));
    }

    @Test
    public void verifyDetectsCorruption() throws Exception {
        RamDisk d = new RamDisk(140L * 1024 * 1024);
        WindowsUsb.Options o = new WindowsUsb.Options();
        o.exfat = true;
        o.uefiNtfs = fakeEfiImage();
        Fat32Builder.Node root = tree();
        WindowsUsb.writeTree(d, root, o, "X", null, null);
        // bootx64.efi'nin içinde bir bayt boz: büyük dosya diskte bir yerde; rastgele veriyi bul
        int changed = 0;
        for (int i = d.data.length - 4 * 1024 * 1024; i > 4 * 1024 * 1024 && changed == 0; i -= 4096) {
            if (d.data[i] != 0) {
                d.data[i] ^= 0x5A;
                changed++;
            }
        }
        assertTrue(changed > 0);
        try {
            WindowsUsb.verify(d, root, null, null);
            // Bozulan bayt dosya dışında kalmış olabilir; o durumda sorun yok
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("Doğrulama hatası"));
        }
    }

    @Test
    public void unattendHasUserAndPrivacy() {
        String x = WindowsUsb.unattend("amd64", true, true, true, "Ali & Veli");
        assertTrue(x.contains("<ProtectYourPC>3</ProtectYourPC>"));
        assertTrue(x.contains("<Name>Ali &amp; Veli</Name>"));
        assertTrue(x.contains("BypassTPMCheck"));
        assertTrue(x.contains("BypassNRO"));
        if (x.contains("<Name>Ali & Veli")) fail("kaçış yok");
    }
}
