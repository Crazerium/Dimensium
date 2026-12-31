/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.history;

import com.github.bsideup.jabel.Desugar;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.creating.modelling.ModellingToolState;
import github.thehighcruw.dimensium.editor.tool.creating.path.PathToolState;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.creating.stamp.StampBrushInput;
import github.thehighcruw.dimensium.editor.tool.manipulating.elevation.TerrainClient;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.EditorFiles;
import github.thehighcruw.dimensium.network.PacketCancelEdit;
import github.thehighcruw.dimensium.network.PacketEditProgress;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketTerrain;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

@SideOnly(Side.CLIENT)
public class ClientEditHistory {

    public static final ClientEditHistory INSTANCE = new ClientEditHistory();

    /**
     * @param before {x,y,z,id,meta}
     * @param after  {x,y,z,id,meta}
     */
    @Desugar
    public record Entry(String action, int[][] before, int[][] after, int transaction, SelectionState.Delta selection) {

        public Entry(String action, int[][] before, int[][] after, int transaction) {
            this(action, before, after, transaction, null);
        }

        // Only edits in this session can receive a cancellation acknowledgement.
        public Entry(String action, int[][] before, int[][] after) {
            this(action, before, after, 0);
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Map<Entry, Runnable> paths = new java.util.WeakHashMap<>();
    private final Map<Entry, StackPlacement.Draft> stacks = new java.util.WeakHashMap<>();
    private final Map<Entry, java.util.function.Consumer<Boolean>> localActions = new java.util.WeakHashMap<>();

    private final Map<Entry, Long> terrain = new java.util.WeakHashMap<>();

    public void recordTerrain(long id, String action) {
        var entry = new Entry(action, new int[0][], new int[0][]);
        terrain.put(entry, id);
        append(entry);
    }

    public void recordLocal(String name, java.util.function.Consumer<Boolean> action) {
        var entry = new Entry(name, new int[0][], new int[0][]);
        localActions.put(entry, action);
        append(entry);
    }

    public void rememberStack(int tx, StackPlacement.Draft draft) {
        for (int i = entries.size() - 1; tx != 0 && i >= 0; i--) {
            Entry entry = entries.get(i);
            if (entry.transaction == tx) {
                stacks.put(entry, draft);
                return;
            }
        }
    }

    private Entry restored;
    private long restoredRevision;

    // Once a restored draft is exhausted, further undo traverses whole edits.
    // Keep redo on the global timeline until the user enters a draft again.
    private boolean leavingDraft;

    private void exitEmptyDraft() {
        if (restored == null) return;
        Tool tool = draftTools.get(restored);
        if (tool == null || revision(tool) != restoredRevision) return;
        if (tool == Tool.SHAPE) ShapePlacementState.INSTANCE.cancel();
        else if (tool == Tool.STAMP) StampBrushInput.INSTANCE.cancelRestored();
        else if (tool == Tool.PATH) {
            var path = PathToolState.INSTANCE;
            if (!path.points.isEmpty() || path.hasStep(false)) return;
            path.clear();
        } else {
            var model = ModellingToolState.INSTANCE;
            if (!model.allPoints().isEmpty() || model.steps(false) > 0) return;
            model.clear();
        }
        restored = null;
        leavingDraft = true;
    }

    private static long revision(Tool tool) {
        if (tool == Tool.SHAPE) return ShapePlacementState.INSTANCE.revision();
        if (tool == Tool.STAMP) return StampBrushInput.INSTANCE.revision();
        return tool == Tool.MODELLING ? ModellingToolState.INSTANCE.revision() : PathToolState.INSTANCE.revision();
    }

    private final Map<Entry, Tool> draftTools = new java.util.WeakHashMap<>();
    private final Map<Entry, SelectionState.Delta> automaticSelections = new java.util.WeakHashMap<>();
    private int completingTx;
    private final java.util.Set<Entry> paintStrokes = Collections.newSetFromMap(new java.util.WeakHashMap<>());

    public void rememberPaint(int tx) {
        if (tx != 0 && pointer >= 0 && entries.get(pointer).transaction() == tx) paintStrokes.add(entries.get(pointer));
    }

    public Entry lastPaint() {
        for (int i = pointer; i >= 0; i--) {
            Entry e = entries.get(i);
            if (paintStrokes.contains(e)) return e;
        }
        return null;
    }

    /** Keep selection changes caused by an edit in the same Undo step as its blocks. */
    public void finishEdit(int tx, int completed) {
        completingTx = tx;
        try {
            BlockSender.applied(tx, completed);
        } finally {
            completingTx = 0;
        }
    }

    private void replaySelection(Entry entry, boolean forward) {
        SelectionState.Delta change = automaticSelections.get(entry);
        if (change != null) change.apply(SelectionState.INSTANCE, forward);
    }

    public void rememberPath(int tx, Runnable restore) {
        rememberDraft(tx, restore, Tool.PATH);
    }

    public void rememberDraft(int tx, Runnable restore, Tool tool) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (e.transaction == tx) {
                paths.put(e, restore);
                draftTools.put(e, tool);
                break;
            }
        }
    }

