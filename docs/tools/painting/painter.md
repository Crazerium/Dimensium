---
layout: docs
title: Painter
---

Painter replaces existing blocks under the brush. Pick one active block or load a palette from Painter or the right-hand Palette window. Weights control how often each material occurs. Overlapping strokes keep the same material at a given position while the palette is unchanged.

Use the RGB picker to match a color to a block. You can restrict the match to your palette. Painter and Magic Select share recent colors. The picker can sample a block while the color window stays open. Use **Ctrl+Z** and **Ctrl+Y** inside that window to undo and redo color changes.

## Controls

| Input | Action |
|---|---|
| RMB drag | Replace blocks under the brush with the active palette |

## Parameters

| Parameter | Description |
|---|---|
| Brush shape | Shape of the paint brush (shared with other brush tools) |
| Brush radius | Radius in blocks |
| Blend block colors | Match the mean color of each block and its six face neighbors to the nearest palette color. With the palette off, choose from those local blocks. |
| Restrict brushes to the current selection | Under **Settings → General**, turn this on to clip strokes to the selected blocks, including gaps between regions. An empty selection leaves painting unrestricted. |
| Paint with palette | Enable multiple weighted blocks. Add blocks or load a saved set before painting. |
| Mask surface | When enabled, only surface blocks within the brush are painted |

## Tips

- Use `Same block` replace mode to selectively repaint a single block type without affecting others.
- Combine with a mask to protect specific regions while painting freely.
- For large flat surfaces, use a Cube or Cylinder brush for predictable coverage.

## See also

- [Noise](/tools/painting/noise) — noise-driven painting for natural variation
- [Gradient](/tools/painting/gradient) — gradient-driven painting along an axis
