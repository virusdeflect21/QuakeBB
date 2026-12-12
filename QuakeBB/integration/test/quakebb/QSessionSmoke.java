package quakebb;
public final class QSessionSmoke {
    public static void main(String[] args) throws Exception {
        Pak pak=new Pak(new DesktopPakSource(args[0]));
        try {
            QSession s=new QSession(null,null);
            s.init(pak,new SaveStore(){
                byte[][] slots=new byte[12][];
                public void write(int n,byte[] payload){slots[n]=payload;}
                public byte[] read(int n){return slots[n];}
            });
            int[] rgb=new int[320*240];
            s.frame(33,rgb);
            if(s.level()!=null) throw new AssertionError("initial menu, no level");
            s.keyEvent(13,true);
            s.keyEvent(13,true);
            s.frame(33,rgb);
            if(!"start".equals(s.level())) throw new AssertionError("menu failed original start command");
            s.command("map e1m1\n");
            for(int i=0;i<12;i++)s.frame(33,rgb);
            if(!"e1m1".equals(s.level()))throw new AssertionError("map failed e1m1");
            int distinct=0;
            for(int i=1;i<192*320;i++)if(rgb[i]!=rgb[i-1])distinct++;
            if(distinct<1000)throw new AssertionError("no rendered 3D geometry");
            s.command("save s0\n");
            s.frame(33,rgb);
            s.command("map e1m2\n");
            s.frame(33,rgb);
            s.command("load s0\n");
            s.frame(33,rgb);
            if(!"e1m1".equals(s.level()))throw new AssertionError("save/load did not restore map");
            s.close();
            System.out.println("Integrated JVM smoke: original menu -> start -> E1M1 rendered -> E1M2 -> E1M1 save restore.");
        } finally {pak.close();}
    }
}
