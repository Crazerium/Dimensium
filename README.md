<h1 align="center">
  <img src="src/main/resources/pack.png" width="80" height="80" alt=""><br>
  Dimensium
</h1>

<p align="center">
  In-game world editing for <strong>Minecraft 1.7.10</strong> and <strong>GT New Horizons</strong>
</p>

<p align="center">
  <a href="https://github.com/Crazerium/Dimensium/releases/tag/rolling"><strong>Download</strong></a> ·
  <a href="docs/editor/navigation.md">Controls</a> ·
  <a href="docs/editor/fork-updates.md">What's new</a> ·
  <a href="https://github.com/Crazerium/Dimensium/issues">Report an issue</a>
</p>

Dimensium lets you build from a free camera. Select a factory wall, turn it into a reusable blueprint, then preview copies along a path or stack them into a tower. You can rotate, scale and reposition each preview before changing the world.

## About this fork

[Crazerium](https://github.com/Crazerium) maintains this fork independently to continue development of [TheHighcruw's original Dimensium](https://github.com/thehighcruw/Dimensium), a building mod inspired by [Axiom](https://modrinth.com/mod/axiom).

Development happens in spare time. Player reports and feature requests guide the work, with a focus on GTNH compatibility, editing large builds and preserving data on modded blocks. Please use [this fork's issue tracker](https://github.com/Crazerium/Dimensium/issues) for feedback on these builds.

> [!WARNING]
> **Dimensium is in alpha.** Try it in a Creative test world first and back up any world you care about. One edit can change thousands of blocks. Undo cannot recover every change made by other mods.

## Install

1. Open the [rolling release](https://github.com/Crazerium/Dimensium/releases/tag/rolling). Under **Assets**, download **`dimensium-<version>.jar`**.
2. Put the JAR in your instance's `mods/` folder. Remove any older copy of Dimensium, including the original mod. For multiplayer, install the same version on the server and each editing client.
3. Launch Minecraft, enter a world in **Creative mode** and press **Right Shift** to open the editor. Press it again to return to the player.

| Runtime dependency | Version used by this fork |
| --- | --- |
| Minecraft Forge | 1.7.10, build 10.13.4.1614 |
| [GTNHLib](https://github.com/GTNewHorizons/GTNHLib) | 0.11.35 |
| [NotEnoughItems, GTNH fork](https://github.com/GTNewHorizons/NotEnoughItems) | 2.8.118-GTNH |

GTNH includes GTNHLib and NEI. Keep the versions supplied by your pack.

The release also includes `blockreel-<version>.jar`, an optional [standalone mod for recording and playing back block animations](docs/editor/block-reel.md). You can use either mod on its own. Files ending in `-dev.jar` are for mod development only.

## Try your first edit

1. Choose [Box Select](docs/tools/selecting/box.md). Hold the right mouse button and drag from one corner of a small build to the opposite corner.
2. Press **Ctrl+C** to copy. Aim at a block face and press **Ctrl+V** to preview the copy.
3. Drag the arrows to move the preview or the rings to rotate it. Press **Enter** to place it or **Esc** to cancel.

While the preview is open, **Ctrl+Z** undoes a preview change. After placement, **Ctrl+Z** undoes the world edit. Use **Ctrl+Shift+Z** or **Ctrl+Y** to redo.

## Editor guide

| Task | Tools and guides |
| --- | --- |
| Navigate a build | [Freecam](docs/editor/freecam.md), Blender-style orbit and pan, orthographic views and [camera shortcuts](docs/editor/navigation.md) |
| Edit a region | [Selections](docs/tools/selecting/index.md), [masks](docs/tools/masks.md), [clipboard transforms](docs/editor/clipboard.md) and [history](docs/editor/history.md) |
| Build repeated structures | Save [blueprints](docs/editor/blueprints.md) with tags and thumbnails, scatter them with [Stamp](docs/tools/creating/stamp.md) or place them along a [Path](docs/tools/creating/path.md) |
| Shape and paint terrain | [Sculpt and create shapes](docs/tools/creating/index.md), [smooth or raise terrain](docs/tools/manipulating/index.md), then [paint](docs/tools/painting/index.md) with [saved palettes](docs/editor/palette.md) |
| Generate structures | Connect generators, filters and block palettes in the [Pipeline Editor](docs/pipeline/index.md) |
| Export a build | Export a selection as OBJ for Blender or prepare a MiEx resource pack. See the [fork updates](docs/editor/fork-updates.md) for supported formats and limitations. |

### Working with modded blocks

Dimensium can copy data for supported blocks from mods such as LittleTiles, ArchitectureCraft, GregTech and OpenSecurity. Support varies by block, operation and server permissions. A machine's appearance in the preview does not guarantee that its inventory or network state will transfer.

If Paste reports missing blocks or data, open **Clipboard → Details by block, relative XYZ**. Review the affected positions, choose replacements or cancel the paste. Only enable partial placement if you are comfortable with the listed omissions and resets.

## Reporting bugs

When you [open an issue](https://github.com/Crazerium/Dimensium/issues/new), please include

- Your Dimensium version, modpack build and whether you were in single player or on a server.
- Steps to reproduce the problem, what you expected and what happened.
- A crash report for crashes, a short clip for rendering issues or a small example blueprint for paste problems.

## Building from source

Clone the repository with its full Git history. CI runs Gradle on JDK 25 and compiles with an Azul Zulu JDK 8 toolchain. On Windows, use `.\gradlew.bat` in place of `./gradlew`.

```bash
./gradlew test       # Run the unit tests
./gradlew runClient  # Start a development client
./gradlew build      # Check the project and build the JARs in build/libs/
```

The [CI workflow](https://github.com/Crazerium/Dimensium/actions/workflows/ci.yml) updates the rolling release after a successful build of the current `main` commit. Each new first-parent commit increments the minor version. Rebuilding the same commit keeps its version. CI retains earlier build artifacts for 30 days.

## License

[MIT](LICENSE) · Original work by TheHighcruw.
