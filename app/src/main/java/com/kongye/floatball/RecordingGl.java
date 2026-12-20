package com.kongye.floatball;
import android.graphics.*;
import android.hardware.display.*;
import android.media.projection.MediaProjection;
import android.opengl.*;
import android.os.*;
import android.view.Surface;
import java.nio.*;
/** A single virtual display feeds an OES texture; the shader crops to the exact selected screen rectangle. */
final class RecordingGl implements AutoCloseable {
    private EGLDisplay eglDisplay;private EGLContext context;private EGLSurface output;private volatile SurfaceTexture texture;private Surface captureSurface;private VirtualDisplay display;
    private int oes,program,watermarkProgram,watermarkTexture,keyboardTexture,keyboardProgram;private RecordingKeyboard keyboard;private final RecordingSpec spec;private volatile boolean pending;private boolean available;private final float[] transform=new float[16];private final FloatBuffer vertices,coords,fullCoords;
    private long keyboardGeneration = -1;
    private int keyboardX, keyboardY, keyboardWidth, keyboardHeight;
    private static final String VERTEX="attribute vec2 p;attribute vec2 uv;uniform mat4 st;varying vec2 v;void main(){gl_Position=vec4(p,0.,1.);v=(st*vec4(uv,0.,1.)).xy;}";
    private final float[] identity = new float[16];

    RecordingGl(MediaProjection projection, Surface encoder, RecordingSpec s, boolean paused) throws Exception {
        this(encoder, s);
        try {
            display = projection.createVirtualDisplay("KongyeSelectedRecording", s.screenW, s.screenH,
                    s.density, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, inputSurface(), null, null);
            if (display == null) throw new Exception("无法创建录屏画面");
            keyboard = new RecordingKeyboard(s, paused);
            if (paused) suspendInput();
        } catch (Exception | OutOfMemoryError error) {
            close();
            throw error;
        }
    }

    Surface inputSurface() { return captureSurface; }

