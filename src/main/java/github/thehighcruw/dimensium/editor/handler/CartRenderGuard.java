/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;

/** Guard world entity dispatch before a renderer or a cached subclass draws shadows and fire. */
public final class CartRenderGuard {

    private static boolean hidden;

    private CartRenderGuard() {}

    static void begin(Minecraft mc) {
        hidden = DimensiumConfig.hideEditorEntities && FreecamState.INSTANCE.active && mc.theWorld != null;
    }

    static void end() {
        hidden = false;
    }

    public static boolean render(
            Object manager, Object entity, double x, double y, double z, float yaw, float tick, boolean debug) {
        if (hidden) return false;
        return ((RenderManager) manager).func_147939_a((Entity) entity, x, y, z, yaw, tick, debug);
    }
}
