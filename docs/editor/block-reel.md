---
layout: docs
title: Block Reel
---

Block Reel is a separate, optional Forge 1.7.10 mod. Use the runtime `blockreel-<version>.jar` on a test server or in single player. It runs without Dimensium. The commands require permission level 2.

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

Each frame stores all cells, including air. Use static vanilla building cubes or glass. Tile entities, falling blocks and several reactive blocks are rejected. Each side is limited to 64 blocks and the volume to 4,096 cells. One recording holds up to 64 frames of 1–1,728,000 ticks each.

## Arrange and play

Frame numbers start at 1. This example creates a new recording with different durations and starts it in an empty 3 × 2 × 1 area at (30, 70, 10).

```
/blockreel timeline blink lights 1:15 2:5 1:10 2:5
/blockreel play blink street 30 70 10
/blockreel list
```

The optional arguments after the coordinates are a tick offset, reverse playback and pulse mode. Use an integer or a range such as `0:19` for the offset. Use `true` or `false` for each switch. Pulse mode waits on the first frame and starts one cycle on a rising redstone signal at the minimum corner.

Playback skips unloaded areas and areas outside the server view distance of all players. A loop uses elapsed world ticks to find its current frame on return. Instances cannot overlap. Each dimension supports up to 16 instances.

## Finish

- `/blockreel remove street` clears the current frame and unregisters the instance if the area still matches.
- `/blockreel stop street` unregisters the instance **and leaves the current blocks in place**. Remove the instance directly if you want to clear it.

Recordings live in `blockreels/<name>.json` in the server directory. Instances are saved with the world. The current version has a command timeline and fixed playback boxes. It has no visual timeline or moving vehicle paths.
