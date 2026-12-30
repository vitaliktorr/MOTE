package dev.mobileterminal;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.Locale;

/** Local editing is independent of Debian and keeps all changes in a private preview until Save. */
final class ShortcutEditor {
    private final HomeActivity screen;
    private final HomeLayout sample;
    private final Prefs p;
    private final String id,name;
    final JSONObject style;
    private final LinearLayout body,preview;
    private final EditText label,color;
    private boolean valid=true;

    ShortcutEditor(HomeActivity a,HomeLayout layout,Prefs settings,String id,String name)throws JSONException{
        screen=a;sample=new HomeLayout(layout.snapshot());p=settings;this.id=id;this.name=name;
        if(!sample.styles.has(id))sample.styles.put(id,new JSONObject());
        style=sample.styles.getJSONObject(id);
        body=Ui.column(a);preview=new LinearLayout(a);preview.setGravity(Gravity.CENTER);
        body.addView(preview,-1,dp(66));
        label=Ui.edit(a,name);label.setSingleLine();label.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        label.setText(style.optString("rename"));label.setContentDescription(p.t("Название","Label"));
        body.addView(label,-1,dp(46));
        heading(p.t("Форма","Shape"));
        LinearLayout shapes=row();
        String[] titles={p.t("Авто","Auto"),p.t("Круг","Circle"),p.t("Скруглённая","Rounded"),p.t("Квадрат","Square")};
        String[] keys={"","circle","rounded","square"};
        for(int i=0;i<keys.length;i++){
            String key=keys[i];Button b=Ui.button(a,titles[i],()->{put("shape",key);refresh();});
            b.setTextSize(14);shapes.addView(b,-2,dp(44));
        }
        heading(p.t("Значок","Icon"));
        LinearLayout icons=row();
        String[] ru={"Исходный","Терминал","Проекты","Монитор","Настройки","Консоль","Co-op","Приложения","Магазин","Виджеты","Веб"};
        int index=0;
        for(String icon:new String[]{"","terminal","projects","monitor","settings","console","link","apps","store","widgets","web"}){
            View v=icon.isEmpty()?screen.previewIcon(id,layoutWithoutStyle(layout),p):new LauncherIcon(a,icon,p.accent(),true);
            v.setContentDescription(p.t(ru[index++],icon.isEmpty()?"Original icon":icon+" icon"));
            v.setOnClickListener(view->{put("icon",icon);refresh();});addSquare(icons,v);
        }
        heading(p.t("Цвет фона","Background color"));
        color=Ui.edit(a,p.t("Авто или #RRGGBB","Auto or #RRGGBB"));color.setSingleLine();color.setText(style.optString("color"));
        color.setContentDescription(p.t("Цвет фона","Background color"));
        LinearLayout palette=row();
        palette.addView(Ui.button(a,p.t("Авто","Auto"),()->color.setText("")),-2,dp(46));
        for(String hex:new String[]{"#FF8500","#B68AFF","#26DFFF","#83FF48","#FF6985","#FFFFFF","#202124"}){
            View chip=new View(a);chip.setContentDescription(hex);chip.setBackground(Ui.fill(a,Color.parseColor(hex),24));
            chip.setOnClickListener(v->color.setText(hex));addSquare(palette,chip);
        }
        body.addView(color,-1,dp(46));
        TextWatcher watch=new TextWatcher(){
            public void afterTextChanged(Editable text){refresh();}
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
        };
        label.addTextChangedListener(watch);color.addTextChangedListener(watch);refresh();
    }
    private HomeLayout layoutWithoutStyle(HomeLayout layout)throws JSONException{
        HomeLayout clean=new HomeLayout(layout.snapshot());clean.styles.remove(id);return clean;
    }
    private int dp(int n){return Ui.dp(screen,n);}
    private void heading(String text){TextView v=Ui.text(screen,text,14,Ui.MUTED);v.setPadding(0,dp(8),0,dp(4));body.addView(v);}
    private LinearLayout row(){
        HorizontalScrollView scroll=new HorizontalScrollView(screen);LinearLayout items=new LinearLayout(screen);
        scroll.addView(items);body.addView(scroll,-1,-2);return items;
    }
    private void addSquare(LinearLayout row,View view){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.rightMargin=dp(8);row.addView(view,lp);
    }
    private void put(String key,String value){
        try{if(value.isEmpty())style.remove(key);else style.put(key,value);}catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    private void refresh(){
        String text=label.getText().toString().trim(),hex=color.getText().toString().trim();
        valid=false;
        if(text.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}].*")){label.setError(p.t("Проверь название","Check label"));return;}
        if(!hex.isEmpty()&&!hex.matches("#[0-9a-fA-F]{6}")){color.setError("#RRGGBB");return;}
        label.setError(null);color.setError(null);put("rename",text);put("color",hex.toUpperCase(Locale.ROOT));
        preview.removeAllViews();preview.addView(screen.previewIcon(id,sample,p),dp(54),dp(54));
        TextView title=Ui.text(screen,sample.label(id,name),16,Ui.TEXT);title.setPadding(dp(12),0,0,0);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);preview.addView(title);
        valid=true;
    }
    AlertDialog show(Runnable save){
        ScrollView scroll=new ScrollView(screen);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(screen).setTitle(p.t("Настроить ярлык","Customize shortcut")).setView(scroll)
            .setPositiveButton(p.t("Сохранить","Save"),null).setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(p.t("Сбросить","Reset"),null).show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{put("icon","");put("shape","");label.setText("");color.setText("");refresh();});
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{refresh();if(valid){dialog.dismiss();save.run();}});
        return dialog;
    }
}
