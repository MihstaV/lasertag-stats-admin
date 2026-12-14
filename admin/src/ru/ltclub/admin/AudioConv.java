package ru.ltclub.admin;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import ru.ltclub.common.Files;

/**
 * Audio for the rifle: anything Android can decode (mp3, wav, m4a/aac, ogg, flac…) or the microphone,
 * turned into 8-bit unsigned mono PCM at 11025 Hz.
 *
 * Steps: decode -> mix to mono -> band-limit and resample (windowed sinc, no aliasing) -> optional trim of
 * silence at the ends -> optional normalising to a loud but clean level -> 8 bit.
 * The math (mono/resample/trim/normalise/8-bit) is plain Java and is tested on a PC.
 */
public final class AudioConv {
    private AudioConv() {}

    /** Decoded audio: mono samples in -1..1 and their rate. */
    public static final class Pcm {
        public float[] s;
        public int rate;

        Pcm(float[] s, int rate) { this.s = s; this.rate = rate; }
    }

    // ------------------------------------------------------------ decoding

    public static Pcm decode(Context ctx, Uri uri) throws IOException {
        byte[] head;
        java.io.InputStream is = ctx.getContentResolver().openInputStream(uri);
        if (is == null) throw new IOException("Файл не открывается");
        byte[] all = Files.read(is);
        head = all;
        if (head.length > 12 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F') {
            Pcm p = parseWav(all);
            if (p != null) return p;
        }
        return decodeCodec(ctx, uri);
    }

    /** Plain WAV (PCM 8/16/24/32 bit or float), any number of channels. Null if it is some other kind. */
    public static Pcm parseWav(byte[] b) {
        if (b.length < 44 || b[8] != 'W' || b[9] != 'A' || b[10] != 'V' || b[11] != 'E') return null;
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        int p = 12, fmt = -1, ch = 0, rate = 0, bits = 0, dataOff = -1, dataLen = 0;
        while (p + 8 <= b.length) {
            String id = new String(b, p, 4);
            int sz = bb.getInt(p + 4);
            if (sz < 0) break;
            if (id.equals("fmt ") && p + 24 <= b.length) {
                fmt = bb.getShort(p + 8) & 0xFFFF;
                ch = bb.getShort(p + 10) & 0xFFFF;
                rate = bb.getInt(p + 12);
                bits = bb.getShort(p + 22) & 0xFFFF;
                if (fmt == 0xFFFE && sz >= 26) fmt = bb.getShort(p + 32) & 0xFFFF; // extensible: real format in the GUID
            } else if (id.equals("data")) {
                dataOff = p + 8;
                dataLen = Math.min(sz, b.length - dataOff);
                break;
            }
            p += 8 + sz + (sz & 1);
        }
        if (dataOff < 0 || ch <= 0 || rate <= 0 || (fmt != 1 && fmt != 3)) return null;
        int bps = bits / 8;
        if (bps < 1 || bps > 4) return null;
        int frames = dataLen / (bps * ch);
        float[] out = new float[frames];
        for (int f = 0; f < frames; f++) {
            float sum = 0;
            for (int c = 0; c < ch; c++) {
                int o = dataOff + (f * ch + c) * bps;
                float v;
                if (fmt == 3 && bps == 4) v = bb.getFloat(o);
                else if (bps == 1) v = ((b[o] & 0xFF) - 128) / 128f;
                else if (bps == 2) v = bb.getShort(o) / 32768f;
                else if (bps == 3) v = (((b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8) | (b[o + 2] << 16))) / 8388608f;
                else v = bb.getInt(o) / 2147483648f;
                sum += v;
            }
            out[f] = sum / ch;
        }
        return new Pcm(out, rate);
    }

