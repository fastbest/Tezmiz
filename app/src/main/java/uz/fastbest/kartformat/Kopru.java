package uz.fastbest.kartformat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Environment;
import android.util.Base64;

import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Claude köprüsü. Claude, GitHub deposunun köprü dalında "komutlar/ID.json" dosyası oluşturur;
 * uygulama komutu telefonda uygular ve sonucu "sonuclar/ID.json" olarak geri yazar.
 * Silme komutları telefonda kullanıcı onaylamadan çalışmaz. Ayrıntılar: KOPRU.md
 */
final class Kopru {

    static final String PREFS = "kopru";
    static final String DEF_REPO = "mafiiree-collab/Video-retim-", DEF_BRANCH = "kopru";
    private static final long MAX_UP = 25L * 1024 * 1024;
    private static final int MAX_LIST = 3000, MAX_FIND = 500;
    private static final Object LOCK = new Object(), LOGLOCK = new Object();
    private static final String CH_ONAY = "kopru_onay";
    private static final int NID_ONAY = 4062;

    private Kopru() {
    }

    // ------------------------------------------------------------------ canlı durum (Claude ekranı ve bildirim)

    /** Şu an yapılan iş; boştaysa null. */
    static volatile String isAd;
    /** Komut listesinde kaçıncı adım / toplam. */
    static volatile int adim, adimToplam;
    /** Bayt ilerlemesi (indirme, zip açma); bilinmiyorsa -1. */
    static volatile long bayt = -1, baytToplam = -1;

    private static void progress(long done, long total) {
        bayt = done;
        baytToplam = total;
    }

    /** Ekranda gösterilecek yüzde; bilinmiyorsa -1. */
    static int percent() {
        long b = bayt, t = baytToplam;
        if (t > 0 && b >= 0) return (int) Math.min(100, b * 100 / t);
        int a = adim, n = adimToplam;
        if (n > 1) return Math.min(100, a * 100 / n);
        return -1;
    }

