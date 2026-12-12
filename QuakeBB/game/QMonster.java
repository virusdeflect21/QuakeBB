/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/** WinQuake/sv_move.c and PF_changeyaw from pr_cmds.c. */
final class QMonster {
    final QGame q;
    QMonster(QGame game){q=game;}
    boolean bottom(int e){
        float ax=q.get(e,10)+q.get(e,33),ay=q.get(e,11)+q.get(e,34),z=q.get(e,12)+q.get(e,35);
        float bx=q.get(e,10)+q.get(e,36),by=q.get(e,11)+q.get(e,37);
        if(q.contents(ax,ay,z-1)==-2&&q.contents(ax,by,z-1)==-2&&
           q.contents(bx,ay,z-1)==-2&&q.contents(bx,by,z-1)==-2)return true;
        float x=(ax+bx)*.5f,y=(ay+by)*.5f;
        QTrace t=q.trace(x,y,z,x,y,z-36,1,e);
        if(t.fraction==1)return false;
        float middle=t.z;
        for(int i=0;i<4;i++){
            x=(i&2)==0?ax:bx;y=(i&1)==0?ay:by;
            t=q.trace(x,y,z,x,y,z-36,1,e);
            if(t.fraction==1||middle-t.z>18)return false;
        }
        return true;
    }
    private float mod(float angle){return ((int)(angle*(65536.0/360.0))&65535)*(360f/65536);}
    void turn(int e){
        float now=mod(q.get(e,20)),idea=q.get(e,85),speed=q.get(e,86);
        if(now==idea)return;
        float move=idea-now;
        if(move>=180)move-=360;else if(move<=-180)move+=360;
        q.set(e,20,mod(now+Math.max(-speed,Math.min(speed,move))));
    }
    boolean step(int e,float yaw,float dist,boolean link){
        float angle=(float)(yaw*QAxes.RAD);
        float x=q.get(e,10),y=q.get(e,11),z=q.get(e,12);
        float nx=x+(float)(Math.cos(angle)*dist),ny=y+(float)(Math.sin(angle)*dist);
        int flags=q.flags(e);
        if((flags&3)!=0){
            int enemy=q.raw(e,75);
            for(int i=0;i<2;i++){
                float nz=z;
                if(i==0&&enemy!=0){
                    float delta=z-q.get(enemy,12);
                    if(delta>40)nz-=8;else if(delta<30)nz+=8;
                }
                QTrace t=q.sweep(e,x,y,z,nx,ny,nz,0);
                if(t.fraction==1){
                    if((flags&2)!=0&&q.contents(t.x,t.y,t.z)==-1)return false;
                    q.vector(e,10,t.x,t.y,t.z);if(link)q.link(e,true);
                    return true;
                }
                if(enemy==0)break;
            }
            return false;
        }
        QTrace t=q.sweep(e,nx,ny,z+18,nx,ny,z-18,0);
        if(t.allsolid)return false;
        if(t.startsolid){
            t=q.sweep(e,nx,ny,z,nx,ny,z-18,0);
            if(t.allsolid||t.startsolid)return false;
        }
        if(t.fraction==1){
            if((flags&1024)==0)return false;
            q.vector(e,10,nx,ny,z);if(link)q.link(e,true);
            q.set(e,76,q.flags(e)&~512);return true;
        }
        int below=t.ent;
        q.vector(e,10,t.x,t.y,t.z);
        if(!bottom(e)){
            if((flags&1024)!=0){if(link)q.link(e,true);return true;}
            q.vector(e,10,x,y,z);return false;
        }
        q.set(e,76,flags&~1024);q.put(e,47,below);
        if(link)q.link(e,true);
        return true;
    }
    private boolean direction(int e,float yaw,float dist){
        q.set(e,85,yaw);turn(e);
        float x=q.get(e,10),y=q.get(e,11),z=q.get(e,12);
        boolean ok=step(e,yaw,dist,false);
        float delta=q.get(e,20)-q.get(e,85);
        if(ok&&delta>45&&delta<315)q.vector(e,10,x,y,z);
        q.link(e,true);return ok;
    }
    private void chase(int e,int goal,float dist){
        float old=mod((int)(q.get(e,85)/45)*45),reverse=mod(old-180);
        float dx=q.get(goal,10)-q.get(e,10),dy=q.get(goal,11)-q.get(e,11);
        float a=dx>10?0:dx< -10?180:-1,b=dy< -10?270:dy>10?90:-1;
        if(a!=-1&&b!=-1){
            // 215 (not 225) is intentional: see original SV_NewChaseDir.
            float d=a==0?(b==90?45:315):(b==90?135:215);
            if(d!=reverse&&direction(e,d,dist))return;
        }
        if((q.random()&1)!=0||Math.abs((int)dy)>Math.abs((int)dx)){float tmp=a;a=b;b=tmp;}
        if(a!=-1&&a!=reverse&&direction(e,a,dist))return;
        if(b!=-1&&b!=reverse&&direction(e,b,dist))return;
        if(direction(e,old,dist))return;
        boolean up=(q.random()&1)!=0;
        for(int i=0;i<8;i++){
            float d=up?45*i:315-i*45;
            if(d!=reverse&&direction(e,d,dist))return;
        }
        if(direction(e,reverse,dist))return;
        q.set(e,85,old);
        if(!bottom(e))q.set(e,76,q.flags(e)|1024);
    }
    void goal(int e,float dist){
        if((q.flags(e)&515)==0){q.vm.set(1,0);return;}
        int target=q.raw(e,88);
        if(q.raw(e,75)!=0){
            int i=0;
            for(;i<3;i++)if(q.get(target,1+i)>q.get(e,4+i)+dist||q.get(target,4+i)<q.get(e,1+i)-dist)break;
            if(i==3)return;
        }
        if((q.random()&3)==1||!direction(e,q.get(e,85),dist))chase(e,target,dist);
    }
}

