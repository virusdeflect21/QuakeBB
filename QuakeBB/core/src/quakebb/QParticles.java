/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/r_part.c. Fixed storage and intrusive integer lists preserve draw
 * order, the engine's free list, and its 2048-particle budget. The software
 * renderer owns depth testing; this class never draws fake overlay pixels.
 */
final class QParticles {
    private static final int MAX=2048;
    private static final int FIRE=1, EXPLODE=2, EXPLODE2=3, BLOB=4, BLOB2=5, GRAV=6;
    private static final int[] RAMP1={111,109,107,105,103,101,99,97};
    private static final int[] RAMP2={111,110,109,108,107,106,104,102};
    private static final int[] RAMP3={109,107,6,5,4,3};
    private final float[] x=new float[MAX], y=new float[MAX], z=new float[MAX];
    private final float[] vx=new float[MAX], vy=new float[MAX], vz=new float[MAX];
    private final float[] die=new float[MAX], ramp=new float[MAX];
    private final float[] avelocity=new float[162*3];
    private final short[] next=new short[MAX];
    private final byte[] kind=new byte[MAX], color=new byte[MAX];
    private int free,head,seed,tracer;
    int active;
    float now;

    QParticles() { reset(); }
    void reset() {
        free=0; head=-1; active=tracer=0;
        for (int i=0;i<MAX;i++) next[i]=(short)(i+1);
        next[MAX-1]=-1;
        seed=1; now=1; avelocity[0]=0;
    }
    /** Win32 CRT rand sequence, isolated so effect culling cannot alter AI. */
    int rand() { seed=seed*214013+2531011; return (seed>>>16)&32767; }

    private int allocate() {
        int p=free;
        free=next[p];
        next[p]=(short)head;
        head=p;
        vx[p]=vy[p]=vz[p]=ramp[p]=0;
        active++;
        return p;
    }

    void puff(float ox,float oy,float oz,float dx,float dy,float dz,int c,int n) {
        if (n==1024) { explosion(ox,oy,oz,3,0,0); return; }
        for (int i=0;i<n && free>=0;i++) {
            int p=allocate();
            die[p]=now+.1f*(rand()%5);
            color[p]=(byte)((c&~7)+(rand()&7));
            kind[p]=GRAV;
            x[p]=ox+((rand()&15)-8); vx[p]=dx*15;
            y[p]=oy+((rand()&15)-8); vy[p]=dy*15;
            z[p]=oz+((rand()&15)-8); vz[p]=dz*15;
        }
    }

    void explosion(float ox,float oy,float oz,int type,int start,int length) {
        int n=type==12 ? 512 : 1024;
        for (int i=0;i<n && free>=0;i++) {
            int p=allocate();
            if (type==12) {
                die[p]=now+.3f;
                color[p]=(byte)(start+(length>0 ? i%length : 0));
                kind[p]=BLOB;
            } else if (type==4) {
                die[p]=now+1+(rand()&8)*.05f;
                kind[p]=(byte)((i&1)==1 ? BLOB : BLOB2);
                color[p]=(byte)(((i&1)==1 ? 66 : 150)+rand()%6);
            } else {
                die[p]=now+5; color[p]=(byte)RAMP1[0]; ramp[p]=rand()&3;
                kind[p]=(byte)((i&1)==1 ? EXPLODE : EXPLODE2);
            }
            x[p]=ox+((rand()&31)-16); vx[p]=(rand()&511)-256;
            y[p]=oy+((rand()&31)-16); vy[p]=(rand()&511)-256;
            z[p]=oz+((rand()&31)-16); vz[p]=(rand()&511)-256;
        }
    }

    void splash(float ox,float oy,float oz,boolean lava) {
        int step=lava ? 1 : 4;
        for (int i=-16;i<16;i+=step) for (int j=-16;j<16;j+=step)
        for (int k=lava ? 0 : -24;k<(lava ? 1 : 32);k+=4) {
            if (free<0) return;
            int p=allocate();
            kind[p]=GRAV;
            float dx=j*8,dy=i*8,dz=k*8;
            if (lava) {
                die[p]=now+2+(rand()&31)*.02f;
                color[p]=(byte)(224+(rand()&7));
                dx+=rand()&7; dy+=rand()&7; dz=256;
                x[p]=ox+dx; y[p]=oy+dy; z[p]=oz+(rand()&63);
            } else {
                die[p]=now+.2f+(rand()&7)*.02f;
                color[p]=(byte)(7+(rand()&7));
                x[p]=ox+i+(rand()&3); y[p]=oy+j+(rand()&3); z[p]=oz+k+(rand()&3);
            }
            float len=QAxes.length(dx,dy,dz);
            float speed=50+(rand()&63);
            if (len>0) { vx[p]=dx/len*speed; vy[p]=dy/len*speed; vz[p]=dz/len*speed; }
        }
    }

