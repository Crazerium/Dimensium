/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import com.gtnewhorizon.gtnhlib.color.RGBColor;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.oredict.OreDictionary;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

@SideOnly(Side.CLIENT)
public class BlockColorCache {

    private static final Logger LOG = LogManager.getLogger("Dimensium/BlockColorCache");

    public static final BlockColorCache INSTANCE = new BlockColorCache();

    public static final int CAT_SOLID = 1;
    public static final int CAT_TRANSLUCENT = 2;
    public static final int CAT_TILE_ENTITY = 8;

    private static final double MAX_FACE_LAB_DELTA = 20.0;

    // Populated during init(): blockId*16+meta → avgRgb
    private final Map<Integer, Integer> colorByKey = new HashMap<>();
    private final Map<Integer, String> nameByBlock = new HashMap<>();
    private final Map<Long, int[]> blends = new java.util.LinkedHashMap<>();

    /** Find a solid, state-free block at a quantized point along the CIE Lab gradient. */
    public int[] blend(int from, int to, int step) {
        if (from < 0 || to < 0) return null;
        long key = (((long) from & 0xffffffL) << 32) | (((long) to & 0xffffffL) << 8) | step;
        if (blends.containsKey(key)) return blends.get(key);
        double[] a = rgbToLab(from), b = rgbToLab(to);
        for (int i = 0; i < 3; i++) a[i] = (a[i] + (b[i] - a[i]) * step / 8d) * 100;
        double best = Double.POSITIVE_INFINITY;
        int[] match = null;
        for (int[] candidate : colourFieldCandidates) {
            if (candidate[3] != CAT_SOLID) continue;
            double distance = sq(candidate[5] - a[0]) + sq(candidate[6] - a[1]) + sq(candidate[7] - a[2]);
            if (distance < best) {
                best = distance;
                match = candidate;
            }
        }
        if (blends.size() >= 4096) blends.clear();
        blends.put(key, match);
        return match;
    }

    private final List<int[]> colourFieldCandidates = new ArrayList<>();
    // All placeable blocks with colour data: int[] { blockId, meta, avgRgb, catBits }
    private final List<int[]> allEntriesWithCat = new ArrayList<>();

    // Set when TextureStitchEvent.Post fires for the block atlas.
    private volatile TextureMap pendingAtlas = null;
    // Set after GL read + candidate build completes.
    private volatile boolean initialized = false;

    private BlockColorCache() {}

    // ── Event hook ────────────────────────────────────────────────────────────

