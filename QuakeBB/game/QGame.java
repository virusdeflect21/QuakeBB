/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/**
 * In-process single player server: sv_main.c SV_SpawnServer, host_cmd.c
 * Host_Spawn_f and pr_edict.c. No map-specific spawn or gameplay logic.
 * All original progs callbacks run on the actual supplied bytecode.
 */
public final class QGame {
    public final QuakeVM vm;
    public Pak pak;
    public boolean restart;
    public int musicTrack;
    public float bonusTime;
    public final QMovement movement=new QMovement();
    public QGameEvents events=new QGameEvents();
    public final String[] models=new String[256], sounds=new String[256], lightStyles=new String[64];
    public final boolean[] free=new boolean[QuakeVM.MAX_EDICTS];
    final float[] freed=new float[QuakeVM.MAX_EDICTS];
    public final int[] parms=new int[16];
    public final int[] statics;
    public int numEdicts,numStatics,skill,intermission;
    public int inhibited,spawned,unknown;
    public float time,centerTime;
    /** Set in host parity tests to emulate WinQuake network sign-on. Zero for local direct connect. */
    public float signOnTick;
    public String center="",mapName,nextMap;
    public boolean fixView;
    public float gravity=800,aim=.93f;
    int seed=1;
    final int[] e,g;
    final int stride;
    final QBuiltin callbacks;
    final QPhysics physics;
    final QMonster monsters;
    final QSpatial world;
    QBspHull hull;

