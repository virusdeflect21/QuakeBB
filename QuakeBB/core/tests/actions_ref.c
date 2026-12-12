/* SPDX-License-Identifier: GPL-2.0-or-later.
 * Local integration diagnostic linked with QuakeBB/tests desktop reference
 * objects, replacing only its entry point. No map or entity state is changed.
 */
#include "quakedef.h"
qboolean isDedicated = false;
static int spawned;
void QB_Record(int ignored) { spawned=1; }
int main(int argc,char **argv) {
    static quakeparms_t parms;
    char command[180];
    int f, signed_frames=0, neutral=0, tick=0;
    if(argc!=5 || strcmp(argv[1],"-basedir") || strcmp(argv[3],"+map") ||
       strlen(argv[2])>100 || strlen(argv[4])>16) return 9;
    parms.memsize=16*1024*1024;
    parms.membase=malloc(parms.memsize);
    if(!parms.membase) return 10;
    parms.basedir=argv[2]; COM_InitArgv(argc,argv);
    parms.argc=com_argc;parms.argv=com_argv;Host_Init(&parms);
    for (f=0;f<100;f++) {
        Host_Frame(.05f);
        if (spawned) neutral++;
        if (cls.signon==SIGNONS && ++signed_frames==10) break;
    }
    if (f==100 || !sv.active || !svs.clients[0].spawned || current_skill!=1) return 11;
    printf("\nREADY %d %.9g %.9g\n",neutral,sv.time,cl.time);
    Cvar_SetValue("cl_forwardspeed",200);
    Cvar_SetValue("cl_backspeed",200);
    while (fgets(command,sizeof(command),stdin) && ++tick<=128) {
        entvars_t *e;
        Cbuf_AddText(command);
        Host_Frame(.05f);
        if (!sv.active || !svs.clients[0].spawned || strcmp(sv.name,argv[4])) return 12;
        e=&svs.clients[0].edict->v;
        printf("\nTEST %d %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g\n",
            tick,e->origin[0],e->origin[1],e->origin[2],e->velocity[0],e->velocity[1],e->velocity[2],
            e->v_angle[0],e->v_angle[1],e->waterlevel,e->ammo_shells,e->health,
            svs.clients[0].cmd.forwardmove,svs.clients[0].cmd.sidemove,svs.clients[0].cmd.upmove,
            e->button0,e->button2,r_refdef.vieworg[2],r_refdef.viewangles[0],r_refdef.viewangles[1]);
    }
    /* Only read the next CRT values after the last simulation tick. */
    f=rand();
    printf("\nNEXT %d %d\n",f,rand());
    return 0;
}
