package dev.mobileterminal;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;

/** Material Icons Round for MOTE controls. Installed apps use their Android drawable. */
final class LauncherIcon extends ImageView {
    static View styled(Context c,View original,org.json.JSONObject style,int accent){
        if(style==null||(!style.has("icon")&&!style.has("color")&&!style.has("shape")))return original;
        View v=style.has("icon")?new LauncherIcon(c,style.optString("icon"),accent,true):original;
        int tone=style.has("color")?Color.parseColor(style.optString("color")):accent;
        String shape=style.optString("shape");
        v.setBackground(Ui.fill(c,tone,shape.equals("circle")?27:shape.equals("square")?0:15));
        v.setClipToOutline(true);
        if(!style.has("icon")){
            int pad=Ui.dp(c,8);v.setPadding(pad,pad,pad,pad);
        }
        if(v instanceof LauncherIcon)((ImageView)v).setColorFilter(Color.luminance(tone)>.4?Color.BLACK:Color.WHITE);
        return v;
    }
    static View component(Context context,String id,int color){
        if(!id.equals("linux")&&!id.equals("ai"))return new LauncherIcon(context,id,color,true);
        ImageView icon=new ImageView(context);
        boolean ai=id.equals("ai");
        icon.setBackground(Ui.fill(context,ai?0xff141111:Color.WHITE,15));
        icon.setClipToOutline(true);icon.setScaleType(ScaleType.FIT_CENTER);
        if(!ai){int inset=Ui.dp(context,6);icon.setPadding(inset,inset,inset,inset);}
        icon.setImageResource(ai?R.drawable.opencode:R.drawable.debian);
        return icon;
    }
    LauncherIcon(Context context,String id,int color,boolean tile){
        super(context);setScaleType(ScaleType.FIT_CENTER);
        int drawable;
        switch(id){
            case "terminal":drawable=R.drawable.ic_terminal;break;
            case "console":drawable=R.drawable.ic_code;break;
            case "projects":drawable=R.drawable.ic_folder;break;
            case "settings":drawable=R.drawable.ic_settings;break;
            case "bell":drawable=R.drawable.ic_notifications;break;
            case "monitor":drawable=R.drawable.ic_monitor_heart;break;
            case "sessions":drawable=R.drawable.ic_tab;break;
            case "link":drawable=R.drawable.ic_link;break;
            case "scanner":drawable=R.drawable.ic_scanner;break;
            case "store":drawable=R.drawable.ic_store;break;
            case "widgets":drawable=R.drawable.ic_widgets;break;
            case "up":drawable=R.drawable.ic_expand_less;break;
            case "down":drawable=R.drawable.ic_expand_more;break;
            case "apps":drawable=R.drawable.ic_apps;break;
            case "wifi":drawable=R.drawable.ic_wifi;break;
            case "bt":drawable=R.drawable.ic_bluetooth;break;
            case "battery":drawable=R.drawable.ic_battery_saver;break;
            default:drawable=R.drawable.ic_web;
        }
        setImageResource(drawable);
        int tone;
        switch(id){
            case "terminal":case "bt":tone=0xffbed9ff;break;
            case "sessions":case "link":tone=0xffd8c5ff;break;
            case "store":case "monitor":case "battery":tone=0xffa3e9cc;break;
            case "projects":case "apps":tone=Ui.tint(color,0xffffffff,.32f);break;
            case "console":case "wifi":tone=0xffffc6ad;break;
            default:tone=0xffdce0e9;
        }
        if(tile)setBackground(Ui.surface(context,tone,18));
        int inset=Ui.dp(context,tile?10:11);setPadding(inset,inset,inset,inset);
        setColorFilter(tile?Ui.tint(0xff101219,tone,.14f):color);
    }
}
