package ru.ltclub.manager;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import ru.ltclub.common.Proto;

/**
 * "Стандартная статистика": the report of the official LaserWar app — the same pages, texts, numbers and
 * rounding, computed the way the official app computes them (Tager_8Gen.ReadStatValues and
 * Game.updateStatisticsFields), straight from the rifle logs. Nothing of this app's own analysis is used:
 * no rounds, no warm-up, no "honest" damage, players by rifle ID. Artwork (background, team and achievement
 * symbols) is our own; the manufacturer's images and copyright line are not reproduced.
 *
 * Pages: team statistics, achievements, game statistics (table), then a page per player.
 */
public final class Standard {
    private Standard() {}

    // ================================================================ the official computation

    /** Hits a rifle received from one shooter ID ("GunshotWound" of the official app). */
    public static class Wound {
        public final int shooterId;
        public int shots, frags;

        Wound(int id) { shooterId = id; }
    }

    public static class Player {
        public String mac, name;
        public int id, team, damageIdx, weapon;
        public final List<Wound> wounds = new ArrayList<Wound>(); // in order of the first hit, as the official app
        public int killed, medicine, ammo, fireCount;
        public long gameTimeMs;                                    // time of the last log record
        // filled by compute()
        public int hittedCount, damageGet, hitsToOther, frags, damageDone;
        public double accuracy, rating;

        public int realDamage() {
            return damageIdx >= 0 && damageIdx < 16 ? Proto.DAMAGE[damageIdx] : 0;
        }
    }

    public static class Report {
        public final List<Player> players = new ArrayList<Player>();
        /** Achievement holders: Разрушитель, Снайпер, Камикадзе, Рэмбо, Неуязвимый, Воин. */
        public final Player[] medals = new Player[6];
        public float[] teamRating = new float[4], teamAccuracy = new float[4];
        public int[] teamPlayers = new int[4];
    }

    /** One rifle's log, record by record, as Tager_8Gen.ReadStatValues. */
    static void readLog(Player p, List<byte[]> parts) {
        for (byte[] log : parts) {
            Wound last = null; // a new log does not continue the previous one
            for (int o = 0; o + 6 <= log.length; o += 6) {
                int code = log[o] & 0xFF;
                p.gameTimeMs = ((log[o + 3] & 0xFFL) | ((log[o + 4] & 0xFFL) << 8) | ((log[o + 5] & 0xFFL) << 16)) * 10;
                if (code == Proto.EV_HIT) {
                    int id = (((log[o + 2] & 0xFF) | ((log[o + 1] & 0xFF) << 8)) % 16384) / 128;
                    Wound w = null;
                    for (Wound x : p.wounds) if (x.shooterId == id) { w = x; break; }
                    if (w == null) { w = new Wound(id); p.wounds.add(w); }
                    w.shots++;
                    last = w;
                } else if (code == Proto.EV_DEATH) {
                    p.killed++;
                    if (last != null) { last.frags++; last = null; }
                } else if (code == Proto.EV_HEALTH) {
                    p.medicine++;
                } else if (code == Proto.EV_AMMO) {
                    p.ammo++;
                } else if (code == Proto.EV_SHOT) {
                    p.fireCount++;
                }
            }
        }
    }

    /** The first player of the game with this rifle ID (the official "shot player"), or null. */
    static Player byId(Report r, int id) {
        for (Player p : r.players) if (p.id == id) return p;
        return null;
    }

