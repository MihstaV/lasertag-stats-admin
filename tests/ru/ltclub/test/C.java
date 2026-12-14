package ru.ltclub.test;
import ru.ltclub.common.Proto;
import java.nio.file.*; import java.util.*; import java.util.regex.*;
/** Checks the display-name table against the official app's dictionary and the 0x32 payload layout. */
public class C {
    public static void main(String[] a) throws Exception {
        String src = new String(Files.readAllBytes(Paths.get(a[0])), "UTF-8");
        Matcher m = Pattern.compile("valueOf\\((\\d+)\\), Byte.valueOf\\((-?\\d+)\\)").matcher(src);
        int n = 0, bad = 0;
        while (m.find()) {
            char c = (char) Integer.parseInt(m.group(1));
            byte want = (byte) Integer.parseInt(m.group(2));
            byte got = Proto.displayName(String.valueOf(c))[0];
            n++; if (got != want) { bad++; System.out.println("MISMATCH " + c + " " + got + " " + want); }
        }
        System.out.println("dictionary entries " + n + ", mismatches " + bad);
        List<int[]> pv = new ArrayList<int[]>();
        pv.add(new int[]{129, 1}); pv.add(new int[]{3, 100}); pv.add(new int[]{15, 800});
        byte[] d = Proto.characterPayload(2, "Снайпер", pv);
        System.out.println("len " + d.length + " idx " + d[0] + " name[0] " + d[1] + " pad " + d[16] + " p0 " + (d[17]&0xFF) + "," + (d[18]&0xFF) + " v0 " + d[19] + " p2 " + (d[25]&0xFF) + " v2 " + ((d[27]&0xFF)|((d[28]&0xFF)<<8)) + " tail " + d[29]);
        Proto.Param h = Proto.paramByKey("HelmetHueOnHitted");
        for (int v = 0; v <= 8; v++) if (h.fromRifle(h.toRifle(v)) != v) System.out.println("41 roundtrip fail " + v);
        System.out.println("41: 3 -> " + h.toRifle(3) + ", 676 -> " + h.fromRifle(676));
        Proto.Param as = Proto.paramByKey("AutoStart");
        System.out.println("13: on -> " + as.toRifle(1) + ", raw 0 -> " + as.fromRifle(0));
        System.out.println("gates 9.0276: 40 " + Proto.supported(40, 90276) + " 42 " + Proto.supported(42, 90276) + "; 9.0205: 42 " + Proto.supported(42, 90205) + " 37lim " + Proto.limitForFirmware(37, 2, 90205) + "; 9.0100: 41 " + Proto.supported(41, 90100));
    }
}
