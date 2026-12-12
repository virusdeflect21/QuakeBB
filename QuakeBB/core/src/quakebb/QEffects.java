/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

import java.io.IOException;

/**
 * Single-player client effects translated from cl_tent.c, cl_main.c,
 * protocol.h and SV_StartParticle. All pools bounded by WinQuake limits.
 * The server and client share one PAK, but renderer-only random choices
 * are kept separate from QuakeC to avoid changing gameplay on slow frames.
 */
public final class QEffects {
    private static final int LIGHTS=32, BEAMS=24, TEMP_ENTITIES=64, EDICTS=QuakeVM.MAX_EDICTS;
    private static final String[] BOLTS={"progs/bolt.mdl","progs/bolt2.mdl","progs/bolt3.mdl","progs/beam.mdl"};
    private static final String[] RICOCHETS={"weapons/ric3.wav","weapons/ric1.wav","weapons/ric2.wav","weapons/ric3.wav"};
    private final QParticles particles=new QParticles();
    private final QAxes axis=new QAxes();
    private final int[] lightKey=new int[LIGHTS];
    private final float[] lx=new float[LIGHTS], ly=new float[LIGHTS], lz=new float[LIGHTS],
        radius=new float[LIGHTS], minimum=new float[LIGHTS], decay=new float[LIGHTS], die=new float[LIGHTS];
    private final int[] beamEntity=new int[BEAMS], beamModel=new int[BEAMS];
    private final float[] bx=new float[BEAMS],by=new float[BEAMS],bz=new float[BEAMS],
        ex=new float[BEAMS],ey=new float[BEAMS],ez=new float[BEAMS],end=new float[BEAMS];
    private final AliasModel[] bolts=new AliasModel[4];
    private final short[] lastModel=new short[EDICTS];
    private final float[] oldX=new float[EDICTS],oldY=new float[EDICTS],oldZ=new float[EDICTS];
    private final int[] modelFlags=new int[256];
    private final boolean[] randomSync=new boolean[256];
    private final short[] syncModel=new short[EDICTS];
    private final float[] phase=new float[EDICTS];
    private int syncSeed;
    private QGame game;
    private float dt;
    private int nlights;

    public void reset() {
        particles.reset();
        game=null;
        dt=0;
        nlights=0;
        for (int i=0;i<LIGHTS;i++) { lightKey[i]=0; die[i]=radius[i]=0; }
        for (int i=0;i<BEAMS;i++) { end[i]=0; beamEntity[i]=-1; }
        for (int i=0;i<EDICTS;i++) {
            lastModel[i]=syncModel[i]=0;
            phase[i]=0;
        }
        for (int i=0;i<bolts.length;i++) bolts[i]=null;
        for (int i=0;i<modelFlags.length;i++) { modelFlags[i]=0; randomSync[i]=false; }
    }
    public void bind(QGame g,Object[] models) {
        game=g;
        syncSeed=g.mapName==null ? 1 : g.mapName.hashCode();
        for (int i=0;i<models.length && i<modelFlags.length;i++) {
            modelFlags[i]=models[i] instanceof AliasModel ? ((AliasModel)models[i]).flags() : 0;
            randomSync[i]=models[i] instanceof AliasModel ? ((AliasModel)models[i]).randomSync()
                : models[i] instanceof SpriteModel && ((SpriteModel)models[i]).randomSync();
            if (models[i] instanceof AliasModel) {
                for (int j=0;j<BOLTS.length;j++) if (BOLTS[j].equals(g.models[i]))
                    bolts[j]=(AliasModel)models[i];
            }
        }
        for (int i=1;i<g.numEdicts;i++) if (!g.free[i]) sync(i,(int)g.get(i,0));
    }
    /** CL_ParseUpdate: ST_RAND phase changes on model assignment, never per
     * draw. Do not consume a gameplay random number solely for a visual effect.
     * CL_ParseStatic and the view model keep their original zero phase. */
    private void sync(int e,int model) {
        if (model==syncModel[e]) return;
        syncModel[e]=(short)model;
        if (model>0 && model<randomSync.length && randomSync[model]) {
            syncSeed=syncSeed*214013+2531011;
            phase[e]=((syncSeed>>>16)&32767)/32767f;
        } else phase[e]=0;
    }
    public float syncBase(int entityId) {
        return entityId>0 && entityId<phase.length ? phase[entityId] : 0;
    }
    public int particleCount() { return particles.active; }
    public int lightCount() { return nlights; }

