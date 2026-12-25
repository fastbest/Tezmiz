package uz.fastbest.kartformat;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.BufferedOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPOutputStream;

public class MainActivity extends Activity {

    private static final String ACTION_USB_PERMISSION = "uz.fastbest.kartformat.USB_PERMISSION";
    private static final int REQ_OPEN_IMAGE = 1;
    private static final int REQ_CREATE_BACKUP = 2;
    private static final int REQ_OPEN_ISO = 3;
    private static final int REQ_FILES = 4;
    private static final int REQ_OPEN_PS2 = 5;

    /** Uzun süren bir kart işlemi; sonuç metnini döndürür. */
    private interface Op {
        String run(UsbMassStorage s, Fat32Formatter.Progress p, DiskOps.Cancel c)
                throws IOException;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled = new AtomicBoolean();

    private UsbManager usb;
    private UsbMassStorage storage;
    private UsbDevice device;
    private boolean busy;
    private boolean rescanAfter;
    private boolean receiverRegistered;

    private TextView status;
    private TextView result;
    private TextView progressText;
    private ProgressBar progressBar;
    private Button cancelButton;
    private Button refreshButton;
    private Button[] tools;
    private LinearLayout grid;
    private String pendingTool;
    private String pendingUri;

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static android.graphics.drawable.GradientDrawable round(int fill, int stroke, int sw, float r) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (stroke != 0) g.setStroke(sw, stroke);
        return g;
    }

    private TextView txt(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(L.t(s));
        t.setTextSize(size * Theme.SCALE);
        t.setTextColor(color);
        return t;
    }

