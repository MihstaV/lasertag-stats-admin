package ru.ltclub.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

/** Custom drawn widgets in the style of the official LaserWar app. */
public final class Widgets {
    private Widgets() {}

    public static final int GREEN = 0xFFA2C33E;
    public static final int GREEN_DARK = 0xFF7E9A2B;
    public static final int ORANGE = 0xFFE75735;
    public static final int ORANGE_DARK = 0xFFB8432A;
    public static final int ROW = 0xFF353B40;
    public static final int ROW_LINE = 0xFF41484D;
    public static final int CIRCLE = 0xFF262B2F;
    public static final int ON = 0xFF1E9E68;
    public static final int ON_KNOB = 0xFF165E42;

    // ------------------------------------------------------------ buttons

    private static android.graphics.drawable.Drawable flat(int color, int bottom, float density) {
        GradientDrawable base = new GradientDrawable();
        base.setColor(bottom);
        GradientDrawable top = new GradientDrawable();
        top.setColor(color);
        LayerDrawable ld = new LayerDrawable(new android.graphics.drawable.Drawable[]{base, top});
        ld.setLayerInset(1, 0, 0, 0, (int) (4 * density));
        return ld;
    }

    public static TextView button(Context c, String text, int color, int dark, View.OnClickListener l) {
        TextView b = new TextView(c);
        b.setText(text.toUpperCase());
        b.setTextColor(0xFFFFFFFF);
        Ui.size(b, 14);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        float d = Ui.density(c);
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, flat(dark, dark, d));
        sl.addState(new int[]{}, flat(color, dark, d));
        b.setBackground(sl);
        int ph = (int) (14 * d), pv = (int) (7 * d);
        b.setPadding(ph, pv, ph, pv + (int) (4 * d));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    public static TextView green(Context c, String text, View.OnClickListener l) {
        return button(c, text, GREEN, GREEN_DARK, l);
    }

    public static TextView orange(Context c, String text, View.OnClickListener l) {
        return button(c, text, ORANGE, ORANGE_DARK, l);
    }

    // ------------------------------------------------------------ check circle

    public static class CheckCircle extends View {
        private boolean checked;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public CheckCircle(Context c) {
            super(c);
        }

