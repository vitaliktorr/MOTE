package dev.mobileterminal;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

/** Low-level, inert launch description. Caller owns consent, PTY and process lifecycle.
 * PRoot is NOT a sandbox. No processes, downloads or services start here.
 */
public final class ProotRuntime {
    private ProotRuntime(){}
    public static boolean available(Context context){
        File dir=new File(context.getApplicationInfo().nativeLibraryDir);
        File binary=new File(dir,"libproot.so"),loader=new File(dir,"libproot-loader.so");
        return binary.isFile()&&binary.canExecute()&&loader.isFile()&&loader.canExecute();
    }
    public static final class Launch {
        public final String executable, cwd;
        private final String[] argv, env;
        private Launch(String executable,String cwd,String[] argv,String[] env){this.executable=executable;this.cwd=cwd;this.argv=argv;this.env=env;}
        public String[] arguments(){return argv.clone();}
        public String[] environment(){return env.clone();}
    }
    private static File directory(File input)throws IOException{
        if(Files.isSymbolicLink(input.toPath())||!input.isDirectory())throw new IOException("Expected real runtime directory: "+input);
        File result=input.getCanonicalFile();
        if(result.getPath().indexOf(':')>=0||result.getPath().indexOf('\n')>=0)throw new IOException("Invalid bind path");
        return result;
    }
    /** Use only for a verified prepared rootfs, or an isolated test fixture.
     * Commands are argv, never a concatenated host shell command.
     * This initial build executes native 64-bit guests only, not 32-bit/QEMU.
     */
    public static Launch command(Context context,File root,File projects,File temporary,String... command)throws IOException{
        return withHome(context,root,projects,temporary,null,command);
    }
    static Launch withHome(Context context,File root,File projects,File temporary,File exchange,String... command)throws IOException{
        root=directory(root);projects=directory(projects);temporary=directory(temporary);
        if(root.equals(projects)||projects.toPath().startsWith(root.toPath())||root.toPath().startsWith(projects.toPath())
            ||temporary.toPath().startsWith(root.toPath())||root.toPath().startsWith(temporary.toPath())
            ||projects.toPath().startsWith(temporary.toPath())||temporary.toPath().startsWith(projects.toPath()))throw new IOException("Rootfs, projects and temporary storage must be separate");
        if(command.length==0||command[0]==null||!command[0].startsWith("/"))throw new IOException("Guest executable must be absolute");
        for(String value:command)if(value==null||value.indexOf('\0')>=0)throw new IOException("Invalid guest argument");
        File nativeDir=new File(context.getApplicationInfo().nativeLibraryDir);
        File binary=new File(nativeDir,"libproot.so"),loader=new File(nativeDir,"libproot-loader.so");
        if(!binary.isFile()||!binary.canExecute()||!loader.isFile()||!loader.canExecute())throw new IOException("Packaged PRoot/loader unavailable for this ABI");
        // Android SELinux can deny link(2) even for this UID's private files.
        // dpkg needs link/rename semantics; use upstream's explicit emulation.
        ArrayList<String> args=new ArrayList<>(Arrays.asList(binary.getPath(),"--kill-on-exit","--link2symlink","-0","-r",root.getPath(),
            "-b","/dev","-b","/proc","-b",projects.getPath()+":/projects","-w","/projects"));
        if(exchange!=null)args.addAll(Arrays.asList("-b",directory(exchange).getPath()+":/mote"));
        // Host TMPDIR is needed by PRoot/android-shmem. Do not pass it (or the
        // loader configuration) into guest programs. env belongs to the rootfs.
        args.addAll(Arrays.asList("/usr/bin/env","-i","HOME=/root","TMPDIR=/tmp",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"+(exchange==null?"":":/mote/bin"),
            "TERM=xterm-256color","LANG=C.UTF-8","SHELL=/bin/sh","USER=root","LOGNAME=root"));
        args.addAll(Arrays.asList(command));
        return new Launch(binary.getPath(),root.getPath(),args.toArray(new String[0]),new String[]{
            "PROOT_LOADER="+loader.getPath(),"PROOT_TMP_DIR="+temporary.getPath(),"TMPDIR="+temporary.getPath(),
            "PATH=/system/bin","TERM=xterm-256color","LANG=C.UTF-8"});
    }
}
