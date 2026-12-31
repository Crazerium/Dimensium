/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.clipboard;

import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.HeightmapData;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

public final class BlockPatterns {

    private BlockPatterns() {}

    public static final int LIVE_TEXT_CELLS = 16_384;
    public static final int MAX_TEXT_CELLS = 1_048_576;
    private static final int LIMIT = 262144;

    public static BufferedImage raster(String text, int height, boolean bold) {
        if (text.trim().isEmpty() || height < 2 || height > 256 || text.length() > 512) return null;
        Font font = new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, height * 2);
        var context = new java.awt.font.FontRenderContext(null, false, false);
        var shape = font.createGlyphVector(context, text).getOutline();
        var bounds = shape.getBounds();
        if (bounds.width <= 0 || bounds.height <= 0 || bounds.width > 16384 || bounds.height > 512) return null;
        var pixels =
                new BufferedImage((bounds.width + 1) & ~1, (bounds.height + 1) & ~1, BufferedImage.TYPE_BYTE_BINARY);
        var graphics = pixels.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.translate(-bounds.x, -bounds.y);
            graphics.fill(shape);
        } finally {
            graphics.dispose();
        }
        return pixels;
    }

    static int bits(BufferedImage image, int x, int y) {
        int value = 0;
        for (int i = 0; i < 4; i++) value |= (image.getRGB(x * 2 + i % 2, y * 2 + i / 2) & 1) << i;
        return value;
    }

    private static ClipboardBlock material(
            Vec3DInt pos, PaletteState palette, ItemStack fixed, Random random, int shape, int heading) {
        ItemStack stack = palette == null ? fixed : palette.samplePalette(random);
        if (stack == null) return null;
        var data = TileMaterial.data(stack);
        if (data == null) return null;
        Block block = Block.getBlockById(data[0]);
        int meta = data[1];
        if (block == null || block == Blocks.air) return null;
        if (block.hasTileEntity(meta)) {

            var name = Block.blockRegistry.getNameForObject(block);
            if (name == null || data.length < 3 || data.length == 3 && data[2] <= 0) return null;
            return ClipboardBlock.material(pos, name, data);
        }
        var family = shape == 15 ? null : BlockFamilyRegistry.lookup(Block.getIdFromBlock(block), meta);
        if (family != null && (shape == 3 || shape == 12) && family.slab() != null) {
            block = family.slab();
            meta = shape == 3 ? family.slabMetaTop() : family.slabMetaBottom();
        } else if (family != null && Integer.bitCount(shape) == 3 && family.stairs() != null) {
            block = family.stairs();
            boolean right = (shape & 5) != 5;
            boolean positive = right == (heading >= 2);
            meta = ((heading & 1) == 0 ? 0 : 2) + (positive ? 0 : 1) + ((shape & 3) == 3 ? 4 : 0);
        }
        String id = Block.blockRegistry.getNameForObject(block);
        return id == null || block.hasTileEntity(meta) ? null : new ClipboardBlock(pos, id, meta);
    }

    public static boolean sign(
            String text, int height, boolean bold, boolean steps, PaletteState palette, ItemStack fixed) {
        return sign(raster(text, height, bold), steps, palette, fixed, null);
    }

    public static github.thehighcruw.dimensium.tool.ChangeProposal signPreview(
            BufferedImage pixels, boolean steps, PaletteState palette, ItemStack fixed) {
        if (pixels == null
                || (long) pixels.getWidth() * pixels.getHeight() > 4L * LIVE_TEXT_CELLS
                || ClipboardPlacementState.INSTANCE.active) return null;
        var out = github.thehighcruw.dimensium.tool.ChangeProposal.forPreview();
        return sign(pixels, steps, palette, fixed, out) ? out : null;
    }

    private static boolean sign(
            BufferedImage pixels,
            boolean steps,
            PaletteState palette,
            ItemStack fixed,
            github.thehighcruw.dimensium.tool.ChangeProposal out) {
        if (FreecamState.INSTANCE.cameraEntity == null) return false;
        if (pixels == null) return false;
        int w = pixels.getWidth() / 2, h = pixels.getHeight() / 2;
        int limit = MAX_TEXT_CELLS;
        if ((long) w * h > limit) return false;
        float yaw = FreecamState.INSTANCE.cameraEntity.rotationYaw;
        int heading = Math.floorMod(Math.round(yaw / 90f), 4);
        var rng = new Random(42);
        List<ClipboardBlock> blocks = new ArrayList<>();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int pattern = bits(pixels, x, y);
                if (pattern == 0) continue;
                var b = material(Vec3DInt.from(x, h - y - 1, 0), palette, fixed, rng, steps ? pattern : 15, heading);
                if (b == null || blocks.size() >= limit) return false;
                blocks.add(b);
            }
        var dims = ImageMosaic.faceCamera(blocks, w, h, yaw);
        if (out == null) return preview(blocks, dims);
        if (blocks.isEmpty() || dims.y() > 256) return false;
        var origin = origin(dims);
        for (var b : blocks) {
            int id = Block.getIdFromBlock(Block.getBlockFromName(b.registryName()));
            if (id > 0)
                out.proposed.put(
                        github.thehighcruw.dimensium.tool.ChangeProposal.packKey(origin.plus(b.offset())),
                        b.blockData(id));
        }
        return !out.proposed.isEmpty();
    }

    public static boolean terrain(
            HeightmapData image, int width, int depth, int height, boolean fill, boolean palette) {
        if (width < 1 || depth < 1 || height < 1 || height > 256 || (long) width * depth > LIMIT) return false;
        List<ClipboardBlock> blocks = new ArrayList<>();
        var rng = new Random(42);
        for (int x = 0; x < width; x++)
            for (int z = 0; z < depth; z++) {
                float level = image.sample(2f * x / Math.max(1, width - 1) - 1, 2f * z / Math.max(1, depth - 1) - 1);
                int top = Math.round(level * (height - 1));
                if (blocks.size() + (fill ? top + 1 : 1) > LIMIT) return false;
                for (int y = fill ? 0 : top; y <= top; y++) {
                    var b = material(
                            Vec3DInt.from(x, y, z),
                            palette ? PaletteState.INSTANCE : null,
                            SelectedBlockState.INSTANCE.selectedBlock,
                            rng,
                            15,
                            0);
                    if (b == null) return false;
                    blocks.add(b);
                }
            }
        return preview(blocks, Vec3DInt.from(width, height, depth));
    }

    private static Vec3DInt origin(Vec3DInt dims) {
        var origin = CameraTarget.pastePosition(dims);
        return origin.withAxis(1, Math.max(0, Math.min(256 - dims.y(), origin.y())));
    }

    private static boolean preview(List<ClipboardBlock> blocks, Vec3DInt dims) {
        if (blocks.isEmpty() || ClipboardPlacementState.INSTANCE.active || dims.y() > 256) return false;
        var origin = origin(dims);
        ClipboardPlacementState.INSTANCE.startVolume(blocks, dims, origin, Minecraft.getMinecraft().theWorld);
        return true;
    }
}
