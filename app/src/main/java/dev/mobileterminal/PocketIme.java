package dev.mobileterminal;

import android.inputmethodservice.InputMethodService;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;

/** Offline IME. Modifiers use Android KeyEvents, never a private escape protocol. */
public class PocketIme extends InputMethodService {
    private boolean russian,symbols;
    private final KeyState modifiers=new KeyState();
    private LinearLayout root;private Prefs prefs;
    private final Handler repeatHandler=new Handler(Looper.getMainLooper());
    private Runnable repeat;
    @Override public View onCreateInputView(){prefs=Prefs.get(this);russian=getSharedPreferences("ime",0).getBoolean("ru",prefs.ru());return build();}
    @Override public void onStartInput(EditorInfo info,boolean restarting){super.onStartInput(info,restarting);modifiers.consume();symbols=(info.inputType&15)==android.text.InputType.TYPE_CLASS_NUMBER||(info.inputType&15)==android.text.InputType.TYPE_CLASS_PHONE;}
    @Override public void onStartInputView(EditorInfo info,boolean restarting){super.onStartInputView(info,restarting);prefs=Prefs.get(this);setInputView(build());}
    @Override public void onFinishInputView(boolean finishing){stopRepeat();modifiers.consume();super.onFinishInputView(finishing);}
    @Override public void onDestroy(){stopRepeat();super.onDestroy();}
    @Override public boolean onEvaluateFullscreenMode(){return false;}
    private View build(){
        Ui.configure(this);
        if(!Activation.ready(this))return Ui.button(this,prefs.t("Открой MOTE · Сменить клавиатуру","Open MOTE · Switch keyboard"),()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(Ui.BG);root.setPadding(Ui.dp(this,2),Ui.dp(this,3),Ui.dp(this,2),Ui.dp(this,3));
        if(modifiers.ctrl){
            EditorInfo field=getCurrentInputEditorInfo();
            boolean raw=field==null||(field.inputType&android.text.InputType.TYPE_MASK_CLASS)==android.text.InputType.TYPE_NULL;
            root.addView(Ui.ctrlShortcuts(this,prefs,raw,this::send));
        }
        List<String> keys=extraKeys(prefs);int rows=(keys.size()+7)/8,perRow=(keys.size()+rows-1)/rows;LinearLayout extras=null;
        for(int i=0;i<keys.size();i++){
            if(i%perRow==0)extras=row();String key=keys.get(i);boolean enter=key.equals("ENTER");
            Button button=add(extras,KeyState.label(key),key,enter?1.2f:1,28,()->{if(enter)send(KeyEvent.KEYCODE_ENTER);else extra(key);});
            if(enter){button.setBackground(Ui.surface(this,Ui.tint(Ui.PANEL,prefs.accent(),.22f),9));button.setTextColor(prefs.accent());button.setTypeface(Ui.medium(this));}
        }
        String[] lines=symbols?new String[]{"1234567890","!@#$%^&*()","[]{}<>/=+","\\|~`_:;\"'"}:russian?new String[]{"1234567890","йцукенгшщзхъ","фывапролджэ","ячсмитьбюё"}:new String[]{"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"};
        int height=Math.min(prefs.json.optInt("keyboardHeight",36),Math.max(24,(getResources().getConfiguration().screenHeightDp/2-rows*30-10)/5));
        for(int n=0;n<lines.length;n++){LinearLayout line=row();if(n==lines.length-1)add(line,"⇧","SHIFT",1.25f,height,()->{modifiers.toggle("SHIFT");redraw();});
            for(char ch:lines[n].toCharArray()){final String raw=String.valueOf(ch);add(line,modifiers.text(raw),1,height,()->type(raw));}
            if(n==lines.length-1){Button back=add(line,"⌫",1.25f,height,()->send(KeyEvent.KEYCODE_DEL));back.setContentDescription("Backspace");back.setOnTouchListener((v,event)->{if(event.getAction()==MotionEvent.ACTION_DOWN){send(KeyEvent.KEYCODE_DEL);repeat=new Runnable(){public void run(){send(KeyEvent.KEYCODE_DEL);repeatHandler.postDelayed(this,65);}};repeatHandler.postDelayed(repeat,400);v.setPressed(true);return true;}if(event.getAction()==MotionEvent.ACTION_UP||event.getAction()==MotionEvent.ACTION_CANCEL){stopRepeat();v.setPressed(false);return true;}return true;});}
        }
        LinearLayout bottom=row();add(bottom,symbols?"ABC":"?123",1.1f,height,()->{symbols=!symbols;redraw();});
        Button lang=add(bottom,russian?"RU":"EN",1.2f,height,()->{russian=!russian;getSharedPreferences("ime",0).edit().putBoolean("ru",russian).apply();redraw();});lang.setContentDescription("RU/EN · hold to change keyboard");lang.setOnLongClickListener(v->{((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();return true;});
        add(bottom,",",.65f,height,()->type(","));add(bottom,"space",2.6f,height,()->type(" "));add(bottom,".",.65f,height,()->type("."));Button enter=add(bottom,"Enter",1.7f,height,()->{
            InputConnection ic=getCurrentInputConnection();if(ic==null)return;EditorInfo info=getCurrentInputEditorInfo();int action=info.imeOptions&EditorInfo.IME_MASK_ACTION;
            if(modifiers.transientActive()||(info.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)!=0||action==EditorInfo.IME_ACTION_NONE||action==EditorInfo.IME_ACTION_UNSPECIFIED||!ic.performEditorAction(action))send(KeyEvent.KEYCODE_ENTER);
        });enter.setTextSize(15);enter.setBackground(Ui.surface(this,prefs.accent(),16));enter.setTextColor(Ui.BG);return root;
    }
    static List<String> extraKeys(Prefs prefs){
        org.json.JSONArray configured=prefs.json.optJSONArray("extraKeys");List<String> keys=new ArrayList<>();
        for(int i=0;i<configured.length();i++)keys.add(configured.optString(i));
        // Add Enter to the previous default layout without overwriting custom rows or config.json.
        if(keys.equals(Arrays.asList("ESC","TAB","CTRL","ALT","SHIFT","CAPS","DEL","HOME","END","PGUP","PGDN","LEFT","DOWN","UP","RIGHT")))keys.add(7,"ENTER");
        return keys;
    }
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(0);root.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    private Button add(LinearLayout row,String label,float weight,int height,Runnable action){return add(row,label,"",weight,height,action);}
    private Button add(LinearLayout row,String label,String key,float weight,int height,Runnable action){
        Button b=new Button(this);b.setText(label);b.setTypeface(Ui.regular(this));b.setAllCaps(false);
        b.setSingleLine();b.setTextSize(height<=28||label.length()>3?12:18);boolean active=modifiers.active(key);
        b.setTextColor(active?Ui.BG:Ui.TEXT);b.setContentDescription(key.isEmpty()?label:key);b.setPadding(0,0,0,0);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setStateListAnimator(null);
        b.setBackground(height==28&&!active?Ui.surface(this,Ui.PANEL,9):Ui.keyBackground(this,active,prefs.accent()));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,Ui.dp(this,height),weight);
        lp.setMargins(Ui.dp(this,1.5f),Ui.dp(this,1),Ui.dp(this,1.5f),Ui.dp(this,1));row.addView(b,lp);b.setOnClickListener(v->action.run());return b;
    }
    private void redraw(){setInputView(build());}
    private void stopRepeat(){if(repeat!=null)repeatHandler.removeCallbacks(repeat);repeat=null;}
    private void extra(String key){if(modifiers.toggle(key)){redraw();return;}switch(key){case "ESC":send(KeyEvent.KEYCODE_ESCAPE);return;case "TAB":send(KeyEvent.KEYCODE_TAB);return;case "LEFT":send(KeyEvent.KEYCODE_DPAD_LEFT);return;case "RIGHT":send(KeyEvent.KEYCODE_DPAD_RIGHT);return;case "UP":send(KeyEvent.KEYCODE_DPAD_UP);return;case "DOWN":send(KeyEvent.KEYCODE_DPAD_DOWN);return;case "HOME":send(KeyEvent.KEYCODE_MOVE_HOME);return;case "END":send(KeyEvent.KEYCODE_MOVE_END);return;case "PGUP":send(KeyEvent.KEYCODE_PAGE_UP);return;case "PGDN":send(KeyEvent.KEYCODE_PAGE_DOWN);return;case "DEL":send(KeyEvent.KEYCODE_FORWARD_DEL);return;default:type(key);}}
    private int meta(){return(modifiers.ctrl?KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON:0)|(modifiers.alt?KeyEvent.META_ALT_ON|KeyEvent.META_ALT_LEFT_ON:0)|(modifiers.shift?KeyEvent.META_SHIFT_ON|KeyEvent.META_SHIFT_LEFT_ON:0);}
    private void send(int code){InputConnection ic=getCurrentInputConnection();if(ic==null)return;long t=SystemClock.uptimeMillis();int meta=meta();ic.sendKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,code,0,meta));ic.sendKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_UP,code,0,meta));boolean modified=modifiers.transientActive();modifiers.consume();if(modified)redraw();}
    private void type(String raw){InputConnection ic=getCurrentInputConnection();if(ic==null)return;boolean modified=modifiers.transientActive();String text=modifiers.text(raw);if(modifiers.ctrl||modifiers.alt){KeyEvent[] events=KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(KeyState.shortcut(text).toCharArray());if(events!=null){int modifier=meta();for(KeyEvent e:events)ic.sendKeyEvent(new KeyEvent(e.getDownTime(),e.getEventTime(),e.getAction(),e.getKeyCode(),e.getRepeatCount(),e.getMetaState()|modifier));}else Ui.toast(this,prefs.t("Для сочетания выбери EN","Use EN for this shortcut"));}else ic.commitText(text,1);modifiers.consume();if(modified)redraw();}
}
