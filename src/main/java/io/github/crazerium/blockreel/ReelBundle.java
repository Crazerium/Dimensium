/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Wire representation contains no paths and never installs a file on a client. */
final class ReelBundle {

    static final int MAX_ROUTES = 8;
    private static final long MULTIPLE = -2L;

    static byte[] pack(List<byte[]> entries) throws IOException {
        if (entries.isEmpty()) return new byte[0];
        require(entries.size() <= MAX_ROUTES);
        if (entries.size() == 1) {
            require(entries.get(0).length > 0 && entries.get(0).length <= LIMIT);
            return entries.get(0);
        }
        var result = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(result)) {
            out.writeLong(MULTIPLE);
            out.writeByte(entries.size());
            for (var bytes : entries) {
                if (bytes.length == 0 || bytes.length > LIMIT - 4 - result.size())
                    throw new IOException("Combined routes exceed 8 MiB");
                out.writeInt(bytes.length);
                out.write(bytes);
            }
        }
        return result.toByteArray();
    }

    static List<ReelBundle> unpack(byte[] data) throws IOException {
        var result = new ArrayList<ReelBundle>();
        if (data.length == 0) return result;
        require(data.length <= LIMIT);
        try (var in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.readLong() != MULTIPLE) return java.util.Collections.singletonList(decode(data));
            int count = in.readUnsignedByte();
            require(count >= 2 && count <= MAX_ROUTES);
            for (int i = 0; i < count; i++) {
                int size = in.readInt();
                require(size > 0 && size <= in.available());
                byte[] entry = new byte[size];
                in.readFully(entry);
                result.add(decode(entry));
            }
            require(in.available() == 0);
        }
        return result;
    }

    static final int LIMIT = 8 * 1024 * 1024;
    final ReelRoute route;
    final long start;
    final List<Reel> models;

    ReelBundle(ReelRoute route, long start, List<Reel> models) {
        this.route = route;
        this.start = start;
        this.models = models;
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid Block Reel route or model");
    }

    byte[] encode() throws IOException {
        route.validate();
        require(start >= 0 && models.size() == route.recordings.split(",").length);
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeLong(start);
            out.writeUTF(route.recordings);
            out.writeInt(route.ticks);
            out.writeByte(route.copies);
            out.writeLong(route.seed);
            out.writeByte(route.points.size());
            for (var p : route.points) for (double coord : p) out.writeDouble(coord);
            for (var reel : models) {
                require(reel.valid());
                // Width is at most 64. Leave the old stream byte-identical when no parts exist.
                out.writeByte(reel.w | (reel.tracks().isEmpty() ? 0 : 128));
                out.writeByte(reel.h);
                out.writeByte(reel.d);
                out.writeShort(reel.palette.size());
                for (String id : reel.palette) out.writeUTF(id);
                // The legacy count is at most 64. Leave Hold-only models byte-identical.
                boolean timed = reel.frames.stream().anyMatch(f -> f.blend != 0);
                out.writeByte(reel.frames.size() | (timed ? 128 : 0));
                for (var frame : reel.frames) {
                    // The sign bit was invalid in old durations. Untouched frames retain their exact wire format.
                    out.writeInt(frame.pose == null ? frame.ticks : frame.ticks | Integer.MIN_VALUE);
                    if (frame.pose != null) for (float v : frame.pose) out.writeFloat(v);
                    if (timed) out.writeByte(frame.blend);
                    for (int cell : frame.cells) out.writeShort(cell);
                }
                if (!reel.tracks().isEmpty()) ReelPart.write(out, reel);
                if (bytes.size() > LIMIT) throw new IOException("Route exceeds 8 MiB");
            }
        }
        return bytes.toByteArray();
    }

    static ReelBundle decode(byte[] bytes) throws IOException {
        require(bytes.length <= LIMIT);
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            long start = in.readLong();
            var route = new ReelRoute();
            route.recordings = in.readUTF();
            route.ticks = in.readInt();
            route.copies = in.readUnsignedByte();
            route.seed = in.readLong();
            int count = in.readUnsignedByte();
            require(start >= 0 && count <= 128);
            for (int i = 0; i < count; i++)
                route.points.add(new double[] {in.readDouble(), in.readDouble(), in.readDouble()});
            route.validate();
            var models = new ArrayList<Reel>();
            for (int i = 0; i < route.recordings.split(",").length; i++) models.add(model(in));
            require(in.available() == 0);
            return new ReelBundle(route, start, models);
        }
    }

    private static Reel model(DataInputStream in) throws IOException {
        int width = in.readUnsignedByte();
        var reel = new Reel(width & 127, in.readUnsignedByte(), in.readUnsignedByte());
        require(Reel.validSize(reel.w, reel.h, reel.d));
        int size = in.readUnsignedShort();
        require(size > 0 && size <= Reel.MAX_BLOCKS);
        reel.palette.clear();
        for (int i = 0; i < size; i++) {
            String name = in.readUTF();
            require(name.length() <= 256);
            reel.palette.add(name);
        }
        int header = in.readUnsignedByte();
        boolean timed = (header & 128) != 0;
        int count = header & 127;
        require(count > 0 && count <= Reel.MAX_FRAMES);
        for (int i = 0; i < count; i++) {
            int ticks = in.readInt();
            float[] pose = null;
            if (ticks < 0) {
                ticks &= Integer.MAX_VALUE;
                pose = new float[9];
                for (int j = 0; j < 9; j++) pose[j] = in.readFloat();
                require(ReelPose.valid(pose));
            }
            int blend = timed ? in.readUnsignedByte() : 0;
            require(blend < Reel.MODES);
            int[] cells = new int[reel.volume()];
            for (int j = 0; j < cells.length; j++) cells[j] = in.readUnsignedShort();
            reel.frames.add(new Reel.Frame(ticks, cells, blend, pose));
        }
        if ((width & 128) != 0) reel.parts = ReelPart.read(in, reel.volume());
        require(reel.valid());
        return reel;
    }
}
