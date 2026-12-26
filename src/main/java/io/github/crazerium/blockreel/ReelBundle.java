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
                out.writeByte(reel.w);
                out.writeByte(reel.h);
                out.writeByte(reel.d);
                out.writeShort(reel.palette.size());
                for (String id : reel.palette) out.writeUTF(id);
                out.writeByte(reel.frames.size());
                for (var frame : reel.frames) {
                    out.writeInt(frame.ticks);
                    for (int cell : frame.cells) out.writeShort(cell);
                }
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
        var reel = new Reel(in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedByte());
        require(Reel.validSize(reel.w, reel.h, reel.d));
        int size = in.readUnsignedShort();
        require(size > 0 && size <= Reel.MAX_BLOCKS);
        reel.palette.clear();
        for (int i = 0; i < size; i++) {
            String name = in.readUTF();
            require(name.length() <= 256);
            reel.palette.add(name);
        }
        int count = in.readUnsignedByte();
        require(count > 0 && count <= Reel.MAX_FRAMES);
        for (int i = 0; i < count; i++) {
            int ticks = in.readInt();
            int[] cells = new int[reel.volume()];
            for (int j = 0; j < cells.length; j++) cells[j] = in.readUnsignedShort();
            reel.frames.add(new Reel.Frame(ticks, cells));
        }
        require(reel.valid());
        return reel;
    }
}
