package dev.mobileterminal;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class ProjectStoreTest {
    private static int checks;
    private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    interface Work{void run()throws Exception;}
    private static void rejects(Work w,String message)throws Exception{boolean rejected=false;try{w.run();}catch(IOException expected){rejected=true;}check(rejected,message);}
    private static byte[] zip(String path,byte[] data)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(b)){z.putNextEntry(new ZipEntry(path));z.write(data);z.closeEntry();}return b.toByteArray();}
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("mobileterminal-test-");
        try{
            ProjectStore s=new ProjectStore(temp.toFile());s.create("Test");check(s.projects().equals(Arrays.asList("Test")),"list projects");
            check(s.files("Test").equals(Arrays.asList("README.md","main.sh")),"template files");
            s.write("Test","src/hello.txt","Привет\nHello");check(s.read("Test","src/hello.txt").equals("Привет\nHello"),"UTF-8 round trip");
            s.write("Test","src/hello.txt","new");check(new File(s.project("Test"),".history").list().length==1,"previous version retained");
            check(!s.files("Test").toString().contains(".history"),"history excluded");
            check(s.version("Test","src/hello.txt",s.versions("Test","src/hello.txt").get(0)).equals("Привет\nHello"),"read previous version");
            rejects(()->s.resolve("Test","foo/../.history/a"),"normalized reserved history");
            rejects(()->s.version("Test","README.md",s.versions("Test","src/hello.txt").get(0)),"history scoped to file");
            rejects(()->s.create("../escape"),"project traversal");rejects(()->s.resolve("Test","../outside"),"file traversal");rejects(()->s.resolve("Test","/etc/passwd"),"absolute path");rejects(()->s.resolve("Test","C:/foo"),"drive path");rejects(()->s.resolve("Test","..\\outside"),"backslash traversal");rejects(()->s.resolve("Test",".history/a"),"reserved history");
            ByteArrayOutputStream out=new ByteArrayOutputStream();s.exportZip("Test",out);s.importZip("Restored",new ByteArrayInputStream(out.toByteArray()));check(s.read("Restored","src/hello.txt").equals("new"),"ZIP round trip");
            rejects(()->s.importZip("Restored",new ByteArrayInputStream(out.toByteArray())),"no overwrite");
            rejects(()->s.importZip("Evil",new ByteArrayInputStream(zip("../outside",new byte[]{1}))),"zip slip");check(!s.project("Evil").exists(),"failed import not published");
            rejects(()->s.importZip("Empty",new ByteArrayInputStream(new byte[0])),"empty import rejected");
            byte[] big=new byte[(int)ProjectStore.MAX_ARCHIVE+1];rejects(()->s.importZip("Bomb",new ByteArrayInputStream(zip("huge",big))),"expanded size cap");
            rejects(()->s.write("Test","large.txt",new String(new char[ProjectStore.MAX_FILE+1]).replace('\0','x')),"editor write limit");
            for(int i=0;i<36;i++)s.write("Test","rolling.txt","v"+i);check(new File(s.project("Test"),".history").list().length<=30,"bounded history");
            check(s.projects().size()==2,"staging cleanup");
            Checkpoint cp=new Checkpoint(new File(temp.toFile(),".app"),s,"Test");cp.save();check(cp.changes().isEmpty(),"no changes");
            s.write("Test","src/hello.txt","after");s.write("Test","added.txt","new");Files.delete(s.resolve("Test","main.sh").toPath());
            String changes=cp.changes();check(changes.contains("~ src/hello.txt")&&changes.contains("+ added.txt")&&changes.contains("− main.sh"),"snapshot changes");
            rejects(()->cp.restore("Test"),"snapshot never overwrites");cp.restore("Before");
            check(s.read("Before","src/hello.txt").equals("new")&&s.read("Test","src/hello.txt").equals("after"),"side by side");
            System.out.println("PASS: "+checks+" project store checks");
        }finally{try(java.util.stream.Stream<Path> paths=Files.walk(temp)){for(Path p:(Iterable<Path>)paths.sorted(Comparator.reverseOrder())::iterator)Files.deleteIfExists(p);}}
    }
}
