/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/sv_user.c: SV_ReadClientMove, SV_ClientThink and SV_SetIdealPitch.
 * Entvars word offsets from progdefs.q1 (v6 CRC 5927). QuakeC handles jumping,
 * impulses, etc. The server physics step integrates velocity after this code.
 */
public final class QMovement {
    private static final int PLAYER=1, MOVETYPE=8, ORIGIN=10, VEL=16, ANGLES=19,
        PUNCH=25, MINZ=35, HEALTH=48, VIEWZ=64, BUTTON0=65, BUTTON2=67,
        IMPULSE=68, FIXANGLE=69, VANGLE=70, IDEALPITCH=73, FLAGS=76,
        TELEPORT=80, WATER=83, MOVEDIR=96;
    private static final int ONGROUND=512, WATERJUMP=2048, WALK=3, NOCLIP=8;
    public float maxSpeed=320, accelerate=10, friction=4, edgeFriction=2,
                 stopSpeed=100, idealPitchScale=0.8f;
    private final QAxes axes=new QAxes();
    private final float[] heights=new float[6];
    private float vx,vy,vz;

    private void friction(QGame g,float dt) {
        float speed=(float)Math.sqrt(vx*vx+vy*vy);
        if (speed==0) return;
        float x=g.get(PLAYER,ORIGIN)+vx/speed*16;
        float y=g.get(PLAYER,ORIGIN+1)+vy/speed*16;
        float z=g.get(PLAYER,ORIGIN+2)+g.get(PLAYER,MINZ);
        QTrace tr=g.trace(x,y,z,x,y,z-34,1,PLAYER);
        float mu=tr.fraction==1 ? friction*edgeFriction : friction;
        float control=speed<stopSpeed ? stopSpeed : speed;
        float reduced=speed-dt*control*mu;
        float scale=reduced>0 ? reduced/speed : 0;
        vx*=scale; vy*=scale; vz*=scale;
    }

    private void waterMove(float dt,float forward,float side,float up) {
        float x=axes.fx*forward+axes.rx*side;
        float y=axes.fy*forward+axes.ry*side;
        float z=axes.fz*forward+axes.rz*side;
        z += (forward==0 && side==0 && up==0) ? -60 : up;
        float wish=QAxes.length(x,y,z);
        if (wish>maxSpeed) {
            float k=maxSpeed/wish;
            x*=k; y*=k; z*=k;
            wish=maxSpeed;
        }
        wish*=0.7f;
        float speed=QAxes.length(vx,vy,vz), reduced=0;
        if (speed!=0) {
            reduced=speed-dt*speed*friction;
            if (reduced<0) reduced=0;
            float scale=reduced/speed;
            vx*=scale; vy*=scale; vz*=scale;
        }
        if (wish<=reduced) return;
        float add=accelerate*wish*dt;
        if (add>wish-reduced) add=wish-reduced;
        float k=1/QAxes.length(x,y,z);
        vx+=add*(x*k); vy+=add*(y*k); vz+=add*(z*k);
    }

    private void airMove(QGame g,float dt,int type,int flags,float forward,float side,float up) {
        if (g.time<g.get(PLAYER,TELEPORT) && forward<0) forward=0;
        float x=axes.fx*forward+axes.rx*side;
        float y=axes.fy*forward+axes.ry*side;
        float z=type==WALK ? 0 : up;
        float wish=QAxes.length(x,y,z);
        float k=wish==0 ? 0 : 1/wish;
        float dx=x*k, dy=y*k, dz=z*k;
        if (wish>maxSpeed) {
            k=maxSpeed/wish;
            x*=k; y*=k; z*=k;
            wish=maxSpeed;
        }
        if (type==NOCLIP) { vx=x; vy=y; vz=z; return; }
        float target, add;
        if ((flags&ONGROUND)!=0) {
            friction(g,dt);
            target=wish;
            add=accelerate*dt*wish;
        } else {
            // Original SV_AirAccelerate caps projected speed at 30, not
            // acceleration. Do not "correct" this: it changes strafe physics.
            target=QAxes.length(x,y,z);
            if (target==0) return;
            k=1/target;
            dx=x*k; dy=y*k; dz=z*k;
            if (target>30) target=30;
            add=accelerate*wish*dt;
        }
        float remaining=target-(vx*dx+vy*dy+vz*dz);
        if (remaining<=0) return;
        if (add>remaining) add=remaining;
        vx+=add*dx; vy+=add*dy; vz+=add*dz;
    }

