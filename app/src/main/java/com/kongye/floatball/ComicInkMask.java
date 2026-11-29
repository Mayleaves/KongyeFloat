package com.kongye.floatball;

import java.util.*;
import java.util.function.IntBinaryOperator;

/** Erase letter strokes only, keeping a safety rim inside the original bubble outline. */
final class ComicInkMask {
    static List<int[]> spans(IntBinaryOperator pixel,int l,int t,int r,int b,int paper,List<int[]> bubble){
        return spans(pixel,l,t,r,b,paper,bubble,List.of());
    }
    static List<int[]> spans(IntBinaryOperator pixel,int l,int t,int r,int b,int paper,List<int[]> bubble,List<int[]> letters){
        ArrayList<int[]> result=new ArrayList<>();if(r<=l||b<=t)return result;
        int h=b-t;int[] left=new int[h],right=new int[h];Arrays.fill(left,r);Arrays.fill(right,l);
        if(bubble.isEmpty()){Arrays.fill(left,l);Arrays.fill(right,r);}
        else for(int[] row:bubble)for(int y=Math.max(t,row[1]);y<Math.min(b,row[3]);y++){left[y-t]=row[0];right[y-t]=row[2];}
        boolean dark=ComicPaperColor.luminance(paper)<128;
        BitSet[] permitted=new BitSet[h];
        for(int[] box:letters)for(int y=Math.max(t,box[1]);y<Math.min(b,box[3]);y++){
            int from=Math.max(l,box[0])-l,to=Math.min(r,box[2])-l;if(to<=from)continue;
            if(permitted[y-t]==null)permitted[y-t]=new BitSet(r-l);permitted[y-t].set(from,to);
        }
        for(int y=t+2;y<b-2;y++){
            int safeL=l,safeR=r;
            for(int yy=y-2;yy<=y+2;yy++){safeL=Math.max(safeL,left[yy-t]+2);safeR=Math.min(safeR,right[yy-t]-2);}
            int start=-1;
            for(int x=safeL;x<=safeR;x++){
                boolean letter=x<safeR&&(letters.isEmpty()||permitted[y-t]!=null&&permitted[y-t].get(x-l))&&(dark?ComicPaperColor.luminance(pixel.applyAsInt(x,y))-ComicPaperColor.luminance(paper)>12:ComicPaperColor.luminance(paper)-ComicPaperColor.luminance(pixel.applyAsInt(x,y))>12);
                if(letter&&start<0)start=x;
                if(!letter&&start>=0){result.add(new int[]{Math.max(safeL,start-1),y-1,Math.min(safeR,x+1),y+2});start=-1;}
            }
        }
        return result;
    }
}
