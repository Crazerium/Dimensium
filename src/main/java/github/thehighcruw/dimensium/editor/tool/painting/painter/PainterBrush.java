/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.painting.painter;

import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.tool.ActiveDragState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushState;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushStrategy;
import github.thehighcruw.dimensium.editor.tool.brushes.BrushUtil;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathMath;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.ColourControls;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import github.thehighcruw.dimensium.shared.InputHandler;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockFamilyRegistry;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;

public class PainterBrush implements BrushStrategy {

    private java.lang.ref.WeakReference<ClientEditHistory.Entry> indexed = new java.lang.ref.WeakReference<>(null);
    private final java.util.Map<Long, Integer> coordinates = new java.util.HashMap<>();

    private void restore(World world, Vec3DInt center, BrushState bs) {
        var stroke = ClientEditHistory.INSTANCE.lastPaint();
        if (stroke == null) return;
        if (indexed.get() != stroke) {
            indexed = new java.lang.ref.WeakReference<>(stroke);
            coordinates.clear();
            for (int i = 0; i < Math.min(stroke.before().length, stroke.after().length); i++) {
                int[] from = stroke.before()[i], to = stroke.after()[i];
                if (from.length != 5
                        || to.length != 5
                        || from[3] == 0
                        || to[3] == 0
                        || from[0] != to[0]
                        || from[1] != to[1]
                        || from[2] != to[2]) continue;
                coordinates.put(ChangeProposal.packKey(from[0], from[1], from[2]), i);
            }
        }
        BrushUtil.forBrush(bs, offset -> {
            var pos = center.plus(offset);
            Integer index = coordinates.get(ChangeProposal.packKey(pos));
            if (index == null || !ChangeProposal.withinSelection(pos) || !ChangeProposal.testSource(world, pos)) return;
            int[] to = stroke.after()[index], from = stroke.before()[index];
            if (Block.getIdFromBlock(WorldUtils.getBlock(world, pos)) == to[3]
                    && WorldUtils.getBlockMetadata(world, pos) == to[4]) {
                ChangeProposal.write(world, pos, Block.getBlockById(from[3]), from[4]);
            }
        });
    }

    private static final PainterBrush HOVER = new PainterBrush();

    public static ChangeProposal preview(World world, MovingObjectPosition hit) {
        if (hit == null
                || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
                || BrushState.INSTANCE.brushRadius > 16
                || ChangeProposal.getActiveDrag() != null) return null;
        var preview = ChangeProposal.forPreview(ToolMaskRegistry.INSTANCE.getActiveMask());
        ActiveDragState.INSTANCE.activeDrag = preview;
        try {
            HOVER.apply(world, hit);
        } finally {
            ActiveDragState.INSTANCE.activeDrag = null;
        }
        return preview;
    }

    private static ItemStack match(PainterToolState s, PaletteState palette) {
        var cache = BlockColorCache.INSTANCE;
        cache.init();
        int rgb = ColourControls.INSTANCE.rgb();
        if (!s.restrictColor) {
            int[] candidate = cache.blend(rgb, rgb, 0);
            if (candidate == null) return null;
            return new ItemStack(Block.getBlockById(candidate[0]), 1, candidate[1]);
        }
        ItemStack best = null;
        int distance = Integer.MAX_VALUE;
        for (var item : palette.palette) {
            var block = Block.getBlockFromItem(item.getItem());
            int col = cache.blockColor(Block.getIdFromBlock(block), item.getItemDamage());
            if (col < 0) continue;
            int dr = (col >> 16) - (rgb >> 16),
                    dg = (col >> 8 & 255) - (rgb >> 8 & 255),
                    db = (col & 255) - (rgb & 255);
            int d = dr * dr + dg * dg + db * db;
            if (d < distance) {
                best = item;
                distance = d;
            }
        }
        return best;
    }

