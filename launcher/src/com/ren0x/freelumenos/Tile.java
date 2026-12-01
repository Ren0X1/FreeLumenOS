package com.ren0x.freelumenos;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * Cualquier cosa que se puede seleccionar con el mando. No usamos el foco de Android:
 * HomeActivity decide a dónde se mueve y llama a setFocused(), así el mando es predecible.
 * El foco siempre se ve igual: fondo blanco y texto oscuro, o (en los banners) el banner
 * crece y lleva un aro blanco.
 */
class Tile extends FrameLayout {
    Runnable action;
    /** Mantener OK pulsado (o la tecla Menú, o clic largo): opciones de esa cosa. */
    Runnable longAction;
    /** Izquierda/derecha cambian el valor (selectores y deslizadores); null = izquierda sale al menú. */
    java.util.function.IntConsumer adjust;
    /** Título y explicación para el panel lateral de la página Proyector. */
    String helpTitle, help;

    Drawable bgNormal, bgFocused, bgCurrent;
    final List<TextView> titles = new ArrayList<>();
    final List<TextView> subs = new ArrayList<>();
    final List<ImageView> icons = new ArrayList<>();
    int iconNormal = Ui.TEXT, iconFocused = Ui.INK;
    int titleNormal = Ui.TEXT, subNormal = Ui.SUB;
    float focusScale = 1f;
    View ring;          // aro blanco de los banners
    View focusLabel;    // nombre que aparece bajo el banner con foco
    View currentBar;    // raya ámbar del menú lateral

    private boolean focused, current;

    Tile(Context c) {
        super(c);
        setClipChildren(false);
    }

    void setCurrent(boolean on) {
        current = on;
        apply();
    }

    void setFocused(boolean on) {
        focused = on;
        apply();
    }

    boolean isFocusedTile() {
        return focused;
    }

    void apply() {
        Drawable bg = focused && bgFocused != null ? bgFocused : current && bgCurrent != null ? bgCurrent : bgNormal;
        setBackground(bg);
        boolean dark = focused && bgFocused != null;
        for (TextView t : titles) t.setTextColor(dark ? Ui.INK : (current || focused ? Ui.TEXT : titleNormal));
        for (TextView t : subs) t.setTextColor(dark ? Ui.INK_SUB : subNormal);
        for (ImageView i : icons) i.setImageTintList(ColorStateList.valueOf(dark ? iconFocused : (current ? Ui.TEXT : iconNormal)));
        if (ring != null) ring.setVisibility(focused ? VISIBLE : INVISIBLE);
        if (focusLabel != null) focusLabel.setVisibility(focused ? VISIBLE : INVISIBLE);
        if (currentBar != null) currentBar.setVisibility(current && !focused ? VISIBLE : INVISIBLE);
        float s = focused ? focusScale : 1f;
        if (getScaleX() != s) animate().scaleX(s).scaleY(s).setDuration(140).start();
        setTranslationZ(focused ? Ui.px(8) : 0);
    }
}
