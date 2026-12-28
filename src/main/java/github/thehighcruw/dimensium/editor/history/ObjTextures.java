/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ResourceLocation;

/** Snapshot sprites on the game thread. The file writer never calls Minecraft or OpenGL. */
final class ObjTextures {

    private final Map<String, Integer> sprites = new HashMap<>();
    private final List<BufferedImage> images = new ArrayList<>();
    private final Map<Long, int[]> blocks = new HashMap<>();
    private final Map<TileVisuals.Box, int[]> faces = new IdentityHashMap<>();
    private final Set<TileVisuals.Box> plants = Collections.newSetFromMap(new IdentityHashMap<>());
    private int remaining = 16 * 1024 * 1024;

    void capture(TileVisuals.Box box, Block block, int meta, boolean whole) {
        if (block == null) return;
        long key = (long) Block.getIdFromBlock(block) << 32 | (meta & 0xffffffffL);
        int[] sides = blocks.computeIfAbsent(key, k -> {
            int[] result = new int[6];
            for (int side = 0; side < 6; side++) {
                try {
                    var icon = block.getIcon(side, meta);
                    if (icon == null || "missingno".equals(icon.getIconName())) continue;
                    result[side] = sprites.computeIfAbsent(icon.getIconName(), name -> load(icon));
                } catch (RuntimeException | LinkageError unsupported) {
                    // Some mod renderers require a live tile. Keep the colour for that face.
                }
            }
            return result;
        });
        boolean plant = false;
        if (whole) {
            try {
                plant = block.getRenderType() == 1;
            } catch (RuntimeException | LinkageError unsupported) {
                // Retain the collision geometry.
            }
        }
        assign(box, sides, plant);
    }

    void assign(TileVisuals.Box box, int[] sides, boolean plant) {
        faces.put(box, sides);
        if (plant) plants.add(box);
    }

    int face(TileVisuals.Box box, int side) {
        var sides = faces.get(box);
        return sides == null ? 0 : sides[side];
    }

    boolean plant(TileVisuals.Box box) {
        return plants.contains(box);
    }

    private int load(net.minecraft.util.IIcon icon) {
        int w = icon.getIconWidth(), h = icon.getIconHeight();
        if (w <= 0 || h <= 0 || w > 2048 || h > 2048 || w * h > remaining) return 0;
        if (icon instanceof TextureAtlasSprite sprite && sprite.getFrameCount() > 0) {
            var levels = sprite.getFrameTextureData(0);
            if (levels != null && levels.length > 0 && levels[0] != null && levels[0].length >= w * h) {
                var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, w, h, levels[0], 0, w);
                return add(image);
            }
        }
        // Atlas optimizers can discard the CPU copy after stitching.
        var name = new ResourceLocation(icon.getIconName());
        var resource =
                new ResourceLocation(name.getResourceDomain(), "textures/blocks/" + name.getResourcePath() + ".png");
        try (var in = Minecraft.getMinecraft()
                .getResourceManager()
                .getResource(resource)
                .getInputStream()) {
            var image = ImageIO.read(in);
            return image == null || image.getWidth() < w || image.getHeight() < h
                    ? 0
                    : add(image.getSubimage(0, 0, w, h));
        } catch (IOException missing) {
            return 0;
        }
    }

    int add(BufferedImage image) {
        images.add(image);
        remaining -= image.getWidth() * image.getHeight();
        return images.size();
    }

    void write(Path root, java.io.Writer mtl) throws IOException {
        if (images.isEmpty()) return;
        var dir = Files.createDirectories(root.resolve("textures"));
        int id = 0;
        for (var image : images) {
            String key = "t" + (++id);
            ImageIO.write(image, "png", dir.resolve(key + ".png").toFile());
            mtl.write("newmtl " + key + "\nKd 1 1 1\nmap_Kd textures/" + key + ".png\n");
            BufferedImage mask = null;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int a = image.getRGB(x, y) >>> 24;
                    if (a == 255) continue;
                    if (mask == null) {
                        mask = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
                        Arrays.fill(
                                ((java.awt.image.DataBufferInt) mask.getRaster().getDataBuffer()).getData(), 0xffffff);
                    }
                    mask.setRGB(x, y, a * 0x010101);
                }
            }
            if (mask != null) {
                ImageIO.write(mask, "png", dir.resolve(key + "_alpha.png").toFile());
                mtl.write("map_d textures/" + key + "_alpha.png\n");
            }
        }
    }
}
