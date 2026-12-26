---
layout: docs
title: Box Select
---

Hold **RMB** at the first corner, drag to the opposite corner and release to add the box. Repeat to combine regions. **Numpad .** frames the entire selection, including a pending box. **Ctrl+D** clears it.

To adjust the corners before applying, disable **Auto-confirm selection on release** under **Settings → Tools → Box Select** or in the Selection panel. Boxes larger than 1,048,576 blocks or the configured per-axis copy limit also wait for confirmation.

Hold **Ctrl** at release to invert the operation. With automatic editing enabled, the handles belong to the newest added box. Earlier selections keep shared blocks by default. Turn on **Post-type selection editing** to remove shared blocks along with the edited box. Dragging the center stops at the build height limits and preserves the box height.

**Copy selection area** stores the selected positions separately from the block clipboard. **Paste selection area** restores them and activates the selection handles. The area is cleared when you leave the world.

## Controls

| Input | Action |
|---|---|
| RMB drag | Define the two corners |
| Enter | Apply a pending box |
| Esc | Cancel a pending box |
| LMB (on pos 1 gizmo axis) | Drag pos 1 along that axis |
| LMB (on pos 2 gizmo axis) | Drag pos 2 along that axis |
| LMB (on center gizmo axis) | Translate the entire box along that axis |
| LMB (on center view-plane gizmo) | Translate the entire box on the camera-facing plane |

## Parameters

| Parameter | Description |
|---|---|
| Boolean op | How the new box interacts with the existing selection: `Add`, `Subtract`, `Replace`, `Intersect` |

## Tips

- After placing pos 1, the box previews as you move the cursor before pos 2 is set.
- Use the center gizmo to reposition the box without resizing it.
- Boolean op `Subtract` lets you carve out rectangular holes from an existing selection.

## See also

- [Magic Select](/tools/selecting/magic) — selects by block type rather than position
- [Lasso Select](/tools/selecting/lasso) — freeform screen-space selection