    private static float coord(float f) { return (short)(int)(f*8)*.125f; }
    private static float dir(float v) {
        int a=(int)(v*16);
        return (a< -128 ? -128 : a>127 ? 127 : a)*.0625f;
    }
    public void particle(float x,float y,float z,float dx,float dy,float dz,int color,int count) {
        count&=255;
        particles.puff(coord(x),coord(y),coord(z),dir(dx),dir(dy),dir(dz),color&255,count==255?1024:count);
    }
    private void light(int key,float x,float y,float z,float r,float min,float life,float d) {
        int slot=-1;
        for (int i=0;i<LIGHTS;i++) {
            if (key!=0 && lightKey[i]==key) { slot=i; break; }
            if (slot<0 && die[i]<particles.now) slot=i;
        }
        if (slot<0) slot=0;
        lightKey[slot]=key;
        lx[slot]=x; ly[slot]=y; lz[slot]=z;
        radius[slot]=r; minimum[slot]=min; die[slot]=particles.now+life; decay[slot]=d;
    }
    private void beam(int model,int ent,float x,float y,float z,float tx,float ty,float tz) {
        int slot=-1;
        for (int i=0;i<BEAMS;i++) {
            if (beamEntity[i]==ent) { slot=i; break; }
            if (slot<0 && end[i]<particles.now) slot=i;
        }
        if (slot<0) return;
        beamEntity[slot]=ent; beamModel[slot]=model;
        bx[slot]=x; by[slot]=y; bz[slot]=z;
        ex[slot]=tx; ey[slot]=ty; ez[slot]=tz;
        end[slot]=particles.now+.2f;
    }
    public void tempEntity(int type,int ent,float x,float y,float z,float tx,float ty,float tz,int start,int length) {
        String sample=null;
        switch (type) {
            case 7: particles.puff(x,y,z,0,0,0,20,30); sample="wizard/hit.wav"; break;
            case 8: particles.puff(x,y,z,0,0,0,226,20); sample="hknight/hit.wav"; break;
            case 0: case 1:
                particles.puff(x,y,z,0,0,0,0,type==0?10:20);
                sample=(particles.rand()%5)!=0 ? "weapons/tink1.wav" : RICOCHETS[particles.rand()&3];
                break;
            case 2: particles.puff(x,y,z,0,0,0,0,20); break;
            case 3: case 4: case 12:
                particles.explosion(x,y,z,type,start,length);
                if (type!=4) light(0,x,y,z,350,0,.5f,300);
                sample="weapons/r_exp3.wav";
                break;
            case 5: case 6: case 9: case 13:
                beam(type==5 ? 0 : type==6 ? 1 : type==9 ? 2 : 3,ent,x,y,z,tx,ty,tz); break;
            case 10: case 11: particles.splash(x,y,z,type==10); break;
        }
        if (sample!=null && game!=null) game.events.play(sample,-1,0,x,y,z,1,1);
    }
    private void entityEffects(QGame g,int i,int model,int effect,int flags) {
        float x=coord(g.get(i,10)),y=coord(g.get(i,11)),z=coord(g.get(i,12));
        if ((effect&1)!=0) particles.field(x,y,z);
        if ((effect&2)!=0) {
            axis.set(QInput.serverAngle(g.get(i,19)),QInput.serverAngle(g.get(i,20)),0);
            light(i,x+18*axis.fx,y+18*axis.fy,z+16+18*axis.fz,200+(particles.rand()&31),32,.1f,0);
        }
        if ((effect&4)!=0) light(i,x,y,z+16,400+(particles.rand()&31),0,.001f,0);
        if ((effect&8)!=0) light(i,x,y,z,200+(particles.rand()&31),0,.001f,0);
        if ((flags&247)==0) { lastModel[i]=0; return; }
        int trail=(flags&4)!=0?2 : (flags&32)!=0?4 : (flags&16)!=0?3 :
                  (flags&64)!=0?5 : (flags&1)!=0?0 : (flags&2)!=0?1 : 6;
        if (lastModel[i]==model)
            particles.trail(oldX[i],oldY[i],oldZ[i],x,y,z,trail);
        if (trail==0) light(i,x,y,z,200,0,.01f,0);
        oldX[i]=x; oldY[i]=y; oldZ[i]=z; lastModel[i]=(short)model;
    }

