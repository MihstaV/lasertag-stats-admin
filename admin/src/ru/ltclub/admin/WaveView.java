package ru.ltclub.admin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import ru.ltclub.common.Ui;
import ru.ltclub.common.Widgets;

/** Waveform of a rifle sound with a selection made by dragging a finger across it. */
public class WaveView extends View {
    public byte[] pcm = new byte[0];
    public int selA = -1, selB = -1; // samples, selA <= selB when set
    public Runnable onChange;
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG), sel = new Paint(), grid = new Paint(), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private int down = -1;

    public WaveView(Context c) {
        super(c);
        d = Ui.density(c);
        wave.setColor(0xFFDDE3E6);
        wave.setStrokeWidth(Math.max(1, d));
        sel.setColor((Widgets.ORANGE & 0x00FFFFFF) | 0x66000000);
        grid.setColor(0xFF3A4247);
        text.setColor(0xFF9AA3A8);
        text.setTextSize(10 * d);
    }

    public void set(byte[] p) {
        pcm = p == null ? new byte[0] : p;
        selA = selB = -1;
        invalidate();
    }

    public boolean hasSelection() {
        return selA >= 0 && selB - selA > 50;
    }

    private int sampleAt(float x) {
        if (pcm.length == 0) return 0;
        return (int) Math.max(0, Math.min(pcm.length, (long) x * pcm.length / Math.max(1, getWidth())));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int s = sampleAt(e.getX());
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                down = s;
                selA = selB = s;
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (down < 0) break;
                selA = Math.min(down, s);
                selB = Math.max(down, s);
                if (e.getAction() == MotionEvent.ACTION_UP) {
                    down = -1;
                    if (selB - selA <= 50) selA = selB = -1; // a tap clears the selection
                    if (onChange != null) onChange.run();
                }
                break;
            default:
                break;
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(0xFF262B2F);
        float mid = h / 2f;
        c.drawLine(0, mid, w, mid, grid);
        if (pcm.length == 0) {
            c.drawText("пусто", 8 * d, mid - 4 * d, text);
            return;
        }
        // half-second ticks
        int halfSec = SoundLib.RATE / 2;
        for (int t = halfSec, k = 1; t < pcm.length; t += halfSec, k++) {
            float x = (float) t * w / pcm.length;
            c.drawLine(x, 0, x, h, grid);
            if (k % 2 == 0) c.drawText((k / 2) + " с", x + 2 * d, 11 * d, text);
        }
        if (selA >= 0 && selB > selA) {
            float xa = (float) selA * w / pcm.length, xb = (float) selB * w / pcm.length;
            c.drawRect(xa, 0, xb, h, sel);
        }
        for (int x = 0; x < w; x++) {
            int a = (int) ((long) x * pcm.length / w), b = (int) ((long) (x + 1) * pcm.length / w);
            int lo = 255, hi = 0;
            for (int i = a; i < Math.max(a + 1, b) && i < pcm.length; i++) {
                int v = pcm[i] & 0xFF;
                if (v < lo) lo = v;
                if (v > hi) hi = v;
            }
            float y1 = mid - (hi - 128) / 128f * (mid - 2), y2 = mid - (lo - 128) / 128f * (mid - 2);
            c.drawLine(x, y1, x, Math.max(y2, y1 + 1), wave);
        }
    }
}
