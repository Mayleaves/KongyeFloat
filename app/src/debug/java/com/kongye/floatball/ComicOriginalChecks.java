package com.kongye.floatball;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import java.lang.reflect.*;
import java.nio.file.Files;
import java.io.File;
import java.util.List;
import org.json.*;

/** Exercise the real floating-ball touch listener, including delayed taps and press cancellation. */
final class ComicOriginalChecks {
    private final Context context;private final Runnable finished;
    private final Handler main=new Handler(Looper.getMainLooper());private final JSONArray passed=new JSONArray();
    private FloatService service;private ComicSession session;private ComicOverlayView overlay;private View ball;
    private long downAt;private boolean done;
    ComicOriginalChecks(Context c,Runnable finished){context=c;this.finished=finished;}
    static Object field(Object target,String name)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    static void invoke(Object target,String name)throws Exception{Method m=target.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(target);}
    private ComicOriginalState state()throws Exception{return (ComicOriginalState)field(session,"originalState");}
    private void check(boolean ok,String name){if(!ok)throw new IllegalStateException(name);passed.put(name);}
    private void event(int action){long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)downAt=now;MotionEvent e=MotionEvent.obtain(downAt,now,action,30,30,0);ball.dispatchTouchEvent(e);e.recycle();}
    private void tap(){event(MotionEvent.ACTION_DOWN);event(MotionEvent.ACTION_UP);}
    private interface Step {void run()throws Exception;}
    private void after(long delay,Step step){main.postDelayed(()->{if(done)return;try{step.run();}catch(Throwable error){finish(error);}},delay);}
    void start(){after(0,()->{
        service=FloatService.current();if(service==null||AssistService.instance==null)throw new IllegalStateException("service not connected");
        service.stopComics();service.perform("comic");session=(ComicSession)field(service,"comics");invoke(session,"removePanel");
        overlay=(ComicOverlayView)field(session,"overlay");ball=(View)field(service,"ball");
        overlay.show(new ComicFrame(200,120,List.of(new ComicFrame.Block("SOURCE",new Rect(10,10,190,110),false,24,Color.WHITE,null,new Rect(20,20,180,100)))),List.of("测试译文"),new Rect(120,240,520,480));
        event(MotionEvent.ACTION_DOWN);after(470,()->{
            check(overlay.getVisibility()==View.INVISIBLE&&!state().locked(),"hold reveals original without locking");
            invoke(session,"capture");check(!((List<?>)field(overlay,"drawings")).isEmpty(),"holding does not discard translated page");
            event(MotionEvent.ACTION_UP);check(overlay.getVisibility()==View.VISIBLE,"release restores translation immediately");
            after(350,()->{check(field(session,"panel")==null,"hold release does not open panel");firstDouble();});
        });
    });}
    private void firstDouble(){tap();after(60,()->{tap();check(state().locked()&&overlay.getVisibility()==View.INVISIBLE,"double tap locks original");after(350,()->{
        check(field(session,"panel")==null,"double tap does not open single-tap panel");event(MotionEvent.ACTION_DOWN);after(470,()->{
            event(MotionEvent.ACTION_UP);check(state().locked()&&overlay.getVisibility()==View.INVISIBLE,"hold release preserves original lock");
            tap();after(60,()->{tap();check(!state().locked()&&overlay.getVisibility()==View.VISIBLE,"second double tap restores translation");cancelHold();});
        });
    });});}
    private void cancelHold(){after(350,()->{event(MotionEvent.ACTION_DOWN);after(470,()->{
        check(overlay.getVisibility()==View.INVISIBLE,"second hold reveals original");event(MotionEvent.ACTION_CANCEL);check(overlay.getVisibility()==View.VISIBLE&&!state().locked(),"cancel restores translation");
        tap();check(field(session,"panel")==null,"single tap waits for double-tap interval");after(ViewConfiguration.getDoubleTapTimeout()+100,()->{
            View panel=(View)field(session,"panel");check(panel!=null,"single tap opens comic panel");View button=find(panel,"显示原文");check(button!=null,"panel offers original button");button.performClick();
            check(state().locked()&&overlay.getVisibility()==View.INVISIBLE&&field(session,"panel")==null,"panel original button locks and resumes reading");
            session.showActions();button=find((View)field(session,"panel"),"显示译文");check(button!=null,"panel offers translation button");button.performClick();check(!state().locked()&&overlay.getVisibility()==View.VISIBLE,"panel translation button restores overlay");
            event(MotionEvent.ACTION_DOWN);after(470,()->{service.stopComics();event(MotionEvent.ACTION_UP);check(!session.isActive()&&field(service,"panel")==null,"stopping during hold does not trigger default gesture");finish(null);});
        });
    });});}
    private static View find(View view,String text){if(view instanceof TextView t&&text.contentEquals(t.getText()))return view;if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View found=find(group.getChildAt(i),text);if(found!=null)return found;}return null;}
    private void finish(Throwable error){if(done)return;done=true;try{if(service!=null)service.stopComics();JSONObject report=new JSONObject().put("phase",error==null?"complete":"failed").put("passed",passed.length()).put("checks",passed);if(error!=null)report.put("error",error.toString());Files.writeString(new File(context.getExternalFilesDir("comic-check"),"original-checks.json").toPath(),report.toString(2));}catch(Exception ignored){}finally{finished.run();}}
}
