package dev.mobileterminal;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import javax.net.ssl.HttpsURLConnection;

/** Explicit bounded HTTPS download; redirects must remain on the pinned artifact URL. */
public final class RootfsDownload {
    public interface Progress { void update(long downloaded,long expected); }
    private RootfsDownload(){}
    public static synchronized File fetch(File files,RootfsCatalog.Image image,Progress progress)throws IOException{
        File runtime=RootfsStore.runtime(files);
        Path downloads=new File(runtime,"downloads").toPath();
        if(Files.isSymbolicLink(downloads))throw new IOException("Invalid downloads directory");
        Files.createDirectories(downloads);
        File cached=downloads.resolve(image.filename).toFile();
        if(Files.exists(cached.toPath(),LinkOption.NOFOLLOW_LINKS)){
            try{RootfsStore.verify(cached,image);return cached;}
            catch(InterruptedIOException interrupted){throw interrupted;}
            catch(IOException invalid){
                // Only this exact cached download is removed. Never delete a prepared rootfs to retry.
                Files.delete(cached.toPath());throw new IOException("Invalid cached archive removed. Retry the download.",invalid);
            }
        }
        if(runtime.getUsableSpace()<640L*1024*1024)throw new IOException("At least 640 MiB free space is required before downloading");
        Path partial=downloads.resolve(image.filename+".part");
        if(!Files.exists(partial,LinkOption.NOFOLLOW_LINKS))Files.createFile(partial);
        if(!Files.isRegularFile(partial,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid download staging");
        File part=partial.toFile();long offset=part.length();if(offset>=RootfsStore.MAX_ARCHIVE)offset=0;
        HttpsURLConnection connection=null;
        try{
            URL url=new URL(image.url);
            for(int redirect=0;;redirect++){
                if(!url.toExternalForm().equals(image.url))throw new IOException("Untrusted rootfs download location");
                connection=(HttpsURLConnection)url.openConnection();
                connection.setConnectTimeout(20000);connection.setReadTimeout(20000);connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Accept-Encoding","identity");
                if(offset>0)connection.setRequestProperty("Range","bytes="+offset+"-");
                int code=connection.getResponseCode();
                if(code==416&&offset>0){connection.disconnect();offset=0;continue;}
                if(code==301||code==302||code==303||code==307||code==308){
                    String next=connection.getHeaderField("Location");if(redirect>=3||next==null)throw new IOException("Rootfs redirect limit");
                    connection.disconnect();url=new URL(url,next);continue;
                }
                if(code==206&&offset>0){
                    String range=connection.getHeaderField("Content-Range");
                    if(range==null||!range.matches("bytes "+offset+"-[0-9]+/[0-9]+"))throw new IOException("Invalid resume offset");
                }else if(code==200)offset=0;else throw new IOException("Rootfs HTTP status "+code);break;
            }
            long expected=connection.getContentLengthLong();if(expected>RootfsStore.MAX_ARCHIVE)throw new IOException("Rootfs download too large");
            if(expected>=0)expected+=offset;
            long total=offset,last=0;byte[] buffer=new byte[65536];
            try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(part,offset>0)){
                int n;while((n=in.read(buffer))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Rootfs preparation interrupted");
                    if((total+=n)>RootfsStore.MAX_ARCHIVE)throw new IOException("Rootfs download limit");
                    out.write(buffer,0,n);
                    if(total-last>=512*1024){progress.update(total,expected);last=total;}
                }
                out.getFD().sync();
            }
            if(expected>=0&&total!=expected)throw new IOException("Incomplete rootfs download");
            try{RootfsStore.verify(part,image);}catch(InterruptedIOException e){throw e;}catch(IOException e){Files.deleteIfExists(partial);throw e;}
            Files.move(part.toPath(),cached.toPath());progress.update(total,total);return cached;
        }finally{
            if(connection!=null)connection.disconnect();
        }
    }
}
