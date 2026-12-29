/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

/** Only captures live, server-owned state. A client cannot submit a replacement NBT compound. */
final class TrustedTile {

    static final String PREFIX = "raw:";

    private TrustedTile() {}

    static boolean eligible(TileEntity tile) {
        if (tile == null || MultipartTiles.isMultipart(tile.getClass())) return false;
        boolean container = tile instanceof net.minecraft.inventory.IInventory
                || tile instanceof net.minecraftforge.fluids.IFluidHandler;
        if (container) {
            if (!listed(tile.getBlockType())) return false;
            if (tile instanceof net.minecraft.inventory.IInventory inventory)
                for (int i = 0; i < inventory.getSizeInventory(); i++)
                    if (inventory.getStackInSlot(i) != null) return false;
            if (tile instanceof net.minecraftforge.fluids.IFluidHandler fluids) {
                for (var side : net.minecraftforge.common.util.ForgeDirection.values()) {
                    var tanks = fluids.getTankInfo(side);
                    if (tanks != null)
                        for (var tank : tanks)
                            if (tank != null && tank.fluid != null && tank.fluid.amount > 0) return false;
                }
            }
        }
        String name = tile.getClass().getName();
        return (container || !name.startsWith("net.minecraft."))
                && !name.startsWith("gregtech.")
                && !name.startsWith("com.creativemd.littletiles.")
                && !name.startsWith("pcl.opensecurity.")
                && !name.startsWith("li.cil.oc.")
                && !name.startsWith("appeng.")
                && !name.startsWith("com.carpentersblocks.");
    }

    static boolean listed(Block block) {
        return block != null
                && DecorativeTiles.listed(
                        DimensiumConfig.trustedEmptyContainers, Block.blockRegistry.getNameForObject(block));
    }

    static NBTTagCompound payload(NBTTagCompound original) {
        return payload(original, false);
    }

    static NBTTagCompound payload(NBTTagCompound original, boolean container) {
        if (!original.hasKey("id", 8) || original.getString("id").isEmpty()) return null;
        if (!(container ? SnapshotFields.EMPTY_CONTAINER : SnapshotFields.DECORATION).safe(original)) return null;
        var copy = (NBTTagCompound) original.copy();
        for (String key : new String[] {"x", "y", "z"}) copy.removeTag(key);
        return copy;
    }

    static boolean restored(NBTTagCompound expected, NBTTagCompound actual) {
        for (Object key : expected.func_150296_c()) {
            String name = key.toString();
            if (!expected.getTag(name).equals(actual.getTag(name))) return false;
        }
        return true;
    }
}
