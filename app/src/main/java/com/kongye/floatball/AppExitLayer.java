package com.kongye.floatball;

import android.app.Activity;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.ImageView;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.function.BooleanSupplier;

/** A private in-memory frame of our own window, above the live desktop during task handoff.
 * Never captures a display, other windows or secure content; never writes an image file.
 */
final class AppExitLayer {
    private final Activity activity;private final BooleanSupplier handoff;private final Runnable mask,done,fallback;
    private final Handler main=new Handler(Looper.getMainLooper()),copyHandler=new Handler(Looper.getMainLooper());private Bitmap frame;private WindowManager manager;private ImageView view;private FrameLayout host;
    private boolean cancelled,copying,handedOff,masking,finishing;private int width,height;private int originX,originY;
    private ViewTreeObserver.OnPreDrawListener preDraw;
    private Runnable commit,queuedFrame;
    AppExitLayer(Activity activity,Runnable mask,BooleanSupplier handoff,Runnable done,Runnable fallback){this.activity=activity;this.mask=mask;this.handoff=handoff;this.done=done;this.fallback=fallback;}
    void begin(){
        View decor=activity.getWindow().getDecorView();width=decor.getWidth();height=decor.getHeight();
        if(!Settings.canDrawOverlays(activity)||width<1||height<1||(activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0){fail();return;}
        int[] origin=new int[2];decor.getLocationOnScreen(origin);originX=origin[0];originY=origin[1];
        try{frame=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);}catch(RuntimeException|OutOfMemoryError e){fail();return;}
        copying=true;
        try{PixelCopy.request(activity.getWindow(),frame,copyResult(this,frame),copyHandler);}
        catch(RuntimeException e){copying=false;fail();}
    }
    // PixelCopy cannot be aborted. Keep only its destination alive after the owner exits.
    private static PixelCopy.OnPixelCopyFinishedListener copyResult(AppExitLayer layer,Bitmap destination){
        WeakReference<AppExitLayer> owner=new WeakReference<>(layer);
        return result->{
            AppExitLayer target=owner.get();
            if(target==null||target.cancelled){destination.recycle();return;}
            target.copied(result);
        };
    }
    private void copied(int result){
        copying=false;
        if(activity.isDestroyed()||activity.isFinishing()){cancel();done.run();return;}
        if((activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0){fail();return;}
        if(result!=PixelCopy.SUCCESS){
            try{frame.eraseColor(Color.TRANSPARENT);activity.getWindow().getDecorView().draw(new Canvas(frame));}
            catch(RuntimeException e){fail();return;}
        }
        android.content.Context app=activity.getApplicationContext();manager=app.getSystemService(WindowManager.class);view=new ImageView(app);view.setImageBitmap(frame);view.setScaleType(ImageView.ScaleType.FIT_XY);view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // A stationary transparent root clears the previous buffer; only the image child moves.
        host=new FrameLayout(app){@Override protected void onDraw(Canvas canvas){canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);}};
        host.setWillNotDraw(false);host.setBackgroundColor(Color.TRANSPARENT);host.addView(view,new FrameLayout.LayoutParams(-1,-1));
        int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS|WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        WindowManager.LayoutParams at=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags,PixelFormat.TRANSLUCENT);at.gravity=Gravity.TOP|Gravity.LEFT;at.x=originX;at.y=originY;at.windowAnimations=0;at.setTitle("空叶退出过渡");if(Build.VERSION.SDK_INT>=30)at.setFitInsetsTypes(0);if(Build.VERSION.SDK_INT>=28)at.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try{manager.addView(host,at);}catch(RuntimeException e){fail();return;}
        main.postDelayed(()->{if(!cancelled&&!handedOff)fail();},500);
        afterFrame(this::handoff);
    }
    private void afterFrame(Runnable ready){
        if(cancelled||host==null)return;
        preDraw=()->{
            if(cancelled||host==null)return true;
            host.getViewTreeObserver().removeOnPreDrawListener(preDraw);
            preDraw=null;
            if(Build.VERSION.SDK_INT>=29&&host.isHardwareAccelerated()){
                commit=()->main.post(()->{commit=null;if(!cancelled)ready.run();});
                host.getViewTreeObserver().registerFrameCommitCallback(commit);
            }else afterTwoFrames(ready);
            return true;
        };
        host.getViewTreeObserver().addOnPreDrawListener(preDraw);
        host.invalidate();
    }
    private void nextFrame(Runnable action){
        if(cancelled||host==null)return;
        queuedFrame=()->{queuedFrame=null;if(!cancelled)action.run();};
        host.postOnAnimation(queuedFrame);
    }
    private void afterTwoFrames(Runnable action){nextFrame(()->nextFrame(action));}
    private void handoff(){
        if(cancelled||handedOff||masking)return;masking=true;mask.run();
        // Let the original windows finish traversal before Android moves the task.
        afterTwoFrames(()->{
            if(!handoff.getAsBoolean()){fail();return;}
            handedOff=true;
            awaitBackdrop(SystemClock.uptimeMillis()+250);
        });
    }
    private void awaitBackdrop(long deadline){
        if(cancelled||host==null)return;
        if(activity.getWindow().getDecorView().hasWindowFocus()&&SystemClock.uptimeMillis()<deadline){nextFrame(()->awaitBackdrop(deadline));return;}
        nextFrame(this::slide);
    }
    private void slide(){if(cancelled||view==null)return;view.animate().translationY(-height-originY).setDuration(android.animation.ValueAnimator.areAnimatorsEnabled()?AppMotion.SLIDE_MS:0).setInterpolator(AppMotion.SLIDE_CURVE).withEndAction(this::finish).start();}
    private void finish(){
        if(cancelled||finishing||host==null)return;finishing=true;view.setVisibility(View.INVISIBLE);
        // Present a completely transparent final buffer before removing its surface.
        afterFrame(()->afterTwoFrames(()->{
            if((activity.getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(activity).edit().putBoolean("qa_exit_empty_committed",true).putLong("qa_exit_empty_time",SystemClock.uptimeMillis()).apply();
            cancel();
            done.run();
        }));
    }
    private void fail(){cancel();fallback.run();}
    void cancel(){
        if(cancelled)return;
        cancelled=true;
        main.removeCallbacksAndMessages(null);
        // Only unpublished frames are ours to recycle. RenderThread can still use an
        // ImageView's previous bitmap after removal, and PixelCopy may still be writing.
        if(frame!=null&&!copying&&view==null)frame.recycle();
        frame=null;
        if(view!=null){
            view.animate().cancel();
            view.setImageDrawable(null);
            view=null;
        }
        if(host!=null){
            ViewTreeObserver observer=host.getViewTreeObserver();
            if(preDraw!=null&&observer.isAlive())observer.removeOnPreDrawListener(preDraw);
            if(Build.VERSION.SDK_INT>=29&&commit!=null&&observer.isAlive())observer.unregisterFrameCommitCallback(commit);
            if(queuedFrame!=null)host.removeCallbacks(queuedFrame);
            // addView registers the window before onAttachedToWindow is delivered.
            try{manager.removeViewImmediate(host);}catch(IllegalArgumentException ignored){}
            host=null;
        }
        preDraw=null;
        commit=null;
        queuedFrame=null;
        manager=null;
    }
}
