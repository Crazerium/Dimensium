/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.weld;

import github.thehighcruw.dimensium.editor.tool.brushes.BrushStrategy;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.brushes.GaussianBrushContext;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

public class WeldBrush implements BrushStrategy {

    @Override
    public void apply(World world, MovingObjectPosition mop) {
        WeldToolState s = WeldToolState.INSTANCE;

        GaussianBrushContext ctx = GaussianBrushContext.build(world, mop, s.weldSmoothStrength);

        final float threshold = s.weldThreshold;
        final float totalW = ctx.kernel().totalWeight;
        BrushUtil.forBrush(ctx.bs(), ctx.brushSize(), offset -> {
            Vec3DInt snapCoord = ctx.snapCoord(offset);
            int existing = ctx.snapId()[snapCoord.toIndex(ctx.snStX(), ctx.snStY())];
            if (existing != 0 && !s.weldReplaceSolid) return;
            if (ctx.kernel().solidWeight(ctx.snapId(), snapCoord, ctx.snStX(), ctx.snStY()) / totalW > threshold) {
                BrushUtil.writeSelected(world, ctx.origin().plus(offset));
            }
        });
    }
}
