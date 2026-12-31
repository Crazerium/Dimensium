/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** OpenSecurity peripherals. Network identity belongs to the original machine. */
final class SecurityDevices {

    static final String PREFIX = "pcl.opensecurity.tileentity.TileEntity";
    static final String DOOR = PREFIX + "SecureDoor";
    private static final String BLOCK = "pcl.opensecurity.blocks.Block";
    private static final String[] SIDES = {"down", "up", "north", "south", "west", "east"};

    private SecurityDevices() {}

    static String defaultType(String block) {
        if (!block.startsWith(BLOCK)) return null;
        String type = PREFIX + block.substring(BLOCK.length());
        // A door must never be recovered as an independent empty fixture.
        return supported(type) && !DOOR.equals(type) && !type.equals(PREFIX + "EnergyTurret") ? type : null;
    }

    // Only these blocks use ForgeDirection ordinals for metadata. MagReader and RFIDReader
    // use the same values for feedback states, and doors have a separate encoding.
    static boolean directional(String type) {
        if (type == null) return false;
        return switch (type) {
            case TileSnapshots.ALARM,
                    TileSnapshots.DATA,
                    PREFIX + "BiometricReader",
                    PREFIX + "CardWriter",
                    PREFIX + "KeypadLock",
                    PREFIX + "DisplayPanel",
                    PREFIX + "KVM",
                    PREFIX + "SwitchableHub" -> true;
            default -> false;
        };
    }

    static int facing(String type, int meta, TileTransform transform) {
        return directional(type) && meta >= 0 && meta < 6 ? transform.facing(meta) : meta;
    }

    static NBTTagCompound alarm(NBTTagCompound source) {
        return TileSnapshots.fields(source, "alarmName", "volume", "isPlayingSound", "computerPlaying");
    }

    static boolean supported(String type) {
        return switch (type) {
            case DOOR,
                    PREFIX + "DoorController",
                    PREFIX + "BiometricReader",
                    PREFIX + "KeypadLock",
                    PREFIX + "MagReader",
                    PREFIX + "RFIDReader",
                    PREFIX + "EntityDetector",
                    PREFIX + "DisplayPanel",
                    PREFIX + "CardWriter",
                    PREFIX + "KVM",
                    PREFIX + "EnergyTurret",
                    PREFIX + "SwitchableHub" -> true;
            default -> false;
        };
    }

    static NBTTagCompound snapshot(String type, NBTTagCompound source, boolean original) {
        if (!supported(type)) return null;
        // Do not turn a secured hub into an unlocked one or discard a card.
        if (source.hasKey("password")
                && (!source.hasKey("password", 8)
                        || !source.getString("password").isEmpty())) return null;
        if (source.hasKey("owner")
                        && (!source.hasKey("owner", 8)
                                || !source.getString("owner").isEmpty())
                || source.hasKey("Items")
                        && (!(source.getTag("Items") instanceof NBTTagList list) || list.tagCount() != 0)) return null;
        var result = TileSnapshots.fields(source, "eventName", "shouldBeep", "fbText", "fbColor", "btn:colors");
        if (type.equals(PREFIX + "EnergyTurret")) {
            if (source.getBoolean("powered") || source.getBoolean("armed") || source.getInteger("cool") != 0)
                return null;
            result = TileSnapshots.fields(source, "yaw", "syaw", "pitch", "spitch", "shaft", "sshaft", "barrel");
            for (Object field : result.func_150296_c()) {
                String name = field.toString();
                if (!result.hasKey(name, 5) || !Float.isFinite(result.getFloat(name))) return null;
            }
        }
        if (type.equals(PREFIX + "KeypadLock")) {
            for (int i = 0; i < 12; i++) {
                String key = "btn:" + i;
                if (source.hasKey(key, 8)) result.setString(key, source.getString(key));
            }
        }
        if (original) {
            for (String key : new String[] {"oc:node", "oc:fs"})
                if (source.hasKey(key)) result.setTag(key, source.getTag(key).copy());
        }
        for (String side : SIDES) if (source.hasKey(side, 1)) result.setBoolean(side, source.getBoolean(side));
        return result;
    }

    // OpenSecurity uses a tile for each half. Match both source and destination so adjacent
    // instances cannot accidentally complete each other after a mask, scaling or a partial paste.
    static final class DoorPairs {

        @Desugar
        private record Pair(Vec3DInt source, Vec3DInt destination, int group, int transform, boolean original) {}

        private final java.util.Map<Pair, Integer> halves = new java.util.HashMap<>();

        boolean add(Vec3DInt source, Vec3DInt destination, int meta, int group, int transform, boolean original) {
            if (meta < 0 || meta > 15 || new TileTransform(transform).facing(1) != 1) return false;
            boolean top = (meta & 8) != 0;
            var pair = new Pair(base(source, top), base(destination, top), group, transform, original);
            int flag = top ? 2 : 1;
            int previous = halves.getOrDefault(pair, 0);
            if ((previous & flag) != 0) return false;
            halves.put(pair, previous | flag);
            return true;
        }

        private static Vec3DInt base(Vec3DInt pos, boolean top) {
            return top ? Vec3DInt.from(pos.x(), pos.y() - 1, pos.z()) : pos;
        }

        Vec3DInt incomplete() {
            for (var e : halves.entrySet())
                if (e.getValue() != 3) return e.getKey().destination();
            return null;
        }
    }

    static int doorMeta(int meta, TileTransform transform) {
        if (transform.facing(1) != 1) throw new IllegalArgumentException("Door must stay upright");
        if ((meta & 8) != 0) return transform.reflected() ? meta ^ 1 : meta;
        int[] sides = {5, 3, 4, 2};
        int side = transform.facing(sides[meta & 3]);
        for (int i = 0; i < 4; i++) if (sides[i] == side) return (meta & ~3) | i;
        throw new IllegalArgumentException("Invalid door orientation");
    }

    static void turn(NBTTagCompound data, TileTransform transform) {
        var sides = TileSnapshots.fields(data, SIDES);
        for (String side : SIDES) data.removeTag(side);
        for (int i = 0; i < SIDES.length; i++)
            if (sides.hasKey(SIDES[i], 1)) data.setBoolean(SIDES[transform.facing(i)], sides.getBoolean(SIDES[i]));
    }

    static boolean matches(String type, NBTTagCompound expected, NBTTagCompound live) {
        var portable = snapshot(type, live, false);
        return portable != null && portable.equals(snapshot(type, expected, false));
    }
}
