/*
 * QuakeBB: base/registered Quake status bar graphics and inventory layout.
 * Based on WinQuake/sbar.c; original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;

public final class QHud {
    private final QGfx gfx;
    private final QGfx.Pic[][] digit = new QGfx.Pic[2][11];
    private final QGfx.Pic[][] weapon = new QGfx.Pic[7][7];
    private final QGfx.Pic[][] face = new QGfx.Pic[5][2];
    private final QGfx.Pic[] ammoIcon, armorIcon, itemIcon, sigil, specialFace;
    private final QGfx.Pic sbar, ibar, disc;

    public QHud(QGfx gfx) throws IOException {
        this.gfx = gfx;
        for (int type = 0; type < 2; type++) {
            String prefix = type == 0 ? "num_" : "anum_";
            for (int n = 0; n < 10; n++) digit[type][n] = gfx.wadPic(prefix + n);
            digit[type][10] = gfx.wadPic(prefix + "minus");
        }
        String[] kinds = {"shotgun","sshotgun","nailgun","snailgun","rlaunch","srlaunch","lightng"};
        for (int i=0; i<7; i++) {
            weapon[i][0]=gfx.wadPic("inv_" + kinds[i]);
            weapon[i][1]=gfx.wadPic("inv2_" + kinds[i]);
            for (int f=2; f<7; f++) weapon[i][f]=gfx.wadPic("inva" + (f-1) + "_" + kinds[i]);
        }
        for (int i=0; i<5; i++) {
            face[i][0]=gfx.wadPic("face" + (5-i));
            face[i][1]=gfx.wadPic("face_p" + (5-i));
        }
        ammoIcon=pics(new String[]{"sb_shells","sb_nails","sb_rocket","sb_cells"});
        armorIcon=pics(new String[]{"sb_armor1","sb_armor2","sb_armor3"});
        itemIcon=pics(new String[]{"sb_key1","sb_key2","sb_invis","sb_invuln","sb_suit","sb_quad"});
        sigil=pics(new String[]{"sb_sigil1","sb_sigil2","sb_sigil3","sb_sigil4"});
        specialFace=pics(new String[]{"face_invis","face_invul2","face_inv2","face_quad"});
        sbar=gfx.wadPic("sbar"); ibar=gfx.wadPic("ibar"); disc=gfx.wadPic("disc");
    }
    private QGfx.Pic[] pics(String[] names) throws IOException {
        QGfx.Pic[] p=new QGfx.Pic[names.length];
        for(int i=0;i<names.length;i++) p[i]=gfx.wadPic(names[i]);
        return p;
    }

    public void draw(int[] rgb, int w, int h, int items, int activeWeapon, int health,
        int armor, int currentAmmo, int[] inventoryAmmo, float[] acquiredAt, float t,
        boolean hurt, boolean inventory) {
        int x=(w-320)>>1, y=h-24;
        gfx.pic(rgb,w,h,x,y,sbar,false);
        if(inventory) {
            gfx.pic(rgb,w,h,x,y-24,ibar,false);
            for(int i=0;i<7;i++) if((items & (1<<i))!=0) {
                int age=acquiredAt==null?10:Math.max(0,(int)((t-acquiredAt[i])*10));
                int f=age>=10?(activeWeapon==(1<<i)?1:0):(age%5)+2;
                gfx.pic(rgb,w,h,x+i*24,y-16,weapon[i][f],false);
            }
            for (int i=0; i<4; i++) {
                int v=inventoryAmmo==null?0:Math.max(0,Math.min(999,inventoryAmmo[i]));
                int left=x+(6*i+1)*8-2;
                if(v>=100) gfx.glyph(rgb,w,h,left,y-24,18+v/100);
                if(v>=10) gfx.glyph(rgb,w,h,left+8,y-24,18+(v/10)%10);
                gfx.glyph(rgb,w,h,left+16,y-24,18+(v%10));
            }
            for(int i=0;i<6;i++) if((items & (1<<(17+i)))!=0)
                gfx.pic(rgb,w,h,x+192+i*16,y-16,itemIcon[i],false);
            for(int i=0;i<4;i++) if((items & (1<<(28+i)))!=0)
                gfx.pic(rgb,w,h,x+288+i*8,y-16,sigil[i],false);
        }
        boolean inv=(items & 1048576)!=0, invisible=(items & 524288)!=0;
        if (inv) {
            number(rgb,w,h,x+24,y,666,true);
            gfx.pic(rgb,w,h,x,y,disc,false);
        } else {
            number(rgb,w,h,x+24,y,armor,armor<=25);
            for(int i=2;i>=0;i--) if((items & (8192<<i))!=0) {
                gfx.pic(rgb,w,h,x,y,armorIcon[i],false); break;
            }
        }
        QGfx.Pic f = invisible && inv ? specialFace[2] : (items & 4194304)!=0 ? specialFace[3] :
            invisible ? specialFace[0] : inv ? specialFace[1] : face[Math.max(0,Math.min(4,health/20))][hurt?1:0];
        gfx.pic(rgb,w,h,x+112,y,f,false);
        number(rgb,w,h,x+136,y,health,health<=25);
        for(int i=0;i<4;i++) if((items & (256<<i))!=0) {
            gfx.pic(rgb,w,h,x+224,y,ammoIcon[i],false); break;
        }
        number(rgb,w,h,x+248,y,currentAmmo,currentAmmo<=10);
    }
    private void number(int[] rgb,int w,int h,int x,int y,int value,boolean alternate) {
        int n=value<0?-(value%1000):value%1000;
        int d=value<=-100||value>=100?3:value<=-1||value>=10?2:1;
        int step=24, a=alternate?1:0;
        x+=(3-d)*step;
        if(value<0 && value>-100) { gfx.pic(rgb,w,h,x,y,digit[a][10],true); x+=step; d--; }
        while(d>0) {
            int divisor=d==3?100:d==2?10:1;
            gfx.pic(rgb,w,h,x,y,digit[a][n/divisor],true);
            n %= divisor;
            x+=step; d--;
        }
    }
}
