package com.kongye.floatball;
public class AdSkipCheck {
    private static boolean confirmed(String text,String description,String id,boolean marker) {
        return AdSkipPolicy.evidence(text,description,id,marker)==AdSkipPolicy.Evidence.CONFIRMED;
    }
    public static void main(String[] args){
        String welcome="com.taobao.tao.welcome.Welcome";
        check(AdSkipPolicy.taobaoEntry("com.taobao.taobao",welcome),"Taobao launcher");
        check(!AdSkipPolicy.taobaoEntry("other",welcome),"no other package");
        check(!AdSkipPolicy.taobaoEntry("com.taobao.taobao","com.taobao.video.Player"),"no other activity");
        check(AdSkipPolicy.canInspectHome(80,true,false,false),"brief home feed");
        check(AdSkipPolicy.canInspectHome(1350,true,true,false),"changed launch content");
        check(!AdSkipPolicy.canInspectHome(80,false,false,false),"wrong window");
        check(!AdSkipPolicy.canInspectHome(80,true,false,true),"no existing candidate");
        check(!AdSkipPolicy.canInspectHome(600,true,false,false),"do not start late");
        check(!AdSkipPolicy.canInspectHome(1800,true,true,false),"bounded wait");
        check(!AdSkipPolicy.replacementInTime(1800,false),"no late first observation");
        check(AdSkipPolicy.replacementInTime(2120,true),"allow one recheck");
        check(!AdSkipPolicy.replacementInTime(2200,true),"hard stop even if moving");
        check(AdSkipPolicy.evidence("跳过",null,null,true)==AdSkipPolicy.Evidence.PENDING,"waiting for timer");
        check(AdSkipPolicy.evidence("跳过 5 秒",null,null,false)==AdSkipPolicy.Evidence.PENDING,"waiting for marker");
        check(AdSkipPolicy.evidence("跳过","查看详情",null,true)==AdSkipPolicy.Evidence.CONFLICT,"never wait for a conflicting action");
        check(AdSkipPolicy.evidence("跳过 5 秒",null,"login_skip",true)==AdSkipPolicy.Evidence.CONFLICT,"unsafe resource");
        check(AdSkipPolicy.evidence("跳过 0 秒",null,null,true)==AdSkipPolicy.Evidence.CONFLICT,"expired");
        for(String s:new String[]{"跳过","跳过广告","跳过 5 秒","5s 跳过","Skip ad","SKIP (3)","跳过（3秒）"})check(AdSkipPolicy.label(s),s);
        for(String s:new String[]{"跳过登录","不跳过","关闭","立即下载","Skip tutorial","Skip purchase",null,"跳过广告并领取奖励"})check(!AdSkipPolicy.label(s),s);
        check(AdSkipPolicy.corner(850,60,1020,120,1080,2400),"corner");
        check(!AdSkipPolicy.corner(0,60,300,100,1080,2400),"left");
        check(!AdSkipPolicy.corner(850,1600,1020,1700,1080,2400),"bottom");
        check(!AdSkipPolicy.corner(540,0,1080,800,1080,2400),"oversized ancestor");
        check(AdSkipPolicy.within(9999,0)&&!AdSkipPolicy.within(10000,0)&&!AdSkipPolicy.within(0,1),"bounded window");
        check(!confirmed("跳过",null,"login_skip",true),"bare skip is insufficient");
        check(confirmed("跳过",null,"tt_splash_skip_btn",false),"explicit ad skip id");
        check(confirmed(null,"Skip ad",null,false),"accessible description");
        check(confirmed("跳过 5 秒",null,null,true),"independent countdown with ad marker");
        check(!confirmed("跳过 5 秒",null,null,false),"timer alone is insufficient");
        check(!confirmed("跳过 99 秒",null,null,true),"non-ad timer");
        check(!confirmed("跳过广告","查看详情","ad_skip",true),"conflicting description");
        check(!confirmed("去购买","跳过广告",null,true),"conflicting text");
        check(!confirmed("跳过 5 秒","跳过 3 秒","ad_skip",true),"conflicting timer");
        check(!confirmed("跳过广告",null,"login_ad_skip",true),"conflicting id");
        check(!confirmed("跳过",null,"com.ad_skip:id/download_skip",true),"resource boundaries");
        check(!confirmed("跳过 0 秒",null,"ad_skip",true),"expired timer");
        check(!AdSkipPolicy.identity("跳过",null,"ad_skip_1").equals(AdSkipPolicy.identity("跳过",null,"ad_skip_2")),"distinct resource names");
        for(String s:new String[]{"登录领红包","签到","活动推广","隐私政策","请求权限","用户协议","Sign in"})
            check(AdSkipPolicy.blocked(s),s);
        check(!AdSkipPolicy.corner(600,50,1040,180,1080,2400),"large clickable banner");
        check(AdSkipPolicy.identity("跳过 5 秒",null,"ad_skip").equals(AdSkipPolicy.identity("跳过 4 秒",null,"ad_skip")),"countdown remains same control");
        check(!AdSkipPolicy.identity("跳过 5 秒",null,"ad_skip").equals(AdSkipPolicy.identity("查看详情",null,"ad_skip")),"changed action is a different control");
        System.out.println("Ad skip positive/negative/time/geometry/countdown checks passed");
    }
    private static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
}
