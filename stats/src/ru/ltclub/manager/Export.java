package ru.ltclub.manager;

import ru.ltclub.common.*;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Everything the game page shows, built once and drawn three ways: on screen, into PDF and into Excel.
 *
 * The game total never includes the warm-up (time before the first marker / instructor's start);
 * the warm-up has its own table. Two PDFs exist: a short one for players (game total only) and a
 * full one for the website (total, every round, warm-up, who-hit-whom, and a sheet per player).
 */
public class Export {

    // ============================================================ data shared by all outputs

    public static final String[] HEAD = {"ID", "Игрок", "Команда", "Оружие", "Рейтинг", "Точн. %", "Выстр.", "Попад.",
            "Убийств", "Смертей", "Урон", "Перелив", "Получено", "По своим"};

    /** Players of one round (or the whole game), sorted by rating. */
    public static class Table {
        public String title;
        public List<String[]> rows = new ArrayList<String[]>();
        public List<Analysis.PlayerStats> players = new ArrayList<Analysis.PlayerStats>();
    }

    /** A small labelled table: first column is a row name, the rest are values. */
    public static class Grid {
        public String title;
        public String[] head;
        public List<String[]> rows = new ArrayList<String[]>();
        public List<Integer> rowTeam = new ArrayList<Integer>(); // colour dot before the row name, -1 = none
        public Set<Integer> strongRows = new HashSet<Integer>(); // totals, drawn bold

        Grid(String title, String[] head) { this.title = title; this.head = head; }

        void add(String[] row, int team, boolean strong) {
            if (strong) strongRows.add(rows.size());
            rows.add(row);
            rowTeam.add(team);
        }
    }

    public static final String[] AWARDS = {"Неуязвимый", "Воин", "Разрушитель", "Рэмбо", "Камикадзе", "Снайпер"};

    /** Achievement winners in AWARDS order (null where nobody qualifies). */
    public static Analysis.PlayerStats[] awards(List<Analysis.PlayerStats> ps) {
        Analysis.PlayerStats[] a = new Analysis.PlayerStats[6];
        for (Analysis.PlayerStats p : ps) {
            if (!p.known || p.shots == 0) continue;
            if (a[0] == null || p.hitsTaken < a[0].hitsTaken) a[0] = p;
            if (a[1] == null || p.rating() > a[1].rating()) a[1] = p;
            if (a[2] == null || p.dmgGivenEff > a[2].dmgGivenEff) a[2] = p;
            if (a[3] == null || p.shots > a[3].shots) a[3] = p;
            if (a[4] == null || p.deaths > a[4].deaths) a[4] = p;
            if (p.shots >= 10 && (a[5] == null || p.accuracy() > a[5].accuracy())) a[5] = p;
        }
        return a;
    }

    public static String awardValue(int k, Analysis.PlayerStats p) {
        switch (k) {
            case 0: return "ранений: " + p.hitsTaken;
            case 1: return "рейтинг " + String.format(Locale.US, "%.2f", p.rating());
            case 2: return "урон: " + p.dmgGivenEff;
            case 3: return "выстрелов: " + p.shots;
            case 4: return "смертей: " + p.deaths;
            default: return "точность " + String.format(Locale.US, "%.1f%%", p.accuracy());
        }
    }

    /** Team rating = sum of members' ratings (as in the official software). */
    public static Map<Integer, Double> teamRatings(List<Analysis.PlayerStats> ps) {
        Map<Integer, Double> m = new TreeMap<Integer, Double>();
        for (Analysis.PlayerStats p : ps) {
            if (!p.known || p.team < 0 || p.team > 3) continue;
            Double c = m.get(p.team);
            m.put(p.team, (c == null ? 0 : c) + p.rating());
        }
        return m;
    }

    public static List<Analysis.PlayerStats> sorted(java.util.Collection<Analysis.PlayerStats> c) {
        return sorted(c, true);
    }

    /** includeIdle=false: only players who actually took part (used for single rounds). */
    public static List<Analysis.PlayerStats> sorted(java.util.Collection<Analysis.PlayerStats> c, boolean includeIdle) {
        List<Analysis.PlayerStats> l = new ArrayList<Analysis.PlayerStats>();
        for (Analysis.PlayerStats p : c) if (p.active() || (includeIdle && p.known)) l.add(p);
        Collections.sort(l, new Comparator<Analysis.PlayerStats>() {
            public int compare(Analysis.PlayerStats a, Analysis.PlayerStats b) {
                if (a.known != b.known) return a.known ? -1 : 1;
                int c = Double.compare(b.rating(), a.rating());
                return c != 0 ? c : Integer.compare(a.id, b.id);
            }
        });
        return l;
    }

    public static Table table(String title, java.util.Collection<Analysis.PlayerStats> stats, Store.Game g, boolean includeIdle) {
        Table t = new Table();
        t.title = title;
        for (Analysis.PlayerStats p : sorted(stats, includeIdle)) {
            Store.RifleRecord rr = p.mac != null ? g.rifles.get(p.mac) : null;
            t.players.add(p);
            t.rows.add(new String[]{
                    String.valueOf(p.id),
                    g.displayName(p),
                    teamsText(p),
                    rr != null ? Proto.weaponName(rr.weapon) : "",
                    String.format(Locale.US, "%.2f", p.rating()),
                    String.format(Locale.US, "%.1f", p.accuracy()),
                    String.valueOf(p.shots),
                    String.valueOf(p.hitsGiven),
                    String.valueOf(p.kills),
                    String.valueOf(p.deaths),
                    String.valueOf(p.dmgGivenEff),
                    String.valueOf(p.overkill()),
                    String.valueOf(p.dmgTakenEff),
                    String.valueOf(p.friendlyHits)});
        }
        return t;
    }

    /** "Красная", or "Красная → Синяя" for a player who changed team during the game. */
    public static String teamsText(Analysis.PlayerStats p) {
        if (p.teamsPlayed.size() < 2) return Proto.teamName(p.team);
        StringBuilder sb = new StringBuilder();
        for (Integer t : p.teamsPlayed) sb.append(sb.length() > 0 ? " → " : "").append(Proto.teamName(t));
        return sb.toString();
    }

    // ------------------------------------------------------------ game info shared by every output

    public static final String[] TEAM_COLOR_CODES = {"red", "blue", "yellow", "green"};

    /** A round with its times; wall-clock times only when the instructor entered the start of the game. */
    public static class RoundInfo {
        public Analysis.Round round;
        public long offsetMs, durationMs;   // from the start of the game (the warm-up has a negative offset)
        public long startWall = -1, endWall = -1;
    }

    /**
     * What identifies and frames a game in every file: the permanent id, times and teams. Rifle clocks
     * count from power-on, so wall-clock times exist only once the instructor has entered the start;
     * durations are always known.
     */
    public static class Info {
        public String gameId, title;
        public long startWall = -1, endWall = -1, durationMs;
        public long startG;   // the start of the game on the common timeline
        public List<RoundInfo> rounds = new ArrayList<RoundInfo>();
        public TreeMap<Integer, Integer> teams = new TreeMap<Integer, Integer>(); // team -> players

        public boolean wall() { return startWall > 0; }
    }

    public static Info info(Analysis.Result r, Store.Game g) {
        Info in = new Info();
        in.gameId = g.gameId;
        in.title = g.title;
        if (r.minG == Long.MAX_VALUE) return in;
        Analysis.Round warm = r.warmup();
        long startG = warm != null && r.rounds.size() > 1 ? r.rounds.get(1).startG : r.minG;
        long endG = Math.max(startG, r.maxG);
        in.startG = startG;
        in.durationMs = endG - startG;
        long anchorG = g.clockAnchor != null ? r.globalOf(g.clockAnchor) : Long.MIN_VALUE;
        if (anchorG == Long.MIN_VALUE) anchorG = startG;
        long shift = g.startWall > 0 ? g.startWall - anchorG : 0;
        if (g.startWall > 0) {
            in.startWall = startG + shift;
            in.endWall = endG + shift;
        }
        for (int i = 0; i < r.rounds.size(); i++) {
            Analysis.Round rd = r.rounds.get(i);
            if (!rd.hasActivity()) continue;
            long a = i == 0 || rd.startG == Long.MIN_VALUE ? r.minG : rd.startG;
            long b = i + 1 < r.rounds.size() ? r.rounds.get(i + 1).startG : endG;
            RoundInfo ri = new RoundInfo();
            ri.round = rd;
            ri.offsetMs = a - startG;
            ri.durationMs = Math.max(0, b - a);
            if (g.startWall > 0) { ri.startWall = a + shift; ri.endWall = b + shift; }
            in.rounds.add(ri);
        }
        for (Analysis.PlayerStats p : r.total.values()) {
            if (p.team < 0 || p.team > 3 || !(p.known || p.active())) continue;
            Integer c = in.teams.get(p.team);
            in.teams.put(p.team, (c == null ? 0 : c) + 1);
        }
        return in;
    }

    public static String minutes(long ms) {
        return Math.round(ms / 60000.0) + " мин";
    }

    /** Clock time to the nearest minute (a round of 12:00:10–12:14:58 is "12:00–12:15"). */
    static String hhmm(long wall) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(wall + 30000));
    }

    /** One line for headers: "ID игры … · 14:05–15:20, 75 мин · 3 раунда". */
    public static String infoLine(Info in) {
        StringBuilder sb = new StringBuilder();
        if (in.wall()) sb.append(new SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(new Date(in.startWall)))
                .append(" ").append(hhmm(in.startWall)).append("–").append(hhmm(in.endWall)).append(", ");
        sb.append(minutes(in.durationMs));
        int n = 0;
        for (RoundInfo ri : in.rounds) if (!ri.round.warmup) n++;
        if (n > 1) sb.append(" · раундов: ").append(n);
        if (!in.wall()) sb.append(" · начало игры не указано");
        return sb.toString();
    }

    /** "Раунд 1: 14:05–14:20, 15 мин" for every round (warm-up last). */
    public static List<String> roundLines(Info in) {
        List<String> out = new ArrayList<String>();
        if (in.rounds.size() < 2) return out;
        for (RoundInfo ri : in.rounds) {
            if (ri.round.warmup) continue;
            out.add(ri.round.title + ": " + (in.wall() ? hhmm(ri.startWall) + "–" + hhmm(ri.endWall) + ", " : "") + minutes(ri.durationMs));
        }
        for (RoundInfo ri : in.rounds) {
            if (ri.round.warmup) out.add("Пристрелка: " + (in.wall() ? hhmm(ri.startWall) + "–" + hhmm(ri.endWall) + ", " : "") + minutes(ri.durationMs));
        }
        return out;
    }

    /** Weapon of a player's rifle, "" when the rifle was not read. */
    public static String weapon(Analysis.PlayerStats p, Store.Game g) {
        Store.RifleRecord rr = p.mac != null ? g.rifles.get(p.mac) : null;
        return rr != null ? Proto.weaponName(rr.weapon) : "";
    }

    /** Damage of one hit: the rifle's setting, or for a rifle that was not read — what its hits carried. */
    public static int damagePerHit(Analysis.PlayerStats p, Store.Game g) {
        Store.RifleRecord rr = p.mac != null ? g.rifles.get(p.mac) : null;
        if (rr != null && rr.damageIdx >= 0 && rr.damageIdx < 16) return Proto.DAMAGE[rr.damageIdx];
        return p.hitsGiven > 0 ? (int) Math.round(p.dmgGivenRaw / (double) p.hitsGiven) : -1;
    }

    public static String totalTitle(Analysis.Result r) {
        return r.warmup() != null ? "Итог игры (без пристрелки)" : "Итог игры";
    }

    public static Table totalTable(Analysis.Result r, Store.Game g) {
        return table(totalTitle(r), r.total.values(), g, true);
    }

    /** Game rounds that had any action, then the warm-up last (it is not part of the game). */
    public static List<Analysis.Round> shownRounds(Analysis.Result r) {
        List<Analysis.Round> l = new ArrayList<Analysis.Round>();
        for (Analysis.Round rd : r.gameRounds()) if (rd.hasActivity()) l.add(rd);
        Analysis.Round w = r.warmup();
        if (w != null && w.hasActivity()) l.add(w);
        return l;
    }

    public static String roundTitle(Analysis.Round rd) {
        return rd.warmup ? "Пристрелка (не входит в итог)" : rd.title + (rd.ffa ? " · каждый сам за себя" : "");
    }

    /**
     * Friendly fire of a table, worst first: hits, honest damage and kills of players of one's own colour.
     * Rounds "каждый сам за себя" have none. Null when nobody hit his own team.
     */
    public static Grid friendlyGrid(List<Analysis.PlayerStats> ps, Store.Game g) {
        List<Analysis.PlayerStats> l = new ArrayList<Analysis.PlayerStats>();
        for (Analysis.PlayerStats p : ps) if (p.friendlyHits > 0) l.add(p);
        if (l.isEmpty()) return null;
        Collections.sort(l, new Comparator<Analysis.PlayerStats>() {
            public int compare(Analysis.PlayerStats a, Analysis.PlayerStats b) {
                int c = Long.compare(b.friendlyDmg, a.friendlyDmg);
                return c != 0 ? c : b.friendlyHits - a.friendlyHits;
            }
        });
        Grid gr = new Grid("Огонь по своим", new String[]{"Игрок", "Попад.", "Урон", "Убито"});
        for (Analysis.PlayerStats p : l) {
            gr.add(new String[]{g.displayName(p), String.valueOf(p.friendlyHits), String.valueOf(p.friendlyDmg), String.valueOf(p.friendlyKills)},
                    p.team, false);
        }
        return gr;
    }

    /** Total first, then each round, warm-up last. */
    public static List<Table> allTables(Analysis.Result r, Store.Game g) {
        List<Table> out = new ArrayList<Table>();
        out.add(totalTable(r, g));
        for (Analysis.Round rd : shownRounds(r)) out.add(table(roundTitle(rd), rd.players.values(), g, false));
        return out;
    }

    // ------------------------------------------------------------ per-player sheet

    public static String keyName(Analysis.Result r, Store.Game g, String key) {
        Analysis.PlayerStats p = r.total.get(key);
        if (p == null) for (Analysis.Round rd : r.rounds) if ((p = rd.players.get(key)) != null) break;
        if (p != null) {
            String n = g.nameFor(p);
            return n.length() > 0 ? n + " · ID " + p.id : "ID " + p.id;
        }
        if (key.startsWith("id:")) return "ID " + key.substring(3).replace("?", "") + (key.endsWith("?") ? " (?)" : "");
        return key;
    }

    private static int keyTeam(Analysis.Result r, String key) {
        Analysis.PlayerStats p = r.total.get(key);
        if (p == null) for (Analysis.Round rd : r.rounds) if ((p = rd.players.get(key)) != null) break;
        return p == null ? -1 : p.team;
    }

    private static String roundShort(Analysis.Round rd) {
        return rd.warmup ? "Пристр." : "Р" + rd.title.replaceAll("\\D", "");
    }

    /**
     * Everything about one player: a line per round, then pairs of opponent tables
     * (hit whom / hit by whom, killed whom / killed by whom) with a column per round.
     * Without rounds the opponent tables have a single "Всего" column and the round table is skipped.
     */
    public static List<Grid> playerGrids(Analysis.Result r, Store.Game g, String key) {
        List<Grid> out = new ArrayList<Grid>();
        List<Analysis.Round> rounds = r.gameRounds();
        Analysis.Round warm = r.warmup();
        Analysis.PlayerStats tot = r.total.get(key);
        if (tot == null) tot = new Analysis.PlayerStats();

        if (!rounds.isEmpty()) {
            Grid gr = new Grid("По раундам", new String[]{"Раунд", "Команда", "Рейтинг", "Точн. %", "Выстр.", "Попад.", "Убийств",
                    "Смертей", "Урон", "Перелив", "Получено", "Ранений"});
            for (Analysis.Round rd : rounds) gr.add(roundRow(rd.title, rd.players.get(key)), -1, false);
            gr.add(roundRow("Итог игры", tot), -1, true);
            if (warm != null) gr.add(roundRow("Пристрелка", warm.players.get(key)), -1, false);
            out.add(gr);
        }
        List<Analysis.Round> cols = new ArrayList<Analysis.Round>(rounds);
        out.add(opponents(r, g, key, "Попадания: в кого", 0, cols, warm));
        out.add(opponents(r, g, key, "Ранения: от кого", 1, cols, warm));
        out.add(opponents(r, g, key, "Убил кого", 2, cols, warm));
        out.add(opponents(r, g, key, "Убит кем", 3, cols, warm));
        return out;
    }

    private static String[] roundRow(String name, Analysis.PlayerStats p) {
        if (p == null || !p.active()) return new String[]{name, "", "—", "", "", "", "", "", "", "", "", ""};
        return new String[]{name, teamsText(p), String.format(Locale.US, "%.2f", p.rating()), String.format(Locale.US, "%.1f", p.accuracy()),
                String.valueOf(p.shots), String.valueOf(p.hitsGiven), String.valueOf(p.kills), String.valueOf(p.deaths),
                String.valueOf(p.dmgGivenEff), String.valueOf(p.overkill()), String.valueOf(p.dmgTakenEff), String.valueOf(p.hitsTaken)};
    }

    private static Map<String, Integer> pick(Analysis.PlayerStats p, int what) {
        if (p == null) return Collections.<String, Integer>emptyMap();
        return what == 0 ? p.hitsTo : what == 1 ? p.hitsFrom : what == 2 ? p.killsOf : p.killedBy;
    }

    private static Grid opponents(Analysis.Result r, Store.Game g, String key, String title, int what,
                                  List<Analysis.Round> rounds, Analysis.Round warm) {
        boolean split = !rounds.isEmpty();
        List<String> head = new ArrayList<String>();
        head.add("Игрок");
        if (split) for (Analysis.Round rd : rounds) head.add(roundShort(rd));
        head.add(split ? "Итог" : "Всего");
        if (warm != null) head.add("Пристр.");
        Grid gr = new Grid(title, head.toArray(new String[0]));

        Map<String, Integer> total = pick(r.total.get(key), what);
        Map<String, Integer> wm = warm != null ? pick(warm.players.get(key), what) : Collections.<String, Integer>emptyMap();
        final Map<String, Integer> order = new LinkedHashMap<String, Integer>();
        for (Map.Entry<String, Integer> e : total.entrySet()) order.put(e.getKey(), e.getValue());
        for (String k : wm.keySet()) if (!order.containsKey(k)) order.put(k, 0);
        List<String> keys = new ArrayList<String>(order.keySet());
        Collections.sort(keys, new Comparator<String>() {
            public int compare(String a, String b) { return order.get(b) - order.get(a); }
        });
        for (String k : keys) {
            List<String> row = new ArrayList<String>();
            row.add(keyName(r, g, k));
            if (split) for (Analysis.Round rd : rounds) row.add(num(pick(rd.players.get(key), what).get(k)));
            row.add(num(total.get(k)));
            if (warm != null) row.add(num(wm.get(k)));
            gr.add(row.toArray(new String[0]), keyTeam(r, k), false);
        }
        return gr;
    }

    private static String num(Integer v) { return v == null || v == 0 ? "" : String.valueOf(v); }

    /** Players of the whole game in table order (who gets a personal sheet). */
    public static List<Analysis.PlayerStats> sheetPlayers(Analysis.Result r) {
        return sorted(r.total.values(), true);
    }

    // ============================================================ XLSX

    private static class Sheet {
        String name;
        List<String[]> rows;
        Sheet(String n, List<String[]> r) { name = n; rows = r; }
    }

    public static File xlsx(File dir, Analysis.Result r, Store.Game g) throws IOException {
        List<Sheet> sheets = new ArrayList<Sheet>();
        Set<String> used = new HashSet<String>();
        sheets.add(new Sheet(sheetName("Игра", used), infoRows(info(r, g), g)));
        String[] head = new String[HEAD.length + 9];
        System.arraycopy(HEAD, 0, head, 0, HEAD.length);
        head[HEAD.length] = "Урон по своим";
        head[HEAD.length + 1] = "Убил своих";
        head[HEAD.length + 2] = "Урон за попадание";
        head[HEAD.length + 3] = "Убит админом (не в смертях)";
        head[HEAD.length + 4] = "Флаг: захваты";
        head[HEAD.length + 5] = "Флаг: доставки";
        head[HEAD.length + 6] = "Точка: перехваты";
        head[HEAD.length + 7] = "Точка: участие в борьбе";
        head[HEAD.length + 8] = "Ключ";
        for (Table t : allTables(r, g)) {
            List<String[]> rows = new ArrayList<String[]>();
            rows.add(head);
            for (int i = 0; i < t.rows.size(); i++) {
                Analysis.PlayerStats p = t.players.get(i);
                String[] row = new String[head.length];
                System.arraycopy(t.rows.get(i), 0, row, 0, HEAD.length);
                int d = damagePerHit(p, g);
                row[HEAD.length] = String.valueOf(p.friendlyDmg);
                row[HEAD.length + 1] = String.valueOf(p.friendlyKills);
                row[HEAD.length + 2] = d >= 0 ? String.valueOf(d) : "";
                row[HEAD.length + 3] = String.valueOf(p.adminDeaths);
                row[HEAD.length + 4] = String.valueOf(p.flagCaptures);
                row[HEAD.length + 5] = String.valueOf(p.flagDeliveries);
                row[HEAD.length + 6] = String.valueOf(p.pointCaptures);
                row[HEAD.length + 7] = String.valueOf(p.pointFights);
                row[HEAD.length + 8] = p.key;
                rows.add(row);
            }
            sheets.add(new Sheet(sheetName(t.title, used), rows));
        }
        sheets.add(new Sheet(sheetName("Кто кого", used), matrix(r, g, false)));
        sheets.add(new Sheet(sheetName("Журнал", used), journal(r, g)));
        for (Analysis.PlayerStats p : sheetPlayers(r)) {
            List<String[]> rows = new ArrayList<String[]>();
            rows.add(new String[]{g.displayName(p), "ID " + p.id, teamsText(p)});
            for (Grid gr : playerGrids(r, g, p.key)) {
                if (gr.rows.isEmpty()) continue;
                rows.add(new String[0]);
                rows.add(new String[]{gr.title});
                rows.add(gr.head);
                rows.addAll(gr.rows);
            }
            sheets.add(new Sheet(sheetName("ID " + p.id + " " + g.nameFor(p), used), rows));
        }

        File f = new File(dir, safe(g.title) + ".xlsx");
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        try {
            StringBuilder ct = new StringBuilder();
            ct.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                    .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                    .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                    .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                    .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                    .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
            for (int i = 1; i <= sheets.size(); i++) {
                ct.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                        .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            }
            ct.append("</Types>");
            put(z, "[Content_Types].xml", ct.toString());
            put(z, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "</Relationships>");
            put(z, "xl/styles.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                    + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                    + "<borders count=\"1\"><border/></borders>"
                    + "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                    + "<cellXfs count=\"2\"><xf/><xf fontId=\"1\" applyFont=\"1\"/></cellXfs>"
                    + "</styleSheet>");
            StringBuilder wb = new StringBuilder();
            StringBuilder rels = new StringBuilder();
            wb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                    .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                    .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
            rels.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                    .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
            int n = 0;
            for (Sheet sh : sheets) {
                n++;
                put(z, "xl/worksheets/sheet" + n + ".xml", sheet(sh.rows));
                wb.append("<sheet name=\"").append(esc(sh.name)).append("\" sheetId=\"").append(n)
                        .append("\" r:id=\"rId").append(n).append("\"/>");
                rels.append("<Relationship Id=\"rId").append(n)
                        .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                        .append(n).append(".xml\"/>");
            }
            rels.append("<Relationship Id=\"rId").append(n + 1)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
            wb.append("</sheets></workbook>");
            rels.append("</Relationships>");
            put(z, "xl/workbook.xml", wb.toString());
            put(z, "xl/_rels/workbook.xml.rels", rels.toString());
        } finally {
            z.close();
        }
        return f;
    }

    /** Hits, kills and returns in time order — the game as it went. */
    private static List<String[]> journal(Analysis.Result r, Store.Game g) {
        Info in = info(r, g);
        List<String[]> rows = new ArrayList<String[]>();
        rows.add(new String[]{"От начала", "Время", "Раунд", "Событие", "Стрелок", "Игрок", "Урон", "Без перелива", "По своим"});
        for (Analysis.GameEvent ge : r.events) {
            long t = ge.g - in.startG;
            String round = ge.round >= 0 && ge.round < r.rounds.size() ? r.rounds.get(ge.round).title : "";
            String what = eventText(ge);
            boolean hit = Analysis.GameEvent.HIT.equals(ge.type);
            boolean point = Analysis.GameEvent.POINT_CAPTURE.equals(ge.type);
            rows.add(new String[]{(t < 0 ? "-" : "") + Ui.clock(Math.abs(t)), in.wall() ? new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(in.startWall + t)) : "",
                    round, what, point ? keyNames(r, g, ge.capturedBy) : ge.by != null ? keyName(r, g, ge.by) : "",
                    point ? "рядом: " + keyNames(r, g, ge.near) : keyName(r, g, ge.to),
                    hit ? String.valueOf(ge.damage) : "", hit ? String.valueOf(ge.eff) : "", ge.friendly ? "да" : ""});
        }
        return rows;
    }

    static String eventText(Analysis.GameEvent ge) {
        String t = ge.type;
        if (Analysis.GameEvent.HIT.equals(t)) return "попадание";
        if (Analysis.GameEvent.KILL.equals(t)) return ge.by != null ? "убийство"
                : Analysis.GameEvent.BY_ADMIN.equals(ge.reason) ? "смерть от пульта / гранаты в бою" : "смерть от радиации / аномалии";
        if (Analysis.GameEvent.ADMIN_KILL.equals(t)) return "убит админом (пульт, граната, босс) — не считается";
        if (Analysis.GameEvent.AMMO.equals(t)) return "пополнил патроны";
        if (Analysis.GameEvent.HEAL.equals(t)) return "здоровье +" + ge.amount;
        if (Analysis.GameEvent.FLAG_CAPTURE.equals(t)) return "захватил флаг";
        if (Analysis.GameEvent.FLAG_DELIVER.equals(t)) return "передал / донёс флаг";
        if (Analysis.GameEvent.POINT_CAPTURE.equals(t)) return ge.capturedBy.isEmpty() ? "перехват точки (кто — не определить)" : "перехватил точку";
        return "вернулся в игру";
    }

    private static String keyNames(Analysis.Result r, Store.Game g, List<String> keys) {
        StringBuilder b = new StringBuilder();
        for (String k : keys) b.append(b.length() > 0 ? ", " : "").append(keyName(r, g, k));
        return b.toString();
    }

    /** The "Игра" sheet: id, times, teams and rounds as name/value rows. */
    private static List<String[]> infoRows(Info in, Store.Game g) {
        SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        List<String[]> rows = new ArrayList<String[]>();
        rows.add(new String[]{"Игра", in.title});
        rows.add(new String[]{"ID игры", in.gameId});
        rows.add(new String[]{"Начало", in.wall() ? df.format(new Date(in.startWall)) : "не указано"});
        rows.add(new String[]{"Конец", in.wall() ? df.format(new Date(in.endWall)) : ""});
        rows.add(new String[]{"Длительность, мин", String.valueOf(Math.round(in.durationMs / 60000.0))});
        rows.add(new String[]{"Считана", df.format(new Date(g.created))});
        StringBuilder t = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : in.teams.entrySet())
            t.append(t.length() > 0 ? ", " : "").append(Proto.teamName(e.getKey())).append(" (").append(e.getValue()).append(")");
        rows.add(new String[]{"Команды", t.toString()});
        rows.add(new String[0]);
        rows.add(new String[]{"Раунды"});
        rows.add(new String[]{"Раунд", "Начало", "Конец", "Длительность, мин", "От начала игры, мин", "Пристрелка", "Каждый сам за себя"});
        for (RoundInfo ri : in.rounds) {
            rows.add(new String[]{ri.round.title, ri.startWall > 0 ? hhmm(ri.startWall) : "", ri.endWall > 0 ? hhmm(ri.endWall) : "",
                    String.valueOf(Math.round(ri.durationMs / 60000.0)), String.valueOf(Math.round(ri.offsetMs / 60000.0)),
                    ri.round.warmup ? "да" : "", ri.round.ffa ? "да" : ""});
        }
        return rows;
    }

    /** Hits of the whole game: row = shooter, column = target. shortHead: IDs instead of names in the header. */
    private static List<String[]> matrix(Analysis.Result r, Store.Game g, boolean shortHead) {
        List<Analysis.PlayerStats> ps = sorted(r.total.values());
        List<String[]> rows = new ArrayList<String[]>();
        String[] head = new String[ps.size() + 1];
        head[0] = "Кто \\ в кого";
        for (int i = 0; i < ps.size(); i++) head[i + 1] = shortHead ? String.valueOf(ps.get(i).id) : g.displayName(ps.get(i));
        rows.add(head);
        for (Analysis.PlayerStats a : ps) {
            String[] row = new String[ps.size() + 1];
            row[0] = shortHead ? a.id + " " + g.nameFor(a) : g.displayName(a);
            for (int i = 0; i < ps.size(); i++) row[i + 1] = num(a.hitsTo.get(ps.get(i).key));
            rows.add(row);
        }
        return rows;
    }

    private static String sheet(List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        for (int r = 0; r < rows.size(); r++) {
            String[] row = rows.get(r);
            if (row.length == 0) continue;
            sb.append("<row r=\"").append(r + 1).append("\">");
            boolean bold = r == 0 || row.length == 1 || (r > 0 && rows.get(r - 1).length == 1);
            for (int c = 0; c < row.length; c++) {
                String v = row[c] == null ? "" : row[c];
                String ref = col(c) + (r + 1);
                String style = bold ? " s=\"1\"" : "";
                if (!bold && isNumber(v)) {
                    sb.append("<c r=\"").append(ref).append("\"").append(style).append("><v>").append(v).append("</v></c>");
                } else {
                    sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"").append(style).append("><is><t>")
                            .append(esc(v)).append("</t></is></c>");
                }
            }
            sb.append("</row>");
        }
        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    private static boolean isNumber(String v) {
        if (v.length() == 0 || v.length() > 15) return false;
        try { Double.parseDouble(v); return true; } catch (NumberFormatException e) { return false; }
    }

    private static String col(int c) {
        String s = "";
        c++;
        while (c > 0) { int m = (c - 1) % 26; s = (char) ('A' + m) + s; c = (c - 1) / 26; }
        return s;
    }

    /** Excel sheet names: no special characters, at most 31 chars, unique (case-insensitive). */
    private static String sheetName(String t, Set<String> used) {
        String s = t.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        if (s.length() > 31) s = s.substring(0, 31).trim();
        if (s.length() == 0) s = "Лист";
        String base = s;
        for (int k = 2; used.contains(s.toLowerCase(Locale.ROOT)); k++) {
            String suf = " " + k;
            s = (base.length() + suf.length() > 31 ? base.substring(0, 31 - suf.length()) : base) + suf;
        }
        used.add(s.toLowerCase(Locale.ROOT));
        return s;
    }

    private static void put(ZipOutputStream z, String name, String content) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes("UTF-8"));
        z.closeEntry();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String safe(String s) {
        String r = s.replaceAll("[^\\p{L}\\p{N} ._-]", "_").trim();
        return r.length() == 0 ? "statistics" : r;
    }

    // ============================================================ JSON (open format for other apps / server)

    /** JSON variants: results only; with the game timeline (events, shots); with the raw rifle logs too. */
    public static final int JSON_RESULTS = 0, JSON_EVENTS = 1, JSON_FULL = 2;
    /** Name and version of the app, written into exported files (set by the activity at start). */
    public static String generator = "Лазертаг Статистика";

    /**
     * Format "ltclub-game" v2 (fields are only ever added). "gameId" stays the same on every export of the
     * game, so a receiving app updates its copy instead of adding a second one. "total" is the game without
     * the warm-up; rounds carry "warmup": true for the warm-up.
     * JSON_EVENTS adds the timeline: hits, kills (with the reason when there is no killer), returns after
     * death, ammo and healing, and every shot. Players are referred to by their index in "players".
     * JSON_FULL adds the raw rifle logs so the analysis can be redone (for checking problems).
     */
    public static File json(File dir, Analysis.Result r, Store.Game g, int mode) throws IOException {
        boolean withLogs = mode == JSON_FULL, withEvents = mode != JSON_RESULTS;
        try {
            Info in = info(r, g);
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("format", "ltclub-game");
            o.put("version", 2);
            o.put("generator", generator);
            o.put("gameId", g.gameId);
            o.put("title", g.title);
            o.put("created", g.created);
            if (in.wall()) {
                o.put("start", in.startWall);
                o.put("end", in.endWall);
            }
            o.put("startKnown", in.wall());
            o.put("durationMin", Math.round(in.durationMs / 60000.0));
            org.json.JSONArray teams = new org.json.JSONArray();
            for (Map.Entry<Integer, Integer> e : in.teams.entrySet()) {
                org.json.JSONObject t = new org.json.JSONObject();
                t.put("id", e.getKey());
                t.put("color", TEAM_COLOR_CODES[e.getKey()]);
                t.put("name", Proto.teamName(e.getKey()));
                t.put("hex", String.format("#%06X", Proto.TEAM_COLORS[e.getKey()] & 0xFFFFFF));
                t.put("players", e.getValue());
                teams.put(t);
            }
            o.put("teams", teams);
            org.json.JSONObject names = new org.json.JSONObject();
            for (Map.Entry<String, String> e : g.names.entrySet()) names.put(e.getKey(), e.getValue());
            o.put("names", names);
            org.json.JSONArray rifles = new org.json.JSONArray();
            for (Store.RifleRecord rr : g.rifles.values()) {
                org.json.JSONObject x = new org.json.JSONObject();
                x.put("mac", rr.mac); x.put("id", rr.id); x.put("team", rr.team); x.put("maxHp", rr.maxHp);
                x.put("damage", rr.damageIdx >= 0 && rr.damageIdx < 16 ? Proto.DAMAGE[rr.damageIdx] : -1);
                x.put("weapon", Proto.weaponName(rr.weapon));
                x.put("weaponType", rr.weapon);
                if (r.excluded.contains(rr.mac)) x.put("excluded", true); // log matched nobody: not in this game
                if (withLogs) {
                    org.json.JSONArray parts = new org.json.JSONArray(), times = new org.json.JSONArray();
                    for (byte[] p : rr.parts) parts.put(Proto.hex(p));
                    for (Long t : rr.partTimes) times.put(t);
                    x.put("rawLogParts", parts);
                    x.put("partTimes", times);
                    x.put("firmware", rr.firmware);
                    x.put("serial", rr.serial);
                    x.put("lastRead", rr.lastRead);
                }
                rifles.put(x);
            }
            o.put("rifles", rifles);
            // everything the instructor set, so that the game opens on another phone as it was (Store.importGame)
            if (withLogs) o.put("setup", Store.metaJson(g));
            org.json.JSONArray rounds = new org.json.JSONArray();
            for (RoundInfo ri : in.rounds) {
                Analysis.Round rd = ri.round;
                org.json.JSONObject x = new org.json.JSONObject();
                x.put("number", rd.number);
                x.put("title", rd.title);
                x.put("warmup", rd.warmup);
                x.put("ffa", rd.ffa);
                if (ri.startWall > 0) {
                    x.put("start", ri.startWall);
                    x.put("end", ri.endWall);
                }
                x.put("offsetMin", Math.round(ri.offsetMs / 600.0) / 100.0);
                x.put("durationMin", Math.round(ri.durationMs / 600.0) / 100.0);
                if (rd.hasFight()) {
                    x.put("fightFrom", rd.fightFrom - in.startG);
                    x.put("fightTo", rd.fightTo - in.startG);
                    x.put("fightMin", Math.round((rd.fightTo - rd.fightFrom) / 600.0) / 100.0);
                }
                if (rd.firstBlood != null) {
                    org.json.JSONObject fb = new org.json.JSONObject();
                    fb.put("by", rd.firstBlood.by);
                    fb.put("to", rd.firstBlood.to);
                    fb.put("secFromRoundStart", Math.round((rd.firstBlood.g - (in.startG + ri.offsetMs)) / 1000.0));
                    x.put("firstBlood", fb);
                }
                x.put("players", playersJson(rd.players.values(), g, false));
                rounds.put(x);
            }
            o.put("rounds", rounds);
            o.put("totalExcludesWarmup", r.warmup() != null);
            o.put("total", playersJson(r.total.values(), g, true));
            // shooters whose rifle was not read and who are no players (boss, admin's rifle): what they did,
            // for reference; their hits and kills are already in the players' hitsFrom / killedBy
            if (!r.outsiders.isEmpty()) o.put("nonPlayers", playersJson(r.outsiders.values(), g, false));
            if (withEvents) {
                // the game on one timeline; players by index in "players" (the order of "total", then the rest)
                List<String> keys = new ArrayList<String>();
                for (Analysis.PlayerStats p : sorted(r.total.values(), true)) keys.add(p.key);
                for (Analysis.GameEvent ge : r.events) {
                    if (ge.by != null && !keys.contains(ge.by)) keys.add(ge.by);
                    if (ge.to != null && !keys.contains(ge.to)) keys.add(ge.to);
                    if (ge.near != null) for (String k : ge.near) if (!keys.contains(k)) keys.add(k);
                }
                for (String k : r.shots.keySet()) if (!keys.contains(k)) keys.add(k);
                List<Analysis.Seg> pieces = new ArrayList<Analysis.Seg>();
                for (Analysis.Seg sg : r.segments) {
                    boolean any = false;
                    for (Analysis.Ev e : sg.evs) if (e.code != Proto.EV_POWER_ON) any = true;
                    if (!any) continue;
                    pieces.add(sg);
                    if (!keys.contains(sg.rifle.mac)) keys.add(sg.rifle.mac);
                }
                org.json.JSONArray pl = new org.json.JSONArray();
                for (String k : keys) pl.put(k);
                o.put("players", pl);
                org.json.JSONArray ev = new org.json.JSONArray();
                for (Analysis.GameEvent ge : r.events) {
                    org.json.JSONObject x = new org.json.JSONObject();
                    x.put("t", ge.g - in.startG);
                    x.put("round", ge.round);
                    x.put("type", ge.type);
                    if (ge.by != null) x.put("by", keys.indexOf(ge.by));
                    if (ge.to != null) x.put("to", keys.indexOf(ge.to));
                    if (ge.near != null) {
                        org.json.JSONArray cb = new org.json.JSONArray(), nr = new org.json.JSONArray();
                        for (String k : ge.capturedBy) cb.put(keys.indexOf(k));
                        for (String k : ge.near) nr.put(keys.indexOf(k));
                        x.put("capturedBy", cb);
                        x.put("near", nr);
                    }
                    if (Analysis.GameEvent.HIT.equals(ge.type)) { x.put("damage", ge.damage); x.put("eff", ge.eff); }
                    if (Analysis.GameEvent.KILL.equals(ge.type) && ge.reason != null) x.put("reason", ge.reason);
                    if (Analysis.GameEvent.BY_ADMIN.equals(ge.reason)) x.put("damage", ge.damage);
                    if (Analysis.GameEvent.HEAL.equals(ge.type)) x.put("amount", ge.amount);
                    if (ge.friendly) x.put("friendly", true);
                    if (ge.approx) x.put("approx", true);
                    ev.put(x);
                }
                o.put("events", ev);
                org.json.JSONArray sh = new org.json.JSONArray();
                for (Map.Entry<String, List<long[]>> e : r.shots.entrySet()) {
                    org.json.JSONObject x = new org.json.JSONObject();
                    x.put("p", keys.indexOf(e.getKey()));
                    org.json.JSONArray ts = new org.json.JSONArray(), left = new org.json.JSONArray();
                    for (long[] v : e.getValue()) { ts.put(v[0] - in.startG); left.put(v[1]); }
                    x.put("t", ts);
                    x.put("ammoLeft", left);
                    org.json.JSONArray approx = new org.json.JSONArray();
                    for (Analysis.Seg sg : pieces) {
                        if (!sg.aligned || !sg.approx || !sg.rifle.mac.equals(e.getKey()) || sg.shotTimes.length == 0) continue;
                        approx.put(new org.json.JSONArray().put(sg.from + sg.offset - in.startG).put(sg.to + sg.offset - in.startG));
                    }
                    if (approx.length() > 0) x.put("approxRanges", approx);
                    sh.put(x);
                }
                o.put("shots", sh);
                // pieces of every rifle's log (cut at every switch-on) and how each stands on the timeline
                org.json.JSONArray segs = new org.json.JSONArray();
                for (Analysis.Seg sg : pieces) {
                    org.json.JSONObject x = new org.json.JSONObject();
                    x.put("player", keys.indexOf(sg.rifle.mac));
                    x.put("mac", sg.rifle.mac);
                    x.put("index", sg.index);
                    if (sg.aligned) { x.put("from", sg.from + sg.offset - in.startG); x.put("to", sg.to + sg.offset - in.startG); }
                    int shots = 0;
                    for (Analysis.Ev e : sg.evs) if (e.code == Proto.EV_SHOT) shots++;
                    x.put("events", sg.evs.size());
                    x.put("shots", shots);
                    x.put("aligned", sg.aligned ? sg.kind : Analysis.KIND_NONE);
                    if (sg.aligned) x.put("matches", sg.matches);
                    x.put("approx", sg.aligned && sg.approx);
                    if (sg.otherGame) x.put("otherGame", true);
                    segs.put(x);
                }
                o.put("segments", segs);
                o.put("eventsInfo", "players: player keys, events and shots refer to them by index. "
                        + "t: ms from the start of the game (warm-up negative; wall clock = start + t when startKnown). "
                        + "round: rounds[].number. hit: by -> to, damage of the shot, eff = without overkill, friendly. "
                        + "kill: a death that counts — by = the last hit within 3 s before it (reason hit), or no by: "
                        + "radiation / anomaly (reason environment). adminKill: a death with nothing before it (admin's remote, "
                        + "grenade, boss) — not counted in deaths or kills, but the life ends (a game that counts them — a switch per game, from 0.16 — has such a death inside the fight of a round, "
                        + "but for its last 20 s, as kill with reason admin, no by, damage = the health left, also in damageTaken; "
                        + "players[].deathsByAdmin, also in deaths). respawn: back after death "
                        + "(new game, reanimation, power-on; some ways back are not recorded). ammo: ammunition refilled. "
                        + "heal: health added (amount; doubling too). flagCapture / flagDeliver: to = the player. "
                        + "pointCapture: a control point changed owner (no by / to) — capturedBy: who took it (fired 0.65 s "
                        + "before the point's signal; several when several did, empty when nobody read did), near: everybody "
                        + "else who got the point's signal (within a few metres, either team); players[].pointCaptures / "
                        + "pointFights count them — a player is in one of the two, never both. "
                        + "shots: every shot per player, t and ammoLeft (cartridges outside the magazine after the shot). "
                        + "rounds[].fightFrom / fightTo: the fight window, in the scale of t — from the first to the last hit of "
                        + "the round's chains of play (hits at most 90 s apart; at least 2 players of the chain hit and were hit, "
                        + "and most of its hits are between them; chains under 3 hits or a twentieth of the round's hits are "
                        + "stray); fightMin: its length in minutes; no fields — no play in the round. Statistics of the round are "
                        + "not cut by it. rounds[].players[].startHp: starting "
                        + "health of most of the player's lives in the round (100, 125, 200…), as the overkill was counted; "
                        + "no field — not known (he took no damage). "
                        + "segments: the pieces of every rifle's log (a new piece at every switch-on) — player, mac, index (order "
                        + "in the log), from / to in the scale of t, events, shots, aligned: how the piece stands on the timeline "
                        + "(reference, hits — by hits and shots, ms; markers, remote — by round markers or the remote's commands, "
                        + "minutes; forced — included by the instructor at the typical switch-on time; none — not in this game, "
                        + "no from / to), matches: coincidences that confirmed it, approx: its time is only approximate, "
                        + "otherGame: it matched pieces of another game left in the logs. events[].approx and "
                        + "shots[].approxRanges: events and shots taken from approximate pieces.");
            }
            File f = new File(dir, safe(g.title) + (withLogs ? " (с логами)" : withEvents ? " (с событиями)" : "") + ".json");
            // results stay readable by eye; the timeline is thousands of rows, so it goes without indentation
            Store.writeAtomic(f, (withEvents ? o.toString() : o.toString(1)).getBytes("UTF-8"));
            return f;
        } catch (org.json.JSONException e) {
            throw new IOException(e.toString());
        }
    }

    private static org.json.JSONArray playersJson(java.util.Collection<Analysis.PlayerStats> c, Store.Game g, boolean idle)
            throws org.json.JSONException {
        org.json.JSONArray a = new org.json.JSONArray();
        for (Analysis.PlayerStats p : sorted(c, idle)) {
            org.json.JSONObject x = new org.json.JSONObject();
            x.put("key", p.key); x.put("id", p.id); x.put("team", p.team);
            if (p.team >= 0 && p.team < 4) x.put("color", TEAM_COLOR_CODES[p.team]);
            x.put("name", g.nameFor(p)); x.put("read", p.known);
            Store.RifleRecord rr = p.mac != null ? g.rifles.get(p.mac) : null;
            x.put("weapon", rr != null ? Proto.weaponName(rr.weapon) : "");
            x.put("weaponType", rr != null ? rr.weapon : -1);
            int dph = damagePerHit(p, g);
            x.put("damagePerHit", dph);
            x.put("damagePerHitFrom", rr != null ? "rifle" : dph >= 0 ? "hits" : "unknown");
            x.put("rating", p.rating()); x.put("accuracy", p.accuracy()); x.put("shots", p.shots); x.put("hits", p.hitsGiven);
            x.put("kills", p.kills); x.put("deaths", p.deaths); x.put("damageDealt", p.dmgGivenEff); x.put("overkill", p.overkill());
            x.put("damageTaken", p.dmgTakenEff); x.put("wounds", p.hitsTaken); x.put("friendlyHits", p.friendlyHits);
            x.put("friendlyDamage", p.friendlyDmg); x.put("friendlyKills", p.friendlyKills);
            x.put("deathsNoKiller", p.deathsNoKiller);
            x.put("adminDeaths", p.adminDeaths);
            x.put("deathsByAdmin", p.deathsByAdmin);
            x.put("flagCaptures", p.flagCaptures); x.put("flagDeliveries", p.flagDeliveries);
            x.put("pointCaptures", p.pointCaptures); x.put("pointFights", p.pointFights);
            x.put("bestStreak", p.bestStreak);
            x.put("revives", p.revives); x.put("heals", p.heals); x.put("ammo", p.ammo);
            if (p.startHp > 0) x.put("startHp", p.startHp);
            x.put("hitsTo", new org.json.JSONObject(p.hitsTo));
            x.put("hitsFrom", new org.json.JSONObject(p.hitsFrom));
            x.put("killsOf", new org.json.JSONObject(p.killsOf));
            x.put("killedBy", new org.json.JSONObject(p.killedBy));
            org.json.JSONArray tp = new org.json.JSONArray();
            for (Integer t : p.teamsPlayed) tp.put(t);
            x.put("teamsPlayed", tp);
            a.put(x);
        }
        return a;
    }

    // ============================================================ PDF

    /** Short PDF for players: the game total only. */
    public static File pdfShort(File dir, Analysis.Result r, Store.Game g) throws IOException {
        Pdf p = new Pdf(g, r);
        p.brief(); // players do not need the overkill
        p.summary();
        return p.save(new File(dir, safe(g.title) + ".pdf"));
    }

    /** Full PDF for the website: total, rounds, warm-up, who-hit-whom, then a sheet per player. */
    public static File pdfFull(File dir, Analysis.Result r, Store.Game g) throws IOException {
        Pdf p = new Pdf(g, r);
        p.summary();
        for (Analysis.Round rd : shownRounds(r)) {
            p.newPage(roundTitle(rd));
            if (rd.firstBlood != null && rd.firstBlood.by != null) {
                Analysis.Round prev = rd;
                long fromStart = 0;
                for (RoundInfo ri : p.info.rounds) if (ri.round == prev) fromStart = rd.firstBlood.g - (p.info.startG + ri.offsetMs);
                p.note("Первая кровь: " + keyName(r, g, rd.firstBlood.by) + " → " + keyName(r, g, rd.firstBlood.to)
                        + ", " + Ui.clock(Math.max(0, fromStart)) + " от начала раунда");
            }
            Table rt = table(roundTitle(rd), rd.players.values(), g, false);
            p.table(rt);
            Grid ff = friendlyGrid(rt.players, g);
            if (ff != null) { p.y += 6; p.grid(ff, 150); }
        }
        if (sheetPlayers(r).size() > 1) {
            p.newPage("Кто в кого попадал");
            p.note("Строка — стрелок, столбец — ID цели. " + (r.warmup() != null ? "Пристрелка не учтена." : "Вся игра."));
            List<String[]> m = matrix(r, g, true);
            Grid gr = new Grid(null, m.get(0));
            List<Analysis.PlayerStats> ps = sorted(r.total.values());
            for (int i = 1; i < m.size(); i++) gr.add(m.get(i), ps.get(i - 1).team, false);
            p.grid(gr, 110);
        }
        for (Analysis.PlayerStats ps : sheetPlayers(r)) p.player(ps);
        return p.save(new File(dir, safe(g.title) + " (подробно).pdf"));
    }

    /**
     * Page-flowing PDF writer (A4 landscape) in the look of the official report (see PdfArt): every page has
     * the title band; tables flow over pages under the same title.
     */
    private static class Pdf {
        static final int W = PdfArt.W, H = PdfArt.H;
        static final float MM = PdfArt.MM, M = PdfArt.LEFT, ROW = 13;
        final PdfDocument doc = new PdfDocument();
        final Store.Game g;
        final Analysis.Result r;
        final Info info;
        final Analysis.PlayerStats[] aw;
        final String date;
        PdfDocument.Page page;
        Canvas c;
        float y;
        int pageNo;
        String title = "";
        final Paint big = PdfArt.text(18, PdfArt.FG), sub = PdfArt.text(11, PdfArt.FG), head = PdfArt.text(7.5f, PdfArt.FG2);
        final Paint cell = PdfArt.text(9, PdfArt.FG), bold = PdfArt.text(9, PdfArt.FG), grey = PdfArt.text(9, PdfArt.FG2);
        final Paint label = PdfArt.text(9, PdfArt.FG), value = PdfArt.text(12, PdfArt.FG), section = PdfArt.text(14, PdfArt.FG);
        final Paint line = new Paint();

        Pdf(Store.Game g, Analysis.Result r) {
            this.g = g;
            this.r = r;
            info = info(r, g);
            aw = awards(totalTable(r, g).players);
            date = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(g.when()));
            bold.setTypeface(Typeface.DEFAULT_BOLD);
            line.setColor(PdfArt.LINE);
        }

        /** New page with the title band; content starts under it. */
        void newPage(String t) {
            if (page != null) doc.finishPage(page);
            pageNo++;
            title = t;
            page = doc.startPage(new PdfDocument.PageInfo.Builder(W, H, pageNo).create());
            c = page.getCanvas();
            boolean auto = g.title.equals(Store.autoTitle(g.when())) || g.title.equals(Store.autoTitle(g.created));
            PdfArt.page(c, t, "Статистика от " + date + (auto ? "" : " · " + g.title), pageNo, g.gameId);
            y = PdfArt.TOP;
        }

        /** Make room for h points, continuing on a new page under the same title. Returns true if a page was started. */
        boolean room(float h) {
            if (page != null && y + h <= PdfArt.BOTTOM) return false;
            newPage(title);
            return true;
        }

        void note(String s) {
            for (String l : wrap(s, grey, W - 2 * M)) { c.drawText(l, M, y, grey); y += ROW; }
            y += 6;
        }

        void subheading(String s, float x) {
            y += 6;
            c.drawText(PdfArt.upper(s), x, y, sub);
            y += 16;
        }

        void teamDot(float x, int team) {
            PdfArt.dot(c, team, x + 5, y - 3, 4);
        }

        /** First page: times, teams, achievements (with their symbols) and the total table. */
        void summary() {
            newPage(totalTitle(r));
            c.drawText(PdfArt.upper(infoLine(info)), M, y, grey);
            y += ROW;
            List<String> rl = roundLines(info);
            if (!rl.isEmpty()) for (String l : wrap(PdfArt.upper(join(" · ", rl)), grey, W - 2 * M)) { c.drawText(l, M, y, grey); y += ROW; }
            Table t = totalTable(r, g);
            Map<Integer, Double> tr = teamRatings(t.players);
            if (!tr.isEmpty()) {
                y += 6;
                float x = M;
                for (Map.Entry<Integer, Double> e : tr.entrySet()) {
                    double acc = 0;
                    int n = 0;
                    for (Analysis.PlayerStats p : t.players) if (p.known && p.team == e.getKey()) { acc += p.accuracy(); n++; }
                    String s = PdfArt.upper(Proto.teamName(e.getKey())) + "  " + String.format(Locale.US, "%.1f", e.getValue())
                            + "   ТОЧНОСТЬ " + String.format(Locale.US, "%.1f%%", n > 0 ? acc / n : 0);
                    teamDot(x, e.getKey());
                    c.drawText(s, x + 13, y, cell);
                    x += 13 + cell.measureText(s) + 28;
                }
                y += ROW;
            }
            Analysis.PlayerStats streak = null;
            for (Analysis.PlayerStats p : t.players) if (p.bestStreak >= 2 && (streak == null || p.bestStreak > streak.bestStreak)) streak = p;
            if (streak != null) {
                c.drawText(PdfArt.upper("Лучшая серия: " + g.displayName(streak) + " — " + streak.bestStreak + " убийств за одну жизнь"), M, y, grey);
                y += ROW;
            }
            // achievements: a row of symbols like the official page, smaller
            float colW = (W - 2 * M) / 6, top = y + 4;
            for (int k = 0; k < 6; k++) {
                float cx = M + colW * k + colW / 2;
                Analysis.PlayerStats p = aw[k];
                PdfArt.icon(c, PdfArt.AWARD_ICON[k], cx, top + 7 * MM, 13 * MM, p != null ? PdfArt.FG : PdfArt.DIM);
                centered(PdfArt.upper(AWARDS[k]), head, cx, top + 17.5f * MM);
                centered(p != null ? PdfArt.upper(g.displayName(p)) : "—", sub, cx, top + 23 * MM);
                centered(p != null ? PdfArt.upper(awardValue(k, p)) : "", head, cx, top + 27.5f * MM);
            }
            y = top + 34 * MM;
            table(t);
            Grid ff = friendlyGrid(t.players, g);
            if (ff != null) { y += 6; grid(ff, 150); }
        }

        void centered(String s, Paint p, float cx, float yy) {
            s = fit(s, p, (W - 2 * M) / 6 - 6);
            c.drawText(s, cx - p.measureText(s) / 2, yy, p);
        }

        static final float[] WIDTHS = {26, 110, 66, 108, 48, 46, 44, 46, 48, 50, 44, 50, 54, 46}; // = page minus margins
        static final int OVERKILL = 11;
        /** Columns of the player tables drawn, with their widths (always the full page width). */
        float[] widths = WIDTHS.clone();

        /** Short report: no "Перелив" column; the weapon column gets its width. */
        void brief() {
            widths[3] += widths[OVERKILL];
            widths[OVERKILL] = 0;
        }

        void table(Table t) {
            float scale = (W - 2 * M) / 786f;
            room(2 * (ROW + 4));
            tableHead(scale);
            for (int i = 0; i < t.rows.size(); i++) {
                if (room(ROW + 4)) tableHead(scale);
                String[] row = t.rows.get(i);
                Analysis.PlayerStats p = t.players.get(i);
                float x = M;
                Paint pc = p.known ? cell : grey;
                for (int k = 0; k < row.length; k++) {
                    float w = widths[k] * scale;
                    if (w <= 0) continue;
                    String v = k == 1 || k == 2 || k == 3 ? PdfArt.upper(row[k]) : row[k];
                    if (k == 2) {
                        teamDot(x, p.team);
                        c.drawText(fit(v, pc, w - 14), x + 13, y, pc);
                    } else {
                        c.drawText(fit(v, pc, w - 4), x + 2, y, pc);
                    }
                    x += w;
                }
                rule(M, W - M);
            }
        }

        void tableHead(float scale) {
            float x = M;
            for (int k = 0; k < HEAD.length; k++) {
                float w = widths[k] * scale;
                if (w <= 0) continue;
                c.drawText(fit(PdfArt.upper(HEAD[k]), head, w - 2), x + 2, y, head);
                x += w;
            }
            rule(M, W - M);
        }

        void rule(float x0, float x1) {
            y += 4;
            c.drawLine(x0, y, x1, y, line);
            y += ROW;
        }

        static float height(Grid gr) {
            return 22 + (Math.max(1, gr.rows.size()) + 1) * (ROW + 4) + 4;
        }

        /** A Grid that may flow over pages, full width. */
        void grid(Grid gr, float firstW) {
            room(gr.title != null ? 22 + 3 * (ROW + 4) : 2 * (ROW + 4));
            grid(gr, M, W - 2 * M, firstW, true);
        }

        /** Two grids side by side when they fit on one page, otherwise one under the other. */
        void pair(Grid a, Grid b, float firstW) {
            float h = Math.max(height(a), height(b));
            if (h > PdfArt.BOTTOM - PdfArt.TOP) { grid(a, firstW); grid(b, firstW); return; }
            if (y + h > PdfArt.BOTTOM) newPage(title);
            float half = (W - 2 * M - 16) / 2, y0 = y;
            grid(a, M, half, firstW, false);
            float ya = y;
            y = y0;
            grid(b, M + half + 16, half, firstW, false);
            y = Math.max(y, ya);
        }

        /** First column firstW points, the others share the rest of width (at most 60 each). */
        void grid(Grid gr, float x0, float width, float firstW, boolean flow) {
            if (gr.title != null) subheading(gr.title, x0);
            if (gr.rows.isEmpty()) {
                c.drawText("—", x0 + 2, y, grey);
                y += ROW + 4;
                return;
            }
            int n = gr.head.length;
            float other = Math.min(60, (width - firstW) / Math.max(1, n - 1));
            float right = x0 + firstW + other * (n - 1);
            String[] uh = new String[n];
            for (int k = 0; k < n; k++) uh[k] = PdfArt.upper(gr.head[k]);
            gridRow(uh, -1, head, x0, firstW, other, right);
            for (int i = 0; i < gr.rows.size(); i++) {
                if (flow && room(ROW + 4)) gridRow(uh, -1, head, x0, firstW, other, right);
                gridRow(gr.rows.get(i), gr.rowTeam.get(i), gr.strongRows.contains(i) ? bold : cell, x0, firstW, other, right);
            }
            y += 4;
        }

        void gridRow(String[] row, int team, Paint pc, float x0, float firstW, float other, float right) {
            float x = x0;
            String first = pc == head ? row[0] : PdfArt.upper(row[0]);
            if (team >= 0) {
                teamDot(x, team);
                c.drawText(fit(first, pc, firstW - 16), x + 13, y, pc);
            } else {
                c.drawText(fit(first, pc, firstW - 4), x + 2, y, pc);
            }
            x += firstW;
            for (int k = 1; k < row.length; k++) {
                c.drawText(fit(pc == head ? row[k] : PdfArt.upper(row[k]), pc, other - 4), x + 2, y, pc);
                x += other;
            }
            y += 4;
            c.drawLine(x0, y, right, y, line);
            y += ROW;
        }

        /** Label left, value right-aligned — the official "СТАТИСТИЧЕСКИЕ ДАННЫЕ" lines; positions in mm. */
        void statPair(String l, String v, float x1, float x2, float yMm) {
            c.drawText(fit(PdfArt.upper(l), label, (x2 - x1) * MM - 40), x1 * MM, yMm * MM, label);
            c.drawText(v, x2 * MM - value.measureText(v), yMm * MM, value);
        }

        /**
         * Player sheet in the official layout: name with team dot and achievement symbols, the statistics
         * column on the left, who he hit / who hit him on the right (game total). Then this app's own
         * detail: a line per round and the opponent tables by round.
         */
        void player(Analysis.PlayerStats p) {
            newPage("Подробная статистика игрока");
            Store.RifleRecord rr = p.mac != null ? g.rifles.get(p.mac) : null;
            PdfArt.dot(c, p.team, 18 * MM, 57 * MM, 3 * MM);
            c.drawText(fit(PdfArt.upper(g.displayName(p)), big, 105 * MM), 24 * MM, 60 * MM, big);
            c.drawText(PdfArt.upper("ID " + p.id + " · " + teamsText(p) + (rr != null ? " · " + Proto.weaponName(rr.weapon) : " · автомат не считан")),
                    24 * MM, 66 * MM, grey);
            float[] ix = {132, 157, 182, 207, 232, 257};
            for (int k = 0; k < 6; k++) {
                boolean won = aw[k] != null && aw[k].key.equals(p.key);
                PdfArt.icon(c, PdfArt.AWARD_ICON[k], (ix[k] + 10) * MM, 57 * MM, 20 * MM, won ? PdfArt.ACCENT : PdfArt.DIM);
            }
            c.drawText("СТАТИСТИЧЕСКИЕ ДАННЫЕ", 15 * MM, 84 * MM, section);
            c.drawText("ПОПАДАНИЯ: В КОГО", 132 * MM, 84 * MM, section);
            c.drawText("РАНЕНИЯ: ОТ КОГО", 219 * MM, 84 * MM, section);
            int dph = damagePerHit(p, g);
            String[][] rows = {
                    {"Рейтинг", String.format(Locale.US, "%.2f", p.rating())},
                    {"Убийств", String.valueOf(p.kills)},
                    {"Точность", String.format(Locale.US, "%.2f%%", p.accuracy())},
                    {"Выстрелов", String.valueOf(p.shots)},
                    {"Всего попаданий", String.valueOf(p.hitsGiven)},
                    {"Урон за попадание", dph >= 0 ? String.valueOf(dph) : "—"},
                    {"Нанесено урона", String.valueOf(p.dmgGivenEff)},
                    {"Перелив при добивании", String.valueOf(p.overkill())},
                    {"Всего ранений", String.valueOf(p.hitsTaken)},
                    {"Смертей", p.deaths + (p.deathsByAdmin > 0 ? " (" + p.deathsByAdmin + " от пульта в бою)" : "")
                            + (p.adminDeaths > 0 ? "  (+" + p.adminDeaths + " от админа)" : "")},
                    {"Получено урона", String.valueOf(p.dmgTakenEff)},
                    {"По своим: попад. / урон", p.friendlyHits + " / " + p.friendlyDmg},
                    {"Лучшая серия убийств", String.valueOf(p.bestStreak)},
                    {"Лечений и оживлений", String.valueOf(p.heals + p.revives)},
                    {"Пополнено боезапасов", String.valueOf(p.ammo)},
                    {"Флаг: захваты / доставки", p.flagCaptures + " / " + p.flagDeliveries},
                    {"Точка: перехваты / участие", p.pointCaptures + " / " + p.pointFights},
            };
            // the flag and point lines only for the games that had them
            List<String[]> list = new ArrayList<String[]>();
            for (int i = 0; i < rows.length; i++) {
                if (i == rows.length - 2 && p.flagCaptures + p.flagDeliveries == 0) continue;
                if (i == rows.length - 1 && p.pointCaptures + p.pointFights == 0) continue;
                list.add(rows[i]);
            }
            rows = list.toArray(new String[0][]);
            int shown = rows.length;
            float ym = 93, step = Math.min(6.7f, 100f / shown);
            for (int i = 0; i < shown; i++) { statPair(rows[i][0], rows[i][1], 15, 100, ym); ym += step; }
            sideList(r.total.get(p.key) != null ? r.total.get(p.key).hitsTo : null, 132, 195);
            sideList(r.total.get(p.key) != null ? r.total.get(p.key).hitsFrom : null, 219, 282);
            // this app's own detail on the next page: a line per round and the opponent tables by round
            List<Grid> gs = playerGrids(r, g, p.key);
            if (gs.size() == 5) {
                newPage("По раундам · " + g.displayName(p));
                grid(gs.get(0), 90);
                pair(gs.get(1), gs.get(2), 120);
                pair(gs.get(3), gs.get(4), 120);
            } else if (!gs.get(2).rows.isEmpty() || !gs.get(3).rows.isEmpty()) {
                newPage("Убийства · " + g.displayName(p));
                pair(gs.get(2), gs.get(3), 120);
            }
        }

        /** Up to 13 names with counts, most first (like the official lists); the rest as "ещё N". */
        void sideList(Map<String, Integer> m, float x1, float x2) {
            if (m == null || m.isEmpty()) { statPair("—", "", x1, x2, 93); return; }
            List<Map.Entry<String, Integer>> l = new ArrayList<Map.Entry<String, Integer>>(m.entrySet());
            Collections.sort(l, new Comparator<Map.Entry<String, Integer>>() {
                public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); }
            });
            float ym = 93;
            for (int i = 0; i < l.size() && i < 13; i++) {
                String k = l.get(i).getKey();
                if (i == 12 && l.size() > 13) { statPair("ещё " + (l.size() - 12), "", x1, x2, ym); break; }
                Analysis.PlayerStats o = r.total.get(k);
                String n = o != null ? g.displayName(o) : keyName(r, g, k);
                statPair(n, String.valueOf(l.get(i).getValue()), x1, x2, ym);
                ym += 6.7f;
            }
        }

        File save(File f) throws IOException {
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
    }

    private static List<String> wrap(String s, Paint p, float w) {
        List<String> out = new ArrayList<String>();
        String cur = "";
        for (String word : s.split(" ")) {
            String t = cur.length() == 0 ? word : cur + " " + word;
            if (p.measureText(t) > w && cur.length() > 0) { out.add(cur); cur = word; } else cur = t;
        }
        if (cur.length() > 0) out.add(cur);
        return out;
    }

    static String join(String sep, List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String x : l) sb.append(sb.length() > 0 ? sep : "").append(x);
        return sb.toString();
    }

    private static String fit(String s, Paint p, float w) {
        if (s == null) return "";
        if (p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }
}
