package ru.ltclub.common;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Crash-safe file helpers: a write either fully replaces the file or leaves the old one untouched. */
public final class Files {
    private Files() {}

    public static void writeAtomic(File f, byte[] data) throws IOException {
        f.getParentFile().mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream os = new FileOutputStream(tmp);
        try {
            os.write(data);
            os.getFD().sync();
        } finally {
            os.close();
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("Не удалось сохранить " + f.getName());
        }
    }

    public static byte[] read(InputStream is) throws IOException {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        } finally {
            is.close();
        }
    }

    public static byte[] read(File f) throws IOException {
        return read(new FileInputStream(f));
    }

    public static String readText(File f) throws IOException {
        return new String(read(f), "UTF-8");
    }
}
