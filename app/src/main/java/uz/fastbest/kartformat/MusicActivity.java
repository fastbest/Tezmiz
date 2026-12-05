package uz.fastbest.kartformat;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/** Müzik çalar ekranı; çalma MusicService'te sürer (ekran kapansa da). */
public class MusicActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private ArrayList<String> paths;
    private int index;
    private TextView title, artist, pos, dur, playBtn, shufBtn, repBtn, sleepBtn;
    private ImageView cover;
    private SeekBar seek;
    private boolean dragging;

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView button(String s, float size, View.OnClickListener l) {
        TextView b = text(s, size, Theme.TXT);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Theme.FIELD);
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(savedInstanceState);
        L.init(this);
        Theme.apply(this);
        Motion.init(this);
        paths = getIntent().getStringArrayListExtra("paths");
        index = getIntent().getIntExtra("index", 0);
        if ((paths == null || paths.isEmpty()) && MusicService.get() == null) {
            finish();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackground(Theme.pageBg());
        root.setPadding(dp(24), dp(28), dp(24), dp(20));

        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(Theme.GLASS ? Theme.ROW : Theme.SURF);
        cb.setCornerRadius(dp(16));
        cover.setBackground(cb);
        cover.setClipToOutline(true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, 0, 1);
        clp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        root.addView(cover, clp);

        title = text("", 20, Theme.TXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setSelected(true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(20), 0, dp(4));
        root.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        artist = text("", 14, Theme.SUB);
        artist.setGravity(Gravity.CENTER);
        artist.setSingleLine(true);
        root.addView(artist, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        seek = new SeekBar(this);
        seek.setPadding(dp(4), dp(18), dp(4), dp(4));
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Theme.TRACK));
        root.addView(seek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout times = new LinearLayout(this);
        pos = text("0:00", 12, Theme.SUB);
        dur = text("0:00", 12, Theme.SUB);
        dur.setGravity(Gravity.END);
        times.addView(pos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        times.addView(dur, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(times, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout ctl = new LinearLayout(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(0, dp(12), 0, 0);
        TextView prev = button("⏮", 22, v -> { MusicService m = MusicService.get(); if (m != null) m.step(-1); });
        playBtn = button("⏸", 30, v -> toggle());
        GradientDrawable pg = new GradientDrawable();
        pg.setShape(GradientDrawable.OVAL);
        pg.setColor(Theme.ACCENT);
        playBtn.setBackground(pg);
        playBtn.setTextColor(Color.WHITE);
        TextView next = button("⏭", 22, v -> { MusicService m = MusicService.get(); if (m != null) m.step(1); });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(60), dp(60));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(80), dp(80));
        bp.leftMargin = dp(24);
        bp.rightMargin = dp(24);
        ctl.addView(prev, sp);
        ctl.addView(playBtn, bp);
        ctl.addView(next, new LinearLayout.LayoutParams(dp(60), dp(60)));
        root.addView(ctl);

        LinearLayout extra = new LinearLayout(this);
        extra.setGravity(Gravity.CENTER);
        extra.setPadding(0, dp(14), 0, 0);
        shufBtn = chip("🔀", v -> { MusicService m = MusicService.get(); if (m != null) m.setShuffle(!m.shuffle()); });
        repBtn = chip("🔁", v -> { MusicService m = MusicService.get(); if (m != null) m.cycleRepeat(); });
        sleepBtn = chip("⏾", v -> askSleep());
        TextView listBtn = chip("☰", v -> showQueue());
        for (TextView t : new TextView[]{shufBtn, repBtn, sleepBtn, listBtn}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
            lp.leftMargin = dp(4);
            lp.rightMargin = dp(4);
            extra.addView(t, lp);
        }
        root.addView(extra, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) pos.setText(time(p));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                MusicService m = MusicService.get();
                if (m != null) m.seek(s.getProgress());
            }
        });
        setContentView(root);
        if (paths != null && !paths.isEmpty()) {
            startService(new Intent(this, MusicService.class).setAction(MusicService.A_PLAY)
                    .putStringArrayListExtra("paths", paths).putExtra("index", index));
        }
        attach();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        ArrayList<String> p = i.getStringArrayListExtra("paths");
        if (p != null && !p.isEmpty()) {
            paths = p;
            index = i.getIntExtra("index", 0);
            startService(new Intent(this, MusicService.class).setAction(MusicService.A_PLAY)
                    .putStringArrayListExtra("paths", paths).putExtra("index", index));
        }
    }

    private TextView chip(String s, View.OnClickListener l) {
        TextView b = text(s, 17, Theme.TXT);
        b.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Theme.FIELD);
        g.setCornerRadius(dp(24));
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    private final MusicService.Listener listener = new MusicService.Listener() {
        @Override public void onTrack() { showTrack(); }
        @Override public void onState() { showState(); }
    };

    private boolean attached;

    private void attach() {
        MusicService m = MusicService.get();
        if (m == null) {
            main.postDelayed(this::attach, 100);
            return;
        }
        if (!attached) {
            m.addListener(listener);
            attached = true;
        }
        showTrack();
        showState();
        main.removeCallbacks(tick);
        main.post(tick);
    }

    private void showTrack() {
        MusicService m = MusicService.get();
        if (m == null) return;
        title.setText(m.title());
        String a = m.artist();
        String n = (m.index() + 1) + " / " + m.count();
        artist.setText(a.isEmpty() ? n : a + "   •   " + n);
        Bitmap b = m.art();
        cover.setImageBitmap(b);
        if (b == null) {
            cover.setImageResource(R.drawable.ic_stat_music);
            cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            cover.setColorFilter(Theme.SUB);
        } else {
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.clearColorFilter();
        }
        int d = m.duration();
        seek.setMax(Math.max(1, d));
        dur.setText(time(d));
    }

    private void showState() {
        MusicService m = MusicService.get();
        if (m == null) {
            playBtn.setText("▶");
            return;
        }
        playBtn.setText(m.isPlaying() ? "⏸" : "▶");
        shufBtn.setAlpha(m.shuffle() ? 1f : 0.45f);
        repBtn.setText(m.repeat() == MusicService.REPEAT_ONE ? "🔂" : "🔁");
        repBtn.setAlpha(m.repeat() == MusicService.REPEAT_OFF ? 0.45f : 1f);
        long left = m.sleepAt() - System.currentTimeMillis();
        sleepBtn.setText(m.sleepAt() > 0 ? "⏾ " + Math.max(1, (left + 59_999) / 60_000) + "'" : "⏾");
        sleepBtn.setAlpha(m.sleepAt() > 0 ? 1f : 0.45f);
    }

    private void askSleep() {
        final MusicService m = MusicService.get();
        if (m == null) return;
        final int[] mins = {0, 10, 15, 30, 45, 60, 90};
        String[] names = new String[mins.length];
        for (int i = 0; i < mins.length; i++) names[i] = mins[i] == 0 ? L.t("Kapalı") : mins[i] + " " + L.t("dakika");
        new L.Builder(this).setTitle("Uyku zamanlayıcısı")
                .setItems(names, (d, w) -> m.setSleep(mins[w])).show();
    }

    private void showQueue() {
        final MusicService m = MusicService.get();
        if (m == null) return;
        java.util.List<String> ps = m.paths();
        String[] names = new String[ps.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = (i == m.index() ? "▶ " : "") + new File(ps.get(i)).getName();
        }
        new L.Builder(this).setTitle(L.t("Çalma listesi") + " (" + names.length + ")")
                .setItems(names, (d, w) -> m.playIndex(w)).show();
    }

    private static String time(int ms) {
        int s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            MusicService m = MusicService.get();
            if (m != null && !dragging) {
                int p = m.position();
                seek.setProgress(p);
                pos.setText(time(p));
                if (m.sleepAt() > 0) showState();
            }
            main.postDelayed(this, 500);
        }
    };

    private void toggle() {
        MusicService m = MusicService.get();
        if (m == null) {
            if (paths != null && !paths.isEmpty()) {
                startService(new Intent(this, MusicService.class).setAction(MusicService.A_PLAY)
                        .putStringArrayListExtra("paths", paths).putExtra("index", index));
                attach();
            }
            return;
        }
        m.toggle();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        MusicService m = MusicService.get();
        if (m != null) m.removeListener(listener);
        super.onDestroy();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
