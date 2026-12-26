/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.pipeline;

import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

/** Pipeline files store the picked item's tag. Server handles are resolved only for an active session. */
public final class PipelineMaterial {

    private static final java.util.Map<int[], NBTTagCompound> decoded = new java.util.WeakHashMap<>();
    private static final int LIMIT = TileArchive.PALETTE_BYTES + 65536;

    private PipelineMaterial() {}

    public static int[] pick(ItemStack item) {
        int id = Block.getIdFromBlock(Block.getBlockFromItem(item.getItem()));
        if (!item.hasTagCompound()) return new int[] {id, item.getItemDamage()};
        try {
            return pack(id, item.getItemDamage(), CompressedStreamTools.compress(item.getTagCompound()));
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("Invalid pipeline material", e);
        }
    }

    static int[] pack(int id, int meta, byte[] tag) {
        if (tag.length == 0 || tag.length > LIMIT) throw new IllegalArgumentException("Invalid pipeline tag size");
        int[] entry = new int[3 + (tag.length + 3) / 4];
        entry[0] = id;
        entry[1] = meta;
        entry[2] = tag.length;
        for (int i = 0; i < tag.length; i++) entry[3 + (i >> 2)] |= (tag[i] & 255) << ((i & 3) * 8);
        return entry;
    }

    static byte[] bytes(int[] entry) {
        if (entry[2] < 1 || entry[2] > LIMIT || entry.length != 3 + (entry[2] + 3) / 4)
            throw new IllegalArgumentException("Invalid pipeline tag");
        byte[] tag = new byte[entry[2]];
        for (int i = 0; i < tag.length; i++) tag[i] = (byte) (entry[3 + (i >> 2)] >>> ((i & 3) * 8));
        return tag;
    }

    static int[] load(int id, int meta, String encoded) {
        if (encoded.length() > ((LIMIT + 2) / 3) * 4) throw new IllegalArgumentException("Invalid pipeline tag size");
        var entry = pack(id, meta, java.util.Base64.getDecoder().decode(encoded));
        tag(entry);
        return entry;
    }

    private static synchronized NBTTagCompound tag(int[] entry) {
        return decoded.computeIfAbsent(entry, row -> {
            try {
                return CompressedStreamTools.func_152457_a(bytes(row), new NBTSizeTracker(TileArchive.READ_BUDGET));
            } catch (java.io.IOException invalid) {
                throw new IllegalArgumentException("Invalid pipeline tag", invalid);
            }
        });
    }

    public static ItemStack stack(int[] entry) {
        var block = Block.getBlockById(entry[0]);
        if (block == null || net.minecraft.item.Item.getItemFromBlock(block) == null) return null;
        var item = new ItemStack(block, 1, entry[1]);
        if (entry.length > 2) item.setTagCompound(tag(entry));
        return item;
    }

    static int[] resolve(int[] entry) {
        return entry.length == 2 ? entry : TileMaterial.data(stack(entry));
    }
}
