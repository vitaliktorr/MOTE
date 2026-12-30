package dev.mobileterminal;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Stable component IDs; empty strings are deliberately vacant shortcut cells. */
final class HomeLayout {
    final ArrayList<String> slots=new ArrayList<>();
    final Set<String> pins=new HashSet<>(),hidden=new HashSet<>();
    JSONObject styles=new JSONObject();
    private int cols,rows;

    HomeLayout(SharedPreferences prefs,Collection<String> available){
        cols=prefs.getInt("gridColumns",0);rows=prefs.getInt("gridRows",0);
        pins.addAll(prefs.getStringSet("pins",new HashSet<>(Arrays.asList("linux","ai","projects","terminal"))));
        hidden.addAll(prefs.getStringSet("hiddenWeb",Collections.emptySet()));
        try{
            JSONArray order=new JSONArray(prefs.getString("order","[]"));
            for(int i=0;i<order.length();i++)slots.add(order.getString(i));
            styles=new JSONObject(prefs.getString("styles","{}"));
        }catch(JSONException bad){slots.clear();}
        if(available!=null)sync(available);
    }
    HomeLayout(JSONObject saved)throws JSONException{
        cols=saved.optInt("columns");rows=saved.optInt("rows");
        JSONArray order=saved.getJSONArray("order");
        for(int i=0;i<order.length();i++)slots.add(order.getString(i));
        for(String key:new String[]{"pins","hidden"}){
            JSONArray array=saved.getJSONArray(key);
            for(int i=0;i<array.length();i++)(key.equals("pins")?pins:hidden).add(array.getString(i));
        }
        styles=saved.getJSONObject("styles");
    }
    JSONObject snapshot()throws JSONException{
        return new JSONObject().put("columns",cols).put("rows",rows).put("order",new JSONArray(slots)).put("pins",new JSONArray(pins))
            .put("hidden",new JSONArray(hidden)).put("styles",new JSONObject(styles.toString()));
    }
    SharedPreferences.Editor write(SharedPreferences.Editor e){
        return e.putInt("gridColumns",cols).putInt("gridRows",rows).putStringSet("pins",new HashSet<>(pins)).putStringSet("hiddenWeb",new HashSet<>(hidden))
            .putString("order",new JSONArray(slots).toString()).putString("styles",styles.toString());
    }
    private void sync(Collection<String> available){
        Set<String> wanted=new LinkedHashSet<>();
        for(String id:available)if(pins.contains(id)||id.startsWith("web/")&&!hidden.contains(id))wanted.add(id);
        for(int i=0;i<slots.size();i++)if(!wanted.remove(slots.get(i)))slots.set(i,"");
        trim();for(String id:wanted)add(id);
    }
    private void trim(){while(!slots.isEmpty()&&slots.get(slots.size()-1).isEmpty())slots.remove(slots.size()-1);}
    // Reserve every widget rectangle on each page. Preserve unaffected cells, then fill gaps.
    void fit(int width,int height,long reserved){
        int capacity=width*height;
        if(capacity<1||capacity>60||Long.bitCount(reserved)>=capacity)throw new IllegalArgumentException("Grid full");
        ArrayList<String> old=new ArrayList<>(slots),pending=new ArrayList<>();slots.clear();
        for(int i=0;i<old.size();i++){
            String id=old.get(i);if(id.isEmpty())continue;
            int at=i;
            if(cols>0&&rows>0){
                int x=i%cols,y=i/cols%rows;
                if(x>=width||y>=height){pending.add(id);continue;}
                at=i/(cols*rows)*capacity+y*width+x;
            }
            if((reserved&(1L<<(at%capacity)))!=0){pending.add(id);continue;}
            while(slots.size()<=at)slots.add("");slots.set(at,id);
        }
        int free=0;
        for(String id:pending){
            while((reserved&(1L<<(free%capacity)))!=0||free<slots.size()&&!slots.get(free).isEmpty())free++;
            while(slots.size()<=free)slots.add("");slots.set(free++,id);
        }
        cols=width;rows=height;trim();
    }
    private void add(String id){int i=slots.indexOf("");if(i<0)slots.add(id);else slots.set(i,id);}
    void pin(String id,boolean on){
        if(id.startsWith("web/")){
            pins.remove(id);if(on)hidden.remove(id);else hidden.add(id);
        }else if(on)pins.add(id);else pins.remove(id);
        int i=slots.indexOf(id);
        if(on&&i<0)add(id);
        if(!on&&i>=0){slots.set(i,"");trim();}
    }
    void move(String id,int at){
        int from=slots.indexOf(id);
        if(from<0||at<0||at>slots.size()+60)throw new IllegalArgumentException("Invalid shortcut position");
        while(slots.size()<=at)slots.add("");
        Collections.swap(slots,from,at);trim();
    }
    String label(String id,String fallback){
        JSONObject style=styles.optJSONObject(id);
        return style==null?fallback:style.optString("rename",fallback);
    }
}
