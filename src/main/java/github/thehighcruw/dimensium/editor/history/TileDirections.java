/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import java.util.HashSet;
import java.util.Locale;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

/** Only apply an interpretation of an unknown field explicitly supplied by the server operator. */
final class TileDirections {

    private TileDirections() {}

    static void turn(Block block, NBTTagCompound data, TileTransform transform) {
        String rules = DimensiumConfig.tileDirectionFields;
        if (block == null || rules == null || rules.trim().isEmpty()) return;
        apply(rules, Block.blockRegistry.getNameForObject(block), data, transform);
    }

    static void apply(String rules, String name, NBTTagCompound data, TileTransform transform) {
        var seen = new HashSet<String>();
        for (String rule : rules.split(",")) {
            int split = rule.indexOf('=');
            if (split < 1 || !rule.substring(0, split).trim().equals(name)) continue;
            for (String raw : rule.substring(split + 1).split("\\|", -1)) {
                String path = raw.trim();
                if (!seen.add(path)) continue;
                String[] parts = path.split("/", -1);
                if (parts.length > 32) throw invalid(path);
                turnField(data, parts, 0, path, transform);
            }
        }
    }

    private static void turnField(NBTTagCompound parent, String[] parts, int i, String path, TileTransform transform) {
        String key = parts[i];
        if (key.isEmpty()) throw invalid(path);
        if (i < parts.length - 1) {
            if (key.endsWith("[]")) {
                String listName = key.substring(0, key.length() - 2);
                if (listName.isEmpty() || !parent.hasKey(listName, 9)) throw invalid(path);
                var list = (net.minecraft.nbt.NBTTagList) parent.getTag(listName);
                if (list.tagCount() > 0 && list.func_150303_d() != 10) throw invalid(path);
                for (int n = 0; n < list.tagCount(); n++)
                    turnField(list.getCompoundTagAt(n), parts, i + 1, path, transform);
            } else {
                if (!parent.hasKey(key, 10)) throw invalid(path);
                turnField(parent.getCompoundTag(key), parts, i + 1, path, transform);
            }
            return;
        }
        if (i == 0 && ("id".equals(key) || "x".equals(key) || "y".equals(key) || "z".equals(key))) throw invalid(path);
        if (parent.hasKey(key, 8)) {
            String value = parent.getString(key);
            var from = ForgeDirection.valueOf(value.toUpperCase(Locale.ROOT));
            if (from == ForgeDirection.UNKNOWN) return;
            String side = ForgeDirection.getOrientation(transform.facing(from.ordinal()))
                    .name();
            if (value.equals(from.name().toLowerCase(Locale.ROOT))) side = side.toLowerCase(Locale.ROOT);
            else if (!value.equals(from.name())) throw invalid(path);
            parent.setString(key, side);
        } else {
            if (!parent.hasKey(key, 99)) throw invalid(path);
            long number = parent.getLong(key);
            if (number < 0 || number > 6 || parent.getTag(key).getId() > 4) throw invalid(path);
            if (number == 6) return;
            int side = transform.facing((int) number);
            switch (parent.getTag(key).getId()) {
                case 1 -> parent.setByte(key, (byte) side);
                case 2 -> parent.setShort(key, (short) side);
                case 3 -> parent.setInteger(key, side);
                case 4 -> parent.setLong(key, side);
                default -> throw invalid(path);
            }
        }
    }

    private static IllegalArgumentException invalid(String path) {
        return new IllegalArgumentException("Invalid configured Forge direction field " + path);
    }
}
