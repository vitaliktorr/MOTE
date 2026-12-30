package dev.mobileterminal;

import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import javax.net.ssl.*;

/** The invitation pins the Android Keystore certificate and carries a fresh session secret. */
final class LanTls {
    static String code(byte[] bytes){return Base64.encodeToString(bytes,Base64.NO_WRAP|Base64.NO_PADDING|Base64.URL_SAFE);}
    static String pin(X509Certificate certificate)throws Exception{return code(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));}
    static InetAddress local(String address)throws Exception{
        if(!address.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))throw new IOException("IPv4");
        byte[] bytes=new byte[4];int i=0;for(String s:address.split("\\.")){int v=Integer.parseInt(s);if(v>255)throw new IOException("IPv4");bytes[i++]=(byte)v;}
        InetAddress ip=InetAddress.getByAddress(bytes);if(!ip.isSiteLocalAddress()&&!ip.isLoopbackAddress())throw new IOException("LAN IPv4");return ip;
    }
    final SSLServerSocket server;
    final String prefix;
    static String secret(){byte[] random=new byte[18];new SecureRandom().nextBytes(random);return code(random);}
    LanTls(String ip,int port)throws Exception{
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
        prefix=ip+"/"+pin(cert)+"/";
        server=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket(port,5,bind);
        server.setEnabledProtocols(new String[]{"TLSv1.2"});
    }
    static void validate(String[] parts)throws IOException{
        if(parts.length!=3||!parts[1].matches("[a-zA-Z0-9_-]{43}")||!parts[2].matches("[a-zA-Z0-9_-]{24}"))throw new IOException("Invitation");
    }
    static SSLSocket client(String[] parts,int port)throws Exception{
        validate(parts);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{throw new java.security.cert.CertificateException();}
            public void checkServerTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{
                try{if(c.length>0&&parts[1].equals(pin(c[0])))return;}catch(Exception ignored){}throw new java.security.cert.CertificateException("Pin mismatch");
            }
        }},null);
        SSLSocket socket=(SSLSocket)tls.getSocketFactory().createSocket();
        try{socket.connect(new InetSocketAddress(local(parts[0]),port),7000);return socket;}
        catch(Exception e){socket.close();throw e;}
    }
}
