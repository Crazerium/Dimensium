/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.editor.tool.state.PaletteExchange;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Persisted MRU list of picked blocks. */
@SideOnly(Side.CLIENT)
public class RecentBlockHistory {

    public static final int MAX = 20;

    private static final LinkedList<ItemStack> history = new LinkedList<>();
    private static boolean loaded = false;

    public static void add(ItemStack stack) {
        ensureLoaded();
        // remove earlier occurrence of same block+meta
        history.removeIf(s -> s.getItem() == stack.getItem()
                && s.getItemDamage() == stack.getItemDamage()
                && ItemStack.areItemStackTagsEqual(s, stack));
        history.addFirst(stack.copy());
        if (history.size() > MAX) history.removeLast();
        save();
    }

    public static List<ItemStack> get() {
        ensureLoaded();
        return Collections.unmodifiableList(history);
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    private static void ensureLoaded() {
        if (!loaded) {
            load();
            loaded = true;
        }
    }

    private static File saveFile() {
        return EditorFiles.path("internals/recent_blocks.txt", "dimensium_recent_blocks.txt");
    }

    // Keep the old registry:meta prefix. Existing files load without a migration.
    static final int MAX_BYTES = 64 * 1024 * 1024;

    static String encode(ItemStack stack) throws IOException {
        String name = BlockUtils.getBlockRegistryName(stack);
        if (name == null) return null;
        String suffix = stack.hasTagCompound() ? "\t" + PaletteExchange.encodeTag(stack.getTagCompound()) : "";
        return name + ":" + stack.getItemDamage() + suffix;
    }

    static ItemStack decode(String line) throws IOException {
        int tab = line.indexOf('\t');
        String prefix = tab < 0 ? line : line.substring(0, tab);
        int sep = prefix.lastIndexOf(':');
        if (sep < 1) return null;
        int meta = Integer.parseInt(prefix.substring(sep + 1));
        if (meta < 0 || meta > 65535) return null;
        Block block = (Block) Block.blockRegistry.getObject(prefix.substring(0, sep));
        if (block == null || block == Blocks.air || Item.getItemFromBlock(block) == null) return null;
        var stack = new ItemStack(block, 1, meta);
        if (tab >= 0) stack.setTagCompound(PaletteExchange.decodeTag(line.substring(tab + 1)));
        return stack;
    }

    private static void save() {
        var target = saveFile().toPath();
        var temp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (var out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                int remaining = MAX_BYTES;
                for (var stack : history) {
                    String line = encode(stack);
                    if (line == null) continue;
                    remaining -= line.getBytes(StandardCharsets.UTF_8).length + 1;
                    if (remaining < 0) break;
                    out.write(line);
                    out.write('\n');
                }
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException error) {
            github.thehighcruw.dimensium.Dimensium.logger.warn("Could not save recent blocks", error);
        }
    }

    private static void load() {
        history.clear();
        File f = saveFile();
        if (!f.exists() || f.length() > MAX_BYTES) return;
        try (var reader = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while (history.size() < MAX && (line = reader.readLine()) != null) {
                try {
                    ItemStack stack = decode(line.trim());
                    if (stack != null) history.addLast(stack);
                } catch (IOException | RuntimeException invalid) {
                    // Skip a broken entry without dropping the remaining recent blocks.
                }
            }
        } catch (IOException error) {
            github.thehighcruw.dimensium.Dimensium.logger.warn("Could not load recent blocks", error);
        }
    }
}
