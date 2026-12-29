/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.network.PacketTerrain;
import github.thehighcruw.dimensium.network.PacketTerrainStatus;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.BitSet;
import net.minecraft.network.PacketBuffer;
import org.junit.Test;

public class TerrainTest {

    private TerrainPlan make(int w, int d, int h, boolean fill) {
        var levels = new byte[w * d];
        Arrays.fill(levels, (byte) (h - 1));
        return new TerrainPlan(-33, 0, 15, w, d, h, fill, false, new int[] {16, 32}, new int[] {75, 25}, levels);
    }

    @Test
    public void twoKFullHeightUsesFourMiBAndVisitsEachColumnOnce() {
        var plan = make(2048, 2048, 256, true);
        assertEquals(4194304, plan.levels.length);
        assertEquals(1073741824, plan.count());
        var seen = new BitSet(plan.levels.length);
        for (int i = 0; i < plan.slots(); i++) {
            int c = plan.column(i);
            if (c < 0) continue;
            assertTrue(c < plan.levels.length);
            assertFalse(seen.get(c));
            seen.set(c);
        }
        assertEquals(plan.levels.length, seen.cardinality());
        assertEquals(4194304, make(2048, 2048, 256, false).count());
    }

    @Test
    public void historyReleaseUsesOnlyTheTransactionIdAndAction() throws Exception {
        var buf = new PacketBuffer(Unpooled.buffer());
        try {
            new PacketTerrain(71942L, PacketTerrain.FORGET).encode(buf);
            assertEquals(9, buf.readableBytes());
            var decoded = new PacketTerrain();
            decoded.decode(buf);
            assertEquals(0, buf.readableBytes());
            buf.clear();
            decoded.encode(buf);
            assertEquals(71942L, buf.readLong());
            assertEquals(PacketTerrain.FORGET, buf.readUnsignedByte());
        } finally {
            buf.release();
        }
    }

    @Test
    public void invalidRegionAndLevelRejected() {
        assertFalse(TerrainPlan.valid(0, 1, 0, 2048, 2048, 256));
        assertFalse(TerrainPlan.valid(Integer.MAX_VALUE, 0, 0, 1, 1, 1));
        assertFalse(TerrainPlan.valid(0, 0, 0, 2049, 10, 1));
        var plan = make(1, 1, 5, false);
        plan.levels[0] = 5;
        assertThrows(IllegalArgumentException.class, plan::count);
    }

    @Test
    public void fragmentsFitForgePayload() throws Exception {
        checkPackets(make(2048, 2048, 256, false));
    }

    private void checkPackets(TerrainPlan plan) throws Exception {
        for (int i = 0; i < plan.levels.length; i += PacketTerrain.PART) {
            var buf = new PacketBuffer(Unpooled.buffer());
            try {
                new PacketTerrain(101, plan, i).encode(buf);
                assertTrue(buf.readableBytes() < 32767);
                var decoded = new PacketTerrain();
                decoded.decode(buf);
                assertEquals(0, buf.readableBytes());
                var encoded = new PacketBuffer(Unpooled.buffer());
                try {
                    decoded.encode(encoded);
                    buf.readerIndex(0);
                    assertTrue(io.netty.buffer.ByteBufUtil.equals(buf, encoded));
                } finally {
                    encoded.release();
                }
            } finally {
                buf.release();
            }
        }
    }

    @Test
    public void replayReadsOnlyModifiedCellsInOrderAndIsRepeatable() throws Exception {
        var plan = make(2048, 2048, 256, true);
        try (var log = new TerrainJournal()) {
            for (int i = 0; i < 10000; i++) {
                log.prepare(i, 0);
                log.commitCell();
            }
            log.prepare(13070, 49);
            log.commitCell();
            log.prepare(1073741823, 15);
            log.commitCell();
            log.prepare(42, 16); // failed world write, no commit
            assertEquals(10002, log.size());
            for (int pass = 0; pass < 2; pass++) {
                try (var in = log.open()) {
                    for (int i = 0; i < 10000; i++) {
                        in.next();
                        assertEquals(i, in.index);
                        assertEquals(0, in.value);
                        assertEquals(plan.material(i), plan.material(in.index));
                    }
                    in.next();
                    assertEquals(13070, in.index);
                    assertEquals(49, in.value);
                    in.next();
                    assertEquals(1073741823, in.index);
                    assertEquals(15, in.value);
                }
            }
        }
    }

