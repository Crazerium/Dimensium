/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.ArchitectureThumbnail;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

/** Snapshot on the game thread. The writer never touches a world, registry or renderer. */
public final class SelectionExport {

    private static final int MIEX_LIMIT = 100000;
    private static CompletableFuture<Path> writing;
    static final int[][] FACES = {{0, 4, 6, 2}, {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 2, 3, 1}, {4, 5, 7, 6}};

    private SelectionExport() {}

    private static boolean portable;

    public static void start() {
        start(false);
    }

    public static void start(boolean miex) {
        if (writing != null || EditorWork.active()) {
            StatusBar.INSTANCE.showMessage("dimensium.obj.busy");
            return;
        }
        var sel = SelectionState.INSTANCE;
        if (!EditorActions.prepareCopySelection()) {
            StatusBar.INSTANCE.showMessage("dimensium.status.no_selection");
            return;
        }
        if (miex && sel.size() > MIEX_LIMIT) {
            StatusBar.INSTANCE.showMessage("dimensium.obj.limit", MIEX_LIMIT);
            return;
        }
        var mc = Minecraft.getMinecraft();
        var world = mc.theWorld;
        var origin = sel.min();
        long revision = sel.renderVersion;
        var coords = sel.getSelectedBlocks().iterator();
        boolean optimise = DimensiumConfig.optimisedExport;
        var metallic = MetallicBlocks.entries();
        int coilLight = DimensiumConfig.coilEmission;
        boolean glass = DimensiumConfig.exportGlass;
        var glow = new java.util.IdentityHashMap<Block, Boolean>();
        var labels = new java.util.HashMap<Integer, String>();
        var textures = new ObjTextures();
        boolean includeObj = !miex || DimensiumConfig.miexIncludeObj;
        var stream = new ObjStream(mc.mcDataDir.toPath().resolve("dimensium/exports"), textures, includeObj);
        var renderer = new ObjBlockRenderer(world, textures);
        int[] partsCount = {0};
        var region = miex ? new MiExExport(textures) : null;
        var coverage = new java.util.LinkedHashMap<Vec3DInt, ObjSubfaces>();
        var adjacentGrids = new ObjSubfaces[6];
        var shapeCache = new java.util.HashMap<net.minecraft.nbt.NBTTagCompound, List<TileVisuals.Box>>();
        BlockColorCache.INSTANCE.init();
        java.util.function.BooleanSupplier valid = () -> world == mc.theWorld && sel.renderVersion == revision;
        Runnable cancel = () -> {
            stream.abort();
            StatusBar.INSTANCE.showMessage("dimensium.work.cancelled");
        };
        EditorWork.startPaced(
                sel.size(),
                valid,
                stream::ready,
                index -> {
                    var boxes = textures.batch.boxes;
                    var at = SelectionState.unpack(coords.next());
                    if (!world.blockExists(at.x(), at.y(), at.z())) {
                        EditorWork.cancel();
                        StatusBar.INSTANCE.showMessage("dimensium.obj.unloaded");
                        return;
                    }
                    Block block = world.getBlock(at.x(), at.y(), at.z());
                    if (Block.getIdFromBlock(block) == 0
                            || TileMaterial.auxiliaryLight(Block.blockRegistry.getNameForObject(block))) return;
                    int meta = world.getBlockMetadata(at.x(), at.y(), at.z());
                    try {
                        textures.light(block.getLightValue(world, at.x(), at.y(), at.z()));
                    } catch (RuntimeException | LinkageError unavailable) {
                        textures.light(0);
                    }
                    if (coilLight > 0 && glow.computeIfAbsent(block, SelectionExport::coil))
                        textures.light(Math.max(coilLight, textures.light()));
                    var relative = at.minus(origin);
                    if (includeObj) textures.effects.scan(world, sel, at, relative, block, meta);
                    int x = relative.x() * 16, y = relative.y() * 16, z = relative.z() * 16;
                    var tile = block.hasTileEntity(meta) ? world.getTileEntity(at.x(), at.y(), at.z()) : null;
                    boolean nativeModel = false;
                    int polygonStart = textures.batch.polygons.size();
                    boolean cube = optimise && tile == null && solid(block, meta);
                    int hidden = 0;
                    if (cube) {
                        java.util.Arrays.fill(adjacentGrids, null);
                        hidden = hiddenFaces(world, sel, at, coverage, adjacentGrids);
                    }
                    if (hidden == 63 && region == null) return;
                    int type = (Block.getIdFromBlock(block) << 16) | meta;
                    String label = labels.computeIfAbsent(type, k -> materialLabel(block, meta));
                    String object =
                            optimise ? "blocks" : "block_" + relative.x() + "_" + relative.y() + "_" + relative.z();
                    if (block.getClass().getName().equals("modernmarkings.blocks.MarkingFloor"))
                        label = "DMFloor_" + label;
                    label = textures.effects.capture(world, at, relative, block, tile, textures, label);
                    textures.batch.begin(host(relative, object, label, metallic(metallic, block, meta), block, glass));
                    boolean electric = tile != null
                            && LampFixture.ELECTRIC.equals(tile.getClass().getName());
                    var visual =
                            tile == null ? null : electric ? ExportFixtures.describe(tile) : TileVisuals.describe(tile);
                    if (visual == null && tile != null)
                        visual = electric ? TileVisuals.describe(tile) : ExportFixtures.describe(tile);
                    int start = boxes.size();
                    if (tile != null
                            && visual != null
                            && ExportFixtures.nativeSignal(tile, at, relative, renderer, textures)) {
                        nativeModel = true;
                        if (region == null) return;
                    }
                    if (tile != null
                            && (tile.getClass().getName().equals(ObjModels.DISH)
                                    || tile.getClass().getName().equals(LampFixture.ARC)
                                    || tile.getClass().getName().equals(TileSnapshots.POTATO))) {
                        nativeModel = ObjEntities.tile(tile, relative, meta, textures);
                        if (nativeModel && region == null) return;
                    }
                    // Keep the material split for two-state ArchitectureCraft shapes. A native render pass
                    // can no longer associate a captured triangle with the correct material and light level.
                    var shapeData = visual == null ? null : visual.shape();
                    boolean splitShape = shapeData != null
                            && (optimise
                                            && !shapeCache
                                                    .computeIfAbsent(shapeData, ArchitectureThumbnail::boxes)
                                                    .isEmpty()
                                            && shapeCache.get(shapeData).stream()
                                                    .allMatch(b -> b.mesh() != null)
                                    || shapeData.hasKey("Name2", 8)
                                            && shapeCache
                                                    .computeIfAbsent(shapeData, ArchitectureThumbnail::boxes)
                                                    .stream()
                                                    .anyMatch(part -> part.mesh() != null
                                                            && part.material().equals(shapeData.getString("Name2"))));
                    if (!nativeModel
                            && !splitShape
                            && visual != null
                            && tile != null
                            && (ObjLayers.supports(block.getClass().getName())
                                    || visual.itemMeta() >= 0
                                    || visual.shape() != null
                                    || electric
                                    || MultipartTiles.isMultipart(tile.getClass()))) {
                        int host = textures.light();
                        boolean splitLight = host > 0
                                && MultipartTiles.isMultipart(tile.getClass())
                                && visual.parts().size() > 1;
                        if (visual.shape() != null) {
                            var base = Block.getBlockFromName(visual.shape().getString("BaseName"));
                            if (base != null) {
                                var view = new PartAccess(
                                        world, at, base, visual.shape().getInteger("BaseData"));
                                int level = Math.max(host, emitted(base, view, at));
                                if (coilLight > 0 && glow.computeIfAbsent(base, SelectionExport::coil))
                                    level = Math.max(level, coilLight);
                                textures.light(level);
                                textures.batch.begin(partOwner(
                                        relative,
                                        object,
                                        base,
                                        visual.shape().getInteger("BaseData"),
                                        metallic,
                                        labels,
                                        glass));
                            }
                        }
                        if (splitLight) textures.light(0);
                        nativeModel = renderer.capture(block, at, relative, hidden);
                        if (splitLight) {
                            textures.light(host);
                            if (nativeModel) {
                                int[] values = new int[visual.parts().size()];
                                for (int j = 0; j < values.length; j++) {
                                    var piece = visual.parts().get(j);
                                    Block part = Block.getBlockFromName(piece.material());
                                    values[j] = partLight(
                                            piece, part, new PartAccess(world, at, part, piece.meta()), at, host);
                                }
                                textures.batch.lightParts(
                                        textures, polygonStart, visual.parts(), values, host, x, y, z);
                            }
                        }
                        if (optimise
                                && nativeModel
                                && MultipartTiles.isMultipart(tile.getClass())
                                && !visual.parts().isEmpty()
                                && visual.parts().stream().allMatch(SelectionExport::opaquePart)) {
                            var neighbours = new ObjSubfaces[6];
                            int boundary = hiddenFaces(world, sel, at, coverage, neighbours);
                            ObjSubfaces.cutNative(textures.batch, polygonStart, relative, boundary, neighbours);
                        }
                        if (nativeModel && region == null) return;
                    }
                    if (visual != null) {
                        var parts = visual.shape() == null
                                ? visual.parts()
                                : shapeCache.computeIfAbsent(visual.shape(), ArchitectureThumbnail::boxes);
                        if (visual.lampPose() >= 0) parts = TileVisuals.INSTANCE.geometry(visual);
                        if (tile != null && MultipartTiles.isMultipart(tile.getClass()))
                            parts = WirePreview.thumbnail(parts);
                        boolean micro = tile != null
                                && (TileSnapshots.LITTLE.equals(tile.getClass().getName())
                                        || MultipartTiles.isMultipart(tile.getClass()));
                        var nearby = new java.util.HashMap<Vec3DInt, TileVisuals.Visual>();
                        java.util.function.Function<Vec3DInt, TileVisuals.Visual> adjacentParts = pos -> {
                            if (!nearby.containsKey(pos)) {
                                TileVisuals.Visual other = null;
                                if (world.blockExists(pos.x(), pos.y(), pos.z())) {
                                    var neighbour = world.getTileEntity(pos.x(), pos.y(), pos.z());
                                    if (neighbour != null
                                            && (TileSnapshots.LITTLE.equals(
                                                            neighbour.getClass().getName())
                                                    || MultipartTiles.isMultipart(neighbour.getClass())))
                                        other = TileVisuals.describe(neighbour);
                                }
                                nearby.put(pos, other);
                            }
                            return nearby.get(pos);
                        };
                        for (var b : parts) {
                            Block part = Block.getBlockFromName(b.material());
                            if (part != null && (micro || visual.shape() != null))
                                textures.batch.begin(
                                        partOwner(relative, object, part, b.meta(), metallic, labels, glass));
                            int tint = b.rgb();
                            var access = (micro || visual.shape() != null) && part != null
                                    ? new PartAccess(world, at, part, b.meta(), b, adjacentParts)
                                    : null;
                            if (access != null && (tint < 0 || tint == 0xffffff)) tint = access.color();
                            if (micro || visual.shape() != null || b.wire() != null)
                                textures.light(partLight(b, part, access, at, 0));
                            if (part != null && coilLight > 0 && glow.computeIfAbsent(part, SelectionExport::coil))
                                textures.light(Math.max(coilLight, textures.light()));
                            int rgb = tint < 0 || tint == 0xffffff ? color(part, b.meta()) : tint;
                            if (tile != null
                                    && tile.getClass().getName().startsWith("mods.railcraft.common.blocks.signals."))
                                textures.light(
                                        "minecraft:quartz_block".equals(b.material()) && rgb != 0x333333 ? 15 : 0);
                            b.prepare();
                            boxes.add(new TileVisuals.Box(
                                    x + b.x(),
                                    y + b.y(),
                                    z + b.z(),
                                    x + b.maxX(),
                                    y + b.maxY(),
                                    z + b.maxZ(),
                                    b.material(),
                                    b.meta(),
                                    rgb,
                                    b.mesh()));
                            if (!nativeModel || region != null) {
                                var box = boxes.get(boxes.size() - 1);
                                if (tile != null
                                        && ExportFixtures.GARAGE.equals(
                                                tile.getClass().getName())) {
                                    textures.batch.panels.put(
                                            box, new ExportFixtures.Panel(b.meta() & 3, b.maxY() - b.y() == 3));
                                }
                                int nativeTexture =
                                        b.wire() == null ? 0 : b.wire().sprite(textures);
                                if (visual.lampPose() >= 0) {
                                    boolean lens = "minecraft:glowstone".equals(b.material());
                                    nativeTexture =
                                            textures.resource(ArcLampPreview.resource(lens ? "light" : "underoil"));
                                }
                                if (electric && part == block && b.mesh() != null) {
                                    textures.captureLamp(box, block, meta, world, at);
                                } else if (nativeTexture != 0) {
                                    int[] faces = new int[6];
                                    java.util.Arrays.fill(faces, nativeTexture);
                                    textures.assign(box, faces, false);
                                } else if (part == null || part == net.minecraft.init.Blocks.air) {
                                    var icons = MicroMaterialIcons.lookup(b.material());
                                    if (icons != null) textures.captureMicro(box, icons, world, at);
                                } else textures.capture(box, part, b.meta(), tint, access);
                            }
                        }
                        if (optimise
                                && !nativeModel
                                && (micro
                                        || visual.shape() != null
                                                && parts.stream().allMatch(b -> b.mesh() != null))) {
                            var neighbours = new ObjSubfaces[6];
                            int opaque = hiddenFaces(world, sel, at, coverage, neighbours);
                            ObjSubfaces.cull(
                                    textures.batch, start, parts, SelectionExport::opaquePart, opaque, neighbours);
                        }
                    }
                    if (boxes.size() == start) {
                        if (!nativeModel) nativeModel = renderer.capture(block, at, relative, hidden);
                        boolean partial =
                                cube && java.util.Arrays.stream(adjacentGrids).anyMatch(java.util.Objects::nonNull);
                        if (nativeModel && partial)
                            ObjSubfaces.cutNative(textures.batch, polygonStart, relative, adjacentGrids);
                        if (!nativeModel && tile != null)
                            nativeModel = ObjEntities.tile(tile, relative, meta, textures);
                        if (nativeModel && region == null) return;
                        int rgb = color(block, meta);
                        if (!block.isOpaqueCube() || !block.renderAsNormalBlock())
                            collisionShape(world, block, at, x, y, z, rgb, boxes);
                        if (boxes.size() == start)
                            boxes.add(new TileVisuals.Box(x, y, z, x + 16, y + 16, z + 16, "", 0, rgb));
                        if (!nativeModel || region != null) {
                            renderer.material(block, meta, at, boxes, start);
                            if (partial && boxes.size() == start + 1)
                                ObjSubfaces.cull(
                                        textures.batch,
                                        start,
                                        java.util.Collections.singletonList(FULL),
                                        p -> true,
                                        hidden,
                                        adjacentGrids);
                            else if (hidden != 0 && boxes.size() == start + 1)
                                textures.batch.hidden.put(boxes.get(start), hidden);
                        }
                    }
                    if (region != null) {
                        if (nativeModel) {
                            boolean multiple = boxes.size() > start + 1;
                            for (int i = start; i < boxes.size(); i++)
                                textures.batch.useRenderedFaces(boxes.get(i), polygonStart, multiple);
                        }
                        var biome = world.getBiomeGenForCoords(at.x(), at.z());
                        region.sampleBiome(biome, at.x(), at.y(), at.z());
                        region.add(
                                textures.batch,
                                relative.x(),
                                at.y(),
                                relative.z(),
                                Block.getIdFromBlock(block),
                                meta,
                                Block.blockRegistry.getNameForObject(block),
                                boxes.subList(start, boxes.size()),
                                x,
                                y,
                                z,
                                biome.biomeID,
                                biome.biomeName);
                        partsCount[0] += boxes.size() - start;
                        if (boxes.size() > start && nativeModel)
                            boxes.subList(start, boxes.size()).clear();
                    }
                    if (partsCount[0] > MIEX_LIMIT) {
                        EditorWork.cancel();
                        StatusBar.INSTANCE.showMessage("dimensium.obj.limit", MIEX_LIMIT);
                    }
                },
                () -> finishCapture(world, sel, origin, textures, stream, region, valid, cancel),
                cancel);
    }

