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

    private MachineSnapshot() {}

    static boolean allowed(String list, String block, String type, NBTTagCompound data) {
        if (block == null || block.isEmpty() || block.startsWith("minecraft:") || type == null || type.isEmpty())
            return false;
        if (GregTechParts.gt(type)) {
            int id = data.getInteger("mID");
            return id > 0 && id <= 32767 && DecorativeTiles.listed(list, block + "@" + id);
        }
        if (GridSnapshot.supported(type)) return DecorativeTiles.listed(list, block);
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
                        DimensiumConfig.trustedMachineBlocks, Block.blockRegistry.getNameForObject(block), type, data)
                && (!GregTechParts.gt(type) || GregTechParts.registered(type, data.getInteger("mID")));
    }

    static String describe(TileEntity tile, NBTTagCompound data) {
        if (tile == null || MultipartTiles.isMultipart(tile.getClass())) return null;
        String name = GridSnapshot.tileClass(tile.getClass());
        if (GT.equals(name) || GregTechParts.PIPE.equals(name)) {
            name = GregTechParts.describe(tile, data.getInteger("mID"));
        }
        return name != null && permitted(tile.getBlockType(), name, data) ? name : null;
    }

    static boolean matches(String descriptor, String actual) {
        int split = descriptor.indexOf('#');
        return (split < 0 ? descriptor : descriptor.substring(0, split)).equals(actual);
    }

    static NBTTagCompound capture(NBTTagCompound source, String descriptor) {
        return capture(source, descriptor, 0, false);
    }

    static NBTTagCompound capture(NBTTagCompound source, String descriptor, int dimension, boolean rollback) {
        if (source.getString("id").isEmpty()) return null;
        var copy =
                CraftingTransfer.cpu(descriptor) ? CraftingTransfer.hardware(source) : (NBTTagCompound) source.copy();
        var kind = GregTechParts.kind(descriptor);
        try {
            if (kind == GregTechParts.Kind.SLAVE) MachineLinks.relative(source, copy);
            else if (copy.hasKey("master") || copy.hasKey("target.x") || copy.hasKey("controllerX")) return null;
            if (GridLinks.radio(descriptor)) GridLinks.relative(source, copy, dimension);
            if (!rollback) GridSnapshot.stripIdentity(descriptor, copy);
            GridSnapshot.nodes(descriptor, copy, null);
        } catch (IllegalArgumentException unsupported) {
            return null;
        }
        if (kind == GregTechParts.Kind.MULTI) copy.removeTag("mMachine");
        return normalize(copy, GregTechParts.gt(descriptor));
    }

    static boolean validArchive(NBTTagCompound data, String descriptor) {
        // Archived slave coordinates are already relative to the slave. Use a zero origin for validation.
        var source = (NBTTagCompound) data.copy();
        for (String key : new String[] {"x", "y", "z"}) source.setInteger(key, 0);
        return data.equals(capture(source, descriptor));
    }

    // MTEMultiBlockBase increments this counter every server tick, even while shut down.
    static boolean onlyRuntimeChanged(String type, NBTTagCompound expected, NBTTagCompound live) {
        if (!type.startsWith(PREFIX + GT + "#MULTI:")
                || !expected.hasKey("mTotalRunTime", 4)
                || !live.hasKey("mTotalRunTime", 4)
                || live.getLong("mTotalRunTime") < expected.getLong("mTotalRunTime")) return false;
        var adjusted = (NBTTagCompound) expected.copy();
        adjusted.setLong("mTotalRunTime", live.getLong("mTotalRunTime"));
        return adjusted.equals(live);
    }

    static NBTTagCompound payload(NBTTagCompound source, boolean gt) {
        if (source.getString("id").isEmpty()) return null;
        return normalize((NBTTagCompound) source.copy(), gt);
    }

    private static NBTTagCompound normalize(NBTTagCompound tag, boolean gt) {
        if (!safe(tag, gt, 0)) return null;
        for (String k : new String[] {"x", "y", "z"}) tag.removeTag(k);
        return tag;
    }

    private static boolean safe(NBTTagCompound tag, boolean gt, int depth) {
        if (depth > 32) return false;
        // A requester embedded in a machine must not be cloned while it still owns an order.
        if (tag.hasKey("CraftID") && !tag.getBoolean("canceled") && !tag.getBoolean("done")) return false;
        // Never preserve storage or security IDs from an unrecognized AE proxy (e.g. on a cover).
        if (tag.hasKey("g", 4) && (tag.hasKey("k", 4) || tag.hasKey("p", 3))) return false;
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
                    || field.startsWith("mfluid") && expected.hasKey(k, 10)
                    || field.equals("mfluid")
                    || field.equals("mfluidout")
                    || field.startsWith("moutputitem")
                    || field.startsWith("moutputfluids")
                    || field.equals("internalinventory")
                    || field.equals("cache")
                    || field.equals("inv")
                    || field.equals("patterns")
                    || field.equals("storeditems")
                    || field.equals("patternslotnbt")
                    || field.equals("slots")
                    || field.equals("mmaxprogresstime")
                    || field.equals("mownername")
                    || field.equals("storage")
                    || field.equals("internalcurrentpower")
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

    static boolean sameOrientation(String descriptor, NBTTagCompound expected, NBTTagCompound actual) {
        if (GridSnapshot.supported(descriptor)) return GridSnapshot.restored(expected, actual);
        if (!GregTechParts.gt(descriptor)) return true;
        if (expected.getInteger("mID") != actual.getInteger("mID")) return false;
        for (String key : new String[] {"mFacing", "mMainFacing"})
            if (expected.hasKey(key, 99)
                    && (!actual.hasKey(key, 99) || expected.getInteger(key) != actual.getInteger(key))) return false;
        if (expected.hasKey("eRotation", 99)) {
            int facing = expected.getInteger("mFacing");
            if (ControllerFacing.basis(facing, expected.getByte("eRotation"), expected.getByte("eFlip"))
                    != ControllerFacing.basis(facing, actual.getByte("eRotation"), actual.getByte("eFlip")))
                return false;
        }
        return !expected.hasKey("master", 10)
                || expected.getCompoundTag("master").equals(actual.getCompoundTag("master"));
    }

    static void turn(NBTTagCompound tag, TileTransform transform) {
        for (String key : new String[] {"mFacing", "mMainFacing"}) rotateSide(tag, key, transform);
    }

    static void rotateSide(NBTTagCompound tag, String key, TileTransform transform) {
        if (!tag.hasKey(key, 99)) return;
        int value = tag.getInteger(key);
        if (value < 0 || value >= 6) return;
        int side = transform.facing(value);
        if (tag.hasKey(key, 1)) tag.setByte(key, (byte) side);
        else if (tag.hasKey(key, 2)) tag.setShort(key, (short) side);
        else tag.setInteger(key, side);
    }
}
