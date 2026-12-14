package ru.ltclub.manager;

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
 * "Лазертаг Статистика" — the instructor's app: read statistics from rifles after the game, split it into
 * rounds, correct names and teams, export reports. Settings, presets and sounds live in the admin app.
 */
public class MainActivity extends RifleActivity {

    private Store store;

    static final int S_STATS = 0, S_MORE = 1, S_GAME = 2, S_PLAYER = 3;

    @Override
    protected void onCreate(Bundle b) {
        store = new Store(this);
        Export.generator = "Лазертаг Статистика " + version();
        super.onCreate(b);
        if (b == null) openShared(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        openShared(i);
    }

    /** A JSON file opened with the app from elsewhere (Telegram, a file manager): "Открыть с помощью", "Поделиться". */
    private void openShared(Intent i) {
        Uri uri = sharedUri(i);
        if (uri != null) importFrom(uri);
    }

    @Override
    protected int[] menuIcons() {
        return new int[]{Widgets.I_PIE, Widgets.I_DOTS};
    }

    @Override
    protected int[] menuSections() {
        return new int[]{S_STATS, S_MORE};
    }

    @Override
    protected int firstSection() {
        return S_STATS;
    }

    @Override
    protected int menuOf(int sec) {
        return sec == S_GAME || sec == S_PLAYER ? S_STATS : sec;
    }

    @Override
    public void onBackPressed() {
        if (section == S_PLAYER) { showGame(currentGameId); return; }
        if (section == S_GAME) { show(S_STATS); return; }
        if (busy) { toast("Идёт работа с автоматами — дождитесь окончания"); return; }
        super.onBackPressed();
    }

    @Override
    protected void show(int sec) {
        if (!enter(sec)) return;
        if (sec == S_STATS) buildGames();
        else if (sec == S_MORE) buildMore();
    }

    /** Team colour; a player who changed team gets one dot per team, in the order he played for them. */
    private View teamsCell(Analysis.PlayerStats p, float w) {
        List<Integer> ts = p.teamsPlayed.size() > 1 ? p.teamsPlayed : java.util.Collections.singletonList(p.team);
        LinearLayout dots = Ui.hbox(this);
        dots.setGravity(Gravity.CENTER);
        int size = ts.size() > 1 ? 12 : 18;
        for (Integer t : ts) dots.addView(teamDot(t, size));
        dots.setLayoutParams(col(w, 34));
        return dots;
    }

    private String currentGameId;

    private Store.Game game;

    private Analysis.Result result;

    private int roundSel;

    private void buildGames() {
        TextView add = Widgets.green(this, "Добавить", new View.OnClickListener() {
            public void onClick(View v) { readInto(null); }
        });
        TextView file = Widgets.orange(this, "Открыть файл", new View.OnClickListener() {
            public void onClick(View v) { pickGameFile(); }
        });
        LinearLayout v = page("Статистика", null, add, file);
        final List<Store.Game> games = store.listGames();
        final float[] w = {-4f, -1.6f, -1.2f, -1f};
        LinearLayout head = Ui.hbox(this);
        head.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), 0, Ui.dp(this, 8));
        TextView hn = Widgets.caps(this, "Название игры", 11, Ui.FG2);
        head.addView(hn, col(w[0], 0));
        head.addView(headerCell("Дата игры", w[1]));
        head.addView(headerCell("Команды", w[2]));
        head.addView(headerCell("Игроков", w[3]));
        v.addView(head, Ui.matchWrap());
        if (games.isEmpty()) {
            TextView t = Widgets.label(this, "Пока нет ни одной игры. Нажмите «Добавить», чтобы считать статистику с автоматов, "
                    + "или «Открыть файл», чтобы открыть игру, считанную на другом телефоне (JSON полный, с логами автоматов).", 15, Ui.MUTED);
            t.setPadding(Ui.dp(this, 10), Ui.dp(this, 16), 0, 0);
            v.addView(t);
            return;
        }
        final SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
        lv.setDividerHeight(1);
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return games.size(); }
            public Object getItem(int i) { return games.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View c, ViewGroup p) {
                Store.Game g = games.get(i);
                LinearLayout row = Ui.hbox(MainActivity.this);
                row.setBackgroundColor(Widgets.ROW);
                row.setPadding(Ui.dp(MainActivity.this, 10), Ui.dp(MainActivity.this, 12), 0, Ui.dp(MainActivity.this, 12));
                TextView tn = Widgets.caps(MainActivity.this, g.title + (g.loadErrors.isEmpty() ? "" : "  ⚠"), 14, Ui.FG);
                tn.setSingleLine(true);
                tn.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(tn, col(w[0], 0));
                row.addView(cell(df.format(new Date(g.when())), w[1], g.startWall > 0 ? Ui.FG : Ui.MUTED));
                LinearLayout dots = Ui.hbox(MainActivity.this);
                dots.setGravity(Gravity.CENTER);
                for (Integer t : g.teams) dots.addView(teamDot(t, 16));
                dots.setLayoutParams(col(w[2], 0));
                row.addView(dots);
                row.addView(cell(String.valueOf(g.playersCount > 0 ? g.playersCount : g.rifles.size()), w[3], Ui.FG));
                return row;
            }
        });
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View view, int pos, long id) { roundSel = 0; showGame(games.get(pos).id); }
        });
        lv.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View view, int pos, long id) {
                gameMenu(games.get(pos));
                return true;
            }
        });
        gamesPlace.keep(lv, "games");
        v.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    /** Read statistics from selected rifles into a new game (gameId == null) or into an existing one. */
    private void readInto(final String gameId) {
        // rifles already in the game are marked; a new game is created on the first "Считать" and then reused,
        // so repeating failed rifles in the same window never makes a second game
        final Map<String, Long> already = new HashMap<String, Long>();
        final Store.Game[] holder = {null};
        if (gameId != null) {
            holder[0] = store.loadGame(gameId);
            if (holder[0] != null) for (Store.RifleRecord rr : holder[0].rifles.values()) already.put(rr.mac, rr.lastRead);
        }
        pickRifles(gameId == null ? "Новая игра" : "Добавить в игру", "Считать", new PickAction() {
            public void run(List<Rifle> sel, final Dialog dlg) {
                if (holder[0] == null) {
                    try {
                        holder[0] = store.createGame();
                    } catch (IOException e) {
                        message("Ошибка", "Не удалось создать игру: " + e.getMessage());
                        return;
                    }
                }
                final Store.Game g = holder[0];
                final List<Rifle> targets = new ArrayList<Rifle>(sel);
                runBatch("Считывание статистики", targets, new Op() {
                    public String run(final Rifle r, Link l) throws IOException {
                        readBasics(r, l);
                        setStatus(r, "читаю журнал…", 3);
                        byte[] log = l.readLog(new Link.PageListener() {
                            public void onPage(int page, int total) { setStatus(r, "читаю журнал… стр. " + (page + 1), 3); }
                        });
                        Store.RifleRecord rec = new Store.RifleRecord();
                        rec.mac = r.mac; rec.id = r.id(); rec.team = r.team();
                        int hp = r.get(Proto.P_HEALTH, 100);
                        rec.maxHp = hp > 0 ? hp : 100;
                        rec.damageIdx = r.get(Proto.P_DAMAGE, -1); rec.weapon = r.weapon();
                        rec.firmware = l.firmwareString(); rec.serial = l.serial;
                        Store.MergeResult m;
                        synchronized (store) { m = store.saveReading(g, rec, log); }
                        String res = (log.length / 6) + " событий";
                        final String mac = r.mac;
                        ui.post(new Runnable() { public void run() { already.put(mac, System.currentTimeMillis()); } });
                        if (m == Store.MergeResult.SAME) res += ", нового нет";
                        else if (m == Store.MergeResult.REPLACED) res += ", обновлено";
                        else if (m == Store.MergeResult.APPENDED) res += ", добавлено частью";
                        return res;
                    }
                }, false, new Runnable() {
                    public void run() {
                        int ok = 0, bad = 0;
                        for (Rifle r : targets) { if (r.kind == 1) ok++; else bad++; }
                        currentGameId = g.id;
                        if (ok > 0 && bad == 0) {
                            dlg.dismiss();
                            roundSel = 0;
                            showGame(g.id);
                        } else if (ok > 0) {
                            // read ones are done: leave only the failed ones selected for the next try
                            for (Rifle r : targets) if (r.kind == 1) r.checked = false;
                            notifyRifles();
                            toast("Считанное сохранено в «" + g.title + "». Неудачные остались отмечены — нажмите «Считать» ещё раз");
                        }
                    }
                });
            }
        }, already);
    }

    private void gameMenu(final Store.Game g) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout v = Ui.hbox(this);
        v.setBackgroundColor(0xFF41484D);
        v.setPadding(Ui.dp(this, 24), Ui.dp(this, 28), Ui.dp(this, 24), Ui.dp(this, 28));
        v.addView(bigAction(Widgets.I_PENCIL, "Переименовать", new View.OnClickListener() {
            public void onClick(View x) { d.dismiss(); renameGame(g.id); }
        }), Ui.weight(1));
        v.addView(bigAction(Widgets.I_TRASH, "Удалить", new View.OnClickListener() {
            public void onClick(View x) {
                d.dismiss();
                new AlertDialog.Builder(MainActivity.this).setTitle("Удалить «" + g.title + "»?")
                        .setMessage("Статистика этой игры будет удалена с телефона.")
                        .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface di, int w) {
                                store.deleteGame(g.id);
                                show(S_STATS);
                            }
                        }).setNegativeButton("Отмена", null).show();
            }
        }), Ui.weight(1));
        d.setContentView(v);
        d.show();
        if (d.getWindow() != null) d.getWindow().setLayout(Ui.dp(this, 460), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private View bigAction(int icon, String text, View.OnClickListener l) {
        LinearLayout b = Ui.vbox(this);
        b.setGravity(Gravity.CENTER);
        b.addView(new Widgets.Icon(this, icon, Widgets.ORANGE), new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));
        TextView t = Widgets.caps(this, text, 15, Ui.FG);
        t.setPadding(0, Ui.dp(this, 12), 0, 0);
        b.addView(t);
        b.setOnClickListener(l);
        return b;
    }

    private void renameGame(final String id) {
        final Store.Game g = store.loadGame(id);
        if (g == null) return;
        final EditText e = new EditText(this);
        e.setText(g.title);
        new AlertDialog.Builder(this).setTitle("Название игры").setView(e)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        g.title = e.getText().toString().trim();
                        if (g.title.length() == 0) g.title = id;
                        try { store.saveGameMeta(g); } catch (IOException ex) { toast("Не сохранилось: " + ex.getMessage()); }
                        if (section == S_GAME) showGame(id); else show(S_STATS);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    // ================================================================ STATISTICS: one game

    private void showGame(final String id) {
        currentGameId = id;
        section = S_GAME;
        markMenu(S_GAME);
        content.removeAllViews();
        riflesChanged = null;
        progressView = null;
        TextView loading = Widgets.label(this, "Считаю статистику…", 16, Ui.MUTED);
        Ui.pad(loading, 24);
        content.addView(loading);
        new Thread(new Runnable() {
            public void run() {
                Store.Game g = null;
                Analysis.Result r = null;
                String err = null;
                try {
                    g = store.loadGame(id);
                    if (g == null) throw new IOException("игра не найдена");
                    r = analyze(g);
                } catch (Throwable e) {
                    err = e.toString();
                }
                final Store.Game fg = g;
                final Analysis.Result fr = r;
                final String fe = err;
                ui.post(new Runnable() {
                    public void run() {
                        if (section != S_GAME || !id.equals(currentGameId)) return;
                        game = fg;
                        result = fr;
                        if (fe != null) {
                            content.removeAllViews();
                            LinearLayout v = page(fg != null ? fg.title : "Игра", backIcon(), null, null);
                            TextView t = Widgets.label(MainActivity.this, "Не удалось посчитать статистику: " + fe
                                    + "\n\nДанные игры не удалены. Попробуйте убрать проблемный автомат: «Автоматы в игре».", 15, Ui.ERR);
                            t.setPadding(0, Ui.dp(MainActivity.this, 16), 0, 0);
                            v.addView(t);
                            if (fg != null) v.addView(Widgets.orange(MainActivity.this, "Автоматы в игре", new View.OnClickListener() {
                                public void onClick(View x) { gameRifles(); }
                            }));
                            return;
                        }
                        renderGame();
                    }
                });
            }
        }).start();
    }

    private Analysis.Result analyze(Store.Game g) {
        List<Analysis.RifleLog> logs = new ArrayList<Analysis.RifleLog>();
        for (Store.RifleRecord rr : g.rifles.values()) logs.add(rr.toLog());
        Analysis.Settings s = store.analysisSettings();
        if (g.pauseSplit == 0) s.splitByPauses = false;
        if (g.pauseSplit == 1) s.splitByPauses = true;
        s.noRounds = g.noRounds;
        s.warmupRounds = g.warmupRounds;
        s.playRounds = g.playRounds;
        s.adminKillsCount = g.adminKillsCount;
        s.includedShooters.addAll(g.includedShooters);
        // a typed-in start time only sets the clock; the start marked on the scale also cuts off the warm-up
        // (games before 0.11 did not tell the two apart: there it cut, as it did then)
        s.startCutsWarmup = g.startMarked != null ? g.startMarked : g.warmupRounds < 0;
        return Analysis.analyze(logs, s, g.disabled, g.manual, g.clockAnchor, g.teamFixes, g.ffaRounds, g.forcedSegments);
    }

    /** null = the whole game (without warm-up), then rounds, warm-up last. */
    private List<Analysis.Round> roundList() {
        List<Analysis.Round> l = new ArrayList<Analysis.Round>();
        l.add(null);
        l.addAll(Export.shownRounds(result));
        return l;
    }

    private String roundTitle(Analysis.Round r) {
        return r == null ? "Вся игра" : r.title;
    }

    /** The games list, a game page and a player page stay where they were when rebuilt (after a change, on coming back). */
    private final Place gamesPlace = new Place(), gamePlace = new Place(), playerPlace = new Place();

    private void renderGame() {
        content.removeAllViews();
        final Widgets.Icon share = new Widgets.Icon(this, Widgets.I_SHARE, Ui.FG);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { gameActions(share); }
        });
        TextView add = Widgets.green(this, "Добавить", new View.OnClickListener() {
            public void onClick(View x) { readInto(game.id); }
        });
        LinearLayout v = page(game.title, backIcon(), add, null);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        slp.leftMargin = Ui.dp(this, 12);
        ((LinearLayout) v.getChildAt(0)).addView(share, slp);

        TextView start = Widgets.label(this, game.startWall > 0
                ? "Начало игры: " + new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(game.startWall)) + "  ✎"
                : "Начало игры не указано (сейчас стоит время считывания) — указать  ✎", 13, game.startWall > 0 ? Ui.FG2 : Widgets.ORANGE);
        start.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
        start.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { editStart(); }
        });
        v.addView(start);

        final ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.vbox(this);
        sv.addView(body);
        v.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        gamePlace.keep(sv, game.id);

        final List<Analysis.Round> rounds = roundList();
        if (roundSel >= rounds.size()) roundSel = 0;
        Analysis.Round rd = rounds.get(roundSel);
        java.util.Collection<Analysis.PlayerStats> stats = rd == null ? result.total.values() : rd.players.values();
        Export.Table t = rd == null ? Export.totalTable(result, game) : Export.table(rd.title, stats, game, false);

        // ---- team ratings + achievements
        HorizontalScrollView topScroll = new HorizontalScrollView(this);
        LinearLayout top = Ui.hbox(this);
        top.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        topScroll.addView(top);
        Map<Integer, Double> teamRating = Export.teamRatings(t.players);
        Widgets.Ring ring = new Widgets.Ring(this);
        ring.values = new double[teamRating.size()];
        ring.colors = new int[teamRating.size()];
        int i = 0;
        double best = -1;
        int bestTeam = -1;
        for (Map.Entry<Integer, Double> e : teamRating.entrySet()) {
            ring.values[i] = e.getValue();
            ring.colors[i] = Proto.TEAM_COLORS[e.getKey()];
            if (e.getValue() > best) { best = e.getValue(); bestTeam = e.getKey(); }
            i++;
        }
        ring.center = best >= 0 ? String.format(Locale.US, "%.2f", best) : "—";
        ring.centerColor = bestTeam >= 0 ? Proto.TEAM_COLORS[bestTeam] : Ui.FG;
        top.addView(ring, new LinearLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 110)));
        LinearLayout legend = Ui.vbox(this);
        legend.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 20), 0);
        legend.addView(Widgets.caps(this, "Рейтинг команд", 14, Ui.FG));
        for (Map.Entry<Integer, Double> e : teamRating.entrySet()) {
            LinearLayout lr = Ui.hbox(this);
            lr.addView(teamDot(e.getKey(), 16));
            lr.addView(Widgets.label(this, String.format(Locale.US, "%.2f", e.getValue()), 15, Ui.FG2));
            legend.addView(lr);
        }
        top.addView(legend);
        addAchievements(top, t.players);
        body.addView(topScroll);

        // ---- round chips
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        LinearLayout chips = Ui.hbox(this);
        chipsScroll.addView(chips);
        for (int k = 0; k < rounds.size(); k++) {
            final int idx = k;
            TextView c = Widgets.caps(this, roundTitle(rounds.get(k)), 14, Ui.FG);
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            GradientDrawable g = new GradientDrawable();
            g.setColor(k == roundSel ? Widgets.ORANGE : Widgets.ROW);
            g.setCornerRadius(Ui.dp(this, 4));
            c.setBackground(g);
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { roundSel = idx; renderGame(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            chips.addView(c, lp);
        }
        TextView edit = Widgets.caps(this, "✎ Раунды", 14, Widgets.ORANGE);
        edit.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        edit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { editRounds(); }
        });
        chips.addView(edit);
        // one tap to drop all rounds (and one to bring them back): the whole game as one total
        if (game.noRounds || rounds.size() > 1) {
            TextView nr = Widgets.caps(this, game.noRounds ? "Вернуть раунды" : "Без раундов", 14, Widgets.ORANGE);
            nr.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            nr.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { setNoRounds(!game.noRounds); }
            });
            chips.addView(nr);
        }
        // how many first rounds are warm-up (they are one "Пристрелка" block, not in the total)
        TextView wu = Widgets.caps(this, "Пристрелка: " + warmupText(game.warmupRounds) + " ▾", 14, Widgets.ORANGE);
        wu.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        wu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { chooseWarmup(null); }
        });
        chips.addView(wu);
        // "каждый сам за себя" right where the round is looked at
        if (rd != null && !rd.warmup) {
            final Analysis.Round ffaRd = rd;
            TextView ff = Widgets.caps(this, (rd.ffa ? "✓ " : "") + "Каждый сам за себя", 14, rd.ffa ? Ui.FG : Widgets.ORANGE);
            ff.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
            ff.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { toggleFfa(ffaRd, null); }
            });
            chips.addView(ff);
        }
        body.addView(chipsScroll);
        if (game.noRounds) {
            TextView nn = Widgets.label(this, "Раунды выключены: вся игра — один итог. Маркеры, паузы и ручные границы не учитываются"
                    + (result.warmup() != null ? "; пристрелка до отмеченного начала игры по-прежнему отдельно." : "."), 12, Ui.MUTED);
            nn.setPadding(0, Ui.dp(this, 6), 0, 0);
            body.addView(nn);
        }
        if (result.warmup() != null) {
            String what = game.warmupRounds < 0 ? "всё до первого маркера" : "первые " + warmupText(game.warmupRounds);
            String note = rd != null && rd.warmup
                    ? "Пристрелка — " + what + ". Она не входит в итог игры и в достижения. Сколько раундов считать пристрелкой — «Пристрелка ▾»."
                    : "Итог игры считается без пристрелки (" + what + "). Её статистика — на отдельной вкладке.";
            TextView wn = Widgets.label(this, note, 12, Ui.MUTED);
            wn.setPadding(0, Ui.dp(this, 6), 0, 0);
            body.addView(wn);
        }

        if (!result.outsiders.isEmpty()) {
            List<String> ids = new ArrayList<String>();
            for (Analysis.PlayerStats o : result.outsiders.values()) ids.add("ID " + o.id);
            TextView on = Widgets.label(this, "Не игроки: " + android.text.TextUtils.join(", ", ids) + " — стреляли, но их автоматы "
                    + "не считаны (босс, автомат админа…). В таблицах их нет, а их попадания и убийства учтены у игроков. "
                    + "Отметить игроком — «Автоматы в игре».", 12, Ui.MUTED);
            on.setPadding(0, Ui.dp(this, 6), 0, 0);
            on.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { gameRifles(); }
            });
            body.addView(on);
        }
        List<String> warns = new ArrayList<String>(game.loadErrors);
        warns.addAll(result.warnings);
        if (!warns.isEmpty()) {
            TextView w = Widgets.label(this, "⚠ " + android.text.TextUtils.join("\n⚠ ", warns), 12, Widgets.ORANGE);
            w.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
            body.addView(w);
        }
        segmentChoices(body);

        // ---- table
        LinearLayout tbl = Ui.vbox(this);
        final String[] cols = {"ID", "Цвет", "Оружие", "Игрок", "Рейтинг", "Точность", "Выстрелы", "Убийства", "Смерти", "Урон", "Перелив", "Получено", "Ранения", "По своим"};
        final float[] w = {-0.6f, -0.6f, -2f, -2f, -1f, -1f, -1f, -1f, -0.9f, -0.9f, -0.9f, -1f, -1f, -1f};
        boolean ffaShown = rd != null ? rd.ffa : allFfa();
        if (ffaShown) {
            TextView fn = Widgets.label(this, (rd != null ? "Раунд" : "Игра") + " «каждый сам за себя»: попадания по своему цвету — обычные, "
                    + "огонь по своим не считается. Тип раунда — в окне «Раунды».", 12, Ui.FG2);
            fn.setPadding(0, Ui.dp(this, 6), 0, 0);
            body.addView(fn);
        }
        LinearLayout head = Ui.hbox(this);
        head.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        for (int k = 0; k < cols.length; k++) head.addView(headerCell(cols[k], w[k]));
        tbl.addView(head);
        for (int k = 0; k < t.players.size(); k++) {
            final Analysis.PlayerStats p = t.players.get(k);
            Store.RifleRecord rr = p.mac != null ? game.rifles.get(p.mac) : null;
            LinearLayout row = Ui.hbox(this);
            row.setBackgroundColor(Widgets.ROW);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            int fc = p.known ? Ui.FG : Ui.MUTED;
            row.addView(cell(String.valueOf(p.id), w[0], fc));
            row.addView(teamsCell(p, w[1]));
            row.addView(cell(rr != null ? Proto.weaponName(rr.weapon) : "не считан", w[2], fc));
            String nm = game.nameFor(p);
            row.addView(cell(nm.length() > 0 ? nm : "—", w[3], fc));
            row.addView(cell(String.format(Locale.US, "%.2f", p.rating()), w[4], fc));
            row.addView(cell(String.format(Locale.US, "%.2f%%", p.accuracy()), w[5], fc));
            row.addView(cell(String.valueOf(p.shots), w[6], fc));
            row.addView(cell(String.valueOf(p.kills), w[7], fc));
            row.addView(cell(String.valueOf(p.deaths), w[8], fc));
            row.addView(cell(String.valueOf(p.dmgGivenEff), w[9], fc));
            row.addView(cell(String.valueOf(p.overkill()), w[10], fc));
            row.addView(cell(String.valueOf(p.dmgTakenEff), w[11], fc));
            row.addView(cell(String.valueOf(p.hitsTaken), w[12], fc));
            row.addView(cell(p.friendlyHits > 0 ? p.friendlyHits + " / " + p.friendlyDmg : "—", w[13],
                    p.friendlyHits > 0 ? Widgets.ORANGE : Ui.MUTED));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { showPlayer(p.key); }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View x) { editPlayer(p); return true; }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 1;
            tbl.addView(row, lp);
        }
        body.addView(tbl, Ui.matchWrap());
        TextView hint = Widgets.label(this, "Урон — фактически снятое здоровье, без перелива при добивании. «По своим» — попаданий / урона "
                + "по игрокам своего цвета (в раундах «каждый сам за себя» не считается). Нажмите на игрока — его карточка, "
                + "долгое нажатие — изменить имя или цвет команды.", 12, Ui.MUTED);
        hint.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        body.addView(hint);
    }

    /**
     * Logs that matched no other rifle in time can be included by hand when the instructor knows the rifle
     * played: its place is then looked for by its hits against all the rifles at once, failing that set by when
     * the other rifles were switched on (rounds approximate). Included ones can be left out again.
     */
    private void segmentChoices(LinearLayout body) {
        List<Analysis.Seg> forced = new ArrayList<Analysis.Seg>();
        for (Analysis.Seg sg : result.segments) if (sg.forced) forced.add(sg);
        List<Analysis.Seg> all = new ArrayList<Analysis.Seg>(result.unaligned);
        all.addAll(forced);
        for (final Analysis.Seg sg : all) {
            final boolean in = sg.forced;
            LinearLayout row = Ui.hbox(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
            String n = game.nameFor(firstStatsOf(sg.rifle.mac));
            int shots = 0, hits = 0;
            for (Analysis.Ev e : sg.evs) { if (e.code == Proto.EV_SHOT) shots++; if (e.code == Proto.EV_HIT) hits++; }
            String state = !in ? (sg.otherGame ? " — кусок другой игры (совпал с её автоматами, а не с этой), не учтён"
                    : " — не совпал по времени, не учтён")
                    : sg.approx ? " — включён вручную, время примерное (по включению остальных)"
                    : " — включён вручную, место найдено по попаданиям (" + sg.matches + " совпадений)";
            row.addView(Widgets.label(this, sg.label() + (n.length() > 0 ? " · " + n : "") + ", выстрелов " + shots
                    + ", ранений " + hits + state, 13, in ? Ui.FG2 : Widgets.ORANGE), Ui.weight(1));
            row.addView(Widgets.button(this, in ? "Не учитывать" : "Включить в игру", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
                public void onClick(View x) {
                    if (in) {
                        for (int i = game.forcedSegments.size() - 1; i >= 0; i--) {
                            Analysis.Anchor a = game.forcedSegments.get(i);
                            if (a.mac.equals(sg.rifle.mac) && a.seg == sg.index) game.forcedSegments.remove(i);
                        }
                    } else {
                        game.forcedSegments.add(new Analysis.Anchor(sg.rifle.mac, sg.index, 0));
                    }
                    try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
                    result = analyze(game);
                    renderGame();
                }
            }));
            body.addView(row, Ui.matchWrap());
        }
    }

    private Analysis.PlayerStats firstStatsOf(String mac) {
        Analysis.PlayerStats p = result.total.get(mac);
        if (p != null) return p;
        p = new Analysis.PlayerStats();
        p.mac = mac;
        Store.RifleRecord rr = game.rifles.get(mac);
        p.id = rr != null ? rr.id : -1;
        return p;
    }

    private static final int[] AWARD_ICONS = {Widgets.I_SHIELD, Widgets.I_STAR, Widgets.I_FIST, Widgets.I_BULLETS,
            Widgets.I_BOMB, Widgets.I_SCOPE};

    static String warmupText(int n) {
        return n < 0 ? "до маркера" : n == 0 ? "нет" : n == 1 ? "1 раунд" : n + " раунда";
    }

    /** Warm-up of this game: none, or the first 1–3 rounds (the club usually warms up for 2). */
    private void chooseWarmup(final Dialog roundsDlg) {
        final int[] vals = game.warmupRounds < 0 ? new int[]{-1, 0, 1, 2, 3} : new int[]{0, 1, 2, 3};
        String[] items = new String[vals.length];
        for (int i = 0; i < vals.length; i++) {
            items[i] = (vals[i] == game.warmupRounds ? "✓ " : "") + (vals[i] < 0 ? "Всё до первого маркера (как было)"
                    : vals[i] == 0 ? "Пристрелки не было — всё в итог" : "Первые " + warmupText(vals[i]));
        }
        new AlertDialog.Builder(this).setTitle("Пристрелка").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                game.warmupRounds = vals[w];
                // a game before 0.11 with a typed-in start time: from now on it only sets the clock
                if (game.startMarked == null) game.startMarked = false;
                if (roundsDlg != null) { saveAndRefreshRounds(roundsDlg); return; }
                try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
                result = analyze(game);
                roundSel = 0;
                renderGame();
            }
        }).setNegativeButton("Отмена", null).show();
    }

    private void setNoRounds(boolean on) {
        game.noRounds = on;
        try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
        result = analyze(game);
        roundSel = 0;
        renderGame();
    }

    private void addAchievements(LinearLayout top, List<Analysis.PlayerStats> ps) {
        Analysis.PlayerStats[] aw = Export.awards(ps);
        for (int k = 0; k < aw.length; k++) achievement(top, AWARD_ICONS[k], Export.AWARDS[k], aw[k]);
    }

    private void achievement(LinearLayout top, int icon, String title, Analysis.PlayerStats p) {
        if (p == null) return;
        LinearLayout a = Ui.vbox(this);
        a.setGravity(Gravity.CENTER_HORIZONTAL);
        a.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        a.addView(new Widgets.Icon(this, icon, Widgets.ORANGE), new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        a.addView(Widgets.caps(this, title, 13, Ui.FG));
        String n = game.nameFor(p);
        a.addView(Widgets.caps(this, n.length() > 0 ? n : "ID " + p.id, 13, Ui.FG2));
        top.addView(a);
    }

    /** Menu under the share icon, grouped: files to send, then game editing. */
    private void gameActions(View anchor) {
        final String[] items = {"Стандартная статистика (расчёт стандартного приложения)", "Краткий PDF (для игроков)", "Подробный PDF (для сайта)",
                "Excel", "JSON для «Горного Кота»", "JSON с событиями (для наград)", "JSON полный (с логами автоматов)",
                null, "Начало игры (дата и время)", "Имена игроков", "Раунды и шкала времени", "Автоматы в игре", "Переименовать"};
        LinearLayout box = Ui.vbox(this);
        box.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.PANEL);
        bg.setCornerRadius(Ui.dp(this, 6));
        box.setBackground(bg);
        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        final android.widget.PopupWindow pw = new android.widget.PopupWindow(sc, Ui.dp(this, 300),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        pw.setElevation(Ui.dp(this, 8));
        int idx = 0;
        for (String it : items) {
            if (it == null) {
                View sep = new View(this);
                sep.setBackgroundColor(Ui.MENU);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
                lp.topMargin = lp.bottomMargin = Ui.dp(this, 4);
                box.addView(sep, lp);
                continue;
            }
            final int k = idx++;
            TextView t = Widgets.label(this, it, 15, Ui.FG);
            t.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) {
                    pw.dismiss();
                    switch (k) {
                        case 0: case 1: case 2: case 3: case 4: case 5: case 6: export(k); break;
                        case 7: editStart(); break;
                        case 8: editNames(); break;
                        case 9: editRounds(); break;
                        case 10: gameRifles(); break;
                        case 11: renameGame(game.id); break;
                        default: break;
                    }
                }
            });
            box.addView(t, Ui.matchWrap());
        }
        pw.showAsDropDown(anchor, -Ui.dp(this, 260), 0);
    }

    // ---------------------------------------------------------------- player card

    /**
     * Player card. Left: numbers for the round chosen on the game page. Right: the same sheet as in the
     * full PDF — a line per round and opponent tables (hit whom / hit by whom, killed whom / killed by whom)
     * with a column per round.
     */
    private void showPlayer(String key) {
        section = S_PLAYER;
        markMenu(S_PLAYER);
        content.removeAllViews();
        List<Analysis.Round> rl = roundList();
        Analysis.Round rd = rl.get(Math.min(roundSel, rl.size() - 1));
        Analysis.PlayerStats p = rd == null ? result.total.get(key) : rd.players.get(key);
        if (p == null) p = result.total.get(key);
        if (p == null) { showGame(currentGameId); return; }
        String nm = game.nameFor(p);
        final Analysis.PlayerStats fp = p;
        TextView ren = Widgets.orange(this, "Изменить", new View.OnClickListener() {
            public void onClick(View x) { editPlayer(fp); }
        });
        LinearLayout v = page(nm.length() > 0 ? nm : "ID " + p.id, backIcon(), ren, null);
        ScrollView sv = new ScrollView(this);
        LinearLayout cols = Ui.hbox(this);
        cols.setGravity(Gravity.TOP);
        sv.addView(cols);
        v.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        playerPlace.keep(sv, game.id + "|" + key);

        Store.RifleRecord rr = p.mac != null ? game.rifles.get(p.mac) : null;
        LinearLayout c1 = Ui.vbox(this);
        c1.setPadding(0, Ui.dp(this, 10), Ui.dp(this, 24), Ui.dp(this, 16));
        LinearLayout tl = Ui.hbox(this);
        tl.addView(teamDot(p.team, 18));
        tl.addView(Widgets.caps(this, "  ID " + p.id + " · " + Export.teamsText(p) + (rr != null ? " · " + Proto.weaponName(rr.weapon) : " · не считан"), 14, Ui.FG2));
        c1.addView(tl);
        TextView st = Widgets.caps(this, rd == null ? Export.totalTitle(result) : rd.title, 16, Widgets.ORANGE);
        st.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        c1.addView(st);
        int dmgPerShot = rr != null && rr.damageIdx >= 0 && rr.damageIdx < 16 ? Proto.DAMAGE[rr.damageIdx] : 0;
        statLine(c1, "Рейтинг", String.format(Locale.US, "%.2f", p.rating()));
        statLine(c1, "Убийств", String.valueOf(p.kills));
        statLine(c1, "Точность", String.format(Locale.US, "%.2f%%", p.accuracy()));
        statLine(c1, "Выстрелов", String.valueOf(p.shots));
        statLine(c1, "Всего попаданий", String.valueOf(p.hitsGiven));
        if (dmgPerShot > 0) statLine(c1, "Урон за выстрел (сейчас)", String.valueOf(dmgPerShot));
        statLine(c1, "Нанесено урона", String.valueOf(p.dmgGivenEff));
        statLine(c1, "Перелив при добивании", String.valueOf(p.overkill()));
        statLine(c1, "Попаданий по своим", String.valueOf(p.friendlyHits));
        statLine(c1, "Урона по своим", String.valueOf(p.friendlyDmg));
        statLine(c1, "Убито своих", String.valueOf(p.friendlyKills));
        statLine(c1, "Всего ранений", String.valueOf(p.hitsTaken));
        statLine(c1, "Смертей", String.valueOf(p.deaths));
        if (p.deathsByAdmin > 0) statLine(c1, "Из них от пульта и гранат в бою", String.valueOf(p.deathsByAdmin));
        if (p.adminDeaths > 0) statLine(c1, "Убит админом (не в смертях)", String.valueOf(p.adminDeaths));
        statLine(c1, "Получено урона", String.valueOf(p.dmgTakenEff));
        statLine(c1, "Лечений и оживлений", String.valueOf(p.heals + p.revives));
        statLine(c1, "Пополнено боезапасов", String.valueOf(p.ammo));
        if (p.flagCaptures + p.flagDeliveries > 0) statLine(c1, "Флаг: захваты / доставки", p.flagCaptures + " / " + p.flagDeliveries);
        if (p.pointCaptures + p.pointFights > 0) statLine(c1, "Точка: перехваты / участие", p.pointCaptures + " / " + p.pointFights);
        cols.addView(c1, new LinearLayout.LayoutParams(Ui.dp(this, 300), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout c2 = Ui.vbox(this);
        c2.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 16));
        List<Export.Grid> gs = Export.playerGrids(result, game, key);
        int k = 0;
        if (gs.size() == 5) c2.addView(gridView(gs.get(k++), 110));
        c2.addView(gridPair(gs.get(k), gs.get(k + 1)));
        c2.addView(gridPair(gs.get(k + 2), gs.get(k + 3)));
        cols.addView(c2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
    }

    private void statLine(LinearLayout c, String k, String val) {
        LinearLayout r = Ui.hbox(this);
        r.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        r.addView(Widgets.caps(this, k, 13, Ui.FG2), Ui.weight(1));
        r.addView(Widgets.label(this, val, 17, Ui.FG));
        c.addView(r, Ui.matchWrap());
    }

    private View gridPair(Export.Grid a, Export.Grid b) {
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.TOP);
        View va = gridView(a, 150), vb = gridView(b, 150);
        va.setPadding(0, 0, Ui.dp(this, 16), 0);
        row.addView(va, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(vb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    /** A Grid as a scrollable table: name column firstDp wide, numbers 52dp each. */
    private View gridView(Export.Grid gr, int firstDp) {
        LinearLayout box = Ui.vbox(this);
        TextView t = Widgets.caps(this, gr.title, 15, Ui.FG);
        t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        box.addView(t);
        if (gr.rows.isEmpty()) { box.addView(Widgets.label(this, "—", 15, Ui.MUTED)); return box; }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout tbl = Ui.vbox(this);
        hs.addView(tbl);
        tbl.addView(gridRow(gr.head, -1, firstDp, Ui.FG2, false));
        for (int i = 0; i < gr.rows.size(); i++) {
            LinearLayout r = gridRow(gr.rows.get(i), gr.rowTeam.get(i), firstDp, Ui.FG, gr.strongRows.contains(i));
            r.setBackgroundColor(Widgets.ROW);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 1;
            tbl.addView(r, lp);
        }
        box.addView(hs);
        return box;
    }

    private LinearLayout gridRow(String[] cells, int team, int firstDp, int color, boolean strong) {
        LinearLayout r = Ui.hbox(this);
        r.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), 0, Ui.dp(this, 6));
        LinearLayout first = Ui.hbox(this);
        if (team >= 0) {
            first.addView(teamDot(team, 12));
            first.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 6), 1));
        }
        TextView n = Widgets.label(this, cells[0], 13, strong ? Widgets.ORANGE : color);
        n.setSingleLine(true);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        first.addView(n, Ui.weight(1));
        r.addView(first, new LinearLayout.LayoutParams(Ui.dp(this, firstDp), ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int k = 1; k < cells.length; k++) {
            TextView c = Widgets.label(this, cells[k], 13, strong ? Widgets.ORANGE : color);
            c.setGravity(Gravity.CENTER);
            c.setSingleLine(true);
            r.addView(c, new LinearLayout.LayoutParams(Ui.dp(this, 52), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return r;
    }

    // ---------------------------------------------------------------- names, rifles, rounds, export

    private void editNames() {
        final List<Analysis.PlayerStats> ps = Export.sorted(result.total.values());
        Collections.sort(ps, new Comparator<Analysis.PlayerStats>() {
            public int compare(Analysis.PlayerStats a, Analysis.PlayerStats b) { return Integer.compare(a.id, b.id); }
        });
        ScrollView sv = new ScrollView(this);
        LinearLayout v = Ui.vbox(this);
        Ui.pad(v, 12);
        sv.addView(v);
        final List<EditText> eds = new ArrayList<EditText>();
        for (Analysis.PlayerStats p : ps) {
            LinearLayout row = Ui.hbox(this);
            row.addView(teamDot(p.team, 12));
            String lab = "ID " + p.id + (result.duplicateIds.contains(p.id) && p.mac != null ? " (автомат " + dupIndex(p) + ")" : "");
            row.addView(Widgets.label(this, lab, 15, Ui.FG), new LinearLayout.LayoutParams(Ui.dp(this, 130), ViewGroup.LayoutParams.WRAP_CONTENT));
            EditText e = new EditText(this);
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            e.setText(game.nameFor(p));
            e.setHint("имя игрока");
            row.addView(e, Ui.weight(1));
            v.addView(row, Ui.matchWrap());
            eds.add(e);
        }
        new AlertDialog.Builder(this).setTitle("Имена игроков").setView(sv)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        for (int k = 0; k < ps.size(); k++) {
                            Analysis.PlayerStats p = ps.get(k);
                            String n = eds.get(k).getText().toString().trim();
                            setName(p, n);
                        }
                        try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
                        renderGame();
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    /** Names belong to the ID within this game; with a repeated ID — to the rifle itself. New games start without names. */
    private void setName(Analysis.PlayerStats p, String n) {
        String key = result.duplicateIds.contains(p.id) && p.mac != null ? "mac:" + p.mac : "id:" + p.id;
        if (n.length() == 0) game.names.remove(key); else game.names.put(key, n);
    }

    /**
     * Edit a player in the statistics: name and team. The team is taken from his hits round by round;
     * here the instructor can correct it for the whole game or only for the round open on the game page.
     */
    private void editPlayer(final Analysis.PlayerStats p) {
        List<Analysis.Round> rl = roundList();
        final Analysis.Round rd = rl.get(Math.min(roundSel, rl.size() - 1));
        LinearLayout v = Ui.vbox(this);
        Ui.pad(v, 14);
        v.addView(Widgets.caps(this, "Имя", 12, Ui.FG2));
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setText(game.nameFor(p));
        e.setHint("имя игрока");
        v.addView(e, Ui.matchWrap());
        TextView th = Widgets.caps(this, "Цвет команды", 12, Ui.FG2);
        th.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        v.addView(th);
        final int[] team = {-2}; // -2 unchanged, -1 automatic (from hits), 0..3 fixed
        LinearLayout row = Ui.hbox(this);
        final List<TextView> chips = new ArrayList<TextView>();
        for (int t = 0; t < 4; t++) {
            final int tt = t;
            final TextView c = Widgets.caps(this, Proto.TEAM_NAMES[t], 12, Ui.FG);
            c.setGravity(Gravity.CENTER);
            c.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6));
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { team[0] = tt; paintTeamChips(chips, tt); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            row.addView(c, lp);
            chips.add(c);
        }
        paintTeamChips(chips, p.team);
        v.addView(row, Ui.matchWrap());
        final RadioGroup scope = new RadioGroup(this);
        final RadioButton all = new RadioButton(this);
        all.setText("Во всей игре");
        all.setTextColor(Ui.FG);
        all.setId(View.generateViewId());
        scope.addView(all);
        RadioButton one = null;
        if (rd != null) {
            one = new RadioButton(this);
            one.setText("Только: " + rd.title);
            one.setTextColor(Ui.FG);
            one.setId(View.generateViewId());
            scope.addView(one);
        }
        scope.check(rd != null && one != null ? one.getId() : all.getId());
        scope.setPadding(0, Ui.dp(this, 6), 0, 0);
        v.addView(scope);
        TextView auto = Widgets.label(this, "Команду приложение определяет по попаданиям игрока: в каждом попадании записан цвет стрелка. "
                + "Поправьте, если игрок ни в кого не попал или менял команду не так, как видно по попаданиям.", 12, Ui.MUTED);
        auto.setPadding(0, Ui.dp(this, 8), 0, 0);
        v.addView(auto);
        ScrollView sv = new ScrollView(this);
        sv.addView(v);
        new AlertDialog.Builder(this).setTitle("Игрок · ID " + p.id).setView(sv)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        setName(p, e.getText().toString().trim());
                        boolean whole = rd == null || scope.getCheckedRadioButtonId() == all.getId();
                        if (team[0] != -2) setTeamFix(p.key, whole ? null : rd, team[0]);
                        afterPlayerEdit(p.key);
                    }
                })
                .setNeutralButton("Команда — по попаданиям", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        setName(p, e.getText().toString().trim());
                        boolean whole = rd == null || scope.getCheckedRadioButtonId() == all.getId();
                        setTeamFix(p.key, whole ? null : rd, -1);
                        afterPlayerEdit(p.key);
                    }
                })
                .setNegativeButton("Отмена", null).show();
    }

    /** Replace the correction for this player in this scope (whole game when round == null); team -1 removes it. */
    private void setTeamFix(String key, Analysis.Round round, int team) {
        for (int i = game.teamFixes.size() - 1; i >= 0; i--) {
            Analysis.TeamFix f = game.teamFixes.get(i);
            if (!f.key.equals(key)) continue;
            boolean same;
            if (round == null) same = true; // a whole-game choice replaces every correction of this player
            else if (round.number == 0) same = f.firstRound;
            else same = f.round != null && Math.abs(result.globalOf(f.round) - round.startG) < 90_000;
            if (same) game.teamFixes.remove(i);
        }
        if (team < 0) return;
        Analysis.TeamFix f = new Analysis.TeamFix();
        f.key = key;
        f.team = team;
        if (round != null) {
            if (round.number == 0) f.firstRound = true; else f.round = result.anchorFor(round.startG);
        }
        game.teamFixes.add(f);
    }

    private void afterPlayerEdit(String key) {
        try { store.saveGameMeta(game); } catch (IOException ex) { toast("Не сохранилось: " + ex.getMessage()); }
        result = analyze(game);
        if (section == S_PLAYER) showPlayer(key); else renderGame();
    }

    private int dupIndex(Analysis.PlayerStats p) {
        int k = 0;
        List<String> macs = new ArrayList<String>();
        for (Store.RifleRecord r : game.rifles.values()) if (r.id == p.id) macs.add(r.mac);
        Collections.sort(macs);
        for (String m : macs) { k++; if (m.equals(p.mac)) return k; }
        return 1;
    }

    private void gameRifles() {
        final List<Store.RifleRecord> list = new ArrayList<Store.RifleRecord>(game.rifles.values());
        Collections.sort(list, new Comparator<Store.RifleRecord>() {
            public int compare(Store.RifleRecord a, Store.RifleRecord b) { return Integer.compare(a.id, b.id); }
        });
        ScrollView sv = new ScrollView(this);
        LinearLayout v = Ui.vbox(this);
        Ui.pad(v, 12);
        sv.addView(v);
        final AlertDialog[] dlg = new AlertDialog[1];
        SimpleDateFormat f = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
        for (final Store.RifleRecord r : list) {
            LinearLayout row = Ui.hbox(this);
            row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            row.addView(teamDot(r.team, 12));
            row.addView(Widgets.label(this, "ID " + r.id + " · " + Proto.weaponName(r.weapon) + "\n" + r.events() + " событий · считан "
                    + f.format(new Date(r.lastRead)) + (r.parts.size() > 1 ? " · считываний: " + r.parts.size() : ""), 14, Ui.FG), Ui.weight(1));
            row.addView(Widgets.orange(this, "Удалить", new View.OnClickListener() {
                public void onClick(View x) {
                    new AlertDialog.Builder(MainActivity.this).setTitle("Удалить ID " + r.id + " из игры?")
                            .setMessage("Удалятся данные, считанные с этого автомата. Его попадания по другим останутся в их статистике.")
                            .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    store.deleteRifle(game, r.mac);
                                    if (dlg[0] != null) dlg[0].dismiss();
                                    showGame(game.id);
                                }
                            }).setNegativeButton("Отмена", null).show();
                }
            }));
            v.addView(row, Ui.matchWrap());
        }
        if (list.isEmpty()) v.addView(Widgets.label(this, "В игре нет считанных автоматов.", 15, Ui.MUTED));
        // shooters whose rifle was not read: players only when marked
        List<Analysis.PlayerStats> unread = new ArrayList<Analysis.PlayerStats>(result.outsiders.values());
        for (Analysis.PlayerStats p : result.total.values()) if (!p.known) unread.add(p);
        if (!unread.isEmpty()) {
            TextView h = Widgets.caps(this, "Стреляли, но автомат не считан", 14, Ui.FG);
            h.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 2));
            v.addView(h);
            v.addView(Widgets.label(this, "Без отметки это не игрок (босс, автомат админа): в таблицах и наградах его нет, "
                    + "но его попадания и убийства учтены у игроков. Отметьте, если это игрок, чей автомат не удалось считать.", 12, Ui.MUTED));
            for (final Analysis.PlayerStats p : unread) {
                LinearLayout row = Ui.hbox(this);
                row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
                row.addView(teamDot(p.team, 12));
                row.addView(Widgets.label(this, "ID " + p.id + " · попаданий " + p.hitsGiven + ", убийств " + p.kills, 14, Ui.FG), Ui.weight(1));
                final CheckBox cb = new CheckBox(this);
                cb.setText("игрок");
                cb.setTextColor(Ui.FG);
                cb.setChecked(game.includedShooters.contains(p.key));
                cb.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View x) {
                        game.includedShooters.remove(p.key);
                        if (cb.isChecked()) game.includedShooters.add(p.key);
                        try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
                        result = analyze(game);
                        renderGame();
                    }
                });
                row.addView(cb);
                v.addView(row, Ui.matchWrap());
            }
        }
        dlg[0] = new AlertDialog.Builder(this).setTitle("Автоматы в игре (" + list.size() + ")").setView(sv)
                .setPositiveButton("Закрыть", null).show();
    }

    private void editRounds() {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout v = Ui.vbox(this);
        v.setBackgroundColor(0xFF23292D);
        v.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        LinearLayout head = Ui.hbox(this);
        Widgets.Icon back = new Widgets.Icon(this, Widgets.I_BACK, Ui.FG);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { dlg.dismiss(); }
        });
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        head.addView(Widgets.label(this, "РАУНДЫ", 21, Ui.FG), Ui.weight(1));
        final CheckBox pauses = new CheckBox(this);
        pauses.setText("Делить по паузам в бою");
        pauses.setTextColor(Ui.FG);
        pauses.setChecked(game.pauseSplit == -1 ? store.analysisSettings().splitByPauses : game.pauseSplit == 1);
        pauses.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                game.pauseSplit = pauses.isChecked() ? 1 : 0;
                saveAndRefreshRounds(dlg);
            }
        });
        if (game.warmupRounds < 0) head.addView(pauses); // games before 0.11 split by pauses by themselves
        TextView breaks = Widgets.caps(this, "По перерывам", 14, Widgets.ORANGE);
        breaks.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        breaks.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { boundariesFromBreaks(dlg); }
        });
        head.addView(breaks);
        final CheckBox split = new CheckBox(this);
        split.setText("Делить на раунды");
        split.setTextColor(Ui.FG);
        split.setChecked(!game.noRounds);
        split.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                game.noRounds = !split.isChecked();
                saveAndRefreshRounds(dlg);
            }
        });
        head.addView(split);
        TextView warmup = Widgets.caps(this, "Пристрелка: " + warmupText(game.warmupRounds) + " ▾", 14, Widgets.ORANGE);
        warmup.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        warmup.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { chooseWarmup(dlg); }
        });
        head.addView(warmup);
        pauses.setEnabled(!game.noRounds);
        head.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
        head.addView(Widgets.green(this, "Готово", new View.OnClickListener() {
            public void onClick(View x) { dlg.dismiss(); }
        }));
        v.addView(head, Ui.matchWrap());
        TextView help = Widgets.label(this, "График — попадания по игрокам за каждую минуту, провалы — перерывы. Зелёное — окно боя раунда: "
                + "от первого до последнего попадания боя, без проверки автоматов и случайных попаданий. Маркер с пульта разделяет "
                + "раунды: граница встаёт перед следующим боем, а маркер посреди боя режет бой там, где его дали (случайный выключите "
                + "нажатием на линию). «Пульт и гранаты в бою — смерть»: убийство с пульта, гранатой или боссом во время боя "
                + "(кроме последних 20 с боя, где админ заканчивает раунд) — смерть без убийцы, остаток здоровья — полученный "
                + "урон. «По перерывам» — расставить границы по паузам в игре. Масштаб — раздвинуть или свести "
                + "два пальца (или колесо мыши, кнопки «−» и «+»), сдвиг — провести пальцем. Линии — границы раундов: "
                + "оранжевые — по маркерам, жёлтые — ваши (вручную или «По перерывам»), серые — выключены или внутри пристрелки. "
                + "Нажмите на линию, чтобы выключить или удалить её, потяните — чтобы передвинуть; на пустое место — чтобы поставить "
                + "границу или отметить начало игры.", 13, Ui.FG2);
        help.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        v.addView(help);
        v.addView(ffaRow(dlg), Ui.matchWrap());
        final Widgets.Timeline tl = new Widgets.Timeline(this);
        fillTimeline(tl);
        // the zoom stays while the window is built again after every change of a boundary
        if (game.id.equals(zoomGame)) tl.setView(zoomFrom, zoomSpan);
        tl.onView = new Runnable() {
            public void run() { zoomGame = game.id; zoomFrom = tl.viewFrom; zoomSpan = tl.viewSpan; }
        };
        tl.listener = new Widgets.TimelineListener() {
            public void onTap(long g, int bi) { timelineTap(dlg, tl, g, bi); }
            public void onMove(int bi, long g) { moveBoundary(dlg, bi, g); }
        };
        v.addView(tl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout foot = Ui.hbox(this);
        foot.setPadding(0, Ui.dp(this, 8), 0, 0);
        String clock = result.startG != Long.MIN_VALUE
                ? (game.clockMinutes >= 0 ? "Начало игры отмечено, по часам " + game.clockMinutes / 60 + ":" + Ui.two(game.clockMinutes % 60) : "Начало игры отмечено — время на шкале от него")
                : "Время на шкале — от первого события. Отметьте начало игры, нажав на шкалу.";
        foot.addView(Widgets.label(this, clock, 14, Ui.FG2), Ui.weight(1));
        foot.addView(Widgets.button(this, "−", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { tl.zoom(0.5f, tl.getWidth() / 2f); }
        }));
        foot.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 6), 1));
        foot.addView(Widgets.button(this, "+", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { tl.zoom(2f, tl.getWidth() / 2f); }
        }));
        foot.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
        if (!game.playRounds && !game.noRounds) { // read before 0.13: its rounds stay as they were until asked
            foot.addView(Widgets.orange(this, "Разметить как новую", new View.OnClickListener() {
                public void onClick(View x) { remarkAsNew(dlg); }
            }));
            foot.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
        }
        foot.addView(Widgets.orange(this, "Граница по времени", new View.OnClickListener() {
            public void onClick(View x) { addBoundaryByTime(dlg, tl); }
        }));
        v.addView(foot, Ui.matchWrap());
        dlg.setContentView(v);
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { if (section == S_GAME && !reopeningRounds) renderGame(); }
        });
        dlg.show();
    }

    private boolean reopeningRounds;
    /** Zoom of the round scale, kept for the game while its window is open again and again. */
    private String zoomGame;
    private long zoomFrom, zoomSpan;

    /** Whole game (all its rounds) is "каждый сам за себя". */
    private boolean allFfa() {
        boolean any = false;
        for (Analysis.Round r : result.rounds) {
            if (r.warmup || !r.hasActivity()) continue;
            if (!r.ffa) return false;
            any = true;
        }
        return any;
    }

    /**
     * Type of each round: team play, or "каждый сам за себя" — everybody against everybody while the team
     * colours stay in the rifles. In such a round a hit on a player of the same colour is an ordinary hit,
     * not friendly fire. Without rounds the choice is for the whole game.
     */
    /** "Каждый сам за себя" on or off for one round (from the rounds window, or from the game page when dlg is null). */
    private void toggleFfa(Analysis.Round rd, Dialog dlg) {
        boolean had = false;
        for (int i = game.ffaRounds.size() - 1; i >= 0; i--) {
            Analysis.RoundMark m = game.ffaRounds.get(i);
            if (m.wholeGame) { game.ffaRounds.remove(i); continue; } // a choice per round replaces "the whole game"
            if (Analysis.roundIndex(result, store.analysisSettings(), m.round, m.firstRound) == rd.number) { game.ffaRounds.remove(i); had = true; }
        }
        if (!had) {
            Analysis.RoundMark m = new Analysis.RoundMark();
            if (rd.number == 0) m.firstRound = true; else m.round = result.anchorFor(rd.startG);
            game.ffaRounds.add(m);
        }
        if (dlg != null) { saveAndRefreshRounds(dlg); return; }
        try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
        result = analyze(game);
        renderGame();
    }

    private View ffaRow(final Dialog dlg) {
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, 0, Ui.dp(this, 6));
        row.addView(Widgets.label(this, "Каждый сам за себя:", 14, Ui.FG));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout chips = Ui.hbox(this);
        hs.addView(chips);
        row.addView(hs, Ui.weight(1));
        final CheckBox admin = new CheckBox(this);
        admin.setText("Пульт и гранаты в бою — смерть");
        admin.setTextColor(Ui.FG);
        admin.setChecked(game.adminKillsCount);
        admin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                game.adminKillsCount = admin.isChecked();
                saveAndRefreshRounds(dlg);
            }
        });
        row.addView(admin);
        final List<Analysis.Round> rounds = result.gameRounds();
        if (rounds.isEmpty()) {
            boolean on = false;
            for (Analysis.RoundMark m : game.ffaRounds) if (m.wholeGame) on = true;
            chips.addView(ffaChip("Вся игра", on, new Runnable() {
                public void run() {
                    boolean had = false;
                    for (int i = game.ffaRounds.size() - 1; i >= 0; i--) if (game.ffaRounds.get(i).wholeGame) { game.ffaRounds.remove(i); had = true; }
                    if (!had) { Analysis.RoundMark m = new Analysis.RoundMark(); m.wholeGame = true; game.ffaRounds.add(m); }
                    saveAndRefreshRounds(dlg);
                }
            }));
        }
        for (final Analysis.Round rd : rounds) {
            chips.addView(ffaChip(rd.title, rd.ffa, new Runnable() {
                public void run() { toggleFfa(rd, dlg); }
            }));
        }
        return row;
    }

    private TextView ffaChip(String text, boolean on, final Runnable toggle) {
        TextView c = Widgets.caps(this, text, 13, on ? 0xFF000000 : Ui.FG);
        c.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 20));
        g.setColor(on ? Widgets.ORANGE : 0x00000000);
        g.setStroke(Ui.dp(this, 2), Widgets.ORANGE);
        c.setBackground(g);
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { toggle.run(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(this, 8);
        c.setLayoutParams(lp);
        return c;
    }

    private void fillTimeline(Widgets.Timeline tl) {
        tl.perMinute = result.hitsPerMinute;
        tl.minG = result.minG == Long.MAX_VALUE ? 0 : result.minG;
        int n = result.boundaries.size();
        tl.bounds = new long[n];
        tl.enabled = new boolean[n];
        tl.manual = new boolean[n];
        for (int k = 0; k < n; k++) {
            Analysis.Boundary b = result.boundaries.get(k);
            tl.bounds[k] = b.g;
            tl.enabled[k] = b.enabled && !b.inWarmup; // inside the warm-up block it splits nothing: drawn grey
            tl.manual[k] = b.manual;
        }
        List<Long> win = new ArrayList<Long>();
        for (Analysis.Round rd : result.rounds) if (rd.hasFight()) { win.add(rd.fightFrom); win.add(rd.fightTo); }
        tl.windows = new long[win.size()];
        for (int k = 0; k < win.size(); k++) tl.windows[k] = win.get(k);
        if (result.startG != Long.MIN_VALUE) {
            tl.clockG = result.startG;
            tl.clockMinutes = game.clockMinutes >= 0 ? game.clockMinutes : 0;
            tl.relativeToStart = game.clockMinutes < 0;
        }
        tl.invalidate();
    }

    /**
     * A boundary dragged on the timeline. The instructor's own (the start, a manual one) moves; one the app put
     * by a marker is switched off where it was and becomes a manual one at the new place.
     */
    private void moveBoundary(Dialog dlg, int bi, long g) {
        Analysis.Boundary b = result.boundaries.get(bi);
        Analysis.Anchor to = result.anchorFor(g);
        if (to == null) return;
        if (b.start) {
            game.clockAnchor = to;
            game.startMarked = true;
        } else if (b.manual) {
            for (int k = game.manual.size() - 1; k >= 0; k--) {
                if (Math.abs(result.globalOf(game.manual.get(k)) - b.g) < 1000) game.manual.remove(k);
            }
            game.manual.add(to);
        } else {
            Analysis.Anchor from = result.anchorFor(b.g);
            if (from != null && b.enabled) game.disabled.add(from);
            game.manual.add(to);
        }
        saveAndRefreshRounds(dlg);
    }

    /** Boundaries in the breaks of play, on request: added as the instructor's own, to move or delete. */
    private void boundariesFromBreaks(Dialog dlg) {
        int n = addBreakBoundaries();
        if (n == 0) { toast("Новых границ по перерывам не нашлось"); return; }
        toast("Добавлено границ: " + n + ". Лишнюю можно удалить нажатием, неточную — перетащить.");
        saveAndRefreshRounds(dlg);
    }

    /** Adds the boundaries «По перерывам» finds in the current result to the instructor's own; how many were added. */
    private int addBreakBoundaries() {
        Analysis.Settings s = store.analysisSettings();
        s.warmupRounds = game.warmupRounds;
        int n = 0;
        for (long g : Analysis.suggestBoundaries(result, s)) {
            Analysis.Anchor an = result.anchorFor(g);
            if (an != null) { game.manual.add(an); n++; }
        }
        return n;
    }

    /**
     * A game read before 0.13, on request: its rounds made again as a new game makes them — only from play, the
     * boundaries by the markers and by the breaks. The instructor's own boundaries are replaced; the markers the
     * instructor switched off (given by mistake) stay off.
     */
    private void remarkAsNew(final Dialog dlg) {
        new AlertDialog.Builder(this).setTitle("Разметить заново?")
                .setMessage("Раунды будут только из игры, как в новой: проверка автоматов, показ и случайные попадания "
                        + "раундами не станут. Границы встанут по маркерам и по перерывам, ваши границы заменятся; "
                        + "выключенные маркеры останутся выключенными. Потом всё можно поправить как обычно.")
                .setPositiveButton("Разметить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        game.playRounds = true;
                        game.manual.clear();
                        if (game.warmupRounds < 0) { // before 0.11: the club's usual warm-up; a start marked then cut it off
                            game.warmupRounds = store.analysisSettings().warmupRounds;
                            if (game.startMarked == null && game.clockAnchor != null) game.startMarked = Boolean.TRUE;
                        }
                        try {
                            result = analyze(game);
                            toast("Границ по перерывам: " + addBreakBoundaries() + ". Лишнюю можно удалить нажатием, неточную — перетащить.");
                        } catch (Throwable e) {
                            toast("Ошибка пересчёта: " + e);
                        }
                        saveAndRefreshRounds(dlg);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private void timelineTap(final Dialog dlg, final Widgets.Timeline tl, final long g, final int bi) {
        if (bi >= 0) {
            final Analysis.Boundary b = result.boundaries.get(bi);
            String item;
            if (b.start) item = "Убрать отметку начала игры";
            else if (b.manual) item = "Удалить границу";
            else item = b.enabled ? "Выключить границу" : "Включить границу";
            new AlertDialog.Builder(this).setTitle("Граница " + tl.label(b.g)).setItems(new String[]{item}, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    if (b.start) {
                        game.clockAnchor = null;
                        game.clockMinutes = -1;
                    } else if (b.manual) {
                        for (int k = game.manual.size() - 1; k >= 0; k--) {
                            long mg = result.globalOf(game.manual.get(k));
                            if (Math.abs(mg - b.g) < 1000) game.manual.remove(k);
                        }
                    } else if (b.enabled) {
                        Analysis.Anchor an = result.anchorFor(b.g);
                        if (an != null) game.disabled.add(an);
                    } else {
                        for (int k = game.disabled.size() - 1; k >= 0; k--) {
                            long dg = result.globalOf(game.disabled.get(k));
                            if (Math.abs(dg - b.g) < 1000) game.disabled.remove(k);
                        }
                    }
                    saveAndRefreshRounds(dlg);
                }
            }).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Отметка " + tl.label(g)).setItems(new String[]{"Поставить границу раунда здесь", "Начало игры (1-го раунда) здесь"},
                new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Analysis.Anchor an = result.anchorFor(g);
                        if (an == null) return;
                        if (w == 0) {
                            game.manual.add(an);
                            saveAndRefreshRounds(dlg);
                        } else {
                            askStartClock(dlg, an);
                        }
                    }
                }).show();
    }

    /**
     * The instructor enters date and time the game started. The time is tied to a moment on the rifle clocks:
     * the start already marked on the round scale, else the first round marker, else the first shot.
     * Titles, PDFs and the round scale then use real time instead of the time of reading.
     */
    private void editStart() {
        final java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(game.when());
        String tied = game.clockAnchor != null ? "к началу игры, отмеченному на шкале раундов"
                : firstMarkerG() != Long.MIN_VALUE ? "к первому маркеру (начало 1-го раунда)" : "к первому выстрелу в игре";
        new AlertDialog.Builder(this).setTitle("Начало игры")
                .setMessage("Укажите дату и время, когда началась игра. Время относится " + tied
                        + ". Другой момент можно отметить на шкале «✎ Раунды».")
                .setPositiveButton("Выбрать дату и время", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        new android.app.DatePickerDialog(MainActivity.this, new android.app.DatePickerDialog.OnDateSetListener() {
                            public void onDateSet(android.widget.DatePicker dp, int y, int m, int day) {
                                c.set(y, m, day);
                                new android.app.TimePickerDialog(MainActivity.this, new android.app.TimePickerDialog.OnTimeSetListener() {
                                    public void onTimeSet(android.widget.TimePicker tp, int h, int min) {
                                        c.set(java.util.Calendar.HOUR_OF_DAY, h);
                                        c.set(java.util.Calendar.MINUTE, min);
                                        c.set(java.util.Calendar.SECOND, 0);
                                        c.set(java.util.Calendar.MILLISECOND, 0);
                                        applyStart(c.getTimeInMillis(), h * 60 + min);
                                    }
                                }, c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), true).show();
                            }
                        }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show();
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private long firstMarkerG() {
        for (Analysis.Boundary b : result.boundaries) if (b.enabled && b.markerRifles > 0) return b.g;
        return Long.MIN_VALUE;
    }

    private void applyStart(long wall, int minutes) {
        if (game.clockAnchor == null) {
            long g = firstMarkerG();
            if (g == Long.MIN_VALUE && result.minG != Long.MAX_VALUE) g = result.minG;
            if (g != Long.MIN_VALUE) game.clockAnchor = result.anchorFor(g);
            game.startMarked = false; // only the clock
        }
        game.clockMinutes = minutes;
        try { store.setStart(game, wall); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
        result = analyze(game);
        renderGame();
    }

    private void askStartClock(final Dialog dlg, final Analysis.Anchor an) {
        final EditText e = new EditText(this);
        e.setHint("например 14:05 — можно не заполнять");
        e.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        new AlertDialog.Builder(this).setTitle("Во сколько по часам началась игра?")
                .setMessage("Если знаете — шкала покажет местное время, и границы можно будет ставить по времени из заметок.")
                .setView(e)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        game.clockAnchor = an;
                        game.startMarked = true;
                        game.clockMinutes = parseClock(e.getText().toString());
                        if (game.clockMinutes >= 0) {
                            java.util.Calendar c = java.util.Calendar.getInstance();
                            c.setTimeInMillis(game.when());
                            c.set(java.util.Calendar.HOUR_OF_DAY, game.clockMinutes / 60);
                            c.set(java.util.Calendar.MINUTE, game.clockMinutes % 60);
                            c.set(java.util.Calendar.SECOND, 0);
                            c.set(java.util.Calendar.MILLISECOND, 0);
                            try { store.setStart(game, c.getTimeInMillis()); } catch (IOException ex) { toast("Не сохранилось: " + ex.getMessage()); }
                        }
                        saveAndRefreshRounds(dlg);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private static int parseClock(String s) {
        try {
            String[] p = s.trim().replace('.', ':').replace(' ', ':').replace('-', ':').split(":");
            if (p.length < 2) return -1;
            int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (Exception e) {
            return -1;
        }
    }

    private void addBoundaryByTime(final Dialog dlg, final Widgets.Timeline tl) {
        final boolean wall = game.clockMinutes >= 0 && result.startG != Long.MIN_VALUE;
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        e.setHint(wall ? "время по часам, например 15:42" : "часы:минуты от начала, например 0:45");
        new AlertDialog.Builder(this).setTitle("Граница раунда по времени")
                .setMessage(wall ? "Введите время из заметок." : "Время от начала игры. Чтобы вводить время по часам, отметьте на шкале начало игры и укажите его время.")
                .setView(e).setPositiveButton("Добавить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int m = parseClock(e.getText().toString());
                        if (m < 0) { toast("Не понял время"); return; }
                        long g;
                        if (wall) {
                            int diff = m - game.clockMinutes;
                            if (diff < -720) diff += 1440;
                            g = result.startG + diff * 60000L;
                        } else {
                            long base = result.startG != Long.MIN_VALUE ? result.startG : tl.minG;
                            g = base + m * 60000L;
                        }
                        Analysis.Anchor an = result.anchorFor(g);
                        if (an == null) return;
                        game.manual.add(an);
                        saveAndRefreshRounds(dlg);
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    private void saveAndRefreshRounds(Dialog dlg) {
        try { store.saveGameMeta(game); } catch (IOException e) { toast("Не сохранилось: " + e.getMessage()); }
        try {
            result = analyze(game);
        } catch (Throwable e) {
            toast("Ошибка пересчёта: " + e);
        }
        roundSel = 0;
        reopeningRounds = true;
        dlg.dismiss();
        reopeningRounds = false;
        renderGame();
        editRounds();
    }

    private void export(final int kind) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    File dir = store.exportDir();
                    final File f = kind == 0 ? Standard.pdf(dir, game)
                            : kind == 1 ? Export.pdfShort(dir, result, game)
                            : kind == 2 ? Export.pdfFull(dir, result, game)
                            : kind == 3 ? Export.xlsx(dir, result, game)
                            : Export.json(dir, result, game, kind - 4); // 4 results, 5 + events, 6 + rifle logs
                    ui.post(new Runnable() { public void run() { shareFile(f, game.title); } });
                } catch (final Throwable e) {
                    ui.post(new Runnable() { public void run() { message("Ошибка экспорта", e.toString()); } });
                }
            }
        }).start();
    }

    private static final int REQ_OPEN = 62;

    /** System "open" window for a game exported on another phone. */
    private void pickGameFile() {
        pickFile(REQ_OPEN);
    }

    /**
     * A game read on another phone, from its full JSON export: saved here as a game of this phone, to correct,
     * to read more rifles into, to export again. The same game already here (the same gameId) is replaced only
     * when the instructor says so.
     */
    private void importFrom(final Uri uri) {
        toast("Открываю файл…");
        new Thread(new Runnable() {
            public void run() {
                try {
                    byte[] bytes = readUri(uri);
                    final org.json.JSONObject o;
                    try {
                        o = new org.json.JSONObject(new String(bytes, "UTF-8"));
                    } catch (org.json.JSONException e) {
                        throw new IOException("Это не JSON-файл игры");
                    }
                    final String problem = Store.importProblem(o);
                    final Store.Game same = problem == null ? store.findByGameId(o.optString("gameId")) : null;
                    ui.post(new Runnable() {
                        public void run() {
                            if (problem != null) { message("Игру не открыть", problem); return; }
                            if (same == null) { importGame(o, null); return; }
                            new AlertDialog.Builder(MainActivity.this).setTitle("Эта игра уже есть")
                                    .setMessage("«" + same.title + "» уже есть на этом телефоне. Заменить её игрой из файла? "
                                            + "Всё, что сделано с ней здесь (считанные автоматы, раунды, имена), заменится тем, что в файле.")
                                    .setPositiveButton("Заменить", new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d, int w) { importGame(o, same.id); }
                                    })
                                    .setNeutralButton("Открыть имеющуюся", new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d, int w) { roundSel = 0; showGame(same.id); }
                                    })
                                    .setNegativeButton("Отмена", null).show();
                        }
                    });
                } catch (final Throwable e) {
                    ui.post(new Runnable() { public void run() { message("Игру не открыть", e.getMessage() != null ? e.getMessage() : e.toString()); } });
                }
            }
        }).start();
    }

    private void importGame(final org.json.JSONObject o, final String replaceId) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    final Store.Game g = store.importGame(o, replaceId);
                    ui.post(new Runnable() {
                        public void run() {
                            toast("Игра открыта: " + g.title + (o.has("setup") ? "" : ". Раунды размечены заново — проверьте их"));
                            roundSel = 0;
                            showGame(g.id);
                        }
                    });
                } catch (final Throwable e) {
                    ui.post(new Runnable() { public void run() { message("Игру не открыть", e.getMessage() != null ? e.getMessage() : e.toString()); } });
                }
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_OPEN) {
            if (res == RESULT_OK && data != null && data.getData() != null) importFrom(data.getData());
            return;
        }
        super.onActivityResult(req, res, data);
    }

    // ================================================================ MORE page (settings, clearing)

    private void buildMore() {
        LinearLayout v = page("Ещё", null, null, null);
        ScrollView sv = new ScrollView(this);
        LinearLayout body = Ui.vbox(this);
        sv.addView(body);
        v.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        final Analysis.Settings s = store.analysisSettings();

        body.addView(sectionTitle("Маркеры начала раунда"));
        body.addView(Widgets.label(this, "Маркер — событие журнала, которого не бывает в игре: оно не идёт в статистику и делит игру "
                + "на раунды. Работают оба маркера сразу, в каждом раунде можно давать любой. Маркер не обязательно получать всем: "
                + "часы автоматов сводятся по попаданиям, граница раунда одна на всю игру.", 13, Ui.FG2));
        final CheckBox hitOn = new CheckBox(this);
        hitOn.setText("Выстрел пульта");
        hitOn.setTextColor(Ui.FG);
        hitOn.setChecked(s.markerHitOn);
        body.addView(hitOn);
        final LinearLayout hitBox = Ui.vbox(this), evBox = Ui.vbox(this);
        final EditText mid = Ui.number(this, s.markerId);
        hitBox.addView(labeled("ID стрелка", mid));
        final Spinner mteam = Ui.spinner(this, Proto.TEAM_NAMES, s.markerTeam);
        hitBox.addView(labeled("Цвет команды стрелка", mteam));
        String[] dmg = new String[16];
        for (int k = 0; k < 16; k++) dmg[k] = String.valueOf(Proto.DAMAGE[k]);
        int di = Proto.damageIndexOf(s.markerDamage);
        final Spinner mdmg = Ui.spinner(this, dmg, di < 0 ? 0 : di);
        hitBox.addView(labeled("Урон", mdmg));
        body.addView(hitBox);
        final CheckBox evOn = new CheckBox(this);
        evOn.setText("Событие журнала (смена команды на синюю и т. п.)");
        evOn.setTextColor(Ui.FG);
        evOn.setChecked(s.markerEventOn);
        body.addView(evOn);
        evBox.addView(Widgets.label(this, "Синяя команда: всем игрокам команды поменять цвет на синий и обратно. Работает и на мёртвых, "
                + "здоровье не трогает. Синий цвет при этом не считается командой.", 13, Ui.FG2));
        final EditText mcode = new EditText(this);
        mcode.setSingleLine(true);
        mcode.setText(String.format("%02X", s.markerCode));
        evBox.addView(labeled("Код события (hex)", mcode));
        final EditText mb1 = new EditText(this), mb2 = new EditText(this);
        mb1.setSingleLine(true);
        mb2.setSingleLine(true);
        mb1.setHint("любой");
        mb2.setHint("любой");
        if (s.markerB1 >= 0) mb1.setText(String.format("%02X", s.markerB1));
        if (s.markerB2 >= 0) mb2.setText(String.format("%02X", s.markerB2));
        evBox.addView(labeled("Байт 1 (hex, пусто — любой)", mb1));
        evBox.addView(labeled("Байт 2 (hex, пусто — любой)", mb2));
        LinearLayout surveyRow = Ui.hbox(this);
        surveyRow.addView(Widgets.button(this, "Синяя команда", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) {
                mcode.setText(String.format("%02X", Proto.EV_TEAM));
                mb1.setText("01");
                mb2.setText("");
                evOn.setChecked(true);
            }
        }));
        surveyRow.addView(Widgets.button(this, "События в журналах…", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { eventSurvey(evOn, mcode, mb1, mb2); }
        }));
        evBox.addView(surveyRow);
        body.addView(evBox);
        final Runnable showKind = new Runnable() {
            public void run() {
                hitBox.setVisibility(hitOn.isChecked() ? View.VISIBLE : View.GONE);
                evBox.setVisibility(evOn.isChecked() ? View.VISIBLE : View.GONE);
            }
        };
        android.widget.CompoundButton.OnCheckedChangeListener toggled = new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { showKind.run(); }
        };
        hitOn.setOnCheckedChangeListener(toggled);
        evOn.setOnCheckedChangeListener(toggled);
        showKind.run();
        final EditText gap = Ui.number(this, (int) (s.clusterGapMs / 60000));
        body.addView(labeled("Маркеры в пределах, мин — одна граница", gap));
        body.addView(sectionTitle("Раунды без маркеров"));
        body.addView(Widgets.label(this, "Маркер с пульта ставит границу перед следующим боем — давайте его в конце раунда, в перерыве "
                + "или пока игроки расходятся, до первых выстрелов. Где маркера не было — кнопка «По перерывам» в окне «Раунды»: "
                + "граница в каждом долгом перерыве или там, где админ убил всех пультом. Её границы можно двигать и удалять.", 13, Ui.FG2));
        final CheckBox byPause = new CheckBox(this);
        byPause.setText("Игры до версии 0.11 без маркеров делить по перерывам сами");
        byPause.setTextColor(Ui.FG);
        byPause.setChecked(s.splitByPauses);
        body.addView(byPause);
        final EditText pause = Ui.number(this, (int) (s.pauseMs / 60000));
        body.addView(labeled("Перерыв без попаданий, мин", pause));
        final EditText warmN = Ui.number(this, s.warmupRounds < 0 ? 2 : s.warmupRounds);
        body.addView(labeled("Пристрелка в новых играх — первых раундов", warmN));
        LinearLayout sr = Ui.hbox(this);
        sr.setGravity(Gravity.END);
        sr.addView(Widgets.green(this, "Сохранить", new View.OnClickListener() {
            public void onClick(View x) {
                try {
                    s.markerHitOn = hitOn.isChecked();
                    s.markerEventOn = evOn.isChecked();
                    s.markerId = Integer.parseInt(mid.getText().toString().trim());
                    s.markerTeam = mteam.getSelectedItemPosition();
                    s.markerDamage = Proto.DAMAGE[mdmg.getSelectedItemPosition()];
                    s.markerCode = Integer.parseInt(mcode.getText().toString().trim(), 16) & 0xFF;
                    s.markerB1 = hexOrAny(mb1);
                    s.markerB2 = hexOrAny(mb2);
                    if (s.markerEventOn && (s.markerCode == Proto.EV_SHOT || s.markerCode == Proto.EV_HIT || s.markerCode == Proto.EV_DEATH)) {
                        toast(s.markerCode == Proto.EV_HIT ? "Для попадания включите «Выстрел пульта»" : "Это событие игры, оно не может быть маркером");
                        return;
                    }
                    s.clusterGapMs = Math.max(1, Integer.parseInt(gap.getText().toString().trim())) * 60000L;
                    s.splitByPauses = byPause.isChecked();
                    s.warmupRounds = Math.max(0, Math.min(3, Integer.parseInt(warmN.getText().toString().trim())));
                    s.pauseMs = Math.max(1, Integer.parseInt(pause.getText().toString().trim())) * 60000L;
                } catch (Exception e) {
                    toast("Проверьте числа");
                    return;
                }
                store.saveAnalysisSettings(s);
                toast("Сохранено. Статистика пересчитается при открытии игры.");
            }
        }));
        body.addView(sr, Ui.matchWrap());

        body.addView(sectionTitle("Очистка статистики на автоматах"));
        body.addView(Widgets.label(this, "Стирает журнал на выбранных автоматах. Делайте это только после того, как статистика "
                + "считана и проверена — восстановить её будет невозможно.", 13, Ui.FG2));
        LinearLayout cr = Ui.hbox(this);
        cr.addView(Widgets.button(this, "Очистить статистику…", Widgets.ROW_LINE, Widgets.CIRCLE, new View.OnClickListener() {
            public void onClick(View x) { clearStatistics(); }
        }));
        body.addView(cr);

        body.addView(sectionTitle("О приложении"));
        body.addView(Widgets.label(this, "Лазертаг Статистика " + version() + " — статистика автоматов LaserWar 9-го поколения.\n"
                + "Автоматы не нужно сопрягать с телефоном: достаточно включить их без повязки.\n"
                + "Прошивку обновляйте в официальном приложении.", 13, Ui.FG2));
    }

    private TextView sectionTitle(String s) {
        TextView t = Widgets.caps(this, s, 16, Ui.FG);
        t.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 4));
        return t;
    }

    private static int hexOrAny(EditText e) {
        String t = e.getText().toString().trim();
        return t.length() == 0 ? -1 : Integer.parseInt(t, 16) & 0xFF;
    }

    /**
     * Which events the logs of the latest games contain, apart from ordinary play (shots, hits, deaths,
     * health, ammo): a remote command the rifle records shows up here and can be chosen as the marker.
     */
    private void eventSurvey(final CheckBox on, final EditText code, final EditText b1, final EditText b2) {
        final Map<String, Integer> count = new java.util.TreeMap<String, Integer>();
        int games = 0;
        for (Store.Game lg : store.listGames()) {
            if (games++ >= 5) break;
            Store.Game g = store.loadGame(lg.id);
            if (g == null) continue;
            for (Store.RifleRecord rr : g.rifles.values()) {
                for (byte[] log : rr.parts) {
                    for (int o = 0; o + 6 <= log.length; o += 6) {
                        int c = log[o] & 0xFF;
                        if (c == Proto.EV_SHOT || c == Proto.EV_HIT || c == Proto.EV_DEATH || c == Proto.EV_HEALTH || c == Proto.EV_AMMO
                                || c == 0xFF || c == 0) continue; // ordinary play
                        String k = String.format("%02X %02X %02X", c, log[o + 1] & 0xFF, log[o + 2] & 0xFF);
                        Integer n = count.get(k);
                        count.put(k, n == null ? 1 : n + 1);
                    }
                }
            }
        }
        if (count.isEmpty()) { message("События в журналах", "В последних играх кроме обычной игры событий нет."); return; }
        final List<String> keys = new ArrayList<String>(count.keySet());
        String[] items = new String[keys.size()];
        for (int i = 0; i < items.length; i++) {
            String k = keys.get(i);
            int c = Integer.parseInt(k.substring(0, 2), 16);
            String what = " — " + Proto.eventName(c, Integer.parseInt(k.substring(3, 5), 16));
            items[i] = k + what + " · " + count.get(k) + " раз";
        }
        new AlertDialog.Builder(this).setTitle("События в 5 последних играх (код, байт 1, байт 2)").setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                String[] p = keys.get(w).split(" ");
                on.setChecked(true);
                code.setText(p[0]);
                b1.setText(p[1]);
                b2.setText(p[2]);
                toast("Подставлено. Нажмите «Сохранить»");
            }
        }).setNegativeButton("Закрыть", null).show();
    }

    private View labeled(String label, View field) {
        LinearLayout row = Ui.hbox(this);
        row.addView(Widgets.label(this, label, 15, Ui.FG), Ui.weight(1.4f));
        row.addView(field, Ui.weight(1));
        return row;
    }

    /** Deliberately several steps: choose rifles → warning → confirmation that unlocks after a few seconds. */
    private void clearStatistics() {
        pickRifles("Очистка статистики", "Очистить", new PickAction() {
            public void run(final List<Rifle> sel, Dialog dlg) {
                List<String> never = new ArrayList<String>();
                java.util.Set<String> saved = new java.util.HashSet<String>();
                for (Store.Game g : store.listGames()) {
                    Store.Game full = store.loadGame(g.id);
                    if (full != null) saved.addAll(full.rifles.keySet());
                }
                for (Rifle r : sel) if (!saved.contains(r.mac)) never.add(r.title());
                String text = "Журнал будет стёрт на " + sel.size() + " автоматах. Восстановить его будет невозможно.";
                if (!never.isEmpty()) text += "\n\n⚠ Статистика этих автоматов ни разу не сохранялась в приложении: "
                        + android.text.TextUtils.join(", ", never);
                new AlertDialog.Builder(MainActivity.this).setTitle("Очистить статистику?").setMessage(text)
                        .setPositiveButton("Продолжить", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { confirmClear(sel); }
                        }).setNegativeButton("Отмена", null).show();
            }
        });
    }

    private void confirmClear(final List<Rifle> sel) {
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Точно очистить " + sel.size() + " автоматов?")
                .setMessage("Это последнее подтверждение.")
                .setPositiveButton("Очистить", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface di, int w) {
                        runBatch("Очистка статистики", sel, new Op() {
                            public String run(Rifle r, Link l) throws IOException { l.clearStatistics(); return "очищено"; }
                        }, true, null);
                    }
                }).setNegativeButton("Отмена", null).create();
        d.show();
        final android.widget.Button b = d.getButton(AlertDialog.BUTTON_POSITIVE);
        b.setEnabled(false);
        for (int k = 3; k >= 0; k--) {
            final int left = k;
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (left == 0) { b.setEnabled(true); b.setText("Очистить"); }
                    else b.setText("Очистить (" + left + ")");
                }
            }, (3 - k) * 1000L);
        }
    }
}
