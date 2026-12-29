/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

/** A large heightmap costs one byte per column, including when filled to build height. */
public final class TerrainPlan {

    public static final int SIDE = 2048, PALETTE = 256;
    public final int x, y, z, width, depth, height;
    public final boolean fill, generate;
    public final int[] materials, weights;
    public final int[] detail, kind;
    public static final int SNAPSHOT = 1;
    public final byte[] levels;
    private final int totalWeight;

    public TerrainPlan(
            int x,
            int y,
            int z,
            int width,
            int depth,
            int height,
            boolean fill,
            boolean generate,
            int[] materials,
            int[] weights,
            byte[] levels) {
        this(
                x,
                y,
                z,
                width,
                depth,
                height,
                fill,
                generate,
                materials,
                weights,
                levels,
                new int[materials.length],
                new int[materials.length]);
    }

    public TerrainPlan(
            int x,
            int y,
            int z,
            int width,
            int depth,
            int height,
            boolean fill,
            boolean generate,
            int[] materials,
            int[] weights,
            byte[] levels,
            int[] detail,
            int[] kind) {
        if (!valid(x, y, z, width, depth, height)
                || (levels.length != 0 && levels.length != width * depth)
                || materials.length == 0
                || materials.length > PALETTE
                || materials.length != detail.length
                || materials.length != kind.length
                || materials.length != weights.length) throw new IllegalArgumentException("Invalid terrain bounds");
        this.x = x;
        this.y = y;
        this.z = z;
        this.width = width;
        this.depth = depth;
        this.height = height;
        this.fill = fill;
        this.generate = generate;
        this.materials = materials;
        this.weights = weights;
        this.detail = detail;
        this.kind = kind;
        this.levels = levels;
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] < 1 || weights[i] > 100 || materials[i] <= 15 || materials[i] > 0xfffff)
                throw new IllegalArgumentException("Invalid terrain material");
            if (kind[i] == 0 ? detail[i] != 0 : kind[i] == SNAPSHOT ? detail[i] <= 0 : !TileMaterial.shapeCode(kind[i]))
                throw new IllegalArgumentException("Invalid terrain snapshot");
            sum += weights[i];
        }
        totalWeight = sum;
    }

    public static boolean valid(int x, int y, int z, int width, int depth, int height) {
        return width >= 1
                && width <= SIDE
                && depth >= 1
                && depth <= SIDE
                && height >= 1
                && height <= 256
                && y >= 0
                && y <= 256 - height
                && x >= -30000000
                && x <= 30000000 - width
                && z >= -30000000
                && z <= 30000000 - depth;
    }

    TerrainPlan forReplay() {
        return new TerrainPlan(
                x, y, z, width, depth, height, fill, false, materials, weights, new byte[0], detail, kind);
    }

    TerrainPlan allocate() {
        return new TerrainPlan(
                x,
                y,
                z,
                width,
                depth,
                height,
                fill,
                generate,
                materials,
                weights,
                new byte[width * depth],
                detail,
                kind);
    }

    public int count() {
        if (levels.length != width * depth) throw new IllegalArgumentException("Missing column data");
        int total = 0;
        for (byte level : levels) {
            int above = level & 255;
            if (above >= height) throw new IllegalArgumentException("Height exceeds bounds");
            total += fill ? above + 1 : 1;
        }
        return total;
    }

    /** Chunk order, including padding when the origin isn't aligned to a chunk. */
    int slots() {
        return ((width + (x & 15) + 15) >> 4) * ((depth + (z & 15) + 15) >> 4) * 256;
    }

    int column(int slot) {
        int chunk = slot >>> 8, across = (width + (x & 15) + 15) >> 4;
        int dx = 16 * (chunk % across) + (slot & 15) - (x & 15);
        int dz = 16 * (chunk / across) + (slot >> 4 & 15) - (z & 15);
        return dx < 0 || dz < 0 || dx >= width || dz >= depth ? -1 : dz * width + dx;
    }

    /** Stable even if a replay starts in the middle of a column. */
    public boolean hasTiles() {
        for (int type : kind) if (type != 0) return true;
        return false;
    }

    int[] tileOperation(int slot, int px, int py, int pz) {
        int value = materials[slot];
        if (kind[slot] == SNAPSHOT) return new int[] {px, py, pz, value >>> 4, value & 15, detail[slot]};
        if (TileMaterial.shapeCode(kind[slot]))
            return new int[] {px, py, pz, value >>> 4, value & 15, detail[slot], kind[slot]};
        throw new IllegalArgumentException("Missing terrain snapshot");
    }

    int material(int index) {
        return materials[materialSlot(index)];
    }

    int materialSlot(int index) {
        if (materials.length == 1) return 0;
        int bits = index * 0x9e3779b9;
        bits = (bits ^ (bits >>> 16)) * 0x85ebca6b;
        int choice = ((bits ^ (bits >>> 13)) & Integer.MAX_VALUE) % totalWeight;
        for (int i = 0; i < weights.length; i++) {
            choice -= weights[i];
            if (choice < 0) return i;
        }
        throw new IllegalStateException();
    }
}
