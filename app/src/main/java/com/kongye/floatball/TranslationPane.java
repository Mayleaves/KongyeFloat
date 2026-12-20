package com.kongye.floatball;
import android.content.*;import android.os.*;import android.view.*;import android.widget.*;
import com.google.mlkit.nl.languageid.*;import com.google.mlkit.nl.translate.*;
import java.util.*;

/** Compact local translation. Language controls transcribed from references/v127/2.svg. */
final class TranslationPane extends LinearLayout implements AutoCloseable {
 private final String[] codes=new String[]{"en","zh","ja","ko"};
 private static final String AUTO_LANGUAGE="自动检测语言";
 private static final List<String> names=List.of("英文","中文","日文","韩文");
 private final TextView from,to,status;private final EditText input,output;private final android.os.Handler main=new Handler(Looper.getMainLooper());
 private OverlayPicker picker;private boolean initialAuto=true,targetChosen,retryModels;private String phase="idle",lastFailure="";private String source="auto",target="zh",detected="";private int generation;private boolean closed;private Translator translator;private LanguageIdentifier identifier;private final java.util.function.Consumer<String> copy;
 TranslationPane(Context c,String text,java.util.function.Consumer<String> copy){super(c);this.copy=copy;setOrientation(VERTICAL);LinearLayout row=Ui.row(c);row.setGravity(Gravity.CENTER_VERTICAL);from=Ui.centeredText(c,AUTO_LANGUAGE,14,Ui.INK,true);to=Ui.centeredText(c,"中文",14,Ui.INK,true);row.addView(languageChip(from,"翻译源语言",()->choose(true)),new LayoutParams(0,Ui.dp(c,64),1));FrameLayout exchange=new FrameLayout(c);exchange.setContentDescription("交换翻译语言");exchange.setBackground(Ui.ripple(c,Ui.dark?Ui.PALE:0xFFE6EFE4,14));exchange.addView(Ui.icon(c,"translation_swap",Ui.GREEN,24),new FrameLayout.LayoutParams(Ui.dp(c,24),Ui.dp(c,24),Gravity.CENTER));exchange.setOnClickListener(v->swap());row.addView(exchange,new LayoutParams(Ui.dp(c,38),Ui.dp(c,28)));row.addView(languageChip(to,"翻译目标语言",()->choose(false)),new LayoutParams(0,Ui.dp(c,64),1));addView(row);input=multiline(c,"输入或编辑原文","翻译原文");input.setText(text);
 addView(textSection(c,"原文",input,false),new LayoutParams(-1,0,1));Ui.gap(this,10);
 output=multiline(c,"翻译结果将显示在这里","翻译结果");
 addView(textSection(c,"译文",output,true),new LayoutParams(-1,0,1.15f));Ui.gap(this,8);status=Ui.text(c,"正在自动检测语言…",12,Ui.MUTED,false);status.setContentDescription("翻译状态");addView(status);Ui.gap(this,8);LinearLayout actions=Ui.row(c);addAction(actions,"translate","翻译",this::run);addAction(actions,"copy","复制",()->copy.accept(output.getText().toString()));addView(actions);post(this::run);}
 /** These two fields wrap independently; other single-line fields keep their existing behaviour. */
 private EditText multiline(Context c,String hint,String description){
  EditText field=Ui.field(c,hint);field.setContentDescription(description);
  field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
  field.setSingleLine(false);field.setHorizontallyScrolling(false);field.setGravity(Gravity.TOP|Gravity.START);
  field.setMinHeight(0);field.setMinimumHeight(0);field.setMinLines(1);field.setBackground(null);
  Ui.pad(field,0,0,0,0);field.setLineSpacing(Ui.dp(c,3),1);field.setVerticalScrollBarEnabled(true);
  field.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
  return field;
 }
 private LinearLayout textSection(Context c,String title,EditText field,boolean translated){
  LinearLayout card=new LinearLayout(c){
   @Override public boolean dispatchTouchEvent(MotionEvent event){
    // Leave taps, selection handles and accessibility clicks to the platform EditText.
    boolean handled=super.dispatchTouchEvent(event);
    if(event.getActionMasked()==MotionEvent.ACTION_DOWN && handled && event.getY()>=field.getTop()
       && event.getY()<field.getBottom() && event.getX()>=field.getLeft() && event.getX()<field.getRight()){
     requestDisallowInterceptTouchEvent(true);
    }
    return handled;
   }
  };
  card.setOrientation(VERTICAL);card.setContentDescription(title+"区域");Ui.pad(card,12,10,12,10);
  android.graphics.drawable.GradientDrawable background=Ui.bg(translated?Ui.PALE:Ui.SURFACE,16,c);background.setStroke(Math.max(1,Ui.dp(c,.7f)),Ui.LINE);card.setBackground(background);
  LinearLayout heading=Ui.row(c);if(translated){View accent=new View(c);accent.setBackground(Ui.bg(Ui.GREEN,2,c));LayoutParams at=new LayoutParams(Ui.dp(c,3),Ui.dp(c,12));at.rightMargin=Ui.dp(c,6);heading.addView(accent,at);}
  heading.addView(Ui.text(c,title,12,translated?Ui.GREEN:Ui.MUTED,true));card.addView(heading);Ui.gap(card,6);
  card.addView(field,new LayoutParams(-1,0,1));return card;
 }
 static LinearLayout languageChip(TextView text,String label,Runnable click){
  Context context=text.getContext();
  LinearLayout button=Ui.row(context);
  button.setGravity(Gravity.CENTER);
  button.setContentDescription(label);
  button.setBackground(Ui.ripple(context,0,14));
  text.setSingleLine();
  text.setMaxLines(1);
  button.addView(text);
  LayoutParams at=new LayoutParams(Ui.dp(context,12),Ui.dp(context,12));
  at.leftMargin=Ui.dp(context,6);
  button.addView(Ui.icon(context,"down_chevron",Ui.MUTED,12),at);
  button.setOnClickListener(v->click.run());
  return button;
 }
 static String[] languageOptions(boolean source){
  ArrayList<String> options=new ArrayList<>(names);
  if(source)options.add(0,AUTO_LANGUAGE);
  return options.toArray(new String[0]);
 }
 private void addAction(LinearLayout row,String icon,String text,Runnable run){LayoutParams p=new LayoutParams(0,Ui.dp(getContext(),40),1);p.setMargins(Ui.dp(getContext(),3),0,Ui.dp(getContext(),3),0);row.addView(Ui.action(getContext(),icon,text,text,run),p);}
 private String name(String code){int i=Arrays.asList(codes).indexOf(code);return code.equals("auto")?AUTO_LANGUAGE:i<0?code:names.get(i);}
 private void labels(){from.setText(name(source));Ui.textSize(from,14);to.setText(name(target));}
 private void choose(boolean first){if(picker!=null)picker.close();picker=new OverlayPicker(getContext(),first?"源语言":"目标语言");int selected=first?(source.equals("auto")?0:Arrays.asList(codes).indexOf(source)+1):Arrays.asList(codes).indexOf(target);picker.choices(languageOptions(first),selected,i->{if(first)source=i==0?"auto":codes[i-1];else{target=codes[i];targetChosen=true;}initialAuto=false;labels();run();});}
 private void swap(){initialAuto=false;targetChosen=true;String actual=source.equals("auto")?detected:source;if(!Arrays.asList(codes).contains(actual)){status.setText("请先选择源语言");return;}String old=target;target=actual;source=old;if(!output.getText().toString().isBlank()){String before=input.getText().toString();input.setText(output.getText());output.setText(before);}labels();run();}
 private void stopClients(){if(translator!=null){translator.close();translator=null;}if(identifier!=null){identifier.close();identifier=null;}}
 private boolean valid(int token){return !closed&&generation==token;}
 private void failed(int token,String message,Exception error){if(!valid(token))return;retryModels=phase.equals("models");phase="failed";lastFailure=error==null?"timeout":error.getClass().getSimpleName()+(error instanceof com.google.mlkit.common.MlKitException?":"+((com.google.mlkit.common.MlKitException)error).getErrorCode():"");main.removeCallbacksAndMessages(null);status.setText(message);++generation;stopClients();}
 private void run(){
  if(closed)return;retryModels|=phase.equals("models");int token=++generation;main.removeCallbacksAndMessages(null);stopClients();lastFailure="";String text=input.getText().toString().trim();
  if(text.isEmpty()){phase="idle";status.setText("请输入原文");return;}output.setText("");
  if(!source.equals("auto")){translate(source,text,token);return;}
  phase="detecting";status.setText("正在自动检测语言…");
  Runnable fallback=()->detected(TranslationPolicy.scriptLanguage(text),text,token);
  main.postDelayed(()->{if(valid(token)&&phase.equals("detecting"))fallback.run();},4000);
  try{identifier=LanguageIdentification.getClient(new LanguageIdentificationOptions.Builder().setConfidenceThreshold(.2f).build());
   identifier.identifyLanguage(text).addOnSuccessListener(code->{if(!valid(token)||!phase.equals("detecting"))return;String language=TranslateLanguage.fromLanguageTag(code);detected(Arrays.asList(codes).contains(language)?language:TranslationPolicy.scriptLanguage(text),text,token);})
    .addOnFailureListener(e->{if(valid(token)&&phase.equals("detecting"))fallback.run();});
  }catch(RuntimeException e){fallback.run();}
 }
 private void detected(String language,String text,int token){
  if(!valid(token)||!phase.equals("detecting"))return;main.removeCallbacksAndMessages(null);
  if(language==null||language.isEmpty()){phase="idle";status.setText("未能可靠识别，请手动选择源语言");return;}
  detected=language;if(initialAuto&&!targetChosen&&language.equals(target)){target=language.equals("zh")?"en":"zh";to.setText(name(target));}
  initialAuto=false;from.setText("自动检测语言");if(identifier!=null){identifier.close();identifier=null;}translate(language,text,token);
 }
 private com.google.mlkit.common.model.DownloadConditions downloadConditions(){
  // Some OEM download providers keep explicit Wi-Fi-only jobs queued even on Wi-Fi.
  // On an active Wi-Fi network no additional transport filter is necessary.
  android.net.ConnectivityManager network=getContext().getSystemService(android.net.ConnectivityManager.class);
  android.net.NetworkCapabilities caps=network==null?null:network.getNetworkCapabilities(network.getActiveNetwork());
  com.google.mlkit.common.model.DownloadConditions.Builder conditions=new com.google.mlkit.common.model.DownloadConditions.Builder();
  if(caps==null||!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))conditions.requireWifi();
  return conditions.build();
 }
 private void translate(String language,String text,int token){
  if(!valid(token))return;detected=language;if(language.equals(target)){output.setText(text);phase="complete";status.setText("翻译完成");main.removeCallbacksAndMessages(null);return;}
  phase="models";status.setText("正在准备翻译模型…");
  main.postDelayed(()->{if(valid(token)&&phase.equals("models"))failed(token,"翻译模型下载超时，请确认网络可访问模型服务后重试",null);},45000);
  try{
   Translator client=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(language).setTargetLanguage(target).build());translator=client;
   com.google.mlkit.common.model.RemoteModelManager manager=com.google.mlkit.common.model.RemoteModelManager.getInstance();
   boolean resetMissing=retryModels;retryModels=false;java.util.ArrayList<com.google.android.gms.tasks.Task<?>> checks=new java.util.ArrayList<>();
   for(String code:new String[]{language,target})if(!code.equals("en")){TranslateRemoteModel model=new TranslateRemoteModel.Builder(code).build();checks.add(manager.isModelDownloaded(model).continueWithTask(task->{if(!valid(token))throw new java.util.concurrent.CancellationException();if(!task.isSuccessful())throw task.getException();if(task.getResult())return com.google.android.gms.tasks.Tasks.forResult(true);if(resetMissing)return manager.deleteDownloadedModel(model).continueWith(done->{if(!done.isSuccessful())throw done.getException();return false;});return com.google.android.gms.tasks.Tasks.forResult(false);}));}
   com.google.android.gms.tasks.Tasks.whenAllSuccess(checks).continueWithTask(prepared->{if(!valid(token))throw new java.util.concurrent.CancellationException();if(!prepared.isSuccessful())throw prepared.getException();if(prepared.getResult().contains(Boolean.FALSE))status.setText("首次使用，正在下载翻译模型（需要 Wi-Fi）…");return client.downloadModelIfNeeded(downloadConditions());})
    .addOnSuccessListener(unused->{if(!valid(token))return;main.removeCallbacksAndMessages(null);phase="translating";status.setText("正在翻译…");
     main.postDelayed(()->{if(valid(token))failed(token,"翻译超时，请重试",null);},20000);
     client.translate(text).addOnSuccessListener(result->{if(valid(token)){output.setText(result);phase="complete";status.setText("翻译完成");main.removeCallbacksAndMessages(null);}})
      .addOnFailureListener(error->failed(token,"翻译失败，请重新翻译",error)).addOnCompleteListener(task->{client.close();if(translator==client)translator=null;});
    }).addOnFailureListener(error->failed(token,"翻译模型下载失败，请检查 Wi-Fi 和模型服务连接后重试",error));
  }catch(RuntimeException error){failed(token,"翻译初始化失败，请重试",error);}
 }
 @Override public void close(){closed=true;if(picker!=null)picker.close();generation++;main.removeCallbacksAndMessages(null);stopClients();}
 @Override protected void onDetachedFromWindow(){close();super.onDetachedFromWindow();}
}
