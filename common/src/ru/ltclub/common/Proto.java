package ru.ltclub.common;

import java.util.ArrayList;
import java.util.List;

/** Constants of the LaserWar gen 8/9 rifle Bluetooth protocol (reverse engineered). */
public final class Proto {
    private Proto() {}

    public static final String SPP_UUID = "00001101-0000-1000-8000-00805f9b34fb";

    public static final int CMD_INFO = 0x10;
    public static final int CMD_RESTART = 0x16;
    public static final int CMD_SYSTEM = 0x2B;      // emulate system IR command / finish config
    public static final int CMD_SOUND_PAGE = 0x2C;
    public static final int CMD_WRITE_PARAM = 0x2E;
    public static final int CMD_READ_PARAM = 0x2F;
    public static final int CMD_AUTH = 0x30;
    public static final int CMD_CHARS_BEGIN = 0x34;  // forget the characters stored in the rifle
    public static final int CMD_CHAR = 0x32;         // store one character: [index][16-byte name][120 x u16]
    public static final int CMD_LOG_INFO = 0x60;
    public static final int CMD_LOG_PAGE = 0x61;

    public static final int ACK = 0x79; // 'y'

    // Log event codes
    public static final int EV_HIT = 0x80;
    public static final int EV_DEATH = 0x84;
    public static final int EV_REVIVE = 0x86;     // reanimation (remote, base): only the dead come back, ammo stays
    public static final int EV_TEAM = 0x88;       // team colour changed: b1 = new team
    public static final int EV_HEALTH = 0x8A;     // health changed by b1|b2<<8 (signed): radiation, anomaly, healing, doubling
    public static final int EV_AMMO = 0x8C;
    public static final int EV_SHOT = 0x8E;
    public static final int EV_POWER_ON = 0x8F;
    public static final int EV_POINT = 0x87;      // a control point near the rifle changed owner (no data; tests of 18.11.2026)
    public static final int EV_NEW_GAME = 0x90;   // new game (remote, medkit): full health and ammo, the dead come back
    public static final int EV_FLAG_TAKE = 0x92;  // flag captured
    public static final int EV_FLAG_PASS = 0x93;  // flag handed over / delivered

    /** What a log event is, for lists shown to the instructor. */
    public static String eventName(int code, int b1) {
        switch (code) {
            case EV_HIT: return "попадание";
            case EV_DEATH: return "смерть";
            case EV_REVIVE: return "реанимация";
            case EV_TEAM: return "смена команды на " + (b1 >= 0 && b1 < 4 ? TEAM_NAMES[b1].toLowerCase() : "?");
            case EV_HEALTH: return "изменение здоровья";
            case EV_AMMO: return "пополнение патронов";
            case EV_SHOT: return "выстрел";
            case EV_POWER_ON: return "включение";
            case EV_NEW_GAME: return "новая игра (оживление, аптечка)";
            case EV_FLAG_TAKE: return "захват флага";
            case EV_POINT: return "перехват точки рядом";
            case EV_FLAG_PASS: return "передача флага";
            default: return "неизвестное";
        }
    }

    /** Damage table: parameter value 0..15 -> damage points. */
    public static final int[] DAMAGE = {1, 2, 4, 5, 7, 10, 15, 17, 20, 25, 30, 35, 40, 50, 75, 100};

    public static final String[] TEAM_NAMES = {"Красная", "Синяя", "Жёлтая", "Зелёная"};
    public static final int[] TEAM_COLORS = {0xFFE75735, 0xFF64BEE1, 0xFFFFBF43, 0xFFA2C33E};

    public static final String[] WEAPON_TYPES = {"Неизвестно", "Штурмовая винтовка", "Полуавт. снайперская",
            "Пистолет-пулемёт", "Пулемёт", "Пистолет", "Тяжёлая снайперская", "Дробовик",
            "Пистолет с глушителем", "Гранатомёт"};

    public static String weaponName(int t) {
        return t >= 0 && t < WEAPON_TYPES.length ? WEAPON_TYPES[t] : WEAPON_TYPES[0];
    }

    public static String teamName(int t) {
        return t >= 0 && t < 4 ? TEAM_NAMES[t] : "?";
    }

    public static int damageIndexOf(int dmg) {
        for (int i = 0; i < DAMAGE.length; i++) if (DAMAGE[i] == dmg) return i;
        return -1;
    }

