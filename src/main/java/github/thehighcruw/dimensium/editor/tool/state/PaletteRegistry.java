/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

@SideOnly(Side.CLIENT)
public class PaletteRegistry {

    public static final PaletteRegistry INSTANCE = new PaletteRegistry();

    private final List<PaletteCategory> categories = new ArrayList<>();

    public static class PaletteCategory {

        private String fileId = java.util.UUID.randomUUID().toString();
        public String name;
        public String folder = "";
        public String tags = "";
        public final List<ItemStack> blocks = new ArrayList<>();
        private final List<Integer> weights = new ArrayList<>();

        public int weight(int i) {
            return i < weights.size() ? weights.get(i) : 50;
        }

        public void add(ItemStack stack, int weight) {
            blocks.add(stack.copy());
            weights.add(Math.max(1, Math.min(100, weight)));
        }

        public void replaceContents(PaletteCategory other) {
            if (other == this) return;
            blocks.clear();
            weights.clear();
            for (int i = 0; i < other.blocks.size(); i++) add(other.blocks.get(i), other.weight(i));
        }

        private void remove(int i) {
            blocks.remove(i);
            weights.remove(i);
        }

        public void applyTo(PaletteState target) {
            target.palette.clear();
            target.paletteWeights.clear();
            for (int i = 0; i < blocks.size(); i++) {
                target.palette.add(blocks.get(i).copy());
                target.setWeight(i, weight(i));
            }
        }

        public PaletteCategory(String name) {
            this.name = name;
        }
    }

    private PaletteRegistry() {}

    public List<PaletteCategory> getCategories() {
        return Collections.unmodifiableList(categories);
    }

    public boolean storePalette(String name, PaletteState source) {
        PaletteCategory category = new PaletteCategory(name);
        for (int i = 0; i < source.palette.size(); i++) {
            ItemStack stack = source.palette.get(i);
            if (stack == null || BlockUtils.getBlockRegistryName(stack) == null) return false;
            category.add(stack, source.getWeight(i));
        }
        if (category.blocks.isEmpty()) return false;
        categories.add(category);
        if (writeFile()) return true;
        categories.remove(category);
        return false;
    }

    public void addCategory(String name) {
        for (var item : categories) if (item.blocks.isEmpty()) return;
        categories.add(new PaletteCategory(name));
        save();
    }

    public void removeCategory(int index) {
        if (index < 0 || index >= categories.size()) return;
        categories.remove(index);
        save();
    }

    public void renameCategory(int index, String name) {
        if (index < 0 || index >= categories.size()) return;
        categories.get(index).name = name;
        save();
    }

    public void moveUp(int index) {
        if (index <= 0 || index >= categories.size()) return;
        Collections.swap(categories, index, index - 1);
        save();
    }

    public void moveDown(int index) {
        if (index < 0 || index >= categories.size() - 1) return;
        Collections.swap(categories, index, index + 1);
        save();
    }

    public void addBlock(int categoryIndex, ItemStack stack) {
        if (categoryIndex < 0 || categoryIndex >= categories.size()) return;
        if (stack == null) return;
        PaletteCategory category = categories.get(categoryIndex);
        for (int i = category.blocks.size() - 1; i >= 0; i--) {
            ItemStack s = category.blocks.get(i);
            if (s.getItem() == stack.getItem()
                    && s.getItemDamage() == stack.getItemDamage()
                    && ItemStack.areItemStackTagsEqual(s, stack)) category.remove(i);
        }
        category.add(stack, 50);
        save();
    }

    public void removeBlock(int categoryIndex, int blockIndex) {
        List<ItemStack> blocks = blockListAt(categoryIndex, blockIndex);
        if (blocks == null) return;
        categories.get(categoryIndex).remove(blockIndex);
        save();
    }

    public void replaceBlock(int categoryIndex, int blockIndex, ItemStack stack) {
        List<ItemStack> blocks = blockListAt(categoryIndex, blockIndex);
        if (blocks == null) return;
        if (stack == null) return;
        blocks.set(blockIndex, stack.copy());
        save();
    }

