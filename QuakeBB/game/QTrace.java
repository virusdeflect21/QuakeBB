/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/** world.c trace_t. Returned objects are scratch, copy before another game call. */
public final class QTrace {
    public float fraction,x,y,z,nx,ny,nz,dist;
    public int ent;
    public boolean allsolid,startsolid,inopen,inwater;
    void reset(float ex,float ey,float ez){
        x=ex;y=ey;z=ez;nx=ny=nz=dist=0;
        fraction=1;allsolid=true;startsolid=inopen=inwater=false;ent=-1;
    }
    void copy(QTrace t){
        x=t.x;y=t.y;z=t.z;nx=t.nx;ny=t.ny;nz=t.nz;dist=t.dist;
        fraction=t.fraction;ent=t.ent;
        allsolid=t.allsolid; startsolid=t.startsolid; inopen=t.inopen; inwater=t.inwater;
    }
}

