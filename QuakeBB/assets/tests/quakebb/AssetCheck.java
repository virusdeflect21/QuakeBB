// QuakeBB. GPL-2.0-or-later. Desktop CI only. No extracted game content is saved.
package quakebb;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;

public final class AssetCheck {
    // Independently calculated from the original PAK with a separate binary reader.
    static final String ARCHIVE = "6a5fef6036cdd181e0ef30d2cb39a74f7ed2e47bf24c164307317247a6fe9da9";
    static final String PCM = "7d12b8b0699e0bcb6dc3ab5b53a7e1c51d171665f1fb7d9cd6b909fff9eceeec";

    static void check(boolean ok, String context) {
        if (!ok) throw new AssertionError(context);
    }
    static String hex(byte[] data) {
        StringBuilder s = new StringBuilder();
        for (byte b : data) s.append(Integer.toHexString((b & 255) | 256).substring(1));
        return s.toString();
    }

    static final class Memory implements Pak.Source {
        byte[] a = new byte[80];
        boolean closed;
        Memory() {
            set(0, 0x4b434150); set(4, 16); set(8, 64);
            a[12] = 11; a[16] = 65;
            set(72, 12); set(76, 4);
        }
        void set(int p, int x) {
            for (int i=0;i<4;i++) {a[p+i]=(byte)x; x>>>=8;}
        }
        public int length() { return a.length; }
        public void readFully(int f, byte[] b, int o, int n) {
            System.arraycopy(a,f,b,o,n);
        }
        public void close() { closed=true; }
    }

    static void malformed() throws Exception {
        int[][] patches = {
            {0,0},{4,2147483647},{4,-1},{8,63},{8,128},
            {16,0},{16,0x2f2e2e},{72,0},{72,-1},{72,2147483646},{76,-1},{76,5}
        };
        for (int[] patch : patches) {
            Memory m = new Memory();
            m.set(patch[0],patch[1]);
            try { new Pak(m); throw new AssertionError("Accepted invalid PAK header or extent"); }
            catch (IOException expected) { check(m.closed,"Source leaked on error"); }
        }
        Memory m = new Memory();
        Pak p = new Pak(m);
        check(p.count()==1 && p.has("A") && !p.has("a"),"Exact case lookup");
        check(p.size("A")==4 && p.load("A")[0]==11,"Embedded test record");
        byte[] b = new byte[7];
        try { p.read("A",2,b,0,3); throw new AssertionError("Slice overrun"); }
        catch (IOException expected) {}
        try { p.read("A",0,b,2147483647,3); throw new AssertionError("Destination overflow"); }
        catch (IOException expected) {}
        try { p.open("missing"); throw new AssertionError("Unknown path"); }
        catch (IOException expected) {}
        InputStream s = p.open("A");
        p.close();
        try { s.read(); throw new AssertionError("Read after close"); }
        catch (IOException expected) {}
        check(m.closed && !p.has("A"),"Close");
        System.out.println("Malformed PACK bounds + ownership + closed streams: OK");
    }

    static void archive(Pak p) throws Exception {
        check(p.isShareware106(),"Expected official shareware 1.06 directory");
        check(p.size("gfx/palette.lmp")==768 && p.size("gfx/colormap.lmp")==16385,"LMP");
        check(Pak.le32(p.load("gfx.wad"),0)==0x32444157,"WAD2");
        byte[] header = new byte[124];
        p.read("progs.dat",0,header,0,60);
        check(Pak.le32(header,0)==6 && Pak.le32(header,4)==5927,"QuakeC v6 header");
        MessageDigest all = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[8191];
        int bytes = 0, bsp = 0, mdl = 0, spr = 0;
        for (int i=0;i<p.count();i++) {
            String path = p.name(i);
            InputStream s = p.open(path);
            int n = 0, got;
            while ((got=s.read(buf,0,buf.length))!=-1) {
                all.update(buf,0,got); n += got;
            }
            check(n==p.size(path) && s.available()==0 && s.read()==-1,path);
            s.close();
            bytes += n;
            if (path.endsWith(".bsp")) {
                bsp++;
                p.read(path,0,header,0,124);
                check(Pak.le32(header,0)==29,path);
                for (int l=0;l<15;l++)
                    Pak.bounds(n,Pak.le32(header,4+l*8),Pak.le32(header,8+l*8));
            }
            if (path.endsWith(".mdl") || path.endsWith(".spr")) {
                p.read(path,0,header,0,8);
                if (path.endsWith(".mdl")) {
                    check(Pak.le32(header,0)==0x4f504449 && Pak.le32(header,4)==6,path);
                    mdl++;
                } else {
                    check(Pak.le32(header,0)==0x50534449 && Pak.le32(header,4)==1,path);
                    spr++;
                }
            }
        }
        for (int m=0;m<=8;m++)
            check(p.has(m==0 ? "maps/start.bsp" : "maps/e1m"+m+".bsp"),"Missing level "+m);
        InputStream a=p.open("gfx/palette.lmp"), b=p.open("progs.dat");
        check(a.read()==0 && b.read()==6 && a.skip(2)==2 && a.read()==15,"Interleaved SD cursors");
        b.mark(20); check(b.skip(3)==3 && b.read()==39,"Offset read");
        b.reset(); check(b.read()==0 && b.skip(Long.MAX_VALUE)==p.size("progs.dat")-2,"Reset");
        a.close(); b.close();
        check(ARCHIVE.equals(hex(all.digest())),"All-entry hash");
        System.out.println(p.count()+" files, CRC="+p.directoryCRC()+", "+bytes+" payload bytes, SHA-256 OK");
        System.out.println("QuakeC v6 + palette + colormap + WAD2; "+bsp+" BSP headers (9 levels), "+
                           mdl+" MDL, "+spr+" SPR headers: OK");
    }