    private List<ItemStack> blockListAt(int categoryIndex, int blockIndex) {
        if (categoryIndex < 0 || categoryIndex >= categories.size()) return null;
        List<ItemStack> blocks = categories.get(categoryIndex).blocks;
        if (blockIndex < 0 || blockIndex >= blocks.size()) return null;
        return blocks;
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    public boolean update(PaletteCategory cat, String name, String folder, String tags) {
        if (!categories.contains(cat) || name.isEmpty()) return false;
        for (var other : categories) if (other != cat && name.equalsIgnoreCase(other.name)) return false;
        String oldName = cat.name, oldFolder = cat.folder, oldTags = cat.tags;
        cat.name = name;
        cat.folder = folder;
        cat.tags = tags;
        if (writeFile()) return true;
        cat.name = oldName;
        cat.folder = oldFolder;
        cat.tags = oldTags;
        return false;
    }

    private final List<PaletteCategory> recent = new ArrayList<>();

    public void used(PaletteCategory item) {
        recent.remove(item);
        recent.add(0, item);
        while (recent.size() > Math.max(1, DimensiumConfig.paletteHistory)) recent.remove(recent.size() - 1);
    }

    public List<PaletteCategory> recent() {
        recent.retainAll(categories);
        return new ArrayList<>(recent.subList(0, Math.min(recent.size(), Math.max(1, DimensiumConfig.paletteHistory))));
    }

    public int transfer(boolean importing, java.util.Collection<PaletteCategory> selected) {
        var dir = saveFile().toPath().getParent().resolve(importing ? "import" : "export");
        int count = 0;
        try {
            java.nio.file.Files.createDirectories(dir);
            if (importing) {
                try (var files = java.nio.file.Files.newDirectoryStream(dir, "*.palette")) {
                    for (var path : files) {
                        if (count >= 256) break;
                        try {
                            var cat = PaletteExchange.read(path);
                            if (cat == null || categories.stream().anyMatch(old -> old.name.equalsIgnoreCase(cat.name)))
                                continue;
                            categories.add(cat);
                            count++;
                        } catch (IOException | RuntimeException error) {
                            Dimensium.logger.warn("Skipped palette {}", path, error);
                        }
                    }
                } finally {
                    if (count > 0 && !writeFile()) {
                        categories
                                .subList(categories.size() - count, categories.size())
                                .clear();
                        count = 0;
                    }
                }
            } else {
                long time = System.currentTimeMillis();
                for (var cat : selected) {
                    if (cat.blocks.isEmpty()) continue;
                    PaletteExchange.write(dir.resolve("palette-" + time + "-" + count + ".palette"), cat);
                    count++;
                }
                if (count > 0) EditorFiles.exported(dir);
            }
        } catch (IOException | RuntimeException error) {
            Dimensium.logger.warn("Palette transfer failed", error);
        }
        return count;
    }

    private File saveFile() {
        return EditorFiles.path("palettes/library.dat", "dimensium_palette.dat");
    }

    public void save() {
        writeFile();
    }

    private boolean writeFile() {
        List<NBTTagCompound> catList = new ArrayList<>();
        for (PaletteCategory cat : categories) {
            NBTTagCompound catTag = new NBTTagCompound();
            catTag.setString("id", cat.fileId);
            catTag.setString("name", cat.name);
            catTag.setString("folder", cat.folder);
            catTag.setString("tags", cat.tags);
            NBTTagList blockList = new NBTTagList();
            for (int i = 0; i < cat.blocks.size(); i++) {
                ItemStack s = cat.blocks.get(i);
                String blockName = BlockUtils.getBlockRegistryName(s);
                if (blockName == null) continue;
                NBTTagCompound blockTag = new NBTTagCompound();
                blockTag.setString("block", blockName);
                blockTag.setInteger("meta", s.getItemDamage());
                blockTag.setInteger("weight", cat.weight(i));
                if (s.hasTagCompound())
                    blockTag.setTag("itemTag", s.getTagCompound().copy());
                blockList.appendTag(blockTag);
            }
            catTag.setTag("blocks", blockList);
            catList.add(catTag);
        }
        try {
            PaletteFiles.save(saveFile().toPath().resolveSibling("saved"), catList);
            return true;
        } catch (IOException error) {
            github.thehighcruw.dimensium.Dimensium.logger.warn("Failed to save block palettes", error);
            return false;
        }
    }

    public void load() {
        categories.clear();
        recent.clear();
        File file = saveFile();
        var dir = file.toPath().resolveSibling("saved");
        List<NBTTagCompound> tags = new ArrayList<>();
        boolean legacy = !PaletteFiles.exists(dir);
        try {
            if (!legacy) tags = PaletteFiles.load(dir);
            else {
                if (!file.exists()) return;
                try (var input = new FileInputStream(file)) {
                    var old = CompressedStreamTools.readCompressed(input).getTagList("categories", 10);
                    for (int i = 0; i < old.tagCount(); i++) tags.add(old.getCompoundTagAt(i));
                }
            }
        } catch (RuntimeException | IOException error) {
            Dimensium.logger.warn("Failed to load palette library", error);
            return;
        }
        for (var catTag : tags) {
            try {
                PaletteCategory cat = new PaletteCategory(catTag.getString("name"));
                if (!legacy) cat.fileId = catTag.getString("id");
                cat.folder = catTag.getString("folder");
                cat.tags = catTag.getString("tags");
                NBTTagList blockList = catTag.getTagList("blocks", 10);
                for (int j = 0; j < blockList.tagCount(); j++) {
                    NBTTagCompound blockTag = blockList.getCompoundTagAt(j);
                    String blockName = blockTag.getString("block");
                    int meta = blockTag.getInteger("meta");
                    Block b = (Block) Block.blockRegistry.getObject(blockName);
                    if (b == null || b == Blocks.air) continue;
                    ItemStack stack = new ItemStack(b, 1, meta);
                    if (blockTag.hasKey("itemTag", 10)) stack.setTagCompound(blockTag.getCompoundTag("itemTag"));
                    cat.add(stack, blockTag.hasKey("weight") ? blockTag.getInteger("weight") : 50);
                }
                categories.add(cat);
            } catch (RuntimeException error) {
                Dimensium.logger.warn("Invalid palette {}", catTag.getString("name"), error);
            }
        }
        if (legacy && categories.size() == tags.size()) writeFile();
    }
}
