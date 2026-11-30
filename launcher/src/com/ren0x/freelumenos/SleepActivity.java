package com.ren0x.freelumenos;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Aviso del apagado programado: sale encima de lo que estés viendo un minuto antes.
 * OK o Atrás lo cancelan y vuelves a donde estabas; si nadie toca nada, se apaga.
 */
public class SleepActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private long deadline;
    private TextView count;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base));   // idioma de FreeLumenOS, no el de Android
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        deadline = System.currentTimeMillis() + Sys.WARNING_MS;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xB3000000);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Ui.card(Ui.S1, 24));
        card.setPadding(Ui.px(48), Ui.px(40), Ui.px(48), Ui.px(40));
        card.addView(Ui.icon(this, R.drawable.ic_power, 40, Ui.AMBER));
        TextView title = Ui.text(this, getString(R.string.sleep_title), 28, 500, Ui.TEXT);
        title.setPadding(0, Ui.px(18), 0, 0);
        card.addView(title);
        count = Ui.text(this, "", 18, 400, Ui.SUB);
        count.setPadding(0, Ui.px(10), 0, Ui.px(24));
        card.addView(count);
        TextView hint = Ui.text(this, getString(R.string.sleep_cancel_hint), 16, 500, Ui.INK);
        hint.setBackground(Ui.round(Ui.TEXT, 99));
        hint.setPadding(Ui.px(24), Ui.px(12), Ui.px(24), Ui.px(12));
        card.addView(hint);
        root.addView(card, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(root);
        tick();
    }

    private void tick() {
        long left = deadline - System.currentTimeMillis();
        if (left <= 0) {
            Sys.setSleep(this, 0);
            Sys.shutdown(this);
            return;
        }
        count.setText(getString(R.string.sleep_count, (int) Math.ceil(left / 1000.0)));
        h.postDelayed(this::tick, 250);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_UP && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_BACK)) {
            cancel();
            return true;
        }
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_BACK || super.dispatchKeyEvent(e);
    }

    private void cancel() {
        h.removeCallbacksAndMessages(null);
        Sys.setSleep(this, 0);
        finish();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