    /** Call before the world render; pass zero when gameplay is paused. */
    public void prepare(SoftwareRenderer renderer,QGame g,float elapsed) {
        game=g; dt=elapsed;
        if (elapsed>0) {
            int eye=g.hull.leaf(g.x(),g.y(),g.z());
            for (int i=1;i<g.numEdicts;i++) {
                if (g.free[i]) { lastModel[i]=0; sync(i,0); continue; }
                int model=(int)g.get(i,0);
                sync(i,model);
                int effects=(int)g.get(i,32);
                // SV_CleanupEnts clears this flag after sending client data.
                if ((effects&2)!=0) g.set(i,32,effects&~2);
                if (model<=0 || model>=modelFlags.length) { lastModel[i]=0; continue; }
                int flags=modelFlags[model];
                if (effects==0 && (flags&247)==0) { lastModel[i]=0; continue; }
                if (i!=1 && !g.hull.visible(eye,g.hull.leaf(g.get(i,10),g.get(i,11),g.get(i,12)))) {
                    lastModel[i]=0; continue;
                }
                entityEffects(g,i,model,effects,flags);
            }
        }
        renderer.clearLights();
        nlights=0;
        for (int j=0;j<LIGHTS;j++) if (die[j]>=particles.now && radius[j]>0) {
            if (renderer.addLight(lx[j],ly[j],lz[j],radius[j],minimum[j])) nlights++;
            radius[j]-=dt*decay[j];
            if (radius[j]<0) radius[j]=0;
        }
    }

    /** CL_UpdateTEnts: draw original PAK bolt aliases, not drawn lines. */
    private void beams(SoftwareRenderer renderer) throws IOException {
        int slots=TEMP_ENTITIES;
        for (int i=0;i<BEAMS && slots>0;i++) {
            if (end[i]<particles.now) continue;
            int model=beamModel[i];
            if (bolts[model]==null) {
                if (game.pak==null || !game.pak.has(BOLTS[model])) continue;
                bolts[model]=new AliasModel(game.pak.load(BOLTS[model]));
            }
            float x=bx[i], y=by[i], z=bz[i];
            if (beamEntity[i]==1) {
                x=coord(game.get(1,10)); y=coord(game.get(1,11)); z=coord(game.get(1,12));
            }
            float dx=ex[i]-x,dy=ey[i]-y,dz=ez[i]-z;
            float distance=QAxes.length(dx,dy,dz);
            if (distance==0) continue;
            int yaw,pitch;
            if (dx==0 && dy==0) { yaw=0; pitch=dz>0?90:270; }
            else {
                yaw=QBuiltin.degrees(dy,dx);
                pitch=QBuiltin.degrees(dz,(float)Math.sqrt(dx*dx+dy*dy));
            }
            dx=dx/distance*30; dy=dy/distance*30; dz=dz/distance*30;
            while (distance>0 && slots>0) {
                renderer.alias(bolts[model],0,0,x,y,z,pitch,yaw,particles.rand()%360,-1);
                slots--; distance-=30; x+=dx; y+=dy; z+=dz;
            }
        }
    }
    /** Call after world/entity rendering, before first-person view model. */
    public void draw(SoftwareRenderer renderer) throws IOException {
        beams(renderer);
        particles.draw(renderer,dt,game.gravity);
    }
}
