package com.kongye.floatball;

import android.graphics.*;
import com.google.mlkit.vision.text.Text;
import java.util.*;

final class ComicFrame {
    record Block(String text,Rect bounds,boolean vertical,float font,int background,Path clip,Rect textBounds) {}
    final int width,height;
    final List<Block> blocks;
    final String key;
    ComicFrame(int w,int h,List<Block> blocks){width=w;height=h;this.blocks=List.copyOf(blocks);StringBuilder k=new StringBuilder();for(Block b:blocks)k.append(b.text().length()).append(':').append(b.text()).append('|');key=k.toString();}
    private record Source(String text,Rect box,boolean vertical,float font,int bubble,List<int[]> letters){}
    static ComicFrame read(Text text,Bitmap image,String language){
        ArrayList<Block> result=new ArrayList<>();ArrayList<Source> sources=new ArrayList<>();
        ComicBubbleMap paper=new ComicBubbleMap(image.getWidth(),image.getHeight(),image::getPixel);
        for(Text.TextBlock raw:text.getTextBlocks()){
            int tall=0;for(Text.Line line:raw.getLines()){Rect box=visible(line.getBoundingBox(),image);if(box!=null&&box.height()>box.width()*1.25f)tall++;}
            boolean vertical=!language.equals("en")&&tall>0&&tall*2>=raw.getLines().size();
            for(Text.Line line:raw.getLines()){
                Rect lineBox=visible(line.getBoundingBox(),image);if(lineBox==null||line.getText().isBlank()||line.getConfidence()<.25f)continue;
                ArrayList<Text.Element> elements=new ArrayList<>(line.getElements());ArrayList<Text.Element> chunk=new ArrayList<>();Rect previous=null;
                float font=Math.max(4,vertical?lineBox.width():lineBox.height());
                for(Text.Element element:elements){Rect box=visible(element.getBoundingBox(),image);if(box==null)continue;
                    int gap=previous==null?0:vertical?box.top-previous.bottom:box.left-previous.right;
                    if(gap>font*1.8f&&!chunk.isEmpty()){addSource(sources,chunk,vertical,font,paper,image);chunk.clear();}
                    chunk.add(element);previous=box;
                }
                if(!chunk.isEmpty())addSource(sources,chunk,vertical,font,paper,image);
            }
        }
        int[] parent=new int[sources.size()];for(int i=0;i<parent.length;i++)parent[i]=i;
        for(int i=0;i<sources.size();i++)for(int j=0;j<i;j++){
            Source a=sources.get(i),b=sources.get(j);
            if(a.vertical()==b.vertical()&&a.bubble()==b.bubble()&&ComicRegionPolicy.near(coords(a.box()),coords(b.box()),Math.max(a.font(),b.font()),a.vertical()))parent[root(parent,i)]=root(parent,j);
        }
        LinkedHashMap<Integer,ArrayList<Source>> groups=new LinkedHashMap<>();for(int i=0;i<sources.size();i++)groups.computeIfAbsent(root(parent,i),k->new ArrayList<>()).add(sources.get(i));
        for(var group:groups.values()){
            if(result.size()>=80)break;boolean vertical=group.get(0).vertical();
            group.sort((a,b)->vertical?Integer.compare(b.box().right,a.box().right):Integer.compare(a.box().top,b.box().top));
            Rect original=new Rect();StringJoiner joined=new StringJoiner(vertical?"":" ");float font=0;ArrayList<int[]> letters=new ArrayList<>();
            for(Source source:group){original.union(source.box());joined.add(source.text());font=Math.max(font,source.font());letters.addAll(source.letters());}
            Rect region = padded(original, image, Math.max(4, Math.round(font * .65f)));
            if (region == null) continue;
            boolean light=paperShare(image,region,true)>.40f,dark=paperShare(image,region,false)>.40f;if(!light&&!dark)continue;
            var shade=ComicPaperColor.sample(image::getPixel,region.left,region.top,region.right,region.bottom,light);if(!shade.uniform())continue;
            var safe=ComicRegionPolicy.spans(image::getPixel,region.left,region.top,region.right,region.bottom,original.centerX(),shade.color(),letters);
            int[] inner=ComicBubbleMap.innerBounds(safe);if(inner==null)continue;
            Rect textBounds=new Rect(inner[0],inner[1]+1,inner[2],inner[3]-1);if(textBounds.width()<font*.75f||textBounds.height()<font*.75f)continue;
            // Placement uses continuous paper, but every recognized glyph must be erased even when
            // it lies off the bubble's centre line. The OCR boxes, not the placement rectangle,
            // bound this mask, so intervening character artwork is never filled wholesale.
            var ink=ComicInkMask.spans(image::getPixel,region.left,region.top,region.right,region.bottom,shade.color(),List.of(),letters);if(ink.isEmpty())continue;
            Path clip=new Path();for(int[] span:ink)clip.addRect(span[0],span[1],span[2],span[3],Path.Direction.CW);
            result.add(new Block(joined.toString(),region,vertical,font,shade.color(),clip,textBounds));
        }
        result.sort(Comparator.comparingInt((Block block)->block.bounds().top).thenComparing(Comparator.comparingInt((Block block)->block.bounds().right).reversed()));
        return new ComicFrame(image.getWidth(),image.getHeight(),result);
    }
    private static int root(int[] parent,int at){while(parent[at]!=at){parent[at]=parent[parent[at]];at=parent[at];}return at;}
    private static int[] coords(Rect r){return new int[]{r.left,r.top,r.right,r.bottom};}
    private static void addSource(List<Source> sources,List<Text.Element> elements,boolean vertical,float font,ComicBubbleMap paper,Bitmap image){
        Rect box=new Rect();StringJoiner value=new StringJoiner(vertical?"":" ");ArrayList<int[]> letters=new ArrayList<>();
        for(Text.Element element:elements){Rect rect=visible(element.getBoundingBox(),image);if(rect==null)continue;box.union(rect);value.add(element.getText());
            addLetter(letters, rect, image);
            for (Text.Symbol symbol : element.getSymbols()) addLetter(letters, symbol.getBoundingBox(), image);
        }
        if(box.isEmpty()||letters.isEmpty()||value.toString().codePoints().noneMatch(Character::isLetter))return;
        sources.add(new Source(value.toString(),box,vertical,font,paper.bubble(box.left,box.top,box.right,box.bottom),letters));
    }
    private static Rect visible(Rect box, Bitmap image) {
        if (box == null || box.isEmpty()) return null;
        if (box.left >= 0 && box.top >= 0 && box.right <= image.getWidth() && box.bottom <= image.getHeight()) return box;
        return CaptureBounds.clip(box, image.getWidth(), image.getHeight(), 1);
    }

