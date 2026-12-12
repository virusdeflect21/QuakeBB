/* SPDX-License-Identifier: GPL-2.0-or-later
 * Headless DESKTOP reference only. Links the local WinQuake C engine, not the port.
 * No screenshots, game data or hardcoded map geometry live in this fixture.
 */
#include "quakedef.h"

extern unsigned char vid_buffer[];
extern float xscale, yscale, xcenter, ycenter;
extern int d_lightstylevalue[256];
qboolean isDedicated = false;

extern kbutton_t in_forward;
extern int current_skill;
static int spawned;

void QB_Record(int step)
{
    client_t *clt = &svs.clients[0];
    entvars_t *v = &clt->edict->v;
    spawned = 1;
    printf("\nQBPOS\t%s\t%d\t%.9g\t%d\t%d\t%d\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\n",
           sv.name, step, sv.time, current_skill, clt->spawned,
           (int)clt->cmd.forwardmove, v->origin[0], v->origin[1], v->origin[2],
           v->velocity[0], v->velocity[1], v->velocity[2], v->angles[0], v->angles[1],
           v->angles[2], v->v_angle[0], v->v_angle[1], v->v_angle[2], v->health,
           v->flags, v->waterlevel, v->items, v->currentammo, v->armorvalue, v->view_ofs[2]);
}

static unsigned fold(unsigned hash, const unsigned char *data, int count)
{
    while (count--) {
        hash ^= *data++;
        hash *= 16777619u;
    }
    return hash;
}

static unsigned next_random(unsigned *state)
{
    unsigned x = *state;
    x ^= x << 13;
    x ^= x >> 17;
    x ^= x << 5;
    return *state = x;
}

extern int R_LightPoint(vec3_t p);

static void entity_pose(const char *map, const char *kind, const entity_t *e)
{
    vec3_t p;
    if (!e || !e->model) return;
    VectorCopy(e->origin, p);
    printf("\nQBENT\t%s\t%s\t%s\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%d\t%d\t%.9g\t%d\t%d\n",
        map, kind, e->model->name, p[0], p[1], p[2], e->angles[0], e->angles[1],
        e->angles[2], e->frame, e->skinnum, e->syncbase, e->effects, R_LightPoint(p));
}

static void entities(const char *map)
{
    int i,j;
    for (i = 0; i < cl_numvisedicts; ++i) {
        const char *kind = "dynamic";
        const entity_t *e = cl_visedicts[i];
        if (e == &cl_entities[cl.viewentity]) continue;
        for (j = 0; j < i; ++j) if (e == cl_visedicts[j]) break;
        if (j < i) continue;
        for (j = 0; j < cl.num_statics; ++j) if (e == &cl_static_entities[j]) kind = "static";
        entity_pose(map, kind, e);
    }
    entity_pose(map, "view", &cl.viewent);
}

