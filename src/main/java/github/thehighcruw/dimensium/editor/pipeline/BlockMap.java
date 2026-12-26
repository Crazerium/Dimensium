/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.pipeline;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;

public class BlockMap {

    private final Map<Long, int[]> blocks = new HashMap<>();

    // Signed 26-bit X/Z and 12-bit Y. Placing Z above bit 51 used to truncate world coordinates.
    public static long packKey(int x, int y, int z) {
        return ((long) (x & 0x3ffffff)) | ((long) (y & 4095) << 26) | ((long) (z & 0x3ffffff) << 38);
    }

    public static long packKey(Vec3DInt v) {
        return packKey(v.x(), v.y(), v.z());
    }

    public static Vec3DInt unpackKey(long k) {
        return Vec3DInt.from((int) (k << 38 >> 38), (int) (k << 26 >> 52), (int) (k >> 38));
    }

    public void put(Vec3DInt pos, int[] material) {
        if (material != null && material[0] > 0) blocks.put(packKey(pos), material);
    }

    public void put(Vec3DInt pos, Block block, int meta) {
        put(pos, Block.getIdFromBlock(block), meta);
    }

    public void put(Vec3DInt pos, int blockId, int meta) {
        if (blockId <= 0) return;
        blocks.put(packKey(pos), new int[] {blockId, meta});
    }

    public boolean contains(Vec3DInt pos) {
        return blocks.containsKey(packKey(pos));
    }

    public void merge(BlockMap other) {
        blocks.putAll(other.blocks);
    }

    public Map<Long, int[]> entries() {
        return blocks;
    }

    public void applyToWorld(World world) {
        for (Map.Entry<Long, int[]> entry : blocks.entrySet()) {
            Vec3DInt pos = unpackKey(entry.getKey());
            Block block = Block.getBlockById(entry.getValue()[0]);
            int meta = entry.getValue()[1];
            if (entry.getValue().length > 2) {
                var drag = ChangeProposal.getActiveDrag();
                if (drag != null) drag.stage(world, pos, entry.getValue());
            } else ChangeProposal.write(world, pos, block, meta);
        }
    }

    public int size() {
        return blocks.size();
    }
}
