package uz.fastbest.kartformat;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Çevrimdışı belge görüntüleyici: HTML, Markdown ve EPUB (bölüm listesi, önceki/sonraki,
 * yazı boyutu, gece kipi, kaldığı bölümü hatırlar). İnternete hiç bağlanmaz.
 */
public class WebViewerActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private WebView web;
    private TextView title, pageInfo;
    private File file;
    private final List<File> chapters = new ArrayList<>();
    private final List<String> chapterNames = new ArrayList<>();
    private int chapter;
    private int zoom;
    private boolean night;
    private boolean epub;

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
        prefs = getSharedPreferences("reader", MODE_PRIVATE);
        String path = getIntent().getStringExtra("path");
        if (path == null) {
            finish();
            return;
        }
        file = new File(path);
        zoom = prefs.getInt("zoom", 100);
        night = prefs.getBoolean("night", !Theme.LIGHT);
        epub = file.getName().toLowerCase().endsWith(".epub");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Theme.pageBg());
        root.setFitsSystemWindows(true);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Theme.BAR);
        bar.setMinimumHeight(dp(56));
        bar.setPadding(dp(4), 0, dp(4), 0);
        bar.addView(btn("←", v -> finish()));
        title = new TextView(this);
        title.setTextColor(Theme.TXT);
        title.setTextSize(16);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setText(file.getName());
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (epub) bar.addView(btn("☰", v -> showToc()));
        bar.addView(btn("A−", v -> setZoom(zoom - 10)));
        bar.addView(btn("A+", v -> setZoom(zoom + 10)));
        bar.addView(btn("☾", v -> {
            night = !night;
            prefs.edit().putBoolean("night", night).apply();
            showCurrent();
        }));
        root.addView(bar);

        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(false);
        ws.setBlockNetworkLoads(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(false);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(zoom);
        ws.setDefaultTextEncodingName("utf-8");
        web.setBackgroundColor(night ? 0xFF121212 : Color.WHITE);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) {
                    if (epub) {
                        File target = new File(u.getPath());
                        for (int i = 0; i < chapters.size(); i++) {
                            if (chapters.get(i).getAbsolutePath().equals(target.getAbsolutePath())) {
                                chapter = i;
                                showCurrent();
                                return true;
                            }
                        }
                    }
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (RuntimeException ignored) {
                }
                return true;
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (epub) {
            LinearLayout nav = new LinearLayout(this);
            nav.setGravity(Gravity.CENTER_VERTICAL);
            nav.setBackgroundColor(Theme.BAR);
            nav.addView(btn("‹", v -> go(-1)));
            pageInfo = new TextView(this);
            pageInfo.setTextColor(Theme.SUB);
            pageInfo.setTextSize(13);
            pageInfo.setGravity(Gravity.CENTER);
            pageInfo.setOnClickListener(v -> showToc());
            nav.addView(pageInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            nav.addView(btn("›", v -> go(1)));
            root.addView(nav);
        }
        setContentView(root);

        if (epub) {
            new Thread(() -> {
                String err = null;
                try {
                    openEpub();
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final String fe = err;
                main.post(() -> {
                    if (fe != null || chapters.isEmpty()) {
                        Toast.makeText(this, L.t("EPUB açılamadı") + (fe != null ? ": " + fe : ""), Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    chapter = Math.max(0, Math.min(chapters.size() - 1, prefs.getInt("ch:" + file.getAbsolutePath(), 0)));
                    showCurrent();
                });
            }).start();
        } else {
            showCurrent();
        }
    }

    private TextView btn(String s, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(s);
        b.setTextColor(Theme.TXT);
        b.setTextSize(18);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(dp(48));
        b.setMinHeight(dp(48));
        b.setOnClickListener(l);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        }
        return b;
    }

    private void setZoom(int z) {
        zoom = Math.max(60, Math.min(220, z));
        prefs.edit().putInt("zoom", zoom).apply();
        web.getSettings().setTextZoom(zoom);
    }

    private void go(int d) {
        int n = chapter + d;
        if (n < 0 || n >= chapters.size()) return;
        chapter = n;
        showCurrent();
    }

    private String css() {
        String bg = night ? "#121212" : "#FFFFFF", fg = night ? "#E6E6E6" : "#1E2130";
        String link = String.format("#%06X", Theme.ACCENT & 0xFFFFFF);
        return "<style>html,body{background:" + bg + "!important;color:" + fg + "!important;}"
                + "body{font-family:sans-serif;line-height:1.6;padding:12px 16px;margin:0;word-wrap:break-word;}"
                + "img,svg,video{max-width:100%;height:auto;}a{color:" + link + ";}"
                + "pre,code{background:" + (night ? "#222" : "#F1F1F4") + ";border-radius:6px;padding:2px 4px;overflow-x:auto;}"
                + "pre{padding:10px;}blockquote{border-left:3px solid " + link + ";margin:0;padding-left:12px;opacity:.85;}"
                + "table{border-collapse:collapse;}td,th{border:1px solid #8884;padding:4px 8px;}</style>";
    }

    private void showCurrent() {
        web.setBackgroundColor(night ? 0xFF121212 : Color.WHITE);
        try {
            if (epub) {
                File ch = chapters.get(chapter);
                String html = read(ch);
                html = inject(html);
                web.loadDataWithBaseURL(Uri.fromFile(ch).toString(), html, "text/html", "utf-8", null);
                pageInfo.setText((chapter + 1) + " / " + chapters.size()
                        + (chapterNames.get(chapter).isEmpty() ? "" : "  •  " + chapterNames.get(chapter)));
                prefs.edit().putInt("ch:" + file.getAbsolutePath(), chapter).apply();
                web.scrollTo(0, 0);
                return;
            }
            String name = file.getName().toLowerCase();
            String body = read(file);
            String html;
            if (name.endsWith(".md") || name.endsWith(".markdown")) {
                html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" + css()
                        + "</head><body>" + markdown(body) + "</body></html>";
            } else {
                html = inject(body);
            }
            web.loadDataWithBaseURL(Uri.fromFile(file).toString(), html, "text/html", "utf-8", null);
        } catch (Exception e) {
            Toast.makeText(this, L.t("Açılamadı: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** Sayfaya görünüm stilini ve mobil görünüm etiketini ekler. */
    private String inject(String html) {
        String head = "<meta name='viewport' content='width=device-width,initial-scale=1'>" + css();
        int i = html.toLowerCase().indexOf("</head>");
        if (i >= 0) return html.substring(0, i) + head + html.substring(i);
        return "<html><head>" + head + "</head><body>" + html + "</body></html>";
    }

    private static String read(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0 && bo.size() < 8 * 1024 * 1024) bo.write(b, 0, n);
            return new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ------------------------------------------------------------ EPUB

    private void openEpub() throws Exception {
        File dir = new File(getCacheDir(), "epub/" + Integer.toHexString(file.getAbsolutePath().hashCode())
                + "_" + file.length());
        if (!new File(dir, ".ok").exists()) {
            deleteTree(new File(getCacheDir(), "epub"));
            dir.mkdirs();
            try (ZipFile z = new ZipFile(file)) {
                Enumeration<? extends ZipEntry> en = z.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    File out = new File(dir, e.getName());
                    if (!out.getCanonicalPath().startsWith(dir.getCanonicalPath())) continue;
                    if (e.isDirectory()) {
                        out.mkdirs();
                        continue;
                    }
                    out.getParentFile().mkdirs();
                    try (InputStream in = z.getInputStream(e); OutputStream os = new FileOutputStream(out)) {
                        byte[] b = new byte[65536];
                        int n;
                        while ((n = in.read(b)) > 0) os.write(b, 0, n);
                    }
                }
            }
            new File(dir, ".ok").createNewFile();
        }
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(false);
        Document cont = f.newDocumentBuilder().parse(new File(dir, "META-INF/container.xml"));
        Element rf = (Element) cont.getElementsByTagName("rootfile").item(0);
        File opf = new File(dir, rf.getAttribute("full-path"));
        File base = opf.getParentFile();
        Document doc = f.newDocumentBuilder().parse(opf);
        NodeList titles = doc.getElementsByTagName("dc:title");
        final String bookTitle = titles.getLength() > 0 ? titles.item(0).getTextContent() : file.getName();
        main.post(() -> title.setText(bookTitle));
        Map<String, String> manifest = new HashMap<>();
        String ncx = null;
        NodeList items = doc.getElementsByTagName("item");
        for (int i = 0; i < items.getLength(); i++) {
            Element it = (Element) items.item(i);
            manifest.put(it.getAttribute("id"), it.getAttribute("href"));
            if ("application/x-dtbncx+xml".equals(it.getAttribute("media-type"))) ncx = it.getAttribute("href");
        }
        Map<String, String> names = new HashMap<>();
        if (ncx != null) {
            try {
                File nf = new File(base, Uri.decode(ncx));
                Document nd = f.newDocumentBuilder().parse(nf);
                NodeList pts = nd.getElementsByTagName("navPoint");
                for (int i = 0; i < pts.getLength(); i++) {
                    Element np = (Element) pts.item(i);
                    NodeList t = np.getElementsByTagName("text");
                    NodeList c = np.getElementsByTagName("content");
                    if (t.getLength() > 0 && c.getLength() > 0) {
                        String src = ((Element) c.item(0)).getAttribute("src").replaceFirst("#.*$", "");
                        File cf = new File(nf.getParentFile(), Uri.decode(src));
                        if (!names.containsKey(cf.getCanonicalPath())) names.put(cf.getCanonicalPath(), t.item(0).getTextContent().trim());
                    }
                }
            } catch (Exception ignored) {
            }
        }
        NodeList refs = doc.getElementsByTagName("itemref");
        for (int i = 0; i < refs.getLength(); i++) {
            String href = manifest.get(((Element) refs.item(i)).getAttribute("idref"));
            if (href == null) continue;
            File ch = new File(base, Uri.decode(href));
            if (!ch.isFile()) continue;
            chapters.add(ch);
            String n = names.get(ch.getCanonicalPath());
            chapterNames.add(n == null ? "" : n);
        }
    }

    private void showToc() {
        if (chapters.isEmpty()) return;
        String[] n = new String[chapters.size()];
        for (int i = 0; i < n.length; i++) {
            String name = chapterNames.get(i);
            n[i] = (i == chapter ? "▶ " : "") + (i + 1) + ". " + (name.isEmpty() ? chapters.get(i).getName() : name);
        }
        new L.Builder(this).setTitle("İçindekiler").setItems(n, (d, w) -> {
            chapter = w;
            showCurrent();
        }).show();
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File c : k) deleteTree(c);
        f.delete();
    }

    // ------------------------------------------------------------ Markdown (temel)

    static String markdown(String md) {
        StringBuilder out = new StringBuilder();
        String[] lines = md.replace("\r\n", "\n").split("\n", -1);
        boolean code = false, ul = false, ol = false;
        StringBuilder para = new StringBuilder();
        for (String raw : lines) {
            if (raw.trim().startsWith("```")) {
                flush(out, para);
                if (ul) { out.append("</ul>"); ul = false; }
                if (ol) { out.append("</ol>"); ol = false; }
                out.append(code ? "</code></pre>" : "<pre><code>");
                code = !code;
                continue;
            }
            if (code) {
                out.append(Html.escapeHtml(raw)).append('\n');
                continue;
            }
            String line = raw.trim();
            if (line.isEmpty()) {
                flush(out, para);
                if (ul) { out.append("</ul>"); ul = false; }
                if (ol) { out.append("</ol>"); ol = false; }
                continue;
            }
            java.util.regex.Matcher h = java.util.regex.Pattern.compile("^(#{1,6})\\s+(.*)$").matcher(line);
            if (h.find()) {
                flush(out, para);
                int lv = h.group(1).length();
                out.append("<h").append(lv).append('>').append(inline(h.group(2))).append("</h").append(lv).append('>');
                continue;
            }
            if (line.matches("^(-{3,}|\\*{3,}|_{3,})$")) {
                flush(out, para);
                out.append("<hr>");
                continue;
            }
            if (line.startsWith("> ")) {
                flush(out, para);
                out.append("<blockquote>").append(inline(line.substring(2))).append("</blockquote>");
                continue;
            }
            if (line.matches("^[-*+]\\s+.*")) {
                flush(out, para);
                if (!ul) { out.append("<ul>"); ul = true; }
                out.append("<li>").append(inline(line.replaceFirst("^[-*+]\\s+", ""))).append("</li>");
                continue;
            }
            if (line.matches("^\\d+[.)]\\s+.*")) {
                flush(out, para);
                if (!ol) { out.append("<ol>"); ol = true; }
                out.append("<li>").append(inline(line.replaceFirst("^\\d+[.)]\\s+", ""))).append("</li>");
                continue;
            }
            if (para.length() > 0) para.append(' ');
            para.append(line);
        }
        flush(out, para);
        if (ul) out.append("</ul>");
        if (ol) out.append("</ol>");
        if (code) out.append("</code></pre>");
        return out.toString();
    }

    private static void flush(StringBuilder out, StringBuilder para) {
        if (para.length() == 0) return;
        out.append("<p>").append(inline(para.toString())).append("</p>");
        para.setLength(0);
    }

    private static String inline(String s) {
        s = Html.escapeHtml(s);
        s = s.replaceAll("`([^`]+)`", "<code>$1</code>");
        s = s.replaceAll("!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)", "<img alt=\"$1\" src=\"$2\">");
        s = s.replaceAll("\\[([^\\]]+)\\]\\(([^)\\s]+)\\)", "<a href=\"$2\">$1</a>");
        s = s.replaceAll("\\*\\*([^*]+)\\*\\*", "<b>$1</b>");
        s = s.replaceAll("__([^_]+)__", "<b>$1</b>");
        s = s.replaceAll("(?<![*\\w])\\*([^*]+)\\*(?![*\\w])", "<i>$1</i>");
        s = s.replaceAll("~~([^~]+)~~", "<s>$1</s>");
        return s;
    }

    @Override
    public void onBackPressed() {
        if (!epub && web.canGoBack()) {
            web.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.gm_back_in, R.anim.gm_back_out);
    }
}
