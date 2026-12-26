/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NBTTagCompound;

/** A bound spatial cell or paired quantum singularity must have exactly one destination per source. */
final class DeviceTransfers {

    @Desugar
    private record Binding(String device, NBTTagCompound item) {}

    @Desugar
    private record Channel(String name, String owner, int group, Vec3DInt offset) {}

    @Desugar
    private record Bus(int handle, Channel channel, NBTTagCompound copy) {}

    private final Map<Binding, Integer> balance = new HashMap<>();
    private final Map<Binding, Vec3DInt> locations = new HashMap<>();
    private final List<Bus> buses = new ArrayList<>();
    private final java.util.Set<Integer> moving = new java.util.HashSet<>();

    void device(String type, NBTTagCompound data, Vec3DInt pos, boolean before) {
        if (!GridSnapshot.QUANTUM.equals(type) && !GridSnapshot.PORT.equals(type) && !GridSnapshot.SPATIAL.equals(type))
            return;
        if (data.hasKey("inv") && !data.hasKey("inv", 10))
            throw new IllegalArgumentException("Unrecognized AE2 inventory");
        var inv = data.getCompoundTag("inv");
        for (Object name : inv.func_150296_c()) {
            String key = name.toString();
            if (!inv.hasKey(key, 10)) throw new IllegalArgumentException("Invalid AE2 inventory slot");
            var item = inv.getCompoundTag(key);
            if (item.hasNoTags()) continue;
            if (!GridSnapshot.QUANTUM.equals(type) && item.getCompoundTag("tag").getInteger("StorageDim") == 0)
                continue;
            var binding = new Binding(type, item);
            balance.merge(binding, before ? -1 : 1, Integer::sum);
            locations.put(binding, pos);
        }
    }

    void source(int handle) {
        moving.add(handle);
    }

    void bus(int handle, int group, Vec3DInt from, Vec3DInt to, TileTransform transform, NBTTagCompound data) {
        if (handle < 0 || data.getString("channel").isEmpty()) return;
        int[] p = transform.map(new int[] {from.x(), from.y(), from.z()}, 0);
        Vec3DInt offset = group > 0 ? Vec3DInt.ZERO : to.minus(Vec3DInt.from(p[0], p[1], p[2]));
        String owner = data.getBoolean("private") ? data.getString("mOwnerUuid") : "";
        buses.add(new Bus(handle, new Channel(data.getString("channel"), owner, group, offset), data));
    }

    Vec3DInt finish() {
        for (var e : balance.entrySet()) if (e.getValue() != 0) return locations.get(e.getKey());
        Map<Channel, String> fresh = new HashMap<>();
        for (var bus : buses) {
            if (moving.remove(bus.handle)) continue;
            // Keep a group of copied busses together without joining the original shared inventory.
            bus.copy.setString(
                    "channel",
                    fresh.computeIfAbsent(
                            bus.channel,
                            k -> "di-" + UUID.randomUUID().toString().substring(0, 12)));
        }
        return null;
    }
}
