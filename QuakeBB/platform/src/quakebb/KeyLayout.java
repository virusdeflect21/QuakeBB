// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

/** Physical QWERTY -> WinQuake/keys.h. No MIDP dependency. */
public final class KeyLayout {
    public static final int TIMING = 256;
    private final int[] normal = new int[128];
    private volatile boolean text;

    public KeyLayout(String overrides) {
        int i;
        for (i=32; i<127; ++i) normal[i]=i;
        normal[8]=127; normal[127]=127;
        normal[10]=normal[13]=13; normal[27]=27;
        normal['w']=128; normal['s']=129;
        normal['j']=130; normal['l']=131;
        normal['h']=normal['f']=133; normal['b']=134;
        normal['i']=149; normal['k']=150;
        normal['u']=151; normal['n']=147; normal['m']=152;
        normal['o']=normal['#']=27; normal['p']=13;
        normal['c']=96; normal['v']=TIMING;
        if (overrides!=null) configure(overrides);
    }

    /** A semicolon-separated list of decimal source=Quake-key codes. */
    private void configure(String bindings) {
        int p=0;
        while (p<bindings.length()) {
            int end=bindings.indexOf(';',p);
            if (end<0) end=bindings.length();
            int eq=bindings.indexOf('=',p);
            if (eq<=p || eq>=end) throw new IllegalArgumentException("Bad QuakeBB-Keys");
            int src=Integer.parseInt(bindings.substring(p,eq).trim());
            int dst=Integer.parseInt(bindings.substring(eq+1,end).trim());
            if (src<1 || src>=128 || dst<0 || dst>TIMING)
                throw new IllegalArgumentException("QuakeBB-Keys range");
            normal[fold(src)]=dst;
            p=end+1;
        }
    }

    public static int fold(int code) {
        return code>='A' && code<='Z' ? code+32 : code;
    }

    /** Call once per physical press, never on auto-repeat or release. */
    public int press(int raw, int action) {
        int key=fold(raw);
        if (text) {
            if (key==96 || key=='#' || key==27) {
                text=false;
                return 96;
            }
            if (key>=32 && key<127) return key;
        }
        int code=(key>0 && key<128) ? normal[key] : action;
        if (code==96) text=true;
        return code;
    }
    public void textMode(boolean active) { text=active; }
    public boolean isText() { return text; }
}
