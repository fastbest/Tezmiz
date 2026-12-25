package uz.fastbest.kartformat;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Metin düzenleyici: satır numaraları, bul/değiştir, satıra git, kodlama ve satır sonu seçimi,
 * sözdizimi renklendirme, iki parmakla yazı boyutu, kelime kaydırma.
 */
public class TextEditorActivity extends Activity {

    private static final int MAX = 4 * 1024 * 1024;
    private static final int HL_MAX = 300 * 1024;

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private File file;
    private boolean readOnly, forcedReadOnly;
    private boolean dirty;
    private boolean crlf;
    private Charset charset = StandardCharsets.UTF_8;
    private Charset forced;
    private LineEdit edit;
    private TextView info;
    private LinearLayout findBar;
    private EditText findIn, replIn;
    private float textSize;
    private boolean loading;

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    /** Sol kenarda satır numarası çizen düzenleme kutusu. */
    final class LineEdit extends EditText {
        final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint gut = new Paint();
        boolean numbers = true;
        int cacheOff, cacheCount;

        LineEdit(Context c) {
            super(c);
            num.setColor(Theme.SUB);
            num.setTypeface(Typeface.MONOSPACE);
            num.setTextAlign(Paint.Align.RIGHT);
            gut.setColor(Theme.alpha(Theme.SUB, 0x22));
        }

        int gutter() {
            if (!numbers) return dp(10);
            int lines = Math.max(1, getLineCount());
            int digits = String.valueOf(lines).length();
            num.setTextSize(getTextSize() * 0.8f);
            return (int) (num.measureText("0") * (digits + 1)) + dp(12);
        }

        void updatePad() {
            int g = gutter();
            if (getPaddingLeft() != g) setPadding(g, getPaddingTop(), getPaddingRight(), getPaddingBottom());
        }

