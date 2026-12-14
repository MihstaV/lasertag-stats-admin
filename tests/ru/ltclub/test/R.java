package ru.ltclub.test;
import ru.ltclub.manager.*;
import ru.ltclub.common.*;
import java.util.*;
public class R {
  static void rec(java.io.ByteArrayOutputStream b,int code,int b1,int b2,long t){ b.write(code);b.write(b1);b.write(b2);b.write((int)(t&255));b.write((int)((t>>8)&255));b.write((int)((t>>16)&255)); }
  public static void main(String[] a) throws Exception {
    Random rnd=new Random(11); int N=12; List<List<long[]>> ev=new ArrayList<>(); for(int i=0;i<N;i++) ev.add(new ArrayList<>());
    int[] ids={3,7,12,15,18,21,24,27,33,40,41,46};
    long[] marks={600_000,1_500_000,2_400_000,3_300_000};
    for(long m:marks) for(int i=0;i<N;i++) ev.get(i).add(new long[]{0x80,(2<<6)|2,128|1,m+rnd.nextInt(60_000)});
    int[] hp=new int[N]; Arrays.fill(hp,100);
    long[][] fights={{60_000,400_000},{700_000,1_350_000},{1_600_000,2_250_000},{2_500_000,3_150_000},{3_400_000,4_000_000}};
    for(long[] f:fights) for(long t=f[0];t<f[1];t+=500+rnd.nextInt(2500)){ int sh=rnd.nextInt(N); ev.get(sh).add(new long[]{0x8E,0,0,t});
      if(rnd.nextInt(3)==0){ int v=rnd.nextInt(N); if(v==sh||(v%2==sh%2&&rnd.nextInt(8)!=0)) continue; int id=ids[sh]; int b1=((sh%2)<<6)|(id>>1); int d=15; int b2=((id&1)<<7)|d;
        ev.get(v).add(new long[]{0x80,b1,b2,t+10}); hp[v]-=d; if(hp[v]<=0){ ev.get(v).add(new long[]{0x84,0,0,t+300}); ev.get(v).add(new long[]{0x90,1,0,t+20_000}); hp[v]=100; } } }
    Store.Game g=new Store.Game(); g.title="Игра от 11.10.2026 12:00"; g.created=System.currentTimeMillis(); g.gameId="5b0c2c61-3f7e-4a52-9d55-0c3f1d7a9e10";
    String[] nm={"Савелий","Артём","Миша","Даня","Костя","Егор","Ваня","Лёша","Тимур","Гоша","Федя","Слава"};
    List<Analysis.RifleLog> logs=new ArrayList<>();
    for(int i=0;i<N;i++){ ev.get(i).sort((x,y)->Long.compare(x[3],y[3])); java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream(); rec(b,0x8F,0,0,0);
      for(long[] e:ev.get(i)) rec(b,(int)e[0],(int)e[1],(int)e[2],e[3]); Analysis.RifleLog x=new Analysis.RifleLog(); x.mac="AA:00:"+i; x.id=ids[i]; x.team=i%2; x.maxHp=100; x.damageIdx=6; x.weapon=1+i%4; x.parts.add(b.toByteArray()); logs.add(x);
      Store.RifleRecord rr=new Store.RifleRecord(); rr.mac=x.mac; rr.id=x.id; rr.team=x.team; rr.weapon=x.weapon; rr.damageIdx=6; rr.parts.add(x.parts.get(0)); rr.partTimes.add((long)i); g.rifles.put(rr.mac,rr); g.names.put("id:"+ids[i],nm[i]); }
    Analysis.Result r=Analysis.analyze(logs,new Analysis.Settings(),null,null);
    java.io.File dir=new java.io.File(a[0]);
    android.graphics.pdf.PdfDocument.OUT=a[0]+"/short"; Export.pdfShort(dir,r,g);
    android.graphics.pdf.PdfDocument.OUT=a[0]+"/full"; Export.pdfFull(dir,r,g);
    Export.xlsx(dir,r,g);
    // the instructor enters the start: 12:00 at the first marker
    java.util.Calendar cal=java.util.Calendar.getInstance(); cal.set(2026,9,11,12,0,0); cal.set(java.util.Calendar.MILLISECOND,0);
    long firstMarker=Long.MIN_VALUE; for(Analysis.Boundary b:r.boundaries) if(b.enabled&&b.markerRifles>0){ firstMarker=b.g; break; }
    g.clockAnchor=r.anchorFor(firstMarker); g.startWall=cal.getTimeInMillis();
    android.graphics.pdf.PdfDocument.OUT=a[0]+"/full2"; Export.pdfFull(dir,r,g);
    Export.json(dir,r,g,Export.JSON_RESULTS); Export.json(dir,r,g,Export.JSON_EVENTS); Export.json(dir,r,g,Export.JSON_FULL);
    Export.Info in=Export.info(r,g);
    System.out.println("info: "+Export.infoLine(in)); for(String l:Export.roundLines(in)) System.out.println("  "+l);
    android.graphics.pdf.PdfDocument.OUT=a[0]+"/std"; Standard.pdf(dir,g);
    Standard.Report sr=Standard.report(g);
    // the official figures against this app's own analysis of the same logs
    int bad=0;
    for(Standard.Player p:sr.players){ Analysis.PlayerStats q=null; for(Analysis.PlayerStats x:r.total.values()) if(p.mac.equals(x.mac)) q=x;
      int shotsAll=0, deathsAll=0; for(Analysis.Round rd:r.rounds){ Analysis.PlayerStats y=rd.players.get(p.mac); if(y!=null){ shotsAll+=y.shots; deathsAll+=y.deaths; } }
      Analysis.PlayerStats u=r.unassigned.players.get(p.mac); if(u!=null){ shotsAll+=u.shots; deathsAll+=u.deaths; }
      if(p.fireCount!=shotsAll||p.killed!=deathsAll){ bad++; System.out.println("MISMATCH "+p.name+" fire "+p.fireCount+"/"+shotsAll+" killed "+p.killed+"/"+deathsAll); }
      System.out.println(String.format(java.util.Locale.US,"std %-8s id%2d t%d rating %.2f acc %.2f fire %d hits %d frags %d killed %d wounds %d get %d done %d time %s",
        p.name,p.id,p.team,p.rating,p.accuracy,p.fireCount,p.hitsToOther,p.frags,p.killed,p.hittedCount,p.damageGet,p.damageDone,new java.text.SimpleDateFormat("HH:mm:ss").format(new java.util.Date(p.gameTimeMs)))); }
    for(int k=0;k<6;k++) System.out.println("medal "+k+" "+(sr.medals[k]==null?"-":sr.medals[k].name));
    System.out.println(bad==0?"STANDARD CONSISTENT":"STANDARD MISMATCHES "+bad);
    System.out.println("ok rounds="+r.rounds.size()+" warm="+(r.warmup()!=null));
  }
}
