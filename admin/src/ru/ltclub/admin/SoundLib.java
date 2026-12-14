package ru.ltclub.admin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import ru.ltclub.common.Files;
import ru.ltclub.common.Link;

/**
 * Sounds of a gen 9 rifle: 61 slots of 8-bit unsigned mono PCM at 11025 Hz.
 *
 * - Packs: the 18 sound packs of the PC program (13 of them are in the official phone app), stored once
 *   per distinct sound in assets/sounds/<hash>.pcm with an index.
 * - Own sounds: files/custom/<id>.pcm with a name, made in the editor (any audio file, microphone, cut and joined).
 * - Sets: what goes into each of the 61 slots, and which slots are switched off. A switched-off slot is written
 *   as one page of silence, like the PC program does: much faster and leaves memory for the others.
 */
public class SoundLib {
    public static final int RATE = 11025;
    public static final int SLOTS = 61;
    /** Largest pack the official app writes into a gen 9 rifle: this much is known to fit. */
    public static final int KNOWN_FIT = 1640000;

    public static final String[] SLOT_NAMES = {
            "Новая игра",
            "Новая игра с задержкой старта",
            "Конец времени раунда",
            "Пресет «Штурмовик»",
            "Начало кровотечения",
            "Выстрел",
            "Выстрел с глушителем",
            "Оружие повреждено/перегрев ствола",
            "Нет патронов в магазине",
            "Пролетающая мимо пуля",
            "Выбор режима стрельбы",
            "Начало процесса перезарядки",
            "Окончание процесса перезарядки",
            "Последний магазин",
            "Шок",
            "Кровотечение",
            "Ранение",
            "Пресет «Снайпер»",
            "Медик",
            "Смерть",
            "Смерть, превращение в зомби",
            "Остановка кровотечения",
            "Восстановление здоровья",
            "Регенерация",
            "Пресет «Пулеметчик»",
            "Пополнение боезапаса",
            "Осечка",
            "Удвоение здоровья",
            "Пресет «Медик»",
            "Аномалия",
            "Радиация",
            "Деактивация «ИВУ»",
            "Захват «Контрольной точки»",
            "Сценарий «Терминатор»",
            "Сценарий «Последний герой»",
            "Сценарий «Зомби»",
            "Рык зомби",
            "Тест аккумулятора пройден",
            "Аккумулятор разряжен",
            "Отсчёт времени",
            "Ошибка",
            "Начало регенерации",
            "Увеличение мощности выстрела",
            "Уменьшение мощности",
            "Пауза",
            "Команда красных",
            "Команда синих",
            "Команда желтых",
            "Команда зеленых",
            "Выстрел из подствольного гранатомёта",
            "Перезарядка подствольного гранатомёта",
            "Убийство гранатой",
            "Пресет «Разведчик»",
            "Активация режима настройки",
            "Запись настроек",
            "Считывание статистики",
            "Удаление статистика",
            "Активация времени раунда",
            "10 минут до конца раунда",
            "5 минут до конца раунда",
            "1 минута до конца раунда"
    };

    public static class Pack {
        public int id;
        public String name;
        public String[] slots = new String[SLOTS];
    }

    /** One slot of a set: a pack sound ("p:<hash>") or an own sound ("c:<id>"), switched on or off. */
    public static class Slot {
        public String src;
        public String label = "";
        public boolean on = true;
    }

    public static class Set {
        public String id;
        public String name = "";
        public Slot[] slots = new Slot[SLOTS];
    }

    private final Context ctx;
    private final List<Pack> packs = new ArrayList<Pack>();
    private final Map<String, byte[]> cache = new HashMap<String, byte[]>();

