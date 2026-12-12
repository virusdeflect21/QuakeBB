/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/**
 * pr_comp.h, pr_edict.c and pr_exec.c. Words stay raw, not converted to
 * float unless a floating-point instruction needs them. Entity references
 * are edict indices; internal pointers are flat word offsets, never Java
 * object or C memory addresses. Only signed branch displacements may be <0.
 */
public final class QuakeVM {
    public interface Builtins {
        void builtin(int number, int count);
    }
    public static final int MAX_EDICTS=600, SELF=28, OTHER=29, TIME=31;
    public final int stride, numStatements, numFunctions;
    public final int[] globals, entities;
    public boolean active;
    public Builtins builtins;
    private final byte[] progs;
    private final int functions, strings, stringSize, gdefs, ngdefs, fdefs, nfdefs, initial;
    private final short[] code;
    private final int[] pcStack=new int[32], fnStack=new int[32], locals=new int[2048];
    private int depth, used, pc, current;
    public int instructions;
    private String[] extra=new String[128];
    private int extraCount;
    private final int[] cacheOffsets=new int[256];
    private final String[] cacheStrings=new String[256];

    static int u16(byte[] a,int i) {return (a[i]&255)|((a[i+1]&255)<<8);}
    static int le(byte[] a,int i) {return u16(a,i)|(u16(a,i+2)<<16);}
    static int bits(float x) {return Float.floatToIntBits(x);}
    static float val(int x) {return Float.intBitsToFloat(x);}
    private int at(int i){return le(progs,i);}
    private int section(int i,int size){
        int start=at(i),count=at(i+4);
        if(start<60||count<0||start>progs.length||count>(progs.length-start)/size)
            throw new IllegalArgumentException("progs.dat table "+i);
        return start;
    }
    public QuakeVM(byte[] data){
        progs=data;
        if(data==null||data.length<60||at(0)!=6||at(4)!=5927)
            throw new IllegalArgumentException("Need Quake progs v6/5927");
        int statements=section(8,8);
        numStatements=at(12);
        gdefs=section(16,8); ngdefs=at(20);
        fdefs=section(24,8); nfdefs=at(28);
        functions=section(32,36); numFunctions=at(36);
        strings=section(40,1); stringSize=at(44);
        initial=section(48,4); stride=at(56);
        if(stride<105||stride>4096||numStatements<2||numFunctions<2||stringSize<1||
            progs[strings]!=0||progs[strings+stringSize-1]!=0||at(52)<92||at(52)>65536)
            throw new IllegalArgumentException("Invalid progs.dat header");
        globals=new int[at(52)];
        entities=new int[MAX_EDICTS*stride];
        code=new short[4*numStatements];
        for(int i=0;i<code.length;i++) code[i]=(short)u16(data,statements+i*2);
        for(int i=1;i<numFunctions;i++){
            int p=functions+i*36, entry=at(p), base=at(p+4), count=at(p+8), n=at(p+24);
            if(entry>=numStatements||base<0||count<0||base>globals.length-count||n<0||n>8)
                throw new IllegalArgumentException("Invalid function "+i);
            if(entry<0) continue;
            int size=0;
            for(int j=0;j<n;j++){
                int w=data[p+28+j]&255;
                if(w!=1&&w!=3) throw new IllegalArgumentException("Bad parameter width "+i);
                size+=w;
            }
            // qcc omits the local-save range for several nonrecursive functions.
            if(size>globals.length-base) throw new IllegalArgumentException("Bad locals "+i);
        }
        reset();
    }

