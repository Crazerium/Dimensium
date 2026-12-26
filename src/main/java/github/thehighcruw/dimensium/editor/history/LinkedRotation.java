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
import net.minecraft.nbt.NBTTagCompound;

/**
 * Resolve membership in the original coordinate system, then rebuild both ends at the actual destinations.
 * Rounded diagonal block positions are not a permutation of the original coordinate axes.
 */
final class LinkedRotation {

    private static final String[] UPPER = {"X", "Y", "Z"}, LOWER = {"x", "y", "z"};

    @Desugar
    private record Address(Vec3DInt block, Vec3DInt corner) {}

    @Desugar
    private record Piece(Vec3DInt block, NBTTagCompound part) {}

    @Desugar
    private record Host(Vec3DInt dest, NBTTagCompound out) {}

    private final Map<Vec3DInt, Host> hosts = new HashMap<>();
    private final Map<Address, List<Piece>> fragments = new HashMap<>();
    private final List<Address> mains = new ArrayList<>();
    private final LittleTileLinks source = new LittleTileLinks();
    private int transform = -1;
    private int pieces;

    private static Vec3DInt point(NBTTagCompound tag, String key, String[] axes) {
        int[] p = LittleTileLinks.read(tag, key, axes);
        return Vec3DInt.from(p[0], p[1], p[2]);
    }

    private static void write(NBTTagCompound tag, String key, String[] axes, Vec3DInt p) {
        LittleTileLinks.write(tag, key, axes, new int[] {p.x(), p.y(), p.z()});
    }

    private static Vec3DInt min(NBTTagCompound tag) {
        return point(tag, "bBox0min", UPPER);
    }

    boolean add(Vec3DInt original, Vec3DInt destination, NBTTagCompound tag, NBTTagCompound out, int code) {
        // A duplicated host has no unique inverse. Never guess which copy owns a child.
        if (transform != -1 && transform != code || hosts.put(original, new Host(destination, out)) != null)
            return false;
        transform = code;
        source.add(original, tag, tag, 0);
        int count = tag.getInteger("tilesCount");
        var boxes = new ArrayList<int[]>(count);
        boolean cutout = false;
        for (int i = 0; i < count; i++) {
            var part = tag.getCompoundTag("t" + i);
            if (part.getInteger("bSize") != 1) return false;
            cutout |= part.hasKey("cutoutType");
            boxes.add(MicroRotation.box(part));
        }
        var rotated = cutout ? null : MicroRotation.rotate(boxes, code);
        int length = rotated == null ? count : rotated.size();
        if ((pieces += length) > TileArchive.MAX_TILES) return false;
        int nearest = TileTransform.orthogonal(code);
        var orientation = new TileTransform(nearest);
        for (int i = 0; i < length; i++) {
            var box = rotated == null ? null : rotated.get(i);
            var old = tag.getCompoundTag("t" + (box == null ? i : box[6]));
            Address key = new Address(original, min(old));
            boolean split = old.getBoolean("main") && fragments.containsKey(key);
            var part = split ? child(old) : (NBTTagCompound) old.copy();
            if (box == null) new LittleTileLinks.Part(destination, old, part, orientation, nearest);
            else MicroRotation.writeBox(part, box);
            out.setTag("t" + i, part);
            if (!old.getBoolean("isStructure")) continue;
            fragments.computeIfAbsent(key, k -> new ArrayList<>()).add(new Piece(destination, part));
            if (part.getBoolean("main")) {
                mains.add(key);
                if (box != null && "door".equals(part.getString("id"))) hinge(old, part, code, orientation);
            }
        }
        out.setInteger("tilesCount", length);
        return true;
    }

    private static NBTTagCompound child(NBTTagCompound main) {
        var part = TileSnapshots.fields(
                main, "tID", "block", "meta", "color", "disableCollision", "disableConnection", "bSize", "isStructure");
        part.setBoolean("main", false);
        return part;
    }

    private static void hinge(NBTTagCompound old, NBTTagCompound part, int code, TileTransform orientation) {
        var p = min(old).plus(point(old, "av", LOWER));
        var m = TileTransform.rotation(code);
        var s = TileTransform.mirrors(code);
        float x = (p.x() - 7.5f) * s.x(), y = (p.y() - 7.5f) * s.y(), z = (p.z() - 7.5f) * s.z();
        var pivot = Vec3DInt.from(
                Math.round(7.5f + x * m.r00() + y * m.r01() + z * m.r02()),
                Math.round(7.5f + x * m.r10() + y * m.r11() + z * m.r12()),
                Math.round(7.5f + x * m.r20() + y * m.r21() + z * m.r22()));
        write(part, "av", LOWER, pivot.minus(min(part)));
        part.setInteger("axis", orientation.axis(old.getInteger("axis")));
        part.setInteger("ndirection", orientation.facing(old.getInteger("ndirection")));
    }

    private static void link(Piece from, String prefix, Piece to) {
        write(from.part, prefix + "coord", UPPER, to.block.minus(from.block));
        write(from.part, prefix + "pos", LOWER, min(to.part));
    }

    private boolean rebuild(Address address) {
        var own = fragments.get(address);
        Piece root = own.get(0);
        var children = new ArrayList<Piece>(own.subList(1, own.size()));
        int count = root.part.getInteger("count");
        for (int index = 0; index < count; index++) {
            String key = "i" + index;
            var target = new Address(
                    address.block.plus(point(root.part, key + "coord", UPPER)), point(root.part, key + "pos", LOWER));
            var group = fragments.get(target);
            if (group == null) return false;
            if (target.equals(address)) children.add(root);
            else children.addAll(group);
            if (children.size() > TileArchive.MAX_TILES) return false;
        }
        root.part.setInteger("count", children.size());
        for (int i = 0; i < children.size(); i++) {
            Piece child = children.get(i);
            link(root, "i" + i, child);
            if (child != root) link(child, "", root);
        }
        return true;
    }

    boolean finish(LittleTileLinks destinations) {
        if (!source.complete()) return false;
        for (var main : mains) if (!rebuild(main)) return false;
        for (var host : hosts.values()) destinations.add(host.dest, host.out, host.out, 0);
        return true;
    }
}
