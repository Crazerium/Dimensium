/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.gtnewhorizon.gtnhlib.client.renderer.TessellatorManager;
import cpw.mods.fml.relauncher.ReflectionHelper;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraftforge.client.ForgeHooksClient;

/** Use the client's connected-texture hooks and capture ISBRH geometry only in a private GTNHLib tessellator. */
final class ObjBlockRenderer {

    private final ObjTextures textures;
    private final World world;
    private final RenderBlocks icons;
    private Map<Integer, List<TextureAtlasSprite>> atlas;

    ObjBlockRenderer(World world, ObjTextures textures) {
        this.world = world;
        this.textures = textures;
        icons = new RenderBlocks(world);
    }

    void material(Block block, int meta, Vec3DInt at, List<TileVisuals.Box> boxes, int start) {
        int[] sides = new int[6];
        int tint = 0xffffff;
        boolean crossed = false;
        try {
            crossed = block.getRenderType() == 1;
            tint = block.colorMultiplier(world, at.x(), at.y(), at.z());
        } catch (RuntimeException | LinkageError ignored) {
            /* uncoloured fallback */
        }
        for (int side = 0; side < 6; side++) {
            int color = block == Blocks.grass && side != 1 ? 0xffffff : tint;
            try {
                sides[side] = textures.sprite(icons.getBlockIcon(block, world, at.x(), at.y(), at.z(), side), color);
            } catch (RuntimeException | LinkageError unsupported) {
                // A tile-dependent world icon can fail while the inventory icon is still available.
            }
            if (sides[side] == 0) {
                try {
                    sides[side] = textures.sprite(block.getIcon(side, meta), color);
                } catch (RuntimeException | LinkageError unsupported) {
                    // Let the item fallback try this side.
                }
            }
            if (block.getMaterial() == net.minecraft.block.material.Material.water)
                sides[side] = textures.water(sides[side]);
        }
        textures.itemFallback(sides, block, meta);
        for (int i = start; i < boxes.size(); i++) textures.assign(boxes.get(i), sides, crossed);
    }

    private static int bin(float u, float v) {
        return ((int) (128 * u) << 16) | (int) (128 * v);
    }

