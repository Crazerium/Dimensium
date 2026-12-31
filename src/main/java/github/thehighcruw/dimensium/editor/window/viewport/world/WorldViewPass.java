/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.editor.freecam.FreecamEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/** Offscreen scopes the framebuffer and display dimensions. Minecraft shares the camera caches. */
public final class WorldViewPass implements AutoCloseable {

    private static boolean rendering;

    public static boolean active() {
        return rendering;
    }

    private final Minecraft mc;
    private final EntityLivingBase primary;
    private final MovingObjectPosition hit;
    private final Entity pointed;
    private final boolean hidden, bob, anaglyph;
    private final int perspective;
    private final int pass = MinecraftForgeClient.getRenderPass();
    private final RenderManager entities = RenderManager.instance;
    private final TileEntityRendererDispatcher tiles = TileEntityRendererDispatcher.instance;
    private final EntityLivingBase viewer = entities.livingPlayer, tileViewer = tiles.field_147551_g;
    private final Entity target = entities.field_147941_i;
    private final double[] positions = {
        RenderManager.renderPosX,
        RenderManager.renderPosY,
        RenderManager.renderPosZ,
        entities.viewerPosX,
        entities.viewerPosY,
        entities.viewerPosZ,
        TileEntityRendererDispatcher.staticPlayerX,
        TileEntityRendererDispatcher.staticPlayerY,
        TileEntityRendererDispatcher.staticPlayerZ,
        tiles.field_147560_j,
        tiles.field_147561_k,
        tiles.field_147558_l,
        EntityFX.interpPosX,
        EntityFX.interpPosY,
        EntityFX.interpPosZ
    };
    private final float[] angles = {
        entities.playerViewX,
        entities.playerViewY,
        tiles.field_147562_h,
        tiles.field_147563_i,
        ActiveRenderInfo.objectX,
        ActiveRenderInfo.objectY,
        ActiveRenderInfo.objectZ,
        ActiveRenderInfo.rotationX,
        ActiveRenderInfo.rotationZ,
        ActiveRenderInfo.rotationXY,
        ActiveRenderInfo.rotationXZ,
        ActiveRenderInfo.rotationYZ
    };

    WorldViewPass(Minecraft mc, FreecamEntity camera) {
        if (rendering) throw new IllegalStateException("Recursive secondary view");
        this.mc = mc;
        primary = mc.renderViewEntity;
        hit = mc.objectMouseOver;
        pointed = mc.pointedEntity;
        hidden = mc.gameSettings.hideGUI;
        bob = mc.gameSettings.viewBobbing;
        anaglyph = mc.gameSettings.anaglyph;
        perspective = mc.gameSettings.thirdPersonView;
        rendering = true;
        mc.renderViewEntity = camera;
        mc.gameSettings.hideGUI = true;
        mc.gameSettings.viewBobbing = false;
        mc.gameSettings.anaglyph = false;
        mc.gameSettings.thirdPersonView = 0;
    }

    @Override
    public void close() {
        mc.renderViewEntity = primary;
        mc.objectMouseOver = hit;
        mc.pointedEntity = pointed;
        mc.gameSettings.hideGUI = hidden;
        mc.gameSettings.viewBobbing = bob;
        mc.gameSettings.anaglyph = anaglyph;
        mc.gameSettings.thirdPersonView = perspective;
        entities.livingPlayer = viewer;
        entities.field_147941_i = target;
        tiles.field_147551_g = tileViewer;
        RenderManager.renderPosX = positions[0];
        RenderManager.renderPosY = positions[1];
        RenderManager.renderPosZ = positions[2];
        entities.viewerPosX = positions[3];
        entities.viewerPosY = positions[4];
        entities.viewerPosZ = positions[5];
        TileEntityRendererDispatcher.staticPlayerX = positions[6];
        TileEntityRendererDispatcher.staticPlayerY = positions[7];
        TileEntityRendererDispatcher.staticPlayerZ = positions[8];
        tiles.field_147560_j = positions[9];
        tiles.field_147561_k = positions[10];
        tiles.field_147558_l = positions[11];
        EntityFX.interpPosX = positions[12];
        EntityFX.interpPosY = positions[13];
        EntityFX.interpPosZ = positions[14];
        entities.playerViewX = angles[0];
        entities.playerViewY = angles[1];
        tiles.field_147562_h = angles[2];
        tiles.field_147563_i = angles[3];
        ActiveRenderInfo.objectX = angles[4];
        ActiveRenderInfo.objectY = angles[5];
        ActiveRenderInfo.objectZ = angles[6];
        ActiveRenderInfo.rotationX = angles[7];
        ActiveRenderInfo.rotationZ = angles[8];
        ActiveRenderInfo.rotationXY = angles[9];
        ActiveRenderInfo.rotationXZ = angles[10];
        ActiveRenderInfo.rotationYZ = angles[11];
        rendering = false;
        ForgeHooksClient.setRenderPass(pass);
    }

    static void render(Minecraft mc, FreecamEntity camera, float partial) {
        if (rendering) return;
        int framebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if (framebuffer == 0 || framebuffer != mc.getFramebuffer().framebufferObject)
            throw new IllegalStateException("No Offscreen render target");
        int mode = GL11.glGetInteger(GL11.GL_MATRIX_MODE), texture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT | GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try (var state = new WorldViewPass(mc, camera)) {
            camera.beginFrame(partial);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            mc.entityRenderer.renderWorld(partial, 0L);
        } finally {
            camera.endFrame();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(mode);
            GL11.glPopClientAttrib();
            GL11.glPopAttrib();
            OpenGlHelper.setActiveTexture(texture);
        }
    }
}
