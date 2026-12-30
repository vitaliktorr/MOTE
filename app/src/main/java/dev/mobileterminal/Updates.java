package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import java.net.URL;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/** Public MOTE releases and optional private channels. Only the fixed API host receives authorization. */
final class Updates {
    static final String DEFAULT_REPO="vitaliktorr/MOTE";
    static final String CHANNEL="mote-releases";
    static final String DOWNLOAD="dev.mobileterminal.DOWNLOAD_UPDATE";
    static final int LIMIT=64*1024*1024;
    static final String KEY="mote.github.read";
    static final java.util.concurrent.atomic.AtomicBoolean working=new java.util.concurrent.atomic.AtomicBoolean();
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("updates",0);}
    static File apk(Context c){return new File(c.getNoBackupFilesDir(),"mote-update.apk");}
    static void status(Context c,String text){prefs(c).edit().putString("status",text).apply();}
    static String repo(String value)throws IOException{
        String prefix="https://github.com/";
        if(value.startsWith(prefix)){
            value=value.substring(prefix.length());
            if(value.endsWith("/"))value=value.substring(0,value.length()-1);
            if(value.endsWith(".git"))value=value.substring(0,value.length()-4);
        }
        if(!value.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}"))throw new IOException("GitHub: owner/repo");return value;
    }
    private static SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        SecretKey old=(SecretKey)ks.getKey(KEY,null);if(old!=null)return old;
        if(!create)throw new IOException("Keystore");
        KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    static void configure(Context c,String name,String token,boolean daily)throws Exception{
        configure(c,name,token,daily,false);
    }
    static void configure(Context c,String name,String token,boolean daily,boolean beta)throws Exception{
        name=repo(name);SharedPreferences p=prefs(c);SharedPreferences.Editor edit=p.edit();
        beta=beta&&DEFAULT_REPO.equalsIgnoreCase(name);
        if(DEFAULT_REPO.equalsIgnoreCase(name)){
            name=DEFAULT_REPO;
            edit.remove("token").remove("iv");
        }else if(!token.isEmpty()){
            if(!token.matches("[a-zA-Z0-9_]{20,255}"))throw new IOException("GitHub token");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.updateAAD(name.getBytes("UTF-8"));
            edit.putString("iv",Base64.encodeToString(cipher.getIV(),2)).putString("token",Base64.encodeToString(cipher.doFinal(token.getBytes("UTF-8")),2));
        }else if(!name.equals(p.getString("repo",""))||!p.contains("token"))throw new IOException("GitHub token");
        boolean changed=!name.equals(p.getString("repo",""))||p.getBoolean("beta",false)!=beta;
        if(changed){apk(c).delete();edit.remove("digest").remove("code").remove("status").remove("checked");}
        if(changed||!daily){edit.remove("offered");c.getSystemService(NotificationManager.class).cancel(702);}
        if(!daily)AppCatalog.clearOffers(c);
        edit.putString("repo",name).putBoolean("daily",daily).putBoolean("beta",beta).apply();UpdateJob.schedule(c,daily);
    }
    static void clear(Context c)throws Exception{
        AppCatalog.clearOffers(c);
        UpdateJob.schedule(c,false);prefs(c).edit().clear().apply();apk(c).delete();
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(KEY);
        c.getSystemService(NotificationManager.class).cancel(701);
        c.getSystemService(NotificationManager.class).cancel(702);
    }
    private static String token(SharedPreferences p,String name)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),2)));
        cipher.updateAAD(name.getBytes("UTF-8"));return new String(cipher.doFinal(Base64.decode(p.getString("token",""),2)),"UTF-8");
    }
    static boolean redirect(URL u){return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&u.getPort()==-1&&
        (u.getHost().equals("release-assets.githubusercontent.com")||u.getHost().equals("objects.githubusercontent.com"));}
    private static void get(String path,String token,OutputStream out,int limit,boolean binary)throws Exception{
        URL url=new URL("https://api.github.com/repos/"+path);
        for(int i=0;i<=1;i++){
            if(i!=0&&!redirect(url))throw new IOException("Redirect");
            HttpsURLConnection h=(HttpsURLConnection)url.openConnection();
            try{
                h.setConnectTimeout(15000);h.setReadTimeout(20000);h.setUseCaches(false);h.setInstanceFollowRedirects(false);
                h.setRequestProperty("User-Agent","MOTE-Android");h.setRequestProperty("Accept",binary?"application/octet-stream":"application/vnd.github+json");
                if(i==0&&!token.isEmpty())h.setRequestProperty("Authorization","Bearer "+token);
                int code=h.getResponseCode();
                if(binary&&code==302&&i==0){url=new URL(h.getHeaderField("Location"));continue;}
                if(code==404&&path.endsWith("/releases/latest"))throw new IOException("No release");
                if(code==404&&!binary)throw new IOException("Repository unavailable");
                if(code!=200)throw new IOException("HTTP "+code);
                try(InputStream in=h.getInputStream()){
                    byte[] buf=new byte[65536];int n,total=0;
                    while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted()||(total+=n)>limit)throw new IOException("Limit");out.write(buf,0,n);}
                }return;
            }finally{h.disconnect();}
        }throw new IOException("Redirect");
    }
    private static JSONObject json(String path,String token)throws Exception{
        ByteArrayOutputStream data=new ByteArrayOutputStream();get(path,token,data,1024*1024,false);return new JSONObject(data.toString("UTF-8"));
    }
    static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static android.content.pm.Signature[] signatures(PackageInfo p){return Build.VERSION.SDK_INT>=28&&p.signingInfo!=null?p.signingInfo.getApkContentsSigners():p.signatures;}
    static void verify(Context c,File file,long code,String digest)throws Exception{
        verifyPackage(c,file,c.getPackageName(),code,digest);
    }
    static void verifyPackage(Context c,File file,String target,long code,String digest)throws Exception{
        if(!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS)||file.length()>LIMIT)throw new IOException("APK");
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)sha.update(b,0,n);}
        StringBuilder got=new StringBuilder("sha256:");for(byte v:sha.digest())got.append(String.format(java.util.Locale.ROOT,"%02x",v&255));
        if(!digest.equals(got.toString()))throw new IOException("SHA-256");
        // Android 10 archive parser only collects certificates with GET_SIGNATURES set.
        PackageManager pm=c.getPackageManager();int flags=PackageManager.GET_SIGNATURES|(Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:0);
        PackageInfo old=pm.getPackageInfo(c.getPackageName(),flags),next=pm.getPackageArchiveInfo(file.getPath(),flags);
        if(next==null||!target.equals(next.packageName)||version(next)!=code||signatures(old)==null||signatures(old).length!=1||!Arrays.equals(signatures(old),signatures(next)))throw new IOException("APK identity");
        try{PackageInfo installed=pm.getPackageInfo(target,flags);if(code<=version(installed)||!Arrays.equals(signatures(old),signatures(installed)))throw new IOException("APK identity");}
        catch(PackageManager.NameNotFoundException absent){if(target.equals(c.getPackageName()))throw absent;}
    }
    static final class Candidate {
        final JSONObject asset;final long code;final String tag;
        Candidate(JSONObject a,long n,String label){asset=a;code=n;tag=label;}
    }
    static Candidate select(JSONArray releases,long current,boolean beta)throws JSONException{
        Candidate found=null;
        for(int r=0;r<releases.length();r++){
            JSONObject release=releases.getJSONObject(r);
            if(release.getBoolean("draft")||(!beta&&release.getBoolean("prerelease")))continue;
            JSONArray assets=release.getJSONArray("assets");
            for(int i=0;i<assets.length();i++){
                JSONObject a=assets.getJSONObject(i);String file=a.getString("name");
                if(!file.matches("MOTE-[1-9][0-9]{0,9}\\.apk"))continue;
                long code=Long.parseLong(file.substring(5,file.length()-4));
                if(code>current){found=new Candidate(a,code,release.optString("tag_name"));current=code;}
            }
        }
        return found;
    }
    static boolean check(Context c){return check(c,true);}
    static boolean check(Context c,boolean download){
        SharedPreferences p=prefs(c);Prefs ui=Prefs.get(c);File part=null;
        try{
            String name=repo(p.getString("repo",""));
            boolean official=DEFAULT_REPO.equalsIgnoreCase(name);
            String token=official?"":token(p,name);
            JSONObject metadata=json(name,token);
            if(!name.equalsIgnoreCase(metadata.getString("full_name"))||(!official&&!metadata.getBoolean("private")))throw new IOException("Private repo required");
            boolean beta=official&&p.getBoolean("beta",false);
            JSONArray releases;
            if(beta){
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                get(name+"/releases?per_page=30","",data,2*1024*1024,false);
                releases=new JSONArray(data.toString("UTF-8"));
            }else releases=new JSONArray().put(json(name+"/releases/latest",token));
            Candidate selected=select(releases,version(c.getPackageManager().getPackageInfo(c.getPackageName(),0)),beta);
            if(selected==null){forgetOffer(c);apk(c).delete();p.edit().remove("digest").remove("code").apply();status(c,ui.t("Новых обновлений нет","No newer update available"));return false;}
            JSONObject asset=selected.asset;long best=selected.code;
            long id=asset.getLong("id"),size=asset.getLong("size");String digest=asset.getString("digest");
            if(size<=0||size>LIMIT||id<=0||!digest.matches("sha256:[a-f0-9]{64}"))throw new IOException("Release metadata");
            if(apk(c).isFile()&&best==p.getLong("code",0)&&digest.equals(p.getString("digest",""))){
                try{verify(c,apk(c),best,digest);forgetOffer(c);status(c,ui.t("Уже загружено: ","Already downloaded: ")+best);return true;}catch(IOException bad){apk(c).delete();}
            }
            if(!download){
                if(!Thread.currentThread().isInterrupted()&&p.getBoolean("daily",false))offer(c,best,selected.tag,size);
                return false;
            }
            status(c,ui.t("Скачиваю обновление MOTE…","Downloading MOTE update…"));
            part=File.createTempFile("mote-",".apk",c.getNoBackupFilesDir());
            try(OutputStream out=new FileOutputStream(part)){get(name+"/releases/assets/"+id,token,out,(int)size,true);}
            status(c,ui.t("Проверяю файл и подпись…","Verifying file and signature…"));
            if(part.length()!=size)throw new IOException("Size");verify(c,part,best,digest);
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            Files.move(part.toPath(),apk(c).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            forgetOffer(c);p.edit().putLong("code",best).putString("digest",digest).apply();status(c,ui.t("Проверено, готово к установке: ","Verified and ready: ")+best);return true;
        }catch(Exception e){
            String s=String.valueOf(e.getMessage());
            switch(s){
                case "No release":
                    forgetOffer(c);
                    apk(c).delete();p.edit().remove("digest").remove("code").apply();
                    status(c,ui.t("Репозиторий доступен. Стабильный релиз не найден.","Repository accessible. No stable release found."));break;
                case "Repository unavailable":status(c,ui.t("Репозиторий не найден или токен не имеет доступа (404)","Repository not found or token has no access (404)"));break;
                case "HTTP 401":status(c,ui.t("GitHub отклонил токен (401). Проверь срок действия.","GitHub rejected the token (401). Check expiry."));break;
                case "HTTP 403":status(c,ui.t("GitHub отказал в доступе (403). Проверь права и лимит запросов.","GitHub denied access (403). Check permissions and rate limits."));break;
                case "Private repo required":status(c,ui.t("Нужен закрытый репозиторий с указанным именем.","Expected the specified private repository."));break;
                default:status(c,ui.t("Проверка не удалась: ","Check failed: ")+(s.matches("HTTP [0-9]{3}|SHA-256|Release metadata|APK identity|Size|Redirect")?s:e.getClass().getSimpleName()));
            }
            return false;
        }finally{if(part!=null)part.delete();p.edit().putLong("checked",System.currentTimeMillis()).apply();}
    }
    static void verifyDownloaded(Context c)throws Exception{
        SharedPreferences p=prefs(c);File file=apk(c);verify(c,file,p.getLong("code",0),p.getString("digest",""));
    }
    static void install(Context c)throws Exception{
        verifyDownloaded(c);
        submit(c,apk(c),c.getPackageName());
    }
    static void submit(Context c,File file,String target)throws Exception{
        PackageInstaller installer=c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(target);params.setSize(file.length());
        if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id=installer.createSession(params);
        try(PackageInstaller.Session session=installer.openSession(id)){
            try(InputStream in=new FileInputStream(file);OutputStream out=session.openWrite("base.apk",0,file.length())){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);session.fsync(out);
            }
            Intent result=new Intent(c,InstallResult.class).putExtra("background",false);
            if(!target.equals(c.getPackageName()))result.putExtra("storeTarget",target);
            PendingIntent pi=PendingIntent.getBroadcast(c,id,result,PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));
            session.commit(pi.getIntentSender());
        }catch(Exception e){installer.abandonSession(id);throw e;}
    }
    static void forgetOffer(Context c){
        prefs(c).edit().remove("offered").apply();c.getSystemService(NotificationManager.class).cancel(702);
    }
    static boolean alertsEnabled(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,Prefs.get(c).t("Обновления MOTE","MOTE updates"),NotificationManager.IMPORTANCE_HIGH));
        return nm.areNotificationsEnabled()&&nm.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static void offer(Context c,long code,String tag,long size){
        Prefs ui=Prefs.get(c);SharedPreferences p=prefs(c);
        String label=tag.matches("v?[0-9]{1,6}(\\.[0-9]{1,6}){1,3}(-build\\.[0-9]{1,10})?")?tag:"#"+code;
        String title=ui.t("Доступно обновление MOTE ","MOTE update available: ")+label;
        String text=android.text.format.Formatter.formatShortFileSize(c,size)+ui.t(" · MOTE скачает обновление и предложит установку."," · Download and confirm installation.");
        status(c,title+"\n"+text);
        if(!alertsEnabled(c)||p.getLong("offered",0)==code)return;
        int flags=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
        Intent view=new Intent(c,UpdatesActivity.class);
        PendingIntent open=PendingIntent.getActivity(c,702,view,flags);
        Intent request=new Intent(c,UpdatesActivity.class).setAction(DOWNLOAD).putExtra("repo",p.getString("repo",""));
        PendingIntent download=PendingIntent.getActivity(c,703,request,flags);
        Notification alert=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_system_update_alt)
            .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true)
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(c,R.drawable.ic_system_update_alt),ui.t("Обновить","Update"),download).build()).build();
        c.getSystemService(NotificationManager.class).notify(702,alert);
        p.edit().putLong("offered",code).apply();
    }
    static void notifyReady(Context c,Intent next){
        NotificationManager nm=c.getSystemService(NotificationManager.class);Prefs ui=Prefs.get(c);
        nm.createNotificationChannel(new NotificationChannel("updates","MOTE · GitHub",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi=PendingIntent.getActivity(c,701,next,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(701,new Notification.Builder(c,"updates").setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(ui.t("Обновление MOTE","MOTE update")).setContentText(ui.t("Подтверди установку","Confirm installation")).setContentIntent(pi).setAutoCancel(true).build());
    }
}
