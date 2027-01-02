package uz.fastbest.kartformat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Uzun işlemler (kopyalama, imaj yazma, biçimlendirme) sürerken uygulamayı ön planda tutar;
 * ekran kapansa ya da başka uygulamaya geçilse de işlem yarıda kalmaz.
 */
public class OpService extends Service {

    private static final String CH = "ops";
    private static final int NID = 7702;
    private static volatile String title = "";
    private static volatile int percent = -1;
    private static volatile boolean running;
    private static long lastNotify;
    private static Context app;
    private static OpService inst;
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /**
     * Servis yalnız 2 saniyeden uzun süren işlemlerde başlatılır. Kısa işlemlerde hiç başlatılmaz;
     * çünkü startForegroundService'ten hemen sonra durdurmak Android 8+ sürümlerinde uygulamayı çökertir.
     */
    private static final Runnable START = () -> {
        if (!running || app == null) return;
        try {
            Intent i = new Intent(app, OpService.class);
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
            else app.startService(i);
        } catch (RuntimeException ignored) {
            // arka planda başlatma yasaksa işlem yine sürer, yalnız bildirim olmaz
        }
    };

    /** İşlem başlarken çağrılır. */
    /** İşlem sürerken telefon uykuya geçip işlemciyi durdurmasın (en çok 6 saat). */
    private static android.os.PowerManager.WakeLock wake;

    private static synchronized void hold(boolean on) {
        try {
            if (on) {
                if (wake == null) {
                    android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(POWER_SERVICE);
                    wake = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "GravityManager:islem");
                    wake.setReferenceCounted(false);
                }
                wake.acquire(6 * 60 * 60 * 1000L);
            } else if (wake != null && wake.isHeld()) {
                wake.release();
            }
        } catch (RuntimeException ignored) {
        }
    }

    public static void begin(Context c, String t) {
        app = c.getApplicationContext();
        hold(true);
        title = t;
        percent = -1;
        running = true;
        MAIN.removeCallbacks(START);
        MAIN.postDelayed(START, 2000);
    }

    /** İlerleme (0..100); sık çağrılabilir, bildirim saniyede en çok bir kez güncellenir. */
    public static void progress(int p) {
        percent = p;
        long now = System.currentTimeMillis();
        if (app == null || now - lastNotify < 1000) return;
        lastNotify = now;
        NotificationManager nm = (NotificationManager) app.getSystemService(NOTIFICATION_SERVICE);
        if (running && inst != null && nm != null) nm.notify(NID, build(app));
    }

    public static void end() {
        running = false;
        hold(false);
        MAIN.post(() -> {
            MAIN.removeCallbacks(START);
            // Servis başladıysa (startForeground çağrıldıysa) kendini kapatır; henüz başlamadıysa
            // onStartCommand önce startForeground çağırıp sonra kapanır.
            if (inst != null) inst.stopSelf();
        });
    }

    private static Notification build(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "İşlemler", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(c, 11, new Intent(c, ExplorerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), fl);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH)
                : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(L.t(title))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        if (percent >= 0) {
            b.setProgress(100, percent, false).setContentText(percent + "%");
        } else {
            b.setProgress(0, 0, true);
        }
        return b.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = build(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NID, n);
            }
        } catch (RuntimeException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        inst = this;
        if (!running) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (inst == this) inst = null;
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
