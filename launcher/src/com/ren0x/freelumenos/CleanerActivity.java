package com.ren0x.freelumenos;

import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Liberar memoria: cuánta RAM y almacenamiento hay libres, qué apps están abiertas y cuánto
 * ocupa cada una, y un botón que cierra las apps de fondo y vacía la caché de todas.
 *
 * Las apps con icono (YouTube, Netflix…) se cierran del todo (forceStop); lo que hayas
 * instalado sin icono solo se pide cerrar (killBackgroundProcesses). Nunca se tocan los
 * servicios de fábrica sin icono (recibir del móvil, DLNA, medios), ni lo que mantiene el
 * proyector funcionando (mando, enfoque, trapecio, teclado, Google Play), ni nada con uid
 * de sistema.
 */
public class CleanerActivity extends ToolActivity {
    private static final Set<String> KEEP = new HashSet<>(Arrays.asList(
            "com.ren0x.freelumenos", "com.htc.closedialog", "com.hysd.vafocus", "com.htc.htcbluetoothremotecontrol",
            "com.google.android.gms", "com.google.android.gsf", "com.android.vending", "com.google.android.tvlauncher",
            "com.softwinner.awlivetv", "com.softwinner.awsource", "com.softwinner.vis", "com.android.systemui",
            "com.android.inputmethod.latin", "com.google.android.inputmethod.latin", "com.google.android.tv.remote.service"));

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView ramValue, diskValue, result, appsTitle;
    private View ramFill, diskFill, ramTrack, diskTrack;
    private LinearLayout appsList;
    private View cleanButton;
    private boolean working;

