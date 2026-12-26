package uz.fastbest.kartformat;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Sesli görüşme ekranı: gelen arama, aranıyor, süren görüşme. */
public final class CallActivity extends Activity {

    private static final int REQ_MIC = 71;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::update;
    private TextView name, status;
    private LinearLayout buttons;
    private String shownKey = "";

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            VoiceCall v = VoiceCall.cur;
            if (v != null && v.state == VoiceCall.State.SURUYOR) status.setText(v.duration());
            main.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(b);
        L.init(this);
        Theme.apply(this);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF000000);
        root.setPadding(dp(24), dp(90), dp(24), dp(48));
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_stat_call);
        ic.setColorFilter(0xFFE17800);
        root.addView(ic, new LinearLayout.LayoutParams(dp(72), dp(72)));
        name = new TextView(this);
        name.setTextColor(0xFFFFFFFF);
        name.setTextSize(24);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(18), 0, dp(6));
        root.addView(name);
        status = new TextView(this);
        status.setTextColor(0xFFB4B4B4);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        root.addView(status);
        View space = new View(this);
        root.addView(space, new LinearLayout.LayoutParams(1, 0, 1));
        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        root.addView(buttons);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        VoiceCall.listeners.add(refresh);
        main.post(tick);
        update();
    }

    @Override
    protected void onPause() {
        super.onPause();
        VoiceCall.listeners.remove(refresh);
        main.removeCallbacks(tick);
    }

    private void update() {
        VoiceCall v = VoiceCall.cur;
        if (v == null) {
            finish();
            return;
        }
        name.setText(v.peer);
        String key = v.state + "/" + v.muted + "/" + v.speaker;
        switch (v.state) {
            case GELEN:
                status.setText(L.t("arıyor — WiFi paylaşımı üzerinden"));
                break;
            case ARANIYOR:
                status.setText(L.t("Aranıyor…"));
                break;
            case BAGLANIYOR:
                status.setText(L.t("Bağlanıyor…"));
                break;
            case SURUYOR:
                status.setText(v.duration());
                break;
            default:
                status.setText(L.t(v.endReason == null ? "Görüşme bitti" : v.endReason));
                main.postDelayed(this::finish, 1800);
                break;
        }
        if (key.equals(shownKey)) return;
        shownKey = key;
        buttons.removeAllViews();
        switch (v.state) {
            case GELEN:
                buttons.addView(round("Reddet", R.drawable.ic_stat_call, 0xFFC62828, x -> v.answer(false)));
                buttons.addView(round("Aç", R.drawable.ic_stat_call, 0xFF2E7D32, x -> accept()));
                break;
            case ARANIYOR:
            case BAGLANIYOR:
                buttons.addView(round("Kapat", R.drawable.ic_stat_call, 0xFFC62828, x -> v.hangup()));
                break;
            case SURUYOR:
                buttons.addView(round(v.muted ? "Mikrofon kapalı" : "Mikrofon", R.drawable.ic_c_mic,
                        v.muted ? 0xFFE17800 : 0xFF333333, x -> v.setMuted(!v.muted)));
                buttons.addView(round(v.speaker ? "Hoparlör açık" : "Hoparlör", R.drawable.ic_c_speaker,
                        v.speaker ? 0xFFE17800 : 0xFF333333, x -> v.setSpeaker(!v.speaker)));
                buttons.addView(round("Kapat", R.drawable.ic_stat_call, 0xFFC62828, x -> v.hangup()));
                buttons.addView(round("Dosyalar", R.drawable.ic_folder, 0xFF333333, x -> finish()));
                break;
            default:
                break;
        }
    }

    private void accept() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        VoiceCall v = VoiceCall.cur;
        if (v != null) v.answer(true);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code != REQ_MIC) return;
        VoiceCall v = VoiceCall.cur;
        if (v == null) return;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) v.answer(true);
        else status.setText(L.t("Görüşme için mikrofon izni gerekli"));
    }

    private View round(String label, int icon, int color, View.OnClickListener l) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(8), 0, dp(8), 0);
        ImageView b = new ImageView(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        b.setBackground(g);
        b.setImageResource(icon);
        if (icon == R.drawable.ic_stat_call) b.setColorFilter(0xFFFFFFFF);
        b.setPadding(dp(16), dp(16), dp(16), dp(16));
        b.setOnClickListener(l);
        col.addView(b, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView t = new TextView(this);
        t.setText(L.t(label));
        t.setTextColor(0xFFDDDDDD);
        t.setTextSize(12);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, 0);
        col.addView(t);
        return col;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
