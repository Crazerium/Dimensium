/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.shared.SelectionState;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ClientEditHistoryTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void cancellingBulkEditKeepsOnlyAppliedBlocksInBothDirections() {
        int[][] before = {{3, 10, 5, 0, 0}, {3, 11, 5, 35, 7}, {3, 12, 5, 1, 0}};
        int[][] after = {{3, 10, 5, 1, 0}, {3, 11, 5, 35, 14}, {3, 12, 5, 0, 0}};
        ClientEditHistory.Entry unrelated = new ClientEditHistory.Entry("Shape", before, after);
        List<ClientEditHistory.Entry> history =
                Arrays.asList(new ClientEditHistory.Entry("Paste", before, after, 42), unrelated);
        assertFalse(ClientEditHistory.trimCancelledEntry(history, 41, 2, 3));
        assertFalse(ClientEditHistory.trimCancelledEntry(history, 42, 2, 4));
        assertTrue(ClientEditHistory.trimCancelledEntry(history, 42, 2, 3));
        assertSame(unrelated, history.get(1));
        assertFalse(ClientEditHistory.trimCancelledEntry(history, 42, 1, 3));
        ClientEditHistory.Entry kept = history.get(0);
        assertEquals("Paste", kept.action());
        assertArrayEquals(new int[][] {before[0], before[1]}, kept.before());
        assertArrayEquals(new int[][] {after[0], after[1]}, kept.after());
    }

    @Test
    public void failedSaveDoesNotTruncateThePreviousRecoveryCopy() throws Exception {
        Path target = folder.getRoot().toPath().resolve("test.cut.dblueprint");
        ClientEditHistory.replaceFile(target, out -> out.write(42));
        assertThrows(
                IOException.class,
                () -> ClientEditHistory.replaceFile(target, out -> {
                    out.write(17);
                    throw new IOException("interrupted write");
                }));
        assertArrayEquals(new byte[] {42}, Files.readAllBytes(target));
        assertEquals(1, folder.getRoot().list().length);
        ClientEditHistory.replaceFile(target, out -> out.write(23));
        assertArrayEquals(new byte[] {23}, Files.readAllBytes(target));
    }

    @Test
    public void sessionTileHandlesAreNeverWrittenToTheWorldHistory() throws IOException {
        int[][] stone = {{1, 2, 3, 1, 0}};
        int[][] tile = {{1, 2, 3, 124, 3, 12}};
        List<ClientEditHistory.Entry> entries = Arrays.asList(
                new ClientEditHistory.Entry("Paste", stone, tile),
                new ClientEditHistory.Entry("Remove", tile, stone),
                new ClientEditHistory.Entry("Fill", stone, stone));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ClientEditHistory.writeHistory(bytes, entries, 1);
        try (DataInputStream in =
                new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes.toByteArray())))) {
            assertEquals(-1, in.readInt());
            assertEquals(1, in.readInt());
            assertEquals(4, in.readInt());
            assertEquals('F', in.readUnsignedByte());
        }
    }

    @Test
    public void savedHistoryExcludesSelectionStepsAndKeepsWorldRedoPointer() throws IOException {
        ClientEditHistory.Entry selection = new ClientEditHistory.Entry(
                "Select", null, null, 0, new SelectionState.Delta(new long[0], new long[] {42L}));
        int[][] blocks = {{0, 60, 2, 1, 0}};
        List<ClientEditHistory.Entry> entries = Arrays.asList(
                selection,
                new ClientEditHistory.Entry("A", blocks, blocks),
                selection,
                new ClientEditHistory.Entry("B", blocks, blocks),
                selection);
        for (int pointer = -1; pointer < entries.size(); pointer++) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ClientEditHistory.writeHistory(bytes, entries, pointer);
            try (DataInputStream in =
                    new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes.toByteArray())))) {
                assertEquals(pointer < 1 ? -1 : pointer < 3 ? 0 : 1, in.readInt());
                assertEquals(2, in.readInt());
                for (int name : new int[] {'A', 'B'}) {
                    assertEquals(1, in.readInt());
                    assertEquals(name, in.readUnsignedByte());
                    for (int array = 0; array < 2; array++) {
                        assertEquals(1, in.readInt());
                        for (int value : blocks[0]) assertEquals(value, in.readInt());
                    }
                }
                assertEquals(-1, in.read());
            }
        }
    }
}
