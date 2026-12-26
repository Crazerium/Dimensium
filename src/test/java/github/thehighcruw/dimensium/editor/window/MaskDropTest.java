/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.mask.AndNode;
import github.thehighcruw.dimensium.editor.tool.mask.BlockMask;
import github.thehighcruw.dimensium.editor.tool.mask.MaskFolder;
import github.thehighcruw.dimensium.editor.tool.mask.OrNode;
import org.junit.Test;

public class MaskDropTest {

    @Test
    public void cannotDropIntoSelfOrDescendants() {
        var parent = new AndNode();
        var nested = new OrNode();
        parent.children.add(nested);
        nested.children.add(new BlockMask(1, 0));
        assertTrue(MaskDrop.contains(parent, parent.children));
        assertTrue(MaskDrop.contains(parent, nested.children));
        assertFalse(MaskDrop.contains(nested, parent.children));
        assertFalse(MaskDrop.contains(parent, new AndNode().children));

        var folder = new MaskFolder("root");
        var child = new MaskFolder("child");
        folder.entries.add(child);
        assertTrue(MaskDrop.contains(folder, child.entries));
        assertTrue(MaskDrop.contains(folder, folder.entries));
        assertFalse(MaskDrop.contains(child, folder.entries));
    }
}
