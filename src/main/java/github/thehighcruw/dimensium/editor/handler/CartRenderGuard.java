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
import net.minecraft.entity.item.EntityFallingBlock;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.util.ResourceLocation;

/** Non-living item entities bypass RenderLivingEvent. Hide only during the requested editor frame. */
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
    private static final java.util.Map<Class<? extends Entity>, Render> originals = new java.util.HashMap<>();

    private CartRenderGuard() {}

    static void begin(Minecraft mc) {
        if (!DimensiumConfig.hideEditorEntities || !FreecamState.INSTANCE.active || mc.theWorld == null) return;
        var map = RenderManager.instance.entityRenderMap;
        // RenderManager also caches the inherited renderer separately for each subclass.
        for (var entry : map.entrySet()) {
            if (EntityMinecart.class.isAssignableFrom(entry.getKey())
                    || EntityItem.class.isAssignableFrom(entry.getKey())
                    || EntityFallingBlock.class.isAssignableFrom(entry.getKey())) {
                originals.put(entry.getKey(), entry.getValue());
                entry.setValue(HIDDEN);
            }
        }
    }

    static void end() {
        if (originals.isEmpty()) return;
        var map = RenderManager.instance.entityRenderMap;
        // Drop inherited entries first resolved while the guard was installed.
        map.entrySet().removeIf(e -> e.getValue() == HIDDEN && !originals.containsKey(e.getKey()));
        originals.forEach((type, render) -> map.replace(type, HIDDEN, render));
        originals.clear();
    }
}
