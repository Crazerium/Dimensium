/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.mojang.authlib.GameProfile;
import java.lang.reflect.Method;
import java.util.function.LongSupplier;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

/** Only work on known AE node fields. Item, pattern and filter NBT must never be treated as grid proxies. */
final class GridSnapshot {

    static final String QUANTUM = "appeng.tile.qnb.TileQuantumBridge";
    static final String SPATIAL = "appeng.tile.spatial.TileSpatialLinkChamber";
    static final String PORT = "appeng.tile.spatial.TileSpatialIOPort";
    static final String RESHUFFLE = "appeng.tile.misc.TileStorageReshuffle";
    static final String CABLE = "appeng.tile.networking.TileCableBus";

    static final String SECURITY = "appeng.tile.misc.TileSecurity";
    static final String ACCESS = "appeng.tile.networking.TileWireless";
    static final String CONNECTOR = "appeng.tile.networking.TileWirelessConnector";
    static final String HUB = "appeng.tile.networking.TileWirelessHub";

    private GridSnapshot() {}

    static boolean owned(String type, NBTTagCompound data, GameProfile actor) {
        if (GregTechParts.kind(type) == GregTechParts.Kind.WIRELESS
                || GregTechParts.kind(type) == GregTechParts.Kind.LINKED_BUS && data.getBoolean("private"))
            return actor != null
                    && actor.getId() != null
                    && actor.getId().toString().equalsIgnoreCase(data.getString("mOwnerUuid"));
        if (!SECURITY.equals(type)) return true;
        var proxy = data.getCompoundTag("proxy");
        if (actor == null || !proxy.hasKey("p", 3) || proxy.getInteger("p") < 0) return false;
        try {
            var world = Class.forName("appeng.core.worlddata.WorldData")
                    .getMethod("instance")
                    .invoke(null);
            var players = Class.forName("appeng.core.worlddata.IWorldData")
                    .getMethod("playerData")
                    .invoke(world);
            var id = Class.forName("appeng.core.worlddata.IWorldPlayerData")
                    .getMethod("getPlayerID", GameProfile.class)
                    .invoke(players, actor);
            return proxy.getInteger("p") == ((Number) id).intValue();
        } catch (ReflectiveOperationException | LinkageError failure) {
            return false;
        }
    }

    static void identity(String type, NBTTagCompound data, Object tile) {
        if (!SECURITY.equals(type) || data.hasKey("securityKey", 4)) return;
        try {
            long key = ((Number) tile.getClass().getMethod("getSecurityKey").invoke(tile)).longValue();
            data.setLong("securityKey", key);
        } catch (ReflectiveOperationException | LinkageError failure) {
            throw new IllegalStateException("Cannot obtain a new AE2 station identity", failure);
        }
    }

    static void stripIdentity(String type, NBTTagCompound copy) {
        if (SECURITY.equals(type)) copy.removeTag("securityKey");
        if (ACCESS.equals(type)) copy.removeTag("serial");
    }

    static boolean supported(String type) {
        return switch (type) {
            case CABLE,
                    QUANTUM,
                    SPATIAL,
                    PORT,
                    RESHUFFLE,
                    "appeng.tile.spatial.TileSpatialPylon",
                    "appeng.tile.spatial.TileSpatialNetworkRelay",
                    "appeng.tile.storage.TileIOPort",
                    "appeng.tile.misc.TileInscriber",
                    "appeng.tile.misc.TileAdvancedInscriber",
                    "appeng.tile.misc.TileCrystalGrowthChamber",
                    "appeng.tile.misc.TilePatternOptimizationMatrix",
                    "appeng.tile.misc.TileSuperMEReplenisher",
                    "appeng.tile.misc.TileVibrationChamber",
                    CraftingTransfer.UNIT,
                    CraftingTransfer.STORAGE,
                    CraftingTransfer.MONITOR,
                    SECURITY,
                    ACCESS,
                    HUB,
                    CONNECTOR,
                    "appeng.tile.networking.TileController",
                    "appeng.tile.networking.TileEnergyCell",
                    "appeng.tile.networking.TileDenseEnergyCell",
                    "appeng.tile.networking.TileEnergyAcceptor",
                    "appeng.tile.misc.TileInterface",
                    "appeng.tile.misc.TileCharger",
                    "appeng.tile.misc.TileQuartzGrowthAccelerator",
                    "appeng.tile.storage.TileDrive",
                    "appeng.tile.storage.TileChest",
                    "appeng.tile.crafting.TileMolecularAssembler" -> true;
            default -> false;
        };
    }

