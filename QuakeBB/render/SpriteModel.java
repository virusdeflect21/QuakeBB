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

/** IDSP v1, including group intervals and five orientation modes.
 * See model.c Mod_LoadSpriteModel and r_sprite.c R_DrawSprite. */
public final class SpriteModel extends RenderData {
    private final byte[] b;
    private final int[][] offsets;
    private final int[] group;
    private final int type;
    private final float beam;
    public SpriteModel(byte[] data) {
        b=data;
        require(b!=null && b.length>=36 && i32(b,0)==0x50534449 && i32(b,4)==1,"IDSP v1 required");
        type=i32(b,8); beam=f32(b,28);
        int n=i32(b,24), pos=36;
        require(type>=0 && type<=4 && n>0 && n<=4096,"invalid sprite");
        offsets=new int[n][]; group=new int[n];
        for(int i=0;i<n;i++) {
            int count=1;
            end(b,pos,4);
            if(i32(b,pos)==0) pos+=4;
            else {
                end(b,pos,8);
                count=i32(b,pos+4);
                group[i]=pos+8;
                pos=intervals(b,group[i],count);
            }
            offsets[i]=new int[count];
            for(int k=0;k<count;k++) {
                end(b,pos,16);
                int w=i32(b,pos+8), h=i32(b,pos+12);
                require(w>0 && h>0 && w<=4096 && h<=4096,"invalid sprite frame");
                offsets[i][k]=pos;
                pos=end(b,pos+16,w*h);
            }
        }
    }
    public int frameCount(){return group.length;}
    public boolean randomSync(){return i32(b,32)!=0;}
    void draw(RenderRaster r,float[] axes,int id,float x,float y,float z,
              float pitch,float yaw,float roll,float time) {
        if(id<0 || id>=group.length) id=0;
        int k=group[id]==0?0:select(b,group[id],offsets[id].length,time);
        int p=offsets[id][k], w=i32(b,p+8), h=i32(b,p+12);
        float left=i32(b,p), up=i32(b,p+4);
        if(type==0 || type==1) {
            float a=type==0?r.axis[0]:x, c=type==0?r.axis[1]:y, d=type==0?r.axis[2]:z;
            float length=(float)Math.sqrt(a*a+c*c);
            if(length==0 || length<Math.abs(d)*0.01746f) return;
            axes[0]=a/length; axes[1]=c/length; axes[2]=0;
            axes[3]=axes[1]; axes[4]=-axes[0]; axes[5]=0;
            axes[6]=0; axes[7]=0; axes[8]=1;
        } else if(type==2) System.arraycopy(r.axis,0,axes,0,9);
        else if(type==3) angles(axes,pitch,yaw,roll);
        else {
            double angle=roll*0.017453292519943295;
            float sr=(float)Math.sin(angle), cr=(float)Math.cos(angle);
            for(int i=0;i<3;i++) {
                axes[i]=r.axis[i];
                axes[i+3]=r.axis[i+3]*cr+r.axis[i+6]*sr;
                axes[i+6]=r.axis[i+6]*cr-r.axis[i+3]*sr;
            }
        }
        x-=beam*axes[0]; y-=beam*axes[1]; z-=beam*axes[2];
        if(dot(axes,0,x,y,z)<=0) return;
        for(int i=0;i<4;i++) {
            int s=(i==1||i==2)?w:0, t=i>=2?h:0;
            float a=left+s, c=up-t;
            r.point(6*i,x+a*axes[3]+c*axes[6],y+a*axes[4]+c*axes[7],
                    z+a*axes[5]+c*axes[8],s,t,0);
        }
        int n=r.project(4,0.01f);
        if(n>=3) r.draw(n,b,p+16,w,h,0,RenderRaster.SPRITE);
    }
}

