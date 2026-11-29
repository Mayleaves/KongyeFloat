package com.kongye.floatball;

import java.util.*;
import java.util.function.IntBinaryOperator;

/** Local paper around OCR letters; never take a row's envelope across intervening artwork. */
final class ComicRegionPolicy {
    static boolean near(int[] a,int[] b,float font,boolean vertical){
        float overlap=vertical?Math.min(a[3],b[3])-Math.max(a[1],b[1]):Math.min(a[2],b[2])-Math.max(a[0],b[0]);
        float size=vertical?Math.min(a[3]-a[1],b[3]-b[1]):Math.min(a[2]-a[0],b[2]-b[0]);
        float gap=vertical?Math.max(0,Math.max(a[0],b[0])-Math.min(a[2],b[2])):Math.max(0,Math.max(a[1],b[1])-Math.min(a[3],b[3]));
        return overlap>=size*.30f&&gap<=font*1.25f;
    }
    static List<int[]> spans(IntBinaryOperator pixels,int l,int t,int r,int b,int anchor,int paper,List<int[]> letters){
        ArrayList<int[]> rows=new ArrayList<>();anchor=Math.max(l,Math.min(r-1,anchor));
        for(int y=t;y<b;y++){
            if(!safe(pixels,anchor,y,paper,letters))continue;
            int left=anchor,right=anchor+1;
            while(left>l&&safe(pixels,left-1,y,paper,letters))left--;
            while(right<r&&safe(pixels,right,y,paper,letters))right++;
            if(right-left>4)rows.add(new int[]{left+2,y,right-2,y+1});
        }
        return rows;
    }
    private static boolean safe(IntBinaryOperator pixels,int x,int y,int paper,List<int[]> letters){
        int p=pixels.applyAsInt(x,y);if(Math.max(Math.abs(((p>>16)&255)-((paper>>16)&255)),Math.max(Math.abs(((p>>8)&255)-((paper>>8)&255)),Math.abs((p&255)-(paper&255))))<=24)return true;
        for(int[] box:letters)if(x>=box[0]&&x<box[2]&&y>=box[1]&&y<box[3])return true;
        return false;
    }
}
