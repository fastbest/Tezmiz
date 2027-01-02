package uz.fastbest.kartformat;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Uygulama içi güncelleme: GitHub sürümündeki surum.json'a bakar, yeni APK'yı indirip kurulum ekranını açar. */
final class Guncelle {

    /** Sürümlerin yayınlandığı yerler; en yüksek sürüm hangisindeyse oradan indirilir. */
    static final String[] BASES = {
            "https://github.com/fastbest/Tezmiz/releases/download/latest/",
            "https://github.com/mafiiree-collab/Video-retim-/releases/download/gravity-latest/"};
    static volatile String BASE = BASES[0];
    private static final String CH = "guncelleme";
    private static final int NID = 4063;

    /** İndirme ilerlemesi (ekranda gösterilir). */
    static volatile long indirilen = -1, toplam = -1;
    static volatile boolean indiriliyor;

    private Guncelle() {
    }

    static int myCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String myName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000);
        h.setReadTimeout(60000);
        h.setInstanceFollowRedirects(true);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "GravityManager");
        return h;
    }

    /** GitHub'daki son sürüm: {"kod":81,"ad":"8.25.0"}. Ağ yoksa hata fırlatır. */
    static JSONObject latest() throws Exception {
        JSONObject best = null;
        Exception last = null;
        for (String base : BASES) {
            try {
                JSONObject j = latestFrom(base);
                if (best == null || j.optInt("kod", 0) > best.optInt("kod", 0)) {
                    best = j;
                    BASE = base;
                }
            } catch (Exception e) {
                last = e;
            }
        }
        if (best == null) throw last != null ? last : new IOException("Sürüm bilgisi yok");
        return best;
    }

    private static JSONObject latestFrom(String base) throws Exception {
        HttpURLConnection h = open(base + "surum.json?t=" + System.currentTimeMillis());
        try {
            if (h.getResponseCode() != 200) throw new IOException("Sürüm bilgisi alınamadı: " + h.getResponseCode());
            InputStream in = h.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int k;
            while ((k = in.read(b)) > 0) o.write(b, 0, k);
            in.close();
            return new JSONObject(o.toString("UTF-8"));
        } finally {
            h.disconnect();
        }
    }

    /** Yeni sürüm varsa kaydeder ve bildirim gösterir. Sonucu metin olarak döndürür. */
    static String check(Context c, boolean notify) {
        try {
            JSONObject j = latest();
            int kod = j.optInt("kod", 0);
            String ad = j.optString("ad", "?");
            Kopru.sp(c).edit().putInt("guncel_kod", kod).putString("guncel_ad", ad)
                    .putLong("guncel_kontrol", System.currentTimeMillis()).apply();
            if (kod > myCode(c)) {
                if (notify) notifyUpdate(c, ad);
                return "Yeni sürüm var: " + ad + " (yüklü: " + myName(c) + ")";
            }
            return "Güncel: " + myName(c);
        } catch (Exception e) {
            return "Kontrol edilemedi: " + e.getMessage();
        }
    }

    /** Son kontrolden 15 dakika geçtiyse arka planda kontrol eder. */
    static void checkSometimes(final Context c) {
        try {
            cleanup(c);
        } catch (RuntimeException ignored) {
        }
        long last = Kopru.sp(c).getLong("guncel_kontrol", 0);
        if (System.currentTimeMillis() - last < 15 * 60_000L) return;
        final Context app = c.getApplicationContext();
        new Thread(() -> check(app, true), "guncelle").start();
    }

    /** Uygulama açılınca: yeni sürüm varsa (her sürüm için bir kez) uygulama içinde sorar. */
    static void checkAndPrompt(final Activity a) {
        final Context app = a.getApplicationContext();
        long last = Kopru.sp(app).getLong("guncel_kontrol", 0);
        final boolean fresh = System.currentTimeMillis() - last >= 15 * 60_000L;
        new Thread(() -> {
            if (fresh) check(app, true);
            if (!available(app)) return;
            final int kod = Kopru.sp(app).getInt("guncel_kod", 0);
            if (Kopru.sp(app).getInt("guncel_soruldu", 0) == kod) return;
            a.runOnUiThread(() -> {
                if (a.isFinishing()) return;
                Kopru.sp(app).edit().putInt("guncel_soruldu", kod).apply();
                new L.Builder(a)
                        .setTitle("Yeni sürüm: " + availableName(app))
                        .setMessage("Yüklü sürüm: " + myName(app) + "\nGüncellemek ister misiniz?")
                        .setNegativeButton("Sonra", null)
                        .setPositiveButton("Güncelle", (d, w) -> a.startActivity(
                                new Intent(a, KopruActivity.class).putExtra("guncelle", true)))
                        .show();
            });
        }, "guncelle-sor").start();
    }

    static boolean available(Context c) {
        return Kopru.sp(c).getInt("guncel_kod", 0) > myCode(c);
    }

    static String availableName(Context c) {
        return Kopru.sp(c).getString("guncel_ad", "");
    }

    private static void notifyUpdate(Context c, String ad) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CH, "Güncellemeler",
                        NotificationManager.IMPORTANCE_DEFAULT));
            }
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            Intent i = new Intent(c, KopruActivity.class).putExtra("guncelle", true);
            PendingIntent open = PendingIntent.getActivity(c, 23, i, fl);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH)
                    : new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Gravity Manager " + ad + " hazır")
                    .setContentText("Güncellemek için dokun")
                    .setContentIntent(open)
                    .setAutoCancel(true);
            nm.notify(NID, b.build());
        } catch (RuntimeException ignored) {
        }
    }

    interface Done {
        void done(String error);
    }

    /** İndirilen yeni sürüm: kurulana kadar saklanır (ilk kurulum olmazsa yeniden indirmeye gerek kalmaz). */
    static File savedApk(Context c) {
        File dir = c.getExternalFilesDir(null) != null ? c.getExternalFilesDir(null) : c.getFilesDir();
        return new File(dir, "GravityManager-yeni.apk");
    }

    /** APK dosyasının sürüm kodu; bozuksa -1. */
    static int apkCode(Context c, File f) {
        if (!f.isFile()) return -1;
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
            if (pi == null || !c.getPackageName().equals(pi.packageName)) return -1;
            //noinspection deprecation
            return pi.versionCode;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** Yeni sürüm kurulduysa saklanan APK'yı siler. */
    static void cleanup(Context c) {
        File f = savedApk(c);
        if (f.isFile() && apkCode(c, f) <= myCode(c)) //noinspection ResultOfMethodCallIgnored
            f.delete();
        File dir = c.getExternalCacheDir() != null ? c.getExternalCacheDir() : c.getCacheDir();
        //noinspection ResultOfMethodCallIgnored
        new File(dir, "GravityManager-yeni.apk").delete();
    }

    /** APK'yı indirir ve kurulum ekranını açar. Bitince done() ana iş parçacığında çağrılır. */
    static void downloadAndInstall(final Activity a, final Done done) {
        if (indiriliyor) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (RuntimeException ignored) {
            }
            done.done("Önce \"Bu kaynaktan izin ver\"i aç, sonra tekrar Güncelle'ye bas.");
            return;
        }
        indiriliyor = true;
        indirilen = 0;
        toplam = -1;
        new Thread(() -> {
            String err = null;
            final File apk = savedApk(a);
            final File part = new File(apk.getPath() + ".part");
            try {
                // Daha önce indirilip kurulamamış yeni sürüm duruyorsa yeniden indirme
                int have = apkCode(a, apk);
                int want = -1;
                try {
                    JSONObject j = latest();
                    if (j != null) want = j.optInt("kod", -1);
                } catch (Exception ignored) {
                }
                if (have > myCode(a) && (want < 0 || have >= want)) {
                    indirilen = toplam = apk.length();
                } else {
                HttpURLConnection h = open(BASE + "GravityManager.apk?t=" + System.currentTimeMillis());
                try {
                    if (h.getResponseCode() != 200) throw new IOException("İndirme hatası " + h.getResponseCode());
                    try {
                        toplam = Long.parseLong(h.getHeaderField("Content-Length"));
                    } catch (RuntimeException ignored) {
                    }
                    InputStream in = h.getInputStream();
                    OutputStream os = new FileOutputStream(part);
                    try {
                        byte[] b = new byte[65536];
                        int k;
                        while ((k = in.read(b)) > 0) {
                            os.write(b, 0, k);
                            indirilen += k;
                        }
                    } finally {
                        os.close();
                        in.close();
                    }
                } finally {
                    h.disconnect();
                }
                if (toplam > 0 && part.length() != toplam) throw new IOException("İndirme yarım kaldı");
                if (apkCode(a, part) <= 0) throw new IOException("İnen dosya bozuk, tekrar deneyin");
                //noinspection ResultOfMethodCallIgnored
                apk.delete();
                if (!part.renameTo(apk)) throw new IOException("Dosya kaydedilemedi");
                }
            } catch (Exception e) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                err = "İndirilemedi: " + e.getMessage();
            }
            indiriliyor = false;
            final String fe = err;
            a.runOnUiThread(() -> {
                if (fe == null) {
                    try {
                        Uri u = FileProvider.getUriForFile(a, a.getPackageName() + ".files", apk);
                        Intent i = new Intent(Intent.ACTION_VIEW)
                                .setDataAndType(u, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        a.startActivity(i);
                    } catch (RuntimeException e) {
                        done.done("Kurulum açılamadı: " + e.getMessage());
                        return;
                    }
                }
                done.done(fe);
            });
        }, "guncelle-indir").start();
    }
}
