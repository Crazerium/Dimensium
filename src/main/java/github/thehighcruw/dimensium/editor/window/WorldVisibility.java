/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamEntity;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import imgui.ImGui;
import imgui.type.ImBoolean;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.world.WorldProvider;
import net.minecraftforge.client.IRenderHandler;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import org.lwjgl.opengl.GL11;

public final class WorldVisibility extends ToggleableWindow {

    public static final WorldVisibility INSTANCE = new WorldVisibility();
    private boolean sky = true, sun = true, clouds = true, fog = true, weather = true, bright;
    private WorldProvider current;
    private IRenderHandler originalSky, originalClouds, originalWeather;
    private float gamma;
    private boolean raised;
    private static final IRenderHandler HIDDEN = new IRenderHandler() {

        @Override
        public void render(float time, WorldClient world, Minecraft mc) {}
    };
    private static final IRenderHandler SKY = new IRenderHandler() {

        @Override
        public void render(float time, WorldClient world, Minecraft mc) {
            if (mc.renderViewEntity == null) return;
            var color = world.getSkyColor(mc.renderViewEntity, time);
            GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glClearColor((float) color.xCoord, (float) color.yCoord, (float) color.zCoord, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL11.glPopAttrib();
        }
    };

    public void setOpen(boolean value) {
        open = value;
    }

    private WorldVisibility() {}

    public void renderImGui() {
        if (!open) return;
        ImBoolean show = new ImBoolean(open);
        boolean visible = ImGui.begin(I18n.format("dimensium.visibility.title") + "###world_visibility", show);
        open = show.get();
        captureBounds();
        if (visible) {
            if (toggle("sky", sky)) sky = !sky;
            if (toggle("sun", sun)) sun = !sun;
            if (toggle("clouds", clouds)) clouds = !clouds;
            if (toggle("fog", fog)) fog = !fog;
            if (toggle("weather", weather)) weather = !weather;
            if (toggle("bright", bright)) bright = !bright;
            if (toggle("entities", !DimensiumConfig.hideEditorEntities)) {
                DimensiumConfig.hideEditorEntities = !DimensiumConfig.hideEditorEntities;
                DimensiumConfig.save();
            }
            FreecamState fs = FreecamState.INSTANCE;
            if (toggle("ortho", fs.orthographic)) {
                fs.fixedProjection = false;
                fs.orthographic = !fs.orthographic;
            }
            if (fs.orthographic) {
                float[] height = {fs.halfHeight * 2};
                if (EditorSlider.sliderFloat(I18n.format("dimensium.visibility.height"), height, 2, 512, "%.1f"))
                    fs.halfHeight = Math.max(1, height[0] * .5f);
            }
        }
        ImGui.end();
    }

    private boolean toggle(String key, boolean active) {
        return ImGui.checkbox(I18n.format("dimensium.visibility." + key), active);
    }

    private boolean eyeInGlass;
    private boolean shifted;
    private float previousX, previousY, previousZ;

    private void restoreProjection() {
        if (!shifted) return;
        shifted = false;
        if (ActiveRenderInfo.objectX != 0 || ActiveRenderInfo.objectY != 0 || ActiveRenderInfo.objectZ != 0) return;
        ActiveRenderInfo.objectX = previousX;
        ActiveRenderInfo.objectY = previousY;
        ActiveRenderInfo.objectZ = previousZ;
    }

    @SubscribeEvent
    public void onFogColor(EntityViewRenderEvent.FogColors event) {
        // Vanilla has finished sampling the old projection. The new one is computed after this event.
        if (event.entity instanceof FreecamEntity) restoreProjection();
    }

    private static int cell(double previous, double next, float partial) {
        return net.minecraft.util.MathHelper.floor_double(previous + (next - previous) * partial);
    }

    private void viewMedium(Minecraft mc, float partial) {
        eyeInGlass = false;
        if (!(mc.renderViewEntity instanceof FreecamEntity eye)) return;
        int x = cell(eye.prevPosX, eye.posX, partial),
                y = cell(eye.prevPosY, eye.posY, partial),
                z = cell(eye.prevPosZ, eye.posZ, partial);
        if (!mc.theWorld.blockExists(x, y, z)) return;
        eyeInGlass = mc.theWorld.getBlock(x, y, z).getMaterial() == Material.glass;
        if (!eyeInGlass) return;
        // Vanilla samples the previous near plane for fog colour and FOV before it refreshes
        // ActiveRenderInfo. A plane on the water side of a glass boundary is not the camera eye.
        if (ActiveRenderInfo.getBlockAtEntityViewpoint(mc.theWorld, eye, partial)
                        .getMaterial()
                == Material.water) {
            shifted = true;
            previousX = ActiveRenderInfo.objectX;
            previousY = ActiveRenderInfo.objectY;
            previousZ = ActiveRenderInfo.objectZ;
            ActiveRenderInfo.objectX = 0;
            ActiveRenderInfo.objectY = 0;
            ActiveRenderInfo.objectZ = 0;
        }
    }

    public void before(Minecraft mc, float partial) {
        if (mc.theWorld == null) return;
        current = mc.theWorld.provider;
        viewMedium(mc, partial);
        originalSky = current.getSkyRenderer();
        originalClouds = current.getCloudRenderer();
        originalWeather = current.getWeatherRenderer();
        if (!sky || !sun) current.setSkyRenderer(!sky ? HIDDEN : SKY);
        if (!clouds) current.setCloudRenderer(HIDDEN);
        if (!weather) current.setWeatherRenderer(HIDDEN);
        if (bright) {
            gamma = mc.gameSettings.gammaSetting;
            mc.gameSettings.gammaSetting = 16;
            raised = true;
        }
    }

    public void after(Minecraft mc) {
        restoreProjection();
        if (current == null) return;
        if (current.getSkyRenderer() == HIDDEN || current.getSkyRenderer() == SKY) current.setSkyRenderer(originalSky);
        if (current.getCloudRenderer() == HIDDEN) current.setCloudRenderer(originalClouds);
        if (current.getWeatherRenderer() == HIDDEN) current.setWeatherRenderer(originalWeather);
        if (raised) mc.gameSettings.gammaSetting = gamma;
        current = null;
        eyeInGlass = false;
        raised = false;
        originalSky = originalClouds = originalWeather = null;
    }

    @SubscribeEvent
    public void onFog(EntityViewRenderEvent.FogDensity event) {
        if (current == null) return;
        if (fog
                && eyeInGlass
                && event.entity instanceof FreecamEntity
                && event.block.getMaterial() == Material.water
                && !event.entity.isPotionActive(net.minecraft.potion.Potion.blindness)) {
            // setupFog samples the new near plane, which can still cross the face of the glass.
            float far = Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16f;
            GL11.glFogi(GL11.GL_FOG_MODE, GL11.GL_LINEAR);
            GL11.glFogf(GL11.GL_FOG_START, .75f * far);
            GL11.glFogf(GL11.GL_FOG_END, far);
            event.setCanceled(true);
        } else if (!fog) {
            event.density = 0;
            GL11.glFogi(GL11.GL_FOG_MODE, GL11.GL_EXP);
            event.setCanceled(true);
        }
    }
}
