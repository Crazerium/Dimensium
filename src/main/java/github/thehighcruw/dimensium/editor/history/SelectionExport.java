/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.google.gson.Gson;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.blueprint.ArchitectureThumbnail;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

/** Snapshot on the game thread. The writer never touches a world, registry or renderer. */
public final class SelectionExport {

    private static final int LIMIT = 100000;
    private static CompletableFuture<Path> writing;
    private static final int[][] FACES = {
        {0, 4, 6, 2}, {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 2, 3, 1}, {4, 5, 7, 6}
    };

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
        if (sel.size() > LIMIT) {
            StatusBar.INSTANCE.showMessage("dimensium.obj.limit", LIMIT);
            return;
        }
        var mc = Minecraft.getMinecraft();
        var world = mc.theWorld;
        var origin = sel.min();
        long revision = sel.renderVersion;
        var coords = sel.getSelectedBlocks().iterator();
        List<TileVisuals.Box> boxes = new ArrayList<>();
        var textures = new ObjTextures();
        var region = miex ? new MiExExport() : null;
        var shapeCache = new java.util.HashMap<net.minecraft.nbt.NBTTagCompound, List<TileVisuals.Box>>();
        BlockColorCache.INSTANCE.init();
        EditorWork.start(
                sel.size(),
                () -> world == mc.theWorld && sel.renderVersion == revision,
                index -> {
                    var at = SelectionState.unpack(coords.next());
                    if (!world.blockExists(at.x(), at.y(), at.z())) {
                        EditorWork.cancel();
                        StatusBar.INSTANCE.showMessage("dimensium.obj.unloaded");
                        return;
                    }
                    Block block = world.getBlock(at.x(), at.y(), at.z());
                    if (Block.getIdFromBlock(block) == 0) return;
                    int meta = world.getBlockMetadata(at.x(), at.y(), at.z());
                    var relative = at.minus(origin);
                    int x = relative.x() * 16, y = relative.y() * 16, z = relative.z() * 16;
                    var tile = block.hasTileEntity(meta) ? world.getTileEntity(at.x(), at.y(), at.z()) : null;
                    var visual = tile == null ? null : TileVisuals.describe(tile);
                    int start = boxes.size();
                    if (visual != null) {
                        var parts = visual.shape() == null
                                ? visual.parts()
                                : shapeCache.computeIfAbsent(visual.shape(), ArchitectureThumbnail::boxes);
                        for (var b : parts) {
                            int rgb = b.rgb() < 0 ? color(Block.getBlockFromName(b.material()), b.meta()) : b.rgb();
                            b.prepare();
                            boxes.add(new TileVisuals.Box(
                                    x + b.x(),
                                    y + b.y(),
                                    z + b.z(),
                                    x + b.maxX(),
                                    y + b.maxY(),
                                    z + b.maxZ(),
                                    "",
                                    0,
                                    rgb,
                                    b.mesh()));
                            if (b.rgb() < 0)
                                textures.capture(
                                        boxes.get(boxes.size() - 1),
                                        Block.getBlockFromName(b.material()),
                                        b.meta(),
                                        false);
                        }
                    }
                    if (boxes.size() == start) {
                        int rgb = color(block, meta);
                        if (!block.isOpaqueCube() || !block.renderAsNormalBlock())
                            collisionShape(world, block, at, x, y, z, rgb, boxes);
                        if (boxes.size() == start)
                            boxes.add(new TileVisuals.Box(x, y, z, x + 16, y + 16, z + 16, "", 0, rgb));
                        for (int i = start; i < boxes.size(); i++) textures.capture(boxes.get(i), block, meta, true);
                    }
                    if (region != null) {
                        var biome = world.getBiomeGenForCoords(at.x(), at.z());
                        region.sampleBiome(biome, at.x(), at.y(), at.z());
                        region.add(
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
                    }
                    if (boxes.size() > LIMIT) {
                        EditorWork.cancel();
                        StatusBar.INSTANCE.showMessage("dimensium.obj.limit", LIMIT);
                    }
                },
                () -> {
                    if (boxes.isEmpty()) {
                        StatusBar.INSTANCE.showMessage("dimensium.clipboard.empty");
                        return;
                    }
                    Map<Integer, String> names = new TreeMap<>();
                    for (Object entry : Block.blockRegistry) {
                        if (entry instanceof Block b)
                            names.put(Block.getIdFromBlock(b), Block.blockRegistry.getNameForObject(b));
                    }
                    Path root = mc.mcDataDir.toPath().resolve("dimensium/exports");
                    StatusBar.INSTANCE.showMessage("dimensium.obj.busy");
                    portable = miex;
                    writing = CompletableFuture.supplyAsync(() -> {
                        try {
                            Files.createDirectories(root);
                            Path folder = Files.createTempDirectory(root, "selection-");
                            try (var obj = Files.newBufferedWriter(folder.resolve("selection.obj"));
                                    var mtl = Files.newBufferedWriter(folder.resolve("selection.mtl"));
                                    var ids = Files.newBufferedWriter(folder.resolve("block-ids.json"))) {
                                textures.write(folder, mtl);
                                write(boxes, obj, mtl, textures);
                                new Gson().toJson(names, ids);
                            }
                            if (region != null) region.write(folder);
                            return folder;
                        } catch (IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    });
                },
                () -> StatusBar.INSTANCE.showMessage("dimensium.work.cancelled"));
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
        if (writing == null || !writing.isDone()) return;
        try {
            StatusBar.INSTANCE.showMessage(
                    portable ? "dimensium.miex.ok" : "dimensium.obj.ok",
                    writing.join().getFileName().toString());
        } catch (java.util.concurrent.CompletionException e) {
            Dimensium.logger.warn("Selection export failed", e);
            StatusBar.INSTANCE.showMessage(portable ? "dimensium.miex.failed" : "dimensium.obj.failed");
        } finally {
            writing = null;
        }
    }

    static void write(List<TileVisuals.Box> boxes, Writer obj, Writer mtl) throws IOException {
        write(boxes, obj, mtl, new ObjTextures());
    }

    private static final int[] SIDES = {4, 5, 0, 1, 2, 3};
    private static final int[][] CROSSED = {{0, 5, 7, 2}, {4, 1, 3, 6}};

    static void write(List<TileVisuals.Box> boxes, Writer obj, Writer mtl, ObjTextures textures) throws IOException {
        int vt = 1;
        String previous = "";
        obj.write("mtllib selection.mtl\n");
        var materials = new HashSet<Integer>();
        int base = 1;
        for (var box : boxes) {
            int rgb = box.rgb();
            if (materials.add(rgb)) {
                mtl.write("newmtl c" + rgb
                        + "\nKd "
                        + ((rgb >> 16 & 255) / 255f)
                        + " "
                        + ((rgb >> 8 & 255) / 255f)
                        + " "
                        + ((rgb & 255) / 255f)
                        + "\n");
            }

            if (box.mesh() != null && !box.mesh().triangles().isEmpty()) {
                for (var face : box.mesh().triangles()) {
                    int texture = textures.face(box, face.side());
                    String material = texture == 0 ? "c" + rgb : "t" + texture;
                    if (!previous.equals(material)) obj.write("usemtl " + material + "\n");
                    previous = material;
                    StringBuilder indices = new StringBuilder("f");
                    for (int i = 0; i < 3; i++) {
                        var p = face.vertex(i);
                        indices.append(' ').append(base + i);
                        if (texture != 0) {
                            obj.write("vt " + p.u(face.side()) + " " + (1 - p.v(face.side())) + "\n");
                            indices.append('/').append(vt++);
                        }
                        obj.write("v " + (Math.floorDiv(box.x(), 16) + p.x())
                                + " "
                                + (Math.floorDiv(box.y(), 16) + p.y())
                                + " "
                                + (Math.floorDiv(box.z(), 16) + p.z())
                                + "\n");
                    }
                    obj.write(indices + "\n");
                    base += 3;
                }
                continue;
            }
            for (int i = 0; i < 8; i++) {
                double x = ((i & 1) == 0 ? box.x() : box.maxX()) / 16.0;
                double y = ((i & 2) == 0 ? box.y() : box.maxY()) / 16.0;
                double z = ((i & 4) == 0 ? box.z() : box.maxZ()) / 16.0;
                obj.write("v " + x + " " + y + " " + z + "\n");
            }
            boolean plant = textures.plant(box);
            int[][] faces = plant ? CROSSED : FACES;
            for (int j = 0; j < faces.length; j++) {
                int side = plant ? 3 : SIDES[j];
                int texture = textures.face(box, side);
                String material = texture == 0 ? "c" + rgb : "t" + texture;
                if (!previous.equals(material)) obj.write("usemtl " + material + "\n");
                previous = material;
                var indices = new StringBuilder("f");
                for (int index : faces[j]) {
                    indices.append(' ').append(base + index);
                    if (texture == 0) continue;
                    var p = new LittleMesh.Vertex(
                            ((index & 1) == 0 ? box.x() & 15 : (box.maxX() - 1 & 15) + 1) / 16.0,
                            ((index & 2) == 0 ? box.y() & 15 : (box.maxY() - 1 & 15) + 1) / 16.0,
                            ((index & 4) == 0 ? box.z() & 15 : (box.maxZ() - 1 & 15) + 1) / 16.0);
                    obj.write("vt " + p.u(side) + " " + (1 - p.v(side)) + "\n");
                    indices.append('/').append(vt++);
                }
                obj.write(indices + "\n");
            }
            base += 8;
        }
    }
}
