package com.lectorlite.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentCallbacks2;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.GridView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Biblioteca: cuadricula de portadas, importacion de PDF/EPUB y cambio de tema. */
public class MainActivity extends Activity {
    private static final int REQ_PICK = 1001;

    private GridView grid;
    private BookAdapter adapter;
    private View root;
    private View topBar;
    private View emptyView;
    private TextView tvTitle;
    private TextView btnTheme;
    private TextView fab;
    private ProgressBar importing;

    private LibraryStore store;
    private ReaderTheme theme;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = LibraryStore.get(this);
        root = findViewById(R.id.root);
        topBar = findViewById(R.id.top_bar);
        emptyView = findViewById(R.id.empty);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        btnTheme = (TextView) findViewById(R.id.btn_theme);
        fab = (TextView) findViewById(R.id.fab);
        importing = (ProgressBar) findViewById(R.id.importing);
        grid = (GridView) findViewById(R.id.grid);

        adapter = new BookAdapter(this);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openBook(adapter.getItem(position));
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                confirmRemove(adapter.getItem(position));
                return true;
            }
        });

        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFiles();
            }
        });
        btnTheme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int next = ReaderTheme.next(theme.id);
                Prefs.setTheme(MainActivity.this, next);
                applyTheme();
                Toast.makeText(MainActivity.this, ReaderTheme.nameRes(next), Toast.LENGTH_SHORT).show();
            }
        });

        applyTheme();

        // "Abrir con..." desde otra app (solo en el primer arranque, no al rotar)
        if (savedInstanceState == null) {
            handleViewIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleViewIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        CoverCache.get(this).trim();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            CoverCache.get(this).trim();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdown();
    }

    // ------------------------------------------------------------------ UI

    private void applyTheme() {
        theme = ReaderTheme.get(Prefs.theme(this));
        root.setBackgroundColor(theme.bg);
        topBar.setBackgroundColor(theme.bar);
        tvTitle.setTextColor(theme.barText);
        btnTheme.setTextColor(theme.accent);
        ((TextView) emptyView).setTextColor(theme.muted);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(theme.accent);
        fab.setBackgroundDrawable(circle);
        Utils.statusBar(this, theme.bar, !theme.isDark());
        adapter.setTheme(theme);
    }

    private void refresh() {
        List<Book> list = store.snapshot();
        adapter.setBooks(list);
        emptyView.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openBook(Book b) {
        store.touch(b.id);
        Intent i = new Intent(this, b.isPdf() ? PdfReaderActivity.class : EpubReaderActivity.class);
        i.putExtra("book_id", b.id);
        startActivity(i);
    }

    private void confirmRemove(final Book b) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.remove_title)
                .setMessage(getString(R.string.remove_msg, b.title))
                .setPositiveButton(R.string.remove, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        store.remove(b);
                        refresh();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ importar

    private void pickFiles() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "application/epub+zip"});
        if (Build.VERSION.SDK_INT >= 18) {
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        try {
            startActivityForResult(Intent.createChooser(i, getString(R.string.add_books)), REQ_PICK);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_file_manager, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) {
            return;
        }
        List<Uri> uris = new ArrayList<Uri>();
        if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (Build.VERSION.SDK_INT >= 16) {
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) {
                    Uri u = clip.getItemAt(i).getUri();
                    if (u != null && !uris.contains(u)) {
                        uris.add(u);
                    }
                }
            }
        }
        importAll(uris, false);
    }

    private void handleViewIntent(Intent intent) {
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            List<Uri> one = new ArrayList<Uri>();
            one.add(intent.getData());
            importAll(one, true);
        }
    }

    /** Copia y analiza los archivos en un hilo de fondo; la UI solo muestra una ruedita. */
    private void importAll(final List<Uri> uris, final boolean openFirst) {
        if (uris.isEmpty()) {
            return;
        }
        importing.setVisibility(View.VISIBLE);
        io.execute(new Runnable() {
            @Override
            public void run() {
                final List<Book> done = new ArrayList<Book>();
                int failed = 0;
                for (Uri u : uris) {
                    Book b = BookImporter.importUri(getApplicationContext(), u);
                    if (b != null) {
                        done.add(b);
                    } else {
                        failed++;
                    }
                }
                final int failedCount = failed;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        importing.setVisibility(View.GONE);
                        refresh();
                        if (failedCount > 0) {
                            Toast.makeText(MainActivity.this,
                                    getString(R.string.import_failed, failedCount),
                                    Toast.LENGTH_LONG).show();
                        }
                        if (openFirst && !done.isEmpty()) {
                            openBook(done.get(0));
                        }
                    }
                });
            }
        });
    }
}
