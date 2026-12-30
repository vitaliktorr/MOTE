package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

final class Ui {
    static int BG=0xff0c0d0d, PANEL=0xff131514, TEXT=0xffcecfc7, MUTED=0xff81867d, BORDER=0xff343832, AMBER=0xffff8500;
    private static float fontScale=1;
    static Typeface regular(Context c){return c.getResources().getFont(R.font.roboto);}
    static Typeface mono(Context c){return c.getResources().getFont(R.font.roboto_mono);}
    private static Typeface medium;
    static Typeface medium(Context c){
        if(medium==null)medium=android.os.Build.VERSION.SDK_INT>=28?Typeface.create(regular(c),530,false):Typeface.create(regular(c),Typeface.BOLD);
        return medium;
    }
    static void configure(Context c){Prefs p=Prefs.get(c);boolean light=p.json.optString("theme").equals("paper");BG=light?0xffeeeade:0xff0c0d0d;PANEL=light?0xfffaf7ed:0xff131514;TEXT=light?0xff252923:0xffe0e1d9;MUTED=light?0xff596052:0xff92988b;BORDER=light?0xffa6ab9c:0xff343832;AMBER=p.accent();fontScale=p.json.optInt("fontScale",100)/100f;if(c instanceof Activity){Activity a=(Activity)c;a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);a.getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);}}
    static int dp(Context c, float n) { return Math.round(n*c.getResources().getDisplayMetrics().density); }
    static GradientDrawable shape(Context c, int color, int r) { GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(0);d.setStroke(dp(c,1),BORDER);return d; }
    static android.graphics.drawable.StateListDrawable keyBackground(Context c,boolean active,int accent){android.graphics.drawable.StateListDrawable d=new android.graphics.drawable.StateListDrawable();d.addState(new int[]{android.R.attr.state_pressed},fill(c,tint(PANEL,accent,.55f),10));d.addState(new int[]{},fill(c,active?accent:tint(PANEL,TEXT,.09f),10));return d;}
    static TextView text(Context c,String s,int size,int color) { TextView t=new TextView(c); t.setText(s); t.setTextSize(size*fontScale); t.setTextColor(color);t.setTypeface(size>=18?medium(c):regular(c));return t; }
    static GradientDrawable fill(Context c,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    static android.graphics.drawable.Drawable icon(Context c,int id,int tint,int size){
        android.graphics.drawable.Drawable drawable=c.getDrawable(id).mutate();drawable.setTint(tint);
        drawable.setBounds(0,0,dp(c,size),dp(c,size));return drawable;
    }
    static int tint(int base,int color,float amount){return android.graphics.Color.rgb(
        Math.round(android.graphics.Color.red(base)*(1-amount)+android.graphics.Color.red(color)*amount),
        Math.round(android.graphics.Color.green(base)*(1-amount)+android.graphics.Color.green(color)*amount),
        Math.round(android.graphics.Color.blue(base)*(1-amount)+android.graphics.Color.blue(color)*amount));}
    static android.graphics.drawable.RippleDrawable surface(Context c,int color,int radius){
        int ripple=(TEXT&0x00ffffff)|0x26000000;
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ripple),fill(c,color,radius),null);
    }
    static LinearLayout column(Context c) { configure(c);LinearLayout l=new LinearLayout(c); l.setOrientation(1); l.setBackgroundColor(BG); l.setPadding(dp(c,16),dp(c,8),dp(c,16),dp(c,8)); return l; }
    static LinearLayout panel(Context c){LinearLayout p=new LinearLayout(c);p.setOrientation(1);p.setPadding(dp(c,14),dp(c,12),dp(c,14),dp(c,12));p.setBackground(fill(c,PANEL,16));return p;}
    static LinearLayout ctrlShortcuts(Context c,Prefs p,boolean terminal,java.util.function.IntConsumer send){
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        String[] actions={p.t("Всё","All"),p.t("Копия","Copy"),p.t("Вставить","Paste"),p.t("Отмена","Undo")};
        for(int i=0;i<4;i++){
            char letter="ACVZ".charAt(i);String combo="Ctrl+"+letter;
            Button key=button(c,terminal?combo:letter+" · "+actions[i],()->send.accept(KeyEvent.KEYCODE_A+letter-'A'));
            key.setContentDescription(combo);key.setFocusable(false);key.setSingleLine();key.setPadding(dp(c,3),0,dp(c,3),0);
            key.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            key.setBackground(surface(c,tint(PANEL,p.accent(),.18f),10));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(c,36),1);lp.setMargins(dp(c,2),dp(c,2),dp(c,2),dp(c,2));row.addView(key,lp);
        }
        return row;
    }
    static LinearLayout page(Activity a,String title) {
        LinearLayout l=column(a);insets(l);Toolbar bar=new Toolbar(a);bar.setTitle(title);bar.setTitleTextColor(TEXT);
        for(int i=0;i<bar.getChildCount();i++)if(bar.getChildAt(i) instanceof TextView)((TextView)bar.getChildAt(i)).setTypeface(medium(a));
        android.graphics.drawable.Drawable back=a.getDrawable(R.drawable.ic_arrow_back).mutate();back.setTint(TEXT);bar.setNavigationIcon(back);bar.setNavigationContentDescription("Back / Назад");bar.setNavigationOnClickListener(v->a.onBackPressed());bar.setContentInsetStartWithNavigation(dp(a,48));
        l.addView(bar,new LinearLayout.LayoutParams(-1,dp(a,48)));a.setContentView(l);return l;
    }
    static void insets(View root) { if(android.os.Build.VERSION.SDK_INT>=35){final int l=root.getPaddingLeft(),t=root.getPaddingTop(),r=root.getPaddingRight(),b=root.getPaddingBottom();root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(l+bars.left,t+bars.top,r+bars.right,b+bars.bottom);return i;});} }
    static LinearLayout scroll(Activity a,String title) { LinearLayout root=page(a,title); ScrollView s=new ScrollView(a); LinearLayout body=column(a); body.setPadding(0,0,0,0); s.addView(body); root.addView(s,new LinearLayout.LayoutParams(-1,0,1)); return body; }
    static Button button(Context c,String s,Runnable r) { Button b=new Button(c); b.setText(s); b.setTypeface(medium(c));b.setTextColor(TEXT); b.setTextSize(16*fontScale); b.setAllCaps(false);b.setMinHeight(0);b.setMinimumHeight(dp(c,50));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(c,8),dp(c,7),dp(c,7),dp(c,7));b.setStateListAnimator(null);b.setBackground(surface(c,PANEL,14)); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(c,3),0,dp(c,3));b.setLayoutParams(p); b.setOnClickListener(v->r.run()); return b; }
    static EditText edit(Context c,String hint) { EditText e=new EditText(c); e.setTextColor(TEXT); e.setHintTextColor(MUTED); e.setHint(hint);e.setTypeface(regular(c));e.setTextSize(16*fontScale); e.setPadding(dp(c,14),dp(c,11),dp(c,14),dp(c,11)); e.setBackground(fill(c,PANEL,14)); return e; }
    static void open(Context c,Class<?> activity) { c.startActivity(new Intent(c,activity)); }
    static void error(Context c,Exception e) { new AlertDialog.Builder(c).setTitle("Mobile Terminal").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("OK",null).show(); }
    static void toast(Context c,String s) { Toast.makeText(c,s,Toast.LENGTH_SHORT).show(); }
}
