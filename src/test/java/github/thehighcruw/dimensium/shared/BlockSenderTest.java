/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.ServerEditQueue;
import github.thehighcruw.dimensium.network.PacketBlockList;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import org.junit.Test;

public class BlockSenderTest {

    @Test
    public void chainedOperatorRequiresOneFullAcknowledgementInItsOwnSession() throws Exception {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        assertFalse(BlockSender.submitOperator(java.util.Collections.emptyList(), "test", calls::incrementAndGet));
        var field = BlockSender.class.getDeclaredField("session");
        field.setAccessible(true);
        var current = (BlockSender.Session) field.get(null);
        try {
            var rows = java.util.Arrays.asList(new int[] {1, 4, 3, 5, 0}, new int[] {2, 4, 3, 5, 0});
            for (int id : new int[] {-1, -2, -3}) {
                current.onApplied.put(id, (tx, applied) -> calls.incrementAndGet());
                current.awaitingCompletion.put(id, rows);
            }
            BlockSender.applied(-1, 1);
            BlockSender.applied(-1, 2);
            assertEquals(0, calls.get());
            BlockSender.applied(-2, 2);
            BlockSender.applied(-2, 2);
            assertEquals(1, calls.get());
            BlockSender.reset();
            BlockSender.applied(-3, 2);
            assertEquals(1, calls.get());
        } finally {
            for (int id : new int[] {-1, -2, -3}) {
                current.onApplied.remove(id);
                current.awaitingCompletion.remove(id);
            }
            field.set(null, current);
        }
    }

    @Test
    public void tileHandlesSurviveChunkingAndWireRoundTrip() throws Exception {
        BlockSender.Session session = new BlockSender.Session();
        List<int[]> ops = new ArrayList<>();
        for (int i = 0; i < 3200; i++)
            ops.add(
                    i % 4 == 0
                            ? new int[] {i, 60, 8, 121, 3, i + 1, 0x40000040, 1 + i / 4}
                            : i % 4 == 1
                                    ? new int[] {i, 60, 8, 121, 3, i + 1, 0, 1 + i / 4}
                                    : i % 4 == 2
                                            ? new int[] {i, 60, 8, 121, 3, i + 1, 0x40000040}
                                            : new int[] {i, 60, 8, 121, 3, i + 1});
        session.stageChunks(ops, "Move", 33, false);
        int n = 0;
        for (PacketBlockList packet : session.packets) {
            ByteBuf buf = Unpooled.buffer();
            try {
                packet.toBytes(buf);
                assertTrue(buf.readableBytes() + 1 < 32767);
                PacketBlockList decoded = new PacketBlockList();
                decoded.fromBytes(buf);
                for (int[] row : decoded.blocks) assertArrayEquals(ops.get(n++), row);
                assertEquals(n == ops.size(), decoded.isFinalChunk);
            } finally {
                buf.release();
            }
        }
        assertEquals(3200, n);
    }

    @Test
    public void largePasteFitsMinecraftPayloadsAndKeepsOneTransaction() {
        BlockSender.Session session = new BlockSender.Session();
        List<int[]> ops = new ArrayList<>();
        for (int i = 0; i < 27000; i++) ops.add(new int[] {i / 900, i / 30 % 30, i % 30, 1, 0});
        session.stageChunks(ops, "Paste", 42, false);

        List<int[]> ordered = session.pendingAfterOps.get(42);
        assertEquals(new java.util.HashSet<>(ops), new java.util.HashSet<>(ordered));
        var visited = new java.util.HashSet<Long>();
        long previous = Long.MIN_VALUE;
        for (var op : ordered) {
            long section = ServerEditQueue.sectionKey(op);
            if (section != previous) assertTrue(visited.add(section));
            previous = section;
        }
        int count = 0;
        for (PacketBlockList packet : session.packets) {
            assertEquals(42, packet.transactionId);
            assertFalse(packet.skipHistory);
            ByteBuf buffer = Unpooled.buffer();
            try {
                buffer.writeByte(0); // FML message discriminator
                packet.toBytes(buffer);
                byte[] payload = new byte[buffer.readableBytes()];
                buffer.readBytes(payload);
                new C17PacketCustomPayload("dimensium", payload);
            } finally {
                buffer.release();
            }
            for (int[] op : packet.blocks) assertArrayEquals(ordered.get(count++), op);
            assertEquals(count == ops.size(), packet.isFinalChunk);
        }
        assertEquals(ops.size(), count);
    }

