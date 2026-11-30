package com.ren0x.freelumenos;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Medidas, colores y tipografía. Todo se diseña a 1280x720 (design/propuesta-b.html)
 * y se escala con px() al tamaño real de la pantalla.
 */
final class Ui {
    static final int BG = 0xFF07080A;
    static final int RAIL = 0xFF0E1013;
    static final int S1 = 0xFF15181C;
    static final int S2 = 0xFF1C2026;
    static final int STROKE = 0x12FFFFFF;
    static final int TEXT = 0xFFF3F5F8;
    static final int SUB = 0xFF9AA3AF;
    static final int DIM = 0xFF6B7380;
    static final int AMBER = 0xFFFFC65C;
    static final int GREEN = 0xFF5FD48A;
    static final int INK = 0xFF0B0C0E;      // texto sobre el foco blanco
    static final int INK_SUB = 0xFF3C424B;

    private static float scale = 1f;
    private static Typeface[] faces = new Typeface[10];
    private static Context app;

    static void init(Context c) {
        app = c.getApplicationContext();
        int w = Math.max(c.getResources().getDisplayMetrics().widthPixels, c.getResources().getDisplayMetrics().heightPixels);
        scale = w / 1280f;
    }

    static int px(float designPx) {
        return Math.round(designPx * scale);
    }

    /** Outfit es una fuente variable: un Typeface por peso (200..700). */
    static Typeface font(int weight) {
        int i = Math.max(1, Math.min(9, weight / 100));
        if (faces[i] == null) {
            try {
                faces[i] = new Typeface.Builder(app.getAssets(), "fonts/Outfit.ttf")
                        .setFontVariationSettings("'wght' " + (i * 100)).build();
            } catch (Exception e) {
                faces[i] = Typeface.DEFAULT;
            }
        }
        return faces[i];
    }

    static TextView text(Context c, String s, float sizePx, int weight, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(sizePx));
        t.setTypeface(font(weight));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    static ImageView icon(Context c, int res, float sizePx, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(px(sizePx), px(sizePx)));
        return v;
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radiusPx));
        return g;
    }

    static GradientDrawable card(int color, float radiusPx) {
        GradientDrawable g = round(color, radiusPx);
        g.setStroke(Math.max(1, px(1)), STROKE);
        return g;
    }

    /** Aro blanco del foco sobre los banners de apps. */
    static GradientDrawable ring(float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setCornerRadius(px(radiusPx));
        g.setStroke(px(3), Color.WHITE);
        return g;
    }

    static void hide(View v) {
        v.setVisibility(View.INVISIBLE);
    }

    private Ui() {}
}
