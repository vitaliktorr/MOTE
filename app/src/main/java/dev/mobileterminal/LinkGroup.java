package dev.mobileterminal;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.net.ssl.*;

/** Temporary LAN group. No incoming shell commands, arbitrary paths or automatic imports. */
final class LinkGroup implements Closeable {
    interface Events {void changed();void received(String from,byte[] zip);void report(String result);}
    static final int MAX=4*1024*1024,PORT=43762;
    private static final int COPY=1,SCAN=2,RESULT=3,COMPRESS=4,COMPRESSED=5,RENDER=6,TILE=7;
    private final Events events;
    final List<Peer> peers=new CopyOnWriteArrayList<>();
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final AtomicInteger ids=new AtomicInteger();
    private final Semaphore slots=new Semaphore(5);
    volatile SSLServerSocket server;
    volatile boolean closed;
    volatile String invitation="";
    private String prefix,secret;
    private void rotate(){secret=LanTls.secret();invitation="coop2:"+prefix+secret;}
    void remove(Peer peer){
        synchronized(this){
            if(closed||server==null||!peers.remove(peer))return;
            rotate();
        }
        events.changed();
        try{peer.socket.close();}catch(IOException ignored){}
    }
    LinkGroup(Events e){events=e;}
    void host(String ip)throws Exception{
        LanTls tls=new LanTls(ip,PORT);server=tls.server;
        synchronized(this){if(closed){server.close();return;}prefix=tls.prefix;rotate();}
        events.changed();
        while(!closed){
            SSLSocket socket=(SSLSocket)server.accept();
            if(closed||!slots.tryAcquire()){socket.close();continue;}
            new Thread(()->{try{connect(socket,null,true);}catch(Exception ignored){}finally{slots.release();}},"link-member").start();
        }
    }
    void join(String invite)throws Exception{
        String text=invite.trim();boolean modern=text.startsWith("coop2:");
        String[] parts=(modern?text.substring(6):text).split("/",-1);
        try(SSLSocket socket=LanTls.client(parts,PORT)){
            connect(socket,parts[2]+(modern?"/2":""),false);
        }
    }
    private void connect(SSLSocket socket,String token,boolean host)throws Exception{
        sockets.add(socket);Peer peer=null;
        try{
            if(closed)return;socket.setSoTimeout(10000);socket.startHandshake();
            DataInputStream in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            boolean modern;
            if(host){
                token=in.readUTF();modern=token.endsWith("/2");
                synchronized(this){if(closed||!token.equals(modern?secret+"/2":secret))throw new IOException("Invite");}
                out.writeUTF(modern?"MOTE/2":"MOTE/1");out.flush();
            }else{modern=token.endsWith("/2");out.writeUTF(token);out.flush();if(!(modern?"MOTE/2":"MOTE/1").equals(in.readUTF()))throw new IOException("Version");}
            socket.setSoTimeout(0);
            synchronized(this){
                if(closed||host&&!token.equals(modern?secret+"/2":secret))return;
                peer=new Peer(socket,out,ids.incrementAndGet(),modern);peers.add(peer);
            }
            events.changed();
            while(!closed&&peers.contains(peer)){
                int type=in.readUnsignedByte();socket.setSoTimeout(20000);int id=in.readInt(),length=in.readInt();
                if(type==TILE||type==RENDER){
                    if(!modern||host!=(type==TILE)||length!=(host?CoopRender.BYTES:1))throw new IOException("Tile");
                }else if(length<0||length>(type==COPY?MAX:type==SCAN||type==COMPRESS?ProjectStore.MAX_FILE:type==COMPRESSED?ProjectStore.MAX_FILE+4096:12))throw new IOException("Size");
                byte[] data=new byte[length];in.readFully(data);socket.setSoTimeout(0);
                if(closed||!peers.contains(peer))return;
                if(type==COPY)events.received(peer.name,data);
                else if(type==SCAN&&!host){peer.send(RESULT,id,stats(data));peer.done++;events.changed();}
                else if(type==COMPRESS&&!host){peer.send(COMPRESSED,id,LinkServer.compress(data));peer.done++;events.changed();}
                else if(type==RENDER){peer.send(TILE,id,CoopRender.tile(data[0]&255));peer.done++;events.changed();}
                else if(host&&(type==RESULT&&length==12||type==COMPRESSED||type==TILE)){
                    peer.resolve(type,id,data);
                }
                else throw new IOException("Invalid message");
            }
        }finally{
            if(peer!=null){peers.remove(peer);CompletableFuture<byte[]> pending=peer.reply;if(pending!=null)pending.completeExceptionally(new IOException("Disconnected"));events.changed();}
            sockets.remove(socket);socket.close();
        }
    }
    static final class Peer {
        final Socket socket;final String name;final DataOutputStream out;
        volatile int done,pending,responseType;volatile CompletableFuture<byte[]> reply;
        final boolean modern;
        Peer(Socket s,DataOutputStream o,int id,boolean modern){socket=s;out=o;name="#"+id+" · "+s.getInetAddress().getHostAddress();this.modern=modern;}
        synchronized void send(int type,int id,byte[] data)throws IOException{
            out.writeByte(type);out.writeInt(id);out.writeInt(data.length);out.write(data);out.flush();
        }
        private final Object requestLock=new Object();
        private synchronized void resolve(int type,int id,byte[] data)throws IOException{
            if(id<pending||id==pending&&reply==null)return; // A group job may have been cancelled mid-flight.
            if(id!=pending||type!=responseType||reply==null)throw new IOException("Invalid response");
            reply.complete(data);
        }
        private byte[] request(int type,byte[] bytes)throws Exception{
            synchronized(requestLock){
                try{
                    synchronized(this){responseType=type==SCAN?RESULT:type==RENDER?TILE:COMPRESSED;reply=new CompletableFuture<>();send(type,++pending,bytes);}
                    return reply.get(15,TimeUnit.SECONDS);
                }finally{synchronized(this){reply=null;}}
            }
        }
        byte[] analyze(byte[] bytes)throws Exception{return request(SCAN,bytes);}
        byte[] compress(byte[] bytes)throws Exception{return request(COMPRESS,bytes);}
        byte[] render(int tile)throws Exception{return request(RENDER,new byte[]{(byte)tile});}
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
    public void close(){synchronized(this){closed=true;invitation="";secret=null;peers.clear();}try{if(server!=null)server.close();}catch(IOException ignored){}
        for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
    }
}
