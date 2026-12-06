package com.lectorlite.app;

import android.content.Context;
import android.util.AttributeSet;
import android.webkit.WebView;

/** WebView que expone el rango de scroll y avisa cuando se desplaza. */
public class ReaderWebView extends WebView {
    public interface ScrollListener {
        void onScrolled();
    }

    private ScrollListener listener;

    public ReaderWebView(Context context) {
        super(context);
    }

    public ReaderWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public ReaderWebView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    public void setScrollListener(ScrollListener l) {
        listener = l;
    }

    /** Alto total del contenido en pixeles (computeVerticalScrollRange es protegido). */
    public int contentRange() {
        return computeVerticalScrollRange();
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (listener != null) {
            listener.onScrolled();
        }
    }
}
