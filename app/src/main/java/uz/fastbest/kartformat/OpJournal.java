package uz.fastbest.kartformat;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * İşlem geçmişi: her kopyalama, taşıma, sıkıştırma, çıkarma, silme… başlarken kaydedilir, bitince
 * sonucu yazılır. Telefon uygulamayı işlem sürerken kapatırsa bir sonraki açılışta "Yarıda kaldı" görünür.
 */
final class OpJournal {

    static final String RUNNING = "suruyor", OK = "tamam", FAIL = "hata", CANCEL = "iptal", BROKEN = "yarida";
    private static final int MAX = 60;

    static final class Entry {
        long id;
        String title = "";
        String status = RUNNING;
        String msg = "";
        String note = "";
        long started, ended;
        int pid;
        int doneFiles = -1, totalFiles = -1;
        /** Devam ettirilebilir işlem: "copy" / "move", kaynak ve hedef yolları (yalnız telefondaki dosyalar). */
        String kind;
        List<String> sources = new ArrayList<>();
        String target;

        JSONObject json() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id).put("t", title).put("s", status).put("m", msg).put("n", note).put("a", started)
                    .put("b", ended).put("p", pid).put("d", doneFiles).put("f", totalFiles);
            if (kind != null) {
                o.put("k", kind).put("hedef", target);
                JSONArray a = new JSONArray();
                for (String x : sources) a.put(x);
                o.put("kaynak", a);
            }
            return o;
        }

        static Entry of(JSONObject o) {
            Entry e = new Entry();
            e.id = o.optLong("id");
            e.title = o.optString("t");
            e.status = o.optString("s", OK);
            e.msg = o.optString("m");
            e.note = o.optString("n");
            e.started = o.optLong("a");
            e.ended = o.optLong("b");
            e.pid = o.optInt("p");
            e.doneFiles = o.optInt("d", -1);
            e.totalFiles = o.optInt("f", -1);
            if (o.has("k")) {
                e.kind = o.optString("k");
                e.target = o.optString("hedef");
                JSONArray a = o.optJSONArray("kaynak");
                if (a != null) for (int i = 0; i < a.length(); i++) e.sources.add(a.optString(i));
            }
            return e;
        }

        boolean resumable() {
            if (!BROKEN.equals(status) && !FAIL.equals(status) && !CANCEL.equals(status)) return false;
            if (kind == null || target == null || sources.isEmpty()) return false;
            if (!new File(target).isDirectory()) return false;
            for (String s : sources) if (!new File(s).exists()) return false;
            return true;
        }
    }

    private static File file;
    private static final List<Entry> list = new ArrayList<>();
    private static volatile Entry current;
    private static long lastSave;

    static synchronized void init(Context c) {
        if (file != null) return;
        file = new File(c.getFilesDir(), "islemler.json");
        list.clear();
        try {
            if (file.isFile()) {
                byte[] b = new byte[(int) Math.min(file.length(), 4 << 20)];
                try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(file))) {
                    in.readFully(b);
                }
                JSONArray a = new JSONArray(new String(b, StandardCharsets.UTF_8));
                for (int i = 0; i < a.length(); i++) list.add(Entry.of(a.getJSONObject(i)));
            }
        } catch (IOException | JSONException | RuntimeException ignored) {
        }
        // Önceki çalışmada sürerken kalmış işlemler: telefon uygulamayı durdurmuş
        int me = android.os.Process.myPid();
        boolean changed = false;
        for (Entry e : list) {
            if (RUNNING.equals(e.status) && e.pid != me) {
                e.status = BROKEN;
                e.msg = "Telefon işlemi yarıda kesti (uygulama kapatıldı).";
                changed = true;
            }
        }
        if (changed) save(true);
    }

    static synchronized List<Entry> all() {
        return new ArrayList<>(list);
    }

    static synchronized int brokenCount() {
        int n = 0;
        for (Entry e : list) if (BROKEN.equals(e.status)) n++;
        return n;
    }

    static synchronized Entry begin(String title) {
        Entry e = new Entry();
        e.id = System.currentTimeMillis();
        e.title = title;
        e.started = e.id;
        e.pid = android.os.Process.myPid();
        list.add(0, e);
        while (list.size() > MAX) list.remove(list.size() - 1);
        current = e;
        save(true);
        return e;
    }

    /** Devam ettirilebilmesi için kaynak/hedef bilgisi. */
    static synchronized void resumeInfo(String kind, List<String> sources, String target) {
        Entry e = current;
        if (e == null) return;
        e.kind = kind;
        e.sources = new ArrayList<>(sources);
        e.target = target;
        save(true);
    }

    /** Dosya sayacı (toplam -1: değişmedi). */
    static synchronized void counts(int done, int total) {
        Entry e = current;
        if (e == null) return;
        e.doneFiles = done;
        if (total >= 0) e.totalFiles = total;
        save(false);
    }

    static synchronized void note(String n) {
        Entry e = current;
        if (e == null) return;
        e.note = n;
        save(false);
    }

    static synchronized void end(String status, String msg) {
        Entry e = current;
        current = null;
        if (e == null) return;
        e.status = status;
        e.msg = msg == null ? "" : msg;
        e.ended = System.currentTimeMillis();
        save(true);
    }

    static synchronized void remove(long id) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).id == id) list.remove(i--);
        save(true);
    }

    static synchronized void clearFinished() {
        for (int i = 0; i < list.size(); i++) {
            String s = list.get(i).status;
            if (OK.equals(s) || CANCEL.equals(s)) list.remove(i--);
        }
        save(true);
    }

    private static void save(boolean now) {
        if (file == null) return;
        long t = System.currentTimeMillis();
        if (!now && t - lastSave < 1500) return;
        lastSave = t;
        try {
            JSONArray a = new JSONArray();
            for (Entry e : list) a.put(e.json());
            File tmp = new File(file.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(a.toString().getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(file);
        } catch (IOException | JSONException | RuntimeException ignored) {
        }
    }
}
