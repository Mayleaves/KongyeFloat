package com.kongye.floatball;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Live selection windows leave the underlying app usable between the crop handles and toolbar. */
final class RecordingSetup {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable start,close;final RecordingSpec spec=new RecordingSpec();private final WindowManager wm;private final ArrayList<View> views=new ArrayList<>(),handles=new ArrayList<>();private ResizableCropView crop;private boolean resizing,returningFromWatermark;private LinearLayout recordingBar;private View activeTool;private final Map<View,String> toolIcons=new HashMap<>();private View fullScreenButton;private ImageEditView watermarkCanvas;private Bitmap watermarkBitmap;private ImageView watermarkPreview;private View watermarkView,watermarkBar,choices;
    RecordingSetup(Context a,boolean gif,Runnable start,Runnable close){context=a;this.start=start;this.close=close;wm=OverlayWindows.get(a);DisplayMetrics m=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(m);spec.screenW=m.widthPixels;spec.screenH=m.heightPixels;spec.density=m.densityDpi;spec.rotation=wm.getDefaultDisplay().getRotation();spec.crop=new Rect(0,0,m.widthPixels,m.heightPixels);spec.gif=gif;Prefs.of(a).edit().remove("record_watermark").remove("gif_watermark").remove("last_record_watermark").apply();load();}
    private int dp(float n){return Ui.dp(context,n);}
    private void load(){spec.shortSide=Prefs.of(context).getInt(spec.gif?"gif_resolution":"record_resolution",spec.gif?240:720);int[] permitted=spec.gif?new int[]{240,480,720,1080}:new int[]{480,720,1080};boolean found=false;for(int size:permitted)if(size==spec.shortSide)found=true;if(!found){int old=spec.shortSide;spec.shortSide=permitted[permitted.length-1];for(int size:permitted)if(size>=old){spec.shortSide=size;break;}}spec.audio=spec.gif?"silent":Prefs.of(context).getString("recording_mode","silent");spec.hide=Prefs.of(context).getBoolean("record_hide",false)&&context.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();spec.fps=Prefs.of(context).getInt("gif_fps",10);spec.bitrate=Prefs.of(context).getInt("record_bitrate",0);spec.size();}
    private WindowManager.LayoutParams params(int w,int h,int x,int y,boolean visual){int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;if(visual)flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;WindowManager.LayoutParams p=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.LEFT;p.x=x;p.y=y;if(visual)p.alpha=.65f;if(Build.VERSION.SDK_INT>=30)p.setFitInsetsTypes(0);if(Build.VERSION.SDK_INT>=28)p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;return p;}
    private void add(View v,WindowManager.LayoutParams p){p.setTitle("空叶录制准备:"+v.getContentDescription());wm.addView(v,p);views.add(v);}
    RecordingSpec snapshot() {
        if (watermarkCanvas != null) spec.watermark = watermarkCanvas.watermark();
        return spec;
    }