    /** İşlem geçmişi (en yeni başta, en çok 100). */
    static JSONArray history(Context c) {
        try {
            return new JSONArray(sp(c).getString("gecmis", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static void addHistory(Context c, String id, JSONObject res) {
        try {
            JSONArray old = history(c), out = new JSONArray();
            int ok = 0, bad = 0;
            StringBuilder err = new StringBuilder();
            JSONArray a = res.optJSONArray("sonuclar");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if ("tamam".equals(o.optString("durum"))) ok++;
                else {
                    bad++;
                    if (err.length() < 300) err.append(o.optString("islem")).append(": ")
                            .append(o.optString("mesaj", o.optString("durum"))).append('\n');
                }
            } else if (res.has("hata")) {
                bad++;
                err.append(res.optString("hata"));
            }
            JSONObject h = new JSONObject().put("id", id).put("zaman", System.currentTimeMillis())
                    .put("ozet", describeResult(res)).put("tamam", ok).put("hata", bad)
                    .put("hatalar", err.toString().trim());
            out.put(h);
            for (int i = 0; i < old.length() && out.length() < 100; i++) out.put(old.get(i));
            sp(c).edit().putString("gecmis", out.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    /** Sonucu insan diliyle tek satırda anlatır. */
    private static String describeResult(JSONObject res) {
        JSONArray a = res.optJSONArray("sonuclar");
        if (a == null) return res.optString("hata", "?");
        java.util.LinkedHashMap<String, Integer> cnt = new java.util.LinkedHashMap<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            String k = o.optString("islem");
            cnt.put(k, (cnt.containsKey(k) ? cnt.get(k) : 0) + 1);
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : cnt.entrySet()) {
            if (b.length() > 0) b.append(", ");
            String n = nice(e.getKey());
            b.append(e.getValue() > 1 ? e.getValue() + " × " + n : n);
        }
        if (a.length() == 1) {
            JSONObject o = a.optJSONObject(0);
            if (o != null) {
                String y = o.optString("yol", o.optString("hedef", o.optString("arsiv", "")));
                if (!y.isEmpty()) b.append(": ").append(y);
            }
        }
        return b.toString();
    }

    static String nice(String op) {
        switch (op) {
            case "listele": return "listeleme";
            case "ara": return "arama";
            case "bilgi": return "bilgi";
            case "adlandir": return "ad değiştirme";
            case "tasi": return "taşıma";
            case "kopyala": return "kopyalama";
            case "klasor": return "klasör açma";
            case "sil": return "silme";
            case "zip_ac": return "zip açma";
            case "zipla": return "zip yapma";
            case "gonder": return "dosya gönderme";
            case "indir": return "dosya alma";
            case "url_indir": return "indirme";
            case "zip_sil": return "zip silme";
            case "oku": return "okuma";
            case "yaz": return "düzenleme";
            case "ozet": return "doğrulama";
            case "guncelleme": return "güncelleme kontrolü";
            default: return op;
        }
    }

    // ------------------------------------------------------------------ ayarlar

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String token(Context c) {
        return sp(c).getString("token", "").trim();
    }

    static String repo(Context c) {
        String r = sp(c).getString("repo", DEF_REPO).trim();
        return r.isEmpty() ? DEF_REPO : r;
    }

    static String branch(Context c) {
        String b = sp(c).getString("branch", DEF_BRANCH).trim();
        return b.isEmpty() ? DEF_BRANCH : b;
    }

    static void log(Context c, String s) {
        String t = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.US).format(new Date());
        synchronized (LOGLOCK) {
            SharedPreferences p = sp(c);
            String[] lines = (t + "  " + s + "\n" + p.getString("log", "")).split("\n");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < lines.length && i < 80; i++) b.append(lines[i]).append('\n');
            p.edit().putString("log", b.toString()).apply();
        }
    }

    // ------------------------------------------------------------------ GitHub

    private static final class Resp {
        int code;
        byte[] body = new byte[0];
        String etag;

        String text() {
            try {
                return new String(body, "UTF-8");
            } catch (IOException e) {
                return "";
            }
        }

        String msg() {
            try {
                return new JSONObject(text()).optString("message", "");
            } catch (JSONException e) {
                return "";
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        int n;
        try {
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
        } finally {
            in.close();
        }
        return o.toByteArray();
    }

    private static Resp http(Context c, String method, String path, String json, String accept, String ifNone)
            throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL("https://api.github.com" + path).openConnection();
        try {
            h.setConnectTimeout(20000);
            h.setReadTimeout(120000);
            h.setUseCaches(false);
            h.setRequestMethod(method);
            h.setRequestProperty("Authorization", "Bearer " + token(c));
            h.setRequestProperty("Accept", accept == null ? "application/vnd.github+json" : accept);
            h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            h.setRequestProperty("User-Agent", "GravityManager-Kopru");
            if (ifNone != null) h.setRequestProperty("If-None-Match", ifNone);
            if (json != null) {
                byte[] b = json.getBytes("UTF-8");
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                h.setFixedLengthStreamingMode(b.length);
                OutputStream o = h.getOutputStream();
                o.write(b);
                o.close();
            }
            Resp r = new Resp();
            r.code = h.getResponseCode();
            r.etag = h.getHeaderField("ETag");
            InputStream in = r.code >= 400 ? h.getErrorStream() : r.code == 304 ? null : h.getInputStream();
            if (in != null) r.body = readAll(in);
            return r;
        } finally {
            h.disconnect();
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (IOException e) {
            return s;
        }
    }

    private static String contents(Context c, String path) {
        StringBuilder b = new StringBuilder("/repos/").append(repo(c)).append("/contents");
        for (String seg : path.split("/")) if (!seg.isEmpty()) b.append('/').append(enc(seg));
        return b.append("?ref=").append(enc(branch(c))).toString();
    }

    private static void putFile(Context c, String path, byte[] data, String message) throws Exception {
        putFile(c, path, data, message, false);
    }

    /** yeni=true: dosyanın olmadığı varsayılır, önce sha sorulmaz (bir istek daha az). */
    private static void putFile(Context c, String path, byte[] data, String message, boolean yeni) throws Exception {
        String sha = null;
        if (!yeni) {
            Resp g = http(c, "GET", contents(c, path), null, null, null);
            if (g.code == 200) sha = new JSONObject(g.text()).optString("sha", null);
        }
        StringBuilder u = new StringBuilder("/repos/").append(repo(c)).append("/contents");
        for (String seg : path.split("/")) if (!seg.isEmpty()) u.append('/').append(enc(seg));
        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("branch", branch(c));
        body.put("content", Base64.encodeToString(data, Base64.NO_WRAP));
        if (sha != null) body.put("sha", sha);
        Resp r = http(c, "PUT", u.toString(), body.toString(), null, null);
        if (yeni && (r.code == 422 || r.code == 409)) {
            putFile(c, path, data, message, false);
            return;
        }
        if (r.code != 200 && r.code != 201) throw new IOException("GitHub yazma hatası " + r.code + " " + r.msg());
    }

    /** Ayarları dener; kullanıcıya gösterilecek kısa bir sonuç döndürür. */
    static String test(Context c) {
        if (token(c).isEmpty()) return "Token girilmemiş.";
        try {
            Resp r = http(c, "GET", "/repos/" + repo(c), null, null, null);
            if (r.code == 401) return "Token geçersiz (401).";
            if (r.code == 404) return "Depo bulunamadı ya da token'ın bu depoya izni yok: " + repo(c);
            if (r.code != 200) return "GitHub hatası " + r.code + " " + r.msg();
            boolean push = new JSONObject(r.text()).optJSONObject("permissions") == null
                    || new JSONObject(r.text()).getJSONObject("permissions").optBoolean("push", true);
            Resp b = http(c, "GET", "/repos/" + repo(c) + "/branches/" + enc(branch(c)), null, null, null);
            if (b.code == 404) return "Depo tamam ama '" + branch(c) + "' dalı yok.";
            if (b.code != 200) return "Dal kontrolü hatası " + b.code + " " + b.msg();
            return push ? "Bağlantı tamam ✓  " + repo(c) + " / " + branch(c)
                    : "Depo okunuyor ama token'ın yazma (Contents: Read and write) izni yok.";
        } catch (Exception e) {
            return "Bağlantı hatası: " + e.getMessage();
        }
    }

    // ------------------------------------------------------------------ eşitleme

    /** Onay bekleyen komutlar: id → komut metni. */
    static JSONObject waiting(Context c) {
        try {
            return new JSONObject(sp(c).getString("wait", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** Kullanıcının onay/red kararı; bir sonraki eşitlemede uygulanır. */
    static void decide(Context c, String id, boolean ok) {
        synchronized (LOCK) {
            try {
                JSONObject k = new JSONObject(sp(c).getString("karar", "{}"));
                k.put(id, ok ? "onay" : "red");
                sp(c).edit().putString("karar", k.toString()).apply();
            } catch (JSONException ignored) {
            }
        }
    }

    /** Bir eşitleme turu. Çalışan komut sayısını döndürür. */
    static int sync(Context c) throws Exception {
        synchronized (LOCK) {
            try {
                return syncLocked(c);
            } finally {
                isAd = null;
                adim = adimToplam = 0;
                progress(-1, -1);
            }
        }
    }

    private static int syncLocked(Context c) throws Exception {
        {
            if (token(c).isEmpty()) throw new IOException("GitHub token girilmemiş");
            SharedPreferences p = sp(c);
            Set<String> done = new HashSet<>(p.getStringSet("done", new HashSet<String>()));
            JSONObject wait = waiting(c);
            JSONObject karar = new JSONObject(p.getString("karar", "{}"));
            int ran = 0;

            // 1) Telefonda onaylanan / reddedilen silme komutları
            List<String> kk = new ArrayList<>();
            for (Iterator<String> it = karar.keys(); it.hasNext(); ) kk.add(it.next());
            for (String id : kk) {
                String txt = wait.optString(id, null);
                if (txt != null) {
                    JSONArray list = parse(txt);
                    JSONObject res = "onay".equals(karar.optString(id))
                            ? execute(c, id, list) : rejected(id, list);
                    putFile(c, "sonuclar/" + id + ".json", res.toString(2).getBytes("UTF-8"), "sonuç: " + id, true);
                    addHistory(c, id, res);
                    log(c, id + ": " + ("onay".equals(karar.optString(id)) ? "onaylandı ve uygulandı" : "reddedildi"));
                    ran++;
                }
                done.add(id);
                wait.remove(id);
                karar.remove(id);
                p.edit().putStringSet("done", new HashSet<>(done)).putString("wait", wait.toString())
                        .putString("karar", karar.toString()).apply();
            }

            // 2) Yeni komutlar
            Resp r = http(c, "GET", contents(c, "komutlar"), null, null, p.getString("etag", null));
            p.edit().putLong("last", System.currentTimeMillis()).apply();
            if (r.code == 304) {
                if (ran > 0) p.edit().putLong("active", System.currentTimeMillis()).apply();
                return ran;
            }
            p.edit().putLong("active", System.currentTimeMillis()).apply();
            if (r.code == 404) return ran;
            if (r.code == 401) throw new IOException("Token geçersiz (401)");
            if (r.code != 200) throw new IOException("GitHub " + r.code + " " + r.msg());
            JSONArray arr = new JSONArray(r.text());
            List<String> ids = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String n = o.optString("name");
                if ("file".equals(o.optString("type")) && n.endsWith(".json")) ids.add(n.substring(0, n.length() - 5));
            }
            Collections.sort(ids);
            boolean unknown = false;
            for (String id : ids) if (!done.contains(id) && !wait.has(id)) unknown = true;
            if (unknown) {
                // Uygulama yeniden kurulduysa eski komutlar ikinci kez çalışmasın
                Resp s = http(c, "GET", contents(c, "sonuclar"), null, null, null);
                if (s.code == 200) {
                    JSONArray sa = new JSONArray(s.text());
                    for (int i = 0; i < sa.length(); i++) {
                        String n = sa.getJSONObject(i).optString("name");
                        if (n.endsWith(".json")) done.add(n.substring(0, n.length() - 5));
                    }
                }
            }
            int newWait = 0;
            for (String id : ids) {
                if (done.contains(id) || wait.has(id)) continue;
                Resp f = http(c, "GET", contents(c, "komutlar/" + id + ".json"), null,
                        "application/vnd.github.raw", null);
                if (f.code != 200) throw new IOException("Komut okunamadı " + id + ": " + f.code);
                String txt = f.text();
                JSONObject res;
                try {
                    JSONArray list = parse(txt);
                    if (needsApproval(list)) {
                        wait.put(id, txt);
                        p.edit().putString("wait", wait.toString()).apply();
                        log(c, id + ": silme komutu, telefonda onay bekliyor");
                        newWait++;
                        continue;
                    }
                    res = execute(c, id, list);
                } catch (JSONException e) {
                    res = new JSONObject().put("id", id).put("zaman", now())
                            .put("hata", "Komut JSON değil: " + e.getMessage());
                }
                putFile(c, "sonuclar/" + id + ".json", res.toString(2).getBytes("UTF-8"), "sonuç: " + id, true);
                    addHistory(c, id, res);
                log(c, id + ": " + summary(res));
                done.add(id);
                p.edit().putStringSet("done", new HashSet<>(done)).apply();
                ran++;
            }
            p.edit().putString("etag", r.etag).putLong("active", System.currentTimeMillis()).apply();
            if (newWait > 0) notifyApproval(c, wait.length());
            return ran;
        }
    }

    private static String summary(JSONObject res) {
        JSONArray a = res.optJSONArray("sonuclar");
        if (a == null) return res.optString("hata", "?");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (b.length() > 0) b.append(", ");
            b.append(o.optString("islem")).append(' ').append(o.optString("durum"));
        }
        return b.toString();
    }

    static JSONArray parse(String txt) throws JSONException {
        String t = txt.trim();
        if (t.startsWith("[")) return new JSONArray(t);
        JSONObject o = new JSONObject(t);
        JSONArray k = o.optJSONArray("komutlar");
        return k != null ? k : new JSONArray().put(o);
    }

    private static boolean needsApproval(JSONArray list) {
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o != null && "sil".equals(op(o))) return true;
        }
        return false;
    }

    /** Onay ekranında gösterilecek kısa açıklama. */
    static String describe(String txt) {
        try {
            JSONArray l = parse(txt);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.optJSONObject(i);
                if (o == null) continue;
                b.append("• ").append(op(o)).append(": ").append(o.optString("yol", ""));
                if (o.has("hedef")) b.append(" → ").append(o.optString("hedef"));
                if (o.has("yeni_ad")) b.append(" → ").append(o.optString("yeni_ad"));
                b.append('\n');
            }
            return b.toString().trim();
        } catch (JSONException e) {
            return txt;
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
    }

    private static JSONObject rejected(String id, JSONArray list) throws JSONException {
        JSONObject out = new JSONObject().put("id", id).put("zaman", now());
        JSONArray a = new JSONArray();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            a.put(new JSONObject().put("islem", o == null ? "?" : op(o)).put("durum", "reddedildi")
                    .put("mesaj", "Kullanıcı telefonda reddetti"));
        }
        return out.put("sonuclar", a);
    }

    private static JSONObject execute(Context c, String id, JSONArray list) throws JSONException {
        JSONObject out = new JSONObject().put("id", id).put("zaman", now())
                .put("cihaz", Build.MANUFACTURER + " " + Build.MODEL);
        JSONArray a = new JSONArray();
        adimToplam = list.length();
        for (int i = 0; i < list.length(); i++) {
            JSONObject cmd = list.optJSONObject(i);
            JSONObject r = new JSONObject();
            adim = i;
            progress(-1, -1);
            if (cmd != null) {
                String y = cmd.optString("yol", cmd.optString("hedef", cmd.optString("url", "")));
                if (y.contains("/")) y = y.substring(y.lastIndexOf('/') + 1);
                isAd = nice(op(cmd)) + (y.isEmpty() ? "" : ": " + y);
            }
            if (cmd == null) {
                a.put(r.put("durum", "hata").put("mesaj", "Komut nesne değil"));
                continue;
            }
            r.put("islem", op(cmd));
            try {
                runOne(c, cmd, r);
                r.put("durum", "tamam");
            } catch (Throwable e) {
                r.put("durum", "hata").put("mesaj", e.getMessage() == null ? e.toString() : e.getMessage());
            }
            a.put(r);
        }
        adim = list.length();
        return out.put("sonuclar", a);
    }

    // ------------------------------------------------------------------ dosya işlemleri

    private static String op(JSONObject cmd) {
        String o = cmd.optString("islem", cmd.optString("op", "")).trim().toLowerCase(Locale.US);
        switch (o) {
            case "list": case "ls": return "listele";
            case "info": case "stat": return "bilgi";
            case "rename": return "adlandir";
            case "move": case "mv": return "tasi";
            case "copy": case "cp": return "kopyala";
            case "mkdir": return "klasor";
            case "delete": case "rm": return "sil";
            case "unzip": case "extract": return "zip_ac";
            case "zip": return "zipla";
            case "upload": return "gonder";
            case "download": return "indir";
            case "find": case "search": return "ara";
            case "read": case "cat": return "oku";
            case "write": return "yaz";
            case "hash": case "sha256": return "ozet";
            default: return o;
        }
    }

    /** Claude'un erişebildiği tek klasör: Dahili depolama/Claude. Dışına çıkılamaz. */
    static File root() {
        return new File(Environment.getExternalStorageDirectory(), "Claude");
    }

    private static File f(String p) throws IOException {
        File r = root();
        if (!r.isDirectory() && !r.mkdirs()) throw new IOException("Claude klasörü açılamadı (dosya izni?)");
        if (p == null) return r;
        p = p.trim();
        while (p.startsWith("/")) p = p.substring(1);
        if (p.startsWith("Claude/") && !new File(r, p).exists()) p = p.substring(7);
        File x = p.isEmpty() ? r : new File(r, p);
        String rc = r.getCanonicalPath(), xc = x.getCanonicalPath();
        if (!xc.equals(rc) && !xc.startsWith(rc + File.separator))
            throw new IOException("Sadece Claude klasöründe çalışabilirim: " + p);
        return x;
    }

    private static String rel(File x) {
        String r = root().getAbsolutePath(), a = x.getAbsolutePath();
        if (a.equals(r)) return "";
        return a.startsWith(r + "/") ? a.substring(r.length() + 1) : a;
    }

    private static String date(long t) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(t));
    }

    private static File must(String p) throws IOException {
        File x = f(p);
        if (!x.exists()) throw new IOException("Bulunamadı: " + rel(x));
        return x;
    }

    /** "hedef" bir klasörse içine, değilse tam yol olarak kabul edilir. */
    private static File target(File src, String hedef) throws IOException {
        if (hedef == null || hedef.trim().isEmpty()) throw new IOException("'hedef' eksik");
        File t = f(hedef);
        if (hedef.endsWith("/") || t.isDirectory()) {
            if (!t.isDirectory() && !t.mkdirs()) throw new IOException("Klasör açılamadı: " + rel(t));
            t = new File(t, src.getName());
        } else {
            File par = t.getParentFile();
            if (par != null && !par.isDirectory() && !par.mkdirs()) throw new IOException("Klasör açılamadı: " + rel(par));
        }
        return t;
    }

    private static void runOne(Context c, JSONObject cmd, JSONObject r) throws Exception {
        String o = op(cmd);
        switch (o) {
            case "listele": {
                File d = must(cmd.optString("yol", ""));
                if (!d.isDirectory()) throw new IOException("Klasör değil: " + rel(d));
                JSONArray a = new JSONArray();
                long[] tot = {0};
                walk(d, d, cmd.optBoolean("derin", false), cmd.optBoolean("gizli", false), a, tot, true);
                r.put("yol", rel(d)).put("adet", a.length()).put("toplam_boyut", tot[0]).put("dosyalar", a);
                if (a.length() >= MAX_LIST) r.put("kesildi", true);
                break;
            }
            case "ara": {
                File d = must(cmd.optString("yol", ""));
                String desen = cmd.optString("desen", "").trim();
                if (desen.isEmpty()) throw new IOException("'desen' eksik");
                Pattern pt = Pattern.compile(desen.contains("*") || desen.contains("?")
                        ? ("\\Q" + desen + "\\E").replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q")
                        : ".*\\Q" + desen + "\\E.*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                JSONArray a = new JSONArray();
                find(d, pt, a, 0, cmd.optBoolean("gizli", false));
                r.put("yol", rel(d)).put("adet", a.length()).put("bulunanlar", a);
                break;
            }
            case "bilgi": {
                File x = must(cmd.optString("yol"));
                r.put("yol", rel(x)).put("tur", x.isDirectory() ? "klasor" : "dosya").put("tarih", date(x.lastModified()));
                if (x.isDirectory()) {
                    long[] st = new long[2];
                    size(x, st);
                    r.put("boyut", st[0]).put("dosya_sayisi", st[1]);
                } else r.put("boyut", x.length());
                r.put("bos_alan", root().getUsableSpace());
                break;
            }
            case "ozet": {
                File x = must(cmd.optString("yol"));
                if (x.isDirectory()) throw new IOException("Klasörün özeti alınamaz");
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                java.security.MessageDigest md5 = java.security.MessageDigest.getInstance("MD5");
                long from = cmd.optLong("baslangic", 0), len = cmd.optLong("uzunluk", -1);
                java.io.RandomAccessFile raf = new java.io.RandomAccessFile(x, "r");
                try {
                    raf.seek(from);
                    long left = len < 0 ? x.length() - from : len;
                    byte[] b = new byte[1 << 20];
                    while (left > 0) {
                        int k = raf.read(b, 0, (int) Math.min(b.length, left));
                        if (k <= 0) break;
                        md.update(b, 0, k);
                        md5.update(b, 0, k);
                        crc.update(b, 0, k);
                        left -= k;
                    }
                } finally {
                    raf.close();
                }
                StringBuilder h = new StringBuilder();
                for (byte v : md.digest()) h.append(String.format(Locale.US, "%02x", v));
                r.put("yol", rel(x)).put("boyut", x.length()).put("sha256", h.toString())
                        .put("crc32", Long.toHexString(crc.getValue()));
                StringBuilder m5 = new StringBuilder();
                for (byte v : md5.digest()) m5.append(String.format(Locale.US, "%02x", v));
                r.put("md5", m5.toString());
                break;
            }
            case "adlandir": {
                File s = must(cmd.optString("yol"));
                String yeni = cmd.optString("yeni_ad", "").trim();
                if (yeni.isEmpty() || yeni.contains("/")) throw new IOException("'yeni_ad' geçersiz");
                File t = new File(s.getParentFile(), yeni);
                if (t.exists()) throw new IOException("Bu adda bir şey zaten var: " + rel(t));
                if (!s.renameTo(t)) throw new IOException("Ad değiştirilemedi");
                r.put("eski", rel(s)).put("yeni", rel(t));
                break;
            }
            case "tasi": {
                File s = must(cmd.optString("yol"));
                File t = target(s, cmd.optString("hedef"));
                if (t.exists()) throw new IOException("Hedefte zaten var: " + rel(t));
                if (!s.renameTo(t)) {
                    copy(s, t);
                    delete(s);
                }
                r.put("eski", rel(s)).put("yeni", rel(t));
                break;
            }
            case "kopyala": {
                File s = must(cmd.optString("yol"));
                File t = target(s, cmd.optString("hedef"));
                if (t.exists()) throw new IOException("Hedefte zaten var: " + rel(t));
                if (s.isDirectory() && t.getCanonicalPath().startsWith(s.getCanonicalPath() + "/"))
                    throw new IOException("Klasör kendi içine kopyalanamaz");
                copy(s, t);
                r.put("kaynak", rel(s)).put("yeni", rel(t));
                break;
            }
            case "klasor": {
                File d = f(cmd.optString("yol"));
                if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Klasör açılamadı: " + rel(d));
                r.put("yol", rel(d));
                break;
            }
            case "sil": {
                File s = must(cmd.optString("yol"));
                if (s.getCanonicalPath().equals(root().getCanonicalPath()))
                    throw new IOException("Claude klasörünün kendisi silinmez");
                long[] n = {0};
                countFiles(s, n);
                delete(s);
                r.put("yol", rel(s)).put("silinen_dosya", n[0]);
                break;
            }
            case "zip_ac": {
                File s = must(cmd.optString("yol"));
                String name = s.getName(), low = name.toLowerCase(Locale.US);
                String base = name.contains(".") ? name.substring(0, name.indexOf('.')) : name + "_acilmis";
                File d = cmd.has("hedef") ? f(cmd.optString("hedef")) : new File(s.getParentFile(), base);
                if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Klasör açılamadı: " + rel(d));
                long[] n = {0};
                if (low.endsWith(".zip") || low.endsWith(".apk") || low.endsWith(".jar")) {
                    net.lingala.zip4j.ZipFile z = cmd.has("sifre")
                            ? new net.lingala.zip4j.ZipFile(s, cmd.optString("sifre").toCharArray())
                            : new net.lingala.zip4j.ZipFile(s);
                    boolean atla = cmd.optBoolean("bozuk_atla", false);
                    JSONArray only = cmd.optJSONArray("sadece");
                    Set<String> want = null;
                    if (only != null) {
                        want = new HashSet<>();
                        for (int i = 0; i < only.length(); i++) want.add(only.getString(i));
                    }
                    JSONArray skipped = new JSONArray();
                    try {
                        List<net.lingala.zip4j.model.FileHeader> hs = z.getFileHeaders();
                        long zt = 0, zd = 0;
                        for (net.lingala.zip4j.model.FileHeader fh : hs) {
                            safe(d, fh.getFileName());
                            zt += Math.max(0, fh.getUncompressedSize());
                        }
                        for (net.lingala.zip4j.model.FileHeader fh : hs) {
                            progress(zd, zt);
                            zd += Math.max(0, fh.getUncompressedSize());
                            File out = safe(d, fh.getFileName());
                            if (fh.isDirectory()) {
                                out.mkdirs();
                                continue;
                            }
                            if (want != null && !want.contains(fh.getFileName())) continue;
                            try {
                                z.extractFile(fh, d.getAbsolutePath());
                                n[0]++;
                            } catch (Exception e) {
                                if (!atla) throw e;
                                out.delete();
                                skipped.put(new JSONObject().put("dosya", fh.getFileName())
                                        .put("neden", String.valueOf(e.getMessage())));
                            }
                        }
                    } finally {
                        z.close();
                    }
                    if (skipped.length() > 0) r.put("atlanan", skipped);
                } else if (low.endsWith(".7z")) {
                    SevenZFile z = cmd.has("sifre") ? new SevenZFile(s, cmd.optString("sifre").toCharArray()) : new SevenZFile(s);
                    try {
                        SevenZArchiveEntry e;
                        byte[] b = new byte[65536];
                        while ((e = z.getNextEntry()) != null) {
                            File out = safe(d, e.getName());
                            if (e.isDirectory()) {
                                out.mkdirs();
                                continue;
                            }
                            out.getParentFile().mkdirs();
                            OutputStream os = new FileOutputStream(out);
                            try {
                                int k;
                                while ((k = z.read(b)) > 0) os.write(b, 0, k);
                            } finally {
                                os.close();
                            }
                            n[0]++;
                        }
                    } finally {
                        z.close();
                    }
                } else if (low.endsWith(".tar") || low.endsWith(".tar.gz") || low.endsWith(".tgz")) {
                    InputStream in = new BufferedInputStream(new FileInputStream(s));
                    if (!low.endsWith(".tar")) in = new GzipCompressorInputStream(in);
                    TarArchiveInputStream t = new TarArchiveInputStream(in);
                    try {
                        ArchiveEntry e;
                        while ((e = t.getNextEntry()) != null) {
                            File out = safe(d, e.getName());
                            if (e.isDirectory()) {
                                out.mkdirs();
                                continue;
                            }
                            out.getParentFile().mkdirs();
                            OutputStream os = new FileOutputStream(out);
                            try {
                                pipe(t, os);
                            } finally {
                                os.close();
                            }
                            n[0]++;
                        }
                    } finally {
                        t.close();
                    }
                } else throw new IOException("Desteklenmeyen arşiv (zip, 7z, tar, tar.gz açılır): " + name);
                r.put("arsiv", rel(s)).put("hedef", rel(d)).put("dosya_sayisi", n[0]);
                if (!r.has("atlanan") && !cmd.has("sadece")) {
                    // Hatasız açıldı: zip_sil bu arşivi onaysız silebilir
                    Set<String> ok = new HashSet<>(sp(c).getStringSet("acilan", new HashSet<String>()));
                    ok.add(zipKey(s));
                    sp(c).edit().putStringSet("acilan", ok).apply();
                    r.put("hatasiz", true);
                }
                break;
            }
            case "zipla": {
                List<File> src = new ArrayList<>();
                JSONArray ys = cmd.optJSONArray("yollar");
                if (ys != null) for (int i = 0; i < ys.length(); i++) src.add(must(ys.getString(i)));
                else src.add(must(cmd.optString("yol")));
                if (src.isEmpty()) throw new IOException("'yol' veya 'yollar' eksik");
                File z = cmd.has("hedef") ? f(cmd.optString("hedef"))
                        : new File(src.get(0).getParentFile(), (src.size() == 1 ? src.get(0).getName() : "arsiv") + ".zip");
                if (z.exists() && !cmd.optBoolean("uzerine_yaz", false)) throw new IOException("Zaten var: " + rel(z));
                if (z.getParentFile() != null) z.getParentFile().mkdirs();
                long[] n = {0};
                ZipOutputStream zo = new ZipOutputStream(new FileOutputStream(z));
                try {
                    for (File s : src) addZip(zo, s, s.getName(), n);
                } finally {
                    zo.close();
                }
                r.put("zip", rel(z)).put("dosya_sayisi", n[0]).put("boyut", z.length());
                break;
            }
            case "gonder": {
                File s = must(cmd.optString("yol"));
                if (s.isDirectory()) throw new IOException("Klasör gönderilemez; önce 'zipla' ile zip yap");
                if (s.length() > MAX_UP) throw new IOException("Dosya çok büyük (en çok 25 MB): " + s.length());
                String ad = cmd.optString("ad", s.getName());
                FileInputStream in = new FileInputStream(s);
                byte[] data = readAll(in);
                putFile(c, "dosyalar/" + ad, data, "dosya: " + ad);
                r.put("yol", rel(s)).put("depo_yolu", "dosyalar/" + ad).put("boyut", data.length);
                break;
            }
            case "indir": {
                String k = cmd.optString("kaynak", "").trim();
                if (k.isEmpty()) throw new IOException("'kaynak' eksik (depodaki dosya yolu)");
                String hedef = cmd.optString("hedef", "");
                String fn = k.substring(k.lastIndexOf('/') + 1);
                File t = f(hedef);
                if (hedef.isEmpty() || hedef.endsWith("/") || t.isDirectory()) t = new File(t, fn);
                if (t.exists() && !cmd.optBoolean("uzerine_yaz", false)) throw new IOException("Zaten var: " + rel(t));
                Resp g = http(c, "GET", contents(c, k), null, "application/vnd.github.raw", null);
                if (g.code != 200) throw new IOException("Depoda okunamadı (" + g.code + "): " + k);
                if (t.getParentFile() != null) t.getParentFile().mkdirs();
                OutputStream os = new FileOutputStream(t);
                try {
                    os.write(g.body);
                } finally {
                    os.close();
                }
                r.put("hedef", rel(t)).put("boyut", g.body.length);
                break;
            }
            case "url_indir": {
                String url = cmd.optString("url", "").trim();
                if (!url.matches("https://github\\.com/[^/]+/[^/]+/releases/download/.+"))
                    throw new IOException("Sadece GitHub sürüm (releases/download) adreslerinden indirilir");
                String fn = java.net.URLDecoder.decode(url.substring(url.lastIndexOf('/') + 1), "UTF-8");
                String hedef = cmd.optString("hedef", "");
                File t = f(hedef);
                if (hedef.isEmpty() || hedef.endsWith("/") || t.isDirectory()) t = new File(t, fn);
                if (t.exists() && !cmd.optBoolean("uzerine_yaz", false)) throw new IOException("Zaten var: " + rel(t));
                if (t.getParentFile() != null) t.getParentFile().mkdirs();
                long need = cmd.optLong("boyut", -1);
                if (need > 0 && root().getUsableSpace() < need + 500L * 1024 * 1024)
                    throw new IOException("Yer yetmiyor: " + (need >> 20) + " MB gerekli, boş " + (root().getUsableSpace() >> 20) + " MB");
                File part = new File(t.getParentFile(), "." + t.getName() + ".part");
                download(url, part);
                String want = cmd.optString("sha256", "").toLowerCase(Locale.US).replace("sha256:", "");
                String got = sha256(part);
                if (!want.isEmpty() && !want.equals(got)) {
                    part.delete();
                    throw new IOException("İndirilen dosya bozuk (SHA-256 tutmadı), silindi");
                }
                if (t.exists()) t.delete();
                if (!part.renameTo(t)) throw new IOException("Dosya yerine konamadı");
                r.put("hedef", rel(t)).put("boyut", t.length()).put("sha256", got).put("dogrulandi", !want.isEmpty());
                break;
            }
            case "guncelleme": {
                String m = Guncelle.check(c, true);
                r.put("mesaj", m).put("yuklu", Guncelle.myName(c)).put("yuklu_kod", Guncelle.myCode(c));
                break;
            }
            case "zip_sil": {
                File s = must(cmd.optString("yol"));
                Set<String> ok = new HashSet<>(sp(c).getStringSet("acilan", new HashSet<String>()));
                if (s.isDirectory() || !ok.contains(zipKey(s)))
                    throw new IOException("Bu arşiv bu telefonda hatasız açılmadı; onaysız silinmez (onaylı 'sil' kullan)");
                if (!s.delete()) throw new IOException("Silinemedi: " + rel(s));
                ok.remove(zipKey(s));
                sp(c).edit().putStringSet("acilan", ok).apply();
                r.put("silinen", rel(s));
                break;
            }
            case "oku": {
                File s = must(cmd.optString("yol"));
                if (s.isDirectory()) throw new IOException("Klasör okunamaz; 'listele' kullan");
                if (s.length() > 1024 * 1024) throw new IOException("Metin olarak okumak için çok büyük (1 MB üstü); 'gonder' kullan");
                byte[] b = readAll(new FileInputStream(s));
                r.put("yol", rel(s)).put("boyut", b.length).put("icerik", new String(b, "UTF-8"));
                break;
            }
            case "yaz": {
                if (!cmd.has("icerik")) throw new IOException("'icerik' eksik");
                File t = f(cmd.optString("yol"));
                if (t.isDirectory()) throw new IOException("Bu bir klasör: " + rel(t));
                boolean existed = t.exists();
                if (existed && cmd.optBoolean("yedekle", true)) {
                    File bak = new File(t.getParentFile(), t.getName() + ".yedek");
                    copy(t, bak);
                }
                if (t.getParentFile() != null) t.getParentFile().mkdirs();
                byte[] b = cmd.optString("icerik").getBytes("UTF-8");
                OutputStream os = new FileOutputStream(t);
                try {
                    os.write(b);
                } finally {
                    os.close();
                }
                r.put("yol", rel(t)).put("boyut", b.length).put("yeni_dosya", !existed);
                break;
            }
            default:
                throw new IOException("Bilinmeyen işlem: '" + o + "'");
        }
    }

    /** Kesilirse kaldığı yerden devam eder (3 deneme). */
    private static void download(String url, File part) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            long have = part.exists() ? part.length() : 0;
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            try {
                h.setConnectTimeout(30000);
                h.setReadTimeout(120000);
                h.setInstanceFollowRedirects(true);
                h.setRequestProperty("User-Agent", "GravityManager-Kopru");
                if (have > 0) h.setRequestProperty("Range", "bytes=" + have + "-");
                int code = h.getResponseCode();
                if (code == 416) return;   // zaten tamam
                if (code != 200 && code != 206) throw new IOException("İndirme hatası " + code);
                boolean append = code == 206 && have > 0;
                InputStream in = new BufferedInputStream(h.getInputStream(), 1 << 16);
                OutputStream os = new FileOutputStream(part, append);
                long cl0 = -1;
                try {
                    cl0 = Long.parseLong(h.getHeaderField("Content-Length"));
                } catch (RuntimeException ignored) {
                }
                long base = append ? have : 0, tot = cl0 > 0 ? cl0 + base : -1, done = base;
                try {
                    byte[] buf = new byte[1 << 16];
                    int k;
                    while ((k = in.read(buf)) > 0) {
                        os.write(buf, 0, k);
                        done += k;
                        progress(done, tot);
                    }
                } finally {
                    os.close();
                    in.close();
                }
                long cl = -1;
                try {
                    cl = Long.parseLong(h.getHeaderField("Content-Length"));
                } catch (RuntimeException ignored) {
                }
                if (cl > 0 && part.length() < cl + (append ? have : 0)) throw new IOException("İndirme yarım kaldı");
                return;
            } catch (IOException e) {
                last = e;
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ignored) {
                }
            } finally {
                h.disconnect();
            }
        }
        throw last;
    }

