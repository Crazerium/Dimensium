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
    private int trigger = -1;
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
        trigger = n.hasKey("trigger") ? n.getInteger("trigger") : 0;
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
        n.setInteger("trigger", trigger);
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

    void trigger(int dx, int dy, int dz) throws IOException {
        Reel reel = data();
        if (dx < 0 || dy < 0 || dz < 0 || dx >= reel.w || dy >= reel.h || dz >= reel.d)
            throw new IOException("Trigger outside recording");
        trigger = dx + reel.w * (dz + reel.d * dy);
    }

    private boolean signal(World world) throws IOException {
        Reel reel = data();
        if (trigger >= 0)
            return world.isBlockIndirectlyGettingPowered(
                    x + trigger % reel.w, y + trigger / (reel.w * reel.d), z + trigger / reel.w % reel.d);
        for (int i = 0; i < reel.volume(); i++) {
            int dx = i % reel.w, dy = i / (reel.w * reel.d), dz = i / reel.w % reel.d;
            if (dx != 0 && dx != reel.w - 1 && dy != 0 && dy != reel.h - 1 && dz != 0 && dz != reel.d - 1) continue;
            if (world.isBlockIndirectlyGettingPowered(x + dx, y + dy, z + dz)) return true;
        }
        return false;
    }

    boolean tick(World world, int distance) throws IOException {
        if (stopped || !visible(world, distance) || !loaded(world)) return false;
        long now = world.getTotalWorldTime();
        boolean changed = false;
        if (pulse) {
            boolean signal = signal(world);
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
                if (from != to) {
                    try {
                        if (!writeCell(world, a, cursor, to)) throw new IOException("Could not place frame");
                    } catch (IOException | RuntimeException failure) {
                        if (isBlock(world, a, cursor, to)) writeCell(world, a, cursor, from);
                        throw failure;
                    }
                }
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

    private boolean isBlock(World world, Reel a, int i, int id) {
        int bx = x + i % a.w, by = y + i / (a.w * a.d), bz = z + i / a.w % a.d;
        return world.getBlock(bx, by, bz) == file.blocks[id]
                && (file.blocks[id] == Blocks.air || world.getBlockMetadata(bx, by, bz) == (file.metadata[id] & 15));
    }

    private boolean matches(World world, Reel a, int i, int id) {
        if (!isBlock(world, a, i, id)) return false;
        int bx = x + i % a.w, by = y + i / (a.w * a.d), bz = z + i / a.w % a.d;
        try {
            return ReelLamp.capture(file.blocks[id], file.metadata[id] & 15, world.getTileEntity(bx, by, bz))
                    == file.metadata[id];
        } catch (IOException invalid) {
            return false;
        }
    }

    private boolean writeCell(World world, Reel a, int i, int id) throws IOException {
        int bx = x + i % a.w, by = y + i / (a.w * a.d), bz = z + i / a.w % a.d;
        if (!isBlock(world, a, i, id) && !world.setBlock(bx, by, bz, file.blocks[id], file.metadata[id] & 15, 2))
            return false;
        if (ReelLamp.supported(file.blocks[id])) {
            ReelLamp.configure(file.blocks[id], file.metadata[id], world.getTileEntity(bx, by, bz));
            world.markBlockForUpdate(bx, by, bz);
        }
        return matches(world, a, i, id);
    }
}
