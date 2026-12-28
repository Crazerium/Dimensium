/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.network;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.history.SourceGuard;
import github.thehighcruw.dimensium.editor.history.TileArchive;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileSnapshots;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.network.PacketBuffer;
import org.junit.Test;

public class TileArchivePacketTest {

    @Test
    public void fragmentsFitPayloadAndOnlyCompleteInOrder() throws Exception {
        byte[] archive = new byte[8 * 1024 * 1024 + 1];
        new java.util.Random(23).nextBytes(archive);
        List<PacketTileArchive> packets = new ArrayList<>();
        PacketTileArchive.split(11, 16385, archive, true, packets::add);
        PacketTileArchive.Receiver receiver = new PacketTileArchive.Receiver();
        assertNull(receiver.receive(packets.get(1)));
        byte[] decoded = null;
        for (PacketTileArchive p : packets) {
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            p.encode(buf);
            assertTrue(buf.readableBytes() < 32767);
            PacketTileArchive next = new PacketTileArchive.Download();
            next.decode(buf);
            assertNull(decoded);
            decoded = receiver.receive(next);
            buf.release();
        }
        assertArrayEquals(archive, decoded);
    }

    @Test
    public void wireKeepsTransformsAndCutPreconditions() throws Exception {
        List<int[]> ops = Arrays.asList(
                new int[] {10, 1, 2, 4512, 15, 381, 12},
                new int[] {11, 1, 2, 4512, 15, 381, 0x7ffffff0},
                new int[] {12, 1, 2, 0, 0, 543, 49},
                new int[] {13, 1, 2, 0, 0, 0, TileSnapshots.FORCE_ERASE},
                new int[] {13, 1, 2, 30, 0, 65, 0x40000040, 35, 15},
                new int[] {3, 4, 5, 12, 0, -70},
                new int[] {7, 8, 9, 13, 1, 25, 0x40000040, 3},
                new int[] {7, 8, 10, 13, 1, 25, 0, 4},
                new int[] {8, 8, 10, 13, 1, 25, 6, 3, 111, 1},
                new int[] {9, 8, 10, 13, 1, 25, 7, 5, 0, 0},
                new int[] {0, 0, 0, 1, 0});
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        PacketBlockList.encodeBlocks(buf, ops);
        List<int[]> decoded = PacketBlockList.decodeBlocks(buf);
        for (int i = 0; i < ops.size(); i++) assertArrayEquals(ops.get(i), decoded.get(i));
        buf.release();
    }

    @Test
    public void keepExistingRechecksAirWithoutChangingMaterialOrLinks() throws Exception {
        var ops = Arrays.asList(
                new int[] {0, 24, 1, 1, 0},
                new int[] {8, 27, 19, 99, 3, 111},
                new int[] {-8, 20, 19, 99, 2, 112, 0x40000040},
                new int[] {6, 3, 1, 1024, 32768, 123, 8, 7});
        var guarded = new java.util.ArrayList<int[]>();
        for (var op : ops) guarded.add(SourceGuard.expectAir(op));
        var buf = new PacketBuffer(Unpooled.buffer());
        try {
            PacketBlockList.encodeBlocks(buf, guarded);
            var decoded = PacketBlockList.decodeBlocks(buf);
            for (int i = 0; i < ops.size(); i++) {
                org.junit.Assert.assertTrue(SourceGuard.guarded(decoded.get(i)));
                assertArrayEquals(guarded.get(i), decoded.get(i));
                assertArrayEquals(ops.get(i), SourceGuard.placement(decoded.get(i)));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void recoverOnlyOnceWithinTheOriginalRangeAndConnection() {
        SnapshotRecovery.clear();
        byte[] data = {7, 8};
        SnapshotRecovery.remember(123, 3, data);
        assertNull(SnapshotRecovery.take(122));
        assertNull(SnapshotRecovery.take(126));
        assertSame(data, SnapshotRecovery.take(125).bytes().get());
        assertNull(SnapshotRecovery.take(123));
        SnapshotRecovery.remember(123, 3, data);
        SnapshotRecovery.remember(123, 3, new byte[0]);
        assertNull(SnapshotRecovery.take(124));
        SnapshotRecovery.remember(123, 3, data);
        SnapshotRecovery.clear();
        assertNull(SnapshotRecovery.take(124));
    }

    @Test
    public void partialCaptureIsIndependentOfNbtPermissionAndKeepsHandleOrder() throws Exception {
        var cells = new java.util.BitSet();
        cells.set(65535);
        for (boolean trusted : new boolean[] {false, true}) {
            var req = PacketCaptureRequest.slice(-1, Vec3DInt.ZERO, cells, 32, 40, trusted);
            req.partial = true;
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            try {
                req.encode(buf);
                var actual = new PacketCaptureRequest();
                actual.decode(buf);
                assertTrue(actual.partial);
                assertEquals(trusted, actual.trusted);
                assertEquals(cells, actual.cells);
                var ops = Arrays.asList(
                        new int[] {0, 1, 2, 4, 0, 32},
                        new int[] {0, 1, 3, 45, 0, -1},
                        new int[] {0, 1, 4, 4, 1, 33},
                        new int[] {0, 1, 5, 50, 0, 0, TileMaterial.EMPTY_FIXTURE});
                PacketBlockList.encodeBlocks(buf, ops);
                var result = PacketBlockList.decodeBlocks(buf);
                for (int i = 0; i < ops.size(); i++) assertArrayEquals(ops.get(i), result.get(i));
            } finally {
                buf.release();
            }
        }
    }

    @Test
    public void omissionsFitOnePacketAndKeepTheHighestHandle() throws Exception {
        var omitted = new java.util.BitSet();
        omitted.set(0);
        omitted.set(TileArchive.MAX_TILES - 1);
        var buf = new PacketBuffer(Unpooled.buffer());
        new PacketOmittedTiles(42, TileArchive.MAX_TILES, omitted).encode(buf);
        assertTrue(buf.readableBytes() < 32767);
        var decoded = new PacketOmittedTiles();
        decoded.decode(buf);
        assertEquals(omitted, decoded.omitted);
        buf.release();
    }

    @Test
    public void rollbackFlagTravelsOnlyOnFinalPlacementChunk() throws Exception {
        for (boolean last : new boolean[] {false, true})
            for (boolean paste : new boolean[] {false, true}) {
                var packet = new PacketBlockList(
                        java.util.Collections.singletonList(new int[] {1, 2, 3, 1, 0}), "paste", 9, last, false);
                packet.placement = paste;
                var buf = new PacketBuffer(Unpooled.buffer());
                packet.encode(buf);
                var other = new PacketBlockList();
                other.decode(buf);
                assertEquals(last && paste, other.placement);
                buf.release();
            }
    }
}
