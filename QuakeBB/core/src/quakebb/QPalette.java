/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/view.c V_SetContentsColor, V_BonusFlash_f, V_CalcPowerupCshift
 * and software V_UpdatePalette. Each channel is independent. Map the final
 * RGB display using precomputed 256-entry ramps to avoid a second indexed
 * buffer when sprites, menu and world have already been expanded to ARGB.
 */
public final class QPalette {
    private final int[] red=new int[256],green=new int[256],blue=new int[256];
    private final int[] color=new int[4], percent=new int[4];
    private boolean dirty=true, active;
    private static final int CONTENTS=0,DAMAGE=1,BONUS=2,POWERUP=3;

    private void set(int i,int rgb,int v) {
        if (color[i]!=rgb || percent[i]!=v) dirty=true;
        color[i]=rgb;
        percent[i]=v;
    }
    public void clear() {
        for (int i=0;i<4;i++) set(i,0,0);
    }
    public void contents(int type) {
        switch (type) {
            case -1: case -2: set(CONTENTS,0x825032,0); break;
            case -5: set(CONTENTS,0xff5000,150); break;
            case -4: set(CONTENTS,0x001905,150); break;
            default: set(CONTENTS,0x825032,128); break;
        }
    }
    public void powerup(int items) {
        if ((items&4194304)!=0) set(POWERUP,0x0000ff,30);
        else if ((items&2097152)!=0) set(POWERUP,0x00ff00,20);
        else if ((items&524288)!=0) set(POWERUP,0x646464,100);
        else if ((items&1048576)!=0) set(POWERUP,0xffff00,30);
        else set(POWERUP,0,0);
    }
    public void bonus() {set(BONUS,0xd7ba45,50);}
    public void damage(int armor,int blood,float count) {
        int v=(int)(percent[DAMAGE]+3*count);
        set(DAMAGE,armor>blood ? 0xc86464 : armor!=0 ? 0xdc3232 : 0xff0000,
            v>150 ? 150 : v<0 ? 0 : v);
    }
    public void decay(float dt) {
        int v=(int)(percent[DAMAGE]-dt*150);
        set(DAMAGE,color[DAMAGE],v>0 ? v : 0);
        v=(int)(percent[BONUS]-dt*100);
        set(BONUS,color[BONUS],v>0 ? v : 0);
    }
    private void update() {
        dirty=false;
        active=(percent[0]|percent[1]|percent[2]|percent[3])!=0;
        if (!active) return;
        for (int i=0;i<256;i++) {
            int r=i,g=i,b=i;
            for (int j=0;j<4;j++) {
                int c=color[j],k=percent[j];
                r+=k*((c>>16)-r)>>8;
                g+=k*(((c>>8)&255)-g)>>8;
                b+=k*((c&255)-b)>>8;
            }
            red[i]=r<<16; green[i]=g<<8; blue[i]=b;
        }
    }
    /** Invoke once per freshly drawn frame, after HUD, before presentation. */
    public void shift(int[] rgb) {
        if (dirty) update();
        if (!active) return;
        for (int i=0;i<rgb.length;i++) {
            int c=rgb[i];
            rgb[i]=(c&0xff000000)|red[(c>>>16)&255]|green[(c>>>8)&255]|blue[c&255];
        }
    }
}
