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
    private static final int P_HOME = 0, P_APPS = 1, P_INPUTS = 2, P_PROJ = 3;
    private static final int APP_COLUMNS = 6;
    // filas de la página Proyector (para saltar a ellas desde los accesos de Inicio)
    private static final int R_MOUNT = 0, R_AUTO = 1, R_ZOOM = 5, R_PICTURE = 6;

    private FrameLayout root, content;
    private final Tile[] rail = new Tile[5];
    private final Page[] pages = new Page[4];
    private KeystoneEditor editor;
    private TextView helpTitle, helpText;
    private int page = P_HOME;
    private boolean inRail;
    private int railIndex;
    private Tile focused;

    // vistas que se refrescan
    private TextView greeting, wifiText, usbSub, keystoneSub, cornersSub, zoomSub, mountSub, pictureSub;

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
        root = new FrameLayout(this);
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
    protected void onPause() {
        super.onPause();
        if (editor != null) closeEditor();   // nunca dejar el editor de esquinas abierto sin guardar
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
        if (i == 4) { Stock.settings(this); return; }
        showPage(i);
        focusContent();
    }

    private void goToProjector(int row) {
        Page p = pages[P_PROJ];
        p.row = row;
        p.col = 0;
        showPage(P_PROJ);
        focusContent();
    }

    // =====================================================================  páginas

    private void buildPages() {
        content.removeAllViews();
        List<App> apps = loadApps();
        pages[P_HOME] = buildHome(apps);
        pages[P_APPS] = buildApps(apps);
        pages[P_INPUTS] = buildInputs();
        pages[P_PROJ] = buildProjector();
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
        if (p == P_PROJ) refreshProjector();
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
        // Solo lo que este modelo tiene (autoFocus, powerMode... están a false en /oem/shortcuts.config)
        Tile ks = quick(R.drawable.ic_keystone, getString(R.string.keystone));
        keystoneSub = ks.subs.get(0);
        ks.action = () -> goToProjector(R_AUTO);
        Tile co = quick(R.drawable.ic_focus, getString(R.string.corners));
        cornersSub = co.subs.get(0);
        co.action = this::openEditor;
        Tile zo = quick(R.drawable.ic_zoom, getString(R.string.zoom));
        zoomSub = zo.subs.get(0);
        zo.action = () -> goToProjector(R_ZOOM);
        Tile mo = quick(R.drawable.ic_projector, getString(R.string.mount));
        mountSub = mo.subs.get(0);
        mo.action = () -> goToProjector(R_MOUNT);
        Tile pi = quick(R.drawable.ic_picture, getString(R.string.picture));
        pictureSub = pi.subs.get(0);
        pi.action = () -> goToProjector(R_PICTURE);
        Tile[] qa = {ks, co, zo, mo, pi};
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

    // ------------------------------------------------------------------ Proyector

    /** Valores de la página Proyector que se refrescan al entrar o al cambiar algo. */
    private TextView mountVal, zoomVal, pictureVal, resetSub;
    private View autoToggle;
    private final TextView[] basicVal = new TextView[6];
    private final View[] basicBar = new View[6];
    private long resetArmed;

    private Page buildProjector() {
        Page p = new Page();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, getString(R.string.nav_projector), 34, 500, Ui.TEXT), new LinearLayout.LayoutParams(-2, Ui.px(44)));
        col.addView(Ui.text(this, getString(R.string.proj_sub), 17, 400, Ui.SUB), padLeft(0, 4));

        LinearLayout split = row();
        // Aquí sí se recorta: las filas no crecen con el foco, y sin recorte la lista al
        // desplazarse se dibujaría encima del título.
        split.setClipChildren(true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1f);
        sp.topMargin = Ui.px(22);
        col.addView(split, sp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setFocusable(false);
        sv.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        sv.setClipToPadding(false);
        sv.setPadding(0, 0, 0, Ui.px(30));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        split.addView(sv, new LinearLayout.LayoutParams(0, -1, 1f));
        p.scroll = sv;

        // --- Forma
        list.addView(group(R.string.group_shape, false));
        Tile mount = setting(list, p, R.string.mount, R.string.help_mount);
        mountVal = value(mount, "");
        mount.adjust = d -> {
            Keystone.setMirror(this, Math.floorMod(Hw.getMirror(this) + d, MOUNTS.length));
            refreshProjector();
        };
        Tile auto = setting(list, p, R.string.auto_keystone, R.string.help_auto_keystone);
        autoToggle = toggle(auto);
        auto.action = () -> {
            Keystone.setAuto(this, !Keystone.auto());
            refreshProjector();
        };
        Tile corners = setting(list, p, R.string.corners_adjust, R.string.help_corners);
        chevron(corners);
        corners.action = this::openEditor;
        Tile angle = setting(list, p, R.string.init_angle, R.string.help_init_angle);
        chevron(angle);
        angle.action = this::calibrateAngle;
        Tile reset = setting(list, p, R.string.reset_keystone, R.string.help_reset);
        resetSub = value(reset, "");
        reset.action = () -> {
            long now = System.currentTimeMillis();
            if (now - resetArmed > 4000) {          // primer OK: pide confirmación
                resetArmed = now;
                resetSub.setText(R.string.press_again);
                return;
            }
            resetArmed = 0;
            Keystone.reset(this);
            toast(R.string.reset_done);
            refreshProjector();
        };

        // --- Tamaño
        list.addView(group(R.string.group_size, true));
        Tile zoom = setting(list, p, R.string.zoom, R.string.help_zoom);
        zoomVal = value(zoom, "");
        zoom.adjust = d -> {
            Keystone.setZoom(this, Keystone.zoom() + d);
            refreshProjector();
        };

        // --- Imagen
        list.addView(group(R.string.group_picture, true));
        Tile mode = setting(list, p, R.string.picture_mode, R.string.help_picture_mode);
        pictureVal = value(mode, "");
        mode.adjust = d -> {
            Picture.setMode(this, Picture.modeIndex(this) + d);
            refreshProjector();
        };
        int[][] basics = {
                {Hw.BRIGHTNESS, R.string.brightness, R.string.help_brightness},
                {Hw.CONTRAST, R.string.contrast, R.string.help_contrast},
                {Hw.SATURATION, R.string.saturation, R.string.help_saturation},
                {Hw.HUE, R.string.hue, R.string.help_hue},
                {Hw.SHARPNESS, R.string.sharpness, R.string.help_sharpness}};
        for (int[] b : basics) {
            final int which = b[0];
            Tile t = setting(list, p, b[1], b[2]);
            slider(t, which);
            t.adjust = d -> {
                int v = Picture.get(this, which);
                if (v < 0) return;
                Picture.set(this, which, v + d);
                refreshProjector();
            };
        }

        // --- panel lateral con la explicación de lo seleccionado
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackground(Ui.card(Ui.S1, 20));
        side.setPadding(Ui.px(26), Ui.px(26), Ui.px(26), Ui.px(26));
        helpTitle = Ui.text(this, "", 22, 500, Ui.TEXT);
        side.addView(helpTitle);
        helpText = Ui.text(this, "", 16, 400, Ui.SUB);
        helpText.setSingleLine(false);
        helpText.setMaxLines(12);
        helpText.setLineSpacing(Ui.px(5), 1f);
        helpText.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, 0, 1f);
        hl.topMargin = Ui.px(14);
        side.addView(helpText, hl);
        TextView keys = Ui.text(this, getString(R.string.proj_keys), 14, 400, Ui.DIM);
        keys.setSingleLine(false);
        side.addView(keys);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.px(340), -1);
        sl.leftMargin = Ui.px(28);
        sl.bottomMargin = Ui.px(10);
        split.addView(side, sl);

        p.root = col;
        return p;
    }

    private TextView group(int text, boolean gap) {
        TextView t = Ui.text(this, getString(text).toUpperCase(Locale.getDefault()), 13, 500, Ui.DIM);
        t.setLetterSpacing(0.14f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.px(gap ? 18 : 0);
        lp.bottomMargin = Ui.px(8);
        lp.leftMargin = Ui.px(4);
        t.setLayoutParams(lp);
        return t;
    }

    /** Una fila de ajuste: etiqueta a la izquierda, valor o interruptor a la derecha. */
    private Tile setting(LinearLayout list, Page p, int label, int help) {
        Tile t = new Tile(this);
        t.bgNormal = Ui.round(Ui.S1, 14);
        t.bgFocused = Ui.round(Ui.TEXT, 14);
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_VERTICAL);
        in.setPadding(Ui.px(20), 0, Ui.px(20), 0);
        TextView tx = Ui.text(this, getString(label), 18, 400, Ui.TEXT);
        in.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        t.addView(in, new FrameLayout.LayoutParams(-1, -1));
        t.titles.add(tx);
        t.helpTitle = getString(label);
        t.help = getString(help);
        t.apply();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.px(56));
        lp.bottomMargin = Ui.px(6);
        list.addView(t, lp);
        List<Tile> r = new ArrayList<>();
        r.add(t);
        p.rows.add(r);
        return t;
    }

    private LinearLayout inner(Tile t) {
        return (LinearLayout) t.getChildAt(0);
    }

    private TextView value(Tile t, String s) {
        TextView v = Ui.text(this, s, 16, 400, Ui.SUB);
        inner(t).addView(v);
        t.subs.add(v);
        t.apply();
        return v;
    }

    private void chevron(Tile t) {
        TextView v = Ui.text(this, "›", 24, 300, Ui.SUB);
        inner(t).addView(v);
        t.subs.add(v);
        t.apply();
    }

    /** Interruptor dibujado: pista redonda y botón; verde = activado. */
    private View toggle(Tile t) {
        FrameLayout track = new FrameLayout(this);
        View knob = new View(this);
        knob.setBackground(Ui.round(0xFFFFFFFF, 10));
        track.addView(knob, new FrameLayout.LayoutParams(Ui.px(20), Ui.px(20), Gravity.CENTER_VERTICAL));
        inner(t).addView(track, new LinearLayout.LayoutParams(Ui.px(46), Ui.px(26)));
        return track;
    }

    private void setToggle(View track, boolean on) {
        track.setBackground(Ui.round(on ? Ui.GREEN : 0xFF39404A, 13));
        View knob = ((FrameLayout) track).getChildAt(0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) knob.getLayoutParams();
        lp.gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START);
        lp.leftMargin = lp.rightMargin = Ui.px(3);
        knob.setLayoutParams(lp);
    }

    /** Valor numérico con una barrita de progreso. */
    private void slider(Tile t, int which) {
        TextView v = Ui.text(this, "", 16, 400, Ui.SUB);
        v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        inner(t).addView(v, new LinearLayout.LayoutParams(Ui.px(70), -2));
        t.subs.add(v);
        FrameLayout bar = new FrameLayout(this);
        bar.setBackground(Ui.round(0xFF3A404A, 3));   // opaco: se ve igual sobre la fila oscura y sobre el foco blanco
        View fill = new View(this);
        fill.setBackground(Ui.round(Ui.AMBER, 3));
        bar.addView(fill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Ui.px(120), Ui.px(6));
        bl.leftMargin = Ui.px(14);
        inner(t).addView(bar, bl);
        basicVal[which] = v;
        basicBar[which] = fill;
        t.apply();
    }

    private void refreshProjector() {
        if (mountVal == null) return;
        mountVal.setText("‹  " + getString(MOUNTS[Math.floorMod(Hw.getMirror(this), MOUNTS.length)]) + "  ›");
        setToggle(autoToggle, Keystone.auto());
        int z = Keystone.zoom();
        zoomVal.setText("‹  " + getString(R.string.percent, Keystone.zoomPercent(z)) + "  ›");
        pictureVal.setText("‹  " + Picture.modeName(this) + "  ›");
        if (System.currentTimeMillis() - resetArmed > 4000) resetSub.setText("");
        for (int w = 1; w <= 5; w++) {
            if (basicVal[w] == null) continue;
            int v = Picture.get(this, w);
            basicVal[w].setText(v < 0 ? "—" : String.valueOf(v));
            View fill = basicBar[w];
            ViewGroup.LayoutParams lp = fill.getLayoutParams();
            lp.width = Math.round(Ui.px(120) * Math.max(0, v) / 100f);
            fill.setLayoutParams(lp);
        }
    }

    private void openEditor() {
        if (Keystone.auto()) {
            toast(R.string.corners_auto_on_long);
            goToProjector(R_AUTO);
            return;
        }
        editor = new KeystoneEditor(this, this::closeEditor);
        root.addView(editor, new FrameLayout.LayoutParams(-1, -1));
    }

    private void closeEditor() {
        if (editor == null) return;
        root.removeView(editor);
        editor = null;
        refreshStatus();
    }

    private void calibrateAngle() {
        toast(R.string.angle_running);
        new Thread(() -> {
            boolean ok = Keystone.calibrateAngle(this);
            try { Thread.sleep(3000); } catch (InterruptedException ignored) {}
            runOnUiThread(() -> {
                toast(ok ? R.string.angle_done : R.string.angle_failed);
                refreshStatus();
            });
        }, "angle").start();
    }

    private void toast(int text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
    }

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
        boolean auto = Keystone.auto();
        keystoneSub.setText(auto ? R.string.automatic : R.string.manual);
        cornersSub.setText(auto ? R.string.corners_auto_on : Keystone.manualIsSet() ? R.string.corners_set : R.string.corners_none);
        zoomSub.setText(getString(R.string.percent, Keystone.zoomPercent(Keystone.zoom())));
        mountSub.setText(MOUNTS[Math.floorMod(Hw.getMirror(this), MOUNTS.length)]);
        pictureSub.setText(Picture.modeName(this));
        if (page == P_PROJ) refreshProjector();
    }

    private static final int[] MOUNTS = {R.string.mount_front, R.string.mount_rear, R.string.mount_ceiling_front, R.string.mount_ceiling_rear};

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
        if (t != null && t.help != null && helpTitle != null) {
            helpTitle.setText(t.helpTitle);
            helpText.setText(t.help);
        }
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
        // posición del tile dentro del contenido del ScrollView, con margen para su nombre
        // debajo (rejilla de Apps) y para la cabecera de grupo encima (página Proyector)
        int top = 0;
        for (View x = v; x != null && x.getParent() != sv; x = (View) x.getParent()) top += x.getTop();
        int bottom = top + v.getHeight() + Ui.px(40);
        top = Math.max(0, top - Ui.px(40));
        int y = sv.getScrollY(), h = sv.getHeight() - sv.getPaddingTop() - sv.getPaddingBottom();
        if (top < y) sv.smoothScrollTo(0, top);
        else if (bottom > y + h) sv.smoothScrollTo(0, bottom - h);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (editor != null && editor.onKey(e)) return true;
        boolean dpad = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT
                || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
        if (!dpad) return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (e.getRepeatCount() == 0 && focused != null && focused.action != null) focused.action.run();
            return true;
        }
        if (!inRail && focused != null && focused.adjust != null
                && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            // selectores van de uno en uno; los deslizadores aceleran si se mantiene pulsado
            int step = e.getRepeatCount() > 8 ? 5 : 1;
            focused.adjust.accept(k == KeyEvent.KEYCODE_DPAD_LEFT ? -step : step);
            return true;
        }
        if (inRail) moveRail(k); else moveContent(k);
        return true;
    }

    private void moveRail(int k) {
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            int n = railIndex + (k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
            if (n < 0 || n >= rail.length) return;
            if (n <= P_PROJ) showPage(n);
            focusRail(n);
        } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT && railIndex <= P_PROJ) {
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
