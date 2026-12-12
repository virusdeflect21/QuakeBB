/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/view.c: V_CalcRefdef with default viewsize 100, default idle
 * scale, pitch drift and client damage kick. No replay or camera path.
 * The original owner of entvars dmg_* is SV_WriteClientdataToMessage;
 * here the in-process client consumes them directly once per server tick.
 */
public final class QView {
    public float x,y,z,pitch,yaw,roll,bob,gunX,gunY,gunZ,gunPitch,gunYaw,gunRoll;
    public float hurtFaceSeconds;
    public final QPalette palette=new QPalette();
    private final QAxes axes=new QAxes();
    private float oldZ,driftMove,pitchVelocity,kickRemaining,kickPitch,kickRoll;
    private double time;
    private float lastBonus;
    // CL_ClearState zeroes cl.nodrift: drift is on until manual looking.
    private boolean noDrift,first=true;

    public void reset() {
        time=0; lastBonus=0;
        first=true; noDrift=false;
        oldZ=driftMove=pitchVelocity=kickRemaining=hurtFaceSeconds=0;
        palette.clear();
    }

    static float bob(double time,float vx,float vy) {
        float cycle=(float)(time-(int)(time/.6f)*.6f);
        cycle/=.6f;
        if (cycle<.5f) cycle=(float)(Math.PI*cycle/.5f);
        else cycle=(float)(Math.PI+Math.PI*(cycle-.5f)/.5f);
        float amount=(float)(Math.sqrt(vx*vx+vy*vy)*.02f);
        amount=(float)(amount*.3+amount*.7*Math.sin(cycle));
        return amount>4 ? 4 : amount< -7 ? -7 : amount;
    }

    private void drift(QInput cmd,boolean onground,float ideal,float dt) {
        if (cmd.manualLook) { noDrift=true; pitchVelocity=0; }
        else if (cmd.center) {
            noDrift=false; pitchVelocity=500; driftMove=0;
        }
        if (!onground) { driftMove=pitchVelocity=0; return; }
        if (noDrift) {
            if (Math.abs(cmd.forward)<cmd.forwardSpeed) driftMove=0;
            else driftMove+=dt;
            if (driftMove>.15f && !cmd.manualLook) {
                pitchVelocity=500; noDrift=false; driftMove=0;
            }
            return;
        }
        float delta=ideal-cmd.pitch;
        if (delta==0) { pitchVelocity=0; return; }
        float amount=dt*pitchVelocity;
        pitchVelocity+=dt*500;
        if (amount>Math.abs(delta)) { pitchVelocity=0; cmd.pitch=ideal; }
        else cmd.pitch+=delta>0 ? amount : -amount;
    }

    private static float coord(float x) { return (short)(int)(x*8)*.125f; }

    private void damage(QGame g,float ox,float oy,float oz) {
        int blood=(int)g.get(1,92)&255, armor=(int)g.get(1,93)&255;
        if (blood==0 && armor==0) return;
        int other=g.vm.entities[g.vm.stride+94];
        g.set(1,92,0); g.set(1,93,0);
        float count=(armor+blood)*.5f;
        if (count<10) count=10;
        hurtFaceSeconds=.2f;
        palette.damage(armor,blood,count);
        if (other<0 || other>=g.vm.entities.length/g.vm.stride) return;
        float dx=coord(g.get(other,10)+.5f*(g.get(other,33)+g.get(other,36)))-ox;
        float dy=coord(g.get(other,11)+.5f*(g.get(other,34)+g.get(other,37)))-oy;
        float dz=coord(g.get(other,12)+.5f*(g.get(other,35)+g.get(other,38)))-oz;
        float len=QAxes.length(dx,dy,dz);
        if (len!=0) { dx/=len; dy/=len; dz/=len; }
        kickRoll=count*(dx*axes.rx+dy*axes.ry+dz*axes.rz)*.6f;
        kickPitch=count*(dx*axes.fx+dy*axes.fy+dz*axes.fz)*.6f;
        kickRemaining=.5f;
    }

    /** For new maps, call this with dt=0 immediately after spawning before
     * accepting a player command, so spawn angles take effect on frame one. */
    public void calc(QGame g,QInput cmd,float dt) {
        // CL_LerpPoint uses the latest server clock for local games. This
        // keeps the bob phase in sync on a save reload or a dropped frame.
        time=g.time;
        if (first || g.fixView) {
            cmd.yaw=g.yaw(); cmd.pitch=g.pitch(); cmd.roll=0;
            g.fixView=false;
        }
        boolean ground=((int)g.get(1,76)&512)!=0;
        drift(cmd,ground,(byte)(int)g.get(1,73),dt);
        float vx=(byte)(int)(g.get(1,16)/16)*16;
        float vy=(byte)(int)(g.get(1,17)/16)*16;
        float vz=(byte)(int)(g.get(1,18)/16)*16;
        float ox=coord(g.get(1,10)), oy=coord(g.get(1,11)), oz=coord(g.get(1,12));
        if (first) { oldZ=oz; first=false; }
        float height=(byte)(int)g.get(1,64);
        bob=bob(time,vx,vy);
        x=ox+.03125f; y=oy+.03125f; z=oz+height+bob+.03125f;
        if (z<oz-22) z=oz-22;
        if (z>oz+30) z=oz+30;
        axes.set(-cmd.pitch,cmd.yaw,QInput.serverAngle(g.get(1,21)));
        if (hurtFaceSeconds>0) hurtFaceSeconds-=dt;
        damage(g,ox,oy,oz);
        pitch=cmd.pitch; yaw=cmd.yaw;
        roll=cmd.roll+axes.calcRoll(vx,vy,vz);
        if (kickRemaining>0) {
            roll+=kickRemaining*2*kickRoll;
            pitch+=kickRemaining*2*kickPitch;
            kickRemaining-=dt;
        }
        if (g.get(1,48)<=0) roll=80;
        axes.set(cmd.pitch,cmd.yaw,0);
        gunX=ox+axes.fx*bob*.4f; gunY=oy+axes.fy*bob*.4f;
        gunZ=oz+height+axes.fz*bob*.4f+bob+2;
        gunYaw=yaw; gunPitch=-pitch; gunRoll=0;
        pitch+=(byte)(int)g.get(1,25);
        yaw+=(byte)(int)g.get(1,26);
        roll+=(byte)(int)g.get(1,27);
        if (ground && oz>oldZ) {
            oldZ+=dt*80;
            if (oldZ>oz) oldZ=oz;
            if (oldZ<oz-12) oldZ=oz-12;
            z+=oldZ-oz; gunZ+=oldZ-oz;
        } else oldZ=oz;
        if (g.bonusTime!=lastBonus) {
            if (g.bonusTime>0) palette.bonus();
            lastBonus=g.bonusTime;
        }
        palette.contents(g.contents(x,y,z));
        palette.powerup((int)g.get(1,58));
        palette.decay(dt);
    }

    /** view.c V_CalcIntermissionRefdef (camera entity, no weapon). */
    public void intermission(float ox,float oy,float oz,float p,float a,float r,float dt) {
        time+=dt;
        x=ox; y=oy; z=oz;
        roll=r+(float)Math.sin(time*.5)*.1f;
        pitch=p+(float)Math.sin(time)*.3f;
        yaw=a+(float)Math.sin(time*2)*.3f;
        palette.decay(dt);
    }
}
