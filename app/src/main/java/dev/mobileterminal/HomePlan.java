package dev.mobileterminal;

import org.json.*;
import java.util.*;

/** Parse an untrusted draft into detached state. Never interpret command text as code. */
final class HomePlan {
    static final List<String> TYPES=Arrays.asList("clock","ram","battery","disk","temp","coop","monitor");
    private static final List<String> THEMES=Arrays.asList("orange","green","cyan","violet","paper");
    final HomeLayout layout;
    final Prefs settings;
    final JSONArray grid;
    final StringBuilder summary=new StringBuilder();
    final Set<String> changed=new LinkedHashSet<>();
    final Set<String> projects=new LinkedHashSet<>();
    final List<LiveSpec> previews=new ArrayList<>();
    boolean widgets;
    String source;
    private final Map<String,String> names;
    private final int cols,rows,originalColumns;
    HomePlan(HomeLayout home,Prefs p,JSONArray current,Map<String,String> names)throws Exception{
        layout=new HomeLayout(home.snapshot());settings=Prefs.parse(p.json.toString());grid=new JSONArray(current.toString());
        this.names=new LinkedHashMap<>(names);cols=grid.getInt(0);rows=grid.getInt(1);originalColumns=settings.json.getInt("columns");
        require(cols>=3&&cols<=6&&rows>=3&&rows<=10);
    }
    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException();}
    private static int number(String s,int max){require(s.matches("[1-9][0-9]{0,4}"));int n=Integer.parseInt(s);require(n<=max);return n;}
    private static String color(String s){require(s.matches("#[0-9A-Fa-f]{6}"));return s;}
    private String t(String ru,String en){return settings.t(ru,en);}
    void parse(String text)throws Exception{
        String[] lines=text.split("\n",-1);int count=lines.length-(lines[lines.length-1].isEmpty()?1:0);
        require(count>0&&count<=48&&text.length()<=16384);
        for(int i=0;i<count;i++){
            try{
                String[] a=lines[i].split("\t",-1);require(a.length>=3);
                for(String field:a)require(!field.trim().isEmpty()&&!field.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*"));
                summary.append("• ");
                switch(a[0]){
                    case "home":shortcut(a);break;
                    case "theme":theme(a);break;
                    case "widget":widget(a);break;
                    case "live":live(a);break;
                    case "config":config(a);break;
                    case "project":
                        if(a[1].equals("source")){
                            require(count==1&&a.length==3);source=ProjectStore.name(a[2]);
                            summary.append(t("Распаковать исходники MOTE в новый проект: ","Extract MOTE sources to new project: ")).append(source)
                                .append(t("\nПравки Java требуют сборки и установки APK. Отмена раскладки не удаляет проект.","\nJava edits require rebuilding and installing an APK. Layout undo does not delete projects."));
                        }else project(a);break;
                    default:throw new IllegalArgumentException();
                }
                summary.append('\n');
            }catch(Exception bad){throw new IllegalArgumentException(t("Проверь команду №","Check command #")+(i+1));}
        }
        long used=0;
        for(int i=2;i<grid.length();i++){
            JSONArray v=grid.getJSONArray(i);long mask=((1L<<v.getInt(2))-1)<<v.getInt(1);
            if(v.getInt(3)==2)mask|=mask<<cols;
            if((used&mask)!=0)throw new IllegalArgumentException(t("Виджеты перекрывают друг друга","Widgets overlap"));
            used|=mask;
        }
        require(Long.bitCount(used)<cols*rows);
        if(widgets)require(settings.json.getInt("columns")==originalColumns);
        Prefs.parse(settings.json.toString());
    }
    private void config(String[] a)throws Exception{
        require(a.length==4&&a[1].equals("set"));String key=a[2],value=a[3];Object next;
        switch(key){
            case "columns":case "fontScale":case "keyboardHeight":next=number(value,150);break;
            case "language":next=value;break;
            case "eco":require(value.matches("true|false"));next=Boolean.valueOf(value);break;
            case "extraKeys":JSONArray keys=new JSONArray();for(String k:value.split(",",-1)){require(k.matches("[A-Z0-9]{1,8}"));keys.put(k);}next=keys;break;
            default:throw new IllegalArgumentException();
        }
        summary.append(key).append(": ").append(settings.json.opt(key)).append(" → ").append(next);
        settings.json.put(key,next);Prefs.parse(settings.json.toString());
    }
    private void project(String[] a)throws Exception{
        require((a.length==4||a.length==5)&&a[1].equals("pin")&&a[2].matches("web|file|folder|run|code"));
        String project=ProjectStore.name(a[3]),path=a.length==5?a[4]:"";
        if(!path.isEmpty())ShareFiles.path(path);
        boolean whole=a[2].matches("web|run|code");
        require((!whole||path.isEmpty())&&(!a[2].equals("file")||!path.isEmpty()));
        String id=a[2]+"/"+project+(whole?"":"/"+path);
        projects.add(id);names.put(id,path.isEmpty()?project:path.substring(path.lastIndexOf('/')+1));
        layout.pin(id,true);if(a[2].equals("web"))layout.pins.add(id);changed.add(id);summary.append(t("Закрепить ","Pin ")).append(id);
    }
    void validateProjects(ProjectStore store)throws Exception{
        for(String id:projects){
            String[] split=id.split("/",3);String kind=split[0];boolean file=!kind.matches("folder|code");
            String relative=kind.equals("web")?"index.html":kind.equals("run")?"main.sh":kind.equals("code")?"":split[2];
            java.nio.file.Path path=ShareFiles.source(store,split[1],relative,file);
            if(file)require(java.nio.file.Files.size(path)<=ProjectStore.MAX_FILE);
        }
    }
    private void live(String[] a)throws Exception{
        String id=a[2];int index=-1,count=0;long occupied=0;
        for(int k=2;k<grid.length();k++){
            JSONArray v=grid.getJSONArray(k);
            if(v.getInt(0)==LiveSpec.TYPE){count++;if(id.equals(v.getString(4))){index=k;continue;}}
            long mask=((1L<<v.getInt(2))-1)<<v.getInt(1);occupied|=mask;if(v.getInt(3)==2)occupied|=mask<<cols;
        }
        widgets=true;summary.append(t("Виджет · ","Widget · ")).append(id);
        if(a[1].equals("remove")){require(a.length==3&&index>=0);grid.remove(index);summary.append(t(" · убрать"," · remove"));return;}
        require(a[1].equals("set")&&a.length==6&&(index>=0||count<LiveSpec.LIMIT));
        LiveSpec spec=new LiveSpec(id,(JSONObject)LiveSpec.parse(a[5]));int w=number(a[3],cols),h=number(a[4],2);
        require(spec.buttons.length()<=w);
        int at=-1;long shortcuts=0;
        for(int k=0;k<Math.min(cols*rows,layout.slots.size());k++)if(!layout.slots.get(k).isEmpty())shortcuts|=1L<<k;
        for(int n=-1;n<2*cols*rows;n++){
            int pos=n<0?(index<0?-1:grid.getJSONArray(index).getInt(1)):n%(cols*rows);
            if(pos<0||pos%cols+w>cols||pos/cols+h>rows)continue;
            long mask=((1L<<w)-1)<<pos;if(h==2)mask|=mask<<cols;
            if((mask&occupied)==0&&(n<0||n>=cols*rows||(mask&shortcuts)==0)){at=pos;break;}
        }
        require(at>=0);JSONArray v=new JSONArray().put(LiveSpec.TYPE).put(at).put(w).put(h).put(id).put(spec.spec);
        if(index<0)grid.put(v);else grid.put(index,v);previews.add(spec);
        summary.append(" · ").append(w).append('×').append(h).append(" · ").append(spec.title).append("\n");
        if(!spec.url.isEmpty())summary.append("HTTPS GET · ").append(spec.seconds).append(" s\n").append(spec.url).append('\n');
        if(spec.source.equals("data"))summary.append(t("Данные из Debian\n","Data from Debian\n"));
        summary.append(t("Нажатие: ","Tap: ")).append(spec.tap).append(" ").append(spec.buttons);
    }
    private void shortcut(String[] a)throws Exception{
        String id=a[2],op=a[1];require(names.containsKey(id));changed.add(id);
        summary.append(names.get(id)).append(" · ");
        if(op.equals("pin")||op.equals("unpin")){
            require(a.length==3);boolean pin=op.equals("pin");layout.pin(id,pin);
            summary.append(pin?t("закрепить","pin"):t("убрать с главной","unpin"));return;
        }
        require(layout.slots.contains(id));
        if(op.equals("reset")){require(a.length==3);layout.styles.remove(id);summary.append(t("исходный вид","reset style"));return;}
        require(a.length==4);String value=a[3];
        switch(op){
            case "move":
                int capacity=cols*rows;
                int at=number(value,((layout.slots.size()+capacity-1)/capacity)*capacity)-1;
                summary.append(t("место ","slot ")).append(layout.slots.indexOf(id)+1).append(" → ").append(at+1);
                if(at<layout.slots.size()&&!layout.slots.get(at).isEmpty())summary.append(" (").append(names.get(layout.slots.get(at))).append(")");
                layout.move(id,at);return;
            case "rename":require(value.length()<=32&&value.equals(value.trim()));summary.append(t("название","label"));break;
            case "color":color(value);summary.append(t("цвет","color"));break;
            case "shape":require(Arrays.asList("circle","rounded","square").contains(value));summary.append(t("форма","shape"));break;
            case "icon":require(Arrays.asList("terminal","projects","monitor","settings","console","link","apps","store","widgets","web").contains(value));summary.append(t("значок","icon"));break;
            default:throw new IllegalArgumentException();
        }
        JSONObject style=layout.styles.optJSONObject(id);if(style==null)style=new JSONObject();
        layout.styles.put(id,style.put(op,value));summary.append(" → ").append(value);
    }
    private void theme(String[] a)throws Exception{
        require(a.length==3);String value=a[2];
        switch(a[1]){
            case "set":
                int i=THEMES.indexOf(value);require(i>=0);
                settings.json.put("theme",value).put("accent",new String[]{"#FF8500","#83FF48","#26DFFF","#B68AFF","#A84400"}[i]);
                summary.append(t("Тема","Theme"));break;
            case "accent":settings.json.put("accent",color(value));summary.append(t("Акцент","Accent"));break;
            case "wallpaper":require(Arrays.asList("system","none","grid","glow").contains(value));settings.json.put("wallpaper",value);summary.append(t("Обои","Wallpaper"));break;
            default:throw new IllegalArgumentException();
        }
        summary.append(" → ").append(value);
    }
    private void widget(String[] a)throws Exception{
        int type=TYPES.indexOf(a[2]);require(type>=0);widgets=true;
        int index=-1;for(int i=2;i<grid.length();i++)if(grid.getJSONArray(i).getInt(0)==type)index=i;
        summary.append(t("Виджет ","Widget ")).append(a[2]);
        if(a[1].equals("remove")){require(a.length==3&&index>=0);grid.remove(index);summary.append(t(" · убрать"," · remove"));return;}
        require(a.length==7&&a[1].equals("set"));
        int x=number(a[3],cols),y=number(a[4],rows),w=number(a[5],cols),h=number(a[6],2);
        require(x+w<=cols+1&&y+h<=rows+1&&(type!=WidgetBoard.MONITOR||w>=2));
        JSONArray v=new JSONArray().put(type).put((y-1)*cols+x-1).put(w).put(h);
        if(index<0)grid.put(v);else grid.put(index,v);
        summary.append(" → (").append(x).append(", ").append(y).append(") · ").append(w).append('×').append(h);
    }
    static String describe(HomeLayout layout,Prefs p,JSONArray grid,int capacity)throws JSONException{
        int cols=grid.getInt(0);StringBuilder s=new StringBuilder();
        s.append("theme ").append(p.json.optString("theme")).append(" accent ").append(p.json.optString("accent")).append(" wallpaper ").append(p.json.optString("wallpaper"));
        s.append("\nconfig ").append(p.json);
        s.append("\ncolumns ").append(cols).append(" slots/page ").append(capacity).append(" (bottom left, across then up; avoid widgets)\n");
        for(int i=0;i<layout.slots.size();i++){
            String id=layout.slots.get(i);s.append(i+1).append('\t').append(id);
            if(layout.styles.has(id))s.append('\t').append(layout.styles.optJSONObject(id));s.append('\n');
        }
        s.append("widget grid ").append(cols).append('x').append(grid.getInt(1)).append(" (type x y w h)\n");
        for(int i=2;i<grid.length();i++){
            JSONArray v=grid.getJSONArray(i);int pos=v.getInt(1);
            boolean live=v.getInt(0)==LiveSpec.TYPE;
            s.append(live?"live/"+v.getString(4):TYPES.get(v.getInt(0))).append(' ').append(pos%cols+1).append(' ').append(pos/cols+1).append(' ').append(v.getInt(2)).append(' ').append(v.getInt(3));
            if(live)s.append(' ').append(v.getJSONObject(5));s.append('\n');
        }
        return s.toString();
    }
}
