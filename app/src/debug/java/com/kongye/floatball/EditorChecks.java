package com.kongye.floatball;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import java.io.*;

/** Debug only: synthetic pixels, transforms, annotations, mosaic, and grant-only cache sharing. */
final class EditorChecks {
    static int count;
    static void check(boolean condition,String message){count++;if(!condition)throw new AssertionError(message);}
    static long hash(Bitmap b){long value=1469598103934665603L;for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++)value=(value^b.getPixel(x,y))*1099511628211L;return value;}
    static int red(Bitmap b){int n=0;for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++)if(b.getPixel(x,y)==Color.RED)n++;return n;}
    static void touch(View v,int action,float x,float y){long now=SystemClock.uptimeMillis();MotionEvent e=MotionEvent.obtain(now,now,action,x,y,0);v.onTouchEvent(e);e.recycle();}
    static void stroke(ImageEditView v,String tool,float x,float y,float ex,float ey){v.tool(tool);touch(v,MotionEvent.ACTION_DOWN,x,y);touch(v,MotionEvent.ACTION_MOVE,ex,ey);touch(v,MotionEvent.ACTION_UP,ex,ey);}
    static void drag(ImageEditView view,float x,float y,float endX,float endY,int last) {
        long now=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,last}){
            boolean start=action==MotionEvent.ACTION_DOWN;
            MotionEvent event=MotionEvent.obtain(now,now,action,start?x:endX,start?y:endY,0);
            view.dispatchTouchEvent(event);
            event.recycle();
        }
    }

    static void arrowChecks(ImageEditView view, Bitmap source) {
        view.reset();
        view.color(Color.RED);
        view.width(4);
        stroke(view,"arrow",100,240,380,240);
        view.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY));
        view.layout(0,0,480,320);
        drag(view,380,240,100,40,MotionEvent.ACTION_UP);
        Bitmap output=view.render();
        check(output.getPixel(25,35)==Color.RED && output.getPixel(25,59)==Color.RED,"tip rotates around fixed tail");
        check(output.getPixel(75,60)==source.getPixel(75,60),"old shaft cleared");
        check(output.getPixel(25,10)==Color.RED,"endpoint rings excluded from export");
        long rotated=hash(output);
        output.recycle();
        drag(view,100,240,360,40,MotionEvent.ACTION_CANCEL);
        output=view.render();
        check(hash(output)==rotated,"cancel restores arrow");
        output.recycle();
        drag(view,100,240,360,40,MotionEvent.ACTION_UP);
        output=view.render();
        check(output.getPixel(60,10)==Color.RED && output.getPixel(25,10)==Color.RED,"tail rotates around fixed tip");
        output.recycle();
        drag(view,230,40,230,160,MotionEvent.ACTION_UP);
        output=view.render();
        check(output.getPixel(60,40)==Color.RED && output.getPixel(60,10)==source.getPixel(60,10),"shaft translates both ends");
        output.recycle();
        drag(view,100,160,440,160,MotionEvent.ACTION_UP);
        output=view.render();
        check(output.getPixel(100,40)==Color.RED && output.getPixel(60,40)==source.getPixel(60,40),"tip crosses tail to reverse direction");
        check(view.marks().equals("arrow,"),"endpoint drags leave exactly one arrow");
        output.recycle();
        view.undo();
        output=view.render();
        check(hash(output)==hash(source),"undo removes adjusted arrow");
        output.recycle();
        view.reset();
    }
    static void editingEdgeChecks(Context c) {
        Bitmap source = Bitmap.createBitmap(960,640,Bitmap.Config.ARGB_8888);
        source.eraseColor(Color.WHITE);
        ImageEditView view = new ImageEditView(c,source);
        try {
            view.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1040,View.MeasureSpec.EXACTLY));
            view.layout(0,0,960,1040);
            view.color(Color.RED);
            view.tool("arrow");
            drag(view,480,720,480,320,MotionEvent.ACTION_UP);
            RectF image = view.viewportBounds(), before = view.selectedBounds();
            drag(view,480,520,480,240,MotionEvent.ACTION_UP);
            RectF after = view.selectedBounds();
            check(Math.abs(after.top-image.top)<.1f && Math.abs(after.height()-before.height())<.1f,
                    "moving the shaft stops at the source edge without changing length");
            Bitmap b = view.render();
            int wings = 0;
            for(int y=0;y<150;y++){
                int span=0;
                for(int x=300;x<660;x++) if(b.getPixel(x,y)==Color.RED)span++;
                wings = Math.max(wings,span);
            }
            int shaft=0;
            for(int x=300;x<660;x++) if(b.getPixel(x,200)==Color.RED)shaft++;
            b.recycle();
            check(shaft>0 && wings>shaft*2,"export retains the arrowhead at the top edge");
            drag(view,480,400,960,400,MotionEvent.ACTION_UP);
            after=view.selectedBounds();
            check(Math.abs(after.right-image.right)<.1f && Math.abs(after.width()-before.width())<.1f,
                    "right wing and stroke cap stay in the exported area");

            view.reset();
            view.tool("rect");
            drag(view,100,300,540,700,MotionEvent.ACTION_UP);
            RectF box = view.selectedBounds();
            b=view.render();
            long boxHash=hash(b);
            b.recycle();
            view.tool("arrow");
            drag(view,300,500,790,360,MotionEvent.ACTION_UP);
            check(view.marks().equals("rect,arrow,"),"arrow starts inside a hollow frame");
            b=view.render();
            check(b.getPixel(100,220)==Color.RED && b.getPixel(545,230)==Color.RED,
                    "export includes both the original rectangle and the arrow");
            b.recycle();
            view.undo();
            b=view.render();
            check(hash(b)==boxHash,"undo restores the original frame in place");
            b.recycle();
            drag(view,100,500,150,500,MotionEvent.ACTION_UP);
            check(view.marks().equals("rect,") && Math.abs(view.selectedBounds().left-box.left-50)<.1f,
                    "rectangle border still permits dragging");

            view.reset();
            view.tool("text");
            drag(view,360,520,360,520,MotionEvent.ACTION_UP);
            drag(view,360,520,360,520,MotionEvent.ACTION_UP);
            android.view.inputmethod.InputConnection ime =
                    view.onCreateInputConnection(new android.view.inputmethod.EditorInfo());
            check(ime!=null && ime.commitText("Hello",1) && view.selectedText().equals("Hello"),
                    "a second tap on the empty label retains live IME input");
            view.finishText();
            b=view.render();
            check(view.marks().equals("text,") && red(b)>0,"double-tapped label is exported exactly once");
            b.recycle();
        } finally {
            view.dispose();
            source.recycle();
        }
    }

    static void run(Context c){count=0;Bitmap source=Bitmap.createBitmap(120,80,Bitmap.Config.ARGB_8888);for(int y=0;y<80;y++)for(int x=0;x<120;x++)source.setPixel(x,y,Color.rgb(x*2,y*3,(x+y)%256));ImageEditView view=new ImageEditView(c,source);view.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.EXACTLY));view.layout(0,0,480,320);String failure="";
        try{arrowChecks(view,source);editingEdgeChecks(c);long base=hash(source);view.mirror(false);Bitmap b=view.render();check(b.getPixel(0,0)==source.getPixel(119,0),"horizontal mirror pixels");b.recycle();view.reset();view.mirror(true);b=view.render();check(b.getPixel(0,0)==source.getPixel(0,79),"vertical mirror pixels");b.recycle();view.reset();view.rotate();b=view.render();check(b.getWidth()==80&&b.getHeight()==120,"rotation swaps dimensions");check(b.getPixel(79,0)==source.getPixel(0,0),"clockwise rotation pixels");b.recycle();view.reset();
            for(String tool:new String[]{"pen","rect","line","arrow","number","mosaic"}){view.color(Color.RED);stroke(view,tool,70,70,370,250);b=view.render();check(hash(b)!=base,tool+" changes rendered pixels");b.recycle();view.undo();b=view.render();check(hash(b)==base,"undo "+tool);b.recycle();view.reset();}
            view.text(20,45,"KY");b=view.render();check(hash(b)!=base,"text paints pixels");b.recycle();view.reset();view.color(Color.RED);view.width(1);stroke(view,"line",50,50,420,260);b=view.render();int thin=red(b);b.recycle();view.reset();view.width(12);stroke(view,"line",50,50,420,260);b=view.render();check(red(b)>thin,"stroke thickness changes coverage");b.recycle();view.reset();stroke(view,"crop",0,160,80,160);b=view.render();check(b.getWidth()==100&&b.getHeight()==80,"crop removes left pixels");b.recycle();view.reset();
                        ResizableCropView mask=new ResizableCropView(c,null,true);mask.setInitial(new Rect(120,180,920,1820),1080,2000);mask.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2000,View.MeasureSpec.EXACTLY));mask.layout(0,0,1080,2000);Bitmap overlay=Bitmap.createBitmap(1080,2000,Bitmap.Config.ARGB_8888);mask.draw(new Canvas(overlay));check(Color.alpha(overlay.getPixel(40,40))>150,"outside crop darkens");check(Color.alpha(overlay.getPixel(200,300))==0,"inside crop stays clear");check(Color.alpha(overlay.getPixel(132,192))==0,"live corners have no circular dot");overlay.recycle();
            GestureCaptureOverlay cross=new GestureCaptureOverlay(c);cross.x=150;cross.y=150;cross.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY));cross.layout(0,0,400,400);overlay=Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888);cross.draw(new Canvas(overlay));boolean shadow=false;for(int yy=110;yy<190;yy++)for(int xx=110;xx<190;xx++){int pixel=overlay.getPixel(xx,yy);if(Color.alpha(pixel)>0&&(pixel&0xFFFFFF)==0)shadow=true;}check(!shadow,"capture cross has no shadow");overlay.recycle();
            view.reset();view.tool("text");touch(view,MotionEvent.ACTION_DOWN,80,160);touch(view,MotionEvent.ACTION_UP,80,160);view.updateSelectedText("KY");check(view.selectedText().equals("KY"),"inline input updates selected label");b=view.render();long textBefore=hash(b);check(textBefore!=base,"inline text renders");b.recycle();touch(view,MotionEvent.ACTION_DOWN,80,140);touch(view,MotionEvent.ACTION_MOVE,160,200);touch(view,MotionEvent.ACTION_UP,160,200);b=view.render();check(hash(b)!=textBefore,"drag moves text pixels");b.recycle();check(view.marks().equals("text,"),"moving text does not create duplicate marks");view.deleteSelectedText();b=view.render();check(hash(b)==base,"delete removes selected text");b.recycle();touch(view,MotionEvent.ACTION_DOWN,80,160);touch(view,MotionEvent.ACTION_UP,80,160);view.finishText();check(view.marks().isEmpty(),"empty inline label is discarded");
            DragSelectTextView words=new DragSelectTextView(c,"ABC DEF GHI");android.widget.FrameLayout holder=new android.widget.FrameLayout(c);holder.addView(words);words.measure(View.MeasureSpec.makeMeasureSpec(480,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(200,View.MeasureSpec.EXACTLY));words.layout(0,0,480,200);words.selectAll();check(words.rangeCount()==1,"select all highlights text");long now=SystemClock.uptimeMillis();for(int i=0;i<3;i++){MotionEvent e=MotionEvent.obtain(now,now,new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}[i],i==0?0:480,i==0?0:199,0);words.onTouchEvent(e);e.recycle();}check(words.rangeCount()==0,"drag across selected text cancels selection");
            float left = words.getLayout().getPrimaryHorizontal(1);
            float width = words.getLayout().getPrimaryHorizontal(2) - left;
            touch(words, MotionEvent.ACTION_DOWN, left + width * .2f, 4);
            touch(words, MotionEvent.ACTION_UP, left + width * .2f, 4);
            check(words.rangeCount() == 1 && words.selectedText().equals("B"), "tapping English selects one letter");
            touch(words, MotionEvent.ACTION_DOWN, left + width * .8f, 4);
            touch(words, MotionEvent.ACTION_UP, left + width * .8f, 4);
            check(words.rangeCount() == 0, "either half of the same letter toggles its selection");
            File pngFile=new File(c.getCacheDir(),"qa-transparent.png"),gifFile=new File(c.getCacheDir(),"qa-transparent.gif");Bitmap alpha=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888);alpha.eraseColor(Color.TRANSPARENT);alpha.setPixel(4,4,0x80FF0000);try(OutputStream out=new FileOutputStream(pngFile)){alpha.compress(Bitmap.CompressFormat.PNG,100,out);}alpha.recycle();try(OutputStream out=new FileOutputStream(gifFile)){out.write(android.util.Base64.decode("R0lGODlhCAAIAIEAAAAAAP8AAAAA/////yH/C05FVFNDQVBFMi4wAwEAAAAh+QQJBQAAACwAAAAACAAIAAACMQRBEARBEARBEARBEATBMAxDEATBMAxDEATBMAxDEATBMAxDEARBEARBEARBEARBEAUAIfkECQUAAAAsAAAAAAgACAAAAjEEQRAEQRAEQRAEQRAEQVEURRAEQVEURRAEQVEURRAEQVEURRAEQRAEQRAEQRAEQRAFADs=",android.util.Base64.DEFAULT));}
            for(File artFile:new File[]{pngFile,gifFile}){View art=BallArt.decode(c,artFile,80);check(art!=null,"transparent art decodes");android.widget.FrameLayout wrapper=new android.widget.FrameLayout(c);BallArt.styleContainer(wrapper,true);check(wrapper.getBackground()==null&&wrapper.getElevation()==0,"custom ball container has no solid fill or shadow");wrapper.addView(art,new android.widget.FrameLayout.LayoutParams(80,80));wrapper.measure(View.MeasureSpec.makeMeasureSpec(80,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(80,View.MeasureSpec.EXACTLY));wrapper.layout(0,0,80,80);Bitmap pixels=Bitmap.createBitmap(80,80,Bitmap.Config.ARGB_8888);wrapper.draw(new Canvas(pixels));check(Color.alpha(pixels.getPixel(0,0))==0,"transparent art corner stays transparent");check(Color.alpha(pixels.getPixel(45,45))>0,"transparent art keeps visible content");if(artFile==pngFile)check(Color.alpha(pixels.getPixel(45,45))<255,"PNG retains partial alpha");else if(android.os.Build.VERSION.SDK_INT>=28)check(art instanceof android.widget.ImageView im&&im.getDrawable() instanceof android.graphics.drawable.AnimatedImageDrawable,"transparent GIF remains animated drawable");else check(art!=null,"legacy transparent GIF decodes");pixels.recycle();}pngFile.delete();gifFile.delete();
            for(String kind:new String[]{"pen","rect","line","arrow","number","text"}){view.reset();view.color(Color.RED);view.width(4);if(kind.equals("text")){view.tool("text");touch(view,MotionEvent.ACTION_DOWN,80,160);touch(view,MotionEvent.ACTION_UP,80,160);view.updateSelectedText("KY");view.finishText();}else stroke(view,kind,70,70,370,250);check(view.selectionVisible(),kind+" selects after drawing");android.view.View remove=null;for(int i=0;i<view.getChildCount();i++){View child=view.getChildAt(i);if("删除选中标注".contentEquals(child.getContentDescription()))remove=child;}View resize=null;for(int i=0;i<view.getChildCount();i++){View child=view.getChildAt(i);if("缩放选中标注".contentEquals(child.getContentDescription()))resize=child;}check(remove!=null&&resize!=null&&remove.getVisibility()==View.VISIBLE&&resize.getVisibility()==View.VISIBLE,kind+" exposes delete and resize controls");RectF before=view.selectedBounds();b=view.render();long beforeHash=hash(b);b.recycle();long tick=SystemClock.uptimeMillis();for(int i=0;i<3;i++){MotionEvent e=MotionEvent.obtain(tick,tick,new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}[i],i==0?10:70,i==0?10:60,0);resize.dispatchTouchEvent(e);e.recycle();}RectF after=view.selectedBounds();check(after.width()>before.width()&&after.height()>before.height(),kind+" resize grows bounds");b=view.render();check(hash(b)!=beforeHash,kind+" resize changes exported pixels");b.recycle();touch(view,MotionEvent.ACTION_DOWN,10,310);touch(view,MotionEvent.ACTION_UP,10,310);check(!view.selectionVisible()&&remove.getVisibility()==View.GONE&&resize.getVisibility()==View.GONE,kind+" blank tap hides controls");touch(view,MotionEvent.ACTION_DOWN,after.centerX(),after.centerY());touch(view,MotionEvent.ACTION_UP,after.centerX(),after.centerY());check(view.selectionVisible(),kind+" can be selected again");remove.performClick();b=view.render();check(hash(b)==base,kind+" delete restores baseline");b.recycle();}
            view.reset();view.tool("text");touch(view,MotionEvent.ACTION_DOWN,80,160);touch(view,MotionEvent.ACTION_UP,80,160);android.view.inputmethod.EditorInfo info=new android.view.inputmethod.EditorInfo();android.view.inputmethod.InputConnection connection=view.onCreateInputConnection(info);RectF origin=view.selectedBounds();connection.setComposingText("中",1);check(view.selectedText().equals("中"),"IME composing text updates label immediately");b=view.render();long first=hash(b);b.recycle();connection.setComposingText("中文",1);b=view.render();check(hash(b)!=first&&view.selectedText().equals("中文"),"IME composition replaces live pixels");b.recycle();check(view.selectedBounds().left==origin.left,"IME input stays at selected frame");connection.commitText("中文",1);check(view.selectedText().equals("中文"),"IME commit avoids duplicate composition");connection.commitText("😀",1);connection.deleteSurroundingTextInCodePoints(1,0);check(view.selectedText().equals("中文"),"IME deletes Unicode code point safely");check((info.imeOptions&android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI)!=0,"IME does not open fullscreen extract editor");view.finishText();
            check(Prefs.canonicalAction("record_silent").equals("record")&&Prefs.canonicalAction("record_sound").equals("record"),"legacy recording actions map to unified entry");check(java.util.Arrays.stream(Prefs.ACTIONS).filter(id->id.startsWith("record")&&!id.equals("record_stop")).count()==1,"one selectable recording action");
            view.reset();stroke(view,"line",80,160,300,160);View top=view.getChildAt(0),bottom=view.getChildAt(1);check(bottom.getY()-top.getY()>=Ui.dp(c,30),"horizontal line controls do not overlap");
            view.reset();RectF originalViewport=view.viewportBounds();long tick=SystemClock.uptimeMillis();int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),MotionEvent.ACTION_MOVE,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),MotionEvent.ACTION_UP};for(int i=0;i<actions.length;i++){int pointers=i==0||i==actions.length-1?1:2;MotionEvent.PointerProperties[] properties=new MotionEvent.PointerProperties[pointers];MotionEvent.PointerCoords[] points=new MotionEvent.PointerCoords[pointers];float span=i<2?80:i==2?120:i==3?170:190;for(int j=0;j<pointers;j++){properties[j]=new MotionEvent.PointerProperties();properties[j].id=j;properties[j].toolType=MotionEvent.TOOL_TYPE_FINGER;points[j]=new MotionEvent.PointerCoords();points[j].x=240+(j==0?-span:span);points[j].y=160;points[j].pressure=1;points[j].size=1;}MotionEvent e=MotionEvent.obtain(tick,tick+i*40,actions[i],pointers,properties,points,0,0,1,1,0,0,android.view.InputDevice.SOURCE_TOUCHSCREEN,0);view.onTouchEvent(e);e.recycle();}check(view.zoomFactor()>1.1f,"two-finger gesture zooms editing viewport");check(view.viewportBounds().width()>originalViewport.width(),"pinch expands displayed image");check(view.marks().isEmpty(),"pinch creates no accidental annotation");b=view.render();check(hash(b)==base,"view zoom does not change exported pixels");b.recycle();view.reset();check(view.zoomFactor()==1,"reset restores viewport zoom");
            android.net.Uri uri=ShareImageProvider.prepare(c,source);try(InputStream in=c.getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in);check(b!=null&&b.getWidth()==120&&b.getHeight()==80,"private share PNG decodes");if(b!=null)b.recycle();}boolean rejected=false;try{c.getContentResolver().openFileDescriptor(uri,"rw").close();}catch(FileNotFoundException expected){rejected=true;}check(rejected,"share provider rejects writes");new File(new File(c.getCacheDir(),"shared-images"),uri.getLastPathSegment()).delete();
        }catch(Throwable e){failure=e.getClass().getSimpleName()+": "+e.getMessage();}finally{view.dispose();source.recycle();}
        Prefs.of(c).edit().putInt("qa_editor_checks",count).putString("qa_editor_error",failure).putBoolean("qa_editor_pass",failure.isEmpty()).apply();
    }
}
