package uz.fastbest.kartformat;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.provider.Settings;
import android.view.animation.PathInterpolator;

/** Uygulama genelinde ortak hareket kuralları (Material: giriş yavaşlayarak, çıkış hızlanarak). */
public final class Motion {
    private Motion() {}

    public static final TimeInterpolator STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);
    public static final TimeInterpolator EMPH_DECEL = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    public static final TimeInterpolator EMPH_ACCEL = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);

    public static final long MICRO = 120;
    public static final long SHORT = 200;
    public static final long MEDIUM = 300;
    public static final long LONG = 400;

    private static float scale = 1f;

    /** Sistem "animasyon ölçeği" ayarını okur (0 = animasyonlar kapalı). */
    public static void init(Context c) {
        try {
            scale = Settings.Global.getFloat(c.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Exception e) {
            scale = 1f;
        }
    }

    public static boolean off() {
        return scale == 0f;
    }

    public static long d(long ms) {
        return off() ? 0 : ms;
    }
}