    /** Game.updateStatisticsFields: totals, accuracy, damage, rating, achievements; then the team figures. */
    static void compute(Report r) {
        int[] hitsBy = new int[128], fragsBy = new int[128];
        for (Player p : r.players) {
            int hitted = 0, get = 0;
            for (Wound w : p.wounds) {
                hitsBy[w.shooterId & 127] += w.shots;
                fragsBy[w.shooterId & 127] += w.frags;
                hitted += w.shots;
                Player sp = byId(r, w.shooterId);
                if (sp != null) get += w.shots * sp.realDamage();
            }
            p.hittedCount = hitted;
            p.damageGet = get;
        }
        for (Player p : r.players) {
            p.hitsToOther = hitsBy[p.id & 127];
            p.frags = fragsBy[p.id & 127];
            p.accuracy = p.fireCount != 0 ? p.hitsToOther * 100.0 / p.fireCount : 0;
            p.damageDone = p.hitsToOther * p.realDamage();
            p.rating = Math.round(((p.hitsToOther * 1.0 / (p.hittedCount + 1)) * (p.accuracy * 2.0 + 100.0)) / 3.0 * 100.0) / 100.0;
            Player[] m = r.medals;
            if (m[0] == null || p.damageDone > m[0].damageDone || (p.damageDone == m[0].damageDone && p.rating > m[0].rating)) m[0] = p;
            if (m[4] == null || p.hittedCount < m[4].hittedCount || (p.hittedCount == m[4].hittedCount && p.rating > m[4].rating)) m[4] = p;
            if (m[2] == null || p.killed > m[2].killed || (p.killed == m[2].killed && p.rating > m[2].rating)) m[2] = p;
            if (m[1] == null || p.accuracy > m[1].accuracy || (p.accuracy == m[1].accuracy && p.rating > m[1].rating)) m[1] = p;
            if (m[5] == null || p.rating > m[5].rating || (p.rating == m[5].rating && p.accuracy > m[5].accuracy)) m[5] = p;
            if (m[3] == null || p.fireCount > m[3].fireCount || (p.fireCount == m[3].fireCount && p.rating > m[3].rating)) m[3] = p;
        }
        for (Player p : r.players) {
            if (p.team < 0 || p.team > 3) continue;
            r.teamRating[p.team] = (float) (r.teamRating[p.team] + p.rating);
            r.teamAccuracy[p.team] = (float) (r.teamAccuracy[p.team] + p.accuracy);
            r.teamPlayers[p.team]++;
        }
        for (int t = 0; t < 4; t++) if (r.teamPlayers[t] != 0) r.teamAccuracy[t] /= r.teamPlayers[t];
    }

    /** Players are the rifles of the game in the order they were read, as in the official app. */
    public static Report report(Store.Game g) {
        Report r = new Report();
        List<Store.RifleRecord> rifles = new ArrayList<Store.RifleRecord>(g.rifles.values());
        Collections.sort(rifles, new Comparator<Store.RifleRecord>() {
            public int compare(Store.RifleRecord a, Store.RifleRecord b) {
                long ta = a.partTimes.isEmpty() ? a.lastRead : a.partTimes.get(0), tb = b.partTimes.isEmpty() ? b.lastRead : b.partTimes.get(0);
                return ta != tb ? (ta < tb ? -1 : 1) : a.mac.compareTo(b.mac);
            }
        });
        for (Store.RifleRecord rr : rifles) {
            Player p = new Player();
            p.mac = rr.mac;
            p.id = rr.id;
            p.team = rr.team;
            p.damageIdx = rr.damageIdx;
            p.weapon = rr.weapon;
            String n = g.names.get("mac:" + rr.mac);
            if (n == null || n.length() == 0) n = g.names.get("id:" + rr.id);
            p.name = n == null || n.length() == 0 ? "Игрок " + rr.id : n;
            readLog(p, rr.parts);
            r.players.add(p);
        }
        compute(r);
        return r;
    }

    // ================================================================ the report

    static final float MM = 2.83465f;
    static final int W = 842, H = 595;
    static final String[] MEDALS = {"Разрушитель", "Снайпер", "Камикадзе", "Рэмбо", "Неуязвимый", "Воин"};
    static final String[] MEDAL_LABELS = {"Нанесено урона", "Точность", "Смертей", "Выстрелов", "Всего ранений", "Рейтинг"};
    static final String[] TEAM_TITLES = {"Команда красных", "Команда синих", "Команда желтых", "Команда зеленых"};
    static final String[] TEAM_COLOR = {"Красный", "Синий", "Желтый", "Зеленый"};
    static final int BG = 0xFF1E2327, PANEL = 0xFF2A3136, ACCENT = 0xFFE75735, MUTED = 0xFF6F7A80;

    public static File pdf(File dir, Store.Game g) throws IOException {
        return new Writer(g, report(g)).write(new File(dir, Export.safe(g.title) + " (стандартная).pdf"));
    }

    static String fmt(String f, double v) {
        return String.format(Locale.getDefault(), f, v).replace(',', '.');
    }

    /** Upper case without "Ё", like the official report. */
    static String up(String s) {
        return s.toUpperCase(Locale.ROOT).replace('Ё', 'Е');
    }

    private static class Writer {
        final Store.Game g;
        final Report r;
        final PdfDocument doc = new PdfDocument();
        final String date;
        PdfDocument.Page page;
        Canvas c;
        int pageNo;
        final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        Writer(Store.Game g, Report r) {
            this.g = g;
            this.r = r;
            date = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(g.when()));
            text.setColor(0xFFFFFFFF);
            fill.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
        }

        File write(File f) throws IOException {
            teams();
            medals();
            table();
            for (Player p : r.players) detail(p);
            if (page != null) doc.finishPage(page);
            OutputStream os = new FileOutputStream(f);
            try {
                doc.writeTo(os);
            } finally {
                os.close();
                doc.close();
            }
            return f;
        }

