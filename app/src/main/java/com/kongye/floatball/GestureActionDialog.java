package com.kongye.floatball;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

/** Single-choice action picker shared by all five floating-ball gestures. */
final class GestureActionDialog {
    private static final String[][] GROUPS={
        {"常用操作","menu","quick","settings","none"},
        {"导航与系统","back","home","recents","notifications","quick_settings","lock"},
        {"截图与录制","screenshot","region","longshot","auto_longshot","record","gif_record"},
        {"翻译","subtitle","comic"},
        {"应用与工具","recent_apps","favorite_apps","apps","pick_app","browser","notes","files","password_fill"}
    };
    static void show(Activity activity,String gesture,String title,Consumer<String> selected){
        String current=Prefs.action(activity,gesture);
        LinearLayout body=Ui.column(activity);Ui.pad(body,18,16,18,16);
        AlertDialog dialog=new UiDialog(activity).setView(body).create();
        LinearLayout header=Ui.row(activity);
        String gestureIcon=switch(gesture){case "double"->"gesture_double";case "long"->"gesture_hold";case "up"->"up";case "down"->"down";default->"gesture_tap";};
        FrameLayout badge=new FrameLayout(activity);badge.setBackground(Ui.bg(Ui.PALE,14,activity));badge.addView(Ui.icon(activity,gestureIcon,Ui.GREEN,23),new FrameLayout.LayoutParams(dp(activity,23),dp(activity,23),Gravity.CENTER));header.addView(badge,new LinearLayout.LayoutParams(dp(activity,42),dp(activity,42)));
        LinearLayout labels=Ui.column(activity);Ui.pad(labels,10,0,0,0);labels.addView(Ui.text(activity,title+"动作",19,Ui.INK,true));Ui.gap(labels,5);
        TextView active=Ui.text(activity,"当前："+Prefs.label(activity,current),12,Ui.MUTED,false);active.setMaxLines(2);labels.addView(active);header.addView(labels,new LinearLayout.LayoutParams(0,-2,1));header.addView(Ui.tool(activity,"close","关闭动作选择",dialog::dismiss),new LinearLayout.LayoutParams(dp(activity,40),dp(activity,40)));body.addView(header);Ui.gap(body,14);
        EditText search=Ui.field(activity,"搜索动作");search.setContentDescription("搜索手势动作");search.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);body.addView(search,new LinearLayout.LayoutParams(-1,dp(activity,42)));Ui.gap(body,14);
        int height=Math.max(dp(activity,150),Math.min(dp(activity,350),activity.getResources().getDisplayMetrics().heightPixels-dp(activity,320)));int[] limit={height};
        ScrollView scroll=new ScrollView(activity){@Override protected void onMeasure(int widthSpec,int heightSpec){int maximum=limit[0];if(MeasureSpec.getMode(heightSpec)!=MeasureSpec.UNSPECIFIED)maximum=Math.min(maximum,MeasureSpec.getSize(heightSpec));super.onMeasure(widthSpec,MeasureSpec.makeMeasureSpec(maximum,MeasureSpec.AT_MOST));}};scroll.setVerticalScrollBarEnabled(false);LinearLayout list=Ui.column(activity);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        Runnable render=()->{
            list.removeAllViews();String query=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            for(String[] group:GROUPS){
                ArrayList<String> ids=new ArrayList<>();for(int i=1;i<group.length;i++){String id=group[i];String label=label(activity,id,current);if(query.isEmpty()||label.toLowerCase(Locale.ROOT).contains(query))ids.add(id);}
                if(ids.isEmpty())continue;if(list.getChildCount()>0)Ui.gap(list,14);list.addView(Ui.text(activity,group[0],12,Ui.MUTED,true));Ui.gap(list,8);
                for(int i=0;i<ids.size();i+=2){LinearLayout row=Ui.row(activity);
                    for(int j=0;j<2;j++){
                        LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(0,dp(activity,54),1);if(j==0)at.rightMargin=dp(activity,4);else at.leftMargin=dp(activity,4);
                        if(i+j>=ids.size()){row.addView(new View(activity),at);continue;}
                        String id=ids.get(i+j),label=label(activity,id,current);boolean on=id.equals(current)||id.equals("pick_app")&&current.startsWith("app:");
                        LinearLayout tile=Ui.row(activity);Ui.pad(tile,10,0,8,0);tile.setFocusable(true);tile.setSelected(on);tile.setContentDescription(label+(on?"，当前动作":""));tile.setBackground(Ui.ripple(activity,on?Ui.PALE:Ui.BG,14));
                        String icon=switch(id){case "none"->"close";case "settings"->"open_leaf";case "pick_app"->"apps";default->id;};tile.addView(Ui.icon(activity,icon,Ui.GREEN,20));
                        TextView name=Ui.text(activity,label,12,Ui.INK,true);Ui.pad(name,8,0,2,0);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);tile.addView(name,new LinearLayout.LayoutParams(0,-2,1));View check=Ui.icon(activity,"check",Ui.GREEN,16);check.setVisibility(on?View.VISIBLE:View.INVISIBLE);tile.addView(check);
                        tile.setOnClickListener(v->{dialog.dismiss();selected.accept(id);});row.addView(tile,at);
                    }list.addView(row);Ui.gap(list,7);
                }
            }
            if(list.getChildCount()==0){TextView empty=Ui.centeredText(activity,"没有找到相关动作",13,Ui.MUTED,false);Ui.pad(empty,0,30,0,30);list.addView(empty);}
        };
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){render.run();scroll.scrollTo(0,0);}public void afterTextChanged(Editable value){}});
        render.run();Ui.gap(body,10);TextView hint=Ui.text(activity,"点选即保存 · 关闭保留原设置",11,Ui.MUTED,false);hint.setGravity(Gravity.CENTER);body.addView(hint,new LinearLayout.LayoutParams(-1,-2));dialog.show();
        if(dialog.getWindow()!=null){dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);dialog.getWindow().setLayout(Math.min(activity.getResources().getDisplayMetrics().widthPixels-dp(activity,32),dp(activity,400)),-2);}
        body.setFocusableInTouchMode(true);body.requestFocus();
        body.setOnApplyWindowInsetsListener((view,insets)->{
            int bottom=android.os.Build.VERSION.SDK_INT>=30?insets.getInsets(WindowInsets.Type.ime()|WindowInsets.Type.systemBars()).bottom:insets.getSystemWindowInsetBottom();
            int top=android.os.Build.VERSION.SDK_INT>=30?insets.getInsets(WindowInsets.Type.systemBars()).top:insets.getSystemWindowInsetTop();
            int desired=Math.max(dp(activity,90),Math.min(height,activity.getResources().getDisplayMetrics().heightPixels-bottom-top-dp(activity,240)));
            if(limit[0]!=desired){limit[0]=desired;scroll.requestLayout();}
            return insets;
        });body.requestApplyInsets();
    }
    private static String label(Activity activity,String id,String current){if(id.equals("pick_app"))return current.startsWith("app:")?Prefs.label(activity,current):"指定应用";return HomeTools.label(id);}
    private static int dp(Activity activity,float value){return Ui.dp(activity,value);}
}