    // An OCR box outside the image must not acquire pixels merely by adding padding.
    static Rect padded(Rect source, Bitmap image, int pad) {
        Rect box = visible(source, image);
        if (box == null) return null;
        return new Rect(Math.max(0, box.left - pad), Math.max(0, box.top - pad),
                box.right + Math.min(pad, image.getWidth() - box.right),
                box.bottom + Math.min(pad, image.getHeight() - box.bottom));
    }

    private static void addLetter(List<int[]> letters, Rect source, Bitmap image) {
        Rect r = visible(source, image);
        if (r == null) return;
        int pad = Math.max(2, Math.min(8, Math.round(Math.min(r.width(), r.height()) * .30f)));
        letters.add(coords(padded(r, image, pad)));
    }
    private static float paperShare(Bitmap image,Rect box,boolean light){int count=0,total=0;for(int y=box.top;y<box.bottom;y+=2)for(int x=box.left;x<box.right;x+=2){int p=image.getPixel(x,y);total++;if(light?ComicPaperColor.light(p):ComicPaperColor.luminance(p)<105)count++;}return count/(float)Math.max(1,total);}
    static int[] fingerprint(Bitmap bitmap){int[] pixels=new int[40*60];int i=0;for(int y=0;y<60;y++)for(int x=0;x<40;x++)pixels[i++]=bitmap.getPixel(Math.min(bitmap.getWidth()-1,(x*2+1)*bitmap.getWidth()/80),Math.min(bitmap.getHeight()-1,(y*2+1)*bitmap.getHeight()/120));return pixels;}
    static boolean similar(int[] a,int[] b){if(a==null||b==null||a.length!=b.length)return false;int changed=0;for(int i=0;i<a.length;i++){int d=Math.abs(Color.red(a[i])-Color.red(b[i]))+Math.abs(Color.green(a[i])-Color.green(b[i]))+Math.abs(Color.blue(a[i])-Color.blue(b[i]));if(d>60&&++changed>18)return false;}return true;}
}
