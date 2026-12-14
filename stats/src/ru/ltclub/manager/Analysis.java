package ru.ltclub.manager;

import ru.ltclub.common.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns raw rifle logs into per-round statistics.
 *
 * - A rifle is identified by its Bluetooth address, not by its game ID, so duplicate IDs and
 *   repeated readings never get mixed up.
 * - Each rifle log is split into clock segments: the clock restarts at power-on (0x8F) and every
 *   separately stored reading ("part") also starts a new segment.
 * - Segments of different rifles are aligned to one timeline using hit-on-victim vs.
 *   shot-of-shooter coincidences (millisecond precise) and round markers (+-minutes).
 * - Round boundaries come from marker clusters (a hit with reserved ID/team/damage), or from
 *   long global pauses when no markers exist at all.
 * - Damage dealt is summed from every hit record in the victims' logs; overkill is removed by
 *   simulating the victim's health.
 *
 * Pure Java: no Android classes, so it can be tested on a desktop JVM.
 */
public class Analysis {

    // ------------------------------------------------------------------ input

    public static class Settings {
        /**
         * Round markers: events of the rifle log nobody produces in play. Two kinds, each can be on, so the
         * instructor uses whichever is at hand in a round. A hit is recognised by the shooter's ID, team and
         * damage — a programmable remote shoots it. Any other event by its code and, if set, its data bytes —
         * by default a change to the blue team (blue does not play; the instructor switches a team to blue
         * and back at the start). Markers are not statistics; a marker hit still takes health.
         */
        public boolean markerHitOn = true;
        public int markerId = 5;
        public int markerTeam = 2;
        public int markerDamage = 1;
        public boolean markerEventOn = true;
        public int markerCode = Proto.EV_TEAM;
        public int markerB1 = 1, markerB2 = -1; // -1: any value
        public long clusterGapMs = 180_000;     // markers closer than this = one boundary
        public long alignToleranceMs = 240_000; // marker matching tolerance between rifles
        public boolean splitByPauses = true;    // used only when no markers were found at all
        public boolean noRounds;                // one total for the whole game: markers, pauses and manual cuts ignored
        /**
         * How many first rounds are warm-up (one "Пристрелка" block, not in the total): usually 2 at the club.
         * -1 = the rule of games read before 0.11: the part before the first marker. The instructor's
         * "game starts here" overrides both: everything before it is warm-up.
         */
        public int warmupRounds = -1;
        /**
         * Shooters whose rifle was not read (keys "id:N") that the instructor marked as players of this game.
         * The others (the boss, the admin's rifle, a rifle nobody read) are no players: no rows, no awards,
         * no kills; what they did to the players (hits, damage, deaths) stays in the players' statistics.
         */
        public java.util.Set<String> includedShooters = new java.util.HashSet<String>();
        /**
         * The game start (gameStart) was marked by the instructor on the round scale: everything before it is
         * warm-up. When false it only ties the wall clock (the start time was typed in) and cuts nothing.
         */
        public boolean startCutsWarmup = true;
        public long pauseMs = 240_000;
        /**
         * A piece of the game between boundaries is a round only when it is play (isPlay), not a check of the
         * rifles or a demonstration; only such pieces count for the warm-up rounds. Games read before 0.13 keep
         * their rounds as they were marked: false for them.
         */
        public boolean playRounds;
        /**
         * A death with nothing before it inside the fight of a round (the boss's remote, a grenade) is a death: of
         * nobody's, with the health he had left as damage taken. The admin's kills at the end of the fight
         * (ADMIN_KILL_END_MS) and outside it end the round, not lives: they stay out, as without this.
         */
        public boolean adminKillsCount;
        /** Play: mutual players at least this share of the game's players and at least mutualPlayersMin… */
        public double mutualPlayersShare = 0.5;
        public int mutualPlayersMin = 2;
        /** …and the hits between them at least this share of the piece's hits. */
        public double mutualHitsShare = 0.5;
        /** Fight window: a chain of hits shorter than this, or under 1/windowChainPart of the round's hits, is stray. */
        public int windowChainMin = 3;
        public int windowChainPart = 20;
    }

    public static class RifleLog {
        public String mac;
        public int id;
        public int team;
        public int maxHp = 100;
        public int damageIdx = -1;
        public int weapon;
        /** Tick of the log clock in ms: 1 or 10; 0 = tell from the log itself (rifles read by the app). */
        public int tickMs = 1;
        int dupNo; // 2, 3… when several rifles share the ID
        /** Separate readings of this rifle (e.g. statistics were cleared in between). */
        public List<byte[]> parts = new ArrayList<byte[]>();

        public String shortMac() {
            if (mac == null) return "?";
            return mac.length() > 5 ? mac.substring(mac.length() - 5) : mac;
        }
    }

    // ------------------------------------------------------------------ parsed events

    public static class Ev {
        public int code, b1, b2;
        public long t;       // local time inside segment, ms (wrap-corrected)
        public long g;       // global time, ms (valid if segment aligned)
        public Seg seg;
        public int round = -1;
        public String shooter;  // hits: resolved shooter key

        public boolean isHit() { return code == Proto.EV_HIT; }
        public int shooterTeam() { return (b1 >> 6) & 3; }
        public int shooterId() { return ((b1 & 0x3F) << 1) | ((b2 >> 7) & 1); }
        public int damage() { return b2 & 0x7F; }
        public int healthDelta() { return (short) ((b1 & 0xFF) | ((b2 & 0xFF) << 8)); }
    }

    public static final String KIND_REFERENCE = "reference", KIND_HITS = "hits", KIND_MARKERS = "markers",
            KIND_REMOTE = "remote", KIND_FORCED = "forced", KIND_NONE = "none";

    public static class Seg {
        public RifleLog rifle;
        public int index;
        public List<Ev> evs = new ArrayList<Ev>();
        public List<Long> markerStarts = new ArrayList<Long>(); // local times of marker clusters
        public boolean aligned;
        public long offset; // global = local + offset
        public String alignedBy = "";
        public boolean forced;   // included by the instructor, time only approximate
        /** How it stands on the common timeline: reference, hits, markers, remote, forced; none — not in the game. */
        public String kind = KIND_NONE;
        /** Its time is only approximate (minutes): by the markers, the remote's commands or included by hand. */
        public boolean approx;
        /** Coincidences that confirmed its place (hits with shots, or remote commands). */
        public int matches;
        /** Matched other rifles' logs, but not this game: a game left in the rifles before this one. */
        public boolean otherGame;
        long[] shotTimes; // sorted local shot times
        long from, to;    // local time of the first and the last event (power-on aside)
        Map<Integer, long[]> hitsBy; // sorted local times of player hits per shooter ID
        int cluster = -1; // while aligning: the group of pieces it stands with

        public String label() {
            return "ID " + rifle.id + (rifle.dupNo > 1 ? " (" + rifle.dupNo + "-й автомат с этим ID)" : "");
        }
    }

    // ------------------------------------------------------------------ output

    public static class PlayerStats {
        public String key;       // rifle address, or "id:N" for shooters that were not read
        public int id;
        public int team = -1;
        public boolean known;    // rifle was read in this game
        public String mac;
        public int shots, hitsGiven, friendlyHits, kills;
        public long friendlyDmg;    // honest damage to own team (team rounds only)
        public int bestStreak;      // most kills in one life (a life ends with death or with the round)
        public int deathsNoKiller;  // of the deaths: from radiation or an anomaly, nobody's kill
        public int adminDeaths;     // deaths from the admin's remote, a grenade or the boss: not counted as deaths
        public int deathsByAdmin;   // of the deaths: from the remote, a grenade or the boss inside the fight (adminKillsCount)
        public int flagCaptures, flagDeliveries;
        /** Control points: taken by his shot / changes of owner he was near, of either team, but did not take. */
        public int pointCaptures, pointFights;
        public int friendlyKills;   // own team players killed (team rounds only)
        public long dmgGivenRaw, dmgGivenEff;
        public int hitsTaken, deaths, revives, heals, ammo;
        public long dmgTakenRaw, dmgTakenEff;
        public Map<String, Integer> hitsTo = new TreeMap<String, Integer>();
        public Map<String, Integer> hitsFrom = new TreeMap<String, Integer>();
        public Map<String, Integer> killsOf = new TreeMap<String, Integer>();
        public Map<String, Integer> killedBy = new TreeMap<String, Integer>();
        /** Round only: starting health of most of his lives in the round (as the overkill was counted); 0 — unknown. */
        public int startHp;
        /** Total only: teams the player played for, in order (more than one = changed team during the game). */
        public List<Integer> teamsPlayed = new ArrayList<Integer>();

        public double accuracy() { return shots > 0 ? Math.round(1000.0 * hitsGiven / shots) / 10.0 : 0; }

        /** Same formula as the official LaserWar software. */
        public double rating() {
            double r = (1.0 * hitsGiven / (hitsTaken + 1)) * (100 + accuracy() * 2) / 3;
            return Math.round(r * 100) / 100.0;
        }
        public long overkill() { return dmgGivenRaw - dmgGivenEff; }
        public boolean active() { return shots > 0 || hitsTaken > 0 || hitsGiven > 0 || deaths > 0; }

        void add(PlayerStats o) {
            shots += o.shots; hitsGiven += o.hitsGiven; friendlyHits += o.friendlyHits; kills += o.kills;
            friendlyDmg += o.friendlyDmg; friendlyKills += o.friendlyKills; deathsNoKiller += o.deathsNoKiller;
            adminDeaths += o.adminDeaths; deathsByAdmin += o.deathsByAdmin;
            flagCaptures += o.flagCaptures; flagDeliveries += o.flagDeliveries;
            pointCaptures += o.pointCaptures; pointFights += o.pointFights;
            dmgGivenRaw += o.dmgGivenRaw; dmgGivenEff += o.dmgGivenEff;
            hitsTaken += o.hitsTaken; deaths += o.deaths; revives += o.revives; heals += o.heals; ammo += o.ammo;
            dmgTakenRaw += o.dmgTakenRaw; dmgTakenEff += o.dmgTakenEff;
            merge(hitsTo, o.hitsTo); merge(hitsFrom, o.hitsFrom); merge(killsOf, o.killsOf); merge(killedBy, o.killedBy);
        }

        private static void merge(Map<String, Integer> a, Map<String, Integer> b) {
            for (Map.Entry<String, Integer> e : b.entrySet()) inc(a, e.getKey(), e.getValue());
        }
    }

    /**
     * One moment of the game on the common timeline: a hit, a death, a return to the game, ammo, healing, the
     * flag. Lets other programs find "first blood", kills in one life and the like.
     * KILL is a death that counts: by a hit (by = the killer) or by radiation / an anomaly (no killer).
     * ADMIN_KILL is a death with nothing before it — the admin's remote, a grenade or the boss's one-shot
     * weapon, which the log cannot tell apart: not counted, but the life ends there.
     */
    public static class GameEvent {
        public static final String HIT = "hit", KILL = "kill", ADMIN_KILL = "adminKill", RESPAWN = "respawn",
                AMMO = "ammo", HEAL = "heal", FLAG_CAPTURE = "flagCapture", FLAG_DELIVER = "flagDeliver",
                POINT_CAPTURE = "pointCapture";
        /** Cause of a counted death: a hit, radiation / an anomaly, the remote / a grenade / the boss inside the fight. */
        public static final String BY_HIT = "hit", BY_ENVIRONMENT = "environment", BY_ADMIN = "admin";
        public long g;            // common timeline, ms
        public int round;         // index in Result.rounds
        public String type;
        public String by;         // shooter / killer key (null: unknown)
        public String to;         // victim / the one who came back
        public int damage, eff;   // hit: damage of the shot and the honest part of it; kill by the admin: health left
        public boolean friendly;  // hit or kill on a player of the same colour in a team round
        public String reason;     // kill: BY_HIT or BY_ENVIRONMENT
        public int amount;        // heal: health added
        public boolean approx;    // from a piece of a log whose time is only approximate (Seg.approx)
        /** pointCapture (no by / to): who took the point (one or several, or nobody known) and who else was near. */
        public List<String> capturedBy, near;
    }

    /**
     * Starting health the club uses, most frequent first: 100; 200 (a round for everybody, or one player of a
     * smaller team); 125 and 120 (bonus for beginners); 250 and 240 (the bonus doubled); 999 (a boss). Of two
     * equally rare values the higher comes first — it takes less overkill.
     */
    static final int[] USUAL_HP = {100, 200, 125, 120, 250, 240, 999};

    static boolean startsLife(int code) {
        return code == Proto.EV_NEW_GAME || code == Proto.EV_REVIVE || code == Proto.EV_POWER_ON;
    }