    /** Build a command frame: [cmd][len lo][len hi][data][xor], len = data+1, xor seeded with 0xFF. */
    public static byte[] frame(int cmd, byte[] data) {
        int n = data == null ? 0 : data.length;
        byte[] f = new byte[n + 4];
        f[0] = (byte) cmd;
        f[1] = (byte) ((n + 1) & 0xFF);
        f[2] = (byte) (((n + 1) >> 8) & 0xFF);
        if (n > 0) System.arraycopy(data, 0, f, 3, n);
        int x = 0xFF;
        for (int i = 0; i < n + 3; i++) x ^= (f[i] & 0xFF);
        f[n + 3] = (byte) x;
        return f;
    }

    public static String hex(byte[] b) {
        if (b == null) return "";
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte v : b) {
            sb.append(Character.forDigit((v >> 4) & 0xF, 16));
            sb.append(Character.forDigit(v & 0xF, 16));
        }
        return sb.toString();
    }

    public static byte[] unhex(String s) {
        if (s == null) return new byte[0];
        int n = s.length() / 2;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return b;
    }

    // ------------------------------------------------------------------ rifle parameters
    // Numbers, ranges and defaults are those of the official gen 9 app (TagerParameters); titles and value
    // labels follow the official app / PC program in Russian. Every parameter knows how to show itself, so
    // one editor serves the rifle settings, "preset for all" and the presets page.

    public static final int K_NUMBER = 0, K_TEAM = 1, K_DAMAGE = 2, K_TOGGLE = 3, K_CHOICE = 5, K_WEAPON = 6;

    public static final class Param {
        public final String key;
        public final String title;
        public final int number;
        public final boolean word;
        public final int min, max, step, def;
        public final int kind;
        public String unit = "";      // shown after the value and in the title
        public boolean invert;        // the rifle stores 1-x (AutoStart)
        public boolean perRifle;      // ID and team: set per rifle, never part of a preset
        public String group = "";     // section in the editor
        public int on = 1;            // K_TOGGLE: stored value for "on"
        public String[] options;      // K_CHOICE: labels for min..max
        public int div = 1;           // shown as value/div with one decimal (ms -> s)
        public int mul = 1;           // shown as value*mul (volume steps -> %)
        public String hint = "";      // one line under the title
        public int[] codes;           // the rifle stores codes[v] instead of v (colour when hit)
        public final java.util.Map<Integer, String> labels = new java.util.HashMap<Integer, String>();

        Param(String key, String title, int number, boolean word, int min, int max, int step, int def, int kind) {
            this.key = key; this.title = title; this.number = number; this.word = word;
            this.min = min; this.max = max; this.step = step; this.def = def; this.kind = kind;
        }

        Param unit(String u) { unit = u; return this; }
        Param codes(int... c) { codes = c; return this; }
        Param label(int v, String l) { labels.put(v, l); return this; }
        Param off(int v) { return label(v, "Выкл."); }
        Param hint(String h) { hint = h; return this; }

        /** Value as the rifle stores it (before firmware limits, see {@link #rifleValue}). */
        public int toRifle(int v) {
            if (invert) v = 1 - v;
            if (codes != null && v >= 0 && v < codes.length) v = codes[v];
            return v;
        }

        /** Value read from the rifle back into the editor's terms; an unknown code is kept as is. */
        public int fromRifle(int raw) {
            if (!word) raw &= 0xFF;
            if (codes != null) {
                for (int i = 0; i < codes.length; i++) if (codes[i] == raw) return i;
                return raw;
            }
            return invert ? 1 - raw : raw;
        }

        /** Range of the editor control (damage is an index into DAMAGE). */
        public int lo() { return kind == K_DAMAGE ? 0 : min; }
        public int hi() { return kind == K_DAMAGE ? 15 : kind == K_WEAPON ? WEAPON_TYPES.length - 1 : max; }

        public String titleWithUnit() {
            return title + (unit.length() > 0 && kind == K_NUMBER ? ", " + unit : "");
        }

        /** Value as the instructor reads it: "Выкл.", "0.8", "75%", "Автомат"… (without the unit). */
        public String format(int v) {
            String l = labels.get(v);
            if (l != null) return l;
            switch (kind) {
                case K_TEAM: return teamName(v);
                case K_DAMAGE: return v >= 0 && v < 16 ? String.valueOf(DAMAGE[v]) : "?";
                case K_WEAPON: return weaponName(v);
                case K_TOGGLE: return v != 0 ? "Вкл." : "Выкл.";
                case K_CHOICE: return v - min >= 0 && v - min < options.length ? options[v - min] : String.valueOf(v);
                default:
                    if (div > 1) return String.format(java.util.Locale.US, "%.1f", v / (double) div);
                    return String.valueOf(v * mul);
            }
        }

        /** Short form for tables and preset cards: value with its unit. */
        public String formatShort(int v) {
            String f = format(v);
            return kind == K_NUMBER && !labels.containsKey(v) && unit.length() > 0 ? f + " " + unit : f;
        }
    }

    public static final List<Param> PARAMS = new ArrayList<Param>();
    /**
     * What a preset may contain, in editor order: every rifle setting except ID (team only when chosen —
     * quest characters change it), then the two character-only entries.
     */
    public static final List<Param> PRESET_PARAMS = new ArrayList<Param>();
    public static Param P_CHAR_SOUND, P_CHAR_KEEP;
    public static Param P_ID, P_TEAM, P_HEALTH, P_DAMAGE, P_TYPE, P_FF, P_AUTOSTART, P_AUTORELOAD,
            P_MAG_CAP, P_MAGS, P_FIRE_RATE, P_BURST;

    /** Editor sections in display order; PARAMS is kept in this order. */
    public static final String G_MAIN = "Основные ТТХ", G_MODES = "Режимы", G_HEALTH = "Ранение, лечение, возрождение",
            G_TIME = "Время", G_LIGHT = "Свечение, звук, вибрация", G_CHAR = "Персонаж в автомате";

    private static String group;

    static {
        group = "";
        P_ID = num("ID", "ID игрока", 1, false, 0, 125, 1, 1);
        P_ID.perRifle = true;
        group = G_MAIN;
        P_TEAM = add(new Param("TeamColor", "Цвет команды", 2, false, 0, 3, 1, 0, K_TEAM));
        P_TEAM.perRifle = true;
        P_TYPE = add(new Param("TagerType", "Тип оружия", 33, false, 0, 255, 1, 1, K_WEAPON));
        P_HEALTH = num("Health", "Здоровье", 3, true, 1, 999, 1, 100);
        P_DAMAGE = add(new Param("Damage", "Наносимый урон", 10, false, 0, 15, 1, 9, K_DAMAGE));
        P_MAGS = num("Magazines", "Магазины", 5, false, 0, 255, 1, 10);
        P_MAG_CAP = num("MagazineCapacity", "Патронов в магазине", 6, true, 1, 99, 1, 30);
        num("ReloadTime", "Перезарядка", 11, false, 1, 255, 1, 3).unit("с");
        P_BURST = num("SemultFire", "Режим огня", 7, false, 1, 255, 1, 255)
                .label(1, "Одиночный").label(255, "Автомат").hint("Одиночный, очередь из N выстрелов или автоматический огонь");
        P_FIRE_RATE = num("FireRate", "Скорострельность", 9, true, 10, 990, 10, 600).unit("выстр/мин");
        num("ShotPower", "Мощность выстрела", 20, false, 1, 100, 1, 100).unit("%");
        num("Overheating", "Перегрев ствола", 18, false, 10, 255, 1, 255).off(255)
                .hint("Сколько выстрелов подряд до перегрева");
        group = G_MODES;
        P_FF = add(new Param("FriendlyFire", "Огонь по своим", 8, false, 0, 255, 255, 0, K_TOGGLE));
        P_FF.on = 255;
        P_AUTOSTART = add(new Param("AutoStart", "Автостарт", 13, false, 0, 1, 1, 1, K_TOGGLE))
                .hint("Включение без активации с пульта");
        P_AUTOSTART.invert = true;
        P_AUTORELOAD = add(new Param("AutoReload", "Автоперезарядка", 12, false, 0, 1, 1, 0, K_TOGGLE));
        choice("ReloadType", "Тип перезарядки", 38, false, 0, "Сбросить", "Добавить")
                .hint("Что делать с оставшимися в магазине патронами");
        choice("TagerIRReceiverDisable", "Датчик поражения на оружии", 37, false, 1, "Выкл.", "Поломка оружия", "Ранение игрока");
        add(new Param("ScreenDisable", "Отключение экрана", 28, false, 0, 1, 1, 0, K_TOGGLE));
        group = G_HEALTH;
        Param p = num("ShockTime", "Время шока", 15, true, 100, 65000, 100, 800).unit("с");
        p.div = 1000;
        p = num("Invulnerability", "Неуязвимость после ранения", 16, true, 100, 3000, 100, 700).unit("с");
        p.div = 1000;
        num("RegenerationInterval", "Регенерация здоровья", 29, false, 0, 255, 1, 0).unit("с").off(0)
                .hint("Интервал восстановления 1 единицы здоровья");
        num("AutorespawnTime", "Автовозрождение", 30, true, 0, 300, 1, 0).unit("с").off(0)
                .hint("Через сколько секунд после «смерти» игрок оживает сам");
        num("BleedingHitLevel", "Начало кровотечения", 31, false, 0, 100, 1, 100).unit("%").off(100)
                .hint("Кровотечение начинается, когда здоровья меньше этого процента");
        num("BleedingInterval", "Интервал кровотечения", 32, false, 0, 255, 1, 0).unit("с").off(0);
        num("RifleBreakTime", "Время поломки оружия", 42, false, 1, 250, 1, 3).unit("с");
        group = G_TIME;
        num("TimeToStart", "Время до начала игры", 14, true, 0, 3600, 1, 0).unit("с").off(0);
        num("RoundTime", "Время раунда", 26, false, 0, 240, 1, 0).unit("мин").off(0);
        num("IdleTime", "Сигнал простоя", 19, false, 30, 240, 10, 60);
        group = G_LIGHT;
        num("BacklightLevel", "Уровень фонового свечения", 40, false, 0, 15, 1, 0).off(0);
        choice("HelmetHueOnHitted", "Цвет при ранении", 41, true, 0, "Цвет команды", "Жёлтый", "Оранжевый",
                "Красный", "Зелёный", "Лайм", "Перванш", "Синий", "Аква")
                .codes(0, 2690, 2624, 2592, 676, 1698, 1642, 1162, 682); // codes of the official app
        choice("VibroMode", "Режим вибрации", 21, false, 3, "Выкл.", "Имитация отдачи", "Тактильная связь", "Все события");
        p = num("FireSoundVolume", "Громкость выстрелов", 34, false, 1, 20, 1, 16).unit("%");
        p.mul = 5;
        p = num("EventSoundVolume", "Громкость событий", 35, false, 1, 20, 1, 8).unit("%");
        p.mul = 5;

        // Only in characters (presets stored in the rifle), numbers of the PC program. Not in PARAMS: the rifle
        // has no such settings to read or write.
        group = G_CHAR;
        String[] snd = new String[62];
        snd[0] = "Без звука";
        for (int i = 1; i < snd.length; i++) snd[i] = "Звук " + i;
        P_CHAR_SOUND = new Param("CharSound", "Звук при выборе", Proto.CHAR_SOUND, false, 0, 61, 1, 0, K_CHOICE)
                .hint("Звучит, когда игрок выбирает этого персонажа");
        P_CHAR_SOUND.options = snd;
        P_CHAR_SOUND.group = group;
        P_CHAR_KEEP = new Param("CharKeep", "Запоминать персонажа", Proto.CHAR_KEEP, false, 0, 1, 1, 1, K_TOGGLE)
                .hint("Остаётся выбранным после выключения автомата (в программе для ПК — «Сохранить»)");
        P_CHAR_KEEP.group = group;
        for (Param q : PARAMS) if (q != P_ID) PRESET_PARAMS.add(q);
        PRESET_PARAMS.add(P_CHAR_SOUND);
        PRESET_PARAMS.add(P_CHAR_KEEP);
    }


    private static Param num(String key, String title, int number, boolean word, int min, int max, int step, int def) {
        return add(new Param(key, title, number, word, min, max, step, def, K_NUMBER));
    }

    private static Param choice(String key, String title, int number, boolean word, int def, String... options) {
        Param p = new Param(key, title, number, word, 0, options.length - 1, 1, def, K_CHOICE);
        p.options = options;
        return add(p);
    }

    private static Param add(Param p) {
        p.group = group;
        PARAMS.add(p);
        return p;
    }

    // ------------------------------------------------------------------ firmware limits
    // Exactly the checks of the official app (Tager_8Gen.WriteParameter / ReadParameter). The version is
    // compared as the 5-digit number the rifle reports plus 60000: 9.02.08 -> 90208.

    /** Whether a rifle with this firmware has the parameter at all (it is neither read nor written otherwise). */
    public static boolean supported(int number, int fw) {
        if (number < 0) return false;
        if (number == 40) return fw >= 90200;
        if (number == 41) return fw >= 90201;
        if (number == 42) return fw >= 80146 && !(fw >= 90000 && fw < 90208);
        return true;
    }

    /** Value the rifle can take: old firmware knows only two states of the hit sensor on the weapon. */
    public static int limitForFirmware(int number, int value, int fw) {
        if (number == 37 && (fw < 80146 || (fw >= 90000 && fw < 90208))) return Math.min(1, value);
        return value;
    }

    // ------------------------------------------------------------------ characters
    // A character is a named set of parameters stored in the rifle; the player switches between them on the
    // rifle. Only the parameters the character uses are sent, so a character can change everything (a full
    // preset) or a couple of things (a modifier). Format of the official app and the PC program.

    public static final int CHAR_MAX = 60, CHAR_NAME = 16, CHAR_PAIRS = 120;
    /** Sound played when the character is chosen (1-based sound number, 0 = none) and "keep after restart". */
    public static final int CHAR_SOUND = 128, CHAR_KEEP = 129;

    private static final java.util.Map<Character, Byte> DISPLAY = new java.util.HashMap<Character, Byte>();
    static {
        // Cyrillic -> rifle display codes (official convertDictionary); Latin and digits go as they are.
        String ru = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабвгдеёжзийклмнопрстуфхцчшщъыьэюя";
        int[] code = {65, -96, 66, -95, -32, 69, -94, -93, -92, -91, -90, 75, -89, 77, 72, 79, -88, 80, 67, 84, -87, -86,
                88, -31, -85, -84, -30, -83, -82, 98, -81, -80, -79,
                97, -78, -77, -76, -29, 101, -75, -74, -73, -72, -71, -70, -69, -68, -67, 111, -66, 112, 99, -65, 121,
                -28, 120, -27, -64, -63, -26, -62, -61, -60, -59, -58, -57};
        for (int i = 0; i < ru.length(); i++) DISPLAY.put(ru.charAt(i), (byte) code[i]);
    }

    /** Name as 16 display bytes, padded with spaces; characters the display lacks become '?'. */
    public static byte[] displayName(String name) {
        byte[] b = new byte[CHAR_NAME];
        for (int i = 0; i < CHAR_NAME; i++) {
            char c = i < name.length() ? name.charAt(i) : ' ';
            Byte d = DISPLAY.get(c);
            b[i] = d != null ? d : c >= 32 && c < 127 ? (byte) c : (byte) '?';
        }
        return b;
    }

    /** Whether every letter of the name can be shown by the rifle. */
    public static boolean displayable(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!DISPLAY.containsKey(c) && (c < 32 || c >= 127)) return false;
        }
        return true;
    }

    /** Payload of command 0x32: [index 1-based][name 16][120 x u16 LE: parameter, value, parameter, value…]. */
    public static byte[] characterPayload(int index, String name, List<int[]> pairs) {
        if (pairs.size() > CHAR_PAIRS / 2) throw new IllegalArgumentException("too many parameters");
        byte[] d = new byte[1 + CHAR_NAME + CHAR_PAIRS * 2];
        d[0] = (byte) index;
        System.arraycopy(displayName(name), 0, d, 1, CHAR_NAME);
        int o = 1 + CHAR_NAME;
        for (int[] pv : pairs) {
            d[o] = (byte) pv[0]; d[o + 1] = (byte) (pv[0] >> 8);
            d[o + 2] = (byte) pv[1]; d[o + 3] = (byte) (pv[1] >> 8);
            o += 4;
        }
        return d;
    }

    public static Param paramByKey(String key) {
        for (Param p : PRESET_PARAMS) if (p.key.equals(key)) return p;
        return P_ID.key.equals(key) ? P_ID : null;
    }
}
