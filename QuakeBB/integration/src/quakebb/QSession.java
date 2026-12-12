/*
 * QuakeBB local single-player host integrating the WinQuake subsystem ports.
 * Source inspiration: WinQuake/host.c, host_cmd.c, screen.c, cl_main.c.
 * Original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;

public final class QSession implements QEngine, QPlatformState, QMenu.Host, QGfx.Read, QCommands.Scripts {
    public static final int WIDTH=320, HEIGHT=240, VIEW_HEIGHT=192;
    public interface Music { boolean play(int track, boolean loop); void stop(); void volume(int level); }
    private final QSound.Output output;
    private Music music;
    private float fov=-1;
    private final Runnable exit;
    private final QInput input=new QInput();
    private final QView view=new QView();
    private final QEffects effects=new QEffects();
    private final SoftwareRenderer renderer=new SoftwareRenderer(WIDTH,VIEW_HEIGHT);
    private final int[] ammo=new int[4];
    private final Object[] modelObjects=new Object[256];
    private final String[] styles=new String[64];
    private Pak pak;
    private SaveStore saves;
    private byte[] progs,palette,colormap;
    private QSound sound;
    private QGfx gfx;
    private QGfx.Pic backdrop;
    private QMenu menus;
    private QHud hud;
    private QOverlay overlay;
    private int lastIntermission;
    private float completedAt;
    private QConsole console;
    private QCommands commands;
    private QGame game;
    private String map, pendingMap, pendingError;
    private int loadSlot=-1, saveSlot=-1;
    private long now;
    private boolean consoleOpen, change, resetRequested, quitRequested;
    public QSession(QSound.Output soundOutput, Runnable onExit) { output=soundOutput; exit=onExit; }
    public void setMusic(Music music) { this.music=music; }
    public void init(Pak source,SaveStore store) throws IOException {
        pak=source; saves=store;
        progs=pak.load("progs.dat"); palette=pak.load("gfx/palette.lmp"); colormap=pak.load("gfx/colormap.lmp");
        gfx=new QGfx(pak.load("gfx.wad"),palette);
        backdrop=gfx.diskPic(this,"gfx/conback.lmp");
        hud=new QHud(gfx);
        overlay=new QOverlay(gfx,this);
        console=new QConsole(gfx,this);
        commands=new QCommands(console,this);
        menus=new QMenu(gfx,this,this);
        sound=new QSound(pak,output);
        commands.define("skill","1");
        commands.define("volume","0.7");
        commands.define("bgmvolume","1");
        commands.define("lookscale","1");
        commands.define("alwaysrun","0");
        commands.define("fov","90");
        commands.define("sv_gravity","800");
        register();
        console.print("QuakeBB\n");
    }
    private void register() {
        commands.add("map",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) {
                if(a.count()==2) { pendingMap=a.get(1); change=false; }
                else console.print("map <levelname>\n");
            }
        });
        commands.add("changelevel",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) {
                if(a.count()==2 && active()) { pendingMap=a.get(1); change=true; }
                else console.print("changelevel <levelname>\n");
            }
        });
        commands.add("restart",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { if(active()) { pendingMap=map; change=false; } }
        });
        commands.add("disconnect",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { resetRequested=true; }
        });
        commands.add("maxplayers",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { if(!"1".equals(a.get(1))) console.print("One local player.\n"); }
        });
        commands.add("impulse",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { input.impulse((int)numeric(a.get(1),0)); }
        });
        commands.add("save",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { saveSlot=slot(a.get(1)); if(saveSlot<0) console.print("save s0..s11\n"); }
        });
        commands.add("load",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { loadSlot=slot(a.get(1)); if(loadSlot<0) console.print("load s0..s11\n"); }
        });
        commands.add("toggleconsole",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { consoleOpen=!consoleOpen; input.clear(); }
        });
        commands.add("quit",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { quitRequested=true; }
        });
        commands.add("menu_multiplayer",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { notice("Network multiplayer not yet ported."); }
        });
        commands.add("menu_options",new QCommands.Command() {
            public void run(QCommands c,QCommands.Args a) { notice("Options menu not yet ported. Console: skill, volume, fov."); }
        });
    }
    private static int slot(String s) {
        if(s.length()<2 || s.charAt(0)!='s') return -1;
        try { int x=Integer.parseInt(s.substring(1));return x>=0 && x<12?x:-1; }
        catch(NumberFormatException e){return -1;}
    }
    private static float numeric(String s,float fallback) {
        try { float v=Float.parseFloat(s); return Float.isNaN(v)||Float.isInfinite(v)?fallback:v; }
        catch(NumberFormatException e){return fallback;}
    }
    public byte[] load(String path) throws IOException { return pak.load(path); }
    public String read(String path) throws IOException {
        int size=pak.size(path);
        if(size>8191) throw new IOException("console script exceeds command buffer");
        byte[] b=pak.load(path);
        char[] c=new char[b.length];
        for(int i=0;i<c.length;i++) c[i]=(char)(b[i]&255);
        return new String(c);
    }
    public boolean active() { return game!=null; }
    public boolean canSave() { return active()&&game.intermission==0&&game.get(1,48)>0; }
    public String saveDescription(int slot) throws IOException {
        byte[] bytes=saves.read(slot);
        if(bytes==null) return null;
        try { return QSave.header(bytes).comment; }
        catch(IOException bad) { return null; }
    }
    public float option(int i) {
        switch(i) {
        case 3:return (val("fov",90)-60)/60;
        case 4:return (val("lookscale",1)-0.5f)/1.5f;
        case 5:return val("bgmvolume",1);
        case 6:return val("volume",0.7f);
        case 7:return val("alwaysrun",0);
        default:return 0;
        }
    }
    private float val(String c,float d) {return numeric(commands.value(c),d);}
    public void adjust(int i,int dir) {
        if(i==2) {
            commands.set("fov","90");commands.set("lookscale","1");commands.set("volume","0.7");
            commands.set("bgmvolume","1");commands.set("alwaysrun","0");
        } else if(i==3) setBounded("fov",val("fov",90)+dir*5f,60,120);
        else if(i==4) setBounded("lookscale",val("lookscale",1)+dir*0.1f,0.5f,2);
        else if(i==5) setBounded("bgmvolume",val("bgmvolume",1)+dir*0.1f,0,1);
        else if(i==6) setBounded("volume",val("volume",0.7f)+dir*0.1f,0,1);
        else if(i==7) commands.set("alwaysrun",val("alwaysrun",0)>0?"0":"1");
    }
    private void setBounded(String name,float v,float lo,float hi) {
        commands.set(name,Float.toString(Math.max(lo,Math.min(hi,v))));
    }
    public void sound(String sample) { sound.local(sample); }
    public void command(String line) { commands.append(line); }
    public void quit() { quitRequested=true; }
    public String level() { return map; }
    public boolean textInput() { return consoleOpen; }
    public void suspended(boolean paused) { if(paused) input.clear(); }
    public void keyEvent(int key,boolean down) {
        if(!down) { input.keyEvent(key,false); return; }
        if(key==96) { consoleOpen=!consoleOpen; input.clear(); return; }
        if(consoleOpen) { console.key(key,commands); return; }
        if(menus.visible()) {
            try { menus.key(key); } catch(IOException error) { notice(error.toString()); }
            return;
        }
        if(key==27) { menus.openMain(); input.clear();return; }
        if(key=='q') { input.impulse(10);return; }
        if(key>='1'&&key<='8') { input.impulse(key-'0');return; }
        input.keyEvent(key,true);
    }
    private void notice(String text) {
        pendingError=text; console.print(text+"\n");
    }
    private void disconnect() {
        sound.stopAll(); if(music!=null)music.stop(); renderer.unload(); clearModels(); game=null; map=null; input.clear(); effects.reset(); view.reset();
    }
    private static String mapName(String name) throws IOException {
        if(name==null || name.length()==0 || name.length()>32) throw new IOException("invalid map name");
        for(int i=0;i<name.length();i++) {
            char c=name.charAt(i);
            if(!(c>='a'&&c<='z'||c>='0'&&c<='9'||c=='_')) throw new IOException("invalid map name");
        }
        return name;
    }
    private void loadLevel(String name,boolean keep,byte[] snapshot) throws IOException {
        name=mapName(name);
        QSave.Header header=snapshot==null?null:QSave.header(snapshot);
        byte[] bsp=pak.load("maps/"+name+".bsp");
        effects.reset();
        int skill=Math.max(0,Math.min(3,(int)(numeric(commands.value("skill"),1)+0.5f)));
        if(header!=null) skill=header.skill;
        sound.stopAll();
        QGame g = keep&&game!=null?game:new QGame(progs);
        g.pak=pak;
        g.events=new QGameEvents() {
            public void play(String s,int ent,int chan,float x,float y,float z,float volume,float attenuation) {
                sound.play(s,ent,chan,x,y,z,volume,attenuation);
            }
            public void ambient(String s,float x,float y,float z,float volume,float atten) {sound.ambient(s,x,y,z,volume,atten);}
            public void particle(float x,float y,float z,float dx,float dy,float dz,int color,int count) {
                effects.particle(x,y,z,dx,dy,dz,color,count);
            }
            public void tempEntity(int type,int entity,float x,float y,float z,float ex,float ey,float ez,int color,int count) {
                effects.tempEntity(type,entity,x,y,z,ex,ey,ez,color,count);
            }
            public void print(String s) {console.print(s);}
        };
        if(keep && game!=null) g.changeLevel(bsp,name);
        else g.load(bsp,name,skill);
        if(header!=null) {
            g.numEdicts=new QSave(progs,g.vm).apply(snapshot,g.free);
            g.time=header.time;
            for(int i=0;i<header.styles.length;i++) g.lightStyles[i]=header.styles[i];
            for(int i=0;i<header.spawn.length;i++) g.parms[i]=QuakeVM.bits(header.spawn[i]);
            g.prepareAfterSaveLoad();
        }
        clearModels();
        renderer.load(bsp,palette,colormap);
        loadModels(g);
        effects.bind(g,modelObjects);
        game=g;map=name;pendingError=null;fov=-1;lastIntermission=0;completedAt=0;
        if(music!=null && game.musicTrack>0)music.play(game.musicTrack,true);
        for(int i=0;i<styles.length;i++) styles[i]=null;
        input.clear();view.reset();view.calc(game,input,0);
        consoleOpen=false;menus.close();
    }
    private void saveGame(int slot) throws IOException {
        if(!canSave()) throw new IOException("Cannot save in the current game state");
        QSave.Header header=new QSave.Header();
        header.comment=map;header.map=map;header.skill=game.skill;header.time=game.time;
        for(int i=0;i<header.styles.length;i++) header.styles[i]=game.lightStyles[i];
        for(int i=0;i<header.spawn.length;i++) header.spawn[i]=QuakeVM.val(game.parms[i]);
        saves.write(slot,new QSave(progs,game.vm).encode(header,game.numEdicts,game.free));
        console.print("Saved s"+slot+".\n");
    }
    public void frame(int dtMillis,int[] rgb) throws IOException {
        int ms=Math.min(100,Math.max(0,dtMillis));
        float dt=ms*0.001f;
        now+=ms;
        commands.executeFrame();
        if(quitRequested) { quitRequested=false;if(exit!=null)exit.run();return; }
        if(resetRequested) {resetRequested=false;disconnect();}
        try {
            if(loadSlot>=0) {
                int s=loadSlot;loadSlot=-1;
                byte[] bytes=saves.read(s);
                if(bytes==null) throw new IOException("Unused save slot");
                loadLevel(QSave.header(bytes).map,false,bytes);
            }
            if(saveSlot>=0) {
                int s=saveSlot;saveSlot=-1;saveGame(s);
            }
            if(pendingMap!=null) {
                String attempt=pendingMap;pendingMap=null;
                loadLevel(attempt,change,null);
            }
        } catch(IOException error) { notice(error.toString());menus.openMain(); }
        sound.volume(numeric(commands.value("volume"),0.7f));
        if(music!=null)music.volume((int)(100*val("bgmvolume",1)));
        if(game!=null) {
            if(!menus.visible()&&!consoleOpen&&dt>0) {
                float look=Math.max(0.5f,Math.min(2,val("lookscale",1)));
                input.yawSpeed=140*look;input.pitchSpeed=150*look;
                input.forwardSpeed=input.backSpeed=val("alwaysrun",0)>0?400:200;
                input.move(dt);
                game.frame(dt,input.forward,input.side,input.up,input.yaw,input.pitch,input.buttons,input.impulse);
                if(game.nextMap!=null) {pendingMap=game.nextMap;change=!game.restart;game.nextMap=null;}
                view.calc(game,input,dt);
            }
            for(int i=0;i<styles.length;i++) {
                String s=game.lightStyles[i];
                if(s!=null && !s.equals(styles[i])) {renderer.setLightStyle(i,s);styles[i]=s;}
            }
            float newFov=Math.max(30,Math.min(125,numeric(commands.value("fov"),90)));
            if(newFov!=fov){renderer.setFov(newFov);fov=newFov;}
            effects.prepare(renderer,game,menus.visible()||consoleOpen?0:dt);
            renderer.render(rgb,view.x,view.y,view.z,view.pitch,view.yaw,view.roll,game.time);
            drawEntities(rgb);
            effects.draw(renderer);
            drawGun();
            renderer.finishView();
            if(game.intermission!=0&&lastIntermission==0) completedAt=game.time;
            lastIntermission=game.intermission;
            if(game.intermission==0) {
                for(int i=0;i<4;i++) ammo[i]=(int)game.get(1,54+i);
                hud.draw(rgb,WIDTH,HEIGHT,(int)game.get(1,58),(int)game.get(1,50),(int)game.get(1,48),
                    (int)game.get(1,82),(int)game.get(1,53),ammo,null,game.time,view.hurtFaceSeconds>0,true);
                if(!menus.visible()&&!consoleOpen)overlay.center(rgb,WIDTH,HEIGHT,game.center,9999);
            } else {
                for(int i=WIDTH*VIEW_HEIGHT;i<WIDTH*HEIGHT;i++) rgb[i]=0xff000000;
                if(game.intermission==1)
                    overlay.showIntermission(rgb,WIDTH,HEIGHT,(int)completedAt,global("found_secrets"),
                        global("total_secrets"),global("killed_monsters"),global("total_monsters"));
                else {
                    if(game.intermission==2) overlay.showFinale(rgb,WIDTH,HEIGHT);
                    overlay.center(rgb,WIDTH,HEIGHT,game.center,(int)(8*Math.max(0,game.time-game.centerTime)));
                }
            }
            view.palette.shift(rgb);
            double angle=view.yaw*Math.PI/180.0;
            sound.listener(1,view.x,view.y,view.z,(float)Math.sin(angle),-(float)Math.cos(angle),0);
            sound.leafAmbient(game.ambient(0),game.ambient(1),dt);
        } else {
            for(int i=0;i<rgb.length;i++) rgb[i]=0xff000000;
            gfx.pic(rgb,WIDTH,HEIGHT,0,(HEIGHT-backdrop.height)/2,backdrop,false);
        }
        if(menus.visible()) menus.draw(rgb,WIDTH,HEIGHT,now);
        if(consoleOpen) console.draw(rgb,WIDTH,HEIGHT,HEIGHT/2,now);
        if(pendingError!=null&&!consoleOpen)
            gfx.text(rgb,WIDTH,HEIGHT,8,HEIGHT-32,pendingError,false);
        sound.update();
    }
    private int global(String name) {int i=game.vm.global(name);return i<0?0:(int)game.vm.f(i);}
    private void clearModels() {for(int i=0;i<modelObjects.length;i++) modelObjects[i]=null;}
    private void loadModels(QGame g) throws IOException {
        for(int i=0;i<modelObjects.length;i++) modelObjects[i]=null;
        for(int i=2;i<g.models.length;i++) {
            String name=g.models[i];
            if(name==null||name.length()==0) continue;
            if(name.charAt(0)=='*') modelObjects[i]=new Integer((int)numeric(name.substring(1),-1));
            else if(name.endsWith(".mdl")) modelObjects[i]=new AliasModel(pak.load(name));
            else if(name.endsWith(".spr")) modelObjects[i]=new SpriteModel(pak.load(name));
            else if(name.endsWith(".bsp")) modelObjects[i]=new BrushModel(pak.load(name));
        }
    }
    private void drawModel(int id,float x,float y,float z,float pitch,float yaw,float roll,int frame,int skin,float sync) {
        if(id<2||id>=modelObjects.length)return;
        Object model=modelObjects[id];
        if(model instanceof Integer) {
            int brush=((Integer)model).intValue();
            if(brush>0&&brush<renderer.submodelCount()) renderer.brush(brush,x,y,z,frame);
        } else if(model instanceof AliasModel) {
            AliasModel alias=(AliasModel)model;
            if((alias.flags() & 8)!=0) yaw=QInput.anglemod(100*game.time);
            renderer.alias(alias,frame,skin,x,y,z,pitch,yaw,roll,-1,sync);
        }
        else if(model instanceof SpriteModel)
            renderer.sprite((SpriteModel)model,frame,x,y,z,pitch,yaw,roll,sync);
        else if(model instanceof BrushModel)
            renderer.brush((BrushModel)model,x,y,z,frame);
    }
    private void drawEntities(int[] rgb) {
        for(int e=2;e<game.numEdicts;e++) if(!game.free[e]) {
            int id=(int)game.get(e,0);
            if(id>=2) drawModel(id,game.get(e,10),game.get(e,11),game.get(e,12),
                game.get(e,19),game.get(e,20),game.get(e,21),(int)game.get(e,30),(int)game.get(e,31),effects.syncBase(e));
        }
        int stride=game.vm.stride;
        int[] statics=game.statics;
        for(int i=0;i<game.numStatics;i++) {
            int at=i*stride;
            drawModel((int)QuakeVM.val(statics[at]),QuakeVM.val(statics[at+10]),QuakeVM.val(statics[at+11]),
                QuakeVM.val(statics[at+12]),QuakeVM.val(statics[at+19]),QuakeVM.val(statics[at+20]),
                QuakeVM.val(statics[at+21]),(int)QuakeVM.val(statics[at+30]),(int)QuakeVM.val(statics[at+31]),0);
        }
    }
    private void drawGun() {
        if(game.intermission==0&&game.get(1,48)>0&&fov<=90&&(((int)game.get(1,58))&524288)==0) {
            String name=game.text(1,51);
            if(name!=null&&name.length()>0) for(int i=2;i<game.models.length;i++) {
                if(modelObjects[i] instanceof AliasModel && name.equals(game.models[i])) {
                    renderer.viewModel((AliasModel)modelObjects[i],(int)game.get(1,52),0,view.gunX,view.gunY,
                        view.gunZ,view.gunPitch,view.gunYaw,view.gunRoll,-1);
                    break;
                }
            }
        }
    }
    public void close() {
        if(sound!=null) sound.close();
        if(music!=null)music.stop();
        renderer.unload();
        pak=null;game=null;map=null;
    }
}










