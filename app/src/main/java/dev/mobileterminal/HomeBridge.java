package dev.mobileterminal;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Private Debian exchange directory. No listener, shell evaluation or automatic apply. */
final class HomeBridge {
    static Path dir(Context c)throws IOException{return child(c.getFilesDir().toPath(),"home-control");}
    private static Path child(Path parent,String name)throws IOException{
        Path path=parent.resolve(name);
        if(!Files.exists(path,NOFOLLOW_LINKS))Files.createDirectory(path);
        if(!Files.isDirectory(path,NOFOLLOW_LINKS))throw new IOException("MOTE: invalid directory");
        return path;
    }
    static void write(Path file,String text,boolean executable)throws IOException{
        Path stage=Files.createTempFile(file.getParent(),".home-",".tmp");
        try{
            Files.write(stage,text.getBytes(StandardCharsets.UTF_8),StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE);
            if(executable&&!stage.toFile().setExecutable(true,true))throw new IOException("mote: chmod");
            Files.move(stage,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(stage);}
    }
    static File prepare(Context c,File root)throws IOException{
        Path exchange=dir(c);child(root.toPath(),"mote");
        write(child(exchange,"bin").resolve("mote"),Prefs.read(c.getAssets().open("home/mote"),8192).replace("\r\n","\n"),true);
        Path dest=root.toPath();
        for(String name:new String[]{"root",".config","opencode","skills","mote-home"})dest=child(dest,name);
        dest=dest.resolve("SKILL.md");
        if(!Files.exists(dest,NOFOLLOW_LINKS))Files.write(dest,Prefs.read(c.getAssets().open("home/SKILL.md"),8192).getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW);
        return exchange.toFile();
    }
    static String pending(Context c)throws IOException{
        Path path=dir(c).resolve("pending");
        if(!Files.exists(path,NOFOLLOW_LINKS))return null;
        if(!Files.isRegularFile(path,NOFOLLOW_LINKS))throw new IOException("Invalid request");
        return Prefs.read(Files.newInputStream(path,NOFOLLOW_LINKS),16384);
    }
    static void clear(Context c)throws IOException{
        for(String file:new String[]{"home.txt","apps.txt","draft","pending"})Files.deleteIfExists(dir(c).resolve(file));
    }
}