    private static void finishCapture(
            World world,
            SelectionState sel,
            Vec3DInt origin,
            ObjTextures textures,
            ObjStream stream,
            MiExExport region,
            java.util.function.BooleanSupplier valid,
            Runnable cancel) {
        textures.light(0);
        textures.batch.begin(null);
        var entities = new ObjEntities();
        if (stream.includeObj) entities.capture(world, sel, origin, textures);
        if (stream.empty()) {
            stream.abort();
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.empty");
            return;
        }
        Map<Integer, String> names = new TreeMap<>();
        Runnable write = () -> {
            StatusBar.INSTANCE.showMessage("dimensium.obj.busy");
            portable = region != null;
            writing = stream.finish(names, region, entities);
        };
        if (!stream.includeObj) {
            write.run();
            return;
        }
        for (Object entry : Block.blockRegistry) {
            if (entry instanceof Block b) names.put(Block.getIdFromBlock(b), Block.blockRegistry.getNameForObject(b));
        }
        textures.effects.record(world, valid, write, cancel);
    }

    private static void collisionShape(
            World world, Block block, Vec3DInt at, int x, int y, int z, int rgb, List<TileVisuals.Box> boxes) {
        var query = AxisAlignedBB.getBoundingBox(at.x(), at.y(), at.z(), at.x() + 1, at.y() + 1, at.z() + 1);
        var bounds = new ArrayList<AxisAlignedBB>();
        try {
            block.addCollisionBoxesToList(world, at.x(), at.y(), at.z(), query, bounds, null);
        } catch (RuntimeException | LinkageError unsupported) {
            // Some blocks require an entity or a renderer. Keep the material fallback.
            return;
        }
        collisionBoxes(bounds, at, x, y, z, rgb, boxes);
    }

