# QuakeBB: BlackBerry OS 6 platform

The production MIDlet is **quakebb.QuakeBB**, supplied by the integration module.
The separate **QuakeBBProbe** diagnostic never starts the engine. Its text
screen is not the game menu, and its timing is not gameplay performance.

## Build on Windows

Use a JDK 8 (not only a JRE), the BlackBerry JDE 6.0 distribution with
net_rim_api.jar, preverify.exe and rapc.jar, and Windows PowerShell 5.1 or
PowerShell 7. From the repository root run:

    .\QuakeBB\platform\Test.ps1
    .\QuakeBB\platform\Build.ps1
    .\QuakeBB\platform\Build.ps1 -Probe

The final command is optional. Defaults use JAVA_HOME, then javac on PATH,
and the installed SDK at D:\Blackberry testing\Curve9300-Tools. Override with
-Jdk 'C:\path\to\jdk8' and -Sdk 'D:\path\to\JDE6' if needed.

Build.ps1 takes Java sources from the production module directories, excluding
host tests. It compiles Java 1.3 against the OS 6 boot classpath, runs CLDC
preverification, jars only the quakebb package, and then invokes rapc. Build
scratch files including rapc.log remain in build/<module>-<UTC timestamp>/.
No original assets are copied into the JAR or COD. SHA-1 here is only the
legacy BlackBerry OTA size/hash format; this build does not sign packages.
If the device requires a signature or denies access, record the specific
error. Desktop tests and an unsigned build cannot establish device acceptance.

### Installation files

* dist/QuakeBB/QuakeBB.cod is the desktop-loader or simulator bundle. It can
  be a ZIP-wrapped compound COD. Keep it intact for a compatible desktop loader.
* dist/QuakeBB/ota/ contains QuakeBB.jad and its individually named COD
  siblings, plus the linked preverified JAR. For local JAD installation copy
  the JAD and its listed files to one directory and open the JAD in the
  BlackBerry file browser. Do not overwrite the smaller sibling QuakeBB.cod
  in this directory with the larger compound COD. Do not install both formats.
* The equivalent files under dist/QuakeBBProbe/ are optional diagnostics only.
* Only package artifacts from a successful build. Older build output can
  survive a failed rebuild. A fresh build always uses a new classes directory.
  If the sibling count shrinks, only files listed in the latest JAD belong to it.

## Local original data: no SD card required

Use a separate, lawful original Quake 1.06 shareware id1/pak0.pak.
Copy it unchanged to **Device Memory / QuakeBB / id1 / pak0.pak** (under
the user home on the internal store). The platform opens this file read-only.
It tries these paths in order:

1. file:///store/home/user/QuakeBB/id1/pak0.pak
2. file:///SDCard/QuakeBB/id1/pak0.pak (optional fallback only)

The JDE 6 VideoRecordingSetupScreen sample uses store/ + home/user/ as the
internal user base. The actual available storage, permissions and transfer
limits must still be checked on the target phone. If copying over a cable,
close any desktop application that has locked the file before launching.
Grant read permission through the normal device prompt. An inaccessible PAK
will surface an error; an invalid PAK found internally does not silently
switch to the card. Set an explicit path at build time if needed:

    .\QuakeBB\platform\Build.ps1 -PakUrl 'file:///store/home/user/QuakeBB/id1/pak0.pak'

The supplied 18,689,235-byte PAK is the largest storage requirement.
The installed app, temporary installer copies, runtime memory, any separate
music and saved games need their own space. The original CD music is not in
pak0.pak. The engine receives an id1 URL for separately supplied music files,
e.g. id1/music/track02.mp3 or track02.wav, where supported. No PAK, music,
screenshots or other proprietary data are included in these packages.

## Controls

The left side moves and the right side aims. Original Quake key codes are
queued on press and release; no desktop keyboard emulation is involved.

| Physical control | Action |
|---|---|
| W / S | Forward / back; up / down through menus |
| A / D | Strafe left / right |
| J / L | Turn left / right; left / right in menus |
| I / K / M | Look up / down / recenter |
| H or F | Fire; alternate sides for thumb reach |
| Space | Jump |
| B held | Run |
| U / N | Swim up / down |
| E | Send the use button; original game logic decides its effect |
| Q, digits 1-8 | Next weapon, or select by number |
| O / P | Escape or open menu / confirm |
| Trackpad directions / click | Arrow keys / confirm where reported by MIDP |
| C or native Toggle console command | Open console |
| #, backtick, or native Toggle console command | Close console |
| V or native Frame timing command | Toggle timing overlay |
| Native Exit QuakeBB command | End application |

In console mode letters type instead of moving. Use the physical Return
key to submit (P types a letter there). Number and symbol access can require
the hardware modifier. Each physical key has its own held state, even if two
keys map to the same action. A short tap between two frames is retained. On
focus loss held inputs are released; a flooded event queue reconciles to the
actual held set rather than leaving movement stuck. No software queue can
guarantee the physical keyboard's rollover or exact MIDP codes.

Build-time remapping: -KeyMap takes semicolon-separated decimal source=target
pairs. Sources are ASCII key codes (letters fold to lowercase), targets use
WinQuake/keys.h numbers, 0 disables a key and 256 toggles the HUD. For example,
swap H (104) and Space (32) while preserving F as an alternate fire key:

    .\QuakeBB\platform\Build.ps1 -KeyMap '104=32;32=133'

### Runtime and storage boundaries

- GameCanvas uses one 320x240 integer RGB framebuffer and one graphics handle,
  centered without scaling on larger displays. The loop aims at 30 Hz using a
  33/33/34 ms schedule. Elapsed input is capped at 100 ms, as in host timing.
  Pausing or hiding the canvas stops frames and excludes the pause from the next
  delta. The engine can receive text-mode and suspension lifecycle callbacks.
- V shows recent completed flushes per second, mean/worst interval in ms, free
  Java heap in KiB and the latest raw key code. Two-second wall-clock windows
  include rendering, waiting and flush costs; they are not LCD scanout readings.
  Probe and menu frames are not gameplay benchmarks.
- The engine serializes actual save bytes. SlotStore persists 12 slots via
  private MIDP RecordStore, 8 KiB chunks, two alternating generations per slot,
  and separate CRC32 checks on header and data. Commit is last; writes are
  re-read and verified. The latest damaged generation falls back to the last
  valid one. A slot is capped at 4 MiB per generation before device limits;
  actual RMS limits may be lower. Uninstallation can remove private saves.
- The optional probe checks the original directory count/CRC, reads the E1M1
  BSP version and progs.dat length, and round-trips 9,001 bytes in its own RMS
  namespace. It also shows physical key transitions. It never touches real saves.
- Test.ps1 runs desktop-only tests of key decoding and queue handling, the
  save envelope, corruption fallback, and interrupted writes with an in-memory
  record adapter. It does not simulate the OS, graphics, actual RMS quotas or
  hardware controls. See ../PORT_STATUS.md for observed target results.
