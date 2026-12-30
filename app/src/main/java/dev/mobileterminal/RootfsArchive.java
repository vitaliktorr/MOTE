package dev.mobileterminal;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermission;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Bounded tar.gz extraction into a NEW private staging directory, never over an existing tree.
 * No external tar, root, owners, special devices, xattrs or setuid bits. Links are created last.
 */
public final class RootfsArchive {
    private static final long MAX_STREAM=512L*1024*1024,MAX_FILES=384L*1024*1024,MAX_FILE=96L*1024*1024;
    private static final int MAX_ENTRIES=30000,MAX_METADATA=65536;
    private RootfsArchive(){}
    private static final class Link {
        final Path path,target;final boolean symbolic;
        Link(Path path,Path target,boolean symbolic){this.path=path;this.target=target;this.symbolic=symbolic;}
    }
    private static final class Bounded extends FilterInputStream {
        long count;
        Bounded(InputStream in){super(in);}
        public int read(byte[] b,int off,int len)throws IOException{
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Rootfs preparation interrupted");
            int n=super.read(b,off,len);if(n>0&&(count+=n)>MAX_STREAM)throw new IOException("Rootfs stream limit");return n;
        }
        public int read()throws IOException{byte[] b=new byte[1];return read(b,0,1)<0?-1:b[0]&255;}
    }
    public static void extract(File archive,File destination)throws IOException{
        Path root=destination.toPath().toAbsolutePath().normalize();
        Files.createDirectory(root); // Must be absent; do not touch a caller's pre-existing directory.
        List<Link> links=new ArrayList<>();Set<Path> entries=new HashSet<>();
        Map<Path,Integer> directories=new LinkedHashMap<>();
        Map<String,String> pax=new HashMap<>();String longName=null,longLink=null;
        long total=0;int count=0,headers=0;
        try(InputStream in=new Bounded(new GZIPInputStream(new BufferedInputStream(new FileInputStream(archive))))){
            byte[] header=new byte[512],buffer=new byte[32768];
            while(true){
                exact(in,header,512);
                if(zero(header)){
                    exact(in,header,512);if(!zero(header))throw new IOException("Invalid tar terminator");
                    int n;while((n=in.read(buffer))!=-1)for(int i=0;i<n;i++)if(buffer[i]!=0)throw new IOException("Trailing nonzero tar data");
                    if(!pax.isEmpty()||longName!=null||longLink!=null)throw new IOException("Dangling tar metadata");
                    break;
                }
                if(++headers>MAX_ENTRIES*3)throw new IOException("Too many tar headers");
                long expected=octal(header,148,8),sum=0;
                for(int i=0;i<512;i++)sum+=(i>=148&&i<156)?32:header[i]&255;
                if(sum!=expected)throw new IOException("Tar checksum mismatch");
                String name=text(header,0,100),prefix=text(header,345,155);
                if(!prefix.isEmpty())name=prefix+"/"+name;
                String target=text(header,157,100);int type=header[156]&255;
                long size=octal(header,124,12);int mode=(int)octal(header,100,8)&0777;
                if(type=='x'||type=='g'||type=='L'||type=='K'){
                    if(size>MAX_METADATA)throw new IOException("Tar metadata limit");
                    byte[] metadata=new byte[(int)size];exact(in,metadata,metadata.length);padding(in,size);
                    if(type=='x')pax=pax(metadata);
                    else if(type=='g'){
                        Map<String,String> global=pax(metadata);
                        for(String key:global.keySet())if(!key.equals("mtime")&&!key.equals("atime")&&!key.equals("ctime")&&!key.equals("comment"))throw new IOException("Unsupported global tar metadata: "+key);
                    }else if(type=='L')longName=terminated(metadata);else longLink=terminated(metadata);
                    continue;
                }
                if(++count>MAX_ENTRIES)throw new IOException("Too many rootfs entries");
                if(longName!=null)name=longName;if(longLink!=null)target=longLink;
                if(pax.containsKey("path"))name=pax.get("path");
                if(pax.containsKey("linkpath"))target=pax.get("linkpath");
                if(pax.containsKey("size")){
                    try{size=Long.parseLong(pax.get("size"));}catch(NumberFormatException e){throw new IOException("Invalid pax size",e);}
                }
                pax=new HashMap<>();longName=null;longLink=null;
                if(size<0||size>MAX_FILE||(total+=size)>MAX_FILES)throw new IOException("Rootfs size limit");
                Path path=entry(root,name);
                if(path.equals(root)){
                    if(type!='5'||size!=0)throw new IOException("Invalid root entry");
                    continue;
                }
                if(!entries.add(path))throw new IOException("Duplicate tar path: "+name);
                Files.createDirectories(path.getParent());
                if(type==0||type=='0'){
                    try(OutputStream out=Files.newOutputStream(path,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)){
                        long remaining=size;while(remaining>0){int n=in.read(buffer,0,(int)Math.min(buffer.length,remaining));if(n<0)throw new EOFException("Truncated rootfs file");out.write(buffer,0,n);remaining-=n;}
                    }
                    permissions(path,mode,false);
                }else{
                    if(size!=0)throw new IOException("Payload on non-file tar entry");
                    if(type=='5'){Files.createDirectories(path);directories.put(path,mode);}
                    else if(type=='2'||type=='1'){
                        Path resolved;
                        if(type=='1')resolved=entry(root,target);
                        else{
                            if(target.isEmpty()||target.indexOf('\\')>=0||target.indexOf('\0')>=0||drivePath(target))throw new IOException("Invalid link target");
                            resolved=(target.startsWith("/")?root.resolve(target.substring(1)):path.getParent().resolve(target)).normalize();
                            if(!resolved.startsWith(root))throw new IOException("Link escapes rootfs: "+name);
                        }
                        links.add(new Link(path,resolved,type=='2'));
                    }else throw new IOException("Unsupported tar type: "+type);
                }
                padding(in,size);
            }
            // Android SELinux can forbid link(2), even inside this UID's own data.
            // Materialize archive hardlinks as bounded regular copies; inode identity is not retained.
            // No symlinks exist while writing files or resolving these targets.
            for(Link link:links)if(!link.symbolic){
                if(!Files.isRegularFile(link.target,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid hardlink target");
                long size=Files.size(link.target);if(size>MAX_FILE||(total+=size)>MAX_FILES)throw new IOException("Rootfs hardlink copy limit");
                Files.copy(link.target,link.path,LinkOption.NOFOLLOW_LINKS);
                Files.setPosixFilePermissions(link.path,Files.getPosixFilePermissions(link.target,LinkOption.NOFOLLOW_LINKS));
            }
            for(Link link:links)if(link.symbolic){
                // Refuse symlink parents, including a link created earlier in this phase.
                for(Path parent=link.path.getParent();!parent.equals(root);parent=parent.getParent())if(Files.isSymbolicLink(parent))throw new IOException("Symlink parent in tar");
                Path relative=link.path.getParent().relativize(link.target);
                Files.createSymbolicLink(link.path,relative.toString().isEmpty()?Paths.get("."):relative);
            }
            // Delay directory modes until all writes have finished; keep owner access for maintenance.
            for(Map.Entry<Path,Integer> d:directories.entrySet())permissions(d.getKey(),d.getValue(),true);
        }catch(InvalidPathException|UnsupportedOperationException e){throw new IOException("Rootfs filesystem operation unsupported",e);}
    }
    private static Path entry(Path root,String name)throws IOException{
        // Colons inside Linux filenames are required by dpkg's multiarch metadata.
        if(name.isEmpty()||name.startsWith("/")||name.indexOf('\\')>=0||drivePath(name)||name.indexOf('\0')>=0||name.length()>4096)throw new IOException("Invalid rootfs path: "+name);
        for(String part:name.split("/"))if(part.equals(".."))throw new IOException("Parent traversal in rootfs");
        Path result=root.resolve(name).normalize();if(!result.startsWith(root))throw new IOException("Rootfs path escape");return result;
    }
    private static boolean drivePath(String value){return value.length()>1&&value.charAt(1)==':'&&((value.charAt(0)>='A'&&value.charAt(0)<='Z')||(value.charAt(0)>='a'&&value.charAt(0)<='z'));}
    private static void permissions(Path path,int mode,boolean directory)throws IOException{
        // Strip setuid/setgid/sticky and always retain owner read/write (and directory traversal).
        mode|=directory?0700:0600;
        Set<PosixFilePermission> p=EnumSet.noneOf(PosixFilePermission.class);
        PosixFilePermission[] bits={PosixFilePermission.OTHERS_EXECUTE,PosixFilePermission.OTHERS_WRITE,PosixFilePermission.OTHERS_READ,PosixFilePermission.GROUP_EXECUTE,PosixFilePermission.GROUP_WRITE,PosixFilePermission.GROUP_READ,PosixFilePermission.OWNER_EXECUTE,PosixFilePermission.OWNER_WRITE,PosixFilePermission.OWNER_READ};
        for(int i=0;i<9;i++)if((mode&(1<<i))!=0)p.add(bits[i]);
        Files.setPosixFilePermissions(path,p);
    }
    private static Map<String,String> pax(byte[] data)throws IOException{
        Map<String,String> result=new HashMap<>();int at=0;
        while(at<data.length){
            int space=at;while(space<data.length&&data[space]!=' ')space++;
            int length;try{length=Integer.parseInt(new String(data,at,space-at,StandardCharsets.US_ASCII));}catch(RuntimeException e){throw new IOException("Invalid pax record",e);}
            if(length<=space-at+2||length>data.length-at||data[at+length-1]!='\n')throw new IOException("Invalid pax length");
            String value=utf8(data,space+1,at+length-space-2);int equal=value.indexOf('=');if(equal<1)throw new IOException("Invalid pax key");
            String key=value.substring(0,equal);
            if(key.startsWith("GNU.sparse")||key.equals("SCHILY.filetype"))throw new IOException("Unsupported sparse/special tar entry");
            result.put(key,value.substring(equal+1));at+=length;
        }return result;
    }
    private static String terminated(byte[] b)throws IOException{int n=0;while(n<b.length&&b[n]!=0)n++;return utf8(b,0,n);}
    private static String text(byte[] b,int start,int length)throws IOException{int n=0;while(n<length&&b[start+n]!=0)n++;return utf8(b,start,n);}
    private static String utf8(byte[] b,int start,int length)throws IOException{
        try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b,start,length)).toString();}
        catch(CharacterCodingException e){throw new IOException("Invalid UTF-8 tar path",e);}
    }
    private static long octal(byte[] b,int at,int length)throws IOException{
        long value=0;boolean ended=false;
        for(int i=at;i<at+length;i++){
            int c=b[i]&255;if(c==0||c==' '){if(value!=0)ended=true;continue;}
            if(ended||c<'0'||c>'7'||value>(Long.MAX_VALUE-7)/8)throw new IOException("Invalid tar number");value=value*8+c-'0';
        }return value;
    }
    private static boolean zero(byte[] b){for(byte v:b)if(v!=0)return false;return true;}
    private static void exact(InputStream in,byte[] b,int n)throws IOException{int at=0;while(at<n){int got=in.read(b,at,n-at);if(got<0)throw new EOFException("Truncated tar archive");at+=got;}}
    private static void padding(InputStream in,long size)throws IOException{int n=(int)((512-size%512)%512);if(n>0)exact(in,new byte[n],n);}
}
