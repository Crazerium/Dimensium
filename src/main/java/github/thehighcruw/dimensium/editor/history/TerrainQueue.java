/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketTerrain;
import github.thehighcruw.dimensium.network.PacketTerrainStatus;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.storage.AnvilChunkLoader;

/** Server-thread only. One upload or running job per editor. No per-block network history. */
public final class TerrainQueue {

    private TerrainQueue() {}

    private static final Map<UUID, Session> sessions = new HashMap<>();

    private static final class Session {

        long timeout;

        private final Map<Long, Edit> history = new HashMap<>();
        long incoming;
        int offset;
        TerrainPlan upload;
        EntityPlayerMP uploader;
        Edit running;
    }

    public static boolean busy(UUID user) {
        var session = sessions.get(user);
        return session != null && (session.running != null || session.upload != null);
    }

    public static void clear(UUID user) {
        var s = sessions.remove(user);
        if (s == null) return;
        for (var edit : s.history.values()) edit.close();
    }

    static void tick() {
        for (Session session : sessions.values()) {
            if (session.upload != null && System.nanoTime() > session.timeout) {
                refuse(session.uploader, session.incoming);
                session.upload = null;
                session.uploader = null;
                session.incoming = 0;
            }
            Edit edit = session.running;
            if (edit == null) continue;
            int state;
            try {
                state = edit.advance();
                if (state == PacketTerrainStatus.RUNNING || state == PacketTerrainStatus.CHECKING) {
                    if (++edit.ticks % 5 == 0) edit.report(state);
                    continue;
                }
            } catch (RuntimeException | IOException e) {
                Dimensium.logger.warn("Terrain operation stopped", e);
                state = PacketTerrainStatus.FAILED;
            }
            session.running = null;
            edit.finish(state);
            if (edit.journal.size() == 0) {
                session.history.remove(edit.id);
                edit.close();
            }
        }
    }

    private static boolean material(int value) {
        Block block = Block.getBlockById(value >>> 4);
        return block != null && Block.getIdFromBlock(block) == (value >>> 4) && !block.hasTileEntity(value & 15);
    }

    public static void receive(
            EntityPlayerMP player, long id, int action, int offset, TerrainPlan header, byte[] part) {
        var session = sessions.computeIfAbsent(player.getUniqueID(), user -> new Session());
        if (action == PacketTerrain.FORGET) {
            var edit = session.history.get(id);
            if (edit != null && edit != session.running) {
                session.history.remove(id);
                edit.close();
            }
            return;
        }
        if (action == PacketTerrain.CANCEL) {
            if (session.incoming == id) {
                session.incoming = 0;
                session.upload = null;
                session.uploader = null;
            }
            if (session.running != null && session.running.id == id) session.running.cancel = true;
            return;
        }
        if (action == PacketTerrain.DATA && offset > 0 && session.incoming != id) return;
        if (!player.canCommandSenderUseCommand(2, "dimensium")
                || session.running != null
                || ServerEditQueue.hasPending(player.getUniqueID())) {
            refuse(player, id);
            return;
        }
        try {
            if (action != PacketTerrain.DATA) {
                var previous = session.history.get(id);
                if (session.upload != null
                        || previous == null
                        || previous.world != player.worldObj
                        || previous.applied != (action == PacketTerrain.UNDO)) {
                    refuse(player, id);
                    return;
                }
                previous.replay(player, action);
                session.running = previous;
                return;
            }
            if (offset == 0) {
                if (session.history.size() >= 32) {
                    PacketHandler.CHANNEL.sendTo(new PacketTerrainStatus(id, PacketTerrainStatus.FULL, 0, 0), player);
                    return;
                }
                if (session.history.containsKey(id) || session.upload != null) {
                    refuse(player, id);
                    return;
                }
                for (int slot = 0; slot < header.materials.length; slot++)
                    if (header.kind[slot] == 0
                            ? !material(header.materials[slot])
                            : TileSnapshots.forPlayer(player)
                                            .terrainBytes(header.tileOperation(slot, header.x, header.y, header.z))
                                    < 0) {
                        refuse(player, id);
                        return;
                    }
                session.incoming = id;
                session.offset = 0;
                session.upload = header.allocate();
                session.uploader = player;
            }
            var plan = session.upload;
            if (plan == null || session.offset != offset || part.length > plan.levels.length - offset)
                throw new IllegalArgumentException("Terrain fragments out of order");
            System.arraycopy(part, 0, plan.levels, offset, part.length);
            session.offset += part.length;
            session.timeout = System.nanoTime() + 60_000_000_000L;
            if (session.offset < plan.levels.length) return;
            session.upload = null;
            session.uploader = null;
            session.incoming = 0;
            Edit edit = new Edit(player, id, plan);
            session.history.put(id, edit);
            session.running = edit;
            edit.report(PacketTerrainStatus.RUNNING);
        } catch (IOException | RuntimeException error) {
            Dimensium.logger.warn("Invalid or unavailable terrain transfer", error);
            session.upload = null;
            session.uploader = null;
            session.incoming = 0;
            refuse(player, id);
        }
    }

