package dev.mobileterminal;

import android.content.Context;
import android.graphics.Color;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Prefs {
    public static final String DEFAULT = "{\"version\":3,\"theme\":\"orange\",\"wallpaper\":\"system\",\"fontScale\":100,\"language\":\"auto\",\"columns\":4,\"accent\":\"#FF8500\",\"keyboardHeight\":36,\"extraKeys\":[\"ESC\",\"TAB\",\"CTRL\",\"ALT\",\"SHIFT\",\"CAPS\",\"DEL\",\"HOME\",\"END\",\"PGUP\",\"PGDN\",\"LEFT\",\"DOWN\",\"UP\",\"RIGHT\"]}";
    public final JSONObject json;
    private Prefs(JSONObject j) { json = j; }
    public static Prefs parse(String text) throws Exception {
        JSONObject j = new JSONObject(text);
        Set<String> allowed = new HashSet<>(Arrays.asList("version", "language", "columns", "accent", "keyboardHeight", "extraKeys", "theme", "wallpaper", "fontScale", "eco"));
        if(j.has("eco")&&!(j.get("eco") instanceof Boolean))throw new IOException("eco: boolean");
        Iterator<String> keys = j.keys();
        while (keys.hasNext()) if (!allowed.contains(keys.next())) throw new IOException("Unknown key / Неизвестный параметр");
        int version=j.getInt("version");
        if(version<1||version>3)throw new IOException("version: 1–3");
        if(version==1){
            String legacy="[\"ESC\",\"TAB\",\"CTRL\",\"ALT\",\"LEFT\",\"DOWN\",\"UP\",\"RIGHT\"]";
            if(j.getString("accent").equalsIgnoreCase("#B7F397")&&j.getInt("keyboardHeight")==46&&j.getJSONArray("extraKeys").toString().equals(legacy)){
                JSONObject defaults=new JSONObject(DEFAULT);j.put("accent",defaults.getString("accent"));j.put("keyboardHeight",36);j.put("extraKeys",defaults.getJSONArray("extraKeys"));
            }
            j.put("version",2);
        }
        if(!j.has("theme"))j.put("theme","orange");
        if(!j.has("wallpaper"))j.put("wallpaper","none");
        if(!j.has("fontScale"))j.put("fontScale",100);
        if(version<3&&j.getString("accent").equalsIgnoreCase("#D5A044"))j.put("accent","#FF8500");
        j.put("version",3);
        if(!Arrays.asList("orange","green","cyan","violet","paper").contains(j.getString("theme")))throw new IOException("Unknown theme");
        if(!Arrays.asList("system","none","grid","glow","image").contains(j.getString("wallpaper")))throw new IOException("Unknown wallpaper");
        int scale=j.getInt("fontScale");if(scale<85||scale>130)throw new IOException("fontScale: 85–130");
        if (!Arrays.asList("auto", "ru", "en").contains(j.getString("language"))) throw new IOException("language: auto, ru, en");
        if (!j.getString("accent").matches("#[0-9a-fA-F]{6}")) throw new IOException("accent: #RRGGBB");
        if (j.getInt("columns") < 3 || j.getInt("columns") > 6) throw new IOException("columns: 3–6");
        if (j.getInt("keyboardHeight") < 28 || j.getInt("keyboardHeight") > 64) throw new IOException("keyboardHeight: 28–64");
        JSONArray extras = j.getJSONArray("extraKeys");
        if (extras.length() > 24 || extras.length() < 1) throw new IOException("extraKeys: 1–24");
        for (int i = 0; i < extras.length(); i++) {
            String s = extras.getString(i);
            if (s.isEmpty() || s.length() > 8 || s.matches(".*[\\p{Cntrl}].*")) throw new IOException("Invalid key");
        }
        return new Prefs(j);
    }
    public static Prefs get(Context c) {
        try { return parse(read(new AtomicFile(new File(c.getFilesDir(), "config.json")).openRead(), 16384)); }
        catch (Exception e) { try { return parse(DEFAULT); } catch (Exception impossible) { throw new IllegalStateException(impossible); } }
    }
    public void save(Context c) throws Exception {
        parse(json.toString());
        atomic(new File(c.getFilesDir(), "config.previous.json"), get(c).json.toString(2));
        atomic(new File(c.getFilesDir(), "config.json"), json.toString(2));
    }
    public static void atomic(File file, String text) throws IOException {
        AtomicFile a = new AtomicFile(file); FileOutputStream out = null;
        try { out = a.startWrite(); out.write(text.getBytes(StandardCharsets.UTF_8)); a.finishWrite(out); }
        catch (IOException e) { if (out != null) a.failWrite(out); throw e; }
    }
    public boolean ru() { String l = json.optString("language"); return l.equals("ru") || (l.equals("auto") && Locale.getDefault().getLanguage().equals("ru")); }
    public String t(String ru, String en) { return ru() ? ru : en; }
    public int accent() { return Color.parseColor(json.optString("accent")); }
    public static String read(InputStream input, int max) throws IOException {
        if (input == null) throw new IOException("No input");
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) != -1) { if (out.size() + n > max) throw new IOException("File too large / Файл слишком большой"); out.write(b, 0, n); }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
