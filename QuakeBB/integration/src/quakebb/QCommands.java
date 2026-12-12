/*
 * QuakeBB: command buffer and console command dispatch.
 * Based on WinQuake/cmd.c and WinQuake/common.c in id-Software/Quake.
 * Original copyright (C) 1996-1997 Id Software, Inc.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package quakebb;

import java.io.IOException;
import java.util.Hashtable;

public final class QCommands {
    public interface Log { void print(String message); }
    public interface Scripts { String read(String quakePath) throws IOException; }
    public interface Command { void run(QCommands console, Args args); }

    public static final class Args {
        private final String[] tokens = new String[80];
        private int count;
        private String tail;
        public int count() { return count; }
        public String get(int i) { return i >= 0 && i < count ? tokens[i] : ""; }
        public String tail() { return tail; }
    }

    private static final class Alias {
        String name, text;
        Alias next;
    }
    private static final int BUFFER_MAX = 8192;
    private static final int COMMANDS_PER_FRAME = 1024;
    private final char[] buffer = new char[BUFFER_MAX];
    private final Hashtable commands = new Hashtable();
    private final Hashtable vars = new Hashtable();
    private final Log log;
    private final Scripts scripts;
    private Alias aliases;
    private int len;
    private boolean wait;

    public QCommands(Log log, Scripts scripts) {
        if (log == null) throw new IllegalArgumentException("log");
        this.log = log;
        this.scripts = scripts;
        add("wait", new Command() {
            public void run(QCommands c, Args a) { c.wait = true; }
        });
        add("echo", new Command() {
            public void run(QCommands c, Args a) {
                StringBuffer b = new StringBuffer();
                for (int i = 1; i < a.count(); i++) b.append(a.get(i)).append(' ');
                c.log.print(b.append('\n').toString());
            }
        });
        add("exec", new Command() {
            public void run(QCommands c, Args a) {
                if (a.count() != 2) { c.log.print("exec <filename> : execute a script file\n"); return; }
                String file = a.get(1), data = null;
                try { if (c.scripts != null) data = c.scripts.read(file); }
                catch (IOException e) { /* match the original console error below */ }
                if (data == null) c.log.print("couldn't exec " + file + "\n");
                else { c.log.print("execing " + file + "\n"); c.insert(data); }
            }
        });
        add("alias", new Command() {
            public void run(QCommands c, Args a) { c.alias(a); }
        });
    }
    public void add(String name, Command fn) {
        String key = lowerAscii(name);
        if (key.length() == 0 || fn == null || commands.containsKey(key) || vars.containsKey(name))
            throw new IllegalArgumentException("duplicate or invalid command: " + name);
        commands.put(key, fn);
    }
    public void define(String name, String value) {
        if (vars.containsKey(name) || commands.containsKey(lowerAscii(name)))
            throw new IllegalArgumentException("duplicate variable: " + name);
        vars.put(name, value);
    }
    public String value(String name) {
        String value = (String)vars.get(name);
        return value == null ? "" : value;
    }
    public boolean set(String name, String value) {
        if (!vars.containsKey(name)) return false;
        vars.put(name, value);
        return true;
    }
    public int pending() { return len; }
    public boolean append(String text) { return queue(text, false); }
    public boolean insert(String text) { return queue(text, true); }
    private boolean queue(String text, boolean front) {
        int n = text.indexOf('\u0000');
        if (n < 0) n = text.length();
        if (n == 0) return true;
        if (n >= BUFFER_MAX - len) { log.print("Cbuf_AddText: overflow\n"); return false; }
        if (front) System.arraycopy(buffer, 0, buffer, n, len);
        text.getChars(0, n, buffer, front ? 0 : len);
        len += n;
        return true;
    }
    public int executeFrame() {
        int consumed = 0;
        while (len > 0 && consumed < COMMANDS_PER_FRAME) {
            int i = 0;
            boolean quoted = false;
            for (; i < len; i++) {
                char ch = buffer[i];
                if (ch == '"') quoted = !quoted;
                if (ch == '\n' || (!quoted && ch == ';')) break;
            }
            String line = new String(buffer, 0, i);
            int skip = i < len ? i + 1 : i;
            len -= skip;
            System.arraycopy(buffer, skip, buffer, 0, len);
            execute(line);
            consumed++;
            if (wait) { wait = false; break; }
        }
        return consumed;
    }
    public void execute(String line) {
        Args a = parse(line);
        if (a.count() == 0) return;
        String name = a.get(0);
        String key = lowerAscii(name);
        Command command = (Command)commands.get(key);
        if (command != null) { command.run(this, a); return; }
        for (Alias p = aliases; p != null; p = p.next) {
            if (lowerAscii(p.name).equals(key)) { insert(p.text); return; }
        }
        if (vars.containsKey(name)) {
            if (a.count() == 1) log.print("\"" + name + "\" is \"" + value(name) + "\"\n");
            else set(name, a.get(1));
        } else log.print("Unknown command \"" + name + "\"\n");
    }
    private void alias(Args a) {
        if (a.count() == 1) {
            log.print("Current alias commands:\n");
            for (Alias p = aliases; p != null; p = p.next) log.print(p.name + " : " + p.text + "\n");
            return;
        }
        String name = a.get(1);
        if (name.length() >= 32) { log.print("Alias name is too long\n"); return; }
        Alias p = aliases;
        for (; p != null && !p.name.equals(name); p = p.next) {}
        if (p == null) { p = new Alias(); p.name = name; p.next = aliases; aliases = p; }
        StringBuffer b = new StringBuffer();
        for (int i = 2; i < a.count(); i++) b.append(a.get(i)).append(' ');
        p.text = b.append('\n').toString();
    }
    public static Args parse(String text) {
        Args a = new Args();
        int n = text.length(), i = 0;
        while (i < n) {
            char ch = text.charAt(i);
            if (ch == 0 || ch == '\n') break;
            if (ch <= ' ') { i++; continue; }
            if (a.count == 1) a.tail = text.substring(i);
            if (ch == '/' && i + 1 < n && text.charAt(i + 1) == '/') break;
            int start = i, end;
            if (ch == '"') {
                start = ++i;
                while (i < n && text.charAt(i) != '"' && text.charAt(i) != 0) i++;
                end = i;
                if (i < n && text.charAt(i) == '"') i++;
            } else if (punct(ch)) {
                end = ++i;
            } else {
                i++;
                while (i < n && text.charAt(i) > ' ' && !punct(text.charAt(i))) i++;
                end = i;
            }
            if (a.count < a.tokens.length) a.tokens[a.count++] = text.substring(start, end);
        }
        return a;
    }
    private static boolean punct(char c) {
        return c == '{' || c == '}' || c == '(' || c == ')' || c == '\'' || c == ':';
    }
    private static String lowerAscii(String s) {
        StringBuffer b = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                if (b == null) b = new StringBuffer(s);
                b.setCharAt(i, (char)(c + ('a' - 'A')));
            }
        }
        return b == null ? s : b.toString();
    }
}
