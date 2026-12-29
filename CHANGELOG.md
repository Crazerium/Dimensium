# Changelog

All notable changes to Dimensium will be documented in this file.
Format follows [Keep a Changelog](https://keepachangelog.com). Run `scripts/release.sh <version>` to cut a release.

## [Unreleased]
### Editor changes for 0.29.0
- Check existing and incoming tile data together, including verified pastes and terrain plans. Recheck restored tiles and report the location of a size-related rollback.
- Support unowned, unlocked, empty OpenSecurity door controllers and additional GregTech beamline, data, laser and factory pipes. Keep device ownership and inventory checks in place.
- Open an unavailable blueprint for repair without replacing the clipboard. Keep partial placement preferences and show persistent warnings for rejected edits.
- Preserve compound mask conditions during paste. Add independent Path flips, scale Stamp spacing and offsets with brush radius, and reject overlapping instances before merging their blocks.
- Update the camera medium after pan and orbit. Use Galacticraft lamp textures and ProjectRed framed wire models in previews when available.
- Improve connected glass and microblock materials, use captured renderer textures for MiEx and cull fully covered opaque faces across adjacent LittleTiles hosts in OBJ.

### Editor changes for 0.28.0
- Keep ordinary creative edits available when force mode is enabled. Require operator permission and a verified backup for forced replacement. Apply partial placement defaults to Paste, Path and Stamp.
- Bound incoming NBT per chunk and per edit, including repeated templates and terrain palettes. Show the coordinates of the first rejected placement.
- Verify rotated GregTech pipe covers and contents, preserve inactive OpenSecurity turret poses and support explicitly listed decorative fields.
- Retain full ArchitectureCraft shape IDs, avoid partial overlaps on multi-blueprint paths and account for transformed sizes in Stamp spacing.
- Allow more small thumbnail frames within the PNG size limit. Improve Forge Multipart, ProjectRed, Galacticraft and Railcraft rendering. Omit fully covered rectangular LittleTiles faces in optimised OBJ exports.

### Editor changes for 0.27.0
- Preserve portable OpenSecurity device settings and rotate side-specific GregTech pipe data. Verify restored settings and reject incomplete backups.
- Add bulk replacements to the omission report, custom Stack vectors and freehand Lasso drafts. Keep sticky warnings visible across status updates.
- Sample transformed volumes in Stamp, Pipeline and Path. Account for rotated dimensions when spacing different blueprints and reject overlapping saved devices.
- Add optional OBJ face culling, water opacity, Blender import, improved material reuse and model handling for modded blocks.

### Editor changes for 0.26.0
- Ignore temporary lamp light cells in blueprints. Preserve portable settings for OpenSecurity biometric readers, Railcraft smokers and supported GregTech pipes. Add explicit partial Copy and Cut shortcuts.
- Add selection-only transforms, edge measurements, orthographic keypad views, air shapes, editable convex points and separate history for shape adjustments.
- Add multiple blueprint views, multi-select for Path and Stamp, usage sorting, name suggestions and random transform ranges.
- Keep alpha in the diffuse PNG, export sign text and emissive materials, and use block textures in the generated MiEx pack.

### Editor changes for 0.25.0
- Recover independent records from verified blueprint archives. Review missing groups in Paste, replace a group with a plain block or explicitly allow omissions in Paste, Stamp and Path.
- Roll back failed placements in reverse order and report conflicts. Preserve flower pots and Et Futurum signs and banners.
- Prepare large Paste and Move previews in the background, simplify distant geometry and inspect captured cable and multipart bounds.
- Export more Forge render layers, model parts and Wavefront meshes to OBJ. Keep excess textures in a temporary file during export.

### Editor changes for 0.24.0
- Add explicit partial Cut and Move alongside Copy. Keep linked snapshots together, report skipped blocks and optionally protect existing tile entities on Paste. Preserve sign text and non-player skull orientation.
- Reuse Move geometry during drags, rebuild changed preview sections and compute large Paste transforms in the background. Inspect stairs, panes, fences, slabs, GT pipes and multipart shapes through gaps.
- Export additional Forge render passes and model boxes to OBJ. Omit internal faces between selected solid cubes.

### Editor changes for 0.23.0
- Add opt-in partial Copy with a per-block report and a separate confirmation before Paste. Recover empty fixtures in older blueprints and preserve portable settings for FloodLights, Ender IO and Galacticraft lamps.
- Reuse large paste meshes when moving, build visible sections incrementally and skip empty space during transforms. Hover individual LittleTiles and ArchitectureCraft parts through the current destination mask.
- Stream OBJ exports beyond 100,000 parts. Include entity models or markers, block renderer geometry, tinted sprites and optional Blender animation support.

### Editor changes for 0.22.0
- Keep the viewport and cursor aligned when resizing panels. Draw ArchitectureCraft previews from geometry and cache large mixed paste previews.
- Keep paste controls on failed edits, inspect preview blocks in the status bar and offer partial placement for older blueprints with missing block data.
- Add forced Delete for creative operators, responsive blueprint grids, export paths and single-file PNG blueprints.
- Export OBJ with face UVs, available block textures and alpha masks. Move the experimental MiEx export into General settings and include an installable resource pack ZIP.

### Editor changes for 0.21.0
- Fix a startup crash with LiquidLogged 0.2.6. Move now filters the block returned by the chunk renderer so other mods can still intercept the original lookup.

### Editor changes for 0.20.0
- Keep inventory links to locally saved tile materials across synchronisation and restarts. Use native pick results for machine subtypes and support empty ArchitectureCraft sawbenches.
- Resend available signed snapshots once when the server reports missing data. Review the preview and confirm again to apply the edit.
- Support more ProjectRed devices, preserve OpenSecurity alarm playback settings and rotate configured fields in compound lists.
- Improve fine LittleTiles cutouts and the placement of tightly packed tiles during Move and Paste. Use native ArchitectureCraft faces in new thumbnails and exports.
- Share up to eight Block Reel routes per dimension. Add static mod cubes, ProjectRed lamps and optional Distant Horizons rendering for moving models.

### Editor changes for 0.19.0
- Start G/R/S from an unfinished selection box, even when the editor needs to fetch distant blocks. Show both handles on one-block axes. Add **Continue moving after confirm** and apply selection visibility to Move previews.
- Evaluate destination masks in existing chunks outside the client view. Check **Keep Existing** again on the server before writing. Cancel a masked Move if it would apply only part of the selection.
- Retry a clipboard's signed tile archive with **Reload tile data**. The server still validates the archive and permissions.
- Select and transfer ZIP packs in both blueprint browsers. Add tag scrolling, palette name completion hints and keyboard navigation. Clarify Painter modes and image palette selection.
- Support dropping palette blocks into masks, prevent cyclic mask moves and set the ImGui payload condition explicitly.
- Turn off **Scatter** to place a single stamp. Sample only the brush layer used by Stamp. Aim new measurements from the centre of the viewport when using the sidebar.

### Editor changes for 0.18.0
- Use native LittleTiles deformed boxes for compatible angled shapes. Sample complex cutouts more accurately and keep thin surfaces visible. Preserve exact quarter turns.
- Inspect nested NBT lists and check restored data for trusted unknown tiles. Add optional per-block Forge direction mappings in `tileDirectionFields`.
- Rotate additional ProjectRed components and pipe connections. Allocate fresh router IDs and refuse in-flight payloads.
- Support more AE2 network devices, GregTech linked input buses and same-dimension teleporter targets. Guard bound AE2 items against duplication and deletion.
- Apply remote Stack source masks before capturing NBT, including masks that read neighboring blocks and sky visibility. Report the failed position on a remote block read.

### Editor changes for 0.17.0
- Keep server tile snapshots through Stamp, Path, Modify, Stack, mirrored copies, brush strokes, palette fills, pipelines and image, model and terrain imports. Group linked parts per copy and preserve source checks when mirrored copies overlap their source.
- Use Ctrl+Enter for one approximate Path or Modify transform. For Stamp, hold Ctrl on release or press Ctrl+Enter during the stroke. Undo Path stamp settings along with points.
- Read Stack sources in existing chunks beyond the client view, including air and supported source masks. Reduce duplicate Forge update work in dense sections. Preserve individual tile updates.
- Cache the exposed surface of large opaque imports, cull internal RGB faces and hide moving tile renderers at the dispatcher. Fix truncated pipeline Z coordinates.
- Preserve the library folder on single blueprint drops. Show operation descriptions in the sidebar and menus. Check tile data before undoing a heightmap.
- Update both client and server together for the extended placement and terrain packets.

### Editor changes for 0.16.0
- Rotate the clipped surfaces of LittleTiles cutouts, including compound shapes, for approximate Move and Paste. Sample preview and placement on the same 16³ grid. Preserve native cutouts on exact quarter turns.
- Move active AE2 crafting jobs with a complete CPU. Validate patterns, membership, destination and network before removing the source. Keep live orders out of clipboard snapshots, blueprints and history.
- Show the CPU position when a move fails validation. Check the current order ID on Undo and Redo and reject a different reservation.

### Editor changes for 0.15.0
- Reconnect selected AE2 P2P tunnels and wireless links at their new positions. Add owner checks for security stations and supported wireless hatches. Allocate fresh station keys and tunnel frequencies for copies.
- Raise signed archive limits to 131,072 tiles and 64 MiB compressed. Allow 16 MiB tile snapshots in palettes.
- Preserve picked tile data in Painter and type replacement. Keep the last readable palette if the new file exceeds the size limit.
- Reuse geometry for large static previews of opaque cubes and RGB images. Skip hidden wireframe generation on large pastes.
- Render LittleTiles cutouts and deformed parts in previews, new thumbnails and OBJ exports. Voxelize cutouts and remap extended biomes for MiEx.
- Read vertex colors, texture transforms and local PNG/JPEG textures in static GLB models. Add GLFW, AWT and clipboard options for importing blueprints.
- Group mixed Stack edits by section, check Sculpt sources and mirrored destinations, and keep preview neighbors within world height. Position the conflict dialog before its first draw.
- Include the standalone Block Reel runtime and development JARs in rolling and tagged releases.

### Editor changes for 0.14.0
- Extend opt-in machine snapshots to GregTech multiblock controllers, hatches, pipes and selected AE2 devices. Rebuild controller alignments and ME crafting bus links, reserve fresh AE2 grid IDs and request a structure check after placement.
- Accept changes to the GregTech controller lifetime counter during Move while still checking resources and production state.
- Rotate LittleTiles cutout meshes and compound conditions. Keep thin details that fall between samples on diagonal turns.
- Export collision geometry for more blocks in OBJ and MiEx and record extended biome IDs by column.

### Editor changes for 0.13.0
- Rebuild links and door pivots when rotating supported LittleTiles structures, including parts split by voxelization. Allocate distinct destination cells for angled tile placements.
- Add opt-in server snapshots for specific standalone machines. Preserve inventories, fluids and stored energy, check restored resources and move the machine group in the capture tick.
- Drag individual corners or whole edges of the Move bounding box. Keep deformation in preview history.
- Export a render-only Anvil selection and MiEx resource pack alongside OBJ. Use ArchitectureCraft collision geometry in exports when available.
- Synchronize a saved Block Reel route and its models to clients in the same dimension, including late joiners.

### Editor changes for 0.12.0
- Resample simple LittleTiles boxes on a 16³ grid for approximate rotations. Compare saved tile data in Replace filters and support an operator allowlist for empty containers.
- Request sparse selections and supported tile snapshots in existing distant chunks. Group dense writes by section and distribute lighting work across ticks.
- Drag custom pivots and stretch rotated Move bounds in world space. Edit pinned measurements with transform handles and undo their changes.
- Store named RGB swatches with folders and tags. Sample embedded GLB base color textures, optionally fill enclosed cells and use ArchitectureCraft collision geometry in generated thumbnails.
- Edit and save local Block Reel routes and start a shared copy at a specific world tick.

### Editor changes for 0.11.0
- Import heightmaps up to 2,048 × 2,048 with linear grayscale sampling, a terrain preview, cancellable server placement and per-session undo.
- Keep large tile snapshot sessions on disk, add opt-in operator capture for additional tile NBT and preserve supported tile data when picking palette materials. Store saved palettes in separate files.
- Accept blueprint and pack drops on supported SDL clients. Prefer an image-filtered native file picker when available.
- Apply Sculpt on the previewed face, stabilize the conflict dialog and hide additional entity and tile renders in the viewport.
- Add a local frame editor and curved path previews to the optional Block Reel mod. Allow a specific redstone trigger position for physical playback.

### Editor changes for 0.10.0
- Preview LittleTiles boxes and ArchitectureCraft shapes, preserve more multipart blocks and Carpenter's Barrier covers, and reconnect Catwalks after edits. Ctrl+Enter allows approximate transforms on supported tiles.
- Read ordinary blocks in existing chunks outside the client's view for Copy, Cut and Move. Cancel pending reads with Esc. Report Roughen preparation and server progress.
- Add convex selection, orthographic view, visibility controls, world-axis scaling and corner stretching. Hide original blocks during Move in supported chunk renderers.
- Add the Blueprints panel, ZIP exchange, palette item editing and creative inventory transfer. Share color history between Painter and Magic Select.
- Import SVG and static GLB files, generate colored LittleTiles, build text and filled heightmaps, and export a selection for Blender. Add seeded stamp settings and Path point editing.
- Build Block Reel as a separate optional mod for server-side frame playback. See the [editor guide](docs/editor/fork-updates.md) and [Block Reel commands](docs/editor/block-reel.md).

### Editor changes for 0.9.0
- Keep boxes inside build height and let the last added box move independently. Copy the selection area without changing the block clipboard.
- Fix dragging a recent block to a palette. Fill and Replace now accept weighted palettes. Merge saved palettes and filter blueprints by multiple tags.
- Stack respects source masks, optionally includes air and can repeat a single face. Batch notifications by vertical chunk section. Show the failing position when the server rejects an individual block during validation.
- Use numeric transforms in Paste, undo Move previews and polygon lasso points, and reverse the camera with Numpad 9. Right-click confirms Paste by default. Disable this in Settings to keep the preview open.
- Add world-space circles and ellipses, an on-screen protractor, and a named list of measurements. Import images from the Operations menu with an optional palette filter.

### Added
- Added English and Russian GuideNH pages, hotbar palettes, multi-word block search, inventory picks and a world eyedropper.
- Added fixed NumPad camera views, adjustable sprint speed, polygon lasso and numeric Move commands. Use G or R, an axis and a value.
- Added Stack gaps, live previews, optional selection after Stack and Paste, and adjustable transform pivots.
- Added server snapshots for LittleTiles microblocks and linked structures, ArchitectureCraft shapes, GregTech cables and electric floodlight settings. Copy full structures, rotate in quarter turns and mirror at original size. Unsupported or incomplete data cancels the edit before placement.
- Cut waits for a server backup. Blueprints and cut backups with special blocks require the original installation's private `dimensium/tile-archive.key`. Update client and server together.
- Invert selection outlines against the background and preview Elevation in white. Guard the editor matrix stack when switching to another mod's screen.
- Defer the colour atlas scan until a tool needs it, reuse NEI's block index and time slow searches separately from the editor picker.
- Drag multiple Stack axes for a grid, or type a count and direction such as `20 U`. Use `Ctrl+Z` to undo a drag. Automatic placement after typing is optional.
- Expand selections along an axis. Use `Ctrl+D` to deselect and the History buttons to undo or redo edits. Box confirmation on release and selection history are enabled by default.
- Load palettes in Autoshade and Path. Path previews the curve, supports linked point settings and local undo, and centers stamps with an adjustable offset.
- Painter can blend neighboring colors. A General setting restricts brush strokes to the selection.
- Added options under Settings → General to keep the editor open on Alt+Tab and log editor focus changes.

### Changed
- Stack can display copies while dragging and falls back to bounds for large previews. Flood Fill starts at 1,000 blocks.
- Main builds increment the minor version for each new first-parent commit.

### Deprecated

### Removed

### Fixed
- Excluded tile entities from Generate Color Field and added server validation before bulk edits. Move writes destinations before clearing vacated source positions.
- Small edits notify clients immediately. Undo and redo wait for a server response before advancing history.
- Routed editor keyboard input directly to Dimensium to avoid sending shortcuts to unrelated Forge listeners.
- Fixed inverted Sculpt skipping the surface, shortcuts moving the camera and focus ignoring the combined selection.
- Allow cancellation before the first block is written and queue an undo during chunk updates when the edit is still current.
- Fixed the editor shortcut becoming unresponsive after Alt+Tab or rejoining a world while a text field or popup had keyboard focus.

### Security

## [0.1.7] — 2026-10-08
### Fixed
- Pipeline: fix crash and incomplete preview when palette contains modded blocks by eliminating block ID round-trips in all pipeline nodes

## [0.1.6] — 2026-10-07
### Added
- Blueprint browser: add right-click delete with confirmation

### Fixed
- Pipeline editor: fix modded blocks not appearing in palette and placing wrong blocks — serialize palette entries by registry name instead of numeric block ID
- Box select tool: clicking empty space no longer accidentally confirms the bounding box
- Colour picker: fix modded blocks not appearing due to custom IIcon implementations being skipped

## [0.1.5] — 2026-10-07
### Fixed
- Edit history: scope save file per world/server so history is no longer shared across worlds
- Blueprint paste: modded blocks no longer replaced by wrong blocks when pasting into a different world

## [0.1.4] — 2026-10-06
## [0.1.3] — 2026-10-06
## [0.1.2] — 2026-10-04
### Added
- Replace mode: toggle via a configurable keybind (default: unbound) to replace existing blocks on right-click; targeted block is highlighted in red while mode is active

### Changed
- Paste and selection fill/delete: use bulk chunk writes and deferred lighting instead of per-block world updates
- Selection window: "Move Selection" now moves the selection itself (not the blocks) via interactive gizmos — center gizmo for all selections, plus min/max corner gizmos for cuboid (AABB) selections; confirm with Enter, cancel with Escape or RMB

### Fixed
- All popups: fix popup flashing closed immediately after save-quitting and reopening a world
- All tools: fix placed leaves decaying when not adjacent to a log
- Box select tool: clicking empty space no longer accidentally confirms the bounding box

## [0.1.1] — 2026-10-04
### Added
- Painter, Gradient, Noise tools: add Type Replace option — when all palette blocks have registered variants (stairs/slabs/fences), painting preserves the shape of existing blocks and replaces only the material
- `BlockFamilyRegistry`: auto-detect modded stair variants at FML post-init via `BlockStairs` field reflection (GTNHLib `Fields`); add `registerSlab`, `registerFence` for explicit slab/fence registration; add `BlockShapeType`, `shapeTypeOf`, `applyTypeReplace`, `allHaveFamily`
- Gradient tool: add "Clear Start Point" button to reset pos1 from the tool options panel
- Gradient tool: reset pos1 when switching away from the gradient tool
- Ruler tool: add "Clear Points" button to reset placed points from the tool options panel
- Ruler tool: clear placed points when switching away from the ruler tool

### Changed
- Ghost previews, brush previews, and hologram: replace crease-edge wireframe with view-dependent yellow silhouette outline at 3× line thickness; inner contours are depth-culled so only the continuous outermost edge is visible

### Fixed
- Gradient tool: fix FSOT filter buttons not responding to clicks in creative GUI
- Move tool: show orange erase ghost at original block positions while previewing a move
- Move tool: allow Enter to confirm the move (in addition to RMB)
- Move tool: clear selection on confirm so the gizmo disappears and the operation looks finished
- Copy tool: fix ghost preview appearing hundreds of blocks away and apparently rotated due to float precision loss when large absolute world coordinates were accumulated in the GL float matrix
- Selection highlight: fix same float precision rendering bug affecting the per-block textured and glow passes
- Copy tool: fix ghost wireframe and glow passes sharing the same precision bug via the proposal render path
- Tool mask: apply active mask to brush drag preview and proposal-based tool previews (shape, path, and others) so the ghost accurately reflects what will be placed

## [0.1.0] — 2026-09-27
### Fixed
- Modify tool: fix Twist mode multi-axis block placement disagreeing with the bounding-box visual; forward mapping now places blocks at their exact rotated positions, and the destination AABB is computed per-corner with each corner's own rotation

### Added
- Pipelines: add Blueprint Blocks node (Generate group) — loads a saved blueprint and outputs its blocks as a BlockMap; blueprint is picked via the Blueprint Browser popup
- Pipelines: add ArcCurveNode — partial arc with configurable radius, start angle, sweep angle, and orientation plane (horizontal XZ, vertical XY/YZ); useful for arches and doorway frames
- Pipelines: add Presets/Structures folder with Arch Bridge sample preset (semicircular stone-brick arch with elevated deck)
- Pipelines: CURVE port type renders orange to distinguish it from block map (green) and skeleton (blue) ports
- Pipelines: node picker popups show labelled section separators within large groups (Generate: Shape / Skeleton / Curve / Value; Transform: Move / Repeat)
- Pipelines: Curve gains a `closed` flag; circle and ellipse curves are closed, arc and helix are open; preview renderer and CurveFill respect the flag
- Modify tool: add Twist mode that redistributes selection blocks in-place by rotating each block around the AABB center by an angle proportional to its normalized position along each axis; X, Y, and Z twist angles can be combined simultaneously
- Modify tool: add Revolve mode that rotates a selection N times around a chosen axis by a configurable angle, with optional helix translation; stairs, slabs, and orientable blocks rotate with each copy
- Viewport window: add toggle via Window > Panels menu; state persisted across restarts
- Modify tool: add Translate Copies mode that clones a selection N times along a configurable offset (relative or absolute)
- Path tool: add "Extend to Ground" option that fills each path column downward until a solid surface is reached
- Tool panel: replace category/tool comboboxes with single-click icon grid; column count configurable in Settings
- Path tool: "Use Stairs and Slabs" option smooths sloped paths with correctly oriented stair blocks when using a supported block material
- Pipelines: procedural pipeline-based voxel tree generator with Weber-Penn skeleton and leaf cluster nodes
- Pipelines: DepthPaletteNode for Y-depth driven block palette variation
- Pipelines: ConstantFloatNode and RandomFloatNode as float value sources
- Pipelines: parameter port exposure — toggle a FLOAT input port per parameter to drive values from the graph
- Stamp tool: virtual deterministic 2D grid seed — placement, preset selection, and pipeline seed all derived from tool seed mixed with block x/z, so restamping the same area with the same seed always yields identical results

### Changed
- Pipelines: regroup node toolbar from 11 technical groups into 8 functional groups: Generate, Branch, Voxelize, Combine, Transform, Filter, Paint, Math
- Pipelines: curve generator nodes (circle, ellipse, helix) no longer expose a segments parameter; resolution is auto-computed from arc length (1 sample per block)
- Pipelines: curve preview now renders correctly — executor was not returning Curve outputs from leaf nodes
- Shape tool: cuboid defaults to cube with optional separate axes toggle; uniform shapes (sphere, octahedron, supersphere, dodecahedron, icosahedron) show single size slider by default; XZ-symmetric shapes (cylinder, cone, pyramid) link depth to width by default; 2D radial shapes show single radius slider by default
- Tree tool: pipeline nodes now receive PipelineContext carrying seed and typed slots; skeleton no longer passed via thread-local
- Tree tool: log and leaf block selection now uses palette (multi-block) instead of single block

### Removed
- Pipelines: remove NoiseFieldNode, SplinePathNode, BoxMaskNode, SphereMaskNode — no concrete use cases in current pipeline architecture

### Fixed
- Move tool, clipboard paste, Revolve, Twist: switch to inverse (backward) mapping for all rotations; eliminates gaps that appeared when arc spacing exceeded one block at large radii
- Move tool: fix irrecoverable freeze after confirming a rotation that moved blocks below Y=0; corrupt pack keys from negative Y caused an effectively unbounded AABB iteration
- Shape tool: supersphere exponent slider had no effect (was wired to a dead constant)
- Shape tool: torus Z ring radius ignored the separate-axes toggle, always stretching on one axis
- Shape tool: switching shape types no longer carries over hidden stale dimension values

## [0.0.7] — 2026-09-25
### Added
- Tool panel: replace category/tool comboboxes with single-click icon grid; column count configurable in Settings
- Path tool: "Use Stairs and Slabs" option smooths sloped paths with correctly oriented stair blocks when using a supported block material
- Shape tool: "Use Stairs and Slabs" option smooths shape surfaces with correctly oriented stair and slab blocks when using a supported block material

### Fixed
- Editor: close overlay and open pause menu when the game window loses focus
- Move, paste, path, and stamp tools: rotate block metadata (stairs, furnaces, dispensers, logs, etc.) to match the applied rotation
- Stamp tool: mirror block metadata when flipX or flipZ is active
- Gizmo: single-axis translation arrows now rotate with the shape's rotation
- Path tool: fix jaggedness in stair/slab-smoothed paths caused by integer-snapped sphere centers; spine blocks now always stay solid to prevent gaps in thin paths
- Ghost renderer: non-full blocks (slabs, stairs, fences, etc.) now render with correct geometry instead of a full cube
- Camera: LMB drag inside an ImGui window (including tab bars and resize handles) no longer rotates the camera

## [0.0.6.1] — 2026-09-22
### Added
- Path tool: stamp blueprints and clipboard content along a path

## [0.0.6] — 2026-09-22
### Added
- Path tool: stamp blueprints and clipboard content along a path
