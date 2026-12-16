/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.gradient;

import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushStrategy;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathMath;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import java.util.Random;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

public class GradientBrush implements BrushStrategy {

    // Arbitrary seed used to decorrelate the linear-interp dither from the bezier-interp dither.
    private static final long LINEAR_DITHER_SEED = 0x5EEDC0DEL;

    @Override
    public void apply(World world, MovingObjectPosition mop) {
        GradientToolState s = GradientToolState.INSTANCE;
        BrushState bs = BrushState.INSTANCE;
        PaletteState ps = PaletteState.INSTANCE;
        if (ps.palette.isEmpty()) return;
        if (!s.gradientHasPos1 || !s.gradientHasPos2) return;

        Vec3DInt coord = WorldUtils.mopToCoord(mop);

        float rawBezierControl1 = 0f, rawBezierControl2 = 1f;
        if (s.gradientInterp == GradientToolState.GradientInterp.BEZIER) {
            Random bzr = new Random(s.gradientSeed);
            rawBezierControl1 = bzr.nextFloat();
            rawBezierControl2 = bzr.nextFloat();
        }
        final float bezierControl1 = rawBezierControl1, bezierControl2 = rawBezierControl2;
        final int paletteN = ps.palette.size();

        BrushUtil.forBrush(bs, offset -> {
            Vec3DInt pos = coord.plus(offset);
            if (WorldUtils.getBlock(world, pos) == Blocks.air) return;
            if (s.gradientMaskSurface && BrushUtil.hasSolidNeighbor(world, pos)) return;

            float t = (float) s.fraction(pos);

            if (s.gradientClampToEdge && (t < 0f || t > 1f)) return;

            if (s.gradientInterp == GradientToolState.GradientInterp.LINEAR) {
                t += (float) PathMath.voxelHash(pos.x(), pos.y(), pos.z(), LINEAR_DITHER_SEED) * (0.5f / paletteN);
            } else if (s.gradientInterp == GradientToolState.GradientInterp.BEZIER) {
                float tc = Math.max(0f, Math.min(1f, t));
                float inv = 1f - tc;
                t = 3f * inv * inv * tc * bezierControl1 + 3f * inv * tc * tc * bezierControl2 + tc * tc * tc;
                t += (float) PathMath.voxelHash(pos.x(), pos.y(), pos.z(), s.gradientSeed) * (0.5f / paletteN);
            }

            int palIdx = paletteIdx(s, ps, t);
            if (s.gradientTypeReplace) {
                BrushUtil.writeFromItemWithTypeReplace(world, pos, ps.palette.get(palIdx));
            } else {
                BrushUtil.writeFromItem(world, pos, ps.palette.get(palIdx));
            }
        });
    }

    private static int paletteIdx(GradientToolState s, PaletteState ps, float t) {
        int total = ps.totalPaletteWeight();
        if (total == 0) return 0;
        int target;
        if (s.gradientInterp == GradientToolState.GradientInterp.NEAREST) {
            target = Math.round(t * (total - 1));
        } else {
            target = (int) (t * total);
        }
        target = Math.max(0, Math.min(total - 1, target));
        int cum = 0;
        for (int i = 0; i < ps.palette.size(); i++) {
            cum += ps.getWeight(i);
            if (target < cum) return i;
        }
        return ps.palette.size() - 1;
    }
}
