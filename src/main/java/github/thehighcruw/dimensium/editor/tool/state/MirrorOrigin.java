/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.KeyConstants;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaMirror;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import imgui.ImGui;
import net.minecraft.block.Block;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import org.lwjgl.input.Mouse;

/** A block-centred reflection plane. The handle moves a draft until confirmation. */
public final class MirrorOrigin {

    public static final MirrorOrigin PASTE = new MirrorOrigin(), MOVE = new MirrorOrigin(), SCULPT = new MirrorOrigin();
    private Vec3DInt origin, draft;
    public final TranslationGizmo arrows = new TranslationGizmo();
    private int axes;

    public static MirrorOrigin current() {
        if (ClipboardPlacementState.INSTANCE.active) return PASTE;
        Tool tool = DimensiumEditorMode.INSTANCE.getSelectedTool();
        if (tool == Tool.MOVE && MoveToolState.INSTANCE.active) return MOVE;
        if (tool == Tool.SCULPT_DRAW) return SCULPT;
        return null;
    }

    public static MirrorOrigin editing() {
        var active = current();
        return active != null && active.draft != null ? active : null;
    }

    public static void reset() {
        for (var item : new MirrorOrigin[] {PASTE, MOVE, SCULPT}) item.clear();
    }

    public void clear() {
        cancel();
        origin = null;
        axes = 0;
    }

    public boolean enabled() {
        return axes != 0 && origin != null;
    }

    public Vec3DDouble point() {
        var pos = draft == null ? origin : draft;
        return pos == null ? null : pos.toDouble().plus(.5);
    }

    public void cancel() {
        draft = null;
        arrows.reset();
    }

    public void confirm() {
        if (draft == null) return;
        origin = draft;
        cancel();
        refresh();
    }

    private void refresh() {
        if (this == MOVE) MoveToolState.INSTANCE.invalidateGhost();
        if (this == PASTE) ClipboardPlacementState.INSTANCE.rebuildPreview();
    }

    public void click(int x, int y, int button) {
        if (button == KeyConstants.LMB && arrows.hoveredAxis != TranslationGizmo.Axis.NONE) {
            arrows.startDrag(x, y, point(), point(), Vec3DFloat.ZERO);
        } else if (button == KeyConstants.RMB) {
            var hit = RenderUtils.raycastAtCursor();
            if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK)
                draft = Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ);
        }
    }

    public void update(int x, int y) {
        if (!arrows.isDragging()) return;
        if (!Mouse.isButtonDown(KeyConstants.LMB)) {
            arrows.endDrag();
            return;
        }
        var p = arrows.updateDrag(x, y);
        if (p != null) draft = Vec3DInt.floor(p);
    }

    public void controls() {
        if (current() != this) return;
        ImGui.separator();
        ImGui.textWrapped(I18n.format("dimensium.mirror.origin"));
        if (draft != null) {
            ImGui.textWrapped(I18n.format("dimensium.mirror.hint"));
            int[] xyz = {draft.x(), draft.y(), draft.z()};
            if (ImGui.inputInt3("XYZ##mirror", xyz)
                    && Math.abs((long) xyz[0]) < 30000000
                    && Math.abs((long) xyz[2]) < 30000000
                    && xyz[1] >= 0
                    && xyz[1] <= 255) draft = Vec3DInt.from(xyz[0], xyz[1], xyz[2]);
            if (ImGui.button(I18n.format("dimensium.mirror.set"))) confirm();
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.preview.cancel") + "##mirror")) cancel();
            return;
        }
        if (ImGui.button(I18n.format(origin == null ? "dimensium.mirror.choose" : "dimensium.mirror.change"))) {
            var fs = FreecamState.INSTANCE;
            draft = origin != null
                    ? origin
                    : Vec3DInt.floor(
                            this == PASTE
                                    ? ClipboardPlacementState.INSTANCE.center()
                                    : this == MOVE
                                            ? MoveToolState.INSTANCE.gizmoPos()
                                            : Vec3DDouble.from(
                                                    fs.cameraEntity.posX, fs.cameraEntity.posY, fs.cameraEntity.posZ));
        }
        if (origin == null) return;
        if (ImGui.button(I18n.format("dimensium.mirror.delete"))) {
            origin = null;
            axes = 0;
            refresh();
            return;
        }
        for (int i = 0; i < 3; i++) {
            int flag = 1 << DimensiumConfig.mapAxis(i);
            if (ImGui.checkbox(I18n.format("dimensium.mirror.axis", "XYZ".charAt(i)), (axes & flag) != 0)) {
                axes ^= flag;
                refresh();
            }
        }
    }

    static Vec3DInt reflect(Vec3DInt pos, Vec3DInt around, int mask) {
        Vec3DInt other = pos;
        for (int a = 0; a < 3; a++)
            if ((mask & (1 << a)) != 0) other = other.withAxis(a, 2 * around.get(a) - pos.get(a));
        return other;
    }

    private static int mirrorMeta(Block block, int meta, int mask) {
        if ((mask & 1) != 0) meta = BlockMetaMirror.mirrorX(block, meta);
        if ((mask & 2) != 0) meta = BlockMetaMirror.mirrorY(block, meta);
        if ((mask & 4) != 0) meta = BlockMetaMirror.mirrorZ(block, meta);
        return meta;
    }

    /** Originals take precedence on overlaps. Never duplicate tile snapshot handles. */
    public boolean expand(ChangeProposal proposal, World sculptWorld) {
        if (!enabled()) return true;
        if ((long) proposal.proposed.size() * (1 << Integer.bitCount(axes)) > DimensiumConfig.maxStackBlocks)
            return false;
        for (int[] data : proposal.proposed.values()) if (data.length != 2) return false;
        var source = new java.util.ArrayList<>(proposal.proposed.entrySet());
        for (int mask = axes; mask != 0; mask = (mask - 1) & axes) {
            for (var item : source) {
                var pos = reflect(ChangeProposal.unpackKey(item.getKey()), origin, mask);
                if (pos.y() < 0
                        || pos.y() > 255
                        || Math.abs((long) pos.x()) >= 30000000
                        || Math.abs((long) pos.z()) >= 30000000) return false;
                long key = ChangeProposal.packKey(pos);
                if (proposal.proposed.containsKey(key)) continue;
                int[] data = item.getValue();
                Block block = Block.getBlockById(data[0]);
                int meta = mirrorMeta(block, data[1], mask);
                if (sculptWorld != null) {
                    if (!proposal.allowsSource(sculptWorld, pos)) continue;
                    proposal.stage(sculptWorld, pos, block, meta);
                } else proposal.proposed.put(key, new int[] {data[0], meta});
            }
        }
        return true;
    }
}
