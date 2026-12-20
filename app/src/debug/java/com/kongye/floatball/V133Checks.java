package com.kongye.floatball;
import android.app.*;import android.content.*;import android.os.*;import android.util.TypedValue;import android.view.*;import org.json.*;
/** Runtime flags and owned view frames only; never reads screen pixels. */
final class V133Checks {
 static Activity top()throws Exception{java.lang.reflect.Field f=AppMotion.class.getDeclaredField("visible");f.setAccessible(true);return (Activity)((java.lang.ref.WeakReference<?>)f.get(null)).get();}
 static JSONObject state(Activity a)throws Exception{JSONObject j=new JSONObject();j.put("page",a.getClass().getSimpleName()).put("identity",System.identityHashCode(a));TypedValue t=new TypedValue();a.getTheme().resolveAttribute(android.R.attr.windowIsTranslucent,t,true);j.put("theme_translucent",t.data!=0);a.getTheme().resolveAttribute(android.R.attr.windowAnimationStyle,t,true);j.put("animation_style",t.resourceId);Window w=a.getWindow();View root=a.findViewById(android.R.id.content);j.put("window_alpha",w.getAttributes().alpha).put("decor_visibility",w.getDecorView().getVisibility()).put("format",w.getAttributes().format).put("window_animations",w.getAttributes().windowAnimations).put("decor_alpha",w.getDecorView().getBackground()==null?0:w.getDecorView().getBackground().getAlpha()).put("y",root.getTranslationY()).put("height",root.getHeight()).put("root_alpha",root.getAlpha()).put("window_focus",root.hasWindowFocus()).put("root_visible",root.getVisibility());return j;}
 static void run(Context c,String cmd)throws Exception{Prefs.of(c).edit().putString("qa_v133_command",cmd).putLong("qa_v133_command_time",SystemClock.uptimeMillis()).remove("qa_overlay_error").commit();
  if(cmd.equals("layer")){Object layer=AppMotion.exitLayer();JSONObject j=new JSONObject().put("exists",layer!=null);if(layer!=null){Activity source=(Activity)V126Checks.get(layer,"activity");j.put("source_focus",source.getWindow().getDecorView().hasWindowFocus()).put("handoff",(boolean)V126Checks.get(layer,"handedOff"));View v=(View)V126Checks.get(layer,"view");if(v!=null){View host=(View)V126Checks.get(layer,"host");WindowManager.LayoutParams p=(WindowManager.LayoutParams)host.getLayoutParams();j.put("attached",v.isAttachedToWindow()).put("y",v.getTranslationY()).put("format",p.format).put("flags",p.flags);}}Prefs.of(c).edit().putString("qa_v133_layer",j.toString()).commit();return;}
  Activity activity=top();if(activity==null&&!cmd.equals("enter")){Prefs.of(c).edit().putString("qa_v133_error","No foreground app page").commit();return;}Prefs.of(c).edit().remove("qa_v133_error").commit();if(cmd.equals("state")){Prefs.of(c).edit().putString("qa_v133_state",state(activity).toString()).commit();return;}
  if(cmd.equals("exit")){JSONArray frames=new JSONArray();AppMotion.hideIfVisible();Handler handler=new Handler(Looper.getMainLooper());for(int delay:new int[]{0,100,200,400,650,950,1100})handler.postDelayed(()->{try{JSONObject j=state(activity);j.put("at",delay);Object layer=AppMotion.exitLayer();j.put("layer_exists",layer!=null);if(layer!=null){View layerView=(View)V126Checks.get(layer,"view");j.put("handoff",(boolean)V126Checks.get(layer,"handedOff")).put("layer_attached",layerView!=null&&layerView.isAttachedToWindow()).put("layer_y",layerView==null?0:layerView.getTranslationY());if(V126Checks.get(layer,"host") instanceof View host&&host.getLayoutParams() instanceof WindowManager.LayoutParams p)j.put("layer_format",p.format).put("layer_flags",p.flags);}
Activity current=top();j.put("foreground",current==null?"":current.getClass().getSimpleName());frames.put(j);if(delay==1100)Prefs.of(c).edit().putString("qa_v133_exit",frames.toString()).commit();}catch(Exception e){throw new RuntimeException(e);}},delay);return;}
  if(cmd.equals("interrupt")){
   Prefs.of(c).edit().remove("qa_v133_interrupt").apply();
   if(!AppMotion.hideIfVisible())throw new IllegalStateException("Exit did not start");
   AppExitLayer layer=AppMotion.exitLayer();
   AppMotion.resume(activity);
   if(top()!=activity||AppMotion.exitLayer()!=null||activity.getWindow().getAttributes().alpha!=1)
    throw new IllegalStateException("Exit did not reset");
   if(layer!=null&&(!(boolean)V126Checks.get(layer,"cancelled")||V126Checks.get(layer,"host")!=null||V126Checks.get(layer,"frame")!=null))
    throw new IllegalStateException("Exit retained its frame or window");
   Prefs.of(c).edit().putString("qa_v133_interrupt",layer==null?"fallback":"overlay").apply();
   return;
  }
  if(cmd.equals("enter")){AppMotion.open(c);return;}
 }
}
