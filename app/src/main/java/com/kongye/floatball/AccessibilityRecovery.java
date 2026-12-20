package com.kongye.floatball;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

/** Observe the two authorization switches only while the ball or home page needs status. */
final class AccessibilityRecovery {
    private AccessibilityRecovery() {}
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Runnable evaluate = AccessibilityRecovery::evaluate;
    private static final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) { changed(); }
    };
    private static android.app.Application app;
    private static boolean ball, page, interactive, registered;
    private static AccessibilityAccess.State last;

    static void attach(Context owner) {
        if (owner instanceof FloatService) ball = true;
        else page = true;
        if (app == null) {
            app = (android.app.Application) owner.getApplicationContext();
            ContentResolver resolver = app.getContentResolver();
            try {
                resolver.registerContentObserver(Settings.Secure.getUriFor(
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, observer);
                registered = true;
                resolver.registerContentObserver(Settings.Secure.getUriFor(
                        Settings.Secure.ACCESSIBILITY_ENABLED), false, observer);
            } catch (RuntimeException blocked) {
                Log.w("KongyeAccess", "Settings observation unavailable", blocked);
            }
        }
        interactive = app.getSystemService(PowerManager.class).isInteractive();
        evaluate();
    }

    static void detach(Context owner) {
        if (owner instanceof FloatService) ball = false;
        else page = false;
        if (ball || page || app == null) return;
        main.removeCallbacks(evaluate);
        if (registered) {
            try { app.getContentResolver().unregisterContentObserver(observer); }
            catch (RuntimeException unavailable) { Log.w("KongyeAccess", "Cannot unregister observer", unavailable); }
        }
        registered = false;
        app = null;
        last = null;
    }

    static void screenChanged(boolean on) {
        interactive = on;
        if (on) changed();
        else main.removeCallbacks(evaluate);
    }

    static void changed() {
        if (app == null) return;
        main.removeCallbacks(evaluate);
        main.post(evaluate);
    }

    private static void evaluate() {
        main.removeCallbacks(evaluate);
        if (app == null) return;
        AccessibilityAccess.State current = AccessibilityAccess.state(app);
        // One deadline. Screen-off cancels it, and a deliberate off switch clears the action.
        if (current == AccessibilityAccess.State.WAITING && interactive) {
            main.postDelayed(evaluate, Math.max(1, AccessibilityAccess.bindDelay()));
        }
        if (last == current) return;
        last = current;
        if (page) MainActivity.accessibilityChanged();
    }

}
