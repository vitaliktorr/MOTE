package dev.mobileterminal;

import android.graphics.Bitmap;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** A fixed workload: each participant receives only the strip index. */
final class CoopRender {
    static final int WIDTH=960,ROWS=20,STRIPS=32,BYTES=WIDTH*ROWS;
    static byte[] tile(int strip)throws IOException{
        if(strip<0||strip>=STRIPS)throw new IOException("Strip number");
        byte[] data=new byte[BYTES];
        for(int row=0;row<ROWS;row++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            double cy=.12+(strip*ROWS+row-320)*.00014;
            for(int x=0;x<WIDTH;x++){
                double cx=-.745+(x-480)*.00014,a=0,b=0;int n=0;
                while(a*a+b*b<=4&&n<255){double t=a*a-b*b+cx;b=2*a*b+cy;a=t;n++;}
                data[row*WIDTH+x]=(byte)n;
            }
        }
        return data;
    }
    interface Progress {void update(int count);}
    static Bitmap render(LinkGroup group,List<LinkGroup.Peer> peers,int[] weights,int[] counts,Progress progress)throws Exception{
        if(group.server==null||peers.isEmpty()||peers.size()+1!=weights.length)throw new IOException("Group");
        for(LinkGroup.Peer peer:peers)if(!peer.modern)throw new IOException("MOTE 0.5+");
        int[] plan=LinkGroup.assign(STRIPS,weights),pixels=new int[STRIPS*BYTES];
        int[] palette=new int[256];
        for(int n=0;n<255;n++)palette[n]=android.graphics.Color.HSVToColor(new float[]{(185+n*3)%360,.74f,Math.min(1f,.19f+n*.026f)});
        palette[255]=0xff091821;
        ExecutorService pool=Executors.newFixedThreadPool(weights.length);
        CompletionService<Integer> finished=new ExecutorCompletionService<>(pool);
        try{
            for(int i=0;i<weights.length;i++){
                final int slot=i;
                finished.submit(()->{
                        for(int j=0;j<STRIPS;j++)if(plan[j]==slot){
                            if(group.closed||!group.peers.containsAll(peers)||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                            byte[] data=slot==0?tile(j):peers.get(slot-1).render(j);
                            for(int k=0;k<BYTES;k++)pixels[j*BYTES+k]=palette[data[k]&255];
                            synchronized(counts){counts[slot]++;int total=0;for(int v:counts)total+=v;progress.update(total);}
                        }
                    return slot;
                });
            }
            for(int i=0;i<weights.length;i++){
                Future<Integer> next=finished.poll(90,TimeUnit.SECONDS);
                if(next==null)throw new IOException("Timeout");next.get();
            }
            int done=0;for(int value:counts)done+=value;if(done!=STRIPS||group.closed)throw new IOException("Disconnected");
            return Bitmap.createBitmap(pixels,WIDTH,STRIPS*ROWS,Bitmap.Config.ARGB_8888);
        }finally{pool.shutdownNow();}
    }
}
