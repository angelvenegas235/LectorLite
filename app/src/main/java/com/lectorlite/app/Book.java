package com.lectorlite.app;

/** Libro de la biblioteca. Solo datos; sin logica pesada. */
public final class Book {
    public String id;        // MD5 del contenido: evita duplicados
    public String title;
    public String author;
    public String type;      // "pdf" | "epub"
    public String file;      // nombre del archivo dentro de files/books
    public long added;
    public long lastOpened;
    public int progress;     // 0..100, se rellena desde Prefs (no se guarda en el JSON)

    public boolean isPdf() {
        return "pdf".equals(type);
    }
}
