package dev.mobileterminal;

import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;
import java.io.IOException;
import java.util.Collections;

/** Keep the existing TLS invitation intact. The fragment is never sent to a web service. */
final class CoopInvite {
    static final String PREFIX="mote://coop/join#";
    final String code,address,identity;
    private CoopInvite(String code,String[] parts){
        this.code=code;address=parts[0];identity=parts[1].substring(0,10);
    }
    static CoopInvite parse(String input)throws Exception{
        if(input==null||input.length()>160)throw new IOException("Invitation");
        String code=input.trim();
        if(code.startsWith(PREFIX)){
            code=code.substring(PREFIX.length());
            if(!code.startsWith("coop2:"))throw new IOException("Version");
        }
        String[] parts=(code.startsWith("coop2:")?code.substring(6):code).split("/",-1);
        LanTls.validate(parts);
        if(!LanTls.local(parts[0]).isSiteLocalAddress())throw new IOException("LAN");
        return new CoopInvite(code,parts);
    }
    static BitMatrix qr(String code)throws WriterException{
        return matrix(PREFIX+code);
    }
    static BitMatrix matrix(String text)throws WriterException{
        return new QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,640,640);
    }
    static android.graphics.Bitmap bitmap(BitMatrix matrix){
        int w=matrix.getWidth();int[] pixels=new int[w*w];
        for(int y=0;y<w;y++)for(int x=0;x<w;x++)pixels[y*w+x]=matrix.get(x,y)?0xff000000:0xffffffff;
        return android.graphics.Bitmap.createBitmap(pixels,w,w,android.graphics.Bitmap.Config.RGB_565);
    }
    static String read(LuminanceSource frame)throws ReaderException{
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(frame)),
            Collections.singletonMap(DecodeHintType.TRY_HARDER,Boolean.TRUE)).getText();
    }
}
