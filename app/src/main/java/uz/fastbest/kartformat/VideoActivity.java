package uz.fastbest.kartformat;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.util.Rational;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Video oynatıcı: hareketlerle ses/parlaklık/ileri-geri, çift dokunma ±10 sn, hız, .srt/.vtt altyazı,
 * kaldığı yerden devam, ekran kilidi, döndürme, resim içinde resim.
 */
public class VideoActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private ArrayList<String> paths;
    private int index;
    private VideoView video;
    private MediaPlayer mp;
    private FrameLayout root;
    private View topBar, bottomBar, unlockBtn;
    private TextView title, posText, durText, playBtn, center, subText, speedBtn, subBtn;
    private SeekBar seek;
    private boolean controls = true, locked, dragging, subsOn = true;
    private float speed = 1f;
    private AudioManager am;
    private int maxVol;
    private final List<long[]> subTimes = new ArrayList<>();
    private final List<String> subLines = new ArrayList<>();

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(savedInstanceState);
        L.init(this);
        Motion.init(this);
        prefs = getSharedPreferences("video", MODE_PRIVATE);
        paths = getIntent().getStringArrayListExtra("paths");
        index = getIntent().getIntExtra("index", 0);
        if (paths == null || paths.isEmpty()) {
            finish();
            return;
        }
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setNavigationBarColor(Color.BLACK);
        getWindow().setStatusBarColor(Color.BLACK);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        subText = new TextView(this);
        subText.setTextColor(Color.WHITE);
        subText.setTextSize(18);
        subText.setGravity(Gravity.CENTER);
        subText.setShadowLayer(4, 0, 0, Color.BLACK);
        subText.setPadding(dp(24), 0, dp(24), 0);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        slp.bottomMargin = dp(90);
        root.addView(subText, slp);

        // hareket katmanı
        View touch = new View(this);
        root.addView(touch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        center = new TextView(this);
        center.setTextColor(Color.WHITE);
        center.setTextSize(22);
        center.setGravity(Gravity.CENTER);
        center.setPadding(dp(20), dp(12), dp(20), dp(12));
        GradientDrawable cg = new GradientDrawable();
        cg.setColor(0x99000000);
        cg.setCornerRadius(dp(16));
        center.setBackground(cg);
        center.setVisibility(View.GONE);
        root.addView(center, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // üst çubuk
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0x88000000);
        top.setPadding(dp(4), dp(4), dp(4), dp(4));
        top.addView(btn("←", v -> finish()));
        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        speedBtn = btn("1×", v -> askSpeed());
        speedBtn.setTextSize(15);
        top.addView(speedBtn);
        subBtn = btn("CC", v -> {
            subsOn = !subsOn;
            subBtn.setAlpha(subsOn ? 1f : 0.4f);
            subText.setVisibility(subsOn ? View.VISIBLE : View.GONE);
        });
        subBtn.setTextSize(15);
        top.addView(subBtn);
        top.addView(btn("⟲", v -> rotate()));
        top.addView(btn("🔒", v -> setLocked(true)));
        if (Build.VERSION.SDK_INT >= 26) top.addView(btn("⧉", v -> pip()));
        root.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        topBar = top;

        // alt çubuk
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0x88000000);
        bottom.setPadding(dp(12), dp(4), dp(12), dp(8));
        LinearLayout sr = new LinearLayout(this);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        posText = small("0:00");
        durText = small("0:00");
        seek = new SeekBar(this);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT));
        sr.addView(posText);
        sr.addView(seek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sr.addView(durText);
        bottom.addView(sr);
        LinearLayout cr = new LinearLayout(this);
        cr.setGravity(Gravity.CENTER);
        cr.addView(btn("⏮", v -> step(-1)));
        cr.addView(btn("↺10", v -> skip(-10000)));
        playBtn = btn("⏸", v -> togglePlay());
        playBtn.setTextSize(28);
        cr.addView(playBtn, new LinearLayout.LayoutParams(dp(72), dp(56)));
        cr.addView(btn("10↻", v -> skip(10000)));
        cr.addView(btn("⏭", v -> step(1)));
        bottom.addView(cr);
        root.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        bottomBar = bottom;

        TextView ub = btn("🔓", v -> setLocked(false));
        ub.setTextSize(26);
        GradientDrawable ug = new GradientDrawable();
        ug.setShape(GradientDrawable.OVAL);
        ug.setColor(0x99000000);
        ub.setBackground(ug);
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER_VERTICAL | Gravity.START);
        ulp.leftMargin = dp(24);
        root.addView(ub, ulp);
        ub.setVisibility(View.GONE);
        unlockBtn = ub;
        setContentView(root);

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) posText.setText(time(p));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                video.seekTo(s.getProgress());
                scheduleHide();
            }
        });

        video.setOnPreparedListener(p -> {
            mp = p;
            seek.setMax(video.getDuration());
            durText.setText(time(video.getDuration()));
            applySpeed();
        });
        video.setOnCompletionListener(p -> {
            prefs.edit().remove(key()).apply();
            if (index + 1 < paths.size()) step(1);
            else {
                playBtn.setText("▶");
                showControls(true);
            }
        });
        video.setOnErrorListener((p, what, extra) -> {
            Toast.makeText(this, L.t("Bu video oynatılamıyor; başka uygulamayla açmayı deneyin"),
                    Toast.LENGTH_LONG).show();
            return true;
        });

        setupGestures(touch);
        immersive();
        play(savedInstanceState == null ? -1 : savedInstanceState.getInt("pos", 0));
        main.post(tick);
    }

    private TextView btn(String s, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(s);
        b.setTextColor(Color.WHITE);
        b.setTextSize(20);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        b.setOnClickListener(v -> {
            l.onClick(v);
            scheduleHide();
        });
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        }
        return b;
    }

    private TextView small(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(12);
        t.setPadding(dp(4), 0, dp(4), 0);
        return t;
    }

    private String key() {
        String p = paths.get(index);
        // kasa akışında adres her açılışta değişir; kaldığı yer dosya adına göre saklanır
        return p.startsWith("http://127.0.0.1") ? "pos:kasa:" + p.substring(p.lastIndexOf('/') + 1) : "pos:" + p;
    }

    private void play(int at) {
        String src = paths.get(index);
        boolean stream = src.startsWith("http://127.0.0.1");
        File f = new File(stream ? Uri.decode(src.substring(src.lastIndexOf('/') + 1)) : src);
        title.setText(f.getName());
        video.setVideoURI(stream ? Uri.parse(src) : Uri.fromFile(f));
        int resume = at >= 0 ? at : prefs.getInt(key(), 0);
        if (resume > 0) {
            video.seekTo(resume);
            if (at < 0) flash(L.t("Kaldığı yerden") + " " + time(resume));
        }
        video.start();
        playBtn.setText("⏸");
        loadSubs(f);
        showControls(true);
    }

    private void step(int d) {
        savePos();
        index = (index + d + paths.size()) % paths.size();
        play(-1);
    }

    private void togglePlay() {
        if (video.isPlaying()) {
            video.pause();
            playBtn.setText("▶");
            flash("⏸");
        } else {
            video.start();
            playBtn.setText("⏸");
            flash("▶");
        }
    }

    private void skip(int ms) {
        int p = Math.max(0, Math.min(video.getDuration(), video.getCurrentPosition() + ms));
        video.seekTo(p);
        flash((ms > 0 ? "+" : "−") + Math.abs(ms / 1000) + " sn");
    }

    private void askSpeed() {
        if (Build.VERSION.SDK_INT < 23) {
            Toast.makeText(this, L.t("Bu Android sürümünde hız ayarı yok"), Toast.LENGTH_SHORT).show();
            return;
        }
        final float[] sp = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] names = new String[sp.length];
        for (int i = 0; i < sp.length; i++) names[i] = (sp[i] == speed ? "✓ " : "") + fmt(sp[i]) + "×";
        new L.Builder(this).setTitle("Oynatma hızı").setItems(names, (d, w) -> {
            speed = sp[w];
            applySpeed();
        }).show();
    }

    private static String fmt(float f) {
        return f == (int) f ? String.valueOf((int) f) : String.valueOf(f);
    }

    private void applySpeed() {
        speedBtn.setText(fmt(speed) + "×");
        if (mp == null || Build.VERSION.SDK_INT < 23) return;
        try {
            boolean was = video.isPlaying();
            PlaybackParams pp = mp.getPlaybackParams();
            mp.setPlaybackParams(pp.setSpeed(speed));
            if (!was) mp.pause();
        } catch (RuntimeException ignored) {
        }
    }

    private void rotate() {
        int o = getRequestedOrientation();
        setRequestedOrientation(o == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void pip() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            int w = Math.max(1, video.getWidth()), h = Math.max(1, video.getHeight());
            Rational r = new Rational(w, h);
            float ratio = w / (float) h;
            if (ratio > 2.39f) r = new Rational(239, 100);
            if (ratio < 0.42f) r = new Rational(100, 239);
            enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(r).build());
        } catch (RuntimeException e) {
            Toast.makeText(this, L.t("Resim içinde resim kullanılamıyor"), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        if (in) {
            topBar.setVisibility(View.GONE);
            bottomBar.setVisibility(View.GONE);
            center.setVisibility(View.GONE);
        } else {
            showControls(true);
        }
    }

    private void setLocked(boolean l) {
        locked = l;
        if (l) {
            showControls(false);
            flash("🔒");
        } else {
            unlockBtn.setVisibility(View.GONE);
            showControls(true);
        }
    }

    // ------------------------------------------------------------ hareketler

    private void setupGestures(View touch) {
        final int[] mode = {0}; // 0 yok, 1 seek, 2 ses, 3 parlaklık
        final float[] start = new float[3];
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (locked) {
                    unlockBtn.setVisibility(unlockBtn.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    main.removeCallbacks(hideUnlock);
                    main.postDelayed(hideUnlock, 2500);
                    return true;
                }
                showControls(!controls);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (locked) return true;
                float x = e.getX() / root.getWidth();
                if (x < 0.35f) skip(-10000);
                else if (x > 0.65f) skip(10000);
                else togglePlay();
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (locked || e1 == null) return false;
                float tdx = e2.getX() - e1.getX(), tdy = e2.getY() - e1.getY();
                if (mode[0] == 0) {
                    if (Math.abs(tdx) > dp(20) && Math.abs(tdx) > Math.abs(tdy)) {
                        mode[0] = 1;
                        start[0] = video.getCurrentPosition();
                    } else if (Math.abs(tdy) > dp(20)) {
                        if (e1.getX() > root.getWidth() / 2f) {
                            mode[0] = 2;
                            start[1] = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                        } else {
                            mode[0] = 3;
                            float b = getWindow().getAttributes().screenBrightness;
                            start[2] = b < 0 ? 0.5f : b;
                        }
                    }
                }
                float h = root.getHeight();
                if (mode[0] == 1) {
                    int dur = video.getDuration();
                    int target = (int) Math.max(0, Math.min(dur, start[0] + tdx / root.getWidth() * 90000));
                    start[0] = start[0]; // değişmez
                    int delta = (int) (target - start[0]);
                    flash(time(target) + "  (" + (delta >= 0 ? "+" : "−") + Math.abs(delta / 1000) + " sn)");
                    touch.setTag(target);
                } else if (mode[0] == 2) {
                    int v = Math.round(Math.max(0, Math.min(maxVol, start[1] - tdy / h * maxVol * 1.5f)));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    flash("🔊 " + (v * 100 / Math.max(1, maxVol)) + "%");
                } else if (mode[0] == 3) {
                    float b = Math.max(0.01f, Math.min(1f, start[2] - tdy / h * 1.5f));
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = b;
                    getWindow().setAttributes(lp);
                    flash("☀ " + Math.round(b * 100) + "%");
                }
                return true;
            }
        });
        touch.setOnTouchListener((v, e) -> {
            gd.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (mode[0] == 1 && touch.getTag() instanceof Integer) {
                    video.seekTo((Integer) touch.getTag());
                    touch.setTag(null);
                }
                mode[0] = 0;
            }
            return true;
        });
    }

    private final Runnable hideUnlock = () -> unlockBtn.setVisibility(View.GONE);
    private final Runnable hideCenter = () -> center.animate().alpha(0f).setDuration(Motion.d(200))
            .withEndAction(() -> center.setVisibility(View.GONE)).start();
    private final Runnable hideControls = () -> {
        if (video.isPlaying() && !dragging) showControls(false);
    };

    private void flash(String s) {
        center.animate().cancel();
        center.setText(s);
        center.setAlpha(1f);
        center.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideCenter);
        main.postDelayed(hideCenter, 700);
    }

    private void scheduleHide() {
        main.removeCallbacks(hideControls);
        main.postDelayed(hideControls, 3500);
    }

    private void showControls(boolean show) {
        controls = show && !locked;
        for (View v : new View[]{topBar, bottomBar}) {
            v.animate().cancel();
            if (controls) {
                v.setVisibility(View.VISIBLE);
                v.animate().alpha(1f).setDuration(Motion.d(180)).withEndAction(null).start();
            } else {
                v.animate().alpha(0f).setDuration(Motion.d(160))
                        .withEndAction(() -> v.setVisibility(View.GONE)).start();
            }
        }
        if (controls) scheduleHide();
        immersive();
    }

    private void immersive() {
        int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        if (!controls) f |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        getWindow().getDecorView().setSystemUiVisibility(f);
    }

    // ------------------------------------------------------------ altyazı

    private static final Pattern TIME = Pattern.compile(
            "(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})");

    private void loadSubs(File video) {
        subTimes.clear();
        subLines.clear();
        subText.setText("");
        String base = video.getAbsolutePath().replaceFirst("\\.[^./]+$", "");
        File sub = null;
        for (String ext : new String[]{".srt", ".vtt", ".tr.srt", ".en.srt"}) {
            File s = new File(base + ext);
            if (s.isFile()) {
                sub = s;
                break;
            }
        }
        subBtn.setVisibility(sub == null ? View.GONE : View.VISIBLE);
        if (sub == null) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(sub), StandardCharsets.UTF_8))) {
            String line;
            long[] cur = null;
            StringBuilder text = new StringBuilder();
            while ((line = r.readLine()) != null) {
                Matcher m = TIME.matcher(line);
                if (m.find()) {
                    if (cur != null) add(cur, text);
                    cur = new long[]{ms(m, 1), ms(m, 5)};
                    text.setLength(0);
                } else if (line.trim().isEmpty()) {
                    if (cur != null) add(cur, text);
                    cur = null;
                    text.setLength(0);
                } else if (cur != null) {
                    if (text.length() > 0) text.append("<br>");
                    text.append(line.trim());
                }
            }
            if (cur != null) add(cur, text);
        } catch (Exception ignored) {
        }
    }

    private void add(long[] t, StringBuilder s) {
        if (s.length() == 0) return;
        subTimes.add(t);
        subLines.add(s.toString());
    }

    private static long ms(Matcher m, int g) {
        String frac = m.group(g + 3);
        while (frac.length() < 3) frac += "0";
        return Long.parseLong(m.group(g)) * 3600000L + Long.parseLong(m.group(g + 1)) * 60000L
                + Long.parseLong(m.group(g + 2)) * 1000L + Long.parseLong(frac);
    }

    private int lastSub = -2;

    private void updateSub(int pos) {
        if (subTimes.isEmpty()) return;
        int found = -1;
        for (int i = 0; i < subTimes.size(); i++) {
            long[] t = subTimes.get(i);
            if (pos >= t[0] && pos <= t[1]) {
                found = i;
                break;
            }
            if (t[0] > pos) break;
        }
        if (found == lastSub) return;
        lastSub = found;
        if (found < 0) subText.setText("");
        else if (Build.VERSION.SDK_INT >= 24) subText.setText(Html.fromHtml(subLines.get(found), Html.FROM_HTML_MODE_LEGACY));
        else subText.setText(Html.fromHtml(subLines.get(found)));
    }

    // ------------------------------------------------------------ zaman

    private static String time(int ms) {
        int s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                int p = video.getCurrentPosition();
                if (!dragging) {
                    seek.setProgress(p);
                    posText.setText(time(p));
                }
                updateSub(p);
            } catch (RuntimeException ignored) {
            }
            main.postDelayed(this, 250);
        }
    };

    private void savePos() {
        if (video == null || paths == null) return;
        int p = video.getCurrentPosition(), d = video.getDuration();
        if (p > 10000 && d > 0 && p < d - 10000) prefs.edit().putInt(key(), p).apply();
        else prefs.edit().remove(key()).apply();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (video != null) out.putInt("pos", video.getCurrentPosition());
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePos();
        boolean inPip = Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (video != null && !inPip) {
            video.pause();
            playBtn.setText("▶");
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
