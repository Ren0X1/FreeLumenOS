package com.ren0x.freelumenos;

import android.app.Activity;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Reposo: apaga la lámpara y el sonido sin apagar el proyector, como el "modo altavoz
 * Bluetooth" de fábrica (PrjScreen.set_led_power(3, 0) en closedialog). Este firmware ignora
 * el reposo de Android (goToSleep), así que se hace así.
 *
 * Cualquier tecla del mando devuelve la luz y el sonido. Por seguridad la luz se enciende
 * siempre que esta pantalla deja de estar delante (Home, otra app, un fallo): nunca te quedas
 * con la lámpara apagada y sin forma de volver.
 */
public class StandbyActivity extends Activity {
    private static final String TAG = "FreeLumenStandby";
    private final Handler h = new Handler(Looper.getMainLooper());
    private int savedVolume = -1;
    private boolean dark;
    /** El reposo abierto ahora mismo, para que el botón de encendido lo pueda despertar. */
    private static java.lang.ref.WeakReference<StandbyActivity> current = new java.lang.ref.WeakReference<>(null);

    /** Botón de encendido del mando (llega por RemoteActivity, no como tecla): sale del reposo. */
    static boolean wakeIfActive() {
        StandbyActivity a = current.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) return false;
        a.runOnUiThread(() -> a.wake(true));
        return true;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        View black = new View(this);
        black.setBackgroundColor(0xFF000000);
        setContentView(black);
        current = new java.lang.ref.WeakReference<>(this);
        // si algo falla con la luz apagada, la encendemos antes de que el proceso muera
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            lamp(true);
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        AudioManager am = getSystemService(AudioManager.class);
        savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        // un instante de negro antes de apagar, para que no se vea un parpadeo de la pantalla anterior
        h.postDelayed(() -> { dark = true; lamp(false); }, 400);
    }

    @Override
    protected void onPause() {
        wake(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (current.get() == this) current.clear();
        lamp(true);
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Al soltar la tecla, para que el "soltar" no llegue a la pantalla de detrás
        if (e.getAction() == KeyEvent.ACTION_UP) wake(true);
        return true;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        return true;   // mover el puntero no despierta: el mando-ratón tiembla y lo encendería solo
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) wake(true);
        return true;
    }

    private void wake(boolean finish) {
        h.removeCallbacksAndMessages(null);
        if (dark) lamp(true);
        dark = false;
        if (savedVolume >= 0) {
            getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0);
            savedVolume = -1;
        }
        if (finish && !isFinishing()) finish();
    }

    /** Lámpara del proyector: PrjScreen.set_led_power(3, 1/0). */
    static void lamp(boolean on) {
        try {
            Class.forName("android.os.PrjScreen").getMethod("set_led_power", int.class, int.class).invoke(null, 3, on ? 1 : 0);
        } catch (Throwable t) {
            Log.w(TAG, "set_led_power", t);
        }
    }
}
