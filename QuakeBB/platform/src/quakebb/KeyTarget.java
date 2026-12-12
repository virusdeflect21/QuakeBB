// SPDX-License-Identifier: GPL-2.0-or-later
package quakebb;

/** WinQuake/keys.h: lowercase ASCII for ordinary keys, 128+ for navigation. */
public interface KeyTarget {
    void keyEvent(int quakeKey, boolean down);
}
