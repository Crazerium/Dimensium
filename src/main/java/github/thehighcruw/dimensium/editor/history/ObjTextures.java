/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.relauncher.ReflectionHelper;
import github.thehighcruw.dimensium.DimensiumConfig;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

    final ObjEffects effects = new ObjEffects(DimensiumConfig.exportEffectTicks);
    private final Map<String, Integer> sprites = new HashMap<>();
    private final TextureStore images;
    private final Map<Integer, Integer> staticSprites = new HashMap<>();
    private final float waterOpacity = DimensiumConfig.exportWaterOpacity;
    private final Map<Integer, Integer> waterVariants = new HashMap<>();

    int water(int id) {
        if (id == 0 || waterOpacity >= 1) return id;
        var cached = waterVariants.get(id);
        if (cached != null) return cached;
        var source = images.get(id - 1);
        int w = source.getWidth(), h = source.getHeight();
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = source.getRGB(0, 0, w, h, null, 0, w);
        for (int i = 0; i < pixels.length; i++)
            pixels[i] = Math.round((pixels[i] >>> 24) * waterOpacity) << 24 | pixels[i] & 0xffffff;
        image.setRGB(0, 0, w, h, pixels, 0, w);
        var animation = animations.get("t" + id);
        int result = animation == null ? staticSprite(image) : add(image);
        waterVariants.put(id, result);
        if (animation != null) {
            int[][] frames = new int[animation.length][];
            for (int i = 0; i < frames.length; i++) frames[i] = new int[] {water(animation[i][0]), animation[i][1]};
            animations.put("t" + result, frames);
        }
        return result;
    }

    int staticSprite(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        int[] row = new int[w];
        int hash = w * 31 + h;
        for (int y = 0; y < h; y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            hash = 31 * hash + java.util.Arrays.hashCode(row);
        }
        var id = staticSprites.get(hash);
        if (id != null && !animations.containsKey("t" + id) && identical(image, images.get(id - 1), row)) return id;
        int result = add(image);
        staticSprites.put(hash, result);
        return result;
    }

    private static boolean identical(BufferedImage image, BufferedImage old, int[] row) {
        int w = image.getWidth(), h = image.getHeight();
        if (w != old.getWidth() || h != old.getHeight()) return false;
        int[] other = new int[w];
        for (int y = 0; y < h; y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            old.getRGB(0, y, w, 1, other, 0, w);
            if (!java.util.Arrays.equals(row, other)) return false;
        }
        return true;
    }

    private final Map<Integer, Integer> emissions = new HashMap<>();
    private final Map<Long, Integer> lit = new HashMap<>();
    private int emission;

    void light(int value) {
        emission = Math.max(0, Math.min(15, value));
    }

    int light() {
        return emission;
    }

    int material(int texture) {
        return material(texture, emission);
    }

    int material(int texture, int emission) {
        if (emission == 0 || texture == 0) return texture;
        return lit.computeIfAbsent(((long) texture << 4) | emission, key -> {
            int id = add(images.get(texture - 1));
            emissions.put(id, emission);
            var frames = animations.get("t" + texture);
            if (frames != null) animations.put("t" + id, frames);
            return id;
        });
    }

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

    static void completeSides(int[] sides, int item) {
        int common = 0;
        for (int id : sides) if (id > 0) common = common == 0 || common == id ? id : -1;
        for (int i = 0; i < sides.length; i++)
            if (sides[i] == 0) sides[i] = sides[i ^ 1] > 0 ? sides[i ^ 1] : common > 0 ? common : item;
    }

    void captureMicro(
            TileVisuals.Box box,
            MicroMaterialIcons icons,
            net.minecraft.world.IBlockAccess world,
            github.thehighcruw.dimensium.shared.math.Vec3DInt at) {
        light(icons.light());
        int[] faces = new int[6];
        for (int side = 0; side < 6; side++) {
            int color = icons.color(side, world, at.x(), at.y(), at.z());
            int id = sprite(icons.icon(side), color);
            faces[side] = id != 0 ? id : tint(item(icons.itemIcon(false)), color);
        }
        completeSides(faces, 0);
        assign(box, faces, false);
    }

    void itemFallback(int[] sides, Block block, int meta) {
        completeSides(sides, 0);
        if (java.util.Arrays.stream(sides).allMatch(id -> id > 0)) return;
        try {
            var stack = new net.minecraft.item.ItemStack(block, 1, meta);
            if (stack.getItem() == null) return;
            var icon = stack.getItem().getIcon(stack, 0);
            int fallback = stack.getItemSpriteNumber() == 0 ? sprite(icon, 0xffffff) : item(icon);
            completeSides(sides, fallback);
        } catch (RuntimeException | LinkageError ignored) {
            // A tile-only block may have no inventory item.
        }
    }

    void captureLamp(
            TileVisuals.Box box,
            Block block,
            int meta,
            net.minecraft.world.IBlockAccess world,
            github.thehighcruw.dimensium.shared.math.Vec3DInt at) {
        capture(box, block, meta, 0xffffff, null);
        int[] faces = batch.faces.get(box).clone();
        for (int side = 0; side < 6; side++) {
            try {
                int id = sprite(block.getIcon(world, at.x(), at.y(), at.z(), side), 0xffffff);
                if (id != 0) faces[side] = material(id);
            } catch (RuntimeException | LinkageError unsupported) {
                // Retain the metadata sprite when a neighbour was unloaded.
            }
        }
        batch.faces.put(box, faces);
    }

    void capture(TileVisuals.Box box, Block block, int meta, int color, PartAccess access) {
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
        if (access != null) {
            sides = sides.clone();
            for (int side = 0; side < 6; side++) {
                try {
                    int worldSprite = sprite(access.icon(side), 0xffffff);
                    if (worldSprite != 0) sides[side] = worldSprite;
                } catch (RuntimeException | LinkageError unsupported) {
                    // Keep the cached per-metadata sprite for this face.
                }
            }
        }
        itemFallback(sides, block, meta);
        if (color < 0)
            try {
                color = block.getRenderColor(meta) & 0xffffff;
            } catch (RuntimeException | LinkageError unsupported) {
                color = -1;
            }
        if (color >= 0 && color != 0xffffff) {
            sides = sides.clone();
            for (int side = 0; side < sides.length; side++) sides[side] = tint(sides[side], color);
        }
        if (block.getMaterial() == net.minecraft.block.material.Material.water) {
            sides = sides.clone();
            for (int i = 0; i < sides.length; i++) sides[i] = water(sides[i]);
        }
        var panel = batch.panels.get(box);
        if (panel != null) {
            int[] local = sides;
            sides = new int[6];
            for (int side = 0; side < 6; side++) sides[side] = local[panel.sourceSide(side)];
        }
        assign(box, sides, false);
    }

    void assign(TileVisuals.Box box, int[] sides, boolean plant) {
        if (emission != 0) {
            sides = sides.clone();
            for (int i = 0; i < sides.length; i++) sides[i] = material(sides[i]);
        }
        batch.faces.put(box, sides);
        if (plant) batch.plants.add(box);
    }

    int signText(String[] text) {
        if (text == null || java.util.Arrays.stream(text).allMatch(line -> line == null || line.isEmpty())) return 0;
        // Length prefixes keep commas and brackets in the actual text unambiguous.
        var key = new StringBuilder("sign:");
        for (String line : text)
            key.append(line == null ? -1 : line.length()).append(':').append(line);
        return sprites.computeIfAbsent(key.toString(), k -> staticSprite(signTexture(null, text)));
    }

    static BufferedImage signTexture(BufferedImage original, String[] text) {
        // ModelSign's front board occupies the 24 x 12 rectangle at (2,2) in a 64 x 32 sheet.
        var image = new BufferedImage(512, 256, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            if (original != null) graphics.drawImage(original, 0, 0, 512, 256, null);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(Color.BLACK);
            graphics.setClip(16, 16, 192, 96);
            for (int i = 0; i < Math.min(4, text.length); i++) {
                if (text[i] == null) continue;
                var line = text[i].replaceAll("§[0-9a-fk-orA-FK-OR]", "");
                int size = 19;
                do {
                    graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size--));
                } while (size > 5 && graphics.getFontMetrics().stringWidth(line) > 186);
                graphics.drawString(line, 112 - graphics.getFontMetrics().stringWidth(line) / 2, 35 + i * 24);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    int resource(ResourceLocation location) {
        if (location == null) return 0;
        return sprites.computeIfAbsent("file:" + location, k -> {
            try (var in = Minecraft.getMinecraft()
                    .getResourceManager()
                    .getResource(location)
                    .getInputStream()) {
                var image = ImageIO.read(in);
                return image == null || image.getWidth() * (long) image.getHeight() > MAX_IMAGE_PIXELS
                        ? 0
                        : staticSprite(image);
            } catch (IOException | RuntimeException missing) {
                return 0;
            }
        });
    }

    // Distinct CTM and generated variants can share a resource name.
    static String spriteKey(String atlas, IIcon icon) {
        return atlas + ":"
                + icon.getIconName()
                + "@"
                + icon.getMinU()
                + ","
                + icon.getMinV()
                + ","
                + icon.getMaxU()
                + ","
                + icon.getMaxV();
    }

    int sprite(IIcon icon, int color) {
        if (icon == null || "missingno".equals(icon.getIconName())) return 0;
        int id = sprites.computeIfAbsent(spriteKey("block", icon), k -> load(icon, "blocks"));
        return tint(id, color & 0xffffff);
    }

    int item(IIcon icon) {
        if (icon == null || "missingno".equals(icon.getIconName())) return 0;
        return sprites.computeIfAbsent(spriteKey("item", icon), k -> load(icon, "items"));
    }

    private final Map<Long, Integer> translucent = new HashMap<>();

    static int multiplyAlpha(int pixel, int opacity) {
        return (pixel & 0xffffff) | ((((pixel >>> 24) * opacity + 127) / 255) << 24);
    }

    int alpha(int id, int opacity) {
        if (id == 0 || opacity == 255) return id;
        long key = ((long) id << 8) | opacity;
        Integer existing = translucent.get(key);
        if (existing != null) return existing;
        var source = images.get(id - 1);
        int w = source.getWidth(), h = source.getHeight();
        var pixels = source.getRGB(0, 0, w, h, null, 0, w);
        for (int i = 0; i < pixels.length; i++) pixels[i] = multiplyAlpha(pixels[i], opacity);
        var target = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        target.setRGB(0, 0, w, h, pixels, 0, w);
        var animation = animations.get("t" + id);
        int result = animation == null ? staticSprite(target) : add(target);
        translucent.put(key, result);
        if (animation != null) {
            var sequence = new int[animation.length][];
            for (int i = 0; i < sequence.length; i++)
                sequence[i] = new int[] {alpha(animation[i][0], opacity), animation[i][1]};
            animations.put("t" + result, sequence);
        }
        return result;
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
        var animation = animations.get("t" + id);
        int result = animation == null ? staticSprite(copy) : add(copy);
        tinted.put(key, result);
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
        boolean view = !(icon instanceof TextureAtlasSprite);
        if (view) {
            int id = atlasView(icon, atlas);
            if (id != 0) return id;
        }
        try {
            int id = loadFrames(icon, atlas);
            if (id != 0) return id;
        } catch (RuntimeException | LinkageError unavailable) {
            // Dynamic atlas sprites may not have a matching PNG.
        }
        return view ? 0 : atlasView(icon, atlas);
    }

    private int atlasView(IIcon icon, String atlas) {
        try {
            var image = AtlasPixels.read(icon, "items".equals(atlas));
            if (image != null) return staticSprite(image);
        } catch (RuntimeException | LinkageError unsupported) {
            // No framebuffer support or no current GL context.
        }
        return 0;
    }

    private int loadFrames(IIcon icon, String atlas) {
        int w = icon.getIconWidth(), h = icon.getIconHeight();
        if (w <= 0 || h <= 0 || w > 2048 || h > 2048) return 0;
        try {
            if (icon instanceof TextureAtlasSprite sprite && sprite.getFrameCount() > 0) {
                int count = sprite.getFrameCount();
                if (count > 4096) count = 1;
                int[] frames = new int[count];
                for (int i = 0; i < count; i++) {
                    var levels = sprite.getFrameTextureData(i);
                    if (levels == null || levels.length == 0 || levels[0] == null || levels[0].length < w * h) continue;
                    var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                    image.setRGB(0, 0, w, h, levels[0], 0, w);
                    frames[i] = count == 1 ? staticSprite(image) : add(image);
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
        } catch (RuntimeException | LinkageError discarded) {
            // Optimised clients may discard the atlas frames after uploading them.
        }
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
                    frames[i] = count == 1 ? staticSprite(frame) : add(frame);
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

    void writeSprite(int id, Path file) throws IOException {
        images.check();
        var image = images.get(id - 1);
        var sequence = animations.get("t" + id);
        if (sequence != null) {
            var strip = animationStrip(image, sequence, file);
            if (strip != null) image = strip;
        }
        if (!ImageIO.write(image, "png", file.toFile())) throw new IOException("PNG writer unavailable");
    }

    // MiEx uses a resource pack. Preserve frame order and timing without duplicating repeated frames.
    private BufferedImage animationStrip(BufferedImage first, int[][] sequence, Path file) throws IOException {
        var frames = new java.util.LinkedHashMap<Integer, Integer>();
        var order = new com.google.gson.JsonArray();
        for (var step : sequence) {
            int index = frames.computeIfAbsent(step[0], id -> frames.size());
            var entry = new com.google.gson.JsonObject();
            entry.addProperty("index", index);
            entry.addProperty("time", step[1]);
            order.add(entry);
        }
        int w = first.getWidth(), h = first.getHeight();
        if (frames.size() < 2 || (long) w * h * frames.size() > MAX_IMAGE_PIXELS) return null;
        var strip = new BufferedImage(w, h * frames.size(), BufferedImage.TYPE_INT_ARGB);
        int[] row = new int[w];
        for (var frame : frames.entrySet()) {
            var image = images.get(frame.getKey() - 1);
            if (image.getWidth() != w || image.getHeight() != h) return null;
            for (int y = 0; y < h; y++) {
                image.getRGB(0, y, w, 1, row, 0, w);
                strip.setRGB(0, h * frame.getValue() + y, w, 1, row, 0, w);
            }
        }
        var metadata = new com.google.gson.JsonObject();
        metadata.addProperty("width", w);
        metadata.addProperty("height", h);
        metadata.add("frames", order);
        try (var out = Files.newBufferedWriter(file.resolveSibling(file.getFileName() + ".mcmeta"))) {
            new com.google.gson.Gson().toJson(java.util.Collections.singletonMap("animation", metadata), out);
        }
        return strip;
    }

    void write(Path root, java.io.Writer mtl) throws IOException {
        write(root, mtl, new SelectionExport.Cursor());
    }

    void write(Path root, java.io.Writer mtl, SelectionExport.Cursor cursor) throws IOException {
        images.check();
        effects.write(root);
        var plain = cursor.names.get(0);
        if (plain != null) {
            for (var entry : plain.entrySet()) {
                mtl.write("newmtl " + entry.getValue() + "\nKd 0.7 0.7 0.7\n");
                surface(mtl, entry.getKey().metallic(), entry.getKey().glass());
            }
        }
        var dir = Files.createDirectories(root.resolve("textures"));
        if (!animations.isEmpty()) {
            try (var out = Files.newBufferedWriter(root.resolve("animations.json"))) {
                new com.google.gson.Gson().toJson(animations, out);
            }
        }
        try (var script = ObjTextures.class.getResourceAsStream("/assets/dimensium/export/animate.py")) {
            if (script != null) {
                var target = root.resolve("animate.py");
                Files.copy(script, target);
                Files.copy(target, root.resolve("import_selection.py"));
                Files.copy(target, root.resolve("save_selection.py"));
            }
        }
        int id = 0;
        while (id < images.size()) {
            var image = images.get(id);
            String key = "t" + (++id);
            ImageIO.write(image, "png", dir.resolve(key + ".png").toFile());
            // Texture filenames also identify animation frames, but only referenced materials belong in the MTL.
            if (cursor.anonymous.contains(id) || cursor.anonymous.isEmpty() && cursor.names.isEmpty())
                writeMaterial(mtl, id, key, key, false, false);
            var names = cursor.names.get(id);
            if (names != null) {
                if (names.keySet().stream().anyMatch(SelectionExport.Cursor.Label::metallic))
                    ImageIO.write(
                            normalMap(image),
                            "png",
                            dir.resolve(key + "_normal.png").toFile());
                for (var entry : names.entrySet())
                    writeMaterial(
                            mtl,
                            id,
                            key,
                            entry.getValue(),
                            entry.getKey().metallic(),
                            entry.getKey().glass());
            }
        }
    }

    private static double height(BufferedImage input, int x, int y) {
        int p = input.getRGB(Math.floorMod(x, input.getWidth()), Math.floorMod(y, input.getHeight()));
        return ((p >> 16 & 255) * .2126 + (p >> 8 & 255) * .7152 + (p & 255) * .0722) * (p >>> 24) / 65025;
    }

    // Wrap derivatives at the texture seam. Increasing image Y points down in the OBJ UV convention.
    static BufferedImage normalMap(BufferedImage input) {
        int w = input.getWidth(), h = input.getHeight();
        var output = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double nx = (height(input, x - 1, y) - height(input, x + 1, y)) * .5;
                double ny = (height(input, x, y + 1) - height(input, x, y - 1)) * .5;
                double scale = 127.5 / Math.sqrt(nx * nx + ny * ny + 1);
                output.setRGB(
                        x,
                        y,
                        ((int) Math.round(127.5 + nx * scale) << 16)
                                | ((int) Math.round(127.5 + ny * scale) << 8)
                                | (int) Math.round(127.5 + scale));
            }
        return output;
    }

    static void surface(java.io.Writer mtl, boolean metallic, boolean glass) throws IOException {
        if (metallic) mtl.write("Pm 1\nPr 0.5\n");
        else if (glass) mtl.write("illum 7\nNi 1.5\nPr 0.05\n");
    }

    private void writeMaterial(java.io.Writer mtl, int id, String key, String name, boolean metallic, boolean glass)
            throws IOException {
        mtl.write("newmtl " + name + "\nKd 1 1 1\nmap_Kd textures/" + key + ".png\n");
        surface(mtl, metallic, glass);
        if (metallic) mtl.write("norm textures/" + key + "_normal.png\n");
        if (emissions.containsKey(id)) {
            float light = emissions.get(id) / 15f;
            mtl.write("Ke " + light + " " + light + " " + light + "\nmap_Ke textures/" + key + ".png\n");
        }
    }
}
