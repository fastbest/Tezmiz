package uz.fastbest.kartformat;

import android.os.SystemClock;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import fi.iki.elonen.NanoHTTPD;

/**
 * Kasadaki (parolalı ZIP) videoyu tamamını çıkarmadan oynatmak için yalnız bu telefona açık
 * küçük bir sunucu (127.0.0.1). Oynatıcı parça parça ister (Range); her parça kasadan anında çözülür.
 */
final class VaultStream extends NanoHTTPD {

    private static VaultStream server;
    private static final Map<String, VNode> files = new HashMap<>();
    /** Son istek zamanı: oynatma sürerken kasa kendiliğinden kilitlenmesin. */
    static volatile long lastUse;

    private VaultStream() {
        super("127.0.0.1", 0);
    }

    /** Dosya için adres verir (sunucu gerekirse başlar). */
    static synchronized String url(VNode f) throws IOException {
        if (server == null || !server.isAlive()) {
            server = new VaultStream();
            server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true);
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        files.put(token, f);
        return "http://127.0.0.1:" + server.getListeningPort() + "/" + token + "/"
                + URLEncoder.encode(f.name, "UTF-8").replace("+", "%20");
    }

    /** Kasa kilitlenince adresler geçersiz olur. */
    static synchronized void forget(Vfs fs) {
        files.values().removeIf(v -> v.fs == fs);
    }

    static boolean busy() {
        return SystemClock.elapsedRealtime() - lastUse < 30_000;
    }

    @Override
    public Response serve(IHTTPSession s) {
        lastUse = SystemClock.elapsedRealtime();
        String uri = s.getUri();
        String[] parts = uri.split("/");
        VNode f;
        synchronized (VaultStream.class) {
            f = parts.length > 1 ? files.get(parts[1]) : null;
        }
        if (f == null) return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "yok");
        long size = f.size;
        String mime = mimeOf(f.name);
        long start = 0, end = size - 1;
        String range = s.getHeaders().get("range");
        boolean partial = false;
        if (range != null && range.startsWith("bytes=")) {
            String r = range.substring(6).split(",")[0].trim();
            int dash = r.indexOf('-');
            try {
                if (dash == 0) {
                    start = Math.max(0, size - Long.parseLong(r.substring(1)));
                } else {
                    start = Long.parseLong(r.substring(0, dash));
                    if (dash < r.length() - 1) end = Math.min(end, Long.parseLong(r.substring(dash + 1)));
                }
                partial = true;
            } catch (NumberFormatException ignored) {
            }
        }
        if (size > 0 && start >= size) {
            Response res = newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "");
            res.addHeader("Content-Range", "bytes */" + size);
            return res;
        }
        final long len = end - start + 1;
        if (f.fs instanceof Zip4jFs) {
            try {
                final Zip4jFs.Seekable sk = ((Zip4jFs) f.fs).seekable(f);
                if (sk != null) {
                    InputStream body = new FilterInputStream(sk.from(start, len)) {
                        @Override
                        public int read(byte[] b, int off, int l) throws IOException {
                            lastUse = SystemClock.elapsedRealtime();
                            return super.read(b, off, l);
                        }

                        @Override
                        public void close() throws IOException {
                            sk.close();
                        }
                    };
                    Response res = newFixedLengthResponse(partial ? Response.Status.PARTIAL_CONTENT : Response.Status.OK,
                            mime, body, len);
                    res.addHeader("Accept-Ranges", "bytes");
                    if (partial) res.addHeader("Content-Range", "bytes " + start + "-" + end + "/" + size);
                    return res;
                }
            } catch (IOException e) {
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", String.valueOf(e.getMessage()));
            }
        }
        try {
            InputStream in = f.fs.open(f);
            long toSkip = start;
            byte[] buf = new byte[1 << 17];
            while (toSkip > 0) {
                int k = in.read(buf, 0, (int) Math.min(buf.length, toSkip));
                if (k < 0) break;
                toSkip -= k;
            }
            InputStream body = new FilterInputStream(in) {
                @Override
                public int read(byte[] b, int off, int l) throws IOException {
                    lastUse = SystemClock.elapsedRealtime();
                    return super.read(b, off, l);
                }
            };
            Response res = newFixedLengthResponse(partial ? Response.Status.PARTIAL_CONTENT : Response.Status.OK,
                    mime, body, len);
            res.addHeader("Accept-Ranges", "bytes");
            if (partial) res.addHeader("Content-Range", "bytes " + start + "-" + end + "/" + size);
            return res;
        } catch (IOException e) {
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", String.valueOf(e.getMessage()));
        }
    }

    private static String mimeOf(String name) {
        int d = name.lastIndexOf('.');
        String e = d > 0 ? name.substring(d + 1).toLowerCase(Locale.ROOT) : "";
        android.webkit.MimeTypeMap map = android.webkit.MimeTypeMap.getSingleton();
        String m = map == null ? null : map.getMimeTypeFromExtension(e);
        if (m == null && (e.equals("mp4") || e.equals("m4v"))) m = "video/mp4";
        return m != null ? m : "application/octet-stream";
    }
}
