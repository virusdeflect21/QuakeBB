/*
 * QuakeBB port of WinQuake/common.c (COM_LoadPackFile / COM_FindFile)
 * and crc.c, Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later. See gnu.txt in the engine source.
 */
package quakebb;

import java.io.IOException;
import java.io.InputStream;

/** Read-only Quake PACK archive. No disk extraction or whole-archive buffer.
 * Owns source after construction, including if directory parsing fails. */
public final class Pak {
    /** Offsets and lengths are signed 32-bit fields in the original format. */
    public interface Source {
        int length() throws IOException;
        void readFully(int offset, byte[] dst, int pos, int count) throws IOException;
        void close() throws IOException;
    }

    private static final int MAX_FILES = 2048;
    private static final int MAX_LOAD = 8 * 1024 * 1024;
    private Source src;
    private String[] names;
    private int[] offsets, lengths;
    private short[] index;
    private int crc = 65535;

    public Pak(Source source) throws IOException {
        if (source == null) throw new NullPointerException();
        src = source;
        boolean ok = false;
        try {
            directory();
            ok = true;
        } finally {
            if (!ok) try { close(); } catch (IOException ignored) {}
        }
    }

    static int le16(byte[] a, int p) {
        return (a[p] & 255) | (a[p + 1] & 255) << 8;
    }

    static int le32(byte[] a, int p) {
        return le16(a, p) | le16(a, p + 2) << 16;
    }

    static void bounds(int limit, int start, int size) throws IOException {
        if (start < 0 || size < 0 || size > limit - start)
            throw new IOException("Out of bounds asset range");
    }

    private void directory() throws IOException {
        int len = src.length();
        byte[] a = new byte[2048];
        if (len < 12) throw new IOException("Short PAK header");
        src.readFully(0, a, 0, 12);
        if (le32(a, 0) != 0x4b434150) throw new IOException("Expected PACK header");
        int off = le32(a, 4), sz = le32(a, 8);
        bounds(len, off, sz);
        if (off < 12 || sz == 0 || (sz & 63) != 0 || sz / 64 > MAX_FILES)
            throw new IOException("Invalid PAK directory");
        int n = sz / 64, buckets = 2;
        while (buckets < 2 * n) buckets <<= 1;
        names = new String[n];
        offsets = new int[n];
        lengths = new int[n];
        index = new short[buckets]; // one-based, zero = empty
        char[] chars = new char[56];
        for (int i = 0, p = 0; i < n; i++, p += 64) {
            if (p == a.length) p = 0;
            if (p == 0) {
                int take = Math.min(a.length, sz - i * 64);
                src.readFully(off + i * 64, a, 0, take);
                for (int j = 0; j < take; j++) {
                    crc ^= (a[j] & 255) << 8;
                    for (int b = 0; b < 8; b++)
                        crc = ((crc << 1) ^ ((crc & 32768) != 0 ? 0x1021 : 0)) & 65535;
                }
            }
            int end = 0;
            while (end < 56 && a[p + end] != 0) {
                int c = a[p + end] & 255;
                if (c < 32 || c > 126 || c == '\\' || c == ':')
                    throw new IOException("Invalid PAK filename");
                chars[end++] = (char)c;
            }
            String name = new String(chars, 0, end);
            if (end == 0 || name.startsWith("/") || name.endsWith("/")
                    || name.equals("..") || name.startsWith("../")
                    || name.endsWith("/..") || name.indexOf("/../") >= 0)
                throw new IOException("Invalid PAK path");
            int pos = le32(a, p + 56), size = le32(a, p + 60);
            bounds(len, pos, size);
            if (size != 0 && (pos < 12 || (pos < off + sz && pos + size > off)))
                throw new IOException("PAK member overlaps metadata");
            names[i] = name;
            offsets[i] = pos;
            lengths[i] = size;
            int slot = bucket(name);
            // COM_FindFile returns the first exact, case-sensitive match.
            if (index[slot] == 0) index[slot] = (short)(i + 1);
        }
    }

    private int bucket(String name) {
        int mask = index.length - 1, slot = name.hashCode() & mask;
        while (index[slot] != 0 && !names[index[slot] - 1].equals(name))
            slot = (slot + 1) & mask;
        return slot;
    }

    private int require(String name) throws IOException {
        if (src == null) throw new IOException("PAK closed");
        if (name == null) throw new IOException("No PAK path");
        int i = index[bucket(name)] - 1;
        if (i < 0) throw new IOException("Missing PAK entry: " + name);
        return i;
    }

    public int count() { return names.length; }
    public String name(int i) { return names[i]; }
    public int directoryCRC() { return crc; }
    /** Original Quake's directory test, not a content hash. */
    public boolean isShareware106() { return count() == 339 && crc == 32981; }
    public boolean has(String path) {
        return src != null && path != null && index[bucket(path)] != 0;
    }
    public int size(String path) throws IOException { return lengths[require(path)]; }

    public byte[] load(String path) throws IOException {
        int i = require(path);
        if (lengths[i] > MAX_LOAD) throw new IOException("Use Pak.open for oversized entry");
        byte[] data = new byte[lengths[i]];
        fetch(offsets[i], data, 0, data.length);
        return data;
    }

    public void read(String path, int offset, byte[] dst, int pos, int n) throws IOException {
        int i = require(path);
        bounds(lengths[i], offset, n);
        bounds(dst.length, pos, n);
        fetch(offsets[i] + offset, dst, pos, n);
    }

    private synchronized void fetch(int offset, byte[] dst, int pos, int n) throws IOException {
        if (src == null) throw new IOException("PAK closed");
        if (n > 0) src.readFully(offset, dst, pos, n);
    }

    /** Independent logical cursors over a single shared SD-card file handle. */
    public InputStream open(String path) throws IOException {
        int i = require(path);
        return new Slice(this, offsets[i], lengths[i]);
    }

    public synchronized void close() throws IOException {
        Source s = src;
        src = null;
        if (s != null) s.close();
    }

    private static final class Slice extends InputStream {
        private Pak owner;
        private int pos, mark, end;
        private final byte[] one = new byte[1];
        Slice(Pak pak, int start, int size) {
            owner = pak; pos = mark = start; end = start + size;
        }
        private void check() throws IOException {
            if (owner == null || owner.src == null) throw new IOException("Closed PAK stream");
        }
        public int read() throws IOException {
            if (read(one, 0, 1) < 0) return -1;
            return one[0] & 255;
        }
        public int read(byte[] dst, int offset, int n) throws IOException {
            check();
            if (offset < 0 || n < 0 || n > dst.length - offset)
                throw new IndexOutOfBoundsException();
            if (n == 0) return 0;
            if (pos == end) return -1;
            n = Math.min(n, end - pos);
            owner.fetch(pos, dst, offset, n);
            pos += n;
            return n;
        }
        public long skip(long n) throws IOException {
            check();
            if (n < 0) return 0;
            if (n > end - pos) n = end - pos;
            pos += (int)n;
            return n;
        }
        public int available() throws IOException { check(); return end - pos; }
        public boolean markSupported() { return true; }
        public void mark(int limit) { mark = pos; }
        public void reset() throws IOException { check(); pos = mark; }
        public void close() { owner = null; }
    }
}
