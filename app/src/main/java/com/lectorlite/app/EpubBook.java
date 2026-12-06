package com.lectorlite.app;

import android.net.Uri;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lector EPUB minimo y sin dependencias: ZipFile + XmlPullParser (ambos incluidos en Android 4).
 * No descomprime nada a disco: cada recurso se lee del ZIP bajo demanda.
 */
public final class EpubBook {

    public static final class TocItem {
        public final String title;
        public final int spineIndex;

        TocItem(String title, int spineIndex) {
            this.title = title;
            this.spineIndex = spineIndex;
        }
    }

    public String title;
    public String author;
    public String coverPath;                                  // ruta dentro del ZIP o null
    public final List<String> spine = new ArrayList<String>(); // capitulos (rutas dentro del ZIP)
    public final List<TocItem> toc = new ArrayList<TocItem>();

    private final Map<String, String> mediaTypes = new HashMap<String, String>();
    private final Map<String, String> lowerIndex = new HashMap<String, String>();
    private final Map<String, Integer> spineIndex = new HashMap<String, Integer>();
    private String ncxPath;
    private String navPath;
    private ZipFile zip;

    private EpubBook() {
    }

    public static EpubBook open(java.io.File file) throws IOException {
        EpubBook b = new EpubBook();
        b.zip = new ZipFile(file);
        try {
            b.parse();
        } catch (Exception e) {
            b.close();
            throw new IOException("EPUB invalido: " + e);
        }
        return b;
    }

    public void close() {
        Utils.closeZip(zip);
        zip = null;
    }

    // ------------------------------------------------------------------ acceso al ZIP

    /** Nombre real de la entrada (tolera diferencias de mayusculas). */
    public String actualName(String path) {
        ZipFile z = zip;
        if (z == null || path == null) {
            return null;
        }
        if (z.getEntry(path) != null) {
            return path;
        }
        return lowerIndex.get(path.toLowerCase(Locale.US));
    }

    public InputStream stream(String path) throws IOException {
        ZipFile z = zip;
        String name = actualName(path);
        if (z == null || name == null) {
            return null;
        }
        ZipEntry e = z.getEntry(name);
        return e == null ? null : z.getInputStream(e);
    }

