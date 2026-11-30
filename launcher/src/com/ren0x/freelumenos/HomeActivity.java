package com.ren0x.freelumenos;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.os.Environment;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pantalla de inicio de FreeLumenOS: menú lateral (Inicio, Apps, Entradas, Proyector, Ajustes)
 * y una zona de contenido. Diseño: design/propuesta-b.html.
 *
 * Mando: arriba/abajo mueven exactamente una fila, izquierda en la primera columna vuelve al
 * menú, cada fila recuerda la última columna. Nada se sale de la pantalla ni da saltos.
 */
public class HomeActivity extends Activity {
    private static final int P_HOME = 0, P_APPS = 1, P_INPUTS = 2;
    private static final int APP_COLUMNS = 6;

    private FrameLayout content;
    private final Tile[] rail = new Tile[5];
    private final Page[] pages = new Page[3];
    private int page = P_HOME;
    private boolean inRail;
    private int railIndex;
    private Tile focused;

    // vistas que se refrescan
    private TextView greeting, wifiText, usbSub, keystoneSub, focusSub, zoomSub;

    /** Una página es una lista de filas de Tiles; cada fila recuerda su última columna. */
    private static class Page {
        View root;
        ScrollView scroll;
        final List<List<Tile>> rows = new ArrayList<>();
        int row, col;
        int[] memo = new int[0];
        int startRow;

        void reset() {
            memo = new int[rows.size()];
            row = Math.min(startRow, rows.size() - 1);
            col = 0;
        }
    }

    private static class App {
        String pkg, label;
        Intent launch;
        Drawable banner, icon;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setClipChildren(false);
        root.addView(buildRail(), new FrameLayout.LayoutParams(Ui.px(236), ViewGroup.LayoutParams.MATCH_PARENT));
        View line = new View(this);
        line.setBackgroundColor(Ui.STROKE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(1, Ui.px(1)), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = Ui.px(236);
        root.addView(line, lp);
        content = new FrameLayout(this);
        content.setClipChildren(false);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        cp.leftMargin = Ui.px(276);
        cp.rightMargin = Ui.px(48);
        cp.topMargin = Ui.px(38);
        cp.bottomMargin = Ui.px(24);
        root.addView(content, cp);
        setContentView(root);
        buildPages();
        showPage(P_HOME);
        focusContent();
        registerReceivers();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        Updater.maybeCheck(this, false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Botón Home estando ya en el inicio: vuelve a la primera app de Inicio
        if (Intent.ACTION_MAIN.equals(intent.getAction())) {
            pages[P_HOME].reset();
            pages[P_HOME].row = 1;
            showPage(P_HOME);
            focusContent();
        }
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(receiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // El inicio nunca se cierra: Atrás lleva al menú, y desde el menú a Inicio
        if (!inRail) focusRail(page);
        else if (page != P_HOME) { showPage(P_HOME); focusRail(P_HOME); }
    }

    // =====================================================================  menú lateral

    private View buildRail() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundColor(Ui.RAIL);
        r.setPadding(Ui.px(22), Ui.px(40), Ui.px(22), Ui.px(36));
        r.setClipChildren(false);
        r.setClipToPadding(false);

        LinearLayout logo = new LinearLayout(this);
        logo.setGravity(Gravity.CENTER_VERTICAL);
        logo.setPadding(Ui.px(10), 0, 0, 0);
        logo.addView(Ui.icon(this, R.drawable.ic_logo, 26, Ui.AMBER));
        TextView free = Ui.text(this, "Free", 22, 600, Ui.TEXT);
        free.setPadding(Ui.px(10), 0, 0, 0);
        logo.addView(free);
        logo.addView(Ui.text(this, "Lumen", 22, 300, Ui.SUB));
        r.addView(logo);

        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        TextView by = Ui.text(this, getString(R.string.byline, ver), 13, 400, Ui.DIM);
        by.setLetterSpacing(0.02f);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.leftMargin = Ui.px(46);
        bp.topMargin = Ui.px(6);
        r.addView(by, bp);

        int[] icons = {R.drawable.ic_home, R.drawable.ic_apps, R.drawable.ic_inputs, R.drawable.ic_projector, R.drawable.ic_settings};
        int[] labels = {R.string.nav_home, R.string.nav_apps, R.string.nav_inputs, R.string.nav_projector, R.string.nav_settings};
        for (int i = 0; i < rail.length; i++) {
            Tile t = new Tile(this);
            t.bgNormal = null;
            t.bgCurrent = Ui.round(0x0FFFFFFF, 14);
            t.bgFocused = Ui.round(Ui.TEXT, 14);
            t.iconNormal = Ui.SUB;
            t.titleNormal = Ui.SUB;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.px(14), 0, Ui.px(14), 0);
            ImageView ic = Ui.icon(this, icons[i], 22, Ui.SUB);
            row.addView(ic);
            TextView tx = Ui.text(this, getString(labels[i]), 18, 400, Ui.SUB);
            tx.setPadding(Ui.px(14), 0, 0, 0);
            row.addView(tx);
            t.addView(row, new FrameLayout.LayoutParams(-1, -1));
            View bar = new View(this);
            bar.setBackground(Ui.round(Ui.AMBER, 2));
            FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(Ui.px(3), Ui.px(24), Gravity.CENTER_VERTICAL);
            barLp.leftMargin = -Ui.px(22);
            t.addView(bar, barLp);
            t.currentBar = bar;
            t.icons.add(ic);
            t.titles.add(tx);
            final int idx = i;
            t.action = () -> onRail(idx);
            t.apply();
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.px(50));
            lp.topMargin = Ui.px(i == 0 ? 34 : 4);
            r.addView(t, lp);
            rail[i] = t;
        }

