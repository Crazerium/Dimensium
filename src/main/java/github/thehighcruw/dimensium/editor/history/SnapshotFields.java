/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.Locale;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** Inspect every compound, including compound lists nested inside other lists. */
enum SnapshotFields {
    DECORATION,
    EMPTY_CONTAINER,
    MACHINE,
    GREGTECH;

    boolean safe(NBTTagCompound tag) {
        return inspect(tag, 0, false);
    }

    private boolean inspect(NBTBase value, int depth, boolean detached) {
        if (depth > 32) return false;
        if (value instanceof NBTTagList list) {
            if (list.func_150303_d() == 9) {
                // In 1.7.10 only removeTag exposes arbitrary list elements. Never consume a source list.
                var work = detached ? list : (NBTTagList) list.copy();
                for (int i = work.tagCount() - 1; i >= 0; i--)
                    if (!inspect(work.removeTag(i), depth + 1, true)) return false;
            } else if (list.func_150303_d() == 10) {
                for (int i = 0; i < list.tagCount(); i++)
                    if (!inspect(list.getCompoundTagAt(i), depth + 1, detached)) return false;
            }
        } else if (value instanceof NBTTagCompound tag) {
            if (tag.hasKey("CraftID") && !tag.getBoolean("canceled") && !tag.getBoolean("done")) return false;
            if (tag.hasKey("g", 4) && (tag.hasKey("k", 4) || tag.hasKey("p", 3))) return false;
            for (Object key : tag.func_150296_c()) {
                String name = key.toString();
                var child = tag.getTag(name);
                if (!allowed(name.toLowerCase(Locale.ROOT), child, depth) || !inspect(child, depth + 1, detached))
                    return false;
            }
        }
        return true;
    }

    private boolean allowed(String field, NBTBase value, int depth) {
        if (this == GREGTECH
                && depth == 0
                && (field.equals("mowneruuid") || field.equals("mownername"))
                && value.getId() == 8) return true;
        if (this == EMPTY_CONTAINER
                && depth == 0
                && (field.equals("items") || field.equals("inventory") || field.equals("tank")))
            return (value instanceof NBTTagList list && list.tagCount() == 0)
                    || (value instanceof NBTTagCompound tag && tag.hasNoTags());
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
        return this == MACHINE
                || this == GREGTECH
                || !(field.contains("inventory")
                        || field.equals("items")
                        || field.equals("tank")
                        || field.equals("proxy")
                        || field.equals("master")
                        || field.equals("securitykey"));
    }
}
