/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import static org.junit.Assert.*;

import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class EditorFilesTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void migrationNeverOverwritesOrRestoresDeletedHistory() throws Exception {
        var old = folder.newFolder("old").toPath();
        var target = folder.newFolder("new").toPath();
        Files.createDirectories(old.resolve("player"));
        Files.write(old.resolve("player/test.dat"), new byte[] {1, 2});
        Files.write(old.resolve("other"), new byte[] {3});
        Files.write(target.resolve("other"), new byte[] {4});
        EditorFiles.migrate(old, target);
        assertArrayEquals(new byte[] {1, 2}, Files.readAllBytes(target.resolve("player/test.dat")));
        assertArrayEquals(new byte[] {4}, Files.readAllBytes(target.resolve("other")));
        Files.delete(target.resolve("player/test.dat"));
        EditorFiles.migrate(old, target);
        assertFalse(Files.exists(target.resolve("player/test.dat")));
        assertTrue(Files.exists(old.resolve("player/test.dat")));
    }
}