    /**
     * Cause of a death at index d of the log: the hit (index) or the health loss (index, EV_HEALTH) that came
     * last in this life, if it is no more than DEATH_GAP_MS before the death; -1 if there is none — then
     * it was the admin's remote, a grenade or the boss. Marker hits are no cause.
     */
    static int deathCause(Seg sg, int d, Settings s) {
        long t = sg.evs.get(d).t;
        for (int i = d - 1; i >= 0; i--) {
            Ev e = sg.evs.get(i);
            if (e.code == Proto.EV_DEATH || startsLife(e.code) || t - e.t > DEATH_GAP_MS) return -1;
            if (e.code == Proto.EV_HIT && !isMarker(e, s)) return i;
            if (e.code == Proto.EV_HEALTH && e.healthDelta() < 0) return i;
        }
        return -1;
    }

    /**
     * Honest damage of every hit of one log. The rifle takes hits only while alive and dies only once, so every
     * hit counts in full except the one that killed, which counts what health was left (the rest is overkill).
     * How much was left depends on the starting health, which differs between presets and rounds (100, 125,
     * 200, doubled…) and is not in the log. It is read from the player's own lives: a life that ended with a
     * killing hit says the starting health was above what he lost before that hit and at most that plus the
     * hit; a life he survived says it was above everything he lost. Health changes in the log (doubling,
     * healing, radiation) are part of what he lost. A player who took a 100 hit and lived had more than 100,
     * so a second 100 that kills him is no overkill at 200. Starting health is one of the usual values
     * (USUAL_HP); consecutive lives in a round that allow the same value share it, preferring the rifle's
     * setting, then the more frequent value. A life no usual value explains (unusual preset, odd log) gets
     * no overkill rather than a guessed one, and does not disturb its neighbours.
     */
    static int[] honestDamage(Seg sg, int maxHp, Settings s) {
        return honestDamage(sg, maxHp, s, null, null);
    }

    /**
     * The same; hpOut, when given, gets {round, starting health} of every life whose starting health was found;
     * leftOut, when given, gets at every death with nothing before it (the admin) the health left then.
     */
    static int[] honestDamage(Seg sg, int maxHp, Settings s, List<long[]> hpOut, int[] leftOut) {
        int n = sg.evs.size();
        int[] eff = new int[n];
        // lives: [lo, hi] bounds on the starting health, the killing hit and what was lost before it
        // {lo, hi, lethal index or -1, lost before lethal, round, admin's death index or -1, lost by then}
        List<long[]> lives = new ArrayList<long[]>();
        long lost = 0, maxLost = 0;
        for (int i = 0; i <= n; i++) {
            Ev e = i < n ? sg.evs.get(i) : null;
            if (e != null && e.code == Proto.EV_HIT) {
                eff[i] = e.damage();
                lost += e.damage();
            } else if (e != null && e.code == Proto.EV_HEALTH) {
                lost -= e.healthDelta();
            }
            boolean end = e == null || e.code == Proto.EV_DEATH || startsLife(e.code);
            if (!end) {
                if (e.code == Proto.EV_HIT || e.code == Proto.EV_HEALTH) {
                    // alive after it, unless this was what killed him (checked at the death)
                    maxLost = Math.max(maxLost, lost);
                }
                continue;
            }
            int cause = e != null && e.code == Proto.EV_DEATH ? deathCause(sg, i, s) : -1;
            if (cause >= 0 && sg.evs.get(cause).code == Proto.EV_HIT) {
                int dmg = sg.evs.get(cause).damage();
                long before = lost - dmg; // everything after the killing hit is no hit (dead), so lost ends with it
                // alive before the killing hit: above every loss before it
                lives.add(new long[]{Math.max(before, maxLostBefore(sg, i, cause)), before + dmg, cause, before, e.round, -1, 0});
            } else if (e == null || e.code != Proto.EV_DEATH || cause < 0) {
                // survived the life (or was removed by the admin): above everything lost
                boolean admin = e != null && e.code == Proto.EV_DEATH;
                if (admin && leftOut != null) leftOut[i] = (int) Math.max(0, maxHp - lost); // unless its health is found
                if (maxLost > 0) lives.add(new long[]{maxLost, Long.MAX_VALUE, -1, 0, e != null ? e.round : sg.evs.get(n - 1).round,
                        admin ? i : -1, lost});
            }
            lost = 0;
            maxLost = 0;
        }
        // starting health: one of the usual values, the same for consecutive lives of a round that allow it
        // (health is set per round: 200 for everybody, a bonus, a boss)
        int[] cand = candidates(maxHp);
        int g = 0;
        while (g < lives.size()) {
            int common = fits(lives.get(g), cand);
            int k = g + 1;
            while (common != 0 && k < lives.size() && lives.get(k)[4] == lives.get(g)[4]
                    && (common & fits(lives.get(k), cand)) != 0) common &= fits(lives.get(k++), cand);
            if (common == 0) { g = k; continue; } // health of this life is none of the usual ones: no overkill taken
            long hp = cand[Integer.numberOfTrailingZeros(common)];
            for (int x = g; x < k; x++) {
                long[] l = lives.get(x);
                if (hpOut != null) hpOut.add(new long[]{l[4], hp});
                if (l[5] >= 0 && leftOut != null) leftOut[(int) l[5]] = (int) Math.max(0, hp - l[6]);
                if (l[2] < 0) continue;
                int lethal = (int) l[2];
                eff[lethal] = (int) Math.max(0, Math.min(eff[lethal], hp - l[3]));
            }
            g = k;
        }
        return eff;
    }

    /** Most health lost at any moment of a life before its killing hit (index lethal; the life ends at d). */
    private static long maxLostBefore(Seg sg, int d, int lethal) {
        int from = d - 1;
        while (from >= 0 && sg.evs.get(from).code != Proto.EV_DEATH && !startsLife(sg.evs.get(from).code)) from--;
        long lost = 0, max = 0;
        for (int i = from + 1; i < lethal; i++) {
            Ev e = sg.evs.get(i);
            if (e.code == Proto.EV_HIT) lost += e.damage();
            else if (e.code == Proto.EV_HEALTH) lost -= e.healthDelta();
            else continue;
            max = Math.max(max, lost);
        }
        return max;
    }

    /** Usual starting health in the order it is preferred: the rifle's setting, then USUAL_HP. */
    static int[] candidates(int maxHp) {
        List<Integer> l = new ArrayList<Integer>();
        l.add(maxHp);
        for (int v : USUAL_HP) if (!l.contains(v)) l.add(v);
        int[] a = new int[l.size()];
        for (int k = 0; k < a.length; k++) a[k] = l.get(k);
        return a;
    }

    /** Bit mask of the candidates a life allows: above lo, at most hi. */
    private static int fits(long[] life, int[] cand) {
        int m = 0;
        for (int k = 0; k < cand.length; k++) if (cand[k] > life[0] && cand[k] <= life[1]) m |= 1 << k;
        return m;
    }

    /**
     * The rifle records the death shortly after the hit that killed: 0.25–0.5 s on most rifles, up to ~2 s on
     * some (real game, 14.10.2026). A death later than this after the last hit was not caused by that hit
     * (the admin's remote, an anomaly, a grenade not tied to a player).
     */
    static final long DEATH_GAP_MS = 3000;

    private static GameEvent event(Result res, Ev e, String type, String by, String to) {
        GameEvent ge = new GameEvent();
        ge.g = e.g;
        ge.round = e.round;
        ge.type = type;
        ge.by = by;
        ge.to = to;
        ge.approx = e.seg != null && e.seg.approx;
        res.events.add(ge);
        return ge;
    }

    /** Time order of the events, first blood of every round and the best kill streak of every player in it. */
    private static void timeline(Result res, java.util.Set<String> players) {
        Collections.sort(res.events, new Comparator<GameEvent>() {
            public int compare(GameEvent a, GameEvent b) { return Long.compare(a.g, b.g); }
        });
        Map<String, Integer> streak = new HashMap<String, Integer>();
        int round = Integer.MIN_VALUE;
        for (GameEvent ge : res.events) {
            if (ge.round != round) { streak.clear(); round = ge.round; }
            boolean kill = GameEvent.KILL.equals(ge.type);
            if (!kill && !GameEvent.ADMIN_KILL.equals(ge.type)) continue;
            Round r = ge.round >= 0 && ge.round < res.rounds.size() ? res.rounds.get(ge.round) : null;
            streak.remove(ge.to); // the victim's life is over, whatever killed him
            if (!kill || ge.by == null || ge.friendly || !players.contains(ge.by)) continue; // a non-player has no streak or first blood
            if (r != null && r.firstBlood == null) r.firstBlood = ge;
            Integer n = streak.get(ge.by);
            n = n == null ? 1 : n + 1;
            streak.put(ge.by, n);
            PlayerStats p = r != null ? r.players.get(ge.by) : null;
            if (p != null && n > p.bestStreak) p.bestStreak = n;
        }
    }

    public static class Round {
        public int number;          // index in Result.rounds; 0 = before the first boundary
        public boolean warmup;      // before the first marker / instructor's start: own stats, not in the total
        public String title = "";   // "Пристрелка", "Раунд N"
        public long startG;
        /** "Каждый сам за себя": everybody fights everybody, team colours stay — no friendly fire in it. */
        public boolean ffa;
        /** First kill of the round (an own-team kill does not count). */
        public GameEvent firstBlood;
        public Map<String, PlayerStats> players = new LinkedHashMap<String, PlayerStats>();
        /** Fight window (fightWindows): where play really went on in the round; MIN_VALUE — no play in it. */
        public long fightFrom = Long.MIN_VALUE, fightTo = Long.MIN_VALUE;

        public boolean hasFight() { return fightFrom != Long.MIN_VALUE; }

        public boolean hasActivity() {
            for (PlayerStats p : players.values()) if (p.shots > 0 || p.hitsTaken > 0) return true;
            return false;
        }
    }

    public static class Boundary {
        public long g;
        public int markerRifles; // how many rifles have the marker
        public boolean fromPause;
        public boolean manual;
        public boolean start;      // "game starts here" set by the instructor
        public boolean enabled = true;
        public boolean inWarmup;   // inside the warm-up block: shown, but it does not split anything
        public boolean bySignal;   // found from a pause with the admin's mass kill / new game in it
    }

    /**
     * Instructor's correction of a player's team: for the whole game (round == null && !firstRound),
     * for the first part of the game (firstRound) or for the round that starts at the anchored moment.
     */
    public static class TeamFix {
        public String key;       // player key: rifle address or "id:N"
        public Anchor round;
        public boolean firstRound;
        public int team;
    }

    /**
     * A round chosen by the instructor, kept like a team fix: the whole game, the first part of the game,
     * or the round that starts at the anchored moment. Used for "каждый сам за себя".
     */
    public static class RoundMark {
        public Anchor round;
        public boolean firstRound;
        public boolean wholeGame;
    }

    /** Index of the round a mark points to, or -1 when that round no longer exists. */
    static int roundIndex(Result res, Settings s, Anchor round, boolean firstRound) {
        if (firstRound) return 0;
        long g = res.globalOf(round);
        if (g == Long.MIN_VALUE) return -1;
        int idx = -1;
        long best = s.clusterGapMs / 2;
        for (int i = 1; i < res.rounds.size(); i++) {
            long d = Math.abs(res.rounds.get(i).startG - g);
            if (d <= best) { best = d; idx = i; }
        }
        return idx;
    }

    /** A moment pinned to one rifle's own clock, so it survives re-alignment when rifles are added/removed. */
    public static class Anchor {
        public String mac;
        public int seg;
        public long t;

        public Anchor() { }

        public Anchor(String mac, int seg, long t) { this.mac = mac; this.seg = seg; this.t = t; }
    }

