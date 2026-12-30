package android.util;

/** Host-only Android Base64 shim; never packaged in APK. */
public final class Base64 {
    public static final int DEFAULT=0, NO_PADDING=1, NO_WRAP=2, CRLF=4, URL_SAFE=8;
    public static byte[] decode(String value,int flags){return ((flags&URL_SAFE)!=0?java.util.Base64.getUrlDecoder():java.util.Base64.getMimeDecoder()).decode(value);}
    public static byte[] decode(byte[] value,int flags){return decode(new String(value,java.nio.charset.StandardCharsets.US_ASCII),flags);}
    public static String encodeToString(byte[] value,int flags){java.util.Base64.Encoder encoder=(flags&URL_SAFE)!=0?java.util.Base64.getUrlEncoder():java.util.Base64.getEncoder();if((flags&NO_PADDING)!=0)encoder=encoder.withoutPadding();return encoder.encodeToString(value);}
}
