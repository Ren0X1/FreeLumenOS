package com.ren0x.freelumenos;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Base de las herramientas de FreeLumenOS (Archivos, Liberar memoria, Subir APK): mismo fondo,
 * cabecera y tipografía que el inicio, filas con el foco blanco y un menú flotante de opciones.
 * Aquí el foco es el de Android (listas largas que se desplazan solas con el mando).
 */
abstract class ToolActivity extends Activity {
    FrameLayout root;
    LinearLayout body;
    TextView title, subtitle;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.px(56), Ui.px(40), Ui.px(56), Ui.px(28));
        title = Ui.text(this, "", 34, 500, Ui.TEXT);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        subtitle = Ui.text(this, "", 16, 400, Ui.SUB);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = Ui.px(8);
        col.addView(subtitle, sl);
        body = new LinearLayout(this);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, 0, 1f);
        bl.topMargin = Ui.px(24);
        col.addView(body, bl);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    // ------------------------------------------------------------------ filas

    /** Fondo de fila: blanco con el foco (o seleccionada en una lista), gris si no. */
    static Drawable rowBg(float radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, Ui.round(Ui.TEXT, radius));
        s.addState(new int[]{android.R.attr.state_selected}, Ui.round(Ui.TEXT, radius));
        s.addState(new int[]{}, Ui.round(Ui.S1, radius));
        return s;
    }

    static ColorStateList colors(int normal, int focused) {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_selected}, {}},
                new int[]{focused, focused, normal});
    }

    /** Fila: icono, título y subtítulo a la izquierda, un valor a la derecha. */
    static class Row extends LinearLayout {
        final ImageView icon;
        final TextView title, sub, value;

        Row(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Ui.px(18), 0, Ui.px(20), 0);
            setBackground(rowBg(14));
            icon = Ui.icon(c, R.drawable.ic_file, 26, Ui.AMBER);
            icon.setImageTintList(colors(Ui.AMBER, Ui.INK));
            icon.setDuplicateParentStateEnabled(true);
            addView(icon);
            LinearLayout texts = new LinearLayout(c);
            texts.setOrientation(VERTICAL);
            texts.setDuplicateParentStateEnabled(true);
            LayoutParams tl = new LayoutParams(0, -2, 1f);
            tl.leftMargin = Ui.px(16);
            addView(texts, tl);
            title = Ui.text(c, "", 18, 400, Ui.TEXT);
            title.setTextColor(colors(Ui.TEXT, Ui.INK));
            title.setDuplicateParentStateEnabled(true);
            texts.addView(title);
            sub = Ui.text(c, "", 14, 400, Ui.SUB);
            sub.setTextColor(colors(Ui.SUB, Ui.INK_SUB));
            sub.setDuplicateParentStateEnabled(true);
            sub.setPadding(0, Ui.px(4), 0, 0);
            texts.addView(sub);
            value = Ui.text(c, "", 15, 400, Ui.SUB);
            value.setTextColor(colors(Ui.SUB, Ui.INK_SUB));
            value.setDuplicateParentStateEnabled(true);
            LayoutParams vl = new LayoutParams(-2, -2);
            vl.leftMargin = Ui.px(16);
            addView(value, vl);
        }

        Row set(int iconRes, CharSequence t, CharSequence s, CharSequence v) {
            icon.setImageResource(iconRes);
            title.setText(t);
            sub.setText(s);
            sub.setVisibility(s == null || s.length() == 0 ? GONE : VISIBLE);
            value.setText(v == null ? "" : v);
            return this;
        }
    }

    /** Botón grande con icono, título y subtítulo (como los del menú de apagado). */
    View button(int icon, String t, String s, Runnable action) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(Ui.px(18), Ui.px(18), Ui.px(18), Ui.px(16));
        b.setBackground(rowBg(16));
        b.setFocusable(true);
        b.setClickable(true);
        ImageView ic = Ui.icon(this, icon, 24, Ui.AMBER);
        ic.setImageTintList(colors(Ui.AMBER, Ui.INK));
        ic.setDuplicateParentStateEnabled(true);
        b.addView(ic);
        b.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView tt = Ui.text(this, t, 18, 500, Ui.TEXT);
        tt.setTextColor(colors(Ui.TEXT, Ui.INK));
        tt.setDuplicateParentStateEnabled(true);
        b.addView(tt);
        if (s != null) {
            TextView st = Ui.text(this, s, 14, 400, Ui.SUB);
            st.setTextColor(colors(Ui.SUB, Ui.INK_SUB));
            st.setDuplicateParentStateEnabled(true);
            st.setPadding(0, Ui.px(5), 0, 0);
            b.addView(st);
        }
        b.setOnClickListener(v -> action.run());
        return b;
    }

    // ------------------------------------------------------------------ menú flotante

    static final class Option {
        final int icon;
        final String title, sub;
        final Runnable run;

        Option(int icon, String title, String sub, Runnable run) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
            this.run = run;
        }
    }

    private FrameLayout sheet;
    private View focusBefore;
    private boolean busyNow;   // aviso de progreso: Atrás no lo cierra

    boolean sheetOpen() {
        return sheet != null;
    }

    /** Menú con una fila de opciones; el foco empieza en la opción focusIndex. Atrás lo cierra. */
    void sheet(String heading, String message, int focusIndex, Option... options) {
        closeSheet();
        busyNow = false;
        focusBefore = getCurrentFocus();
        body.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        sheet = new FrameLayout(this);
        sheet.setBackgroundColor(0xCC000000);
        sheet.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(Ui.S1, 24));
        card.setPadding(Ui.px(36), Ui.px(32), Ui.px(36), Ui.px(36));
        TextView h = Ui.text(this, heading, 26, 500, Ui.TEXT);
        h.setMaxWidth(Ui.px(900));
        card.addView(h);
        if (message != null) {
            TextView m = Ui.text(this, message, 16, 400, Ui.SUB);
            m.setSingleLine(false);
            m.setMaxWidth(Ui.px(900));
            m.setPadding(0, Ui.px(10), 0, 0);
            card.addView(m);
        }
        LinearLayout r = new LinearLayout(this);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.topMargin = Ui.px(24);
        card.addView(r, rl);
        View first = null;
        for (int i = 0; i < options.length; i++) {
            Option o = options[i];
            View b = button(o.icon, o.title, o.sub, () -> { closeSheet(); o.run.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(options.length > 5 ? 165 : options.length > 3 ? 190 : 220), Ui.px(132));
            if (i > 0) lp.leftMargin = Ui.px(16);
            r.addView(b, lp);
            if (i == focusIndex || first == null) first = b;
        }
        sheet.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(sheet, new FrameLayout.LayoutParams(-1, -1));
        if (first != null) first.requestFocus();
    }

    /** Aviso sin opciones (progreso de una copia, una instalación…). */
    void busy(String heading, String message) {
        sheet(heading, message, 0);
        busyNow = true;
    }

    void closeSheet() {
        if (sheet == null) return;
        root.removeView(sheet);
        sheet = null;
        body.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (focusBefore != null && focusBefore.isAttachedToWindow()) focusBefore.requestFocus();
        focusBefore = null;
    }

    /** Cambia el texto del aviso abierto con busy() sin volver a crearlo. */
    void updateBusy(String message) {
        if (sheet == null) return;
        LinearLayout card = (LinearLayout) sheet.getChildAt(0);
        if (card.getChildCount() > 1 && card.getChildAt(1) instanceof TextView) ((TextView) card.getChildAt(1)).setText(message);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (sheet != null && e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled() && !busyNow) closeSheet();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** "1,2 GB", "340 MB", "12 KB". */
    static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double v = bytes;
        String[] u = {"KB", "MB", "GB", "TB"};
        int i = -1;
        do { v /= 1024; i++; } while (v >= 1024 && i < u.length - 1);
        return (v >= 100 ? String.format(java.util.Locale.getDefault(), "%.0f", v)
                : String.format(java.util.Locale.getDefault(), "%.1f", v)) + " " + u[i];
    }
}
