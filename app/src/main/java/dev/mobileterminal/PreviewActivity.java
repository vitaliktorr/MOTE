package dev.mobileterminal;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Local assets only, one transient origin per preview. No JS bridge or Android file access. */
public final class PreviewActivity extends Activity {
    private WebView web;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);String name=getIntent().getStringExtra("project");LinearLayout page=Ui.page(this,name+" / index.html");
        if(getIntent().getBooleanExtra("confirm",false)){
            Prefs p=Prefs.get(this);new android.app.AlertDialog.Builder(this).setTitle(name).setMessage(p.t("Открыть локальный HTML и JavaScript этого проекта?","Open local HTML and JavaScript from this project?")).setPositiveButton("OK",(d,i)->load(page,name)).setNegativeButton(android.R.string.cancel,(d,i)->finish()).setOnCancelListener(d->finish()).show();
        }else load(page,name);
    }
    private void load(LinearLayout page,String name){
        try{
            ProjectStore store=new ProjectStore(new File(getFilesDir(),"projects"));store.read(name,"index.html");
            String host=UUID.randomUUID()+".invalid";web=new WebView(this);WebSettings settings=web.getSettings();
            settings.setAllowContentAccess(false);settings.setAllowFileAccess(false);settings.setBlockNetworkLoads(true);settings.setJavaScriptEnabled(true);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !host.equals(r.getUrl().getHost())||!"https".equals(r.getUrl().getScheme());}
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    try{
                        if(!host.equals(r.getUrl().getHost())||!"https".equals(r.getUrl().getScheme())||!"GET".equals(r.getMethod()))throw new IOException();
                        String path=r.getUrl().getPath().substring(1);if(path.isEmpty())path="index.html";
                        File file=store.resolve(name,path);if(!file.isFile()||file.length()>4*1024*1024)throw new IOException();
                        String ext=path.substring(path.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
                        String type=ext.equals("js")?"application/javascript":MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                        if(type==null)throw new IOException();
                        Map<String,String> headers=new HashMap<>();headers.put("Cache-Control","no-store");headers.put("Content-Security-Policy","default-src 'self' 'unsafe-inline' data:; connect-src 'none'; worker-src 'none'; object-src 'none'; frame-src 'none'; form-action 'none'; base-uri 'none'");
                        return new WebResourceResponse(type,"UTF-8",200,"OK",headers,new FileInputStream(file));
                    }catch(Exception e){return new WebResourceResponse("text/plain","UTF-8",404,"Blocked",null,new ByteArrayInputStream(new byte[0]));}
                }
            });page.addView(web,new LinearLayout.LayoutParams(-1,0,1));web.loadUrl("https://"+host+"/index.html");
        }catch(Exception e){Ui.error(this,e);}
    }
    @Override protected void onDestroy(){if(web!=null){if(web.getParent()!=null)((android.view.ViewGroup)web.getParent()).removeView(web);web.destroy();}super.onDestroy();}
}
