package com.lectorlite.app;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import com.shockwave.pdfium.PdfDocument;
import com.shockwave.pdfium.PdfiumCore;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;

/**
 * Copia el archivo elegido a files/books/, calcula su MD5 (id y deteccion de duplicados),
 * lee titulo/autor y genera la caratula. Debe llamarse desde un hilo de fondo.
 */
public final class BookImporter {
    private BookImporter() {
    }

    /** @return el libro (nuevo o ya existente) o null si no es un PDF/EPUB valido. */
    public static Book importUri(Context ctx, Uri uri) {
        LibraryStore store = LibraryStore.get(ctx);
        InputStream in = null;
        OutputStream out = null;
        File tmp = null;
        File dest = null;
        boolean ok = false;
        try {
            String name = displayName(ctx, uri);
            tmp = new File(store.booksDir(), "import_" + System.nanoTime() + ".tmp");
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            out = new BufferedOutputStream(new FileOutputStream(tmp), 64 * 1024);
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] buf = new byte[32 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                md.update(buf, 0, n);
                total += n;
            }
            out.flush();
            Utils.closeQuietly(out);
            out = null;
            if (total == 0) {
                return null;
            }

            String id = Utils.hex(md.digest());
            Book existing = store.find(id);
            if (existing != null) {
                return existing;
            }

            String type = detectType(tmp);
            if (type == null) {
                return null;
            }
            dest = new File(store.booksDir(), id + "." + type);
            if (!tmp.renameTo(dest)) {
                return null;
            }
            tmp = null;

            Book b = new Book();
            b.id = id;
            b.type = type;
            b.file = dest.getName();
            b.added = System.currentTimeMillis();
            b.lastOpened = b.added;
            if (!fillMetadata(ctx, b, dest, name)) {
                return null;
            }
            store.add(b);
            CoverCache.get(ctx).loadSync(b);   // la portada queda lista en disco
            ok = true;
            return b;
        } catch (Throwable t) {
            return null;
        } finally {
            Utils.closeQuietly(in);
            Utils.closeQuietly(out);
            if (tmp != null) {
                tmp.delete();
            }
            if (!ok && dest != null) {
                dest.delete();
            }
        }
    }

    /** Cabecera del archivo: %PDF = PDF, PK = ZIP (EPUB). Se ignora la extension. */
    private static String detectType(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            byte[] h = new byte[5];
            int n = in.read(h);
            if (n >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F') {
                return "pdf";
            }
            if (n >= 2 && h[0] == 'P' && h[1] == 'K') {
                return "epub";
            }
            return null;
        } finally {
            Utils.closeQuietly(in);
        }
    }

    private static boolean fillMetadata(Context ctx, Book b, File f, String name) {
        b.title = Utils.cleanTitle(name);
        b.author = "";
        if (b.isPdf()) {
            try {
                PdfiumCore core = new PdfiumCore(ctx);
                ParcelFileDescriptor fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfDocument doc;
                try {
                    doc = core.newDocument(fd);
                } catch (Exception e) {
                    try {
                        fd.close();
                    } catch (IOException ignored) {
                        // nada
                    }
                    throw e;
                }
                try {
                    PdfDocument.Meta m = core.getDocumentMeta(doc);
                    if (m != null) {
                        String t = m.getTitle();
                        if (t != null && t.trim().length() > 1 && !t.contains("Microsoft Word")
                                && !t.toLowerCase().endsWith(".doc") && !t.toLowerCase().endsWith(".docx")) {
                            b.title = t.trim();
                        }
                        String a = m.getAuthor();
                        if (a != null && a.trim().length() > 0) {
                            b.author = a.trim();
                        }
                    }
                } finally {
                    core.closeDocument(doc);
                }
            } catch (Throwable ignored) {
                // PDF con contrasena o rarezas: se queda el nombre del archivo
            }
            return true;
        }
        // EPUB: si no se puede abrir, no es un EPUB valido
        try {
            EpubBook e = EpubBook.open(f);
            try {
                if (e.title != null && e.title.length() > 0) {
                    b.title = e.title;
                }
                if (e.author != null) {
                    b.author = e.author;
                }
            } finally {
                e.close();
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String displayName(Context ctx, Uri uri) {
        String name = null;
        if ("content".equals(uri.getScheme())) {
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                        null, null, null);
                if (c != null && c.moveToFirst()) {
                    name = c.getString(0);
                }
            } catch (Exception ignored) {
                // algunos proveedores no soportan la consulta
            } finally {
                if (c != null) {
                    c.close();
                }
            }
        }
        if (name == null) {
            name = uri.getLastPathSegment();
        }
        return name == null ? "Libro" : name;
    }
}
