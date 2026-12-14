package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/**
 * Rounds without markers, the warm-up as the first rounds, and a rifle whose clock ticks in 10 ms (newer firmware):
 * four fights 6 min apart, a few stray hits before the game, rifle C logs in 10 ms ticks.
 */
public class N {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  static Analysis.RifleLog log(String mac,int id,int team,List<long[]> ev,int tick){ ev.sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0);
    for(long[] e:ev) rec(b,(int)e[0],(int)e[1],(int)e[2], tick==10 ? e[3]/10 : e[3]/25*25);
    Analysis.RifleLog l=new Analysis.RifleLog(); l.mac=mac; l.id=id; l.team=team; l.maxHp=100; l.tickMs=0; l.parts.add(b.toByteArray()); return l; }
  public static void main(String[] a){
    Random rnd=new Random(5);
    List<List<long[]>> ev=new ArrayList<>(); for(int i=0;i<3;i++) ev.add(new ArrayList<>());
    int[] ids={2,3,4}; int[] team={0,1,1};
    long t=60_000;
    for(int i=0;i<8;i++){ ev.get(0).add(new long[]{0x8E,77,0,t}); ev.get(1).add(new long[]{0x80,(0<<6)|1,10,t+8}); t+=700; } // stray hits before the game
    t=600_000;
    for(int f=0;f<4;f++){
      long end=t+300_000;
      for(;t<end;t+=900+rnd.nextInt(900)){ int sh=rnd.nextInt(3); int v=sh==0?1+rnd.nextInt(2):0;
        ev.get(sh).add(new long[]{0x8E,77,0,t}); ev.get(v).add(new long[]{0x80,(team[sh]<<6)|(ids[sh]>>1),((ids[sh]&1)<<7)|10,t+8}); }
      t+=360_000; // 6-min break
    }
    List<Analysis.RifleLog> logs=Arrays.asList(log("A",2,0,ev.get(0),1),log("B",3,1,ev.get(1),1),log("C",4,1,ev.get(2),10));
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=2;
    Analysis.Result r0=Analysis.analyze(logs,s,null,null,null,null,null,null);
    int auto=r0.boundaries.size(); // no markers: no boundaries until the instructor asks
    List<Analysis.Anchor> man=new ArrayList<>(); for(long g:Analysis.suggestBoundaries(r0,s)) man.add(r0.anchorFor(g)); // «По перерывам»
    Analysis.Result r=Analysis.analyze(logs,s,null,man,null,null,null,null);
    System.out.println("before the button: "+auto+" boundaries, the button added "+man.size());
    boolean cAligned=true; for(Analysis.Seg sg:r.segments) if(sg.rifle.mac.equals("C")&&!sg.evs.isEmpty()&&!sg.aligned) cAligned=false;
    int game=0; for(Analysis.Round rd:r.gameRounds()) game++;
    Analysis.Round w=r.warmup();
    int warmHits=0; if(w!=null) for(Analysis.PlayerStats p:w.players.values()) warmHits+=p.hitsGiven;
    int totalHits=0; for(Analysis.PlayerStats p:r.total.values()) totalHits+=p.hitsGiven;
    System.out.println("C aligned="+cAligned+" boundaries="+r.boundaries.size()+" game rounds="+game+" warm-up hits="+warmHits+" total hits="+totalHits+" C shots="+r.total.get("C").shots);
    boolean ok=auto==0 && cAligned && game==2 && w!=null && warmHits>8 && r.total.get("C").shots>0;
    System.out.println(ok?"ROUNDS OK":"ROUNDS FAIL");
  }
}
