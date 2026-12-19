/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.smooth;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.LinkedHashSet;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public class SmoothBrushInput implements BrushInput {

    public static final SmoothBrushInput INSTANCE = new SmoothBrushInput();

    private final LinkedHashSet<Vec3DInt> dragPositions = new LinkedHashSet<>();

    private SmoothBrushInput() {}

    @Override
    public boolean usesDragLoop() {
        return true;
    }

    private ChangeProposal hover;
    public int additions, removals;
    public boolean showing;
    private Vec3DInt lastHover;
    private long refreshed;
    private int options;

    public ChangeProposal hoverPreview(Minecraft mc, MovingObjectPosition mop) {
        showing = false;
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return null;
        showing = true;
        Vec3DInt pos = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        BrushState brush = BrushState.INSTANCE;
        SmoothToolState smooth = SmoothToolState.INSTANCE;
        ToolMask mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        int key = Objects.hash(
                mc.theWorld,
                brush.brushRadius,
                brush.brushHeight,
                brush.brushShape,
                smooth.smoothStrength,
                smooth.smoothModifier,
                smooth.smoothFixEdges,
                smooth.smoothBlockRatio,
                mask);
        long now = System.nanoTime();
        if (hover == null || !pos.equals(lastHover) || options != key || now - refreshed > 250_000_000L) {
            ChangeProposal next = ChangeProposal.forPreview(mask);
            SmoothBrush.compute(mc.theWorld, mop, next);
            hover = next;
            additions = removals = 0;
            for (int[] data : hover.proposed.values())
                if (data[0] == 0) removals++;
                else additions++;
            lastHover = pos;
            options = key;
            refreshed = now;
        }
        return hover;
    }

    @Override
    public void onBrushDragStart(Minecraft mc, MovingObjectPosition mop) {
        hover = null;
        showing = false;
        dragPositions.clear();
    }

    @Override
    public boolean onBrushHeld(Minecraft mc, MovingObjectPosition mop) {
        // Compute each brush position once. TickHandler renders this proposal and flushes it only on release.
        return !dragPositions.add(Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ));
    }

    @Override
    public void onBrushRelease(Minecraft mc) {
        dragPositions.clear();
    }
}