    @Test
    public void mixedStackKeepsSectionsTogetherAndHistoryInPacketOrder() {
        var ops = new ArrayList<int[]>();
        for (int i = 0; i < 2048; i++) {
            for (int x : new int[] {0, -16}) {
                int[] op = {x + (i & 15), i >> 8, (i >> 4) & 15, 1, i == 127 ? 31 : 0};
                if (i == 400) op = new int[] {x, i >> 8, (i >> 4) & 15, 121, 3, 5};
                ops.add(op);
            }
        }
        var session = new BlockSender.Session();
        session.stageChunks(ops, "Stack", 7, false);
        var history = session.pendingAfterOps.get(7);
        int n = 0;
        for (var packet : session.packets) {
            for (var row : packet.blocks) {
                assertArrayEquals(ops.get((n % 2048) * 2 + n / 2048), row);
                assertArrayEquals(history.get(n++), row);
            }
        }
        assertEquals(ops.size(), n);
    }

    @Test
    public void undoWithPartialLastPacketDoesNotCreateAnotherHistoryEntry() {
        BlockSender.Session session = new BlockSender.Session();
        List<int[]> ops = new ArrayList<>();
        for (int i = 0; i < 1501; i++) ops.add(new int[] {i, 1, 1, 0, 0});
        session.stageChunks(ops, "", 3, true);
        assertTrue(session.pendingAfterOps.isEmpty());
        assertEquals(2, session.packets.size());
        assertFalse(session.packets.remove().isFinalChunk);
        PacketBlockList last = session.packets.remove();
        assertTrue(last.skipHistory);
        assertTrue(last.isFinalChunk);
        assertEquals(1, last.blocks.size());
    }

    @Test
    public void guardedCopiesFitPacketsAndKeepTheGroupInHistory() {
        var session = new BlockSender.Session();
        List<int[]> rows = new ArrayList<>();
        for (int i = 0; i < 1800; i++) rows.add(new int[] {i, 3, 10, 5, 0, 17, 0x40000040, i + 1, 36, 1});
        session.stageChunks(rows, "Move", 54, false);
        int count = 0;
        for (var packet : session.packets) {
            var buf = Unpooled.buffer();
            try {
                packet.toBytes(buf);
                assertTrue(buf.readableBytes() + 1 < 32767);
                count += packet.blocks.size();
            } finally {
                buf.release();
            }
        }
        assertEquals(rows.size(), count);
        var history = session.pendingAfterOps.get(54);
        for (int i = 0; i < rows.size(); i++)
            assertArrayEquals(java.util.Arrays.copyOf(rows.get(i), 8), history.get(i));
    }

    @Test
    public void missingArchiveMustMatchPendingSourceOrDestinationAtRejectedCell() {
        var session = new BlockSender.Session();
        var at = Vec3DInt.from(4, 64, -19);
        var other = Vec3DInt.from(3, 64, -19);
        session.stageChunks(
                java.util.Arrays.asList(
                        new int[] {4, 64, -19, 1, 0, 752, 0, 271, 14},
                        new int[] {3, 64, -19, 0, 0, 0, 0, 731, 13},
                        new int[] {5, 64, -19, 1, 0, 92, 0, 3, 471, 1},
                        new int[] {6, 64, -19, 0, 0, 777, 49},
                        new int[] {7, 64, -19, 1, 0, 499, 50}),
                "Move",
                127,
                false);
        assertTrue(session.references(127, 752, at));
        assertTrue(session.references(127, 271, at));
        assertTrue(session.references(127, 731, other));
        assertTrue(session.references(127, 471, Vec3DInt.from(5, 64, -19)));
        assertTrue(session.references(127, 777, Vec3DInt.from(6, 64, -19)));
        assertFalse(session.references(127, 499, Vec3DInt.from(7, 64, -19)));
        assertFalse(session.references(127, 271, other));
        assertFalse(session.references(128, 752, at));
        assertFalse(session.references(127, 0, at));
        var after = session.finishPreflight(127);
        assertTrue(session.pendingSources.isEmpty());
        assertFalse(session.references(127, 271, at));
        for (int[] row : after) assertTrue(row.length <= 8);
    }

    @Test
    public void forceModeLeavesCheckedCutsAndSourceGuardsAlone() {
        var plain = new int[] {1, 2, 3, 5, 1};
        var erase = new int[] {1, 2, 3, 0, 0};
        var cut = new int[] {2, 3, 4, 0, 0, 42, 49};
        var rows = BlockSender.forcePlainEdits(java.util.Arrays.asList(plain, erase, cut));
        assertEquals(55, rows.get(0)[6]);
        assertEquals(53, rows.get(1)[6]);
        assertSame(cut, rows.get(2));
        assertEquals(5, plain.length);
        var guarded = java.util.Arrays.asList(plain, new int[] {2, 3, 4, 0, 0, 0, 0, 42, 0, 1});
        assertSame(guarded, BlockSender.forcePlainEdits(guarded));
    }
}
