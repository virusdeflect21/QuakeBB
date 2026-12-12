/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/**
 * pr_cmds.c Write* / cl_parse.c: dispatch single-player protocol 15 effects.
 * Do not run arbitrary platform commands from PAK bytes.
 */
final class QMessages {
    final QGame q;
    private final int[] n=new int[4];
    private final float[] values=new float[4*10];
    QMessages(QGame game){q=game;}
    void reset(){for(int i=0;i<4;i++)n[i]=0;}
    void center(String s){q.center=s;q.centerTime=q.time;}
    void command(String text){
        String s=text.trim();
        if("bf".equals(s))q.bonusTime=q.time;
        else if("restart".equals(s)){q.restart=true;q.nextMap=q.mapName;}
        else q.events.print("ignored local command: "+text);
    }
    void write(int channel,int op,int word){
        if(channel<0||channel>3)throw new RuntimeException("message destination");
        int k=channel*10,offset=n[channel]++;
        float v=op==59?word:QuakeVM.val(word);
        if(op==56)v=((short)(v*8))*.125f;
        if(op==57)v=((byte)(((int)v)*256/360))*(360f/256);
        values[k+offset]=v;
        int svc=(int)values[k];
        if(svc==23){
            if(offset<1)return;
            int type=(int)values[k+1];
            boolean beam=type==5||type==6||type==9||type==13;
            int wanted=beam?9:type==12?7:5;
            if(n[channel]<wanted)return;
            if(beam)q.events.tempEntity(type,(int)values[k+2],values[k+3],values[k+4],values[k+5],
                                       values[k+6],values[k+7],values[k+8],0,0);
            else q.events.tempEntity(type,0,values[k+2],values[k+3],values[k+4],0,0,0,
                         type==12?(int)values[k+5]:0,type==12?(int)values[k+6]:0);
        }else if(svc==30)q.intermission=1;
        else if(svc==31||svc==34||svc==26||svc==8||svc==9){
            if(offset==0)return;
            String s=q.vm.string(word);
            if(svc==8)q.events.print(s);
            else if(svc==9)command(s);
            else{if(svc==31)q.intermission=2;if(svc==34)q.intermission=3;center(s);}
        }else if(svc==32){
            if(offset<2)return;
            q.musicTrack=(int)values[k+1];
        }else if(svc==10){
            if(offset<3)return;
            q.vector(1,70,values[k+1],values[k+2],values[k+3]);q.fixView=true;
        }else if(svc==33)q.intermission=4;
        else if(svc!=27&&svc!=28&&svc!=1)q.events.print("unknown QuakeC svc "+svc);
        // Killed-monster and found-secret totals come from the original globals.
        n[channel]=0;
    }
}

