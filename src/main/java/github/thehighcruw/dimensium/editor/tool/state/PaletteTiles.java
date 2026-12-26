/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.network.PacketTileCapture;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.MovingObjectPosition;

/** Palette entries keep a sealed single-block snapshot. Normal inventory items never carry the editor archive. */
@SideOnly(Side.CLIENT)
public final class PaletteTiles {

    private static final String KEY = "DimensiumTile";
    // Painter may ask for the same large snapshot once per output block.
    private static final Map<byte[], int[]> materials = new java.util.WeakHashMap<>();
    private static final Map<byte[], Integer> handles = new java.util.WeakHashMap<>();
    private static final Map<ByteBuffer, Integer> loaded = new LinkedHashMap<>();
    private static final PacketTileArchive.Receiver receiver = new PacketTileArchive.Receiver();
    // Never put tile archives in Minecraft inventory packets. Attach the editor material to
    // the local stack identity while it survives. A replacement from the server ends the link.
    private static final Map<ItemStack, ItemStack> inventory = new java.util.WeakHashMap<>();
    private static int pending;
    private static Consumer<ItemStack> receive;
    private static ItemStack picked;

    private PaletteTiles() {}

    public static synchronized void reset() {
        pending = 0;
        receive = null;
        picked = null;
        loaded.clear();
        materials.clear();
        inventory.clear();
        handles.clear();
    }

    public static void pick(MovingObjectPosition hit, Consumer<ItemStack> callback) {
        var world = Minecraft.getMinecraft().theWorld;
        ItemStack stack = WorldUtils.blockStackFromMop(world, hit);
        pending = 0;
        receive = null;
        picked = null;
        if (stack == null) {
            callback.accept(null);
            return;
        }
        Block block = world.getBlock(hit.blockX, hit.blockY, hit.blockZ);
        int meta = world.getBlockMetadata(hit.blockX, hit.blockY, hit.blockZ);
        if (!block.hasTileEntity(meta)
                || (!DimensiumConfig.trustedTileNbt
                        && !TileSnapshots.supported(world.getTileEntity(hit.blockX, hit.blockY, hit.blockZ)))) {
            callback.accept(stack);
            return;
        }
        var packet = new PacketTileCapture();
        pending = packet.add(Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ));
        picked = stack;
        receive = callback;
        packet.send(true);
    }

    public static boolean accept(int key, PacketTileArchive packet) {
        if (pending == 0 || key != pending) return false;
        byte[] archive = receiver.receive(packet);
        if (archive == null) return true;
        var stack = picked;
        var callback = receive;
        picked = null;
        receive = null;
        pending = 0;
        if (archive.length == 0 || archive.length > TileArchive.PALETTE_BYTES) {
            StatusBar.INSTANCE.showMessage("dimensium.work.tile_archive");
            callback.accept(TileMaterial.shape(Block.getBlockFromItem(stack.getItem())) ? stack : null);
            return true;
        }
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound().setByteArray(KEY, archive);
        remember(archive, key);
        callback.accept(stack);
        return true;
    }

    public static byte[] archive(ItemStack stack) {
        return stack.getTagCompound().getByteArray(KEY);
    }

    public static boolean has(ItemStack stack) {
        return stack != null && stack.hasTagCompound() && stack.getTagCompound().hasKey(KEY, 7);
    }

    private static synchronized void remember(byte[] archive, int handle) {
        long bytes = archive.length;
        for (var entry : loaded.keySet()) bytes += entry.remaining();
        var it = loaded.keySet().iterator();
        while ((loaded.size() >= 256 || bytes > TileArchive.MAX_BYTES) && it.hasNext()) {
            handles.clear();
            bytes -= it.next().remaining();
            it.remove();
        }
        handles.put(archive, handle);
        loaded.put(ByteBuffer.wrap(archive), handle);
        TileVisuals.INSTANCE.load(handle, 1, archive);
    }

    // Machine item damage often encodes a subtype instead of the placed block metadata.
    public static synchronized int[] operation(Vec3DInt pos, ItemStack stack) {
        byte[] archive = archive(stack);
        int[] material = materials.get(archive);
        if (material == null) {
            if (archive.length > TileArchive.PALETTE_BYTES) return null;
            try {
                var entry = TileVisuals.entries(archive, 1).getCompoundTagAt(0);
                Block block = Block.getBlockFromName(entry.getString("block"));
                int meta = entry.getInteger("meta");
                if (block == null || block == net.minecraft.init.Blocks.air || meta < 0 || meta > 15) return null;
                material = new int[] {Block.getIdFromBlock(block), meta};
                materials.put(archive, material);
            } catch (java.io.IOException | RuntimeException invalid) {
                return null;
            }
        }
        return new int[] {pos.x(), pos.y(), pos.z(), material[0], material[1], handle(stack)};
    }

    public static synchronized int handle(ItemStack stack) {
        byte[] archive = stack.getTagCompound().getByteArray(KEY);
        if (archive.length == 0 || archive.length > TileArchive.PALETTE_BYTES) return 0;
        Integer cached = handles.get(archive);
        if (cached != null) return cached;
        cached = loaded.get(ByteBuffer.wrap(archive));
        if (cached != null) {
            handles.put(archive, cached);
            return cached;
        }
        int handle = PacketTileCapture.reserve(1);
        PacketTileArchive.upload(handle, 1, archive);
        remember(archive, handle);
        return handle;
    }

    public static ItemStack fromInventory(ItemStack stack) {
        if (stack == null) return null;
        var item = inventory.get(stack);
        if (item == null) return stack;
        if (item.getItem() != stack.getItem() || item.getItemDamage() != stack.getItemDamage()) {
            inventory.remove(stack);
            return stack;
        }
        return item;
    }

    public static void link(ItemStack stack, ItemStack original) {
        if (stack != null && has(original)) inventory.put(stack, original);
    }

    public static void strip(ItemStack stack) {
        if (!has(stack)) return;
        var tag = stack.getTagCompound();
        tag.removeTag(KEY);
        if (tag.hasNoTags()) stack.setTagCompound(null);
    }
}
