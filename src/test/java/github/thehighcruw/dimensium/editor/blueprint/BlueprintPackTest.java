/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.blueprint;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Paths;
import org.junit.Test;

public class BlueprintPackTest {

    @Test
    public void restrictPackEntries() throws IOException {
        var root = Paths.get("library").toAbsolutePath();
        assertEquals(root.resolve("дом/B.dblueprint.png"), BlueprintPack.checked(root, "дом/B.dblueprint.png"));
        for (String invalid : new String[] {
            "../B.dblueprint",
            "a/../../B.dblueprint",
            "C:/B.dblueprint",
            "B.jar",
            "a\\B.dblueprint",
            "/B.dblueprint",
            "B.dblueprint:bad.dblueprint"
        }) assertThrows(IOException.class, () -> BlueprintPack.checked(root, invalid));
    }
}
