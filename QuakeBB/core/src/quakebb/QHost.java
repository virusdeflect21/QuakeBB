/*
 * QuakeBB - Java ME port of WinQuake.
 * Copyright (C) 1996-1997 Id Software, Inc.
 * Based on id-Software/Quake bf4ac42. GPL-2.0-or-later; see gnu.txt.
 * This program is free software and comes without any warranty.
 */
package quakebb;

/**
 * WinQuake/host.c: Host_InitLocal, Host_FilterTime and the host frame clock.
 * Use the device's millisecond clock; reset() discards suspended time without
 * moving simulation time.  nextDelay() is for pacing, not the simulation dt.
 */
public final class QHost {
    private int rate;                  // optional device cap, at most 72 Hz
    private long last, due;
    private int carry;
    private boolean primed;
    public float frameTime;
    public double time = 1.0;         // do not fire thinks scheduled at 0
    public double realTime;
    public int frameCount;
    public float fixedFrameTime;      // host_framerate (seconds); 0 = real time
    public boolean timedemo;

    public QHost() { this(30); }
    public QHost(int fps) {
        if (fps < 1 || fps > 72) throw new IllegalArgumentException("fps");
        rate = fps;
    }

    public void reset(long nowMs) {
        last = due = nowMs;
        carry = 0;
        primed = true;
        frameTime = 0;
        nextSlot();
    }

    private void nextSlot() {
        // Rational period, e.g. 33, 33, 34 ms rather than rounding every frame.
        carry += 1000;
        due += carry / rate;
        carry %= rate;
    }

    public int nextDelay(long nowMs) {
        if (!primed || nowMs < last || timedemo) return 0;
        long d = due - nowMs;
        long min = last + 14 - nowMs; // first integer ms >= 1/72 s
        if (d < min) d = min;
        return d > 0 ? (int)d : 0;
    }

    public boolean poll(long nowMs) {
        if (!primed || nowMs < last) { reset(nowMs); return false; }
        if (nextDelay(nowMs) > 0) return false;
        long ms = nowMs - last;
        last = nowMs;
        realTime += ms * 0.001;
        frameTime = fixedFrameTime > 0 ? fixedFrameTime
                    : ms > 100 ? 0.1f : ms < 1 ? 0.001f : ms / 1000.0f;
        time += frameTime;
        frameCount++;
        nextSlot();
        // A slow frame does not create a burst of catch-up frames. If already
        // late the next slot is immediately eligible subject to the 72 Hz cap.
        if (due < nowMs || timedemo) due = nowMs;
        return true;
    }
}
