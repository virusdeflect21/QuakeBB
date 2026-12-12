/*
Copyright (C) 1996-1997 Id Software, Inc.

This program is free software; you can redistribute it and/or
modify it under the terms of the GNU General Public License
as published by the Free Software Foundation; either version 2
of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  

See the GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program; if not, write to the Free Software
Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA  02111-1307, USA.

*/
// QuakeBB CLDC port. See ../../gnu.txt for the license.
package quakebb;

/**
 * Single-threaded, reusable 8-bit software renderer, 32-bit ARGB output.
 * Pass current eye coordinates, not the player feet. Positive yaw is left;
 * positive pitch looks down. World and entity passes share the depth buffer.
 */
public final class SoftwareRenderer extends RenderData {
    private final RenderRaster raster;
    private final int cacheSize;
    private RenderBsp world;
    private SurfaceCache cache;
    private final float[] clip=new float[20], clipLength=new float[5];
    private final int[] splitStack=new int[128];
    private float eyeX,eyeY,eyeZ, seconds;
    private int stamp,clock;
    private int tested,drawn,leaves;
    public SoftwareRenderer(int width,int height) { this(width,height,384*1024); }
    public SoftwareRenderer(int width,int height,int surfaceBytes) {
        require(surfaceBytes>=65536 && surfaceBytes<=4194304,"bad surface cache size");
        cacheSize=surfaceBytes;
        raster=new RenderRaster(width,height);
    }
    /** The BSP is retained without modification. It can be shared with game physics. */
    public void load(byte[] bsp,byte[] palette,byte[] colormap) {
        require(colormap!=null && colormap.length>=64*256,"invalid colormap.lmp");
        require(palette!=null && palette.length>=768,"invalid palette.lmp");
        for(int i=0,j=0;i<256;i++,j+=3)
            raster.palette[i]=0xff000000|((palette[j]&255)<<16)|((palette[j+1]&255)<<8)|(palette[j+2]&255);
        raster.cmap=colormap;
        world=new RenderBsp(bsp);
        cache=new SurfaceCache(world,colormap,cacheSize);
        stamp=0;
    }
    public void unload() { world=null; cache=null; raster.frame=null; raster.cmap=null; raster.source=null; }
    public int pointLeaf(float x,float y,float z) { return world.pointLeaf(x,y,z); }
    public int leafCount() { return world.leafCount; }
    public int submodelCount() { return world.count[14]; }
    public void visibleLeaves(int leaf,byte[] pvs) { world.visibleLeaves(leaf,pvs); }
    public int viewLeaf() { return world.oldLeaf; }
    public int leafContents(int leaf) { return i32(world.b,world.start[10]+28*leaf); }
    public int facesConsidered() { return tested; }
    public int facesDrawn() { return drawn; }
    public int visibleLeafCount() { return leaves; }
    public int cacheHits() { return cache.hits; }
    public int cacheMisses() { return cache.misses; }
    public int pointLight(float x,float y,float z) { return cache.point(x,y,z); }
    public void setLightStyle(int id,String pattern) { cache.setStyle(id,pattern); }
    public void clearLights() { cache.clearLights(); }
    public boolean addLight(float x,float y,float z,float radius,float min) {
        return cache.light(x,y,z,radius,min);
    }
    public void setFov(float degrees) {
        require(degrees>=10 && degrees<=170,"bad horizontal field of view");
        double a=degrees*0.008726646259971648;
        raster.focal=(float)(0.5*raster.width*Math.cos(a)/Math.sin(a));
    }
    private void planes() {
        float[] a=raster.axis;
        for(int i=0;i<5;i++) {
            int p=4*i, axis=i<2?3:6;
            float scale=i==4?0:((i&1)==0?1:-1)*2*raster.focal/(i<2?raster.width:raster.height);
            for(int j=0;j<3;j++) clip[p+j]=a[j]+scale*a[axis+j];
            clip[p+3]=dot(clip,p,eyeX,eyeY,eyeZ);
            clipLength[i]=(float)Math.sqrt(1+scale*scale);
        }
    }
    private boolean outside(int min) {
        byte[] b=world.b;
        for(int i=0;i<20;i+=4) {
            int x=s16(b,min+(clip[i]>=0?6:0));
            int y=s16(b,min+(clip[i+1]>=0?8:2));
            int z=s16(b,min+(clip[i+2]>=0?10:4));
            if(dot(clip,i,x,y,z)<clip[i+3]-0.01f) return true;
        }
        return false;
    }
    // Conservative R_SplitEntityOnNode variant. Keep entities that touch any
    // potentially visible non-solid leaf, even when their origin is hidden.
    private boolean boxVisible(float x,float y,float z,float rx,float ry,float rz) {
        for(int i=0;i<20;i+=4) {
            float r=rx*Math.abs(clip[i])+ry*Math.abs(clip[i+1])+rz*Math.abs(clip[i+2]);
            if(dot(clip,i,x,y,z)+r<clip[i+3]) return false;
        }
        RenderBsp m=world;
        int top=0, budget=1024;
        int node=i32(m.b,m.start[14]+36);
        for(;;) {
            if(node<0) {
                int leaf=-node-2;
                if(leaf>=0 && leaf<m.leafCount && (m.pvs[leaf>>3]&(1<<(leaf&7)))!=0) return true;
                if(top==0) return false;
                node=splitStack[--top];
                continue;
            }
            if(--budget<=0 || top==splitStack.length) return true;
            int n=m.start[5]+24*node, pl=i32(m.b,n), k=4*pl;
            float d=m.planeDist(pl,x,y,z);
            float r=rx*Math.abs(m.plane[k])+ry*Math.abs(m.plane[k+1])+rz*Math.abs(m.plane[k+2]);
            if(d>=-r && d<=r) splitStack[top++]=s16(m.b,n+(d<0?4:6));
            node=s16(m.b,n+(d<0?6:4));
        }
    }
    private boolean brushVisible(RenderBsp m,int p,float x,float y,float z) {
        float ax=f32(m.b,p), ay=f32(m.b,p+4), az=f32(m.b,p+8);
        float rx=(f32(m.b,p+12)-ax)*0.5f, ry=(f32(m.b,p+16)-ay)*0.5f;
        float rz=(f32(m.b,p+20)-az)*0.5f;
        return boxVisible(x+ax+rx,y+ay+ry,z+az+rz,rx+1,ry+1,rz+1);
    }
    /** Mark and draw the world using the leaf marksurface lists. The
     * reciprocal depth buffer removes dependence on a painter ordering. */
    public void render(int[] argb,float x,float y,float z,float pitch,float yaw,float roll,float time) {
        require(world!=null && time>=0,"renderer needs world and nonnegative time");
        raster.setup(argb,pitch,yaw,roll,time);
        eyeX=x; eyeY=y; eyeZ=z; seconds=time; clock=(int)(time*10);
        planes(); cache.animate(clock);
        if(++stamp==0) {
            for(int i=0;i<world.marked.length;i++) world.marked[i]=0;
            stamp=1;
        }
        world.markLeaves(pointLeaf(x,y,z));
        byte[] b=world.b;
        tested=drawn=leaves=0;
        for(int i=0;i<world.visibleCount;i++) {
            int p=world.visible[i];
            if(outside(p+8)) continue;
            leaves++;
            int start=world.start[11]+u16(b,p+20)*2, stop=start+u16(b,p+22)*2;
            for(int j=start;j<stop;j+=2) {
                int f=u16(b,j);
                if(world.marked[f]==stamp) continue;
                world.marked[f]=stamp;
                face(world,cache,f,0,0,0,0);
            }
        }
    }
    /** Draw a live inline door, lift etc. id 1 is "*1"; coordinates are
     * current entity origin, not the BSP brush bounds center. */
    public void brush(int id,float x,float y,float z,int frame) {
        require(id>0 && id<submodelCount(),"invalid brush model");
        int p=world.start[14]+64*id;
        if(!brushVisible(world,p,x,y,z)) return;
        int start=i32(world.b,p+56), stop=start+i32(world.b,p+60);
        for(int i=start;i<stop;i++) face(world,cache,i,x,y,z,frame);
    }
    private void face(RenderBsp m,SurfaceCache cache,int f,float ox,float oy,float oz,int frame) {
        tested++;
        byte[] b=m.b;
        int face=m.start[7]+20*f;
        float a=eyeX-ox, c=eyeY-oy, d=eyeZ-oz;
        float side=m.planeDist(u16(b,face),a,c,d);
        if(u16(b,face+2)==0?side<=0.01f:side>=-0.01f) return;
        int info=u16(b,face+10), t=info*8;
        int tex=m.textureFor(i32(b,m.start[6]+40*info+32),frame,clock);
        if(tex==0) return; // Quake shareware maps supply all textures.
        boolean sky=b[tex]=='s' && b[tex+1]=='k' && b[tex+2]=='y';
        boolean liquid=b[tex]=='*';
        int e=i32(b,face+4), n=u16(b,face+8);
        float[] xyz=m.xyz, st=m.st;
        float ds=st[t+3]-(liquid?0:m.minS[f]), dt=st[t+7]-(liquid?0:m.minT[f]);
        for(int j=0;j<n;j++) {
            int v=m.edgeVert[e+j]*3;
            float x=xyz[v], y=xyz[v+1], z=xyz[v+2];
            float s=dot(st,t,x,y,z)+ds, u=dot(st,t+4,x,y,z)+dt;
            raster.point(j*6,x-a,y-c,z-d,s,u,0);
        }
        n=raster.project(n,0.01f);
        if(n<3) return;
        drawn++;
        if(sky || liquid) {
            int w=i32(b,tex+16),h=i32(b,tex+20);
            require(sky?(w==256 && h==128):(w==64 && h==64),"unsupported special texture");
            raster.draw(n,b,tex+i32(b,tex+24),w,h,0,sky?RenderRaster.SKY:RenderRaster.WATER);
        } else {
            float scale=raster.nearest*raster.focal*m.mipAdjust[info];
            int mip=scale>=1?0:scale>=0.4f?1:scale>=0.2f?2:3;
            int offset=cache.get(f,tex,mip,ox,oy,oz);
            raster.draw(n,cache.data,offset,m.spanS[f]>>mip,m.spanT[f]>>mip,mip,RenderRaster.SOLID);
        }
    }
    /** Call once after entities, particles and view model, before drawing HUD.
     * Reuses Z storage, so no further depth tests are valid until render(). */
    public void finishView() {
        if(world!=null && world.oldLeaf>=0 && leafContents(world.oldLeaf)<=-3)
            raster.warpScreen();
    }
    public void particle(float x,float y,float z,int color) {
        raster.particle(x-eyeX,y-eyeY,z-eyeZ,color);
    }
    /** External pickup model, drawn only if active in the server entity set. */
    public void brush(BrushModel model,float x,float y,float z,int frame) {
        RenderBsp m=model.map;
        model.cache.cmap=raster.cmap;
        // d_lightstylevalue is global across the world and all pickups.
        model.cache.style=cache.style;
        int p=m.start[14];
        if(!brushVisible(m,p,x,y,z)) return;
        int first=i32(m.b,p+56), stop=first+i32(m.b,p+60);
        for(int i=first;i<stop;i++) face(m,model.cache,i,x,y,z,frame);
    }
    private final float[] entityAxes=new float[9], transformed=new float[2000*6];
    /** Pass light=-1 to sample BSP lighting; angles match currententity. */
    public void alias(AliasModel model,int frame,int skin,float x,float y,float z,
                      float pitch,float yaw,float roll,int light) {
        alias(model,frame,skin,x,y,z,pitch,yaw,roll,light,0);
    }
    public void alias(AliasModel model,int frame,int skin,float x,float y,float z,
                      float pitch,float yaw,float roll,int light,float syncbase) {
        if(!raster.viewModel) {
            float radius=model.radius;
            for(int i=0;i<5;i++) if(dot(clip,i*4,x,y,z)+radius*clipLength[i]<clip[i*4+3]) return;
            if(!boxVisible(x,y,z,radius,radius,radius)) return;
        }
        if(light<0) light=pointLight(x,y,z);
        int ambient=cache.addAmbient(x,y,z,light);
        model.draw(raster,transformed,entityAxes,frame,skin,x-eyeX,y-eyeY,z-eyeZ,
                   pitch,yaw,roll,light,ambient,seconds+syncbase);
    }
    /** Quake viewent: minimum ambient, biased depth, no world PVS cull. */
    public void viewModel(AliasModel model,int frame,int skin,float x,float y,float z,
                          float pitch,float yaw,float roll,int light) {
        if(light<0) light=pointLight(x,y,z);
        if(light<24) light=24;
        raster.viewModel=true;
        try { alias(model,frame,skin,x,y,z,pitch,yaw,roll,light); }
        finally { raster.viewModel=false; }
    }
    public void sprite(SpriteModel model,int frame,float x,float y,float z) {
        sprite(model,frame,x,y,z,0,0,0,0);
    }
    public void sprite(SpriteModel model,int frame,float x,float y,float z,
                       float pitch,float yaw,float roll,float syncbase) {
        model.draw(raster,entityAxes,frame,x-eyeX,y-eyeY,z-eyeZ,pitch,yaw,roll,seconds+syncbase);
    }
}