    @Override
    public void apply(World world, MovingObjectPosition mop) {
        PainterToolState s = PainterToolState.INSTANCE;
        BrushState bs = BrushState.INSTANCE;
        Block paint = SelectedBlockState.INSTANCE.getPaintBlock();
        int meta = SelectedBlockState.INSTANCE.getPaintMeta();
        Vec3DInt coord = WorldUtils.mopToCoord(mop);
        if (s.invert ^ InputHandler.isCtrlDown()) {
            restore(world, coord, bs);
            return;
        }
        PaletteState palette = PaletteState.INSTANCE;
        var rgb = s.rgb ? match(s, palette) : null;
        if (s.rgb && rgb == null) return;
        int total = s.usePalette ? palette.totalPaletteWeight() : 0;
        if (s.usePalette && total == 0 && !s.blend) return;
        if (s.blend) BlockColorCache.INSTANCE.init();
        boolean local =
                s.blend && (s.blendNeighbours || (s.usePalette ? total == 0 : paint == null || paint == Blocks.air));
        PainterBlend blend = local ? new PainterBlend(total > 0 ? palette : null) : null;
        PainterBlend limited = !local && s.blend && s.restrictBlend && total > 0 ? new PainterBlend(palette) : null;
        BrushUtil.forBrush(bs, offset -> {
            Vec3DInt pos = coord.plus(offset);
            if (pos.y() < 0
                    || pos.y() >= world.getHeight()
                    || !world.blockExists(pos.x(), pos.y(), pos.z())
                    || !ChangeProposal.withinSelection(pos)
                    || !ChangeProposal.testSource(world, pos)) return;
            int[] staged = s.blend ? stagedAt(pos) : null;
            if (staged != null && s.singleBlend) return;
            Block existing = staged != null ? Block.getBlockById(staged[0]) : WorldUtils.getBlock(world, pos);
            if (existing == Blocks.air) return;
            if (s.painterMaskSurface && BrushUtil.hasSolidNeighbor(world, pos)) return;
            if (rgb != null) {
                BrushUtil.writeFromItem(world, pos, rgb);
                return;
            }
            if (s.blend && !local) {
                Block target = paint;
                int targetMeta = meta;
                if (s.usePalette) {
                    var item = palette.samplePaletteAt(Math.floorMod(pos.hashCode(), total));
                    if (item == null) return;
                    target = Block.getBlockFromItem(item.getItem());
                    targetMeta = item.getItemDamage();
                }
                if (target == null || target == Blocks.air) return;
                BlockColorCache cache = BlockColorCache.INSTANCE;
                int from = cache.blockColor(
                        Block.getIdFromBlock(existing),
                        staged == null ? WorldUtils.getBlockMetadata(world, pos) : staged[1]);
                int to = cache.blockColor(Block.getIdFromBlock(target), targetMeta);
                double radius = Math.max(1, bs.brushRadius + 1);
                int step =
                        Math.max(1, (int) Math.round(4 * (1 - offset.toDouble().length() / radius)));
                if (limited != null) {
                    limited.gradient(world, pos, existing, from, to, step);
                    return;
                }
                int[] match = cache.blend(from, to, step);
                if (match != null)
                    paint(world, pos, existing, Block.getBlockById(match[0]), match[1], s.painterTypeReplace);
                return;
            }
            if (blend != null) {
                blend.apply(world, pos, existing, s.painterTypeReplace && !(s.restrictBlend && total > 0));
                return;
            }
            if (s.usePalette) {
                // A block keeps the same material as overlapping brush strokes pass over it.
                int index = (int) ((PathMath.voxelHash(pos.x(), pos.y(), pos.z(), 2026L) + 0.5) * total);
                if (s.painterTypeReplace)
                    BrushUtil.writeFromItemWithTypeReplace(world, pos, palette.samplePaletteAt(index));
                else BrushUtil.writeFromItem(world, pos, palette.samplePaletteAt(index));
                return;
            }
            if (TileMaterial.shape(paint) || PaletteTiles.has(SelectedBlockState.INSTANCE.selectedBlock))
                BrushUtil.writeFromItem(world, pos, SelectedBlockState.INSTANCE.selectedBlock);
            else paint(world, pos, existing, paint, meta, s.painterTypeReplace);
        });
    }

    static int[] stagedAt(Vec3DInt pos) {
        var drag = ChangeProposal.getActiveDrag();
        return drag == null || pos.y() < 0 || pos.y() > 255 ? null : drag.proposed.get(ChangeProposal.packKey(pos));
    }

    static int blendMetadata(World world, Vec3DInt pos) {
        var staged = stagedAt(pos);
        return staged == null ? WorldUtils.getBlockMetadata(world, pos) : staged[1];
    }

    static void paint(World world, Vec3DInt pos, Block existing, Block paint, int meta, boolean replaceType) {
        if (replaceType) {
            int existingMeta = PainterToolState.INSTANCE.blend
                    ? blendMetadata(world, pos)
                    : WorldUtils.getBlockMetadata(world, pos);
            int[] replacement = BlockFamilyRegistry.applyTypeReplace(existing, existingMeta, paint, meta);
            if (replacement != null) {
                ChangeProposal.write(world, pos, Block.getBlockById(replacement[0]), replacement[1]);
                return;
            }
        }
        ChangeProposal.write(world, pos, paint, meta);
    }
}