    public static class Result {
        public List<Seg> segments = new ArrayList<Seg>();
        public List<Boundary> boundaries = new ArrayList<Boundary>();
        public List<Round> rounds = new ArrayList<Round>(); // rounds[0] = before first boundary
        public Round unassigned = new Round();
        /** Whole game without the warm-up. */
        public Map<String, PlayerStats> total = new LinkedHashMap<String, PlayerStats>();
        public List<String> warnings = new ArrayList<String>();
        /** Hits, kills, returns, ammo and healing of aligned logs, in time order (warm-up included, see the round). */
        public List<GameEvent> events = new ArrayList<GameEvent>();
        /** Every shot of aligned logs per player, in time order: {common time ms, cartridges left outside the magazine}. */
        public Map<String, List<long[]>> shots = new LinkedHashMap<String, List<long[]>>();
        /** Rifles read into the game whose log matched nobody in time and was not included by hand. */
        public List<String> excluded = new ArrayList<String>();
        /** Player hits on the common timeline and the fights they form ({start, end, hits}). */
        public List<Long> hitsG = new ArrayList<Long>();
        public List<long[]> fights = new ArrayList<long[]>();
        /** The same hits with who hit whom, in time order. */
        public List<PlayHit> playHits = new ArrayList<PlayHit>();
        /** Players of the game for isPlay: read rifles whose log is in this game (on the common timeline or by own markers). */
        public int gamePlayers;
        /** Shooters not read and not marked as players: their own totals, kept out of total and rounds. */
        public Map<String, PlayerStats> outsiders = new LinkedHashMap<String, PlayerStats>();
        /** Parts of logs that matched no other rifle in time and are left out (they can be included by hand). */
        public List<Seg> unaligned = new ArrayList<Seg>();
        public Map<Integer, List<RifleLog>> byId = new HashMap<Integer, List<RifleLog>>();
        public Set<Integer> duplicateIds = new HashSet<Integer>();
        public int unalignedEvents;
        public int ambiguousHits;
        public long minG = Long.MAX_VALUE; // earliest aligned event
        public long maxG = Long.MIN_VALUE;
        public long startG = Long.MIN_VALUE; // instructor's "game starts here", if set
        public int[] hitsPerMinute = new int[0]; // activity chart, from minG
        Seg root;

        /** Pin a global moment to the reference rifle clock. */
        public Round warmup() {
            return !rounds.isEmpty() && rounds.get(0).warmup ? rounds.get(0) : null;
        }

        /** Real rounds (warm-up excluded); empty when the game is one piece — then it is just the total. */
        public List<Round> gameRounds() {
            List<Round> l = new ArrayList<Round>();
            for (Round r : rounds) if (!r.warmup) l.add(r);
            if (l.size() < 2) l.clear();
            return l;
        }

        public Anchor anchorFor(long g) {
            if (root == null) return null;
            return new Anchor(root.rifle.mac, root.index, g - root.offset);
        }

        public long globalOf(Anchor a) {
            for (Seg sg : segments) {
                if (sg.aligned && sg.rifle.mac.equals(a.mac) && sg.index == a.seg) return a.t + sg.offset;
            }
            return Long.MIN_VALUE;
        }
    }

    // ------------------------------------------------------------------ parsing

    /**
     * Length of one tick of the rifle's log clock, ms. Firmware of the older rifles counts in milliseconds
     * that always come in steps of 25; newer firmware (rifles 101, 102 in the game of 25.10.2026) counts in
     * 10 ms ticks: its shots in a burst are 12 ticks apart instead of 100–125 ms. Told apart by the log
     * itself, so it works for any rifle and for logs read long ago.
     */
    static int tickMs(RifleLog r) {
        if (r.tickMs > 0) return r.tickMs;
        int n = 0, steps25 = 0;
        for (byte[] d : r.parts) {
            if (d == null) continue;
            for (int i = 0; i + 6 <= d.length; i += 6) {
                long raw = (d[i + 3] & 0xFFL) | ((d[i + 4] & 0xFFL) << 8) | ((d[i + 5] & 0xFFL) << 16);
                if (raw == 0) continue;
                n++;
                if (raw % 25 == 0) steps25++;
            }
        }
        // ms clock: every time a multiple of 25; 10 ms ticks: only about one in 25 by chance
        return n >= 50 && steps25 < n * 0.2 ? 10 : 1;
    }

    public static List<Seg> parse(RifleLog r, Settings s) {
        List<Seg> segs = new ArrayList<Seg>();
        Seg cur = null;
        int tick = tickMs(r);
        for (byte[] d : r.parts) {
            if (d == null || d.length < 6) continue;
            if (cur == null || !cur.evs.isEmpty()) {
                cur = newSeg(r, segs);
            }
            long wrap = 0;
            long prevRaw = -1;
            for (int i = 0; i + 6 <= d.length; i += 6) {
                int code = d[i] & 0xFF;
                long raw = (d[i + 3] & 0xFFL) | ((d[i + 4] & 0xFFL) << 8) | ((d[i + 5] & 0xFFL) << 16);
                if (code == Proto.EV_POWER_ON) {
                    if (!cur.evs.isEmpty()) cur = newSeg(r, segs);
                    wrap = 0;
                } else if (prevRaw >= 0 && raw < prevRaw && prevRaw - raw > (1L << 23)) {
                    wrap += (1L << 24); // 24-bit counter overflow (~4.66 h in ms, ~46 h in 10 ms ticks)
                }
                prevRaw = raw;
                Ev e = new Ev();
                e.code = code;
                e.b1 = d[i + 1] & 0xFF;
                e.b2 = d[i + 2] & 0xFF;
                e.t = (raw + wrap) * tick;
                e.seg = cur;
                cur.evs.add(e);
            }
        }
        for (Seg sg : segs) {
            long last = Long.MIN_VALUE;
            List<Long> shots = new ArrayList<Long>();
            Map<Integer, List<Long>> hits = new HashMap<Integer, List<Long>>();
            sg.from = Long.MAX_VALUE;
            sg.to = Long.MIN_VALUE;
            for (Ev e : sg.evs) {
                if (e.code != Proto.EV_POWER_ON) { sg.from = Math.min(sg.from, e.t); sg.to = Math.max(sg.to, e.t); }
                if (isMarker(e, s)) {
                    if (last == Long.MIN_VALUE || e.t - last > s.clusterGapMs) sg.markerStarts.add(e.t);
                    last = e.t;
                } else if (e.isHit()) {
                    List<Long> l = hits.get(e.shooterId());
                    if (l == null) { l = new ArrayList<Long>(); hits.put(e.shooterId(), l); }
                    l.add(e.t);
                }
                if (e.code == Proto.EV_SHOT) shots.add(e.t);
            }
            if (sg.from == Long.MAX_VALUE) { sg.from = 0; sg.to = 0; }
            sg.shotTimes = sorted(shots);
            sg.hitsBy = new HashMap<Integer, long[]>();
            for (Map.Entry<Integer, List<Long>> en : hits.entrySet()) sg.hitsBy.put(en.getKey(), sorted(en.getValue()));
        }
        return segs;
    }