    private static int pixel(double value) {
        return (int) Math.round(Math.max(0, Math.min(1, value)) * 16);
    }

    static void collisionBoxes(
            List<AxisAlignedBB> bounds, Vec3DInt at, int x, int y, int z, int rgb, List<TileVisuals.Box> boxes) {
        if (bounds.isEmpty() || bounds.size() > 128) return;
        var unique = new java.util.LinkedHashSet<TileVisuals.Box>();
        for (var b : bounds) {
            if (b == null || !Double.isFinite(b.minX + b.minY + b.minZ + b.maxX + b.maxY + b.maxZ)) continue;
            int a = pixel(b.minX - at.x()), c = pixel(b.minY - at.y()), d = pixel(b.minZ - at.z());
            int u = pixel(b.maxX - at.x()), v = pixel(b.maxY - at.y()), w = pixel(b.maxZ - at.z());
            if (a < u && c < v && d < w)
                unique.add(new TileVisuals.Box(x + a, y + c, z + d, x + u, y + v, z + w, "", 0, rgb));
        }
        boxes.addAll(unique);
    }

    private static int color(Block block, int meta) {
        int rgb = block == null ? -1 : BlockColorCache.INSTANCE.blockColor(Block.getIdFromBlock(block), meta);
        return rgb < 0 ? 0x999999 : rgb;
    }

