---
layout: docs
title: Ruler
---

Right-click successive blocks to measure between their centers. Each segment shows its length in the world. The sidebar shows the total length of the path.

## Controls

| Input | Action |
|---|---|
| RMB | Place a measurement point at the cursor block |
| Backspace or Delete | Remove the last point of the current line |
| Enter | Pin the current line and start another |
| Esc | Cancel the unfinished line while keeping pinned rulers |

## Parameters

| Parameter | Description |
|---|---|
| Mode | `Default` — polyline distance measurement; `Circle` — three-point circle with radius display |

## Tips

- In Default mode, the cumulative path length is shown alongside each segment distance.
- In Circle mode, place three non-collinear points to compute the circumscribed circle radius.
- Switching tools pins a line with at least two points. Return to Ruler to remove individual measurements with **x** or remove all pinned rulers. A world reset clears them.
