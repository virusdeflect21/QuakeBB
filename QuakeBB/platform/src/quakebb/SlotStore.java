// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

import java.io.IOException;

/**
 * Crash-safe alternating generations. Each bank's first record is a commit
 * marker, written AFTER the data records. A corrupt latest save falls back
 * to the previous one. Only one extra 8 KiB buffer is needed for verification.
 */
public abstract class SlotStore implements SaveStore {
    private static final int MAGIC=0x51425331; // QBS1
    private static final int CHUNK=8192, MAX=4*1024*1024;
    private static final int HEADER=20;

    protected interface Bank {
        int size(int record) throws IOException; // -1 means missing
        void get(int record,byte[] dst,int pos) throws IOException;
        void put(int record,byte[] src,int pos,int n) throws IOException;
        void close() throws IOException;
    }
    protected abstract Bank open(int slot, int bank, boolean create) throws IOException;

    private static void checkSlot(int slot) throws IOException {
        if (slot<0 || slot>=12) throw new IOException("Invalid save slot");
    }
    private static int word(byte[] bytes, int at) {
        return (bytes[at]<<24) | ((bytes[at+1]&255)<<16) |
               ((bytes[at+2]&255)<<8) | (bytes[at+3]&255);
    }
    private static void putWord(byte[] bytes, int at, int x) {
        for (int i=3;i>=0;--i) { bytes[at+i]=(byte)x; x>>>=8; }
    }
    private static int crc32(int crc, byte[] bytes, int n) {
        for (int p=0;p<n;p++) {
            crc^=bytes[p]&255;
            for (int bit=0;bit<8;bit++) crc=(crc>>>1)^((-(crc&1))&0xedb88320);
        }
        return crc;
    }
    private static byte[] header(int generation,byte[] payload) {
        byte[] h=new byte[HEADER];
        putWord(h,0,MAGIC);
        putWord(h,4,generation);
        putWord(h,8,payload.length);
        putWord(h,12,~crc32(-1,payload,payload.length));
        putWord(h,16,~crc32(-1,h,16));
        return h;
    }
    /** 0 = unused, -1 = damage/incomplete, >0 = valid generation. */
    private int inspect(int slot, int side, byte[] scratch, byte[][] result) throws IOException {
        Bank b=open(slot,side,false);
        if (b==null) return 0;
        try {
            if (b.size(1)!=HEADER) return -1;
            byte[] h=new byte[HEADER];
            b.get(1,h,0);
            int len=word(h,8), generation=word(h,4);
            if (word(h,0)!=MAGIC || generation<=0 || len<0 || len>MAX ||
                word(h,16)!=~crc32(-1,h,16)) return -1;
            byte[] data=result==null?null:new byte[len];
            int crc=-1;
            for (int p=0,r=2;p<len;p+=CHUNK,++r) {
                int n=Math.min(CHUNK,len-p);
                if (b.size(r)!=n) return -1;
                b.get(r,scratch,0);
                crc=crc32(crc,scratch,n);
                if (data!=null) System.arraycopy(scratch,0,data,p,n);
            }
            if (~crc!=word(h,12)) return -1;
            if (result!=null) result[0]=data;
            return generation;
        } finally { b.close(); }
    }

    public synchronized void write(int slot, byte[] data) throws IOException {
        checkSlot(slot);
        if (data==null || data.length>MAX) throw new IOException("Invalid save size");
        byte[] scratch=new byte[CHUNK];
        int a=inspect(slot,0,scratch,null), b=inspect(slot,1,scratch,null);
        int generation=Math.max(0,Math.max(a,b))+1;
        if (generation<=0) throw new IOException("Save generation overflow");
        int side=a>b?1:0;
        Bank bank=open(slot,side,true);
        try {
            bank.put(1,new byte[1],0,1); // invalidate old marker first
            for (int p=0,r=2;p<data.length;p+=CHUNK,++r)
                bank.put(r,data,p,Math.min(CHUNK,data.length-p));
            byte[] h=header(generation,data);
            bank.put(1,h,0,h.length);
        } finally { bank.close(); }
        if (inspect(slot,side,scratch,null)!=generation)
            throw new IOException("Save verification failed");
    }
    public synchronized byte[] read(int slot) throws IOException {
        checkSlot(slot);
        byte[] scratch=new byte[CHUNK];
        int a=inspect(slot,0,scratch,null),b=inspect(slot,1,scratch,null);
        if (a==0 && b==0) return null;
        if (a<=0 && b<=0) throw new IOException("Incomplete or damaged save");
        byte[][] result=new byte[1][];
        if (inspect(slot,a>b?0:1,scratch,result)<=0) throw new IOException("Save changed");
        return result[0];
    }
}
