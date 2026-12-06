package com.lectorlite.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.InputType;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.github.barteksc.pdfviewer.PDFView;
import com.github.barteksc.pdfviewer.listener.OnErrorListener;
import com.github.barteksc.pdfviewer.listener.OnLoadCompleteListener;
import com.github.barteksc.pdfviewer.listener.OnPageChangeListener;
import com.github.barteksc.pdfviewer.scroll.DefaultScrollHandle;

/**
 * Lector PDF con AndroidPdfViewer 2.8.2 (PDFium).
 * - Paginas renderizadas en RGB_565 por defecto (la mitad de RAM que ARGB_8888).
 * - Carga progresiva por tiles, zoom con pellizco y doble toque.
 * - Tema claro / calido / oscuro con un filtro de color sobre la vista.
 */
public class PdfReaderActivity extends Activity {

    private Book book;
    private PDFView pdf;
    private View root;
    private View topBar;
    private View bottomBar;
    private TextView tvTitle;
    private TextView tvPage;
    private TextView btnBack;
    private TextView btnGoto;
    private TextView btnTheme;

    private ReaderTheme theme;
    private boolean barsVisible;
    private int currentPage;
    private int pageCount;
    private GestureDetector gestures;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        book = LibraryStore.get(this).find(getIntent().getStringExtra("book_id"));
        if (book == null) {
            finish();
            return;
        }
        theme = ReaderTheme.get(Prefs.theme(this));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_pdf);

        root = findViewById(R.id.root);
        pdf = (PDFView) findViewById(R.id.pdf);
        topBar = findViewById(R.id.top_bar);
        bottomBar = findViewById(R.id.bottom_bar);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        tvPage = (TextView) findViewById(R.id.tv_page);
        btnBack = (TextView) findViewById(R.id.btn_back);
        btnGoto = (TextView) findViewById(R.id.btn_goto);
        btnTheme = (TextView) findViewById(R.id.btn_theme);
        tvTitle.setText(book.title);

        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnGoto.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showGoToDialog();
            }
        });
        btnTheme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int next = ReaderTheme.next(theme.id);
                Prefs.setTheme(PdfReaderActivity.this, next);
                theme = ReaderTheme.get(next);
                applyTheme();
                Toast.makeText(PdfReaderActivity.this, ReaderTheme.nameRes(next),
                        Toast.LENGTH_SHORT).show();
            }
        });

        // Un toque simple muestra/oculta las barras (el doble toque lo usa el zoom).
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (barsVisible && (Utils.hit(topBar, e) || Utils.hit(bottomBar, e))) {
                    return false;
                }
                setBars(!barsVisible);
                return true;
            }
        });

        applyTheme();
        loadPdf();
    }

    private void loadPdf() {
        pdf.fromFile(LibraryStore.get(this).fileOf(book))
                .defaultPage(Prefs.page(this, book.id))
                .enableSwipe(true)
                .swipeHorizontal(false)
                .enableDoubletap(true)
                .enableAnnotationRendering(false)
                .enableAntialiasing(true)
                .scrollHandle(new DefaultScrollHandle(this))
                .onLoad(new OnLoadCompleteListener() {
                    @Override
                    public void loadComplete(int nbPages) {
                        pageCount = nbPages;
                        updatePageLabel();
                    }
                })
                .onPageChange(new OnPageChangeListener() {
                    @Override
                    public void onPageChanged(int page, int count) {
                        currentPage = page;
                        pageCount = count;
                        updatePageLabel();
                    }
                })
                .onError(new OnErrorListener() {
                    @Override
                    public void onError(Throwable t) {
                        Toast.makeText(PdfReaderActivity.this, R.string.open_failed,
                                Toast.LENGTH_LONG).show();
                        finish();
                    }
                })
                .load();
    }

    // ------------------------------------------------------------------ UI

    private void setBars(boolean show) {
        barsVisible = show;
        Utils.fade(topBar, show);
        Utils.fade(bottomBar, show);
    }

    private void updatePageLabel() {
        tvPage.setText(getString(R.string.page_of, currentPage + 1, Math.max(pageCount, 1)));
    }

    private void applyTheme() {
        int bar = theme.barOverlay();
        topBar.setBackgroundColor(bar);
        bottomBar.setBackgroundColor(bar);
        tvTitle.setTextColor(theme.barText);
        btnBack.setTextColor(theme.barText);
        tvPage.setTextColor(theme.muted);
        btnGoto.setTextColor(theme.accent);
        btnTheme.setTextColor(theme.accent);
        root.setBackgroundColor(theme.bg);

        // El filtro se aplica a toda la vista PDF (paginas y fondo), asi que el color de fondo
        // se elige "antes del filtro" para que el resultado final sea el deseado.
        Paint filter = null;
        int gap;
        if (theme.id == ReaderTheme.DARK) {
            filter = new Paint();
            filter.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                    -1, 0, 0, 0, 255,
                    0, -1, 0, 0, 255,
                    0, 0, -1, 0, 255,
                    0, 0, 0, 1, 0})));
            gap = 0xFF000000 | (~theme.bg & 0x00FFFFFF);
        } else if (theme.id == ReaderTheme.SEPIA) {
            filter = new Paint();
            filter.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                    0.95f, 0, 0, 0, 0,
                    0, 0.90f, 0, 0, 0,
                    0, 0, 0.74f, 0, 0,
                    0, 0, 0, 1, 0})));
            gap = 0xFFD9D0BF;
        } else {
            gap = 0xFFE0E0E0;
        }
        pdf.setBackgroundColor(gap);
        pdf.setLayerType(filter == null ? View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE, filter);
    }

    private void showGoToDialog() {
        if (pageCount <= 0) {
            return;
        }
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(getString(R.string.page_hint, pageCount));
        new AlertDialog.Builder(this)
                .setTitle(R.string.goto_page)
                .setView(input)
                .setPositiveButton(R.string.go, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            int p = Integer.parseInt(input.getText().toString().trim());
                            if (p >= 1 && p <= pageCount) {
                                pdf.jumpTo(p - 1);
                            }
                        } catch (NumberFormatException ignored) {
                            // entrada vacia o invalida
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (gestures != null) {
            gestures.onTouchEvent(ev);
        }
        return super.dispatchTouchEvent(ev);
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
        if (book != null && pageCount > 0) {
            Prefs.savePage(this, book.id, currentPage);
            Prefs.saveProgress(this, book.id, (currentPage + 1) * 100 / pageCount);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pdf != null) {
            pdf.recycle();   // libera bitmaps y el documento nativo
        }
    }
}
