// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

import java.io.IOException;
import javax.microedition.midlet.MIDlet;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.game.GameCanvas;

/**
 * Real CLDC/MIDP entry point. The engine thread owns the PAK, keys, game
 * and framebuffer. UI callbacks never advance or mutate engine state.
 */
public abstract class QuakePlatform extends MIDlet implements CommandListener {
    private Surface surface;
    private String dataURL;
    /** Resolved id1 directory including trailing slash, valid from createEngine(). */
    protected final String id1URL() { return dataURL; }
    private static final Command QUIT=new Command("Exit QuakeBB",Command.EXIT,1);

    private static final Command CONSOLE=new Command("Toggle console",Command.SCREEN,2);
    private static final Command METRICS=new Command("Frame timing",Command.SCREEN,3);

    protected abstract QEngine createEngine();

    /** Diagnostic entry points may return a text report; game default is null. */
    protected String diagnostic() { return null; }

    protected final void startApp() {
        if (surface==null) {
            surface=new Surface(this);
            surface.addCommand(QUIT);
            surface.addCommand(CONSOLE);
            surface.addCommand(METRICS);
            surface.setCommandListener(this);
            Display.getDisplay(this).setCurrent(surface);
            new Thread(surface).start();
        }
        surface.pause(false);
    }
    protected final void pauseApp() { if (surface!=null) surface.pause(true); }
    protected final void destroyApp(boolean force) {
        if (surface!=null) surface.stop();
    }
    protected final void exitGame() {
        if (surface!=null) surface.stop();
        notifyDestroyed();
    }
    public final void commandAction(Command command, Displayable source) {
        if (command==QUIT) exitGame();
        else if (command==CONSOLE) surface.toggleConsole();
        else if (command==METRICS) surface.timing=!surface.timing;
    }

    private static final class Surface extends GameCanvas implements Runnable {
        private static final int W=320,H=240;
        private static final String INTERNAL="file:///store/home/user/QuakeBB/id1/pak0.pak";
        private static final String CARD="file:///SDCard/QuakeBB/id1/pak0.pak";
        private final QuakePlatform app;
        private final KeyPump keys=new KeyPump();
        private final KeyLayout layout;
        private final Font font=Font.getFont(Font.FACE_SYSTEM,Font.STYLE_PLAIN,Font.SIZE_SMALL);
        private volatile boolean stopped,paused,visible,timing;
        private volatile boolean newClock=true;
        private volatile int lastKey;
        private long window,lastPresent;
        private int frames,worst;
        private String metrics="Measuring...";
        private String loading="Opening pak0.pak";

        Surface(QuakePlatform app) {
            super(false); // physical key callbacks, not GameCanvas polling
            this.app=app;
            setFullScreenMode(true);
            layout=new KeyLayout(app.getAppProperty("QuakeBB-Keys"));
        }
        void stop() { stopped=true; keys.releaseAll(); }
        void toggleConsole() {
            if (stopped || paused) return;
            layout.textMode(!layout.isText());
            keys.down(-10000,96);
            keys.up(-10000);
        }
        void pause(boolean b) {
            paused=b;
            if (b) keys.releaseAll();
            newClock=true;
        }
        protected void showNotify() { visible=true; newClock=true; }
        protected void hideNotify() { visible=false; keys.releaseAll(); newClock=true; }

        private int virtualKey(int code) {
            if (code==-8) return 127; // common MIDP backspace
            try {
                switch (getGameAction(code)) {
                    case UP: return 128;
                    case DOWN: return 129;
                    case LEFT: return 130;
                    case RIGHT: return 131;
                    case FIRE: return 13;
                    default: return 0;
                }
            } catch (IllegalArgumentException unknown) { return 0; }
        }
        protected void keyPressed(int code) {
            if (paused || !visible || stopped) return;
            lastKey=code;
            int source=KeyLayout.fold(code);
            if (keys.pressed(source)) return;
            int key=layout.press(code,(code<=0 || code>127)?virtualKey(code):0);
            if (key==KeyLayout.TIMING) { timing=!timing; return; }
            keys.down(source,key);
        }
        protected void keyReleased(int code) { keys.up(KeyLayout.fold(code)); }
        protected void keyRepeated(int code) {
            // Continuous movement comes from held states, not keyboard auto-repeat.
        }

        private Pak loadPak() throws IOException {
            String custom=app.getAppProperty("QuakeBB-Pak");
            String path=custom;
            FilePakSource file;
            if (custom!=null && custom.length()>0) file=new FilePakSource(custom);
            else {
                try { path=INTERNAL; file=new FilePakSource(path); }
                catch (IOException internal) {
                    try { path=CARD; file=new FilePakSource(path); }
                    catch (IOException card) { throw new IOException("Cannot open "+INTERNAL+" or "+CARD); }
                }
            }
            Pak pak=new Pak(file);
            app.dataURL=path.substring(0,path.lastIndexOf('/')+1);
            return pak;
        }

