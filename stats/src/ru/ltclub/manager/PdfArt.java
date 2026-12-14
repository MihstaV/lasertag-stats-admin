package ru.ltclub.manager;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import ru.ltclub.common.Proto;

/**
 * Look of all PDF reports, in the manner of the official LaserWar report: dark page, a title band with the
 * page title and "СТАТИСТИКА ОТ …", white upper-case text, team colours, achievement symbols, "СТРАНИЦА N".
 * The artwork (background, team and achievement symbols) is our own; the manufacturer's images, logo and
 * copyright line are not reproduced.
 */
final class PdfArt {
    private PdfArt() {}

    static final float MM = 2.83465f;
    static final int W = 842, H = 595;
    static final int BG = 0xFF1E2327, PANEL = 0xFF2A3136, ACCENT = 0xFFE75735, MUTED = 0xFF6F7A80, LINE = 0xFF353D42,
            FG = 0xFFFFFFFF, FG2 = 0xFFB8C0C4, DIM = 0x1AFFFFFF;
    /** Content starts under the band and ends above the footer (points). */
    static final float TOP = 50 * MM, BOTTOM = H - 18 * MM, LEFT = 15 * MM, RIGHT = W - 15 * MM;

    /** Achievements of this app (Export.AWARDS order) -> symbol kind below. */
    static final int[] AWARD_ICON = {4, 5, 0, 3, 2, 1};

    static Paint text(float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        return p;
    }

    /** Background, title band, page number and game id. */
    static void page(Canvas c, String title, String sub, int pageNo, String gameId) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setStyle(Paint.Style.FILL);
        f.setColor(BG);
        c.drawRect(0, 0, W, H, f);
        f.setColor(PANEL);
        c.drawRect(0, 0, W, 42 * MM, f);
        f.setColor(ACCENT);
        c.drawRect(0, 42 * MM, W, 42.6f * MM, f);
        Paint t = text(23, FG);
        c.drawText(upper(title), 15 * MM, 26.5f * MM, t);
        t.setTextSize(10);
        c.drawText(upper(sub), 15 * MM, 34.5f * MM, t);
        t.setTextSize(8);
        String pg = "СТРАНИЦА " + pageNo;
        c.drawText(pg, W - 9.2f * MM - t.measureText(pg), H - 12 * MM, t);
        if (gameId != null) {
            t.setTextSize(6);
            t.setColor(MUTED);
            c.drawText("ID ИГРЫ " + gameId, 15 * MM, H - 12 * MM, t);
        }
    }

    static String upper(String s) {
        return s.toUpperCase(java.util.Locale.ROOT).replace('Ё', 'Е');
    }

    /** Team symbol: a disc in the team colour with a ring. */
    static void emblem(Canvas c, int team, float cx, float cy, float r) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setStyle(Paint.Style.FILL);
        f.setColor(Proto.TEAM_COLORS[team]);
        c.drawCircle(cx, cy, r, f);
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setColor(FG);
        s.setStrokeWidth(r * 0.06f);
        c.drawCircle(cx, cy, r * 0.86f, s);
        f.setColor(0x33000000);
        c.drawCircle(cx, cy, r * 0.71f, f);
    }

    static void dot(Canvas c, int team, float cx, float cy, float r) {
        if (team < 0 || team > 3) return;
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setStyle(Paint.Style.FILL);
        f.setColor(Proto.TEAM_COLORS[team]);
        c.drawCircle(cx, cy, r, f);
    }

    /**
     * Achievement symbols in a circle of the given size (points): 0 burst (Разрушитель), 1 crosshair (Снайпер),
     * 2 bomb (Камикадзе), 3 cartridges (Рэмбо), 4 shield (Неуязвимый), 5 star (Воин).
     */
    static void icon(Canvas c, int k, float cx, float cy, float size, int color) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        float s = size / 2;
        fill.setColor(color);
        stroke.setColor(color);
        stroke.setStrokeWidth(s * 0.08f);
        c.drawCircle(cx, cy, s * 0.95f, stroke);
        float q = s * 0.62f;
        switch (k) {
            case 0: c.drawPath(star(cx, cy, q, q * 0.45f, 8), fill); break;
            case 1:
                c.drawCircle(cx, cy, q * 0.7f, stroke);
                c.drawLine(cx - q, cy, cx - q * 0.3f, cy, stroke);
                c.drawLine(cx + q * 0.3f, cy, cx + q, cy, stroke);
                c.drawLine(cx, cy - q, cx, cy - q * 0.3f, stroke);
                c.drawLine(cx, cy + q * 0.3f, cx, cy + q, stroke);
                c.drawCircle(cx, cy, q * 0.1f, fill);
                break;
            case 2:
                c.drawCircle(cx - q * 0.1f, cy + q * 0.15f, q * 0.6f, fill);
                c.drawLine(cx + q * 0.3f, cy - q * 0.3f, cx + q * 0.6f, cy - q * 0.7f, stroke);
                c.drawPath(star(cx + q * 0.7f, cy - q * 0.8f, q * 0.22f, q * 0.09f, 5), fill);
                break;
            case 3:
                for (int i = -1; i <= 1; i++) {
                    float bx = cx + i * q * 0.5f, bw = q * 0.17f;
                    c.drawRect(bx - bw, cy - q * 0.25f, bx + bw, cy + q * 0.75f, fill);
                    Path tip = new Path();
                    tip.moveTo(bx - bw, cy - q * 0.32f);
                    tip.lineTo(bx, cy - q * 0.8f);
                    tip.lineTo(bx + bw, cy - q * 0.32f);
                    tip.close();
                    c.drawPath(tip, fill);
                }
                break;
            case 4: {
                Path sh = new Path();
                sh.moveTo(cx, cy - q);
                sh.lineTo(cx + q * 0.8f, cy - q * 0.65f);
                sh.lineTo(cx + q * 0.7f, cy + q * 0.15f);
                sh.lineTo(cx, cy + q);
                sh.lineTo(cx - q * 0.7f, cy + q * 0.15f);
                sh.lineTo(cx - q * 0.8f, cy - q * 0.65f);
                sh.close();
                c.drawPath(sh, fill);
                break;
            }
            default: c.drawPath(star(cx, cy + q * 0.05f, q, q * 0.4f, 5), fill); break;
        }
    }

    static Path star(float cx, float cy, float ro, float ri, int n) {
        Path p = new Path();
        for (int i = 0; i < 2 * n; i++) {
            double a = -Math.PI / 2 + i * Math.PI / n;
            float rr = i % 2 == 0 ? ro : ri;
            float x = cx + (float) (rr * Math.cos(a)), y = cy + (float) (rr * Math.sin(a));
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
        return p;
    }
}
