package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/** Overkill with different starting health: 100-damage weapon on 200, bonus 125, boss 999. */
public class H {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,int maxHp,List<long[]> ev){ ev.sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=maxHp; l.parts.add(b.toByteArray()); return l; }
  static long t=10000;
  /** shooter A (id 2, red) kills the victim with the given hits */
  static void life(List<long[]> A,List<long[]> V,int... dmg){ for(int d:dmg){ A.add(new long[]{0x8E,0,0,t}); V.add(new long[]{0x80,1,d,t+5}); t+=700; } V.add(new long[]{0x84,0,0,t-700+300}); V.add(new long[]{0x90,1,0,t+5000}); t+=10000; }
  static long check(int maxHp,int[]... lives){ List<long[]> A=new ArrayList<>(),V=new ArrayList<>(); t=10000; for(int[] l:lives) life(A,V,l);
    Analysis.Result r=Analysis.analyze(Arrays.asList(log("A",2,0,100,A),log("V",3,1,maxHp,V)),new Analysis.Settings(),null,null,null,null,null,null);
    Analysis.PlayerStats v=r.total.get("V"); return v.dmgTakenRaw-v.dmgTakenEff; }
  public static void main(String[] a){
    boolean ok=true; long o;
    o=check(100,new int[]{100,100}); System.out.println("200 hp, 100+100: overkill "+o+" (0)"); ok&=o==0;
    o=check(100,new int[]{40,40,40}); System.out.println("100 hp, 40x3: overkill "+o+" (20)"); ok&=o==20;
    o=check(100,new int[]{50,50,25},new int[]{100,25}); System.out.println("125 hp twice: overkill "+o+" (0)"); ok&=o==0;
    o=check(100,new int[]{75,75,75,75,75,75,75,75,75,75,75,75,75,75}); System.out.println("999 boss, 75x14=1050: overkill "+o+" (51)"); ok&=o==51;
    o=check(100,new int[]{30,30,30,30,30,30,30}); System.out.println("200 hp, 30x7=210: overkill "+o+" (10)"); ok&=o==10;
    System.out.println(ok?"HP OK":"HP FAIL");
  }
}
