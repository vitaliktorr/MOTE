package dev.mobileterminal;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** A reviewed native widget. Only scalar data, never commands, comes from its feed. */
final class LiveSpec {
    static final int TYPE=7, LIMIT=4;
    private static final Pattern FIELD=Pattern.compile("\\{(\\$[a-z]+|[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*)\\}");
    final String id,title,url,tap,source;
    final int seconds;
    final JSONObject spec;
    final JSONArray pages,buttons;

    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Invalid live widget");}
    private static String text(Object value,int max){
        require(value instanceof String);String s=(String)value;
        require(!s.trim().isEmpty()&&s.length()<=max&&!s.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*"));return s;
    }
    private static void action(String name){require(name.matches("refresh|opencode|next|increment|reset|event:[a-z][a-z0-9_-]{0,23}"));}
    LiveSpec(String id,JSONObject j)throws Exception{
        require(id.matches("[a-z][a-z0-9_-]{0,23}")&&j.toString().length()<=3072);
        this.id=id;spec=j;
        for(Iterator<String> it=j.keys();it.hasNext();)require(it.next().matches("title|text|pages|tap|buttons|url|seconds|source|background|color"));
        title=text(j.get("title"),32);
        require(j.has("pages")!=j.has("text"));
        pages=j.has("pages")?j.getJSONArray("pages"):new JSONArray().put(j.get("text"));
        require(pages.length()>=1&&pages.length()<=6);
        for(int n=0;n<pages.length();n++){
            String page=text(pages.get(n),160);Matcher m=FIELD.matcher(page);
            while(m.find())if(m.group(1).startsWith("$"))require(m.group(1).matches("\\$(battery|ram|disk|time|count|opencode)"));
            require(!m.replaceAll("").matches(".*[{}].*"));
        }
        for(String key:new String[]{"background","color"})if(j.has(key))require(text(j.get(key),7).matches("#[A-Fa-f0-9]{6}"));
        tap=j.has("tap")?text(j.get("tap"),32):"refresh";action(tap);
        buttons=j.has("buttons")?j.getJSONArray("buttons"):new JSONArray();require(buttons.length()<=3);
        for(int k=0;k<buttons.length();k++){
            JSONArray b=buttons.getJSONArray(k);require(b.length()==2);text(b.get(0),16);action(text(b.get(1),32));
        }
        source=j.has("source")?text(j.get("source"),8):"local";require(source.matches("local|data"));
        url=j.has("url")?text(j.get("url"),384):"";
        if(!url.isEmpty()){
            require(!j.has("source"));URI u=new URI(url);
            require(url.matches("https://[A-Za-z0-9._-]+(?:/[A-Za-z0-9._~/?&=,+%:-]*)?")&&u.getHost()!=null
                &&u.getHost().matches("(?i)[a-z0-9.-]+\\.[a-z]{2,63}")&&!u.getHost().matches("(?i).*\\.(local|internal|localhost|invalid|onion)")
                &&u.getUserInfo()==null&&u.getPort()==-1&&u.getFragment()==null);
            if(u.getQuery()!=null)require(!u.getQuery().matches("(?is).*(key|token|password|secret|auth|signature).*"));
        }
        require(!j.has("seconds")||j.get("seconds") instanceof Integer);
        seconds=j.optInt("seconds",url.isEmpty()?5:300);require(seconds>=(url.isEmpty()?5:60)&&seconds<=86400);
    }
    static LiveSpec from(JSONArray item)throws Exception{return new LiveSpec(item.getString(4),item.getJSONObject(5));}
    String render(int page,Object data,Map<String,String> local){
        Matcher m=FIELD.matcher(pages.optString(page));StringBuffer result=new StringBuffer();
        while(m.find()){
            String path=m.group(1);Object value=data;
            if(path.startsWith("$"))value=local.get(path);
            else for(String part:path.split("\\.")){
                if(value instanceof JSONObject)value=((JSONObject)value).opt(part);
                else if(value instanceof JSONArray&&part.matches("[0-9]{1,5}"))value=((JSONArray)value).opt(Integer.parseInt(part));
                else{value=null;break;}
            }
            String s=value instanceof String||value instanceof Number||value instanceof Boolean?value.toString():"—";
            if(s.length()>96||s.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*"))s="—";
            m.appendReplacement(result,Matcher.quoteReplacement(s));
        }
        return m.appendTail(result).toString();
    }
    // Android's JSONObject(String) accepts non-JSON and has no depth bound.
    static Object parse(String json)throws Exception{
        try(JsonReader reader=new JsonReader(new StringReader(json))){
            Object root=value(reader,0);require(reader.peek()==JsonToken.END_DOCUMENT);return root;
        }
    }
    private static Object value(JsonReader r,int depth)throws Exception{
        require(depth<=20);
        switch(r.peek()){
            case BEGIN_OBJECT:
                r.beginObject();JSONObject j=new JSONObject();
                while(r.hasNext()){String k=r.nextName();require(!j.has(k));j.put(k,value(r,depth+1));}r.endObject();return j;
            case BEGIN_ARRAY:
                r.beginArray();JSONArray a=new JSONArray();while(r.hasNext())a.put(value(r,depth+1));r.endArray();return a;
            case BOOLEAN:return r.nextBoolean();
            case NUMBER:String n=r.nextString();if(n.matches("[0-9]{1,9}"))return Integer.valueOf(n);return Double.valueOf(n);
            case STRING:return r.nextString();
            case NULL:r.nextNull();return JSONObject.NULL;
            default:throw new IOException("JSON");
        }
    }
}
