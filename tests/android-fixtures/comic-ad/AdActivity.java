package com.kongye.fixture;
import android.app.Activity;import android.content.Intent;import android.os.Bundle;import android.view.*;import android.widget.*;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
  if("home-splash".equals(mode)||"home-scroll".equals(mode)||"home-click".equals(mode)||"home-timer".equals(mode)){
   homeSplash(root,status,at,mode);
   setContentView(root);
   return;
  }
  if("parent".equals(mode)){FrameLayout banner=new FrameLayout(this);banner.setContentDescription("广告详情");banner.setOnClickListener(v->{status.setText("AD_ENTERED");result("AD_ENTERED");});TextView text=new TextView(this);text.setText(label);text.setGravity(Gravity.CENTER);banner.addView(text,new FrameLayout.LayoutParams(-1,-1));root.addView(banner,at);}
  else{Button skip=new Button(this);skip.setText(label);int[] clicks={0};skip.setOnClickListener(v->{if("retry".equals(mode)&&++clicks[0]<2){result("RETRY_WAITING");return;}status.setText("large".equals(mode)?"AD_ENTERED":"AD_SKIPPED");result("large".equals(mode)?"AD_ENTERED":"AD_SKIPPED");root.removeView(skip);});if("large".equals(mode))at=new FrameLayout.LayoutParams(dp(200),dp(130),Gravity.RIGHT|Gravity.TOP);root.addView(skip,at);}
  if(english() && root.getChildAt(1) instanceof Button b1)b1.setText("Skip 5s");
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
  // An optional loading screen leaves the same Activity and window in the foreground.
  if("late-timer".equals(mode)||"late-marker".equals(mode)||"late-conflict".equals(mode)){
   Button skip=(Button)root.getChildAt(1);
   afterLoading(skip,()->lateEvidence(root,status,skip,mode));
  }else if("normal".equals(mode)||"retry".equals(mode)){
   afterLoading(root.getChildAt(1),()->{});
  }
  if("navigate".equals(mode)||"navigate-inline".equals(mode)){
   Button skip=(Button)root.getChildAt(1);
   skip.setVisibility(View.GONE);
   status.setText("视频列表");
   status.setOnClickListener(v->{
    if("navigate-inline".equals(mode))showVideo(root,status,skip);
    else startActivity(new Intent(this,VideoActivity.class).putExtra("english",english()));
   });
   result("LIST_READY");
  }
  if(this instanceof VideoActivity)showVideo(root,status,(Button)root.getChildAt(1));
  setContentView(root);
 }
 private void homeSplash(FrameLayout root,TextView status,FrameLayout.LayoutParams at,String mode){
  // The same window starts with a scrollable home page. Never scroll it programmatically.
  status.setVisibility(View.GONE);
  ScrollView home=new ScrollView(this);
  TextView feed=new TextView(this);
  feed.setText("首页");
  feed.setTextSize(24);
  feed.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
  feed.setPadding(0,dp(90),0,0);
  feed.setMinHeight(getResources().getDisplayMetrics().heightPixels*2);
  home.addView(feed);
  root.addView(home,0,new FrameLayout.LayoutParams(-1,-1));
  result("HOME_READY");
  Runnable reveal=()->{
   if(isFinishing()||isDestroyed()||home.getParent()!=root)return;
   if(!"home-scroll".equals(mode))root.removeView(home);
   status.setLayoutParams(new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
   status.setText("home-timer".equals(mode)?"欢迎":"广告");
   status.setVisibility(View.VISIBLE);
   boolean safe="home-splash".equals(mode);
   Button skip=new Button(this);
   skip.setText("跳过 3");
   skip.setOnClickListener(v->{
    root.removeView(v);
    result(safe?"AD_SKIPPED":"AD_ENTERED");
   });
   root.addView(skip,at);
   result(safe?"AD_READY":"BLOCKED_READY");
   for(int n=2;n>=1;n--){
    int seconds=n;
    skip.postDelayed(()->{
     if(skip.getParent()==root)skip.setText("跳过 "+seconds);
    },(3-n)*1000L);
   }
   skip.postDelayed(()->{
    // An expired countdown must never overwrite an actual click.
    if(skip.getParent()!=root||isFinishing()||isDestroyed())return;
    root.removeView(skip);
    if(safe)result("AD_MISSED");
   },3000);
  };
  // Leave the clicked node attached until Android emits its click event.
  if("home-click".equals(mode))feed.setOnClickListener(v->root.post(reveal));
  else home.postDelayed(reveal,1100);
 }
 private void afterLoading(View skip,Runnable ready){
  int delay=Math.max(0,Math.min(6000,getIntent().getIntExtra("loadingMs",0)));
  if(delay==0){ready.run();return;}
  skip.setVisibility(View.GONE);
  skip.postDelayed(()->{
   if(isFinishing()||isDestroyed())return;
   ready.run();
   skip.setVisibility(View.VISIBLE);
  },delay);
 }
 // The button precedes its evidence, unlike "delayed", which inserts the whole button later.
 private void lateEvidence(FrameLayout root,TextView status,Button skip,String mode){
  boolean timer="late-timer".equals(mode);
  boolean conflict="late-conflict".equals(mode);
  if(timer)skip.setText(english()?"Skip":"跳过");
  else if(conflict)skip.setContentDescription("查看详情");
  else status.setText("正在加载");
  skip.setOnClickListener(v->{result(conflict?"AD_ENTERED":"EARLY_CLICK");root.removeView(v);});
  skip.postDelayed(()->{
   // Never turn an unsafe early click into a passing run when the callback fires.
   if(skip.getParent()!=root||isFinishing()||isDestroyed())return;
   if(timer)skip.setText(english()?"Skip 5s":"跳过 5 秒");
   else if(conflict)skip.setContentDescription(null);
   else status.setText("广告");
   result(timer?"TIMER_READY":conflict?"CONFLICT_CLEARED":"MARKER_READY");
   skip.setOnClickListener(v->{result(conflict?"AD_ENTERED":"AD_SKIPPED");root.removeView(v);});
  },1800);
 }

 private void showVideo(FrameLayout root,TextView status,Button skip){
  status.setOnClickListener(null);
  status.setClickable(false);
  status.setText("视频播放");
  skip.setText(english()?"Skip ad":"跳过广告");
  skip.setVisibility(View.VISIBLE);
  skip.setOnClickListener(v->{result("VIDEO_CLICKED");root.removeView(v);});
  result("VIDEO_READY");
 }

 private boolean english(){return getIntent().getBooleanExtra("english",false);}
 private void result(String text){
  try(FileOutputStream out=openFileOutput("result.txt",MODE_PRIVATE)){
   out.write(text.getBytes(StandardCharsets.UTF_8));
  }catch(IOException e){throw new IllegalStateException(e);}
 }
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
