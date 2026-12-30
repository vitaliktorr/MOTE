package dev.mobileterminal;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import java.io.*;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Explicit launch-time DNS snapshot. No watchers, public-DNS fallback or background work.
 * Guest glibc does not use Android's resolver API. Private DNS/VPN policy may differ;
 * PRoot/network access is not a sandbox or an Android Private DNS implementation.
 */
public final class GuestNetwork {
    private GuestNetwork(){}
    public static int configure(Context context,File root)throws IOException{
        ConnectivityManager manager=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network network=manager==null?null:manager.getActiveNetwork();
        LinkProperties properties=network==null?null:manager.getLinkProperties(network);
        StringBuilder config=new StringBuilder("# MOTE: DNS snapshot from Android active network\n");int count=0;
        if(properties!=null)for(InetAddress server:properties.getDnsServers()){
            if(server.isAnyLocalAddress()||server.isLoopbackAddress())continue;
            config.append("nameserver ").append(server.getHostAddress()).append('\n');if(++count==3)break;
        }
        if(count==0)config.append("# No usable DNS servers; no public fallback configured\n");
        Path canonical=root.getCanonicalFile().toPath(),etc=canonical.resolve("etc"),resolver=etc.resolve("resolv.conf");
        if(Files.isSymbolicLink(root.toPath())||!Files.isDirectory(etc,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(resolver))
            throw new IOException("Expected real rootfs/etc/resolv.conf location");
        Path stage=Files.createTempFile(etc,".mote-resolver-",".tmp");
        try{
            Files.write(stage,config.toString().getBytes(StandardCharsets.US_ASCII));
            Files.move(stage,resolver,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(stage);}
        return count;
    }
}
