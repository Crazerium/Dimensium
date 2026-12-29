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
            if (id.startsWith("pr_") && projectRed(out, p, id)) continue;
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

    private static TileVisuals.Box blockMaterial(Object entry, TileVisuals.Box box) {
        try {
            if (entry.getClass().getMethod("block").invoke(entry) instanceof Block b) {
                String name = Block.blockRegistry.getNameForObject(b);
                int meta = ((Number) entry.getClass().getMethod("meta").invoke(entry)).intValue();
                if (name != null && meta >= 0 && meta < 16)
                    return new TileVisuals.Box(
                            box.x(), box.y(), box.z(), box.maxX(), box.maxY(), box.maxZ(), name, meta, box.rgb());
            }
        } catch (ReflectiveOperationException | ClassCastException ignored) {
            // Custom materials can expose only an ItemStack.
        }
        return null;
    }

    private static int axis(int side) {
        return switch (side >> 1) {
            case 0 -> 1;
            case 1 -> 2;
            default -> 0;
        };
    }

    private static TileVisuals.Box cuboid(int[] min, int[] max, String material, int meta) {
        return new TileVisuals.Box(min[0], min[1], min[2], max[0], max[1], max[2], material, meta, -1);
    }

    // The support and the optical axis are independent for wall and ceiling mounts.
    static TileVisuals.Visual arc(String block, int mount, int facing) {
        if (mount < 0 || mount > 5 || facing < 0 || facing > 3) return null;
        int aim = LampFixture.aim(mount, facing);
        var parts = new ArrayList<TileVisuals.Box>();
        face(parts, mount, 2, 4, 4, 12, 12, "minecraft:iron_block");
        face(parts, mount, 6, 7, 7, 9, 9, "minecraft:stone");
        int[] min = {3, 3, 3}, max = {13, 13, 13};
        int support = axis(mount), lens = axis(aim);
        min[support] = (mount & 1) == 0 ? 6 : 3;
        max[support] = min[support] + 7;
        min[lens] = 5;
        max[lens] = 11;
        parts.add(cuboid(min, max, "minecraft:iron_block", 0));
        for (int a = 0; a < 3; a++)
            if (a != lens) {
                min[a]++;
                max[a]--;
            }
        min[lens] = (aim & 1) == 0 ? 4 : 11;
        max[lens] = min[lens] + 1;
        parts.add(cuboid(min, max, "minecraft:glowstone", 0));
        return new TileVisuals.Visual(block, parts, null, false, false, -1, mount * 4 + facing);
    }

    static boolean projectRed(List<TileVisuals.Box> out, NBTTagCompound part, String id) {
        boolean centre =
                switch (id) {
                    case "pr_fredwire", "pr_finsulated", "pr_fbundled", "pr_fpwrlow" -> true;
                    default -> false;
                };
        int side = part.hasKey("side", 1) ? part.getByte("side") : -1;
        if (!centre && (side < 0 || side > 5)) return false;
        if (id.equals("pr_fixture") || id.equals("pr_lantern") || id.startsWith("pr_cagelamp")) {
            face(out, side, 2, 3, 3, 13, 13, "minecraft:iron_block");
            boolean lit = part.getBoolean("inv") != part.getBoolean("pow");
            int[] min = {4, 4, 4}, max = {12, 12, 12};
            min[axis(side)] = (side & 1) == 0 ? 2 : 6;
            max[axis(side)] = min[axis(side)] + 8;
            out.add(cuboid(
                    min,
                    max,
                    lit ? "minecraft:stained_glass" : "minecraft:stained_hardened_clay",
                    part.getByte("meta") & 15));
            return true;
        }
        int radius =
                switch (id) {
                    case "pr_insulated", "pr_finsulated" -> 2;
                    case "pr_bundled", "pr_fbundled", "pr_pwrlow", "pr_fpwrlow" -> 3;
                    case "pr_redwire", "pr_fredwire" -> 2;
                    default -> 0;
                };
        if (radius == 0) return false;
        int[] min = {8 - radius, 8 - radius, 8 - radius}, max = {8 + radius, 8 + radius, 8 + radius};
        if (!centre) {
            int height = id.equals("pr_redwire") ? 1 : radius;
            min[axis(side)] = (side & 1) == 0 ? 0 : 16 - height;
            max[axis(side)] = min[axis(side)] + height;
        }
        int color = id.endsWith("insulated") ? part.getByte("colour") & 15 : id.endsWith("redwire") ? 14 : 7;
        String material = id.endsWith("redwire") ? "minecraft:redstone_block" : "minecraft:wool";
        if (centre && part.getBoolean("hasmat") && !part.getString("mat").isEmpty()) {
            material = part.getString("mat");
            color = 0;
        }
        int start = out.size();
        out.add(cuboid(min, max, material, color));
        int mask = part.getInteger("connMap");
        for (int i = 0; i < (centre ? 6 : 4); i++) {
            if (((mask >>> i) & (centre ? 0x1041 : 0x1111)) == 0) continue;
            int dir = centre ? i : ProjectRedParts.tangent(side, i), a = axis(dir);
            int[] from = min.clone(), to = max.clone();
            if ((dir & 1) == 0) {
                from[a] = 0;
                to[a] = min[a];
            } else {
                from[a] = max[a];
                to[a] = 16;
            }
            out.add(cuboid(from, to, material, color));
        }
        if (!centre || !part.getBoolean("hasmat")) {
            var b = out.get(start);
            var wire = new WirePreview(
                    id,
                    centre ? -1 : side,
                    mask,
                    part.getByte("colour"),
                    part.getInteger("signal") != 0,
                    out.size() - start);
            out.set(
                    start,
                    new TileVisuals.Box(
                            b.x(),
                            b.y(),
                            b.z(),
                            b.maxX(),
                            b.maxY(),
                            b.maxZ(),
                            b.material(),
                            b.meta(),
                            b.rgb(),
                            null,
                            wire));
        }
        return true;
    }

    private static TileVisuals.Box material(TileVisuals.Box box) {
        String id = box.material();
        if (!Block.blockRegistry.containsKey(id)) {
            try {
                var registry = Class.forName("codechicken.microblock.MicroMaterialRegistry$");
                var entry = registry.getMethod("getMaterial", String.class)
                        .invoke(registry.getField("MODULE$").get(null), id);
                if (entry != null) {
                    // Custom materials (notably ProjectRed lamp strips) can expose a different
                    // sprite and light value from their item or backing block.
                    if (!entry.getClass().getName().equals("codechicken.microblock.BlockMicroMaterial")) {
                        var custom = MicroMaterialIcons.lookup(id);
                        if (custom != null && custom.icon(0) != null) return box;
                    }
                    var direct = blockMaterial(entry, box);
                    if (direct != null) return direct;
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
