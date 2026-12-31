/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Base64;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

public final class PaletteExchange {

    static final int MAX_TAG = TileArchive.PALETTE_BYTES + 65536;
    private static final int MAX_FILE = 64 * 1024 * 1024;
    private static final String HEADER = "Dimensium Palette 1";

    private PaletteExchange() {}

    public static String encodeTag(NBTTagCompound tag) throws IOException {
        var bytes = new ByteArrayOutputStream();
        CompressedStreamTools.write(tag, new DataOutputStream(bytes));
        if (bytes.size() > MAX_TAG) throw new IOException("Palette item NBT too large");
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    public static NBTTagCompound decodeTag(String value) throws IOException {
        if (value.length() > ((MAX_TAG + 2) / 3) * 4) throw new IOException("Invalid palette NBT length");
        try {
            byte[] data = Base64.getDecoder().decode(value);
            if (data.length > MAX_TAG) throw new IOException("Invalid palette NBT length");
            try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
                return CompressedStreamTools.func_152456_a(in, new NBTSizeTracker(2L * MAX_TAG));
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid palette NBT", ex);
        }
    }

    static void write(Path file, PaletteRegistry.PaletteCategory cat) throws IOException {
        var lines = new ArrayList<String>();
        lines.add(HEADER);
        lines.add(cat.name);
        lines.add(cat.folder);
        lines.add(cat.tags);
        int remaining = MAX_FILE;
        for (int i = 0; i < cat.blocks.size(); i++) {
            var stack = cat.blocks.get(i);
            String name = BlockUtils.getBlockRegistryName(stack);
            if (name == null) throw new IOException("Missing block name");
            String extra = stack.hasTagCompound() ? "\t" + encodeTag(stack.getTagCompound()) : "";
            remaining -= extra.length();
            if (remaining < 0) throw new IOException("Palette exceeds 64 MiB");
            lines.add(stack.getItemDamage() + "\t" + cat.weight(i) + "\t" + name + extra);
        }
        byte[] content = (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8);
        if (content.length > MAX_FILE) throw new IOException("Palette exceeds 64 MiB");
        Files.write(file, content, StandardOpenOption.CREATE_NEW);
    }

    static PaletteRegistry.PaletteCategory read(Path file) throws IOException {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file) || Files.size(file) > MAX_FILE) return null;
        var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.size() < 5 || lines.size() > 4100 || !HEADER.equals(lines.get(0))) return null;
        var cat = new PaletteRegistry.PaletteCategory(lines.get(1).trim());
        cat.folder = lines.get(2).trim();
        cat.tags = lines.get(3).trim();
        if (cat.name.isEmpty() || cat.name.length() > 255 || cat.folder.length() > 255 || cat.tags.length() > 1024)
            return null;
        for (int i = 4; i < lines.size(); i++) {
            String[] parts = lines.get(i).split("\t", 4);
            if (parts.length < 3) return null;
            int meta = Integer.parseInt(parts[0]), weight = Integer.parseInt(parts[1]);
            if (meta < 0 || meta > 65535 || weight < 1 || weight > 100 || !parts[2].contains(":")) return null;
            Block block = (Block) Block.blockRegistry.getObject(parts[2]);
            if (block == null || block == Blocks.air || Item.getItemFromBlock(block) == null) return null;
            var stack = new ItemStack(block, 1, meta);
            if (parts.length == 4) stack.setTagCompound(decodeTag(parts[3]));
            cat.add(stack, weight);
        }
        return cat;
    }
}
