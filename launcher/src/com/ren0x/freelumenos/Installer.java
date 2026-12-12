package com.ren0x.freelumenos;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Instala un APK sin la pantalla de confirmación de Android: somos app de sistema con
 * INSTALL_PACKAGES. Lo usan el explorador de archivos y Subir APK.
 */
final class Installer {
    interface Done {
        /** En el hilo principal. ok=false trae el motivo de Android en message. */
        void done(boolean ok, String label, String message);
    }

    private static final String TAG = "FreeLumenInstaller";
    private static final String ACTION = "com.ren0x.freelumenos.INSTALLED";

    /** Nombre de la app que contiene el APK ("YouTube"), o null si no es un APK válido. */
    static String label(Context c, File apk) {
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getPath(), 0);
            if (pi == null || pi.applicationInfo == null) return null;
            ApplicationInfo ai = pi.applicationInfo;
            ai.sourceDir = apk.getPath();
            ai.publicSourceDir = apk.getPath();
            String l = String.valueOf(ai.loadLabel(pm)).trim();
            return l.isEmpty() ? pi.packageName : l;
        } catch (Exception e) {
            return null;
        }
    }

    /** Instala en segundo plano y avisa con done() al terminar. */
    static void install(Context ctx, File apk, Done done) {
        Context c = ctx.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String label = label(c, apk);
            if (label == null) {
                main.post(() -> done.done(false, apk.getName(), c.getString(R.string.install_not_apk)));
                return;
            }
            try {
                PackageInstaller pi = c.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setSize(apk.length());
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                int id = pi.createSession(params);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
                        byte[] buf = new byte[256 * 1024];
                        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    String action = ACTION + "." + id;
                    BroadcastReceiver r = new BroadcastReceiver() {
                        @Override public void onReceive(Context x, Intent i) {
                            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                                // no debería pasar siendo app de sistema; si pasa, que pregunte Android
                                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
                                if (confirm != null) c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                return;
                            }
                            try { c.unregisterReceiver(this); } catch (Exception ignored) {}
                            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                            done.done(st == PackageInstaller.STATUS_SUCCESS, label, msg == null ? "" : msg);
                        }
                    };
                    c.registerReceiver(r, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
                    PendingIntent p = PendingIntent.getBroadcast(c, id, new Intent(action).setPackage(c.getPackageName()),
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                    s.commit(p.getIntentSender());
                }
            } catch (Exception e) {
                Log.w(TAG, "install " + apk, e);
                String m = e.getMessage();
                main.post(() -> done.done(false, label, m == null ? e.toString() : m));
            }
        }, "install").start();
    }

    private Installer() {}
}
