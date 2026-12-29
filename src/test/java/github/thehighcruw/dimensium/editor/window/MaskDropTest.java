/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import static org.junit.Assert.*;

import github.thehighcruw.dimensium.editor.tool.mask.AndNode;
import github.thehighcruw.dimensium.editor.tool.mask.BlockMask;
import github.thehighcruw.dimensium.editor.tool.mask.MaskFolder;
import github.thehighcruw.dimensium.editor.tool.mask.MaskRole;
import github.thehighcruw.dimensium.editor.tool.mask.NotNode;
import github.thehighcruw.dimensium.editor.tool.mask.OrNode;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import org.junit.Test;

public class MaskDropTest {

    @Test
    public void pasteExtractsOnlyMandatorySourceAirChecks() {
        var mask = new ToolMask("compound");
        var nonAir = new NotNode();
        nonAir.children.add(new BlockMask(0, -1));
        mask.getRoot().children().add(nonAir);
        assertNull(mask.pasteDestination());
        var other = new OrNode();
        other.children.add(nonAir);
        other.children.add(new BlockMask(1, -1));
        mask.getRoot().children().add(other);
        var target = mask.pasteDestination().getRoot();
        assertEquals(1, target.children().size());
        assertSame(other, target.children().get(0));
        assertEquals(2, mask.getRoot().children().size());
        mask.setRole(MaskRole.DESTINATION);
        assertSame(mask, mask.pasteDestination());
        mask.setRole(MaskRole.BOTH);
        mask.setRoot(other);
        assertFalse(mask.sourceNonAir());
    }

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
