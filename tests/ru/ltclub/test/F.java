package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.*;
import java.util.*;
/** Friendly fire and "каждый сам за себя"; a marker made of a non-hit event. */
public class F {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,long[][] ev){ java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=100; l.damageIdx=6; l.parts.add(b.toByteArray()); return l; }
  static int hb1(int id,int team){ return (team<<6)|(id>>1); } static int hb2(int id,int dmg){ return ((id&1)<<7)|dmg; }
  public static void main(String[] a){
    int fails=0;
    // A (id 3) and B (id 4) both red; C (id 7) blue. A shoots B 7 times x15 (kills him), and C twice.
    List<long[]> ea=new ArrayList<>(), eb=new ArrayList<>(), ec=new ArrayList<>();
    for(int i=0;i<9;i++) ea.add(new long[]{0x8E,0,0,1000+i*300});
    for(int i=0;i<7;i++) eb.add(new long[]{0x80,hb1(3,0),hb2(3,15),1010+i*300});
    eb.add(new long[]{0x84,0,0,1010+6*300+200});
    ec.add(new long[]{0x80,hb1(3,0),hb2(3,15),1010+7*300}); ec.add(new long[]{0x80,hb1(3,0),hb2(3,15),1010+8*300});
    // a non-hit marker: event 0x9A 05 00 at the same moment on all rifles, then more play
    for(List<long[]> l:Arrays.asList(ea,eb,ec)) l.add(0,new long[]{0x9A,5,0,500});
    List<Analysis.RifleLog> logs=Arrays.asList(log("A",3,0,ea.toArray(new long[0][])),log("B",4,0,eb.toArray(new long[0][])),log("C",7,1,ec.toArray(new long[0][])));
    Analysis.Settings s=new Analysis.Settings(); s.markerHitOn=false; s.markerEventOn=true; s.markerCode=0x9A; s.markerB1=5;
    Analysis.Result r=Analysis.analyze(logs,s,null,null,null,null,null);
    Analysis.PlayerStats pa=r.total.get("A");
    System.out.println("team play: hits="+pa.hitsGiven+" ff="+pa.friendlyHits+" ffDmg="+pa.friendlyDmg+" ffKills="+pa.friendlyKills+" kills="+pa.kills+" boundaries="+r.boundaries.size()+" rounds="+r.rounds.size());
    if(pa.friendlyHits!=7||pa.friendlyDmg!=100||pa.friendlyKills!=1||pa.kills!=1) { fails++; System.out.println("FAIL team"); }
    if(r.boundaries.isEmpty()) { fails++; System.out.println("FAIL marker event not found"); }
    Analysis.RoundMark m=new Analysis.RoundMark(); m.wholeGame=true;
    Analysis.Result r2=Analysis.analyze(logs,s,null,null,null,null,Arrays.asList(m));
    Analysis.PlayerStats pb=r2.total.get("A");
    System.out.println("ffa: hits="+pb.hitsGiven+" ff="+pb.friendlyHits+" kills="+pb.kills);
    if(pb.friendlyHits!=0||pb.kills!=1||pb.hitsGiven!=9) { fails++; System.out.println("FAIL ffa"); }
    System.out.println(fails==0?"FFA OK":"FFA FAILURES "+fails);
  }
}
