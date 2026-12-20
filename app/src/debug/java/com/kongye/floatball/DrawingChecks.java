package com.kongye.floatball;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.List;

/** Offline repeatability checks for drawing buffers. Run on the UI thread. */
final class DrawingChecks {
    static int run(Context c){
        int checked=0;
        for(String name:new String[]{"nav_home","nav_settings","settings","record_settings","theme_system",
                "github","screenshot","tool_sliders","move_area","translate","gif_record","layers",
                "subtitle_sliders","quick_settings","menu","number"}){
            Ui.Icon icon=new Ui.Icon(c,name,Color.RED);
            Ui.Icon other=new Ui.Icon(c,name,Color.BLUE);
            other.layout(0,0,96,96);
            check(name,icon,96,96,()->other,()->{});
            checked++;
        }
        LeafSwitch toggle=new LeafSwitch(c);
        check("switch",toggle,160,108,()->{toggle.setChecked(true);return toggle;},()->toggle.setChecked(false));
        checked++;
        LaunchIntroView intro=new LaunchIntroView(c,()->{});
        elapsed(intro,1600);
        check("intro",intro,324,720,()->{elapsed(intro,700);return intro;},()->elapsed(intro,1600));
        checked++;
        GestureCaptureOverlay cross=new GestureCaptureOverlay(c);
        cross.x=80;cross.y=90;
        check("cross",cross,180,180,()->{cross.ready=true;return cross;},()->cross.ready=false);
        checked++;
        ComicOverlayView comic=new ComicOverlayView(c);
        Rect box=new Rect(0,0,144,240);
        ComicFrame frame=new ComicFrame(144,240,List.of(new ComicFrame.Block("sample",box,true,28,Color.WHITE,null,box)));
        Runnable show=()->comic.show(frame,List.of("漫画\uD840\uDC00！"),box);
        show.run();
        check("vertical",comic,144,240,()->{comic.clear();return comic;},show);
        checked++;
        Bitmap source=Bitmap.createBitmap(180,300,Bitmap.Config.ARGB_8888);
        try{
            source.eraseColor(Color.LTGRAY);
            for(int mode=0;mode<3;mode++){
                ResizableCropView crop=new ResizableCropView(c,mode==0?source:null,mode==1);
                if(mode==0)crop.useRegionFrame();
                if(mode==2)crop.useLongshotControls();
                crop.layout(0,0,360,600);
                RectF original=new RectF(crop.area);
                Rect selected=crop.sourceRect(180,300);
                float[][] handles=crop.points();
                check("crop "+mode,crop,360,600,()->{crop.area.inset(32,40);return crop;},()->crop.area.set(original));
                if(!selected.equals(new Rect(18,90,162,210))||handles[0][0]!=original.left)
                    throw new AssertionError("Crop snapshots changed on redraw");
                checked++;
            }
        }finally{source.recycle();}
        return checked;
    }

    private static void elapsed(LaunchIntroView intro,float time){
        try{V126Checks.set(intro,"elapsed",time);}
        catch(Exception e){throw new AssertionError(e);}
    }

    private static void check(String name,View view,int w,int h,java.util.function.Supplier<View> change,Runnable restore){
        view.layout(0,0,w,h);
        Bitmap reference=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Bitmap result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{
            view.draw(new Canvas(reference));
            if(reference.sameAs(result))throw new AssertionError(name+" drew nothing");
            change.get().draw(new Canvas(result));
            if(reference.sameAs(result))throw new AssertionError(name+" did not change");
            restore.run();
            result.eraseColor(Color.TRANSPARENT);
            view.draw(new Canvas(result));
            if(!reference.sameAs(result))throw new AssertionError(name+" retained stale drawing state");
        }finally{reference.recycle();result.recycle();}
    }
}
