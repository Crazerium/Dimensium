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

    private static final int LIMIT = 262144;

    static BufferedImage raster(String text, int height, boolean bold) {
        if (text.trim().isEmpty() || height < 2 || height > 128 || text.length() > 256) return null;
        Font font = new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, height * 2);
        var context = new java.awt.font.FontRenderContext(null, false, false);
        var shape = font.createGlyphVector(context, text).getOutline();
        var bounds = shape.getBounds();
        if (bounds.width <= 0 || bounds.height <= 0 || bounds.width > 4096 || bounds.height > 512) return null;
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

    private static ClipboardBlock material(Vec3DInt pos, boolean palette, Random random, int shape, int heading) {
        ItemStack stack =
                palette ? PaletteState.INSTANCE.samplePalette(random) : SelectedBlockState.INSTANCE.selectedBlock;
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

    public static boolean sign(String text, int height, boolean bold, boolean steps, boolean palette) {
        if (FreecamState.INSTANCE.cameraEntity == null) return false;
        var pixels = raster(text, height, bold);
        if (pixels == null) return false;
        int w = pixels.getWidth() / 2, h = pixels.getHeight() / 2;
        float yaw = FreecamState.INSTANCE.cameraEntity.rotationYaw;
        int heading = Math.floorMod(Math.round(yaw / 90f), 4);
        var rng = new Random(42);
        List<ClipboardBlock> blocks = new ArrayList<>();
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int pattern = bits(pixels, x, y);
                if (pattern == 0) continue;
                var b = material(Vec3DInt.from(x, h - y - 1, 0), palette, rng, steps ? pattern : 15, heading);
                if (b == null || blocks.size() >= LIMIT) return false;
                blocks.add(b);
            }
        return preview(blocks, ImageMosaic.faceCamera(blocks, w, h, yaw));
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
                    var b = material(Vec3DInt.from(x, y, z), palette, rng, 15, 0);
                    if (b == null) return false;
                    blocks.add(b);
                }
            }
        return preview(blocks, Vec3DInt.from(width, height, depth));
    }

    private static boolean preview(List<ClipboardBlock> blocks, Vec3DInt dims) {
        if (blocks.isEmpty() || ClipboardPlacementState.INSTANCE.active || dims.y() > 256) return false;
        var origin = CameraTarget.pastePosition(dims);
        origin = origin.withAxis(1, Math.max(0, Math.min(256 - dims.y(), origin.y())));
        ClipboardPlacementState.INSTANCE.startVolume(blocks, dims, origin, Minecraft.getMinecraft().theWorld);
        return true;
    }
}