    @SubscribeEvent
    public void onTextureStitchPost(TextureStitchEvent.Post event) {
        if (event.map.getTextureType() != 0) return; // only block atlas
        pendingAtlas = event.map;
        // Reset so we re-scan on resource reload (F3+T).
        initialized = false;
        colorByKey.clear();
        nameByBlock.clear();
        colourFieldCandidates.clear();
        blends.clear();
        allEntriesWithCat.clear();
        LOG.info("BlockColorCache: block atlas stitched, will scan on next init() call");
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Must be called from the render thread after the game is fully loaded.
     * Reads the GL texture atlas and builds all caches. Safe to call every frame —
     * exits immediately once initialized.
     */
    public synchronized void init() {
        if (initialized) return;
        if (pendingAtlas == null) return; // atlas not stitched yet

        long start = System.nanoTime();
        int[] dims = new int[2];
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int[] pixels;
        try {
            pixels = readAtlasPixels(dims);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
        if (pixels == null) return;

        buildCandidates(pixels, dims[0], dims[1]);
        initialized = true;
        LOG.info("Dimensium colour index built in {} ms", (System.nanoTime() - start) / 1_000_000L);
    }

    public boolean isInitialized() {
        return initialized;
    }

    public Map<Integer, Integer> snapshot() {
        init();
        return new HashMap<>(colorByKey);
    }

    public int materialColor(int[] data) {
        if (data == null) return -1;
        if (data.length > 3 && data[3] == TileMaterial.RGB) return data[2] & 0xffffff;
        if (data.length > 3 && TileMaterial.shapeCode(data[3])) return blockColor(data[2] & 65535, data[2] >>> 16 & 15);
        var visual = data.length > 2 ? TileVisuals.INSTANCE.find(data[2], 0) : null;
        if (visual != null) {
            var shape = visual.shape();
            if (shape != null)
                return blockColor(
                        Block.getIdFromBlock(Block.getBlockFromName(shape.getString("BaseName"))),
                        shape.getInteger("BaseData"));
            long red = 0, green = 0, blue = 0, total = 0;
            for (var part : visual.parts()) {
                int color = part.rgb();
                if (color < 0)
                    color = blockColor(Block.getIdFromBlock(Block.getBlockFromName(part.material())), part.meta());
                if (color < 0) continue;
                int weight = (part.maxX() - part.x()) * (part.maxY() - part.y()) * (part.maxZ() - part.z());
                red += (color >> 16 & 255) * (long) weight;
                green += (color >> 8 & 255) * (long) weight;
                blue += (color & 255) * (long) weight;
                total += weight;
            }
            if (total > 0) return (int) (red / total) << 16 | (int) (green / total) << 8 | (int) (blue / total);
        }
        return blockColor(data[0], data[1]);
    }

    public int blockColor(int blockId, int meta) {
        Integer rgb = colorByKey.get(blockId * 65536 + meta);
        // Falling gravel can retain non-zero metadata while only the base texture is indexed.
        if (rgb == null && meta != 0 && Block.getBlockById(blockId) == Blocks.gravel)
            rgb = colorByKey.get(blockId * 65536);
        return rgb != null ? rgb : -1;
    }

    public List<int[]> getColourFieldCandidates() {
        return colourFieldCandidates;
    }

    /**
     * Returns up to {@code limit} ItemStacks whose average block colour is closest
     * to {@code targetRgb} in CIE-LAB space.
     *
     * @param sameTexture if true, restrict pool to blocks with uniform face colours
     *                    (i.e. colourFieldCandidates), otherwise use all blocks
     */
    public List<ItemStack> findSimilarBlocks(
            int targetRgb, boolean fullCube, boolean solidOnly, boolean opaque, boolean sameTexture, int limit) {

        List<int[]> pool = sameTexture ? colourFieldCandidates : allEntriesWithCat;
        double[] targetLab = rgbToLab(targetRgb);
        // e[5..7] = precomputed LAB * 100; compare squared distance (no sqrt needed for ordering)
        final double tL = targetLab[0], tA = targetLab[1], tB = targetLab[2];

        return pool.stream()
                .filter(e -> {
                    if (solidOnly && (e[3] & CAT_SOLID) == 0) return false;
                    if (opaque && (e[3] & CAT_TRANSLUCENT) != 0) return false;
                    if (fullCube) {
                        Block b = Block.getBlockById(e[0]);
                        return b != null && b.renderAsNormalBlock();
                    }
                    return true;
                })
                .sorted(Comparator.comparingDouble(e -> {
                    double dL = tL - e[5] / 100.0;
                    double dA = tA - e[6] / 100.0;
                    double dB = tB - e[7] / 100.0;
                    return dL * dL + dA * dA + dB * dB;
                }))
                .limit(limit)
                // Secondary sort: prefer uniform textures (lower pixel variance) over noisy ones
                .sorted(Comparator.comparingDouble(e -> (double) Float.intBitsToFloat(e[4])))
                .map(e -> {
                    Block b = Block.getBlockById(e[0]);
                    if (b == null) return null;
                    Item item = Item.getItemFromBlock(b);
                    if (item == null) return null;
                    return new ItemStack(item, 1, e[1]);
                })
                .filter(s -> s != null && s.getItem() != null)
                .collect(Collectors.toList());
    }

    // ── Phase 1: read atlas pixels from GL ───────────────────────────────────

    /**
     * Reads the full block atlas texture from GL into an ARGB int array.
     * dims[0] = width, dims[1] = height on success; both 0 on failure.
     * Returns null on failure.
     */
    private static int[] readAtlasPixels(int[] dims) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
        int atlasW = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int atlasH = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (atlasW <= 0 || atlasH <= 0) {
            LOG.warn("BlockColorCache: atlas size {}x{} — aborting", atlasW, atlasH);
            return null;
        }
        LOG.info("BlockColorCache: atlas size {}x{}", atlasW, atlasH);

        IntBuffer buf = BufferUtils.createIntBuffer(atlasW * atlasH);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        int[] pixels = new int[atlasW * atlasH];
        buf.get(pixels);

        // Pixels from glGetTexImage are RGBA; repack to ARGB for consistency.
        for (int i = 0; i < pixels.length; i++) {
            int px = pixels[i];
            int r = (px) & 0xFF;
            int g = (px >> 8) & 0xFF;
            int b = (px >> 16) & 0xFF;
            int a = (px >> 24) & 0xFF;
            pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }

        dims[0] = atlasW;
        dims[1] = atlasH;
        return pixels;
    }

    // ── Phase 2: build candidates ─────────────────────────────────────────────

    private void buildCandidates(int[] pixels, int atlasW, int atlasH) {
        // Per-sprite caches: avoid resampling icons shared across multiple blocks/faces.
        Map<String, Integer> spriteRgbCache = new HashMap<>();
        Map<String, Float> spriteVarianceCache = new HashMap<>();
        Map<String, Boolean> spriteAnimatedCache = new HashMap<>();

        List<ItemStack> allItems = BlockUtils.collectPlaceableBlocks();
        LOG.info("buildCandidates: {} placeable stacks", allItems.size());

        Map<Integer, BitSet> seen = new HashMap<>();
        int skippedDupe = 0, processed = 0;
        int statNoFaces = 0, statAnimated = 0, statDeltaRejected = 0, statAdded = 0;

        for (ItemStack stack : allItems) {
            if (stack == null || stack.getItem() == null) continue;
            Block block = Block.getBlockFromItem(stack.getItem());
            if (block == null || block == Blocks.air) continue;
            int meta = stack.getItemDamage();
            if (meta == OreDictionary.WILDCARD_VALUE) continue;

            int blockId = Block.getIdFromBlock(block);
            BitSet seenMetas = seen.computeIfAbsent(blockId, k -> new BitSet(16));
            if (seenMetas.get(meta)) {
                skippedDupe++;
                continue;
            }
            seenMetas.set(meta);

            if (!nameByBlock.containsKey(blockId)) {
                String regName = Block.blockRegistry.getNameForObject(block);
                nameByBlock.put(blockId, formatName(regName));
            }

            try {
                int[] faceRgbs = new int[6];
                int validFaces = 0;
                boolean anim = false;
                long totalR = 0, totalG = 0, totalB = 0;
                float totalVariance = 0;

                for (int face = 0; face < 6; face++) {
                    IIcon icon = block.getIcon(face, meta);
                    if (icon == null) continue;
                    String iconName = icon.getIconName();
                    TextureAtlasSprite sprite = pendingAtlas.getAtlasSprite(iconName);
                    if (sprite == null) continue;

                    Boolean animated = spriteAnimatedCache.computeIfAbsent(iconName, k -> sprite.getFrameCount() > 1);
                    if (animated) {
                        anim = true;
                        break;
                    }

                    if (!spriteRgbCache.containsKey(iconName)) {
                        sampleSprite(sprite, pixels, atlasW, atlasH, spriteRgbCache, spriteVarianceCache);
                    }
                    Integer rgb = spriteRgbCache.get(iconName);
                    if (rgb == null) continue;

                    faceRgbs[validFaces] = rgb;
                    RGBColor faceColor = RGBColor.fromRGB(rgb);
                    totalR += faceColor.red;
                    totalG += faceColor.green;
                    totalB += faceColor.blue;
                    Float fvar = spriteVarianceCache.get(iconName);
                    if (fvar != null) totalVariance += fvar;
                    validFaces++;
                }

                if (anim) {
                    statAnimated++;
                    continue;
                }
                if (validFaces == 0) {
                    statNoFaces++;
                    continue;
                }

                int avgRgb = (int) (totalR / validFaces) << 16
                        | (int) (totalG / validFaces) << 8
                        | (int) (totalB / validFaces);
                float avgVariance = totalVariance / validFaces;

                int key = blockId * 65536 + meta;
                colorByKey.put(key, avgRgb);

                double[] avgLab = rgbToLab(avgRgb);
                int catBits = categoryOf(block, meta);
                int varBits = Float.floatToRawIntBits(avgVariance);
                int labL = (int) (avgLab[0] * 100);
                int labA = (int) (avgLab[1] * 100);
                int labB = (int) (avgLab[2] * 100);
                allEntriesWithCat.add(new int[] {blockId, meta, avgRgb, catBits, varBits, labL, labA, labB});

                double maxFaceDelta = 0;
                for (int i = 0; i < validFaces; i++) {
                    double[] fl = rgbToLab(faceRgbs[i]);
                    double d = Math.sqrt(sq(fl[0] - avgLab[0]) + sq(fl[1] - avgLab[1]) + sq(fl[2] - avgLab[2]));
                    if (d > maxFaceDelta) maxFaceDelta = d;
                }

                if (maxFaceDelta > MAX_FACE_LAB_DELTA) {
                    statDeltaRejected++;
                    continue;
                }

                colourFieldCandidates.add(new int[] {blockId, meta, avgRgb, catBits, varBits, labL, labA, labB});
                statAdded++;
            } catch (Throwable t) {
                LOG.warn("buildCandidates threw for block {} meta {}: {}", blockId, meta, t.toString());
            }
            processed++;
        }

        LOG.info("buildCandidates done: processed={} dupes={}", processed, skippedDupe);
        LOG.info(
                "  animated={} noFaces={} deltaRejected={} added={}",
                statAnimated,
                statNoFaces,
                statDeltaRejected,
                statAdded);
        LOG.info("  colorByKey.size={} candidates={}", colorByKey.size(), colourFieldCandidates.size());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Samples average color and variance for a sprite from the atlas pixel array.
     * Populates rgbOut and varianceOut on success; leaves them unchanged if the sprite
     * has no opaque pixels or invalid bounds.
     */
    private static void sampleSprite(
            TextureAtlasSprite sprite,
            int[] pixels,
            int atlasW,
            int atlasH,
            Map<String, Integer> rgbOut,
            Map<String, Float> varianceOut) {
        int ox = sprite.getOriginX();
        int oy = sprite.getOriginY();
        int sw = sprite.getIconWidth();
        int sh = sprite.getIconHeight();
        if (ox < 0 || oy < 0 || sw <= 0 || sh <= 0 || ox + sw > atlasW || oy + sh > atlasH) return;

        long sumR = 0, sumG = 0, sumB = 0;
        long sumR2 = 0, sumG2 = 0, sumB2 = 0;
        long count = 0;
        for (int py = oy; py < oy + sh; py++) {
            for (int px2 = ox; px2 < ox + sw; px2++) {
                int px = pixels[py * atlasW + px2];
                int alpha = (px >> 24) & 0xFF;
                if (alpha < 64) continue;
                long pr = (px >> 16) & 0xFF;
                long pg = (px >> 8) & 0xFF;
                long pb = px & 0xFF;
                sumR += pr;
                sumG += pg;
                sumB += pb;
                sumR2 += pr * pr;
                sumG2 += pg * pg;
                sumB2 += pb * pb;
                count++;
            }
        }
        if (count == 0) return;

        String name = sprite.getIconName();
        int avgRgb = (int) (sumR / count) << 16 | (int) (sumG / count) << 8 | (int) (sumB / count);
        rgbOut.put(name, avgRgb);
        // Var(X) = E[X²] - E[X]² — summed over R, G, B channels
        double avgR = sumR / (double) count;
        double avgGd = sumG / (double) count;
        double avgBd = sumB / (double) count;
        float variance = (float) (sumR2 / (double) count
                - avgR * avgR
                + sumG2 / (double) count
                - avgGd * avgGd
                + sumB2 / (double) count
                - avgBd * avgBd);
        varianceOut.put(name, variance);
    }

    private static int categoryOf(Block block, int meta) {
        boolean hasTe = block.hasTileEntity(meta);
        boolean opaque = block.isOpaqueCube();
        int cat = 0;
        if (hasTe) cat |= CAT_TILE_ENTITY;
        if (opaque) cat |= CAT_SOLID;
        if (!opaque && !hasTe) cat |= CAT_TRANSLUCENT;
        return cat;
    }

    private static double sq(double x) {
        return x * x;
    }

    public static double[] rgbToLab(int rgb) {
        RGBColor color = RGBColor.fromRGB(rgb);
        double r = linearize(color.red / 255.0);
        double g = linearize(color.green / 255.0);
        double b = linearize(color.blue / 255.0);
        // sRGB → CIE XYZ (D65, IEC 61966-2-1)
        double x = 0.4124564 * r + 0.3575761 * g + 0.1804375 * b;
        double y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b;
        double z = 0.0193339 * r + 0.1191920 * g + 0.9503041 * b;
        double fx = labF(x / 0.95047), fy = labF(y), fz = labF(z / 1.08883);
        return new double[] {116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz)};
    }

    private static double linearize(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double labF(double t) {
        return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16.0 / 116.0;
    }

    private static String formatName(String registryName) {
        if (registryName == null) return "Unknown";
        int colon = registryName.indexOf(':');
        String plain = colon >= 0 ? registryName.substring(colon + 1) : registryName;
        String[] parts = plain.split("[_:]");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(Character.toUpperCase(part.charAt(0)));
                sb.append(part.substring(1));
            }
        }
        return sb.toString();
    }
}
