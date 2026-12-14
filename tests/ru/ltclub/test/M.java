package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/**
 * Small composition (fight windows and play, 0.13): a duel is play and has a window; a check of the rifles before
 * a 3 on 3 and a demonstration at the briefing are no rounds and take no place of the warm-up.
 */
public class M {
  static int fails=0;
  static void eq(String what,Object got,Object want){ if(!String.valueOf(got).equals(String.valueOf(want))){ fails++; System.out.println("FAIL "+what+": "+got+" != "+want); } }
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }

  /** Rifles of a synthetic game: 10 damage a hit, the 10th hit of a life kills, back in the game 5 s later. */
  static class G {
    final Map<Integer,List<long[]>> ev=new LinkedHashMap<>(); final Map<Integer,Integer> team=new HashMap<>(), hp=new HashMap<>(); final Map<Integer,Long> deadUntil=new HashMap<>();
    final Random rnd=new Random(7);
    void rifle(int id,int t){ ev.put(id,new ArrayList<>()); team.put(id,t); hp.put(id,100); deadUntil.put(id,0L); }
    boolean alive(int id,long t){ return deadUntil.get(id)<=t; }
    void hit(int by,int to,long t){
      ev.get(by).add(new long[]{0x8E,77,0,t});
      ev.get(to).add(new long[]{0x80,(team.get(by)<<6)|(by>>1),((by&1)<<7)|10,t+8});
      int h=hp.get(to)-10; hp.put(to,h);
      if(h<=0){ ev.get(to).add(new long[]{0x84,0,0,t+300}); ev.get(to).add(new long[]{0x90,0,0,t+5000}); hp.put(to,100); deadUntil.put(to,t+5000); }
    }
    /** The remote's marker on every rifle (ID 5, yellow, damage 1). */
    void marker(long t){ for(List<long[]> l:ev.values()) l.add(new long[]{0x80,(2<<6)|(5>>1),((5&1)<<7)|1,t}); }
    /** Players of different teams shoot each other, a hit every 0.9–1.8 s. */
    void fight(long from,long to,int[] ids){
      for(long t=from;t<to;t+=900+rnd.nextInt(900)){
        int by=ids[rnd.nextInt(ids.length)]; if(!alive(by,t)) continue;
        List<Integer> foes=new ArrayList<>(); for(int x:ids) if(!team.get(x).equals(team.get(by))&&alive(x,t)) foes.add(x);
        if(!foes.isEmpty()) hit(by,foes.get(rnd.nextInt(foes.size())),t);
      }
    }
    List<Analysis.RifleLog> logs(){
      List<Analysis.RifleLog> out=new ArrayList<>();
      for(Map.Entry<Integer,List<long[]>> en:ev.entrySet()){
        List<long[]> l=en.getValue(); l.sort((x,y)->Long.compare(x[3],y[3]));
        java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0);
        for(long[] e:l) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]/25*25);
        Analysis.RifleLog r=new Analysis.RifleLog(); r.mac="M"+en.getKey(); r.id=en.getKey(); r.team=team.get(en.getKey()); r.maxHp=100; r.tickMs=0; r.parts.add(b.toByteArray());
        out.add(r);
      }
      return out;
    }
  }

  static Analysis.Result run(G g,int warmup,boolean play){
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=warmup; s.playRounds=play;
    return Analysis.analyze(g.logs(),s,null,null,null,null,null,null);
  }

  /** Three fights after markers, as in a club game: the warm-up is the first of them. */
  static void threeFights(G g,int[] p){
    g.marker(300_000); g.fight(400_000,700_000,p);
    g.marker(800_000); g.fight(900_000,1_200_000,p);
    g.marker(1_300_000); g.fight(1_400_000,1_700_000,p);
  }

  static void checkGame(String name,Analysis.Result r){
    eq(name+": game rounds",r.gameRounds().size(),2);
    Analysis.Round w=r.warmup();
    eq(name+": warm-up",w!=null,true);
    if(w!=null) eq(name+": warm-up window starts at the first fight",w.hasFight()&&w.fightFrom>=390_000&&w.fightFrom<=410_000,true);
    int hits=0,kills=0,sum=0,sumK=0;
    for(Analysis.PlayerStats p:r.total.values()){ hits+=p.hitsGiven; kills+=p.kills; }
    for(Analysis.Round rd:r.gameRounds()){
      eq(name+": "+rd.title+" window",rd.hasFight(),true);
      for(Analysis.PlayerStats p:rd.players.values()){ sum+=p.hitsGiven; sumK+=p.kills; if(p.deaths>0) eq(name+": startHp "+p.id+" in "+rd.title,p.startHp,100); }
    }
    eq(name+": total = rounds (hits)",hits,sum); eq(name+": total = rounds (kills)",kills,sumK);
    for(Analysis.Round rd:r.rounds) System.out.println("  "+name+" "+rd.title+" warm="+rd.warmup+" window="+(rd.hasFight()?rd.fightFrom/1000+"…"+rd.fightTo/1000+" s":"нет"));
  }

  public static void main(String[] a){
    // 4. duel 1 on 1: play, the window is found
    G d=new G(); d.rifle(10,0); d.rifle(11,3); d.fight(60_000,360_000,new int[]{10,11});
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=0; s.playRounds=true;
    Analysis.Result rd=Analysis.analyze(d.logs(),s,null,null,null,null,null,null);
    eq("duel is play",Analysis.isPlay(rd,s,Long.MIN_VALUE,Long.MAX_VALUE),true);
    Analysis.Round only=rd.rounds.get(0);
    eq("duel window",only.hasFight()&&only.fightTo-only.fightFrom>=250_000,true);

    // 5. 3 on 3, the rifles checked first: everybody shoots at two kits nobody picked, two players once hit each other
    G c=new G(); int[] p={10,11,12,13,14,15};
    for(int i=0;i<p.length;i++) c.rifle(p[i],i<3?0:3);
    c.rifle(20,3); c.rifle(21,0);
    long t=60_000;
    for(int k=0;k<60;k++,t+=1000){ int to=k%2==0?20:21; if(c.alive(to,t)) c.hit(p[k%6],to,t); }
    c.hit(10,13,t); c.hit(13,10,t+1500);
    threeFights(c,p);
    Analysis.Result rc=run(c,1,true);
    eq("check of the rifles is no play",Analysis.isPlay(rc,new Analysis.Settings(),0,200_000),false);
    checkGame("3x3",rc);
    eq("3x3 before 0.13: the check took the warm-up",run(c,1,false).gameRounds().size(),3);

    // 6. demonstration at the briefing: the instructor hits several players, nobody shoots back
    G m=new G(); int[] q={10,11,12,13,14};
    for(int i=0;i<q.length;i++) m.rifle(q[i],i<3?0:3);
    m.rifle(30,0);
    t=60_000;
    for(int k=0;k<40;k++,t+=1500) m.hit(30,q[k%5],t);
    threeFights(m,q);
    Analysis.Result rm=run(m,1,true);
    eq("demonstration is no play",Analysis.isPlay(rm,new Analysis.Settings(),0,200_000),false);
    checkGame("demo",rm);

    System.out.println(fails==0?"SMALL OK":"SMALL FAILURES "+fails);
  }
}
