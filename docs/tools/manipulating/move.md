---
layout: docs
title: Move
---

Move translates, rotates and scales the current selection. **Releasing a handle applies the move to the world by default.** To adjust several handles before placing, clear **Auto-confirm on release or numeric Enter** in the Move options. After a successful move the destination blocks stay selected so you can continue adjusting them.

## Controls

| Input | Action |
|---|---|
| LMB drag (translation gizmo axis) | Translate the selection along that axis |
| LMB drag (rotation gizmo axis) | Rotate the selection around that axis |
| LMB drag (view-plane gizmo) | Translate the selection on the camera-facing plane |
| G / R / S | Move, rotate or scale. Choose an axis, type a value and press Enter. For example, G → X → 3 → Enter moves three blocks along X. |
| Shift + X / Y / Z | Exclude that axis when moving or scaling |
| U / D, L / R, F / B | Choose up / down, left / right or forward / back during numeric input |
| N / S / E / W | Choose a compass direction during numeric input |
| Escape during numeric input | Restore the previous preview |
| RMB | Confirm the move and apply to the world |

## Parameters

| Parameter | Description |
|---|---|
| Auto-confirm on release or numeric Enter | On by default. Turn off to preview changes until you confirm them. |
| Clear selection after moving | Off by default. Enable to clear the selection after a successful move. |

## Tips

- The ghost preview updates in real time as you drag.
- Rotation pivots around the selection's center of mass.
- Use **Ctrl+Z** and **Ctrl+Y** to step through unconfirmed changes. After placement, use the editor history to undo the world edit.
- Scale handles resize the selection via nearest-neighbour resampling, which may simplify detail at small scales.
- Rotated blocks have their facing metadata updated automatically where supported.
