package com.kongye.floatball;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.Display;
import android.view.accessibility.*;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Consumer;

public class AssistService extends AccessibilityService {
    private final AdSkipController adSkip = new AdSkipController(this);
    // The picker and a backup restore can both change these preferences.
    private final SharedPreferences.OnSharedPreferenceChangeListener adSettings = (prefs, key) -> {
        if (AssistService.instance != this) return;
        if (key == null || "ad_skip_enabled".equals(key)) {
            adSkip.settingsChanged();
            updateClickEvents();
        } else if (key.startsWith("app_skip_")) {
            adSkip.settingsChanged();
        }
    };
    private final Handler adLifecycle = new Handler(Looper.getMainLooper());
    private final Runnable refreshAdForeground = this::refreshAdForeground;
    private int adRefreshRetries;
    private final BroadcastReceiver adScreenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            adLifecycle.removeCallbacks(refreshAdForeground);
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) adSkip.screenOff();
            else if (Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
                adRefreshRetries = 3;
                adLifecycle.postDelayed(refreshAdForeground, 250);
            }
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        Prefs.of(this).registerOnSharedPreferenceChangeListener(adSettings);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(adScreenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(adScreenReceiver, filter);
    }
    private void refreshAdForeground() {
        if (instance != this) return;
        String pkg = null;
        for (AccessibilityWindowInfo window : getWindows()) {
            try {
                if (pkg != null || window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || (!window.isActive() && !window.isFocused())) continue;
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null) continue;
                try { if (root.getPackageName() != null) pkg = root.getPackageName().toString(); }
                finally { root.recycle(); }
            } finally { window.recycle(); }
        }
        if (pkg != null) publishForeground(pkg);
        else if (adRefreshRetries > 0) {
            adRefreshRetries--;
            adLifecycle.postDelayed(refreshAdForeground, 250);
        }
    }
    private void updateClickEvents() {
        var info = getServiceInfo();
        if (info == null) return;
        int click = AccessibilityEvent.TYPE_VIEW_CLICKED;
        boolean enabled = Prefs.of(this).getBoolean("ad_skip_enabled", false);
        if (enabled == ((info.eventTypes & click) != 0)) return;
        info.eventTypes = enabled ? info.eventTypes | click : info.eventTypes & ~click;
        setServiceInfo(info);
    }
    public static volatile AssistService instance;
    static volatile String foregroundPackage="";

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        adLifecycle.removeCallbacks(refreshAdForeground);
        updateClickEvents();
        OverlayWindows.refreshAll();
        UpdateRestoreReceiver.resumeIfEnabled(this);
        AccessibilityAccess.connected(this);
        adLifecycle.postDelayed(refreshAdForeground, 300);
    }

    private void disconnected() {
        adLifecycle.removeCallbacks(refreshAdForeground);
        // Old instances can be destroyed after Android has already delivered a new binding.
        if (instance != this) return;
        instance = null;
        foregroundPackage = "";
        FloatService floating = FloatService.current();
        if (floating != null) {
            floating.stopSubtitles();
            floating.foregroundChanged("");
        }
        OverlayWindows.refreshAll();
        AccessibilityRecovery.changed();
    }

    @Override public boolean onUnbind(Intent intent) {
        adSkip.screenOff();
        disconnected();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(adSettings);
        adLifecycle.removeCallbacksAndMessages(null);
        unregisterReceiver(adScreenReceiver);
        adSkip.stop();
        disconnected();
        super.onDestroy();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (this != instance || event == null) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            adSkip.clicked(event);
            return;
        }
        FloatService floating=FloatService.current();if(floating!=null)floating.comicScreenEvent(event);
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            adSkip.contentChanged(event.getPackageName(), event.getWindowId());
            return;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) adSkip.scrolled(event.getPackageName());
        if(event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;
        adSkip.windowChanged(event.getPackageName(),event.getWindowId());
        CharSequence name=event.getPackageName(),clazz=event.getClassName();String pkg=name==null?null:name.toString();
        if((getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putString("qa_a11y_pkg",pkg==null?"":pkg).putInt("qa_a11y_events",Prefs.of(this).getInt("qa_a11y_events",0)+1).apply();
        // Activity metadata arrives before the accessibility root cache on some devices.
        if(pkg!=null&&clazz!=null&&!pkg.equals("com.android.systemui")){
            try {
                getPackageManager().getActivityInfo(new ComponentName(pkg,clazz.toString()),0);
                adSkip.activity(pkg,clazz.toString(),event.getWindowId());
                publishForeground(pkg);
                return;
            } catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        }
        for(AccessibilityWindowInfo window:getWindows()){if(window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;if(window.getId()==event.getWindowId()&&pkg!=null){publishForeground(pkg);return;}if(!window.isFocused()&&!window.isActive())continue;AccessibilityNodeInfo root=window.getRoot();if(root!=null){CharSequence packageName=root.getPackageName();root.recycle();if(packageName!=null){publishForeground(packageName.toString());return;}}}
    }
    private void publishForeground(String pkg){if(pkg.equals("com.android.systemui"))return;foregroundPackage=pkg;adSkip.foreground(pkg);FloatService floating=FloatService.current();if(floating!=null)floating.foregroundChanged(pkg);}
    @Override public void onInterrupt(){}
    static String captureError(int error){if(error==ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT)return "截图太快，请稍后重试";if(Build.VERSION.SDK_INT>=34&&error==ERROR_TAKE_SCREENSHOT_SECURE_WINDOW)return "当前页面禁止截图，增强悬浮层不能解除截图保护";return "当前界面受保护或无法截图";}
    /** Explicit region capture only: retain geometry and never read password nodes. */
    java.util.List<TextRegion> textRegionsInRegion(android.graphics.Rect selected){
        ArrayList<TextRegion> spans=new ArrayList<>();AccessibilityNodeInfo chosen=null;int layer=Integer.MIN_VALUE;
        for(AccessibilityWindowInfo window:getWindows()){if(window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||window.getLayer()<layer)continue;AccessibilityNodeInfo root=window.getRoot();if(root==null)continue;if(chosen!=null)chosen.recycle();chosen=root;layer=window.getLayer();}
        if(chosen==null)return spans;ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(chosen);int visited=0,total=0;
        while(!queue.isEmpty()){AccessibilityNodeInfo node=queue.removeFirst();try{if(++visited<5000&&!node.isPassword()&&node.isVisibleToUser()){android.graphics.Rect rect=new android.graphics.Rect();node.getBoundsInScreen(rect);if(selected.contains(rect)&&!rect.isEmpty()){CharSequence value=node.getText();String line=value==null?"":value.toString().trim();int capacity=Math.max(16,(int)Math.min(Integer.MAX_VALUE,(long)rect.width()*rect.height()/Math.max(1,(int)(getResources().getDisplayMetrics().density*getResources().getDisplayMetrics().density*48))));if(!line.isEmpty()&&line.length()<=capacity&&total+line.length()<=10000){spans.add(new TextRegion(line,rect.left,rect.top,rect.right,rect.bottom));total+=line.length();}}for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null)queue.add(child);}}}finally{node.recycle();}}
        return RegionTextFusion.originals(spans);
    }
    String textInRegion(android.graphics.Rect selected){return RegionTextFusion.text(textRegionsInRegion(selected));}
    void captureBitmap(java.util.function.BiConsumer<Bitmap,String> callback){
        if((getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putInt("qa_bitmap_requests",Prefs.of(this).getInt("qa_bitmap_requests",0)+1).apply();
        if(Build.VERSION.SDK_INT<30){callback.accept(null,"区域截图和长截图需要 Android 11 或以上");return;}
        takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){
            public void onSuccess(ScreenshotResult result){HardwareBuffer buffer=result.getHardwareBuffer();Bitmap hardware=null;try{hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());Bitmap copy=hardware==null?null:hardware.copy(Bitmap.Config.ARGB_8888,false);callback.accept(copy,copy==null?"无法读取截图":null);}catch(RuntimeException|OutOfMemoryError e){callback.accept(null,"无法读取截图，请关闭其他工具后重试");}finally{if(hardware!=null)hardware.recycle();buffer.close();}}
            public void onFailure(int error){callback.accept(null,captureError(error));}
        });
    }
    boolean captureSubtitleWindow(Rect area, java.util.function.BiConsumer<Bitmap,String> callback) {
        if (Build.VERSION.SDK_INT < 34) return false;
        int windowId = -1;
        int layer = Integer.MIN_VALUE;
        Rect bounds = new Rect();
        for (AccessibilityWindowInfo window : getWindows()) {
            try {
                if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION || window.getLayer() <= layer) continue;
                Rect frame = new Rect();
                window.getBoundsInScreen(frame);
                if (!frame.contains(area.centerX(), area.centerY())) continue;
                layer = window.getLayer();
                windowId = window.getId();
                bounds.set(frame);
            } finally {
                window.recycle();
            }
        }
        if (windowId < 0 || !bounds.contains(area)) return false;
        Rect selected = new Rect(area);
        try {
            takeScreenshotOfWindow(windowId, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult result) {
                    Bitmap crop = null;
                    Bitmap hardware = null;
                    Bitmap copy = null;
                    try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                        hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (hardware != null) {
                            copy = hardware.copy(Bitmap.Config.ARGB_8888, false);
                            if (copy != null) crop = cropSubtitle(copy, selected, bounds);
                        }
                    } catch (RuntimeException | OutOfMemoryError ignored) {
                    } finally {
                        if (hardware != null) hardware.recycle();
                        if (copy != null && copy != crop) copy.recycle();
                    }
                    callback.accept(crop, crop == null ? "无法读取字幕区域" : null);
                }
                @Override public void onFailure(int error) { callback.accept(null, captureError(error)); }
            });
        } catch (RuntimeException error) {
            callback.accept(null, "无法读取字幕区域");
        }
        return true;
    }

    static Bitmap cropSubtitle(Bitmap image, Rect area, Rect bounds) {
        Rect clipped = new Rect(area);
        if (bounds.isEmpty() || !clipped.intersect(bounds)) return null;
        float sx = image.getWidth() / (float) bounds.width();
        float sy = image.getHeight() / (float) bounds.height();
        int left = (int) ((clipped.left - bounds.left) * sx);
        int top = (int) ((clipped.top - bounds.top) * sy);
        int right = Math.min(image.getWidth(), (int) Math.ceil((clipped.right - bounds.left) * sx));
        int bottom = Math.min(image.getHeight(), (int) Math.ceil((clipped.bottom - bounds.top) * sy));
        if (right <= left || bottom <= top) return null;
        return Bitmap.createBitmap(image, left, top, right - left, bottom - top);
    }
    android.graphics.Rect scrollableBounds(){
        AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null)return null;ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(root);android.graphics.Rect best=null;int visited=0;
        while(!queue.isEmpty()){AccessibilityNodeInfo node=queue.removeFirst();if(++visited<=4000){if(node.isScrollable()&&node.isVisibleToUser()){android.graphics.Rect bounds=new android.graphics.Rect();node.getBoundsInScreen(bounds);if(best==null||(long)bounds.width()*bounds.height()>(long)best.width()*best.height())best=bounds;}for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null)queue.add(child);}}node.recycle();}return best;
    }
    void scrollPage(android.graphics.Rect area,Runnable finished){
        android.graphics.Path path=new android.graphics.Path();path.moveTo(area.centerX(),area.top+area.height()*.78f);path.lineTo(area.centerX(),area.top+area.height()*.43f);
        android.accessibilityservice.GestureDescription.StrokeDescription stroke=new android.accessibilityservice.GestureDescription.StrokeDescription(path,0,900,true);
        android.accessibilityservice.GestureDescription gesture=new android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build();
        boolean dispatched=dispatchGesture(gesture,new GestureResultCallback(){public void onCompleted(android.accessibilityservice.GestureDescription g){android.graphics.Path hold=new android.graphics.Path();hold.moveTo(area.centerX(),area.top+area.height()*.43f);android.accessibilityservice.GestureDescription end=new android.accessibilityservice.GestureDescription.Builder().addStroke(stroke.continueStroke(hold,0,450,false)).build();boolean ended=dispatchGesture(end,new GestureResultCallback(){public void onCompleted(android.accessibilityservice.GestureDescription e){new Handler(Looper.getMainLooper()).postDelayed(finished,350);}public void onCancelled(android.accessibilityservice.GestureDescription e){finished.run();}},null);if(!ended)finished.run();}public void onCancelled(android.accessibilityservice.GestureDescription g){finished.run();}},null);if(!dispatched)finished.run();
    }
    String readScreen(){
        AccessibilityNodeInfo root=null;
        for(AccessibilityWindowInfo w:getWindows()) {
            if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION && (w.isActive()||w.isFocused())) {
                AccessibilityNodeInfo candidate=w.getRoot();
                if(candidate!=null && !getPackageName().contentEquals(candidate.getPackageName()==null?"":candidate.getPackageName())) {root=candidate;break;}
                if(candidate!=null)candidate.recycle();
            }
        }
        if(root==null)root=getRootInActiveWindow();
        if(root==null)return "";
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(root);
        LinkedHashSet<String> lines=new LinkedHashSet<>();int visited=0,total=0;
        while(!queue.isEmpty()) {
            AccessibilityNodeInfo n=queue.removeFirst();
            if(++visited<=5000 && total<50000 && !n.isPassword() && n.isVisibleToUser()) {
                CharSequence text=n.getText();if(text==null||text.toString().isBlank())text=n.getContentDescription();
                if(text!=null){String value=text.toString().trim();if(!value.isEmpty()&&lines.add(value))total+=value.length();}
                for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)queue.add(child);}
            }
            n.recycle();
        }
        return String.join("\n",lines);
    }
    void capture(Consumer<String> callback){
        if(Build.VERSION.SDK_INT<30){callback.accept("截图需要 Android 11 及以上版本");return;}
        takeScreenshot(Display.DEFAULT_DISPLAY,getMainExecutor(),new TakeScreenshotCallback(){
            @Override public void onSuccess(ScreenshotResult result){
                HardwareBuffer buffer=result.getHardwareBuffer();
                Bitmap hardware=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                Bitmap image=hardware==null?null:hardware.copy(Bitmap.Config.ARGB_8888,false);
                if(hardware!=null)hardware.recycle();buffer.close();
                if(image==null){callback.accept("无法读取截图，请重试");return;}
                new Thread(()->{
                    Uri uri=null;String message;
                    try {
                        ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,"Kongye_"+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date())+".png");values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Kongye");values.put(MediaStore.Images.Media.IS_PENDING,1);
                        uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                        if(uri==null)throw new java.io.IOException("No media destination");
                        try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!image.compress(Bitmap.CompressFormat.PNG,100,out))throw new java.io.IOException("Cannot save");}
                        values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,values,null,null);
                        message="截图已保存到相册 Pictures/Kongye";
                    }catch(Exception e){if(uri!=null)getContentResolver().delete(uri,null,null);message="截图保存失败，请检查剩余空间";}
                    finally{image.recycle();}
                    final String response=message;new Handler(Looper.getMainLooper()).post(()->callback.accept(response));
                },"Kongye-Screenshot").start();
            }
            @Override public void onFailure(int error){callback.accept(captureError(error));}
        });
    }
}
