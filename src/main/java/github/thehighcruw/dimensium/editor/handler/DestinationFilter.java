/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.handler;

import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.tool.mask.MaskNode;
import github.thehighcruw.dimensium.editor.tool.mask.RemoteMask;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.chunk.EmptyChunk;

/**
 * Plan only the destination cells that cannot be evaluated in the client world.
 * A deferred row samples all of its dependencies from the same source, including neighbours.
 */
final class DestinationFilter {

    private final List<int[]> rows;
    private final boolean keep;
    private final int[][] protectedOps;
    private final MaskNode root;
    private final BitSet deferred = new BitSet();
    private final BitSet accepted = new BitSet();
    private int index;
    private static final RemoteMask.Cell PROBE = new RemoteMask.Cell(0, 0, true, false, true);

    DestinationFilter(List<int[]> rows, boolean keep, MaskNode root) {
        this(rows, keep, root, false);
    }

    DestinationFilter(List<int[]> rows, boolean keep, MaskNode root, boolean protect) {
        protectedOps = protect ? new int[rows.size()][] : null;
        this.rows = rows;
        this.keep = keep;
        this.root = root;
    }

    private static Vec3DInt position(int[] row) {
        return Vec3DInt.from(row[0], row[1], row[2]);
    }

    boolean matches(Vec3DInt pos, Function<Vec3DInt, RemoteMask.Cell> read, Predicate<Vec3DInt> selected) {
        if (protectedOps != null) read.apply(pos);
        boolean empty = !keep || read.apply(pos).id() == 0;
        // Walk both predicates during planning even for occupied positions.
        return RemoteMask.matches(root, pos, read, selected) && empty;
    }

    void local(
            int i,
            Predicate<Vec3DInt> loaded,
            Predicate<Vec3DInt> localTest,
            Function<Vec3DInt, RemoteMask.Cell> plan) {
        var pos = position(rows.get(i));
        matches(
                pos,
                p -> {
                    if (p.y() >= 0 && p.y() <= 255 && !loaded.test(p)) deferred.set(i);
                    return PROBE;
                },
                ignored -> false);
        if (deferred.get(i)) {
            matches(pos, plan, ignored -> false);
        } else if (localTest.test(pos)) accepted.set(i);
    }

    void remote(int i, Function<Vec3DInt, RemoteMask.Cell> read, Predicate<Vec3DInt> selected) {
        var p = position(rows.get(i));
        if (matches(p, read, selected)) {
            if (protectedOps != null) {
                var cell = read.apply(p);
                protect(i, Block.getBlockById(cell.id()), cell.meta());
            } else accepted.set(i);
        }
    }

    private void protect(int i, Block block, int meta) {
        if (block == null || block.hasTileEntity(meta)) {
            accepted.clear(i);
            return;
        }
        protectedOps[i] = SourceGuard.expect(rows.get(i), new SelectionState.BlockData(block, meta));
        accepted.set(i);
    }

    boolean advance(
            long deadline,
            World world,
            Function<Vec3DInt, RemoteMask.Cell> plan,
            Function<Vec3DInt, RemoteMask.Cell> read,
            Predicate<Vec3DInt> selected) {
        if (index < rows.size()) {
            Predicate<Vec3DInt> loaded = p -> !(world.getChunkFromBlockCoords(p.x(), p.z()) instanceof EmptyChunk);
            Predicate<Vec3DInt> check = p -> (!keep || world.getBlock(p.x(), p.y(), p.z()) == Blocks.air)
                    && (root == null || root.test(world, p));
            while (index < rows.size()) {
                int i = index++;
                local(i, loaded, check, plan);
                if (protectedOps != null && accepted.get(i)) {
                    var p = position(rows.get(i));
                    protect(i, world.getBlock(p.x(), p.y(), p.z()), world.getBlockMetadata(p.x(), p.y(), p.z()));
                }
                if (index < rows.size() && System.nanoTime() >= deadline) return false;
            }
            return true;
        }
        for (int i = deferred.nextSetBit(0); i >= 0; i = deferred.nextSetBit(i + 1)) {
            remote(i, read, selected);
            deferred.clear(i);
            if (System.nanoTime() >= deadline) return false;
        }
        return true;
    }

    List<int[]> result() {
        var result = new ArrayList<int[]>(accepted.cardinality());
        for (int i = accepted.nextSetBit(0); i >= 0; i = accepted.nextSetBit(i + 1))
            result.add(
                    protectedOps != null ? protectedOps[i] : keep ? SourceGuard.expectAir(rows.get(i)) : rows.get(i));
        return result;
    }
}
