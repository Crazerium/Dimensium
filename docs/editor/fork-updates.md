---
layout: docs
title: Fork updates
---

## Version guide

| Version | Highlights |
|---|---|
| 0.1.0 | Editor focus recovery, configurable Escape and camera controls, paste previews, blueprint tags, key bindings, stacking and reusable palettes. Two builds are published. Install only the runtime JAR to play. |
| 0.2.0 | Selection history, 3D stacking and tool improvements. The build derives the minor version from the commit history. |
| 0.3.0 | The documentation workflow skips deployment when Pages is disabled. |
| 0.4.0 | Release downloads include the mod version in the filename. |
| 0.5.0 | World edit checks, block compatibility, transforms and camera controls. |
| 0.6.0 | Server snapshots for special blocks and complete LittleTiles structures. |
| 0.7.0 | Gizmo controls, brush workflows, stacking and tool history. |
| 0.8.0 | Image import, palette, history, selection and transform improvements. |
| 0.9.0 | Weighted Fill and Replace, palette merging, adjustable boxes, source masks for Stack, numeric transforms, protractor and named measurements. |
| 0.10.0 | Special block previews, remote reads, expanded libraries, new selection controls, model import and OBJ export. |
| 0.11.0 | Large heightmaps, experimental tile NBT capture, tile palettes, blueprint drops and a local Block Reel timeline. |
| 0.12.0 | Sparse remote reads, approximate microblock rotation, editable measurements, custom pivots, RGB libraries, textured models and Block Reel routes. |
| 0.13.0 | Linked microblock rotations, machine snapshots, corner and edge deformation, MiEx export and shared Block Reel routes. |
| 0.14.0 | GregTech multiblock alignment, ME network snapshots, LittleTiles cutouts and collision shapes in exports. |
| 0.15.0 | AE2 P2P and wireless links, owner checks, larger tile archives, LittleTiles mesh previews, local GLB textures and MiEx biome mapping. |
| 0.16.0 | Arbitrary turns for clipped LittleTiles geometry and guarded moves of active AE2 crafting CPUs. |
| 0.17.0 | Stamp and Path snapshots, pipeline materials, per-copy links, mirrored tiles, remote Stack, heightmap palettes and faster dense previews. |
| 0.18.0 | Native angled LittleTiles parts, configurable NBT directions, ProjectRed pipes and lights, additional GT and AE2 devices and remote Stack mask sampling. |
| 0.19.0 | Destination masks beyond view distance, Move and box controls, single stamps, blueprint pack selection, signed clipboard retries and mask drag-and-drop. |
| 0.20.0 | Persistent inventory links for tile materials, snapshot recovery, improved LittleTiles placement, ArchitectureCraft geometry and multiple Block Reel routes. |
| 0.21.0 | LiquidLogged startup compatibility. |
| 0.22.0 | Viewport alignment, ArchitectureCraft previews, paste recovery, PNG blueprints and textured OBJ export. |
| 0.23.0 | Partial Copy and fixture recovery, section-based previews, part inspection and streaming OBJ export. |
| 0.24.0 | Partial Cut and Move, destination protection, background Paste transforms and additional OBJ geometry. |
| 0.25.0 | Placement recovery, manual substitutions, distant preview simplification and larger textured exports. |
| 0.26.0 | Selection-only transforms, partial copy shortcuts, multi-view blueprints, Path and Stamp variants and textured MiEx exports. |
| 0.27.0 | Special block settings, bulk gap replacement, diagonal Stack, scaled stamps and additional model export options. |
| 0.28.0 | Chunk NBT limits, force mode permissions, spacing for transformed stamps and improved part previews and export. |
| 0.29.0 | Existing chunk data checks, blueprint repair, Path flips, framed wire previews and cross-block LittleTiles face removal. |
| 0.30.0 | Same-chunk moves, Anvil size checks, per-copy conflicts in Stamp and Path, special blocks and export improvements. |
| 0.31.0 | Accurate gap counts after delayed server replies and paired OpenSecurity doors in partial placements. |
| 0.32.0 | Camera fog and field of view adjustments at water boundaries. |
| 0.33.0 | Updated fork overview, installation and support instructions. |
| 0.34.0 | Editor input, blueprint and palette fixes, orthographic controls, lasso depth and OBJ export. |
| 0.35.0 | Selection transforms, special block models, water transitions, image and text tools, editor themes and a Block Reel timeline. |
| 0.36.0 | Visual motion keys, selection recording, local scene view and improved OBJ geometry. |
| 0.37.0 | OBJ surface clipping, Block Reel frame editing and detachable panels. |
| 0.38.0 | Independent Block Reel tracks, a second world camera and redstone simulation for Blender. |

## Editor and export updates

- **Save repaired copy** can refresh complete groups of blocks inside an existing blueprint. Keep a copy of the original build until you have checked the repaired file.
- **Modify** respects **Force plain edits and allow partial copies and placements**. Translate Copies, Revolve and Twist stop if a destination would overwrite a skipped source. Change the offset or angle before trying again.
- OpenSecurity readers with directional metadata turn with the build. MagReader and RFIDReader retain their feedback states. GregTech pipe support includes TecTech block data, BEC block, block laser and laser mirror pipes. Server permissions and checks for sensitive data still apply.
- On a trusted unknown tile, a server operator can define `tileDirectionFields=example:panel=axis@vector|ports@mask|colors@sides`. The vector is a three-element integer array. The mask uses the six low bits in Forge direction order. The sides field is a six-element byte or integer array. Each rule must match the field type. These settings grant no permissions.
- Forge Microblocks can use custom item textures in previews. Connected glass can join across several matching pieces or a cut surface. Optimised OBJ export also checks coverage against opaque multipart neighbours.
- OBJ stores transparency in each colour PNG, including AE2 overlays. Sign lettering uses a separate transparent layer on the front of the shared board. MiEx writes available texture frames and timing into the resource pack. Oversized or incompatible animations keep the first frame. See `fallbackFaces` in `variants.json` for missing textures.

