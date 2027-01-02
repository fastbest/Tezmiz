package uz.fastbest.kartformat;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.animation.DecelerateInterpolator;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** X-plore benzeri ağaç görünümlü, iki panelli dosya yöneticisi. */
public class ExplorerActivity extends Activity {

    // ---------------------------------------------------------------- görünüm sabitleri

    // Renkler temadan gelir (Görünüm ekranı); applyTheme() atar
    private static int BG, BG_DIM, TOP, TOOL_BG, TEXT, MUTED, ACCENT, ORANGE, SELECT, BAR, BAR_BG, CHIP,
            ROOT_ROW, ITEM_ROW, DIVIDER, FIELD, SURF, CHIP_DIM, GUIDE, DIM;

    private static void applyTheme() {
        BG = Theme.GLASS ? Color.TRANSPARENT : Theme.BG;
        BG_DIM = Theme.GLASS ? Theme.alpha(Theme.LIGHT ? 0xFFFFFFFF : 0xFF000000, 0x14)
                : Theme.mix(Theme.BG, Theme.LIGHT ? 0xFF000000 : 0xFFFFFFFF, 0.96f);
        TOP = Theme.BAR;
        TOOL_BG = Theme.BAR;
        TEXT = Theme.TXT;
        MUTED = Theme.SUB;
        ACCENT = Theme.ACCENT;
        ORANGE = Theme.ACCENT;
        SELECT = Theme.alpha(Theme.ACCENT, 0x44);
        BAR = Theme.ACCENT;
        BAR_BG = Theme.TRACK;
        CHIP = Theme.ACCENT;
        ROOT_ROW = Theme.ROW;
        ITEM_ROW = Theme.GLASS ? Color.TRANSPARENT : Theme.BG;
        DIVIDER = Theme.LINE;
        FIELD = Theme.FIELD;
        SURF = Theme.GLASS ? Theme.solidBar() : Theme.SURF;
        CHIP_DIM = Theme.GLASS ? Theme.alpha(Theme.ACCENT, 0x66)
                : Theme.mix(Theme.ACCENT, Theme.BG, Theme.LIGHT ? 0.45f : 0.38f);
        GUIDE = Theme.mix(Theme.ACCENT, Theme.LIGHT ? 0xFF000000 : 0xFF808080, 0.7f);
        DIM = Theme.DIM;
    }

    private int themeStamp;

    private static final Set<String> IMAGES = set("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic",
            "heif");
    private static final Set<String> TEXTS = set("txt", "log", "md", "json", "xml", "html", "htm",
            "css", "js", "java", "kt", "c", "cpp", "h", "py", "sh", "ini", "cfg", "conf",
            "properties", "csv", "srt", "sub", "yml", "yaml", "gradle", "bat", "cmd", "nfo", "m3u");
    private static final Set<String> AUDIO = set("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav",
            "amr", "wma");
    private static final Set<String> VIDEO = set("mp4", "mkv", "avi", "mov", "webm", "3gp", "ts",
            "m4v", "wmv", "flv");
    private static final Set<String> ARCHIVES = set("zip", "7z", "tar", "gz", "tgz", "xz", "txz",
            "bz2", "tbz", "tbz2", "iso", "rar", "jar", "cab", "arj", "lzh", "lha", "wim", "swm", "cpio",
            "rpm", "deb", "dmg", "lzma", "tlz", "z", "taz", "zst", "001", "cbz", "cbr", "cb7", "xar",
            "vhd", "chm", "epub", "aar");
    private static final Set<String> DOCS = set("doc", "docx", "odt", "rtf");
    private static final Set<String> SHEETS = set("xls", "xlsx", "ods");

    private static Set<String> set(String... s) {
        Set<String> out = new HashSet<>();
        Collections.addAll(out, s);
        return out;
    }

    // ---------------------------------------------------------------- ağaç düğümü

    static final int K_VOLUME = 0;
    static final int K_DIR = 1;
    static final int K_FILE = 2;
    static final int K_GROUP = 3;
    static final int K_ACTION = 4;
    static final int K_APP = 5;
    static final int K_INFO = 6;

    static final class TNode {
        int kind;
        int depth;
        TNode parent;
        boolean expanded;
        List<TNode> children = new ArrayList<>();
        String key;
        String title;
        String sub;
        String path;
        String right1;
        String right2;
        float bar = -1;
        int icon;
        Drawable drawable;
        VNode node;
        ApplicationInfo app;
        Runnable action;
        Runnable onLong;
        int loadToken;
        /** Kullanıcı açtıysa yüklenince görünür alana kaydırılır (yenilemelerde kaydırılmaz). */
        boolean scrollOnLoad;
        String group;
        boolean temp;
        int dirs = -1;
        int files = -1;
        /** ZIP dosyası: içeriği dosyanın altında, yerinde açılır (X-plore gibi). */
        boolean arcable;
        /** Satırın sağında açma/kapama anahtarı (null: yok). */
        Boolean toggle;
        Runnable onToggle;
        /** WiFi telefonu satırındaki "Sesli" düğmesi. */
        Runnable onCall;

        boolean expandable() {
            return kind == K_VOLUME || kind == K_DIR || kind == K_GROUP || arcable;
        }

        boolean fileish() {
            return (kind == K_DIR || kind == K_FILE) && node != null;
        }
    }

    // ---------------------------------------------------------------- durum

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbs = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> thumbCache = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private final AtomicBoolean cancelled = new AtomicBoolean();

    private SharedPreferences prefs;
    private LocalFs internal;
    private LocalFs claudeFs;
    private final List<LocalFs> otherVolumes = new ArrayList<>();
    private UsbSession usb;
    private VaultFs vault;
    private WifiShare wifi;
    private String wifiCode;
    private final Pane[] panes = new Pane[2];
    private int active;
    private boolean busy;

    private FrameLayout paneRow;
    private FrameLayout colWrap;
    private FrameLayout stripHolder;
    private LinearLayout statusBar;
    private ProgressBar statusProgress;
    private TextView statusText;
    /** "%93 • 2 dk kaldı" */
    private TextView statusPct;

    /** Dosyaları değiştiren işlemler geçmişe yazılır (aramalar, okumalar yazılmaz). */
    private static boolean journaled(String title) {
        String[] keys = {"Kopyala", "Taşı", "Silin", "Çöp kutusuna", "Sıkıştır", "Arşiv açılıyor", "Kopyası oluştur",
                "Kasaya", "Kasa hızlandır", "Yeniden adlandır", "Klasörlere ayrıl", "Kopyalar ayrıl", "Bölün",
                "Birleştir", "APK kopyala", "Dosya oluştur", "Klasör oluştur"};
        for (String k : keys) if (title.startsWith(k) || title.contains(k)) return true;
        return false;
    }

