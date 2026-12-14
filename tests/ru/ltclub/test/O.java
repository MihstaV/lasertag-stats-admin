package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/** A shooter whose rifle was not read is no player unless marked; what he did to players stays. */
public class O {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  public static void main(String[] a){
    List<long[]> A=new ArrayList<>(); long t=10000;
    for(int i=0;i<3;i++){ A.add(new long[]{0x8E,77,0,t}); t+=2000; }
    for(int i=0;i<4;i++){ A.add(new long[]{0x80,(3<<6)|10,25,t}); t+=300; } // id 20 green, damage 25: 4 hits kill
    A.add(new long[]{0x84,0,0,t}); A.add(new long[]{0x90,1,0,t+20000});
    java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0); for(long[] e:A) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac="A"; l.id=2; l.team=0; l.maxHp=100; l.parts.add(b.toByteArray());
    boolean ok=true;
    for(boolean inc:new boolean[]{false,true}){
      Analysis.Settings s=new Analysis.Settings(); if(inc) s.includedShooters.add("id:20");
      Analysis.Result r=Analysis.analyze(Arrays.asList(l),s,null,null,null,null,null,null);
      Analysis.PlayerStats pa=r.total.get("A");
      Analysis.Round rd=r.rounds.get(0);
      System.out.println("included="+inc+": total="+r.total.keySet()+" outsiders="+r.outsiders.keySet()+" A deaths="+pa.deaths+" taken="+pa.dmgTakenEff+" killedBy="+pa.killedBy+" firstBlood="+(rd.firstBlood==null?null:rd.firstBlood.by));
      ok&=pa.deaths==1&&pa.dmgTakenEff==100&&pa.killedBy.containsKey("id:20");
      ok&= inc ? (r.total.containsKey("id:20")&&r.outsiders.isEmpty()&&rd.firstBlood!=null) : (!r.total.containsKey("id:20")&&r.outsiders.containsKey("id:20")&&rd.firstBlood==null&&!rd.players.containsKey("id:20"));
    }
    System.out.println(ok?"OUTSIDERS OK":"OUTSIDERS FAIL");
  }
}
