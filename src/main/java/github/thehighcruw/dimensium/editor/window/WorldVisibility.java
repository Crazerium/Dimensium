/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import imgui.ImGui;
import imgui.type.ImBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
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

    public void before(Minecraft mc) {
        if (mc.theWorld == null) return;
        current = mc.theWorld.provider;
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
        if (current == null) return;
        if (current.getSkyRenderer() == HIDDEN || current.getSkyRenderer() == SKY) current.setSkyRenderer(originalSky);
        if (current.getCloudRenderer() == HIDDEN) current.setCloudRenderer(originalClouds);
        if (current.getWeatherRenderer() == HIDDEN) current.setWeatherRenderer(originalWeather);
        if (raised) mc.gameSettings.gammaSetting = gamma;
        current = null;
        raised = false;
        originalSky = originalClouds = originalWeather = null;
    }

    @SubscribeEvent
    public void onFog(EntityViewRenderEvent.FogDensity event) {
        if (!fog && current != null) {
            event.density = 0;
            GL11.glFogi(GL11.GL_FOG_MODE, GL11.GL_EXP);
            event.setCanceled(true);
        }
    }
}
