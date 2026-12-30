package dev.mobileterminal;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.cert.Certificate;
import javax.net.ssl.HttpsURLConnection;

/** Local archive replay through production installer. No network or guest execution. */
public final class OpenCodeStoreTest {
    private static Path archive;
    private static String mode,expected;
    private static int checks;
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    private static class Replay extends HttpsURLConnection {
        Replay(URL url){super(url);}
        public void connect(){} public void disconnect(){} public boolean usingProxy(){return false;}
        public String getCipherSuite(){return null;}
        public Certificate[] getServerCertificates(){return null;}
        public Certificate[] getLocalCertificates(){return null;}
        public int getResponseCode(){return mode.equals("redirect")?302:200;}
        public long getContentLengthLong(){return mode.equals("size")?1:archive.toFile().length();}
        public InputStream getInputStream()throws IOException{
            InputStream in=Files.newInputStream(archive);
            if(mode.equals("truncated")){try(in){return new ByteArrayInputStream(in.readNBytes(5000));}}
            if(mode.equals("tamper")){
                // Change only the gzip mtime, preserving the entire decoded ELF.
                byte[] header=in.readNBytes(10);header[4]^=1;
                return new SequenceInputStream(new ByteArrayInputStream(header),in);
            }
            return in;
        }
    }
    public static void main(String[] args)throws Exception{
        URL.setURLStreamHandlerFactory(protocol->new URLStreamHandler(){
            protected URLConnection openConnection(URL url){
                check(url.toString().equals(expected),"Unexpected network location: "+url);
                return new Replay(url);
            }
        });
        Path work=Files.createTempDirectory(Path.of("build"),"opencode-test-");
        try{
            for(String abi:new String[]{"x86_64","arm64-v8a"}){
                String name="cli-linux-"+(abi.equals("x86_64")?"x64-baseline":"arm64");
                archive=Path.of("build/opencode-2.7.0",name+".tgz");
                expected="https://registry.npmjs.org/@opencode/"+name+"/-/"+name+"-2.7.0.tgz";
                RootfsCatalog.Image image=RootfsCatalog.forAbi(abi);
                Path root=RootfsStore.directory(work.toFile(),image).toPath();
                Path bin=Files.createDirectories(root.resolve("usr/local/bin"));
                Files.writeString(root.resolve(".mobileterminal-rootfs"),"rootfs-only-v1\n"+image.filename+"\n"+image.sha256+"\n");
                for(String test:new String[]{"size","redirect","truncated","tamper","cancel","valid","existing"}){
                    mode=test;boolean ok=false;
                    try{OpenCodeStore.install(work.toFile(),image,(done,total)->{if(mode.equals("cancel"))Thread.currentThread().interrupt();});ok=true;}
                    catch(IOException e){if(mode.equals("valid"))throw e;}
                    finally{Thread.interrupted();}
                    check(ok==mode.equals("valid"),name+" "+mode);
                    try(var files=Files.list(bin)){check(files.count()==(ok||mode.equals("existing")?1:0),"Unexpected files after "+mode);}
                }
                check(OpenCodeStore.executable(work.toFile(),image),"Binary published for "+name);
                OpenCodeStore.removePinned(work.toFile(),image);
                check(!OpenCodeStore.occupied(work.toFile(),image),"Remove pinned binary");
                Files.writeString(bin.resolve("opencode"),"keep");
                try{OpenCodeStore.removePinned(work.toFile(),image);throw new AssertionError("foreign file accepted");}
                catch(IOException expectedError){check(Files.readString(bin.resolve("opencode")).equals("keep"),"Foreign binary preserved");}
            }
        }finally{
            try(var paths=Files.walk(work)){
                for(Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.delete(p);
            }
        }
        System.out.println("PASS: "+checks+" offline Android installer contract checks across both npm archives");
    }
}
