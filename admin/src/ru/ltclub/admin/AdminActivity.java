package ru.ltclub.admin;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import ru.ltclub.common.*;

/**
 * "Лазертаг Админ" — the technical admin's app: the park of rifles (characteristics, serial numbers,
 * firmware), presets with every parameter, and sounds. Rarely used, so kept apart from the instructor's
 * statistics app; ordinary settings and firmware stay in the official LaserWar app.
 */
public class AdminActivity extends RifleActivity {

    static final int S_CONFIG = 0, S_PRESETS = 1, S_SOUNDS = 2;

    private SoundsPage sounds;

    SoundsPage sounds() {
        if (sounds == null) sounds = new SoundsPage(this);
        return sounds;
    }
    KitsPage kits;

    @Override
    protected void onCreate(Bundle b) {
        // the character's sound is chosen by the names of the sound slots
        String[] snd = Proto.P_CHAR_SOUND.options;
        for (int i = 1; i < snd.length && i <= SoundLib.SLOT_NAMES.length; i++) snd[i] = i + ". " + SoundLib.SLOT_NAMES[i - 1];
        kits = new KitsPage(this);
        super.onCreate(b);
        if (b == null) openShared(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        openShared(i);
    }

    /** A file of kits opened with the app from elsewhere (Telegram, a file manager). */
    private void openShared(Intent i) {
        Uri uri = sharedUri(i);
        if (uri == null) return;
        show(S_PRESETS);
        kits.openKitsFile(uri);
    }

    @Override
    protected int[] menuIcons() {
        return new int[]{Widgets.I_SLIDERS, Widgets.I_CLIP, Widgets.I_NOTE};
    }

    @Override
    protected int[] menuSections() {
        return new int[]{S_CONFIG, S_PRESETS, S_SOUNDS};
    }

    @Override
    protected int firstSection() {
        return S_PRESETS;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == SoundsPage.REQ_FILE) {
            if (res == RESULT_OK && data != null && sounds != null) sounds.onFile(data.getData());
            return;
        }
        if (req == KitsPage.REQ_IMPORT) {
            if (res == RESULT_OK && data != null) kits.onImport(data);
            return;
        }
        if (req == KitsPage.REQ_KITS_FILE) {
            if (res == RESULT_OK && data != null && data.getData() != null) kits.openKitsFile(data.getData());
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == SoundsPage.REQ_MIC) {
            if (sounds != null) sounds.onMicPermission(res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED);
            return;
        }
        super.onRequestPermissionsResult(code, perms, res);
    }

    @Override
    public void onBackPressed() {
        if (busy) { toast("Идёт работа с автоматами — дождитесь окончания"); return; }
        super.onBackPressed();
    }

    @Override
    protected void show(int sec) {
        if (!enter(sec)) return;
        if (sec == S_CONFIG) buildConfig();
        else if (sec == S_PRESETS) kits.build();
        else if (sec == S_SOUNDS) {
            sounds().build();
        }
    }

    /**
     * Rifles found nearby: identity (ID, team, weapon), main characteristics and hardware info.
     * Modes (friendly fire, auto start, auto reload) and everything else are changed in the editor —
     * per rifle (pencil) or for all checked rifles ("Пресет для всех").
     */
    private static final String[] CONFIG_HEAD = {"", "ID", "Цвет", "Оружие", "Урон", "Здоровье", "Патроны",
            "Выстр/мин", "Режим огня", "Серийный №", "Прошивка", "", ""};

    private static final float[] CONFIG_W = {36, -0.7f, -0.7f, -2.4f, -0.8f, -1f, -1f, -1.1f, -1.2f, -1.5f, -1.1f, 38, 38};

    private final Place riflesPlace = new Place();

