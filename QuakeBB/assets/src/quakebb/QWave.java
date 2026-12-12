/*
 * QuakeBB port of GetWavinfo / ResampleSfx (WinQuake/snd_mem.c).
 * Copyright (C) 1996-1997 Id Software, Inc. GPL-2.0-or-later.
 */
package quakebb;

import java.io.IOException;

/** Decoded mono sound effect. 8-bit PCM is converted to signed bytes;
 * 16-bit PCM is kept signed, little endian. Loop offsets count samples. */
public final class QWave {
    public static final int RATE = 11025;
    public final int samples, width, loop;
    final byte[] pcm;

    private QWave(byte[] bytes, int stride, int start) {
        pcm = bytes; width = stride; samples = pcm.length / stride; loop = start;
    }

    public static QWave load(Pak pak, String sample) throws IOException {
        String path = sample.startsWith("sound/") ? sample : "sound/" + sample;
        if (pak.size(path) > 1024 * 1024) throw new IOException("Oversized sound: " + path);
        return decode(pak.load(path));
    }

    /** Bounds checked version of the engine's Cool Edit cue/LIST marker path. */
    public static QWave decode(byte[] a) throws IOException {
        if (a.length < 12 || Pak.le32(a, 0) != 0x46464952 || Pak.le32(a, 8) != 0x45564157)
            throw new IOException("Not RIFF WAVE");
        int total = Pak.le32(a, 4);
        Pak.bounds(a.length, 8, total);
        int end = total + 8;
        int data = -1, bytes = 0, rate = 0, stride = 0, start = -1, length = 0;
        for (int p = 12; end - p >= 8; ) {
            int type = Pak.le32(a, p), n = Pak.le32(a, p + 4);
            p += 8;
            if (n < 0 || n > end - p) {
                // Several official shareware files have an invalid trailing
                // LIST INFO length. Never consume these bytes as PCM.
                if (type == 0x5453494c && data >= 0 && rate != 0
                        && end - p >= 4 && Pak.le32(a, p) == 0x4f464e49) break;
                throw new IOException("Truncated WAV chunk");
            }
            if (type == 0x20746d66 && rate == 0) { // fmt
                if (n < 16 || Pak.le16(a, p) != 1 || Pak.le16(a, p + 2) != 1)
                    throw new IOException("Expected mono PCM");
                int bits = Pak.le16(a, p + 14);
                rate = Pak.le32(a, p + 4);
                stride = bits / 8;
                if ((bits != 8 && bits != 16) || rate < 4000 || rate > 96000
                        || Pak.le16(a, p + 12) != stride)
                    throw new IOException("Unsupported WAV format");
            } else if (type == 0x20657563 && n >= 28 && start < 0 && Pak.le32(a, p) > 0) {
                start = Pak.le32(a, p + 24); // cue: first sample offset
                if (start < 0) throw new IOException("Invalid WAV cue");
            } else if (type == 0x5453494c && n >= 24 && start >= 0
                    && Pak.le32(a, p + 20) == 0x6b72616d) { // LIST ... mark
                length = Pak.le32(a, p + 16);
                if (length < 0) throw new IOException("Invalid WAV marker");
            } else if (type == 0x61746164 && data < 0) { // data
                data = p; bytes = n;
            }
            p += n;
            if (p < end) p += n & 1;
        }
        if (rate == 0 || data < 0 || bytes <= 0 || bytes % stride != 0)
            throw new IOException("Missing or incomplete WAV PCM");
        int count = bytes / stride;
        if (start >= count || (start >= 0 && length > count - start))
            throw new IOException("Invalid WAV loop");
        if (length > 0) count = start + length;
        int out = (int)(((long)count * RATE) / rate);
        int loop = start < 0 ? -1 : (int)(((long)start * RATE) / rate);
        if (out <= 0 || loop >= out || out > 1048576 / stride)
            throw new IOException("Invalid resampled sound size");
        byte[] pcm = new byte[out * stride];
        int frac = 0, step = (rate << 8) / RATE;
        if (stride == 1) {
            for (int i = 0; i < out; i++, frac += step)
                pcm[i] = (byte)(a[data + (frac >> 8)] ^ 128);
        } else {
            for (int j = 0; j < pcm.length; j += 2, frac += step) {
                int p = data + ((frac >> 8) << 1);
                pcm[j] = a[p]; pcm[j+1] = a[p+1];
            }
        }
        return new QWave(pcm, stride, loop);
    }
}