    /** A selection change can arrive while a server replay is in flight. Never advance an unrelated entry. */
    public Runnable onReplay(boolean redo) {
        int index = redo ? pointer + 1 : pointer;
        Entry expected = entries.get(index);
        return () -> {
            int current = redo ? pointer + 1 : pointer;
            if (current < 0 || current >= entries.size() || entries.get(current) != expected) return;
            if (redo) afterRedo();
            else afterUndo();
        };
    }

    private void afterUndo() {
        if (pointer < 0) return;
        exitEmptyDraft();
        Entry change = entries.get(pointer);
        commitUndo();
        replaySelection(change, false);
        StackPlacement.Draft stack = stacks.get(change);
        if (stack != null) StackPlacement.INSTANCE.restore(stack);
        Runnable restore = paths.get(change);
        Tool tool = draftTools.get(change);
        if (!leavingDraft
                && restore != null
                && switch (tool) {
                    case PATH -> PathToolState.INSTANCE.points.isEmpty();
                    case SHAPE -> !ShapePlacementState.INSTANCE.active;
                    case STAMP -> !StampBrushInput.INSTANCE.hasStroke();
                    default -> ModellingToolState.INSTANCE.allPoints().isEmpty();
                }) {
            DimensiumEditorMode.INSTANCE.selectTool(tool);
            restore.run();
            restored = change;
            restoredRevision = revision(tool);
        }
    }

    private void afterRedo() {
        leavingDraft = false;
        commitRedo();
        replaySelection(entries.get(pointer), true);
        if (restored != null
                && pointer >= 0
                && entries.get(pointer) == restored
                && restoredRevision == revision(draftTools.get(restored))) {
            if (draftTools.get(restored) == Tool.SHAPE) ShapePlacementState.INSTANCE.cancel();
            else if (draftTools.get(restored) == Tool.STAMP) StampBrushInput.INSTANCE.cancelRestored();
            else if (draftTools.get(restored) == Tool.MODELLING) ModellingToolState.INSTANCE.clear();
            else PathToolState.INSTANCE.clear();
        }
        restored = null;
    }

    public int pointer = -1;
    private boolean loaded = false;

    private long showCompletionUntil;

    public boolean showCompletion() {
        return phase == PacketEditProgress.DONE && showCompletionUntil != 0 && System.nanoTime() < showCompletionUntil;
    }

    private int progressTx;
    private int phase = PacketEditProgress.DONE;
    private int completed, total;
    private boolean cancelling;
    private boolean undoAfterUpdates;

    private boolean currentTransaction(int tx) {
        return tx != 0 && pointer >= 0 && pointer < entries.size() && entries.get(pointer).transaction == tx;
    }

    public boolean busy() {
        return TerrainClient.busy() || phase != PacketEditProgress.DONE || BlockSender.replayPending();
    }

    public boolean canCancel() {
        if (TerrainClient.busy()) return !TerrainClient.cancelling();
        return !cancelling
                && (phase == PacketEditProgress.WRITING
                        || (phase == PacketEditProgress.UPDATING && currentTransaction(progressTx)));
    }

