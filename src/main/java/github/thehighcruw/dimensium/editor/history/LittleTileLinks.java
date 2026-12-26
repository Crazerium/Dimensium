/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;

/**
 * Validate both ends of each LittleTiles link before any block is changed.
 * The link identifies a tile by its relative block and its minimum corner, not its index.
 */
final class LittleTileLinks {

    Vec3DInt failure;

    private static final String[] UPPER = {"X", "Y", "Z"}, LOWER = {"x", "y", "z"};
    private final Map<Vec3DInt, Map<Integer, Part>> parts = new HashMap<>();
    private boolean linked;

    boolean linked() {
        return linked;
    }

    boolean contains(Vec3DInt position) {
        return parts.containsKey(position);
    }

    // LittleTiles can omit a failed child while reading NBT without throwing. Do not accept
    // an empty or partially restored container. Avoid serializing the still-unlinked neighbors.
    static boolean matchesTileCount(Object tile, int expected) {
        if (expected < 1) return false;
        try {
            Object parts = tile.getClass().getMethod("getTiles").invoke(tile);
            if (!(parts instanceof java.util.List<?> list) || list.size() != expected) return false;
            for (Object part : list) if (part == null) return false;
            return true;
        } catch (ReflectiveOperationException ex) {
            return false;
        }
    }

    static boolean supported(NBTTagCompound tag) {
        int count = tag.getInteger("tilesCount");
        if (count < 1 || count > 4096) return false;
        for (int i = 0; i < count; i++) {
            NBTTagCompound part = tag.getCompoundTag("t" + i);
            String type = part.getString("tID");
            if (!"BlockTileBlock".equals(type) && !"BlockTileColored".equals(type)) return false;
            if (part.getBoolean("isStructure") && part.getBoolean("main")) {
                switch (part.getString("id")) {
                    case "fixed", "chair", "bed", "door", "ladder" -> {}
                    default -> {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    static int[] read(NBTTagCompound tag, String key, String[] axes) {
        int[] value = new int[3];
        for (int a = 0; a < 3; a++) {
            if (!tag.hasKey(key + axes[a])) throw new IllegalArgumentException("Incomplete little tile coordinate");
            value[a] = tag.getInteger(key + axes[a]);
        }
        return value;
    }

    static void write(NBTTagCompound tag, String key, String[] axes, int[] point) {
        for (int a = 0; a < 3; a++) tag.setInteger(key + axes[a], point[a]);
    }

    private static int corner(int[] point) {
        for (int c : point) if (c < 0 || c >= 16) throw new IllegalArgumentException("Invalid little tile corner");
        return point[0] * 256 + point[1] * 16 + point[2];
    }

    void add(Vec3DInt pos, NBTTagCompound original, NBTTagCompound result, int code) {
        TileTransform transform = new TileTransform(code);
        for (int i = 0; i < original.getInteger("tilesCount"); i++) {
            String name = "t" + i;
            NBTTagCompound old = original.getCompoundTag(name);
            boolean structure = old.getBoolean("isStructure");
            if (!structure && code == 0) continue;
            Part part = new Part(pos, old, result.getCompoundTag(name), transform, code);
            if (!structure) continue;
            linked = true;
            if (parts.computeIfAbsent(pos, k -> new HashMap<>()).put(corner(part.min), part) != null)
                throw new IllegalArgumentException("Ambiguous structure corner");
        }
    }

    boolean complete() {
        for (Map<Integer, Part> block : parts.values())
            for (Part part : block.values()) {
                if (!part.original.getBoolean("main")) continue;
                failure = part.position;
                int count = part.original.getInteger("count");
                if (count <= 0 || count > TileArchive.MAX_TILES) return false;
                for (int i = 0; i < count; i++) {
                    Part target = resolve(part, "i" + i);
                    if (target == null || target.root != null || (target != part && target.original.getBoolean("main")))
                        return false;
                    target.root = part;
                }
            }
        for (Map<Integer, Part> block : parts.values())
            for (Part part : block.values()) {
                failure = part.position;
                if (!part.original.getBoolean("main") && (part.root == null || resolve(part, "") != part.root))
                    return false;
            }
        failure = null;
        return true;
    }

    private Part resolve(Part from, String prefix) {
        int[] delta = from.transform.map(read(from.original, prefix + "coord", UPPER), 0);
        Vec3DInt dest = from.position.plus(Vec3DInt.from(delta[0], delta[1], delta[2]));
        Map<Integer, Part> group = parts.get(dest);
        if (group == null) return null;
        Part to = group.get(corner(read(from.original, prefix + "pos", LOWER)));
        if (to == null || from.code != to.code) return null;
        if (from.code != 0) {
            write(from.result, prefix + "coord", UPPER, delta);
            write(from.result, prefix + "pos", LOWER, to.newMin);
        }
        return to;
    }

    static final class Part {

        final Vec3DInt position;
        final NBTTagCompound original, result;
        final TileTransform transform;
        final int code;
        final int[] min, newMin;
        Part root;

        Part(Vec3DInt pos, NBTTagCompound source, NBTTagCompound target, TileTransform transform, int code) {
            this.position = pos;
            this.original = source;
            this.result = target;
            this.transform = transform;
            this.code = code;
            min = read(source, "bBox0min", UPPER);
            newMin = min.clone();
            if (code == 0) return;
            if (source.getInteger("bSize") != 1)
                throw new IllegalArgumentException("Unsupported LittleTiles cutout transform");
            int[] max = read(source, "bBox0max", UPPER);
            int[] a = transform.map(min, 16), b = transform.map(max, 16);
            int[] newMax = new int[3];
            for (int axis = 0; axis < 3; axis++) {
                newMin[axis] = Math.min(a[axis], b[axis]);
                newMax[axis] = Math.max(a[axis], b[axis]);
                if (newMin[axis] < 0 || newMax[axis] > 16 || newMin[axis] >= newMax[axis])
                    throw new IllegalArgumentException("Invalid little tile bounds");
            }
            if (source.hasKey("cutoutType")) LittleCutout.turn(target, min, max, transform);
            write(target, "bBox0min", UPPER, newMin);
            write(target, "bBox0max", UPPER, newMax);
            write(target, "cVec", LOWER, newMin);
            if (source.getBoolean("main") && "door".equals(source.getString("id"))) {
                int[] hinge = read(source, "av", LOWER);
                for (int n = 0; n < 3; n++) hinge[n] += min[n];
                hinge = transform.map(hinge, 15);
                for (int n = 0; n < 3; n++) hinge[n] -= newMin[n];
                write(target, "av", LOWER, hinge);
                target.setInteger("axis", transform.axis(source.getInteger("axis")));
                target.setInteger("ndirection", transform.facing(source.getInteger("ndirection")));
            }
        }
    }
}