        View spacer = new View(this);
        r.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextClock time = new TextClock(this);
        time.setFormat24Hour("HH:mm");
        time.setFormat12Hour("HH:mm");
        styleClock(time, 40, 200, Ui.TEXT);
        time.setLetterSpacing(-0.02f);
        r.addView(time, padLeft(12, 0));
        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE, d MMM");
        date.setFormat12Hour("EEEE, d MMM");
        styleClock(date, 15, 400, Ui.SUB);
        r.addView(date, padLeft(12, 6));
        return r;
    }

    private void styleClock(TextClock t, float size, int weight, int color) {
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.px(size));
        t.setTypeface(Ui.font(weight));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
    }

    private LinearLayout.LayoutParams padLeft(float left, float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.px(left);
        lp.topMargin = Ui.px(top);
        return lp;
    }

    private void onRail(int i) {
        switch (i) {
            case 3: Stock.projector(this); break;
            case 4: Stock.settings(this); break;
            default: showPage(i); focusContent();
        }
    }

    // =====================================================================  páginas

    private void buildPages() {
        content.removeAllViews();
        List<App> apps = loadApps();
        pages[P_HOME] = buildHome(apps);
        pages[P_APPS] = buildApps(apps);
        pages[P_INPUTS] = buildInputs();
        for (Page p : pages) {
            p.reset();
            p.root.setVisibility(View.GONE);
            content.addView(p.root, new FrameLayout.LayoutParams(-1, -1));
        }
        refreshStatus();
    }

    private void showPage(int p) {
        page = p;
        for (int i = 0; i < pages.length; i++) pages[i].root.setVisibility(i == p ? View.VISIBLE : View.GONE);
        for (int i = 0; i < rail.length; i++) rail[i].setCurrent(i == p);
    }

    private TextView label(String s, float top) {
        TextView t = Ui.text(this, s.toUpperCase(Locale.getDefault()), 14, 500, Ui.DIM);
        t.setLetterSpacing(0.14f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.px(top);
        lp.bottomMargin = Ui.px(12);
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setClipChildren(false);
        r.setClipToPadding(false);
        return r;
    }

    private void addCell(LinearLayout row, View v, float height, float gap, boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height < 0 ? -2 : Ui.px(height), 1f);
        if (!first) lp.leftMargin = Ui.px(gap);
        row.addView(v, lp);
    }

    // ------------------------------------------------------------------ Inicio

    private Page buildHome(List<App> apps) {
        Page p = new Page();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setClipToPadding(false);

        // cabecera: saludo + Wi-Fi, Bluetooth, apagar
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        greeting = Ui.text(this, "", 28, 500, Ui.TEXT);
        top.addView(greeting, new LinearLayout.LayoutParams(0, -2, 1f));
        List<Tile> chips = new ArrayList<>();
        Tile wifi = chip(R.drawable.ic_wifi, "");
        wifiText = wifi.titles.get(0);
        wifi.action = () -> Stock.wifi(this);
        Tile bt = chip(R.drawable.ic_bluetooth, null);
        bt.action = () -> Stock.bluetooth(this);
        Tile power = chip(R.drawable.ic_power, null);
        power.action = () -> Stock.power(this);
        for (Tile t : new Tile[]{wifi, bt, power}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(t.titles.isEmpty() ? Ui.px(44) : -2, Ui.px(44));
            lp.leftMargin = Ui.px(10);
            top.addView(t, lp);
            chips.add(t);
        }
        col.addView(top, new LinearLayout.LayoutParams(-1, Ui.px(48)));
        p.rows.add(chips);

        // tus apps
        col.addView(label(getString(R.string.your_apps), 24));
        LinearLayout dockRow = row();
        List<Tile> dock = new ArrayList<>();
        List<App> dockApps = dockApps(apps);
        for (int i = 0; i < dockApps.size(); i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setClipChildren(false);
            Tile t = appTile(dockApps.get(i), 16);
            cell.addView(t, new LinearLayout.LayoutParams(-1, Ui.px(108)));
            TextView name = Ui.text(this, dockApps.get(i).label, 17, 500, Ui.TEXT);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
            nl.topMargin = Ui.px(14);
            cell.addView(name, nl);
            t.focusLabel = name;
            t.apply();
            addCell(dockRow, cell, -1, 20, i == 0);
            dock.add(t);
        }
        // huecos vacíos para que los banners no se estiren si hay pocas apps
        for (int i = dockApps.size(); i < getResources().getInteger(R.integer.dock_size); i++) addCell(dockRow, new View(this), 108, 20, i == 0);
        col.addView(dockRow, new LinearLayout.LayoutParams(-1, -2));
        if (!dock.isEmpty()) p.rows.add(dock);

        // entradas
        col.addView(label(getString(R.string.inputs), 10));
        LinearLayout inRow = row();
        List<Tile> ins = new ArrayList<>();
        Tile hdmi = source(R.drawable.ic_hdmi, getString(R.string.hdmi), getString(R.string.hdmi_sub), 84);
        hdmi.action = () -> Stock.hdmi(this);
        Tile usb = source(R.drawable.ic_usb, getString(R.string.usb), "", 84);
        usbSub = usb.subs.get(0);
        usb.action = () -> Stock.usb(this);
        Tile cast = source(R.drawable.ic_cast, getString(R.string.cast), getString(R.string.cast_sub), 84);
        cast.action = () -> Stock.cast(this);
        Tile[] srcs = {hdmi, usb, cast};
        for (int i = 0; i < srcs.length; i++) { addCell(inRow, srcs[i], 84, 20, i == 0); ins.add(srcs[i]); }
        col.addView(inRow, new LinearLayout.LayoutParams(-1, -2));
        p.rows.add(ins);

        // proyector
        col.addView(label(getString(R.string.projector), 26));
        LinearLayout qRow = row();
        List<Tile> qs = new ArrayList<>();
        Tile ks = quick(R.drawable.ic_keystone, getString(R.string.keystone));
        keystoneSub = ks.subs.get(0);
        ks.action = () -> Stock.projector(this);
        Tile fo = quick(R.drawable.ic_focus, getString(R.string.focus));
        focusSub = fo.subs.get(0);
        fo.action = () -> Stock.projector(this);
        Tile zo = quick(R.drawable.ic_zoom, getString(R.string.zoom));
        zoomSub = zo.subs.get(0);
        zo.action = () -> Stock.projector(this);
        Tile pi = quick(R.drawable.ic_picture, getString(R.string.picture));
        pi.subs.get(0).setText(R.string.adjust);
        pi.action = () -> Stock.picture(this);
        Tile en = quick(R.drawable.ic_energy, getString(R.string.power_mode));
        en.subs.get(0).setText(R.string.adjust);
        en.action = () -> Stock.other(this);
        Tile[] qa = {ks, fo, zo, pi, en};
        for (int i = 0; i < qa.length; i++) { addCell(qRow, qa[i], 118, 20, i == 0); qs.add(qa[i]); }
        col.addView(qRow, new LinearLayout.LayoutParams(-1, -2));
        p.rows.add(qs);

        p.root = col;
        p.startRow = dock.isEmpty() ? 1 : 1;
        return p;
    }

    private Tile chip(int icon, String text) {
        Tile t = new Tile(this);
        t.bgNormal = Ui.card(Ui.S1, 99);
        t.bgFocused = Ui.round(Ui.TEXT, 99);
        t.iconNormal = 0xFFD5DAE1;
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER);
        in.setPadding(Ui.px(text == null ? 0 : 16), 0, Ui.px(text == null ? 0 : 18), 0);
        ImageView ic = Ui.icon(this, icon, 19, t.iconNormal);
        in.addView(ic);
        t.icons.add(ic);
        if (text != null) {
            TextView tx = Ui.text(this, text, 15, 400, 0xFFD5DAE1);
            tx.setPadding(Ui.px(8), 0, 0, 0);
            t.titleNormal = 0xFFD5DAE1;
            in.addView(tx);
            t.titles.add(tx);
        }
        t.addView(in, new FrameLayout.LayoutParams(-2, -1, Gravity.CENTER));
        t.apply();
        return t;
    }

    private Tile source(int icon, String title, String sub, float height) {
        Tile t = new Tile(this);
        t.bgNormal = Ui.card(Ui.S1, 16);
        t.bgFocused = Ui.round(Ui.TEXT, 16);
        t.iconNormal = 0xFFE7EBF0;
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.setPadding(Ui.px(20), 0, Ui.px(16), 0);
        FrameLayout box = new FrameLayout(this);
        box.setBackground(Ui.round(Ui.S2, 12));
        ImageView ic = Ui.icon(this, icon, 24, t.iconNormal);
        box.addView(ic, new FrameLayout.LayoutParams(Ui.px(24), Ui.px(24), Gravity.CENTER));
        in.addView(box, new LinearLayout.LayoutParams(Ui.px(48), Ui.px(48)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.px(16), 0, 0, 0);
        TextView tt = Ui.text(this, title, 19, 500, Ui.TEXT);
        TextView st = Ui.text(this, sub, 14, 400, Ui.SUB);
        st.setPadding(0, Ui.px(6), 0, 0);
        texts.addView(tt);
        texts.addView(st);
        in.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        t.addView(in, new FrameLayout.LayoutParams(-1, -1));
        t.icons.add(ic);
        t.titles.add(tt);
        t.subs.add(st);
        t.apply();
        return t;
    }

    private Tile quick(int icon, String title) {
        Tile t = new Tile(this);
        t.bgNormal = Ui.card(Ui.S1, 16);
        t.bgFocused = Ui.round(Ui.TEXT, 16);
        t.iconNormal = Ui.AMBER;
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(Ui.px(18), Ui.px(18), Ui.px(18), Ui.px(16));
        ImageView ic = Ui.icon(this, icon, 24, Ui.AMBER);
        in.addView(ic);
        in.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView tt = Ui.text(this, title, 18, 500, Ui.TEXT);
        TextView st = Ui.text(this, "", 14, 400, Ui.SUB);
        st.setPadding(0, Ui.px(5), 0, 0);
        in.addView(tt);
        in.addView(st);
        t.addView(in, new FrameLayout.LayoutParams(-1, -1));
        t.icons.add(ic);
        t.titles.add(tt);
        t.subs.add(st);
        t.apply();
        return t;
    }

    /** Banner de una app: el banner de Android TV si lo tiene, si no su icono sobre gris. */
    private Tile appTile(App a, float radius) {
        Tile t = new Tile(this);
        t.focusScale = 1.07f;
        FrameLayout clip = new FrameLayout(this);
        clip.setBackground(Ui.round(Ui.S2, radius));
        final int r = Ui.px(radius);
        clip.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
        });
        clip.setClipToOutline(true);
        ImageView img = new ImageView(this);
        if (a.banner != null) {
            img.setImageDrawable(a.banner);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            clip.addView(img, new FrameLayout.LayoutParams(-1, -1));
        } else {
            img.setImageDrawable(a.icon);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            clip.addView(img, new FrameLayout.LayoutParams(Ui.px(56), Ui.px(56), Gravity.CENTER));
        }
        t.addView(clip, new FrameLayout.LayoutParams(-1, -1));
        View ring = new View(this);
        ring.setBackground(Ui.ring(radius));
        t.addView(ring, new FrameLayout.LayoutParams(-1, -1));
        t.ring = ring;
        t.action = () -> Stock.start(this, a.launch, a.label);
        t.apply();
        return t;
    }

    // ------------------------------------------------------------------ Apps

    private Page buildApps(List<App> apps) {
        Page p = new Page();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(this, getString(R.string.apps_title), 34, 500, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView count = Ui.text(this, getString(R.string.apps_count, apps.size()), 15, 400, 0xFFD5DAE1);
        count.setBackground(Ui.card(Ui.S1, 99));
        count.setPadding(Ui.px(16), 0, Ui.px(16), 0);
        head.addView(count, new LinearLayout.LayoutParams(-2, Ui.px(40)));
        col.addView(head, new LinearLayout.LayoutParams(-1, Ui.px(48)));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        sv.setPadding(0, Ui.px(22), 0, Ui.px(40));
        sv.setFocusable(false);
        sv.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        LinearLayout line = null;
        List<Tile> rowTiles = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % APP_COLUMNS == 0) {
                line = row();
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
                if (i > 0) ll.topMargin = Ui.px(22);
                grid.addView(line, ll);
                rowTiles = new ArrayList<>();
                p.rows.add(rowTiles);
            }
            App a = apps.get(i);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setClipChildren(false);
            Tile t = appTile(a, 14);
            cell.addView(t, new LinearLayout.LayoutParams(-1, Ui.px(84)));
            TextView name = Ui.text(this, a.label, 15, 400, Ui.SUB);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
            nl.topMargin = Ui.px(12);
            cell.addView(name, nl);
            t.titles.add(name);
            t.titleNormal = Ui.SUB;
            t.apply();
            addCell(line, cell, -1, 20, i % APP_COLUMNS == 0);
            rowTiles.add(t);
        }
        if (line != null) for (int i = apps.size() % APP_COLUMNS; i > 0 && i < APP_COLUMNS; i++) addCell(line, new View(this), 84, 20, false);
        // El ScrollView recorta lo que sale de sus bordes: margen interior para que el banner
        // con foco (que crece un 7 %) no quede cortado en la primera y la última columna.
        int edge = Ui.px(10);
        grid.setPadding(edge, 0, edge, 0);
        grid.setClipToPadding(false);
        sv.addView(grid);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1f);
        sl.leftMargin = -edge;
        sl.rightMargin = -edge;
        col.addView(sv, sl);
        p.root = col;
        p.scroll = sv;
        return p;
    }

    // ------------------------------------------------------------------ Entradas

    private Page buildInputs() {
        Page p = new Page();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.addView(Ui.text(this, getString(R.string.inputs), 34, 500, Ui.TEXT), new LinearLayout.LayoutParams(-2, Ui.px(48)));
        TextView sub = Ui.text(this, getString(R.string.inputs_sub), 17, 400, Ui.SUB);
        col.addView(sub, padLeft(0, 4));
        LinearLayout r = row();
        Tile hdmi = source(R.drawable.ic_hdmi, getString(R.string.hdmi), getString(R.string.hdmi_sub), 96);
        hdmi.action = () -> Stock.hdmi(this);
        Tile usb = source(R.drawable.ic_usb, getString(R.string.usb), getString(R.string.usb_none), 96);
        usb.action = () -> Stock.usb(this);
        Tile cast = source(R.drawable.ic_cast, getString(R.string.cast), getString(R.string.cast_sub), 96);
        cast.action = () -> Stock.cast(this);
        List<Tile> tiles = new ArrayList<>();
        Tile[] all = {hdmi, usb, cast};
        for (int i = 0; i < all.length; i++) { addCell(r, all[i], 96, 20, i == 0); tiles.add(all[i]); }
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = Ui.px(28);
        col.addView(r, rl);
        p.rows.add(tiles);
        p.root = col;
        inputsUsbSub = usb.subs.get(0);
        return p;
    }

    private TextView inputsUsbSub;

    // =====================================================================  apps instaladas

    private List<App> loadApps() {
        PackageManager pm = getPackageManager();
        Set<String> hidden = new HashSet<>(Arrays.asList(getResources().getStringArray(R.array.hidden_packages)));
        Map<String, String> names = new java.util.HashMap<>();
        for (String s : getResources().getStringArray(R.array.label_overrides)) {
            int bar = s.indexOf('|');
            if (bar > 0) names.put(s.substring(0, bar), s.substring(bar + 1));
        }
        Map<String, App> byPkg = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                ActivityInfo ai = ri.activityInfo;
                if (hidden.contains(ai.packageName) || byPkg.containsKey(ai.packageName)) continue;
                App a = new App();
                a.pkg = ai.packageName;
                a.label = names.containsKey(a.pkg) ? names.get(a.pkg) : String.valueOf(ri.loadLabel(pm)).trim();
                a.launch = new Intent(Intent.ACTION_MAIN).addCategory(cat)
                        .setComponent(new ComponentName(ai.packageName, ai.name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                try { a.banner = ai.loadBanner(pm); } catch (Exception ignored) {}
                if (a.banner == null) try { a.banner = pm.getApplicationBanner(ai.packageName); } catch (Exception ignored) {}
                a.icon = ri.loadIcon(pm);
                byPkg.put(a.pkg, a);
            }
        }
        List<App> list = new ArrayList<>(byPkg.values());
        Collator col = Collator.getInstance(Locale.getDefault());
        list.sort((x, y) -> col.compare(x.label, y.label));
        return list;
    }

    private List<App> dockApps(List<App> apps) {
        List<App> out = new ArrayList<>();
        int max = getResources().getInteger(R.integer.dock_size);
        for (String pkg : getResources().getStringArray(R.array.dock_packages)) {
            for (App a : apps) if (a.pkg.equals(pkg) && out.size() < max) out.add(a);
        }
        return out;
    }

    // =====================================================================  estado

    private void refreshStatus() {
        if (greeting == null) return;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        greeting.setText(h >= 6 && h < 14 ? R.string.morning : h >= 14 && h < 21 ? R.string.afternoon : R.string.night);
        wifiText.setText(networkName());
        String usb = usbName();
        usbSub.setText(usb != null ? usb : getString(R.string.usb_none));
        if (inputsUsbSub != null) inputsUsbSub.setText(usbSub.getText());
        keystoneSub.setText(Stock.autoKeystone() ? R.string.automatic : R.string.manual);
        focusSub.setText(Stock.autoFocus() ? R.string.automatic : R.string.manual);
        zoomSub.setText(Stock.zoomed() ? getString(R.string.adjust) : getString(R.string.zoom_none));
    }

    private String networkName() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc == null) return getString(R.string.wifi_off);
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return getString(R.string.ethernet);
            WifiInfo wi = getSystemService(WifiManager.class).getConnectionInfo();
            String ssid = wi == null ? null : wi.getSSID();
            if (ssid == null || ssid.contains("unknown ssid")) return getString(R.string.wifi_generic);
            return ssid.replace("\"", "");
        } catch (Exception e) {
            return getString(R.string.wifi_generic);
        }
    }

    private String usbName() {
        try {
            for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes()) {
                if (v.isRemovable() && Environment.MEDIA_MOUNTED.equals(v.getState())) return v.getDescription(this);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            if (a.startsWith("android.intent.action.PACKAGE_")) {
                int keepPage = page;
                buildPages();
                showPage(keepPage);
                if (inRail) focusRail(railIndex); else focusContent();
            } else {
                refreshStatus();
            }
        }
    };

    private void registerReceivers() {
        IntentFilter pk = new IntentFilter();
        pk.addAction(Intent.ACTION_PACKAGE_ADDED);
        pk.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pk.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pk.addDataScheme("package");
        registerReceiver(receiver, pk);
        IntentFilter st = new IntentFilter();
        st.addAction(Intent.ACTION_TIME_TICK);
        st.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        st.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        registerReceiver(receiver, st);
        IntentFilter media = new IntentFilter();
        media.addAction(Intent.ACTION_MEDIA_MOUNTED);
        media.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        media.addAction(Intent.ACTION_MEDIA_REMOVED);
        media.addDataScheme("file");
        registerReceiver(receiver, media);
    }

    // =====================================================================  mando

    private void setFocus(Tile t) {
        if (focused != null) focused.setFocused(false);
        focused = t;
        if (t != null) t.setFocused(true);
    }

    private void focusRail(int i) {
        inRail = true;
        railIndex = Math.max(0, Math.min(rail.length - 1, i));
        setFocus(rail[railIndex]);
    }

    private void focusContent() {
        Page p = pages[page];
        if (p.rows.isEmpty()) { focusRail(page); return; }
        inRail = false;
        p.row = Math.max(0, Math.min(p.row, p.rows.size() - 1));
        List<Tile> r = p.rows.get(p.row);
        p.col = Math.max(0, Math.min(p.col, r.size() - 1));
        p.memo[p.row] = p.col;
        Tile t = r.get(p.col);
        setFocus(t);
        if (p.scroll != null) ensureVisible(p.scroll, t);
    }

    private void ensureVisible(ScrollView sv, View v) {
        View rowView = (View) v.getParent().getParent(); // tile -> celda -> fila
        int top = rowView.getTop(), bottom = rowView.getBottom() + Ui.px(30);
        int y = sv.getScrollY(), h = sv.getHeight() - sv.getPaddingTop() - sv.getPaddingBottom();
        if (top < y) sv.smoothScrollTo(0, top);
        else if (bottom > y + h) sv.smoothScrollTo(0, bottom - h);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean dpad = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT
                || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
        if (!dpad) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (e.getRepeatCount() == 0 && focused != null && focused.action != null) focused.action.run();
            return true;
        }
        if (inRail) moveRail(k); else moveContent(k);
        return true;
    }

    private void moveRail(int k) {
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            int n = railIndex + (k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
            if (n < 0 || n >= rail.length) return;
            if (n <= P_INPUTS) showPage(n);
            focusRail(n);
        } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && railIndex <= P_INPUTS) {
            focusContent();
        }
    }

    private void moveContent(int k) {
        Page p = pages[page];
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (p.col == 0) { focusRail(page); return; }
                p.col--;
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (p.col >= p.rows.get(p.row).size() - 1) return;
                p.col++;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                int n = p.row + (k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (n < 0 || n >= p.rows.size()) return;
                p.row = n;
                // en la rejilla de Apps la columna se conserva; en Inicio cada fila recuerda la suya
                p.col = p.scroll != null ? p.col : p.memo[n];
                break;
            default:
                return;
        }
        focusContent();
    }
}