    public boolean cancelling() {
        if (TerrainClient.busy()) return TerrainClient.cancelling();
        return cancelling;
    }

    public void requestCancel() {
        if (TerrainClient.busy()) {
            TerrainClient.cancel();
            return;
        }
        if (!canCancel()) return;
        cancelling = true;
        // Once all blocks are written, let the server finish lighting and chunk notifications.
        if (phase == PacketEditProgress.UPDATING) undoAfterUpdates = true;
        else PacketHandler.CHANNEL.sendToServer(new PacketCancelEdit(progressTx));
    }

    public float fraction() {
        if (TerrainClient.busy()) return TerrainClient.fraction();
        return total <= 0 ? 0 : Math.min(1f, (float) completed / total);
    }

    public String progressText() {
        if (TerrainClient.busy()) return TerrainClient.progress();
        if (phase == PacketEditProgress.REVERTING) return I18n.format("dimensium.work.reverting", completed, total);
        if (undoAfterUpdates) return I18n.format("dimensium.work.rollback");
        if (phase == PacketEditProgress.DONE && showCompletion())
            return I18n.format("dimensium.work.finished", completed);
        String key = phase == PacketEditProgress.UPDATING ? "dimensium.work.updating" : "dimensium.work.writing";
        return I18n.format(key) + "  " + completed + " / " + total;
    }

    public void updateProgress(int txId, int state, int count, int size) {
        boolean finishUndo =
                state == PacketEditProgress.DONE && txId == progressTx && undoAfterUpdates && currentTransaction(txId);
        if (txId != progressTx || state == PacketEditProgress.DONE || state == PacketEditProgress.CANCELLED) {
            cancelling = false;
            undoAfterUpdates = false;
        }
        if (state == PacketEditProgress.UPDATING && cancelling) undoAfterUpdates = true;
        if (state == PacketEditProgress.CANCELLED) {
            if (count == 0 && txId != 0) {
                for (int i = entries.size() - 1; i >= 0; i--) {
                    if (entries.get(i).transaction != txId) continue;
                    entries.remove(i);
                    if (pointer >= i) pointer--;
                    save();
                    break;
                }
            }
            boolean kept = trimCancelledEntry(entries, txId, count, size);
            if (kept) save();
            StatusBar.INSTANCE.showMessage(
                    count == 0
                            ? "dimensium.work.cancelled"
                            : kept ? "dimensium.work.stopped" : "dimensium.work.stopped_no_history",
                    count,
                    size);
        }
        progressTx = txId;
        phase = state;
        showCompletionUntil =
                state == PacketEditProgress.DONE && count > 0 && count == size ? System.nanoTime() + 1_200_000_000L : 0;
        completed = count;
        total = size;
        if (finishUndo) EditorActions.undoHistory();
    }

    static boolean trimCancelledEntry(List<Entry> history, int txId, int count, int size) {
        if (txId == 0 || count <= 0 || count >= size) return false;
        // A server-side tool can add another entry before the cancellation arrives.
        for (int i = history.size() - 1; i >= 0; i--) {
            Entry entry = history.get(i);
            if (entry.transaction != txId) continue;
            if (entry.before.length != size || entry.after.length != size) return false;
            history.set(
                    i, new Entry(entry.action, Arrays.copyOf(entry.before, count), Arrays.copyOf(entry.after, count)));
            return true;
        }
        return false;
    }

    // ── Read API (used by RightPanelSections) ─────────────────────────────────

    public List<String> actionNames() {
        ensureLoaded();
        List<String> names = new ArrayList<>(entries.size());
        for (Entry e : entries) names.add(e.action);
        return names;
    }

    // ── Called by PacketHistoryEntry.executeClient ────────────────────────────

    public void addEntry(int txId, String action, int[][] before, int[][] after) {
        append(new Entry(action, before, after, txId));
    }

    public void recordSelection(SelectionState.Delta change) {
        if (currentTransaction(completingTx)) {
            automaticSelections.put(entries.get(pointer), change);
            return;
        }
        var entry = new Entry(I18n.format("dimensium.ui.window.selection"), null, null, 0, change);
        draftTools.put(entry, DimensiumEditorMode.INSTANCE.getSelectedTool());
        append(entry);
    }

