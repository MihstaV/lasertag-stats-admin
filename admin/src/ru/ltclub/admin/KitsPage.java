package ru.ltclub.admin;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ru.ltclub.common.Files;
import ru.ltclub.common.Link;
import ru.ltclub.common.Place;
import ru.ltclub.common.Proto;
import ru.ltclub.common.RifleActivity;
import ru.ltclub.common.Ui;
import ru.ltclub.common.Widgets;

/**
 * "Пресеты": kits of presets, one kit per weapon model. The page shows one kit as a table (like the admin's
 * spreadsheet); the kit is written into the rifle's memory of characters, a single preset can also be
 * written as the rifle's current settings. Every edit of a preset can go to this kit only (default) or to
 * the preset of the same name in all kits.
 */
class KitsPage {
    static final int REQ_IMPORT = 52, REQ_KITS_FILE = 53;

    interface Chosen {
        void run(Kits.Preset p);
    }

    private final AdminActivity a;
    final Kits kits;

    KitsPage(final AdminActivity a) {
        this.a = a;
        this.kits = new Kits(a.getFilesDir(), new Kits.Library() {
            public List<Kits.Preset> pcCharacters() { return loadPcCharacters(); }
        });
    }

    /** The 8 characters of the PC program, shipped as its own .preset files. */
    private List<Kits.Preset> loadPcCharacters() {
        List<PcImport.Result> rs = new ArrayList<PcImport.Result>();
        try {
            String[] names = a.getAssets().list("pc_characters");
            if (names != null) {
                for (String n : names) {
                    InputStream in = a.getAssets().open("pc_characters/" + n);
                    try { rs.add(PcImport.parse(new String(Files.read(in), "UTF-8"))); } finally { in.close(); }
                }
            }
        } catch (Exception ignored) {
            // without them the first kit is just empty
        }
        return toPresets(rs);
    }

    private static List<Kits.Preset> toPresets(List<PcImport.Result> rs) {
        Collections.sort(rs, new Comparator<PcImport.Result>() {
            public int compare(PcImport.Result x, PcImport.Result y) { return x.order - y.order; }
        });
        List<Kits.Preset> out = new ArrayList<Kits.Preset>();
        for (PcImport.Result r : rs) {
            Kits.Preset p = new Kits.Preset();
            p.name = r.name;
            for (Map.Entry<String, Integer> e : r.values.entrySet()) p.set(Proto.paramByKey(e.getKey()), e.getValue());
            out.add(p);
        }
        return out;
    }

    // ================================================================ page

    private static final String[] HEAD = {"№", "Пресет", "Меняет", "Здоровье", "Урон", "Патроны", "Режим огня", "Выстр/мин", "Шок"};
    private static final float[] W = {30, -3f, -1.5f, -1f, -0.8f, -1f, -1.1f, -1.1f, -0.8f};

    /** The table stays where it was after every change; another kit opens from the top. */
    private final Place place = new Place();
    /** A preset just added (at the end of the kit): the rebuilt table scrolls to show it. */
    private String reveal;

