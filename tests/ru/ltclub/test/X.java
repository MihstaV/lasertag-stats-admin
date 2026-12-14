package ru.ltclub.test;
import ru.ltclub.manager.*;
import java.util.*;
/**
 * Control points (0.15): a point that changes owner sends a signal (0x87) the rifles around it log. Taken by whoever
 * of them fired 0.65 s before it (all of them when several did), fought for by everybody else who got it.
 * X [the files of 18.11.2026: one capture by rifle 48; then four changes of owner, one of them by rifle 48]
 */
public class X {
  static int fails=0;
  static void eq(String what,Object got,Object want){ if(!String.valueOf(got).equals(String.valueOf(want))){ fails++; System.out.println("FAIL "+what+": "+got+" != "+want); } }

  static Analysis.Result run(List<Analysis.RifleLog> logs){
    Analysis.Settings s=new Analysis.Settings(); s.warmupRounds=0; s.playRounds=true;
    return Analysis.analyze(logs,s,null,null,null,null,null,null);
  }

  static Analysis.PlayerStats of(Analysis.Result r,String mac){ return r.total.get(mac); }

  public static void main(String[] a) throws Exception {
    // a 3 on 3 for the clocks to match, and a point the players fight for
    M.G g=new M.G(); int[] p={10,11,12,13,14,15};
    for(int i=0;i<p.length;i++) g.rifle(p[i],i<3?0:3);
    g.fight(60_000,900_000,p);
    // 1. rifle 10 (red) takes it; 10, 13 (green) and 11 are near; 14 fires at that moment elsewhere and gets nothing
    long t1=400_000;
    g.ev.get(10).add(new long[]{0x8E,77,0,t1}); g.ev.get(14).add(new long[]{0x8E,77,0,t1});
    for(int id:new int[]{10,13,11}) g.ev.get(id).add(new long[]{0x87,0,0,t1+650});
    // 2. 10 and 13 fire at it at once: both took it
    long t2=500_000;
    g.ev.get(10).add(new long[]{0x8E,77,0,t2}); g.ev.get(13).add(new long[]{0x8E,77,0,t2+25});
    for(int id:new int[]{10,13}) g.ev.get(id).add(new long[]{0x87,0,0,t2+650});
    // 3. taken by a rifle that was not read: 12 and 15 only got the signal
    long t3=600_000;
    for(int id:new int[]{12,15}) g.ev.get(id).add(new long[]{0x87,0,0,t3+650});
    Analysis.Result r=run(g.logs());
    List<Analysis.GameEvent> caps=new ArrayList<>();
    for(Analysis.GameEvent ge:r.events) if(Analysis.GameEvent.POINT_CAPTURE.equals(ge.type)) caps.add(ge);
    eq("changes of owner",caps.size(),3);
    if(caps.size()==3){
      eq("1 taken by",caps.get(0).capturedBy,"[M10]"); eq("1 near",new TreeSet<>(caps.get(0).near),"[M11, M13]");
      eq("2 taken by",new TreeSet<>(caps.get(1).capturedBy),"[M10, M13]"); eq("2 nobody else near",caps.get(1).near,"[]");
      eq("3 taken by nobody read",caps.get(2).capturedBy,"[]"); eq("3 near",new TreeSet<>(caps.get(2).near),"[M12, M15]");
    }
    eq("10 captures / fights",of(r,"M10").pointCaptures+" / "+of(r,"M10").pointFights,"2 / 0");
    eq("13 captures / fights",of(r,"M13").pointCaptures+" / "+of(r,"M13").pointFights,"1 / 1");
    eq("11 captures / fights",of(r,"M11").pointCaptures+" / "+of(r,"M11").pointFights,"0 / 1");
    eq("14 (elsewhere) captures / fights",of(r,"M14").pointCaptures+" / "+of(r,"M14").pointFights,"0 / 0");

    for(String f:a){
      org.json.JSONObject o=new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(f)),"UTF-8"));
      org.json.JSONArray rs=o.getJSONArray("rifles"); List<Analysis.RifleLog> logs=new ArrayList<>();
      for(int i=0;i<rs.length();i++){ Store.RifleRecord rr=Store.rifleFromExport(rs.getJSONObject(i)); logs.add(rr.toLog()); }
      Analysis.Result rf=run(logs);
      StringBuilder b=new StringBuilder();
      for(Analysis.GameEvent ge:rf.events) if(Analysis.GameEvent.POINT_CAPTURE.equals(ge.type)) b.append(" ").append(String.format(Locale.US,"%.2f",(ge.g-rf.minG)/1000.0)).append(ge.capturedBy.isEmpty()?":—":":48");
      Analysis.PlayerStats ps=rf.total.values().iterator().next();
      System.out.println("  "+new java.io.File(f).getName()+": changes of owner"+b+"; rifle 48 captures / fights "+ps.pointCaptures+" / "+ps.pointFights);
      if(rf.events.size()<=2) eq("18.11 first file",ps.pointCaptures+" / "+ps.pointFights,"1 / 0");
      else eq("18.11 second file",ps.pointCaptures+" / "+ps.pointFights,"1 / 3");
    }
    System.out.println(fails==0?"POINTS OK":"POINTS FAILURES "+fails);
  }
}
