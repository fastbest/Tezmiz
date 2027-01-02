package uz.fastbest.kartformat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Arka planda müzik: bildirim, kilit ekranı, kulaklık tuşları, ses odağı. */
public class MusicService extends Service {

    public static final String A_PLAY = "gm.music.PLAY";
    public static final String A_TOGGLE = "gm.music.TOGGLE";
    public static final String A_NEXT = "gm.music.NEXT";
    public static final String A_PREV = "gm.music.PREV";
    public static final String A_STOP = "gm.music.STOP";
    private static final String CH = "music";
    private static final int NID = 7701;

    public interface Listener {
        void onTrack();
        void onState();
    }

    private static MusicService inst;

    public static MusicService get() {
        return inst;
    }

    public static final int REPEAT_ALL = 0, REPEAT_ONE = 1, REPEAT_OFF = 2;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private ArrayList<String> paths = new ArrayList<>();
    private ArrayList<Integer> order = new ArrayList<>();
    private int pos;
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focusReq;
    private boolean pausedByFocus;
    private boolean shuffle;
    private int repeat = REPEAT_ALL;
    private String title = "", artist = "";
    private Bitmap art;
    private long sleepAt;
    private final Runnable sleeper = () -> {
        sleepAt = 0;
        pause();
    };

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) pause();
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (isPlaying()) {
                pausedByFocus = true;
                pause();
            }
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && pausedByFocus) {
            pausedByFocus = false;
            resume();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        session = new MediaSession(this, "GravityMusic");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { step(1); }
            @Override public void onSkipToPrevious() { step(-1); }
            @Override public void onStop() { stopAll(); }
            @Override public void onSeekTo(long p) { seek((int) p); }
        });
        session.setActive(true);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "Müzik", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (A_PLAY.equals(a)) {
            ArrayList<String> p = i.getStringArrayListExtra("paths");
            if (p != null && !p.isEmpty()) {
                paths = p;
                buildOrder(i.getIntExtra("index", 0));
                playCurrent();
            }
        } else if (A_TOGGLE.equals(a)) {
            toggle();
        } else if (A_NEXT.equals(a)) {
            step(1);
        } else if (A_PREV.equals(a)) {
            step(-1);
        } else if (A_STOP.equals(a)) {
            stopAll();
        }
        if (player == null && paths.isEmpty()) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    // ------------------------------------------------------------ dinleyiciler

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void fireTrack() {
        for (Listener l : new ArrayList<>(listeners)) l.onTrack();
    }

    private void fireState() {
        for (Listener l : new ArrayList<>(listeners)) l.onState();
    }

    // ------------------------------------------------------------ durum

    public String title() { return title; }
    public String artist() { return artist; }
    public Bitmap art() { return art; }
    public int index() { return order.isEmpty() ? 0 : order.get(pos); }
    public int count() { return paths.size(); }
    public boolean shuffle() { return shuffle; }
    public int repeat() { return repeat; }
    public long sleepAt() { return sleepAt; }

    public boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public int position() {
        try {
            return player == null ? 0 : player.getCurrentPosition();
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public int duration() {
        try {
            return player == null ? 0 : player.getDuration();
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public List<String> paths() {
        return paths;
    }

    // ------------------------------------------------------------ denetim

    private void buildOrder(int start) {
        order = new ArrayList<>();
        for (int k = 0; k < paths.size(); k++) order.add(k);
        start = Math.max(0, Math.min(start, paths.size() - 1));
        if (shuffle) {
            order.remove(Integer.valueOf(start));
            Collections.shuffle(order, new Random());
            order.add(0, start);
            pos = 0;
        } else {
            pos = start;
        }
    }

    public void setShuffle(boolean on) {
        int cur = index();
        shuffle = on;
        buildOrder(cur);
        fireState();
    }

    public void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        fireState();
    }

    public void playIndex(int idx) {
        buildOrder(idx);
        playCurrent();
    }

    /** dakika = 0 → zamanlayıcı kapalı */
    public void setSleep(int minutes) {
        main.removeCallbacks(sleeper);
        if (minutes <= 0) {
            sleepAt = 0;
        } else {
            sleepAt = System.currentTimeMillis() + minutes * 60_000L;
            main.postDelayed(sleeper, minutes * 60_000L);
        }
        fireState();
    }

    private void playCurrent() {
        releasePlayer();
        if (paths.isEmpty()) return;
        String path = paths.get(index());
        readMeta(path);
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(path);
            player.setOnCompletionListener(mp -> onDone());
            if (path.startsWith("http://")) {
                // Diğer telefondan akış: hazırlık ağ beklediği için arka planda
                final MediaPlayer mine = player;
                player.setOnPreparedListener(mp -> {
                    if (player == mine && requestFocus()) mp.start();
                    fireState();
                });
                player.setOnErrorListener((mp, what, extra) -> {
                    artist = "Çalınamadı (" + what + ")";
                    fireTrack();
                    return true;
                });
                player.prepareAsync();
            } else {
                player.prepare();
                if (requestFocus()) player.start();
            }
        } catch (Exception e) {
            artist = "Çalınamadı: " + e.getMessage();
            releasePlayer();
        }
        updateSession();
        fireTrack();
        fireState();
    }

    private void onDone() {
        if (repeat == REPEAT_ONE) {
            playCurrent();
        } else if (pos + 1 < order.size()) {
            pos++;
            playCurrent();
        } else if (repeat == REPEAT_ALL && !order.isEmpty()) {
            pos = 0;
            playCurrent();
        } else {
            updateSession();
            fireState();
        }
    }

    private void readMeta(String path) {
        title = android.net.Uri.decode(new File(path).getName()).replaceFirst("\\.[^.]+$", "");
        artist = "";
        art = null;
        if (path.startsWith("http://")) return; // akışta etiket okumak ağı bekletir
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            String t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            String a = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            if (t != null && !t.trim().isEmpty()) title = t.trim();
            if (a != null && !a.trim().isEmpty()) artist = a.trim();
            byte[] pic = r.getEmbeddedPicture();
            if (pic != null) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                art = BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
            }
        } catch (RuntimeException ignored) {
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private boolean requestFocus() {
        int res;
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusReq == null) {
                focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setOnAudioFocusChangeListener(focus).build();
            }
            res = am.requestAudioFocus(focusReq);
        } else {
            res = am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    public void toggle() {
        if (isPlaying()) pause();
        else resume();
    }

    public void pause() {
        try {
            if (player != null && player.isPlaying()) player.pause();
        } catch (IllegalStateException ignored) {
        }
        updateSession();
        fireState();
    }

    public void resume() {
        if (player == null) {
            playCurrent();
            return;
        }
        try {
            if (requestFocus()) player.start();
        } catch (IllegalStateException ignored) {
        }
        updateSession();
        fireState();
    }

    public void step(int d) {
        if (order.isEmpty()) return;
        if (d < 0 && position() > 3000) {
            seek(0);
            return;
        }
        pos = (pos + d + order.size()) % order.size();
        playCurrent();
    }

    public void seek(int ms) {
        try {
            if (player != null) player.seekTo(ms);
        } catch (IllegalStateException ignored) {
        }
        updateSession();
    }

    public void stopAll() {
        releasePlayer();
        main.removeCallbacks(sleeper);
        sleepAt = 0;
        paths = new ArrayList<>();
        order = new ArrayList<>();
        fireState();
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        stopSelf();
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.release();
            } catch (RuntimeException ignored) {
            }
            player = null;
        }
    }

    // ------------------------------------------------------------ oturum ve bildirim

    private void updateSession() {
        MediaMetadata.Builder mb = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
        if (art != null) mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(mb.build());
        boolean playing = isPlaying();
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP
                        | PlaybackState.ACTION_SEEK_TO)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position(), playing ? 1f : 0f)
                .build());
        showNotification(playing);
    }

    private PendingIntent action(String a, int req) {
        Intent i = new Intent(this, MusicService.class).setAction(a);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getService(this, req, i, fl);
    }

    @SuppressWarnings("deprecation")
    private void showNotification(boolean playing) {
        if (paths.isEmpty()) return;
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 1,
                new Intent(this, MusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), fl);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat_music)
                .setContentTitle(title)
                .setContentText(artist.isEmpty() ? (index() + 1) + " / " + paths.size() : artist)
                .setContentIntent(open)
                .setDeleteIntent(action(A_STOP, 5))
                .setOngoing(playing)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action(android.R.drawable.ic_media_previous, "Önceki", action(A_PREV, 2)))
                .addAction(new Notification.Action(playing ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play, playing ? "Duraklat" : "Çal", action(A_TOGGLE, 3)))
                .addAction(new Notification.Action(android.R.drawable.ic_media_next, "Sonraki", action(A_NEXT, 4)))
                .addAction(new Notification.Action(android.R.drawable.ic_menu_close_clear_cancel, "Kapat", action(A_STOP, 6)))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        if (art != null) b.setLargeIcon(art);
        Notification n = b.build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NID, n);
            }
            if (!playing) {
                if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH);
                else stopForeground(false);
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, n);
            }
        } catch (RuntimeException e) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NID, n);
        }
    }

    @Override
    public void onDestroy() {
        inst = null;
        releasePlayer();
        main.removeCallbacks(sleeper);
        try {
            unregisterReceiver(noisy);
        } catch (RuntimeException ignored) {
        }
        if (am != null) {
            if (Build.VERSION.SDK_INT >= 26 && focusReq != null) am.abandonAudioFocusRequest(focusReq);
            else am.abandonAudioFocus(focus);
        }
        session.release();
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(NID);
        super.onDestroy();
    }
}
