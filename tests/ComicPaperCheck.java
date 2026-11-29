package com.kongye.floatball;
import java.util.*;
import java.util.function.IntBinaryOperator;
public class ComicPaperCheck {
    public static void main(String[] args){
        for(int color:new int[]{0xFFF8EDCD,0xFFB8B8B8,0xFFE5EFFF,0xFF202C36}){
            boolean light=ComicPaperColor.luminance(color)>128;
            var sample=ComicPaperColor.sample((x,y)->x>20&&x<26?light?0xFF000000:0xFFFFFFFF:color,0,0,80,80,light);
            check(sample.color()==color&&sample.uniform(),"original paper shade "+Integer.toHexString(color));
            check(ComicPaperColor.ink(color)==(light?0xFF000000:0xFFFFFFFF),"readable ink");
        }
        var mixed=ComicPaperColor.sample((x,y)->x<40?0xFFFFCCA8:0xFFAFDCF8,0,0,80,80,true);
        check(ComicPaperColor.sample((x,y)->x%15==0?0xFFE9DEBE:0xFFF8EDCD,0,0,80,80,true).color()==0xFFF8EDCD,"anti-alias pixels must not darken paper");
        check(!mixed.uniform(),"do not flatten multicolour artwork");
        int cream=0xFFF8EDCD;IntBinaryOperator source=(x,y)->{
            boolean inside=x>=30&&x<170&&y>=30&&y<170;
            if(!inside)return 0xFF555555;
            if(x<34||x>=166||y<34||y>=166)return 0xFF000000;
            return x>=70&&x<80&&y>=65&&y<120?0xFF000000:cream;
        };
        ComicBubbleMap map=new ComicBubbleMap(200,200,source);int id=map.bubble(60,60,95,130);check(id>0,"coloured bubble located");
        var mask=ComicInkMask.spans(source,30,30,170,170,cream,map.spans(id,30,30,170,170));check(!mask.isEmpty(),"letter mask exists");
        for(int[] span:mask)for(int y=span[1];y<span[3];y++)for(int x=span[0];x<span[2];x++){
            check(x>=36&&x<164&&y>=36&&y<164,"bubble rim preserved");
            check(x>=69&&x<=80&&y>=64&&y<=120,"blank paper outside lettering unchanged");
        }
        for(int y=65;y<120;y++)for(int x=70;x<80;x++){boolean erased=false;for(int[] span:mask)if(x>=span[0]&&x<span[2]&&y>=span[1]&&y<span[3]){erased=true;break;}check(erased,"all source strokes erased");}
        System.out.println("Paper colours, lettering-only mask and bubble-border checks passed");
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
