---
layout: docs
title: Elevation
---

The Elevation tool raises, lowers, or flattens terrain within a circular brush by holding RMB. A configurable falloff curve controls how the effect tapers toward the brush edge. The tool operates continuously at a rate controlled by the Rate parameter, or fires once per new cursor position in Once mode.

## Controls

| Input | Action |
|---|---|
| RMB drag | Apply elevation change continuously at the cursor |

## Parameters

| Parameter | Description |
|---|---|
| Mode | `Raise` — push terrain up; `Lower` — push terrain down; `Flatten` — level terrain to the average height |
| Apply | `Once` — applies once per new block position; `Continuous` — applies repeatedly at a rate set by Rate |
| Falloff | How effect strength decreases from brush center: `Flat`, `Spherical`, `Linear`, `Logarithmic`, `Normal`, `Peak` |
| Flatten direction | When in Flatten mode: `Both`, `Up only`, or `Down only` |
| Radius | Brush radius in blocks (1–32) |
| Smoothing | 0.0–1.0 blend of the computed result with the original, reducing sharp edges |
| Rate | Applications per second in Continuous mode (0.1–32) |
| Strength | How many blocks are moved per application (1–32) |

## Heightmaps

Open **Elevation → Heightmap** in the tool options. Click a thumbnail to use it as the brush profile. To add your own map, put a PNG in `.minecraft/dimensium/heightmaps` and click **Reload** in the browser. The folder belongs to the current Minecraft instance.

The brush scales the map to its radius. White pixels preserve the full brush strength, black pixels leave terrain unchanged and gray pixels reduce the effect. The falloff setting also applies. Start with **Once** and **Flat** to see a single imprint. This tool modifies existing terrain and cannot import a whole map as a new block volume.

## Tips

- `Peak` falloff creates pointed hills; `Normal` produces a Gaussian bell curve shape.
- Use Flatten + `Up only` to raise sunken areas to match surrounding terrain.
- Lower Rate in Continuous mode for precise incremental adjustments.

## See also

- [Sculpt](/tools/creating/sculpt) — freehand Gaussian raise/lower without a selection
