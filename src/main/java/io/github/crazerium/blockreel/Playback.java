/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

final class Playback {

    String name;
    int x, y, z;
    long start;
    int displayed = -1;
    boolean reverse, pulse, powered, stopped;
    private boolean waiting;
    private transient ReelFiles file;

    Playback(NBTTagCompound n) {
        name = n.getString("name");
        x = n.getInteger("x");
        y = n.getInteger("y");
        z = n.getInteger("z");
        start = n.getLong("start");
        displayed = n.getInteger("frame");
        reverse = n.getBoolean("reverse");
        pulse = n.getBoolean("pulse");
        powered = n.getBoolean("powered");
        stopped = n.getBoolean("stopped");
        waiting = n.getBoolean("waiting");
    }

    Playback(String name, int x, int y, int z, long start, boolean reverse, boolean pulse) throws IOException {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.start = start;
        this.reverse = reverse;
        this.pulse = pulse;
        waiting = pulse;
        file = ReelFiles.get(name);
    }

    void write(NBTTagCompound n) {
        n.setString("name", name);
        n.setInteger("x", x);
        n.setInteger("y", y);
        n.setInteger("z", z);
        n.setLong("start", start);
        n.setInteger("frame", displayed);
        n.setBoolean("reverse", reverse);
        n.setBoolean("pulse", pulse);
        n.setBoolean("powered", powered);
        n.setBoolean("stopped", stopped);
        n.setBoolean("waiting", waiting);
    }

    private Reel data() throws IOException {
        if (file == null) file = ReelFiles.get(name);
        return file.reel;
    }

    boolean overlaps(Playback other) throws IOException {
        Reel a = data(), b = other.data();
        return x < other.x + b.w
                && other.x < x + a.w
                && y < other.y + b.h
                && other.y < y + a.h
                && z < other.z + b.d
                && other.z < z + a.d;
    }

    boolean loaded(World w) throws IOException {
        Reel a = data();
        if (y < 0 || y > 256 - a.h || x < -30000000 || z < -30000000 || x > 30000000 - a.w || z > 30000000 - a.d)
            return false;
        return w.checkChunksExist(x, y, z, x + a.w - 1, y + a.h - 1, z + a.d - 1);
    }

    private boolean visible(World world, int distance) {
        for (var player : world.playerEntities)
            if (Math.abs(player.posX - x) <= distance && Math.abs(player.posZ - z) <= distance) return true;
        return false;
    }

    boolean tick(World world, int distance) throws IOException {
        if (stopped || !visible(world, distance) || !loaded(world)) return false;
        long now = world.getTotalWorldTime();
        boolean changed = false;
        if (pulse) {
            boolean signal = world.isBlockIndirectlyGettingPowered(x, y, z);
            if (signal && !powered) {
                start = now;
                waiting = false;
            }
            changed = signal != powered;
            powered = signal;
            if (!waiting && now - start >= data().duration()) {
                waiting = true;
                changed = true;
            }
        }
        int next = waiting ? data().frame(0, reverse) : data().frame(now - start, reverse);
        if (next == displayed) return changed;
        apply(world, next);
        return true;
    }

    void apply(World world, int next) throws IOException {
        if (!loaded(world)) throw new IOException("Load the entire animation area first");
        Reel a = data();
        int[] old = displayed < 0 ? null : a.frames.get(displayed).cells;
        int[] target = next < 0 ? null : a.frames.get(next).cells;
        for (int i = 0; i < a.volume(); i++) {
            if (!matches(world, a, i, old == null ? 0 : old[i]))
                throw new IOException("Occupied or modified block. Animation stopped");
        }
        int cursor = 0;
        try {
            for (; cursor < a.volume(); cursor++) {
                int from = old == null ? 0 : old[cursor], to = target == null ? 0 : target[cursor];
                if (!matches(world, a, cursor, from)) throw new IOException("Playback area changed");
                if (from != to && !writeCell(world, a, cursor, to)) throw new IOException("Could not place frame");
            }
            displayed = next;
        } finally {
            if (cursor < a.volume())
                while (--cursor >= 0) {
                    int from = old == null ? 0 : old[cursor], to = target == null ? 0 : target[cursor];
                    if (from != to && matches(world, a, cursor, to)) writeCell(world, a, cursor, from);
                }
        }
    }

    private boolean matches(World world, Reel a, int i, int id) {
        int bx = x + i % a.w, by = y + i / (a.w * a.d), bz = z + i / a.w % a.d;
        return world.getBlock(bx, by, bz) == file.blocks[id]
                && (file.blocks[id] == Blocks.air || world.getBlockMetadata(bx, by, bz) == file.metadata[id])
                && world.getTileEntity(bx, by, bz) == null;
    }

    private boolean writeCell(World world, Reel a, int i, int id) {
        return world.setBlock(
                x + i % a.w, y + i / (a.w * a.d), z + i / a.w % a.d, file.blocks[id], file.metadata[id], 2);
    }
}
