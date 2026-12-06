package com.lectorlite.app;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/** ImageView con proporcion fija 2:3 (portada de libro) sin ConstraintLayout ni librerias. */
public class AspectImageView extends ImageView {
    public AspectImageView(Context context) {
        super(context);
    }

    public AspectImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public AspectImageView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(width, Math.round(width * 1.5f));
    }
}
