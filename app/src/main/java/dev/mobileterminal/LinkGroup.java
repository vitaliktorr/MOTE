package dev.mobileterminal;

import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.*;

/** Temporary LAN group. No incoming shell commands, arbitrary paths or automatic imports. */
final class LinkGroup implements Closeable {
    interface Events {void changed();void received(String from,byte[] zip);void report(String result);}
    static final int MAX=4*1024*1024,PORT=43762;
    private static final int COPY=1,SCAN=2,RESULT=3,COMPRESS=4,COMPRESSED=5;
    private final Events events;
    final List<Peer> peers=new CopyOnWriteArrayList<>();
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final AtomicInteger ids=new AtomicInteger();
    private final Semaphore slots=new Semaphore(5);
    volatile SSLServerSocket server;
    volatile boolean closed;
    volatile String invitation="";
    LinkGroup(Events e){events=e;}
    static String code(byte[] bytes){return Base64.encodeToString(bytes,Base64.NO_WRAP|Base64.NO_PADDING|Base64.URL_SAFE);}
    static String pin(X509Certificate certificate)throws Exception{return code(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));}
    static InetAddress local(String address)throws Exception{
        if(!address.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))throw new IOException("IPv4");
        byte[] bytes=new byte[4];int i=0;for(String s:address.split("\\.")){int v=Integer.parseInt(s);if(v>255)throw new IOException("IPv4");bytes[i++]=(byte)v;}
        InetAddress ip=InetAddress.getByAddress(bytes);if(!ip.isSiteLocalAddress()&&!ip.isLoopbackAddress())throw new IOException("LAN IPv4");return ip;
    }
    void host(String ip)throws Exception{
        InetAddress bind=local(ip);String alias="mote.link.tls";
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias(alias)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
            gen.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new java.security.spec.ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_NONE,KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512).build());gen.generateKeyPair();
        }
        X509Certificate cert=(X509Certificate)store.getCertificate(alias);
        PrivateKey key=(PrivateKey)store.getKey(alias,null);
        X509KeyManager manager=new X509KeyManager(){
            public String chooseServerAlias(String type,Principal[] issuers,Socket socket){return "EC".equals(type)?alias:null;}
            public String[] getServerAliases(String type,Principal[] issuers){return "EC".equals(type)?new String[]{alias}:null;}
            public String chooseClientAlias(String[] types,Principal[] issuers,Socket socket){return null;}
            public String[] getClientAliases(String type,Principal[] issuers){return null;}
            public X509Certificate[] getCertificateChain(String name){return alias.equals(name)?new X509Certificate[]{cert}:null;}
            public PrivateKey getPrivateKey(String name){return alias.equals(name)?key:null;}
        };
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(new KeyManager[]{manager},null,null);
        byte[] random=new byte[18];new SecureRandom().nextBytes(random);String secret=code(random);
        server=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket(PORT,5,bind);
        server.setEnabledProtocols(new String[]{"TLSv1.2"});
        if(closed){server.close();return;}
        invitation=ip+"/"+pin(cert)+"/"+secret;events.changed();
        while(!closed){
            SSLSocket socket=(SSLSocket)server.accept();
            if(closed||!slots.tryAcquire()){socket.close();continue;}
            new Thread(()->{try{connect(socket,secret,true);}catch(Exception ignored){}finally{slots.release();}},"link-member").start();
        }
    }
    void join(String invite)throws Exception{
        String[] parts=invite.trim().split("/",-1);
        if(parts.length!=3||!parts[1].matches("[a-zA-Z0-9_-]{43}")||!parts[2].matches("[a-zA-Z0-9_-]{24}"))throw new IOException("Invitation");
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{throw new java.security.cert.CertificateException();}
            public void checkServerTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{
                try{if(c.length>0&&parts[1].equals(pin(c[0])))return;}catch(Exception ignored){}throw new java.security.cert.CertificateException("Pin mismatch");
            }
        }},null);
        try(SSLSocket socket=(SSLSocket)tls.getSocketFactory().createSocket()){
            socket.connect(new InetSocketAddress(local(parts[0]),PORT),7000);connect(socket,parts[2],false);
        }
    }
    private void connect(SSLSocket socket,String secret,boolean host)throws Exception{
        sockets.add(socket);Peer peer=null;
        try{
            if(closed)return;socket.setSoTimeout(10000);socket.startHandshake();
            DataInputStream in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            if(host){if(!secret.equals(in.readUTF()))throw new IOException("Invite");out.writeUTF("MOTE/1");out.flush();}
            else{out.writeUTF(secret);out.flush();if(!"MOTE/1".equals(in.readUTF()))throw new IOException("Version");}
            socket.setSoTimeout(0);peer=new Peer(socket,out,ids.incrementAndGet());peers.add(peer);events.changed();
            while(!closed){
                int type=in.readUnsignedByte();socket.setSoTimeout(20000);int id=in.readInt(),length=in.readInt();
                if(length<0||length>(type==COPY?MAX:type==SCAN||type==COMPRESS?ProjectStore.MAX_FILE:type==COMPRESSED?ProjectStore.MAX_FILE+4096:12))throw new IOException("Size");
                byte[] data=new byte[length];in.readFully(data);socket.setSoTimeout(0);
                if(type==COPY)events.received(peer.name,data);
                else if(type==SCAN&&!host){peer.send(RESULT,id,stats(data));peer.done++;events.changed();}
                else if(type==COMPRESS&&!host){peer.send(COMPRESSED,id,LinkServer.compress(data));peer.done++;events.changed();}
                else if(host&&(type==RESULT&&length==12||type==COMPRESSED)&&type==peer.responseType&&id==peer.pending){
                    CompletableFuture<byte[]> pending=peer.reply;if(pending==null)throw new IOException("Expired");pending.complete(data);
                }
                else throw new IOException("Invalid message");
            }
        }finally{
            if(peer!=null){peers.remove(peer);if(peer.reply!=null)peer.reply.completeExceptionally(new IOException("Disconnected"));events.changed();}
            sockets.remove(socket);socket.close();
        }
    }
    static final class Peer {
        final Socket socket;final String name;final DataOutputStream out;
        volatile int done,pending,responseType;volatile CompletableFuture<byte[]> reply;
        Peer(Socket s,DataOutputStream o,int id){socket=s;out=o;name="#"+id+" · "+s.getInetAddress().getHostAddress();}
        synchronized void send(int type,int id,byte[] data)throws IOException{
            out.writeByte(type);out.writeInt(id);out.writeInt(data.length);out.write(data);out.flush();
        }
        private final Object requestLock=new Object();
        private byte[] request(int type,byte[] bytes)throws Exception{
            synchronized(requestLock){
                responseType=type==SCAN?RESULT:COMPRESSED;reply=new CompletableFuture<>();
                try{send(type,++pending,bytes);return reply.get(15,TimeUnit.SECONDS);}finally{reply=null;}
            }
        }
        byte[] analyze(byte[] bytes)throws Exception{return request(SCAN,bytes);}
        byte[] compress(byte[] bytes)throws Exception{return request(COMPRESS,bytes);}
    }
    static int[] assign(int count,int[] percentages){
        int sum=0;for(int w:percentages){if(w<0||w>100)throw new IllegalArgumentException("0–100%");sum+=w;}
        if(sum!=100)throw new IllegalArgumentException("Σ = 100%");
        int[] balance=new int[percentages.length],slots=new int[count];
        for(int i=0;i<count;i++){
            int best=0;for(int j=0;j<balance.length;j++){balance[j]+=percentages[j];if(balance[j]>balance[best])best=j;}
            slots[i]=best;balance[best]-=100;
        }return slots;
    }
    static byte[] stats(byte[] file){
        String text=new String(file,java.nio.charset.StandardCharsets.UTF_8);
        int lines=text.isEmpty()||text.endsWith("\n")?0:1;for(int i=0;i<text.length();i++)if(text.charAt(i)=='\n')lines++;
        return java.nio.ByteBuffer.allocate(12).putInt(lines).putInt(matches(text,"TODO")).putInt(matches(text,"FIXME")).array();
    }
    private static int matches(String s,String token){int count=0;for(int i=0;(i=s.indexOf(token,i))>=0;i+=token.length())count++;return count;}
    static List<String> sources(ProjectStore store,String project)throws IOException{
        List<String> files=store.files(project);files.removeIf(f->!f.matches("(?i).+\\.(java|kt|js|tsx?|py|c|cpp|h|rs|go|css|html|md|sh|txt)"));return files;
    }
    void scan(ProjectStore store,String project,List<String> files,List<Peer> members,int[] weights)throws Exception{
        if(server==null||members.size()+1!=weights.length||members.isEmpty()||files.isEmpty())throw new IOException("Group / sources");
        int[] jobs=assign(files.size(),weights);ExecutorService pool=Executors.newFixedThreadPool(weights.length);
        List<Future<int[]>> futures=new ArrayList<>();
        try{
            for(int i=0;i<weights.length;i++){
                final int slot=i;futures.add(pool.submit(()->{
                    int[] counts=new int[4];
                    for(int j=0;j<jobs.length;j++)if(jobs[j]==slot){
                        if(closed||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        byte[] src=store.read(project,files.get(j)).getBytes("UTF-8");
                        java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(slot==0?stats(src):members.get(slot-1).analyze(src));
                        counts[0]++;for(int k=1;k<4;k++){int v=b.getInt();if(v<0||v>src.length)throw new IOException("Result");counts[k]+=v;}
                    }return counts;
                }));
            }
            int lines=0,todo=0,fixme=0;String result=project+"\n";
            for(int i=0;i<futures.size();i++){
                int[] n=futures.get(i).get(120,TimeUnit.SECONDS);lines+=n[1];todo+=n[2];fixme+=n[3];result+=(i==0?"Host":members.get(i-1).name)+" · "+weights[i]+"% → "+n[0]+"\n";
            }
            events.report(result+"Σ "+lines+" lines · TODO "+todo+" · FIXME "+fixme);
        }finally{pool.shutdownNow();}
    }
    static void sendCopy(ProjectStore store,String name,Peer target)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        store.exportZip(name,new FilterOutputStream(bytes){
            public void write(byte[] b,int off,int count)throws IOException{if(bytes.size()+count>MAX)throw new IOException("ZIP > 4 MiB");out.write(b,off,count);}
            public void write(int b)throws IOException{if(bytes.size()>=MAX)throw new IOException("ZIP > 4 MiB");out.write(b);}
        });target.send(COPY,0,bytes.toByteArray());
    }
    public void close(){closed=true;invitation="";try{if(server!=null)server.close();}catch(IOException ignored){}
        for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
    }
}
