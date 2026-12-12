// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

import java.io.IOException;

/** Diagnostic MIDlet, deliberately separate from the game entry point. */
public final class QuakeBBProbe extends QuakePlatform implements QEngine {
    private String report="Starting diagnostic";
    private String resources="";
    protected QEngine createEngine() { return this; }
    protected String diagnostic() { return report; }

    public void init(Pak pak, SaveStore ignored) throws IOException {
        if (!pak.isShareware106()) throw new IOException("Expected original 1.06 PAK directory");
        byte[] header=new byte[4];
        pak.read("maps/e1m1.bsp",0,header,0,4);
        if (header[0]!=29 || header[1]!=0 || header[2]!=0 || header[3]!=0)
            throw new IOException("Wrong E1M1 BSP version");
        int size=pak.size("progs.dat");
        RmsSaves saves=new RmsSaves("QBBProbe.");
        byte[] blob=new byte[9001];
        for (int i=0;i<blob.length;i++) blob[i]=(byte)(i*73);
        saves.write(0,blob);
        byte[] got=saves.read(0);
        if (got==null || got.length!=blob.length) throw new IOException("RMS length");
        for (int i=0;i<got.length;i++) if (got[i]!=blob[i]) throw new IOException("RMS bytes");
        resources="\nQuakeBB SDK diagnostic (not game)\nPAK: "+pak.count()+
            " entries, CRC "+pak.directoryCRC()+"\nE1M1 BSP v29, progs.dat "+size+
            "\nRMS round-trip: "+got.length+" bytes\nV: diagnostic timing only\nPress any mapped control.";
        report=resources;
    }
    public void keyEvent(int key,boolean down) {
        report=resources+"\nQuake key "+key+(down?" down":" up");
    }
    public void frame(int dtMillis,int[] rgb) { /* Text-only device diagnostic. */ }
    public void close() {}
}
