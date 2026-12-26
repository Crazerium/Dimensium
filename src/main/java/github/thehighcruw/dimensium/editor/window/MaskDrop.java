/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import github.thehighcruw.dimensium.editor.tool.mask.LogicNode;
import github.thehighcruw.dimensium.editor.tool.mask.MaskEntry;
import github.thehighcruw.dimensium.editor.tool.mask.MaskFolder;
import github.thehighcruw.dimensium.editor.tool.mask.MaskNode;
import java.util.List;

/** Reject moving an element into itself or a descendant before removing it from its parent. */
final class MaskDrop {

    private MaskDrop() {}

    static boolean contains(MaskNode root, List<MaskNode> destination) {
        if (!(root instanceof LogicNode group)) return false;
        if (group.children == destination) return true;
        for (var child : group.children) if (contains(child, destination)) return true;
        return false;
    }

    static boolean contains(MaskEntry root, List<MaskEntry> destination) {
        if (!(root instanceof MaskFolder folder)) return false;
        if (folder.entries == destination) return true;
        for (var child : folder.entries) if (contains(child, destination)) return true;
        return false;
    }
}