    private static String eta(long sec) {
        if (sec < 60) return sec + " sn";
        if (sec < 3600) return (sec / 60) + " dk";
        return (sec / 3600) + " sa " + (sec % 3600 / 60) + " dk";
    }
    private TextView statusCancel;
    private final List<View[]> toolViews = new ArrayList<>();

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String a = intent.getAction();
            if (UsbSession.ACTION_PERMISSION.equals(a)) {
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                    openUsb();
                } else {
                    toast("USB izni verilmedi");
                }
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(a)) {
                cancelled.set(true);
                io.execute(() -> usb.close());
                refreshRoots();
                toast("Kart okuyucu çıkarıldı");
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(a)) {
                refreshRoots();
            }
        }
    };

    // ---------------------------------------------------------------- yaşam döngüsü

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(savedInstanceState);
        Motion.init(this);
        L.init(this);
        Theme.apply(this);
        applyTheme();
        themeStamp = Theme.stamp;
        prefs = getSharedPreferences("gezgin", MODE_PRIVATE);
        internal = new LocalFs("Dahili depolama", Environment.getExternalStorageDirectory());
        findOtherVolumes();
        usb = new UsbSession(this);
        NtfsFormatter.tool = new File(getApplicationInfo().nativeLibraryDir, "libmkntfs.so");
        NtfsFormatter.workDir = getCacheDir();
        if (Kopru.sp(this).getBoolean("auto", false) && !Kopru.token(this).isEmpty()) KopruService.start(this, false);
        Guncelle.checkSometimes(this);
        BootCode.load(getAssets());
        buildUi();

        IntentFilter f = new IntentFilter(UsbSession.ACTION_PERMISSION);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(usbReceiver, f);
        }

        refreshRoots();
        // Açılışta dahili depolama sol panelde açık gelsin (ya da son açık klasörler)
        if (hasStorageAccess()) {
            for (int i = 0; i < 2; i++) {
                String last = prefs.getBoolean("restoreLast", true) ? prefs.getString("last" + i, null) : null;
                if (last == null && i == 1) continue;
                startReveal(panes[i], last);
            }
        }
        if (prefs.getBoolean("fullscreen", false)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        setActive(0);
        if (!hasStorageAccess()) askStorageAccess();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        refreshRoots();
        handleIntent(intent);
    }

    /** Başka uygulamadan seçim isteği (GET_CONTENT / PICK) geldiyse true. */
    private boolean pickMode;
    /** Seçici kipinde kabul edilen uzantılar (null: hepsi) ve çoklu seçim izni. */
    private String[] pickExts;
    private boolean pickMulti;
    private TextView topTitle;

    /** Uygulamanın kendi dosya seçicisi: sistemin dosya yöneticisi yerine bu ekran açılır. */
    static Intent picker(android.content.Context c, String title, boolean multi, String... exts) {
        Intent i = new Intent(c, PickerActivity.class).setAction(Intent.ACTION_GET_CONTENT)
                .putExtra("pick_title", title).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multi);
        if (exts != null && exts.length > 0) i.putExtra("pick_ext", exts);
        return i;
    }

    private boolean pickAccepts(VNode f) {
        if (pickExts == null) return true;
        String n = f.name.toLowerCase(Locale.ROOT);
        for (String e : pickExts) if (n.endsWith("." + e)) return true;
        return false;
    }

    /** Klasör ya da arşiv açma isteklerini ve dosya seçme isteklerini karşılar. */
    private void handleIntent(Intent in) {
        if (in == null) return;
        String rv = in.getStringExtra("reveal");
        if (rv != null) {
            in.removeExtra("reveal");
            startReveal(panes[active], rv);
            return;
        }
        String act = in.getAction();
        if (Intent.ACTION_GET_CONTENT.equals(act) || Intent.ACTION_PICK.equals(act)) {
            pickMode = true;
            pickExts = in.getStringArrayExtra("pick_ext");
            pickMulti = in.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
            String t = in.getStringExtra("pick_title");
            if (topTitle != null) {
                topTitle.setText(L.t(t != null ? t : "Bir dosya seçin"));
                topTitle.setTextColor(ACCENT);
            }
            if (pickMulti) toast("Birden fazla dosya için uzun basıp işaretleyin, sonra üstteki ✓ sayısına dokunun");
            // Son seçim yapılan klasörden başla
            String last = getSharedPreferences("pick", MODE_PRIVATE).getString("dir", null);
            if (last != null && new File(last).isDirectory()) startReveal(panes[active], last);
            return;
        }
        if (!Intent.ACTION_VIEW.equals(act) || in.getData() == null) return;
        final Uri u = in.getData();
        String path = pathOf(u);
        if (path != null) {
            File f = new File(path);
            if (f.isDirectory()) {
                startReveal(panes[active], f.getAbsolutePath());
                return;
            }
            if (f.isFile()) {
                String e = f.getName().toLowerCase(Locale.ROOT);
                if ((e.endsWith(".zip") || e.endsWith(".jar")) && !Zip4jFs.isEncrypted(f)) {
                    // ZIP bulunduğu klasörde, kendi altında açılır
                    startReveal(panes[active], f.getAbsolutePath());
                    return;
                }
                startReveal(panes[active], f.getParent());
                TNode t = fileNode(null, fsFor(f).node(f));
                openFile(t);
                return;
            }
        }
        if ("content".equals(u.getScheme())) {
            // Yolu bilinmeyen arşiv: önbelleğe alıp aç
            final File[] got = {null};
            runOp("Dosya hazırlanıyor: ", (pr, c) -> {
                String name = "dosya";
                try (Cursor cur = getContentResolver().query(u, null, null, null, null)) {
                    if (cur != null && cur.moveToFirst()) {
                        int i = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (i >= 0 && cur.getString(i) != null) name = cur.getString(i);
                    }
                } catch (RuntimeException ignored) {
                }
                final File out = new File(getCacheDir(), "acilan_" + name.replaceAll("[/\\\\]", "_"));
                try (InputStream is = getContentResolver().openInputStream(u);
                     java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                    if (is == null) throw new IOException("Dosya açılamadı: " + u);
                    byte[] buf = new byte[1 << 16];
                    int r;
                    while ((r = is.read(buf)) > 0) os.write(buf, 0, r);
                }
                got[0] = out;
                return null;
            }, () -> {
                // işlem bittikten sonra aç (yoksa açma işlemi "Bir işlem sürüyor" diye reddedilir)
                if (got[0] != null) openFile(fileNode(null, fsFor(got[0]).node(got[0])));
            });
        }
    }

    /** file:// ya da "externalstorage" belge adresini gerçek yola çevirir. */
    private String pathOf(Uri u) {
        if ("file".equals(u.getScheme())) return u.getPath();
        if (u.getScheme() == null) return u.getPath();
        String auth = u.getAuthority();
        if ("com.android.externalstorage.documents".equals(auth)) {
            String id = null;
            try {
                id = android.provider.DocumentsContract.isTreeUri(u)
                        ? android.provider.DocumentsContract.getTreeDocumentId(u)
                        : android.provider.DocumentsContract.getDocumentId(u);
            } catch (RuntimeException ignored) {
            }
            if (id == null) return null;
            int colon = id.indexOf(':');
            String vol = colon < 0 ? id : id.substring(0, colon);
            String rest = colon < 0 ? "" : id.substring(colon + 1);
            File base = "primary".equals(vol) ? internal.rootFile() : new File("/storage/" + vol);
            return new File(base, rest).getAbsolutePath();
        }
        String p = u.getPath();
        if (p != null && p.startsWith("/storage/")) return p;
        if (p != null && p.contains("/storage/emulated/")) return p.substring(p.indexOf("/storage/emulated/"));
        if (!"content".equals(u.getScheme())) return null;
        // İndirilenler: "raw:/storage/..." ya da "msf:123" belge kimlikleri
        if ("com.android.providers.downloads.documents".equals(auth)) {
            try {
                String id = android.provider.DocumentsContract.getDocumentId(u);
                if (id != null && id.startsWith("raw:")) return id.substring(4);
                if (id != null && id.startsWith("msf:") && Build.VERSION.SDK_INT >= 29) {
                    String d = dataColumn(android.provider.MediaStore.Files.getContentUri("external"),
                            android.provider.MediaStore.MediaColumns._ID + "=?", new String[]{id.substring(4)});
                    if (d != null) return d;
                }
            } catch (RuntimeException ignored) {
            }
        }
        // Medya sağlayıcıları gerçek yolu "_data" sütununda verir
        String d = dataColumn(u, null, null);
        if (d != null && new File(d).isFile()) return d;
        // Chrome ve diğerleri: aynı ad ve boyuttaki dosyayı indirilenlerde ara
        String name = null;
        long size = -1;
        try (Cursor cur = getContentResolver().query(u, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = cur.getString(i);
                int j = cur.getColumnIndex(android.provider.OpenableColumns.SIZE);
                if (j >= 0 && !cur.isNull(j)) size = cur.getLong(j);
            }
        } catch (RuntimeException ignored) {
        }
        if (name == null && u.getLastPathSegment() != null) name = new File(u.getLastPathSegment()).getName();
        if (name == null || name.isEmpty()) return null;
        File root = internal.rootFile();
        File[] places = {new File(root, "Download"), new File(root, "Downloads"), new File(root, "Claude"), root,
                new File(root, "Documents")};
        for (File dir : places) {
            File f = new File(dir, name);
            if (f.isFile() && (size < 0 || f.length() == size)) return f.getAbsolutePath();
        }
        File dl = new File(root, "Download");
        File[] subs = dl.listFiles();
        if (subs != null) for (File sd : subs) {
            if (!sd.isDirectory()) continue;
            File f = new File(sd, name);
            if (f.isFile() && (size < 0 || f.length() == size)) return f.getAbsolutePath();
        }
        return null;
    }

    private String dataColumn(Uri u, String sel, String[] args) {
        try (Cursor cur = getContentResolver().query(u, new String[]{"_data"}, sel, args, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex("_data");
                if (i >= 0) return cur.getString(i);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** Seçici kipinde dokunulan dosyayı isteyen uygulamaya geri verir. */
    private boolean deliverPick(VNode f) {
        if (!pickMode || f == null || f.dir) return false;
        if (!pickAccepts(f)) {
            StringBuilder b = new StringBuilder();
            for (String e : pickExts) b.append(b.length() == 0 ? "" : ", ").append(e.toUpperCase(Locale.ROOT));
            toast(L.t("Bu dosya seçilemez. Beklenen: ") + b);
            return true;
        }
        withLocal(f, file -> {
            if (file.getParentFile() != null)
                getSharedPreferences("pick", MODE_PRIVATE).edit().putString("dir", file.getParent()).apply();
            try {
                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", file);
                Intent r = new Intent();
                r.setData(uri);
                r.setClipData(ClipData.newRawUri(file.getName(), uri));
                r.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                setResult(RESULT_OK, r);
            } catch (RuntimeException ex) {
                toast("Paylaşılamadı: " + ex.getMessage());
                return;
            }
            finish();
        });
        return true;
    }

    /** Çoklu seçimde işaretli dosyaları birlikte geri verir. */
    private boolean deliverPickMany(java.util.Collection<TNode> sel) {
        if (!pickMode || !pickMulti || sel.isEmpty()) return false;
        ClipData clip = null;
        Uri first = null;
        String dir = null;
        for (TNode t : sel) {
            VNode v = t.node;
            if (v == null || v.dir || !pickAccepts(v)) continue;
            File f = v.fs.localFile(v);
            if (f == null) continue;
            Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            if (first == null) {
                first = u;
                clip = ClipData.newRawUri(f.getName(), u);
                dir = f.getParent();
            } else clip.addItem(new ClipData.Item(u));
        }
        if (first == null) {
            toast("Seçilebilir dosya yok");
            return true;
        }
        if (dir != null) getSharedPreferences("pick", MODE_PRIVATE).edit().putString("dir", dir).apply();
        Intent r = new Intent().setData(first);
        r.setClipData(clip);
        r.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        setResult(RESULT_OK, r);
        finish();
        return true;
    }

    private static final int RC_VIEWER = 4711;

    /** Önceki açılışta çökme olduysa paylaşmayı önerir. */
    private void checkCrash() {
        android.content.SharedPreferences cp = getSharedPreferences("crash", MODE_PRIVATE);
        if (!cp.getBoolean("new", false)) return;
        cp.edit().putBoolean("new", false).apply();
        final File f = App.crashFile(this);
        if (!f.isFile()) return;
        main.postDelayed(() -> snack(L.t("Uygulama son kez hatayla kapandı. Kayıt: ") + "Download/GravityManager/hata.txt",
                L.t("Paylaş"), () -> {
                    try {
                        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_STREAM, uriFor(f))
                                .putExtra(Intent.EXTRA_SUBJECT, "Gravity Manager hata kaydı")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(i, L.t("Paylaş")));
                    } catch (RuntimeException ignored) {
                    }
                }), 1200);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == RC_VIEWER && res == RESULT_OK) main.postDelayed(this::reloadAll, 150);
    }

    @Override
    protected void onResume() {
        super.onResume();
        VoiceCall.listeners.add(callRefresh);
        main.removeCallbacks(callTick);
        main.post(callTick);
        main.removeCallbacks(claudeTick);
        main.postDelayed(claudeTick, 1000);
        if (!pickMode) Guncelle.checkAndPrompt(this);
        Theme.load(this);
        if (themeStamp != Theme.stamp) {
            recreate();
            return;
        }
        refreshRoots();
        if (usb.isOpen()) {
            io.execute(() -> {
                if (usb.checkMedia()) main.post(this::onCardChanged);
            });
        }
    }

    /** Okuyucudaki kart değiştirildi: eski kartın listeleri atılır, yenisi açılır. */
    private void onCardChanged() {
        for (Pane q : panes) {
            if (q.current != null) {
                TNode r = q.current;
                while (r.parent != null) r = r.parent;
                if (r.key != null && r.key.startsWith("usbv")) q.current = null;
            }
            for (int i = q.roots.size() - 1; i >= 0; i--) {
                TNode r = q.roots.get(i);
                if (r.temp && "analysis".equals(r.key)) q.roots.remove(i);
            }
        }
        refreshRoots();
        toast(usb.volumes().isEmpty() ? "Okuyucudaki kart çıkarıldı" : "Yeni kart okundu");
        Pane p = panes[active];
        for (TNode r : p.roots) {
            if (r.key != null && r.key.startsWith("usbv") && !r.expanded) {
                p.current = r;
                expand(p, r);
                break;
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        VoiceCall.listeners.remove(callRefresh);
        main.removeCallbacks(callTick);
        main.removeCallbacks(claudeTick);
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < 2; i++) {
            TNode c = panes[i] == null ? null : panes[i].current;
            if (c != null && c.kind == K_FILE) c = c.parent;
            File f = c != null && c.node != null && c.node.fs instanceof LocalFs ? c.node.fs.localFile(c.node) : null;
            if (f != null) e.putString("last" + i, f.getAbsolutePath()); else e.remove("last" + i);
        }
        e.apply();
    }

    /** Panelde verilen yerel yola kadar klasörleri sırayla açar. */
    private final String[] revealTarget = new String[2];

    private void startReveal(Pane p, String path) {
        String rootPath = internal.rootFile().getAbsolutePath();
        TNode best = null;
        int bestLen = -1;
        for (TNode r : p.roots) {
            if (r.kind != K_VOLUME || r.node == null) continue;
            File rf = r.node.fs.localFile(r.node);
            if (rf == null) continue;
            String rp = rf.getAbsolutePath();
            boolean match = path == null ? rp.equals(rootPath)
                    : (path.equals(rp) || path.startsWith(rp.endsWith("/") ? rp : rp + "/"));
            if (match && rp.length() > bestLen) {
                best = r;
                bestLen = rp.length();
            }
        }
        if (best == null) return;
        revealTarget[p.index] = path;
        p.current = best;
        expand(p, best);
    }

    private void continueReveal(Pane p, TNode n) {
        String target = revealTarget[p.index];
        if (target == null || p.current != n) return;
        File nf = n.node == null ? null : n.node.fs.localFile(n.node);
        if (nf == null || target.equals(nf.getAbsolutePath())) {
            revealTarget[p.index] = null;
            int pos = p.visible.indexOf(n);
            if (pos >= 0) p.scrollTo(pos - 2);
            return;
        }
        for (TNode k : n.children) {
            if (k.node == null || !k.expandable()) continue;
            File kf = k.node.fs.localFile(k.node);
            if (kf == null) continue;
            String kp = kf.getAbsolutePath();
            if (target.equals(kp) || target.startsWith(kp + "/")) {
                p.current = k;
                expand(p, k);
                return;
            }
        }
        revealTarget[p.index] = null;
    }

    @Override
    protected void onDestroy() {
        cancelled.set(true);
        if (installReceiver != null) {
            try {
                unregisterReceiver(installReceiver);
            } catch (RuntimeException ignored) {
            }
        }
        try {
            unregisterReceiver(usbReceiver);
        } catch (RuntimeException ignored) {
        }
        if (wifi != null) wifi.stop();
        unregisterNsd();
        if (ftpServer != null) ftpServer.stop();
        if (vault != null) vault.close();
        for (Zip4jFs z : openVaults.values()) z.close();
        io.execute(() -> usb.close());
        io.shutdown();
        thumbs.shutdownNow();
        counter.shutdownNow();
        clearOpenCache();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        layoutPanes();
    }

    @Override
    public void onBackPressed() {
        if (busy) return;
        Pane p = panes[active];
        if (!p.selected.isEmpty()) {
            p.selected.clear();
            p.refresh();
            return;
        }
        if (goUp(p)) return;
        if (prefs.getBoolean("confirmExit", false)) {
            new L.Builder(this).setMessage("Uygulamadan çıkılsın mı?")
                    .setPositiveButton("Çık", (d, w) -> finish())
                    .setNegativeButton("Vazgeç", null).show();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastBack < 2000) {
            super.onBackPressed();
        } else {
            lastBack = now;
            toast("Çıkmak için tekrar basın");
        }
    }

    private long lastBack;

    private void findOtherVolumes() {
        otherVolumes.clear();
        File[] dirs = getExternalFilesDirs(null);
        if (dirs == null) return;
        for (int i = 1; i < dirs.length; i++) {
            if (dirs[i] == null) continue;
            String p = dirs[i].getAbsolutePath();
            int a = p.indexOf("/Android/data/");
            if (a <= 0) continue;
            File root = new File(p.substring(0, a));
            otherVolumes.add(new LocalFs("SD kart", root));
        }
    }

    // ---------------------------------------------------------------- izinler

    private boolean hasStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void askStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            new L.Builder(this)
                    .setTitle("Dosya erişim izni")
                    .setMessage("Dosya yöneticisinin telefondaki dosyaları gösterebilmesi için "
                            + "\"Tüm dosyalara erişim\" izni gerekiyor. Açılan ekranda izni verin.")
                    .setNegativeButton("Sonra", null)
                    .setPositiveButton("İzin ver", (d, w) -> {
                        try {
                            startActivity(new Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (RuntimeException e) {
                            startActivity(new Intent(
                                    Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        }
                    })
                    .show();
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_MIC) {
            FtpFs.Server s = pendingCall;
            pendingCall = null;
            if (s != null && results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                startCall(s);
            } else if (s != null) {
                toast("Sesli görüşme için mikrofon izni gerekli");
            }
            return;
        }
        refreshRoots();
    }

    private static final int REQ_MIC = 7301;
    private FtpFs.Server pendingCall;
    private LinearLayout callBar;
    private TextView callText;
    private final Runnable callRefresh = () -> {
        main.removeCallbacks(this.callTick);
        main.post(this.callTick);
    };
    private final Runnable callTick = new Runnable() {
        @Override
        public void run() {
            updateCallBar();
            VoiceCall v = VoiceCall.cur;
            if (v != null && v.state != VoiceCall.State.BITTI) main.postDelayed(this, 1000);
        }
    };

    /** Bağlı telefonu sesli arar (isteğe bağlı; "Sesli" düğmesi). */
    private void startCall(FtpFs.Server s) {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingCall = s;
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (VoiceCall.busy()) {
            startActivity(new Intent(this, CallActivity.class));
            return;
        }
        String host = s.host.trim();
        if (!host.replaceFirst("^https?://", "").contains(":")) host += ":" + (s.port > 0 ? s.port : 8080);
        WifiShare.appContext = getApplicationContext();
        VoiceCall.call(this, s.name, host, s.pass, deviceName());
        startActivity(new Intent(this, CallActivity.class));
        main.removeCallbacks(callTick);
        main.post(callTick);
    }

    /** Görüşme sürerken dosya listesinin altındaki çubuk. */
    private void updateCallBar() {
        if (callBar == null) return;
        VoiceCall v = VoiceCall.cur;
        boolean show = v != null && v.state != VoiceCall.State.BITTI && v.state != VoiceCall.State.GELEN;
        callBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        String st = v.state == VoiceCall.State.SURUYOR ? v.duration()
                : L.t(v.state == VoiceCall.State.ARANIYOR ? "Aranıyor…" : "Bağlanıyor…");
        callText.setText(v.peer + "   " + st + (v.muted ? "   •  " + L.t("mikrofon kapalı") : ""));
    }

    // ---------------------------------------------------------------- arayüz iskeleti

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private boolean landscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private TextView label(String text, float size, int color) {
        TextView t = new TextView(this);
        t.setText(L.t(text));
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private static ImageView tinted(ImageView v) {
        v.setColorFilter(MUTED);
        return v;
    }

    private ImageView iconView(int res, int sizeDp) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    private static GradientDrawable round(int fill, int stroke, float strokePx, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        if (stroke != 0) g.setStroke((int) strokePx, stroke);
        return g;
    }

    private void buildUi() {
        LinearLayout rootView = new LinearLayout(this);
        rootView.setOrientation(LinearLayout.VERTICAL);
        overlay = new FrameLayout(this);
        overlay.setBackground(Theme.pageBg());
        overlay.setFitsSystemWindows(true);
        overlay.addView(rootView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Üst çubuk
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(TOP);
        top.setPadding(dp(16), 0, dp(4), 0);
        top.setMinimumHeight(dp(52));
        TextView title = label(getString(R.string.app_name), 20, TEXT);
        topTitle = title;
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(topButton(R.drawable.ic_m_search, v -> askSearch()));
        top.addView(topButton(R.drawable.ic_m_sort, v -> askSort()));
        top.addView(topButton(R.drawable.ic_m_menu, v -> showMenu()));
        rootView.addView(top);

        // Paneller + araç çubuğu: araç çubuğu sütunu etkin panelin yanında durur
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        FrameLayout body = new FrameLayout(this) {
            float dx0, dy0, pos0;
            boolean swiping;
            android.view.VelocityTracker vt;

            @Override
            public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                if (landscape()) return false;
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        dx0 = e.getX();
                        dy0 = e.getY();
                        swiping = false;
                        break;
                    case android.view.MotionEvent.ACTION_MOVE:
                        float dx = e.getX() - dx0, dy = e.getY() - dy0;
                        if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                            swiping = true;
                            dx0 = e.getX();
                            if (paneAnim != null) paneAnim.cancel();
                            pos0 = panePos;
                            vt = android.view.VelocityTracker.obtain();
                            vt.addMovement(e);
                            return true;
                        }
                        break;
                    default:
                        break;
                }
                return false;
            }

            @Override
            public boolean onTouchEvent(android.view.MotionEvent e) {
                if (!swiping) return true;
                if (vt != null) vt.addMovement(e);
                int a = e.getActionMasked();
                float span = Math.max(1, getWidth() - dp(60));
                if (a == android.view.MotionEvent.ACTION_MOVE) {
                    panePos = Math.max(0f, Math.min(1f, pos0 - (e.getX() - dx0) / span));
                    applyPanePos(panePos);
                } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                    float v = 0;
                    if (vt != null) {
                        vt.computeCurrentVelocity(1000);
                        v = vt.getXVelocity();
                        vt.recycle();
                        vt = null;
                    }
                    int target;
                    if (Math.abs(v) > dp(600)) target = v < 0 ? 1 : 0;
                    else target = panePos >= 0.5f ? 1 : 0;
                    swiping = false;
                    animatePaneTo(target);
                }
                return true;
            }
        };
        body.setBackgroundColor(DIVIDER);
        paneRow = body;
        panes[0] = new Pane(0);
        panes[1] = new Pane(1);
        body.addView(panes[0].box, new FrameLayout.LayoutParams(dp(100),
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        body.addView(panes[1].box, new FrameLayout.LayoutParams(dp(100),
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setBackgroundColor(TOOL_BG);
        stripHolder = new FrameLayout(this);
        for (int i = 0; i < 2; i++) {
            stripHolder.addView(panes[i].strip, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        rightCol.addView(stripHolder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132)));
        rightCol.addView(buildToolbar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        colWrap = new FrameLayout(this);
        colWrap.setBackgroundColor(DIVIDER);
        colWrap.addView(rightCol, new FrameLayout.LayoutParams(dp(58),
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        body.addView(colWrap, new FrameLayout.LayoutParams(dp(60),
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        rootView.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // Sesli görüşme çubuğu
        callBar = new LinearLayout(this);
        callBar.setGravity(Gravity.CENTER_VERTICAL);
        callBar.setBackground(round(SURF, Theme.OUTLINE, dp(1), 0));
        callBar.setPadding(dp(14), dp(6), dp(8), dp(6));
        callBar.setVisibility(View.GONE);
        ImageView cIc = iconView(R.drawable.ic_stat_call, 22);
        cIc.setColorFilter(Theme.ACCENT);
        callBar.addView(cIc);
        callText = label("", 14, TEXT);
        callText.setSingleLine(true);
        callText.setPadding(dp(12), 0, dp(8), 0);
        callBar.addView(callText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView cMic = iconView(R.drawable.ic_c_mic, 22);
        cMic.setColorFilter(TEXT);
        cMic.setPadding(dp(8), dp(8), dp(8), dp(8));
        cMic.setOnClickListener(v -> {
            VoiceCall c = VoiceCall.cur;
            if (c != null) c.setMuted(!c.muted);
        });
        callBar.addView(cMic, new LinearLayout.LayoutParams(dp(40), dp(40)));
        ImageView cSpk = iconView(R.drawable.ic_c_speaker, 22);
        cSpk.setColorFilter(TEXT);
        cSpk.setPadding(dp(8), dp(8), dp(8), dp(8));
        cSpk.setOnClickListener(v -> {
            VoiceCall c = VoiceCall.cur;
            if (c != null) c.setSpeaker(!c.speaker);
        });
        callBar.addView(cSpk, new LinearLayout.LayoutParams(dp(40), dp(40)));
        ImageView cEnd = iconView(R.drawable.ic_stat_call, 22);
        cEnd.setColorFilter(0xFFFFFFFF);
        cEnd.setBackground(round(0xFFC62828, 0, 0, dp(18)));
        cEnd.setPadding(dp(8), dp(8), dp(8), dp(8));
        cEnd.setOnClickListener(v -> {
            VoiceCall c = VoiceCall.cur;
            if (c != null) c.hangup();
        });
        LinearLayout.LayoutParams cep = new LinearLayout.LayoutParams(dp(38), dp(38));
        cep.leftMargin = dp(6);
        callBar.addView(cEnd, cep);
        callText.setOnClickListener(v -> startActivity(new Intent(this, CallActivity.class)));
        rootView.addView(callBar);

        // Alt işlem çubuğu
        statusBar = new LinearLayout(this);
        statusBar.setOrientation(LinearLayout.VERTICAL);
        statusBar.setBackgroundColor(TOP);
        statusBar.setPadding(dp(14), dp(8), dp(10), dp(8));
        statusBar.setVisibility(View.GONE);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        statusText = label("", 14, TEXT);
        statusText.setSingleLine(true);
        statusText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(statusText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        statusPct = label("", 13, MUTED);
        statusPct.setPadding(dp(8), 0, dp(4), 0);
        row.addView(statusPct);
        statusCancel = label("İptal", 15, 0xFFFF7A7A);
        statusCancel.setPadding(dp(14), dp(6), dp(8), dp(6));
        statusCancel.setOnClickListener(v -> {
            cancelled.set(true);
            statusCancel.setEnabled(false);
            statusCancel.setText(L.t("İptal ediliyor…"));
        });
        row.addView(statusCancel);
        statusBar.addView(row);
        statusProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        statusProgress.setMax(1000);
        statusProgress.setProgressDrawable(barDrawable());
        statusBar.addView(statusProgress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5)));
        rootView.addView(statusBar);

        setContentView(overlay);
        layoutPanes();
        checkCrash();
        main.postDelayed(() -> {
            int b = OpJournal.brokenCount();
            if (b > 0 && !isFinishing()) {
                snack(b + " " + L.t("işlem yarıda kaldı (telefon durdurdu). Hiçbir asıl silinmedi."),
                        L.t("Göster"), this::showOps);
            }
        }, 1500);
    }

    private View topButton(int res, View.OnClickListener l) {
        ImageView b = new ImageView(this);
        b.setImageResource(res);
        b.setColorFilter(TEXT);
        b.setPadding(dp(13), dp(13), dp(13), dp(13));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(50), dp(50)));
        b.setOnClickListener(l);
        b.setBackgroundResource(themeRes(android.R.attr.selectableItemBackgroundBorderless));
        return b;
    }

    private int themeRes(int attr) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(attr, tv, true);
        return tv.resourceId;
    }

    /** Teal doluluk çubuğu. */
    private Drawable barDrawable() {
        GradientDrawable bg = round(BAR_BG, 0, 0, dp(2));
        GradientDrawable fg = round(BAR, 0, 0, dp(2));
        LayerDrawable ld = new LayerDrawable(new Drawable[]{bg,
                new ClipDrawable(fg, Gravity.START, ClipDrawable.HORIZONTAL)});
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        return ld;
    }

    private static final int T_UP = 0;
    private static final int T_NEWFOLDER = 1;
    private static final int T_RENAME = 2;
    private static final int T_COPY = 3;
    private static final int T_MOVE = 4;
    private static final int T_DELETE = 5;
    private static final int T_ZIP = 6;
    private static final int T_EXTRACT = 7;
    private static final int T_SHARE = 8;
    private static final int T_OPENWITH = 9;
    private static final int T_INFO = 10;
    private static final int T_SELECTALL = 11;
    private static final int T_ANALYSIS = 12;
    private static final int T_STAR = 13;
    private static final int T_REFRESH = 14;
    private static final int T_WIFI = 15;
    private static final int T_FTP = 16;
    private static final int T_HIDDEN = 17;
    private static final int T_SORT = 18;
    private static final int T_SEARCH = 19;
    private static final int T_SETTINGS = 20;
    private static final int T_COUNT = 21;
    /** X-plore sırası: soldaki şeritte varsayılan düğmeler. */
    private static final int[] DEFAULT_TOOLS = {T_ZIP, T_DELETE, T_NEWFOLDER, T_WIFI, T_FTP, T_HIDDEN, T_SORT,
            T_SEARCH, T_SETTINGS};

    private View buildToolbar() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(TOOL_BG);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        toolCol = col;
        Object[][] tools = {
                {R.drawable.ic_t_up, "Üst klasör", (Runnable) () -> goUp(panes[active])},
                {R.drawable.ic_c_new, "Yeni", (Runnable) this::askNewFolder},
                {R.drawable.ic_t_rename, "Ad değiştir", (Runnable) this::askRename},
                {R.drawable.ic_t_copy, "Kopyala", (Runnable) () -> copySelected(false)},
                {R.drawable.ic_t_move, "Taşı", (Runnable) () -> copySelected(true)},
                {R.drawable.ic_t_delete, "Sil", (Runnable) this::askDelete},
                {R.drawable.ic_t_zip, "ZIP yap", (Runnable) this::askZip},
                {R.drawable.ic_t_extract, "Arşivi aç", (Runnable) this::extractSelected},
                {R.drawable.ic_t_share, "Paylaş", (Runnable) this::shareSelected},
                {R.drawable.ic_t_openwith, "Birlikte aç", (Runnable) this::openWithSelected},
                {R.drawable.ic_t_info, "Özellikler", (Runnable) this::showProperties},
                {R.drawable.ic_t_selectall, "Tümünü seç", (Runnable) this::selectAll},
                {R.drawable.ic_t_analysis, "Disk analizi", (Runnable) this::analyzeCurrent},
                {R.drawable.ic_t_star, "Sık kullan.", (Runnable) this::addFavorite},
                {R.drawable.ic_t_refresh, "Yenile", (Runnable) () -> reloadPane(panes[active])},
                {R.drawable.ic_t_wifi, "WiFi paylaş", (Runnable) this::toggleWifi},
                {R.drawable.ic_ftp, "FTP sunucusu", (Runnable) this::toggleFtpServer},
                {R.drawable.ic_c_hidden, "Gizliyi göster", (Runnable) this::toggleHidden},
                {R.drawable.ic_c_sort, "Sıralama", (Runnable) this::askSort},
                {R.drawable.ic_search_file, "Ara", (Runnable) this::askSearch},
                {R.drawable.ic_c_settings, "Ayarlar", (Runnable) this::showSettings},
        };
        for (Object[] t : tools) {
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(1), dp(7), dp(1), dp(6));
            b.setBackgroundResource(themeRes(android.R.attr.selectableItemBackground));
            ImageView icon = iconView((Integer) t[0], 28);
            TextView name = label((String) t[1], 10.5f, TEXT);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setLineSpacing(0, 0.92f);
            name.setPadding(0, dp(3), 0, 0);
            b.addView(icon);
            b.addView(name);
            final Runnable r = (Runnable) t[2];
            b.setOnClickListener(v -> {
                if (busy) {
                    toast("Bir işlem sürüyor");
                    return;
                }
                r.run();
            });
            col.addView(b);
            View line = new View(this);
            line.setBackgroundColor(DIVIDER);
            col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            toolViews.add(new View[]{b, icon, name, line});
            toolLabel.add((String) t[1]);
            toolIcon.add((Integer) t[0]);
            toolRun.add(r);
            name.setVisibility(prefs.getBoolean("toolLabels", true) ? View.VISIBLE : View.GONE);
        }
        {
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(1), dp(7), dp(1), dp(6));
            b.setBackgroundResource(themeRes(android.R.attr.selectableItemBackground));
            TextView dots = label("•••", 16, MUTED);
            dots.setGravity(Gravity.CENTER);
            TextView name = label("Diğer", 10.5f, TEXT);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(3), 0, 0);
            b.addView(dots);
            b.addView(name);
            name.setVisibility(prefs.getBoolean("toolLabels", true) ? View.VISIBLE : View.GONE);
            b.setOnClickListener(v -> showMoreTools());
            moreTool = b;
        }
        {
            LinearLayout b = new LinearLayout(this);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(1), dp(7), dp(1), dp(6));
            b.setBackgroundResource(themeRes(android.R.attr.selectableItemBackground));
            ImageView icon = iconView(R.drawable.ic_apps, 28);
            TextView name = label("Düğmeleri ayarla", 10.5f, TEXT);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setLineSpacing(0, 0.92f);
            name.setPadding(0, dp(3), 0, 0);
            b.addView(icon);
            b.addView(name);
            name.setVisibility(prefs.getBoolean("toolLabels", true) ? View.VISIBLE : View.GONE);
            b.setOnClickListener(v -> askToolSet());
            configTool = b;
        }
        sv.addView(col);
        return sv;
    }

    private LinearLayout toolCol;
    private View moreTool;
    private View configTool;

    /** Soldaki şeritte görünecek düğmeler (virgüllü kimlik listesi). */
    private int[] toolSet() {
        String csv = prefs.getString("toolSet", null);
        if (csv == null) return DEFAULT_TOOLS;
        List<Integer> out = new ArrayList<>();
        for (String x : csv.split(",")) {
            try {
                int id = Integer.parseInt(x.trim());
                if (id >= 0 && id < T_COUNT && !out.contains(id)) out.add(id);
            } catch (NumberFormatException ignored) {
            }
        }
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    /** "Düğmeleri ayarla": hangi düğmeler görünsün. */
    private void askToolSet() {
        final List<Integer> order = new ArrayList<>();
        for (int id : toolSet()) order.add(id);
        for (int id : DEFAULT_TOOLS) if (!order.contains(id)) order.add(id);
        for (int id = 0; id < T_COUNT; id++) if (!order.contains(id)) order.add(id);
        final int[] cur = toolSet();
        final String[] names = new String[order.size()];
        final boolean[] on = new boolean[order.size()];
        for (int i = 0; i < order.size(); i++) {
            names[i] = L.t(toolLabel.get(order.get(i)));
            for (int c : cur) if (c == order.get(i)) on[i] = true;
        }
        new L.Builder(this).setTitle("Düğmeleri ayarla")
                .setMultiChoiceItems(names, on, (d, w, checked) -> on[w] = checked)
                .setNegativeButton("Vazgeç", null)
                .setNeutralButton("Varsayılan", (d, w) -> {
                    prefs.edit().remove("toolSet").apply();
                    toolSig = "";
                    updateToolbar();
                })
                .setPositiveButton("Tamam", (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < order.size(); i++) if (on[i]) sb.append(order.get(i)).append(',');
                    prefs.edit().putString("toolSet", sb.toString()).apply();
                    toolSig = "";
                    updateToolbar();
                }).show();
    }

    private void toggleHidden() {
        boolean h = !prefs.getBoolean("hidden", false);
        prefs.edit().putBoolean("hidden", h).apply();
        toast(h ? "Gizli dosyalar gösteriliyor" : "Gizli dosyalar gizlendi");
        reloadAll();
    }
    private final List<String> toolLabel = new ArrayList<>();
    private final List<Integer> toolIcon = new ArrayList<>();
    private final List<Runnable> toolRun = new ArrayList<>();
    private final List<Integer> moreIds = new ArrayList<>();
    private String toolSig = "";

    private void showMoreTools() {
        if (busy) {
            toast("Bir işlem sürüyor");
            return;
        }
        List<Object[]> items = new ArrayList<>();
        for (int id : moreIds) items.add(new Object[]{toolIcon.get(id), toolLabel.get(id), toolRun.get(id)});
        if (items.isEmpty()) return;
        showIconMenu("Diğer", items);
    }

    /** Seçime göre araç sırası (en çok 8 düğme, kalanlar "Diğer" içinde). */
    private int[] toolOrder(boolean any, boolean multi, boolean singleFile, boolean archive) {
        if (!any) return new int[]{T_UP, T_NEWFOLDER, T_SELECTALL, T_ANALYSIS, T_STAR, T_INFO, T_REFRESH,
                T_COPY, T_MOVE, T_RENAME, T_DELETE, T_ZIP, T_EXTRACT, T_SHARE, T_OPENWITH};
        if (multi) return new int[]{T_UP, T_COPY, T_MOVE, T_DELETE, T_ZIP, T_SHARE, T_SELECTALL, T_INFO,
                T_NEWFOLDER, T_RENAME, T_EXTRACT, T_OPENWITH, T_ANALYSIS, T_STAR, T_REFRESH};
        if (archive) return new int[]{T_UP, T_EXTRACT, T_COPY, T_MOVE, T_DELETE, T_SHARE, T_RENAME, T_INFO,
                T_OPENWITH, T_ZIP, T_NEWFOLDER, T_SELECTALL, T_ANALYSIS, T_STAR, T_REFRESH};
        if (singleFile) return new int[]{T_UP, T_COPY, T_MOVE, T_RENAME, T_DELETE, T_SHARE, T_OPENWITH, T_INFO,
                T_ZIP, T_NEWFOLDER, T_SELECTALL, T_ANALYSIS, T_STAR, T_REFRESH, T_EXTRACT};
        return new int[]{T_UP, T_COPY, T_MOVE, T_RENAME, T_DELETE, T_ZIP, T_NEWFOLDER, T_INFO,
                T_SHARE, T_SELECTALL, T_ANALYSIS, T_STAR, T_REFRESH, T_EXTRACT, T_OPENWITH};
    }

    /** Uygulanamayan araçları soluk gösterir. */
    private void updateToolbar() {
        Pane p = panes[active];
        if (p == null || panes[1 - active] == null) return;
        List<VNode> targets = targets(p);
        VNode dir = dirOf(p.current);
        boolean any = !targets.isEmpty();
        boolean single = targets.size() == 1;
        boolean singleFile = single && !targets.get(0).dir;
        boolean writable = any && targets.get(0).fs.writable();
        VNode otherDir = dirOf(other().current);
        boolean[] on = new boolean[T_COUNT];
        on[T_UP] = p.current != null && (p.current.parent != null || p.current.expanded);
        on[T_NEWFOLDER] = dir != null && dir.fs.writable();
        on[T_RENAME] = single && writable;
        on[T_COPY] = any && otherDir != null;
        on[T_MOVE] = any && writable && otherDir != null;
        on[T_DELETE] = any && writable;
        on[T_ZIP] = any;
        on[T_EXTRACT] = singleFile && ARCHIVES.contains(targets.get(0).ext());
        on[T_SHARE] = any;
        on[T_OPENWITH] = singleFile;
        on[T_INFO] = any || dir != null;
        on[T_SELECTALL] = dir != null;
        on[T_ANALYSIS] = dir != null;
        on[T_STAR] = dir != null && dir.fs instanceof LocalFs;
        on[T_REFRESH] = true;
        for (int i = T_WIFI; i < T_COUNT; i++) on[i] = true;
        if (toolCol == null) return;
        if (!prefs.getBoolean("contextTools", false)) {
            // X-plore düzeni: sabit düğmeler; bir şey işaretliyken başa Kopyala/Taşı/Paylaş gelir
            List<Integer> ids = new ArrayList<>();
            if (any) for (int id : new int[]{T_COPY, T_MOVE, T_SHARE}) if (on[id]) ids.add(id);
            for (int id : toolSet()) if (!ids.contains(id)) ids.add(id);
            StringBuilder sb = new StringBuilder("fixed:");
            for (int id : ids) sb.append(id).append(',');
            String sig = sb.toString();
            if (!sig.equals(toolSig)) {
                toolSig = sig;
                toolCol.removeAllViews();
                moreIds.clear();
                for (int id : ids) {
                    View[] tv = toolViews.get(id);
                    toolCol.addView(tv[0]);
                    toolCol.addView(tv[3]);
                }
                if (configTool != null) toolCol.addView(configTool);
            }
            for (int i = 0; i < toolViews.size() && i < on.length; i++) {
                toolViews.get(i)[1].setAlpha(on[i] ? 1f : 0.42f);
                toolViews.get(i)[2].setAlpha(on[i] ? 1f : 0.4f);
            }
            return;
        }
        boolean archive = singleFile && ARCHIVES.contains(targets.get(0).ext());
        int[] order = toolOrder(any, targets.size() > 1, singleFile, archive);
        List<Integer> shown = new ArrayList<>();
        List<Integer> more = new ArrayList<>();
        for (int id : order) {
            if (!on[id]) continue;
            if (shown.size() < 8) shown.add(id); else more.add(id);
        }
        StringBuilder sb = new StringBuilder();
        for (int id : shown) sb.append(id).append(',');
        sb.append('|');
        for (int id : more) sb.append(id).append(',');
        String sig = sb.toString();
        if (sig.equals(toolSig)) return;
        boolean first = toolSig.isEmpty();
        toolSig = sig;
        moreIds.clear();
        moreIds.addAll(more);
        Runnable apply = () -> {
            toolCol.removeAllViews();
            for (int id : shown) {
                View[] tv = toolViews.get(id);
                tv[1].setAlpha(1f);
                tv[2].setAlpha(1f);
                toolCol.addView(tv[0]);
                toolCol.addView(tv[3]);
            }
            if (!more.isEmpty() && moreTool != null) toolCol.addView(moreTool);
        };
        if (first || Motion.off()) {
            apply.run();
            return;
        }
        toolCol.animate().cancel();
        toolCol.animate().alpha(0f).translationY(dp(6)).setDuration(90).setInterpolator(Motion.EMPH_ACCEL)
                .withEndAction(() -> {
                    apply.run();
                    toolCol.setTranslationY(-dp(6));
                    toolCol.animate().alpha(1f).translationY(0f).setDuration(160)
                            .setInterpolator(Motion.EMPH_DECEL).start();
                }).start();
    }

    private float panePos;            // 0 = sol panel açık, 1 = sağ panel açık
    private ValueAnimator paneAnim;
    private boolean paneRowHooked;

    private void layoutPanes() {
        if (panes[0] == null) return;
        boolean land = landscape();
        if (paneAnim != null) paneAnim.cancel();
        if (!paneRowHooked) {
            paneRowHooked = true;
            paneRow.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
                if (r - l != or - ol) applyPanePos(panePos);
            });
        }
        for (int i = 0; i < 2; i++) {
            Pane p = panes[i];
            p.updateChip();
            p.box.setBackgroundColor(i == active || !land ? BG : BG_DIM);
            p.list.setAlpha(i == active || !land ? 1f : 0.82f);
        }
        stripHolder.setVisibility(land ? View.GONE : View.VISIBLE);
        panePos = land ? 1 : active;
        applyPanePos(panePos);
        updateToolbar();
    }

    private void place(View v, int x, int w) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        w = Math.max(w, 0);
        if (lp.leftMargin != x || lp.width != w) {
            lp.leftMargin = x;
            lp.width = w;
            v.setLayoutParams(lp);
        }
        v.setVisibility(w <= 0 ? View.GONE : View.VISIBLE);
    }

    /** Panelleri ve araç çubuğu sütununu yerleştirir. pos: 0 = sol panel etkin, 1 = sağ panel etkin */
    private void applyPanePos(float pos) {
        int w = paneRow.getWidth();
        if (w <= 0) {
            paneRow.post(() -> applyPanePos(panePos));
            return;
        }
        int cw = dp(60);
        int aw = w - cw;
        if (landscape()) {
            int half = (aw - 2) / 2;
            place(panes[0].box, 0, half);
            place(panes[1].box, half + 2, aw - half - 2);
            place(colWrap, aw, cw);
            for (int i = 0; i < 2; i++) {
                Pane p = panes[i];
                FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) p.content.getLayoutParams();
                if (cp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                    cp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    p.content.setLayoutParams(cp);
                }
                p.content.setTranslationX(0);
                p.content.setAlpha(1f);
                p.strip.setVisibility(View.GONE);
            }
            return;
        }
        int colX = Math.round(aw * (1 - pos));
        place(panes[0].box, 0, colX);
        place(colWrap, colX, cw);
        place(panes[1].box, colX + cw, w - colX - cw);
        for (int i = 0; i < 2; i++) {
            Pane p = panes[i];
            FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) p.content.getLayoutParams();
            if (cp.width != aw) { cp.width = aw; p.content.setLayoutParams(cp); }
            p.content.setTranslationX(i == 0 ? colX - aw : 0);
            float stripA = i == 0 ? pos : 1 - pos;
            p.strip.setAlpha(stripA);
            p.strip.setVisibility(stripA <= 0.01f ? View.GONE : View.VISIBLE);
            float act = i == 0 ? 1 - pos : pos;
            p.content.setAlpha(0.45f + 0.55f * act);
        }
    }

    private void setActive(int i) {
        if (active == i && (landscape() || Math.abs(panePos - i) < 0.001f)) {
            updateToolbar();
            return;
        }
        if (landscape() || panes[0] == null || paneRow.getWidth() <= 0) {
            active = i;
            layoutPanes();
            return;
        }
        animatePaneTo(i);
    }

    /** Dikey düzende paneli hedef tarafa yumuşakça oturtur. */
    private void animatePaneTo(final int target) {
        active = target;
        for (int k = 0; k < 2; k++) {
            Pane p = panes[k];
            p.updateChip();
            p.list.setAlpha(1f);
        }
        if (paneAnim != null) paneAnim.cancel();
        float dist = Math.abs(panePos - target);
        paneAnim = ValueAnimator.ofFloat(panePos, target);
        paneAnim.setDuration(Motion.d((long) Math.max(110, 300 * dist)));
        paneAnim.setInterpolator(Motion.EMPH_DECEL);
        paneAnim.addUpdateListener(a -> {
            panePos = (Float) a.getAnimatedValue();
            applyPanePos(panePos);
        });
        paneAnim.start();
        updateToolbar();
        Pane tp = panes[target];
        int pos = tp.current == null ? -1 : tp.visible.indexOf(tp.current);
        if (pos >= 0 && (pos < tp.lm.findFirstVisibleItemPosition() || pos > tp.lm.findLastVisibleItemPosition())) {
            tp.scrollTo(pos - 2);
        }
    }

    @Override
    public void startActivity(Intent intent) {
        super.startActivity(intent);
        overridePendingTransition(R.anim.gm_screen_in, R.anim.gm_screen_out);
    }

    private void toast(String s) {
        Toast.makeText(this, L.t(s), s.length() > 60 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
    }

    private FrameLayout overlay;
    private View snackView;
    private final Runnable snackHide = () -> hideSnack();
    /** İş parçacığında hazırlanan "geri al" işlemi; runOp bitince çubukta gösterilir. */
    private volatile Runnable pendingUndo;

    /** Alttan çıkan bildirim çubuğu; isteğe bağlı eylem düğmesiyle (ör. Geri al). */
    private void snack(String msg, String action, final Runnable act) {
        if (overlay == null) {
            toast(msg);
            return;
        }
        hideSnackNow();
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(4), dp(6), dp(4));
        bar.setMinimumHeight(dp(48));
        int bg = Theme.LIGHT ? 0xFF2E2B3A : 0xFFE9E6F5;
        int fg = Theme.LIGHT ? 0xFFF4F2FA : 0xFF1F1C2A;
        bar.setBackground(round(bg, 0, 0, dp(12)));
        bar.setElevation(dp(6));
        TextView t = label(msg, 14, fg);
        t.setMaxLines(2);
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (action != null && act != null) {
            TextView a = label(action, 14, ORANGE);
            a.setTypeface(Typeface.DEFAULT_BOLD);
            a.setPadding(dp(14), dp(12), dp(12), dp(12));
            a.setBackgroundResource(themeRes(android.R.attr.selectableItemBackground));
            a.setOnClickListener(v -> {
                hideSnack();
                act.run();
            });
            bar.addView(a);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        lp.setMargins(dp(12), 0, dp(12) + dp(60), dp(12));
        overlay.addView(bar, lp);
        snackView = bar;
        bar.setAlpha(0f);
        bar.setTranslationY(dp(24));
        bar.animate().alpha(1f).translationY(0f).setDuration(Motion.d(250))
                .setInterpolator(Motion.EMPH_DECEL).start();
        main.removeCallbacks(snackHide);
        main.postDelayed(snackHide, act != null ? 5000 : 3000);
    }

    private void hideSnack() {
        final View v = snackView;
        if (v == null) return;
        snackView = null;
        main.removeCallbacks(snackHide);
        v.animate().alpha(0f).translationY(dp(24)).setDuration(Motion.d(160))
                .setInterpolator(Motion.EMPH_ACCEL)
                .withEndAction(() -> overlay.removeView(v)).start();
    }

    private void hideSnackNow() {
        if (snackView != null) {
            snackView.animate().cancel();
            overlay.removeView(snackView);
            snackView = null;
        }
    }

    private Pane other() {
        return panes[1 - active];
    }

    // ---------------------------------------------------------------- panel

    final class Pane {
        final int index;
        final FrameLayout box;
        final LinearLayout content;
        final LinearLayout chip;
        final android.widget.HorizontalScrollView chipScroll;
        final LinearLayout strip;
        final VerticalLabel stripLabel;
        final ImageView stripIcon;
        final RecyclerView list;
        final LinearLayoutManager lm;
        final TreeAdapter adapter;
        final List<TNode> roots = new ArrayList<>();
        final List<TNode> visible = new ArrayList<>();
        final Set<TNode> selected = new LinkedHashSet<>();
        TNode current;
        TextView selCount;

        Pane(int index) {
            this.index = index;
            box = new FrameLayout(ExplorerActivity.this);

            content = new LinearLayout(ExplorerActivity.this);
            content.setOrientation(LinearLayout.VERTICAL);
            chipScroll = new android.widget.HorizontalScrollView(ExplorerActivity.this);
            chipScroll.setHorizontalScrollBarEnabled(false);
            chipScroll.setPadding(dp(5), dp(5), dp(5), dp(4));
            chipScroll.setClipToPadding(false);
            chip = new LinearLayout(ExplorerActivity.this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chipScroll.addView(chip);
            LinearLayout chipRow = new LinearLayout(ExplorerActivity.this);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            chipRow.setGravity(Gravity.CENTER_VERTICAL);
            chipRow.addView(chipScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            selCount = new TextView(ExplorerActivity.this);
            selCount.setTextSize(16 * Theme.SCALE);
            selCount.setTextColor(Theme.ACCENT);
            selCount.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
            selCount.setPadding(dp(6), 0, dp(10), 0);
            selCount.setVisibility(View.GONE);
            selCount.setOnClickListener(v -> {
                if (deliverPickMany(selected)) return;
                selected.clear();
                refresh();
            });
            chipRow.addView(selCount, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            content.addView(chipRow);
            list = new RecyclerView(ExplorerActivity.this);
            lm = new LinearLayoutManager(ExplorerActivity.this);
            list.setLayoutManager(lm);
            list.setVerticalScrollBarEnabled(true);
            list.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
            DefaultItemAnimator anim = new DefaultItemAnimator();
            anim.setAddDuration(Motion.d(140));
            anim.setRemoveDuration(Motion.d(90));
            anim.setMoveDuration(Motion.d(160));
            anim.setChangeDuration(0);
            anim.setSupportsChangeAnimations(false);
            list.setItemAnimator(anim);
            adapter = new TreeAdapter(this);
            list.setAdapter(adapter);
            content.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            box.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));

            strip = new LinearLayout(ExplorerActivity.this);
            strip.setOrientation(LinearLayout.VERTICAL);
            strip.setGravity(Gravity.CENTER_HORIZONTAL);
            strip.setBackgroundColor(TOOL_BG);
            strip.setPadding(0, dp(6), 0, dp(6));
            stripIcon = iconView(R.drawable.ic_phone, 26);
            strip.addView(stripIcon);
            ImageView arrow = iconView(R.drawable.ic_tree_closed, 18);
            arrow.setRotation(index == 0 ? 180 : 0);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(18), dp(18));
            alp.topMargin = dp(3);
            strip.addView(arrow, alp);
            stripLabel = new VerticalLabel(ExplorerActivity.this, dp(14), TEXT);
            stripLabel.setPadding(0, dp(4), 0, dp(4));
            strip.addView(stripLabel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            strip.setOnClickListener(v -> setActive(index));
            strip.setClickable(true);
        }

        /** Görünen listeyi ağaçtan yeniden üretir. */
        void refresh() {
            final List<TNode> old = new ArrayList<>(visible);
            visible.clear();
            for (TNode r : roots) flatten(r, visible);
            if (current != null && !visible.contains(current)) current = null;
            selected.retainAll(new HashSet<>(visible));
            if (old.isEmpty() || old.size() + visible.size() > 4000 || !list.isLaidOut()) {
                adapter.notifyDataSetChanged();
            } else {
                final List<TNode> now = visible;
                DiffUtil.calculateDiff(new DiffUtil.Callback() {
                    @Override public int getOldListSize() { return old.size(); }
                    @Override public int getNewListSize() { return now.size(); }
                    @Override public boolean areItemsTheSame(int o, int n) {
                        TNode a = old.get(o), b = now.get(n);
                        return a == b || (a.key != null && a.key.equals(b.key) && a.depth == b.depth);
                    }
                    @Override public boolean areContentsTheSame(int o, int n) { return false; }
                    @Override public Object getChangePayload(int o, int n) { return "bind"; }
                }, false).dispatchUpdatesTo(adapter);
            }
            updateChip();
            if (selCount != null) {
                if (selected.isEmpty()) {
                    selCount.setVisibility(View.GONE);
                } else {
                    selCount.setText((pickMode && pickMulti ? L.t("Seç") + " ✓ " : "✓ ") + selected.size());
                    selCount.setVisibility(View.VISIBLE);
                }
            }
            if (index == active) updateToolbar();
        }

        void scrollTo(int pos) {
            lm.scrollToPositionWithOffset(Math.max(0, pos), 0);
        }

        private void flatten(TNode n, List<TNode> out) {
            out.add(n);
            if (n.expanded) for (TNode c : n.children) flatten(c, out);
        }

        void updateChip() {
            TNode root = current;
            while (root != null && root.parent != null) root = root.parent;
            String t = root != null ? root.title : getString(R.string.app_name);
            int icon = root != null && root.icon != 0 ? root.icon : R.drawable.ic_phone;
            // köke kadar zincir (dosya seçiliyse klasöründen başlar)
            List<TNode> chain = new ArrayList<>();
            TNode c = current != null && current.kind == K_FILE && current.parent != null
                    ? current.parent : current;
            for (TNode x = c; x != null; x = x.parent) chain.add(0, x);
            if (chain.isEmpty()) chain.add(null);
            int from = Math.max(0, chain.size() - 3);
            chip.removeAllViews();
            boolean on = index == active;
            for (int k = from; k < chain.size(); k++) {
                final TNode seg = chain.get(k);
                boolean first = k == from, last = k == chain.size() - 1;
                TextView tv = label(seg == null ? t : (k == from && from > 0 ? "… " : "") + seg.title,
                        13f, on ? Color.WHITE : TEXT);
                tv.setText(seg == null ? L.exact(t) : (k == from && from > 0 ? "… " : "")
                        + (seg.depth == 0 ? L.exact(seg.title) : seg.title));
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setMaxWidth(dp(150));
                tv.setGravity(Gravity.CENTER_VERTICAL);
                tv.setPadding(first ? dp(7) : dp(13), dp(4), dp(11), dp(4));
                int fill = on ? (last ? CHIP : CHIP_DIM) : (last ? Theme.OUTLINE : FIELD);
                tv.setBackground(new CrumbBg(fill, on ? Theme.mix(CHIP, 0xFFFFFFFF, 0.75f) : Theme.OUTLINE, first));
                if (first && k == 0) {
                    Drawable d = getDrawable(icon);
                    if (d != null) d.setBounds(0, 0, dp(16), dp(16));
                    tv.setCompoundDrawables(d, null, null, null);
                    tv.setCompoundDrawablePadding(dp(5));
                }
                tv.setOnClickListener(v -> {
                    setActive(index);
                    if (seg != null) {
                        current = seg;
                        refresh();
                        int pos = visible.indexOf(seg);
                        if (pos >= 0) scrollTo(pos - 2);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
                if (!first) lp.leftMargin = -dp(5);
                chip.addView(tv, lp);
            }
            chipScroll.post(() -> chipScroll.fullScroll(View.FOCUS_RIGHT));
            stripIcon.setImageResource(icon);
            String label = current == null ? t
                    : current.kind == K_FILE && current.parent != null ? current.parent.title
                    : current.title;
            stripLabel.setText(current != null && current.depth == 0 ? L.exact(label) : label);
        }
    }

    /** Yol çubuğu parçası: sağ ucu ok biçimli, ilk parça dışında sol ucu çentikli. */
    final class CrumbBg extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean first;

        CrumbBg(int fillColor, int edgeColor, boolean first) {
            this.first = first;
            fill.setColor(fillColor);
            edge.setColor(edgeColor);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(dp(1));
        }

        @Override
        public void draw(Canvas cv) {
            android.graphics.Rect b = getBounds();
            float a = dp(8), r = dp(4), o = dp(0.5f);
            Path p = new Path();
            float l = b.left + o, t = b.top + o, rt = b.right - o, bt = b.bottom - o;
            if (first) {
                p.moveTo(l + r, t);
            } else {
                p.moveTo(l, t);
            }
            p.lineTo(rt - a, t);
            p.lineTo(rt, (t + bt) / 2);
            p.lineTo(rt - a, bt);
            if (first) {
                p.lineTo(l + r, bt);
                p.quadTo(l, bt, l, bt - r);
                p.lineTo(l, t + r);
                p.quadTo(l, t, l + r, t);
            } else {
                p.lineTo(l, bt);
                p.lineTo(l + a, (t + bt) / 2);
                p.close();
            }
            cv.drawPath(p, fill);
            cv.drawPath(p, edge);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    // ---------------------------------------------------------------- satır çizimi

    static final class Holder extends RecyclerView.ViewHolder {
        final Row row;

        Holder(Row row) {
            super(row.root);
            this.row = row;
        }
    }

    final class TreeAdapter extends RecyclerView.Adapter<Holder> {
        private final Pane pane;

        TreeAdapter(Pane pane) {
            this.pane = pane;
            setHasStableIds(false);
        }

        @Override
        public int getItemCount() {
            return pane.visible.size();
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            Row r = new Row(pane);
            r.root.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return new Holder(r);
        }

        @Override
        public void onBindViewHolder(Holder h, int position) {
            h.row.bind(pane.visible.get(position));
        }
    }

    /** Ağaç bağlantı çizgilerini ve açık klasör çerçevesini (X-plore gibi) çizen satır kapsayıcısı. */
    final class GuideCard extends LinearLayout {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private TNode node, cur;
        private boolean inFrame, frameFirst, frameLast;

        GuideCard(Context c) {
            super(c);
            setWillNotDraw(false);
            line.setColor(GUIDE);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dp(1.2f));
            line.setStrokeCap(Paint.Cap.ROUND);
            frame.setColor(ORANGE);
            frame.setStyle(Paint.Style.STROKE);
            frame.setStrokeWidth(dp(2));
        }

        private ValueAnimator fade;

        void set(TNode n, TNode current, boolean in, boolean first, boolean last) {
            boolean appear = in && !(inFrame && node == n && cur == current);
            if (fade != null) fade.cancel();
            if (appear && cur != current) {
                frame.setAlpha(0);
                fade = ValueAnimator.ofInt(0, 255);
                fade.setDuration(160);
                fade.addUpdateListener(a -> {
                    frame.setAlpha((Integer) a.getAnimatedValue());
                    invalidate();
                });
                fade.start();
            } else {
                frame.setAlpha(255);
            }
            node = n;
            cur = current;
            inFrame = in;
            frameFirst = first;
            frameLast = last;
            invalidate();
        }

        private boolean isLast(TNode n) {
            TNode p = n.parent;
            return p == null || p.children.isEmpty() || p.children.get(p.children.size() - 1) == n;
        }

        /** a, x'in atası ya da kendisi mi? */
        private boolean ancOrSelf(TNode a, TNode x) {
            for (TNode t = x; t != null; t = t.parent) if (t == a) return true;
            return false;
        }

        private TNode chainChild(TNode p) {
            for (TNode t = cur; t != null; t = t.parent) if (t.parent == p) return t;
            return null;
        }

        private float cx(int k) {
            return dp(3) + dp(14) * k + dp(8);
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            TNode n = node;
            if (n == null) return;
            boolean guides = prefs.getBoolean("guides", true);
            int h = getHeight(), w = getWidth();
            float mid = h / 2f;
            float r = dp(5);
            // dikey geçiş çizgileri
            for (TNode a = n; a.parent != null; a = a.parent) {
                TNode p = a.parent;
                if (!p.expanded) continue;
                float x = cx(a.depth - 1);
                if (ancOrSelf(cur, p)) {            // p, seçili klasörün içinde: tüm çocuklar çizilir
                    if (a != n && !isLast(a)) if (guides) cv.drawLine(x, 0, x, h, line);
                } else if (cur != null && ancOrSelf(p, cur)) {   // p, seçili klasörün atası
                    TNode c = chainChild(p);
                    if (c != null && a != c && p.children.indexOf(a) < p.children.indexOf(c)) {
                        if (guides) cv.drawLine(x, 0, x, h, line);
                    }
                }
            }
            // kendi satırının dirseği
            TNode p = n.parent;
            if (p != null && p.expanded && n.depth >= 1) {
                boolean elbow = false, last = false;
                if (cur != null && ancOrSelf(cur, p)) {
                    elbow = true;
                    last = isLast(n);
                } else if (cur != null && ancOrSelf(p, cur)) {
                    elbow = chainChild(p) == n;
                    last = true;
                }
                if (elbow) {
                    float x = cx(n.depth - 1);
                    float endX = dp(3) + dp(14) * n.depth;
                    if (!last) if (guides) cv.drawLine(x, 0, x, h, line);
                    else if (guides) cv.drawLine(x, 0, x, mid - r, line);
                    path.reset();
                    path.moveTo(x, mid - r);
                    path.quadTo(x, mid, x + r, mid);
                    path.lineTo(endX, mid);
                    if (guides) cv.drawPath(path, line);
                }
            }
            // açık klasörün ok altından aşağı inen çizgi
            if (n.expanded && !n.children.isEmpty() && cur != null
                    && (ancOrSelf(cur, n) || ancOrSelf(n, cur))) {
                float x = cx(n.depth);
                if (guides) cv.drawLine(x, mid + dp(8), x, h, line);
            }
            // açık klasör çerçevesi
            if (inFrame) {
                float o = dp(1);
                cv.drawLine(o, 0, o, h, frame);
                cv.drawLine(w - o, 0, w - o, h, frame);
                if (frameFirst) cv.drawLine(0, o, w, o, frame);
                if (frameLast) cv.drawLine(0, h - o, w, h - o, frame);
            }
        }
    }

    final class Row {
        final Pane pane;
        final LinearLayout root;
        final GuideCard card;
        final View indent;
        final ImageView arrow;
        final ImageView icon;
        final TextView title;
        final TextView sub;
        final TextView path;
        final LinearLayout right;
        final TextView right1;
        final TextView right2;
        final ProgressBar bar;
        final ImageView check;
        final android.widget.Switch toggle;
        final TextView callBtn;
        final LinearLayout counts;
        final TextView countDirs;
        final TextView countFiles;
        final ProgressBar spinner;
        final ImageView badge;
        TNode node;
        int rowBgColor;
        private TNode arrowNode;
        private boolean arrowOpen;

        Row(Pane pane) {
            this.pane = pane;
            root = new LinearLayout(ExplorerActivity.this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(3), 0, dp(3), 0);

            card = new GuideCard(ExplorerActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(3), dp(4), dp(6), dp(4));
            card.setMinimumHeight(dp(rowHeightDp()));
            root.addView(card);
            View divider = new View(ExplorerActivity.this);
            divider.setBackgroundColor(DIVIDER);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1);
            dlp.leftMargin = dp(8);
            root.addView(divider, dlp);

            indent = new View(ExplorerActivity.this);
            card.addView(indent, new LinearLayout.LayoutParams(0, 1));
            arrow = new ImageView(ExplorerActivity.this);
            arrow.setPadding(dp(4), dp(4), dp(4), dp(4));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(24), dp(24));
            ap.leftMargin = -dp(4);
            ap.rightMargin = -dp(4);
            card.addView(arrow, ap);
            arrow.setOnClickListener(v -> {
                if (node != null && node.expandable() && !busy) {
                    setActive(pane.index);
                    pane.current = node;
                    toggle(pane, node);
                }
            });

            FrameLayout iconBox = new FrameLayout(ExplorerActivity.this);
            icon = new ImageView(ExplorerActivity.this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconBox.addView(icon, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            spinner = new ProgressBar(ExplorerActivity.this, null, android.R.attr.progressBarStyleSmall);
            iconBox.addView(spinner, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
            badge = new ImageView(ExplorerActivity.this);
            badge.setPadding(dp(1), dp(1), dp(1), dp(1));
            badge.setBackground(round(SURF, 0, 0, dp(8)));
            iconBox.addView(badge, new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.BOTTOM | Gravity.END));
            card.addView(iconBox, new LinearLayout.LayoutParams(dp(30), dp(30)));

            LinearLayout texts = new LinearLayout(ExplorerActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(9), 0, dp(6), 0);
            title = label("", 14, TEXT);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            sub = label("", 11 * fontScale(), MUTED);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            path = label("", 11 * fontScale(), MUTED);
            path.setSingleLine(true);
            path.setEllipsize(TextUtils.TruncateAt.START);
            counts = new LinearLayout(ExplorerActivity.this);
            counts.setGravity(Gravity.CENTER_VERTICAL);
            counts.addView(tinted(iconView(R.drawable.ic_meta_folder, 12)));
            countDirs = label("", 11 * fontScale(), MUTED);
            countDirs.setPadding(dp(4), 0, dp(14), 0);
            counts.addView(countDirs);
            counts.addView(tinted(iconView(R.drawable.ic_meta_file, 12)));
            countFiles = label("", 11 * fontScale(), MUTED);
            countFiles.setPadding(dp(4), 0, 0, 0);
            counts.addView(countFiles);
            texts.addView(title);
            texts.addView(counts);
            texts.addView(sub);
            texts.addView(path);
            card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            right = new LinearLayout(ExplorerActivity.this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);
            right1 = label("", 11, MUTED);
            right1.setGravity(Gravity.END);
            right2 = label("", 11, TEXT);
            right2.setGravity(Gravity.END);
            bar = new ProgressBar(ExplorerActivity.this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgressDrawable(barDrawable());
            right.addView(right1);
            right.addView(right2);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(80), dp(4));
            bp.topMargin = dp(4);
            right.addView(bar, bp);
            card.addView(right);

            callBtn = label("Sesli", 13, 0xFFFFFFFF);
            callBtn.setGravity(Gravity.CENTER);
            callBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
            callBtn.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_stat_call, 0, 0, 0);
            callBtn.setCompoundDrawablePadding(dp(5));
            callBtn.setBackground(round(0xFF2E7D32, 0, 0, dp(16)));
            callBtn.setVisibility(View.GONE);
            LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cbp.leftMargin = dp(8);
            card.addView(callBtn, cbp);
            callBtn.setOnClickListener(v -> {
                if (node != null && node.onCall != null) node.onCall.run();
            });

            toggle = new android.widget.Switch(ExplorerActivity.this);
            toggle.setVisibility(View.GONE);
            toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(Theme.LIGHT ? 0xFFFFFFFF : 0xFFE0E0E0));
            toggle.setTrackTintList(new android.content.res.ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{ACCENT, Theme.alpha(DIM, 0x88)}));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.leftMargin = dp(8);
            card.addView(toggle, tp);
            toggle.setOnClickListener(v -> {
                if (node != null && node.onToggle != null) node.onToggle.run();
            });

            check = new ImageView(ExplorerActivity.this);
            check.setPadding(dp(9), dp(9), dp(9), dp(9));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(40), dp(40));
            cp.leftMargin = dp(0);
            cp.rightMargin = -dp(6);
            card.addView(check, cp);
            check.setOnClickListener(v -> {
                if (node != null && node.fileish() && !busy) {
                    setActive(pane.index);
                    if (!pane.selected.remove(node)) pane.selected.add(node);
                    pane.refresh();
                }
            });

            root.setTag(this);
            TypedValue tv = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                root.setBackgroundResource(tv.resourceId);
            }
            root.setOnClickListener(v -> {
                if (node != null && pane.visible.contains(node)) onTap(pane, node);
            });
            root.setOnLongClickListener(v -> {
                if (node != null && pane.visible.contains(node)) onLongTap(pane, node);
                return true;
            });
        }

        void bind(TNode n) {
            node = n;
            boolean isCurrent = n == pane.current;
            boolean sel = pane.selected.contains(n);
            card.setBackground(round(sel ? SELECT : Color.TRANSPARENT, 0, 0, 0));
            indent.setLayoutParams(new LinearLayout.LayoutParams(dp(14) * n.depth, 1));
            {
                TNode cur = pane.current;
                boolean in = false, first = false, last = false;
                if (cur != null) {
                    boolean group = cur.expanded && !cur.children.isEmpty();
                    if (n == cur) {
                        in = true;
                        first = true;
                        last = !group;
                    } else if (group) {
                        for (TNode t = n.parent; t != null; t = t.parent) if (t == cur) in = true;
                        if (in) {
                            int pos = pane.visible.indexOf(n);
                            TNode next = pos >= 0 && pos + 1 < pane.visible.size() ? pane.visible.get(pos + 1) : null;
                            boolean nextIn = false;
                            for (TNode t = next == null ? null : next.parent; t != null; t = t.parent) if (t == cur) nextIn = true;
                            last = !nextIn;
                        }
                    }
                }
                card.set(n, cur, in, first, last);
            }
            if (n.expandable()) {
                arrow.setVisibility(View.VISIBLE);
                arrow.setImageResource(R.drawable.ic_tree_closed);
                float to = n.expanded ? 90f : 0f;
                arrow.animate().cancel();
                if (arrowNode == n && arrowOpen != n.expanded && !Motion.off()) {
                    arrow.animate().rotation(to).setDuration(Motion.SHORT)
                            .setInterpolator(Motion.STANDARD).start();
                } else {
                    arrow.setRotation(to);
                }
                arrowNode = n;
                arrowOpen = n.expanded;
            } else {
                arrow.setVisibility(View.INVISIBLE);
            }
            spinner.setVisibility(n.kind == K_INFO && "loading".equals(n.group) ? View.VISIBLE : View.GONE);
            icon.setTag(null);
            if (n.drawable != null) {
                icon.setImageDrawable(n.drawable);
            } else if (n.icon != 0) {
                icon.setImageResource(n.icon);
            } else {
                icon.setImageDrawable(null);
            }
            if (n.kind == K_FILE && n.node != null && hasThumb(n.node.ext())) {
                File f = n.node.fs.localFile(n.node);
                if (f != null && prefs.getBoolean("thumbs", true)) loadThumb(icon, f);
            }
            if (n.kind == K_DIR && n.dirs < 0 && !n.expanded) requestCount(pane, n);
            int bdg = n.kind == K_DIR && n.depth == 1 ? badgeFor(n.title) : 0;
            if (bdg != 0) {
                badge.setImageResource(bdg);
                badge.setVisibility(View.VISIBLE);
            } else {
                badge.setVisibility(View.GONE);
            }
            boolean special = n.kind == K_GROUP || n.kind == K_ACTION || n.kind == K_INFO
                    || (n.kind == K_VOLUME && n.depth == 0);
            title.setText(special ? L.exact(n.title) : n.title);
            title.setTextSize((n.depth == 0 ? 14.5f : 14f) * fontScale());
            title.setTypeface(n.kind == K_FILE || n.kind == K_INFO ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
            title.setTextColor(n.kind == K_INFO ? MUTED : TEXT);

            boolean showCounts = n.dirs >= 0 && (n.expanded || n.kind == K_DIR);
            counts.setVisibility(showCounts ? View.VISIBLE : View.GONE);
            if (showCounts) {
                countDirs.setText(String.valueOf(n.dirs));
                countFiles.setText(String.valueOf(n.files));
            }
            String s = showCounts ? null : n.sub;
            sub.setText(s == null ? "" : special || n.kind == K_APP ? L.t(s) : s);
            sub.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
            path.setText(L.t(n.path == null ? "" : n.path));
            path.setVisibility(n.path == null || n.path.isEmpty() ? View.GONE : View.VISIBLE);

            boolean hasRight = n.right1 != null || n.right2 != null || n.bar >= 0;
            right.setVisibility(hasRight ? View.VISIBLE : View.GONE);
            right1.setText(L.t(n.right1 == null ? "" : n.right1));
            right1.setVisibility(n.right1 == null ? View.GONE : View.VISIBLE);
            right2.setText(L.t(n.right2 == null ? "" : n.right2));
            right2.setVisibility(n.right2 == null ? View.GONE : View.VISIBLE);
            if (n.bar >= 0) {
                bar.setVisibility(View.VISIBLE);
                bar.setProgress((int) (Math.min(1f, n.bar) * 1000));
            } else {
                bar.setVisibility(View.GONE);
            }

            callBtn.setVisibility(n.onCall != null ? View.VISIBLE : View.GONE);
            if (n.toggle != null) {
                toggle.setVisibility(View.VISIBLE);
                if (toggle.isChecked() != n.toggle) toggle.setChecked(n.toggle);
            } else {
                toggle.setVisibility(View.GONE);
            }

            if (n.fileish()) {
                check.setVisibility(View.VISIBLE);
                check.setImageResource(R.drawable.ic_check);
                check.setBackground(null);
                check.setColorFilter(sel ? ACCENT : Theme.alpha(DIM, 0x99));
            } else {
                check.setVisibility(View.GONE);
            }
            root.setPadding(dp(3), n.depth == 0 ? dp(3) : dp(1), dp(3), dp(1));
            int bgc = n.depth == 0 ? ROOT_ROW : ITEM_ROW;
            if (rowBgColor != bgc) {
                rowBgColor = bgc;
                root.setBackground(new android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(Theme.alpha(Theme.LIGHT ? 0xFF000000 : 0xFFFFFFFF, 0x26)),
                        new android.graphics.drawable.ColorDrawable(bgc), null));
            }
        }
    }

    private final ExecutorService counter = Executors.newSingleThreadExecutor();
    private final Set<TNode> counting = new HashSet<>();
    private final LruCache<String, int[]> countCache = new LruCache<>(4000);

    /** Kapalı klasörün içindeki klasör/dosya sayısını arka planda sayar, satırı sessizce günceller. */
    private void requestCount(final Pane pane, final TNode n) {
        if (n.node == null || !(n.node.fs instanceof LocalFs) || counting.contains(n)) return;
        final File f = n.node.fs.localFile(n.node);
        if (f == null) return;
        final String key = f.getAbsolutePath() + ":" + f.lastModified();
        int[] c = countCache.get(key);
        if (c != null) {
            n.dirs = c[0];
            n.files = c[1];
            return;
        }
        counting.add(n);
        final boolean hidden = prefs.getBoolean("hidden", false);
        try {
            counter.execute(() -> {
                int d = 0, fl = 0;
                File[] kids = f.listFiles();
                if (kids != null) {
                    for (File k : kids) {
                        if (!hidden && k.getName().startsWith(".")) continue;
                        if (k.isDirectory()) d++; else fl++;
                    }
                }
                final int[] r = kids == null ? null : new int[]{d, fl};
                main.post(() -> {
                    counting.remove(n);
                    if (r == null) return;
                    countCache.put(key, r);
                    n.dirs = r[0];
                    n.files = r[1];
                    int pos = pane.visible.indexOf(n);
                    if (pos >= 0) pane.adapter.notifyItemChanged(pos, "count");
                });
            });
        } catch (RuntimeException e) {
            counting.remove(n);
        }
    }

    private static int badgeFor(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "dcim":
            case "camera":
                return R.drawable.ic_camera;
            case "download":
            case "downloads":
                return R.drawable.ic_download;
            case "music":
            case "audiobooks":
            case "podcasts":
                return R.drawable.ic_file_audio;
            case "movies":
            case "video":
            case "videos":
                return R.drawable.ic_file_video;
            case "pictures":
                return R.drawable.ic_file_image;
            case "documents":
                return R.drawable.ic_file_doc;
            default:
                return 0;
        }
    }

    private static boolean hasThumb(String e) {
        return IMAGES.contains(e) || VIDEO.contains(e) || e.equals("apk") || e.equals("pdf")
                || e.equals("mp3") || e.equals("m4a") || e.equals("flac") || e.equals("ogg");
    }

    /** Dosya türüne göre küçük resim üretir; olmazsa null. */
    private Bitmap makeThumb(File f, int size) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        String e = dot < 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
        try {
            if (IMAGES.contains(e)) return decodeSampled(f, size);
            if (VIDEO.contains(e)) {
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    r.setDataSource(f.getAbsolutePath());
                    Bitmap b = r.getFrameAtTime(1000000);
                    return b == null ? null : scaleTo(b, size);
                } finally {
                    try { r.release(); } catch (Exception ignored) { }
                }
            }
            if (AUDIO.contains(e)) {
                android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
                try {
                    r.setDataSource(f.getAbsolutePath());
                    byte[] pic = r.getEmbeddedPicture();
                    if (pic == null) return null;
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                    int ss = 1;
                    while (o.outWidth / (ss * 2) >= size && o.outHeight / (ss * 2) >= size) ss *= 2;
                    o = new BitmapFactory.Options();
                    o.inSampleSize = ss;
                    return BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                } finally {
                    try { r.release(); } catch (Exception ignored) { }
                }
            }
            if (e.equals("apk")) {
                PackageManager pm = getPackageManager();
                PackageInfo pi = pm.getPackageArchiveInfo(f.getAbsolutePath(), 0);
                if (pi == null || pi.applicationInfo == null) return null;
                pi.applicationInfo.sourceDir = f.getAbsolutePath();
                pi.applicationInfo.publicSourceDir = f.getAbsolutePath();
                Drawable d = pi.applicationInfo.loadIcon(pm);
                if (d == null) return null;
                Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                d.setBounds(0, 0, size, size);
                d.draw(c);
                return b;
            }
            if (e.equals("pdf")) {
                android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(f,
                        android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                try (android.graphics.pdf.PdfRenderer pr = new android.graphics.pdf.PdfRenderer(fd)) {
                    if (pr.getPageCount() == 0) return null;
                    try (android.graphics.pdf.PdfRenderer.Page pg = pr.openPage(0)) {
                        float k = (float) size / Math.max(pg.getWidth(), pg.getHeight());
                        int w = Math.max(1, Math.round(pg.getWidth() * k));
                        int h = Math.max(1, Math.round(pg.getHeight() * k));
                        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        b.eraseColor(Color.WHITE);
                        pg.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        return b;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Bitmap scaleTo(Bitmap b, int size) {
        float k = (float) size / Math.max(b.getWidth(), b.getHeight());
        if (k >= 1) return b;
        Bitmap s = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)),
                Math.max(1, Math.round(b.getHeight() * k)), true);
        if (s != b) b.recycle();
        return s;
    }

    private void loadThumb(final ImageView view, final File f) {
        final String key = f.getAbsolutePath() + ":" + f.lastModified();
        Bitmap b = thumbCache.get(key);
        if (b != null) {
            view.setImageBitmap(b);
            return;
        }
        view.setTag(key);
        try {
            thumbs.execute(() -> {
                Bitmap bm = makeThumb(f, dp(40));
                if (bm == null) return;
                thumbCache.put(key, bm);
                main.post(() -> {
                    if (key.equals(view.getTag())) view.setImageBitmap(bm);
                });
            });
        } catch (RuntimeException ignored) {
        }
    }

    static Bitmap decodeSampled(File f, int target) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (o.outWidth <= 0) return null;
            int s = 1;
            while (o.outWidth / (s * 2) >= target && o.outHeight / (s * 2) >= target) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap full = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (full == null) return null;
            int side = Math.min(full.getWidth(), full.getHeight());
            return Bitmap.createBitmap(full, (full.getWidth() - side) / 2,
                    (full.getHeight() - side) / 2, side, side);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- düğüm üretimi

    private int iconFor(VNode n) {
        if (n.dir) return R.drawable.ic_folder;
        String e = n.ext();
        if (IMAGES.contains(e)) return R.drawable.ic_file_image;
        if (VIDEO.contains(e)) return R.drawable.ic_file_video;
        if (AUDIO.contains(e)) return R.drawable.ic_file_audio;
        if (e.equals("apk")) return R.drawable.ic_file_apk;
        if (ARCHIVES.contains(e)) return R.drawable.ic_file_archive;
        if (e.equals("pdf")) return R.drawable.ic_file_pdf;
        if (TEXTS.contains(e)) return R.drawable.ic_file_text;
        if (DOCS.contains(e)) return R.drawable.ic_file_doc;
        if (SHEETS.contains(e)) return R.drawable.ic_file_sheet;
        return R.drawable.ic_file;
    }

    private static String date(long t) {
        return t > 0 ? new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(new Date(t)) : null;
    }

    private TNode fileNode(TNode parent, VNode v) {
        TNode t = new TNode();
        t.kind = v.dir ? K_DIR : K_FILE;
        t.parent = parent;
        t.depth = parent == null ? 0 : parent.depth + 1;
        t.node = v;
        t.key = "f:" + v.path;
        t.title = v.name;
        t.icon = iconFor(v);
        String d = date(v.modified);
        t.sub = v.dir ? d : DiskOps.sizeText(Math.max(0, v.size)) + (d == null ? "" : "  •  " + d);
        if (!v.dir) {
            String e = v.ext();
            if ((e.equals("zip") || e.equals("jar")) && v.fs.localFile(v) != null) t.arcable = true;
        }
        return t;
    }

    private final Map<String, ZipFs> inlineZips = new HashMap<>();

    /** Yerinde açılan ZIP'in kökü (gerekirse açar; arka planda çağrılır). */
    private VNode inlineZipRoot(TNode n) throws IOException {
        File f = n.node.fs.localFile(n.node);
        if (f == null) throw new IOException("ZIP okunamadı");
        String key = f.getAbsolutePath() + "|" + f.length() + "|" + f.lastModified();
        ZipFs z;
        synchronized (inlineZips) {
            z = inlineZips.get(key);
        }
        if (z == null) {
            if (Zip4jFs.isEncrypted(f)) throw new IOException(L.t("Parolalı ZIP: uzun basıp açın"));
            z = new ZipFs(f);
            synchronized (inlineZips) {
                inlineZips.put(key, z);
            }
        }
        return z.root();
    }

    private TNode special(String key, int kind, int icon, String title, String sub) {
        TNode t = new TNode();
        t.key = key;
        t.kind = kind;
        t.icon = icon;
        t.title = title;
        t.sub = sub;
        return t;
    }

    private TNode volumeNode(Vfs fs, int icon, String key, String pathText) {
        TNode t = special(key, K_VOLUME, icon, fs.title(), null);
        t.node = fs.root();
        t.path = pathText;
        long total = fs.totalBytes();
        long free = fs.freeBytes();
        if (total > 0 && free >= 0) {
            t.right1 = "Boş";
            t.right2 = shortSize(free) + "/" + shortSize(total);
            t.bar = 1f - (float) free / total;
        }
        return t;
    }

    private static String shortSize(long b) {
        if (b >= 1000L * 1000 * 1000) return String.format(Locale.ROOT, "%.0fGB", b / 1e9);
        if (b >= 1000L * 1000) return String.format(Locale.ROOT, "%.0fMB", b / 1e6);
        return String.format(Locale.ROOT, "%.0fKB", b / 1e3);
    }

    /** Kök listesini kurar; var olan düğümlerin açık/kapalı durumu korunur. */
    /** Claude satırının anahtarını ve "Bağlı • son kontrol" yazısını günceller; değiştiyse true. */
    private boolean claudeStatus(TNode n) {
        SharedPreferences kp = Kopru.sp(this);
        boolean has = !Kopru.token(this).isEmpty();
        boolean on = has && kp.getBoolean("auto", false);
        long t = kp.getLong("last", 0);
        String s;
        if (!has) s = L.t("Bağlı değil — dokun: Claude ayarları");
        else if (!on) s = L.t("Bağlantı kesik");
        else {
            s = L.t("Bağlı") + (t > 0 ? " • " + L.t("son kontrol") + " "
                    + new java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new java.util.Date(t)) : "");
            if (Kopru.isAd != null) s = L.t("Çalışıyor: ") + Kopru.isAd;
        }
        boolean changed = !s.equals(n.path) || n.toggle == null || n.toggle != on;
        n.path = s;
        n.toggle = on;
        return changed;
    }

    /** Claude köprüsünü açar ya da kapatır. */
    private void toggleClaude() {
        SharedPreferences kp = Kopru.sp(this);
        if (Kopru.token(this).isEmpty()) {
            toast("Önce Claude ayarlarında GitHub token'ını girin");
            startActivity(new Intent(this, KopruActivity.class));
            refreshRoots();
            return;
        }
        boolean on = !kp.getBoolean("auto", false);
        kp.edit().putBoolean("auto", on).apply();
        if (on) {
            KopruService.start(this, false);
            toast("Claude'a bağlanıldı");
        } else {
            KopruService.stop(this);
            toast("Claude bağlantısı kesildi");
        }
        refreshRoots();
    }

    /** Claude satırındaki son kontrol saatini birkaç saniyede bir tazeler. */
    private final Runnable claudeTick = new Runnable() {
        @Override
        public void run() {
            for (Pane p : panes) {
                if (p == null) continue;
                for (TNode r : p.roots) {
                    if (r.onToggle != null && claudeStatus(r)) p.refresh();
                }
            }
            main.postDelayed(this, 3000);
        }
    };

    private List<TNode> buildRoots(Pane p) {
        List<TNode> out = new ArrayList<>();
        if (!hasStorageAccess()) {
            TNode t = special("perm", K_ACTION, R.drawable.ic_warning, "Dosya erişim izni ver",
                    "Telefondaki dosyaları görmek için gerekli");
            t.action = this::askStorageAccess;
            out.add(t);
        }
        for (TNode n : p.roots) if (n.temp) out.add(n);
        // Claude bağlantısı en üstte durur
        File claudeDir = Kopru.root();
        if (hasStorageAccess() && !claudeDir.isDirectory()) claudeDir.mkdirs();
        if (claudeDir.isDirectory()) {
            if (claudeFs == null) claudeFs = new LocalFs("Claude", claudeDir);
            TNode cn = volumeNode(claudeFs, R.drawable.ic_cloud, "vol:" + claudeDir.getAbsolutePath(),
                    L.t("Claude'un düzenleyebildiği klasör"));
            cn.right1 = null;
            cn.right2 = null;
            cn.bar = -1;
            cn.onToggle = this::toggleClaude;
            claudeStatus(cn);
            out.add(cn);
        }
        out.add(volumeNode(internal, R.drawable.ic_phone,
                "vol:" + internal.rootFile().getAbsolutePath(), internal.rootFile().getAbsolutePath()));
        for (LocalFs v : otherVolumes) {
            out.add(volumeNode(v, R.drawable.ic_sdcard, "vol:" + v.rootFile().getAbsolutePath(),
                    v.rootFile().getAbsolutePath()));
        }
        if (usb.isOpen() && !usb.volumes().isEmpty()) {
            for (CardFs c : usb.volumes()) {
                out.add(volumeNode(c, R.drawable.ic_usb, "usbv" + usb.generation + ":" + c.title(),
                        usb.readerName() + " • " + c.volume().type()));
            }
        } else if (usb.device() != null) {
            TNode t = special("usbopen", K_ACTION, R.drawable.ic_usb, "USB kart (OTG)",
                    usb.isOpen() && usb.error() != null ? usb.error() : "Açmak için dokunun");
            t.action = this::openUsb;
            out.add(t);
        }
        out.add(special("fav", K_GROUP, R.drawable.ic_star, "Sık kullanılanlar", null));
        out.add(special("cats", K_GROUP, R.drawable.ic_meta_folder, "Kategoriler",
                "Resimler, videolar, müzik, belgeler…"));
        out.add(special("recent", K_GROUP, R.drawable.ic_clock, "Son dosyalar", null));
        out.add(special("apps", K_GROUP, R.drawable.ic_apps, "Uygulama yöneticisi", null));
        out.add(special("trash", K_GROUP, R.drawable.ic_t_delete, "Çöp kutusu", "Uzun bas: geri yükle"));
        TNode clean = special("clean", K_ACTION, R.drawable.ic_t_analysis, "Temizlik",
                "Yinelenen dosyalar, boş klasörler, kurulu APK'lar…");
        clean.action = this::runCleanup;
        out.add(clean);
        out.add(special("ftp", K_GROUP, R.drawable.ic_lan, "FTP", null));
        out.add(special("lan", K_GROUP, R.drawable.ic_network, "LAN", null));
        out.add(special("web", K_GROUP, R.drawable.ic_cloud, "Web depolama", null));
        out.add(special("wifi", K_GROUP, R.drawable.ic_wifi, "WiFi dosya paylaşımı", null));
        out.add(special("vault", K_GROUP, R.drawable.ic_vault, "Kasa", "Parolalı ZIP dosyaları"));
        TNode tools = special("tools", K_ACTION, R.drawable.ic_usb_tools, "USB kart araçları",
                "Biçimlendir, imaj yaz, Windows / FreeDOS, PS2…");
        tools.action = this::openTools;
        out.add(tools);
        Set<String> hiddenRoots = new HashSet<>(Arrays.asList(prefs.getString("hiddenRoots", "").split(",")));
        for (int i = out.size() - 1; i >= 0; i--) {
            String k = out.get(i).key;
            if (k != null && hiddenRoots.contains(k.equals("vaultopen") ? "vault" : k)) out.remove(i);
        }
        TNode show = special("show", K_ACTION, R.drawable.ic_t_tools, "Göster", "Listede görünecek bölümler");
        show.action = this::askShownRoots;
        out.add(show);

        // Eski düğümlerin durumunu taşı
        Map<String, TNode> old = new HashMap<>();
        for (TNode n : p.roots) old.put(n.key, n);
        final List<TNode> stillLoading = new ArrayList<>();
        for (TNode n : out) {
            TNode o = old.get(n.key);
            if (o == null || o == n) continue;
            if (o.kind == n.kind && o.expanded) {
                n.expanded = true;
                n.children = o.children;
                n.dirs = o.dirs;
                n.files = o.files;
                for (TNode c : n.children) c.parent = n;
                // eski düğüm hâlâ yükleniyorsa sonuç ona gider; yenisini yeniden yükle
                boolean loading = n.children.isEmpty()
                        || (n.children.size() == 1 && "loading".equals(n.children.get(0).group));
                if (loading) stillLoading.add(n);
            }
            if (p.current == o) p.current = n;
            if (p.selected.remove(o)) p.selected.add(n);
        }
        for (final TNode n : stillLoading) main.post(() -> {
            if (n.expanded && p.roots.contains(n)) expand(p, n);
        });
        return out;
    }

    private void refreshRoots() {
        for (Pane p : panes) {
            if (p == null) continue;
            List<TNode> r = buildRoots(p);
            p.roots.clear();
            p.roots.addAll(r);
            p.refresh();
        }
    }

    // ---------------------------------------------------------------- dokunma

    private void onTap(Pane p, TNode n) {
        setActive(p.index);
        if (busy) return;
        if (!p.selected.isEmpty() && n.fileish()) {
            if (!p.selected.remove(n)) p.selected.add(n);
            p.refresh();
            return;
        }
        if (n.kind == K_INFO) {
            if (n.parent != null && n.parent.kind == K_DIR) {
                if ("empty".equals(n.group) && n.parent.node != null && n.parent.node.fs.writable()) {
                    p.current = n.parent;
                    p.refresh();
                    askNewFolder();
                } else if ("error".equals(n.group)) {
                    p.current = n.parent;
                    reloadPane(p);
                }
            }
            return;
        }
        p.current = n;
        if (n.arcable && n.kind == K_FILE) {
            File lf = n.node.fs.localFile(n.node);
            if (lf != null && !Zip4jFs.isEncrypted(lf)) {
                toggle(p, n);
                return;
            }
        }
        switch (n.kind) {
            case K_ACTION:
                p.refresh();
                if (n.action != null) n.action.run();
                break;
            case K_APP:
                p.refresh();
                appMenu(n);
                break;
            case K_FILE:
                p.refresh();
                openFile(n);
                break;
            default:
                toggle(p, n);
        }
    }

    private void onLongTap(Pane p, TNode n) {
        setActive(p.index);
        if (busy) return;
        if (n.onLong != null) {
            n.onLong.run();
            return;
        }
        if (n.temp && n.depth == 0) {
            p.roots.remove(n);
            p.refresh();
            return;
        }
        if (n.fileish()) showItemMenu(p, n);
    }

    /** Öğeye basılı tutunca açılan, simgeli işlem penceresi. */
    private void showItemMenu(final Pane p, final TNode n) {
        if (!p.selected.contains(n)) p.selected.clear();
        p.current = n;
        p.refresh();
        final VNode v = n.node;
        final boolean writable = v != null && v.fs.writable();
        final String e = v == null ? "" : v.ext();
        final boolean multi = p.selected.size() > 1;
        final List<Object[]> items = new ArrayList<>();
        items.add(new Object[]{R.drawable.ic_t_info, "Özellikler", (Runnable) this::showProperties});
        if (v != null && (multi || !v.dir)) {
            items.add(new Object[]{R.drawable.ic_c_hash, "Hash (SHA-256/MD5)", (Runnable) () -> hashFiles(targets(p))});
        }
        if (v != null && !multi) {
            items.add(new Object[]{R.drawable.ic_c_panes, active == 0 ? "Sağda göster" : "Solda göster",
                    (Runnable) () -> showInOther(n)});
        }
        if (writable) items.add(new Object[]{R.drawable.ic_t_rename, multi ? "Toplu yeniden adlandır" : "Yeniden adlandır", (Runnable) this::askRename});
        items.add(new Object[]{R.drawable.ic_t_copy, "Kopyala (diğer panele)", (Runnable) () -> copySelected(false)});
        items.add(new Object[]{R.drawable.ic_c_clipboard, "Panoya kopyala", (Runnable) () -> toClipboard(p, n, false)});
        if (writable) {
            items.add(new Object[]{R.drawable.ic_t_move, "Taşı (diğer panele)", (Runnable) () -> copySelected(true)});
            items.add(new Object[]{R.drawable.ic_t_move, "Panoya kes", (Runnable) () -> toClipboard(p, n, true)});
        }
        if (!clip.isEmpty() && v != null && v.dir && writable) {
            items.add(new Object[]{R.drawable.ic_t_extract, "Buraya yapıştır (" + clip.size() + ")", (Runnable) () -> paste(v)});
        }
        if (writable) items.add(new Object[]{R.drawable.ic_t_delete, "Sil", (Runnable) this::askDelete});
        if (v != null && (v.fs instanceof Zip4jFs || v.fs instanceof VaultFs)) {
            items.add(new Object[]{R.drawable.ic_vault_open, "Kasadan çıkar (telefona taşı)",
                    (Runnable) () -> moveOutOfVault(targets(p))});
        } else if (v != null && writable) {
            items.add(new Object[]{R.drawable.ic_vault, "Kasaya taşı", (Runnable) () -> moveToVault(targets(p))});
        }
        if (v != null && !v.dir && !multi) {
            if (AUDIO.contains(e) || VIDEO.contains(e)) {
                items.add(new Object[]{R.drawable.ic_c_play,
                        "Çal", (Runnable) () -> openFile(n)});
            }
            if (ARCHIVES.contains(e)) {
                items.add(new Object[]{R.drawable.ic_file_archive, "Arşivin içine bak", (Runnable) () -> openFile(n)});
                items.add(new Object[]{R.drawable.ic_t_extract, "Arşivi çıkar", (Runnable) this::extractSelected});
            }
        }
        items.add(new Object[]{R.drawable.ic_t_share, "Paylaş", (Runnable) this::shareSelected});
        if (v != null && !v.dir && !multi && writable && v.parent != null) {
            items.add(new Object[]{R.drawable.ic_t_copy, "Kopyasını oluştur", (Runnable) () -> duplicate(v)});
        }
        items.add(new Object[]{R.drawable.ic_t_zip, "ZIP oluştur", (Runnable) this::askZip});
        if (writable && v != null && v.fs.localFile(v) != null) {
            items.add(new Object[]{R.drawable.ic_t_move, v.dir && !multi ? "İçini türe göre klasörlere ayır"
                    : "Türe göre klasörlere ayır", (Runnable) () -> sortByType(targets(p))});
        }
        if (v != null && v.dir && !multi && v.fs.localFile(v) != null) {
            items.add(new Object[]{R.drawable.ic_t_copy, "Aynı dosyaları bul", (Runnable) () -> findDuplicates(v)});
        }
        items.add(new Object[]{R.drawable.ic_c_mark, p.selected.contains(n) ? "İşareti kaldır" : "İşaretle", (Runnable) () -> {
            if (!p.selected.remove(n)) p.selected.add(n);
            p.refresh();
        }});
        if (v != null && !v.dir && !multi) {
            items.add(new Object[]{R.drawable.ic_t_openwith, "Şununla aç…", (Runnable) this::openWithSelected});
        }
        if (v != null && v.dir) {
            items.add(new Object[]{R.drawable.ic_t_star, "Sık kullanılanlara ekle", (Runnable) this::addFavorite});
        }
        if (v != null && !multi && v.fs.localFile(v) != null) {
            final File lf = v.fs.localFile(v);
            if (!v.dir && lf.length() > (50L << 20) && v.fs.writable()) {
                items.add(new Object[]{R.drawable.ic_t_zip, "Parçalara böl", (Runnable) () -> askSplit(lf)});
            }
            if (!v.dir && lf.getName().matches("(?i).*\\.0*1$")) {
                items.add(new Object[]{R.drawable.ic_t_extract, "Parçaları birleştir", (Runnable) () -> mergeParts(lf)});
            }
            if (v.dir) {
                final VNode od = dirOf(other().current);
                final File of = od == null ? null : od.fs.localFile(od);
                if (of != null && of.isDirectory() && !of.equals(lf)) {
                    items.add(new Object[]{R.drawable.ic_t_analysis, "Diğer paneldeki klasörle karşılaştır",
                            (Runnable) () -> compareDirs(lf, of)});
                }
            }
        }
        if (v != null && !v.dir && !multi) {
            items.add(new Object[]{R.drawable.ic_c_hex, "Hex görüntüleyici", (Runnable) () ->
                    withLocal(v, file -> startActivity(new Intent(this, HexViewerActivity.class)
                            .putExtra("path", file.getAbsolutePath())))});
        }
        if (v != null && !multi && Build.VERSION.SDK_INT >= 26 && v.fs.localFile(v) != null) {
            final File lf = v.fs.localFile(v);
            items.add(new Object[]{R.drawable.ic_phone, "Ana ekrana ekle", (Runnable) () -> pinShortcut(lf, v.name, iconFor(v))});
        }

        showIconMenu(multi ? p.selected.size() + " öğe" : n.title, items);
    }

    // ---------------------------------------------------------------- böl / birleştir / karşılaştır

    private void askSplit(final File f) {
        final long[] sizes = {100L << 20, 700L << 20, 1L << 30, 2L << 30, (4L << 30) - 1};
        String[] names = {"100 MB", "700 MB (CD)", "1 GB", "2 GB", "4 GB (FAT32 sınırı)"};
        new L.Builder(this).setTitle(L.t("Parça boyutu") + " — " + f.getName())
                .setItems(names, (d, w) -> {
                    final long part = sizes[w];
                    final int count = (int) ((f.length() + part - 1) / part);
                    if (count < 2) {
                        toast("Dosya bu boyuttan küçük");
                        return;
                    }
                    runOp("Bölünüyor", (pr, c) -> {
                        byte[] buf = new byte[1 << 20];
                        long done = 0, total = f.length();
                        try (InputStream in = new java.io.FileInputStream(f)) {
                            for (int i = 1; i <= count; i++) {
                                File out = new File(f.getParentFile(), f.getName() + String.format(Locale.ROOT, ".%03d", i));
                                long left = Math.min(part, total - done);
                                try (java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                                    while (left > 0) {
                                        if (c.isCancelled()) throw new DiskOps.CancelledException();
                                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                                        if (n <= 0) throw new IOException("Beklenmeyen dosya sonu");
                                        os.write(buf, 0, n);
                                        left -= n;
                                        done += n;
                                        pr.onProgress(done, total);
                                    }
                                }
                            }
                        }
                        return count + " " + L.t("parça oluşturuldu");
                    }, this::reloadAll);
                }).show();
    }

    private void mergeParts(final File first) {
        final String base = first.getName().replaceFirst("\\.0*1$", "");
        final String digits = first.getName().substring(base.length() + 1);
        final List<File> parts = new ArrayList<>();
        for (int i = 1; ; i++) {
            String num = String.format(Locale.ROOT, "%0" + digits.length() + "d", i);
            File p = new File(first.getParentFile(), base + "." + num);
            if (!p.isFile()) break;
            parts.add(p);
        }
        if (parts.size() < 2) {
            toast("Diğer parçalar bulunamadı");
            return;
        }
        final File out = new File(first.getParentFile(), base);
        if (out.exists()) {
            toast(L.t("Bu adda bir dosya zaten var: ") + base);
            return;
        }
        long total = 0;
        for (File p : parts) total += p.length();
        final long ftotal = total;
        new L.Builder(this).setTitle("Parçaları birleştir")
                .setMessage(parts.size() + " " + L.t("parça") + " → " + base + " (" + DiskOps.sizeText(total) + ")")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Birleştir", (d, w) -> runOp("Birleştiriliyor", (pr, c) -> {
                    byte[] buf = new byte[1 << 20];
                    long done = 0;
                    try (java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                        for (File p : parts) {
                            try (InputStream in = new java.io.FileInputStream(p)) {
                                int n;
                                while ((n = in.read(buf)) > 0) {
                                    if (c.isCancelled()) throw new DiskOps.CancelledException();
                                    os.write(buf, 0, n);
                                    done += n;
                                    pr.onProgress(done, ftotal);
                                }
                            }
                        }
                    } catch (IOException e) {
                        out.delete();
                        throw e;
                    }
                    return base + " " + L.t("oluşturuldu");
                }, this::reloadAll)).show();
    }

    /** İki klasörü ad, boyut ve tarihe göre karşılaştırır (alt klasörler dahil). */
    private void compareDirs(final File a, final File b) {
        final List<File> onlyA = new ArrayList<>(), onlyB = new ArrayList<>(), diff = new ArrayList<>();
        final int[] same = {0};
        runOp("Karşılaştırılıyor", (pr, c) -> {
            Map<String, File> ma = new HashMap<>(), mb = new HashMap<>();
            walkRel(a, "", ma, c);
            walkRel(b, "", mb, c);
            for (Map.Entry<String, File> e : ma.entrySet()) {
                File o = mb.get(e.getKey());
                if (o == null) onlyA.add(e.getValue());
                else if (o.length() != e.getValue().length()
                        || Math.abs(o.lastModified() - e.getValue().lastModified()) > 2000) diff.add(e.getValue());
                else same[0]++;
            }
            for (Map.Entry<String, File> e : mb.entrySet()) if (!ma.containsKey(e.getKey())) onlyB.add(e.getValue());
            return null;
        }, () -> {
            final Pane p = panes[active];
            TNode g = special("cmp", K_GROUP, R.drawable.ic_t_analysis, L.t("Karşılaştırma") + ": " + a.getName() + " ↔ " + b.getName(),
                    same[0] + " " + L.t("aynı") + " • " + diff.size() + " " + L.t("farklı") + " • uzun bas: kapat");
            g.temp = true;
            g.expanded = true;
            g.onLong = () -> {
                for (Pane q : panes) {
                    q.roots.remove(g);
                    q.refresh();
                }
            };
            addCleanGroup(p, g, "a", L.t("Yalnız burada") + ": " + a.getName(), onlyA, R.drawable.ic_t_copy);
            addCleanGroup(p, g, "b", L.t("Yalnız diğerinde") + ": " + b.getName(), onlyB, R.drawable.ic_t_copy);
            addCleanGroup(p, g, "d", L.t("Farklı (boyut ya da tarih)"), diff, R.drawable.ic_t_rename);
            if (g.children.isEmpty()) {
                snack(L.t("Klasörler aynı") + " (" + same[0] + " " + L.t("dosya") + ")", null, null);
                return;
            }
            addTempGroup(p, g);
        });
    }

    private void walkRel(File dir, String rel, Map<String, File> out, DiskOps.Cancel c) throws IOException {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (c.isCancelled()) throw new DiskOps.CancelledException();
            String r = rel.isEmpty() ? f.getName() : rel + "/" + f.getName();
            if (f.isDirectory()) walkRel(f, r, out, c);
            else out.put(r, f);
            if (out.size() > 200000) return;
        }
    }

    /** Klasör ya da dosya için ana ekran kısayolu. */
    private void pinShortcut(File f, String name, int icon) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null || !sm.isRequestPinShortcutSupported()) {
                toast("Ana ekran kısayolu desteklenmiyor");
                return;
            }
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.fromFile(f), this, ExplorerActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            android.content.pm.ShortcutInfo si = new android.content.pm.ShortcutInfo.Builder(this,
                    "p:" + f.getAbsolutePath().hashCode())
                    .setShortLabel(name.length() > 20 ? name.substring(0, 20) : name)
                    .setLongLabel(name)
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, icon))
                    .setIntent(i)
                    .build();
            sm.requestPinShortcut(si, null);
        } catch (RuntimeException e) {
            toast("Kısayol eklenemedi: " + e.getMessage());
        }
    }

    /** Simgeli işlem penceresi (basılı tutma menüsü ve USB araçları). */
    private void showIconMenu(String headTitle, final List<Object[]> items) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(SURF);
        TextView head = label(headTitle, 18, TEXT);
        head.setSingleLine(true);
        head.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        head.setPadding(dp(18), dp(14), dp(18), dp(14));
        head.setBackgroundColor(TOP);
        col.addView(head);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final boolean sheet = prefs.getBoolean("sheetMenu", false);
        final AlertDialog dlg = new L.Builder(this).setView(col).create();
        if (sheet) {
            head.setBackgroundColor(Color.TRANSPARENT);
            head.setPadding(dp(20), dp(4), dp(20), dp(10));
            View handle = new View(this);
            handle.setBackground(round(Theme.OUTLINE, 0, 0, dp(2)));
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(36), dp(4));
            hl.gravity = Gravity.CENTER_HORIZONTAL;
            hl.topMargin = dp(10);
            hl.bottomMargin = dp(8);
            col.addView(handle, 0, hl);
            col.setBackground(null);
            // başlıktan aşağı çekince kapanır
            View.OnTouchListener drag = new View.OnTouchListener() {
                float y0;

                @Override
                public boolean onTouch(View v, android.view.MotionEvent ev) {
                    switch (ev.getActionMasked()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            y0 = ev.getRawY();
                            return true;
                        case android.view.MotionEvent.ACTION_MOVE:
                            col.setTranslationY(Math.max(0, ev.getRawY() - y0));
                            return true;
                        case android.view.MotionEvent.ACTION_UP:
                        case android.view.MotionEvent.ACTION_CANCEL:
                            if (col.getTranslationY() > dp(80)) dlg.dismiss();
                            else col.animate().translationY(0).setDuration(Motion.d(180))
                                    .setInterpolator(Motion.EMPH_DECEL).start();
                            return true;
                    }
                    return false;
                }
            };
            head.setOnTouchListener(drag);
            col.getChildAt(0).setOnTouchListener(drag);
        }
        for (final Object[] it : items) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(18), dp(8), dp(16), dp(8));
            row.setMinimumHeight(dp(58));
            row.setBackgroundResource(themeRes(android.R.attr.selectableItemBackground));
            ImageView ic = iconView((Integer) it[0], sheet ? 24 : 32);
            row.addView(ic);
            if (sheet) {
                row.setPadding(dp(20), dp(6), dp(16), dp(6));
                row.setMinimumHeight(dp(48));
            }
            TextView tv = label((String) it[1], sheet ? 15.5f : 17.5f, TEXT);
            tv.setPadding(dp(sheet ? 16 : 20), 0, 0, 0);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.setOnClickListener(x -> {
                dlg.dismiss();
                ((Runnable) it[2]).run();
            });
            list.addView(row);
        }
        if (sheet && dlg.getWindow() != null) {
            android.view.Window w = dlg.getWindow();
            w.setWindowAnimations(R.style.GmSheetAnim);
            dlg.show();
            GradientDrawable g = new GradientDrawable();
            g.setColor(SURF);
            float r = dp(24);
            g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            w.setBackgroundDrawable(g);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.32f);
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int want = dp(80) + items.size() * dp(48);
            int h = Math.min(want, (int) (dm.heightPixels * 0.7f));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, h);
            w.getDecorView().setPadding(0, 0, 0, 0);
            return;
        }
        head.setBackgroundColor(Theme.mix(SURF, 0xFFFFFFFF, 0.9f));
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(round(SURF, Theme.OUTLINE, dp(1), dp(6)));
            // X-plore gibi: üstten başlar, listenin üstünü örter
            dlg.getWindow().setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            android.view.WindowManager.LayoutParams wl = dlg.getWindow().getAttributes();
            wl.y = dp(36);
            dlg.getWindow().setAttributes(wl);
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int w = Math.min(dp(340), (int) (dm.widthPixels * 0.78f));
            int want = dp(56) + items.size() * dp(58);
            int h = Math.min(want, (int) (dm.heightPixels * 0.88f));
            dlg.getWindow().setLayout(w, h);
        }
    }

    /** Öğeyi diğer panelde, klasörü açılmış olarak gösterir. */
    private void showInOther(TNode n) {
        File f = n.node == null ? null : n.node.fs.localFile(n.node);
        if (f == null) {
            toast("Yalnız telefondaki dosyalar için");
            return;
        }
        Pane o = other();
        startReveal(o, n.node.dir ? f.getAbsolutePath() : f.getParent());
        setActive(o.index);
    }

    private void duplicate(final VNode v) {
        runOp("Kopyası oluşturuluyor", (pr, c) -> {
            try (InputStream in = v.fs.open(v)) {
                v.fs.create(v.parent, v.name, in, v.size, pr, c);
            }
            return null;
        }, this::reloadAll);
    }

    private final List<VNode> clip = new ArrayList<>();
    private boolean clipCut;

    private void toClipboard(Pane p, TNode n, boolean cut) {
        clip.clear();
        if (p.selected.isEmpty() || !p.selected.contains(n)) {
            clip.add(n.node);
        } else {
            for (TNode s : p.selected) if (s.node != null) clip.add(s.node);
        }
        clipCut = cut;
        p.selected.clear();
        p.refresh();
        toast(clip.size() + " öğe panoya " + (cut ? "kesildi" : "kopyalandı")
                + ". Hedef klasöre uzun basıp \"Yapıştır\" seçin.");
    }

    /** Ayara göre doğrulamalı dosya işlemcisi. */
    private FileOps newOps(Fat32Formatter.Progress pr, DiskOps.Cancel c) {
        return new FileOps(pr, c, this::status).verify(prefs.getBoolean("verifyCopy", true));
    }

    /** Telefondaki dosyalarsa yarıda kalınca "Devam et" yapılabilsin diye yolları kaydeder. */
    private void journalResume(boolean move, List<VNode> items, VNode dest) {
        File t = dest.fs.localFile(dest);
        if (t == null) return;
        List<String> paths = new ArrayList<>();
        for (VNode v : items) {
            File f = v.fs.localFile(v);
            if (f == null) return;
            paths.add(f.getAbsolutePath());
        }
        OpJournal.resumeInfo(move ? "move" : "copy", paths, t.getAbsolutePath());
    }

    /** İşlemler: geçmiş, yarıda kalanlar, devam et. */
    private void showOps() {
        final List<OpJournal.Entry> l = OpJournal.all();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(4), dp(12), dp(4));
        final AlertDialog[] dlg = new AlertDialog[1];
        if (l.isEmpty()) col.addView(label("Henüz işlem yok.", 14, MUTED));
        java.text.DateFormat df = new java.text.SimpleDateFormat("d MMM HH:mm", Locale.getDefault());
        for (final OpJournal.Entry e : l) {
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setPadding(dp(12), dp(10), dp(12), dp(10));
            boolean broken = OpJournal.BROKEN.equals(e.status);
            it.setBackground(round(Theme.ROW, broken ? Theme.ACCENT : 0, broken ? dp(1) : 0, dp(6)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            String mark, st;
            int color;
            switch (e.status) {
                case OpJournal.OK: mark = "✓"; st = L.t("Başarılı"); color = 0xFF43A047; break;
                case OpJournal.FAIL: mark = "✗"; st = L.t("Başarısız"); color = 0xFFE53935; break;
                case OpJournal.CANCEL: mark = "■"; st = L.t("İptal edildi"); color = MUTED; break;
                case OpJournal.BROKEN: mark = "⏸"; st = L.t("Yarıda kaldı"); color = Theme.ACCENT; break;
                default: mark = "…"; st = L.t("Sürüyor"); color = Theme.ACCENT; break;
            }
            TextView t = label(mark + "  " + st + ": " + L.t(e.title), 15, color);
            it.addView(t);
            StringBuilder sb = new StringBuilder(df.format(new java.util.Date(e.started)));
            if (e.ended > e.started) sb.append(" • ").append(dur(e.ended - e.started));
            if (e.totalFiles > 0) sb.append(" • ").append(Math.max(0, e.doneFiles)).append("/").append(e.totalFiles)
                    .append(" ").append(L.t("dosya"));
            if (e.target != null) sb.append("\n→ ").append(e.target);
            if (!e.msg.isEmpty()) sb.append("\n").append(L.t(e.msg));
            if (!e.note.isEmpty()) sb.append("\n").append(L.t(e.note));
            if (broken || OpJournal.FAIL.equals(e.status)) {
                sb.append("\n").append(L.t(e.kind != null && e.kind.equals("move")
                        ? "Asıllar yalnız kopyası doğrulandıktan sonra silinir; silinmeyenler yerinde."
                        : "Yarım kalan dosyalar \".gm-yarim\" ekiyle ayrı durur, asıl sanılmaz."));
            }
            it.addView(label(sb.toString(), 12.5f, MUTED));
            LinearLayout btns = new LinearLayout(this);
            if (e.resumable()) {
                TextView go = label("Devam et", 14, 0xFFFFFFFF);
                go.setPadding(dp(14), dp(6), dp(14), dp(6));
                go.setBackground(round(Theme.ACCENT, 0, 0, dp(14)));
                go.setOnClickListener(v -> {
                    if (dlg[0] != null) dlg[0].dismiss();
                    resumeOp(e);
                });
                btns.addView(go);
            }
            if (e.target != null && (broken || OpJournal.FAIL.equals(e.status) || OpJournal.CANCEL.equals(e.status))) {
                TextView rm = label("Yarımı sil", 14, TEXT);
                rm.setPadding(dp(14), dp(6), dp(14), dp(6));
                rm.setBackground(round(Theme.SURF, Theme.OUTLINE, dp(1), dp(14)));
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                bp.leftMargin = dp(8);
                rm.setOnClickListener(v -> {
                    int n = deleteParts(new File(e.target), 0);
                    toast(n + " " + L.t("yarım dosya silindi"));
                });
                btns.addView(rm, bp);
            }
            if (btns.getChildCount() > 0) {
                btns.setPadding(0, dp(8), 0, 0);
                it.addView(btns);
            }
            col.addView(it, lp);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(col);
        dlg[0] = new L.Builder(this).setTitle("İşlemler").setView(sv)
                .setNegativeButton("Kapat", null)
                .setNeutralButton("Bitenleri temizle", (d, w) -> OpJournal.clearFinished())
                .show();
    }

    private static String dur(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + " sn";
        if (s < 3600) return (s / 60) + " dk " + (s % 60) + " sn";
        return (s / 3600) + " sa " + (s % 3600 / 60) + " dk";
    }

    /** Hedef klasördeki ".gm-yarim" (doğrulanmamış yarım) dosyaları siler. */
    private static int deleteParts(File dir, int depth) {
        int n = 0;
        File[] k = dir.listFiles();
        if (k == null || depth > 64) return 0;
        for (File f : k) {
            if (f.isDirectory()) n += deleteParts(f, depth + 1);
            else if (f.getName().endsWith(FileOps.PART) && f.delete()) n++;
        }
        return n;
    }

    /** Yarıda kalan kopyalama/taşımayı sürdürür: hedefte birebir aynısı olan dosyalar atlanır. */
    private void resumeOp(OpJournal.Entry e) {
        final boolean move = "move".equals(e.kind);
        final List<VNode> items = new ArrayList<>();
        for (String p : e.sources) {
            File f = new File(p);
            if (f.exists()) items.add(fsFor(f).node(f));
        }
        File t = new File(e.target);
        final VNode dest = fsFor(t).node(t);
        if (items.isEmpty()) {
            toast("Kaynak dosyalar bulunamadı");
            return;
        }
        OpJournal.remove(e.id);
        runOp(move ? "Taşınıyor (devam)" : "Kopyalanıyor (devam)", (pr, c) -> {
            deleteParts(t, 0);
            journalResume(move, items, dest);
            return newOps(pr, c).resume(true).copy(items, dest, move);
        }, this::reloadAll);
    }

    private void paste(final VNode dest) {
        if (clip.isEmpty()) return;
        for (VNode v : clip) {
            if (dest.inside(v)) {
                toast("Klasör kendi içine yapıştırılamaz");
                return;
            }
        }
        final List<VNode> items = new ArrayList<>(clip);
        final boolean cut = clipCut;
        runOp(cut ? "Taşınıyor" : "Kopyalanıyor",
                (pr, c) -> {
                    journalResume(cut, items, dest);
                    return newOps(pr, c).copy(items, dest, cut);
                },
                () -> {
                    if (cut) clip.clear();
                    reloadAll();
                });
    }

    private void toggle(Pane p, TNode n) {
        if (!n.expandable()) return;
        if (n.expanded) {
            n.expanded = false;
            if (n.key != null && n.key.startsWith("kasa:") && openVaults.containsKey(n.key.substring(5))) {
                // Kasa kapatılınca kilitlenir: bir dahaki açışta parola yine sorulur
                lockVault(n.key.substring(5));
                return;
            }
            p.refresh();
        } else {
            // Aynı seviyedeki başka açık klasörler kapansın
            List<TNode> sibs = n.parent != null ? n.parent.children : p.roots;
            for (TNode s : sibs) {
                if (s != n && s.expanded && (s.kind == K_DIR || (s.kind == K_VOLUME && n.parent != null))) {
                    s.expanded = false;
                }
            }
            n.scrollOnLoad = true;
            expand(p, n);
        }
    }

    /**
     * Açılan klasörün içi ekrana sığmıyorsa liste, içindekiler görünecek kadar kaydırılır;
     * klasör en fazla en üste kadar çıkar. İçi azsa hiç kaydırılmaz.
     */
    private void scrollToTop(Pane p, TNode n) {
        final int pos = p.visible.indexOf(n);
        if (pos < 0) return;
        View v = p.lm.findViewByPosition(pos);
        if (v == null) {
            p.lm.scrollToPositionWithOffset(pos, 0);
            return;
        }
        int rowH = Math.max(v.getHeight(), dp(40));
        int kids = 0;
        for (int i = pos + 1; i < p.visible.size(); i++) {
            if (p.visible.get(i).depth <= n.depth) break;
            kids++;
        }
        int top = v.getTop();
        int listH = p.list.getHeight();
        int need = top + rowH * (1 + kids) + dp(8) - listH;
        int by = Math.max(0, Math.min(need, top));
        if (by > 0) p.list.smoothScrollBy(0, by);
    }

    private TNode info(TNode parent, String text, String kind) {
        TNode t = new TNode();
        t.kind = K_INFO;
        t.parent = parent;
        t.depth = parent.depth + 1;
        t.title = text;
        t.group = kind;
        t.key = "info:" + kind;
        if ("empty".equals(kind)) t.icon = R.drawable.ic_meta_folder;
        else if ("error".equals(kind)) t.icon = R.drawable.ic_t_info;
        return t;
    }

    private interface Loader {
        List<TNode> load(TNode parent) throws IOException;
    }

    /** Düğümü açar ve içeriğini arka planda yükler. */
    private void expand(final Pane p, final TNode n) {
        n.expanded = true;
        final List<TNode> oldKids = n.children;
        final Loader loader = loaderFor(p, n);
        if (loader == null) {
            p.refresh();
            return;
        }
        final int token = ++n.loadToken;
        if (oldKids.isEmpty()) {
            n.children = new ArrayList<>();
            // Hızlı açılan klasörlerde "Yükleniyor…" satırı hiç görünmesin
            main.postDelayed(() -> {
                if (n.expanded && n.loadToken == token && n.children.isEmpty()) {
                    n.children = new ArrayList<>();
                    n.children.add(info(n, "Yükleniyor…", "loading"));
                    p.refresh();
                }
            }, 350);
        }
        p.refresh();
        io.execute(() -> {
            if (n.depth == 0 && n.node != null && n.node.fs instanceof CardFs && usb.checkMedia()) {
                main.post(this::onCardChanged);
                return;
            }
            List<TNode> kids;
            String error = null;
            try {
                kids = loader.load(n);
            } catch (IOException | RuntimeException e) {
                kids = new ArrayList<>();
                error = e.getMessage();
            }
            final List<TNode> fk = kids;
            final String fe = error;
            main.post(() -> {
                n.loadToken++;
                if (!n.expanded) return;
                // Açık alt klasörler açık kalsın
                Map<String, TNode> prev = new HashMap<>();
                for (TNode o : oldKids) if (o.key != null) prev.put(o.key, o);
                List<TNode> reopen = new ArrayList<>();
                for (TNode k : fk) {
                    TNode o = prev.get(k.key);
                    if (o == null) continue;
                    if (o.expanded && k.expandable()) {
                        k.expanded = true;
                        k.children = o.children;
                        for (TNode c : k.children) c.parent = k;
                        reopen.add(k);
                    }
                    if (p.current == o) p.current = k;
                    if (p.selected.remove(o)) p.selected.add(k);
                }
                if (fe != null) {
                    fk.clear();
                    fk.add(info(n, "Açılamadı: " + fe + " · " + L.t("tekrar denemek için dokunun"), "error"));
                } else if (fk.isEmpty()) {
                    boolean w = n.node != null && n.node.fs.writable();
                    fk.add(info(n, w ? "Klasör boş · yeni klasör için dokunun" : "(boş)", "empty"));
                }
                n.children = fk;
                p.refresh();
                if (n.scrollOnLoad && p.current == n && n.parent != null && revealTarget[p.index] == null) {
                    p.list.post(() -> scrollToTop(p, n));
                }
                n.scrollOnLoad = false;
                for (TNode k : reopen) expand(p, k);
                continueReveal(p, n);
            });
        });
    }

    private Loader loaderFor(final Pane p, final TNode n) {
        if (n.arcable && n.kind == K_FILE) {
            return parent -> {
                VNode r = inlineZipRoot(parent);
                return dirChildren(parent, r.fs.list(r));
            };
        }
        if (n.kind == K_VOLUME || n.kind == K_DIR) {
            return parent -> dirChildren(parent, parent.node.fs.list(parent.node));
        }
        if (n.key == null) return null;
        if (n.key.startsWith("cat:")) {
            final String type = n.key.substring(4);
            return parent -> catChildren(parent, type);
        }
        switch (n.key) {
            case "cats":
                return this::catGroups;
            case "fav":
                return this::favoriteChildren;
            case "recent":
                return this::recentChildren;
            case "trash":
                return this::trashChildren;
            case "apps":
                return this::appGroups;
            case "apps:user":
                return parent -> appChildren(parent, false);
            case "apps:sys":
                return parent -> appChildren(parent, true);
            case "ftp":
                return parent -> netChildren(parent, "ftp");
            case "lan":
                return parent -> netChildren(parent, "lan");
            case "web":
                return parent -> netChildren(parent, "web");
            case "wifi":
                return parent -> netChildren(parent, "wifi");
            case "vault":
                return this::vaultChildren;
            default:
                return null;   // geçici gruplar (arama, analiz) hazır gelir
        }
    }

    private List<TNode> favoriteChildren(TNode parent) {
        List<TNode> out = new ArrayList<>();
        for (String f : favorites()) {
            File file = new File(f);
            if (!file.isDirectory()) continue;
            TNode t = fileNode(parent, fsFor(file).node(file));
            t.path = f;
            t.key = "fav:" + f;
            out.add(t);
        }
        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM);
        for (File f : new File[]{dl, dcim}) {
            if (!f.isDirectory()) continue;
            TNode t = fileNode(parent, internal.node(f));
            t.icon = f == dl ? R.drawable.ic_download : R.drawable.ic_camera;
            t.key = "fav:" + f.getAbsolutePath();
            t.path = f.getAbsolutePath();
            out.add(t);
        }
        if (favorites().isEmpty()) {
            out.add(info(parent, "Bir klasöre dokunup ⭐ ile ekleyebilirsiniz", "hint"));
        }
        return out;
    }

    private LocalFs fsFor(File f) {
        for (LocalFs v : otherVolumes) {
            if (f.getAbsolutePath().startsWith(v.rootFile().getAbsolutePath())) return v;
        }
        if (f.getAbsolutePath().startsWith(internal.rootFile().getAbsolutePath())) return internal;
        // Depolama birimleri dışında (ör. uygulama önbelleği): dosyanın klasörünü kök al,
        // yoksa dosyanın kendisi "klasör" sanılıp açılamıyordu
        File base = f.isDirectory() ? f : f.getParentFile();
        if (base == null) base = f;
        return new LocalFs(base.getName(), base);
    }

    private static boolean isMedia(VNode v) {
        String e = v.ext();
        return IMAGES.contains(e) || VIDEO.contains(e) || AUDIO.contains(e);
    }

    private Comparator<VNode> comparator() {
        return comparator(null);
    }

    private Comparator<VNode> comparator(final Map<String, String> music) {
        final String sort = prefs.getString("sort", "name");
        final boolean desc = prefs.getBoolean("desc", false);
        final boolean foldersFirst = prefs.getBoolean("foldersFirst", true);
        final String media = prefs.getString("mediaSort", "def");
        final String dirSort = prefs.getString("dirSort", "name");
        return (a, b) -> {
            if (foldersFirst && a.dir != b.dir) return a.dir ? -1 : 1;
            if (a.dir && b.dir && !"name".equals(dirSort)) {
                int r = Long.compare(a.modified, b.modified);
                if (r == 0) r = natural(a.name, b.name);
                return "new".equals(dirSort) ? -r : r;
            }
            if (!a.dir && !b.dir && !"def".equals(media) && isMedia(a) && isMedia(b)) {
                int r = Long.compare(a.modified, b.modified);
                if (r == 0) r = natural(a.name, b.name);
                return "new".equals(media) ? -r : r;
            }
            if (music != null && !a.dir && !b.dir) {
                String ka = music.get(a.path), kb = music.get(b.path);
                if (ka != null && kb != null) {
                    int r = natural(ka, kb);
                    if (r != 0) return desc ? -r : r;
                }
            }
            int r;
            switch (sort) {
                case "size":
                    r = Long.compare(a.size, b.size);
                    break;
                case "date":
                    r = Long.compare(a.modified, b.modified);
                    break;
                case "type":
                    r = a.ext().compareTo(b.ext());
                    if (r == 0) r = natural(a.name, b.name);
                    break;
                default:
                    r = natural(a.name, b.name);
            }
            if (r == 0 && !"name".equals(sort)) r = natural(a.name, b.name);
            return desc ? -r : r;
        };
    }

    /** Müzik dosyaları için sanatçı / albüm / parça no / başlık anahtarı (MediaStore'dan). */
    private Map<String, String> musicKeys(List<VNode> list) {
        if (!prefs.getBoolean("musicMeta", false)) return null;
        String dir = null;
        for (VNode v : list) {
            if (v.dir || !AUDIO.contains(v.ext())) continue;
            File f = v.fs.localFile(v);
            if (f != null && f.getParentFile() != null) {
                dir = f.getParentFile().getAbsolutePath();
                break;
            }
        }
        if (dir == null) return null;
        Map<String, String> byFile = new HashMap<>();
        try (Cursor cur = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{"_data", MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                        MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.TITLE},
                "_data LIKE ?", new String[]{dir + "/%"}, null)) {
            if (cur != null) while (cur.moveToNext()) {
                String path = cur.getString(0);
                if (path == null) continue;
                String ar = cur.getString(1), al = cur.getString(2), ti = cur.getString(4);
                int tr = cur.getInt(3);
                byFile.put(path, (ar == null ? "~" : ar) + "\u0001" + (al == null ? "~" : al) + "\u0001"
                        + String.format(Locale.ROOT, "%05d", tr) + "\u0001" + (ti == null ? "" : ti));
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        Map<String, String> out = new HashMap<>();
        for (VNode v : list) {
            if (v.dir) continue;
            File f = v.fs.localFile(v);
            if (f == null) continue;
            String k = byFile.get(f.getAbsolutePath());
            if (k != null) out.put(v.path, k);
        }
        return out.isEmpty() ? null : out;
    }

    private List<TNode> dirChildren(TNode parent, List<VNode> list) {
        boolean hidden = prefs.getBoolean("hidden", false);
        List<VNode> sorted = new ArrayList<>();
        int dirs = 0;
        int files = 0;
        for (VNode k : list) {
            if (!hidden && k.hidden()) continue;
            sorted.add(k);
            if (k.dir) dirs++; else files++;
        }
        Collections.sort(sorted, comparator(musicKeys(sorted)));
        parent.dirs = dirs;
        parent.files = files;
        List<TNode> out = new ArrayList<>();
        for (VNode k : sorted) out.add(fileNode(parent, k));
        return out;
    }

    // ---------------------------------------------------------------- yukarı / yenile

    private boolean goUp(Pane p) {
        TNode c = p.current;
        if (c == null) return false;
        if (c.expanded && c.expandable()) {
            c.expanded = false;
            p.refresh();
            return true;
        }
        if (c.parent != null) {
            p.current = c.parent;
            p.current.expanded = false;
            p.refresh();
            int pos = p.visible.indexOf(p.current);
            if (pos >= 0) p.scrollTo(pos - 2);
            return true;
        }
        return false;
    }

    /** Açık klasörlerin içeriğini yeniden okur. */
    private void reloadPane(Pane p) {
        List<TNode> r = buildRoots(p);
        p.roots.clear();
        p.roots.addAll(r);
        p.refresh();
        for (TNode n : p.roots) {
            if (n.expanded && !n.temp && loaderFor(p, n) != null) expand(p, n);
        }
    }

    private void reloadAll() {
        reloadPane(panes[0]);
        reloadPane(panes[1]);
    }

    // ---------------------------------------------------------------- hedefler

    /** Seçili öğeler; seçim yoksa üzerinde durulan dosya/klasör. */
    private List<VNode> targets(Pane p) {
        List<VNode> out = new ArrayList<>();
        for (TNode n : p.selected) if (n.node != null) out.add(n.node);
        if (out.isEmpty() && p.current != null && p.current.fileish()) out.add(p.current.node);
        return out;
    }

    /** İşlem yapılacak klasör: üzerinde durulan klasör ya da dosyanın klasörü. */
    private static VNode dirOf(TNode n) {
        if (n == null || n.node == null) return null;
        if (n.kind == K_FILE) return n.node.parent;
        return n.node.dir ? n.node : null;
    }

    private List<VNode> needTargets() {
        List<VNode> t = targets(panes[active]);
        if (t.isEmpty()) toast("Önce bir öğeye dokunun ya da uzun basıp seçin");
        return t;
    }

    // ---------------------------------------------------------------- dosya açma

    private void openFile(final TNode t) {
        final Pane p = panes[active];
        final VNode f = t.node;
        if (deliverPick(f)) return;
        String e = f.ext();
        File local = f.fs.localFile(f);
        if (e.equals("epub") || e.equals("html") || e.equals("htm") || e.equals("xhtml")
                || e.equals("md") || e.equals("markdown")) {
            withLocal(f, file -> startActivity(new Intent(this, WebViewerActivity.class)
                    .putExtra("path", file.getAbsolutePath())));
            return;
        }
        if (e.equals("cbz") && local != null) {
            openComic(local);
            return;
        }
        if (e.equals("zip") && local != null && Zip4jFs.isEncrypted(local)) {
            // Parolalı ZIP: kasa olarak açılır
            unlockVault(local, null);
            return;
        }
        if ((e.equals("zip") || e.equals("jar")) && local != null) {
            try {
                final ZipFs z = new ZipFs(local);
                final TNode g = special("zip:" + local.getAbsolutePath(), K_VOLUME,
                        R.drawable.ic_file_archive, z.title(), "ZIP içi • uzun bas: kapat");
                g.node = z.root();
                g.temp = true;
                g.onLong = () -> {
                    z.close();
                    for (Pane q : panes) {
                        q.roots.remove(g);
                        q.refresh();
                    }
                };
                addTempGroup(p, g);
                expand(p, g);
            } catch (IOException | RuntimeException ex) {
                // Java'nın ZIP okuyucusu açamadı (eski şifreleme, bozuk başlık…): 7-Zip motoru dener
                browseArchive(f, null);
            }
            return;
        }
        if (ARCHIVES.contains(e) && !e.equals("zip") && !e.equals("jar") && SevenFs.handles(e)) {
            browseArchive(f, null);
            return;
        }
        if (e.equals("apk")) {
            withLocal(f, this::showApkInfo);
            return;
        }
        if (e.equals("apks") || e.equals("xapk") || e.equals("apkm")) {
            withLocal(f, this::askInstallSplit);
            return;
        }
        if ((VIDEO.contains(e) || AUDIO.contains(e)) && local == null && f.fs instanceof WifiFs) {
            // Diğer telefondaki video/müzik: indirmeden, parça parça oynat
            boolean audio = AUDIO.contains(e);
            Set<String> kind = audio ? AUDIO : VIDEO;
            ArrayList<String> urls = new ArrayList<>();
            int index = 0;
            if (t.parent != null) {
                for (TNode s2 : t.parent.children) {
                    if (s2.kind != K_FILE || s2.node == null || !kind.contains(s2.node.ext())) continue;
                    if (s2 == t) index = urls.size();
                    urls.add(((WifiFs) f.fs).streamUrl(s2.node));
                }
            }
            if (urls.isEmpty()) urls.add(((WifiFs) f.fs).streamUrl(f));
            startActivity(new Intent(this, audio ? MusicActivity.class : VideoActivity.class)
                    .putStringArrayListExtra("paths", urls).putExtra("index", index));
            overridePendingTransition(R.anim.gm_screen_in, R.anim.gm_screen_out);
            return;
        }
        if (VIDEO.contains(e) && local == null && f.fs instanceof Zip4jFs && !seekableInVault(f)
                && !slowVaultOk.contains(f.fs)) {
            String vp = ((Zip4jFs) f.fs).zipFile().getAbsolutePath();
            new L.Builder(this).setTitle(f.name)
                    .setMessage("Bu video kasaya eski yöntemle (sıkıştırılarak) konmuş. Açmak için önce tamamı çözülmeli; büyük videoda uzun sürer.\n\n\"Videoları hızlandır\" kasayı bir kez yeniden yazar, sonra tüm videolar anında açılır.")
                    .setNegativeButton("Bu seferlik çıkarıp aç", (d, w) -> {
                        slowVaultOk.add(f.fs);
                        openFile(t);
                    })
                    .setPositiveButton("Videoları hızlandır", (d, w) -> speedUpVault(vp)).show();
            return;
        }
        if (VIDEO.contains(e) && local == null && f.fs instanceof Zip4jFs && seekableInVault(f)) {
            // Kasadaki video: tamamını çıkarmadan, parça parça çözerek oynat
            ArrayList<String> urls = new ArrayList<>();
            int index = 0;
            try {
                if (t.parent != null) {
                    for (TNode s2 : t.parent.children) {
                        if (s2.kind != K_FILE || s2.node == null || !VIDEO.contains(s2.node.ext())) continue;
                        if (s2 != t && !seekableInVault(s2.node)) continue;
                        if (s2 == t) index = urls.size();
                        urls.add(VaultStream.url(s2.node));
                    }
                }
                if (urls.isEmpty()) urls.add(VaultStream.url(f));
                startActivity(new Intent(this, VideoActivity.class)
                        .putStringArrayListExtra("paths", urls).putExtra("index", index));
                overridePendingTransition(R.anim.gm_screen_in, R.anim.gm_screen_out);
                return;
            } catch (IOException ex) {
                // olmazsa eski yol: önce çıkar
            }
        }
        if ((AUDIO.contains(e) || VIDEO.contains(e)) && local != null) {
            boolean audio = AUDIO.contains(e);
            Set<String> kind = audio ? AUDIO : VIDEO;
            ArrayList<String> paths = new ArrayList<>();
            int index = 0;
            if (t.parent != null) {
                for (TNode s : t.parent.children) {
                    if (s.kind != K_FILE || s.node == null || !kind.contains(s.node.ext())) continue;
                    File sf = s.node.fs.localFile(s.node);
                    if (sf == null) continue;
                    if (s == t) index = paths.size();
                    paths.add(sf.getAbsolutePath());
                }
            }
            if (paths.isEmpty()) paths.add(local.getAbsolutePath());
            startActivity(new Intent(this, audio ? MusicActivity.class : VideoActivity.class)
                    .putStringArrayListExtra("paths", paths).putExtra("index", index));
            overridePendingTransition(R.anim.gm_screen_in, R.anim.gm_screen_out);
            return;
        }
        if (ARCHIVES.contains(e) && !e.equals("zip") && !e.equals("jar")) {
            new L.Builder(this)
                    .setTitle(f.name)
                    .setItems(new String[]{"Diğer paneldeki klasöre çıkar", "Bu klasöre çıkar",
                            "Başka uygulamayla aç"}, (d, w) -> {
                        if (w == 2) withLocal(f, file -> openExternal(file, null));
                        else extract(f, w == 0 ? dirOf(other().current) : f.parent);
                    }).show();
            return;
        }
        if (IMAGES.contains(e)) {
            if (local != null && t.parent != null) {
                ArrayList<String> paths = new ArrayList<>();
                int index = 0;
                for (TNode s : t.parent.children) {
                    if (s.kind == K_FILE && s.node != null && IMAGES.contains(s.node.ext())) {
                        File sf = s.node.fs.localFile(s.node);
                        if (sf == null) continue;
                        if (s == t) index = paths.size();
                        paths.add(sf.getAbsolutePath());
                    }
                }
                startActivityForResult(new Intent(this, ImageViewerActivity.class)
                        .putStringArrayListExtra("paths", paths).putExtra("index", index), RC_VIEWER);
                overridePendingTransition(R.anim.gm_screen_in, R.anim.gm_screen_out);
            } else {
                withLocal(f, file -> {
                    ArrayList<String> one = new ArrayList<>();
                    one.add(file.getAbsolutePath());
                    startActivity(new Intent(this, ImageViewerActivity.class)
                            .putStringArrayListExtra("paths", one));
                });
            }
            return;
        }
        if (TEXTS.contains(e)) {
            openText(f);
            return;
        }
        if (e.equals("pdf") && Build.VERSION.SDK_INT >= 21) {
            withLocal(f, file -> startActivity(new Intent(this, PdfActivity.class)
                    .putExtra("path", file.getAbsolutePath())));
            return;
        }
        if (e.equals("db") || e.equals("sqlite") || e.equals("sqlite3")) {
            withLocal(f, file -> startActivity(new Intent(this, SqliteActivity.class)
                    .putExtra("path", file.getAbsolutePath())));
            return;
        }
        withLocal(f, file -> openExternal(file, null));
    }

    /** Çizgi roman (CBZ): resimleri önbelleğe çıkarıp resim görüntüleyicide sayfa sayfa açar. */
    private void openComic(final File cbz) {
        final ArrayList<String> pages = new ArrayList<>();
        runOp("Çizgi roman açılıyor", (pr, c) -> {
            File dir = new File(getCacheDir(), "comic");
            File[] old = dir.listFiles();
            if (old != null) for (File o : old) o.delete();
            dir.mkdirs();
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(cbz)) {
                List<java.util.zip.ZipEntry> es = new ArrayList<>();
                java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
                while (en.hasMoreElements()) {
                    java.util.zip.ZipEntry ze = en.nextElement();
                    String n = ze.getName().toLowerCase(Locale.ROOT);
                    int dot = n.lastIndexOf('.');
                    if (!ze.isDirectory() && dot > 0 && IMAGES.contains(n.substring(dot + 1))) es.add(ze);
                }
                es.sort((x, y) -> natural(x.getName(), y.getName()));
                int i = 0;
                for (java.util.zip.ZipEntry ze : es) {
                    if (c.isCancelled()) throw new DiskOps.CancelledException();
                    String n = ze.getName();
                    File out = new File(dir, String.format(Locale.ROOT, "%05d", i++) + n.substring(n.lastIndexOf('.')));
                    try (InputStream in = z.getInputStream(ze); java.io.OutputStream os = new java.io.FileOutputStream(out)) {
                        byte[] b = new byte[65536];
                        int r;
                        while ((r = in.read(b)) > 0) os.write(b, 0, r);
                    }
                    pages.add(out.getAbsolutePath());
                    pr.onProgress(i, es.size());
                }
            }
            return pages.isEmpty() ? "Resim bulunamadı" : null;
        }, () -> {
            if (pages.isEmpty()) return;
            startActivity(new Intent(this, ImageViewerActivity.class).putStringArrayListExtra("paths", pages));
        });
    }

    /** Sayılara duyarlı sıralama (sayfa2 < sayfa10). */
    private static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int si = i, sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                String na = a.substring(si, i).replaceFirst("^0+(?=.)", ""), nb = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (na.length() != nb.length()) return na.length() - nb.length();
                int c = na.compareTo(nb);
                if (c != 0) return c;
            } else {
                int c = Character.compare(Character.toLowerCase(x), Character.toLowerCase(y));
                if (c != 0) return c;
                i++;
                j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    private void openText(VNode f) {
        final File local = f.fs.localFile(f);
        withLocal(f, file -> startActivity(new Intent(this, TextEditorActivity.class)
                .putExtra("path", file.getAbsolutePath())
                .putExtra("readOnly", local == null)
                .putExtra("title", f.name)));
    }

    private interface FileAction {
        void run(File f);
    }

    private void withLocal(final VNode f, final FileAction action) {
        File local = f.fs.localFile(f);
        if (local != null) {
            action.run(local);
            return;
        }
        final File[] out = new File[1];
        runOp("Dosya hazırlanıyor: " + f.name, (pr, c) -> {
            out[0] = new FileOps(pr, c, null).toCache(f, getCacheDir());
            return null;
        }, () -> {
            if (out[0] != null) action.run(out[0]);
        });
    }

    private Uri uriFor(File f) {
        return FileProvider.getUriForFile(this, getPackageName() + ".files", f);
    }

    private static String mime(String name) {
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                    name.substring(dot + 1).toLowerCase(Locale.ROOT));
            if (m != null) return m;
        }
        return "*/*";
    }

    private static final String ACTION_INSTALL_STATUS = "uz.fastbest.kartformat.INSTALL_STATUS";
    private android.content.BroadcastReceiver installReceiver;

    /** Bölünmüş APK paketi (.apks / .xapk / .apkm) kurulumu. */
    private void askInstallSplit(final File pkg) {
        final List<String> names = new ArrayList<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(pkg)) {
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry ze = en.nextElement();
                if (!ze.isDirectory() && ze.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) names.add(ze.getName());
            }
        } catch (IOException ex) {
            toast("Paket okunamadı: " + ex.getMessage());
            return;
        }
        if (names.isEmpty()) {
            toast("Pakette APK bulunamadı");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String n : names) sb.append("• ").append(n).append('\n');
        new L.Builder(this).setTitle(pkg.getName())
                .setMessage(names.size() + " " + L.t("parça birlikte kurulacak:") + "\n\n" + sb)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Kur", (d, w) -> installSplit(pkg, names)).show();
    }

    private void installSplit(final File pkg, final List<String> names) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            toast("Önce bu uygulamaya 'bilinmeyen uygulamaları yükleme' izni verin");
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException ignored) {
            }
            return;
        }
        if (installReceiver == null) {
            installReceiver = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    int st = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -999);
                    if (st == android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (confirm != null) {
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try {
                                startActivity(confirm);
                            } catch (RuntimeException ignored) {
                            }
                        }
                    } else if (st == android.content.pm.PackageInstaller.STATUS_SUCCESS) {
                        snack(L.t("Uygulama kuruldu"), null, null);
                    } else {
                        String m = i.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE);
                        snack(L.t("Kurulamadı") + (m != null ? ": " + m : ""), null, null);
                    }
                }
            };
            IntentFilter flt = new IntentFilter(ACTION_INSTALL_STATUS);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(installReceiver, flt, Context.RECEIVER_EXPORTED);
            else registerReceiver(installReceiver, flt);
        }
        runOp("Kuruluma hazırlanıyor", (pr, c) -> {
            android.content.pm.PackageInstaller pi = getPackageManager().getPackageInstaller();
            android.content.pm.PackageInstaller.SessionParams sp = new android.content.pm.PackageInstaller.SessionParams(
                    android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            int id = pi.createSession(sp);
            try (android.content.pm.PackageInstaller.Session session = pi.openSession(id);
                 java.util.zip.ZipFile z = new java.util.zip.ZipFile(pkg)) {
                long total = 0, done = 0;
                for (String n : names) total += Math.max(0, z.getEntry(n).getSize());
                byte[] buf = new byte[1 << 16];
                for (String n : names) {
                    java.util.zip.ZipEntry ze = z.getEntry(n);
                    try (InputStream in = z.getInputStream(ze);
                         java.io.OutputStream os = session.openWrite(new File(n).getName(), 0, ze.getSize())) {
                        int r;
                        while ((r = in.read(buf)) > 0) {
                            if (c.isCancelled()) {
                                session.abandon();
                                throw new DiskOps.CancelledException();
                            }
                            os.write(buf, 0, r);
                            done += r;
                            pr.onProgress(done, total);
                        }
                        session.fsync(os);
                    }
                }
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                Intent cb = new Intent(ACTION_INSTALL_STATUS).setPackage(getPackageName());
                session.commit(PendingIntent.getBroadcast(this, id, cb, fl).getIntentSender());
            }
            return null;
        }, null);
    }

    /** APK ayrıntıları: ad, sürüm, paket, izinler, imza; Kur / İçine bak / Paylaş. */
    @SuppressWarnings("deprecation")
    private void showApkInfo(final File apk) {
        android.content.pm.PackageManager pm = getPackageManager();
        android.content.pm.PackageInfo pi = null;
        try {
            pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                    android.content.pm.PackageManager.GET_PERMISSIONS | android.content.pm.PackageManager.GET_SIGNATURES);
        } catch (RuntimeException ignored) {
        }
        if (pi == null || pi.applicationInfo == null) {
            new L.Builder(this).setTitle(apk.getName()).setMessage("APK okunamadı (bozuk ya da bölünmüş APK olabilir).")
                    .setPositiveButton("Yine de kur", (d, w) -> openExternal(apk, null))
                    .setNegativeButton("Kapat", null).show();
            return;
        }
        pi.applicationInfo.sourceDir = apk.getAbsolutePath();
        pi.applicationInfo.publicSourceDir = apk.getAbsolutePath();
        CharSequence label = pi.applicationInfo.loadLabel(pm);
        Drawable icon = pi.applicationInfo.loadIcon(pm);
        long vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        String installed = null;
        long instCode = -1;
        try {
            android.content.pm.PackageInfo ip = pm.getPackageInfo(pi.packageName, 0);
            installed = ip.versionName;
            instCode = Build.VERSION.SDK_INT >= 28 ? ip.getLongVersionCode() : ip.versionCode;
        } catch (Exception ignored) {
        }
        StringBuilder sb = new StringBuilder();
        sb.append(L.t("Paket")).append(": ").append(pi.packageName).append('\n');
        sb.append(L.t("Sürüm")).append(": ").append(pi.versionName).append(" (").append(vc).append(")\n");
        if (installed != null) {
            String rel = instCode == vc ? L.t("aynı sürüm yüklü") : instCode < vc ? L.t("güncelleme") : L.t("eski sürüm");
            sb.append(L.t("Yüklü")).append(": ").append(installed).append(" (").append(instCode).append(") — ").append(rel).append('\n');
        } else {
            sb.append(L.t("Yüklü")).append(": ").append(L.t("hayır")).append('\n');
        }
        if (Build.VERSION.SDK_INT >= 24) sb.append("Android: ").append(pi.applicationInfo.minSdkVersion).append(" – ");
        else sb.append("Android: ");
        sb.append(pi.applicationInfo.targetSdkVersion).append(" (min – hedef)\n");
        sb.append(L.t("Boyut")).append(": ").append(DiskOps.sizeText(apk.length())).append('\n');
        if (pi.signatures != null && pi.signatures.length > 0) {
            try {
                byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(pi.signatures[0].toByteArray());
                StringBuilder hx = new StringBuilder();
                for (int i = 0; i < 8; i++) hx.append(String.format(Locale.ROOT, "%02X", h[i])).append(i < 7 ? ":" : "…");
                sb.append(L.t("İmza")).append(" (SHA-256): ").append(hx).append('\n');
            } catch (Exception ignored) {
            }
        }
        final String[] perms = pi.requestedPermissions == null ? new String[0] : pi.requestedPermissions;
        sb.append(L.t("İzinler")).append(": ").append(perms.length);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(18), dp(22), 0);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        head.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView name = label(String.valueOf(label), 19, TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(dp(14), 0, 0, 0);
        head.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        box.addView(head);
        TextView body = label(sb.toString(), 13.5f, MUTED);
        body.setPadding(0, dp(14), 0, dp(6));
        body.setTextIsSelectable(true);
        box.addView(body);
        if (perms.length > 0) {
            TextView pl = label(L.t("İzinleri göster"), 14, ORANGE);
            pl.setPadding(0, dp(8), 0, dp(8));
            pl.setOnClickListener(v -> {
                StringBuilder ps = new StringBuilder();
                for (String pp : perms) ps.append("• ").append(pp.replace("android.permission.", "")).append('\n');
                new L.Builder(this).setTitle(L.t("İzinler") + " (" + perms.length + ")")
                        .setMessage(ps.toString()).setPositiveButton("Tamam", null).show();
            });
            box.addView(pl);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new L.Builder(this).setView(sv)
                .setPositiveButton(installed != null && instCode < vc ? "Güncelle" : "Kur", (d, w) -> openExternal(apk, null))
                .setNeutralButton("İçine bak", (d, w) -> {
                    try {
                        final ZipFs z = new ZipFs(apk);
                        final TNode g = special("zip:" + apk.getAbsolutePath(), K_VOLUME,
                                R.drawable.ic_file_apk, z.title(), "APK içi • uzun bas: kapat");
                        g.node = z.root();
                        g.temp = true;
                        g.onLong = () -> {
                            z.close();
                            for (Pane q : panes) {
                                q.roots.remove(g);
                                q.refresh();
                            }
                        };
                        addTempGroup(panes[active], g);
                        expand(panes[active], g);
                    } catch (IOException | RuntimeException ex) {
                        toast("Açılamadı: " + ex.getMessage());
                    }
                })
                .setNegativeButton("Kapat", null).show();
    }

    private void openExternal(File f, String forcedMime) {
        try {
            Uri uri = uriFor(f);
            String type = forcedMime != null ? forcedMime : mime(f.getName());
            if (f.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
                type = "application/vnd.android.package-archive";
            }
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, f.getName()));
        } catch (RuntimeException e) {
            toast("Bu dosyayı açacak uygulama yok");
        }
    }

    private void openWithSelected() {
        final List<VNode> sel = targets(panes[active]);
        if (sel.size() != 1 || sel.get(0).dir) {
            toast("Bir dosyaya dokunun");
            return;
        }
        final VNode f = sel.get(0);
        new L.Builder(this)
                .setTitle(f.name)
                .setItems(new String[]{"Başka uygulamayla aç", "Metin olarak", "Hex görüntüleyici",
                        "Resim olarak", "Video olarak", "Ses olarak"}, (d, w) -> {
                    switch (w) {
                        case 0:
                            withLocal(f, file -> openExternal(file, null));
                            break;
                        case 1:
                            openText(f);
                            break;
                        case 2:
                            withLocal(f, file -> startActivity(new Intent(this, HexViewerActivity.class)
                                    .putExtra("path", file.getAbsolutePath())));
                            break;
                        case 3:
                            withLocal(f, file -> openExternal(file, "image/*"));
                            break;
                        case 4:
                            withLocal(f, file -> openExternal(file, "video/*"));
                            break;
                        default:
                            withLocal(f, file -> openExternal(file, "audio/*"));
                    }
                }).show();
    }

    private void clearOpenCache() {
        File d = new File(getCacheDir(), "acilan");
        File[] fs = d.listFiles();
        if (fs != null) {
            for (File f : fs) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    // ---------------------------------------------------------------- işlem çalıştırıcı

    interface Job {
        String run(Fat32Formatter.Progress p, DiskOps.Cancel c) throws IOException;
    }

    private void runOp(final String title, final Job job, final Runnable after) {
        if (busy) {
            toast("Bir işlem sürüyor");
            return;
        }
        busy = true;
        cancelled.set(false);
        statusBar.setVisibility(View.VISIBLE);
        statusProgress.setIndeterminate(true);
        statusText.setText(L.t(title + "…"));
        statusCancel.setEnabled(true);
        statusCancel.setText(L.t("İptal"));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        OpService.begin(this, title);
        statusPct.setText("");
        final boolean journal = journaled(title);
        if (journal) OpJournal.begin(title);
        final long startedAt = SystemClock.elapsedRealtime();
        final Fat32Formatter.Progress progress = new Fat32Formatter.Progress() {
            private long last;

            @Override
            public void onProgress(final long done, final long total) {
                long now = SystemClock.elapsedRealtime();
                if (now - last < 120 && done != total) return;
                last = now;
                final long el = now - startedAt;
                main.post(() -> {
                    if (!busy || total <= 0) return;
                    statusProgress.setIndeterminate(false);
                    statusProgress.setProgress((int) Math.min(1000, done * 1000 / total));
                    int pct = (int) Math.min(100, done * 100 / total);
                    String t = "%" + pct;
                    if (done > 0 && el > 3000 && done < total) {
                        long left = (long) ((total - done) * (el / (double) done) / 1000);
                        t += " • " + eta(left) + " " + L.t("kaldı");
                    }
                    statusPct.setText(t);
                });
                if (total > 0) OpService.progress((int) Math.min(100, done * 100 / total));
            }
        };
        io.execute(() -> {
            String msg;
            String st = OpJournal.OK;
            try {
                msg = job.run(progress, cancelled::get);
            } catch (DiskOps.CancelledException e) {
                msg = "İptal edildi";
                st = OpJournal.CANCEL;
            } catch (IOException e) {
                msg = "Hata: " + e.getMessage();
                st = OpJournal.FAIL;
            } catch (RuntimeException | OutOfMemoryError e) {
                msg = "Beklenmeyen hata: " + e;
                st = OpJournal.FAIL;
            }
            if (journal) OpJournal.end(st, msg);
            final String m = msg;
            OpService.end();
            main.post(() -> {
                busy = false;
                statusBar.setVisibility(View.GONE);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (isFinishing()) return;
                Runnable undo = pendingUndo;
                pendingUndo = null;
                if (m != null) {
                    if (undo != null) snack(L.t(m), L.t("Geri al"), undo);
                    else snack(L.t(m), null, null);
                }
                if (after != null) after.run();
            });
        });
    }

    private void status(final String s) {
        main.post(() -> {
            if (busy) statusText.setText(L.t(s));
        });
    }

    // ---------------------------------------------------------------- dosya işlemleri

    /** Yazı kutusuna odaklanır, klavyeyi açar; dosya adında uzantıyı seçim dışında bırakır. */
    private void focusInput(AlertDialog dlg, final EditText e, int dot) {
        if (dlg != null && dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        e.post(() -> {
            e.requestFocus();
            int len = e.getText().length();
            if (len > 0) e.setSelection(0, dot > 0 ? dot : len);
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(e, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private EditText input(String text, String hint) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(text);
        e.setHint(L.t(hint));
        e.setSelectAllOnFocus(true);
        // Görünür, çerçeveli yazı kutusu (açık ve koyu temada)
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(16);
        e.setBackground(round(Theme.LIGHT ? 0xFFF4F5F9 : 0xFF2A2B30, Theme.ACCENT, dp(1.5f), dp(10)));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(6);
        e.setLayoutParams(lp);
        return e;
    }

    private View padded(View v) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(v);
        return box;
    }

    private void askShownRoots() {
        final String[] keys = {"fav", "cats", "recent", "apps", "trash", "clean", "ftp", "lan", "web", "wifi", "vault", "tools"};
        String[] names = {"Sık kullanılanlar", "Kategoriler", "Son dosyalar", "Uygulama yöneticisi", "Çöp kutusu", "Temizlik", "FTP", "LAN", "Web depolama",
                "WiFi dosya paylaşımı", "Kasa", "USB kart araçları"};
        final Set<String> hid = new HashSet<>(Arrays.asList(prefs.getString("hiddenRoots", "").split(",")));
        final boolean[] on = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) on[i] = !hid.contains(keys[i]);
        new L.Builder(this).setTitle("Göster")
                .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < keys.length; i++) if (!on[i]) sb.append(keys[i]).append(',');
                    prefs.edit().putString("hiddenRoots", sb.toString()).apply();
                    refreshRoots();
                }).show();
    }

    private void askNewFolder() {
        final VNode dir = dirOf(panes[active].current);
        if (dir == null) {
            toast("Önce bir klasöre dokunun");
            return;
        }
        if (!dir.fs.writable()) {
            toast("Bu konum salt okunur");
            return;
        }
        final EditText e = input("", "Ad");
        focusInput(null, e, -1);
        new L.Builder(this).setTitle("Yeni: " + dir.name).setView(padded(e))
                .setNegativeButton("Vazgeç", null)
                .setNeutralButton("Metin dosyası", (d, w) -> {
                    String name = e.getText().toString().trim();
                    if (name.isEmpty()) name = "yeni";
                    if (!name.contains(".")) name += ".txt";
                    final String fn = name;
                    runOp("Dosya oluşturuluyor", (pr, c) -> {
                        dir.fs.create(dir, fn, new java.io.ByteArrayInputStream(new byte[0]), 0, pr, c);
                        return null;
                    }, this::reloadAll);
                })
                .setPositiveButton("Klasör", (d, w) -> {
                    final String name = e.getText().toString();
                    runOp("Klasör oluşturuluyor", (pr, c) -> {
                        dir.fs.mkdir(dir, name);
                        return null;
                    }, this::reloadAll);
                }).show();
    }

    // ------------------------------------------------------------------ toplu işlem araçları

    private static String extOf(String name) {
        int d = name.lastIndexOf('.');
        return d > 0 ? name.substring(d + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static String typeFolder(String e) {
        if (VIDEO.contains(e)) return "Videolar";
        if (IMAGES.contains(e)) return "Fotoğraflar";
        if (AUDIO.contains(e)) return "Müzikler";
        if (ARCHIVES.contains(e)) return "Arşivler";
        if (e.equals("apk") || e.equals("apks") || e.equals("xapk") || e.equals("apkm")) return "Uygulamalar";
        if (e.equals("pdf") || e.equals("ppt") || e.equals("pptx") || e.equals("epub") || DOCS.contains(e)
                || SHEETS.contains(e) || TEXTS.contains(e)) return "Belgeler";
        return "Diğer";
    }

    private static File uniqueIn(File dir, String name) {
        File t = new File(dir, name);
        if (!t.exists()) return t;
        int d = name.lastIndexOf('.');
        String b = d > 0 ? name.substring(0, d) : name, e = d > 0 ? name.substring(d) : "";
        for (int i = 2; ; i++) {
            t = new File(dir, b + " (" + i + ")" + e);
            if (!t.exists()) return t;
        }
    }

    /** Dosyaları Videolar, Fotoğraflar, Müzikler, Belgeler, Arşivler, Uygulamalar, Diğer klasörlerine taşır. */
    private void sortByType(final List<VNode> sel) {
        if (sel.isEmpty()) return;
        File f0 = sel.get(0).fs.localFile(sel.get(0));
        if (f0 == null) {
            toast("Sadece telefon belleğindeki dosyalarda çalışır");
            return;
        }
        final List<File> files = new ArrayList<>();
        final File base;
        if (sel.size() == 1 && f0.isDirectory()) {
            base = f0;
            File[] k = f0.listFiles();
            if (k != null) for (File x : k) if (x.isFile() && !x.getName().startsWith(".")) files.add(x);
        } else {
            base = f0.getParentFile();
            for (VNode n : sel) {
                File x = n.fs.localFile(n);
                if (x != null && x.isFile()) files.add(x);
            }
        }
        if (files.isEmpty() || base == null) {
            toast("Ayrılacak dosya yok");
            return;
        }
        final Map<String, Integer> cnt = new java.util.TreeMap<>();
        for (File x : files) {
            String c = typeFolder(extOf(x.getName()));
            cnt.put(c, (cnt.containsKey(c) ? cnt.get(c) : 0) + 1);
        }
        StringBuilder msg = new StringBuilder(base.getName()).append(L.t(" içinde:")).append("\n\n");
        for (Map.Entry<String, Integer> e : cnt.entrySet())
            msg.append("📁 ").append(L.t(e.getKey())).append(": ").append(e.getValue()).append("\n");
        new L.Builder(this).setTitle(files.size() + " " + L.t("dosya türüne göre ayrılacak"))
                .setMessage(msg.toString())
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Ayır", (d, w) -> runOp("Klasörlere ayrılıyor", (pr, c) -> {
                    int i = 0, moved = 0;
                    for (File x : files) {
                        if (c.isCancelled()) break;
                        File dir = new File(base, typeFolder(extOf(x.getName())));
                        if (!dir.isDirectory()) dir.mkdirs();
                        if (x.renameTo(uniqueIn(dir, x.getName()))) moved++;
                        pr.onProgress(++i, files.size());
                    }
                    return moved + " " + L.t("dosya klasörlere ayrıldı");
                }, () -> {
                    panes[active].selected.clear();
                    reloadAll();
                })).show();
    }

    private static final String DUP_DIR = "Kopyalar (silinebilir)";

    private static String sha256Of(File f, DiskOps.Cancel c, long[] done, long total, Fat32Formatter.Progress pr)
            throws IOException {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            InputStream in = new java.io.FileInputStream(f);
            try {
                byte[] b = new byte[1 << 20];
                int k;
                while ((k = in.read(b)) > 0) {
                    if (c.isCancelled()) throw new DiskOps.CancelledException();
                    md.update(b, 0, k);
                    done[0] += k;
                    pr.onProgress(done[0], total);
                }
            } finally {
                in.close();
            }
            StringBuilder h = new StringBuilder();
            for (byte v : md.digest()) h.append(String.format(Locale.ROOT, "%02x", v));
            return h.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** Klasörde (alt klasörler dahil) içeriği birebir aynı olan dosyaları bulur. */
    private void findDuplicates(final VNode v) {
        final File root = v.fs.localFile(v);
        if (root == null) return;
        final List<List<File>> groups = new ArrayList<>();
        runOp("Aynı dosyalar aranıyor", (pr, c) -> {
            Map<Long, List<File>> bySize = new HashMap<>();
            java.util.ArrayDeque<File> st = new java.util.ArrayDeque<>();
            st.push(root);
            while (!st.isEmpty()) {
                if (c.isCancelled()) return null;
                File[] k = st.pop().listFiles();
                if (k == null) continue;
                for (File x : k) {
                    if (x.getName().startsWith(".")) continue;
                    if (x.isDirectory()) {
                        if (!x.getName().equals(DUP_DIR)) st.push(x);
                    } else if (x.length() > 0) {
                        List<File> l = bySize.get(x.length());
                        if (l == null) bySize.put(x.length(), l = new ArrayList<>());
                        l.add(x);
                    }
                }
            }
            long total = 0;
            List<List<File>> cands = new ArrayList<>();
            for (List<File> l : bySize.values()) {
                if (l.size() < 2) continue;
                cands.add(l);
                total += l.get(0).length() * l.size();
            }
            status("Karşılaştırılıyor");
            long[] done = {0};
            for (List<File> l : cands) {
                Map<String, List<File>> byHash = new HashMap<>();
                for (File x : l) {
                    String hh = sha256Of(x, c, done, total, pr);
                    List<File> g = byHash.get(hh);
                    if (g == null) byHash.put(hh, g = new ArrayList<>());
                    g.add(x);
                }
                for (List<File> g : byHash.values()) {
                    if (g.size() < 2) continue;
                    Collections.sort(g, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                    groups.add(g);
                }
            }
            return null;
        }, () -> showDuplicates(root, groups));
    }

    private void showDuplicates(final File root, final List<List<File>> groups) {
        if (groups.isEmpty()) {
            toast("Aynı dosya bulunamadı");
            return;
        }
        Collections.sort(groups, (a, b) -> Long.compare(b.get(0).length() * (b.size() - 1),
                a.get(0).length() * (a.size() - 1)));
        int extra = 0;
        long waste = 0;
        for (List<File> g : groups) {
            extra += g.size() - 1;
            waste += g.get(0).length() * (g.size() - 1);
        }
        String rp = root.getAbsolutePath();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < groups.size() && i < 40; i++) {
            List<File> g = groups.get(i);
            b.append("• ").append(g.get(0).getName()).append("  (").append(DiskOps.sizeText(g.get(0).length()))
                    .append(" × ").append(g.size()).append(")\n");
            for (int j = 0; j < g.size(); j++) {
                String ap = g.get(j).getAbsolutePath();
                b.append(j == 0 ? "   ✓ " : "   ✗ ").append(ap.startsWith(rp) ? ap.substring(rp.length()) : ap).append("\n");
            }
        }
        if (groups.size() > 40) b.append("… +").append(groups.size() - 40).append("\n");
        b.append("\n").append(L.t("✓ en eski olan kalır, ✗ kopyalar ayrılır."));
        TextView t = label(b.toString(), 13, TEXT);
        t.setTextIsSelectable(true);
        t.setPadding(dp(20), dp(8), dp(20), dp(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(t);
        final int fExtra = extra;
        new L.Builder(this).setTitle(extra + " " + L.t("kopya bulundu") + " (" + DiskOps.sizeText(waste) + ")")
                .setView(sv)
                .setNegativeButton("Kapat", null)
                .setPositiveButton("Kopyaları ayır", (d, w) -> runOp("Kopyalar ayrılıyor", (pr, c) -> {
                    File dir = new File(root, DUP_DIR);
                    dir.mkdirs();
                    int i = 0, moved = 0;
                    for (List<File> g : groups) {
                        for (int j = 1; j < g.size(); j++) {
                            if (c.isCancelled()) break;
                            if (g.get(j).renameTo(uniqueIn(dir, g.get(j).getName()))) moved++;
                            pr.onProgress(++i, fExtra);
                        }
                    }
                    return moved + " " + L.t("kopya") + " \"" + DUP_DIR + "\" " + L.t("klasörüne taşındı; inceleyip silebilirsiniz");
                }, this::reloadAll)).show();
    }

    /** Kalıba göre yeni ad: # → sıra no (## = 01…), * → eski ad; ardından bul/değiştir. */
    private static String bulkName(VNode n, int i, String pat, String find, String repl) {
        String base = n.name, ext = "";
        int dot = n.name.lastIndexOf('.');
        if (!n.dir && dot > 0) {
            base = n.name.substring(0, dot);
            ext = n.name.substring(dot);
        }
        StringBuilder out = new StringBuilder();
        String pt = pat.isEmpty() ? "*" : pat;
        for (int k = 0; k < pt.length(); ) {
            char ch = pt.charAt(k);
            if (ch == '#') {
                int w2 = 0;
                while (k < pt.length() && pt.charAt(k) == '#') {
                    w2++;
                    k++;
                }
                out.append(String.format(Locale.ROOT, "%0" + w2 + "d", i));
            } else if (ch == '*') {
                out.append(base);
                k++;
            } else {
                out.append(ch);
                k++;
            }
        }
        String r = out.toString();
        if (!find.isEmpty()) r = r.replace(find, repl);
        return r.trim() + ext;
    }

    /** Çoklu seçimde ad değiştirme: kalıp + bul/değiştir, canlı önizlemeyle. */
    private void askBulkRename(final List<VNode> sel) {
        if (!sel.get(0).fs.writable()) {
            toast("Bu konum salt okunur");
            return;
        }
        final EditText e = input("*", "Kalıp");
        final EditText fnd = input("", "Bul");
        final EditText rpl = input("", "Değiştir");
        final EditText start = input("1", "Başlangıç no");
        start.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView help = label(L.t("# → sıra numarası (## = 01, 02…)\n* → eski ad (uzantısız)\nUzantılar korunur."), 13, MUTED);
        help.setPadding(dp(20), dp(4), dp(20), 0);
        final TextView prev = label("", 13, TEXT);
        prev.setPadding(dp(20), dp(10), dp(20), dp(4));
        box.addView(padded(e));
        box.addView(help);
        LinearLayout row = new LinearLayout(this);
        row.addView(padded(fnd), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(padded(rpl), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        box.addView(row);
        box.addView(padded(start));
        box.addView(prev);
        final Runnable upd = () -> {
            int st;
            try {
                st = Integer.parseInt(start.getText().toString().trim());
            } catch (NumberFormatException ex) {
                st = 1;
            }
            StringBuilder b = new StringBuilder(L.t("Önizleme:")).append("\n");
            for (int i = 0; i < sel.size() && i < 4; i++) {
                b.append(sel.get(i).name).append("  →  ")
                        .append(bulkName(sel.get(i), st + i, e.getText().toString(), fnd.getText().toString(),
                                rpl.getText().toString())).append("\n");
            }
            if (sel.size() > 4) b.append("…");
            prev.setText(b.toString().trim());
        };
        android.text.TextWatcher tw = new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                upd.run();
            }
        };
        e.addTextChangedListener(tw);
        fnd.addTextChangedListener(tw);
        rpl.addTextChangedListener(tw);
        start.addTextChangedListener(tw);
        upd.run();
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new L.Builder(this).setTitle(sel.size() + " " + L.t("öğeyi yeniden adlandır")).setView(sv)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    final String pat = e.getText().toString(), f = fnd.getText().toString(), r = rpl.getText().toString();
                    int st0;
                    try {
                        st0 = Integer.parseInt(start.getText().toString().trim());
                    } catch (NumberFormatException ex) {
                        st0 = 1;
                    }
                    final int st = st0;
                    runOp("Yeniden adlandırılıyor", (pr, c) -> {
                        int i = st, done = 0;
                        for (VNode n : sel) {
                            if (c.isCancelled()) break;
                            String nn = bulkName(n, i, pat, f, r);
                            if (!nn.isEmpty() && !nn.equals(n.name)) n.fs.rename(n, nn);
                            i++;
                            pr.onProgress(++done, sel.size());
                        }
                        return done + " " + L.t("öğe yeniden adlandırıldı");
                    }, () -> {
                        panes[active].selected.clear();
                        reloadAll();
                    });
                }).show();
    }

    private void askRename() {
        final List<VNode> sel = needTargets();
        if (sel.isEmpty()) return;
        if (sel.size() > 1) {
            askBulkRename(sel);
            return;
        }
        final VNode n = sel.get(0);
        if (!n.fs.writable()) {
            toast("Bu konum salt okunur");
            return;
        }
        final EditText e = input(n.name, "Yeni ad");
        AlertDialog dlg = new L.Builder(this).setTitle("Yeniden adlandır").setView(padded(e))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    final String name = e.getText().toString();
                    if (name.equals(n.name)) return;
                    final File before = n.fs.localFile(n);
                    runOp("Yeniden adlandırılıyor", (pr, c) -> {
                        n.fs.rename(n, name);
                        if (before != null) {
                            final File after = new File(before.getParentFile(), name);
                            if (after.exists()) pendingUndo = () -> {
                                if (!before.exists() && after.renameTo(before)) reloadAll();
                            };
                            return "Yeniden adlandırıldı";
                        }
                        return null;
                    }, this::reloadAll);
                }).create();
        focusInput(dlg, e, n.dir ? -1 : n.name.lastIndexOf('.'));
        dlg.show();
    }

    private void copySelected(final boolean move) {
        final List<VNode> sel = needTargets();
        if (sel.isEmpty()) return;
        final VNode dest = dirOf(other().current);
        if (dest == null) {
            toast("Diğer panelde hedef klasöre dokunun");
            setActive(1 - active);
            return;
        }
        if (!dest.fs.writable()) {
            toast("Hedef salt okunur");
            return;
        }
        if (move && !sel.get(0).fs.writable()) {
            toast("Kaynak salt okunur; taşınamaz, kopyalayın");
            return;
        }
        new L.Builder(this)
                .setTitle(move ? "Taşı" : "Kopyala")
                .setMessage(sel.size() + " öğe\n→ " + dest.fs.title() + " › " + dest.name)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton(move ? "Taşı" : "Kopyala", (d, w) ->
                        runOp(move ? "Taşınıyor" : "Kopyalanıyor",
                                (pr, c) -> {
                                    journalResume(move, sel, dest);
                                    return newOps(pr, c).copy(sel, dest, move);
                                },
                                () -> {
                                    panes[active].selected.clear();
                                    reloadAll();
                                }))
                .show();
    }

    private void askDelete() {
        final List<VNode> sel = needTargets();
        if (sel.isEmpty()) return;
        if (!sel.get(0).fs.writable()) {
            toast("Bu konum salt okunur");
            return;
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < Math.min(5, sel.size()); i++) names.append("• ").append(sel.get(i).name).append('\n');
        if (sel.size() > 5) names.append("… ve ").append(sel.size() - 5).append(" öğe daha\n");
        boolean canTrash = prefs.getBoolean("trash", true);
        for (VNode v : sel) if (trashDirFor(v) == null) canTrash = false;
        AlertDialog.Builder b = new L.Builder(this)
                .setTitle(sel.size() == 1 ? "Silinsin mi?" : sel.size() + " öğe silinsin mi?")
                .setNegativeButton("Vazgeç", null);
        if (canTrash) {
            b.setMessage(names + "\nÇöp kutusuna taşınanlar 30 gün içinde geri yüklenebilir.");
            b.setNeutralButton("Çöp kutusuna", (d, w) -> runOp("Çöp kutusuna taşınıyor", (pr, c) -> {
                int n = 0;
                final List<File[]> moved = new ArrayList<>();
                for (VNode v : sel) {
                    File orig = v.fs.localFile(v);
                    File to = moveToTrashFile(v);
                    if (to != null) {
                        n++;
                        moved.add(new File[]{to, orig});
                    }
                }
                if (!moved.isEmpty()) pendingUndo = () -> {
                    int back = 0;
                    for (File[] m : moved) if (!m[1].exists() && m[0].renameTo(m[1])) back++;
                    snack(back + " " + L.t("öğe geri yüklendi"), null, null);
                    reloadAll();
                };
                return n + " öğe çöp kutusuna taşındı";
            }, () -> {
                Pane p = panes[active];
                p.selected.clear();
                if (p.current != null && p.current.fileish()) p.current = p.current.parent;
                reloadAll();
            }));
        } else {
            b.setMessage(names + "\nSilinen dosyalar geri getirilemez.");
        }
        b.setPositiveButton(canTrash ? "Kalıcı sil" : "Sil", (d, w) -> runOp("Siliniyor", (pr, c) -> {
                    FileOps ops = new FileOps(pr, c, this::status);
                    ops.delete(sel);
                    return ops.files() + " öğe silindi";
                }, () -> {
                    Pane p = panes[active];
                    p.selected.clear();
                    if (p.current != null && p.current.fileish()) p.current = p.current.parent;
                    reloadAll();
                }));
        b.show();
    }

    // ---------------------------------------------------------------- çöp kutusu

    private static final String TRASH = ".KartFormatCop";

    /** Öğenin bulunduğu birimdeki çöp klasörü; yerel değilse ya da zaten çöpteyse null. */
    private File trashDirFor(VNode v) {
        File f = v.fs.localFile(v);
        if (f == null) return null;
        List<File> roots = new ArrayList<>();
        roots.add(internal.rootFile());
        for (LocalFs o : otherVolumes) roots.add(o.rootFile());
        for (File r : roots) {
            String rp = r.getAbsolutePath() + "/";
            if (f.getAbsolutePath().startsWith(rp)) {
                File t = new File(r, TRASH);
                if (f.getAbsolutePath().startsWith(t.getAbsolutePath())) return null;
                return t;
            }
        }
        return null;
    }

    private boolean moveToTrash(VNode v) {
        return moveToTrashFile(v) != null;
    }

    /** Çöpe taşır; çöpteki yeni dosyayı döndürür (başarısızsa null). */
    private File moveToTrashFile(VNode v) {
        File f = v.fs.localFile(v);
        File dir = trashDirFor(v);
        if (f == null || dir == null) return null;
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        try {
            new File(dir, ".nomedia").createNewFile();
        } catch (IOException ignored) {
        }
        String tn = System.currentTimeMillis() + "_" + f.getName();
        File to = new File(dir, tn);
        if (!f.renameTo(to)) return null;
        try (java.io.FileWriter w = new java.io.FileWriter(new File(dir, ".index"), true)) {
            w.write(tn + "\t" + f.getAbsolutePath() + "\n");
        } catch (IOException ignored) {
        }
        return to;
    }

    private Map<String, String> trashIndex(File dir) {
        Map<String, String> m = new HashMap<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new File(dir, ".index")))) {
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) m.put(line.substring(0, t), line.substring(t + 1));
            }
        } catch (IOException ignored) {
        }
        return m;
    }

    private List<TNode> trashChildren(TNode parent) {
        List<TNode> out = new ArrayList<>();
        List<LocalFs> vols = new ArrayList<>();
        vols.add(internal);
        vols.addAll(otherVolumes);
        long limit = System.currentTimeMillis() - 30L * 24 * 3600 * 1000;
        for (LocalFs vol : vols) {
            final File dir = new File(vol.rootFile(), TRASH);
            File[] fs = dir.listFiles();
            if (fs == null) continue;
            Map<String, String> idx = trashIndex(dir);
            for (final File f : fs) {
                if (f.getName().startsWith(".")) continue;
                int us = f.getName().indexOf('_');
                long when = 0;
                try {
                    when = us > 0 ? Long.parseLong(f.getName().substring(0, us)) : 0;
                } catch (NumberFormatException ignored) {
                }
                if (when > 0 && when < limit) {
                    // 30 günü geçenler kalıcı silinir
                    try {
                        vol.delete(vol.node(f), null);
                    } catch (IOException ignored) {
                    }
                    continue;
                }
                TNode t = fileNode(parent, vol.node(f));
                t.title = us > 0 ? f.getName().substring(us + 1) : f.getName();
                final String orig = idx.get(f.getName());
                t.path = orig == null ? null : "← " + new File(orig).getParent();
                t.onLong = () -> new L.Builder(this).setTitle(t.title)
                        .setItems(new String[]{"Geri yükle", "Kalıcı sil"}, (d, w) -> {
                            if (w == 0) {
                                File back = orig == null ? new File(vol.rootFile(), t.title) : new File(orig);
                                if (back.exists()) back = new File(back.getParentFile(), "(geri) " + back.getName());
                                File pd = back.getParentFile();
                                if (pd != null) pd.mkdirs();
                                toast(f.renameTo(back) ? "Geri yüklendi: " + back.getParent() : "Geri yüklenemedi");
                                reloadAll();
                            } else {
                                runOp("Siliniyor", (pr, c) -> {
                                    vol.delete(vol.node(f), c);
                                    return null;
                                }, this::reloadAll);
                            }
                        }).show();
                out.add(t);
            }
        }
        if (out.isEmpty()) out.add(info(parent, "(boş)", "empty"));
        return out;
    }

    /** Arşive (RAR, 7z, TAR, GZ, ISO, CAB…) klasör gibi göz atar; parola gerekirse sorar. */
    private void browseArchive(final VNode f, final String password) {
        final Pane p = panes[active];
        final SevenFs[] got = new SevenFs[1];
        final boolean[] needPw = {false, false};
        final File[] src = new File[1];
        runOp("Arşiv okunuyor", (pr, c) -> {
            File local = f.fs.localFile(f);
            if (local == null) local = new FileOps(pr, c, this::status).toCache(f, getCacheDir());
            src[0] = local;
            try {
                got[0] = new SevenFs(local, getCacheDir(), password);
            } catch (SevenFs.PasswordNeeded e) {
                needPw[0] = true;
                needPw[1] = e.wrong;
            }
            return null;
        }, () -> {
            if (needPw[0]) {
                askArchivePassword(f.name, needPw[1], pw -> browseArchive(f, pw));
                return;
            }
            final SevenFs a = got[0];
            if (a == null) return;
            String e = f.ext().toUpperCase(Locale.ROOT);
            final TNode g = special("arc:" + src[0].getAbsolutePath(), K_VOLUME,
                    R.drawable.ic_file_archive, a.title(), e + " " + L.t("içi • uzun bas: kapat"));
            g.node = a.root();
            g.temp = true;
            g.onLong = () -> {
                a.close();
                for (Pane q : panes) {
                    q.roots.remove(g);
                    q.refresh();
                }
            };
            addTempGroup(p, g);
            expand(p, g);
        });
    }

    private interface PwCb {
        void on(String pw);
    }

    private void askArchivePassword(String name, boolean wrong, final PwCb cb) {
        final EditText pass = input("", "Parola");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), 0);
        if (wrong) box.addView(label("Parola yanlış", 13, 0xFFE53935));
        box.addView(pass);
        new L.Builder(this).setTitle(name).setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Aç", (d, w) -> cb.on(pass.getText().toString()))
                .show();
    }

    /** Arşiv oluştur: ZIP, parolalı ZIP (AES-256), 7z (isteğe bağlı parola), TAR.GZ. */
    private void askZip() {
        final List<VNode> sel = needTargets();
        if (sel.isEmpty()) return;
        VNode here = sel.get(0).parent;
        final VNode dest = here != null && here.fs.writable() ? here : dirOf(other().current);
        if (dest == null || !dest.fs.writable()) {
            toast("ZIP'in kaydedileceği klasörü açın");
            return;
        }
        final String base = sel.size() == 1 ? sel.get(0).name.replaceFirst("\\.[^.]{1,5}$", "") : "arsiv";
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), 0);
        final String[] fmts = {"ZIP", "7z", "TAR.GZ"};
        final String[] exts = {".zip", ".7z", ".tar.gz"};
        final int[] fmt = {0};
        final EditText name = input(base + ".zip", "Dosya adı");
        final EditText pass = input("", "Parola (isteğe bağlı)");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final TextView note = label("", 12, MUTED);
        LinearLayout seg = new LinearLayout(this);
        seg.setPadding(0, dp(4), 0, dp(8));
        final List<TextView> btns = new ArrayList<>();
        final Runnable paint = () -> {
            for (int i = 0; i < btns.size(); i++) {
                btns.get(i).setBackground(round(i == fmt[0] ? CHIP : FIELD, 0, 0, dp(8)));
                btns.get(i).setTextColor(i == fmt[0] ? Color.WHITE : TEXT);
            }
            pass.setVisibility(fmt[0] == 2 ? View.GONE : View.VISIBLE);
            note.setText(L.t(fmt[0] == 0 ? "ZIP her yerde açılır. Parola verirseniz AES-256 ile şifrelenir."
                    : fmt[0] == 1 ? "7z en iyi sıkıştırmayı yapar. Parola verirseniz dosya adları da gizlenir."
                    : "TAR.GZ Linux ve Mac'te yaygındır; parola desteklemez."));
            String n = name.getText().toString();
            for (String x : exts) if (n.toLowerCase(Locale.ROOT).endsWith(x)) n = n.substring(0, n.length() - x.length());
            name.setText(n + exts[fmt[0]]);
        };
        for (int i = 0; i < fmts.length; i++) {
            final int k = i;
            TextView b = label(fmts[i], 14, TEXT);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, dp(9), 0, dp(9));
            b.setOnClickListener(v -> {
                fmt[0] = k;
                paint.run();
            });
            btns.add(b);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = dp(6);
            seg.addView(b, lp);
        }
        box.addView(seg);
        box.addView(name);
        box.addView(pass);
        box.addView(note);
        paint.run();
        new L.Builder(this).setTitle("Arşiv oluştur").setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Oluştur", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = base;
                    if (!n.toLowerCase(Locale.ROOT).endsWith(exts[fmt[0]])) n += exts[fmt[0]];
                    final String fileName = n;
                    final String pw = fmt[0] == 2 ? "" : pass.getText().toString();
                    final int f = fmt[0];
                    runOp("Sıkıştırılıyor", (pr, c) -> {
                        FileOps ops = new FileOps(pr, c, this::status);
                        if (f == 0 && pw.isEmpty()) {
                            VNode z = ops.zip(sel, dest, fileName, getCacheDir());
                            return z.name + " " + L.t("oluşturuldu") + " (" + DiskOps.sizeText(z.size) + ")";
                        }
                        // Diğer biçimler yerel dosyalardan çalışır; gerekirse önce önbelleğe alınır
                        List<File[]> items = new ArrayList<>();
                        File stage = null;
                        for (VNode v : sel) {
                            File lf = v.fs.localFile(v);
                            if (lf == null) {
                                if (stage == null) {
                                    stage = new File(getCacheDir(), "paket_" + System.currentTimeMillis());
                                    //noinspection ResultOfMethodCallIgnored
                                    stage.mkdirs();
                                }
                                VNode sd = fsFor(stage).node(stage);
                                ops.copy(java.util.Collections.singletonList(v), sd, false);
                                lf = new File(stage, v.name);
                            }
                            collectFiles(lf, lf.getName(), items);
                        }
                        File out = new File(getCacheDir(), "olusan_" + System.currentTimeMillis() + exts[f]);
                        try {
                            if (f == 0) {
                                net.lingala.zip4j.ZipFile zf = new net.lingala.zip4j.ZipFile(out, pw.toCharArray());
                                net.lingala.zip4j.model.ZipParameters zp = new net.lingala.zip4j.model.ZipParameters();
                                zp.setEncryptFiles(true);
                                zp.setEncryptionMethod(net.lingala.zip4j.model.enums.EncryptionMethod.AES);
                                zp.setAesKeyStrength(net.lingala.zip4j.model.enums.AesKeyStrength.KEY_STRENGTH_256);
                                long total = 0, done = 0;
                                for (File[] it : items) total += it[0].length();
                                for (File[] it : items) {
                                    if (c.isCancelled()) throw new DiskOps.CancelledException();
                                    if (it[0].isDirectory()) continue;
                                    zp.setFileNameInZip(it[1].getPath());
                                    zf.addFile(it[0], zp);
                                    done += it[0].length();
                                    pr.onProgress(done, Math.max(1, total));
                                }
                                zf.close();
                            } else if (f == 1) {
                                SevenFs.create7z(items, out, pw, 5, pr);
                            } else {
                                try (java.io.OutputStream fo = new java.io.BufferedOutputStream(new java.io.FileOutputStream(out), 1 << 16);
                                     org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream gz =
                                             new org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream(fo);
                                     org.apache.commons.compress.archivers.tar.TarArchiveOutputStream tar =
                                             new org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(gz)) {
                                    tar.setLongFileMode(org.apache.commons.compress.archivers.tar.TarArchiveOutputStream.LONGFILE_POSIX);
                                    tar.setBigNumberMode(org.apache.commons.compress.archivers.tar.TarArchiveOutputStream.BIGNUMBER_POSIX);
                                    long total = 0, done = 0;
                                    for (File[] it : items) total += it[0].length();
                                    byte[] buf = new byte[1 << 16];
                                    for (File[] it : items) {
                                        if (c.isCancelled()) throw new DiskOps.CancelledException();
                                        org.apache.commons.compress.archivers.tar.TarArchiveEntry te =
                                                new org.apache.commons.compress.archivers.tar.TarArchiveEntry(it[0], it[1].getPath());
                                        tar.putArchiveEntry(te);
                                        if (it[0].isFile()) {
                                            try (InputStream in = new java.io.FileInputStream(it[0])) {
                                                int r;
                                                while ((r = in.read(buf)) > 0) {
                                                    tar.write(buf, 0, r);
                                                    done += r;
                                                    pr.onProgress(done, Math.max(1, total));
                                                }
                                            }
                                        }
                                        tar.closeArchiveEntry();
                                    }
                                }
                            }
                            // Oluşan arşivi açıp her dosyasını baştan sona okuyarak denetle
                            status("Denetleniyor: " + fileName);
                            int checked = checkArchive(out, f, pw);
                            OpJournal.note(checked + " dosya arşivden okunup denetlendi");
                            VNode made = newOps(pr, c).placeFile(out, dest, fileName);
                            return made.name + " " + L.t("oluşturuldu") + " (" + DiskOps.sizeText(out.length()) + "), "
                                    + checked + " " + L.t("dosya denetlendi, sağlam");
                        } finally {
                            //noinspection ResultOfMethodCallIgnored
                            out.delete();
                            if (stage != null) deleteTree(stage);
                        }
                    }, this::reloadAll);
                }).show();
    }

    /** Oluşan arşivi (0: parolalı ZIP, 1: 7z, 2: tar.gz) okuyarak denetler; bozuksa hata. */
    private int checkArchive(File out, int fmt, String pw) throws IOException {
        int n = 0;
        byte[] buf = new byte[1 << 16];
        if (fmt == 0) {
            net.lingala.zip4j.ZipFile z = new net.lingala.zip4j.ZipFile(out, pw.toCharArray());
            try {
                for (net.lingala.zip4j.model.FileHeader h : z.getFileHeaders()) {
                    if (h.isDirectory()) continue;
                    try (InputStream in = z.getInputStream(h)) {
                        //noinspection StatementWithEmptyBody
                        while (in.read(buf) > 0) {
                        }
                    }
                    n++;
                }
            } catch (net.lingala.zip4j.exception.ZipException e) {
                throw new IOException(L.t("Oluşan arşiv bozuk çıktı: ") + e.getMessage());
            } finally {
                z.close();
            }
        } else if (fmt == 1) {
            SevenFs a = new SevenFs(out, getCacheDir(), pw.isEmpty() ? null : pw);
            try {
                n = countFiles(a, a.root());
            } finally {
                a.close();
            }
        } else {
            try (org.apache.commons.compress.archivers.tar.TarArchiveInputStream t =
                         new org.apache.commons.compress.archivers.tar.TarArchiveInputStream(
                                 new org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream(
                                         new java.io.BufferedInputStream(new java.io.FileInputStream(out), 1 << 16)))) {
                org.apache.commons.compress.archivers.tar.TarArchiveEntry e;
                while ((e = t.getNextTarEntry()) != null) {
                    if (e.isDirectory()) continue;
                    //noinspection StatementWithEmptyBody
                    while (t.read(buf) > 0) {
                    }
                    n++;
                }
            }
        }
        return n;
    }

    private static int countFiles(Vfs fs, VNode d) throws IOException {
        int n = 0;
        for (VNode k : fs.list(d)) n += k.dir ? countFiles(fs, k) : 1;
        return n;
    }

    /** Klasörü dolaşıp {dosya, arşivdeki yol} çiftlerini toplar. */
    private static void collectFiles(File f, String rel, List<File[]> out) {
        out.add(new File[]{f, new File(rel)});
        if (f.isDirectory()) {
            File[] k = f.listFiles();
            if (k != null) for (File c : k) collectFiles(c, rel + "/" + c.getName(), out);
        }
    }

    private static void deleteTree(File f) {
        File[] k = f.isDirectory() ? f.listFiles() : null;
        if (k != null) for (File c : k) deleteTree(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private void extractSelected() {
        final List<VNode> sel = needTargets();
        if (sel.isEmpty()) return;
        if (sel.size() != 1 || sel.get(0).dir) {
            toast("Bir arşiv dosyası seçin");
            return;
        }
        VNode o = dirOf(other().current);
        extract(sel.get(0), o != null && o.fs.writable() ? o : sel.get(0).parent);
    }

    private void extract(final VNode archive, final VNode target) {
        if (target == null || !target.fs.writable()) {
            toast("Çıkarılacak yazılabilir bir klasör açın");
            return;
        }
        extractWith(archive, target, null);
    }

    private void extractWith(final VNode archive, final VNode target, final String password) {
        final boolean[] needPw = {false, false};
        runOp("Arşiv açılıyor", (pr, c) -> {
            FileOps ops = new FileOps(pr, c, this::status);
            String ext = archive.ext();
            boolean seven = SevenFs.handles(ext) && !ext.equals("img");
            if (seven) {
                File local = archive.fs.localFile(archive);
                File temp = null;
                if (local == null) {
                    temp = ops.toCache(archive, getCacheDir());
                    local = temp;
                }
                SevenFs a = null;
                try {
                    a = new SevenFs(local, getCacheDir(), password);
                    String base = archive.name;
                    int dot = base.lastIndexOf('.');
                    if (dot > 0) base = base.substring(0, dot);
                    if (base.toLowerCase(Locale.ROOT).endsWith(".tar")) base = base.substring(0, base.length() - 4);
                    if (base.trim().isEmpty()) base = "arsiv";
                    VNode d = target.fs.mkdir(target, base);
                    int n = a.extractAll(d, c, pr, getCacheDir());
                    return n + " " + L.t("dosya") + " \"" + d.name + "\" " + L.t("klasörüne açıldı");
                } catch (SevenFs.PasswordNeeded e) {
                    needPw[0] = true;
                    needPw[1] = e.wrong;
                    return null;
                } catch (IOException e) {
                    if (ext.equals("iso") || ext.equals("zip") || ext.startsWith("t") || ext.equals("gz")) {
                        VNode d = ops.extract(archive, target, getCacheDir());
                        return ops.files() + " dosya \"" + d.name + "\" klasörüne açıldı";
                    }
                    throw e;
                } finally {
                    if (a != null) a.close();
                    if (temp != null) {
                        //noinspection ResultOfMethodCallIgnored
                        temp.delete();
                    }
                }
            }
            VNode d = ops.extract(archive, target, getCacheDir());
            return ops.files() + " dosya \"" + d.name + "\" klasörüne açıldı";
        }, () -> {
            if (needPw[0]) {
                askArchivePassword(archive.name, needPw[1], pw -> extractWith(archive, target, pw));
                return;
            }
            reloadAll();
        });
    }

    private void shareSelected() {
        final List<VNode> sel = needTargets();
        if (sel.isEmpty()) return;
        for (VNode n : sel) {
            if (n.dir) {
                toast("Klasörler paylaşılamaz; önce ZIP yapın");
                return;
            }
        }
        final ArrayList<File> files = new ArrayList<>();
        runOp("Paylaşım hazırlanıyor", (pr, c) -> {
            FileOps ops = new FileOps(pr, c, null);
            for (VNode n : sel) files.add(ops.toCache(n, getCacheDir()));
            return null;
        }, () -> {
            if (files.isEmpty()) return;
            try {
                Intent i;
                if (files.size() == 1) {
                    i = new Intent(Intent.ACTION_SEND).setType(mime(files.get(0).getName()))
                            .putExtra(Intent.EXTRA_STREAM, uriFor(files.get(0)));
                } else {
                    ArrayList<Uri> uris = new ArrayList<>();
                    for (File f : files) uris.add(uriFor(f));
                    i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
                            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                    ClipData clip = ClipData.newRawUri("", uris.get(0));
                    for (int k = 1; k < uris.size(); k++) clip.addItem(new ClipData.Item(uris.get(k)));
                    i.setClipData(clip);
                }
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "Paylaş"));
            } catch (RuntimeException e) {
                toast("Paylaşılamadı: " + e.getMessage());
            }
        });
    }

    private void checksum(final VNode n) {
        List<VNode> one = new ArrayList<>();
        one.add(n);
        hashFiles(one);
    }

    private static final String[] HASH_ALGOS = {"MD5", "SHA-1", "SHA-256", "SHA-512", "CRC32"};

    /** Seçili dosyaların MD5 / SHA-1 / SHA-256 / SHA-512 / CRC32 değerleri; tek geçişte hesaplanır. */
    private void hashFiles(final List<VNode> sel) {
        final List<VNode> files = new ArrayList<>();
        long tot = 0;
        for (VNode v : sel) if (!v.dir) {
            files.add(v);
            tot += Math.max(0, v.size);
        }
        if (files.isEmpty()) {
            toast("Klasörün hash'i alınamaz, dosya seç");
            return;
        }
        final long total = tot;
        final List<String[]> out = new ArrayList<>();
        runOp("Hash hesaplanıyor", (pr, c) -> {
            long done = 0;
            for (VNode n : files) {
                java.security.MessageDigest[] md = new java.security.MessageDigest[4];
                try {
                    for (int i = 0; i < 4; i++) md[i] = java.security.MessageDigest.getInstance(HASH_ALGOS[i]);
                } catch (java.security.NoSuchAlgorithmException ex) {
                    throw new IOException(ex.getMessage());
                }
                java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                status(n.name);
                try (InputStream in = n.fs.open(n)) {
                    byte[] buf = new byte[1 << 18];
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        if (c.isCancelled()) return null;
                        for (java.security.MessageDigest m : md) m.update(buf, 0, r);
                        crc.update(buf, 0, r);
                        done += r;
                        if (total > 0) pr.onProgress(done, total);
                    }
                }
                out.add(new String[]{n.name, hex(md[0].digest()), hex(md[1].digest()), hex(md[2].digest()),
                        hex(md[3].digest()), String.format(Locale.ROOT, "%08x", crc.getValue())});
            }
            return null;
        }, () -> {
            if (out.size() == files.size()) showHashes(files, out);
        });
    }

    /** Pano ya da yanındaki .sha256/.md5 dosyasındaki değerle karşılaştırma için beklenen hash. */
    private String expectedHashFor(VNode n) {
        File f = n.fs.localFile(n);
        if (f == null || f.getParentFile() == null) return null;
        String[] exts = {".sha256", ".sha256sum", ".md5", ".sha1", ".sha512"};
        for (String e : exts) {
            File side = new File(f.getParentFile(), f.getName() + e);
            if (!side.isFile() || side.length() > 4096) continue;
            try (InputStream in = new java.io.FileInputStream(side)) {
                byte[] b = new byte[(int) side.length()];
                int k = in.read(b);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9a-fA-F]{32,128}")
                        .matcher(new String(b, 0, Math.max(0, k), "UTF-8"));
                if (m.find()) return m.group().toLowerCase(Locale.ROOT);
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private static String matchAlgo(String[] h, String want) {
        if (want == null) return null;
        for (int i = 1; i < h.length; i++) if (h[i].equalsIgnoreCase(want)) return HASH_ALGOS[i - 1];
        return null;
    }

    private void showHashes(final List<VNode> files, final List<String[]> res) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), dp(6));
        final StringBuilder all = new StringBuilder();
        // Panodaki değer (indirme sayfasından kopyalanmış hash) varsa otomatik karşılaştır
        String clip = null;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
                if (t != null) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("[0-9a-fA-F]{8,128}").matcher(t);
                    if (m.find()) clip = m.group().toLowerCase(Locale.ROOT);
                }
            }
        } catch (RuntimeException ignored) {
        }
        final java.util.List<TextView> marks = new ArrayList<>();
        for (int f = 0; f < res.size(); f++) {
            final String[] h = res.get(f);
            if (res.size() > 1) {
                TextView nm = label(h[0], 16, TEXT);
                nm.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
                nm.setPadding(0, dp(f == 0 ? 4 : 16), 0, dp(2));
                box.addView(nm);
            }
            String side = expectedHashFor(files.get(f));
            String sideAlgo = matchAlgo(h, side);
            if (side != null) {
                TextView v = label(sideAlgo != null ? "✓ " + L.t("Yanındaki hash dosyasıyla eşleşiyor") + " (" + sideAlgo + ")"
                        : "✗ " + L.t("Yanındaki hash dosyasıyla EŞLEŞMİYOR — dosya bozuk olabilir"), 14,
                        sideAlgo != null ? 0xFF4CAF50 : 0xFFFF6B6B);
                v.setPadding(0, dp(4), 0, dp(4));
                box.addView(v);
            }
            all.append(h[0]).append('\n');
            for (int i = 0; i < HASH_ALGOS.length; i++) {
                final String algo = HASH_ALGOS[i], val = h[i + 1];
                all.append(algo).append(": ").append(val).append('\n');
                TextView a = label(algo + (val.equalsIgnoreCase(clip == null ? "" : clip) ? "   ✓ " + L.t("panodakiyle eşleşiyor") : ""),
                        12, val.equalsIgnoreCase(clip == null ? "" : clip) ? 0xFF4CAF50 : MUTED);
                a.setPadding(0, dp(8), 0, 0);
                box.addView(a);
                TextView t = label(val, 14, TEXT);
                t.setTypeface(android.graphics.Typeface.MONOSPACE);
                t.setTextIsSelectable(true);
                t.setOnClickListener(v -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(algo, val));
                    toast(algo + " " + L.t("kopyalandı"));
                });
                box.addView(t);
            }
            all.append('\n');
        }
        if (res.size() == 2) {
            boolean same = res.get(0)[3].equals(res.get(1)[3]);
            TextView v = label(same ? "✓ " + L.t("İki dosyanın içeriği birebir aynı") : "✗ " + L.t("İki dosyanın içeriği farklı"),
                    15, same ? 0xFF4CAF50 : 0xFFFF6B6B);
            v.setPadding(0, dp(14), 0, 0);
            box.addView(v);
        }
        // Karşılaştırma kutusu
        TextView ch = label(L.t("Karşılaştır: beklenen hash'i yapıştır"), 13, MUTED);
        ch.setPadding(0, dp(16), 0, dp(4));
        box.addView(ch);
        final EditText cmp = new EditText(this);
        cmp.setSingleLine(true);
        cmp.setTextSize(13 * Theme.SCALE);
        cmp.setTypeface(android.graphics.Typeface.MONOSPACE);
        cmp.setTextColor(TEXT);
        cmp.setHint("…");
        box.addView(cmp);
        final TextView verdict = label("", 15, TEXT);
        box.addView(verdict);
        cmp.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                String w = e.toString().trim().replace(" ", "").toLowerCase(Locale.ROOT);
                if (w.isEmpty()) {
                    verdict.setText("");
                    return;
                }
                for (String[] h : res) {
                    String a = matchAlgo(h, w);
                    if (a != null) {
                        verdict.setText("✓ " + L.t("Eşleşiyor") + ": " + (res.size() > 1 ? h[0] + " • " : "") + a);
                        verdict.setTextColor(0xFF4CAF50);
                        return;
                    }
                }
                verdict.setText("✗ " + L.t("Eşleşmiyor"));
                verdict.setTextColor(0xFFFF6B6B);
            }
        });
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        L.Builder b = new L.Builder(this);
        b.setTitle(res.size() == 1 ? res.get(0)[0] : res.size() + " " + L.t("dosyanın hash'i"))
                .setView(sv)
                .setNegativeButton("Hepsini kopyala", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("hash", all.toString().trim()));
                    toast("Kopyalandı");
                })
                .setPositiveButton("Kapat", null);
        final File f0 = files.get(0).fs.localFile(files.get(0));
        if (f0 != null && files.get(0).fs.writable()) {
            b.setNeutralButton(".sha256 kaydet", (d, w) -> {
                int ok = 0;
                for (int i = 0; i < files.size(); i++) {
                    File f = files.get(i).fs.localFile(files.get(i));
                    if (f == null) continue;
                    try (java.io.FileOutputStream os = new java.io.FileOutputStream(new File(f.getParentFile(), f.getName() + ".sha256"))) {
                        os.write((res.get(i)[3] + "  " + f.getName() + "\n").getBytes("UTF-8"));
                        ok++;
                    } catch (IOException ignored) {
                    }
                }
                toast(ok + " " + L.t(".sha256 dosyası kaydedildi"));
                reloadAll();
            });
        }
        b.show();
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.ROOT, "%02x", x));
        return sb.toString();
    }

    private void showProperties() {
        Pane p = panes[active];
        List<VNode> sel = targets(p);
        if (sel.isEmpty()) {
            VNode d = dirOf(p.current);
            if (d != null) sel = Collections.singletonList(d);
        }
        if (sel.isEmpty()) {
            toast("Önce bir öğeye dokunun");
            return;
        }
        final List<VNode> nodes = sel;
        final long[][] r = new long[1][];
        runOp("Hesaplanıyor", (pr, c) -> {
            r[0] = new FileOps(pr, c, this::status).measure(nodes);
            return null;
        }, () -> {
            if (r[0] == null) return;
            StringBuilder sb = new StringBuilder();
            if (nodes.size() == 1) {
                VNode n = nodes.get(0);
                sb.append("Ad: ").append(n.name).append('\n');
                sb.append("Yer: ").append(n.fs.title()).append("  ").append(n.path).append('\n');
                if (n.modified > 0) {
                    sb.append("Değiştirilme: ").append(new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",
                            Locale.ROOT).format(new Date(n.modified))).append('\n');
                }
                File f = n.fs.localFile(n);
                if (f != null) {
                    sb.append("İzinler: ").append(f.canRead() ? "okunur " : "")
                            .append(f.canWrite() ? "yazılır " : "").append(f.isHidden() ? "gizli" : "")
                            .append('\n');
                }
            } else {
                sb.append(nodes.size()).append(" öğe seçili\n");
            }
            int dirsSel = 0;
            for (VNode v : nodes) if (v.dir) dirsSel++;
            sb.append("Boyut: ").append(DiskOps.sizeText(r[0][0])).append(" (")
                    .append(String.format(Locale.ROOT, "%,d", r[0][0])).append(" bayt)\n");
            sb.append("İçerik: ").append(r[0][1]).append(" dosya, ")
                    .append(Math.max(0, r[0][2] - dirsSel)).append(" klasör");
            AlertDialog.Builder b = new L.Builder(this).setTitle("Özellikler").setMessage(sb)
                    .setPositiveButton("Tamam", null);
            if (nodes.size() == 1 && !nodes.get(0).dir) {
                b.setNeutralButton("Hash", (d, w) -> checksum(nodes.get(0)));
            }
            b.show();
        });
    }

    private void selectAll() {
        Pane p = panes[active];
        TNode c = p.current;
        TNode dir = c == null ? null : c.kind == K_FILE ? c.parent : c;
        if (dir == null || !dir.expanded) {
            toast("Önce bir klasör açın");
            return;
        }
        boolean all = true;
        for (TNode k : dir.children) if (k.fileish() && !p.selected.contains(k)) all = false;
        for (TNode k : dir.children) {
            if (!k.fileish()) continue;
            if (all) p.selected.remove(k); else p.selected.add(k);
        }
        p.refresh();
    }

    private void addFavorite() {
        VNode d = dirOf(panes[active].current);
        if (d == null || !(d.fs instanceof LocalFs)) {
            toast("Telefon belleğinde bir klasöre dokunun");
            return;
        }
        List<String> favs = favorites();
        if (favs.contains(d.path)) {
            favs.remove(d.path);
            toast("Sık kullanılanlardan çıkarıldı");
        } else {
            favs.add(d.path);
            toast("Sık kullanılanlara eklendi");
        }
        StringBuilder sb = new StringBuilder();
        for (String f : favs) sb.append(f).append('\n');
        prefs.edit().putString("favorites", sb.toString()).apply();
        for (Pane p : panes) {
            for (TNode r : p.roots) if ("fav".equals(r.key) && r.expanded) expand(p, r);
        }
    }

    private List<String> favorites() {
        String s = prefs.getString("favorites", "");
        List<String> out = new ArrayList<>();
        for (String x : s.split("\n")) if (!x.trim().isEmpty()) out.add(x);
        return out;
    }

    // ---------------------------------------------------------------- arama / sıralama / menü

    // ---------------------------------------------------------------- temizlik

    /** Dahili depolamayı tarar; silinebilecekleri gruplar halinde gösterir (kendisi bir şey silmez). */
    private void runCleanup() {
        if (!hasStorageAccess()) {
            toast("Dosya erişim izni gerekli");
            return;
        }
        final Pane p = panes[active];
        final List<File> empty = new ArrayList<>();
        final List<List<File>> dups = new ArrayList<>();
        final List<File> thumbs = new ArrayList<>();
        final List<File> apks = new ArrayList<>();
        final List<File> oldDl = new ArrayList<>();
        final List<File> big = new ArrayList<>();
        runOp("Temizlik taraması", (pr, c) -> {
            File root = internal.rootFile();
            Map<Long, List<File>> bySize = new HashMap<>();
            long now = System.currentTimeMillis();
            String dl = new File(root, "Download").getAbsolutePath() + "/";
            java.util.ArrayDeque<File> stack = new java.util.ArrayDeque<>();
            stack.push(root);
            int seen = 0;
            while (!stack.isEmpty()) {
                if (c.isCancelled()) throw new DiskOps.CancelledException();
                File d = stack.pop();
                String dp = d.getAbsolutePath();
                if (dp.endsWith("/Android/data") || dp.endsWith("/Android/obb") || d.getName().equals(TRASH)) continue;
                File[] kids = d.listFiles();
                if (kids == null) continue;
                if (kids.length == 0 && !d.equals(root)) {
                    empty.add(d);
                    continue;
                }
                for (File f : kids) {
                    if (f.isDirectory()) {
                        if (f.getName().equals(".thumbnails")) {
                            File[] t = f.listFiles();
                            if (t != null) for (File x : t) if (x.isFile()) thumbs.add(x);
                            continue;
                        }
                        stack.push(f);
                        continue;
                    }
                    if (++seen % 500 == 0) status(L.t("Taranıyor: ") + seen);
                    long len = f.length();
                    String name = f.getName().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".apk")) apks.add(f);
                    if (f.getAbsolutePath().startsWith(dl) && now - f.lastModified() > 90L * 86400_000L) oldDl.add(f);
                    if (len >= 500L << 20) big.add(f);
                    if (len >= 64 * 1024) bySize.computeIfAbsent(len, k -> new ArrayList<>()).add(f);
                }
            }
            // yinelenenler: aynı boyut → baş+son 64 KB özeti → (≤256 MB ise) tam MD5
            int groups = 0;
            for (List<File> same : bySize.values()) {
                if (same.size() < 2) continue;
                if (c.isCancelled()) throw new DiskOps.CancelledException();
                Map<String, List<File>> byQuick = new HashMap<>();
                for (File f : same) {
                    String h = quickHash(f, false);
                    if (h != null) byQuick.computeIfAbsent(h, k -> new ArrayList<>()).add(f);
                }
                for (List<File> q : byQuick.values()) {
                    if (q.size() < 2) continue;
                    if (q.get(0).length() <= 256L << 20) {
                        Map<String, List<File>> byFull = new HashMap<>();
                        for (File f : q) {
                            String h = quickHash(f, true);
                            if (h != null) byFull.computeIfAbsent(h, k -> new ArrayList<>()).add(f);
                        }
                        for (List<File> fl : byFull.values()) if (fl.size() > 1) dups.add(fl);
                    } else {
                        dups.add(q);
                    }
                    if (++groups % 20 == 0) status(L.t("Yinelenenler karşılaştırılıyor: ") + groups);
                }
            }
            // kurulu APK'lar: aynı ya da daha yeni sürümü yüklü olanlar
            android.content.pm.PackageManager pm = getPackageManager();
            for (int i = apks.size() - 1; i >= 0; i--) {
                boolean installed = false;
                try {
                    android.content.pm.PackageInfo ai = pm.getPackageArchiveInfo(apks.get(i).getAbsolutePath(), 0);
                    if (ai != null) {
                        android.content.pm.PackageInfo ii = pm.getPackageInfo(ai.packageName, 0);
                        long av = Build.VERSION.SDK_INT >= 28 ? ai.getLongVersionCode() : ai.versionCode;
                        long iv = Build.VERSION.SDK_INT >= 28 ? ii.getLongVersionCode() : ii.versionCode;
                        installed = iv >= av;
                    }
                } catch (Exception ignored) {
                }
                if (!installed) apks.remove(i);
            }
            return null;
        }, () -> {
            TNode g = special("clean", K_GROUP, R.drawable.ic_t_analysis, "Temizlik sonuçları",
                    L.t("Gruba basılı tut: hepsini işaretle • sonra Sil"));
            g.temp = true;
            g.expanded = true;
            g.onLong = () -> {
                for (Pane q : panes) {
                    q.roots.remove(g);
                    q.refresh();
                }
            };
            long dupBytes = 0;
            List<File> dupExtra = new ArrayList<>();
            for (List<File> grp : dups) {
                grp.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
                for (int i = 1; i < grp.size(); i++) {
                    dupExtra.add(grp.get(i));
                    dupBytes += grp.get(i).length();
                }
            }
            addCleanGroup(p, g, "dup", "Yinelenen dosyalar (en eskisi hariç)", dupExtra, R.drawable.ic_t_copy);
            addCleanGroup(p, g, "apk", "Zaten kurulu APK dosyaları", apks, R.drawable.ic_file_apk);
            addCleanGroup(p, g, "thumb", "Küçük resim önbelleği (.thumbnails)", thumbs, R.drawable.ic_file_image);
            addCleanGroup(p, g, "old", "90 günden eski indirilenler", oldDl, R.drawable.ic_clock);
            addCleanGroup(p, g, "big", "Çok büyük dosyalar (500 MB+)", big, R.drawable.ic_t_analysis);
            addCleanGroup(p, g, "empty", "Boş klasörler", empty, R.drawable.ic_folder);
            if (g.children.isEmpty()) {
                snack(L.t("Temizlenecek bir şey bulunamadı"), null, null);
                return;
            }
            addTempGroup(p, g);
            if (dupBytes > 0) snack(L.t("Yinelenen dosyalar") + ": " + DiskOps.sizeText(dupBytes), null, null);
        });
    }

    private void addCleanGroup(final Pane p, final TNode root, String key, String title, List<File> files, int icon) {
        if (files.isEmpty()) return;
        long total = 0;
        for (File f : files) total += f.length();
        final TNode g = special("clean:" + key, K_GROUP, icon, title,
                files.size() + " • " + DiskOps.sizeText(total));
        g.parent = root;
        g.depth = 1;
        for (File f : files) {
            TNode t = fileNode(g, fsFor(f).node(f));
            t.path = f.getParent();
            g.children.add(t);
        }
        g.onLong = () -> {
            for (TNode k : g.children) if (k.fileish()) p.selected.add(k);
            if (!g.expanded) {
                g.expanded = true;
            }
            p.current = g;
            p.refresh();
            snack(g.children.size() + " " + L.t("öğe işaretlendi; Sil ile çöp kutusuna atabilirsiniz"), null, null);
        };
        root.children.add(g);
    }

    /** full=false: boyut + ilk/son 64 KB özeti; full=true: tam MD5. */
    private static String quickHash(File f, boolean full) {
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r")) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] buf = new byte[65536];
            long len = raf.length();
            if (full) {
                int n;
                while ((n = raf.read(buf)) > 0) md.update(buf, 0, n);
            } else {
                int n = raf.read(buf);
                if (n > 0) md.update(buf, 0, n);
                if (len > 131072) {
                    raf.seek(len - 65536);
                    n = raf.read(buf);
                    if (n > 0) md.update(buf, 0, n);
                }
                md.update(Long.toString(len).getBytes());
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void addTempGroup(Pane p, TNode g) {
        for (int i = p.roots.size() - 1; i >= 0; i--) {
            if (p.roots.get(i).temp && g.key.equals(p.roots.get(i).key)) p.roots.remove(i);
        }
        int at = 0;
        while (at < p.roots.size() && "perm".equals(p.roots.get(at).key)) at++;
        p.roots.add(at, g);
        p.current = g;
        p.refresh();
        p.scrollTo(at);
    }

    private void askSearch() {
        final Pane p = panes[active];
        VNode d = dirOf(p.current);
        final VNode where = d != null ? d : internal.root();
        final EditText e = input("", "Dosya adı (bir kısmı)");
        final String[] typeKeys = {"", "img", "vid", "aud", "doc", "arc", "apk"};
        String[] typeNames = {"Hepsi", "Resim", "Video", "Ses", "Belge", "Arşiv", "APK"};
        final int[] type = {0};
        final int[] minSize = {0};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(padded(e));
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        final LinearLayout chips = new LinearLayout(this);
        chips.setPadding(dp(16), dp(4), dp(16), dp(4));
        hs.addView(chips);
        final List<TextView> chipViews = new ArrayList<>();
        for (int i = 0; i < typeNames.length; i++) {
            final int fi = i;
            TextView c = label(typeNames[i], 13, TEXT);
            c.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = dp(6);
            chips.addView(c, clp);
            chipViews.add(c);
            c.setOnClickListener(v -> {
                type[0] = fi;
                for (int k = 0; k < chipViews.size(); k++) {
                    chipViews.get(k).setBackground(round(k == fi ? SELECT : Color.TRANSPARENT, Theme.OUTLINE, dp(1), dp(16)));
                }
            });
            c.setBackground(round(i == 0 ? SELECT : Color.TRANSPARENT, Theme.OUTLINE, dp(1), dp(16)));
        }
        box.addView(hs);
        final android.widget.CheckBox big = new android.widget.CheckBox(this);
        big.setText(L.t("Yalnız 10 MB'tan büyük"));
        big.setTextColor(TEXT);
        big.setPadding(dp(4), 0, 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = dp(16);
        box.addView(big, blp);
        final boolean indexable = where.fs instanceof LocalFs && hasStorageAccess();
        final android.widget.CheckBox fast = new android.widget.CheckBox(this);
        fast.setText(L.t("Hızlı arama (dizinden; gizli/yeni dosyalar çıkmayabilir)"));
        fast.setTextColor(TEXT);
        fast.setChecked(indexable && prefs.getBoolean("fastSearch", true));
        if (indexable) box.addView(fast, blp);
        focusInput(null, e, -1);
        new L.Builder(this).setTitle("Ara: " + where.name).setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Ara", (dd, w) -> {
                    final String q = e.getText().toString().trim();
                    final String tk = typeKeys[type[0]];
                    if (q.isEmpty() && tk.isEmpty() && !big.isChecked()) return;
                    final long min = big.isChecked() ? 10L << 20 : 0;
                    final boolean useIndex = indexable && fast.isChecked();
                    if (indexable) prefs.edit().putBoolean("fastSearch", fast.isChecked()).apply();
                    final List<VNode> found = new ArrayList<>();
                    runOp("Aranıyor", (pr, c) -> {
                        if (useIndex) {
                            found.addAll(indexSearch(where, q, tk, min));
                        } else {
                            for (VNode v : new FileOps(pr, c, this::status).search(where, q, 3000)) {
                                if (found.size() >= 1000) break;
                                if (matchType(v, tk) && (min == 0 || v.size >= min)) found.add(v);
                            }
                        }
                        return found.isEmpty() ? "Bulunamadı" : null;
                    }, () -> {
                        if (found.isEmpty()) return;
                        TNode g = special("search", K_GROUP, R.drawable.ic_search_file,
                                "Arama: \"" + (q.isEmpty() ? "*" : q) + "\"", found.size() + " sonuç • uzun bas: kapat");
                        g.temp = true;
                        g.expanded = true;
                        for (VNode n : found) {
                            TNode t = fileNode(g, n);
                            t.path = n.parent != null ? n.parent.path : null;
                            g.children.add(t);
                        }
                        addTempGroup(p, g);
                    });
                }).show();
    }

    private boolean matchType(VNode v, String t) {
        if (t.isEmpty()) return true;
        if (v.dir) return false;
        String e = v.ext();
        switch (t) {
            case "img": return IMAGES.contains(e);
            case "vid": return VIDEO.contains(e);
            case "aud": return AUDIO.contains(e);
            case "doc": return DOC_ALL.contains(e);
            case "arc": return ARCHIVES.contains(e) || e.equals("rar") || e.equals("iso");
            case "apk": return e.equals("apk") || e.equals("apks") || e.equals("xapk");
            default: return true;
        }
    }

    /** MediaStore dizininden anında arama (yerel depolama). */
    private List<VNode> indexSearch(VNode where, String q, String type, long min) {
        List<VNode> out = new ArrayList<>();
        File base = where.fs.localFile(where);
        if (base == null) return out;
        List<String> args = new ArrayList<>();
        StringBuilder sel = new StringBuilder(MediaStore.Files.FileColumns.DATA + " LIKE ?");
        args.add(base.getAbsolutePath() + "/%");
        if (!q.isEmpty()) {
            sel.append(" AND ").append(MediaStore.Files.FileColumns.DISPLAY_NAME).append(" LIKE ?");
            args.add("%" + q + "%");
        }
        if (min > 0) sel.append(" AND ").append(MediaStore.Files.FileColumns.SIZE).append(" >= ").append(min);
        if (!type.isEmpty()) {
            List<String> targs = new ArrayList<>();
            String[] tq = catQuery(type, targs);
            if (tq != null) {
                sel.append(" AND ").append(tq[0]);
                args.addAll(targs);
            }
        }
        LocalFs lfs = (LocalFs) where.fs;
        boolean hidden = prefs.getBoolean("hidden", false);
        try (Cursor cur = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                new String[]{MediaStore.Files.FileColumns.DATA}, sel.toString(), args.toArray(new String[0]),
                MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC")) {
            if (cur == null) return out;
            while (cur.moveToNext() && out.size() < 1000) {
                String path = cur.getString(0);
                if (path == null) continue;
                if (!hidden && path.contains("/.")) continue;
                File f = new File(path);
                if (!f.exists()) continue;
                out.add(lfs.node(f));
            }
        } catch (RuntimeException ignored) {
        }
        return out;
    }

    /** X-plore tarzı sıralama penceresi: seçim anında uygulanır, pencere açık kalır. */
    private void askSort() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final List<Runnable> sync = new ArrayList<>();
        sortHeader(box, "Sıralama");
        String[][] main = {{"name", "İsim"}, {"size", "Boyut"}, {"type", "Uzantı"}, {"date", "Tarih"}};
        for (String[] o : main) sortRadio(box, sync, "sort", "name", o[0], o[1]);
        sortLine(box);
        sortCheck(box, sync, "desc", false, "Tersine çevir");
        sortHeader(box, "Medya sıralama");
        String[][] med = {{"def", "Varsayılan"}, {"old", "Zamana göre (önce eski)"}, {"new", "Zamana göre (önce yeni)"}};
        for (String[] o : med) sortRadio(box, sync, "mediaSort", "def", o[0], o[1]);
        sortHeader(box, "Müzik");
        sortCheck(box, sync, "musicMeta", false, "Müziği üst veriye göre sırala");
        sortHeader(box, "Klasörlere göre sıralama");
        String[][] dir = {{"name", "İsim"}, {"old", "Zamana göre (önce eski)"}, {"new", "Zamana göre (önce yeni)"}};
        for (String[] o : dir) sortRadio(box, sync, "dirSort", "name", o[0], o[1]);
        sortLine(box);
        sortCheck(box, sync, "foldersFirst", true, "Klasörler önce");
        for (Runnable r : sync) r.run();
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new L.Builder(this).setView(sv).setPositiveButton("Kapat", null).show();
    }

    private void sortHeader(LinearLayout box, String t) {
        TextView h = label(L.t(t), 15, MUTED);
        h.setPadding(dp(20), dp(10), dp(20), dp(10));
        h.setBackgroundColor(Theme.alpha(Theme.TXT, 0x10));
        box.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void sortLine(LinearLayout box) {
        View v = new View(this);
        v.setBackgroundColor(Theme.alpha(Theme.TXT, 0x22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.leftMargin = lp.rightMargin = dp(16);
        box.addView(v, lp);
    }

    /** Solda yazı, sağda işaret; işaret TextView'ını döndürür. */
    private TextView sortRow(LinearLayout box, String text, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(20), dp(6), dp(20), dp(6));
        row.setOnClickListener(click);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true))
            row.setBackgroundResource(tv.resourceId);
        TextView t = label(L.t(text), 18, TEXT);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView m = label("", 24, MUTED);
        m.setGravity(Gravity.CENTER);
        row.addView(m, new LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return m;
    }

    private void setMark(TextView m, boolean on, boolean radio) {
        m.setText(radio ? (on ? "◉" : "○") : (on ? "☑" : "☐"));
        m.setTextColor(on ? ACCENT : MUTED);
    }

    private void sortRadio(LinearLayout box, List<Runnable> sync, final String key, final String def,
                           final String val, String text) {
        final TextView t = sortRow(box, text, v -> {
            prefs.edit().putString(key, val).apply();
            for (Runnable x : sync) x.run();
            reloadAll();
        });
        sync.add(() -> setMark(t, val.equals(prefs.getString(key, def)), true));
    }

    private void sortCheck(LinearLayout box, List<Runnable> sync, final String key, final boolean def, String text) {
        final TextView t = sortRow(box, text, v -> {
            prefs.edit().putBoolean(key, !prefs.getBoolean(key, def)).apply();
            for (Runnable x : sync) x.run();
            reloadAll();
        });
        sync.add(() -> setMark(t, prefs.getBoolean(key, def), false));
    }

    private float fontScale() {
        return Theme.SCALE;
    }

    private int rowHeightDp() {
        switch (prefs.getInt("rowHeight", 1)) {
            case 0: return 34;
            case 2: return 50;
            default: return 40;
        }
    }

    /** Görünüm ve davranış ayarları. */
    private void showSettings() {
        final String[][] toggles = {
                {"hidden", "Gizli dosyaları göster", "0"},
                {"foldersFirst", "Klasörler önce", "1"},
                {"thumbs", "Küçük resimler", "1"},
                {"guides", "Ağaç çizgileri", "1"},
                {"toolLabels", "Araç çubuğu yazıları", "1"},
                {"contextTools", "Araçlar seçime göre değişsin", "0"},
                {"sheetMenu", "Basılı tutma menüsü alttan açılsın", "0"},
                {"verifyCopy", "Kopyalamada asılla karşılaştır (güvenli, biraz yavaş)", "1"},
                {"restoreLast", "Açılışta son klasörler", "1"},
                {"confirmExit", "Çıkarken onay sor", "0"},
                {"trash", "Silerken çöp kutusu kullan", "1"},
                {"fullscreen", "Tam ekran", "0"},
        };
        final String[][] choices = {
                {"rowHeight", "Satır yüksekliği", "Sıkı", "Normal", "Geniş"},
                {"vaultLock", "Kasa otomatik kilit (uygulamadan çıkınca)", "1 dk", "5 dk", "Kapalı"},
        };
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(8), dp(18), dp(8));
        sv.addView(col);
        final int[] choice = new int[choices.length];
        for (int i = 0; i < choices.length; i++) {
            final int ci = i;
            choice[i] = prefs.getInt(choices[i][0], 1);
            col.addView(label(choices[i][1], 13, MUTED));
            final LinearLayout seg = new LinearLayout(this);
            seg.setPadding(0, dp(6), 0, dp(12));
            final List<TextView> btns = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                final int kk = k;
                TextView b = label(choices[i][2 + k], 14, TEXT);
                b.setGravity(Gravity.CENTER);
                b.setPadding(0, dp(8), 0, dp(8));
                btns.add(b);
                b.setOnClickListener(v -> {
                    choice[ci] = kk;
                    for (int m = 0; m < btns.size(); m++) {
                        btns.get(m).setBackground(round(m == kk ? CHIP : FIELD, 0, 0, dp(6)));
                    }
                });
                b.setBackground(round(k == choice[i] ? CHIP : FIELD, 0, 0, dp(6)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                if (k > 0) lp.leftMargin = dp(6);
                seg.addView(b, lp);
            }
            col.addView(seg);
        }
        // Dil seçimi
        final String[] langPick = {prefs.getString("lang", "")};
        final TextView langRow = label("", 15, TEXT);
        langRow.setCompoundDrawablePadding(dp(14));
        android.graphics.drawable.Drawable lic = getDrawable(R.drawable.ic_language);
        if (lic != null) {
            lic.setBounds(0, 0, dp(26), dp(26));
            langRow.setCompoundDrawables(lic, null, null, null);
        }
        langRow.setGravity(Gravity.CENTER_VERTICAL);
        final Runnable langText = () -> {
            String name = L.t("Sistem dili");
            for (String[] l : L.LANGS) if (l[0].equals(langPick[0])) name = l[1];
            langRow.setText(L.t("Dil") + ":  " + name);
        };
        langText.run();
        langRow.setPadding(0, dp(12), 0, dp(12));
        langRow.setOnClickListener(v -> {
            String[] names = new String[L.LANGS.length + 1];
            names[0] = L.t("Sistem dili");
            for (int i = 0; i < L.LANGS.length; i++) names[i + 1] = L.LANGS[i][1];
            new AlertDialog.Builder(this).setTitle(L.t("Dil")).setItems(names, (d, w) -> {
                langPick[0] = w == 0 ? "" : L.LANGS[w - 1][0];
                langText.run();
            }).show();
        });
        col.addView(langRow, 0);
        String[] tn = {L.t("tema:Sistem"), L.t("tema:Açık"), L.t("tema:Koyu")};
        for (int i = 0; i < tn.length; i++) if (tn[i].startsWith("tema:")) tn[i] = tn[i].substring(5);
        int ti = Math.max(0, Math.min(2, Theme.prefs(this).getInt("tema", Theme.DEF_TEMA)));
        int ri = Math.max(0, Math.min(Theme.SWATCHES.length - 1, Theme.prefs(this).getInt("renk", Theme.DEF_RENK)));
        final TextView look = label(L.t("Görünüm") + "\n" + tn[ti] + "  •  " + L.t(Theme.GLASS ? "Cam" : "Düz")
                + "  •  " + L.t(Theme.SWATCHES[ri][0]) + "   ›", 15, TEXT);
        look.setCompoundDrawablePadding(dp(14));
        android.graphics.drawable.Drawable pic = getDrawable(R.drawable.ic_palette);
        if (pic != null) {
            pic.setBounds(0, 0, dp(26), dp(26));
            look.setCompoundDrawables(pic, null, null, null);
        }
        look.setGravity(Gravity.CENTER_VERTICAL);
        look.setPadding(dp(10), dp(12), dp(10), dp(12));
        look.setBackground(round(Theme.alpha(Theme.ACCENT, 0x22), Theme.ACCENT, dp(1), dp(12)));
        col.addView(look, 0);
        final TextView kopru = label(L.t("Claude Köprüsü") + "\n" + L.t("Telefonda Claude'un komutlarını uygular") + "   ›", 15, TEXT);
        kopru.setCompoundDrawablePadding(dp(14));
        android.graphics.drawable.Drawable kic = getDrawable(R.drawable.ic_cloud);
        if (kic != null) {
            kic = kic.mutate();
            kic.setBounds(0, 0, dp(26), dp(26));
            kic.setTint(Theme.ACCENT);
            kopru.setCompoundDrawables(kic, null, null, null);
        }
        kopru.setGravity(Gravity.CENTER_VERTICAL);
        kopru.setPadding(dp(10), dp(12), dp(10), dp(12));
        kopru.setBackground(round(Theme.alpha(Theme.ACCENT, 0x22), Theme.ACCENT, dp(1), dp(12)));
        LinearLayout.LayoutParams kopruLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kopruLp.topMargin = dp(10);
        col.addView(kopru, 1, kopruLp);
        final android.widget.Switch[] sw = new android.widget.Switch[toggles.length];
        for (int i = 0; i < toggles.length; i++) {
            sw[i] = new android.widget.Switch(this);
            sw[i].setText(L.t(toggles[i][1]));
            sw[i].setTextColor(TEXT);
            sw[i].setTextSize(15);
            sw[i].setPadding(0, dp(10), 0, dp(10));
            sw[i].setChecked(prefs.getBoolean(toggles[i][0], "1".equals(toggles[i][2])));
            col.addView(sw[i]);
        }
        final AlertDialog[] settingsDlg = new AlertDialog[1];
        look.setOnClickListener(v -> {
            if (settingsDlg[0] != null) settingsDlg[0].dismiss();
            startActivity(new Intent(this, AppearanceActivity.class));
        });
        kopru.setOnClickListener(v -> {
            if (settingsDlg[0] != null) settingsDlg[0].dismiss();
            startActivity(new Intent(this, KopruActivity.class));
        });
        settingsDlg[0] = new L.Builder(this).setTitle("Ayarlar").setView(sv)
                .setPositiveButton("Kaydet", (d, w) -> {
                    SharedPreferences.Editor e = prefs.edit();
                    boolean reload = false, restart = false;
                    for (int i = 0; i < toggles.length; i++) {
                        boolean old = prefs.getBoolean(toggles[i][0], "1".equals(toggles[i][2]));
                        if (old != sw[i].isChecked()) {
                            if (toggles[i][0].equals("hidden") || toggles[i][0].equals("foldersFirst")) reload = true;
                            if (toggles[i][0].equals("fullscreen") || toggles[i][0].equals("toolLabels") || toggles[i][0].equals("contextTools")) restart = true;
                        }
                        e.putBoolean(toggles[i][0], sw[i].isChecked());
                    }
                    for (int i = 0; i < choices.length; i++) e.putInt(choices[i][0], choice[i]);
                    if (!langPick[0].equals(prefs.getString("lang", ""))) restart = true;
                    e.putString("lang", langPick[0]);
                    e.apply();
                    if (restart) L.init(this);
                    if (restart) {
                        recreate();
                        return;
                    }
                    for (Pane p : panes) {
                        p.list.getRecycledViewPool().clear();
                        p.list.setAdapter(null);
                        p.list.setAdapter(p.adapter);
                    }
                    if (reload) reloadAll();
                })
                .setNegativeButton("Vazgeç", null).show();
    }

    private void showMenu() {
        final boolean hidden = prefs.getBoolean("hidden", false);
        String[] opts = {
                "Ayarlar",
                clip.isEmpty() ? "Pano boş" : "Yapıştır (" + clip.size() + " öğe)",
                "Panelleri değiştir",
                "WiFi dosya paylaşımı",
                "USB kart araçları",
                "Önbelleği temizle",
                "İşlemler (geçmiş, yarıda kalanlar)",
                "Hakkında"
        };
        new L.Builder(this).setItems(opts, (d, w) -> {
            switch (w) {
                case 0:
                    showSettings();
                    break;
                case 1: {
                    VNode dir = dirOf(panes[active].current);
                    if (clip.isEmpty()) toast("Pano boş: bir öğeye uzun basıp \"Panoya kopyala\" seçin");
                    else if (dir == null || !dir.fs.writable()) toast("Önce yazılabilir bir klasöre dokunun");
                    else paste(dir);
                    break;
                }
                case 2:
                    setActive(1 - active);
                    break;
                case 3:
                    toggleWifi();
                    break;
                case 4:
                    openTools();
                    break;
                case 5:
                    clearOpenCache();
                    thumbCache.evictAll();
                    toast("Önbellek temizlendi");
                    break;
                case 6:
                    showOps();
                    break;
                default:
                    new L.Builder(this).setTitle(getString(R.string.app_name))
                            .setMessage("İki panelli dosya yöneticisi ve USB kart araçları.\n\n"
                                    + "Açık kaynak bileşenler: ntfs-3g (GPL-2.0), Rufus/ms-sys "
                                    + "(GPL), Apache Commons Compress ve Net (Apache-2.0), "
                                    + "XZ for Java (0BSD), NanoHTTPD (BSD), AndroidX (Apache-2.0).")
                            .setPositiveButton("Tamam", null).show();
            }
        }).show();
    }

    // ---------------------------------------------------------------- USB

    private void openUsb() {
        if (!usb.ensurePermission()) {
            if (usb.device() == null) toast("Kart okuyucu bulunamadı");
            return;
        }
        runOp("USB kart açılıyor", (pr, c) -> {
            usb.open();
            return usb.volumes().isEmpty() ? (usb.error() != null ? usb.error()
                    : "Kartta açılabilen bölüm yok") : null;
        }, () -> {
            refreshRoots();
            Pane p = panes[active];
            for (TNode r : p.roots) {
                if (r.key != null && r.key.startsWith("usbv") && !r.expanded) {
                    p.current = r;
                    expand(p, r);
                    break;
                }
            }
        });
    }

    private void openTools() {
        launchTool(null);
    }

    private void launchTool(String tool) {
        try {
            io.submit(() -> usb.close()).get(3, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // bağlantı kapanmadıysa araçlar ekranı "Yenile" ile yeniden dener
        }
        refreshRoots();
        Intent i = new Intent(this, MainActivity.class);
        if (tool != null) i.putExtra("tool", tool);
        startActivity(i);
    }

    // ---------------------------------------------------------------- son dosyalar

    // ---------------------------------------------------------------- kategoriler

    private static final String[][] CATS = {
            {"img", "Resimler"}, {"vid", "Videolar"}, {"aud", "Müzik ve sesler"}, {"doc", "Belgeler"},
            {"arc", "Arşivler"}, {"apk", "APK dosyaları"}, {"dl", "İndirilenler"}, {"big", "Büyük dosyalar (100 MB+)"},
            {"shot", "Ekran görüntüleri"}, {"wa", "WhatsApp / Telegram"},
    };

    private static final Set<String> DOC_ALL = set("pdf", "doc", "docx", "odt", "rtf", "txt", "xls", "xlsx", "ods",
            "csv", "ppt", "pptx", "odp", "epub", "md", "html", "htm");

    private int catIcon(String t) {
        switch (t) {
            case "img": case "shot": return R.drawable.ic_file_image;
            case "vid": return R.drawable.ic_file_video;
            case "aud": return R.drawable.ic_file_audio;
            case "arc": return R.drawable.ic_file_archive;
            case "apk": return R.drawable.ic_file_apk;
            case "doc": return R.drawable.ic_file_doc;
            default: return R.drawable.ic_meta_folder;
        }
    }

    /** MediaStore sorgusu: seçim + argümanlar. */
    private String[] catQuery(String t, List<String> args) {
        String root = internal.rootFile().getAbsolutePath();
        String data = MediaStore.Files.FileColumns.DATA;
        String mt = MediaStore.Files.FileColumns.MEDIA_TYPE;
        String sel;
        String order = MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC";
        switch (t) {
            case "img":
                sel = mt + "=" + MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE;
                break;
            case "vid":
                sel = mt + "=" + MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO;
                break;
            case "aud":
                sel = mt + "=" + MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO;
                break;
            case "doc": {
                StringBuilder sb = new StringBuilder("(");
                for (String e : DOC_ALL) {
                    if (sb.length() > 1) sb.append(" OR ");
                    sb.append(data).append(" LIKE ?");
                    args.add("%." + e);
                }
                sel = sb.append(")").toString();
                break;
            }
            case "arc": {
                StringBuilder sb = new StringBuilder("(");
                for (String e : new String[]{"zip", "rar", "7z", "tar", "gz", "tgz", "xz", "bz2", "iso"}) {
                    if (sb.length() > 1) sb.append(" OR ");
                    sb.append(data).append(" LIKE ?");
                    args.add("%." + e);
                }
                sel = sb.append(")").toString();
                break;
            }
            case "apk":
                sel = "(" + data + " LIKE ? OR " + data + " LIKE ? OR " + data + " LIKE ?)";
                args.add("%.apk");
                args.add("%.apks");
                args.add("%.xapk");
                break;
            case "dl":
                sel = data + " LIKE ?";
                args.add(root + "/Download/%");
                break;
            case "big":
                sel = MediaStore.Files.FileColumns.SIZE + " > " + (100L << 20);
                order = MediaStore.Files.FileColumns.SIZE + " DESC";
                break;
            case "shot":
                sel = "(" + data + " LIKE ? OR " + data + " LIKE ?)";
                args.add("%/Screenshots/%");
                args.add("%/Screenshot%");
                break;
            case "wa":
                sel = "(" + data + " LIKE ? OR " + data + " LIKE ?)";
                args.add("%/WhatsApp/%");
                args.add("%/Telegram/%");
                break;
            default:
                return null;
        }
        return new String[]{sel, order};
    }

    private List<TNode> catGroups(TNode parent) {
        List<TNode> out = new ArrayList<>();
        if (!hasStorageAccess()) {
            out.add(info(parent, "Dosya erişim izni gerekli", "error"));
            return out;
        }
        for (String[] c : CATS) {
            List<String> args = new ArrayList<>();
            String[] q = catQuery(c[0], args);
            long count = 0, size = 0;
            try (Cursor cur = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                    new String[]{"COUNT(*)", "SUM(" + MediaStore.Files.FileColumns.SIZE + ")"},
                    q[0], args.toArray(new String[0]), null)) {
                if (cur != null && cur.moveToFirst()) {
                    count = cur.getLong(0);
                    size = cur.getLong(1);
                }
            } catch (RuntimeException e) {
                // bazı sürümler COUNT(*) projeksiyonunu reddeder; sayısız göster
                count = -1;
            }
            TNode g = special("cat:" + c[0], K_GROUP, catIcon(c[0]), c[1],
                    count < 0 ? null : count + " " + L.t("dosya") + " • " + DiskOps.sizeText(size));
            g.parent = parent;
            g.depth = parent.depth + 1;
            out.add(g);
        }
        return out;
    }

    private List<TNode> catChildren(TNode parent, String type) {
        List<TNode> out = new ArrayList<>();
        if (!hasStorageAccess()) {
            out.add(info(parent, "Dosya erişim izni gerekli", "error"));
            return out;
        }
        List<String> args = new ArrayList<>();
        String[] q = catQuery(type, args);
        if (q == null) return out;
        boolean hidden = prefs.getBoolean("hidden", false);
        try (Cursor cur = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                new String[]{MediaStore.Files.FileColumns.DATA}, q[0], args.toArray(new String[0]), q[1])) {
            if (cur == null) return out;
            while (cur.moveToNext() && out.size() < 1000) {
                String path = cur.getString(0);
                if (path == null) continue;
                File f = new File(path);
                if (!f.isFile()) continue;
                if (!hidden && (f.getName().startsWith(".") || path.contains("/.") || path.contains("/" + TRASH + "/"))) continue;
                LocalFs fs = internal;
                for (LocalFs v : otherVolumes) if (path.startsWith(v.rootFile().getAbsolutePath() + "/")) fs = v;
                TNode t = fileNode(parent, fs.node(f));
                t.path = f.getParent();
                out.add(t);
            }
        } catch (RuntimeException ignored) {
        }
        if (out.size() >= 1000) out.add(info(parent, L.t("İlk 1000 dosya gösteriliyor"), "more"));
        return out;
    }

    private List<TNode> recentChildren(TNode parent) {
        List<TNode> out = new ArrayList<>();
        if (!hasStorageAccess()) {
            out.add(info(parent, "Dosya erişim izni gerekli", "error"));
            return out;
        }
        String[] proj = {MediaStore.Files.FileColumns.DATA};
        try (Cursor cur = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                proj, null, null, MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC")) {
            if (cur == null) return out;
            String root = internal.rootFile().getAbsolutePath();
            while (cur.moveToNext() && out.size() < 200) {
                String path = cur.getString(0);
                if (path == null || !path.startsWith(root)) continue;
                File f = new File(path);
                if (!f.isFile() || f.getName().startsWith(".")) continue;
                TNode t = fileNode(parent, internal.node(f));
                t.path = f.getParent();
                out.add(t);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- disk analizi

    private void analyzeCurrent() {
        final Pane p = panes[active];
        final VNode dir = dirOf(p.current);
        if (dir == null) {
            toast("Önce bir klasöre dokunun");
            return;
        }
        final DiskMap.Node[] res = new DiskMap.Node[1];
        final boolean[] changed = {false};
        runOp("Disk analizi: " + dir.name, (pr, c) -> {
            if (dir.fs instanceof CardFs && usb.checkMedia()) {
                changed[0] = true;
                return null;
            }
            long free = dir.parent == null ? dir.fs.freeBytes() : -1;
            final int[] n = {0};
            res[0] = DiskMap.build(dir, free, name -> {
                if (c.isCancelled()) throw new DiskOps.CancelledException();
                if ((++n[0] & 15) == 0) status(L.t("İnceleniyor: ") + name);
            });
            return null;
        }, () -> {
            if (changed[0]) {
                onCardChanged();
                toast("Kart değişmiş; yeni kartta Disk analizine tekrar basın");
                return;
            }
            if (res[0] != null) showDiskMap(dir, res[0]);
        });
    }

    /** Tam ekran disk haritası. */
    private void showDiskMap(final VNode dir, final DiskMap.Node root) {
        final android.app.Dialog dlg = new android.app.Dialog(this, Theme.LIGHT ? android.R.style.Theme_Material_Light_NoActionBar
                : android.R.style.Theme_Black_NoTitleBar);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Theme.LIGHT ? 0xFFF3F4F8 : 0xFF2A2B2F);
        final TextView info = label("", 13, TEXT);
        info.setSingleLine(true);
        info.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.setPadding(dp(12), dp(8), dp(12), dp(8));
        info.setBackgroundColor(Theme.solidBar());
        final DiskMap.MapView[] mv = new DiskMap.MapView[1];
        final Runnable showInfo = () -> {
            DiskMap.Node n = mv[0].selected();
            if (n == null) return;
            long parent = n.parent != null ? n.parent.size : n.size;
            String pct = parent > 0 ? String.format(Locale.ROOT, "  •  %%%.1f", n.size * 100.0 / parent) : "";
            String name = n.type == DiskMap.T_FREE ? L.t("Boş") : n.name;
            info.setText(name + "  •  " + DiskOps.sizeText(n.size) + pct);
        };
        mv[0] = new DiskMap.MapView(this, root, new DiskMap.Listener() {
            @Override
            public void onSelect(DiskMap.Node n) {
                showInfo.run();
            }

            @Override
            public void onOpen(DiskMap.Node n) {
                File f = n.vnode == null ? null : n.vnode.fs.localFile(n.vnode);
                if (f == null) {
                    toast("Yalnız telefondaki dosyalar için");
                    return;
                }
                dlg.dismiss();
                startReveal(panes[active], n.vnode.dir ? f.getAbsolutePath() : f.getParent());
            }
        });
        col.addView(info);
        col.addView(mv[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Theme.solidBar());
        bar.setPadding(dp(6), dp(4), dp(6), dp(4));
        TextView close = label("✕", 20, TEXT);
        close.setPadding(dp(12), dp(6), dp(12), dp(6));
        close.setOnClickListener(v -> dlg.dismiss());
        TextView up = label("⤒ " + L.t("Üst klasör"), 14, TEXT);
        up.setPadding(dp(12), dp(6), dp(12), dp(6));
        up.setOnClickListener(v -> mv[0].zoomOut());
        TextView hint = label("Dokun: yakınlaş • İki parmak: büyüt • Uzun bas: klasörü aç", 11, MUTED);
        hint.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(close);
        bar.addView(up);
        bar.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        col.addView(bar);
        dlg.setContentView(col);
        dlg.setOnKeyListener((d, code, ev) -> {
            if (code == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP) {
                if (!mv[0].zoomOut()) d.dismiss();
                return true;
            }
            return code == android.view.KeyEvent.KEYCODE_BACK;
        });
        dlg.show();
        showInfo.run();
    }

    // ---------------------------------------------------------------- uygulama yöneticisi

    private List<TNode> appGroups(TNode parent) {
        List<TNode> out = new ArrayList<>();
        TNode u = special("apps:user", K_GROUP, R.drawable.ic_download, "Yüklü", null);
        TNode y = special("apps:sys", K_GROUP, R.drawable.ic_folder, "Sistem", null);
        for (TNode t : new TNode[]{u, y}) {
            t.parent = parent;
            t.depth = parent.depth + 1;
            out.add(t);
        }
        return out;
    }

    private List<TNode> appChildren(TNode parent, final boolean system) {
        PackageManager pm = getPackageManager();
        List<TNode> out = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        for (ApplicationInfo a : pm.getInstalledApplications(0)) {
            boolean sys = (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    && (a.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
            if (sys != system) continue;
            rows.add(new Object[]{String.valueOf(pm.getApplicationLabel(a)), a});
        }
        Collections.sort(rows, (x, y) -> ((String) x[0]).compareToIgnoreCase((String) y[0]));
        for (Object[] r : rows) {
            ApplicationInfo a = (ApplicationInfo) r[1];
            TNode t = new TNode();
            t.kind = K_APP;
            t.parent = parent;
            t.depth = parent.depth + 1;
            t.key = "app:" + a.packageName;
            t.title = (String) r[0];
            t.app = a;
            String ver = "";
            try {
                PackageInfo pi = pm.getPackageInfo(a.packageName, 0);
                ver = pi.versionName == null ? "" : pi.versionName;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            t.sub = a.packageName;
            t.right1 = ver.length() > 14 ? ver.substring(0, 14) : ver;
            t.right2 = a.sourceDir != null ? DiskOps.sizeText(new File(a.sourceDir).length()) : null;
            try {
                t.drawable = pm.getApplicationIcon(a);
            } catch (RuntimeException ignored) {
                t.icon = R.drawable.ic_file_apk;
            }
            out.add(t);
        }
        return out;
    }

    private void appMenu(final TNode it) {
        final ApplicationInfo a = it.app;
        new L.Builder(this)
                .setTitle(it.title)
                .setItems(new String[]{"Aç", "APK'yı yedekle (İndirilenler/APK)", "APK'yı paylaş",
                        "Uygulama bilgisi", "Kaldır"}, (d, w) -> {
                    switch (w) {
                        case 0: {
                            Intent i = getPackageManager().getLaunchIntentForPackage(a.packageName);
                            if (i != null) startActivity(i);
                            else toast("Bu uygulamanın açılacak ekranı yok");
                            break;
                        }
                        case 1:
                            backupApk(it, false);
                            break;
                        case 2:
                            backupApk(it, true);
                            break;
                        case 3:
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + a.packageName)));
                            break;
                        default:
                            startActivity(new Intent(Intent.ACTION_DELETE,
                                    Uri.parse("package:" + a.packageName)));
                    }
                }).show();
    }

    private void backupApk(final TNode it, final boolean share) {
        final ApplicationInfo a = it.app;
        final File[] out = new File[1];
        runOp("APK kopyalanıyor", (pr, c) -> {
            File src = new File(a.sourceDir);
            String name = (it.title + " " + a.packageName).replaceAll("[\\\\/:*?\"<>|]", "_") + ".apk";
            File dir = share ? new File(getCacheDir(), "acilan")
                    : new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "APK");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Klasör oluşturulamadı");
            LocalFs fs = new LocalFs("x", dir);
            try (InputStream in = new FileInputStream(src)) {
                VNode made = fs.create(fs.root(), name, in, src.length(), pr, c);
                out[0] = fs.localFile(made);
            }
            boolean split = a.splitSourceDirs != null && a.splitSourceDirs.length > 0;
            return share ? null : "Kaydedildi: İndirilenler/APK/" + out[0].getName()
                    + (split ? "\n(Bu uygulama parçalı APK kullanıyor; yalnızca ana parça kaydedildi)" : "");
        }, () -> {
            if (share && out[0] != null) {
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/vnd.android.package-archive")
                        .putExtra(Intent.EXTRA_STREAM, uriFor(out[0]))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(i, "APK paylaş"));
            }
        });
    }

    // ---------------------------------------------------------------- FTP

    private List<FtpFs.Server> ftpServers() {
        List<FtpFs.Server> out = new ArrayList<>();
        String s = prefs.getString("ftp", "");
        for (String line : s.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 6) continue;
            FtpFs.Server sv = new FtpFs.Server();
            sv.name = f[0];
            sv.host = f[1];
            try {
                sv.port = Integer.parseInt(f[2]);
            } catch (NumberFormatException e) {
                sv.port = 21;
            }
            sv.user = f[3];
            sv.pass = new String(Base64.decode(f[4], Base64.NO_WRAP));
            sv.path = f[5];
            if (f.length > 6 && !f[6].isEmpty()) sv.type = f[6];
            out.add(sv);
        }
        return out;
    }

    private void saveFtp(List<FtpFs.Server> list) {
        StringBuilder sb = new StringBuilder();
        for (FtpFs.Server s : list) {
            sb.append(s.name.replace("\t", " ")).append('\t').append(s.host.trim()).append('\t')
                    .append(s.port).append('\t').append(s.user.replace("\t", " ")).append('\t')
                    .append(Base64.encodeToString(s.pass.getBytes(), Base64.NO_WRAP)).append('\t')
                    .append(s.path.replace("\t", " ")).append('\t').append(s.type).append('\n');
        }
        prefs.edit().putString("ftp", sb.toString()).apply();
    }

    /** Ağ bölümleri: ftp (FTP+SFTP+telefonun FTP sunucusu), lan (SMB), web (WebDAV), wifi (telefonlar). */
    private List<TNode> netChildren(TNode parent, final String group) {
        List<TNode> out = new ArrayList<>();
        if (group.equals("ftp")) {
            TNode sv = special("ftp:server", K_ACTION, R.drawable.ic_ftp, "Sunucu",
                    ftpServer == null ? "Devre dışı"
                            : "ftp://" + WifiShare.address() + ":" + ftpServer.port + "   kullanıcı: kart   parola: " + ftpPass);
            sv.right2 = ftpServer == null ? "Kapalı" : "Açık";
            sv.action = this::toggleFtpServer;
            sv.parent = parent;
            sv.depth = parent.depth + 1;
            out.add(sv);
        } else if (group.equals("wifi")) {
            TNode sv = special("wifi:server", K_ACTION, R.drawable.ic_server, "Sunucu",
                    wifi == null ? "Devre dışı" : "http://" + WifiShare.address() + ":" + wifi.port + "   kod: " + wifiCode);
            sv.right2 = wifi == null ? "Kapalı" : "Açık";
            sv.action = this::toggleWifi;
            sv.parent = parent;
            sv.depth = parent.depth + 1;
            out.add(sv);
            TNode scan = special("wifi:scan", K_ACTION, R.drawable.ic_search_file, "Tara",
                    "Aynı WiFi'deki telefonları bul");
            scan.action = this::scanPhones;
            scan.parent = parent;
            scan.depth = parent.depth + 1;
            out.add(scan);
        }
        if (group.equals("lan") || group.equals("ftp")) {
            TNode sc = special(group + ":netscan", K_ACTION, R.drawable.ic_search_file, "Ağı tara",
                    group.equals("lan") ? "Aynı ağdaki bilgisayar ve NAS'ları bul" : "Aynı ağdaki FTP / SFTP sunucularını bul");
            sc.action = this::scanLan;
            sc.parent = parent;
            sc.depth = parent.depth + 1;
            out.add(sc);
        }
        final List<FtpFs.Server> list = ftpServers();
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            final FtpFs.Server s = list.get(i);
            String g = s.type.equals("smb") ? "lan" : s.type.equals("webdav") ? "web"
                    : s.type.equals("wifi") ? "wifi" : "ftp";
            if (!g.equals(group)) continue;
            Vfs fs = s.type.equals("smb") ? new SmbFs(s) : s.type.equals("sftp") ? new SftpFs(s)
                    : s.type.equals("webdav") ? new WebDavFs(s) : s.type.equals("wifi") ? new WifiFs(s)
                    : new FtpFs(s);
            TNode t = new TNode();
            t.kind = K_VOLUME;
            t.parent = parent;
            t.depth = parent.depth + 1;
            t.key = s.type + "srv:" + s.host + ":" + s.port + ":" + s.user + ":" + s.path;
            t.node = fs.root();
            t.icon = group.equals("web") ? R.drawable.ic_cloud : group.equals("wifi") ? R.drawable.ic_phone_link
                    : group.equals("lan") ? R.drawable.ic_lan : R.drawable.ic_network;
            t.title = s.name;
            t.sub = s.type.equals("wifi") ? s.host : (s.type.equals("smb") ? "" : s.type.toUpperCase(Locale.ROOT) + "  ")
                    + (s.user.isEmpty() || s.user.equals("anonymous") || s.user.equals("guest") ? "" : s.user + "@")
                    + s.host + s.path;
            if (s.type.equals("wifi")) t.onCall = () -> startCall(s);
            t.onLong = () -> new L.Builder(this).setTitle(s.name)
                    .setItems(new String[]{"Düzenle", "Sil"}, (d, w) -> {
                        if (w == 0) {
                            editFtp(idx, s.type);
                        } else {
                            list.remove(idx);
                            saveFtp(list);
                            reloadFtp();
                        }
                    }).show();
            out.add(t);
        }
        TNode add = new TNode();
        add.kind = K_ACTION;
        add.parent = parent;
        add.depth = parent.depth + 1;
        add.key = group + ":add";
        add.icon = R.drawable.ic_add;
        add.title = group.equals("wifi") ? "Cihaz ekle" : "Sunucu ekle";
        add.sub = group.equals("wifi") ? "Kart Format açık başka bir telefon (adres ve kod)"
                : group.equals("lan") ? "Windows paylaşımı ya da NAS (SMB)"
                : group.equals("web") ? "WebDAV: Nextcloud, Yandex Disk, NAS…" : "FTP ya da SFTP (SSH) sunucusu";
        final String def = group.equals("lan") ? "smb" : group.equals("web") ? "webdav"
                : group.equals("wifi") ? "wifi" : "ftp";
        add.action = () -> editFtp(-1, def);
        out.add(add);
        return out;
    }

    private MiniFtpServer ftpServer;
    private String ftpPass;

    private void toggleFtpServer() {
        if (ftpServer != null) {
            ftpServer.stop();
            ftpServer = null;
            toast("FTP sunucusu kapatıldı");
            reloadFtp();
            return;
        }
        if (!hasStorageAccess()) {
            askStorageAccess();
            return;
        }
        String ip = WifiShare.address();
        if (ip == null) {
            toast("WiFi'ye bağlı değilsiniz");
            return;
        }
        ftpPass = String.valueOf(1000 + new java.security.SecureRandom().nextInt(9000));
        MiniFtpServer srv = null;
        for (int port = 2121; port < 2131 && srv == null; port++) {
            try {
                MiniFtpServer t = new MiniFtpServer(internal.rootFile(), port, "kart", ftpPass);
                t.start();
                srv = t;
            } catch (IOException ignored) {
            }
        }
        if (srv == null) {
            toast("FTP sunucusu başlatılamadı");
            return;
        }
        ftpServer = srv;
        reloadFtp();
        new L.Builder(this).setTitle("FTP sunucusu açık")
                .setMessage("Bilgisayardan (Windows Gezgini adres çubuğu ya da FileZilla) bağlanın:\n\n"
                        + "ftp://" + ip + ":" + srv.port + "\n\nKullanıcı: kart\nParola: " + ftpPass
                        + "\n\nUygulama açıkken çalışır; işiniz bitince kapatın.")
                .setPositiveButton("Tamam", null).show();
    }

    private void reloadFtp() {
        for (Pane p : panes) {
            for (TNode r : p.roots) {
                if (r.expanded && r.key != null && (r.key.equals("ftp") || r.key.equals("lan")
                        || r.key.equals("web") || r.key.equals("wifi"))) expand(p, r);
            }
        }
    }

    private String prefillHost;

    /** Aynı /24 ağında SMB (445), FTP (21), SFTP (22) ve WebDAV/HTTP (5005, 8080) açık cihazları bulur. */
    private void scanLan() {
        final String me = WifiShare.address();
        if (me == null || !me.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
            toast("WiFi bağlantısı yok");
            return;
        }
        final String base = me.substring(0, me.lastIndexOf('.') + 1);
        final int[] ports = {445, 21, 22};
        final List<String[]> found = java.util.Collections.synchronizedList(new ArrayList<>());
        runOp("Ağ taranıyor: " + base + "0/24", (pr, c) -> {
            java.util.concurrent.ExecutorService ex = Executors.newFixedThreadPool(48);
            final java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger();
            for (int i = 1; i < 255; i++) {
                final String host = base + i;
                if (host.equals(me)) {
                    done.incrementAndGet();
                    continue;
                }
                ex.execute(() -> {
                    for (int port : ports) {
                        if (c.isCancelled()) break;
                        try (java.net.Socket so = new java.net.Socket()) {
                            so.connect(new java.net.InetSocketAddress(host, port), 400);
                            found.add(new String[]{host, String.valueOf(port)});
                        } catch (IOException ignored) {
                        }
                    }
                    int d = done.incrementAndGet();
                    pr.onProgress(d, 254);
                });
            }
            ex.shutdown();
            try {
                ex.awaitTermination(60, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
            ex.shutdownNow();
            // ad çözümle (en çok 1 sn)
            for (String[] f : found) {
                try {
                    String n = java.net.InetAddress.getByName(f[0]).getCanonicalHostName();
                    f[0] = n.equals(f[0]) ? f[0] : f[0] + "|" + n;
                } catch (Exception ignored) {
                }
            }
            return found.isEmpty() ? "Ağda paylaşım bulunamadı" : null;
        }, () -> {
            if (found.isEmpty()) return;
            List<String[]> sorted = new ArrayList<>(found);
            sorted.sort((a, b) -> {
                String[] x = a[0].split("\\|")[0].split("\\."), y = b[0].split("\\|")[0].split("\\.");
                return Integer.compare(Integer.parseInt(x[3]), Integer.parseInt(y[3]));
            });
            final String[] names = new String[sorted.size()];
            final List<String[]> fin = sorted;
            for (int i = 0; i < names.length; i++) {
                String[] parts = sorted.get(i)[0].split("\\|");
                String port = sorted.get(i)[1];
                String kind = port.equals("445") ? "SMB (Windows / NAS)" : port.equals("21") ? "FTP" : "SFTP (SSH)";
                names[i] = parts[0] + (parts.length > 1 ? "  (" + parts[1] + ")" : "") + "\n" + kind;
            }
            new L.Builder(this).setTitle(L.t("Bulunan cihazlar") + " (" + names.length + ")")
                    .setItems(names, (d, w) -> {
                        String host = fin.get(w)[0].split("\\|")[0];
                        String port = fin.get(w)[1];
                        prefillHost = host;
                        editFtp(-1, port.equals("445") ? "smb" : port.equals("22") ? "sftp" : "ftp");
                    }).show();
        });
    }

    private void editFtp(final int idx, final String defType) {
        final List<FtpFs.Server> list = ftpServers();
        final FtpFs.Server s = idx >= 0 ? list.get(idx) : new FtpFs.Server();
        if (idx < 0) {
            s.type = defType;
            s.port = defType.equals("smb") ? 445 : defType.equals("webdav") ? 443
                    : defType.equals("wifi") ? 8080 : defType.equals("sftp") ? 22 : 21;
            if (defType.equals("smb")) s.user = "guest";
            if (defType.equals("wifi")) s.user = "";
            if (prefillHost != null) {
                s.host = prefillHost;
                s.name = prefillHost;
                prefillHost = null;
            }
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final String[] types = {"ftp", "sftp", "smb", "webdav", "wifi"};
        final String[] typeNames = {"FTP", "SFTP", "LAN", "WebDAV", "Telefon"};
        final int[] defPorts = {21, 22, 445, 443, 8080};
        final int[] type = {Math.max(0, Arrays.asList(types).indexOf(s.type))};
        final LinearLayout typeRow = new LinearLayout(this);
        typeRow.setPadding(0, dp(4), 0, dp(10));
        final EditText[] portRef = new EditText[1];
        final EditText[] pathRef = new EditText[1];
        final EditText[] hostRef = new EditText[1];
        final TextView[] tbs = new TextView[types.length];
        final Runnable paint = () -> {
            for (int k = 0; k < tbs.length; k++) tbs[k].setBackground(round(k == type[0] ? CHIP : FIELD, 0, 0, dp(6)));
            if (pathRef[0] != null) pathRef[0].setHint(L.t(type[0] == 2 ? "Paylaşım adı ve klasör (ör. /Belgeler)" : "Başlangıç klasörü"));
            if (hostRef[0] != null) hostRef[0].setHint(L.t(type[0] == 3 ? "Adres (ör. https://webdav.yandex.ru)" : "Adres (ör. 192.168.1.10)"));
        };
        for (int k = 0; k < types.length; k++) {
            final int kk = k;
            TextView tv = label(typeNames[k], 13, TEXT);
            tbs[k] = tv;
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, dp(8), 0, dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (k > 0) lp.leftMargin = dp(4);
            typeRow.addView(tv, lp);
            tv.setOnClickListener(v -> {
                int old = type[0];
                type[0] = kk;
                if (portRef[0] != null) {
                    String cur = portRef[0].getText().toString().trim();
                    if (cur.isEmpty() || cur.equals(String.valueOf(defPorts[old]))) {
                        portRef[0].setText(String.valueOf(defPorts[kk]));
                    }
                }
                paint.run();
            });
        }
        final boolean[] smb = {false};
        paint.run();
        box.addView(typeRow);
        final EditText name = input(idx >= 0 ? s.name : "", "Ad (ör. Bilgisayarım)");
        final EditText host = input(idx >= 0 ? s.host : "", "Adres (ör. 192.168.1.10)");
        final EditText port = input(String.valueOf(s.port), "Port");
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        final EditText user = input(s.user, "Kullanıcı adı");
        // Klavye ilk harfi büyütmesin, düzeltme yapmasın (admin → Admin olmasın)
        user.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText pass = input(s.pass, "Parola");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final android.widget.CheckBox show = new android.widget.CheckBox(this);
        show.setText(L.t("Parolayı göster"));
        show.setTextColor(TEXT);
        show.setOnCheckedChangeListener((b, on) -> {
            pass.setInputType(InputType.TYPE_CLASS_TEXT | (on ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_PASSWORD));
            pass.setSelection(pass.getText().length());
        });
        final EditText path = input(s.path, "Başlangıç klasörü");
        portRef[0] = port;
        pathRef[0] = path;
        hostRef[0] = host;
        paint.run();
        for (View v : new View[]{name, host, port, user, pass, show, path}) box.addView(v);
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new L.Builder(this).setTitle(idx >= 0 ? "Sunucuyu düzenle" : "Sunucu ekle")
                .setView(sv)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Kaydet", (d, w) -> {
                    s.host = host.getText().toString().trim();
                    if (s.host.isEmpty()) {
                        toast("Adres gerekli");
                        return;
                    }
                    s.name = name.getText().toString().trim().isEmpty() ? s.host
                            : name.getText().toString().trim();
                    try {
                        s.port = Integer.parseInt(port.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        s.port = defPorts[type[0]];
                    }
                    s.type = types[type[0]];
                    smb[0] = type[0] == 2;
                    s.user = user.getText().toString().trim().isEmpty() ? (smb[0] ? "guest" : "anonymous")
                            : user.getText().toString().trim();
                    s.pass = pass.getText().toString();
                    s.path = path.getText().toString().trim().isEmpty() ? "/"
                            : path.getText().toString().trim();
                    if (idx >= 0) list.set(idx, s); else list.add(s);
                    saveFtp(list);
                    reloadFtp();
                }).show();
    }

    // ---------------------------------------------------------------- WiFi paylaşımı

    // ------------------------------------------------ telefonlar arası: bulma ve eşleşme

    private static final String NSD_TYPE = "_hujjatboss._tcp.";
    private android.net.nsd.NsdManager.RegistrationListener nsdReg;

    private void registerNsd(int port) {
        try {
            android.net.nsd.NsdManager nm = (android.net.nsd.NsdManager) getSystemService(NSD_SERVICE);
            android.net.nsd.NsdServiceInfo si = new android.net.nsd.NsdServiceInfo();
            si.setServiceName(deviceName());
            si.setServiceType(NSD_TYPE);
            si.setPort(port);
            nsdReg = new android.net.nsd.NsdManager.RegistrationListener() {
                @Override public void onRegistrationFailed(android.net.nsd.NsdServiceInfo s, int e) { }
                @Override public void onUnregistrationFailed(android.net.nsd.NsdServiceInfo s, int e) { }
                @Override public void onServiceRegistered(android.net.nsd.NsdServiceInfo s) { }
                @Override public void onServiceUnregistered(android.net.nsd.NsdServiceInfo s) { }
            };
            nm.registerService(si, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, nsdReg);
        } catch (RuntimeException e) {
            nsdReg = null;
        }
    }

    private void unregisterNsd() {
        if (nsdReg == null) return;
        try {
            ((android.net.nsd.NsdManager) getSystemService(NSD_SERVICE)).unregisterService(nsdReg);
        } catch (RuntimeException ignored) {
        }
        nsdReg = null;
    }

    private static String deviceName() {
        String m = Build.MODEL == null ? "Telefon" : Build.MODEL;
        String b = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        if (!b.isEmpty() && !m.toLowerCase(Locale.ROOT).startsWith(b.toLowerCase(Locale.ROOT))) {
            m = b.substring(0, 1).toUpperCase(Locale.ROOT) + b.substring(1) + " " + m;
        }
        return m;
    }

    /** Sunucu tarafı: başka telefon bağlanmak istediğinde sor (HTTP iş parçacığından çağrılır). */
    /** Bu telefonun kalıcı kimliği (eşleşmede güvenilir cihaz olarak hatırlanmak için). */
    private String deviceId() {
        String id = prefs.getString("device_id", null);
        if (id == null) {
            id = Long.toHexString(new java.security.SecureRandom().nextLong());
            prefs.edit().putString("device_id", id).apply();
        }
        return id;
    }

    private boolean askPair(final String who, final String id) {
        // Daha önce "hep izin ver" denen telefon sormadan bağlanır
        if (!id.isEmpty() && prefs.getStringSet("wifi_trusted", new java.util.HashSet<String>()).contains(id)) {
            main.post(() -> toast(who + " " + L.t("bağlandı")));
            return true;
        }
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final boolean[] ok = {false};
        main.post(() -> {
            if (isFinishing()) {
                done.countDown();
                return;
            }
            final android.widget.CheckBox always = new android.widget.CheckBox(this);
            always.setText(L.t("Bu telefona hep izin ver (bir daha sorma)"));
            always.setTextColor(TEXT);
            always.setChecked(true);
            always.setPadding(dp(8), dp(4), dp(8), dp(4));
            LinearLayout wrap = new LinearLayout(this);
            wrap.setPadding(dp(16), 0, dp(16), 0);
            wrap.addView(always);
            AlertDialog d = new L.Builder(this).setTitle("Bağlantı isteği")
                    .setMessage(who + "\n\n" + L.t("bu telefonun dosyalarına erişmek istiyor. İzin verilsin mi?"))
                    .setView(id.isEmpty() ? null : wrap)
                    .setNegativeButton("Reddet", (x, w) -> done.countDown())
                    .setPositiveButton("İzin ver", (x, w) -> {
                        ok[0] = true;
                        if (always.isChecked() && !id.isEmpty()) {
                            java.util.Set<String> t = new java.util.HashSet<>(
                                    prefs.getStringSet("wifi_trusted", new java.util.HashSet<String>()));
                            t.add(id);
                            prefs.edit().putStringSet("wifi_trusted", t).apply();
                        }
                        done.countDown();
                    }).create();
            d.setOnCancelListener(x -> done.countDown());
            d.show();
        });
        try {
            done.await(45, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        return ok[0];
    }

    /** İstemci tarafı: aynı WiFi'deki, sunucusu açık telefonları bulur. */
    private void scanPhones() {
        final android.net.nsd.NsdManager nm = (android.net.nsd.NsdManager) getSystemService(NSD_SERVICE);
        if (nm == null) {
            toast("Tarama desteklenmiyor");
            return;
        }
        if (WifiShare.address() == null) {
            toast("WiFi'ye bağlı değilsiniz");
            return;
        }
        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext()
                .getSystemService(WIFI_SERVICE);
        final android.net.wifi.WifiManager.MulticastLock lock = wm == null ? null : wm.createMulticastLock("tara");
        try {
            if (lock != null) lock.acquire();
        } catch (RuntimeException ignored) {
        }
        final List<String[]> found = new ArrayList<>();   // ad, adres, port
        final ArrayAdapterLite list = new ArrayAdapterLite();
        final java.util.ArrayDeque<android.net.nsd.NsdServiceInfo> queue = new java.util.ArrayDeque<>();
        final boolean[] resolving = {false};
        final String self = deviceName();
        final Runnable[] next = new Runnable[1];
        next[0] = () -> {
            if (resolving[0] || queue.isEmpty()) return;
            resolving[0] = true;
            android.net.nsd.NsdServiceInfo si = queue.poll();
            try {
                nm.resolveService(si, new android.net.nsd.NsdManager.ResolveListener() {
                    @Override
                    public void onResolveFailed(android.net.nsd.NsdServiceInfo s, int e) {
                        main.post(() -> {
                            resolving[0] = false;
                            next[0].run();
                        });
                    }

                    @Override
                    public void onServiceResolved(android.net.nsd.NsdServiceInfo s) {
                        main.post(() -> {
                            resolving[0] = false;
                            String ip = ipv4Of(s);
                            if (ip != null) {
                                boolean mine = ip.equals(WifiShare.address()) && wifi != null && s.getPort() == wifi.port;
                                boolean dup = false;
                                for (String[] f : found) if (f[1].equals(ip) && f[2].equals("" + s.getPort())) dup = true;
                                if (!mine && !dup) {
                                    found.add(new String[]{s.getServiceName(), ip, "" + s.getPort()});
                                    list.add(s.getServiceName() + "\n" + ip);
                                }
                            }
                            next[0].run();
                        });
                    }
                });
            } catch (RuntimeException e) {
                resolving[0] = false;
            }
        };
        final android.net.nsd.NsdManager.DiscoveryListener dl = new android.net.nsd.NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String t, int e) { }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onServiceLost(android.net.nsd.NsdServiceInfo s) { }

            @Override
            public void onServiceFound(android.net.nsd.NsdServiceInfo s) {
                main.post(() -> {
                    queue.add(s);
                    next[0].run();
                });
            }
        };
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        final TextView info = label("Aranıyor… Diğer telefonda WiFi dosya paylaşımı › Sunucu açık olmalı.", 13, MUTED);
        box.addView(info);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(true);
        box.addView(pb);
        android.widget.ListView lv = new android.widget.ListView(this);
        lv.setAdapter(list.adapter(this));
        box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        final AlertDialog dlg = new L.Builder(this).setTitle("Tara").setView(box)
                .setNegativeButton("Kapat", null).create();
        final Runnable stop = () -> {
            try {
                nm.stopServiceDiscovery(dl);
            } catch (RuntimeException ignored) {
            }
            try {
                if (lock != null && lock.isHeld()) lock.release();
            } catch (RuntimeException ignored) {
            }
        };
        dlg.setOnDismissListener(d -> stop.run());
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            dlg.dismiss();
            connectPhone(found.get(pos)[0], found.get(pos)[1], Integer.parseInt(found.get(pos)[2]));
        });
        dlg.show();
        try {
            nm.discoverServices(NSD_TYPE, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, dl);
        } catch (RuntimeException e) {
            info.setText(L.t("Tarama başlatılamadı: ") + e.getMessage());
        }
        main.postDelayed(() -> {
            pb.setVisibility(View.GONE);
            if (found.isEmpty() && dlg.isShowing()) {
                info.setText(L.t("Telefon bulunamadı. Diğer telefonda sunucunun açık ve iki telefonun aynı WiFi'de olduğundan emin olun."));
            }
        }, 12000);
    }

    /** Bulunan telefonun IPv4 adresi (Android 14 bazen önce IPv6 verir; IPv6 ile adres yazılamaz). */
    private static String ipv4Of(android.net.nsd.NsdServiceInfo s) {
        if (Build.VERSION.SDK_INT >= 34) {
            for (java.net.InetAddress a : s.getHostAddresses()) {
                if (a instanceof java.net.Inet4Address) return a.getHostAddress();
            }
        }
        java.net.InetAddress h = s.getHost();
        if (h instanceof java.net.Inet4Address) return h.getHostAddress();
        return null;
    }

    /** Kayıtlı telefon (ada ya da adrese göre). */
    private FtpFs.Server savedPhone(List<FtpFs.Server> list, String name, String ip, int port) {
        for (FtpFs.Server x : list) {
            if ("wifi".equals(x.type) && (x.host.equals(ip + ":" + port) || x.name.equals(name))) return x;
        }
        return null;
    }

    /** Tarama sonucuna dokununca: kod hâlâ geçerliyse hemen açar, değilse eşleşip açar. */
    private void connectPhone(final String name, final String ip, final int port) {
        final FtpFs.Server s = savedPhone(ftpServers(), name, ip, port);
        if (s == null || s.pass == null || s.pass.isEmpty()) {
            pairWith(name, ip, port);
            return;
        }
        final boolean[] ok = {false};
        runOp("Bağlanılıyor: " + name, (pr, c) -> {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(
                    "http://" + ip + ":" + port + "/?k=" + java.net.URLEncoder.encode(s.pass, "UTF-8")).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(10000);
            try {
                ok[0] = h.getResponseCode() == 200 && !readAll(h).contains("Telefonda görünen kodu girin");
            } finally {
                h.disconnect();
            }
            return null;
        }, () -> {
            if (!ok[0]) {
                pairWith(name, ip, port);
                return;
            }
            List<FtpFs.Server> list = ftpServers();
            FtpFs.Server x = savedPhone(list, name, ip, port);
            if (x != null) {
                x.host = ip + ":" + port;
                x.port = port;
                x.name = name;
                saveFtp(list);
            }
            openPhone(ip + ":" + port);
        });
    }

    private static String readAll(java.net.HttpURLConnection h) throws IOException {
        try (java.io.InputStream in = h.getInputStream()) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int k;
            while ((k = in.read(b)) > 0 && o.size() < 65536) o.write(b, 0, k);
            return o.toString("UTF-8");
        }
    }

    /** Kayıtlı telefonu ağaçta bulup açar (WiFi bölümünü de açar, görünür yere kaydırır). */
    private void openPhone(final String host) {
        final Pane p = panes[active];
        TNode group = null;
        for (TNode r : p.roots) if ("wifi".equals(r.key)) group = r;
        if (group == null) return;
        p.current = group;
        expand(p, group);
        final TNode g = group;
        final int[] tries = {0};
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                for (TNode k : g.children) {
                    if (k.key != null && k.key.startsWith("wifisrv:" + host)) {
                        p.current = k;
                        k.scrollOnLoad = true;
                        if (!k.expanded) expand(p, k);
                        return;
                    }
                }
                if (++tries[0] < 20) main.postDelayed(this, 150);
            }
        }, 150);
    }

    /** Bulunan telefondan izin ister; onaylanırsa cihazı kaydedip açar. */
    private void pairWith(final String name, final String ip, final int port) {
        final String[] got = {null};
        runOp("Diğer telefonda onay bekleniyor", (pr, c) -> {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(
                    "http://" + ip + ":" + port + "/pair?n=" + java.net.URLEncoder.encode(deviceName(), "UTF-8")
                            + "&i=" + deviceId())
                    .openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(60000);
            int code = h.getResponseCode();
            if (code != 200) throw new IOException(L.t("Diğer telefon izin vermedi"));
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream()))) {
                got[0] = r.readLine();
            } finally {
                h.disconnect();
            }
            return null;
        }, () -> {
            if (got[0] == null) return;
            List<FtpFs.Server> list = ftpServers();
            FtpFs.Server s = null;
            for (FtpFs.Server x : list) {
                if ("wifi".equals(x.type) && (x.host.equals(ip + ":" + port) || x.name.equals(name))) s = x;
            }
            if (s == null) {
                s = new FtpFs.Server();
                list.add(s);
            }
            s.type = "wifi";
            s.name = name;
            s.host = ip + ":" + port;
            s.port = port;
            s.user = "";
            s.pass = got[0].trim();
            s.path = "/";
            saveFtp(list);
            reloadFtp();
            toast(name + " " + L.t("bağlandı"));
            openPhone(ip + ":" + port);
        });
    }

    /** Basit metin listesi bağdaştırıcısı (tarama sonuçları için). */
    private static final class ArrayAdapterLite {
        private android.widget.ArrayAdapter<String> a;
        private final List<String> pending = new ArrayList<>();

        android.widget.ArrayAdapter<String> adapter(Context c) {
            a = new android.widget.ArrayAdapter<>(c, android.R.layout.simple_list_item_1, new ArrayList<>(pending));
            return a;
        }

        void add(String s) {
            if (a != null) a.add(s); else pending.add(s);
        }
    }

    private void toggleWifi() {
        if (wifi != null) {
            wifi.stop();
            wifi = null;
            unregisterNsd();
            toast("WiFi paylaşımı kapatıldı");
            reloadFtp();
            return;
        }
        if (!hasStorageAccess()) {
            askStorageAccess();
            return;
        }
        String ip = WifiShare.address();
        if (ip == null) {
            toast("WiFi'ye bağlı değilsiniz (ya da erişim noktası kapalı)");
            return;
        }
        // Kod kalıcı: eşleşmiş telefonlar sunucu her açıldığında yeniden eşleşmek zorunda kalmasın
        wifiCode = prefs.getString("wifi_code", null);
        if (wifiCode == null) {
            wifiCode = String.valueOf(100000 + new java.security.SecureRandom().nextInt(900000));
            prefs.edit().putString("wifi_code", wifiCode).apply();
        }
        try {
            WifiShare.appContext = getApplicationContext();
            wifi = WifiShare.start(internal.rootFile(), wifiCode);
            wifi.pairAsk = this::askPair;
            registerNsd(wifi.port);
        } catch (IOException e) {
            toast("Sunucu başlatılamadı: " + e.getMessage());
            return;
        }
        reloadFtp();
        new L.Builder(this).setTitle("WiFi dosya paylaşımı açık")
                .setMessage("Aynı WiFi'deki bilgisayarda tarayıcıyı açıp şu adrese gidin:\n\n"
                        + "http://" + ip + ":" + wifi.port + "\n\nKod: " + wifiCode
                        + "\n\nDosya indirip yükleyebilirsiniz. Uygulama açıkken çalışır; işiniz "
                        + "bitince kapatın.")
                .setPositiveButton("Tamam", null).show();
    }

    // ---------------------------------------------------------------- Kasa (parolalı ZIP)

    /** Açık kasalar: ZIP yolu → dosya sistemi. */
    private final Map<String, Zip4jFs> openVaults = new HashMap<>();

    private List<String> vaultPaths() {
        List<String> out = new ArrayList<>();
        for (String s : prefs.getString("vaults", "").split("\n")) {
            if (!s.trim().isEmpty() && !out.contains(s.trim())) out.add(s.trim());
        }
        return out;
    }

    private void saveVaultPaths(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) sb.append(s).append('\n');
        prefs.edit().putString("vaults", sb.toString()).apply();
    }

    private List<TNode> vaultChildren(TNode parent) {
        List<TNode> out = new ArrayList<>();
        final List<String> paths = vaultPaths();
        for (final String path : paths) {
            final File f = new File(path);
            Zip4jFs fs = openVaults.get(path);
            String name = f.getName().replaceFirst("(?i)\\.zip$", "");
            TNode t;
            if (fs != null) {
                t = new TNode();
                t.kind = K_VOLUME;
                t.node = fs.root();
                t.icon = R.drawable.ic_vault_open;
                t.sub = L.t("Açık • uzun bas: kilitle") + "   " + f.getParent();
            } else {
                t = new TNode();
                t.kind = K_ACTION;
                t.icon = R.drawable.ic_vault;
                t.sub = (f.exists() ? L.t("Kilitli • açmak için dokunun") : L.t("Dosya bulunamadı")) + "   " + f.getParent();
                t.action = () -> unlockVault(f, null);
            }
            t.key = "kasa:" + path;
            t.title = name;
            t.parent = parent;
            t.depth = parent.depth + 1;
            t.onLong = () -> {
                List<String> items = new ArrayList<>();
                final List<Runnable> acts = new ArrayList<>();
                if (openVaults.containsKey(path)) {
                    items.add("Kilitle");
                    acts.add(() -> lockVault(path));
                } else {
                    items.add("Aç");
                    acts.add(() -> unlockVault(f, null));
                }
                items.add("Dosyanın yerini göster");
                acts.add(() -> startReveal(panes[active], f.getParent()));
                if (openVaults.containsKey(path)) {
                    items.add("Videoları hızlandır");
                    acts.add(() -> speedUpVault(path));
                }
                if (f.exists()) {
                    items.add("Yeniden adlandır");
                    acts.add(() -> renameVaultFile(path));
                    items.add("Taşı (diğer paneldeki klasöre)");
                    acts.add(() -> moveVaultFile(path));
                    items.add("Kasayı sil");
                    acts.add(() -> deleteVaultFile(path));
                }
                items.add("Listeden kaldır (dosya silinmez)");
                acts.add(() -> {
                    lockVault(path);
                    List<String> l = vaultPaths();
                    l.remove(path);
                    saveVaultPaths(l);
                    reloadVaults();
                });
                new L.Builder(this).setTitle(name)
                        .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
            };
            out.add(t);
        }
        if (prefs.getString("vaultSalt", null) != null) {
            // Eski sürümlerin kasası (uygulama içinde saklanan)
            TNode old;
            if (vault == null) {
                old = special("vault:old", K_ACTION, R.drawable.ic_vault, "Eski kasa", "Kilitli • açmak için dokunun");
                old.action = () -> openVault(panes[active]);
            } else {
                old = volumeNode(vault, R.drawable.ic_vault_open, "vaultopen", "Açık • uzun bas: kilitle");
                old.title = "Eski kasa";
                old.onLong = this::lockVault;
            }
            old.parent = parent;
            old.depth = parent.depth + 1;
            out.add(old);
        }
        TNode add = special("vault:new", K_ACTION, R.drawable.ic_add, "Kasa oluştur",
                "Parolalı ZIP dosyası (AES-256)");
        add.parent = parent;
        add.depth = parent.depth + 1;
        add.action = this::createVault;
        out.add(add);
        return out;
    }

    private void reloadVaults() {
        for (Pane q : panes) {
            for (TNode r : q.roots) if ("vault".equals(r.key) && r.expanded) expand(q, r);
        }
    }

    private void createVault() {
        VNode here = dirOf(panes[active].current);
        File dirF = here != null && here.fs instanceof LocalFs ? here.fs.localFile(here) : null;
        if (dirF == null || !dirF.canWrite()) dirF = internal.rootFile();
        final File dir = dirF;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText name = input("Kasa", "Ad");
        box.addView(name);
        final EditText pass = input("", "Parola");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(pass);
        final EditText pass2 = input("", "Parola (tekrar)");
        pass2.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(pass2);
        box.addView(label(L.t("Yer:") + " " + dir.getAbsolutePath() + "\n"
                + L.t("Dosyalar AES-256 ile şifrelenir. Bilgisayarda 7-Zip ya da WinRAR ile aynı parolayla açılır. Parolayı unutursanız dosyalar açılamaz."), 12, MUTED));
        new L.Builder(this).setTitle("Kasa oluştur").setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Oluştur", (d, w) -> {
                    final String pw = pass.getText().toString();
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = "Kasa";
                    if (pw.length() < 4) {
                        toast("Parola en az 4 karakter olmalı");
                        return;
                    }
                    if (!pw.equals(pass2.getText().toString())) {
                        toast("Parolalar aynı değil");
                        return;
                    }
                    final File f = new File(dir, LocalFs.unique(dir, n.toLowerCase(Locale.ROOT).endsWith(".zip") ? n : n + ".zip"));
                    final Zip4jFs[] made = new Zip4jFs[1];
                    runOp("Kasa oluşturuluyor", (pr, c) -> {
                        made[0] = Zip4jFs.create(f, pw, f.getName().replaceFirst("(?i)\\.zip$", ""));
                        return null;
                    }, () -> {
                        if (made[0] == null) return;
                        mountVault(f, made[0]);
                        toast("Kasa açık. Dosya eklemek için diğer panelden kopyalayın ya da taşıyın.");
                    });
                }).show();
    }

    /** Parolayı sorup kasayı açar. afterOpen: açıldıktan sonra (isteğe bağlı). */
    private void unlockVault(final File f, final Runnable afterOpen) {
        if (!f.exists()) {
            toast("Dosya bulunamadı");
            return;
        }
        if (VaultKey.has(this, f.getAbsolutePath()) && VaultKey.available(this)
                && VaultKey.unlock(this, f.getAbsolutePath(), pw -> openVaultWith(f, pw, afterOpen, false))) {
            return;
        }
        unlockVaultWithPassword(f, afterOpen);
    }

    private void openVaultWith(final File f, final String pw, final Runnable afterOpen, final boolean offerBio) {
        final Zip4jFs[] got = new Zip4jFs[1];
        runOp("Kasa açılıyor", (pr, c) -> {
            got[0] = Zip4jFs.open(f, pw, f.getName().replaceFirst("(?i)\\.zip$", ""));
            return null;
        }, () -> {
            if (got[0] == null) {
                VaultKey.forget(this, f.getAbsolutePath());
                return;
            }
            mountVault(f, got[0]);
            if (afterOpen != null) afterOpen.run();
            if (offerBio && VaultKey.available(this) && !VaultKey.has(this, f.getAbsolutePath())
                    && !prefs.getBoolean("bioAsked:" + f.getAbsolutePath(), false)) {
                prefs.edit().putBoolean("bioAsked:" + f.getAbsolutePath(), true).apply();
                new L.Builder(this).setTitle("Parmak iziyle açılsın mı?")
                        .setMessage("Bu kasa bir dahaki sefere parmak izi (ya da yüz) ile açılır. Parola, telefonun güvenli bölgesinde şifreli saklanır.")
                        .setNegativeButton("Hayır", null)
                        .setPositiveButton("Evet", (d, w) -> VaultKey.enroll(this, f.getAbsolutePath(), pw,
                                () -> snack(L.t("Parmak izi kaydedildi"), null, null))).show();
            }
        });
    }

    private void unlockVaultWithPassword(final File f, final Runnable afterOpen) {
        final EditText pass = input("", "Parola");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new L.Builder(this).setTitle(f.getName()).setView(padded(pass))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Aç", (d, w) -> openVaultWith(f, pass.getText().toString(), afterOpen, true)).show();
    }

    private void mountVault(File f, Zip4jFs fs) {
        String path = f.getAbsolutePath();
        Zip4jFs old = openVaults.put(path, fs);
        if (old != null && old != fs) old.close();
        List<String> l = vaultPaths();
        if (!l.contains(path)) {
            l.add(path);
            saveVaultPaths(l);
        }
        Pane p = panes[active];
        for (TNode r : p.roots) {
            if ("vault".equals(r.key)) {
                r.expanded = false;
                p.current = r;
                expand(p, r);
                final TNode group = r;
                main.postDelayed(() -> {
                    for (TNode k : group.children) {
                        if (("kasa:" + path).equals(k.key)) {
                            p.current = k;
                            expand(p, k);
                        }
                    }
                }, 400);
            }
        }
        for (Pane q : panes) if (q != p) reloadVaults();
    }

    /** Seçilenleri bir kasaya taşır (kasa kapalıysa önce parola sorar). */
    private void moveToVault(final List<VNode> items) {
        if (items.isEmpty()) return;
        final List<String> paths = vaultPaths();
        if (paths.isEmpty()) {
            new L.Builder(this).setTitle("Kasaya taşı")
                    .setMessage("Henüz kasa yok. Önce Kasa bölümünden \"Kasa oluştur\" ile bir kasa oluşturun.")
                    .setPositiveButton("Kasa oluştur", (d, w) -> createVault())
                    .setNegativeButton("Vazgeç", null).show();
            return;
        }
        String[] names = new String[paths.size()];
        for (int i = 0; i < names.length; i++) {
            File f = new File(paths.get(i));
            names[i] = f.getName().replaceFirst("(?i)\\.zip$", "")
                    + (openVaults.containsKey(paths.get(i)) ? "" : "  🔒");
        }
        new L.Builder(this).setTitle("Hangi kasaya?").setItems(names, (d, w) -> {
            final String path = paths.get(w);
            Runnable go = () -> {
                Zip4jFs fs = openVaults.get(path);
                if (fs == null) return;
                final VNode dest = fs.root();
                runOp("Kasaya taşınıyor", (pr, c) -> new FileOps(pr, c, this::status).copy(items, dest, true),
                        () -> {
                            panes[active].selected.clear();
                            reloadAll();
                            reloadVaults();
                        });
            };
            if (openVaults.containsKey(path)) go.run();
            else unlockVault(new File(path), go);
        }).show();
    }

    /** Kasadaki seçilenleri telefona (diğer paneldeki klasöre ya da İndirilenler'e) taşır. */
    private void moveOutOfVault(final List<VNode> items) {
        if (items.isEmpty()) return;
        VNode od = dirOf(other().current);
        final VNode dest;
        if (od != null && od.fs instanceof LocalFs && od.fs.writable()) {
            dest = od;
        } else {
            File dl = new File(internal.rootFile(), "Download");
            if (!dl.isDirectory()) dl = internal.rootFile();
            dest = internal.node(dl);
        }
        File df = dest.fs.localFile(dest);
        new L.Builder(this).setTitle("Kasadan çıkar")
                .setMessage(L.t("Şuraya taşınacak:") + "\n" + (df == null ? dest.name : df.getAbsolutePath()))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Taşı", (d, w) -> runOp("Taşınıyor",
                        (pr, c) -> new FileOps(pr, c, this::status).copy(items, dest, true),
                        () -> {
                            panes[active].selected.clear();
                            reloadAll();
                            reloadVaults();
                        })).show();
    }

    private void replaceVaultPath(String oldPath, String newPath) {
        List<String> l = vaultPaths();
        int i = l.indexOf(oldPath);
        if (i >= 0) l.set(i, newPath); else l.add(newPath);
        saveVaultPaths(l);
    }

    private void renameVaultFile(final String path) {
        final File f = new File(path);
        final EditText e = input(f.getName().replaceFirst("(?i)\\.zip$", ""), "Yeni ad");
        new L.Builder(this).setTitle("Yeniden adlandır").setView(padded(e))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Tamam", (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.isEmpty()) return;
                    if (!n.toLowerCase(Locale.ROOT).endsWith(".zip")) n += ".zip";
                    File to = new File(f.getParentFile(), n);
                    if (to.exists()) {
                        toast("Bu adda bir dosya zaten var: " + n);
                        return;
                    }
                    lockVaultQuiet(path);
                    if (!f.renameTo(to)) {
                        toast("Yeniden adlandırılamadı");
                        return;
                    }
                    replaceVaultPath(path, to.getAbsolutePath());
                    reloadAll();
                }).show();
    }

    private void moveVaultFile(final String path) {
        final File f = new File(path);
        VNode od = dirOf(other().current);
        final File dest = od == null ? null : od.fs.localFile(od);
        if (dest == null || !dest.isDirectory()) {
            toast("Önce diğer panelde telefondaki bir klasöre dokunun");
            return;
        }
        final File to = new File(dest, f.getName());
        new L.Builder(this).setTitle(f.getName())
                .setMessage(L.t("Şuraya taşınacak:") + "\n" + dest.getAbsolutePath())
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Taşı", (d, w) -> {
                    if (to.exists()) {
                        toast("Bu adda bir dosya zaten var: " + to.getName());
                        return;
                    }
                    lockVaultQuiet(path);
                    final boolean[] ok = {f.renameTo(to)};
                    if (ok[0]) {
                        replaceVaultPath(path, to.getAbsolutePath());
                        reloadAll();
                        return;
                    }
                    // Başka birime (SD kart) taşıma: kopyala + sil
                    runOp("Taşınıyor", (pr, c) -> {
                        VNode src = fsFor(f).node(f);
                        VNode dd = fsFor(dest).node(dest);
                        new FileOps(pr, c, this::status).copy(java.util.Collections.singletonList(src), dd, true);
                        return null;
                    }, () -> {
                        if (to.exists()) replaceVaultPath(path, to.getAbsolutePath());
                        reloadAll();
                    });
                }).show();
    }

    private void deleteVaultFile(final String path) {
        final File f = new File(path);
        new L.Builder(this).setTitle("Kasayı sil")
                .setMessage(f.getName() + "\n\n" + L.t("Kasa dosyası ve içindeki her şey silinecek."))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil", (d, w) -> {
                    lockVaultQuiet(path);
                    VNode n = fsFor(f).node(f);
                    boolean ok = prefs.getBoolean("trash", true) && moveToTrash(n);
                    if (!ok) ok = f.delete();
                    if (!ok) {
                        toast("Silinemedi");
                        return;
                    }
                    List<String> l = vaultPaths();
                    l.remove(path);
                    saveVaultPaths(l);
                    toast(prefs.getBoolean("trash", true) ? "Kasa çöp kutusuna taşındı" : "Kasa silindi");
                    reloadAll();
                }).show();
    }

    private final Runnable autoLock = new Runnable() {
        @Override
        public void run() {
            if (openVaults.isEmpty()) return;
            if (VaultStream.busy()) {
                // kasadan video oynuyor: bitince kilitle
                main.postDelayed(this, 30_000);
                return;
            }
            autoLockNow();
        }
    };

    private void autoLockNow() {
        for (Zip4jFs z : openVaults.values()) {
            VaultStream.forget(z);
            z.close();
        }
        openVaults.clear();
        clearOpenCache();
        reloadVaults();
    }

    @Override
    protected void onStop() {
        super.onStop();
        int min = new int[]{1, 5, -1}[Math.max(0, Math.min(2, prefs.getInt("vaultLock", 1)))];
        if (!openVaults.isEmpty() && min >= 0 && !isChangingConfigurations()) {
            main.removeCallbacks(autoLock);
            main.postDelayed(autoLock, min * 60_000L);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        main.removeCallbacks(autoLock);
    }

    /** "Bu seferlik çıkarıp aç" denen kasalar (tekrar sorma). */
    private final Set<Vfs> slowVaultOk = new HashSet<>();

    /** Kasayı, medyası sıkıştırılmadan saklanacak şekilde yeniden yazar (videolar anında açılır). */
    private void speedUpVault(final String path) {
        final Zip4jFs fs = openVaults.get(path);
        if (fs == null) return;
        final int[] slow = {0};
        try {
            slow[0] = fs.slowMediaCount();
        } catch (IOException e) {
            toast(e.getMessage());
            return;
        }
        if (slow[0] == 0) {
            toast("Bu kasadaki videolar zaten anında açılıyor");
            return;
        }
        new L.Builder(this).setTitle("Videoları hızlandır")
                .setMessage(L.t("Bu kasada eski yöntemle (sıkıştırılarak) saklanmış ") + slow[0]
                        + L.t(" video/resim/müzik var. Bunlar açılmadan önce baştan sona çözülmek zorunda, büyük videolar bu yüzden açılmıyor.\n\nKasa bir kez yeniden yazılır: parola aynı kalır, şifreleme aynı kalır, yalnız gereksiz sıkıştırma kalkar. Kasa kadar boş alan gerekir ve birkaç dakika sürebilir."))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Hızlandır", (d, w) -> {
                    final boolean[] ok = {false};
                    runOp("Kasa hızlandırılıyor", (pr, c) -> {
                        fs.repack(pr, c);
                        ok[0] = true;
                        return null;
                    }, () -> {
                        reloadAll();
                        reloadVaults();
                        if (ok[0]) toast("Kasa hızlandırıldı: videolar artık anında açılır");
                    });
                }).show();
    }

    /** Kasadaki dosya sıkıştırılmadan mı saklanmış (anında oynatılabilir mi)? */
    private static boolean seekableInVault(VNode f) {
        try {
            Zip4jFs.Seekable sk = ((Zip4jFs) f.fs).seekable(f);
            if (sk == null) return false;
            sk.close();
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private void lockVaultQuiet(String path) {
        Zip4jFs fs = openVaults.remove(path);
        if (fs != null) {
            VaultStream.forget(fs);
            fs.close();
        }
    }

    private void lockVault(String path) {
        Zip4jFs fs = openVaults.remove(path);
        if (fs != null) {
            VaultStream.forget(fs);
            fs.close();
        }
        clearOpenCache();
        reloadVaults();
        toast("Kasa kilitlendi");
    }

    private void openVault(final Pane p) {
        final File dir = new File(getFilesDir(), "kasa");
        final String saltB = prefs.getString("vaultSalt", null);
        final String verB = prefs.getString("vaultVer", null);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText pass = input("", "Parola");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(pass);
        final EditText pass2 = input("", "Parola (tekrar)");
        pass2.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final boolean setup = saltB == null || verB == null;
        if (setup) {
            box.addView(pass2);
            box.addView(label("Parolayı unutursanız kasadaki dosyalar açılamaz.", 13, MUTED));
        }
        new L.Builder(this).setTitle(setup ? "Kasa parolası belirle" : "Kasayı aç")
                .setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton(setup ? "Oluştur" : "Aç", (d, w) -> {
                    final String pw = pass.getText().toString();
                    if (pw.length() < 4) {
                        toast("Parola en az 4 karakter olmalı");
                        return;
                    }
                    if (setup && !pw.equals(pass2.getText().toString())) {
                        toast("Parolalar aynı değil");
                        return;
                    }
                    final VaultFs[] opened = new VaultFs[1];
                    runOp("Kasa açılıyor", (pr, c) -> {
                        byte[] salt;
                        byte[] ver;
                        if (setup) {
                            byte[][] sv = VaultFs.setup(pw);
                            salt = sv[0];
                            ver = sv[1];
                            prefs.edit().putString("vaultSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
                                    .putString("vaultVer", Base64.encodeToString(ver, Base64.NO_WRAP))
                                    .apply();
                        } else {
                            salt = Base64.decode(saltB, Base64.NO_WRAP);
                            ver = Base64.decode(verB, Base64.NO_WRAP);
                        }
                        opened[0] = VaultFs.unlock(dir, pw, salt, ver);
                        return opened[0] == null ? "Parola yanlış" : null;
                    }, () -> {
                        if (opened[0] == null) return;
                        vault = opened[0];
                        refreshRoots();
                        reloadVaults();
                        toast("Kasa açık. Dosya eklemek için diğer panelden kopyalayın ya da taşıyın.");
                    });
                }).show();
    }

    private void lockVault() {
        if (vault == null) return;
        vault.close();
        vault = null;
        clearOpenCache();
        refreshRoots();
        reloadVaults();
        toast("Kasa kilitlendi");
    }
}
