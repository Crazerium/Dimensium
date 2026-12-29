/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.manipulating.elevation;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.history.TerrainPlan;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.StatusBar;
import github.thehighcruw.dimensium.editor.tool.Tool;
import github.thehighcruw.dimensium.editor.tool.selecting.SelectedBlockState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.network.PacketHandler;
import github.thehighcruw.dimensium.network.PacketTerrain;
import github.thehighcruw.dimensium.network.PacketTerrainStatus;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import imgui.ImGui;
import imgui.type.ImInt;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/** Downsample only the wireframe. Transmit the actual sampled heights on explicit confirmation. */
@SideOnly(Side.CLIENT)
public final class TerrainClient {

    private static final ImInt x = new ImInt(), y = new ImInt(), z = new ImInt();
    private static TerrainPlan preview, upload;
    private static int cells, offset, processed, total;
    private static long transaction;
    private static Runnable onSuccess;
    private static boolean cancelling, generate;

    private TerrainClient() {}

    public static boolean busy() {
        return transaction != 0;
    }

    public static boolean cancelling() {
        return cancelling;
    }

    public static void reset() {
        checking = false;
        preview = null;
        upload = null;
        transaction = 0;
        onSuccess = null;
        cancelling = false;
        generate = false;
    }

    public static boolean previewing() {
        return preview != null;
    }

    public static boolean dismiss() {
        if (preview == null) return false;
        preview = null;
        return true;
    }

    static boolean prepare(HeightmapData image, int w, int d, int h, boolean fill, boolean palette) {
        if (busy()
                || ClientEditHistory.INSTANCE.busy()
                || EditorWork.active()
                || ClipboardPlacementState.INSTANCE.active
                || !TerrainPlan.valid(0, 0, 0, w, d, h)) return false;
        var ps = PaletteState.INSTANCE;
        int n = palette ? ps.palette.size() : 1;
        if (n == 0 || n > TerrainPlan.PALETTE) return false;
        var materials = new int[n];
        var weights = new int[n];
        int[] detail = new int[n], kind = new int[n];
        for (int i = 0; i < n; i++) {
            var stack = palette ? ps.palette.get(i) : SelectedBlockState.INSTANCE.selectedBlock;
            if (stack == null) return false;

            var data = TileMaterial.data(stack);
            if (data == null) return false;
            int id = data[0], meta = data[1];
            Block block = Block.getBlockById(id);
            if (id < 1 || id > 65535 || meta < 0 || meta > 15 || block.hasTileEntity(meta) != (data.length > 2))
                return false;
            if (data.length > 2) {
                if (data.length == 3 && data[2] <= 0) return false;
                detail[i] = data[2];
                kind[i] = data.length == 3 ? TerrainPlan.SNAPSHOT : data[3];
            }
            materials[i] = id << 4 | meta;
            weights[i] = palette ? ps.getWeight(i) : 1;
        }
        var world = Minecraft.getMinecraft().theWorld;
        var origin = CameraTarget.pastePosition(Vec3DInt.from(w, h, d));
        x.set(origin.x());
        y.set(Math.max(0, Math.min(256 - h, origin.y())));
        z.set(origin.z());
        var levels = new byte[w * d];
        preview = null;
        generate = false;
        EditorWork.start(
                levels.length,
                () -> world == Minecraft.getMinecraft().theWorld
                        && DimensiumEditorMode.INSTANCE.getSelectedTool() == Tool.ELEVATION,
                i -> levels[i] = (byte) image.level(i % w, i / w, w, d, h),
                () -> {
                    var plan = new TerrainPlan(0, 0, 0, w, d, h, fill, false, materials, weights, levels, detail, kind);
                    cells = plan.count();
                    preview = plan;
                },
                () -> StatusBar.INSTANCE.showMessage("dimensium.work.cancelled"));
        return true;
    }

    static void controls() {
        var p = preview;
        if (p == null) return;
        ImGui.textWrapped(I18n.format("dimensium.terrain.review", p.width, p.depth, p.height, cells));
        ImGui.inputInt("X##origin", x);
        ImGui.inputInt("Y##origin", y);
        ImGui.inputInt("Z##origin", z);
        if (ImGui.checkbox(I18n.format("dimensium.terrain.generate"), generate)) generate = !generate;
        boolean valid = TerrainPlan.valid(x.get(), y.get(), z.get(), p.width, p.depth, p.height);
        if (!valid) ImGui.textWrapped(I18n.format("dimensium.terrain.bounds"));
        ImGui.beginDisabled(
                !valid || ClientEditHistory.INSTANCE.busy() || BlockSender.pendingCount() != 0 || EditorWork.active());
        if (ImGui.button(I18n.format("dimensium.terrain.apply"))) {
            var ready = new TerrainPlan(
                    x.get(),
                    y.get(),
                    z.get(),
                    p.width,
                    p.depth,
                    p.height,
                    p.fill,
                    generate,
                    p.materials,
                    p.weights,
                    p.levels,
                    p.detail,
                    p.kind);
            transaction = java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
            processed = offset = 0;
            total = cells;
            upload = ready;
            preview = null;
        }
        ImGui.endDisabled();
        if (ImGui.button(I18n.format("dimensium.preview.cancel") + "##terrain")) dismiss();
    }

