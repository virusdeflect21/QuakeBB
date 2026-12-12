// SPDX-License-Identifier: GPL-2.0-or-later
// Desktop-only end-to-end smoke. Rates are JVM processing time, not FPS on target.
package quakebb;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Locale;

public final class SessionSweep {
    private static final class Saves implements SaveStore {
        byte[] data;
        public void write(int n, byte[] d) { if (n != 0) throw new AssertionError(); data=d; }
        public byte[] read(int n) { return n==0 ? data : null; }
    }
    private static final int WARM=8, FRAMES=48;
    private static void require(boolean good,String note) { if (!good) throw new AssertionError(note); }
    private static int hash(int[] argb) {
        int h=0x811c9dc5;
        for (int x : argb) {
            for (int i=0;i<4;i++) { h=(h^(x&255))*16777619; x>>>=8; }
        }
        return h;
    }
    private static void tap(QSession session,int key) {
        session.keyEvent(key,true); session.keyEvent(key,false);
    }
    private static float distance(QGame g,float x,float y,float z) {
        float dx=g.get(1,10)-x,dy=g.get(1,11)-y,dz=g.get(1,12)-z;
        return (float)Math.sqrt(dx*dx+dy*dy+dz*dz);
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.US);
        Field state=QSession.class.getDeclaredField("game");
        state.setAccessible(true);  // observe only; absolutely no state injection
        Pak pak=new Pak(new DesktopPakSource(args[0]));
        QSession s=new QSession(null,null);
        Saves saves=new Saves();
        Runtime rt=Runtime.getRuntime();
        long peak=0;
        require(rt.maxMemory() <= 32L*1024L*1024L, "Run with -Xmx32m");
        try {
            int[] argb=new int[320*240];
            s.init(pak,saves);
            s.frame(33,argb);
            require(!s.active(), "Expected initial menu");
            tap(s,13); tap(s,13);
            System.out.println("map\tframes\tload_ms\tmean_ms\tp50_ms\tp95_ms\tmax_ms\tfirst_fnv\tlast_fnv\tmovement_units\tyaw_delta\tsave_bytes\tpeak_sampled_heap_kib");
            for(int m=0;m<=8;m++) {
                String map=m==0?"start":"e1m"+m;
                if (m!=0) s.command("map "+map+"\n");
                long loadNs=System.nanoTime();
                s.frame(33,argb);
                loadNs=System.nanoTime()-loadNs;
                require(map.equals(s.level()), "Map load: "+map);
                for(int i=0;i<WARM;i++) s.frame(33,argb);
                QGame g=(QGame)state.get(s);
                require(g.health()>0 && g.time>1.0f, "Inactive player: "+map);
                int first=hash(argb),changes=0;
                for(int j=1;j<320*QSession.VIEW_HEIGHT;j++) if(argb[j]!=argb[j-1]) changes++;
                require(changes>=1000, "Blank world: "+map);
                float x=g.get(1,10),y=g.get(1,11),z=g.get(1,12),yaw=g.yaw(),initial=g.time;
                long[] ns=new long[FRAMES];
                long sum=0,heap=0;
                float displacement=0;
                for(int i=0;i<FRAMES;i++) {
                    if(i==0) s.keyEvent(128,true);
                    if(i==15) s.keyEvent(130,true);
                    if(i==23) s.keyEvent(128,false);
                    if(i==29) s.keyEvent(130,false);
                    if(i==32) s.keyEvent('d',true);
                    if(i==39) s.keyEvent('d',false);
                    long t=System.nanoTime();
                    s.frame(i%3==2?34:33,argb);
                    ns[i]=System.nanoTime()-t;
                    sum+=ns[i];
                    displacement=Math.max(displacement,distance(g,x,y,z));
                    heap=Math.max(heap,rt.totalMemory()-rt.freeMemory());
                }
                peak=Math.max(peak,heap);
                int last=hash(argb);
                float yawChange=((g.yaw()-yaw+540)%360)-180;
                require(g.time > initial+1.45f && s.level().equals(map), "World clock/map: "+map);
                require(displacement>1 && Math.abs(yawChange)>1 && first!=last,"No motion: "+map);
                require(s.canSave(), "Unable to save "+map);
                float sx=g.get(1,10),sy=g.get(1,11),sz=g.get(1,12),savedTime=g.time;
                saves.data=null;
                s.command("save s0\n"); s.frame(0,argb);
                require(saves.data!=null && saves.data.length>0, "Empty save: "+map);
                s.command("disconnect\n"); s.frame(0,argb);
                require(!s.active(), "Disconnect: "+map);
                s.command("load s0\n"); s.frame(0,argb);
                QGame restored=(QGame)state.get(s);
                require(restored!=null && restored!=g && map.equals(s.level()), "Reload: "+map);
                require(distance(restored,sx,sy,sz)<0.01f && Math.abs(restored.time-savedTime)<.001f,
                        "Restored player origin/time diverged: "+map);
                s.frame(33,argb);
                require(restored.time>savedTime, "Restored simulation frozen: "+map);
                Arrays.sort(ns);
                System.out.printf("%s\t%d\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f\t%08x\t%08x\t%.3f\t%.3f\t%d\t%d%n",
                    map,FRAMES,loadNs/1e6,sum/1e6/FRAMES,(ns[23]+ns[24])/2e6,ns[45]/1e6,ns[47]/1e6,
                    first,last,displacement,yawChange,saves.data.length,heap/1024);
            }
            System.err.println("PASS desktop JVM: 9 levels, "+(FRAMES*9)+" timed QSession frames, 9 in-memory restores. Peak sampled heap in timed sections: "+peak/1024+" KiB. No device, display, RMS or audio output tested.");
        } finally {
            s.close();
            pak.close();
        }
    }
}
