package uz.fastbest.kartformat;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Gerçek Android'de (emülatör) her ekranı örnek dosyalarla açar. Bir ekran çökerse test başarısız olur;
 * böylece telefona gitmeden önce yakalanır.
 */
@RunWith(AndroidJUnit4.class)
public class CihazTest {

    private static File dir;
    private static Context ctx;

    @BeforeClass
    public static void ornekler() throws Exception {
        ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        dir = new File(ctx.getCacheDir(), "cihaz-test");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        write("not.txt", "Merhaba\nsatır 2\nğüşıöç\n".getBytes(StandardCharsets.UTF_8));
        write("sayfa.html", "<html><body><h1>Deneme</h1></body></html>".getBytes(StandardCharsets.UTF_8));
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(new File(dir, "arsiv.zip")))) {
            z.putNextEntry(new ZipEntry("klasör/içindeki.txt"));
            z.write("içerik".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("kök.txt"));
            z.write("kök".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        Bitmap b = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.rgb(225, 120, 0));
        try (OutputStream o = new FileOutputStream(new File(dir, "resim.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        PdfDocument pdf = new PdfDocument();
        PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(200, 300, 1).create());
        Canvas c = page.getCanvas();
        Paint p = new Paint();
        p.setTextSize(20);
        c.drawText("Deneme", 20, 40, p);
        pdf.finishPage(page);
        try (OutputStream o = new FileOutputStream(new File(dir, "belge.pdf"))) {
            pdf.writeTo(o);
        }
        pdf.close();
        File db = new File(dir, "veri.db");
        //noinspection ResultOfMethodCallIgnored
        db.delete();
        SQLiteDatabase d = SQLiteDatabase.openOrCreateDatabase(db, null);
        d.execSQL("CREATE TABLE t(a INTEGER, b TEXT)");
        d.execSQL("INSERT INTO t VALUES(1,'bir'),(2,'iki')");
        d.close();
        write("ses.wav", wav());
    }

    private static void write(String name, byte[] data) throws IOException {
        try (OutputStream o = new FileOutputStream(new File(dir, name))) {
            o.write(data);
        }
    }

    /** 1 saniyelik sessiz WAV. */
    private static byte[] wav() {
        int rate = 8000, n = rate;
        byte[] b = new byte[44 + n * 2];
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        return b;
    }

    private static String path(String n) {
        return new File(dir, n).getAbsolutePath();
    }

    private static ArrayList<String> list(String n) {
        ArrayList<String> l = new ArrayList<>();
        l.add(path(n));
        return l;
    }

    /** Ekranı açar, biraz bekler, kapatır. Çökme olursa test süreci düşer. */
    private static Activity open(Intent i) throws InterruptedException {
        Instrumentation ins = InstrumentationRegistry.getInstrumentation();
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity a = ins.startActivitySync(i);
        Thread.sleep(2500);
        ins.waitForIdleSync();
        return a;
    }

    private static void close(Activity a) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(a::finish);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static Intent to(Class<?> c) {
        return new Intent(ctx, c);
    }

    @Test
    public void dosyaYoneticisi() throws Exception {
        close(open(to(ExplorerActivity.class)));
    }

    @Test
    public void kartAraclari() throws Exception {
        close(open(to(MainActivity.class)));
    }

    @Test
    public void goruntuleyiciler() throws Exception {
        close(open(to(TextEditorActivity.class).putExtra("path", path("not.txt"))));
        close(open(to(HexViewerActivity.class).putExtra("path", path("not.txt"))));
        close(open(to(ImageViewerActivity.class).putStringArrayListExtra("paths", list("resim.png"))));
        close(open(to(PdfActivity.class).putExtra("path", path("belge.pdf"))));
        close(open(to(SqliteActivity.class).putExtra("path", path("veri.db"))));
        close(open(to(WebViewerActivity.class).putExtra("path", path("sayfa.html"))));
    }

    @Test
    public void oynaticilar() throws Exception {
        close(open(to(MusicActivity.class).putStringArrayListExtra("paths", list("ses.wav"))));
        ctx.stopService(new Intent(ctx, MusicService.class));
        close(open(to(VideoActivity.class).putStringArrayListExtra("paths", list("ses.wav"))));
    }

    @Test
    public void arsivAcici() throws Exception {
        Activity a = open(to(ArchiveActivity.class).putExtra("path", path("arsiv.zip")));
        java.lang.reflect.Field f = ArchiveActivity.class.getDeclaredField("rows");
        f.setAccessible(true);
        int n = ((java.util.List<?>) f.get(a)).size();
        assertTrue("zip içi listelenmedi: " + n, n == 2);
        close(a);
    }

    @Test
    public void baskaUygulamadanAcma() throws Exception {
        String auth = ctx.getPackageName() + ".files";
        Uri zip = FileProvider.getUriForFile(ctx, auth, new File(dir, "arsiv.zip"));
        Uri txt = FileProvider.getUriForFile(ctx, auth, new File(dir, "not.txt"));
        close(open(to(ArchiveActivity.class).setAction(Intent.ACTION_VIEW)
                .setDataAndType(zip, "application/zip").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)));
        close(open(to(TextEditorActivity.class).setAction(Intent.ACTION_VIEW)
                .setDataAndType(txt, "text/plain").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)));
    }

    @Test
    public void digerEkranlar() throws Exception {
        close(open(to(AppearanceActivity.class)));
        close(open(to(KopruActivity.class)));
        close(open(to(FilesActivity.class)));
        // Görüşme yokken görüşme ekranı kendiliğinden kapanmalı, çökmemeli
        Activity c = open(to(CallActivity.class));
        assertTrue(c.isFinishing() || c.isDestroyed());
    }
}
