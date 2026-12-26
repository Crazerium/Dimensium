/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import java.util.Locale;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;

/** A separate policy for explicitly authorized full machine snapshots. All payloads originate on this server. */
final class MachineSnapshot {

    static final String PREFIX = "machine:";
    static final String GT = "gregtech.api.metatileentity.BaseMetaTileEntity";
    private static final String BASIC = "gregtech.api.metatileentity.implementations.MTEBasicMachine";

    private MachineSnapshot() {}

    static boolean allowed(String list, String block, String type, NBTTagCompound data) {
        if (block == null || block.isEmpty() || block.startsWith("minecraft:") || type == null || type.isEmpty())
            return false;
        if (GT.equals(type)) {
            int id = data.getInteger("mID");
            return id > 0 && id <= 32767 && DecorativeTiles.listed(list, block + "@" + id);
        }
        if (type.startsWith("gregtech.")
                || type.startsWith("net.minecraft.")
                || type.startsWith("appeng.")
                || type.startsWith("li.cil.oc.")
                || type.startsWith("com.creativemd.littletiles.")) return false;
        return DecorativeTiles.listed(list, block);
    }

    static boolean permitted(Block block, String type, NBTTagCompound data) {
        return block != null
                && allowed(
                        DimensiumConfig.trustedMachineBlocks, Block.blockRegistry.getNameForObject(block), type, data);
    }

    static boolean accepts(TileEntity tile, NBTTagCompound data) {
        if (tile == null
                || MultipartTiles.isMultipart(tile.getClass())
                || !permitted(tile.getBlockType(), tile.getClass().getName(), data)) return false;
        if (!GT.equals(tile.getClass().getName())) return true;
        try {
            var type = tile.getClass();
            if (((Number) type.getMethod("getMetaTileID").invoke(tile)).intValue() != data.getInteger("mID"))
                return false;
            var machine = type.getMethod("getMetaTileEntity").invoke(tile);
            if (machine != null)
                for (Class<?> c = machine.getClass(); c != null; c = c.getSuperclass())
                    if (BASIC.equals(c.getName())) return true;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
        return false;
    }

    static NBTTagCompound payload(NBTTagCompound source, boolean gt) {
        if (source.getString("id").isEmpty() || !safe(source, gt, 0)) return null;
        var tag = (NBTTagCompound) source.copy();
        for (String k : new String[] {"x", "y", "z"}) tag.removeTag(k);
        return tag;
    }

    private static boolean safe(NBTTagCompound tag, boolean gt, int depth) {
        if (depth > 32) return false;
        for (Object key : tag.func_150296_c()) {
            String field = key.toString().toLowerCase(Locale.ROOT);
            if (gt
                    && depth == 0
                    && (field.equals("mowneruuid") || field.equals("mownername"))
                    && tag.hasKey(key.toString(), 8)) continue;
            if (field.contains("password")
                    || field.contains("command")
                    || field.contains("network")
                    || field.startsWith("oc:")
                    || field.contains("uuid")
                    || field.contains("owner")
                    || field.contains("channelkey")
                    || field.equals("nodeid")
                    || field.equals("controller")
                    || field.equals("gridnode")
                    || field.equals("linkid")) return false;
            var value = tag.getTag(key.toString());
            if (value instanceof NBTTagCompound child && !safe(child, gt, depth + 1)) return false;
            if (value instanceof NBTTagList list) {
                if (list.func_150303_d() == 9) return false;
                if (list.func_150303_d() == 10)
                    for (int i = 0; i < list.tagCount(); i++)
                        if (!safe(list.getCompoundTagAt(i), gt, depth + 1)) return false;
            }
        }
        return true;
    }

    // Some mods swallow load errors. Check the stored resources before reporting success.
    static boolean retained(NBTTagCompound expected, NBTTagCompound actual) {
        if (!expected.getString("id").equals(actual.getString("id"))) return false;
        for (Object key : expected.func_150296_c()) {
            String k = key.toString();
            String field = k.toLowerCase(Locale.ROOT);
            if (field.contains("inventory")
                    || field.equals("items")
                    || field.equals("tank")
                    || field.equals("tanks")
                    || field.equals("fluid")
                    || field.equals("mfluid")
                    || field.equals("mfluidout")
                    || field.startsWith("moutputitem")
                    || field.equals("mstoredenergy")
                    || field.equals("mstoredsteam")
                    || field.equals("mprogresstime")
                    || field.equals("mowneruuid")
                    || field.equals("energy")) {
                if (!expected.getTag(k).equals(actual.getTag(k))) return false;
            }
        }
        return true;
    }

    static void turn(NBTTagCompound tag, TileTransform transform) {
        for (String key : new String[] {"mFacing", "mMainFacing"}) {
            if (!tag.hasKey(key, 99)) continue;
            int value = tag.getInteger(key);
            if (value < 0 || value >= 6) continue;
            int side = transform.facing(value);
            if (tag.hasKey(key, 1)) tag.setByte(key, (byte) side);
            else if (tag.hasKey(key, 2)) tag.setShort(key, (short) side);
            else tag.setInteger(key, side);
        }
    }
}
