/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.network.PacketTerrain;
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
        var plan = make(2048, 2048, 256, false);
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
}
