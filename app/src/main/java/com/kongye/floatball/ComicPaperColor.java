package com.kongye.floatball;

import java.util.function.IntBinaryOperator;

/** Estimate the dominant paper shade without averaging lettering into the background. */
final class ComicPaperColor {
    static boolean light(int color){int r=(color>>16)&255,g=(color>>8)&255,b=color&255;return Math.min(r,Math.min(g,b))>=150&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=105;}
    static int luminance(int color){return (((color>>16)&255)*299+((color>>8)&255)*587+(color&255)*114)/1000;}
    static int ink(int background){return luminance(background)<128?0xFFFFFFFF:0xFF000000;}
    record Sample(int color,boolean uniform){}
    static Sample sample(IntBinaryOperator pixel,int l,int t,int r,int b,boolean light){
        int[] bins=new int[4096];int eligible=0,best=0;
        int dx=Math.max(1,(r-l)/40),dy=Math.max(1,(b-t)/40);
        for(int y=t;y<b;y+=dy)for(int x=l;x<r;x+=dx){int p=pixel.applyAsInt(x,y);if(light?!light(p):luminance(p)>105)continue;int bucket=((p>>12)&0xF00)|((p>>8)&0xF0)|((p>>4)&15);if(++bins[bucket]>bins[best])best=bucket;eligible++;}
        if(eligible<4)return new Sample(light?0xFFFFFFFF:0xFF000000,false);
        int cr=((best>>8)&15)*16+8,cg=((best>>4)&15)*16+8,cb=(best&15)*16+8;int[] reds=new int[256],greens=new int[256],blues=new int[256];int count=0;
        for(int y=t;y<b;y+=dy)for(int x=l;x<r;x+=dx){int p=pixel.applyAsInt(x,y),red=(p>>16)&255,green=(p>>8)&255,blue=p&255;if(light?!light(p):luminance(p)>105)continue;if(Math.max(Math.abs(red-cr),Math.max(Math.abs(green-cg),Math.abs(blue-cb)))>22)continue;reds[red]++;greens[green]++;blues[blue]++;count++;}
        return new Sample(0xFF000000|(median(reds,count)<<16)|(median(greens,count)<<8)|median(blues,count),count>=eligible*.65f);
    }
    private static int median(int[] values,int count){int seen=0;for(int i=0;i<values.length;i++){seen+=values[i];if(seen>count/2)return i;}return 0;}
}
