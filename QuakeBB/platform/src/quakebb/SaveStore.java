// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

import java.io.IOException;

/** Quake menu.c has 12 slots. Engine owns the actual savegame format. */
public interface SaveStore {
    void write(int slot, byte[] data) throws IOException;

    /** Null means unused. Damaged slots must not masquerade as unused. */
    byte[] read(int slot) throws IOException;
}
