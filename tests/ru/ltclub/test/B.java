package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.Proto;
import java.util.*;
/**
 * Play and fight windows (0.13) on the real game of 25.10.2026: B <"JSON полный" of that game>.
 * As a new game: warm-up = 2, rounds only from play. The rifles have markers only around one break, the
 * instructor set the rounds with «По перерывам»: the test presses it too. The specification's table was made
 * from the 0.10.3 export, whose clock differs a little from today's alignment: times are compared after one
 * common shift (the median over the 8 fights).
 */
public class B {
  static int fails=0;
  static String clock(long ms){ long s=Math.abs(ms)/1000; return (ms<0?"−":"")+s/60+":"+String.format("%02d",s%60); }
  public static void main(String[] a) throws Exception {
    org.json.JSONObject o=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])),"UTF-8"));
    org.json.JSONArray rs=o.getJSONArray("rifles"); List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<rs.length();i++){ org.json.JSONObject r=rs.getJSONObject(i); Analysis.RifleLog l=new Analysis.RifleLog();
      l.mac=r.getString("mac"); l.id=r.getInt("id"); l.team=r.getInt("team"); l.maxHp=r.getInt("maxHp"); l.tickMs=0; l.damageIdx=Proto.damageIndexOf(r.getInt("damage"));
      org.json.JSONArray p=r.getJSONArray("rawLogParts"); for(int k=0;k<p.length();k++) l.parts.add(Proto.unhex(p.getString(k))); logs.add(l); }
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=2; s.playRounds=true;
    Analysis.Result r0=Analysis.analyze(logs,s,null,null,null,null,null,null);
    List<Analysis.Anchor> man=new ArrayList<>(); for(long g:Analysis.suggestBoundaries(r0,s)) man.add(r0.anchorFor(g)); // «По перерывам»
    Analysis.Result r=Analysis.analyze(logs,s,null,man,null,null,null,null);
    System.out.println("players of the game: "+r.gamePlayers+", «По перерывам» added "+man.size()+" boundaries");

    // the 8 fights of the table: {start, end}, s
    long[][] want={{-3576,-3088},{-2722,-1958},{-1155,-126},{423,1417},{2573,3192},{3832,4567},{5235,6100},{6757,7505}};
    List<long[]> play=new ArrayList<>();
    for(long[] f:r.fights) if(Analysis.isPlay(r,s,f[0],f[1]+1)) play.add(f);
    if(play.size()!=8){ fails++; System.out.println("FAIL fights that are play: "+play.size()+", want 8"); }
    long zero=0;
    if(play.size()==8){ long[] d=new long[8]; for(int i=0;i<8;i++) d[i]=play.get(i)[0]-want[i][0]*1000; Arrays.sort(d); zero=d[4]; }
    for(long[] f:r.fights) System.out.println("  fight "+clock(f[0]-zero)+" … "+clock(f[1]-zero)+" hits "+f[2]+(Analysis.isPlay(r,s,f[0],f[1]+1)?"  PLAY":""));
    for(Analysis.Boundary b:r.boundaries) System.out.println("  boundary "+clock(b.g-zero)+(b.markerRifles>0?" markers on "+b.markerRifles+" rifles":"")+(b.manual?" manual":"")+(b.enabled?"":" off")+(b.inWarmup?" in warm-up":""));

    // windows: exactly the fights of play of the round (the warm-up: its two fights); against the table — for reference
    long[][] wins={{want[0][0],want[1][1]},want[2],want[3],want[4],want[5],want[6],want[7]};
    double sum=0, sum26=0; int k=0;
    for(int i=0;i<r.rounds.size();i++){
      Analysis.Round rd=r.rounds.get(i);
      String w=rd.hasFight()?clock(rd.fightFrom-zero)+" … "+clock(rd.fightTo-zero)+String.format(Locale.US,", %.1f мин",(rd.fightTo-rd.fightFrom)/60000.0):"нет";
      if(!rd.hasActivity()) continue;
      long from=i==0?Long.MIN_VALUE:rd.startG, to=i+1<r.rounds.size()?r.rounds.get(i+1).startG:Long.MAX_VALUE, a0=Long.MAX_VALUE, b0=Long.MIN_VALUE;
      for(long[] f:play) if(f[0]>=from&&f[0]<to){ a0=Math.min(a0,f[0]); b0=Math.max(b0,f[1]); }
      boolean ok=rd.hasFight()&&a0!=Long.MAX_VALUE&&Math.abs(rd.fightFrom-a0)<=1000&&Math.abs(rd.fightTo-b0)<=1000;
      String table=k<wins.length?String.format(Locale.US,", от таблицы ТЗ %+d / %+d с",(rd.fightFrom-zero)/1000-wins[k][0],(rd.fightTo-zero)/1000-wins[k][1]):"";
      System.out.println("  "+rd.title+" from "+(rd.startG==Long.MIN_VALUE?"—":clock(rd.startG-zero))+" window "+w+table);
      if(!ok){ fails++; System.out.println("FAIL window of "+rd.title+" is not its fights of play"); }
      k++;
      if(!rd.warmup&&rd.hasFight()){ sum+=(rd.fightTo-rd.fightFrom)/60000.0; if(k>2) sum26+=(rd.fightTo-rd.fightFrom)/60000.0; }
    }
    if(r.gameRounds().size()!=6||r.warmup()==null){ fails++; System.out.println("FAIL want the warm-up and 6 rounds, got "+r.gameRounds().size()+" rounds"); }
    System.out.println(String.format(Locale.US,"fightMin of rounds 1–6: %.1f; of rounds 2–6 (the «матчи» of the 0.10.3 export, ТЗ: about 66): %.1f",sum,sum26));
    Map<Integer,Integer> hp=new TreeMap<>();
    for(Analysis.Round rd:r.rounds) for(Analysis.PlayerStats p:rd.players.values()) hp.merge(p.startHp,1,Integer::sum);
    System.out.println("startHp of players in rounds (0 = unknown): "+hp);
    // the total is still the sum of the rounds without the warm-up
    int hits=0,kills=0,sh=0,sk=0;
    for(Analysis.PlayerStats p:r.total.values()){ hits+=p.hitsGiven; kills+=p.kills; }
    List<Analysis.Round> parts=new ArrayList<>(r.rounds); parts.add(r.unassigned);
    for(Analysis.Round rd:parts) if(!rd.warmup) for(Analysis.PlayerStats p:rd.players.values()) if(r.total.containsKey(p.key)){ sh+=p.hitsGiven; sk+=p.kills; }
    if(hits!=sh||kills!=sk){ fails++; System.out.println("FAIL total "+hits+"/"+kills+" != rounds "+sh+"/"+sk); }
    // a game read before 0.13 keeps its rounds: without playRounds the same boundaries give the same rounds as before
    Analysis.Settings old=new Analysis.Settings(); old.warmupRounds=2;
    Analysis.Result ro=Analysis.analyze(logs,old,null,man,null,null,null,null);
    System.out.println("the same game before 0.13: "+ro.gameRounds().size()+" rounds");
    System.out.println(fails==0?"PLAY OK":"PLAY FAILURES "+fails);
  }
}
