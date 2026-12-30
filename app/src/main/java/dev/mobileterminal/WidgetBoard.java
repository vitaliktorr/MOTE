package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import java.util.*;

/** Cell zero is the bottom left corner of the common Home grid. */
final class WidgetBoard extends ViewGroup {
    static final int CLOCK=0,RAM=1,BATTERY=2,DISK=3,TEMP=4,COOP=5,MONITOR=6;
    private static final String SPLIT_DEFAULT="[[0,0,2,1],[1,4,1,1],[2,5,1,1]]";
    private final int columns;
    private int rows,measuredRows,attempts;
    private final Activity activity;
    private final Prefs prefs;
    private final SharedPreferences saved;
    private final List<Item> items=new ArrayList<>();
    private final String[] names;
    private final Paint guide=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int glass;
    private ResourceMonitor.Sample last;
    private Item moving;
    private float downX,downY;
    private int target;
    private boolean moved;

    private final class Item {
        int type,cell,w,h;View view;LiveSpec live;
        String label(){return live==null?names[type]:live.title;}
        Item(int type,int cell,int w,int h){this.type=type;this.cell=cell;this.w=w;this.h=h;}
        long mask(int at){
            if(at<0||at>=cells()||w<1||w>columns||h<1||h>2||at%columns+w>columns||at/columns+h>rows)return 0;
            long row=((1L<<w)-1)<<at;return h==1?row:row|(row<<columns);
        }
    }
    private int cells(){return columns*rows;}
    int rowCount(){return rows;}
    long occupied(){long used=0;for(Item i:items)used|=i.mask(i.cell);return used;}
    private long shortcuts(){return activity instanceof HomeActivity?((HomeActivity)activity).visibleShortcuts():0;}
    WidgetBoard(Activity a,Prefs p,int glass,int columns){
        super(a);activity=a;prefs=p;this.glass=glass;this.columns=columns;saved=a.getSharedPreferences("home-widgets",0);
        names=names(p);
        setWillNotDraw(false);guide.setStyle(Paint.Style.STROKE);guide.setStrokeWidth(dp(2));
        setOnLongClickListener(v->{manage();return true;});
    }
    static String[] names(Prefs p){return new String[]{p.t("Часы","Clock"),p.t("ОЗУ свободно","RAM free"),p.t("Заряд","Battery"),p.t("Место на диске","Free space"),p.t("Темп. батареи","Battery temp"),"Co-op",p.t("Монитор ресурсов","Resource monitor")};}
    private int dp(int n){return Ui.dp(activity,n);}
    private void defaults(){
        items.clear();rows=measuredRows;
        items.add(new Item(CLOCK,(rows-1)*columns,2,1));
        items.add(new Item(MONITOR,activity instanceof HomeActivity?columns:0,columns,1));
    }
    private void load(){
        rows=measuredRows;items.clear();Set<Integer> kinds=new HashSet<>();Set<String> ids=new HashSet<>();
        boolean legacy=!saved.contains("grid");
        String json=legacy?saved.getString("layout",SPLIT_DEFAULT):saved.getString("grid","");
        if(legacy&&SPLIT_DEFAULT.equals(json)){defaults();return;}
        try{
            JSONArray array=new JSONArray(json);
            int cols=legacy?2:array.getInt(0),oldRows=legacy?3:array.getInt(1);
            if(cols<2||cols>6||oldRows<3||oldRows>10)throw new IllegalArgumentException();
            for(int i=legacy?0:2;i<array.length();i++){
                JSONArray a=array.getJSONArray(i);
                int type=a.getInt(0),pos=a.getInt(1),w=a.getInt(2),h=a.getInt(3);
                LiveSpec live=type==LiveSpec.TYPE?LiveSpec.from(a):null;
                if(live==null?(type<0||type>=names.length||!kinds.add(type)):(!ids.add(live.id)||ids.size()>LiveSpec.LIMIT))throw new IllegalArgumentException();
                if(pos<0||pos>=cols*oldRows||w<1||w+pos%cols>cols||h<1||h>2||pos/cols+h>oldRows)throw new IllegalArgumentException();
                int y=legacy?oldRows-h-pos/cols:pos/cols;
                int width=w==cols?columns:legacy?columns/2:Math.min(w,columns);
                int x=pos%cols+w==cols?columns-width:Math.min(pos%cols,columns-width);
                if(y+h==oldRows)y=rows-h;
                else if(activity instanceof HomeActivity&&!saved.getBoolean("sharedGrid",false))y++;
                Item item=new Item(type,Math.min(y,rows-h)*columns+x,width,h);item.live=live;items.add(item);
            }
            // Reflow for a shorter window without overwriting the saved arrangement.
            while(!placeOthers(null,0,-1))if(++rows>10)throw new IllegalArgumentException();
        }catch(Exception bad){defaults();}
    }
    JSONArray snapshot(){
        JSONArray layout=new JSONArray().put(columns).put(rows);
        for(Item i:items){
            JSONArray a=new JSONArray().put(i.type).put(i.cell).put(i.w).put(i.h);
            if(i.live!=null)a.put(i.live.id).put(i.live.spec);layout.put(a);
        }
        return layout;
    }
    private void save(){
        saved.edit().putString("grid",snapshot().toString()).putBoolean("sharedGrid",true).apply();rebuild(false);
        if(activity instanceof HomeActivity)((HomeActivity)activity).gridChanged();
    }
    private HomeMeter meter(int type){
        int[] icons={0,R.drawable.ic_memory,R.drawable.ic_battery_saver,R.drawable.ic_folder,R.drawable.ic_monitor_heart,R.drawable.ic_link};
        int color=type==BATTERY?(Ui.BG==0xffeeeade?0xff206446:0xff9ee8c7):Ui.tint(prefs.accent(),Ui.TEXT,.25f);
        return new HomeMeter(activity,names[type],icons[type],color);
    }
    private void rebuild(boolean measuring){
        if(measuring)removeAllViewsInLayout();else removeAllViews();
        for(Item i:items){
            View view;
            if(i.live!=null){view=new LiveWidget((HomeActivity)activity,i.live,prefs,false);}
            else if(i.type==CLOCK){
                TextClock clock=new TextClock(activity);clock.setFormat12Hour("HH:mm");clock.setFormat24Hour("HH:mm");clock.setTypeface(Ui.medium(activity));
                clock.setLetterSpacing(-.045f);clock.setIncludeFontPadding(false);clock.setSingleLine();clock.setGravity(Gravity.CENTER);clock.setTextColor(Ui.TEXT);
                clock.setAutoSizeTextTypeUniformWithConfiguration(12,i.w==1?28:56,1,TypedValue.COMPLEX_UNIT_DIP);view=clock;
            }else if(i.type==MONITOR){
                LinearLayout panel=new LinearLayout(activity);boolean stacked=i.w==2&&i.h==2;
                panel.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
                for(int type:new int[]{RAM,BATTERY})panel.addView(meter(type),new LinearLayout.LayoutParams(stacked?-1:0,stacked?0:-1,1));
                panel.setBackground(Ui.surface(activity,glass,26));view=panel;
            }else{
                view=meter(i.type);view.setBackground(Ui.surface(activity,glass,i.w==1?18:22));
            }
            if(i.live==null){
                view.setContentDescription(names[i.type]);
                view.setOnClickListener(v->{if(i.type==COOP)activity.startActivity(new Intent(activity,LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));else Ui.open(activity,MonitorActivity.class);});
            }
            view.setOnLongClickListener(v->{
                if(!v.isPressed()){edit(i);return true;}
                moving=i;target=i.cell;moved=false;v.setAlpha(.8f);v.setTranslationZ(dp(8));invalidate();return true;
            });
            i.view=view;
            if(measuring)addViewInLayout(view,-1,new LayoutParams(-1,-1),true);else addView(view,new LayoutParams(-1,-1));
        }
        if(last!=null)update(last);if(!measuring)requestLayout();invalidate();
    }
    void liveEnabled(boolean enabled){for(Item i:items)if(i.view instanceof LiveWidget)((LiveWidget)i.view).enabled(enabled);}
    void update(ResourceMonitor.Sample s){
        last=s;
        for(Item i:items){
            if(i.live!=null)((LiveWidget)i.view).update(s);
            else if(i.type==MONITOR){
                LinearLayout panel=(LinearLayout)i.view;
                updateMeter((HomeMeter)panel.getChildAt(0),RAM,s);
                updateMeter((HomeMeter)panel.getChildAt(1),BATTERY,s);
            }else if(i.view instanceof HomeMeter)updateMeter((HomeMeter)i.view,i.type,s);
        }
    }
    private void updateMeter(HomeMeter meter,int type,ResourceMonitor.Sample s){
            switch(type){
                case RAM:meter.show(gb(s.available),s.total>0?s.available/(float)s.total:0);break;
                case BATTERY:meter.show(s.battery<0?"—":s.battery+"%",s.battery/100f);break;
                case DISK:meter.show(gb(s.storageFree),s.storageTotal>0?s.storageFree/(float)s.storageTotal:0);break;
                case TEMP:meter.show(Double.isNaN(s.batteryTemperature)?"—":String.format(Locale.ROOT,"%.1f °C",s.batteryTemperature),(float)s.batteryTemperature/60);break;
                case COOP:meter.show(LinkActivity.active?prefs.t("Активен","Active"):prefs.t("Выключен","Off"),LinkActivity.active?1:0);break;
            }
    }
    private String gb(long bytes){return bytes<0?"—":String.format(Locale.ROOT,prefs.t("%.1f ГБ","%.1f GB"),bytes/1073741824d);}
    private Rect bounds(int cell,int w,int h){
        int width=getMeasuredWidth(),height=getMeasuredHeight(),x=cell%columns,y=cell/columns;
        int gap=Math.min(dp(4),Math.min(height/rows,width/columns)/8);
        return new Rect(x*width/columns+gap,height-(y+h)*height/rows+gap,(x+w)*width/columns-gap,height-y*height/rows-gap);
    }
    @Override protected void onMeasure(int width,int height){
        setMeasuredDimension(MeasureSpec.getSize(width),MeasureSpec.getSize(height));
        int count=Math.max(3,Math.min(10,Math.round(getMeasuredHeight()/(float)dp(activity instanceof HomeActivity?88:76))));
        if(measuredRows!=count){cancelMove();measuredRows=count;load();rebuild(true);}
        for(Item i:items){Rect r=bounds(i.cell,i.w,i.h);i.view.measure(MeasureSpec.makeMeasureSpec(r.width(),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(r.height(),MeasureSpec.EXACTLY));}
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        for(Item i:items){Rect r=bounds(i.cell,i.w,i.h);i.view.layout(r.left,r.top,r.right,r.bottom);}
    }
    @Override protected void onDraw(Canvas canvas){
        if(moving==null)return;
        for(int i=0;i<=cells();i++){
            Rect r=i==cells()?bounds(target,moving.w,moving.h):bounds(i,1,1);
            guide.setColor(i==cells()?prefs.accent():(Ui.TEXT&0xffffff)|0x50000000);
            canvas.drawRoundRect(r.left+2,r.top+2,r.right-2,r.bottom-2,dp(16),dp(16),guide);
        }
    }
    boolean dragging(){return moving!=null;}
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){cancelMove();downX=e.getX();downY=e.getY();}
        if(moving==null)return super.dispatchTouchEvent(e);
        Item item=moving;View v=item.view;
        if(action==MotionEvent.ACTION_MOVE){
            float dx=e.getX()-downX,dy=e.getY()-downY;
            if(Math.hypot(dx,dy)>dp(8))moved=true;
            v.setTranslationX(Math.max(-v.getLeft(),Math.min(getWidth()-v.getRight(),dx)));
            v.setTranslationY(Math.max(-v.getTop(),Math.min(getHeight()-v.getBottom(),dy)));
            int x=Math.min(columns-item.w,Math.round(v.getX()*columns/Math.max(1,getWidth())));
            int y=Math.min(rows-item.h,Math.round((getHeight()-v.getY()-v.getHeight())*rows/Math.max(1,getHeight())));
            target=columns*Math.max(0,y)+Math.max(0,x);invalidate();return true;
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            super.dispatchTouchEvent(e);cancelMove();
            if(action==MotionEvent.ACTION_UP){if(!moved)edit(item);else arrange(item,target,item.w,item.h);}
        }
        return true;
    }
    void cancelMove(){
        if(moving==null)return;View v=moving.view;moving=null;v.setTranslationX(0);v.setTranslationY(0);v.setTranslationZ(0);v.setAlpha(1);invalidate();
    }
    // Place large items first and bound the search on the UI thread. At most 6 × 10 cells.
    private boolean placeOthers(Item fixed,long occupied,int previous){
        List<Item> rest=new ArrayList<>(items);rest.remove(fixed);int area=Long.bitCount(occupied);
        for(Item item:rest)area+=item.w*item.h;
        if(area>cells()||(activity instanceof HomeActivity&&area==cells()))return false;
        rest.sort((a,b)->b.w*b.h-a.w*a.h);attempts=2048;
        return fit(rest,0,occupied,previous);
    }
    private boolean fit(List<Item> rest,int index,long occupied,int previous){
        if(index==rest.size())return true;Item item=rest.get(index);
        int original=item.cell;
        for(int i=-2;i<cells()&&attempts>0;i++){
            int at=i==-2?original:i==-1?previous:i;if(i>=-1&&at==original||i>=0&&at==previous)continue;
            long mask=item.mask(at);
            if(mask==0||(occupied&mask)!=0)continue;
            attempts--;item.cell=at;if(fit(rest,index+1,occupied|mask,previous))return true;
        }
        item.cell=original;return false;
    }
    private void arrange(Item i,int cell,int w,int h){
        int oldW=i.w,oldH=i.h,oldCell=i.cell;i.w=w;i.h=h;
        int preferred=Math.min(columns-w,cell%columns)+columns*Math.min(rows-h,cell/columns);
        for(int at=-1;at<(oldW==w&&oldH==h?0:cells());at++){
            i.cell=at<0?preferred:at;long mask=i.mask(i.cell);
            if(mask!=0&&placeOthers(i,mask,oldCell)){save();return;}
        }
        i.cell=oldCell;i.w=oldW;i.h=oldH;full();
    }
    private void full(){Ui.toast(activity,prefs.t("Нет места. Уменьши или убери другой виджет.","No space. Shrink or remove another widget."));}
    void manage(){
        ArrayList<String> labels=new ArrayList<>();labels.add(prefs.t("Добавить виджет","Add widget"));
        for(Item i:items)labels.add(i.label()+"   ·   "+i.w+" × "+i.h);
        labels.add(prefs.t("Вернуть исходный вид","Restore defaults"));
        if(activity instanceof HomeActivity)labels.add(prefs.t("Рабочий стол · OpenCode","Home · OpenCode"));
        new AlertDialog.Builder(activity).setTitle(prefs.t("Виджеты MOTE","MOTE widgets")).setItems(labels.toArray(new String[0]),(d,n)->{
            if(n==0)choose(null);else if(n<=items.size())edit(items.get(n-1));
            else if(n>items.size()+1)((HomeActivity)activity).editHome();
            else new AlertDialog.Builder(activity).setMessage(prefs.t("Вернуть исходное расположение виджетов?","Restore the original widget layout?"))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(a,k)->{defaults();save();}).show();
        }).show();
    }
    private void choose(Item replace){
        List<String> choices=new ArrayList<>(Arrays.asList(names));
        for(Item i:items)if(i.live==null)choices.remove(names[i.type]);
        if(choices.isEmpty()){full();return;}
        new AlertDialog.Builder(activity).setTitle(prefs.t("Выбери виджет","Choose widget")).setItems(choices.toArray(new String[0]),(d,n)->{
            int type=Arrays.asList(names).indexOf(choices.get(n));
            int width=type==MONITOR?2:1;
            if(replace!=null&&replace.w>=width){replace.type=type;replace.live=null;save();return;}
            Item item=new Item(type,replace==null?0:replace.cell,width,1);
            if(replace!=null)items.remove(replace);
            long used=occupied()|shortcuts();
            for(int at=0;at<cells();at++){
                long mask=item.mask(at);if(mask!=0&&(mask&used)==0){item.cell=at;items.add(item);save();return;}
            }
            if(placeOthers(item,item.mask(0),-1)){item.cell=0;items.add(item);save();return;}
            if(replace!=null)items.add(replace);full();
        }).show();
    }
    boolean receive(int type,int width,int height){
        if(type<0||type>=names.length||width<1||width>6||height<1||height>2||(type==MONITOR&&width<2))return false;
        width=Math.min(width,columns);
        Item old=null;long used=0;
        for(Item i:items)if(i.type==type)old=i;else used|=i.mask(i.cell);
        if(Long.bitCount(used)+width*height>=cells())return false;
        Item item=new Item(type,0,width,height);
        for(int cell=-1;cell<cells()*2;cell++){
            int at=cell<0?(old==null?0:old.cell):cell%cells();long mask=item.mask(at);
            if(cell<cells()&&(mask&shortcuts())!=0)continue;
            if(mask==0||(used&mask)!=0)continue;
            item.cell=at;if(old!=null)items.remove(old);items.add(item);save();return true;
        }
        return false;
    }
    private void edit(Item item){
        LinearLayout sizes=Ui.column(activity);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(item.label()+" · "+item.w+" × "+item.h).setView(sizes)
            .setNegativeButton(prefs.t("Заменить","Replace"),(d,n)->choose(item))
            .setPositiveButton(prefs.t("Убрать","Remove"),(d,n)->{items.remove(item);save();}).create();
        for(int height=1;height<=2;height++){
            LinearLayout row=new LinearLayout(activity);sizes.addView(row);
            for(int width=item.live!=null?Math.max(1,item.live.buttons.length()):item.type==MONITOR?2:1;width<=columns;width++){
                int w=width,h=height;
                Button b=Ui.button(activity,w+" × "+h,()->{dialog.dismiss();arrange(item,item.cell,w,h);});
                b.setSingleLine();b.setAutoSizeTextTypeUniformWithConfiguration(9,15,1,TypedValue.COMPLEX_UNIT_SP);
                if(item.w==w&&item.h==h)b.setTextColor(prefs.accent());
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(b,lp);
            }
        }
        if(item.live!=null)sizes.addView(Ui.text(activity,"  "+item.live.id+" · "+item.live.tap+"\n  "+(item.live.url.isEmpty()?item.live.source:item.live.url),13,Ui.TEXT));
        else sizes.addView(Ui.button(activity,prefs.t("Поделиться","Share"),()->{
            dialog.dismiss();ShareActivity.send(activity,"widget",item.type+":"+item.w+":"+item.h,null);
        }));
        dialog.show();
    }
}
