/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.nbt.NBTTagCompound;

/** Bounded display geometry only. Placement still uses the original validated NBT. */
final class PartGeometry {

    private PartGeometry() {}

    private static final java.util.Map<Integer, Integer> RADII = new java.util.concurrent.ConcurrentHashMap<>();

    private static final java.util.Map<Integer, Integer> COLORS = new java.util.concurrent.ConcurrentHashMap<>();

    private static int color(Object meta) {
        try {
            Object material = meta.getClass().getField("mMaterial").get(meta);
            short[] rgb = (short[]) material.getClass().getField("mRGBa").get(material);
            int tint = ((rgb[0] & 255) << 16) | ((rgb[1] & 255) << 8) | (rgb[2] & 255);
            try {
                if (meta.getClass().getField("mInsulated").getBoolean(meta)) return 0x303030;
            } catch (NoSuchFieldException bare) {
            }
            return tint;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return -1;
        }
    }

    private static int radius(int id) {
        if (id < 1 || id > 65535) return 4;
        return RADII.computeIfAbsent(id, key -> {
            try {
                var registry = (Object[]) Class.forName("gregtech.api.GregTechAPI")
                        .getField("METATILEENTITIES")
                        .get(null);
                if (key < registry.length && registry[key] != null) {
                    var m = registry[key];
                    COLORS.put(key, color(m));
                    int value = Math.round(m.getClass().getField("mThickNess").getFloat(m) * 8);
                    if (value >= 1 && value <= 8) return value;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError missing) {
                // Standalone blueprint viewer or an older registry.
            }
            return 4;
        });
    }

    static TileVisuals.Visual pipe(String block, NBTTagCompound tag) {
        int r = radius(tag.getInteger("mID"));
        var out = new ArrayList<TileVisuals.Box>();
        String material = "minecraft:iron_block";
        out.add(new TileVisuals.Box(8 - r, 8 - r, 8 - r, 8 + r, 8 + r, 8 + r, material, 0, -1));
        for (int side = 0; side < 6; side++)
            if ((tag.getByte("mConnections") & (1 << side)) != 0 && r < 8)
                face(out, side, 8 - r, 8 - r, 8 - r, 8 + r, 8 + r, material);
        int color = COLORS.getOrDefault(tag.getInteger("mID"), -1);
        if (color >= 0)
            out.replaceAll(b -> new TileVisuals.Box(
                    b.x(), b.y(), b.z(), b.maxX(), b.maxY(), b.maxZ(), b.material(), b.meta(), color));
        return new TileVisuals.Visual(block, out, null, false, false, tag.getInteger("mID") & 65535);
    }

    private static void face(List<TileVisuals.Box> out, int side, int depth, int u, int v, int a, int b, String mat) {
        int lo = (side & 1) == 0 ? 0 : 16 - depth, hi = lo + depth;
        out.add(
                switch (side >> 1) {
                    case 0 -> new TileVisuals.Box(u, lo, v, a, hi, b, mat, 0, -1);
                    case 1 -> new TileVisuals.Box(u, v, lo, a, b, hi, mat, 0, -1);
                    default -> new TileVisuals.Box(lo, u, v, hi, a, b, mat, 0, -1);
                });
    }

    static TileVisuals.Visual multipart(String block, NBTTagCompound tag) {
        var parts = tag.getTagList("parts", 10);
        if (parts.tagCount() < 1 || parts.tagCount() > 64) return null;
        var out = new ArrayList<TileVisuals.Box>();
        for (int i = 0; i < parts.tagCount(); i++) {
            var p = parts.getCompoundTagAt(i);
            String id = p.getString("id");
            if (!id.startsWith("mcr_")) {
                int side = p.hasKey("orient")
                        ? (p.getByte("orient") & 255) >> 2
                        : p.hasKey("side") ? p.getByte("side") : -1;
                if (side < 0 || side > 5) return null;
                face(out, side, 2, 0, 0, 16, 16, "minecraft:redstone_block");
                continue;
            }
            String mat = p.getString("material");
            int shape = p.getByte("shape") & 255, side = shape & 15, w = (shape >> 4) * 2;
            if (w < 1 || w > 16) return null;
            if ("mcr_face".equals(id) || "mcr_hllw".equals(id)) {
                if (side >= 6) return null;
                if ("mcr_face".equals(id)) face(out, side, w, 0, 0, 16, 16, mat);
                else {
                    face(out, side, w, 0, 0, 4, 16, mat);
                    face(out, side, w, 12, 0, 16, 16, mat);
                    face(out, side, w, 4, 0, 12, 4, mat);
                    face(out, side, w, 4, 12, 12, 16, mat);
                }
                continue;
            }
            String spec =
                    switch (id) {
                        case "mcr_cnr" -> side < 8 ? MultipartTiles.CORNERS[side] : null;
                        case "mcr_edge" -> side < 12 ? MultipartTiles.EDGES[side] : null;
                        case "mcr_post" -> side < 3 ? new String[] {"*Y*", "**Z", "X**"}[side] : null;
                        default -> null;
                    };
            if (spec == null) return null;
            int[] lo = {0, 0, 0}, hi = {16, 16, 16};
            for (int j = 0; j < 3; j++) {
                char c = spec.charAt(j);
                if (c == '-') hi[j] = w;
                if (c == '+') lo[j] = 16 - w;
                if (c == '*') {
                    lo[j] = 8 - w / 2;
                    hi[j] = 8 + w / 2;
                }
            }
            out.add(new TileVisuals.Box(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2], mat, 0, -1));
        }
        out.replaceAll(PartGeometry::material);
        return new TileVisuals.Visual(block, out, null);
    }

    private static TileVisuals.Box material(TileVisuals.Box box) {
        String id = box.material();
        if (!Block.blockRegistry.containsKey(id)) {
            try {
                var registry = Class.forName("codechicken.microblock.MicroMaterialRegistry$");
                var entry = registry.getMethod("getMaterial", String.class)
                        .invoke(registry.getField("MODULE$").get(null), id);
                if (entry != null) {
                    var stack = (net.minecraft.item.ItemStack)
                            entry.getClass().getMethod("getItem").invoke(entry);
                    if (stack != null) {
                        var block = Block.getBlockFromItem(stack.getItem());
                        if (block != null && block != net.minecraft.init.Blocks.air) {
                            var name = Block.blockRegistry.getNameForObject(block);
                            return new TileVisuals.Box(
                                    box.x(),
                                    box.y(),
                                    box.z(),
                                    box.maxX(),
                                    box.maxY(),
                                    box.maxZ(),
                                    name,
                                    stack.getItemDamage() & 15,
                                    box.rgb());
                        }
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                // Multipart is optional. Older saves also use the registry_name_meta convention.
            }
        }
        int split = id.lastIndexOf('_');
        if (split <= 0 || split + 1 >= id.length() || id.length() - split > 3) return box;
        int meta = 0;
        for (int i = split + 1; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c < '0' || c > '9') return box;
            meta = meta * 10 + c - '0';
        }
        String name = id.substring(0, split);
        if (meta > 15 || Block.blockRegistry.containsKey(id) || !Block.blockRegistry.containsKey(name)) return box;
        return new TileVisuals.Box(
                box.x(), box.y(), box.z(), box.maxX(), box.maxY(), box.maxZ(), name, meta, box.rgb());
    }
}
