package dev.mobileterminal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;

/** Rootfs preparation only. Never launches a guest or touches projects/configuration. */
public final class RootfsStore {
    public static final long MAX_ARCHIVE=128L*1024*1024;
    private static final String MARKER=".mobileterminal-rootfs";
    private RootfsStore(){}
    public static File runtime(File files)throws IOException{
        Path base=files.toPath().toAbsolutePath().normalize();
        Path dir=base.resolve("runtime");
        if(Files.isSymbolicLink(dir))throw new IOException("Runtime directory must not be a symlink");
        Files.createDirectories(dir);return dir.toFile();
    }
    public static File directory(File files,RootfsCatalog.Image image)throws IOException{return new File(runtime(files),image.directory());}
    private static String receipt(RootfsCatalog.Image image){return "rootfs-only-v1\n"+image.filename+"\n"+image.sha256+"\n";}
    public static boolean prepared(File files,RootfsCatalog.Image image)throws IOException{
        File root=directory(files,image);Path marker=new File(root,MARKER).toPath();
        if(Files.isSymbolicLink(root.toPath())||!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||Files.size(marker)>512)return false;
        return receipt(image).equals(new String(Files.readAllBytes(marker),StandardCharsets.UTF_8));
    }
    public static void verify(File archive,RootfsCatalog.Image image)throws IOException{
        if(!Files.isRegularFile(archive.toPath(),LinkOption.NOFOLLOW_LINKS)||archive.length()==0||archive.length()>MAX_ARCHIVE)throw new IOException("Invalid rootfs archive size/type");
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IOException(e);}
        long total=0;byte[] buffer=new byte[65536];
        try(InputStream in=new FileInputStream(archive)){
            int n;while((n=in.read(buffer))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Rootfs preparation interrupted");
                if((total+=n)>MAX_ARCHIVE)throw new IOException("Rootfs download limit");digest.update(buffer,0,n);
            }
        }
        StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        if(!hex.toString().equals(image.sha256))throw new IOException("Rootfs SHA-256 mismatch; nothing installed");
    }
    public static synchronized File install(File files,RootfsCatalog.Image image,File archive)throws IOException{
        // Verification precedes extraction; no scripts or binaries from the archive are executed.
        verify(archive,image);
        File runtime=runtime(files),destination=directory(files,image);
        if(Files.exists(destination.toPath(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Rootfs destination already exists; it will not be overwritten");
        if(runtime.getUsableSpace()<512L*1024*1024)throw new IOException("At least 512 MiB free space is required");
        File stage=new File(runtime,".rootfs-stage-"+java.util.UUID.randomUUID());
        try{
            RootfsArchive.extract(archive,stage);
            validate(stage,image);
            Files.write(new File(stage,MARKER).toPath(),receipt(image).getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            // Same filesystem, no published partially extracted rootfs.
            Files.move(stage.toPath(),destination.toPath(),StandardCopyOption.ATOMIC_MOVE);
            return destination;
        }catch(IOException|RuntimeException e){
            try{deleteTree(stage.toPath());}catch(IOException cleanup){e.addSuppressed(cleanup);}throw e;
        }
    }
    private static void validate(File root,RootfsCatalog.Image image)throws IOException{
        File shell=new File(root,"bin/dash"),env=new File(root,"usr/bin/env"),release=new File(root,"etc/os-release");
        if(!shell.isFile()||!shell.canExecute()||!env.isFile()||!env.canExecute()||!release.isFile()||release.length()>4096)
            throw new IOException("Expected Debian shell/env/os-release missing");
        String metadata=new String(Files.readAllBytes(release.toPath()),StandardCharsets.UTF_8);
        if(!metadata.contains("\nID=debian\n")||!metadata.contains("VERSION_CODENAME=bookworm"))throw new IOException("Unexpected distribution metadata");
        byte[] header=new byte[20];
        try(DataInputStream in=new DataInputStream(new FileInputStream(shell))){in.readFully(header);}
        int machine=image.architecture.equals("arm64")?183:62;
        if(header[0]!=127||header[1]!='E'||header[2]!='L'||header[3]!='F'||header[4]!=2||header[5]!=1||(header[18]&255)!=machine||header[19]!=0)
            throw new IOException("Unexpected Debian shell ELF architecture");
    }
    static synchronized void removePrepared(File files,RootfsCatalog.Image image)throws IOException{
        if(!prepared(files,image))throw new IOException("Unknown Debian directory");
        Path root=directory(files,image).toPath(),stage=root.resolveSibling(".removed-"+java.util.UUID.randomUUID());
        Files.move(root,stage,StandardCopyOption.ATOMIC_MOVE);deleteTree(stage);
    }
    static synchronized void clean(File files,RootfsCatalog.Image image)throws IOException{
        Path runtime=runtime(files).toPath(),downloads=runtime.resolve("downloads");
        if(Files.isDirectory(downloads,LinkOption.NOFOLLOW_LINKS)){
            Files.deleteIfExists(downloads.resolve(image.filename));Files.deleteIfExists(downloads.resolve(image.filename+".part"));
            try(DirectoryStream<Path> entries=Files.newDirectoryStream(downloads,".rootfs-download-*.part")){for(Path path:entries)Files.deleteIfExists(path);}
        }
        try(DirectoryStream<Path> entries=Files.newDirectoryStream(runtime)){
            for(Path path:entries)if(path.getFileName().toString().matches("\\.(rootfs-stage|removed)-[0-9a-f-]{36}"))deleteTree(path);
        }
    }
    static void deleteTree(Path root)throws IOException{
        if(!Files.exists(root,LinkOption.NOFOLLOW_LINKS))return;
        // walkFileTree does NOT follow symlinks. Never recurse through guest links into Android data.
        Files.walkFileTree(root,new SimpleFileVisitor<Path>(){
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs)throws IOException{Files.delete(file);return FileVisitResult.CONTINUE;}
            @Override public FileVisitResult postVisitDirectory(Path dir,IOException error)throws IOException{if(error!=null)throw error;Files.delete(dir);return FileVisitResult.CONTINUE;}
        });
    }
}