    static void waves(Pak p) throws Exception {
        MessageDigest pcm=MessageDigest.getInstance("SHA-256");
        int count=0, bytes=0, wide=0, loops=0;
        QSound q = new QSound(p,null);
        q.volume(1.0f);
        byte[] mixed = new byte[256*4];
        for (int i=0;i<p.count();i++) {
            String path = p.name(i);
            if (!path.endsWith(".wav")) continue;
            QWave w = QWave.load(p,path);
            count++;
            if (w.width==2) wide++;
            if (w.loop>=0) loops++;
            pcm.update(w.pcm);
            bytes += w.pcm.length;
            q.stopAll();
            q.local(path.substring(6));
            check(q.lastError()==null && q.cachedBytes()<=384*1024,"FX cache "+path);
            int pos=0, end=w.samples + 257;
            for (int j=0;j<end;) {
                int n = Math.min(256, end-j);
                q.mix(mixed,0,n);
                for (int frame=0;frame<n;frame++) {
                    if (pos==w.samples && w.loop!=-1) pos=w.loop;
                    int expected = 0;
                    if (pos<w.samples) {
                        expected = w.width==1 ? w.pcm[pos]*248
                            : ((short)Pak.le16(w.pcm,2*pos)*255)>>8;
                        pos++;
                    }
                    check((short)Pak.le16(mixed,4*frame)==expected &&
                          (short)Pak.le16(mixed,4*frame+2)==expected,path);
                }
                j+=n;
            }
        }
        check(PCM.equals(hex(pcm.digest())),"Decoded PCM hash");
        check(count==190 && loops==22 && wide==2,"Audio inventory");
        System.out.println(count+" WAV effects, "+loops+" loops, "+wide+" 16-bit effects, "+
                           bytes+" PCM bytes: decoded SHA-256 + every mono->stereo sample OK");
        byte[] bad = p.load("sound/misc/menu1.wav");
        bad[22]=2;
        try { QWave.decode(bad); throw new AssertionError("Stereo accepted"); }
        catch (IOException expected) {}
        bad[22]=1; bad[4]=-1; bad[5]=-1; bad[6]=-1; bad[7]=-1;
        try { QWave.decode(bad); throw new AssertionError("Corrupt RIFF accepted"); }
        catch (IOException expected) {}
        q.close();
    }

    static void sound(Pak p) throws Exception {
        QSound q = new QSound(p,null);
        q.listener(1,0,0,0,1,0,0);
        q.play("misc/menu1.wav",2,1,100,0,0,1,1);
        q.update();
        byte[] mixed = new byte[8192];
        q.mix(mixed,0,2048);
        boolean hasRight=false;
        for (int i=0;i<mixed.length;i+=4) {
            check(Pak.le16(mixed,i)==0,"Panning left leak");
            hasRight |= Pak.le16(mixed,i+2)!=0;
        }
        check(hasRight,"No right sound");
        q.stop(2,1);
        q.mix(mixed,0,2048);
        check(Arrays.equals(mixed,new byte[mixed.length]),"Stop");
        q.play("misc/menu1.wav",2,1,2000,0,0,1,1);
        q.mix(mixed,0,2048);
        check(Arrays.equals(mixed,new byte[mixed.length]),"Distance");
        q.ambient("ambience/fire1.wav",0,0,0,1,1);
        q.ambient("ambience/fire1.wav",0,0,0,1,1);
        q.leafAmbient(255,255,1);
        q.update();
        q.mix(mixed,0,2048);
        check(!Arrays.equals(mixed,new byte[mixed.length]),"Static and BSP ambience");
        q.stopAll();
        q.local("misc/menu3.wav");
        q.mix(mixed,0,2048);
        q.stopAll();
        q.local("misc/menu3.wav");
        InputStream stream = new QSoundStream(q,false);
        byte[] wav = new byte[44+mixed.length];
        for (int offset=0;offset<wav.length;) {
            int request = Math.min((offset * 13) % 83 + 1, wav.length - offset);
            int n = stream.read(wav,offset,request);
            check(n>0 && n<=request,"Nonaligned MMAPI reads");
            offset+=n;
        }
        check(Pak.le32(wav,0)==0x46464952 && Pak.le16(wav,22)==2 &&
              Pak.le32(wav,24)==11025 && Pak.le16(wav,34)==16,"MMAPI header");
        for (int i=0;i<mixed.length;i++) check(mixed[i]==wav[44+i],"MMAPI PCM framing");
        stream.close();
        check(stream.read()==-1,"MMAPI stream close");
        q.close();
        check(q.cachedBytes()==0,"Cache release");
        System.out.println("Panning, attenuation, stop, ambient, odd-size WAV stream reads: OK");
    }
    public static void main(String[] args) throws Exception {
        malformed();
        Pak p = new Pak(new DesktopPakSource(args[0]));
        try { archive(p); waves(p); sound(p); }
        finally { p.close(); }
        System.out.println("PASS (host; no MMAPI decoder/device claim)");
    }
}
