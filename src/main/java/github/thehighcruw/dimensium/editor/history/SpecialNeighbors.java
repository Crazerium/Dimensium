/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/** Block-specific callbacks run after placement, once all immediate neighbours exist. */
final class SpecialNeighbors {

    private static final String CATWALK = "com.thecodewarrior.catwalks.block.BlockCatwalk";
    private static final String MULTIPART = "codechicken.multipart.BlockMultipart";
    private final Set<Vec3DInt> changed = new HashSet<>();
    private final Set<Vec3DInt> machines = new HashSet<>();

    void machine(Vec3DInt position) {
        machines.add(position);
    }

    // GregTech's ordinary structure check runs on the controller tick after the casing
    // and hatch pass. Never form a multiblock by copying its old hatch list.
    private void refreshMachines(World world) {
        boolean warned = false;
        for (var p : machines) {
            if (!world.blockExists(p.x(), p.y(), p.z())) continue;
            try {
                var tile = world.getTileEntity(p.x(), p.y(), p.z());
                if (tile == null) continue;
                Class<?> type = tile.getClass();
                if (type.getName().equals(MachineSnapshot.GT) || type.getName().equals(GregTechParts.PIPE)) {
                    type.getMethod("onMachineBlockUpdate").invoke(tile);
                    if (type.getName().equals(GregTechParts.PIPE))
                        type.getMethod("updateConnections").invoke(tile);
                    else {
                        Object meta = type.getMethod("getMetaTileEntity").invoke(tile);
                        if (meta != null && GregTechParts.classify(meta.getClass()) == GregTechParts.Kind.MULTI)
                            meta.getClass()
                                    .getMethod("setStructureUpdateTime", int.class)
                                    .invoke(meta, 1);
                    }
                }
                world.notifyBlocksOfNeighborChange(p.x(), p.y(), p.z(), tile.getBlockType());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                if (!warned) Dimensium.logger.warn("Could not request machine update at {}", p, failure);
                warned = true;
            }
        }
        machines.clear();
    }

    void record(Vec3DInt pos, Block old, Block target) {
        if (special(old) || special(target)) changed.add(pos);
    }

    private static boolean special(Block block) {
        String type = block.getClass().getName();
        return CATWALK.equals(type) || MULTIPART.equals(type);
    }

    void finish(World world) {
        if (!machines.isEmpty()) refreshMachines(world);
        if (changed.isEmpty()) return;
        try {
            for (var pos : changed) {
                int x = pos.x(), y = pos.y(), z = pos.z();
                Block block = world.getBlock(x, y, z);
                if (CATWALK.equals(block.getClass().getName())) {
                    updateCatwalk(world, block, x, y, z, true);
                } else {
                    if (MULTIPART.equals(block.getClass().getName())) {
                        var tile = world.getTileEntity(x, y, z);
                        if (tile != null && MultipartTiles.isMultipart(tile.getClass()))
                            tile.getClass().getMethod("onNeighborBlockChange").invoke(tile);
                    }
                    for (var step : ForgeDirection.VALID_DIRECTIONS) {
                        int nx = x + step.offsetX, ny = y + step.offsetY, nz = z + step.offsetZ;
                        if (!world.blockExists(nx, ny, nz)) continue;
                        Block adjacent = world.getBlock(nx, ny, nz);
                        if (CATWALK.equals(adjacent.getClass().getName())) {
                            adjacent.getClass()
                                    .getMethod(
                                            "updateOpenStatus",
                                            World.class,
                                            int.class,
                                            int.class,
                                            int.class,
                                            ForgeDirection.class)
                                    .invoke(adjacent, world, nx, ny, nz, step.getOpposite());
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Dimensium.logger.warn("Special block neighbour update failed", error);
        } finally {
            changed.clear();
        }
    }

    private static void updateCatwalk(World world, Block block, int x, int y, int z, boolean self)
            throws ReflectiveOperationException {
        block.getClass()
                .getMethod("updateNeighborSides", World.class, int.class, int.class, int.class, boolean.class)
                .invoke(block, world, x, y, z, self);
    }
}
