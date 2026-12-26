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
            "glow"));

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
        NBTTagCompound out = new NBTTagCompound();
        for (Object key : tag.func_150296_c()) {
            String name = key.toString();
            if (name.equals("id") || name.equals("x") || name.equals("y") || name.equals("z")) continue;
            if (!VISUAL.contains(name.toLowerCase(Locale.ROOT))) return null;
            if (tag.hasKey(name, 8)) {
                if (tag.getString(name).length() > 256) return null;
            } else if (!tag.hasKey(name, 99) || !Double.isFinite(tag.getDouble(name))) return null;
            out.setTag(name, tag.getTag(name).copy());
        }
        return out;
    }
}
