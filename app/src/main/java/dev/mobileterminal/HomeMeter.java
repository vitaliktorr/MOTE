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
            int next=h<Ui.dp(c,50)?0:h>=Ui.dp(c,115)?3:w>=Ui.dp(c,220)&&h>=Ui.dp(c,64)?2:1;
            if(w<Ui.dp(c,150))next+=4;
            if(next!=mode){
                mode=next;boolean narrow=mode>=4,compact=mode%4==0,tall=mode%4==3,wide=mode%4==2;
                int pad=Ui.dp(c,narrow||compact?6:12),diameter=Ui.dp(c,compact?22:tall?46:wide?52:narrow?28:36);
                setPadding(pad,0,pad,0);text.setPadding(Ui.dp(c,narrow||compact?5:9),0,0,0);
                ring.getLayoutParams().width=ring.getLayoutParams().height=diameter;
                title.setVisibility(compact?GONE:VISIBLE);title.getLayoutParams().height=Ui.dp(c,tall?26:19);
                title.setAutoSizeTextTypeUniformWithConfiguration(8,tall?17:13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                value.getLayoutParams().height=Ui.dp(c,compact?26:tall?48:wide?36:26);
                value.setAutoSizeTextTypeUniformWithConfiguration(9,compact?16:tall?38:wide?28:20,1,android.util.TypedValue.COMPLEX_UNIT_SP);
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
            canvas.save();canvas.translate(mid-icon.getBounds().width()/2f,mid-icon.getBounds().height()/2f);icon.draw(canvas);canvas.restore();
        }
    }
}
