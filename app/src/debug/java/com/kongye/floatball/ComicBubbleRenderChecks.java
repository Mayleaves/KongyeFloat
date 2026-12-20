package com.kongye.floatball;

import android.content.Context;
import android.graphics.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

/** OCR-to-render check on synthetic speech bubbles; no external or private image is used. */
final class ComicBubbleRenderChecks {
    static void run(Context c,Runnable finished){
        Bitmap source=Bitmap.createBitmap(1000,900,Bitmap.Config.ARGB_8888),rim=Bitmap.createBitmap(1000,900,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(source),border=new Canvas(rim);canvas.drawColor(0xFF788B87);Paint paint=new Paint(3);
        int[] colors={0xFFF8EDCD,0xFFB8B8B8,0xFF202C36,0xFFE5EFFF};
        for(int i=0;i<4;i++){
            int x=i%2*500,y=i/2*440;Path shape=new Path();shape.addRoundRect(new RectF(x+45,y+50,x+455,y+340),80,80,Path.Direction.CW);
            Path tail=new Path();tail.moveTo(x+340,y+310);tail.lineTo(x+430,y+390);tail.lineTo(x+380,y+300);tail.close();shape.op(tail,Path.Op.UNION);
            paint.setStyle(Paint.Style.FILL);paint.setColor(colors[i]);canvas.drawPath(shape,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(4);paint.setColor(Color.BLACK);canvas.drawPath(shape,paint);paint.setColor(Color.WHITE);border.drawPath(shape,paint);
            paint.setStyle(Paint.Style.FILL);paint.setColor(ComicPaperColor.ink(colors[i]));paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));paint.setTextSize(32);paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("HELLO FRIEND",x+250,y+175,paint);canvas.drawText("WHERE ARE YOU?",x+250,y+230,paint);
        }
        TextRecognizer reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        reader.process(InputImage.fromBitmap(source,0)).addOnCompleteListener(task->{
            Bitmap rendered=null;JSONObject report=new JSONObject();
            try{
                if(!task.isSuccessful())throw new IllegalStateException("OCR failed");ComicFrame frame=ComicFrame.read(task.getResult(),source,"en");
                Set<Integer> found=new HashSet<>();ArrayList<String> text=new ArrayList<>();JSONArray details=new JSONArray();for(var block:frame.blocks){found.add(block.background());details.put(new JSONObject().put("color",Integer.toHexString(block.background())).put("bounds",block.bounds().toShortString()));text.add(block.text().contains("HELLO")&&block.text().contains("WHERE")?"你好，朋友。\n你去哪儿？":block.text().contains("HELLO")?"你好，朋友。":"你去哪儿？");}
                report.put("ocr",task.getResult().getText()).put("details",details);
                rendered=source.copy(Bitmap.Config.ARGB_8888,true);ComicOverlayView view=new ComicOverlayView(c);view.layout(0,0,1000,900);view.show(frame,text,new Rect(0,0,1000,900));view.draw(new Canvas(rendered));
                File folder=c.getExternalFilesDir("comic-check");try(FileOutputStream out=new FileOutputStream(new File(folder,"bubble-before.png"))){source.compress(Bitmap.CompressFormat.PNG,100,out);}try(FileOutputStream out=new FileOutputStream(new File(folder,"bubble-after.png"))){rendered.compress(Bitmap.CompressFormat.PNG,100,out);}
                for(int color:colors)if(!found.contains(color))throw new IllegalStateException("missing bubble colour "+Integer.toHexString(color));
                int checked=0;for(int y=0;y<900;y++)for(int x=0;x<1000;x++)if(Color.alpha(rim.getPixel(x,y))>0){checked++;if(source.getPixel(x,y)!=rendered.getPixel(x,y))throw new IllegalStateException("bubble outline changed at "+x+","+y);}
                report.put("phase","complete").put("blocks",frame.blocks.size()).put("matchedColours",found.size()).put("unchangedOutlinePixels",checked);
            }catch(Throwable error){try{report.put("phase","failed").put("error",error.toString());}catch(Exception ignored){}}
            finally{try{Files.write(new File(c.getExternalFilesDir("comic-check"),"bubble-render-checks.json").toPath(),report.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}catch(Exception ignored){}if(rendered!=null)rendered.recycle();source.recycle();rim.recycle();reader.close();finished.run();}
        });
    }
}
