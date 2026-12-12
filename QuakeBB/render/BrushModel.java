/*
Copyright (C) 1996-1997 Id Software, Inc.

This program is free software; you can redistribute it and/or
modify it under the terms of the GNU General Public License
as published by the Free Software Foundation; either version 2
of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  

See the GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program; if not, write to the Free Software
Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA  02111-1307, USA.

*/
// QuakeBB CLDC port. See ../../gnu.txt for the license.
package quakebb;

/** External BSP29 models (for example health and ammo pick-ups).
 * The original submodel 0 is drawn as a translated entity.
 */
public final class BrushModel {
    final RenderBsp map;
    final SurfaceCache cache;
    public BrushModel(byte[] bsp) {
        map=new RenderBsp(bsp);
        int pixels=0;
        for(int i=0;i<map.count[7] && pixels<65536;i++)
            pixels+=((map.spanS[i]*map.spanT[i]+255)&~255);
        if(pixels>65536) pixels=65536;
        if(pixels<256) pixels=256;
        cache=new SurfaceCache(map,null,pixels);
    }
}

