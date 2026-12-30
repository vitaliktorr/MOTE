package dev.mobileterminal.tests;

import android.app.*;
import android.os.Bundle;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Post-UI-test verification only; launching instrumentation ends the UI process.
 * Never installed in production APK. Accepts only an exact unique fixture name.
 */
public class LinuxUiFixtureInstrumentation extends Instrumentation {
    private String filename;
    public void onCreate(Bundle args){super.onCreate(args);filename=args==null?null:args.getString("filename");start();}
    public void onStart(){Bundle result=new Bundle();try{
        if(filename==null||!filename.matches("mote-ui-[0-9a-f]{32}\\.txt"))throw new IllegalArgumentException("Invalid UI fixture filename");
        File file=new File(getTargetContext().getFilesDir(),"projects/"+filename);
        if(Files.isSymbolicLink(file.toPath()))throw new IllegalStateException("Fixture must not be a symlink");
        if(file.length()>64||!new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8).equals("UI_DEBIAN\n"))throw new AssertionError("Linux UI fixture content");
        // Remove only this exact test-created file after validating its content.
        Files.delete(file.toPath());
        result.putString("stream","PASS: real TerminalView input reached Debian project bind and survived stop; exact fixture removed\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable e){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}}
}
