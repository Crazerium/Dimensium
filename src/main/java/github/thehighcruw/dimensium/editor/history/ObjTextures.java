/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.relauncher.ReflectionHelper;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;

/** Snapshot sprites on the game thread. The file writer never calls Minecraft or OpenGL. */
final class ObjTextures implements AutoCloseable {

    private final Map<String, Integer> sprites = new HashMap<>();
    private final TextureStore images;
    private final Map<Long, int[]> blocks = new HashMap<>();
    ObjBatch batch = new ObjBatch();
    private final Map<String, int[][]> animations = new HashMap<>();
    private final Map<Long, Integer> tinted = new HashMap<>();
    private static final int MAX_IMAGE_PIXELS = 16 * 1024 * 1024;

    ObjTextures() {
        this(MAX_IMAGE_PIXELS);
    }

    ObjTextures(int residentPixels) {
        images = new TextureStore(residentPixels);
    }

    @Override
    public void close() {
        images.close();
    }

    void capture(TileVisuals.Box box, Block block, int meta, int color) {
        if (block == null) return;
        long key = (long) Block.getIdFromBlock(block) << 32 | (meta & 0xffffffffL);
        int[] sides = blocks.computeIfAbsent(key, k -> {
            int[] result = new int[6];
            for (int side = 0; side < 6; side++) {
                try {
                    var icon = block.getIcon(side, meta);
                    if (icon == null || "missingno".equals(icon.getIconName())) continue;
                    result[side] = sprite(icon, 0xffffff);
                } catch (RuntimeException | LinkageError unsupported) {
                    // Some mod renderers require a live tile. Keep the colour for that face.
                }
            }
            return result;
        });
        if (color >= 0) {
            sides = sides.clone();
            for (int side = 0; side < sides.length; side++) sides[side] = tint(sides[side], color);
        }
        assign(box, sides, false);
    }

    void assign(TileVisuals.Box box, int[] sides, boolean plant) {
        batch.faces.put(box, sides);
        if (plant) batch.plants.add(box);
    }

    int resource(ResourceLocation location) {
        if (location == null) return 0;
        return sprites.computeIfAbsent("file:" + location, k -> {
            try (var in = Minecraft.getMinecraft()
                    .getResourceManager()
                    .getResource(location)
                    .getInputStream()) {
                var image = ImageIO.read(in);
                return image == null || image.getWidth() * (long) image.getHeight() > MAX_IMAGE_PIXELS ? 0 : add(image);
            } catch (IOException | RuntimeException missing) {
                return 0;
            }
        });
    }

    int sprite(IIcon icon, int color) {
        if (icon == null || "missingno".equals(icon.getIconName())) return 0;
        int id = sprites.computeIfAbsent("block:" + icon.getIconName(), k -> load(icon, "blocks"));
        return tint(id, color & 0xffffff);
    }

    int item(IIcon icon) {
        if (icon == null || "missingno".equals(icon.getIconName())) return 0;
        return sprites.computeIfAbsent("item:" + icon.getIconName(), k -> load(icon, "items"));
    }

