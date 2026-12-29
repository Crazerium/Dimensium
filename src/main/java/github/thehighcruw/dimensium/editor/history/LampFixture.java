/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import net.minecraft.nbt.NBTTagCompound;

/** Only portable lamp settings. Helper coordinates belong to the old world and are rebuilt by the lamp. */
final class LampFixture {

    static final String ARC = "micdoodle8.mods.galacticraft.core.tile.TileEntityArclamp";
    static final String ELECTRIC = "crazypants.enderio.machine.light.TileElectricLight";
    static final String ARC_BLOCK = "micdoodle8.mods.galacticraft.core.blocks.BlockBrightLamp";

    // Galacticraft 3.5.4 stores the mounting side in meta. Facing is an index into
    // the four perpendicular directions, in a different order for each mount.
    private static final int[][] FACING = {
        {2, 3, 4, 5}, {2, 3, 4, 5}, {0, 1, 5, 4}, {0, 1, 4, 5}, {0, 1, 2, 3}, {0, 1, 3, 2}
    };

    private LampFixture() {}

    static boolean directional(String type) {
        return ARC.equals(type)
                || ELECTRIC.equals(type)
                || TileSnapshots.FLOOD.equals(type)
                || TileSnapshots.SMALL_FLOOD.equals(type);
    }

    static void rotateDirection(String type, NBTTagCompound tag, TileTransform transform) {
        if (ELECTRIC.equals(type)) tag.setShort("face", (short) transform.facing(tag.getShort("face")));
        else tag.setByte("teDirection", (byte) transform.facing(tag.getByte("teDirection")));
    }

    static NBTTagCompound arc(NBTTagCompound tag, int meta) {
        int facing = tag.getInteger("Facing");
        if (!tag.hasKey("Facing", 99) || meta < 0 || meta >= 6 || facing < 0 || facing >= 4) return null;
        return TileSnapshots.fields(tag, "Facing");
    }

    static int aim(int mount, int facing) {
        return FACING[mount][facing];
    }

    static int rotateArc(NBTTagCompound tag, int mount, TileTransform rotation) {
        int next = rotation.facing(mount);
        int target = rotation.facing(FACING[mount][tag.getInteger("Facing")]);
        for (int i = 0; i < 4; i++) {
            if (FACING[next][i] != target) continue;
            tag.setInteger("Facing", i);
            return next;
        }
        throw new IllegalArgumentException("Arc lamp beam cannot be parallel to its mount");
    }

    static NBTTagCompound electric(NBTTagCompound tag, boolean replacing) {
        int face = tag.getShort("face");
        if (!tag.hasKey("face", 99) || face < 0 || face >= 6 || !tag.hasKey("requiresPower", 99)) return null;
        if (replacing && (tag.getInteger("storedEnergyRF") != 0 || tag.getDouble("storedEnergy") != 0)) return null;
        return TileSnapshots.fields(tag, "face", "isInverted", "requiresPower", "isWireless");
    }
}