        // ---------------------------------------------------------- drawing helpers (positions in mm, as the official code)

        void text(String s, float size, float xMm, float yMm) {
            text.setTextSize(size);
            c.drawText(s, xMm * MM, yMm * MM, text);
        }

        float width(String s, float size) {
            text.setTextSize(size);
            return text.measureText(s) / MM;
        }

        void centered(String s, float size, float cxMm, float yMm) {
            text(s, size, cxMm - width(s, size) / 2, yMm);
        }

        void right(String s, float size, float xMm, float yMm) {
            text(s, size, xMm - width(s, size), yMm);
        }

        void newPage(String title) {
            if (page != null) doc.finishPage(page);
            pageNo++;
            page = doc.startPage(new PdfDocument.PageInfo.Builder(W, H, pageNo).create());
            c = page.getCanvas();
            PdfArt.page(c, title, "Статистика от " + date + "  ·  расчёт стандартного приложения", pageNo, g.gameId);
            text.setColor(0xFFFFFFFF);
        }

        // ---------------------------------------------------------- page 1: teams

        void teams() {
            newPage("Командная статистика");
            int n = 0;
            for (int t = 0; t < 4; t++) if (r.teamPlayers[t] != 0) n++;
            if (n == 0) return;
            float gap = (W / MM - (n * 46.5f + 24.2f)) / (n < 3 ? 2 : 3);
            float x = 15 + (n > 1 ? (n != 4 ? 0.5f * gap : 0) : gap);
            for (int t = 0; t < 4; t++) {
                if (r.teamPlayers[t] == 0) continue;
                team(t, x);
                x += 46.5f + gap;
            }
        }

        void team(int t, float x) {
            float cx = x + 46.5f / 2;
            emblem(t, cx, 67.5f + 26, 21);
            float y = 67.5f + 55.8f;
            centered(up(TEAM_TITLES[t]), 12, cx, y);
            y += 5.4f;
            centered(up(TEAM_TITLES[t]), 8, cx, y);
            y += 10;
            centered(fmt("%.1f", r.teamRating[t]), 16, cx - 46.5f / 4, y);
            centered(fmt("%.1f%%", r.teamAccuracy[t]), 16, cx + 46.5f / 4, y);
            y += 5.4f;
            centered("РЕЙТИНГ", 8, cx - 46.5f / 4, y);
            centered("ТОЧНОСТЬ", 8, cx + 46.5f / 4, y);
        }

        void emblem(int t, float cxMm, float cyMm, float rMm) {
            PdfArt.emblem(c, t, cxMm * MM, cyMm * MM, rMm * MM);
        }

        // ---------------------------------------------------------- page 2: achievements

        void medals() {
            newPage("Достижения игроков");
            float step = 37.5f + (W / MM - 249.2f) / 5;
            float x = 15;
            for (int k = 0; k < 6; k++) {
                Player p = r.medals[k];
                float cx = x + 37.5f / 2;
                centered(up(MEDALS[k]), 10, cx, 67.5f);
                icon(k, cx, 72.5f + 37.5f / 2, 37.5f, 0xFFFFFFFF);
                centered(p != null ? up(p.name) : "", 16, cx, 120);
                centered(up(MEDAL_LABELS[k]), 8, cx, 126);
                centered(p != null ? medalValue(k, p) : "", 16, cx, 133.5f);
                x += step;
            }
        }

        String medalValue(int k, Player p) {
            switch (k) {
                case 0: return String.valueOf(p.damageDone);
                case 1: return fmt("%.1f%%", p.accuracy);
                case 2: return String.valueOf(p.killed);
                case 3: return String.valueOf(p.fireCount);
                case 4: return String.valueOf(p.hittedCount);
                default: return fmt("%.2f", p.rating);
            }
        }

        void icon(int k, float cxMm, float cyMm, float sizeMm, int color) {
            PdfArt.icon(c, k, cxMm * MM, cyMm * MM, sizeMm * MM, color);
        }

        // ---------------------------------------------------------- page 3+: game statistics

        static final float[] COLS = {10, 30, 55, 55, 25, 25, 25, 30, 25};
        static final String[] HEAD = {"ID", "Цвет", "Оружие", "Игрок", "Рейтинг", "Точность", "Выстрелы", "Убийства", "Смерти"};

