/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/** Scratch forward/right vectors from mathlib.c AngleVectors and view.c V_CalcRoll. */
final class QAxes {
    float fx, fy, fz, rx, ry, rz;
    static final double RAD=Math.PI*2/360;

    void set(float pitch,float yaw,float roll) {
        float a=(float)(yaw*RAD);
        float sy=(float)Math.sin(a), cy=(float)Math.cos(a);
        a=(float)(pitch*RAD);
        float sp=pitch==0 ? 0 : (float)Math.sin(a);
        float cp=pitch==0 ? 1 : (float)Math.cos(a);
        fx=cp*cy; fy=cp*sy; fz=-sp;
        if (roll==0) { rx=sy; ry=-cy; rz=0; return; }
        a=(float)(roll*RAD);
        float sr=(float)Math.sin(a), cr=(float)Math.cos(a);
        rx=-sr*sp*cy+cr*sy; ry=-sr*sp*sy-cr*cy; rz=-sr*cp;
    }

    float calcRoll(float vx,float vy,float vz) {
        float side=vx*rx+vy*ry+vz*rz;
        if (side>=200) return 2;
        if (side<=-200) return -2;
        return side*(2f/200);
    }

    static float length(float x,float y,float z) {
        return (float)Math.sqrt(x*x+y*y+z*z);
    }
}
