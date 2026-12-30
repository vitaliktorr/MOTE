package dev.mobileterminal;

import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static dev.mobileterminal.ShareFiles.check;

/** A QR contains the exact offer shown at confirmation. Only data, never an Intent or a command. */
final class ShareCard {
    static final String PREFIX="mote-share1:";
    static final int MAX_WIRE=ShareFiles.LIMIT+4*1024*1024;
    final String kind,id;
    final int size;
    final JSONObject style;
    final String[] address;
    final String code;
    private static String encode(String s){return LanTls.code(s.getBytes(StandardCharsets.UTF_8));}
    private static String decode(String s)throws IOException{
        check(s.matches("[A-Za-z0-9_-]*"));
        String value=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Base64.decode(s,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING))).toString();
        check(encode(value).equals(s));return value;
    }
    static ShareCard make(String host,String kind,String id,JSONObject style,int size)throws Exception{
        if(style==null)style=new JSONObject();
        return parse(PREFIX+host+"/"+kind+"/"+encode(id)+"/"+size+"/"+encode(style.optString("rename"))+"/"+
            style.optString("color")+"/"+style.optString("shape")+"/"+style.optString("icon"));
    }
    static ShareCard parse(String code)throws Exception{
        check(code!=null&&code.length()<=1024&&code.startsWith(PREFIX));
        String[] a=code.substring(PREFIX.length()).split("/",-1);check(a.length==10);
        return new ShareCard(code,a);
    }
    private ShareCard(String raw,String[] a)throws Exception{
        code=raw;address=Arrays.copyOf(a,3);LanTls.validate(address);check(LanTls.local(a[0]).isSiteLocalAddress());
        kind=a[3];id=decode(a[4]);check(a[5].matches("0|[1-9][0-9]{0,7}"));size=Integer.parseInt(a[5]);
        check(size<=MAX_WIRE&&!id.isEmpty());
        switch(kind){
            case "widget":
                check(id.matches("[0-6]:[1-6]:[12]")&&(type()!=WidgetBoard.MONITOR||width()>=2));break;
            case "app":
                check(Arrays.asList("linux","ai","projects","terminal","link","scanner","store","sessions","console","monitor","settings").contains(id)
                    ||id.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+/[A-Za-z_$][A-Za-z0-9_.$]*"));break;
            case "bundle":check(id.matches("(0|[1-9][0-9]{0,2}):[01]")&&!id.equals("0:0"));break;
            case "tile":case "file":case "folder":case "web":ShareFiles.path(id);check(!id.contains("/"));break;
            default:throw new IOException("Unknown item");
        }
        check(hasFiles()==(size>0));
        String rename=decode(a[6]);style=new JSONObject();
        if(!rename.isEmpty()){
            check(rename.length()<=32&&rename.equals(rename.trim())&&!rename.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*"));
            style.put("rename",rename);
        }
        if(!a[7].isEmpty()){check(a[7].matches("#[a-fA-F0-9]{6}"));style.put("color",a[7]);}
        if(!a[8].isEmpty()){check(a[8].matches("circle|rounded|square"));style.put("shape",a[8]);}
        if(!a[9].isEmpty()){check(a[9].matches("terminal|projects|monitor|settings|console|link|apps|store|widgets|web"));style.put("icon",a[9]);}
        check(!(kind.equals("widget")||kind.equals("bundle"))||style.length()==0);
    }
    boolean hasFiles(){return !kind.equals("app")&&!kind.equals("widget");}
    int type(){return id.charAt(0)-'0';}
    int width(){return id.charAt(2)-'0';}
    int height(){return id.charAt(4)-'0';}
    String title(Prefs p){
        if(kind.equals("widget"))return p.t("Виджет · ","Widget · ")+WidgetBoard.names(p)[type()]+" · "+width()+" × "+height();
        if(kind.equals("bundle"))return p.t("Проектов: ","Projects: ")+id.split(":")[0]+(id.endsWith(":1")?p.t(" · заменить настройки MOTE и клавиатуры"," · replace MOTE and keyboard settings"):"")+"\n"+((size+1023)/1024)+p.t(" КиБ"," KiB");
        String label=kind.equals("tile")?p.t("Свой виджет","Custom widget"):kind.equals("app")?p.t("Ярлык приложения","App shortcut"):kind.equals("file")?p.t("Файл","File"):
            kind.equals("folder")?p.t("Папка","Folder"):p.t("Веб-проект","Web project");
        String name=kind.equals("app")&&!id.contains("/")?(id.equals("ai")?"OpenCode":id):id;
        return label+" · "+name+(style.has("rename")?"\n"+p.t("Подпись: ","Label: ")+style.optString("rename"):"")+
            (size==0?"":"\n"+((size+1023)/1024)+p.t(" КиБ"," KiB"));
    }
}
