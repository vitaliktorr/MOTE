package dev.mobileterminal;

import android.content.res.AssetManager;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;

/** Only the personal build supplies this asset. Never log config or include it in projects. */
public final class OpenCodeProfile {
    private static final String ASSET="mote-opencode.json";
    private OpenCodeProfile(){}
    public static boolean available(AssetManager assets)throws IOException{
        return Arrays.asList(assets.list("")).contains(ASSET);
    }
    public static void prepare(AssetManager assets,File files,RootfsCatalog.Image image)throws IOException{
        if(!available(assets)||!OpenCodeStore.executable(files,image))return;
        Path etc=RootfsStore.directory(files,image).toPath().resolve("etc");
        if(!Files.isDirectory(etc,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid Debian /etc");
        Path dir=etc.resolve("opencode");
        if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(dir);
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid /etc/opencode directory");
        Path dest=dir.resolve("opencode.json");
        byte[] data=Prefs.read(assets.open(ASSET),32768).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if(Files.exists(dir.resolve("opencode.jsonc"),LinkOption.NOFOLLOW_LINKS))throw new IOException("Existing OpenCode JSONC");
        if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS)){
            if(!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS)||Files.size(dest)!=data.length||!Arrays.equals(Files.readAllBytes(dest),data))
                throw new IOException("Existing OpenCode configuration");
            return;
        }
        Path stage=Files.createTempFile(dir,".mote-",".part",PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try{
            Files.write(stage,data,StandardOpenOption.WRITE,StandardOpenOption.TRUNCATE_EXISTING);
            Files.move(stage,dest);
        }finally{Files.deleteIfExists(stage);}
    }
}
