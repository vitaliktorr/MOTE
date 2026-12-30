package dev.mobileterminal;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** A bounded tree of relative directories and ordinary files. No executable metadata or links. */
final class ShareFiles {
    static final int LIMIT=32*1024*1024;
    private static final int MAX_ENTRIES=1000;
    static void check(boolean ok)throws IOException{if(!ok)throw new IOException("Invalid or oversized transfer");}
    static void path(String value)throws IOException{
        check(value!=null&&!value.isEmpty()&&value.length()<=1024);
        String[] parts=value.split("/",-1);check(parts.length<=24);
        for(String part:parts)check(!part.isEmpty()&&!part.startsWith(".")&&!part.endsWith(".")&&!part.endsWith(" ")
            &&!part.matches("(?s).*[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}:\\\\].*")&&part.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=255);
    }
    static Path source(ProjectStore store,String project,String relative,boolean file)throws IOException{
        Path root=store.project(project).toPath(),item=root;
        if(!relative.isEmpty()){
            path(relative);
            for(String part:relative.split("/")){item=item.resolve(part);check(!Files.isSymbolicLink(item));}
        }
        check(file?Files.isRegularFile(item,NOFOLLOW_LINKS):Files.isDirectory(item,NOFOLLOW_LINKS));return item;
    }
    static void copy(InputStream in,OutputStream out,long count)throws IOException{
        check(count>=0&&count<=LIMIT+4*1024*1024);byte[] buf=new byte[16384];
        while(count>0){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int n=in.read(buf,0,(int)Math.min(count,buf.length));if(n<0)throw new EOFException();
            out.write(buf,0,n);count-=n;
        }
    }
    private int entries;
    private long bytes;
    void packProjects(ProjectStore store,List<String> names,byte[] config,OutputStream stream)throws IOException{
        DataOutputStream out=new DataOutputStream(stream);
        if(config!=null){out.writeUTF("@prefs.json");out.writeInt(config.length);out.write(config);entries++;bytes=config.length;}
        for(String name:names){Path dir=source(store,name,"",false);write(dir.getParent(),dir,out);}
        check(entries>0);out.writeUTF("");out.flush();
    }
    void pack(Path source,boolean file,OutputStream stream)throws IOException{
        DataOutputStream out=new DataOutputStream(stream);
        if(file)write(source.getParent(),source,out);else directory(source,source,out);
        check(!file||entries==1);out.writeUTF("");out.flush();
    }
    private void directory(Path root,Path dir,DataOutputStream out)throws IOException{
        try(DirectoryStream<Path> children=Files.newDirectoryStream(dir)){
            for(Path child:children){
                if(child.getFileName().toString().startsWith(".")||Files.isSymbolicLink(child))continue;
                write(root,child,out);
            }
        }
    }
    private void write(Path root,Path item,DataOutputStream out)throws IOException{
        check(++entries<=MAX_ENTRIES);String name=root.relativize(item).toString().replace(File.separatorChar,'/');path(name);
        out.writeUTF(name);
        if(Files.isDirectory(item,NOFOLLOW_LINKS)){out.writeInt(-1);directory(root,item,out);return;}
        String leaf=item.getFileName().toString().toLowerCase(Locale.ROOT);
        check(!leaf.matches(".*\\.(key|jks|keystore|p12|pem)|activation\\.bin|mote-opencode\\.json|id_rsa|id_ed25519"));
        check(Files.isRegularFile(item,NOFOLLOW_LINKS));long length=Files.size(item);
        check(length<=LIMIT&&(bytes+=length)<=LIMIT);out.writeInt((int)length);
        try(InputStream in=Files.newInputStream(item,NOFOLLOW_LINKS)){copy(in,out,length);check(in.read()==-1);}
    }
    static String unpack(File projects,InputStream stream,String title,boolean single,boolean web)throws IOException{
        check(!Files.isSymbolicLink(projects.toPath()));ProjectStore store=new ProjectStore(projects);
        Path stage=Files.createTempDirectory(projects.toPath(),".incoming-");
        try{
            DataInputStream in=new DataInputStream(stream);int entries=0;long total=0;
            for(String name;!(name=in.readUTF()).isEmpty();){
                path(name);check(++entries<=MAX_ENTRIES);
                int size=in.readInt();check(size>=-1&&size<=LIMIT);
                if(single)check(entries==1&&size>=0&&name.equals(title)&&!name.contains("/"));
                Path target=stage.resolve(name);
                // Parents must have been created as explicit, previously validated directories.
                check(target.normalize().startsWith(stage)&&Files.isDirectory(target.getParent(),NOFOLLOW_LINKS));
                if(size==-1)Files.createDirectory(target);
                else{
                    check((total+=size)<=LIMIT);
                    try(OutputStream out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){copy(in,out,size);}
                }
            }
            check((!single||entries==1)&&in.read()==-1);
            if(web){Path index=stage.resolve("index.html");check(Files.isRegularFile(index,NOFOLLOW_LINKS)&&Files.size(index)<=ProjectStore.MAX_FILE);}
            return publish(store,stage,title,single);
        }finally{if(Files.exists(stage,NOFOLLOW_LINKS))delete(stage);}
    }
    static String publish(ProjectStore store,Path stage,String title,boolean single)throws IOException{
            String base;
            try{base=ProjectStore.name(title);}catch(IOException invalid){base=single?"Received file":"Received folder";}
            synchronized(ShareFiles.class){
                for(int i=1;i<=1000;i++){
                    String suffix=i==1?"":" - "+i;
                    String candidate=base.substring(0,Math.min(base.length(),48-suffix.length()))+suffix;
                    Path target=store.project(candidate).toPath();if(Files.exists(target,NOFOLLOW_LINKS))continue;
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    Files.move(stage,target);return candidate;
                }
            }
            throw new IOException("Too many copies");
    }
    static void delete(Path item)throws IOException{
        if(Files.isDirectory(item,NOFOLLOW_LINKS))try(DirectoryStream<Path> children=Files.newDirectoryStream(item)){
            for(Path child:children)delete(child);
        }
        Files.deleteIfExists(item);
    }
}
