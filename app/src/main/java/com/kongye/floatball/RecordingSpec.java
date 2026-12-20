package com.kongye.floatball;
import android.content.*;
import android.graphics.Rect;
import android.view.Surface;
/** Serializable capture geometry and output choices; recording always samples the chosen screen rectangle. */
final class RecordingSpec {
    int screenW,screenH,density,rotation,shortSide=720;Rect crop;boolean gif,hide;String audio="silent",watermark="";
    int width,height,fps=10,bitrate=0;
    void size(){float scale=Math.min(1f,shortSide/(float)Math.min(crop.width(),crop.height()));scale=Math.min(scale,4096f/Math.max(crop.width(),crop.height()));width=Math.max(16,((int)(crop.width()*scale)/16)*16);height=Math.max(16,((int)(crop.height()*scale)/16)*16);}
    Intent write(Intent i){return i.putExtra("screen_w",screenW).putExtra("screen_h",screenH).putExtra("density",density).putExtra("rotation",rotation).putExtra("crop",crop).putExtra("short_side",shortSide).putExtra("gif",gif).putExtra("hide",hide).putExtra("audio",audio).putExtra("watermark",watermark).putExtra("fps",fps).putExtra("bitrate",bitrate);}
    CaptureBounds display() { return new CaptureBounds(screenW, screenH, rotation); }

    static RecordingSpec read(Intent i) {
        RecordingSpec s = new RecordingSpec();
        s.screenW = i.getIntExtra("screen_w", 0);
        s.screenH = i.getIntExtra("screen_h", 0);
        s.density = i.getIntExtra("density", 0);
        s.rotation = i.getIntExtra("rotation", -1);
        if (s.rotation < Surface.ROTATION_0 || s.rotation > Surface.ROTATION_270)
            throw new IllegalArgumentException("录制方向已失效，请重新选择");
        s.crop = CaptureBounds.clip(i.getParcelableExtra("crop"), s.screenW, s.screenH, 16);
        if (s.crop == null || s.density <= 0) throw new IllegalArgumentException("录制区域已失效，请重新选择");
        s.shortSide = i.getIntExtra("short_side", 720);
        s.gif = i.getBooleanExtra("gif", false);
        s.hide = i.getBooleanExtra("hide", false);
        s.audio = s.gif ? "silent" : i.getStringExtra("audio");
        if (s.audio == null) s.audio = "silent";
        s.watermark = i.getStringExtra("watermark");
        if (s.watermark == null) s.watermark = "";
        s.fps = Math.max(1, Math.min(30, i.getIntExtra("fps", 10)));
        s.bitrate = Math.max(0, Math.min(32000000, i.getIntExtra("bitrate", 0)));
        s.size();
        return s;
    }
}
