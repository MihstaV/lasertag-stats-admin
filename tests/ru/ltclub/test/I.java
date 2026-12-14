package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/**
 * A game opened on another phone (0.14): the full JSON export carries the logs and every setting of the instructor
 * ("setup"); read back, it gives the same game. I <full json of a game> <folder for the export> [events-only json]
 */
public class I {
  static int fails=0;
  static void eq(String what,Object got,Object want){ if(!String.valueOf(got).equals(String.valueOf(want))){ fails++; System.out.println("FAIL "+what+": "+got+" != "+want); } }

  /** As MainActivity.analyze does it. */
  static Analysis.Result analyze(Store.Game g){
    List<Analysis.RifleLog> logs=new ArrayList<>();
    for(Store.RifleRecord rr:g.rifles.values()) logs.add(rr.toLog());
    Analysis.Settings s=new Analysis.Settings();
    s.noRounds=g.noRounds; s.warmupRounds=g.warmupRounds; s.playRounds=g.playRounds; s.includedShooters.addAll(g.includedShooters);
    s.startCutsWarmup=g.startMarked!=null?g.startMarked:g.warmupRounds<0;
    return Analysis.analyze(logs,s,g.disabled,g.manual,g.clockAnchor,g.teamFixes,g.ffaRounds,g.forcedSegments);
  }

  static String sum(Analysis.Result r){
    int h=0,k=0,d=0; for(Analysis.PlayerStats p:r.total.values()){ h+=p.hitsGiven; k+=p.kills; d+=p.deaths; }
    return r.rounds.size()+" rounds, hits "+h+", kills "+k+", deaths "+d;
  }

  public static void main(String[] a) throws Exception {
    org.json.JSONObject src=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[0])),"UTF-8"));
    eq("an export of 0.13 opens",Store.importProblem(src),null);
    eq("an export of 0.13 has no setup",src.has("setup"),false);
    // the game as the instructor left it on the first phone
    Store.Game g=new Store.Game();
    g.id="test"; g.title=src.getString("title"); g.gameId=src.getString("gameId"); g.created=src.getLong("created");
    org.json.JSONArray rs=src.getJSONArray("rifles");
    for(int i=0;i<rs.length();i++){ Store.RifleRecord rr=Store.rifleFromExport(rs.getJSONObject(i)); g.rifles.put(rr.mac,rr); }
    g.names.put("id:16","Максим"); g.warmupRounds=1; g.playRounds=true;
    Analysis.Result r0=analyze(g);
    // a boundary of his own, a piece included by hand, a team fixed
    g.manual.add(r0.anchorFor(r0.minG+30*60000L));
    for(Analysis.Seg sg:r0.unaligned){ g.forcedSegments.add(new Analysis.Anchor(sg.rifle.mac,sg.index,0)); break; }
    Analysis.TeamFix tf=new Analysis.TeamFix(); tf.key=g.rifles.keySet().iterator().next(); tf.team=2; g.teamFixes.add(tf);
    g.clockAnchor=r0.anchorFor(r0.minG+5*60000L); g.startMarked=true; g.clockMinutes=19*60;
    Analysis.Result r1=analyze(g);
    java.io.File dir=new java.io.File(a[1]); dir.mkdirs();
    java.io.File f=Export.json(dir,r1,g,Export.JSON_FULL);
    org.json.JSONObject o=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),"UTF-8"));
    eq("the export opens",Store.importProblem(o),null);
    eq("the export has the setup",o.has("setup"),true);
    eq("the export has the pieces",o.has("segments"),true);
    // the second phone
    Store.Game g2=new Store.Game(); g2.id="test2";
    Store.readMeta(o.getJSONObject("setup"),g2,0);
    org.json.JSONArray rs2=o.getJSONArray("rifles");
    for(int i=0;i<rs2.length();i++){ Store.RifleRecord rr=Store.rifleFromExport(rs2.getJSONObject(i)); g2.rifles.put(rr.mac,rr); }
    eq("gameId",g2.gameId,g.gameId); eq("title",g2.title,g.title); eq("names",g2.names,g.names);
    eq("boundaries",g2.manual.size(),1); eq("included pieces",g2.forcedSegments.size(),g.forcedSegments.size());
    eq("team fixes",g2.teamFixes.size(),1); eq("start",g2.clockMinutes,19*60); eq("warm-up",g2.warmupRounds,1);
    eq("rifles",g2.rifles.size(),g.rifles.size());
    for(Store.RifleRecord rr:g.rifles.values()){
      Store.RifleRecord r2=g2.rifles.get(rr.mac);
      eq("log of "+rr.mac,r2!=null&&r2.parts.size()==rr.parts.size()&&Arrays.equals(r2.parts.get(0),rr.parts.get(0)),true);
      if(r2!=null){ eq("damage of "+rr.mac,r2.damageIdx,rr.damageIdx); eq("weapon of "+rr.mac,r2.weapon,rr.weapon); eq("hp of "+rr.mac,r2.maxHp,rr.maxHp); }
    }
    Analysis.Result r2=analyze(g2);
    System.out.println("  first phone:  "+sum(r1));
    System.out.println("  second phone: "+sum(r2));
    eq("the same game",sum(r2),sum(r1));
    if(a.length>2){
      org.json.JSONObject ev=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[2])),"UTF-8"));
      eq("an export without logs does not open",Store.importProblem(ev)!=null,true);
    }
    System.out.println(fails==0?"IMPORT OK":"IMPORT FAILURES "+fails);
  }
}
