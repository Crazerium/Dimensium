---
layout: docs
title: Block Reel
---

Block Reel is a separate, optional Forge 1.7.10 mod. Use the runtime `blockreel-<version>.jar` on a test server or in single player. It runs without Dimensium. The server commands under `/blockreel` require permission level 2. Install the same JAR on the client to use the local `/reel` tools.

**Playback places real blocks.** Start in a disposable world, in an empty box away from players and machinery. The entire playback area must be loaded. A changed block stops playback when the next frame is applied. The mod will not clear a mismatched area.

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

With [Distant Horizons 3.5.0 for Forge 1.7.10](https://modrinth.com/mod/distanthorizons/version/BK6dHniJ) on the client, distant moving models can use the custom render API. Each distant model uses up to 64 coloured boxes and the nearest cardinal heading. The regular preview takes over at close range. The integration leaves stored terrain data unchanged. Block Reel also runs without Distant Horizons.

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
