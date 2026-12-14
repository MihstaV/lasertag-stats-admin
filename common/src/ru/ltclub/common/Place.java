package ru.ltclub.common;

import android.view.View;
import android.widget.AbsListView;
import android.widget.ListView;
import android.widget.ScrollView;

/**
 * Where a list or a scrolling page stands. Pages are rebuilt from scratch after every change (and when the
 * admin comes back to them); without this the rebuilt list would open at the top. The key names what is
 * shown — a kit, a sound set, a game, a player: when it is something else, the list opens from the top.
 * One Place serves one list or one page.
 */
public final class Place {
    private String key;
    private int first, top;
    private ScrollView scroll;

    /** The rebuilt list (its adapter already set) opens at the rows where the previous one with this key stood. */
    public void keep(ListView lv, String key) {
        if (!key.equals(this.key)) {
            this.key = key;
            first = 0;
            top = 0;
        }
        if (first > 0 || top != 0) lv.setSelectionFromTop(first, top);
        lv.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int state) { }

            public void onScroll(AbsListView v, int f, int visible, int total) {
                View c = v.getChildAt(0);
                if (c == null) return; // not laid out yet: keep what was remembered
                first = f;
                top = c.getTop() - v.getPaddingTop();
            }
        });
    }

    /** The rebuilt page body opens at the height where the previous one with this key stood. */
    public void keep(final ScrollView sv, String key) {
        final int y = scroll != null && key.equals(this.key) ? scroll.getScrollY() : 0;
        this.key = key;
        scroll = sv;
        if (y > 0) sv.post(new Runnable() {
            public void run() { sv.scrollTo(0, y); }
        });
    }
}
