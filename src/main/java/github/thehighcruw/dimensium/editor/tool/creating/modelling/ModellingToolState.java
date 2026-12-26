/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.creating.modelling;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

public class ModellingToolState implements WithAxisTranslationGizmo, WithPlaneTranslationGizmo {

    public static final ModellingToolState INSTANCE = new ModellingToolState();

    public enum Mode {
        CONVEX_HULL("dimensium.modelling.mode.convex_hull"),
        TRIANGLE_STRIP("dimensium.modelling.mode.triangle_strip"),
        TRIANGLE_FAN("dimensium.modelling.mode.triangle_fan"),
        FLAT("dimensium.modelling.mode.flat"),
        CATMULL_ROM("dimensium.modelling.mode.catmull_rom"),
        BEZIER("dimensium.modelling.mode.bezier"),
        SMART_SURFACE("dimensium.modelling.mode.smart_surface");

        public final String label;

        Mode(String label) {
            this.label = label;
        }

        public boolean usesRows() {
            return this == FLAT || this == CATMULL_ROM || this == BEZIER;
        }
    }

    public enum PasteMode {
        PASTE_COPY("dimensium.modelling.paste.paste_copy"),
        KEEP_EXISTING("dimensium.modelling.paste.keep_existing");

        public final String label;

        PasteMode(String label) {
            this.label = label;
        }
    }

    @Desugar
    public record ModelPoint(Vec3DInt pos) {}

    public Mode mode = Mode.CONVEX_HULL;
    public PasteMode pasteMode = PasteMode.PASTE_COPY;
    public boolean offsetTargetPoint = true;

    public final List<List<ModelPoint>> rows = new ArrayList<>();
    public int currentRowIndex = 0;

    public int selectedRow = -1;
    public int selectedPoint = -1;

    private TranslationGizmo gizmo;
    private PlaneTranslationGizmo planeGizmo;

    @Override
    public TranslationGizmo getAxisTranslationGizmo() {
        if (gizmo == null) gizmo = new TranslationGizmo();
        return gizmo;
    }

    @Override
    public PlaneTranslationGizmo getPlaneTranslationGizmo() {
        if (planeGizmo == null) planeGizmo = new PlaneTranslationGizmo();
        return planeGizmo;
    }

    public ChangeProposal preview = null;
    private String cachedKey = "";

    public void ensureRow() {
        if (rows.isEmpty()) {
            rows.add(new ArrayList<>());
            currentRowIndex = 0;
        }
    }

    @Desugar
    private record Stage(List<List<ModelPoint>> rows, int current, int row, int point) {}

    private final java.util.Deque<Stage> undo = new java.util.ArrayDeque<>(), redo = new java.util.ArrayDeque<>();

    private Stage snapshot() {
        List<List<ModelPoint>> data = new ArrayList<>();
        for (var row : rows) data.add(new ArrayList<>(row));
        return new Stage(data, currentRowIndex, selectedRow, selectedPoint);
    }

    private long revision;

    public long revision() {
        return revision;
    }

    public void remember() {
        revision++;
        undo.push(snapshot());
        if (undo.size() > 64) undo.removeLast();
        redo.clear();
    }

    private void restore(Stage stage) {
        clearPoints();
        for (var row : stage.rows()) rows.add(new ArrayList<>(row));
        currentRowIndex = stage.current();
        selectedRow = stage.row();
        selectedPoint = stage.point();
    }

    public int steps(boolean forward) {
        return (forward ? redo : undo).size();
    }

    public long historyBytes() {
        long bytes = 0;
        for (var stack : java.util.Arrays.asList(undo, redo))
            for (Stage stage : stack) for (var row : stage.rows()) bytes += 32 + row.size() * 32L;
        return bytes;
    }

    public boolean changeStep(boolean forward) {
        if (steps(forward) == 0) return false;
        (forward ? undo : redo).push(snapshot());
        restore((forward ? redo : undo).pop());
        return true;
    }

