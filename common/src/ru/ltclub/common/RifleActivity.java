package ru.ltclub.common;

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

/**
 * Common core of the LaserWar apps: side menu and pages, finding rifles over Bluetooth without pairing,
 * batch work on many rifles with retry, and the rifle picker. Each app adds its own sections.
 */
public abstract class RifleActivity extends Activity {

    /** Icons and sections of the side menu of this app. */
    protected abstract int[] menuIcons();

    protected abstract int[] menuSections();

    /** Show a section (a page, or a sub-page of one). */
    protected abstract void show(int sec);

    protected abstract int firstSection();

    /** Menu item highlighted for a section: sub-pages light up their parent. */
    protected int menuOf(int sec) {
        return sec;
    }

    /** Common part of opening a page; false (and a hint) while rifles are being worked with. */
    protected boolean enter(int sec) {
        if (busy && sec != section) {
            toast("Подождите окончания работы с автоматами");
            return false;
        }
        section = sec;
        markMenu(sec);
        content.removeAllViews();
        riflesChanged = null;
        progressView = null;
        return true;
    }

    /**
     * Called after ID, team, damage, health and weapon type of a rifle have been read: they are remembered,
     * so next time the rifle shows its ID as soon as it is found, before connecting.
     */
    protected void onRifleBasics(Rifle r) {
        getSharedPreferences("rifles", 0).edit().putString(r.mac, val(r, Proto.P_ID, -1) + "," + val(r, Proto.P_TEAM, -1) + ","
                + val(r, Proto.P_DAMAGE, -1) + "," + val(r, Proto.P_HEALTH, -1) + "," + val(r, Proto.P_TYPE, 0)).apply();
    }

    protected int[] knownRifle(String mac) {
        String s = getSharedPreferences("rifles", 0).getString(mac, null);
        if (s == null) return null;
        try {
            String[] p = s.split(",");
            int[] r = new int[5];
            for (int i = 0; i < 5 && i < p.length; i++) r[i] = Integer.parseInt(p[i]);
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        ui = new Handler(Looper.getMainLooper());
        bt = BluetoothAdapter.getDefaultAdapter();
        LinearLayout root = Ui.hbox(this);
        root.setGravity(Gravity.TOP);
        root.setBackgroundColor(Ui.BG);
        root.addView(sidebar(), new LinearLayout.LayoutParams(Ui.dp(this, 56), ViewGroup.LayoutParams.MATCH_PARENT));
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        setContentView(root);
        show(firstSection());
    }

    public static class Rifle {
        public BluetoothDevice dev;
        public String mac;
        public final Map<Proto.Param, Integer> vals = new LinkedHashMap<Proto.Param, Integer>();
        public final Map<Proto.Param, Integer> edits = new LinkedHashMap<Proto.Param, Integer>();
        public boolean checked = true;
        public boolean fullRead;
        /** vals hold what was read from this rifle before (by MAC), not yet read in this search. */
        public boolean fromMemory;
        public long serial = -1;   // from the info answer on every connection
        public String fw = "";
        public String status = "";
        public int kind; // 0 neutral, 1 ok, 2 error, 3 busy

        public int get(Proto.Param p, int def) {
            Integer e = edits.get(p);
            if (e != null) return e;
            Integer v = vals.get(p);
            return v == null ? def : v;
        }

        public int id() { return get(Proto.P_ID, -1); }
        public int team() { return get(Proto.P_TEAM, -1); }
        public int weapon() { return get(Proto.P_TYPE, 0); }
        public String title() { return id() >= 0 ? "ID " + id() : "ID ?"; }

        public void edit(Proto.Param p, int v) {
            Integer orig = vals.get(p);
            if (orig != null && orig == v) edits.remove(p); else edits.put(p, v);
        }
    }

    public interface Op {
        String run(Rifle r, Link l) throws IOException;
    }

    public Handler ui;

    protected BluetoothAdapter bt;

    public final List<Rifle> rifles = new ArrayList<Rifle>();

    public FrameLayout content;

    protected final List<View> menuItems = new ArrayList<View>();

    protected int section = -1;

    public volatile boolean cancelOp;

    public boolean busy;

    protected boolean discovering;

    protected boolean receiverOn;

    protected boolean fullReadAfterDiscovery;

    protected Runnable afterDiscovery;

    protected Runnable pendingAfterPermission;

    protected boolean skipLocationCheck;

    protected long discoveryStartedAt;

    protected int discoveryRestarts;
    /** A search ends after this at the latest (Android's own takes about 12 s, restarted at most twice). */
    static final long SEARCH_LIMIT_MS = 45_000;
    private int searchNo;

    protected final Map<String, String> seenDevices = new LinkedHashMap<String, String>();

    /** Whatever list is on screen re-renders through this. */
    public Runnable riflesChanged;

    /** Progress line of the currently visible screen/dialog. */
    public TextView progressView;

    // ================================================================ lifecycle

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopDiscovery();
    }