    /** Una app abierta: su nombre y la memoria de todos sus procesos. */
    private static final class Running {
        String pkg, label;
        long kb;
        boolean launcher;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        title.setText(R.string.clean_title);
        subtitle.setText(R.string.clean_sub);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 1f));
        View[] r = meter(left, getString(R.string.clean_ram));
        ramValue = (TextView) r[0]; ramTrack = r[1]; ramFill = r[2];
        View[] d = meter(left, getString(R.string.clean_disk));
        diskValue = (TextView) d[0]; diskTrack = d[1]; diskFill = d[2];

        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.topMargin = Ui.px(34);
        left.addView(row, rl);
        cleanButton = button(R.drawable.ic_energy, getString(R.string.clean_button), getString(R.string.clean_button_sub), this::clean);
        row.addView(cleanButton, new LinearLayout.LayoutParams(Ui.px(300), Ui.px(132)));
        result = Ui.text(this, "", 18, 500, Ui.GREEN);
        result.setSingleLine(false);
        result.setPadding(0, Ui.px(22), 0, 0);
        left.addView(result, new LinearLayout.LayoutParams(Ui.px(560), -2));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackground(Ui.card(Ui.S1, 22));
        side.setPadding(Ui.px(26), Ui.px(26), Ui.px(26), Ui.px(26));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.px(440), -1);
        sp.leftMargin = Ui.px(28);
        body.addView(side, sp);
        appsTitle = Ui.text(this, getString(R.string.clean_apps), 20, 500, Ui.TEXT);
        side.addView(appsTitle);
        appsList = new LinearLayout(this);
        appsList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = Ui.px(16);
        side.addView(appsList, al);

        cleanButton.requestFocus();
        refresh();
    }

    private View[] meter(LinearLayout parent, String label) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.BOTTOM);
        head.setPadding(0, Ui.px(parent.getChildCount() == 0 ? 6 : 30), 0, 0);
        head.addView(Ui.text(this, label, 18, 500, Ui.TEXT), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView v = Ui.text(this, "", 16, 400, Ui.SUB);
        head.addView(v);
        parent.addView(head);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(Ui.S2, 8));
        View fill = new View(this);
        fill.setBackground(Ui.round(Ui.AMBER, 8));
        track.addView(fill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, Ui.px(16));
        tl.topMargin = Ui.px(12);
        parent.addView(track, tl);
        return new View[]{v, track, fill};
    }

    private void setMeter(TextView value, View track, View fill, long used, long total) {
        value.setText(getString(R.string.clean_used, size(used), size(total)));
        track.post(() -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fill.getLayoutParams();
            lp.width = total <= 0 ? 0 : (int) (track.getWidth() * Math.min(1.0, used / (double) total));
            fill.setLayoutParams(lp);
            fill.setBackground(Ui.round(used > total * 0.85 ? 0xFFFF7B72 : Ui.AMBER, 8));
        });
    }

    private long availRam() {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(mi);
        return mi.availMem;
    }

    private void refresh() {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(mi);
        setMeter(ramValue, ramTrack, ramFill, mi.totalMem - mi.availMem, mi.totalMem);
        StatFs s = new StatFs(Environment.getDataDirectory().getPath());
        setMeter(diskValue, diskTrack, diskFill, s.getTotalBytes() - s.getAvailableBytes(), s.getTotalBytes());
        new Thread(() -> {
            List<Running> apps = running();
            main.post(() -> showApps(apps));
        }, "running").start();
    }

    /** Apps abiertas (sin las del sistema), la que más ocupa primero. */
    private List<Running> running() {
        ActivityManager am = getSystemService(ActivityManager.class);
        PackageManager pm = getPackageManager();
        List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
        Map<String, Running> byPkg = new LinkedHashMap<>();
        if (procs == null) return new ArrayList<>();
        int[] pids = new int[procs.size()];
        for (int i = 0; i < pids.length; i++) pids[i] = procs.get(i).pid;
        Debug.MemoryInfo[] mem = am.getProcessMemoryInfo(pids);
        for (int i = 0; i < procs.size(); i++) {
            ActivityManager.RunningAppProcessInfo p = procs.get(i);
            if (p.uid < android.os.Process.FIRST_APPLICATION_UID || p.pkgList == null || p.pkgList.length == 0) continue;
            String pkg = p.pkgList[0];
            if (KEEP.contains(pkg) || pkg.equals(imePackage())) continue;
            Running r = byPkg.get(pkg);
            if (r == null) {
                r = new Running();
                r.pkg = pkg;
                boolean system;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    r.label = String.valueOf(ai.loadLabel(pm));
                    system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                } catch (Exception e) { continue; }
                r.launcher = pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null;
                // los servicios de fábrica sin icono (recibir del móvil, DLNA, medios…) no se tocan
                if (system && !r.launcher) continue;
                byPkg.put(pkg, r);
            }
            r.kb += mem[i].getTotalPss();
        }
        List<Running> out = new ArrayList<>(byPkg.values());
        out.removeIf(r -> r.kb == 0);   // recién arrancando: aún no ocupa nada
        out.sort((a, b) -> Long.compare(b.kb, a.kb));
        return out;
    }

    private String imePackage() {
        String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return ime == null ? "" : ime.split("/")[0];
    }

    private void showApps(List<Running> apps) {
        appsList.removeAllViews();
        appsTitle.setText(getString(R.string.clean_apps_n, apps.size()));
        int shown = 0;
        for (Running r : apps) {
            if (shown++ >= 9) break;
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, Ui.px(7), 0, Ui.px(7));
            TextView n = Ui.text(this, r.label, 16, 400, r.launcher ? Ui.TEXT : Ui.SUB);
            line.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
            line.addView(Ui.text(this, size(r.kb * 1024), 15, 400, Ui.SUB));
            appsList.addView(line);
        }
        if (apps.isEmpty()) appsList.addView(Ui.text(this, getString(R.string.clean_none), 16, 400, Ui.DIM));
    }

    // ------------------------------------------------------------------ liberar

    private void clean() {
        if (working) return;
        working = true;
        result.setTextColor(Ui.SUB);
        result.setText(R.string.clean_working);
        new Thread(() -> {
            long ramBefore = availRam();
            long diskBefore = new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes();
            ActivityManager am = getSystemService(ActivityManager.class);
            int closed = 0;
            for (Running r : running()) {
                if (r.launcher && forceStop(am, r.pkg)) closed++;
                else am.killBackgroundProcesses(r.pkg);
            }
            trimCaches();
            try { Thread.sleep(2500); } catch (InterruptedException ignored) {}
            long ram = Math.max(0, availRam() - ramBefore);
            long disk = Math.max(0, new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes() - diskBefore);
            int n = closed;
            main.post(() -> {
                working = false;
                result.setTextColor(Ui.GREEN);
                result.setText(getString(R.string.clean_done, size(ram), size(disk), n));
                refresh();
            });
        }, "clean").start();
    }

    /** ActivityManager.forceStopPackage es API oculta; somos app de sistema (FORCE_STOP_PACKAGES). */
    private static boolean forceStop(ActivityManager am, String pkg) {
        try {
            Method m = ActivityManager.class.getMethod("forceStopPackage", String.class);
            m.invoke(am, pkg);
            return true;
        } catch (Exception e) {
            am.killBackgroundProcesses(pkg);
            return false;
        }
    }

    /** Vacía la caché de todas las apps (PackageManager.freeStorageAndNotify, CLEAR_APP_CACHE). */
    private void trimCaches() {
        try {
            for (Method m : PackageManager.class.getMethods()) {
                if (m.getName().equals("freeStorageAndNotify") && m.getParameterTypes().length == 3) {
                    m.invoke(getPackageManager(), null, Long.MAX_VALUE, null);
                    return;
                }
            }
        } catch (Exception e) {
            android.util.Log.w("FreeLumenClean", "trim caches", e);
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        refresh();
    }
}
