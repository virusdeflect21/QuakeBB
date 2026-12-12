/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/cl_input.c: kbutton_t, CL_KeyState, CL_AdjustAngles, CL_BaseMove
 * and CL_SendMove. UI key events may arrive on a different thread. No object
 * is allocated when processing a key or building a usercmd.
 */
public final class QInput {
    public static final int FORWARD=0, BACK=1, LEFT=2, RIGHT=3, MOVELEFT=4,
        MOVERIGHT=5, UP=6, DOWN=7, LOOKUP=8, LOOKDOWN=9, STRAFE=10, SPEED=11,
        KLOOK=12, ATTACK=13, JUMP=14, USE=15, COUNT=16;
    private final int[] first = new int[COUNT], second = new int[COUNT];
    private final byte[] state = new byte[COUNT];
    private final boolean[] held = new boolean[256];
    private int pending;
    private boolean centerRequested;
    public float forward, side, up, yaw, pitch, roll;
    public int buttons, impulse;
    public boolean manualLook, center;
    public float forwardSpeed=200, backSpeed=200, sideSpeed=350, upSpeed=200;
    public float yawSpeed=140, pitchSpeed=150, moveSpeedKey=2, angleSpeedKey=1.5f;

    /** Releasing focus must not leave a pending jump, shot, or key press. */
    public synchronized void clear() {
        for (int i=0;i<COUNT;i++) {
            first[i]=second[i]=0;
            state[i]=0;
        }
        for (int k=0;k<held.length;k++) held[k]=false;
        pending=buttons=impulse=0;
        forward=side=up=0;
        centerRequested=center=manualLook=false;
    }

    /** WinQuake keys.h numbers. Returns false for non-game bindings. */
    public synchronized boolean keyEvent(int code, boolean down) {
        if (code>=65 && code<=90) code += 32;
        if (code<=0 || code>=256) return false;
        if ((code>='1' && code<='8') || code=='q' || code==152) {
            if (down && !held[code]) {
                if (code==152) centerRequested=true;
                else pending=code=='q' ? 10 : code-'0';
            }
            held[code]=down;
            return true;
        }
        int b;
        switch (code) {
            case 'w': case 128: b=FORWARD; break;
            case 's': case 129: b=BACK; break;
            case 130: b=LEFT; break;
            case 131: b=RIGHT; break;
            case 'a': case ',': b=MOVELEFT; break;
            case 'd': case '.': b=MOVERIGHT; break;
            case 151: b=UP; break;
            case 147: b=DOWN; break;
            case 149: b=LOOKUP; break;
            case 148: case 150: b=LOOKDOWN; break;
            case 132: b=STRAFE; break;
            case 134: b=SPEED; break;
            case 133: case 200: b=ATTACK; break;
            case 32: case 201: b=JUMP; break;
            case 'e': b=USE; break;
            default: return false;
        }
        key(b,code,down);
        return true;
    }

    public synchronized void impulse(int value) { pending=value & 255; }

    /** Two physical keys per action; zero is the console release sentinel. */
    public synchronized void key(int b,int src,boolean down) {
        if (b<0 || b>=COUNT) throw new IllegalArgumentException("button");
        if (down) {
            if (src==0) src=-1;
            if (src==first[b] || src==second[b]) return;
            if (first[b]==0) first[b]=src;
            else if (second[b]==0) second[b]=src;
            else return;
            if ((state[b]&1)==0) state[b]|=3;
        } else {
            if (src==0) { first[b]=second[b]=0; state[b]=4; return; }
            if (first[b]==src) first[b]=0;
            else if (second[b]==src) second[b]=0;
            else return;
            if (first[b]==0 && second[b]==0 && (state[b]&1)!=0)
                state[b]=(byte)((state[b]&~1)|4);
        }
    }

    private float fraction(int b) {
        int s=state[b];
        state[b]=(byte)(s&1);
        switch (s) {
            case 1: return 1;
            case 3: return 0.5f;
            case 6: return 0.25f;
            case 7: return 0.75f;
            default: return 0;
        }
    }

    /** WinQuake/mathlib.c anglemod; client view remains higher precision
     * than the byte angle delivered via protocol 15 to server entities. */
    public static float anglemod(float a) {
        return (((int)(a*(65536.0/360)))&65535)*(360.0f/65536);
    }

    /** MSG_WriteAngle followed by MSG_ReadAngle; cast precedes multiplication. */
    public static float serverAngle(float a) {
        return ((byte)((int)a*256/360))*(360f/256);
    }

    public synchronized void move(float dt) {
        boolean running=(state[SPEED]&1)!=0, strafe=(state[STRAFE]&1)!=0;
        boolean klook=(state[KLOOK]&1)!=0;
        float speed=running ? dt*angleSpeedKey : dt;
        if (!strafe) {
            yaw -= speed*yawSpeed*fraction(RIGHT);
            yaw += speed*yawSpeed*fraction(LEFT);
            yaw=anglemod(yaw);
        }
        if (klook) {
            pitch -= speed*pitchSpeed*fraction(FORWARD);
            pitch += speed*pitchSpeed*fraction(BACK);
        }
        float lu=fraction(LOOKUP), ld=fraction(LOOKDOWN);
        pitch -= speed*pitchSpeed*lu;
        pitch += speed*pitchSpeed*ld;
        manualLook=klook || lu!=0 || ld!=0;
        center=centerRequested;
        centerRequested=false;
        if (pitch>80) pitch=80;
        if (pitch< -70) pitch=-70;
        if (roll>50) roll=50;
        if (roll< -50) roll=-50;
        side=0;
        if (strafe) {
            side += sideSpeed*fraction(RIGHT);
            side -= sideSpeed*fraction(LEFT);
        }
        side += sideSpeed*fraction(MOVERIGHT);
        side -= sideSpeed*fraction(MOVELEFT);
        up=upSpeed*fraction(UP)-upSpeed*fraction(DOWN);
        forward=klook ? 0 : forwardSpeed*fraction(FORWARD)-backSpeed*fraction(BACK);
        if (running) { forward*=moveSpeedKey; side*=moveSpeedKey; up*=moveSpeedKey; }
        buttons=((state[ATTACK]&3)!=0 ? 1 : 0) | ((state[JUMP]&3)!=0 ? 2 : 0);
        state[ATTACK]&=~2;
        state[JUMP]&=~2;
        impulse=pending;
        pending=0;
    }
}