    public void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    public void message(String title, String text) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("OK", null).show();
    }

    // ================================================================ shell: side menu + page header

    protected View sidebar() {
        LinearLayout bar = Ui.vbox(this);
        bar.setBackgroundColor(Ui.MENU);
        View logo = new Widgets.Icon(this, Widgets.I_LOGO, 0xFFFFFFFF);
        logo.setBackgroundColor(Widgets.ORANGE);
        int pad = Ui.dp(this, 12);
        logo.setPadding(pad, pad, pad, pad);
        bar.addView(logo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)));
        int[] icons = menuIcons();
        int[] sections = menuSections();
        ScrollView sv = new ScrollView(this);
        LinearLayout items = Ui.vbox(this);
        sv.addView(items);
        for (int i = 0; i < icons.length; i++) {
            final int sec = sections[i];
            FrameLayout f = new FrameLayout(this);
            Widgets.Icon ic = new Widgets.Icon(this, icons[i], 0xFFE0E0E0);
            f.addView(ic, new FrameLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26), Gravity.CENTER));
            f.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { show(sec); }
            });
            f.setTag(sec);
            items.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 50)));
            menuItems.add(f);
        }
        bar.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView ver = Widgets.label(this, version(), 10, Ui.FG2);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        bar.addView(ver, Ui.matchWrap());
        return bar;
    }

    /** Installed version (from the manifest — the only place it is written). */
    public String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    protected void markMenu(int sec) {
        int top = menuOf(sec);
        for (View v : menuItems) v.setBackgroundColor((Integer) v.getTag() == top ? Ui.BG : Ui.MENU);
    }

    /** Page with a big title and an optional green action button on the right. */
    public LinearLayout page(String title, View back, View action, View extra) {
        LinearLayout v = Ui.vbox(this);
        v.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 12), 0);
        LinearLayout head = Ui.hbox(this);
        if (back != null) head.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32)));
        TextView t = Widgets.label(this, title.toUpperCase(), 21, Ui.FG);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(t, Ui.weight(1));
        if (extra != null) head.addView(extra);
        if (action != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 8);
            head.addView(action, lp);
        }
        v.addView(head, Ui.matchWrap());
        content.addView(v);
        return v;
    }

    /**
     * Table column: w > 0 — fixed width in dp (check boxes, icons); w < 0 — a share (-w) of the remaining
     * width. Text in cells shrinks to fit, so tables always fit the screen without sideways scrolling.
     */
    public LinearLayout.LayoutParams col(float w, int heightDp) {
        int h = heightDp > 0 ? Ui.dp(this, heightDp) : ViewGroup.LayoutParams.WRAP_CONTENT;
        return w > 0 ? new LinearLayout.LayoutParams(Ui.dp(this, w), h) : new LinearLayout.LayoutParams(0, h, -w);
    }

    public View headerCell(String s, float w) {
        Widgets.Fit t = Widgets.fit(this, s, 11, Ui.FG2, true);
        t.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        t.setLayoutParams(col(w, 0));
        return t;
    }

    public TextView cell(String s, float w, int color) {
        Widgets.Fit t = Widgets.fit(this, s, 13, color, true);
        t.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        t.setLayoutParams(col(w, 0));
        return t;
    }

    /** A centred view (dot, check box, icon) in a table column. */
    public View inCell(View v, float w, int sizeDp) {
        FrameLayout f = new FrameLayout(this);
        f.addView(v, new FrameLayout.LayoutParams(Ui.dp(this, sizeDp), Ui.dp(this, sizeDp), Gravity.CENTER));
        f.setLayoutParams(col(w, Math.max(sizeDp, 34)));
        return f;
    }

    public View teamDot(int team, int sizeDp) {
        return Ui.dot(this, team >= 0 && team < 4 ? Proto.TEAM_COLORS[team] : 0xFF6F787D, sizeDp);
    }

    // ================================================================ permissions & bluetooth

    protected boolean has(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    protected List<String> missingPermissions() {
        List<String> need = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (!has("android.permission.BLUETOOTH_SCAN")) need.add("android.permission.BLUETOOTH_SCAN");
            if (!has("android.permission.BLUETOOTH_CONNECT")) need.add("android.permission.BLUETOOTH_CONNECT");
        }
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        return need;
    }

    protected void withBluetooth(final Runnable action) {
        if (bt == null) { message("Bluetooth", "На этом телефоне нет Bluetooth."); return; }
        List<String> need = missingPermissions();
        if (!need.isEmpty() && Build.VERSION.SDK_INT >= 23) {
            pendingAfterPermission = action;
            requestPermissions(need.toArray(new String[0]), 1);
            return;
        }
        if (!bt.isEnabled()) {
            pendingAfterPermission = action;
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 2);
            } catch (SecurityException e) {
                toast("Включите Bluetooth вручную");
            }
            return;
        }
        action.run();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        Runnable r = pendingAfterPermission;
        pendingAfterPermission = null;
        List<String> still = missingPermissions();
        if (still.isEmpty()) {
            if (r != null) withBluetooth(r);
            return;
        }
        boolean btMissing = false, locMissing = false;
        for (String p : still) {
            if (p.contains("BLUETOOTH")) btMissing = true;
            if (p.contains("LOCATION")) locMissing = true;
        }
        String text = btMissing ? "Нужно разрешение «Устройства поблизости» — без него приложение не видит автоматы." : "";
        if (locMissing) {
            text += (text.length() > 0 ? "\n\n" : "") + "Нужна ТОЧНАЯ геолокация: Android показывает Bluetooth-устройства "
                    + "приложению только с ней. Приложение не определяет и никуда не передаёт ваше местоположение.";
        }
        new AlertDialog.Builder(this).setTitle("Не хватает разрешений").setMessage(text)
                .setPositiveButton("Настройки приложения", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                    }
                }).setNegativeButton("Отмена", null).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 2) {
            Runnable r = pendingAfterPermission;
            pendingAfterPermission = null;
            if (bt != null && bt.isEnabled() && r != null) r.run();
        }
        if (req == REQ_SAVE) {
            final File f = pendingSave;
            pendingSave = null;
            if (res != RESULT_OK || data == null || data.getData() == null || f == null) return;
            try {
                java.io.OutputStream os = getContentResolver().openOutputStream(data.getData(), "w");
                try { os.write(Files.read(f)); } finally { os.close(); }
                toast("Сохранено: " + f.getName());
            } catch (Exception e) {
                message("Не сохранилось", e.toString());
            }
        }
    }

    // ================================================================ files for other apps and from them

    private static final int REQ_SAVE = 61;
    private File pendingSave;

    /** A ready file (in ExportProvider.dir): save it where the user wants (Downloads by default), open it, or send it. */
    public void shareFile(final File f, final String subject) {
        String[] items = {"Сохранить на телефон…", "Открыть", "Отправить…"};
        new AlertDialog.Builder(this).setTitle(f.getName()).setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w == 0) saveAs(f); else if (w == 1) openFile(f); else sendFile(f, subject);
            }
        }).setNegativeButton("Закрыть", null).show();
    }

    /** System "save as" window: the user picks the folder (Downloads by default) and the name. */
    private void saveAs(File f) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(ExportProvider.mimeOf(f.getName()));
        i.putExtra(Intent.EXTRA_TITLE, f.getName());
        pendingSave = f;
        try {
            startActivityForResult(i, REQ_SAVE);
        } catch (Exception e) {
            pendingSave = null;
            toast("На телефоне нет окна сохранения файлов — используйте «Отправить»");
        }
    }

    private void openFile(File f) {
        Uri uri = ExportProvider.uriFor(this, f);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, ExportProvider.mimeOf(f.getName()));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (Exception e) {
            toast("Нет приложения, чтобы открыть такой файл — сохраните его или отправьте");
        }
    }

    private void sendFile(File f, String subject) {
        Uri uri = ExportProvider.uriFor(this, f);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(ExportProvider.mimeOf(f.getName()));
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.putExtra(Intent.EXTRA_SUBJECT, subject);
        i.setClipData(ClipData.newRawUri("", uri));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "Отправить"));
        } catch (Exception e) {
            toast("Нет приложения, чтобы отправить файл");
        }
    }

    /** System "open" window for a file of this app made on another phone; the answer comes to onActivityResult(req). */
    public void pickFile(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*"); // messengers save JSON under different types
        try {
            startActivityForResult(i, req);
        } catch (Exception e) {
            toast("На телефоне нет окна выбора файлов — откройте файл из Telegram или файлового менеджера через «Открыть с помощью»");
        }
    }

    /** A file opened with the app from elsewhere (Telegram, a file manager): "Открыть с помощью", "Поделиться"; or null. */
    public static Uri sharedUri(Intent i) {
        if (i == null) return null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) return i.getData();
        if (Intent.ACTION_SEND.equals(i.getAction())) return i.getParcelableExtra(Intent.EXTRA_STREAM);
        return null;
    }

    /** The whole content of a file another app gives. */
    public byte[] readUri(Uri uri) throws IOException {
        java.io.InputStream is = getContentResolver().openInputStream(uri);
        if (is == null) throw new IOException("файл не открылся");
        try {
            return Files.read(is);
        } finally {
            is.close();
        }
    }

    protected boolean locationOn() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            return lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return true;
        }
    }

    // ================================================================ discovery

    protected final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (BluetoothDevice.ACTION_FOUND.equals(a) || BluetoothDevice.ACTION_NAME_CHANGED.equals(a)) {
                BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (d == null) return;
                String name = i.getStringExtra(BluetoothDevice.EXTRA_NAME);
                try {
                    if (name == null) name = d.getName();
                } catch (SecurityException ignored) { }
                // only a device that answered this search is around now: Android also reports the name of one it
                // merely remembers (ACTION_NAME_CHANGED), switched off long ago; such a name only completes a
                // device found without one
                if (BluetoothDevice.ACTION_FOUND.equals(a)) answered.add(d.getAddress());
                if (!answered.contains(d.getAddress())) return;
                String prev = seenDevices.get(d.getAddress());
                if (name != null || prev == null) seenDevices.put(d.getAddress(), name == null ? "(без имени)" : name);
                if (name != null && name.toLowerCase(Locale.ROOT).startsWith("lw_rifle_v8")) addFound(d);
                setProgress("Поиск… автоматов: " + rifles.size() + " (Bluetooth-устройств вокруг: " + seenDevices.size() + ")");
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(a)) {
                if (!discovering) return; // a search already ended (the time limit) or stopped
                if (System.currentTimeMillis() - discoveryStartedAt < 5000 && discoveryRestarts < 2) {
                    discoveryRestarts++;
                    try {
                        // a restart Android refuses ends the search now, not never
                        if (bt.isDiscovering() || bt.startDiscovery()) return;
                    } catch (SecurityException ignored) { }
                }
                onDiscoveryFinished();
            }
        }
    };

    /** Rifles answering in the current search; the others are dropped from the list when it ends. */
    protected final java.util.Set<String> foundNow = new java.util.HashSet<String>();
    /** Devices of any kind that answered the current search (ACTION_FOUND). */
    private final java.util.Set<String> answered = new java.util.HashSet<String>();

    protected void addFound(BluetoothDevice d) {
        String mac = d.getAddress();
        foundNow.add(mac);
        for (Rifle r : rifles) if (r.mac.equals(mac)) { r.dev = d; return; }
        Rifle r = new Rifle();
        r.dev = d;
        r.mac = mac;
        int[] k = knownRifle(mac);
        if (k != null) {
            r.vals.put(Proto.P_ID, k[0]); r.vals.put(Proto.P_TEAM, k[1]); r.vals.put(Proto.P_DAMAGE, k[2]);
            r.vals.put(Proto.P_HEALTH, k[3]); r.vals.put(Proto.P_TYPE, k[4]);
            r.fromMemory = true;
        }
        r.status = "найден";
        rifles.add(r);
        sortRifles();
        notifyRifles();
    }

    /** full = read every setting (configuration page), otherwise ID/team/weapon only. */
    public void startDiscovery(final boolean full, final Runnable after) {
        if (busy || discovering) return;
        withBluetooth(new Runnable() {
            public void run() {
                if (!locationOn() && !skipLocationCheck) {
                    new AlertDialog.Builder(RifleActivity.this).setTitle("Геолокация выключена")
                            .setMessage("Android часто не показывает Bluetooth-устройства при выключенной геолокации. Включите её.")
                            .setPositiveButton("Открыть настройки", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface di, int w) {
                                    startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                                }
                            }).setNeutralButton("Искать всё равно", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface di, int w) {
                                    skipLocationCheck = true;
                                    startDiscovery(full, after);
                                }
                            }).setNegativeButton("Отмена", null).show();
                    return;
                }
                if (!receiverOn) {
                    IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_FOUND);
                    f.addAction(BluetoothDevice.ACTION_NAME_CHANGED);
                    f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
                    registerReceiver(receiver, f);
                    receiverOn = true;
                }
                seenDevices.clear();
                foundNow.clear();
                answered.clear();
                discoveryRestarts = 0;
                discoveryStartedAt = System.currentTimeMillis();
                fullReadAfterDiscovery = full;
                afterDiscovery = after;
                try {
                    if (bt.isDiscovering()) bt.cancelDiscovery();
                    discovering = bt.startDiscovery();
                } catch (SecurityException e) {
                    discovering = false;
                }
                if (!discovering) {
                    message("Поиск не запустился", "Проверьте, что Bluetooth и геолокация включены, и попробуйте ещё раз.");
                    return;
                }
                setProgress("Поиск автоматов… Автоматы должны быть включены и не подключены к повязке.");
                notifyRifles();
                // the end of a search is Android's message; should it never come, the search ends anyway, and the
                // list is brought up to date — or every later «Поиск» would wait for this one forever
                final int search = ++searchNo;
                ui.postDelayed(new Runnable() {
                    public void run() { if (discovering && search == searchNo) onDiscoveryFinished(); }
                }, SEARCH_LIMIT_MS);
            }
        });
    }

    protected void stopDiscovery() {
        try { if (bt != null && bt.isDiscovering()) bt.cancelDiscovery(); } catch (SecurityException ignored) { }
        if (receiverOn) {
            try { unregisterReceiver(receiver); } catch (Exception ignored) { }
            receiverOn = false;
        }
        discovering = false;
    }

    protected void onDiscoveryFinished() {
        stopDiscovery();
        setProgress("");
        // the list shows what is around now: a rifle switched off since the last search is gone; one with
        // settings changed but not written yet stays, marked, so the changes are not lost silently
        for (int i = rifles.size() - 1; i >= 0; i--) {
            Rifle r = rifles.get(i);
            if (foundNow.contains(r.mac)) continue;
            if (r.edits.isEmpty()) {
                rifles.remove(i);
            } else {
                r.dev = null;
                r.status = "не найден — изменения не записаны";
                r.kind = 2;
            }
        }
        notifyRifles();
        if (rifles.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("Автоматы должны быть включены и не подключены к повязке (режим поиска или настроек).\n\nДиагностика:\n");
            sb.append("• Поиск шёл: ").append((System.currentTimeMillis() - discoveryStartedAt) / 1000).append(" с\n");
            sb.append("• Bluetooth-устройств вокруг: ").append(seenDevices.size()).append('\n');
            int k = 0;
            for (Map.Entry<String, String> e : seenDevices.entrySet()) {
                if (k++ >= 8) { sb.append("   …\n"); break; }
                sb.append("   ").append(e.getValue()).append('\n');
            }
            sb.append("• Точная геолокация разрешена: ").append(has(Manifest.permission.ACCESS_FINE_LOCATION) ? "да" : "НЕТ").append('\n');
            sb.append("• Геолокация включена: ").append(locationOn() ? "да" : "НЕТ").append('\n');
            if (Build.VERSION.SDK_INT >= 31) {
                sb.append("• «Устройства поблизости»: ").append(has("android.permission.BLUETOOTH_SCAN") ? "да" : "НЕТ").append('\n');
            }
            message("Автоматы не найдены", sb.toString());
            return;
        }
        // every rifle found is read again, also the ones already in the list: since the last reading its ID, colour
        // or weapon may have been changed (on another phone, in the official app, in the rifle's own menu), and
        // the list must show the rifle as it is now
        final boolean full = fullReadAfterDiscovery;
        List<Rifle> todo = new ArrayList<Rifle>();
        for (Rifle r : rifles) {
            if (r.dev == null) continue;
            todo.add(r);
        }
        final Runnable after = afterDiscovery;
        if (todo.isEmpty()) { if (after != null) after.run(); return; }
        runBatch(full ? "Чтение настроек" : "Чтение ID", todo, new Op() {
            public String run(Rifle r, Link l) throws IOException {
                if (full) readAll(r, l); else readBasics(r, l);
                return "готов";
            }
        }, false, after);
    }

    // ================================================================ batch engine

    protected void readBasics(Rifle r, Link l) throws IOException {
        Proto.Param[] ps = {Proto.P_ID, Proto.P_TEAM, Proto.P_DAMAGE, Proto.P_HEALTH, Proto.P_TYPE};
        Map<Proto.Param, Integer> fresh = new LinkedHashMap<Proto.Param, Integer>();
        for (Proto.Param p : ps) fresh.put(p, l.readParam(p));
        r.vals.putAll(fresh);
        readDone(r);
    }

    /** Every setting, read into a fresh set: a setting not answered this time shows as unknown, not as it was. */
    protected void readAll(Rifle r, Link l) throws IOException {
        Map<Proto.Param, Integer> fresh = new LinkedHashMap<Proto.Param, Integer>();
        for (Proto.Param p : Proto.PARAMS) {
            try {
                fresh.put(p, l.readParam(p));
            } catch (IOException e) {
                if (p == Proto.P_ID || p == Proto.P_TEAM) throw e; // essential
            }
        }
        r.vals.clear();
        r.vals.putAll(fresh);
        r.fullRead = true;
        readDone(r);
    }

    /** The rifle's own values are in: changes the instructor made that it already has are no changes any more. */
    private void readDone(Rifle r) {
        r.fromMemory = false;
        for (Proto.Param p : new ArrayList<Proto.Param>(r.edits.keySet())) {
            if (r.edits.get(p).equals(r.vals.get(p))) r.edits.remove(p);
        }
        remember(r);
    }

    protected void remember(Rifle r) {
        onRifleBasics(r);
    }

    protected static int val(Rifle r, Proto.Param p, int def) {
        Integer v = r.vals.get(p);
        return v == null ? def : v;
    }

    public void notifyRifles() {
        if (riflesChanged != null) riflesChanged.run();
    }

    public void setProgress(final String s) {
        ui.post(new Runnable() {
            public void run() {
                if (progressView != null) {
                    progressView.setText(s);
                    progressView.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                }
            }
        });
    }

    public void setStatus(final Rifle r, final String s, final int kind) {
        ui.post(new Runnable() {
            public void run() {
                r.status = s;
                r.kind = kind;
                notifyRifles();
            }
        });
    }

    /**
     * Runs an operation on every rifle in turn. A rifle that fails (no connection, lost connection,
     * bad answer) is retried once and then skipped; everything already done stays saved.
     */
    public void runBatch(final String title, final List<Rifle> targets, final Op op, final boolean summary, final Runnable after) {
        if (busy || targets.isEmpty()) return;
        busy = true;
        cancelOp = false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        for (Rifle r : targets) { r.status = "в очереди"; r.kind = 0; }
        notifyRifles();
        new Thread(new Runnable() {
            public void run() {
                final List<Rifle> failed = new ArrayList<Rifle>();
                final Map<Rifle, String> errors = new LinkedHashMap<Rifle, String>();
                int n = 0;
                for (Rifle r : targets) {
                    if (cancelOp) { setStatus(r, "пропущен", 0); failed.add(r); errors.put(r, "остановлено"); continue; }
                    n++;
                    setProgress(title + ": " + n + " из " + targets.size() + " (" + r.title() + ")");
                    String err = null;
                    for (int attempt = 0; attempt < 2; attempt++) {
                        if (r.dev == null) { err = "не найден поиском"; break; }
                        setStatus(r, attempt == 0 ? "подключаюсь…" : "повторная попытка…", 3);
                        Link l = new Link(r.dev);
                        try {
                            l.open();
                            r.serial = l.serial;
                            r.fw = l.firmwareString();
                            String res = op.run(r, l);
                            setStatus(r, "✓ " + res, 1);
                            err = null;
                            break;
                        } catch (Throwable e) {
                            err = describe(e);
                        } finally {
                            l.close();
                        }
                        try { Thread.sleep(500); } catch (InterruptedException ignored) { }
                    }
                    if (err != null) {
                        failed.add(r);
                        errors.put(r, err);
                        // what the row shows was read before (maybe changed since): say so, not pass it off as now
                        setStatus(r, "✗ " + err + (r.fromMemory ? " · данные прошлого чтения" : ""), 2);
                    }
                }
                final int total = targets.size();
                ui.post(new Runnable() {
                    public void run() {
                        busy = false;
                        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        setProgress("");
                        sortRifles();
                        notifyRifles();
                        if (after != null) after.run();
                        if (summary || !failed.isEmpty()) summary(title, total, failed, errors, op, summary, after);
                    }
                });
            }
        }).start();
    }

    public static String describe(Throwable e) {
        String m = e.getMessage();
        if (e instanceof SecurityException) return "нет разрешения Bluetooth";
        if (m == null || m.length() == 0) return "нет связи";
        if (m.contains("read failed") || m.contains("socket might closed") || m.contains("timeout")) return "не подключился";
        if (m.contains("Broken pipe") || m.contains("closed")) return "связь оборвалась";
        return m;
    }

    protected void summary(final String title, int total, final List<Rifle> failed, Map<Rifle, String> errors,
                         final Op op, final boolean showSummary, final Runnable after) {
        StringBuilder sb = new StringBuilder();
        sb.append("Успешно: ").append(total - failed.size()).append(" из ").append(total).append(".");
        if (!failed.isEmpty()) {
            sb.append("\n\nНе получилось:");
            for (Map.Entry<Rifle, String> e : errors.entrySet()) sb.append("\n• ").append(e.getKey().title()).append(" — ").append(e.getValue());
            sb.append("\n\nУже выполненное сохранено. Проверьте, что автомат включён, не подключён к повязке и рядом, и повторите.");
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(title).setMessage(sb.toString()).setPositiveButton("OK", null);
        if (!failed.isEmpty()) {
            b.setNeutralButton("Повторить для неудачных", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    runBatch(title, new ArrayList<Rifle>(failed), op, showSummary, after);
                }
            });
        }
        b.show();
    }

    protected void sortRifles() {
        Collections.sort(rifles, new Comparator<Rifle>() {
            public int compare(Rifle a, Rifle b) {
                int ia = a.id() < 0 ? 999 : a.id(), ib = b.id() < 0 ? 999 : b.id();
                return ia != ib ? Integer.compare(ia, ib) : a.mac.compareTo(b.mac);
            }
        });
    }

    public List<Rifle> selected() {
        List<Rifle> l = new ArrayList<Rifle>();
        for (Rifle r : rifles) if (r.checked) l.add(r);
        return l;
    }

    protected boolean duplicate(Rifle r) {
        int n = 0;
        for (Rifle o : rifles) if (o.id() == r.id() && r.id() >= 0) n++;
        return n > 1;
    }

    public static List<Rifle> one(Rifle r) {
        List<Rifle> l = new ArrayList<Rifle>();
        l.add(r);
        return l;
    }

    // ================================================================ CONFIGURATION page

    /** Fire mode in two-three characters for tables: "1", "3", "авт". */
    public static String burstShort(int v) {
        return v == 255 ? "авто" : v == 1 ? "одиноч." : "оч. " + v;
    }

    public View iconCell(int icon, float w, View.OnClickListener l) {
        View f = inCell(new Widgets.Icon(this, icon, 0xFFE0E0E0), w, 20);
        f.setOnClickListener(l);
        return f;
    }

    public void paintTeamChips(List<TextView> chips, int sel) {
        for (int t = 0; t < chips.size(); t++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(this, 20));
            g.setColor(sel == t ? Proto.TEAM_COLORS[t] : 0x00000000);
            g.setStroke(Ui.dp(this, 2), Proto.TEAM_COLORS[t]);
            chips.get(t).setBackground(g);
            chips.get(t).setTextColor(sel == t ? 0xFF000000 : Ui.FG);
        }
    }

    public interface PickAction {
        void run(List<Rifle> selected, Dialog dlg);
    }

    /** List of rifles with check circles, search and one green action — like the official discovery dialog. */
    public Dialog pickRifles(String title, String action, final PickAction act) {
        return pickRifles(title, action, act, null);
    }

    /**
     * already: rifles already read into the game (address -> time of reading). They are marked in the list
     * and not selected by default; the rest of the found rifles are selected.
     */
    public Dialog pickRifles(String title, String action, final PickAction act, final Map<String, Long> already) {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout v = Ui.vbox(this);
        v.setBackgroundColor(0xFF23292D);
        v.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        LinearLayout head = Ui.hbox(this);
        Widgets.Icon back = new Widgets.Icon(this, Widgets.I_BACK, Ui.FG);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                if (busy) { cancelOp = true; toast("Останавливаю после текущего автомата"); return; }
                dlg.dismiss();
            }
        });
        head.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        head.addView(Widgets.label(this, title.toUpperCase(), 21, Ui.FG), Ui.weight(1));
        head.addView(Widgets.orange(this, "Поиск", new View.OnClickListener() {
            public void onClick(View x) { startDiscovery(false, null); }
        }));
        head.addView(new View(this), new LinearLayout.LayoutParams(Ui.dp(this, 10), 1));
        head.addView(Widgets.green(this, action, new View.OnClickListener() {
            public void onClick(View x) {
                if (busy || discovering) return;
                List<Rifle> sel = selected();
                if (sel.isEmpty()) { toast("Отметьте автоматы (сначала «Поиск»)"); return; }
                act.run(sel, dlg);
            }
        }));
        v.addView(head, Ui.matchWrap());
        final TextView inGame = Widgets.label(this, "", 13, Ui.OK);
        inGame.setVisibility(View.GONE);
        v.addView(inGame);
        final TextView prog = Widgets.label(this, "", 13, Widgets.ORANGE);
        prog.setVisibility(View.GONE);
        v.addView(prog);
        LinearLayout hrow = Ui.hbox(this);
        hrow.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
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
        hrow.addView(inCell(all, 36, 24));
        hrow.addView(headerCell("ID", -0.7f));
        hrow.addView(headerCell("Цвет", -0.7f));
        hrow.addView(headerCell("Оружие", -2.4f));
        hrow.addView(headerCell("Состояние", -4f));
        v.addView(hrow, Ui.matchWrap());
        final ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Widgets.ROW_LINE));
        lv.setDividerHeight(1);
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return rifles.size(); }
            public Object getItem(int i) { return rifles.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View cv, ViewGroup parent) {
                final Rifle r = rifles.get(pos);
                LinearLayout row = Ui.hbox(RifleActivity.this);
                row.setBackgroundColor(Widgets.ROW);
                row.setPadding(0, Ui.dp(RifleActivity.this, 3), 0, Ui.dp(RifleActivity.this, 3));
                final Widgets.CheckCircle cb = new Widgets.CheckCircle(RifleActivity.this);
                cb.setChecked(r.checked);
                row.addView(inCell(cb, 36, 24));
                row.addView(cell(r.id() >= 0 ? String.valueOf(r.id()) : "?", -0.7f, duplicate(r) ? Ui.ERR : Ui.FG));
                row.addView(inCell(teamDot(r.team(), 18), -0.7f, 18));
                row.addView(cell(Proto.weaponName(r.weapon()), -2.4f, Ui.FG));
                int c = r.kind == 1 ? Ui.OK : r.kind == 2 ? Ui.ERR : r.kind == 3 ? Widgets.ORANGE : Ui.MUTED;
                Long was = already != null ? already.get(r.mac) : null;
                String mark = was == null ? "" : "✓ УЖЕ В ИГРЕ, считан " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(was)) + " · ";
                if (was != null) row.setBackgroundColor(0xFF2E3A2F);
                TextView st = Widgets.label(RifleActivity.this, (duplicate(r) ? "⚠ ID повторяется · " : "") + mark + r.status, 13,
                        was != null && r.kind != 2 && r.kind != 3 ? Ui.OK : c);
                st.setSingleLine(true);
                st.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(st, col(-4f, 0));
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View x) { r.checked = !r.checked; cb.setChecked(r.checked); }
                });
                return row;
            }
        };
        lv.setAdapter(ad);
        final TextView empty = Widgets.label(this, "Нажмите «Поиск». Автоматы должны быть включены и не подключены к повязке "
                + "(режим поиска или настроек). Сопрягать их с телефоном не нужно.", 14, Ui.MUTED);
        v.addView(empty);
        v.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        dlg.setContentView(v);
        final Runnable prevChanged = riflesChanged;
        final TextView prevProgress = progressView;
        final java.util.Set<Rifle> seen = new java.util.HashSet<Rifle>();
        riflesChanged = new Runnable() {
            public void run() {
                // a rifle that appears in this dialog for the first time: select it unless it is already in the game
                for (Rifle r : rifles) if (seen.add(r)) r.checked = already == null || !already.containsKey(r.mac);
                if (already != null && !already.isEmpty()) {
                    int near = 0;
                    for (Rifle r : rifles) if (already.containsKey(r.mac)) near++;
                    inGame.setText("В игре уже " + already.size() + " автом. (рядом найдено " + near + "). Они выделены зелёным и не выбраны — "
                            + "отметьте, если нужно дочитать: повторное чтение ничего не задвоит.");
                    inGame.setVisibility(View.VISIBLE);
                }
                ad.notifyDataSetChanged();
                empty.setVisibility(rifles.isEmpty() ? View.VISIBLE : View.GONE);
            }
        };
        progressView = prog;
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) {
                riflesChanged = prevChanged;
                progressView = prevProgress;
                notifyRifles();
            }
        });
        dlg.setOnKeyListener(new DialogInterface.OnKeyListener() {
            public boolean onKey(DialogInterface d, int code, android.view.KeyEvent e) {
                if (code == android.view.KeyEvent.KEYCODE_BACK && busy) {
                    if (e.getAction() == android.view.KeyEvent.ACTION_UP) { cancelOp = true; toast("Останавливаю после текущего автомата"); }
                    return true;
                }
                return false;
            }
        });
        riflesChanged.run();
        dlg.show();
        if (rifles.isEmpty()) startDiscovery(false, null);
        return dlg;
    }

    // ================================================================ STATISTICS: games list

    public View backIcon() {
        Widgets.Icon back = new Widgets.Icon(this, Widgets.I_BACK, Ui.FG);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { onBackPressed(); }
        });
        return back;
    }
}
