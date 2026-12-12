// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

/** Optional lifecycle feedback. Both methods are invoked on the engine thread. */
public interface QPlatformState {
    boolean textInput();
    void suspended(boolean paused);
}