    public static void poll() {
        var finished = writing;
        if (finished == null || !finished.isDone()) return;
        writing = null;
        try {
            var folder = finished.join();
            var name = folder.getFileName();
            StatusBar.INSTANCE.showMessage(
                    portable ? "dimensium.miex.ok" : "dimensium.obj.ok",
                    name == null ? folder.toString() : name.toString());
            var parent = folder.getParent();
            if (parent != null) EditorFiles.exported(parent);
        } catch (java.util.concurrent.CompletionException e) {
            Dimensium.logger.warn("Selection export failed", e);
            StatusBar.INSTANCE.showMessage(portable ? "dimensium.miex.failed" : "dimensium.obj.failed");
        }
    }

    static void write(List<TileVisuals.Box> boxes, Writer obj, Writer mtl) throws IOException {
        write(boxes, obj, mtl, new ObjTextures());
    }

    static final int[] SIDES = {4, 5, 0, 1, 2, 3};
    private static final int[][] CROSSED = {{0, 5, 7, 2}, {4, 1, 3, 6}};

    static void write(List<TileVisuals.Box> boxes, Writer obj, Writer mtl, ObjTextures textures) throws IOException {
        writeBatch(boxes, obj, mtl, textures.batch, new Cursor());
    }

    private static boolean coil(Block block) {
        String name = Block.blockRegistry.getNameForObject(block);
        return MetallicBlocks.coil(block)
                || name != null && MetallicBlocks.coilId(name.toLowerCase(java.util.Locale.ROOT));
    }

