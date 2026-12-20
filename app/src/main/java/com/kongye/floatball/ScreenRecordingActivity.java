package com.kongye.floatball;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.projection.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
/** Small transparent permission host; the live selector is drawn using separately touchable overlay windows. */
public class ScreenRecordingActivity extends Activity {
    private RecordingSetup setup;private boolean requested;
    private CaptureDisplayWatch displayWatch;
    @Override public void onCreate(Bundle saved){super.onCreate(saved);ThemePolicy.apply(this);getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);setContentView(new FrameLayout(this));getWindow().setLayout(1,1);getWindow().setGravity(Gravity.TOP|Gravity.LEFT);if(!Settings.canDrawOverlays(this)){Feedback.show(this,"请先允许悬浮窗权限");finish();return;}if(ScreenRecordingService.running){startService(new Intent(this,ScreenRecordingService.class).setAction(ScreenRecordingService.SHOW));finish();return;}
        requested = saved != null && saved.getBoolean("requested");
        openSetup(saved == null ? getIntent() : new Intent().putExtras(saved), saved != null);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (requested) return;
        setIntent(intent);
        if (ScreenRecordingService.running) {
            startService(new Intent(this, ScreenRecordingService.class).setAction(ScreenRecordingService.SHOW));
            finish();
            return;
        }
        if (setup != null) setup.remove();
        openSetup(intent, false);
    }

    private void openSetup(Intent intent, boolean restored) {
        setup = new RecordingSetup(this, intent.getBooleanExtra("gif", false), this::begin, this::finish);
        if (restored || intent.getBooleanExtra("resume_setup", false)) {
            try {
                RecordingSpec old = RecordingSpec.read(intent);
                // Only remap a selection when the user can review it before tapping Start.
                if (requested && !old.display().equals(setup.spec.display())) {
                    invalidSelection();
                    return;
                }
                setup.restore(old);
            } catch (IllegalArgumentException invalid) {
                invalidSelection();
                return;
            }
        }
        if (requested && !watchSelection()) return;
        setup.show();
        if (requested) setup.visible(false);
    }

    private void invalidSelection() {
        stopWatchingDisplay();
        Feedback.show(this, "录制区域已失效，请重新选择");
        finish();
    }

    private boolean watchSelection() {
        RecordingSpec spec = setup.spec;
        if (CaptureBounds.clip(spec.crop, spec.screenW, spec.screenH, 16) != null) {
            displayWatch = CaptureDisplayWatch.start(this, spec.display(), this::invalidSelection);
            if (displayWatch != null) return true;
        }
        invalidSelection();
        return false;
    }

    private void stopWatchingDisplay() {
        requested = false;
        if (displayWatch != null) {
            displayWatch.close();
            displayWatch = null;
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (setup != null) state.putAll(setup.spec.write(new Intent()).getExtras());
        state.putBoolean("requested", requested);
    }
    private void begin() {
        if (requested || setup == null || isFinishing() || !watchSelection()) return;
        requested = true;
        setup.visible(false);
        if (!setup.spec.gif && !"silent".equals(setup.spec.audio)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 81);
            return;
        }
        requestProjection();
    }

    private void requestProjection() {
        if (displayWatch == null || !displayWatch.valid()) {
            invalidSelection();
            return;
        }
        try {
            MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
            startActivityForResult(Build.VERSION.SDK_INT >= 34
                    ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                    : manager.createScreenCaptureIntent(), 82);
        } catch (RuntimeException e) {
            stopWatchingDisplay();
            setup.visible(true);
            Feedback.show(this, "无法请求录制授权");
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] p, int[] results) {
        super.onRequestPermissionsResult(request, p, results);
        if (request != 81 || isFinishing() || !requested) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) requestProjection();
        else {
            stopWatchingDisplay();
            setup.visible(true);
            Feedback.show(this, "声音权限未允许，可改为无声");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 82 || isFinishing() || !requested) return;
        if (displayWatch == null || !displayWatch.valid()) {
            invalidSelection();
            return;
        }
        stopWatchingDisplay();
        if (result != RESULT_OK || data == null) {
            setup.visible(true);
            return;
        }
        try {
            setup.spec.size();
            startForegroundService(setup.spec.write(new Intent(this, ScreenRecordingService.class))
                    .putExtra("result_code", result).putExtra("projection", data));
            finish();
        } catch (RuntimeException e) {
            setup.visible(true);
            Feedback.show(this, "录制未启动，请重试");
        }
    }

    @Override public void onDestroy() {
        stopWatchingDisplay();
        if (setup != null) setup.remove();
        super.onDestroy();
    }
}
