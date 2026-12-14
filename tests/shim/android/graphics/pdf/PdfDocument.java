package android.graphics.pdf;
import android.graphics.Canvas; import java.awt.*; import java.awt.image.BufferedImage; import java.util.*; import java.io.*;
public class PdfDocument { java.util.List<BufferedImage> pages=new ArrayList<>(); public static String OUT;
  public static class PageInfo { int w,h; public static class Builder { PageInfo i=new PageInfo(); public Builder(int w,int h,int n){i.w=w;i.h=h;} public PageInfo create(){return i;} } }
  public class Page { BufferedImage img; Canvas c; public Canvas getCanvas(){return c;} }
  public Page startPage(PageInfo i){ int S=2; Page p=new Page(); p.img=new BufferedImage(i.w*S,i.h*S,BufferedImage.TYPE_INT_RGB); Graphics2D g=p.img.createGraphics(); g.setColor(java.awt.Color.WHITE); g.fillRect(0,0,i.w*S,i.h*S); g.scale(S,S); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON); p.c=new Canvas(g); pages.add(p.img); return p; }
  public void finishPage(Page p){}
  public void writeTo(OutputStream os) throws IOException { os.write(("pages="+pages.size()).getBytes()); int n=0; for(BufferedImage b:pages) javax.imageio.ImageIO.write(b,"png",new File(OUT+"_"+(++n)+".png")); }
  public void close(){} }
