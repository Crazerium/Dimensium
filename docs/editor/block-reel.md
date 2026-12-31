---
layout: docs
title: Block Reel
---

Block Reel is a separate, optional Forge 1.7.10 mod. Use the runtime `blockreel-<version>.jar` on a test server or in single player. It runs without Dimensium. The server commands under `/blockreel` require permission level 2. Install the same JAR on the client to use the local `/reel` tools.

**Playback places real blocks.** Start in a disposable world, in an empty box away from players and machinery. The entire playback area must be loaded. A changed block stops playback when the next frame is applied. The mod will not clear a mismatched area.

## Edit frames locally

With Dimensium installed, open **Window → Panels → Block Reel**. Select a region and click **Add selection as frame**. Change the pattern, keep the same dimensions and add another frame. Use **Replace frame** to correct the current one. The editor accepts up to 64 frames with a maximum of 4,096 cells per frame and 64 blocks per axis. Leave machines and unsupported tile entities outside the capture.

Drag over the frame strip to select a range. **Earlier** and **Later** move it as a group. Use **Copy frames** and **Paste frames** to transfer frames between recordings of the same dimensions. The clipboard remaps materials by registry name and metadata. Click the time unit to cycle between ticks, seconds and minutes. Frame lengths are stored in ticks.

Use **Show in viewport** to inspect the local preview. **Place preview at cursor** changes its origin. With the timeline focused, undo and redo apply to the recording. Use **Save copy** and choose an unused name with up to 48 letters (A-Z, a-z), digits, underscores or hyphens. Recordings are stored under `blockreels` in the instance folder. Saving locally does not start server playback.

Without Dimensium, press **Right Shift** in Creative to open the library. Look at a block to set the capture corner, enter the width, height and depth, then use **Capture W H D**. Select an existing recording to edit it. Shift-click its name to append a frame captured at the current corner with the recording’s dimensions. Drag with the middle mouse button over the preview to rotate the camera. Shift-click the timeline to extend a selection. Use **Ctrl+C** and **Ctrl+V** outside text inputs to transfer frames, **Ctrl+Z** to undo and **Ctrl+Shift+Z** or **Ctrl+Y** to redo.

### Organise and time your clips

In the Dimensium panel, open **Manage recordings** and right-click a recording to edit its display name, folder, tags and cover angle. Hover a card to play a low-resolution preview in map colours. **Play all visible previews** animates the visible cards. The local catalogue in `blockreels/library/index.json` keeps this information separate from recording filenames so existing routes can still find them.

Drag a boundary between two keys to redistribute their ticks. The loop length stays fixed and one Undo restores the old timing. **Hold** displays the current frame for its whole interval. The other interpolation modes change the instant the preview switches to the next block arrangement.

With Offscreen installed, select **Open timeline in Offscreen** on a loaded clip to edit it in a separate window. Press Esc there or **Return timeline** in the panel to continue in the same session. Use **Save copy** to write the changes to disk.

### Animate a frame

On the time strip, drag to select a range. **G** moves the selected keys in time. **S** changes the spacing around the playhead. Move toward the playhead to shorten intervals. The first key and the end of the loop stay fixed. **Enter** confirms and **Esc** cancels.

To change the model, place the pointer outside the strip, over the focused panel or standalone preview. Leave any text input first. Press **G** to move, **R** to rotate or **S** to scale the whole frame. Choose **X**, **Y** or **Z**, then move the mouse horizontally. **Enter** confirms and **Esc** cancels. Editing between two keys inserts a key at the playhead. Undo removes the edit and its new key together. In the standalone preview, use **I** to insert a key, drag with the middle button to orbit, hold **Shift** to pan, scroll to zoom and press **Home** to reset the view.

**Hold** keeps the starting pose. **Linear** and the easing options interpolate the pose. Changes to block types remain discrete. Transforms appear in the local preview and on visual routes. Distant Horizons approximates the transformed shape with coloured boxes. Use matching versions for shared routes with transforms. Physical playback stays in the original box.

In Dimensium, **Record changes** watches the same selection while the panel is visible. It samples at most once per client world tick and adds a key when block IDs or metadata change. The clip can contain up to 64 frames. Press **Stop recording** and save a copy. Changes between samples or confined to tile data are skipped.

In Dimensium, click the film icon in Tools and expand **Frames**. Drag a row to reorder frames without changing the time slots. Double-click its name and press **Enter** to rename it. The row buttons move, duplicate and delete frames. To change just part of a frame, pause, select blocks in its original box and choose **Update selection** or **Remove selection**. Editing between two keys creates a new key. Undo restores the previous frame and its timing. These edits leave the world untouched.

In the standalone library, hover over a thumbnail to play it. In the preview, press **F** to switch between orbit and flight. Use **WASD** to fly, **Space/C** to rise and descend, **Ctrl** for speed and **Home** to centre the view. Return to orbit before using **S** to scale the model.

### Animate individual parts

Pause playback. In Dimensium, select cells inside the original frame box, enter a part name and click **Add part**. In the standalone timeline, press **P**, enter a name and two inclusive XYZ corners in local block coordinates, then click **Add**. For example, `0 0 0 1 2 0` selects a two-block-wide door panel three blocks tall. Each cell can belong to one part. Ungrouping removes the track and keeps the blocks.

Select the target track, seek to a tick and use **G**, **R** or **S** over the preview. Press **Enter** to apply or **Esc** to cancel. **I** inserts a key at the current pose. A part starts with a linear key at tick zero. Its pivot is the centre of its original cell bounds. Choose **Whole model** to move every part together. Each part loops independently on the shared clock. Shortening the loop hides keys beyond the end until the duration is extended again.

