package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/** Kill streak (kills in one life) and first blood from the event log. */
public class K2 {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,List<long[]> ev){ ev.sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=100; l.damageIdx=15; l.parts.add(b.toByteArray()); return l; }
  public static void main(String[] a){
    // A (id 2, red) kills B, C, D (blue) one shot each (damage 100), then C kills A, then A kills B again
    Map<String,List<long[]>> ev=new LinkedHashMap<>(); for(String k:new String[]{"A","B","C","D"}) ev.put(k,new ArrayList<>());
    long t=10000; String[] victims={"B","C","D"};
    for(String v:victims){ ev.get("A").add(new long[]{0x8E,0,0,t}); ev.get(v).add(new long[]{0x80,(0<<6)|1,0|100,t+5}); ev.get(v).add(new long[]{0x84,0,0,t+300}); ev.get(v).add(new long[]{0x90,1,0,t+20000}); t+=5000; }
    // a few more hits so that rifles align: B shoots A twice, D shoots A
    for(int i=0;i<4;i++){ ev.get("B").add(new long[]{0x8E,0,0,t}); ev.get("A").add(new long[]{0x80,(1<<6)|1,(1<<7)|10,t+5}); t+=1000; }
    ev.get("C").add(new long[]{0x8E,0,0,t}); ev.get("A").add(new long[]{0x80,(1<<6)|2,(0<<7)|100,t+5}); ev.get("A").add(new long[]{0x84,0,0,t+300}); ev.get("A").add(new long[]{0x90,1,0,t+20000}); t+=30000;
    for(int i=0;i<3;i++){ ev.get("D").add(new long[]{0x8E,0,0,t+i*1000}); ev.get("A").add(new long[]{0x80,(1<<6)|3,(0<<7)|1,t+i*1000+5}); }
    for(int i=0;i<3;i++){ ev.get("C").add(new long[]{0x8E,0,0,t+5000+i*1000}); ev.get("A").add(new long[]{0x80,(1<<6)|2,(0<<7)|1,t+5000+i*1000+5}); }
    t+=10000;
    ev.get("A").add(new long[]{0x8E,0,0,t}); ev.get("B").add(new long[]{0x80,(0<<6)|1,0|100,t+5}); ev.get("B").add(new long[]{0x84,0,0,t+300});
    List<Analysis.RifleLog> logs=new ArrayList<>(); int[] ids={2,3,4,6}; int[] tm={0,1,1,1}; int i=0;
    for(String k:ev.keySet()){ logs.add(log(k,ids[i],tm[i],ev.get(k))); i++; }
    Analysis.Result r=Analysis.analyze(logs,new Analysis.Settings(),null,null,null,null,null,null);
    Analysis.PlayerStats A=r.total.get("A");
    System.out.println("A kills="+A.kills+" streak="+A.bestStreak+" unaligned="+r.unaligned.size()+" fb="+(r.rounds.get(0).firstBlood==null?null:r.rounds.get(0).firstBlood.by+"->"+r.rounds.get(0).firstBlood.to));
    System.out.println(A.kills==4&&A.bestStreak==3&&"A".equals(r.rounds.get(0).firstBlood.by)?"STREAK OK":"STREAK FAIL");
  }
}
