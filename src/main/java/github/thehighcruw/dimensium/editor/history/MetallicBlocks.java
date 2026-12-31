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
