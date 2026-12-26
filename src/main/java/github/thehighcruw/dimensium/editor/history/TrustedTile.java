/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

/** Only captures live, server-owned state. A client cannot submit a replacement NBT compound. */
final class TrustedTile {

    static final String PREFIX = "raw:";

    private TrustedTile() {}

    static boolean eligible(TileEntity tile) {
        if (tile == null
                || tile instanceof net.minecraft.inventory.IInventory
                || tile instanceof net.minecraftforge.fluids.IFluidHandler
                || MultipartTiles.isMultipart(tile.getClass())) return false;
        String name = tile.getClass().getName();
        return !name.startsWith("net.minecraft.")
                && !name.startsWith("gregtech.")
                && !name.startsWith("com.creativemd.littletiles.")
                && !name.startsWith("li.cil.oc.")
                && !name.startsWith("appeng.")
                && !name.startsWith("com.carpentersblocks.");
    }

    static NBTTagCompound payload(NBTTagCompound original) {
        if (!original.hasKey("id", 8) || original.getString("id").isEmpty()) return null;
        if (!safeFields(original, 0)) return null;
        var copy = (NBTTagCompound) original.copy();
        for (String key : new String[] {"x", "y", "z"}) copy.removeTag(key);
        return copy;
    }

    private static boolean safeFields(NBTTagCompound tag, int depth) {
        if (depth > 32) return false;
        for (Object key : tag.func_150296_c()) {
            String field = key.toString().toLowerCase(java.util.Locale.ROOT);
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
            if (child instanceof NBTTagCompound compound && !safeFields(compound, depth + 1)) return false;
            if (child instanceof net.minecraft.nbt.NBTTagList list) {
                // In 1.7.10 nested lists do not expose a generic element accessor.
                if (list.func_150303_d() == 9) return false;
                if (list.func_150303_d() == 10) {
                    for (int i = 0; i < list.tagCount(); i++)
                        if (!safeFields(list.getCompoundTagAt(i), depth + 1)) return false;
                }
            }
        }
        return true;
    }
}
