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

/** Little endian readers, AngleVectors (mathlib.c). No NIO on the device. */
class RenderData {
    static void require(boolean ok, String what) {
        if (!ok) throw new IllegalArgumentException(what);
    }
    static int u16(byte[] a, int p) {
        return (a[p] & 255) | ((a[p + 1] & 255) << 8);
    }
    static int s16(byte[] a, int p) {
        return (a[p] & 255) | (a[p + 1] << 8);
    }
    static int i32(byte[] a, int p) {
        return (a[p] & 255) | ((a[p+1] & 255) << 8)
              | ((a[p+2] & 255) << 16) | (a[p+3] << 24);
    }
    static float f32(byte[] a, int p) {
        return Float.intBitsToFloat(i32(a,p));
    }
    static int end(byte[] a, int p, int n) {
        require(p >= 0 && n >= 0 && p <= a.length - n, "render data truncated");
        return p+n;
    }
    static int select(byte[] b, int intervals, int n, float t) {
        float total = f32(b, intervals + (n-1)*4);
        float target = t % total;
        for (int j=0;j<n-1;j++) if (target < f32(b,intervals+j*4)) return j;
        return n-1;
    }
    static int intervals(byte[] b, int p, int n) {
        require(n>=1 && n<=4096,"invalid animation size");
        int e = end(b,p,n*4);
        for (int j=p;j<e;j+=4) require(f32(b,j)>0,"invalid animation interval");
        return e;
    }
    static void angles(float[] v,float pitch,float yaw,float roll) {
        double rad = 0.017453292519943295;
        float sy=(float)Math.sin(yaw*rad), cy=(float)Math.cos(yaw*rad);
        float sp=(float)Math.sin(pitch*rad), cp=(float)Math.cos(pitch*rad);
        float sr=(float)Math.sin(roll*rad), cr=(float)Math.cos(roll*rad);
        v[0]=cp*cy; v[1]=cp*sy; v[2]=-sp;
        v[3]=cr*sy-sr*sp*cy; v[4]=-sr*sp*sy-cr*cy; v[5]=-sr*cp;
        v[6]=cr*sp*cy+sr*sy; v[7]=cr*sp*sy-sr*cy; v[8]=cr*cp;
    }
    static float dot(float[] a,int p,float x,float y,float z) {
        return a[p]*x+a[p+1]*y+a[p+2]*z;
    }
}

