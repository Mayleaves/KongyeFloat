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
/** A short-lived permission host, opened only after the user taps Start. */
public class ScreenRecordingActivity extends Activity {
    private RecordingSpec spec;
    private CaptureDisplayWatch displayWatch;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ThemePolicy.apply(this);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        setContentView(new FrameLayout(this));
        getWindow().setLayout(1, 1);
        getWindow().setGravity(Gravity.TOP | Gravity.LEFT);
        if (!Settings.canDrawOverlays(this)) {
            Feedback.show(this, "请先允许悬浮窗权限");
            finish();
            return;
        }
        if (ScreenRecordingService.running) {
            startService(new Intent(this, ScreenRecordingService.class).setAction(ScreenRecordingService.SHOW));
            finish();
            return;
        }
        try {
            spec = RecordingSpec.read(getIntent());
        } catch (IllegalArgumentException invalid) {
            invalidSelection();
            return;
        }
        displayWatch = CaptureDisplayWatch.start(this, spec.display(), this::invalidSelection);
        if (displayWatch == null) {
            invalidSelection();
            return;
        }
        // Android delivers an outstanding result to the recreated instance.
        if (saved != null) return;
        if (!spec.gif && !"silent".equals(spec.audio)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 81);
            return;
        }
        requestProjection();
    }

    private void invalidSelection() {
        stopWatchingDisplay();
        Feedback.show(this, "录制区域已失效，请重新选择");
        finish();
    }

    private void stopWatchingDisplay() {
        if (displayWatch != null) {
            displayWatch.close();
            displayWatch = null;
        }
    }

    private void returnToSetup() {
        stopWatchingDisplay();
        finish();
        FloatService.resumeRecordingSetup(this, spec);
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
            returnToSetup();
            Feedback.show(this, "无法请求录制授权");
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] p, int[] results) {
        super.onRequestPermissionsResult(request, p, results);
        if (request != 81 || isFinishing() || displayWatch == null) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) requestProjection();
        else {
            returnToSetup();
            Feedback.show(this, "声音权限未允许，可改为无声");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 82 || isFinishing()) return;
        if (displayWatch == null || !displayWatch.valid()) {
            invalidSelection();
            return;
        }
        if (result != RESULT_OK || data == null) {
            returnToSetup();
            return;
        }
        try {
            stopWatchingDisplay();
            startForegroundService(spec.write(new Intent(this, ScreenRecordingService.class))
                    .putExtra("result_code", result).putExtra("projection", data));
            finish();
        } catch (RuntimeException e) {
            returnToSetup();
            Feedback.show(this, "录制未启动，请重试");
        }
    }

    @Override public void onDestroy() {
        stopWatchingDisplay();
        super.onDestroy();
    }
}
