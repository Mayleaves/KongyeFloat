package com.kongye.floatball;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.os.SystemClock;
import android.view.Surface;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Worker-thread only. The GL input is entirely synthetic, with no projection or keyboard source. */
final class RecordingCropChecks {
    private static final int[] COLORS = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW};

    static int run(Context context) throws Exception {
        RecordingSpec request = new RecordingSpec();
        request.screenW = 640;
        request.screenH = 480;
        request.density = 320;
        request.crop = new Rect(320, 80, 700, 320);
        RecordingSpec spec = RecordingSpec.read(request.write(new Intent()));
        if (!new Rect(320, 80, 640, 320).equals(spec.crop)) throw new IOException("Unexpected crop " + spec.crop);

        File file = File.createTempFile("recording-crop-", ".mp4", context.getCacheDir());
        try {
            encode(file, spec);
            verify(file);
            return 7; // Intersection, decoded dimensions, four quadrants and absence of exterior magenta.
        } finally {
            if (!file.delete() && file.exists()) throw new IOException("Cannot remove recording crop fixture");
        }
    }

    private static void paint(Surface input) {
        Canvas canvas = input.lockCanvas(null);
        try {
            canvas.drawColor(Color.MAGENTA);
            Paint paint = new Paint();
            for (int i = 0; i < COLORS.length; i++) {
                int x = 320 + (i % 2) * 160;
                int y = 80 + (i / 2) * 120;
                paint.setColor(COLORS[i]);
                canvas.drawRect(x, y, x + 160, y + 120, paint);
            }
        } finally {
            input.unlockCanvasAndPost(canvas);
        }
    }

    private static void encode(File file, RecordingSpec spec) throws Exception {
        String mime = MediaFormat.MIMETYPE_VIDEO_AVC;
        MediaFormat format = MediaFormat.createVideoFormat(mime, spec.width, spec.height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        format.setInteger(MediaFormat.KEY_BIT_RATE, 1_200_000);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec codec = MediaCodec.createEncoderByType(mime);
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            Surface encoder = codec.createInputSurface();
            try {
                codec.start();
                try (RecordingGl gl = new RecordingGl(encoder, spec)) {
                    paint(gl.inputSurface());
                    long deadline = SystemClock.elapsedRealtime() + 3000;
                    while (!gl.frame(0L, true)) {
                        if (SystemClock.elapsedRealtime() >= deadline) throw new IOException("GL input timeout");
                        Thread.sleep(5);
                    }
                    gl.frame(33_333L, true);
                    gl.frame(66_666L, true);
                    codec.signalEndOfInputStream();
                    writeVideo(file, codec);
                }
            } finally {
                encoder.release();
            }
        } finally {
            codec.release();
        }
    }

    private static void writeVideo(File file, MediaCodec codec) throws IOException {
        MediaMuxer muxer = new MediaMuxer(file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            int track = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long deadline = SystemClock.elapsedRealtime() + 5000;
            while (true) {
                if (SystemClock.elapsedRealtime() >= deadline) throw new IOException("Encoder output timeout");
                int index = codec.dequeueOutputBuffer(info, 20_000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.getOutputFormat());
                    muxer.start();
                } else if (index >= 0) {
                    try {
                        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            ByteBuffer data = codec.getOutputBuffer(index);
                            if (track < 0 || data == null) throw new IOException("Missing AVC track or packet");
                            muxer.writeSampleData(track, data, info);
                        }
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                    } finally {
                        codec.releaseOutputBuffer(index, false);
                    }
                }
            }
            if (track < 0) throw new IOException("No video track");
            muxer.stop();
        } finally {
            muxer.release();
        }
    }

    private static void verify(File file) throws IOException {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        Bitmap frame = null;
        try {
            reader.setDataSource(file.getPath());
            frame = reader.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null || frame.getWidth() != 320 || frame.getHeight() != 240)
                throw new IOException("Expected a decoded 320x240 video frame");
            int[] pixels = new int[320 * 240];
            frame.getPixels(pixels, 0, 320, 0, 0, 320, 240);
            for (int i = 0; i < COLORS.length; i++) {
                for (int dx : new int[]{4, 80, 155}) for (int dy : new int[]{4, 60, 115}) {
                    int x = i % 2 * 160 + dx;
                    int y = i / 2 * 120 + dy;
                    int color = pixels[y * 320 + x];
                    if (!near(color, COLORS[i])) throw new IOException("Wrong crop at " + x + "," + y
                            + " expected " + Integer.toHexString(COLORS[i]) + " got " + Integer.toHexString(color));
                }
            }
            for (int color : pixels) if (near(color, Color.MAGENTA)) throw new IOException("Exterior pixels leaked into video");
        } finally {
            if (frame != null) frame.recycle();
            reader.release();
        }
    }

    // AVC chroma subsampling and RGB / YUV conversion can alter each channel.
    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) <= 55
                && Math.abs(Color.green(a) - Color.green(b)) <= 55
                && Math.abs(Color.blue(a) - Color.blue(b)) <= 55;
    }
}
