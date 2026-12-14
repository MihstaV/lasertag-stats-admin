package ru.ltclub.common;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.UUID;

/**
 * One Bluetooth session with a rifle. Same sequence as the official app:
 * insecure RFCOMM (no pairing) -> 0x10 info -> 0x30 auth "1111" -> commands -> close.
 */
public class Link {
    public static class ProtoException extends IOException {
        public ProtoException(String m) { super(m); }
    }

    private final BluetoothDevice device;
    private BluetoothSocket socket;
    private InputStream in;
    private OutputStream out;

    public int fwVersion;
    public long serial;
    public int typeByte;

    public Link(BluetoothDevice device) {
        this.device = device;
    }

    public void open() throws IOException {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a != null) {
            try { a.cancelDiscovery(); } catch (SecurityException ignored) { }
        }
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                socket = device.createInsecureRfcommSocketToServiceRecord(UUID.fromString(Proto.SPP_UUID));
                socket.connect();
                in = socket.getInputStream();
                out = socket.getOutputStream();
                last = null;
                break;
            } catch (IOException e) {
                last = e;
                closeQuietly();
                sleep(400);
            }
        }
        if (last != null) throw last;
        byte[] info = command(Proto.CMD_INFO, new byte[0], 2000);
        if (info.length >= 9) {
            typeByte = info[1] & 0xFF;
            fwVersion = (info[3] & 0xFF) | ((info[4] & 0xFF) << 8);
            serial = (info[5] & 0xFFL) | ((info[6] & 0xFFL) << 8) | ((info[7] & 0xFFL) << 16) | ((info[8] & 0xFFL) << 24);
        }
        if (!isInBoot()) {
            byte[] pass = new byte[17];
            pass[0] = '1'; pass[1] = '1'; pass[2] = '1'; pass[3] = '1';
            commandAck(Proto.CMD_AUTH, pass, 2000);
        }
    }

    public boolean isInBoot() {
        return (((fwVersion + 60000) % 10000) / 100) == 0;
    }

    public String firmwareString() {
        String v = String.format("%05d", fwVersion + 60000);
        return v.substring(0, 1) + "." + v.substring(1, 3) + "." + v.substring(3);
    }

    public void close() {
        closeQuietly();
    }

    private void closeQuietly() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        socket = null; in = null; out = null;
    }

    /** Send command, return payload (without echo header and checksum). Retries like the official app. */
    public byte[] command(int cmd, byte[] data, int timeoutMs) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                return commandOnce(cmd, data, timeoutMs);
            } catch (IOException e) {
                last = e;
                if (socket == null) throw e;
                drain();
                sleep(150);
            }
        }
        throw last;
    }

    public void commandAck(int cmd, byte[] data, int timeoutMs) throws IOException {
        byte[] r = command(cmd, data, timeoutMs);
        if (r.length < 1 || (r[0] & 0xFF) != Proto.ACK) {
            throw new ProtoException(String.format("Команда %02X не подтверждена", cmd));
        }
    }

    private byte[] commandOnce(int cmd, byte[] data, int timeoutMs) throws IOException {
        if (out == null) throw new IOException("Нет соединения");
        out.write(Proto.frame(cmd, data));
        out.flush();
        long deadline = System.currentTimeMillis() + timeoutMs;
        // skip everything until the echo of our command byte ('n'/'f' busy bytes etc.)
        int b;
        do {
            b = readByte(deadline);
        } while (b != (cmd & 0xFF));
        int lo = readByte(deadline);
        int hi = readByte(deadline);
        int len = lo | (hi << 8);
        if (len <= 0 || len > 4096) throw new ProtoException("Неверная длина ответа " + len);
        byte[] payload = new byte[len];
        for (int i = 0; i < len; i++) payload[i] = (byte) readByte(deadline + 2000);
        int x = 0xFF ^ (cmd & 0xFF) ^ lo ^ hi;
        for (int i = 0; i < len - 1; i++) x ^= (payload[i] & 0xFF);
        if ((x & 0xFF) != (payload[len - 1] & 0xFF)) throw new ProtoException("Контрольная сумма не сошлась");
        byte[] res = new byte[len - 1];
        System.arraycopy(payload, 0, res, 0, len - 1);
        return res;
    }

    private int readByte(long deadline) throws IOException {
        while (true) {
            if (in == null) throw new IOException("Нет соединения");
            if (in.available() > 0) {
                int v = in.read();
                if (v < 0) throw new IOException("Соединение закрыто");
                return v;
            }
            if (System.currentTimeMillis() > deadline) throw new ProtoException("Автомат не ответил");
            sleep(5);
        }
    }

    private void drain() {
        try {
            sleep(100);
            while (in != null && in.available() > 0) in.read();
        } catch (IOException ignored) { }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    // ---- high level ----

    /** The rifle's firmware has no such parameter; reading it is skipped, writing it does nothing. */
    public static class Unsupported extends ProtoException {
        public Unsupported(Proto.Param p) { super("«" + p.title + "» нет в этой прошивке"); }
    }

    /** Firmware as the 5-digit number used by the official app's checks (9.02.08 -> 90208). */
    public int fw() {
        return fwVersion + 60000;
    }

    public boolean supports(Proto.Param p) {
        return Proto.supported(p.number, fw());
    }

    /** Value to send for this firmware, or null when the rifle has no such parameter. */
    public Integer rifleValue(Proto.Param p, int value) {
        if (!supports(p)) return null;
        return Proto.limitForFirmware(p.number, p.toRifle(value), fw());
    }

    public int readParam(Proto.Param p) throws IOException {
        if (!supports(p)) throw new Unsupported(p);
        byte[] r = command(Proto.CMD_READ_PARAM, new byte[]{(byte) p.number}, 1500);
        if (r.length < 3) throw new ProtoException("Короткий ответ параметра " + p.key);
        return p.fromRifle((r[1] & 0xFF) | ((r[2] & 0xFF) << 8));
    }

    /** Writes a parameter; returns false when this firmware has no such parameter and nothing was sent. */
    public boolean writeParam(Proto.Param p, int value) throws IOException {
        Integer v = rifleValue(p, value);
        if (v == null) return false;
        byte lo = (byte) (v & 0xFF);
        byte hi = p.word ? (byte) ((v >> 8) & 0xFF) : 0;
        commandAck(Proto.CMD_WRITE_PARAM, new byte[]{(byte) p.number, lo, hi}, 1500);
        return true;
    }

    /**
     * Replaces the characters stored in the rifle, as the PC program does: 0x34, then 0x32 for each character
     * (numbered from 1), then "settings done". Each character is a name and (parameter, value) pairs already
     * in the rifle's terms — see {@link #rifleValue}.
     */
    public void writeCharacters(List<String> names, List<List<int[]>> pairs, PageListener l) throws IOException {
        commandAck(Proto.CMD_CHARS_BEGIN, new byte[0], 5000);
        for (int i = 0; i < names.size(); i++) {
            commandAck(Proto.CMD_CHAR, Proto.characterPayload(i + 1, names.get(i), pairs.get(i)), 3000);
            if (l != null) l.onPage(i + 1, names.size());
        }
        finishConfig();
    }

    /** Sounds are written in pages of this many bytes. */
    public static final int SOUND_PAGE = 256;

    /**
     * One page of a sound, as the official apps do it: command 0x2C, [sound #][pages u16][page u16][256 bytes],
     * the rifle answers ACK. Pages are numbered from 1; data is 8-bit unsigned mono 11025 Hz.
     */
    public void writeSoundPage(int sound, int pages, int page, byte[] data, int off) throws IOException {
        byte[] d = new byte[5 + SOUND_PAGE];
        d[0] = (byte) sound;
        d[1] = (byte) pages;
        d[2] = (byte) (pages >> 8);
        d[3] = (byte) page;
        d[4] = (byte) (page >> 8);
        for (int i = 0; i < SOUND_PAGE; i++) d[5 + i] = off + i < data.length ? data[off + i] : (byte) 0x80;
        commandAck(Proto.CMD_SOUND_PAGE, d, 2000);
    }

    /** Must be sent after writing parameters (the official app does it). */
    public void finishConfig() throws IOException {
        commandAck(Proto.CMD_SYSTEM, new byte[]{(byte) 0xAA, 0x37, 0x00}, 2000);
    }

    public void clearStatistics() throws IOException {
        command(Proto.CMD_SYSTEM, new byte[]{0x14, 0x00, 0x00}, 3000);
    }

    public void demo() throws IOException {
        command(Proto.CMD_SYSTEM, new byte[]{0x15, 0x00, 0x00}, 2000);
    }

    public interface PageListener {
        void onPage(int page, int pagesTotal);
    }

    /** Reads the raw statistics log: concatenation of all 6-byte records. */
    public byte[] readLog(PageListener l) throws IOException {
        byte[] info = command(Proto.CMD_LOG_INFO, new byte[0], 2000);
        int pages = info.length > 11 ? (info[11] & 0xFF) : 128;
        if (pages <= 0) pages = 128;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        for (int p = 0; p < pages; p++) {
            byte[] page = command(Proto.CMD_LOG_PAGE, new byte[]{(byte) p}, 3000);
            if (page.length <= 1) break;
            int n = page.length - (page.length % 6);
            bos.write(page, 0, n);
            if (l != null) l.onPage(p, pages);
        }
        return bos.toByteArray();
    }
}
