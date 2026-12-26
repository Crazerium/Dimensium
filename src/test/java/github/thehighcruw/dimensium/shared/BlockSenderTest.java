/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.shared;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.ServerEditQueue;
import github.thehighcruw.dimensium.network.PacketBlockList;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import org.junit.Test;

public class BlockSenderTest {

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
}
