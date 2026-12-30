package dev.mobileterminal;

import android.util.Log;

/** Never log terminal input, output, titles, clipboard contents or environment. */
class TerminalLog {
    public void logError(String tag,String message){Log.e(tag,message);}
    public void logWarn(String tag,String message){Log.w(tag,message);}
    public void logInfo(String tag,String message){}
    public void logDebug(String tag,String message){}
    public void logVerbose(String tag,String message){}
    public void logStackTraceWithMessage(String tag,String message,Exception e){Log.e(tag,message,e);}
    public void logStackTrace(String tag,Exception e){Log.e(tag,"Terminal error",e);}
}
