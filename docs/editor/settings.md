---
layout: docs
title: Settings
---

The Settings modal is opened from the menu bar or by pressing your settings keybind (default configurable). It is divided into three categories: **General**, **Navigation**, and **Keybinds**.

Double-click a slider to enter a value from the keyboard. Press **Enter** to confirm. Open **Help → What’s new** for a summary of editor changes and shortcuts.

## General

| Setting | Description |
|---|---|
| **Add boxes to the selection on release** | Enabled by default. Turn it off to adjust a box before applying it. |
| **Include selections in undo history** | Enabled by default. Disabling it removes selection steps from the session's history. |
| **Apply Stack immediately after typing a direction** | Off by default. Leave it off to combine axes before placement. |
| **Reserve unmodified movement and navigation keys** | Protects WASD, Space, the arrow keys and Page Up/Down from new single-key assignments. Existing bindings remain available. |
| **Restrict brushes to the current selection** | Off by default. When enabled, strokes only change selected blocks while a selection exists. |
| **UI Scale** | Scale factor for all ImGui windows (0.5–3.0). Applied on **Apply**. |
| **Tool description delay** | Time before tool descriptions appear, from 0 to 2000 ms. Defaults to 500 ms. |
| **Block search delay** | Waits 0 to 1000 ms after the last keystroke. Defaults to instant search. The block picker accepts names, ore names, numeric IDs and metadata such as `35:14` or `minecraft:wool:14`. Filter by mod with `@chisel` or combine a mod and a search term, such as `@minecraft 35:14`. Use the arrows or scroll over the grid to change pages. |
| **Hide mobs and players in the editor** | Hides living entities in the editor view. Off by default. |
| **UI Scroll Speed** | Mouse wheel scroll speed in ImGui windows (0.1–10). |
| **Rotation Snap** | Snap increment for rotation gizmos in degrees (0 = free, up to 45°). |
| **Shape Threshold** | Voxel fill threshold for the Shape tool (0.0–1.0). Higher = denser fills. |
| **Tool Grid Columns** | Number of columns in the tool picker grid (3–20). |
| **Keep editor open on Alt+Tab** | Keeps the editor and camera in place when Minecraft loses focus. The game continues running and the editor ignores input until you return. Off by default. |
| **Esc closes the editor** | Enabled by default. Esc closes an open dialog or cancels an active placement first. Turn this off to require the editor toggle key for exit. |

## Navigation

| Setting | Description |
|---|---|
| **Blender-style navigation** | Click the wheel to frame, drag it to orbit and use Shift with a middle drag to pan. New configurations enable this by default. Existing configurations keep their saved value. |
| **World Scroll Speed** | Mouse wheel scroll speed when zooming the freecam (0.1–10). |
| **Movement Speed** | Camera movement multiplier (0.1–20×). At 1× the camera moves 8.6 blocks per second at 20 TPS. |
| **Orbit: use cursor position as pivot** | When enabled, orbiting pivots on the block under the software cursor. When disabled, pivots on the crosshair center. |

## Keybinds

Open **Help → Keybinds** and search by tool, action or assigned key. Right-click a button in Operations, Selection, Clipboard or History to start assigning its shortcut. Right-click the key in the settings list to remove the binding. **Numpad .** also accepts the decimal comma on numeric keypads. Unavailable sidebar actions are skipped.

**Tool keybinds** — one keybind per tool to switch to that tool directly.

**Action keybinds** — editor-wide shortcuts:

| Action | Default |
|---|---|
| Undo | Ctrl+Z |
| Redo | Ctrl+Y or Ctrl+Shift+Z |
| Copy | Ctrl+C |
| Cut | Ctrl+X |
| Paste | Ctrl+V |
| Frame selection or block | Numpad . |
| Fill (quick fill with active block) | configurable |
| Erase selection | Delete |
| Confirm | Enter |
| Save Blueprint | configurable |
| Blueprint Browser | configurable |
| Settings | configurable |
| Gizmo nudge forward/back/left/right/up/down | configurable |

To rebind, click the button next to the action, then press the desired key (with optional Ctrl/Shift/Alt modifiers). Press **Escape** to cancel rebinding.

## Applying Changes

**Keep editor open on Alt+Tab** saves immediately. For focus diagnostics, set `logEditorFocus` in `config/dimensium.cfg`. Click **Apply** to save the other General and Navigation settings. Keybinds save when you press the new key.

## See also

- [Navigation](/editor/navigation) — camera controls overview
