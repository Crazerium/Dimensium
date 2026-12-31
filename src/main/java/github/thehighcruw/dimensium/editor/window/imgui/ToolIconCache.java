/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.imgui;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.Tool;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Loads tool icon PNGs from assets/dimensium/textures/tools/<name>.png and caches
 * them as GL textures for use with ImGui's draw list. Returns 0 for any tool
 * whose icon file is missing or fails to load.
 *
 * UV coordinates are 0,0 → 1,1 (top-left origin), unlike FBO-baked item icons
 * in ItemIconCache which require a vertical flip.
 */
@SideOnly(Side.CLIENT)
public final class ToolIconCache {

    public static final ToolIconCache INSTANCE = new ToolIconCache();

    private ToolIconCache() {}

    private static final int BYTES_PER_PIXEL = 4;

    private final Map<Tool, Integer> cache = new EnumMap<>(Tool.class);

    /** Returns the GL texture ID for the given tool's icon, or 0 if absent/failed. */
    public int getTexture(Tool tool) {
        if (cache.isEmpty()) loadAll();
        return cache.getOrDefault(tool, 0);
    }

    private void loadAll() {
        for (Tool tool : Tool.values()) {
            cache.put(tool, loadIcon(tool.name().toLowerCase(java.util.Locale.ROOT)));
        }
    }

    void clear() {
        for (int id : cache.values()) if (id > 0) GL11.glDeleteTextures(id);
        cache.clear();
    }

    static int custom(String name, int maxSize) {
        var file = EditorThemes.icon(name);
        if (file != null) {
            try (var stream = ImageIO.createImageInputStream(file)) {
                var readers = ImageIO.getImageReadersByFormatName("png");
                if (readers.hasNext()) {
                    var reader = readers.next();
                    try {
                        reader.setInput(stream);
                        int side = Math.max(reader.getWidth(0), reader.getHeight(0));
                        int step = Math.max(1, 1 + (side - 1) / maxSize);
                        var cfg = reader.getDefaultReadParam();
                        cfg.setSourceSubsampling(step, step, 0, 0);
                        return upload(reader.read(0, cfg));
                    } finally {
                        reader.dispose();
                    }
                }
            } catch (Exception invalid) {
                github.thehighcruw.dimensium.Dimensium.logger.warn("Cannot load theme image {}", file, invalid);
            }
        }
        return 0;
    }

    private static int loadIcon(String name) {
        int custom = custom(name, 256);
        if (custom > 0) return custom;
        try {
            ResourceLocation location = new ResourceLocation("dimensium", "textures/tools/" + name + ".png");
            try (InputStream stream = Minecraft.getMinecraft()
                    .getResourceManager()
                    .getResource(location)
                    .getInputStream()) {
                BufferedImage img = ImageIO.read(stream);
                return img == null ? 0 : upload(img);
            }
        } catch (Exception e) {
            return 0;
        }
    }

    private static int upload(BufferedImage img) {
        int width = img.getWidth();
        int height = img.getHeight();
        int[] pixels = img.getRGB(0, 0, width, height, null, 0, width);
        ByteBuffer buffer = ByteBuffer.allocateDirect(width * height * BYTES_PER_PIXEL);
        for (int pixel : pixels) {
            buffer.put((byte) ((pixel >> 16) & 0xFF));
            buffer.put((byte) ((pixel >> 8) & 0xFF));
            buffer.put((byte) (pixel & 0xFF));
            buffer.put((byte) ((pixel >> 24) & 0xFF));
        }
        buffer.flip();

        int texId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return texId;
    }
}
