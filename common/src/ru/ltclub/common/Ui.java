package ru.ltclub.common;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

/** Small helpers to build views in code (no XML layouts). */
public final class Ui {
    private Ui() {}

    // palette of the official LaserWar app (dark)
    public static final int BG = 0xFF202529;
    public static final int PANEL = 0xFF414A4F;
    public static final int MENU = 0xFF373F44;
    public static final int FG = 0xFFFFFFFF;
    public static final int FG2 = 0xFFCFD4D7;
    public static final int ACCENT = 0xFFE75735;
    public static final int OK = 0xFFA2C33E;
    public static final int ERR = 0xFFFF6E50;
    public static final int MUTED = 0xFF9AA3A8;

    // ---- sizing
    // Layouts are designed for a landscape screen about 400dp tall. Phones in landscape are often
    // lower (e.g. 360dp), so every size goes through one scale factor and the whole UI shrinks
    // evenly instead of overflowing. Text ignores the system "large font" setting: this is a dense
    // table app, and enlarged text breaks the columns into two lines.
    private static float density = -1;

    private static void init(Context c) {
        if (density > 0) return;
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        float shortDp = Math.min(m.widthPixels, m.heightPixels) / m.density;
        float k = Math.max(0.8f, Math.min(1f, shortDp / 400f));
        density = m.density * k;
    }

    /** Pixels per design dp (already scaled for small screens). */
    public static float density(Context c) {
        init(c);
        return density;
    }

    public static int dp(Context c, float v) {
        return Math.round(v * density(c));
    }

    /** Text size in design units (like sp, but scaled with the layout and not by the system font setting). */
    public static void size(TextView t, float sp) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * density(t.getContext()));
    }

    public static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        size(t, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static Button button(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static View dot(Context c, int color, int sizeDp) {
        View v = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        v.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp));
        lp.setMargins(dp(c, 4), 0, dp(c, 8), 0);
        v.setLayoutParams(lp);
        return v;
    }

    public static EditText number(Context c, int value) {
        EditText e = new EditText(c);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(value));
        e.setSelectAllOnFocus(true);
        return e;
    }

    public static Spinner spinner(Context c, String[] items, int sel) {
        Spinner s = new Spinner(c);
        ArrayAdapter<String> a = new ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        if (sel >= 0 && sel < items.length) s.setSelection(sel);
        return s;
    }

    public static void pad(View v, int dp) {
        int p = dp(v.getContext(), dp);
        v.setPadding(p, p, p, p);
    }

    public static String two(long v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    public static String clock(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return two(s / 3600) + ":" + two((s / 60) % 60) + ":" + two(s % 60);
    }
}
