package dev.mobileterminal;

import android.app.Dialog;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

/** Home overlay on the real OpenCode PTY. Widget data never becomes terminal input. */
final class CodePanel extends Dialog implements TerminalSessions.Listener {
    private final TerminalSessions manager=TerminalSessions.INSTANCE;
    private final TerminalView terminal;
    private final TerminalSession session;
    private final KeyState keys=new KeyState();
    private int font=11;
    CodePanel(HomeActivity c,TerminalSession session){
        super(c);this.session=session;requestWindowFeature(Window.FEATURE_NO_TITLE);
        Prefs p=Prefs.get(c);LinearLayout root=Ui.column(c);root.setPadding(8,8,8,8);Ui.insets(root);
        LinearLayout header=new LinearLayout(c);header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.text(c,"  "+session.mSessionName,16,p.accent()),new LinearLayout.LayoutParams(0,-2,1));
        header.addView(Ui.button(c,p.t("Свернуть","Minimize"),this::dismiss),-2,Ui.dp(c,42));root.addView(header);
        terminal=new TerminalView(c,null);terminal.setTextSize(Ui.dp(c,font));terminal.setTypeface(Ui.mono(c));
        terminal.setFocusable(true);terminal.setFocusableInTouchMode(true);terminal.setIsTerminalViewKeyLoggingEnabled(false);
        LinearLayout row=new LinearLayout(c);Button ctrl=Ui.button(c,"Ctrl",()->{});
        Runnable refresh=()->ctrl.setTextColor(keys.ctrl?p.accent():Ui.TEXT);
        ctrl.setOnClickListener(v->{keys.toggle("CTRL");refresh.run();terminal.requestFocus();});
        terminal.setTerminalViewClient(new TerminalActivity.Input(keys,refresh,()->{
            terminal.requestFocus();c.getSystemService(InputMethodManager.class).showSoftInput(terminal,0);
        },step->{font=Math.max(8,Math.min(24,font+step));terminal.setTextSize(Ui.dp(c,font));}));
        root.addView(terminal,new LinearLayout.LayoutParams(-1,0,1));
        int[] codes={KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_TAB,0,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_ENTER};
        String[] labels={"Esc","Tab","Ctrl","←","↑","↓","→","↵"};
        for(int i=0;i<codes.length;i++){
            int code=codes[i];Button b=code==0?ctrl:Ui.button(c,labels[i],()->{
                terminal.onKeyDown(code,new KeyEvent(KeyEvent.ACTION_DOWN,code));terminal.onKeyUp(code,new KeyEvent(KeyEvent.ACTION_UP,code));terminal.requestFocus();
            });
            b.setFocusable(false);b.setPadding(0,0,0,0);b.setTextSize(13);row.addView(b,new LinearLayout.LayoutParams(0,Ui.dp(c,40),1));
        }
        root.addView(row);setContentView(root);terminal.attachSession(session);terminal.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setLayout(-1,(int)(c.getWindow().getDecorView().getHeight()*.85f));
    }
    @Override protected void onStart(){super.onStart();manager.listener=this;}
    @Override protected void onStop(){if(manager.listener==this)manager.listener=null;super.onStop();}
    @Override public void changed(TerminalSession s){if(!session.isRunning())dismiss();else if(s==session)terminal.onScreenUpdated();}
}
