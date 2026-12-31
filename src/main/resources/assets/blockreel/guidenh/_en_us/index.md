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

## Share recordings

In Dimensium, select recordings under **Manage recordings** and click **ZIP**. Right-click a recording to duplicate it or create a portable PNG. Find exports in `blockreel/exports`. The PNG shows a first-frame preview in map colors. Copy the original `.branim.png` file into `blockreels` and refresh the library to open it. Re-encoding the image can remove the animation data.

## Visual routes

Run `/reel point` at two or more locations. Open `/reel route`, enter a route name and select recordings by name under **Models**. Use **Play** to preview, **Save copy** to save and `/reel stop` to stop the preview.
