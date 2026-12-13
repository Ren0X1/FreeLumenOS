package com.ren0x.freelumenos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Explorador de archivos de FreeLumenOS. Archivos navega el almacenamiento interno; UsbActivity
 * (la misma pantalla, en su propia tarea) navega solo las memorias USB.
 *
 * OK abre (carpeta, foto, vídeo, música o instala el APK), Atrás sube de carpeta, mantener OK
 * o la tecla Menú da las opciones (abrir con otra app, copiar, mover, renombrar, borrar).
 * Copiar y mover funcionan como en un ordenador: se marca el archivo, se va a la carpeta de
 * destino y la primera fila pasa a ser "Pegar aquí".
 */
public class FilesActivity extends ToolActivity {

    /** Un sitio donde guardar cosas: el almacenamiento interno o una memoria USB. */
    private static final class Root {
        File dir;
        String name;
        boolean usb;
    }

    /** Una fila de la lista: un archivo, un sitio, o una acción (Pegar aquí). */
    private static final class Item {
        File file;
        Root root;
        int action;   // 0 = archivo/sitio, 1 = pegar, 2 = cancelar el pegado
    }

    private final List<Item> items = new ArrayList<>();
    private final List<Root> roots = new ArrayList<>();
    private File dir;            // null = lista de sitios
    private Root currentRoot;
    private ListView list;
    private Adapter adapter;
    private TextView empty;
    private ImageView preview;
    private TextView dName, dKind, dInfo;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    // lo que se va a pegar: compartido, para copiar del USB a Archivos y al revés
    private static File clip;
    private static boolean clipMove;
    private boolean usbMode;
    private final List<String> memo = new ArrayList<>();   // posición por carpeta al volver

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // "Abrir con otra app" pasa rutas file:// (no hay FileProvider sin AndroidX)
        android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder().build());
        usbMode = this instanceof UsbActivity;
        title.setText(usbMode ? R.string.usb : R.string.files_title);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 1f));
        FrameLayout listBox = new FrameLayout(this);
        left.addView(listBox, new LinearLayout.LayoutParams(-1, 0, 1f));
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(Ui.px(6));
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setItemsCanFocus(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        listBox.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = Ui.text(this, getString(R.string.files_empty), 18, 400, Ui.DIM);
        empty.setGravity(Gravity.CENTER);
        empty.setVisibility(View.GONE);
        listBox.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        TextView hint = Ui.text(this, getString(R.string.files_hint), 14, 400, Ui.DIM);
        hint.setPadding(Ui.px(4), Ui.px(14), 0, 0);
        left.addView(hint);

        // panel de detalles
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackground(Ui.card(Ui.S1, 22));
        side.setPadding(Ui.px(26), Ui.px(26), Ui.px(26), Ui.px(26));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.px(340), -1);
        sp.leftMargin = Ui.px(28);
        body.addView(side, sp);
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        preview.setBackground(Ui.round(Ui.S2, 14));
        preview.setClipToOutline(true);
        side.addView(preview, new LinearLayout.LayoutParams(-1, Ui.px(170)));
        dName = Ui.text(this, "", 20, 500, Ui.TEXT);
        dName.setSingleLine(false);
        dName.setMaxLines(3);
        dName.setPadding(0, Ui.px(18), 0, 0);
        side.addView(dName);
        dKind = Ui.text(this, "", 15, 500, Ui.AMBER);
        dKind.setPadding(0, Ui.px(8), 0, 0);
        side.addView(dKind);
        dInfo = Ui.text(this, "", 15, 400, Ui.SUB);
        dInfo.setSingleLine(false);
        dInfo.setLineSpacing(Ui.px(6), 1f);
        dInfo.setPadding(0, Ui.px(14), 0, 0);
        side.addView(dInfo);

        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { details(pos); }
            @Override public void onNothingSelected(AdapterView<?> p) { details(-1); }
        });
        list.setOnItemClickListener((p, v, pos, id) -> open(pos));
        list.setOnItemLongClickListener((p, v, pos, id) -> { options(pos); return true; });

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_MEDIA_MOUNTED);
        f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        f.addAction(Intent.ACTION_MEDIA_REMOVED);
        f.addAction(Intent.ACTION_MEDIA_EJECT);
        f.addDataScheme("file");
        if (usbMode) registerReceiver(media, f);

        loadRoots();
        if (roots.isEmpty()) {   // USB sin ninguna memoria puesta: se avisa y no se abre
            toast(getString(R.string.files_no_usb));
            finish();
        } else if (roots.size() == 1) go(roots.get(0), roots.get(0).dir);
        else showRoots();
    }

    @Override
    protected void onDestroy() {
        if (usbMode) try { unregisterReceiver(media); } catch (Exception ignored) {}
        bg.shutdownNow();
        super.onDestroy();
    }

    /** Pendrive puesto o quitado: si estábamos dentro y ya no está, se vuelve atrás o se cierra. */
    private final BroadcastReceiver media = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            main.postDelayed(() -> {
                loadRoots();
                boolean gone = currentRoot != null && !currentRoot.dir.exists();
                if (gone) toast(getString(R.string.files_usb_gone));
                if (roots.isEmpty()) finish();
                else if (dir == null || gone) { if (roots.size() == 1) go(roots.get(0), roots.get(0).dir); else showRoots(); }
            }, 800);
        }
    };

    // ------------------------------------------------------------------ sitios

    private void loadRoots() {
        roots.clear();
        if (!usbMode) {
            Root in = new Root();
            in.dir = Environment.getExternalStorageDirectory();
            in.name = getString(R.string.files_internal);
            roots.add(in);
            return;
        }
        try {
            for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes()) {
                if (!v.isRemovable() || !Environment.MEDIA_MOUNTED.equals(v.getState()) || v.getDirectory() == null) continue;
                Root r = new Root();
                r.dir = v.getDirectory();
                r.name = v.getDescription(this);
                r.usb = true;
                roots.add(r);
            }
        } catch (Exception ignored) {}
    }

    private void showRoots() {
        dir = null;
        currentRoot = null;
        subtitle.setText(R.string.files_roots_sub);
        items.clear();
        for (Root r : roots) {
            Item it = new Item();
            it.root = r;
            it.file = r.dir;
            items.add(it);
        }
        refresh(0);
    }

    // ------------------------------------------------------------------ carpetas

    private void go(Root r, File d) {
        currentRoot = r;
        dir = d;
        String rel = d.getPath().substring(Math.min(d.getPath().length(), r.dir.getPath().length()));
        subtitle.setText(r.name + (rel.isEmpty() ? "" : rel.replace("/", "  ›  ")));
        items.clear();
        if (clip != null) {
            Item paste = new Item();
            paste.action = 1;
            items.add(paste);
            Item cancel = new Item();
            cancel.action = 2;
            items.add(cancel);
        }
        File[] fs = d.listFiles();
        if (fs != null) {
            List<File> files = new ArrayList<>(Arrays.asList(fs));
            // ocultos, y carpetas de sistema de las memorias USB (Android y Windows)
            files.removeIf(x -> x.getName().startsWith(".") || x.getName().equals("LOST.DIR")
                    || x.getName().equals("System Volume Information") || x.getName().equals("$RECYCLE.BIN"));
            Collator col = Collator.getInstance(Locale.getDefault());
            files.sort((a, b2) -> a.isDirectory() != b2.isDirectory() ? (a.isDirectory() ? -1 : 1) : col.compare(a.getName(), b2.getName()));
            for (File x : files) {
                Item it = new Item();
                it.file = x;
                items.add(it);
            }
        }
        empty.setText(fs == null ? R.string.files_no_access : R.string.files_empty);
        empty.setVisibility(fs == null || fs.length == 0 ? View.VISIBLE : View.GONE);
        int pos = 0;
        String back = memo.isEmpty() ? null : memo.get(memo.size() - 1);
        if (back != null && back.startsWith(d.getPath() + "|")) {
            String name = back.substring(back.indexOf('|') + 1);
            memo.remove(memo.size() - 1);
            for (int i = 0; i < items.size(); i++) if (items.get(i).file != null && items.get(i).file.getName().equals(name)) pos = i;
        }
        refresh(pos);
    }

    private void refresh(int pos) {
        adapter.notifyDataSetChanged();
        list.requestFocus();
        list.setSelection(Math.max(0, Math.min(pos, items.size() - 1)));
        details(items.isEmpty() ? -1 : list.getSelectedItemPosition());
    }

    private void up() {
        if (dir == null) { finish(); return; }
        if (currentRoot == null || dir.equals(currentRoot.dir)) {
            if (roots.size() > 1) showRoots(); else finish();
            return;
        }
        File parent = dir.getParentFile();
        memo.add(parent.getPath() + "|" + dir.getName());
        go(currentRoot, parent);
    }

    @Override
    public void onBackPressed() {
        up();
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_MENU && !sheetOpen()) {
            options(list.getSelectedItemPosition());
            return true;
        }
        return super.onKeyDown(k, e);
    }

    // ------------------------------------------------------------------ abrir

    private void open(int pos) {
        if (pos < 0 || pos >= items.size()) return;
        Item it = items.get(pos);
        if (it.action == 1) { paste(); return; }
        if (it.action == 2) { clip = null; go(currentRoot, dir); toast(getString(R.string.files_paste_cancelled)); return; }
        if (it.root != null && dir == null) { go(it.root, it.root.dir); return; }
        File f = it.file;
        if (f.isDirectory()) {
            go(currentRoot, f);
            return;
        }
        String kind = kind(f);
        switch (kind) {
            case "apk": installApk(f); break;
            case "image": case "video": case "audio": media(f, kind); break;
            default: openWith(f);
        }
    }

    /** Fotos, vídeos y música se abren en nuestro visor, con las de la misma carpeta para pasar. */
    private void media(File f, String kind) {
        ArrayList<String> same = new ArrayList<>();
        for (Item it : items) if (it.file != null && it.file.isFile() && kind.equals(kind(it.file))) same.add(it.file.getPath());
        startActivity(new Intent(this, MediaActivity.class)
                .putStringArrayListExtra(MediaActivity.EXTRA_LIST, same)
                .putExtra(MediaActivity.EXTRA_INDEX, Math.max(0, same.indexOf(f.getPath())))
                .putExtra(MediaActivity.EXTRA_KIND, kind));
    }

    private void openWith(File f) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(f).toString()).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(f), mime == null ? "*/*" : mime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, getString(R.string.files_open_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast(getString(R.string.files_no_app));
        }
    }

    private void installApk(File f) {
        busy(getString(R.string.install_title, f.getName()), getString(R.string.install_wait));
        Installer.install(this, f, (ok, label, msg) -> {
            closeSheet();
            if (ok) toast(getString(R.string.install_ok, label));
            else sheet(getString(R.string.install_failed, label), msg, 0,
                    new Option(R.drawable.ic_close, getString(R.string.close), null, () -> {}));
        });
    }

    // ------------------------------------------------------------------ opciones

    private void options(int pos) {
        if (pos < 0 || pos >= items.size() || dir == null) return;
        Item it = items.get(pos);
        if (it.file == null || it.action != 0) return;
        File f = it.file;
        List<Option> o = new ArrayList<>();
        boolean apk = "apk".equals(kind(f));
        o.add(new Option(apk ? R.drawable.ic_add : R.drawable.ic_open, getString(apk ? R.string.files_install : R.string.fav_open), null, () -> open(pos)));
        if (f.isFile() && !apk) o.add(new Option(R.drawable.ic_apps, getString(R.string.files_open_with), null, () -> openWith(f)));
        o.add(new Option(R.drawable.ic_copy, getString(R.string.files_copy), null, () -> mark(f, false)));
        o.add(new Option(R.drawable.ic_move, getString(R.string.files_move), null, () -> mark(f, true)));
        o.add(new Option(R.drawable.ic_rename, getString(R.string.files_rename), null, () -> rename(f)));
        o.add(new Option(R.drawable.ic_remove, getString(R.string.files_delete), null, () -> confirmDelete(f)));
        sheet(f.getName(), null, 0, o.toArray(new Option[0]));
    }

    private void mark(File f, boolean move) {
        clip = f;
        clipMove = move;
        toast(getString(move ? R.string.files_move_hint : R.string.files_copy_hint, f.getName()));
        go(currentRoot, dir);
    }

    private void paste() {
        File src = clip, target = unique(new File(dir, clip.getName()));
        boolean move = clipMove;
        if (src.isDirectory() && (dir.getPath() + "/").startsWith(src.getPath() + "/")) {
            toast(getString(R.string.files_into_itself));
            return;
        }
        clip = null;
        busy(getString(move ? R.string.files_moving : R.string.files_copying, src.getName()), "");
        bg.execute(() -> {
            boolean ok;
            try {
                // mismo disco: renombrar es instantáneo; si no, copiar y borrar
                ok = move && src.renameTo(target);
                if (!ok) {
                    long total = Math.max(1, sizeOf(src));
                    long[] done = {0};
                    copy(src, target, n -> {
                        done[0] += n;
                        int pct = (int) (done[0] * 100 / total);
                        main.post(() -> updateBusy(pct + " %  ·  " + size(done[0]) + " / " + size(total)));
                    });
                    if (move) delete(src);
                    ok = true;
                }
            } catch (Exception e) {
                ok = false;
            }
            boolean res = ok;
            main.post(() -> {
                closeSheet();
                toast(getString(res ? R.string.files_done : R.string.files_failed));
                memo.add(dir.getPath() + "|" + target.getName());
                go(currentRoot, dir);
            });
        });
    }

    private void confirmDelete(File f) {
        sheet(getString(R.string.files_delete_title, f.getName()), getString(R.string.files_delete_msg), 0,
                new Option(R.drawable.ic_close, getString(R.string.cancel), null, () -> {}),
                new Option(R.drawable.ic_remove, getString(R.string.files_delete), null, () -> {
                    int pos = list.getSelectedItemPosition();
                    busy(getString(R.string.files_deleting, f.getName()), "");
                    bg.execute(() -> {
                        boolean ok = delete(f);
                        main.post(() -> {
                            closeSheet();
                            if (!ok) toast(getString(R.string.files_failed));
                            go(currentRoot, dir);
                            list.setSelection(Math.max(0, Math.min(pos, items.size() - 1)));
                        });
                    });
                }));
    }

    private void rename(File f) {
        closeSheet();
        FrameLayout over = new FrameLayout(this);
        over.setBackgroundColor(0xCC000000);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(Ui.S1, 24));
        card.setPadding(Ui.px(36), Ui.px(32), Ui.px(36), Ui.px(36));
        card.addView(Ui.text(this, getString(R.string.files_rename), 26, 500, Ui.TEXT));
        EditText ed = new EditText(this);
        ed.setText(f.getName());
        ed.setSingleLine(true);
        ed.setTextColor(Ui.INK);
        ed.setBackground(Ui.round(Ui.TEXT, 12));
        ed.setPadding(Ui.px(16), Ui.px(12), Ui.px(16), Ui.px(12));
        ed.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.px(20));
        ed.setImeOptions(EditorInfo.IME_ACTION_DONE);
        int dot = f.getName().lastIndexOf('.');
        ed.setSelection(0, dot > 0 && f.isFile() ? dot : f.getName().length());
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(Ui.px(620), -2);
        el.topMargin = Ui.px(20);
        card.addView(ed, el);
        over.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        body.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.addView(over, new FrameLayout.LayoutParams(-1, -1));
        Runnable close = () -> {
            root.removeView(over);
            body.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            list.requestFocus();
        };
        ed.setOnEditorActionListener((v, a, e) -> {
            String name = ed.getText().toString().trim();
            close.run();
            if (!name.isEmpty() && !name.equals(f.getName()) && !name.contains("/")) {
                File to = new File(f.getParentFile(), name);
                if (to.exists() || !f.renameTo(to)) toast(getString(R.string.files_failed));
                else { memo.add(dir.getPath() + "|" + name); go(currentRoot, dir); }
            }
            return true;
        });
        ed.setOnKeyListener((v, k, e) -> {
            if (k == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) { close.run(); return true; }
            return false;
        });
        ed.requestFocus();
        main.postDelayed(() -> getSystemService(InputMethodManager.class).showSoftInput(ed, 0), 200);
    }

    // ------------------------------------------------------------------ detalles

    private int detailToken;

    private void details(int pos) {
        int token = ++detailToken;
        preview.setImageDrawable(null);
        if (pos < 0 || pos >= items.size()) { dName.setText(""); dKind.setText(""); dInfo.setText(""); return; }
        Item it = items.get(pos);
        if (it.action != 0) {
            preview.setImageResource(it.action == 1 ? R.drawable.ic_copy : R.drawable.ic_close);
            preview.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.AMBER));
            dName.setText(it.action == 1 ? getString(R.string.files_paste) : getString(R.string.files_paste_cancel));
            dKind.setText(clip == null ? "" : clip.getName());
            dInfo.setText(clip == null ? "" : getString(clipMove ? R.string.files_paste_move_info : R.string.files_paste_copy_info));
            return;
        }
        File f = it.file;
        preview.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.DIM));
        if (it.root != null && dir == null) {
            preview.setImageResource(it.root.usb ? R.drawable.ic_usb : R.drawable.ic_storage);
            dName.setText(it.root.name);
            dKind.setText(it.root.usb ? getString(R.string.files_kind_usb) : getString(R.string.files_kind_internal));
            try {
                StatFs s = new StatFs(f.getPath());
                dInfo.setText(getString(R.string.files_free, size(s.getAvailableBytes()), size(s.getTotalBytes())));
            } catch (Exception e) { dInfo.setText(""); }
            return;
        }
        String kind = f.isDirectory() ? "folder" : kind(f);
        preview.setImageResource(icon(kind));
        dName.setText(f.getName());
        dKind.setText(kindName(kind));
        String when = DateFormat.getMediumDateFormat(this).format(new Date(f.lastModified())) + "  " + DateFormat.getTimeFormat(this).format(new Date(f.lastModified()));
        if (f.isDirectory()) {
            String[] in = f.list();
            dInfo.setText(getString(R.string.files_items, in == null ? 0 : in.length) + "\n" + when);
        } else {
            dInfo.setText(size(f.length()) + "\n" + when);
        }
        if ("image".equals(kind) || "apk".equals(kind)) {
            bg.execute(() -> {
                android.graphics.drawable.Drawable d = null;
                Bitmap bm = null;
                if ("image".equals(kind)) bm = thumb(f, Ui.px(300));
                else try {
                    android.content.pm.PackageInfo pi = getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                    if (pi != null) {
                        pi.applicationInfo.sourceDir = pi.applicationInfo.publicSourceDir = f.getPath();
                        d = pi.applicationInfo.loadIcon(getPackageManager());
                    }
                } catch (Exception ignored) {}
                Bitmap fb = bm;
                android.graphics.drawable.Drawable fd = d;
                main.post(() -> {
                    if (token != detailToken) return;
                    if (fb != null) { preview.setImageTintList(null); preview.setImageBitmap(fb); }
                    else if (fd != null) { preview.setImageTintList(null); preview.setImageDrawable(fd); }
                });
            });
        }
    }

    static Bitmap thumb(File f, int max) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            while (o.outWidth / (s * 2) >= max && o.outHeight / (s * 2) >= max) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------ tipos

    static String kind(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        String ext = dot < 0 ? "" : n.substring(dot + 1);
        switch (ext) {
            case "apk": case "apks": case "xapk": return "apk".equals(ext) ? "apk" : "file";
            case "jpg": case "jpeg": case "png": case "gif": case "webp": case "bmp": case "heic": case "heif": return "image";
            case "mp4": case "mkv": case "avi": case "mov": case "webm": case "m4v": case "ts": case "m2ts": case "wmv": case "flv": case "3gp": case "mpg": case "mpeg": case "vob": return "video";
            case "mp3": case "m4a": case "aac": case "flac": case "wav": case "ogg": case "opus": case "wma": return "audio";
            case "zip": case "rar": case "7z": case "tar": case "gz": return "archive";
            case "txt": case "pdf": case "doc": case "docx": case "srt": case "ass": case "sub": return "doc";
            default: return "file";
        }
    }

    static int icon(String kind) {
        switch (kind) {
            case "folder": return R.drawable.ic_folder;
            case "image": return R.drawable.ic_picture;
            case "video": return R.drawable.ic_video;
            case "audio": return R.drawable.ic_music;
            case "apk": return R.drawable.ic_android;
            case "archive": return R.drawable.ic_archive;
            default: return R.drawable.ic_file;
        }
    }

    private String kindName(String kind) {
        switch (kind) {
            case "folder": return getString(R.string.kind_folder);
            case "image": return getString(R.string.kind_image);
            case "video": return getString(R.string.kind_video);
            case "audio": return getString(R.string.kind_audio);
            case "apk": return getString(R.string.kind_apk);
            case "archive": return getString(R.string.kind_archive);
            case "doc": return getString(R.string.kind_doc);
            default: return getString(R.string.kind_file);
        }
    }

    // ------------------------------------------------------------------ disco

    interface Progress { void add(long n); }

    static long sizeOf(File f) {
        if (f.isFile()) return f.length();
        long s = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) s += sizeOf(x);
        return s;
    }

    static void copy(File src, File dst, Progress p) throws Exception {
        if (src.isDirectory()) {
            if (!dst.mkdirs() && !dst.isDirectory()) throw new java.io.IOException("mkdir " + dst);
            File[] fs = src.listFiles();
            if (fs != null) for (File x : fs) copy(x, new File(dst, x.getName()), p);
            return;
        }
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[512 * 1024];
            long last = 0, acc = 0;
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                acc += n;
                long now = android.os.SystemClock.uptimeMillis();
                if (now - last > 300) { p.add(acc); acc = 0; last = now; }
            }
            p.add(acc);
        }
        dst.setLastModified(src.lastModified());
    }

    static boolean delete(File f) {
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) delete(x);
        }
        return f.delete() || !f.exists();
    }

    /** "foto.jpg" ya existe → "foto (2).jpg". */
    static File unique(File f) {
        if (!f.exists()) return f;
        String n = f.getName();
        int dot = f.isDirectory() ? -1 : n.lastIndexOf('.');
        String base = dot > 0 ? n.substring(0, dot) : n, ext = dot > 0 ? n.substring(dot) : "";
        for (int i = 2; ; i++) {
            File c = new File(f.getParentFile(), base + " (" + i + ")" + ext);
            if (!c.exists()) return c;
        }
    }

    // ------------------------------------------------------------------ lista

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            Row r = convert instanceof Row ? (Row) convert : new Row(FilesActivity.this);
            r.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, Ui.px(64)));
            Item it = items.get(i);
            if (it.action == 1) {
                r.set(R.drawable.ic_copy, getString(R.string.files_paste), clip == null ? "" : clip.getName(), "");
            } else if (it.action == 2) {
                r.set(R.drawable.ic_close, getString(R.string.files_paste_cancel), null, "");
            } else if (it.root != null && dir == null) {
                String free = "";
                try { free = getString(R.string.files_free_short, size(new StatFs(it.root.dir.getPath()).getAvailableBytes())); } catch (Exception ignored) {}
                r.set(it.root.usb ? R.drawable.ic_usb : R.drawable.ic_storage, it.root.name, null, free);
            } else {
                File f = it.file;
                boolean d = f.isDirectory();
                r.set(icon(d ? "folder" : kind(f)), f.getName(), null, d ? "" : size(f.length()));
            }
            return r;
        }
    }
}
