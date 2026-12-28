/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

/** Render-only materials. Never supplied to a world or used to validate an edit. */
@SideOnly(Side.CLIENT)
public final class TileVisuals {

    public static final TileVisuals INSTANCE = new TileVisuals();
    private final Map<Integer, Visual> handles = new LinkedHashMap<>();
    private int boxes;

    private TileVisuals() {}

    @Desugar
    public record Box(
            int x, int y, int z, int maxX, int maxY, int maxZ, String material, int meta, int rgb, LittleMesh mesh) {

        public Box(int x, int y, int z, int maxX, int maxY, int maxZ, String material, int meta, int rgb) {
            this(x, y, z, maxX, maxY, maxZ, material, meta, rgb, null);
        }

        int[] bounds() {
            return new int[] {x, y, z, maxX, maxY, maxZ};
        }

        public void prepare() {
            if (mesh != null && mesh.triangles().isEmpty()) mesh.prepare(bounds());
        }

        Box transform(TileTransform transform) {
            int[] a = transform.map(new int[] {x, y, z}, 16), b = transform.map(new int[] {maxX, maxY, maxZ}, 16);
            return new Box(
                    Math.min(a[0], b[0]),
                    Math.min(a[1], b[1]),
                    Math.min(a[2], b[2]),
                    Math.max(a[0], b[0]),
                    Math.max(a[1], b[1]),
                    Math.max(a[2], b[2]),
                    material,
                    meta,
                    rgb,
                    mesh == null ? null : mesh.turn(bounds(), transform));
        }
    }

    @Desugar
    public record Visual(String block, List<Box> parts, NBTTagCompound shape, boolean simple, boolean linked) {

        public Visual(String block, List<Box> parts, NBTTagCompound shape, boolean simple) {
            this(block, parts, shape, simple, false);
        }

        Visual(String block, List<Box> parts, NBTTagCompound shape) {
            this(block, parts, shape, false);
        }

        public Visual transform(int code) {
            if (simple && TileTransform.detailed(code)) {
                List<int[]> boxes = new ArrayList<>(parts.size());
                List<LittleMesh> cuts = new ArrayList<>(parts.size());
                for (Box b : parts) {
                    boxes.add(b.bounds());
                    cuts.add(b.mesh);
                }
                var rotated = MicroRotation.rotate(boxes, cuts, code);
                if (rotated != null) {
                    List<Box> result = new ArrayList<>(rotated.size());
                    for (var piece : rotated) {
                        var b = piece.bounds();
                        var p = parts.get(piece.source());
                        result.add(new Box(
                                b[0],
                                b[1],
                                b[2],
                                b[3],
                                b[4],
                                b[5],
                                p.material,
                                p.meta,
                                p.rgb,
                                piece.shape() == null ? null : LittleMesh.read(piece.shape())));
                    }
                    return new Visual(block, result, null, true, linked);
                }
            }
            code = TileTransform.orthogonal(code);
            if (code <= 0 || code >= 48) return this;
            var orientation = new TileTransform(code);
            if (shape != null) {
                var out = (NBTTagCompound) shape.copy();
                orientation.architecture(out);
                return new Visual(block, parts, out);
            }
            List<Box> mapped = new ArrayList<>(parts.size());
            for (Box box : parts) mapped.add(box.transform(orientation));
            return new Visual(block, mapped, null);
        }
    }

    private final Map<Long, Visual> rotated = new LinkedHashMap<>();
    private int rotatedBoxes;
    private final AtomicLong revision = new AtomicLong();

    public long revision() {
        return revision.get();
    }

    public void clear() {
        revision.incrementAndGet();
        rotated.clear();
        rotatedBoxes = 0;
        handles.clear();
        boxes = 0;
    }

    public boolean linked(int key) {
        var source = handles.get(key);
        return source != null && source.linked();
    }

    public Visual find(int key, int code) {
        Visual source = handles.get(key);
        if (source == null || code == 0) return source;
        long cacheKey = ((long) key << 32) | code;
        var hit = rotated.get(cacheKey);
        if (hit != null) return hit;
        var visual = source.transform(code);
        rotated.put(cacheKey, visual);
        rotatedBoxes += visual.parts.size();
        var it = rotated.values().iterator();
        while (rotated.size() > 4096 || rotatedBoxes > 65536) {
            rotatedBoxes -= it.next().parts.size();
            it.remove();
        }
        return visual;
    }

