package com.kongye.floatball;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityWindowInfo;

/** Deliver IME dismissal to the editor before the transparent capture host pauses it. */
final class RecordingLaunch {
    private static final Handler main=new Handler(Looper.getMainLooper());
    static boolean keyboardVisible(){
        AssistService service=AssistService.instance;
        if(service==null)return false;
        for(AccessibilityWindowInfo window:service.getWindows())
            if(window.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)return true;
        return false;
    }
    static void open(boolean wasVisible,Runnable launch){
        if(!wasVisible){launch.run();return;}
        AssistService service=AssistService.instance;
        if(service!=null&&keyboardVisible())service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        long deadline=SystemClock.uptimeMillis()+1200;
        main.post(new Runnable(){
            @Override public void run(){
                if(keyboardVisible()&&SystemClock.uptimeMillis()<deadline){main.postDelayed(this,24);return;}
                // The foreground editor must finish applying its IME insets
                // before the capture permission host pauses its activity.
                main.postDelayed(launch,160);
            }
        });
    }
}
