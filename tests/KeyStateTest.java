package dev.mobileterminal;

public final class KeyStateTest {
    private static int checks;
    private static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    public static void main(String[] args){KeyState s=new KeyState();
        check(s.text("abc Привет").equals("abc Привет"),"Unmodified text preserved");
        check(s.toggle("SHIFT")&&s.active("SHIFT"),"Shift toggles");
        check(s.text("abc привет").equals("ABC ПРИВЕТ"),"Shift RU/EN");
        check(s.text("1234567890-=[]\\;',./`").equals("!@#$%^&*()_+{}|:\"<>?~"),"Shift punctuation");
        s.consume();check(!s.shift,"One-shot Shift");s.toggle("CAPS");
        check(s.text("abc привет 123").equals("ABC ПРИВЕТ 123"),"Caps only letters");
        s.consume();check(s.caps,"Caps survives consume");s.toggle("SHIFT");
        check(s.text("ABC ПРИВЕТ").equals("abc привет"),"Caps+Shift lowers");
        s.toggle("CTRL");s.toggle("ALT");check(s.ctrl&&s.alt&&s.shift,"Combined modifiers");
        s.consume();check(!s.transientActive()&&s.caps,"Consume all one-shot modifiers, keep Caps");
        s.toggle("CAPS");check(!s.caps,"Caps release");check(!s.toggle("DEL"),"Delete is not a modifier");
        check(KeyState.shortcut("йцукенгшщзхъфывапролджэячсмитьбюё").equals("qwertyuiop[]asdfghjkl;'zxcvbnm,.`"),"RU physical shortcuts");
        check(KeyState.shortcut("СФ").equals("ca"),"Ctrl+C/Ctrl+A in RU");
        check(KeyState.control('c')==3&&KeyState.control('C')==3,"Ctrl+C");
        check(KeyState.control('a')==1,"Ctrl+A");check(KeyState.control(' ')==0,"Ctrl+Space");
        check(KeyState.control('[')==27,"Ctrl+[");check(KeyState.control('\\')==28,"Ctrl+backslash");
        check(KeyState.control(']')==29,"Ctrl+]");check(KeyState.control('^')==30,"Ctrl+^");
        check(KeyState.control('_')==31,"Ctrl+_");check(KeyState.control('8')==127,"Ctrl+8");
        check(KeyState.label("LEFT").equals("←")&&KeyState.label("SHIFT").equals("Shift"),"Compact labels");
        System.out.println("PASS: "+checks+" keyboard modifier checks");
    }
}