    public void reset(){
        for(int i=0;i<globals.length;i++) globals[i]=at(initial+4*i);
        for(int i=0;i<entities.length;i++) entities[i]=0;
        for(int i=0;i<extraCount;i++) extra[i]=null;
        extraCount=0; depth=used=pc=current=instructions=0; active=false;
    }
    public String string(int index){
        if(index==0) return "";
        if(index<0){
            if(index==-2147483648) return temporary;
            return extra[-index-1];
        }
        if(index>=stringSize) throw new IllegalArgumentException("Bad string "+index);
        int k=(index^(index>>>8))&255;
        if(cacheOffsets[k]==index) return cacheStrings[k];
        int o=strings+index,n=0;
        while(progs[o+n]!=0)n++;
        char[] a=new char[n];
        for(int i=0;i<n;i++)a[i]=(char)(progs[o+i]&255);
        cacheOffsets[k]=index; return cacheStrings[k]=new String(a);
    }
    private String temporary="";
    public int tempString(String s) { temporary=s; return -2147483648; }
    public int addString(String s){
        if(s==null||s.length()==0)return 0;
        for(int i=0;i<extraCount;i++)if(s.equals(extra[i]))return -1-i;
        if(extraCount==extra.length){
            String[] t=new String[extra.length*2];
            System.arraycopy(extra,0,t,0,extra.length); extra=t;
        }
        extra[extraCount++]=s;return -extraCount;
    }
    int stringCount(){return extraCount;}
    private boolean eq(int index,String name){
        if(index<0||index>=stringSize-name.length())return false;
        int o=strings+index;
        for(int i=0;i<name.length();i++)if(name.charAt(i)!=(progs[o+i]&255))return false;
        return progs[o+name.length()]==0;
    }
    public int function(String name){
        for(int i=1;i<numFunctions;i++)
            if(eq(at(functions+36*i+16),name))return i;
        return 0;
    }
    public String functionName(int fn){return string(at(functions+36*fn+16));}
    int def(String name,boolean field){
        int n=field?nfdefs:ngdefs, p=field?fdefs:gdefs;
        for(int i=1;i<n;i++)if(eq(at(p+8*i+4),name))return p+8*i;
        return -1;
    }
    int type(int def){return u16(progs,def)&32767;}
    int offset(int def){return u16(progs,def+2);}
    public int field(String name){int d=def(name,true);return d<0?-1:offset(d);}
    public int global(String name){int d=def(name,false);return d<0?-1:offset(d);}
    public float f(int index){return val(globals[index]);}
    public void set(int index,float v){globals[index]=bits(v);}
    private void bool(int i,boolean v){globals[i]=v?0x3f800000:0;}
    private RuntimeException error(String reason){
        return new RuntimeException("QuakeC "+functionName(current)+":"+pc+": "+reason);
    }
    private void enter(int fn){
        if(fn<=0||fn>=numFunctions)throw error("bad function "+fn);
        int p=functions+fn*36, start=at(p+4), n=at(p+8), first=at(p);
        if(first<0)throw error("called builtin as program");
        if(depth+1>=32||used>locals.length-n)throw error("stack overflow");
        fnStack[depth]=current;pcStack[depth++]=pc;
        if(n!=0)System.arraycopy(globals,start,locals,used,n);
        used+=n;
        int params=at(p+24);
        for(int i=0;i<params;i++){
            int words=progs[p+28+i];
            for(int j=0;j<words;j++)globals[start++]=globals[4+i*3+j];
        }
        current=fn;pc=first;
    }
    private void leave(){
        int p=functions+current*36, n=at(p+8);
        used-=n;
        if(n!=0)System.arraycopy(locals,used,globals,at(p+4),n);
        current=fnStack[--depth];pc=pcStack[depth];
    }
    public void execute(String name){execute(function(name));}
    public void execute(int fn){
        int caller=depth;
        try{run(fn,caller);}
        finally{while(depth>caller) leave();}
    }
    private void run(int fn,int caller){
        enter(fn);
        int runaway=100000;
        final int[] g=globals,e=entities;
        while(true){
            if(--runaway==0)throw error("runaway loop");
            if(pc<0||pc>=numStatements)throw error("bad branch");
            int i=4*pc++, op=code[i], a=code[i+1]&65535,b=code[i+2]&65535,c=code[i+3]&65535;
            instructions++;
            switch(op){
            case 0:case 43: // DONE / RETURN
                g[1]=g[a];g[2]=g[a+1];g[3]=g[a+2];
                leave();if(depth==caller)return;
                break;
            case 1:set(c,f(a)*f(b));break;
            case 2:set(c,f(a)*f(b)+f(a+1)*f(b+1)+f(a+2)*f(b+2));break;
            case 3:case 4:{
                int pos=op==3?b:a;float scale=f(op==3?a:b);
                for(int j=0;j<3;j++)set(c+j,scale*f(pos+j));
                break;
            }
            case 5:set(c,f(a)/f(b));break;
            case 6:set(c,f(a)+f(b));break;
            case 7:for(int j=0;j<3;j++)set(c+j,f(a+j)+f(b+j));break;
            case 8:set(c,f(a)-f(b));break;
            case 9:for(int j=0;j<3;j++)set(c+j,f(a+j)-f(b+j));break;
            case 10:bool(c,f(a)==f(b));break;
            case 11:bool(c,f(a)==f(b)&&f(a+1)==f(b+1)&&f(a+2)==f(b+2));break;
            case 12:bool(c,g[a]==g[b]||string(g[a]).equals(string(g[b])));break;
            case 13:case 14:bool(c,g[a]==g[b]);break;
            case 15:bool(c,f(a)!=f(b));break;
            case 16:bool(c,f(a)!=f(b)||f(a+1)!=f(b+1)||f(a+2)!=f(b+2));break;
            case 17:set(c,string(g[a]).compareTo(string(g[b])));break;
            case 18:case 19:bool(c,g[a]!=g[b]);break;
            case 20:bool(c,f(a)<=f(b));break;
            case 21:bool(c,f(a)>=f(b));break;
            case 22:bool(c,f(a)<f(b));break;
            case 23:bool(c,f(a)>f(b));break;
            case 24:case 25:case 26:case 27:case 28:case 29:case 30:{
                int ent=g[a],off=g[b];
                if(ent<0||ent>=MAX_EDICTS||off<0||off>stride-(op==25?3:1))throw error("bad field");
                int ptr=ent*stride+off;
                if(op==30){
                    if(active&&ent==0)throw error("assignment to world entity");
                    g[c]=ptr;
                }else if(op==25)System.arraycopy(e,ptr,g,c,3);
                else g[c]=e[ptr];
                break;
            }
            case 31:case 33:case 34:case 35:case 36:g[b]=g[a];break;
            case 32:System.arraycopy(g,a,g,b,3);break;
            case 37:case 39:case 40:case 41:case 42:e[g[b]]=g[a];break;
            case 38:System.arraycopy(g,a,e,g[b],3);break;
            case 44:bool(c,f(a)==0);break;
            case 45:bool(c,f(a)==0&&f(a+1)==0&&f(a+2)==0);break;
            case 46:bool(c,g[a]==0||string(g[a]).length()==0);break;
            case 47:case 48:bool(c,g[a]==0);break;
            case 49:case 50:if((g[a]!=0)==(op==49))pc+=(short)b-1;break;
            case 51:case 52:case 53:case 54:case 55:case 56:case 57:case 58:case 59:{
                int target=g[a];
                if(target<=0||target>=numFunctions)throw error("bad function "+target);
                int start=at(functions+36*target);
                if(start<0){
                    if(builtins==null)throw error("no builtin host for "+(-start));
                    builtins.builtin(-start,op-51);
                }else enter(target);
                break;
            }
            case 60:{ // STATE
                int base=g[SELF]*stride;
                e[base+46]=bits((float)(f(TIME)+0.1));
                if(f(a)!=val(e[base+30]))e[base+30]=g[a];
                e[base+44]=g[b];break;
            }
            case 61:pc+=(short)a-1;break;
            case 62:bool(c,f(a)!=0&&f(b)!=0);break;
            case 63:bool(c,f(a)!=0||f(b)!=0);break;
            case 64:set(c,(int)f(a)&(int)f(b));break;
            case 65:set(c,(int)f(a)|(int)f(b));break;
            default:throw error("bad opcode "+op);
            }
        }
    }
}

