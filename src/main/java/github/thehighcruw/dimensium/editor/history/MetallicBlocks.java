/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.ExportNames;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

/** Registry names survive changes in numeric block IDs between packs. */
public final class MetallicBlocks {

    private MetallicBlocks() {}

    public static Set<String> entries() {
        var result = new LinkedHashSet<String>();
        for (String token : DimensiumConfig.metallicBlocks.split(",")) {
            if (!token.trim().isEmpty()) result.add(token.trim());
        }
        return result;
    }

    // Optional GT classes are identified once per concrete block class, without loading GT on vanilla clients.
    private static final ClassValue<Boolean> COILS = new ClassValue<Boolean>() {

        @Override
        protected Boolean computeValue(Class<?> type) {
            if (type.getName().equals("gregtech.api.interfaces.IHeatingCoil")
                    || type.getName().equals("gregtech.common.blocks.BlockCyclotronCoils")) return true;
            for (var contract : type.getInterfaces()) if (get(contract)) return true;
            var parent = type.getSuperclass();
            return parent != null && get(parent);
        }
    };

    static boolean coil(Block block) {
        return COILS.get(block.getClass());
    }

    static boolean coilId(String id) {
        return id.endsWith("coil")
                || id.endsWith("coils")
                || id.contains("heatingcoil")
                || id.equals("gregtech:gt.blockcasings5");
    }

    static boolean preset(String id, int meta) {
        id = id.toLowerCase(java.util.Locale.ROOT);
        if (id.equals("chisel:laboratory")) return meta == 11 || meta == 12;
        if (id.startsWith("chisel:")) {
            String key = id.substring(7).replace("_", "");
            return switch (key) {
                case "technical",
                        "technical3",
                        "industrial",
                        "industrialtechnical",
                        "technicalblock",
                        "aluminiumblock",
                        "brassblock",
                        "zincblock",
                        "chromeblock",
                        "hexlargeplating",
                        "hexplating",
                        "futura",
                        "sheetmetal",
                        "factory",
                        "ironbars",
                        "iron2",
                        "gold2",
                        "aluminumblock",
                        "bronzeblock",
                        "copperblock",
                        "diamondblock",
                        "emeraldblock",
                        "goldblock",
                        "ironblock",
                        "leadblock",
                        "silverblock",
                        "steelblock",
                        "tinblock",
                        "uraniumblock",
                        "cobaltblock",
                        "invarblock",
                        "electrumblock",
                        "nickelblock",
                        "platinumblock",
                        "castironblock",
                        "stainlesssteelblock",
                        "titaniumblock",
                        "tungstensteelblock",
                        "rppblock" -> true;
                default -> key.contains("bars") || key.contains("steel") || key.startsWith("iron");
            };
        }
        return id.equals("minecraft:gold_block")
                || id.equals("minecraft:diamond_block")
                || id.equals("minecraft:emerald_block")
                || id.equals("minecraft:iron_block")
                || id.equals("minecraft:iron_bars")
                || id.startsWith("opencomputers:")
                || id.startsWith("opensecurity:")
                || id.startsWith("gregtech:gt.blockcasings")
                || id.startsWith("gregtech:gt.blockframes")
                || (id.startsWith("miscutils:")
                                || id.startsWith("tectech:")
                                || id.startsWith("bartworks:")
                                || id.startsWith("gregtech:"))
                        && (id.contains("casing") || id.contains("framebox") || id.contains("heating_coil"))
                || id.contains("catwalk")
                || coilId(id);
    }

    public static void addPresets(Set<String> entries) {
        for (Object value : Block.blockRegistry) {
            if (!(value instanceof Block block)) continue;
            String id = Block.blockRegistry.getNameForObject(block);
            if (id == null) continue;
            boolean all = coil(block)
                    || preset(id, 0)
                    || block.getClass().getName().equals("gregtech.common.blocks.BlockFrameBox");
            if (!all && !id.equalsIgnoreCase("chisel:laboratory")) continue;
            var item = net.minecraft.item.Item.getItemFromBlock(block);
            if (item == null) continue;
            var variants = new java.util.ArrayList<ItemStack>();
            try {
                block.getSubBlocks(item, block.getCreativeTabToDisplayOn(), variants);
            } catch (RuntimeException | LinkageError unavailable) {
                // Keep base metadata for blocks that depend on a missing creative tab.
            }
            if (id.equalsIgnoreCase("chisel:laboratory")) {
                entries.add(id + ":11");
                entries.add(id + ":12");
            }
            if (variants.isEmpty() && all) entries.add(id + ":0");
            for (var stack : variants)
                if (stack != null && (all || preset(id, stack.getItemDamage()))) add(entries, stack);
        }
    }

    public static void add(Set<String> entries, ItemStack stack) {
        if (stack == null) return;
        Block block = Block.getBlockFromItem(stack.getItem());
        if (Block.getIdFromBlock(block) > 0)
            entries.add(Block.blockRegistry.getNameForObject(block) + ":" + stack.getItemDamage());
    }

    public static String export(Set<String> entries) throws IOException {
        Path root = Files.createDirectories(
                Minecraft.getMinecraft().mcDataDir.toPath().resolve("dimensium/exports"));
        Path temp = Files.createTempFile(root, "export2obj-", ".part");
        try {
            Files.write(temp, entries, StandardCharsets.UTF_8);
            Path target = ExportNames.publish(temp, "export2obj", ".txt");
            EditorFiles.exported(root);
            return target.getFileName().toString();
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
