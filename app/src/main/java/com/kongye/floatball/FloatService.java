package com.kongye.floatball;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.webkit.*;
import android.widget.*;
import java.util.*;

public class FloatService extends Service {
    private static volatile java.lang.ref.WeakReference<FloatService> active = new java.lang.ref.WeakReference<>(null);
    static FloatService current() { return active.get(); }
    public static boolean running;
    private String foreground="",appMode="normal";private boolean captureVisible=true,customBallArt;
    static final String REFRESH="com.kongye.floatball.REFRESH",STOP="com.kongye.floatball.STOP",RECOVER="com.kongye.floatball.RECOVER";private long recoveryUntil;
    private WindowManager windows;
    private WindowManager.LayoutParams ballParams, resizeWindow;
    private int ballSizePixels;
    private FrameLayout ballWindow,ball,panel,resizeRoot,resizeBall;
    private BallLoadingIndicator ballLoading;
    private boolean comicLoading;
    private boolean finishingResize;
    private boolean resizeReady, finishWhenReady;
    private final Runnable resizeTimeout = this::abortResize;
    private Runnable removeDrawListener;
    private float resizeCenterY;
    private int resizeGeneration;
    private final Runnable finishResize = this::finishBallResize;
    private boolean menuManaging;private LinearLayout menuGrid,menuManageBar;private FrameLayout menuManageButton;private ArrayList<String> menuOrder,menuSelected;private FloatingBrowser browser;private AppLauncher appLauncher;private TextView panelHeading;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ValueAnimator snapAnimator,recoveryAnimator;private RecoveryPulse recoveryPulse;private boolean stopping;private int stopGeneration;private Runnable stopAfterMotion;
    private BallTouch touch;
    private boolean captureInFlight;
    private CaptureController captures;
    private RecordingSetup recordingSetup;
    private CaptureDisplayWatch setupDisplay;
    private SubtitleSession subtitles;
    private ComicSession comics;
    private boolean comicActive(){return comics!=null&&comics.isActive();}
    private ComicSession comicSession(){if(comics==null)comics=new ComicSession(this,()->captureInFlight||captures.isActive()||ScreenRecordingService.running||panel!=null||browser!=null||quickDock.isVisible()||(touch!=null&&touch.pressed),this::setComicLoading);return comics;}
    void stopComics(){if(comics!=null)comics.stop();setComicLoading(false);}
    void comicScreenEvent(android.view.accessibility.AccessibilityEvent event){if(comics!=null)comics.screenEvent(event);}
    private void setComicLoading(boolean loading){
        if(comicLoading==loading)return;
        comicLoading=loading;
        if(ballLoading!=null)ballLoading.setLoading(loading);
        if(ball==null||stopping)return;
        if(loading){
            handler.removeCallbacks(fade);
            if(!appMode.equals("hidden")){ball.animate().cancel();ball.setAlpha(1f);}
        }else wakeBall();
    }

    private PasswordFillController passwordFill;private int vaultStartGeneration;
    private android.animation.AnimatorSet pullAnimator;
    private QuickDock quickDock;private GestureCaptureOverlay captureTarget;private boolean followReturning;private int followHomeX,followHomeY;
    private boolean renderedDark;private int displayRotation;
    private boolean interactive;
    private final Runnable themeTick = new Runnable() {
        @Override public void run() {
            if (!interactive || current() != FloatService.this) return;
            boolean now = ThemePolicy.isDark(FloatService.this);
            if (now != renderedDark) {
                ThemePolicy.apply(FloatService.this);
                renderedDark = now;
                setTheme(now ? R.style.AppThemeDark : R.style.AppTheme);
                closePanel();
            }
            scheduleTheme();
        }
    };
    private void scheduleTheme() {
        handler.removeCallbacks(themeTick);
        if (!interactive) return;
        SharedPreferences prefs = Prefs.of(this);
        if (!"schedule".equals(prefs.getString("theme", "system"))) return;
        long delay = ThemeSchedule.nextCheckMillis(java.time.ZonedDateTime.now(),
                prefs.getInt("dark_start", 1320), prefs.getInt("dark_end", 420));
        if (delay > 0) handler.postDelayed(themeTick, delay);
    }
    private void refreshTheme() {
        handler.removeCallbacks(themeTick);
        if (interactive) handler.post(themeTick);
    }
    private final AppModeUsage appModeUsage = new AppModeUsage();
    private final Runnable reloadAppModes = () -> {
        if (current() != this) return;
        appModeUsage.configure(Prefs.of(this).getAll());
        foregroundChanged(foreground);
        scheduleWatchdog(250);
    };
    // Keep a strong reference. A backup restore can notify many keys in the same main-loop turn.
    private final SharedPreferences.OnSharedPreferenceChangeListener appModeListener = (prefs, key) -> {
        if (key == null || key.equals("theme") || key.equals("dark_start") || key.equals("dark_end")) {
            refreshTheme();
        }
        if (key == null || key.startsWith("app_mode_")) {
            handler.removeCallbacks(reloadAppModes);
            handler.post(reloadAppModes);
        }
    };

