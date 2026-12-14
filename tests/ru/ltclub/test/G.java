package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/** A rifle that matched nobody in time is left out, and included when the instructor says so. */
public class G {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,List<long[]> ev){ java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=100; l.damageIdx=6; l.parts.add(b.toByteArray()); return l; }
  public static void main(String[] a){
    List<long[]> ea=new ArrayList<>(), eb=new ArrayList<>(), ex=new ArrayList<>();
    // A (id 3, red) and B (id 4, blue) exchange hits; B's clock started 5 s later
    for(int i=0;i<10;i++){ long t=20000+i*1000; ea.add(new long[]{0x8E,0,0,t}); eb.add(new long[]{0x80,(0<<6)|1,(1<<7)|15,t-5000+8}); }
    // X (id 9) only shoots, nobody's log has its hits
    for(int i=0;i<30;i++) ex.add(new long[]{0x8E,0,0,3000+i*700});
    List<Analysis.RifleLog> logs=Arrays.asList(log("A",3,0,ea),log("B",4,1,eb),log("X",9,0,ex));
    Analysis.Settings s=new Analysis.Settings();
    Analysis.Result r=Analysis.analyze(logs,s,null,null,null,null,null,null);
    Analysis.PlayerStats x=r.total.get("X");
    System.out.println("before: unaligned="+r.unaligned.size()+" X shots="+(x==null?0:x.shots));
    List<Analysis.Anchor> f=new ArrayList<>(); f.add(new Analysis.Anchor("X",r.unaligned.get(0).index,0));
    Analysis.Result r2=Analysis.analyze(logs,s,null,null,null,null,null,f);
    Analysis.PlayerStats x2=r2.total.get("X");
    System.out.println("after: unaligned="+r2.unaligned.size()+" X shots="+x2.shots+" A hits="+r2.total.get("A").hitsGiven);
    System.out.println(r2.unaligned.isEmpty()&&x2.shots==30&&(x==null||x.shots==0)?"FORCE OK":"FORCE FAIL");
  }
}