    void show() {
        remove();
        ThemePolicy.apply(context);
        spec.size();
        crop = new ResizableCropView(context, null, true);
        crop.setContentDescription(spec.gif ? "GIF 录制选区" : "录屏选区");
        crop.setInitial(spec.crop, spec.screenW, spec.screenH);
        crop.setChanged(area -> {
            spec.crop.set(Math.round(area.left), Math.round(area.top), Math.round(area.right), Math.round(area.bottom));
            spec.size();
            updateFullScreen();
            if (!resizing) position();
        });

        // A second non-touchable application overlay would compound the obscuring
        // opacity and could block touches to other apps underneath the watermark.
        FrameLayout visual = new FrameLayout(context);
        visual.setContentDescription(crop.getContentDescription());
        visual.addView(crop, new FrameLayout.LayoutParams(-1, -1));
        if (!spec.watermark.isBlank()) {
            float factor = Math.min(1f, 720f / Math.max(spec.crop.width(), spec.crop.height()));
            Bitmap previewPixels = RecordingWatermark.render(spec.watermark, Math.max(1, Math.round(spec.crop.width() * factor)),
                    Math.max(1, Math.round(spec.crop.height() * factor)));
            watermarkPreview = new ImageView(context);
            watermarkPreview.setContentDescription("录制水印位置预览");
            watermarkPreview.setImageBitmap(previewPixels);
            watermarkPreview.setScaleType(ImageView.ScaleType.FIT_XY);
            visual.addView(watermarkPreview, watermarkPosition());
        }
        add(visual, params(-1, -1, 0, 0, true));
        int[] modes={CropGeometry.LEFT|CropGeometry.TOP,CropGeometry.TOP,CropGeometry.RIGHT|CropGeometry.TOP,CropGeometry.RIGHT,CropGeometry.RIGHT|CropGeometry.BOTTOM,CropGeometry.BOTTOM,CropGeometry.LEFT|CropGeometry.BOTTOM,CropGeometry.LEFT,CropGeometry.MOVE};String[] labels={"调整录制左上角","调整录制上边","调整录制右上角","调整录制右边","调整录制右下角","调整录制下边","调整录制左下角","调整录制左边","移动录制区域"};
        for(int i=0;i<modes.length;i++){
            int mode=modes[i];
            OverlayDragHandle handle=new OverlayDragHandle(context,mode,8){
                final float[] before=new float[4];
                @Override boolean begin(){
                    if(resizing||crop==null||!handles.contains(this))return false;
                    resizing=true;
                    before[0]=spec.crop.left;
                    before[1]=spec.crop.top;
                    before[2]=spec.crop.right;
                    before[3]=spec.crop.bottom;
                    return true;
                }
                @Override void move(float dx,float dy){
                    if(crop==null||!handles.contains(this))return;
                    float[] r=CropGeometry.adjust(before,mode,dx,dy,spec.screenW,spec.screenH,dp(40));
                    spec.crop.set(Math.round(r[0]),Math.round(r[1]),Math.round(r[2]),Math.round(r[3]));
                    crop.area.set(spec.crop);
                    crop.invalidate();
                    if (watermarkPreview != null) watermarkPreview.setLayoutParams(watermarkPosition());
                    spec.size();
                }
                @Override void end(boolean cancelled){
                    resizing=false;
                    if(crop==null||!handles.contains(this))return;
                    if(cancelled)move(0,0);
                    position();
                    updateFullScreen();
                    receipt();
                }
            };
            handle.setContentDescription(labels[i]);
            handles.add(handle);
            add(handle,params(dp(48),dp(48),0,0,false));
        }
        position();
        View back=button("back","关闭录制准备",close,Ui.toolbar());add(back,params(dp(48),dp(48),dp(12),dp(38),false));
        LinearLayout bar=Ui.row(context);recordingBar=bar;toolIcons.clear();bar.setContentDescription(spec.gif?"GIF 录制工具栏":"录屏工具栏");Ui.pad(bar,6,6,6,6);bar.setBackground(Ui.bg(Ui.toolbar(),34,context));bar.addView(button("resolution","录制分辨率",this::resolution,0),slot());bar.addView(button(spec.gif?"fps":"bitrate",spec.gif?"每秒最大帧数":"比特率",spec.gif?this::fps:this::bitrate,0),slot());if(!spec.gif)bar.addView(button("audio","录制声音",this::audio,0),slot());bar.addView(button(spec.gif?"gif_record":"record",spec.gif?"开始录制 GIF":"开始录屏",start,Ui.GREEN),slot());bar.addView(button(spec.gif?"record":"gif_record",spec.gif?"切换到录屏":"切换到 GIF 录制",()->switchMode(!spec.gif),0),slot());if(spec.gif)bar.addView(button("record_settings","更多设置",this::more,0),slot());else{bar.addView(button("watermark","录制水印",this::watermark,0),slot());bar.addView(button("hide","是否显示录制悬浮球",this::hideIcon,0),slot());}
        // Back and text input stay with the foreground app, as in long screenshots.
        add(bar, params(spec.screenW - dp(24), dp(64), dp(12), spec.screenH - dp(165), false));
        receipt();
    }
    private LinearLayout.LayoutParams slot(){return new LinearLayout.LayoutParams(0,dp(52),1);}
    private void selectTool(View chosen){activeTool=chosen;if(recordingBar==null)return;int startIndex=spec.gif?2:3;for(int i=0;i<recordingBar.getChildCount();i++){FrameLayout v=(FrameLayout)recordingBar.getChildAt(i);boolean on=v==chosen;v.setSelected(on);v.setBackground(Ui.bg(i==startIndex?Ui.GREEN:on?Ui.PALE:0,26,context));String name=toolIcons.get(v);if(name!=null){v.removeAllViews();v.addView(Ui.icon(context,name,on&&i!=startIndex?Ui.GREEN:Color.WHITE,24),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));}}}
    private void updateFullScreen(){if(fullScreenButton!=null){boolean full=spec.crop.left==0&&spec.crop.top==0&&spec.crop.right==spec.screenW&&spec.crop.bottom==spec.screenH;fullScreenButton.setEnabled(!full);fullScreenButton.setAlpha(full?.35f:1);}}
    private View button(String icon,String label,Runnable action,int color){FrameLayout v=new FrameLayout(context);v.setContentDescription(label);if(color!=0)v.setBackground(Ui.bg(color,100,context));v.addView(Ui.icon(context,icon,Color.WHITE,24),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));toolIcons.put(v,icon);v.setOnClickListener(w->{if(v.getParent()==recordingBar)selectTool(v);action.run();});return v;}
    private FrameLayout.LayoutParams watermarkPosition() {
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(spec.crop.width(), spec.crop.height());
        at.leftMargin = spec.crop.left;
        at.topMargin = spec.crop.top;
        return at;
    }
    private void position(){
        if (watermarkPreview != null) watermarkPreview.setLayoutParams(watermarkPosition());
        if(crop==null||handles.size()!=9)return;float[][] e=crop.points(),p=Arrays.copyOf(e,9);p[8]=new float[]{spec.crop.exactCenterX(),spec.crop.exactCenterY()};for(int i=0;i<9;i++){View v=handles.get(i);WindowManager.LayoutParams at=(WindowManager.LayoutParams)v.getLayoutParams();at.x=Math.max(0,Math.min(spec.screenW-dp(48),Math.round(p[i][0])-dp(24)));at.y=Math.max(dp(25),Math.min(spec.screenH-dp(48),Math.round(p[i][1])-dp(24)));try{wm.updateViewLayout(v,at);}catch(IllegalArgumentException ignored){}}}
    private void switchMode(boolean gif){spec.gif=gif;load();show();}
    private void closeChoices(){if(choices!=null){try{wm.removeView(choices);}catch(IllegalArgumentException ignored){}choices=null;}selectTool(null);}
    private void dialog(String title,String[] options,int selected,java.util.function.IntConsumer change){
        View anchor=activeTool;closeChoices();selectTool(anchor);LinearLayout list=Ui.card(context);list.setContentDescription(title+"直接选择");Ui.pad(list,8,8,8,8);Ui.softShadow(list);
        TextView head=Ui.text(context,title,13,Ui.MUTED,true);head.setGravity(Gravity.CENTER_VERTICAL);Ui.pad(head,12,0,12,0);list.addView(head,new LinearLayout.LayoutParams(-1,dp(34)));
        for(int i=0;i<options.length;i++){int index=i;boolean on=i==selected;LinearLayout option=Ui.row(context);option.setContentDescription(options[i]);option.setSelected(on);Ui.pad(option,12,0,12,0);option.setBackground(Ui.ripple(context,on?Ui.PALE:0,12));option.addView(Ui.text(context,options[i],15,on?Ui.GREEN:Ui.INK,on),new LinearLayout.LayoutParams(0,-2,1));if(on)option.addView(Ui.icon(context,"check",Ui.GREEN,18));option.setOnClickListener(v->{change.accept(index);closeChoices();spec.size();receipt();});list.addView(option,new LinearLayout.LayoutParams(-1,dp(46)));}
        list.setFocusableInTouchMode(true);list.setOnKeyListener((v,key,event)->{if(key==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP)closeChoices();return true;}return false;});
        int height=dp(16+34+options.length*46),menuWidth=Math.min(dp(300),spec.screenW-dp(32));int[] at=new int[]{dp(16),spec.screenH-dp(165)};if(recordingBar!=null)recordingBar.getLocationOnScreen(at);int anchorX=spec.screenW/2;if(anchor!=null){int[] xy=new int[2];anchor.getLocationOnScreen(xy);anchorX=xy[0]+anchor.getWidth()/2;}int available=Math.max(dp(90),at[1]-dp(48));
        ScrollView popup=new ScrollView(context){
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                if(event.getActionMasked()==MotionEvent.ACTION_OUTSIDE){
                    if(choices==this)closeChoices();
                    return true;
                }
                return super.dispatchTouchEvent(event);
            }
            @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(info);
                info.setDismissable(true);
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS);
            }
            @Override public boolean performAccessibilityAction(int action,Bundle arguments){
                if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_DISMISS && choices==this){
                    closeChoices();
                    return true;
                }
                return super.performAccessibilityAction(action,arguments);
            }
        };
        popup.setFillViewport(true);
        popup.setContentDescription(title+"直接选择");
        popup.addView(list);
        WindowManager.LayoutParams p=params(menuWidth,Math.min(height,available),Math.max(dp(16),Math.min(spec.screenW-menuWidth-dp(16),anchorX-menuWidth/2)),Math.max(dp(32),at[1]-dp(8)-Math.min(height,available)),false);p.flags&=~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;p.flags|=WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;p.setTitle("空叶录制选项:"+title);wm.addView(popup,p);choices=popup;list.requestFocus();
    }
    private void resolution(){int[] sizes=spec.gif?new int[]{240,480,720,1080}:new int[]{480,720,1080};String[] labels=new String[sizes.length];int selected=0;for(int i=0;i<sizes.length;i++){labels[i]=sizes[i]+"p 上限";if(sizes[i]==spec.shortSide)selected=i;}dialog("录制分辨率",labels,selected,index->{spec.shortSide=sizes[index];Prefs.of(context).edit().putInt(spec.gif?"gif_resolution":"record_resolution",spec.shortSide).apply();});}
    private void fps(){int[] values={5,10,15,20,30};String[] names={"5 FPS","10 FPS","15 FPS","20 FPS","30 FPS"};int selected=0;for(int i=0;i<values.length;i++)if(values[i]==spec.fps)selected=i;dialog("每秒最大帧数",names,selected,i->{spec.fps=values[i];Prefs.of(context).edit().putInt("gif_fps",spec.fps).apply();});}
    private void bitrate(){int[] values={0,2000000,4000000,8000000,12000000,20000000};String[] names={"自动","2 Mbps","4 Mbps","8 Mbps","12 Mbps","20 Mbps"};int selected=0;for(int i=0;i<values.length;i++)if(values[i]==spec.bitrate)selected=i;dialog("比特率",names,selected,i->{spec.bitrate=values[i];Prefs.of(context).edit().putInt("record_bitrate",spec.bitrate).apply();});}
    private void more(){dialog("更多设置",new String[]{"水印",spec.hide?"显示录制悬浮球（已关闭）":"显示录制悬浮球（已开启）"},-1,i->main.postDelayed(i==0?this::watermark:this::hideIcon,100));}
    private void audio(){String[] ids=Build.VERSION.SDK_INT>=29?new String[]{"silent","internal","microphone","both"}:new String[]{"silent","microphone"};String[] names=Build.VERSION.SDK_INT>=29?new String[]{"无声","手机内部声音","麦克风","内部声音 + 麦克风"}:new String[]{"无声","麦克风"};int selected=Arrays.asList(ids).indexOf(spec.audio);dialog("录制声音",names,Math.max(0,selected),index->{spec.audio=ids[index];Prefs.of(context).edit().putString("recording_mode",spec.audio).apply();});}
    private void hideIcon(){if(!context.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()){spec.hide=false;Feedback.show(context,"通知未开启，将保留录制控制球，方便暂停和停止");return;}dialog("录制时隐藏图标",new String[]{"显示录制控制图标","隐藏图标，通过通知控制"},spec.hide?1:0,index->{spec.hide=index==1;Prefs.of(context).edit().putBoolean("record_hide",spec.hide).apply();});}
    private void watermark(){
        visible(false);
        float scale=Math.min(1f,720f/Math.max(spec.crop.width(),spec.crop.height()));
        watermarkBitmap=Bitmap.createBitmap(Math.max(1,Math.round(spec.crop.width()*scale)),Math.max(1,Math.round(spec.crop.height()*scale)),Bitmap.Config.ARGB_8888);
        watermarkCanvas=new ImageEditView(context,watermarkBitmap);watermarkCanvas.setContentDescription("录制水印编辑画布");watermarkCanvas.color(Color.WHITE);watermarkCanvas.width(2);watermarkCanvas.tool("text");watermarkCanvas.onTextDone(this::finishWatermark);watermarkCanvas.loadWatermark(spec.watermark);
        FrameLayout frame=new FrameLayout(context){@Override public boolean dispatchKeyEvent(KeyEvent event){if(event.getKeyCode()==KeyEvent.KEYCODE_BACK){if(event.getAction()==KeyEvent.ACTION_UP){if(watermarkCanvas.isTyping())watermarkCanvas.finishText();else finishWatermark();}return true;}return super.dispatchKeyEvent(event);}};FrameLayout.LayoutParams canvasAt=new FrameLayout.LayoutParams(spec.crop.width(),spec.crop.height());canvasAt.leftMargin=spec.crop.left;canvasAt.topMargin=spec.crop.top;frame.addView(watermarkCanvas,canvasAt);
        LinearLayout bar=Ui.row(context);bar.setBackground(Ui.bg(Ui.toolbar(),28,context));Ui.pad(bar,6,4,6,4);
        bar.addView(button("text","添加水印文字",()->watermarkCanvas.tool("text"),0),new LinearLayout.LayoutParams(0,dp(44),1));
        for(int color:new int[]{Color.WHITE,Color.BLACK,0xFFF44336,0xFFFFD32A}){View swatch=new View(context);android.graphics.drawable.GradientDrawable dot=Ui.bg(color,100,context);dot.setStroke(dp(2),0x66FFFFFF);swatch.setBackground(dot);swatch.setContentDescription("水印颜色"+(color==Color.WHITE?"白色":color==Color.BLACK?"黑色":color==0xFFF44336?"红色":"黄色"));swatch.setOnClickListener(v->{if(watermarkCanvas!=null)watermarkCanvas.textColor(color);});LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(24),dp(24));sp.setMargins(dp(5),0,dp(5),0);bar.addView(swatch,sp);}
        bar.addView(button("check","完成水印编辑",this::finishWatermark,0),new LinearLayout.LayoutParams(0,dp(44),1));
        FrameLayout.LayoutParams barAt=new FrameLayout.LayoutParams(spec.screenW-dp(24),dp(54));barAt.leftMargin=dp(12);barAt.topMargin=dp(38);frame.addView(bar,barAt);WindowManager.LayoutParams cp=params(-1,-1,0,0,false);cp.flags&=~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;cp.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;cp.setTitle("空叶录制水印画布");ImageEditView currentEditor=watermarkCanvas;frame.setOnApplyWindowInsetsListener((view,insets)->{if(watermarkCanvas!=currentEditor||!view.isAttachedToWindow())return insets;int bottom=Build.VERSION.SDK_INT>=30?insets.getInsets(WindowInsets.Type.ime()).bottom:insets.getSystemWindowInsetBottom();FrameLayout.LayoutParams at=(FrameLayout.LayoutParams)watermarkCanvas.getLayoutParams();at.height=bottom>0?Math.max(dp(100),Math.min(spec.crop.height(),spec.screenH-bottom-spec.crop.top)):spec.crop.height();watermarkCanvas.setLayoutParams(at);return insets;});wm.addView(frame,cp);watermarkView=frame;frame.requestApplyInsets();
    }
    private void finishWatermark(){if(returningFromWatermark||watermarkCanvas==null)return;returningFromWatermark=true;try{ImageEditView editor=watermarkCanvas;if(editor!=null)spec.watermark=editor.watermark();closeWatermark();show();}finally{returningFromWatermark=false;}}
    private void closeWatermark(){ImageEditView editor=watermarkCanvas;View overlay=watermarkView,bar=watermarkBar;watermarkCanvas=null;watermarkView=watermarkBar=null;if(editor!=null)editor.finishText();for(View v:new View[]{bar,overlay})if(v!=null){context.getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);try{wm.removeViewImmediate(v);}catch(IllegalArgumentException ignored){}}if(editor!=null)editor.dispose();if(watermarkBitmap!=null){watermarkBitmap.recycle();watermarkBitmap=null;}}
    void restore(RecordingSpec old){float sx=spec.screenW/(float)Math.max(1,old.screenW),sy=spec.screenH/(float)Math.max(1,old.screenH);spec.crop.set(Math.round(old.crop.left*sx),Math.round(old.crop.top*sy),Math.round(old.crop.right*sx),Math.round(old.crop.bottom*sy));if(spec.crop.width()<16||spec.crop.height()<16)throw new IllegalArgumentException("录制区域已失效，请重新选择");spec.gif=old.gif;spec.shortSide=old.shortSide;spec.fps=old.fps;spec.bitrate=old.bitrate;spec.hide=old.hide&&context.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();spec.audio=old.audio;spec.watermark=old.watermark;spec.size();}
    void visible(boolean visible){if(!visible)closeChoices();for(View v:views)v.setVisibility(visible?View.VISIBLE:View.INVISIBLE);}
    private void receipt(){Prefs.of(context).edit().putString("record_setup_kind",spec.gif?"gif":"video").putInt("record_setup_left",spec.crop.left).putInt("record_setup_top",spec.crop.top).putInt("record_setup_right",spec.crop.right).putInt("record_setup_bottom",spec.crop.bottom).putInt("record_setup_width",spec.width).putInt("record_setup_height",spec.height).apply();}
    void remove() {
        main.removeCallbacksAndMessages(null);
        resizing = false;
        fullScreenButton = null;
        closeChoices();
        closeWatermark();
        // removeView can leave a final frame queued during rotation. Let the
        // ImageView own the preview bitmap until rendering has finished.
        for (View view : views) {
            try { wm.removeView(view); } catch (IllegalArgumentException ignored) {}
        }
        views.clear();
        handles.clear();
        crop = null;
        recordingBar = null;
        toolIcons.clear();
        watermarkPreview = null;
    }
}
