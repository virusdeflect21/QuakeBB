# QuakeBB performance evidence

All timed measurements below are from the Windows desktop JVM, not the target phone. The sessions use the original Quake 1.06 PAK.

- Integrated QSession sweep: 48 timed frames per map (432 frames total) across start and e1m1–e1m8, with keyboard movement/turn/strafe and 9 save/disconnect/restore cycles. At a 16 MiB heap cap, per-level mean frame work 0.778–2.779 ms, maximum sampled in-frame heap 13,637 KiB.
- Repeated after cleaning up map model lifetimes at a 12 MiB heap cap: all maps, 432 frames and 9 restores passed; maximum sampled in-frame heap 11,040 KiB. Per-level mean frame work 0.892–2.480 ms in that run.
- An intentionally strict 8 MiB JVM failed during save-reload. The sweep holds the pre-save simulation object for comparison even after disconnect, so this is a regression stress case, not evidence of an actual phone heap requirement.
- Headless elapsed frame work excludes LCD presentation and BlackBerry VM/device audio/storage overhead, so these numbers are not mobile FPS. Physical Curve 9300 frame pacing, device heap and power remain unmeasured.
- Published outputs must be labeled experimental until target runs and campaign checks are complete.
