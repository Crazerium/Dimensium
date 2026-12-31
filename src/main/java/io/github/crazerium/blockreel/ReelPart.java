/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** A disjoint group of cells in recording space. Published tracks and keys are immutable. */
final class ReelPart {

    static final int LIMIT = 32, KEYS = 256;

    static final class Key {

        final int tick, mode;
        final float[] pose;

        Key(int tick, int mode, float[] pose) {
            this.tick = tick;
            this.mode = mode;
            this.pose = ReelPose.stored(pose);
        }
    }

    final String name;
    final int[] cells;
    final List<Key> keys;

    ReelPart(String name, int[] cells, List<Key> keys) {
        this.name = name;
        this.cells = cells;
        this.keys = keys;
    }

    static boolean valid(Reel reel) {
        if (reel.tracks().size() > LIMIT) return false;
        if (reel.tracks().isEmpty()) return true;
        var claimed = new java.util.BitSet(reel.volume());
        for (var p : reel.tracks()) {
            if (p == null
                    || p.name == null
                    || p.name.trim().isEmpty()
                    || p.name.length() > 48
                    || p.name.chars().anyMatch(Character::isISOControl)
                    || p.cells == null
                    || p.cells.length == 0
                    || p.cells.length > reel.volume()
                    || p.keys == null
                    || p.keys.size() > KEYS) return false;
            int prev = -1;
            for (int i : p.cells) {
                if (i <= prev || i >= reel.volume() || claimed.get(i)) return false;
                claimed.set(i);
                prev = i;
            }
            prev = -1;
            for (var k : p.keys) {
                if (k == null
                        || k.tick <= prev
                        || k.tick >= Reel.MAX_FRAMES * Reel.MAX_TICKS
                        || k.mode < 0
                        || k.mode >= Reel.MODES
                        || !ReelPose.valid(k.pose)) return false;
                prev = k.tick;
            }
        }
        return true;
    }

    static boolean[] box(Reel reel, String input) throws IOException {
        String[] s = input.trim().split("[, ]+");
        int[] dims = {reel.w, reel.h, reel.d}, a = new int[3], b = new int[3];
        try {
            if (s.length != 6) throw new NumberFormatException();
            for (int i = 0; i < 3; i++) {
                int u = Integer.parseInt(s[i]), v = Integer.parseInt(s[i + 3]);
                a[i] = Math.min(u, v);
                b[i] = Math.max(u, v);
                if (a[i] < 0 || b[i] >= dims[i]) throw new NumberFormatException();
            }
        } catch (NumberFormatException invalid) {
            throw new IOException("Use two XYZ corners within the frame", invalid);
        }
        var mask = new boolean[reel.volume()];
        for (int y = a[1]; y <= b[1]; y++)
            for (int z = a[2]; z <= b[2]; z++)
                for (int x = a[0]; x <= b[0]; x++) mask[(y * reel.d + z) * reel.w + x] = true;
        return mask;
    }

    static int[] owners(Reel reel) {
        int[] result = new int[reel.volume()];
        int id = 0;
        for (var p : reel.tracks()) {
            id++;
            for (int i : p.cells) result[i] = id;
        }
        return result;
    }

    // The pivot does not drift when the block occupying a cell changes between frames.
    double[] centre(Reel reel) {
        int x0 = reel.w, y0 = reel.h, z0 = reel.d, x1 = 0, y1 = 0, z1 = 0;
        for (int i : cells) {
            int x = i % reel.w, y = i / (reel.w * reel.d), z = i / reel.w % reel.d;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x + 1);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y + 1);
            z0 = Math.min(z0, z);
            z1 = Math.max(z1, z + 1);
        }
        return new double[] {(x0 + x1) * .5, (y0 + y1) * .5, (z0 + z1) * .5};
    }

    int find(int tick) {
        int lo = 0, hi = keys.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (keys.get(mid).tick < tick) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    boolean keyed(int tick) {
        int i = find(tick);
        return i < keys.size() && keys.get(i).tick == tick;
    }

    ReelPart with(int tick, Key change) throws IOException {
        var next = new ArrayList<>(keys);
        if (keyed(tick)) next.remove(find(tick));
        if (change != null) {
            if (next.size() >= KEYS) throw new IOException("Part key limit reached");
            int i = 0;
            while (i < next.size() && next.get(i).tick < change.tick) i++;
            if (i < next.size() && next.get(i).tick == change.tick)
                throw new IOException("Another key already occupies this tick");
            next.add(i, change);
        }
        return new ReelPart(name, cells, next);
    }

    // Absolute ticks keep the other tracks stationary when frames are added or retimed.
    // Keys beyond a shortened loop sleep until the loop is extended again.
    float[] sample(double time, int length) {
        int n = find(length);
        if (n == 0) return null;
        double t = time - Math.floor(time / length) * length;
        int right = Math.min(n, find((int) Math.floor(t) + 1));
        Key a = keys.get(right == 0 ? n - 1 : right - 1), b = keys.get(right == n ? 0 : right);
        if (a == b || a.mode == 0 || a.pose == null && b.pose == null) return a.pose;
        double start = a.tick - (right == 0 ? length : 0);
        double end = b.tick + (right == n ? length : 0);
        return ReelPose.between(a.pose, b.pose, ReelPose.weight(a.mode, (t - start) / (end - start)));
    }

    static void write(DataOutputStream out, Reel reel) throws IOException {
        out.writeByte(reel.tracks().size());
        for (var p : reel.tracks()) {
            out.writeUTF(p.name);
            out.writeShort(p.cells.length);
            for (int i : p.cells) out.writeShort(i);
            out.writeShort(p.keys.size());
            for (var k : p.keys) {
                out.writeInt(k.tick);
                out.writeByte(k.mode);
                for (float f : k.pose == null ? ReelPose.identity() : k.pose) out.writeFloat(f);
            }
        }
    }

    static List<ReelPart> read(DataInputStream in, int volume) throws IOException {
        var tracks = new ArrayList<ReelPart>();
        int count = in.readUnsignedByte();
        if (count < 1 || count > LIMIT) throw new IOException("Invalid track count");
        for (int i = 0; i < count; i++) {
            String label = in.readUTF();
            int size = in.readUnsignedShort();
            if (size == 0 || size > volume) throw new IOException("Invalid track mask");
            int[] cells = new int[size];
            for (int j = 0; j < size; j++) cells[j] = in.readUnsignedShort();
            volume -= size;
            int n = in.readUnsignedShort();
            if (n > KEYS) throw new IOException("Too many motion keys");
            var keys = new ArrayList<Key>();
            for (int j = 0; j < n; j++) {
                int tick = in.readInt(), mode = in.readUnsignedByte();
                float[] pose = new float[9];
                for (int k = 0; k < 9; k++) pose[k] = in.readFloat();
                keys.add(new Key(tick, mode, pose));
            }
            tracks.add(new ReelPart(label, cells, keys));
        }
        return tracks;
    }
}
