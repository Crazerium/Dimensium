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

    private static int rotation(TileTransform t, int face, int rot) {
        int tangent = t.facing(TANGENT[face][rot]);
        int target = t.facing(face);
        for (int i = 0; i < 4; i++) if (TANGENT[target][i] == tangent) return i;
        throw new IllegalArgumentException("Invalid ProjectRed face");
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
            int old = part.getInteger("connMap"), mapped = old & ~0xffff;
            for (int i = 0; i < 4; i++) mapped |= ((old >>> i) & 0x1111) << rotation(t, face, i);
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
