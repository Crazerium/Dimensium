/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.IIcon;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/** Last resort for generated sprites with no resource file or retained CPU frame. Render thread only. */
final class AtlasPixels {

    private AtlasPixels() {}

    // Atlas optimizers and CTM mods can return an IIcon view over part of another sprite.
    static int[] region(int width, int height, float u0, float v0, float u1, float v1) {
        if (width <= 0 || height <= 0 || !(u0 >= 0 && u0 < u1 && u1 <= 1 && v0 >= 0 && v0 < v1 && v1 <= 1)) return null;
        int x = Math.round(width * u0), y = Math.round(height * v0);
        int w = Math.round(width * u1) - x, h = Math.round(height * v1) - y;
        return w > 0 && h > 0 && w <= 2048 && h <= 2048 ? new int[] {x, y, w, h} : null;
    }

    static BufferedImage read(IIcon sprite, boolean items) {
        var location = items ? TextureMap.locationItemsTexture : TextureMap.locationBlocksTexture;
        var texture = Minecraft.getMinecraft().getTextureManager().getTexture(location);
        if (!(texture instanceof TextureMap) || GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) != 0) return null;
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int[] crop;
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
            crop = region(
                    GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH),
                    GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT),
                    sprite.getMinU(),
                    sprite.getMinV(),
                    sprite.getMaxU(),
                    sprite.getMaxV());
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
        }
        if (crop == null) return null;
        int w = crop[2], h = crop[3];
        int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int fbo = GL30.glGenFramebuffers();
        if (fbo == 0) return null;
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
            GL30.glFramebufferTexture2D(
                    GL30.GL_READ_FRAMEBUFFER,
                    GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D,
                    texture.getGlTextureId(),
                    0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) return null;
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            int[] pixels = new int[w * h];
            var buffer = org.lwjgl.BufferUtils.createIntBuffer(pixels.length);
            GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
            try {
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
                GL11.glPixelStorei(GL11.GL_PACK_SWAP_BYTES, 0);
                GL11.glReadPixels(crop[0], crop[1], w, h, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer);
                buffer.get(pixels);
            } finally {
                GL11.glPopClientAttrib();
            }
            var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, w, h, pixels, 0, w);
            return image;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
            GL30.glDeleteFramebuffers(fbo);
        }
    }
}