    public SoundLib(Context ctx) {
        this.ctx = ctx;
        try {
            JSONObject o = new JSONObject(new String(Files.read(ctx.getAssets().open("sounds/index.json")), "UTF-8"));
            JSONArray a = o.getJSONArray("packs");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                Pack p = new Pack();
                p.id = x.getInt("id");
                p.name = x.getString("name");
                JSONArray sl = x.getJSONArray("slots");
                for (int k = 0; k < SLOTS && k < sl.length(); k++) p.slots[k] = sl.isNull(k) ? null : sl.getString(k);
                packs.add(p);
            }
        } catch (Exception e) {
            // no packs: own sounds still work
        }
    }

    public List<Pack> packs() {
        return packs;
    }

    public Pack pack(int id) {
        for (Pack p : packs) if (p.id == id) return p;
        return null;
    }

    // ------------------------------------------------------------ sound data

    /** PCM of a slot source, or null if it is gone (an own sound deleted). */
    public byte[] data(String src) {
        if (src == null) return null;
        byte[] b = cache.get(src);
        if (b != null) return b;
        try {
            if (src.startsWith("p:")) b = Files.read(ctx.getAssets().open("sounds/" + src.substring(2) + ".pcm"));
            else if (src.startsWith("c:")) b = Files.read(customFile(src.substring(2)));
        } catch (IOException e) {
            return null;
        }
        if (b != null) {
            if (cache.size() > 80) cache.clear();
            cache.put(src, b);
        }
        return b;
    }

    /** Data written for a slot: the sound padded with silence to whole pages, or one silent page if off. */
    public byte[] written(Slot s) {
        byte[] d = s.on ? data(s.src) : null;
        int n = d == null || d.length == 0 ? Link.SOUND_PAGE : ((d.length + Link.SOUND_PAGE - 1) / Link.SOUND_PAGE) * Link.SOUND_PAGE;
        byte[] out = new byte[n];
        java.util.Arrays.fill(out, (byte) 0x80);
        if (d != null) System.arraycopy(d, 0, out, 0, d.length);
        return out;
    }

    public int writtenSize(Set set) {
        int t = 0;
        for (Slot s : set.slots) t += written(s).length;
        return t;
    }

    /** Fingerprint of exactly what would be written: a write can only be continued with the same data. */
    public String fingerprint(Set set) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            for (Slot s : set.slots) {
                md.update(written(s));
                md.update((byte) 0x55);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------ own sounds

    private File customDir() {
        File d = new File(ctx.getFilesDir(), "custom");
        d.mkdirs();
        return d;
    }

    private File customFile(String id) {
        return new File(customDir(), id + ".pcm");
    }

    /** Save an own sound; returns its source string. */
    public String saveCustom(byte[] pcm, String name) throws IOException {
        String id = "s" + System.currentTimeMillis();
        Files.writeAtomic(customFile(id), pcm);
        Files.writeAtomic(new File(customDir(), id + ".txt"), name.getBytes("UTF-8"));
        return "c:" + id;
    }

    // ------------------------------------------------------------ sets

    private File setsDir() {
        File d = new File(ctx.getFilesDir(), "soundsets");
        d.mkdirs();
        return d;
    }

    /** A new set filled from a pack. */
    public Set fromPack(Pack p, String name) {
        Set s = new Set();
        s.id = "set" + System.currentTimeMillis();
        s.name = name;
        for (int i = 0; i < SLOTS; i++) {
            Slot sl = new Slot();
            sl.src = p.slots[i] != null ? "p:" + p.slots[i] : null;
            sl.label = p.name;
            sl.on = p.slots[i] != null;
            s.slots[i] = sl;
        }
        return s;
    }

    /** All saved sets, each read from its file (for lists; edit a set only through {@link #load}). */
    public List<Set> sets() {
        List<Set> l = new ArrayList<Set>();
        File[] fs = setsDir().listFiles();
        if (fs == null) return l;
        java.util.Arrays.sort(fs);
        for (File f : fs) {
            if (!f.getName().endsWith(".json")) continue;
            Set s = parse(f);
            if (s != null) l.add(s); // a damaged set is skipped, the others still load
        }
        return l;
    }

    /** The set as it is saved now, or null. */
    public Set load(String id) {
        File f = new File(setsDir(), id + ".json");
        return f.exists() ? parse(f) : null;
    }

    private Set parse(File f) {
        {
            try {
                JSONObject o = new JSONObject(Files.readText(f));
                Set s = new Set();
                s.id = o.getString("id");
                s.name = o.optString("name");
                JSONArray a = o.getJSONArray("slots");
                for (int i = 0; i < SLOTS; i++) {
                    Slot sl = new Slot();
                    if (i < a.length()) {
                        JSONObject x = a.getJSONObject(i);
                        sl.src = x.isNull("src") ? null : x.optString("src", null);
                        sl.label = x.optString("label");
                        sl.on = x.optBoolean("on", true);
                    }
                    s.slots[i] = sl;
                }
                return s;
            } catch (Exception e) {
                return null;
            }
        }
    }

    /** Own sounds saved on the phone, newest first: {source, name}. They stay even when no set uses them. */
    public List<String[]> customSounds() {
        List<String[]> l = new ArrayList<String[]>();
        File[] fs = customDir().listFiles();
        if (fs == null) return l;
        java.util.Arrays.sort(fs, java.util.Collections.reverseOrder());
        for (File f : fs) {
            String n = f.getName();
            if (!n.endsWith(".pcm")) continue;
            String id = n.substring(0, n.length() - 4);
            String name = "звук";
            try { name = Files.readText(new File(customDir(), id + ".txt")).trim(); } catch (Exception ignored) { }
            l.add(new String[]{"c:" + id, name});
        }
        return l;
    }

    public void saveSet(Set s) throws IOException {
        try {
            JSONObject o = new JSONObject();
            o.put("id", s.id);
            o.put("name", s.name);
            JSONArray a = new JSONArray();
            for (Slot sl : s.slots) {
                JSONObject x = new JSONObject();
                x.put("src", sl.src == null ? JSONObject.NULL : sl.src);
                x.put("label", sl.label);
                x.put("on", sl.on);
                a.put(x);
            }
            o.put("slots", a);
            Files.writeAtomic(new File(setsDir(), s.id + ".json"), o.toString(1).getBytes("UTF-8"));
        } catch (org.json.JSONException e) {
            throw new IOException(e.toString());
        }
    }

    public void deleteSet(String id) {
        new File(setsDir(), id + ".json").delete();
    }

    public static String seconds(int bytes) {
        return String.format(java.util.Locale.US, "%.1f с", bytes / (double) RATE);
    }

    public static String size(int bytes) {
        return bytes >= 1024 * 1024 ? String.format(java.util.Locale.US, "%.2f МБ", bytes / 1048576.0)
                : String.format(java.util.Locale.US, "%d КБ", Math.round(bytes / 1024.0));
    }
}
