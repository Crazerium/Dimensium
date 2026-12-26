/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import com.google.common.hash.Hashing;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

/** The stack carries only an opaque reference. Signed tile data stays in this player's local archive. */
final class InventoryMaterial {

    private static final String LINK = "DimensiumMaterial";
    private static final int LIMIT = TileArchive.PALETTE_BYTES + 1024 * 1024;

    private InventoryMaterial() {}

    private static Path directory() throws IOException {
        var mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) throw new IOException("Missing world");
        String world;
        if (mc.isSingleplayer()) world = "sp/" + mc.getIntegratedServer().getFolderName();
        else {
            var server = mc.func_147104_D();
            if (server == null || server.serverIP == null) throw new IOException("Missing server");
            world = "mp/" + server.serverIP;
        }
        String id = Hashing.sha256().hashString(world, StandardCharsets.UTF_8).toString();
        return mc.mcDataDir
                .toPath()
                .resolve("dimensium/internals/materials")
                .resolve(mc.thePlayer.getUniqueID().toString())
                .resolve(id);
    }

    private static String name(ItemStack stack) {
        return Item.itemRegistry.getNameForObject(stack.getItem());
    }

    static void attach(ItemStack stack, byte[] archive) throws IOException {
        String key = save(directory(), name(stack), stack.getItemDamage(), stack.getTagCompound(), archive);
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound().setString(LINK, key);
    }

    static ItemStack resolve(ItemStack stack) {
        if (!stack.hasTagCompound() || !stack.getTagCompound().hasKey(LINK, 8)) return stack;
        var copy = stack.copy();
        var tag = copy.getTagCompound();
        String key = tag.getString(LINK);
        tag.removeTag(LINK);
        if (tag.hasNoTags()) copy.setTagCompound(null);
        try {
            byte[] data = load(directory(), key, name(copy), copy.getItemDamage(), copy.getTagCompound());
            if (data != null) PaletteTiles.bind(copy, data);
        } catch (IOException | RuntimeException e) {
            // Moving a stack to a different world or removing a local file must not lose the ordinary item.
            org.apache.logging.log4j.LogManager.getLogger("Dimensium/Palettes")
                    .debug("Unavailable palette material", e);
        }
        return copy;
    }

    static String save(Path dir, String item, int damage, NBTTagCompound nativeTag, byte[] data) throws IOException {
        if (item == null || data.length == 0 || data.length > TileArchive.PALETTE_BYTES)
            throw new IOException("Invalid material");
        var entry = new NBTTagCompound();
        entry.setString("item", item);
        entry.setInteger("damage", damage);
        if (nativeTag != null && !nativeTag.hasNoTags()) entry.setTag("tag", nativeTag);
        entry.setByteArray("archive", data);
        var out = new java.io.ByteArrayOutputStream();
        try (var stream = new DataOutputStream(out)) {
            CompressedStreamTools.write(entry, stream);
        }
        if (out.size() > LIMIT) throw new IOException("Inventory material too large");
        byte[] bytes = out.toByteArray();
        String key = Hashing.sha256().hashBytes(bytes).toString();
        Files.createDirectories(dir);
        Path path = dir.resolve(key + ".dat");
        Path temp = Files.createTempFile(dir, "save-", ".tmp");
        try {
            Files.write(temp, bytes);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        return key;
    }

    static byte[] load(Path dir, String key, String item, int damage, NBTTagCompound nativeTag) throws IOException {
        if (!key.matches("[0-9a-f]{64}")) return null;
        Path path = dir.resolve(key + ".dat");
        if (!Files.isRegularFile(path) || Files.isSymbolicLink(path) || Files.size(path) > LIMIT) return null;
        byte[] bytes = Files.readAllBytes(path);
        if (!Hashing.sha256().hashBytes(bytes).toString().equals(key)) return null;
        try (var stream = new DataInputStream(new java.io.ByteArrayInputStream(bytes))) {
            var entry = CompressedStreamTools.func_152456_a(stream, new NBTSizeTracker(4L * LIMIT));
            if (!entry.getString("item").equals(item)
                    || entry.getInteger("damage") != damage
                    || !entry.getCompoundTag("tag").equals(nativeTag == null ? new NBTTagCompound() : nativeTag))
                return null;
            byte[] data = entry.getByteArray("archive");
            return data.length == 0 || data.length > TileArchive.PALETTE_BYTES ? null : data;
        }
    }
}
