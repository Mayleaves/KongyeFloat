package com.kongye.floatball;
import java.util.*;
import java.util.function.IntBinaryOperator;
public class ComicRegionCheck {
    public static void main(String[] args){
        check(ComicRegionPolicy.near(new int[]{10,10,80,25},new int[]{12,30,78,45},15,false),"adjacent dialogue lines join");
        check(!ComicRegionPolicy.near(new int[]{10,10,80,25},new int[]{12,90,78,105},15,false),"separate bubbles never join through white background");
        check(!ComicRegionPolicy.near(new int[]{10,10,80,25},new int[]{150,12,220,27},15,false),"separate columns");
        IntBinaryOperator image=(x,y)->x>=60&&x<100&&y>=30&&y<110||x>=130&&x<137&&y>=45&&y<75?0xFF000000:0xFFFFFFFF;
        var letters=List.of(new int[]{129,44,138,76});var safe=ComicRegionPolicy.spans(image,45,20,160,120,134,0xFFFFFFFF,letters);
        var mask=ComicInkMask.spans(image,45,20,160,120,0xFFFFFFFF,safe,letters);check(!mask.isEmpty(),"text ink detected");
        for(int[] row:mask)check(row[0]>=128,"dark character artwork is never erased");
        int[] inner=ComicBubbleMap.innerBounds(safe);check(inner!=null&&inner[0]>100,"text rectangle must not bridge across character artwork");
        var complete=ComicInkMask.spans(image,45,20,160,120,0xFFFFFFFF,List.of(),letters);
        for(int y=45;y<75;y++)for(int x=130;x<137;x++){
            boolean erased=false;for(int[] row:complete)if(x>=row[0]&&x<row[2]&&y>=row[1]&&y<row[3]){erased=true;break;}
            check(erased,"off-centre source glyph is fully erased");
        }
        for(int[] row:complete)check(row[0]>=128,"glyph-only mask keeps neighbouring artwork");
        System.out.println("Separate bubbles, glyph-only erasure and artwork protection checks passed");
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
