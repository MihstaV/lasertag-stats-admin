package org.json;
import java.util.*;
public class JSONArray { final List<Object> l=new ArrayList<>();
  public JSONArray put(Object v){ l.add(v); return this; } public JSONArray put(int v){ l.add(v); return this; } public JSONArray put(long v){ l.add(v); return this; }
  public int length(){ return l.size(); }
  public JSONArray(){} public JSONArray(String src) throws JSONException { l.addAll(((JSONArray)new JSONTokener(src).value()).l); }
  public Object get(int i){ return l.get(i); } public Object opt(int i){ return i<l.size()?l.get(i):null; }
  public JSONObject getJSONObject(int i) throws JSONException { return (JSONObject)l.get(i); }
  public JSONObject optJSONObject(int i){ Object v=opt(i); return v instanceof JSONObject?(JSONObject)v:null; }
  public JSONArray getJSONArray(int i) throws JSONException { return (JSONArray)l.get(i); }
  public String getString(int i){ return String.valueOf(l.get(i)); } public String optString(int i){ Object v=opt(i); return v==null?"":String.valueOf(v); }
  public int getInt(int i){ return ((Number)l.get(i)).intValue(); } public int optInt(int i,int d){ Object v=opt(i); return v instanceof Number?((Number)v).intValue():d; }
  public int optInt(int i){ return optInt(i,0); } public long optLong(int i){ Object v=opt(i); return v instanceof Number?((Number)v).longValue():0; }
  public long getLong(int i){ return ((Number)l.get(i)).longValue(); } public double getDouble(int i){ return ((Number)l.get(i)).doubleValue(); }
  public JSONArray put(double v){ l.add(v); return this; } public JSONArray put(boolean v){ l.add(v); return this; }
  public String toString(){ return toString(0); }
  void w(StringBuilder b,int ind,int lvl){ b.append('['); for(int i=0;i<l.size();i++){ if(i>0) b.append(','); JSONObject.nl(b,ind,lvl+1); JSONObject.w(l.get(i),b,ind,lvl+1);} if(!l.isEmpty()) JSONObject.nl(b,ind,lvl); b.append(']'); }
  public String toString(int ind){ StringBuilder b=new StringBuilder(); w(b,ind,0); return b.toString(); } }
