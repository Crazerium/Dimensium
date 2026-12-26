---
layout: docs
title: Clipboard
---

The clipboard holds a block snapshot that you can paste back into the world. Copy, cut, and paste work on the active selection. The Clipboard window shows a live 3D preview of the current contents and provides quick access to blueprint save/load.

## Workflow

| Action | Shortcut |
|---|---|
| Copy selection | **Ctrl+C** |
| Cut selection (copy + erase) | **Ctrl+X** |
| Paste | **Ctrl+V** |

With **Box Select**, release the mouse button and adjust the corners if needed. **Copy** and **Cut** commit the box with the current selection mode, so you can use either command without pressing Enter first.

**Paste** and **Ctrl+V** start a preview. The preview sits against the block face under the viewport cursor. When you use the sidebar, the editor aims through the middle of the viewport. If the ray misses, the preview appears ahead of the camera. Only non-air blocks in the clipboard replace blocks in the world.

## Clipboard Window

The Clipboard window includes the following controls and information.

- **Load last cut** — restores the most recent cut for this player, world and dimension to the clipboard. The button is disabled if the recovery file is missing.
- The bounding box dimensions of the copied region.
- A 3D preview rendered from the clipboard contents.
- **Save Blueprint** — opens the [Create Blueprint](/editor/blueprints) dialog to persist the clipboard as a reusable file.
- **Browse Blueprints** — opens the blueprint browser to load a previously saved structure.

## Placement State

Use the gizmos on the preview to adjust placement.

| Gizmo | Action |
|---|---|
| Axis arrows | Translate along X, Y, or Z |
| Center cube | Translate on the camera-facing plane |
| Rotation rings | Rotate around X, Y, or Z |
| Scale handles | Scale along each axis |

Drag the center cube to move freely. Enable **Move along world axes** to keep translation handles aligned with the world after rotating the object. Enable **Rotate around world axes** to align the rotation rings with the world independently of the movement handles. **Snap to ground** rests the lowest block on the surface beneath the center. All three options are also available in the **Move** tool.

Right-click or press **Enter** to place the preview. Disable **Right-click to confirm paste** in General settings to keep the preview open on right-click. **Ctrl+Z** undoes a preview move, rotation or scale change. **Ctrl+Y** or **Ctrl+Shift+Z** redoes it. The amber list in **History** shows up to 128 steps. Confirming or cancelling ends this temporary history and restores world undo and redo.

For numeric changes, use **G** to move, **R** to rotate or **S** to scale. Choose an axis, type an amount and press Enter to finish the transform. For example, **G U 5** moves the preview five blocks up. **S Shift+Y 2** doubles the size on the two axes other than the displayed Y axis. **Esc** first cancels an active numeric command. A second press leaves Paste.

Press **Enter**, **Ctrl+V** or **Confirm paste** to place the blocks. Press **Escape** to cancel. A large paste travels in several packets and takes one **Ctrl+Z** to undo.

## Recovering a cut

The editor writes a recovery copy before removing blocks. Copy, Cut and Move can request selected cells and supported tile snapshots from existing chunks beyond the client view. Press **Esc** to cancel a pending request. A remote read covers up to 4,096 chunks and 4,194,304 selected cells. Side length and snapshot limits still apply. If the selection exceeds a limit, the read fails or the recovery copy cannot be saved, the cut stops. The next cut replaces the recovery copy.

After a restart, use **Ctrl+Z** to undo the cut at its original location if it is the latest history entry. Otherwise, open **Clipboard → Load last cut**, then use **Paste** to choose a location. The recovery file lives under `dimensium_history/<player UUID>/` and ends in `.cut.dblueprint`.

Supported special blocks use server snapshots. A clipboard or saved blueprint with tile data needs the original server's archive key. Incomplete linked structures, missing snapshots and unsupported tiles can block placement. See [special blocks and transforms](/editor/fork-updates#special-blocks). Back up the world before moving complex builds.

## See also

- [Blueprints](/editor/blueprints) — save and load clipboard contents as named files
- [History](/editor/history) — undo a paste with Ctrl+Z
