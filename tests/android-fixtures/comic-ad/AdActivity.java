package com.kongye.fixture;
import android.app.Activity;import android.os.Bundle;import android.view.*;import android.widget.*;
public class AdActivity extends Activity {
 private View resumeSkip; private int resumes;
 @Override public void onResume(){super.onResume();if(resumeSkip!=null&&++resumes>1)resumeSkip.setVisibility(View.VISIBLE);}
 public void onCreate(Bundle b){super.onCreate(b);result("WAITING");FrameLayout root=new FrameLayout(this);root.setBackgroundColor(0xFFEAF2EC);TextView status=new TextView(this);status.setText("示例开屏广告");status.setTextSize(28);status.setGravity(Gravity.CENTER);root.addView(status,new FrameLayout.LayoutParams(-1,-1));String mode=getIntent().getStringExtra("mode");String label=getIntent().getStringExtra("label");if(label==null)label="跳过 5 秒";
  status.setText(switch(mode==null?"":mode){
   case "timer" -> "欢迎";
   case "login" -> "登录领红包";
   case "privacy" -> "隐私协议";
   case "permission" -> "请求权限";
   case "promotion" -> "签到活动";
   default -> "广告";
  });
  FrameLayout.LayoutParams at=new FrameLayout.LayoutParams(dp(90),dp(44),Gravity.RIGHT|Gravity.TOP);at.rightMargin=dp(12);at.topMargin=dp(24);
  if("parent".equals(mode)){FrameLayout banner=new FrameLayout(this);banner.setContentDescription("广告详情");banner.setOnClickListener(v->{status.setText("AD_ENTERED");result("AD_ENTERED");});TextView text=new TextView(this);text.setText(label);text.setGravity(Gravity.CENTER);banner.addView(text,new FrameLayout.LayoutParams(-1,-1));root.addView(banner,at);}
  else{Button skip=new Button(this);skip.setText(label);int[] clicks={0};skip.setOnClickListener(v->{if("retry".equals(mode)&&++clicks[0]<2){result("RETRY_WAITING");return;}status.setText("large".equals(mode)?"AD_ENTERED":"AD_SKIPPED");result("large".equals(mode)?"AD_ENTERED":"AD_SKIPPED");root.removeView(skip);});if("large".equals(mode))at=new FrameLayout.LayoutParams(dp(200),dp(130),Gravity.RIGHT|Gravity.TOP);root.addView(skip,at);}
  if("conflict".equals(mode))root.getChildAt(1).setContentDescription("查看详情");
  if("bare".equals(mode))((Button)root.getChildAt(1)).setText("跳过");
  if("login-label".equals(mode))((Button)root.getChildAt(1)).setText("跳过登录");
  if("explicit".equals(mode))((Button)root.getChildAt(1)).setText("跳过广告");
  if("ticking".equals(mode)){
   Button skip=(Button)root.getChildAt(1);
   for(int n=4;n>0;n--){int value=n;skip.postDelayed(()->skip.setText("跳过 "+value+" 秒"),(5-n)*300L);}
  }
  if("duplicate".equals(mode)){
   Button second=new Button(this);second.setText("跳过广告");second.setOnClickListener(v->result("AD_ENTERED"));root.addView(second,at);
  }
  if("replace".equals(mode)){
   View original=root.getChildAt(1);
   original.setOnClickListener(v->{
    result("FIRST_ONLY");root.removeView(original);
    Button replacement=new Button(this);replacement.setText("跳过 5 秒");replacement.setOnClickListener(x->result("AD_ENTERED"));
    root.addView(replacement,original.getLayoutParams());
   });
  }
  if("countdown".equals(mode)){
   Button skip=(Button)root.getChildAt(root.getChildCount()-1);
   android.os.Handler handler=new android.os.Handler();handler.postDelayed(new Runnable(){int count=5;public void run(){if(skip.getParent()==null||isFinishing())return;skip.setText("跳过 "+count+" 秒");count=count==1?5:count-1;handler.postDelayed(this,120);}},120);
  }
  if("delayed".equals(mode)){View skip=root.getChildAt(root.getChildCount()-1);skip.setVisibility(View.GONE);new android.os.Handler().postDelayed(()->skip.setVisibility(View.VISIBLE),1800);}
  if("unlock".equals(mode)){resumeSkip=root.getChildAt(root.getChildCount()-1);resumeSkip.setVisibility(View.GONE);}
  setContentView(root);
 }
 private void result(String text){try{java.nio.file.Files.writeString(new java.io.File(getFilesDir(),"result.txt").toPath(),text);}catch(Exception e){throw new RuntimeException(e);}}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
