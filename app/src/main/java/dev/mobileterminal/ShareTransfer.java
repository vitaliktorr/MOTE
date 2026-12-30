package dev.mobileterminal;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import javax.net.ssl.SSLSocket;
import static dev.mobileterminal.ShareFiles.check;

/** One authenticated transfer per QR. No discovery service, persistent listener or remote execution. */
final class ShareTransfer implements Closeable {
    static final int PORT=43763;
    private volatile ServerSocket listener;
    private volatile Socket peer;
    private volatile boolean closed;
    String listen(String ip)throws Exception{
        LanTls tls=new LanTls(ip,PORT);listener=tls.server;
        if(closed){close();throw new InterruptedIOException();}
        return tls.prefix+LanTls.secret();
    }
    void send(ShareCard card,File snapshot)throws Exception{
        ServerSocket server=listener;
        while(!closed){
            try(Socket client=server.accept()){
                peer=client;if(closed)throw new InterruptedIOException();client.setSoTimeout(5000);
                DataInputStream in=new DataInputStream(new BufferedInputStream(client.getInputStream()));
                try{if(!card.code.equals(in.readUTF()))continue;}catch(IOException invalid){continue;}
                // Consume the offer before sending the first byte. A retry requires a new QR.
                server.close();client.setSoTimeout(30000);
                DataOutputStream out=new DataOutputStream(new BufferedOutputStream(client.getOutputStream()));
                out.writeInt(card.size);
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                if(card.hasFiles())try(InputStream file=Files.newInputStream(snapshot.toPath(),LinkOption.NOFOLLOW_LINKS)){
                    ShareFiles.copy(file,new DigestOutputStream(out,digest),card.size);
                }
                out.write(digest.digest());out.flush();check(in.read()==1);return;
            }finally{peer=null;}
        }
        throw new InterruptedIOException();
    }
    interface Importer{String apply(InputStream data)throws Exception;}
    String receive(ShareCard card,File cache,Importer importer)throws Exception{
        File snapshot=null;
        try(SSLSocket client=LanTls.client(card.address,PORT)){
            peer=client;if(closed)throw new InterruptedIOException();client.setSoTimeout(15000);
            DataOutputStream out=new DataOutputStream(client.getOutputStream());out.writeUTF(card.code);out.flush();
            DataInputStream in=new DataInputStream(new BufferedInputStream(client.getInputStream()));check(in.readInt()==card.size);
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            if(card.hasFiles()){
                snapshot=File.createTempFile("receive-",".tmp",cache);
                try(OutputStream file=new BufferedOutputStream(new FileOutputStream(snapshot))){
                    ShareFiles.copy(new DigestInputStream(in,digest),file,card.size);
                }
            }
            byte[] expected=new byte[32];in.readFully(expected);check(MessageDigest.isEqual(expected,digest.digest()));
            if(closed)throw new InterruptedIOException();String project=null;
            if(snapshot!=null)try(InputStream file=new BufferedInputStream(Files.newInputStream(snapshot.toPath(),LinkOption.NOFOLLOW_LINKS))){
                project=importer.apply(file);
            }
            try{out.write(1);out.flush();}catch(IOException lostAck){/* The local copy is already complete. */}
            return project;
        }finally{peer=null;if(snapshot!=null)snapshot.delete();}
    }
    @Override public void close(){
        closed=true;ServerSocket server=listener;Socket socket=peer;
        try{if(server!=null)server.close();}catch(IOException ignored){}
        try{if(socket!=null)socket.close();}catch(IOException ignored){}
    }
}