    private static void refuse(EntityPlayerMP player, long id) {
        PacketHandler.CHANNEL.sendTo(new PacketTerrainStatus(id, PacketTerrainStatus.REFUSED, 0, 0), player);
    }

    static void releaseChunk(WorldServer world, int cx, int cz) {
        if (world.getPersistentChunks().containsKey(new net.minecraft.world.ChunkCoordIntPair(cx, cz))) return;
        for (var p : world.playerEntities) {
            if (p instanceof EntityPlayerMP other && world.getPlayerManager().isPlayerWatchingChunk(other, cx, cz))
                return;
        }
        world.theChunkProviderServer.unloadChunksIfNotNearSpawn(cx, cz);
    }

    static final class Cursor {

        int slot, column = -1, dy;

        int next(TerrainPlan plan) {
            while (column < 0) {
                if (slot >= plan.slots()) throw new IllegalStateException("Missing terrain column");
                column = plan.column(slot++);
            }
            int top = plan.levels[column] & 255;
            int index = column << 8 | (plan.fill ? dy : top);
            if (!plan.fill || dy == top) {
                column = -1;
                dy = 0;
            } else dy++;
            return index;
        }
    }

    // Terrain writes replay a single cell at a time. Validate the complete palette distribution first.
    static final class TileCheck {

        final Cursor cursor = new Cursor();
        final ChunkNbtBudget budget;
        final int[] paletteBytes;
        int processed, x, y, z;

        TileCheck(int[] paletteBytes, ChunkNbtBudget budget) {
            this.paletteBytes = paletteBytes;
            this.budget = budget;
        }

        int advance(TerrainPlan plan, int total, long deadline) {
            return advance(plan, total, deadline, null);
        }

        int advance(TerrainPlan plan, int total, long deadline, java.util.function.LongSupplier existing) {
            for (int i = 0; i < 8192 && processed < total; i++) {
                int index = cursor.next(plan);
                int bytes = paletteBytes[plan.materialSlot(index)];
                if (bytes > 0) {
                    int col = index >>> 8;
                    x = plan.x + col % plan.width;
                    y = plan.y + (index & 255);
                    z = plan.z + col / plan.width;
                    if (!budget.reserve(x, z, bytes, existing)) return PacketTerrainStatus.NBT_LIMIT;
                }
                processed++;
                if ((i & 63) == 63 && System.nanoTime() >= deadline) break;
            }
            if (processed < total) return PacketTerrainStatus.CHECKING;

            return PacketTerrainStatus.RUNNING;
        }
    }

    private static final class Edit {

        TerrainPlan plan;
        final WorldServer world;
        final long id;
        final TerrainJournal journal;
        EntityPlayerMP player;
        TerrainJournal.Reader reader;
        boolean cancel, applied, borrowed;
        TileCheck checking;
        private final Cursor cursor = new Cursor();
        int action, ticks, processed, total, x, y, z;
        int cx = Integer.MIN_VALUE, cz;

        Edit(EntityPlayerMP player, long id, TerrainPlan plan) throws IOException {
            this.plan = plan;
            this.id = id;
            this.player = player;
            world = (WorldServer) player.worldObj;
            total = plan.count();
            if (plan.hasTiles()) {
                int[] paletteBytes = new int[plan.kind.length];
                var tiles = TileSnapshots.forPlayer(player);
                for (int i = 0; i < paletteBytes.length; i++) {
                    if (plan.kind[i] == 0) continue;
                    paletteBytes[i] = tiles.terrainBytes(plan.tileOperation(i, plan.x, plan.y, plan.z));
                    if (paletteBytes[i] < 0) throw new IllegalArgumentException("Invalid terrain template");
                }
                checking = new TileCheck(paletteBytes, ChunkNbtBudget.configured());
            }
            journal = new TerrainJournal();
        }

        void replay(EntityPlayerMP user, int mode) throws IOException {
            reader = journal.open();
            player = user;
            action = mode;
            total = journal.size();
            processed = 0;
            cancel = false;
        }

        void release() {
            if (!borrowed) return;
            borrowed = false;
            releaseChunk(world, cx, cz);
        }

        boolean load() {
            if (cx == (x >> 4) && cz == (z >> 4) && world.blockExists(x, y, z)) return true;
            release();
            cx = x >> 4;
            cz = z >> 4;
            var provider = world.theChunkProviderServer;
            if (!provider.chunkExists(cx, cz)) {
                if (!plan.generate
                        && (!(provider.currentChunkLoader instanceof AnvilChunkLoader loader)
                                || !loader.chunkExists(world, cx, cz))) return false;
                provider.loadChunk(cx, cz);
                borrowed = true;
            }
            return world.blockExists(x, y, z);
        }

