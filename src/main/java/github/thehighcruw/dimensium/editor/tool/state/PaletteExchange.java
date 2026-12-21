/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.shared.util.BlockUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

final class PaletteExchange {

    private static final String HEADER = "Dimensium Palette 1";

    private PaletteExchange() {}

    static void write(Path file, PaletteRegistry.PaletteCategory cat) throws IOException {
        var lines = new ArrayList<String>();
        lines.add(HEADER);
        lines.add(cat.name);
        lines.add(cat.folder);
        lines.add(cat.tags);
        for (int i = 0; i < cat.blocks.size(); i++) {
            var stack = cat.blocks.get(i);
            String name = BlockUtils.getBlockRegistryName(stack);
            if (name == null) throw new IOException("Missing block name");
            lines.add(stack.getItemDamage() + "\t" + cat.weight(i) + "\t" + name);
        }
        Files.write(file, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
    }

    static PaletteRegistry.PaletteCategory read(Path file) throws IOException {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file) || Files.size(file) > 524288) return null;
        var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.size() < 5 || lines.size() > 4100 || !HEADER.equals(lines.get(0))) return null;
        var cat = new PaletteRegistry.PaletteCategory(lines.get(1).trim());
        cat.folder = lines.get(2).trim();
        cat.tags = lines.get(3).trim();
        if (cat.name.isEmpty() || cat.name.length() > 255 || cat.folder.length() > 255 || cat.tags.length() > 1024)
            return null;
        for (int i = 4; i < lines.size(); i++) {
            String[] parts = lines.get(i).split("\t", 3);
            if (parts.length != 3) return null;
            int meta = Integer.parseInt(parts[0]), weight = Integer.parseInt(parts[1]);
            if (meta < 0 || meta > 65535 || weight < 1 || weight > 100 || !parts[2].contains(":")) return null;
            Block block = (Block) Block.blockRegistry.getObject(parts[2]);
            if (block == null || block == Blocks.air || Item.getItemFromBlock(block) == null) return null;
            cat.add(new ItemStack(block, 1, meta), weight);
        }
        return cat;
    }
}
