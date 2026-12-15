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
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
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
    public record Entry(String action, int[][] before, int[][] after) {}

    private final List<Entry> entries = new ArrayList<>();
    public int pointer = -1;
    private boolean loaded = false;

    // ── Read API (used by RightPanelSections) ─────────────────────────────────

    public List<String> actionNames() {
        ensureLoaded();
        List<String> names = new ArrayList<>(entries.size());
        for (Entry e : entries) names.add(e.action);
        return names;
    }

    // ── Called by PacketHistoryEntry.executeClient ────────────────────────────

    public void addEntry(String action, int[][] before, int[][] after) {
        ensureLoaded();
        while (entries.size() > pointer + 1) entries.remove(entries.size() - 1);
        entries.add(new Entry(action, before, after));
        pointer = entries.size() - 1;

        long maxBytes = (long) DimensiumConfig.editHistoryMaxMb * 1024L * 1024L;
        while (totalBytes() > maxBytes && !entries.isEmpty()) {
            entries.remove(0);
            pointer = Math.max(-1, pointer - 1);
        }
        save();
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
        return (long) (e.before.length + e.after.length) * 20 + e.action.length() * 2L;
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
        entries.clear();
        pointer = -1;
        save();
    }

    public void reset() {
        entries.clear();
        pointer = -1;
        loaded = false;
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
        return new File(mc.mcDataDir, "dimensium_history/" + uuid + "/" + worldId() + suffix);
    }

    private File cutFile() {
        return playerFile(".dim" + Minecraft.getMinecraft().thePlayer.dimension + ".cut.dblueprint");
    }

    /** Independent of undo history, which only arrives after the server receives the entire cut. */
    public void backupCut(SelectionState sel) throws IOException {
        Blueprint cut = Blueprint.fromClipboard("Cut", Collections.emptyList(), sel.clipboard, sel.clipDim, null);
        replaceFile(cutFile().toPath(), out -> BlueprintIO.write(cut, out));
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
            replaceFile(file.toPath(), this::writeHistory);
        } catch (IOException e) {
            Dimensium.logger.warn("Could not save edit history to {}", file, e);
            StatusBar.INSTANCE.showMessage("dimensium.history.save_failed");
        }
    }

    private void writeHistory(OutputStream stream) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(stream)))) {
            out.writeInt(pointer);
            out.writeInt(entries.size());
            for (Entry e : entries) {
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

    private void writeBlockArray(DataOutputStream out, int[][] arr) throws IOException {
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