        private void notice(Graphics g,String text) {
            int w=getWidth(),h=getHeight(),line=font.getHeight();
            g.setFont(font); g.setColor(0x0f1317); g.fillRect(0,0,w,h);
            g.setColor(0xe9eeea);
            int x=8,y=6,begin=0;
            while (begin<text.length() && y+line<=h) {
                int end=begin, width=0;
                while (end<text.length() && text.charAt(end)!='\n') {
                    int next=font.charWidth(text.charAt(end));
                    if (width+next>w-16 && end>begin) break;
                    width+=next; ++end;
                }
                if (end>begin) g.drawSubstring(text,begin,end-begin,x,y,Graphics.TOP|Graphics.LEFT);
                begin=end;
                if (begin<text.length() && text.charAt(begin)=='\n') ++begin;
                y+=line;
            }
        }
        private void overlay(Graphics g) {
            g.setFont(font); g.setColor(0x000000);
            g.fillRect(0,0,getWidth(),font.getHeight()+2);
            g.setColor(0xe4ffb0);
            g.drawString(metrics,1,0,Graphics.TOP|Graphics.LEFT);
        }
        private void measure(long now) {
            if (lastPresent==0 || now<lastPresent) {
                frames=worst=0; window=lastPresent=now; return;
            }
            int elapsed=(int)Math.min(2147483647L,now-lastPresent);
            lastPresent=now;
            if (elapsed>worst) worst=elapsed;
            ++frames;
            long ms=now-window;
            if (ms>=2000) {
                if (timing) {
                    int fps10=(int)(10000L*frames/ms);
                    metrics=(fps10/10)+"."+(fps10%10)+" fps "+(ms/frames)+"/"+worst+
                        "ms "+(Runtime.getRuntime().freeMemory()/1024)+"K k"+lastKey;
                }
                frames=worst=0; window=now;
            }
        }
        private void sleep(int ms) {
            if (ms>0) try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
        }
        public void run() {
            Pak pak=null; QEngine engine=null;
            Graphics g=getGraphics();
            int[] rgb=null;
            try {
                while (!stopped && (!visible || paused)) sleep(50);
                if (stopped) return;
                notice(g,loading); flushGraphics();
                pak=loadPak();
                if (stopped) return;
                loading="Starting engine";
                notice(g,loading); flushGraphics();
                rgb=new int[W*H];
                engine=app.createEngine();
                engine.init(pak,new RmsSaves("QuakeBB.s"));
                loading="Engine frame";
                QPlatformState state=(engine instanceof QPlatformState)?(QPlatformState)engine:null;
                boolean background=false;
                long previous=0,deadline=0;
                int remainder=0;
                while (!stopped) {
                    if (paused || !visible) {
                        if (!background) {
                            background=true;
                            keys.drain(engine);
                            if (state!=null) state.suspended(true);
                        }
                        sleep(50);
                        continue;
                    }
                    if (background) {
                        background=false;
                        if (state!=null) state.suspended(false);
                        newClock=true;
                    }
                    long now=System.currentTimeMillis();
                    if (newClock || now<previous) {
                        newClock=false;
                        previous=now-33; deadline=now; remainder=0;
                        window=now; lastPresent=0; frames=worst=0;
                    }
                    if (now<deadline) { sleep((int)Math.min(34L,deadline-now)); continue; }
                    int dt=(int)Math.max(1L,Math.min(100L,now-previous));
                    previous=now;
                    keys.drain(engine);
                    engine.frame(dt,rgb);
                    if (state!=null) layout.textMode(state.textInput());
                    if (paused || !visible || stopped) continue;
                    String diagnostic=app.diagnostic();
                    if (diagnostic!=null) notice(g,diagnostic);
                    else {
                        int w=getWidth(), h=getHeight();
                        if (w!=W || h!=H) { g.setColor(0); g.fillRect(0,0,w,h); }
                        g.drawRGB(rgb,0,W,(w-W)/2,(h-H)/2,W,H,false);
                    }
                    if (timing) overlay(g);
                    flushGraphics();
                    long finish=System.currentTimeMillis();
                    measure(finish);
                    deadline+=33;
                    if (++remainder==3) { ++deadline; remainder=0; }
                    if (finish>deadline) deadline=finish; // no catch-up burst
                }
            } catch (Throwable problem) {
                rgb=null;
                if (!stopped) {
                    String message="QuakeBB: "+loading+"\n"+problem.toString()+
                        "\nCheck device memory, file permissions and the original PAK.";
                    notice(g,message); flushGraphics();
                }
            } finally {
                try { if (engine!=null) engine.close(); }
                finally { if (pak!=null) try { pak.close(); } catch (IOException ignored) {} }
            }
        }
    }
}

