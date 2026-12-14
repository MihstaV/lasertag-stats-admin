package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.*;
import java.util.*;
public class Q {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  public static void main(String[] a){
    // rifles 0..3: ids 10..13. Rifle 0 plays red (0) in round 1, blue (1) in round 2; read team at the end = blue.
    int N=4; int[] ids={10,11,12,13}; List<List<long[]>> ev=new ArrayList<>(); for(int i=0;i<N;i++) ev.add(new ArrayList<>());
    long[] marks={300_000,1_500_000};
    for(long m:marks) for(int i=0;i<N;i++) ev.get(i).add(new long[]{0x80,(2<<6)|2,128|1,m+i*1000});
    Random rnd=new Random(5);
    // round 1: 0 & 1 red vs 2 & 3 blue ; round 2: 0 joins blue -> 0,2,3 blue vs 1 red
    for(int rd=0;rd<2;rd++){ long st=rd==0?400_000:1_600_000;
      int[] team = rd==0? new int[]{0,0,1,1} : new int[]{1,0,1,1};
      for(long t=st;t<st+600_000;t+=3000){ int sh=rnd.nextInt(N); int v=rnd.nextInt(N); if(v==sh) continue;
        ev.get(sh).add(new long[]{0x8E,0,0,t});
        int b1=(team[sh]<<6)|(ids[sh]>>1), b2=((ids[sh]&1)<<7)|5; ev.get(v).add(new long[]{0x80,b1,b2,t+10}); } }
    List<Analysis.RifleLog> logs=new ArrayList<>();
    int[] readTeam={1,0,1,1};
    for(int i=0;i<N;i++){ ev.get(i).sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0);
      for(long[] e:ev.get(i)) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]); Analysis.RifleLog x=new Analysis.RifleLog(); x.mac="M"+i; x.id=ids[i]; x.team=readTeam[i]; x.maxHp=1000; x.parts.add(b.toByteArray()); logs.add(x); }
    Analysis.Settings s=new Analysis.Settings();
    Analysis.Result r=Analysis.analyze(logs,s,null,null,null,null);
    for(Analysis.Round rd:r.rounds){ StringBuilder sb=new StringBuilder(rd.title+": "); for(Analysis.PlayerStats p:rd.players.values()) sb.append(p.key+"=team"+p.team+"(ff "+p.friendlyHits+") "); System.out.println(sb);}
    for(Analysis.PlayerStats p:r.total.values()) System.out.println("total "+p.key+" team="+p.team+" played="+p.teamsPlayed+" ff="+p.friendlyHits);
    // instructor fix: M1 was actually blue in round 2
    Analysis.TeamFix f=new Analysis.TeamFix(); f.key="M1"; f.team=1; f.round=r.anchorFor(r.rounds.get(2).startG);
    Analysis.Result r2=Analysis.analyze(logs,s,null,null,null,Arrays.asList(f));
    System.out.println("with fix: round2 M1 team="+r2.rounds.get(2).players.get("M1").team+" round1 M1 team="+r2.rounds.get(1).players.get("M1").team+" total played="+r2.total.get("M1").teamsPlayed);
  }
}