    static String tileClass(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) if (CABLE.equals(c.getName())) return CABLE;
        return type.getName();
    }

    private static void proxy(NBTTagCompound parent, String key, LongSupplier allocate) {
        if (parent.hasKey(key) && !parent.hasKey(key, 10)) throw new IllegalArgumentException("Invalid grid data");
        var old = parent.getCompoundTag(key);
        for (Object k : old.func_150296_c())
            if (!"p".equals(k) && !"g".equals(k) && !"k".equals(k))
                throw new IllegalArgumentException("Unknown grid data");
        var fresh = new NBTTagCompound();
        fresh.setInteger("p", old.hasKey("p", 99) ? old.getInteger("p") : -1);
        if (allocate != null) {
            fresh.setLong("g", allocate.getAsLong());
            fresh.setLong("k", -1L);
        }
        parent.setTag(key, fresh);
    }

    static void nodes(String type, NBTTagCompound data, LongSupplier allocate) {
        if (RESHUFFLE.equals(type) && (data.hasKey("injectQueue") || data.hasKey("extracted")))
            throw new IllegalArgumentException("Wait for the AE2 reshuffle task to finish");
        if (CABLE.equals(type)) {
            for (int i = 0; i <= 6; i++) {
                String key = "extra:" + i;
                if (!data.hasKey(key) && !data.hasKey("def:" + i)) continue;
                if (!data.hasKey(key, 10) || !data.hasKey("def:" + i, 10))
                    throw new IllegalArgumentException("Incomplete cable part");
                var extra = data.getCompoundTag(key);
                if (extra.hasKey("linkId")
                        || (extra.hasKey("freq") && (!extra.hasKey("freq", 4) || !extra.hasKey("output", 1))))
                    throw new IllegalArgumentException("Unknown network tunnel");
                proxy(extra, "part", allocate);
                if (extra.hasKey("outer")) proxy(extra, "outer", allocate);
            }
        } else if (supported(type)
                || GregTechParts.kind(type) == GregTechParts.Kind.ME_HATCH
                || GregTechParts.kind(type) == GregTechParts.Kind.MASTER) {
            proxy(data, "proxy", allocate);
        } else if (data.hasKey("proxy")) {
            throw new IllegalArgumentException("Unrecognized network interface");
        }
    }

    // AE2 loads a missing g as zero. Check the API before the edit can detach a block.
    // Allocate IDs only for actual placements, including a possible rollback.
    static LongSupplier allocator() {
        try {
            var world = Class.forName("appeng.core.worlddata.WorldData")
                    .getMethod("instance")
                    .invoke(null);
            var storage = Class.forName("appeng.core.worlddata.IWorldData")
                    .getMethod("storageData")
                    .invoke(world);
            Method reserve =
                    Class.forName("appeng.core.worlddata.IWorldGridStorageData").getMethod("nextGridStorage");
            if (storage == null || !reserve.getDeclaringClass().isInstance(storage))
                throw new IllegalStateException("AE2 world storage is unavailable");
            return () -> {
                try {
                    return ((Number) reserve.invoke(storage)).longValue();
                } catch (ReflectiveOperationException | LinkageError failure) {
                    throw new IllegalStateException("Cannot allocate a fresh AE2 grid", failure);
                }
            };
        } catch (ReflectiveOperationException | LinkageError failure) {
            throw new IllegalStateException("Cannot access AE2 world storage", failure);
        }
    }

    static boolean restored(NBTTagCompound expected, NBTTagCompound actual) {
        for (String key :
                new String[] {"orientation_forward", "orientation_up", "pushDirection", "pointAt", "securityKey"})
            if (expected.hasKey(key) && !expected.getTag(key).equals(actual.getTag(key))) return false;
        for (String key : new String[] {
            "inscriberInv",
            "upgrades",
            "progress",
            "topLocked",
            "bottomLocked",
            "output",
            "cells",
            "pendingRedstonePulse",
            "moveQueue",
            "paintedColor",
            "cantInject",
            "threshold",
            "tickRate",
            "out",
            "burnTime",
            "maxBurnTime",
            "burnSpeed"
        }) if (expected.hasKey(key) && !expected.getTag(key).equals(actual.getTag(key))) return false;
        if (expected.hasKey("securityKey")) {
            if (!java.util.Objects.equals(expected.getTag("config"), actual.getTag("config"))) return false;
            var owner = expected.getCompoundTag("proxy");
            var restored = actual.getCompoundTag("proxy");
            if (owner.hasKey("p", 3) && (!restored.hasKey("p", 3) || restored.getInteger("p") != owner.getInteger("p")))
                return false;
        }
        if (expected.hasKey("connectedTargets") && !GridLinks.sameTargets(expected, actual)) return false;
        for (int i = 0; i <= 6; i++) {
            for (String key : new String[] {"def:" + i, "facade:" + i})
                if (!java.util.Objects.equals(expected.getTag(key), actual.getTag(key))) return false;
            String key = "extra:" + i;
            if (expected.hasKey(key)
                    && (!actual.hasKey(key, 10)
                            || !MachineSnapshot.retained(expected.getCompoundTag(key), actual.getCompoundTag(key))
                            || expected.getCompoundTag(key).getLong("freq")
                                    != actual.getCompoundTag(key).getLong("freq")
                            || expected.getCompoundTag(key).getBoolean("output")
                                    != actual.getCompoundTag(key).getBoolean("output"))) return false;
        }
        return true;
    }

    static void turn(NBTTagCompound tag, TileTransform transform) {
        for (String key : new String[] {"orientation_forward", "orientation_up"}) {
            if (!tag.hasKey(key, 8)) continue;
            int side = ForgeDirection.valueOf(tag.getString(key)).ordinal();
            if (side < 6)
                tag.setString(
                        key,
                        ForgeDirection.getOrientation(transform.facing(side)).name());
        }
        for (String k : new String[] {"pointAt", "pushDirection"}) MachineSnapshot.rotateSide(tag, k, transform);
        for (String prefix : new String[] {"def:", "extra:", "facade:"}) {
            var copy = new NBTTagCompound();
            for (int i = 0; i < 6; i++)
                if (tag.hasKey(prefix + i)) {
                    copy.setTag(prefix + transform.facing(i), tag.getTag(prefix + i));
                    tag.removeTag(prefix + i);
                }
            for (Object key : copy.func_150296_c()) tag.setTag(key.toString(), copy.getTag(key.toString()));
        }
    }
}
