/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;

/** A fixed local view. Only inspect already loaded cells and spread the reads across frames. */
final class LocalScene {

    static final int SIDE = 20;
    private static final int VOLUME = SIDE * SIDE * SIDE;
    private int[] previous, pending = new int[VOLUME];
    private int cursor;
    private long next;
    private Vec3DInt corner;
    final Map<Long, int[]> occupied = new LinkedHashMap<>();

    Vec3DInt corner() {
        return corner;
    }

    void center(Vec3DInt center) {
        corner = new Vec3DInt(
                Math.max(-30000000, Math.min(30000000 - SIDE, center.x() - SIDE / 2)),
                Math.max(0, Math.min(256 - SIDE, center.y() - SIDE / 2)),
                Math.max(-30000000, Math.min(30000000 - SIDE, center.z() - SIDE / 2)));
        reset();
    }

    void reset() {
        cursor = 0;
        previous = null;
        next = 0;
    }

    void move(int x, int y, int z) {
        center(corner.plus(SIDE / 2 + x, SIDE / 2 + y, SIDE / 2 + z));
    }

    Vec3DInt position(int i) {
        return corner.plus(i % SIDE, i / (SIDE * SIDE), i / SIDE % SIDE);
    }

    boolean advance(World world, ChangeProposal preview, long now) {
        if (next != 0 && now - next < 0) return false;
        int end = Math.min(VOLUME, cursor + 512);
        while (cursor < end) {
            var p = position(cursor);
            int[] override = preview == null ? null : preview.proposed.get(ChangeProposal.packKey(p));
            int value = 0;
            if (override != null && override.length >= 2) value = override[0] << 16 | override[1] & 65535;
            else if (world.blockExists(p.x(), p.y(), p.z())) {
                var block = world.getBlock(p.x(), p.y(), p.z());
                int id = Block.getIdFromBlock(block);
                if (id > 0) value = id << 16 | world.getBlockMetadata(p.x(), p.y(), p.z());
            }
            pending[cursor++] = value;
        }
        if (cursor < VOLUME) return false;
        next = now + 750_000_000L;
        cursor = 0;
        if (Arrays.equals(previous, pending)) return false;
        occupied.clear();
        for (int i = 0; i < VOLUME; i++)
            if ((pending[i] >>> 16) != 0)
                occupied.put(ChangeProposal.packKey(position(i)), new int[] {pending[i] >>> 16, pending[i] & 65535});
        var swap = previous;
        previous = pending;
        pending = swap == null ? new int[VOLUME] : swap;
        return true;
    }
}