    private static ObjBatch.Host host(
            Vec3DInt source, String object, String label, boolean metal, Block block, boolean glass) {
        return new ObjBatch.Host(
                object,
                label,
                metal,
                glass && !metal && block.getMaterial() == net.minecraft.block.material.Material.glass,
                source);
    }

    private static ObjBatch.Host partOwner(
            Vec3DInt source,
            String object,
            Block block,
            int meta,
            Set<String> metals,
            Map<Integer, String> labels,
            boolean glass) {
        String label =
                labels.computeIfAbsent((Block.getIdFromBlock(block) << 16) | meta, k -> materialLabel(block, meta));
        return host(source, object, label, metallic(metals, block, meta), block, glass);
    }

    private static boolean metallic(Set<String> metals, Block block, int meta) {
        return !metals.isEmpty()
                && (metals.contains(Block.blockRegistry.getNameForObject(block) + ":" + meta)
                        || metals.contains(Block.getIdFromBlock(block) + ":" + meta));
    }

    private static String materialLabel(Block block, int meta) {
        String name;
        try {
            name = new net.minecraft.item.ItemStack(block, 1, meta).getDisplayName();
        } catch (RuntimeException | LinkageError missingItem) {
            name = Block.blockRegistry.getNameForObject(block);
        }
        if (name == null || name.trim().isEmpty()) return "Block";
        String label = name.replaceAll("§.", "").replaceAll("[^\\p{L}\\p{N}_-]+", "_");
        return label.isEmpty() ? "Block" : label.substring(0, Math.min(50, label.length()));
    }

