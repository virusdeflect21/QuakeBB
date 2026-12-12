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
 * d_scan.c, d_edge.c, d_sky.c, d_part.c, r_edge.c, d_polyse.c.
 * Convex face spans instead of a frame-global linked active-edge list.
 * Perspective endpoints are recomputed every eight pixels (16 for liquids, 32 for sky).
 * All transient geometry is allocated once; no per-span or per-face objects.
 */
final class RenderRaster extends RenderData {
    static final int SOLID=0, WATER=1, SKY=2, SPRITE=3;
    static final int V=6; // right, up, forward, s, t, vertex shade
    static final float ZSCALE=16777216f;
    final int width,height;
    final AliasRaster alias;
    int[] frame;
    final int[] depth;
    final int[] palette=new int[256];
    final float[] axis=new float[9];
    final float[] vertices=new float[272*V];
    private final float[] tmp=new float[272*V];
    private final float[] edges;
    private final int[] sine=new int[128], wave=new int[128];
    private final int[] rows,cols;
    private float[] polygon;
    private final float cx,cy;
    float focal;
    float nearest;
    private int phase, skyShift, skyU, skyV;
    private float skyTime;
    private int kind, texBase, tw, th, sMax, tMax;
    private float unit;
    byte[] source;
    byte[] cmap;
    boolean viewModel;
    RenderRaster(int w,int h) {
        require(w>0 && h>0 && w<=1024 && h<=768,"invalid framebuffer size");
        width=w; height=h; depth=new int[w*h]; edges=new float[h*10];
        alias=new AliasRaster(this);
        cx=w*0.5f; cy=h*0.5f; focal=cx;
        rows=new int[h+6]; cols=new int[w+6];
        for(int i=0;i<128;i++) {
            double flow=Math.sin(i*3.14159*2/128);
            sine[i]=(int)(524288.0*(1.0+flow)); wave[i]=(int)(3+3*flow);
        }
        for(int y=0;y<h+6;y++) rows[y]=(y*h/(h+6))*w;
        for(int x=0;x<w+6;x++) cols[x]=(x*w/(w+6));
    }
    void setup(int[] dst,float pitch,float yaw,float roll,float time) {
        require(dst!=null && dst.length>=depth.length,"framebuffer too small");
        frame=dst;
        angles(axis,pitch,yaw,roll);
        phase=(int)(time*20)&127; skyTime=(time*8)%128; skyShift=(int)skyTime;
        int clear=palette[2];
        for(int i=0;i<depth.length;i++) { depth[i]=0; dst[i]=clear; }
    }
    void point(int p,float x,float y,float z,float s,float t,float light) {
        vertices[p]=dot(axis,3,x,y,z);
        vertices[p+1]=dot(axis,6,x,y,z);
        vertices[p+2]=dot(axis,0,x,y,z);
        vertices[p+3]=s; vertices[p+4]=t; vertices[p+5]=light;
    }
    private float distance(float[] v,int p,int plane,float near) {
        float z=v[p+2];
        if(plane==0) return z-near;
        if(plane==1) return cx*z+v[p]*focal;
        if(plane==2) return cx*z-v[p]*focal;
        if(plane==3) return cy*z+v[p+1]*focal;
        return cy*z-v[p+1]*focal;
    }
    /** Clip only planes touched by these vertices. Each intersection carries
     * texture coordinates and shade; reciprocal projection happens last. */
    int project(int n,float near) {
        int all=31, any=0;
        for(int i=0;i<n*V;i+=V) {
            float z=vertices[i+2], u=vertices[i]*focal, v=vertices[i+1]*focal;
            int mask=(z<near?1:0)|(u<-cx*z?2:0)|(u>cx*z?4:0)|(v<-cy*z?8:0)|(v>cy*z?16:0);
            all&=mask; any|=mask;
        }
        if(all!=0) return 0;
        float[] a=vertices, b=tmp;
        for(int k=0;k<5;k++) {
            if((any&(1<<k))==0) continue;
            int prev=(n-1)*V, w=0;
            float d0=distance(a,prev,k,near);
            for(int i=0;i<n*V;i+=V) {
                float d1=distance(a,i,k,near);
                if((d0<0)!=(d1<0)) {
                    float frac=d0/(d0-d1);
                    for(int j=0;j<V;j++) b[w++]=a[prev+j]+frac*(a[i+j]-a[prev+j]);
                }
                if(d1>=0) for(int j=0;j<V;j++) b[w++]=a[i+j];
                prev=i; d0=d1;
            }
            n=w/V;
            if(n<3) return 0;
            float[] swap=a; a=b; b=swap;
        }
        nearest=0;
        for(int i=0;i<n*V;i+=V) {
            float q=1.0f/a[i+2];
            if(q>nearest) nearest=q;
            a[i]=cx+focal*a[i]*q;
            a[i+1]=cy-focal*a[i+1]*q;
            a[i+2]=q;
            a[i+3]*=q; a[i+4]*=q;
        }
        polygon=a;
        return n;
    }
    private static int begin(float coord) {
        float a=coord-0.5f;
        int i=(int)a;
        return a>i?i+1:i;
    }
    /** Sample centers at half pixels. Left/top inclusive, right/bottom
     * exclusive so a shared edge has only one owner. */
    void draw(int n,byte[] src,int ofs,int w,int h,int mip,int type) {
        source=src; texBase=ofs; tw=w; th=h; unit=(float)(65536>>mip);
        sMax=(w<<16)-1; tMax=(h<<16)-1; kind=type;
        float[] a=polygon; int lo=height, hi=0;
        for(int p=0;p<n*V;p+=V) {
            int y=begin(a[p+1]);
            if(y<lo) lo=y; if(y>hi) hi=y;
        }
        if(lo<0) lo=0; if(hi>height) hi=height;
        if(lo>=hi) return;
        for(int y=lo*10;y<hi*10;y+=10) { edges[y]=width+1; edges[y+5]=-1; }
        for(int i=0,last=(n-1)*V;i<n*V;last=i,i+=V) {
            int p=last, q=i;
            if(a[p+1]>a[q+1]) { p=i; q=last; }
            int y0=begin(a[p+1]), y1=begin(a[q+1]);
            if(y0<lo) y0=lo; if(y1>hi) y1=hi;
            if(y0>=y1) continue;
            float idy=1f/(a[q+1]-a[p+1]), offset=y0+0.5f-a[p+1];
            float dx=(a[q]-a[p])*idy, dz=(a[q+2]-a[p+2])*idy;
            float ds=(a[q+3]-a[p+3])*idy, dt=(a[q+4]-a[p+4])*idy;
            float dl=(a[q+5]-a[p+5])*idy;
            float x=a[p]+dx*offset, iz=a[p+2]+dz*offset;
            float s=a[p+3]+ds*offset, t=a[p+4]+dt*offset, l=a[p+5]+dl*offset;
            for(int y=y0*10;y<y1*10;y+=10) {
                if(x<edges[y]) {
                    edges[y]=x; edges[y+1]=iz; edges[y+2]=s; edges[y+3]=t; edges[y+4]=l;
                }
                if(x>edges[y+5]) {
                    edges[y+5]=x; edges[y+6]=iz; edges[y+7]=s; edges[y+8]=t; edges[y+9]=l;
                }
                x+=dx; iz+=dz; s+=ds; t+=dt; l+=dl;
            }
        }
        for(int y=lo;y<hi;y++) {
            int j=10*y, left=begin(edges[j]), right=begin(edges[j+5]);
            if(left<0) left=0; if(right>width) right=width;
            if(left>=right) continue;
            float inv=1f/(edges[j+5]-edges[j]), shift=left+0.5f-edges[j];
            float dz=(edges[j+6]-edges[j+1])*inv, ds=(edges[j+7]-edges[j+2])*inv;
            float dt=(edges[j+8]-edges[j+3])*inv, dl=(edges[j+9]-edges[j+4])*inv;
            span(y,left,right,edges[j+1]+shift*dz,dz,edges[j+2]+shift*ds,ds,
                edges[j+3]+shift*dt,dt,edges[j+4]+shift*dl,dl);
        }
    }
    private void skyUV(int x,int y) {
        float u=(x-cx)/cx, v=(cy-y)/cx;
        float ex=axis[0]+axis[3]*u+axis[6]*v, ey=axis[1]+axis[4]*u+axis[7]*v;
        float ez=3*(axis[2]+axis[5]*u+axis[8]*v);
        float factor=378f/(float)Math.sqrt(ex*ex+ey*ey+ez*ez);
        skyU=(int)((skyTime+ex*factor)*65536); skyV=(int)((skyTime+ey*factor)*65536);
    }
    private void span(int y,int x,int limit,float iz,float dz,float s,float ds,
                       float t,float dt,float l,float dl) {
        int pixel=y*width+x, end=y*width+limit;
        int zstep=(int)(dz*ZSCALE);
        int shift=kind==SKY?5:kind==WATER?4:3;
        int block=1<<shift;
        if(kind==SKY) skyUV(x,y);
        while(pixel<end) {
            int count=end-pixel; if(count>block) count=block;
            int n=(pixel+block<end)?block:count-1;
            int z=(int)(iz*ZSCALE);
            int u,v,nu,nv;
            if(kind==SKY) {
                u=skyU; v=skyV;
                skyUV(x+n,y);
                nu=skyU; nv=skyV;
            } else {
                float scale=unit/iz, far=unit/(iz+dz*n);
                u=(int)(s*scale); v=(int)(t*scale);
                nu=(int)((s+ds*n)*far); nv=(int)((t+dt*n)*far);
                if(kind!=WATER) {
                    if(u<0) u=0; else if(u>sMax) u=sMax;
                    if(v<0) v=0; else if(v>tMax) v=tMax;
                    if(nu<0) nu=0; else if(nu>sMax) nu=sMax;
                    if(nv<0) nv=0; else if(nv>tMax) nv=tMax;
                    // A negative arithmetic shift rounds down. WinQuake
                    // keeps the next endpoint >=8 to avoid a negative texel.
                    if(n==block) { if(nu<block) nu=block; if(nv<block) nv=block; }
                }
            }
            int du=n==block?(nu-u)>>shift:n>0?(nu-u)/n:0;
            int dv=n==block?(nv-v)>>shift:n>0?(nv-v)/n:0;
            int until=pixel+count;
            if(kind==SOLID) {
                for(;pixel<until;pixel++,z+=zstep,u+=du,v+=dv) {
                    if(z<=depth[pixel]) continue;
                    depth[pixel]=z;
                    frame[pixel]=palette[source[texBase+(v>>16)*tw+(u>>16)]&255];
                }
            } else {
                for(;pixel<until;pixel++,z+=zstep,u+=du,v+=dv) {
                    if(z<=depth[pixel]) continue;
                    int a=u>>16, b=v>>16, color;
                    if(kind==WATER) {
                        int a1=((u+sine[(phase+b)&127])>>16)&63;
                        int b1=((v+sine[(phase+a)&127])>>16)&63;
                        color=source[texBase+(b1<<6)+a1]&255;
                    } else if(kind==SKY) {
                        color=source[texBase+(((b+skyShift)&127)<<8)+((a+skyShift)&127)]&255;
                        if(color==0) color=source[texBase+((b&127)<<8)+128+(a&127)]&255;
                    } else {
                        color=source[texBase+b*tw+a]&255;
                        if(kind==SPRITE && color==255) continue;
                    }
                    depth[pixel]=z; frame[pixel]=palette[color];
                }
            }
            iz+=dz*count; s+=ds*count; t+=dt*count; x+=count;
        }
    }
    /** D_WarpScreen compresses then offsets columns and rows independently.
     * Once the view is complete the depth buffer doubles as the scratch surface. */
    void warpScreen() {
        System.arraycopy(frame,0,depth,0,depth.length);
        int p=0;
        for(int y=0;y<height;y++) {
            int c=wave[(y+phase)&127];
            for(int x=0;x<width;x++)
                frame[p++]=depth[rows[y+wave[(x+phase)&127]]+cols[x+c]];
        }
    }
    void particle(float x,float y,float z,int color) {
        float d=dot(axis,0,x,y,z);
        if(d<8) return;
        float iz=1f/d;
        int u=(int)(cx+dot(axis,3,x,y,z)*iz*focal);
        int v=(int)(cy-dot(axis,6,x,y,z)*iz*focal);
        int min=width/320, max=(width+40)/80;
        if(min<1) min=1; if(max<1) max=1;
        if(u<0 || v<0 || u>width-max || v>height-max) return;
        int pix=(int)(iz*32768)>>(8-(width+160)/320), zi=(int)(iz*ZSCALE);
        if(pix<min) pix=min; if(pix>max) pix=max;
        for(int r=0;r<pix;r++) for(int c=0;c<pix;c++) {
            int index=(v+r)*width+u+c;
            if(depth[index]<=zi) { depth[index]=zi; frame[index]=palette[color&255]; }
        }
    }
}

