package com.kongye.fixture;
import android.app.Activity;import android.os.Bundle;import android.webkit.WebView;
public class ComicBrowserActivity extends Activity {
 public void onCreate(Bundle b){super.onCreate(b);WebView web=new WebView(this);web.getSettings().setJavaScriptEnabled(true);setContentView(web);web.loadDataWithBaseURL("file:///android_asset/","<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head><body style='margin:0;background:#ddd'><button style='font-size:20px' onclick=\"document.getElementById('page').src=document.getElementById('page').src.includes('en-fixture')?'ja-020.jpg':'en-fixture.jpg'\">下一页 / Previous</button><img id='page' style='width:100%' src='en-fixture.jpg'><img style='width:100%' src='ja-020.jpg'></body></html>","text/html","UTF-8",null);}
}
