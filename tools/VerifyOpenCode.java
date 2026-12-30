import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Offline JDK 17 check of local npm archives against retained npm registry signatures. */
class VerifyOpenCode {
    // https://registry.npmjs.org/-/npm/v1/keys, SHA256:DhQ8wR5APBvFHLF/+Tc+AYvPOdTpcIDqOhxsBHRwC7U
    static final String KEY="MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEY6Ya7W++7aUPzvMTrezH6Ycx3c+HOKYCcNGybJZSCJq/fd7Qa8uuAKtdIkUQtQiEKERhAmE5lMMJhP8OkDOa2g==";
    static void check(String arch,String signature)throws Exception{
        String name="cli-linux-"+arch;
        Path path=Path.of("build/opencode-2.7.0",name+".tgz");
        MessageDigest sri=MessageDigest.getInstance("SHA-512"),archive=MessageDigest.getInstance("SHA-256"),elf=MessageDigest.getInstance("SHA-256");
        byte[] buffer=new byte[65536];
        try(InputStream in=Files.newInputStream(path)){
            int n;while((n=in.read(buffer))!=-1){sri.update(buffer,0,n);archive.update(buffer,0,n);}
        }
        String message="@opencode/"+name+"@2.7.0:sha512-"+Base64.getEncoder().encodeToString(sri.digest());
        Signature verifier=Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(KEY))));
        verifier.update(message.getBytes(StandardCharsets.US_ASCII));
        if(!verifier.verify(Base64.getDecoder().decode(signature)))throw new IOException("Invalid registry signature: "+name);
        try(DataInputStream in=new DataInputStream(new GZIPInputStream(Files.newInputStream(path)))){
            in.readFully(buffer,0,1536);
            if(!new String(buffer,1024,20,StandardCharsets.US_ASCII).equals("package/bin/opencode"))throw new IOException("Unexpected tar layout");
            int size=Integer.parseInt(new String(buffer,1024+124,12,StandardCharsets.US_ASCII).trim(),8);
            for(int left=size;left>0;){int n=Math.min(left,buffer.length);in.readFully(buffer,0,n);elf.update(buffer,0,n);left-=n;}
        }
        String store=Files.readString(Path.of("app/src/main/java/dev/mobileterminal/OpenCodeStore.java"));
        for(MessageDigest hash:List.of(archive,elf))if(!store.contains(HexFormat.of().formatHex(hash.digest())))throw new IOException("Missing app pin: "+name);
        System.out.println("PASS: npm registry signature, archive and ELF pins: "+message);
    }
    public static void main(String[] args)throws Exception{
        check("x64-baseline","MEQCHxH7mBQSpg1n/w1DT6F0+l95wKYIqkY3KM13+qwVIWwCIQDxXS2Lnk9GqR4Ob0yhS0ehEiraKJ3sl0Wd/YtCSuHZ1g==");
        check("arm64","MEYCIQD/5Ghp01UbOVvxES3LZ+ZLRO49kujDk19GONoyNURFNQIhAL7kJkdn8cguGOgQOUgDe+xm2KdHsbtv/Pvp41v4dI1f");
    }
}