    public static void sendNext() {
        if (upload == null) return;
        for (int i = 0; i < 4; i++) {
            PacketHandler.CHANNEL.sendToServer(new PacketTerrain(transaction, upload, offset));
            offset += PacketTerrain.PART;
            if (offset >= upload.levels.length) {
                upload = null;
                break;
            }
        }
    }

    public static void replay(long id, boolean redo, Runnable commit) {
        transaction = id;
        onSuccess = commit;
        processed = total = 0;
        PacketHandler.CHANNEL.sendToServer(new PacketTerrain(id, redo ? PacketTerrain.REDO : PacketTerrain.UNDO));
    }

    public static void cancel() {
        if (!busy() || cancelling) return;
        cancelling = true;
        PacketHandler.CHANNEL.sendToServer(new PacketTerrain(transaction, PacketTerrain.CANCEL));
        if (upload != null) {
            reset();
            StatusBar.INSTANCE.showMessage("dimensium.work.cancelled");
        }
    }

    private static boolean checking;

    public static float fraction() {
        if (upload != null) return (float) offset / upload.levels.length;
        return total == 0 ? 0 : (float) processed / total;
    }

    public static String progress() {
        if (upload != null) return I18n.format("dimensium.terrain.upload", offset, upload.levels.length);
        return I18n.format(checking ? "dimensium.terrain.checking" : "dimensium.terrain.progress", processed, total);
    }

    public static void status(long id, int state, int count, int size, int bx, int by, int bz) {
        if (transaction != id) return;
        checking = state == PacketTerrainStatus.CHECKING;
        if (state == PacketTerrainStatus.RUNNING || checking) {
            processed = count;
            total = size;
            return;
        }
        var callback = onSuccess;
        reset();
        if (callback == null && count > 0)
            ClientEditHistory.INSTANCE.recordTerrain(id, I18n.format("dimensium.terrain.entry", count));
        if (state == PacketTerrainStatus.DONE) StatusBar.INSTANCE.clearWarning();
        if (state == PacketTerrainStatus.NBT_LIMIT) {
            StatusBar.INSTANCE.showMessage("dimensium.work.nbt_limit_at", bx, by, bz);
            return;
        }
        if (callback != null && state == PacketTerrainStatus.DONE) callback.run();
        String key =
                switch (state) {
                    case PacketTerrainStatus.DONE -> "finished";
                    case PacketTerrainStatus.REFUSED -> "refused";
                    case PacketTerrainStatus.FULL -> "full";
                    case PacketTerrainStatus.MISSING -> "missing";
                    case PacketTerrainStatus.STOPPED -> "stopped";
                    case PacketTerrainStatus.BLOCKED -> "blocked";
                    default -> "failed";
                };
        StatusBar.INSTANCE.showMessage("dimensium.terrain." + key, count, bx, by, bz);
    }

    public static void draw(Vec3DDouble camera) {
        var p = preview;
        if (p == null || DimensiumEditorMode.INSTANCE.getSelectedTool() != Tool.ELEVATION) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glColor4f(.25f, .9f, .8f, .9f);
        GL11.glLineWidth(1);
        for (int axis = 0; axis < 2; axis++) {
            int rows = axis == 0 ? p.width : p.depth, cols = axis == 0 ? p.depth : p.width;
            int n = Math.min(64, rows), m = Math.min(128, cols);
            for (int i = 0; i < n; i++) {
                int a = i * (rows - 1) / Math.max(1, n - 1);
                GL11.glBegin(GL11.GL_LINE_STRIP);
                for (int j = 0; j < m; j++) {
                    int b = j * (cols - 1) / Math.max(1, m - 1), dx = axis == 0 ? a : b, dz = axis == 0 ? b : a;
                    GL11.glVertex3d(
                            x.get() + dx + .5 - camera.x(),
                            y.get() + (p.levels[dz * p.width + dx] & 255) + 1 - camera.y(),
                            z.get() + dz + .5 - camera.z());
                }
                GL11.glEnd();
            }
        }
        GL11.glPopAttrib();
    }
}
