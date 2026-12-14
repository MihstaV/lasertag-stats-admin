package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/** Warm-up: before the first marker it is separate; with noWarmup it is round 1 and counts in the total. */
public class W {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,List<long[]> ev){ ev.sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=100; l.parts.add(b.toByteArray()); return l; }
  public static void main(String[] a){
    List<long[]> A=new ArrayList<>(),B=new ArrayList<>();
    long t=10000;
    // 10 hits before the marker, blue marker on both, 10 hits after
    for(int i=0;i<10;i++){ A.add(new long[]{0x8E,0,0,t}); B.add(new long[]{0x80,1,10,t+7}); t+=1300; }
    t+=60000; A.add(new long[]{0x88,1,2,t}); A.add(new long[]{0x88,0,2,t+3000}); B.add(new long[]{0x88,1,2,t+500}); B.add(new long[]{0x88,3,2,t+3500}); t+=60000;
    B.add(new long[]{0x90,1,0,t}); t+=5000;
    for(int i=0;i<10;i++){ A.add(new long[]{0x8E,0,0,t}); B.add(new long[]{0x80,1,10,t+7}); t+=1300; }
    List<Analysis.RifleLog> logs=Arrays.asList(log("A",2,0,A),log("B",3,3,B));
    boolean ok=true;
    for(boolean nw:new boolean[]{false,true}) for(boolean nr:new boolean[]{false,true}){
      Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=nw?0:-1; s.noRounds=nr;
      Analysis.Result r=Analysis.analyze(logs,s,null,null,null,null,null,null);
      int hits=r.total.get("A").hitsGiven; boolean warm=r.warmup()!=null;
      System.out.println("noWarmup="+nw+" noRounds="+nr+": rounds="+r.rounds.size()+" warm="+warm+" total hits="+hits+" team B="+r.total.get("B").team);
      boolean sep=!nw && !nr; // "no rounds" without a marked start: one piece anyway
      ok&= sep ? (hits==10 && warm) : (hits==20 && !warm);
      ok&= r.total.get("B").team==3;
    }
    System.out.println(ok?"WARMUP OK":"WARMUP FAIL");
  }
}