        @Override
        protected void onDraw(Canvas c) {
            if (numbers) {
                Layout l = getLayout();
                if (l != null) {
                    int g = getPaddingLeft();
                    int top = getScrollY(), bottom = top + getHeight();
                    c.drawRect(getScrollX(), top, getScrollX() + g - dp(4), bottom, gut);
                    int first = l.getLineForVertical(top), last = l.getLineForVertical(bottom);
                    CharSequence t = getText();
                    int start = l.getLineStart(first);
                    if (start < cacheOff) {
                        cacheOff = 0;
                        cacheCount = 0;
                    }
                    for (int k = cacheOff; k < start && k < t.length(); k++) if (t.charAt(k) == '\n') cacheCount++;
                    cacheOff = start;
                    int count = cacheCount;
                    float x = getScrollX() + g - dp(8);
                    for (int i = first; i <= last; i++) {
                        int ls = l.getLineStart(i);
                        if (i > first && ls > 0 && t.charAt(ls - 1) == '\n') count++;
                        if (ls == 0 || t.charAt(ls - 1) == '\n') {
                            c.drawText(String.valueOf(count + 1), x, l.getLineBaseline(i) + getPaddingTop(), num);
                        }
                    }
                }
            }
            super.onDraw(c);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(savedInstanceState);
        L.init(this);
        Theme.apply(this);
        prefs = getSharedPreferences("editor", MODE_PRIVATE);
        String path = getIntent().getStringExtra("path");
        boolean copied = false;
        if (path == null && getIntent().getData() != null) {
            // "Gravity Metin": başka uygulamadan gelen metin dosyası
            try {
                File f = UriFiles.resolve(this, getIntent().getData());
                if (f == null) {
                    f = UriFiles.resolveOrCopy(this, getIntent().getData());
                    copied = true;
                }
                path = f.getAbsolutePath();
            } catch (java.io.IOException | RuntimeException e) {
                android.widget.Toast.makeText(this, String.valueOf(e.getMessage()), android.widget.Toast.LENGTH_LONG).show();
            }
        }
        if (path == null) {
            finish();
            return;
        }
        file = new File(path);
        forcedReadOnly = copied || getIntent().getBooleanExtra("readOnly", false) || !file.canWrite();
        readOnly = forcedReadOnly;
        String title = getIntent().getStringExtra("title");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Theme.pageBg());
        root.setFitsSystemWindows(true);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Theme.BAR);
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.setMinimumHeight(dp(56));
        bar.addView(barBtn("←", v -> onBackPressed()));
        info = new TextView(this);
        info.setTextColor(Theme.TXT);
        info.setTextSize(16);
        info.setSingleLine(true);
        info.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        info.setText(title != null ? title : file.getName());
        bar.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(barBtn("🔍", v -> toggleFind()));
        if (!forcedReadOnly) bar.addView(barBtn("💾", v -> save(false)));
        final TextView more = barBtn("⋮", null);
        more.setOnClickListener(v -> showMenu(more));
        bar.addView(more);
        root.addView(bar);

        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.VERTICAL);
        findBar.setBackgroundColor(Theme.BAR);
        findBar.setPadding(dp(8), 0, dp(8), dp(6));
        findBar.setVisibility(View.GONE);
        LinearLayout r1 = new LinearLayout(this);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        findIn = field("Bul");
        r1.addView(findIn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r1.addView(barBtn("▲", v -> find(false)));
        r1.addView(barBtn("▼", v -> find(true)));
        findBar.addView(r1);
        LinearLayout r2 = new LinearLayout(this);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        replIn = field("Şununla değiştir");
        r2.addView(replIn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r2.addView(textBtn("Değiştir", v -> replaceOne()));
        r2.addView(textBtn("Tümü", v -> replaceAll()));
        findBar.addView(r2);
        root.addView(findBar);

        edit = new LineEdit(this);
        edit.setTypeface(Typeface.MONOSPACE);
        textSize = prefs.getFloat("size", 14f);
        edit.setTextSize(textSize);
        edit.setTextColor(Theme.TXT);
        edit.setBackgroundColor(Theme.GLASS ? Theme.ROW : Theme.SURF);
        edit.setGravity(Gravity.TOP | Gravity.START);
        edit.setPadding(dp(10), dp(8), dp(12), dp(8));
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.numbers = prefs.getBoolean("numbers", true);
        applyWrap(prefs.getBoolean("wrap", true));
        applyReadOnly();
        final ScaleGestureDetector sg = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        textSize = Math.max(8f, Math.min(32f, textSize * d.getScaleFactor()));
                        edit.setTextSize(textSize);
                        edit.updatePad();
                        return true;
                    }

                    @Override
                    public void onScaleEnd(ScaleGestureDetector d) {
                        prefs.edit().putFloat("size", textSize).apply();
                    }
                });
        edit.setOnTouchListener((v, e) -> {
            sg.onTouchEvent(e);
            return e.getPointerCount() > 1 && e.getActionMasked() != MotionEvent.ACTION_DOWN;
        });
        root.addView(edit, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (!loading) dirty = true;
            }

            @Override
            public void afterTextChanged(Editable s) {
                edit.cacheOff = 0;
                edit.cacheCount = 0;
                edit.updatePad();
                if (!loading) {
                    main.removeCallbacks(rehl);
                    main.postDelayed(rehl, 600);
                }
            }
        });
        load();
    }

    private final Runnable rehl = this::highlight;

    private TextView barBtn(String s, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(s);
        b.setTextColor(Theme.TXT);
        b.setTextSize(19);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        if (l != null) b.setOnClickListener(l);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        }
        return b;
    }

    private TextView textBtn(String s, View.OnClickListener l) {
        TextView b = barBtn(L.t(s), l);
        b.setTextSize(14);
        b.setTextColor(Theme.ACCENT);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(L.t(hint));
        e.setSingleLine(true);
        e.setTextSize(14);
        e.setTextColor(Theme.TXT);
        e.setHintTextColor(Theme.SUB);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.FIELD);
        g.setStroke(dp(1), Theme.OUTLINE);
        g.setCornerRadius(dp(8));
        e.setBackground(g);
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        return e;
    }

    private void applyWrap(boolean wrap) {
        edit.setHorizontallyScrolling(!wrap);
        edit.setHorizontalScrollBarEnabled(!wrap);
    }

    private void applyReadOnly() {
        if (readOnly) {
            edit.setKeyListener(null);
            edit.setTextIsSelectable(true);
        } else {
            edit.setKeyListener(android.text.method.TextKeyListener.getInstance());
            edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            applyWrap(prefs.getBoolean("wrap", true));
        }
    }

    private void showMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        android.view.Menu m = pm.getMenu();
        m.add(0, 1, 0, L.t("Satıra git"));
        m.add(0, 2, 0, L.t("Kodlama") + ": " + charset.name());
        m.add(0, 3, 0, L.t("Satır sonu") + ": " + (crlf ? "CRLF (Windows)" : "LF (Linux/Android)"));
        m.add(0, 4, 0, (prefs.getBoolean("wrap", true) ? "✓ " : "") + L.t("Kelime kaydırma"));
        m.add(0, 5, 0, (edit.numbers ? "✓ " : "") + L.t("Satır numaraları"));
        if (!forcedReadOnly) m.add(0, 6, 0, (readOnly ? "✓ " : "") + L.t("Salt okunur"));
        m.add(0, 7, 0, L.t("Yazı boyutu") + " +");
        m.add(0, 8, 0, L.t("Yazı boyutu") + " −");
        m.add(0, 9, 0, L.t("İstatistik"));
        pm.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: askGoto(); break;
                case 2: askCharset(); break;
                case 3:
                    crlf = !crlf;
                    dirty = true;
                    break;
                case 4: {
                    boolean w = !prefs.getBoolean("wrap", true);
                    prefs.edit().putBoolean("wrap", w).apply();
                    applyWrap(w);
                    break;
                }
                case 5:
                    edit.numbers = !edit.numbers;
                    prefs.edit().putBoolean("numbers", edit.numbers).apply();
                    edit.updatePad();
                    edit.invalidate();
                    break;
                case 6:
                    readOnly = !readOnly;
                    applyReadOnly();
                    break;
                case 7:
                case 8:
                    textSize = Math.max(8f, Math.min(32f, textSize + (it.getItemId() == 7 ? 2 : -2)));
                    edit.setTextSize(textSize);
                    edit.updatePad();
                    prefs.edit().putFloat("size", textSize).apply();
                    break;
                case 9: showStats(); break;
            }
            return true;
        });
        pm.show();
    }

    private void showStats() {
        String t = edit.getText().toString();
        int lines = t.isEmpty() ? 0 : t.split("\n", -1).length;
        int words = t.trim().isEmpty() ? 0 : t.trim().split("\\s+").length;
        new L.Builder(this).setTitle("İstatistik")
                .setMessage(L.t("Satır") + ": " + lines + "\n" + L.t("Kelime") + ": " + words + "\n"
                        + L.t("Karakter") + ": " + t.length() + "\n" + L.t("Boyut") + ": "
                        + DiskOps.sizeText(file.length()) + "\n" + L.t("Kodlama") + ": " + charset.name())
                .setPositiveButton("Tamam", null).show();
    }

    private void askGoto() {
        final EditText e = field("Satır numarası");
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new L.Builder(this).setTitle("Satıra git").setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Git", (d, w) -> {
                    try {
                        int n = Integer.parseInt(e.getText().toString().trim());
                        String t = edit.getText().toString();
                        int pos = 0;
                        for (int i = 1; i < n && pos >= 0; i++) {
                            pos = t.indexOf('\n', pos);
                            if (pos >= 0) pos++;
                        }
                        if (pos < 0) pos = t.length();
                        edit.requestFocus();
                        edit.setSelection(pos);
                    } catch (NumberFormatException ignored) {
                    }
                }).show();
    }

    private void askCharset() {
        final String[] names = {"UTF-8", "UTF-16", "windows-1254", "windows-1251", "windows-1256", "ISO-8859-1", "KOI8-R", "GBK"};
        String[] shown = {"UTF-8", "UTF-16", "Windows-1254 (Türkçe)", "Windows-1251 (Kiril)",
                "Windows-1256 (Arapça)", "ISO-8859-1 (Batı)", "KOI8-R", "GBK (Çince)"};
        new L.Builder(this).setTitle("Kodlama ile yeniden aç")
                .setItems(shown, (d, w) -> {
                    try {
                        forced = Charset.forName(names[w]);
                        load();
                    } catch (RuntimeException e) {
                        toast("Desteklenmiyor");
                    }
                }).show();
    }

    private void toggleFind() {
        boolean show = findBar.getVisibility() != View.VISIBLE;
        findBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            int a = edit.getSelectionStart(), b = edit.getSelectionEnd();
            if (a >= 0 && b > a && b - a < 200) findIn.setText(edit.getText().subSequence(a, b));
            findIn.requestFocus();
        }
    }

    private boolean find(boolean forward) {
        String q = findIn.getText().toString();
        if (q.isEmpty()) return false;
        String t = edit.getText().toString().toLowerCase(Locale.ROOT);
        String ql = q.toLowerCase(Locale.ROOT);
        int pos;
        if (forward) {
            pos = t.indexOf(ql, Math.max(0, edit.getSelectionEnd()));
            if (pos < 0) pos = t.indexOf(ql);
        } else {
            int from = Math.max(0, edit.getSelectionStart() - 1);
            pos = t.lastIndexOf(ql, from);
            if (pos < 0) pos = t.lastIndexOf(ql);
        }
        if (pos < 0) {
            toast("Bulunamadı");
            return false;
        }
        edit.requestFocus();
        edit.setSelection(pos, pos + q.length());
        return true;
    }

    private void replaceOne() {
        if (readOnly) return;
        String q = findIn.getText().toString();
        int a = edit.getSelectionStart(), b = edit.getSelectionEnd();
        if (!q.isEmpty() && b > a && edit.getText().subSequence(a, b).toString().equalsIgnoreCase(q)) {
            edit.getText().replace(a, b, replIn.getText());
        }
        find(true);
    }

    private void replaceAll() {
        if (readOnly) return;
        String q = findIn.getText().toString();
        if (q.isEmpty()) return;
        Matcher m = Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(edit.getText().toString());
        int n = 0;
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(replIn.getText().toString()));
            n++;
        }
        m.appendTail(sb);
        if (n > 0) edit.setText(sb.toString());
        toast(n + " " + L.t("değiştirildi"));
    }

    private void toast(String s) {
        Toast.makeText(this, L.t(s), Toast.LENGTH_SHORT).show();
    }

    private void load() {
        new Thread(() -> {
            String text;
            String err = null;
            boolean truncated = false;
            Charset cs = forced;
            try (InputStream in = new FileInputStream(file)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, Math.min(n, MAX - bo.size()));
                    if (bo.size() >= MAX) {
                        truncated = true;
                        break;
                    }
                }
                byte[] data = bo.toByteArray();
                if (cs == null) {
                    if (data.length >= 2 && ((data[0] == (byte) 0xFF && data[1] == (byte) 0xFE)
                            || (data[0] == (byte) 0xFE && data[1] == (byte) 0xFF))) {
                        cs = StandardCharsets.UTF_16;
                    } else {
                        try {
                            StandardCharsets.UTF_8.newDecoder()
                                    .onMalformedInput(CodingErrorAction.REPORT)
                                    .decode(ByteBuffer.wrap(data));
                            cs = StandardCharsets.UTF_8;
                        } catch (CharacterCodingException e) {
                            cs = Charset.forName(guessLegacy(data));
                        }
                    }
                }
                text = new String(data, cs);
                if (text.startsWith("﻿")) text = text.substring(1);
            } catch (IOException e) {
                text = "";
                err = e.getMessage();
            }
            final boolean hasCrlf = text.contains("\r\n");
            final String t = hasCrlf ? text.replace("\r\n", "\n") : text;
            final String fe = err;
            final boolean tr = truncated;
            final Charset fcs = cs == null ? StandardCharsets.UTF_8 : cs;
            main.post(() -> {
                if (fe != null) {
                    Toast.makeText(this, L.t("Açılamadı: " + fe), Toast.LENGTH_LONG).show();
                    return;
                }
                charset = fcs;
                crlf = hasCrlf;
                loading = true;
                edit.setText(t);
                loading = false;
                dirty = false;
                edit.updatePad();
                if (tr) {
                    readOnly = forcedReadOnly = true;
                    applyReadOnly();
                    info.setText(info.getText() + "  " + L.t("(ilk 4 MB, salt okunur)"));
                }
                highlight();
            });
        }).start();
    }

    /** UTF-8 değilse: Kiril baytları çoksa 1251, yoksa 1254. */
    private static String guessLegacy(byte[] d) {
        int cyr = 0, hi = 0;
        for (byte b : d) {
            int v = b & 0xFF;
            if (v >= 0x80) {
                hi++;
                if (v >= 0xC0) cyr++;
            }
        }
        return hi > 0 && cyr * 10 > hi * 7 ? "windows-1251" : "windows-1254";
    }

    // ------------------------------------------------------------ sözdizimi renkleri

    private static final Pattern P_STR = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*'");
    private static final Pattern P_NUM = Pattern.compile("\\b\\d+(?:\\.\\d+)?\\b");
    private static final Pattern P_LINE_C = Pattern.compile("//[^\\n]*");
    private static final Pattern P_BLOCK_C = Pattern.compile("/\\*[\\s\\S]*?\\*/");
    private static final Pattern P_HASH_C = Pattern.compile("(?m)^\\s*#[^\\n]*");
    private static final Pattern P_TAG = Pattern.compile("</?[A-Za-z][\\w:.-]*|/?>");
    private static final Pattern P_XML_C = Pattern.compile("<!--[\\s\\S]*?-->");
    private static final Pattern P_MD_H = Pattern.compile("(?m)^#{1,6} [^\\n]*");
    private static final Pattern P_KW = Pattern.compile("\\b(?:if|else|for|while|do|return|function|var|let|const|class|"
            + "public|private|protected|static|final|void|int|long|boolean|new|import|package|def|elif|in|is|not|and|or|"
            + "try|catch|except|finally|throw|throws|true|false|null|None|True|False|this|self|switch|case|break|continue|"
            + "extends|implements|interface|from|as|with|lambda|yield|async|await|export|default)\\b");

    private void highlight() {
        Editable e = edit.getText();
        for (ForegroundColorSpan s : e.getSpans(0, e.length(), ForegroundColorSpan.class)) e.removeSpan(s);
        if (e.length() > HL_MAX) return;
        String ext = file.getName().toLowerCase(Locale.ROOT);
        int dot = ext.lastIndexOf('.');
        ext = dot >= 0 ? ext.substring(dot + 1) : "";
        String t = e.toString();
        int kw = Theme.LIGHT ? 0xFF7B1FA2 : 0xFFCE93D8;
        int str = Theme.LIGHT ? 0xFF2E7D32 : 0xFFA5D6A7;
        int num = Theme.LIGHT ? 0xFFE65100 : 0xFFFFCC80;
        int com = Theme.LIGHT ? 0xFF9E9E9E : 0xFF7F8590;
        int tag = Theme.LIGHT ? 0xFF1565C0 : 0xFF90CAF9;
        switch (ext) {
            case "java": case "kt": case "js": case "ts": case "c": case "cpp": case "h": case "cs":
            case "go": case "swift": case "dart": case "php": case "gradle": case "rs":
                paint(e, t, P_KW, kw);
                paint(e, t, P_NUM, num);
                paint(e, t, P_STR, str);
                paint(e, t, P_LINE_C, com);
                paint(e, t, P_BLOCK_C, com);
                break;
            case "py": case "sh": case "rb": case "yml": case "yaml": case "conf": case "ini": case "properties": case "prop":
                paint(e, t, P_KW, kw);
                paint(e, t, P_NUM, num);
                paint(e, t, P_STR, str);
                paint(e, t, P_HASH_C, com);
                break;
            case "json":
                paint(e, t, P_NUM, num);
                paint(e, t, P_KW, kw);
                paint(e, t, P_STR, str);
                break;
            case "xml": case "html": case "htm": case "svg": case "xhtml":
                paint(e, t, P_TAG, tag);
                paint(e, t, P_STR, str);
                paint(e, t, P_XML_C, com);
                break;
            case "css":
                paint(e, t, P_NUM, num);
                paint(e, t, P_STR, str);
                paint(e, t, P_BLOCK_C, com);
                break;
            case "md": case "markdown":
                paint(e, t, P_MD_H, tag);
                break;
            default:
                break;
        }
    }

    private static void paint(Editable e, String t, Pattern p, int color) {
        Matcher m = p.matcher(t);
        int n = 0;
        while (m.find() && n++ < 20000) {
            e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    // ------------------------------------------------------------ kaydet

    private void save(boolean thenClose) {
        if (readOnly) {
            toast("Salt okunur");
            return;
        }
        try (OutputStream out = new FileOutputStream(file)) {
            String t = edit.getText().toString();
            if (crlf) t = t.replace("\n", "\r\n");
            out.write(t.getBytes(charset));
            dirty = false;
            Toast.makeText(this, L.t("Kaydedildi"), Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            if (thenClose) finish();
        } catch (IOException e) {
            Toast.makeText(this, L.t("Kaydedilemedi: " + e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onBackPressed() {
        if (findBar.getVisibility() == View.VISIBLE) {
            findBar.setVisibility(View.GONE);
            return;
        }
        if (dirty && !readOnly) {
            new L.Builder(this).setTitle("Değişiklikler kaydedilsin mi?")
                    .setPositiveButton("Kaydet", (d, w) -> save(true))
                    .setNegativeButton("Kaydetme", (d, w) -> finish())
                    .setNeutralButton("Vazgeç", null).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
