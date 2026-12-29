/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/** Last resort for generated sprites with no resource file or retained CPU frame. Render thread only. */
final class AtlasPixels {

    private AtlasPixels() {}

    static BufferedImage read(TextureAtlasSprite sprite, boolean items) {
        int w = sprite.getIconWidth(), h = sprite.getIconHeight();
        if (w < 1 || h < 1 || w > 2048 || h > 2048 || sprite.getOriginX() < 0 || sprite.getOriginY() < 0) return null;
        var location = items ? TextureMap.locationItemsTexture : TextureMap.locationBlocksTexture;
        var texture = Minecraft.getMinecraft().getTextureManager().getTexture(location);
        if (!(texture instanceof TextureMap map)
                || map.getAtlasSprite(sprite.getIconName()) != sprite
                || GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) != 0) return null;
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
                GL11.glReadPixels(
                        sprite.getOriginX(),
                        sprite.getOriginY(),
                        w,
                        h,
                        GL12.GL_BGRA,
                        GL12.GL_UNSIGNED_INT_8_8_8_8_REV,
                        buffer);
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
