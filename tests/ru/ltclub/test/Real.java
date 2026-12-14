package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.Proto;
import java.util.*;
/** Runs the analysis on a real "JSON полный" export (rawLogParts) and prints what matters for checking. */
public class Real {
  public static void main(String[] a) throws Exception {
    org.json.JSONObject o=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])),"UTF-8"));
    org.json.JSONArray rs=o.getJSONArray("rifles"); List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<rs.length();i++){ org.json.JSONObject r=rs.getJSONObject(i); Analysis.RifleLog l=new Analysis.RifleLog();
      l.mac=r.getString("mac"); l.id=r.getInt("id"); l.team=r.getInt("team"); l.maxHp=r.getInt("maxHp"); l.tickMs=0; l.damageIdx=Proto.damageIndexOf(r.getInt("damage"));
      org.json.JSONArray p=r.getJSONArray("rawLogParts"); for(int k=0;k<p.length();k++) l.parts.add(Proto.unhex(p.getString(k))); logs.add(l); }
    Analysis.Result r=Analysis.analyze(logs,new Analysis.Settings(),null,null,null,null,null,null);
    for(String w:r.warnings) System.out.println("WARN "+w);
    System.out.println("rounds: "); for(Analysis.Round rd:r.rounds) System.out.println("  "+rd.title+" warm="+rd.warmup+" active="+rd.hasActivity());
    int noKiller=0, kills=0; for(Analysis.GameEvent e:r.events) if("kill".equals(e.type)){ if(e.by==null) noKiller++; else kills++; }
    long over=0; for(Analysis.PlayerStats p:r.total.values()) over+=p.overkill();
    System.out.println("kill events with killer="+kills+" without="+noKiller+" overkill total="+over);
    for(Analysis.PlayerStats p:Export.sorted(r.total.values())) System.out.println(String.format(Locale.US,"ID%-3d sh=%d hits=%d kills=%d deaths=%d dmg=%d over=%d taken=%d streak=%d admin=%d flags=%d/%d",p.id,p.shots,p.hitsGiven,p.kills,p.deaths,p.dmgGivenEff,p.overkill(),p.dmgTakenEff,p.bestStreak,p.adminDeaths,p.flagCaptures,p.flagDeliveries));
    if(a.length>1){ // the three JSON variants of this game, for size and format checks
      Store.Game g=new Store.Game(); g.title="Реальная игра"; g.gameId="real"; g.created=System.currentTimeMillis();
      java.io.File d=new java.io.File(a[1]); d.mkdirs();
      for(int m=0;m<3;m++){ java.io.File f=Export.json(d,r,g,m); System.out.println("json mode "+m+": "+f.length()/1024+" KB"); }
    }
  }
}
