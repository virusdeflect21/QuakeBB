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

/** r_surf.c, d_surf.c, r_light.c. Indexed-color lit surface cache.
 * Lighting is built at 16-unit intervals and interpolated at mip resolution.
 * One bounded byte[] rover; metadata indexed by BSP face, no allocator/GC
 * service during rendering. Wrap invalidates page generations individually.
 */
final class SurfaceCache extends RenderData {
    final RenderBsp map;
    final byte[] data;
    byte[] cmap;
    private final int[] offset, tex, gen;
    private final byte[] level;
    private final short[] weights;
    private final int[] page, lights=new int[18*18];
    int[] style=new int[256];
    private final String[] patterns=new String[256];
    private final float[] dlight=new float[32*5];
    private int rover, epoch, numDlights;
    int hits, misses;
    SurfaceCache(RenderBsp world,byte[] colormap,int bytes) {
        require((colormap==null || colormap.length>=64*256) && bytes>=256, "surface cache");
        map=world; cmap=colormap;
        data=new byte[bytes]; page=new int[bytes>>8];
        int n=world.count[7];
        offset=new int[n]; gen=new int[n]; tex=new int[n];
        level=new byte[n]; weights=new short[n*4];
        animate(0);
    }
    void setStyle(int id,String s) {
        require(id>=0 && id<256, "invalid lightstyle");
        if(s!=null) for(int i=0;i<s.length();i++)
            require(s.charAt(i)>='a' && s.charAt(i)<='z',"bad light pattern");
        patterns[id]=s;
    }
    void animate(int clock) {
        hits=misses=0;
        for(int i=0;i<256;i++) {
            String s=patterns[i];
            style[i]=s==null || s.length()==0 ? 256 : 22*(s.charAt(clock%s.length())-'a');
        }
    }
    void clearLights() { numDlights=0; }
    boolean light(float x,float y,float z,float radius,float min) {
        if(numDlights>=32 || radius<=0) return false;
        int p=5*numDlights++;
        dlight[p]=x; dlight[p+1]=y; dlight[p+2]=z;
        dlight[p+3]=radius; dlight[p+4]=min;
        return true;
    }
    /** R_AddDynamicLights on translated models. Cull by plane then extents. */
    private boolean addLights(int f,int face,int sx,int sy,float x,float y,float z) {
        if(numDlights==0) return false;
        int p=u16(map.b,face), v=u16(map.b,face+10)*8;
        float[] vec=map.st;
        boolean changed=false;
        for(int i=0;i<numDlights*5;i+=5) {
            float a=dlight[i]-x, b=dlight[i+1]-y, c=dlight[i+2]-z;
            float d=map.planeDist(p,a,b,c), radius=dlight[i+3]-Math.abs(d);
            float threshold=radius-dlight[i+4];
            if(threshold<=0) continue;
            a-=map.plane[4*p]*d;
            b-=map.plane[4*p+1]*d;
            c-=map.plane[4*p+2]*d;
            float s=dot(vec,v,a,b,c)+vec[v+3]-map.minS[f];
            float t=dot(vec,v+4,a,b,c)+vec[v+7]-map.minT[f];
            if(s < -radius || s > map.spanS[f]+radius || t < -radius || t > map.spanT[f]+radius) continue;
            for(int j=0;j<sy;j++) {
                int dt=Math.abs((int)(t-j*16));
                for(int k=0;k<sx;k++) {
                    int ds=Math.abs((int)(s-k*16));
                    int dist=ds>dt? ds+(dt>>1) : dt+(ds>>1);
                    if(dist<threshold) {
                        lights[j*sx+k]+=(int)((radius-dist)*256); changed=true;
                    }
                }
            }
        }
        return changed;
    }
    int get(int f,int tx,int mip,float x,float y,float z) {
        byte[] b=map.b;
        int face=map.start[7]+f*20;
        int sx=map.spanS[f]>>4, sy=map.spanT[f]>>4;
        int pixels=(map.spanS[f]>>mip)*(map.spanT[f]>>mip), pages=(pixels+255)>>8;
        int pos=offset[f];
        boolean reuse=gen[f]!=0 && gen[f]==page[pos] &&
            tx==tex[f] && mip==level[f] && gen[f]==page[pos+pages-1];
        int styles=0;
        for(;styles<4;styles++) {
            int id=b[face+12+styles]&255;
            if(id==255) break;
            if(weights[4*f+styles]!=style[id]) {
                reuse=false; weights[4*f+styles]=(short)style[id];
            }
        }
        if(reuse && numDlights>0) {
            // Only refresh a cached static surface if at least one sample
            // lies under a live light. Preserve all unaffected cache hits.
            reuse=!addLights(f,face,sx+1,sy+1,x,y,z);
        }
        if(reuse) { hits++; return pos<<8; }
        misses++;
        require(pages>0 && pages<=page.length && sx<=16 && sy<=16,"surface too large");
        if(rover+pages>page.length) rover=0;
        pos=rover;
        if(++epoch==0) ++epoch;
        for(int i=0;i<pages;i++) page[rover++]=epoch;
        offset[f]=pos; tex[f]=tx; level[f]=(byte)mip;
        int samples=(sx+1)*(sy+1);
        for(int i=0;i<samples;i++) lights[i]=0;
        int off=i32(b,face+16);
        if(off>=0) {
            int src=map.start[8]+off;
            for(int layer=0;layer<styles;layer++) {
                int scale=weights[4*f+layer];
                for(int i=0;i<samples;i++) lights[i]+=(b[src++]&255)*scale;
            }
        }
        boolean dynamic=addLights(f,face,sx+1,sy+1,x,y,z);
        gen[f]=dynamic?0:epoch;
        for(int i=0;i<samples;i++) {
            int dark=(65280-lights[i])>>2;
            lights[i]=map.count[8]==0 ? 0 : dark<64?64:dark;
        }
        draw(f,tx,mip,sx,sy,pos<<8);
        return pos<<8;
    }
    /** R_DrawSurfaceBlock8_mip0..3 use the same rule at different shifts. */
    private void draw(int f,int tx,int mip,int sx,int sy,int base) {
        byte[] b=map.b;
        int src=tx+i32(b,tx+24+mip*4);
        int tw=i32(b,tx+16)>>mip, th=i32(b,tx+20)>>mip;
        int stride=map.spanS[f]>>mip, shift=4-mip, block=1<<shift;
        int s0=(map.minS[f]>>mip)%tw;
        int t0=(map.minT[f]>>mip)%th;
        if(s0<0) s0+=tw;
        if(t0<0) t0+=th;
        for(int y=0, t=t0;y<sy;y++, t+=block) {
            if(t==th) t=0;
            for(int x=0,s=s0;x<sx;x++,s+=block) {
                if(s==tw) s=0;
                int lt=y*(sx+1)+x, left=lights[lt], right=lights[lt+1];
                int lstep=(lights[lt+sx+1]-left)>>shift;
                int rstep=(lights[lt+sx+2]-right)>>shift;
                int from=src+t*tw+s, to=base+((y*stride+x)<<shift);
                for(int j=0;j<block;j++) {
                    int light=right, step=(left-right)>>shift;
                    for(int k=block-1;k>=0;k--,light+=step)
                        data[to+k]=cmap[(light&0x3f00)|(b[from+k]&255)];
                    left+=lstep; right+=rstep;
                    from+=tw; to+=stride;
                }
            }
        }
    }
    int point(float x,float y,float z) {
        if(map.count[8]==0) return 255;
        int v=sample(i32(map.b,map.start[14]+36),x,y,z,z-2048,0);
        if(v<0) v=0;
        return v;
    }
    int addAmbient(float x,float y,float z,int v) {
        for(int i=0;i<5*numDlights;i+=5) {
            float dx=x-dlight[i], dy=y-dlight[i+1], dz=z-dlight[i+2];
            float plus=dlight[i+3]-(float)Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(plus>0) v+=(int)plus;
        }
        return v>255?255:v;
    }
    /** RecursiveLightPoint, vertical segment specialization. */
    private int sample(int node,float x,float y,float z,float end,int depth) {
        byte[] b=map.b;
        while(node>=0 && ++depth<128) {
            int n=map.start[5]+24*node, p=i32(b,n);
            float a=map.planeDist(p,x,y,z), c=map.planeDist(p,x,y,end);
            int next=s16(b,n+(a<0?6:4));
            if((a<0)==(c<0)) { node=next; continue; }
            float m=z+(end-z)*a/(a-c);
            int v=sample(next,x,y,z,m,depth);
            if(v>=0) return v;
            int first=u16(b,n+20), stop=first+u16(b,n+22);
            for(int f=first;f<stop;f++) {
                int face=map.start[7]+f*20, info=u16(b,face+10);
                if((i32(b,map.start[6]+40*info+36)&1)!=0) continue;
                int j=info*8;
                int s=(int)(dot(map.st,j,x,y,m)+map.st[j+3])-map.minS[f];
                int t=(int)(dot(map.st,j+4,x,y,m)+map.st[j+7])-map.minT[f];
                if(s<0 || s>map.spanS[f] || t<0 || t>map.spanT[f]) continue;
                int light=i32(b,face+16);
                if(light<0) return 0;
                int w=map.spanS[f]/16+1, pixels=w*(map.spanT[f]/16+1);
                int off=map.start[8]+light+(t>>4)*w+(s>>4);
                int sum=0;
                for(int k=0;k<4 && b[face+12+k]!=-1;k++,off+=pixels)
                    sum+=(b[off]&255)*style[b[face+12+k]&255];
                return sum>>8;
            }
            node=s16(b,n+(a<0?4:6)); z=m;
        }
        return -1;
    }
}

