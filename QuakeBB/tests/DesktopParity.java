// SPDX-License-Identifier: GPL-2.0-or-later
// Host-only differential against the native C oracle. Never included in the COD.
package quakebb;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Arrays;

public final class DesktopParity {
    static int fnv(int hash, int b) { return (hash ^ (b & 255)) * 16777619; }

    static int next(int state) {
        state ^= state << 13;
        state ^= state >>> 17;
        return state ^ (state << 5);
    }

    static boolean sameDigest(int hash, String expected) {
        return Integer.toHexString(hash).equals(Integer.toHexString((int)Long.parseLong(expected, 16)));
    }

    public static void main(String[] args) throws Exception {
        Pak pak = new Pak(new DesktopPakSource(args[0]));
        BufferedReader src = new BufferedReader(new FileReader(args[1]));
        try {
            if (!pak.isShareware106()) throw new AssertionError("Wrong PAK");
            SoftwareRenderer r = new SoftwareRenderer(320, 240);
            byte[] palette = pak.load("gfx/palette.lmp");
            byte[] cmap = pak.load("gfx/colormap.lmp");
            int maps = 0, rows = 0, probes = 0, failures = 0;
            src.readLine();
            System.out.println("map\tpvs_rows\tpoint_queries\tpvs_fnv\tpoints_fnv\tstatus");
            String line;
            while ((line = src.readLine()) != null) {
                String[] v = line.split("\t");
                String expectedMap = maps == 0 ? "start" : "e1m" + maps;
                if (v.length != 13 || !expectedMap.equals(v[0]) || !"4".equals(v[12]))
                    throw new AssertionError("Malformed WinQuake row: " + line);
                String map = v[0];
                r.load(pak.load("maps/" + map + ".bsp"), palette, cmap);
                int n = r.leafCount();
                if (n != Integer.parseInt(v[1]) || r.submodelCount() != Integer.parseInt(v[2]))
                    throw new AssertionError(map + " leaf/model counts do not match original");
                int eyeX = Integer.parseInt(v[3]), eyeY = Integer.parseInt(v[4]), eyeZ = Integer.parseInt(v[5]);
                int pvs = 0x811c9dc5, points = 0x811c9dc5, rng = 0x13572468;
                byte[] row = new byte[(n + 7) >> 3];
                for (int leaf = 0; leaf <= n; leaf++) {
                    Arrays.fill(row, (byte)0xa5); // detect underwrites in reused storage
                    r.visibleLeaves(leaf, row);
                    for (int j = 0; j < row.length; j++) pvs = fnv(pvs, row[j]);
                    rows++;
                }
                for (int i = 0; i < 985; i++) {
                    int x, y, z;
                    if (i < 729) {
                        x = eyeX + (i % 9 - 4) * 32;
                        y = eyeY + (i / 9 % 9 - 4) * 32;
                        z = eyeZ + (i / 81 - 4) * 16;
                    } else {
                        x = ((rng = next(rng)) & 4095) - 2048;
                        y = ((rng = next(rng)) & 4095) - 2048;
                        z = ((rng = next(rng)) & 4095) - 2048;
                    }
                    int leaf = r.pointLeaf(x, y, z);
                    if (leaf < 0 || leaf > n) throw new AssertionError(map + " invalid leaf " + leaf);
                    points = fnv(fnv(points, leaf), leaf >>> 8);
                    probes++;
                }
                boolean ok = sameDigest(pvs, v[8]) && sameDigest(points, v[9]);
                System.out.printf("%s\t%d\t985\t%08x\t%08x\t%s%n", map, n + 1, pvs, points, ok ? "MATCH" : "MISMATCH");
                if (!ok) failures++;
                maps++;
                r.unload();
            }
            if (maps != 9 || failures > 0) throw new AssertionError("maps=" + maps + " mismatched=" + failures);
            System.err.println("PASS desktop JVM vs WinQuake C: " + rows + " PVS rows and " + probes +
                              " points in " + maps + " maps (aggregate FNV-1a checks, not a rendering comparison)");
        } finally {
            pak.close();
            src.close();
        }
    }
}
