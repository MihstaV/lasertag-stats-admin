package ru.ltclub.admin;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import ru.ltclub.common.Link;
import ru.ltclub.common.Place;
import ru.ltclub.common.RifleActivity;
import ru.ltclub.common.Ui;
import ru.ltclub.common.Widgets;

/**
 * Sounds page: a set of 61 sounds (start from any of the 18 packs, replace single sounds with own ones, switch
 * unused ones off), an editor (any audio file or the microphone; cut, join, louder) and writing to many rifles.
 *
 * Writing goes page by page with an ACK for each page. Progress is saved per rifle: if the connection drops,
 * the next attempt continues from the last confirmed page of the same set instead of starting over.
 */
class SoundsPage {
    static final int REQ_FILE = 50, REQ_MIC = 51;

    interface Chosen {
        void run(byte[] pcm, String name);
    }

    private final AdminActivity a;
    private final SoundLib lib;
    private SoundLib.Set set;
    private Chosen pendingFile;
    private Runnable pendingMic;

    SoundsPage(AdminActivity a) {
        this.a = a;
        this.lib = new SoundLib(a);
        AudioConv.onChange = new Runnable() {
            public void run() { paintPlayButtons(); }
        };
    }

    // ================================================================ play buttons

    /** Every visible ▶ button with the key of what it plays; they turn into ■ while their sound plays. */
    private final java.util.WeakHashMap<Widgets.Icon, String> playIcons = new java.util.WeakHashMap<Widgets.Icon, String>();

    private void paintPlayButtons() {
        for (java.util.Map.Entry<Widgets.Icon, String> e : playIcons.entrySet()) {
            e.getKey().setKind(AudioConv.isPlaying(e.getValue()) ? Widgets.I_STOP : Widgets.I_PLAY);
        }
    }

