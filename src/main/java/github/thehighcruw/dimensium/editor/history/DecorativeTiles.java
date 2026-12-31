/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;

/** Optional fallback for known decorative blocks with flat, purely visual state. */
final class DecorativeTiles {

    private static final Set<String> VISUAL = new HashSet<>(Arrays.asList(
            "color",
            "color2",
            "colour",
            "colour2",
            "r",
            "g",
            "b",
            "a",
            "red",
            "green",
            "blue",
            "alpha",
            "rgb",
            "rgba",
            "meta",
            "metadata",
            "variant",
            "design",
            "texture",
            "textureid",
            "material",
            "skin",
            "style",
            "pattern",
            "model",
            "shape",
            "type",
            "size",
            "side",
            "rotation",
            "facing",
            "direction",
            "orientation",
            "yaw",
            "pitch",
            "roll",
            "flip",
            "mirror",
            "offsetx",
            "offsety",
            "offsetz",
            "scale",
            "scalex",
            "scaley",
            "scalez",
            "width",
            "height",
            "depth",
            "light",
            "glow",
            "appearance",
            "textures",
            "colors",
            "colours",
            "layers",
            "parts",
            "finish",
            "tint",
            "textureindex",
            "palette"));

    private DecorativeTiles() {}

    static boolean accepts(Block block) {
        return DimensiumConfig.extraDecorations
                && block != null
                && listed(DimensiumConfig.extraTileBlocks, Block.blockRegistry.getNameForObject(block));
    }

    static boolean listed(String list, String name) {
        if (name == null || name.isEmpty() || list == null || list.isEmpty() || name.startsWith("minecraft:"))
            return false;
        for (String entry : list.split(",")) if (name.equals(entry.trim())) return true;
        return false;
    }

    static NBTTagCompound extract(NBTTagCompound tag) {
        return extract(tag, java.util.Collections.emptySet());
    }

    static NBTTagCompound extract(Block block, NBTTagCompound tag) {
        if (!accepts(block)) return null;
        return extract(
                tag, customFields(DimensiumConfig.extraVisualFields, Block.blockRegistry.getNameForObject(block)));
    }

    static Set<String> customFields(String rules, String block) {
        Set<String> names = new HashSet<>();
        for (String rule : rules.split(",")) {
            int split = rule.indexOf('=');
            if (split < 1 || !rule.substring(0, split).trim().equals(block)) continue;
            for (String field : rule.substring(split + 1).split("[|]")) {
                String name = field.trim();
                if (name.matches("[a-zA-Z0-9_.:-]{1,64}")) names.add(name);
            }
        }
        return names;
    }

    static NBTTagCompound extract(NBTTagCompound tag, Set<String> extra) {
        if (!visual(tag, 0, new int[] {128}, extra) || !SnapshotFields.DECORATION.safe(tag)) return null;
        var out = new NBTTagCompound();
        for (Object key : tag.func_150296_c()) {
            String name = key.toString();
            if (!location(name)) out.setTag(name, tag.getTag(name).copy());
        }
        return out;
    }

    private static boolean location(String name) {
        return name.equals("id") || name.equals("x") || name.equals("y") || name.equals("z");
    }

    private static boolean visualList(
            net.minecraft.nbt.NBTTagList list, int depth, int[] remaining, Set<String> extra) {
        int count = list.tagCount();
        if (count == 0 || count > 16 || (remaining[0] -= count) < 0) return false;
        int type = list.func_150303_d();
        if (type == 10) {
            for (int i = 0; i < count; i++)
                if (!visual(list.getCompoundTagAt(i), depth + 1, remaining, extra)) return false;
            return true;
        }
        // Primitive palettes and UV lists are common in decorative tiles. No arbitrary nested lists.
        if (type >= 1 && type <= 4) return true;
        for (int i = 0; i < count; i++) {
            boolean valid =
                    switch (type) {
                        case 5 -> Float.isFinite(list.func_150308_e(i));
                        case 6 -> Double.isFinite(list.func_150309_d(i));
                        case 8 -> list.getStringTagAt(i).length() <= 256;
                        default -> false;
                    };
            if (!valid) return false;
        }
        return true;
    }

    // Validate the entire tree before copying it. Never strip a nonvisual child silently.
    private static boolean visual(NBTTagCompound tag, int depth, int[] remaining, Set<String> extra) {
        if (depth > 4 || tag.func_150296_c().size() > 128) return false;
        for (Object key : tag.func_150296_c()) {
            String name = key.toString();
            if (depth == 0 && location(name)) continue;
            if (--remaining[0] < 0 || !VISUAL.contains(name.toLowerCase(Locale.ROOT)) && !extra.contains(name))
                return false;
            if (tag.hasKey(name, 10)) {
                if (!visual(tag.getCompoundTag(name), depth + 1, remaining, extra)) return false;
            } else if (tag.hasKey(name, 9)) {
                if (!visualList((net.minecraft.nbt.NBTTagList) tag.getTag(name), depth, remaining, extra)) return false;
            } else if (tag.hasKey(name, 11)) {
                if (tag.getIntArray(name).length > 16) return false;
            } else if (tag.hasKey(name, 7)) {
                if (tag.getByteArray(name).length > 64) return false;
            } else if (tag.hasKey(name, 8)) {
                if (tag.getString(name).length() > 256) return false;
            } else if (!tag.hasKey(name, 99) || !Double.isFinite(tag.getDouble(name))) return false;
        }
        return true;
    }
}
