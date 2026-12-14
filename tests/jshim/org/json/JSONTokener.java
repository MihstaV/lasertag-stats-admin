package org.json;
import java.util.*;
/** Minimal JSON reader for tests. */
class JSONTokener { final String s; int i;
  JSONTokener(String s){ this.s=s; }
  void ws(){ while(i<s.length()&&Character.isWhitespace(s.charAt(i))) i++; }
  Object value() throws JSONException { ws(); char c=s.charAt(i);
    if(c=='{'){ i++; JSONObject o=new JSONObject(); ws(); if(s.charAt(i)=='}'){i++;return o;} while(true){ ws(); String k=(String)value(); ws(); i++; o.m.put(k,value()); ws(); char d=s.charAt(i++); if(d=='}') return o; } }
    if(c=='['){ i++; JSONArray a=new JSONArray(); ws(); if(s.charAt(i)==']'){i++;return a;} while(true){ a.l.add(value()); ws(); char d=s.charAt(i++); if(d==']') return a; } }
    if(c=='"'){ i++; StringBuilder b=new StringBuilder(); while(true){ char d=s.charAt(i++); if(d=='"') return b.toString(); if(d=='\\'){ char e=s.charAt(i++); if(e=='n') b.append('\n'); else if(e=='t') b.append('\t'); else if(e=='u'){ b.append((char)Integer.parseInt(s.substring(i,i+4),16)); i+=4;} else b.append(e);} else b.append(d);} }
    int st=i; while(i<s.length()&&",}] \n\r\t".indexOf(s.charAt(i))<0) i++; String t=s.substring(st,i);
    if(t.equals("true")) return true; if(t.equals("false")) return false; if(t.equals("null")) return null;
    if(t.contains(".")||t.contains("e")||t.contains("E")) return Double.parseDouble(t); long v=Long.parseLong(t); if(v==(int)v) return (int)v; return v; } }
