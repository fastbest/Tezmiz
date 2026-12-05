package uz.fastbest.kartformat;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** PDF görüntüleyici: kaydırma, iki parmak/çift dokunma yakınlaştırma, gece kipi, sayfaya git, son sayfayı hatırlar. */
public class PdfActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private PdfRenderer pdf;
    private ParcelFileDescriptor fd;
    private LruCache<Integer, Bitmap> cache;
    private int width;
    private TextView pageLabel;
    private RecyclerView list;
    private LinearLayoutManager lm;
    private String path;
    private boolean night;
    private float zoom = 1f;
    private static final ColorMatrixColorFilter INVERT = new ColorMatrixColorFilter(new ColorMatrix(new float[]{
            -1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0}));

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    /** İki parmakla yakınlaştırılabilen kapsayıcı (listeyi ölçekler, yatay kaydırır). */
    final class ZoomFrame extends FrameLayout {
        final ScaleGestureDetector sg;
        final GestureDetector gd;
        float lastX;
        boolean panning;

        ZoomFrame() {
            super(PdfActivity.this);
            sg = new ScaleGestureDetector(PdfActivity.this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    setZoom(zoom * d.getScaleFactor(), d.getFocusX());
                    return true;
                }
            });
            gd = new GestureDetector(PdfActivity.this, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    setZoom(zoom > 1.05f ? 1f : 2f, e.getX());
                    return true;
                }
            });
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            sg.onTouchEvent(e);
            gd.onTouchEvent(e);
            if (e.getPointerCount() > 1) return true;
            if (zoom > 1.01f) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lastX = e.getX();
                        break;
                    case MotionEvent.ACTION_MOVE:
                        list.setTranslationX(clampX(list.getTranslationX() + e.getX() - lastX));
                        lastX = e.getX();
                        break;
                }
            }
            return sg.isInProgress();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            sg.onTouchEvent(e);
            return true;
        }
    }

    private float clampX(float x) {
        float m = list.getWidth() * (zoom - 1) / 2f;
        return Math.max(-m, Math.min(m, x));
    }

    private void setZoom(float z, float fx) {
        z = Math.max(1f, Math.min(4f, z));
        float old = zoom;
        zoom = z;
        list.setScaleX(z);
        list.setScaleY(z);
        list.setPivotY(list.getHeight() / 2f);
        float cx = fx - list.getWidth() / 2f;
        list.setTranslationX(z <= 1.01f ? 0 : clampX(cx - (cx - list.getTranslationX()) * z / old));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(Theme.widgetTheme(this));
        super.onCreate(savedInstanceState);
        L.init(this);
        Theme.apply(this);
        path = getIntent().getStringExtra("path");
        night = getSharedPreferences("pdf", MODE_PRIVATE).getBoolean("night", false);
        try {
            fd = ParcelFileDescriptor.open(new File(path), ParcelFileDescriptor.MODE_READ_ONLY);
            pdf = new PdfRenderer(fd);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, L.t("PDF açılamadı: " + e.getMessage()),
                    android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        width = getResources().getDisplayMetrics().widthPixels;
        int mem = (int) Math.min(Runtime.getRuntime().maxMemory() / 6, 96L << 20);
        cache = new LruCache<Integer, Bitmap>(mem) {
            @Override
            protected int sizeOf(Integer k, Bitmap b) {
                return b.getByteCount();
            }
        };
        FrameLayout root = new ZoomFrame();
        root.setBackgroundColor(night ? 0xFF111111 : 0xFF808080);
        list = new RecyclerView(this);
        lm = new LinearLayoutManager(this);
        list.setLayoutManager(lm);
        list.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
                ImageView iv = new ImageView(PdfActivity.this);
                iv.setAdjustViewBounds(true);
                iv.setBackgroundColor(Color.WHITE);
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 8;
                iv.setLayoutParams(lp);
                return new RecyclerView.ViewHolder(iv) { };
            }

            @Override
            public void onBindViewHolder(RecyclerView.ViewHolder h, int pos) {
                ImageView iv = (ImageView) h.itemView;
                iv.setTag(pos);
                iv.setColorFilter(night ? INVERT : null);
                iv.setBackgroundColor(night ? Color.BLACK : Color.WHITE);
                Bitmap b = cache.get(pos);
                if (b != null) {
                    iv.setImageBitmap(b);
                    iv.setMinimumHeight(0);
                    return;
                }
                iv.setImageDrawable(null);
                iv.setMinimumHeight((int) (width * 1.41f));
                io.execute(() -> {
                    Bitmap bm = render(pos);
                    if (bm == null) return;
                    main.post(() -> {
                        cache.put(pos, bm);
                        if (Integer.valueOf(pos).equals(iv.getTag())) {
                            iv.setImageBitmap(bm);
                            iv.setMinimumHeight(0);
                        }
                    });
                });
            }

            @Override
            public int getItemCount() {
                return pdf.getPageCount();
            }
        });
        root.addView(list);
        pageLabel = new TextView(this);
        pageLabel.setTextColor(Color.WHITE);
        pageLabel.setBackground(null);
        pageLabel.setTextSize(13);
        pageLabel.setBackgroundColor(Theme.alpha(Theme.ACCENT, 0xDD));
        pageLabel.setPadding(dp(16), dp(10), dp(16), dp(10));
        android.graphics.drawable.GradientDrawable pg = new android.graphics.drawable.GradientDrawable();
        pg.setColor(Theme.alpha(Theme.ACCENT, 0xDD));
        pg.setCornerRadius(dp(20));
        pageLabel.setBackground(pg);
        pageLabel.setOnClickListener(v -> askPage());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        plp.bottomMargin = dp(16);
        root.addView(pageLabel, plp);
        TextView nb = new TextView(this);
        nb.setText("☾");
        nb.setTextSize(20);
        nb.setTextColor(Color.WHITE);
        nb.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable ng = new android.graphics.drawable.GradientDrawable();
        ng.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ng.setColor(0x99000000);
        nb.setBackground(ng);
        nb.setOnClickListener(v -> {
            night = !night;
            getSharedPreferences("pdf", MODE_PRIVATE).edit().putBoolean("night", night).apply();
            root.setBackgroundColor(night ? 0xFF111111 : 0xFF808080);
            list.getAdapter().notifyDataSetChanged();
        });
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.BOTTOM | Gravity.END);
        nlp.setMargins(0, 0, dp(16), dp(16));
        root.addView(nb, nlp);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView rv, int dx, int dy) {
                showPage(lm.findFirstVisibleItemPosition());
            }
        });
        int last = getSharedPreferences("pdf", MODE_PRIVATE).getInt("p:" + path, 0);
        if (last > 0 && last < pdf.getPageCount()) lm.scrollToPosition(last);
        showPage(last);
        root.setFitsSystemWindows(true);
        setContentView(root);
        setTitle(new File(path).getName());
    }

    private void askPage() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setHint("1 – " + pdf.getPageCount());
        e.setTextColor(Theme.TXT);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        new L.Builder(this).setTitle("Sayfaya git").setView(box)
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Git", (d, w) -> {
                    try {
                        int n = Integer.parseInt(e.getText().toString().trim()) - 1;
                        lm.scrollToPositionWithOffset(Math.max(0, Math.min(pdf.getPageCount() - 1, n)), 0);
                    } catch (NumberFormatException ignored) {
                    }
                }).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (lm != null && path != null) {
            getSharedPreferences("pdf", MODE_PRIVATE).edit()
                    .putInt("p:" + path, Math.max(0, lm.findFirstVisibleItemPosition())).apply();
        }
    }

    private void showPage(int p) {
        pageLabel.setText(String.format(Locale.ROOT, "%d / %d", Math.max(0, p) + 1, pdf.getPageCount()));
    }

    /** PdfRenderer aynı anda tek sayfa açabilir; iş parçacığı tek olduğundan güvenli. */
    private Bitmap render(int i) {
        try {
            synchronized (this) {
                if (pdf == null) return null;
                PdfRenderer.Page pg = pdf.openPage(i);
                try {
                    int w = Math.min((int) (width * 1.5f), 2000);
                    int h = Math.max(1, Math.round(w * (float) pg.getHeight() / pg.getWidth()));
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);
                    pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return b;
                } finally {
                    pg.close();
                }
            }
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        synchronized (this) {
            try {
                if (pdf != null) pdf.close();
                if (fd != null) fd.close();
            } catch (Exception ignored) {
            }
            pdf = null;
        }
        super.onDestroy();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
