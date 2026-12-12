# QuakeBB

Experimental single-player source port of id Software's Quake for BlackBerry Curve 9300 / BlackBerry OS 6.0, targeting 320x240. This is not a hardware-verified gameplay release. See ../README.md for the verified startup status and PERFORMANCE.md for desktop measurements.

## Build
- Windows, JDK 8, BlackBerry Java Development Environment 6.0 with rapc, preverify and net_rim_api.jar.
- From the checkout, run `powershell -ExecutionPolicy Bypass -File QuakeBB/platform/Build.ps1`. Pass `-Sdk` if the JDE is at a different path. Expected outputs in `QuakeBB/platform/dist/QuakeBB/`: combined COD and OTA JAD/sibling CODs in `ota/`. A successful build does not verify a device launch.
- To check the desktop port without launching a simulator, run `powershell -ExecutionPolicy Bypass -File QuakeBB/Verify-Host.ps1`. For comparisons and a full level sweep, see `QuakeBB/tests/`.
- `-Probe` produces a diagnostic app, not QuakeBB.

## Local game data, no SD card
1. Obtain the original Quake 1.06 shareware distribution. Locally extract `id1/pak0.pak` (18,689,235 bytes; SHA-256 35a9c55e5e5a284a159ad2a62e0e8def23d829561fe2f54eb402dbc0a9a946af).
2. Copy the PAK to `QuakeBB/id1/pak0.pak` under the phone's internal user storage. The default app URL is `file:///store/home/user/QuakeBB/id1/pak0.pak`. Optional SD location: `file:///SDCard/QuakeBB/id1/pak0.pak`.
3. Install the matching COD using your usual OS 6 application loader, or use the JAD and sibling CODs together. Grant local file read permission if prompted. The PAK isn't included in any app packaging.
4. From the original-style menu choose Single Player > New Game. Select difficulty physically in Quake's start map.

The v0.1.3 combined COD is approximately 130 KB. The PAK is about 18.7 MB in decimal units and remains separate. No unnecessary deletion or changes to your other phone files are required.

## Keyboard
W/S forward/back, A/D strafe, J/L turn, I/K look, H or F fire, Space jump, Q cycle weapon, B run, M center view, U/N swim, O menu, P confirm, C console and # closes it, V timing overlay. JAD supports custom decimal key mapping. Host key press/release tests are not a guarantee of physical keyboard rollover.

RMS stores 12 save slots in app storage. Optional music may be supplied under the same `id1/music` folder: see `assets/README.md`; original shareware PAK supplies sound effects, not audio CD tracks.

## Architecture and licensing
- Original WinQuake C is the behavior reference; new port code lives under `QuakeBB/`. Engine code and the port translations use GPL-2.0-or-later. Preserve upstream notices.
- Original game art, models, levels and audio remain under their original terms. Do not commit or redistribute the extracted PAK or assets with this port.
- Java 1.3 source and CLDC-compatible core. OS APIs are in device adapters. Uses a software scene renderer, QuakeC bytecode, BSP collision and original PAK content. Original engine parity is documented in the test files, scoped by subsystem.
- Network multiplayer, original attract demos, complete desktop options parity, all-map campaign completion, and Curve performance are not verified here.

