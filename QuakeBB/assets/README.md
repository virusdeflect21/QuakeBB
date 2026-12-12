# QuakeBB archive and sound

Local source port of id Software's WinQuake common.c, crc.c, snd_mem.c,
snd_dma.c and snd_mix.c. GPL-2.0-or-later for this port; see the engine's
gnu.txt. No PAK data, extracted content or soundtrack is distributed here.

## Install data

Copy your existing intact Quake v1.06 shareware id1/pak0.pak into the id1
directory selected by the BlackBerry shell. Supply the **file** URL (for
example file:///SDCard/Quake/id1/pak0.pak) to FilePakSource, not a directory.
The PAK is opened read-only through JSR-75. Never place it in a JAR or COD.
If the phone prompts for access, permit reading the selected SD card file.

The test archive is 18,689,235 bytes; SHA-256:
35a9c55e5e5a284a159ad2a62e0e8def23d829561fe2f54eb402dbc0a9a946af.
Directory CRC 32981 and 339 entries are Quake's original directory check,
not a cryptographic guarantee. The archive does **not** contain CD audio.
BBMusic can request separately supplied, lawful track02.mp3 through
track99.mp3 (or WAV) under id1/music. No track is required to mount a PAK.
worldspawn's sounds field selects the CD number; no level names are used.

## Interfaces and integration

* Pak owns its Pak.Source, including on mount failure. It keeps only the
  directory and a lookup table, not an archive-sized byte array. Case-sensitive
  load, size, has, bounds-checked slice read and independent open streams use
  original relative names (e.g. maps/start.bsp). load is limited to 8 MiB per
  member. Use read or open for larger members. FilePakSource uses RIM
  Seekable when available, otherwise forward skips or reopens on backward seeks.
* Menu and HUD decoding is in integration/QGfx, geometry and model decoding
  in render, and QuakeC in game. The PAK reader never creates files on disk.
* Create QSound(pak, new BBPlayer()) on the game thread. Forward play and
  ambient events unquantized from QuakeC. local(sample) plays a menu effect.
  Call stopAll **before** a new level is spawned. On each frame set listener
  entity, eye origin and unit right vector, then call leafAmbient(water,sky,dt)
  with unsigned BSP leaf levels and elapsed seconds and update(). Call close
  before closing pak. BBMusic(id1URL) takes the **directory** URL; call
  play(track,true) on level change and stop() at shutdown.
* QSound mixes eight dynamic channels and map ambiences into a reused 256-frame
  stereo buffer, stereo S16LE at 11,025 Hz. Distance scale, volume steps, channel
  replacement, volume saturation and cue loops follow WinQuake. The 64-entry
  move-to-front cache holds at most 384 KiB of decoded bytes. Active voices can
  retain extra clips beyond the cache budget. Source decoding and SD I/O occur
  on the game thread, not while holding the mixing lock. Precache hot sounds at
  load time if needed. A cache miss may still cost a frame.
* MMAPI pulls from QSoundStream. PCM is generated in bounded blocks, not a
  preallocated long file. The WAV header has a finite signed-length limit
  (about 13.5 hours of uninterrupted audio). BBPlayer starts the decoder off
  the rendering thread. Failures can be inspected via BBPlayer.lastError(),
  QSound.lastError() and BBMusic.lastError(). Decoder buffering, audibility,
  simultaneous music and effects, actual latency and file access permissions
  require a compatible simulator or physical Curve. No such result is implied
  by the host verification.

## Checks

From the repository root in PowerShell with JDK 8 on PATH:

    .\QuakeBB\assets\check-assets.ps1

Optional -SDK and -PakPath select a different JDE installation and local
copy of the same shareware PAK. The script builds with BlackBerry OS 6
net_rim_api.jar as boot classpath, runs JDE preverify on the device source,
then runs desktop-only AssetCheck with a 20 MiB maximum Java heap. Test-only
classes, including the RandomAccessFile adapter, are excluded from the COD.

The independently calculated SHA-256 references in AssetCheck are for
directory-order concatenation of (1) raw members and (2) decoded signed PCM
only, not the entire archive. The tests read every member, verify BSP29 lump
bounds and selected file headers, compare all mixed single-voice samples to
the original volume math and check the first loop wrap or silent tail, panning,
stop, ambience, cache bounds and arbitrary MMAPI read sizes. Some original
WAV effects have broken trailing LIST INFO lengths. These optional tags are
ignored only after complete PCM and format chunks; audio is not truncated.
Desktop success does not establish gameplay, frame rate or device playback.

