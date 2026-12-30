package dev.mobileterminal;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;

/** Loopback preview. Each gzip response is one weighted task. Only public/ text assets. */
final class LinkServer implements Closeable {
    private final LinkGroup group;
    private final ProjectStore store;
    private final String project;
    private final List<LinkGroup.Peer> members;
    private final int[] plan;
    private final AtomicInteger next=new AtomicInteger();
    final AtomicIntegerArray served;
    private final Set<Socket> clients=ConcurrentHashMap.newKeySet();
    private final ExecutorService workers=Executors.newFixedThreadPool(4);
    private final Semaphore permits=new Semaphore(4);
    private volatile boolean closed;
    private volatile ServerSocket listener;
    private final Runnable update;
    LinkServer(LinkGroup g,ProjectStore store,String project,List<LinkGroup.Peer> members,int[] weights,Runnable update)throws IOException{
        if(g.server==null||members.isEmpty()||weights.length!=members.size()+1)throw new IOException("Group");
        this.group=g;this.store=store;this.project=project;this.members=members;this.update=update;
        plan=LinkGroup.assign(100,weights);served=new AtomicIntegerArray(weights.length);
        if(!asset("index.html").isFile())throw new IOException("public/index.html");
    }
    private File asset(String path)throws IOException{
        if(path.length()>256||!path.matches("(?:[a-zA-Z0-9_-]+/)*[a-zA-Z0-9_-][a-zA-Z0-9_.-]*\\.(html|css|js|txt|json)"))throw new IOException("Asset");
        File file=new File(store.project(project),"public/"+path);
        if(!file.getCanonicalFile().equals(file)||!file.isFile()||file.length()>ProjectStore.MAX_FILE)throw new IOException("public/"+path);
        return file;
    }
    static byte[] compress(byte[] bytes)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();try(GZIPOutputStream gzip=new GZIPOutputStream(out)){gzip.write(bytes);}return out.toByteArray();
    }
    void serve(Runnable ready)throws IOException{
        try(ServerSocket s=new ServerSocket()){
            listener=s;if(closed)return;s.setReuseAddress(true);s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),8081),4);ready.run();
            while(!closed){
                Socket client=s.accept();if(closed||!permits.tryAcquire()){client.close();continue;}clients.add(client);
                try{workers.execute(()->{try(Socket conn=client){handle(conn);}catch(Exception ignored){}finally{clients.remove(client);permits.release();}});}
                catch(RejectedExecutionException e){client.close();clients.remove(client);permits.release();}
            }
        }finally{close();}
    }
    private void handle(Socket socket)throws Exception{
        socket.setSoTimeout(4000);BufferedInputStream in=new BufferedInputStream(socket.getInputStream());StringBuilder sb=new StringBuilder();
        while(sb.length()<8192){int c=in.read();if(c<0)return;sb.append((char)c);int n=sb.length();if(n>=4&&sb.substring(n-4).equals("\r\n\r\n"))break;}
        if(sb.length()>=8192)return;
        String[] lines=sb.toString().split("\r\n"),request=lines[0].split(" ");
        if(request.length!=3||!request[0].equals("GET")||!request[1].startsWith("/"))return;
        boolean local=false,gzip=false;
        for(String line:lines){String h=line.toLowerCase(Locale.ROOT);
            if(h.startsWith("host:")){if(local||!h.substring(5).trim().equals("127.0.0.1:8081"))return;local=true;}
            if(h.startsWith("accept-encoding:"))for(String encoding:h.substring(16).split(","))if(encoding.trim().equals("gzip"))gzip=true;
        }
        if(!local||closed||group.closed)return;
        String path=request[1].substring(1).split("\\?",2)[0];if(path.isEmpty())path="index.html";
        byte[] data;OutputStream out=socket.getOutputStream();
        try{File file=asset(path);try(InputStream src=new FileInputStream(file)){long size=file.length();if(size>ProjectStore.MAX_FILE)throw new IOException();data=new byte[(int)size];new DataInputStream(src).readFully(data);}}
        catch(IOException e){error(out,"404 Not Found");return;}
        String mime=path.endsWith(".html")?"text/html":path.endsWith(".css")?"text/css":path.endsWith(".js")?"application/javascript":path.endsWith(".json")?"application/json":"text/plain";
        int slot=0;
        if(gzip){
            slot=plan[Math.floorMod(next.getAndIncrement(),plan.length)];
            try{
                byte[] packed=slot==0?compress(data):members.get(slot-1).compress(data);
                if(slot!=0){
                    try(GZIPInputStream decoded=new GZIPInputStream(new ByteArrayInputStream(packed))){
                        byte[] buffer=new byte[8192];int n,offset=0;
                        while((n=decoded.read(buffer))!=-1){if(offset+n>data.length)throw new IOException();for(int i=0;i<n;i++)if(buffer[i]!=data[offset++])throw new IOException();}
                        if(offset!=data.length)throw new IOException();
                    }
                }
                data=packed;
            }catch(Exception failed){error(out,"503 Service Unavailable");return;}
        }
        if(closed||group.closed)return;
        String header="HTTP/1.1 200 OK\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'self' 'unsafe-inline'; worker-src 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'none'\r\nContent-Type: "+mime+"; charset=utf-8\r\n"+(gzip?"Content-Encoding: gzip\r\n":"")+"Content-Length: "+data.length+"\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));out.write(data);out.flush();if(gzip){served.incrementAndGet(slot);update.run();}
    }
    private static void error(OutputStream out,String status)throws IOException{out.write(("HTTP/1.1 "+status+"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));}
    public void close(){closed=true;try{if(listener!=null)listener.close();}catch(IOException ignored){}for(Socket s:clients)try{s.close();}catch(IOException ignored){}workers.shutdownNow();}
}
