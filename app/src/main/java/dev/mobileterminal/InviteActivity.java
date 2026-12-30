package dev.mobileterminal;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Only forward validated data, never forward flags, extras or ClipData from an external intent. */
public final class InviteActivity extends Activity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        Intent input=getIntent();setIntent(new Intent());
        try{
            String uri=input.getDataString();
            if(!Intent.ACTION_VIEW.equals(input.getAction())||uri==null||!uri.startsWith(CoopInvite.PREFIX))return;
            CoopInvite invite=CoopInvite.parse(uri);
            if(!Activation.ready(this)){
                Ui.toast(this,Prefs.get(this).t("Сначала открой MOTE и пройди первый запуск. Затем открой ссылку снова.","Finish MOTE setup first, then reopen the link."));
                startActivity(new Intent(this,HomeActivity.class));
                return;
            }
            startActivity(new Intent(this,LinkActivity.class).putExtra("invite",invite.code));
        }catch(Exception invalid){Ui.toast(this,Prefs.get(this).t("Неверное приглашение","Invalid invitation"));}
        finally{finish();}
    }
}
