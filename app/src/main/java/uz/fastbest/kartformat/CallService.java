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

/** Görüşme sürerken mikrofonun arka planda da açık kalması için (bildirim gösterir). */
public final class CallService extends Service {

    private static final String CH = "gorusme_suruyor";

    static void start(Context c) {
        try {
            Intent i = new Intent(c, CallService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (RuntimeException ignored) {
        }
    }

    static void stop(Context c) {
        try {
            c.stopService(new Intent(c, CallService.class));
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        VoiceCall v = VoiceCall.cur;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CH, L.t("Süren görüşme"), NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CH);
        } else {
            //noinspection deprecation
            b = new Notification.Builder(this);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 2,
                new Intent(this, CallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = b.setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(v != null ? v.peer : L.t("Sesli görüşme"))
                .setContentText(L.t("Sesli görüşme sürüyor"))
                .setOngoing(true)
                .setUsesChronometer(true)
                .setContentIntent(pi)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(VoiceCall.NOTIF + 1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(VoiceCall.NOTIF + 1, n);
            }
        } catch (RuntimeException e) {
            stopSelf();
        }
        if (v == null || v.state == VoiceCall.State.BITTI) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
