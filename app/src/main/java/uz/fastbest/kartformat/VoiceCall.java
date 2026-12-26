package uz.fastbest.kartformat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;

/**
 * WiFi paylaşımı üzerinden iki telefon arasında canlı sesli görüşme (internetsiz).
 * Arayan bir ses kapısı açar ve karşı telefonun WiFi sunucusuna /call ile haber verir;
 * karşı taraf "Aç" derse o kapıya bağlanır. Ses: 16 kHz, tek kanal, 16 bit, 20 ms paketler.
 */
final class VoiceCall {

    static final int RATE = 16000;
    private static final int FRAME = RATE / 50 * 2; // 20 ms = 640 bayt
    static final String CH = "gorusme";
    static final int NOTIF = 4711;

    enum State {ARANIYOR, GELEN, BAGLANIYOR, SURUYOR, BITTI}

    static volatile VoiceCall cur;
    /** Ekranlar durum değişince yenilensin. */
    static final java.util.List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    final String peer;
    final boolean outgoing;
    volatile State state;
    volatile String endReason;
    volatile boolean muted;
    volatile boolean speaker;
    volatile long startedAt;

    private final Context app;
    private final String ip;
    private final int port;
    private volatile Socket sock;
    private volatile ServerSocket server;
    private String dialHost, dialKey;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VoiceCall(Context c, String peer, boolean outgoing, String ip, int port) {
        this.app = c.getApplicationContext();
        this.peer = peer;
        this.outgoing = outgoing;
        this.ip = ip;
        this.port = port;
        this.state = outgoing ? State.ARANIYOR : State.GELEN;
    }

    static boolean busy() {
        VoiceCall v = cur;
        return v != null && v.state != State.BITTI;
    }

    // ------------------------------------------------------------------ arama

    /** Bağlı telefonu arar. host: "ip:port", key: WiFi paylaşım kodu. */
    static VoiceCall call(Context c, String peerName, String host, String key, String myName) {
        if (busy()) return cur;
        final VoiceCall v = new VoiceCall(c, peerName, true, null, 0);
        cur = v;
        v.changed();
        new Thread(() -> v.dial(host, key, myName), "arama").start();
        return v;
    }

    private void dial(String host, String key, String myName) {
        dialHost = host;
        dialKey = key;
        try {
            server = new ServerSocket(0);
            server.setSoTimeout(45000);
            String h = host.trim().replaceFirst("^https?://", "");
            if (!h.contains(":")) h += ":8080";
            URL u = new URL("http://" + h + "/call?k=" + URLEncoder.encode(key == null ? "" : key, "UTF-8")
                    + "&n=" + URLEncoder.encode(myName, "UTF-8") + "&port=" + server.getLocalPort());
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            int code = c.getResponseCode();
            c.disconnect();
            if (code == 486) {
                end("Karşı taraf başka bir görüşmede");
                return;
            }
            if (code == 404) {
                end("Karşı telefondaki uygulama eski; sesli görüşme için güncellensin");
                return;
            }
            if (code != 200) {
                end("Arama iletilemedi (" + code + ")");
                return;
            }
            Socket s;
            try {
                s = server.accept();
            } catch (java.net.SocketTimeoutException e) {
                end("Cevap yok");
                return;
            }
            closeServer();
            int first = s.getInputStream().read();
            if (first != 'A') {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
                end("Reddedildi");
                return;
            }
            run(s);
        } catch (IOException e) {
            if (state != State.BITTI) end("Bağlantı kurulamadı: " + e.getMessage());
        } finally {
            closeServer();
        }
    }

    /** WiFi sunucusuna arama geldi (sunucu iş parçacığında). false: meşgul. */
    static boolean incoming(Context c, String peerName, String ip, int port) {
        if (busy()) return false;
        VoiceCall v = new VoiceCall(c, peerName, false, ip, port);
        cur = v;
        v.changed();
        v.ring();
        return true;
    }

    private void ring() {
        Intent open = new Intent(app, CallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(app, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, L.t("Sesli görüşme"), NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(app, CH);
        } else {
            //noinspection deprecation
            b = new Notification.Builder(app).setPriority(Notification.PRIORITY_MAX);
        }
        b.setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(peer)
                .setContentText(L.t("arıyor — WiFi paylaşımı üzerinden"))
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true);
        try {
            nm.notify(NOTIF, b.build());
        } catch (RuntimeException ignored) {
        }
        try {
            app.startActivity(open);
        } catch (RuntimeException ignored) {
            // arka plandaysa bildirim yeter
        }
    }

    /** Arayan vazgeçti (WiFi sunucusundan). */
    static void remoteCancel(String fromIp) {
        VoiceCall v = cur;
        if (v != null && !v.outgoing && v.state == State.GELEN && v.ip != null && v.ip.equals(fromIp)) {
            v.end("Arayan vazgeçti");
        }
    }

