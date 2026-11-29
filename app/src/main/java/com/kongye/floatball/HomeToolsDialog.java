package com.kongye.floatball;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

/** A draft selection: closing the sheet never changes the user's home tools. */
final class HomeToolsDialog {
    static void show(Activity activity,Runnable saved){
        LinkedHashSet<String> selected=new LinkedHashSet<>(HomeTools.load(activity));
        LinearLayout body=Ui.column(activity);Ui.pad(body,18,16,18,16);
        AlertDialog dialog=new UiDialog(activity).setView(body).create();
        LinearLayout header=Ui.row(activity);LinearLayout titles=Ui.column(activity);
        titles.addView(Ui.text(activity,"首页工具",19,Ui.INK,true));Ui.gap(titles,5);
        TextView count=Ui.text(activity,"",12,Ui.MUTED,false);titles.addView(count);header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(Ui.tool(activity,"close","关闭工具选择",dialog::dismiss),new LinearLayout.LayoutParams(dp(activity,40),dp(activity,40)));body.addView(header);Ui.gap(body,16);
        ScrollView scroll=new ScrollView(activity);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);
        LinearLayout list=Ui.column(activity);scroll.addView(list);
        int available=activity.getResources().getDisplayMetrics().heightPixels;
        int height=Math.max(dp(activity,160),Math.min(dp(activity,380),available-dp(activity,290)));
        body.addView(scroll,new LinearLayout.LayoutParams(-1,height));
        String[][] groups={{"导航与系统","back","home","recents","notifications","quick_settings","lock"},{"截图与录制","screenshot","region","longshot","auto_longshot","record","gif_record"},{"翻译","subtitle","comic"},{"应用与常用工具","recent_apps","favorite_apps","apps","browser","notes","files","settings","password_fill"}};
        Map<String,View> tiles=new LinkedHashMap<>();
        Runnable refresh=()->{
            count.setText("已选 "+selected.size()+" 项 · 点按添加或移除");
            for(var entry:tiles.entrySet()){
                boolean on=selected.contains(entry.getKey());View tile=entry.getValue();tile.setSelected(on);
                tile.setBackground(Ui.ripple(activity,on?Ui.PALE:Ui.BG,14));
                View check=tile.findViewWithTag("selection");check.setVisibility(on?View.VISIBLE:View.INVISIBLE);
                tile.setContentDescription(HomeTools.label(entry.getKey())+(on?"，已选择":"，未选择"));
                tile.setAlpha(on?1f:.80f);
            }
        };
        for(String[] group:groups){
            if(list.getChildCount()>0)Ui.gap(list,16);
            list.addView(Ui.text(activity,group[0],12,Ui.MUTED,true));Ui.gap(list,8);
            for(int i=1;i<group.length;i+=2){
                LinearLayout row=Ui.row(activity);
                for(int j=0;j<2;j++){
                    LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(0,dp(activity,52),1);if(j==0)at.rightMargin=dp(activity,4);else at.leftMargin=dp(activity,4);
                    if(i+j>=group.length){row.addView(new View(activity),at);continue;}
                    String id=group[i+j];LinearLayout tile=Ui.row(activity);Ui.pad(tile,10,0,8,0);tile.setFocusable(true);
                    tile.addView(Ui.icon(activity,id.equals("settings")?"open_leaf":id,Ui.GREEN,20));
                    TextView name=Ui.text(activity,HomeTools.label(id),12,Ui.INK,true);Ui.pad(name,8,0,2,0);name.setMaxLines(2);tile.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                    View check=Ui.icon(activity,"check",Ui.GREEN,16);check.setTag("selection");tile.addView(check);tiles.put(id,tile);
                    tile.setOnClickListener(v->{if(!selected.remove(id))selected.add(id);refresh.run();});row.addView(tile,at);
                }list.addView(row);Ui.gap(list,7);
            }
        }
        Ui.gap(body,12);LinearLayout footer=Ui.row(activity);
        TextView reset=Ui.text(activity,"恢复默认",12,Ui.GREEN,true);Ui.pad(reset,4,10,12,10);reset.setFocusable(true);reset.setBackground(Ui.ripple(activity,0,12));
        reset.setOnClickListener(v->{selected.clear();selected.addAll(Arrays.asList(HomeTools.DEFAULT));refresh.run();});footer.addView(reset,new LinearLayout.LayoutParams(0,dp(activity,46),1));
        footer.addView(Ui.button(activity,"完成",true,()->{HomeTools.save(activity,new ArrayList<>(selected));dialog.dismiss();saved.run();}),new LinearLayout.LayoutParams(dp(activity,112),dp(activity,46)));body.addView(footer);refresh.run();dialog.show();
        if(dialog.getWindow()!=null)dialog.getWindow().setLayout(Math.min(activity.getResources().getDisplayMetrics().widthPixels-dp(activity,32),dp(activity,400)),-2);
    }
    private static int dp(Activity activity,float value){return Ui.dp(activity,value);}
}
