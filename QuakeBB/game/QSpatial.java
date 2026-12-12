/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/**
 * world.c: depth-4 area tree using intrusive integer link lists. Separate
 * trigger and solid lists. Entity zero is the world so zero can end lists.
 */
final class QSpatial {
    private final QGame q;
    private final int[] axis=new int[32],begin=new int[64],last=new int[64];
    private final float[] dist=new float[32];
    private final int[] list=new int[600],next=new int[600],prev=new int[600];
    private final QTrace result=new QTrace(),scratch=new QTrace();
    QSpatial(QGame game){q=game;}
    void reset(){
        for(int i=0;i<64;i++)begin[i]=last[i]=0;
        for(int i=0;i<600;i++)list[i]=next[i]=prev[i]=0;
        QBspHull h=q.hull;area(1,h.bound(0,0),h.bound(0,1),h.bound(0,3),h.bound(0,4));
    }
    private void area(int n,float x,float y,float ex,float ey){
        if(n>=16){axis[n]=-1;return;}
        if(ex-x>ey-y){
            float mid=(ex+x)*.5f;axis[n]=0;dist[n]=mid;
            area(n*2,mid,y,ex,ey);area(n*2+1,x,y,mid,ey);
        }else{
            float mid=(ey+y)*.5f;axis[n]=1;dist[n]=mid;
            area(n*2,x,mid,ex,ey);area(n*2+1,x,y,ex,mid);
        }
    }
    void unlink(int i){
        int n=list[i];if(n==0)return;
        if(prev[i]!=0)next[prev[i]]=next[i];else begin[n]=next[i];
        if(next[i]!=0)prev[next[i]]=prev[i];else last[n]=prev[i];
        list[i]=next[i]=prev[i]=0;
    }
    void link(int i,boolean triggers){
        unlink(i);if(i==0||q.free[i])return;
        boolean item=(q.flags(i)&256)!=0;
        for(int k=0;k<3;k++){
            float x=q.get(i,10+k),d=item?(k==2?0:15):1;
            q.set(i,1+k,x+q.get(i,33+k)-d);
            q.set(i,4+k,x+q.get(i,36+k)+d);
        }
        float solid=q.get(i,9);if(solid==0)return;
        int n=1;
        while(axis[n]>=0){
            int a=axis[n];
            if(q.get(i,1+a)>dist[n])n*=2;
            else if(q.get(i,4+a)<dist[n])n=n*2+1;
            else break;
        }
        if(solid==1)n+=32;
        list[i]=n;prev[i]=last[n];
        if(last[n]==0)begin[n]=i;else next[last[n]]=i;
        last[n]=i;
        if(triggers)touch(1,i);
    }
    private void touch(int n,int ent){
        int scan=begin[n+32],limit=600;
        while(scan!=0&&limit-->0){
            int i=scan;scan=next[scan];
            if(i==ent||q.raw(i,42)==0||q.get(i,9)!=1)continue;
            if(q.get(ent,1)>q.get(i,4)||q.get(ent,2)>q.get(i,5)||q.get(ent,3)>q.get(i,6)||
               q.get(ent,4)<q.get(i,1)||q.get(ent,5)<q.get(i,2)||q.get(ent,6)<q.get(i,3))continue;
            q.touch(i,ent);
        }
        if(axis[n]<0)return;
        if(q.get(ent,4+axis[n])>dist[n])touch(2*n,ent);
        if(q.get(ent,1+axis[n])<dist[n])touch(2*n+1,ent);
    }
    private float x,y,z,ex,ey,ez,lx,ly,lz,hx,hy,hz;
    private final float[] mins=new float[3],maxs=new float[3];
    private int skip,type;
    // Just as SV_Move has no callbacks while clipping, its scratch state is
    // reusable. SV_PushEntity copies the result before entering any QuakeC.
    QTrace move(float x,float y,float z,float ex,float ey,float ez,int type,int skip,
                float lx,float ly,float lz,float hx,float hy,float hz){
        q.hull.clip(q,result,0,x,y,z,ex,ey,ez,lx,ly,lz,hx,hy,hz);
        this.x=x;this.y=y;this.z=z;this.ex=ex;this.ey=ey;this.ez=ez;
        this.lx=lx;this.ly=ly;this.lz=lz;this.hx=hx;this.hy=hy;this.hz=hz;
        this.type=type;this.skip=skip;
        mins[0]=Math.min(x,ex)+(type==2?-15:lx)-1;maxs[0]=Math.max(x,ex)+(type==2?15:hx)+1;
        mins[1]=Math.min(y,ey)+(type==2?-15:ly)-1;maxs[1]=Math.max(y,ey)+(type==2?15:hy)+1;
        mins[2]=Math.min(z,ez)+(type==2?-15:lz)-1;maxs[2]=Math.max(z,ez)+(type==2?15:hz)+1;
        clip(1);
        return result;
    }
    private void clip(int n){
        for(int i=begin[n];i!=0;i=next[i]){
            if(i==skip||q.get(i,9)==0||(type==1&&q.get(i,9)!=4))continue;
            if(mins[0]>q.get(i,4)||mins[1]>q.get(i,5)||mins[2]>q.get(i,6)||
               maxs[0]<q.get(i,1)||maxs[1]<q.get(i,2)||maxs[2]<q.get(i,3))continue;
            if(skip>=0&&((q.get(skip,39)!=0&&q.get(i,39)==0)||q.raw(i,95)==skip||q.raw(skip,95)==i))continue;
            if(result.allsolid)return;
            if(type==2&&(q.flags(i)&32)!=0)
                q.hull.clip(q,scratch,i,x,y,z,ex,ey,ez,-15,-15,-15,15,15,15);
            else q.hull.clip(q,scratch,i,x,y,z,ex,ey,ez,lx,ly,lz,hx,hy,hz);
            if(scratch.allsolid||scratch.startsolid||scratch.fraction<result.fraction){
                boolean old=result.startsolid;
                result.copy(scratch);result.ent=i;
                if(old)result.startsolid=true;
            }
        }
        int a=axis[n];if(a<0)return;
        if(maxs[a]>dist[n])clip(2*n);
        if(mins[a]<dist[n])clip(2*n+1);
    }
}