    @Test
    public void fullMixedPaletteFitsOnWireAndRetainsTemplatesDuringReplay() throws Exception {
        int[] materials = new int[256], weights = new int[256], detail = new int[256], kind = new int[256];
        for (int i = 0; i < 256; i++) {
            materials[i] = (i + 1) << 4;
            weights[i] = i % 100 + 1;
            detail[i] = i + 1000;
            kind[i] = TerrainPlan.SNAPSHOT;
        }
        detail[0] = 0xfff00005;
        kind[0] = TileMaterial.SHAPE;
        var plan =
                new TerrainPlan(0, 0, 0, 256, 256, 1, false, false, materials, weights, new byte[65536], detail, kind);
        checkPackets(plan);
        var replay = plan.forReplay();
        assertArrayEquals(new int[] {1, 2, 3, 1, 0, 0xfff00005, TileMaterial.SHAPE}, replay.tileOperation(0, 1, 2, 3));
        assertArrayEquals(new int[] {2, 3, 4, 256, 0, 1255}, replay.tileOperation(255, 2, 3, 4));
        for (int i = 0; i < 1024; i++) assertEquals(plan.materialSlot(i), replay.materialSlot(i));
    }

    @Test(expected = IllegalArgumentException.class)
    public void terrainRejectsHistoryHandlesFromClient() {
        new TerrainPlan(
                0, 0, 0, 1, 1, 1, false, false, new int[] {16}, new int[] {1}, new byte[1], new int[] {-1}, new int[] {
                    TerrainPlan.SNAPSHOT
                });
    }

    @Test
    public void compactTerrainUndoChecksTheOriginalColorNotAHandle() {
        var state =
                new TileSnapshots.State(null, 0, TileSnapshots.LITTLE, TileMaterial.colorTag(0x123456), Vec3DInt.ZERO);
        assertTrue(TileSnapshots.matchesCompactColor(state, 0x123456));
        assertFalse(TileSnapshots.matchesCompactColor(state, 0x123457));
        assertFalse(TileSnapshots.matchesCompactColor(null, 0x123456));
        state.data.getCompoundTag("t0").setString("block", "minecraft:stone");
        assertFalse(TileSnapshots.matchesCompactColor(state, 0x123456));
    }

    @Test
    public void existingTerrainDataCountsOnlyAgainstItsOwnChunkOnce() {
        var budget = new ChunkNbtBudget(100);
        assertTrue(budget.reserve(-1, 0, 6, () -> 90));
        assertTrue(budget.reserve(-16, 1, 4, () -> {
            throw new AssertionError("chunk measured twice");
        }));
        assertFalse(budget.reserve(-1, 1, 1, () -> 0));
        assertTrue(budget.reserve(0, 0, 100, () -> 0));
        assertFalse(budget.reserve(0, 16, 1, () -> -1));
    }

    @Test
    public void terrainBudgetRejectsDenseTilesBeforeTheWriteCursorMoves() {
        var plan = make(32, 32, 16, true);
        int total = plan.count();
        var write = new TerrainQueue.Cursor();
        var check = new TerrainQueue.TileCheck(new int[] {512, 512}, new ChunkNbtBudget(64 * 1024));
        int result;
        do {
            result = check.advance(plan, total, Long.MIN_VALUE);
        } while (result == PacketTerrainStatus.CHECKING);
        assertEquals(PacketTerrainStatus.NBT_LIMIT, result);
        assertEquals(0, write.next(plan));
        assertEquals(-32, check.x >> 4 << 4);
        assertEquals(15, check.z);
        assertEquals(0, check.y);
    }

    @Test
    public void terrainPreflightSpansTicksWithoutConsumingWritePositions() {
        var plan = make(32, 32, 16, true);
        int total = plan.count();
        var check = new TerrainQueue.TileCheck(new int[] {0, 32}, new ChunkNbtBudget(256 * 1024));
        assertEquals(PacketTerrainStatus.CHECKING, check.advance(plan, total, Long.MAX_VALUE));
        assertEquals(8192, check.processed);
        assertEquals(PacketTerrainStatus.RUNNING, check.advance(plan, total, Long.MAX_VALUE));
        assertEquals(total, check.processed);
        var write = new TerrainQueue.Cursor();
        var seen = new java.util.BitSet();
        for (int i = 0; i < total; i++) seen.set(write.next(plan));
        assertEquals(total, seen.cardinality());
    }
}
