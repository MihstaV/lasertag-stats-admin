package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.*;
import java.util.*;
public class T {
  static byte[] rec(int code,int b1,int b2,long t){ return new byte[]{(byte)code,(byte)b1,(byte)b2,(byte)(t&255),(byte)((t>>8)&255),(byte)((t>>16)&255)}; }
  static int[] hitBytes(int id,int team,int dmg){ int b1=(team<<6)|(id>>1); int b2=((id&1)<<7)|dmg; return new int[]{b1,b2}; }
  static void print(Analysis.Result r){
    for(String w:r.warnings) System.out.println("WARN "+w);
    for(Analysis.Seg s:r.segments) System.out.println("seg "+s.label()+" aligned="+s.aligned+" off="+s.offset+" by="+s.alignedBy+" markers="+s.markerStarts);
    for(Analysis.Boundary b:r.boundaries) System.out.println("boundary g="+b.g+" rifles="+b.markerRifles+" pause="+b.fromPause);
    for(Analysis.Round rd:r.rounds){ System.out.println("== round "+rd.number+" '"+rd.title+"' warmup="+rd.warmup+" active="+rd.hasActivity());
      for(Analysis.PlayerStats p:rd.players.values()) if(p.active()) System.out.println("  "+p.key+" ID"+p.id+" t"+p.team+" shots="+p.shots+" hitsGiven="+p.hitsGiven+" dmgRaw="+p.dmgGivenRaw+" eff="+p.dmgGivenEff+" kills="+p.kills+" | taken="+p.hitsTaken+" raw="+p.dmgTakenRaw+" eff="+p.dmgTakenEff+" deaths="+p.deaths+" rev="+p.revives);}
    // total must equal the sum of non-warm-up rounds (+ unassigned)
    for(Analysis.PlayerStats p:r.total.values()){ int sh=0,h=0,k=0,d=0; for(Analysis.Round rd:r.rounds){ if(rd.warmup) continue; Analysis.PlayerStats q=rd.players.get(p.key); if(q!=null){sh+=q.shots;h+=q.hitsGiven;k+=q.kills;d+=q.deaths;} }
      Analysis.PlayerStats u=r.unassigned.players.get(p.key); if(u!=null){sh+=u.shots;h+=u.hitsGiven;k+=u.kills;d+=u.deaths;}
      if(sh!=p.shots||h!=p.hitsGiven||k!=p.kills||d!=p.deaths) System.out.println("!!! TOTAL MISMATCH "+p.key); }
    System.out.println("== total (warm-up excluded: "+(r.warmup()!=null)+")");
    for(Analysis.PlayerStats p:r.total.values()) System.out.println("  "+p.key+" ID"+p.id+" shots="+p.shots+" hits="+p.hitsGiven+" dmgRaw="+p.dmgGivenRaw+" eff="+p.dmgGivenEff+" kills="+p.kills+" deaths="+p.deaths+" takenEff="+p.dmgTakenEff+" from="+p.hitsFrom+" to="+p.hitsTo+" killsOf="+p.killsOf+" killedBy="+p.killedBy);
  }
  public static void main(String[] a) throws Exception {
    Analysis.Settings s=new Analysis.Settings();
    // ---- real test 3 log (single rifle, blue team)
    String t3="8E4D004B96008E4D004597008E4D005898008E4D006B99008E4D00979A008E4D00AA9B008E4D00BD9C00808281BB43018E4600D3A3018E4600B4A4018E4600E0A5018E4600F3A6018E460006A8018E460019A9018E46002CAA01808281 66CA01808281 67CE01808281 36D201808281 05D601800781 C31202800781 8B1302800781 811D02800781 F42702800781 D52802800781 842902 80D70F327102 80D70FAB7A02 80D70F6D7C02 8E3F00B21303 8E3F00DE1403 8E3F00F11503 8E3F001D1703 8E3F007B1803 80CBCBA93A03 84 00 00 6B3C03 900100 35A903 900100 A2B403".replace(" ","");
    Analysis.RifleLog r=new Analysis.RifleLog(); r.mac="A"; r.id=40; r.team=1; r.maxHp=100; r.parts.add(Proto.unhex(t3));
    System.out.println("##### REAL TEST 3"); print(Analysis.analyze(Arrays.asList(r),s,null,null));

    // ---- synthetic game: 3 rifles, different power-on offsets, 2 rounds with markers, 1 rifle misses marker 2
    Random rnd=new Random(1);
    long[] power={0, 37_000, 125_000}; // power-on times (global)
    int[] ids=a.length>0?new int[]{10,11,10}:new int[]{10,11,12}; int[] teams={0,1,0}; int[] dmg={15,10,15};
    List<List<long[]>> evs=new ArrayList<>(); for(int i=0;i<3;i++) evs.add(new ArrayList<>());
    long[] roundStart={600_000, 1_800_000}; // global marker times
    for(int k=0;k<2;k++) for(int i=0;i<3;i++){ if(k==1&&i==2) continue; long t=roundStart[k]+i*30_000; evs.get(i).add(new long[]{0x80,hitBytes(5,2,1)[0],hitBytes(5,2,1)[1],t}); evs.get(i).add(new long[]{0x80,hitBytes(5,2,1)[0],hitBytes(5,2,1)[1],t+1500}); }
    int[] hp={100,100,100};
    for(long t=650_000;t<2_700_000;t+=1500+rnd.nextInt(5000)){ if(t>1_500_000&&t<1_850_000) continue;
      int sh=rnd.nextInt(3); evs.get(sh).add(new long[]{0x8E,0,0,t});
      if(rnd.nextInt(3)==0){ int v=rnd.nextInt(3); if(v==sh|| teams[v]==teams[sh]) continue; long th=t+12;
        int[] hb=hitBytes(ids[sh],teams[sh],dmg[sh]); evs.get(v).add(new long[]{0x80,hb[0],hb[1],th});
        hp[v]-=dmg[sh]; if(hp[v]<=0){ evs.get(v).add(new long[]{0x84,0,0,th+400}); evs.get(v).add(new long[]{0x90,1,0,th+20000}); hp[v]=100; } } }
    List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<3;i++){ evs.get(i).sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();
      b.write(rec(0x8F,0,0,0)); for(long[] e:evs.get(i)) b.write(rec((int)e[0],(int)e[1],(int)e[2],e[3]-power[i]));
      Analysis.RifleLog x=new Analysis.RifleLog(); x.mac="M"+i; x.id=ids[i]; x.team=teams[i]; x.maxHp=100; x.parts.add(b.toByteArray()); logs.add(x);}
    System.out.println("##### SYNTHETIC"); print(Analysis.analyze(logs,s,null,null));
        System.out.println("expected offsets (global-local): "+Arrays.toString(power));
  }
}
