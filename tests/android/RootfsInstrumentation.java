package dev.mobileterminal.tests;

import android.app.*;
import android.os.Bundle;
import dev.mobileterminal.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** Isolated real Android filesystem tests. Optional explicit official rootfs download; no guest execution. */
public class RootfsInstrumentation extends Instrumentation {
    private boolean download;private int checks;private File work;private int number;
    @Override public void onCreate(Bundle args){super.onCreate(args);download=args!=null&&"true".equals(args.getString("download"));start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            work=new File(getTargetContext().getCacheDir(),"rootfs-test-"+UUID.randomUUID());if(!work.mkdir())throw new IOException("Test directory");
            tests();
            if(download){official(RootfsCatalog.forAbi("x86_64"));official(RootfsCatalog.forAbi("arm64-v8a"));}
            remove(work.toPath());
            result.putString("stream","PASS: "+checks+" real Android rootfs checks"+(download?" (including official HTTPS download and extraction)":" (synthetic archives; no network)")+"\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable e){
            try{if(work!=null)remove(work.toPath());}catch(Exception cleanup){e.addSuppressed(cleanup);}
            result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);
        }
    }
    private void check(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
    private interface IO { void run()throws Exception; }
    private void reject(IO action,String label)throws Exception{
        boolean rejected=false;try{action.run();}catch(IOException expected){rejected=true;}check(rejected,label);
    }
    private void tests()throws Exception{
        check(RootfsCatalog.forAbi("arm64-v8a").architecture.equals("arm64"),"ARM64 image");
        check(RootfsCatalog.forAbi("x86_64").architecture.equals("amd64"),"Emulator image");
        reject(()->RootfsCatalog.forAbi("armeabi-v7a"),"Reject unsupported ABI");
        File marker=new File(work,"outside-marker");Files.write(marker.toPath(),"safe".getBytes(StandardCharsets.UTF_8));
        for(String path:new String[]{"../outside-marker","/absolute","a/../../escape","a\\escape","C:/escape","a/../b"})bad(path,'0',"",0,"Reject path "+path);
        for(String target:new String[]{"../../outside-marker","../../../outside-marker","C:/outside-marker","..\\outside-marker"})bad("dir/link",'2',target,0,"Reject link "+target);
        bad("dev/node",'3',"",0,"Reject character device");bad("pipe",'6',"",0,"Reject FIFO");
        bad("huge",'0',"",97L*1024*1024,"Per-file limit");
        bad("hard",'1',"../outside-marker",0,"Reject hardlink traversal");
        bad("hard",'1',"missing",0,"Reject missing hardlink target");
        byte[] h=header("ok",'0',"",0);h[0]^=1;
        rejectArchive(h,"Header checksum checked");
        rejectArchive(new byte[512],"Require two tar zero blocks");
        File empty=archive(new byte[1024]);File existing=dest();existing.mkdir();
        File keep=new File(existing,"keep");Files.write(keep.toPath(),new byte[]{7});
        reject(()->RootfsArchive.extract(empty,existing),"Do not overwrite existing tree");check(Files.readAllBytes(keep.toPath())[0]==7,"Existing tree preserved");
        ByteArrayOutputStream tar=new ByteArrayOutputStream();
        add(tar,"./",'5',"",new byte[0]);add(tar,"usr/bin",'5',"",new byte[0]);
        add(tar,"usr/bin/example",'0',"","hello Привет".getBytes(StandardCharsets.UTF_8));
        add(tar,"bin",'2',"usr/bin",new byte[0]);add(tar,"absolute",'2',"/usr/bin/example",new byte[0]);
        add(tar,"usr/bin/relative",'2',"example",new byte[0]);add(tar,"hard",'1',"usr/bin/example",new byte[0]);tar.write(new byte[1024]);
        File root=dest();RootfsArchive.extract(archive(tar.toByteArray()),root);
        check(new String(Files.readAllBytes(new File(root,"bin/example").toPath()),StandardCharsets.UTF_8).equals("hello Привет"),"UTF-8 and usrmerge symlink");
        Path abs=new File(root,"absolute").toPath();check(!Files.readSymbolicLink(abs).isAbsolute(),"Absolute guest symlink rewritten inside rootfs");
        check(new String(Files.readAllBytes(abs),StandardCharsets.UTF_8).equals("hello Привет"),"Rewritten symlink resolves");
        check(Arrays.equals(Files.readAllBytes(new File(root,"hard").toPath()),Files.readAllBytes(new File(root,"usr/bin/example").toPath())),"Archive hardlink materialized as regular file");
        check(Files.isExecutable(new File(root,"usr/bin/example").toPath()),"Executable permission retained");
        // A file under a deferred symlink must never write through that symlink.
        tar=new ByteArrayOutputStream();add(tar,"jump",'2',"/",new byte[0]);add(tar,"jump/payload",'0',"",new byte[]{1});tar.write(new byte[1024]);
        rejectArchive(tar.toByteArray(),"Reject write-through-link archive");
        tar=new ByteArrayOutputStream();add(tar,"duplicate",'0',"",new byte[0]);add(tar,"duplicate",'0',"",new byte[0]);tar.write(new byte[1024]);
        rejectArchive(tar.toByteArray(),"Reject duplicate paths");
        // PAX paths are validated too; timestamps do not become executable configuration.
        tar=new ByteArrayOutputStream();add(tar,"pax",'x',"",pax("path","../outside-marker"));add(tar,"safe",'0',"",new byte[0]);tar.write(new byte[1024]);
        rejectArchive(tar.toByteArray(),"Reject PAX traversal");
        tar=new ByteArrayOutputStream();add(tar,"pax",'x',"",pax("path","usr/длинный-путь"));add(tar,"fallback",'0',"",new byte[]{9});tar.write(new byte[1024]);
        root=dest();RootfsArchive.extract(archive(tar.toByteArray()),root);check(Files.readAllBytes(new File(root,"usr/длинный-путь").toPath())[0]==9,"PAX UTF-8 path");
        File invalid=archive(new byte[1024]);RootfsCatalog.Image image=RootfsCatalog.forAbi("x86_64");
        reject(()->RootfsStore.verify(invalid,image),"Pinned SHA-256 rejects other archives");
        reject(()->RootfsStore.install(work,image,invalid),"Installer rejects before extraction");
        check(!new File(work,"runtime").exists(),"Bad hash creates no runtime");
        check(new String(Files.readAllBytes(marker.toPath()),StandardCharsets.UTF_8).equals("safe"),"Outside marker untouched");
        File fakeFiles=new File(work,"symlink-files");fakeFiles.mkdir();Files.createSymbolicLink(new File(fakeFiles,"runtime").toPath(),work.toPath());
        reject(()->RootfsStore.runtime(fakeFiles),"Refuse runtime symlink");
    }
    private void official(RootfsCatalog.Image image)throws Exception{
        // Extract both architectures on Android; deliberately never execute either guest shell.
        File files=new File(work,"isolated-files-"+image.architecture);files.mkdir();
        File projects=new File(files,"projects");projects.mkdir();File project=new File(projects,"keep.txt");Files.write(project.toPath(),new byte[]{42});
        File config=new File(files,"config.json");Files.write(config.toPath(),"preserve".getBytes(StandardCharsets.UTF_8));
        try{RootfsDownload.fetch(files,image,(done,total)->{if(done>1024*1024)Thread.currentThread().interrupt();});throw new AssertionError("Missing interruption");}catch(InterruptedIOException expected){checks++;}finally{Thread.interrupted();}
        File partial=new File(files,"runtime/downloads/"+image.filename+".part");check(partial.length()>0,"Partial download retained");
        File archive=RootfsDownload.fetch(files,image,(done,total)->{});check(archive.length()>1024*1024&&!partial.exists(),"Resumed or restarted official HTTPS download");
        RootfsStore.verify(archive,image);checks++;
        File root=RootfsStore.install(files,image,archive);check(RootfsStore.prepared(files,image),"Published rootfs receipt");
        check(new File(root,"bin/sh").isFile(),"Official guest shell exists (not executed)");
        check(new File(root,"etc/os-release").isFile(),"Official os-release symlink resolves");
        check(Files.isExecutable(new File(root,"usr/bin/dash").toPath()),"Official shell executable mode");
        byte[] elf=new byte[20];try(InputStream in=new FileInputStream(new File(root,"usr/bin/dash"))){if(in.read(elf)!=elf.length)throw new IOException("ELF header");}
        check(elf[0]==0x7f&&elf[1]=='E'&&elf[2]=='L'&&elf[3]=='F'&&(elf[18]&255)==(image.architecture.equals("arm64")?183:62),"Official ELF architecture: "+image.architecture);
        check(new String(Files.readAllBytes(new File(root,"etc/os-release").toPath()),StandardCharsets.UTF_8).contains("Debian"),"Real Debian metadata");
        reject(()->RootfsStore.install(files,image,archive),"Prepared rootfs cannot be overwritten");
        check(RootfsDownload.fetch(files,image,(done,total)->{throw new AssertionError("Verified cache should not download");}).equals(archive),"Verified archive cache reused");
        check(Files.readAllBytes(project.toPath())[0]==42,"Project preserved");
        check(new String(Files.readAllBytes(config.toPath()),StandardCharsets.UTF_8).equals("preserve"),"Configuration preserved");
        File[] stages=RootfsStore.runtime(files).listFiles((d,name)->name.startsWith(".rootfs-stage-"));check(stages!=null&&stages.length==0,"No staging remains after success");
        byte[] bytes=Files.readAllBytes(archive.toPath());bytes[bytes.length/2]^=1;Files.write(archive.toPath(),bytes);
        reject(()->RootfsDownload.fetch(files,image,(done,total)->{}),"Corrupt cache refused");
        check(!archive.exists(),"Corrupt cache removed for explicit retry");
        check(RootfsStore.prepared(files,image),"Corrupt download cannot affect prepared rootfs");
        File orphan=new File(files,"runtime/.rootfs-stage-"+java.util.UUID.randomUUID());orphan.mkdir();Files.createSymbolicLink(new File(orphan,"link").toPath(),projects.toPath());
        Class<?> clazz=RootfsStore.class;
        for(String op:new String[]{"clean","removePrepared"}){java.lang.reflect.Method method=clazz.getDeclaredMethod(op,File.class,RootfsCatalog.Image.class);method.setAccessible(true);method.invoke(null,files,image);}
        check(!orphan.exists()&&!root.exists(),"Guest and staged files removed");
        check(Files.readAllBytes(project.toPath())[0]==42&&config.exists(),"Removal preserves project/config through link");
    }
    private File dest(){return new File(work,"dest-"+(++number));}
    private void bad(String name,int type,String link,long size,String label)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(header(name,type,link,size));out.write(new byte[1024]);rejectArchive(out.toByteArray(),label);
    }
    private void rejectArchive(byte[] tar,String label)throws Exception{File archive=archive(tar),root=dest();reject(()->RootfsArchive.extract(archive,root),label);}
    private File archive(byte[] tar)throws IOException{
        File file=new File(work,"test-"+(++number)+".tar.gz");try(GZIPOutputStream out=new GZIPOutputStream(new FileOutputStream(file))){out.write(tar);}return file;
    }
    private static byte[] header(String name,int type,String link,long size){
        byte[] h=new byte[512];put(h,0,name);put(h,100,"0000755");put(h,124,String.format(Locale.ROOT,"%011o",size));h[156]=(byte)type;put(h,157,link);put(h,257,"ustar");
        Arrays.fill(h,148,156,(byte)' ');long sum=0;for(byte b:h)sum+=b&255;put(h,148,String.format(Locale.ROOT,"%06o",sum));h[154]=0;h[155]=' ';return h;
    }
    private static void put(byte[] bytes,int offset,String value){byte[] b=value.getBytes(StandardCharsets.UTF_8);System.arraycopy(b,0,bytes,offset,b.length);}
    private static void add(ByteArrayOutputStream out,String name,int type,String link,byte[] data)throws IOException{
        out.write(header(name,type,link,data.length));out.write(data);out.write(new byte[(512-data.length%512)%512]);
    }
    private static byte[] pax(String key,String value){
        String body=" "+key+"="+value+"\n";int n=body.getBytes(StandardCharsets.UTF_8).length+1;
        while(true){byte[] result=(n+body).getBytes(StandardCharsets.UTF_8);if(result.length==n)return result;n=result.length;}
    }
    private static void remove(Path root)throws IOException{
        if(!Files.exists(root,LinkOption.NOFOLLOW_LINKS))return;
        Files.walkFileTree(root,new SimpleFileVisitor<Path>(){
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs)throws IOException{Files.delete(file);return FileVisitResult.CONTINUE;}
            @Override public FileVisitResult postVisitDirectory(Path dir,IOException e)throws IOException{if(e!=null)throw e;Files.delete(dir);return FileVisitResult.CONTINUE;}
        });
    }
}
