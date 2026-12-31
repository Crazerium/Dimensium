/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.state;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintMaterials;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardReport;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardUtils;
import github.thehighcruw.dimensium.editor.handler.MoveCommand;
import github.thehighcruw.dimensium.editor.history.TileGroups;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileTransform;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapeMath;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithAxisTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithPlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithRotationGizmo;
import github.thehighcruw.dimensium.editor.tool.gizmo.WithScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.PlaneTranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.PreviewLayout;
import github.thehighcruw.dimensium.editor.window.viewport.world.RotationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ScalingGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.TranslationGizmo;
import github.thehighcruw.dimensium.editor.window.viewport.world.ViewPlaneGizmo;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DFloat;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
        if (next.x() == 0
                || next.y() == 0
                || next.z() == 0
                || !Float.isFinite(next.abs().max())) return;
        Vec3DFloat oldSize = TransformPivot.dimensions(clipDim, scale);
        Vec3DFloat newSize = TransformPivot.dimensions(clipDim, next);
        if (!validImportSize(newSize, imagePreview, volumePreview, clipDim)) return;
        if (newSize.max() > 4096 || newSize.x() * newSize.y() * newSize.z() > 16777216) return;
        Vec3DFloat shift = worldScale && pivot.custom()
                ? pivot.worldOffset(Vec3DFloat.ONE, rot).times(scale.minus(next))
                : pivot.shift(clipDim, scale, next, scalingAxes());
        anchorF = anchorF.plus(oldSize.minus(newSize).times(.5f)).plus(shift);
        anchor = anchorF.floor();
        scale = next;
        rebuildPreview();
    }

    public void rotate(Vec3DFloat next) {
        anchorF = anchorF.plus(
                worldScale ? pivot.rotate(rot, next, Vec3DFloat.ONE).times(scale) : pivot.rotate(rot, next, scale));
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
    public boolean protectTiles;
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
    private World pendingGround;
    private static final java.util.concurrent.ExecutorService BAKER =
            java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
                var worker = new Thread(task, "Dimensium-paste-geometry");
                worker.setDaemon(true);
                return worker;
            });
    private PasteBake.Source source;
    public PreviewLayout layout;
    private TileGroups.Index groups;
    private byte[] archive;
    private int archiveCount, firstHandle;

    public TileGroups.Index groups() throws java.io.IOException {
        if (groups == null && archive != null && archiveCount > 0) {
            groups = new TileGroups(TileVisuals.entries(archive, archiveCount)).index(firstHandle);
        }
        return groups;
    }

    private java.util.concurrent.Future<PasteBake> work;
    private Runnable afterBake;
    private boolean background;
    private Vec3DInt drawnAnchor = Vec3DInt.ZERO;

    public Vec3DInt previewOrigin() {
        return drawnAnchor;
    }

    public boolean preparing() {
        return work != null;
    }

    public boolean whenReady(Runnable confirm) {
        if (work == null) return false;
        afterBake = confirm;
        return true;
    }

    private void stopBake() {
        pendingGround = null;
        if (work != null) work.cancel(true);
        work = null;
        afterBake = null;
    }

    public void poll() {
        if (work == null || !work.isDone()) return;
        var ready = work;
        var confirm = afterBake;
        var ground = pendingGround;
        pendingGround = null;
        work = null;
        afterBake = null;
        try {
            var result = ready.get();
            if (!active
                    || result.source != source
                    || !anchor.equals(result.anchor)
                    || !rot.equals(result.rot)
                    || worldScale != result.worldScale
                    || !scale.equals(result.scale)) return;
            publish(result);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            outsideWorld = true;
            return;
        } catch (java.util.concurrent.ExecutionException ex) {
            Dimensium.logger.warn("Could not prepare the paste preview", ex.getCause());
            preview = null;
            outsideWorld = true;
            return;
        }
        if (ground != null) dropToGround(ground);
        if (confirm != null) confirm.run();
    }

    // Reports append positions when the server rejects more handles. Only the prefix
    // actually added to offsets is filled, even when the new rows have the same material.
    private final java.util.Map<String, Integer> replacements = new java.util.HashMap<>();

    public boolean replaced(String group) {
        var positions = report.groups(false).get(group);
        return positions != null && replacements.getOrDefault(group, 0) == positions.size();
    }

    public boolean replaceMissing(String group, net.minecraft.item.ItemStack stack) {
        if (!active || submitting() || offsets == null) return false;
        var missing = report.groups(false);
        if (missing.isEmpty() || group != null && !missing.containsKey(group)) return false;
        boolean remove = group == null ? allReplaced() : replaced(group);
        var next = new ArrayList<>(offsets);
        if (remove) {
            var excluded = new java.util.HashSet<Vec3DInt>();
            replacements.entrySet().removeIf(entry -> {
                if (group != null && !group.equals(entry.getKey())) return false;
                excluded.addAll(missing.get(entry.getKey()).subList(0, entry.getValue()));
                return true;
            });
            next.removeIf(row -> excluded.contains(row.offset()));
        } else {
            var data = TileMaterial.data(stack);
            if (data == null || data.length != 2 && !(data.length == 4 && TileMaterial.generated(data[3])))
                return false;
            var block = Block.getBlockById(data[0]);
            if (block == null || block == net.minecraft.init.Blocks.air) return false;
            if (data.length == 2 && block.hasTileEntity(data[1] & 15)) {
                if (!TileMaterial.recoverable(block, data[1])) return false;
                data = new int[] {data[0], data[1], 0, TileMaterial.EMPTY_FIXTURE};
            }
            String name = Block.blockRegistry.getNameForObject(block);
            fillGaps(next, group, name, data);
        }
        offsets = next;
        source = null;
        recountOmissions();
        rebuildPreview();
        return true;
    }

    void fillGaps(List<ClipboardBlock> next, String group, String name, int[] data) {
        for (var entry : report.groups(false).entrySet()) {
            if (group != null && !group.equals(entry.getKey())) continue;
            var positions = entry.getValue();
            for (int i = replacements.getOrDefault(entry.getKey(), 0); i < positions.size(); i++)
                next.add(ClipboardBlock.material(positions.get(i), name, data));
            replacements.put(entry.getKey(), positions.size());
        }
    }

    public int remainingGaps() {
        int gaps = report.missing();
        for (int count : replacements.values()) gaps -= count;
        return gaps;
    }

    private void recountOmissions() {
        missingTiles = remainingGaps() + report.reset();
    }

    public boolean allReplaced() {
        return !replacements.isEmpty() && remainingGaps() == 0;
    }

    public boolean worldAxes;
    public boolean worldScale;

    public Vec3DFloat scalingAxes() {
        return worldScale ? Vec3DFloat.ZERO : rot;
    }

    public Vec3DFloat pivotOffset() {
        return worldScale ? pivot.worldOffset(Vec3DFloat.ONE, rot).times(scale) : pivot.worldOffset(scale, rot);
    }

    public boolean worldRotation;

    public Vec3DFloat rotationAxes() {
        return worldRotation ? Vec3DFloat.ZERO : rot;
    }

    public boolean snapToGround;

    public final MoveCommand command = new MoveCommand();

    public PasteHistory.Pose pose() {
        return new PasteHistory.Pose(anchorF, rot, scale, Collections.emptyList(), worldScale);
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
        if (active) history.recordPose(pose());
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
        worldScale = pose.worldScale();
        rebuildPreview();
    }

    /** Translation keeps the same bottom offset even for a rotated or scaled preview. */
    public void translate(Vec3DFloat position, World world, boolean snap) {
        Vec3DInt previous = anchor;
        anchorF = position;
        anchor = Vec3DInt.floor(position);
        if (snap && work == null && bottomOffset != Integer.MAX_VALUE) {
            int shift = GroundSnap.offset(world, center(), anchor.y() + bottomOffset, Collections.emptySet());
            anchor = anchor.plus(Vec3DInt.from(0, shift, 0));
            anchorF = Vec3DFloat.from(position.x(), anchor.y(), position.z());
        }
        if (!previous.equals(anchor)) {
            if (work == null
                    && preview != null
                    && !outsideWorld
                    && !mirrorInvalid
                    && !MirrorOrigin.PASTE.enabled()
                    && !preview.proposed.isEmpty()
                    && anchor.y() + bottomOffset >= 0
                    && anchor.y() + topOffset <= 255) {
                preview = preview.translated(anchor.minus(previous));
                drawnAnchor = anchor;
            } else rebuildPreview();
        }
        if (work != null && snap) pendingGround = world;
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
        archive = sel.tileArchive;
        archiveCount = sel.tileCount;
        firstHandle = sel.firstTile;
        report.merge(sel.clipboardReport());
        refreshOmissions();
        recountOmissions();
    }

    static boolean validImportSize(Vec3DFloat size, boolean image, boolean volume, Vec3DInt original) {
        if (!image && !volume) return true;
        long cells = Math.round(size.x()) * (long) Math.round(size.y()) * Math.round(size.z());
        long limit = volume ? Math.max(1048576L, (long) original.x() * original.y() * original.z()) : 65536L;
        return size.max() <= (image ? 256 : 2048) && cells <= limit;
    }

    public void refreshOmissions() {
        if (!active || offsets == null) return;
        var kept = new ArrayList<ClipboardBlock>();
        for (var o : offsets)
            if (BlueprintMaterials.rejected(o.handle())) report.add(o.registryName(), o.meta(), o.offset(), false);
            else kept.add(o);
        if (kept.size() == offsets.size()) return;
        recountOmissions();
        offsets = kept;
        source = null;
        rebuildPreview();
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
        allowPartial = DimensiumConfig.partialByDefault();
        protectTiles = false;
        missingTiles = 0;
        report = new ClipboardReport();
        replacements.clear();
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
        stopBake();
        preview = null;
        source = null;
        groups = null;
        archive = null;
        layout = null;
        background = world != null;
        bottomOffset = Integer.MAX_VALUE;
        topOffset = Integer.MIN_VALUE;
        outsideWorld = false;
        mirrorInvalid = false;
        offsets = blocks;
        List<ClipboardBlock> supported = null;
        for (int i = 0; i < blocks.size(); i++) {
            var row = blocks.get(i);
            if (TileMaterial.auxiliaryLight(row.registryName())) {
                if (supported == null) supported = new ArrayList<>(blocks.subList(0, i));
                continue;
            }
            if (row.kind() == 0 && row.snapshot() == 0) {
                Block b = Block.getBlockFromName(row.registryName());
                boolean absent =
                        b == null || b == net.minecraft.init.Blocks.air && !"minecraft:air".equals(row.registryName());
                if (absent || b.hasTileEntity(row.meta() & 15)) {
                    if (supported == null) supported = new ArrayList<>(blocks.subList(0, i));
                    boolean empty = TileMaterial.recoverable(b, row.meta());
                    report.add(
                            row.registryName(),
                            row.meta(),
                            row.offset(),
                            empty
                                    ? ClipboardReport.Reason.DEFAULT
                                    : absent ? ClipboardReport.Reason.ABSENT : ClipboardReport.Reason.NO_DATA);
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
        replacements.clear();
        allowPartial = false;
        protectTiles = false;
        command.reset();
        history.clear();
        offsets = null;
        stopBake();
        source = null;
        groups = null;
        archive = null;
        layout = null;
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
        stopBake();
        if (offsets == null) {
            preview = null;
            return;
        }
        if (source == null || source.revision != TileVisuals.INSTANCE.revision())
            source = new PasteBake.Source(offsets, clipDim);
        var request = new PasteBake(source, anchor, scale, rot, worldScale);
        if (background
                && !DimensiumConfig.immediatePreviews
                && (offsets.size() > 4096
                        || preview != null && preview.proposed.size() > 4096
                        || offsets.size() * Math.abs(scale.x() * scale.y() * scale.z()) > 4096)) {
            var old = preview;
            var previous = drawnAnchor;
            boolean sections = !MirrorOrigin.PASTE.enabled() && offsets.size() > 4096;
            work = BAKER.submit(() -> {
                var baked = request.build();
                if (sections && baked.p.proposed.size() > 4096)
                    baked.layout = new PreviewLayout(baked.p, baked.anchor, old, previous, baked.source.solids);
                return baked;
            });
        } else publish(request.build());
    }

    private void publish(PasteBake result) {
        bottomOffset = result.bottomOffset;
        topOffset = result.topOffset;
        outsideWorld = result.outsideWorld;
        mirrorInvalid = !MirrorOrigin.PASTE.expand(result.p, null);
        layout = MirrorOrigin.PASTE.enabled() ? null : result.layout;
        drawnAnchor = result.anchor;
        preview = result.p;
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
        if (preparing()) return Collections.emptyList();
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
