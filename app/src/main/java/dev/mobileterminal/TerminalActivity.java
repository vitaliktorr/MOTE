package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.termux.terminal.TerminalSession;
import com.termux.view.*;
import java.io.*;
import java.util.List;

/** Actual interactive PTY: Android shells and one explicitly started Linux guest. */
public class TerminalActivity extends Activity implements TerminalSessions.Listener {
    private final TerminalSessions manager=TerminalSessions.INSTANCE;
    private TerminalView terminal;
    private TerminalSession attached;
    private TextView status;
    private LinearLayout sessionBar,ctrlBar;
    private Prefs p;
    private File cwd;
    private int font=14;
    private final KeyState modifiers=new KeyState();
    private final java.util.Map<String,Button> modifierButtons=new java.util.HashMap<>();
    @Override public void onCreate(Bundle state){
        super.onCreate(state);p=Prefs.get(this);font=Math.round(15*p.json.optInt("fontScale",100)/100f);
        LinearLayout root=Ui.page(this,p.t("Терминал","Terminal"));
        root.setPadding(Ui.dp(this,6),root.getPaddingTop(),Ui.dp(this,6),root.getPaddingBottom());
        cwd=getFilesDir();
        try{String project=getIntent().getStringExtra("project");if(project!=null)cwd=new ProjectStore(new File(getFilesDir(),"projects")).project(project);}catch(Exception e){Ui.error(this,e);}
        sessionBar=new LinearLayout(this);sessionBar.setGravity(Gravity.CENTER_VERTICAL);
        status=Ui.text(this,"",11,Ui.MUTED);sessionBar.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        action(sessionBar,R.drawable.ic_content_paste,p.t("Вставить","Paste"),this::paste);
        action(sessionBar,R.drawable.ic_keyboard,p.t("Клавиатура","Keyboard"),this::keyboard);
        action(sessionBar,R.drawable.ic_more_horiz,p.t("Меню терминала","Terminal menu"),this::menu);root.addView(sessionBar);
        ctrlBar=Ui.ctrlShortcuts(this,p,true,this::shortcut);ctrlBar.setVisibility(View.GONE);root.addView(ctrlBar,-1,Ui.dp(this,44));
        terminal=new TerminalView(this,null);terminal.setTerminalViewClient(new Input(modifiers,this::refreshModifiers,this::keyboard,step->{font=Math.max(8,Math.min(28,font+step));terminal.setTextSize(Ui.dp(this,font));}));
        terminal.setFocusable(true);terminal.setFocusableInTouchMode(true);
        terminal.setTextSize(Ui.dp(this,font));terminal.setTypeface(Ui.mono(this));
        terminal.setKeepScreenOn(false);terminal.setIsTerminalViewKeyLoggingEnabled(false);
        root.addView(terminal,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout keyPanel=new LinearLayout(this);keyPanel.setOrientation(1);
        for(String[] row:new String[][]{{"ESC","TAB","CTRL","ALT","SHIFT","CAPS","DEL","ENTER"},{"HOME","END","PGUP","PGDN","LEFT","DOWN","UP","RIGHT"}}){LinearLayout keys=new LinearLayout(this);for(String key:row)key(keys,key);keyPanel.addView(keys);}root.addView(keyPanel);
        root.getViewTreeObserver().addOnGlobalLayoutListener(()->{android.graphics.Rect visible=new android.graphics.Rect();root.getWindowVisibleDisplayFrame(visible);android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();getWindowManager().getDefaultDisplay().getMetrics(metrics);boolean imeVisible=metrics.heightPixels-visible.bottom>Ui.dp(this,100);String ime=android.provider.Settings.Secure.getString(getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);int visibility=imeVisible&&ime!=null&&ime.startsWith(getPackageName()+"/")?View.GONE:View.VISIBLE;if(keyPanel.getVisibility()!=visibility)keyPanel.setVisibility(visibility);});
        if(state!=null){String handle=state.getString("session");for(TerminalSession s:manager.list())if(s.mHandle.equals(handle))manager.selected=s;}
        if(manager.selected==null||(state==null&&getIntent().getStringExtra("project")!=null))newSession();else attach();
    }
    private void action(LinearLayout row,int icon,String name,Runnable run){
        ImageButton b=new ImageButton(this);b.setImageResource(icon);b.setColorFilter(Ui.TEXT);b.setContentDescription(name);
        b.setBackground(Ui.surface(this,Ui.BG,24));b.setOnClickListener(v->run.run());row.addView(b,Ui.dp(this,46),Ui.dp(this,44));
    }
    private void key(LinearLayout row,String key){
        boolean enter=key.equals("ENTER");Button b=Ui.button(this,KeyState.label(key),()->{
            if(enter){terminal.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ENTER));terminal.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_ENTER));terminal.requestFocus();}
            else extra(key);
        });
        b.setTextSize(key.length()<=2?16:12);b.setPadding(0,0,0,0);b.setSingleLine();b.setFocusable(false);b.setContentDescription("terminal "+key);
        if(enter){b.setBackground(Ui.surface(this,p.accent(),16));b.setTextColor(Ui.BG);}
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,Ui.dp(this,38),enter?1.35f:1);lp.setMargins(Ui.dp(this,1),Ui.dp(this,1),Ui.dp(this,1),Ui.dp(this,1));row.addView(b,lp);if(java.util.Arrays.asList("CTRL","ALT","SHIFT","CAPS").contains(key))modifierButtons.put(key,b);
    }
    private void refreshModifiers(){
        ctrlBar.setVisibility(modifiers.ctrl?View.VISIBLE:View.GONE);sessionBar.setVisibility(modifiers.ctrl?View.GONE:View.VISIBLE);
        for(java.util.Map.Entry<String,Button> e:modifierButtons.entrySet()){boolean active=modifiers.active(e.getKey());e.getValue().setTextColor(active?Ui.BG:Ui.TEXT);e.getValue().setBackground(Ui.keyBackground(this,active,p.accent()));}
    }
    private void shortcut(int code){
        long now=SystemClock.uptimeMillis();int meta=KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON;
        terminal.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,code,0,meta));
        terminal.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,code,0,meta));
        modifiers.consume();refreshModifiers();terminal.requestFocus();
    }
    private void extra(String key){if(modifiers.toggle(key)){refreshModifiers();terminal.requestFocus();return;}int code;switch(key){case "ESC":code=KeyEvent.KEYCODE_ESCAPE;break;case "TAB":code=KeyEvent.KEYCODE_TAB;break;case "DEL":code=KeyEvent.KEYCODE_FORWARD_DEL;break;case "HOME":code=KeyEvent.KEYCODE_MOVE_HOME;break;case "END":code=KeyEvent.KEYCODE_MOVE_END;break;case "PGUP":code=KeyEvent.KEYCODE_PAGE_UP;break;case "PGDN":code=KeyEvent.KEYCODE_PAGE_DOWN;break;case "LEFT":code=KeyEvent.KEYCODE_DPAD_LEFT;break;case "RIGHT":code=KeyEvent.KEYCODE_DPAD_RIGHT;break;case "UP":code=KeyEvent.KEYCODE_DPAD_UP;break;case "DOWN":code=KeyEvent.KEYCODE_DPAD_DOWN;break;default:return;}long t=SystemClock.uptimeMillis();int meta=(modifiers.ctrl?KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON:0)|(modifiers.alt?KeyEvent.META_ALT_ON|KeyEvent.META_ALT_LEFT_ON:0)|(modifiers.shift?KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON:0);terminal.onKeyDown(code,new KeyEvent(t,t,KeyEvent.ACTION_DOWN,code,0,meta));terminal.onKeyUp(code,new KeyEvent(t,t,KeyEvent.ACTION_UP,code,0,meta));terminal.requestFocus();}
    private void send(String text){if(manager.selected!=null)manager.selected.write(text);}
    private void keyboard(){terminal.requestFocus();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(terminal,InputMethodManager.SHOW_IMPLICIT);}
    private void newSession(){try{manager.create(this,cwd);attach();}catch(Exception|LinkageError e){new AlertDialog.Builder(this).setMessage("PTY: "+e).setPositiveButton("OK",null).show();}}
    private void attach(){if(manager.selected!=null){terminal.attachSession(manager.selected);attached=manager.selected;terminal.requestFocus();}update();}
    private void update(){TerminalSession s=manager.selected;status.setText(s==null?p.t("Нет сессий · меню ⋯ → новая","No sessions · ⋯ → new"):s.mSessionName+" · "+(s.isRunning()?"PID "+s.getPid():"EXIT "+s.getExitStatus())+(manager.isLinux(s)?" · "+manager.linuxState():"")+" · "+manager.list().size()+"/4");terminal.onScreenUpdated();}
    private void paste(){
        android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        if(!cb.hasPrimaryClip())return;CharSequence value=cb.getPrimaryClip().getItemAt(0).coerceToText(this);if(value==null)return;
        String text=value.toString();if(text.length()>65536){Ui.toast(this,"Paste limit: 64 KiB");return;}
        new AlertDialog.Builder(this).setTitle(p.t("Вставить в терминал?","Paste into terminal?"))
            .setMessage(p.t("Переводы строк могут выполнить команды. Вставляй только доверенный текст.","Newlines can execute commands. Paste only trusted text."))
            .setPositiveButton(p.t("Вставить","Paste"),(d,w)->{if(manager.selected!=null&&manager.selected.getEmulator()!=null)manager.selected.getEmulator().paste(text);}).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void menu(){String[] items={p.t("Новая сессия в этом проекте","New session in this project"),p.t("Переключить сессию","Switch session"),p.t("Закрыть текущую сессию","Close current session"),p.t("Шрифт −","Font −"),p.t("Шрифт +","Font +"),p.t("Включить фоновый режим","Enable background mode"),p.t("Остановить все сессии и фон","Stop all sessions and background")};
        new AlertDialog.Builder(this).setItems(items,(d,i)->{switch(i){
            case 0:newSession();break;
            case 1:List<TerminalSession> all=manager.list();String[] names=new String[all.size()];for(int n=0;n<names.length;n++)names[n]=all.get(n).mSessionName;new AlertDialog.Builder(this).setItems(names,(a,n)->{manager.selected=all.get(n);attach();}).show();break;
            case 2:new AlertDialog.Builder(this).setMessage(manager.isLinux(manager.selected)?p.t("Остановить Linux через PRoot? Сохрани файлы; несохранённые данные могут потеряться. Завершение потомков на Honor ещё не проверено.","Stop Linux through PRoot? Save files; unsaved data may be lost. Descendant cleanup on Honor is not verified."):p.t("Завершить shell? Отделённые потомки могут продолжить работу.","Terminate shell? Detached descendants may survive." )).setPositiveButton("OK",(a,n)->{manager.close(manager.selected);if(manager.selected==null){finish();}else attach();}).setNegativeButton(android.R.string.cancel,null).show();break;
            case 3:font=Math.max(8,font-1);terminal.setTextSize(Ui.dp(this,font));break;
            case 4:font=Math.min(28,font+1);terminal.setTextSize(Ui.dp(this,font));break;
            case 5:if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);Ui.toast(this,p.t("Разреши уведомления и повтори действие","Allow notifications, then enable again"));}else startForegroundService(new Intent(this,TerminalService.class));break;
            case 6:new AlertDialog.Builder(this).setMessage(p.t("Остановить все shell-сессии? Несохранённые данные программ могут потеряться.","Stop all shells? Unsaved program data may be lost.")).setPositiveButton("OK",(a,n)->{manager.closeAll();stopService(new Intent(this,TerminalService.class));finish();}).setNegativeButton(android.R.string.cancel,null).show();break;
        }}).show();
    }
    @Override protected void onStart(){super.onStart();manager.listener=this;update();Prefs latest=Prefs.get(this);if(!latest.json.optString("theme").equals(p.json.optString("theme"))||latest.json.optInt("fontScale")!=p.json.optInt("fontScale")||!latest.json.optString("language").equals(p.json.optString("language")))recreate();}
    @Override protected void onSaveInstanceState(Bundle out){if(manager.selected!=null)out.putString("session",manager.selected.mHandle);super.onSaveInstanceState(out);}
    @Override protected void onStop(){if(manager.listener==this)manager.listener=null;super.onStop();}
    public void changed(TerminalSession s){if(s==null){finish();return;}if(manager.selected!=attached)attach();else if(s==manager.selected)update();}
    static final class Input extends TerminalLog implements TerminalViewClient {
        private final KeyState modifiers;
        private final Runnable refresh,keyboard;
        private final java.util.function.IntConsumer zoom;
        Input(KeyState keys,Runnable refresh,Runnable keyboard,java.util.function.IntConsumer zoom){this.modifiers=keys;this.refresh=refresh;this.keyboard=keyboard;this.zoom=zoom;}
        private void refreshModifiers(){refresh.run();}
        private boolean eventAlt;
        public float onScale(float scale){if(scale<.9f||scale>1.1f){zoom.accept(scale>1?1:-1);return 1;}return scale;}
        public void onSingleTapUp(MotionEvent e){keyboard.run();}
        public boolean shouldBackButtonBeMappedToEscape(){return false;}
        public boolean shouldEnforceCharBasedInput(){return false;}
        public boolean shouldUseCtrlSpaceWorkaround(){return false;}
        public boolean isTerminalViewSelected(){return true;}
        public void copyModeChanged(boolean b){}
        public boolean onKeyDown(int code,KeyEvent e,TerminalSession s){eventAlt=e.isAltPressed();return false;}
        public boolean onKeyUp(int code,KeyEvent e){eventAlt=false;if(modifiers.transientActive()){modifiers.consume();refreshModifiers();}return false;}
        public boolean onLongPress(MotionEvent e){return false;}
        public boolean readControlKey(){return modifiers.ctrl;}
        public boolean readAltKey(){return modifiers.alt;}
        public boolean readShiftKey(){return modifiers.shift;}
        public boolean readFnKey(){return false;}
        public boolean onCodePoint(int code,boolean ctrl,TerminalSession s){boolean alt=modifiers.alt||eventAlt;boolean alter=modifiers.shift||modifiers.caps;int transformed=alter?modifiers.transform(code):code;if(modifiers.transientActive()){modifiers.consume();refreshModifiers();}if(transformed!=code){s.writeCodePoint(alt,ctrl?KeyState.control(transformed):transformed);return true;}return false;}
        public void onEmulatorSet(){}
    }
}
