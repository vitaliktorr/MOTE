package dev.mobileterminal;

import android.app.Activity;
import android.content.Intent;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.zxing.PlanarYUVLuminanceSource;
import java.util.List;
import java.util.concurrent.*;

/** One local frame at a time. No recording, external scanner or network service. */
@SuppressWarnings("deprecation")
public final class ScanActivity extends Activity implements SurfaceHolder.Callback {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private SurfaceView view;
    private Camera camera;
    private boolean resumed,ready;
    private Prefs p;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);p=Prefs.get(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout body=Ui.column(this);Ui.insets(body);body.setBackgroundColor(Ui.BG);
        body.addView(Ui.text(this,p.t("Наведи камеру на QR-код MOTE","Point the camera at the MOTE QR code"),18,Ui.TEXT));
        FrameLayout area=new FrameLayout(this);body.addView(area,new LinearLayout.LayoutParams(-1,0,1));
        view=new SurfaceView(this);area.addView(view,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        view.getHolder().addCallback(this);
        body.addView(Ui.button(this,p.t("Вернуться и вставить ссылку","Back to paste link"),this::finish));setContentView(body);
    }
    @Override public void surfaceCreated(SurfaceHolder h){ready=true;open();}
    @Override public void surfaceDestroyed(SurfaceHolder h){ready=false;release();}
    @Override public void surfaceChanged(SurfaceHolder h,int format,int w,int hgt){}
    @Override protected void onResume(){super.onResume();resumed=true;open();}
    @Override protected void onPause(){resumed=false;release();super.onPause();}
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    private void release(){Camera old=camera;camera=null;if(old!=null)old.release();}
    private void unavailable(){
        release();Ui.toast(this,p.t("Камера недоступна. Вставь ссылку.","Camera unavailable. Paste the link."));finish();
    }
    private void open(){
        if(!resumed||!ready||camera!=null||isFinishing())return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();int id=0;
            for(int i=0;i<Camera.getNumberOfCameras();i++){
                Camera.getCameraInfo(i,info);if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}
            }
            Camera.getCameraInfo(id,info);camera=Camera.open(id);
            int rotation=getWindowManager().getDefaultDisplay().getRotation()*90;
            int angle=info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT?(720-info.orientation-rotation)%360:(360+info.orientation-rotation)%360;
            camera.setDisplayOrientation(angle);
            Camera.Parameters params=camera.getParameters();Camera.Size best=null;
            for(Camera.Size size:params.getSupportedPreviewSizes()){
                if(best==null||Math.abs(size.width*size.height-921600)<Math.abs(best.width*best.height-921600))best=size;
            }
            int w=best.width,h=best.height;params.setPreviewSize(w,h);params.setPreviewFormat(ImageFormat.NV21);
            List<String> modes=params.getSupportedFocusModes();
            if(modes!=null&&modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(params);camera.setPreviewDisplay(view.getHolder());
            View area=(View)view.getParent();float ratio=angle%180==0?(float)w/h:(float)h/w;
            int width=Math.min(area.getWidth(),Math.round(area.getHeight()*ratio));
            view.setLayoutParams(new FrameLayout.LayoutParams(width,Math.round(width/ratio),Gravity.CENTER));
            camera.setErrorCallback((error,c)->{if(camera==c)unavailable();});
            camera.startPreview();capture(camera,w,h);
        }catch(Exception error){unavailable();}
    }
    private void capture(Camera current,int w,int h){
        if(camera!=current||isFinishing())return;
        try{
            current.setOneShotPreviewCallback((bytes,c)->{
                if(c!=camera)return;
                worker.execute(()->{
                    try{
                        String text=CoopInvite.read(new PlanarYUVLuminanceSource(bytes,w,h,0,0,w,h,false));
                        String code=text.startsWith(ShareCard.PREFIX)?ShareCard.parse(text).code:CoopInvite.parse(text).code;
                        runOnUiThread(()->{if(camera==c){setResult(RESULT_OK,new Intent().putExtra("invite",code));finish();}});
                    }catch(com.google.zxing.ReaderException missing){view.postDelayed(()->capture(c,w,h),125);}
                    catch(Exception invalid){runOnUiThread(()->{if(camera==c){Ui.toast(this,p.t("Это не приглашение MOTE","Not a MOTE invite"));finish();}});}
                });
            });
        }catch(RuntimeException failure){unavailable();}
    }
}
