package com.kongye.floatball;

import android.animation.*;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.animation.*;

/** Native transcription of branding/launch-animation.svg. No WebView or network. */
final class LaunchIntroView extends View {
    private static final int BG=0xFFF4F7F0,INK=0xFF294233,ORB=0xFF85A867;
    private static final float[] ORB_TIMES={0,.6f,.8f,1}, LEAF_TIMES={0,.6f,1};
    private static final float[] SHIFT={600,-30,10,0}, ORB_SCALE={.4f,1.05f,.98f,1}, OPACITY={.5f,1,1};
    private static final float[] ANGLE={-140,50,40}, LEAF_SCALE={.5f,1.05f,1};
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path leaf=new Path();private final Runnable finished;private ValueAnimator animator;private float elapsed;private boolean delivered;
    private final Caption title=new Caption("空叶悬浮球",2020,44,6,INK,Typeface.BOLD);
    private final Caption subtitle=new Caption("LIGHTWEIGHT FLOATING ASSISTANT",2070,22,4,0xFF7F9686,Typeface.NORMAL);
    private final TimeInterpolator smooth=new PathInterpolator(.22f,1,.36f,1),pop=new PathInterpolator(.34f,1.56f,.64f,1),easeOut=new PathInterpolator(0,0,.58f,1);
    LaunchIntroView(Context c,Runnable finished){super(c);this.finished=finished;setContentDescription("空叶开屏动画");setBackgroundColor(BG);leaf.moveTo(540,970);leaf.cubicTo(595,970,610,1050,540,1120);leaf.cubicTo(470,1050,485,970,540,970);leaf.close();}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();animator=ValueAnimator.ofFloat(0,1600);animator.setInterpolator(new LinearInterpolator());animator.setDuration(ValueAnimator.areAnimatorsEnabled()?1600:0);animator.addUpdateListener(a->{elapsed=1600*a.getAnimatedFraction();invalidate();});animator.addListener(new AnimatorListenerAdapter(){private boolean cancelled;@Override public void onAnimationCancel(Animator a){cancelled=true;}@Override public void onAnimationEnd(Animator a){if(!cancelled&&!delivered){delivered=true;post(finished);}}});animator.start();}
    @Override protected void onDetachedFromWindow(){if(animator!=null)animator.cancel();super.onDetachedFromWindow();}
    private float progress(float delay,float duration,TimeInterpolator curve){return curve.getInterpolation(Math.max(0,Math.min(1,(elapsed-delay)/duration)));}
    private float keys(float t,float[] times,float[] values){for(int i=1;i<times.length;i++)if(t<=times[i]){float f=smooth.getInterpolation((t-times[i-1])/(times[i]-times[i-1]));return values[i-1]+(values[i]-values[i-1])*f;}return values[values.length-1];}
    private void fill(int color,float alpha){p.setStyle(Paint.Style.FILL);p.setColor(color);p.setAlpha(Math.round(255*Math.max(0,Math.min(1,alpha))));}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min(getWidth()/1080f,getHeight()/2400f);c.save();c.translate((getWidth()-1080*scale)/2,(getHeight()-2400*scale)/2);c.scale(scale,scale);
        float reveal=progress(600,800,pop);c.save();c.scale(.7f+.3f*reveal,.7f+.3f*reveal,540,1050);c.rotate(-8+8*reveal,540,1050);fill(0xFFD5E3B8,reveal);c.drawRoundRect(360,870,540,1050,40,40,p);fill(0xFFDCE8C6,reveal);c.drawRoundRect(540,1050,720,1230,40,40,p);fill(0xFFF5D042,reveal);c.drawCircle(430,940,45,p);c.restore();
        float t=Math.min(1,elapsed/1400);float shift=keys(t,ORB_TIMES,SHIFT),orbScale=keys(t,ORB_TIMES,ORB_SCALE),opacity=keys(t,LEAF_TIMES,OPACITY);c.save();c.translate(shift,0);c.scale(orbScale,orbScale,540,1050);fill(ORB,.35f*opacity);c.drawCircle(540,1050,145,p);fill(ORB,opacity);c.drawCircle(540,1050,115,p);
        float angle=keys(t,LEAF_TIMES,ANGLE),leafScale=keys(t,LEAF_TIMES,LEAF_SCALE);c.save();c.rotate(angle,540,1050);c.scale(leafScale,leafScale,540,1050);p.setStyle(Paint.Style.STROKE);p.setColor(BG);p.setAlpha(Math.round(255*opacity));p.setStrokeWidth(14);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);c.drawPath(leaf,p);c.drawLine(540,1140,540,1015,p);c.restore();c.restore();
        float fade=progress(900,700,easeOut);
        if(fade>0){c.translate(0,30*(1-fade));title.draw(c,fade);subtitle.draw(c,fade);}
        c.restore();
    }
    // Both captions have fixed spacing in the animation's 1080 x 2400 coordinate system.
    private static final class Caption {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String text;
        private final float baseline;
        private final float[] positions;
        Caption(String text,float baseline,float size,float space,int color,int style){
            this.text=text;this.baseline=baseline;
            paint.setColor(color);paint.setTextSize(size);paint.setTypeface(Typeface.create("sans-serif",style));
            positions=new float[text.length()];
            float left=540-(paint.measureText(text)+space*(text.length()-1))/2;
            for(int i=0;i<text.length();i++){
                positions[i]=left;
                left+=paint.measureText(text,i,i+1)+space;
            }
        }
        void draw(Canvas canvas,float alpha){
            paint.setAlpha(Math.round(255*alpha));
            for(int i=0;i<text.length();i++)canvas.drawText(text,i,i+1,positions[i],baseline,paint);
        }
    }
}