    private static long[] sorted(List<Long> l) {
        long[] a = new long[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        java.util.Arrays.sort(a);
        return a;
    }

    /** A value of the sorted array within tol of t. */
    private static boolean near(long[] a, long t, long tol) {
        int i = java.util.Arrays.binarySearch(a, t - tol);
        if (i < 0) i = -i - 1;
        return i < a.length && a[i] <= t + tol;
    }

    private static Seg newSeg(RifleLog r, List<Seg> segs) {
        Seg sg = new Seg();
        sg.rifle = r;
        sg.index = segs.size();
        segs.add(sg);
        return sg;
    }

    public static boolean isMarker(Ev e, Settings s) {
        if (s.markerEventOn && e.code == s.markerCode && e.code != Proto.EV_HIT
                && (s.markerB1 < 0 || e.b1 == s.markerB1) && (s.markerB2 < 0 || e.b2 == s.markerB2)) return true;
        return s.markerHitOn && e.code == Proto.EV_HIT && e.shooterId() == s.markerId && e.shooterTeam() == s.markerTeam
                && e.damage() == s.markerDamage;
    }

    // ------------------------------------------------------------------ alignment

    private static class Edge {
        Seg a, b;
        long offset;   // offset(b) - offset(a)
        double weight;
        String how;
    }

    /** Offset between a victim segment and a shooter segment from hit/shot coincidences. */
    private static Edge hitShotEdge(Seg victim, Seg shooter, Settings s) {
        int nh = 0;
        for (Ev e : victim.evs) if (e.isHit() && !isMarker(e, s) && e.shooterId() == shooter.rifle.id) nh++;
        if (nh < 3 || shooter.shotTimes.length < 3) return null;
        long[] hits = new long[nh];
        int k = 0;
        for (Ev e : victim.evs) if (e.isHit() && !isMarker(e, s) && e.shooterId() == shooter.rifle.id) hits[k++] = e.t;
        long[] shots = shooter.shotTimes;
        // all (shot - hit) differences; the true offset is a dense cluster containing ~every hit
        long[] d = new long[nh * shots.length];
        k = 0;
        for (long h : hits) for (long sh : shots) d[k++] = sh - h;
        java.util.Arrays.sort(d);
        final long W = 200; // window, ms
        int best = 0, bestI = 0;
        int j = 0;
        for (int i = 0; i < d.length; i++) {
            while (d[i] - d[j] > W) j++;
            int c = i - j + 1;
            if (c > best) { best = c; bestI = i; }
        }
        long center = d[bestI] - W / 2;
        int second = 0;
        j = 0;
        for (int i = 0; i < d.length; i++) {
            while (d[i] - d[j] > W) j++;
            if (Math.abs(d[i] - center) <= 2000) continue;
            int c = i - j + 1;
            if (c > second) second = c;
        }
        // every real hit has its shot exactly at the true offset; peaks from regular fire cadence
        // or from coincidences collect only part of the hits
        boolean strong = best >= Math.max(3, (int) Math.ceil(nh * 0.7)) && best * 4 >= second * 5;
        boolean clear = best >= 3 && best >= nh * 0.3 && best >= second * 2;
        if (!strong && !clear) return null;
        // median of the differences inside the best window
        int from = bestI;
        while (from > 0 && d[bestI] - d[from - 1] <= W) from--;
        long diff = d[(from + bestI) / 2];
        // global(hit) == global(shot): h + off(victim) == sh + off(shooter) => off(v) - off(s) = sh - h
        Edge ed = new Edge();
        ed.a = shooter;
        ed.b = victim;
        ed.offset = diff;
        ed.weight = 1000 + best;
        ed.how = "по попаданиям";
        return ed;
    }

    /** Offset between two segments from their marker clusters (needs at least 2 common boundaries). */
    private static Edge markerEdge(Seg a, Seg b, Settings s) {
        if (a.markerStarts.size() < 2 || b.markerStarts.size() < 2) return null;
        long bestOff = 0;
        int bestScore = 0;
        long bestErr = Long.MAX_VALUE;
        for (long ta : a.markerStarts) {
            for (long tb : b.markerStarts) {
                long off = ta - tb;
                int score = 0;
                long err = 0;
                for (long x : b.markerStarts) {
                    long nearest = Long.MAX_VALUE;
                    for (long y : a.markerStarts) nearest = Math.min(nearest, Math.abs(x + off - y));
                    if (nearest <= s.alignToleranceMs) { score++; err += nearest; }
                }
                if (score > bestScore || (score == bestScore && err < bestErr)) {
                    bestScore = score; bestErr = err; bestOff = off;
                }
            }
        }
        int minCommon = Math.min(a.markerStarts.size(), b.markerStarts.size());
        if (bestScore < 2 || bestScore < minCommon) return null;
        Edge ed = new Edge();
        ed.a = a;
        ed.b = b;
        ed.offset = bestOff;
        ed.weight = bestScore;
        ed.how = "по маркерам";
        return ed;
    }
    /**
     * Puts the pieces of all logs on one timeline. A rifle's log can hold more than this game: pieces of a game
     * played before it when the statistics were not cleared, rifles tried on targets. Pieces that match each
     * other form a group with a timeline of its own; the game is the group with the most rifles, the others stay
     * out. A piece joins a group only where it fits the whole group, not just the one log that suggested its
     * place: most of its hits have a shot of their shooter there and most of the hits by its rifle a shot of it,
     * and it keeps its place among the pieces of its own rifle — they follow each other in time, one per
     * switch-on, never at once. Then the pieces matched by the remote's commands, then the ones the instructor
     * included by hand.
     */
    private static void align(List<Seg> segs, Settings s, Result res, List<Anchor> forced) {
        List<Edge> edges = new ArrayList<Edge>();
        for (Seg v : segs) {
            for (Seg sh : segs) {
                if (v == sh || v.rifle == sh.rifle) continue;
                Edge e = hitShotEdge(v, sh, s);
                if (e != null) edges.add(e);
            }
        }
        for (int i = 0; i < segs.size(); i++) {
            for (int j = i + 1; j < segs.size(); j++) {
                Edge e = markerEdge(segs.get(i), segs.get(j), s);
                if (e != null) edges.add(e);
            }
        }
        Set<Edge> rejected = new HashSet<Edge>();
        // groups by hits and shots, each grown from the biggest piece left (markers, minutes of precision, would
        // join pieces of different games: they only add pieces to the game itself, below)
        List<Seg> bySize = new ArrayList<Seg>();
        for (Seg sg : segs) if (sg.from != sg.to || sg.evs.size() > 1) bySize.add(sg);
        Collections.sort(bySize, new Comparator<Seg>() {
            public int compare(Seg x, Seg y) { return Integer.compare(y.evs.size(), x.evs.size()); }
        });
        List<Seg> seeds = new ArrayList<Seg>();
        for (Seg seed : bySize) {
            if (seed.cluster >= 0) continue;
            seed.cluster = seeds.size();
            seed.offset = 0;
            seeds.add(seed);
            grow(segs, edges, rejected, seed.cluster, res, false);
        }
        // the game: the group with the most rifles, then markers, then events
        int main = -1;
        long[] best = null;
        for (int c = 0; c < seeds.size(); c++) {
            Set<RifleLog> rifles = new HashSet<RifleLog>();
            long markers = 0, events = 0;
            for (Seg sg : segs) if (sg.cluster == c) { rifles.add(sg.rifle); markers += sg.markerStarts.size(); events += sg.evs.size(); }
            long[] w = {rifles.size(), markers, events};
            if (best == null || w[0] > best[0] || (w[0] == best[0] && (w[1] > best[1] || (w[1] == best[1] && w[2] > best[2])))) {
                best = w;
                main = c;
            }
        }
        if (main < 0) { finishAlign(segs, res); return; }
        Seg root = seeds.get(main);
        res.root = root;
        root.alignedBy = "опорный";
        root.kind = KIND_REFERENCE;
        for (int c = 0; c < seeds.size(); c++) {
            if (c == main) continue;
            Set<RifleLog> rifles = new HashSet<RifleLog>();
            for (Seg sg : segs) if (sg.cluster == c) rifles.add(sg.rifle);
            for (Seg sg : segs) {
                if (sg.cluster != c) continue;
                sg.otherGame = rifles.size() >= 2;
                sg.cluster = -1;
                sg.offset = 0;
                sg.alignedBy = "";
                sg.kind = KIND_NONE;
                sg.approx = false;
                sg.matches = 0;
            }
        }
        while (true) {
            grow(segs, edges, rejected, main, res, true);
            for (Seg sg : segs) sg.aligned = sg.cluster == main;
            // a short piece after a restart often has too few shots and hits to match, but it took the same
            // remote commands as everybody else (new game, team colour, the admin's kills)
            if (broadcastAlign(segs, s, res, main)) continue;
            Seg f = null;
            if (forced != null) for (Seg sg : segs) {
                if (sg.aligned || sg.evs.isEmpty()) continue;
                for (Anchor a : forced) if (a.mac.equals(sg.rifle.mac) && a.seg == sg.index) f = sg;
                if (f != null) break;
            }
            if (f == null) break;
            placeForced(f, segs, res, main);
        }
        finishAlign(segs, res);
    }

    /** How a piece fits a group at an offset. */
    private static final class Fit {
        int match, miss;
        boolean clash;

        boolean ok() { return !clash && (match + miss < 3 || match * 10 >= (match + miss) * 6); }
    }

    /** Hits and shots within this of each other are one shot (the clocks are matched to milliseconds). */
    static final long SHOT_HIT_TOL_MS = 150;

    /**
     * Piece x at offset off against the exact pieces of group c. clash: it overlaps a piece of its own rifle or
     * stands on the wrong side of it (pieces of one log follow each other). match / miss: its hits with / without
     * a shot of the shooter there (where the shooter's piece covers the moment), and the hits by its rifle with /
     * without a shot of it. Only the order (onlyOrder) when the place itself is approximate.
     */
    private static Fit fit(Seg x, long off, List<Seg> segs, int c, Result res, boolean onlyOrder) {
        Fit f = new Fit();
        long xf = x.from + off, xt = x.to + off;
        for (Seg y : segs) {
            if (y.cluster != c || y == x || y.rifle != x.rifle || y.approx) continue;
            long yf = y.from + y.offset, yt = y.to + y.offset;
            if (y.index < x.index ? yt > xf : xt > yf) f.clash = true;
        }
        if (onlyOrder || f.clash) return f;
        for (Map.Entry<Integer, long[]> en : x.hitsBy.entrySet()) {
            List<RifleLog> shooters = res.byId.get(en.getKey());
            if (shooters == null) continue;
            for (long h : en.getValue()) {
                long g = h + off;
                boolean covered = false, shot = false;
                for (Seg y : segs) {
                    if (y.cluster != c || y.approx || y.rifle == x.rifle || !shooters.contains(y.rifle)) continue;
                    if (g < y.from + y.offset - 1000 || g > y.to + y.offset + 1000) continue;
                    covered = true;
                    if (near(y.shotTimes, g - y.offset, SHOT_HIT_TOL_MS)) shot = true;
                }
                if (shot) f.match++;
                else if (covered) f.miss++;
            }
        }
        boolean shared = res.duplicateIds.contains(x.rifle.id); // its hits may be the other rifle's
        for (Seg y : segs) {
            if (y.cluster != c || y.approx || y.rifle == x.rifle) continue;
            long[] hs = y.hitsBy.get(x.rifle.id);
            if (hs == null) continue;
            for (long h : hs) {
                long g = h + y.offset;
                if (g < xf - 1000 || g > xt + 1000) continue;
                if (near(x.shotTimes, g - off, SHOT_HIT_TOL_MS)) f.match++;
                else if (!shared) f.miss++;
            }
        }
        return f;
    }

    /**
     * A piece the instructor included by hand. First the coincidences of all its hits and shots with every piece
     * of the game at once (a short piece has too few with any one log), where its own rifle's pieces leave room
     * for it; failing that, where the other rifles were typically switched on — minutes of precision — within
     * that room.
     */
    private static void placeForced(Seg f, List<Seg> segs, Result res, int main) {
        long lo = Long.MIN_VALUE, hi = Long.MAX_VALUE; // the offsets its own rifle's pieces leave
        for (Seg y : segs) {
            if (y.cluster != main || y.rifle != f.rifle || y.approx) continue;
            if (y.index < f.index) lo = Math.max(lo, y.to + y.offset - f.from);
            else hi = Math.min(hi, y.from + y.offset - f.to);
        }
        List<Long> d = new ArrayList<Long>();
        for (Map.Entry<Integer, long[]> en : f.hitsBy.entrySet()) {
            List<RifleLog> shooters = res.byId.get(en.getKey());
            if (shooters == null) continue;
            for (Seg y : segs) {
                if (y.cluster != main || y.approx || y.rifle == f.rifle || !shooters.contains(y.rifle)) continue;
                for (long h : en.getValue()) for (long sh : y.shotTimes) {
                    long off = sh + y.offset - h;
                    if (off >= lo && off <= hi) d.add(off);
                }
            }
        }
        for (Seg y : segs) {
            if (y.cluster != main || y.approx || y.rifle == f.rifle) continue;
            long[] hs = y.hitsBy.get(f.rifle.id);
            if (hs == null) continue;
            for (long h : hs) for (long sh : f.shotTimes) {
                long off = h + y.offset - sh;
                if (off >= lo && off <= hi) d.add(off);
            }
        }
        long[] a = sorted(d);
        int top = 0, topI = 0, j = 0;
        for (int i = 0; i < a.length; i++) {
            while (a[i] - a[j] > 200) j++;
            if (i - j + 1 > top) { top = i - j + 1; topI = i; }
        }
        f.cluster = main;
        f.aligned = true;
        f.forced = true;
        if (top >= 3) {
            int from = topI;
            while (from > 0 && a[topI] - a[from - 1] <= 200) from--;
            long off = a[(from + topI) / 2];
            Fit fit = fit(f, off, segs, main, res, false);
            if (fit.ok() && fit.match >= 3) {
                f.offset = off;
                f.kind = KIND_HITS;
                f.matches = fit.match;
                f.alignedBy = "по попаданиям со всеми автоматами (" + fit.match + " совпадений)";
                return;
            }
        }
        List<Long> offs = new ArrayList<Long>();
        for (Seg sg : segs) if (sg.cluster == main && sg != f) offs.add(sg.offset);
        Collections.sort(offs);
        long off = offs.get(offs.size() / 2);
        if (lo <= hi) off = Math.max(lo, Math.min(hi, off));
        f.offset = off;
        f.kind = KIND_FORCED;
        f.approx = true;
        f.alignedBy = "вручную, по времени включения других автоматов";
    }

    /**
     * Remote commands the admin gives many rifles at once: team colour, the kill between rounds. ("New game" is
     * no such command: medkits and bases give it to one player after another all game long.)
     */
    private static int broadcastKind(Seg sg, int i, Settings s) {
        Ev e = sg.evs.get(i);
        if (e.code == Proto.EV_TEAM) return e.code;
        if (e.code == Proto.EV_DEATH && deathCause(sg, i, s) < 0) return e.code;
        return -1;
    }

    /** Remote commands of one segment, repeats of the same command within 2 s counted once: {kind, local t}. */
    private static List<long[]> broadcasts(Seg sg, Settings s) {
        List<long[]> l = new ArrayList<long[]>();
        for (int i = 0; i < sg.evs.size(); i++) {
            int k = broadcastKind(sg, i, s);
            if (k < 0) continue;
            long t = sg.evs.get(i).t;
            boolean repeat = false;
            for (int j = l.size() - 1; j >= 0 && t - l.get(j)[1] <= 2000; j--) if (l.get(j)[0] == k) repeat = true;
            if (!repeat) l.add(new long[]{k, t});
        }
        return l;
    }

    /**
     * Puts one unaligned segment on the common timeline by the remote commands it took together with the
     * aligned rifles. Only mass moments count — the same command on many rifles within a minute (the start or
     * end of a round): a single kill happens every few seconds somewhere and would match anything. The offset is the one at which most of the segment's commands fall on mass moments;
     * at least 3 of them and at least 60 %, clearly better than any other offset, in the room its own rifle's
     * pieces leave. Pieces of another game left in the logs are not tried: they matched that game.
     */
    private static boolean broadcastAlign(List<Seg> segs, Settings s, Result res, int main) {
        final long tol = 10_000;
        Map<Long, List<long[]>> glob = new HashMap<Long, List<long[]>>(); // kind -> {g, rifle}
        for (Seg sg : segs) {
            if (!sg.aligned) continue;
            for (long[] b : broadcasts(sg, s)) {
                List<long[]> l = glob.get(b[0]);
                if (l == null) { l = new ArrayList<long[]>(); glob.put(b[0], l); }
                l.add(new long[]{b[1] + sg.offset, System.identityHashCode(sg.rifle)});
            }
        }
        // mass moments per kind: {start, end} of clusters (at most 60 s long) on at least 3 rifles and at least
        // a quarter of the aligned ones
        Set<Long> alignedRifles = new HashSet<Long>();
        for (Seg sg : segs) if (sg.aligned) alignedRifles.add((long) System.identityHashCode(sg.rifle));
        int need = Math.max(3, (alignedRifles.size() + 3) / 4);
        Map<Long, List<long[]>> mass = new HashMap<Long, List<long[]>>();
        for (Map.Entry<Long, List<long[]>> en : glob.entrySet()) {
            List<long[]> l = en.getValue();
            Collections.sort(l, new Comparator<long[]>() {
                public int compare(long[] x, long[] y) { return Long.compare(x[0], y[0]); }
            });
            List<long[]> m = new ArrayList<long[]>();
            int a = 0;
            while (a < l.size()) {
                int b = a;
                Set<Long> rifles = new HashSet<Long>();
                rifles.add(l.get(a)[1]);
                while (b + 1 < l.size() && l.get(b + 1)[0] - l.get(a)[0] <= 60_000) { b++; rifles.add(l.get(b)[1]); }
                if (rifles.size() >= need) m.add(new long[]{l.get(a)[0], l.get(b)[0]});
                a = b + 1;
            }
            mass.put(en.getKey(), m);
        }
        Seg best = null;
        long bestOff = 0;
        int bestN = 0;
        for (Seg sg : segs) {
            if (sg.aligned || sg.evs.isEmpty() || sg.otherGame) continue;
            List<long[]> mine = broadcasts(sg, s);
            if (mine.size() < 3) continue;
            Set<Long> cands = new java.util.TreeSet<Long>(); // candidate offsets, to the second
            for (long[] b : mine) {
                List<long[]> l = mass.get(b[0]);
                if (l != null) for (long[] g : l) cands.add((g[0] - b[1]) / 1000 * 1000);
            }
            int top = 0, second = 0;
            long topOff = 0;
            for (long off : cands) {
                int n = 0;
                for (long[] b : mine) {
                    List<long[]> l = mass.get(b[0]);
                    if (l == null) continue;
                    long want = b[1] + off;
                    for (long[] g : l) if (want >= g[0] - tol && want <= g[1] + tol) { n++; break; }
                }
                if (n > top) {
                    if (Math.abs(off - topOff) > 60_000) second = top;
                    top = n;
                    topOff = off;
                } else if (n > second && Math.abs(off - topOff) > 60_000) {
                    second = n;
                }
            }
            if (top >= 3 && top * 10 >= mine.size() * 6 && top > second + 1 && top > bestN
                    && fit(sg, topOff, segs, main, res, true).ok()) {
                best = sg;
                bestOff = topOff;
                bestN = top;
            }
        }
        if (best == null) return false;
        best.offset = bestOff;
        best.aligned = true;
        best.cluster = main;
        best.kind = KIND_REMOTE;
        best.approx = true;
        best.matches = bestN;
        best.alignedBy = "по командам пульта (" + bestN + " совпадений)";
        return true;
    }

    /**
     * Group c takes pieces one at a time, by the strongest edge to a piece of no group, where the piece fits the
     * group (fit); an edge whose place does not fit is dropped. A place found through an approximate piece is
     * approximate too. Edges by markers only with withMarkers.
     */
    private static void grow(List<Seg> segs, List<Edge> edges, Set<Edge> rejected, int c, Result res, boolean withMarkers) {
        while (true) {
            Edge bestE = null;
            for (Edge e : edges) {
                if (rejected.contains(e) || (!withMarkers && e.how.equals("по маркерам"))) continue;
                boolean ina = e.a.cluster == c, inb = e.b.cluster == c;
                if (ina == inb || (ina ? e.b : e.a).cluster >= 0) continue;
                if (bestE == null || e.weight > bestE.weight) bestE = e;
            }
            if (bestE == null) return;
            boolean fromA = bestE.a.cluster == c;
            Seg x = fromA ? bestE.b : bestE.a, y = fromA ? bestE.a : bestE.b;
            long off = fromA ? y.offset + bestE.offset : y.offset - bestE.offset;
            boolean byMarkers = bestE.how.equals("по маркерам");
            Fit f = fit(x, off, segs, c, res, y.approx || byMarkers);
            if (!f.ok()) { rejected.add(bestE); continue; }
            x.cluster = c;
            x.offset = off;
            x.alignedBy = bestE.how;
            x.kind = byMarkers ? KIND_MARKERS : KIND_HITS;
            x.approx = y.approx || byMarkers;
            x.matches = byMarkers ? (int) bestE.weight : f.match;
        }
    }

    private static void finishAlign(List<Seg> segs, Result res) {
        Set<String> other = new java.util.TreeSet<String>();
        for (Seg sg : segs) {
            for (Ev e : sg.evs) {
                e.g = sg.aligned ? e.t + sg.offset : Long.MIN_VALUE;
                if (sg.aligned && e.code != Proto.EV_POWER_ON) {
                    if (e.g < res.minG) res.minG = e.g;
                    if (e.g > res.maxG) res.maxG = e.g;
                }
            }
            if (!sg.aligned && !sg.evs.isEmpty()) {
                int n = 0;
                for (Ev e : sg.evs) if (e.code == Proto.EV_SHOT || e.code == Proto.EV_HIT) n++;
                if (n == 0) continue;
                if (!ownMarkers(sg)) res.unaligned.add(sg);
                if (sg.otherGame) { other.add(sg.label()); continue; }
                res.warnings.add(sg.label() + ": часть журнала (" + n + " выстрелов и ранений) не совпала по времени ни с кем"
                        + (!ownMarkers(sg)
                        ? " — в статистику не включена. Если автомат был в этой игре, его можно включить вручную (ниже)"
                        : " — раунды для неё определены по её собственным маркерам"));
            }
        }
        Set<String> approx = new java.util.TreeSet<String>();
        for (Seg sg : segs) if (sg.aligned && sg.approx && sg.evs.size() > 1) approx.add(sg.label());
        if (!approx.isEmpty()) {
            res.warnings.add("Время части журнала у " + approx.size() + " " + (approx.size() == 1 ? "автомата" : "автоматов") + " (" + join(approx)
                    + ") приблизительное — по маркерам, командам пульта или включено вручную: раунды, серии и разбор "
                    + "у них могут быть неточными");
        }
        if (!other.isEmpty()) {
            res.warnings.add("В журналах осталась другая игра: куски " + other.size() + " автоматов (" + join(other)
                    + ") совпали между собой, но не с этой игрой — видимо, статистику перед игрой не очистили. "
                    + "В статистику они не включены");
        }
    }

    private static String join(Set<String> l) {
        StringBuilder b = new StringBuilder();
        for (String x : l) b.append(b.length() > 0 ? ", " : "").append(x);
        return b.toString();
    }

    /** A piece that matched no one but counts by its own round markers (not a piece of another game). */
    static boolean ownMarkers(Seg sg) {
        return !sg.aligned && !sg.otherGame && !sg.markerStarts.isEmpty();
    }

    /** Signals of one change of owner of a point reach the rifles around it within this of each other. */
    static final long POINT_GROUP_MS = 500;
    /** The shot that took a point comes this long before the point's signal (650 ms in every test), give or take. */
    static final long POINT_DELAY_MS = 650, POINT_DELAY_TOL_MS = 100;

    /**
     * Control points. A point that changes owner sends a signal; the rifles within a few metres log it (0x87, no
     * data — not who took it, not which point), of either team. One change: the signals of several rifles at one
     * moment. It was taken by whoever of them fired 0.65 s before the signal — all of them when several did (who
     * hit the point the log does not say); everybody else who got the signal fought for it (a capture is not also
     * a fight for the one who took it).
     */
    private static void pointCaptures(Result res) {
        List<Ev> sig = new ArrayList<Ev>();
        for (Seg sg : res.segments) if (sg.aligned) for (Ev e : sg.evs) if (e.code == Proto.EV_POINT && e.round != -2) sig.add(e);
        if (sig.isEmpty()) return;
        Collections.sort(sig, new Comparator<Ev>() {
            public int compare(Ev a, Ev b) { return Long.compare(a.g, b.g); }
        });
        Map<String, long[]> shotsOf = new HashMap<String, long[]>();
        for (Map.Entry<String, List<long[]>> en : res.shots.entrySet()) {
            long[] t = new long[en.getValue().size()];
            for (int i = 0; i < t.length; i++) t[i] = en.getValue().get(i)[0];
            shotsOf.put(en.getKey(), t); // already in time order
        }
        int i = 0;
        while (i < sig.size()) {
            int j = i;
            Set<String> near = new java.util.LinkedHashSet<String>();
            boolean approx = false;
            while (j < sig.size() && sig.get(j).g - sig.get(i).g <= POINT_GROUP_MS) {
                near.add(sig.get(j).seg.rifle.mac);
                approx |= sig.get(j).seg.approx;
                j++;
            }
            long g = sig.get((i + j - 1) / 2).g;
            GameEvent ge = new GameEvent();
            ge.g = g;
            ge.round = sig.get(i).round;
            ge.type = GameEvent.POINT_CAPTURE;
            ge.approx = approx;
            ge.capturedBy = new ArrayList<String>();
            ge.near = new ArrayList<String>();
            for (String mac : near) {
                long[] t = shotsOf.get(mac);
                if (t != null && near(t, g - POINT_DELAY_MS, POINT_DELAY_TOL_MS)) ge.capturedBy.add(mac);
                else ge.near.add(mac);
            }
            Round r = ge.round >= 0 && ge.round < res.rounds.size() ? res.rounds.get(ge.round) : res.unassigned;
            for (String mac : near) {
                PlayerStats ps = r.players.get(mac);
                if (ps == null) continue;
                if (ge.capturedBy.contains(mac)) ps.pointCaptures++;
                else ps.pointFights++;
            }
            res.events.add(ge);
            i = j;
        }
        Collections.sort(res.events, new Comparator<GameEvent>() {
            public int compare(GameEvent a, GameEvent b) { return Long.compare(a.g, b.g); }
        });
    }

    /**
     * The admin ends a round with mass kills from the remote as the fight dies down: kills with nothing before
     * them this close to the end of the fight window (or after it) are that, not the boss or a grenade.
     */
    static final long ADMIN_KILL_END_MS = 20_000;

    /** Hits of one fight are at most this far apart. */
    static final long FIGHT_LINK_MS = 90_000;

    /** Fights: chains of player hits (each within 90 s of the previous), at least 6 hits: {start, end, hits}. */
    static List<long[]> fights(List<Long> hitsG) {
        final long link = FIGHT_LINK_MS;
        final int minFight = 6;
        List<long[]> fights = new ArrayList<long[]>();
        if (hitsG.isEmpty()) return fights;
        long st = hitsG.get(0), en = st;
        int cnt = 1;
        for (int i = 1; i <= hitsG.size(); i++) {
            if (i < hitsG.size() && hitsG.get(i) - en <= link) {
                en = hitsG.get(i);
                cnt++;
                continue;
            }
            if (cnt >= minFight) fights.add(new long[]{st, en, cnt});
            if (i < hitsG.size()) { st = hitsG.get(i); en = st; cnt = 1; }
        }
        return fights;
    }

    /** A player's hit on the common timeline: who hit whom (markers are no hits). */
    public static class PlayHit {
        public long g;
        public String by, to;
        Ev ev;
    }

    /** Hits with from <= g < to. */
    static List<PlayHit> hitsIn(Result res, long from, long to) {
        List<PlayHit> l = new ArrayList<PlayHit>();
        for (PlayHit h : res.playHits) if (h.g >= from && h.g < to) l.add(h);
        return l;
    }

    /** Mutual players of these hits: those who both hit somebody and were hit. */
    static Set<String> mutual(List<PlayHit> hits) {
        Set<String> by = new HashSet<String>(), to = new HashSet<String>();
        for (PlayHit h : hits) { by.add(h.by); to.add(h.to); }
        by.retainAll(to);
        return by;
    }

    /**
     * Whether the hits from <= g < to are play. Checking the rifles before the game, many shoot at targets that
     * do not shoot back; at a demonstration one instructor shoots and nobody shoots at him. In play the mutual
     * players (hit somebody and were hit here) are at least half of the game's players, and at least 2 — a duel
     * is play; and the hits between them are at least half of all. Both are needed: two who happened to hit
     * each other at the check make 2 mutual players, but their hits are still a tiny part. Shares, not counts:
     * the club plays with thirty players and with five.
     */
    public static boolean isPlay(Result res, Settings s, long from, long to) {
        List<PlayHit> hits = hitsIn(res, from, to);
        if (hits.isEmpty()) return false;
        Set<String> m = mutual(hits);
        if (m.size() < Math.max(s.mutualPlayersMin, s.mutualPlayersShare * res.gamePlayers)) return false;
        return between(hits, m) >= s.mutualHitsShare * hits.size();
    }

    /** Hits between the given players. */
    private static int between(List<PlayHit> hits, Set<String> m) {
        int n = 0;
        for (PlayHit h : hits) if (m.contains(h.by) && m.contains(h.to)) n++;
        return n;
    }

    /** A chain of hits is mutual by itself: at least 2 of its players hit and were hit, and most hits are between them. */
    private static boolean mutualChain(List<PlayHit> chain, Settings s) {
        Set<String> m = mutual(chain);
        return m.size() >= s.mutualPlayersMin && between(chain, m) >= s.mutualHitsShare * chain.size();
    }

    /**
     * Fight window of every round — where play really went on, for the times. The round's hits form chains like
     * fights(); a chain is play when it is mutual by itself: at least 2 mutual players of the chain, and hits
     * between them at least half of its hits. Mutual players are taken per chain, not per round: within a whole
     * round nearly everybody hit and was hit sometime, so a check of the rifles joined to the warm-up would pass
     * as play, and a fight's last minutes could break into chains of mutual hits too small to keep. A chain of
     * fewer than windowChainMin hits or under a twentieth of the round's hits is stray (a break, the same two
     * players). The window runs from the first hit of the play chains to the last; pauses inside stay (a few
     * players look for each other long). It cuts no statistics.
     */
    private static void fightWindows(Result res, Settings s) {
        Map<Integer, List<PlayHit>> byRound = new HashMap<Integer, List<PlayHit>>();
        for (PlayHit h : res.playHits) {
            if (h.ev.round < 0 || h.ev.round >= res.rounds.size()) continue;
            List<PlayHit> l = byRound.get(h.ev.round);
            if (l == null) { l = new ArrayList<PlayHit>(); byRound.put(h.ev.round, l); }
            l.add(h);
        }
        for (Map.Entry<Integer, List<PlayHit>> en : byRound.entrySet()) {
            List<PlayHit> hs = en.getValue();
            long from = Long.MAX_VALUE, to = Long.MIN_VALUE;
            int a = 0;
            while (a < hs.size()) {
                int b = a;
                while (b + 1 < hs.size() && hs.get(b + 1).g - hs.get(b).g <= FIGHT_LINK_MS) b++;
                List<PlayHit> chain = hs.subList(a, b + 1);
                int n = chain.size();
                if (n >= s.windowChainMin && (long) n * s.windowChainPart >= hs.size() && mutualChain(chain, s)) {
                    from = Math.min(from, chain.get(0).g);
                    to = Math.max(to, chain.get(n - 1).g);
                }
                a = b + 1;
            }
            if (from > to) continue;
            Round r = res.rounds.get(en.getKey());
            r.fightFrom = from;
            r.fightTo = to;
        }
    }

    /** Boundary before fight f: in the break, a little before its first hit (the shots that led to it belong to it). */
    static long beforeFight(List<long[]> fights, int f) {
        long start = fights.get(f)[0];
        long gap = f > 0 ? start - fights.get(f - 1)[1] : 60_000;
        return start - Math.min(30_000, gap / 2);
    }

    /**
     * Boundaries from the breaks in play: a break between fights is a round boundary when it is long (pauseMs) or
     * when the admin ended the round in it (mass kills with the remote). Breaks that already have a boundary are
     * skipped. byButton: the instructor asked for them — a fight with a twentieth of the hits of the biggest, or
     * one that is no play (rifles checked before the game, a demonstration, stray hits), does not make breaks of
     * its own.
     */
    static List<Long> pauseBoundaries(Result res, Settings s, List<Boundary> existing, boolean byButton) {
        List<long[]> fights = new ArrayList<long[]>(res.fights);
        if (byButton) {
            long biggest = 0;
            for (long[] f : fights) biggest = Math.max(biggest, f[2]);
            for (int i = fights.size() - 1; i >= 0; i--) {
                long[] f = fights.get(i);
                if (f[2] * 20 < biggest || !isPlay(res, s, f[0], f[1] + 1)) fights.remove(i);
            }
        }
        List<Long> signals = byButton ? roundEndSignals(res, s) : new ArrayList<Long>();
        List<Long> out = new ArrayList<Long>();
        for (int i = 1; i < fights.size(); i++) {
            long gapStart = fights.get(i - 1)[1], gapEnd = fights.get(i)[0];
            boolean has = false;
            for (Boundary b : existing) if (b.enabled && b.g >= gapStart && b.g <= gapEnd) has = true;
            if (has) continue;
            boolean signal = false;
            for (long g : signals) if (g >= gapStart - 60_000 && g <= gapEnd) signal = true; // the admin kills as the fight dies down
            if (gapEnd - gapStart < s.pauseMs && !signal) continue;
            out.add(gapEnd - Math.min(30_000, (gapEnd - gapStart) / 2));
        }
        return out;
    }

    /** Boundaries the instructor gets from the button «По перерывам»: where the play itself paused. */
    public static List<Long> suggestBoundaries(Result res, Settings s) {
        return pauseBoundaries(res, s, res.boundaries, true);
    }

    /**
     * Moments the admin ended a round: deaths with nothing before them (the remote) on at least 3 rifles and a
     * quarter of all within 90 s. ("New game" is no signal: medkits and bases give it all game long.) Only
     * aligned logs count.
     */
    private static List<Long> roundEndSignals(Result res, Settings s) {
        List<long[]> ev = new ArrayList<long[]>(); // {g, rifle}
        for (Seg sg : res.segments) {
            if (!sg.aligned) continue;
            for (int i = 0; i < sg.evs.size(); i++) {
                Ev e = sg.evs.get(i);
                if (isMarker(e, s)) continue;
                if (e.code == Proto.EV_DEATH && deathCause(sg, i, s) < 0) ev.add(new long[]{e.g, System.identityHashCode(sg.rifle)});
            }
        }
        Collections.sort(ev, new Comparator<long[]>() {
            public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); }
        });
        Set<Long> all = new HashSet<Long>();
        for (Seg sg : res.segments) if (sg.aligned) all.add((long) System.identityHashCode(sg.rifle));
        int need = Math.max(3, (all.size() + 3) / 4);
        List<Long> out = new ArrayList<Long>();
        long lastSignal = Long.MIN_VALUE;
        for (int i = 0; i < ev.size(); i++) {
            Set<Long> rifles = new HashSet<Long>();
            for (int j = i; j < ev.size() && ev.get(j)[0] - ev.get(i)[0] <= 90_000; j++) rifles.add(ev.get(j)[1]);
            if (rifles.size() >= need && ev.get(i)[0] - lastSignal > 90_000) {
                out.add(ev.get(i)[0]);
                lastSignal = ev.get(i)[0];
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ main entry

    public static Result analyze(List<RifleLog> logs, Settings s, List<Anchor> disabledAnchors, List<Anchor> addedAnchors) {
        return analyze(logs, s, disabledAnchors, addedAnchors, null);
    }

    public static Result analyze(List<RifleLog> logs, Settings s, List<Anchor> disabledAnchors, List<Anchor> addedAnchors,
                                 Anchor gameStart) {
        return analyze(logs, s, disabledAnchors, addedAnchors, gameStart, null);
    }

    public static Result analyze(List<RifleLog> logs, Settings s, List<Anchor> disabledAnchors, List<Anchor> addedAnchors,
                                 Anchor gameStart, List<TeamFix> teamFixes) {
        return analyze(logs, s, disabledAnchors, addedAnchors, gameStart, teamFixes, null);
    }

    public static Result analyze(List<RifleLog> logs, Settings s, List<Anchor> disabledAnchors, List<Anchor> addedAnchors,
                                 Anchor gameStart, List<TeamFix> teamFixes, List<RoundMark> ffaRounds) {
        return analyze(logs, s, disabledAnchors, addedAnchors, gameStart, teamFixes, ffaRounds, null);
    }

    /**
     * forcedSegments: parts of logs (mac + segment index) the instructor included although they matched no
     * other rifle in time — he knows the rifle played in this game.
     */
    public static Result analyze(List<RifleLog> logs, Settings s, List<Anchor> disabledAnchors, List<Anchor> addedAnchors,
                                 Anchor gameStart, List<TeamFix> teamFixes, List<RoundMark> ffaRounds,
                                 List<Anchor> forcedSegments) {
        Result res = new Result();
        res.unassigned.number = -1;
        for (RifleLog r : logs) {
            List<RifleLog> l = res.byId.get(r.id);
            if (l == null) { l = new ArrayList<RifleLog>(); res.byId.put(r.id, l); }
            l.add(r);
            r.dupNo = l.size();
            if (l.size() > 1) res.duplicateIds.add(r.id);
            res.segments.addAll(parse(r, s));
        }
        for (Integer d : res.duplicateIds) {
            res.warnings.add("ID " + d + " стоит на " + res.byId.get(d).size()
                    + " автоматах. Попадания этого ID распределены между ними по совпадению с выстрелами");
        }
        align(res.segments, s, res, forcedSegments);

        // ---- player hits on the common timeline (markers excluded): activity chart and fights
        List<Long> hitsG = new ArrayList<Long>();
        for (Seg sg : res.segments) if (sg.aligned) for (Ev e : sg.evs) {
            if (e.code == Proto.EV_HIT && !isMarker(e, s)) hitsG.add(e.g);
        }
        Collections.sort(hitsG);
        if (res.minG != Long.MAX_VALUE && res.maxG >= res.minG) {
            int minutes = (int) Math.min(24 * 60, (res.maxG - res.minG) / 60000 + 1);
            res.hitsPerMinute = new int[minutes];
            for (long g : hitsG) {
                int m = (int) ((g - res.minG) / 60000);
                if (m >= 0 && m < minutes) res.hitsPerMinute[m]++;
            }
        }
        res.hitsG = hitsG;
        res.fights = fights(hitsG);
        List<long[]> fights = res.fights;
        // the same hits with who hit whom (the shooters of the other hits are found below), and the players of
        // the game: what tells play from a check of the rifles
        for (Seg sg : res.segments) if (sg.aligned) for (Ev e : sg.evs) {
            if (e.code != Proto.EV_HIT || isMarker(e, s)) continue;
            e.shooter = resolveShooter(e, res);
            PlayHit h = new PlayHit();
            h.g = e.g;
            h.by = e.shooter;
            h.to = sg.rifle.mac;
            h.ev = e;
            res.playHits.add(h);
        }
        Collections.sort(res.playHits, new Comparator<PlayHit>() {
            public int compare(PlayHit a, PlayHit b) { return Long.compare(a.g, b.g); }
        });
        Set<String> inGame = new HashSet<String>();
        for (Seg sg : res.segments) if (!sg.evs.isEmpty() && (sg.aligned || ownMarkers(sg))) inGame.add(sg.rifle.mac);
        res.gamePlayers = inGame.size();

        // ---- round boundaries from the remote's markers.
        // The instructor gives the marker before a round, never at its start: at the end of the previous
        // round, in the break, or while the players go to their bases — always before the first shots. So a
        // marker says "the next fight is a new round": the boundary stands just before that fight's first
        // hits, the same for all rifles, however many markers were given for it and on how many rifles.
        // Only a marker in the middle of a fight that goes on for more than 2 minutes after it (a round
        // restarted without a break) cuts the fight right at the marker.
        Map<Long, Set<Long>> byPlace = new java.util.TreeMap<Long, Set<Long>>(); // boundary -> rifles
        for (Seg sg : res.segments) {
            if (!sg.aligned) continue;
            for (long t : sg.markerStarts) {
                long m = t + sg.offset;
                int f = 0;
                while (f < fights.size() && fights.get(f)[0] <= m) f++;
                Long place;
                if (f > 0 && fights.get(f - 1)[1] - m > 120_000) place = m; // inside a fight that goes on
                else if (f < fights.size()) place = beforeFight(fights, f);
                else continue; // after the last fight: nothing to start
                // markers for the same restart within a few minutes are one boundary
                for (Long other : byPlace.keySet()) if (Math.abs(other - place) <= s.clusterGapMs) { place = other; break; }
                Set<Long> rif = byPlace.get(place);
                if (rif == null) { rif = new HashSet<Long>(); byPlace.put(place, rif); }
                rif.add((long) System.identityHashCode(sg.rifle));
            }
        }
        List<Boundary> bounds = new ArrayList<Boundary>();
        for (Map.Entry<Long, Set<Long>> en : byPlace.entrySet()) {
            Boundary bd = new Boundary();
            bd.g = en.getKey();
            bd.markerRifles = en.getValue().size();
            bounds.add(bd);
        }

        // games read before 0.11 kept their rounds from pauses when there were no markers at all
        if (s.warmupRounds < 0 && bounds.isEmpty() && s.splitByPauses) {
            for (long g : pauseBoundaries(res, s, bounds, false)) {
                Boundary bd = new Boundary();
                bd.g = g;
                bd.fromPause = true;
                bounds.add(bd);
            }
            if (!bounds.isEmpty()) res.warnings.add("Маркеров раундов не найдено — раунды разделены по паузам в бою. Проверьте их на шкале «Раунды»");
        }
        // a few hits before the game or in a break (rifles tried on targets, a stray hit) are no round of their
        // own: a part with less than a twentieth of the hits of the biggest one, or (games from 0.13) a part that
        // is no play, joins its neighbour (only the boundaries the app found are taken away, never the instructor's)
        while (true) {
            int n = bounds.size();
            long[] part = new long[n + 1];
            for (long g : hitsG) {
                int k = 0;
                while (k < n && g >= bounds.get(k).g) k++;
                part[k]++;
            }
            long biggest = 0;
            for (long c : part) biggest = Math.max(biggest, c);
            Boundary drop = null;
            // (in games before 0.11 the part before the first marker is the warm-up, however small)
            for (int k = s.warmupRounds < 0 ? 1 : 0; k <= n && drop == null; k++) {
                boolean small = part[k] * 20 < biggest;
                if (!small && (!s.playRounds || isPlay(res, s, k == 0 ? Long.MIN_VALUE : bounds.get(k - 1).g,
                        k < n ? bounds.get(k).g : Long.MAX_VALUE))) continue;
                if (k > 0 && !bounds.get(k - 1).manual) drop = bounds.get(k - 1);
                else if (k < n && !bounds.get(k).manual) drop = bounds.get(k);
            }
            if (drop == null) break;
            bounds.remove(drop);
        }
        if (addedAnchors != null) {
            for (Anchor an : addedAnchors) {
                long g = res.globalOf(an);
                if (g == Long.MIN_VALUE) {
                    res.warnings.add("Одна ручная граница раунда привязана к удалённому автомату и не применена");
                    continue;
                }
                Boundary b = new Boundary();
                b.g = g;
                b.manual = true;
                bounds.add(b);
            }
            Collections.sort(bounds, new Comparator<Boundary>() {
                public int compare(Boundary x, Boundary y) { return Long.compare(x.g, y.g); }
            });
        }
        if (s.noRounds) bounds.clear(); // only the instructor's start (below) may still cut off the warm-up
        if (gameStart != null) {
            long g = res.globalOf(gameStart);
            if (g != Long.MIN_VALUE) res.startG = g;
            if (g != Long.MIN_VALUE && s.startCutsWarmup) {
                // markers just before the start are the start itself; everything earlier is warm-up
                boolean near = false;
                for (Boundary b : bounds) if (Math.abs(b.g - g) <= s.clusterGapMs) { near = true; b.start = true; }
                List<Boundary> keep = new ArrayList<Boundary>();
                for (Boundary b : bounds) if (b.g >= g - s.clusterGapMs) keep.add(b);
                bounds = keep;
                if (!near) {
                    Boundary b = new Boundary();
                    b.g = g;
                    b.manual = true;
                    b.start = true;
                    bounds.add(0, b);
                }
            }
        }
        if (disabledAnchors != null) {
            for (Anchor an : disabledAnchors) {
                long g = res.globalOf(an);
                if (g == Long.MIN_VALUE) continue;
                // pause boundaries moved 30 s earlier in v0.4: still match ones switched off before that
                for (Boundary b : bounds) if (!b.manual && Math.abs(g - b.g) < (b.fromPause ? 31_000 : 1000)) b.enabled = false;
            }
        }
        // no rounds and no warm-up: the instructor's start cuts nothing either — the game is one piece
        if (s.noRounds && s.warmupRounds == 0) for (Boundary b : bounds) b.enabled = false;
        res.boundaries = bounds;
        List<Boundary> on = new ArrayList<Boundary>();
        for (Boundary b : bounds) if (b.enabled) on.add(b);
        // warm-up: everything before the instructor's start; else the first warmupRounds rounds as one block
        // (at least one round of the game is left); -1: the part before the first marker (games before 0.11).
        // From 0.13 only parts that are play count: a check of the rifles left between the instructor's
        // boundaries goes with the warm-up without taking a place of it.
        int warmRounds;
        Boundary first = on.isEmpty() ? null : on.get(0);
        if (first != null && first.start) warmRounds = 1;
        else if (s.warmupRounds < 0) warmRounds = first != null && first.markerRifles > 0 ? 1 : 0;
        else warmRounds = Math.min(s.warmupRounds, on.size());
        if (s.playRounds && s.warmupRounds > 0 && (first == null || !first.start)) {
            int played = 0;
            for (int k = 0; k <= on.size(); k++) {
                if (isPlay(res, s, k == 0 ? Long.MIN_VALUE : on.get(k - 1).g, k < on.size() ? on.get(k).g : Long.MAX_VALUE)) played++;
                if (played == s.warmupRounds) { warmRounds = Math.min(k + 1, on.size()); break; }
            }
        }
        for (int i = 0; i < warmRounds - 1; i++) on.get(i).inWarmup = true;
        List<Long> active = new ArrayList<Long>();
        for (int i = Math.max(0, warmRounds - 1); i < on.size(); i++) active.add(on.get(i).g);
        boolean warm = warmRounds > 0;

        // ---- round of every event
        for (Seg sg : res.segments) {
            List<Long> own = new ArrayList<Long>(); // the same boundaries for every rifle on the common timeline
            for (Ev e : sg.evs) {
                if (sg.aligned) {
                    e.round = roundOf(e.g, active, own, s);
                } else if (ownMarkers(sg)) {
                    int k = 0;
                    for (long t : sg.markerStarts) if (e.t >= t) k++;
                    e.round = Math.min(k, active.size());
                } else {
                    e.round = -2; // not part of this game: excluded
                }
            }
        }

        // ---- statistics (warm-up: see above, round 0 when there is one)
        int nRounds = active.size() + 1;
        for (int i = 0; i < nRounds; i++) {
            Round r = new Round();
            r.number = i;
            r.warmup = warm && i == 0;
            r.title = r.warmup ? "Пристрелка" : "Раунд " + (warm ? i : i + 1);
            r.startG = i == 0 ? Long.MIN_VALUE : active.get(i - 1);
            res.rounds.add(r);
        }
        res.unassigned.number = -1;
        res.unassigned.title = "Вне раундов";
        if (ffaRounds != null) {
            for (RoundMark m : ffaRounds) {
                if (m.wholeGame) {
                    for (Round r : res.rounds) r.ffa = true;
                    res.unassigned.ffa = true;
                    continue;
                }
                int idx = roundIndex(res, s, m.round, m.firstRound);
                if (idx >= 0 && idx < res.rounds.size()) res.rounds.get(idx).ffa = true;
            }
        }
        for (RifleLog rl : logs) {
            for (Round r : res.rounds) known(r, rl);
            known(res.unassigned, rl);
        }
        fightWindows(res, s);

        // ---- who fired every hit, and which team each player was in at that moment.
        // A read rifle records its own team changes; every hit also carries the shooter's team as it was at
        // the shot, which is all there is for players whose rifle was not read. A change to the marker's
        // colour (blue for a moment at the start of a round) is not a team.
        Teams teams = new Teams(res, s, teamFixes);
        for (Seg sg : res.segments) for (Ev e : sg.evs) {
            if (e.round == -2 || isMarker(e, s)) continue;
            if (e.code == Proto.EV_TEAM && e.b1 >= 0 && e.b1 < 4) teams.changed(sg.rifle.mac, sg.aligned ? e.g : Long.MIN_VALUE, e.b1);
            if (e.code != Proto.EV_HIT) continue;
            if (e.shooter == null) e.shooter = resolveShooter(e, res);
            if (sg.aligned) teams.observe(e.shooter, e.g, e.shooterTeam());
        }
        teams.sort();

        Map<String, Map<Integer, Integer>> hpVotes = new HashMap<String, Map<Integer, Integer>>(); // mac#round -> hp -> lives
        for (Seg sg : res.segments) {
            RifleLog me = sg.rifle;
            int maxHp = me.maxHp > 0 ? me.maxHp : 100;
            List<long[]> lifeHp = new ArrayList<long[]>();
            int[] left = new int[sg.evs.size()];
            int[] honest = honestDamage(sg, maxHp, s, lifeHp, left);
            for (long[] lh : lifeHp) {
                if (lh[0] < 0 || lh[0] >= res.rounds.size()) continue;
                String k = me.mac + "#" + lh[0];
                Map<Integer, Integer> v = hpVotes.get(k);
                if (v == null) { v = new HashMap<Integer, Integer>(); hpVotes.put(k, v); }
                Integer c = v.get((int) lh[1]);
                v.put((int) lh[1], c == null ? 1 : c + 1);
            }
            // The log is the truth: hits come only while alive, a death only to the living. "dead" only tells
            // whether a new game / reanimation brought him back; a hit or a shot means he is back anyway (some
            // ways back to the game are not recorded).
            boolean dead = false;
            boolean[] friendlyAt = new boolean[sg.evs.size()];
            for (int ei = 0; ei < sg.evs.size(); ei++) {
                Ev e = sg.evs.get(ei);
                if (e.round == -2) continue;
                Round r = e.round >= 0 && e.round < res.rounds.size() ? res.rounds.get(e.round) : res.unassigned;
                PlayerStats ps = r.players.get(me.mac);
                if (isMarker(e, s)) {
                    // not statistics; a marker hit still took health (honestDamage), a marker event its own effect
                    if (startsLife(e.code)) dead = false;
                    continue;
                }
                switch (e.code) {
                    case Proto.EV_SHOT:
                        dead = false;
                        ps.shots++;
                        if (sg.aligned) {
                            List<long[]> l = res.shots.get(me.mac);
                            if (l == null) { l = new ArrayList<long[]>(); res.shots.put(me.mac, l); }
                            l.add(new long[]{e.g, (e.b1 & 0xFF) | ((e.b2 & 0xFF) << 8)});
                        }
                        break;
                    case Proto.EV_HIT: {
                        dead = false;
                        int dmg = e.damage();
                        int eff = honest[ei];
                        String sk = e.shooter;
                        ps.hitsTaken++;
                        ps.dmgTakenRaw += dmg;
                        ps.dmgTakenEff += eff;
                        inc(ps.hitsFrom, sk, 1);
                        PlayerStats sh = shooterStats(r, sk, e);
                        sh.hitsGiven++;
                        sh.dmgGivenRaw += dmg;
                        sh.dmgGivenEff += eff;
                        inc(sh.hitsTo, me.mac, 1);
                        GameEvent ge = sg.aligned ? event(res, e, GameEvent.HIT, sk, me.mac) : null;
                        if (ge != null) { ge.damage = dmg; ge.eff = eff; }
                        int victimTeam = teams.at(me.mac, e.round, sg.aligned ? e.g : Long.MIN_VALUE, me.team);
                        friendlyAt[ei] = !r.ffa && e.shooterTeam() == victimTeam;
                        if (ge != null) ge.friendly = friendlyAt[ei];
                        if (friendlyAt[ei]) {
                            sh.friendlyHits++;
                            sh.friendlyDmg += eff;
                        }
                        break;
                    }
                    case Proto.EV_DEATH: {
                        // counted by its cause: a hit (the shooter's kill), radiation / an anomaly (nobody's kill);
                        // nothing before it — the admin's remote, a grenade, the boss — is not a death in statistics
                        dead = true;
                        int c = deathCause(sg, ei, s);
                        Ev ce = c >= 0 ? sg.evs.get(c) : null;
                        if (ce == null) {
                            if (s.adminKillsCount && sg.aligned && r.hasFight() && e.g >= r.fightFrom
                                    && e.g <= r.fightTo - ADMIN_KILL_END_MS) {
                                // in the fight: the boss's remote, a grenade — nobody's kill, the health left is damage taken
                                ps.deaths++;
                                ps.deathsByAdmin++;
                                ps.dmgTakenEff += left[ei];
                                ps.dmgTakenRaw += left[ei];
                                GameEvent ke = event(res, e, GameEvent.KILL, null, me.mac);
                                ke.reason = GameEvent.BY_ADMIN;
                                ke.damage = left[ei];
                                break;
                            }
                            ps.adminDeaths++;
                            if (sg.aligned) event(res, e, GameEvent.ADMIN_KILL, null, me.mac);
                            break;
                        }
                        ps.deaths++;
                        String killer = ce.code == Proto.EV_HIT ? ce.shooter : null;
                        boolean friendly = killer != null && friendlyAt[c];
                        if (killer == null) ps.deathsNoKiller++;
                        else {
                            inc(ps.killedBy, killer, 1);
                            PlayerStats k = r.players.get(killer);
                            if (k != null) {
                                k.kills++;
                                if (friendly) k.friendlyKills++;
                                inc(k.killsOf, me.mac, 1);
                            }
                        }
                        if (sg.aligned) {
                            GameEvent ke = event(res, e, GameEvent.KILL, killer, me.mac);
                            ke.friendly = friendly;
                            ke.reason = killer != null ? GameEvent.BY_HIT : GameEvent.BY_ENVIRONMENT;
                        }
                        break;
                    }
                    case Proto.EV_HEALTH: {
                        int dlt = e.healthDelta();
                        if (dlt > 0) ps.heals++;
                        if (dlt > 0 && sg.aligned) event(res, e, GameEvent.HEAL, null, me.mac).amount = dlt;
                        break;
                    }
                    case Proto.EV_AMMO:
                        ps.ammo++;
                        if (sg.aligned) event(res, e, GameEvent.AMMO, null, me.mac);
                        break;
                    case Proto.EV_NEW_GAME:
                    case Proto.EV_REVIVE:
                    case Proto.EV_POWER_ON:
                        if (dead) ps.revives++;
                        if (dead && sg.aligned) event(res, e, GameEvent.RESPAWN, null, me.mac);
                        dead = false;
                        break;
                    case Proto.EV_FLAG_TAKE:
                        ps.flagCaptures++;
                        if (sg.aligned) event(res, e, GameEvent.FLAG_CAPTURE, null, me.mac);
                        break;
                    case Proto.EV_FLAG_PASS:
                        ps.flagDeliveries++;
                        if (sg.aligned) event(res, e, GameEvent.FLAG_DELIVER, null, me.mac);
                        break;
                    default:
                        break;
                }
            }
        }
        // starting health of every read player in every round: what most of his lives had (on a tie the one
        // preferred for the overkill — the rifle's setting, then USUAL_HP)
        for (RifleLog rl : logs) {
            int[] cand = candidates(rl.maxHp > 0 ? rl.maxHp : 100);
            for (int i = 0; i < res.rounds.size(); i++) {
                Map<Integer, Integer> v = hpVotes.get(rl.mac + "#" + i);
                PlayerStats p = res.rounds.get(i).players.get(rl.mac);
                if (v == null || p == null) continue;
                int best = 0;
                for (int hp : cand) {
                    Integer c = v.get(hp);
                    if (c != null && (best == 0 || c > v.get(best))) best = hp;
                }
                p.startHp = best;
            }
        }
        // players: read rifles and the shooters the instructor marked; anyone else only acts on them
        java.util.Set<String> players = new java.util.HashSet<String>(s.includedShooters);
        for (RifleLog rl : logs) players.add(rl.mac);
        timeline(res, players);
        // shots in time order: they are taken log piece by log piece, and a piece included by hand stands where it fits
        for (List<long[]> l : res.shots.values()) {
            Collections.sort(l, new Comparator<long[]>() {
                public int compare(long[] x, long[] y) { return Long.compare(x[0], y[0]); }
            });
        }
        pointCaptures(res);
        // team of every player in every round
        for (int i = 0; i < res.rounds.size(); i++) {
            for (PlayerStats p : res.rounds.get(i).players.values()) p.team = teams.ofRound(p.key, i, p.team);
        }
        for (PlayerStats p : res.unassigned.players.values()) p.team = teams.at(p.key, -1, Long.MAX_VALUE, p.team);

        List<Round> all = new ArrayList<Round>();
        for (Round r : res.rounds) if (!r.warmup) all.add(r);
        all.add(res.unassigned);
        Map<String, Map<Integer, Integer>> roundsPerTeam = new HashMap<String, Map<Integer, Integer>>();
        for (Round r : all) for (PlayerStats p : r.players.values()) {
            PlayerStats t = res.total.get(p.key);
            if (t == null) {
                t = new PlayerStats();
                t.key = p.key; t.id = p.id; t.team = p.team; t.known = p.known; t.mac = p.mac;
                res.total.put(t.key, t);
            }
            t.add(p);
            t.bestStreak = Math.max(t.bestStreak, p.bestStreak);
            if (p.active() && p.team >= 0) {
                if (!t.teamsPlayed.contains(p.team)) t.teamsPlayed.add(p.team);
                Map<Integer, Integer> m = roundsPerTeam.get(p.key);
                if (m == null) { m = new HashMap<Integer, Integer>(); roundsPerTeam.put(p.key, m); }
                Integer c = m.get(p.team);
                m.put(p.team, c == null ? 1 : c + 1);
            }
        }
        // in the total a player counts for the team he played most rounds for (the later one on a tie)
        for (PlayerStats t : res.total.values()) {
            Map<Integer, Integer> m = roundsPerTeam.get(t.key);
            if (m == null) continue;
            int best = -1;
            for (Integer team : t.teamsPlayed) if (best < 0 || m.get(team) >= m.get(best)) best = team;
            t.team = best;
            if (teams.wholeGameFix(t.key) >= 0) {
                t.team = teams.wholeGameFix(t.key);
                t.teamsPlayed.clear();
                t.teamsPlayed.add(t.team);
            }
        }
        // a rifle whose whole log matched nobody (switched on but not in this game, statistics of an earlier
        // game) is not a player of this game: it stays only in the warning, not as a row of zeros
        for (RifleLog rl : logs) {
            boolean played = false, any = false;
            for (Seg sg : res.segments) {
                if (sg.rifle != rl || sg.evs.isEmpty()) continue;
                if (res.unaligned.contains(sg)) any = true;
                else if (sg.aligned || ownMarkers(sg)) played = true;
            }
            if (!any || played) continue;
            res.excluded.add(rl.mac);
            res.total.remove(rl.mac);
            for (Round r : res.rounds) r.players.remove(rl.mac);
            res.unassigned.players.remove(rl.mac);
        }
        // not read and not marked: out of the tables (their effect on the players stays in the players' rows)
        for (PlayerStats t : new ArrayList<PlayerStats>(res.total.values())) {
            if (players.contains(t.key)) continue;
            res.outsiders.put(t.key, t);
            res.total.remove(t.key);
        }
        for (Round r : res.rounds) r.players.keySet().retainAll(players);
        res.unassigned.players.keySet().retainAll(players);
        if (res.unalignedEvents > 0) {
            res.warnings.add(res.unalignedEvents + " выстрелов/попаданий не отнесены ни к одному раунду (учтены только в «Итого»)");
        }
        if (res.ambiguousHits > 0) {
            res.warnings.add(res.ambiguousHits + " попаданий от повторяющихся ID не удалось точно приписать автомату");
        }
        return res;
    }

    /**
     * Team of each player over time: the rifle's own team changes, else the colour of the hits he made,
     * corrected by the instructor's fixes.
     */
    private static final class Teams {
        private final Result res;
        private final Map<String, List<long[]>> obs = new HashMap<String, List<long[]>>(); // {g, team} from hits
        private final Map<String, List<long[]>> own = new HashMap<String, List<long[]>>(); // {g, team} recorded changes
        private long endG = Long.MIN_VALUE; // last moment of the game
        private final Map<String, Integer> whole = new HashMap<String, Integer>();
        private final Map<String, Integer> perRound = new HashMap<String, Integer>(); // key#round -> team

        Teams(Result res, Settings s, List<TeamFix> fixes) {
            this.res = res;
            if (fixes == null) return;
            for (TeamFix f : fixes) {
                if (f.round == null && !f.firstRound) { whole.put(f.key, f.team); continue; }
                int idx = roundIndex(res, s, f.round, f.firstRound);
                if (idx < 0) continue; // that round no longer exists
                perRound.put(f.key + "#" + idx, f.team);
            }
        }

        int wholeGameFix(String key) {
            Integer t = whole.get(key);
            return t == null ? -1 : t;
        }

        void observe(String key, long g, int team) {
            List<long[]> l = obs.get(key);
            if (l == null) { l = new ArrayList<long[]>(); obs.put(key, l); }
            l.add(new long[]{g, team});
        }

        /** A team change recorded by the rifle (g = MIN_VALUE when its log is not on the common timeline). */
        void changed(String key, long g, int team) {
            List<long[]> l = own.get(key);
            if (l == null) { l = new ArrayList<long[]>(); own.put(key, l); }
            l.add(new long[]{g, team});
        }

        void sort() {
            Comparator<long[]> byTime = new Comparator<long[]>() {
                public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); }
            };
            for (List<long[]> l : obs.values()) Collections.sort(l, byTime);
            for (List<long[]> l : own.values()) Collections.sort(l, byTime);
            for (Seg sg : res.segments) if (sg.aligned && !sg.evs.isEmpty()) endG = Math.max(endG, sg.evs.get(sg.evs.size() - 1).g);
        }

        /** Team the rifle had switched to by the moment g, or null if it had not recorded a change yet. */
        private Integer ownAt(String key, long g) {
            List<long[]> l = own.get(key);
            if (l == null) return null;
            long[] last = null;
            for (long[] o : l) { if (o[0] <= g) last = o; else break; }
            return last == null ? null : (int) last[1];
        }

        private Integer fix(String key, int round) {
            Integer t = whole.get(key);
            if (t != null) return t;
            return round >= 0 ? perRound.get(key + "#" + round) : null;
        }

        /** Team at a moment: fix, else the rifle's last change before it, else the hits (last before, first after), else fallback. */
        int at(String key, int round, long g, int fallback) {
            Integer f = fix(key, round);
            if (f != null) return f;
            Integer own = ownAt(key, g == Long.MIN_VALUE ? Long.MAX_VALUE : g);
            if (own != null) return own;
            List<long[]> l = obs.get(key);
            if (l == null || l.isEmpty()) return fallback;
            if (g == Long.MIN_VALUE) return (int) l.get(l.size() - 1)[1];
            long[] last = null;
            for (long[] o : l) { if (o[0] <= g) last = o; else break; }
            return (int) (last != null ? last : l.get(0))[1];
        }

        /**
         * Team for a whole round: fix, else the team most of his hits in the round were made with, else the
         * team his rifle was switched to for most of the round.
         */
        int ofRound(String key, int round, int fallback) {
            Integer f = fix(key, round);
            if (f != null) return f;
            long from = round <= 0 ? Long.MIN_VALUE : res.rounds.get(round).startG;
            long to = round + 1 < res.rounds.size() ? res.rounds.get(round + 1).startG : Long.MAX_VALUE;
            List<long[]> l = obs.get(key);
            if (l != null) {
                int[] cnt = new int[4];
                boolean any = false;
                for (long[] o : l) if (o[0] >= from && o[0] < to && o[1] >= 0 && o[1] < 4) { cnt[(int) o[1]]++; any = true; }
                if (any) {
                    int best = 0;
                    for (int t = 1; t < 4; t++) if (cnt[t] > cnt[best]) best = t;
                    return best;
                }
            }
            Integer o = ownOfRound(key, from, to);
            if (o != null) return o;
            return at(key, -1, to == Long.MAX_VALUE ? Long.MAX_VALUE - 1 : to - 1, fallback);
        }

        private Integer ownOfRound(String key, long from, long to) {
            List<long[]> l = own.get(key);
            if (l == null || l.isEmpty()) return null;
            if (from == Long.MIN_VALUE) from = l.get(0)[0];
            if (to == Long.MAX_VALUE) to = Math.max(endG, l.get(l.size() - 1)[0]) + 1;
            long[] w = new long[4];
            Integer cur = ownAt(key, from);
            long t = from;
            for (long[] o : l) {
                if (o[0] <= from || o[0] >= to) continue;
                if (cur != null) w[cur] += o[0] - t;
                cur = (int) o[1];
                t = o[0];
            }
            if (cur != null) w[cur] += to - t;
            int best = -1;
            for (int k = 0; k < 4; k++) if (w[k] > 0 && (best < 0 || w[k] > w[best])) best = k;
            return best >= 0 ? (Integer) best : cur;
        }
    }

