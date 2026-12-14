package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.*;
import java.util.*;
public class P {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  public static void main(String[] a){
    Random rnd=new Random(3); int N=6; List<List<long[]>> ev=new ArrayList<>(); for(int i=0;i<N;i++) ev.add(new ArrayList<>());
    long[][] fights={{60_000,700_000},{1_200_000,1_900_000},{2_500_000,3_000_000}};
    for(long[] f:fights) for(long t=f[0];t<f[1];t+=2000+rnd.nextInt(4000)){ int sh=rnd.nextInt(N); int v=(sh+1+2*rnd.nextInt(N/2))%N; if(v%2==sh%2) v=(v+1)%N;
      ev.get(sh).add(new long[]{0x8E,0,0,t}); int b1=((sh%2)<<6)|(sh>>1); int b2=((sh&1)<<7)|1; ev.get(v).add(new long[]{0x80,b1,b2,t+10}); }
    // stray shots/hits in the breaks
    ev.get(0).add(new long[]{0x8E,0,0,900_000}); ev.get(1).add(new long[]{0x80,0,1,900_010});
    List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<N;i++){ ev.get(i).sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0);
      for(long[] e:ev.get(i)) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]); Analysis.RifleLog x=new Analysis.RifleLog(); x.mac="M"+i; x.id=i; x.team=i%2; x.maxHp=100; x.parts.add(b.toByteArray()); logs.add(x); }
    Analysis.Settings s=new Analysis.Settings(); s.splitByPauses=true;
    Analysis.Result r=Analysis.analyze(logs,s,null,null);
    for(Analysis.Boundary bd:r.boundaries) System.out.println("bound "+bd.g+" pause="+bd.fromPause);
    for(Analysis.Round rd:r.rounds){ int sh=0; for(Analysis.PlayerStats p:rd.players.values()) sh+=p.shots; System.out.println("round#"+rd.number+" warm="+rd.warmup+" shots="+sh); }
    int tot=0; for(Analysis.PlayerStats p:r.total.values()) tot+=p.shots; System.out.println("total shots="+tot+" warmup()="+r.warmup()+" gameRounds="+r.gameRounds().size());
    // instructor start at 1_100_000 on rifle M0: before it = warm-up
    Analysis.Result r2=Analysis.analyze(logs,s,null,null,new Analysis.Anchor("M0",0,1_100_000));
    for(Analysis.Round rd:r2.rounds){ int sh=0; for(Analysis.PlayerStats p:rd.players.values()) sh+=p.shots; System.out.println("withStart round#"+rd.number+" warm="+rd.warmup+" shots="+sh); }
    tot=0; for(Analysis.PlayerStats p:r2.total.values()) tot+=p.shots; System.out.println("withStart total shots="+tot);
    s.noRounds=true;
    Analysis.Result r3=Analysis.analyze(logs,s,null,null);
    tot=0; for(Analysis.PlayerStats p:r3.total.values()) tot+=p.shots; System.out.println("noRounds rounds="+r3.rounds.size()+" gameRounds="+r3.gameRounds().size()+" warm="+(r3.warmup()!=null)+" total shots="+tot);
    Analysis.Result r4=Analysis.analyze(logs,s,null,null,new Analysis.Anchor("M0",0,1_100_000));
    tot=0; for(Analysis.PlayerStats p:r4.total.values()) tot+=p.shots; System.out.println("noRounds+start rounds="+r4.rounds.size()+" gameRounds="+r4.gameRounds().size()+" warm="+(r4.warmup()!=null)+" total shots="+tot);
  }
}