    private static String sha256(File f) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[1 << 20];
            int k;
            while ((k = in.read(b)) > 0) md.update(b, 0, k);
        } finally {
            in.close();
        }
        StringBuilder h = new StringBuilder();
        for (byte v : md.digest()) h.append(String.format(Locale.US, "%02x", v));
        return h.toString();
    }

    private static String zipKey(File f) throws IOException {
        return f.getCanonicalPath() + "|" + f.length() + "|" + f.lastModified();
    }

    private static File safe(File dir, String name) throws IOException {
        File out = new File(dir, name);
        String d = dir.getCanonicalPath(), o = out.getCanonicalPath();
        if (!o.equals(d) && !o.startsWith(d + File.separator)) throw new IOException("Arşivde tehlikeli yol: " + name);
        return out;
    }

    private static void pipe(InputStream in, OutputStream os) throws IOException {
        byte[] b = new byte[65536];
        int k;
        while ((k = in.read(b)) > 0) os.write(b, 0, k);
    }

    private static File[] kids(File d) {
        File[] k = d.listFiles();
        if (k == null) return new File[0];
        Arrays.sort(k, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return k;
    }

    private static void walk(File base, File d, boolean deep, boolean hidden, JSONArray out, long[] tot, boolean top)
            throws Exception {
        if (top && d.listFiles() == null) throw new IOException("Klasör okunamadı (tüm dosyalara erişim izni verildi mi?)");
        String bp = base.getAbsolutePath();
        for (File k : kids(d)) {
            if (out.length() >= MAX_LIST) return;
            if (!hidden && k.getName().startsWith(".")) continue;
            String name = k.getAbsolutePath().substring(bp.length() + 1);
            JSONObject o = new JSONObject().put("ad", name).put("tur", k.isDirectory() ? "klasor" : "dosya")
                    .put("tarih", date(k.lastModified()));
            if (!k.isDirectory()) {
                o.put("boyut", k.length());
                tot[0] += k.length();
            }
            out.put(o);
            if (deep && k.isDirectory()) walk(base, k, true, hidden, out, tot, false);
        }
    }

    private static void find(File d, Pattern pt, JSONArray out, int depth, boolean hidden) throws Exception {
        if (depth > 15) return;
        for (File k : kids(d)) {
            if (out.length() >= MAX_FIND) return;
            if (!hidden && k.getName().startsWith(".")) continue;
            if (pt.matcher(k.getName()).matches()) {
                JSONObject o = new JSONObject().put("yol", rel(k)).put("tur", k.isDirectory() ? "klasor" : "dosya")
                        .put("tarih", date(k.lastModified()));
                if (!k.isDirectory()) o.put("boyut", k.length());
                out.put(o);
            }
            if (k.isDirectory()) find(k, pt, out, depth + 1, hidden);
        }
    }

    private static void size(File d, long[] st) {
        File[] k = d.listFiles();
        if (k == null) return;
        for (File x : k) {
            if (x.isDirectory()) size(x, st);
            else {
                st[0] += x.length();
                st[1]++;
            }
        }
    }

    private static void countFiles(File d, long[] n) {
        if (!d.isDirectory()) {
            n[0]++;
            return;
        }
        File[] k = d.listFiles();
        if (k != null) for (File x : k) countFiles(x, n);
    }

    private static void copy(File s, File t) throws IOException {
        if (s.isDirectory()) {
            if (!t.isDirectory() && !t.mkdirs()) throw new IOException("Klasör açılamadı: " + rel(t));
            File[] k = s.listFiles();
            if (k != null) for (File x : k) copy(x, new File(t, x.getName()));
            return;
        }
        InputStream in = new FileInputStream(s);
        OutputStream os = new FileOutputStream(t);
        try {
            pipe(in, os);
        } finally {
            in.close();
            os.close();
        }
        t.setLastModified(s.lastModified());
    }

    private static void delete(File s) throws IOException {
        if (s.isDirectory()) {
            File[] k = s.listFiles();
            if (k != null) for (File x : k) delete(x);
        }
        if (!s.delete() && s.exists()) throw new IOException("Silinemedi: " + rel(s));
    }

    private static void addZip(ZipOutputStream zo, File s, String name, long[] n) throws IOException {
        if (s.isDirectory()) {
            zo.putNextEntry(new ZipEntry(name + "/"));
            zo.closeEntry();
            File[] k = s.listFiles();
            if (k != null) for (File x : k) addZip(zo, x, name + "/" + x.getName(), n);
            return;
        }
        ZipEntry e = new ZipEntry(name);
        e.setTime(s.lastModified());
        zo.putNextEntry(e);
        InputStream in = new FileInputStream(s);
        try {
            pipe(in, zo);
        } finally {
            in.close();
        }
        zo.closeEntry();
        n[0]++;
    }

    // ------------------------------------------------------------------ bildirim

    private static void notifyApproval(Context c, int count) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CH_ONAY, "Claude onay istekleri",
                        NotificationManager.IMPORTANCE_HIGH));
            }
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent open = PendingIntent.getActivity(c, 21, new Intent(c, KopruActivity.class), fl);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH_ONAY)
                    : new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setContentTitle("Claude silme onayı istiyor")
                    .setContentText(count + " işlem onayını bekliyor — dokun")
                    .setContentIntent(open)
                    .setAutoCancel(true);
            nm.notify(NID_ONAY, b.build());
        } catch (RuntimeException ignored) {
        }
    }
}