        public void setChecked(boolean v) { checked = v; invalidate(); }
        public boolean isChecked() { return checked; }

        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(CIRCLE);
            cv.drawCircle(w / 2, h / 2, r, p);
            if (checked) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.16f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(0xFFDDDDDD);
                Path path = new Path();
                path.moveTo(w / 2 - r * 0.45f, h / 2);
                path.lineTo(w / 2 - r * 0.1f, h / 2 + r * 0.33f);
                path.lineTo(w / 2 + r * 0.48f, h / 2 - r * 0.32f);
                cv.drawPath(path, p);
            }
        }
    }

    // ------------------------------------------------------------ ON/OFF pill

    public static class Toggle extends View {
        private boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        public Runnable onChange;

        public Toggle(Context c) {
            super(c);
            setClickable(true);
            setOnClickListener(new OnClickListener() {
                public void onClick(View v) {
                    on = !on;
                    invalidate();
                    if (onChange != null) onChange.run();
                }
            });
        }

        public void setOn(boolean v) { on = v; invalidate(); }
        public boolean isOn() { return on; }

        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), s = h * 0.06f;
            RectF r = new RectF(s, s, w - s, h - s);
            float rad = (h - 2 * s) / 2;
            p.setTextSize(h * 0.5f);
            p.setTextAlign(Paint.Align.CENTER);
            if (on) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(ON);
                cv.drawRoundRect(r, rad, rad, p);
                p.setColor(ON_KNOB);
                cv.drawCircle(w - s - rad, h / 2, rad * 0.78f, p);
                p.setColor(0xFFFFFFFF);
                if (fits("ON", w, rad)) cv.drawText("ON", (w - 2 * rad) / 2 + s, h / 2 + h * 0.18f, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(s * 1.6f);
                p.setColor(ORANGE);
                cv.drawRoundRect(r, rad, rad, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(s + rad, h / 2, rad * 0.72f, p);
                if (fits("OFF", w, rad)) cv.drawText("OFF", (w + 2 * rad) / 2, h / 2 + h * 0.18f, p);
            }
        }

        /** In a narrow cell the pill shows only colour and knob — clipped letters are worse than none. */
        private boolean fits(String t, float w, float rad) {
            return p.measureText(t) + 2 * rad + rad * 0.6f <= w;
        }
    }

    // ------------------------------------------------------------ team rating ring

    public static class Ring extends View {
        public double[] values = new double[0];
        public int[] colors = new int[0];
        public String center = "";
        public int centerColor = ORANGE;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public Ring(Context c) { super(c); }

        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), sw = Math.min(w, h) * 0.06f;
            RectF r = new RectF(sw, sw, w - sw, h - sw);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(sw);
            double sum = 0;
            for (double v : values) sum += Math.max(0, v);
            if (sum <= 0) {
                p.setColor(ROW_LINE);
                cv.drawArc(r, 0, 360, false, p);
            } else {
                float start = -90;
                for (int i = 0; i < values.length; i++) {
                    float sweep = (float) (360 * Math.max(0, values[i]) / sum);
                    p.setColor(colors[i]);
                    cv.drawArc(r, start, sweep, false, p);
                    start += sweep;
                }
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(centerColor);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(w, h) * 0.2f);
            cv.drawText(center, w / 2, h / 2 + p.getTextSize() * 0.35f, p);
        }
    }

    // ------------------------------------------------------------ line icons

    public static final int I_SLIDERS = 1, I_CLIP = 2, I_PIE = 3, I_PERSON = 4, I_NOTE = 5, I_DOTS = 6,
            I_SHARE = 7, I_BACK = 8, I_SUN = 9, I_SHIELD = 10, I_STAR = 11, I_FIST = 12, I_BULLETS = 13,
            I_BOMB = 14, I_SCOPE = 15, I_LOGO = 16, I_PENCIL = 17, I_TRASH = 18, I_SEARCH = 19, I_PLAY = 20, I_STOP = 21;

    public static class Icon extends View {
        private int kind;
        private int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public Icon(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            this.color = color;
        }

        public void setColor(int c) { color = c; invalidate(); }

        public void setKind(int k) {
            if (k != kind) { kind = k; invalidate(); }
        }

        protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight());
            cv.save();
            cv.translate((getWidth() - s) / 2, (getHeight() - s) / 2);
            cv.scale(s / 48f, s / 48f);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            switch (kind) {
                case I_SLIDERS:
                    for (int i = 0; i < 3; i++) {
                        float y = 12 + i * 12;
                        cv.drawLine(6, y, 42, y, p);
                        float x = i == 1 ? 30 : 16;
                        p.setStyle(Paint.Style.FILL);
                        p.setColor(Ui.MENU);
                        cv.drawCircle(x, y, 4, p);
                        p.setColor(color);
                        p.setStyle(Paint.Style.STROKE);
                        cv.drawCircle(x, y, 4, p);
                    }
                    break;
                case I_CLIP:
                    path.moveTo(30, 14);
                    path.lineTo(16, 30);
                    path.quadTo(12, 36, 17, 39);
                    path.quadTo(21, 42, 26, 37);
                    path.lineTo(38, 22);
                    path.quadTo(44, 14, 37, 9);
                    path.quadTo(31, 5, 25, 12);
                    path.lineTo(12, 28);
                    cv.drawPath(path, p);
                    break;
                case I_PIE:
                    cv.drawArc(new RectF(6, 8, 40, 42), -60, 330, false, p);
                    path.moveTo(23, 25);
                    path.lineTo(23, 8);
                    path.moveTo(23, 25);
                    path.lineTo(39, 18);
                    cv.drawPath(path, p);
                    cv.drawArc(new RectF(14, 4, 46, 36), -90, 67, true, p);
                    break;
                case I_PERSON:
                    cv.drawCircle(24, 16, 8, p);
                    path.moveTo(8, 42);
                    path.quadTo(10, 28, 24, 28);
                    path.quadTo(38, 28, 40, 42);
                    path.close();
                    cv.drawPath(path, p);
                    break;
                case I_NOTE:
                    cv.drawCircle(14, 36, 5, p);
                    cv.drawCircle(34, 32, 5, p);
                    path.moveTo(19, 36);
                    path.lineTo(19, 10);
                    path.lineTo(39, 6);
                    path.lineTo(39, 32);
                    path.moveTo(19, 16);
                    path.lineTo(39, 12);
                    cv.drawPath(path, p);
                    break;
                case I_PLAY:
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(15, 9);
                    path.lineTo(39, 24);
                    path.lineTo(15, 39);
                    path.close();
                    cv.drawPath(path, p);
                    break;
                case I_STOP:
                    p.setStyle(Paint.Style.FILL);
                    cv.drawRect(12, 12, 36, 36, p);
                    break;
                case I_DOTS:
                    for (int r = 0; r < 2; r++) for (int i = 0; i < 3; i++) cv.drawCircle(12 + i * 12, 18 + r * 12, 3.5f, p);
                    break;
                case I_SHARE:
                    cv.drawCircle(36, 10, 5, p);
                    cv.drawCircle(12, 24, 5, p);
                    cv.drawCircle(36, 38, 5, p);
                    cv.drawLine(16.5f, 21.5f, 31.5f, 12.5f, p);
                    cv.drawLine(16.5f, 26.5f, 31.5f, 35.5f, p);
                    break;
                case I_BACK:
                    path.moveTo(30, 8);
                    path.lineTo(14, 24);
                    path.lineTo(30, 40);
                    cv.drawPath(path, p);
                    break;
                case I_SUN:
                    cv.drawCircle(24, 24, 8, p);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI * i / 4;
                        cv.drawLine((float) (24 + 12 * Math.cos(a)), (float) (24 + 12 * Math.sin(a)),
                                (float) (24 + 17 * Math.cos(a)), (float) (24 + 17 * Math.sin(a)), p);
                    }
                    break;
                case I_SHIELD:
                    path.moveTo(24, 5);
                    path.lineTo(39, 11);
                    path.quadTo(39, 33, 24, 43);
                    path.quadTo(9, 33, 9, 11);
                    path.close();
                    cv.drawPath(path, p);
                    star(cv, 24, 22, 7, p);
                    break;
                case I_STAR:
                    star(cv, 24, 25, 15, p);
                    cv.drawArc(new RectF(4, 6, 44, 46), 100, 70, false, p);
                    cv.drawArc(new RectF(4, 6, 44, 46), 10, 70, false, p);
                    break;
                case I_FIST:
                    cv.drawRoundRect(new RectF(14, 16, 34, 36), 4, 4, p);
                    for (int i = 0; i < 3; i++) cv.drawLine(19 + i * 5, 16, 19 + i * 5, 24, p);
                    cv.drawLine(6, 6, 12, 12, p);
                    cv.drawLine(42, 6, 36, 12, p);
                    cv.drawLine(6, 42, 12, 36, p);
                    cv.drawLine(42, 42, 36, 36, p);
                    break;
                case I_BULLETS:
                    for (int i = 0; i < 4; i++) {
                        float x = 10 + i * 9;
                        cv.drawRoundRect(new RectF(x, 14 - i, x + 5, 40 - i), 2.5f, 2.5f, p);
                    }
                    break;
                case I_BOMB:
                    cv.drawCircle(22, 28, 13, p);
                    path.moveTo(31, 19);
                    path.quadTo(36, 10, 42, 8);
                    cv.drawPath(path, p);
                    break;
                case I_SCOPE:
                    cv.drawCircle(24, 24, 15, p);
                    cv.drawCircle(24, 24, 6, p);
                    cv.drawLine(24, 3, 24, 14, p);
                    cv.drawLine(24, 34, 24, 45, p);
                    cv.drawLine(3, 24, 14, 24, p);
                    cv.drawLine(34, 24, 45, 24, p);
                    break;
                case I_LOGO:
                    p.setStrokeWidth(3.4f);
                    cv.drawCircle(24, 24, 14, p);
                    cv.drawLine(24, 4, 24, 16, p);
                    cv.drawLine(24, 32, 24, 44, p);
                    cv.drawLine(4, 24, 16, 24, p);
                    cv.drawLine(32, 24, 44, 24, p);
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(24, 24, 3, p);
                    break;
                case I_PENCIL:
                    path.moveTo(10, 38);
                    path.lineTo(12, 30);
                    path.lineTo(32, 10);
                    path.lineTo(38, 16);
                    path.lineTo(18, 36);
                    path.close();
                    cv.drawPath(path, p);
                    cv.drawLine(8, 42, 40, 42, p);
                    break;
                case I_TRASH:
                    cv.drawRect(13, 14, 35, 42, p);
                    cv.drawLine(8, 14, 40, 14, p);
                    cv.drawRect(19, 7, 29, 14, p);
                    cv.drawLine(21, 20, 21, 36, p);
                    cv.drawLine(27, 20, 27, 36, p);
                    break;
                case I_SEARCH:
                    cv.drawCircle(21, 21, 12, p);
                    cv.drawLine(30, 30, 41, 41, p);
                    break;
                default:
                    break;
            }
            cv.restore();
        }

        private static void star(Canvas cv, float cx, float cy, float r, Paint p) {
            Path s = new Path();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + Math.PI * i / 5;
                float rr = i % 2 == 0 ? r : r * 0.45f;
                float x = (float) (cx + rr * Math.cos(a)), y = (float) (cy + rr * Math.sin(a));
                if (i == 0) s.moveTo(x, y); else s.lineTo(x, y);
            }
            s.close();
            cv.drawPath(s, p);
        }
    }

    // ------------------------------------------------------------ activity timeline with round boundaries

    public interface TimelineListener {
        void onTap(long gTime, int boundaryIndex); // boundaryIndex = -1 if no boundary near the tap
        void onMove(int boundaryIndex, long gTime); // a boundary dragged to a new place
    }

    public static class Timeline extends View {
        public int[] perMinute = new int[0];
        public long minG;
        public long[] bounds = new long[0];
        public boolean[] enabled = new boolean[0];
        public boolean[] manual = new boolean[0];
        public long[] windows = new long[0]; // fight windows of the rounds: from, to, from, to…
        public TimelineListener listener;
        public long clockG = Long.MIN_VALUE; // moment with known wall-clock time
        public int clockMinutes = -1;
        public boolean relativeToStart; // no wall clock: show time from the game start (clockG), "-0:05" before it
        /** The part of the game shown (zoom): from, length, ms; viewSpan 0 — the whole game. */
        public long viewFrom, viewSpan;
        /** Called when the part shown changes, to keep it when the scale is built again. */
        public Runnable onView;
        /** The shortest part that can be shown: two minutes across the screen. */
        static final long MIN_SPAN_MS = 120_000;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private int drag = -1;          // boundary being dragged
        private float dragX, downX, lastX;
        private boolean moved, panning, multi;
        private final android.view.ScaleGestureDetector scale;

        public String label(long g) {
            if (relativeToStart && clockG != Long.MIN_VALUE) {
                long m = Math.round((g - clockG) / 60000.0);
                String sign = m < 0 ? "-" : "";
                m = Math.abs(m);
                return sign + m / 60 + ":" + (m % 60 < 10 ? "0" : "") + m % 60;
            }
            if (clockMinutes >= 0 && clockG != Long.MIN_VALUE) {
                long m = clockMinutes + Math.round((g - clockG) / 60000.0);
                m = ((m % 1440) + 1440) % 1440;
                return m / 60 + ":" + (m % 60 < 10 ? "0" : "") + m % 60;
            }
            long m = Math.max(0, (g - minG) / 60000);
            return m / 60 + ":" + (m % 60 < 10 ? "0" : "") + m % 60;
        }

        /** The same to the second: where a dragged boundary will stand. */
        public String labelSec(long g) {
            long ms;
            if (relativeToStart && clockG != Long.MIN_VALUE) ms = g - clockG;
            else if (clockMinutes >= 0 && clockG != Long.MIN_VALUE) ms = ((clockMinutes * 60000L + g - clockG) % 86400000L + 86400000L) % 86400000L;
            else ms = Math.max(0, g - minG);
            String sign = ms < 0 ? "-" : "";
            long sec = Math.abs(ms) / 1000;
            return sign + sec / 3600 + ":" + (sec / 60 % 60 < 10 ? "0" : "") + sec / 60 % 60 + ":" + (sec % 60 < 10 ? "0" : "") + sec % 60;
        }

        public Timeline(Context c) {
            super(c);
            d = Ui.density(c);
            // two fingers: spread or pinch to zoom, move to shift the part shown
            scale = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                public boolean onScale(android.view.ScaleGestureDetector det) {
                    zoom(det.getScaleFactor(), det.getFocusX());
                    return true;
                }
            });
            // tap: a menu for the boundary or the place; press on a boundary and drag: move it; drag elsewhere: shift
            setOnTouchListener(new OnTouchListener() {
                public boolean onTouch(View v, android.view.MotionEvent ev) {
                    if (perMinute.length == 0 || listener == null) return true;
                    scale.onTouchEvent(ev);
                    float x = Math.max(left(), Math.min(right(), ev.getX()));
                    switch (ev.getActionMasked()) {
                        case android.view.MotionEvent.ACTION_DOWN:
                            drag = nearest(x);
                            downX = x;
                            dragX = x;
                            lastX = ev.getX();
                            moved = false;
                            panning = false;
                            multi = false;
                            getParent().requestDisallowInterceptTouchEvent(true);
                            break;
                        case android.view.MotionEvent.ACTION_POINTER_DOWN:
                            // a second finger: zoom, never a tap or a moved boundary
                            multi = true;
                            drag = -1;
                            invalidate();
                            break;
                        case android.view.MotionEvent.ACTION_MOVE:
                            if (multi) {
                                float fx = focusX(ev);
                                pan(fx - lastX);
                                lastX = fx;
                            } else if (drag >= 0) {
                                if (moved || Math.abs(x - downX) > 8 * d) {
                                    moved = true;
                                    dragX = x;
                                    invalidate();
                                }
                            } else if (viewSpan > 0 && (panning || Math.abs(ev.getX() - downX) > 8 * d)) {
                                panning = true;
                                pan(ev.getX() - lastX);
                                lastX = ev.getX();
                            }
                            break;
                        case android.view.MotionEvent.ACTION_POINTER_UP:
                            lastX = focusX(ev);
                            break;
                        case android.view.MotionEvent.ACTION_UP:
                            if (!multi && !panning) {
                                if (drag >= 0 && moved) listener.onMove(drag, gAt(dragX));
                                else listener.onTap(gAt(x), nearest(x));
                            }
                            drag = -1;
                            moved = false;
                            invalidate();
                            break;
                        case android.view.MotionEvent.ACTION_CANCEL:
                            drag = -1;
                            moved = false;
                            invalidate();
                            break;
                        default:
                            break;
                    }
                    return true;
                }
            });
        }

        /** The mouse wheel zooms around the pointer; a sideways wheel (or shift + wheel) shifts. */
        @Override
        public boolean onGenericMotionEvent(android.view.MotionEvent ev) {
            if (ev.getActionMasked() == android.view.MotionEvent.ACTION_SCROLL && perMinute.length > 0) {
                float v = ev.getAxisValue(android.view.MotionEvent.AXIS_VSCROLL);
                float h = ev.getAxisValue(android.view.MotionEvent.AXIS_HSCROLL);
                if ((ev.getMetaState() & android.view.KeyEvent.META_SHIFT_ON) != 0) { h = v; v = 0; }
                if (v != 0) zoom(v > 0 ? 1.25f : 0.8f, ev.getX());
                if (h != 0) pan(-h * (right() - left()) / 10);
                return true;
            }
            return super.onGenericMotionEvent(ev);
        }

        private float focusX(android.view.MotionEvent ev) {
            float sum = 0;
            int n = 0;
            int up = ev.getActionMasked() == android.view.MotionEvent.ACTION_POINTER_UP ? ev.getActionIndex() : -1;
            for (int i = 0; i < ev.getPointerCount(); i++) if (i != up) { sum += ev.getX(i); n++; }
            return n > 0 ? sum / n : ev.getX();
        }

        private long fullSpan() { return Math.max(1, perMinute.length) * 60000L; }
        private long span() { return viewSpan > 0 ? viewSpan : fullSpan(); }
        private long from() { return viewSpan > 0 ? viewFrom : minG; }

        /** Zoom by factor (above 1 — closer) keeping the moment under x where it is. */
        public void zoom(float factor, float x) {
            if (perMinute.length == 0 || factor <= 0) return;
            long at = gAt(Math.max(left(), Math.min(right(), x)));
            long full = fullSpan();
            long span = Math.max(Math.min(MIN_SPAN_MS, full), Math.min(full, (long) (span() / factor)));
            float share = (Math.max(left(), Math.min(right(), x)) - left()) / Math.max(1f, right() - left());
            setView(at - (long) (share * span), span);
        }

        /** Shift the part shown by dx pixels (dx > 0: the game moves right, earlier time comes in). */
        public void pan(float dx) {
            if (viewSpan <= 0) return;
            setView(viewFrom - (long) (dx / Math.max(1f, right() - left()) * viewSpan), viewSpan);
        }

        /** Show from .. from + span, kept inside the game; the whole game is span 0. */
        public void setView(long from, long span) {
            long full = fullSpan();
            if (span <= 0 || span >= full) {
                viewFrom = minG;
                viewSpan = 0;
            } else {
                viewSpan = span;
                viewFrom = Math.max(minG, Math.min(minG + full - span, from));
            }
            invalidate();
            if (onView != null) onView.run();
        }

        private int nearest(float x) {
            int best = -1;
            float bestD = 18 * d;
            for (int i = 0; i < bounds.length; i++) {
                float dx = Math.abs(xOf(bounds[i]) - x);
                if (dx < bestD) { bestD = dx; best = i; }
            }
            return best;
        }

        private float left() { return 8 * d; }
        private float right() { return getWidth() - 8 * d; }

        float xOf(long g) {
            return left() + (right() - left()) * ((g - from()) / (float) span());
        }

        long gAt(float x) {
            return from() + (long) ((x - left()) / (right() - left()) * span());
        }

        protected void onDraw(Canvas cv) {
            float top = 6 * d, bottom = getHeight() - 22 * d;
            int max = 1;
            for (int v : perMinute) max = Math.max(max, v);
            int n = perMinute.length;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF2A3035);
            cv.drawRect(left(), top, right(), bottom, p);
            cv.save();
            cv.clipRect(left(), 0, right(), getHeight());
            for (int i = 0; i + 1 < windows.length; i += 2) {
                float a = Math.max(left(), xOf(windows[i])), b = Math.min(right(), Math.max(a + d, xOf(windows[i + 1])));
                if (b <= left() || a >= right()) continue;
                p.setColor(0x2E5BD08A);
                cv.drawRect(a, top, b, bottom, p);
                p.setColor(0xFF5BD08A);
                cv.drawRect(a, bottom + d, b, bottom + 4 * d, p);
            }
            p.setColor(0xFF64BEE1);
            for (int i = 0; i < n; i++) {
                float a = xOf(minG + i * 60000L), b = xOf(minG + (i + 1) * 60000L);
                if (b < left() || a > right()) continue;
                float h = (bottom - top) * perMinute[i] / (float) max;
                cv.drawRect(a + 0.5f, bottom - h, b - 0.5f, bottom, p);
            }
            p.setTextSize(11 * d);
            p.setColor(0xFF9AA3A8);
            p.setTextAlign(Paint.Align.CENTER);
            // a label every few minutes, so that about eight fit across what is shown
            long shownMin = span() / 60000;
            int[] steps = {1, 2, 5, 10, 15, 30, 60, 120};
            int step = steps[steps.length - 1];
            for (int st : steps) if (shownMin / st <= 8) { step = st; break; }
            long first = Math.max(0, (from() - minG) / 60000 / step * step);
            for (long m = first; m <= n; m += step) {
                float x = xOf(minG + m * 60000L);
                if (x > right() + 20 * d) break;
                if (x < left() - 20 * d) continue;
                cv.drawText(label(minG + m * 60000L), x, getHeight() - 6 * d, p);
            }
            p.setStrokeWidth(3 * d);
            for (int i = 0; i < bounds.length; i++) {
                float x = i == drag && moved ? dragX : xOf(bounds[i]);
                p.setColor(!enabled[i] ? 0xFF6F787D : manual[i] ? 0xFFFFBF43 : ORANGE);
                cv.drawLine(x, top, x, bottom, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(x, top + 4 * d, 5 * d, p);
                if (i == drag && moved) {
                    p.setColor(0xFFFFFFFF);
                    p.setTextAlign(Paint.Align.CENTER);
                    cv.drawText(labelSec(gAt(dragX)), x, top + 20 * d, p);
                }
            }
            cv.restore();
            if (viewSpan > 0) {
                // where the part shown is in the whole game
                float a = left() + (right() - left()) * ((viewFrom - minG) / (float) fullSpan());
                float b = left() + (right() - left()) * ((viewFrom + viewSpan - minG) / (float) fullSpan());
                p.setColor(0x55FFFFFF);
                cv.drawRect(left(), 0, right(), 2 * d, p);
                p.setColor(0xFFFFFFFF);
                cv.drawRect(a, 0, Math.max(a + 3 * d, b), 2 * d, p);
            }
        }
    }

    /**
     * Single-line text that shrinks (down to 60%) to fit its column instead of wrapping or being cut —
     * with this every table fits the screen width, like in the official app.
     */
    public static class Fit extends TextView {
        private float base = -1;

        public Fit(Context c) {
            super(c);
            setSingleLine(true);
            setEllipsize(android.text.TextUtils.TruncateAt.END);
        }

        public void setBaseSize(float px) {
            base = px;
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        }

        @Override
        protected void onMeasure(int w, int h) {
            if (base > 0 && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
                float avail = MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight();
                CharSequence t = getText();
                Paint p = new Paint(getPaint());
                float size = base;
                p.setTextSize(size);
                while (size > base * 0.6f && p.measureText(t, 0, t.length()) > avail) {
                    size -= 0.5f;
                    p.setTextSize(size);
                }
                if (Math.abs(getTextSize() - size) > 0.1f) super.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            }
            super.onMeasure(w, h);
        }
    }

    public static Fit fit(Context c, String s, float sp, int color, boolean upper) {
        Fit t = new Fit(c);
        t.setText(upper ? s.toUpperCase() : s);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        t.setBaseSize(sp * Ui.density(c));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    public static TextView label(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        Ui.size(t, sp);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        return t;
    }

    public static TextView caps(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s.toUpperCase());
        t.setTextColor(color);
        Ui.size(t, sp);
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return t;
    }
}