    public void think(QGame g,float dt,float forward,float side,float up,
                      float yaw,float pitch,int buttons,int impulse) {
        // Simulate the local network usercmd's byte/short quantization.
        forward=(short)(int)forward; side=(short)(int)side; up=(short)(int)up;
        boolean forced=g.get(PLAYER,FIXANGLE)!=0;
        if (!forced) {
            g.set(PLAYER,VANGLE,QInput.serverAngle(pitch));
            g.set(PLAYER,VANGLE+1,QInput.serverAngle(yaw));
            g.set(PLAYER,VANGLE+2,0);
        }
        g.set(PLAYER,BUTTON0,buttons&1);
        g.set(PLAYER,BUTTON2,(buttons>>1)&1);
        if ((impulse&255)!=0) g.set(PLAYER,IMPULSE,impulse&255);
        int type=(int)g.get(PLAYER,MOVETYPE);
        if (type==0) return;
        int flags=(int)g.get(PLAYER,FLAGS);
        float px=g.get(PLAYER,PUNCH), py=g.get(PLAYER,PUNCH+1), pz=g.get(PLAYER,PUNCH+2);
        float len=QAxes.length(px,py,pz);
        if (len!=0) {
            float k=1/len;
            len-=10*dt;
            if (len<0) len=0;
            px=px*k*len; py=py*k*len; pz=pz*k*len;
            g.set(PLAYER,PUNCH,px); g.set(PLAYER,PUNCH+1,py); g.set(PLAYER,PUNCH+2,pz);
        }
        if (g.get(PLAYER,HEALTH)<=0) return;
        vx=g.get(PLAYER,VEL); vy=g.get(PLAYER,VEL+1); vz=g.get(PLAYER,VEL+2);
        float p=g.get(PLAYER,ANGLES), y=g.get(PLAYER,ANGLES+1);
        axes.set(p,y,g.get(PLAYER,ANGLES+2));
        float r=axes.calcRoll(vx,vy,vz)*4;
        g.set(PLAYER,ANGLES+2,r);
        if (!forced) {
            p=-(g.get(PLAYER,VANGLE)+px)/3;
            y=g.get(PLAYER,VANGLE+1)+py;
            g.set(PLAYER,ANGLES,p);
            g.set(PLAYER,ANGLES+1,y);
        }
        if ((flags&WATERJUMP)!=0) {
            if (g.time>g.get(PLAYER,TELEPORT) || g.get(PLAYER,WATER)==0) {
                g.set(PLAYER,FLAGS,flags&~WATERJUMP);
                g.set(PLAYER,TELEPORT,0);
            }
            vx=g.get(PLAYER,MOVEDIR); vy=g.get(PLAYER,MOVEDIR+1);
        } else if (g.get(PLAYER,WATER)>=2 && type!=NOCLIP) {
            axes.set(g.get(PLAYER,VANGLE),g.get(PLAYER,VANGLE+1),g.get(PLAYER,VANGLE+2));
            waterMove(dt,forward,side,up);
        } else {
            axes.set(p,y,r);
            airMove(g,dt,type,flags,forward,side,up);
        }
        g.set(PLAYER,VEL,vx); g.set(PLAYER,VEL+1,vy); g.set(PLAYER,VEL+2,vz);
    }

    public void idealPitch(QGame g) {
        if (((int)g.get(PLAYER,FLAGS)&ONGROUND)==0) return;
        float a=(float)(g.get(PLAYER,ANGLES+1)*QAxes.RAD);
        float sin=(float)Math.sin(a), cos=(float)Math.cos(a);
        float z=g.get(PLAYER,ORIGIN+2)+g.get(PLAYER,VIEWZ);
        for (int i=0;i<6;i++) {
            float x=g.get(PLAYER,ORIGIN)+cos*(i+3)*12;
            float y=g.get(PLAYER,ORIGIN+1)+sin*(i+3)*12;
            QTrace tr=g.trace(x,y,z,x,y,z-160,1,PLAYER);
            if (tr.allsolid || tr.fraction==1) return;
            heights[i]=z+tr.fraction*(-160);
        }
        int dir=0, steps=0;
        for (int i=1;i<6;i++) {
            // WinQuake uses integer step/dir (including truncation toward 0).
            int step=(int)(heights[i]-heights[i-1]);
            if (step==0) continue;
            if (dir!=0 && step!=dir) return;
            steps++; dir=step;
        }
        if (dir==0 || steps>=2) g.set(PLAYER,IDEALPITCH,-dir*idealPitchScale);
    }
}
