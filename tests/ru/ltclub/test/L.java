package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.Proto;
import java.util.*;
/**
 * Another game left in the logs (0.14): the statistics were not cleared after a game on four of the rifles, then
 * the evening's game was played on six. Each log is [the old game][switch-on][this game]; one rifle was also
 * restarted in the middle of this game. The old game must stay out (its pieces match each other, not this game),
 * the restarted rifle's second piece must stand right after its first one, and no hit may land on the dead.
 */
public class L {
  static int fails=0;
  static void eq(String what,Object got,Object want){ if(!String.valueOf(got).equals(String.valueOf(want))){ fails++; System.out.println("FAIL "+what+": "+got+" != "+want); } }

  /** Pieces of a rifle's log: records {code, b1, b2, local t}, a switch-on before each. */
  static Analysis.RifleLog log(int id,int team,List<List<long[]>> pieces){
    java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();
    for(List<long[]> p:pieces){ M.rec(b,0x8F,0,0,0); p.sort((x,y)->Long.compare(x[3],y[3])); for(long[] e:p) M.rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]/25*25); }
    Analysis.RifleLog r=new Analysis.RifleLog(); r.mac="L"+id; r.id=id; r.team=team; r.maxHp=100; r.tickMs=0; r.parts.add(b.toByteArray());
    return r;
  }

  static List<long[]> shift(List<long[]> l,long from,long to,long by){
    List<long[]> out=new ArrayList<>(); for(long[] e:l) if(e[3]>=from&&e[3]<to) out.add(new long[]{e[0],e[1],e[2],e[3]+by}); return out;
  }

  public static void main(String[] a){
    int[] ids={10,11,12,13,14,15};
    // the old game: rifles 10–13, an hour of play with the same IDs, its own markers
    M.G old=new M.G(); old.rnd.setSeed(3);
    for(int i=0;i<4;i++) old.rifle(ids[i],i<2?0:3);
    old.marker(200_000); old.fight(300_000,1_500_000,new int[]{10,11,12,13});
    old.marker(1_600_000); old.fight(1_700_000,3_300_000,new int[]{10,11,12,13});
    // this game: all six, three markers; rifle 15 restarted at 1 900 s, back 20 s later
    M.G g=new M.G(); g.rnd.setSeed(11);
    for(int i=0;i<6;i++) g.rifle(ids[i],i<3?0:3);
    M.threeFights(g,ids);
    g.marker(1_800_000); g.fight(1_850_000,2_600_000,ids);
    int hits=0; for(List<long[]> l:g.ev.values()) for(long[] e:l) if(e[0]==0x80&&!(e[1]==((2<<6)|2)&&e[2]==((1<<7)|1))) hits++;
    List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<6;i++){
      int id=ids[i]; List<List<long[]>> pieces=new ArrayList<>();
      if(old.ev.containsKey(id)) pieces.add(old.ev.get(id));
      List<long[]> mine=g.ev.get(id);
      if(id==15){
        // shots and hits while it was off are lost: the other rifles' hits by it then are dropped from the test count
        pieces.add(shift(mine,0,1_900_000,0));
        pieces.add(shift(mine,1_920_000,Long.MAX_VALUE,-1_920_000+5_000));
      } else pieces.add(mine);
      logs.add(log(id,i<3?0:3,pieces));
    }
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=0; s.playRounds=true;
    Analysis.Result r=Analysis.analyze(logs,s,null,null,null,null,null,null);
    boolean warned=false; for(String w:r.warnings){ System.out.println("  W: "+w); if(w.contains("другая игра")) warned=true; }
    eq("warning about the other game",warned,true);
    for(Analysis.Seg sg:r.segments){
      if(sg.evs.size()<2) continue;
      boolean oldPiece=old.ev.containsKey(sg.rifle.id)&&sg.index==0;
      System.out.println("  ID "+sg.rifle.id+" #"+sg.index+" "+sg.kind+(sg.approx?" approx":"")+(sg.otherGame?" other game":"")+(sg.aligned?" at "+(sg.offset/1000)+" s":""));
      if(oldPiece){ eq("old piece ID "+sg.rifle.id+" out",sg.aligned,false); eq("old piece ID "+sg.rifle.id+" is another game",sg.otherGame,true); }
      else { eq("piece ID "+sg.rifle.id+" #"+sg.index+" in",sg.aligned,true); eq("piece ID "+sg.rifle.id+" #"+sg.index+" exact",sg.approx,false); }
    }
    // the restarted rifle: its second piece right where it was switched on again
    Analysis.Seg first=null, second=null, ref=null;
    for(Analysis.Seg sg:r.segments){ if(sg.rifle.id==15&&sg.index==0) first=sg; if(sg.rifle.id==15&&sg.index==1) second=sg; if(sg.rifle.id==14) ref=sg; }
    if(first!=null&&second!=null&&ref!=null) eq("restarted piece in place (s)",(second.offset-ref.offset)/1000,1915);
    // no hit on the dead: every hit of the game is in, and only those
    int taken=0; for(Analysis.PlayerStats p:r.total.values()) taken+=p.hitsTaken;
    for(Analysis.PlayerStats p:r.rounds.get(0).players.values()) if(r.rounds.get(0).warmup) taken+=p.hitsTaken;
    int dead=0; Map<String,Long> died=new HashMap<>();
    for(Analysis.GameEvent ge:r.events){
      if(Analysis.GameEvent.KILL.equals(ge.type)||Analysis.GameEvent.ADMIN_KILL.equals(ge.type)) died.put(ge.to,ge.g);
      else if(Analysis.GameEvent.RESPAWN.equals(ge.type)) died.remove(ge.to);
      else if(Analysis.GameEvent.HIT.equals(ge.type)&&died.containsKey(ge.to)&&ge.g-died.get(ge.to)>3000) dead++;
    }
    eq("hits on the dead",dead,0);
    System.out.println("  hits of this game in the logs "+hits+", in the analysis "+taken);
    eq("hits of this game",taken<=hits&&taken>=hits-60,true);

    System.out.println(fails==0?"LEFTOVER OK":"LEFTOVER FAILURES "+fails);
  }
}
