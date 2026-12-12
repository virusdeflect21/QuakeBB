/*
 * QuakeBB -- Java ME source port of id Software's WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * GPL-2.0-or-later, without warranty. See gnu.txt in the original tree.
 */
package quakebb;

/** common.c COM_Parse and pr_edict.c ED_ParseEpair, ED_LoadFromFile. */
final class QEntityParser {
    private final QGame game;
    private final QuakeVM vm;
    private final byte[] data;
    private int pos,end;
    private final char[] buffer=new char[2048];
    QEntityParser(QGame owner){
        game=owner;vm=owner.vm;data=owner.hull.b;
        pos=owner.hull.ents;end=pos+owner.hull.len;
    }
    private String token(){
        while(true){
            while(pos<end&&data[pos]!=0&&(data[pos]&255)<=32)pos++;
            if(pos>=end||data[pos]==0)return null;
            if(data[pos]=='/'&&pos+1<end&&data[pos+1]=='/'){
                while(pos<end&&data[pos]!='\n')pos++;
            }else break;
        }
        boolean quote=data[pos]=='"';
        if(quote)pos++;
        else if(data[pos]=='{'||data[pos]=='}')return String.valueOf((char)data[pos++]);
        int n=0;
        while(pos<end){
            int c=data[pos]&255;
            if(quote&&c=='"'){pos++;break;}
            if(c==0||(!quote&&(c<=32||c=='{'||c=='}')))break;
            pos++;
            if(c=='\\'&&pos<end)c=data[pos++]=='n'?'\n':'\\';
            if(n==buffer.length)throw new IllegalArgumentException("long BSP entity token");
            buffer[n++]=(char)c;
        }
        return new String(buffer,0,n);
    }
    static float number(String s){
        int n=s.length(),i=0;
        while(i<n&&s.charAt(i)<=' ')i++;
        int p=i;
        if(i<n&&(s.charAt(i)=='-'||s.charAt(i)=='+'))i++;
        while(i<n&&("0123456789.".indexOf(s.charAt(i))>=0))i++;
        try{return i==p?0:Float.parseFloat(s.substring(p,i));}
        catch(NumberFormatException ex){return 0;}
    }
    private void assign(int ent,String name,String v){
        if(name.length()==0||name.charAt(0)=='_')return;
        if(name.equals("angle")){name="angles";v="0 "+v+" 0";}
        if(name.equals("light"))name="light_lev";
        int d=vm.def(name,true);
        if(d<0)return; // Original code ignores editor-only fields.
        int k=vm.offset(d);
        switch(vm.type(d)){
        case 1:game.put(ent,k,vm.addString(v));break;
        case 2:game.set(ent,k,number(v));break;
        case 3:
            int p=0,n=v.length();
            for(int i=0;i<3;i++){
                while(p<n&&v.charAt(p)<=' ')p++;
                int u=p;while(p<n&&v.charAt(p)>' ')p++;
                game.set(ent,k+i,number(v.substring(u,p)));
            }
            break;
        case 4:
            int ref=(int)number(v);
            if(ref<0||ref>=QuakeVM.MAX_EDICTS)throw new IllegalArgumentException("entity "+ref);
            game.put(ent,k,ref);break;
        case 5:
            int field=vm.field(v);
            if(field<0)throw new IllegalArgumentException("field "+v);
            game.put(ent,k,field);break;
        case 6:
            int fn=vm.function(v);
            if(fn==0)throw new IllegalArgumentException("function "+v);
            game.put(ent,k,fn);break;
        }
    }
    void spawnAll(){
        boolean first=true;
        int exclude=game.skill==0?256:game.skill==1?512:1024;
        for(String tok=token();tok!=null;tok=token()){
            if(!"{".equals(tok))throw new IllegalArgumentException("entity missing {");
            int ent=first?0:game.alloc();first=false;
            while(true){
                String key=token();
                if(key==null)throw new IllegalArgumentException("unterminated entity");
                if(key.equals("}"))break;
                String val=token();
                if(val==null||val.equals("}"))throw new IllegalArgumentException("empty entity key");
                assign(ent,key.trim(),val);
            }
            if((((int)game.get(ent,89))&exclude)!=0){game.inhibited++;game.remove(ent);continue;}
            String name=game.text(ent,28);
            int fn=vm.function(name);
            if(fn==0){game.unknown++;game.remove(ent);continue;}
            game.g[28]=ent;
            vm.execute(fn);
            game.spawned++;
        }
        if(first)throw new IllegalArgumentException("no world entity");
    }
}

