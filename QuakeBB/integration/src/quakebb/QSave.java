/*
 * QuakeBB version-5 single-player save codec.
 * From WinQuake/host_cmd.c and pr_edict.c (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;

public final class QSave {
    public static final int VERSION=5, PARMS=16, STYLES=64;
    private static final int MAX_BYTES=2*1024*1024, FLAG=32768;
    private static final int STRING=1, FLOAT=2, VECTOR=3, ENTITY=4, FIELD=5, FUNCTION=6;
    private final byte[] prog;
    private final QuakeVM vm;
    private final int gd, gcount, fd, fcount;

    public static final class Header {
        public String comment, map;
        public float time;
        public int skill;
        public final float[] spawn=new float[PARMS];
        public final String[] styles=new String[STYLES];
        private int body;
    }
    public QSave(byte[] progs, QuakeVM vm) {
        this.prog=progs; this.vm=vm;
        gd=QuakeVM.le(progs,16); gcount=QuakeVM.le(progs,20);
        fd=QuakeVM.le(progs,24); fcount=QuakeVM.le(progs,28);
    }
    public byte[] encode(Header h,int count,boolean[] free) throws IOException {
        if(count<2 || count>QuakeVM.MAX_EDICTS || free.length<count) throw new IOException("edict count");
        check(h);
        StringBuffer out=new StringBuffer(16384);
        out.append(VERSION).append('\n').append(safeLine(h.comment).replace(' ','_')).append('\n');
        for(int i=0;i<PARMS;i++) out.append(Float.toString(h.spawn[i])).append('\n');
        out.append(h.skill).append('\n').append(h.map).append('\n').append(Float.toString(h.time)).append('\n');
        for(int i=0;i<STYLES;i++) out.append(h.styles[i]==null?"m":safeLine(h.styles[i])).append('\n');
        out.append("{\n");
        for(int i=0;i<gcount;i++) {
            int p=gd+i*8,t=QuakeVM.u16(prog,p);
            if((t & FLAG)!=0 && ((t & ~FLAG)==STRING || (t & ~FLAG)==FLOAT || (t & ~FLAG)==ENTITY))
                pair(out,name(p),format(t&~FLAG,vm.globals,vm.offset(p)));
        }
        out.append("}\n");
        for(int ent=0;ent<count;ent++) {
            out.append("{\n");
            if(!free[ent]) for(int i=1;i<fcount;i++) {
                int p=fd+i*8,t=vm.type(p); String n=name(p);
                if(n.length()>=2 && n.charAt(n.length()-2)=='_') continue;
                if(t<STRING || t>FUNCTION) continue;
                int at=ent*vm.stride+vm.offset(p);
                if(vm.entities[at]!=0 || (t==VECTOR && (vm.entities[at+1]!=0 || vm.entities[at+2]!=0)))
                    pair(out,n,format(t,vm.entities,at));
            }
            out.append("}\n");
            if(out.length()>MAX_BYTES) throw new IOException("save exceeds 2 MiB");
        }
        byte[] b=new byte[out.length()];
        for(int i=0;i<b.length;i++) {
            char c=out.charAt(i);
            if(c>255) throw new IOException("save value outside Quake byte charset");
            b[i]=(byte)c;
        }
        return b;
    }
    private String name(int p) { return vm.string(QuakeVM.le(prog,p+4)); }
    private String format(int type,int[] a,int at) throws IOException {
        if(type==STRING) return vm.string(a[at]);
        if(type==ENTITY) return Integer.toString(a[at]);
        if(type==FUNCTION) return vm.functionName(a[at]);
        if(type==FIELD) {
            for(int i=1;i<fcount;i++) if(vm.offset(fd+i*8)==a[at]) return name(fd+i*8);
            throw new IOException("unknown field offset");
        }
        if(type==VECTOR) return Float.toString(QuakeVM.val(a[at]))+" "+
            Float.toString(QuakeVM.val(a[at+1]))+" "+Float.toString(QuakeVM.val(a[at+2]));
        return Float.toString(QuakeVM.val(a[at]));
    }
    private static void pair(StringBuffer out,String k,String v) throws IOException {
        if(k.indexOf('"')>=0||v.indexOf('"')>=0||v.indexOf(0)>=0) throw new IOException("unrepresentable save string");
        out.append('"').append(k).append("\" \"").append(v).append("\"\n");
    }
    public static Header header(byte[] bytes) throws IOException { return parseHeader(new In(bytes)); }
    private static Header parseHeader(In in) throws IOException {
        if(integer(in.line())!=VERSION) throw new IOException("expected Quake save version 5");
        Header h=new Header();
        h.comment=in.line().replace('_',' ');
        for(int i=0;i<PARMS;i++) h.spawn[i]=number(in.line());
        h.skill=(int)(number(in.line())+0.1f);
        h.map=in.line();
        h.time=number(in.line());
        for(int i=0;i<STYLES;i++) h.styles[i]=in.line();
        check(h);
        h.body=in.p;
        return h;
    }
    private static void check(Header h) throws IOException {
        if(h.comment==null||h.map==null||h.map.length()==0||h.map.length()>32||h.skill<0||h.skill>3||
            Float.isNaN(h.time)||Float.isInfinite(h.time)||h.time<0) throw new IOException("invalid save header");
        for(int i=0;i<h.map.length();i++) {
            char c=h.map.charAt(i);
            if(!((c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='_')) throw new IOException("unsafe map name");
        }
    }
    // Call after successfully creating a fresh server for Header.map, before running its next frame.
    // Never apply a possibly corrupt save directly to the only live game instance.
    public int apply(byte[] bytes,boolean[] free) throws IOException {
        In in=new In(bytes); Header h=parseHeader(in); in.p=h.body;
        if(free.length<QuakeVM.MAX_EDICTS) throw new IOException("short free table");
        readDict(in,false,vm.globals,0);
        int entities=0;
        for(int i=0;i<vm.entities.length;i++) vm.entities[i]=0;
        for(int i=0;i<free.length;i++) free[i]=true;
        while(in.more()) {
            if(entities>=QuakeVM.MAX_EDICTS) throw new IOException("too many saved edicts");
            free[entities]=!readDict(in,true,vm.entities,entities*vm.stride);
            entities++;
        }
        if(entities<2 || free[0] || free[1]) throw new IOException("missing saved world or player");
        return entities;
    }
    private boolean readDict(In in,boolean field,int[] arr,int base) throws IOException {
        if(!"{".equals(in.token())) throw new IOException("expected edict brace");
        boolean nonempty=false;
        for(;;) {
            String key=in.token();
            if("}".equals(key)) return nonempty;
            if(key==null || "{".equals(key)) throw new IOException("truncated save");
            String val=in.token();
            if(val==null) throw new IOException("missing save value");
            nonempty=true;
            int p=vm.def(key,field);
            if(p<0) continue;
            int type=vm.type(p), at=base+vm.offset(p);
            if(type==STRING) arr[at]=vm.addString(val);
            else if(type==FLOAT) arr[at]=QuakeVM.bits(number(val));
            else if(type==VECTOR) {
                QCommands.Args a=QCommands.parse(val);
                if(a.count()!=3) throw new IOException("vector needs three numbers");
                for(int i=0;i<3;i++) arr[at+i]=QuakeVM.bits(number(a.get(i)));
            } else if(type==ENTITY) {
                int en=integer(val);
                if(en<0||en>=QuakeVM.MAX_EDICTS) throw new IOException("invalid entity reference");
                arr[at]=en;
            } else if(type==FIELD) {
                int f=vm.field(val);
                if(f<0) throw new IOException("unknown field "+val);
                arr[at]=f;
            } else if(type==FUNCTION) {
                int fn=vm.function(val);
                if(fn==0 && val.length()!=0) throw new IOException("unknown function "+val);
                arr[at]=fn;
            }
        }
    }
    private static String safeLine(String s) throws IOException {
        if(s.length()==0 || s.indexOf('\r')>=0 || s.indexOf('\n')>=0 || s.indexOf(0)>=0)
            throw new IOException("invalid save header line");
        return s;
    }
    private static int integer(String s) throws IOException {
        try { return Integer.parseInt(s); } catch(NumberFormatException e) { throw new IOException("invalid save integer"); }
    }
    private static float number(String s) throws IOException {
        try { float v=Float.parseFloat(s); if (!Float.isNaN(v)&&!Float.isInfinite(v)) return v; }
        catch(NumberFormatException e) {}
        throw new IOException("invalid save float");
    }
    private static final class In {
        final byte[] b; int p;
        In(byte[] bytes) throws IOException {
            if(bytes==null || bytes.length>MAX_BYTES) throw new IOException("invalid save size");
            b=bytes;
        }
        boolean more() {
            while(p<b.length && (b[p]&255)<=32) p++;
            return p<b.length;
        }
        String take(int start,int end) {
            char[] c=new char[end-start];
            for(int i=start;i<end;i++) c[i-start]=(char)(b[i]&255);
            return new String(c);
        }
        String line() throws IOException {
            int start=p;
            while(p<b.length && b[p]!='\n') p++;
            if(p>=b.length || p-start>4096) throw new IOException("invalid save line");
            int end=p++;
            if(end>start && b[end-1]=='\r') end--;
            return take(start,end);
        }
        String token() throws IOException {
            if(!more()) return null;
            int start=p++;
            if(b[start]=='"') {
                while(p<b.length && b[p]!='"') p++;
                if(p>=b.length || p-start>32768) throw new IOException("invalid save token");
                return take(start+1,p++);
            }
            if(b[start]=='{' || b[start]=='}') return take(start,p);
            throw new IOException("expected quoted save token");
        }
    }
}