        private long existingTiles() {
            x = checking.x;
            y = checking.y;
            z = checking.z;
            var provider = world.theChunkProviderServer;
            if (!provider.chunkExists(x >> 4, z >> 4)
                    && provider.currentChunkLoader instanceof AnvilChunkLoader loader
                    && !loader.chunkExists(world, x >> 4, z >> 4)) return 0;
            return load() ? ChunkTileUsage.existing(world, x, z) : -1;
        }

        int advance() throws IOException {
            if (cancel
                    || player.worldObj != world
                    || player.isDead
                    || !player.capabilities.isCreativeMode
                    || !player.canCommandSenderUseCommand(2, "dimensium")) return PacketTerrainStatus.STOPPED;
            long deadline = System.nanoTime() + 3500000;
            if (checking != null) {
                int result = checking.advance(plan, total, deadline, this::existingTiles);
                x = checking.x;
                y = checking.y;
                z = checking.z;
                processed = result == PacketTerrainStatus.CHECKING ? checking.processed : 0;
                if (result != PacketTerrainStatus.CHECKING) checking = null;
                return result;
            }
            var live = new ChunkTileUsage();
            for (int i = 0; i < 2048 && processed < total; i++) {
                int index;
                if (reader == null) index = cursor.next(plan);
                else {
                    reader.next();
                    index = reader.index;
                }
                int col = index >>> 8;
                x = plan.x + col % plan.width;
                y = plan.y + (index & 255);
                z = plan.z + col / plan.width;
                if (!load()) return PacketTerrainStatus.MISSING;
                Block old = world.getBlock(x, y, z);
                int meta = world.getBlockMetadata(x, y, z);
                int oldId = Block.getIdFromBlock(old);
                if (oldId < 0 || oldId > 65535 || meta < 0 || meta > 15) return PacketTerrainStatus.BLOCKED;
                int current = (oldId << 4) | meta;
                int slotIndex = plan.materialSlot(index);
                int selected = plan.materials[slotIndex];
                boolean special = plan.kind[slotIndex] != 0;
                boolean undoTile = special && action == PacketTerrain.UNDO && current == selected;
                boolean hasTile = old.hasTileEntity(meta) || world.getTileEntity(x, y, z) != null;
                if (hasTile && !undoTile && !(special && action == PacketTerrain.REDO && current == selected))
                    return PacketTerrainStatus.BLOCKED;
                int target = action == PacketTerrain.UNDO ? reader.value : selected;
                if (target != current) {
                    if (reader != null && current != (action == PacketTerrain.UNDO ? selected : reader.value))
                        return PacketTerrainStatus.BLOCKED;
                    Block block = Block.getBlockById(target >>> 4);
                    if (block == null || block.hasTileEntity(target & 15) != (special && !undoTile))
                        return PacketTerrainStatus.BLOCKED;
                    if (reader == null) journal.prepare(index, current);
                    if (special) {
                        var row = plan.tileOperation(slotIndex, x, y, z);
                        var op = undoTile ? new int[] {x, y, z, target >>> 4, target & 15} : row;
                        var tiles = TileSnapshots.forPlayer(player);
                        if (!tiles.replay(
                                world, java.util.Collections.singletonList(op), undoTile ? row : null, false, live))
                            return tiles.budgetFailure ? PacketTerrainStatus.NBT_LIMIT : PacketTerrainStatus.BLOCKED;
                    } else if (!world.setBlock(x, y, z, block, target & 15, 2)) return PacketTerrainStatus.BLOCKED;
                    if (reader == null) journal.commitCell();
                }
                processed++;
                if (System.nanoTime() >= deadline) break;
            }
            return processed == total ? PacketTerrainStatus.DONE : PacketTerrainStatus.RUNNING;
        }

        void report(int state) {
            int count = state == PacketTerrainStatus.RUNNING || state == PacketTerrainStatus.CHECKING
                    ? processed
                    : journal.size();
            PacketHandler.CHANNEL.sendTo(new PacketTerrainStatus(id, state, count, total).at(x, y, z), player);
        }

        void finish(int state) {
            try {
                release();
                if (reader != null) {
                    reader.close();
                    reader = null;
                }
                journal.finish();
            } catch (IOException error) {
                Dimensium.logger.error("Could not close terrain journal", error);
                state = PacketTerrainStatus.FAILED;
            }
            if (action == PacketTerrain.DATA) plan = plan.forReplay();
            if (action == PacketTerrain.DATA || state == PacketTerrainStatus.DONE)
                applied = action != PacketTerrain.UNDO;
            report(state);
        }

        void close() {
            try {
                release();
                if (reader != null) reader.close();
                journal.close();
            } catch (IOException error) {
                Dimensium.logger.warn("Could not remove terrain journal", error);
            }
        }
    }
}