    public static Visual material(Block target, int code, int value) {
        String name = Block.blockRegistry.getNameForObject(target);
        if (code == TileMaterial.RGB)
            return new Visual(
                    name,
                    Collections.singletonList(new Box(0, 0, 0, 16, 16, 16, "minecraft:quartz_block", 0, value)),
                    null);
        return new Visual(name, Collections.emptyList(), TileMaterial.shapeTag(value));
    }

    private void put(int key, Visual visual) {
        if (visual == null || key <= 0) return;
        var old = handles.put(key, visual);
        revision.incrementAndGet();
        if (old != null) {
            boxes -= old.parts.size();
            rotated.clear();
            rotatedBoxes = 0;
        }
        boxes += visual.parts.size();
        var it = handles.values().iterator();
        while (handles.size() > TileArchive.MAX_TILES || boxes > 131072) {
            boxes -= it.next().parts.size();
            it.remove();
        }
    }

    public void capture(int key, TileEntity tile) {
        put(key, describe(tile));
    }

    static Visual describe(TileEntity tile) {
        String type = tile.getClass().getName();
        if (!TileSnapshots.LITTLE.equals(type) && !TileSnapshots.ARCH.equals(type)) return null;
        try {
            var tag = TileSnapshots.extract(tile, false);
            if (tag != null) return decode(Block.blockRegistry.getNameForObject(tile.getBlockType()), type, tag);
        } catch (RuntimeException e) {
            Dimensium.logger.debug("Could not preview {}", type, e);
        }
        return null;
    }

    public void load(int first, int count, byte[] archive) {
        if (first < 1) return;
        for (var entry : read(archive, count).entrySet()) put(first + entry.getKey() - 1, entry.getValue());
    }

    public static net.minecraft.nbt.NBTTagList entries(byte[] archive, int count) throws IOException {
        if (archive == null
                || archive.length <= 32
                || archive.length > TileArchive.MAX_BYTES
                || count < 1
                || count > TileArchive.MAX_TILES) throw new IOException("Invalid tile preview size");
        var root = TileArchive.readBody(archive);
        var entries = root.getTagList("tiles", 10);
        if (root.getInteger("version") != 1 || entries.tagCount() != count)
            throw new IOException("Invalid tile preview");
        return entries;
    }

    public static Map<Integer, Visual> read(byte[] archive, int count) {
        try {
            var entries = entries(archive, count);
            Map<Integer, Visual> result = new HashMap<>();
            for (int i = 0; i < count; i++) {
                var entry = entries.getCompoundTagAt(i);
                Visual decoded =
                        decode(entry.getString("block"), entry.getString("type"), entry.getCompoundTag("data"));
                if (decoded != null) result.put(i + 1, decoded);
            }
            return result;
        } catch (IOException | RuntimeException e) {
            return Collections.emptyMap();
        }
    }

    static Visual decode(String block, String type, NBTTagCompound data) {
        if (TileSnapshots.ARCH.equals(type)) {
            if (!data.hasKey("Shape", 99)
                    || !data.hasKey("BaseName", 8)
                    || (data.getByte("side") & 255) >= 6
                    || (data.getByte("turn") & 255) >= 4) return null;
            var shape = TileSnapshots.fields(
                    data, "Shape", "BaseName", "BaseData", "Name2", "Data2", "side", "turn", "offsetX", "Disconnected");
            return new Visual(block, Collections.emptyList(), shape);
        }
        if (!TileSnapshots.LITTLE.equals(type) || !LittleTileLinks.supported(data)) return null;
        boolean simple = true, linked = false;
        List<Box> result = new ArrayList<>();
        for (int i = 0; i < data.getInteger("tilesCount"); i++) {
            var part = data.getCompoundTag("t" + i);
            simple &= MicroRotation.supported(part);
            linked |= part.getBoolean("isStructure");
            int size = part.getInteger("bSize");
            if (size < 1 || size > 4096 - result.size()) return null;
            for (int j = 0; j < size; j++) {
                String key = "bBox" + j;
                int x = part.getInteger(key + "minX"),
                        y = part.getInteger(key + "minY"),
                        z = part.getInteger(key + "minZ");
                int a = part.getInteger(key + "maxX"),
                        b = part.getInteger(key + "maxY"),
                        c = part.getInteger(key + "maxZ");
                if (x < 0 || y < 0 || z < 0 || a > 16 || b > 16 || c > 16 || a <= x || b <= y || c <= z) return null;
                result.add(new Box(
                        x,
                        y,
                        z,
                        a,
                        b,
                        c,
                        part.getString("block"),
                        part.getInteger("meta"),
                        part.hasKey("color") ? part.getInteger("color") & 0xffffff : -1,
                        LittleMesh.read(part)));
            }
        }
        return new Visual(block, result, null, simple, linked);
    }
}
