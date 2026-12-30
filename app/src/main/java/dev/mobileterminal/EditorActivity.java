package dev.mobileterminal;

import android.app.*;
import android.os.Bundle;
import android.widget.*;
import java.io.*;

public class EditorActivity extends Activity {
    private EditText editor;private String project,path,saved;private ProjectStore store;private Prefs p;
    @Override public void onCreate(Bundle state){super.onCreate(state);p=Prefs.get(this);project=getIntent().getStringExtra("project");path=getIntent().getStringExtra("path");LinearLayout root=Ui.page(this,project+" / "+path);
        editor=Ui.edit(this,"");editor.setTypeface(android.graphics.Typeface.MONOSPACE);editor.setTextSize(14);editor.setGravity(android.view.Gravity.TOP);editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);editor.setHorizontallyScrolling(true);editor.setSaveEnabled(false);root.addView(editor,new LinearLayout.LayoutParams(-1,0,1));
        try{store=new ProjectStore(new File(getFilesDir(),"projects"));saved=store.read(project,path);File draft=draft();editor.setText(draft.isFile()?Prefs.read(new FileInputStream(draft),ProjectStore.MAX_FILE):saved);if(draft.isFile())Ui.toast(this,p.t("Черновик восстановлен","Draft restored"));}catch(Exception e){Ui.error(this,e);editor.setEnabled(false);}
        root.addView(Ui.button(this,p.t("Сохранить · предыдущая версия останется в .history","Save · previous version stays in .history"),()->save()));
        root.addView(Ui.button(this,p.t("Предыдущие версии файла","Previous file versions"),()->versions()));
    }
    private void versions(){try{java.util.List<String> versions=store.versions(project,path);if(versions.isEmpty()){Ui.toast(this,p.t("Версий пока нет","No versions yet"));return;}String[] labels=new String[versions.size()];for(int i=0;i<labels.length;i++){String id=versions.get(i);long time=Long.parseLong(id.substring(37,id.indexOf('-',37)));labels[i]=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",java.util.Locale.getDefault()).format(new java.util.Date(time));}new AlertDialog.Builder(this).setTitle(p.t("Открыть версию в редакторе","Load version into editor")).setItems(labels,(d,i)->{try{String text=store.version(project,path,versions.get(i));new AlertDialog.Builder(this).setMessage(p.t("Заменить текст редактора этой версией? Файл изменится только после сохранения.","Replace editor contents with this version? The file changes only after saving.")).setPositiveButton("OK",(a,b)->editor.setText(text)).setNegativeButton(android.R.string.cancel,null).show();}catch(Exception e){Ui.error(this,e);}}).show();}catch(Exception e){Ui.error(this,e);}}
    private File draft() throws IOException {File d=new File(getFilesDir(),"drafts");if(!d.isDirectory()&&!d.mkdirs())throw new IOException("Cannot create draft directory");return new File(d,java.util.UUID.nameUUIDFromBytes((project+"/"+path).getBytes(java.nio.charset.StandardCharsets.UTF_8))+".txt");}
    private void save(){try{store.write(project,path,editor.getText().toString());saved=editor.getText().toString();java.nio.file.Files.deleteIfExists(draft().toPath());Ui.toast(this,p.t("Сохранено","Saved"));}catch(Exception e){Ui.error(this,e);}}
    @Override protected void onPause(){if(editor!=null&&editor.isEnabled()&&saved!=null&&!saved.equals(editor.getText().toString()))try{Prefs.atomic(draft(),editor.getText().toString());}catch(Exception e){Ui.toast(this,p.t("Не удалось сохранить черновик","Could not save draft"));}super.onPause();}
    @Override public void onBackPressed(){if(saved!=null&&!saved.equals(editor.getText().toString()))new AlertDialog.Builder(this).setMessage(p.t("Сохранить изменения? Черновик также сохраняется автоматически.","Save changes? A draft is also saved automatically.")).setPositiveButton(p.t("Сохранить","Save"),(d,w)->{save();if(saved.equals(editor.getText().toString()))finish();}).setNegativeButton(p.t("Оставить черновик","Keep draft"),(d,w)->finish()).setNeutralButton(android.R.string.cancel,null).show();else super.onBackPressed();}
}
