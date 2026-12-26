/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Per-session rollback file. Encode vertical runs, including air, without keeping millions of tuples. */
final class TerrainJournal implements AutoCloseable {

    private final Path path;
    private DataOutputStream out;
    private int start, value, length;
    private int changes;

    TerrainJournal() throws IOException {
        path = Files.createTempFile("dimensium-terrain-", ".gz");
        try {
            out = new DataOutputStream(
                    new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(path), 65536)));
        } catch (IOException e) {
            Files.deleteIfExists(path);
            throw e;
        }
    }

    // Flush before touching the world. Only count the cell after setBlock succeeds.
    void prepare(int index, int oldValue) throws IOException {
        if (length != 0 && (index != start + length || value != oldValue)) flushRun();
        if (length == 0) {
            start = index;
            value = oldValue;
        }
    }

    void commitCell() {
        length++;
        changes++;
    }

    int size() {
        return changes;
    }

    private void flushRun() throws IOException {
        if (length == 0) return;
        out.writeInt(start);
        out.writeInt(value);
        out.writeInt(length);
        length = 0;
    }

    void finish() throws IOException {
        if (out != null) {
            try {
                flushRun();
            } finally {
                out.close();
                out = null;
            }
        }
    }

    Reader open() throws IOException {
        finish();
        return new Reader(path);
    }

    @Override
    public void close() throws IOException {
        try {
            finish();
        } finally {
            Files.deleteIfExists(path);
        }
    }

    static final class Reader implements AutoCloseable {

        private final DataInputStream in;
        private int remaining;
        int index, value;

        Reader(Path path) throws IOException {
            in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(path), 65536)));
        }

        void next() throws IOException {
            if (remaining == 0) {
                index = in.readInt();
                value = in.readInt();
                remaining = in.readInt();
                if (remaining <= 0) throw new IOException("Bad terrain journal");
            } else index++;
            remaining--;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
