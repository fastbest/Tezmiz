package uz.fastbest.kartformat;

import android.app.Application;
import android.os.Build;
import android.os.Environment;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Yakalanmayan hataları İndirilenler/GravityManager/hata.txt dosyasına yazar. */
public class App extends Application {

    public static File crashFile(android.content.Context c) {
        File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "GravityManager");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return new File(d, "hata.txt");
        File e = c.getExternalFilesDir(null);
        return new File(e != null ? e : c.getFilesDir(), "hata.txt");
    }

    @Override
    public void onCreate() {
        super.onCreate();
        OpJournal.init(this);
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> {
            try {
                File f = crashFile(this);
                if (f.length() > 512 * 1024) f.delete();
                try (PrintWriter w = new PrintWriter(new FileWriter(f, true))) {
                    String ver = "?";
                    try {
                        ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                    } catch (Exception ignored) {
                    }
                    w.println("==== " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())
                            + "  v" + ver + "  Android " + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")  "
                            + Build.MANUFACTURER + " " + Build.MODEL + "  thread=" + t.getName());
                    ex.printStackTrace(w);
                    w.println();
                }
                getSharedPreferences("crash", MODE_PRIVATE).edit().putBoolean("new", true).commit();
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, ex);
        });
    }
}
