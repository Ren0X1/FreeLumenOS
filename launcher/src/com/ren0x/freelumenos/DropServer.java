package com.ren0x.freelumenos;

import android.util.Log;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Servidor web mínimo de Subir APK. Solo existe mientras la pantalla está abierta, solo
 * contesta en la ruta secreta del QR (/codigo) y solo acepta APKs:
 *
 *   GET  /codigo          la página del móvil (elegir APK, barra de progreso, resultado)
 *   POST /codigo/upload   el APK tal cual en el cuerpo (cabecera X-Name con su nombre)
 *   GET  /codigo/status   estado de la última subida, en JSON, para que la página lo siga
 */
final class DropServer {
    interface Listener {
        /** Llamado desde el hilo del servidor. */
        void received(File apk, String name);

        void progress(String name, long done, long total);
    }

    static final int PORT = 8088;
    private static final long MAX = 4L << 30;   // 4 GB
    private static final String TAG = "FreeLumenDrop";

    final String token;
    private final File dir;
    private final String page;
    private final Listener listener;
    private ServerSocket server;
    private volatile String status = "{\"state\":\"idle\"}";

    DropServer(File dir, String page, Listener listener) {
        this.dir = dir;
        this.page = page;
        this.listener = listener;
        String abc = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < 6; i++) t.append(abc.charAt(r.nextInt(abc.length())));
        token = t.toString();
    }

    void start() throws IOException {
        server = new ServerSocket(PORT, 8, (InetAddress) null);
        server.setReuseAddress(true);
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try {
                    Socket s = server.accept();
                    new Thread(() -> handle(s), "drop-client").start();
                } catch (IOException e) {
                    if (!server.isClosed()) Log.w(TAG, "accept", e);
                }
            }
        }, "drop-server");
        t.start();
    }

    void stop() {
        try { if (server != null) server.close(); } catch (IOException ignored) {}
    }

    /** La página sigue el estado con esto: installing, done (ok, label, message). */
    void setStatus(String state, String name, String label, String message) {
        status = "{\"state\":\"" + state + "\",\"name\":\"" + json(name) + "\",\"label\":\"" + json(label) + "\",\"message\":\"" + json(message) + "\"}";
    }

    private static String json(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ HTTP

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(60000);
            InputStream in = sock.getInputStream();
            OutputStream out = new BufferedOutputStream(sock.getOutputStream());
            String request = line(in);
            if (request == null) return;
            Map<String, String> headers = new HashMap<>();
            for (String l; (l = line(in)) != null && !l.isEmpty(); ) {
                int c = l.indexOf(':');
                if (c > 0) headers.put(l.substring(0, c).trim().toLowerCase(Locale.ROOT), l.substring(c + 1).trim());
            }
            String[] parts = request.split(" ");
            if (parts.length < 2) { reply(out, 400, "text/plain", "bad request"); return; }
            String method = parts[0], path = parts[1].split("\\?")[0];
            String base = "/" + token;
            if ("GET".equals(method) && (path.equals(base) || path.equals(base + "/"))) {
                reply(out, 200, "text/html; charset=utf-8", page.replace("@@TOKEN@@", token));
            } else if ("GET".equals(method) && path.equals(base + "/status")) {
                reply(out, 200, "application/json", status);
            } else if ("POST".equals(method) && path.equals(base + "/upload")) {
                upload(in, out, headers);
            } else {
                reply(out, 404, "text/plain", "not found");
            }
        } catch (Exception e) {
            Log.w(TAG, "client", e);
        }
    }

    private void upload(InputStream in, OutputStream out, Map<String, String> headers) throws IOException {
        long len;
        try { len = Long.parseLong(headers.getOrDefault("content-length", "-1")); } catch (NumberFormatException e) { len = -1; }
        String name = URLDecoder.decode(headers.getOrDefault("x-name", "app.apk"), "UTF-8").replaceAll("[/\\\\:*?\"<>|]", "_");
        if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")) { reply(out, 415, "application/json", "{\"error\":\"not_apk\"}"); return; }
        if (len <= 0 || len > MAX) { reply(out, 413, "application/json", "{\"error\":\"size\"}"); return; }
        dir.mkdirs();
        File f = new File(dir, System.currentTimeMillis() + ".apk");
        setStatus("receiving", name, "", "");
        byte[] buf = new byte[256 * 1024];
        long done = 0, last = 0;
        try (OutputStream fo = new FileOutputStream(f)) {
            while (done < len) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, len - done));
                if (n < 0) break;
                if (done == 0 && (n < 2 || buf[0] != 'P' || buf[1] != 'K')) {   // un APK es un ZIP
                    fo.close();
                    f.delete();
                    setStatus("done", name, "", "not_apk");
                    reply(out, 415, "application/json", "{\"error\":\"not_apk\"}");
                    return;
                }
                fo.write(buf, 0, n);
                done += n;
                long now = android.os.SystemClock.uptimeMillis();
                if (now - last > 250) { listener.progress(name, done, len); last = now; }
            }
        }
        if (done < len) {
            f.delete();
            setStatus("done", name, "", "incomplete");
            return;
        }
        listener.progress(name, len, len);
        setStatus("installing", name, "", "");
        reply(out, 200, "application/json", "{\"ok\":true}");
        listener.received(f, name);
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) != -1; ) {
            if (c == '\n') return b.toString();
            if (c != '\r') b.append((char) c);
            if (b.length() > 8192) return null;
        }
        return b.length() == 0 ? null : b.toString();
    }

    private static void reply(OutputStream out, int code, String type, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " OK\r\nContent-Type: " + type + "\r\nContent-Length: " + data.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.flush();
    }
}
