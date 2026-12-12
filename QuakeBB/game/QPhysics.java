/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/** WinQuake/sv_phys.c single-player frame, collision response, and pushers. */
final class QPhysics {
    private final QGame q;
    private final int[] g;
    private final int gravityField;
    private final QTrace pushed=new QTrace(),wall=new QTrace();
    private final float[] planes=new float[15],movedFrom=new float[QuakeVM.MAX_EDICTS*3];
    private final int[] moved=new int[QuakeVM.MAX_EDICTS];
    private final QAxes axes=new QAxes();
    private static final int[] UNSTICK={2,0,0,2,-2,0,0,-2,2,2,-2,2,2,-2,-2,-2};
    private float dt;
    QPhysics(QGame game){q=game;g=q.g;gravityField=q.vm.field("gravity");}
    private float get(int e,int field){return q.get(e,field);}
    private void add(int e,int field,float dx){q.set(e,field,get(e,field)+dx);}
    private void advance(int e,int field,int vel){
        for(int i=0;i<3;i++)add(e,field+i,dt*get(e,vel+i));
    }
    private void gravity(int e){
        float scale=gravityField<0?1:get(e,gravityField);
        add(e,18,-(scale==0?1:scale)*q.gravity*dt);
    }
    private boolean think(int e){
        float next=get(e,46);
        if(next<=0||next>q.time+dt)return true;
        q.set(e,46,0);
        q.run(q.raw(e,44),e,0,Math.max(next,q.time));
        return !q.free[e];
    }
    private void check(int e){
        for(int i=0;i<3;i++){
            float v=get(e,16+i),p=get(e,10+i);
            q.set(e,16+i,Float.isNaN(v)||Float.isInfinite(v)?0:Math.max(-2000,Math.min(2000,v)));
            if(Float.isNaN(p)||Float.isInfinite(p))q.set(e,10+i,0);
        }
    }
    private float stop(float v){return v>-.1f&&v<.1f?0:v;}
    private int slide(int e,float interval,boolean saveWall){
        float px=get(e,16),py=get(e,17),pz=get(e,18),ox=px,oy=py,oz=pz;
        int count=0,blocked=0;
        for(int bump=0;bump<4;bump++){
            float vx=get(e,16),vy=get(e,17),vz=get(e,18);
            if(vx==0&&vy==0&&vz==0)break;
            QTrace t=q.displace(e,vx*interval,vy*interval,vz*interval,0);
            if(t.allsolid){q.vector(e,16,0,0,0);return 3;}
            if(t.fraction>0){
                q.vector(e,10,t.x,t.y,t.z);ox=vx;oy=vy;oz=vz;count=0;
            }
            if(t.fraction==1)break;
            if(t.ent<0)throw new RuntimeException("SV_FlyMove: no hit entity");
            if(t.nz>.7f){blocked|=1;if(get(t.ent,9)==4)q.ground(e,t.ent);}
            if(t.nz==0){blocked|=2;if(saveWall)wall.copy(t);}
            interval-=interval*t.fraction;
            planes[count++]=t.nx;planes[count++]=t.ny;planes[count++]=t.nz;
            q.impact(e,t.ent);
            if(q.free[e])break;
            int i;
            for(i=0;i<count;i+=3){
                float dx=planes[i],dy=planes[i+1],dz=planes[i+2],d=dx*ox+dy*oy+dz*oz;
                vx=stop(ox-d*dx);vy=stop(oy-d*dy);vz=stop(oz-d*dz);
                int j;
                for(j=0;j<count;j+=3)
                    if(j!=i&&vx*planes[j]+vy*planes[j+1]+vz*planes[j+2]<0)break;
                if(j==count)break;
            }
            if(i==count){
                if(count!=6){q.vector(e,16,0,0,0);return 7;}
                float dx=planes[1]*planes[5]-planes[2]*planes[4];
                float dy=planes[2]*planes[3]-planes[0]*planes[5];
                float dz=planes[0]*planes[4]-planes[1]*planes[3];
                float d=dx*get(e,16)+dy*get(e,17)+dz*get(e,18);
                vx=dx*d;vy=dy*d;vz=dz*d;
            }
            if(vx*px+vy*py+vz*pz<=0){q.vector(e,16,0,0,0);return blocked;}
            q.vector(e,16,vx,vy,vz);
        }
        return blocked;
    }
    private QTrace push(int e,float dx,float dy,float dz){
        int type=get(e,8)==9?2:get(e,9)<=1?1:0;
        pushed.copy(q.displace(e,dx,dy,dz,type));
        q.vector(e,10,pushed.x,pushed.y,pushed.z);
        q.link(e,true);
        if(pushed.ent>=0)q.impact(e,pushed.ent);
        return pushed;
    }
    private boolean stuck(int e){return q.displace(e,0,0,0,0).startsolid;}
    private void unstick(int e){
        if(!stuck(e)){q.copy(e,10,13);return;}
        float x=get(e,10),y=get(e,11),z=get(e,12);
        q.copy(e,13,10);
        if(!stuck(e)){q.link(e,true);return;}
        for(int k=0;k<18;k++)for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            q.vector(e,10,x+i,y+j,z+k);
            if(!stuck(e)){q.link(e,true);return;}
        }
        q.vector(e,10,x,y,z);
    }
    private int nudge(int e,float vx,float vy){
        float x=get(e,10),y=get(e,11),z=get(e,12);
        for(int i=0;i<16;i+=2){
            push(e,UNSTICK[i],UNSTICK[i+1],0);q.vector(e,16,vx,vy,0);
            int clip=slide(e,.1f,true);
            if(Math.abs(x-get(e,10))>4||Math.abs(y-get(e,11))>4)return clip;
            q.vector(e,10,x,y,z);
        }
        q.vector(e,16,0,0,0);return 7;
    }
    private boolean water(int e){
        float x=get(e,10),y=get(e,11),z=get(e,12);
        int c=q.contents(x,y,z+get(e,35)+1);
        int level=0;
        if(c<=-3){
            level=1;
            if(q.contents(x,y,z+(get(e,35)+get(e,38))*.5f)<=-3){
                level=2;
                if(q.contents(x,y,z+get(e,64))<=-3)level=3;
            }
        }
        q.set(e,83,level);q.set(e,84,level==0?-1:c);
        return level>1;
    }
    private void walk(int e){
        int flags=q.flags(e);
        q.set(e,76,flags&~512);
        float x=get(e,10),y=get(e,11),z=get(e,12),vx=get(e,16),vy=get(e,17),vz=get(e,18);
        int clip=slide(e,dt,true);
        if((clip&2)==0||((flags&512)==0&&get(e,83)==0)||get(e,8)!=3||(q.flags(e)&2048)!=0)return;
        float ax=get(e,10),ay=get(e,11),az=get(e,12),avx=get(e,16),avy=get(e,17),avz=get(e,18);
        q.vector(e,10,x,y,z);
        push(e,0,0,18);q.vector(e,16,vx,vy,0);
        clip=slide(e,dt,true);
        if(clip!=0&&Math.abs(y-get(e,11))<.03125f&&Math.abs(x-get(e,10))<.03125f)clip=nudge(e,vx,vy);
        if((clip&2)!=0){
            axes.set(get(e,70),get(e,71),get(e,72));
            float d=wall.nx*axes.fx+wall.ny*axes.fy+wall.nz*axes.fz+.5f;
            if(d<0){
                float into=wall.nx*get(e,16)+wall.ny*get(e,17)+wall.nz*get(e,18);
                q.set(e,16,(get(e,16)-wall.nx*into)*(1+d));
                q.set(e,17,(get(e,17)-wall.ny*into)*(1+d));
            }
        }
        QTrace down=push(e,0,0,-18+vz*dt);
        if(down.nz>.7f){if(get(e,9)==4)q.ground(e,down.ent);}
        else{q.vector(e,10,ax,ay,az);q.vector(e,16,avx,avy,avz);}
    }
    private void client(){
        q.run(g[84],1,g[29],q.time);
        check(1);
        int type=(int)get(1,8);
        if(type==6||type==10)toss(1);
        else{
            if(!think(1))return;
            switch(type){
            case 0:break;
            case 3:
                if(!water(1)&&(q.flags(1)&2048)==0)gravity(1);
                unstick(1);walk(1);break;
            case 5:slide(1,dt,false);break;
            case 8:advance(1,10,16);break;
            default:throw new RuntimeException("bad client movetype "+type);
            }
        }
        q.link(1,true);
        q.run(g[85],1,g[29],q.time);
    }
    private void sound(int e,String name){q.events.play(name,e,0,get(e,10),get(e,11),get(e,12),1,1);}
    private void transition(int e){
        int c=q.contents(get(e,10),get(e,11),get(e,12)),old=(int)get(e,84);
        if(old==0){q.set(e,84,c);q.set(e,83,1);return;}
        if((c<=-3)==(old==-1))sound(e,"misc/h2ohit1.wav");
        q.set(e,84,c<=-3?c:-1);q.set(e,83,c<=-3?1:c);
    }
    private void toss(int e){
        if(!think(e)||(q.flags(e)&512)!=0)return;
        check(e);int type=(int)get(e,8);
        if(type!=5&&type!=9)gravity(e);
        advance(e,19,22);
        QTrace t=push(e,dt*get(e,16),dt*get(e,17),dt*get(e,18));
        if(t.fraction==1||q.free[e])return;
        boolean bounce=get(e,8)==10;
        float back=(get(e,16)*t.nx+get(e,17)*t.ny+get(e,18)*t.nz)*(bounce?1.5f:1);
        q.vector(e,16,stop(get(e,16)-back*t.nx),stop(get(e,17)-back*t.ny),stop(get(e,18)-back*t.nz));
        if(t.nz>.7f&&(get(e,18)<60||!bounce)){
            q.ground(e,t.ent);q.vector(e,16,0,0,0);q.vector(e,22,0,0,0);
        }
        transition(e);
    }
    private void step(int e){
        if((q.flags(e)&515)==0){
            boolean hit=get(e,18)<-.1f*q.gravity;
            gravity(e);check(e);slide(e,dt,false);q.link(e,true);
            if(hit&&(q.flags(e)&512)!=0)sound(e,"demon/dland2.wav");
        }
        think(e);transition(e);
    }
    private void movePusher(int p,float amount){
        float dx=get(p,16)*amount,dy=get(p,17)*amount,dz=get(p,18)*amount;
        add(p,7,amount);
        if(dx==0&&dy==0&&dz==0)return;
        float x=get(p,10),y=get(p,11),z=get(p,12);
        q.vector(p,10,x+dx,y+dy,z+dz);q.link(p,false);
        int n=0;
        for(int i=1;i<q.numEdicts;i++){
            int type=(int)get(i,8);
            if(q.free[i]||type==7||type==0||type==8)continue;
            if((q.flags(i)&512)==0||q.raw(i,47)!=p){
                if(get(i,1)>=get(p,4)||get(i,2)>=get(p,5)||get(i,3)>=get(p,6)||
                   get(i,4)<=get(p,1)||get(i,5)<=get(p,2)||get(i,6)<=get(p,3)||!stuck(i))continue;
            }
            if(type!=3)q.set(i,76,q.flags(i)&~512);
            int o=3*n;
            movedFrom[o]=get(i,10);movedFrom[o+1]=get(i,11);movedFrom[o+2]=get(i,12);
            moved[n++]=i;
            q.set(p,9,0);push(i,dx,dy,dz);q.set(p,9,4);
            if(!stuck(i)||get(i,33)==get(i,36))continue;
            if(get(i,9)<=1){q.set(i,33,0);q.set(i,34,0);q.copy(i,33,36);continue;}
            q.vector(i,10,movedFrom[o],movedFrom[o+1],movedFrom[o+2]);q.link(i,true);
            q.vector(p,10,x,y,z);q.link(p,false);add(p,7,-amount);
            if(q.raw(p,45)!=0)q.run(q.raw(p,45),p,i,q.vm.f(31));
            for(int j=0;j<n;j++){
                int k=j*3;q.vector(moved[j],10,movedFrom[k],movedFrom[k+1],movedFrom[k+2]);q.link(moved[j],false);
            }
            return;
        }
    }
    private void pusher(int e){
        float old=get(e,7),next=get(e,46);
        float move=next<old+dt?Math.max(0,next-old):dt;
        if(move>0)movePusher(e,move);
        if(next>old&&next<=get(e,7)){
            q.set(e,46,0);q.run(q.raw(e,44),e,0,q.time);
        }
    }
    void tick(float interval,boolean connected){
        dt=interval;q.vm.set(32,dt);
        q.run(g[83],0,0,q.time);
        for(int i=0;i<q.numEdicts;i++){
            if(q.free[i])continue;
            if(q.vm.f(33)!=0)q.link(i,true);
            if(i==1){if(connected)client();continue;}
            int type=(int)get(i,8);
            switch(type){
            case 0:think(i);break;
            case 4:step(i);break;
            case 5:case 6:case 9:case 10:toss(i);break;
            case 7:pusher(i);break;
            case 8:
                if(think(i)){advance(i,19,22);advance(i,10,16);q.link(i,false);}
                break;
            default:throw new RuntimeException("bad movetype "+type+" on "+q.text(i,28));
            }
        }
        if(q.vm.f(33)!=0)q.vm.set(33,q.vm.f(33)-1);
        q.time+=dt;
    }
}

