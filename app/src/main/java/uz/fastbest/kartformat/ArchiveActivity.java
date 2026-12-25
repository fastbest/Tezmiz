package uz.fastbest.kartformat;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Gravity Zip" ve "Gravity ISO": başka uygulamadan açılan arşivi, dosya yöneticisini
 * başlatmadan kendi küçük penceresinde gösterir (X-plore Zip gibi).
 */
public final class ArchiveActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<VNode> rows = new ArrayList<>();

    private File file;
    private Uri uri;
    private Vfs fs;
    private VNode dir;
    private boolean image;
    private volatile boolean busy;

    private TextView title, sub, pathView;
    private ProgressBar bar;
    private LinearLayout buttons;
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(b);
        L.init(this);
        Theme.apply(this);
        buildUi();
        Intent in = getIntent();
        String p = in.getStringExtra("path");
        uri = in.getData();
        String name = p != null ? new File(p).getName() : uri != null ? UriFiles.name(this, uri) : "";
        title.setText(name);
        String e = ext(name);
        image = e.equals("iso") || e.equals("img") || e.equals("bin") || e.equals("dmg") || e.equals("wim");
        sub.setText(L.t("Açılıyor…"));
        io.execute(() -> {
            try {
                File f = p != null ? new File(p) : UriFiles.resolveOrCopy(this, uri);
                main.post(() -> {
                    file = f;
                    open(null);
                });
            } catch (IOException | RuntimeException ex) {
                main.post(() -> fail(String.valueOf(ex.getMessage())));
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
        final Vfs f = fs;
        if (f != null) new Thread(f::close).start();
    }

    // ------------------------------------------------------------------ açma

    private void open(final String password) {
        sub.setText(L.t("Okunuyor…"));
        bar.setVisibility(View.VISIBLE);
        io.execute(() -> {
            Vfs got = null;
            String err = null;
            boolean needPw = false, wrong = false;
            String e = ext(file.getName());
            try {
                boolean zipLike = e.equals("zip") || e.equals("jar") || e.equals("apk") || e.equals("epub");
                if (zipLike && password == null && !Zip4jFs.isEncrypted(file)) {
                    try {
                        got = new ZipFs(file);
                    } catch (IOException | RuntimeException ex) {
                        got = null; // ad kodlaması bozuksa 7-Zip motoruyla dene
                    }
                }
                if (got == null) got = new SevenFs(file, getCacheDir(), password);
            } catch (SevenFs.PasswordNeeded ex) {
                needPw = true;
                wrong = ex.wrong;
            } catch (IOException | RuntimeException | LinkageError ex) {
                err = ex.getMessage();
            }
            int count = got == null ? 0 : count(got, got.root());
            final Vfs g = got;
            final String er = err;
            final boolean np = needPw, wr = wrong;
            final int n = count;
            main.post(() -> {
                bar.setVisibility(View.GONE);
                if (np) {
                    askPassword(wr);
                    return;
                }
                if (g == null) {
                    if (image) {
                        sub.setText(DiskOps.sizeText(file.length()) + " • " + L.t("içine bakılamıyor; karta yazabilirsiniz"));
                        buildButtons();
                    } else {
                        fail(er);
                    }
                    return;
                }
                fs = g;
                sub.setText(DiskOps.sizeText(file.length()) + " • " + n + " " + L.t("dosya"));
                buildButtons();
                show(g.root());
            });
        });
    }

    private static int count(Vfs f, VNode d) {
        int n = 0;
        try {
            for (VNode c : f.list(d)) n += c.dir ? count(f, c) : 1;
        } catch (IOException ignored) {
        }
        return n;
    }

    private void show(VNode d) {
        dir = d;
        rows.clear();
        try {
            rows.addAll(fs.list(d));
        } catch (IOException e) {
            toast(e.getMessage());
        }
        Collections.sort(rows, (a, c) -> {
            if (a.dir != c.dir) return a.dir ? -1 : 1;
            return a.name.compareToIgnoreCase(c.name);
        });
        String p = d.path == null || d.path.equals("/") ? "/" : d.path;
        pathView.setText(p);
        adapter.notifyDataSetChanged();
    }

    private void askPassword(boolean wrong) {
        final EditText pass = new EditText(this);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setHint(L.t("Parola"));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), 0);
        if (wrong) {
            TextView t = new TextView(this);
            t.setText(L.t("Parola yanlış"));
            t.setTextColor(0xFFE53935);
            box.addView(t);
        }
        box.addView(pass);
        new L.Builder(this).setTitle(file.getName()).setView(box)
                .setNegativeButton("Vazgeç", (d, w) -> finish())
                .setPositiveButton("Aç", (d, w) -> open(pass.getText().toString()))
                .setOnCancelListener(d -> finish())
                .show();
    }

    private void fail(String msg) {
        bar.setVisibility(View.GONE);
        sub.setText(L.t("Açılamadı") + (msg != null ? ": " + msg : ""));
        buildButtons();
    }

    // ------------------------------------------------------------------ işlemler

    private void tap(VNode n) {
        if (busy) return;
        if (n.dir) {
            show(n);
            return;
        }
        final File out = new File(new File(getCacheDir(), "acilan/" + safe(file.getName())), n.path.replace("..", "_"));
        work(L.t("Açılıyor: ") + n.name, () -> {
            extractOne(n, out);
            main.post(() -> openExtracted(out));
        });
    }

    private void openExtracted(File f) {
        String e = ext(f.getName());
        if (isArchive(e)) {
            startActivity(new Intent(this, ArchiveActivity.class).putExtra("path", f.getAbsolutePath()));
            return;
        }
        if (isText(e)) {
            startActivity(new Intent(this, TextEditorActivity.class)
                    .putExtra("path", f.getAbsolutePath()).putExtra("readOnly", true).putExtra("title", f.getName()));
            return;
        }
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        Uri u = androidx_uri(f);
        Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime != null ? mime : "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(v, f.getName()));
        } catch (RuntimeException ex) {
            toast(L.t("Bu dosyayı açacak uygulama yok"));
        }
    }

    private Uri androidx_uri(File f) {
        return androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", f);
    }

    /** Arşivin yanına, adıyla bir klasöre çıkarır. */
    private void extractHere() {
        if (fs == null || busy) return;
        File parent = file.getParentFile();
        if (parent == null || !parent.canWrite() || file.getAbsolutePath().startsWith(getCacheDir().getAbsolutePath())) {
            parent = new File(Environment.getExternalStorageDirectory(), "Download");
        }
        String base = file.getName().replaceFirst("\\.[^.]{1,5}$", "");
        File dest = new File(parent, base);
        for (int i = 2; dest.exists(); i++) dest = new File(parent, base + " (" + i + ")");
        final File target = dest;
        work(L.t("Çıkarılıyor…"), () -> {
            int[] done = {0};
            extractTree(fs.root(), target, done);
            main.post(() -> new L.Builder(this)
                    .setTitle(L.t("Çıkarıldı"))
                    .setMessage(done[0] + " " + L.t("dosya") + "\n" + target.getAbsolutePath())
                    .setNegativeButton("Tamam", null)
                    .setPositiveButton("Klasörü aç", (d, w) -> reveal(target.getAbsolutePath()))
                    .show());
        });
    }

    private void extractTree(VNode d, File out, int[] done) throws IOException {
        if (!out.isDirectory() && !out.mkdirs()) throw new IOException(L.t("Klasör oluşturulamadı: ") + out);
        for (VNode c : fs.list(d)) {
            if (Thread.currentThread().isInterrupted()) throw new IOException(L.t("İptal edildi"));
            File o = new File(out, safe(c.name));
            if (c.dir) {
                extractTree(c, o, done);
            } else {
                copy(c, o);
                done[0]++;
                final int n = done[0];
                main.post(() -> sub.setText(L.t("Çıkarılıyor…") + " " + n));
            }
        }
    }

    private void extractOne(VNode n, File out) throws IOException {
        File p = out.getParentFile();
        if (p != null && !p.isDirectory() && !p.mkdirs()) throw new IOException(L.t("Klasör oluşturulamadı: ") + p);
        if (out.isFile() && out.length() == n.size && n.size > 0) return;
        copy(n, out);
    }

    private void copy(VNode n, File out) throws IOException {
        try (InputStream in = fs.open(n); OutputStream os = new FileOutputStream(out)) {
            byte[] b = new byte[1 << 16];
            int k;
            while ((k = in.read(b)) > 0) os.write(b, 0, k);
        }
        if (n.modified > 0) //noinspection ResultOfMethodCallIgnored
            out.setLastModified(n.modified);
    }

    private void reveal(String path) {
        startActivity(new Intent(this, ExplorerActivity.class).putExtra("reveal", path)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void writeToCard() {
        Uri u = androidx_uri(file);
        startActivity(new Intent(this, MainActivity.class)
                .putExtra("tool", ext(file.getName()).equals("iso") ? "windows" : "image")
                .putExtra("uri", u.toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
        finish();
    }

    private interface Job {
        void run() throws IOException;
    }

    private void work(String msg, Job j) {
        busy = true;
        bar.setVisibility(View.VISIBLE);
        final CharSequence old = sub.getText();
        sub.setText(msg);
        io.execute(() -> {
            String err = null;
            try {
                j.run();
            } catch (IOException | RuntimeException e) {
                err = e.getMessage();
            }
            final String er = err;
            main.post(() -> {
                busy = false;
                bar.setVisibility(View.GONE);
                sub.setText(old);
                if (er != null) toast(er);
            });
        });
    }

    // ------------------------------------------------------------------ arayüz

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Theme.pageBg());
        root.setFitsSystemWindows(true);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(Theme.BAR);
        head.setPadding(dp(8), dp(8), dp(12), dp(8));
        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(20);
        back.setTextColor(Theme.TXT);
        back.setGravity(Gravity.CENTER);
        back.setMinWidth(dp(44));
        back.setMinHeight(dp(44));
        back.setOnClickListener(v -> onBackPressed());
        head.addView(back);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_file_archive);
        head.addView(ic, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(10), 0, 0, 0);
        title = new TextView(this);
        title.setTextColor(Theme.TXT);
        title.setTextSize(16);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        sub = new TextView(this);
        sub.setTextColor(Theme.SUB);
        sub.setTextSize(13);
        tx.addView(title);
        tx.addView(sub);
        head.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(head);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)));

        pathView = new TextView(this);
        pathView.setTextColor(Theme.ACCENT);
        pathView.setTextSize(13);
        pathView.setPadding(dp(14), dp(8), dp(14), dp(6));
        pathView.setSingleLine(true);
        pathView.setEllipsize(android.text.TextUtils.TruncateAt.START);
        root.addView(pathView);

        ListView list = new ListView(this);
        list.setDivider(null);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((pa, v, pos, id) -> tap(rows.get(pos)));
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        buttons = new LinearLayout(this);
        buttons.setBackgroundColor(Theme.BAR);
        buttons.setPadding(dp(8), dp(8), dp(8), dp(8));
        root.addView(buttons);
        setContentView(root);
    }

    private void buildButtons() {
        buttons.removeAllViews();
        if (image) buttons.addView(button("Karta yaz", true, v -> writeToCard()), weight());
        if (fs != null) buttons.addView(button("Buraya çıkar", !image, v -> extractHere()), weight());
        if (file != null && !file.getAbsolutePath().startsWith(getCacheDir().getAbsolutePath())) {
            buttons.addView(button("Klasöründe göster", false, v -> reveal(file.getAbsolutePath())), weight());
        }
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private TextView button(String s, boolean primary, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(L.t(s));
        b.setGravity(Gravity.CENTER);
        b.setTextSize(14);
        b.setTextColor(primary ? 0xFFFFFFFF : Theme.TXT);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(primary ? Theme.ACCENT : Theme.SURF);
        b.setBackground(bg);
        b.setOnClickListener(l);
        return b;
    }

    @Override
    public void onBackPressed() {
        if (fs != null && dir != null && dir.parent != null && !busy) {
            show(dir.parent);
            return;
        }
        super.onBackPressed();
    }

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int i) {
            return rows.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Row r = v instanceof Row ? (Row) v : new Row();
            VNode n = rows.get(i);
            r.icon.setImageResource(iconFor(n));
            r.name.setText(n.name);
            r.info.setText(n.dir ? L.t("klasör") : DiskOps.sizeText(n.size));
            return r;
        }
    }

    private final class Row extends LinearLayout {
        final ImageView icon = new ImageView(ArchiveActivity.this);
        final TextView name = new TextView(ArchiveActivity.this);
        final TextView info = new TextView(ArchiveActivity.this);

        Row() {
            super(ArchiveActivity.this);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(14), dp(8), dp(14), dp(8));
            setMinimumHeight(dp(56));
            addView(icon, new LayoutParams(dp(34), dp(34)));
            LinearLayout t = new LinearLayout(ArchiveActivity.this);
            t.setOrientation(VERTICAL);
            t.setPadding(dp(12), 0, 0, 0);
            name.setTextColor(Theme.TXT);
            name.setTextSize(15);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            info.setTextColor(Theme.SUB);
            info.setTextSize(12);
            t.addView(name);
            t.addView(info);
            addView(t, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TypedValue tv = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                setBackgroundResource(tv.resourceId);
            }
        }
    }

    private static int iconFor(VNode n) {
        if (n.dir) return R.drawable.ic_folder;
        String e = n.ext();
        if (isArchive(e)) return R.drawable.ic_file_archive;
        if (isText(e)) return R.drawable.ic_file_text;
        switch (e) {
            case "jpg": case "jpeg": case "png": case "gif": case "webp": case "bmp": case "heic":
                return R.drawable.ic_file_image;
            case "mp4": case "mkv": case "webm": case "avi": case "mov": case "3gp":
                return R.drawable.ic_file_video;
            case "mp3": case "m4a": case "ogg": case "wav": case "flac": case "aac": case "opus":
                return R.drawable.ic_file_audio;
            case "pdf":
                return R.drawable.ic_file_pdf;
            case "apk":
                return R.drawable.ic_file_apk;
            default:
                return R.drawable.ic_file;
        }
    }

    static boolean isArchive(String e) {
        switch (e) {
            case "zip": case "jar": case "7z": case "rar": case "tar": case "gz": case "tgz": case "bz2":
            case "xz": case "iso": case "cab":
                return true;
            default:
                return false;
        }
    }

    static boolean isText(String e) {
        switch (e) {
            case "txt": case "json": case "srt": case "vtt": case "xml": case "html": case "htm": case "md":
            case "csv": case "log": case "ini": case "cfg": case "conf": case "java": case "kt": case "py":
            case "js": case "css": case "sh": case "yml": case "yaml": case "properties": case "gradle":
            case "c": case "h": case "cpp": case "ass": case "lrc": case "nfo":
                return true;
            default:
                return false;
        }
    }

    private static String ext(String name) {
        int d = name.lastIndexOf('.');
        return d > 0 ? name.substring(d + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static String safe(String s) {
        return s.replace('/', '_').replace('\\', '_').replace("..", "_");
    }

    private void toast(String s) {
        Toast.makeText(this, s == null ? L.t("Hata") : s, Toast.LENGTH_LONG).show();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
