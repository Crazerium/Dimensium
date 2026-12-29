/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.mask;

import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import net.minecraft.world.World;

public class ToolMask implements MaskEntry {

    private String name;
    private MaskNode root;
    private MaskRole role = MaskRole.BOTH;

    public ToolMask(String name) {
        this.name = name;
        this.root = new AndNode();
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void setName(String name) {
        this.name = name;
    }

    public MaskNode getRoot() {
        return root;
    }

    public void setRoot(MaskNode root) {
        this.root = root;
    }

    public MaskRole getRole() {
        return role;
    }

    public void setRole(MaskRole role) {
        this.role = role;
    }

    public boolean test(World world, Vec3DInt coord) {
        return root == null || root.test(world, coord);
    }

    // Only extract mandatory NOT Air conjuncts. Removing a term under OR or NOT changes its meaning.
    public boolean sourceNonAir() {
        return role == MaskRole.BOTH && containsNonAir(root);
    }

    private static boolean containsNonAir(MaskNode n) {
        if (n instanceof AndNode and) {
            for (var child : and.children) if (containsNonAir(child)) return true;
        }
        return n instanceof NotNode
                && n.children().size() == 1
                && n.children().get(0) instanceof BlockMask block
                && block.blockId == 0;
    }

    private static MaskNode withoutNonAir(MaskNode node) {
        if (!(node instanceof AndNode and)) return containsNonAir(node) ? null : node;
        var remaining = new AndNode();
        for (var child : and.children) {
            var term = withoutNonAir(child);
            if (term != null) remaining.children.add(term);
        }
        return remaining.children.isEmpty() ? null : remaining;
    }

    public ToolMask pasteDestination() {
        if (!sourceNonAir()) return this;
        var destination = withoutNonAir(root);
        if (destination == null) return null;
        var mask = new ToolMask(name);
        mask.root = destination;
        mask.role = MaskRole.DESTINATION;
        return mask;
    }

    public String toMaskString() {
        return root == null ? "(empty)" : nodeToString(root);
    }

    private String nodeToString(MaskNode node) {
        if (!node.isLogic()) return node.displayName();
        StringBuilder sb = new StringBuilder(node.displayName()).append("{");
        for (int i = 0; i < node.children().size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(nodeToString(node.children().get(i)));
        }
        return sb.append("}").toString();
    }
}
