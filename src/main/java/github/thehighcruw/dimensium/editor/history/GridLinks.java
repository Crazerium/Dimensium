/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.nbt.NBTTagCompound;

/** Resolve only connections internal to the selected group. No world lookups or chunk loads. */
final class GridLinks {

    Vec3DInt failure;

    @com.github.bsideup.jabel.Desugar
    private record End(Vec3DInt from, Vec3DInt to, TileTransform transform, NBTTagCompound data) {

        Vec3DInt translation() {
            int[] p = transform.map(new int[] {from.x(), from.y(), from.z()}, 0);
            return to.minus(Vec3DInt.from(p[0], p[1], p[2]));
        }
    }

    private final Map<Long, List<End>> tunnels = new HashMap<>();
    private final Map<Vec3DInt, List<End>> radios = new HashMap<>();

    static boolean radio(String type) {
        return GridSnapshot.HUB.equals(type) || GridSnapshot.CONNECTOR.equals(type);
    }

    private static List<NBTTagCompound> targets(NBTTagCompound tag) {
        if (!tag.hasKey("connectedTargets", 10)) throw new IllegalArgumentException("Invalid wireless data");
        var list = tag.getCompoundTag("connectedTargets");
        int count = list.func_150296_c().size();
        var result = new ArrayList<NBTTagCompound>(count);
        for (int i = 0; i < count; i++) {
            var target = list.getCompoundTag("pos#" + i);
            if (!target.hasKey("dim", 3)) throw new IllegalArgumentException("Invalid wireless target");
            result.add(target);
        }
        return result;
    }

    static boolean sameTargets(NBTTagCompound expected, NBTTagCompound actual) {
        return new HashSet<>(targets(expected)).equals(new HashSet<>(targets(actual)));
    }

    static void relative(NBTTagCompound source, NBTTagCompound copy, int dimension) {
        var list = targets(copy);
        var origin = MachineLinks.read(source);
        for (var target : list) {
            if (target.getInteger("dim") != dimension)
                throw new IllegalArgumentException("Link leaves the selection dimension");
            MachineLinks.write(target, MachineLinks.read(target).minus(origin));
            target.setInteger("dim", 0);
        }
        // TileWirelessBase saves an unordered set. Keep guard comparisons stable.
        list.sort(java.util.Comparator.comparingInt((NBTTagCompound t) -> t.getInteger("x"))
                .thenComparingInt(t -> t.getInteger("y"))
                .thenComparingInt(t -> t.getInteger("z")));
        for (int i = 0; i < list.size(); i++)
            copy.getCompoundTag("connectedTargets").setTag("pos#" + i, list.get(i));
    }

    static void absolute(NBTTagCompound copy, Vec3DInt position, int dimension) {
        for (var target : targets(copy)) {
            MachineLinks.write(target, position.plus(MachineLinks.read(target)));
            target.setInteger("dim", dimension);
        }
    }

    void add(String type, Vec3DInt from, Vec3DInt to, TileTransform transform, NBTTagCompound copy) {
        if (radio(type)) radios.computeIfAbsent(from, k -> new ArrayList<>()).add(new End(from, to, transform, copy));
        if (!GridSnapshot.CABLE.equals(type)) return;
        for (int i = 0; i <= 6; i++) {
            var part = copy.getCompoundTag("extra:" + i);
            long freq = part.getLong("freq");
            if (freq != 0)
                tunnels.computeIfAbsent(freq, k -> new ArrayList<>()).add(new End(from, to, transform, part));
        }
    }

    private static End match(End source, List<End> choices) {
        if (choices == null || choices.isEmpty()) return null;
        if (choices.size() == 1) return choices.get(0);
        End found = null;
        var offset = source.translation();
        for (var target : choices)
            if (offset.equals(target.translation())) {
                if (found != null) return null;
                found = target;
            }
        return found;
    }

    private boolean tunnels(boolean apply) {
        Set<Long> used = new HashSet<>(tunnels.keySet());
        for (var group : tunnels.values()) {
            var inputs = new ArrayList<End>();
            var newIds = new java.util.IdentityHashMap<End, Long>();
            for (var end : group)
                if (!end.data.getBoolean("output")) {
                    inputs.add(end);
                    long id;
                    do {
                        id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
                    } while (!used.add(id));
                    newIds.put(end, id);
                }
            Set<End> unpaired = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            unpaired.addAll(inputs);
            for (var end : group)
                if (end.data.getBoolean("output")) {
                    var in = match(end, inputs);
                    if (in == null) {
                        failure = end.to;
                        return false;
                    }
                    unpaired.remove(in);
                    if (apply) end.data.setLong("freq", newIds.get(in));
                }
            if (!unpaired.isEmpty()) {
                failure = unpaired.iterator().next().to;
                return false;
            }
            if (apply) for (var in : inputs) in.data.setLong("freq", newIds.get(in));
        }
        return true;
    }

    boolean resolve(boolean apply) {
        if (!tunnels(apply)) return false;
        Map<Vec3DInt, Set<Vec3DInt>> edges = new HashMap<>();
        for (var group : radios.values())
            for (var end : group) {
                failure = end.to;
                var links = new HashSet<Vec3DInt>();
                if (edges.put(end.to, links) != null) return false;
                for (var link : targets(end.data)) {
                    var target = match(end, radios.get(end.from.plus(MachineLinks.read(link))));
                    if (target == null || end.to.equals(target.to) || !links.add(target.to)) return false;
                    if (apply) MachineLinks.write(link, target.to.minus(end.to));
                }
            }
        for (var entry : edges.entrySet()) {
            failure = entry.getKey();
            for (var peer : entry.getValue())
                if (!edges.containsKey(peer) || !edges.get(peer).contains(entry.getKey())) return false;
        }
        failure = null;
        return true;
    }
}
