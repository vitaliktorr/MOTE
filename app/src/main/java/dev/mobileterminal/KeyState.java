package dev.mobileterminal;

/** Shared, Android-independent one-shot modifiers and persistent Caps state. */
final class KeyState {
    boolean ctrl,alt,shift,caps;
    boolean toggle(String key){switch(key){case "CTRL":ctrl=!ctrl;return true;case "ALT":alt=!alt;return true;case "SHIFT":shift=!shift;return true;case "CAPS":caps=!caps;return true;default:return false;}}
    boolean active(String key){switch(key){case "CTRL":return ctrl;case "ALT":return alt;case "SHIFT":return shift;case "CAPS":return caps;default:return false;}}
    boolean transientActive(){return ctrl||alt||shift;}
    void consume(){ctrl=alt=shift=false;}
    int transform(int code){
        if(Character.isLetter(code))return shift&&caps?Character.toLowerCase(code):(shift||caps)?Character.toUpperCase(code):code;
        if(shift){String normal="1234567890-=[]\\;',./`",upper="!@#$%^&*()_+{}|:\"<>?~";int i=normal.indexOf(code);if(i>=0)return upper.charAt(i);}
        return code;
    }
    String text(String raw){StringBuilder out=new StringBuilder();raw.codePoints().forEach(cp->out.appendCodePoint(transform(cp)));return out.toString();}
    static String shortcut(String raw){String ru="йцукенгшщзхъфывапролджэячсмитьбюё",en="qwertyuiop[]asdfghjkl;'zxcvbnm,.`";StringBuilder out=new StringBuilder();raw.codePoints().forEach(cp->{int i=ru.indexOf(Character.toLowerCase(cp));out.appendCodePoint(i>=0?en.charAt(i):cp);});return out.toString();}
    static int control(int cp){if(cp>='a'&&cp<='z')return cp-'a'+1;if(cp>='A'&&cp<='Z')return cp-'A'+1;switch(cp){case ' ':case '2':return 0;case '[':case '3':return 27;case '\\':case '4':return 28;case ']':case '5':return 29;case '^':case '6':return 30;case '_':case '7':case '/':return 31;case '8':return 127;default:return cp;}}
    static String label(String key){switch(key){case "LEFT":return "←";case "RIGHT":return "→";case "UP":return "↑";case "DOWN":return "↓";case "PGUP":return "PgUp";case "PGDN":return "PgDn";default:return key.charAt(0)+key.substring(1).toLowerCase(java.util.Locale.ROOT);}}
}