    static final class Cursor {

        int vt = 1, base = 1;
        String previous = "", object = "blocks";
        boolean header;
        final HashSet<String> materials = new HashSet<>();
        final HashSet<Integer> anonymous = new HashSet<>();

        @Desugar
        private record Point(long x, long y, long z) {}

        private final Map<Point, Integer> positions = new java.util.HashMap<>();
        private final Map<String, Integer> counts = new java.util.HashMap<>();
        private final HashSet<String> used = new HashSet<>();
        private ObjBatch.Host owner;

        @Desugar
        record Label(String base, boolean metallic, boolean glass) {}

        final Map<Integer, Map<Label, String>> names = new java.util.HashMap<>();

        void begin(Writer obj, ObjBatch.Host host, String fallback) throws IOException {
            String target = host == null ? fallback : host.object();
            // Optimised export names all blocks alike. Retain indices when switching the
            // material inside the same block, and release them at each block boundary.
            if (!object.equals(target)
                    || (host != owner
                            && (host == null
                                    || owner == null
                                    || (target.equals("blocks")
                                            && (host.source() == null
                                                    || !host.source().equals(owner.source())))))) positions.clear();
            owner = host;
            if (!object.equals(target)) {
                object = target;
                obj.write("o " + target + "\n");
                previous = "";
            }
        }

        // UVs stay per corner. Faces within one source block share only position indices.
        int vertex(Writer obj, double x, double y, double z) throws IOException {
            String position = (x + 0.0) + " " + (y + 0.0) + " " + (z + 0.0);
            if (owner != null) {
                // Adjacent model faces can reach the same position through different floating-point transforms.
                var key = new Point(Math.round(x * 1e6), Math.round(y * 1e6), Math.round(z * 1e6));
                Integer existing = positions.putIfAbsent(key, base);
                if (existing != null) return existing;
            }
            obj.write("v " + position + "\n");
            return base++;
        }

        String material(int texture) {
            if (owner == null) {
                anonymous.add(texture);
                return texture == 0 ? "untextured" : "t" + texture;
            }
            var mapped = names.computeIfAbsent(texture, k -> new java.util.LinkedHashMap<>());
            return mapped.computeIfAbsent(new Label(owner.label(), owner.metallic(), owner.glass()), label -> {
                String root = label.base();
                String name;
                do {
                    int count = counts.merge(root, 1, Integer::sum);
                    name = count == 1 ? root : root + "-" + count;
                } while (name.matches("[tc][0-9]+|untextured") || !used.add(name));
                return name;
            });
        }
    }

