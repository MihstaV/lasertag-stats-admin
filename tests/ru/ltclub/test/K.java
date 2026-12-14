package ru.ltclub.test;
import ru.ltclub.admin.*;
import ru.ltclub.common.Proto;
import java.io.File; import java.nio.file.*; import java.util.*;
/** PC import of the 8 shipped characters and the kit scope logic. */
public class K {
    static int fails = 0;
    static void eq(String what, Object got, Object want) {
        if (!String.valueOf(got).equals(String.valueOf(want))) { fails++; System.out.println("FAIL " + what + ": " + got + " != " + want); }
    }
    public static void main(String[] a) throws Exception {
        final List<Kits.Preset> pc = new ArrayList<Kits.Preset>();
        File[] fs = new File(a[0]).listFiles(); Arrays.sort(fs);
        for (File f : fs) {
            PcImport.Result r = PcImport.parse(new String(Files.readAllBytes(f.toPath()), "UTF-8"));
            Kits.Preset p = new Kits.Preset(); p.name = r.name;
            for (Map.Entry<String,Integer> e : r.values.entrySet()) p.set(Proto.paramByKey(e.getKey()), e.getValue());
            pc.add(p);
            System.out.println(r.order + " " + r.name + " char=" + r.character + " " + r.values + (r.skipped.isEmpty() ? "" : " skipped " + r.skipped));
        }
        Kits.Preset sn = pc.get(1);
        eq("sniper name", sn.name, "Тактический - Снайпер");
        eq("sniper dmg", sn.get(Proto.P_DAMAGE), 13); eq("sniper rate", sn.get(Proto.P_FIRE_RATE), 120);
        eq("sniper shock", sn.get(Proto.paramByKey("ShockTime")), 800); eq("sniper sound", sn.get(Proto.P_CHAR_SOUND), 18);
        eq("sniper keep", sn.get(Proto.P_CHAR_KEEP), 1); eq("sniper uses FF", sn.uses(Proto.P_FF), false);
        Kits.Preset hero = pc.get(7);
        eq("hero FF", hero.get(Proto.P_FF), 255); eq("hero changes", hero.changes(), 1); eq("hero keep", hero.get(Proto.P_CHAR_KEEP), 0);
        List<int[]> pr = Kits.pairs(sn, null);
        StringBuilder sb = new StringBuilder(); for (int[] x : pr) sb.append(x[0]).append('=').append(x[1]).append(' ');
        System.out.println("pairs sniper: " + sb);
        eq("first pair keep", pr.get(0)[0], 129); eq("last pair sound", pr.get(pr.size()-1)[0], 128);

        File dir = Files.createTempDirectory("kits").toFile();
        Kits k = new Kits(dir, new Kits.Library() { public List<Kits.Preset> pcCharacters() { List<Kits.Preset> l = new ArrayList<Kits.Preset>(); for (Kits.Preset p : pc) l.add(p.copy()); return l; } });
        eq("first kit size", k.current().presets.size(), 8);
        Kits.Kit mp7 = k.current(); k.rename(mp7, "MP-7");
        Kits.Kit ak = k.newKit("AK-12", mp7);
        // AK sniper has its own damage
        Kits.Preset akSn = ak.find("тактический - снайпер");
        Kits.Preset akOrig = akSn.copy(); akOrig.id = akSn.id;
        akSn = akSn.copy(); akSn.id = akOrig.id; akSn.set(Proto.P_DAMAGE, 14);
        k.saveEdited(ak, akOrig, akSn, false);
        // edit MP-7 sniper: shock 800 -> 1000, add friendly fire, take out the sound, for all kits
        Kits.Preset mpSn = mp7.find("Тактический - Снайпер");
        Kits.Preset ed = mpSn.copy(); ed.id = mpSn.id;
        ed.set(Proto.paramByKey("ShockTime"), 1000); ed.set(Proto.P_FF, 255); ed.set(Proto.P_CHAR_SOUND, null);
        System.out.println(k.saveEdited(mp7, mpSn, ed, true));
        Kits.Preset akNow = ak.find("Тактический - Снайпер");
        eq("ak keeps own damage", akNow.get(Proto.P_DAMAGE), 14);
        eq("ak got shock", akNow.get(Proto.paramByKey("ShockTime")), 1000);
        eq("ak got FF", akNow.get(Proto.P_FF), 255);
        eq("ak sound removed", akNow.uses(Proto.P_CHAR_SOUND), false);
        eq("ak same position", ak.indexOf(akNow.id), 1);
        // rename in all kits
        Kits.Preset b = mp7.find("Тактический - Медик"); Kits.Preset e2 = b.copy(); e2.id = b.id; e2.name = "Медик";
        k.saveEdited(mp7, b, e2, true);
        eq("renamed in ak", ak.find("Медик") != null, true);
        // new preset for all kits, then a third kit that lacks it
        Kits.Kit m4 = k.newKit("M4A1", null);
        Kits.Preset np = new Kits.Preset(); np.name = "Бессмертный"; np.set(Proto.P_HEALTH, 999);
        System.out.println(k.saveEdited(mp7, null, np, true));
        eq("m4 got new", m4.presets.size(), 1); eq("ak got new", ak.find("бессмертный") != null, true);
        // order like
        Collections.reverse(ak.presets); k.orderLike(mp7);
        eq("ak order", ak.presets.get(0).name, mp7.presets.get(0).name);
        // order window: a preset from the end to the middle in one move, saved on "Готово"
        List<Kits.Preset> ord = new ArrayList<Kits.Preset>(mp7.presets);
        Kits.Preset last = ord.get(ord.size() - 1);
        Kits.moveTo(ord, ord.size() - 1, 2);
        eq("moved to 3rd", ord.indexOf(last), 2);
        Kits.moveTo(ord, 2, -5); eq("clamped to start", ord.indexOf(last), 0);
        Kits.moveTo(ord, 0, 999); eq("clamped to end", ord.indexOf(last), ord.size() - 1);
        Kits.moveTo(ord, ord.size() - 1, 2);
        eq("kit untouched before save", mp7.indexOf(last.id), mp7.presets.size() - 1);
        k.reorder(mp7, ord);
        eq("kit reordered", mp7.indexOf(last.id), 2);
        eq("reorder saved", new Kits(dir, null).kits.get(0).presets.get(2).name, last.name);
        boolean refused = false;
        try { k.reorder(mp7, ord.subList(1, ord.size())); } catch (java.io.IOException ex) { refused = true; }
        eq("reorder of another list refused", refused, true);
        // delete everywhere
        System.out.println(k.delete(mp7, mp7.find("Бессмертный"), true));
        eq("m4 empty", m4.presets.size(), 0);
        // reload from disk
        Kits k2 = new Kits(dir, null);
        eq("kits reloaded", k2.kits.size(), 3);
        eq("reloaded ak dmg", k2.kits.get(1).find("Тактический - Снайпер").get(Proto.P_DAMAGE), 14);
        eq("current is M4", k2.current().name, "M4A1");
        // kits to another phone: a file of two kits into a phone that has one of the same name
        byte[] file = Kits.exportFile(Arrays.asList(k2.kits.get(1), k2.kits.get(2)));
        File dir2 = Files.createTempDirectory("kits2").toFile();
        Kits other = new Kits(dir2, new Kits.Library() { public List<Kits.Preset> pcCharacters() { return new ArrayList<Kits.Preset>(); } });
        other.newKit(k2.kits.get(1).name, null);
        List<Kits.Kit> in = Kits.parseFile(new String(file, "UTF-8"));
        eq("file kits", in.size(), 2);
        eq("file keeps values", in.get(0).find("Тактический - Снайпер").get(Proto.P_DAMAGE), 14);
        eq("file kits get ids of their own", in.get(0).id.equals(k2.kits.get(1).id), false);
        System.out.println(other.addFromFile(in, false));
        eq("copy beside the same name", other.byName(k2.kits.get(1).name + " (2)") != null, true);
        eq("kits after copies", other.kits.size(), 4);
        System.out.println(other.addFromFile(Kits.parseFile(new String(file, "UTF-8")), true));
        eq("kits after replace", other.kits.size(), 4);
        eq("replaced presets", other.byName(k2.kits.get(1).name).presets.size(), k2.kits.get(1).presets.size());
        eq("replaced order", other.byName(k2.kits.get(1).name).presets.get(0).name, k2.kits.get(1).presets.get(0).name);
        eq("after reload", new Kits(dir2, null).byName(k2.kits.get(2).name).presets.size(), k2.kits.get(2).presets.size());
        boolean bad = false;
        try { Kits.parseFile("{\"format\":\"ltclub-game\"}"); } catch (java.io.IOException ex) { bad = true; }
        eq("a game is no kits file", bad, true);
        System.out.println(fails == 0 ? "KITS OK" : "KITS FAILURES " + fails);
    }
}
