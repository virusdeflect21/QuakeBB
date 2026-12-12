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
 * BSP29 brush model: model.c Mod_LoadBrushModel, CalcSurfaceExtents,
 * Mod_PointInLeaf, Mod_DecompressVis. Keep the original byte[] for mip
 * chains and lump records so collision code can share it without a copy.
 */
final class RenderBsp extends RenderData {
    static final int[] STRIDE={1,20,1,12,1,24,40,20,1,8,28,2,4,4,64};
    final byte[] b;
    final int[] start = new int[15], count = new int[15];
    final int leafCount;
    final float[] xyz, plane, st;
    final char[] edgeVert;
    final int[] texture;
    final byte[] mipAdjust;
    final short[] minS, minT, spanS, spanT;
    final int[][] anim, alternate;
    final int[] visible, marked;
    final byte[] pvs;
    int visibleCount, oldLeaf = -1;
    RenderBsp(byte[] raw) {
        b=raw;
        require(b!=null && b.length>=124 && i32(b,0)==29, "BSP29 required");
        for(int i=0;i<15;i++) {
            int p=i32(b,4+8*i), n=i32(b,8+8*i);
            end(b,p,n);
            require(n%STRIDE[i]==0,"misaligned BSP lump");
            start[i]=p;
            count[i]=n/STRIDE[i];
        }
        require(count[14]>0 && count[14]<=256 && count[7]<=65535 &&
                count[5]<=32767 && count[10]<=8193 && count[3]<=65535 &&
                count[6]<=4096 && count[1]<=32767 && count[13]<=512000, "BSP size");
        leafCount=i32(b,start[14]+52);
        require(leafCount>0 && leafCount<count[10],"BSP visleaf count");
        for(int i=0;i<count[14];i++) {
            int model=start[14]+64*i;
            int first=i32(b,model+56), n=i32(b,model+60);
            require(first>=0 && n>=0 && first<=count[7]-n,"bad submodel");
        }
        pvs=new byte[(leafCount+7)>>3];
        visible=new int[leafCount]; marked=new int[count[7]];
        xyz=floats(3,3); plane=floats(1,4); st=floats(6,8);
        edgeVert=new char[count[13]];
        for(int i=0;i<count[13];i++) {
            int e=i32(b,start[13]+i*4);
            require(e > -count[12] && e < count[12], "bad surfedge");
            int v=u16(b,start[12]+(e<0?-4*e+2:4*e));
            require(v<count[3],"bad edge vertex");
            edgeVert[i]=(char)v;
        }
        int tex=start[2];
        require(count[2]>=4, "missing textures");
        int ntex=i32(b,tex);
        require(ntex>0 && ntex<=512 && count[2]>=4+ntex*4,"bad texture count");
        texture=new int[ntex]; anim=new int[ntex][]; alternate=new int[ntex][];
        for(int i=0;i<ntex;i++) {
            int off=i32(b,tex+4+4*i);
            if(off==-1) continue;
            require(off>=0 && off<=count[2]-40,"bad miptex");
            int p=texture[i]=tex+off;
            int w=i32(b,p+16), h=i32(b,p+20);
            require(w>=16 && h>=16 && w<=4096 && h<=4096 &&
                    ((w|h)&15)==0,"invalid miptex dimensions");
            for(int j=0;j<4;j++) {
                int rel=i32(b,p+24+4*j);
                require(rel>=40 && rel<=count[2]-off-((w*h)>>(2*j)),"bad mip");
            }
        }
        for(int i=0;i<ntex;i++) if(texture[i]!=0 && b[texture[i]]=='+') {
            boolean second=frameId(texture[i])>=10;
            anim[i]=sequence(i,second);
            alternate[i]=sequence(i,!second);
        }
        mipAdjust=new byte[count[6]];
        for(int i=0;i<count[6];i++) {
            int j=i*8;
            double l=(Math.sqrt(dot(st,j,st[j],st[j+1],st[j+2]))+
                  Math.sqrt(dot(st,j+4,st[j+4],st[j+5],st[j+6])))*0.5;
            mipAdjust[i]=(byte)(l<0.32?4:l<0.49?3:l<0.99?2:1);
            int t=i32(b,start[6]+40*i+32);
            require(t>=0 && t<ntex,"bad texinfo index");
        }
        minS=new short[count[7]]; minT=new short[count[7]];
        spanS=new short[count[7]]; spanT=new short[count[7]];
        for(int i=0;i<count[7];i++) extent(i);
        for(int i=0;i<count[5];i++) {
            int p=start[5]+24*i, pl=i32(b,p);
            require(pl>=0 && pl<count[1],"invalid node plane");
            for(int j=4;j<8;j+=2) {
                int n=s16(b,p+j);
                require(n>=-count[10] && n<count[5],"invalid node child");
            }
        }
        for(int i=0;i<count[10];i++) {
            int p=start[10]+28*i;
            require(u16(b,p+20)+u16(b,p+22)<=count[11],"bad marksurface range");
        }
        for(int i=0;i<count[11];i++) require(u16(b,start[11]+2*i)<count[7],"bad marksurface");
    }
    private float[] floats(int lump, int size) {
        float[] out=new float[count[lump]*size];
        for(int i=0;i<count[lump];i++) for(int j=0;j<size;j++)
            out[i*size+j]=f32(b,start[lump]+i*STRIDE[lump]+4*j);
        return out;
    }
    private int frameId(int p) {
        int c=b[p+1];
        if(c>='0' && c<='9') return c-'0';
        if(c>='a' && c<='j') return c-'a'+10;
        require(c>='A' && c<='J',"bad texture frame");
        return c-'A'+10;
    }
    private int[] sequence(int t, boolean alt) {
        int[] frames=new int[10];
        int n=0;
        for(int i=0;i<texture.length;i++) {
            int p=texture[i], base=texture[t];
            if(p==0 || b[p]!='+') continue;
            int j=2;
            while(j<16 && b[p+j]==b[base+j]) {
                if(b[p+j++]==0) { j=16; break; }
            }
            if(j!=16) continue;
            int id=frameId(p)-(alt?10:0);
            if(id<0 || id>9) continue;
            frames[id]=p; if(id>=n) n=id+1;
        }
        if(n==0) return null;
        int[] result=new int[n];
        for(int i=0;i<n;i++) {
            require(frames[i]!=0,"texture animation gap"); result[i]=frames[i];
        }
        return result;
    }
    int textureFor(int t, int frame, int clock) {
        int[] a=frame!=0 && alternate[t]!=null ? alternate[t] : anim[t];
        return a==null ? texture[t] : a[(clock/2)%a.length];
    }
    private void extent(int i) {
        int face=start[7]+20*i, e=i32(b,face+4), n=u16(b,face+8);
        int info=u16(b,face+10);
        require(e>=0 && n>=3 && n<=256 && e<=count[13]-n &&
                info<count[6] && u16(b,face)<count[1],"bad BSP face");
        for(int axis=0;axis<2;axis++) {
            int k=8*info+4*axis;
            float min=1e10f, max=-1e10f;
            for(int j=0;j<n;j++) {
                int v=edgeVert[e+j]*3;
                float a=dot(st,k,xyz[v],xyz[v+1],xyz[v+2])+st[k+3];
                if(a<min) min=a; if(a>max) max=a;
            }
            int lo=(int)Math.floor(min/16.0f)*16, hi=(int)Math.ceil(max/16.0f)*16;
            require(lo>=-32768 && hi<=32767 && hi>lo && hi-lo<=32767,"bad surface extent");
            if(axis==0) { minS[i]=(short)lo; spanS[i]=(short)(hi-lo); }
            else { minT[i]=(short)lo; spanT[i]=(short)(hi-lo); }
        }
        if((i32(b,start[6]+40*info+36)&1)==0)
            require(spanS[i]<=256 && spanT[i]<=256,"oversize lightmap");
        int off=i32(b,face+16);
        if(off!=-1) {
            int nstyle=0;
            while(nstyle<4 && b[face+12+nstyle]!=-1) nstyle++;
            int samples=(spanS[i]/16+1)*(spanT[i]/16+1)*nstyle;
            require(off>=0 && off<=count[8]-samples,"truncated lighting");
        }
    }
    float planeDist(int id,float x,float y,float z) {
        int p=4*id;
        return dot(plane,p,x,y,z)-plane[p+3];
    }
    int pointLeaf(float x,float y,float z) {
        int node=i32(b,start[14]+36);
        int left=count[5];
        while(node>=0) {
            require(node<count[5] && left-->0,"BSP node cycle");
            int p=start[5]+24*node;
            node=s16(b,p+(planeDist(i32(b,p),x,y,z)>0?4:6));
        }
        return -1-node;
    }
    void visibleLeaves(int leaf,byte[] dst) {
        int n=pvs.length;
        require(leaf>=0 && leaf<count[10] && dst.length>=n,"bad leaf/PVS size");
        int offset=i32(b,start[10]+28*leaf+4);
        if(leaf==0 || offset==-1) {
            for(int i=0;i<n;i++) dst[i]=(byte)255;
            return;
        }
        require(offset>=0 && offset<count[4],"PVS offset");
        int pos=start[4]+offset, end=start[4]+count[4], w=0;
        while(w<n) {
            require(pos<end,"truncated PVS");
            byte v=b[pos++];
            if(v!=0) dst[w++]=v;
            else {
                require(pos<end,"truncated PVS run");
                int count=b[pos++]&255;
                require(count>0 && count<=n-w,"PVS run size");
                while(count-->0) dst[w++]=0;
            }
        }
    }
    void markLeaves(int leaf) {
        if(oldLeaf==leaf) return;
        visibleLeaves(leaf,pvs);
        oldLeaf=leaf; visibleCount=0;
        for(int i=0;i<leafCount;i++) if((pvs[i>>3]&(1<<(i&7)))!=0)
            visible[visibleCount++]=start[10]+(i+1)*28;
    }
}

