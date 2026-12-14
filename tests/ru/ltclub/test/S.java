package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.*;
import java.util.*;
public class S {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ t&=0xFFFFFF; b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  public static void main(String[] a){
    Random rnd=new Random(7); int N=30; long GAME=3*3600_000L;
    long[] power=new long[N]; for(int i=0;i<N;i++) power[i]=rnd.nextInt(600_000);
    int[] team=new int[N]; for(int i=0;i<N;i++) team[i]=i%2;
    int[] dmgv={10,15,25,5}; int[] dmg=new int[N]; for(int i=0;i<N;i++) dmg[i]=dmgv[rnd.nextInt(4)];
    List<List<long[]>> ev=new ArrayList<>(); for(int i=0;i<N;i++) ev.add(new ArrayList<>());
    int rounds=10; long[] start=new long[rounds]; for(int k=0;k<rounds;k++) start[k]=900_000+k*1_100_000L;
    int[] trueRound=new int[0];
    boolean[][] gotMarker=new boolean[rounds][N];
    for(int k=0;k<rounds;k++) for(int i=0;i<N;i++){ if(rnd.nextInt(20)==0) continue; // missed marker
      long t=start[k]+rnd.nextInt(90_000); ev.get(i).add(new long[]{0x80,(2<<6)|2,128|1,t}); gotMarker[k][i]=true; }
    int[] hp=new int[N]; Arrays.fill(hp,100); boolean[] dead=new boolean[N];
    long[] dmgTrue=new long[N];
    for(int k=0;k<rounds;k++){ long t=start[k]+100_000; long end=start[k]+900_000;
      for(int i=0;i<N;i++) if(gotMarker[k][i]&&!dead[i]) hp[i]-=1; // the marker is a real 1-damage hit
      while(t<end){ int sh=rnd.nextInt(N); int burst=1+rnd.nextInt(6); long tt=t;
        for(int q=0;q<burst;q++){ if(dead[sh]) break; ev.get(sh).add(new long[]{0x8E,50,0,tt});
          if(rnd.nextInt(4)==0){ int v=rnd.nextInt(N); if(team[v]!=team[sh]&&!dead[v]){ long th=tt+3+rnd.nextInt(20);
            int b1=(team[sh]<<6)|(sh>>1)&0x3F; int b2=((sh&1)<<7)|dmg[sh]; ev.get(v).add(new long[]{0x80,b1,b2,th});
            int eff=Math.min(dmg[sh],hp[v]); dmgTrue[sh]+=eff; hp[v]-=dmg[sh];
            if(hp[v]<=0){ dead[v]=true; ev.get(v).add(new long[]{0x84,0,0,th+300}); long rv=th+30_000; ev.get(v).add(new long[]{0x90,1,0,rv}); hp[v]=100; final int vv=v; } } }
          tt+=230; }
        t+=50+rnd.nextInt(400);
        for(int i=0;i<N;i++) if(dead[i]){ // revive check: find last 0x90 time
          List<long[]> l=ev.get(i); long[] last=l.get(l.size()-1); if(last[0]==0x90 && last[3]<=t) dead[i]=false; }
      }
    }
    // bursts overlap in time, so the simulation above is not in time order: replay every victim's hits in
    // time order to make the log physically possible (hits only while alive, death when health runs out)
    for(int v=0;v<N;v++){ List<long[]> l=ev.get(v); l.removeIf(e->e[0]==0x84||e[0]==0x90); l.sort((x,y)->Long.compare(x[3],y[3]));
      List<long[]> out=new ArrayList<>(); int h=100; long deadUntil=Long.MIN_VALUE;
      for(long[] e:l){ if(e[0]!=0x80){ out.add(e); continue; } if(e[3]<deadUntil) continue; out.add(e); h-=(int)(e[2]&0x7F);
        if(h<=0){ out.add(new long[]{0x84,0,0,e[3]+300}); out.add(new long[]{0x90,1,0,e[3]+30_000}); deadUntil=e[3]+30_000; h=100; } }
      out.sort((x,y)->Long.compare(x[3],y[3])); ev.set(v,out); }
    // rifle 5 power cycles at 2h
    List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<N;i++){ ev.get(i).sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();
      rec(b,0x8F,0,0,0); long pw=power[i]; boolean cycled=false;
      for(long[] e:ev.get(i)){ if(i==5&&!cycled&&e[3]>7_200_000){ cycled=true; pw=7_150_000; rec(b,0x8F,0,0,0);} rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]-pw); }
      Analysis.RifleLog x=new Analysis.RifleLog(); x.mac=String.format("AA:BB:CC:DD:%02X:00",i); x.id=i; x.team=team[i]; x.maxHp=100; x.parts.add(b.toByteArray()); logs.add(x);}
    // independent reference: replay each victim's own events in time order
    Arrays.fill(dmgTrue,0);
    for(int v=0;v<N;v++){ int h=100; boolean dd=false;
      for(long[] e:ev.get(v)){ int c=(int)e[0];
        if(c==0x80){ int b1=(int)e[1], b2=(int)e[2]; int d=b2&0x7F; int eff=dd?0:Math.min(d,Math.max(h,0)); h-=d;
          boolean marker=((b1>>6)&3)==2 && ((((b1&0x3F)<<1)|(b2>>7))==5) && d==1; if(!marker) dmgTrue[((b1&0x3F)<<1)|(b2>>7)]+=eff; }
        else if(c==0x84){ dd=true; h=0; } else if(c==0x90){ dd=false; h=100; } } }
    long t0=System.currentTimeMillis();
    Analysis.Result r=Analysis.analyze(logs,new Analysis.Settings(),null,null);
    System.out.println("analysis ms="+(System.currentTimeMillis()-t0)+" events="+logs.stream().mapToInt(l->l.parts.get(0).length/6).sum());
    for(String w:r.warnings) System.out.println("WARN "+w);
    int al=0; for(Analysis.Seg s:r.segments) if(s.aligned) al++; System.out.println("segments aligned "+al+"/"+r.segments.size());
    for(Analysis.Seg s:r.segments){ int i=s.rifle.id; long exp = (i==5&&s.index==1)?7_150_000:power[i]; long base=r.segments.get(0).offset - power[r.segments.get(0).rifle.id]; if(Math.abs((s.offset-base)-exp)>100) System.out.println("BAD offset "+s.label()+" got="+(s.offset-base)+" exp="+exp); }
    System.out.println("boundaries="+r.boundaries.size()+" rounds active="+r.rounds.stream().filter(x->x.hasActivity()).count());
    long sumG=0,sumT=0,bad=0; for(Analysis.PlayerStats p:r.total.values()){ sumG+=p.dmgGivenEff; sumT+=p.dmgTakenEff; int i=p.id; if(p.known && p.dmgGivenEff!=dmgTrue[i]) {bad++; System.out.println("dmg mismatch ID"+i+" got "+p.dmgGivenEff+" true "+dmgTrue[i]);} }
    for(Analysis.Round rd:r.rounds){ long d=0; int sh=0; for(Analysis.PlayerStats p:rd.players.values()){d+=p.dmgGivenEff; sh+=p.shots;} System.out.println("round "+rd.number+" warm="+rd.warmup+" dmg="+d+" shots="+sh); }
    { long d=0; for(Analysis.PlayerStats p:r.unassigned.players.values()) d+=p.dmgGivenEff; System.out.println("unassigned dmg="+d); }
    System.out.println("sum given="+sumG+" taken="+sumT+" mismatches="+bad);
    // per round shots consistency: total shots
    int shotsAll=0; for(Analysis.Round rd:r.rounds) for(Analysis.PlayerStats p:rd.players.values()) shotsAll+=p.shots; System.out.println("shots in rounds="+shotsAll+" total="+r.total.values().stream().mapToInt(p->p.shots).sum());
  }
}
