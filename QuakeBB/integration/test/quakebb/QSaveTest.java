package quakebb;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
public final class QSaveTest {
    public static void main(String[] argv) throws Exception {
        byte[] data=null;
        RandomAccessFile f=new RandomAccessFile(argv[0],"r");
        try {
            f.seek(4); int at=Integer.reverseBytes(f.readInt()), len=Integer.reverseBytes(f.readInt());
            byte[] name=new byte[56];
            for(int i=0;i<len;i+=64){
                f.seek(at+i); f.readFully(name);
                int pos=Integer.reverseBytes(f.readInt()), size=Integer.reverseBytes(f.readInt());
                int n=0; while(n<56&&name[n]!=0)n++;
                if("progs.dat".equals(new String(name,0,n,"US-ASCII"))){data=new byte[size];f.seek(pos);f.readFully(data);break;}
            }
        } finally {f.close();}
        if(data==null)throw new AssertionError("missing original progs");
        QuakeVM vm=new QuakeVM(data);
        boolean[] free=new boolean[QuakeVM.MAX_EDICTS]; free[2]=true;
        vm.entities[vm.field("classname")]=vm.addString("worldspawn");
        vm.entities[vm.stride+vm.field("classname")]=vm.addString("player");
        vm.entities[vm.stride+vm.field("health")]=QuakeVM.bits(81f);
        vm.entities[vm.stride+vm.field("origin")+2]=QuakeVM.bits(42.25f);
        vm.entities[vm.stride+vm.field("think")]=vm.function("player_pain2");
        QSave.Header h=new QSave.Header();h.map="e1m1";h.comment="The Slipgate Complex";h.skill=2;h.time=25.3f;
        QSave q=new QSave(data,vm);byte[] out=q.encode(h,3,free);
        if(!QSave.header(out).comment.equals("The Slipgate Complex"))throw new AssertionError("header");
        QuakeVM clone=new QuakeVM(data);boolean[] cloneFree=new boolean[QuakeVM.MAX_EDICTS];
        if(new QSave(data,clone).apply(out,cloneFree)!=3||!cloneFree[2]||cloneFree[0]||cloneFree[1])throw new AssertionError("edict count/free flags");
        if(QuakeVM.val(clone.entities[clone.stride+clone.field("health")])!=81f||
           QuakeVM.val(clone.entities[clone.stride+clone.field("origin")+2])!=42.25f||
           !clone.functionName(clone.entities[clone.stride+clone.field("think")]).equals("player_pain2"))
            throw new AssertionError("saved fields");
        try { QSave.header(new byte[]{'0','\n'});throw new AssertionError("bad version accepted"); }
        catch(IOException expected) {}
        System.out.println("Version-5 save header and QuakeC entity state round-trip, original progs.dat.");
    }
}