    private boolean updateAppModeFallback(boolean locked) {
        boolean connected = AssistService.instance != null && !AssistService.foregroundPackage.isEmpty();
        if (!appModeUsage.needsFallback(interactive, locked, connected)) return false;
        try {
            android.app.usage.UsageStatsManager manager = getSystemService(android.app.usage.UsageStatsManager.class);
            if (manager == null || !AppCatalog.hasUsage(this)) {
                appModeUsage.reset();
                return false;
            }
            long now = System.currentTimeMillis();
            android.app.usage.UsageEvents events = manager.queryEvents(appModeUsage.queryStart(now), now);
            if (events == null) {
                appModeUsage.reset();
                return true;
            }
            android.app.usage.UsageEvents.Event event = new android.app.usage.UsageEvents.Event();
            String pkg = null;
            long last = 0;
            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                if (event.getEventType() == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
                        && event.getTimeStamp() >= last && event.getPackageName() != null
                        && !"com.android.systemui".equals(event.getPackageName())) {
                    last = event.getTimeStamp();
                    pkg = event.getPackageName();
                }
            }
            if (pkg != null && !pkg.equals(foreground)) foregroundChanged(pkg);
            return true;
        } catch (SecurityException denied) {
            // Permission can be revoked between the AppOps check and queryEvents.
            appModeUsage.reset();
            return false;
        }
    }
    private final Runnable fade=()->{if(ball!=null&&!comicLoading&&panel==null&&browser==null&&(quickDock==null||!quickDock.isVisible())&&!appMode.equals("hidden")&&Prefs.of(this).getBoolean("fade",true))ball.animate().alpha(baseAlpha()*.45f).setDuration(300).start();};
    private final Runnable wakeAfterUnlock = () -> {
        if (!interactive || current() != this) return;
        applyPolicy();
        wakeBall();
    };

    private void screenChanged(boolean on) {
        interactive = on;
        if (!on) abortResize();
        handler.removeCallbacks(fade);
        handler.removeCallbacks(themeTick);
        handler.removeCallbacks(ballWatchdog);
        handler.removeCallbacks(wakeAfterUnlock);
        appModeUsage.reset();
        if (on) {
            handler.post(themeTick);
            handler.postDelayed(ballWatchdog, 250);
            handler.postDelayed(wakeAfterUnlock, 250);
        }
        AccessibilityRecovery.screenChanged(on);
    }

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                screenChanged(false);
                closeRecordingSetup();
                clearRecovery();
                vaultStartGeneration++;
                if (passwordFill != null) passwordFill.cancel();
                subtitles.stop();
                stopComics();
                closePanel();
                if (captures != null && captures.isActive()) {
                    Prefs.of(c).edit().putString("last_capture_cancel_reason","screen_off").apply();
                    captures.cancel();
                }
                hideCaptureTarget();
                handler.removeCallbacks(fade);
                if (ball != null) ball.setVisibility(View.GONE);
            } else if (Intent.ACTION_USER_PRESENT.equals(i.getAction()) || Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                screenChanged(true);
            } else if (Intent.ACTION_TIME_CHANGED.equals(i.getAction()) || Intent.ACTION_TIMEZONE_CHANGED.equals(i.getAction())) {
                refreshTheme();
            }
        }
    };
    @Override public void onCreate(){
        super.onCreate();active=new java.lang.ref.WeakReference<>(this);BallSettings.migrate(this);foreground=AssistService.foregroundPackage;appMode=AppBehavior.mode(this,foreground);QuickActions.migrate(this);ThemePolicy.apply(this);renderedDark=Ui.dark;setTheme(Ui.dark?R.style.AppThemeDark:R.style.AppTheme);windows=OverlayWindows.get(this);displayRotation=windows.getDefaultDisplay().getRotation();quickDock=new QuickDock(this,this::perform);captures=new CaptureController(this,visible->{captureVisible=visible;applyPolicy();});subtitles=new SubtitleSession(this,()->captureInFlight||captures.isActive()||ScreenRecordingService.running||panel!=null||browser!=null||quickDock.isVisible()||(touch!=null&&touch.pressed));
        IntentFilter filter=new IntentFilter();filter.addAction(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_USER_PRESENT);filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenReceiver,filter);AppCatalog.prefetch(this);
        Prefs.of(this).registerOnSharedPreferenceChangeListener(appModeListener);
        appModeUsage.configure(Prefs.of(this).getAll());
        interactive = getSystemService(PowerManager.class).isInteractive();
        if (interactive) {
            handler.postDelayed(ballWatchdog, 300);
            scheduleTheme();
        }
        AccessibilityRecovery.attach(this);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if((intent==null||UpdateRestoreReceiver.RESTORE.equals(intent.getAction()))&&!UpdateRestoreReceiver.enabled(this)){
            if(running&&!stopping)return START_STICKY;
            stopSelf();return START_NOT_STICKY;
        }
        if(intent!=null&&STOP.equals(intent.getAction())){UpdateRestoreReceiver.remember(this,false);stopWithMotion();return START_NOT_STICKY;}
        if(stopping){stopGeneration++;handler.removeCallbacks(stopAfterMotion);stopping=false;running=true;if(ball!=null){ballParams.alpha=1;ball.animate().cancel();ball.setScaleX(1);ball.setScaleY(1);applyPolicy();wakeBall();}MainActivity.runningChanged();}
        if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}
        if(intent!=null&&REFRESH.equals(intent.getAction())){appMode=AppBehavior.mode(this,foreground);ThemePolicy.apply(this);renderedDark=Ui.dark;setTheme(Ui.dark?R.style.AppThemeDark:R.style.AppTheme);closeToolPanels();removeBall();}
        boolean wasRunning=running;if(ball==null)try{addBall();}catch(RuntimeException e){toast("无法显示悬浮窗，请检查权限");stopSelf();return START_NOT_STICKY;}
        running=true;if(!wasRunning){MainActivity.runningChanged();if(ball!=null&&ball.getVisibility()==View.VISIBLE&&!appMode.equals("hidden")){ball.setAlpha(0);ball.setScaleX(.65f);ball.setScaleY(.65f);ball.animate().alpha(baseAlpha()).scaleX(1).scaleY(1).setDuration(android.animation.ValueAnimator.areAnimatorsEnabled()?750:0).start();}}if(intent!=null&&RECOVER.equals(intent.getAction()))recoverBall();
        UpdateRestoreReceiver.remember(this,true);
        if(intent!=null&&intent.hasExtra("action")){String action=intent.getStringExtra("action");handler.postDelayed(()->perform(action),wasRunning&&"apps".equals(action)?0:220);}
        BallArt.prepare(this,()->{if(current()==this&&running)startService(new Intent(this,FloatService.class).setAction(REFRESH));});return START_STICKY;
    }
    @Override public IBinder onBind(Intent i){return null;}
    private int dp(float value){return Ui.dp(this,value);}
    private final android.util.DisplayMetrics screenMetrics = new android.util.DisplayMetrics();
    private int screenWidth(){windows.getDefaultDisplay().getRealMetrics(screenMetrics);return screenMetrics.widthPixels;}
    private int screenHeight(){windows.getDefaultDisplay().getRealMetrics(screenMetrics);return screenMetrics.heightPixels;}
    private float baseAlpha(){return Prefs.of(this).getInt("opacity",90)/100f;}
    private void addBall(){
        int size=BallSettings.pixels(this);
        ballSizePixels=size;
        touch=new BallTouch(this);
        ball=touch;
        ball.setFocusable(true);
        ball.setContentDescription("空叶悬浮球：点击菜单，双击返回，按住后拖动");
        if(Build.VERSION.SDK_INT>=29)ball.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0,0,size,size)));
        View art=BallArt.create(this,size);customBallArt=art!=null;BallArt.styleContainer(ball,art!=null);View leaf=art==null?new Ui.Icon(this,"ball_leaf",BallArt.FOREGROUND):art;int iconSize=art==null?Math.round(size*BallArt.LEAF_SCALE):size;FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(iconSize,iconSize,Gravity.CENTER);ball.addView(leaf,lp);
        ballLoading=new BallLoadingIndicator(this,customBallArt);ball.addView(ballLoading,new FrameLayout.LayoutParams(-1,-1));ballLoading.setLoading(comicLoading);
        int[] artSize=art!=null?BallArt.dimensions(this,size):new int[]{size,size};if(art!=null)leaf.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));ballParams=new WindowManager.LayoutParams(artSize[0],artSize[1],WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,PixelFormat.TRANSLUCENT);
        centerLeaf(ball, artSize[0], artSize[1], iconSize);
        ballParams.setTitle("空叶悬浮球");if(Build.VERSION.SDK_INT>=30)ballParams.setFitInsetsTypes(0);if(Build.VERSION.SDK_INT>=28)ballParams.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;ballParams.gravity=Gravity.TOP|Gravity.LEFT;
        SharedPreferences prefs=Prefs.of(this);
        int width=screenWidth(), height=screenHeight(), gapX=edgeGap(), gapY=edgeGapY();
        ballParams.x=GestureRules.clamp(prefs.getInt("x",width-ballParams.width-gapX),gapX,width-ballParams.width-gapX);
        ballParams.y=GestureRules.clamp(prefs.getInt("y",height/3),gapY,height-ballParams.height-gapY);
        if(prefs.getBoolean("snap",true))ballParams.x=GestureRules.edgeWithInset(ballParams.x,width,ballParams.width,gapX);
        ball.setAlpha(baseAlpha());ball.setOnClickListener(v->{if(comicActive())comics.showActions();else if(subtitles.isActive())subtitles.showActions();else perform(Prefs.action(this,"tap"));});
        ballWindow = new FrameLayout(this);
        ballWindow.addOnAttachStateChangeListener(ballAttachment);
        ballWindow.addView(ball, new FrameLayout.LayoutParams(-1, -1));
        windows.addView(ballWindow, ballParams);
        applyPolicy();wakeBall();
        KeyguardManager km=getSystemService(KeyguardManager.class);if(km.isKeyguardLocked())ball.setVisibility(View.GONE);
    }
    private int edgeGap(){return BallSettings.edgeInset(this,ballParams.width,false,customBallArt);}
    private int edgeGapY(){return BallSettings.edgeInset(this,ballParams.height,true,customBallArt);}

    void beginBallResize() {
        if (!interactive || ball == null || !ball.isAttachedToWindow() || stopping) return;
        handler.removeCallbacks(finishResize);
        finishWhenReady = false;
        resizeGeneration++;
        if (resizeWindow != null) {
            if (finishingResize) cancelDrawWait();
            finishingResize = false;
            return;
        }
        clearRecovery();
        if (snapAnimator != null) snapAnimator.cancel();
        followReturning = false;
        handler.removeCallbacks(fade);
        ball.animate().cancel();
        resizeCenterY = ballParams.y + ball.getTranslationY() + ballParams.height / 2f;

        FrameLayout root = new FrameLayout(this);
        FrameLayout replica = new FrameLayout(this);
        View artwork = BallArt.create(this, dp(BallScale.dp(500)));
        BallArt.styleContainer(replica, artwork != null);
        replica.setAlpha(ball.getAlpha());
        replica.addView(artwork == null ? new Ui.Icon(this, "ball_leaf", BallArt.FOREGROUND) : artwork);
        root.addView(replica);
        WindowManager.LayoutParams window = new WindowManager.LayoutParams();
        window.copyFrom(ballParams);
        window.x = window.y = 0;
        window.width = screenWidth();
        window.height = screenHeight();
        window.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        window.setTitle("空叶悬浮球大小调整");
        resizeRoot = root;
        resizeBall = replica;
        resizeWindow = window;
        finishingResize = false;
        resizeReady = false;
        layoutResizeReplica();
        try {
            windows.addView(root, window);
            afterDraw(root, window.width, window.height, () -> {
                if (resizeRoot != root) return;
                resizeReady = true;
                if (ballWindow != null) ballWindow.setAlpha(0);
                if (finishWhenReady) finishBallResize();
            });
        } catch (RuntimeException unavailable) {
            clearResizeReplica();
        }
    }

    void endBallResize() {
        if (resizeWindow == null) return;
        handler.removeCallbacks(finishResize);
        // Consecutive taps share the same replica until the user pauses.
        handler.postDelayed(finishResize, 140);
    }

    private void finishBallResize() {
        if (resizeWindow == null || finishingResize) return;
        if (!resizeReady) {
            finishWhenReady = true;
            return;
        }
        finishingResize = true;
        int generation = resizeGeneration;
        FrameLayout root = resizeRoot;
        FrameLayout original = ballWindow;
        // Keep the replica stationary until the original has drawn its final bounds.
        original.setAlpha(0);
        try { windows.updateViewLayout(original, ballParams); }
        catch (IllegalArgumentException detached) { clearResizeReplica(); return; }
        afterDraw(original, ballParams.width, ballParams.height, () -> {
            if (resizeRoot != root || ballWindow != original || generation != resizeGeneration) return;
            original.setAlpha(1);
            clearResizeReplica();
            saveAppearancePosition();
            handler.postDelayed(fade, 3000);
        });
    }

    private void afterDraw(View view, int width, int height, Runnable action) {
        cancelDrawWait();
        // A removed window, a changed size or a dropped frame can prevent the commit callback.
        handler.postDelayed(resizeTimeout, 1200);
        class DrawWait implements ViewTreeObserver.OnDrawListener, Runnable {
            @Override public void run() {
                ViewTreeObserver observer = view.getViewTreeObserver();
                if (observer.isAlive()) {
                    observer.removeOnDrawListener(this);
                    if (Build.VERSION.SDK_INT >= 29) observer.unregisterFrameCommitCallback(committed);
                }
                view.removeCallbacks(committed);
            }
            boolean scheduled;
            final Runnable committed = () -> {
                if (removeDrawListener != this) return;
                cancelDrawWait();
                action.run();
            };
            @Override public void onDraw() {
                if (scheduled || view.getWidth() != width || view.getHeight() != height) return;
                scheduled = true;
                if (Build.VERSION.SDK_INT >= 29 && view.isHardwareAccelerated()) {
                    view.getViewTreeObserver().registerFrameCommitCallback(committed);
                    view.postInvalidateOnAnimation();
                } else {
                    view.postOnAnimation(committed);
                }
            }
        }
        DrawWait listener = new DrawWait();
        removeDrawListener = listener;
        view.getViewTreeObserver().addOnDrawListener(listener);
        view.invalidate();
    }

    private void cancelDrawWait() {
        handler.removeCallbacks(resizeTimeout);
        if (removeDrawListener != null) removeDrawListener.run();
        removeDrawListener = null;
    }

    private void abortResize() {
        if (resizeWindow == null) return;
        clearResizeReplica();
        updateBall();
        if (interactive) wakeBall();
    }

    private void layoutResizeReplica() {
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ballParams.width, ballParams.height);
        at.leftMargin = ballParams.x;
        at.topMargin = ballParams.y;
        at.gravity = Gravity.TOP | Gravity.LEFT;
        resizeBall.setLayoutParams(at);
        resizeBall.setTranslationY(resizeCenterY - ballParams.height / 2f - ballParams.y);
        int iconSize = Math.round(ballSizePixels * BallArt.LEAF_SCALE);
        resizeBall.getChildAt(0).setLayoutParams(new FrameLayout.LayoutParams(
                customBallArt ? -1 : iconSize, customBallArt ? -1 : iconSize, Gravity.CENTER));
        centerLeaf(resizeBall, ballParams.width, ballParams.height, iconSize);
    }

    private void centerLeaf(FrameLayout container, int width, int height, int iconSize) {
        if (customBallArt) return;
        View icon = container.getChildAt(0);
        // FrameLayout rounds centered margins down. Keep odd and even sizes on the same center.
        icon.setTranslationX((width - iconSize) / 2f - (width - iconSize) / 2);
        icon.setTranslationY((height - iconSize) / 2f - (height - iconSize) / 2);
    }

    private void clearResizeReplica() {
        handler.removeCallbacks(finishResize);
        cancelDrawWait();
        resizeGeneration++;
        if (resizeRoot != null) {
            try { windows.removeView(resizeRoot); }
            catch (IllegalArgumentException ignored) {}
        }
        resizeRoot = resizeBall = null;
        resizeWindow = null;
        finishingResize = false;
        resizeReady = false;
        finishWhenReady = false;
        if (ballWindow != null) ballWindow.setAlpha(1);
    }

    void updateBallAppearance(boolean savePosition) {
        if (ball == null || stopping) return;
        if (resizeWindow == null && (touch == null || !touch.pressed)) {
            clearRecovery();
            if (snapAnimator != null) snapAnimator.cancel();
            followReturning = false;
        }
        int width = screenWidth();
        int height = screenHeight();
        int oldWidth = ballParams.width;
        int oldHeight = ballParams.height;
        int oldInset = edgeGap();
        int centerX = ballParams.x + oldWidth / 2;
        float centerY = resizeWindow != null ? resizeCenterY
                : ballParams.y + ball.getTranslationY() + oldHeight / 2f;
        boolean left = centerX < width / 2;
        boolean keepEdge = Prefs.of(this).getBoolean("snap", true);
        int size = BallSettings.pixels(this);
        if (size != ballSizePixels) {
            int previousEdge = left ? oldInset : width - oldWidth - oldInset;
            keepEdge |= ballParams.x == previousEdge;
            ballSizePixels = size;
            int[] bounds = customBallArt ? BallArt.dimensions(this, size) : new int[]{size, size};
            ballParams.width = bounds[0];
            ballParams.height = bounds[1];
            if (!customBallArt) {
                int iconSize = Math.round(size * BallArt.LEAF_SCALE);
                ball.getChildAt(0).setLayoutParams(new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
                centerLeaf(ball, bounds[0], bounds[1], iconSize);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ball.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, bounds[0], bounds[1])));
            }
        }
        int insetX = edgeGap();
        int insetY = edgeGapY();
        if (keepEdge) {
            ballParams.x = left ? insetX : width - ballParams.width - insetX;
        } else {
            ballParams.x = GestureRules.clamp(centerX - ballParams.width / 2, insetX, width - ballParams.width - insetX);
        }
        float targetY = Math.max(insetY, Math.min(height - ballParams.height - insetY, centerY - ballParams.height / 2f));
        ballParams.y = Math.round(targetY);
        ball.setTranslationY(targetY - ballParams.y);
        updateBall();
        if (resizeWindow == null) wakeBall();
        if (savePosition) savePosition();
    }

    void saveAppearancePosition() {
        if (ball != null && !stopping) savePosition();
    }
    void foregroundChanged(String pkg){if(pkg==null||pkg.isEmpty())scheduleWatchdog(250);if(comics!=null)comics.foregroundChanged();foreground=pkg==null?"":pkg;String next=AppBehavior.mode(this,foreground);if(!next.equals(appMode)){appMode=next;if(next.equals("disabled")){subtitles.stop();stopComics();closePanel();quickDock.close();hideCaptureTarget();if(touch!=null){touch.pressed=false;handler.removeCallbacks(touch.single);handler.removeCallbacks(touch.hold);handler.removeCallbacks(touch.arm);}}applyPolicy();}}
    private void applyPolicy(){if(ball==null||stopping)return;String effective=SystemClock.uptimeMillis()<recoveryUntil?"normal":appMode;boolean disabled=effective.equals("disabled"),locked=!interactive||getSystemService(KeyguardManager.class).isKeyguardLocked();ball.animate().cancel();ball.setScaleX(1);ball.setScaleY(1);boolean hidden=effective.equals("hidden");if(hidden){ball.setBackground(null);ball.setElevation(0);ball.setAlpha(1);}else{BallArt.styleContainer(ball,customBallArt);ball.setAlpha(comicLoading?1f:baseAlpha());}for(int i=0;i<ball.getChildCount();i++){View child=ball.getChildAt(i);if(child!=ballLoading){child.setAlpha(hidden?0:1);child.setVisibility(hidden?View.INVISIBLE:View.VISIBLE);}}if(ballLoading!=null)ballLoading.setSuppressed(hidden);boolean recording=ScreenRecordingService.running;ball.setVisibility(disabled||locked||recording?View.GONE:captureVisible?View.VISIBLE:View.INVISIBLE);if(disabled||recording)ballParams.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;else ballParams.flags&=~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;updateBall();if((getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putString("qa_ball_app_mode",appMode).putString("qa_ball_foreground",foreground).putBoolean("qa_ball_touchable",!disabled&&!recording).putBoolean("qa_ball_visible",ball.getVisibility()==View.VISIBLE).putFloat("qa_ball_alpha",appMode.equals("hidden")?0:ball.getAlpha()).apply();}
    int[] recordingAnchor(){int size=ballParams==null?dp(48):ballParams.width;return new int[]{Math.max(0,Math.min(screenWidth()-dp(58),(ballParams==null?screenWidth()-size:ballParams.x)+size/2-dp(27))),Math.max(dp(30),Math.min(screenHeight()-dp(66),(ballParams==null?screenHeight()/3:ballParams.y)+(ballParams==null?size:ballParams.height)/2-dp(27)))};}
    void recordingChanged(){if(ScreenRecordingService.running){closePanel();hideCaptureTarget();if(touch!=null){touch.pressed=false;handler.removeCallbacks(touch.single);handler.removeCallbacks(touch.hold);handler.removeCallbacks(touch.arm);}}applyPolicy();wakeBall();}
    private void stopWithMotion(){
        closeRecordingSetup();
        subtitles.stop();stopComics();
        endBallResize();
        if(stopping)return;stopping=true;running=false;MainActivity.runningChanged();closePanel();hideCaptureTarget();clearRecovery();handler.removeCallbacks(fade);
        if(captures!=null&&captures.isActive())captures.cancel();
        if(ball!=null){ballParams.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;updateBall();ball.animate().cancel();}
        int token=++stopGeneration;stopAfterMotion=()->{if(!stopping||token!=stopGeneration)return;handler.removeCallbacks(stopAfterMotion);if(ball!=null){ball.animate().cancel();ball.setAlpha(0);ball.setVisibility(View.INVISIBLE);ballParams.alpha=0;updateBall();if((getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putFloat("qa_stop_window_alpha",ballParams.alpha).putFloat("qa_stop_view_alpha",ball.getAlpha()).putInt("qa_stop_visibility",ball.getVisibility()).apply();}handler.postDelayed(()->{if(stopping&&token==stopGeneration)stopSelf();},48);};
        if(ball!=null&&ValueAnimator.areAnimatorsEnabled())ball.animate().alpha(0).scaleX(.65f).scaleY(.65f).setDuration(650).withEndAction(stopAfterMotion).start();else handler.post(stopAfterMotion);
        handler.postDelayed(stopAfterMotion,900);
    }
    private final Runnable restoreAppPolicy = this::applyPolicy;

    private void clearRecovery() {
        if (recoveryAnimator != null) {
            recoveryAnimator.removeAllListeners();
            recoveryAnimator.cancel();
            recoveryAnimator = null;
        }
        if (recoveryPulse != null) {
            recoveryPulse.dismiss();
            try { windows.removeView(recoveryPulse); } catch (IllegalArgumentException ignored) {}
            recoveryPulse = null;
        }
    }

    private RecoveryGeometry recoveryPath() {
        return RecoveryGeometry.plan(screenWidth(), screenHeight(), ballParams.width, ballParams.height,
                ballParams.x, ballParams.y, dp(16), dp(24), dp(22));
    }

    private void moveRecoveryBall(int x, int y) {
        if (ballParams.x == x && ballParams.y == y) return;
        ballParams.x = x;
        ballParams.y = y;
        updateBall();
    }

    private void recoverBall() {
        if (ScreenRecordingService.running) {
            startService(new Intent(this, ScreenRecordingService.class).setAction(ScreenRecordingService.SHOW));
            return;
        }
        if (ball == null) return;
        abortResize();
        clearRecovery();
        closePanel();
        captureVisible = true;
        recoveryUntil = SystemClock.uptimeMillis() + 8000;
        handler.removeCallbacks(restoreAppPolicy);
        handler.postDelayed(restoreAppPolicy, 8100);
        if (touch != null) {
            touch.pressed = touch.pendingTap = touch.pendingComicTap = false;
            handler.removeCallbacks(touch.single);
            handler.removeCallbacks(touch.hold);
            handler.removeCallbacks(touch.arm);
        }
        hideCaptureTarget();
        cancelPull();
        if (snapAnimator != null) snapAnimator.cancel();
        followReturning = false;
        ball.setTranslationY(0);
        RecoveryGeometry path = recoveryPath();
        ballParams.x = path.fromX();
        ballParams.y = path.fromY();
        applyPolicy();
        wakeBall();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            moveRecoveryBall(path.toX(), path.toY());
            savePosition();
            return;
        }

        // The only touchable window remains the original ball at its normal size.
        WindowManager.LayoutParams p = new WindowManager.LayoutParams();
        p.copyFrom(ballParams);
        p.x = path.left();
        p.y = path.top();
        p.width = path.right() - p.x;
        p.height = path.bottom() - p.y;
        p.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        p.setTitle("空叶找回光圈");
        recoveryPulse = new RecoveryPulse(this, ballWindow, ball);
        try {
            windows.addView(recoveryPulse, p);
        } catch (RuntimeException unavailable) {
            recoveryPulse = null;
            moveRecoveryBall(path.toX(), path.toY());
            savePosition();
            return;
        }
        recoveryAnimator = ValueAnimator.ofFloat(0, 1, 0);
        recoveryAnimator.setDuration(800);
        recoveryAnimator.setRepeatCount(1);
        recoveryAnimator.setInterpolator(new android.view.animation.PathInterpolator(.25f, .1f, .25f, 1));
        recoveryAnimator.addUpdateListener(a -> {
            if (ball == null || stopping || recoveryPulse == null) return;
            float inward = Math.min(1, a.getCurrentPlayTime() / 250f);
            inward = 1 - (1 - inward) * (1 - inward);
            moveRecoveryBall(path.fromX() + Math.round((path.toX() - path.fromX()) * inward),
                    path.fromY() + Math.round((path.toY() - path.fromY()) * inward));
            recoveryPulse.phase = (float) a.getAnimatedValue();
            recoveryPulse.invalidate();
        });
        recoveryAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (ball != null) {
                    moveRecoveryBall(path.toX(), path.toY());
                    savePosition();
                }
                clearRecovery();
            }
        });
        recoveryAnimator.start();
    }
    private static final long IDLE_CHECK_MS = 15_000, FALLBACK_CHECK_MS = 1_500;
    private void scheduleWatchdog(long delay) {
        handler.removeCallbacks(ballWatchdog);
        if (interactive && current() == this) handler.postDelayed(ballWatchdog, delay);
    }
    // A window can be detached by the system or moved to another overlay host.
    private final View.OnAttachStateChangeListener ballAttachment = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) {
            if (v == ballWindow && !stopping) scheduleWatchdog(250);
        }
    };
    private final Runnable ballWatchdog = new Runnable() {
        @Override public void run() {
            if (!interactive || current() != FloatService.this) return;
            boolean needsFastCheck = false;
            if (running && Settings.canDrawOverlays(FloatService.this)) {
                boolean locked = getSystemService(KeyguardManager.class).isKeyguardLocked();
                needsFastCheck = updateAppModeFallback(locked);
                if (ball == null || !ball.isAttachedToWindow()) {
                    removeBall();
                    try { addBall(); } catch (RuntimeException unavailable) {
                        removeBall();
                        needsFastCheck = true;
                    }
                }
                if (captures != null && !captures.isActive()) captureVisible = true;
                if (ball != null && !locked && !ScreenRecordingService.running && captureVisible && !appMode.equals("disabled")) {
                    if (ball.getVisibility() != View.VISIBLE) applyPolicy();
                    if (SystemClock.uptimeMillis() >= recoveryUntil && (touch == null || !touch.pressed)) {
                        int min = edgeGap(), minY = edgeGapY();
                        windows.getDefaultDisplay().getRealMetrics(screenMetrics);
                        int maxX = screenMetrics.widthPixels - ballParams.width - min;
                        int maxY = screenMetrics.heightPixels - ballParams.height - minY;
                        int nx = GestureRules.clamp(ballParams.x,min,maxX), ny = GestureRules.clamp(ballParams.y,minY,maxY);
                        if (nx != ballParams.x || ny != ballParams.y) {
                            ballParams.x = nx;
                            ballParams.y = ny;
                            updateBall();
                            savePosition();
                        }
                    }
                }
            }
            scheduleWatchdog(needsFastCheck ? FALLBACK_CHECK_MS : IDLE_CHECK_MS);
        }
    };
    private void removeBall(){hideCaptureTarget();if(comics!=null)comics.peekOriginal(false);clearResizeReplica();cancelPull();clearRecovery();handler.removeCallbacks(fade);if(ballLoading!=null){ballLoading.stopImmediate();ballLoading=null;}if(touch!=null){handler.removeCallbacks(touch.single);handler.removeCallbacks(touch.hold);handler.removeCallbacks(touch.arm);touch=null;}if(snapAnimator!=null){snapAnimator.removeAllListeners();snapAnimator.cancel();snapAnimator=null;}if(ballWindow!=null){ballWindow.removeOnAttachStateChangeListener(ballAttachment);ball.animate().cancel();try{windows.removeView(ballWindow);}catch(IllegalArgumentException ignored){}ballWindow=null;ball=null;resizeWindow=null;}}
    private void wakeBall(){if(stopping)return;handler.removeCallbacks(fade);if(ball!=null){ball.animate().cancel();ball.setScaleX(1);ball.setScaleY(1);ball.setAlpha(appMode.equals("hidden")?1:comicLoading?1f:baseAlpha());if(!comicLoading)handler.postDelayed(fade,3000);}}
    private void vibrate(){if(Prefs.of(this).getBoolean("haptic",true)){Vibrator v=(Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null&&v.hasVibrator())v.vibrate(VibrationEffect.createOneShot(12,VibrationEffect.DEFAULT_AMPLITUDE));}}
    private void savePosition(){Prefs.of(this).edit().putInt("x",ballParams.x).putInt("y",ballParams.y).apply();if(browser!=null)browser.keepBallReachable();}
    private final class BallTouch extends FrameLayout {
        private CaptureBounds gestureDisplay;
        BallTouch(Context context){super(context);}
        float downX,downY,lastMoveX,lastMoveY,anchorX,anchorY,pointerX,pointerY;int initialX,initialY,maxFollow;long downAt;
        boolean moved,dragging,pendingTap,holdTriggered,holdMoved,pressed,armed,drawing,pulled,comicPress,pendingComicTap;
        final Runnable single=()->{
            boolean comic=pendingComicTap;
            pendingTap=pendingComicTap=false;
            if(!comic||comicActive())performClick();
        };
        @Override public boolean performClick(){
            // Keyboard and accessibility actions share the single-tap path.
            handler.removeCallbacks(single);
            pendingTap=pendingComicTap=false;
            if(this!=ball||stopping||!isShown()||!isEnabled())return false;
            return super.performClick();
        }
        final Runnable hold=()->{if(!pressed||moved||dragging)return;handler.removeCallbacks(single);pendingTap=pendingComicTap=false;holdTriggered=true;holdMoved=false;touchReceipt("HOLD",downX,downY);vibrate();if(comicPress){if(comicActive())comics.peekOriginal(true);}else perform(Prefs.action(FloatService.this,"long"));};
        final Runnable arm=()->{if(!pressed||!dragging||armed||cancelStaleDrag())return;armed=true;anchorX=captureX();anchorY=captureY();vibrate();showCaptureCross();Prefs.of(FloatService.this).edit().putString("drag_cross_state","yellow").apply();};
        private boolean cancelStaleDrag(){
            CaptureBounds now=CaptureBounds.current(windows);
            if(now.equals(gestureDisplay))return false;
            pressed=dragging=armed=drawing=false;
            reset();
            int dx=edgeGap(),dy=edgeGapY();
            ballParams.x=GestureRules.clamp(initialX,dx,now.width()-ballParams.width-dx);
            ballParams.y=GestureRules.clamp(initialY,dy,now.height()-ballParams.height-dy);
            updateBall();
            toast("屏幕尺寸或方向已变化，请重新拖动");
            return true;
        }
        private void reset(){cancelPull();handler.removeCallbacks(hold);handler.removeCallbacks(arm);hideCaptureTarget();if(ball!=null){ball.setScaleX(1);ball.setScaleY(1);}}
        private void restore(){ballParams.x=initialX;ballParams.y=initialY;updateBall();}
        @Override public boolean onTouchEvent(MotionEvent event){
            if(this!=ball||stopping)return false;
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN)gestureDisplay=CaptureBounds.current(windows);
            else if(!pressed)return false;
            pointerX=event.getRawX();pointerY=event.getRawY();
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN->{touchReceipt("DOWN",event.getRawX(),event.getRawY());comicPress=comicActive();if(comicPress&&pendingTap)handler.removeCallbacks(single);clearRecovery();wakeBall();if(snapAnimator!=null)snapAnimator.cancel();if(followReturning){ballParams.x=followHomeX;ballParams.y=followHomeY;followReturning=false;updateBall();}downX=lastMoveX=event.getRawX();downY=lastMoveY=event.getRawY();initialX=ballParams.x;initialY=ballParams.y;downAt=SystemClock.uptimeMillis();moved=dragging=holdTriggered=holdMoved=armed=drawing=pulled=false;pressed=true;maxFollow=0;handler.postDelayed(hold,comicPress?400:650);return true;}
                case MotionEvent.ACTION_MOVE->{
                    float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
                    if(holdTriggered){if(Math.hypot(dx,dy)>dp(12))holdMoved=true;if(!comicPress&&holdMoved&&quickDock.isVisible())quickDock.hover(event.getRawX(),event.getRawY());return true;}
                    long duration=SystemClock.uptimeMillis()-downAt;if(Math.hypot(dx,dy)>dp(8)){moved=true;handler.removeCallbacks(hold);}
                    if(!dragging&&GestureRules.isDrag(dx,dy,duration,dp(8))){dragging=true;handler.removeCallbacks(single);pendingTap=pendingComicTap=false;vibrate();if(!comicPress){Prefs.of(FloatService.this).edit().putString("drag_cross_state","red").apply();handler.postDelayed(arm,450);}}
                    if(dragging){
                        if(!pulled&&pullingFromEdge(initialX,dx)){pulled=true;animatePull();}
                        ballParams.x=GestureRules.dragPosition(initialX,event.getRawX(),downX);ballParams.y=GestureRules.dragPosition(initialY,event.getRawY(),downY);updateBall();
                        if(!comicPress){
                            if(armed){drawing|=Math.hypot(captureX()-anchorX,captureY()-anchorY)>dp(12);}
                            else if(Math.hypot(event.getRawX()-lastMoveX,event.getRawY()-lastMoveY)>dp(2)){handler.removeCallbacks(arm);handler.postDelayed(arm,450);lastMoveX=event.getRawX();lastMoveY=event.getRawY();}
                            showCaptureCross();
                        }
                    }else if(moved&&Math.abs(dy)>Math.abs(dx)*1.2f){int offset=Math.round(GestureRules.followOffset(dy,dp(64)));ballParams.y=GestureRules.clamp(initialY+offset,edgeGapY(),screenHeight()-ballParams.height-edgeGapY());maxFollow=Math.abs(offset)>Math.abs(maxFollow)?offset:maxFollow;updateBall();ball.setScaleX(.94f);ball.setScaleY(1.06f);}
                    return true;
                }
                case MotionEvent.ACTION_UP->{
                    if(dragging&&!comicPress&&cancelStaleDrag())return true;
                    touchReceipt("UP",event.getRawX(),event.getRawY());pressed=false;reset();float dx=event.getRawX()-downX,dy=event.getRawY()-downY;long duration=SystemClock.uptimeMillis()-downAt;
                    if(comicPress){
                        comicPress=false;if(comics!=null)comics.peekOriginal(false);moved|=Math.hypot(dx,dy)>dp(8);
                        if(holdTriggered||duration>=400){handler.removeCallbacks(single);pendingTap=pendingComicTap=false;holdTriggered=false;return true;}
                        if(moved||dragging){handler.removeCallbacks(single);pendingTap=pendingComicTap=false;if(dragging)snap();else animateFollowHome(initialX,initialY,()->{});return true;}
                        restore();
                        if(pendingTap){handler.removeCallbacks(single);pendingTap=pendingComicTap=false;vibrate();if(comicActive())comics.toggleOriginal();}
                        else{pendingTap=pendingComicTap=true;handler.postDelayed(single,ViewConfiguration.getDoubleTapTimeout());}
                        return true;
                    }
                    if(holdTriggered){if(quickDock.isVisible()){if(holdMoved)quickDock.hover(event.getRawX(),event.getRawY());quickDock.release();}holdTriggered=false;return true;}
                    moved|=Math.hypot(dx,dy)>dp(8);
                    if(dragging){
                        if(armed)drawing|=Math.hypot(captureX()-anchorX,captureY()-anchorY)>dp(12);
                        if(drawing){if(subtitles.isActive()){restore();toast("请先关闭字幕翻译");return true;}Rect area=new Rect(Math.round(Math.min(anchorX,captureX())),Math.round(Math.min(anchorY,captureY())),Math.round(Math.max(anchorX,captureX())),Math.round(Math.max(anchorY,captureY())));restore();if(area.width()>=32&&area.height()>=32){captures.startRegion(area);return true;}}
                        if(armed){restore();perform("region");}else snap();return true;
                    }
                    String swipe=GestureRules.swipe(dx,dy,duration,dp(28));
                    if(swipe!=null){
                        handler.removeCallbacks(single);pendingTap=false;vibrate();
                        Prefs.of(FloatService.this).edit().putInt("last_swipe_follow_offset",maxFollow).apply();
                        String action=Prefs.action(FloatService.this,swipe);
                        // The visible page can start exiting as the ball returns to its edge.
                        boolean exitNow="settings".equals(action)&&AppMotion.isShowing();
                        animateFollowHome(initialX,initialY,()->{if(!exitNow)perform(action);});
                        if(exitNow)perform(action);
                    }
                    else if(!moved&&duration>=650){handler.removeCallbacks(single);pendingTap=false;perform(Prefs.action(FloatService.this,"long"));if(quickDock.isVisible())quickDock.close();}
                    else if(!moved){restore();if(subtitles.isActive()){performClick();return true;}if(pendingTap){handler.removeCallbacks(single);pendingTap=false;vibrate();perform(Prefs.action(FloatService.this,"double"));}else{pendingTap=true;pendingComicTap=false;handler.postDelayed(single,ViewConfiguration.getDoubleTapTimeout());}}
                    else animateFollowHome(initialX,initialY,()->{});return true;
                }
                case MotionEvent.ACTION_CANCEL->{touchReceipt("CANCEL",event.getRawX(),event.getRawY());pressed=false;reset();handler.removeCallbacks(single);pendingTap=pendingComicTap=false;if(comicPress&&comics!=null)comics.peekOriginal(false);comicPress=false;quickDock.close();if(dragging)snap();else restore();holdTriggered=false;return true;}
            }
            return true;
        }
    }
    private boolean pullingFromEdge(int initial,float dx){
        int edge=GestureRules.edgeWithInset(initial,screenWidth(),ballParams.width,edgeGap());
        boolean left=initial+ballParams.width/2<screenWidth()/2;
        return Math.abs(initial-edge)<=dp(8)&&(left?dx>dp(10):dx<-dp(10));
    }
    private void cancelPull(){if(pullAnimator!=null){pullAnimator.cancel();pullAnimator=null;}if(ball!=null){ball.setScaleX(1);ball.setScaleY(1);}}
    private void animatePull(){
        cancelPull();if(ball==null||!android.animation.ValueAnimator.areAnimatorsEnabled())return;
        // Transform only the ball: no window resizing or touch/capture-coordinate changes.
        android.animation.ObjectAnimator x=android.animation.ObjectAnimator.ofFloat(ball,View.SCALE_X,1,.74f,1,.91f,1);
        android.animation.ObjectAnimator y=android.animation.ObjectAnimator.ofFloat(ball,View.SCALE_Y,1,1,.80f,1,1);
        pullAnimator=new android.animation.AnimatorSet();pullAnimator.playTogether(x,y);pullAnimator.setDuration(480);
        pullAnimator.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        pullAnimator.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator a){if(ball!=null){ball.setScaleX(1);ball.setScaleY(1);}}});pullAnimator.start();
        if((getApplicationInfo().flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putInt("qa_pull_count",Prefs.of(this).getInt("qa_pull_count",0)+1).apply();
    }
    private void touchReceipt(String event,float x,float y){if((getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)Prefs.of(this).edit().putString("qa_touch_event",event).putFloat("qa_touch_x",x).putFloat("qa_touch_y",y).putLong("qa_touch_time",SystemClock.uptimeMillis()).apply();}
    private void animateFollowHome(int x,int y,Runnable done){
        if(ball==null)return;int startX=ballParams.x,startY=ballParams.y;followReturning=true;followHomeX=x;followHomeY=y;snapAnimator=ValueAnimator.ofFloat(0,1);snapAnimator.setDuration(160);
        snapAnimator.addUpdateListener(animation->{float t=(float)animation.getAnimatedValue();ballParams.x=startX+Math.round((x-startX)*t);ballParams.y=startY+Math.round((y-startY)*t);updateBall();});
        snapAnimator.addListener(new android.animation.AnimatorListenerAdapter(){boolean cancelled;@Override public void onAnimationCancel(android.animation.Animator animation){cancelled=true;}@Override public void onAnimationEnd(android.animation.Animator animation){if(!cancelled){followReturning=false;if(running)done.run();}}});snapAnimator.start();
    }
    private float captureX(){return GestureRules.capturePointer(touch.pointerX,touch.gestureDisplay.width(),dp(56),dp(96),dp(8));}
    private float captureY(){return GestureRules.capturePointer(touch.pointerY,touch.gestureDisplay.height(),dp(56),dp(96),dp(8));}
    private void showCaptureCross(){
        if(captureTarget==null){captureTarget=new GestureCaptureOverlay(this);WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.LEFT;p.alpha=1f;p.setTitle("空叶截图十字");if(Build.VERSION.SDK_INT>=30)p.setFitInsetsTypes(0);try{windows.addView(captureTarget,p);}catch(RuntimeException e){captureTarget=null;return;}}
        captureTarget.x=captureX();captureTarget.y=captureY();captureTarget.ready=touch.armed;captureTarget.drawing=touch.drawing;captureTarget.anchorX=touch.anchorX;captureTarget.anchorY=touch.anchorY;captureTarget.invalidate();
    }
    private void hideCaptureTarget(){if(captureTarget!=null){try{windows.removeView(captureTarget);}catch(IllegalArgumentException ignored){}captureTarget=null;}}

    private void updateBall() {
        if (ballWindow == null) return;
        if (resizeWindow != null) {
            layoutResizeReplica();
            return;
        }
        try { windows.updateViewLayout(ballWindow, ballParams); }
        catch (IllegalArgumentException ignored) {}
    }
    private void snap(){
        ballParams.y=GestureRules.clamp(ballParams.y,edgeGapY(),screenHeight()-ballParams.height-edgeGapY());if(!Prefs.of(this).getBoolean("snap",true)){ballParams.x=GestureRules.clamp(ballParams.x,edgeGap(),screenWidth()-ballParams.width-edgeGap());updateBall();savePosition();wakeBall();return;}
        int target=GestureRules.edgeWithInset(ballParams.x,screenWidth(),ballParams.width,edgeGap());
        snapAnimator=ValueAnimator.ofInt(ballParams.x,target);snapAnimator.setDuration(210);snapAnimator.addUpdateListener(a->{ballParams.x=(int)a.getAnimatedValue();updateBall();});snapAnimator.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator a){savePosition();wakeBall();}});snapAnimator.start();
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        refreshTheme();
        abortResize();
        closePanel();
        int rotation = windows.getDefaultDisplay().getRotation();
        boolean rotated = rotation != displayRotation;
        displayRotation = rotation;
        subtitles.displayChanged();if(comics!=null)comics.displayChanged();
        if (rotated && captures != null && captures.isActive()) {
            Prefs.of(this).edit().putString("last_capture_cancel_reason","rotation").apply();
            captures.cancel();
            toast("屏幕方向已改变，请重新开始截图");
        }
        hideCaptureTarget();
        if (ball == null || stopping) return;
        boolean recovering = recoveryPulse != null;
        if (recovering) clearRecovery();
        if (ballSizePixels != BallSettings.pixels(this)) {
            savePosition();
            removeBall();
            if (!Settings.canDrawOverlays(this)) return;
            try {
                addBall();
            } catch (RuntimeException unavailable) {
                // The watchdog retries when the window becomes available again.
                removeBall();
                scheduleWatchdog(250);
                return;
            }
        }
        if (recovering) {
            RecoveryGeometry path = recoveryPath();
            moveRecoveryBall(path.toX(), path.toY());
            savePosition();
            return;
        }
        int xInset = edgeGap(), yInset = edgeGapY();
        int width = screenWidth(), height = screenHeight();
        ballParams.x = Prefs.of(this).getBoolean("snap", true)
                ? GestureRules.edgeWithInset(ballParams.x, width, ballParams.width, xInset)
                : GestureRules.clamp(ballParams.x, xInset, width - ballParams.width - xInset);
        ballParams.y = GestureRules.clamp(ballParams.y, yInset, height - ballParams.height - yInset);
        updateBall();
        savePosition();
    }
    private void toast(String msg){Feedback.show(this,msg);}
    private void launch(Intent i){if(i.getComponent()!=null&&i.getComponent().getClassName().equals(QuickSettingsActivity.class.getName()))i.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);try{startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(RuntimeException e){toast("无法打开，请在主界面重试");}}
    static int[] ballCenter(){FloatService service=current();if(service==null||service.ball==null||!service.ball.isAttachedToWindow())return null;int[] at=new int[2];service.ball.getLocationOnScreen(at);at[0]+=service.ball.getWidth()/2;at[1]+=service.ball.getHeight()/2;return at;}
    static Rect ballBounds(){
        FloatService service=current();
        if(service==null||service.ball==null||!service.ball.isAttachedToWindow())return null;
        int[] position=new int[2];
        service.ball.getLocationOnScreen(position);
        return new Rect(position[0],position[1],position[0]+service.ball.getWidth(),position[1]+service.ball.getHeight());
    }
    // The foreground activity remains resumed throughout selection. Only Start
    // needs an activity, to obtain a fresh projection grant for this selection.
    private void showRecordingSetup(boolean gif, RecordingSpec previous) {
        if (current() != this || !running || stopping || !interactive) return;
        if (ScreenRecordingService.running) {
            startService(new Intent(this, ScreenRecordingService.class).setAction(ScreenRecordingService.SHOW));
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            toast("请先允许悬浮窗权限");
            return;
        }
        closeRecordingSetup();
        try {
            RecordingSetup next = new RecordingSetup(this, gif, this::requestRecording, this::closeRecordingSetup);
            recordingSetup = next;
            if (previous != null) next.restore(previous);
            setupDisplay = CaptureDisplayWatch.start(this, next.spec.display(), () -> {
                if (recordingSetup == next) showRecordingSetup(next.spec.gif, next.snapshot());
            });
            if (setupDisplay == null) {
                closeRecordingSetup();
                toast("录制区域已失效，请重新选择");
                return;
            }
            next.show();
        } catch (RuntimeException unavailable) {
            closeRecordingSetup();
            toast("无法打开录制选区，请重新尝试");
        }
    }

    void closeRecordingSetup() {
        if (setupDisplay != null) setupDisplay.close();
        setupDisplay = null;
        if (recordingSetup != null) recordingSetup.remove();
        recordingSetup = null;
    }

    static void resumeRecordingSetup(Context context, RecordingSpec spec) {
        FloatService owner = current();
        if (owner == null || owner.stopping || !running) {
            Feedback.show(context, "请开启悬浮球后重新选择录制区域");
        } else if (owner.recordingSetup == null) {
            owner.showRecordingSetup(spec.gif, spec);
        }
    }

    private void requestRecording() {
        if (recordingSetup == null || setupDisplay == null || !setupDisplay.valid()) return;
        Intent request = recordingSetup.spec.write(new Intent(this, ScreenRecordingActivity.class))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(request);
            closeRecordingSetup();
        } catch (RuntimeException unavailable) {
            toast("无法请求录制授权");
        }
    }

    void perform(String action){
        if(action==null||!running||captureInFlight)return;action=Prefs.canonicalAction(action);if("none".equals(action))return;
        int vaultRequest=++vaultStartGeneration;if(passwordFill!=null)passwordFill.cancel();
        boolean recordingKeyboard=(action.equals("record")||action.equals("gif_record"))&&RecordingLaunch.keyboardVisible();
        if (recordingSetup != null && java.util.Set.of("region","longshot","screenshot","subtitle","comic").contains(action)) {
            toast("请先关闭录制选区");
            return;
        }
        if(captures!=null&&captures.isActive()&&!captures.allowsBall()){toast("请先完成或取消当前截图");return;}
        if("quick".equals(action)){if(touch==null||!touch.pressed)return;closeToolPanels();int[] center=ballCenter();if(center!=null)quickDock.show(center[0],center[1]);return;}
        if((subtitles.isActive()||comicActive())&&java.util.Set.of("region","longshot","screenshot","record","gif_record").contains(action)){toast("请先关闭字幕翻译");return;}
        if("menu".equals(action)&&comicActive()){comics.showActions();return;}
        if("menu".equals(action)){if(panel!=null||browser!=null&&!browser.isPinned())closeToolPanels();else showMenu();return;}
        closeToolPanels();vibrate();if(action.startsWith("edit_slot:")){try{launch(new Intent(this,QuickSettingsActivity.class).putExtra("edit_slot",Integer.parseInt(action.substring(10))));}catch(NumberFormatException ignored){}return;}if(action.startsWith("app:")){launchApp(action.substring(4));return;}
        switch(action){
            case "password_fill" -> {if(passwordFill==null)passwordFill=new PasswordFillController(this);handler.postDelayed(()->{if(running&&vaultRequest==vaultStartGeneration)passwordFill.start();},180);}
            case "none" -> {}
            case "subtitle" -> {stopComics();subtitles.start();}
            case "comic" -> {subtitles.stop();comicSession().start();}
            case "notes" -> showNotes();
            case "browser" -> showBrowser();
            case "apps" -> showApps();
            case "recent_apps" -> showApps("recent");
            case "favorite_apps" -> showApps("favorites");
            case "manage_apps" -> showApps("manage");
            case "manage_quick" -> launch(new Intent(this,QuickSettingsActivity.class));
            case "region" -> captures.start(false);
            case "longshot" -> captures.start(true);
            case "record", "gif_record" -> {
                boolean gif = action.equals("gif_record");
                RecordingLaunch.open(recordingKeyboard, () -> {
                    if (vaultRequest == vaultStartGeneration) showRecordingSetup(gif, null);
                });
            }
            case "record_stop" -> {if(ScreenRecordingService.running)startService(new Intent(this,ScreenRecordingService.class).setAction(ScreenRecordingService.STOP));else toast("当前没有正在进行的录屏");}
            case "files" -> FilePickerActivity.open(this);
            case "settings" -> {if(!MainActivity.hideIfVisible())try{AppMotion.open(this);}catch(RuntimeException e){toast("无法打开，请在主界面重试");}}
            case "text" -> {
                AssistService a=AssistService.instance;
                if(a==null){needAssist();return;}
                handler.postDelayed(()->{if(!running)return;AssistService current=AssistService.instance;if(current==null){needAssist();return;}String text=current.readScreen();showText(text);},160);
            }
            case "screenshot" -> screenshot();
            default -> {
                AssistService a=AssistService.instance;if(a==null){needAssist();return;}
                int global=switch(action){case "back"->AccessibilityService.GLOBAL_ACTION_BACK;case "home"->AccessibilityService.GLOBAL_ACTION_HOME;case "recents"->AccessibilityService.GLOBAL_ACTION_RECENTS;case "notifications"->AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;case "quick_settings"->AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS;case "lock"->Build.VERSION.SDK_INT>=28?AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN:-1;default->-1;};
                if(global<0||!a.performGlobalAction(global))toast("系统暂不支持此操作");
            }
        }
    }
    private void needAssist(){toast("请先在空叶主界面开启无障碍服务");launch(new Intent(this,MainActivity.class));}
    private void screenshot(){captures.startWhole();}
    private void restoreAfterCapture(){captureInFlight=false;if(ball!=null){KeyguardManager km=getSystemService(KeyguardManager.class);applyPolicy();wakeBall();}}
    private LinearLayout showPanel(String title,String subtitle,boolean keyboard){
        ThemePolicy.apply(this);renderedDark=Ui.dark;setTheme(Ui.dark?R.style.AppThemeDark:R.style.AppTheme);
        closeToolPanels();wakeBall();
        panel=new FrameLayout(this){
            @Override public boolean dispatchKeyEvent(KeyEvent event){
                if(event.getKeyCode()==KeyEvent.KEYCODE_BACK){
                    if(event.getAction()==KeyEvent.ACTION_UP)closeToolPanels();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        panel.setBackgroundColor(Ui.dark?0x99000000:0x44304134);panel.setOnClickListener(v->closeToolPanels());panel.setFocusableInTouchMode(true);
        panel.setOnApplyWindowInsetsListener((view,insets)->{
            int keyboardBottom;
            if(Build.VERSION.SDK_INT>=30)keyboardBottom=Math.max(0,insets.getInsets(WindowInsets.Type.ime()).bottom-insets.getInsets(WindowInsets.Type.navigationBars()).bottom);
            else keyboardBottom=insets.getSystemWindowInsetBottom();
            view.setPadding(0,0,0,keyboardBottom);return insets;
        });
        LinearLayout outer=Ui.card(this);Ui.softShadow(outer);outer.setOnClickListener(v->{});Ui.pad(outer,20,20,20,20);
        int width=Math.min(screenWidth()-dp(28),dp(400));FrameLayout.LayoutParams olp=new FrameLayout.LayoutParams(width,-2,Gravity.CENTER);olp.topMargin=dp(30);olp.bottomMargin=dp(30);ScrollView viewport=new ScrollView(this);viewport.setVerticalScrollBarEnabled(false);viewport.addView(outer);panel.addView(viewport,olp);
        LinearLayout head=Ui.row(this);LinearLayout titles=Ui.column(this);panelHeading=Ui.text(this,title,18,Ui.INK,true);titles.addView(panelHeading);if(subtitle!=null){Ui.gap(titles,5);titles.addView(Ui.text(this,subtitle,11,Ui.MUTED,false));}head.addView(titles,new LinearLayout.LayoutParams(0,-2,1));head.addView(Ui.tool(this,"close","关闭窗口",this::closeToolPanels),new LinearLayout.LayoutParams(dp(40),dp(40)));outer.addView(head);Ui.gap(outer,14);
        LinearLayout body=Ui.column(this);outer.addView(body,new LinearLayout.LayoutParams(-1,-2));
        int flags=WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        // The quick menu only handles touch. Keep the underlying app's immersive mode active.
        if(!keyboard)flags|=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        WindowManager.LayoutParams params=new WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags,PixelFormat.TRANSLUCENT);params.setTitle("空叶工具面板");params.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN;params.gravity=Gravity.TOP|Gravity.LEFT;
        if(!keyboard&&Build.VERSION.SDK_INT>=30){
            params.setFitInsetsTypes(0);
            params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        try{windows.addView(panel,params);if(keyboard)panel.requestFocus();panel.requestApplyInsets();}catch(RuntimeException e){panel=null;panelHeading=null;toast("无法打开悬浮窗口");}
        return body;
    }
    private void closePanel(){
        closeTools();
        closeBrowser();
    }
    private void closeToolPanels(){
        closeTools();
        if(browser!=null&&!browser.isPinned())closeBrowser();
    }
    private void closeTools(){
        if(appLauncher!=null){AppLauncher old=appLauncher;appLauncher=null;old.close();}panelHeading=null;
        if(quickDock!=null)quickDock.close();
        menuGrid=null;
        menuManageBar=null;
        menuManageButton=null;
        menuManaging=false;
        if(panel!=null){InputMethodManager ime=getSystemService(InputMethodManager.class);ime.hideSoftInputFromWindow(panel.getWindowToken(),0);try{windows.removeView(panel);}catch(IllegalArgumentException ignored){}panel=null;}
        wakeBall();
    }
    private void closeBrowser(){if(browser!=null){FloatingBrowser old=browser;browser=null;old.close();}}
    private void showMenu(){
        LinearLayout body=showPanel("快捷菜单",null,false);
        if (panel == null) return;
        menuManaging=false;menuSelected=MenuTools.load(this);menuOrder=MenuTools.order(this);
        LinearLayout outer=(LinearLayout)body.getParent();outer.setBackground(Ui.bg(Ui.SURFACE,32,this));Ui.pad(outer,16,18,16,18);LinearLayout head=(LinearLayout)outer.getChildAt(0);head.removeAllViews();TextView title=Ui.text(this,"快捷菜单",19,Ui.INK,true);Ui.pad(title,4,0,0,0);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));menuManageButton=menuHeaderButton("menu_manage","管理快捷菜单工具",()->{if(menuGrid==null)return;menuManaging=!menuManaging;updateMenuManage();renderMenuGrid();});head.addView(menuManageButton,new LinearLayout.LayoutParams(dp(34),dp(34)));LinearLayout.LayoutParams end=new LinearLayout.LayoutParams(dp(34),dp(34));end.leftMargin=dp(6);head.addView(menuHeaderButton("close","关闭窗口",this::closeToolPanels),end);
        menuManageBar=Ui.row(this);menuManageBar.setContentDescription("快捷菜单原位编辑");Ui.pad(menuManageBar,10,8,10,8);menuManageBar.setBackground(Ui.bg(Ui.dark?Ui.PALE:0xFFEEF3EA,14,this));menuManageBar.addView(Ui.text(this,"点按显隐 · 长按拖动调序",11.5f,Ui.MUTED,false),new LinearLayout.LayoutParams(0,-2,1));for(boolean all:new boolean[]{false,true}){TextView pick=Ui.centeredText(this,all?"全选":"全不选",11,Ui.INK,true);pick.setContentDescription(all?"快捷菜单全选":"快捷菜单全不选");pick.setBackground(Ui.ripple(this,Ui.SURFACE,20));pick.setOnClickListener(v->{menuSelected.clear();if(all)menuSelected.addAll(menuOrder);saveMenuSelection();renderMenuGrid();});LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(dp(all?42:52),dp(26));at.leftMargin=dp(6);menuManageBar.addView(pick,at);}body.addView(menuManageBar);menuGrid=Ui.column(this);menuGrid.setClipChildren(false);menuGrid.setClipToPadding(false);menuGrid.setContentDescription("快捷菜单四列网格");Ui.pad(menuGrid,2,2,2,0);body.addView(menuGrid);updateMenuManage();renderMenuGrid();
    }
    private FrameLayout menuHeaderButton(String icon,String label,Runnable run){FrameLayout v=Ui.tool(this,icon,label,run);v.setMinimumWidth(0);v.setMinimumHeight(0);v.setBackground(Ui.ripple(this,Ui.dark?Ui.PALE:0xFFEEF3EA,12));return v;}
    private void updateMenuManage(){menuManageBar.setVisibility(menuManaging?View.VISIBLE:View.GONE);menuManageButton.setSelected(menuManaging);menuManageButton.removeAllViews();menuManageButton.addView(Ui.icon(this,"menu_manage",menuManaging?Color.WHITE:Ui.GREEN,19),new FrameLayout.LayoutParams(dp(19),dp(19),Gravity.CENTER));menuManageButton.setBackground(Ui.ripple(this,menuManaging?0xFF21372A:Ui.dark?Ui.PALE:0xFFEEF3EA,12));}
    private void saveMenuSelection(){ArrayList<String> visible=new ArrayList<>();for(String id:menuOrder)if(menuSelected.contains(id))visible.add(id);MenuTools.save(this,visible);MenuTools.saveOrder(this,menuOrder);}
    private void renderMenuGrid(){
        if(menuGrid==null)return;boolean[] reordered={false};menuGrid.removeAllViews();ArrayList<String> ids=new ArrayList<>();for(String id:menuOrder)if(menuManaging||menuSelected.contains(id))ids.add(id);if(ids.isEmpty()){TextView empty=Ui.centeredText(this,"还没有显示的工具，点击右上角管理添加",13,Ui.MUTED,false);Ui.pad(empty,12,32,12,32);menuGrid.addView(empty);return;}
        for(int r=0;r<(ids.size()+3)/4;r++){LinearLayout row=Ui.row(this);row.setClipChildren(false);row.setClipToPadding(false);for(int c=0;c<4;c++){int index=r*4+c;if(index>=ids.size()){row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));continue;}String id=ids.get(index);boolean on=menuSelected.contains(id);LinearLayout item=Ui.column(this);item.setClipChildren(false);item.setClipToPadding(false);item.setGravity(Gravity.CENTER);Ui.pad(item,2,6,2,6);FrameLayout iconGroup=new FrameLayout(this);iconGroup.setClipChildren(false);iconGroup.setClipToPadding(false);FrameLayout box=new FrameLayout(this);box.setBackground(Ui.ripple(this,Ui.dark?Ui.PALE:0xFFE5EDE0,18));box.addView(Ui.icon(this,id.equals("settings")?"open_leaf":id,Ui.dark?Ui.GREEN:0xFF21372A,24),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));iconGroup.addView(box,new FrameLayout.LayoutParams(dp(52),dp(52),Gravity.CENTER));if(menuManaging){FrameLayout badge=new FrameLayout(this);badge.setTag("menu_badge:"+id);badge.setBackground(Ui.bg(on?0xFF28664B:0xFF92A396,9,this));badge.addView(Ui.icon(this,"check",Color.WHITE,12),new FrameLayout.LayoutParams(dp(12),dp(12),Gravity.CENTER));FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(18),dp(18),Gravity.TOP|Gravity.RIGHT);bp.topMargin=0;bp.rightMargin=0;iconGroup.addView(badge,bp);}item.addView(iconGroup,new LinearLayout.LayoutParams(dp(menuManaging?60:52),dp(menuManaging?60:52)));Ui.gap(item,menuManaging?2:6);TextView name=Ui.centeredText(this,HomeTools.label(id),11.5f,Ui.INK,true);name.setSingleLine();item.addView(name);item.setAlpha(menuManaging&&!on?.32f:1);item.setSelected(on);item.setContentDescription(HomeTools.label(id));item.setOnClickListener(v->{if(menuManaging){if(menuSelected.contains(id))menuSelected.remove(id);else menuSelected.add(id);saveMenuSelection();renderMenuGrid();}else perform(id);});item.setOnLongClickListener(v->{v.startDragAndDrop(ClipData.newPlainText("空叶快捷菜单排序",id),new View.DragShadowBuilder(v),id,0);v.animate().alpha(.28f).scaleX(.92f).scaleY(.92f).setDuration(150).start();return true;});item.setOnDragListener((v,e)->{if(!(e.getLocalState() instanceof String dragged))return false;if(e.getAction()==DragEvent.ACTION_DROP){int from=menuOrder.indexOf(dragged),to=menuOrder.indexOf(id);if(from>=0&&to>=0){CompositionLayout.move(menuOrder,from,to);saveMenuSelection();reordered[0]=true;}}else if(e.getAction()==DragEvent.ACTION_DRAG_ENDED){v.animate().alpha(menuManaging&&!on?.32f:1).scaleX(1).scaleY(1).setDuration(150).start();if(reordered[0]){reordered[0]=false;if(menuGrid!=null)menuGrid.post(this::renderMenuGrid);}}return true;});row.addView(item,new LinearLayout.LayoutParams(0,-2,1));if(menuManaging){android.animation.ObjectAnimator jiggle=android.animation.ObjectAnimator.ofFloat(item,"rotation",index%2==0?-1.1f:1.1f,index%2==0?1.1f:-1.1f);jiggle.setDuration(360);jiggle.setRepeatCount(android.animation.ValueAnimator.INFINITE);jiggle.setRepeatMode(android.animation.ValueAnimator.REVERSE);item.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){jiggle.start();}public void onViewDetachedFromWindow(View v){jiggle.cancel();}});if(item.isAttachedToWindow())jiggle.start();}}menuGrid.addView(row);}
    }
    private static String menuLabel(String id){return switch(id){case "recent_apps"->"最近软件";case "browser"->"浏览器";case "settings"->"空叶设置";default->Prefs.label(id);};}
    private EditText editor(String hint,int lines){EditText e=new EditText(this);e.setTextColor(Ui.INK);Ui.textSize(e,14);e.setHintTextColor(Ui.MUTED);e.setHint(hint);e.setGravity(Gravity.TOP);e.setMinLines(lines);e.setBackground(Ui.bg(Ui.BG,16,this));Ui.pad(e,14,13,14,13);e.setSelectAllOnFocus(false);return e;}
    private void showNotes(){
        LinearLayout body=showPanel("便签",null,true);LinearLayout outer=(LinearLayout)body.getParent();
        outer.setBackground(Ui.bg(Ui.SURFACE,26,this));outer.setElevation(dp(18));Ui.pad(outer,18,16,18,16);
        LinearLayout header=(LinearLayout)outer.getChildAt(0);header.removeAllViews();
        FrameLayout badge=new FrameLayout(this);badge.setBackground(Ui.bg(Ui.PALE,14,this));badge.addView(Ui.icon(this,"notes",Ui.GREEN,22),new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));header.addView(badge,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout titles=Ui.column(this);Ui.pad(titles,10,0,0,0);titles.addView(Ui.text(this,"随手记",18,Ui.INK,true));Ui.gap(titles,4);TextView saved=Ui.text(this,"已保存在本机",11,Ui.MUTED,false);titles.addView(saved);header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));header.addView(Ui.tool(this,"close","关闭便签",this::closeToolPanels),new LinearLayout.LayoutParams(dp(40),dp(40)));
        EditText e=editor("写点什么…",1);e.setContentDescription("便签内容");e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);e.setSingleLine(false);e.setLineSpacing(dp(4),1);Ui.textSize(e,15);
        android.graphics.drawable.GradientDrawable paper=Ui.bg(Ui.dark?0xFF18251E:0xFFF6F8F2,18,this);paper.setStroke(Math.max(1,dp(.7f)),Ui.LINE);e.setBackground(paper);Ui.pad(e,14,14,14,14);
        e.setText(Prefs.of(this).getString("note",""));e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100000)});
        body.addView(e,new LinearLayout.LayoutParams(-1,Math.min(dp(186),Math.round(screenHeight()*.25f))));Ui.gap(body,10);
        LinearLayout footer=Ui.row(this);TextView count=Ui.text(this,"",11,Ui.MUTED,false);footer.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        TextView clear=Ui.text(this,"清空",12,Ui.MUTED,true);Ui.pad(clear,12,10,12,10);clear.setContentDescription("清空便签");clear.setFocusable(true);clear.setBackground(Ui.ripple(this,0,12));footer.addView(clear,new LinearLayout.LayoutParams(-2,dp(44)));
        TextView copy=Ui.button(this,"复制",true,()->copy(e.getText().toString()));copy.setContentDescription("复制便签");LinearLayout.LayoutParams copyAt=new LinearLayout.LayoutParams(dp(96),dp(44));copyAt.leftMargin=dp(8);footer.addView(copy,copyAt);body.addView(footer);
        Runnable update=()->{boolean empty=e.length()==0;count.setText(e.length()+" 字");clear.setEnabled(!empty);clear.setAlpha(empty?.4f:1f);copy.setEnabled(!empty);copy.setAlpha(empty?.45f:1f);};
        clear.setOnClickListener(v->{e.setText("");toast("便签已清空");});
        e.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){Prefs.of(FloatService.this).edit().putString("note",s.toString()).apply();saved.setText("已保存在本机");update.run();}public void afterTextChanged(Editable s){}});update.run();
    }
    private void copy(String text){
        if(text.isEmpty()){toast("还没有内容");return;}
        try{
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("空叶",text));
        }catch(RuntimeException error){toast("复制失败，请重试");return;}
        toast("文字已复制");
        closeToolPanels();
    }
    private void showText(String text){
        LinearLayout body=showPanel("提取界面文字",text.isEmpty()?"当前界面没有可提取的文字":"读取可访问文字 · 不包含图片中的文字",true);
        EditText e=editor("尝试在含文字的页面重新提取。图片、密码框或受保护内容无法读取。",5);e.setText(text);body.addView(e,new LinearLayout.LayoutParams(-1,Math.min(dp(250),screenHeight()/3)));Ui.gap(body,14);
        body.addView(Ui.button(this,"复制文字",true,()->copy(e.getText().toString())));Ui.gap(body,8);body.addView(Ui.button(this,"追加到便签",false,()->{String value=e.getText().toString();if(value.isBlank()){toast("还没有内容");return;}String old=Prefs.of(this).getString("note","");String combined=old.isEmpty()?value:old+"\n\n"+value;if(combined.length()>100000){toast("便签已达字数上限，请先整理");return;}Prefs.of(this).edit().putString("note",combined).apply();showNotes();}));
    }
    private void showBrowser(){ThemePolicy.apply(this);closeToolPanels();if(browser!=null)return;browser=new FloatingBrowser(this,this::closeBrowser,this::launch);try{browser.show();}catch(RuntimeException e){closeBrowser();toast("无法打开浏览器");}}
    private void showApps(){showApps("all");}
    private void showApps(String mode){
        long opened=SystemClock.elapsedRealtime();LinearLayout body=showPanel("应用启动",null,true);
        appLauncher=new AppLauncher(this,body,mode,title->{if(panelHeading!=null)panelHeading.setText(title);},pkg->{closeToolPanels();launchApp(pkg);},()->{closeToolPanels();launch(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,Uri.parse("package:"+getPackageName())));},opened);
    }
    private void launchApp(String pkg){Intent intent=getPackageManager().getLaunchIntentForPackage(pkg);if(intent==null)toast("该应用已卸载或无法启动");else launch(intent);}
    void stopSubtitles(){if(subtitles!=null)subtitles.stop();stopComics();}
    @Override public void onDestroy() {
        stopping = true;
        closeRecordingSetup();
        AccessibilityRecovery.detach(this);
        interactive = false;
        stopGeneration++;
        if (current() == this) {
            active.clear();
            running = false;
            MainActivity.runningChanged();
        }
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(appModeListener);
        try { unregisterReceiver(screenReceiver); } catch (IllegalArgumentException ignored) {}
        try {
            if (passwordFill != null) passwordFill.destroy();
            stopSubtitles();
            captureInFlight = false;
            if (captures != null) captures.destroy();
            closePanel();
        } finally {
            removeBall();
            handler.removeCallbacksAndMessages(null);
            super.onDestroy();
        }
    }
}
