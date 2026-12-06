package com.lectorlite.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Adaptador de la cuadricula: ViewHolder + carga asincrona de portadas con comprobacion de id. */
public class BookAdapter extends BaseAdapter {

    private static class Holder {
        String id;
        ImageView cover;
        TextView badge;
        TextView title;
        TextView author;
        ProgressBar progress;
    }

    private final LayoutInflater inflater;
    private final CoverCache covers;
    private List<Book> books = new ArrayList<Book>();
    private ReaderTheme theme = ReaderTheme.get(ReaderTheme.LIGHT);

    public BookAdapter(Context ctx) {
        inflater = LayoutInflater.from(ctx);
        covers = CoverCache.get(ctx);
    }

    public void setBooks(List<Book> list) {
        books = list;
        notifyDataSetChanged();
    }

    public void setTheme(ReaderTheme t) {
        theme = t;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return books.size();
    }

    @Override
    public Book getItem(int position) {
        return books.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final Holder h;
        View v = convertView;
        if (v == null) {
            v = inflater.inflate(R.layout.item_book, parent, false);
            h = new Holder();
            h.cover = (ImageView) v.findViewById(R.id.cover);
            h.badge = (TextView) v.findViewById(R.id.badge);
            h.title = (TextView) v.findViewById(R.id.title);
            h.author = (TextView) v.findViewById(R.id.author);
            h.progress = (ProgressBar) v.findViewById(R.id.progress);
            v.setTag(h);
        } else {
            h = (Holder) v.getTag();
        }

        Book b = books.get(position);
        h.id = b.id;
        h.title.setText(b.title);
        h.title.setTextColor(theme.fg);
        h.author.setText(b.author != null && b.author.length() > 0 ? b.author : "");
        h.author.setTextColor(theme.muted);
        h.badge.setText(b.isPdf() ? "PDF" : "EPUB");
        h.progress.setProgress(b.progress);
        h.progress.setVisibility(b.progress > 0 ? View.VISIBLE : View.INVISIBLE);

        Bitmap bmp = covers.peek(b.id);
        if (bmp != null) {
            h.cover.setImageBitmap(bmp);
        } else {
            h.cover.setImageDrawable(new ColorDrawable(theme.track));
            covers.load(b, new CoverCache.Callback() {
                @Override
                public void onLoaded(String id, Bitmap bitmap) {
                    // la vista pudo reciclarse para otro libro mientras cargaba
                    if (id.equals(h.id)) {
                        h.cover.setImageBitmap(bitmap);
                    }
                }
            });
        }
        return v;
    }
}
