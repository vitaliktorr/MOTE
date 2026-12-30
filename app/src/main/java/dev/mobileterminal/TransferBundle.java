package dev.mobileterminal;

import android.app.*;
import android.content.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static dev.mobileterminal.ShareFiles.check;

/** Portable projects and the existing validated MOTE config, never the app data directory. */
final class TransferBundle {
    static void choose(Activity a,ProjectStore store,Prefs p){
        List<String> names=store.projects();names.add(0,p.t("Настройки MOTE и клавиатуры","MOTE and keyboard settings"));
        boolean[] selected=new boolean[names.size()];
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(p.t("Перенос · до 32 МиБ","Transfer · up to 32 MiB"))
            .setMultiChoiceItems(names.toArray(new String[0]),selected,(d,i,on)->selected[i]=on)
            .setNeutralButton(p.t("Все","All"),null).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(p.t("Далее","Next"),(d,k)->{
                ArrayList<String> projects=new ArrayList<>();for(int i=1;i<names.size();i++)if(selected[i])projects.add(names.get(i));
                if(projects.isEmpty()&&!selected[0])return;
                String summary=(selected[0]?names.get(0)+"\n":"")+String.join(", ",projects);
                new AlertDialog.Builder(a).setTitle(p.t("Передать по Wi-Fi?","Send over Wi-Fi?"))
                    .setMessage(summary+"\n\n"+p.t("Проверь файлы на пароли и ключи. Скрытые файлы, ссылки, обои-фото, раскладка рабочего стола, Linux и сеансы не копируются.","Check files for passwords and keys. Hidden files, links, wallpaper images, Home layout, Linux and sessions are excluded."))
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Показать QR-код","Show QR code"),(b,i)->
                        a.startActivity(new Intent(a,ShareActivity.class).putExtra("kind","bundle").putExtra("id",projects.size()+":"+(selected[0]?1:0)).putStringArrayListExtra("projects",projects))).show();
            }).show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            boolean all=true;for(boolean on:selected)all&=on;
            for(int i=0;i<selected.length;i++){selected[i]=!all;dialog.getListView().setItemChecked(i,!all);}
        });
    }
    static byte[] settings(Context c)throws Exception{
        Prefs v=Prefs.get(c);if("image".equals(v.json.optString("wallpaper")))v.json.put("wallpaper","system");
        return v.json.toString().getBytes(StandardCharsets.UTF_8);
    }
    static String receive(Context c,File projects,InputStream data,String id)throws Exception{
        check(!Files.isSymbolicLink(projects.toPath()));ProjectStore store=new ProjectStore(projects);
        Path temp=Files.createTempDirectory(projects.toPath(),".transfer-");List<Path> installed=new ArrayList<>();
        try{
            Path root=temp.resolve(ShareFiles.unpack(temp.toFile(),data,"Data",false,false));
            Path config=root.resolve("@prefs.json");boolean settings=id.endsWith(":1");
            check(settings==Files.isRegularFile(config));Prefs next=null;
            if(settings){
                next=Prefs.parse(Prefs.read(Files.newInputStream(config),16384));
                check(!next.json.optString("wallpaper").equals("image")&&next.json.toString(2).getBytes(StandardCharsets.UTF_8).length<=16384);
                Files.delete(config);
            }
            List<Path> sources=new ArrayList<>();
            try(DirectoryStream<Path> dirs=Files.newDirectoryStream(root)){
                for(Path path:dirs){check(Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS));ProjectStore.name(path.getFileName().toString());sources.add(path);}
            }
            check(sources.size()==Integer.parseInt(id.split(":")[0]));
            List<String> received=new ArrayList<>();
            for(Path path:sources){String name=ShareFiles.publish(store,path,path.getFileName().toString(),false);installed.add(store.project(name).toPath());received.add(name);}
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(next!=null)next.save(c);
            return String.join(", ",received);
        }catch(Exception failure){
            for(Path path:installed)ShareFiles.delete(path);throw failure;
        }finally{ShareFiles.delete(temp);}
    }
}
