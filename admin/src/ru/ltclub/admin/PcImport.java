package ru.ltclub.admin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ru.ltclub.common.Proto;

/**
 * Reads a .preset file of the PC program (LasertagSetup): its characters ("Персонажи", folder InnerPresets)
 * and ordinary presets (folder Presets). A character keeps only the parameters marked for it in the PC
 * program; an ordinary preset becomes a full one. Values are converted to the rifle's terms the way the
 * PC program sends them (seconds -> ms, volume % -> steps, switched-off options -> their "off" value).
 */
public final class PcImport {
    private PcImport() {}

    public static class Result {
        public String name = "";
        public int order;
        public boolean character;   // the file marks the parameters the character changes
        public final Map<String, Integer> values = new LinkedHashMap<String, Integer>();
        public final List<String> skipped = new ArrayList<String>();
    }

    private static final Pattern PRESET = Pattern.compile("<Preset\\s+Name=\"([^\"]*)\"(?:\\s+Order=\"(-?\\d+)\")?");
    private static final Pattern TAG = Pattern.compile(
            "<([A-Za-z0-9_]+)\\s+Data=\"([^\"]*)\"\\s+isInInnerPreset=\"(True|False)\"(?:\\s+IsChecked=\"(True|False)\")?");

    /** PC tag -> our parameter key and how its value is converted. */
    private static final String[][] MAP = {
            {"TeamColor", "TeamColor", "raw"},
            {"FriendlyFire", "FriendlyFire", "check255"},
            {"Health", "Health", "raw"},
            {"SemultFire", "SemultFire", "raw"},
            {"FireRate", "FireRate", "raw"},
            {"Catridges", "MagazineCapacity", "raw"},
            {"Clips", "Magazines", "raw"},
            {"Damage", "Damage", "raw"},
            {"ReloadTime", "ReloadTime", "raw"},
            {"TimeShock", "ShockTime", "sec"},
            {"TimeToStart", "TimeToStart", "raw"},
            {"TimeUnbreakable", "Invulnerability", "sec"},
            {"Power", "ShotPower", "raw"},
            {"Peregrev", "Overheating", "orOff255"},
            {"TimeIdle", "IdleTime", "raw"},
            {"HomeUse", "AutoStart", "check"},
            {"AutoReload", "AutoReload", "check"},
            {"VibroType", "VibroMode", "raw"},
            {"Gen8_RoundTime", "RoundTime", "orOff0"},
            {"Gen8_ScreenDisable", "ScreenDisable", "check"},
            {"Gen8_RehenerationInterval", "RegenerationInterval", "orOff0"},
            {"Gen8_AutoRespawnTime", "AutorespawnTime", "orOff0"},
            {"Gen8_BleedingHitLevel", "BleedingHitLevel", "orOff100"},
            {"Gen8_BleedingInterval", "BleedingInterval", "orOff0"},
            {"Gen8_FireSoundVolume", "FireSoundVolume", "percent"},
            {"Gen8_EventSoundVolume", "EventSoundVolume", "percent"},
            {"Gen8_TagerIRReceiverDisable", "TagerIRReceiverDisable", "raw"},
            {"Gen8_ReloadType", "ReloadType", "raw"},
            {"Gen8_2_BacklightLevel", "BacklightLevel", "raw"},
            {"Gen8_2_HelmetHueOnHited", "HelmetHueOnHitted", "raw"},
            {"Gen8_RifleBreakTime", "RifleBreakTime", "raw"},
            {"InnerPreset_Sound", "CharSound", "raw"},
            {"InnerPreset_NeadSave", "CharKeep", "check"},
    };

    /** Parameters of the PC program the rifle has but which are not taken over (with the reason shown). */
    private static final String[][] NOT_TAKEN = {
            {"TagerType", "тип оружия (в программе для ПК другая нумерация)"},
            {"GamerID", "ID игрока"},
    };

    public static Result parse(String xml) {
        Result r = new Result();
        Matcher pm = PRESET.matcher(xml);
        if (!pm.find()) throw new IllegalArgumentException("это не файл пресета программы для ПК");
        r.name = unescape(pm.group(1)).trim();
        if (pm.group(2) != null) r.order = Integer.parseInt(pm.group(2));
        List<String[]> tags = new ArrayList<String[]>();
        Matcher m = TAG.matcher(xml);
        while (m.find()) tags.add(new String[]{m.group(1), m.group(2), m.group(3), m.group(4)});
        for (String[] t : tags) {
            if ("True".equals(t[2]) && !t[0].startsWith("InnerPreset_")) r.character = true;
        }
        for (String[] t : tags) {
            boolean marked = "True".equals(t[2]);
            String[] map = find(t[0]);
            if (map == null) {
                for (String[] nt : NOT_TAKEN) if (nt[0].equals(t[0]) && marked) r.skipped.add(nt[1]);
                continue;
            }
            Proto.Param p = Proto.paramByKey(map[1]);
            if (p == null) continue;
            boolean charOnly = p == Proto.P_CHAR_SOUND || p == Proto.P_CHAR_KEEP;
            // a character: only what the PC program marks; an ordinary preset: every setting, never the team
            if (r.character || charOnly ? !marked : p.perRifle) continue;
            // the PC program's "HomeUse" checkbox is not reliably auto start: in an ordinary preset leave it out
            if (!r.character && p == Proto.P_AUTOSTART) continue;
            Integer v = convert(map[2], t[1], t[3]);
            if (v == null) { r.skipped.add(p.title + " (непонятное значение «" + t[1] + "»)"); continue; }
            r.values.put(p.key, Math.max(p.lo(), Math.min(p.hi(), v)));
        }
        return r;
    }

    private static String[] find(String tag) {
        for (String[] m : MAP) if (m[0].equals(tag)) return m;
        return null;
    }

    private static Integer convert(String how, String data, String checked) {
        try {
            boolean on = checked != null ? "True".equals(checked) : number(data) != 0;
            if (how.equals("check")) return on ? 1 : 0;
            if (how.equals("check255")) return on ? 255 : 0;
            if (how.equals("orOff0")) return on ? (int) Math.round(number(data)) : 0;
            if (how.equals("orOff100")) return on ? (int) Math.round(number(data)) : 100;
            if (how.equals("orOff255")) return on ? (int) Math.round(number(data)) : 255;
            if (how.equals("sec")) return (int) Math.round(number(data) * 1000);
            if (how.equals("percent")) return (int) Math.round(number(data) / 5);
            return (int) Math.round(number(data));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The PC program writes decimals with a comma ("0,8"). */
    private static double number(String s) {
        return Double.parseDouble(s.trim().replace(',', '.'));
    }

    private static String unescape(String s) {
        return s.replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&apos;", "'").replace("&amp;", "&");
    }
}
