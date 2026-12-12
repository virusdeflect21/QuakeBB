/* GPL-2.0-or-later. Desktop differential fixture, not part of the game.
 * Compile alongside the unmodified WinQuake source files. This supplies
 * scalar scenario inputs and deterministic traces for isolated SV_User*
 * tests, not server physics, live map collisions or device performance. */
#include "quakedef.h"

double host_frametime;
server_t sv;
client_t client;
client_t *host_client=&client;
client_static_t cls;
client_state_t cl;
static edict_t player;
static int scenario, rays;
extern cvar_t sv_edgefriction, sv_idealpitchscale, sv_maxspeed, sv_accelerate;
extern cvar_t cl_rollspeed, cl_rollangle, cl_bob, cl_bobcycle, cl_bobup;
extern kbutton_t in_forward, in_back, in_left, in_right, in_moveleft, in_moveright;
extern kbutton_t in_up, in_down, in_lookup, in_lookdown;
extern float V_CalcBob(void);
extern void SV_ClientThink(void);
cvar_t sv_friction,sv_stopspeed;

void Sys_Error(char *error,...) { abort(); }
void Q_memset(void *dst,int fill,int count) { memset(dst,fill,count); }
trace_t SV_Move(vec3_t start,vec3_t mins,vec3_t maxs,vec3_t end,int type,edict_t *skip) {
    trace_t t={0};
    int h=scenario%5;
    ++rays;
    if (start[2]-end[2]<100) t.fraction=scenario%3==0 ? 1.0f : 0.125f;
    else if (h==4) t.allsolid=true;
    else if (h==3) t.fraction=1;
    else t.fraction=0.5f-(h-1)*rays/32.0f;
    return t;
}
int main(void) {
    int i,j;
    kbutton_t *keys[]={&in_forward,&in_back,&in_left,&in_right,&in_moveleft,
                       &in_moveright,&in_up,&in_down,&in_lookup,&in_lookdown,&in_strafe,&in_speed,&in_klook};
    int states[]={0,1,3,4,6,7};
    sv_player=&player;
    sv.time=1;
    cls.signon=SIGNONS;
    sv_maxspeed.value=320; sv_accelerate.value=10; sv_friction.value=4;
    sv_stopspeed.value=100; sv_edgefriction.value=2; sv_idealpitchscale.value=.8f;
    cl_rollspeed.value=200; cl_rollangle.value=2;
    cl_bob.value=.02f; cl_bobcycle.value=.6f; cl_bobup.value=.5f;
    cl_upspeed.value=200; cl_forwardspeed.value=200; cl_backspeed.value=200; cl_sidespeed.value=350;
    cl_movespeedkey.value=2; cl_yawspeed.value=140; cl_pitchspeed.value=150; cl_anglespeedkey.value=1.5f;
    for (i=0;i<360;i++) {
        entvars_t *v=&player.v;
        memset(v,0,sizeof(*v));
        scenario=i; rays=0;
        host_frametime=(float)((i%8+1)*.0125f);
        cl.time=i/32.0;
        cl.viewangles[0]=i%135-68;
        cl.viewangles[1]=i*31%360;
        cl.viewangles[2]=0;
        for (j=0;j<13;j++) keys[j]->state=states[(i*(j+1)+j+j/3)%6];
        CL_BaseMove(&client.cmd);
        for (j=0;j<3;j++) v->v_angle[j]=(signed char)((int)cl.viewangles[j]*256/360)*(360.f/256);
        client.cmd.forwardmove=(short)client.cmd.forwardmove;
        client.cmd.sidemove=(short)client.cmd.sidemove;
        client.cmd.upmove=(short)client.cmd.upmove;
        v->movetype=i%11==0 ? MOVETYPE_NOCLIP : i%17==0 ? MOVETYPE_FLY : MOVETYPE_WALK;
        v->health=i%19==0 ? 0 : 100;
        v->flags=(i%2 ? FL_ONGROUND : 0) | (i%23==0 ? FL_WATERJUMP : 0);
        v->idealpitch=7;
        v->teleport_time=i%7==0 ? 2 : 0;
        v->waterlevel=i%4==0 ? 3:0;
        v->angles[1]=i%360;
        v->angles[0]=i%52-20;
        v->angles[2]=i%18-9;
        v->mins[2]=-24; v->view_ofs[2]=22;
        v->movedir[0]=51; v->movedir[1]=161;
        for (j=0;j<3;j++) {
            cl.velocity[j]=v->velocity[j]=(i*19+107*j)%311-125;
            v->punchangle[j]=(i*3+j)%11-5;
        }
        SV_ClientThink();
        SV_SetIdealPitch();
        printf("%d %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %.9g %d\n",
            i,cl.viewangles[0],cl.viewangles[1],client.cmd.forwardmove,client.cmd.sidemove,client.cmd.upmove,
            v->velocity[0],v->velocity[1],v->velocity[2],v->angles[0],v->angles[1],v->angles[2],
            v->punchangle[0],v->punchangle[1],v->punchangle[2],v->idealpitch,v->flags,V_CalcBob(),rays);
    }
    return 0;
}
