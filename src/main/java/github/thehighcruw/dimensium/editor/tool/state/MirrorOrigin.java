/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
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
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import org.lwjgl.input.Mouse;

/** A block-centred reflection plane. The handle moves a draft until confirmation. */
public final class MirrorOrigin {

    public static final MirrorOrigin PASTE = new MirrorOrigin(), MOVE = new MirrorOrigin(), SCULPT = new MirrorOrigin();
    // Doubled world coordinates represent both block centres and faces exactly.
    private Vec3DInt origin, draft;
    private static Vec3DInt copied;

    public boolean axis(int n) {
        return enabled() && (axes & (1 << n)) != 0;
    }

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
        copied = null;
        for (var item : new MirrorOrigin[] {PASTE, MOVE, SCULPT}) item.clear();
    }

    public void clear() {
        draft = null;
        arrows.reset();
        origin = null;
        axes = 0;
    }

    public boolean enabled() {
        return axes != 0 && (draft != null || origin != null);
    }

    public Vec3DDouble point() {
        var pos = draft == null ? origin : draft;
        return pos == null ? null : pos.toDouble().times(.5);
    }

    private void updateDraft(Vec3DInt next) {
        if (next.equals(draft)
                || Math.abs((long) next.x()) >= 60000000
                || Math.abs((long) next.z()) >= 60000000
                || next.y() < 0
                || next.y() > 512) return;
        draft = next;
        if (enabled()) refresh();
    }

    public void cancel() {
        boolean changed = enabled() && draft != null && !draft.equals(origin);
        draft = null;
        arrows.reset();
        if (changed) refresh();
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

    public static Vec3DInt pickedCell(MovingObjectPosition hit) {
        var paste = ClipboardPlacementState.INSTANCE;
        if (paste.active && paste.preview != null && paste.showPreview) {
            var preview = github.thehighcruw.dimensium.editor.freecam.CameraTarget.previewHit(paste.preview, hit);
            if (preview != null) return preview.position();
        }
        return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                ? Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ)
                : null;
    }

    public void click(int x, int y, int button) {
        if (button == KeyConstants.LMB && arrows.hoveredAxis != TranslationGizmo.Axis.NONE) {
            arrows.startDrag(x, y, point(), point(), Vec3DFloat.ZERO);
        } else if (button == KeyConstants.RMB) {
            var cell = pickedCell(RenderUtils.raycastAtCursor());
            if (cell != null) updateDraft(cell.times(2).plus(1));
        }
    }

    public void update(int x, int y) {
        if (!arrows.isDragging()) return;
        if (!Mouse.isButtonDown(KeyConstants.LMB)) {
            arrows.endDrag();
            return;
        }
        var p = arrows.updateDrag(x, y);
        if (p != null) updateDraft(p.times(2).round());
    }

    public void controls() {
        if (current() != this) return;
        ImGui.separator();
        ImGui.textWrapped(I18n.format("dimensium.mirror.origin"));
        if (draft != null) {
            ImGui.textWrapped(I18n.format("dimensium.mirror.hint"));
            float[] xyz = {draft.x() * .5f, draft.y() * .5f, draft.z() * .5f};
            if (ImGui.inputFloat3("XYZ##mirror", xyz)
                    && Math.abs(xyz[0]) < 30000000
                    && Math.abs(xyz[2]) < 30000000
                    && xyz[1] >= 0
                    && xyz[1] <= 256)
                updateDraft(Vec3DInt.from(Math.round(xyz[0] * 2), Math.round(xyz[1] * 2), Math.round(xyz[2] * 2)));
            if (ImGui.button(I18n.format("dimensium.mirror.set"))) confirm();
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.preview.cancel") + "##mirror")) cancel();
            return;
        }
        if (ImGui.button(I18n.format(origin == null ? "dimensium.mirror.choose" : "dimensium.mirror.change"))) {
            var fs = FreecamState.INSTANCE;
            draft = origin != null
                    ? origin
                    : this == PASTE
                            ? ClipboardPlacementState.INSTANCE.center().times(2).round()
                            : this == MOVE
                                    ? MoveToolState.INSTANCE.gizmoPos().times(2).round()
                                    : Vec3DInt.floor(Vec3DDouble.from(
                                                    fs.cameraEntity.posX, fs.cameraEntity.posY, fs.cameraEntity.posZ))
                                            .times(2)
                                            .plus(1);
        }
        if (copied != null && ImGui.button(I18n.format("dimensium.mirror.paste"))) {
            origin = copied;
            draft = null;
            refresh();
        }
        if (origin == null) return;
        if (ImGui.button(I18n.format("dimensium.mirror.copy"))) copied = origin;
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
        return reflectPlane(pos, around.times(2).plus(1), mask);
    }

    static Vec3DInt reflectPlane(Vec3DInt pos, Vec3DInt around, int mask) {
        Vec3DInt other = pos;
        for (int a = 0; a < 3; a++)
            if ((mask & (1 << a)) != 0) other = other.withAxis(a, around.get(a) - 1 - pos.get(a));
        return other;
    }

    private static int mirrorMeta(Block block, int meta, int mask) {
        if ((mask & 1) != 0) meta = BlockMetaMirror.mirrorX(block, meta);
        if ((mask & 2) != 0) meta = BlockMetaMirror.mirrorY(block, meta);
        if ((mask & 4) != 0) meta = BlockMetaMirror.mirrorZ(block, meta);
        return meta;
    }

    /** Originals take precedence on overlaps. Never duplicate tile snapshot handles. */
    static int[] reflectedMaterial(int[] data, int meta, int mask) {
        if (data.length == 2) return new int[] {data[0], meta};
        int code = data.length == 4 ? data[3] : 0;
        if (TileMaterial.generated(code)) return data;
        return new int[] {data[0], data[1], data[2], TileTransform.compose(code, null, mask), mask};
    }

    public boolean expand(ChangeProposal proposal, World sculptWorld) {
        if (!enabled()) return true;
        if ((long) proposal.proposed.size() * (1 << Integer.bitCount(axes)) > DimensiumConfig.maxStackBlocks)
            return false;
        for (int[] data : proposal.proposed.values()) if (data.length < 2 || data.length > 4) return false;
        var source = new java.util.ArrayList<>(proposal.proposed.entrySet());
        for (int mask = axes; mask != 0; mask = (mask - 1) & axes) {
            for (var item : source) {
                var pos = reflectPlane(ChangeProposal.unpackKey(item.getKey()), draft != null ? draft : origin, mask);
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
                    if (!sculptWorld.blockExists(pos.x(), pos.y(), pos.z())) continue;
                    if (block == Blocks.air && !proposal.allowsSource(sculptWorld, pos)) continue;
                    var dest = sculptWorld.getBlock(pos.x(), pos.y(), pos.z());
                    if ((block == Blocks.air) == (dest == Blocks.air)) continue;
                    if (dest.hasTileEntity(sculptWorld.getBlockMetadata(pos.x(), pos.y(), pos.z()) & 15)
                            || sculptWorld.getTileEntity(pos.x(), pos.y(), pos.z()) != null) continue;
                    if (data.length == 3)
                        proposal.stage(sculptWorld, pos, new int[] {data[0], data[1], data[2], mask, mask});
                    else proposal.stage(sculptWorld, pos, block, meta);
                } else proposal.proposed.put(key, reflectedMaterial(data, meta, mask));
            }
        }
        return true;
    }
}
