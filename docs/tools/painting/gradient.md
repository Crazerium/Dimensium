---
layout: docs
title: Gradient
---

Gradient paints blocks from the active palette along a fixed axis. The first point marks the start of the palette and the second marks the end. In spherical mode the first point is the center and the distance between the points is the radius.

## Controls

| Input | Action |
|---|---|
| First RMB | Set the start of the arrow without painting |
| Second RMB on a different block | Lock the endpoint and start painting |
| RMB drag and release | Paint with the same two points and apply the stroke on release |
| Reset gradient points | Clear the arrow so you can set a new direction |

## Parameters

| Parameter | Description |
|---|---|
| Shape | `Plane` — linear gradient from pos 1 to pos 2; `Sphere` — radial gradient centered at pos 1 |
| Interpolation | How palette blocks transition: `Nearest` (hard steps), `Linear` (smooth blend), `Bézier` (ease in/out) |
| Mask surface | When enabled, only surface blocks are painted |
| Clamp to edge | When disabled, gradient repeats beyond pos 2; when enabled, it stops at pos 2 |
| Seed | Random seed for the stochastic palette sampling |

## Tips

- Use Linear interpolation for smooth stone-to-grass transitions on hillsides.
- Bézier gives a slower start and end, useful for subtle colour grading.
- Spherical shape with a small radius creates a radial highlight or stain effect.

## See also

- [Noise](/tools/painting/noise) — noise-driven block replacement without a fixed axis
