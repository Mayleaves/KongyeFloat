package com.kongye.floatball;

import android.graphics.Bitmap;
import com.google.android.gms.tasks.*;
import com.google.mlkit.nl.languageid.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.*;

/** OCR scripts first, then identify the selected text locally. No API key is involved. */
final class ComicRecognizer implements AutoCloseable {
    record Result(Text text,String language,Bitmap image){}
    private final Map<String,TextRecognizer> readers=new HashMap<>();
    private LanguageIdentifier identifier;
    private boolean closed;
    private TextRecognizer reader(String code){return readers.computeIfAbsent(code,c->switch(c){
        case "ja"->TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
        case "ko"->TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
        default->TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    });}
    Task<Result> process(Bitmap bitmap,String source){
        if(closed)return Tasks.forException(new IllegalStateException("OCR closed"));
        float scale=Math.min(2.5f,Math.min(1400f/bitmap.getWidth(),2400f/Math.max(bitmap.getWidth(),bitmap.getHeight())));
        Bitmap working=scale>1.15f?Bitmap.createScaledBitmap(bitmap,Math.round(bitmap.getWidth()*scale),Math.round(bitmap.getHeight()*scale),true):bitmap;
        Task<Result> result;try{result=recognize(working,source);}catch(RuntimeException error){if(working!=bitmap)working.recycle();return Tasks.forException(error);}
        result.addOnFailureListener(error->{if(working!=bitmap)working.recycle();});return result;
    }
    private Task<Result> recognize(Bitmap working,String source){
        InputImage image=InputImage.fromBitmap(working,0);
        if(!"auto".equals(source))return reader(source).process(image).continueWith(task->new Result(task.getResult(),source,working));
        String[] codes={"en","ja","ko"};ArrayList<Task<Text>> jobs=new ArrayList<>();for(String code:codes)jobs.add(reader(code).process(image));
        return Tasks.whenAllComplete(jobs).continueWithTask(done->{
            if(closed)return Tasks.forException(new java.util.concurrent.CancellationException());
            String[] values=new String[3];for(int i=0;i<3;i++)values[i]=jobs.get(i).isSuccessful()?jobs.get(i).getResult().getText():"";
            int selected=ComicLanguagePolicy.choose(values);
            if(!jobs.get(selected).isSuccessful()){selected=-1;for(int i=0;i<3;i++)if(jobs.get(i).isSuccessful()){selected=i;break;}}
            if(selected<0)return Tasks.forException(new IllegalStateException("OCR failed"));
            Text text=jobs.get(selected).getResult();String script=ComicLanguagePolicy.script(text.getText());
            if(script.equals("ja")||script.equals("ko"))return Tasks.forResult(new Result(text,script,working));
            if(text.getText().isBlank())return Tasks.forResult(new Result(text,"",working));
            if(identifier==null)identifier=LanguageIdentification.getClient(new LanguageIdentificationOptions.Builder().setConfidenceThreshold(.3f).build());
            return identifier.identifyLanguage(text.getText()).continueWith(task->{
                String code=task.isSuccessful()?task.getResult():"und";
                if(!Set.of("en","ja","ko","zh").contains(code))code="en".equals(script)?"en":"";
                return new Result(text,code,working);
            });
        });
    }
    @Override public void close(){closed=true;for(TextRecognizer reader:readers.values())reader.close();readers.clear();if(identifier!=null){identifier.close();identifier=null;}}
}
