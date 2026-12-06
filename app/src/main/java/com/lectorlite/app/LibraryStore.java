package com.lectorlite.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Indice de la biblioteca: un JSON pequeno en SharedPreferences.
 * Los libros se copian a files/books/ para funcionar sin permisos de almacenamiento.
 */
public final class LibraryStore {
    private static final String KEY = "library_json";
    private static LibraryStore instance;

    private final Context app;
    private final SharedPreferences sp;
    private final List<Book> books = new ArrayList<Book>();

    public static synchronized LibraryStore get(Context c) {
        if (instance == null) {
            instance = new LibraryStore(c.getApplicationContext());
        }
        return instance;
    }

    private LibraryStore(Context app) {
        this.app = app;
        this.sp = app.getSharedPreferences("library", Context.MODE_PRIVATE);
        load();
    }

    public File booksDir() {
        File d = new File(app.getFilesDir(), "books");
        if (!d.exists()) {
            d.mkdirs();
        }
        return d;
    }

    public File fileOf(Book b) {
        return new File(booksDir(), b.file);
    }

    private void load() {
        books.clear();
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Book b = new Book();
                b.id = o.getString("id");
                b.title = o.optString("title", "Libro");
                b.author = o.optString("author", "");
                b.type = o.optString("type", "pdf");
                b.file = o.getString("file");
                b.added = o.optLong("added", 0);
                b.lastOpened = o.optLong("last", 0);
                books.add(b);
            }
        } catch (JSONException e) {
            // indice danado: se empieza vacio
        }
    }

    private void save() {
        JSONArray arr = new JSONArray();
        try {
            for (Book b : books) {
                JSONObject o = new JSONObject();
                o.put("id", b.id);
                o.put("title", b.title);
                o.put("author", b.author);
                o.put("type", b.type);
                o.put("file", b.file);
                o.put("added", b.added);
                o.put("last", b.lastOpened);
                arr.put(o);
            }
        } catch (JSONException e) {
            return;
        }
        sp.edit().putString(KEY, arr.toString()).apply();
    }

    /** Copia ordenada (ultimo abierto primero) con el progreso ya cargado. */
    public synchronized List<Book> snapshot() {
        List<Book> copy = new ArrayList<Book>(books);
        Collections.sort(copy, new Comparator<Book>() {
            @Override
            public int compare(Book a, Book b) {
                long ka = Math.max(a.lastOpened, a.added);
                long kb = Math.max(b.lastOpened, b.added);
                return ka == kb ? 0 : (ka < kb ? 1 : -1);
            }
        });
        for (Book b : copy) {
            b.progress = Prefs.progress(app, b.id);
        }
        return copy;
    }

    public synchronized Book find(String id) {
        if (id == null) {
            return null;
        }
        for (Book b : books) {
            if (b.id.equals(id)) {
                return b;
            }
        }
        return null;
    }

    public synchronized void add(Book b) {
        if (find(b.id) == null) {
            books.add(b);
            save();
        }
    }

    public synchronized void touch(String id) {
        Book b = find(id);
        if (b != null) {
            b.lastOpened = System.currentTimeMillis();
            save();
        }
    }

    public synchronized void remove(Book b) {
        books.remove(b);
        save();
        fileOf(b).delete();
        Prefs.clearBook(app, b.id);
        CoverCache.get(app).remove(b.id);
    }
}