        void table() {
            float y = 0;
            boolean started = false;
            for (Player p : r.players) {
                if (!started || H / MM - y <= 35) {
                    newPage("Статистика игры");
                    float x = 15;
                    for (int k = 0; k < HEAD.length; k++) { text(up(HEAD[k]), 10, x, 57); x += COLS[k]; }
                    y = 57 + 12;
                    started = true;
                }
                float x = 15;
                text(String.valueOf(p.id), 8, x, y);
                x += COLS[0];
                if (p.team >= 0 && p.team < 4) {
                    fill.setColor(Proto.TEAM_COLORS[p.team]);
                    c.drawCircle((x + 1.5f) * MM, (y - 1.5f) * MM, 1.5f * MM, fill);
                    text(up(TEAM_COLOR[p.team]), 8, x + 5, y);
                }
                x += COLS[1];
                text(up(Proto.weaponName(p.weapon)), 8, x, y);
                x += COLS[2];
                text(up(p.name), 8, x, y);
                x += COLS[3];
                text(fmt("%.1f", p.rating), 8, x, y);
                x += COLS[4];
                text(fmt("%.1f%%", p.accuracy), 8, x, y);
                x += COLS[5];
                text(String.valueOf(p.fireCount), 8, x, y);
                x += COLS[6];
                text(String.valueOf(p.frags), 8, x, y);
                x += COLS[7];
                text(String.valueOf(p.killed), 8, x, y);
                y += 6;
            }
            if (!started) newPage("Статистика игры");
        }

        // ---------------------------------------------------------- a page per player

        void detail(Player p) {
            newPage("Подробная статистика игрока");
            if (p.team >= 0 && p.team < 4) {
                fill.setColor(Proto.TEAM_COLORS[p.team]);
                c.drawCircle(18 * MM, 57 * MM, 3 * MM, fill);
            }
            text(up(p.name), 18, 24, 60);
            float[] ix = {132, 157, 182, 207, 232, 257};
            for (int k = 0; k < 6; k++) icon(k, ix[k] + 10, 57, 20, r.medals[k] == p ? ACCENT : 0x1AFFFFFF);
            text("СТАТИСТИЧЕСКИЕ ДАННЫЕ", 14, 15, 84);
            text("КОЛИЧЕСТВО ПОПАДАНИЙ", 14, 132, 84);
            text("КОЛИЧЕСТВО РАНЕНИЙ", 14, 219, 84);
            String[][] rows = {
                    {"Рейтинг", fmt("%.2f", p.rating)},
                    {"Убийств", String.valueOf(p.frags)},
                    {"Точность", fmt("%.2f%%", p.accuracy)},
                    {"Выстрелов", String.valueOf(p.fireCount)},
                    {"Всего попаданий", String.valueOf(p.hitsToOther)},
                    {"Урон за выстрел", String.valueOf(p.realDamage())},
                    {"Нанесено урона", String.valueOf(p.damageDone)},
                    {"Всего ранений", String.valueOf(p.hittedCount)},
                    {"Смертей", String.valueOf(p.killed)},
                    {"Получено урона", String.valueOf(p.damageGet)},
                    {"Медик-комплекты", String.valueOf(p.medicine)},
                    {"Пополнено боезапасов", String.valueOf(p.ammo)},
                    {"Наработка", new SimpleDateFormat("HH:mm:ss").format(new Date(p.gameTimeMs))},
            };
            float y = 93;
            for (String[] row : rows) { pair(row[0], row[1], 15, 100, y); y += 6.7f; }

            // hits on each other player (the other player's wounds from this ID), in game order
            List<String[]> hits = new ArrayList<String[]>();
            for (Player o : r.players) {
                if (o == p) continue;
                for (Wound w : o.wounds) {
                    if (w.shooterId == p.id) {
                        if (w.shots > 0) hits.add(new String[]{o.name, String.valueOf(w.shots)});
                        break;
                    }
                }
            }
            // own wounds by shooter, in the order of the first hit; an ID nobody in the game had has no name
            List<String[]> wounds = new ArrayList<String[]>();
            for (Wound w : p.wounds) {
                if (w.shots <= 0) continue;
                Player sp = byId(r, w.shooterId);
                wounds.add(new String[]{sp != null ? sp.name : "", String.valueOf(w.shots)});
            }
            y = 93;
            for (int i = 0; i < 13; i++) {
                if (i < hits.size()) pair(hits.get(i)[0], hits.get(i)[1], 132, 195, y);
                if (i < wounds.size()) pair(wounds.get(i)[0], wounds.get(i)[1], 219, 282, y);
                y += 6.7f;
            }
        }

        void pair(String label, String value, float x1, float x2, float y) {
            text(up(label), 9, x1, y);
            right(up(value), 12, x2, y);
        }
    }
}
