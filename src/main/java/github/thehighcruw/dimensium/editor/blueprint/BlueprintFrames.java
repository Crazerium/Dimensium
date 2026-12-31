/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;

public final class BlueprintFrames {

    private static final int FRAME = 0x64694246; // diBF, optional before the blueprint chunk

    private BlueprintFrames() {}

    public static int size(byte[] frame) throws IOException {
        if (!BlueprintPng.usable(frame)) throw new IOException("Invalid frame");
        var buffer = ByteBuffer.wrap(frame);
        int size = buffer.getInt(16);
        if (size != buffer.getInt(20) || size > 1024 || size < 16)
            throw new IOException("Unsupported preview resolution");
        return size;
    }

    public static boolean fits(List<byte[]> frames, byte[] next) {
        long total = next.length;
        for (byte[] frame : frames) total += frame.length + 12;
        return total <= BlueprintPng.MAX_PNG;
    }

    /** Saving a new cover preserves the rest of the sequence and any unsaved edits. */
    public static byte[] withCover(List<byte[]> frames, byte[] cover) throws IOException {
        if (cover == null) throw new IOException("Preview capture failed");
        var copy = new ArrayList<>(frames);
        if (copy.isEmpty()) copy.add(cover);
        else copy.set(0, cover);
        return join(copy);
    }

    public static byte[] join(List<byte[]> frames) throws IOException {
        if (frames.isEmpty()) throw new IOException("Missing preview");
        byte[] first = frames.get(0);
        int size = size(first);
        if (frames.size() == 1) return first;
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.write(first, 0, first.length - 12);
        for (int i = 1; i < frames.size(); i++) {
            var frame = frames.get(i);
            if (size(frame) != size || bytes.size() + frame.length + 24 > BlueprintPng.MAX_PNG)
                throw new IOException("Invalid preview sequence");
            out.writeInt(frame.length);
            out.writeInt(FRAME);
            out.write(frame);
            var crc = new CRC32();
            crc.update(ByteBuffer.allocate(4).putInt(FRAME).array());
            crc.update(frame);
            out.writeInt((int) crc.getValue());
        }
        out.write(first, first.length - 12, 12);
        return bytes.toByteArray();
    }

    public static List<byte[]> split(byte[] image) throws IOException {
        if (!BlueprintPng.usable(image)) throw new IOException("Invalid thumbnail");
        var in = ByteBuffer.wrap(image);
        var frames = new ArrayList<byte[]>();
        int end = image.length - 12, first = end;
        for (int i = 8; i < end; ) {
            if (i + 12 > end) throw new IOException("Incomplete PNG");
            int len = in.getInt(i);
            if (len < 0 || len > end - i - 12) throw new IOException("Invalid PNG chunk length");
            if (in.getInt(i + 4) == FRAME) {
                if (first == end) first = i;
                var crc = new CRC32();
                crc.update(image, i + 4, len + 4);
                if (in.getInt(i + 8 + len) != (int) crc.getValue()) throw new IOException("Damaged preview frame");
                byte[] frame = Arrays.copyOfRange(image, i + 8, i + 8 + len);
                if (size(frame) != in.getInt(16)) throw new IOException("Inconsistent frame size");
                frames.add(frame);
            } else if (first != end) throw new IOException("Invalid frame order");
            i += len + 12;
        }
        if (first != end) {
            var cover = Arrays.copyOf(image, first + 12);
            System.arraycopy(image, end, cover, first, 12);
            image = cover;
        }
        frames.add(0, image);
        return frames;
    }
}
