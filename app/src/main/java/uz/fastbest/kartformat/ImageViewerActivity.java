package uz.fastbest.kartformat;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Resim görüntüleyici: kaydırarak önceki/sonraki, iki parmak ve çift dokunuşla yakınlaştırma,
 * aşağı çekince kapanma, dokununca çubukları gizleme, GIF/WebP animasyonu, HEIC/AVIF, EXIF bilgisi.
 */
public class ImageViewerActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private ArrayList<String> paths;
    private int index;
    private int rotation;
    private FrameLayout root;
    private ImageView image;
    private TextView caption;
    private View topBar, bottomBar;
    private boolean barsShown = true;
    private float scale = 1f;
    private float tx;
    private float ty;
    private int token;
    private float dragY;
    private boolean dragging;
    private int bgColor;

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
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
        if (paths == null || paths.isEmpty()) {
            finish();
            return;
        }
        root = new FrameLayout(this);
        bgColor = Theme.LIGHT ? 0xFF101014 : Color.BLACK;
        root.setBackgroundColor(bgColor);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(0x99000000);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        bar.addView(button("←", v -> finish()));
        caption = new TextView(this);
        caption.setTextColor(Color.WHITE);
        caption.setTextSize(14);
        caption.setSingleLine(true);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        bar.addView(caption, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        root.addView(bar, lp);
        topBar = bar;

        LinearLayout bb = new LinearLayout(this);
        bb.setBackgroundColor(0x99000000);
        bb.setGravity(Gravity.CENTER);
        bb.setPadding(0, dp(4), 0, dp(4));
        bb.addView(action("⟳", "Döndür", v -> {
            rotation = (rotation + 90) % 360;
            load(0);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bb.addView(action("ⓘ", "Bilgi", v -> showInfo()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bb.addView(action("↗", "Paylaş", v -> share()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bb.addView(action("▣", "Ayarla", v -> setAs()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bb.addView(action("🗑", "Sil", v -> askDelete()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        bottomBar = bb;
        root.setFitsSystemWindows(true);
        setContentView(root);

        final ScaleGestureDetector sg = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        float ns = Math.max(1f, Math.min(8f, scale * d.getScaleFactor()));
                        float f = ns / scale;
                        float cx = d.getFocusX() - image.getWidth() / 2f;
                        float cy = d.getFocusY() - image.getHeight() / 2f;
                        tx = cx - (cx - tx) * f;
                        ty = cy - (cy - ty) * f;
                        scale = ns;
                        apply();
                        return true;
                    }
                });
        final GestureDetector gd = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapConfirmed(MotionEvent e) {
                        toggleBars();
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        float target = scale > 1.01f ? 1f : 2.5f;
                        float cx = e.getX() - image.getWidth() / 2f;
                        float cy = e.getY() - image.getHeight() / 2f;
                        float ntx = target == 1f ? 0 : -cx * (target - 1);
                        float nty = target == 1f ? 0 : -cy * (target - 1);
                        animateTo(target, ntx, nty);
                        return true;
                    }

                    @Override
                    public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                        if (scale <= 1.01f) {
                            if (e1 == null) return false;
                            float ddx = e2.getX() - e1.getX();
                            float ddy = e2.getY() - e1.getY();
                            if (dragging || (ddy > dp(16) && Math.abs(ddy) > Math.abs(ddx) * 1.4f)) {
                                dragging = true;
                                dragY = Math.max(0, ddy);
                                image.setTranslationY(dragY);
                                float k = Math.min(1f, dragY / dp(300));
                                image.setScaleX(1f - 0.15f * k);
                                image.setScaleY(1f - 0.15f * k);
                                root.getBackground().setAlpha((int) (255 * (1f - 0.7f * k)));
                                return true;
                            }
                            image.setTranslationX(ddx * 0.5f);
                            return true;
                        }
                        tx -= dx;
                        ty -= dy;
                        apply();
                        return true;
                    }

                    @Override
                    public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                        if (scale > 1.01f || e1 == null || dragging) return false;
                        float dx = e2.getX() - e1.getX();
                        if (Math.abs(dx) < dp(50) || Math.abs(vx) < Math.abs(vy)) return false;
                        go(dx < 0 ? 1 : -1);
                        return true;
                    }
                });
        image.setOnTouchListener((v, e) -> {
            sg.onTouchEvent(e);
            boolean used = gd.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    dragging = false;
                    if (dragY > dp(140)) {
                        image.animate().translationY(image.getHeight()).alpha(0f)
                                .setDuration(Motion.d(180)).setInterpolator(Motion.EMPH_ACCEL)
                                .withEndAction(this::finish).start();
                    } else {
                        image.animate().translationY(0).scaleX(1f).scaleY(1f)
                                .setDuration(Motion.d(200)).setInterpolator(Motion.EMPH_DECEL).start();
                        root.getBackground().setAlpha(255);
                    }
                    dragY = 0;
                } else if (scale <= 1.01f && image.getTranslationX() != 0 && !used) {
                    image.animate().translationX(0).setDuration(Motion.d(180))
                            .setInterpolator(Motion.EMPH_DECEL).start();
                }
            }
            return true;
        });
        load(0);
    }

    private TextView button(String t, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setTextColor(Color.WHITE);
        b.setTextSize(22);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        b.setOnClickListener(l);
        return b;
    }

    private View action(String icon, String name, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(56));
        TextView i = new TextView(this);
        i.setText(icon);
        i.setTextColor(Color.WHITE);
        i.setTextSize(20);
        i.setGravity(Gravity.CENTER);
        TextView n = new TextView(this);
        n.setText(L.t(name));
        n.setTextColor(0xCCFFFFFF);
        n.setTextSize(11);
        n.setGravity(Gravity.CENTER);
        b.addView(i);
        b.addView(n);
        b.setOnClickListener(l);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        }
        return b;
    }

    private void toggleBars() {
        barsShown = !barsShown;
        for (View v : new View[]{topBar, bottomBar}) {
            v.animate().cancel();
            if (barsShown) {
                v.setVisibility(View.VISIBLE);
                v.animate().alpha(1f).setDuration(Motion.d(200)).withEndAction(null).start();
            } else {
                v.animate().alpha(0f).setDuration(Motion.d(160))
                        .withEndAction(() -> v.setVisibility(View.GONE)).start();
            }
        }
        int flags = barsShown ? View.SYSTEM_UI_FLAG_VISIBLE
                : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void go(int d) {
        int n = index + d;
        if (n < 0 || n >= paths.size()) {
            image.animate().translationX(0).setDuration(Motion.d(180)).start();
            return;
        }
        index = n;
        rotation = 0;
        final int w = image.getWidth();
        image.animate().translationX(-d * w).alpha(0f).setDuration(Motion.d(150))
                .setInterpolator(Motion.EMPH_ACCEL)
                .withEndAction(() -> load(d)).start();
    }

    private void apply() {
        if (scale <= 1.01f) {
            tx = 0;
            ty = 0;
        } else {
            float mx = image.getWidth() * (scale - 1) / 2f;
            float my = image.getHeight() * (scale - 1) / 2f;
            tx = Math.max(-mx, Math.min(mx, tx));
            ty = Math.max(-my, Math.min(my, ty));
        }
        image.setScaleX(scale);
        image.setScaleY(scale);
        image.setTranslationX(tx);
        image.setTranslationY(ty);
    }

    private void animateTo(float s, float ntx, float nty) {
        final float s0 = scale, x0 = tx, y0 = ty;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Motion.d(250));
        a.setInterpolator(Motion.EMPH_DECEL);
        a.addUpdateListener(an -> {
            float f = (Float) an.getAnimatedValue();
            scale = s0 + (s - s0) * f;
            tx = x0 + (ntx - x0) * f;
            ty = y0 + (nty - y0) * f;
            apply();
        });
        a.start();
    }

    /** dir: 0 = yerinde, 1 = sağdan gelir, -1 = soldan gelir */
    private void load(final int dir) {
        final File f = new File(paths.get(index));
        caption.setText((index + 1) + "/" + paths.size() + "   " + f.getName());
        scale = 1f;
        apply();
        final int my = ++token;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        final int target = Math.max(dm.widthPixels, dm.heightPixels);
        final int rot = rotation;
        io.execute(() -> {
            Drawable anim = null;
            Bitmap b = null;
            if (Build.VERSION.SDK_INT >= 28) {
                try {
                    android.graphics.ImageDecoder.Source src = android.graphics.ImageDecoder.createSource(f);
                    Drawable d = android.graphics.ImageDecoder.decodeDrawable(src, (dec, info, s) -> {
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        int ss = 1;
                        while (w / ss > target * 2 || h / ss > target * 2) ss *= 2;
                        if (ss > 1) dec.setTargetSampleSize(ss);
                    });
                    if (d instanceof android.graphics.drawable.AnimatedImageDrawable) {
                        anim = d;
                    } else if (d instanceof android.graphics.drawable.BitmapDrawable) {
                        b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                    }
                } catch (Throwable ignored) {
                }
            }
            if (anim == null && b == null) {
                b = decode(f, target);
                if (b != null) b = rotate(b, exifRotation(f));
            }
            if (b != null && rot != 0) b = rotate(b, rot);
            final Bitmap fb = b;
            final Drawable fa = anim;
            main.post(() -> {
                if (my != token) return;
                if (fb == null && fa == null) {
                    caption.setText(f.getName() + "  " + L.t("(açılamadı)"));
                    image.setImageDrawable(null);
                } else if (fa != null) {
                    image.setImageDrawable(fa);
                    ((android.graphics.drawable.Animatable) fa).start();
                } else {
                    image.setImageBitmap(fb);
                }
                image.setRotation(0);
                if (dir != 0) {
                    image.setTranslationX(dir * image.getWidth() * 0.3f);
                    image.setAlpha(0f);
                    image.animate().translationX(0).alpha(1f).setDuration(Motion.d(200))
                            .setInterpolator(Motion.EMPH_DECEL).start();
                } else {
                    image.setAlpha(1f);
                }
            });
        });
    }

    private static Bitmap rotate(Bitmap b, int deg) {
        if (deg % 360 == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(deg);
        try {
            return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        } catch (OutOfMemoryError e) {
            return b;
        }
    }

    private static Bitmap decode(File f, int target) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (o.outWidth <= 0) return null;
            int s = 1;
            while (o.outWidth / s > target * 2 || o.outHeight / s > target * 2) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int exifRotation(File f) {
        try {
            int o = new ExifInterface(f.getAbsolutePath()).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (Exception ignored) {
        }
        return 0;
    }

    private void showInfo() {
        File f = new File(paths.get(index));
        StringBuilder sb = new StringBuilder();
        sb.append(L.t("Ad")).append(": ").append(f.getName()).append('\n');
        sb.append(L.t("Boyut")).append(": ").append(DiskOps.sizeText(f.length())).append('\n');
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        if (o.outWidth > 0) {
            sb.append(L.t("Çözünürlük")).append(": ").append(o.outWidth).append(" × ").append(o.outHeight)
                    .append(String.format(Locale.ROOT, "  (%.1f MP)", o.outWidth * (double) o.outHeight / 1e6)).append('\n');
        }
        sb.append(L.t("Değiştirilme")).append(": ")
                .append(DateFormat.getDateTimeInstance().format(new Date(f.lastModified()))).append('\n');
        try {
            ExifInterface e = new ExifInterface(f.getAbsolutePath());
            String[][] tags = {
                    {ExifInterface.TAG_DATETIME, "Çekim tarihi"},
                    {ExifInterface.TAG_MAKE, "Üretici"},
                    {ExifInterface.TAG_MODEL, "Model"},
                    {ExifInterface.TAG_F_NUMBER, "Diyafram"},
                    {ExifInterface.TAG_EXPOSURE_TIME, "Pozlama (sn)"},
                    {ExifInterface.TAG_ISO_SPEED_RATINGS, "ISO"},
                    {ExifInterface.TAG_FOCAL_LENGTH, "Odak uzaklığı"},
                    {ExifInterface.TAG_FLASH, "Flaş"},
            };
            boolean any = false;
            for (String[] t : tags) {
                String v = e.getAttribute(t[0]);
                if (v == null || v.trim().isEmpty()) continue;
                if (!any) {
                    sb.append("\nEXIF\n");
                    any = true;
                }
                sb.append(L.t(t[1])).append(": ").append(v.trim()).append('\n');
            }
            float[] ll = new float[2];
            if (e.getLatLong(ll)) {
                sb.append(L.t("Konum")).append(": ")
                        .append(String.format(Locale.ROOT, "%.5f, %.5f", ll[0], ll[1])).append('\n');
                final float lat = ll[0], lon = ll[1];
                new L.Builder(this).setTitle("Bilgi").setMessage(sb.toString())
                        .setPositiveButton("Tamam", null)
                        .setNeutralButton("Haritada aç", (d, w) -> {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW,
                                        Uri.parse("geo:" + lat + "," + lon + "?q=" + lat + "," + lon)));
                            } catch (RuntimeException ignored) {
                            }
                        }).show();
                return;
            }
        } catch (Exception ignored) {
        }
        new L.Builder(this).setTitle("Bilgi").setMessage(sb.toString())
                .setPositiveButton("Tamam", null).show();
    }

    private Uri uri() {
        return FileProvider.getUriForFile(this, getPackageName() + ".files", new File(paths.get(index)));
    }

    private void share() {
        try {
            Intent i = new Intent(Intent.ACTION_SEND).setType("image/*")
                    .putExtra(Intent.EXTRA_STREAM, uri())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, L.t("Paylaş")));
        } catch (RuntimeException ignored) {
        }
    }

    /** Duvar kâğıdı, kişi resmi vb. olarak ayarla. */
    private void setAs() {
        try {
            Intent i = new Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri(), "image/*")
                    .putExtra("mimeType", "image/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, L.t("Şu olarak ayarla")));
        } catch (RuntimeException ignored) {
        }
    }

    private void askDelete() {
        final File f = new File(paths.get(index));
        new L.Builder(this).setTitle("Silinsin mi?").setMessage(f.getName())
                .setNegativeButton("Vazgeç", null)
                .setPositiveButton("Sil", (d, w) -> {
                    if (!f.delete()) {
                        android.widget.Toast.makeText(this, L.t("Silinemedi"), android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    setResult(RESULT_OK);
                    paths.remove(index);
                    if (paths.isEmpty()) {
                        finish();
                        return;
                    }
                    if (index >= paths.size()) index = paths.size() - 1;
                    rotation = 0;
                    load(1);
                }).show();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