    public QGame(byte[] progs){
        vm=new QuakeVM(progs);
        stride=vm.stride;g=vm.globals;e=vm.entities;
        statics=new int[128*stride];
        world=new QSpatial(this);
        monsters=new QMonster(this);physics=new QPhysics(this);
        vm.builtins=callbacks=new QBuiltin(this);
    }
    public float get(int ent,int field){return QuakeVM.val(e[ent*stride+field]);}
    public void set(int ent,int field,float value){e[ent*stride+field]=QuakeVM.bits(value);}
    public int raw(int ent,int field){return e[ent*stride+field];}
    void put(int ent,int field,int word){e[ent*stride+field]=word;}
    public String text(int ent,int field){return vm.string(raw(ent,field));}
    void vector(int ent,int field,float a,float b,float c){
        set(ent,field,a);set(ent,field+1,b);set(ent,field+2,c);
    }
    void copy(int ent,int source,int dest){
        int p=ent*stride;System.arraycopy(e,p+source,e,p+dest,3);
    }
    int flags(int ent){return (int)get(ent,76);}
    void ground(int ent,int on){set(ent,76,flags(ent)|512);put(ent,47,on);}
    public float x(){return get(1,10)+get(1,62);}
    public float y(){return get(1,11)+get(1,63);}
    public float z(){return get(1,12)+get(1,64);}
    public float yaw(){return get(1,71);}
    public float pitch(){return get(1,70);}
    public float health(){return get(1,48);}
    public int ambient(int channel){return hull.ambient(hull.leaf(x(),y(),z()),channel);}
    public int contents(float x,float y,float z){return hull.contents(x,y,z);}
    public QTrace trace(float x,float y,float z,float ex,float ey,float ez,int type,int skip){
        return world.move(x,y,z,ex,ey,ez,type,skip,0,0,0,0,0,0);
    }
    QTrace sweep(int ent,float x,float y,float z,float ex,float ey,float ez,int type){
        return world.move(x,y,z,ex,ey,ez,type,ent,get(ent,33),get(ent,34),get(ent,35),get(ent,36),get(ent,37),get(ent,38));
    }
    QTrace displace(int ent,float dx,float dy,float dz,int type){
        float x=get(ent,10),y=get(ent,11),z=get(ent,12);
        return sweep(ent,x,y,z,x+dx,y+dy,z+dz,type);
    }
    // Win32 CRT rand() sequence. The original consumes a random value per host frame as well.
    int random(){seed=seed*214013+2531011;return (seed>>>16)&32767;}
    public void setSeed(int n){seed=n;}
    void clear(int ent){
        world.unlink(ent);
        int end=(ent+1)*stride;
        for(int k=end-stride;k<end;k++)e[k]=0;
        free[ent]=false;
    }
    int alloc(){
        int n;
        for(n=2;n<numEdicts;n++)if(free[n]&&(freed[n]<2||time-freed[n]>.5f))break;
        if(n>=free.length)throw new RuntimeException("ED_Alloc: no free edicts");
        if(n==numEdicts)numEdicts++;
        clear(n);return n;
    }
    void remove(int n){
        world.unlink(n);free[n]=true;freed[n]=time;
        put(n,29,0);put(n,59,0);put(n,0,0);put(n,77,0);put(n,31,0);put(n,30,0);
        vector(n,10,0,0,0);vector(n,19,0,0,0);set(n,46,-1);set(n,9,0);
    }
    void link(int ent,boolean touch){world.link(ent,touch);}
    void run(int fn,int self,int other,float when){
        g[28]=self;g[29]=other;vm.set(31,when);vm.execute(fn);
    }
    void touch(int ent,int other){
        int oldSelf=g[28],oldOther=g[29];
        run(raw(ent,42),ent,other,time);
        g[28]=oldSelf;g[29]=oldOther;
    }
    void impact(int a,int b){
        if(raw(a,42)!=0&&get(a,9)!=0)touch(a,b);
        if(raw(b,42)!=0&&get(b,9)!=0)touch(b,a);
    }
    private void syncView(boolean force){
        if(force||get(1,69)!=0){
            copy(1,19,70);set(1,69,0);fixView=true;
        }
    }
    public void load(byte[] bsp,String name,int difficulty){spawn(bsp,name,difficulty,false,0);}
    public void changeLevel(byte[] bsp,String name){
        run(g[91],1,0,time);System.arraycopy(g,43,parms,0,16);
        spawn(bsp,name,skill,true,g[38]);
    }
    private void spawn(byte[] bsp,String name,int difficulty,boolean carry,int serverflags){
        vm.reset();
        hull=new QBspHull(bsp);
        world.reset();callbacks.reset();
        for(int i=0;i<free.length;i++){free[i]=false;freed[i]=0;}
        for(int i=0;i<models.length;i++){models[i]=null;sounds[i]=null;}
        for(int i=0;i<lightStyles.length;i++)lightStyles[i]=null;
        spawned=inhibited=unknown=intermission=numStatics=0;
        centerTime=0;center="";nextMap=null;restart=false;bonusTime=0;musicTrack=0;
        time=1;numEdicts=2;mapName=name;skill=Math.max(0,Math.min(3,difficulty));
        sounds[0]=models[0]="";models[1]="maps/"+name+".bsp";
        for(int j=1;j<hull.count;j++)models[j+1]="*"+j;
        put(0,29,vm.addString(models[1]));set(0,0,1);set(0,8,7);set(0,9,4);
        vm.set(31,time);g[34]=vm.addString(name);g[38]=serverflags;
        // The first local _Host_Frame calls rand() before executing map.
        if(signOnTick>0&&signOnTick<=.1f)random();
        new QEntityParser(this).spawnAll();
        musicTrack=(int)get(0,100);
        vm.active=true;
        physics.tick(.1f,false);physics.tick(.1f,false);
        if(!carry){vm.execute(g[90]);System.arraycopy(g,43,parms,0,16);}
        // SetNewParms runs on connection, before Host_Spawn_f. A loopback WinQuake
        // server advances during prespawn and sign-on, even with no player.
        if(signOnTick>0&&signOnTick<=.1f){
            for(int t=0;t<3;t++){if(t!=0)random();physics.tick(signOnTick,false);}
        }
        clear(1);set(1,77,1);set(1,78,1);put(1,74,vm.addString("player"));
        System.arraycopy(parms,0,g,43,16);
        run(g[87],1,0,time);run(g[88],1,0,time);
        syncView(true);
    }
    public void prepareAfterSaveLoad(){
        world.reset();callbacks.reset();
        for(int i=0;i<numEdicts;i++){
            freed[i]=0;
            if(!free[i])link(i,false);
        }
        vm.set(31,time);vm.active=true;fixView=true;
        syncView(false);
    }
    public void frame(float dt,float forward,float side,float up,float yaw,float pitch,int buttons,int impulse){
        if(!(dt>0)||dt>0.101f)throw new IllegalArgumentException("bad server dt");
        random();
        movement.think(this,dt,forward,side,up,yaw,pitch,buttons,impulse);
        physics.tick(dt,true);
        movement.idealPitch(this);syncView(false);
        if(intermission==0&&centerTime!=0&&time-centerTime>=2){centerTime=0;center="";}
    }
}

