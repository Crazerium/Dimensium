/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardUtils;
import github.thehighcruw.dimensium.editor.handler.MoveCommand;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TilePlacement;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithRotationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ViewPlaneGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Mat3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockMetaRotator;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.world.World;

public class ClipboardPlacementState
        implements MoveCommand.Target,
                WithAxisTranslationGizmo,
                WithPlaneTranslationGizmo,
                WithRotationGizmo,
                WithScalingGizmo {

    public static final ClipboardPlacementState INSTANCE = new ClipboardPlacementState();

    public boolean active = false;
    public Vec3DInt anchor = Vec3DInt.ZERO;
    public Vec3DFloat anchorF = Vec3DFloat.ZERO;

    public Vec3DFloat rot = Vec3DFloat.ZERO;
    public Vec3DFloat rotDragBase = Vec3DFloat.ZERO;

    /** Per-axis scale factors for resampling the clipboard on commit. */
    public Vec3DFloat scale = Vec3DFloat.ONE;

    public final TransformPivot pivot = new TransformPivot();

    private boolean imagePreview;
    private boolean volumePreview;
    public boolean showPreview = true;
    public boolean outlineOnly;

    public void resize(Vec3DFloat next) {
        Vec3DFloat oldSize = TransformPivot.dimensions(clipDim, scale);
        Vec3DFloat newSize = TransformPivot.dimensions(clipDim, next);
        if (!validImportSize(newSize, imagePreview, volumePreview, clipDim)) return;
        if (newSize.max() > 4096 || newSize.x() * newSize.y() * newSize.z() > 16777216) return;
        anchorF = anchorF.plus(oldSize.minus(newSize).times(.5f)).plus(pivot.shift(clipDim, scale, next, rot));
        anchor = anchorF.floor();
        scale = next;
        rebuildPreview();
    }

    public void rotate(Vec3DFloat next) {
        anchorF = anchorF.plus(pivot.rotate(rot, next, scale));
        anchor = anchorF.floor();
        rot = next;
        rebuildPreview();
    }

    public List<ClipboardBlock> offsets = null;

    /** Discrete block preview rebuilt whenever anchor or rotation changes. */
    public ChangeProposal preview = null;

    public int missingTiles;
    public ClipboardReport report = new ClipboardReport();
    public boolean allowPartial;
    private ChangeProposal pending;

    public boolean submitting() {
        return pending != null;
    }

    public boolean beginSubmit(ChangeProposal requested) {
        if (!active || requested == null || requested != preview || submitting()) return false;
        pending = requested;
        return true;
    }

    /** A late packet must never close another preview or discard a newer pose. */
    public boolean finishSubmit(ChangeProposal sent, boolean success) {
        if (pending == null || pending != sent) return false;
        pending = null;
        return success && active && preview == sent;
    }

    private boolean outsideWorld;
    public boolean mirrorInvalid;
    private int bottomOffset, topOffset;
    private Map<Long, int[]> clipLookup;
    public boolean worldAxes;
    public boolean worldRotation;

    public Vec3DFloat rotationAxes() {
        return worldRotation ? Vec3DFloat.ZERO : rot;
    }

    public boolean snapToGround;

    public final MoveCommand command = new MoveCommand();

    public PasteHistory.Pose pose() {
        return new PasteHistory.Pose(anchorF, rot, scale);
    }

    public boolean useWorldRotation() {
        return worldRotation;
    }

    private final PasteHistory history = new PasteHistory();

    public Vec3DFloat translationRotation() {
        return worldAxes ? Vec3DFloat.ZERO : rot;
    }

    public int currentStep() {
        return history.current();
    }

    public int steps() {
        return history.steps();
    }

    public String stepName(int i) {
        String action = history.action(i);
        return action == null ? null : I18n.format("dimensium.preview." + action);
    }

    public void recordPose() {
        if (active) history.recordPose(new PasteHistory.Pose(anchorF, rot, scale));
    }

    public void changeStep(int delta) {
        if (!active || isAnyGizmoDragging()) return;
        PasteHistory.Pose pose = history.changeStep(delta);
        if (pose == null) return;
        restorePose(pose);
    }

    public void restorePose(PasteHistory.Pose pose) {
        anchorF = pose.position();
        anchor = Vec3DInt.floor(anchorF);
        rot = pose.rotation();
        scale = pose.scale();
        rebuildPreview();
    }

    /** Translation keeps the same bottom offset even for a rotated or scaled preview. */
    public void translate(Vec3DFloat position, World world, boolean snap) {
        Vec3DInt previous = anchor;
        anchorF = position;
        anchor = Vec3DInt.floor(position);
        if (snap && bottomOffset != Integer.MAX_VALUE) {
            int shift = GroundSnap.offset(world, center(), anchor.y() + bottomOffset, Collections.emptySet());
            anchor = anchor.plus(Vec3DInt.from(0, shift, 0));
            anchorF = Vec3DFloat.from(position.x(), anchor.y(), position.z());
        }
        if (!previous.equals(anchor)) {
            if (preview != null
                    && !outsideWorld
                    && !mirrorInvalid
                    && !MirrorOrigin.PASTE.enabled()
                    && !preview.proposed.isEmpty()
                    && anchor.y() + bottomOffset >= 0
                    && anchor.y() + topOffset <= 255) {
                preview = preview.translated(anchor.minus(previous));
            } else rebuildPreview();
        }
    }

    public void dropToGround(World world) {
        translate(anchorF, world, true);
    }

    public void move(Vec3DInt delta, World world) {
        translate(anchor.plus(delta).toFloat(), world, snapToGround && delta.y() == 0);
        recordPose();
    }

    public final ViewPlaneGizmo viewPlaneGizmo = new ViewPlaneGizmo();
    private final TranslationGizmo gizmo = new TranslationGizmo();
    private final PlaneTranslationGizmo planeGizmo = new PlaneTranslationGizmo();
    private final RotationGizmo rotGizmo = new RotationGizmo();
    private final ScalingGizmo scalingGizmo = new ScalingGizmo();

    public Vec3DInt clipDim = Vec3DInt.ZERO;

    public Vec3DDouble center() {
        return anchorF.toDouble()
                .plus(Vec3DDouble.from(
                                Math.max(1, Math.round(clipDim.x() * Math.abs(scale.x()))),
                                Math.max(1, Math.round(clipDim.y() * Math.abs(scale.y()))),
                                Math.max(1, Math.round(clipDim.z() * Math.abs(scale.z()))))
                        .times(0.5));
    }

    @Override
    public TranslationGizmo getAxisTranslationGizmo() {
        return gizmo;
    }

    @Override
    public PlaneTranslationGizmo getPlaneTranslationGizmo() {
        return planeGizmo;
    }

    @Override
    public RotationGizmo getRotationGizmo() {
        return rotGizmo;
    }

    @Override
    public ScalingGizmo getScalingGizmo() {
        return scalingGizmo;
    }

    public void start(SelectionState sel, Vec3DInt pos) {
        start(sel, pos, null);
    }

    public void start(SelectionState sel, Vec3DInt pos, World world) {
        if (sel.clipboard == null) return;
        startBlocks(ClipboardUtils.toOffsets(sel.clipboard), sel.clipDim, pos, world, false);
        report.merge(sel.clipboardReport());
        missingTiles = report.missing() + report.reset();
    }

    static boolean validImportSize(Vec3DFloat size, boolean image, boolean volume, Vec3DInt original) {
        if (!image && !volume) return true;
        long cells = Math.round(size.x()) * (long) Math.round(size.y()) * Math.round(size.z());
        long limit = volume ? Math.max(1048576L, (long) original.x() * original.y() * original.z()) : 65536L;
        return size.max() <= (image ? 256 : 2048) && cells <= limit;
    }

    public void startVolume(List<ClipboardBlock> blocks, Vec3DInt size, Vec3DInt pos, World world) {
        startBlocks(blocks, size, pos, world, false);
        volumePreview = true;
    }

    public void startImage(List<ClipboardBlock> blocks, Vec3DInt size, Vec3DInt pos, World world) {
        startBlocks(blocks, size, pos, world, true);
    }

    private void startBlocks(List<ClipboardBlock> blocks, Vec3DInt size, Vec3DInt pos, World world, boolean image) {
        pending = null;
        allowPartial = false;
        missingTiles = 0;
        report = new ClipboardReport();
        imagePreview = image;
        volumePreview = false;
        showPreview = true;
        outlineOnly = false;
        command.reset();
        history.clear();
        active = true;
        anchor = pos;
        anchorF = pos.toFloat();
        rot = Vec3DFloat.ZERO;
        scale = Vec3DFloat.ONE;
        clipDim = size;
        // Version 2 blueprints can name tile blocks without carrying any placement data.
        // Never fabricate a tile, overwrite its destination with air or mutate the original clipboard.
        clipLookup = null;
        offsets = blocks;
        List<ClipboardBlock> supported = null;
        for (int i = 0; i < blocks.size(); i++) {
            var row = blocks.get(i);
            if (row.kind() == 0 && row.snapshot() == 0) {
                Block b = Block.getBlockFromName(row.registryName());
                if (b == null || b.hasTileEntity(row.meta() & 15) || TileMaterial.auxiliaryLight(row.registryName())) {
                    if (supported == null) supported = new ArrayList<>(blocks.subList(0, i));
                    boolean empty = TileMaterial.recoverable(b, row.meta());
                    report.add(row.registryName(), row.meta(), row.offset(), empty);
                    if (empty)
                        supported.add(new ClipboardBlock(
                                row.offset(), row.registryName(), row.meta(), 0, TileMaterial.EMPTY_FIXTURE));
                    missingTiles++;
                    continue;
                }
            }
            if (supported != null) supported.add(row);
        }
        if (supported != null) offsets = supported;
        viewPlaneGizmo.reset();
        gizmo.reset();
        planeGizmo.reset();
        rotGizmo.reset();
        scalingGizmo.reset();
        rebuildPreview();
        if (snapToGround) dropToGround(world);
        recordPose();
    }

    public void cancel() {
        pivot.stopPicking();
        imagePreview = false;
        volumePreview = false;
        MirrorOrigin.PASTE.clear();
        active = false;
        pending = null;
        missingTiles = 0;
        report = new ClipboardReport();
        allowPartial = false;
        command.reset();
        history.clear();
        offsets = null;
        clipLookup = null;
        preview = null;
        scale = Vec3DFloat.ONE;
        viewPlaneGizmo.reset();
        gizmo.reset();
        planeGizmo.reset();
        rotGizmo.reset();
        scalingGizmo.reset();
    }

    /** Rebuild the discrete-position ChangeProposal from current anchor + rotation + scale. */
    public void rebuildPreview() {
        mirrorInvalid = false;
        outsideWorld = false;
        bottomOffset = Integer.MAX_VALUE;
        topOffset = Integer.MIN_VALUE;
        if (offsets == null) {
            preview = null;
            return;
        }

        // Plain pastes only need the stored non-air blocks, even for a very large bounding box.
        ChangeProposal p = ChangeProposal.forPreview();
        if (rot.equals(Vec3DFloat.ZERO) && scale.equals(Vec3DFloat.ONE)) {
            for (ClipboardBlock o : offsets) {
                Block block = Block.getBlockFromName(o.registryName());
                if (block == null) continue;
                addBlock(p, anchor.plus(o.offset()), o.blockData(Block.getIdFromBlock(block)));
            }
            mirrorInvalid = !MirrorOrigin.PASTE.expand(p, null);
            preview = p;
            return;
        }

        // Build a lookup from clipboard local-space integer position to block data.
        if (clipLookup == null) {
            clipLookup = new HashMap<>(offsets.size());
            for (ClipboardBlock o : offsets) {
                Block block = Block.getBlockFromName(o.registryName());
                if (block == null) continue;
                clipLookup.put(SelectionState.clipboardKey(o.offset()), o.blockData(Block.getIdFromBlock(block)));
            }
        }

        Mat3DFloat R = rot.equals(Vec3DFloat.ZERO) ? null : ShapeMath.buildRotationMatrix(rot.x(), rot.y(), rot.z());
        int scaledW = Math.max(1, Math.round(clipDim.x() * Math.abs(scale.x())));
        int scaledH = Math.max(1, Math.round(clipDim.y() * Math.abs(scale.y())));
        int scaledD = Math.max(1, Math.round(clipDim.z() * Math.abs(scale.z())));
        Vec3DFloat scaledCenter = Vec3DFloat.from(scaledW, scaledH, scaledD).divide(2f);

        int code = TileTransform.placement(R, scale);
        var singles = new TilePlacement(code, scale);
        new PasteSampling(clipDim, scale, scaledCenter, R).sample(offsets, (x, y, z, key) -> {
            int[] data = clipLookup.get(key);
            if (data == null || data.length == 3 && singles.unique(data[2])) return;
            if (data.length == 4 && data[3] == TileMaterial.EMPTY_FIXTURE)
                data = TileMaterial.orientFixture(data, code);
            if (R != null && data.length == 2) {
                int meta = BlockMetaRotator.rotateOrKeep(Block.getBlockById(data[0]), data[1], R);
                if (meta != data[1]) data = new int[] {data[0], meta};
            }
            addBlock(p, Vec3DInt.from(anchor.x() + x, anchor.y() + y, anchor.z() + z), data);
        });
        var centers = new ArrayList<Vec3DFloat>();
        var tiles = new ArrayList<int[]>();
        for (var item : offsets) {
            if (!singles.unique(item.handle())) continue;
            var data = clipLookup.get(SelectionState.clipboardKey(item.offset()));
            if (data == null) continue;
            var local = item.offset()
                    .toFloat()
                    .plus(.5f)
                    .minus(clipDim.toFloat().times(.5f))
                    .times(scale);
            var center = anchor.toFloat().plus(scaledCenter).plus(R == null ? local : R.mul(local));
            centers.add(center);
            tiles.add(data);
        }
        var assigned = singles.assign(centers, q -> p.proposed.containsKey(ChangeProposal.packKey(q)));
        for (int i = 0; i < assigned.length; i++) {
            int[] data = tiles.get(i);
            var pos = assigned[i];
            if (pos == null) {
                outsideWorld = true;
                continue;
            }
            addBlock(p, pos, new int[] {data[0], data[1], data[2], TileTransform.precise(R, scale)});
        }
        if (code != 0)
            p.proposed.replaceAll((k, data) -> data.length == 3 ? new int[] {data[0], data[1], data[2], code} : data);
        mirrorInvalid = !MirrorOrigin.PASTE.expand(p, null);
        preview = p;
    }

    private void addBlock(ChangeProposal proposal, Vec3DInt pos, int[] data) {
        bottomOffset = Math.min(bottomOffset, pos.y() - anchor.y());
        topOffset = Math.max(topOffset, pos.y() - anchor.y());
        // ChangeProposal packs Y into eight bits. Reject overflow before it can wrap to the other end of the world.
        if (pos.y() < 0 || pos.y() > 255) {
            outsideWorld = true;
            return;
        }
        proposal.proposed.put(ChangeProposal.packKey(pos), data);
    }

    public boolean validTilePlacement(List<int[]> ops, boolean approximate) {
        if (offsets == null) return true;
        java.util.Set<Integer> handles = new java.util.HashSet<>();
        for (ClipboardBlock offset : offsets) if (offset.handle() > 0) handles.add(offset.handle());
        boolean exact = TileTransform.encode(ShapeMath.buildRotationMatrix(rot.x(), rot.y(), rot.z()), scale) < 48;
        return TileTransform.validHandles(
                handles, ops, exact, approximate || (exact && (imagePreview || volumePreview)));
    }

    public boolean isOutsideWorld() {
        return outsideWorld;
    }

    /** Returns ops ready for BlockSender.sendChunked, with rotation and scale applied. */
    public List<int[]> toOps() {
        if (preview != null) {
            return ChangeProposal.mapToOps(preview.proposed);
        }
        // Fallback: no scale/rotation, direct placement.
        List<int[]> ops = new ArrayList<>(offsets.size());
        for (ClipboardBlock o : offsets) {
            Vec3DInt world = anchor.plus(o.offset());
            Block block = Block.getBlockFromName(o.registryName());
            if (block == null) continue;
            ops.add(ChangeProposal.toOperation(
                    ChangeProposal.packKey(world), o.blockData(Block.getIdFromBlock(block))));
        }
        return ops;
    }

    public boolean isAnyGizmoDragging() {
        return viewPlaneGizmo.isDragging()
                || getAxisTranslationGizmo().isDragging()
                || getPlaneTranslationGizmo().isDragging()
                || getRotationGizmo().isDragging()
                || getScalingGizmo().isDragging();
    }
}
