package org.json;
import java.util.*;
public class JSONObject { final LinkedHashMap<String,Object> m=new LinkedHashMap<>();
  public JSONObject(String src) throws JSONException { JSONObject o=(JSONObject)new JSONTokener(src).value(); m.putAll(o.m); }
  public Object opt(String k){ return m.get(k); } public boolean has(String k){ return m.containsKey(k); }
  public Object get(String k) throws JSONException { if(!m.containsKey(k)) throw new JSONException("no "+k); return m.get(k); }
  public String getString(String k) throws JSONException { return String.valueOf(get(k)); }
  public String optString(String k){ Object v=m.get(k); return v==null?"":String.valueOf(v); }
  public String optString(String k,String d){ Object v=m.get(k); return v==null?d:String.valueOf(v); }
  public int getInt(String k) throws JSONException { return ((Number)get(k)).intValue(); }
  public int optInt(String k,int d){ Object v=m.get(k); return v instanceof Number?((Number)v).intValue():d; }
  public int optInt(String k){ return optInt(k,0); } public long optLong(String k){ return optLong(k,0); } public double optDouble(String k){ return optDouble(k,Double.NaN); }
  public long getLong(String k) throws JSONException { return ((Number)get(k)).longValue(); }
  public long optLong(String k,long d){ Object v=m.get(k); return v instanceof Number?((Number)v).longValue():d; }
  public double getDouble(String k) throws JSONException { return ((Number)get(k)).doubleValue(); }
  public double optDouble(String k,double d){ Object v=m.get(k); return v instanceof Number?((Number)v).doubleValue():d; }
  public boolean optBoolean(String k){ Object v=m.get(k); return v instanceof Boolean&&(Boolean)v; }
  public boolean optBoolean(String k,boolean d){ Object v=m.get(k); return v instanceof Boolean?(Boolean)v:d; }
  public boolean getBoolean(String k) throws JSONException { return (Boolean)get(k); }
  public JSONObject getJSONObject(String k) throws JSONException { return (JSONObject)get(k); }
  public JSONObject optJSONObject(String k){ Object v=m.get(k); return v instanceof JSONObject?(JSONObject)v:null; }
  public JSONArray getJSONArray(String k) throws JSONException { return (JSONArray)get(k); }
  public JSONArray optJSONArray(String k){ Object v=m.get(k); return v instanceof JSONArray?(JSONArray)v:null; }
  public Iterator<String> keys(){ return new ArrayList<String>(m.keySet()).iterator(); }
  public int length(){ return m.size(); }
  public JSONObject(){} public JSONObject(Map<?,?> x){ for(Map.Entry<?,?> e:x.entrySet()) m.put(String.valueOf(e.getKey()),e.getValue()); }
  public JSONObject put(String k,Object v) throws JSONException { m.put(k,v); return this; }
  public JSONObject put(String k,long v) throws JSONException { m.put(k,v); return this; }
  public JSONObject put(String k,int v) throws JSONException { m.put(k,v); return this; }
  public JSONObject put(String k,double v) throws JSONException { m.put(k,v); return this; }
  public JSONObject put(String k,boolean v) throws JSONException { m.put(k,v); return this; }
  static String q(String s){ StringBuilder b=new StringBuilder("\""); for(char c:s.toCharArray()){ if(c=='"'||c=='\\') b.append('\\').append(c); else if(c=='\n') b.append("\\n"); else b.append(c);} return b.append('"').toString(); }
  static void w(Object v,StringBuilder b,int ind,int lvl){ if(v instanceof JSONObject) ((JSONObject)v).w(b,ind,lvl); else if(v instanceof JSONArray) ((JSONArray)v).w(b,ind,lvl); else if(v instanceof String) b.append(q((String)v)); else b.append(String.valueOf(v)); }
  static void nl(StringBuilder b,int ind,int lvl){ if(ind>0){ b.append('\n'); for(int i=0;i<ind*lvl;i++) b.append(' ');} }
  void w(StringBuilder b,int ind,int lvl){ b.append('{'); int i=0; for(Map.Entry<String,Object> e:m.entrySet()){ if(i++>0) b.append(','); nl(b,ind,lvl+1); b.append(q(e.getKey())).append(ind>0?": ":":"); w(e.getValue(),b,ind,lvl+1);} if(!m.isEmpty()) nl(b,ind,lvl); b.append('}'); }
  public String toString(int ind){ StringBuilder b=new StringBuilder(); w(b,ind,0); return b.toString(); }
  public String toString(){ return toString(0); } }