    /** ▶/■ for one sound in a table cell; src is read at the moment of the tap. */
    View playCell(float w, final String key, final String src) {
        final Widgets.Icon ic = new Widgets.Icon(a, AudioConv.isPlaying(key) ? Widgets.I_STOP : Widgets.I_PLAY,
                src != null ? Widgets.GREEN : Ui.MUTED);
        playIcons.put(ic, key);
        View f = a.inCell(ic, w, 20);
        f.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                byte[] d = lib.data(src);
                if (d == null) { a.toast("Здесь нет звука"); return; }
                AudioConv.toggle(key, d);
            }
        });
        return f;
    }

    /** One choice in a sound list: a label, a note (duration) and the sound itself (null — nothing to play). */
    static class Item {
        final String label, src;
        String sub = "";
        final int value;

        Item(String label, String src, int value) { this.label = label; this.src = src; this.value = value; }
    }

    interface ItemChosen {
        void run(Item it);
    }

    /** A list of sounds: ▶ listens without choosing, a tap on the row chooses. */
    void pickSound(String title, final List<Item> items, int selected, final ItemChosen then) {
        for (Item it : items) {
            if (it.sub.length() > 0 || it.src == null) continue;
            byte[] d = lib.data(it.src);
            if (d != null) it.sub = SoundLib.seconds(d.length);
        }
        final ListView lv = new ListView(a);
        lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
        lv.setDividerHeight(1);
        final AlertDialog[] dlg = new AlertDialog[1];
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return items.size(); }
            public Object getItem(int i) { return items.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View c, ViewGroup parent) {
                Item it = items.get(i);
                LinearLayout row = Ui.hbox(a);
                row.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 4));
                row.addView(playCell(44, "pick:" + it.src + ":" + i, it.src));
                TextView l = Widgets.label(a, it.label, 15, it.src != null || it.value == 0 ? Ui.FG : Ui.MUTED);
                l.setSingleLine(true);
                l.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(l, Ui.weight(1));
                row.addView(Widgets.label(a, it.src == null && it.value != 0 ? "нет звука" : it.sub, 13, Ui.MUTED));
                return row;
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> av, View view, int pos, long id) {
                AudioConv.stop();
                if (dlg[0] != null) dlg[0].dismiss();
                then.run(items.get(pos));
            }
        });
        dlg[0] = new AlertDialog.Builder(a).setTitle(title).setView(lv).setNegativeButton("Отмена", null).create();
        dlg[0].setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { AudioConv.stop(); }
        });
        dlg[0].show();
        if (selected > 0) lv.setSelection(Math.max(0, selected - 2));
    }

    /**
     * Sound of a character: a sound number of the open set (what the rifle will have after writing it),
     * listened to before choosing. value 0 — no sound.
     */
    void pickSlot(final ItemChosen then) {
        SoundLib.Set st = current();
        List<Item> items = new ArrayList<Item>();
        items.add(new Item("Без звука", null, 0));
        for (int i = 0; i < SoundLib.SLOTS; i++) {
            String src = st != null && st.slots[i].on ? st.slots[i].src : null;
            items.add(new Item((i + 1) + ". " + SoundLib.SLOT_NAMES[i], src, i + 1));
        }
        pickSound("Звук при выборе" + (st != null ? " · набор «" + st.name + "»" : ""), items, 0, then);
    }

    private SharedPreferences prefs() {
        return a.getSharedPreferences("sounds", 0);
    }

    /** The set being edited: the last one used, or a new one from pack 1 like the official app. */
    private SoundLib.Set current() {
        if (set != null) return set;
        List<SoundLib.Set> all = lib.sets();
        String id = prefs().getString("current", null);
        for (SoundLib.Set s : all) if (s.id.equals(id)) set = s;
        if (set == null && !all.isEmpty()) set = all.get(0);
        if (set == null && !lib.packs().isEmpty()) {
            SoundLib.Pack p = lib.packs().get(0);
            set = lib.fromPack(p, p.name);
            save();
        }
        return set;
    }

    private void save() {
        if (set == null) return;
        try {
            lib.saveSet(set);
            prefs().edit().putString("current", set.id).apply();
        } catch (IOException e) {
            a.toast("Не сохранилось: " + e.getMessage());
        }
    }

    // ================================================================ page

    private Runnable refreshInfo;
    private boolean bySize;
    /** Both lists stay where they were when the page is rebuilt; the sounds start from the top for another set or order. */
    private final Place setsPlace = new Place(), soundsPlace = new Place();

    /**
     * Left: the admin's own sets (open, rename, copy, delete, new from a pack). Right: the 61 sounds of the
     * open set with their duration and size in the rifle; sounds that take much more memory than the others
     * are shown in orange, the size column sorts the list.
     */
    void build() {
        TextView write = Widgets.green(a, "Записать", new View.OnClickListener() {
            public void onClick(View v) { write(); }
        });
        View more = a.iconCell(Widgets.I_DOTS, 36, new View.OnClickListener() {
            public void onClick(View v) { soundsMenu(); }
        });
        LinearLayout v = a.page("Звуки", null, write, more);
        if (current() == null) {
            v.addView(Widgets.label(a, "Наборы звуков не найдены в приложении.", 14, Ui.ERR));
            return;
        }
        LinearLayout body = Ui.hbox(a);
        body.setGravity(Gravity.TOP);
        v.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        body.addView(setsPanel(), new LinearLayout.LayoutParams(Ui.dp(a, 176), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout right = Ui.vbox(a);
        right.setPadding(Ui.dp(a, 10), 0, 0, 0);
        body.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        final TextView info = Widgets.label(a, "", 12, Ui.FG2);
        info.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 4));
        right.addView(info);

        final float[] w = {28, -3f, -2.3f, -0.8f, -0.9f, 34, 34, 62};
        LinearLayout head = Ui.hbox(a);
        head.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 4));
        String[] hs = {"№", "Звук", "Откуда", "Длит.", bySize ? "Размер ▼" : "Размер", "", "", "Писать"};
        for (int k = 0; k < hs.length; k++) {
            View h = a.headerCell(hs[k], w[k]);
            if (k == 4) {
                h.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View x) { bySize = !bySize; a.show(AdminActivity.S_SOUNDS); }
                });
            }
            head.addView(h);
        }
        right.addView(head, Ui.matchWrap());

        final int[] order = new int[SoundLib.SLOTS];
        final ListView lv = new ListView(a);
        lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
        lv.setDividerHeight(1);
        final Sizes sizes = new Sizes();
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return SoundLib.SLOTS; }
            public Object getItem(int i) { return set.slots[order[i]]; }
            public long getItemId(int i) { return order[i]; }
            public View getView(int i, View c, ViewGroup p) { return row(order[i], w, sizes); }
        };
        lv.setAdapter(ad);
        soundsPlace.keep(lv, set.id + (bySize ? "|size" : ""));
        right.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        a.riflesChanged = null;
        refreshInfo = new Runnable() {
            public void run() {
                sizes.measure();
                Integer[] idx = new Integer[SoundLib.SLOTS];
                for (int i = 0; i < idx.length; i++) idx[i] = i;
                if (bySize) {
                    java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() {
                        public int compare(Integer x, Integer y) { return sizes.bytes[y] - sizes.bytes[x]; }
                    });
                }
                for (int i = 0; i < idx.length; i++) order[i] = idx[i];
                int off = 0, own = 0;
                for (SoundLib.Slot s : set.slots) {
                    if (!s.on) off++;
                    if (s.src != null && s.src.startsWith("c:")) own++;
                }
                StringBuilder sb = new StringBuilder();
                sb.append("«").append(set.name).append("» · в автомате ").append(SoundLib.size(sizes.total))
                        .append(" · своих ").append(own).append(" · выключено ").append(off).append(" · запись ≈ ").append(estimate(sizes.total));
                if (sizes.big > 0) {
                    sb.append("\nКрупных звуков: ").append(sizes.big).append(", самый большой — №").append(sizes.largest + 1).append(" «")
                            .append(SoundLib.SLOT_NAMES[sizes.largest]).append("», ").append(SoundLib.size(sizes.bytes[sizes.largest]))
                            .append(" (").append(Math.round(100.0 * sizes.bytes[sizes.largest] / Math.max(1, sizes.total))).append("% набора)");
                }
                boolean over = sizes.total > SoundLib.KNOWN_FIT;
                if (over) sb.append("\n⚠ Больше самого большого фирменного набора (").append(SoundLib.size(SoundLib.KNOWN_FIT))
                        .append(") — может не поместиться в автомат. Уменьшите крупные звуки или выключите ненужные.");
                info.setText(sb.toString());
                info.setTextColor(over ? Widgets.ORANGE : Ui.FG2);
                ad.notifyDataSetChanged();
            }
        };
        refreshInfo.run();
    }

    /**
     * Size of every sound as written into the rifle (whole pages; a switched-off sound is one page). "Big":
     * more than four times the median sound and over 48 KB, or over 8% of the largest known pack.
     */
    private class Sizes {
        final int[] bytes = new int[SoundLib.SLOTS];
        final boolean[] large = new boolean[SoundLib.SLOTS];
        int total, big, largest;

        void measure() {
            total = 0;
            big = 0;
            largest = 0;
            List<Integer> real = new ArrayList<Integer>();
            for (int i = 0; i < SoundLib.SLOTS; i++) {
                bytes[i] = lib.written(set.slots[i]).length;
                total += bytes[i];
                if (bytes[i] > bytes[largest]) largest = i;
                if (set.slots[i].on && bytes[i] > Link.SOUND_PAGE) real.add(bytes[i]);
            }
            java.util.Collections.sort(real);
            int median = real.isEmpty() ? 0 : real.get(real.size() / 2);
            for (int i = 0; i < SoundLib.SLOTS; i++) {
                large[i] = set.slots[i].on && ((bytes[i] > 4 * median && bytes[i] > 48 * 1024) || bytes[i] > SoundLib.KNOWN_FIT * 0.08);
                if (large[i]) big++;
            }
        }
    }

    private void refresh() {
        save();
        if (refreshInfo != null) refreshInfo.run();
    }

    /** Rough time of writing one rifle; refined from real writes. */
    private String estimate(int bytes) {
        float msPerPage = prefs().getFloat("msPerPage", 40f);
        int min = Math.round(bytes / (float) Link.SOUND_PAGE * msPerPage / 60000f);
        return min < 1 ? "меньше минуты" : min + " мин на автомат";
    }

    private View row(final int i, float[] w, Sizes sizes) {
        final SoundLib.Slot s = set.slots[i];
        LinearLayout row = Ui.hbox(a);
        row.setBackgroundColor(Widgets.ROW);
        row.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
        int fc = s.on ? Ui.FG : Ui.MUTED;
        row.addView(a.cell(String.valueOf(i + 1), w[0], Ui.FG2));
        TextView name = a.cell(SoundLib.SLOT_NAMES[i], w[1], fc);
        name.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.addView(name);
        boolean own = s.src != null && s.src.startsWith("c:");
        TextView src = a.cell(s.src == null ? "нет звука" : s.label, w[2], own ? Widgets.ORANGE : Ui.FG2);
        src.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.addView(src);
        byte[] d = lib.data(s.src);
        row.addView(a.cell(d == null ? "—" : SoundLib.seconds(d.length), w[3], fc));
        row.addView(a.cell(s.on ? SoundLib.size(sizes.bytes[i]) : "выкл.", w[4], sizes.large[i] ? Widgets.ORANGE : s.on ? Ui.FG2 : Ui.MUTED));
        row.addView(playCell(w[5], "slot:" + i, s.src));
        row.addView(a.iconCell(Widgets.I_PENCIL, w[6], new View.OnClickListener() {
            public void onClick(View x) { editSlot(i); }
        }));
        final Widgets.Toggle t = new Widgets.Toggle(a);
        t.setOn(s.on);
        t.onChange = new Runnable() {
            public void run() {
                s.on = t.isOn();
                refresh();
            }
        };
        row.addView(a.inCell(t, w[7], 26));
        return row;
    }

    // ================================================================ sets

    /** The admin's sets: tap — open, long tap — rename, copy, delete. New sets start from a LaserWar pack. */
    private View setsPanel() {
        LinearLayout p = Ui.vbox(a);
        p.setBackgroundColor(0xFF2A3034);
        p.setPadding(Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
        p.addView(Widgets.caps(a, "Мои наборы", 12, Widgets.ORANGE));
        final List<SoundLib.Set> all = lib.sets();
        ListView lv = new ListView(a);
        lv.setDivider(new ColorDrawable(0x00000000));
        lv.setDividerHeight(Ui.dp(a, 3));
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return all.size(); }
            public Object getItem(int i) { return all.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View c, ViewGroup parent) {
                SoundLib.Set st = all.get(i);
                boolean cur = st.id.equals(set.id);
                LinearLayout r = Ui.vbox(a);
                r.setPadding(Ui.dp(a, 8), Ui.dp(a, 5), Ui.dp(a, 6), Ui.dp(a, 5));
                r.setBackgroundColor(cur ? Widgets.ORANGE_DARK : Widgets.ROW);
                Widgets.Fit n = Widgets.fit(a, st.name, 13, Ui.FG, false);
                n.setGravity(Gravity.START);
                r.addView(n, Ui.matchWrap());
                int own = 0;
                for (SoundLib.Slot sl : st.slots) if (sl.src != null && sl.src.startsWith("c:")) own++;
                int size = lib.writtenSize(st);
                Widgets.Fit sub = Widgets.fit(a, SoundLib.size(size) + (own > 0 ? " · своих " + own : ""), 11,
                        size > SoundLib.KNOWN_FIT ? 0xFFFFC2B0 : cur ? Ui.FG : Ui.MUTED, false);
                sub.setGravity(Gravity.START);
                r.addView(sub, Ui.matchWrap());
                return r;
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> av, View view, int pos, long id) {
                open(all.get(pos).id);
            }
        });
        lv.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> av, View view, int pos, long id) {
                setMenu(all.get(pos).id, all.get(pos).name);
                return true;
            }
        });
        setsPlace.keep(lv, "sets");
        p.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView add = Widgets.button(a, "＋ Из фирменного", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { newFromPack(); }
        });
        Ui.size(add, 12);
        p.addView(add, Ui.matchWrap());
        TextView hint = Widgets.label(a, "Долгое нажатие — переименовать, копировать, удалить", 10, Ui.MUTED);
        hint.setPadding(0, Ui.dp(a, 4), 0, 0);
        p.addView(hint);
        return p;
    }

    /**
     * The open set lives in memory and is saved after every change; the list on the left is only a picture
     * of the saved files. So every action on a set takes it by id: the open one as it is in memory, any
     * other one as it is saved now — never an old copy from the list, which would overwrite newer changes.
     */
    private SoundLib.Set fresh(String id) {
        if (set != null && set.id.equals(id)) return set;
        return lib.load(id);
    }

    private void open(String id) {
        save();
        SoundLib.Set s = fresh(id);
        if (s == null) { a.toast("Набор не найден"); return; }
        set = s;
        save();
        a.show(AdminActivity.S_SOUNDS);
    }

    private void setMenu(final String id, String name) {
        final String[] items = {"Открыть", "Переименовать", "Копировать", "Удалить"};
        new AlertDialog.Builder(a).setTitle("Набор «" + name + "»").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                switch (which) {
                    case 0: open(id); break;
                    case 1: renameSet(id); break;
                    case 2: copySet(id); break;
                    default: deleteSet(id); break;
                }
            }
        }).show();
    }

    /** Whole-set switches of the open set. */
    private void soundsMenu() {
        final String[] items = {"Включить все звуки", "Выключить звуки сценариев и спецустройств", "Сортировать по размеру: " + (bySize ? "выкл." : "вкл.")};
        new AlertDialog.Builder(a).setTitle("Набор «" + set.name + "»").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                if (which == 0) { for (SoundLib.Slot s : set.slots) s.on = s.src != null; refresh(); }
                else if (which == 1) switchOffSpecial();
                else { bySize = !bySize; a.show(AdminActivity.S_SOUNDS); }
            }
        }).show();
    }

    private String[] packNames() {
        List<SoundLib.Pack> ps = lib.packs();
        String[] n = new String[ps.size()];
        for (int i = 0; i < n.length; i++) {
            SoundLib.Pack p = ps.get(i);
            int sz = 0;
            for (String h : p.slots) { byte[] d = h == null ? null : lib.data("p:" + h); if (d != null) sz += d.length; }
            n[i] = p.id + ". " + p.name + (p.id > 13 ? " (только ПК)" : "") + " · " + SoundLib.size(sz);
        }
        return n;
    }

    private void newFromPack() {
        new AlertDialog.Builder(a).setTitle("Новый набор из фирменного").setItems(packNames(), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                SoundLib.Pack p = lib.packs().get(which);
                set = lib.fromPack(p, p.name);
                save();
                a.show(AdminActivity.S_SOUNDS);
            }
        }).show();
    }

    private void renameSet(final String id) {
        final SoundLib.Set st = fresh(id);
        if (st == null) return;
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setText(st.name);
        e.setSelectAllOnFocus(true);
        new AlertDialog.Builder(a).setTitle("Название набора").setView(e)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        if (n.length() == 0) return;
                        SoundLib.Set now = fresh(id); // as it is at this moment, with every change made meanwhile
                        if (now == null) return;
                        now.name = n;
                        try { lib.saveSet(now); } catch (IOException ex) { a.toast("Не сохранилось: " + ex.getMessage()); }
                        a.show(AdminActivity.S_SOUNDS);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private void copySet(String id) {
        SoundLib.Set st = fresh(id);
        if (st == null) return;
        save();
        SoundLib.Set c = new SoundLib.Set();
        c.id = "set" + System.currentTimeMillis();
        c.name = st.name + " (копия)";
        for (int i = 0; i < SoundLib.SLOTS; i++) {
            SoundLib.Slot s = new SoundLib.Slot();
            s.src = st.slots[i].src;
            s.label = st.slots[i].label;
            s.on = st.slots[i].on;
            c.slots[i] = s;
        }
        set = c;
        save();
        a.toast("Создана копия «" + c.name + "» — она открыта");
        a.show(AdminActivity.S_SOUNDS);
    }

    private void deleteSet(final String id) {
        final SoundLib.Set st = fresh(id);
        if (st == null) return;
        if (lib.sets().size() <= 1) { a.toast("Это единственный набор"); return; }
        new AlertDialog.Builder(a).setTitle("Удалить набор «" + st.name + "»?")
                .setMessage("Свои звуки останутся в памяти телефона. В автоматах ничего не изменится.")
                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        lib.deleteSet(id);
                        if (set != null && set.id.equals(id)) {
                            set = null;
                            prefs().edit().remove("current").apply();
                        }
                        a.show(AdminActivity.S_SOUNDS);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    /**
     * Sounds of game modes and devices most clubs do not use: scenarios, anomalies, radiation, bomb, control
     * point, zombie, grenade launcher. Switched off they take one page each: writing is faster, memory is freed.
     */
    private void switchOffSpecial() {
        int[] special = {21, 30, 31, 32, 33, 34, 35, 36, 37, 50, 51, 52};
        for (int k : special) set.slots[k - 1].on = false;
        refresh();
        a.toast("Выключено звуков: " + special.length + ". Проверьте список — включить можно переключателем");
    }

    // ================================================================ editor

    private void editSlot(final int i) {
        final SoundLib.Slot s = set.slots[i];
        byte[] d = lib.data(s.src);
        editor((i + 1) + ". " + SoundLib.SLOT_NAMES[i], d == null ? new byte[0] : d, new Chosen() {
            public void run(byte[] pcm, String name) {
                try {
                    s.src = lib.saveCustom(pcm, name);
                    s.label = "своё: " + name;
                    s.on = true;
                    refresh();
                } catch (IOException e) {
                    a.toast("Не сохранилось: " + e.getMessage());
                }
            }
        }, i);
    }

    /**
     * Editor of one sound. Selection is made by dragging over the waveform. Replace or append from a file,
     * the microphone or any sound of any pack (e.g. a system phrase + your own words), keep or delete the
     * selected part, make it louder.
     */
    private void editor(String title, byte[] start, final Chosen done, final int slot) {
        final byte[][] buf = {start};
        final Dialog dlg = new Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout v = Ui.vbox(a);
        v.setBackgroundColor(0xFF23292D);
        v.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
        LinearLayout head = Ui.hbox(a);
        TextView t = Widgets.caps(a, title, 15, Ui.FG);
        t.setSingleLine(true);
        head.addView(t, Ui.weight(1));
        head.addView(Widgets.button(a, "Отмена", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { AudioConv.stop(); dlg.dismiss(); }
        }));
        head.addView(new View(a), new LinearLayout.LayoutParams(Ui.dp(a, 8), 1));
        v.addView(head, Ui.matchWrap());
        final TextView info = Widgets.label(a, "", 12, Ui.FG2);
        info.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        v.addView(info);
        final WaveView wave = new WaveView(a);
        v.addView(wave, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        final Runnable upd = new Runnable() {
            public void run() {
                String sel = wave.hasSelection() ? " · выделено " + SoundLib.seconds(wave.selB - wave.selA) : " · проведите пальцем по звуку, чтобы выделить часть";
                info.setText("Длительность " + SoundLib.seconds(buf[0].length) + " · " + SoundLib.size(buf[0].length) + sel
                        + (buf[0].length > SoundLib.RATE * 6 ? "  ⚠ длинный звук занимает много памяти" : ""));
            }
        };
        wave.onChange = upd;
        final Runnable setBuf = new Runnable() {
            public void run() { wave.set(buf[0]); upd.run(); }
        };
        setBuf.run();

        LinearLayout r1 = Ui.hbox(a);
        r1.setPadding(0, Ui.dp(a, 6), 0, 0);
        addBtn(r1, "▶ Слушать", new View.OnClickListener() {
            public void onClick(View x) {
                if (wave.hasSelection()) AudioConv.play(buf[0], wave.selA, wave.selB);
                else AudioConv.play(buf[0], 0, buf[0].length);
            }
        });
        addBtn(r1, "Заменить…", new View.OnClickListener() {
            public void onClick(View x) {
                source(new Chosen() {
                    public void run(byte[] pcm, String name) { buf[0] = pcm; setBuf.run(); }
                }, slot);
            }
        });
        addBtn(r1, "Добавить в конец…", new View.OnClickListener() {
            public void onClick(View x) {
                source(new Chosen() {
                    public void run(byte[] pcm, String name) { buf[0] = AudioConv.concat(buf[0], pcm); setBuf.run(); }
                }, slot);
            }
        });
        addBtn(r1, "Добавить в начало…", new View.OnClickListener() {
            public void onClick(View x) {
                source(new Chosen() {
                    public void run(byte[] pcm, String name) { buf[0] = AudioConv.concat(pcm, buf[0]); setBuf.run(); }
                }, slot);
            }
        });
        v.addView(r1, Ui.matchWrap());
        LinearLayout r2 = Ui.hbox(a);
        r2.setPadding(0, Ui.dp(a, 6), 0, 0);
        addBtn(r2, "Оставить выделенное", new View.OnClickListener() {
            public void onClick(View x) {
                if (!wave.hasSelection()) { a.toast("Сначала выделите часть звука"); return; }
                buf[0] = java.util.Arrays.copyOfRange(buf[0], wave.selA, wave.selB);
                setBuf.run();
            }
        });
        addBtn(r2, "Удалить выделенное", new View.OnClickListener() {
            public void onClick(View x) {
                if (!wave.hasSelection()) { a.toast("Сначала выделите часть звука"); return; }
                byte[] b = buf[0];
                buf[0] = AudioConv.concat(java.util.Arrays.copyOfRange(b, 0, wave.selA), java.util.Arrays.copyOfRange(b, wave.selB, b.length));
                setBuf.run();
            }
        });
        addBtn(r2, "Громче", new View.OnClickListener() {
            public void onClick(View x) {
                buf[0] = AudioConv.to8bit(AudioConv.normalize(AudioConv.from8bit(buf[0]), 0.95f));
                setBuf.run();
                a.toast("Громкость выровнена по самому громкому месту");
            }
        });
        addBtn(r2, "Убрать тишину по краям", new View.OnClickListener() {
            public void onClick(View x) {
                buf[0] = AudioConv.to8bit(AudioConv.trimSilence(AudioConv.from8bit(buf[0]), 0.02f));
                setBuf.run();
            }
        });
        v.addView(r2, Ui.matchWrap());
        head.addView(Widgets.orange(a, "Готово", new View.OnClickListener() {
            public void onClick(View x) {
                if (buf[0].length < 64) { a.toast("Звук пустой"); return; }
                AudioConv.stop();
                askName(new Chosen() {
                    public void run(byte[] pcm, String name) {
                        dlg.dismiss();
                        done.run(buf[0], name);
                    }
                });
            }
        }));
        dlg.setContentView(v);
        dlg.show();
    }

    private void addBtn(LinearLayout row, String text, View.OnClickListener l) {
        TextView b = Widgets.button(a, text, Widgets.ROW_LINE, Widgets.CIRCLE, l);
        Ui.size(b, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.rightMargin = Ui.dp(a, 6);
        row.addView(b, lp);
    }

    private void askName(final Chosen then) {
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setHint("например: «Синие» своим голосом");
        new AlertDialog.Builder(a).setTitle("Название своего звука").setView(e)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        then.run(null, n.length() > 0 ? n : "звук");
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    /** Where a piece of sound comes from: a file, the microphone, or a sound of a pack. */
    private void source(final Chosen then, final int slot) {
        String[] items = {"Файл на телефоне (mp3, wav, m4a…)", "Записать с микрофона", "Звук из фирменного набора…", "Тишина 0,2 с",
                "Свой сохранённый звук…"};
        new AlertDialog.Builder(a).setTitle("Откуда взять звук").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                if (which == 0) pickFile(then);
                else if (which == 1) record(then);
                else if (which == 2) fromPack(then, slot);
                else if (which == 4) fromOwn(then);
                else {
                    byte[] s = new byte[SoundLib.RATE / 5];
                    java.util.Arrays.fill(s, (byte) 0x80);
                    then.run(s, "тишина");
                }
            }
        }).show();
    }

    /** A sound of any LaserWar pack: first the pack, then its sounds, each with ▶ to listen first. */
    private void fromPack(final Chosen then, final int slot) {
        new AlertDialog.Builder(a).setTitle("Фирменный набор").setItems(packNames(), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                final SoundLib.Pack p = lib.packs().get(which);
                List<Item> items = new ArrayList<Item>();
                for (int k = 0; k < SoundLib.SLOTS; k++)
                    items.add(new Item((k + 1) + ". " + SoundLib.SLOT_NAMES[k], p.slots[k] != null ? "p:" + p.slots[k] : null, k + 1));
                pickSound(p.name, items, slot + 1, new ItemChosen() {
                    public void run(Item it) {
                        byte[] pcm = lib.data(it.src);
                        if (pcm == null) { a.toast("В наборе нет этого звука"); return; }
                        then.run(pcm, SoundLib.SLOT_NAMES[it.value - 1]);
                    }
                });
            }
        }).show();
    }

    /** Every own sound ever saved on this phone (also those no set uses any more), each with ▶. */
    private void fromOwn(final Chosen then) {
        List<String[]> own = lib.customSounds();
        if (own.isEmpty()) { a.toast("Своих звуков пока нет"); return; }
        List<Item> items = new ArrayList<Item>();
        for (int i = 0; i < own.size(); i++) items.add(new Item(own.get(i)[1], own.get(i)[0], i + 1));
        pickSound("Свои звуки", items, 0, new ItemChosen() {
            public void run(Item it) {
                byte[] pcm = lib.data(it.src);
                if (pcm == null) { a.toast("Звук не читается"); return; }
                then.run(pcm, it.label);
            }
        });
    }

    private void pickFile(Chosen then) {
        pendingFile = then;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("audio/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            a.startActivityForResult(Intent.createChooser(i, "Выберите звук"), REQ_FILE);
        } catch (Exception e) {
            a.toast("Нет приложения для выбора файлов");
        }
    }

    /** Called by the activity with the chosen file. */
    void onFile(final Uri uri) {
        final Chosen then = pendingFile;
        pendingFile = null;
        if (then == null || uri == null) return;
        a.toast("Перевожу в формат автомата…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final byte[] pcm = AudioConv.toRifle(AudioConv.decode(a, uri), true, true);
                    final String name = nameOf(uri);
                    a.ui.post(new Runnable() { public void run() { then.run(pcm, name); } });
                } catch (final Exception e) {
                    a.ui.post(new Runnable() { public void run() { a.message("Файл не подошёл", e.getMessage()); } });
                }
            }
        }).start();
    }

    private String nameOf(Uri uri) {
        String n = uri.getLastPathSegment();
        try {
            android.database.Cursor c = a.getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int k = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (c.moveToFirst() && k >= 0) n = c.getString(k);
                c.close();
            }
        } catch (Exception ignored) { }
        if (n == null) return "файл";
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private void record(final Chosen then) {
        if (Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingMic = new Runnable() { public void run() { record(then); } };
            a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        final AudioConv.Recorder rec = new AudioConv.Recorder();
        try {
            rec.start();
        } catch (IOException e) {
            a.message("Микрофон", e.getMessage());
            return;
        }
        new AlertDialog.Builder(a).setTitle("● Идёт запись").setMessage("Говорите. Нажмите «Стоп», когда закончите (не больше 30 секунд). "
                + "Тишина в начале и в конце уберётся сама.")
                .setCancelable(false)
                .setPositiveButton("Стоп", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        final AudioConv.Pcm raw = rec.stop();
                        a.toast("Обрабатываю запись…");
                        new Thread(new Runnable() {
                            public void run() {
                                final byte[] pcm = AudioConv.toRifle(raw, true, true);
                                a.ui.post(new Runnable() {
                                    public void run() {
                                        if (pcm.length < 200) { a.toast("Ничего не записалось"); return; }
                                        then.run(pcm, "запись с микрофона");
                                    }
                                });
                            }
                        }).start();
                    }
                }).show();
    }

    void onMicPermission(boolean granted) {
        Runnable r = pendingMic;
        pendingMic = null;
        if (granted && r != null) r.run();
        else if (!granted) a.toast("Без разрешения на микрофон записать звук нельзя");
    }

    // ================================================================ writing

    /** Progress of an unfinished write: "fingerprint|sound|page" per rifle address. */
    private SharedPreferences progress() {
        return a.getSharedPreferences("soundprogress", 0);
    }

    private void write() {
        final SoundLib.Set s = current();
        save(); // what is written is exactly what is on the screen and in the saved set
        final int size = lib.writtenSize(s);
        String msg = "Набор «" + s.name + "», " + SoundLib.size(size) + ", примерно " + estimate(size) + ".\n\n"
                + "Во время записи автомат должен быть рядом и включён. Если связь оборвётся, повторная запись этого же "
                + "набора продолжится с места обрыва.";
        if (size > SoundLib.KNOWN_FIT) msg += "\n\n⚠ Набор больше самого большого фирменного — может не поместиться. "
                + "Выключите неиспользуемые звуки или укоротите свои.";
        new AlertDialog.Builder(a).setTitle("Записать звуки").setMessage(msg)
                .setPositiveButton("Выбрать автоматы", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { pick(s); }
                }).setNegativeButton("Отмена", null).show();
    }

    private void pick(final SoundLib.Set s) {
        final byte[][] data = new byte[SoundLib.SLOTS][];
        for (int i = 0; i < SoundLib.SLOTS; i++) data[i] = lib.written(s.slots[i]);
        final String fp = lib.fingerprint(s);
        a.pickRifles("Записать звуки «" + s.name + "»", "Записать", new RifleActivity.PickAction() {
            public void run(List<RifleActivity.Rifle> sel, Dialog dlg) {
                a.runBatch("Запись звуков", sel, new RifleActivity.Op() {
                    public String run(RifleActivity.Rifle r, Link l) throws IOException {
                        return writeOne(r, l, data, fp);
                    }
                }, true, null);
            }
        });
    }

    private String writeOne(final RifleActivity.Rifle r, Link l, byte[][] data, String fp) throws IOException {
        SoundWriter.Result res = SoundWriter.write(l, r.mac, data, fp, new SoundWriter.Progress() {
            public String get(String mac) { return progress().getString(mac, null); }
            public void put(String mac, String v) { progress().edit().putString(mac, v).apply(); }
            public void remove(String mac) { progress().edit().remove(mac).apply(); }
            public void status(String s) { a.setStatus(r, s, 3); }
            public boolean cancelled() { return a.cancelOp; }
        });
        if (res.pagesSent > 50) prefs().edit().putFloat("msPerPage", res.ms / (float) res.pagesSent).apply();
        long el = res.ms;
        return "звуки записаны за " + (el / 60000) + ":" + String.format(Locale.US, "%02d", (el / 1000) % 60)
                + (res.resumed ? " (продолжено после обрыва)" : "");
    }
}
