package com.lectorlite.app;

import android.graphics.Color;

import java.util.Locale;

/** Paletas: claro, calido (sepia) y oscuro. Se usan en biblioteca y lectores. */
public final class ReaderTheme {
    public static final int LIGHT = 0;
    public static final int SEPIA = 1;
    public static final int DARK = 2;

    public final int id;
    public final int bg;
    public final int fg;
    public final int muted;
    public final int bar;
    public final int barText;
    public final int link;
    public final int accent;
    public final int track;

    private ReaderTheme(int id, String bg, String fg, String muted, String bar,
                        String barText, String link, String accent, String track) {
        this.id = id;
        this.bg = Color.parseColor(bg);
        this.fg = Color.parseColor(fg);
        this.muted = Color.parseColor(muted);
        this.bar = Color.parseColor(bar);
        this.barText = Color.parseColor(barText);
        this.link = Color.parseColor(link);
        this.accent = Color.parseColor(accent);
        this.track = Color.parseColor(track);
    }

    private static final ReaderTheme[] ALL = new ReaderTheme[]{
            new ReaderTheme(LIGHT, "#F7F5F0", "#242424", "#7A7A7A", "#FFFFFF",
                    "#242424", "#B5470F", "#D9541E", "#E1DED7"),
            new ReaderTheme(SEPIA, "#F3E9D2", "#4B3A2A", "#8C7A64", "#E9DDBF",
                    "#4B3A2A", "#9A4B1A", "#C0562A", "#DCCFAE"),
            new ReaderTheme(DARK, "#121212", "#D4D4D4", "#8A8A8A", "#1C1C1C",
                    "#E6E6E6", "#E8905F", "#E8905F", "#2A2A2A")
    };

    public static ReaderTheme get(int index) {
        return ALL[Math.max(0, Math.min(ALL.length - 1, index))];
    }

    public static int next(int index) {
        return (index + 1) % ALL.length;
    }

    public static int nameRes(int index) {
        switch (index) {
            case SEPIA:
                return R.string.theme_sepia;
            case DARK:
                return R.string.theme_dark;
            default:
                return R.string.theme_light;
        }
    }

    /** Color de las barras flotantes del lector (casi opaco). */
    public int barOverlay() {
        return (bar & 0x00FFFFFF) | 0xF2000000;
    }

    public boolean isDark() {
        return id == DARK;
    }

    public static String css(int color) {
        return String.format(Locale.US, "#%06X", color & 0xFFFFFF);
    }
}
