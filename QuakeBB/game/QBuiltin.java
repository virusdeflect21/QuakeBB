/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/** Direct single-player implementation of the WinQuake pr_cmds.c table. */
final class QBuiltin implements QuakeVM.Builtins {
    final QGame q;
    final QuakeVM vm;
    final int[] g;
    final QAxes axes=new QAxes();
    final QMessages messages;
    private final byte[] fileHeader=new byte[124];
    private final float[] extents=new float[256*6];
    private int checkLeaf;
    private float lastCheck;
    QBuiltin(QGame game){q=game;vm=q.vm;g=q.g;messages=new QMessages(q);}
    void reset(){lastCheck=0;checkLeaf=0;messages.reset();}
    private String s(int slot){return vm.string(g[slot]);}
    private String args(int start,int n){
        if(start==n-1)return s(4+3*start);
        StringBuffer sb=new StringBuffer();
        for(int i=start;i<n;i++)sb.append(s(4+3*i));
        return sb.toString();
    }
    private void vec(int i,float x,float y,float z){
        vm.set(i,x);vm.set(i+1,y);vm.set(i+2,z);
    }
    private void normalize(float x,float y,float z){
        float len=QAxes.length(x,y,z),inv=len==0?0:1/len;
        vec(1,x*inv,y*inv,z*inv);
    }
    private void makevectors(){
        axes.set(vm.f(4),vm.f(5),vm.f(6));
        vec(59,axes.fx,axes.fy,axes.fz); vec(65,axes.rx,axes.ry,axes.rz);
        vec(62,axes.ry*axes.fz-axes.rz*axes.fy,axes.rz*axes.fx-axes.rx*axes.fz,axes.rx*axes.fy-axes.ry*axes.fx);
    }
    // CLDC Math has no atan2. Reduce to |u|<=sqrt(2)-1 before evaluation.
    static int degrees(float y,float x){
        if(x==0&&y==0)return 0;
        double ax=Math.abs(x),ay=Math.abs(y),u=Math.min(ax,ay)/Math.max(ax,ay);
        double a=0;
        if(u>.414213562373095){a=Math.PI/4;u=(u-1)/(u+1);}
        double square=u*u,r=0;
        for(int i=31;i>=1;i-=2)r=1.0/i-r*square;
        a+=r*u;
        if(ay>ax)a=Math.PI/2-a;
        if(x<0)a=Math.PI-a;
        int result=(int)((y<0?-a:a)*180/Math.PI);
        return result<0?result+360:result;
    }
    private void precache(String[] cache){
        g[1]=g[4];String name=s(4);
        if(vm.active||name.length()==0||name.charAt(0)<=' ')throw new RuntimeException("invalid precache "+name);
        for(int i=0;i<cache.length;i++){
            if(cache[i]==null){
                cache[i]=name;
                if(cache==q.models)bounds(i,name);
                return;
            }
            if(name.equals(cache[i]))return;
        }
        throw new RuntimeException("precache overflow");
    }
    private void bounds(int i,String name){
        int p=i*6;
        if(name.endsWith(".bsp")&&q.pak!=null){
            try{
                q.pak.read(name,0,fileHeader,0,124);
                int offset=QuakeVM.le(fileHeader,116);
                q.pak.read(name,offset,fileHeader,0,24);
                for(int k=0;k<6;k++)extents[p+k]=QuakeVM.val(QuakeVM.le(fileHeader,k*4))+(k<3?-1:1);
            }catch(java.io.IOException ex){throw new RuntimeException("model bounds "+name+": "+ex);}
        }else if(name.endsWith(".spr")&&q.pak!=null){
            try{
                q.pak.read(name,0,fileHeader,0,24);
                float w=QuakeVM.le(fileHeader,16)/2,h=QuakeVM.le(fileHeader,20)/2;
                extents[p]=extents[p+1]=-w;extents[p+2]=-h;
                extents[p+3]=extents[p+4]=w;extents[p+5]=h;
            }catch(java.io.IOException ex){throw new RuntimeException("sprite bounds "+name+": "+ex);}
        }else for(int k=0;k<6;k++)extents[p+k]=k<3?-16:16;
    }
    private void size(int ent,int model){
        for(int i=0;i<3;i++){
            float a,b;
            if(model<0){a=vm.f(7+i);b=vm.f(10+i);}
            else if(model==0){a=b=0;}
            else if(model<=q.hull.count){a=q.hull.bound(model-1,i);b=q.hull.bound(model-1,i+3);}
            else{a=extents[6*model+i];b=extents[6*model+i+3];}
            if(a>b)throw new IllegalArgumentException("backwards entity bounds");
            q.set(ent,33+i,a);q.set(ent,36+i,b);q.set(ent,39+i,b-a);
        }
        q.link(ent,false);
    }
    private void setmodel(int ent){
        String model=s(7);int i=0;
        while(i<q.models.length&&q.models[i]!=null&&!model.equals(q.models[i]))i++;
        if(i==q.models.length||q.models[i]==null)throw new RuntimeException("no precache "+model);
        q.put(ent,29,g[7]);q.set(ent,0,i);size(ent,i);
    }
    private float coord(int ent,int axis){
        return q.get(ent,10+axis)+.5f*(q.get(ent,33+axis)+q.get(ent,36+axis));
    }
    private void findRadius(){
        int chain=0;
        for(int i=1;i<q.numEdicts;i++){
            if(q.free[i]||q.get(i,9)==0)continue;
            if(QAxes.length(vm.f(4)-coord(i,0),vm.f(5)-coord(i,1),vm.f(6)-coord(i,2))>vm.f(7))continue;
            q.put(i,60,chain);chain=i;
        }
        g[1]=chain;
    }
    private int checkclient(int self){
        if(q.time-lastCheck>=.1f){checkLeaf=q.hull.leaf(q.x(),q.y(),q.z());lastCheck=q.time;}
        if(q.free[1]||q.health()<=0)return 0;
        int leaf=q.hull.leaf(q.get(self,10)+q.get(self,62),q.get(self,11)+q.get(self,63),q.get(self,12)+q.get(self,64));
        return q.hull.visible(checkLeaf,leaf)?1:0;
    }
    private void trace(){
        QTrace t=q.trace(vm.f(4),vm.f(5),vm.f(6),vm.f(7),vm.f(8),vm.f(9),(int)vm.f(10),g[13]);
        vm.set(68,t.allsolid?1:0);vm.set(69,t.startsolid?1:0);vm.set(70,t.fraction);
        vec(71,t.x,t.y,t.z);vec(74,t.nx,t.ny,t.nz);vm.set(77,t.dist);
        g[78]=Math.max(t.ent,0);vm.set(79,t.inopen?1:0);vm.set(80,t.inwater?1:0);
    }
    private void aim(int self){
        float x=q.get(self,10),y=q.get(self,11),z=q.get(self,12)+20;
        float a=vm.f(59),b=vm.f(60),c=vm.f(61);vec(1,a,b,c);
        QTrace tr=q.trace(x,y,z,x+a*2048,y+b*2048,z+c*2048,0,self);
        if(tr.ent>0&&q.get(tr.ent,59)==2)return;
        float best=q.aim;int target=0;
        for(int i=1;i<q.numEdicts;i++){
            if(i==self||q.free[i]||q.get(i,59)!=2)continue;
            float tx=coord(i,0),ty=coord(i,1),tz=coord(i,2);
            float dx=tx-x,dy=ty-y,dz=tz-z,length=QAxes.length(dx,dy,dz);
            float dot=length==0?0:(dx*a+dy*b+dz*c)/length;
            if(dot<best)continue;
            if(q.trace(x,y,z,tx,ty,tz,0,self).ent==i){target=i;best=dot;}
        }
        if(target!=0){
            float dx=q.get(target,10)-x,dy=q.get(target,11)-y,dz=q.get(target,12)-q.get(self,12);
            float d=dx*a+dy*b+dz*c;normalize(d*a,d*b,dz);
        }
    }
    private String fixed(float value){
        int scaled=(int)(Math.abs(value)*10+.5f);
        String v=(value<0?"-":"")+(scaled/10)+"."+(scaled%10);
        while(v.length()<5)v=" "+v;
        return v;
    }
    private void cvarSet(String name,String text){
        float f=QEntityParser.number(text);
        if("skill".equals(name))q.skill=Math.max(0,Math.min(3,(int)(f+.5f)));
        else if("sv_gravity".equals(name))q.gravity=f;
        else if("sv_aim".equals(name))q.aim=f;
    }
    private float cvar(String name){
        if("skill".equals(name))return q.skill;
        if("sv_gravity".equals(name))return q.gravity;
        if("sv_aim".equals(name))return q.aim;
        // Shareware, single-player defaults (registered, deathmatch, teamplay,
        // timelimit, fraglimit, noexit, samelevel and temp1 are all zero).
        return 0;
    }
    public void builtin(int op,int count){
        int a=g[4],self=g[28];
        float x=vm.f(4),y=vm.f(5),z=vm.f(6);
        switch(op){
        case 1:makevectors();break;
        case 2:q.vector(a,10,vm.f(7),vm.f(8),vm.f(9));q.link(a,false);break;
        case 3:setmodel(a);break;
        case 4:size(a,-1);break;
        case 6:throw new RuntimeException("QuakeC break");
        case 7:vm.set(1,q.random()/32767f);break;
        case 8:q.events.play(s(10),a,(int)vm.f(7),coord(a,0),coord(a,1),coord(a,2),vm.f(13),vm.f(16));break;
        case 9:normalize(x,y,z);break;
        case 10:case 11:throw new RuntimeException("QuakeC "+q.text(self,28)+" "+args(0,count));
        case 12:vm.set(1,QAxes.length(x,y,z));break;
        case 13:vm.set(1,degrees(y,x));break;
        case 14:g[1]=q.alloc();break;
        case 15:q.remove(a);break;
        case 16:trace();break;
        case 17:g[1]=checkclient(self);break;
        case 18:{
            String target=s(10);g[1]=0;
            for(int i=a+1;i<q.numEdicts;i++)if(!q.free[i]&&target.equals(q.text(i,g[7]))){g[1]=i;break;}
            break;
        }
        case 19:case 76:precache(q.sounds);break;
        case 20:case 75:precache(q.models);break;
        case 21:if(a==1)messages.command(s(7));break;
        case 22:findRadius();break;
        case 23:case 25:q.events.print(args(0,count));break;
        case 24:if(a==1)q.events.print(args(1,count));break;
        case 26:g[1]=vm.tempString(x==(int)x?Integer.toString((int)x):fixed(x));break;
        case 27:g[1]=vm.tempString("'"+fixed(x)+" "+fixed(y)+" "+fixed(z)+"'");break;
        case 28:case 29:case 30:case 31:throw new RuntimeException("unsupported QuakeC debugger builtin "+op);
        case 32:{
            boolean ok=(q.flags(self)&515)!=0&&q.monsters.step(self,x,vm.f(7),true);
            g[28]=self;vm.set(1,ok?1:0);break;
        }
        case 34:{
            QTrace t=q.displace(self,0,0,-256,0);
            if(t.fraction==1||t.allsolid)vm.set(1,0);
            else{q.vector(self,10,t.x,t.y,t.z);q.link(self,false);q.ground(self,t.ent);vm.set(1,1);}break;
        }
        case 35:q.lightStyles[(int)x]=s(7);break;
        case 36:vm.set(1,(int)(x>0?x+.5:x-.5));break;
        case 37:vm.set(1,(float)Math.floor(x));break;
        case 38:vm.set(1,(float)Math.ceil(x));break;
        case 40:vm.set(1,q.monsters.bottom(a)?1:0);break;
        case 41:vm.set(1,q.hull.contents(x,y,z));break;
        case 43:vm.set(1,Math.abs(x));break;
        case 44:aim(a);break;
        case 45:vm.set(1,cvar(s(4)));break;
        case 46:messages.command(s(4));break;
        case 47:
            do{a++;}while(a<q.numEdicts&&q.free[a]);
            g[1]=a<q.numEdicts?a:0;break;
        case 48:q.events.particle(x,y,z,vm.f(7),vm.f(8),vm.f(9),(int)vm.f(10),(int)vm.f(13));break;
        case 49:q.monsters.turn(self);break;
        case 51:vec(1,x==0&&y==0?(z>0?90:270):degrees(z,QAxes.length(x,y,0)),degrees(y,x),0);break;
        case 52:case 53:case 54:case 55:case 56:case 57:case 58:case 59:
            messages.write((int)x,op,g[7]);break;
        case 67:q.monsters.goal(self,x);break;
        case 68:case 77:g[1]=g[4];break;
        case 69:
            System.arraycopy(q.e,a*q.stride,q.statics,q.numStatics*q.stride,q.stride);
            q.numStatics++;q.remove(a);break;
        case 70:if(q.nextMap==null)q.nextMap=s(4);break;
        case 72:cvarSet(s(4),s(7));break;
        case 73:if(a==1)messages.center(args(1,count));break;
        case 74:q.events.ambient(s(7),x,y,z,vm.f(10),vm.f(13));break;
        case 78:
            if(a!=1)throw new RuntimeException("setspawnparms: not a client");
            System.arraycopy(q.parms,0,g,43,16);break;
        default:throw new RuntimeException("bad builtin "+op);
        }
    }
}

