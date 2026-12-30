package dev.mobileterminal;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;
import java.io.*;
import java.util.*;
import org.json.*;

/** A one-cell, native project widget. Only the reviewed data snapshot reaches Home. */
final class ProjectTile extends TextView {
    static final String FILE="widget.json";
    private final String template;
    static JSONObject read(ProjectStore store,String project)throws Exception{
        ShareFiles.source(store,project,"index.html",true);store.read(project,"index.html");
        if(ShareFiles.source(store,project,FILE,true).toFile().length()>2048)throw new IOException("widget.json: 2 KiB");
        JSONObject j=new JSONObject(store.read(project,FILE));
        ShareFiles.check(j.length()==4&&j.getInt("version")==1&&j.getString("text").length()<=48
            &&!j.getString("text").trim().isEmpty()&&!j.getString("text").matches("(?s).*[\\p{Cc}\\p{Cf}].*")
            &&j.getString("background").matches("#[0-9a-fA-F]{6}")&&j.getString("color").matches("#[0-9a-fA-F]{6}"));
        return j;
    }
    ProjectTile(Context c,JSONObject j){
        super(c);template=j.optString("text");setGravity(Gravity.CENTER);setMaxLines(3);setTypeface(Ui.medium(c));
        setBackground(Ui.fill(c,Color.parseColor(j.optString("background")),16));setTextColor(Color.parseColor(j.optString("color")));
        setAutoSizeTextTypeUniformWithConfiguration(9,22,1,TypedValue.COMPLEX_UNIT_SP);int gap=Ui.dp(c,4);setPadding(gap,gap,gap,gap);update(null);
    }
    void update(ResourceMonitor.Sample s){
        setText(template.replace("{battery}",s==null||s.battery<0?"—":s.battery+"%")
            .replace("{ram}",s==null?"—":String.format(Locale.ROOT,"%.1f GB",s.available/1073741824d))
            .replace("{disk}",s==null?"—":String.format(Locale.ROOT,"%.1f GB",s.storageFree/1073741824d)));
    }
    static void create(ProjectStore store,String name)throws IOException{
        store.create(name);
        store.write(name,FILE,"{\n  \"version\": 1,\n  \"text\": \"{battery}\",\n  \"background\": \"#193727\",\n  \"color\": \"#9BFFBD\"\n}\n");
        store.write(name,"index.html","<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width, initial-scale=1'>\n"
            +"<style>body{background:#10231b;color:#9bffbd;text-align:center;font:24px sans-serif;padding:10vh 1em}button{font:inherit;padding:1em;border:0;border-radius:16px;background:#9bffbd}</style>\n"
            +"<h1>MOTE</h1><p id=count>0</p><button onclick='document.getElementById(\"count\").textContent=++n'>+ 1</button><script>let n=0</script>\n");
        store.write(name,"AGENTS.md","Edit index.html and local CSS/JS for the user's offline MOTE mini-app. No network, Android bridge, or file URLs. "
            +"widget.json describes a native 1x1 tile: version 1, text up to 48 characters ({battery}, {ram}, {disk} are local readings), background and color as #RRGGBB. "
            +"The owner previews and reapplies widget.json from Projects. Never modify files outside this project.\n");
    }
}
