package ru.ltclub.admin;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ru.ltclub.common.BuiltinPresets;
import ru.ltclub.common.Files;
import ru.ltclub.common.Proto;

/**
 * Presets grouped in kits. A kit is the set of presets for one weapon model (MP-7, AK-12…): the same names
 * in every kit, the characteristics each model needs. A kit is written into the rifle's memory of
 * characters, a single preset can also be written as the rifle's current settings.
 *
 * A preset holds only the parameters the admin marked in it; everything else stays as the rifle has it. All
 * presets are alike: a "standard" one is simply a preset with many parameters marked. Presets with the same name in different kits are "the same
 * preset", which is how an edit can be applied to every kit at once.
 *
 * Stored in files/kits.json with atomic writes. Kits go to another phone as a file of the same form (exportFile,
 * parseFile, addFromFile).
 */
public class Kits {

    public static class Preset {
        public String id = newId();
        public String name = "";
        public String note = "";
        /** Only the parameters the preset changes, in Proto.PRESET_PARAMS order. */
        public final Map<String, Integer> values = new LinkedHashMap<String, Integer>();

        public boolean uses(Proto.Param p) {
            return values.containsKey(p.key);
        }

        /** Value, or the parameter's default when the preset does not change it. */
        public int get(Proto.Param p) {
            Integer v = values.get(p.key);
            return v == null ? p.def : v;
        }

        /** How many rifle settings it changes (the two character-only entries are not counted). */
        public int changes() {
            int n = 0;
            for (Proto.Param p : Proto.PARAMS) if (uses(p)) n++;
            return n;
        }

        public Preset copy() {
            Preset c = new Preset();
            c.name = name;
            c.note = note;
            c.values.putAll(values);
            return c;
        }

        public void set(Proto.Param p, Integer v) {
            Map<String, Integer> tmp = new LinkedHashMap<String, Integer>(values);
            if (v == null) tmp.remove(p.key); else tmp.put(p.key, v);
            values.clear();
            for (Proto.Param q : Proto.PRESET_PARAMS) if (tmp.containsKey(q.key)) values.put(q.key, tmp.get(q.key));
        }

        /** Name as the rifle shows it: 16 characters. */
        public String shownName() {
            return name.length() > Proto.CHAR_NAME ? name.substring(0, Proto.CHAR_NAME) : name;
        }
    }

    public static class Kit {
        public String id = newId();
        public String name = "";
        public final List<Preset> presets = new ArrayList<Preset>();

        public Preset find(String presetName) {
            String n = norm(presetName);
            for (Preset p : presets) if (norm(p.name).equals(n)) return p;
            return null;
        }

        public int indexOf(String presetId) {
            for (int i = 0; i < presets.size(); i++) if (presets.get(i).id.equals(presetId)) return i;
            return -1;
        }
    }

    /** Characters of the PC program — the first kit is made of them, and they are offered when adding. */
    public interface Library {
        List<Preset> pcCharacters();
    }

    private static int seq;

    static synchronized String newId() {
        return Long.toString(System.currentTimeMillis(), 36) + "-" + (seq++);
    }

