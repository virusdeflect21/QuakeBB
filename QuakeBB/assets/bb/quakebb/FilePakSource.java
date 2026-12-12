// QuakeBB. GPL-2.0-or-later.
package quakebb;

import java.io.IOException;
import java.io.InputStream;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;
import net.rim.device.api.io.Seekable;

/** Read-only BlackBerry JSR-75 source. The file is never copied to the heap. */
public final class FilePakSource implements Pak.Source {
    private FileConnection file;
    private InputStream stream;
    private int length, cursor;

    public FilePakSource(String url) throws IOException {
        if (url == null || !url.startsWith("file:///"))
            throw new IOException("Expected file:/// URL for pak0.pak");
        boolean success = false;
        try {
            file = (FileConnection)Connector.open(url, Connector.READ);
            if (!file.exists() || file.isDirectory() || !file.canRead())
                throw new IOException("Cannot read " + url);
            long size = file.fileSize();
            if (size < 12 || size > 2147483647L) throw new IOException("Invalid PAK size");
            length = (int)size;
            stream = file.openInputStream();
            success = true;
        } finally {
            if (!success) try { close(); } catch (IOException ignored) {}
        }
    }

    public int length() { return length; }

    private void position(int offset) throws IOException {
        if (stream == null) throw new IOException("No PAK stream");
        if (cursor == offset) return;
        if (stream instanceof Seekable) {
            ((Seekable)stream).setPosition(offset);
            cursor = offset;
            return;
        }
        // A generic JSR-75 InputStream can skip forward only.
        if (offset < cursor) {
            stream.close();
            stream = file.openInputStream();
            cursor = 0;
        }
        while (cursor < offset) {
            long done = stream.skip(offset - cursor);
            if (done <= 0) {
                if (stream.read() == -1) throw new IOException("Truncated PAK during seek");
                done = 1;
            }
            cursor += (int)done;
        }
    }

    public synchronized void readFully(int offset, byte[] dst, int pos, int count) throws IOException {
        Pak.bounds(length, offset, count);
        Pak.bounds(dst.length, pos, count);
        position(offset);
        while (count > 0) {
            int got = stream.read(dst, pos, Math.min(count, 32768));
            if (got <= 0) throw new IOException("Truncated PAK during read");
            count -= got; pos += got; cursor += got;
        }
    }

    public synchronized void close() throws IOException {
        try {
            if (stream != null) stream.close();
        } finally {
            stream = null;
            FileConnection f = file;
            file = null;
            if (f != null) f.close();
        }
    }
}
