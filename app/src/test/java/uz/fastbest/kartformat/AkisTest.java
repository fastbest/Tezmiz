package uz.fastbest.kartformat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.Test;

/**
 * Telefonlar arası WiFi paylaşımı ve kasa video akışı: gerçek HTTP sunucusu ve istemcisiyle,
 * telefondaki gibi uçtan uca.
 */
public class AkisTest {

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int r;
        while ((r = in.read(b)) > 0) o.write(b, 0, r);
        in.close();
        return o.toByteArray();
    }

    private static HttpURLConnection get(String url, String range) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(15000);
        if (range != null) c.setRequestProperty("Range", range);
        return c;
    }

    private static File tmpDir(String n) {
        File d = new File(System.getProperty("java.io.tmpdir"), n + "-" + System.nanoTime());
        assertTrue(d.mkdirs());
        return d;
    }

    @Test
    public void wifiPaylasimiUctanUca() throws Exception {
        File root = tmpDir("wifi");
        byte[] video = new byte[500_000];
        new Random(1).nextBytes(video);
        try (FileOutputStream o = new FileOutputStream(new File(root, "film ğ.mp4"))) {
            o.write(video);
        }
        WifiShare srv = WifiShare.start(root, "123456");
        try {
            FtpFs.Server s = new FtpFs.Server();
            s.type = "wifi";
            s.host = "127.0.0.1:" + srv.port;
            s.port = srv.port;
            s.pass = "123456";
            WifiFs fs = new WifiFs(s);

            // listeleme
            List<VNode> l = fs.list(fs.root());
            VNode film = null;
            for (VNode v : l) if (v.name.equals("film ğ.mp4")) film = v;
            assertNotNull("dosya listede yok", film);
            assertEquals(video.length, film.size);

            // tamamını indir
            assertTrue(Arrays.equals(video, readAll(fs.open(film))));

            // yükle
            byte[] up = "merhaba telefon".getBytes(StandardCharsets.UTF_8);
            fs.create(fs.root(), "not.txt", new ByteArrayInputStream(up), up.length, null, null);
            VNode not = null;
            for (VNode v : fs.list(fs.root())) if (v.name.equals("not.txt")) not = v;
            assertNotNull(not);
            assertTrue(Arrays.equals(up, readAll(fs.open(not))));

            // video akışı: ileri sarma (Range)
            String url = fs.streamUrl(film);
            HttpURLConnection c = get(url, "bytes=200000-200999");
            assertEquals(206, c.getResponseCode());
            assertTrue(Arrays.equals(Arrays.copyOfRange(video, 200_000, 201_000), readAll(c.getInputStream())));
            c = get(url, "bytes=-100");
            assertEquals(206, c.getResponseCode());
            assertTrue(Arrays.equals(Arrays.copyOfRange(video, video.length - 100, video.length), readAll(c.getInputStream())));
            c = get(url, "bytes=499990-");
            assertEquals(206, c.getResponseCode());
            assertEquals(10, readAll(c.getInputStream()).length);

            // yanlış kod: dosya verilmez
            c = get("http://127.0.0.1:" + srv.port + "/get?k=000000&p=" + java.net.URLEncoder.encode("film ğ.mp4", "UTF-8"), null);
            String body = new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
            assertTrue(body.contains("kodu girin"));

            // klasör dışına çıkılamaz
            c = get("http://127.0.0.1:" + srv.port + "/get?k=123456&p=..%2F..%2Fetc%2Fpasswd", null);
            assertEquals(400, c.getResponseCode());

            // sesli arama: uygulama bağlamı yokken meşgul döner, çökmez
            c = get("http://127.0.0.1:" + srv.port + "/call?k=123456&n=x&port=5000", null);
            assertEquals(486, c.getResponseCode());
        } finally {
            srv.stop();
        }
    }

    @Test
    public void kasaVideoAkisi() throws Exception {
        File dir = tmpDir("kasa-akis");
        Zip4jFs fs = Zip4jFs.create(new File(dir, "K.zip"), "1234", "K");
        byte[] video = new byte[400_000];
        new Random(2).nextBytes(video);
        VNode v = fs.create(fs.root(), "büyük film.mp4", new ByteArrayInputStream(video), video.length, null, null);
        String url = VaultStream.url(v);
        HttpURLConnection c = get(url, null);
        assertEquals(200, c.getResponseCode());
        assertTrue(Arrays.equals(video, readAll(c.getInputStream())));
        c = get(url, "bytes=350000-350099");
        assertEquals(206, c.getResponseCode());
        assertEquals("bytes 350000-350099/400000", c.getHeaderField("Content-Range"));
        assertTrue(Arrays.equals(Arrays.copyOfRange(video, 350_000, 350_100), readAll(c.getInputStream())));
        c = get(url, "bytes=-64");
        assertEquals(206, c.getResponseCode());
        assertTrue(Arrays.equals(Arrays.copyOfRange(video, video.length - 64, video.length), readAll(c.getInputStream())));
        // kasa kilitlenince adres geçersiz
        VaultStream.forget(fs);
        assertEquals(404, get(url, null).getResponseCode());
        fs.close();
    }
}
