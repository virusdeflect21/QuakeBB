// QuakeBB. GPL-2.0-or-later. Host-only adapter: not part of the COD.
package quakebb;

import java.io.IOException;
import java.io.RandomAccessFile;

public final class DesktopPakSource implements Pak.Source {
    private final RandomAccessFile file;

    public DesktopPakSource(String path) throws IOException {
        file = new RandomAccessFile(path, "r");
    }

    public int length() throws IOException {
        long n = file.length();
        if (n > 2147483647L) throw new IOException("File too large");
        return (int)n;
    }

    public synchronized void readFully(int offset, byte[] dst, int pos, int count)
            throws IOException {
        if (file.getFilePointer() != offset) file.seek(offset);
        file.readFully(dst, pos, count);
    }

    public void close() throws IOException { file.close(); }
}
