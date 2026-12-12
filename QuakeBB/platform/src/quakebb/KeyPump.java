// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

/**
 * MIDP callbacks publish key edges, never call the engine. Single game thread
 * drains in order. Separate physical sources may bind to one Quake key.
 * In an event flood, reconcile held keys rather than lose a release.
 */
public final class KeyPump {
    private final int[] physical = new int[32];
    private final int[] virtual = new int[32];
    private final byte[] held = new byte[256];
    private final boolean[] sent = new boolean[256];
    private final int[] edges = new int[128];
    private int used, head, count;
    private boolean reconcile;
    private int overflows;

    public synchronized boolean pressed(int source) {
        for (int i=0;i<used;i++) if (physical[i]==source) return true;
        return false;
    }
    public synchronized void down(int source,int key) {
        if (key<=0 || key>=256 || used>=physical.length || pressed(source)) return;
        physical[used]=source;
        virtual[used++]=key;
        if (++held[key]==1) queue(key|256);
    }
    public synchronized void up(int source) {
        for (int i=0;i<used;i++) if (physical[i]==source) {
            int key=virtual[i];
            physical[i]=physical[--used];
            virtual[i]=virtual[used];
            if (--held[key]==0) queue(key);
            return;
        }
    }
    private void queue(int edge) {
        if (reconcile) return;
        if (count==edges.length) {
            head=count=0;
            overflows++;
            reconcile=true;
        } else {
            edges[(head+count)&127]=edge;
            ++count;
        }
    }
    /** Drop stale key presses across focus changes; deliver required ups. */
    public synchronized void releaseAll() {
        used=head=count=0;
        for (int i=0;i<held.length;i++) held[i]=0;
        reconcile=true;
    }
    public synchronized int overflowCount() { return overflows; }

    private synchronized int take() {
        if (reconcile) {
            for (int k=1;k<held.length;k++) {
                boolean down=held[k]!=0;
                if (sent[k]!=down) {
                    sent[k]=down;
                    return k|(down?256:0);
                }
            }
            reconcile=false;
        }
        if (count==0) return -1;
        int edge=edges[head];
        head=(head+1)&127;
        --count;
        sent[edge&255]=(edge&256)!=0;
        return edge;
    }
    public void drain(KeyTarget receiver) {
        for (int i=0;i<256;i++) {
            int edge=take();
            if (edge<0) break;
            receiver.keyEvent(edge&255,(edge&256)!=0);
        }
    }
}
