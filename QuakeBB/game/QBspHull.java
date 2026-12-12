/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/**
 * WinQuake/model.c, world.c: Quake BSP29 collision and visibility.
 * Read nodes and clipnodes in the same immutable BSP as the renderer.
 * Re-use one mutable six-plane box hull for dynamic nonbrush entities.
 */
final class QBspHull {
    final byte[] b;
    final int ents,len,models,count;
    private final int planes,nodes,clips,leafs,vis,visEnd;
    private final int nplanes,nnodes,nclips,nleafs;
    private int hull,first;
    private final float[] box=new float[6];
    private final float[] plane;
    private final byte[] type;
    private int cachedLeaf=-1;
    private final byte[] pvs;
    QBspHull(byte[] bsp){
        b=bsp;
        if(b==null||b.length<124||word(0)!=29)throw new IllegalArgumentException("need BSP v29");
        ents=lump(0,1);len=size(0);
        planes=lump(1,20);nplanes=size(1)/20;
        nodes=lump(5,24);nnodes=size(5)/24;
        clips=lump(9,8);nclips=size(9)/8;
        leafs=lump(10,28);nleafs=size(10)/28;
        models=lump(14,64);count=size(14)/64;
        vis=lump(4,1);visEnd=vis+size(4);
        if(count<1||count>255||nnodes<1||nleafs<1||nplanes<1)throw new IllegalArgumentException("bad BSP");
        pvs=new byte[(nleafs+7)/8];
        plane=new float[nplanes*4];
        type=new byte[nplanes];
        for(int i=0;i<nplanes;i++){
            int p=planes+20*i;
            for(int j=0;j<4;j++)plane[i*4+j]=flt(p+4*j);
            type[i]=(byte)word(p+16);
        }
    }
    private int word(int i){return QuakeVM.le(b,i);}
    private float flt(int i){return QuakeVM.val(word(i));}
    private int size(int index){return word(8+index*8);}
    private int lump(int index,int stride){
        int pos=word(4+index*8),n=size(index);
        if(pos<0||n<0||pos>b.length-n||n%stride!=0)throw new IllegalArgumentException("bad BSP lump "+index);
        return pos;
    }
    float bound(int model,int k){return flt(models+64*model+k*4)+(k<3?-1:1);}
    private int root(int model,int h){return word(models+model*64+36+4*h);}
    private int planeNumber(int n){
        if(hull==3)return n;
        if(n>=(hull==0?nnodes:nclips))throw new IllegalArgumentException("hull node");
        return word(hull==0?nodes+n*24:clips+8*n);
    }
    private int child(int n,int side){
        if(hull==3)return side==(n&1)?-1:(n==5?-2:n+1);
        int x=(short)QuakeVM.u16(b,(hull==0?nodes+24*n:clips+n*8)+4+2*side);
        return hull==0&&x<0?word(leafs+28*(-1-x)):x;
    }
    private float distance(int p,float x,float y,float z){
        if(hull==3)return (p<2?x:p<4?y:z)-box[p];
        int axis=type[p],i=4*p;
        return (axis==0?x:axis==1?y:axis==2?z:x*plane[i]+y*plane[i+1]+z*plane[i+2])-plane[i+3];
    }
    private int point(int n,float x,float y,float z){
        int limit=512;
        while(n>=0){
            if(--limit<=0)throw new IllegalArgumentException("cyclic BSP");
            n=child(n,distance(planeNumber(n),x,y,z)<0?1:0);
        }
        return n;
    }
    int contents(float x,float y,float z){
        hull=0;int c=point(0,x,y,z);
        return c<=-9&&c>=-14?-3:c;
    }
    int ambient(int leaf,int channel){return b[leafs+28*leaf+24+channel]&255;}
    int leaf(float x,float y,float z){
        hull=0;int n=0,limit=512;
        while(n>=0){
            if(--limit<=0)throw new IllegalArgumentException("cyclic BSP");
            int side=distance(planeNumber(n),x,y,z)<0?1:0;
            n=(short)QuakeVM.u16(b,nodes+n*24+4+2*side);
        }
        return -1-n;
    }
    boolean visible(int from,int to){
        if(to<=0||to>=nleafs)return false;
        if(from<=0)return true;
        if(cachedLeaf!=from){
            int src=word(leafs+28*from+4);
            if(src<0)return true;
            src+=vis;
            int end=(word(models+52)+7)/8;
            int dest=0;
            while(dest<end){
                if(src<vis||src>=visEnd)throw new IllegalArgumentException("BSP visibility");
                byte v=b[src++];
                if(v!=0)pvs[dest++]=v;
                else{
                    if(src>=visEnd)throw new IllegalArgumentException("short vis");
                    int n=b[src++]&255;
                    if(n==0||n>end-dest)throw new IllegalArgumentException("BSP visibility run");
                    while(n-->0)pvs[dest++]=0;
                }
            }
            cachedLeaf=from;
        }
        to--;return (pvs[to>>3]&(1<<(to&7)))!=0;
    }
    // Tail recursion eliminated for contiguous paths. Only crossings recurse.
    private boolean check(int n,float a,float end,float x,float y,float z,
                          float ex,float ey,float ez,QTrace t,int depth){
        if(depth>128)throw new IllegalArgumentException("BSP too deep");
        int limit=512;
        while(n>=0){
            if(--limit==0)throw new IllegalArgumentException("cyclic BSP");
            int p=planeNumber(n);
            float t1=distance(p,x,y,z),t2=distance(p,ex,ey,ez);
            int side=t1<0?1:0;
            if((t1<0)==(t2<0)){n=child(n,side);continue;}
            float f=(t1+(side==1?0.03125f:-0.03125f))/(t1-t2);
            if(f<0)f=0;else if(f>1)f=1;
            float x1=x+f*(ex-x),y1=y+f*(ey-y),z1=z+f*(ez-z),mid=a+(end-a)*f;
            if(!check(child(n,side),a,mid,x,y,z,x1,y1,z1,t,depth+1))return false;
            n=child(n,side^1);
            if(point(n,x1,y1,z1)!=-2){x=x1;y=y1;z=z1;a=mid;continue;}
            if(t.allsolid)return false;
            float sign=side==0?1:-1;
            if(hull==3){
                t.nx=p<2?sign:0;t.ny=p>=2&&p<4?sign:0;t.nz=p>=4?sign:0;t.dist=sign*box[p];
            }else{
                t.nx=sign*plane[4*p];t.ny=sign*plane[4*p+1];t.nz=sign*plane[4*p+2];t.dist=sign*plane[4*p+3];
            }
            while(point(first,x1,y1,z1)==-2){
                f-=.1f;if(f<0)break;
                x1=x+f*(ex-x);y1=y+f*(ey-y);z1=z+f*(ez-z);mid=a+(end-a)*f;
            }
            t.fraction=mid;t.x=x1;t.y=y1;t.z=z1;return false;
        }
        if(n==-2)t.startsolid=true;
        else{t.allsolid=false;if(n==-1)t.inopen=true;else t.inwater=true;}
        return true;
    }
    void clip(QGame g,QTrace t,int ent,float x,float y,float z,float ex,float ey,float ez,
              float minx,float miny,float minz,float maxx,float maxy,float maxz){
        float ox=g.get(ent,10),oy=g.get(ent,11),oz=g.get(ent,12);
        if(ent==0||g.get(ent,9)==4){
            int model=ent==0?0:(int)g.get(ent,0)-1;
            if(model<0||model>=count)throw new IllegalArgumentException("invalid brush hull "+model);
            float width=maxx-minx;
            hull=width<3?0:width<=32?1:2;
            first=root(model,hull);
            ox+=-16*hull-minx;oy+=-16*hull-miny;oz+=(hull==0?0:-24)-minz;
        }else{
            hull=3;first=0;
            box[0]=g.get(ent,36)-minx;box[1]=g.get(ent,33)-maxx;
            box[2]=g.get(ent,37)-miny;box[3]=g.get(ent,34)-maxy;
            box[4]=g.get(ent,38)-minz;box[5]=g.get(ent,35)-maxz;
        }
        t.reset(ex,ey,ez);
        check(first,0,1,x-ox,y-oy,z-oz,ex-ox,ey-oy,ez-oz,t,0);
        if(t.fraction!=1){t.x+=ox;t.y+=oy;t.z+=oz;}
        if(t.fraction<1||t.startsolid)t.ent=ent;
    }
}

