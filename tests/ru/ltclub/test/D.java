package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/** Double health (more than the setting) and a death from radiation after a hit. */
public class D {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,List<long[]> ev){ ev.sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=100; l.damageIdx=6; l.parts.add(b.toByteArray()); return l; }
  public static void main(String[] a){
    List<long[]> A=new ArrayList<>(), B=new ArrayList<>();
    // A (id 2, red) hits B (blue, really 200 health) 14 times x15 = 210: B dies on the 14th
    long t=10000;
    for(int i=0;i<14;i++){ A.add(new long[]{0x8E,0,0,t}); B.add(new long[]{0x80,1,15,t+5}); t+=1500; }
    B.add(new long[]{0x84,0,0,t-1500+200}); B.add(new long[]{0x90,1,0,t+20000}); t+=30000;
    // then A hits B twice, B loses health to radiation 5 s later and dies: nobody's kill
    for(int i=0;i<3;i++){ A.add(new long[]{0x8E,0,0,t}); B.add(new long[]{0x80,1,15,t+5}); t+=1000; }
    B.add(new long[]{0x8A,0xD8,0xFF,t+5000}); B.add(new long[]{0x84,0,0,t+5100});
    Analysis.Result r=Analysis.analyze(Arrays.asList(log("A",2,0,A),log("B",3,1,B)),new Analysis.Settings(),null,null,null,null,null,null);
    Analysis.PlayerStats pa=r.total.get("A");
    System.out.println("A dmg eff="+pa.dmgGivenEff+" raw="+pa.dmgGivenRaw+" kills="+pa.kills+"  B deaths="+r.total.get("B").deaths);
    System.out.println(pa.dmgGivenEff==245&&pa.kills==1&&r.total.get("B").deaths==2?"HEALTH OK":"HEALTH FAIL"); // 200 health found from the log: 10 overkill
  }
}
