/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ClientEditHistoryTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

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
}
