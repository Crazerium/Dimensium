---
layout: docs
title: Navigation
---

The editor uses a freecam viewport that detaches from the player body.

## Opening the Editor

In Creative mode, press **RShift** or your configured toggle key. The editor opens and the camera detaches from the player. Press the same key again to close. By default **Esc** cancels the current placement and a second press closes the editor. To keep the editor open after repeated presses, uncheck **Help → Settings → General → Esc closes the editor** and click **Apply**.

## Camera Controls

The cursor is a software pointer — the mouse does not rotate the camera unless a drag or modifier is used.

The **camera modifier key** is platform-specific: **Ctrl** on Windows and Linux, **Option** on macOS.

| Input | Action |
|---|---|
| LMB drag | Rotate camera (yaw / pitch) |
| CameraMod + LMB drag | Orbit around the block under the cursor |
| CameraMod + RMB drag | Pan camera |
| Scroll wheel | Zoom (move along look direction) |
| Shift + Scroll | Change brush size |

## Focus and orbit

Press **Numpad .** to frame an active Shape, paste or blueprint preview without changing tools. Otherwise it frames the selection or the box you are adjusting. With no selection or preview, the camera focuses on the block under the cursor. Orbit and zoom use this pivot until you pan, turn or fly away. The **Selection** panel also has a focus button. You can rebind **Frame selection or block** in **Settings → Keybinds**.

**Settings → Navigation → Blender-style navigation** is enabled for new configurations. Click to frame, drag to orbit and hold **Shift** while dragging to pan. Scroll to zoom toward the pivot or the block under the cursor. With this mode off, middle-click keeps its usual block picking behavior.

## Freecam Movement

Camera movement pauses while typing or using a popup. The compass in tools such as Shatter shows world directions. Filled circles mark positive X, Y and Z. Hollow circles mark the opposite directions.

| Input | Action |
|---|---|
| W / A / S / D | Move forward / left / backward / right |
| Space | Move up |
| C in Blender mode, Shift in classic mode | Move down. A custom Sneak binding takes priority. Holding Ctrl suppresses descent. |
| Ctrl (hold) | Sprint (5× speed) |

## Editor Shortcuts

| Shortcut | Action |
|---|---|
| Ctrl+Z | Undo |
| Ctrl+Y or Ctrl+Shift+Z | Redo |
| Ctrl+C | Copy selection |
| Ctrl+X | Cut selection |
| Ctrl+V | Paste clipboard |
| Delete / Backspace | Erase selection |
| Enter / Numpad Enter | Confirm placement (shape, clipboard, path, modelling) |
| Escape | Close a popup, cancel a drag or placement, or close the editor if enabled in General settings |
| RShift | Toggle editor on / off |
| Ctrl+F | Fill selection with active block |
| Ctrl+P | Save blueprint |
| Ctrl+B | Open blueprint browser |
| Ctrl+. | Open settings |
| Arrow keys / PgUp / PgDn | Nudge active gizmo 1 block |

## Tool Shortcuts

| Shortcut | Default Tool |
|---|---|
| Configurable | Select |
| Configurable | Freehand Draw |
| Configurable | Noise |
| Configurable | Smooth |
| Configurable | Extrude |

Tool shortcuts are remappable in **Settings** (opened via the settings keybind or the menu bar).

## Tips

- Frame the selection before orbiting to keep it centered.
- In Editor mode, brush size can be changed without switching tools: hold Shift and scroll.
- Tune the camera movement and zoom speeds in **Settings → Navigation**.
