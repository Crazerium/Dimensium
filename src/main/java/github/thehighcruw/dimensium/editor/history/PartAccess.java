/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraftforge.common.util.ForgeDirection;

/** Supply the microblock material at the host position without changing the world. */
@Desugar
public record PartAccess(IBlockAccess world, Vec3DInt at, Block material, int meta) implements IBlockAccess {

    public int color() {
        int tint = 0xffffff;
        try {
            tint = material.getRenderColor(meta) & 0xffffff;
            if (tint == 0xffffff) tint = material.colorMultiplier(this, at.x(), at.y(), at.z()) & 0xffffff;
        } catch (RuntimeException | LinkageError unsupported) {
            // The renderer may require the real tile or a World.
        }
        return tint;
    }

    public IIcon icon(int side) {
        try {
            var icon = material.getIcon(this, at.x(), at.y(), at.z(), side);
            if (icon != null && !"missingno".equals(icon.getIconName())) return icon;
        } catch (RuntimeException | LinkageError unsupported) {
            // Fall back to the inventory sprite.
        }
        return material.getIcon(side, meta);
    }

    private boolean host(int x, int y, int z) {
        return at.x() == x && at.y() == y && at.z() == z;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        return host(x, y, z) ? material : world.getBlock(x, y, z);
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        return host(x, y, z) ? meta : world.getBlockMetadata(x, y, z);
    }

    @Override
    public TileEntity getTileEntity(int x, int y, int z) {
        return host(x, y, z) ? null : world.getTileEntity(x, y, z);
    }

    @Override
    public boolean isAirBlock(int x, int y, int z) {
        return !host(x, y, z) && world.isAirBlock(x, y, z);
    }

    @Override
    public int isBlockProvidingPowerTo(int x, int y, int z, int side) {
        return world.isBlockProvidingPowerTo(x, y, z, side);
    }

    @Override
    public BiomeGenBase getBiomeGenForCoords(int x, int z) {
        return world.getBiomeGenForCoords(x, z);
    }

    @Override
    public int getHeight() {
        return world.getHeight();
    }

    @Override
    public boolean extendedLevelsInChunkCache() {
        return world.extendedLevelsInChunkCache();
    }

    @Override
    public int getLightBrightnessForSkyBlocks(int x, int y, int z, int min) {
        return world.getLightBrightnessForSkyBlocks(x, y, z, min);
    }

    @Override
    public boolean isSideSolid(int x, int y, int z, ForgeDirection side, boolean def) {
        return host(x, y, z) ? material.isSideSolid(this, x, y, z, side) : world.isSideSolid(x, y, z, side, def);
    }
}
