/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/zone.c Hunk_* operations over a reusable CLDC byte array. Clients
 * keep offsets into data, never raw pointers. Low objects survive until a map
 * change; high objects until video reset. A temp allocation expires at the
 * next high-side operation. No per-block Java objects. Separate typed arrays
 * still own the framebuffer, decoded vertices and edict words.
 */
public final class QHunk {
    private static final int MAGIC=0x1df001ed, HEADER=16;
    public final byte[] data;
    private int low, high, temp=-1;
    public QHunk(int bytes) {
        if (bytes<HEADER) throw new IllegalArgumentException("short hunk");
        data=new byte[bytes&~15];
    }
    public int lowMark() { return low; }
    public int highMark() { dropTemp(); return high; }
    public int available() { return data.length-low-high; }

    private void write32(int p,int v) {
        data[p]=(byte)v; data[p+1]=(byte)(v>>>8);
        data[p+2]=(byte)(v>>>16); data[p+3]=(byte)(v>>>24);
    }
    private int read32(int p) {
        return (data[p]&255) | ((data[p+1]&255)<<8)
               | ((data[p+2]&255)<<16) | (data[p+3]<<24);
    }
    private int reserve(int payload,String name,boolean top) {
        if (payload<0) throw new IllegalArgumentException("negative hunk size");
        if (payload>available()-HEADER) return -1;
        int span=HEADER+((payload+15)&~15);
        int p;
        if (top) { high+=span; p=data.length-high; }
        else { p=low; low+=span; }
        // New arrays and rolled-back ranges are already zero-filled.
        write32(p,MAGIC);
        write32(p+4,span);
        if (name!=null) for (int i=0;i<8 && i<name.length();i++)
            data[p+8+i]=(byte)name.charAt(i);
        return p+HEADER;
    }
    public int alloc(int size,String name) {
        int offset=reserve(size,name,false);
        if (offset<0) throw new IllegalStateException("Hunk_Alloc: out of space");
        return offset;
    }
    /** -1 denotes recoverable allocation failure (NULL in the C engine). */
    public int highAlloc(int size,String name) {
        dropTemp();
        return reserve(size,name,true);
    }
    public int temporary(int size) {
        dropTemp();
        int mark=high;
        int offset=reserve(size,"temp",true);
        if (offset>=0) temp=mark;
        return offset;
    }
    private void dropTemp() {
        if (temp>=0) {
            int mark=temp; temp=-1;
            freeHigh(mark);
        }
    }
    private void verify(int p,int limit) {
        while (p<limit) {
            if (limit-p<HEADER || read32(p)!=MAGIC)
                throw new IllegalStateException("Hunk_Check: bad sentinel");
            int span=read32(p+4);
            if (span<HEADER || (span&15)!=0 || span>limit-p)
                throw new IllegalStateException("Hunk_Check: bad span");
            p+=span;
        }
    }
    public void check() {
        verify(0,low);
        verify(data.length-high,data.length);
    }
    private void clear(int first,int last) {
        // Doubling copies avoid element-at-a-time stores on low-end VMs.
        if (first>=last) return;
        int n=last-first;
        data[first]=0;
        for (int k=1;k<n;) {
            int len=k<n-k ? k : n-k;
            System.arraycopy(data,first,data,first+k,len);
            k+=len;
        }
    }
    public void freeLow(int mark) {
        if (mark<0 || mark>low || (mark&15)!=0)
            throw new IllegalArgumentException("low mark");
        verify(mark,low);
        clear(mark,low);
        low=mark;
    }
    public void freeHigh(int mark) {
        dropTemp();
        if (mark<0 || mark>high || (mark&15)!=0)
            throw new IllegalArgumentException("high mark");
        verify(data.length-high,data.length-mark);
        clear(data.length-high,data.length-mark);
        high=mark;
    }
}
