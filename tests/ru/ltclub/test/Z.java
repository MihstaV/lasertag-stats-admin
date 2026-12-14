package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/**
 * Kills by the remote, a grenade or the boss inside the fight (0.16): with the switch on, a death with nothing
 * before it in the fight is a death of nobody's, the health left is damage taken; the admin's kills in the last
 * 20 s of the fight and after it end the round and stay out. With the switch off nothing changes.
 */
public class Z {
  static int fails=0;
  static void eq(String what,Object got,Object want){ if(!String.valueOf(got).equals(String.valueOf(want))){ fails++; System.out.println("FAIL "+what+": "+got+" != "+want); } }

  static Analysis.Result run(M.G g,boolean count){
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=0; s.playRounds=true; s.adminKillsCount=count;
    return Analysis.analyze(g.logs(),s,null,null,null,null,null,null);
  }

  public static void main(String[] a){
    M.G g=new M.G();
    int[] fighters={10,12,13,14};
    for(int i=0;i<fighters.length;i++) g.rifle(fighters[i],i<2?0:3);
    g.rifle(11,3);
    g.fight(60_000,600_000,fighters);
    // player 11: three hits (30 lost), then the boss's remote in the middle of the fight
    for(int k=0;k<3;k++) g.hit(10,11,100_000+k*1000);
    g.ev.get(11).add(new long[]{0x84,0,0,200_000});
    g.ev.get(11).add(new long[]{0x90,0,0,205_000});
    // the admin ends the round: a kill 10 s before the fight's end, the mass kill after it
    g.ev.get(11).add(new long[]{0x84,0,0,590_000});
    g.ev.get(11).add(new long[]{0x90,0,0,595_000});
    for(int id:new int[]{10,11,12,13,14}) g.ev.get(id).add(new long[]{0x84,0,0,620_000});

    Analysis.Result on=run(g,true), off=run(g,false);
    Analysis.PlayerStats p=on.total.get("M11"), q=off.total.get("M11");
    eq("on: deaths",p.deaths,1); eq("on: of them by the admin",p.deathsByAdmin,1); eq("on: not counted",p.adminDeaths,2);
    eq("on: damage taken (30 by hits + 70 left)",p.dmgTakenEff,100);
    eq("off: deaths",q.deaths,0); eq("off: not counted",q.adminDeaths,3); eq("off: damage taken",q.dmgTakenEff,30);
    Analysis.GameEvent k=null;
    for(Analysis.GameEvent ge:on.events) if(Analysis.GameEvent.KILL.equals(ge.type)&&"M11".equals(ge.to)) k=ge;
    eq("on: the kill",k!=null?k.reason+" by "+k.by+" left "+k.damage:"none","admin by null left 70");
    // the other players: only the mass kill at the end, out either way
    int counted=0; for(Analysis.PlayerStats x:on.total.values()) if(!"M11".equals(x.key)) counted+=x.deathsByAdmin;
    eq("mass kill at the end counted",counted,0);
    System.out.println("  window "+on.rounds.get(0).fightFrom/1000+"…"+on.rounds.get(0).fightTo/1000+" s; M11 on: deaths "+p.deaths+", taken "+p.dmgTakenEff+"; off: deaths "+q.deaths+", taken "+q.dmgTakenEff);
    System.out.println(fails==0?"ADMIN OK":"ADMIN FAILURES "+fails);
  }
}