static int sample(const char *map)
{
    model_t *m = cl.worldmodel;
    unsigned hash = 2166136261u, leafhash = 2166136261u, rng = 0x13572468u;
    unsigned pvs_size, fb, i, n, axis;
    vec3_t p;
    mleaf_t *leaf;
    unsigned char id[2];
    int x, y, z;
    if (!m || !sv.active || !svs.clients[0].spawned ||
        cls.signon != SIGNONS || !pr_crc || strcmp(sv.name, map) ||
        vid.width != 320 || vid.height != 240 || cls.demoplayback)
        return 11;
    pvs_size = (m->numleafs + 7) >> 3;
    for (i = 0; i <= (unsigned)m->numleafs; ++i)
        hash = fold(hash, Mod_LeafPVS(m->leafs + i, m), pvs_size);
    x = (int)r_refdef.vieworg[0];
    y = (int)r_refdef.vieworg[1];
    z = (int)r_refdef.vieworg[2];
    /* Test spawn, its 9x9x9 neighbourhood, and points distributed across the map.
       Use integer coordinates and a deterministic, unsigned 32-bit PRNG. */
    for (i = 0; i < 985; ++i) {
        if (i < 729) {
            p[0] = (float)(x + ((int)i % 9 - 4) * 32);
            p[1] = (float)(y + ((int)(i / 9) % 9 - 4) * 32);
            p[2] = (float)(z + ((int)(i / 81) - 4) * 16);
        } else {
            for (axis = 0; axis < 3; ++axis)
                p[axis] = (float)((int)(next_random(&rng) & 4095) - 2048);
        }
        leaf = Mod_PointInLeaf(p, m);
        n = (unsigned)(leaf - m->leafs);
        if (n > (unsigned)m->numleafs) return 12;
        id[0] = (byte)n;
        id[1] = (byte)(n >> 8);
        leafhash = fold(leafhash, id, 2);
    }
    fb = fold(2166136261u, vid_buffer, vid.width * vid.height);
    printf("\nQBREF\t%s\t%d\t%d\t%d\t%d\t%d\t%d\t%d\t%08x\t%08x\t%08x\t%u\t%d\n",
           map, m->numleafs, m->numsubmodels, x, y, z, sv.num_edicts,
           cl.stats[STAT_HEALTH], hash, leafhash, fb, pr_crc, cls.signon);
    /* Optional local-only differential: no HUD, no entities, no output asset in Git. */
    if (getenv("QUAKEBB_RENDER_CAPTURE")) {
        int include = getenv("QUAKEBB_RENDER_ENTITIES") != NULL;
        char name[32];
        FILE *out;
        Cvar_SetValue("viewsize", 120);
        Cvar_SetValue("r_drawentities", include);
        Cvar_SetValue("r_drawviewmodel", include);
        SCR_UpdateScreen();
        if (r_refdef.vrect.width != 320 || r_refdef.vrect.height != 240 ||
            Cvar_VariableValue("r_drawentities") != include) return 16;
        memset(vid_buffer, 255, 320*240);
        R_RenderView();
        printf("\nQBVIEW\t%s\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g\t%.9g",
               map, r_refdef.vieworg[0], r_refdef.vieworg[1], r_refdef.vieworg[2],
               r_refdef.viewangles[0], r_refdef.viewangles[1], r_refdef.viewangles[2],
               cl.time, r_refdef.fov_x, r_refdef.fov_y);
        printf("\t%.9g\t%.9g\t%.9g\t%.9g", xscale, yscale, xcenter, ycenter);
        for (i = 0; i < 12; ++i) printf("\t%d", d_lightstylevalue[i]);
        printf("\t%d\n", d_lightstylevalue[32]);
        if (include) entities(map);
        sprintf(name, include ? "%s-entities.pal8" : "%s.pal8", map);
        out = fopen(name, "wb");
        if (!out || fwrite(vid_buffer, 1, 320*240, out) != 320*240 || fclose(out)) return 17;
    }
    return 0;
}

int main(int argc, char **argv)
{
    static quakeparms_t parms;
    int f, signed_frames = 0, neutral = -1, rc;
    setvbuf(stdout, NULL, _IONBF, 0);
    if (argc != 5 || strcmp(argv[1], "-basedir") || strcmp(argv[3], "+map") ||
        strlen(argv[4]) > 16 || strlen(argv[2]) > 100)
        return 9;
    parms.memsize = 16*1024*1024;
    parms.membase = malloc(parms.memsize);
    if (!parms.membase) return 10;
    parms.basedir = argv[2];
    COM_InitArgv(argc, argv);
    parms.argc = com_argc;
    parms.argv = com_argv;
    Host_Init(&parms);
    for (f = 0; f < 100; ++f) {
        Host_Frame(0.05f);
        if (spawned) QB_Record(neutral--);
        if (cls.signon == SIGNONS && ++signed_frames == 10) {
            rc = sample(argv[4]);
            if (rc || current_skill != 1) return rc ? rc : 14;
            if (strcmp(sv.name, "start") && strcmp(sv.name, "e1m1")) return 0;
            Cvar_SetValue("cl_forwardspeed", 200.0f);
            in_forward.state = 1; /* already held, no half-speed key-down */
            for (f = 1; f <= 100; f++) {
                Host_Frame(0.05f);
                QB_Record(f);
                if (svs.clients[0].cmd.forwardmove != 200 || !sv.active) return 15;
            }
            return 0;
        }
    }
    return 13;
}
