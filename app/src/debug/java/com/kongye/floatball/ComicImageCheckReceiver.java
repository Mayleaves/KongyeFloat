package com.kongye.floatball;

import android.content.*;
import android.graphics.*;
import android.view.View;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** Headless diagnostics on explicitly supplied local samples. Never opens another application. */
public class ComicImageCheckReceiver extends BroadcastReceiver {
    private static void writeUtf8(java.nio.file.Path path, String text) throws IOException {
        Files.write(path, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    @Override public void onReceive(Context c,Intent intent){
        if("original-checks".equals(intent.getStringExtra("control"))){PendingResult pending=goAsync();new ComicOriginalChecks(c,pending::finish).start();return;}
        if("bubble-render-checks".equals(intent.getStringExtra("control"))){PendingResult pending=goAsync();ComicBubbleRenderChecks.run(c,pending::finish);return;}
        String control=intent.getStringExtra("control");if(control!=null){control(c,intent,control);return;}
        String name=intent.getStringExtra("name"),language=intent.getStringExtra("language");
        if(name==null||!name.matches("[a-z0-9-]+"))return;
        File folder=c.getExternalFilesDir("comic-check");Bitmap image=BitmapFactory.decodeFile(new File(folder,name+".jpg").getPath());if(image==null)return;
        String lang=Set.of("ja","en","ko").contains(language==null?"":language)?language:"auto";
        ComicRecognizer reader=new ComicRecognizer();PendingResult pending=goAsync();
        reader.process(image,lang).addOnCompleteListener(task->{
            if(!task.isSuccessful()){writeFailure(folder,name,task.getException());image.recycle();reader.close();pending.finish();return;}
            ComicRecognizer.Result recognized=task.getResult();
            try{
                ComicFrame frame=ComicFrame.read(recognized.text(),recognized.image(),recognized.language());
                JSONObject report=new JSONObject().put("ocr",recognized.text().getText()).put("detected",recognized.language()).put("width",frame.width).put("height",frame.height);
                JSONArray lines=new JSONArray();for(var raw:recognized.text().getTextBlocks())for(var line:raw.getLines())lines.put(new JSONObject().put("text",line.getText()).put("confidence",line.getConfidence()).put("bounds",String.valueOf(line.getBoundingBox())));report.put("lines",lines);
                if(intent.getBooleanExtra("translate",false)&&Set.of("en","ja","ko").contains(recognized.language())&&!frame.blocks.isEmpty()){
                    var translator=com.google.mlkit.nl.translate.Translation.getClient(new com.google.mlkit.nl.translate.TranslatorOptions.Builder().setSourceLanguage(recognized.language()).setTargetLanguage("zh").build());
                    translator.downloadModelIfNeeded(new com.google.mlkit.common.model.DownloadConditions.Builder().build()).addOnCompleteListener(model->{
                        if(!model.isSuccessful()){writeFailure(folder,name,model.getException());translator.close();pending.finish();return;}
                        ArrayList<com.google.android.gms.tasks.Task<String>> jobs=new ArrayList<>();for(var block:frame.blocks)jobs.add(translator.translate(block.text()));
                        com.google.android.gms.tasks.Tasks.whenAllComplete(jobs).addOnCompleteListener(done->{try{ArrayList<String> translated=new ArrayList<>();for(var job:jobs)translated.add(job.getResult());render(c,folder,name,image,frame,translated,report.put("actualTranslation",true));}catch(Exception error){writeFailure(folder,name,error);}finally{image.recycle();translator.close();pending.finish();}});
                    });
                }else{ArrayList<String> layoutText=new ArrayList<>();for(var block:frame.blocks)layoutText.add("测试译文");render(c,folder,name,image,frame,layoutText,report.put("layoutOnly",true));image.recycle();pending.finish();}
            }catch(Exception error){writeFailure(folder,name,error);image.recycle();pending.finish();}
            finally{if(recognized.image()!=image)recognized.image().recycle();reader.close();}
        });
    }
    private static void writeFailure(File folder,String name,Exception error){try{writeUtf8(new File(folder,name+"-layout.json").toPath(),new JSONObject().put("phase","failed").put("error",String.valueOf(error)).toString(2));}catch(Exception ignored){}}
    private static void render(Context c,File folder,String name,Bitmap image,ComicFrame frame,List<String> translated,JSONObject report)throws Exception{
        JSONArray blocks=new JSONArray();for(var block:frame.blocks)blocks.put(new JSONObject().put("text",block.text()).put("vertical",block.vertical()).put("bounds",block.bounds().toShortString()).put("textBounds",block.textBounds().toShortString()));
        ComicOverlayView view=new ComicOverlayView(c);view.layout(0,0,image.getWidth(),image.getHeight());view.show(frame,translated,new Rect(0,0,image.getWidth(),image.getHeight()));
        Bitmap rendered=image.copy(Bitmap.Config.ARGB_8888,true);view.draw(new Canvas(rendered));try(FileOutputStream out=new FileOutputStream(new File(folder,name+"-layout.png"))){rendered.compress(Bitmap.CompressFormat.PNG,100,out);}rendered.recycle();
        var field=ComicOverlayView.class.getDeclaredField("drawings");field.setAccessible(true);
        report.put("phase","complete").put("count",frame.blocks.size()).put("drawn",((List<?>)field.get(view)).size()).put("blocks",blocks).put("translations",new JSONArray(translated));writeUtf8(new File(folder,name+"-layout.json").toPath(),report.toString(2));
    }
    private static void control(Context c,Intent intent,String command){
        JSONObject report=new JSONObject();try{
            if(command.equals("gesture-preview")){
                var field=MainActivity.class.getDeclaredField("visible");field.setAccessible(true);Object page=((java.lang.ref.WeakReference<?>)field.get(null)).get();if(page==null)throw new IllegalStateException("Main page not visible");
                var open=MainActivity.class.getDeclaredMethod("chooseGestureAction",String.class,String.class);open.setAccessible(true);open.invoke(page,"tap","单击");return;
            }
            if(command.equals("home-tools-preview")){
                if(FloatService.current()!=null){var close=FloatService.class.getDeclaredMethod("closeToolPanels");close.setAccessible(true);close.invoke(FloatService.current());}
                var field=MainActivity.class.getDeclaredField("visible");field.setAccessible(true);Object page=((java.lang.ref.WeakReference<?>)field.get(null)).get();
                if(page==null)throw new IllegalStateException("Main page not visible");var open=MainActivity.class.getDeclaredMethod("manageHomeTools");open.setAccessible(true);open.invoke(page);return;
            }
            if(command.equals("close-tools-preview")&&FloatService.current()!=null){var close=FloatService.class.getDeclaredMethod("closeToolPanels");close.setAccessible(true);close.invoke(FloatService.current());return;}
            if(command.equals("ad-reset-check")){AdSkipController.debugClicks=0;AdSkipController.debugPackage="";AdSkipController.debugLabel="";AdSkipController.debugCandidate="";}
            if(command.equals("layout-checks")){ComicLayoutChecks.render(c);return;}
            if(command.equals("api-checks")){report=ComicApiChecks.run();writeUtf8(new File(c.getExternalFilesDir("comic-check"),"api-checks.json").toPath(),report.toString(2));return;}
            if(command.equals("interaction-checks")){report=ComicInteractionChecks.run(c);writeUtf8(new File(c.getExternalFilesDir("comic-check"),"interaction-checks.json").toPath(),report.toString(2));return;}
            var prefs=Prefs.of(c);var saved=c.getSharedPreferences("comic_qa_saved",Context.MODE_PRIVATE);
            String[] keys={"ad_skip_enabled","app_skip_com.kongye.comicad.fixture","comic_source","comic_engine"};
            if(command.equals("save")){JSONObject before=new JSONObject();for(String key:keys)before.put(key,prefs.contains(key)?prefs.getAll().get(key):JSONObject.NULL);saved.edit().putString("before",before.toString()).commit();}
            if(command.equals("restore")){JSONObject before=new JSONObject(saved.getString("before","{}"));var edit=prefs.edit();for(String key:keys)if(before.has(key)){Object value=before.get(key);if(value==JSONObject.NULL)edit.remove(key);else if(value instanceof Boolean)edit.putBoolean(key,(Boolean)value);else edit.putString(key,value.toString());}edit.commit();saved.edit().clear().apply();if(FloatService.current()!=null)FloatService.current().stopComics();}
            if(command.equals("ad-on")||command.equals("ad-off"))prefs.edit().putBoolean("ad_skip_enabled",command.equals("ad-on")).commit();
            if(command.equals("app-on")||command.equals("app-off"))prefs.edit().putBoolean("app_skip_com.kongye.comicad.fixture",command.equals("app-on")).commit();
            if(command.equals("source-en")||command.equals("source-ja"))prefs.edit().putString("comic_source",command.endsWith("ja")?"ja":"en").putString("comic_engine","offline").commit();
            if(command.equals("source-auto"))prefs.edit().putString("comic_source","auto").commit();
            if(command.equals("stop")&&FloatService.current()!=null)FloatService.current().stopComics();
            if(command.equals("start")&&FloatService.current()!=null)FloatService.current().perform("comic");
            report.put("connected",AssistService.instance!=null).put("running",FloatService.running).put("foreground",AssistService.foregroundPackage);
            report.put("adClicks",AdSkipController.debugClicks).put("adPackage",AdSkipController.debugPackage).put("adLabel",AdSkipController.debugLabel).put("adCandidate",AdSkipController.debugCandidate);
            if(FloatService.current()!=null){var field=FloatService.class.getDeclaredField("comics");field.setAccessible(true);Object session=field.get(FloatService.current());
                if(session!=null){for(String key:new String[]{"active","busy","translating","generation","status","boundPackage","sourceLanguage","language"}){var f=ComicSession.class.getDeclaredField(key);f.setAccessible(true);report.put(key,f.get(session));}
                    for(String key:new String[]{"area","panel"}){var f=ComicSession.class.getDeclaredField(key);f.setAccessible(true);Object value=f.get(session);report.put(key,key.equals("panel")?value!=null:String.valueOf(value));}
                    var blocked=ComicSession.class.getDeclaredField("blocked");blocked.setAccessible(true);report.put("blocked",((java.util.function.BooleanSupplier)blocked.get(session)).getAsBoolean());
                    var f=ComicSession.class.getDeclaredField("overlay");f.setAccessible(true);Object view=f.get(session);if(view!=null){var drawings=ComicOverlayView.class.getDeclaredField("drawings");drawings.setAccessible(true);report.put("drawings",((java.util.List<?>)drawings.get(view)).size());}
                }
            }
        }catch(Exception error){try{report.put("error",error.getClass().getSimpleName());}catch(JSONException ignored){}}
        try{writeUtf8(new File(c.getExternalFilesDir("comic-check"),"control.json").toPath(),report.toString(2));}catch(Exception ignored){}
    }
}
