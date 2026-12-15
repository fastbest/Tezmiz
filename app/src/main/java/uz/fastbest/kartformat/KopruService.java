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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Claude köprüsünü arka planda çalıştırır: otomatik açıksa 20 saniyede bir, değilse bir kez eşitler. */
public class KopruService extends Service {

    static final String ACT_ONCE = "uz.fastbest.kartformat.KOPRU_ONCE";
    private static final String CH = "kopru";
    private static final int NID = 4061;
    /** Komut gelince hızlı kontrol, uzun süre iş yoksa yavaşlar (GitHub'da 304 yanıtları kota harcamaz). */
    static long period(Context c) {
        long idle = System.currentTimeMillis() - Kopru.sp(c).getLong("active", 0);
        if (idle < 15 * 60_000L) return 3000;
        if (idle < 60 * 60_000L) return 10000;
        return 30000;
    }

    private android.os.PowerManager.WakeLock wl;

    private final Object waiter = new Object();
    private volatile boolean alive, kick;
    private Thread worker;

    static void start(Context c, boolean once) {
        Intent i = new Intent(c, KopruService.class);
        if (once) i.setAction(ACT_ONCE);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (RuntimeException e) {
            Kopru.log(c, "Servis başlatılamadı: " + e.getMessage());
        }
    }

    static void stop(Context c) {
        c.stopService(new Intent(c, KopruService.class));
    }

    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private String lastText = "";
    private boolean wasBusy;
    /** Bir iş sürerken bildirimde ilerleme çubuğu gösterir. */
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            String is = Kopru.isAd;
            if (is != null) {
                wasBusy = true;
                int pc = Kopru.percent();
                String step = Kopru.adimToplam > 1 ? " (" + Math.min(Kopru.adim + 1, Kopru.adimToplam) + "/" + Kopru.adimToplam + ")" : "";
                try {
                    Notification.Builder b = builder("Claude çalışıyor: " + is + step);
                    b.setProgress(100, Math.max(0, pc), pc < 0);
                    ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, b.build());
                } catch (RuntimeException ignored) {
                }
                ui.postDelayed(this, 1000);
            } else {
                if (wasBusy) show(lastText);
                wasBusy = false;
                ui.postDelayed(this, 1500);
            }
        }
    };

    private Notification note(String text) {
        return builder(text).build();
    }

    private Notification.Builder builder(String text) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "Claude köprüsü", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 22, new Intent(this, KopruActivity.class), fl);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Claude köprüsü")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
    }

    private void show(String text) {
        lastText = text;
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, note(text));
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NID, note("Eşitleniyor…"), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NID, note("Eşitleniyor…"));
            }
        } catch (RuntimeException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        alive = true;
        ui.removeCallbacks(ticker);
        ui.postDelayed(ticker, 1000);
        if (worker == null || !worker.isAlive()) {
            worker = new Thread(this::loop, "kopru");
            worker.start();
        } else {
            synchronized (waiter) {
                kick = true;
                waiter.notifyAll();
            }
        }
        return auto() ? START_STICKY : START_NOT_STICKY;
    }

    private boolean auto() {
        return Kopru.sp(this).getBoolean("auto", false);
    }

    private void loop() {
        while (alive) {
            String hm = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
            try {
                // Ekran kapalıyken de işlem yarıda kalmasın
                if (wl == null) {
                    wl = ((android.os.PowerManager) getSystemService(POWER_SERVICE))
                            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "gravity:kopru");
                    wl.setReferenceCounted(false);
                }
                wl.acquire(30 * 60_000L);
                int n;
                try {
                    n = Kopru.sync(this);
                } finally {
                    if (wl.isHeld()) wl.release();
                }
                int w = Kopru.waiting(this).length();
                Guncelle.checkSometimes(this);
                long per = period(this) / 1000;
                show((n > 0 ? n + " komut uygulandı • " : "") + (w > 0 ? w + " onay bekliyor • " : "")
                        + "son kontrol " + hm + " • " + per + " sn'de bir");
            } catch (Exception e) {
                String m = e.getMessage() == null ? e.toString() : e.getMessage();
                Kopru.log(this, "Hata: " + m);
                show("Hata: " + m);
            }
            if (!auto()) {
                synchronized (waiter) {
                    if (!kick) break;
                    kick = false;
                }
                continue;
            }
            synchronized (waiter) {
                if (!kick) {
                    try {
                        waiter.wait(period(this));
                    } catch (InterruptedException ignored) {
                    }
                }
                kick = false;
            }
        }
        if (alive) stopSelf();
    }

    @Override
    public void onDestroy() {
        alive = false;
        ui.removeCallbacks(ticker);
        synchronized (waiter) {
            waiter.notifyAll();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
