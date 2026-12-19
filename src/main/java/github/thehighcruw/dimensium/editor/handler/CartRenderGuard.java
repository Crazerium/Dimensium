/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecartChest;
import net.minecraft.util.ResourceLocation;

/** Minecart payloads do not fire RenderLivingEvent. Suppress the cart and its cargo only for the editor frame. */
final class CartRenderGuard {

    private static final Render HIDDEN = new Render() {

        @Override
        public void doRender(Entity entity, double x, double y, double z, float yaw, float tick) {}

        @Override
        public void doRenderShadowAndFire(Entity entity, double x, double y, double z, float yaw, float tick) {}

        @Override
        protected ResourceLocation getEntityTexture(Entity entity) {
            return null;
        }
    };
    private static Render original;
    private static boolean installed;

    private CartRenderGuard() {}

    static void begin(Minecraft mc) {
        if (!DimensiumConfig.hideEditorEntities || mc.renderViewEntity != FreecamState.INSTANCE.cameraEntity) return;
        original = RenderManager.instance.entityRenderMap.put(EntityMinecartChest.class, HIDDEN);
        installed = true;
    }

    static void end() {
        if (!installed) return;
        var map = RenderManager.instance.entityRenderMap;
        if (map.get(EntityMinecartChest.class) == HIDDEN) {
            if (original == null) map.remove(EntityMinecartChest.class);
            else map.put(EntityMinecartChest.class, original);
        }
        original = null;
        installed = false;
    }
}
