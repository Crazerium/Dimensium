---
layout: docs
title: Blueprints
---

The browser checks for added files while open. To require several tags, Ctrl-click or Shift-click them, or enter comma-separated terms. For example, `stone, tower` matches only entries with both terms among their tags.

Blueprints are saved block structures. They are stored as files in your Minecraft folder and can be loaded back into the world at any time via the Stamp tool or the blueprint browser.

## Saving a Blueprint

1. Select the blocks you want to save.
2. Copy the selection (**Ctrl+C**) to put it on the clipboard.
3. Open the **Clipboard** window (or press your save-blueprint keybind).
4. Click **Save Blueprint** to open the dialog.
5. Type a unique **Name** in the focused field. A name is required. The editor includes Cyrillic characters and uses a supported system font for Chinese characters when available.
6. Press **Tab** to add optional **Tags**, separated by commas. You can also click suggested tags below the field.
7. Drag the preview to adjust the camera angle and scroll to zoom.
8. Press **Enter** or **Numpad Enter**, or click **Save**. Press **Esc** to cancel.

The registry reloads automatically — the new blueprint appears immediately in the browser.

## Browsing and Loading Blueprints

Open the **Blueprint Browser** from the Clipboard window or via your blueprint-browser keybind. The browser lists all blueprints from the blueprints folder. Use the search box to filter by name or tag.

Hover over a shortened name to see it in full. Click a blueprint once to load it into the clipboard. You can then paste it or use it with the **Stamp** tool.

Right-click a blueprint and choose **Edit tags**. Type comma-separated tags or use the suggested tags. Clear the field to remove all tags. **Enter** saves the changes and **Esc** discards them. The file name, block data and thumbnail stay the same.

Right-click a blueprint and choose **Rename** to edit its name. Press **Enter** to confirm or **Esc** to return to the browser. Renaming preserves the blocks, tags and thumbnail. Choose a different name if the destination file or thumbnail already exists.

## Using Blueprints with the Stamp Tool

The Stamp tool scatters blueprint instances with a brush. After loading a blueprint into the clipboard you can add it to the Stamp tool's blueprint list in the tool panel. See [Stamp](/tools/creating/stamp) for details.

## Storage

Blueprints are stored in `.minecraft/dimensium/blueprints/`. When the editor captures a preview it saves one `.dbp.png` file. A file manager can display the image, and Dimensium reads the structure from a private PNG chunk. Share the original file or a ZIP. Image editors and chat services that re-encode images can strip the structure. Older Dimensium versions cannot import this format.

The editor still reads standalone `.dblueprint` files and their optional `.dblueprint.png` thumbnails. Saves without a preview use the standalone format. Opening an older file leaves it untouched.

For an older blueprint missing required block data, check **Clipboard → Details by block, relative XYZ**. Coordinates start at the original clipboard corner. The list groups positions by registry name and metadata. A minus sign means the block is omitted. A plus sign means the server can create an empty fixture with default settings. Review the preview, then check **Allow omissions and default fixtures** to confirm. The editor leaves omitted positions alone.

The default fixtures are electric and small FloodLights, Ender IO electric lights, Galacticraft arc lamps, OpenSecurity alarms, tiny potatoes and empty ArchitectureCraft sawbenches. Temporary beam blocks are omitted. A block ID cannot recover a missing little-tile shape, machine type, inventory or network state. Make a fresh copy from the source world to preserve supported data.

Use the same mod version on the client and server. Standard Copy, Cut and Move keep their strict checks. For selections containing unsupported blocks, choose one of the following actions.

- **Clipboard → Copy available blocks** requests the supported blocks from the server. Incomplete linked groups are skipped together. Independent blocks remain available. If nothing can be copied, the previous clipboard stays intact.
- **Clipboard → Cut available blocks** saves a recovery copy before removing the captured blocks. Skipped positions stay in the world.
- **Move → Move available blocks** rescans the selection. The editor refuses a move onto a skipped position. Choose a different offset to keep those blocks safe.

During Paste, **Skip occupied tile entities** protects machines, containers and other tile entities already in the destination. This option starts off for each preview. When it is on, the editor also skips other members of affected linked groups. The server checks the destination again before writing. A changed destination can still stop the edit.

Fresh copies preserve the text of vanilla signs and the orientation of non-player skulls. These support horizontal turns and reflections. A missing GT cable ID cannot be recovered from the registry name of a generic machine block.

The registry watches the directory and reloads headers on a background thread when the directory changes, so adding or removing files on disk is reflected without restarting the game.

## See also

- [Stamp](/tools/creating/stamp) — scatter blueprint instances with a brush
- [Clipboard](/editor/clipboard) — copy/paste workflow
