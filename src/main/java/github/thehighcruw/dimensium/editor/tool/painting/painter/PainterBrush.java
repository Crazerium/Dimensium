/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.painter;

import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushStrategy;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathMath;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

public class PainterBrush implements BrushStrategy {

    @Override
    public void apply(World world, MovingObjectPosition mop) {
        PainterToolState s = PainterToolState.INSTANCE;
        BrushState bs = BrushState.INSTANCE;
        Block paint = SelectedBlockState.INSTANCE.getPaintBlock();
        int meta = SelectedBlockState.INSTANCE.getPaintMeta();
        Vec3DInt coord = WorldUtils.mopToCoord(mop);
        PaletteState palette = PaletteState.INSTANCE;
        int total = s.usePalette ? palette.totalPaletteWeight() : 0;
        if (s.usePalette && total == 0) return;
        PainterBlend blend = s.blend ? new PainterBlend(s.usePalette ? palette : null) : null;
        BrushUtil.forBrush(bs, offset -> {
            Vec3DInt pos = coord.plus(offset);
            if (!ChangeProposal.withinSelection(pos)) return;
            Block existing = WorldUtils.getBlock(world, pos);
            if (existing == Blocks.air) return;
            if (s.painterMaskSurface && BrushUtil.hasSolidNeighbor(world, pos)) return;
            if (blend != null) {
                blend.apply(world, pos, existing, s.painterTypeReplace);
                return;
            }
            if (s.usePalette) {
                // A block keeps the same material as overlapping brush strokes pass over it.
                int index = (int) ((PathMath.voxelHash(pos.x(), pos.y(), pos.z(), 2026L) + 0.5) * total);
                if (s.painterTypeReplace)
                    BrushUtil.writeFromItemWithTypeReplace(world, pos, palette.samplePaletteAt(index));
                else BrushUtil.writeFromItem(world, pos, palette.samplePaletteAt(index));
                return;
            }
            paint(world, pos, existing, paint, meta, s.painterTypeReplace);
        });
    }

    static void paint(World world, Vec3DInt pos, Block existing, Block paint, int meta, boolean replaceType) {
        if (replaceType) {
            int existingMeta = WorldUtils.getBlockMetadata(world, pos);
            int[] replacement = BlockFamilyRegistry.applyTypeReplace(existing, existingMeta, paint, meta);
            if (replacement != null) {
                ChangeProposal.write(world, pos, Block.getBlockById(replacement[0]), replacement[1]);
                return;
            }
        }
        ChangeProposal.write(world, pos, paint, meta);
    }
}
