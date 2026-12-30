package dev.mobileterminal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Uses the existing Home sample. No polling or animation in the widget. */
final class HomeMeter extends LinearLayout {
    private final TextView value,title;
    private final LinearLayout text;
    private int mode=-1;
    private final Ring ring;
    HomeMeter(Context c,String name,int icon,int color){
        super(c);setGravity(Gravity.CENTER_VERTICAL);setPadding(Ui.dp(c,14),0,Ui.dp(c,8),0);
        ring=new Ring(c,icon,color);
        addView(ring,Ui.dp(c,38),Ui.dp(c,38));
        text=new LinearLayout(c);text.setOrientation(VERTICAL);text.setPadding(Ui.dp(c,10),0,0,0);
        title=Ui.text(c,name,12,Ui.tint(Ui.TEXT,Ui.BG,.22f));title.setSingleLine();
        title.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        text.addView(title,new LayoutParams(-1,Ui.dp(c,19)));
        value=Ui.text(c,"—",19,Ui.TEXT);value.setSingleLine();
        value.setAutoSizeTextTypeUniformWithConfiguration(13,20,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        text.addView(value,new LayoutParams(-1,Ui.dp(c,26)));addView(text,new LayoutParams(0,-2,1));
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        Context c=getContext();int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);
        if(MeasureSpec.getMode(heightSpec)==MeasureSpec.EXACTLY){
            boolean tile=w<Ui.dp(c,116);
            int next=tile?(h>=Ui.dp(c,92)?4:h>=Ui.dp(c,50)?5:6):(h<Ui.dp(c,50)?1:0)+(w<Ui.dp(c,150)?2:0);
            if(next!=mode){
                mode=next;boolean narrow=mode>=2,compact=tile?mode!=4:mode%2==1;
                setOrientation(tile?VERTICAL:HORIZONTAL);setGravity(Gravity.CENTER);
                text.setLayoutParams(tile?new LayoutParams(-1,-2):new LayoutParams(0,-2,1));
                value.setGravity(tile?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);title.setGravity(value.getGravity());
                int pad=Ui.dp(c,tile?3:narrow||compact?6:12),diameter=Ui.dp(c,compact?24:narrow?28:38);
                setPadding(pad,0,pad,0);text.setPadding(Ui.dp(c,tile?0:narrow||compact?5:9),0,0,0);
                ring.setVisibility(mode==6?GONE:VISIBLE);
                ring.getLayoutParams().width=ring.getLayoutParams().height=diameter;
                title.setVisibility(compact?GONE:VISIBLE);
                title.setAutoSizeTextTypeUniformWithConfiguration(8,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                value.setAutoSizeTextTypeUniformWithConfiguration(9,tile?15:compact?16:20,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            }
        }
        super.onMeasure(widthSpec,heightSpec);
    }
    void show(String label,float fraction){
        if(!label.contentEquals(value.getText()))value.setText(label);
        int progress=Math.round(360*Math.max(0,Math.min(1,fraction)));
        if(ring.sweep!=progress){ring.sweep=progress;ring.invalidate();}
    }
    private static final class Ring extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.drawable.Drawable icon;
        final int color;
        int sweep;
        Ring(Context c,int id,int tint){
            super(c);color=tint;icon=Ui.icon(c,id,tint,20);paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeWidth(Ui.dp(c,3));
        }
        @Override protected void onDraw(Canvas canvas){
            float mid=getWidth()/2f,pad=paint.getStrokeWidth()/2+1;
            paint.setColor((color&0xffffff)|0x34000000);canvas.drawCircle(mid,mid,mid-pad,paint);
            paint.setColor(color);canvas.drawArc(pad,pad,getWidth()-pad,getHeight()-pad,-90,sweep,false,paint);
            float scale=Math.min(1,(getWidth()-2*paint.getStrokeWidth()-Ui.dp(getContext(),4))/icon.getBounds().width());
            canvas.save();canvas.translate(mid,mid);canvas.scale(scale,scale);canvas.translate(-icon.getBounds().width()/2f,-icon.getBounds().height()/2f);icon.draw(canvas);canvas.restore();
        }
    }
}
