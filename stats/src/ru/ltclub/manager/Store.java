package ru.ltclub.manager;

import ru.ltclub.common.*;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Crash-safe storage.
 * games/<gameId>/game.json            - title, player names, disabled round boundaries
 * games/<gameId>/rifles/<mac>.json    - one file per rifle, written only after a complete reading
 * Every file is written to a temp file first and then renamed, so a crash or a lost connection
 * can never leave a half-written file. A damaged file is skipped, never crashes the app.
 */
public class Store {

    public static class RifleRecord {
        public String mac;
        public int id, team, maxHp = 100, damageIdx = -1, weapon;
        public String firmware = "";
        public long serial;
        public long lastRead;
        public List<byte[]> parts = new ArrayList<byte[]>();
        public List<Long> partTimes = new ArrayList<Long>();

        public int events() {
            int n = 0;
            for (byte[] p : parts) n += p.length / 6;
            return n;
        }

        public Analysis.RifleLog toLog() {
            Analysis.RifleLog l = new Analysis.RifleLog();
            l.mac = mac; l.id = id; l.team = team; l.maxHp = maxHp; l.damageIdx = damageIdx; l.weapon = weapon;
            l.tickMs = 0; // the clock tick differs between firmware versions: told from the log
            l.parts.addAll(parts);
            return l;
        }
    }

    public static class Game {
        public String id;
        /** Permanent id of the game (UUID): the same in every export, so other apps update instead of duplicating. */
        public String gameId;
        public String title;
        public long created;                  // when the game was created in the app (first reading)
        public long startWall = -1;           // when the game actually started, entered by the instructor

        /** Date and time shown for the game: the instructor's start if entered, else the first reading. */
        public long when() { return startWall > 0 ? startWall : created; }
        public Map<String, String> names = new HashMap<String, String>(); // "id:N" or "mac:XX"
        public List<Analysis.Anchor> disabled = new ArrayList<Analysis.Anchor>(); // switched-off automatic boundaries
        public List<Analysis.Anchor> manual = new ArrayList<Analysis.Anchor>();   // boundaries added by hand
        public Analysis.Anchor clockAnchor;   // moment the wall-clock start time is tied to
        /** clockAnchor was marked on the round scale as the start of the game (cuts off the warm-up); null: games before 0.11. */
        public Boolean startMarked;
        public int clockMinutes = -1;         // its wall-clock time, minutes since midnight (optional)
        public int pauseSplit = -1;           // -1 default from settings, 0 off, 1 on
        public boolean noRounds;              // instructor chose "no rounds": one total for the whole game
        /** First rounds that are warm-up (not in the total); -1: games before 0.11 — the part before the first marker. */
        public int warmupRounds = -1;
        /** Rounds only from parts that are play (Analysis.Settings.playRounds); false: games read before 0.13 keep their rounds. */
        public boolean playRounds;
        /** Analysis.Settings.adminKillsCount; false: games read before 0.16 count as they did. */
        public boolean adminKillsCount;
        public List<Analysis.TeamFix> teamFixes = new ArrayList<Analysis.TeamFix>(); // team corrections
        public List<Analysis.RoundMark> ffaRounds = new ArrayList<Analysis.RoundMark>(); // "каждый сам за себя"
        public List<Analysis.Anchor> forcedSegments = new ArrayList<Analysis.Anchor>();  // logs included by hand
        public List<String> includedShooters = new ArrayList<String>(); // unread shooters ("id:N") marked as players
        public Map<String, RifleRecord> rifles = new HashMap<String, RifleRecord>();
        public List<String> loadErrors = new ArrayList<String>();
        public int playersCount;          // from meta (cheap listing)
        public List<Integer> teams = new ArrayList<Integer>();

        public String nameFor(Analysis.PlayerStats p) {
            String n = null;
            if (p.mac != null) n = names.get("mac:" + p.mac);
            if (n == null || n.length() == 0) n = names.get("id:" + p.id);
            return n == null ? "" : n;
        }

        public String displayName(Analysis.PlayerStats p) {
            String n = nameFor(p);
            if (n.length() > 0) return n;
            return "ID " + p.id + (p.known ? "" : " (не считан)");
        }
    }

    public enum MergeResult { NEW, REPLACED, SAME, APPENDED }

    private final Context ctx;
    private final File root;

    public Store(Context ctx) {
        this.ctx = ctx;
        this.root = new File(ctx.getFilesDir(), "games");
        root.mkdirs();
    }

