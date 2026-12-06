package com.lectorlite.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Cache de caratulas en dos niveles:
 *  1) memoria: LruCache limitado (~10 % del heap, maximo 24 MB)
 *  2) disco: files/covers/<id>.jpg (miniatura ya reducida, se decodifica en RGB_565)
 * La biblioteca abre al instante: solo se renderiza una vez por libro.
 */
public final class CoverCache {

    public interface Callback {
        void onLoaded(String id, Bitmap bmp);
    }

    private static CoverCache instance;

    private final Context app;
    private final LruCache<String, Bitmap> mem;
    private final File dir;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    public static synchronized CoverCache get(Context c) {
        if (instance == null) {
            instance = new CoverCache(c.getApplicationContext());
        }
        return instance;
    }

    private CoverCache(Context app) {
        this.app = app;
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024);
        int cacheKb = Math.max(2048, Math.min(maxKb / 10, 24 * 1024));
        mem = new LruCache<String, Bitmap>(cacheKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return (value.getRowBytes() * value.getHeight()) / 1024;
            }
        };
        dir = new File(app.getFilesDir(), "covers");
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    /** Devuelve la portada si ya esta en memoria (llamada barata, desde el hilo UI). */
    public Bitmap peek(String id) {
        return mem.get(id);
    }

    /** Carga asincrona: disco -> si no existe, se genera y se guarda. */
    public void load(final Book book, final Callback cb) {
        pool.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = loadSync(book);
                if (b != null) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            cb.onLoaded(book.id, b);
                        }
                    });
                }
            }
        });
    }

    /** Version bloqueante (para hilos de fondo, p. ej. al importar). */
    public Bitmap loadSync(Book book) {
        Bitmap b = mem.get(book.id);
        if (b != null) {
            return b;
        }
        File f = file(book.id);
        if (f.exists()) {
            b = decode(f);
        }
        if (b == null) {
            File src = LibraryStore.get(app).fileOf(book);
            b = CoverFactory.create(app, book, src);
            if (b != null) {
                save(book.id, b);
            }
        }
        if (b != null) {
            mem.put(book.id, b);
        }
        return b;
    }

    public void remove(String id) {
        mem.remove(id);
        file(id).delete();
    }

    /** Libera la cache en memoria (poca RAM). El disco se conserva. */
    public void trim() {
        mem.evictAll();
    }

    private File file(String id) {
        return new File(dir, id + ".jpg");
    }

    private Bitmap decode(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            mem.evictAll();
            return null;
        }
    }

    private void save(String id, Bitmap b) {
        File tmp = new File(dir, id + ".tmp");
        OutputStream out = null;
        try {
            out = new BufferedOutputStream(new FileOutputStream(tmp));
            b.compress(Bitmap.CompressFormat.JPEG, 85, out);
            out.flush();
            Utils.closeQuietly(out);
            out = null;
            tmp.renameTo(file(id));
        } catch (Exception e) {
            tmp.delete();
        } finally {
            Utils.closeQuietly(out);
        }
    }
}
