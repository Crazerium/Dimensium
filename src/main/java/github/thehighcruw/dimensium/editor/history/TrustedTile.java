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
        if (!safeFields(original, 0, container)) return null;
        var copy = (NBTTagCompound) original.copy();
        for (String key : new String[] {"x", "y", "z"}) copy.removeTag(key);
        return copy;
    }

    private static boolean safeFields(NBTTagCompound tag, int depth, boolean container) {
        if (depth > 32) return false;
        for (Object key : tag.func_150296_c()) {
            String field = key.toString().toLowerCase(java.util.Locale.ROOT);
            if (container
                    && depth == 0
                    && (field.equals("items") || field.equals("inventory") || field.equals("tank"))) {
                var value = tag.getTag(key.toString());
                if (value instanceof net.minecraft.nbt.NBTTagList empty && empty.tagCount() == 0) continue;
                if (value instanceof NBTTagCompound empty && empty.hasNoTags()) continue;
            }
            if (field.contains("owner")
                    || field.contains("password")
                    || field.contains("network")
                    || field.contains("inventory")
                    || field.contains("command")
                    || field.contains("uuid")
                    || field.startsWith("oc:")
                    || field.equals("items")
                    || field.equals("tank")) return false;
            var child = tag.getTag(key.toString());
            if (child instanceof NBTTagCompound compound && !safeFields(compound, depth + 1, container)) return false;
            if (child instanceof net.minecraft.nbt.NBTTagList list) {
                // In 1.7.10 nested lists do not expose a generic element accessor.
                if (list.func_150303_d() == 9) return false;
                if (list.func_150303_d() == 10) {
                    for (int i = 0; i < list.tagCount(); i++)
                        if (!safeFields(list.getCompoundTagAt(i), depth + 1, container)) return false;
                }
            }
        }
        return true;
    }
}
