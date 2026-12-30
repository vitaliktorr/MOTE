package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class SettingsActivity extends Activity {
    private Prefs p;private EditText config;private boolean advanced;
    @Override public void onCreate(Bundle b){super.onCreate(b);render();}
    private void group(LinearLayout parent,int... icons){
        int start=parent.getChildCount()-icons.length;
        LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);
        rows.setBackground(Ui.fill(this,Ui.tint(Ui.PANEL,Ui.TEXT,.04f),23));
        rows.setClipToOutline(true);
        for(int icon:icons){
            Button b=(Button)parent.getChildAt(start);parent.removeViewAt(start);
            b.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
            b.setTypeface(Ui.regular(this));b.setMinimumHeight(Ui.dp(this,54));
            b.setPadding(Ui.dp(this,16),Ui.dp(this,10),Ui.dp(this,12),Ui.dp(this,10));
            b.setCompoundDrawables(Ui.icon(this,icon,p.accent(),22),null,Ui.icon(this,R.drawable.ic_chevron_right,Ui.MUTED,18),null);
            b.setCompoundDrawablePadding(Ui.dp(this,12));b.setBackground(Ui.surface(this,0,0));
            rows.addView(b,new LinearLayout.LayoutParams(-1,-2));
        }
        parent.addView(rows);
    }
    private void render(){
        p=Prefs.get(this);LinearLayout body=Ui.scroll(this,p.t("Настройки","Settings"));
        String version="",number="";
        try{android.content.pm.PackageInfo info=getPackageManager().getPackageInfo(getPackageName(),0);version=info.versionName;number=" · #"+Updates.version(info);}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        boolean beta=version.startsWith("1.")&&!version.equals("1.0.0");
        TextView build=Ui.text(this,p.t("Версия MOTE · ","MOTE version · ")+version+(beta?p.t(" · бета"," · beta"):"")+number,17,p.accent());build.setPadding(Ui.dp(this,12),Ui.dp(this,6),0,Ui.dp(this,10));body.addView(build);
        body.addView(Ui.button(this,p.t("Телефон и уведомления","Phone and notifications"),()->Ui.open(this,PhoneActivity.class)));
        body.addView(Ui.button(this,p.t("Обновления · GitHub","Updates · GitHub"),()->Ui.open(this,UpdatesActivity.class)));
        boolean eco=p.json.optBoolean("eco");
        body.addView(Ui.button(this,p.t("Монитор: ","Monitor: ")+(eco?p.t("при открытии","on open"):p.t("каждые 5 с","every 5s")),()->change("eco",!eco)));
        group(body,R.drawable.ic_notifications,R.drawable.ic_system_update_alt,R.drawable.ic_monitor_heart);
        body.addView(Ui.button(this,p.t("Co-op · Совместные вычисления","Co-op · Shared computing"),()->startActivity(new Intent(this,LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))));
        body.addView(Ui.button(this,p.t("Магазин приложений","App store"),()->Ui.open(this,StoreActivity.class)));
        group(body,R.drawable.ic_link,R.drawable.ic_store);
        TextView appearance=Ui.text(this,p.t("Внешний вид","Appearance"),15,Ui.MUTED);appearance.setPadding(Ui.dp(this,12),Ui.dp(this,20),0,Ui.dp(this,10));body.addView(appearance);
        String[] themes={"orange","green","cyan","violet","paper"};String[] names={p.t("Яркий оранжевый","Vivid orange"),"Phosphor / Green","Ice / Cyan","Ultraviolet",p.t("Бумага / светлая","Paper / Light")};
        body.addView(Ui.button(this,p.t("Тема: ","Theme: ")+names[java.util.Arrays.asList(themes).indexOf(p.json.optString("theme"))],()->new AlertDialog.Builder(this).setTitle(p.t("Тема","Theme")).setSingleChoiceItems(names,java.util.Arrays.asList(themes).indexOf(p.json.optString("theme")),(d,i)->{try{p.json.put("theme",themes[i]);p.json.put("accent",new String[]{"#FF8500","#83FF48","#26DFFF","#B68AFF","#A84400"}[i]);p.save(this);d.dismiss();render();}catch(Exception e){Ui.error(this,e);}}).setNegativeButton(android.R.string.cancel,null).show()));
        body.addView(Ui.button(this,p.t("Обои домашнего экрана","Home wallpaper"),()->new AlertDialog.Builder(this).setItems(new String[]{p.t("Системные обои","System wallpaper"),p.t("Без обоев","None"),p.t("Терминальная сетка","Terminal grid"),p.t("Свечение темы","Theme glow"),p.t("Выбрать изображение…","Choose image…")},(d,i)->{if(i==4)startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),3);else change("wallpaper",new String[]{"system","none","grid","glow"}[i]);}).show()));
        body.addView(Ui.button(this,p.t("Размер шрифта: ","Font size: ")+p.json.optInt("fontScale")+"%",()->{String[] labels={"85%","100%","115%","130%"};new AlertDialog.Builder(this).setTitle(p.t("Размер шрифта интерфейса и терминала","Interface and terminal font size")).setItems(labels,(d,i)->change("fontScale",new int[]{85,100,115,130}[i])).show();}));
        body.addView(Ui.button(this,p.t("Язык: ","Language: ")+p.json.optString("language"),()->new AlertDialog.Builder(this).setItems(new String[]{"Русский","English",p.t("Системный","System")},(d,i)->change("language",new String[]{"ru","en","auto"}[i])).show()));
        body.addView(Ui.button(this,p.t(advanced?"Скрыть дополнительные":"Дополнительно",advanced?"Hide advanced settings":"Advanced"),()->{advanced=!advanced;render();}));
        group(body,R.drawable.ic_palette,R.drawable.ic_wallpaper,R.drawable.ic_text_format,R.drawable.ic_language,R.drawable.ic_settings);
        if(advanced){
        body.addView(Ui.button(this,p.t("Открытые компоненты и лицензии","Open source and licenses"),()->licenses()));
        body.addView(Ui.button(this,p.t("1. Разрешить Mobile Keyboard","1. Enable Mobile Keyboard"),()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        body.addView(Ui.button(this,p.t("2. Выбрать клавиатуру","2. Select keyboard"),()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker()));
        body.addView(Ui.button(this,"Русский / English / Auto",()->new AlertDialog.Builder(this).setItems(new String[]{"Русский","English","Auto"},(d,i)->{try{p.json.put("language",new String[]{"ru","en","auto"}[i]);p.save(this);render();}catch(Exception e){Ui.error(this,e);}}).show()));
        TextView title=Ui.text(this,p.t("Настройка через JSON","Customize with JSON"),22,Ui.TEXT);title.setPadding(0,Ui.dp(this,20),0,Ui.dp(this,10));body.addView(title);
        config=Ui.edit(this,"JSON");config.setTypeface(Ui.mono(this));config.setTextSize(13);config.setMinLines(10);config.setGravity(android.view.Gravity.TOP);config.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);try{config.setText(p.json.toString(2));}catch(Exception ignored){}body.addView(config);
        body.addView(Ui.button(this,p.t("Проверить и сохранить","Validate and save"),()->apply(config.getText().toString())));
        body.addView(Ui.button(this,p.t("Импорт JSON","Import JSON"),()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1)));
        body.addView(Ui.button(this,p.t("Экспорт JSON","Export JSON"),()->{try{Prefs.parse(config.getText().toString());startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"mobileterminal-config.json"),2);}catch(Exception e){Ui.error(this,e);}}));
        body.addView(Ui.button(this,p.t("Откатить конфигурацию","Roll back configuration"),()->{try{apply(Prefs.read(openFileInput("config.previous.json"),16384));}catch(Exception e){Ui.error(this,e);}}));
        body.addView(Ui.button(this,p.t("Сбросить только настройки","Reset settings only"),()->new AlertDialog.Builder(this).setMessage(p.t("Проекты не будут удалены.","Projects will not be deleted.")).setPositiveButton("OK",(d,w)->apply(Prefs.DEFAULT)).setNegativeButton(android.R.string.cancel,null).show()));
        }
        TextView launcher=Ui.text(this,p.t("Рабочий стол","Home screen"),15,Ui.MUTED);launcher.setPadding(Ui.dp(this,12),Ui.dp(this,20),0,Ui.dp(this,10));body.addView(launcher);
        body.addView(Ui.button(this,p.t("Сменить лаунчер","Change launcher"),()->{try{startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}));
        body.addView(Ui.button(this,p.t("Удаление MOTE · О приложении","Uninstall MOTE · App info"),()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}catch(Exception e){Ui.error(this,e);}}));
        body.addView(Ui.text(this,p.t("До удаления экспортируй проекты и смени лаунчер. Данные MOTE и Linux будут удалены.","Export projects and switch launchers before uninstalling. MOTE data and Linux will be deleted."),13,Ui.MUTED));
    }
    private void apply(String raw){try{Prefs.parse(raw).save(this);render();Ui.toast(this,p.t("Сохранено","Saved"));}catch(Exception e){Ui.error(this,e);}}
    private void change(String key,Object value){try{p.json.put(key,value);p.save(this);render();}catch(Exception e){Ui.error(this,e);}}
    private void licenses(){
        String[] files={"COPYING.GPL-3.0","LICENSE.Apache-2.0","PRoot.COPYING","talloc.LICENSE","libandroid-shmem.LICENSE","runtime-NOTICE.txt","debian-rootfs-NOTICE.txt","OpenCode-NOTICE.txt","Material-Icons-NOTICE.txt","Roboto-OFL.txt","RobotoMono-OFL.txt","ZXing-NOTICE.txt"};
        String[] names={"Termux / GPLv3","Apache 2.0","PRoot / GPLv2 or later","talloc / LGPLv3 or later","android-shmem / BSD-3-Clause",p.t("Происхождение runtime и изменения","Runtime provenance and modifications"),p.t("Debian / происхождение и лицензии","Debian / provenance and licenses"),"OpenCode / MIT","Google Material Icons / Apache 2.0","Roboto / OFL 1.1","Roboto Mono / OFL 1.1","ZXing / Apache 2.0"};
        new AlertDialog.Builder(this).setTitle(p.t("Лицензии","Licenses")).setItems(names,(d,i)->license(files[i])).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void license(String name){try{String text=Prefs.read(getAssets().open("licenses/"+name),65536);ScrollView scroll=new ScrollView(this);TextView label=Ui.text(this,text,12,Ui.TEXT);label.setTextIsSelectable(true);scroll.setBackgroundColor(Ui.BG);scroll.addView(label);new AlertDialog.Builder(this).setTitle(name).setView(scroll).setPositiveButton("OK",null).show();}catch(Exception e){Ui.error(this,e);}}
    @Override public void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;try{if(req==3){HomeWallpaper.importImage(this,data.getData());change("wallpaper","image");return;}if(req==1){String raw=Prefs.read(getContentResolver().openInputStream(data.getData()),16384);Prefs.parse(raw);config.setText(raw);}if(req==2){byte[] bytes=Prefs.parse(config.getText().toString()).json.toString(2).getBytes(StandardCharsets.UTF_8);try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("No output");out.write(bytes);}}}catch(Exception e){Ui.error(this,e);}}
}
