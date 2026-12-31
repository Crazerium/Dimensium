/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.asm;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Preserve the full-frame projection. ViewportPanel crops the framebuffer once, at native pixel scale. */
@SideOnly(Side.CLIENT)
public final class ViewportTileHook {

    private static final FloatBuffer PROJ_BUFFER = BufferUtils.createFloatBuffer(16);

    private ViewportTileHook() {}

    public static void afterProjectionSetup() {
        if (!DimensiumEditorMode.INSTANCE.isActive()
                || github.thehighcruw.dimensium.editor.window.viewport.world.WorldViewPass.active()) return;
        // Read the original projection only for editor frames.
        PROJ_BUFFER.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJ_BUFFER);
        float m0 = PROJ_BUFFER.get(0);
        float m5 = PROJ_BUFFER.get(5);
        if (m0 > 0f && m5 > 0f) {
            FreecamState.INSTANCE.projTanHX = 1f / m0;
            FreecamState.INSTANCE.projTanHY = 1f / m5;
        }

        Minecraft mc = Minecraft.getMinecraft();
        int displayW = mc.displayWidth;
        int displayH = mc.displayHeight;

        FreecamState fs = FreecamState.INSTANCE;
        if (fs.orthographic && fs.active) {
            double y = fs.halfHeight, x = y * displayW / displayH;
            GL11.glLoadIdentity();
            GL11.glOrtho(-x, x, -y, y, DimensiumConfig.orthoNear, DimensiumConfig.orthoFar);
        }
    }
}
