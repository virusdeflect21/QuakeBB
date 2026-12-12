/*
 * QuakeBB: WinQuake intermission/finale graphics and center text.
 * Original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;

public final class QOverlay {
    private final QGfx gfx;
    private final QGfx.Pic complete, inter, finale, colon, slash;
    private final QGfx.Pic[] digits=new QGfx.Pic[10];
    public QOverlay(QGfx gfx,QGfx.Read source) throws IOException {
        this.gfx=gfx;
        complete=gfx.diskPic(source,"gfx/complete.lmp");
        inter=gfx.diskPic(source,"gfx/inter.lmp");
        finale=gfx.diskPic(source,"gfx/finale.lmp");
        colon=gfx.wadPic("num_colon");
        slash=gfx.wadPic("num_slash");
        for(int i=0;i<10;i++) digits[i]=gfx.wadPic("num_"+i);
    }
    public void showIntermission(int[] rgb,int w,int h,int elapsed,int secrets,int totalSecrets,
                                  int kills,int totalKills) {
        int x=(w-320)>>1;
        gfx.pic(rgb,w,h,x+64,24,complete,false);
        gfx.pic(rgb,w,h,x,56,inter,true);
        number(rgb,w,h,x+160,64,elapsed/60);
        int seconds=Math.max(0,elapsed)%60;
        gfx.pic(rgb,w,h,x+234,64,colon,true);
        gfx.pic(rgb,w,h,x+246,64,digits[seconds/10],true);
        gfx.pic(rgb,w,h,x+266,64,digits[seconds%10],true);
        number(rgb,w,h,x+160,104,secrets);
        gfx.pic(rgb,w,h,x+232,104,slash,true);
        number(rgb,w,h,x+240,104,totalSecrets);
        number(rgb,w,h,x+160,144,kills);
        gfx.pic(rgb,w,h,x+232,144,slash,true);
        number(rgb,w,h,x+240,144,totalKills);
    }
    private void number(int[] rgb,int w,int h,int x,int y,int n) {
        n=Math.max(0,n)%1000;
        if(n>=100) gfx.pic(rgb,w,h,x,y,digits[n/100],true);
        if(n>=10)gfx.pic(rgb,w,h,x+24,y,digits[(n/10)%10],true);
        gfx.pic(rgb,w,h,x+48,y,digits[n%10],true);
    }
    public void showFinale(int[] rgb,int w,int h) {gfx.pic(rgb,w,h,(w-finale.width)>>1,16,finale,true);}
    public void center(int[] rgb,int w,int h,String text,int remaining) {
        if(text==null||text.length()==0||remaining<0)return;
        int lines=1;
        for(int i=0;i<text.length();i++)if(text.charAt(i)=='\n')lines++;
        int y=lines<=4?(int)(0.35f*h):48;
        int start=0;
        while(start<text.length() && y<h) {
            int end=text.indexOf('\n',start);
            if(end<0)end=text.length();
            int length=Math.min(40,end-start);
            int x=(w-length*8)>>1;
            for(int i=0;i<length;i++) {
                gfx.glyph(rgb,w,h,x+8*i,y,text.charAt(start+i));
                if(remaining--==0)return;
            }
            start=end+1;y+=8;
        }
    }
}