    /** Simgeli araç kutucuğu. */
    private Button tool(int icon, String label) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(L.t(label));
        b.setTextSize(13.5f * Theme.SCALE);
        b.setTextColor(Theme.TXT);
        b.setStateListAnimator(null);
        android.graphics.drawable.Drawable d = getDrawable(icon);
        if (d != null) {
            d.setBounds(0, 0, dp(34), dp(34));
            b.setCompoundDrawables(null, d, null, null);
        }
        b.setCompoundDrawablePadding(dp(6));
        b.setPadding(dp(6), dp(12), dp(6), dp(8));
        android.graphics.drawable.RippleDrawable rd = new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Theme.alpha(Theme.ACCENT, 0x44)),
                round(Theme.GLASS ? Theme.ROW : Theme.SURF, Theme.OUTLINE, dp(1), dp(16)), null);
        b.setBackground(rd);
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Theme.pageBg());
        root.setFitsSystemWindows(true);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Theme.BAR);
        bar.setMinimumHeight(dp(56));
        TextView back = txt("←", 24, Theme.TXT);
        back.setPadding(dp(16), dp(6), dp(14), dp(6));
        back.setOnClickListener(v -> finish());
        bar.addView(back);
        android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(R.drawable.ic_usb_tools);
        bar.addView(logo, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView title = txt("USB kart araçları", 20, Theme.TXT);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        title.setPadding(dp(10), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        refreshButton = new Button(this);
        refreshButton.setAllCaps(false);
        refreshButton.setText(L.t("Yenile"));
        refreshButton.setTextColor(Theme.ACCENT);
        refreshButton.setBackground(null);
        bar.addView(refreshButton);
        root.addView(bar);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(12), dp(12), dp(24));

        status = txt("", 15, Theme.TXT);
        status.setPadding(dp(16), dp(14), dp(16), dp(14));
        status.setBackground(round(Theme.alpha(Theme.ACCENT, 0x22), Theme.ACCENT, dp(1), dp(16)));
        status.setCompoundDrawablePadding(dp(12));
        android.graphics.drawable.Drawable sd = getDrawable(R.drawable.ic_sdcard);
        if (sd != null) {
            sd.setBounds(0, 0, dp(32), dp(32));
            status.setCompoundDrawables(sd, null, null, null);
        }
        status.setGravity(android.view.Gravity.CENTER_VERTICAL);
        body.addView(status);

        TextView note = txt("Biçimlendirme, imaj yazma ve silme karttaki tüm dosyaları siler. Önce yedek alın.", 12.5f, Theme.SUB);
        note.setPadding(dp(6), dp(10), dp(6), dp(6));
        body.addView(note);

        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        body.addView(grid);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT));
        progressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Theme.TRACK));
        progressBar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Theme.ACCENT));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10));
        pl.topMargin = dp(16);
        body.addView(progressBar, pl);
        progressText = txt("", 13, Theme.SUB);
        progressText.setPadding(dp(4), dp(6), dp(4), 0);
        body.addView(progressText);

        cancelButton = new Button(this);
        cancelButton.setAllCaps(false);
        cancelButton.setText(L.t("İptal"));
        cancelButton.setTextColor(0xFFFFFFFF);
        cancelButton.setBackground(round(0xFFE53935, 0, 0, dp(12)));
        cancelButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        cl.topMargin = dp(10);
        body.addView(cancelButton, cl);

        result = txt("", 14, Theme.TXT);
        result.setPadding(dp(14), dp(12), dp(14), dp(12));
        result.setTextIsSelectable(true);
        result.setBackground(round(Theme.GLASS ? Theme.ROW : Theme.SURF, Theme.OUTLINE, dp(1), dp(14)));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rl.topMargin = dp(12);
        body.addView(result, rl);

        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    private void askFakeTest() {
        if (storage == null) return;
        new L.Builder(this).setTitle("Sahte kart testi")
                .setMessage("Kartın gerçekten yazdığı kadar yer olup olmadığını kontrol eder (sahte 1 TB / 2 TB kartlar).\n\n"
                        + "Dosyalar silinmez: test edilen küçük noktalar önce saklanır, sonra geri yazılır. "
                        + "Test sırasında kartı çıkarmayın. Yaklaşık 1 dakika sürer.")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Başlat", (d, w) -> runOp("Sahte kart testi", (s, p, c) -> DiskOps.fakeTest(s, p, c)))
                .show();
    }

    /** Gezginden seçilen aracı, kart hazır olunca çalıştırır. */
    private void runPendingTool() {
        String t = pendingTool;
        pendingTool = null;
        if (t == null) return;
        final String pu = pendingUri;
        pendingUri = null;
        if (pu != null && t.equals("windows")) {
            inspectIso(Uri.parse(pu));
            return;
        }
        if (pu != null && t.equals("image")) {
            inspectImage(Uri.parse(pu));
            return;
        }
        switch (t) {
            case "format": askFormat(); break;
            case "image": pickImage(); break;
            case "backup": pickBackupTarget(); break;
            case "wipe": askWipe(); break;
            case "bench": runOp("Hız ölçülüyor", (s, p, c) -> DiskOps.benchmark(s, p, c)); break;
            case "info": showInfo(); break;
            case "fake": askFakeTest(); break;
            case "windows": pickIso(); break;
            case "parts": askPartitions(); break;
            case "ps2": pickPs2(); break;
            default: break;
        }
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (ACTION_USB_PERMISSION.equals(action)) {
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                    if (!busy) scan();
                } else {
                    status.setText(L.t("USB izni verilmedi. \"Yenile\"ye basıp izin verin."));
                }
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)
                    || UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                if (busy) {
                    rescanAfter = true;
                } else {
                    scan();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(savedInstanceState);
        Motion.init(this);
        L.init(this);
        Theme.apply(this);
        buildUi();
        pendingTool = getIntent().getStringExtra("tool");
        pendingUri = getIntent().getStringExtra("uri");

        usb = (UsbManager) getSystemService(Context.USB_SERVICE);
        NtfsFormatter.tool = new java.io.File(getApplicationInfo().nativeLibraryDir, "libmkntfs.so");
        NtfsFormatter.workDir = getCacheDir();
        BootCode.load(getAssets());

        Button format = tool(R.drawable.ic_tool_format, "Biçimlendir");
        Button image = tool(R.drawable.ic_tool_write, "İmaj yaz");
        Button backup = tool(R.drawable.ic_tool_backup, "Yedek al");
        Button wipe = tool(R.drawable.ic_tool_wipe, "Sil");
        Button bench = tool(R.drawable.ic_tool_speed, "Hız testi");
        Button fake = tool(R.drawable.ic_check, "Sahte kart testi");
        Button info = tool(R.drawable.ic_t_info, "Kart bilgisi");
        Button parts = tool(R.drawable.ic_tool_parts, "Bölüm sihirbazı");
        Button ps2 = tool(R.drawable.ic_tool_game, "PS2 oyunu ekle");
        Button windows = tool(R.drawable.ic_tool_setup, "ISO yaz (Windows / Linux)");
        Button files = tool(R.drawable.ic_folder, "Dosyalar");
        Button[] order = {format, image, backup, wipe, bench, fake, info, parts, ps2, windows, files};
        for (int i = 0; i < order.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int k = i; k < i + 2; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(96), 1);
                lp.setMargins(dp(5), dp(5), dp(5), dp(5));
                if (k < order.length) row.addView(order[k], lp);
                else row.addView(new View(this), lp);
            }
            grid.addView(row);
        }
        tools = new Button[]{files, format, image, backup, wipe, bench, fake, info, windows, parts, ps2};

        format.setOnClickListener(v -> askFormat());
        image.setOnClickListener(v -> pickImage());
        backup.setOnClickListener(v -> pickBackupTarget());
        wipe.setOnClickListener(v -> askWipe());
        bench.setOnClickListener(v -> runOp("Hız ölçülüyor", (s, p, c) -> DiskOps.benchmark(s, p, c)));
        info.setOnClickListener(v -> showInfo());
        fake.setOnClickListener(v -> askFakeTest());
        windows.setOnClickListener(v -> pickIso());
        files.setOnClickListener(v -> openFiles());
        parts.setOnClickListener(v -> askPartitions());
        ps2.setOnClickListener(v -> pickPs2());
        cancelButton.setOnClickListener(v -> {
            cancelled.set(true);
            cancelButton.setEnabled(false);
        });
        refreshButton.setOnClickListener(v -> {
            if (!busy) scan();
        });

        IntentFilter filter = new IntentFilter(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
        receiverRegistered = true;

        scan();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getStringExtra("tool") != null) {
            pendingTool = intent.getStringExtra("tool");
            pendingUri = intent.getStringExtra("uri");
            if (storage != null && !busy) {
                runPendingTool();
                return;
            }
        }
        if (!busy) scan();
    }

    @Override
    protected void onDestroy() {
        cancelled.set(true);
        if (receiverRegistered) unregisterReceiver(receiver);
        final UsbMassStorage s = storage;
        storage = null;
        worker.execute(() -> {
            if (s != null) s.close();
        });
        worker.shutdown();
        super.onDestroy();
    }

    private void setToolsEnabled(boolean enabled) {
        for (Button b : tools) {
            b.setEnabled(enabled);
            b.setAlpha(enabled ? 1f : 0.45f);
        }
    }

    private void closeAsync(final UsbMassStorage s) {
        if (s == null || worker.isShutdown()) return;
        worker.execute(s::close);
    }

    /** Takılı kart okuyucuyu bulur, gerekirse izin ister ve kartı açar. */
    private void scan() {
        rescanAfter = false;
        setToolsEnabled(false);
        progressBar.setProgress(0);
        progressText.setText(L.t(""));

        final UsbMassStorage old = storage;
        storage = null;
        device = null;

        UsbDevice found = null;
        if (usb != null) {
            for (UsbDevice d : usb.getDeviceList().values()) {
                if (UsbMassStorage.findInterface(d) != null) {
                    found = d;
                    break;
                }
            }
        }
        if (found == null) {
            closeAsync(old);
            status.setText(L.t("Kart okuyucu bulunamadı.\n\nKartı OTG kart okuyucuya takıp "
                    + "okuyucuyu telefona bağlayın."));
            return;
        }
        if (!usb.hasPermission(found)) {
            closeAsync(old);
            status.setText(L.t("USB izni bekleniyor…"));
            int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
            Intent intent = new Intent(ACTION_USB_PERMISSION).setPackage(getPackageName());
            usb.requestPermission(found, PendingIntent.getBroadcast(this, 0, intent, flags));
            return;
        }

        status.setText(L.t("Kart okunuyor…"));
        busy = true;
        final UsbDevice target = found;
        worker.execute(() -> {
            if (old != null) old.close();
            try {
                final UsbMassStorage s = UsbMassStorage.open(usb, target);
                main.post(() -> {
                    busy = false;
                    if (isFinishing() || isDestroyed()) {
                        closeAsync(s);
                        return;
                    }
                    storage = s;
                    device = target;
                    String name = s.name().isEmpty() ? "USB depolama" : s.name();
                    status.setText(L.t("Bulunan kart: " + name + "\nBoyut: "
                            + DiskOps.sizeText(s.blockCount() * s.blockSize())));
                    setToolsEnabled(true);
                    if (rescanAfter) scan();
                    else runPendingTool();
                });
            } catch (final IOException e) {
                main.post(() -> {
                    busy = false;
                    status.setText(L.t("Hata: " + e.getMessage()));
                    if (rescanAfter) scan();
                });
            }
        });
    }

    // ---------------------------------------------------------------- işlem çalıştırıcı

    private void runOp(final String title, final Op op) {
        final UsbMassStorage s = storage;
        if (s == null || busy) return;
        busy = true;
        cancelled.set(false);
        setToolsEnabled(false);
        refreshButton.setEnabled(false);
        cancelButton.setEnabled(true);
        cancelButton.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progressBar.setIndeterminate(false);
        progressBar.setProgress(0);
        progressText.setText(L.t(""));
        result.setText(L.t(title + "… Kartı çıkarmayın."));
        OpService.begin(this, title);

        final Fat32Formatter.Progress progress = new Fat32Formatter.Progress() {
            private long last;

            @Override
            public void onProgress(final long done, final long total) {
                long now = SystemClock.elapsedRealtime();
                if (now - last < 150 && done != total) return;
                last = now;
                main.post(() -> showProgress(done, total));
                if (total > 0) OpService.progress((int) Math.min(100, done * 100 / total));
            }
        };

        worker.execute(() -> {
            String message;
            try {
                message = op.run(s, progress, cancelled::get);
            } catch (DiskOps.CancelledException e) {
                message = "İptal edildi. Yazma işlemi yarıda kaldıysa kartı kullanmadan önce "
                        + "biçimlendirin.";
            } catch (IOException e) {
                message = "Hata: " + e.getMessage();
            } catch (RuntimeException | OutOfMemoryError e) {
                message = "Beklenmeyen hata: " + e;
            }
            final String text = message;
            OpService.end();
            main.post(() -> finishOp(text));
        });
    }

    private void showProgress(long done, long total) {
        if (!busy) return;
        if (total > 0) {
            int pct = (int) Math.min(100, done * 100 / total);
            progressBar.setIndeterminate(false);
            progressBar.setProgress(pct);
            progressText.setText(L.t("%" + pct + "  •  " + DiskOps.sizeText(done) + " / "
                    + DiskOps.sizeText(total)));
        } else {
            progressBar.setIndeterminate(true);
            progressText.setText(DiskOps.sizeText(done));
        }
    }

    private void finishOp(String message) {
        busy = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        cancelButton.setVisibility(View.GONE);
        refreshButton.setEnabled(true);
        progressBar.setIndeterminate(false);
        result.setText(message);
        if (rescanAfter) {
            scan();
        } else if (storage != null) {
            setToolsEnabled(true);
        }
    }

    private void setResultLater(final String text) {
        main.post(() -> {
            if (busy) result.setText(text);
        });
    }

    private String cardSize() {
        UsbMassStorage s = storage;
        return s == null ? "" : DiskOps.sizeText(s.blockCount() * s.blockSize());
    }

    // ---------------------------------------------------------------- biçimlendirme

    private static final String[] CLUSTER_NAMES = {
            "Otomatik", "4 KB", "8 KB", "16 KB", "32 KB", "64 KB", "128 KB"};
    private static final int[] CLUSTER_BYTES = {0, 4096, 8192, 16384, 32768, 65536, 131072};

    private Spinner spinner(String[] items, int selected) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(a);
        sp.setSelection(selected);
        return sp;
    }

    private void askFormat() {
        final UsbMassStorage card = storage;
        if (card == null || busy) return;
        long bytes = card.blockCount() * card.blockSize();
        int pad = (int) (20 * getResources().getDisplayMetrics().density);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        box.addView(caption("Dosya sistemi"));
        final RadioGroup fsGroup = new RadioGroup(this);
        final RadioButton fat32 = radio("FAT32 (her cihaz okur, tek dosya en çok 4 GB)");
        final RadioButton exfat = radio("exFAT (4 GB'tan büyük dosyalar, 64 GB+ kartlar)");
        final RadioButton ntfs = radio("NTFS (Windows bilgisayarlar için)");
        final RadioButton ext4 = radio("ext4 (Linux, Raspberry Pi, bazı Android cihazlar)");
        fsGroup.addView(fat32);
        fsGroup.addView(exfat);
        fsGroup.addView(ntfs);
        fsGroup.addView(ext4);
        fsGroup.check(bytes > 32L * 1000 * 1000 * 1000 ? exfat.getId() : fat32.getId());
        box.addView(fsGroup);

        box.addView(caption("Küme boyutu (FAT32 / exFAT / NTFS)"));
        final Spinner cluster = spinner(CLUSTER_NAMES, 0);
        box.addView(cluster);

        box.addView(caption("Bölüm tablosu"));
        final RadioGroup tableGroup = new RadioGroup(this);
        final RadioButton mbr = radio("MBR (önerilen; telefonlar ve kameralar için)");
        final RadioButton gpt = radio("GPT (yeni bilgisayarlar için)");
        tableGroup.addView(mbr);
        tableGroup.addView(gpt);
        tableGroup.check(mbr.getId());
        box.addView(tableGroup);

        final EditText input = new EditText(this);
        input.setHint(L.t("Kart adı (isteğe bağlı)"));
        input.setSingleLine(true);
        box.addView(input);

        final CheckBox freedos = new CheckBox(this);
        freedos.setText(L.t("FreeDOS ile açılabilir yap (BIOS güncellemesi için; FAT32 + MBR)"));
        if (BootCode.freeDos()) box.addView(freedos);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        new L.Builder(this)
                .setTitle("Biçimlendir  •  " + DiskOps.sizeText(bytes))
                .setView(scroll)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Devam", (d, w) -> {
                    if (freedos.isChecked()) {
                        confirmFreeDos(input.getText().toString());
                        return;
                    }
                    DiskFormatter.Fs fs = exfat.isChecked() ? DiskFormatter.Fs.EXFAT
                            : ntfs.isChecked() ? DiskFormatter.Fs.NTFS
                            : ext4.isChecked() ? DiskFormatter.Fs.EXT4 : DiskFormatter.Fs.FAT32;
                    int cb = fs == DiskFormatter.Fs.EXT4 ? 0
                            : CLUSTER_BYTES[cluster.getSelectedItemPosition()];
                    confirmFormat(fs, gpt.isChecked(), input.getText().toString(), cb);
                })
                .show();
    }

    private TextView caption(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setPadding(0, (int) (12 * getResources().getDisplayMetrics().density), 0, 0);
        return t;
    }

    private RadioButton radio(String text) {
        RadioButton r = new RadioButton(this);
        r.setId(View.generateViewId());
        r.setText(text);
        return r;
    }

    private void confirmFormat(final DiskFormatter.Fs fs, final boolean gpt, final String label,
                               final int clusterBytes) {
        if (storage == null || busy) return;
        final String fsName = fs.title();
        new L.Builder(this)
                .setTitle(fsName + " olarak biçimlendirilsin mi?")
                .setMessage("Karttaki BÜTÜN dosyalar silinecek ve geri getirilemeyecek.\n\n"
                        + "Kart: " + cardSize() + "\nBölüm tablosu: " + (gpt ? "GPT" : "MBR")
                        + (clusterBytes > 0 ? "\nKüme: " + clusterBytes / 1024 + " KB" : ""))
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil ve biçimlendir", (d, w) ->
                        runOp("Biçimlendiriliyor", (s, p, c) -> {
                            final long bs = s.blockSize();
                            DiskFormatter.format(s, fs, gpt, label, clusterBytes,
                                    (done, total) -> p.onProgress(done * bs, total * bs));
                            checkTable(s);
                            return "Tamamlandı. Kart " + fsName + " olarak biçimlendirildi.\n\n"
                                    + "Okuyucuyu çıkarıp kartı kullanabilirsiniz.";
                        }))
                .show();
    }

    private void confirmFreeDos(final String label) {
        if (storage == null || busy) return;
        new L.Builder(this)
                .setTitle("FreeDOS açılış kartı hazırlansın mı?")
                .setMessage("Karttaki BÜTÜN dosyalar silinecek ve geri getirilemeyecek.\n\n"
                        + "Kart: " + cardSize() + "\nFAT32, MBR")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil ve hazırla", (d, w) ->
                        runOp("FreeDOS kartı hazırlanıyor", (s, p, c) -> {
                            final long bs = s.blockSize();
                            return BootCode.makeFreeDos(s, label,
                                    (done, total) -> p.onProgress(done * bs, total * bs));
                        }))
                .show();
    }

    private static void checkTable(UsbMassStorage s) throws IOException {
        byte[] check = new byte[s.blockSize()];
        s.read(0, check, 1);
        if ((check[510] & 0xFF) != 0x55 || (check[511] & 0xFF) != 0xAA) {
            throw new IOException("Yazılan veri doğrulanamadı; kart bozuk ya da sahte olabilir");
        }
    }

    // ---------------------------------------------------------------- bölüm sihirbazı

    private static final String[] PART_FS = {"FAT32", "exFAT", "NTFS", "ext4"};
    private static final DiskFormatter.Fs[] PART_FS_VALUES = {DiskFormatter.Fs.FAT32,
            DiskFormatter.Fs.EXFAT, DiskFormatter.Fs.NTFS, DiskFormatter.Fs.EXT4};

    private void askPartitions() {
        final UsbMassStorage card = storage;
        if (card == null || busy) return;
        final long bytes = card.blockCount() * card.blockSize();
        int pad = (int) (20 * getResources().getDisplayMetrics().density);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        box.addView(caption("Bölüm sayısı"));
        final RadioGroup count = new RadioGroup(this);
        count.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton[] counts = new RadioButton[4];
        for (int i = 0; i < 4; i++) {
            counts[i] = radio(String.valueOf(i + 1));
            count.addView(counts[i]);
        }
        box.addView(count);

        final LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        box.addView(rows);
        final List<Spinner> fsViews = new ArrayList<>();
        final List<EditText> sizeViews = new ArrayList<>();

        count.setOnCheckedChangeListener((g, id) -> {
            int n = 1;
            for (int i = 0; i < 4; i++) if (counts[i].getId() == id) n = i + 1;
            rows.removeAllViews();
            fsViews.clear();
            sizeViews.clear();
            for (int i = 0; i < n; i++) {
                rows.addView(caption("Bölüm " + (i + 1)));
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                Spinner fs = spinner(PART_FS, i == 0 ? 0 : 1);
                EditText size = new EditText(this);
                size.setSingleLine(true);
                size.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                        | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
                if (i == n - 1) {
                    size.setText(L.t(""));
                    size.setHint(L.t("kalan"));
                    size.setEnabled(false);
                } else {
                    size.setHint(L.t("GB"));
                    size.setText(String.valueOf(Math.max(1, bytes / 1000000000L / n)));
                }
                row.addView(fs, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                row.addView(size, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                rows.addView(row);
                fsViews.add(fs);
                sizeViews.add(size);
            }
        });
        count.check(counts[1].getId());

        box.addView(caption("Bölüm tablosu"));
        final RadioGroup tableGroup = new RadioGroup(this);
        final RadioButton mbr = radio("MBR");
        final RadioButton gpt = radio("GPT");
        tableGroup.addView(mbr);
        tableGroup.addView(gpt);
        tableGroup.check(mbr.getId());
        box.addView(tableGroup);

        TextView note = new TextView(this);
        note.setText(L.t("Not: telefonlar ve kameralar çoğunlukla yalnızca ilk bölümü görür."));
        note.setTextSize(13);
        box.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        new L.Builder(this)
                .setTitle("Bölüm sihirbazı  •  " + DiskOps.sizeText(bytes))
                .setView(scroll)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Devam", (d, w) -> {
                    List<DiskFormatter.Part> parts = new ArrayList<>();
                    StringBuilder sum = new StringBuilder();
                    for (int i = 0; i < fsViews.size(); i++) {
                        DiskFormatter.Fs fs = PART_FS_VALUES[fsViews.get(i).getSelectedItemPosition()];
                        long sectors = 0;
                        boolean last = i == fsViews.size() - 1;
                        if (!last) {
                            double gb;
                            try {
                                gb = Double.parseDouble(sizeViews.get(i).getText().toString()
                                        .replace(',', '.'));
                            } catch (NumberFormatException e) {
                                gb = 0;
                            }
                            if (gb <= 0) {
                                result.setText(L.t("Bölüm " + (i + 1) + " için boyut girin."));
                                return;
                            }
                            sectors = (long) (gb * 1e9 / 512);
                        }
                        parts.add(new DiskFormatter.Part(fs, sectors, "BOLUM" + (i + 1), 0));
                        sum.append("Bölüm ").append(i + 1).append(": ").append(fs.title())
                                .append(", ").append(last ? "kalan alan"
                                        : DiskOps.sizeText(sectors * 512)).append('\n');
                    }
                    confirmPartitions(parts, gpt.isChecked(), sum.toString());
                })
                .show();
    }

    private void confirmPartitions(final List<DiskFormatter.Part> parts, final boolean gpt,
                                   String summary) {
        if (storage == null || busy) return;
        new L.Builder(this)
                .setTitle("Bölümler oluşturulsun mu?")
                .setMessage(summary + "\nKarttaki BÜTÜN dosyalar silinecek ve geri "
                        + "getirilemeyecek.")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil ve oluştur", (d, w) ->
                        runOp("Bölümler oluşturuluyor", (s, p, c) -> {
                            final long bs = s.blockSize();
                            DiskFormatter.partition(s, gpt, parts,
                                    (done, total) -> p.onProgress(done * bs, total * bs));
                            checkTable(s);
                            return "Tamamlandı. " + parts.size() + " bölüm oluşturuldu.\n\n"
                                    + DiskInfo.describe(s);
                        }))
                .show();
    }

    // ---------------------------------------------------------------- imaj yazma

    private void pickImage() {
        if (storage == null || busy) return;
        Intent intent = ExplorerActivity.picker(this, "İmaj dosyası seçin", false);
        try {
            startActivityForResult(intent, REQ_OPEN_IMAGE);
        } catch (RuntimeException e) {
            result.setText(L.t("Dosya seçici açılamadı."));
        }
    }

    private void pickBackupTarget() {
        if (storage == null || busy) return;
        String date = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/gzip");
        intent.putExtra(Intent.EXTRA_TITLE, "kart-yedek-" + date + ".img.gz");
        try {
            startActivityForResult(intent, REQ_CREATE_BACKUP);
        } catch (RuntimeException e) {
            result.setText(L.t("Dosya kaydetme ekranı açılamadı."));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILES) {
            filesClosed();
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_OPEN_IMAGE) {
            inspectImage(uri);
        } else if (requestCode == REQ_CREATE_BACKUP) {
            startBackup(uri);
        } else if (requestCode == REQ_OPEN_ISO) {
            inspectIso(uri);
        } else if (requestCode == REQ_OPEN_PS2) {
            inspectPs2(uri);
        }
    }

    /** Seçilen dosyaya bakar (ad, boyut, sıkıştırma, önyükleme imzası) ve onay ister. */
    private void inspectImage(final Uri uri) {
        if (storage == null || busy) return;
        busy = true;
        setToolsEnabled(false);
        result.setText(L.t("Dosya inceleniyor…"));
        final ContentResolver cr = getContentResolver();
        worker.execute(() -> {
            String name = "imaj";
            long size = -1;
            try (Cursor cur = cr.query(uri, null, null, null, null)) {
                if (cur != null && cur.moveToFirst()) {
                    int ni = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int si = cur.getColumnIndex(OpenableColumns.SIZE);
                    if (ni >= 0 && !cur.isNull(ni)) name = cur.getString(ni);
                    if (si >= 0 && !cur.isNull(si)) size = cur.getLong(si);
                }
            } catch (RuntimeException ignored) {
            }

            String error = null;
            boolean compressed = false;
            boolean bootable = false;
            try {
                byte[] magic = new byte[6];
                try (InputStream raw = open(cr, uri)) {
                    compressed = DiskOps.isCompressed(magic, DiskOps.readFully(raw, magic, 0, 6));
                }
                byte[] head = new byte[512];
                try (InputStream img = DiskOps.openImage(open(cr, uri))) {
                    bootable = DiskOps.looksBootable(head, DiskOps.readFully(img, head, 0, 512));
                }
            } catch (IOException | RuntimeException e) {
                error = "Dosya açılamadı: " + e.getMessage();
            }

            final String fName = name;
            final long fSize = size;
            final long total = compressed || size <= 0 ? -1 : size;
            final boolean fBootable = bootable;
            final String fError = error;
            main.post(() -> {
                busy = false;
                if (storage != null) setToolsEnabled(true);
                if (rescanAfter) {
                    scan();
                    return;
                }
                if (fError != null) {
                    result.setText(fError);
                    return;
                }
                result.setText(L.t(""));
                confirmImage(uri, fName, fSize, total, fBootable);
            });
        });
    }

    private void confirmImage(final Uri uri, String name, long size, final long total,
                              boolean bootable) {
        if (storage == null || busy || isFinishing()) return;
        StringBuilder msg = new StringBuilder();
        msg.append("Dosya: ").append(name);
        if (size > 0) msg.append(" (").append(DiskOps.sizeText(size)).append(")");
        msg.append("\nKart: ").append(cardSize());
        msg.append("\n\nKarttaki BÜTÜN dosyalar silinecek ve geri getirilemeyecek.");
        if (!bootable) {
            msg.append("\n\nUyarı: bu dosya doğrudan yazılmaya uygun bir disk imajına "
                    + "benzemiyor (örneğin Windows kurulum ISO'ları bu yöntemle çalışmaz). "
                    + "Yazılırsa bilgisayar bu karttan açılmayabilir.");
        }
        new L.Builder(this)
                .setTitle("İmaj karta yazılsın mı?")
                .setMessage(msg.toString())
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil ve yaz", (d, w) -> startImageWrite(uri, total))
                .show();
    }

    private void startImageWrite(final Uri uri, final long total) {
        final ContentResolver cr = getContentResolver();
        runOp("İmaj yazılıyor", (s, p, c) -> {
            long written;
            try (InputStream in = DiskOps.openImage(open(cr, uri))) {
                written = DiskOps.writeImage(s, in, total, p, c);
            }
            setResultLater("Yazılan veri doğrulanıyor… Kartı çıkarmayın.");
            try (InputStream in = DiskOps.openImage(open(cr, uri))) {
                DiskOps.verifyImage(s, in, written, p, c);
            }
            return "Tamamlandı. " + DiskOps.sizeText(written)
                    + " yazıldı ve doğrulandı.\n\nOkuyucuyu çıkarabilirsiniz.";
        });
    }

    private static InputStream open(ContentResolver cr, Uri uri) throws IOException {
        InputStream in = cr.openInputStream(uri);
        if (in == null) throw new IOException("dosya okunamıyor");
        return in;
    }

    // ---------------------------------------------------------------- PS2

    private void pickPs2() {
        if (storage == null || busy) return;
        Intent intent = ExplorerActivity.picker(this, "PS2 oyunu seçin (ISO)", false);
        try {
            startActivityForResult(intent, REQ_OPEN_PS2);
        } catch (RuntimeException e) {
            result.setText(L.t("Dosya seçici açılamadı."));
        }
    }

    private void inspectPs2(final Uri uri) {
        if (storage == null || busy) return;
        busy = true;
        setToolsEnabled(false);
        progressBar.setIndeterminate(true);
        result.setText(L.t("Oyun inceleniyor…"));
        final ContentResolver cr = getContentResolver();
        worker.execute(() -> {
            Ps2Games.Game game = null;
            String error = null;
            try (PickedFile f = new PickedFile(cr, uri)) {
                game = Ps2Games.inspect(f.source, f.name);
            } catch (IOException e) {
                error = e.getMessage();
            } catch (RuntimeException e) {
                error = "Oyun okunamadı: " + e;
            }
            final Ps2Games.Game g = game;
            final String err = error;
            main.post(() -> {
                busy = false;
                progressBar.setIndeterminate(false);
                if (storage != null) setToolsEnabled(true);
                if (rescanAfter) {
                    scan();
                    return;
                }
                if (err != null) {
                    result.setText(L.t("Hata: " + err));
                    return;
                }
                result.setText(L.t(""));
                confirmPs2(uri, g);
            });
        });
    }

    private void confirmPs2(final Uri uri, final Ps2Games.Game g) {
        if (storage == null || busy || isFinishing()) return;
        new L.Builder(this)
                .setTitle("PS2 oyunu karta eklensin mi?")
                .setMessage("Oyun kodu: " + g.id + "\nAd: " + g.title + "\nBoyut: "
                        + DiskOps.sizeText(g.size) + "\nKlasör: " + (g.dvd ? "DVD" : "CD")
                        + "\n\nKarttaki dosyalar silinmez; oyun OPL'nin okuyacağı adla eklenir.")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Ekle", (d, w) -> {
                    final ContentResolver cr = getContentResolver();
                    runOp("Oyun kopyalanıyor", (s, p, c) -> {
                        try (PickedFile f = new PickedFile(cr, uri)) {
                            return Ps2Games.copy(s, f.source, g, p, c);
                        }
                    });
                })
                .show();
    }

    // ---------------------------------------------------------------- dosyalar

    private void openFiles() {
        if (storage == null || busy) return;
        busy = true;
        setToolsEnabled(false);
        FilesActivity.storage = storage;
        FilesActivity.worker = worker;
        try {
            startActivityForResult(new Intent(this, FilesActivity.class), REQ_FILES);
        } catch (RuntimeException e) {
            filesClosed();
            result.setText(L.t("Dosya ekranı açılamadı."));
        }
    }

    private void filesClosed() {
        FilesActivity.storage = null;
        FilesActivity.worker = null;
        busy = false;
        if (rescanAfter) {
            scan();
        } else if (storage != null) {
            setToolsEnabled(true);
        }
    }

    // ---------------------------------------------------------------- Windows USB

    private void pickIso() {
        if (storage == null || busy) return;
        Intent intent = ExplorerActivity.picker(this, "ISO dosyası seçin", false, "iso");
        try {
            startActivityForResult(intent, REQ_OPEN_ISO);
        } catch (RuntimeException e) {
            result.setText(L.t("Dosya seçici açılamadı."));
        }
    }

    private void inspectIso(final Uri uri) {
        if (storage == null || busy) return;
        busy = true;
        setToolsEnabled(false);
        progressBar.setIndeterminate(true);
        result.setText(L.t("ISO dosyası inceleniyor…"));
        final ContentResolver cr = getContentResolver();
        worker.execute(() -> {
            WindowsUsb.Info info = null;
            String error = null;
            try (PickedFile iso = new PickedFile(cr, uri)) {
                info = WindowsUsb.inspect(iso.source);
            } catch (IOException e) {
                error = e.getMessage();
            } catch (RuntimeException | OutOfMemoryError e) {
                error = "ISO okunamadı: " + e;
            }
            final WindowsUsb.Info fInfo = info;
            final String fError = error;
            main.post(() -> {
                busy = false;
                progressBar.setIndeterminate(false);
                if (storage != null) setToolsEnabled(true);
                if (rescanAfter) {
                    scan();
                    return;
                }
                if (fError != null) {
                    result.setText(L.t("Hata: " + fError));
                    // Windows ISO'su değilse (Linux, Hiren's vb.) birebir yazmayı öner
                    new L.Builder(this)
                            .setTitle("Windows kurulum ISO'su değil")
                            .setMessage(L.t(fError) + "\n\n" + L.t("Linux ve hibrit ISO'lar DD (birebir imaj) kipiyle yazılır."))
                            .setNegativeButton("Vazgeç", null)
                            .setPositiveButton("DD ile yaz", (d, w) -> inspectImage(uri))
                            .show();
                    return;
                }
                result.setText(L.t(""));
                askWindowsOptions(uri, fInfo);
            });
        });
    }

    private static final int[] EXFAT_CLUSTERS = {0, 32768, 65536, 131072};
    private static final String[] EXFAT_CLUSTER_NAMES = {"Otomatik", "32 KB", "64 KB", "128 KB"};

    /** Rufus tarzı ayrıntılı ISO yazma ekranı. */
    private void askWindowsOptions(final Uri uri, final WindowsUsb.Info info) {
        if (storage == null || busy || isFinishing()) return;
        final float dens = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * dens);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        final long cardBytes = storage.blockCount() * storage.blockSize();

        TextView about = new TextView(this);
        about.setText(L.t("Aygıt: ") + cardSize() + "\n"
                + "ISO: " + (info.label == null ? "Windows" : info.label) + " (" + info.arch + ")  •  "
                + DiskOps.sizeText(info.contentBytes) + "\n"
                + "install." + (info.installBytes > Fat32Builder.MAX_FILE ? "wim " : "wim/esd ")
                + DiskOps.sizeText(info.installBytes));
        box.addView(about);

        box.addView(caption("Yazma kipi"));
        final RadioGroup modeGroup = new RadioGroup(this);
        final RadioButton modeWin = radio("Windows kurulum kartı (önerilen)");
        final RadioButton modeDd = radio("DD — birebir imaj (Linux ve hibrit ISO'lar için)");
        modeGroup.addView(modeWin);
        modeGroup.addView(modeDd);
        modeGroup.check(modeWin.getId());
        box.addView(modeGroup);

        final LinearLayout win = new LinearLayout(this);
        win.setOrientation(LinearLayout.VERTICAL);
        box.addView(win);

        win.addView(caption("Bölüm tablosu"));
        final RadioGroup tableGroup = new RadioGroup(this);
        tableGroup.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton gpt = radio("GPT");
        final RadioButton mbr = radio("MBR");
        tableGroup.addView(gpt);
        tableGroup.addView(mbr);
        final boolean legacyOk = BootCode.windowsBios();
        tableGroup.check(legacyOk && info.tooBigForFat == null ? mbr.getId() : gpt.getId());
        win.addView(tableGroup);

        win.addView(caption("Hedef sistem"));
        final TextView target = new TextView(this);
        win.addView(target);

        win.addView(caption("Dosya sistemi"));
        final RadioGroup fsGroup = new RadioGroup(this);
        fsGroup.setOrientation(RadioGroup.HORIZONTAL);
        final RadioButton fat = radio("FAT32");
        final RadioButton exf = radio("exFAT");
        final RadioButton ntf = radio("NTFS (yakında)");
        ntf.setEnabled(false);
        fsGroup.addView(fat);
        fsGroup.addView(exf);
        fsGroup.addView(ntf);
        fsGroup.check(info.tooBigForFat != null ? exf.getId() : fat.getId());
        win.addView(fsGroup);

        win.addView(caption("Küme boyutu (exFAT)"));
        final Spinner cluster = spinner(EXFAT_CLUSTER_NAMES, 0);
        win.addView(cluster);

        win.addView(caption("Birim etiketi"));
        final EditText label = new EditText(this);
        label.setSingleLine(true);
        label.setText(info.label == null ? "WINDOWS" : info.label);
        win.addView(label);

        final TextView note = new TextView(this);
        note.setPadding(0, (int) (10 * dens), 0, 0);
        note.setTextColor(0xFFE0A030);
        win.addView(note);

        final CheckBox bypass = new CheckBox(this);
        bypass.setText(L.t("TPM, Güvenli Önyükleme ve 4 GB RAM şartını kaldır"));
        bypass.setChecked(true);
        final CheckBox local = new CheckBox(this);
        local.setText(L.t("İnternetsiz yerel hesapla kur (Microsoft hesabı isteme)"));
        local.setChecked(true);
        final CheckBox privacy = new CheckBox(this);
        privacy.setText(L.t("Veri toplama ve gizlilik sorularını atla"));
        final CheckBox userBox = new CheckBox(this);
        userBox.setText(L.t("Kullanıcı adını önceden yaz"));
        final EditText userName = new EditText(this);
        userName.setSingleLine(true);
        userName.setHint(L.t("Kullanıcı adı"));
        userName.setVisibility(View.GONE);
        userBox.setOnCheckedChangeListener((b, on) -> userName.setVisibility(on ? View.VISIBLE : View.GONE));
        if (!info.hasUnattend) {
            win.addView(caption("Windows seçenekleri"));
            win.addView(bypass);
            win.addView(local);
            win.addView(privacy);
            win.addView(userBox);
            win.addView(userName);
        } else {
            win.addView(caption("ISO'da zaten autounattend.xml var; Windows seçenekleri kullanılamaz."));
        }

        win.addView(caption("Gelişmiş"));
        final CheckBox verify = new CheckBox(this);
        verify.setText(L.t("Yazdıktan sonra doğrula (SHA-256)"));
        verify.setChecked(true);
        final CheckBox badBlocks = new CheckBox(this);
        badBlocks.setText(L.t("Önce sahte/bozuk kart kontrolü yap"));
        final CheckBox legacy = new CheckBox(this);
        legacy.setText(L.t("Eski BIOS (Legacy) bilgisayarlarda da açılsın (MBR + FAT32)"));
        legacy.setEnabled(legacyOk);
        win.addView(verify);
        win.addView(badBlocks);
        if (legacyOk) win.addView(legacy);

        win.addView(caption("Kartın düzeni"));
        final TextView layoutView = new TextView(this);
        layoutView.setTypeface(android.graphics.Typeface.MONOSPACE);
        win.addView(layoutView);

        final boolean[] syncing = {false};
        final Runnable update = () -> {
            boolean ex = exf.isChecked();
            boolean g = gpt.isChecked();
            boolean bios = legacyOk && !ex && !g;
            syncing[0] = true;
            legacy.setChecked(bios);
            syncing[0] = false;
            cluster.setEnabled(ex);
            target.setText(ex ? L.t("UEFI (UEFI:NTFS ile; Güvenli Önyükleme kapalı olmalı)")
                    : bios ? L.t("UEFI + eski BIOS (Legacy) — en uyumlu") : L.t("UEFI"));
            StringBuilder n = new StringBuilder();
            if (!ex && info.tooBigForFat != null) {
                n.append("⚠ ").append(info.tooBigForFat).append(L.t(" 4 GB'tan büyük ve bölünemiyor: exFAT seçin."));
            } else if (!ex && info.split) {
                n.append("ℹ ").append(L.t("FAT32: install.wim ")).append(info.parts)
                        .append(L.t(" parçaya bölünecek. Tek parça için exFAT seçin."));
            } else if (ex) {
                n.append("ℹ ").append(L.t("exFAT: dosyalar bölünmez. Karta 1 MB'lık UEFI:NTFS açılış bölümü eklenir. "
                        + "exFAT sürücüsü imzasız olduğu için bilgisayarda Güvenli Önyükleme (Secure Boot) kapalı olmalı."));
            } else {
                n.append("ℹ ").append(L.t("FAT32: her UEFI bilgisayar doğrudan açar (en uyumlu)."));
            }
            note.setText(n);
            long main = cardBytes - (ex ? 2 : 1) * 1024 * 1024;
            layoutView.setText(ex
                    ? "[" + (g ? "GPT" : "MBR") + "] exFAT · Windows · " + DiskOps.sizeText(main) + "\n        + FAT · UEFI:NTFS · 1 MB"
                    : "[" + (g ? "GPT" : "MBR") + "] FAT32 · Windows · " + DiskOps.sizeText(main)
                    + (bios ? "\n        + BIOS açılış kodu (bootmgr)" : ""));
        };
        modeGroup.setOnCheckedChangeListener((gr, id) -> win.setVisibility(modeWin.isChecked() ? View.VISIBLE : View.GONE));
        tableGroup.setOnCheckedChangeListener((gr, id) -> update.run());
        legacy.setOnCheckedChangeListener((b, on) -> {
            if (syncing[0]) return;
            if (on) {
                if (info.tooBigForFat != null) {
                    result.setText(L.t("Bu ISO FAT32'ye sığmıyor; eski BIOS desteği verilemez."));
                    update.run();
                    return;
                }
                mbr.setChecked(true);
                fat.setChecked(true);
            } else {
                gpt.setChecked(true);
            }
            update.run();
        });
        fsGroup.setOnCheckedChangeListener((gr, id) -> update.run());
        update.run();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        new L.Builder(this)
                .setTitle("ISO yaz")
                .setView(scroll)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Devam", (d, w) -> {
                    if (modeDd.isChecked()) {
                        inspectImage(uri);
                        return;
                    }
                    WindowsUsb.Options o = new WindowsUsb.Options();
                    o.gpt = gpt.isChecked();
                    o.exfat = exf.isChecked();
                    o.clusterBytes = EXFAT_CLUSTERS[cluster.getSelectedItemPosition()];
                    o.label = label.getText().toString();
                    boolean opts = !info.hasUnattend;
                    o.bypassChecks = opts && bypass.isChecked();
                    o.localAccount = opts && local.isChecked();
                    o.skipPrivacy = opts && privacy.isChecked();
                    o.userName = opts && userBox.isChecked() ? userName.getText().toString().trim() : null;
                    o.verify = verify.isChecked();
                    if (!o.exfat && info.tooBigForFat != null) {
                        result.setText(L.t("Hata: ") + info.tooBigForFat + L.t(" 4 GB'tan büyük; exFAT seçin."));
                        return;
                    }
                    confirmWindows(uri, o, badBlocks.isChecked());
                })
                .show();
    }

    private byte[] readAsset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[65536];
            int k;
            while ((k = in.read(b)) > 0) o.write(b, 0, k);
            return o.toByteArray();
        }
    }

    private void confirmWindows(final Uri uri, final WindowsUsb.Options o, final boolean badBlocks) {
        if (storage == null || busy) return;
        new L.Builder(this)
                .setTitle("Windows kartı hazırlansın mı?")
                .setMessage("Karttaki BÜTÜN dosyalar silinecek ve geri getirilemeyecek.\n\n"
                        + "Kart: " + cardSize() + "\n"
                        + (o.exfat ? "exFAT + UEFI:NTFS" : "FAT32") + " • " + (o.gpt ? "GPT" : "MBR")
                        + (o.verify ? " • doğrulamalı" : "") + "\n\nİşlem kartın hızına göre 10-60 dakika "
                        + "sürebilir. Telefonu şarja takmanız önerilir.")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil ve hazırla", (d, w) -> {
                    final ContentResolver cr = getContentResolver();
                    try {
                        if (o.exfat) o.uefiNtfs = readAsset("uefi-ntfs.img");
                    } catch (IOException e) {
                        result.setText(L.t("Hata: UEFI:NTFS bölümü okunamadı"));
                        return;
                    }
                    runOp("Windows kartı hazırlanıyor", (s, p, c) -> {
                        if (badBlocks) {
                            String t = DiskOps.fakeTest(s, p, c);
                            if (t.startsWith("❌")) return t + "\n\nWindows kartı HAZIRLANMADI.";
                        }
                        try (PickedFile iso = new PickedFile(cr, uri)) {
                            WindowsUsb.Info fresh = WindowsUsb.inspect(iso.source);
                            final long bs = s.blockSize();
                            return WindowsUsb.write(s, iso.source, fresh, o,
                                    (done, total) -> p.onProgress(done * bs, total * bs), c);
                        }
                    });
                })
                .show();
    }

    // ---------------------------------------------------------------- yedekleme

    private void startBackup(final Uri uri) {
        final ContentResolver cr = getContentResolver();
        if (storage == null || busy) {
            deleteQuietly(cr, uri);
            return;
        }
        runOp("Kart yedekleniyor", (s, p, c) -> {
            boolean ok = false;
            try {
                OutputStream raw = cr.openOutputStream(uri);
                if (raw == null) throw new IOException("Yedek dosyası oluşturulamadı");
                long bytes;
                try (GZIPOutputStream gz = new GZIPOutputStream(
                        new BufferedOutputStream(raw, 65536), 65536)) {
                    bytes = DiskOps.backup(s, gz, p, c);
                }
                ok = true;
                return "Yedek alındı (" + DiskOps.sizeText(bytes) + " kart, sıkıştırılmış "
                        + ".img.gz dosyası).\n\nGeri yüklemek için \"İmaj yaz\" ile bu dosyayı "
                        + "seçin.";
            } finally {
                if (!ok) deleteQuietly(cr, uri);
            }
        });
    }

    private static void deleteQuietly(ContentResolver cr, Uri uri) {
        try {
            DocumentsContract.deleteDocument(cr, uri);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- silme

    private void askWipe() {
        if (storage == null || busy) return;
        String[] items = {
                "Hızlı sil (birkaç saniye; bölüm tablosunu ve dosya sistemini siler)",
                "Tam sil (kartın tamamını sıfırla doldurur; uzun sürer)"
        };
        new L.Builder(this)
                .setTitle("Kartı sil")
                .setItems(items, (d, which) -> confirmWipe(which == 1))
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void confirmWipe(final boolean full) {
        if (storage == null || busy) return;
        new L.Builder(this)
                .setTitle(full ? "Tam silme" : "Hızlı silme")
                .setMessage("Karttaki BÜTÜN dosyalar silinecek ve geri getirilemeyecek.\n\n"
                        + "Kart: " + cardSize() + "\n\nSildikten sonra kartı kullanmak için "
                        + "biçimlendirmeniz gerekir.")
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil", (d, w) -> runOp("Kart siliniyor", (s, p, c) -> {
                    DiskOps.wipe(s, full, p, c);
                    return "Kart silindi. Kullanmak için \"Biçimlendir\"e basın.";
                }))
                .show();
    }

    // ---------------------------------------------------------------- bilgi

    private void showInfo() {
        final String usbInfo = usbInfo();
        runOp("Kart bilgisi okunuyor", (s, p, c) -> {
            String name = s.name().isEmpty() ? "USB depolama" : s.name();
            return "Kart okuyucu: " + name + "\n" + usbInfo + s.describeUsb() + "\n"
                    + DiskInfo.describe(s);
        });
    }

    private String usbInfo() {
        UsbDevice d = device;
        if (d == null) return "";
        StringBuilder sb = new StringBuilder();
        try {
            if (d.getManufacturerName() != null) {
                sb.append("Üretici: ").append(d.getManufacturerName()).append('\n');
            }
            if (d.getProductName() != null) {
                sb.append("Ürün: ").append(d.getProductName()).append('\n');
            }
            sb.append(String.format(Locale.ROOT, "USB kimliği: %04X:%04X\n",
                    d.getVendorId(), d.getProductId()));
            String serial = d.getSerialNumber();
            if (serial != null) sb.append("Seri no: ").append(serial).append('\n');
        } catch (RuntimeException ignored) {
        }
        return sb.toString();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
