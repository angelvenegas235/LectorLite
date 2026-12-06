package com.lectorlite.app;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lector EPUB sobre WebView.
 * - Sin JavaScript, sin acceso a archivos y sin red: los recursos se sirven desde el ZIP
 *   mediante shouldInterceptRequest (https://epub.local/...).
 * - Tamano de letra con WebSettings.setTextZoom (API 14+): reflujo inmediato, sin recargar.
 * - Tema inyectado como CSS en el capitulo antes de cargarlo.
 * - Toques: borde izquierdo = pagina anterior, borde derecho = siguiente, centro = barras.
 */
public class EpubReaderActivity extends Activity {

    private static final String HOST = "epub.local";

    private Book book;
    private volatile EpubBook epub;

    private ReaderWebView web;
    private View root;
    private View topBar;
    private View bottomBar;
    private View loading;
    private TextView tvTitle;
    private TextView tvInfo;
    private TextView btnBack;
    private TextView btnPrev;
    private TextView btnNext;
    private TextView btnToc;
    private TextView btnMinus;
    private TextView btnPlus;
    private TextView btnTheme;

    private ReaderTheme theme;
    private int fontPercent;
    private int chapter;
    private float pendingFraction = -1f;
    private boolean barsVisible;
    private int loadToken;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private GestureDetector gestures;
    private ObjectAnimator scrollAnim;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        book = LibraryStore.get(this).find(getIntent().getStringExtra("book_id"));
        if (book == null) {
            finish();
            return;
        }
        theme = ReaderTheme.get(Prefs.theme(this));
        fontPercent = Prefs.fontPercent(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_epub);

        root = findViewById(R.id.root);
        web = (ReaderWebView) findViewById(R.id.web);
        topBar = findViewById(R.id.top_bar);
        bottomBar = findViewById(R.id.bottom_bar);
        loading = findViewById(R.id.loading);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        tvInfo = (TextView) findViewById(R.id.tv_info);
        btnBack = (TextView) findViewById(R.id.btn_back);
        btnPrev = (TextView) findViewById(R.id.btn_prev);
        btnNext = (TextView) findViewById(R.id.btn_next);
        btnToc = (TextView) findViewById(R.id.btn_toc);
        btnMinus = (TextView) findViewById(R.id.btn_font_minus);
        btnPlus = (TextView) findViewById(R.id.btn_font_plus);
        btnTheme = (TextView) findViewById(R.id.btn_theme);
        tvTitle.setText(book.title);

        setupWebView();
        setupButtons();
        applyChrome();

        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                return handleTap(e);
            }
        });

        openEpubAsync();
    }

    // ------------------------------------------------------------------ preparacion

    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDefaultTextEncodingName("utf-8");
        s.setTextZoom(fontPercent);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setScrollListener(new ReaderWebView.ScrollListener() {
            @Override
            public void onScrolled() {
                if (barsVisible) {
                    updateInfo();
                }
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                return serve(url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                handleLink(url);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                loading.setVisibility(View.GONE);
                if (pendingFraction >= 0f) {
                    float f = pendingFraction;
                    pendingFraction = -1f;
                    scrollToFraction(f, 80);
                }
            }
        });
    }

    private void setupButtons() {
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prevChapter(false);
            }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nextChapter();
            }
        });
        btnToc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showToc();
            }
        });
        btnMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                changeFont(-10);
            }
        });
        btnPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                changeFont(10);
            }
        });
        btnTheme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleTheme();
            }
        });
    }

    private void openEpubAsync() {
        final File f = LibraryStore.get(this).fileOf(book);
        worker.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final EpubBook e = EpubBook.open(f);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            onEpubReady(e);
                        }
                    });
                } catch (Throwable t) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                Toast.makeText(EpubReaderActivity.this, R.string.open_failed,
                                        Toast.LENGTH_LONG).show();
                                finish();
                            }
                        }
                    });
                }
            }
        });
    }

    private void onEpubReady(EpubBook e) {
        if (isFinishing()) {
            e.close();
            return;
        }
        epub = e;
        int ch = Math.max(0, Math.min(e.spine.size() - 1, Prefs.chapter(this, book.id)));
        openChapter(ch, Prefs.fraction(this, book.id));
    }

    // ------------------------------------------------------------------ capitulos

    private void openChapter(final int index, float fraction) {
        final EpubBook e = epub;
        if (e == null || index < 0 || index >= e.spine.size()) {
            return;
        }
        chapter = index;
        pendingFraction = fraction;
        final int token = ++loadToken;
        final ReaderTheme th = theme;
        final String base = baseUrl(e.spine.get(index));
        worker.execute(new Runnable() {
            @Override
            public void run() {
                String html;
                try {
                    html = prepareHtml(e, index, th);
                } catch (Throwable t) {   // incluye OutOfMemoryError con capitulos enormes
                    html = "<html><body><p>" + getString(R.string.loading_chapter_error)
                            + "</p></body></html>";
                }
                final String page = html;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (token != loadToken || isFinishing()) {
                            return;
                        }
                        web.loadDataWithBaseURL(base, page, "text/html", "UTF-8", null);
                    }
                });
            }
        });
        updateInfo();
    }

    private void nextChapter() {
        EpubBook e = epub;
        if (e == null) {
            return;
        }
        if (chapter + 1 < e.spine.size()) {
            openChapter(chapter + 1, 0f);
        } else {
            Toast.makeText(this, R.string.end_of_book, Toast.LENGTH_SHORT).show();
        }
    }

    private void prevChapter(boolean toEnd) {
        if (epub != null && chapter > 0) {
            openChapter(chapter - 1, toEnd ? 1f : 0f);
        }
    }

    private String prepareHtml(EpubBook e, int index, ReaderTheme th) throws Exception {
        String html = e.readChapter(index);
        if (html == null) {
            html = "<html><head></head><body></body></html>";
        }
        String inject = buildStyle(th);
        int i = indexOfIgnoreCase(html, "</head>", 20000);
        if (i >= 0) {
            return html.substring(0, i) + inject + html.substring(i);
        }
        int j = indexOfIgnoreCase(html, "<body", 20000);
        if (j >= 0) {
            return html.substring(0, j) + "<head>" + inject + "</head>" + html.substring(j);
        }
        return "<html><head>" + inject + "</head><body>" + html + "</body></html>";
    }

    private static int indexOfIgnoreCase(String s, String needle, int limit) {
        int max = Math.min(s.length(), limit) - needle.length();
        for (int i = 0; i <= max; i++) {
            if (s.regionMatches(true, i, needle, 0, needle.length())) {
                return i;
            }
        }
        return -1;
    }

    private static String buildStyle(ReaderTheme t) {
        return "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"
                + "<style>"
                + "html,body{background:" + ReaderTheme.css(t.bg) + " !important;color:"
                + ReaderTheme.css(t.fg) + " !important;}"
                + "body{margin:0 !important;padding:22px 20px 64px 20px !important;"
                + "line-height:1.62 !important;word-wrap:break-word;overflow-wrap:break-word;}"
                + "body *{color:inherit !important;background-color:transparent !important;}"
                + "body a,body a *{color:" + ReaderTheme.css(t.link) + " !important;}"
                + "img,svg,video{max-width:100% !important;height:auto !important;}"
                + "pre,code{white-space:pre-wrap !important;}"
                + "table{max-width:100% !important;}"
                + "</style>";
    }

    private static String baseUrl(String zipPath) {
        return new Uri.Builder().scheme("https").authority(HOST).path("/" + zipPath)
                .build().toString();
    }

    // ------------------------------------------------------------------ recursos y enlaces

    /** Sirve cada recurso del EPUB desde el ZIP. Todo lo que no sea del libro se bloquea. */
    private WebResourceResponse serve(String url) {
        EpubBook e = epub;
        try {
            Uri u = Uri.parse(url);
            if (e == null || !HOST.equals(u.getHost())) {
                return blank();
            }
            String path = EpubBook.normalize(u.getPath());
            InputStream in = e.stream(path);
            if (in == null) {
                return blank();
            }
            String mime = e.mimeOf(path);
            String enc = (mime.startsWith("text/") || mime.contains("xml")
                    || mime.contains("javascript")) ? "UTF-8" : null;
            return new WebResourceResponse(mime, enc, in);
        } catch (Exception ex) {
            return blank();
        }
    }

    private static WebResourceResponse blank() {
        return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
    }

    private void handleLink(String url) {
        EpubBook e = epub;
        Uri u = Uri.parse(url);
        if (e == null || !HOST.equals(u.getHost())) {
            return;   // enlaces externos: ignorados (lector sin red)
        }
        int idx = e.spineIndexOf(EpubBook.normalize(u.getPath()));
        if (idx >= 0) {
            openChapter(idx, 0f);
        }
    }

    // ------------------------------------------------------------------ paginacion por toques

    private boolean handleTap(MotionEvent e) {
        if (epub == null) {
            return false;
        }
        if (barsVisible) {
            if (Utils.hit(topBar, e) || Utils.hit(bottomBar, e)) {
                return false;
            }
            setBars(false);
            return true;
        }
        WebView.HitTestResult r = web.getHitTestResult();
        int type = r == null ? 0 : r.getType();
        if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE
                || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
            return false;   // es un enlace: lo gestiona shouldOverrideUrlLoading
        }
        float x = e.getX() / (float) Math.max(1, root.getWidth());
        if (x < 0.25f) {
            pageBack();
        } else if (x > 0.75f) {
            pageForward();
        } else {
            setBars(true);
        }
        return true;
    }

    private int maxScroll() {
        return Math.max(0, web.contentRange() - web.getHeight());
    }

    private void pageForward() {
        int y = web.getScrollY();
        int max = maxScroll();
        if (y >= max - 4) {
            nextChapter();
        } else {
            animateScroll(Math.min(max, y + Math.round(web.getHeight() * 0.9f)));
        }
    }

    private void pageBack() {
        int y = web.getScrollY();
        if (y <= 4) {
            prevChapter(true);
        } else {
            animateScroll(Math.max(0, y - Math.round(web.getHeight() * 0.9f)));
        }
    }

    private void animateScroll(int to) {
        if (scrollAnim != null) {
            scrollAnim.cancel();
        }
        scrollAnim = ObjectAnimator.ofInt(web, "scrollY", web.getScrollY(), to);
        scrollAnim.setDuration(180);
        scrollAnim.setInterpolator(new DecelerateInterpolator());
        scrollAnim.start();
    }

    private float currentFraction() {
        int max = maxScroll();
        if (max <= 0) {
            return 0f;
        }
        return Math.max(0f, Math.min(1f, web.getScrollY() / (float) max));
    }

    private void scrollToFraction(final float f, long delayMs) {
        web.postDelayed(new Runnable() {
            @Override
            public void run() {
                web.scrollTo(0, Math.round(f * maxScroll()));
                updateInfo();
            }
        }, delayMs);
    }

    // ------------------------------------------------------------------ barras, fuente, tema

    private void setBars(boolean show) {
        barsVisible = show;
        Utils.fade(topBar, show);
        Utils.fade(bottomBar, show);
        if (show) {
            updateInfo();
        }
    }

    private void updateInfo() {
        EpubBook e = epub;
        if (e == null) {
            return;
        }
        int n = e.spine.size();
        float f = pendingFraction >= 0f ? pendingFraction : currentFraction();
        int pct = Math.min(100, Math.round((chapter + f) / n * 100f));
        tvInfo.setText(getString(R.string.chapter_info, chapter + 1, n, pct));
    }

    private void changeFont(int delta) {
        int np = Math.max(60, Math.min(240, fontPercent + delta));
        if (np == fontPercent) {
            return;
        }
        float f = currentFraction();
        fontPercent = np;
        Prefs.setFontPercent(this, np);
        web.getSettings().setTextZoom(np);   // reflujo inmediato, sin recargar el capitulo
        scrollToFraction(f, 250);
        Toast.makeText(this, getString(R.string.font_size, np), Toast.LENGTH_SHORT).show();
    }

    private void cycleTheme() {
        float f = pendingFraction >= 0f ? pendingFraction : currentFraction();
        int next = ReaderTheme.next(theme.id);
        Prefs.setTheme(this, next);
        theme = ReaderTheme.get(next);
        applyChrome();
        openChapter(chapter, f);   // recarga el capitulo con el CSS del nuevo tema
        Toast.makeText(this, ReaderTheme.nameRes(next), Toast.LENGTH_SHORT).show();
    }

    private void applyChrome() {
        root.setBackgroundColor(theme.bg);
        web.setBackgroundColor(theme.bg);
        int bar = theme.barOverlay();
        topBar.setBackgroundColor(bar);
        bottomBar.setBackgroundColor(bar);
        int txt = theme.barText;
        tvTitle.setTextColor(txt);
        btnBack.setTextColor(txt);
        btnPrev.setTextColor(txt);
        btnNext.setTextColor(txt);
        btnToc.setTextColor(txt);
        btnMinus.setTextColor(txt);
        btnPlus.setTextColor(txt);
        btnTheme.setTextColor(theme.accent);
        tvInfo.setTextColor(theme.muted);
    }

    private void showToc() {
        EpubBook e = epub;
        if (e == null) {
            return;
        }
        final List<EpubBook.TocItem> items = e.toc;
        CharSequence[] titles = new CharSequence[items.size()];
        int current = 0;
        for (int i = 0; i < titles.length; i++) {
            titles[i] = items.get(i).title;
            if (items.get(i).spineIndex <= chapter) {
                current = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.toc)
                .setSingleChoiceItems(titles, current, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        openChapter(items.get(which).spineIndex, 0f);
                        setBars(false);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && scrollAnim != null) {
            scrollAnim.cancel();
        }
        if (gestures != null) {
            gestures.onTouchEvent(ev);
        }
        return super.dispatchTouchEvent(ev);
    }

    /** Teclas de volumen = pasar de pagina (solo con las barras ocultas). */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (epub != null && !barsVisible) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                pageForward();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                pageBack();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (epub != null && !barsVisible && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            Utils.immersive(getWindow());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        EpubBook e = epub;
        if (e != null && web != null && book != null) {
            float f = pendingFraction >= 0f ? pendingFraction : currentFraction();
            Prefs.savePosition(this, book.id, chapter, f);
            Prefs.saveProgress(this, book.id, Math.round((chapter + f) / e.spine.size() * 100f));
            web.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loadToken++;
        worker.shutdownNow();
        if (web != null) {
            if (scrollAnim != null) {
                scrollAnim.cancel();
            }
            ViewGroup parent = (ViewGroup) web.getParent();
            if (parent != null) {
                parent.removeView(web);
            }
            web.destroy();
        }
        EpubBook e = epub;
        if (e != null) {
            e.close();
        }
    }
}
