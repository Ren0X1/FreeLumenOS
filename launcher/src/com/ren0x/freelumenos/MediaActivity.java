package com.ren0x.freelumenos;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.VideoView;
import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Visor de fotos y reproductor de vídeo y música del explorador.
 *
 * Fotos: ← → pasan a la anterior y la siguiente de la carpeta.
 * Vídeo y música: OK pausa, ← → saltan 10 s (manteniendo, más), ↑ ↓ el archivo anterior y el
 * siguiente; al acabar uno sigue con el siguiente. Las teclas multimedia del mando también.
 */
public class MediaActivity extends Activity {
    static final String EXTRA_LIST = "list", EXTRA_INDEX = "index", EXTRA_KIND = "kind";

    private ArrayList<String> files;
    private int index;
    private boolean image;
    private final Handler h = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private ImageView photo;
    private VideoView video;
    private ImageView musicIcon;
    private LinearLayout bar;
    private TextView name, time, state;
    private View progress, progressBg;
    private int seekTarget = -1;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        files = getIntent().getStringArrayListExtra(EXTRA_LIST);
        if (files == null || files.isEmpty()) { finish(); return; }
        index = Math.max(0, Math.min(getIntent().getIntExtra(EXTRA_INDEX, 0), files.size() - 1));
        image = "image".equals(getIntent().getStringExtra(EXTRA_KIND));

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        if (image) {
            photo = new ImageView(this);
            photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            root.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        } else {
            video = new VideoView(this);
            root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            musicIcon = Ui.icon(this, R.drawable.ic_music, 120, Ui.AMBER);   // encima del vídeo, para la música
            root.addView(musicIcon, new FrameLayout.LayoutParams(Ui.px(120), Ui.px(120), Gravity.CENTER));
            video.setOnPreparedListener(mp -> {
                video.start();
                showBar();
            });
            video.setOnCompletionListener(mp -> next(1, true));
            video.setOnErrorListener((mp, what, extra) -> {
                state.setText(R.string.media_cannot_play);
                showBar();
                h.postDelayed(() -> next(1, true), 3000);
                return true;
            });
        }

        // barra inferior: nombre, tiempo y progreso
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xE6000000, 0x00000000}));
        bar.setPadding(Ui.px(56), Ui.px(60), Ui.px(56), Ui.px(36));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.BOTTOM);
        name = Ui.text(this, "", 22, 500, Ui.TEXT);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        state = Ui.text(this, "", 16, 400, Ui.AMBER);
        top.addView(state);
        time = Ui.text(this, "", 16, 400, Ui.SUB);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.leftMargin = Ui.px(20);
        top.addView(time, tl);
        bar.addView(top);
        if (!image) {
            FrameLayout track = new FrameLayout(this);
            progressBg = new View(this);
            progressBg.setBackground(Ui.round(0x40FFFFFF, 3));
            track.addView(progressBg, new FrameLayout.LayoutParams(-1, Ui.px(6), Gravity.CENTER_VERTICAL));
            progress = new View(this);
            progress.setBackground(Ui.round(Ui.AMBER, 3));
            track.addView(progress, new FrameLayout.LayoutParams(0, Ui.px(6), Gravity.CENTER_VERTICAL));
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.px(16));
            pl.topMargin = Ui.px(14);
            bar.addView(track, pl);
        }
        TextView hint = Ui.text(this, getString(image ? R.string.media_hint_photo : R.string.media_hint_player), 14, 400, Ui.DIM);
        hint.setPadding(0, Ui.px(12), 0, 0);
        bar.addView(hint);
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
        load();
    }

    private void load() {
        File f = new File(files.get(index));
        name.setText(f.getName());
        state.setText("");
        time.setText(files.size() > 1 ? (index + 1) + " / " + files.size() : "");
        if (image) {
            photo.setImageDrawable(null);
            int max = Math.max(root.getResources().getDisplayMetrics().widthPixels, 1280);
            new Thread(() -> {
                Bitmap bm = FilesActivity.thumb(f, max);
                h.post(() -> {
                    if (isFinishing()) return;
                    if (bm == null) state.setText(R.string.media_cannot_open);
                    else photo.setImageBitmap(bm);
                });
            }).start();
            showBar();
        } else {
            boolean audio = "audio".equals(FilesActivity.kind(f));
            musicIcon.setVisibility(audio ? View.VISIBLE : View.GONE);
            video.setVideoPath(f.getPath());
            h.removeCallbacks(tick);
            h.post(tick);
        }
    }

    private void next(int dir, boolean auto) {
        int n = index + dir;
        if (n < 0 || n >= files.size()) {
            if (auto && !image) finish();
            return;
        }
        index = n;
        if (video != null) video.stopPlayback();
        load();
    }

    // ------------------------------------------------------------------ barra

    private final Runnable hideBar = () -> {
        if (video == null || video.isPlaying()) bar.animate().alpha(0f).setDuration(300).start();
    };

    private void showBar() {
        bar.animate().cancel();
        bar.setAlpha(1f);
        h.removeCallbacks(hideBar);
        h.postDelayed(hideBar, 4000);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (video == null || isFinishing()) return;
            int dur = video.getDuration(), pos = seekTarget >= 0 ? seekTarget : video.getCurrentPosition();
            if (dur > 0) {
                time.setText(clock(pos) + " / " + clock(dur) + (files.size() > 1 ? "   ·   " + (index + 1) + "/" + files.size() : ""));
                int w = progressBg.getWidth();
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) progress.getLayoutParams();
                lp.width = (int) ((long) w * Math.min(pos, dur) / dur);
                progress.setLayoutParams(lp);
            }
            h.postDelayed(this, 500);
        }
    };

    private static String clock(int ms) {
        int s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ mando

    private final Runnable doSeek = () -> {
        if (seekTarget >= 0 && video != null) video.seekTo(seekTarget);
        seekTarget = -1;
    };

    private void seek(int deltaMs) {
        if (video == null || video.getDuration() <= 0) return;
        int base = seekTarget >= 0 ? seekTarget : video.getCurrentPosition();
        seekTarget = Math.max(0, Math.min(video.getDuration() - 1000, base + deltaMs));
        state.setText(deltaMs > 0 ? "»" : "«");
        h.removeCallbacks(doSeek);
        h.postDelayed(doSeek, 400);   // varias pulsaciones seguidas se juntan en un solo salto
        h.post(tick);
        showBar();
    }

    private void togglePause() {
        if (video == null) return;
        if (video.isPlaying()) { video.pause(); state.setText(R.string.media_paused); }
        else { video.start(); state.setText(""); }
        showBar();
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        int step = e.getRepeatCount() > 10 ? 60000 : e.getRepeatCount() > 3 ? 30000 : 10000;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (image) { if (e.getRepeatCount() == 0) next(-1, false); } else seek(-step);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (image) { if (e.getRepeatCount() == 0) next(1, false); } else seek(step);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                if (e.getRepeatCount() == 0) next(-1, false);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                if (e.getRepeatCount() == 0) next(1, false);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (e.getRepeatCount() == 0) { if (image) showBar(); else togglePause(); }
                return true;
        }
        return super.onKeyDown(k, e);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (video != null && video.isPlaying()) { video.pause(); state.setText(R.string.media_paused); }
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (video != null) video.stopPlayback();
        super.onDestroy();
    }
}
