package ru.ltclub.admin;

import java.io.IOException;
import java.util.Locale;

import ru.ltclub.common.Link;

/**
 * Writes the 61 sounds into one rifle, page by page, each page confirmed by the rifle.
 *
 * Progress ("fingerprint|sound|page" of the last confirmed page) is saved every 20 pages and at the end of
 * every sound. A later write of the same data continues from there; a different set starts from the beginning.
 * If the rifle refuses to continue in the middle, the progress is dropped and the next attempt starts over.
 * No Android code here: tested on a PC with a simulated rifle.
 */
public final class SoundWriter {
    private SoundWriter() {}

    public interface Progress {
        String get(String mac);
        void put(String mac, String value);
        void remove(String mac);
        void status(String s);
        boolean cancelled();
    }

    public static final class Result {
        public int pagesSent;
        public long ms;
        public boolean resumed;
    }

    public static Result write(Link l, String mac, byte[][] data, String fp, Progress pr) throws IOException {
        int slots = data.length;
        int total = 0;
        for (byte[] d : data) total += d.length / Link.SOUND_PAGE;
        int fromSound = 1, fromPage = 1;
        String saved = pr.get(mac);
        if (saved != null) {
            String[] p = saved.split("\\|");
            if (p.length == 3 && p[0].equals(fp)) {
                try {
                    fromSound = Integer.parseInt(p[1]);
                    fromPage = Integer.parseInt(p[2]) + 1;
                    if (fromSound < 1 || fromSound > slots) { fromSound = 1; fromPage = 1; }
                    else if (fromPage > data[fromSound - 1].length / Link.SOUND_PAGE) { fromSound++; fromPage = 1; }
                } catch (NumberFormatException e) {
                    fromSound = 1;
                    fromPage = 1;
                }
            }
        }
        Result res = new Result();
        res.resumed = fromSound > 1 || fromPage > 1;
        int done = 0;
        for (int i = 0; i < fromSound - 1 && i < slots; i++) done += data[i].length / Link.SOUND_PAGE;
        done += fromPage - 1;
        long t0 = System.currentTimeMillis();
        boolean first = true;
        for (int snd = fromSound; snd <= slots; snd++) {
            byte[] d = data[snd - 1];
            int pages = d.length / Link.SOUND_PAGE;
            for (int pg = snd == fromSound ? fromPage : 1; pg <= pages; pg++) {
                if (pr.cancelled()) throw new IOException("остановлено — при повторе продолжится со звука " + snd);
                try {
                    l.writeSoundPage(snd, pages, pg, d, (pg - 1) * Link.SOUND_PAGE);
                } catch (Link.ProtoException e) {
                    if (first && res.resumed) {
                        pr.remove(mac);
                        throw new IOException("автомат не принял продолжение — повтор начнёт запись заново");
                    }
                    throw e;
                }
                first = false;
                done++;
                res.pagesSent++;
                if (res.pagesSent % 20 == 0 || pg == pages) pr.put(mac, fp + "|" + snd + "|" + pg);
                if (res.pagesSent % 8 == 0) {
                    long el = System.currentTimeMillis() - t0;
                    int left = Math.round((total - done) * (el / (float) res.pagesSent) / 1000f);
                    pr.status(String.format(Locale.US, "звук %d из %d · %d%% · осталось ≈ %d:%02d",
                            snd, slots, done * 100 / Math.max(1, total), left / 60, left % 60));
                }
            }
        }
        pr.remove(mac);
        res.ms = System.currentTimeMillis() - t0;
        return res;
    }
}