    /** Selection deltas cannot be replayed safely after unrecorded selections. */
    public boolean selectionStep(int index, Tool tool) {
        if (index < 0 || index >= entries.size()) return false;
        Entry entry = entries.get(index);
        return entry.selection != null && draftTools.get(entry) == tool;
    }

    public String selectionLabel(int index) {
        var delta = entries.get(index).selection;
        int plus = delta.added().length, minus = delta.removed().length;
        if (plus == 0) return "-" + minus;
        if (minus == 0) return "+" + plus;
        return "+" + plus + "   -" + minus;
    }

    public void forgetSelections() {
        automaticSelections.clear();
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).selection == null) continue;
            entries.remove(i);
            if (pointer >= i) pointer--;
        }
    }

    public boolean stepSelection(boolean redo) {
        ensureLoaded();
        int index = redo ? pointer + 1 : pointer;
        if (index < 0 || index >= entries.size()) return false;
        var entry = entries.get(index);
        Long terrainId = terrain.get(entry);
        if (terrainId != null) {
            TerrainClient.replay(terrainId, redo, () -> {
                if (index < entries.size() && entries.get(index) == entry && index == (redo ? pointer + 1 : pointer)) {
                    if (redo) commitRedo();
                    else commitUndo();
                }
            });
            return true;
        }
        var local = localActions.get(entries.get(index));
        if (local != null) {
            if (!redo) exitEmptyDraft();
            else leavingDraft = false;
            local.accept(redo);
            pointer += redo ? 1 : -1;
            return true;
        }
        SelectionState.Delta delta = entries.get(index).selection;
        if (delta == null) return false;
        if (!redo) exitEmptyDraft();
        else leavingDraft = false;
        delta.apply(SelectionState.INSTANCE, redo);
        pointer += redo ? 1 : -1;
        return true;
    }

    private void forgetTerrain(Entry entry) {
        Long id = terrain.remove(entry);
        if (id != null) PacketHandler.CHANNEL.sendToServer(new PacketTerrain(id, PacketTerrain.FORGET));
    }

    private void append(Entry entry) {
        ensureLoaded();
        leavingDraft = false;
        restored = null;
        boolean persist = entry.selection == null && !localActions.containsKey(entry);
        while (entries.size() > pointer + 1) {
            Entry removed = entries.remove(entries.size() - 1);
            forgetTerrain(removed);
            persist |= removed.selection == null;
        }
        entries.add(entry);
        pointer = entries.size() - 1;

        long maxBytes = (long) DimensiumConfig.editHistoryMaxMb * 1024L * 1024L;
        long bytes = totalBytes();
        while (bytes > maxBytes && !entries.isEmpty()) {
            Entry removed = entries.remove(0);
            forgetTerrain(removed);
            bytes -= entryByteSize(removed);
            persist |= removed.selection == null;
            pointer = Math.max(-1, pointer - 1);
        }
        if (persist) save();
    }

    // ── Undo / Redo ───────────────────────────────────────────────────────────

    /** Returns the action name of the entry that would be undone, or null if nothing to undo. */
    public String peekUndoName() {
        ensureLoaded();
        if (pointer < 0 || pointer >= entries.size()) return null;
        return entries.get(pointer).action;
    }

    /** Returns the action name of the entry that would be redone, or null if nothing to redo. */
    public String peekRedoName() {
        ensureLoaded();
        int next = pointer + 1;
        if (next >= entries.size()) return null;
        return entries.get(next).action;
    }

    /** Returns the before-state to apply on undo, or null if nothing to undo. Does NOT move pointer. */
    public List<int[]> peekUndo() {
        ensureLoaded();
        if (pointer < 0) return null;
        if (entries.get(pointer).selection != null) return null;
        return Arrays.asList(entries.get(pointer).before);
    }

    /** Returns the after-state expected in the world when undoing (used for mismatch check). */
    public int[][] peekUndoExpected() {
        ensureLoaded();
        if (pointer < 0) return null;
        return entries.get(pointer).after;
    }

    /** Commits the undo: moves pointer back and saves. Call after applying (or skipping) the blocks. */
    public void commitUndo() {
        if (pointer < 0) return;
        pointer--;
        save();
    }

    /** Returns the after-state to apply on redo, or null if nothing to redo. Does NOT move pointer. */
    public List<int[]> peekRedo() {
        ensureLoaded();
        int next = pointer + 1;
        if (next >= entries.size()) return null;
        if (entries.get(next).selection != null) return null;
        return Arrays.asList(entries.get(next).after);
    }

    /** Returns the before-state expected in the world when redoing (used for mismatch check). */
    public int[][] peekRedoExpected() {
        ensureLoaded();
        int next = pointer + 1;
        if (next >= entries.size()) return null;
        return entries.get(next).before;
    }

    /** Commits the redo: advances pointer and saves. Call after applying (or skipping) the blocks. */
    public void commitRedo() {
        int next = pointer + 1;
        if (next >= entries.size()) return;
        pointer = next;
        save();
    }

    // ── Persistence ───────────────────────────────────────────────────────────

    public void ensureLoaded() {
        if (!loaded) {
            load();
            loaded = true;
        }
    }

    private long entryByteSize(Entry e) {
        if (e.selection != null) return 80L + 8L * (e.selection.removed().length + e.selection.added().length);
        SelectionState.Delta auto = automaticSelections.get(e);
        long autoBytes = auto == null ? 0 : 8L * (auto.removed().length + auto.added().length);
        return (long) (e.before.length + e.after.length) * 20 + e.action.length() * 2L + autoBytes;
    }

    public long totalBytes() {
        long sum = 0;
        for (Entry e : entries) sum += entryByteSize(e);
        return sum;
    }

    public long entryBytes(int i) {
        return entryByteSize(entries.get(i));
    }

    public void clear() {
        ensureLoaded();
        for (Entry entry : entries) forgetTerrain(entry);
        automaticSelections.clear();
        paths.clear();
        stacks.clear();
        leavingDraft = false;
        localActions.clear();
        draftTools.clear();
        paintStrokes.clear();
        restored = null;
        entries.clear();
        pointer = -1;
        save();
    }

    public void reset() {
        TerrainClient.reset();
        terrain.clear();
        automaticSelections.clear();
        paths.clear();
        stacks.clear();
        leavingDraft = false;
        localActions.clear();
        draftTools.clear();
        paintStrokes.clear();
        restored = null;
        phase = PacketEditProgress.DONE;
        showCompletionUntil = 0;
        undoAfterUpdates = false;
        cancelling = false;
        entries.clear();
        pointer = -1;
        loaded = false;
        checkedCut = null;
    }

    private String worldId() {
        Minecraft mc = Minecraft.getMinecraft();
        String raw;
        if (mc.isSingleplayer()) {
            raw = "sp_" + mc.getIntegratedServer().getFolderName();
        } else {
            ServerData server = mc.func_147104_D();
            raw = "mp_" + (server != null ? server.serverIP : "unknown");
        }
        return raw.replaceAll("[^A-Za-z0-9._\\-]", "_");
    }

    private File playerFile(String suffix) {
        Minecraft mc = Minecraft.getMinecraft();
        String uuid = mc.thePlayer.getUniqueID().toString();
        return new File(EditorFiles.path("internals/history", "dimensium_history"), uuid + "/" + worldId() + suffix);
    }

    private File cutFile() {
        return playerFile(".dim" + Minecraft.getMinecraft().thePlayer.dimension + ".cut.dblueprint");
    }

    /** Independent of undo history, which only arrives after the server receives the entire cut. */
    public void backupCut(SelectionState sel) throws IOException {
        Blueprint cut = Blueprint.fromClipboard("Cut", Collections.emptyList(), sel.clipboard, sel.clipDim, null);
        replaceFile(cutFile().toPath(), out -> BlueprintIO.write(cut, out));
        checkedCut = null;
    }

    private File checkedCut;
    private long checkedAt;
    private boolean cutAvailable;

    public boolean hasLastCut() {
        File file = cutFile();
        long now = System.nanoTime();
        if (!file.equals(checkedCut) || now - checkedAt >= 500_000_000L) {
            checkedCut = file;
            checkedAt = now;
            cutAvailable = file.isFile() && file.length() > 0;
        }
        return cutAvailable;
    }

    public void loadLastCut() {
        File file = cutFile();
        if (!file.isFile()) {
            StatusBar.INSTANCE.showMessage("dimensium.clipboard.no_cut");
            return;
        }
        try {
            Blueprint cut = BlueprintIO.load(file);
            if (cut.copyToClipboard(SelectionState.INSTANCE)) {
                ClipboardPlacementState.INSTANCE.cancel();
                StatusBar.INSTANCE.showMessage("dimensium.clipboard.loaded");
                return;
            }
        } catch (IOException e) {
            Dimensium.logger.warn("Could not read the last cut from {}", file, e);
        }
        StatusBar.INSTANCE.showMessage("dimensium.clipboard.load_failed");
    }

    @FunctionalInterface
    interface Writer {

        void write(OutputStream stream) throws IOException;
    }

    static void replaceFile(Path target, Writer writer) throws IOException {
        Path parent = Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(parent, "dimensium-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                writer.write(out);
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public void save() {
        File file = playerFile(".dat");
        try {
            replaceFile(file.toPath(), stream -> writeHistory(stream, entries, pointer));
        } catch (IOException e) {
            Dimensium.logger.warn("Could not save edit history to {}", file, e);
            StatusBar.INSTANCE.showMessage("dimensium.history.save_failed");
        }
    }

    private static boolean persistent(Entry e) {
        if (e.selection != null || (e.before.length == 0 && e.after.length == 0)) return false;
        for (int[] row : e.before) if (row.length > 5) return false;
        for (int[] row : e.after) if (row.length > 5) return false;
        return true;
    }

    static void writeHistory(OutputStream stream, List<Entry> entries, int pointer) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(stream)))) {
            // Selection deltas only apply to this editor session. Keep the disk format world-only.
            int diskPointer = -1;
            int diskSize = 0;
            for (int i = 0; i < entries.size(); i++) {
                if (!persistent(entries.get(i))) continue;
                diskSize++;
                if (i <= pointer) diskPointer++;
            }
            out.writeInt(diskPointer);
            out.writeInt(diskSize);
            for (Entry e : entries) {
                if (!persistent(e)) continue;
                byte[] nameBytes = e.action.getBytes(StandardCharsets.UTF_8);
                out.writeInt(nameBytes.length);
                out.write(nameBytes);
                writeBlockArray(out, e.before);
                writeBlockArray(out, e.after);
            }
        }
    }

    private void load() {
        entries.clear();
        pointer = -1;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        File file = playerFile(".dat");
        if (!file.exists()) return;
        try (DataInputStream in =
                new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(file))))) {
            pointer = in.readInt();
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                int nameLen = in.readInt();
                byte[] nameBytes = new byte[nameLen];
                in.readFully(nameBytes);
                String action = new String(nameBytes, StandardCharsets.UTF_8);
                int[][] before = readBlockArray(in);
                int[][] after = readBlockArray(in);
                entries.add(new Entry(action, before, after));
            }
        } catch (IOException e) {
            Dimensium.logger.warn("Could not load edit history from {}", file, e);
            entries.clear();
            pointer = -1;
        }
    }

    private static void writeBlockArray(DataOutputStream out, int[][] arr) throws IOException {
        out.writeInt(arr.length);
        for (int[] b : arr) {
            out.writeInt(b[0]);
            out.writeInt(b[1]);
            out.writeInt(b[2]);
            out.writeInt(b[3]);
            out.writeInt(b[4]);
        }
    }

    private int[][] readBlockArray(DataInputStream in) throws IOException {
        int len = in.readInt();
        int[][] arr = new int[len][5];
        for (int i = 0; i < len; i++) {
            arr[i][0] = in.readInt();
            arr[i][1] = in.readInt();
            arr[i][2] = in.readInt();
            arr[i][3] = in.readInt();
            arr[i][4] = in.readInt();
        }
        return arr;
    }
}
