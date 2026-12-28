/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * Fake IBlockAccess backed by a ChangeProposal block map (world-space coords,
 * ChangeProposal.packKey format, value = {blockId, meta}).
 * Returns max brightness so ghost blocks render fully lit without world lighting.
 * Entries with blockId == 0 are treated as air (removals in a proposal).
 *
 * When an origin offset is provided, coordinates passed to IBlockAccess methods
 * are treated as local (origin-relative) and the offset is added back before
 * looking up in the world-space block map.
 */
class GhostBlockAccess extends PreviewBlockAccess {

    private final Map<Long, int[]> blocks;
    private final int offsetX;
    private final int offsetY;
    private final int offsetZ;

    GhostBlockAccess(Map<Long, int[]> blocks) {
        this(blocks, Vec3DInt.ZERO);
    }

    GhostBlockAccess(Map<Long, int[]> blocks, Vec3DInt offset) {
        this.blocks = blocks;
        this.offsetX = offset.x();
        this.offsetY = offset.y();
        this.offsetZ = offset.z();
    }

    private int[] at(int x, int y, int z) {
        int worldY = y + offsetY;
        if (worldY < 0 || worldY > 255) return null;
        return blocks.get(ChangeProposal.packKey(x + offsetX, worldY, z + offsetZ));
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        int[] bm = at(x, y, z);
        if (bm == null || bm[0] == 0) return Blocks.air;
        Block b = Block.getBlockById(bm[0]);
        return b == null ? Blocks.air : b;
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        int[] bm = at(x, y, z);
        return (bm == null) ? 0 : bm[1];
    }

    @Override
    public boolean isAirBlock(int x, int y, int z) {
        return getBlock(x, y, z) == Blocks.air;
    }

    @Override
    boolean hiddenFace(int x, int y, int z, int side) {
        var row = at(x, y, z);
        if (row == null || row.length != 4 || row[3] != TileMaterial.RGB) return false;
        var dir = BlockUtils.NEIGHBOUR_OFFSETS[side];
        var neighbor = at(x + dir.x(), y + dir.y(), z + dir.z());
        return neighbor != null && neighbor.length == 4 && neighbor[3] == TileMaterial.RGB;
    }

    @Override
    TileVisuals.Visual visual(int x, int y, int z) {
        var entry = at(x, y, z);
        if (entry != null && entry.length >= 4 && TileMaterial.generated(entry[3]))
            return TileVisuals.material(getBlock(x, y, z), entry[3], entry[2], entry[1]);
        return entry == null || entry.length < 3
                ? null
                : TileVisuals.INSTANCE.find(entry[2], entry.length > 3 ? entry[3] : 0);
    }

    @Override
    public int isBlockProvidingPowerTo(int x, int y, int z, int side) {
        return 0;
    }

    @Override
    public BiomeGenBase getBiomeGenForCoords(int x, int z) {
        return BiomeGenBase.plains;
    }

    @Override
    public int getHeight() {
        return 256;
    }

    @Override
    public boolean extendedLevelsInChunkCache() {
        return false;
    }

    // Max packed brightness: sky=15, block=15
    @Override
    public int getLightBrightnessForSkyBlocks(int x, int y, int z, int min) {
        return 0xF000F0;
    }

    @Override
    public boolean isSideSolid(int x, int y, int z, ForgeDirection side, boolean def) {
        Block b = getBlock(x, y, z);
        if (b == Blocks.air) return false;
        return !TileMaterial.shape(b) && b.isSideSolid(this, x, y, z, side);
    }
}
