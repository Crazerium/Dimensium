/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.world.tool.strategy;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamUtils;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.SelectionState.BlockData;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.BuilderToolState;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

public class SmearStrategy implements BuilderToolStrategy {

    @Desugar
    private record StepResult(Vec3DInt step, int steps) {}

    private static void forEachSmearBlock(SelectionState sel, Vec3DInt base, BiConsumer<Vec3DInt, BlockData> action) {
        sel.clipDim.forEach((x, y, z) -> {
            BlockData bd = sel.clipboardGet(Vec3DInt.from(x, y, z));
            if (bd.block() == Blocks.air) return;
            action.accept(base.plus(Vec3DInt.from(x, y, z)), bd);
        });
    }

    private static boolean inOriginalSelection(Vec3DInt dest, SelectionState sel) {
        return dest.inBounds(sel.min(), sel.max());
    }

    private static StepResult computeSteps(Vec3DInt offset) {
        Vec3DInt abs = offset.abs();
        if (abs.x() >= abs.y() && abs.x() >= abs.z())
            return new StepResult(Vec3DInt.from(offset.x() > 0 ? 1 : -1, 0, 0), abs.x());
        if (abs.y() >= abs.x() && abs.y() >= abs.z())
            return new StepResult(Vec3DInt.from(0, offset.y() > 0 ? 1 : -1, 0), abs.y());
        return new StepResult(Vec3DInt.from(0, 0, offset.z() > 0 ? 1 : -1), abs.z());
    }

    @Override
    public boolean needsCapture() {
        return true;
    }

    @Override
    public void confirm(BuilderToolState bts, SelectionState sel) {
        if (sel.clipboard == null) return;
        Vec3DInt origin = sel.min();
        Vec3DInt offset = bts.offset;
        if (offset.equals(Vec3DInt.ZERO)) return;

        StepResult sr = computeSteps(offset);
        Vec3DInt step = sr.step();
        int steps = sr.steps();

        World world = Minecraft.getMinecraft().theWorld;
        List<int[]> ops = new ArrayList<>();
        for (int i = 1; i <= steps; i++) {
            Vec3DInt base = origin.plus(step.times(i));
            final int group = i;
            forEachSmearBlock(sel, base, (dest, bd) -> {
                if (!inOriginalSelection(dest, sel) && WorldUtils.getBlock(world, dest) != Blocks.air) return;
                ops.add(bd.copy(dest, bd.meta(), null, group));
            });
            if (ops.size() > DimensiumConfig.smearBlockCap) break;
        }
        if (!ops.isEmpty()) BlockSender.sendChunked(ops, "Smear");
    }

    /** Preview proposal for the current cursor position. Called each render frame. */
    public static void buildPreview(Minecraft mc, SelectionState sel, BuilderToolState bts) {
        MovingObjectPosition mop = FreecamUtils.rayTrace(mc, FreecamUtils.REACH);
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            bts.smearPreview = null;
            return;
        }

        Vec3DInt origin = sel.min();
        Vec3DInt offset = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ).minus(origin);
        bts.offset = offset;
        if (offset.equals(Vec3DInt.ZERO)) {
            bts.smearPreview = null;
            return;
        }

        StepResult sr = computeSteps(offset);
        Vec3DInt step = sr.step();
        int steps = sr.steps();

        ChangeProposal p = ChangeProposal.forPreview();
        boolean[] done = {false};
        for (int i = 1; i <= steps && !done[0]; i++) {
            Vec3DInt base = origin.plus(step.times(i));
            final int group = i;
            forEachSmearBlock(sel, base, (dest, bd) -> {
                if (done[0]) return;
                if (!inOriginalSelection(dest, sel)) {
                    p.proposed.put(
                            ChangeProposal.packKey(dest),
                            bd.snapshot() == 0
                                    ? new int[] {Block.getIdFromBlock(bd.block()), bd.meta()}
                                    : new int[] {Block.getIdFromBlock(bd.block()), bd.meta(), bd.snapshot(), 0, group});
                }
                if (p.proposed.size() > DimensiumConfig.smearBlockCap) done[0] = true;
            });
        }
        bts.smearPreview = p.proposed.isEmpty() ? null : p;
    }
}
