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
    private void render(){
        p=Prefs.get(this);LinearLayout body=Ui.scroll(this,p.t("Настройки","Settings"));
        String version="";
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        body.addView(Ui.text(this,"MOTE / "+version,12,p.accent()));
        body.addView(Ui.button(this,p.t("Телефон и уведомления","Phone and notifications"),()->Ui.open(this,PhoneActivity.class)));
        body.addView(Ui.button(this,p.t("Обновления · GitHub","Updates · GitHub"),()->Ui.open(this,UpdatesActivity.class)));
        boolean eco=p.json.optBoolean("eco");
        body.addView(Ui.button(this,p.t("Опрос ресурсов на главной: ","Home resource sampling: ")+(eco?p.t("только при открытии","on open only"):p.t("каждые 5 с","every 5s")),()->change("eco",!eco)));
        body.addView(Ui.text(this,p.t("Внешний вид","Appearance"),24,Ui.TEXT));
        body.addView(Ui.text(this,p.t("Квадратные клавиши / моноширинный интерфейс","Square keys / monospace interface"),12,Ui.MUTED));
        String[] themes={"orange","green","cyan","violet","paper"};String[] names={p.t("Яркий оранжевый","Vivid orange"),"Phosphor / Green","Ice / Cyan","Ultraviolet",p.t("Бумага / светлая","Paper / Light")};
        body.addView(Ui.button(this,p.t("Тема: ","Theme: ")+names[java.util.Arrays.asList(themes).indexOf(p.json.optString("theme"))],()->new AlertDialog.Builder(this).setTitle(p.t("Тема","Theme")).setSingleChoiceItems(names,java.util.Arrays.asList(themes).indexOf(p.json.optString("theme")),(d,i)->{try{p.json.put("theme",themes[i]);p.json.put("accent",new String[]{"#FF8500","#83FF48","#26DFFF","#B68AFF","#A84400"}[i]);p.save(this);d.dismiss();render();}catch(Exception e){Ui.error(this,e);}}).setNegativeButton(android.R.string.cancel,null).show()));
        body.addView(Ui.button(this,p.t("Обои домашнего экрана","Home wallpaper"),()->new AlertDialog.Builder(this).setItems(new String[]{p.t("Без обоев","None"),p.t("Терминальная сетка","Terminal grid"),p.t("Свечение темы","Theme glow"),p.t("Выбрать изображение…","Choose image…")},(d,i)->{if(i==3)startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),3);else change("wallpaper",new String[]{"none","grid","glow"}[i]);}).show()));
        body.addView(Ui.button(this,p.t("Размер шрифта: ","Font size: ")+p.json.optInt("fontScale")+"%",()->{String[] labels={"85%","100%","115%","130%"};new AlertDialog.Builder(this).setTitle(p.t("Размер шрифта интерфейса и терминала","Interface and terminal font size")).setItems(labels,(d,i)->change("fontScale",new int[]{85,100,115,130}[i])).show();}));
        body.addView(Ui.button(this,p.t("Язык: ","Language: ")+p.json.optString("language"),()->new AlertDialog.Builder(this).setItems(new String[]{"Русский","English",p.t("Системный","System")},(d,i)->change("language",new String[]{"ru","en","auto"}[i])).show()));
        body.addView(Ui.text(this,p.t("Обои меняют только этот лаунчер. Раскладка RU/EN переключается отдельно на клавиатуре.","Wallpaper affects only this launcher. Switch RU/EN layout separately on the keyboard."),12,Ui.MUTED));
        body.addView(Ui.button(this,p.t(advanced?"Скрыть дополнительные настройки":"Дополнительно: клавиатура, JSON, лицензии",advanced?"Hide advanced settings":"Advanced: keyboard, JSON, licenses"),()->{advanced=!advanced;render();}));
        if(advanced){
        body.addView(Ui.button(this,p.t("Открытые компоненты и лицензии","Open source and licenses"),()->licenses()));
        body.addView(Ui.button(this,p.t("1. Разрешить Mobile Keyboard","1. Enable Mobile Keyboard"),()->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))));
        body.addView(Ui.button(this,p.t("2. Выбрать клавиатуру","2. Select keyboard"),()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker()));
        body.addView(Ui.text(this,p.t("Клавиатура без записи ввода, сети и автокоррекции. Ctrl/Alt/Shift действуют на следующую клавишу, Caps фиксируется. RU/EN меняет язык; удержание открывает выбор IME. Сочетания в RU используют соответствующие физические EN-клавиши.","No input logging, network or autocorrection. Ctrl/Alt/Shift are one-shot; Caps stays on. RU/EN changes language; hold it to pick another IME. RU shortcuts use the corresponding physical EN keys."),14,Ui.MUTED));
        body.addView(Ui.button(this,"Русский / English / Auto",()->new AlertDialog.Builder(this).setItems(new String[]{"Русский","English","Auto"},(d,i)->{try{p.json.put("language",new String[]{"ru","en","auto"}[i]);p.save(this);render();}catch(Exception e){Ui.error(this,e);}}).show()));
        TextView title=Ui.text(this,p.t("Настройка через JSON","Customize with JSON"),22,Ui.TEXT);title.setPadding(0,Ui.dp(this,20),0,Ui.dp(this,10));body.addView(title);
        body.addView(Ui.text(this,p.t("Этот файл можно менять с помощью ИИ. Только проверяемые настройки, без выполнения кода. Последняя конфигурация сохраняется для отката. Раскладка и высота применяются при следующем открытии клавиатуры.","Edit this file with an AI assistant. Validated settings only, no code execution. Previous settings are kept for rollback. Keyboard changes apply when reopened."),14,Ui.MUTED));
        config=Ui.edit(this,"JSON");config.setTypeface(android.graphics.Typeface.MONOSPACE);config.setTextSize(13);config.setMinLines(10);config.setGravity(android.view.Gravity.TOP);config.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);try{config.setText(p.json.toString(2));}catch(Exception ignored){}body.addView(config);
        body.addView(Ui.button(this,p.t("Проверить и сохранить","Validate and save"),()->apply(config.getText().toString())));
        body.addView(Ui.button(this,p.t("Импорт JSON","Import JSON"),()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1)));
        body.addView(Ui.button(this,p.t("Экспорт JSON","Export JSON"),()->{try{Prefs.parse(config.getText().toString());startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"mobileterminal-config.json"),2);}catch(Exception e){Ui.error(this,e);}}));
        body.addView(Ui.button(this,p.t("Откатить конфигурацию","Roll back configuration"),()->{try{apply(Prefs.read(openFileInput("config.previous.json"),16384));}catch(Exception e){Ui.error(this,e);}}));
        body.addView(Ui.button(this,p.t("Сбросить только настройки","Reset settings only"),()->new AlertDialog.Builder(this).setMessage(p.t("Проекты не будут удалены.","Projects will not be deleted.")).setPositiveButton("OK",(d,w)->apply(Prefs.DEFAULT)).setNegativeButton(android.R.string.cancel,null).show()));
        }
        body.addView(Ui.text(this,p.t("Возврат к заводскому экрану","Restore stock home"),18,p.accent()));
        body.addView(Ui.text(this,p.t("Сначала экспортируй проекты в ZIP и выбери заводской лаунчер. При удалении MOTE пропадут локальные проекты, Linux и настройки.","Export your projects to ZIP and choose the stock launcher first. Uninstalling MOTE deletes local projects, Linux and settings."),13,Ui.MUTED));
        body.addView(Ui.button(this,p.t("Сменить лаунчер","Change launcher"),()->{try{startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));}catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}}));
        body.addView(Ui.button(this,p.t("Удаление MOTE · О приложении","Uninstall MOTE · App info"),()->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}catch(Exception e){Ui.error(this,e);}}));
    }
    private void apply(String raw){try{Prefs.parse(raw).save(this);render();Ui.toast(this,p.t("Сохранено","Saved"));}catch(Exception e){Ui.error(this,e);}}
    private void change(String key,Object value){try{p.json.put(key,value);p.save(this);render();}catch(Exception e){Ui.error(this,e);}}
    private void licenses(){String[] files={"COPYING.GPL-3.0","LICENSE.Apache-2.0","PRoot.COPYING","talloc.LICENSE","libandroid-shmem.LICENSE","runtime-NOTICE.txt","debian-rootfs-NOTICE.txt","OpenCode-NOTICE.txt"};new AlertDialog.Builder(this).setTitle("Termux · PRoot · Debian · OpenCode").setItems(new String[]{"Termux / GPLv3","Termux / Apache 2.0","PRoot / GPLv2 or later","talloc / LGPLv3 or later","android-shmem / BSD-3-Clause",p.t("Происхождение runtime и изменения","Runtime provenance and modifications"),p.t("Debian rootfs / происхождение и лицензии пакетов","Debian rootfs / provenance and package licenses"),"OpenCode / MIT"},(d,i)->license(files[i])).setNegativeButton(android.R.string.cancel,null).show();}
    private void license(String name){try{String text=Prefs.read(getAssets().open("licenses/"+name),65536);ScrollView scroll=new ScrollView(this);TextView label=Ui.text(this,text,12,Ui.TEXT);label.setTextIsSelectable(true);scroll.setBackgroundColor(Ui.BG);scroll.addView(label);new AlertDialog.Builder(this).setTitle(name).setView(scroll).setPositiveButton("OK",null).show();}catch(Exception e){Ui.error(this,e);}}
    @Override public void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;try{if(req==3){HomeWallpaper.importImage(this,data.getData());change("wallpaper","image");return;}if(req==1){String raw=Prefs.read(getContentResolver().openInputStream(data.getData()),16384);Prefs.parse(raw);config.setText(raw);}if(req==2){byte[] bytes=Prefs.parse(config.getText().toString()).json.toString(2).getBytes(StandardCharsets.UTF_8);try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("No output");out.write(bytes);}}}catch(Exception e){Ui.error(this,e);}}
}