    /** Gelen aramayı aç ya da reddet. */
    void answer(boolean accept) {
        if (state != State.GELEN) return;
        cancelNotif();
        if (!accept) {
            state = State.BITTI;
            endReason = "Reddedildi";
            changed();
            new Thread(() -> {
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(ip, port), 4000);
                    s.getOutputStream().write('R');
                } catch (IOException ignored) {
                }
            }).start();
            return;
        }
        state = State.BAGLANIYOR;
        changed();
        new Thread(() -> {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(ip, port), 6000);
                s.getOutputStream().write('A');
                s.getOutputStream().flush();
                run(s);
            } catch (IOException e) {
                end("Bağlanılamadı: " + e.getMessage());
            }
        }, "cevap").start();
    }

    // ------------------------------------------------------------------ ses

    private void run(Socket s) throws IOException {
        sock = s;
        s.setTcpNoDelay(true);
        s.setSoTimeout(15000);
        final InputStream in = s.getInputStream();
        final OutputStream out = s.getOutputStream();
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        final int oldMode = am.getMode();
        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        am.setSpeakerphoneOn(speaker);

        int recMin = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        final AudioRecord rec;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(recMin, FRAME * 4));
        } catch (SecurityException e) {
            am.setMode(oldMode);
            end("Mikrofon izni yok");
            return;
        }
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            rec.release();
            am.setMode(oldMode);
            end("Mikrofon açılamadı");
            return;
        }
        int sid = rec.getAudioSessionId();
        if (AcousticEchoCanceler.isAvailable()) {
            AcousticEchoCanceler e = AcousticEchoCanceler.create(sid);
            if (e != null) e.setEnabled(true);
        }
        if (NoiseSuppressor.isAvailable()) {
            NoiseSuppressor n = NoiseSuppressor.create(sid);
            if (n != null) n.setEnabled(true);
        }
        if (AutomaticGainControl.isAvailable()) {
            AutomaticGainControl g = AutomaticGainControl.create(sid);
            if (g != null) g.setEnabled(true);
        }
        int playMin = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        final AudioTrack track = new AudioTrack(
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                new AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                Math.max(playMin, FRAME * 6), AudioTrack.MODE_STREAM, sid);

        state = State.SURUYOR;
        startedAt = SystemClock.elapsedRealtime();
        changed();
        CallService.start(app);

        rec.startRecording();
        track.play();
        Thread send = new Thread(() -> {
            byte[] b = new byte[FRAME];
            byte[] zero = new byte[FRAME];
            try {
                while (state == State.SURUYOR) {
                    int n = rec.read(b, 0, FRAME);
                    if (n <= 0) continue;
                    out.write(muted ? zero : b, 0, n);
                }
            } catch (IOException ignored) {
            }
            end(null);
        }, "ses-gonder");
        send.start();
        byte[] b = new byte[FRAME];
        try {
            while (state == State.SURUYOR) {
                int n = in.read(b);
                if (n < 0) break;
                if (n > 0) {
                    if (n % 2 == 1) {
                        int x = in.read();
                        if (x < 0) break;
                        b[n++] = (byte) x;
                    }
                    track.write(b, 0, n);
                }
            }
        } catch (IOException ignored) {
        }
        end(null);
        try {
            send.join(1000);
        } catch (InterruptedException ignored) {
        }
        try {
            rec.stop();
        } catch (RuntimeException ignored) {
        }
        rec.release();
        try {
            track.stop();
        } catch (RuntimeException ignored) {
        }
        track.release();
        am.setSpeakerphoneOn(false);
        am.setMode(oldMode);
    }

    void setSpeaker(boolean on) {
        speaker = on;
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        if (state == State.SURUYOR) am.setSpeakerphoneOn(on);
        changed();
    }

    void setMuted(boolean m) {
        muted = m;
        changed();
    }

    void hangup() {
        if (state == State.GELEN) {
            answer(false);
            return;
        }
        end(null);
    }

    private synchronized void end(String reason) {
        if (state == State.BITTI) return;
        endReason = reason != null ? reason : startedAt > 0 ? "Görüşme bitti" : "Arama iptal edildi";
        final boolean cancelRing = outgoing && state == State.ARANIYOR && reason == null && dialHost != null;
        state = State.BITTI;
        if (cancelRing) {
            // karşı telefon hâlâ çalıyorsa sustur
            new Thread(() -> {
                try {
                    String h = dialHost.trim().replaceFirst("^https?://", "");
                    if (!h.contains(":")) h += ":8080";
                    HttpURLConnection c = (HttpURLConnection) new URL("http://" + h + "/callend?k="
                            + URLEncoder.encode(dialKey == null ? "" : dialKey, "UTF-8")).openConnection();
                    c.setConnectTimeout(4000);
                    c.getResponseCode();
                    c.disconnect();
                } catch (IOException ignored) {
                }
            }).start();
        }
        Socket s = sock;
        if (s != null) try {
            s.close();
        } catch (IOException ignored) {
        }
        closeServer();
        cancelNotif();
        CallService.stop(app);
        changed();
    }

    private void closeServer() {
        ServerSocket ss = server;
        server = null;
        if (ss != null) try {
            ss.close();
        } catch (IOException ignored) {
        }
    }

    private void cancelNotif() {
        try {
            ((NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NOTIF);
        } catch (RuntimeException ignored) {
        }
    }

    /** "02:14" */
    String duration() {
        if (startedAt <= 0) return "";
        long s = (SystemClock.elapsedRealtime() - startedAt) / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    private void changed() {
        for (Runnable r : listeners) MAIN.post(r);
    }
}
