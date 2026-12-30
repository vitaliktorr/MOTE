package dev.mobileterminal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** No Android dependencies: path and archive protections are host-testable. */
public final class ProjectStore {
    public static final int MAX_FILE=1024*1024;
    public static final long MAX_ARCHIVE=32L*1024*1024;
    private final File root;
    public ProjectStore(File root) throws IOException { this.root=root.getCanonicalFile();if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Cannot create project store"); }
    public static String name(String s) throws IOException { if(s==null||!s.matches("[a-zA-Z0-9а-яА-ЯёЁ][a-zA-Z0-9а-яА-ЯёЁ _.-]{0,47}")||s.endsWith(".")||s.endsWith(" "))throw new IOException("Name: 1–48 letters, numbers, space, _ . - / Имя: 1–48 букв и цифр");return s; }
    public File project(String n) throws IOException { File f=new File(root,name(n));if(Files.isSymbolicLink(f.toPath())||!f.getCanonicalFile().getParentFile().equals(root))throw new IOException("Unsafe project path");return f; }
    public File resolve(String n,String relative) throws IOException {
        if(relative==null||relative.isEmpty()||relative.contains("\\")||relative.indexOf('\0')>=0||relative.startsWith("/")||relative.contains(":"))throw new IOException("Unsafe file path");
        File base=project(n).getCanonicalFile(),f=new File(base,relative).getCanonicalFile();
        if(!f.toPath().startsWith(base.toPath())||f.equals(base)||f.toPath().startsWith(new File(base,".history").toPath()))throw new IOException("Unsafe file path");
        return f;
    }
    public List<String> projects(){String[] dirs=root.list((d,n)->new File(d,n).isDirectory()&&!n.startsWith("."));ArrayList<String> out=new ArrayList<>();if(dirs!=null)Collections.addAll(out,dirs);Collections.sort(out);return out;}
    public void create(String n) throws IOException {
        File dir=project(n);if(!dir.mkdir())throw new IOException("Project already exists / Проект уже существует");
        write(n,"README.md","# "+n+"\n\nIndependent project / Независимый проект\n");
        write(n,"main.sh","#!/bin/sh\nprintf 'Hello from Mobile Terminal!\\n'\n");
    }
    public List<String> files(String n) throws IOException { ArrayList<String> out=new ArrayList<>();collect(project(n),project(n),out,0);Collections.sort(out);return out; }
    private void collect(File base,File dir,List<String> out,int depth) throws IOException {
        if(depth>24||out.size()>1000)throw new IOException("Too many files");File[] children=dir.listFiles();if(children==null)return;
        for(File f:children){if(f.getName().equals(".history")||Files.isSymbolicLink(f.toPath()))continue;if(f.isDirectory())collect(base,f,out,depth+1);else if(f.isFile()){if(out.size()>=1000)throw new IOException("Too many files");out.add(base.toPath().relativize(f.toPath()).toString().replace('\\','/'));}}
    }
    public String read(String n,String path) throws IOException { return readText(resolve(n,path)); }
    private static String readText(File f) throws IOException { if(f.length()>MAX_FILE)throw new IOException("Editor limit: 1 MiB");byte[] bytes=Files.readAllBytes(f.toPath());if(bytes.length>MAX_FILE)throw new IOException("File too large");for(byte b:bytes)if(b==0)throw new IOException("Binary file / Двоичный файл");return StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString(); }
    private String historyPrefix(String n,String path) throws IOException {String relative=project(n).toPath().relativize(resolve(n,path).toPath()).toString().replace('\\','/');return UUID.nameUUIDFromBytes(relative.getBytes(StandardCharsets.UTF_8)).toString()+"-";}
    public List<String> versions(String n,String path) throws IOException {String prefix=historyPrefix(n,path);String[] names=new File(project(n),".history").list((d,s)->s.startsWith(prefix)&&s.endsWith(".bak"));ArrayList<String> out=new ArrayList<>();if(names!=null)Collections.addAll(out,names);out.sort(Collections.reverseOrder());return out;}
    public String version(String n,String path,String id) throws IOException {if(!versions(n,path).contains(id))throw new IOException("Unknown version");return readText(new File(project(n),".history/"+id));}
    public void write(String n,String path,String content) throws IOException {
        byte[] bytes=content.getBytes(StandardCharsets.UTF_8);if(bytes.length>MAX_FILE)throw new IOException("Editor limit: 1 MiB");File f=resolve(n,path);
        if(!f.getParentFile().isDirectory()&&!f.getParentFile().mkdirs())throw new IOException("Cannot create directory");
        if(f.isFile()){File h=new File(project(n),".history/"+historyPrefix(n,path)+System.currentTimeMillis()+"-"+UUID.randomUUID()+".bak");if(!h.getParentFile().isDirectory()&&!h.getParentFile().mkdirs())throw new IOException("Cannot create history");Files.copy(f.toPath(),h.toPath());File[] old=h.getParentFile().listFiles();if(old!=null&&old.length>30){Arrays.sort(old,Comparator.comparingLong(File::lastModified));for(int i=0;i<old.length-30;i++)Files.delete(old[i].toPath());}}
        File temp=File.createTempFile(".save-",".tmp",f.getParentFile());try{try(FileOutputStream out=new FileOutputStream(temp)){out.write(bytes);out.getFD().sync();}Files.move(temp.toPath(),f.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp.toPath());}
    }
    public void exportZip(String n,OutputStream output) throws IOException {
        try(ZipOutputStream z=new ZipOutputStream(output)){long total=0;for(String p:files(n)){File f=resolve(n,p);total+=f.length();if(total>MAX_ARCHIVE)throw new IOException("Export limit: 32 MiB");z.putNextEntry(new ZipEntry(p));Files.copy(f.toPath(),z);z.closeEntry();}}
    }
    public void importZip(String n,InputStream input) throws IOException {
        File target=project(n);if(target.exists())throw new IOException("Project already exists / Проект уже существует");
        ProjectStore importer=new ProjectStore(new File(root,".imports"));String staging="import-"+UUID.randomUUID();File stage=importer.project(staging);if(!stage.mkdir())throw new IOException("Cannot stage import");
        boolean done=false;try(ZipInputStream z=new ZipInputStream(input)){
            ZipEntry e;long total=0;int count=0;Set<String> paths=new HashSet<>();byte[] b=new byte[8192];
            while((e=z.getNextEntry())!=null){if(++count>1000)throw new IOException("Archive limit: 1000 entries");String p=e.getName();File f=importer.resolve(staging,p);String canonical=f.getCanonicalPath();if(!paths.add(canonical))throw new IOException("Duplicate ZIP entry");if(e.isDirectory()){if(!f.isDirectory()&&!f.mkdirs())throw new IOException("Cannot create directory");continue;}if(!f.getParentFile().isDirectory()&&!f.getParentFile().mkdirs())throw new IOException("Cannot create directory");try(OutputStream out=new FileOutputStream(f)){int len;while((len=z.read(b))!=-1){total+=len;if(total>MAX_ARCHIVE)throw new IOException("Import limit: 32 MiB");out.write(b,0,len);}}}
            if(count==0)throw new IOException("Empty ZIP");Files.move(stage.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);done=true;
        }finally{if(!done)deleteTree(stage);}
    }
    private static void deleteTree(File f) throws IOException { if(!Files.isSymbolicLink(f.toPath())&&f.isDirectory()){File[] files=f.listFiles();if(files!=null)for(File c:files)deleteTree(c);}Files.deleteIfExists(f.toPath()); }
}
