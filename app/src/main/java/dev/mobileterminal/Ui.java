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
    static void configure(Context c){Prefs p=Prefs.get(c);boolean light=p.json.optString("theme").equals("paper");BG=light?0xffeeeade:0xff0c0d0d;PANEL=light?0xfffaf7ed:0xff131514;TEXT=light?0xff252923:0xffe0e1d9;MUTED=light?0xff596052:0xff92988b;BORDER=light?0xffa6ab9c:0xff343832;AMBER=p.accent();fontScale=p.json.optInt("fontScale",100)/100f;if(c instanceof Activity){Activity a=(Activity)c;a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);a.getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);}}
    static int dp(Context c, float n) { return Math.round(n*c.getResources().getDisplayMetrics().density); }
    static GradientDrawable shape(Context c, int color, int r) { GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(0);d.setStroke(dp(c,1),BORDER);return d; }
    static android.graphics.drawable.StateListDrawable keyBackground(Context c,boolean active,int accent){android.graphics.drawable.StateListDrawable d=new android.graphics.drawable.StateListDrawable();d.addState(new int[]{android.R.attr.state_pressed},shape(c,accent,0));d.addState(new int[]{},shape(c,active?accent:PANEL,0));return d;}
    static TextView text(Context c,String s,int size,int color) { TextView t=new TextView(c); t.setText(s); t.setTextSize(size*fontScale); t.setTextColor(color);t.setTypeface(Typeface.MONOSPACE);return t; }
    static LinearLayout column(Context c) { configure(c);LinearLayout l=new LinearLayout(c); l.setOrientation(1); l.setBackgroundColor(BG); l.setPadding(dp(c,10),dp(c,8),dp(c,10),dp(c,8)); return l; }
    static LinearLayout panel(Context c){LinearLayout p=new LinearLayout(c);p.setOrientation(1);p.setPadding(dp(c,9),dp(c,8),dp(c,9),dp(c,8));p.setBackground(shape(c,PANEL,0));return p;}
    static LinearLayout page(Activity a,String title) {
        LinearLayout l=column(a); insets(l); TextView t=text(a,"< "+title,16,Prefs.get(a).accent());t.setPadding(0,dp(a,6),0,dp(a,10));t.setContentDescription("Back / Назад");t.setOnClickListener(v->a.onBackPressed()); l.addView(t); a.setContentView(l); return l;
    }
    static void insets(View root) { if(android.os.Build.VERSION.SDK_INT>=35){final int l=root.getPaddingLeft(),t=root.getPaddingTop(),r=root.getPaddingRight(),b=root.getPaddingBottom();root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(l+bars.left,t+bars.top,r+bars.right,b+bars.bottom);return i;});} }
    static LinearLayout scroll(Activity a,String title) { LinearLayout root=page(a,title); ScrollView s=new ScrollView(a); LinearLayout body=column(a); body.setPadding(0,0,0,0); s.addView(body); root.addView(s,new LinearLayout.LayoutParams(-1,0,1)); return body; }
    static Button button(Context c,String s,Runnable r) { Button b=new Button(c); b.setText(s); b.setTypeface(Typeface.MONOSPACE);b.setTextColor(TEXT); b.setTextSize(12*fontScale); b.setAllCaps(false);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(c,6),0,dp(c,6),0);b.setStateListAnimator(null);b.setBackground(keyBackground(c,false,Prefs.get(c).accent())); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(c,42*Math.max(1,fontScale)));p.setMargins(0,dp(c,3),0,dp(c,3));b.setLayoutParams(p); b.setOnClickListener(v->r.run()); return b; }
    static EditText edit(Context c,String hint) { EditText e=new EditText(c); e.setTextColor(TEXT); e.setHintTextColor(MUTED); e.setHint(hint);e.setTypeface(Typeface.MONOSPACE);e.setTextSize(14*fontScale); e.setPadding(dp(c,10),dp(c,7),dp(c,10),dp(c,7)); e.setBackground(shape(c,PANEL,0)); return e; }
    static void open(Context c,Class<?> activity) { c.startActivity(new Intent(c,activity)); }
    static void error(Context c,Exception e) { new AlertDialog.Builder(c).setTitle("Mobile Terminal").setMessage(e.getMessage()==null?e.toString():e.getMessage()).setPositiveButton("OK",null).show(); }
    static void toast(Context c,String s) { Toast.makeText(c,s,Toast.LENGTH_SHORT).show(); }
}