    public byte[] readBytes(String path) throws IOException {
        InputStream in = stream(path);
        if (in == null) {
            return null;
        }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(16 * 1024);
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        } finally {
            Utils.closeQuietly(in);
        }
    }

    /** HTML/XHTML del capitulo como String (detecta BOM y encoding declarado). */
    public String readChapter(int index) throws IOException {
        if (index < 0 || index >= spine.size()) {
            return null;
        }
        byte[] data = readBytes(spine.get(index));
        if (data == null) {
            return null;
        }
        int offset = 0;
        String charset = "UTF-8";
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB
                && (data[2] & 0xFF) == 0xBF) {
            offset = 3;
        } else {
            String head = new String(data, 0, Math.min(data.length, 200));
            int i = head.indexOf("encoding=");
            if (i >= 0 && i + 10 < head.length()) {
                char q = head.charAt(i + 9);
                int end = head.indexOf(q, i + 10);
                if (end > 0) {
                    charset = head.substring(i + 10, end);
                }
            }
        }
        try {
            return new String(data, offset, data.length - offset, charset);
        } catch (UnsupportedEncodingException e) {
            return new String(data, offset, data.length - offset);
        }
    }

    public int spineIndexOf(String path) {
        if (path == null) {
            return -1;
        }
        Integer i = spineIndex.get(path);
        if (i == null) {
            i = spineIndex.get(path.toLowerCase(Locale.US));
        }
        return i == null ? -1 : i;
    }

    public String mimeOf(String path) {
        String m = mediaTypes.get(path);
        if (m != null) {
            return "application/xhtml+xml".equals(m) ? "text/html" : m;
        }
        String p = path.toLowerCase(Locale.US);
        if (p.endsWith(".xhtml") || p.endsWith(".html") || p.endsWith(".htm")) return "text/html";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".gif")) return "image/gif";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".webp")) return "image/webp";
        if (p.endsWith(".ttf")) return "application/x-font-ttf";
        if (p.endsWith(".otf")) return "application/x-font-opentype";
        if (p.endsWith(".woff")) return "application/font-woff";
        return "application/octet-stream";
    }

    // ------------------------------------------------------------------ rutas

    public static String dirOf(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? "" : path.substring(0, i);
    }

    /** Quita "." y ".." y barras duplicadas. */
    public static String normalize(String full) {
        if (full == null) {
            return "";
        }
        String[] parts = full.split("/");
        ArrayList<String> out = new ArrayList<String>();
        for (String s : parts) {
            if (s.length() == 0 || ".".equals(s)) {
                continue;
            }
            if ("..".equals(s)) {
                if (!out.isEmpty()) {
                    out.remove(out.size() - 1);
                }
            } else {
                out.add(s);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) {
                sb.append('/');
            }
            sb.append(out.get(i));
        }
        return sb.toString();
    }

    /** Resuelve un href relativo (con %20, ../, etc.) contra el directorio base. */
    static String resolve(String baseDir, String href) {
        String h = Uri.decode(href);
        if (h == null) {
            return "";
        }
        String full = h.startsWith("/") ? h : (baseDir.length() == 0 ? h : baseDir + "/" + h);
        return normalize(full);
    }

    // ------------------------------------------------------------------ parseo

    private static XmlPullParser newParser(InputStream in) throws Exception {
        XmlPullParser p = Xml.newPullParser();
        try {
            // tolera entidades HTML sueltas (&nbsp;) en nav.xhtml
            p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true);
        } catch (Exception ignored) {
            // no todos los parsers lo soportan
        }
        p.setInput(in, null);
        return p;
    }

    private static String safeText(XmlPullParser p) {
        try {
            String t = p.nextText();
            return t == null ? null : t.trim();
        } catch (Exception e) {
            return null;
        }
    }

    private void parse() throws Exception {
        Enumeration<? extends ZipEntry> en = zip.entries();
        while (en.hasMoreElements()) {
            String name = en.nextElement().getName();
            lowerIndex.put(name.toLowerCase(Locale.US), name);
        }
        String opf = findOpfPath();
        if (opf == null) {
            throw new IOException("sin OPF");
        }
        parseOpf(opf);
        if (spine.isEmpty()) {
            throw new IOException("sin capitulos");
        }
        buildToc();
    }

    private String findOpfPath() throws Exception {
        InputStream in = stream("META-INF/container.xml");
        if (in == null) {
            return null;
        }
        try {
            XmlPullParser p = newParser(in);
            int ev;
            while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && "rootfile".equals(p.getName())) {
                    String fp = p.getAttributeValue(null, "full-path");
                    if (fp != null) {
                        return normalize(Uri.decode(fp));
                    }
                }
            }
        } finally {
            Utils.closeQuietly(in);
        }
        return null;
    }

    private void parseOpf(String opfPath) throws Exception {
        String baseDir = dirOf(opfPath);
        // id -> {ruta, media-type, properties}
        Map<String, String[]> manifest = new LinkedHashMap<String, String[]>();
        List<String> spineIds = new ArrayList<String>();
        String coverId = null;
        String tocId = null;

        InputStream in = stream(opfPath);
        if (in == null) {
            throw new IOException("OPF ilegible");
        }
        try {
            XmlPullParser p = newParser(in);
            boolean inMetadata = false;
            int ev;
            while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = p.getName();
                    if (n.equals("metadata") || n.endsWith(":metadata")) {
                        inMetadata = true;
                    } else if (inMetadata && (n.equals("dc:title") || n.equals("title"))) {
                        String t = safeText(p);
                        if (title == null && t != null && t.length() > 0) {
                            title = t;
                        }
                    } else if (inMetadata && (n.equals("dc:creator") || n.equals("creator"))) {
                        String t = safeText(p);
                        if (author == null && t != null && t.length() > 0) {
                            author = t;
                        }
                    } else if (inMetadata && n.equals("meta")) {
                        if ("cover".equals(p.getAttributeValue(null, "name"))) {
                            coverId = p.getAttributeValue(null, "content");
                        }
                    } else if (n.equals("item")) {
                        String id = p.getAttributeValue(null, "id");
                        String href = p.getAttributeValue(null, "href");
                        if (id != null && href != null) {
                            String path = resolve(baseDir, href);
                            String media = p.getAttributeValue(null, "media-type");
                            String props = p.getAttributeValue(null, "properties");
                            manifest.put(id, new String[]{path, media, props});
                            if (media != null) {
                                mediaTypes.put(path, media);
                            }
                        }
                    } else if (n.equals("spine")) {
                        tocId = p.getAttributeValue(null, "toc");
                    } else if (n.equals("itemref")) {
                        String idref = p.getAttributeValue(null, "idref");
                        if (idref != null) {
                            spineIds.add(idref);
                        }
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String n = p.getName();
                    if (n.equals("metadata") || n.endsWith(":metadata")) {
                        inMetadata = false;
                    }
                }
            }
        } finally {
            Utils.closeQuietly(in);
        }

        // Spine: solo entradas HTML que existan de verdad en el ZIP
        for (String id : spineIds) {
            String[] item = manifest.get(id);
            if (item == null) {
                continue;
            }
            String real = actualName(item[0]);
            if (real == null || !isHtml(item[1], real)) {
                continue;
            }
            spineIndex.put(real, spine.size());
            spineIndex.put(real.toLowerCase(Locale.US), spine.size());
            spine.add(real);
        }

        // Caratula: meta cover (EPUB2) -> properties=cover-image (EPUB3) -> imagen "cover"
        if (coverId != null) {
            String[] it = manifest.get(coverId);
            if (it != null && it[1] != null && it[1].startsWith("image/")) {
                coverPath = actualName(it[0]);
            }
        }
        if (coverPath == null) {
            for (String[] it : manifest.values()) {
                if (it[2] != null && it[2].contains("cover-image")) {
                    coverPath = actualName(it[0]);
                    break;
                }
            }
        }
        if (coverPath == null) {
            for (Map.Entry<String, String[]> e : manifest.entrySet()) {
                String[] it = e.getValue();
                boolean image = it[1] != null && it[1].startsWith("image/");
                if (image && (e.getKey().toLowerCase(Locale.US).contains("cover")
                        || it[0].toLowerCase(Locale.US).contains("cover"))) {
                    coverPath = actualName(it[0]);
                    break;
                }
            }
        }

        // Rutas del indice
        if (tocId != null && manifest.get(tocId) != null) {
            ncxPath = actualName(manifest.get(tocId)[0]);
        }
        for (String[] it : manifest.values()) {
            if (it[2] != null && it[2].contains("nav")) {
                navPath = actualName(it[0]);
                break;
            }
        }
        if (ncxPath == null) {
            for (String[] it : manifest.values()) {
                if ("application/x-dtbncx+xml".equals(it[1])) {
                    ncxPath = actualName(it[0]);
                    break;
                }
            }
        }
    }

    private static boolean isHtml(String media, String path) {
        if (media != null) {
            return media.contains("html") || media.contains("xml") && !media.contains("ncx");
        }
        String p = path.toLowerCase(Locale.US);
        return p.endsWith(".xhtml") || p.endsWith(".html") || p.endsWith(".htm");
    }

    // ------------------------------------------------------------------ indice

    private void buildToc() {
        try {
            if (navPath != null) {
                parseNav(navPath);
            }
        } catch (Exception ignored) {
            toc.clear();
        }
        if (toc.isEmpty() && ncxPath != null) {
            try {
                parseNcx(ncxPath);
            } catch (Exception ignored) {
                toc.clear();
            }
        }
        if (toc.isEmpty()) {
            for (int i = 0; i < spine.size(); i++) {
                toc.add(new TocItem("Sección " + (i + 1), i));
            }
        }
    }

    private void addToc(String label, String src, String baseDir) {
        if (src == null) {
            return;
        }
        int hash = src.indexOf('#');
        String file = hash >= 0 ? src.substring(0, hash) : src;
        if (file.length() == 0) {
            return;
        }
        int idx = spineIndexOf(resolve(baseDir, file));
        if (idx < 0) {
            return;
        }
        String l = label == null ? "" : label.trim();
        if (l.length() == 0) {
            l = "Sección " + (idx + 1);
        }
        toc.add(new TocItem(l, idx));
    }

    private void parseNcx(String path) throws Exception {
        String baseDir = dirOf(path);
        InputStream in = stream(path);
        if (in == null) {
            return;
        }
        try {
            XmlPullParser p = newParser(in);
            String label = null;
            boolean inLabel = false;
            int ev;
            while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = p.getName();
                    if ("pageList".equals(n) || "navList".equals(n)) {
                        break;
                    } else if ("navLabel".equals(n)) {
                        inLabel = true;
                    } else if (inLabel && "text".equals(n)) {
                        label = safeText(p);
                    } else if ("content".equals(n)) {
                        addToc(label, p.getAttributeValue(null, "src"), baseDir);
                        label = null;
                    }
                } else if (ev == XmlPullParser.END_TAG && "navLabel".equals(p.getName())) {
                    inLabel = false;
                }
            }
        } finally {
            Utils.closeQuietly(in);
        }
    }

    private void parseNav(String path) throws Exception {
        String baseDir = dirOf(path);
        InputStream in = stream(path);
        if (in == null) {
            return;
        }
        try {
            XmlPullParser p = newParser(in);
            boolean inTocNav = false;
            int ev;
            while ((ev = p.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String n = p.getName();
                    if ("nav".equals(n)) {
                        String t = p.getAttributeValue(null, "epub:type");
                        if (t == null) {
                            t = p.getAttributeValue(null, "type");
                        }
                        inTocNav = t != null && t.contains("toc");
                    } else if (inTocNav && "a".equals(n)) {
                        String href = p.getAttributeValue(null, "href");
                        addToc(collectText(p), href, baseDir);
                    }
                } else if (ev == XmlPullParser.END_TAG && "nav".equals(p.getName()) && inTocNav) {
                    break;
                }
            }
        } finally {
            Utils.closeQuietly(in);
        }
    }

    /** Texto de un elemento (incluye hijos tipo span). El parser debe estar en su START_TAG. */
    private static String collectText(XmlPullParser p) throws Exception {
        StringBuilder sb = new StringBuilder();
        int depth = 1;
        while (depth > 0) {
            int ev = p.next();
            if (ev == XmlPullParser.END_DOCUMENT) {
                break;
            } else if (ev == XmlPullParser.START_TAG) {
                depth++;
            } else if (ev == XmlPullParser.END_TAG) {
                depth--;
            } else if (ev == XmlPullParser.TEXT) {
                sb.append(p.getText());
            }
        }
        return sb.toString().trim();
    }
}
