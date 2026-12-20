package com.kongye.floatball;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;

/** Distinguishes system authorization from the asynchronous service connection. */
final class AccessibilityAccess {
    enum State {
        OFF, SYSTEM_OFF, WAITING, DISCONNECTED, CONNECTED;

        // If the only enabled component crashed, Android can clear its global flag
        // while still listing the component. Explicit removal always maps to OFF.
        boolean needsAttention() { return this == SYSTEM_OFF || this == DISCONNECTED; }
    }
    private static final AccessibilityConnectionWait connectionWait = new AccessibilityConnectionWait();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private record ReturnTarget(int taskId,Intent intent,long started){}
    private static ReturnTarget pendingReturn;
    private static java.lang.ref.WeakReference<Dialog> visibleHelp = new java.lang.ref.WeakReference<>(null);
    private static State helpState;

    static void refreshHelp(Activity activity) {
        Dialog dialog = visibleHelp.get();
        if (dialog == null || !dialog.isShowing() || dialog.getOwnerActivity() != activity
                || activity.isFinishing() || activity.isDestroyed() || helpState == state(activity)) return;
        dialog.dismiss();
        openSettings(activity);
    }

    static void launchSettings(Activity activity,Intent intent){
        boolean awaiting=state(activity)!=State.CONNECTED;
        if(awaiting)pendingReturn=new ReturnTarget(activity.getTaskId(),new Intent(activity.getIntent()).setComponent(activity.getComponentName()),SystemClock.elapsedRealtime());
        try{activity.startActivity(intent);}
        catch(ActivityNotFoundException|SecurityException unavailable){if(awaiting)pendingReturn=null;Feedback.show(activity,"请在系统设置中检查空叶悬浮球的无障碍权限");}
    }

    static void returnedTo(Activity activity){if(pendingReturn!=null&&pendingReturn.taskId==activity.getTaskId())pendingReturn=null;}

    static void connected(AssistService service){
        connectionWait.disconnected(true, SystemClock.elapsedRealtime());
        AccessibilityRecovery.changed();
        ReturnTarget target=pendingReturn;
        if(target==null)return;
        main.postDelayed(()->returnToOrigin(service,target,0),300);
    }

