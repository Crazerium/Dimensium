/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.distort;

import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushShape;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushStrategy;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.noise.NoiseSampler;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

public class DistortBrush implements BrushStrategy {

    @Override
    public void apply(World world, MovingObjectPosition mop) {
        BrushState bs = BrushState.INSTANCE;
        DistortToolState s = DistortToolState.INSTANCE;
        Vec3DInt origin = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        int sx = bs.brushRadius;
        int sy = bs.brushShape.hasHeight ? bs.brushHeight : bs.brushRadius;
        float invScale = 1f / s.distortScale;
        long seed = s.distortSeed;

        ChangeProposal stroke = world.isRemote ? ChangeProposal.getActiveDrag() : null;
        if (world.isRemote && stroke == null) return;
        // A live drag buffers writes. Server-side direct use must sample everything before applying changes.
        List<int[]> changes = new ArrayList<>();
        Vec3DFloat distance = s.distortDistance;
        boolean smooth = s.distortSmoothEdges;
        BrushShape shape = bs.brushShape;
        Vec3DInt brushSize = Vec3DInt.from(sx, sy, sx);
        Vec3DFloat brushSizeF = brushSize.toFloat();
        Vec3DFloat invBrushSize = Vec3DFloat.from(
                brushSizeF.x() > 0 ? 1f / brushSizeF.x() : 0f,
                brushSizeF.y() > 0 ? 1f / brushSizeF.y() : 0f,
                brushSizeF.z() > 0 ? 1f / brushSizeF.z() : 0f);
        Vec3DInt dims = brushSize.times(2).plus(1);
        IntConsumer sample = index -> {
            Vec3DInt offset = Vec3DInt.fromIndex(index, dims).minus(brushSize);
            if (!BrushUtil.inShape(shape, offset, brushSize)) return;
            Vec3DInt worldPos = origin.plus(offset);
            if (worldPos.y() < 0
                    || worldPos.y() >= world.getHeight()
                    || WorldUtils.getBlock(world, worldPos) == Blocks.air) return;

            Vec3DFloat noisePos = worldPos.toFloat().times(invScale);
            float[] w0 = NoiseSampler.warpVec3(noisePos.x(), noisePos.y(), noisePos.z(), seed);

            float edgeFade = 1f;
            if (smooth) {
                float r = offset.toFloat().abs().times(invBrushSize).max();
                if (r > 0.75f) {
                    float ef = (r - 0.75f) * 4f;
                    edgeFade = 1f - ef * ef * (3f - 2f * ef);
                }
            }

            Vec3DFloat warp =
                    Vec3DFloat.from(w0[0], w0[1], w0[2]).times(distance).times(edgeFade);
            Vec3DInt srcPos = Vec3DInt.round(worldPos.toFloat().plus(warp));
            Block block = WorldUtils.getBlock(world, srcPos);
            if (block == null || block == Blocks.air) return;
            int meta = WorldUtils.getBlockMetadata(world, srcPos);
            if (stroke != null) stroke.copyFrom(world, worldPos, srcPos, block, meta);
            else if (!block.hasTileEntity(meta)) changes.add(worldPos.toBlockOp(Block.getIdFromBlock(block), meta));
        };
        if (stroke != null) {
            EditorWork.start(dims.product(), () -> ChangeProposal.getActiveDrag() == stroke, sample, () -> {}, () -> {
                if (ChangeProposal.getActiveDrag() == stroke) ChangeProposal.cancel();
            });
        } else {
            for (int i = 0; i < dims.product(); i++) sample.accept(i);
            for (int[] op : changes)
                WorldUtils.setBlock(world, Vec3DInt.from(op[0], op[1], op[2]), Block.getBlockById(op[3]), op[4], 3);
        }
    }
}
