package com.lectorlite.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Preferencias y progreso de lectura (SharedPreferences; apply() es asincrono y ligero). */
public final class Prefs {
    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("lector_prefs", Context.MODE_PRIVATE);
    }

    public static int theme(Context c) {
        return sp(c).getInt("theme", ReaderTheme.LIGHT);
    }

    public static void setTheme(Context c, int theme) {
        sp(c).edit().putInt("theme", theme).apply();
    }

    public static int fontPercent(Context c) {
        return sp(c).getInt("font_percent", 100);
    }

    public static void setFontPercent(Context c, int percent) {
        sp(c).edit().putInt("font_percent", percent).apply();
    }

    // ---- Progreso por libro ----

    public static void savePosition(Context c, String id, int chapter, float fraction) {
        sp(c).edit().putInt("ch_" + id, chapter).putFloat("fr_" + id, fraction).apply();
    }

    public static int chapter(Context c, String id) {
        return sp(c).getInt("ch_" + id, 0);
    }

    public static float fraction(Context c, String id) {
        return sp(c).getFloat("fr_" + id, 0f);
    }

    public static void savePage(Context c, String id, int page) {
        sp(c).edit().putInt("pg_" + id, page).apply();
    }

    public static int page(Context c, String id) {
        return sp(c).getInt("pg_" + id, 0);
    }

    public static void saveProgress(Context c, String id, int percent) {
        sp(c).edit().putInt("pct_" + id, Math.max(0, Math.min(100, percent))).apply();
    }

    public static int progress(Context c, String id) {
        return sp(c).getInt("pct_" + id, 0);
    }

    public static void clearBook(Context c, String id) {
        sp(c).edit().remove("ch_" + id).remove("fr_" + id).remove("pg_" + id)
                .remove("pct_" + id).apply();
    }
}