    private static void returnToOrigin(AssistService service,ReturnTarget target,int attempt){
        if(pendingReturn!=target||AssistService.instance!=service)return;
        if(SystemClock.elapsedRealtime()-target.started>300000){pendingReturn=null;return;}
        android.view.accessibility.AccessibilityNodeInfo root=service.getRootInActiveWindow();
        String pkg="";
        if(root!=null){try{CharSequence name=root.getPackageName();pkg=name==null?"":name.toString();}finally{root.recycle();}}
        if(pkg.equals("android")){
            for(ActivityManager.AppTask task:service.getSystemService(ActivityManager.class).getAppTasks()){
                ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                if((android.os.Build.VERSION.SDK_INT>=29?info.taskId:info.id)==target.taskId&&info.topActivity!=null){pkg=info.topActivity.getPackageName();break;}
            }
            if(!settingsPackage(pkg)&&settingsPackage(AssistService.foregroundPackage))pkg=AssistService.foregroundPackage;
        }
        if(pkg.isEmpty()||pkg.equals("android")||pkg.equals("com.android.systemui")){
            if(attempt<20)main.postDelayed(()->returnToOrigin(service,target,attempt+1),250);
            else pendingReturn=null;
            return;
        }
        pendingReturn=null;
        // A new service connection outside the requested settings flow must not interrupt another app.
        if(!settingsPackage(pkg))return;
        Intent destination=new Intent(target.intent).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try{
            for(ActivityManager.AppTask task:service.getSystemService(ActivityManager.class).getAppTasks()){
                ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                if((android.os.Build.VERSION.SDK_INT>=29?info.taskId:info.id)!=target.taskId)continue;
                task.startActivity(service,destination,null);task.moveToFront();return;
            }
        }catch(IllegalArgumentException|IllegalStateException|SecurityException unavailable){android.util.Log.w("KongyeAccess","Original settings task could not be resumed",unavailable);}
        try{service.startActivity(destination.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(ActivityNotFoundException|SecurityException unavailable){Feedback.success(service,"无障碍已连接，请返回原页面");}
    }

    private static boolean settingsPackage(String pkg){return pkg!=null&&(pkg.contains("settings")||pkg.contains("safecenter")||pkg.contains("securitycenter"));}

    static State state(Context context) {
        String enabled = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (!contains(enabled, new ComponentName(context, AssistService.class))) {
            connectionWait.reset(); return State.OFF;
        }
        if (Settings.Secure.getInt(context.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 0) {
            connectionWait.reset(); return State.SYSTEM_OFF;
        }
        boolean connected = AssistService.instance != null;
        boolean disconnected = connectionWait.disconnected(connected, SystemClock.elapsedRealtime());
        return connected ? State.CONNECTED : disconnected ? State.DISCONNECTED : State.WAITING;
    }

    static long bindDelay() {
        return connectionWait.remaining(SystemClock.elapsedRealtime());
    }

    /** The details action is optional on vendor ROMs; always retain the public settings fallback. */
    static void openServiceSettings(Activity activity) {
        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                .putExtra("android.intent.extra.COMPONENT_NAME", new ComponentName(activity, AssistService.class));
        try { launchSettingsOrThrow(activity, details); }
        catch (ActivityNotFoundException | SecurityException unavailable) {
            String ownService = new ComponentName(activity, AssistService.class).flattenToString();
            android.os.Bundle highlight = new android.os.Bundle();
            highlight.putString(":settings:fragment_args_key", ownService);
            launchSettings(activity, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .putExtra(":settings:fragment_args_key", ownService)
                    .putExtra(":settings:show_fragment_args", highlight));
        }
    }

    private static void launchSettingsOrThrow(Activity activity, Intent intent) {
        boolean awaiting = state(activity) != State.CONNECTED;
        if (awaiting) pendingReturn = new ReturnTarget(activity.getTaskId(),
                new Intent(activity.getIntent()).setComponent(activity.getComponentName()), SystemClock.elapsedRealtime());
        activity.startActivity(intent);
    }

    static boolean contains(String enabled, ComponentName ownService) {
        if (enabled == null || enabled.isEmpty()) return false;
        for (String entry : enabled.split(":")) {
            if (ownService.equals(ComponentName.unflattenFromString(entry))) return true;
        }
        return false;
    }

    static void openSettings(Activity activity) {
        State state = state(activity);
        boolean xiaomi = isBrand("Xiaomi") || isBrand("Redmi") || isBrand("POCO");
        ThemePolicy.apply(activity);
        Dialog dialog = new Dialog(activity); dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOwnerActivity(activity);
        visibleHelp = new java.lang.ref.WeakReference<>(dialog);
        helpState = state;
        ScrollView scroll = new ScrollView(activity); scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = Ui.column(activity); Ui.pad(body, 22, 22, 22, 18); scroll.addView(body);
        LinearLayout header = Ui.row(activity);
        FrameLayout badge = new FrameLayout(activity); badge.setBackground(Ui.bg(Ui.PALE, 14, activity));
        badge.addView(Ui.icon(activity, "assist", Ui.GREEN, 23), new FrameLayout.LayoutParams(Ui.dp(activity,23), Ui.dp(activity,23), Gravity.CENTER));
        header.addView(badge, new LinearLayout.LayoutParams(Ui.dp(activity,44), Ui.dp(activity,44)));
        String title = switch (state) {
            case OFF -> "开启无障碍";
            case SYSTEM_OFF -> "系统无障碍暂不可用";
            case WAITING -> "无障碍尚未连接";
            case DISCONNECTED -> "无障碍连接已中断";
            case CONNECTED -> "无障碍已连接";
        };
        TextView heading = Ui.text(activity, title, 18, Ui.INK, true);
        Ui.pad(heading, 12, 0, 8, 0);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(Ui.tool(activity, "close", "关闭授权说明", dialog::dismiss), new LinearLayout.LayoutParams(Ui.dp(activity,36), Ui.dp(activity,36)));
        body.addView(header);
        Ui.gap(body, 12);
        String message = switch (state) {
            case OFF -> "请开启「#空叶悬浮球」。";
            case SYSTEM_OFF -> "系统仍列出「#空叶悬浮球」，但无障碍当前不可用。请前往无障碍设置检查该项。若显示「无法运行」，请关闭后重新开启。";
            case WAITING -> "正在等待系统连接。若仍未连接，可到无障碍设置检查「#空叶悬浮球」。";
            case DISCONNECTED -> isBrand("OnePlus") || isBrand("OPPO") || isBrand("realme")
                    ? "进入无障碍设置，点「已下载的应用」→「#空叶悬浮球」。若显示「无法运行」，请将这一项关闭再开启。"
                    : "系统仍保留授权。若连接未自动恢复，请在系统设置中关闭「#空叶悬浮球」，再重新开启。无需改动其他服务。";
            case CONNECTED -> xiaomi ? "后台容易断开时，可将省电策略设为「无限制」。"
                    : "后台容易断开时，可在应用信息中调整电池设置。";
        };
        body.addView(Ui.text(activity, message, 13, Ui.MUTED, false));
        Ui.gap(body, 20);
        body.addView(Ui.button(activity, state.needsAttention() ? "恢复连接" : "前往无障碍设置", true, () -> {
            dialog.dismiss();
            openServiceSettings(activity);
        }), new LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT));
        Ui.gap(body,6);
        addLink(body, xiaomi ? "省电设置  ›" : "后台运行设置  ›", () -> {
            if (openBatterySettings(activity, xiaomi)) dialog.dismiss();
        });
        if (state == State.OFF || state == State.SYSTEM_OFF) {
            addLink(body, "开关置灰？", () -> new AlertDialog.Builder(activity)
                    .setTitle("开关置灰？")
                    .setMessage("在应用信息右上角菜单中，选择「允许受限制的设置」。")
                    .setNegativeButton("返回", null)
                    .setPositiveButton("应用信息", (prompt, button) -> {
                        dialog.dismiss();
                        launchSettings(activity, appInfoIntent(activity));
                    }).show());
        }
        dialog.setContentView(scroll); dialog.setCanceledOnTouchOutside(true);
        Window window=dialog.getWindow(); if(window!=null){window.setBackgroundDrawable(Ui.bg(Ui.SURFACE,26,activity));window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.28f);}
        dialog.show(); if(window!=null){android.util.DisplayMetrics metrics=activity.getResources().getDisplayMetrics();window.setLayout(Math.min(Ui.dp(activity,420),metrics.widthPixels-Ui.dp(activity,40)),-2);}
    }

    private static void addLink(LinearLayout body, String title, Runnable action) {
        Context context = body.getContext();
        TextView link = Ui.centeredText(context, title, 13, Ui.GREEN, true);
        link.setBackground(Ui.ripple(context, 0, 14));
        link.setFocusable(true);
        link.setOnClickListener(view -> action.run());
        body.addView(link, new LinearLayout.LayoutParams(-1, Ui.dp(context, 44)));
    }

    private static boolean isBrand(String brand) {
        return brand.equalsIgnoreCase(Build.BRAND) || brand.equalsIgnoreCase(Build.MANUFACTURER);
    }

    private static Intent appInfoIntent(Activity activity) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.getPackageName(), null));
    }

    private static boolean openBatterySettings(Activity activity, boolean xiaomi) {
        if (xiaomi) {
            Intent battery = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appInfoIntent(activity).getData())
                    .setPackage("com.miui.securitycenter");
            try {
                activity.startActivity(battery);
                return true;
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                // On versions without the direct entry, App info still offers Battery settings.
            }
        }
        try {
            activity.startActivity(appInfoIntent(activity));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Feedback.show(activity, "请在系统设置中打开空叶悬浮球的应用信息");
            return false;
        }
        Feedback.show(activity, isBrand("OnePlus") ? "耗电管理 → 完全允许后台行为"
                : xiaomi ? "省电策略 → 无限制" : "在电池设置中允许后台运行");
        return true;
    }
}
