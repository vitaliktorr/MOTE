package dev.mobileterminal;

import java.io.*;
import java.net.URL;
import java.nio.file.*;
import java.security.*;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.HttpsURLConnection;

/** Single pinned npm payload. No general archive extraction, npm scripts or execution. */
public final class OpenCodeStore {
    public static final String VERSION="2.7.0";
    private OpenCodeStore(){}
    private static final class Artifact {
        final String url,archiveHash,elfHash;
        final int compressed,bytes;
        Artifact(String arch,int compressed,int bytes,String archiveHash,String elfHash){
            String name="cli-linux-"+arch;
            url="https://registry.npmjs.org/@opencode/"+name+"/-/"+name+"-"+VERSION+".tgz";
            this.compressed=compressed;this.bytes=bytes;this.archiveHash=archiveHash;this.elfHash=elfHash;
        }
    }
    private static Artifact artifact(RootfsCatalog.Image image)throws IOException{
        if(image.architecture.equals("amd64"))return new Artifact("x64-baseline",130516321,274725040,
            "6080989be4cbe547fca60815ac96fb33f0e9d27b4a84df320b659f63433982f0",
            "bf3ddd8cf109662af4653847461b6e557dc3cf5b1595af72bfea8dbc837f9f6a");
        if(image.architecture.equals("arm64"))return new Artifact("arm64",128285326,268225528,
            "c6ce12e19eb0f8fd62f2f6e9c711c468ffded55ab4c1e76dc1b44c034f8446e6",
            "e29b27b0ac43d013952c163ad1162c5fed9cf1f5155ecb4dfa66bc3d4321458e");
        throw new IOException("Unsupported OpenCode architecture");
    }
    private static Path target(File files,RootfsCatalog.Image image)throws IOException{
        if(!RootfsStore.prepared(files,image))throw new IOException("Prepare Debian first");
        Path dir=RootfsStore.directory(files,image).toPath();
        for(String part:new String[]{"usr","local","bin"}){
            dir=dir.resolve(part);
            if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("Expected real Debian usr/local/bin");
        }
        return dir.resolve("opencode");
    }
    /** A path is not proof of version or integrity after a guest can edit it. */
    public static boolean occupied(File files,RootfsCatalog.Image image)throws IOException{
        return Files.exists(target(files,image),LinkOption.NOFOLLOW_LINKS);
    }
    public static boolean executable(File files,RootfsCatalog.Image image)throws IOException{
        Path path=target(files,image);
        return Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&Files.isExecutable(path);
    }
    static synchronized void removePinned(File files,RootfsCatalog.Image image)throws IOException{
        Path path=target(files,image);Artifact a=artifact(image);
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)!=a.bytes)throw new IOException("Unknown OpenCode binary");
        MessageDigest d=digest();byte[] data=new byte[65536];
        try(InputStream in=Files.newInputStream(path)){int n;while((n=in.read(data))!=-1){checkCancelled();d.update(data,0,n);}}
        if(!a.elfHash.equals(hex(d)))throw new IOException("Modified binary retained");
        Files.delete(path);
    }
    private static MessageDigest digest()throws IOException{
        try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IOException(e);}
    }
    private static String hex(MessageDigest d){
        StringBuilder value=new StringBuilder();for(byte b:d.digest())value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return value.toString();
    }
    private static void checkCancelled()throws InterruptedIOException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("OpenCode installation cancelled");
    }
    public static synchronized void install(File files,RootfsCatalog.Image image,RootfsDownload.Progress progress)throws IOException{
        Artifact a=artifact(image);Path dest=target(files,image);
        if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS))throw new IOException("Existing opencode path will not be overwritten");
        if(files.getUsableSpace()<512L*1024*1024)throw new IOException("OpenCode requires 512 MiB free");
        checkCancelled();
        Path stage=Files.createTempFile(dest.getParent(),".mote-opencode-",".part");
        HttpsURLConnection connection=null;
        try{
            connection=(HttpsURLConnection)new URL(a.url).openConnection();
            connection.setInstanceFollowRedirects(false);connection.setRequestProperty("Accept-Encoding","identity");
            connection.setConnectTimeout(20000);connection.setReadTimeout(20000);
            int code=connection.getResponseCode();if(code!=200)throw new IOException("OpenCode HTTP status "+code);
            long length=connection.getContentLengthLong();
            if(length>=0&&length!=a.compressed)throw new IOException("Unexpected OpenCode archive size");
            try(InputStream raw=connection.getInputStream()){unpack(raw,stage,a,progress);}
            checkCancelled();
            if(!stage.toFile().setExecutable(true,true))throw new IOException("Cannot set executable mode");
            if(!dest.equals(target(files,image))||Files.exists(dest,LinkOption.NOFOLLOW_LINKS))throw new IOException("OpenCode destination changed");
            Files.move(stage,dest);
        }finally{
            if(connection!=null)connection.disconnect();Files.deleteIfExists(stage);
        }
    }
    // Both pinned tgzs have exactly three 512-byte blocks before the ELF:
    // package.json header + padded contents + bin/opencode header. No tar path is used.
    private static void unpack(InputStream raw,Path stage,Artifact a,RootfsDownload.Progress progress)throws IOException{
        MessageDigest archive=digest(),elf=digest();
        class Limited extends FilterInputStream {
            int count;
            Limited(InputStream source){super(source);}
            public int read(byte[] b,int off,int len)throws IOException{
                checkCancelled();int n=super.read(b,off,Math.min(len,a.compressed-count+1));
                if(n>0){if((count+=n)>a.compressed)throw new IOException("OpenCode archive limit");archive.update(b,off,n);}
                return n;
            }
            public int read()throws IOException{byte[] b=new byte[1];return read(b,0,1)<0?-1:b[0]&255;}
        }
        Limited source=new Limited(raw);byte[] buffer=new byte[65536];
        try(DataInputStream in=new DataInputStream(new GZIPInputStream(source,65536));FileOutputStream out=new FileOutputStream(stage.toFile())){
            in.readFully(buffer,0,1536);
            int last=0;
            for(int left=a.bytes;left>0;){
                checkCancelled();int n=Math.min(left,buffer.length);in.readFully(buffer,0,n);
                out.write(buffer,0,n);elf.update(buffer,0,n);left-=n;
                if(source.count-last>=1024*1024){last=source.count;progress.update(last,a.compressed);}
            }
            int tail=(512-a.bytes%512)%512+1024;
            in.readFully(buffer,0,tail);for(int i=0;i<tail;i++)if(buffer[i]!=0)throw new IOException("Unexpected OpenCode tar data");
            if(in.read()!=-1||source.read()!=-1||source.count!=a.compressed||!hex(archive).equals(a.archiveHash)||!hex(elf).equals(a.elfHash))
                throw new IOException("OpenCode archive or executable verification failed");
            out.getFD().sync();
        }
    }
}