    private static void known(Round r, RifleLog rl) {
        PlayerStats p = r.players.get(rl.mac);
        if (p == null) {
            p = new PlayerStats();
            p.key = rl.mac;
            p.mac = rl.mac;
            p.id = rl.id;
            p.team = rl.team;
            p.known = true;
            r.players.put(rl.mac, p);
        }
    }

    private static PlayerStats shooterStats(Round r, String key, Ev e) {
        PlayerStats p = r.players.get(key);
        if (p == null) {
            p = new PlayerStats();
            p.key = key;
            p.id = e.shooterId();
            p.team = e.shooterTeam();
            p.known = false;
            r.players.put(key, p);
        }
        return p;
    }

    /** Which rifle fired this hit: unique ID -> that rifle; duplicate ID -> rifle with a shot at that moment. */
    private static String resolveShooter(Ev hit, Result res) {
        int sid = hit.shooterId();
        List<RifleLog> cands = res.byId.get(sid);
        if (cands == null || cands.isEmpty()) return "id:" + sid;
        if (cands.size() == 1) return cands.get(0).mac;
        if (hit.seg.aligned) {
            String best = null;
            long bestD = Long.MAX_VALUE;
            for (Seg sg : res.segments) {
                if (!sg.aligned || !cands.contains(sg.rifle)) continue;
                long d = nearest(sg.shotTimes, hit.g - sg.offset);
                if (d < bestD) { bestD = d; best = sg.rifle.mac; }
            }
            if (best != null && bestD <= 500) return best;
        }
        res.ambiguousHits++;
        return "id:" + sid + "?";
    }

    private static long nearest(long[] arr, long t) {
        if (arr.length == 0) return Long.MAX_VALUE;
        int lo = 0, hi = arr.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (arr[mid] < t) lo = mid + 1; else hi = mid;
        }
        long d = Math.abs(arr[lo] - t);
        if (lo > 0) d = Math.min(d, Math.abs(arr[lo - 1] - t));
        return d;
    }

    private static int roundOf(long g, List<Long> active, List<Long> own, Settings s) {
        int k = 0;
        for (int i = 0; i < active.size(); i++) {
            long b = active.get(i);
            long eff = b;
            for (long o : own) if (Math.abs(o - b) <= s.clusterGapMs) { eff = o; break; }
            if (g >= eff) k = i + 1;
        }
        return k;
    }

    static long floorDiv(long a, long b) {
        long q = a / b;
        if ((a % b != 0) && ((a < 0) != (b < 0))) q--;
        return q;
    }

    static void inc(Map<String, Integer> m, String k, int v) {
        Integer c = m.get(k);
        m.put(k, c == null ? v : c + v);
    }
}
