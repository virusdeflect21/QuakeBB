package quakebb;

import java.io.IOException;
import java.io.RandomAccessFile;

public final class QGfxPakTest {
    private static int le(RandomAccessFile file) throws IOException { return Integer.reverseBytes(file.readInt()); }
    public static void main(String[] argv) throws Exception {
        final RandomAccessFile file = new RandomAccessFile(argv[0], "r");
        try {
            if (file.readInt() != 0x5041434b) throw new IOException("not a PAK");
            final int table = le(file), size = le(file);
            QGfx.Read read = new QGfx.Read() {
                public byte[] load(String path) throws IOException {
                    byte[] name = new byte[56];
                    for (int off = 0; off < size; off += 64) {
                        file.seek(table + off);
                        file.readFully(name);
                        int n = 0;
                        while (n < name.length && name[n] != 0) n++;
                        int pos = le(file), len = le(file);
                        if (new String(name, 0, n, "US-ASCII").equals(path)) {
                            byte[] data = new byte[len];
                            file.seek(pos);
                            file.readFully(data);
                            return data;
                        }
                    }
                    throw new IOException("no asset " + path);
                }
            };
            QGfx gfx = new QGfx(read.load("gfx.wad"), read.load("gfx/palette.lmp"));
            if (gfx.wadPic("sbar").width != 320) throw new AssertionError("status bar width");
            QGfx.MainMenus menus = new QGfx.MainMenus(gfx, read);
            int[] frame = new int[320*240];
            menus.draw(gfx, frame, 320, 240, false, 0, 100);
            int filled = 0;
            for (int i=0; i<frame.length; i++) if (frame[i] != 0) filled++;
            if (filled < 3000 || frame[320*239] != 0) throw new AssertionError("unexpected palette compositing");
            int[] other = new int[frame.length];
            menus.draw(gfx, other, 320, 240, true, 1, 300);
            if (java.util.Arrays.equals(frame, other)) throw new AssertionError("menu states must differ");
            gfx.glyph(other,320,240,-1,-2,'A');
            QConsole console=new QConsole(gfx,read);
            QCommands cli=new QCommands(console,null);
            cli.define("skill","1");
            String cmd="skill 3";
            for (int i=0;i<cmd.length();i++) console.key(cmd.charAt(i),cli);
            console.key(13,cli); cli.executeFrame();
            if(!cli.value("skill").equals("3")) throw new AssertionError("console dispatch");
            console.draw(other,320,240,120,100);
            final StringBuffer commands = new StringBuffer();
            QMenu menu = new QMenu(gfx,read,new QMenu.Host() {
                public boolean active() { return false; }
                public boolean canSave() { return false; }
                public String saveDescription(int i) { return null; }
                public void sound(String s) {}
                public void command(String s) { commands.append(s); }
                public void quit() {}
                public float option(int i) {return 0;}
                public void adjust(int i,int dir) {}
            });
            menu.key(13);
            if(menu.state()!=QMenu.SINGLE) throw new AssertionError("single player menu");
            menu.key(129);
            menu.key(13);
            if(menu.state()!=QMenu.LOAD) throw new AssertionError("load menu");
            menu.key(13);
            if(menu.state()!=QMenu.LOAD || commands.length()!=0) throw new AssertionError("empty slot loaded");
            menu.key(27);
            menu.key(128);
            menu.key(13);
            if(menu.visible() || !commands.toString().equals("maxplayers 1\nmap start\n"))
                throw new AssertionError("original startup flow");
            new QHud(gfx).draw(other,320,240,1|256,1,100,0,25,new int[]{25,0,0,0},null,5f,false,true);
            if (other[320*218] == 0) throw new AssertionError("HUD did not draw");
            System.out.println("Original WAD2/font/sbar and 11 PAK menu QPICs loaded; " + filled + " original pixels composited in main-menu fixture.");
        } finally { file.close(); }
    }
}




