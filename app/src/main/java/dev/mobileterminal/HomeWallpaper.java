package dev.mobileterminal;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;

/** Private, bounded image import; no storage permission or background animation. */
final class HomeWallpaper extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final String mode;private final int background,accent;private Bitmap image;
    HomeWallpaper(Context c,Prefs p){mode=p.json.optString("wallpaper");background=Ui.BG;accent=p.accent();if(mode.equals("image"))image=BitmapFactory.decodeFile(new File(c.getFilesDir(),"wallpaper.jpg").getPath());}
    static void importImage(Context c,Uri uri)throws IOException{
        BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,options);}
        if(options.outWidth<=0||options.outHeight<=0)throw new IOException("Unsupported image / Не удалось прочитать изображение");
        options.inSampleSize=1;while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>2048)options.inSampleSize*=2;
        options.inJustDecodeBounds=false;Bitmap bitmap;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,options);}
        if(bitmap==null)throw new IOException("Cannot decode image");
        AtomicFile file=new AtomicFile(new File(c.getFilesDir(),"wallpaper.jpg"));FileOutputStream out=null;
        try{out=file.startWrite();if(!bitmap.compress(Bitmap.CompressFormat.JPEG,90,out))throw new IOException("Cannot save image");file.finishWrite(out);}catch(IOException e){if(out!=null)file.failWrite(out);throw e;}finally{bitmap.recycle();}
    }
    @Override public void draw(Canvas c){Rect b=getBounds();c.drawColor(background);paint.setShader(null);paint.setAlpha(255);
        if(image!=null){float s=Math.max(b.width()/(float)image.getWidth(),b.height()/(float)image.getHeight());float w=image.getWidth()*s,h=image.getHeight()*s;c.drawBitmap(image,null,new RectF(b.centerX()-w/2,b.centerY()-h/2,b.centerX()+w/2,b.centerY()+h/2),paint);c.drawColor((background&0x00ffffff)|0xaa000000);}
        else if(mode.equals("glow")){paint.setShader(new RadialGradient(b.width()*.85f,b.height()*.2f,Math.max(1,b.height()*.9f),new int[]{(accent&0x00ffffff)|0x66000000,background},null,Shader.TileMode.CLAMP));c.drawRect(b,paint);paint.setShader(null);}
        else if(mode.equals("grid")){paint.setColor(accent);paint.setAlpha(40);float step=48*c.getDensity()/160f;if(step<24)step=48;for(float x=0;x<b.right;x+=step)c.drawLine(x,0,x,b.bottom,paint);for(float y=0;y<b.bottom;y+=step)c.drawLine(0,y,b.right,y,paint);paint.setAlpha(255);}
    }
    @Override public void setAlpha(int a){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.OPAQUE;}
}