    // ------------------------------------------------------------ games

    public Game createGame() throws IOException {
        Game g = new Game();
        g.created = System.currentTimeMillis();
        g.id = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(g.created));
        g.title = autoTitle(g.created);
        g.gameId = java.util.UUID.randomUUID().toString();
        g.warmupRounds = analysisSettings().warmupRounds; // the club's usual number, changeable per game
        g.playRounds = true;
        g.adminKillsCount = true;
        // names are not carried over: every game has its own players
        saveGameMeta(g);
        return g;
    }

    /** Light list (meta only), newest first. */
    public static String autoTitle(long t) {
        return "Игра от " + new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(t));
    }

    /** Set the real start of the game; an automatic title follows it, a title typed by the instructor stays. */
    public void setStart(Game g, long start) throws IOException {
        if (g.title.equals(autoTitle(g.when())) || g.title.equals(autoTitle(g.created))) g.title = autoTitle(start);
        g.startWall = start;
        saveGameMeta(g);
    }

    public List<Game> listGames() {
        List<Game> out = new ArrayList<Game>();
        File[] dirs = root.listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            Game g = new Game();
            g.id = d.getName();
            g.title = g.id;
            try {
                JSONObject o = new JSONObject(readText(new File(d, "game.json")));
                g.title = o.optString("title", g.id);
                g.created = o.optLong("created", d.lastModified());
                g.startWall = o.optLong("startWall", -1);
                g.playersCount = o.optInt("players", 0);
                JSONArray tm = o.optJSONArray("teams");
                if (tm != null) for (int i = 0; i < tm.length(); i++) g.teams.add(tm.optInt(i));
            } catch (Exception e) {
                g.created = d.lastModified();
                g.loadErrors.add("game.json повреждён");
            }
            File[] rf = new File(d, "rifles").listFiles();
            if (rf != null) for (File f : rf) if (f.getName().endsWith(".json")) g.rifles.put(f.getName(), null);
            out.add(g);
        }
        Collections.sort(out, new Comparator<Game>() {
            public int compare(Game a, Game b) { return Long.compare(b.when(), a.when()); }
        });
        return out;
    }

    public Game loadGame(String id) {
        File d = new File(root, id);
        if (!d.isDirectory()) return null;
        Game g = new Game();
        g.id = id;
        g.title = id;
        boolean metaDamaged = false;
        try {
            readMeta(new JSONObject(readText(new File(d, "game.json"))), g, d.lastModified());
        } catch (Exception e) {
            metaDamaged = true;
            g.created = d.lastModified();
            g.loadErrors.add("Файл описания игры повреждён — имена игроков могли потеряться");
        }
        File[] rf = new File(d, "rifles").listFiles();
        if (rf != null) {
            for (File f : rf) {
                if (!f.getName().endsWith(".json")) continue;
                try {
                    RifleRecord r = parseRifle(new JSONObject(readText(f)));
                    g.rifles.put(r.mac, r);
                } catch (Exception e) {
                    g.loadErrors.add("Пропущен повреждённый файл " + f.getName());
                }
            }
        }
        if (g.gameId == null || g.gameId.length() == 0) {
            // games of earlier versions get their id once, and keep it from then on
            g.gameId = java.util.UUID.randomUUID().toString();
            if (!metaDamaged) {
                try { saveGameMeta(g); } catch (IOException ignored) { }
            }
        }
        return g;
    }

    /** The instructor's settings of a game (game.json, or "setup" of a full export) into g. */
    public static void readMeta(JSONObject o, Game g, long modified) throws JSONException {
        g.title = o.optString("title", g.id);
        g.created = o.optLong("created", modified);
        g.startWall = o.optLong("startWall", -1);
        g.gameId = o.optString("gameId", "");
        JSONObject n = o.optJSONObject("names");
        if (n != null) {
            Iterator<String> it = n.keys();
            while (it.hasNext()) { String k = it.next(); g.names.put(k, n.optString(k)); }
        }
        readAnchors(o.optJSONArray("disabledAnchors"), g.disabled);
        readAnchors(o.optJSONArray("manualAnchors"), g.manual);
        readAnchors(o.optJSONArray("forcedSegments"), g.forcedSegments);
        JSONArray inc = o.optJSONArray("includedShooters");
        if (inc != null) for (int i = 0; i < inc.length(); i++) g.includedShooters.add(inc.optString(i));
        JSONObject ca = o.optJSONObject("clockAnchor");
        if (ca != null) {
            g.clockAnchor = new Analysis.Anchor(ca.optString("mac"), ca.optInt("seg"), ca.optLong("t"));
            if (o.has("startMarked")) g.startMarked = o.optBoolean("startMarked");
            g.clockMinutes = o.optInt("clockMinutes", -1);
        }
        g.pauseSplit = o.optInt("pauseSplit", -1);
        g.noRounds = o.optBoolean("noRounds", false);
        // 0.10.2 had a yes/no "no warm-up"
        g.warmupRounds = o.has("warmupRounds") ? o.optInt("warmupRounds", -1) : o.optBoolean("noWarmup", false) ? 0 : -1;
        g.playRounds = o.optBoolean("playRounds", false);
        g.adminKillsCount = o.optBoolean("adminKillsCount", false);
        JSONArray tf = o.optJSONArray("teamFixes");
        if (tf != null) for (int i = 0; i < tf.length(); i++) {
            JSONObject x = tf.getJSONObject(i);
            Analysis.TeamFix f = new Analysis.TeamFix();
            f.key = x.getString("key");
            f.team = x.getInt("team");
            f.firstRound = x.optBoolean("firstRound", false);
            JSONObject ra = x.optJSONObject("round");
            if (ra != null) f.round = new Analysis.Anchor(ra.optString("mac"), ra.optInt("seg"), ra.optLong("t"));
            g.teamFixes.add(f);
        }
        JSONArray ff = o.optJSONArray("ffaRounds");
        if (ff != null) for (int i = 0; i < ff.length(); i++) {
            JSONObject x = ff.getJSONObject(i);
            Analysis.RoundMark m = new Analysis.RoundMark();
            m.wholeGame = x.optBoolean("wholeGame", false);
            m.firstRound = x.optBoolean("firstRound", false);
            JSONObject ra = x.optJSONObject("round");
            if (ra != null) m.round = new Analysis.Anchor(ra.optString("mac"), ra.optInt("seg"), ra.optLong("t"));
            g.ffaRounds.add(m);
        }
    }

    /** game.json: the title, names and every setting the instructor made (also "setup" of a full export). */
    static JSONObject metaJson(Game g) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("title", g.title);
        if (g.gameId != null) o.put("gameId", g.gameId);
        o.put("created", g.created);
        o.put("startWall", g.startWall);
        JSONObject n = new JSONObject();
        for (Map.Entry<String, String> e : g.names.entrySet()) n.put(e.getKey(), e.getValue());
        o.put("names", n);
        o.put("disabledAnchors", writeAnchors(g.disabled));
        o.put("manualAnchors", writeAnchors(g.manual));
        o.put("forcedSegments", writeAnchors(g.forcedSegments));
        JSONArray inc = new JSONArray();
        for (String k : g.includedShooters) inc.put(k);
        o.put("includedShooters", inc);
        if (g.clockAnchor != null) {
            JSONObject ca = new JSONObject();
            ca.put("mac", g.clockAnchor.mac); ca.put("seg", g.clockAnchor.seg); ca.put("t", g.clockAnchor.t);
            o.put("clockAnchor", ca);
            if (g.startMarked != null) o.put("startMarked", g.startMarked.booleanValue());
            o.put("clockMinutes", g.clockMinutes);
        }
        o.put("pauseSplit", g.pauseSplit);
        o.put("noRounds", g.noRounds);
        o.put("warmupRounds", g.warmupRounds);
        o.put("playRounds", g.playRounds);
        o.put("adminKillsCount", g.adminKillsCount);
        JSONArray tf = new JSONArray();
        for (Analysis.TeamFix f : g.teamFixes) {
            JSONObject x = new JSONObject();
            x.put("key", f.key);
            x.put("team", f.team);
            x.put("firstRound", f.firstRound);
            if (f.round != null) {
                JSONObject ra = new JSONObject();
                ra.put("mac", f.round.mac); ra.put("seg", f.round.seg); ra.put("t", f.round.t);
                x.put("round", ra);
            }
            tf.put(x);
        }
        o.put("teamFixes", tf);
        JSONArray ff = new JSONArray();
        for (Analysis.RoundMark m : g.ffaRounds) {
            JSONObject x = new JSONObject();
            x.put("wholeGame", m.wholeGame);
            x.put("firstRound", m.firstRound);
            if (m.round != null) {
                JSONObject ra = new JSONObject();
                ra.put("mac", m.round.mac); ra.put("seg", m.round.seg); ra.put("t", m.round.t);
                x.put("round", ra);
            }
            ff.put(x);
        }
        o.put("ffaRounds", ff);
        if (!g.rifles.isEmpty() && !g.rifles.containsValue(null)) {
            java.util.TreeSet<Integer> ts = new java.util.TreeSet<Integer>();
            for (RifleRecord r : g.rifles.values()) ts.add(r.team);
            g.teams = new ArrayList<Integer>(ts);
            g.playersCount = g.rifles.size();
        }
        JSONArray tm = new JSONArray();
        for (Integer t : g.teams) tm.put(t);
        o.put("teams", tm);
        o.put("players", g.playersCount);
        return o;
    }

    public void saveGameMeta(Game g) throws IOException {
        try {
            writeAtomic(new File(new File(root, g.id), "game.json"), metaJson(g).toString().getBytes("UTF-8"));
        } catch (JSONException e) {
            throw new IOException(e.toString());
        }
    }

    /** The game on this phone with this permanent id, or null. */
    public Game findByGameId(String gameId) {
        File[] dirs = root.listFiles();
        if (dirs == null || gameId == null || gameId.length() == 0) return null;
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            try {
                if (gameId.equals(new JSONObject(readText(new File(d, "game.json"))).optString("gameId"))) return loadGame(d.getName());
            } catch (Exception ignored) { }
        }
        return null;
    }

    /** Why a file is no game that can be opened here (null: it can). */
    public static String importProblem(JSONObject o) {
        if (!"ltclub-game".equals(o.optString("format"))) return "Это не выгрузка «Лазертаг Статистики»";
        JSONArray rs = o.optJSONArray("rifles");
        boolean logs = rs != null && rs.length() > 0;
        if (logs) for (int i = 0; i < rs.length(); i++) {
            JSONObject r = rs.optJSONObject(i);
            if (r == null || r.optJSONArray("rawLogParts") == null) logs = false;
        }
        return logs ? null : "В файле нет журналов автоматов. Откройте выгрузку «JSON полный (с логами автоматов)» — "
                + "только из неё игру можно пересчитать и править";
    }

    /**
     * A game read on another phone, from its full export: the rifles' logs and — exports from 0.14 on, "setup" —
     * every setting the instructor made there (rounds, start, teams, included pieces). Older exports carry only the
     * title and the names: the rounds are made again, as for a new game. Saved as a new game on this phone; the
     * game replaceId (the same game read before) is deleted once the new one is safely written.
     */
    public Game importGame(JSONObject o, String replaceId) throws IOException {
        try {
            Game g = new Game();
            long now = System.currentTimeMillis();
            JSONObject setup = o.optJSONObject("setup");
            if (setup != null) {
                readMeta(setup, g, now);
            } else {
                g.title = o.optString("title", autoTitle(now));
                g.created = o.optLong("created", now);
                g.gameId = o.optString("gameId", "");
                JSONObject n = o.optJSONObject("names");
                if (n != null) {
                    Iterator<String> it = n.keys();
                    while (it.hasNext()) { String k = it.next(); g.names.put(k, n.optString(k)); }
                }
                g.warmupRounds = analysisSettings().warmupRounds;
                g.playRounds = true;
            }
            if (g.gameId == null || g.gameId.length() == 0) g.gameId = java.util.UUID.randomUUID().toString();
            String base = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(now));
            g.id = base;
            for (int k = 2; new File(root, g.id).exists(); k++) g.id = base + "-" + k;
            JSONArray rs = o.getJSONArray("rifles");
            for (int i = 0; i < rs.length(); i++) {
                RifleRecord r = rifleFromExport(rs.getJSONObject(i));
                writeRifle(g, r);
                g.rifles.put(r.mac, r);
            }
            saveGameMeta(g);
            if (replaceId != null && !replaceId.equals(g.id)) deleteGame(replaceId);
            return g;
        } catch (JSONException e) {
            throw new IOException("Файл повреждён: " + e.getMessage());
        }
    }

    /** A rifle of a full export ("rifles" with "rawLogParts") as this phone stores it. */
    public static RifleRecord rifleFromExport(JSONObject x) throws JSONException {
        RifleRecord r = new RifleRecord();
        r.mac = x.getString("mac");
        r.id = x.optInt("id"); r.team = x.optInt("team"); r.maxHp = x.optInt("maxHp", 100);
        r.damageIdx = Proto.damageIndexOf(x.optInt("damage", -1));
        r.weapon = x.optInt("weaponType", 0);
        r.firmware = x.optString("firmware", "");
        r.serial = x.optLong("serial", 0);
        r.lastRead = x.optLong("lastRead", 0);
        JSONArray parts = x.getJSONArray("rawLogParts");
        JSONArray times = x.optJSONArray("partTimes");
        for (int k = 0; k < parts.length(); k++) {
            byte[] b = Proto.unhex(parts.getString(k));
            if (b.length % 6 != 0) b = Arrays.copyOf(b, b.length - (b.length % 6));
            r.parts.add(b);
            r.partTimes.add(times != null ? times.optLong(k) : 0L);
        }
        return r;
    }

    public void deleteGame(String id) {
        deleteRecursive(new File(root, id));
    }

    public void deleteRifle(Game g, String mac) {
        new File(new File(new File(root, g.id), "rifles"), fileName(mac)).delete();
        g.rifles.remove(mac);
        try { saveGameMeta(g); } catch (IOException ignored) { }
    }

    /**
     * Store a complete reading of one rifle.
     * Same rifle read again: a log that extends the stored one replaces it; an identical or shorter
     * one changes nothing; a different log (statistics were cleared in between) is kept as a new part.
     */
    public MergeResult saveReading(Game g, RifleRecord fresh, byte[] log) throws IOException {
        RifleRecord r = g.rifles.get(fresh.mac);
        MergeResult res;
        if (r == null) {
            r = fresh;
            r.parts.clear();
            r.partTimes.clear();
            r.parts.add(log);
            r.partTimes.add(System.currentTimeMillis());
            res = MergeResult.NEW;
        } else {
            res = MergeResult.APPENDED;
            for (int i = 0; i < r.parts.size(); i++) {
                byte[] p = r.parts.get(i);
                if (startsWith(log, p)) {
                    if (log.length == p.length) {
                        res = MergeResult.SAME;
                    } else {
                        r.parts.set(i, log);
                        r.partTimes.set(i, System.currentTimeMillis());
                        res = MergeResult.REPLACED;
                    }
                    break;
                }
                if (startsWith(p, log)) { res = MergeResult.SAME; break; }
            }
            if (res == MergeResult.APPENDED && log.length >= 6) {
                r.parts.add(log);
                r.partTimes.add(System.currentTimeMillis());
            }
            r.id = fresh.id; r.team = fresh.team; r.maxHp = fresh.maxHp; r.damageIdx = fresh.damageIdx;
            r.weapon = fresh.weapon; r.firmware = fresh.firmware; r.serial = fresh.serial;
        }
        r.lastRead = System.currentTimeMillis();
        writeRifle(g, r);
        g.rifles.put(r.mac, r);
        try { saveGameMeta(g); } catch (IOException ignored) { } // summary only; data is already safe
        return res;
    }

    private void writeRifle(Game g, RifleRecord r) throws IOException {
        try {
            JSONObject o = new JSONObject();
            o.put("mac", r.mac); o.put("id", r.id); o.put("team", r.team); o.put("maxHp", r.maxHp);
            o.put("damageIdx", r.damageIdx); o.put("weapon", r.weapon); o.put("firmware", r.firmware);
            o.put("serial", r.serial); o.put("lastRead", r.lastRead);
            JSONArray parts = new JSONArray();
            for (int i = 0; i < r.parts.size(); i++) {
                JSONObject p = new JSONObject();
                p.put("hex", Proto.hex(r.parts.get(i)));
                p.put("time", i < r.partTimes.size() ? r.partTimes.get(i) : 0);
                parts.put(p);
            }
            o.put("parts", parts);
            writeAtomic(new File(new File(new File(root, g.id), "rifles"), fileName(r.mac)), o.toString().getBytes("UTF-8"));
        } catch (JSONException e) {
            throw new IOException(e.toString());
        }
    }

    private static RifleRecord parseRifle(JSONObject o) throws JSONException {
        RifleRecord r = new RifleRecord();
        r.mac = o.getString("mac");
        r.id = o.optInt("id"); r.team = o.optInt("team"); r.maxHp = o.optInt("maxHp", 100);
        r.damageIdx = o.optInt("damageIdx", -1); r.weapon = o.optInt("weapon"); r.firmware = o.optString("firmware");
        r.serial = o.optLong("serial"); r.lastRead = o.optLong("lastRead");
        JSONArray parts = o.optJSONArray("parts");
        if (parts != null) {
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.getJSONObject(i);
                byte[] b = Proto.unhex(p.optString("hex"));
                if (b.length % 6 != 0) b = Arrays.copyOf(b, b.length - (b.length % 6));
                r.parts.add(b);
                r.partTimes.add(p.optLong("time"));
            }
        }
        return r;
    }

    private static void readAnchors(JSONArray a, List<Analysis.Anchor> out) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            out.add(new Analysis.Anchor(x.optString("mac"), x.optInt("seg"), x.optLong("t")));
        }
    }

    private static JSONArray writeAnchors(List<Analysis.Anchor> l) throws JSONException {
        JSONArray a = new JSONArray();
        for (Analysis.Anchor an : l) {
            JSONObject x = new JSONObject();
            x.put("mac", an.mac); x.put("seg", an.seg); x.put("t", an.t);
            a.put(x);
        }
        return a;
    }

    private static boolean startsWith(byte[] a, byte[] prefix) {
        if (prefix.length > a.length) return false;
        for (int i = 0; i < prefix.length; i++) if (a[i] != prefix[i]) return false;
        return true;
    }

    private static String fileName(String mac) {
        return mac.replace(":", "") + ".json";
    }

    // ------------------------------------------------------------ known rifles (mac -> last seen settings)


    // ------------------------------------------------------------ settings

    public Analysis.Settings analysisSettings() {
        SharedPreferences sp = ctx.getSharedPreferences("settings", 0);
        Analysis.Settings s = new Analysis.Settings();
        // two markers since 0.10; before, one kind was chosen ("markerKind": 0 hit, 1 another event)
        boolean oldEvent = sp.getInt("markerKind", 0) == 1;
        s.markerHitOn = sp.getBoolean("markerHitOn", !oldEvent);
        s.markerEventOn = sp.getBoolean("markerEventOn", true);
        if (sp.contains("markerEventOn") || oldEvent) {
            s.markerCode = sp.getInt("markerCode", s.markerCode);
            s.markerB1 = sp.getInt("markerB1", -1);
            s.markerB2 = sp.getInt("markerB2", -1);
        }
        s.markerId = sp.getInt("markerId", 5);
        s.markerTeam = sp.getInt("markerTeam", 2);
        s.markerDamage = sp.getInt("markerDamage", 1);
        s.clusterGapMs = sp.getInt("clusterGapSec", 180) * 1000L;
        s.splitByPauses = sp.getBoolean("splitByPauses", true);
        s.pauseMs = sp.getInt("pauseSec", 240) * 1000L;
        s.warmupRounds = sp.getInt("warmupRounds", 2); // for new games
        return s;
    }

    public void saveAnalysisSettings(Analysis.Settings s) {
        ctx.getSharedPreferences("settings", 0).edit()
                .putBoolean("markerHitOn", s.markerHitOn).putBoolean("markerEventOn", s.markerEventOn).putInt("markerCode", s.markerCode)
                .putInt("markerB1", s.markerB1).putInt("markerB2", s.markerB2)
                .putInt("markerId", s.markerId).putInt("markerTeam", s.markerTeam).putInt("markerDamage", s.markerDamage)
                .putInt("clusterGapSec", (int) (s.clusterGapMs / 1000)).putBoolean("splitByPauses", s.splitByPauses)
                .putInt("pauseSec", (int) (s.pauseMs / 1000)).putInt("warmupRounds", s.warmupRounds).apply();
    }

    // ------------------------------------------------------------ files

    static void writeAtomic(File f, byte[] data) throws IOException {
        f.getParentFile().mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream os = new FileOutputStream(tmp);
        try {
            os.write(data);
            os.getFD().sync();
        } finally {
            os.close();
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("Не удалось сохранить " + f.getName());
        }
    }

    static String readText(File f) throws IOException {
        InputStream is = new FileInputStream(f);
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        } finally {
            is.close();
        }
    }

    private static void deleteRecursive(File f) {
        File[] ch = f.listFiles();
        if (ch != null) for (File c : ch) deleteRecursive(c);
        f.delete();
    }

    public File exportDir() {
        return ExportProvider.dir(ctx);
    }
}
