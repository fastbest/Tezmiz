package uz.fastbest.kartformat;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;

/** Claude ekranı: o an yapılan iş, onay bekleyenler, işlem geçmişi, güncelleme ve ayarlar. */
public class KopruActivity extends Activity {

    private static final int MP = ViewGroup.LayoutParams.MATCH_PARENT, WC = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int OK = 0xFF4CAF50, BAD = 0xFFFF6B6B, WARN = 0xFFFFB74D;

    private EditText token, repo, branch;
    private Switch auto;
    private TextView status, conn, last, log, perm, battery, nowTitle, nowStep, updText, updBtn, updState;
    private ProgressBar nowBar, updBar;
    private LinearLayout waitBox, waitSection, histBox, updCard, settingsBox, logBox;
    private String shownWait = "", shownHist = "";
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            h.postDelayed(this, 700);
        }
    };

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private static GradientDrawable round(int color, int stroke, int sw, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (sw > 0) g.setStroke(sw, stroke);
        g.setCornerRadius(r);
        return g;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size * Theme.SCALE);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private EditText field(String hint, String value, boolean secret) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextColor(Theme.TXT);
        e.setHintTextColor(Theme.DIM);
        e.setTextSize(15 * Theme.SCALE);
        e.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(round(Theme.FIELD, Theme.OUTLINE, dp(1), dp(10)));
        return e;
    }

    private TextView button(String s, boolean primary, View.OnClickListener l) {
        TextView b = text(s, 15, primary ? 0xFFFFFFFF : Theme.TXT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setBackground(primary ? round(Theme.ACCENT, 0, 0, dp(12))
                : round(Theme.alpha(Theme.ACCENT, 0x22), Theme.ACCENT, dp(1), dp(12)));
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(14));
        c.setBackground(round(Theme.SURF, 0, 0, dp(14)));
        return c;
    }

    private ProgressBar bar() {
        ProgressBar b = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        b.setMax(100);
        b.setProgressTintList(ColorStateList.valueOf(Theme.ACCENT));
        b.setIndeterminateTintList(ColorStateList.valueOf(Theme.ACCENT));
        return b;
    }

    private void add(LinearLayout col, View v, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, WC);
        lp.topMargin = dp(top);
        col.addView(v, lp);
    }

    /** Dokununca altındaki bölümü açıp kapatan başlık. */
    private void section(LinearLayout col, final String title, final View body, boolean open) {
        final TextView t = text((open ? "▾ " : "▸ ") + title, 17, Theme.TXT, true);
        t.setPadding(0, dp(6), 0, dp(6));
        body.setVisibility(open ? View.VISIBLE : View.GONE);
        t.setOnClickListener(v -> {
            boolean show = body.getVisibility() != View.VISIBLE;
            body.setVisibility(show ? View.VISIBLE : View.GONE);
            t.setText((show ? "▾ " : "▸ ") + title);
        });
        add(col, t, 18);
        add(col, body, 4);
    }

    @Override
    protected void onCreate(Bundle s) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(s);
        L.init(this);
        Theme.apply(this);
        build();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
        new Thread(() -> Guncelle.check(getApplicationContext(), false), "guncelle").start();
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handle(i);
    }

    private void handle(Intent i) {
        if (i != null && i.getBooleanExtra("guncelle", false)) {
            i.removeExtra("guncelle");
            startUpdate();
        }
    }

    private void build() {
        SharedPreferences p = Kopru.sp(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackground(Theme.pageBg());
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(22), dp(18), dp(28));
        sv.addView(col, new ViewGroup.LayoutParams(MP, WC));

        col.addView(text("Claude", 26, Theme.TXT, true));
        conn = text("", 14, Theme.SUB, false);
        add(col, conn, 2);
        add(col, text("Claude sadece Dahili depolama/Claude klasöründe çalışır. Düzenlenecek dosyaları oraya koy; "
                + "yapılan işler burada canlı görünür. Silme işlemleri sadece burada onaylarsan yapılır.",
                13, Theme.SUB, false), 8);

        perm = text("", 14, BAD, true);
        perm.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        });
        add(col, perm, 10);
        battery = text("", 14, WARN, true);
        battery.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception ignored) {
                }
            }
        });
        add(col, battery, 8);

        updCard = card();
        updCard.setBackground(round(Theme.alpha(Theme.ACCENT, 0x26), Theme.ACCENT, dp(1), dp(14)));
        updText = text("", 15, Theme.TXT, true);
        updCard.addView(updText);
        updBar = bar();
        updBar.setVisibility(View.GONE);
        add(updCard, updBar, 8);
        updState = text("", 13, Theme.SUB, false);
        updCard.addView(updState);
        updBtn = button("Güncelle", true, v -> startUpdate());
        add(updCard, updBtn, 10);
        add(col, updCard, 14);

        waitSection = new LinearLayout(this);
        waitSection.setOrientation(LinearLayout.VERTICAL);
        waitSection.addView(text("Onay bekleyen silme işlemleri", 17, BAD, true));
        waitBox = new LinearLayout(this);
        waitBox.setOrientation(LinearLayout.VERTICAL);
        add(waitSection, waitBox, 6);
        add(col, waitSection, 16);

        LinearLayout now = card();
        nowTitle = text("", 16, Theme.TXT, true);
        now.addView(nowTitle);
        nowStep = text("", 13, Theme.SUB, false);
        add(now, nowStep, 2);
        nowBar = bar();
        add(now, nowBar, 8);
        add(col, text("Şu an", 17, Theme.TXT, true), 18);
        add(col, now, 6);

        histBox = new LinearLayout(this);
        histBox.setOrientation(LinearLayout.VERTICAL);
        section(col, "Son işlemler", histBox, true);

        settingsBox = new LinearLayout(this);
        settingsBox.setOrientation(LinearLayout.VERTICAL);
        add(settingsBox, text("GitHub token", 14, Theme.TXT, true), 4);
        token = field("github_pat_… veya ghp_…", p.getString("token", ""), true);
        add(settingsBox, token, 6);
        TextView mk = text("Token nasıl alınır? Dokun → GitHub'da 'Fine-grained token' oluştur, sadece bu depoyu seç, "
                + "'Contents: Read and write' izni ver.", 13, Theme.ACCENT, false);
        mk.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/settings/personal-access-tokens/new")));
            } catch (Exception ignored) {
            }
        });
        add(settingsBox, mk, 6);
        add(settingsBox, text("Depo", 14, Theme.TXT, true), 14);
        repo = field(Kopru.DEF_REPO, p.getString("repo", Kopru.DEF_REPO), false);
        add(settingsBox, repo, 6);
        add(settingsBox, text("Dal", 14, Theme.TXT, true), 12);
        branch = field(Kopru.DEF_BRANCH, p.getString("branch", Kopru.DEF_BRANCH), false);
        add(settingsBox, branch, 6);
        auto = new Switch(this);
        auto.setText("Otomatik eşitle (arka planda; iş varken 3 sn, boşta 30 sn'de bir)");
        auto.setTextColor(Theme.TXT);
        auto.setTextSize(15 * Theme.SCALE);
        auto.setChecked(p.getBoolean("auto", false));
        auto.setPadding(0, dp(8), 0, dp(8));
        add(settingsBox, auto, 12);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, WC, 1);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, WC, 1);
        half2.leftMargin = dp(10);
        row.addView(button("Kaydet ve dene", false, v -> saveAndTest()), half);
        row.addView(button("Şimdi eşitle", true, v -> {
            save();
            KopruService.start(this, true);
            status.setText("Eşitleniyor…");
        }), half2);
        add(settingsBox, row, 10);
        status = text("", 14, Theme.TXT, false);
        add(settingsBox, status, 10);
        last = text("", 13, Theme.SUB, false);
        add(settingsBox, last, 4);
        TextView chk = text("Güncellemeleri denetle (yüklü: " + Guncelle.myName(this) + ")", 14, Theme.ACCENT, true);
        chk.setOnClickListener(v -> {
            status.setText("Güncelleme denetleniyor…");
            new Thread(() -> {
                final String r = Guncelle.check(getApplicationContext(), false);
                h.post(() -> status.setText(r));
            }).start();
        });
        add(settingsBox, chk, 14);
        section(col, "Ayarlar", settingsBox, token.getText().toString().trim().isEmpty());

        logBox = new LinearLayout(this);
        logBox.setOrientation(LinearLayout.VERTICAL);
        log = text("", 12, Theme.SUB, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setPadding(dp(10), dp(10), dp(10), dp(10));
        log.setBackground(round(Theme.SURF, 0, 0, dp(10)));
        logBox.addView(log);
        section(col, "Günlük", logBox, false);

        setContentView(sv);
    }

    private void startUpdate() {
        updBar.setVisibility(View.VISIBLE);
        updBar.setIndeterminate(true);
        updState.setText("İndiriliyor…");
        Guncelle.downloadAndInstall(this, err -> {
            updBar.setVisibility(View.GONE);
            updState.setText(err == null ? "Kurulum ekranı açıldı: \"Güncelle\"ye bas." : err);
        });
    }

    private void save() {
        boolean wasAuto = Kopru.sp(this).getBoolean("auto", false);
        Kopru.sp(this).edit()
                .putString("token", token.getText().toString().trim())
                .putString("repo", repo.getText().toString().trim())
                .putString("branch", branch.getText().toString().trim())
                .putBoolean("auto", auto.isChecked())
                .remove("etag")
                .apply();
        if (auto.isChecked() && !wasAuto) KopruService.start(this, false);
        if (!auto.isChecked() && wasAuto) KopruService.stop(this);
    }

    private void saveAndTest() {
        save();
        status.setText("Deneniyor…");
        new Thread(() -> {
            final String r = Kopru.test(this);
            h.post(() -> status.setText(r));
        }).start();
    }

    private static String hm(long t) {
        return new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(new Date(t));
    }

    private void refresh() {
        SharedPreferences p = Kopru.sp(this);
        boolean ok = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager();
        perm.setVisibility(ok ? View.GONE : View.VISIBLE);
        perm.setText("⚠ Tüm dosyalara erişim izni yok — vermek için dokun");
        boolean free = Build.VERSION.SDK_INT < 23 || ((android.os.PowerManager) getSystemService(POWER_SERVICE))
                .isIgnoringBatteryOptimizations(getPackageName());
        battery.setVisibility(free ? View.GONE : View.VISIBLE);
        battery.setText("⚡ Pil kısıtlaması açık: telefon arka planda Claude'u yavaşlatabilir. Kaldırmak için dokun");

        long t = p.getLong("last", 0);
        boolean has = !Kopru.token(this).isEmpty();
        boolean autoOn = p.getBoolean("auto", false);
        String l0 = p.getString("log", "");
        String firstLine = l0.contains("\n") ? l0.substring(0, l0.indexOf('\n')) : l0;
        boolean err = firstLine.contains("Hata:") && System.currentTimeMillis() - t > 60000;
        if (!has) {
            conn.setText("● Bağlı değil — Ayarlar'dan token gir");
            conn.setTextColor(BAD);
        } else if (err) {
            conn.setText("● Bağlantı sorunu — Günlük'e bak");
            conn.setTextColor(BAD);
        } else {
            conn.setText("● Bağlı" + (autoOn ? " • her " + KopruService.period(this) / 1000 + " sn kontrol" : " • otomatik kapalı")
                    + (t > 0 ? " • son: " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(t)) : ""));
            conn.setTextColor(OK);
        }
        last.setText(t == 0 ? "Henüz eşitlenmedi" : "Son kontrol: " + hm(t));
        log.setText(l0.trim().isEmpty() ? "(boş)" : l0);

        boolean upd = Guncelle.available(this) || Guncelle.indiriliyor;
        updCard.setVisibility(upd ? View.VISIBLE : View.GONE);
        if (upd) {
            updText.setText("Yeni sürüm hazır: " + Guncelle.availableName(this) + "  (yüklü: " + Guncelle.myName(this) + ")");
            updBtn.setEnabled(!Guncelle.indiriliyor);
            updBtn.setAlpha(Guncelle.indiriliyor ? 0.5f : 1f);
            if (Guncelle.indiriliyor) {
                updBar.setVisibility(View.VISIBLE);
                long a = Guncelle.indirilen, b = Guncelle.toplam;
                updBar.setIndeterminate(b <= 0);
                if (b > 0) updBar.setProgress((int) (a * 100 / b));
                updState.setText("İndiriliyor… " + (a >> 20) + (b > 0 ? " / " + (b >> 20) : "") + " MB");
            }
        }

        String is = Kopru.isAd;
        if (is == null) {
            nowTitle.setText("Boşta — komut bekleniyor");
            nowStep.setText(autoOn ? "Claude bir iş verdiğinde burada canlı görünür." : "Otomatik eşitleme kapalı.");
            nowBar.setVisibility(View.GONE);
        } else {
            nowTitle.setText(is);
            int n = Kopru.adimToplam, a = Kopru.adim;
            long b = Kopru.bayt, bt = Kopru.baytToplam;
            StringBuilder st = new StringBuilder();
            if (n > 1) st.append("Adım ").append(Math.min(a + 1, n)).append(" / ").append(n);
            if (bt > 0 && b >= 0) {
                if (st.length() > 0) st.append(" • ");
                st.append(b >> 20).append(" / ").append(bt >> 20).append(" MB");
            }
            nowStep.setText(st.length() == 0 ? "Çalışıyor…" : st.toString());
            int pc = Kopru.percent();
            nowBar.setVisibility(View.VISIBLE);
            nowBar.setIndeterminate(pc < 0);
            if (pc >= 0) nowBar.setProgress(pc);
        }

        String hs = p.getString("gecmis", "[]");
        if (!hs.equals(shownHist)) {
            shownHist = hs;
            histBox.removeAllViews();
            JSONArray arr = Kopru.history(this);
            if (arr.length() == 0) histBox.addView(text("Henüz işlem yok", 14, Theme.SUB, false));
            for (int i = 0; i < arr.length() && i < 40; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                LinearLayout c = card();
                int bad = o.optInt("hata"), good = o.optInt("tamam");
                c.addView(text((bad > 0 ? "✗  " : "✓  ") + o.optString("ozet"), 15, bad > 0 ? BAD : Theme.TXT, true));
                c.addView(text(hm(o.optLong("zaman")) + "   •   " + good + " tamam" + (bad > 0 ? ", " + bad + " hata" : ""),
                        12, Theme.SUB, false));
                String he = o.optString("hatalar", "");
                if (!he.isEmpty()) add(c, text(he, 13, BAD, false), 4);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MP, WC);
                lp.bottomMargin = dp(8);
                histBox.addView(c, lp);
            }
        }

        JSONObject w = Kopru.waiting(this);
        waitSection.setVisibility(w.length() == 0 ? View.GONE : View.VISIBLE);
        String key = w.toString() + p.getString("karar", "");
        if (key.equals(shownWait)) return;
        shownWait = key;
        waitBox.removeAllViews();
        JSONObject karar;
        try {
            karar = new JSONObject(p.getString("karar", "{}"));
        } catch (Exception e) {
            karar = new JSONObject();
        }
        for (Iterator<String> it = w.keys(); it.hasNext(); ) {
            final String id = it.next();
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(12), dp(12), dp(12));
            card.setBackground(round(Theme.SURF, BAD, dp(1), dp(12)));
            card.addView(text(id, 13, Theme.SUB, false));
            card.addView(text(Kopru.describe(w.optString(id)), 15, Theme.TXT, true));
            String k = karar.optString(id, "");
            if (!k.isEmpty()) {
                card.addView(text("onay".equals(k) ? "Onaylandı, uygulanıyor…" : "Reddedildi, bildiriliyor…",
                        14, Theme.ACCENT, false));
            } else {
                LinearLayout r = new LinearLayout(this);
                LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, WC, 1);
                LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, WC, 1);
                b.leftMargin = dp(10);
                r.addView(button("Reddet", false, v -> {
                    Kopru.decide(this, id, false);
                    KopruService.start(this, true);
                    refresh();
                }), a);
                r.addView(button("Sil (onayla)", true, v -> {
                    Kopru.decide(this, id, true);
                    KopruService.start(this, true);
                    refresh();
                }), b);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MP, WC);
                rp.topMargin = dp(10);
                card.addView(r, rp);
            }
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(MP, WC);
            cp.bottomMargin = dp(10);
            waitBox.addView(card, cp);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }
}
