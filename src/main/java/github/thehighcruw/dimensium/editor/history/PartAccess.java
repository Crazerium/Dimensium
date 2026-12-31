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
public record PartAccess(
        IBlockAccess world,
        Vec3DInt at,
        Block material,
        int meta,
        TileVisuals.Box part,
        java.util.function.Function<Vec3DInt, TileVisuals.Visual> neighbours)
        implements IBlockAccess {

    public PartAccess(IBlockAccess world, Vec3DInt at, Block material, int meta) {
        this(world, at, material, meta, null, null);
    }

    // A touching, coplanar piece of the same glass is a neighbour for connected-texture lookups.
    static boolean connects(TileVisuals.Box from, TileVisuals.Box to, int dx, int dy, int dz) {
        return connects(from, java.util.Collections.singletonList(to), dx, dy, dz);
    }

    private static boolean sameMaterial(TileVisuals.Box a, TileVisuals.Box b) {
        return a.wire() == null
                && b.wire() == null
                && a.material().equals(b.material())
                && a.meta() == b.meta()
                && (a.rgb() & 0xffffff) == (b.rgb() & 0xffffff);
    }

    static boolean connects(TileVisuals.Box from, java.util.List<TileVisuals.Box> parts, int dx, int dy, int dz) {
        boolean complex = false;
        for (var to : parts) {
            if (!sameMaterial(from, to)) continue;
            if (from.mesh() == null
                    && to.mesh() == null
                    && joins(from.x(), from.maxX(), to.x(), to.maxX(), dx)
                    && joins(from.y(), from.maxY(), to.y(), to.maxY(), dy)
                    && joins(from.z(), from.maxZ(), to.z(), to.maxZ(), dz)) return true;
            complex |= parts.size() > 1 || from.mesh() != null || to.mesh() != null;
        }
        if (!complex || Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1) return false;
        int side = dx != 0 ? (dx > 0 ? 5 : 4) : dy != 0 ? (dy > 0 ? 1 : 0) : dz > 0 ? 3 : 2;
        var exposed = ObjMeshCoverage.boundary(from, side);
        if (exposed.isEmpty()) return false;
        for (var to : parts) {
            if (!sameMaterial(from, to)) continue;
            exposed.subtract(ObjMeshCoverage.boundary(to, side ^ 1));
            if (exposed.isEmpty()) return true;
        }
        return false;
    }

    private static boolean joins(int a, int b, int c, int d, int offset) {
        return switch (offset) {
            case -1 -> a == 0 && d == 16;
            case 0 -> a >= c && b <= d;
            case 1 -> b == 16 && c == 0;
            default -> false;
        };
    }

    public int color() {
        // Metadata-dyed materials (e.g. Lapis Caelestis) use the part's metadata, not the host's.
        // GT applies MACHINE_METAL in the world even when its item has another tint.
        boolean worldFirst = casing();
        int first = color(worldFirst);
        if (first >= 0 && (worldFirst || first != 0xffffff)) return first;
        int fallback = color(!worldFirst);
        return fallback < 0 ? 0xffffff : fallback;
    }

    private int color(boolean worldTint) {
        try {
            return (worldTint ? material.colorMultiplier(this, at.x(), at.y(), at.z()) : material.getRenderColor(meta))
                    & 0xffffff;
        } catch (RuntimeException | LinkageError unsupported) {
            // One of the two colour providers may require a real world or tile.
            return -1;
        }
    }

    private boolean casing() {
        for (Class<?> type = material.getClass(); type != null; type = type.getSuperclass())
            if (type.getName().startsWith("gregtech.common.blocks.BlockCasings")) return true;
        return false;
    }

    public IIcon icon(int side) {
        try {
            if (casing()) {
                var casing = material.getIcon(side, meta);
                if (casing != null && !"missingno".equals(casing.getIconName())) return casing;
            }
            var icon = material.getIcon(this, at.x(), at.y(), at.z(), side);
            if (icon != null && !"missingno".equals(icon.getIconName())) return connected(icon, side);
        } catch (RuntimeException | LinkageError unsupported) {
            // Fall back to the inventory sprite.
        }
        try {
            return connected(material.getIcon(side, meta), side);
        } catch (RuntimeException | LinkageError missing) {
            return null;
        }
    }

    private static final java.lang.reflect.Method CTM = connectedTextures();

    private static java.lang.reflect.Method connectedTextures() {
        try {
            var api = Class.forName("com.prupe.mcpatcher.ctm.CTMUtils", false, PartAccess.class.getClassLoader());
            return api.getMethod(
                    "getBlockIcon",
                    IIcon.class,
                    Block.class,
                    IBlockAccess.class,
                    int.class,
                    int.class,
                    int.class,
                    int.class);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException missing) {
            return null;
        }
    }

    private IIcon connected(IIcon icon, int side) {
        if (icon == null || CTM == null || part == null || "missingno".equals(icon.getIconName())) return icon;
        try {
            var result = (IIcon) CTM.invoke(null, icon, material, this, at.x(), at.y(), at.z(), side);
            if (result != null && !"missingno".equals(result.getIconName())) return result;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            // No applicable connected texture in the active pack.
        }
        return icon;
    }

    private boolean host(int x, int y, int z) {
        int dx = x - at.x(), dy = y - at.y(), dz = z - at.z();
        if (dx == 0 && dy == 0 && dz == 0) return true;
        if (part == null || neighbours == null || Math.abs(dx) > 1 || Math.abs(dy) > 1 || Math.abs(dz) > 1)
            return false;
        var adjacent = neighbours.apply(Vec3DInt.from(x, y, z));
        if (adjacent == null) return false;
        return connects(part, adjacent.parts(), dx, dy, dz);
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
