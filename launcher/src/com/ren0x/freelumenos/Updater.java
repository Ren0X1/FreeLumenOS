package com.ren0x.freelumenos;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Se actualiza solo desde las releases de GitHub (las publica .github/workflows/release.yml).
 *
 * Como somos app de sistema, PackageInstaller instala sin pedir confirmación. La APK solo se
 * instala si su SHA-256 coincide con el "digest" que GitHub calcula para el fichero subido.
 * Comprueba como mucho cada CHECK_EVERY y nunca en segundo plano: solo con el inicio abierto.
 */
final class Updater {
    private static final long CHECK_EVERY = 6L * 60 * 60 * 1000;
    private static final String PREFS = "updater";
    private static boolean running;

    static void maybeCheck(Activity a, boolean force) {
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (running || (!force && now - p.getLong("last", 0) < CHECK_EVERY)) return;
        running = true;
        p.edit().putLong("last", now).apply();
        Context app = Lang.wrap(a.getApplicationContext());   // avisos en el idioma de FreeLumenOS
        if (force) toast(app, app.getString(R.string.update_checking));
        new Thread(() -> {
            try {
                // force = el usuario lo ha pedido en Ajustes: decirle también si no hay nada nuevo
                if (!check(app) && force) toast(app, app.getString(R.string.update_none));
            } catch (Exception e) {
                // sin red, GitHub caído, límite de la API: se reintenta en la próxima ventana
                if (force) toast(app, app.getString(R.string.update_failed));
            } finally {
                running = false;
            }
        }, "updater").start();
    }

    /** true si ha encontrado una versión nueva (y ha intentado instalarla). */
    private static boolean check(Context c) throws Exception {
        String repo = c.getString(R.string.update_repo);
        JSONObject rel = new JSONObject(get("https://api.github.com/repos/" + repo + "/releases/latest"));
        String tag = rel.optString("tag_name", "").replaceFirst("^v", "");
        String mine = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        if (compare(tag, mine) <= 0) return false;

        JSONArray assets = rel.getJSONArray("assets");
        String url = null, sha = null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject as = assets.getJSONObject(i);
            if (as.optString("name").endsWith(".apk")) {
                url = as.optString("browser_download_url");
                sha = as.optString("digest", "").replaceFirst("^sha256:", "");
                break;
            }
        }
        if (url == null || sha.isEmpty()) return false;   // sin huella publicada no se instala nada

        toast(c, c.getString(R.string.update_downloading, tag));
        File apk = new File(c.getCacheDir(), "update.apk");
        String got = download(url, apk);
        if (!got.equalsIgnoreCase(sha)) {
            apk.delete();
            toast(c, c.getString(R.string.update_bad_hash));
            return true;
        }
        toast(c, c.getString(R.string.update_installing, tag));
        install(c, apk);
        return true;
    }

    /** 1.2.3.f4 contra 1.2.10.f0: compara los números uno a uno. */
    static int compare(String a, String b) {
        Matcher ma = Pattern.compile("\\d+").matcher(a), mb = Pattern.compile("\\d+").matcher(b);
        while (true) {
            boolean ha = ma.find(), hb = mb.find();
            if (!ha && !hb) return 0;
            long x = ha ? Long.parseLong(ma.group()) : 0, y = hb ? Long.parseLong(mb.group()) : 0;
            if (x != y) return x < y ? -1 : 1;
        }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "FreeLumenOS-updater");
        h.setRequestProperty("Accept", "application/vnd.github+json");
        h.setInstanceFollowRedirects(true);
        return h;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }

    /** Descarga y devuelve el SHA-256 en hexadecimal. */
    private static String download(String url, File dest) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                md.update(buf, 0, n);
            }
        } finally {
            h.disconnect();
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : md.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    private static void install(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent done = new Intent("com.ren0x.freelumenos.UPDATE_DONE").setPackage(c.getPackageName());
            PendingIntent pend = PendingIntent.getBroadcast(c, id, done, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            // Al instalarse, Android cierra este proceso y el inicio vuelve con la versión nueva.
            s.commit(pend.getIntentSender());
        }
    }

    private static void toast(Context c, String msg) {
        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c, msg, Toast.LENGTH_LONG).show());
    }

    private Updater() {}
}