    RecordingGl(Surface encoder, RecordingSpec s) throws Exception {
        if (s.crop == null || !s.crop.equals(CaptureBounds.clip(s.crop, s.screenW, s.screenH, 16))) {
            throw new IllegalArgumentException("录制区域已失效，请重新选择");
        }
        android.opengl.Matrix.setIdentityM(identity, 0);
        spec=s;vertices=buffer(new float[]{-1,-1,1,-1,-1,1,1,1});coords=buffer(new float[]{s.crop.left/(float)s.screenW,1-s.crop.bottom/(float)s.screenH,s.crop.right/(float)s.screenW,1-s.crop.bottom/(float)s.screenH,s.crop.left/(float)s.screenW,1-s.crop.top/(float)s.screenH,s.crop.right/(float)s.screenW,1-s.crop.top/(float)s.screenH});fullCoords=buffer(new float[]{0,1,1,1,0,0,1,0});
        try{eglDisplay=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);int[] version=new int[2];if(!EGL14.eglInitialize(eglDisplay,version,0,version,1))throw new Exception("EGL 初始化失败");int[] attributes={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,0x3142,1,EGL14.EGL_NONE};EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];if(!EGL14.eglChooseConfig(eglDisplay,attributes,0,configs,0,1,count,0)||count[0]==0)throw new Exception("没有录制图形配置");context=EGL14.eglCreateContext(eglDisplay,configs[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);output=EGL14.eglCreateWindowSurface(eglDisplay,configs[0],encoder,new int[]{EGL14.EGL_NONE},0);if(!EGL14.eglMakeCurrent(eglDisplay,output,output,context))throw new Exception("录制图形表面不可用");program=program(VERTEX,"#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 v;uniform samplerExternalOES image;void main(){gl_FragColor=texture2D(image,v);}");createInput();if(!s.watermark.isBlank())watermark(s.watermark);
        }catch(Exception | OutOfMemoryError e){close();throw e;}
    }
    private void createInput() {
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        oes = ids[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oes);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        texture = new SurfaceTexture(oes);
        texture.setDefaultBufferSize(spec.screenW, spec.screenH);
        texture.setOnFrameAvailableListener(source -> {
            synchronized (this) {
                if (texture == source) pending = true;
            }
        }, new Handler(Looper.getMainLooper()));
        captureSurface = new Surface(texture);
    }

    private void releaseInput() {
        SurfaceTexture previous;
        synchronized (this) {
            previous = texture;
            texture = null;
            pending = available = false;
        }
        if (previous != null) previous.setOnFrameAvailableListener(null);
        if (captureSurface != null) {
            captureSurface.release();
            captureSurface = null;
        }
        if (previous != null) previous.release();
        if (oes != 0) {
            GLES20.glDeleteTextures(1, new int[]{oes}, 0);
            oes = 0;
        }
    }

    // Detach the producer, keeping this session's single VirtualDisplay and encoder alive.
    void suspendInput() {
        keyboard.setPaused(true);
        keyboardGeneration = -1;
        if (keyboardTexture != 0) {
            GLES20.glDeleteTextures(1, new int[]{keyboardTexture}, 0);
            keyboardTexture = 0;
        }
        if (captureSurface == null) return;
        display.setSurface(null);
        releaseInput();
    }

    void resumeInput(RecordingControl control) {
        // A fresh queue excludes all pre-pause buffers and stale onFrameAvailable callbacks.
        createInput();
        if (!control.canCapture()) return;
        display.setSurface(captureSurface);
        if (control.canCapture()) keyboard.setPaused(false);
    }

    private FloatBuffer buffer(float[] values){FloatBuffer b=ByteBuffer.allocateDirect(values.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(values).position(0);return b;}
    private int shader(int type,String source)throws Exception{int shader=GLES20.glCreateShader(type);GLES20.glShaderSource(shader,source);GLES20.glCompileShader(shader);int[] ok=new int[1];GLES20.glGetShaderiv(shader,GLES20.GL_COMPILE_STATUS,ok,0);if(ok[0]==0)throw new Exception(GLES20.glGetShaderInfoLog(shader));return shader;}
    private int program(String vertex,String fragment)throws Exception{int vs=shader(GLES20.GL_VERTEX_SHADER,vertex),fs=shader(GLES20.GL_FRAGMENT_SHADER,fragment),p=GLES20.glCreateProgram();GLES20.glAttachShader(p,vs);GLES20.glAttachShader(p,fs);GLES20.glLinkProgram(p);GLES20.glDeleteShader(vs);GLES20.glDeleteShader(fs);int[] ok=new int[1];GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,ok,0);if(ok[0]==0)throw new Exception("录制着色器失败");return p;}
    private void watermark(String value)throws Exception{watermarkProgram=program(VERTEX,"precision mediump float;varying vec2 v;uniform sampler2D image;void main(){gl_FragColor=texture2D(image,v);}");Bitmap image=RecordingWatermark.render(value,spec.width,spec.height);int[] id=new int[1];GLES20.glGenTextures(1,id,0);watermarkTexture=id[0];GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,watermarkTexture);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,image,0);image.recycle();}
    private void draw(int p,int target,int id,FloatBuffer uv,float[] matrix){GLES20.glUseProgram(p);int a=GLES20.glGetAttribLocation(p,"p"),b=GLES20.glGetAttribLocation(p,"uv");vertices.position(0);uv.position(0);GLES20.glEnableVertexAttribArray(a);GLES20.glVertexAttribPointer(a,2,GLES20.GL_FLOAT,false,0,vertices);GLES20.glEnableVertexAttribArray(b);GLES20.glVertexAttribPointer(b,2,GLES20.GL_FLOAT,false,0,uv);GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(p,"st"),1,false,matrix,0);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(target,id);GLES20.glUniform1i(GLES20.glGetUniformLocation(p,"image"),0);GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisableVertexAttribArray(a);GLES20.glDisableVertexAttribArray(b);}
    private void drawKeyboard() {
        RecordingKeyboard.Frame next = keyboard.take();
        if (next != null) {
            Bitmap frame = next.bitmap();
            keyboardGeneration = -1;
            try {
                if (keyboardTexture == 0) {
                    int[] id = new int[1];
                    GLES20.glGenTextures(1, id, 0);
                    keyboardTexture = id[0];
                    if (keyboardProgram == 0) keyboardProgram = program(VERTEX, "precision mediump float;varying vec2 v;uniform sampler2D image;void main(){gl_FragColor=texture2D(image,v);}");
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, keyboardTexture);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                }
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, keyboardTexture);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, frame, 0);
                if (GLES20.glGetError() != GLES20.GL_NO_ERROR) return;
                keyboardX = next.x();
                keyboardY = next.y();
                keyboardWidth = frame.getWidth();
                keyboardHeight = frame.getHeight();
                keyboardGeneration = next.generation();
            } catch (Exception failure) {
                android.util.Log.w("KongyeRecorder", "Cannot composite input method", failure);
            } finally { frame.recycle(); }
        }
        if (keyboardTexture == 0 || keyboardGeneration < 0 || !keyboard.visible(keyboardGeneration)) return;
        GLES20.glViewport(keyboardX, keyboardY, keyboardWidth, keyboardHeight);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        draw(keyboardProgram, GLES20.GL_TEXTURE_2D, keyboardTexture, fullCoords, identity);
        GLES20.glViewport(0, 0, spec.width, spec.height);
        GLES20.glDisable(GLES20.GL_BLEND);
    }
    boolean frame(long timeUs,boolean encode){if(pending){pending=false;texture.updateTexImage();texture.getTransformMatrix(transform);available=true;}if(!available||!encode)return false;GLES20.glViewport(0,0,spec.width,spec.height);GLES20.glClearColor(0,0,0,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);draw(program,GLES11Ext.GL_TEXTURE_EXTERNAL_OES,oes,coords,transform);if(keyboard!=null)drawKeyboard();if(watermarkTexture!=0){GLES20.glEnable(GLES20.GL_BLEND);GLES20.glBlendFunc(GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);draw(watermarkProgram,GLES20.GL_TEXTURE_2D,watermarkTexture,fullCoords,identity);GLES20.glDisable(GLES20.GL_BLEND);}EGLExt.eglPresentationTimeANDROID(eglDisplay,output,timeUs*1000);if(!EGL14.eglSwapBuffers(eglDisplay,output))throw new IllegalStateException("录制画面已断开");return true;}
    @Override public void close(){if(keyboard!=null){keyboard.close();keyboard=null;}if(display!=null){display.release();display=null;}releaseInput();if(eglDisplay!=null){if(keyboardTexture!=0)GLES20.glDeleteTextures(1,new int[]{keyboardTexture},0);if(keyboardProgram!=0)GLES20.glDeleteProgram(keyboardProgram);if(watermarkTexture!=0)GLES20.glDeleteTextures(1,new int[]{watermarkTexture},0);if(program!=0)GLES20.glDeleteProgram(program);if(watermarkProgram!=0)GLES20.glDeleteProgram(watermarkProgram);EGL14.eglMakeCurrent(eglDisplay,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);if(output!=null)EGL14.eglDestroySurface(eglDisplay,output);if(context!=null)EGL14.eglDestroyContext(eglDisplay,context);EGL14.eglTerminate(eglDisplay);eglDisplay=null;}}
}
