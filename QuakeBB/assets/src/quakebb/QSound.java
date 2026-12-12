/*
 * QuakeBB software sound, ported from WinQuake/snd_dma.c and snd_mix.c.
 * Copyright (C) 1996-1997 Id Software, Inc. GPL-2.0-or-later.
 */
package quakebb;

import java.io.IOException;

/**
 * One producer (game) and one pull consumer (MMAPI). Dummy-free offline
 * mode: pass null Output and call mix() manually for desktop tests.
 * Volume is normalized 0..1, attenuation is the unquantized QuakeC value.
 */
public final class QSound {
    public interface Output {
        void start(QSound mixer);
        void close();
    }

    private static final int DYNAMIC = 8, STATIC = DYNAMIC + 4, BLOCK = 256;
    private static final String WATER = "ambience/water1.wav", SKY = "ambience/wind2.wav";
    private static final int CACHE_BYTES = 384 * 1024;

    private static final class Voice {
        QWave wave;
        int actor, channel, left, right, pos, volume;
        float x, y, z, falloff;
        void reset() {
            wave = null; pos = 0; left = right = volume = 0;
        }
        void set(int actor, int channel, QWave wave, float x, float y, float z,
                 float volume, float attenuation) {
            this.actor = actor; this.channel = channel; this.wave = wave;
            this.x = x; this.y = y; this.z = z;
            this.volume = Math.max(0, Math.min(255, (int)(volume * 255)));
            this.falloff = Math.max(0.0f, attenuation) / 1000.0f;
            pos = 0;
        }
    }

    private final Pak pak;
    private final Output output;
    private final Voice[] voices = new Voice[128];
    private final int[] paint = new int[2 * BLOCK];
    private int active = STATIC, view = 1, gain = 179, random = 23;
    private float lx, ly, lz, rx = 0, ry = -1, rz = 0;
    private volatile boolean closed;
    private boolean started;
    private volatile String error;
    private final float[] level = new float[2];

    // Fixed count plus byte limit; hot entries at the front. Live voices
    // retain their clips even when the reusable cache evicts them.
    private final QWave[] cache = new QWave[64];
    private final String[] keys = new String[cache.length];
    private int used, ncache;

    public QSound(Pak pak, Output output) {
        this.pak = pak;
        this.output = output;
        for (int i = 0; i < voices.length; i++) voices[i] = new Voice();
    }

    public String lastError() { return error; }
    public int cachedBytes() { return used; }
    public synchronized void volume(float fraction) {
        gain = Math.max(0, Math.min(256, (int)(fraction * 256)));
    }

    /** On the game thread, outside the MMAPI lock. */
    private QWave clip(String key) {
        if (closed || key == null || key.length() == 0) return null;
        for (int i = 0; i < ncache; i++) if (key.equals(keys[i])) {
            QWave hit = cache[i];
            if (i > 0) {
                System.arraycopy(cache, 0, cache, 1, i);
                System.arraycopy(keys, 0, keys, 1, i);
                cache[0] = hit; keys[0] = key;
            }
            return hit;
        }
        try {
            QWave w = QWave.load(pak, key);
            if (w.pcm.length <= CACHE_BYTES) {
                while (ncache >= cache.length || used + w.pcm.length > CACHE_BYTES) {
                    used -= cache[--ncache].pcm.length;
                    cache[ncache] = null; keys[ncache] = null;
                }
                System.arraycopy(cache, 0, cache, 1, ncache);
                System.arraycopy(keys, 0, keys, 1, ncache);
                cache[0] = w; keys[0] = key;
                ncache++; used += w.pcm.length;
            }
            return w;
        } catch (IOException e) {
            error = key + ": " + e.toString();
        } catch (SecurityException e) {
            error = e.toString();
        }
        return null;
    }

    public boolean precache(String sample) { return clip(sample) != null; }

    public synchronized void listener(int actor, float x, float y, float z,
                                      float rightX, float rightY, float rightZ) {
        view = actor; lx = x; ly = y; lz = z; rx = rightX; ry = rightY; rz = rightZ;
    }

    private void spatialize(Voice c) {
        if (c.actor == view && c.actor >= 0) { c.left = c.right = c.volume; return; }
        float x = c.x - lx, y = c.y - ly, z = c.z - lz;
        float dist = (float)Math.sqrt(x*x + y*y + z*z);
        float vol = c.volume * (1.0f - dist * c.falloff);
        if (vol <= 0) { c.left = c.right = 0; return; }
        float dot = dist == 0 ? 0 : (rx*x + ry*y + rz*z) / dist;
        c.left = Math.max(0, (int)(vol * (1 - dot)));
        c.right = Math.max(0, (int)(vol * (1 + dot)));
    }

    private Voice choose(int actor, int channel) {
        Voice best = null;
        int min = 2147483647;
        for (int i = 0; i < DYNAMIC; i++) {
            Voice c = voices[i];
            if (channel != 0 && c.actor == actor && (channel == -1 || c.channel == channel))
                return c;
            if (c.wave != null && c.actor == view && actor != view) continue;
            int left = c.wave == null ? 0 : c.wave.samples - c.pos;
            if (left < min) { min = left; best = c; }
        }
        return best;
    }

