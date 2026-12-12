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
 * Version 6 IDPO loader and R_AliasDrawModel path (model.c, r_alias.c,
 * d_polyse.c). Compressed frames remain in the supplied model bytes.
 * Grouped frame/skin intervals, seam duplicates and original vertex normals.
 */
public final class AliasModel extends RenderData {
    private final byte[] b;
    final float radius;
    private final int[] skin, frame;
    private final int width,height, st,tris, nv,nt;
    private final float sx,sy,sz,ox,oy,oz;
    public AliasModel(byte[] data) {
        b=data;
        require(b!=null && b.length>=84 && i32(b,0)==0x4f504449 && i32(b,4)==6,"IDPO v6 required");
        sx=f32(b,8); sy=f32(b,12); sz=f32(b,16);
        radius=f32(b,32)+1;
        ox=f32(b,20); oy=f32(b,24); oz=f32(b,28);
        int skins=i32(b,48);
        width=i32(b,52); height=i32(b,56);
        nv=i32(b,60); nt=i32(b,64);
        int count=i32(b,68);
        require(skins>0 && skins<=256 && width>0 && width<=4096 && height>0 && height<=480 &&
                nv>0 && nv<=2000 && nt>0 && nt<=8192 && count>0 && count<=4096,"invalid MDL counts");
        skin=new int[skins]; frame=new int[count];
        int p=84;
        for(int i=0;i<skins;i++) {
            skin[i]=p; end(b,p,4);
            if(i32(b,p)==0) p=end(b,p+4,width*height);
            else {
                end(b,p,8);
                int n=i32(b,p+4);
                p=intervals(b,p+8,n);
                for(int j=0;j<n;j++) p=end(b,p,width*height);
            }
        }
        st=p; tris=end(b,p,nv*12); p=end(b,tris,nt*16);
        for(int i=0;i<nt;i++) {
            int q=tris+16*i;
            for(int j=1;j<=3;j++) {
                int vert=i32(b,q+j*4);
                require(vert>=0 && vert<nv,"bad alias vertex");
            }
        }
        for(int i=0;i<count;i++) {
            frame[i]=p; end(b,p,4);
            int n=1;
            if(i32(b,p)==0) p+=4;
            else {
                end(b,p,16);
                n=i32(b,p+4);
                p=intervals(b,p+16,n);
            }
            for(int j=0;j<n;j++) {
                int q=end(b,p,24);
                p=end(b,q,nv*4);
                for(;q<p;q+=4) require((b[q+3]&255)<162,"bad alias normal");
            }
        }
    }
    public int frameCount(){return frame.length;}
    public int skinCount(){return skin.length;}
    public int vertexCount(){return nv;}
    public int triangleCount(){return nt;}
    public int flags(){return i32(b,76);}
    public boolean randomSync(){return i32(b,72)!=0;}
    private int image(int id,float time) {
        int p=skin[id<0||id>=skin.length?0:id];
        if(i32(b,p)==0) return p+4;
        int n=i32(b,p+4);
        return p+8+4*n+width*height*select(b,p+8,n,time);
    }
    private int pose(int id,float time) {
        int p=frame[id<0||id>=frame.length?0:id];
        if(i32(b,p)==0) return p+4+24;
        int n=i32(b,p+4);
        return p+16+4*n+(24+nv*4)*select(b,p+16,n,time)+24;
    }
    void draw(RenderRaster r,float[] transformed,float[] a,int frameId,int skinId,
              float x,float y,float z,float pitch,float yaw,float roll,int light,int ambientLight,float time) {
        int tex=image(skinId,time), v=pose(frameId,time);
        angles(a,-pitch,yaw,roll);
        float lx=-1, ly=0, lz=0;
        float nx=dot(a,0,lx,ly,lz), ny=-dot(a,3,lx,ly,lz), nz=dot(a,6,lx,ly,lz);
        int ambient=ambientLight>128?128:ambientLight<5?5:ambientLight;
        int shade=light+ambient>192?192-ambient:(light<0?0:light);
        int base=(255-ambient)<<6;
        for(int i=0,u=0,t=st;i<nv;i++,v+=4,u+=6,t+=12) {
            float s=(b[v]&255)*sx+ox, h=(b[v+1]&255)*sy+oy, k=(b[v+2]&255)*sz+oz;
            float wx=x+s*a[0]-h*a[3]+k*a[6], wy=y+s*a[1]-h*a[4]+k*a[7], wz=z+s*a[2]-h*a[5]+k*a[8];
            transformed[u]=dot(r.axis,3,wx,wy,wz);
            transformed[u+1]=dot(r.axis,6,wx,wy,wz);
            transformed[u+2]=dot(r.axis,0,wx,wy,wz);
            transformed[u+3]=i32(b,t+4); transformed[u+4]=i32(b,t+8);
            float cos=dot(NORMALS,(b[v+3]&255)*3,nx,ny,nz);
            int lightLevel=base+(cos<0?(int)(64*shade*cos):0);
            transformed[u+5]=lightLevel<0?0:lightLevel;
        }
        for(int i=0,p=tris;i<nt;i++,p+=16) {
            boolean back=i32(b,p)==0;
            for(int j=0;j<3;j++) {
                int index=i32(b,p+4+j*4);
                System.arraycopy(transformed,6*index,r.vertices,6*j,6);
                if(back && i32(b,st+12*index)!=0) r.vertices[6*j+3]+=width>>1;
            }
            r.alias.triangle(b,tex,width,height);
        }
    }
    // WinQuake/anorms.h (same GPL notice); lighting normal indices are part of the format.
    static final float[] NORMALS={
        -0.525731f,0.000000f,0.850651f,-0.442863f,0.238856f,0.864188f,-0.295242f,0.000000f,0.955423f,
        -0.309017f,0.500000f,0.809017f,-0.162460f,0.262866f,0.951056f,0.000000f,0.000000f,1.000000f,
        0.000000f,0.850651f,0.525731f,-0.147621f,0.716567f,0.681718f,0.147621f,0.716567f,0.681718f,
        0.000000f,0.525731f,0.850651f,0.309017f,0.500000f,0.809017f,0.525731f,0.000000f,0.850651f,
        0.295242f,0.000000f,0.955423f,0.442863f,0.238856f,0.864188f,0.162460f,0.262866f,0.951056f,
        -0.681718f,0.147621f,0.716567f,-0.809017f,0.309017f,0.500000f,-0.587785f,0.425325f,0.688191f,
        -0.850651f,0.525731f,0.000000f,-0.864188f,0.442863f,0.238856f,-0.716567f,0.681718f,0.147621f,
        -0.688191f,0.587785f,0.425325f,-0.500000f,0.809017f,0.309017f,-0.238856f,0.864188f,0.442863f,
        -0.425325f,0.688191f,0.587785f,-0.716567f,0.681718f,-0.147621f,-0.500000f,0.809017f,-0.309017f,
        -0.525731f,0.850651f,0.000000f,0.000000f,0.850651f,-0.525731f,-0.238856f,0.864188f,-0.442863f,
        0.000000f,0.955423f,-0.295242f,-0.262866f,0.951056f,-0.162460f,0.000000f,1.000000f,0.000000f,
        0.000000f,0.955423f,0.295242f,-0.262866f,0.951056f,0.162460f,0.238856f,0.864188f,0.442863f,
        0.262866f,0.951056f,0.162460f,0.500000f,0.809017f,0.309017f,0.238856f,0.864188f,-0.442863f,
        0.262866f,0.951056f,-0.162460f,0.500000f,0.809017f,-0.309017f,0.850651f,0.525731f,0.000000f,
        0.716567f,0.681718f,0.147621f,0.716567f,0.681718f,-0.147621f,0.525731f,0.850651f,0.000000f,
        0.425325f,0.688191f,0.587785f,0.864188f,0.442863f,0.238856f,0.688191f,0.587785f,0.425325f,
        0.809017f,0.309017f,0.500000f,0.681718f,0.147621f,0.716567f,0.587785f,0.425325f,0.688191f,
        0.955423f,0.295242f,0.000000f,1.000000f,0.000000f,0.000000f,0.951056f,0.162460f,0.262866f,
        0.850651f,-0.525731f,0.000000f,0.955423f,-0.295242f,0.000000f,0.864188f,-0.442863f,0.238856f,
        0.951056f,-0.162460f,0.262866f,0.809017f,-0.309017f,0.500000f,0.681718f,-0.147621f,0.716567f,
        0.850651f,0.000000f,0.525731f,0.864188f,0.442863f,-0.238856f,0.809017f,0.309017f,-0.500000f,
        0.951056f,0.162460f,-0.262866f,0.525731f,0.000000f,-0.850651f,0.681718f,0.147621f,-0.716567f,
        0.681718f,-0.147621f,-0.716567f,0.850651f,0.000000f,-0.525731f,0.809017f,-0.309017f,-0.500000f,
        0.864188f,-0.442863f,-0.238856f,0.951056f,-0.162460f,-0.262866f,0.147621f,0.716567f,-0.681718f,
        0.309017f,0.500000f,-0.809017f,0.425325f,0.688191f,-0.587785f,0.442863f,0.238856f,-0.864188f,
        0.587785f,0.425325f,-0.688191f,0.688191f,0.587785f,-0.425325f,-0.147621f,0.716567f,-0.681718f,
        -0.309017f,0.500000f,-0.809017f,0.000000f,0.525731f,-0.850651f,-0.525731f,0.000000f,-0.850651f,
        -0.442863f,0.238856f,-0.864188f,-0.295242f,0.000000f,-0.955423f,-0.162460f,0.262866f,-0.951056f,
        0.000000f,0.000000f,-1.000000f,0.295242f,0.000000f,-0.955423f,0.162460f,0.262866f,-0.951056f,
        -0.442863f,-0.238856f,-0.864188f,-0.309017f,-0.500000f,-0.809017f,-0.162460f,-0.262866f,-0.951056f,
        0.000000f,-0.850651f,-0.525731f,-0.147621f,-0.716567f,-0.681718f,0.147621f,-0.716567f,-0.681718f,
        0.000000f,-0.525731f,-0.850651f,0.309017f,-0.500000f,-0.809017f,0.442863f,-0.238856f,-0.864188f,
        0.162460f,-0.262866f,-0.951056f,0.238856f,-0.864188f,-0.442863f,0.500000f,-0.809017f,-0.309017f,
        0.425325f,-0.688191f,-0.587785f,0.716567f,-0.681718f,-0.147621f,0.688191f,-0.587785f,-0.425325f,
        0.587785f,-0.425325f,-0.688191f,0.000000f,-0.955423f,-0.295242f,0.000000f,-1.000000f,0.000000f,
        0.262866f,-0.951056f,-0.162460f,0.000000f,-0.850651f,0.525731f,0.000000f,-0.955423f,0.295242f,
        0.238856f,-0.864188f,0.442863f,0.262866f,-0.951056f,0.162460f,0.500000f,-0.809017f,0.309017f,
        0.716567f,-0.681718f,0.147621f,0.525731f,-0.850651f,0.000000f,-0.238856f,-0.864188f,-0.442863f,
        -0.500000f,-0.809017f,-0.309017f,-0.262866f,-0.951056f,-0.162460f,-0.850651f,-0.525731f,0.000000f,
        -0.716567f,-0.681718f,-0.147621f,-0.716567f,-0.681718f,0.147621f,-0.525731f,-0.850651f,0.000000f,
        -0.500000f,-0.809017f,0.309017f,-0.238856f,-0.864188f,0.442863f,-0.262866f,-0.951056f,0.162460f,
        -0.864188f,-0.442863f,0.238856f,-0.809017f,-0.309017f,0.500000f,-0.688191f,-0.587785f,0.425325f,
        -0.681718f,-0.147621f,0.716567f,-0.442863f,-0.238856f,0.864188f,-0.587785f,-0.425325f,0.688191f,
        -0.309017f,-0.500000f,0.809017f,-0.147621f,-0.716567f,0.681718f,-0.425325f,-0.688191f,0.587785f,
        -0.162460f,-0.262866f,0.951056f,0.442863f,-0.238856f,0.864188f,0.162460f,-0.262866f,0.951056f,
        0.309017f,-0.500000f,0.809017f,0.147621f,-0.716567f,0.681718f,0.000000f,-0.525731f,0.850651f,
        0.425325f,-0.688191f,0.587785f,0.587785f,-0.425325f,0.688191f,0.688191f,-0.587785f,0.425325f,
        -0.955423f,0.295242f,0.000000f,-0.951056f,0.162460f,0.262866f,-1.000000f,0.000000f,0.000000f,
        -0.850651f,0.000000f,0.525731f,-0.955423f,-0.295242f,0.000000f,-0.951056f,-0.162460f,0.262866f,
        -0.864188f,0.442863f,-0.238856f,-0.951056f,0.162460f,-0.262866f,-0.809017f,0.309017f,-0.500000f,
        -0.864188f,-0.442863f,-0.238856f,-0.951056f,-0.162460f,-0.262866f,-0.809017f,-0.309017f,-0.500000f,
        -0.681718f,0.147621f,-0.716567f,-0.681718f,-0.147621f,-0.716567f,-0.850651f,0.000000f,-0.525731f,
        -0.688191f,0.587785f,-0.425325f,-0.587785f,0.425325f,-0.688191f,-0.425325f,0.688191f,-0.587785f,
        -0.425325f,-0.688191f,-0.587785f,-0.587785f,-0.425325f,-0.688191f,-0.688191f,-0.587785f,-0.425325f
    };
}

