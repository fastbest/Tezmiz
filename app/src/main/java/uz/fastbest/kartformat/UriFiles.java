package uz.fastbest.kartformat;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Başka uygulamadan gelen adresin (content:// / file://) telefondaki gerçek dosyasını bulur. */
final class UriFiles {

    private UriFiles() {
    }

    /** Gerçek dosya; bulunamazsa null. */
    static File resolve(Context c, Uri u) {
        if (u == null) return null;
        if ("file".equals(u.getScheme()) && u.getPath() != null) {
            File f = new File(u.getPath());
            return f.isFile() ? f : null;
        }
        String p = u.getPath();
        if (p != null && p.contains("/storage/emulated/")) {
            File f = new File(p.substring(p.indexOf("/storage/emulated/")));
            if (f.isFile()) return f;
        }
        if ("com.android.providers.downloads.documents".equals(u.getAuthority())) {
            try {
                String id = DocumentsContract.getDocumentId(u);
                if (id != null && id.startsWith("raw:")) {
                    File f = new File(id.substring(4));
                    if (f.isFile()) return f;
                }
                if (id != null && id.startsWith("msf:") && Build.VERSION.SDK_INT >= 29) {
                    String d = data(c, MediaStore.Files.getContentUri("external"),
                            MediaStore.MediaColumns._ID + "=?", new String[]{id.substring(4)});
                    if (d != null && new File(d).isFile()) return new File(d);
                }
            } catch (RuntimeException ignored) {
            }
        }
        String d = data(c, u, null, null);
        if (d != null && new File(d).isFile()) return new File(d);
        String name = null;
        long size = -1;
        try (Cursor cur = c.getContentResolver().query(u, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = cur.getString(i);
                int j = cur.getColumnIndex(OpenableColumns.SIZE);
                if (j >= 0 && !cur.isNull(j)) size = cur.getLong(j);
            }
        } catch (RuntimeException ignored) {
        }
        if (name == null && u.getLastPathSegment() != null) name = new File(u.getLastPathSegment()).getName();
        if (name == null || name.isEmpty()) return null;
        File root = Environment.getExternalStorageDirectory();
        File[] places = {new File(root, "Download"), new File(root, "Downloads"), new File(root, "Claude"), root,
                new File(root, "Documents")};
        for (File dir : places) {
            File f = new File(dir, name);
            if (f.isFile() && (size < 0 || f.length() == size)) return f;
        }
        File[] subs = new File(root, "Download").listFiles();
        if (subs != null) for (File sd : subs) {
            if (!sd.isDirectory()) continue;
            File f = new File(sd, name);
            if (f.isFile() && (size < 0 || f.length() == size)) return f;
        }
        return null;
    }

    private static String data(Context c, Uri u, String sel, String[] args) {
        try (Cursor cur = c.getContentResolver().query(u, new String[]{"_data"}, sel, args, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex("_data");
                if (i >= 0) return cur.getString(i);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** Görünen ad. */
    static String name(Context c, Uri u) {
        try (Cursor cur = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0);
        } catch (RuntimeException ignored) {
        }
        String s = u.getLastPathSegment();
        return s == null ? "dosya" : new File(s).getName();
    }

    /** Gerçek dosya yoksa önbelleğe kopyalar (yavaş yol). */
    static File resolveOrCopy(Context c, Uri u) throws IOException {
        File f = resolve(c, u);
        if (f != null) return f;
        File dir = new File(c.getCacheDir(), "acilan");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File out = new File(dir, name(c, u).replace('/', '_'));
        try (InputStream in = c.getContentResolver().openInputStream(u);
             OutputStream os = new FileOutputStream(out)) {
            if (in == null) throw new IOException("Dosya açılamadı");
            byte[] b = new byte[1 << 16];
            int k;
            while ((k = in.read(b)) > 0) os.write(b, 0, k);
        }
        return out;
    }
}
