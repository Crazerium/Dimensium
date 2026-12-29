/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** ProjectRed 4.13.5 and CodeChickenCore 1.5.2 store face and centre connections in different layouts. */
final class ProjectRedParts {

    private static final int[][] TANGENT = {
        {3, 4, 2, 5}, {3, 5, 2, 4}, {1, 5, 0, 4}, {1, 4, 0, 5}, {1, 2, 0, 3}, {1, 3, 0, 2}
    };
    private static final int[] BUTTON_FACE = {-1, 4, 5, 2, 3};
    private static final int[] BUTTON_META = {-1, -1, 3, 4, 1, 2};

    private ProjectRedParts() {}

    static int tangent(int face, int rotation) {
        return TANGENT[face][rotation];
    }

    private static int rotation(TileTransform t, int face, int rot) {
        int tangent = t.facing(TANGENT[face][rot]);
        int target = t.facing(face);
        for (int i = 0; i < 4; i++) if (TANGENT[target][i] == tangent) return i;
        throw new IllegalArgumentException("Invalid ProjectRed face");
    }

    // MrTJPCore TTileOrient stores side << 2 | turn. TTileConnectable has two sets
    // of 24 edge bits (straight, corner) and six centre bits in a long.
    static boolean machine(String descriptor, NBTTagCompound tag, TileTransform transform) {
        if (!descriptor.startsWith("mrtjp.projectred.expansion.")) return false;
        String type = descriptor.substring("mrtjp.projectred.expansion.".length());
        switch (type) {
            case "TileAutoCrafter",
                    "TileBatteryBox",
                    "TileBlockBreaker",
                    "TileDiamondBlockBreaker",
                    "TileBlockPlacer",
                    "TileChargingBench",
                    "TileElectrotineGenerator",
                    "TileFilteredImporter",
                    "TileFireStarter",
                    "TileInductiveFurnace",
                    "TileItemImporter",
                    "TileProjectBench" -> {}
            default -> {
                return false;
            }
        }
        if (!tag.hasKey("rot", 1)) throw new IllegalArgumentException("Invalid machine rotation");
        int rot = tag.getByte("rot") & 255;
        int side = rot >>> 2;
        tag.setByte("rot", (byte) (4 * transform.facing(side) + rotation(transform, side, rot & 3)));
        if (tag.hasKey("connMap")) {
            if (!tag.hasKey("connMap", 4)) throw new IllegalArgumentException("Invalid machine connection map");
            long old = tag.getLong("connMap");
            long mapped = old & ~0x00ffffff3fffffffL;
            for (int face = 0; face < 6; face++) {
                int next = transform.facing(face);
                mapped |= ((old >>> (24 + face)) & 1L) << (24 + next);
                for (int j = 0; j < 4; j++)
                    mapped |= ((old >>> (4 * face + j)) & 0x100000001L) << (4 * next + rotation(transform, face, j));
            }
            tag.setLong("connMap", mapped);
        }
        return true;
    }

    private static boolean face(NBTTagCompound part, TileTransform t, boolean oriented) {
        String key = oriented ? "orient" : "side";
        if (!part.hasKey(key, 1)) return false;
        int original = part.getByte(key) & 255;
        int face = oriented ? original >> 2 : original;
        if (face >= 6) return false;
        int next = t.facing(face);
        part.setByte(key, (byte) (oriented ? 4 * next + rotation(t, face, original & 3) : next));
        if (part.hasKey("connMap", 3)) {
            int old = part.getInteger("connMap");
            // Surface wire meshes use an additional four corner flags at bits 20..23.
            int lanes = oriented ? 0x1111 : 0x101111;
            int mapped = old & ~(lanes * 15);
            for (int i = 0; i < 4; i++) mapped |= ((old >>> i) & lanes) << rotation(t, face, i);
            part.setInteger("connMap", mapped);
        }
        return true;
    }

    private static boolean centre(NBTTagCompound part, TileTransform t) {
        if (part.hasKey("connMap", 3)) {
            int old = part.getInteger("connMap"), mapped = old & ~0x3ffff;
            for (int i = 0; i < 6; i++) mapped |= ((old >>> i) & 0x1041) << t.facing(i);
            part.setInteger("connMap", mapped);
        }
        return true;
    }

    private static boolean pipe(NBTTagCompound part, TileTransform t, boolean router) {
        if (part.hasKey("itemFlow") && (!(part.getTag("itemFlow") instanceof NBTTagList list) || list.tagCount() != 0))
            return false;
        if (router) {
            if (!part.hasKey("rid", 8)) return false;
            java.util.UUID.fromString(part.getString("rid"));
        }
        MachineSnapshot.rotateSide(part, "io", t);
        if (part.hasKey("ioflag", 2)) {
            int old = part.getShort("ioflag"), mapped = old & ~4095;
            for (int i = 0; i < 6; i++) mapped |= ((old >>> (2 * i)) & 3) << (2 * t.facing(i));
            part.setShort("ioflag", (short) mapped);
        }
        return centre(part, t);
    }

    private static boolean button(NBTTagCompound part, TileTransform t) {
        int meta = part.getByte("meta") & 255, key = meta & 7;
        if (key < 1 || key >= BUTTON_FACE.length) return false;
        int next = BUTTON_META[t.facing(BUTTON_FACE[key])];
        if (next < 0) return false;
        part.setByte("meta", (byte) ((meta & ~7) | next));
        return true;
    }

    static boolean remap(String id, NBTTagCompound part, TileTransform t) {
        return switch (id) {
            case "pr_redwire",
                    "pr_insulated",
                    "pr_bundled",
                    "pr_pwrlow",
                    "pr_fixture",
                    "pr_cagelamp",
                    "pr_cagelamp2",
                    "pr_lantern" -> face(part, t, false);
            case "pr_fredwire", "pr_finsulated", "pr_fbundled", "pr_fpwrlow" -> centre(part, t);
            case "pr_sgate", "pr_igate", "pr_bgate", "pr_agate", "pr_tgate", "pr_rgate", "pr_icgate", "pr_solar" ->
                face(part, t, true);
            case "pr_lightbutton", "pr_flightbutton" -> button(part, t);
            case "pr_pipe", "pr_netlatency", "pr_netvalve", "pr_pt", "pr_rpt" -> pipe(part, t, false);
            case "pr_rbasic", "pr_rrequest", "pr_rinterface", "pr_rfire" -> pipe(part, t, true);
            default -> false;
        };
    }

    static boolean containsInventory(NBTTagCompound tag) {
        var parts = tag.getTagList("parts", 10);
        for (int i = 0; i < parts.tagCount(); i++) {
            var part = parts.getCompoundTagAt(i);
            for (Object key : part.func_150296_c()) {
                String name = key.toString();
                if (name.endsWith("items") && part.getTag(name) instanceof NBTTagList items && items.tagCount() > 0)
                    return true;
            }
        }
        return false;
    }

    static void freshRouters(NBTTagCompound tag) {
        var parts = tag.getTagList("parts", 10);
        for (int i = 0; i < parts.tagCount(); i++) {
            var part = parts.getCompoundTagAt(i);
            if (part.hasKey("rid", 8))
                part.setString("rid", java.util.UUID.randomUUID().toString());
        }
    }
}
