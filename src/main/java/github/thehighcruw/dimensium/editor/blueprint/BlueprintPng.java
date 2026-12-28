/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import com.google.common.io.ByteStreams;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;

/**
 * A standard PNG with a single private ancillary chunk immediately before IEND.
 * Older DMBP files and their separate thumbnails remain independent.
 */
final class BlueprintPng {

    static final String EXTENSION = ".dbp.png";
    private static final long SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int DATA = 0x64694250; // diBP
    private static final long END = 0x49454e44ae426082L;
    private static final int MAX_PNG = 16 * 1024 * 1024;
    private static final int MAX_DATA = 256 * 1024 * 1024;

    private BlueprintPng() {}

    static boolean embedded(File file) {
        return file.getName().endsWith(EXTENSION);
    }

    static boolean usable(byte[] image) {
        if (image == null || image.length < 45 || image.length > MAX_PNG) return false;
        var b = ByteBuffer.wrap(image);
        return b.getLong() == SIGNATURE
                && b.getInt(8) == 13
                && b.getInt(12) == 0x49484452
                && b.getInt(16) > 0
                && b.getInt(16) <= 2048
                && b.getInt(20) > 0
                && b.getInt(20) <= 2048
                && b.getInt(image.length - 12) == 0
                && b.getLong(image.length - 8) == END;
    }

    static void wrap(Path payload, byte[] image) throws IOException {
        long length = Files.size(payload);
        if (length > MAX_DATA || !usable(image)) throw new IOException("Invalid embedded blueprint");
        Path temp = Files.createTempFile(java.util.Objects.requireNonNull(payload.getParent()), "thumbnail-", ".tmp");
        try {
            try (var out = new DataOutputStream(Files.newOutputStream(temp))) {
                out.write(image, 0, image.length - 12);
                out.writeInt((int) length);
                var crc = new CRC32();
                var checked = new DataOutputStream(new CheckedOutputStream(out, crc));
                checked.writeInt(DATA);
                Files.copy(payload, checked);
                out.writeInt((int) crc.getValue());
                out.write(image, image.length - 12, 12);
            }
            Files.move(temp, payload, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // Leave the stream at DMBP. Library scans can then read just the header.
    private static int locate(FileInputStream file) throws IOException {
        var in = new DataInputStream(file);
        if (in.readLong() != SIGNATURE) throw new IOException("Invalid blueprint PNG");
        for (int i = 0; i < 4096; i++) {
            int size = in.readInt();
            int type = in.readInt();
            if (i == 0 && (type != 0x49484452 || size != 13)) break;
            if (size < 0 || type == 0x49454e44) break;
            long pos = file.getChannel().position();
            if (type == DATA) {
                if (size < 8
                        || size > MAX_DATA
                        || pos + size + 16 != file.getChannel().size()) break;
                return size;
            }
            if (pos + size + 4 > MAX_PNG - 12) break;
            if (i == 0) {
                int w = in.readInt(), h = in.readInt();
                if (w < 1 || h < 1 || w > 2048 || h > 2048) break;
            }
            file.getChannel().position(pos + size + 4);
        }
        throw new IOException("Missing or damaged blueprint chunk");
    }

    static byte[] thumbnail(File file) throws IOException {
        try (var in = new FileInputStream(file)) {
            locate(in);
            int prefix = (int) in.getChannel().position() - 8;
            in.getChannel().position(0);
            var bytes = new ByteArrayOutputStream(prefix + 12);
            ByteStreams.copy(ByteStreams.limit(in, prefix), bytes);
            var out = new DataOutputStream(bytes);
            out.writeInt(0);
            out.writeLong(END);
            return bytes.toByteArray();
        }
    }

    static DataInputStream open(File file, boolean verify) throws IOException {
        var stream = new FileInputStream(file);
        if (!embedded(file)) return new DataInputStream(stream);
        try {
            int length = locate(stream);
            if (verify) {
                long start = stream.getChannel().position();
                stream.getChannel().position(start - 4);
                var crc = new CRC32();
                byte[] buffer = new byte[16384];
                for (int left = length + 4; left > 0; ) {
                    int n = Math.min(left, buffer.length);
                    ByteStreams.readFully(stream, buffer, 0, n);
                    crc.update(buffer, 0, n);
                    left -= n;
                }
                ByteStreams.readFully(stream, buffer, 0, 16);
                var tail = ByteBuffer.wrap(buffer);
                if (tail.getInt() != (int) crc.getValue() || tail.getInt() != 0 || tail.getLong() != END)
                    throw new IOException("Damaged embedded blueprint");
                stream.getChannel().position(start);
            }
            return new DataInputStream(ByteStreams.limit(stream, length));
        } catch (IOException | RuntimeException e) {
            stream.close();
            throw e;
        }
    }
}
