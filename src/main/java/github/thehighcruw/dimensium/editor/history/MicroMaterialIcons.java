/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;

/** Resolve non-block Forge Multipart materials on the client without holding atlas sprites across reloads. */
public final class MicroMaterialIcons {

    private static final Map<String, MicroMaterialIcons> MATERIALS = new HashMap<>();
    private final Object material;
    private final Method icon, color;

    private MicroMaterialIcons(Object material) throws ReflectiveOperationException {
        this.material = material;
        var api = Class.forName("codechicken.microblock.MicroMaterialRegistry$IMicroMaterial");
        icon = api.getMethod("getBreakingIcon", int.class);
        color = api.getMethod("getBreakingColour", int.class, IBlockAccess.class, int.class, int.class, int.class);
    }

    public static MicroMaterialIcons lookup(String name) {
        if (name.isEmpty()) return null;
        if (MATERIALS.containsKey(name)) return MATERIALS.get(name);
        MicroMaterialIcons value = null;
        try {
            var registry = Class.forName("codechicken.microblock.MicroMaterialRegistry$");
            var entry = registry.getMethod("getMaterial", String.class)
                    .invoke(registry.getField("MODULE$").get(null), name);
            if (entry != null) value = new MicroMaterialIcons(entry);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // The optional mod or its material is unavailable.
        }
        if (MATERIALS.size() >= 4096) MATERIALS.clear();
        MATERIALS.put(name, value);
        return value;
    }

    public int light() {
        try {
            return ((Number) material.getClass().getMethod("getLightValue").invoke(material)).intValue();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            return 0;
        }
    }

    private net.minecraft.item.ItemStack stack() {
        try {
            return (net.minecraft.item.ItemStack)
                    material.getClass().getMethod("getItem").invoke(material);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException missing) {
            return null;
        }
    }

    public IIcon itemIcon(boolean blocks) {
        try {
            var item = stack();
            if (item == null || item.getItem() == null || (item.getItemSpriteNumber() == 0) != blocks) return null;
            return item.getItem().getIcon(item, 0);
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private IIcon tryIcon(int side) {
        try {
            var sprite = (IIcon) icon.invoke(material, side);
            return sprite != null && !"missingno".equals(sprite.getIconName()) ? sprite : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            return null;
        }
    }

    public IIcon icon(int side) {
        var sprite = tryIcon(side);
        if (sprite != null) return sprite;
        for (int face = 0; face < 6; face++) {
            if (face != side && (sprite = tryIcon(face)) != null) return sprite;
        }
        return itemIcon(true);
    }

    public int color(int side, IBlockAccess world, int x, int y, int z) {
        try {
            return ((Number) color.invoke(material, side, world, x, y, z)).intValue() & 0xffffff;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unsupported) {
            return 0xffffff;
        }
    }

    public int average() {
        for (int side = 0; side < 6; side++) {
            var face = icon(side);
            if (face == null) face = itemIcon(false);
            if (!(face instanceof TextureAtlasSprite sprite)) continue;
            try {
                if (sprite.getFrameCount() == 0) continue;
                int[] pixels = sprite.getFrameTextureData(0)[0];
                int rgb = average(pixels);
                if (rgb >= 0) return rgb;
            } catch (RuntimeException | LinkageError unavailable) {
                // Some atlas sprites discard CPU data after upload.
            }
        }
        if (icon(0) instanceof TextureAtlasSprite sprite) {
            try {
                var image = AtlasPixels.read(sprite, false);
                if (image != null)
                    return average(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()));
            } catch (RuntimeException | LinkageError unsupported) {
                return -1;
            }
        }
        return -1;
    }

    static int average(int[] pixels) {
        long r = 0, g = 0, b = 0;
        int count = 0;
        for (int pixel : pixels) {
            if ((pixel >>> 24) < 64) continue;
            r += (pixel >>> 16) & 255;
            g += (pixel >>> 8) & 255;
            b += pixel & 255;
            count++;
        }
        return count == 0 ? -1 : (int) ((r / count << 16) | (g / count << 8) | (b / count));
    }

    static void clear() {
        MATERIALS.clear();
    }
}
