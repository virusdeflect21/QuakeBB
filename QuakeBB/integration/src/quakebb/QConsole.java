/*
 * QuakeBB console drawing and line input, based on WinQuake/console.c and keys.c.
 * Original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;

public final class QConsole implements QCommands.Log {
    private static final int WIDTH=38, ROWS=64, HISTORY=16, LINE=255;
    private final QGfx gfx;
    private final QGfx.Pic background;
    private final char[] rows=new char[ROWS*WIDTH];
    private final StringBuffer edit=new StringBuffer(64);
    private final String[] history=new String[HISTORY];
    private int row, columns, count=1, next, recall, scroll;
    private boolean cr;
    public QConsole(QGfx gfx,QGfx.Read read) throws IOException {
        this.gfx=gfx; background=gfx.diskPic(read,"gfx/conback.lmp");
    }
    public void print(String message) {
        int i=0, mask=0, n=message.length();
        if(n>0&&(message.charAt(0)==1||message.charAt(0)==2)) { i++;mask=128; }
        while(i<n) {
            char ch=message.charAt(i);
            if(ch=='\r') {cr=true; i++; continue;}
            if(cr) {
                for(int col=0;col<WIDTH;col++) rows[row*WIDTH+col]=0;
                columns=0;
                cr=false;
            }
            if(ch=='\n') { linefeed(); i++; continue; }
            if(ch=='\t') ch=' ';
            if(ch>' ' && (i==0 || message.charAt(i-1)<=' ')) {
                int len=1;
                while(len<WIDTH && i+len<n && message.charAt(i+len)>' ') len++;
                if(len<WIDTH && columns+len>WIDTH) linefeed();
            }
            if(columns==WIDTH) linefeed();
            rows[row*WIDTH+columns++]=(char)(ch|mask);
            i++;
        }
    }
    private void linefeed() {
        row=(row+1)%ROWS;
        for(int i=0;i<WIDTH;i++) rows[row*WIDTH+i]=0;
        if(count<ROWS) count++;
        columns=0;
        if(scroll>0&&scroll<count-1) scroll++;
    }
    public void key(int key,QCommands commands) {
        if(key==13) {
            String cmd=edit.toString(); print("]"+cmd+"\n");
            if(cmd.length()>0) {
                commands.append(cmd+"\n");
                history[next++%HISTORY]=cmd;
            }
            recall=next; edit.setLength(0); scroll=0;
        } else if(key==127||key==148) {
            if(edit.length()>0) edit.setLength(edit.length()-1);
        } else if(key==128||key==129) {
            if(key==128 && recall>Math.max(0,next-HISTORY)) recall--;
            else if(key==129 && recall<next) recall++;
            edit.setLength(0);
            if(recall<next) edit.append(history[recall%HISTORY]);
        } else if(key==150) scroll=Math.min(count-1,scroll+2);
        else if(key==149) scroll=Math.max(0,scroll-2);
        else if(key>=32&&key<127&&edit.length()<LINE) edit.append((char)key);
    }
    public void draw(int[] rgb,int w,int h,int height,long now) {
        if(height<=0)return;
        int x=(w-320)>>1;
        gfx.pic(rgb,w,h,x,height-background.height,background,false);
        int focus=(row-scroll+ROWS)%ROWS,y=height-24;
        for(int i=0;y>=0 && i<count-scroll;i++,y-=8) {
            int at=((focus-i+ROWS)%ROWS)*WIDTH;
            for(int col=0;col<WIDTH;col++) {
                int ch=rows[at+col]; if(ch!=0) gfx.glyph(rgb,w,h,x+8+col*8,y,ch);
            }
        }
        y=height-16;
        int window=Math.min(edit.length(),WIDTH-2),start=edit.length()-window;
        if(start==0) gfx.glyph(rgb,w,h,x+8,y,']');
        for(int i=0;i<window;i++) gfx.glyph(rgb,w,h,x+16+i*8,y,edit.charAt(start+i));
        gfx.glyph(rgb,w,h,x+16+window*8,y,10+(int)((now/250)&1));
    }
}
