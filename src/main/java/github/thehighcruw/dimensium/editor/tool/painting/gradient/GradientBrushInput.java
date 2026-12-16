/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.gradient;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.BrushInput;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;

@SideOnly(Side.CLIENT)
public class GradientBrushInput implements BrushInput {

    public static final GradientBrushInput INSTANCE = new GradientBrushInput();

    private GradientBrushInput() {}

    @Override
    public boolean usesDragLoop() {
        return true;
    }

    @Override
    public void onMouseClick(int button, Minecraft mc, MovingObjectPosition mop) {
        if (button != KeyConstants.RMB) return;
        if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
        GradientToolState gs = GradientToolState.INSTANCE;
        Vec3DInt pos = Vec3DInt.from(mop.blockX, mop.blockY, mop.blockZ);
        if (!gs.gradientHasPos1) {
            gs.gradientPos1 = pos;
            gs.gradientHasPos1 = true;
            gs.gradientHasPos2 = false;
        } else if (!gs.gradientHasPos2 && !pos.equals(gs.gradientPos1)) {
            gs.gradientPos2 = pos;
            gs.gradientHasPos2 = true;
        }
    }
}
