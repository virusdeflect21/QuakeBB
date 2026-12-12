/*
 * QuakeBB: standalone original Quake main/single-player, save/load and help menu logic.
 * Based on WinQuake/menu.c. Original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;

public final class QMenu {
    public interface Host {
        boolean active();
        boolean canSave();
        String saveDescription(int slot) throws IOException;
        void sound(String sample);
        void command(String line);
        void quit();
        float option(int i);
        void adjust(int i,int dir);
    }
    public static final int NONE=0, MAIN=1, SINGLE=2, LOAD=3, SAVE=4, HELP=5, QUIT=6, NEW_GAME=7, OPTIONS=8, CONTROLS=9;
    private final QGfx gfx;
    private final QGfx.MainMenus menus;
    private final QGfx.Pic loadTitle, saveTitle, optionsTitle, plaque;
    private final QGfx.Pic[] help = new QGfx.Pic[6];
    private final String[] saves = new String[12];
    private final Host host;
    private int state=MAIN, mainCursor, soloCursor, slot, page, oldState, optionsCursor;
    public QMenu(QGfx gfx, QGfx.Read read, Host host) throws IOException {
        this.gfx=gfx; this.host=host;
        menus=new QGfx.MainMenus(gfx,read);
        plaque=gfx.diskPic(read,"gfx/qplaque.lmp");
        optionsTitle=gfx.diskPic(read,"gfx/p_option.lmp");
        loadTitle=gfx.diskPic(read,"gfx/p_load.lmp");
        saveTitle=gfx.diskPic(read,"gfx/p_save.lmp");
        for(int i=0;i<6;i++) help[i]=gfx.diskPic(read,"gfx/help"+i+".lmp");
    }
    public int state() { return state; }
    public boolean visible() { return state!=NONE; }
    public void openMain() { state=MAIN; }
    public void close() { state=NONE; }
    private void selectSound() { host.sound("misc/menu2.wav"); }
    private void moveSound() { host.sound("misc/menu1.wav"); }
    public boolean key(int key) throws IOException {
        if (state==NONE) return false;
        int delta=key==128||key==130?-1:key==129||key==131?1:0;
        switch(state) {
        case MAIN:
            if(key==27) close();
            else if(key==128||key==129) { mainCursor=(5+mainCursor+delta)%5; moveSound(); }
            else if(key==13) {
                selectSound();
                if(mainCursor==0) state=SINGLE;
                else if(mainCursor==1) host.command("menu_multiplayer\n");
                else if(mainCursor==2) state=OPTIONS;
                else if(mainCursor==3) { page=0; state=HELP; }
                else { oldState=state; state=QUIT; }
            }
            break;
        case SINGLE:
            if(key==27) state=MAIN;
            else if(key==128||key==129) { soloCursor=(3+soloCursor+delta)%3; moveSound(); }
            else if(key==13) {
                selectSound();
                if(soloCursor==0) {
                    if(host.active()) state=NEW_GAME;
                    else newGame();
                } else if(soloCursor==1 || host.canSave()) {
                    for(int i=0;i<saves.length;i++) saves[i]=host.saveDescription(i);
                    state=soloCursor==1?LOAD:SAVE;
                }
            }
            break;
        case SAVE:
        case LOAD:
            if(key==27) state=SINGLE;
            else if(delta!=0) { slot=(saves.length+slot+delta)%saves.length; moveSound(); }
            else if(key==13) {
                selectSound();
                if(state==SAVE || saves[slot]!=null) {
                    String cmd=(state==SAVE?"save":"load")+" s"+slot+"\n";
                    close(); host.command(cmd);
                }
            }
            break;
        case HELP:
            if(key==27) state=MAIN;
            else if(delta!=0) { page=(help.length+page-delta)%help.length; selectSound(); }
            break;
        case OPTIONS:
            if(key==27) state=MAIN;
            else if(key==128||key==129) {optionsCursor=(8+optionsCursor+delta)%8;moveSound();}
            else if(key==13&&optionsCursor==0) state=CONTROLS;
            else if(key==13&&optionsCursor==1) {close();host.command("toggleconsole\n");}
            else if(key==13||((key==130||key==131)&&optionsCursor>=3)) {
                host.sound("misc/menu3.wav");host.adjust(optionsCursor,key==130?-1:1);
            }
            break;
        case CONTROLS:
            if(key==27||key==13) state=OPTIONS;
            break;
        case QUIT:
            if(key=='y'||key=='Y') host.quit();
            else if(key=='n'||key=='N'||key==27) state=oldState;
            break;
        case NEW_GAME:
            if(key=='y'||key=='Y') newGame();
            else if(key=='n'||key=='N'||key==27) state=SINGLE;
            break;
        default: throw new IllegalStateException("menu");
        }
        return true;
    }
    private void newGame() {
        if(host.active()) host.command("disconnect\n");
        close();
        host.command("maxplayers 1\nmap start\n");
    }
    public void draw(int[] rgb,int w,int h,long nowMs) {
        if (state==NONE) return;
        int x=(w-320)>>1;
        switch(state) {
        case MAIN: menus.draw(gfx,rgb,w,h,false,mainCursor,nowMs); break;
        case SINGLE: menus.draw(gfx,rgb,w,h,true,soloCursor,nowMs); break;
        case LOAD:
        case SAVE:
            QGfx.Pic title=state==LOAD?loadTitle:saveTitle;
            gfx.pic(rgb,w,h,x+(320-title.width)/2,4,title,false);
            for(int i=0;i<saves.length;i++) {
                String description=saves[i];
                if(description==null) description="--- UNUSED SLOT ---";
                if(description.length()>39) description=description.substring(0,39);
                gfx.text(rgb,w,h,x+16,32+8*i,description.replace('_',' '),true);
            }
            gfx.glyph(rgb,w,h,x+8,32+8*slot,12+(int)((nowMs/250)&1));
            break;
        case HELP: gfx.pic(rgb,w,h,x,0,help[page],false); break;
        case OPTIONS:
        case CONTROLS:
            gfx.pic(rgb,w,h,x+16,4,plaque,true);
            gfx.pic(rgb,w,h,x+(320-optionsTitle.width)/2,4,optionsTitle,false);
            if(state==CONTROLS) {
                for(int i=0;i<CONTROL_LINES.length;i++)
                    gfx.text(rgb,w,h,x+16,40+i*10,CONTROL_LINES[i],i==0);
            } else {
                for(int i=0;i<OPTIONS_LINES.length;i++)
                    gfx.text(rgb,w,h,x+16,32+i*8,OPTIONS_LINES[i],true);
                for(int i=3;i<=6;i++) slider(rgb,w,h,x+220,32+i*8,host.option(i));
                gfx.text(rgb,w,h,x+220,88,host.option(7)>0?"on":"off",false);
                gfx.glyph(rgb,w,h,x+200,32+optionsCursor*8,12+(int)((nowMs/250)&1));
            }
            break;
        case QUIT:
            menus.draw(gfx,rgb,w,h,false,mainCursor,nowMs);
            gfx.text(rgb,w,h,x+56,156,"Are you sure you want to quit?",true);
            gfx.text(rgb,w,h,x+88,172,"Press Y or N",false);
            break;
        case NEW_GAME:
            menus.draw(gfx,rgb,w,h,true,soloCursor,nowMs);
            gfx.text(rgb,w,h,x+56,156,"Start a new game? (Y/N)",true);
            break;
        default: break;
        }
    }
    private static final String[] OPTIONS_LINES={
        "      Show controls","      Go to console","  Reset to defaults",
        "      Field of view","         Look speed","       Music volume","       Sound volume","         Always Run"
    };
    private static final String[] CONTROL_LINES={
        "BLACKBERRY KEYBOARD","W/S       Forward/back","A/D       Strafe","J/L       Turn",
        "I/K       Look up/down","H / Space Fire / Jump","Q / B     Cycle weapon / Run",
        "U/N       Swim up/down","M         Center view","O / P     Menu / Select",
        "C / #     Console / Close","V         Timing display"
    };
    private void slider(int[] rgb,int w,int h,int x,int y,float number) {
        float clamped=Math.min(1,Math.max(0,number));
        gfx.glyph(rgb,w,h,x-8,y,128);
        for(int i=0;i<10;i++)gfx.glyph(rgb,w,h,x+i*8,y,129);
        gfx.glyph(rgb,w,h,x+80,y,130);
        gfx.glyph(rgb,w,h,x+(int)(72*clamped),y,131);
    }
}

