// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

import java.io.IOException;

/** The engine runs only on the game thread. No device APIs in this interface. */
public interface QEngine extends KeyTarget {
    /** Pak and SaveStore are borrowed. Platform, not engine, closes Pak. */
    void init(Pak pak, SaveStore saves) throws IOException;

    /** Deliver a complete opaque 320x240 frame in row-major 0x00RRGGBB. */
    void frame(int dtMillis, int[] rgb) throws IOException;

    /** May be called on a partially initialized engine. */
    void close();
}
