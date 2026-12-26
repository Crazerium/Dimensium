/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** Per-operation comparison only. Placement still requires a server-validated handle. */
@SideOnly(Side.CLIENT)
public final class MaterialMatcher {

    private final Map<ItemStack, NBTTagCompound> samples = new IdentityHashMap<>();

    private static NBTTagCompound sample(ItemStack source) {
        try {
            return TileVisuals.entries(PaletteTiles.archive(source), 1).getCompoundTagAt(0);
        } catch (IOException | RuntimeException invalid) {
            return new NBTTagCompound();
        }
    }

    public int metadata(ItemStack source) {
        return PaletteTiles.has(source)
                ? samples.computeIfAbsent(source, MaterialMatcher::sample).getInteger("meta")
                : source.getItemDamage();
    }

    public boolean matches(ItemStack source, World world, Vec3DInt pos) {
        if (!source.hasTagCompound()) return true;
        var block = Block.getBlockFromItem(source.getItem());
        if (!PaletteTiles.has(source) && !TileMaterial.shape(block)) return true;
        var tile = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (tile == null) return false;
        try {
            if (!PaletteTiles.has(source)) {
                var tag = new NBTTagCompound();
                tile.getClass()
                        .getMethod("writeToItemStackNBT", NBTTagCompound.class)
                        .invoke(tile, tag);
                return tag.equals(source.getTagCompound());
            }
            var expected = samples.computeIfAbsent(source, MaterialMatcher::sample);
            if (!expected.hasKey("data", 10)
                    || !expected.getString("block").equals(Block.blockRegistry.getNameForObject(block))) return false;
            NBTTagCompound actual;
            String type = expected.getString("type");
            if (type.startsWith(MachineSnapshot.PREFIX)) {
                String descriptor = type.substring(MachineSnapshot.PREFIX.length());
                if (!MachineSnapshot.matches(descriptor, GridSnapshot.tileClass(tile.getClass()))) return false;
                var full = new NBTTagCompound();
                tile.writeToNBT(full);
                actual = MachineSnapshot.capture(full, descriptor, world.provider.dimensionId, false);
            } else if (type.startsWith(TrustedTile.PREFIX)) {
                var complete = new NBTTagCompound();
                tile.writeToNBT(complete);
                actual = TrustedTile.payload(complete, true);
            } else actual = TileSnapshots.extract(tile, false);
            var original = expected.getCompoundTag("data");
            return actual != null
                    && (original.equals(actual) || MachineSnapshot.onlyRuntimeChanged(type, original, actual));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }
}
