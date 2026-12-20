package com.kongye.floatball;
import android.app.Activity;import android.content.*;import android.graphics.Color;import android.view.*;import android.view.animation.PathInterpolator;import java.lang.ref.WeakReference;import java.util.*;
import android.os.Handler;
import android.os.Looper;
/** Main and About belong to one visible app; move both live layers over the real background. */
final class AppMotion {
 static final long SLIDE_MS=280;
 static final PathInterpolator SLIDE_CURVE=new PathInterpolator(.25f,.25f,.60f,1);
 private static final Set<Activity> pages=Collections.newSetFromMap(new WeakHashMap<>());
 private static WeakReference<Activity> visible=new WeakReference<>(null),last=new WeakReference<>(null);
 private static WeakReference<Exit> current=new WeakReference<>(null);
 private static final Handler main=new Handler(Looper.getMainLooper());
 static void resume(Activity page){
  Exit exit=current.get();
  if(exit!=null)exit.cancel();
  pages.add(page);
  prepare(page);
  show(page);
  visible=new WeakReference<>(page);
  last=new WeakReference<>(page);
 }
 static View backdropContent(){Activity page=last.get();return alive(page)?content(page):null;}
 static void pause(Activity page){if(visible.get()==page)visible.clear();}
 static void destroy(Activity page){
  pages.remove(page);
  if(visible.get()==page)visible.clear();
  if(last.get()==page)last.clear();
  Exit exit=current.get();
  if(exit!=null&&exit.top==page)exit.cancel();
  View root=content(page);
  if(root!=null)root.animate().cancel();
 }
 private static boolean alive(Activity a){return a!=null&&!a.isFinishing()&&!a.isDestroyed();}
 static boolean isShowing(){return alive(visible.get());}
 static Intent openIntent(Context c){Activity page=last.get();Class<?> destination=alive(page)&&page instanceof AboutActivity?AboutActivity.class:MainActivity.class;return new Intent(c,destination).putExtra("gesture_entry",true).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_NO_ANIMATION);}
 static void open(Context c){c.startActivity(openIntent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),android.app.ActivityOptions.makeCustomAnimation(c,0,0).toBundle());}
 private static void prepare(Activity page){page.getWindow().setWindowAnimations(0);if(android.os.Build.VERSION.SDK_INT>=34){page.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,0,0);page.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,0,0);}page.getWindow().setBackgroundDrawableResource(android.R.color.transparent);page.getWindow().getDecorView().setBackgroundColor(Color.TRANSPARENT);page.getWindow().setStatusBarColor(Color.TRANSPARENT);page.getWindow().setNavigationBarColor(Color.TRANSPARENT);page.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);page.getWindow().setFormat(android.graphics.PixelFormat.TRANSLUCENT);}
 private static void show(Activity page){page.setVisible(true);WindowManager.LayoutParams at=page.getWindow().getAttributes();if(at.alpha!=1){at.alpha=1;page.getWindow().setAttributes(at);}}
 private static void mask(){for(Activity page:group()){WindowManager.LayoutParams at=page.getWindow().getAttributes();at.alpha=0;page.getWindow().setAttributes(at);page.setVisible(false);}}
 private static View content(Activity page){return page.findViewById(android.R.id.content);}
 private static ArrayList<Activity> group(){ArrayList<Activity> group=new ArrayList<>();for(Activity a:new ArrayList<>(pages))if(alive(a))group.add(a);return group;}
 private static boolean toBack(Activity top){if(!alive(top))return false;top.getIntent().addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);top.getWindow().setWindowAnimations(0);boolean moved=top.moveTaskToBack(true);top.overridePendingTransition(0,0);if(android.os.Build.VERSION.SDK_INT>=34)top.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,0,0);return moved;}
 static boolean hideIfVisible(){
  Activity top=visible.get();
  if(!alive(top))return false;
  if(current.get()!=null)return true;
  last=new WeakReference<>(top);
  for(Activity page:group()){
   prepare(page);
   View root=content(page);
   if(root!=null)root.animate().cancel();
  }
  Exit exit=new Exit(top);
  current=new WeakReference<>(exit);
  exit.begin();
  return true;
 }
 static AppExitLayer exitLayer(){Exit exit=current.get();return exit==null?null:exit.layer;}

 /** Owns one handoff, including the no-overlay fallback. A resumed page supersedes it. */
 private static final class Exit {
  final Activity top;
  private AppExitLayer layer;
  private View fallbackRoot;
  private final Runnable timeout=this::cancel;
  private final Runnable slideFinished=this::finishSlide;

  Exit(Activity top){this.top=top;}

  void begin(){
   // PixelCopy, frame commits and animation end actions may stop arriving on window loss.
   main.postDelayed(timeout,5000);
   layer=new AppExitLayer(top,AppMotion::mask,()->current.get()==this&&toBack(top),this::complete,this::slideWithoutOverlay);
   layer.begin();
  }

  void complete(){
   if(current.get()!=this)return;
   current.clear();
   main.removeCallbacks(timeout);
   if(fallbackRoot!=null)fallbackRoot.removeCallbacks(slideFinished);
   fallbackRoot=null;
   if(layer!=null)layer.cancel();
   layer=null;
  }

  void cancel(){
   if(current.get()!=this)return;
   complete();
   for(Activity page:group()){
    reset(page);
    show(page);
   }
  }

  private void slideWithoutOverlay(){
   if(current.get()!=this)return;
   layer=null; // AppExitLayer has already removed its window before falling back.
   if(!alive(top)){cancel();return;}
   fallbackRoot=content(top);
   if(fallbackRoot==null){finishSlide();return;}
   long duration=android.animation.ValueAnimator.areAnimatorsEnabled()?SLIDE_MS:0;
   for(Activity page:group()){
    show(page);
    View view=content(page);
    if(view==null)continue;
    view.animate().cancel();
    ViewPropertyAnimator motion=view.animate().translationY(-page.getResources().getDisplayMetrics().heightPixels)
      .alpha(1).scaleX(1).scaleY(1).setDuration(duration)
      .setInterpolator(SLIDE_CURVE);
    if(page==top)motion.withEndAction(()->{
     if(current.get()==this)view.postOnAnimation(slideFinished);
    });
    motion.start();
   }
  }

  private void finishSlide(){
   if(current.get()!=this)return;
   if(toBack(top))complete();else cancel();
  }
 }
 static void enter(Activity top){resume(top);for(Activity page:group()){prepare(page);View view=content(page);if(view==null)continue;view.animate().cancel();view.setTranslationY(page.getResources().getDisplayMetrics().heightPixels);view.setAlpha(1);view.setScaleX(1);view.setScaleY(1);show(page);view.animate().translationY(0).setDuration(SLIDE_MS).setInterpolator(SLIDE_CURVE).start();}}
 static void reset(Activity page){View view=content(page);if(view!=null){view.animate().cancel();view.setTranslationY(0);view.setAlpha(1);view.setScaleX(1);view.setScaleY(1);}}
}
