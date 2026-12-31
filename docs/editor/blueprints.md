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

Default fixtures include signs, flower pots, supported FloodLights, Ender IO electric lights, Galacticraft arc lamps, OpenSecurity readers and alarms, tiny potatoes and empty ArchitectureCraft sawbenches. Check **Clipboard → Details** for the exact substitutions. Temporary beam blocks are omitted. A block ID cannot recover a missing little-tile shape, machine type, inventory or network state. Make a fresh copy from the source world to preserve supported data.

Use the same mod version on the client and server. Standard Copy, Cut and Move keep their strict checks. For selections containing unsupported blocks, choose one of the following actions.

- **Clipboard → Copy available blocks** requests the supported blocks from the server. Incomplete linked groups are skipped together. Independent blocks remain available. If nothing can be copied, the previous clipboard stays intact.
- **Clipboard → Cut available blocks** saves a recovery copy before removing the captured blocks. Skipped positions stay in the world.
- **Move → Move available blocks** rescans the selection. The editor refuses a move onto a skipped position. Choose a different offset to keep those blocks safe.

During Paste, **Skip occupied tile entities** protects machines, containers and other tile entities already in the destination. This option starts off for each preview. When it is on, the editor also skips other members of affected linked groups. The server checks the destination again before writing. A changed destination can still stop the edit.

Fresh copies preserve the text of vanilla signs and the orientation of non-player skulls. These support horizontal turns and reflections. A missing GT cable ID cannot be recovered from the registry name of a generic machine block.

The registry watches the directory and reloads headers on a background thread when the directory changes, so adding or removing files on disk is reflected without restarting the game.

## Recovering an incomplete blueprint

### Repair from the original build

An older blueprint can contain block IDs and positions without the settings for machines, shapes or microblocks. If the original build is still available, you can attach its saved block data to a separate copy.

1. Copy the original region with the same bounds and orientation. Wait for the server to finish the copy.
2. Select the old blueprint in the browser without loading it into the clipboard. Choose **Save repaired copy**.
3. Load the new file with the **-repaired** suffix and review **Clipboard → Details**. Any blocks without matching data still need attention.

Dimensium checks the size and the position, ID and metadata of every archived block. A partial repair keeps the saved data for untouched blocks. Every replacement must include the entire linked group, including both halves of a security door. A mismatch stops the repair. If the old archive cannot be read, the new copy must cover every old reference. The original blueprint and clipboard stay intact.

For a partial repair, keep the client and server up to date. The server verifies each archive separately when placing the copy. All parts must have been signed with the same server key. A file can hold up to eight signed parts within the usual archive limits. Copy the complete build again to replace all parts with one. A blueprint alone cannot recover settings that were never saved.

### Review omissions and replacements

If a verified archive contains an incompatible or restricted block, the server can keep independent records and skip the affected group. Invalid signatures still prevent the server from loading the archive. Saving the blueprint again keeps references to missing blocks. Editing the preview leaves the source file untouched.

1. Open **Paste** and review **Clipboard → Details by block, relative XYZ**.
2. To fill a missing group, select a regular block in the palette and click **Replace with selected block**. Click **Remove replacement** to undo the substitution.
3. Review the result and check **Allow omissions and default fixtures** before confirming. Stamp and the stamp mode of Path have their own opt-in. Substitutions apply only to the current Paste preview.

The report counts skipped blocks separately from fixtures placed with default settings. A skipped block leaves its destination untouched. New copies also preserve flower pot contents and supported Et Futurum wood signs and banners.

## Failed placements

After a write fails during Paste, Move, Stamp or a stamped Path, wait for the server to restore the previous blocks. Large restorations run over several ticks. A completed rollback removes the failed edit from history. The Paste preview stays open for corrections.

If a position has changed or a mod refuses restoration, check the affected area before retrying. A conflict can leave part of the edit in place. Cancelling a running operation manually still keeps completed work in history.

## See also

- [Stamp](/tools/creating/stamp) — scatter blueprint instances with a brush
- [Clipboard](/editor/clipboard) — copy/paste workflow
