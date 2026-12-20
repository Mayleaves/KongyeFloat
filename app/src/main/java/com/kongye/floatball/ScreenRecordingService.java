package com.kongye.floatball;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.media.projection.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class ScreenRecordingService extends Service {
    static final String STOP="com.kongye.floatball.STOP_RECORDING",PAUSE="com.kongye.floatball.PAUSE_RECORDING",SHOW="com.kongye.floatball.SHOW_RECORDING",EDIT="com.kongye.floatball.EDIT_RECORDING",EXIT="com.kongye.floatball.EXIT_RECORDING";public static boolean running;private WindowManager recordWindows;
    private final Handler main=new Handler(Looper.getMainLooper());private MediaProjection projection;private RecordingEngine engine;private RecordingSpec spec;private View control,regionBoundary;private TextView clock;private RecordingInk ink;private boolean ending,released,destroyed,expanded,exitRequested;private int x,y;private long started;
    private CaptureDisplayWatch displayWatch;
    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override public void onStop() { stopRecording(); }
        @Override public void onCapturedContentResize(int w, int h) {
            if (w != spec.screenW || h != spec.screenH || !selectionStillValid()) stopRecording();
        }
    };
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){public void onReceive(Context c,Intent i){stopRecording();}};
    @Override public void onCreate(){super.onCreate();recordWindows=OverlayWindows.get(this);NotificationManager n=getSystemService(NotificationManager.class);n.createNotificationChannel(new NotificationChannel("recording","空叶录屏",NotificationManager.IMPORTANCE_LOW));if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));}
    @Override public int onStartCommand(Intent intent,int flags,int id){if(intent==null||STOP.equals(intent.getAction())){stopRecording();return START_NOT_STICKY;}if(EXIT.equals(intent.getAction())){exitRequested=true;stopRecording();return START_NOT_STICKY;}
        String action = intent.getAction();
        if (PAUSE.equals(action) || SHOW.equals(action) || EDIT.equals(action)) {
            if (!running) stopSelf(id);
            else if (!ending) {
                if (PAUSE.equals(action)) togglePause();
                else if (EDIT.equals(action)) edit();
                else { expanded = true; showControl(true); }
            }
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;
        ending = released = false;
        try {
            spec = RecordingSpec.read(intent);
            displayWatch = CaptureDisplayWatch.start(this, spec.display(), this::stopRecording);
            if (displayWatch == null) {
                throw new IllegalArgumentException("屏幕尺寸或方向已变化，请重新选择");
            }
            spec.hide = spec.hide && getSystemService(NotificationManager.class).areNotificationsEnabled();
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            if ((spec.audio.equals("microphone") || spec.audio.equals("both")) && Build.VERSION.SDK_INT >= 30)
                type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            if (Build.VERSION.SDK_INT >= 29) startForeground(1002, notification("准备录制，3 秒后开始"), type);
            else startForeground(1002, notification("准备录制，3 秒后开始"));
            Intent data = intent.getParcelableExtra("projection");
            if (data == null) throw new IllegalArgumentException("缺少系统授权");
            projection = getSystemService(MediaProjectionManager.class).getMediaProjection(
                    intent.getIntExtra("result_code", Activity.RESULT_CANCELED), data);
            if (projection == null) throw new IllegalStateException("录制授权无效");
            projection.registerCallback(projectionCallback, main);
            engine = new RecordingEngine(this, projection, spec, result -> main.post(() -> completed(result)));
            ink = new RecordingInk(this);
            running = true;
            exitRequested = false;
            started = 0;
            FloatService ball = FloatService.current();
            int[] anchor = ball == null ? new int[]{screenWidth() - dp(58), dp(100)} : ball.recordingAnchor();
            x = anchor[0];
            y = anchor[1];
            if (ball != null) ball.recordingChanged();
            expanded = false;
            showRegionBoundary();
            showControl(false);
            Prefs.of(this).edit().putString("recording_state", "countdown").apply();
            for (int second = 0; second < 3; second++) {
                int remaining = 3 - second;
                main.postDelayed(() -> {
                    if (running && !ending) {
                        if (clock != null) clock.setText("" + remaining);
                        updateRunningNotification("倒计时 " + remaining + " 秒");
                    }
                }, second * 1000L);
            }
            main.postDelayed(() -> {
                if (ending || !running) return;
                if (!selectionStillValid()) {
                    Feedback.show(this, "屏幕尺寸或方向已变化，请重新选择");
                    stopRecording();
                    return;
                }
                started = SystemClock.elapsedRealtime();
                Prefs.of(this).edit().putString("recording_state", "recording").putString("recording_audio", spec.audio).apply();
                if (spec.hide) removeControl();
                engine.start();
                tick.run();
            }, 3000);
        }catch(RuntimeException e){Feedback.show(this,"无法开始录制："+e.getMessage());release();stopSelf();}return START_NOT_STICKY;}
    private int dp(float n){return Ui.dp(this,n);}
    private int screenWidth(){android.util.DisplayMetrics m=new android.util.DisplayMetrics();recordWindows.getDefaultDisplay().getRealMetrics(m);return m.widthPixels;}
    private int screenHeight(){android.util.DisplayMetrics m=new android.util.DisplayMetrics();recordWindows.getDefaultDisplay().getRealMetrics(m);return m.heightPixels;}
    private PendingIntent service(String action,int id){return PendingIntent.getService(this,id,new Intent(this,ScreenRecordingService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private Notification notification(String text){return new Notification.Builder(this,"recording").setSmallIcon(R.drawable.ic_leaf_notification).setContentTitle(spec!=null&&spec.gif?"空叶 GIF 录制":"空叶正在录屏").setContentText(text).setOngoing(true).setContentIntent(service(SHOW,31)).addAction(new Notification.Action.Builder(null,engine!=null&&engine.isPaused()?"继续":"暂停",service(PAUSE,32)).build()).addAction(new Notification.Action.Builder(null,"停止",service(STOP,33)).build()).addAction(new Notification.Action.Builder(null,"画面标注",service(EDIT,34)).build()).addAction(new Notification.Action.Builder(null,"取消录制",service(EXIT,36)).build()).build();}
    private boolean updateRunningNotification(String text) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return false;
        manager.notify(1002, notification(text));
        return true;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            if (!running || ending || started == 0) return;
            long seconds = engine.durationMs() / 1000;
            String time = String.format(Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60);
            if (clock != null) clock.setText(time);
            boolean paused = engine.isPaused();
            boolean notified = updateRunningNotification((paused ? "已暂停 " : "已录制 ") + time);
            if (!paused && (clock != null || notified)) main.postDelayed(this, 1000);
        }
    };
    private View bubble(String icon,String label,int color,Runnable click){FrameLayout v=new FrameLayout(this);v.setContentDescription(label);v.setBackground(Ui.bg(color,100,this));v.setElevation(dp(4));v.addView(Ui.icon(this,icon,Color.WHITE,24),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));v.setOnClickListener(w->click.run());return v;}
    private void showControl(boolean force){
        removeControl();if(!Settings.canDrawOverlays(this)||(!force&&spec.hide&&started!=0))return;
        boolean right=x+dp(27)>screenWidth()/2;int width=dp(expanded?160:58),height=dp(expanded?250:80),coreX=expanded?dp(right?96:10):0,coreY=expanded?dp(98):0;
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.LEFT;p.x=Math.max(0,Math.min(screenWidth()-width,x-coreX));p.y=Math.max(dp(30),Math.min(screenHeight()-height,y-coreY));x=p.x+coreX;y=p.y+coreY;p.setTitle("空叶录制控制");if(Build.VERSION.SDK_INT>=30)p.setFitInsetsTypes(0);
        int[] origin=new int[2];DragOverlay root=new DragOverlay(this,()->{origin[0]=p.x;origin[1]=p.y;},(dx,dy)->{p.x=Math.max(0,Math.min(screenWidth()-width,origin[0]+Math.round(dx)));p.y=Math.max(dp(30),Math.min(screenHeight()-height,origin[1]+Math.round(dy)));x=p.x+coreX;y=p.y+coreY;if(control!=null&&control.getLayoutParams()==p)recordWindows.updateViewLayout(control,p);receipt(p,coreX,coreY);});root.setContentDescription("录制控制图标，可拖动");
        View anchor=bubble(spec.gif?"gif_record":"record","展开录制控制",Ui.GREEN,()->{expanded=!expanded;showControl(true);});FrameLayout.LayoutParams ap=new FrameLayout.LayoutParams(dp(54),dp(54));ap.leftMargin=coreX;ap.topMargin=coreY;root.addView(anchor,ap);
        clock=Ui.centeredText(this,"00:00",9,Color.WHITE,true);clock.setBackground(Ui.bg(0xCC101C2B,9,this));clock.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(dp(54),dp(18));cp.leftMargin=coreX;cp.topMargin=coreY+dp(58);root.addView(clock,cp);
        if(expanded){addControl(root,engine!=null&&engine.isPaused()?"play":"pause",engine!=null&&engine.isPaused()?"继续录制":"暂停录制",0xFFFFCB25,this::togglePause,right?94:8,14);addControl(root,"stop","停止录制",0xFFC2185B,this::stopRecording,right?22:80,58);addControl(root,"edit","编辑录制画面",0xFF6AA631,this::edit,right?22:80,146);addControl(root,"close","取消录制",0xFF526979,()->{exitRequested=true;stopRecording();},right?94:8,190);}
        control=root;recordWindows.addView(root,p);receipt(p,coreX,coreY);
        if (started != 0) tick.run();
    }
    private void addControl(FrameLayout root,String icon,String label,int color,Runnable action,int x,int y){View view=bubble(icon,label,color,action);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(48),dp(48));p.leftMargin=dp(x);p.topMargin=dp(y);root.addView(view,p);}
    private void receipt(WindowManager.LayoutParams p,int cx,int cy){if((getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putInt("qa_record_control_x",p.x).putInt("qa_record_control_y",p.y).putInt("qa_record_anchor_x",x).putInt("qa_record_anchor_y",y).putInt("qa_record_core_x",cx).putInt("qa_record_core_y",cy).putBoolean("qa_record_expanded",expanded).apply();}
    private void showRegionBoundary() {
        removeRegionBoundary();
        if (spec.crop.equals(new Rect(0, 0, spec.screenW, spec.screenH))) return;
        RecordingRegionView boundary = new RecordingRegionView(this, spec.crop);
        WindowManager.LayoutParams at = new WindowManager.LayoutParams(
                -1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.LEFT;
        at.alpha = .65f;
        at.setTitle("空叶正在录制的区域");
        if (Build.VERSION.SDK_INT >= 30) at.setFitInsetsTypes(0);
        if (Build.VERSION.SDK_INT >= 28) {
            at.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        recordWindows.addView(boundary, at);
        regionBoundary = boundary;
    }

    private void removeRegionBoundary() {
        if (regionBoundary == null) return;
        try { recordWindows.removeView(regionBoundary); }
        catch (IllegalArgumentException ignored) {}
        regionBoundary = null;
    }

    private void removeControl(){if(control!=null){try{recordWindows.removeView(control);}catch(IllegalArgumentException ignored){}control=null;clock=null;}}
    private void togglePause() {
        if (!running || ending || started == 0 || engine == null) return;
        if (!selectionStillValid()) { stopRecording(); return; }
        engine.setPaused(!engine.isPaused());
        Prefs.of(this).edit().putString("recording_state", engine.isPaused() ? "paused" : "recording").apply();
        if (control != null) showControl(true);
        else tick.run();
    }
    private void edit(){if(!running||ending||started==0)return;removeControl();ink.edit();main.postDelayed(()->{if(running&&!ending)showControl(true);},180);}
    private boolean selectionStillValid() {
        return displayWatch != null && displayWatch.valid();
    }

    private void stopWatchingDisplay() {
        if (displayWatch != null) {
            displayWatch.close();
            displayWatch = null;
        }
    }

    private void stopRecording(){if(ending||released)return;ending=true;removeRegionBoundary();
        stopWatchingDisplay();
        // A worker may have already queued completed(). Keep it so the projection is always released.
        main.removeCallbacks(tick);
        removeControl();if(ink!=null)ink.close();if(started==0){release();if(exitRequested&&!destroyed)returnToSetup();stopSelf();}else if(engine!=null)engine.requestStop();else{release();if(exitRequested&&!destroyed)returnToSetup();stopSelf();}}
    private void completed(RecordingEngine.Result result) {
        release();
        if (!destroyed) {
            if (exitRequested) {
                returnToSetup();
            } else if (result.file == null) {
                Feedback.show(this, "录制未完成：" + result.error);
            } else {
                if (result.error != null) Feedback.show(this, result.error);
                RecordingPreviewFallback.offer(this, result.file, spec);
                Intent preview = new Intent(this, RecordingResultActivity.class)
                        .putExtra("path", result.file.getPath())
                        .putExtra("auto_gif", spec.gif)
                        .putExtra("gif_fps", spec.fps)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
                try {
                    startActivity(preview);
                } catch (RuntimeException unavailable) {
                    android.util.Log.w("KongyeRecorder", "Preview activity unavailable", unavailable);
                }
            }
        }
        stopSelf();
    }
    private void returnToSetup(){if(spec==null)return;Intent setup=spec.write(new Intent(this,ScreenRecordingActivity.class)).putExtra("resume_setup",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);try{startActivity(setup);}catch(RuntimeException e){Feedback.show(this,"无法返回录制准备，请重新打开录制");}}
    private void release(){if(released)return;released=true;
        stopWatchingDisplay();
        removeRegionBoundary();running=false;ending=true;FloatService ball=FloatService.current();if(ball!=null)ball.recordingChanged();main.removeCallbacksAndMessages(null);removeControl();if(ink!=null)ink.close();Prefs.of(this).edit().putString("recording_state","idle").apply();if(projection!=null){
            MediaProjection p=projection;
            projection=null;
            p.unregisterCallback(projectionCallback);
            p.stop();
        }stopForeground(STOP_FOREGROUND_REMOVE);}
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);if(running&&!selectionStillValid())stopRecording();}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){destroyed=true;if(engine!=null)engine.requestStop();release();try{unregisterReceiver(screenOff);}catch(IllegalArgumentException ignored){}super.onDestroy();}
}
