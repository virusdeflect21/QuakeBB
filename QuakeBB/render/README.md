# QuakeBB software renderer

The Java files directly in this directory are a CLDC 1.1 source port of the
software rendering paths from id Software's WinQuake (checkout bf4ac42).
They are GPL-2.0-or-later; see `../../gnu.txt`. The model normals are from
`WinQuake/anorms.h`. No PAK, models, textures, maps, test images or other
game data are part of these sources.

## Integration

1. Construct `SoftwareRenderer(320,192)` for a 320 x 240 ARGB framebuffer
   with a 48-row status bar, or `SoftwareRenderer(320,240)` for fullscreen.
   Load a BSP29 byte array, the original palette and original colormap. The
   BSP bytes are retained read-only so the collision code can use the same data.
2. Apply changed QuakeC lightstyle strings, call `clearLights()` and add
   current dynamic lights (maximum 32). Set the horizontal FOV when changed.
3. `render(frame,eyeX,eyeY,eyeZ,pitch,yaw,roll,seconds)` draws world geometry.
   Angles are degrees, positive yaw left and positive pitch down. Origin is
   the actual eye position. The session supplies game time in seconds.
4. Draw active inline brushes (`*1`, etc.), external BSP pickups, MDLs, sprites,
   effects/particles, then the view model. Pass light -1 for a live BSP sample.
   Use the syncbase overload for per-entity group offsets. Animation frame,
   skin, origin, visibility flags and rotating-object yaw belong to the client.
5. Call `finishView()` exactly once to perform the water warp. It can reuse the
   depth buffer as scratch. No depth-dependent drawing after this point.
   The caller composites the HUD, menus, palette shifts and console.
   Call `unload()` when the level is discarded.

## What is ported

* `RenderBsp` and `RenderData`: BSP29 geometry/lumps, signed surfedges,
  texture extent calculation, primary/alternate texture animations, PVS
  decompression, point-in-leaf and Quake's angle basis.
* `SoftwareRenderer`: visible leaf marksurfaces, entity BSP/frustum tests,
  face plane rejection, mip selection, inline and external brush transforms.
  The renderer uses a reciprocal depth buffer instead of WinQuake's frame-wide
  active-edge chain. Polygons are still the original BSP faces.
* `SurfaceCache`: bounded indexed cache, original lightmap blocks, lightstyles,
  dynamic lights, vertical light probe, mip-chain wrapping and colormap shading.
  The default cache is 384 KiB. A 64 KiB option is exercised in host tests.
* `RenderRaster`: clipped convex faces, 16.16 texture coordinates, perspective
  endpoints every 8 pixels (liquids 16, sky 32), two-layer sky, liquid turbulence,
  particle drawing, sprites and underwater distortion.
* `AliasModel` and `AliasRaster`: IDPO v6 skin/frame groups, quantized vertices,
  seam fixups, normal lighting, z=5 clipping before projection, integer viewport
  clipping, affine triangle gradients and line stepping.
* `SpriteModel` and `BrushModel`: IDSP v1 single/group frames with orientation
  modes and external BSP brush data. Frame and scratch arrays are reused.

## Reproduce the checks

Use JDK 8 on PATH and the OS 6 JDE installed locally. From the QuakeBB directory:

```powershell
# Optional, but required for the two WinQuake image differentials:
python -B .\tests\desktop_reference.py --capture
python -B .\tests\desktop_reference.py --entities

# Compile against net_rim_api.jar, preverify, run Java on the HOST:
.\render\host\Test.ps1
# Or override either default location:
.\render\host\Test.ps1 -Sdk 'D:\Blackberry testing\Curve9300-Tools' -Pak '..\id1\pak0.pak'
```

The native reference requires the test suite's desktop C build tools. Its
captures are local-only; do not package them. If captures are absent the
script prints SKIP for the associated comparisons. Generated host classes
live under `host/out` and must not enter the COD or source archive.

## Measured host results for the 0.1.2 candidate

The comparison uses one fixed 320 x 240 camera pose in each of start and
E1M1-E1M8. The reference provides the pose, lightstyle values and, for the
second test, the exact PVS entity/model poses and syncbase. Java reads the
same supplied PAK and renders the scenes. The comparator converts the C
palette indices to 24-bit RGB and checks exact equality of all three channels.
The reference never supplies pixels to the renderer.

| Render pass | Exact RGB pixels | Match | Mean absolute error/channel (0-255) |
| --- | ---: | ---: | ---: |
| World only | 688384 / 691200 | 99.593% | 0.031 |
| 3D scene with entities and view model | 688104 / 691200 | 99.552% | 0.048 |
| Only pixels changed by entities in either renderer | 24759 / 25087 | 98.69% | n/a |

The lowest full 3D pose match was E1M2 at 97.91%. This is not pixel-perfect.
The tests do not include HUD/menu composition or verify the game simulation.
Additional checks: decoded all 21 BSP files including every PVS row; loaded
61 MDLs, three sprites and 12 external brushes and checked that each changed
the framebuffer at a test pose. Exercised 1,223 MDL/sprite frame indices with
a HUD write guard; sampled dry and submerged eyes on all nine maps. Tested
432 camera turns with inline brushes plus deterministic redraw and dynamic
light recovery. The latest capped host Java run took 1.06 ms per turn frame
including a framebuffer hash. This is not a simulator or device FPS estimate.

## Remaining limits

* No claim of identical scan rounding, z ties, cache behavior or animated
  surface sampling across arbitrary frames. Original WinQuake's linked
  active-edge occlusion order is not preserved.
* The entity comparison isolates rendering by using reference poses. It is
  not validation of QuakeC, player input, physical collisions, save games,
  level completion, audio or live client interpolation.
* The path targets the original shareware formats, not replacement models,
  arbitrary third-party maps, custom game extensions or rotated BSP brush
  entities. Brush transforms support the original translated doors and lifts.
* The preverification result applies to these classes and the installed OS 6
  JDE. Actual COD launch, signed API behavior, memory fit and sustained play
  need separate simulator and hardware checks.

