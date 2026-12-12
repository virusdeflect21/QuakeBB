/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/** Override to forward single-player game events to the client. */
public class QGameEvents {
    public void play(String sample,int entity,int channel,float x,float y,float z,float volume,float attenuation){}
    public void ambient(String sample,float x,float y,float z,float volume,float attenuation){}
    public void print(String s){}
    public void particle(float x,float y,float z,float dx,float dy,float dz,int color,int count){}
    public void tempEntity(int type,int entity,float x,float y,float z,float endX,float endY,float endZ,int colorStart,int colorLength){}
}

