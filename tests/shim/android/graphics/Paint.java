package android.graphics;
import java.awt.*; import java.awt.image.BufferedImage;
public class Paint { public static final int ANTI_ALIAS_FLAG=1; public float size=12; public int color=0xFF000000; public boolean bold; public Style style=Style.FILL; public float stroke=1;
  public enum Style { FILL, STROKE, FILL_AND_STROKE }
  static final Graphics2D G=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB).createGraphics();
  public Paint(){} public Paint(int f){}
  public void setTextSize(float s){size=s;} public void setColor(int c){color=c;} public void setTypeface(Typeface t){bold=t!=null&&t.bold;}
  public void setStyle(Style s){style=s;} public void setStrokeWidth(float w){stroke=w;}
  public Font font(){ return new Font("DejaVu Sans", bold?Font.BOLD:Font.PLAIN, 1).deriveFont(size); }
  public float measureText(String s){ return (float)font().getStringBounds(s, G.getFontRenderContext()).getWidth(); } }
