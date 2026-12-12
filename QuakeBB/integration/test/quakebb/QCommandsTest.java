package quakebb;

public final class QCommandsTest {
    private static void eq(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("expected=[" + expected + "] actual=[" + actual + "]");
    }
    public static void main(String[] argv) {
        final StringBuffer out = new StringBuffer();
        QCommands commands = new QCommands(new QCommands.Log() {
            public void print(String s) { out.append(s); }
        }, new QCommands.Scripts() {
            public String read(String path) { return "cfg" .equals(path) ? "echo config\n" : null; }
        });
        commands.define("skill", "1");
        commands.append("alias combo \"echo left;wait;echo right\";COMBO;exec cfg;skill 3;skill\n");
        eq(Integer.valueOf(4), Integer.valueOf(commands.executeFrame()));
        eq("left \n", out.toString());
        commands.executeFrame();
        eq("left \nright \nexecing cfg\nconfig \n\"skill\" is \"3\"\n", out.toString());
        eq("x;y", QCommands.parse("echo \"x;y\" // ignored").get(1));
        eq(":", QCommands.parse("a:b").get(1));
        eq(Integer.valueOf(1), Integer.valueOf(QCommands.parse("echo // comment").count()));
        commands.append("alias loop loop;loop");
        if (commands.executeFrame() != 1024 || commands.pending() == 0)
            throw new AssertionError("self alias must be bounded to a single frame");
        System.out.println("QCommands: quoted semicolons, wait, alias, exec, cvar, tokenization and frame guard passed");
    }
}
