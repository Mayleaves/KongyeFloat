package com.kongye.floatball;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.function.Consumer;

/** Four edges, four corners and a move handle. Background can be frozen or live. */
final class ResizableCropView extends View {
    private static final float TAN_HALF_ARROW_ANGLE = 0.41421356f; // tan(22.5°)
    private static final int[] EDGE_MODES={CropGeometry.TOP,CropGeometry.RIGHT,CropGeometry.BOTTOM,CropGeometry.LEFT};
    private static final Typeface SIZE_FACE=Typeface.create("monospace",Typeface.NORMAL);
    private final Rect backgroundBounds=new Rect(),labelSource=new Rect();
    private final Path cutout=new Path(),shade=new Path();
    private final float[][] handlePoints=new float[8][2];
    private String sizeLabel;
    private float density;
    private DashPathEffect borderEffect;
    private final Bitmap background;private final boolean live;
    final RectF area=new RectF();private final Paint paint=new Paint(3);private final Path dash=new Path();
    private int handle=-1;private float downX,downY;private float[] original;private boolean creating;
    private Consumer<RectF> changed;
    private boolean subtitleFrame,regionFrame,edgeControls;
    private final android.graphics.drawable.Drawable moveIcon;
    ResizableCropView(Context c,Bitmap background,boolean live){super(c);this.background=background;this.live=live;updateDensity();moveIcon=c.getDrawable(R.drawable.ic_move_area).mutate();moveIcon.setTint(Color.WHITE);setContentDescription("截图选择框，可拖动四边和四角调整大小，拖动中心移动");}
    void setChanged(Consumer<RectF> callback){changed=callback;}
    void useSubtitleFrame(){subtitleFrame=true;}
    void useLongshotControls(){edgeControls=true;updateDensity();setContentDescription("漫画阅读选框，拖动上下左右箭头调整四边，拖动中心移动");}
    void useRegionFrame(){regionFrame=true;}
    void resetSubtitleFrame(){
        area.set(getWidth()*.1f,getHeight()*.35f,getWidth()*.9f,getHeight()*.58f);
        notifyChange();
    }
    void setInitial(Rect source,int sourceW,int sourceH){if(source!=null){area.set(source);initialW=sourceW;initialH=sourceH;}}
    private int initialW,initialH;
    private void updateDensity(){
        float scale=Ui.density(getContext());
        if(scale==density&&(!(live||edgeControls)||borderEffect!=null))return;
        density=scale;
        if(live||edgeControls)borderEffect=new DashPathEffect(new float[]{d(5),d(4)},0);
    }
    @Override protected void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        updateDensity();
    }
    private float d(float n){return Math.round(n*density);}
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        updateDensity();
        backgroundBounds.set(0,0,w,h);
        if(area.isEmpty()){
            if(subtitleFrame)area.set(w*.1f,h*.35f,w*.9f,h*.58f);
            else area.set(w*.1f,h*.3f,w*.9f,h*.7f);
        }
        else if(oldW==0&&initialW>0){area.left*=w/(float)initialW;area.right*=w/(float)initialW;area.top*=h/(float)initialH;area.bottom*=h/(float)initialH;}
        else if(oldW>0&&oldH>0){area.left*=w/(float)oldW;area.right*=w/(float)oldW;area.top*=h/(float)oldH;area.bottom*=h/(float)oldH;}
        notifyChange();
    }
    Rect sourceRect(int width,int height){
        Rect result=new Rect();
        setSourceRect(result,width,height);
        return result;
    }
    private void setSourceRect(Rect result,int width,int height){
        int w=Math.max(1,getWidth()),h=Math.max(1,getHeight());
        result.set(Math.max(0,Math.round(area.left*width/w)),Math.max(0,Math.round(area.top*height/h)),
                Math.min(width,Math.round(area.right*width/w)),Math.min(height,Math.round(area.bottom*height/h)));
    }
    void addTouchRegion(Region region){
        int radius=(int)d(25);
        fillPoints(handlePoints);
        for(int i=0;i<handlePoints.length;i++){
            if(edgeControls&&i%2==0)continue;
            int x=(int)handlePoints[i][0],y=(int)handlePoints[i][1];
            region.op(x-radius,y-radius,x+radius,y+radius,Region.Op.UNION);
        }
        int x=(int)area.centerX(),y=(int)area.centerY();
        region.op(x-radius,y-radius,x+radius,y+radius,Region.Op.UNION);
    }
    // External callers can keep a snapshot. Internal drawing and hit testing reuse the view's buffer.
    float[][] points(){return fillPoints(new float[8][2]);}
    private float[][] fillPoints(float[][] points){
        float inset=live||edgeControls?Math.min(d(32),Math.min(area.width(),area.height())/4):0;
        float bottom=live||edgeControls?Math.min(area.bottom-inset,getHeight()-d(84)):area.bottom;
        points[0][0]=area.left;       points[0][1]=area.top;
        points[1][0]=area.centerX();  points[1][1]=area.top+inset;
        points[2][0]=area.right;      points[2][1]=area.top;
        points[3][0]=area.right-inset;points[3][1]=area.centerY();
        points[4][0]=area.right;      points[4][1]=area.bottom;
        points[5][0]=area.centerX();  points[5][1]=bottom;
        points[6][0]=area.left;       points[6][1]=area.bottom;
        points[7][0]=area.left+inset; points[7][1]=area.centerY();
        return points;
    }
    private int hit(float x,float y){float edge=d(25);if(edgeControls){float[][] p=fillPoints(handlePoints);for(int i=0;i<4;i++)if(Math.hypot(x-p[i*2+1][0],y-p[i*2+1][1])<=edge)return EDGE_MODES[i];return Math.hypot(x-area.centerX(),y-area.centerY())<edge?CropGeometry.MOVE:-1;}boolean withinY=y>=area.top-edge&&y<=area.bottom+edge,withinX=x>=area.left-edge&&x<=area.right+edge;boolean left=withinY&&Math.abs(x-area.left)<edge,right=withinY&&Math.abs(x-area.right)<edge,top=withinX&&Math.abs(y-area.top)<edge,bottom=withinX&&Math.abs(y-area.bottom)<edge;int mode=0;if(left)mode|=CropGeometry.LEFT;else if(right)mode|=CropGeometry.RIGHT;if(top)mode|=CropGeometry.TOP;else if(bottom)mode|=CropGeometry.BOTTOM;if(mode!=0)return mode;if((!live&&area.contains(x,y))||Math.hypot(x-area.centerX(),y-area.centerY())<edge)return CropGeometry.MOVE;return -1;}
    @Override public boolean onTouchEvent(MotionEvent event){float x=clamp(event.getX(),0,getWidth()),y=clamp(event.getY(),0,getHeight());switch(event.getActionMasked()){
        case MotionEvent.ACTION_DOWN->{handle=hit(x,y);creating=handle<0&&!live&&!edgeControls;if(handle<0&&!creating)return false;downX=x;downY=y;original=new float[]{area.left,area.top,area.right,area.bottom};if(creating)area.set(x,y,x,y);return true;}
        case MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP->{if(creating)area.set(Math.min(downX,x),Math.min(downY,y),Math.max(downX,x),Math.max(downY,y));else if(handle>=0){float[] r=CropGeometry.adjust(original,handle,x-downX,y-downY,getWidth(),getHeight(),d(36));area.set(r[0],r[1],r[2],r[3]);}if(event.getActionMasked()==MotionEvent.ACTION_UP){if(area.width()<d(20)||area.height()<d(20)){if(subtitleFrame)area.set(original[0],original[1],original[2],original[3]);else area.set(getWidth()*.1f,getHeight()*.3f,getWidth()*.9f,getHeight()*.7f);}performClick();handle=-1;}notifyChange();return true;}
        case MotionEvent.ACTION_CANCEL->{handle=-1;return true;}
    }return false;}
    private static float clamp(float value,float min,float max){return Math.max(min,Math.min(max,value));}
    private void notifyChange(){
        if(android.os.Build.VERSION.SDK_INT>=29){java.util.ArrayList<Rect> exclusions=new java.util.ArrayList<>(8);int radius=(int)d(24);for(float[] point:fillPoints(handlePoints))exclusions.add(new Rect((int)point[0]-radius,(int)point[1]-radius,(int)point[0]+radius,(int)point[1]+radius));setSystemGestureExclusionRects(exclusions);}
        invalidate();if(changed!=null)changed.accept(new RectF(area));
    }
    @Override public boolean performClick(){super.performClick();return true;}
    @Override protected void onDraw(Canvas canvas){
        if(background!=null&&!background.isRecycled())canvas.drawBitmap(background,null,backgroundBounds,null);
        if(regionFrame){drawRegionFrame(canvas);return;}
        paint.setStyle(Paint.Style.FILL);paint.setColor(live||edgeControls?0xCC000000:0x88000000);canvas.drawRect(0,0,getWidth(),area.top,paint);canvas.drawRect(0,area.bottom,getWidth(),getHeight(),paint);canvas.drawRect(0,area.top,area.left,area.bottom,paint);canvas.drawRect(area.right,area.top,getWidth(),area.bottom,paint);
        if(subtitleFrame){
            paint.setColor(Ui.GREEN);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(d(1.5f));
            canvas.drawRect(area,paint);
            paint.setStrokeWidth(d(2.5f));
            float inset=d(3), length=Math.min(d(10),Math.min(area.width(),area.height())/3);
            dash.reset();
            for(int i=0;i<4;i++){
                boolean left=i%2==0, top=i<2;
                float x=left?area.left+inset:area.right-inset;
                float y=top?area.top+inset:area.bottom-inset;
                dash.moveTo(x+(left?length:-length),y);
                dash.lineTo(x,y);
                dash.lineTo(x,y+(top?length:-length));
            }
            canvas.drawPath(dash,paint);
            return;
        }
        paint.setColor(Ui.GREEN);paint.setStrokeWidth(d(2));paint.setStyle(Paint.Style.STROKE);paint.setPathEffect(borderEffect);canvas.drawRect(area,paint);paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);
        float[][] handles=fillPoints(handlePoints);
        if(live||edgeControls){paint.setStrokeWidth(d(1));canvas.drawLine(area.centerX(),area.top,handles[1][0],handles[1][1],paint);canvas.drawLine(area.right,area.centerY(),handles[3][0],handles[3][1],paint);canvas.drawLine(area.centerX(),area.bottom,handles[5][0],handles[5][1],paint);canvas.drawLine(area.left,area.centerY(),handles[7][0],handles[7][1],paint);}
        for (int i = 0; i < handles.length; i++) {
            if ((live||edgeControls) && i % 2 == 0) continue;
            float x = handles[i][0], y = handles[i][1];
            paint.setColor(live||edgeControls ? Ui.BRAND : Ui.GREEN);
            canvas.drawCircle(x, y, d(live||edgeControls ? 10 : 7), paint);
            if (live||edgeControls) drawEdgeArrow(canvas, x, y, (i / 2) * 90);
        }
        float cx=area.centerX(),cy=area.centerY(),radius=d(13);
        paint.setColor(Ui.toolbar());
        canvas.drawCircle(cx,cy,d(19),paint);
        moveIcon.setBounds(Math.round(cx-radius),Math.round(cy-radius),Math.round(cx+radius),Math.round(cy+radius));
        moveIcon.draw(canvas);
    }

    private void drawEdgeArrow(Canvas canvas, float x, float y, int rotation) {
        float halfLength = d(4);
        float halfWidth = 2 * halfLength * TAN_HALF_ARROW_ANGLE;
        dash.reset();
        dash.moveTo(x - halfWidth, y - halfLength);
        dash.lineTo(x, y + halfLength);
        dash.lineTo(x + halfWidth, y - halfLength);
        dash.close();
        canvas.save();
        canvas.rotate(rotation, x, y);
        paint.setColor(Color.WHITE);
        canvas.drawPath(dash, paint);
        canvas.restore();
    }
    private void drawRegionFrame(Canvas canvas){
        float radius=Math.min(d(18),Math.min(area.width(),area.height())/3);
        cutout.rewind();
        cutout.addRoundRect(area,radius,radius,Path.Direction.CW);
        shade.rewind();
        shade.addRect(0,0,getWidth(),getHeight(),Path.Direction.CW);
        shade.addPath(cutout);
        shade.setFillType(Path.FillType.EVEN_ODD);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x9E09100D);
        canvas.drawPath(shade,paint);
        canvas.save();
        canvas.clipPath(cutout);
        paint.setStrokeWidth(d(.7f));
        paint.setColor(0x33FFFFFF);
        for(int part=1;part<=2;part++){
            float x=area.left+area.width()*part/3,y=area.top+area.height()*part/3;
            canvas.drawLine(x,area.top,x,area.bottom,paint);
            canvas.drawLine(area.left,y,area.right,y,paint);
        }
        canvas.restore();
        float length=Math.min(d(24),Math.min(area.width(),area.height())/3);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xD1FFFFFF);
        paint.setStrokeWidth(d(1.5f));
        canvas.drawLine(area.left+length,area.top,area.right-length,area.top,paint);
        canvas.drawLine(area.left+length,area.bottom,area.right-length,area.bottom,paint);
        canvas.drawLine(area.left,area.top+length,area.left,area.bottom-length,paint);
        canvas.drawLine(area.right,area.top+length,area.right,area.bottom-length,paint);
        paint.setColor(0xFFB5D68E);
        paint.setStrokeWidth(d(4));
        paint.setStrokeCap(Paint.Cap.ROUND);
        dash.rewind();
        dash.moveTo(length,0);
        dash.lineTo(radius,0);
        dash.arcTo(0,0,radius*2,radius*2,270,-90,false);
        dash.lineTo(0,length);
        for(int index=0;index<4;index++){
            boolean left=index%2==0,top=index<2;
            float x=left?area.left:area.right,y=top?area.top:area.bottom;
            float sx=left?1:-1,sy=top?1:-1;
            canvas.save();
            canvas.translate(x,y);
            canvas.scale(sx,sy);
            canvas.drawPath(dash,paint);
            canvas.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        float half=Math.min(d(13),Math.min(area.width(),area.height())/4),thickness=d(2);
        canvas.drawRoundRect(area.centerX()-half,area.top-thickness,area.centerX()+half,area.top+thickness,thickness,thickness,paint);
        canvas.drawRoundRect(area.centerX()-half,area.bottom-thickness,area.centerX()+half,area.bottom+thickness,thickness,thickness,paint);
        canvas.drawRoundRect(area.left-thickness,area.centerY()-half,area.left+thickness,area.centerY()+half,thickness,thickness,paint);
        canvas.drawRoundRect(area.right-thickness,area.centerY()-half,area.right+thickness,area.centerY()+half,thickness,thickness,paint);
        float cx=area.centerX(),cy=area.centerY();
        paint.setColor(0x851E3529);
        canvas.drawCircle(cx,cy,d(19),paint);
        paint.setColor(0xBFFFFFFF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(1.5f));
        canvas.drawCircle(cx,cy,d(19),paint);
        paint.setStyle(Paint.Style.FILL);
        moveIcon.setBounds(Math.round(cx-d(9)),Math.round(cy-d(9)),Math.round(cx+d(9)),Math.round(cy+d(9)));
        moveIcon.draw(canvas);
        drawRegionSize(canvas);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }
    private void drawRegionSize(Canvas canvas){
        int previousWidth=labelSource.width(),previousHeight=labelSource.height();
        setSourceRect(labelSource,background==null?getWidth():background.getWidth(),background==null?getHeight():background.getHeight());
        if(sizeLabel==null||labelSource.width()!=previousWidth||labelSource.height()!=previousHeight)
            sizeLabel="区域截图 · "+labelSource.width()+" × "+labelSource.height()+" px";
        paint.setTypeface(SIZE_FACE);
        paint.setTextSize(Ui.sp(getContext(), 11));
        float width=paint.measureText(sizeLabel)+d(30),height=d(24);
        float x=Math.max(d(6),Math.min(getWidth()-width-d(6),area.left+d(2)));
        float y=area.top-d(30);
        if(y<d(6))y=area.top+d(8);
        paint.setColor(0xE6182A20);
        canvas.drawRoundRect(x,y,x+width,y+height,d(9),d(9),paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d(.7f));
        paint.setColor(0x59B5D68E);
        canvas.drawRoundRect(x,y,x+width,y+height,d(9),d(9),paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF6C945);
        canvas.drawCircle(x+d(10),y+height/2,d(3),paint);
        paint.setColor(0xFFE2F0E4);
        canvas.drawText(sizeLabel,x+d(20),y+height/2-(paint.ascent()+paint.descent())/2,paint);
    }
}
