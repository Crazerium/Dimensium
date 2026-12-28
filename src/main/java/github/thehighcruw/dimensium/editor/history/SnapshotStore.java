/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import com.google.common.io.ByteStreams;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.shared.SelectionState;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

/** A player owns these handles until logout. Never evict a handle still referenced by Undo. */
final class SnapshotStore implements AutoCloseable {

    private static final long FILE_LIMIT = 256L * 1024 * 1024;
    private static final int MEMORY_LIMIT = 16 * 1024 * 1024;
    private final Map<Integer, TileSnapshots.State> memory = new HashMap<>();

    @Desugar
    private record Location(long start, long end) {}

    private final Map<Integer, Location> offsets = new HashMap<>();
    private Path file;
    private RandomAccessFile storage;
    private int used;

    static int encodedSize(NBTTagCompound data) {
        // NBT's textual representation can omit the contents of byte arrays.
        try (var counter = new DataOutputStream(ByteStreams.nullOutputStream())) {
            CompressedStreamTools.write(data, counter);
            return counter.size();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    int size() {
        return memory.size() + offsets.size();
    }

    boolean containsKey(int id) {
        return memory.containsKey(id) || offsets.containsKey(id);
    }

    boolean put(int id, TileSnapshots.State state) {
        if (size() >= 262144 || containsKey(id)) return false;
        int bytes = state.bytes();
        // The in-memory threshold is not a per-tile limit. Large tags go straight to disk.
        if (bytes > TileArchive.MAX_PAYLOAD) return false;
        if (bytes <= MEMORY_LIMIT - used && memory.size() < 16384) {
            memory.put(id, state);
            used += bytes;
            return true;
        }
        try {
            if (storage == null) {
                file = Files.createTempFile("dimensium-tiles-", ".bin");
                storage = new RandomAccessFile(file.toFile(), "rw");
            }
            long offset = storage.length();
            if (offset >= FILE_LIMIT || bytes > FILE_LIMIT - offset) return false;
            storage.seek(offset);
            storage.writeInt(Block.getIdFromBlock(state.block));
            storage.writeInt(state.meta);
            storage.writeUTF(state.type);
            storage.writeLong(SelectionState.pack(state.pos));
            storage.writeShort(state.outline.length);
            storage.write(state.outline);
            CompressedStreamTools.write(state.data, storage);
            if (storage.length() > FILE_LIMIT) {
                storage.setLength(offset);
                return false;
            }
            offsets.put(id, new Location(offset, storage.length()));
            return true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    TileSnapshots.State get(int key) {
        Location offset = offsets.get(key);
        if (offset == null) return memory.get(key);
        try {
            storage.seek(offset.start());
            var block = Block.getBlockById(storage.readInt());
            int meta = storage.readInt();
            String type = storage.readUTF();
            var pos = SelectionState.unpack(storage.readLong());
            byte[] outline = new byte[storage.readUnsignedShort()];
            storage.readFully(outline);
            var data = CompressedStreamTools.func_152456_a(
                    storage, new net.minecraft.nbt.NBTSizeTracker(TileArchive.READ_BUDGET));
            var state = new TileSnapshots.State(block, meta, type, data, pos);
            state.outline = outline;
            return state;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    void remove(int key) {
        var state = memory.remove(key);
        if (state != null) used -= state.bytes();
        Location offset = offsets.remove(key);
        // Temporary replay handles are removed in reverse order.
        if (offset != null) {
            try {
                if (storage.length() == offset.end()) storage.setLength(offset.start());
            } catch (IOException e) {
                Dimensium.logger.warn("Cannot trim temporary tile snapshots", e);
            }
        }
    }

    @Override
    public void close() {
        try {
            if (storage != null) storage.close();
            if (file != null) Files.deleteIfExists(file);
        } catch (IOException e) {
            Dimensium.logger.warn("Cannot delete temporary tile snapshots", e);
        }
    }
}