    /** Any other format through the phone's own decoders. */
    private static Pcm decodeCodec(Context ctx, Uri uri) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(ctx, uri, null);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new IOException("В файле нет звука");
            ex.selectTrack(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            FloatList out = new FloatList();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            long guard = System.currentTimeMillis() + 60000;
            while (!outDone) {
                if (System.currentTimeMillis() > guard) throw new IOException("Слишком долгая расшифровка файла");
                if (!inDone) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer buf = codec.getInputBuffer(ii);
                        int n = ex.readSampleData(buf, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (oi >= 0) {
                    ByteBuffer buf = codec.getOutputBuffer(oi);
                    buf.position(info.offset);
                    buf.limit(info.offset + info.size);
                    java.nio.ShortBuffer sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer();
                    int frames = sb.remaining() / Math.max(1, ch);
                    for (int f = 0; f < frames; f++) {
                        float sum = 0;
                        for (int c = 0; c < ch; c++) sum += sb.get(f * ch + c) / 32768f;
                        out.add(sum / ch);
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            return new Pcm(out.toArray(), rate);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Телефон не смог прочитать этот файл: " + e.getMessage());
        } finally {
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Exception ignored) { }
            ex.release();
        }
    }

    // ------------------------------------------------------------ conversion (plain Java)

    /** Resample with a windowed-sinc filter; when going down it also removes what 11 kHz cannot carry. */
    public static float[] resample(float[] x, int from, int to) {
        if (from == to) return x.clone();
        double ratio = (double) to / from;
        int n = (int) Math.floor(x.length * ratio);
        float[] y = new float[n];
        double fc = Math.min(1.0, ratio) * 0.95; // cutoff relative to the input Nyquist
        int half = 24;
        double step = 1.0 / ratio;
        for (int i = 0; i < n; i++) {
            double t = i * step;
            int c = (int) Math.floor(t);
            double sum = 0, wsum = 0;
            int span = (int) Math.ceil(half / fc);
            for (int k = c - span + 1; k <= c + span; k++) {
                double d = t - k;
                double a = fc * d;
                double sinc = Math.abs(a) < 1e-9 ? 1 : Math.sin(Math.PI * a) / (Math.PI * a);
                double w = 0.5 + 0.5 * Math.cos(Math.PI * d / (span + 1)); // Hann window
                double coef = fc * sinc * w;
                wsum += coef;
                if (k >= 0 && k < x.length) sum += x[k] * coef;
            }
            y[i] = (float) (wsum != 0 ? sum / wsum : 0);
        }
        return y;
    }

    /** Cut silence at both ends (keeps a few ms so the sound does not start with a click). */
    public static float[] trimSilence(float[] x, float threshold) {
        int a = 0, b = x.length - 1;
        while (a < x.length && Math.abs(x[a]) < threshold) a++;
        while (b > a && Math.abs(x[b]) < threshold) b--;
        if (a >= b) return new float[0];
        int margin = 110; // 10 ms at 11025 Hz
        a = Math.max(0, a - margin);
        b = Math.min(x.length - 1, b + margin);
        float[] y = new float[b - a + 1];
        System.arraycopy(x, a, y, 0, y.length);
        return y;
    }

    /** Scale so the loudest peak reaches the target level. */
    public static float[] normalize(float[] x, float target) {
        float peak = 0;
        for (float v : x) peak = Math.max(peak, Math.abs(v));
        if (peak < 1e-4) return x.clone();
        float k = target / peak;
        float[] y = new float[x.length];
        for (int i = 0; i < x.length; i++) y[i] = x[i] * k;
        return y;
    }

    public static byte[] to8bit(float[] x) {
        byte[] b = new byte[x.length];
        for (int i = 0; i < x.length; i++) {
            int v = Math.round(x[i] * 128f) + 128; // exact inverse of from8bit: editing never degrades a sound
            b[i] = (byte) Math.max(0, Math.min(255, v));
        }
        return b;
    }

    public static float[] from8bit(byte[] b) {
        float[] x = new float[b.length];
        for (int i = 0; i < b.length; i++) x[i] = ((b[i] & 0xFF) - 128) / 128f;
        return x;
    }

    /** The whole chain for an imported file or a recording. */
    public static byte[] toRifle(Pcm p, boolean trim, boolean loud) {
        float[] x = resample(p.s, p.rate, SoundLib.RATE);
        if (trim) x = trimSilence(x, 0.02f);
        if (loud) x = normalize(x, 0.95f);
        return to8bit(x);
    }

    // ------------------------------------------------------------ microphone and playback

    /** Microphone recording at 44.1 kHz (supported on every phone); stop() returns the samples. */
    public static final class Recorder {
        private AudioRecord rec;
        private volatile boolean running;
        private final FloatList data = new FloatList();
        private Thread th;
        public static final int RATE = 44100;

        public void start() throws IOException {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("Микрофон недоступен");
            running = true;
            rec.startRecording();
            th = new Thread(new Runnable() {
                public void run() {
                    short[] buf = new short[2048];
                    while (running) {
                        int n = rec.read(buf, 0, buf.length);
                        synchronized (data) { for (int i = 0; i < n; i++) data.add(buf[i] / 32768f); }
                        if (data.size() > RATE * 30) running = false; // 30 s at most
                    }
                }
            });
            th.start();
        }

        public Pcm stop() {
            running = false;
            try { th.join(1000); } catch (InterruptedException ignored) { }
            try { rec.stop(); } catch (Exception ignored) { }
            rec.release();
            synchronized (data) { return new Pcm(data.toArray(), RATE); }
        }
    }

    private static AudioTrack playing;
    private static String playingKey;
    /** Called on the main thread whenever playback starts or ends (play buttons show ▶ or ■). */
    public static Runnable onChange;

    /** Play rifle-format sound (or a part of it) through the phone. */
    public static void play(byte[] pcm, int from, int to) {
        play("", pcm, from, to);
    }

    /** key names what plays (a slot, a pack sound), so its button can show ■ while it plays. */
    public static synchronized void play(String key, byte[] pcm, int from, int to) {
        stopQuietly();
        int n = Math.max(0, Math.min(pcm.length, to) - from);
        if (n < 64) { changed(); return; }
        final AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, SoundLib.RATE, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_8BIT, n, AudioTrack.MODE_STATIC);
        t.write(pcm, from, n);
        t.setNotificationMarkerPosition(n);
        t.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
            public void onMarkerReached(AudioTrack track) {
                synchronized (AudioConv.class) { if (playing != track) return; }
                stop();
            }
            public void onPeriodicNotification(AudioTrack track) { }
        }, new android.os.Handler(android.os.Looper.getMainLooper()));
        t.play();
        playing = t;
        playingKey = key;
        changed();
    }

    public static synchronized boolean isPlaying(String key) {
        return playing != null && key != null && key.equals(playingKey);
    }

    /** ▶ starts, ■ stops: the same button for one sound. */
    public static void toggle(String key, byte[] pcm) {
        if (isPlaying(key)) stop(); else if (pcm != null) play(key, pcm, 0, pcm.length);
    }

    public static void stop() {
        stopQuietly();
        changed();
    }

    private static synchronized void stopQuietly() {
        if (playing != null) {
            try { playing.stop(); } catch (Exception ignored) { }
            playing.release();
            playing = null;
            playingKey = null;
        }
    }

    private static void changed() {
        final Runnable r = onChange;
        if (r == null) return;
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) r.run();
        else new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    /** Growable float array. */
    static final class FloatList {
        private float[] a = new float[8192];
        private int n;

        void add(float v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            a[n++] = v;
        }

        int size() { return n; }

        float[] toArray() { return java.util.Arrays.copyOf(a, n); }
    }

    static byte[] concat(byte[] a, byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(a.length + b.length);
        o.write(a, 0, a.length);
        o.write(b, 0, b.length);
        return o.toByteArray();
    }
}