    static void writeBatch(List<TileVisuals.Box> boxes, Writer obj, Writer mtl, ObjBatch textures, Cursor cursor)
            throws IOException {
        int vt = cursor.vt;
        int boxIndex = 0;
        ObjBatch.Host host = null;
        if (!cursor.header) {
            obj.write("mtllib selection.mtl\no blocks\n");
            cursor.header = true;
        }
        var materials = cursor.materials;
        for (var box : boxes) {
            host = textures.boxOwners.getOrDefault(boxIndex++, host);
            cursor.begin(obj, host, "blocks");
            int hidden = textures.hidden.getOrDefault(box, 0);
            if (hidden == 63) continue;
            int rgb = box.rgb();
            boolean untextured = false;
            for (int side = 0; side < 6; side++)
                if ((hidden & (1 << side)) == 0 && textures.face(box, side) == 0) untextured = true;
            String plain = host == null || !untextured ? "c" + rgb : cursor.material(-1 - (rgb & 0xffffff));
            if (untextured && materials.add(plain)) {
                mtl.write("newmtl " + plain
                        + "\nKd "
                        + ((rgb >> 16 & 255) / 255f)
                        + " "
                        + ((rgb >> 8 & 255) / 255f)
                        + " "
                        + ((rgb & 255) / 255f)
                        + "\n");
                if (host != null) ObjTextures.surface(mtl, host.metallic(), host.glass());
            }

            var mesh = textures.trimmed.getOrDefault(box, box.mesh());
            if (mesh != null && !mesh.triangles().isEmpty()) {
                var removed = textures.hiddenTriangles.get(box);
                int triangle = 0;
                for (var face : mesh.triangles()) {
                    if (removed != null && removed.get(triangle++)) continue;
                    int texture = textures.face(box, face.side());
                    String material = texture == 0 ? plain : cursor.material(texture);
                    if (!cursor.previous.equals(material)) obj.write("usemtl " + material + "\n");
                    cursor.previous = material;
                    StringBuilder indices = new StringBuilder("f");
                    for (int i = 0; i < 3; i++) {
                        var p = face.vertex(i);
                        indices.append(' ')
                                .append(cursor.vertex(
                                        obj,
                                        Math.floorDiv(box.x(), 16) + p.x(),
                                        Math.floorDiv(box.y(), 16) + p.y(),
                                        Math.floorDiv(box.z(), 16) + p.z()));
                        if (texture != 0) {
                            obj.write("vt " + p.u(face.side()) + " " + (1 - p.v(face.side())) + "\n");
                            indices.append('/').append(vt++);
                        }
                    }
                    obj.write(indices + "\n");
                }
                continue;
            }
            int[] corners = new int[8];
            for (int i = 0; i < 8; i++) {
                double x = ((i & 1) == 0 ? box.x() : box.maxX()) / 16.0;
                double y = ((i & 2) == 0 ? box.y() : box.maxY()) / 16.0;
                double z = ((i & 4) == 0 ? box.z() : box.maxZ()) / 16.0;
                corners[i] = cursor.vertex(obj, x, y, z);
            }
            boolean plant = textures.plants.contains(box);
            int[][] faces = plant ? CROSSED : FACES;
            for (int j = 0; j < faces.length; j++) {
                int side = plant ? 3 : SIDES[j];
                if ((hidden & (1 << side)) != 0) continue;
                int texture = textures.face(box, side);
                String material = texture == 0 ? plain : cursor.material(texture);
                if (!cursor.previous.equals(material)) obj.write("usemtl " + material + "\n");
                cursor.previous = material;
                var indices = new StringBuilder("f");
                for (int index : faces[j]) {
                    indices.append(' ').append(corners[index]);
                    if (texture == 0) continue;
                    var p = new LittleMesh.Vertex(
                            ((index & 1) == 0 ? box.x() & 15 : (box.maxX() - 1 & 15) + 1) / 16.0,
                            ((index & 2) == 0 ? box.y() & 15 : (box.maxY() - 1 & 15) + 1) / 16.0,
                            ((index & 4) == 0 ? box.z() & 15 : (box.maxZ() - 1 & 15) + 1) / 16.0);
                    var panel = textures.panels.get(box);
                    int source = side;
                    if (panel != null) {
                        source = panel.sourceSide(side);
                        p = panel.local(p);
                    }
                    obj.write("vt " + p.u(source) + " " + (1 - p.v(source)) + "\n");
                    indices.append('/').append(vt++);
                }
                obj.write(indices + "\n");
            }
        }
        cursor.vt = vt;
    }

