package com.kongye.floatball;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/** Only generated colors and scheduler state. Never exports data from the input window. */
final class RecordingKeyboardChecks {
    private int passed;

    private void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
        passed++;
    }

    static JSONObject state(RecordingKeyboard keyboard) throws Exception {
        JSONObject out = new JSONObject().put("present", keyboard != null);
        if (keyboard == null) return out;
        synchronized (keyboard) {
            Handler main = (Handler) V126Checks.get(keyboard, "main");
            Runnable poll = (Runnable) V126Checks.get(keyboard, "poll");
            out.put("queued", Build.VERSION.SDK_INT >= 29 && main.hasCallbacks(poll));
            out.put("hasFrame", V126Checks.get(keyboard, "latest") != null);
            for (String key : new String[]{"paused", "closed", "pending", "polls", "requests", "published"}) {
                out.put(key, V126Checks.get(keyboard, key));
            }
        }
        return out;
    }

    static int run() throws Exception {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Check on main thread");
        RecordingKeyboardChecks checks = new RecordingKeyboardChecks();
        checks.checkFrames();
        return checks.passed;
    }

    private void checkFrames() throws Exception {
        RecordingSpec spec = new RecordingSpec();
        spec.crop = new Rect(0, 50, 80, 210);
        spec.width = 40;
        spec.height = 80;
        Rect bounds = new Rect(20, 100, 100, 180);
        Bitmap input = Bitmap.createBitmap(80, 140, Bitmap.Config.ARGB_8888);
        try (RecordingKeyboard keyboard = new RecordingKeyboard(spec, true)) {
            input.eraseColor(Color.MAGENTA);
            Paint paint = new Paint();
            Canvas canvas = new Canvas(input);
            paint.setColor(Color.GREEN);
            canvas.drawRect(0, 60, 60, 100, paint);
            paint.setColor(Color.BLUE);
            canvas.drawRect(0, 100, 60, 140, paint);

            check(!state(keyboard).getBoolean("queued"), "paused launch queued polling");
            check(keyboard.compose(input, bounds, 0) == null, "paused input");
            keyboard.setPaused(false);
            check(state(keyboard).getBoolean("queued") == (Build.VERSION.SDK_INT >= 34), "resume poll");
            long ticket = (long) V126Checks.get(keyboard, "generation");
            check(keyboard.compose(input, new Rect(80, 100, 160, 180), ticket) == null, "edge contact");
            check(keyboard.compose(input, new Rect(0, 250, 80, 300), ticket) == null, "outside crop");
            RecordingKeyboard.Frame frame = keyboard.compose(input, bounds, ticket);
            check(frame != null && frame.generation() == ticket, "empty overlap");
            Bitmap image = frame.bitmap();
            check(frame.x() == 10 && frame.y() == 15, "OpenGL origin");
            check(image.getWidth() == 30 && image.getHeight() == 40, "overlap-only allocation");
            check(image.getPixel(0, 0) == Color.GREEN && image.getPixel(29, 39) == Color.BLUE,
                    "transparent padding or out-of-crop pixels leaked");
            check(!input.isRecycled() && bounds.equals(new Rect(20, 100, 100, 180)), "input mutation");

            RecordingKeyboard.Frame late = keyboard.compose(input, bounds, ticket);
            V126Checks.set(keyboard, "latest", frame);
            V126Checks.set(keyboard, "pending", true);
            keyboard.setPaused(true);
            JSONObject hold = state(keyboard);
            check(!hold.getBoolean("pending") && !hold.getBoolean("queued"), "pause did not disarm polling");
            check(image.isRecycled() && keyboard.take() == null, "stale buffer retained");
            keyboard.setPaused(false);
            check(!keyboard.visible(ticket), "stale texture survived resume");
            check(keyboard.compose(input, bounds, ticket) == null, "old callback still valid");
            var publish = RecordingKeyboard.class.getDeclaredMethod("publish", long.class, RecordingKeyboard.Frame.class);
            publish.setAccessible(true);
            publish.invoke(keyboard, ticket, late);
            check(late.bitmap().isRecycled() && keyboard.take() == null, "late callback leaked a frame");
            keyboard.close();
            keyboard.setPaused(false);
            check(state(keyboard).getBoolean("closed") && !state(keyboard).getBoolean("queued"), "closed poll");
            check(state(keyboard).getInt("requests") == 0, "fixture accessed a real window");
        } finally {
            input.recycle();
        }
    }
}
