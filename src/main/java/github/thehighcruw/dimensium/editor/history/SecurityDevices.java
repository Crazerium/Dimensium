/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** OpenSecurity peripherals. Network identity belongs to the original machine. */
final class SecurityDevices {

    static final String PREFIX = "pcl.opensecurity.tileentity.TileEntity";
    private static final String BLOCK = "pcl.opensecurity.blocks.Block";
    private static final String[] SIDES = {"down", "up", "north", "south", "west", "east"};

    private SecurityDevices() {}

    static String defaultType(String block) {
        if (!block.startsWith(BLOCK)) return null;
        String type = PREFIX + block.substring(BLOCK.length());
        return supported(type) && !type.equals(PREFIX + "EnergyTurret") ? type : null;
    }

    static boolean supported(String type) {
        return switch (type) {
            case PREFIX + "DoorController",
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
