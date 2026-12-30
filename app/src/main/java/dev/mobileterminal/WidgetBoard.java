package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import java.util.*;

/** Two columns by three rows. Only the arrangement is persisted; pixels follow the current window. */
final class WidgetBoard extends ViewGroup {
    static final int CLOCK=0,RAM=1,BATTERY=2,DISK=3,TEMP=4,COOP=5;
    private static final String DEFAULT="[[0,0,2,1],[1,4,1,1],[2,5,1,1]]";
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

    private static final class Item {
        int type,cell,w,h;View view;
        Item(int type,int cell,int w,int h){this.type=type;this.cell=cell;this.w=w;this.h=h;}
        int mask(int at){
            if(at<0||at>=6||w<1||w>2||h<1||h>2||at%2+w>2||at/2+h>3)return 0;
            int row=(w==2?3:1)<<at;return h==1?row:row|(row<<2);
        }
    }
    WidgetBoard(Activity a,Prefs p,int glass){
        super(a);activity=a;prefs=p;this.glass=glass;saved=a.getSharedPreferences("home-widgets",0);
        names=new String[]{p.t("Часы","Clock"),p.t("ОЗУ свободно","RAM free"),p.t("Заряд","Battery"),p.t("Место на диске","Free space"),p.t("Темп. батареи","Battery temp"),"Co-op"};
        setWillNotDraw(false);guide.setStyle(Paint.Style.STROKE);guide.setStrokeWidth(dp(2));
        setOnLongClickListener(v->{manage();return true;});
        load(saved.getString("layout",DEFAULT));rebuild();
    }
    private int dp(int n){return Ui.dp(activity,n);}
    private void load(String json){
        items.clear();int used=0;Set<Integer> kinds=new HashSet<>();
        try{
            JSONArray array=new JSONArray(json);
            for(int i=0;i<array.length();i++){
                JSONArray a=array.getJSONArray(i);Item item=new Item(a.getInt(0),a.getInt(1),a.getInt(2),a.getInt(3));int mask=item.mask(item.cell);
                if(mask==0||(mask&used)!=0||item.type<0||item.type>=names.length||!kinds.add(item.type))throw new IllegalArgumentException();
                items.add(item);used|=mask;
            }
        }catch(Exception bad){if(!DEFAULT.equals(json))load(DEFAULT);}
    }
    private void save(){
        JSONArray layout=new JSONArray();for(Item i:items)layout.put(new JSONArray().put(i.type).put(i.cell).put(i.w).put(i.h));
        saved.edit().putString("layout",layout.toString()).apply();rebuild();
    }
    private void rebuild(){
        removeAllViews();
        for(Item i:items){
            View view;
            if(i.type==CLOCK){
                TextClock clock=new TextClock(activity);clock.setFormat12Hour("HH:mm");clock.setFormat24Hour("HH:mm");clock.setTypeface(Ui.medium(activity));
                clock.setLetterSpacing(-.055f);clock.setIncludeFontPadding(false);clock.setSingleLine();clock.setGravity(Gravity.CENTER_VERTICAL|(i.w==1?Gravity.CENTER_HORIZONTAL:Gravity.START));clock.setTextColor(Ui.TEXT);
                clock.setAutoSizeTextTypeUniformWithConfiguration(12,i.h==1?88:124,1,TypedValue.COMPLEX_UNIT_DIP);view=clock;
            }else{
                int[] icons={0,R.drawable.ic_memory,R.drawable.ic_battery_saver,R.drawable.ic_folder,R.drawable.ic_monitor_heart,R.drawable.ic_link};
                int color=i.type==BATTERY?(Ui.BG==0xffeeeade?0xff206446:0xff9ee8c7):Ui.tint(prefs.accent(),Ui.TEXT,.25f);
                view=new HomeMeter(activity,names[i.type],icons[i.type],color);view.setBackground(Ui.surface(activity,glass,22));
            }
            view.setContentDescription(i.type==RAM?prefs.t("Монитор ресурсов","Resource monitor"):names[i.type]);
            view.setOnClickListener(v->{if(i.type==COOP)activity.startActivity(new Intent(activity,LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));else Ui.open(activity,MonitorActivity.class);});
            view.setOnLongClickListener(v->{
                if(!v.isPressed()){edit(i);return true;}
                moving=i;target=i.cell;moved=false;v.setAlpha(.8f);v.setTranslationZ(dp(8));invalidate();return true;
            });
            i.view=view;addView(view,new LayoutParams(-1,-1));
        }
        if(last!=null)update(last);requestLayout();invalidate();
    }
    void update(ResourceMonitor.Sample s){
        last=s;
        for(Item i:items){
            if(!(i.view instanceof HomeMeter))continue;
            HomeMeter meter=(HomeMeter)i.view;
            switch(i.type){
                case RAM:meter.show(gb(s.available),s.total>0?s.available/(float)s.total:0);break;
                case BATTERY:meter.show(s.battery<0?"—":s.battery+"%",s.battery/100f);break;
                case DISK:meter.show(gb(s.storageFree),s.storageTotal>0?s.storageFree/(float)s.storageTotal:0);break;
                case TEMP:meter.show(Double.isNaN(s.batteryTemperature)?"—":String.format(Locale.ROOT,"%.1f °C",s.batteryTemperature),(float)s.batteryTemperature/60);break;
                case COOP:meter.show(LinkActivity.active?prefs.t("Активен","Active"):prefs.t("Выключен","Off"),LinkActivity.active?1:0);break;
            }
        }
    }
    private String gb(long bytes){return bytes<0?"—":String.format(Locale.ROOT,prefs.t("%.1f ГБ","%.1f GB"),bytes/1073741824d);}
    private Rect bounds(int cell,int w,int h){
        int gap=Math.min(dp(5),getMeasuredHeight()/36),x=cell%2,y=cell/2;
        return new Rect(x*getMeasuredWidth()/2+(x==0?0:gap),y*getMeasuredHeight()/3+gap,(x+w)*getMeasuredWidth()/2-(x+w==2?0:gap),(y+h)*getMeasuredHeight()/3-gap);
    }
    @Override protected void onMeasure(int width,int height){
        setMeasuredDimension(MeasureSpec.getSize(width),MeasureSpec.getSize(height));
        for(Item i:items){Rect r=bounds(i.cell,i.w,i.h);i.view.measure(MeasureSpec.makeMeasureSpec(r.width(),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(r.height(),MeasureSpec.EXACTLY));}
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        for(Item i:items){Rect r=bounds(i.cell,i.w,i.h);i.view.layout(r.left,r.top,r.right,r.bottom);}
    }
    @Override protected void onDraw(Canvas canvas){
        if(moving==null)return;
        for(int i=0;i<7;i++){
            Rect r=i==6?bounds(target,moving.w,moving.h):bounds(i,1,1);
            guide.setColor(i==6?prefs.accent():(Ui.TEXT&0xffffff)|0x50000000);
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
            int x=Math.min(2-item.w,Math.round(v.getX()*2/Math.max(1,getWidth())));
            int y=Math.min(3-item.h,Math.round(v.getY()*3/Math.max(1,getHeight())));
            target=2*y+x;invalidate();return true;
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
    // Try the previous locations first, then any free cell. Six cells bound the search.
    private boolean fit(int index,int occupied,Item fixed,int previous){
        if(index==items.size())return true;Item item=items.get(index);if(item==fixed)return fit(index+1,occupied,fixed,previous);
        int original=item.cell;
        for(int i=-2;i<6;i++){
            int at=i==-2?original:i==-1?previous:i,mask=item.mask(at);
            if(mask==0||(occupied&mask)!=0)continue;
            item.cell=at;if(fit(index+1,occupied|mask,fixed,previous))return true;
        }
        item.cell=original;return false;
    }
    private void arrange(Item i,int cell,int w,int h){
        int oldW=i.w,oldH=i.h,oldCell=i.cell;i.w=w;i.h=h;
        int preferred=Math.min(2-w,cell%2)+2*Math.min(3-h,cell/2);
        for(int at=-1;at<(oldW==w&&oldH==h?0:6);at++){
            i.cell=at<0?preferred:at;int mask=i.mask(i.cell);
            if(mask!=0&&fit(0,mask,i,oldCell)){save();return;}
        }
        i.cell=oldCell;i.w=oldW;i.h=oldH;full();
    }
    private void full(){Ui.toast(activity,prefs.t("Нет места. Уменьши или убери другой виджет.","No space. Shrink or remove another widget."));}
    void manage(){
        ArrayList<String> labels=new ArrayList<>();labels.add(prefs.t("Добавить виджет","Add widget"));
        for(Item i:items)labels.add(names[i.type]+"   ·   "+i.w+" × "+i.h);
        labels.add(prefs.t("Вернуть исходный вид","Restore defaults"));
        new AlertDialog.Builder(activity).setTitle(prefs.t("Виджеты MOTE","MOTE widgets")).setItems(labels.toArray(new String[0]),(d,n)->{
            if(n==0)choose(null);else if(n<=items.size())edit(items.get(n-1));
            else new AlertDialog.Builder(activity).setMessage(prefs.t("Вернуть исходное расположение виджетов?","Restore the original widget layout?"))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(a,k)->{load(DEFAULT);save();}).show();
        }).show();
    }
    private void choose(Item replace){
        List<String> choices=new ArrayList<>(Arrays.asList(names));int used=0;
        for(Item i:items){choices.remove(names[i.type]);used|=i.mask(i.cell);}
        if(choices.isEmpty()||replace==null&&used==63){full();return;}
        int first=Integer.numberOfTrailingZeros(~used);
        new AlertDialog.Builder(activity).setTitle(prefs.t("Выбери виджет","Choose widget")).setItems(choices.toArray(new String[0]),(d,n)->{
            int type=Arrays.asList(names).indexOf(choices.get(n));if(replace==null)items.add(new Item(type,first,1,1));else replace.type=type;save();
        }).show();
    }
    private void edit(Item item){
        String[] actions={"1 × 1","2 × 1","1 × 2","2 × 2",prefs.t("Заменить","Replace"),prefs.t("Убрать","Remove")};
        new AlertDialog.Builder(activity).setTitle(names[item.type]+" · "+item.w+" × "+item.h).setItems(actions,(d,n)->{
            if(n<4)arrange(item,item.cell,1+n%2,1+n/2);else if(n==4)choose(item);else{items.remove(item);save();}
        }).show();
    }
}
