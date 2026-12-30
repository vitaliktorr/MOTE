package dev.mobileterminal;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** One bounded snapshot per project, outside the guest's /projects bind. Restore into a new name. */
final class Checkpoint {
    private final ProjectStore store;private final String name;private final Path file;
    Checkpoint(File files,ProjectStore store,String project)throws IOException{
        this.store=store;name=ProjectStore.name(project);Path dir=new File(files,"checkpoints").toPath();
        if(Files.isSymbolicLink(dir))throw new IOException("Checkpoint directory");Files.createDirectories(dir);file=dir.resolve(name+".zip");
    }
    void save()throws IOException{
        if(store.files(name).isEmpty())throw new IOException("Empty project");
        Path temp=Files.createTempFile(file.getParent(),"checkpoint-",".tmp");
        try{store.exportZip(name,Files.newOutputStream(temp));Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
    }
    private InputStream archive()throws IOException{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("No snapshot / Нет снимка");return Files.newInputStream(file);
    }
    void restore(String target)throws IOException{try(InputStream in=archive()){store.importZip(target,in);}}
    String changes()throws IOException{
        Set<String> current=new TreeSet<>(store.files(name));StringBuilder changes=new StringBuilder();
        try(ZipInputStream z=new ZipInputStream(archive())){
            ZipEntry e;long total=0;byte[] buf=new byte[8192];
            while((e=z.getNextEntry())!=null){String path=e.getName();boolean exists=current.remove(path);boolean same=exists;
                try(InputStream in=exists?new BufferedInputStream(new FileInputStream(store.resolve(name,path))):null){
                    int n;while((n=z.read(buf))!=-1){if((total+=n)>ProjectStore.MAX_ARCHIVE)throw new IOException("Limit");for(int j=0;same&&j<n;j++)same=in.read()==(buf[j]&255);}
                    if(!same||in.read()!=-1)changes.append(exists?"~ ":"− ").append(path).append('\n');
                }
            }
        }
        for(String path:current)changes.append("+ ").append(path).append('\n');return changes.toString();
    }
}
