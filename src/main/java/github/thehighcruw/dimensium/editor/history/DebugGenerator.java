/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import java.util.ArrayList;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;

/** Resolve the generator by its registered machine, never authorize a fixed numeric ID. */
public final class DebugGenerator {

    private DebugGenerator() {}

    static final String TYPE = MachineSnapshot.GT + "#POWER:" + GregTechParts.DEBUG_POWER;
    private static final String[] KEYS = {"eVoltage", "eVoltageTier", "eAmperage", "eUsingTiers", "eProducing", "eLaser"
    };

    public static String entry() {
        try {
            var api = Class.forName("gregtech.api.GregTechAPI");
            var block = (Block) api.getField("sBlockMachines").get(null);
            if (block == null) return null;
            var id = Block.blockRegistry.getNameForObject(block);
            if (id == null) return null;
            Object[] machines = (Object[]) api.getField("METATILEENTITIES").get(null);
            for (int i = 1; i < machines.length && i <= 32767; i++)
                if (machines[i] != null
                        && GregTechParts.DEBUG_POWER.equals(
                                machines[i].getClass().getName())) return id + "@" + i;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
            // Optional integration, including versions without the generator.
        }
        return null;
    }

    // Diagnostics for rejected captures only. Never serialize a refused tile a second time.
    static String rejectedKey(
            net.minecraft.world.World world, github.thehighcruw.dimensium.shared.math.Vec3DInt pos, Block block) {
        try {
            var tile = world.getTileEntity(pos.x(), pos.y(), pos.z());
            if (tile == null || !MachineSnapshot.GT.equals(tile.getClass().getName())) return null;
            int id = ((Number) tile.getClass().getMethod("getMetaTileID").invoke(tile)).intValue();
            if (GregTechParts.registered(TYPE, id)) return Block.blockRegistry.getNameForObject(block) + "@" + id;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError incompatible) {
            // Reporting a missing generator must not interrupt an otherwise valid partial copy.
        }
        return null;
    }

    static String reason(boolean full, boolean requested, boolean trusted, boolean listed) {
        if (full) return "limit";
        if (!requested || !trusted) return "trust";
        if (!listed) return "allow";
        return "rejected";
    }

    public static boolean enabled(String key) {
        return DecorativeTiles.listed(DimensiumConfig.trustedMachineBlocks, key);
    }

    static String toggle(String list, String key) {
        var values = new ArrayList<String>();
        for (String token : list.split(",")) {
            if (!token.trim().isEmpty() && !key.equals(token.trim())) values.add(token.trim());
        }
        if (!DecorativeTiles.listed(list, key)) values.add(key);
        return String.join(",", values);
    }

    public static void toggle(String key) {
        if (key != null && key.equals(entry()) && DimensiumConfig.trustedTileNbt)
            DimensiumConfig.trustedMachineBlocks = toggle(DimensiumConfig.trustedMachineBlocks, key);
    }

    static boolean settings(NBTTagCompound data) {
        for (String key : KEYS) {
            if (!data.hasKey(key, key.equals("eVoltage") || key.equals("eAmperage") ? 3 : 1)) return false;
        }
        return true;
    }

    static boolean retained(NBTTagCompound expected, NBTTagCompound actual) {
        for (String key : KEYS)
            if (expected.hasKey(key) && !expected.getTag(key).equals(actual.getTag(key))) return false;
        return true;
    }

    static String upgrade(String descriptor, NBTTagCompound data) {
        if (MachineSnapshot.GT.equals(descriptor)
                && settings(data)
                && GregTechParts.registered(TYPE, data.getInteger("mID"))) return TYPE;
        return descriptor;
    }
}