    public void clearDraft() {
        remember();
        clearPoints();
    }

    public Runnable restoreAction() {
        Stage stage = snapshot();
        var history = new java.util.ArrayDeque<>(undo);
        Mode savedMode = mode;
        return () -> {
            clear();
            mode = savedMode;
            restore(stage);
            undo.addAll(history);
        };
    }

    public void addPoint(Vec3DInt pos) {
        remember();
        ensureRow();
        rows.get(currentRowIndex).add(new ModelPoint(pos));
        invalidate();
    }

    public void addRow() {
        remember();
        rows.add(new ArrayList<>());
        currentRowIndex = rows.size() - 1;
        invalidate();
    }

    public void removeRow(int index) {
        if (index < 0 || index >= rows.size()) return;
        remember();
        dropRow(index);
    }

    private void dropRow(int index) {
        rows.remove(index);
        if (index < currentRowIndex) currentRowIndex--;
        currentRowIndex = Math.max(0, Math.min(currentRowIndex, rows.size() - 1));
        if (selectedRow == index) {
            selectedRow = -1;
            selectedPoint = -1;
        } else if (selectedRow > index) selectedRow--;
        invalidate();
    }

    public List<ModelPoint> allPoints() {
        List<ModelPoint> all = new ArrayList<>();
        for (List<ModelPoint> row : rows) all.addAll(row);
        return all;
    }

    public void removeSelectedPoint() {
        if (selectedRow < 0 || selectedRow >= rows.size()) return;
        List<ModelPoint> row = rows.get(selectedRow);
        if (selectedPoint < 0 || selectedPoint >= row.size()) return;
        remember();
        row.remove(selectedPoint);
        if (row.isEmpty()) dropRow(selectedRow);
        selectedPoint = -1;
        invalidate();
    }

    public ModelPoint selectedPointObj() {
        if (selectedRow < 0 || selectedRow >= rows.size()) return null;
        List<ModelPoint> row = rows.get(selectedRow);
        if (selectedPoint < 0 || selectedPoint >= row.size()) return null;
        return row.get(selectedPoint);
    }

    public void invalidate() {
        cachedKey = "";
        preview = null;
    }

    public void clear() {
        revision++;
        undo.clear();
        redo.clear();
        clearPoints();
    }

    private void clearPoints() {
        rows.clear();
        currentRowIndex = 0;
        selectedRow = -1;
        selectedPoint = -1;
        if (gizmo != null) gizmo.reset();
        if (planeGizmo != null) planeGizmo.reset();
        invalidate();
    }

    public void rebuildIfNeeded(ItemStack activeBlock) {
        String key = buildKey(activeBlock);
        if (key.equals(cachedKey) && preview != null) return;
        cachedKey = key;

        List<int[]> blocks = ModellingMath.computeBlocks(this, activeBlock);
        if (blocks.isEmpty()) {
            preview = null;
            return;
        }
        preview = ChangeProposal.fromBlockList(blocks);
    }

    private String buildKey(ItemStack activeBlock) {
        StringBuilder sb = new StringBuilder();
        sb.append(mode.ordinal())
                .append(',')
                .append(pasteMode.ordinal())
                .append(',')
                .append(offsetTargetPoint)
                .append(',');
        if (activeBlock != null) {
            sb.append(Block.getIdFromBlock(Block.getBlockFromItem(activeBlock.getItem())))
                    .append(',')
                    .append(activeBlock.getItemDamage())
                    .append(':')
                    .append(System.identityHashCode(activeBlock.getTagCompound()));
        }
        sb.append('|');
        for (List<ModelPoint> row : rows) {
            sb.append('R');
            for (ModelPoint p : row) {
                sb.append(p.pos().x())
                        .append(',')
                        .append(p.pos().y())
                        .append(',')
                        .append(p.pos().z())
                        .append(';');
            }
        }
        return sb.toString();
    }
}