    private void buildConfig() {
        TextView find = Widgets.orange(this, "Найти", new View.OnClickListener() {
            public void onClick(View v) { startDiscovery(true, null); }
        });
        TextView forAll = Widgets.orange(this, "Пресет для всех", new View.OnClickListener() {
            public void onClick(View x) {
                List<Rifle> sel = selected();
                if (sel.isEmpty()) { toast(rifles.isEmpty() ? "Сначала найдите автоматы" : "Отметьте автоматы"); return; }
                editRifles(sel);
            }
        });
        LinearLayout extra = Ui.hbox(this);
        extra.addView(find);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Ui.dp(this, 8);
        extra.addView(forAll, gap);
        TextView write = Widgets.green(this, "Записать", new View.OnClickListener() {
            public void onClick(View v) { writeConfig(); }
        });
        LinearLayout v = page("Конфигурирование", null, write, extra);
        progressView = Widgets.label(this, "", 13, Widgets.ORANGE);
        progressView.setVisibility(View.GONE);
        v.addView(progressView);

        final float[] w = CONFIG_W;
        LinearLayout head = Ui.hbox(this);
        head.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        final Widgets.CheckCircle all = new Widgets.CheckCircle(this);
        all.setChecked(true);
        all.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                boolean c = !all.isChecked();
                all.setChecked(c);
                for (Rifle r : rifles) r.checked = c;
                notifyRifles();
            }
        });
        head.addView(inCell(all, w[0], 24));
        for (int k = 1; k < CONFIG_HEAD.length; k++) head.addView(headerCell(CONFIG_HEAD[k], w[k]));
        v.addView(head, Ui.matchWrap());
        final ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
        lv.setDividerHeight(1);
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return rifles.size(); }
            public Object getItem(int i) { return rifles.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View cv, ViewGroup parent) { return configRow(rifles.get(pos), w); }
        };
        lv.setAdapter(ad);
        riflesPlace.keep(lv, "rifles");
        final TextView empty = Widgets.label(this, "Нажмите «Найти». Автоматы должны быть включены и не подключены к повязке — "
                + "приложение найдёт их без сопряжения и прочитает настройки.", 13, Ui.MUTED);
        empty.setPadding(0, Ui.dp(this, 8), 0, 0);
        v.addView(empty);
        v.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        riflesChanged = new Runnable() {
            public void run() {
                ad.notifyDataSetChanged();
                empty.setVisibility(rifles.isEmpty() ? View.VISIBLE : View.GONE);
            }
        };
        riflesChanged.run();
    }

    /** Value of a parameter for the table: edited values in orange, unknown (not read yet) as a dash. */
    private TextView paramCell(Rifle r, String text, float w, Proto.Param... ps) {
        boolean known = false, edited = false;
        for (Proto.Param p : ps) {
            if (r.vals.containsKey(p) || r.edits.containsKey(p)) known = true;
            if (r.edits.containsKey(p)) edited = true;
        }
        return cell(known ? text : "—", w, edited ? Widgets.ORANGE : known ? Ui.FG : Ui.MUTED);
    }

    private View configRow(final Rifle r, float[] w) {
        LinearLayout row = Ui.hbox(this);
        row.setBackgroundColor(Widgets.ROW);
        row.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 3));
        final Widgets.CheckCircle cb = new Widgets.CheckCircle(this);
        cb.setChecked(r.checked);
        cb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { r.checked = !r.checked; cb.setChecked(r.checked); }
        });
        row.addView(inCell(cb, w[0], 24));
        TextView id = cell(r.id() >= 0 ? String.valueOf(r.id()) : "?", w[1],
                r.edits.containsKey(Proto.P_ID) ? Widgets.ORANGE : duplicate(r) ? Ui.ERR : Ui.FG);
        id.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { changeId(r); }
        });
        row.addView(id);
        View df = inCell(teamDot(r.team(), 18), w[2], 18);
        df.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { chooseTeam(r); }
        });
        row.addView(df);

        LinearLayout wcol = Ui.vbox(this);
        wcol.setGravity(Gravity.CENTER);
        wcol.addView(cell(Proto.weaponName(r.weapon()), -1, r.edits.containsKey(Proto.P_TYPE) ? Widgets.ORANGE : Ui.FG),
                Ui.matchWrap());
        String st = r.edits.isEmpty() ? r.status : "изменено, не записано";
        int sc = !r.edits.isEmpty() ? Widgets.ORANGE : r.kind == 1 ? Ui.OK : r.kind == 2 ? Ui.ERR : Ui.MUTED;
        if (st.length() > 0) {
            Widgets.Fit stv = Widgets.fit(this, st, 11, sc, false);
            wcol.addView(stv, Ui.matchWrap());
        }
        wcol.setLayoutParams(col(w[3], 0));
        row.addView(wcol);

        row.addView(paramCell(r, Proto.P_DAMAGE.format(r.get(Proto.P_DAMAGE, -1)), w[4], Proto.P_DAMAGE));
        row.addView(paramCell(r, String.valueOf(r.get(Proto.P_HEALTH, 0)), w[5], Proto.P_HEALTH));
        row.addView(paramCell(r, r.get(Proto.P_MAG_CAP, 0) + "×" + r.get(Proto.P_MAGS, 0), w[6], Proto.P_MAG_CAP, Proto.P_MAGS));
        row.addView(paramCell(r, String.valueOf(r.get(Proto.P_FIRE_RATE, 0)), w[7], Proto.P_FIRE_RATE));
        row.addView(paramCell(r, burstShort(r.get(Proto.P_BURST, 0)), w[8], Proto.P_BURST));
        row.addView(cell(r.serial >= 0 ? String.valueOf(r.serial) : "—", w[9], r.serial >= 0 ? Ui.FG2 : Ui.MUTED));
        row.addView(cell(r.fw.length() > 0 ? r.fw : "—", w[10], r.fw.length() > 0 ? Ui.FG2 : Ui.MUTED));

        row.addView(iconCell(Widgets.I_PENCIL, w[11], new View.OnClickListener() {
            public void onClick(View x) { editRifles(one(r)); }
        }));
        row.addView(iconCell(Widgets.I_SUN, w[12], new View.OnClickListener() {
            public void onClick(View x) {
                runBatch("Отклик", one(r), new Op() {
                    public String run(Rifle q, Link l) throws IOException { l.demo(); return "сигнал подан"; }
                }, false, null);
            }
        }));
        return row;
    }

    private void chooseTeam(final Rifle r) {
        new AlertDialog.Builder(this).setTitle("Цвет команды · " + r.title()).setItems(Proto.TEAM_NAMES, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                r.edit(Proto.P_TEAM, which);
                notifyRifles();
            }
        }).show();
    }

    private void changeId(final Rifle r) {
        final EditText e = Ui.number(this, Math.max(r.id(), 1));
        new AlertDialog.Builder(this).setTitle("Новый ID").setView(e)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int v;
                        try { v = Integer.parseInt(e.getText().toString().trim()); } catch (Exception ex) { toast("Введите число"); return; }
                        if (v < 0 || v > 125) { toast("ID должен быть от 0 до 125"); return; }
                        for (Rifle o : rifles) if (o != r && o.id() == v) toast("Внимание: ID " + v + " уже есть у другого автомата");
                        r.edit(Proto.P_ID, v);
                        notifyRifles();
                        toast("Нажмите «Записать», чтобы сохранить в автомат");
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    // ================================================================ PRESETS page (kits) — see KitsPage

    /**
     * Writes a preset into the rifles now, as their current settings: only the parameters the preset changes
     * (a full preset — all of them), never the ID. Then "settings done", as the official app.
     */
    void writePreset(final Kits.Preset pr) {
        pickRifles("Записать «" + pr.name + "» сейчас", "Записать", new PickAction() {
            public void run(List<Rifle> sel, Dialog dlg) {
                runBatch("Запись пресета", sel, new Op() {
                    public String run(Rifle r, Link l) throws IOException {
                        int n = 0, skipped = 0;
                        for (Proto.Param p : Proto.PARAMS) {
                            if (p == Proto.P_ID || !pr.uses(p)) continue;
                            int v = pr.get(p);
                            if (!l.writeParam(p, v)) { skipped++; continue; }
                            r.vals.put(p, v);
                            n++;
                        }
                        l.finishConfig();
                        final Rifle fr = r;
                        ui.post(new Runnable() {
                            public void run() {
                                for (Proto.Param p : Proto.PARAMS) if (pr.uses(p)) fr.edits.remove(p);
                                notifyRifles();
                            }
                        });
                        remember(r);
                        return "записан «" + pr.name + "» (" + n + " парам.)" + (skipped > 0 ? ", " + skipped + " нет в прошивке" : "");
                    }
                }, true, null);
            }
        });
    }

    // ================================================================ settings editor (rifles and presets)

    /**
     * Settings editor, like the official app: one rifle (pencil) or a preset for all checked rifles.
     * With several rifles only parameters actually changed here are written, the rest stay as each rifle has
     * them. A saved preset can be loaded into the editor, and the current values saved as a new preset.
     */
    private void editRifles(final List<Rifle> targets) {
        final Rifle base = targets.get(0);
        final boolean many = targets.size() > 1;
        final Map<Proto.Param, int[]> values = new LinkedHashMap<Proto.Param, int[]>();
        final Map<Proto.Param, Integer> initial = new HashMap<Proto.Param, Integer>();
        for (Proto.Param p : Proto.PARAMS) {
            if (p == Proto.P_ID) continue;
            values.put(p, new int[]{base.get(p, p.def)});
            initial.put(p, base.get(p, p.def));
        }
        StringBuilder info = new StringBuilder();
        if (many) {
            info.append("Изменённые здесь параметры запишутся всем отмеченным автоматам. Остальные останутся как есть.");
        } else {
            info.append(Proto.weaponName(base.weapon()));
            if (base.serial >= 0) info.append("\nСерийный № ").append(base.serial);
            if (base.fw.length() > 0) info.append("\nПрошивка ").append(base.fw);
        }
        if (!base.fullRead) info.append("\n\n⚠ Настройки ещё не прочитаны — показаны значения по умолчанию. Нажмите «Найти».");

        final Dialog dlg = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        final LinearLayout list = Ui.vbox(this);
        LinearLayout left = editorShell(dlg, many ? "Пресет для " + targets.size() + " автоматов" : base.title(), info.toString(), list);
        left.addView(sideButton("Из пресета", new View.OnClickListener() {
            public void onClick(View x) {
                kits.choosePreset("Загрузить пресет", new KitsPage.Chosen() {
                    public void run(Kits.Preset pr) {
                        for (Map.Entry<Proto.Param, int[]> en : values.entrySet())
                            if (pr.uses(en.getKey())) en.getValue()[0] = pr.get(en.getKey());
                        fillSettings(list, values, true, null);
                        toast("Загружен «" + pr.name + "»" + " (меняет " + pr.changes() + " парам.)" + ". Нажмите «Готово», затем «Записать»");
                    }
                });
            }
        }));
        left.addView(sideButton("Сохранить как пресет", new View.OnClickListener() {
            public void onClick(View x) { kits.saveAsPreset(values); }
        }));
        fillSettings(list, values, true, null);
        addEditorButtons(dlg, "Готово", new Runnable() {
            public void run() {
                int changed = 0;
                for (Map.Entry<Proto.Param, int[]> en : values.entrySet()) {
                    Proto.Param p = en.getKey();
                    int v = en.getValue()[0];
                    if (!many) {
                        base.edit(p, v);
                    } else if (v != initial.get(p)) {
                        for (Rifle r : targets) r.edit(p, v);
                        changed++;
                    }
                }
                dlg.dismiss();
                notifyRifles();
                if (many) toast(changed == 0 ? "Ничего не изменено" : "Изменено параметров: " + changed + ". Нажмите «Записать»");
                else if (!base.edits.isEmpty()) toast("Нажмите «Записать», чтобы сохранить в автомат");
            }
        });
        dlg.show();
    }

    /** Full-screen editor frame: left column (title, info, side buttons), right — scrolling list of settings. */
    LinearLayout editorShell(Dialog dlg, String title, String info, LinearLayout list) {
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        return editorFrame(dlg, title, info, sv);
    }

    /** The same frame with a view that scrolls by itself on the right (a ListView). */
    LinearLayout editorFrame(Dialog dlg, String title, String info, View body) {
        LinearLayout root = Ui.hbox(this);
        root.setGravity(Gravity.TOP);
        root.setBackgroundColor(0xFF23292D);
        root.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        LinearLayout left = Ui.vbox(this);
        left.setPadding(0, 0, Ui.dp(this, 12), 0);
        left.addView(Widgets.caps(this, title, 15, Ui.FG));
        TextView it = Widgets.label(this, info, 13, Ui.FG2);
        it.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        left.addView(it);
        root.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 180), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout right = Ui.vbox(this);
        LinearLayout btns = Ui.hbox(this);
        btns.setGravity(Gravity.END);
        btns.setTag("buttons");
        right.addView(btns, Ui.matchWrap());
        right.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        dlg.setContentView(root);
        return left;
    }

    void addEditorButtons(final Dialog dlg, String ok, final Runnable onOk) {
        LinearLayout btns = (LinearLayout) dlg.getWindow().getDecorView().findViewWithTag("buttons");
        btns.addView(Widgets.button(this, "Отмена", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { dlg.dismiss(); }
        }));
        btns.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        btns.addView(Widgets.orange(this, ok, new View.OnClickListener() {
            public void onClick(View x) { onOk.run(); }
        }));
    }

    View sideButton(String text, View.OnClickListener l) {
        TextView b = Widgets.button(this, text, Widgets.ROW_LINE, Widgets.CIRCLE, l);
        Ui.size(b, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 6);
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * All settings in sections. withTeam=false leaves out the team. used != null — preset editor: every
     * parameter has a check circle; a preset changes only the checked ones, the rest stay as the rifle has them.
     */
    void fillSettings(LinearLayout list, Map<Proto.Param, int[]> values, boolean withTeam, Map<Proto.Param, boolean[]> used) {
        list.removeAllViews();
        String group = null;
        for (Map.Entry<Proto.Param, int[]> en : values.entrySet()) {
            Proto.Param p = en.getKey();
            if (p == Proto.P_ID || (p.perRifle && !withTeam)) continue;
            if (!p.group.equals(group)) {
                group = p.group;
                TextView gh = Widgets.caps(this, group, 13, Widgets.ORANGE);
                gh.setPadding(0, Ui.dp(this, list.getChildCount() == 0 ? 4 : 14), 0, Ui.dp(this, 2));
                list.addView(gh);
            }
            list.addView(paramEditor(p, en.getValue(), used == null ? null : used.get(p)));
        }
    }

    /**
     * One parameter: the control matches the parameter kind (toggle, choice, weapon, team, slider).
     * With a used flag the title gets a check circle; unchecked hides the control.
     */
    private View paramEditor(final Proto.Param p, final int[] val, final boolean[] used) {
        final LinearLayout box = Ui.vbox(this);
        box.setPadding(0, Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        final TextView title = Widgets.label(this, p.titleWithUnit(), 14, Ui.FG);
        final boolean inline = p.kind == Proto.K_TOGGLE || (p.kind == Proto.K_CHOICE && p.options.length > 4);
        final LinearLayout line = Ui.hbox(this);
        LinearLayout tcol = Ui.vbox(this);
        tcol.addView(title);
        if (p.hint.length() > 0) tcol.addView(Widgets.label(this, p.hint, 11, Ui.MUTED));
        line.addView(tcol, Ui.weight(1));
        box.addView(line, Ui.matchWrap());
        addControl(p, val, box, line, inline);
        if (used == null) return box;

        final View control = inline ? line.getChildAt(line.getChildCount() - 1) : box.getChildAt(box.getChildCount() - 1);
        final Widgets.CheckCircle cc = new Widgets.CheckCircle(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24));
        lp.rightMargin = Ui.dp(this, 10);
        lp.gravity = Gravity.CENTER_VERTICAL;
        line.addView(cc, 0, lp);
        final Runnable paint = new Runnable() {
            public void run() {
                cc.setChecked(used[0]);
                title.setTextColor(used[0] ? Ui.FG : Ui.MUTED);
                control.setVisibility(used[0] ? View.VISIBLE : inline ? View.INVISIBLE : View.GONE);
            }
        };
        View.OnClickListener flip = new View.OnClickListener() {
            public void onClick(View x) { used[0] = !used[0]; paint.run(); }
        };
        cc.setOnClickListener(flip);
        tcol.setOnClickListener(flip);
        paint.run();
        return box;
    }

    private void addControl(final Proto.Param p, final int[] val, LinearLayout box, LinearLayout line, boolean inline) {
        switch (p.kind) {
            case Proto.K_TOGGLE: {
                final Widgets.Toggle t = new Widgets.Toggle(this);
                t.setOn(val[0] != 0);
                t.onChange = new Runnable() {
                    public void run() { val[0] = t.isOn() ? p.on : 0; }
                };
                line.addView(t, new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 28)));
                return;
            }
            case Proto.K_TEAM: {
                LinearLayout row = Ui.hbox(this);
                final List<TextView> chips = new ArrayList<TextView>();
                for (int t = 0; t < 4; t++) {
                    final int team = t;
                    final TextView c = Widgets.caps(this, Proto.TEAM_NAMES[t], 13, Ui.FG);
                    c.setGravity(Gravity.CENTER);
                    c.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
                    c.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View x) { val[0] = team; paintTeamChips(chips, val[0]); }
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                    lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), 0);
                    row.addView(c, lp);
                    chips.add(c);
                }
                paintTeamChips(chips, val[0]);
                box.addView(row, Ui.matchWrap());
                return;
            }
            case Proto.K_WEAPON:
                box.addView(weaponPicker(val), Ui.matchWrap());
                return;
            case Proto.K_CHOICE:
                if (inline) {
                    final TextView sel = Widgets.orange(this, p.format(val[0]), null);
                    Ui.size(sel, 13);
                    sel.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View x) {
                            if (p == Proto.P_CHAR_SOUND) {
                                // the character's sound: listen to each before choosing
                                sounds().pickSlot(new SoundsPage.ItemChosen() {
                                    public void run(SoundsPage.Item it) {
                                        val[0] = it.value;
                                        sel.setText(p.format(val[0]).toUpperCase());
                                    }
                                });
                                return;
                            }
                            new AlertDialog.Builder(AdminActivity.this).setTitle(p.title).setItems(p.options, new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int which) {
                                    val[0] = p.min + which;
                                    sel.setText(p.format(val[0]).toUpperCase());
                                }
                            }).show();
                        }
                    });
                    line.addView(sel);
                } else {
                    box.addView(segmented(p, val), Ui.matchWrap());
                }
                return;
            default:
                box.addView(slider(p, val), Ui.matchWrap());
        }
    }

    /** Two to four options side by side, the chosen one filled (reload type, IR sensor, vibration). */
    private View segmented(final Proto.Param p, final int[] val) {
        LinearLayout row = Ui.hbox(this);
        final List<TextView> segs = new ArrayList<TextView>();
        for (int i = 0; i < p.options.length; i++) {
            final int v = p.min + i;
            final Widgets.Fit c = Widgets.fit(this, p.options[i], 12, Ui.FG, true);
            c.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { val[0] = v; paintSegments(segs, val[0] - p.min); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(i == 0 ? 0 : Ui.dp(this, 3), Ui.dp(this, 4), 0, 0);
            row.addView(c, lp);
            segs.add(c);
        }
        paintSegments(segs, val[0] - p.min);
        return row;
    }

    private void paintSegments(List<TextView> segs, int sel) {
        for (int i = 0; i < segs.size(); i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(this, 4));
            g.setColor(i == sel ? Widgets.ORANGE : 0x00000000);
            g.setStroke(Ui.dp(this, 1), i == sel ? Widgets.ORANGE : Ui.MUTED);
            segs.get(i).setBackground(g);
        }
    }

    /** Weapon type: arrows or a swipe over the name, like the official gallery. */
    private View weaponPicker(final int[] val) {
        LinearLayout row = Ui.hbox(this);
        final TextView name = Widgets.caps(this, Proto.weaponName(val[0]), 15, Ui.FG);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Widgets.ROW);
        bg.setCornerRadius(Ui.dp(this, 4));
        name.setBackground(bg);
        final int n = Proto.WEAPON_TYPES.length;
        final Runnable prev = new Runnable() {
            public void run() { val[0] = (Math.max(0, Math.min(n - 1, val[0])) - 1 + n) % n; name.setText(Proto.weaponName(val[0]).toUpperCase()); }
        };
        final Runnable next = new Runnable() {
            public void run() { val[0] = (Math.max(0, Math.min(n - 1, val[0])) + 1) % n; name.setText(Proto.weaponName(val[0]).toUpperCase()); }
        };
        TextView l = Widgets.orange(this, "‹", new View.OnClickListener() {
            public void onClick(View x) { prev.run(); }
        });
        TextView r = Widgets.orange(this, "›", new View.OnClickListener() {
            public void onClick(View x) { next.run(); }
        });
        final android.view.GestureDetector gd = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            public boolean onDown(android.view.MotionEvent e) { return true; }
            public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                if (Math.abs(vx) < Math.abs(vy)) return false;
                if (vx < 0) next.run(); else prev.run();
                return true;
            }
        });
        name.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) { return gd.onTouchEvent(e); }
        });
        row.addView(l, new LinearLayout.LayoutParams(Ui.dp(this, 44), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), 0);
        row.addView(name, lp);
        row.addView(r, new LinearLayout.LayoutParams(Ui.dp(this, 44), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Slider with a value badge and a labelled scale ("Выкл.", seconds, %, "Одиночный … Автомат"). */
    private View slider(final Proto.Param p, final int[] val) {
        LinearLayout box = Ui.vbox(this);
        LinearLayout row = Ui.hbox(this);
        final int lo = p.lo(), hi = p.hi(), step = p.kind == Proto.K_DAMAGE ? 1 : Math.max(1, p.step);
        final TextView badge = new TextView(this);
        badge.setTextColor(0xFFFFFFFF);
        Ui.size(badge, 14);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Widgets.ORANGE);
        bg.setCornerRadius(Ui.dp(this, 4));
        badge.setBackground(bg);
        badge.setText(p.format(clamp(val[0], lo, hi)));
        final SeekBar sb = new SeekBar(this);
        badge.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { typeValue(p, val, badge, sb); }
        });
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 28)));
        sb.setMax((hi - lo) / step);
        sb.setProgress((clamp(val[0], lo, hi) - lo) / step);
        sb.setProgressTintList(ColorStateList.valueOf(Widgets.ORANGE));
        sb.setThumbTintList(ColorStateList.valueOf(Widgets.ORANGE));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0xFFFFFFFF));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean user) {
                if (!user) return;
                val[0] = Math.min(hi, lo + progress * step);
                badge.setText(p.format(val[0]));
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        row.addView(sb, Ui.weight(1));
        box.addView(row, Ui.matchWrap());
        // scale: every value for short ranges, otherwise six evenly spaced points snapped to the step
        LinearLayout scale = Ui.hbox(this);
        scale.setPadding(Ui.dp(this, 84), 0, Ui.dp(this, 4), 0);
        int steps = (hi - lo) / step;
        int ticks = Math.min(steps, 5);
        for (int i = 0; i <= ticks; i++) {
            int v = i == ticks ? hi : lo + Math.round((float) steps * i / ticks) * step;
            TextView t = Widgets.label(this, p.format(v), 11, Ui.MUTED);
            t.setSingleLine(true);
            t.setGravity(i == 0 ? Gravity.START : i == ticks ? Gravity.END : Gravity.CENTER);
            scale.addView(t, Ui.weight(1));
        }
        box.addView(scale, Ui.matchWrap());
        return box;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Exact value by typing, in the units the instructor sees (seconds, %, damage points). */
    private void typeValue(final Proto.Param p, final int[] val, final TextView badge, final SeekBar sb) {
        if (p.kind == Proto.K_DAMAGE) {
            String[] items = new String[16];
            for (int i = 0; i < 16; i++) items[i] = String.valueOf(Proto.DAMAGE[i]);
            new AlertDialog.Builder(this).setTitle(p.title).setItems(items, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    val[0] = which;
                    badge.setText(p.format(which));
                    sb.setProgress(which);
                }
            }).show();
            return;
        }
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | (p.div > 1 ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        e.setText(p.div > 1 ? p.format(val[0]) : String.valueOf(val[0] * p.mul));
        e.setSelectAllOnFocus(true);
        String range = p.div > 1 ? p.format(p.min) + "…" + p.format(p.max)
                : (p.min * p.mul) + "…" + (p.max * p.mul);
        String offs = p.labels.isEmpty() ? "" : " · " + android.text.TextUtils.join(", ", offLabels(p));
        new AlertDialog.Builder(this).setTitle(p.titleWithUnit() + " (" + range + offs + ")").setView(e)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            String t = e.getText().toString().trim().replace(',', '.');
                            int v = p.div > 1 ? (int) Math.round(Double.parseDouble(t) * p.div) : Math.round(Float.parseFloat(t) / p.mul);
                            int step = Math.max(1, p.step);
                            v = clamp(p.min + Math.round((float) (v - p.min) / step) * step, p.min, p.max);
                            val[0] = v;
                            badge.setText(p.format(v));
                            sb.setProgress((v - p.min) / step);
                        } catch (Exception ignored) {
                            toast("Введите число");
                        }
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private static List<String> offLabels(Proto.Param p) {
        List<String> l = new ArrayList<String>();
        for (Map.Entry<Integer, String> en : p.labels.entrySet()) l.add(en.getValue() + " = " + en.getKey() * p.mul);
        return l;
    }

    private void writeConfig() {
        if (busy) return;
        final List<Rifle> todo = new ArrayList<Rifle>();
        for (Rifle r : selected()) if (!r.edits.isEmpty()) todo.add(r);
        if (todo.isEmpty()) {
            toast(rifles.isEmpty() ? "Сначала найдите автоматы" : "Нет изменений у отмеченных автоматов");
            return;
        }
        int nParams = 0;
        for (Rifle r : todo) nParams += r.edits.size();
        new AlertDialog.Builder(this).setTitle("Записать настройки?")
                .setMessage("Автоматов: " + todo.size() + ", изменений: " + nParams + ".\nМеняются только изменённые параметры.")
                .setPositiveButton("Записать", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        runBatch("Запись настроек", todo, new Op() {
                            public String run(Rifle r, Link l) throws IOException {
                                Map<Proto.Param, Integer> ed = new LinkedHashMap<Proto.Param, Integer>(r.edits);
                                int skipped = 0;
                                for (Map.Entry<Proto.Param, Integer> en : ed.entrySet())
                                    if (!l.writeParam(en.getKey(), en.getValue())) skipped++;
                                l.finishConfig();
                                for (Map.Entry<Proto.Param, Integer> en : ed.entrySet())
                                    if (l.supports(en.getKey())) r.vals.put(en.getKey(), l.readParam(en.getKey()));
                                final java.util.Set<Proto.Param> done = ed.keySet();
                                final Rifle fr = r;
                                ui.post(new Runnable() {
                                    public void run() { fr.edits.keySet().removeAll(done); notifyRifles(); }
                                });
                                remember(r);
                                return "записано: " + (ed.size() - skipped) + (skipped > 0 ? ", " + skipped + " нет в прошивке" : "");
                            }
                        }, true, null);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    // ================================================================ pick dialog (statistics / clearing)
}
