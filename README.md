# QuakeBB

An experimental Java ME port of [id Software's WinQuake](https://github.com/id-Software/Quake), based on commit `bf4ac424ce754894ac8f1dae6a3981954bc9852d`. Targets BlackBerry OS 6.0 on the Curve 9300 at 320x240.

See [build, controls and local data setup](QuakeBB/README.md) and [desktop performance measurements](QuakeBB/PERFORMANCE.md). Obtain the original Quake 1.06 shareware data separately; the approximately 18.7 MB PAK is not included.

Version 0.1.3 was compiled for OS 6 and reached its asset-loading screen on a physical Curve 9300. The game data was not loaded on that device. The desktop implementation loaded the start map and all eight shareware maps. That does not establish a complete campaign playthrough or phone performance.

Engine and port source are GPL-2.0-or-later; see [gnu.txt](gnu.txt). Original art, levels and sounds are not redistributed here. For desktop reference comparisons, place the QuakeBB directory in a clean checkout of the pinned upstream WinQuake source.