    int tint(int id, int color) {
        if (id == 0 || color == 0xffffff) return id;
        long key = ((long) id << 24) | color;
        var cached = tinted.get(key);
        if (cached != null) return cached;
        var src = images.get(id - 1);
        int w = src.getWidth(), h = src.getHeight();

        var copy = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] px = src.getRGB(0, 0, w, h, null, 0, w);
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            px[i] = (p & 0xff000000)
                    | ((p >> 16 & 255) * (color >> 16 & 255) / 255 << 16)
                    | ((p >> 8 & 255) * (color >> 8 & 255) / 255 << 8)
                    | (p & 255) * (color & 255) / 255;
        }
        copy.setRGB(0, 0, w, h, px, 0, w);
        int result = add(copy);
        tinted.put(key, result);
        var animation = animations.get("t" + id);
        if (animation != null) {
            var frames = new int[animation.length][];
            for (int i = 0; i < frames.length; i++)
                frames[i] = new int[] {tint(animation[i][0], color), animation[i][1]};
            animations.put("t" + result, frames);
        }
        return result;
    }

    int animate(int[] frames, AnimationMetadataSection metadata) {
        if (frames.length == 0) return 0;
        int n = metadata == null ? 0 : metadata.getFrameCount();
        int count = n > 0 ? n : frames.length;
        if (count < 1 || count > 4096) return frames[0];
        int[][] sequence = new int[count][];
        for (int i = 0; i < count; i++) {
            int index = n > 0 ? metadata.getFrameIndex(i) : i;
            if (index < 0 || index >= frames.length || frames[index] == 0) return frames[0];
            int duration = metadata == null ? 1 : n > 0 ? metadata.getFrameTimeSingle(i) : metadata.getFrameTime();
            sequence[i] = new int[] {frames[index], Math.max(1, duration)};
        }
        int first = sequence[0][0];
        if (count > 1) animations.put("t" + first, sequence);
        return first;
    }

    private int load(IIcon icon, String atlas) {
        int w = icon.getIconWidth(), h = icon.getIconHeight();
        if (w <= 0 || h <= 0 || w > 2048 || h > 2048) return 0;
        if (icon instanceof TextureAtlasSprite sprite && sprite.getFrameCount() > 0) {
            int count = sprite.getFrameCount();
            if (count > 4096) count = 1;
            int[] frames = new int[count];
            for (int i = 0; i < count; i++) {
                var levels = sprite.getFrameTextureData(i);
                if (levels == null || levels.length == 0 || levels[0] == null || levels[0].length < w * h) continue;
                var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, w, h, levels[0], 0, w);
                frames[i] = add(image);
            }
            AnimationMetadataSection info = null;
            if (count > 1) {
                try {
                    info = ReflectionHelper.getPrivateValue(
                            TextureAtlasSprite.class, sprite, "animationMetadata", "field_110982_k");
                } catch (RuntimeException unavailable) {
                    /* sequential frames */
                }
            }
            int first = animate(frames, info);
            if (first != 0) return first;
        }
        // Atlas optimizers can discard the CPU copy after stitching.
        var name = new ResourceLocation(icon.getIconName());
        var resource = new ResourceLocation(
                name.getResourceDomain(), "textures/" + atlas + "/" + name.getResourcePath() + ".png");
        try {
            var file = Minecraft.getMinecraft().getResourceManager().getResource(resource);
            try (var in = file.getInputStream()) {
                var image = ImageIO.read(in);
                if (image == null || image.getWidth() < w || image.getHeight() < h) return 0;
                var meta = (AnimationMetadataSection) file.getMetadata("animation");
                int count = meta == null ? 1 : Math.min(4096, image.getHeight() / h);
                int[] frames = new int[count];
                for (int i = 0; i < count; i++) {
                    var frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                    frame.setRGB(0, 0, w, h, image.getRGB(0, i * h, w, h, null, 0, w), 0, w);
                    frames[i] = add(frame);
                }
                return animate(frames, meta);
            }
        } catch (IOException | RuntimeException missing) {
            return 0;
        }
    }

    int add(BufferedImage image) {
        return images.add(image);
    }

    void write(Path root, java.io.Writer mtl) throws IOException {
        images.check();
        if (images.size() == 0) return;
        var dir = Files.createDirectories(root.resolve("textures"));
        if (!animations.isEmpty()) {
            try (var out = Files.newBufferedWriter(root.resolve("animations.json"))) {
                new com.google.gson.Gson().toJson(animations, out);
            }
            try (var script = ObjTextures.class.getResourceAsStream("/assets/dimensium/export/animate.py")) {
                if (script != null) Files.copy(script, root.resolve("animate.py"));
            }
        }
        var animated = new java.util.BitSet();
        for (var sequence : animations.values()) for (var frame : sequence) animated.set(frame[0]);
        int id = 0;
        while (id < images.size()) {
            var image = images.get(id);
            String key = "t" + (++id);
            ImageIO.write(image, "png", dir.resolve(key + ".png").toFile());
            mtl.write("newmtl " + key + "\nKd 1 1 1\nmap_Kd textures/" + key + ".png\n");
            BufferedImage mask = null;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int a = image.getRGB(x, y) >>> 24;
                    if (a == 255 && (mask != null || !animated.get(id))) continue;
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
