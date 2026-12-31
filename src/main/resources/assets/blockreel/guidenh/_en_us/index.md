---
navigation:
  title: Block Reel
  position: 0
  icon: minecraft:jukebox
---

# Block Reel

## Capture a sequence

In Creative mode, point at the minimum corner of the pattern. Press **Right Shift** to open the library. Enter the width, height and depth separated by spaces, then select **Capture W H D**. Choose a name and **Save copy**. Change the pattern, return to the same corner and Shift-click the recording to append the next frame.

With Dimensium installed, open **Window → Panels → Block Reel** instead. Select an area and choose **Add selection as frame**. Use **Replace frame** to redo a capture. The dimensions must match across frames. A recording holds up to 64 frames of at most 4,096 cells each. The maximum side length is 64 blocks. Air counts. Use static building blocks or supported lamps.

## Edit and preview

A frame lasting 20 ticks plays for one second at normal speed. Use the timeline to seek, change durations, duplicate frames and play in either direction. In Dimensium, drag on the strip to select consecutive frames, then use **Copy frames** and **Paste frames**. In the standalone editor, Shift-click to extend the selection and use **Ctrl+C** and **Ctrl+V** outside text fields. **Ctrl+Z** undoes an edit. **Ctrl+Y** or **Ctrl+Shift+Z** redoes it.

**Save copy** writes a new JSON file in `blockreels`. Use an unused name of 1–48 Latin letters, digits, underscores or hyphens. Local previews leave the world unchanged. The server command `/blockreel play` places real blocks. Test in an empty area of a disposable world.

Drag the boundary between keys to adjust timing while keeping the loop length. Interpolation changes when the next arrangement of blocks appears. In the Dimensium recording gallery, right-click a card to edit local tags, folder, display name and cover angle.

## Animate a frame

On the time strip, drag to select a range. **G** moves the selected keys in time. **S** changes the spacing around the playhead. Move toward the playhead to shorten intervals. The first key and the end of the loop stay fixed. **Enter** confirms and **Esc** cancels.

To change the model, place the pointer outside the strip, over the focused panel or standalone preview. Leave any text input first. Press **G** to move, **R** to rotate or **S** to scale the whole frame. Choose **X**, **Y** or **Z**, then move the mouse horizontally. **Enter** confirms and **Esc** cancels. Editing between two keys inserts a key at the playhead. Undo removes the edit and its new key together. In the standalone preview, use **I** to insert a key, drag with the middle button to orbit, hold **Shift** to pan, scroll to zoom and press **Home** to reset the view.

**Hold** keeps the starting pose. **Linear** and the easing options interpolate the pose. Changes to block types remain discrete. Transforms appear in the local preview and on visual routes. Distant Horizons approximates the transformed shape with coloured boxes. Use matching versions for shared routes with transforms. Physical playback stays in the original box.

In Dimensium, **Record changes** watches the same selection while the panel is visible. It samples at most once per client world tick and adds a key when block IDs or metadata change. The clip can contain up to 64 frames. Press **Stop recording** and save a copy. Changes between samples or confined to tile data are skipped.

In Dimensium, click the film icon in Tools and expand **Frames**. Drag a row to reorder frames without changing the time slots. Double-click its name and press **Enter** to rename it. The row buttons move, duplicate and delete frames. To change just part of a frame, pause, select blocks in its original box and choose **Update selection** or **Remove selection**. Editing between two keys creates a new key. Undo restores the previous frame and its timing. These edits leave the world untouched.

In the standalone library, hover over a thumbnail to play it. In the preview, press **F** to switch between orbit and flight. Use **WASD** to fly, **Space/C** to rise and descend, **Ctrl** for speed and **Home** to centre the view. Return to orbit before using **S** to scale the model.

## Animate individual parts

Pause playback. In Dimensium, select cells inside the original frame box, enter a part name and click **Add part**. In the standalone timeline, press **P**, enter a name and two inclusive XYZ corners in local block coordinates, then click **Add**. For example, `0 0 0 1 2 0` selects a two-block-wide door panel three blocks tall. Each cell can belong to one part. Ungrouping removes the track and keeps the blocks.

Select the target track, seek to a tick and use **G**, **R** or **S** over the preview. Press **Enter** to apply or **Esc** to cancel. **I** inserts a key at the current pose. A part starts with a linear key at tick zero. Its pivot is the centre of its original cell bounds. Choose **Whole model** to move every part together. Each part loops independently on the shared clock. Shortening the loop hides keys beyond the end until the duration is extended again.

Use the coloured key strip to seek. In Dimensium you can edit the tick, change interpolation or remove a key. In the standalone parts view, use **<** and **>** to change the target and **Blend** to change the outgoing interpolation of a selected key. The limit is 32 parts and 256 keys per part. Save a copy to preserve all tracks. Use matching versions for visual routes. Physical world placement still uses the original block grid.

## Share recordings

In Dimensium, select recordings under **Manage recordings** and click **ZIP**. Right-click a recording to duplicate it or create a portable PNG. Find exports in `blockreel/exports`. The PNG shows a first-frame preview in map colors. Copy the original `.branim.png` file into `blockreels` and refresh the library to open it. Re-encoding the image can remove the animation data.

## Visual routes

Run `/reel point` at two or more locations. Open `/reel route`, enter a route name and select recordings by name under **Models**. Use **Play** to preview, **Save copy** to save and `/reel stop` to stop the preview.
