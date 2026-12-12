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
 * Integer affine triangles (r_aclip.c, d_polyse.c). Quake clips MDLs
 * at z=5 in view space, but clips the four viewport edges *after* integer
 * projection. Interpolating UV in camera space there distorts near models.
 */
final class AliasRaster extends RenderData {
    private final RenderRaster screen;
    private final float[] near=new float[4*6];
    // [x y 1/z s t light], s/t 16.16. Max clipped triangle = 8 vertices.
    private final int[] clipA=new int[12*6], clipB=new int[12*6];
    private final int[] rows, sx=new int[6], sy=new int[6];
    private final int[] order={0,1,3,2}; // left, right, bottom, top
    private final int[] bound;
    AliasRaster(RenderRaster r) {
        screen=r;
        rows=new int[r.height*3];
        bound=new int[]{0,r.width,0,r.height};
    }
    void triangle(byte[] model,int texture,int w,int h) {
        float[] a=screen.vertices;
        if(a[2]<5 && a[8]<5 && a[14]<5) return;
        int n=3;
        if(a[2]<5 || a[8]<5 || a[14]<5) {
            int p=0;
            for(int i=0,j=12;i<18;j=i,i+=6) {
                if((a[i+2]<5)!=(a[j+2]<5)) {
                    float f=(5-a[j+2])/(a[i+2]-a[j+2]);
                    for(int k=0;k<6;k++) near[p++]=a[j+k]+(a[i+k]-a[j+k])*f;
                    near[p-4]=5;
                }
                if(a[i+2]>=5) { System.arraycopy(a,i,near,p,6); p+=6; }
            }
            n=p/6;
            a=near;
        }
        int[] v=clipA, out=clipB;
        float scale=screen.viewModel?3*RenderRaster.ZSCALE:RenderRaster.ZSCALE;
        int all=15, any=0;
        for(int i=0;i<n*6;i+=6) {
            float q=1f/a[i+2];
            int x=(int)(a[i]*screen.focal*q+(screen.width-1)*0.5f);
            int y=(int)(-a[i+1]*screen.focal*q+(screen.height-1)*0.5f);
            int mask=(x<0?1:x>screen.width?2:0)|(y<0?4:y>screen.height?8:0);
            all&=mask; any|=mask;
            v[i]=x; v[i+1]=y;
            // 0x8000 * 0x10000 / z in WinQuake, scaled back to the shared
            // depth buffer's range only when committing a visible texel.
            v[i+2]=(int)(q*scale*128);
            v[i+3]=(int)(a[i+3]*65536); v[i+4]=(int)(a[i+4]*65536);
            v[i+5]=(int)a[i+5];
        }
        if(all!=0) return;
        for(int step=0;step<4;step++) {
            int side=order[step];
            if((any&(1<<side))==0) continue;
            int axis=side>>1, limit=bound[side], p=0;
            for(int i=0,j=6*n-6;i<n*6;j=i,i+=6) {
                boolean in=(side&1)==0?v[i+axis]>=limit:v[i+axis]<=limit;
                boolean was=(side&1)==0?v[j+axis]>=limit:v[j+axis]<=limit;
                if(in!=was) {
                    int from=j, to=i;
                    if(v[j+1]<v[i+1]) { from=i; to=j; }
                    float mix=(float)(limit-v[from+axis])/(v[to+axis]-v[from+axis]);
                    for(int k=0;k<6;k++)
                        out[p++]=(int)(v[from+k]+(v[to+k]-v[from+k])*mix+0.5f);
                    out[p-6+axis]=limit;
                }
                if(in) { System.arraycopy(v,i,out,p,6); p+=6; }
            }
            n=p/6;
            if(n<3) return;
            int[] tmp=v; v=out; out=tmp;
        }
        for(int i=6;i+6<n*6;i+=6) scan(v,i,i+6,model,texture,w,h);
    }
    // D_PolysetSetUpForLineScan: integer floor division and remainder,
    // initial error -1, upper end inclusive and lower end exclusive.
    private void edge(int[] a,int p,int q) {
        if(a[p+1]==a[q+1]) return;
        boolean left=a[p+1]>a[q+1];
        if(left) { int i=p; p=q; q=i; }
        int x=a[p], y=a[p+1], dy=a[q+1]-y, dx=a[q]-x;
        int step=dx/dy, rem=dx%dy;
        if(rem<0) { rem+=dy; step--; }
        int error=-1;
        for(int j=0;j<dy;j++,y++) {
            if(y>=0 && y<screen.height) {
                if(left) { rows[3*y]=x; rows[3*y+2]=p; }
                else rows[3*y+1]=x;
            }
            x+=step; error+=rem;
            if(error>=0) { x++; error-=dy; }
        }
    }
    private static int ceil(float a) {
        int i=(int)a; return a>i?i+1:i;
    }
    private void scan(int[] a,int b,int c,byte[] tex,int base,int width,int height) {
        int x0=a[0]-a[c], y0=a[1]-a[c+1], x1=a[b]-a[c], y1=a[b+1]-a[c+1];
        int denom=y0*x1-x0*y1;
        if(denom>=0) return;
        float inv=1.0f/denom;
        for(int j=2;j<6;j++) {
            float d0=a[j]-a[c+j],d1=a[b+j]-a[c+j];
            float dx=(d1*y0-d0*y1)*inv,dy=(d0*x1-d1*x0)*inv;
            sx[j]=j==5?ceil(dx):(int)dx;
            sy[j]=j==5?ceil(dy):(int)dy;
        }
        edge(a,0,b); edge(a,b,c); edge(a,c,0);
        int lo=a[1], hi=lo;
        if(a[b+1]<lo)lo=a[b+1]; if(a[b+1]>hi)hi=a[b+1];
        if(a[c+1]<lo)lo=a[c+1]; if(a[c+1]>hi)hi=a[c+1];
        if(lo<0)lo=0; if(hi>screen.height)hi=screen.height;
        int[] depth=screen.depth, frame=screen.frame, palette=screen.palette;
        byte[] cmap=screen.cmap;
        for(int y=lo;y<hi;y++) {
            int x=rows[3*y], right=rows[3*y+1], p=rows[3*y+2];
            if(x<0)x=0; if(right>screen.width)right=screen.width;
            int dx=x-a[p], dy=y-a[p+1];
            int z=a[p+2]+sx[2]*dx+sy[2]*dy;
            int s=a[p+3], t=a[p+4];
            if(a[p+1]!=lo) { s&=~65535; t&=~65535; }
            s+=sx[3]*dx+sy[3]*dy; t+=sx[4]*dx+sy[4]*dy;
            int light=a[p+5]+(dx<0?sx[5]-1:sx[5])*dx+sy[5]*dy;
            for(int k=y*screen.width+x;x<right;x++,k++,s+=sx[3],t+=sx[4],light+=sx[5],z+=sx[2]) {
                if((z>>16)<(depth[k]>>9)) continue;
                int u=s>>16, v=t>>16;
                if(u<0)u=0; else if(u>=width)u=width-1;
                if(v<0)v=0; else if(v>=height)v=height-1;
                int index=tex[base+v*width+u]&255;
                frame[k]=palette[cmap[(light&0x3f00)+index]&255];
                depth[k]=z>>7;
            }
        }
    }
}

