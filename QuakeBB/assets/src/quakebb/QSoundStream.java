// QuakeBB. GPL-2.0-or-later.
package quakebb;

import java.io.IOException;
import java.io.InputStream;

/**
 * A pull stream for MMAPI. A single ongoing WAV lets the game mix looping
 * clips without opening a Player for every effect. It is not seekable.
 */
public final class QSoundStream extends InputStream {
    // Valid, finite RIFF size within a positive signed int (~13.5 h).
    private static final int PAYLOAD = 0x7fffff00;
    private static final int RATE = QWave.RATE * 4;
    private final QSound mixer;
    private final byte[] header = new byte[44];
    private final byte[] frame = new byte[4], one = new byte[1];
    private int position, extra;
    private volatile boolean closed;
    private long base;
    private final boolean realtime;

    public QSoundStream(QSound mixer, boolean realtime) {
        this.mixer = mixer;
        this.realtime = realtime;
        put(0, 0x46464952); put(4, PAYLOAD + 36); put(8, 0x45564157); // RIFF WAVE
        put(12, 0x20746d66); put(16, 16); // fmt chunk
        put(20, 0x00020001); // signed PCM, two channels
        put(24, QWave.RATE); put(28, RATE);
        put(32, 0x00100004); // block align 4, 16 bits
        put(36, 0x61746164); put(40, PAYLOAD);
    }

    private void put(int p, int n) {
        for (int i = 0; i < 4; i++) { header[p+i] = (byte)n; n >>>= 8; }
    }

    public int read() throws IOException {
        return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
    }

    public int read(byte[] dst, int pos, int n) throws IOException {
        if (pos < 0 || n < 0 || n > dst.length - pos) throw new IndexOutOfBoundsException();
        if (n == 0) return 0;
        if (closed || position == PAYLOAD + 44) return -1;
        // Do not let a buffering decoder run arbitrary seconds ahead.
        int count = Math.min(Math.min(n, 1024), PAYLOAD + 44 - position);
        int left = count;
        if (position < 44) {
            int k = Math.min(44 - position, left);
            System.arraycopy(header, position, dst, pos, k);
            left -= k; pos += k;
        }
        if (left > 0 && realtime) {
            long now = System.currentTimeMillis();
            long clock = Math.max(0, position - 44) * 1000L / RATE;
            if (base == 0 || now - (base + clock) > 250 || base + clock - now > 1000)
                base = now - clock;
            long wait = base + clock - now - 75;
            while (!closed && wait > 0) {
                try { Thread.sleep(Math.min(wait, 25L)); }
                catch (InterruptedException e) { throw new IOException("Audio interrupted"); }
                wait = base + clock - System.currentTimeMillis() - 75;
                if (wait > 1000) { base = System.currentTimeMillis() - clock; break; }
            }
            if (closed) return -1;
        }
        while (extra > 0 && left > 0) {
            dst[pos++] = frame[4 - extra--]; left--;
        }
        if (left >= 4) {
            int k = left >> 2;
            mixer.mix(dst, pos, k);
            pos += k << 2; left -= k << 2;
        }
        if (left > 0) {
            mixer.mix(frame, 0, 1);
            System.arraycopy(frame, 0, dst, pos, left);
            extra = 4 - left;
        }
        position += count;
        return count;
    }

    public void close() { closed = true; }
}
