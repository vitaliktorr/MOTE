package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.URL;
import java.util.*;

/** Public app feed, isolated from the launcher's release channel and credentials. */
final class AppCatalog {
    static final String BASE="https://raw.githubusercontent.com/"+Updates.DEFAULT_REPO+"/main/apps/";
    static final int MAX=32*1024*1024, INDEX_LIMIT=128*1024;
    private static final int NOTICE=704;
    static final class App {
        final String id,pkg,version,name,ru,en,hash;final int code,size;
        App(JSONObject o)throws Exception{
            id=o.getString("id");pkg=o.getString("package");name=o.getString("name");version=o.getString("version");
            code=o.getInt("code");size=o.getInt("bytes");hash=o.getString("sha256");ru=o.getString("ru");en=o.getString("en");
            if(!id.matches("[a-z][a-z0-9-]{1,39}")||!pkg.matches("dev\\.mote\\.[a-z][a-z0-9_]{0,59}")||!version.matches("[0-9]{1,9}(\\.[0-9]{1,9}){1,3}")
                ||!hash.matches("[0-9a-f]{64}")||code<1||size<1||size>MAX||!name.matches("[\\p{L}0-9 ._-]{1,50}")||ru.length()>400||en.length()>400)throw new IOException("Catalog entry");
        }
        String url(){return BASE+id+"/"+id+"-"+code+".apk";}
        long installed(Context c){
            PackageManager pm=c.getPackageManager();
            try{long v=Updates.version(pm.getPackageInfo(pkg,0));return pm.checkSignatures(c.getPackageName(),pkg)==PackageManager.SIGNATURE_MATCH?v:-1;}
            catch(PackageManager.NameNotFoundException e){return 0;}
        }
        void verify(Context c,File file)throws Exception{
            if(file.length()!=size)throw new IOException("Size");
            Updates.verifyPackage(c,file,pkg,code,"sha256:"+hash);
        }
        File download(Context c)throws Exception{
            File f=File.createTempFile("store-",".apk",c.getCacheDir());
            try{
                try(OutputStream out=new FileOutputStream(f)){get(url(),out,size);}
                verify(c,f);return f;
            }catch(Exception e){f.delete();throw e;}
        }
    }
    static List<App> parse(String json)throws Exception{
        JSONObject root=new JSONObject(json);JSONArray entries=root.getJSONArray("apps");
        if(root.getInt("schema")!=1||entries.length()>100)throw new IOException("Catalog");
        List<App> result=new ArrayList<>();Set<String> ids=new HashSet<>(),pkgs=new HashSet<>();
        for(int i=0;i<entries.length();i++){
            App item=new App(entries.getJSONObject(i));if(!ids.add(item.id)||!pkgs.add(item.pkg))throw new IOException("Duplicate");result.add(item);
        }
        return result;
    }
    private static void get(String address,OutputStream out,int limit)throws Exception{
        HttpsURLConnection h=(HttpsURLConnection)new URL(address).openConnection();
        try{
            h.setInstanceFollowRedirects(false);h.setUseCaches(false);h.setConnectTimeout(12000);h.setReadTimeout(20000);
            int status=h.getResponseCode();if(status!=200)throw new IOException("HTTP "+status);
            try(InputStream in=h.getInputStream()){
                byte[] b=new byte[32768];int n,total=0;
                while((n=in.read(b))!=-1){if((total+=n)>limit||Thread.currentThread().isInterrupted())throw new IOException("Limit");out.write(b,0,n);}
            }
        }finally{h.disconnect();}
    }
    static List<App> read(Context c,boolean online)throws Exception{
        SharedPreferences cache=c.getSharedPreferences("store-cache",0);
        if(!online){
            try{String saved=cache.getString("index",null);if(saved!=null)return parse(saved);}catch(Exception ignored){}
            return parse(Prefs.read(c.getAssets().open("apps.json"),INDEX_LIMIT));
        }
        ByteArrayOutputStream out=new ByteArrayOutputStream();get(BASE+"index.json",out,INDEX_LIMIT);
        String text=out.toString("UTF-8");List<App> entries=parse(text);cache.edit().putString("index",text).apply();return entries;
    }
    static void daily(Context c){
        try{offer(c,read(c,true));}catch(Exception ignored){/* Retry with the next scheduled check. */}
    }
    static void offer(Context c,List<App> entries){
        if(!Updates.prefs(c).getBoolean("daily",false)||Thread.currentThread().isInterrupted())return;
        SharedPreferences offered=c.getSharedPreferences("store-offers",0);Prefs p=Prefs.get(c);
        Set<String> obsolete=new HashSet<>(offered.getAll().keySet());
        for(App app:entries){
            long current=app.installed(c);if(current<=0||current>=app.code)continue;
            obsolete.remove(app.pkg);if(offered.getInt(app.pkg,0)==app.code||!Updates.alertsEnabled(c))continue;
            Intent view=new Intent(c,StoreActivity.class).setAction(app.pkg);
            PendingIntent open=PendingIntent.getActivity(c,NOTICE,view,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(c,Updates.CHANNEL).setSmallIcon(R.drawable.ic_store).setAutoCancel(true).setContentIntent(open)
                .setContentTitle(p.t("Обновление: ","Update: ")+app.name+" "+app.version)
                .setContentText(p.t("Открой магазин, чтобы скачать APK","Open the store to download the APK")).build();
            c.getSystemService(NotificationManager.class).notify(app.pkg,NOTICE,n);offered.edit().putInt(app.pkg,app.code).apply();
        }
        for(String pkg:obsolete)cancel(c,pkg);
    }
    static void cancel(Context c,String pkg){c.getSystemService(NotificationManager.class).cancel(pkg,NOTICE);c.getSharedPreferences("store-offers",0).edit().remove(pkg).apply();}
    static void clearOffers(Context c){for(String pkg:c.getSharedPreferences("store-offers",0).getAll().keySet())cancel(c,pkg);}
}
