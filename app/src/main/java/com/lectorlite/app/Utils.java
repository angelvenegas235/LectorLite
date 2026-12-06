package com.lectorlite.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;

import java.io.Closeable;
import java.util.zip.ZipFile;

public final class Utils {
    private Utils() {
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static void closeQuietly(Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignored) {
                // nada
            }
        }
    }

    /** ZipFile solo implementa Closeable desde API 19, por eso tiene su propio metodo. */
    public static void closeZip(ZipFile z) {
        if (z != null) {
            try {
                z.close();
            } catch (Exception ignored) {
                // nada
            }
        }
    }

    /** true si el toque cae dentro de la vista (coordenadas de pantalla). */
    public static boolean hit(View v, MotionEvent e) {
        if (v.getVisibility() != View.VISIBLE) {
            return false;
        }
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        float x = e.getRawX();
        float y = e.getRawY();
        return x >= loc[0] && x <= loc[0] + v.getWidth() && y >= loc[1] && y <= loc[1] + v.getHeight();
    }

    public static String hex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /** "mi_libro_v2.pdf" -> "mi libro v2" */
    public static String cleanTitle(String name) {
        if (name == null) {
            return "Libro";
        }
        String n = name;
        int dot = n.lastIndexOf('.');
        if (dot > 0 && n.length() - dot <= 6) {
            n = n.substring(0, dot);
        }
        n = n.replace('_', ' ').trim();
        while (n.contains("  ")) {
            n = n.replace("  ", " ");
        }
        return n.length() == 0 ? "Libro" : n;
    }

    /** Modo inmersivo solo en API 19+. En versiones anteriores basta el tema Fullscreen. */
    public static void immersive(Window w) {
        if (Build.VERSION.SDK_INT >= 19) {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    /** Color de la barra de estado de la biblioteca (API 21+) e iconos oscuros (API 23+). */
    public static void statusBar(Activity a, int color, boolean darkIcons) {
        if (Build.VERSION.SDK_INT >= 21) {
            a.getWindow().setStatusBarColor(color);
        }
        if (Build.VERSION.SDK_INT >= 23) {
            View decor = a.getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (darkIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /** Fundido simple (ViewPropertyAnimator, API 12+): casi no toca la GPU. */
    public static void fade(final View v, boolean show) {
        v.animate().cancel();
        if (show) {
            v.setAlpha(0f);
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setDuration(150).setListener(null);
        } else {
            v.animate().alpha(0f).setDuration(150).setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    v.setVisibility(View.GONE);
                }
            });
        }
    }
}
