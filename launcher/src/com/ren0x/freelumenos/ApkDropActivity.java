package com.ren0x.freelumenos;

import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Subir APK: un QR con la dirección de una página web que sirve el propio proyector. Desde el
 * móvil (en la misma Wi-Fi) se elige el APK, viaja por la red local y se instala solo.
 * El servidor solo vive mientras esta pantalla está abierta.
 */
public class ApkDropActivity extends ToolActivity implements DropServer.Listener {
    private final Handler main = new Handler(Looper.getMainLooper());
    private DropServer server;
    private LinearLayout log;
    private TextView current;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        title.setText(R.string.drop_title);
        subtitle.setText(R.string.drop_sub);

        LinearLayout qrCard = new LinearLayout(this);
        qrCard.setOrientation(LinearLayout.VERTICAL);
        qrCard.setGravity(Gravity.CENTER_HORIZONTAL);
        qrCard.setBackground(Ui.card(Ui.S1, 22));
        qrCard.setPadding(Ui.px(26), Ui.px(26), Ui.px(26), Ui.px(22));
        body.addView(qrCard, new LinearLayout.LayoutParams(Ui.px(420), -1));
        ImageView qr = new ImageView(this);
        qr.setBackground(Ui.round(0xFFFFFFFF, 16));
        qr.setClipToOutline(true);
        qrCard.addView(qr, new LinearLayout.LayoutParams(Ui.px(340), Ui.px(340)));
        TextView url = Ui.text(this, "", 17, 500, Ui.TEXT);
        url.setGravity(Gravity.CENTER);
        url.setPadding(0, Ui.px(18), 0, 0);
        qrCard.addView(url, new LinearLayout.LayoutParams(-1, -2));
        TextView same = Ui.text(this, "", 14, 400, Ui.SUB);
        same.setGravity(Gravity.CENTER);
        same.setPadding(0, Ui.px(8), 0, 0);
        qrCard.addView(same, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 1f);
        rp.leftMargin = Ui.px(40);
        body.addView(right, rp);
        int[] steps = {R.string.drop_step1, R.string.drop_step2, R.string.drop_step3};
        for (int i = 0; i < steps.length; i++) {
            LinearLayout s = new LinearLayout(this);
            s.setGravity(Gravity.CENTER_VERTICAL);
            s.setPadding(0, Ui.px(i == 0 ? 0 : 14), 0, 0);
            TextView n = Ui.text(this, String.valueOf(i + 1), 18, 600, Ui.INK);
            n.setGravity(Gravity.CENTER);
            n.setBackground(Ui.round(Ui.AMBER, 18));
            s.addView(n, new LinearLayout.LayoutParams(Ui.px(36), Ui.px(36)));
            TextView t = Ui.text(this, getString(steps[i]), 19, 400, Ui.TEXT);
            t.setPadding(Ui.px(16), 0, 0, 0);
            s.addView(t);
            right.addView(s);
        }
        current = Ui.text(this, getString(R.string.drop_waiting), 18, 500, Ui.AMBER);
        current.setPadding(0, Ui.px(34), 0, 0);
        right.addView(current);
        log = new LinearLayout(this);
        log.setOrientation(LinearLayout.VERTICAL);
        log.setPadding(0, Ui.px(10), 0, 0);
        right.addView(log);

        String ip = ip();
        if (ip == null) {
            url.setText(R.string.drop_no_wifi);
            same.setText("");
            return;
        }
        server = new DropServer(new File(getCacheDir(), "drop"), page(), this);
        try {
            server.start();
        } catch (Exception e) {
            url.setText(getString(R.string.drop_error, String.valueOf(e.getMessage())));
            server = null;
            return;
        }
        String address = "http://" + ip + ":" + DropServer.PORT + "/" + server.token;
        url.setText(address.replace("http://", ""));
        same.setText(R.string.drop_same_wifi);
        qr.setImageBitmap(Qr.encode(address).bitmap(Ui.px(340)));
    }

    @Override
    protected void onDestroy() {
        if (server != null) server.stop();
        File[] left = new File(getCacheDir(), "drop").listFiles();
        if (left != null) for (File f : left) f.delete();
        super.onDestroy();
    }

    private String page() {
        try (InputStream in = getAssets().open("drop.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "FreeLumenOS";
        }
    }

    private String ip() {
        try {
            int ip = getSystemService(WifiManager.class).getConnectionInfo().getIpAddress();
            if (ip == 0) return null;
            return (ip & 0xff) + "." + (ip >> 8 & 0xff) + "." + (ip >> 16 & 0xff) + "." + (ip >> 24 & 0xff);
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ DropServer.Listener

    @Override
    public void progress(String name, long done, long total) {
        int pct = (int) (done * 100 / Math.max(1, total));
        main.post(() -> current.setText(getString(R.string.drop_receiving, name, pct)));
    }

    @Override
    public void received(File apk, String name) {
        main.post(() -> {
            current.setText(getString(R.string.drop_installing, name));
            Installer.install(this, apk, (ok, label, msg) -> {
                apk.delete();
                if (server != null) server.setStatus("done", name, label, ok ? "ok" : (msg == null || msg.isEmpty() || "ok".equals(msg) ? "error" : msg));
                current.setText(R.string.drop_waiting);
                TextView line = Ui.text(this, (ok ? "✓  " + getString(R.string.install_ok, label) : "✗  " + getString(R.string.install_failed, label)), 17, 400, ok ? Ui.GREEN : 0xFFFF7B72);
                line.setPadding(0, Ui.px(10), 0, 0);
                log.addView(line, 0);
                if (log.getChildCount() > 6) log.removeViewAt(log.getChildCount() - 1);
            });
        });
    }
}