    void field(float ox,float oy,float oz) {
        if (avelocity[0]==0) for (int i=0;i<avelocity.length;i++)
            avelocity[i]=(rand()&255)*.01f;
        float[] normals=AliasModel.NORMALS;
        for (int i=0;i<avelocity.length && free>=0;i+=3) {
            float h=now*avelocity[i], v=now*avelocity[i+1];
            float cp=(float)Math.cos(v);
            int p=allocate();
            die[p]=now+.01f; color[p]=111; kind[p]=EXPLODE;
            x[p]=ox+normals[i]*64+cp*(float)Math.cos(h)*16;
            y[p]=oy+normals[i+1]*64+cp*(float)Math.sin(h)*16;
            z[p]=oz+normals[i+2]*64-(float)Math.sin(v)*16;
        }
    }

    void trail(float ox,float oy,float oz,float ex,float ey,float ez,int type) {
        float dx=ex-ox,dy=ey-oy,dz=ez-oz,len=QAxes.length(dx,dy,dz);
        if (len==0) return;
        dx/=len; dy/=len; dz/=len;
        int step=type<128 ? 3 : 1;
        type&=127;
        while (len>0 && free>=0) {
            len-=step;
            int p=allocate();
            die[p]=now+2;
            if (type==3 || type==5) {
                die[p]=now+.5f;
                kind[p]=0;
                color[p]=(byte)((type==3 ? 52 : 230)+((tracer&4)<<1));
                tracer++;
                x[p]=ox; y[p]=oy; z[p]=oz;
                float scale=(tracer&1)!=0 ? 30 : -30;
                vx[p]=scale*dy; vy[p]=-scale*dx;
            } else if (type==6) {
                color[p]=(byte)(152+(rand()&3));
                kind[p]=0; die[p]=now+.3f;
                x[p]=ox+((rand()&15)-8);
                y[p]=oy+((rand()&15)-8);
                z[p]=oz+((rand()&15)-8);
            } else {
                if (type<2) {
                    ramp[p]=(rand()&3)+type*2;
                    color[p]=(byte)RAMP3[(int)ramp[p]]; kind[p]=FIRE;
                } else {
                    kind[p]=GRAV; color[p]=(byte)(67+(rand()&3));
                    if (type==4) len-=3;
                }
                x[p]=ox+rand()%6-3; y[p]=oy+rand()%6-3; z[p]=oz+rand()%6-3;
            }
            // Original R_RocketTrail advances by one unit, not 'step'.
            ox+=dx; oy+=dy; oz+=dz;
        }
    }

    void draw(SoftwareRenderer r,float dt,float gravity) {
        float grav=dt*gravity*.05f, dvel=4*dt;
        int prev=-1,p=head;
        while (p!=-1) {
            int following=next[p];
            if (die[p]<now) {
                if (prev==-1) head=following;
                else next[prev]=(short)following;
                next[p]=(short)free;
                free=p; active--;
            } else {
                prev=p;
                r.particle(x[p],y[p],z[p],color[p]&255);
                x[p]+=vx[p]*dt; y[p]+=vy[p]*dt; z[p]+=vz[p]*dt;
                switch (kind[p]) {
                    case FIRE:
                        ramp[p]+=dt*5;
                        if (ramp[p]>=6) die[p]=-1;
                        else color[p]=(byte)RAMP3[(int)ramp[p]];
                        vz[p]+=grav;
                        break;
                    case EXPLODE:
                        ramp[p]+=dt*10;
                        if (ramp[p]>=8) die[p]=-1;
                        else color[p]=(byte)RAMP1[(int)ramp[p]];
                        // fall through: identical acceleration for blobs
                    case BLOB:
                        vx[p]+=vx[p]*dvel; vy[p]+=vy[p]*dvel; vz[p]+=vz[p]*dvel;
                        vz[p]-=grav;
                        break;
                    case EXPLODE2:
                        ramp[p]+=dt*15;
                        if (ramp[p]>=8) die[p]=-1;
                        else color[p]=(byte)RAMP2[(int)ramp[p]];
                        vx[p]-=vx[p]*dt; vy[p]-=vy[p]*dt; vz[p]-=vz[p]*dt;
                        vz[p]-=grav;
                        break;
                    case BLOB2:
                        vx[p]-=vx[p]*dvel; vy[p]-=vy[p]*dvel;
                        vz[p]-=grav;
                        break;
                    case GRAV: vz[p]-=grav; break;
                }
            }
            p=following;
        }
        now+=dt;
    }
}