Use the coloured key strip to seek. In Dimensium you can edit the tick, change interpolation or remove a key. In the standalone parts view, use **<** and **>** to change the target and **Blend** to change the outgoing interpolation of a selected key. The limit is 32 parts and 256 keys per part. Save a copy to preserve all tracks. Use matching versions for visual routes. Physical world placement still uses the original block grid.

## Share recordings

In Dimensium, expand **Manage recordings**. Click names to select several files and use **ZIP** to create an `animations-pack-*.zip` archive in `blockreel/exports`. Right-click an entry for **Make copy** or **PNG**. Copies get a numbered suffix.

PNG creates a portable `.branim.png` in the same export directory. File managers show an isometric view of the first frame using block map colors. The original frames are stored inside the PNG. Send the original file, since image editors and chat image compression can strip the recording. To open it, place it in `blockreels` and refresh the library. Choose **Save copy** to create a JSON file for commands and routes.

## Record two frames

Build a 3 × 2 × 1 pattern at the minimum corner (10, 70, 10). Capture it with a duration of 20 ticks.

```
/blockreel capture lights 10 70 10 3 2 1 20
```

Change the pattern in the same box. Repeat the command with a duration of 10 ticks to append another frame.

```
/blockreel capture lights 10 70 10 3 2 1 10
```

Each frame stores all cells, including air. You can use glass, static opaque building cubes from Minecraft or other mods, and supported ProjectRed lamps. A lamp keeps its colour and inversion and reads power at the destination. Moving previews use coloured glass for lamps. Other tile entities, falling blocks and many reactive blocks are rejected. Each side is limited to 64 blocks and the volume to 4,096 cells. One recording holds up to 64 frames of 1–1,728,000 ticks each.

## Arrange and play

Frame numbers start at 1. This example creates a new recording with different durations and starts it in an empty 3 × 2 × 1 area at (30, 70, 10).

```
/blockreel timeline blink lights 1:15 2:5 1:10 2:5
/blockreel play blink street 30 70 10
/blockreel list
```

The optional arguments after the coordinates are a tick offset, reverse playback and pulse mode. Use an integer or a range such as `0:19` for the offset. Use `true` or `false` for each switch. Pulse mode waits on the first frame and starts one cycle on a rising redstone signal. By default a new instance watches the boundary of the box. Existing saves without a trigger keep the old minimum corner.

To select one trigger, append its three local coordinates relative to the minimum corner. For example, `/blockreel play blink signal 40 70 10 0 false true 2 0 0` watches (42, 70, 10).

Playback skips unloaded areas and areas outside the server view distance of all players. A loop uses elapsed world ticks to find its current frame on return. Instances cannot overlap. Each dimension supports up to 16 instances.

## Saved visual routes

Use `/reel point` at two or more positions. Open `/reel route`, enter a new route name and list up to eight local recordings under **Models**. Separate names with commas. The seed determines which recording each copy uses. **At feet** fills the coordinate fields. Press **Add** to insert a point or **Set point** to replace the selected point. **Play** previews the current route. **Save copy** writes a new file under `blockreels/routes`. Existing files are protected.

Use `/reel route street` to edit the saved route or `/reel run street` to start it locally. An optional second argument to **run** sets an absolute total world tick. A local preview reads its own recordings. Routes draw visual models only. They never place blocks.

## Share a visual route

Install the same Block Reel build on the server and participating clients. Place the route file in the server's `blockreels/routes` directory and the referenced recordings in `blockreels`. With operator permission level 2 run `/blockreel route street` to start `street.json` in the current dimension.

Each dimension stores up to eight named routes with independent starting ticks. Starting the same name again restarts just that route. The server sends the routes and models to participating clients in that dimension, including players who join later. Clients do not need local copies. The combined transfer limit is 8 MiB with up to 24,000 bytes sent per player per tick. Clients keep the received data in memory. Keep the files on the server for restarts.

Use `/blockreel list` to see the active routes and `/blockreel unroute street` to stop sharing just `street`. Running `/blockreel unroute` without a name stops all shared routes in the current dimension. The client command `/reel stop` stops a local preview only.

With [Distant Horizons 3.5.0 for Forge 1.7.10](https://modrinth.com/mod/distanthorizons/version/BK6dHniJ) on the client, distant moving models can use the custom render API. Each distant model uses up to 64 coloured boxes. Keyframed rotation and scale affect their bounds, and the route heading snaps to the nearest cardinal direction. The regular preview takes over at close range. The integration leaves stored terrain data unchanged. Block Reel also runs without Distant Horizons.

## Finish

- `/blockreel remove street` clears the current frame and unregisters the instance if the area still matches.
- `/blockreel stop street` unregisters the instance **and leaves the current blocks in place**. Remove the instance directly if you want to clear it.

Recordings live in `blockreels/<name>.json` in the server directory. Instances are saved with the world.

## Local timeline and motion preview

The client reads `blockreels/<name>.json` in the game directory. Copy a recording there if it was captured on another computer. These tools keep recordings local.

1. Use `/reel edit lights` to open the timeline. Select a frame, enter a duration in ticks or use the step buttons. Move frames earlier or later, duplicate or delete them. Enter a new recording name and choose **Save copy**.
2. Stand at a point on the desired path and run `/reel point`. Move and repeat for each point. Use between 2 and 128 points. Use `/reel back` to remove the last point.
3. Use `/reel path lights 240` to preview a closed curve with a 240-tick lap. Use `/reel path lights,blink 240 4 17` for four copies chosen from two local recordings with seed 17. A path accepts up to eight names and 32 copies.
4. Use `/reel stop` to end the preview or `/reel clear` to also discard the path points.

Only you can see your local preview. Other players with Block Reel can see shared routes in the same dimension. The moving models have no collision and leave the world unchanged. Physical playback with `/blockreel play` stays in a fixed box.
