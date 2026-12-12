/*
 * QuakeBB Java port of WinQuake WAD2, Draw_Pic/Draw_TransPic, and Draw_Character.
 * Original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;
import java.util.Hashtable;

public final class QGfx {
    public interface Read { byte[] load(String quakePath) throws IOException; }
    public static final class Pic {
        public final int width, height;
        private final byte[] data;
        private final int start;
        private Pic(byte[] data, int start, int size) throws IOException {
            if (size < 8 || !extent(start, size, data.length)) throw new IOException("short qpic");
            this.data = data;
            this.start = start + 8;
            this.width = i32(data, start);
            this.height = i32(data, start + 4);
            if (width <= 0 || height <= 0 || (long)width * height > size - 8)
                throw new IOException("invalid qpic dimensions");
        }
    }
    private static final class Lump {
        private final int at, size, type, compression;
        Lump(int at, int size, int type, int compression) {
            this.at = at; this.size = size; this.type = type; this.compression = compression;
        }
    }
    private final byte[] wad;
    private final int conchars;
    private final int[] argb = new int[256];
    private final Hashtable lumps = new Hashtable();
    private final Hashtable wadPics = new Hashtable();
    public QGfx(byte[] wad, byte[] palette) throws IOException {
        if (palette.length < 768 || wad.length < 12 || wad[0] != 'W' || wad[1] != 'A' ||
                wad[2] != 'D' || wad[3] != '2') throw new IOException("invalid Quake WAD2 or palette");
        this.wad = wad;
        for (int i = 0; i < 256; i++) {
            int p = i * 3;
            argb[i] = 0xff000000 | ((palette[p] & 255) << 16) |
                ((palette[p + 1] & 255) << 8) | (palette[p + 2] & 255);
        }
        int count = i32(wad, 4), table = i32(wad, 8);
        if (table < 12 || table > wad.length || count < 0 || count > ((wad.length - table) / 32))
            throw new IOException("invalid WAD directory");
        for (int i = 0, p = table; i < count; i++, p += 32) {
            int at = i32(wad, p), size = i32(wad, p + 4);
            if (!extent(at, size, wad.length)) throw new IOException("invalid WAD lump");
            StringBuffer name = new StringBuffer();
            for (int j = 16; j < 32 && wad[p + j] != 0; j++) {
                char c = (char)(wad[p + j] & 255);
                name.append(c >= 'A' && c <= 'Z' ? (char)(c + 32) : c);
            }
            String key = name.toString();
            if (!lumps.containsKey(key)) lumps.put(key, new Lump(at, size, wad[p + 12] & 255, wad[p + 13] & 255));
        }
        Lump font = (Lump)lumps.get("conchars");
        if (font == null || font.compression != 0 || font.size < 128 * 128) throw new IOException("missing conchars");
        conchars = font.at;
    }
    public Pic wadPic(String name) throws IOException {
        Pic existing = (Pic)wadPics.get(name);
        if (existing != null) return existing;
        Lump l = (Lump)lumps.get(name);
        if (l == null || l.type != 66 || l.compression != 0) throw new IOException("missing qpic in WAD: " + name);
        Pic pic = new Pic(wad, l.at, l.size);
        wadPics.put(name, pic);
        return pic;
    }
    public Pic diskPic(Read assets, String path) throws IOException {
        byte[] data = assets.load(path);
        if (data == null) throw new IOException("missing qpic: " + path);
        return new Pic(data, 0, data.length);
    }
    public void pic(int[] rgb, int w, int h, int x, int y, Pic p, boolean transparent) {
        blit(rgb, w, h, x, y, p.data, p.start, p.width, p.height, p.width, transparent ? 255 : -1);
    }
    public void glyph(int[] rgb, int w, int h, int x, int y, int c) {
        int n = c & 255;
        blit(rgb, w, h, x, y, wad, conchars + (n >> 4) * 1024 + (n & 15) * 8, 8, 8, 128, 0);
    }
    public void text(int[] rgb, int w, int h, int x, int y, String s, boolean alternate) {
        for (int i = 0; i < s.length(); i++) glyph(rgb, w, h, x + 8 * i, y, s.charAt(i) + (alternate ? 128 : 0));
    }
    private void blit(int[] rgb, int w, int h, int x, int y, byte[] src, int at, int sw, int sh, int stride, int key) {
        int left = Math.max(x, 0), top = Math.max(y, 0);
        int right = Math.min(x + sw, w), bottom = Math.min(y + sh, h);
        if (left >= right || top >= bottom) return;
        for (int row = top, p = at + (top-y) * stride + left-x; row < bottom; row++, p += stride) {
            int d = row * w + left, s = p, end = row * w + right;
            while (d < end) {
                int v = src[s++] & 255;
                if (v != key) rgb[d] = argb[v];
                d++;
            }
        }
    }
    private static boolean extent(int start, int len, int size) { return start >= 0 && len >= 0 && start <= size - len; }
    private static int i32(byte[] b, int p) {
        return (b[p] & 255) | ((b[p+1] & 255) << 8) | ((b[p+2] & 255) << 16) | (b[p+3] << 24);
    }

    // Original positions and animation indices from WinQuake/menu.c.
    public static final class MainMenus {
        private final Pic plaque, mainTitle, soloTitle, mainItems, soloItems;
        private final Pic[] dot = new Pic[6];
        public MainMenus(QGfx gfx, Read read) throws IOException {
            plaque = gfx.diskPic(read, "gfx/qplaque.lmp");
            mainTitle = gfx.diskPic(read, "gfx/ttl_main.lmp");
            soloTitle = gfx.diskPic(read, "gfx/ttl_sgl.lmp");
            mainItems = gfx.diskPic(read, "gfx/mainmenu.lmp");
            soloItems = gfx.diskPic(read, "gfx/sp_menu.lmp");
            for (int i = 0; i < 6; i++) dot[i] = gfx.diskPic(read, "gfx/menudot" + (i + 1) + ".lmp");
        }
        public void draw(QGfx gfx, int[] rgb, int w, int h, boolean singlePlayer, int cursor, long timeMs) {
            int items = singlePlayer ? 3 : 5;
            if (cursor < 0 || cursor >= items) throw new IllegalArgumentException("cursor");
            int cx = (w - 320) >> 1;
            Pic title = singlePlayer ? soloTitle : mainTitle;
            int frame = (int)((Math.max(0L, timeMs) / 100) % 6);
            gfx.pic(rgb, w, h, cx + 16, 4, plaque, true);
            gfx.pic(rgb, w, h, cx + (320 - title.width) / 2, 4, title, false);
            gfx.pic(rgb, w, h, cx + 72, 32, singlePlayer ? soloItems : mainItems, true);
            gfx.pic(rgb, w, h, cx + 54, 32 + cursor * 20, dot[frame], true);
        }
    }
}