    public static String norm(String s) {
        return s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private final File dir;
    private final Library library;
    public final List<Kit> kits = new ArrayList<Kit>();
    private String currentId;

    public Kits(File dir, Library library) {
        this.dir = dir;
        this.library = library;
        load();
    }

    private File file() {
        return new File(dir, "kits.json");
    }

    public Kit current() {
        for (Kit k : kits) if (k.id.equals(currentId)) return k;
        return kits.get(0);
    }

    public void select(Kit k) throws IOException {
        currentId = k.id;
        save();
    }

    public List<Kit> others(Kit k) {
        List<Kit> l = new ArrayList<Kit>();
        for (Kit o : kits) if (o != k) l.add(o);
        return l;
    }

    // ------------------------------------------------------------------ library

    /** The 27 presets of the PC program as full presets, by group. */
    public static List<Preset> pcPresets() {
        List<Preset> out = new ArrayList<Preset>();
        for (int i = 0; i < BuiltinPresets.VALUES.length; i++) {
            Preset p = new Preset();
            p.name = BuiltinPresets.GROUPS_NAMES_NOTES[i][1];
            p.note = BuiltinPresets.GROUPS_NAMES_NOTES[i][0] + (BuiltinPresets.GROUPS_NAMES_NOTES[i][2].length() > 0
                    ? " · " + BuiltinPresets.GROUPS_NAMES_NOTES[i][2] : "");
            for (Proto.Param q : Proto.PARAMS) if (!q.perRifle) p.set(q, q.def);
            for (String kv : BuiltinPresets.VALUES[i].split(";")) {
                String[] a = kv.split("=");
                Proto.Param q = Proto.paramByKey(a[0]);
                if (q != null) p.set(q, Integer.parseInt(a[1]));
            }
            out.add(p);
        }
        return out;
    }

    public List<Preset> pcCharacters() {
        return library.pcCharacters();
    }

    // ------------------------------------------------------------------ edits

    /**
     * Saves an edited preset. In its own kit the preset becomes exactly what was edited. With allKits the
     * same change goes to the preset of the same name in every other kit: only what was changed here — a
     * changed value, a parameter added or taken out, the name, the note — so each kit keeps its own values
     * for the rest. Kits that do not have the preset get a copy of it. Returns a line for the admin.
     */
    public String saveEdited(Kit kit, Preset original, Preset edited, boolean allKits) throws IOException {
        if (original == null) {
            if (kit.presets.size() >= Proto.CHAR_MAX) throw new IOException("В комплекте уже " + Proto.CHAR_MAX + " пресетов — больше автомат не хранит");
            kit.presets.add(edited);
        } else {
            int i = kit.indexOf(original.id);
            if (i < 0) kit.presets.add(edited); else kit.presets.set(i, edited);
        }
        int changed = 0, added = 0, full = 0;
        if (allKits) {
            for (Kit k : others(kit)) {
                Preset t = k.find(original != null ? original.name : edited.name);
                if (t == null) {
                    if (k.presets.size() >= Proto.CHAR_MAX) { full++; continue; }
                    k.presets.add(edited.copy());
                    added++;
                } else if (original == null) {
                    replace(t, edited);
                    changed++;
                } else {
                    applyChange(original, edited, t);
                    changed++;
                }
            }
        }
        save();
        if (!allKits) return "Сохранено в комплекте «" + kit.name + "»";
        StringBuilder sb = new StringBuilder("Сохранено: «" + kit.name + "»");
        if (changed > 0) sb.append(", изменено ещё в ").append(changed).append(" ").append(kitsWord(changed));
        if (added > 0) sb.append(", добавлено в ").append(added).append(" ").append(kitsWord(added));
        if (full > 0) sb.append("; ").append(full).append(" ").append(kitsWord(full)).append(" заполнены — не добавлено");
        return sb.toString();
    }

    private static void replace(Preset t, Preset src) {
        t.name = src.name;
        t.note = src.note;
        t.values.clear();
        t.values.putAll(src.values);
    }

    /** Applies to target only what differs between before and after. */
    static void applyChange(Preset before, Preset after, Preset target) {
        if (!after.name.equals(before.name)) target.name = after.name;
        if (!after.note.equals(before.note)) target.note = after.note;
        for (Proto.Param p : Proto.PRESET_PARAMS) {
            boolean was = before.uses(p), is = after.uses(p);
            if (was && !is) target.set(p, null);
            else if (is && (!was || before.get(p) != after.get(p))) target.set(p, after.get(p));
        }
    }

    public String delete(Kit kit, Preset p, boolean allKits) throws IOException {
        kit.presets.remove(p);
        int n = 0;
        if (allKits) {
            for (Kit k : others(kit)) {
                Preset t = k.find(p.name);
                if (t != null) { k.presets.remove(t); n++; }
            }
        }
        save();
        return "Удалён «" + p.name + "»" + (n > 0 ? " — здесь и ещё в " + n + " " + kitsWord(n) : "");
    }

    /** Copies a preset into other kits: replaces the preset of the same name or adds it at the end. */
    public String copyTo(Preset p, List<Kit> targets) throws IOException {
        int replaced = 0, added = 0, full = 0;
        for (Kit k : targets) {
            Preset t = k.find(p.name);
            if (t != null && t != p) { replace(t, p); replaced++; }
            else if (t == null) {
                if (k.presets.size() >= Proto.CHAR_MAX) { full++; continue; }
                k.presets.add(p.copy());
                added++;
            }
        }
        save();
        StringBuilder sb = new StringBuilder("«" + p.name + "»:");
        if (added > 0) sb.append(" добавлен в ").append(added).append(" ").append(kitsWord(added));
        if (replaced > 0) sb.append(added > 0 ? "," : "").append(" заменён в ").append(replaced).append(" ").append(kitsWord(replaced));
        if (full > 0) sb.append("; ").append(full).append(" ").append(kitsWord(full)).append(" заполнены");
        if (added + replaced + full == 0) sb.append(" нечего копировать");
        return sb.toString();
    }

    /** Puts presets into one kit (an import): the preset of the same name is replaced, the rest are added. */
    public String copyTo(List<Preset> ps, Kit k) throws IOException {
        int replaced = 0, added = 0, full = 0;
        for (Preset p : ps) {
            Preset t = k.find(p.name);
            if (t != null) { replace(t, p); replaced++; }
            else if (k.presets.size() >= Proto.CHAR_MAX) full++;
            else { k.presets.add(p); added++; }
        }
        save();
        return "Добавлено: " + added + (replaced > 0 ? ", заменено: " + replaced : "") + (full > 0 ? ", не поместилось: " + full : "");
    }

    /** A new order of the kit's presets: the same presets, rearranged (the order window works on a copy). */
    public void reorder(Kit kit, List<Preset> order) throws IOException {
        if (order.size() != kit.presets.size() || !order.containsAll(kit.presets))
            throw new IOException("Комплект изменился, пока был открыт порядок — откройте его заново");
        kit.presets.clear();
        kit.presets.addAll(order);
        save();
    }

    /** Puts the preset at index `from` to index `to`; the ones between shift by one. */
    public static void moveTo(List<Preset> order, int from, int to) {
        to = Math.max(0, Math.min(order.size() - 1, to));
        if (from < 0 || from >= order.size() || from == to) return;
        order.add(to, order.remove(from));
    }

    /** Same order of the presets in every kit, so a character has the same number on every rifle. */
    public void orderLike(final Kit model) throws IOException {
        final Map<String, Integer> pos = new HashMap<String, Integer>();
        for (int i = 0; i < model.presets.size(); i++) pos.put(norm(model.presets.get(i).name), i);
        for (Kit k : others(model)) {
            final List<Preset> orig = new ArrayList<Preset>(k.presets);
            Collections.sort(k.presets, new Comparator<Preset>() {
                public int compare(Preset a, Preset b) {
                    Integer pa = pos.get(norm(a.name)), pb = pos.get(norm(b.name));
                    int ka = pa != null ? pa : 1000 + orig.indexOf(a), kb = pb != null ? pb : 1000 + orig.indexOf(b);
                    return ka - kb;
                }
            });
        }
        save();
    }

    public Kit newKit(String name, Kit copyOf) throws IOException {
        Kit k = new Kit();
        k.name = name;
        if (copyOf != null) for (Preset p : copyOf.presets) k.presets.add(p.copy());
        kits.add(k);
        currentId = k.id;
        save();
        return k;
    }

    public void rename(Kit k, String name) throws IOException {
        k.name = name;
        save();
    }

    public void deleteKit(Kit k) throws IOException {
        if (kits.size() <= 1) throw new IOException("Последний комплект не удаляется");
        kits.remove(k);
        if (k.id.equals(currentId)) currentId = kits.get(0).id;
        save();
    }

    public void add(Kit k, List<Preset> ps) throws IOException {
        for (Preset p : ps) {
            if (k.presets.size() >= Proto.CHAR_MAX) throw new IOException("В комплекте уже " + Proto.CHAR_MAX + " пресетов");
            k.presets.add(p);
        }
        save();
    }

    public void save() throws IOException {
        try {
            JSONObject root = new JSONObject();
            root.put("format", "ltclub-kits");
            root.put("version", 1);
            root.put("current", currentId);
            JSONArray ka = new JSONArray();
            for (Kit k : kits) ka.put(kitJson(k));
            root.put("kits", ka);
            Files.writeAtomic(file(), root.toString(1).getBytes("UTF-8"));
        } catch (JSONException e) {
            throw new IOException(e.toString());
        }
    }

    private void load() {
        File f = file();
        if (f.exists()) {
            try {
                JSONObject root = new JSONObject(Files.readText(f));
                currentId = root.optString("current");
                JSONArray ka = root.getJSONArray("kits");
                for (int i = 0; i < ka.length(); i++) kits.add(readKit(ka.getJSONObject(i)));
            } catch (Exception e) {
                // damaged file: keep it for recovery and start again from the PC characters
                f.renameTo(new File(f.getPath() + ".damaged"));
                kits.clear();
            }
        }
        if (kits.isEmpty()) firstKit();
    }

    private static JSONObject kitJson(Kit k) throws JSONException {
        JSONObject ko = new JSONObject();
        ko.put("id", k.id);
        ko.put("name", k.name);
        JSONArray pa = new JSONArray();
        for (Preset p : k.presets) {
            JSONObject po = new JSONObject();
            po.put("id", p.id);
            po.put("name", p.name);
            po.put("note", p.note);
            JSONObject v = new JSONObject();
            for (Map.Entry<String, Integer> e : p.values.entrySet()) v.put(e.getKey(), e.getValue());
            po.put("values", v);
            pa.put(po);
        }
        ko.put("presets", pa);
        return ko;
    }

    private static Kit readKit(JSONObject ko) throws JSONException {
        Kit k = new Kit();
        k.id = ko.optString("id", newId());
        k.name = ko.optString("name");
        JSONArray pa = ko.getJSONArray("presets");
        for (int j = 0; j < pa.length(); j++) k.presets.add(readPreset(pa.getJSONObject(j)));
        return k;
    }

    private static Preset readPreset(JSONObject o) throws JSONException {
        Preset p = new Preset();
        p.id = o.optString("id", newId());
        p.name = o.optString("name");
        p.note = o.optString("note");
        JSONObject v = o.getJSONObject("values");
        Iterator<String> it = v.keys();
        while (it.hasNext()) {
            String key = it.next();
            Proto.Param q = Proto.paramByKey(key);
            if (q != null) p.set(q, v.getInt(key));
        }
        return p;
    }

    /** First start: a kit of the PC program's characters plus the admin's presets of version 0.1. */
    private void firstKit() {
        Kit k = new Kit();
        k.name = "Основной";
        k.presets.addAll(library.pcCharacters());
        File old = new File(dir, "presets.json");
        if (old.exists()) {
            try {
                JSONArray a = new JSONArray(Files.readText(old));
                for (int i = 0; i < a.length() && k.presets.size() < Proto.CHAR_MAX; i++) k.presets.add(readPreset(a.getJSONObject(i)));
                old.renameTo(new File(dir, "presets.json.old"));
            } catch (Exception ignored) {
                // nothing to take over
            }
        }
        kits.add(k);
        currentId = k.id;
        try { save(); } catch (IOException ignored) { }
    }

    // ------------------------------------------------------------------ files for another phone

    /** Kits as a file for another phone: the form of kits.json, without the choice of the current kit. */
    public static byte[] exportFile(List<Kit> ks) throws IOException {
        try {
            JSONObject root = new JSONObject();
            root.put("format", "ltclub-kits");
            root.put("version", 1);
            root.put("exported", System.currentTimeMillis());
            JSONArray ka = new JSONArray();
            for (Kit k : ks) ka.put(kitJson(k));
            root.put("kits", ka);
            return root.toString(1).getBytes("UTF-8");
        } catch (JSONException e) {
            throw new IOException(e.toString());
        }
    }

    /**
     * Kits of a file made by exportFile on another phone (its kits.json too), with ids of their own, so they never
     * mix with the kits here. Parameters this version does not know are skipped, as in kits.json.
     */
    public static List<Kit> parseFile(String text) throws IOException {
        List<Kit> out = new ArrayList<Kit>();
        try {
            JSONObject root = new JSONObject(text);
            if (!"ltclub-kits".equals(root.optString("format"))) throw new IOException("Это не файл комплектов пресетов «Лазертаг Админ»");
            JSONArray ka = root.getJSONArray("kits");
            for (int i = 0; i < ka.length(); i++) {
                Kit k = readKit(ka.getJSONObject(i));
                k.id = newId();
                for (Preset p : k.presets) p.id = newId();
                if (k.name.trim().length() == 0) k.name = "Комплект " + (i + 1);
                if (k.presets.size() > Proto.CHAR_MAX) throw new IOException("В комплекте «" + k.name + "» больше " + Proto.CHAR_MAX + " пресетов");
                out.add(k);
            }
        } catch (JSONException e) {
            throw new IOException("Это не файл комплектов пресетов: " + e.getMessage());
        }
        if (out.isEmpty()) throw new IOException("В файле нет комплектов");
        return out;
    }

    /** The kit here with this name (the same rule as for presets: case and spaces aside), or null. */
    public Kit byName(String name) {
        for (Kit k : kits) if (norm(k.name).equals(norm(name))) return k;
        return null;
    }

    /**
     * Kits of a file. One whose name is already here replaces that kit's presets (replace: the kit keeps its place
     * and stays chosen if it was), or comes as a copy "name (2)"; the others are added. Kits not in the file stay.
     */
    public String addFromFile(List<Kit> in, boolean replace) throws IOException {
        int added = 0, replaced = 0;
        for (Kit k : in) {
            Kit here = byName(k.name);
            if (here != null && replace) {
                here.presets.clear();
                here.presets.addAll(k.presets);
                replaced++;
                continue;
            }
            if (here != null) {
                String base = k.name;
                for (int n = 2; byName(k.name) != null; n++) k.name = base + " (" + n + ")";
            }
            kits.add(k);
            added++;
        }
        save();
        return (added > 0 ? "Добавлено комплектов: " + added : "") + (added > 0 && replaced > 0 ? ", " : "")
                + (replaced > 0 ? "заменено: " + replaced : "");
    }

    static String kitsWord(int n) {
        int a = n % 100, b = n % 10;
        if (a >= 11 && a <= 14) return "комплектах";
        return b == 1 ? "комплекте" : "комплектах";
    }

    // ------------------------------------------------------------------ writing into a rifle

    /** One preset as (parameter, value) pairs in the rifle's terms: "keep" first, the sound last, as the official apps. */
    public static List<int[]> pairs(Preset p, ru.ltclub.common.Link l) {
        List<int[]> out = new ArrayList<int[]>();
        if (p.uses(Proto.P_CHAR_KEEP)) out.add(new int[]{Proto.CHAR_KEEP, p.get(Proto.P_CHAR_KEEP)});
        for (Proto.Param q : Proto.PARAMS) {
            if (!p.uses(q) || q == Proto.P_ID) continue;
            Integer v = l == null ? (Integer) q.toRifle(p.get(q)) : l.rifleValue(q, p.get(q));
            if (v != null) out.add(new int[]{q.number, v});
        }
        if (p.uses(Proto.P_CHAR_SOUND)) out.add(new int[]{Proto.CHAR_SOUND, p.get(Proto.P_CHAR_SOUND)});
        return out;
    }
}
