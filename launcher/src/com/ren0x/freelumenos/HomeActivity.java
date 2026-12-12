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
    private static final int P_HOME = 0, P_APPS = 1, P_INPUTS = 2, P_PROJ = 3, P_SET = 4;
    private static final int APP_COLUMNS = 6;
    // filas de la página Proyector (para saltar a ellas desde los accesos de Inicio)
    private static final int R_MOUNT = 0, R_AUTO = 1, R_ANGLE = 3, R_ZOOM = 5, R_PICTURE = 6;

    private FrameLayout root, content;
    private final Tile[] rail = new Tile[5];
    private final Page[] pages = new Page[5];
    private KeystoneEditor editor;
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
        TextView helpTitle, helpText;   // panel de ayuda (solo Proyector y Ajustes)

        void reset() {
            memo = new int[rows.size()];
            row = Math.min(startRow, rows.size() - 1);
            col = 0;
        }
    }

    private static class App {
        String pkg, label;
        boolean removable;   // instalada por el usuario (las de fábrica no se pueden desinstalar)
        Intent launch;
        Drawable banner, icon;
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base));   // idioma de FreeLumenOS, no el de Android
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
        Firmware.claim(this);   // inicio al arrancar y botones del mando: nuestros, no de MagCubic
        Adb.restore(this);      // Android apaga la depuración inalámbrica al reiniciar
        buildPages();
        showPage(P_HOME);
        focusContent();
        registerReceivers();
        openFromRemote(getIntent());
        if (reopenSettingsRow >= 0) {
            pages[P_SET].row = reopenSettingsRow;
            reopenSettingsRow = -1;
            showPage(P_SET);
            focusContent();
        }
    }

    /** Botones especiales del mando (RemoteActivity): calibrar ángulo, esquinas, ajustes. */
    private void openFromRemote(Intent i) {
        String what = i == null ? null : i.getStringExtra(RemoteActivity.EXTRA_OPEN);
        if (what == null) return;
        // el botón de encendido nos pausa antes de llegar aquí (y la pausa cierra los menús)
        boolean wasPower = (sheet != null && sheetIsPower)
                || android.os.SystemClock.uptimeMillis() - powerClosedAt < 2000;
        powerClosedAt = 0;
        closeSheet();
        switch (what) {
            case "InitAngle": goToProjector(R_ANGLE); break;
            case "Keystone": if (editor == null) openEditor(); break;
            case "Settings": showPage(P_SET); focusContent(); break;
            // botón de encendido: abre el menú; pulsarlo otra vez con el menú abierto lo cierra
            case "Power": if (!wasPower) openPowerMenu(); break;
        }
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
        if (intent.hasExtra(RemoteActivity.EXTRA_OPEN)) {
            openFromRemote(intent);
            return;
        }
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
        try { unregisterReceiver(uninstallReceiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        okDown = null;
        if (sheet != null && sheetIsPower) powerClosedAt = android.os.SystemClock.uptimeMillis();
        if (editor != null) closeEditor();   // nunca dejar el editor de esquinas abierto sin guardar
        closeSheet();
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
        pages[P_SET] = buildSettings();
        for (Page p : pages) {
            p.reset();
            p.root.setVisibility(View.GONE);
            content.addView(p.root, new FrameLayout.LayoutParams(-1, -1));
            for (List<Tile> r : p.rows) for (Tile t : r) wireMouse(t);
        }
        for (Tile t : rail) wireMouse(t);
        refreshStatus();
    }

    private void showPage(int p) {
        page = p;
        for (int i = 0; i < pages.length; i++) pages[i].root.setVisibility(i == p ? View.VISIBLE : View.GONE);
        for (int i = 0; i < rail.length; i++) rail[i].setCurrent(i == p);
        if (p == P_PROJ) refreshProjector();
        if (p == P_SET) refreshSettings();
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
        wifi.action = () -> Sys.wifi(this);
        Tile bt = chip(R.drawable.ic_bluetooth, null);
        bt.action = () -> Sys.bluetooth(this);
        Tile power = chip(R.drawable.ic_power, null);
        power.action = this::openPowerMenu;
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
            App da = dockApps.get(i);
            Tile t = appTile(da, 16);
            t.longAction = () -> favoriteMenu(da);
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
        // huecos libres: un "+" que lleva a Apps, donde se añaden (y así los banners no se estiran)
        for (int i = dockApps.size(); i < getResources().getInteger(R.integer.dock_size); i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setClipChildren(false);
            Tile t = new Tile(this);
            t.focusScale = 1.07f;
            t.bgNormal = Ui.card(Ui.S1, 16);
            t.bgFocused = Ui.round(Ui.TEXT, 16);
            TextView plus = Ui.text(this, "+", 40, 300, Ui.DIM);
            plus.setGravity(Gravity.CENTER);
            t.addView(plus, new FrameLayout.LayoutParams(-1, -1));
            t.titles.add(plus);
            t.titleNormal = Ui.DIM;
            t.action = () -> { showPage(P_APPS); pages[P_APPS].row = 0; pages[P_APPS].col = 0; focusContent(); };
            cell.addView(t, new LinearLayout.LayoutParams(-1, Ui.px(108)));
            TextView name = Ui.text(this, getString(R.string.fav_add_slot), 17, 500, Ui.TEXT);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
            nl.topMargin = Ui.px(14);
            cell.addView(name, nl);
            t.focusLabel = name;
            t.apply();
            addCell(dockRow, cell, -1, 20, i == 0);
            dock.add(t);
        }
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
        // el icono va dentro de un cuadrado oscuro: si se oscureciera con el foco, desaparecería
        t.iconFocused = 0xFFE7EBF0;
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
        head.addView(Ui.text(this, getString(R.string.apps_title), 34, 500, Ui.TEXT), new LinearLayout.LayoutParams(-2, -2));
        TextView hint = Ui.text(this, getString(R.string.fav_how), 15, 400, Ui.DIM);
        hint.setPadding(Ui.px(20), Ui.px(8), Ui.px(12), 0);
        head.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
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
            t.longAction = () -> appMenu(a);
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
        LinearLayout[] out = new LinearLayout[1];
        // la lista se recorta dentro de su hueco: las filas no crecen con el foco, y sin recorte
        // se dibujaría encima del título al desplazarse
        settingsScaffold(p, R.string.nav_projector, R.string.proj_sub, out);
        LinearLayout list = out[0];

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

        return p;
    }

    /** Panel lateral con la explicación de lo seleccionado (páginas Proyector y Ajustes). */
    private View sidePanel(Page p) {
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackground(Ui.card(Ui.S1, 20));
        side.setPadding(Ui.px(26), Ui.px(26), Ui.px(26), Ui.px(26));
        p.helpTitle = Ui.text(this, "", 22, 500, Ui.TEXT);
        side.addView(p.helpTitle);
        p.helpText = Ui.text(this, "", 16, 400, Ui.SUB);
        p.helpText.setSingleLine(false);
        p.helpText.setMaxLines(14);
        p.helpText.setLineSpacing(Ui.px(5), 1f);
        p.helpText.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, 0, 1f);
        hl.topMargin = Ui.px(14);
        side.addView(p.helpText, hl);
        TextView keys = Ui.text(this, getString(R.string.proj_keys), 14, 400, Ui.DIM);
        keys.setSingleLine(false);
        side.addView(keys);
        return side;
    }

    private LinearLayout.LayoutParams sidePanelParams() {
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.px(340), -1);
        sl.leftMargin = Ui.px(28);
        sl.bottomMargin = Ui.px(10);
        return sl;
    }

    /** Cabecera + lista desplazable a la izquierda; el panel de ayuda se añade a la derecha. */
    private LinearLayout settingsScaffold(Page p, int title, int sub, LinearLayout[] listOut) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, getString(title), 34, 500, Ui.TEXT), new LinearLayout.LayoutParams(-2, Ui.px(44)));
        col.addView(Ui.text(this, getString(sub), 17, 400, Ui.SUB), padLeft(0, 4));
        LinearLayout split = row();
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
        split.addView(sidePanel(p), sidePanelParams());
        p.scroll = sv;
        p.root = col;
        listOut[0] = list;
        return col;
    }

    // ------------------------------------------------------------------ Ajustes

    private TextView screenOffVal, sleepVal, wifiVal, adbVal, uiLangVal;
    /** Tras cambiar de idioma la pantalla se recrea: volver a la fila del selector. */
    private static int reopenSettingsRow = -1;
    private static final int R_UI_LANG = 5;
    private View keySoundToggle, adbToggle;
    private Tile infoTile;

    private Page buildSettings() {
        Page p = new Page();
        LinearLayout[] out = new LinearLayout[1];
        settingsScaffold(p, R.string.nav_settings, R.string.set_sub, out);
        LinearLayout list = out[0];

        list.addView(group(R.string.group_connections, false));
        Tile wifi = setting(list, p, R.string.wifi_generic, R.string.help_wifi);
        wifiVal = value(wifi, "");
        wifi.action = () -> Sys.wifi(this);
        Tile bt = setting(list, p, R.string.bluetooth, R.string.help_bluetooth);
        chevron(bt);
        bt.action = () -> Sys.bluetooth(this);

        list.addView(group(R.string.group_screen_power, true));
        Tile so = setting(list, p, R.string.screen_off, R.string.help_screen_off);
        screenOffVal = value(so, "");
        so.adjust = d -> { Sys.setScreenOff(this, Sys.screenOffIndex(this) + d); refreshSettings(); };
        Tile sl = setting(list, p, R.string.sleep_timer, R.string.help_sleep_timer);
        sleepVal = value(sl, "");
        sl.adjust = d -> {
            int cur = 0, left = Sys.sleepLeft(this);
            for (int i = 0; i < Sys.SLEEP.length; i++) if (left > 0 && Sys.SLEEP[i] >= left) { cur = i; break; }
            Sys.setSleep(this, Sys.SLEEP[Math.floorMod(cur + d, Sys.SLEEP.length)]);
            refreshSettings();
        };
        Tile ks = setting(list, p, R.string.key_sounds, R.string.help_key_sounds);
        keySoundToggle = toggle(ks);
        ks.action = () -> { Sys.setKeySounds(this, !Sys.keySounds(this)); refreshSettings(); };

        list.addView(group(R.string.group_system, true));
        Tile ui = setting(list, p, R.string.app_language, R.string.help_app_language);
        uiLangVal = value(ui, "");
        ui.adjust = d -> {
            Lang.set(this, Lang.index(this) + d);
            reopenSettingsRow = R_UI_LANG;
            recreate();   // vuelve a montar todas las pantallas con el idioma nuevo
        };
        Tile lang = setting(list, p, R.string.language, R.string.help_language);
        chevron(lang);
        lang.action = () -> Sys.language(this);
        Tile dt = setting(list, p, R.string.date_time, R.string.help_date_time);
        chevron(dt);
        dt.action = () -> Sys.dateTime(this);
        Tile kb = setting(list, p, R.string.keyboard, R.string.help_keyboard);
        chevron(kb);
        kb.action = () -> Sys.keyboard(this);
        Tile and = setting(list, p, R.string.android_settings, R.string.help_android_settings);
        chevron(and);
        and.action = () -> Sys.android(this);
        Tile fr = setting(list, p, R.string.factory_reset, R.string.help_factory_reset);
        chevron(fr);
        fr.action = () -> Sys.factoryReset(this);

        list.addView(group(R.string.group_developer, true));
        Tile adb = setting(list, p, R.string.adb_wifi, R.string.help_adb_wifi);
        adbVal = value(adb, "");
        adbToggle = toggle(adb);
        adb.action = () -> {
            Adb.set(this, !Adb.on(this));
            // Android tarda un momento en abrir el puerto
            adbVal.postDelayed(this::refreshSettings, 1500);
            refreshSettings();
        };
        Tile pair = setting(list, p, R.string.adb_pair, R.string.help_adb_pair);
        chevron(pair);
        pair.action = () -> Adb.pair(this);

        list.addView(group(R.string.app_name, true));
        Tile up = setting(list, p, R.string.check_updates, R.string.help_check_updates);
        chevron(up);
        up.action = () -> Updater.maybeCheck(this, true);
        infoTile = setting(list, p, R.string.device_info, R.string.help_device_info);
        chevron(infoTile);
        infoTile.action = () -> Sys.about(this);
        return p;
    }

    private void refreshSettings() {
        if (screenOffVal == null) return;
        uiLangVal.setText("‹  " + Lang.NAMES[Lang.index(this)] + "  ›");
        int so = Sys.SCREEN_OFF[Sys.screenOffIndex(this)];
        screenOffVal.setText("‹  " + (so < 0 ? getString(R.string.never) : getString(R.string.minutes, so)) + "  ›");
        int left = Sys.sleepLeft(this);
        sleepVal.setText("‹  " + (left <= 0 ? getString(R.string.off) : getString(R.string.sleep_in, left)) + "  ›");
        setToggle(keySoundToggle, Sys.keySounds(this));
        setToggle(adbToggle, Adb.on(this));
        String addr = Adb.address(this);
        adbVal.setText(addr == null ? "" : addr + "   ");
        wifiVal.setText(networkName() + "  ›");
        infoTile.help = Sys.info(this);
        if (focused == infoTile && pages[page].helpText != null) pages[page].helpText.setText(infoTile.help);
    }

    // ------------------------------------------------------------------ menús (apagado, favoritas)

    /** Menú flotante con una fila de opciones: el de apagado y el de las apps favoritas. */
    private FrameLayout sheet;
    private boolean sheetIsPower;
    private long powerClosedAt;   // cuándo cerró una pausa el menú de apagado
    private final List<Tile> sheetTiles = new ArrayList<>();
    private int sheetIdx;

    private void openSheet(String title, List<Tile> items, int width, int height) {
        closeSheet();
        sheet = new FrameLayout(this);
        sheet.setBackgroundColor(0xCC000000);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(Ui.S1, 24));
        card.setPadding(Ui.px(36), Ui.px(32), Ui.px(36), Ui.px(36));
        card.setClipChildren(false);
        card.setClipToPadding(false);   // la opción con foco crece y no debe quedar cortada
        card.addView(Ui.text(this, title, 26, 500, Ui.TEXT));
        LinearLayout r = row();
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.topMargin = Ui.px(24);
        card.addView(r, rl);
        sheetTiles.clear();
        for (int i = 0; i < items.size(); i++) {
            Tile t = items.get(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(width), Ui.px(height));
            if (i > 0) lp.leftMargin = Ui.px(18);
            r.addView(t, lp);
            sheetTiles.add(t);
            wireMouse(t);
        }
        sheet.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(sheet, new FrameLayout.LayoutParams(-1, -1));
        sheetIsPower = false;
        sheetIdx = 0;
        for (Tile t : sheetTiles) t.setFocused(false);
        if (!sheetTiles.isEmpty()) sheetTiles.get(0).setFocused(true);
    }

    private Tile option(int icon, int title, int sub, Runnable action) {
        Tile t = quick(icon, getString(title));
        t.subs.get(0).setText(sub);
        t.action = action;
        return t;
    }

    private void openPowerMenu() {
        // Reposo no usa goToSleep (este firmware lo ignora): StandbyActivity apaga la lámpara
        List<Tile> items = new ArrayList<>();
        items.add(option(R.drawable.ic_power, R.string.power_off, R.string.power_off_sub, () -> Sys.shutdown(this)));
        items.add(option(R.drawable.ic_reboot, R.string.power_reboot, R.string.power_reboot_sub, () -> Sys.reboot(this)));
        items.add(option(R.drawable.ic_energy, R.string.power_sleep, R.string.power_sleep_sub,
                () -> { closeSheet(); startActivity(new Intent(this, StandbyActivity.class)); }));
        openSheet(getString(R.string.power_title), items, 200, 132);
        sheetIsPower = true;
    }

    // ------------------------------------------------------------------ apps favoritas

    /** Paquetes de "Tus apps", en orden. Hasta que el usuario las cambia, las de config.xml. */
    private List<String> dockPackages() {
        String saved = null;
        try { saved = getSharedPreferences("ui", MODE_PRIVATE).getString("dock", null); } catch (Exception ignored) {}
        if (saved == null) return Arrays.asList(getResources().getStringArray(R.array.dock_packages));
        List<String> out = new ArrayList<>();
        for (String pkg : saved.split(",")) if (!pkg.isEmpty()) out.add(pkg);
        return out;
    }

    /** Lo que se ve ahora en "Tus apps" (las instaladas de la lista, hasta dock_size). */
    private List<String> shownDock() {
        List<String> out = new ArrayList<>();
        for (App a : dockApps(loadApps())) out.add(a.pkg);
        return out;
    }

    private void saveDock(List<String> pkgs, int keepPage, int row, int col) {
        getSharedPreferences("ui", MODE_PRIVATE).edit().putString("dock", String.join(",", pkgs)).apply();
        closeSheet();
        buildPages();
        showPage(keepPage);
        Page p = pages[keepPage];
        p.row = row;
        p.col = col;
        focusContent();
    }

    private static final int R_DOCK = 1;   // fila de "Tus apps" en Inicio

    /** OK mantenido sobre una favorita de Inicio: moverla o quitarla. */
    private void favoriteMenu(App a) {
        List<String> dock = shownDock();
        int i = dock.indexOf(a.pkg);
        if (i < 0) return;
        List<Tile> items = new ArrayList<>();
        if (i > 0) items.add(option(R.drawable.ic_left, R.string.fav_left, R.string.fav_left_sub, () -> {
            dock.remove(i); dock.add(i - 1, a.pkg); saveDock(dock, P_HOME, R_DOCK, i - 1);
        }));
        if (i < dock.size() - 1) items.add(option(R.drawable.ic_right, R.string.fav_right, R.string.fav_right_sub, () -> {
            dock.remove(i); dock.add(i + 1, a.pkg); saveDock(dock, P_HOME, R_DOCK, i + 1);
        }));
        items.add(option(R.drawable.ic_minus, R.string.fav_remove, R.string.fav_remove_sub, () -> {
            dock.remove(i); saveDock(dock, P_HOME, R_DOCK, i);
        }));
        if (a.removable) items.add(uninstallOption(a));
        openSheet(a.label, items, 200, 132);
    }

    /** OK mantenido sobre una app de la página Apps: añadirla a "Tus apps" o quitarla. */
    private void appMenu(App a) {
        List<String> dock = shownDock();
        Page p = pages[P_APPS];
        int row = p.row, col = p.col;
        int max = getResources().getInteger(R.integer.dock_size);
        List<Tile> items = new ArrayList<>();
        items.add(option(R.drawable.ic_open, R.string.fav_open, R.string.fav_open_sub, () -> {
            closeSheet(); Stock.start(this, a.launch, a.label);
        }));
        if (dock.contains(a.pkg)) {
            items.add(option(R.drawable.ic_minus, R.string.fav_remove, R.string.fav_remove_sub, () -> {
                dock.remove(a.pkg); saveDock(dock, P_APPS, row, col);
            }));
        } else if (dock.size() < max) {
            items.add(option(R.drawable.ic_add, R.string.fav_add, R.string.fav_add_sub, () -> {
                dock.add(a.pkg); saveDock(dock, P_APPS, row, col); toast(getString(R.string.fav_added, a.label));
            }));
        } else {
            items.add(option(R.drawable.ic_add, R.string.fav_add, R.string.fav_add_full_sub, () -> replaceMenu(a, row, col)));
        }
        if (a.removable) items.add(uninstallOption(a));
        openSheet(a.label, items, 220, 132);
        sheetIdx = 1;
        sheetTiles.get(0).setFocused(false);
        sheetTiles.get(1).setFocused(true);
    }

    // ------------------------------------------------------------------ desinstalar

    private static final String ACTION_UNINSTALLED = "com.ren0x.freelumenos.UNINSTALLED";

    private Tile uninstallOption(App a) {
        return option(R.drawable.ic_remove, R.string.uninstall, R.string.uninstall_sub, () -> confirmUninstall(a));
    }

    /** Desinstalar no tiene vuelta atrás: se pregunta, y la opción con foco es Cancelar. */
    private void confirmUninstall(App a) {
        List<Tile> items = new ArrayList<>();
        items.add(option(R.drawable.ic_close, R.string.cancel, R.string.uninstall_keep_sub, this::closeSheet));
        items.add(option(R.drawable.ic_remove, R.string.uninstall, R.string.uninstall_confirm_sub, () -> {
            closeSheet();
            uninstall(a);
        }));
        openSheet(getString(R.string.uninstall_title, a.label), items, 220, 132);
    }

    /**
     * Somos app de sistema con DELETE_PACKAGES: PackageInstaller desinstala sin la pantalla de
     * confirmación de Android (ya hemos preguntado nosotros). Al terminar, el aviso de
     * PACKAGE_REMOVED rehace las páginas y la app desaparece de Apps y de Tus apps.
     */
    private void uninstall(App a) {
        try {
            Intent done = new Intent(ACTION_UNINSTALLED).setPackage(getPackageName()).putExtra("label", a.label);
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, a.pkg.hashCode(), done,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_MUTABLE);
            getPackageManager().getPackageInstaller().uninstall(a.pkg, pi.getIntentSender());
        } catch (Exception e) {
            android.util.Log.w("FreeLumenHome", "uninstall " + a.pkg, e);
            toast(getString(R.string.uninstall_failed, a.label));
        }
    }

    private final BroadcastReceiver uninstallReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String label = i.getStringExtra("label");
            int status = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -99);
            if (status == android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
                // no debería pasar siendo app de sistema; si pasa, que Android pregunte
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
                if (confirm != null) startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            toast(getString(status == android.content.pm.PackageInstaller.STATUS_SUCCESS
                    ? R.string.uninstall_done : R.string.uninstall_failed, label));
        }
    };

    /** "Tus apps" está lleno: elegir cuál cambiar por la nueva. */
    private void replaceMenu(App a, int row, int col) {
        List<String> dock = shownDock();
        List<Tile> items = new ArrayList<>();
        for (App old : dockApps(loadApps())) {
            Tile t = appTile(old, 14);
            t.action = () -> {
                dock.set(dock.indexOf(old.pkg), a.pkg);
                saveDock(dock, P_APPS, row, col);
                toast(getString(R.string.fav_added, a.label));
            };
            items.add(t);
        }
        openSheet(getString(R.string.fav_replace_title, a.label), items, 170, 96);
    }

    private void toast(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ ratón

    /**
     * El mando tiene modo ratón: pasar por encima selecciona y el clic actúa. En selectores y
     * deslizadores (sin acción propia) el clic sube el valor un paso. En el menú lateral, pasar
     * por encima no cambia de página (sería muy brusco); el clic sí.
     */
    private void wireMouse(Tile t) {
        t.setOnHoverListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) focusTile(t, false);
            return false;
        });
        t.setOnClickListener(v -> {
            focusTile(t, true);
            if (t.action != null) t.action.run();
            else if (t.adjust != null) t.adjust.accept(1);
        });
        if (t.longAction != null) t.setOnLongClickListener(v -> {
            focusTile(t, false);
            t.longAction.run();
            return true;
        });
    }

    private void focusTile(Tile t, boolean click) {
        if (sheet != null) {
            int i = sheetTiles.indexOf(t);
            if (i >= 0) {
                sheetTiles.get(sheetIdx).setFocused(false);
                sheetIdx = i;
                t.setFocused(true);
            }
            return;
        }
        for (int i = 0; i < rail.length; i++) {
            if (rail[i] != t) continue;
            if (click) showPage(i);
            inRail = true;
            railIndex = i;
            setFocus(t);
            return;
        }
        Page p = pages[page];
        for (int r = 0; r < p.rows.size(); r++) {
            int c = p.rows.get(r).indexOf(t);
            if (c < 0) continue;
            p.row = r;
            p.col = c;
            inRail = false;
            setFocus(t);
            p.memo[r] = c;
            return;
        }
    }

    private void closeSheet() {
        okDown = null;
        if (sheet == null) return;
        root.removeView(sheet);
        sheet = null;
        sheetTiles.clear();
    }

    private boolean sheetKey(KeyEvent e) {
        int k = e.getKeyCode();
        // Atrás cierra al soltar (si no, el "soltar" movería el foco de la página al menú)
        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) closeSheet();
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int n = sheetIdx + (k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            if (n >= 0 && n < sheetTiles.size()) {
                sheetTiles.get(sheetIdx).setFocused(false);
                sheetIdx = n;
                sheetTiles.get(n).setFocused(true);
            }
            return true;
        }
        if ((k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) && e.getRepeatCount() == 0) {
            sheetTiles.get(sheetIdx).action.run();
            return true;
        }
        return true;   // el resto de teclas no salen del menú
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
        Map<String, App> byPkg = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                ActivityInfo ai = ri.activityInfo;
                // de FreeLumenOS solo salen sus herramientas (Archivos, Liberar memoria, Subir APK);
                // su clave es paquete/actividad para que cada una pueda ser favorita
                boolean tool = ai.packageName.equals(getPackageName()) && !ai.name.endsWith(".HomeActivity");
                String key = tool ? ai.packageName + "/" + ai.name : ai.packageName;
                if ((hidden.contains(ai.packageName) && !tool) || byPkg.containsKey(key)) continue;
                App a = new App();
                a.pkg = key;
                a.label = String.valueOf(ri.loadLabel(pm)).trim();
                a.launch = new Intent(Intent.ACTION_MAIN).addCategory(cat)
                        .setComponent(new ComponentName(ai.packageName, ai.name))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                // las herramientas usan su icono de color, no el banner de FreeLumenOS
                if (!tool) try { a.banner = ai.loadBanner(pm); } catch (Exception ignored) {}
                if (!tool && a.banner == null) try { a.banner = pm.getApplicationBanner(ai.packageName); } catch (Exception ignored) {}
                a.icon = ri.loadIcon(pm);
                a.removable = !tool && (ai.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0;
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
        for (String pkg : dockPackages()) {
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
        if (page == P_SET) refreshSettings();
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
            // USER_UNLOCKED: arrancamos antes del desbloqueo (directBootAware) y entonces Android
            // solo deja ver las apps preparadas para ello; al desbloquear salen todas.
            if (a.startsWith("android.intent.action.PACKAGE_") || Intent.ACTION_USER_UNLOCKED.equals(a)) {
                int keepPage = page;
                buildPages();
                showPage(keepPage);
                if (inRail) focusRail(railIndex); else focusContent();
            } else {
                // la depuración inalámbrica solo se puede encender con el Wi-Fi ya conectado
                if (!Intent.ACTION_TIME_TICK.equals(a)) Adb.restore(c);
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
        registerReceiver(uninstallReceiver, new IntentFilter(ACTION_UNINSTALLED), Context.RECEIVER_NOT_EXPORTED);
        IntentFilter st = new IntentFilter();
        st.addAction(Intent.ACTION_TIME_TICK);
        st.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        st.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        st.addAction(Intent.ACTION_USER_UNLOCKED);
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
        Page p = pages[page];
        if (t != null && t.help != null && p != null && p.helpTitle != null) {
            p.helpTitle.setText(t.helpTitle);
            p.helpText.setText(t.help);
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
        if (sheet != null) return sheetKey(e);
        if (k == KeyEvent.KEYCODE_MENU && !inRail && focused != null && focused.longAction != null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) focused.longAction.run();
            return true;
        }
        boolean dpad = k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT
                || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
        if (!dpad) return super.dispatchKeyEvent(e);
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) return okKey(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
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

    private boolean okHeld;
    /** La app sobre la que empezó la pulsación de OK: solo esa se abre al soltar. */
    private Tile okDown;

    /**
     * OK: actúa al pulsar. En lo que tiene opciones (apps) actúa al soltar, y si se mantiene
     * pulsado medio segundo abre sus opciones en vez de abrirse.
     */
    private boolean okKey(KeyEvent e) {
        Tile t = focused;
        if (t == null) return true;
        boolean hasLong = !inRail && t.longAction != null;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                okHeld = false;
                okDown = hasLong ? t : null;
                if (!hasLong && t.action != null) t.action.run();
            } else if (hasLong && okDown == t && !okHeld && (e.isLongPress() || e.getRepeatCount() >= 10)) {
                okHeld = true;
                okDown = null;
                t.longAction.run();
            }
            return true;
        }
        // el "soltar" de un OK pulsado en otro sitio (un menú, otra pantalla) no abre nada
        if (e.getAction() == KeyEvent.ACTION_UP && hasLong && okDown == t && !okHeld && !e.isCanceled() && t.action != null) t.action.run();
        okHeld = false;
        okDown = null;
        return true;
    }

    private void moveRail(int k) {
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
            int n = railIndex + (k == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
            if (n < 0 || n >= rail.length) return;
            showPage(n);
            focusRail(n);
        } else if (k == KeyEvent.KEYCODE_DPAD_RIGHT) {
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
