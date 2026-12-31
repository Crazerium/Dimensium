/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.blueprint.ArchitectureThumbnail;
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
            int x,
            int y,
            int z,
            int maxX,
            int maxY,
            int maxZ,
            String material,
            int meta,
            int rgb,
            LittleMesh mesh,
            WirePreview wire) {

        public Box(
                int x,
                int y,
                int z,
                int maxX,
                int maxY,
                int maxZ,
                String material,
                int meta,
                int rgb,
                LittleMesh mesh) {
            this(x, y, z, maxX, maxY, maxZ, material, meta, rgb, mesh, null);
        }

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
                    mesh == null ? null : mesh.turn(bounds(), transform),
                    wire == null ? null : wire.transform(transform));
        }
    }

    @Desugar
    public record Visual(
            String block,
            List<Box> parts,
            NBTTagCompound shape,
            boolean simple,
            boolean linked,
            int itemMeta,
            int lampPose) {

        public Visual(
                String block, List<Box> parts, NBTTagCompound shape, boolean simple, boolean linked, int itemMeta) {
            this(block, parts, shape, simple, linked, itemMeta, -1);
        }

        public Visual(String block, List<Box> parts, NBTTagCompound shape, boolean simple, boolean linked) {
            this(block, parts, shape, simple, linked, -1);
        }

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
            if (lampPose >= 0) {
                var tag = new NBTTagCompound();
                tag.setInteger("Facing", lampPose % 4);
                int mount = LampFixture.rotateArc(tag, lampPose / 4, orientation);
                return PartGeometry.arc(block, mount, tag.getInteger("Facing"));
            }
            if (shape != null) {
                var out = (NBTTagCompound) shape.copy();
                orientation.architecture(out);
                return new Visual(block, parts, out);
            }
            List<Box> mapped = new ArrayList<>(parts.size());
            for (Box box : parts) mapped.add(box.transform(orientation));
            return new Visual(block, mapped, null, false, linked, itemMeta);
        }
    }

    private final Map<Long, Visual> rotated = new LinkedHashMap<>();
    private int rotatedBoxes;
    private final Map<NBTTagCompound, List<Box>> shapeGeometry = new LinkedHashMap<>();

    private final Map<Integer, List<Box>> lampGeometry = new HashMap<>();

    public List<Box> geometry(Visual visual) {
        if (visual.lampPose() >= 0) {
            return lampGeometry.computeIfAbsent(
                    visual.lampPose(), pose -> ObjModels.arcPreview(pose / 4, pose % 4, visual.parts()));
        }
        var shape = visual.shape();
        if (shape == null) return visual.parts();
        if (shapeGeometry.size() >= 512 && !shapeGeometry.containsKey(shape))
            shapeGeometry.remove(shapeGeometry.keySet().iterator().next());
        return shapeGeometry.computeIfAbsent(shape, ArchitectureThumbnail::boxes);
    }

    private final AtomicLong revision = new AtomicLong();

    public long revision() {
        return revision.get();
    }

    public void clearGeometry() {
        WirePreview.clear();
        MicroMaterialIcons.clear();
        lampGeometry.clear();
        shapeGeometry.clear();
        revision.incrementAndGet();
        rotated.clear();
        rotatedBoxes = 0;
    }

    public void clear() {
        clearGeometry();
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

    public static Visual material(Block target, int code, int value, int meta) {
        String name = Block.blockRegistry.getNameForObject(target);
        if (code == TileMaterial.EMPTY_FIXTURE) {
            String type = TileMaterial.defaultTile(target.getClass().getName());
            if (LampFixture.directional(type)) {
                if (LampFixture.ARC.equals(type) && meta >= 0 && meta < 6) {
                    var data = new NBTTagCompound();
                    int mount = value > 0 && value < 48
                            ? LampFixture.rotateArc(data, meta, new TileTransform(value))
                            : meta;
                    return PartGeometry.arc(name, mount, data.getInteger("Facing"));
                }
                int side = LampFixture.ELECTRIC.equals(type) ? 1 : 3;
                if (value > 0 && value < 48 && side >= 0 && side < 6) side = new TileTransform(value).facing(side);
                return lamp(name, !TileSnapshots.FLOOD.equals(type), side);
            }
            return null;
        }
        if (code == TileMaterial.RGB)
            return new Visual(
                    name,
                    Collections.singletonList(new Box(0, 0, 0, 16, 16, 16, TileMaterial.colorMaterial(), 0, value)),
                    null);
        return new Visual(name, Collections.emptyList(), TileMaterial.shapeTag(value, code));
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
        put(
                key,
                bounded(
                        Block.blockRegistry.getNameForObject(tile.getBlockType()),
                        tile.getBlockMetadata(),
                        MultipartTiles.isMultipart(tile.getClass())
                                ? MultipartTiles.TYPE
                                : GridSnapshot.tileClass(tile.getClass()),
                        TileBounds.capture(tile),
                        describe(tile)));
    }

    static Visual bounded(String block, int meta, String type, byte[] bytes, Visual fallback) {
        if (fallback != null || !TileBounds.valid(bytes)) return fallback;
        boolean wire = MultipartTiles.TYPE.equals(type);
        String material = wire
                ? "minecraft:redstone_block"
                : type.endsWith(GridSnapshot.CABLE) ? "minecraft:glass" : "minecraft:iron_block";
        var boxes = new ArrayList<Box>(bytes.length / 6);
        for (int i = 0; i < bytes.length; i += 6) {
            var box = new Box(
                    bytes[i], bytes[i + 1], bytes[i + 2], bytes[i + 3], bytes[i + 4], bytes[i + 5], material, 0, -1);
            boxes.add(box);
        }
        return new Visual(block, boxes, null, false, false, meta);
    }

    public static Visual describe(TileEntity tile) {
        String type = MultipartTiles.isMultipart(tile.getClass())
                ? MultipartTiles.TYPE
                : tile.getClass().getName();
        if (!TileSnapshots.LITTLE.equals(type)
                && !TileSnapshots.ARCH.equals(type)
                && !LampFixture.directional(type)
                && !GregTechParts.PIPE.equals(type)
                && !MultipartTiles.TYPE.equals(type)) return null;
        try {
            var tag = TileSnapshots.extract(tile, false);
            if (tag != null)
                return decode(
                        Block.blockRegistry.getNameForObject(tile.getBlockType()), type, tag, tile.getBlockMetadata());
        } catch (RuntimeException e) {
            Dimensium.logger.debug("Could not preview {}", type, e);
        }
        return null;
    }

    public void load(int first, int count, byte[] archive) {
        if (LittlePixels.matches(archive)) {
            LittlePixels.decode(archive, count, (index, tag) -> {
                var visual = decode(TileMaterial.LITTLE_BLOCK, TileSnapshots.LITTLE, tag);
                if (visual != null) put(first + index, visual);
            });
            return;
        }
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
                Visual decoded = decode(
                        entry.getString("block"),
                        entry.getString("type"),
                        entry.getCompoundTag("data"),
                        entry.getInteger("meta"));
                decoded = bounded(
                        entry.getString("block"),
                        entry.getInteger("meta"),
                        entry.getString("type"),
                        entry.getByteArray("outline"),
                        decoded);
                if (decoded != null) result.put(i + 1, decoded);
            }
            return result;
        } catch (IOException | RuntimeException e) {
            return Collections.emptyMap();
        }
    }

    // A detached lamp cannot run its renderer or create beam helpers. Show its housing and lens only.
    static Visual lamp(String block, boolean small, int direction) {
        int inset = small ? 4 : 1;
        int back = small ? 2 : 0;
        int front = small ? 9 : 14;
        var parts = new ArrayList<Box>();
        for (int i = 0; i < 2; i++) {
            int start = i == 0 ? back : front;
            int end = i == 0 ? front : front + 1;
            int lo = inset + i, hi = 16 - lo;
            if ((direction & 1) == 0) {
                int a = 16 - end;
                end = 16 - start;
                start = a;
            }
            String material = i == 0 ? "minecraft:iron_block" : "minecraft:glowstone";
            parts.add(
                    switch (direction) {
                        case 0, 1 -> new Box(lo, start, lo, hi, end, hi, material, 0, -1);
                        case 4, 5 -> new Box(start, lo, lo, end, hi, hi, material, 0, -1);
                        default -> new Box(lo, lo, start, hi, hi, end, material, 0, -1);
                    });
        }
        return new Visual(block, parts, null);
    }

    static Visual decode(String block, String type, NBTTagCompound data) {
        return decode(block, type, data, 0);
    }

    private static Visual decode(String block, String type, NBTTagCompound data, int meta) {
        if (GregTechParts.PIPE.equals(type) || type.startsWith(MachineSnapshot.PREFIX + GregTechParts.PIPE + "#"))
            return PartGeometry.pipe(block, data);
        if (MultipartTiles.TYPE.equals(type)) return PartGeometry.multipart(block, data);
        if (LampFixture.ARC.equals(type)) return PartGeometry.arc(block, meta, data.getInteger("Facing"));
        if (LampFixture.ELECTRIC.equals(type)) {
            int face = data.getShort("face");
            return face >= 0 && face < 6 ? lamp(block, true, face ^ 1) : null;
        }
        if (TileSnapshots.FLOOD.equals(type) || TileSnapshots.SMALL_FLOOD.equals(type)) {
            int direction = data.getByte("teDirection");
            return direction >= 0 && direction < 6
                    ? lamp(block, TileSnapshots.SMALL_FLOOD.equals(type), direction)
                    : null;
        }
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
