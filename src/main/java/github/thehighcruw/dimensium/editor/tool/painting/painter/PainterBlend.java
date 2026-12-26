/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.painter;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

/** One smoothing pass over the original world. Staged replacements cannot affect the next sample. */
final class PainterBlend {

    private final int[] samples = new int[8];
    private final int[] colors;
    private final Block[] blocks;
    private final int[] metadata;
    private final int[][] materials;
    private final boolean usePalette;
    private int count;

    PainterBlend(PaletteState palette) {
        BlockColorCache.INSTANCE.init();
        usePalette = palette != null;
        colors = usePalette ? new int[palette.palette.size()] : samples;
        blocks = new Block[colors.length];
        metadata = new int[colors.length];
        materials = new int[colors.length][];
        if (usePalette) {
            for (ItemStack item : palette.palette) {
                var data = TileMaterial.data(item);
                if (data == null) continue;
                var block = Block.getBlockById(data[0]);
                if (data.length == 2) {
                    add(block, data[1]);
                    continue;
                }
                int color = BlockColorCache.INSTANCE.materialColor(data);
                if (color < 0) continue;
                materials[count] = data;
                colors[count] = color;
                blocks[count] = block;
                metadata[count++] = data[1];
            }
        }
    }

    private void add(Block block, int meta) {
        if (block == null || block == Blocks.air || block.hasTileEntity(meta)) return;
        int rgb = BlockColorCache.INSTANCE.blockColor(Block.getIdFromBlock(block), meta);
        if (rgb == -1) return;
        colors[count] = rgb;
        blocks[count] = block;
        metadata[count++] = meta;
    }

    private int sample(World world, Vec3DInt pos, Block block, int n) {
        if (block == null || block == Blocks.air) return n;
        var staged = PainterBrush.stagedAt(pos);
        if (staged != null) block = Block.getBlockById(staged[0]);
        int meta = staged == null ? WorldUtils.getBlockMetadata(world, pos) : staged[1];
        if (!usePalette) {
            add(block, meta);
            return count;
        }
        int rgb = BlockColorCache.INSTANCE.blockColor(Block.getIdFromBlock(block), meta);
        if (rgb != -1) samples[n++] = rgb;
        return n;
    }

    void apply(World world, Vec3DInt pos, Block existing, boolean replaceType) {
        if (!usePalette) count = 0;
        int n = sample(world, pos, existing, 0);
        if (n == 0) return;
        for (Vec3DInt offset : BlockUtils.NEIGHBOUR_OFFSETS) {
            Vec3DInt neighbor = pos.plus(offset);
            n = sample(world, neighbor, WorldUtils.getBlock(world, neighbor), n);
        }
        if (n < 2 || count == 0) return;
        int best = nearest(samples, n, colors, count);
        place(world, pos, existing, best, replaceType);
    }

    void gradient(World world, Vec3DInt pos, Block existing, int from, int to, int step) {
        if (count == 0 || from < 0 || to < 0) return;
        java.util.Arrays.fill(samples, 0, 8 - step, from);
        java.util.Arrays.fill(samples, 8 - step, 8, to);
        int best = nearest(samples, 8, colors, count);
        place(world, pos, existing, best, false);
    }

    private void place(World world, Vec3DInt pos, Block existing, int best, boolean replaceType) {
        if (materials[best] != null) {
            var drag = ChangeProposal.getActiveDrag();
            if (drag != null) drag.stage(world, pos, materials[best]);
        } else if (existing != blocks[best] || PainterBrush.blendMetadata(world, pos) != metadata[best]) {
            PainterBrush.paint(world, pos, existing, blocks[best], metadata[best], replaceType);
        }
    }

    static int nearest(int[] samples, int n, int[] colors, int count) {
        int red = 0, green = 0, blue = 0;
        for (int i = 0; i < n; i++) {
            red += samples[i] >> 16 & 255;
            green += samples[i] >> 8 & 255;
            blue += samples[i] & 255;
        }
        int best = 0, distance = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int r = (colors[i] >> 16 & 255) * n - red;
            int g = (colors[i] >> 8 & 255) * n - green;
            int b = (colors[i] & 255) * n - blue;
            int d = r * r + g * g + b * b;
            if (d < distance) {
                distance = d;
                best = i;
            }
        }
        return best;
    }
}
