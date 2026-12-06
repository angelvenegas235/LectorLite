package com.lectorlite.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.ParcelFileDescriptor;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.shockwave.pdfium.PdfDocument;
import com.shockwave.pdfium.PdfiumCore;

import java.io.File;
import java.io.IOException;

/**
 * Genera miniaturas 300x450 en RGB_565 (2 bytes por pixel = la mitad que ARGB_8888).
 * PDF: primera pagina renderizada con PDFium. EPUB: imagen de portada del OPF.
 * Si falla algo, dibuja una portada de color con el titulo.
 */
final class CoverFactory {
    static final int W = 300;
    static final int H = 450;

    private CoverFactory() {
    }

    static Bitmap create(Context ctx, Book book, File file) {
        Bitmap b = null;
        try {
            b = book.isPdf() ? pdfCover(ctx, file) : epubCover(file);
        } catch (Throwable t) {
            // Incluye OutOfMemoryError y UnsatisfiedLinkError: la biblioteca nunca debe cerrarse por una portada.
            b = null;
        }
        return b != null ? b : placeholder(book);
    }

    // ------------------------------------------------------------------ PDF

    private static Bitmap pdfCover(Context ctx, File file) throws Exception {
        PdfiumCore core = new PdfiumCore(ctx);
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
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
        Bitmap argb = null;
        try {
            core.openPage(doc, 0);
            int pw = Math.max(1, core.getPageWidthPoint(doc, 0));
            int ph = Math.max(1, core.getPageHeightPoint(doc, 0));
            float scale = Math.max((float) W / pw, (float) H / ph);
            int dw = Math.round(pw * scale);
            int dh = Math.round(ph * scale);
            argb = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            argb.eraseColor(Color.WHITE);
            core.renderPageBitmap(doc, argb, 0, (W - dw) / 2, 0, dw, dh);
            // ARGB_8888 temporal (540 KB) -> RGB_565 definitivo (270 KB)
            return argb.copy(Bitmap.Config.RGB_565, false);
        } finally {
            if (argb != null) {
                argb.recycle();
            }
            core.closeDocument(doc);
        }
    }

    // ------------------------------------------------------------------ EPUB

    private static Bitmap epubCover(File file) throws Exception {
        EpubBook epub = EpubBook.open(file);
        try {
            if (epub.coverPath == null) {
                return null;
            }
            byte[] data = epub.readBytes(epub.coverPath);
            return data == null ? null : decodeCrop(data);
        } finally {
            epub.close();
        }
    }

    /** Decodifica con inSampleSize (sin cargar la imagen completa) y recorta a 2:3. */
    private static Bitmap decodeCrop(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        while (o.outWidth / (sample * 2) >= W && o.outHeight / (sample * 2) >= H) {
            sample *= 2;
        }
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap src = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (src == null) {
            return null;
        }
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        float scale = Math.max((float) W / src.getWidth(), (float) H / src.getHeight());
        float dw = src.getWidth() * scale;
        float dh = src.getHeight() * scale;
        float left = (W - dw) / 2f;
        float top = (H - dh) / 2f;
        c.drawBitmap(src, null, new RectF(left, top, left + dw, top + dh),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        src.recycle();
        return out;
    }

    // ------------------------------------------------------------------ portada generada

    static Bitmap placeholder(Book book) {
        int[] palette = {0xFF8E5A3C, 0xFF3C6E71, 0xFF6B4E71, 0xFF4F6D4A,
                0xFF9C4A4A, 0xFF3F5B8A, 0xFF7A6A3A};
        int color = palette[(book.id.hashCode() & 0x7FFFFFFF) % palette.length];

        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(out);
        c.drawColor(color);

        Paint spine = new Paint();
        spine.setColor(0x33000000);
        c.drawRect(0, 0, 16, H, spine);

        String title = book.title == null ? "" : book.title;
        if (title.length() > 70) {
            title = title.substring(0, 70) + "…";
        }
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.WHITE);
        tp.setTextSize(30);
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        StaticLayout titleLayout = new StaticLayout(title, tp, W - 64,
                Layout.Alignment.ALIGN_CENTER, 1.1f, 0f, false);
        c.save();
        c.translate(40, 56);
        c.clipRect(0, 0, W - 64, 270);
        titleLayout.draw(c);
        c.restore();

        String author = book.author == null ? "" : book.author;
        if (author.length() > 40) {
            author = author.substring(0, 40) + "…";
        }
        if (author.length() > 0) {
            TextPaint ap = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            ap.setColor(0xDDFFFFFF);
            ap.setTextSize(21);
            StaticLayout authorLayout = new StaticLayout(author, ap, W - 64,
                    Layout.Alignment.ALIGN_CENTER, 1f, 0f, false);
            c.save();
            c.translate(40, H - 96);
            c.clipRect(0, 0, W - 64, 70);
            authorLayout.draw(c);
            c.restore();
        }
        return out;
    }
}
