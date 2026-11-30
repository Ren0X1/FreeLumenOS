package com.ren0x.freelumenos;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.View;

/**
 * Trapecio manual a pantalla completa. Se dibuja un marco y una cuadrícula que ocupan toda la
 * imagen, así se ve en la pared cómo se deforma. OK cambia de esquina, las flechas la mueven
 * (más rápido si se mantienen pulsadas) y Atrás guarda y cierra.
 */
class KeystoneEditor extends View {
    private static final int[][] CORNERS = {   // índices x, y de cada esquina, en el orden en que se recorren
            {Keystone.LT_X, Keystone.LT_Y}, {Keystone.RT_X, Keystone.RT_Y},
            {Keystone.RB_X, Keystone.RB_Y}, {Keystone.LB_X, Keystone.LB_Y}};
    private static final int[] NAMES = {R.string.corner_lt, R.string.corner_rt, R.string.corner_rb, R.string.corner_lb};

    private final int[] k;
    private int corner;
    private final Runnable onClose;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG), sub = new Paint(Paint.ANTI_ALIAS_FLAG);

    KeystoneEditor(Context c, Runnable onClose) {
        super(c);
        this.onClose = onClose;
        k = Keystone.saved();
        setBackgroundColor(Ui.BG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.px(4));
        line.setColor(Ui.TEXT);
        grid.setColor(0x33FFFFFF);
        grid.setStrokeWidth(Math.max(1, Ui.px(1)));
        title.setTypeface(Ui.font(500));
        title.setTextSize(Ui.px(30));
        title.setColor(Ui.TEXT);
        title.setTextAlign(Paint.Align.CENTER);
        sub.setTypeface(Ui.font(400));
        sub.setTextSize(Ui.px(18));
        sub.setColor(Ui.SUB);
        sub.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), m = Ui.px(3);
        for (int i = 1; i < 8; i++) cv.drawLine(w * i / 8, 0, w * i / 8, h, grid);
        for (int i = 1; i < 6; i++) cv.drawLine(0, h * i / 6, w, h * i / 6, grid);
        cv.drawRect(m, m, w - m, h - m, line);
        float r = Ui.px(70);
        float[][] pos = {{0, 0}, {w, 0}, {w, h}, {0, h}};
        for (int i = 0; i < 4; i++) {
            fill.setColor(i == corner ? Ui.AMBER : 0x55FFFFFF);
            cv.drawArc(new RectF(pos[i][0] - r, pos[i][1] - r, pos[i][0] + r, pos[i][1] + r), 0, 360, true, fill);
        }
        float cy = h / 2;
        cv.drawText(getContext().getString(NAMES[corner]), w / 2, cy - Ui.px(20), title);
        cv.drawText(getContext().getString(R.string.corner_help), w / 2, cy + Ui.px(22), sub);
        int[] c = CORNERS[corner];
        cv.drawText(getContext().getString(R.string.corner_value, k[c[0]], k[c[1]]), w / 2, cy + Ui.px(56), sub);
    }

    boolean onKey(KeyEvent e) {
        // Atrás cierra al SOLTAR la tecla: si cerrara al pulsarla, el "soltar" llegaría luego a la
        // página y movería el foco al menú lateral
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
                Keystone.save(k);
                onClose.run();
            }
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        int step = Math.min(8, 1 + e.getRepeatCount());
        int[] c = CORNERS[corner];
        boolean left = corner == 0 || corner == 3, top = corner == 0 || corner == 1;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() == 0) corner = (corner + 1) % 4;
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(c[0], left ? step : -step, true); break;
            case KeyEvent.KEYCODE_DPAD_LEFT:  move(c[0], left ? -step : step, true); break;
            case KeyEvent.KEYCODE_DPAD_DOWN:  move(c[1], top ? step : -step, false); break;
            case KeyEvent.KEYCODE_DPAD_UP:    move(c[1], top ? -step : step, false); break;
            default:
                return false;
        }
        invalidate();
        return true;
    }

    /** Mueve una coordenada respetando los límites: nunca hacia fuera de la imagen ni cruzando la esquina de enfrente. */
    private void move(int index, int delta, boolean horizontal) {
        int opposite = opposite(index, horizontal);
        int v = Math.max(0, k[index] + delta);
        v = Math.min(v, Keystone.MAX_SPAN - k[opposite]);
        if (v == k[index]) return;
        k[index] = v;
        Hw.setKeystone(getContext(), k);
    }

    /** La coordenada de la otra esquina del mismo lado: en x la de la misma fila, en y la de la misma columna. */
    private static int opposite(int index, boolean horizontal) {
        if (horizontal) {
            switch (index) {
                case Keystone.LT_X: return Keystone.RT_X;
                case Keystone.RT_X: return Keystone.LT_X;
                case Keystone.LB_X: return Keystone.RB_X;
                default: return Keystone.LB_X;
            }
        }
        switch (index) {
            case Keystone.LT_Y: return Keystone.LB_Y;
            case Keystone.LB_Y: return Keystone.LT_Y;
            case Keystone.RT_Y: return Keystone.RB_Y;
            default: return Keystone.RT_Y;
        }
    }
}