    private TextureAtlasSprite find(float u, float v) {
        if (atlas == null) {
            atlas = new HashMap<>();
            var map = (TextureMap)
                    Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationBlocksTexture);
            Map<?, ?> sprites =
                    ReflectionHelper.getPrivateValue(TextureMap.class, map, "mapUploadedSprites", "field_94252_e");
            for (var item : sprites.values()) {
                if (!(item instanceof TextureAtlasSprite sprite)) continue;
                for (int i = (int) (sprite.getMinU() * 128); i <= (int) (sprite.getMaxU() * 128); i++)
                    for (int j = (int) (sprite.getMinV() * 128); j <= (int) (sprite.getMaxV() * 128); j++)
                        atlas.computeIfAbsent((i << 16) | j, k -> new ArrayList<>())
                                .add(sprite);
            }
        }
        var bin = atlas.get(bin(u, v));
        if (bin != null)
            for (var s : bin)
                if (s.getMinU() <= u && s.getMaxU() >= u && s.getMinV() <= v && s.getMaxV() >= v) return s;
        return null;
    }

    private static final java.lang.reflect.Field WORLD_PASS = worldPass();

    private static java.lang.reflect.Field worldPass() {
        try {
            var field = ForgeHooksClient.class.getDeclaredField("worldRenderPass");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException missing) {
            return null;
        }
    }

    private static void worldPass(int pass) {
        if (WORLD_PASS == null) return;
        try {
            WORLD_PASS.setInt(null, pass);
        } catch (IllegalAccessException ignored) {
        }
    }

    boolean capture(Block block, Vec3DInt at, Vec3DInt relative, int hidden) {
        int previous = net.minecraftforge.client.MinecraftForgeClient.getRenderPass();
        int previousWorld = ForgeHooksClient.getWorldRenderPass();
        boolean any = false;
        try {
            int type = block.getRenderType();
            if (type < 0
                    || type == 1
                    || TessellatorManager.isCurrentlyCapturing()
                    || !TessellatorManager.isOnMainThread()) return false;
            boolean layers = block.canRenderInPass(0) && block.canRenderInPass(1);
            if (type == 0
                    && !layers
                    && block != Blocks.grass
                    && block.getMaterial() != net.minecraft.block.material.Material.glass
                    && block.getClass().getName().startsWith("net.minecraft.")) return false;
            ObjLayers overlays = ObjLayers.supports(block.getClass().getName()) ? new ObjLayers() : null;
            for (int pass = 0; pass <= 1; pass++) {
                if (!block.canRenderInPass(pass)) continue;
                ForgeHooksClient.setRenderPass(pass);
                worldPass(pass);
                any |= capturePass(block, at, relative, hidden, overlays);
            }
        } catch (RuntimeException | LinkageError unsupported) {
            // Keep valid layers already captured.
        } finally {
            worldPass(previousWorld);
            ForgeHooksClient.setRenderPass(previous);
        }
        return any;
    }

    private boolean capturePass(Block block, Vec3DInt at, Vec3DInt relative, int hidden, ObjLayers overlays) {
        boolean captured = false;
        var out = textures.batch.polygons;
        int mark = out.size();
        try {

            var renderer = new RenderBlocks(world);
            // ModernMarkings uses renderStandardBlock for a thin layer. Forcing its hidden underside
            // into the mesh duplicates the line on the supporting shape.
            renderer.renderAllFaces = !(block.getClass().getName().startsWith("modernmarkings.")
                    || block instanceof net.minecraft.block.BlockGlass
                    || block.getMaterial() == net.minecraft.block.material.Material.glass);
            var tess = TessellatorManager.startCapturingAndGet();
            try {
                List<com.gtnewhorizon.gtnhlib.client.renderer.cel.model.quad.ModelQuadViewMutable> quads;
                try {
                    tess.startDrawingQuads();
                    tess.setTranslation(-at.x(), -at.y(), -at.z());
                    tess.setColorOpaque_I(0xffffff);
                    renderer.renderBlockByRenderType(block, at.x(), at.y(), at.z());
                } finally {
                    quads = TessellatorManager.stopCapturingToPooledQuads();
                }
                // Some ISBRHs return false after drawing their sub-parts.
                if (quads.isEmpty() || quads.size() > 8192) return false;
                boolean hasTexture = false;
                boolean floor = block.getClass().getName().equals("modernmarkings.blocks.MarkingFloor");
                for (var q : quads) {
                    if (floor && q.getY(0) == 0 && q.getY(1) == 0 && q.getY(2) == 0 && q.getY(3) == 0) continue;
                    if (hidden != 0) {
                        int shared = hidden;
                        for (int i = 0; i < 4 && shared != 0; i++)
                            shared &= ObjBatch.boundary(q.getX(i), q.getY(i), q.getZ(i));
                        if (shared != 0) continue;
                    }
                    float u = 0, v = 0;
                    for (int i = 0; i < 4; i++) {
                        u += q.getTexU(i);
                        v += q.getTexV(i);
                    }
                    var sprite = find(u * .25f, v * .25f);
                    int red = 0, green = 0, blue = 0, alpha = 0, mask = 0;
                    for (int i = 0; i < 4; i++) {
                        int color = q.getColor(i);
                        mask |= color;
                        alpha += color >>> 24;
                        red += color & 255;
                        green += (color >>> 8) & 255;
                        blue += (color >>> 16) & 255;
                    }
                    int rgb = mask == 0 ? 0xffffff : ((red / 4) << 16) | ((green / 4) << 8) | (blue / 4);
                    if (block.getMaterial() == net.minecraft.block.material.Material.glass) {
                        int color = block.colorMultiplier(world, at.x(), at.y(), at.z()) & 0xffffff;
                        if ((rgb >> 16) == (rgb & 255) && ((rgb >> 8) & 255) == (rgb & 255)) rgb = color;
                    }
                    int texture = 0;
                    if (sprite != null && sprite.getMaxU() > sprite.getMinU() && sprite.getMaxV() > sprite.getMinV()) {
                        try {
                            texture = textures.sprite(sprite, rgb);
                            if (alpha > 0
                                    && alpha < 1020
                                    && block.getMaterial() != net.minecraft.block.material.Material.water)
                                texture = textures.alpha(texture, alpha / 4);
                            if (block.getMaterial() == net.minecraft.block.material.Material.water)
                                texture = textures.water(texture);
                        } catch (RuntimeException | LinkageError missing) {
                        }
                    }
                    hasTexture |= texture > 0;
                    float[] data = new float[20];
                    for (int i = 0; i < 4; i++) {
                        float x = q.getX(i), y = q.getY(i), z = q.getZ(i);
                        if (!Float.isFinite(x + y + z) || Math.abs(x) > 16 || Math.abs(y) > 16 || Math.abs(z) > 16)
                            return false;
                        data[i * 5] = relative.x() + x;
                        data[i * 5 + 1] = relative.y() + y;
                        data[i * 5 + 2] = relative.z() + z;
                        if (texture > 0) {
                            data[i * 5 + 3] = (q.getTexU(i) - sprite.getMinU()) / (sprite.getMaxU() - sprite.getMinU());
                            data[i * 5 + 4] =
                                    1 - (q.getTexV(i) - sprite.getMinV()) / (sprite.getMaxV() - sprite.getMinV());
                        }
                    }
                    int light = textures.light();
                    if (overlays != null) {
                        overlays.separate(data);
                        if (sprite != null) light = ObjLayers.emission(sprite.getIconName(), q.getLight(0), light);
                    }
                    int material = textures.material(texture, light);
                    if (overlays != null && material > 0) textures.requestMask(material);
                    out.add(new ObjBatch.Polygon("blocks", material, data));
                }
                captured = hasTexture;
                return captured;
            } finally {
                tess.clearQuads();
            }
        } catch (RuntimeException | LinkageError unsupported) {
            return false;
        } finally {
            if (!captured && out.size() > mark) out.subList(mark, out.size()).clear();
        }
    }
}
