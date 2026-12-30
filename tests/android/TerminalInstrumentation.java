package dev.mobileterminal.tests;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import com.termux.terminal.*;
import com.termux.view.TerminalView;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Separate test APK, runs real JNI/PTY in the target UID. No mocked shell. */
public class TerminalInstrumentation extends Instrumentation implements TerminalSessionClient {
    private TerminalSession shell;
    private volatile String wanted;
    private volatile CountDownLatch latch;
    private volatile String transcript="";
    private int checks;
    private int sequence;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        runOnMainSync(()->{shell=new TerminalSession("/system/bin/sh",getTargetContext().getFilesDir().getAbsolutePath(),
            new String[]{"sh","-i"},new String[]{"PATH=/system/bin","TERM=xterm-256color","PS1=INITIAL_PROMPT>","HOME="+getTargetContext().getFilesDir()},1000,this);shell.updateSize(80,24);});
        raw("PS1='INITIAL_'PROMPT\r","INITIAL_PROMPT");
        command("printf 'PTY_%s\\n' READY; test -t 0 && printf 'TTY_%s\\n' OK\r","PTY_READY");
        await("TTY_OK");
        command("stty size; printf 'SIZE_%s\\n' DONE\r","SIZE_DONE");check(transcript.contains("24 80"),"Initial PTY dimensions");
        command("export MT_PERSIST=kept; cd /system; printf 'SET_%s\\n' DONE\r","SET_DONE");
        command("printf 'ENV_%s_%s\\n' $MT_PERSIST $PWD\r","ENV_kept_/system");
        runOnMainSync(()->shell.updateSize(100,30));
        command("stty size; printf 'RESIZE_%s\\n' DONE\r","RESIZE_DONE");check(transcript.contains("30 100"),"Resized PTY dimensions");
        command("printf 'RU_%s\\n' 'Привет'\r","RU_Привет");
        // Line discipline can echo input before cat has taken the foreground.
        // Only cat -e appends '$'; wait for proof of its read before sending SIGINT.
        raw("PS1='SIGNAL_'PROMPT; printf 'CAT_%s\\n' START; cat -e\r","CAT_START");
        raw("CAT_READY\r","CAT_READY$");
        raw("\003","SIGNAL_PROMPT");
        command("stty echo; printf 'ALIVE_%s\\n' YES\r","ALIVE_YES");
        latch=new CountDownLatch(1);runOnMainSync(()->shell.write("exit\r"));check(latch.await(10,TimeUnit.SECONDS),"Exit callback");
        check(!shell.isRunning()&&shell.getExitStatus()==0,"Clean shell exit");
        Intent intent=new Intent().setClassName(getTargetContext(),"dev.mobileterminal.TerminalActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity=startActivitySync(intent);check(activity!=null,"Terminal Activity launch");
        waitForIdleSync();
        runOnMainSync(()->check(activity.getCurrentFocus() instanceof TerminalView,"Terminal receives keyboard focus"));
        Class<?> type=getTargetContext().getClassLoader().loadClass("dev.mobileterminal.TerminalSessions");
        Field instance=type.getDeclaredField("INSTANCE");instance.setAccessible(true);Object manager=instance.get(null);
        Field selected=type.getDeclaredField("selected");selected.setAccessible(true);shell=(TerminalSession)selected.get(manager);
        runOnMainSync(()->shell.updateTerminalSessionClient(this));
        command("printf 'UI_SHELL_%s\\n' OK\r","UI_SHELL_OK");
        runOnMainSync(()->{TerminalView view=(TerminalView)activity.getCurrentFocus();view.onCreateInputConnection(new android.view.inputmethod.EditorInfo()).commitText("printf 'IME_%s\\n' OK",1);view.onKeyDown(android.view.KeyEvent.KEYCODE_ENTER,new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_ENTER));});
        await("IME_OK");
        int pid=shell.getPid();
        ActivityMonitor monitor=addMonitor("dev.mobileterminal.TerminalActivity",null,false);
        runOnMainSync(()->activity.recreate());
        Activity recreated=monitor.waitForActivityWithTimeout(10000);removeMonitor(monitor);
        check(recreated!=null,"Terminal Activity recreation");waitForIdleSync();
        check(((TerminalSession)selected.get(manager)).getPid()==pid,"Same shell survives Activity recreation");
        command("printf 'RECREATED_%s\\n' OK\r","RECREATED_OK");
        final TerminalView view=(TerminalView)recreated.getCurrentFocus();
        input(view,"printf 'ENTER_%s\\n' OK");click(recreated,"terminal ENTER");await("ENTER_OK");
        raw("PS1='KEYS_'PROMPT; printf 'CAT_%s\\n' MODIFIERS; cat -e\r","CAT_MODIFIERS");
        input(view,"SHIFT_");click(recreated,"terminal SHIFT");input(view,"ab\n");await("SHIFT_Ab$");
        click(recreated,"terminal CAPS");input(view,"caps_stay\n");await("CAPS_STAY");
        input(view,"CAPS_");click(recreated,"terminal SHIFT");input(view,"ab\n");await("CAPS_aB");
        click(recreated,"terminal CAPS");click(recreated,"terminal CTRL");input(view,"c");await("KEYS_PROMPT");
        // Keep stty and cat in the same foreground job. Interactive mksh can otherwise
        // restore echo between commands and interleave a second copy of the input.
        raw("PS1='RAW_'PROMPT; sh -c 'stty -echo -icanon min 1 time 0; printf \"RAW_%s\\n\" KEYS; exec cat -v'\r","RAW_KEYS");
        input(view,"QUICK_");click(recreated,"terminal CTRL");waitForIdleSync();
        runOnMainSync(()->{for(String key:new String[]{"Ctrl+A","Ctrl+C","Ctrl+V","Ctrl+Z"})check(find(recreated.getWindow().getDecorView(),key).isShown(),key+" visible");});
        click(recreated,"Ctrl+A");await("QUICK_^A");waitForIdleSync();
        runOnMainSync(()->check(!find(recreated.getWindow().getDecorView(),"Ctrl+A").isShown(),"Quick row dismissed"));
        input(view,"ALT_");click(recreated,"terminal ALT");input(view,"x\n");await("ALT_^[x");
        input(view,"ARROW_");click(recreated,"terminal LEFT");await("ARROW_^[[D");
        input(view,"DELETE_");click(recreated,"terminal DEL");await("DELETE_^[[3~");
        input(view,"STAB_");click(recreated,"terminal SHIFT");click(recreated,"terminal TAB");await("STAB_^[[Z");
        input(view,"CLEFT_");click(recreated,"terminal CTRL");click(recreated,"terminal LEFT");await("CLEFT_^[[1;5D");
        click(recreated,"terminal CTRL");click(recreated,"Ctrl+C");await("RAW_PROMPT");
        command("stty sane; printf 'KEYBOARD_%s\\n' DONE\r","KEYBOARD_DONE");
        check(dev.mobileterminal.Prefs.parse(dev.mobileterminal.Prefs.DEFAULT).json.getJSONArray("extraKeys").length()==15,"All requested PC keys in defaults");
        check(dev.mobileterminal.Prefs.parse("{\"version\":1,\"language\":\"auto\",\"columns\":4,\"accent\":\"#B7F397\",\"keyboardHeight\":46,\"extraKeys\":[\"ESC\",\"TAB\",\"CTRL\",\"ALT\",\"LEFT\",\"DOWN\",\"UP\",\"RIGHT\"]}").json.getInt("version")==3,"Legacy config migration");
        dev.mobileterminal.Prefs defaults=dev.mobileterminal.Prefs.parse(dev.mobileterminal.Prefs.DEFAULT);
        check(defaults.json.getString("accent").equals("#FF8500"),"Saturated orange default");
        for(String theme:new String[]{"orange","green","cyan","violet","paper"}){org.json.JSONObject j=new org.json.JSONObject(dev.mobileterminal.Prefs.DEFAULT);j.put("theme",theme);check(dev.mobileterminal.Prefs.parse(j.toString()).json.getString("theme").equals(theme),"Theme accepted: "+theme);}
        for(String wallpaper:new String[]{"system","none","grid","glow","image"}){org.json.JSONObject j=new org.json.JSONObject(dev.mobileterminal.Prefs.DEFAULT);j.put("wallpaper",wallpaper);check(dev.mobileterminal.Prefs.parse(j.toString()).json.getString("wallpaper").equals(wallpaper),"Wallpaper accepted: "+wallpaper);}
        for(int scale:new int[]{85,100,115,130}){org.json.JSONObject j=new org.json.JSONObject(dev.mobileterminal.Prefs.DEFAULT);j.put("fontScale",scale);check(dev.mobileterminal.Prefs.parse(j.toString()).json.getInt("fontScale")==scale,"Font scale accepted: "+scale);}
        for(String key:new String[]{"theme","wallpaper","fontScale"}){org.json.JSONObject j=new org.json.JSONObject(dev.mobileterminal.Prefs.DEFAULT);j.put(key,key.equals("fontScale")?999:"invalid");boolean rejected=false;try{dev.mobileterminal.Prefs.parse(j.toString());}catch(Exception expected){rejected=true;}check(rejected,"Reject invalid "+key);}
        wallpaperChecks();
        try(java.io.InputStream in=getTargetContext().getAssets().open("licenses/COPYING.GPL-3.0")){check(dev.mobileterminal.Prefs.read(in,65536).contains("GNU GENERAL PUBLIC LICENSE"),"GPL license asset readable on Android");}
        try(java.io.InputStream in=getTargetContext().getAssets().open("licenses/LICENSE.Apache-2.0")){check(dev.mobileterminal.Prefs.read(in,65536).contains("Apache License"),"Apache license asset readable on Android");}
        result.putString("stream","PASS: "+checks+" real Android PTY/UI checks\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable e){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e)+"\nTranscript:\n"+transcript);finish(Activity.RESULT_CANCELED,result);}
    finally {if(shell!=null)runOnMainSync(()->shell.finishIfRunning());}}
    private void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    private void wallpaperChecks()throws Exception{
        final java.io.File dir=new java.io.File(getTargetContext().getCacheDir(),"wallpaper-test");dir.mkdirs();
        android.content.Context context=new android.content.ContextWrapper(getTargetContext()){@Override public java.io.File getFilesDir(){return dir;}};
        java.io.File source=new java.io.File(dir,"input.png");android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(4096,256,android.graphics.Bitmap.Config.ARGB_8888);bitmap.eraseColor(android.graphics.Color.BLUE);
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(source)){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{bitmap.recycle();}
        Class<?> type=getTargetContext().getClassLoader().loadClass("dev.mobileterminal.HomeWallpaper");java.lang.reflect.Method importer=type.getDeclaredMethod("importImage",android.content.Context.class,android.net.Uri.class);importer.setAccessible(true);
        importer.invoke(null,context,android.net.Uri.fromFile(source));java.io.File saved=new java.io.File(dir,"wallpaper.jpg");android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;android.graphics.BitmapFactory.decodeFile(saved.getPath(),options);check(options.outWidth<=2048&&options.outHeight>0,"Wallpaper import bounded and readable");
        java.lang.reflect.Constructor<?> constructor=type.getDeclaredConstructor(android.content.Context.class,dev.mobileterminal.Prefs.class);constructor.setAccessible(true);
        for(String mode:new String[]{"none","grid","glow","image"}){org.json.JSONObject j=new org.json.JSONObject(dev.mobileterminal.Prefs.DEFAULT);j.put("wallpaper",mode);android.graphics.drawable.Drawable drawable=(android.graphics.drawable.Drawable)constructor.newInstance(context,dev.mobileterminal.Prefs.parse(j.toString()));android.graphics.Bitmap target=android.graphics.Bitmap.createBitmap(320,640,android.graphics.Bitmap.Config.ARGB_8888);drawable.setBounds(0,0,320,640);drawable.draw(new android.graphics.Canvas(target));check(target.getPixel(100,100)!=0,"Wallpaper draws: "+mode);target.recycle();}
        check(source.delete()&&saved.delete(),"Wallpaper test fixtures removed");dir.delete();
    }
    private void input(TerminalView view,String text){runOnMainSync(()->view.onCreateInputConnection(new android.view.inputmethod.EditorInfo()).commitText(text,1));}
    private void click(Activity activity,String description){runOnMainSync(()->{android.view.View found=find(activity.getWindow().getDecorView(),description);check(found!=null,"Key exists: "+description);found.performClick();});}
    private android.view.View find(android.view.View view,String description){if(description.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){android.view.View result=find(group.getChildAt(i),description);if(result!=null)return result;}}return null;}
    private void command(String command,String expected)throws Exception {
        String prompt="MT_DONE_"+(++sequence)+">";
        raw("PS1='MT_DONE_'"+sequence+"'>'; "+command,expected);
        await(prompt);
    }
    private void raw(String command,String expected)throws Exception {
        wanted=expected;latch=new CountDownLatch(1);runOnMainSync(()->{shell.write(command);inspect();});
        check(latch.await(10,TimeUnit.SECONDS),"Waiting for "+expected);wanted=null;
    }
    private void await(String expected)throws Exception{wanted=expected;latch=new CountDownLatch(1);runOnMainSync(()->inspect());check(latch.await(10,TimeUnit.SECONDS),"Waiting for "+expected);wanted=null;}
    private void inspect(){if(shell.getEmulator()!=null)transcript=shell.getEmulator().getScreen().getTranscriptText();if(wanted!=null&&transcript.contains(wanted)&&latch!=null)latch.countDown();}
    public void onTextChanged(TerminalSession s){inspect();}
    public void onTitleChanged(TerminalSession s){}
    public void onSessionFinished(TerminalSession s){if(latch!=null)latch.countDown();}
    public void onCopyTextToClipboard(TerminalSession s,String text){}
    public void onPasteTextFromClipboard(TerminalSession s){}
    public void onBell(TerminalSession s){}
    public void onColorsChanged(TerminalSession s){}
    public void onTerminalCursorStateChange(boolean state){}
    public Integer getTerminalCursorStyle(){return null;}
    public void logError(String t,String m){android.util.Log.e(t,m);}
    public void logWarn(String t,String m){}
    public void logInfo(String t,String m){}
    public void logDebug(String t,String m){}
    public void logVerbose(String t,String m){}
    public void logStackTraceWithMessage(String t,String m,Exception e){android.util.Log.e(t,m,e);}
    public void logStackTrace(String t,Exception e){android.util.Log.e(t,"PTY",e);}
}