    void build() {
        final Kits.Kit kit = kits.current();
        TextView write = Widgets.green(a, "Записать комплект", new View.OnClickListener() {
            public void onClick(View v) { writeKit(kit); }
        });
        LinearLayout extra = Ui.hbox(a);
        TextView kitBtn = Widgets.orange(a, kit.name + " ▾", new View.OnClickListener() {
            public void onClick(View v) { chooseKit(); }
        });
        extra.addView(kitBtn);
        TextView add = Widgets.orange(a, "Добавить", new View.OnClickListener() {
            public void onClick(View v) { addEmpty(kit); }
        });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Ui.dp(a, 8);
        extra.addView(add, gap);
        TextView orderBtn = Widgets.orange(a, "Порядок", new View.OnClickListener() {
            public void onClick(View v) { order(kit, null); }
        });
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap2.leftMargin = gap.leftMargin;
        extra.addView(orderBtn, gap2);
        View dots = a.iconCell(Widgets.I_DOTS, 36, new View.OnClickListener() {
            public void onClick(View v) { kitMenu(kit); }
        });
        extra.addView(dots);
        LinearLayout v = a.page("Пресеты", null, write, extra);

        TextView hint = Widgets.label(a, "Комплект «" + kit.name + "»: " + kit.presets.size() + " " + presetsWord(kit.presets.size())
                + " · комплектов " + kits.kits.size() + ". Пресет меняет только отмеченные в нём параметры, остальное в автомате "
                + "не трогает. «Записать комплект» — в память персонажей автомата, по порядку. "
                + "Нажатие — изменить, долгое нажатие — записать сразу, переставить, копировать, удалить; «Порядок» — переставить пресеты; "
                + "⋯ — комплекты и импорт.", 12, Ui.MUTED);
        hint.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        v.addView(hint);

        LinearLayout head = Ui.hbox(a);
        head.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 4));
        for (int k = 0; k < HEAD.length; k++) head.addView(a.headerCell(HEAD[k], W[k]));
        v.addView(head, Ui.matchWrap());

        final ListView lv = new ListView(a);
        lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
        lv.setDividerHeight(1);
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return kit.presets.size(); }
            public Object getItem(int i) { return kit.presets.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View c, ViewGroup parent) { return row(i, kit.presets.get(i)); }
        });
        place.keep(lv, kit.id);
        final int shown = reveal != null ? kit.indexOf(reveal) : -1;
        reveal = null;
        if (shown >= 0) lv.post(new Runnable() {
            public void run() { lv.smoothScrollToPosition(shown); }
        });
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> av, View view, int pos, long id) { edit(kit, kit.presets.get(pos), false); }
        });
        lv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> av, View view, int pos, long id) {
                presetMenu(kit, kit.presets.get(pos));
                return true;
            }
        });
        if (kit.presets.isEmpty()) {
            TextView e = Widgets.label(a, "Комплект пуст. «Добавить» — новый пресет, пресет из программы для ПК или импорт её файлов .preset.", 13, Ui.MUTED);
            e.setPadding(0, Ui.dp(a, 10), 0, 0);
            v.addView(e);
        }
        v.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    private View row(int i, Kits.Preset p) {
        LinearLayout row = Ui.hbox(a);
        row.setBackgroundColor(Widgets.ROW);
        row.setPadding(0, Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        row.addView(a.cell(String.valueOf(i + 1), W[0], Ui.MUTED));
        LinearLayout nc = Ui.vbox(a);
        Widgets.Fit n = Widgets.fit(a, p.name, 13, Ui.FG, false);
        n.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        nc.addView(n, Ui.matchWrap());
        String sub = p.note;
        if (p.name.length() > Proto.CHAR_NAME || !Proto.displayable(p.name)) sub = "на автомате: «" + p.shownName() + "»" + (sub.length() > 0 ? " · " + sub : "");
        if (sub.length() > 0) {
            Widgets.Fit nt = Widgets.fit(a, sub, 11, Ui.MUTED, false);
            nt.setGravity(Gravity.START);
            nc.addView(nt, Ui.matchWrap());
        }
        nc.setLayoutParams(a.col(W[1], 0));
        row.addView(nc);
        row.addView(a.cell(changesShort(p), W[2], Ui.FG2));
        row.addView(valCell(p, W[3], Proto.P_HEALTH));
        row.addView(valCell(p, W[4], Proto.P_DAMAGE));
        boolean mags = p.uses(Proto.P_MAG_CAP) || p.uses(Proto.P_MAGS);
        row.addView(a.cell(mags ? (p.uses(Proto.P_MAG_CAP) ? String.valueOf(p.get(Proto.P_MAG_CAP)) : "·") + "×"
                + (p.uses(Proto.P_MAGS) ? String.valueOf(p.get(Proto.P_MAGS)) : "·") : "·", W[5], mags ? Ui.FG : Ui.MUTED));
        row.addView(p.uses(Proto.P_BURST) ? a.cell(RifleActivity.burstShort(p.get(Proto.P_BURST)), W[6], Ui.FG) : a.cell("·", W[6], Ui.MUTED));
        row.addView(valCell(p, W[7], Proto.P_FIRE_RATE));
        row.addView(valCell(p, W[8], Proto.paramByKey("ShockTime")));
        return row;
    }

    private TextView valCell(Kits.Preset p, float w, Proto.Param q) {
        return p.uses(q) ? a.cell(q.format(p.get(q)), w, Ui.FG) : a.cell("·", w, Ui.MUTED);
    }

    /** What a preset changes: "огонь по своим", "12 парам.", "ничего". */
    private static String changesShort(Kits.Preset p) {
        int n = p.changes();
        if (n == 0) return p.uses(Proto.P_CHAR_SOUND) ? "только звук" : "ничего";
        if (n == 1) for (Proto.Param q : Proto.PARAMS) if (p.uses(q)) return q.title.toLowerCase();
        return n + " парам.";
    }

    static String presetsWord(int n) {
        int a = n % 100, b = n % 10;
        if (a >= 11 && a <= 14) return "пресетов";
        return b == 1 ? "пресет" : b >= 2 && b <= 4 ? "пресета" : "пресетов";
    }

    private void refresh() {
        a.show(AdminActivity.S_PRESETS);
    }

    private void done(String msg) {
        a.toast(msg);
        refresh();
    }

    private void failed(IOException e) {
        a.toast("Не сохранилось: " + e.getMessage());
    }

    // ================================================================ kits

    private void chooseKit() {
        final List<Kits.Kit> all = kits.kits;
        String[] items = new String[all.size() + 1];
        for (int i = 0; i < all.size(); i++) {
            Kits.Kit k = all.get(i);
            items[i] = (k == kits.current() ? "● " : "    ") + k.name + " — " + k.presets.size() + " " + presetsWord(k.presets.size());
        }
        items[all.size()] = "＋ Новый комплект…";
        new AlertDialog.Builder(a).setTitle("Комплект").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w == all.size()) { newKit(null); return; }
                try { kits.select(all.get(w)); } catch (IOException e) { failed(e); }
                refresh();
            }
        }).show();
    }

    private void kitMenu(final Kits.Kit kit) {
        String[] items = {"Переименовать комплект", "Копировать комплект", "Новый пустой комплект", "Удалить комплект",
                "Упорядочить остальные комплекты как этот", "Добавить пресет из другого комплекта…",
                "Добавить пресет из программы для ПК…", "Импорт файлов .preset программы для ПК…",
                "Выгрузить этот комплект в файл…", "Выгрузить все комплекты в файл…", "Загрузить комплекты из файла…"};
        new AlertDialog.Builder(a).setTitle("Комплект «" + kit.name + "»").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                switch (w) {
                    case 0:
                        askName("Название комплекта", kit.name, new Named() {
                            public void run(String n) {
                                try { kits.rename(kit, n); done("Переименован"); } catch (IOException e) { failed(e); }
                            }
                        });
                        break;
                    case 1: newKit(kit); break;
                    case 2: newKit(null); break;
                    case 3: deleteKit(kit); break;
                    case 4:
                        new AlertDialog.Builder(a).setTitle("Упорядочить комплекты")
                                .setMessage("Пресеты в остальных комплектах встанут в том же порядке, что в «" + kit.name
                                        + "» (по названиям), — тогда у персонажа один и тот же номер на всех автоматах. "
                                        + "Пресеты, которых здесь нет, окажутся в конце.")
                                .setPositiveButton("Упорядочить", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface di, int x) {
                                        try { kits.orderLike(kit); done("Готово"); } catch (IOException e) { failed(e); }
                                    }
                                }).setNegativeButton("Отмена", null).show();
                        break;
                    case 5: fromOtherKit(kit); break;
                    case 6:
                        if (full(kit)) return;
                        fromLibrary(new Chosen() {
                            public void run(Kits.Preset src) { edit(kit, src.copy(), true); }
                        });
                        break;
                    case 7: importFiles(); break;
                    case 8: exportKits(java.util.Collections.singletonList(kit), kit.name); break;
                    case 9: exportKits(kits.kits, "все"); break;
                    default: a.pickFile(REQ_KITS_FILE); break;
                }
            }
        }).show();
    }

    private void newKit(final Kits.Kit copyOf) {
        askName(copyOf != null ? "Копия комплекта «" + copyOf.name + "»" : "Новый комплект (модель оружия)",
                copyOf != null ? copyOf.name + " (копия)" : "", new Named() {
            public void run(String n) {
                try { kits.newKit(n, copyOf); done("Комплект «" + n + "» создан"); } catch (IOException e) { failed(e); }
            }
        });
    }

    private void deleteKit(final Kits.Kit kit) {
        if (kits.kits.size() <= 1) { a.toast("Это единственный комплект"); return; }
        new AlertDialog.Builder(a).setTitle("Удалить комплект «" + kit.name + "»?")
                .setMessage("Пресетов в нём: " + kit.presets.size() + ". В других комплектах ничего не изменится.")
                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try { kits.deleteKit(kit); done("Комплект удалён"); } catch (IOException e) { failed(e); }
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    // ================================================================ presets

    private boolean full(Kits.Kit kit) {
        if (kit.presets.size() < Proto.CHAR_MAX) return false;
        a.toast("В комплекте уже " + Proto.CHAR_MAX + " пресетов — больше автомат не хранит");
        return true;
    }

    /** A new preset changes nothing until the admin marks what it should change — any preset can be made "standard". */
    private void addEmpty(Kits.Kit kit) {
        if (full(kit)) return;
        Kits.Preset p = new Kits.Preset();
        p.name = uniqueName(kit, "Новый");
        edit(kit, p, true);
    }

    /** The PC program's characters (with the parameters marked in it) and its 27 presets (everything marked). */
    private void fromLibrary(final Chosen then) {
        final List<Kits.Preset> all = new ArrayList<Kits.Preset>(kits.pcCharacters());
        final int chars = all.size();
        all.addAll(Kits.pcPresets());
        String[] items = new String[all.size()];
        for (int i = 0; i < all.size(); i++) {
            Kits.Preset p = all.get(i);
            items[i] = (i < chars ? "Персонаж · " : p.note.split(" · ")[0] + " · ") + p.name + " (" + changesShort(p) + ")";
        }
        new AlertDialog.Builder(a).setTitle("Программа для ПК").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) { then.run(all.get(w)); }
        }).setNegativeButton("Отмена", null).show();
    }

    private void fromOtherKit(final Kits.Kit kit) {
        final List<Kits.Kit> others = kits.others(kit);
        if (others.isEmpty()) { a.toast("Другого комплекта пока нет"); return; }
        String[] names = new String[others.size()];
        for (int i = 0; i < others.size(); i++) names[i] = others.get(i).name;
        new AlertDialog.Builder(a).setTitle("Из какого комплекта").setItems(names, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                final Kits.Kit src = others.get(w);
                String[] ps = new String[src.presets.size()];
                for (int i = 0; i < ps.length; i++) ps[i] = src.presets.get(i).name + (kit.find(src.presets.get(i).name) != null ? " (уже есть)" : "");
                new AlertDialog.Builder(a).setTitle("Пресет из «" + src.name + "»").setItems(ps, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d2, int w2) { edit(kit, src.presets.get(w2).copy(), true); }
                }).show();
            }
        }).show();
    }

    private void presetMenu(final Kits.Kit kit, final Kits.Preset p) {
        String[] items = {"Записать в автоматы сейчас", "Переставить…", "Копировать в этом комплекте",
                "Копировать в другие комплекты…", "Удалить…"};
        new AlertDialog.Builder(a).setTitle(p.name).setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                switch (w) {
                    case 0: a.writePreset(p); break;
                    case 1: order(kit, p); break;
                    case 2: {
                        Kits.Preset c = p.copy();
                        c.name = uniqueName(kit, p.name);
                        edit(kit, c, true);
                        break;
                    }
                    case 3: copyToKits(kit, p); break;
                    default: delete(kit, p, null); break;
                }
            }
        }).show();
    }

    // ================================================================ order of the presets

    private void order(Kits.Kit kit, Kits.Preset first) {
        if (kit.presets.size() < 2) { a.toast("Переставлять нечего"); return; }
        new OrderWindow(kit, first).show();
    }

    /**
     * Order of the kit's presets — the characters' numbers in the rifle — in one window that stays open: tap a
     * preset, then «сюда» on the row whose number it should take, or move it with the arrows. The window works
     * on a copy; the kit gets the new order on «Готово», «Отмена» leaves it as it was.
     */
    private class OrderWindow extends BaseAdapter {
        final Kits.Kit kit;
        final List<Kits.Preset> order;
        Kits.Preset sel;
        boolean changed;
        final Dialog dlg = new Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        final ListView lv = new ListView(a);
        final TextView picked = Widgets.label(a, "", 13, Widgets.ORANGE);

        OrderWindow(final Kits.Kit kit, Kits.Preset first) {
            this.kit = kit;
            this.order = new ArrayList<Kits.Preset>(kit.presets);
            this.sel = first;
            lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
            lv.setDividerHeight(1);
            lv.setAdapter(this);
            LinearLayout left = a.editorFrame(dlg, "Порядок пресетов", "Комплект «" + kit.name + "». Номер — это номер персонажа "
                    + "в автомате.\n\nНажмите на пресет, затем «сюда» у строки, номер которой он должен занять. Или двигайте стрелками.", lv);
            left.addView(picked);
            left.addView(a.sideButton("▲ Выше", new View.OnClickListener() {
                public void onClick(View x) { by(-1); }
            }));
            left.addView(a.sideButton("▼ Ниже", new View.OnClickListener() {
                public void onClick(View x) { by(1); }
            }));
            left.addView(a.sideButton("В начало", new View.OnClickListener() {
                public void onClick(View x) { by(-order.size()); }
            }));
            left.addView(a.sideButton("В конец", new View.OnClickListener() {
                public void onClick(View x) { by(order.size()); }
            }));
            a.addEditorButtons(dlg, "Готово", new Runnable() {
                public void run() {
                    if (!changed) { dlg.dismiss(); return; }
                    try {
                        kits.reorder(kit, order);
                        dlg.dismiss();
                        done("Порядок сохранён");
                    } catch (IOException e) {
                        a.toast(e.getMessage());
                    }
                }
            });
            paint();
            int at = order.indexOf(first);
            if (at > 2) lv.setSelection(at - 2);
        }

        void show() {
            dlg.show();
        }

        public int getCount() { return order.size(); }
        public Object getItem(int i) { return order.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(final int i, View c, ViewGroup parent) {
            final Kits.Preset p = order.get(i);
            LinearLayout row = Ui.hbox(a);
            row.setBackgroundColor(p == sel ? Widgets.ORANGE_DARK : Widgets.ROW);
            row.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
            row.addView(a.cell(String.valueOf(i + 1), W[0], p == sel ? Ui.FG : Ui.MUTED));
            Widgets.Fit n = Widgets.fit(a, p.name, 14, Ui.FG, false);
            n.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.addView(n, Ui.weight(1));
            if (sel != null && p != sel) {
                TextView here = Widgets.orange(a, "сюда", new View.OnClickListener() {
                    public void onClick(View x) { put(i); }
                });
                Ui.size(here, 12);
                row.addView(here);
            }
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) {
                    sel = p == sel ? null : p;
                    paint();
                }
            });
            return row;
        }

        /** The chosen preset by `delta` places (clamped to the list). */
        void by(int delta) {
            if (sel == null) { a.toast("Сначала выберите пресет в списке"); return; }
            put(order.indexOf(sel) + delta);
        }

        /** The chosen preset to index `to`; the list scrolls only if it went out of sight. */
        void put(int to) {
            int from = order.indexOf(sel);
            if (from < 0) return;
            Kits.moveTo(order, from, to);
            int now = order.indexOf(sel);
            if (now != from) changed = true;
            paint();
            lv.smoothScrollToPosition(now);
        }

        void paint() {
            int i = order.indexOf(sel);
            picked.setText(i >= 0 ? "\nВыбран № " + (i + 1) + " «" + sel.name + "»" : "\nВыберите пресет в списке");
            notifyDataSetChanged();
        }
    }

    private static String uniqueName(Kits.Kit kit, String base) {
        String n = base.length() > 13 ? base.substring(0, 13) : base;
        for (int i = 2; ; i++) if (kit.find(n + " " + i) == null) return n + " " + i;
    }

    private void copyToKits(Kits.Kit kit, final Kits.Preset p) {
        final List<Kits.Kit> others = kits.others(kit);
        if (others.isEmpty()) { a.toast("Другого комплекта пока нет — создайте его в меню ⋯"); return; }
        String[] names = new String[others.size()];
        final boolean[] on = new boolean[others.size()];
        for (int i = 0; i < names.length; i++) {
            Kits.Kit k = others.get(i);
            names[i] = k.name + (k.find(p.name) != null ? " — заменит свой «" + p.name + "»" : "");
        }
        new AlertDialog.Builder(a).setTitle("Копировать «" + p.name + "» в…").setMultiChoiceItems(names, on, new DialogInterface.OnMultiChoiceClickListener() {
            public void onClick(DialogInterface d, int w, boolean c) { on[w] = c; }
        }).setPositiveButton("Копировать", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                List<Kits.Kit> sel = new ArrayList<Kits.Kit>();
                for (int i = 0; i < on.length; i++) if (on[i]) sel.add(others.get(i));
                if (sel.isEmpty()) return;
                try { done(kits.copyTo(p, sel)); } catch (IOException e) { failed(e); }
            }
        }).setNegativeButton("Отмена", null).show();
    }

    /** Delete, by default in this kit; "во всех комплектах" removes the presets of the same name too. */
    private void delete(final Kits.Kit kit, final Kits.Preset p, final Dialog editor) {
        int elsewhere = 0;
        for (Kits.Kit k : kits.others(kit)) if (k.find(p.name) != null) elsewhere++;
        final RadioGroup scope = scopeChooser(elsewhere > 0, "Только в этом комплекте", "Во всех комплектах (ещё " + elsewhere + ")");
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("Удалить «" + p.name + "»?");
        if (scope != null) b.setView(padded(scope));
        b.setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                try {
                    String m = kits.delete(kit, p, scope != null && scope.getCheckedRadioButtonId() == 2);
                    if (editor != null) editor.dismiss();
                    done(m);
                } catch (IOException e) {
                    failed(e);
                }
            }
        }).setNegativeButton("Отмена", null).show();
    }

    /** Two radio buttons: id 1 — this kit (checked), id 2 — all kits. null when there is nothing to choose. */
    private RadioGroup scopeChooser(boolean show, String one, String all) {
        if (!show) return null;
        RadioGroup g = new RadioGroup(a);
        RadioButton r1 = new RadioButton(a);
        r1.setId(1);
        r1.setText(one);
        r1.setTextColor(Ui.FG);
        RadioButton r2 = new RadioButton(a);
        r2.setId(2);
        r2.setText(all);
        r2.setTextColor(Ui.FG);
        Ui.size(r1, 13);
        Ui.size(r2, 13);
        g.addView(r1);
        g.addView(r2);
        g.check(1);
        return g;
    }

    private View padded(View v) {
        LinearLayout l = Ui.vbox(a);
        l.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        l.addView(v);
        return l;
    }

    // ================================================================ preset editor

    /**
     * Preset editor: name, note and every parameter with a check circle — the preset changes only the
     * checked ones. Saving goes to this kit or, if chosen, to the preset of the same name in all kits (only
     * what was changed here).
     */
    void edit(final Kits.Kit kit, final Kits.Preset original, final boolean isNew) {
        final Map<Proto.Param, int[]> values = new LinkedHashMap<Proto.Param, int[]>();
        final Map<Proto.Param, boolean[]> used = new LinkedHashMap<Proto.Param, boolean[]>();
        for (Proto.Param p : Proto.PRESET_PARAMS) {
            values.put(p, new int[]{original.get(p)});
            used.put(p, new boolean[]{original.uses(p)});
        }
        final Dialog dlg = new Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        final LinearLayout list = Ui.vbox(a);
        List<String> also = new ArrayList<String>(), missing = new ArrayList<String>();
        for (Kits.Kit k : kits.others(kit)) (k.find(original.name) != null ? also : missing).add(k.name);
        StringBuilder info = new StringBuilder("Комплект «" + kit.name + "»");
        int idx = kit.indexOf(original.id);
        if (idx >= 0) info.append(", персонаж № ").append(idx + 1);
        if (!also.isEmpty()) info.append("\nЕсть и в: ").append(android.text.TextUtils.join(", ", also));
        if (!missing.isEmpty() && !isNew) info.append("\nНет в: ").append(android.text.TextUtils.join(", ", missing));
        info.append("\n\nОтмеченное кружком пресет меняет, остальное остаётся как в автомате.");
        LinearLayout left = a.editorShell(dlg, isNew ? "Новый пресет" : "Пресет", info.toString(), list);

        final EditText name = new EditText(a);
        name.setSingleLine(true);
        name.setText(original.name);
        name.setHint("название");
        name.setTextColor(Ui.FG);
        Ui.size(name, 14);
        left.addView(name, Ui.matchWrap());
        final TextView shown = Widgets.label(a, "", 11, Widgets.ORANGE);
        left.addView(shown);
        TextWatcher tw = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            public void onTextChanged(CharSequence s, int st, int b, int c) { }
            public void afterTextChanged(Editable e) {
                String n = e.toString().trim();
                Kits.Preset t = new Kits.Preset();
                t.name = n;
                boolean bad = n.length() > Proto.CHAR_NAME || !Proto.displayable(n);
                shown.setText(bad ? "На экране автомата: «" + t.shownName() + "»" + (Proto.displayable(n) ? "" : " (часть букв — «?»)") : "");
                shown.setVisibility(bad ? View.VISIBLE : View.GONE);
            }
        };
        name.addTextChangedListener(tw);
        tw.afterTextChanged(name.getText());
        final EditText note = new EditText(a);
        note.setText(original.note);
        note.setHint("заметка");
        note.setTextColor(Ui.FG2);
        Ui.size(note, 12);
        left.addView(note, Ui.matchWrap());

        left.addView(a.sideButton("Отметить всё", new View.OnClickListener() {
            public void onClick(View x) {
                for (Proto.Param p : Proto.PARAMS) if (!p.perRifle) used.get(p)[0] = true;
                a.fillSettings(list, values, true, used);
            }
        }));
        left.addView(a.sideButton("Снять всё", new View.OnClickListener() {
            public void onClick(View x) {
                for (boolean[] u : used.values()) u[0] = false;
                a.fillSettings(list, values, true, used);
            }
        }));
        left.addView(a.sideButton("Записать в автоматы сейчас", new View.OnClickListener() {
            public void onClick(View x) { a.writePreset(collect(original, name, note, values, used, false)); }
        }));
        if (!isNew) {
            left.addView(a.sideButton("Удалить…", new View.OnClickListener() {
                public void onClick(View x) { delete(kit, original, dlg); }
            }));
        }
        final RadioGroup scope = scopeChooser(kits.kits.size() > 1, "Сохранить в этом комплекте",
                isNew ? "Добавить во все комплекты" : "Во всех комплектах — только изменённое");
        if (scope != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(a, 10);
            left.addView(scope, lp);
        }

        a.fillSettings(list, values, true, used);
        a.addEditorButtons(dlg, "Сохранить", new Runnable() {
            public void run() {
                String n = name.getText().toString().trim();
                if (n.length() == 0) { a.toast("Введите название"); return; }
                Kits.Preset same = kit.find(n);
                if (same != null && !same.id.equals(original.id)) {
                    a.toast("В комплекте уже есть «" + same.name + "» — по названию пресет узнаётся в других комплектах");
                    return;
                }
                Kits.Preset out = collect(original, name, note, values, used, true);
                try {
                    String m = kits.saveEdited(kit, isNew ? null : original, out, scope != null && scope.getCheckedRadioButtonId() == 2);
                    if (isNew) reveal = out.id;
                    dlg.dismiss();
                    done(m);
                } catch (IOException e) {
                    a.toast(e.getMessage());
                }
            }
        });
        dlg.show();
    }

    /** The editor's state as a preset; keepId — the same preset (saving), otherwise a temporary one. */
    private static Kits.Preset collect(Kits.Preset original, EditText name, EditText note, Map<Proto.Param, int[]> values,
                                       Map<Proto.Param, boolean[]> used, boolean keepId) {
        Kits.Preset p = new Kits.Preset();
        if (keepId) p.id = original.id;
        p.name = name.getText().toString().trim();
        p.note = note.getText().toString().trim();
        for (Proto.Param q : Proto.PRESET_PARAMS) if (used.get(q)[0]) p.set(q, values.get(q)[0]);
        return p;
    }

    // ================================================================ used by the rifle editor

    /** A preset of the current kit, or one of the PC program. */
    void choosePreset(String title, final Chosen then) {
        final Kits.Kit kit = kits.current();
        String[] items = new String[kit.presets.size() + 1];
        for (int i = 0; i < kit.presets.size(); i++) {
            Kits.Preset p = kit.presets.get(i);
            items[i] = p.name + " (" + changesShort(p) + ")";
        }
        items[kit.presets.size()] = "Из программы для ПК…";
        new AlertDialog.Builder(a).setTitle(title + " · " + kit.name).setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w < kit.presets.size()) then.run(kit.presets.get(w)); else fromLibrary(then);
            }
        }).setNegativeButton("Отмена", null).show();
    }

    /** The rifle editor's values as a full preset in the current kit. */
    void saveAsPreset(final Map<Proto.Param, int[]> values) {
        final Kits.Kit kit = kits.current();
        askName("Сохранить как пресет в «" + kit.name + "»", "", new Named() {
            public void run(String n) {
                if (kit.find(n) != null) { a.toast("В комплекте уже есть «" + n + "»"); return; }
                Kits.Preset p = new Kits.Preset();
                p.name = n;
                for (Map.Entry<Proto.Param, int[]> en : values.entrySet())
                    if (!en.getKey().perRifle) p.set(en.getKey(), en.getValue()[0]);
                try {
                    a.toast(kits.saveEdited(kit, null, p, false));
                } catch (IOException e) {
                    a.toast(e.getMessage());
                }
            }
        });
    }

    // ================================================================ writing a kit

    /** The kit replaces the characters in the memory of each chosen rifle, in the kit's order. */
    private void writeKit(final Kits.Kit kit) {
        if (kit.presets.isEmpty()) { a.toast("Комплект пуст"); return; }
        new AlertDialog.Builder(a).setTitle("Записать комплект «" + kit.name + "»?")
                .setMessage(kit.presets.size() + " " + presetsWord(kit.presets.size()) + " запишутся в память персонажей автомата под номерами 1–"
                        + kit.presets.size() + ". Персонажи, которые были в автомате, заменятся. Текущие настройки автомата не меняются.")
                .setPositiveButton("Выбрать автоматы", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        a.pickRifles("Комплект «" + kit.name + "»", "Записать", new RifleActivity.PickAction() {
                            public void run(List<RifleActivity.Rifle> sel, Dialog dlg) {
                                final List<Kits.Preset> ps = new ArrayList<Kits.Preset>(kit.presets);
                                a.runBatch("Запись комплекта", sel, new RifleActivity.Op() {
                                    public String run(final RifleActivity.Rifle r, Link l) throws IOException {
                                        List<String> names = new ArrayList<String>();
                                        List<List<int[]>> pairs = new ArrayList<List<int[]>>();
                                        for (Kits.Preset p : ps) {
                                            names.add(p.name);
                                            pairs.add(Kits.pairs(p, l));
                                        }
                                        l.writeCharacters(names, pairs, new Link.PageListener() {
                                            public void onPage(int page, int total) { a.setStatus(r, "персонаж " + page + " из " + total, 3); }
                                        });
                                        return "комплект «" + kit.name + "» (" + ps.size() + ")";
                                    }
                                }, true, null);
                            }
                        });
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    // ================================================================ kits to and from another phone

    /** Kits as a file to save or send; on the other phone «Загрузить комплекты из файла» or «Открыть с помощью». */
    private void exportKits(List<Kits.Kit> ks, String what) {
        try {
            String date = new java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(new java.util.Date());
            String name = ("Комплекты пресетов (" + what + ") " + date).replaceAll("[\\/:*?\"<>|]", "_") + ".json";
            java.io.File f = new java.io.File(ru.ltclub.common.ExportProvider.dir(a), name);
            Files.writeAtomic(f, Kits.exportFile(ks));
            a.shareFile(f, "Комплекты пресетов");
        } catch (IOException e) {
            failed(e);
        }
    }

    /** A file of kits from another phone: what it holds, and what happens to kits of the same names here. */
    void openKitsFile(Uri uri) {
        final List<Kits.Kit> in;
        try {
            in = Kits.parseFile(new String(a.readUri(uri), "UTF-8"));
        } catch (Exception e) {
            a.message("Комплекты не загрузить", e.getMessage() != null ? e.getMessage() : e.toString());
            return;
        }
        int same = 0;
        StringBuilder sb = new StringBuilder();
        for (Kits.Kit k : in) {
            boolean here = kits.byName(k.name) != null;
            if (here) same++;
            sb.append("• ").append(k.name).append(" — пресетов: ").append(k.presets.size()).append(here ? " (такой уже есть)" : "").append("\n");
        }
        sb.append("\nОстальные комплекты этого телефона не изменятся.");
        if (same > 0) sb.append(" Комплекты с теми же названиями можно заменить содержимым файла или добавить рядом копиями.");
        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle("Комплекты из файла: " + in.size()).setMessage(sb.toString());
        if (same == 0) {
            b.setPositiveButton("Добавить", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { addFromFile(in, false); }
            });
        } else {
            b.setPositiveButton("Заменить", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { addFromFile(in, true); }
            }).setNeutralButton("Добавить копиями", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { addFromFile(in, false); }
            });
        }
        b.setNegativeButton("Отмена", null).show();
    }

    private void addFromFile(List<Kits.Kit> in, boolean replace) {
        try { done(kits.addFromFile(in, replace)); } catch (IOException e) { failed(e); }
    }

    // ================================================================ import of the PC program's files

    private void importFiles() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            a.startActivityForResult(Intent.createChooser(i, "Файлы .preset программы для ПК"), REQ_IMPORT);
        } catch (Exception e) {
            a.toast("Нет приложения для выбора файлов");
        }
    }

    void onImport(Intent data) {
        List<Uri> uris = new ArrayList<Uri>();
        ClipData cd = data.getClipData();
        if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        final List<PcImport.Result> rs = new ArrayList<PcImport.Result>();
        List<String> bad = new ArrayList<String>(), notes = new ArrayList<String>();
        for (Uri u : uris) {
            try {
                InputStream in = a.getContentResolver().openInputStream(u);
                try {
                    PcImport.Result r = PcImport.parse(new String(Files.read(in), "UTF-8"));
                    if (r.name.startsWith("%")) r.name = "Пресет ПК " + (r.order > 0 ? r.order : rs.size() + 1);
                    rs.add(r);
                    if (!r.skipped.isEmpty()) notes.add(r.name + ": не перенесено — " + android.text.TextUtils.join(", ", r.skipped));
                } finally {
                    in.close();
                }
            } catch (Exception e) {
                bad.add(u.getLastPathSegment() + " — " + e.getMessage());
            }
        }
        final Kits.Kit kit = kits.current();
        final List<Kits.Preset> ps = toPresets(rs);
        if (ps.isEmpty()) {
            a.message("Импорт", "Не удалось прочитать ни одного пресета." + (bad.isEmpty() ? "" : "\n\n" + android.text.TextUtils.join("\n", bad)));
            return;
        }
        int replace = 0;
        StringBuilder sb = new StringBuilder();
        for (Kits.Preset p : ps) {
            boolean rep = kit.find(p.name) != null;
            if (rep) replace++;
            sb.append("• ").append(p.name).append(" — ").append(changesShort(p)).append(rep ? " (заменит)" : "").append("\n");
        }
        if (!notes.isEmpty()) sb.append("\n").append(android.text.TextUtils.join("\n", notes)).append("\n");
        if (!bad.isEmpty()) sb.append("\nНе прочитаны:\n").append(android.text.TextUtils.join("\n", bad)).append("\n");
        if (kit.presets.size() - replace + ps.size() > Proto.CHAR_MAX) sb.append("\n⚠ Больше ").append(Proto.CHAR_MAX).append(" — лишние не добавятся.");
        new AlertDialog.Builder(a).setTitle("Добавить в «" + kit.name + "»: " + ps.size())
                .setMessage(sb.toString().trim())
                .setPositiveButton("Добавить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try { done(kits.copyTo(ps, kit)); } catch (IOException e) { failed(e); }
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    // ================================================================ small dialogs

    interface Named {
        void run(String name);
    }

    private void askName(String title, String value, final Named then) {
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setText(value);
        e.setSelectAllOnFocus(true);
        new AlertDialog.Builder(a).setTitle(title).setView(padded(e))
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        if (n.length() == 0) { a.toast("Введите название"); return; }
                        then.run(n);
                    }
                }).setNegativeButton("Отмена", null).show();
    }
}
