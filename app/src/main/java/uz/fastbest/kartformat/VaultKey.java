package uz.fastbest.kartformat;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Kasa parolasını Android Keystore'daki, yalnız parmak izi/yüz doğrulamasıyla kullanılabilen
 * bir anahtarla şifreleyip saklar. Parola düz metin olarak hiçbir yerde tutulmaz.
 */
public final class VaultKey {
    private VaultKey() {}

    private static final String ALIAS = "gm_vault_bio";

    public interface Result {
        void ok(String password);
    }

    public static boolean available(Context c) {
        if (Build.VERSION.SDK_INT < 28) return false;
        try {
            android.hardware.fingerprint.FingerprintManager fm =
                    (android.hardware.fingerprint.FingerprintManager) c.getSystemService(Context.FINGERPRINT_SERVICE);
            if (Build.VERSION.SDK_INT >= 29) {
                android.hardware.biometrics.BiometricManager bm = c.getSystemService(android.hardware.biometrics.BiometricManager.class);
                return bm != null && bm.canAuthenticate() == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
            }
            return fm != null && fm.isHardwareDetected() && fm.hasEnrolledFingerprints();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("vaultbio", Context.MODE_PRIVATE);
    }

    public static boolean has(Context c, String path) {
        return prefs(c).contains("d:" + path);
    }

    public static void forget(Context c, String path) {
        prefs(c).edit().remove("d:" + path).remove("i:" + path).apply();
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        if (!create) return null;
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true);
        if (Build.VERSION.SDK_INT >= 24) b.setInvalidatedByBiometricEnrollment(true);
        kg.init(b.build());
        return kg.generateKey();
    }

    private static void prompt(Activity a, String title, Cipher cipher, final Cb cb) {
        if (Build.VERSION.SDK_INT < 28) return;
        BiometricPrompt bp = new BiometricPrompt.Builder(a)
                .setTitle(L.t(title))
                .setNegativeButton(L.t("Parola ile"), a.getMainExecutor(), (d, w) -> { })
                .build();
        bp.authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(), a.getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                        cb.run(r.getCryptoObject().getCipher());
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence msg) {
                        if (code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                && code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                                && code != 13 /* negatif düğme */) {
                            android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
                });
    }

    private interface Cb {
        void run(Cipher c);
    }

    /** Parolayı parmak iziyle korunarak kaydeder. */
    public static void enroll(final Activity a, final String path, final String password, final Runnable done) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key(true));
            prompt(a, "Parmak izini kaydet", c, cipher -> {
                try {
                    byte[] enc = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
                    prefs(a).edit()
                            .putString("d:" + path, Base64.encodeToString(enc, Base64.NO_WRAP))
                            .putString("i:" + path, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                            .apply();
                    if (done != null) done.run();
                } catch (Exception e) {
                    android.widget.Toast.makeText(a, L.t("Kaydedilemedi: ") + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
                }
            });
        } catch (Exception e) {
            android.widget.Toast.makeText(a, L.t("Parmak izi kullanılamıyor: ") + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** Parmak iziyle parolayı çözer; başarısızsa false döner (parola sorulmalı). */
    public static boolean unlock(final Activity a, final String path, final Result r) {
        SharedPreferences p = prefs(a);
        String d = p.getString("d:" + path, null), iv = p.getString("i:" + path, null);
        if (d == null || iv == null || Build.VERSION.SDK_INT < 28) return false;
        try {
            SecretKey k = key(false);
            if (k == null) {
                forget(a, path);
                return false;
            }
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            final byte[] enc = Base64.decode(d, Base64.NO_WRAP);
            prompt(a, "Kasayı aç", c, cipher -> {
                try {
                    r.ok(new String(cipher.doFinal(enc), StandardCharsets.UTF_8));
                } catch (Exception e) {
                    forget(a, path);
                    android.widget.Toast.makeText(a, L.t("Parmak izi kaydı geçersiz; parolayla açın"), android.widget.Toast.LENGTH_LONG).show();
                }
            });
            return true;
        } catch (android.security.keystore.KeyPermanentlyInvalidatedException e) {
            forget(a, path);
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
