package com.ren0x.freelumenos;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.widget.Toast;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Liberar memoria, de un solo clic: no tiene pantalla. Al abrirla cierra las apps que siguen
 * abiertas de fondo, vacía la caché de todas y avisa de cuánto ha liberado.
 *
 * Las apps con icono (YouTube, Netflix…) se cierran del todo (forceStop); lo que hayas
 * instalado sin icono solo se pide cerrar (killBackgroundProcesses). Nunca se tocan los
 * servicios de fábrica sin icono (recibir del móvil, DLNA, medios), ni lo que mantiene el
 * proyector funcionando (mando, enfoque, trapecio, teclado, Google Play), ni nada con uid
 * de sistema.
 */
public class CleanerActivity extends Activity {
    private static final Set<String> KEEP = new HashSet<>(Arrays.asList(
            "com.ren0x.freelumenos", "com.htc.closedialog", "com.hysd.vafocus", "com.htc.htcbluetoothremotecontrol",
            "com.google.android.gms", "com.google.android.gsf", "com.android.vending", "com.google.android.tvlauncher",
            "com.softwinner.awlivetv", "com.softwinner.awsource", "com.softwinner.vis", "com.android.systemui",
            "com.android.inputmethod.latin", "com.google.android.inputmethod.latin", "com.google.android.tv.remote.service"));

    private static volatile boolean working;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Context c = Lang.wrap(getApplicationContext());   // avisos en el idioma de FreeLumenOS
        finish();                                          // Theme.NoDisplay: hay que terminar antes de onResume
        if (working) return;
        working = true;
        Toast.makeText(c, R.string.clean_working, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg = clean(c);
            new Handler(Looper.getMainLooper()).post(() -> {
                working = false;
                Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
            });
        }, "clean").start();
    }

    /** Libera y devuelve el texto del aviso ("Liberados 120 MB de RAM y…"). */
    static String clean(Context c) {
        ActivityManager am = c.getSystemService(ActivityManager.class);
        long ramBefore = availRam(am), diskBefore = freeDisk();
        int closed = 0;
        PackageManager pm = c.getPackageManager();
        for (String pkg : running(c, am, pm)) {
            boolean launcher = pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null;
            if (launcher && forceStop(am, pkg)) closed++;
            else am.killBackgroundProcesses(pkg);
        }
        trimCaches(pm);
        try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
        long ram = Math.max(0, availRam(am) - ramBefore), disk = Math.max(0, freeDisk() - diskBefore);
        return c.getString(R.string.clean_done, ToolActivity.size(ram), ToolActivity.size(disk), closed);
    }

    /** Paquetes con procesos abiertos que se pueden cerrar. */
    private static Set<String> running(Context c, ActivityManager am, PackageManager pm) {
        Set<String> out = new LinkedHashSet<>();
        String ime = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        String imePkg = ime == null ? "" : ime.split("/")[0];
        java.util.List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
        if (procs == null) return out;
        for (ActivityManager.RunningAppProcessInfo p : procs) {
            if (p.uid < android.os.Process.FIRST_APPLICATION_UID || p.pkgList == null || p.pkgList.length == 0) continue;
            String pkg = p.pkgList[0];
            if (KEEP.contains(pkg) || pkg.equals(imePkg) || out.contains(pkg)) continue;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean launcher = pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null;
                // los servicios de fábrica sin icono (recibir del móvil, DLNA, medios…) no se tocan
                if (system && !launcher) continue;
            } catch (Exception e) { continue; }
            out.add(pkg);
        }
        return out;
    }

    private static long availRam(ActivityManager am) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return mi.availMem;
    }

    private static long freeDisk() {
        return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes();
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
    private static void trimCaches(PackageManager pm) {
        try {
            for (Method m : PackageManager.class.getMethods()) {
                if (m.getName().equals("freeStorageAndNotify") && m.getParameterTypes().length == 3) {
                    m.invoke(pm, null, Long.MAX_VALUE, null);
                    return;
                }
            }
        } catch (Exception e) {
            android.util.Log.w("FreeLumenClean", "trim caches", e);
        }
    }
}
