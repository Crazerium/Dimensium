/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NBTTagCompound;

/**
 * A GT crafting input slave stores an absolute master coordinate. Persist its displacement
 * instead, then resolve against the actual placed master even after a rounded rotation.
 */
final class MachineLinks {

    Vec3DInt failure;

    static final String[] TARGET = {"mTargetX", "mTargetY", "mTargetZ", "mTargetD"};

    static void relativeTarget(NBTTagCompound original, NBTTagCompound copy, int dimension) {
        for (String key : TARGET)
            if (!original.hasKey(key, 3)) throw new IllegalArgumentException("Missing GT teleporter target");
        if (original.getInteger(TARGET[3]) != dimension)
            throw new IllegalArgumentException("Cross-dimensional GT target");
        Vec3DInt p = read(original);
        int[] from = {p.x(), p.y(), p.z()};
        for (int i = 0; i < 3; i++)
            copy.setInteger(TARGET[i], Math.subtractExact(original.getInteger(TARGET[i]), from[i]));
        copy.setInteger(TARGET[3], 0);
    }

    static void turnTarget(NBTTagCompound copy, TileTransform transform) {
        int[] point = {copy.getInteger(TARGET[0]), copy.getInteger(TARGET[1]), copy.getInteger(TARGET[2])};
        var rotated = transform.map(point, 0);
        for (int i = 0; i < 3; i++) copy.setInteger(TARGET[i], rotated[i]);
    }

    static void absoluteTarget(NBTTagCompound copy, Vec3DInt position, int dimension) {
        int[] base = {position.x(), position.y(), position.z()};
        for (int i = 0; i < 3; i++) copy.setInteger(TARGET[i], Math.addExact(base[i], copy.getInteger(TARGET[i])));
        copy.setInteger(TARGET[3], dimension);
    }

    final GridLinks grid = new GridLinks();
    private final Map<Vec3DInt, List<Vec3DInt>> masters = new HashMap<>();
    private final List<Slave> slaves = new ArrayList<>();

    @com.github.bsideup.jabel.Desugar
    private record Slave(Vec3DInt original, Vec3DInt placed, TileTransform transform, NBTTagCompound tag) {}

    static Vec3DInt read(NBTTagCompound tag) {
        if (!tag.hasKey("x", 99) || !tag.hasKey("y", 99) || !tag.hasKey("z", 99))
            throw new IllegalArgumentException("Missing coordinates");
        return Vec3DInt.from(tag.getInteger("x"), tag.getInteger("y"), tag.getInteger("z"));
    }

    static void write(NBTTagCompound tag, Vec3DInt p) {
        tag.setInteger("x", p.x());
        tag.setInteger("y", p.y());
        tag.setInteger("z", p.z());
    }

    static void relative(NBTTagCompound original, NBTTagCompound copy) {
        if (!copy.hasKey("master")) return;
        if (!copy.hasKey("master", 10)) throw new IllegalArgumentException("Malformed GT master");
        var master = copy.getCompoundTag("master");
        write(master, read(master).minus(read(original)));
    }

    static void restore(NBTTagCompound copy, Vec3DInt position) {
        if (!copy.hasKey("master", 10)) return;
        var master = copy.getCompoundTag("master");
        write(master, position.plus(read(master)));
    }

    void add(GregTechParts.Kind kind, Vec3DInt from, Vec3DInt to, TileTransform transform, NBTTagCompound copy) {
        if (kind == GregTechParts.Kind.MASTER)
            masters.computeIfAbsent(from, k -> new ArrayList<>()).add(to);
        if (kind == GregTechParts.Kind.SLAVE && copy.hasKey("master", 10))
            slaves.add(new Slave(from, to, transform, copy));
    }

    /** Reject a cut or saved blueprint that would leave a bound slave unusable on paste. */
    void include(String type, Vec3DInt origin, NBTTagCompound data) {
        if (!type.startsWith(MachineSnapshot.PREFIX)) return;
        var descriptor = type.substring(MachineSnapshot.PREFIX.length());
        var kind = GregTechParts.kind(descriptor);
        grid.add(descriptor, origin, origin, new TileTransform(0), data);
        if (kind == GregTechParts.Kind.MASTER || kind == GregTechParts.Kind.SLAVE)
            add(kind, origin, origin, new TileTransform(0), data);
    }

    boolean complete() {
        for (var slave : slaves)
            if (!masters.containsKey(slave.original.plus(read(slave.tag.getCompoundTag("master"))))) {
                failure = slave.original;
                return false;
            }
        return finish(false);
    }

    boolean resolve() {
        for (var slave : slaves) {
            failure = slave.placed;
            var link = slave.tag.getCompoundTag("master");
            var d = read(link);
            var targets = masters.get(slave.original.plus(d));
            if (targets == null) return false;
            var target = targets.get(0);
            if (targets.size() > 1) {
                int[] rotated = slave.transform.map(new int[] {d.x(), d.y(), d.z()}, 0);
                target = slave.placed.plus(Vec3DInt.from(rotated[0], rotated[1], rotated[2]));
                if (!targets.contains(target)) return false;
            }
            write(link, target.minus(slave.placed));
        }
        return finish(true);
    }

    private boolean finish(boolean apply) {
        boolean ok = grid.resolve(apply);
        failure = grid.failure;
        return ok;
    }
}