    public void play(String sample, int entity, int channel, float x, float y, float z,
                     float volume, float attenuation) {
        QWave wave = clip(sample);
        if (wave == null) return;
        synchronized (this) {
            Voice c = choose(entity, channel);
            if (closed || c == null) return;
            c.set(entity, channel, wave, x, y, z, volume, attenuation);
            spatialize(c);
            if (c.left == 0 && c.right == 0) { c.reset(); return; }
            for (int i = 0; i < DYNAMIC; i++) {
                Voice other = voices[i];
                if (c != other && wave == other.wave && other.pos == 0) {
                    random = random * 1103515245 + 12345;
                    c.pos = Math.min(wave.samples - 1, (random >>> 1) % (QWave.RATE / 10));
                    break;
                }
            }
        }
        start();
    }

    public void local(String sample) { play(sample, view, -1, lx, ly, lz, 1, 1); }

    public synchronized void stop(int entity, int channel) {
        for (int i = 0; i < DYNAMIC; i++) {
            Voice c = voices[i];
            if (c.actor == entity && (c.channel == channel || channel == -1)) c.reset();
        }
    }

    /** One call per static ambient entity, not once per video frame. */
    public void ambient(String sample, float x, float y, float z, float volume, float attenuation) {
        QWave wave = clip(sample);
        if (wave == null || wave.loop < 0) return;
        synchronized (this) {
            if (closed || active >= voices.length) return;
            Voice c = voices[active++];
            c.set(-1, 0, wave, x, y, z, volume, attenuation);
            spatialize(c);
        }
        start();
    }

    /** First two dleaf_t ambient bytes, 0..255. The other two slots in
     * WinQuake are unused. Call with current BSP leaf once per frame. */
    public void leafAmbient(int water, int sky, float seconds) {
        if (closed) return;
        for (int i = 0; i < 2; i++) {
            float target = 0.3f * Math.min(255, i == 0 ? water : sky);
            if (target < 8) target = 0;
            float speed = Math.max(0, seconds) * 100;
            if (level[i] < target) level[i] = Math.min(target, level[i] + speed);
            else level[i] = Math.max(target, level[i] - speed);
            Voice c = voices[DYNAMIC + i];
            if (c.wave == null && level[i] > 0) {
                QWave w = clip(i == 0 ? WATER : SKY);
                synchronized (this) { c.wave = w; c.pos = 0; }
                if (w != null) start();
            }
            synchronized (this) { c.left = c.right = (int)level[i]; }
        }
    }

    public synchronized void update() {
        for (int i = 0; i < DYNAMIC; i++)
            if (voices[i].wave != null) spatialize(voices[i]);
        for (int i = STATIC; i < active; i++) {
            Voice s = voices[i];
            if (s.wave == null) continue;
            spatialize(s);
            // Merge co-located or distant copies of the same looping sound,
            // as S_Update does (all static voices start on map load).
            if (s.left == 0 && s.right == 0) continue;
            for (int j = STATIC; j < i; j++) {
                Voice a = voices[j];
                if (s.wave == a.wave) {
                    a.left += s.left; a.right += s.right;
                    s.left = s.right = 0;
                    break;
                }
            }
        }
    }

    private void start() {
        if (!closed && !started && output != null) {
            started = true;
            output.start(this);
        }
    }

    public synchronized void stopAll() {
        for (int i = 0; i < active; i++) voices[i].reset();
        level[0] = level[1] = 0;
        active = STATIC;
    }

    public void close() {
        if (closed) return;
        closed = true;
        if (output != null) output.close();
        stopAll();
        for (int i = 0; i < ncache; i++) { cache[i] = null; keys[i] = null; }
        ncache = used = 0;
    }

    /** Paint stereo S16LE frames at 11025 Hz. No steady-state allocations. */
    public void mix(byte[] dst, int pos, int frames) {
        if (pos < 0 || pos > dst.length || frames < 0 || frames > (dst.length - pos) / 4)
            throw new IndexOutOfBoundsException();
        while (frames > 0) {
            int n = Math.min(BLOCK, frames);
            paint(dst, pos, n);
            pos += n * 4;
            frames -= n;
        }
    }

    private synchronized void paint(byte[] dst, int p, int frames) {
        int end = frames * 2;
        for (int k = 0; k < end; k++) paint[k] = 0;
        for (int i = 0; i < active; i++) {
            Voice c = voices[i];
            QWave w = c.wave;
            if (w == null) continue;
            int l = c.left, r = c.right;
            if (w.width == 1) { l = Math.min(255, l) & ~7; r = Math.min(255, r) & ~7; }
            int out = 0;
            while (out < end) {
                int n = Math.min((end - out) >> 1, w.samples - c.pos);
                int stop = out + 2 * n;
                if ((l | r) == 0) out = stop;
                else if (w.width == 1) {
                    int src = c.pos;
                    while (out < stop) {
                        int v = w.pcm[src++];
                        paint[out++] += v * l;
                        paint[out++] += v * r;
                    }
                } else {
                    int src = c.pos << 1;
                    while (out < stop) {
                        int v = (w.pcm[src++] & 255) | (w.pcm[src++] << 8);
                        paint[out++] += (v * l) >> 8;
                        paint[out++] += (v * r) >> 8;
                    }
                }
                c.pos += n;
                if (c.pos == w.samples) {
                    if (w.loop < 0) { c.reset(); break; }
                    c.pos = w.loop;
                }
            }
        }
        for (int k = 0; k < end; k++) {
            int v = (paint[k] * gain) >> 8;
            if (v > 32767) v = 32767;
            else if (v < -32768) v = -32768;
            dst[p++] = (byte)v;
            dst[p++] = (byte)(v >> 8);
        }
    }
}