- In **Settings → General**, turn off **Show warnings at the bottom of the viewport** to use the status bar. You can pin warnings and adjust the duration of temporary messages separately.
- **Clipboard → Details** explains missing blocks, linked parts, rejected data and default settings. To [repair an old blueprint](blueprints.md#repair-from-the-original-build), copy the original area, select the file and choose **Save repaired copy**.
- Move keeps the original block models visible while the selection is at rest. Measurements follow rotated selection edges and the current scale in local or world axes.
- MiEx saves the world and its resource pack ZIP without a second set of loose texture files. Enable **Also export OBJ and textures with MiEx** in **Settings → General** to include the Blender files.
- OBJ reuses equivalent tinted textures. The Blender script connects the PNG alpha output when the importer linked the colour output instead. It preserves custom masks.

## Changes in 0.38.0

- Animate a selection as a part in [Block Reel](block-reel.md). Each part has its own keys, pivot and interpolation. The whole model transform applies to all parts. The standalone timeline opens its parts panel with **P**.
- With Offscreen installed, choose **Window → Panels → Second world view** for an independent perspective on the loaded client world. Drag to look, move with **WASD** and **Space/C**, hold **Ctrl** to go faster and scroll to adjust speed. **Home** copies the main camera, **H** toggles hints and **Esc** closes the window. This runs an extra world render including entities. The selection view remains available for lighter previews.
- In OBJ export settings, enable **Simulate vanilla redstone in Blender**. Include the wiring, power sources and supporting blocks in the selection. Run the exported `import_selection.py` in Blender. The script simulates dust, torches, repeaters, comparators and lamps on a 20-tick clock. No extra world ticks are run in Minecraft.
- With zero recording ticks, simulation starts from the selected state for a 200-tick loop. A positive recording duration also samples input changes. In `circuit.json`, edit a source's `events` as pairs of tick and power level, for example `[[5,15],[30,0]]`. Run `animate.py` again to update the animation. Set `enabled` to false to prefer recorded tracks. The graph is limited to 4096 nodes including supports, with up to 512 sampled input sources. It models common vanilla circuits, excluding mod-specific logic, inventory comparators, torch burnout and exact server update ordering.

## Changes in 0.37.0

- **Selection to Model** trims partially hidden triangles while preserving texture coordinates. Metallic materials include a normal map derived from the texture. Record effects can capture redstone lamps, torches, repeaters, comparators, mufflers and smokers. The recording samples visible changes in the client world.
- For a packed Blender project, run `blender --background --factory-startup --python save_selection.py` in the export directory. It requires Blender and stops if `selection.blend` exists. Run `animate.py` again after reopening the project to restore playback handlers.
- In **Block Reel**, use the film button to rename and reorder frames or update a selection within a paused frame. Press **F** in the standalone preview to fly. See [Block Reel](block-reel.md) for controls.
- With **Offscreen** installed, move Tools, Tool Options, Selection, Operations, Clipboard, History, Palette or Palette Editor into a native window via **Window → Detached panels**. Drag a panel title to the window edge to switch windows, or press **Esc** in the detached panel to bring it back.
- Under **Settings**, use the theme guide for panel filenames and colour keys. An optional PNG background can cover one panel or all supported panels. Shortcut switching requires one unambiguous binding. Automatic world edits require an additional opt-in.
- In single-player, trusted machine copying can whitelist the installed GregTech debug power generator. On a server, the operator must allow the exact machine ID. Keep a backup and check that the original capture contains the generator settings.

## Changes in 0.36.0

- In **Block Reel**, record changes to a fixed selection or key the position, rotation and scale of the whole frame. Use **G**, **R** or **S** in the focused panel. Over the time strip, **G** moves keys and **S** scales the intervals around the playhead. The editor shows named undo steps while the panel has focus. Visual transforms leave physical playback in its original box.
- With Offscreen installed, open **Window → Panels → Selection view** and press **V** to inspect a 20 × 20 × 20 area of loaded blocks. Press **Home** to centre it on the selection or the targeted point. **WASD** steps along the world axes, **Space/C** moves up or down and **Shift** increases the step. Press **V** again to return to the selection. The view refreshes in batches and does not show entities.
- Optimised OBJ export trims partially hidden rectangular faces and removes covered triangles on opposing opaque surfaces. Supported Malisis trapdoors use their current opening position.

## Changes in 0.35.0

- Rotate and resize a selection in Edit or Move. Stack can follow a tilted direction, with a separate option to rotate the copies. Use world axes for scaling a rotated Move or Paste preview. A world mirror also transforms supported tile orientations.
- The free camera uses a consistent eye position for a rendered frame, including water transitions. Move masks account for Angelica's world slice. Preview rendering leaves the global ambient occlusion setting alone.
- OBJ export captures more modded geometry, including ArchitectureCraft surface coordinates, Ender IO lights and the Galacticraft dish. AE2 cable and controller layers retain separate surfaces. Animated tile renderers can still differ from their in-game appearance. Run the exported Blender script to apply alpha connections, nearest texture sampling and metallic presets.
- Image to Blocks can pack colored LittleTiles at 1, 2, 4, 8 or 16 pixels per block. Text to Blocks accepts a palette or a fixed block, shows a sample and returns to settings when the preview is cancelled.
- In Settings → General, open the themes folder. Each theme can contain PNG tool icons and a `theme.properties` file with `accent`, `background` and `text` set to six-digit RGB values. Reload themes to see the result.
- With the matching optional Block Reel JAR, use Window → Panels → Block Reel to capture selections, edit frames and preview an animation. See [Block Reel](/editor/block-reel).

- ArchitectureCraft shapes with two materials can retain the secondary texture and metadata. OBJ faces in one block share positions across material boundaries and keep separate UV coordinates.
- In Settings → Tools → Selection to Model, adjust coil emission, enable glass transmission or use **Record effects (ticks)**. A value of 1–600 delays completion while the client samples up to 512 vanilla redstone lamps and 128 supported Railcraft smokers or GregTech mufflers. The Blender script loops observed state changes and adds stylised smoke. It cannot simulate circuitry or recover changes between samples. Leave this at 0 for normal export.
- Text to Blocks updates the world preview as you type for designs up to 16,384 cells. Larger designs keep the image sample until placement.
- With the optional Offscreen mod, choose Window → Panels → Selection view for a second angle on up to 8,192 selected cells or a Paste, Move, Shape or Stack preview. Left-drag to orbit, middle-drag to pan, scroll to zoom and right-click to reset and re-read the selection. Esc closes this view. It shows the selected model without the surrounding world.

- Stamp keeps the last 32 settings changes, including seed, spacing, flips, transforms and per-blueprint weights. Undoing a placement restores its preview and settings history. Undo and Redo traverse that local history before moving on to world edits.
- Shortcut switching has a second opt-in for Fill, Replace, Type Replace, Autoshade and Colour Field. Enabling it allows a shortcut to apply the sole open operation to the world. The next operation opens after the server accepts the entire batch. Keep this off to apply these edits manually.

## Changes in 0.34.0

- Fix an ImGui modifier mismatch when releasing Ctrl, Shift or Alt. The blueprint shelf now resolves the library folder before opening Edit Tags. It also shares sorting with the browser. Tab completes a tag and adds a comma.
- When editing a blueprint preview, rotate the camera and save to replace its cover. Adding or removing frames keeps the explicit frame order. Recent palette entries now retain block NBT on disk.
- Ctrl+Shift+Delete requests Force Delete. This can discard block data. Ctrl+Shift+X still cuts available blocks. Server permissions and backup checks still apply.
- In Blender navigation, Numpad 5 toggles projection. The wheel zooms in orthographic view. Change the default 90 degree step to 15 degrees in Settings > Navigation > Numpad views. This section also contains clipping and orbit options.
- Move and Paste retain the textured model in outline mode. Lasso includes non-solid blocks by default and counts the surface as layer one. X or Delete removes the selected 3D point or the last point. Ctrl+X, Ctrl+Delete and the Clear shortcut clear the draft.
- Turn off Insert after selected point to extend a path backwards from the selected point. Stamp and Path can display thumbnails beside library entries. The thumbnail setting is shared between the tools.
- Open World visibility from the viewport tab bar. Translation arrows face the camera by default. Corner and face handles keep their explicit directions.
- OBJ export shares face vertices within a block and keeps UVs independent. Disable optimisation to export separate block objects. Pick metal blocks in the model export settings. The list is saved with registry names and metadata. MTL files set metallic to 1 and roughness to 0.5 for these materials.
- Run the exported `import_selection.py` in Blender to import the model with nearest-neighbour texture filtering and alpha. For a model already imported from the same folder, run `animate.py` instead. The MiEx ZIP uses the export folder's suffix. When exporting both formats, keep the separate textures folder for OBJ.

## Changes in 0.32.0

- The editor uses the camera position for fog colour, fog density and field of view. Turning at a water and glass boundary no longer makes these checks sample different sides of the same surface.
- Minecraft still handles flowing water levels and the normal player camera. The editor's fog toggle remains available under **Window → World visibility**.

## Changes in 0.31.0

- Paste now reports new gaps even when you already replaced other blocks of the same material. Filling the remaining gaps keeps your earlier replacements. Removing replacements restores all gaps in that group.
- Partial copies and placements keep both halves of an OpenSecurity door together. If a mask excludes one half, the other half is skipped in that copy. Independent blocks and complete copies remain eligible.
- Switching partial placement on or off refreshes the masked preview immediately, even if you leave the cursor in place.

## Changes in 0.30.0

### Moving blocks with saved data

- Move counts each vacated tile once in its original chunk. A move that temporarily exceeds the tile budget runs the affected tile changes together and checks the result before accepting the group. The existing per-edit input limit and the configurable uncompressed tile limit still apply.
- For tile writes on Anvil servers, the editor allows space for terrain, entities, scheduled ticks and extra Forge data seen at load or save. Dense chunks are checked with the Anvil serializer and zlib, with 32 KiB reserved below the region storage limit. A failed check stops the write and uses the existing rollback path. Other storage formats keep the raw tile budget. Changes by mods after the check can still grow a chunk.
- In Stamp and Path, two saved blocks landing in one cell now skip that copy and report how many were skipped. The scan limit still applies. A retry notice after the server requests missing tile data now respects sticky warnings.
- OpenSecurity doors must be complete, upright, unlocked and unowned. Rotation and reflection preserve facing and hinge. The editor rejects either half alone. Passwords and owners stay protected.
- With explicit operator permission for an exact GregTech pipe ID, supported data, beam, laser and conveyor pipes can retain their covers. Rotating covers also handles legacy six-side arrays. Active network state is recalculated.

### Previews and export

- ProjectRed jacketed wire previews use the installed wire and jacket geometry when available. Forge Multipart and LittleTiles can use neighbouring matching materials for connected textures. Light from a multipart lamp is assigned to the emitting part when its geometry can be identified.
- Texture capture can read generated sprites from the live atlas when frame data and PNG resources are unavailable. MiEx can recover missing faces from individual rendered parts. In `variants.json`, `fallbackFaces` counts faces still using a colour because no texture could be recovered.
- Optimised OBJ export removes matching, opposite opaque triangles and fully backed flat surfaces of complex LittleTiles cutouts. A partial overlap or a sloping face alone does not establish full coverage.

## Changes in 0.29.0

Install the same version on client and server to see the location of an NBT failure after a rollback.

### Copy, placement and safety

- Force mode defaults Paste, Path and Stamp to partial placement. You can turn omissions off in the active tool. Ordinary creative edits work without operator permission. A forced replacement still needs a creative operator and a successful server backup. A protected source stays in place.
- The server setting `editChunkNbtKiB` defaults to 4096 KiB of uncompressed tile data per destination chunk. Existing tiles and repeated copies count towards the limit. Replacing a tile credits its previous size once. A separate 96 MiB limit applies to incoming tile data per edit. Neither limit measures the entire compressed save, entities or changes made later by other mods.
- Terrain with tile templates can read existing destination chunks during the check. Cancel before the write phase to leave the terrain unchanged. The server also checks the actual size of restored tiles, including fields added by the mod during placement.
- When every block in a blueprint is unavailable, open **Clipboard → Details** and select a replacement for one group or all groups. The previous clipboard stays available. Replacements keep your partial placement setting. Missing settings from a blueprint without tile data can only be recovered from an original source.
- Empty, unlocked OpenSecurity door controllers without an owner can be copied. Additional supported GregTech pipes include beamline, laser, data and factory pipes. Activity is recalculated by the device.
- For a tested decorative block, enable `extraDecorations`, list its exact registry name in `extraTileBlocks` and configure `extraVisualFields` on both sides. For example, `example:panel=finish|trim` adds those two field names only for that panel. The size, depth and protected-field checks still apply.
- Empty, powered-down and disarmed OpenSecurity turrets can retain their pose. Protected devices and network identities remain restricted. Pipe covers and contents require an exact trusted GregTech machine rule and a creative operator. Restored covers are checked by side and contents, independent of list order.

### Tools and exports

- Path has per-axis random flips with undo and redo. Stamp position ranges run from zero to the brush radius, subject to the configured limit. At spacing of one object size or more, Stamp skips an overlapping instance as a whole. A smaller spacing allows ordinary blocks to overlap while protecting saved tiles.
- In a Both mask, a mandatory NOT Air condition filters source blocks during Paste. Other conditions still apply to the destination. An explicit Destination mask always checks the world.
- In Stamp and Path, use Random orientation to suspend all range settings without losing their values. Stamp uses the transformed horizontal span and offset of each neighbor. Multi-blueprint paths retry a conflicting instance farther along the curve. A remaining segment too short for a whole instance stays clear.
- ArchitectureCraft palette shapes retain all 12 ID bits and all 24 discrete orientations. Blueprint frames share a resolution and a 16 MiB PNG budget.
- Previews use available Forge Multipart sprites, ProjectRed surface and framed wire models and Galacticraft arc lamp models with their installed textures. Optional renderer failures fall back to simplified geometry.
- Optimised OBJ removes fully covered faces of opaque rectangular LittleTiles parts within and across selected blocks. Mesh cuts, transparent parts and partly covered faces stay visible. Connected glass can use matching adjacent parts and Angelica's CTM lookup. MiEx can reuse textures from rendered faces and falls back to a colour swatch when no texture can be resolved.

## Changes in 0.27.0

Install matching client and server builds. Test old blueprints in a copy of the world before replacing a live structure.

### Special blocks and recovery

- Copy keeps keypad labels, event names and supported switch port settings. Network addresses are local to the original device. Devices with owners, passwords or stored cards are excluded from this portable format.
- GregTech pipes carry connections, input restrictions, recent input direction and sided redstone settings. Ordinary copies omit covers and contents. Full machine snapshots still require the server's trusted block list and operator privileges.
- Additional decorative tiles must be listed explicitly on both sides. Visual layers can contain up to four nested levels and 128 named fields. Unknown fields, excessive arrays and non-finite values reject the record.
- Clipboard → Details lets you fill remaining gaps using the selected material or revert the substitutions. Only the current preview changes. The original NBT cannot be inferred from a legacy block name.
- The force option attempts partial capture for Move and Stack as well as Copy and Cut. A skipped source stays in the world. Operators may replace unsupported decoration with plain blocks when the server can save a local undo record. Guarded edits, inventories and protected machines retain their checks.

### Tools

- In Stack, enable Custom direction and enter the displacement per copy in world blocks. A step of (6, 2, -3) repeats six blocks east, two up and three north. After transforming just the selection, click a local axis to calculate the step from its rotation. The preview rejects overlaps. Single layer uses the original axis controls.
- Enable Confirm freehand with Enter in Lasso to continue drawing after releasing the mouse. Undo and redo edit the pending points. Esc discards the draft.
- Stamp and Path sample the volume of each transformed block. A saved device is placed once per instance. Reduce scale or increase spacing if devices overlap. The default `maxStampBlocks` budget is 1,048,576 cells per operation.
- Turn off Group by folder in the blueprint browser to sort across folders. Settings → Tools → Blueprints contains the usage counter options. Use the arrow keys and Tab for name and tag completion.

### Export

- Settings → Tools → Selection to Model controls internal face removal and water opacity. The default water opacity multiplier is 0.65. Set it to 1 to use the original alpha values.
- In Blender, run the exported `import_selection.py` to import the OBJ, connect PNG alpha and animate textures. If you imported the OBJ yourself, use `animate.py` instead.
- The exporter uses live models for supported Arc Lamps and Tiny Potatoes when available. Garage door panels and signal heads use simplified geometry. Connections depend on the active block renderer and resource pack. Animated doors, blinking signals and custom shader effects are represented by a static pose.

## Changes in 0.26.0

### Copy and placement

- Use Ctrl+Shift+C or Ctrl+Shift+X to copy or cut the recoverable part of a selection. Unsupported blocks stay in place. Check the omission report before pasting. Ctrl+Enter accepts omissions for a single placement. Settings also offers a persistent option. The setting for approximate transforms is separate.
- Temporary Galacticraft bright air and FloodLights phantom light are skipped. The lamp recreates these cells. A blueprint without the original machine data cannot recover that data from the block name.
- OpenSecurity readers keep the event name, smokers keep the powered state and supported GregTech pipes keep connections and colour. A portable pipe copy excludes contents and covers. Test in a copy of the world before moving machines.
- In Move, enable **Transform selection only** to adjust the selected cells without changing the world. Enable measurements in Selection to see dimensions. During Paste, the transform controls also appear in Tool Options.
- Keypad views in Blender mode use orthographic projection. Turn by 15 degrees with 2, 4, 6 or 8, or hold Ctrl for 90 degrees. Scroll to leave automatic orthographic projection. A manually enabled orthographic camera keeps its regular zoom.
- Immediate preview updates can stall the client on large selections. Background preparation remains the default.

### Blueprints and brushes

- Drag the preview to rotate, scroll to zoom and add a view. Hover across a thumbnail to see the sequence. Right-click a blueprint to edit its frames. Frames share one resolution from 16 to 1024 pixels. Remove all frames to change resolution. The complete preview must fit within 16 MiB.
- Use the arrow keys and Tab for name completion. Duplicate names receive a numeric suffix. Sort by date, name, bounding volume or usage within each folder.
- Ctrl-click several blueprints and choose **Add selected blueprints** in Stamp or Path. Path spaces different variants according to their size. Random transformations have separate ranges per axis. Use the square cross section for rectangular paths.
- Usage counts are local. Each instance with surviving cells counts after the server accepts the operation. Settings can count each blueprint once per stroke or path instead.
- In convex Lasso, left-click a point's block to select the point and drag an arrow to reposition it. Right-click adds a point or replaces the selected point.

### Export

The diffuse PNG includes its alpha channel. After importing OBJ into Blender, run the exported `animate.py` to link alpha and play animated sprites. The MiEx resource pack is delivered as a ZIP. Custom tile renderers and resource-pack-specific connected textures may still differ from the game.

## Changes in 0.25.0

- See [Blueprints](/editor/blueprints) for missing block replacements, partial Stamp and Path placement, and automatic rollback.
- Large Paste and Move previews prepare geometry in the background, including the initial placement. Distant sections can appear simplified. Hover inspection still uses the original geometry. New copies can include AE2 cable boxes, ProjectRed parts and custom collision bounds rounded to sixteenths of a block.
- OBJ export captures more connected textures and render layers, arrays of model parts and Forge Wavefront meshes. Textures that exceed the memory budget use temporary disk space. Check free space before large exports. Individual images and animation lengths still have safety limits.
- A model with custom OpenGL transforms, dynamic textures or several possible poses can differ from its in-game appearance. The exporter uses available model data and falls back to simpler geometry or a marker when required.

## Changes in 0.24.0

- See [Blueprints](/editor/blueprints) for handling incomplete linked groups, moving only supported blocks and protecting machines during Paste.
- Large Paste rotations and resizes use a background worker. The previous geometry stays visible while the next result is prepared. Confirm waits for the latest calculation. Changing the transform cancels an outstanding confirmation.
- Move and Paste reuse unchanged render sections. Hover tests account for partial block bounds, neighboring stairs and panes, fences, GT pipe connections and supported multipart shapes. Cable materials and some multipart sizes are approximate.
- OBJ export reads additional Forge render passes and standard Minecraft model boxes where available. It skips hidden faces between selected opaque cubes. Procedural OpenGL effects, custom animation poses and ambiguous model textures can still use fallback geometry or materials.

## Changes in 0.23.0

- See [Blueprints](/editor/blueprints) for the partial Copy workflow and the list of recoverable fixtures. New copies keep lamp configuration without duplicating energy or transferring lighting coordinates.
- Moving a paste preview reuses sections when their relative geometry is unchanged. Large previews build visible sections over several frames. A destination mask also filters hover results. Point through openings in LittleTiles or ArchitectureCraft geometry to inspect the part behind them.
- Choose **Export selection to OBJ** for Blender. The exporter writes batches under `dimensium/exports`. Keep `selection.obj`, `selection.mtl` and `textures/` together. The 100,000-cell or part cap applies only to experimental MiEx export. Large OBJ files can require considerable disk space.
- After importing the OBJ, open the exported `animate.py` in Blender's Text Editor and run it to enable sprite animations. Run it again after reopening the file. The script uses the frame order and durations in `animations.json`. Static imports use the first frame. The files are included only when animations are present.
- OBJ includes available sprite colours, connected textures exposed by the active renderer, supported block quads, paintings, items and living models. Custom renderers can fall back to approximate geometry or colours. Unsupported entities get point markers and entries in `entities.json`. Player models, entity NBT, live networks and machine contents are excluded.

## Changes in 0.22.0

- Resize side panels while selecting blocks. The viewport crops the framebuffer once at native resolution. Hover a paste preview to inspect its block, metadata and coordinates. Large unmasked previews reuse cached geometry. A rejected paste keeps your pose and local undo history.
- Use **Shift+Delete** or **Shift+click Delete** for unsupported tiles such as aura nodes. Creative operators can enable **Always use forced Delete** in General settings. This option needs a server with the same feature. The fallback keeps an undo snapshot tied to the original position and session. Inventory, fluid and network protections still apply.
- Both blueprint grids resize with the available width. See [Blueprints](/editor/blueprints) for single-file PNG saves and partial paste. The browser shows the output path after ZIP export.
- Choose **Export selection to OBJ** and import `selection.obj` in Blender. Keep `selection.mtl` and `textures/` alongside it. The exporter saves available block sprites, including crossed plants, and uses a static frame for animations. Custom renderers may fall back to coloured geometry. The export contains selected blocks only.

## Changes in 0.20.0

- Pick a supported block, save it to a palette and use the palette's inventory action. The item keeps its native subtype and a local material reference across inventory synchronisation and restarts. Empty ArchitectureCraft sawbenches keep their page and selections. Copying one with contents requires the operator settings for full machine NBT.
- **Settings → Tools → Shared → Recover missing tile snapshots** is on by default. When a server no longer has a referenced snapshot, the editor can resend the available signed archive once. Review the preview and confirm again. Rejected permissions, changed source blocks and invalid data still stop the edit. Use **Reload tile data** for a manual clipboard retry.
- Move and Paste can reassign neighbouring cells when rotating a tight group of special blocks. Use **Ctrl+Enter** for an approximate turn or enable **Allow approximate special block transforms**. Linked parts still require distinct destinations. Fine LittleTiles cutouts use more samples per cell. Exact quarter turns retain the most detail.
- New ArchitectureCraft thumbnails and OBJ exports use native faces where available. MiEx approximates the same geometry with boxes. The base material supplies the colour.
- For supported ProjectRed machines, rotations now include orientation and connection masks. OpenSecurity alarms retain playback state. Add `[]` to a component of a configured path, as in `tileDirectionFields=example:panel=ports[]/side|front`, to rotate a field in each compound in a list.
- [Block Reel](block-reel.md) can share eight routes per dimension and optionally render distant moving models through Distant Horizons. Physical playback accepts additional static blocks and ProjectRed lamps.

## Changes in 0.19.0

- Press **G**, **R** or **S** while editing a box to commit it and start the transform. For distant blocks, wait for the capture to finish. A box one block thick has a handle on each face. Turn off **Continue moving after confirm** to return to Select after a successful Move. **Clear selection after moving** controls whether the result stays selected. Hiding the selection hides the Move preview. The handles remain interactive.
- For a Stack that repeats a filtered source into empty space, choose **Source Only**. With **Both**, the destination must also match. Destination masks and **Keep Existing** can query existing chunks beyond view distance. Press **Esc** to cancel a pending read. A remote mask can sample up to 4,194,304 positions in 4,096 chunks, including neighbors, with at most 33,554,432 lookups. A partial Move is rejected. Keep Existing also checks for air on the server before placement. If a location becomes occupied during a large edit, the server stops the batch. Undo can revert the portion already written.
- If clipboard tile references stop working, exit the paste preview and try **Clipboard → Reload tile data**. This sends the signed archive for validation again. The button requires a saved archive. If the server rejects it, check permissions and capture the complete structure again. Missing data cannot be recovered from a thumbnail.
- Use **Ctrl+click** or **Select blueprints for ZIP** to build a pack in either blueprint browser. Scroll the tags to narrow the results. Use the controls at the bottom to import or export. You can also paste or drop local `.dblueprint` and ZIP files.
- In the palette browser use **Tab** to complete a tag or folder, **Ctrl+Tab** and **Ctrl+Shift+Tab** to switch fields, and **Enter** to submit. Drag a palette block onto a mask folder or a block filter to use its ID and metadata.
- In Stamp, disable **Scatter** to place one copy at the first contact point. Enable it for a brush stroke with density, spacing and seed controls. Use the measurements panel to add a point under the centre of the viewport.

## Special blocks

Use the same Dimensium build on the client and server. Keep a backup before editing a complex structure. Select **all linked parts** of a LittleTiles build. Check the preview and use a quarter turn at the original scale for exact transforms.

- **Ctrl+Enter** allows an approximate transform once in Move, Paste, Path or Modify. Enable **Allow approximate special block transforms** in Settings to use it by default. Select the whole linked structure. Links are rebuilt at the new positions, including any parts split during rotation. A door hinge moves with the main part. Native door axes and directions still use discrete orientations.
- At arbitrary angles, compatible LittleTiles 1.7.15 boxes keep flat faces using eight rotated corners. Corners are rounded to the native grid. This also applies to previously deformed boxes and to several pieces with separate bounds. When bounds overlap, cross a block edge or contain complex cuts, the editor samples the rotated geometry inside each block on a 16³ grid and merges occupied cells into boxes. Thin details can lose precision. A missed surface is projected onto available cells. If no cell is available or the mesh API is missing, the nearest supported turn is used. Use exact quarter turns to preserve native cutout parameters.
- The preview, new blueprint thumbnails and OBJ exports use the LittleTiles mesh for supported cuts and deformations. If the mesh API is unavailable or rejects a shape, the preview shows the part’s bounds. Missing members, ambiguous links and unknown shapes can stop the edit.
- The clipboard and in-world preview can show colored LittleTiles parts and ArchitectureCraft shapes. New thumbnails use the LittleTiles mesh when available and, since 0.20.0, native faces for supported ArchitectureCraft shapes with oriented collision boxes as a fallback. Existing thumbnails are preserved.
- The editor supports specific Forge Microblocks and ProjectRed parts, Carpenter's Barrier covers, Tiny Potato names and OpenSecurity alarm settings. A copied OpenSecurity data block receives its own network identity. OpenSecurity 1.3.0-GTNH supplies the read-only Data Block filesystem from its own resources. Catwalk and multipart connections refresh after edits.
- **ProjectRed 4.13.5** supports wire and gate connections, solar panels, lamps, illuminated buttons, transport pipes, pressure tubes, network valves, latency pipes and the basic, request, interface and firewall routers. Empty the pipe before copying. Routing IDs are reassigned for copies. A chip or filter inventory requires trusted tile access. Buttons need a horizontal support direction.
- For a tested decorative block without a dedicated adapter, enable **Allow listed decorative tiles** and set `extraTileBlocks` to an exact comma-separated list such as `example:column,example:trim` on both sides. This is off by default. Only simple appearance fields are accepted. Rotation preserves the internal values. Inventories, tanks, nested data and unknown fields are excluded. Test in a disposable world first.
- An expired snapshot needs a fresh copy or a valid saved archive. A blueprint pack can carry tile data, but another server cannot validate that data without the original archive key. Keep the key private.
- **Allow trusted tile NBT (experimental)** is off by default. Enable `trustedTileNbt` on both sides for an operator in creative mode. The server captures the tile in the world. Nested appearance data can survive a copy. Internal orientation and references may remain unchanged. Test a single copy in a disposable world first. Inventories, fluid handlers, common sensitive fields, incomplete linked structures and invalid archives can still stop the edit.
- Nested NBT lists are checked recursively. After loading a trusted unknown tile or an independent machine, Dimensium reads it back and rejects a missing or changed saved field. Unknown fields have no automatic direction mapping. For an explicitly tested block the server can set `tileDirectionFields=example:lamp=facing|display/side,example:panel=normal`. Use exact registry names and case-sensitive compound paths. The example rotates two fields on the lamp and one on the panel. Supported values are integer Forge directions 0 through 5, uppercase or lowercase names and the unchanged sentinel 6 or UNKNOWN. Missing or malformed configured fields stop that rotation. This setting grants no access. Avoid fields with another convention, such as a four-step yaw.
- A session can hold 262,144 tile handles. The server spills snapshots to a temporary file after 16 MiB of encoded data or 16,384 entries in memory. A single snapshot over 16 MiB goes straight to disk. The file is limited to 256 MiB per player and removed at logout. A signed archive can store up to 131,072 tiles, 64 MiB compressed and 96 MiB of tile payload. The NBT reader has a separate 192 MiB budget. Very large or deeply nested tags can reach a limit earlier.
- For a tested, empty inventory or tank, the server can also specify exact comma-separated block registry names in `trustedEmptyContainers`. This requires trusted tile NBT. The default list is empty. Filled containers and restricted fields can still stop the edit.
- Full machine snapshots are a separate server opt-in. Enable `trustedTileNbt` on both sides, use Creative with operator level 2 and list individual machines in `trustedMachineBlocks`. This setting is empty by default. For GregTech machines, controllers, hatches, pipes and cables use the exact registry name followed by `@` and the machine's numeric `mID`. For example, `gregtech:gt.blockmachines@234` only targets ID 234. Use the actual ID from the running pack. For supported AE2 blocks and tested standalone machines use exact `modid:block` names. Separate entries with commas. A bare GregTech block ID never authorizes all machines.

**A full copy duplicates items, fluids and stored energy.** Anyone with access to the resulting blueprint can read its stored NBT. Test on a backup. Stop or isolate machines before moving or cutting them. A change to resources or progress can cancel the edit. The editor tolerates an advancing GregTech controller runtime counter and carries its current value through Move.

### GregTech and ME networks

- Select the entire structure, including casings, controller and hatches. Allow each required machine ID on the server. Use 90° turns for a functional multiblock. The editor transforms the controller alignment, main facing, sided redstone, cover positions and supported pipe connections. The controller checks its structure again after placement. Each machine still enforces its own valid orientations and structure rules.
- Include the ME crafting input master with every bound slave. Cut and blueprint save require the master. On placement the slave points at the new master. For repeated copies an ambiguous target cancels placement.
- A copied **Linked Input Bus** connects to a new channel shared by its group. A single guarded Move retains its channel. Private channels require the original owner. The shared storage belongs to GregTech and is not embedded in a blueprint. GregTech teleporters carry a relative destination within one dimension. Cross-dimensional targets are declined.
- **AE2 1.0.20** also supports the two inscribers, crystal growth chamber, vibration chamber, pattern optimization matrix, ME I/O port, Super ME Replenisher, idle storage reshuffler, quantum bridge, spatial pylon, spatial I/O port, spatial link chamber and spatial network relay. Allow each registry name individually. For a populated quantum bridge or bound cell in a spatial port or chamber, use a single Move or empty the slot. The server checks that each bound item removed has exactly one matching destination in the batch. Finish storage reshuffling before capture.
- Supported AE2 families include cable buses, energy cells, energy acceptors, controllers, interfaces, chargers, quartz growth accelerators, drives, chests, molecular assemblers, wireless access points, connectors, hubs and security stations. Each requires an exact registry entry. AE2 allocates new grid storage IDs. Select each bound P2P input with its outputs. Every copied group gets a fresh frequency. An input without any selected outputs or an output without a matching input stops the edit. Select both ends of all wireless links in one dimension. Check channels and rebind wireless devices after placement.
- Only the owner can copy an AE2 security station or supported GregTech and TecTech wireless hatches. Copies keep the station configuration with a new security key. Supported wireless hatches include energy, multi-amp energy and dynamo, computation I/O and data item I/O. Use the same exact GregTech ID rule. Clipboard snapshots exclude active crafting jobs, live network membership and external links. Unknown grid formats and some third-party covers can stop an edit. Other standalone machines keep their native fields. A block name alone cannot guarantee that a mod will restore its runtime state.
- **Moving a running AE2 crafting CPU** requires trusted machine access to all its block types. Select the entire processor, including storage, co-processors and monitors. Use **Move** once and keep a solid rectangular processor of the same size. Leave the requester in place. Keep an existing cable on the original network next to the destination for a linked order. Avoid other crafting CPUs and other networks. A standalone player order can wait for a connection. After the move, check power, channels and progress in the terminal.
- The server reads the current order directly from AE2. It rejects a partial processor, an unreadable pattern or an ambiguous destination before removing the CPU. Copy, Stack and blueprints contain the hardware only. Cut cannot remove a running CPU. Undo and Redo follow the live order by ID and cannot recreate a completed order or replace a new one. Test on a world backup before moving important jobs. Modded requesters and changes to network connectivity can interrupt crafting.
- Copy, Cut, Stack and Move can read selected cells and supported tile snapshots in **existing** chunks beyond client view. Limit each read to 4,194,304 selected cells across 4,096 chunks. The copy side limit `maxCopyVolume` defaults to 512 for new configurations and can be set up to 4,096. Existing values are preserved. Press **Esc** while waiting to abandon the result. See [Clipboard](/editor/clipboard). For Stack, turn on **Include air** to repeat holes.
- Remote Stack source masks can check neighbors, offsets, surface, angle and sky visibility. Dimensium samples existing chunks before requesting tile data, so a block excluded by the mask does not have to support copying. The same 4,194,304-cell and 4,096-chunk limits apply to the total footprint, including neighbors. Large searches can reach the limit of 33,554,432 lookups or a radius of 64. Use a smaller selection or a narrower mask. Install the same build on both sides.

## Selection and transforms

**Lasso → Convex selection (3D)** uses 3–32 points. Put the points on one plane for a flat selection, or add a point off the plane for a volume. Select a point to reposition it with right-click. Undo and redo work in the draft. The bounding box is limited to two million cells.

Open **Window → World visibility** to toggle the orthographic camera, adjust the view height and control the sky, celestial bodies, clouds, fog, precipitation, brightness and entities. Orthographic mode uses parallel selection rays. Other renderers may override some visibility options.

In **Move**, try **Scale along world axes** after rotating. Stretch from a bounding box corner in local or world space. The opposite corner stays fixed. Use **G**, **R** or **S** to choose a transform. Shift plus an axis excludes it. In Move or Paste, choose a custom offset and drag the pivot arrows or pick a block. With **Hide original blocks during Move** enabled, supported chunk renderers rebuild the source sections. Cancel to restore them. A custom tile renderer may still draw a separate model.

With **Ruler** active, select an unlocked, pinned measurement. Choose **G**, **R** or **S** for translation, rotation or scaling and drag its handle. Drag the rim to resize a circle. Hold **Ctrl** while dragging the rim to make an ellipse. **Delete** removes the active measurement. The ruler remembers up to 48 previous states. Undo and redo return to normal editor history when there is no corresponding measurement action.

**Path** supports insertion at either end, splitting a point, half-block spacing, initial orientation and seeded ranges for position, rotation and scale. Scale changes sample positions and may leave gaps. **Stamp** has scatter controls for radius and seed. Use the same seed to repeat a layout.

- For **Stamp**, hold **Ctrl** when releasing a stroke or press **Ctrl+Enter** during the stroke to approve an approximate rotation. Wait for the clipboard capture to finish before adding it as a blueprint. Linked parts must be present in each copy. An incomplete door or network can cancel the edit if copies overlap, exceed the build height or hit an active mask.
- **Path** keeps stamp rotation, random ranges, blueprint choice, spacing and alignment with point history. A blueprint can be repeated at different angles without sharing door links or controller coordinates across copies.
- Pipeline graphs store tags with their material entries. The editor resolves the server snapshot when evaluating a graph. Moving, mirroring, rotating and scattering the output retain these materials. Saved graphs containing tile data require the same server archive key as the original palette.
- Hover over **Operations** menu items or sidebar buttons to see their effects. **Trigger Updates** checks whether each selected block can stay in place and removes unsupported blocks such as torches without a support.

## Libraries and colors

Open **Blueprints** from the Window menu. A saved docking layout may need a reset to show the new panel beside Palette. Double-click an entry to load it. Use Ctrl to combine selections. Select a folder's contents with **[+]**. Click **ZIP** to export. Put packs in `dimensium/blueprints/import` and select the archive in the panel. Imports create new folders. The list also detects files copied into subfolders.

On compatible SDL3, GLFW or embedded AWT clients, keep **Blueprints** visible and drop a `.dblueprint` or ZIP on the game window. Confirm the filename in the panel. A single import opens a paste preview. If no prompt appears, copy the files in your file manager and choose **Import → Paste files from clipboard**, or use the import folder.

Use commas to combine blueprint tags. In completion fields, select a suggestion with the arrow keys and press Tab. In the palette editor use Ctrl+Tab or Ctrl+Shift+Tab to move between the name, folder and tags. Press Enter to save.

Pick a supported tile in the world to reuse it in Painter, Fill, Replace, Shape, Path, Modelling, text, image and model imports, or other material brushes. A palette entry can hold a signed snapshot up to 16 MiB. A saved palette can use 96 MiB of uncompressed NBT. The editor keeps its previous file if the new one exceeds this limit. A text export is limited to 64 MiB including Base64 encoding. Since 0.20.0 the item carries a `DimensiumMaterial` reference. This tag can prevent stacking with untagged items. Signed data stays on this client under `dimensium/internals/materials/<player UUID>/<world or server hash>/`. If the file or tag is missing, or the item has changed, the editor falls back to the ordinary item. Save the palette separately for backups. Close the game before editing saved palettes. Each file in `dimensium/palettes/saved/<uuid>.dat` can be opened in an NBT editor. The IDs in `order.txt` select the files to load. Move a broken file aside to skip it. The old `library.dat` is retained after migration.

Moving a blueprint into a folder with the browser saves its relative folder in the file header. Dropping that single file into another library restores the folder under a new import directory, along with a matching thumbnail if available. Use a ZIP pack for several files.

Select a saved palette to edit its blocks. Use Ctrl or Shift to select several entries, Ctrl+C and Ctrl+V to transfer items between palettes, and Delete to remove them. Scroll the tag row with the wheel. The inventory action **replaces slots** starting in the creative hotbar. Undo while the editor is still open and the items are unchanged. Keep valuable items elsewhere.

Painter and Magic Select share a color picker with recent colors. Painter can choose a close block from the full index or your palette. When painting a picked tile, its snapshot takes precedence over type replacement. Saved palettes and exported palette files retain item NBT. Placement still depends on support for each block type.

Expand **RGB palettes** in the color picker. Enter a name, optionally add a folder and tags and save to start a group with the current color. Select the group and press **+ #RRGGBB** to add another color. Click a swatch to choose it or right-click to remove it. Search matches names, folders and tags. Groups are stored in `dimensium/palettes/colors.json`.

## Import and export

Use the **Operations** menu or panel. Confirm the preview to edit the world. Press Esc to cancel.

| Operation | Input and limits |
|---|---|
| Local image to blocks | PNG, JPEG or self-contained SVG. Choose a palette or enable **Use LittleTiles RGB**. The output is at most 256 blocks on each side. External SVG resources are disabled. |
| Model to Blocks | Static GLB 2.0 triangles with material and vertex colors, UV and node transforms and PNG/JPEG base color textures. Include textures inside the file or place them in the model directory or its subdirectories. Set the longest side up to 256 blocks. Optional solid fill colors enclosed air from the surface. Open shells can leak. The output limit is 1,048,576 blocks. Network URLs, paths outside the model directory and skeletal animation are unsupported. |
| Text to blocks | Render text using a local font and a block or palette. Slabs and stairs are optional. Glyph coverage depends on the system fonts. |
| Export selection to OBJ | Select up to 100,000 loaded cells and at most 100,000 output boxes. Each export creates a new folder under `dimensium/exports`. Keep the OBJ and MTL together. In Blender, import the OBJ with Y up. LittleTiles parts retain their box geometry. Non-cubic blocks can use their collision bounds. Colors are approximate. The accompanying `block-ids.json` maps numeric IDs in this running pack to registry names. |

## Heightmaps

1. Put a PNG in `dimensium/heightmaps` and open **Elevation → Heightmap**. For linear heights, export an 8-bit or 16-bit grayscale PNG. Choose **Use image size** or set width and depth up to 2,048 blocks each. Set height to 1–256. The highest point must fit below Y 256.
2. Choose a block or a weighted palette of up to 256 materials. Pick a self-contained tile in the world to reuse it. Terrain edits stop before overwriting an existing tile. Undo checks the placed tile against its template and stops if the data no longer matches. **Fill below heightmap** fills each column down to the base. Leave it off to place only the surface. Start with a small area in a backup world.
3. Up to 262,144 possible placements use the normal paste preview. Larger plans show a wireframe. Set the minimum X, Y and Z corner and check the bounds. Large jobs require creative mode, permission level 2 and at most 256 ordinary materials.
4. Leave generation disabled to work in existing chunks. Only enable generation if you intend to expand the world. **Build terrain in this area** sends column heights in fragments. The server works through chunks over multiple ticks. Generating terrain may stall a tick. A full solid map can take hours and use substantial disk space.
5. **Cancel action** stops further work. Missing chunks and tile entities also stop placement. Use **Undo** to revert blocks already changed. Undo does not remove generated chunks. If another edit changed a block, restore the expected state before retrying. Each player can retain up to 32 large jobs at once. The server discards the corresponding undo files when entries leave history or the player disconnects. Clearing history permanently releases these entries.

## Deforming a selection

In Move, enable corner stretching and **Deform individual corners**. Drag a corner handle or switch on **Drag whole edges** for handles at the twelve edge midpoints. The editor resamples the selected blocks within the deformed bounds. A drag that collapses or inverts a section of the box is rejected. Use Undo, Redo or **Reset deformation** before confirming. Ordinary rigid rotation uses the original controls.

## Export selection to MiEx

In **Settings → General**, enable **Show experimental MiEx export**. This option is off by default.

Load the selected chunks and choose **Export selection to MiEx** from Operations or the editor menu. The result is a new directory under `dimensium/exports`. The selection uses relative X and Z and retains world Y. The export only contains selected blocks. Inventories, machine state, commands and entities are omitted.

1. In the MiEx installer select the `Dimensium-MiEx-*.zip` file in the export directory and enter a destination name such as `Dimensium` in **Install To Resource Pack**. Leaving the placeholder triggers “Invalid resource pack name!”. Enable the installed pack above the base pack.
2. Open the generated `world` directory in MiEx. Use this directory only for rendering. Opening it in Minecraft can regenerate chunks or reinterpret the compact IDs.
3. Check `variants.json` for the correspondence between a model and its original registry name, ID and metadata. Modded blocks use captured textures when available. The `fallbackFaces` count identifies faces that use a solid colour instead. LittleTiles exports individual parts. MiEx approximates cutouts and supported ArchitectureCraft meshes on a 32³ grid. OBJ preserves the triangles. Shapes without native faces can use collision boxes. Geometry without usable bounds falls back to cubes. The resource pack maps modded biomes into free legacy slots in `translation/minecraft/java/biome_ids.json`. Columns without a free slot use plains. `extended-biomes.json` preserves the original IDs of extended biomes as `[relative X, relative Z, original biome ID]`. To include `selection.obj`, `selection.mtl`, textures and Blender scripts in the same directory, enable **Also export OBJ and textures with MiEx** before starting the export.

The export uses standard Anvil sections with compact IDs and a translation table. The original EndlessIDs region files are untouched. The limits are 100,000 selected cells and boxes, 61,440 distinct modded appearances and 256 regions.

## Further reading

- [Navigation](/editor/navigation)
- [History](/editor/history)
- [Block Reel](/editor/block-reel)