    private static boolean solid(Block block, int meta) {
        return block.getRenderType() == 0
                && block.isOpaqueCube()
                && block.renderAsNormalBlock()
                && !block.hasTileEntity(meta);
    }

    private static final TileVisuals.Box FULL = new TileVisuals.Box(0, 0, 0, 16, 16, 16, "", 0, 0);

    private static int emitted(Block part, PartAccess access, Vec3DInt at) {
        try {
            return part.getLightValue(access, at.x(), at.y(), at.z());
        } catch (RuntimeException | LinkageError unsupported) {
            return part.getLightValue();
        }
    }

    private static int partLight(TileVisuals.Box piece, Block part, PartAccess access, Vec3DInt at, int fallback) {
        int light = fallback;
        if (part == null || part == net.minecraft.init.Blocks.air) {
            var icons = MicroMaterialIcons.lookup(piece.material());
            if (icons != null) light = icons.light();
        } else if (access != null && piece.wire() == null) {
            light = emitted(part, access, at);
        } else if (piece.wire() != null) light = 0;
        return Math.max(0, Math.min(15, light));
    }

    private static boolean opaquePart(TileVisuals.Box box) {
        if (box.wire() != null) return false;
        Block material = Block.getBlockFromName(box.material());
        if (material != null && material != net.minecraft.init.Blocks.air) return solid(material, box.meta());
        var icons = MicroMaterialIcons.lookup(box.material());
        return icons != null && icons.opaque();
    }

    private static List<TileVisuals.Box> multipartOccluders(List<TileVisuals.Box> parts) {
        if (parts.stream().noneMatch(box -> box.wire() != null)) return parts;
        var result = new ArrayList<TileVisuals.Box>();
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            if (part.wire() == null) result.add(part);
            else {
                result.addAll(part.wire().covers());
                i += part.wire().boxes() - 1;
            }
        }
        return result;
    }

    private static int hiddenFaces(
            World world,
            SelectionState selection,
            Vec3DInt at,
            Map<Vec3DInt, ObjSubfaces> coverage,
            ObjSubfaces[] neighbours) {
        int mask = 0;
        for (int side = 0; side < 6; side++) {
            var d = net.minecraftforge.common.util.ForgeDirection.getOrientation(side);
            var p = at.plus(d.offsetX, d.offsetY, d.offsetZ);
            if (p.y() < 0 || p.y() > 255 || !selection.contains(p) || !world.blockExists(p.x(), p.y(), p.z())) continue;
            Block adjacent = world.getBlock(p.x(), p.y(), p.z());
            int meta = world.getBlockMetadata(p.x(), p.y(), p.z());
            if (solid(adjacent, meta)) {
                mask |= 1 << side;
                continue;
            }
            if (!adjacent.hasTileEntity(meta)) continue;
            var tile = world.getTileEntity(p.x(), p.y(), p.z());
            if (tile == null
                    || !(TileSnapshots.LITTLE.equals(tile.getClass().getName())
                            || TileSnapshots.ARCH.equals(tile.getClass().getName())
                            || MultipartTiles.isMultipart(tile.getClass()))) continue;
            var grid = coverage.get(p);
            if (grid == null) {
                var visual = TileVisuals.describe(tile);
                if (visual == null) continue;
                var neighbourParts = visual.shape() == null ? visual.parts() : TileVisuals.INSTANCE.geometry(visual);
                // Wire bounds can include simplified arms. Use only the model's actual covers.
                if (MultipartTiles.isMultipart(tile.getClass())) neighbourParts = multipartOccluders(neighbourParts);
                // Collision boxes or a default block are unsafe as occluders.
                if (visual.shape() != null && neighbourParts.stream().anyMatch(part -> part.mesh() == null)) continue;
                grid = ObjSubfaces.occupancy(neighbourParts, SelectionExport::opaquePart);
                if (coverage.size() >= 1024)
                    coverage.remove(coverage.keySet().iterator().next());
                coverage.put(p, grid);
            }
            if (neighbours != null) neighbours[side] = grid;
            if (grid.covers(side, FULL)) mask |= 1 << side;
        }
        return mask;
    }
}
