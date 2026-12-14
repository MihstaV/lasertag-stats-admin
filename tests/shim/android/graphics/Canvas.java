package android.graphics;
import java.awt.*; import java.awt.geom.*;
public class Canvas { final Graphics2D g; public Canvas(Graphics2D g){this.g=g;}
  void col(Paint p){ g.setColor(new java.awt.Color(p.color,true)); g.setStroke(new BasicStroke(p.stroke)); }
  void paint(Paint p, Shape s){ col(p); if(p.style==Paint.Style.STROKE) g.draw(s); else g.fill(s); }
  public void drawText(String s,float x,float y,Paint p){ col(p); g.setFont(p.font()); g.drawString(s,x,y); }
  public void drawLine(float a,float b,float c,float d,Paint p){ col(p); g.draw(new Line2D.Float(a,b,c,d)); }
  public void drawRect(float l,float t,float r,float b,Paint p){ paint(p,new Rectangle2D.Float(l,t,r-l,b-t)); }
  public void drawPath(Path path,Paint p){ paint(p,path.p); }
  public void drawCircle(float x,float y,float r,Paint p){ paint(p,new Ellipse2D.Float(x-r,y-r,2*r,2*r)); } }
