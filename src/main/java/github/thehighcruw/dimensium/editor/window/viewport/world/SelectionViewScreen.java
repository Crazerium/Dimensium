/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.viewport.world;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.creating.shape.ShapePlacementState;
import github.thehighcruw.dimensium.editor.tool.manipulating.move.MoveToolState;
import github.thehighcruw.dimensium.editor.tool.selecting.StackPlacement;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** An isolated orbit view of the editor model. Never re-enter EntityRenderer or move the player camera. */
public final class SelectionViewScreen extends GuiScreen {

    private static final int LIMIT = 8192;
    private int list;
    private ChangeProposal displayed;
    private int count = -1;
    private long revision = -1, materials = -1;
    private double radius;
    private float pitch = 26, yaw = -36, zoom = 1, panX, panY;
    private int startX, startY;
    private String message = "";
    private boolean refresh = true;
    private LocalScene scene;

    private void focusScene() {
        var sel = SelectionState.INSTANCE;
        Vec3DInt center = sel.hasSelection()
                ? sel.min().plus(sel.width() / 2, sel.height() / 2, sel.depth() / 2)
                : CameraTarget.pastePosition(new Vec3DInt(1, 1, 1));
        scene.center(center);
        refresh = true;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public String toString() {
        return "Dimensium - Selection";
    }

    private static ChangeProposal current() {
        var paste = ClipboardPlacementState.INSTANCE;
        if (paste.active) return paste.preview;
        var move = MoveToolState.INSTANCE;
        if (move.active) return move.preview;
        var shape = ShapePlacementState.INSTANCE;
        if (shape.active) return shape.preview;
        var stack = StackPlacement.INSTANCE;
        return stack.active() ? stack.preview : null;
    }

    private void discard() {
        if (list != 0) GL11.glDeleteLists(list, 1);
        list = 0;
    }

    @Override
    public void onGuiClosed() {
        discard();
    }

    private static final class ViewAccess extends GhostBlockAccess {

        private final Map<Long, TileVisuals.Visual> live = new HashMap<>();

        ViewAccess(Map<Long, int[]> cells) {
            super(cells);
        }

        @Override
        TileVisuals.Visual visual(int x, int y, int z) {
            var tile = live.get(ChangeProposal.packKey(x, y, z));
            return tile == null ? super.visual(x, y, z) : tile;
        }
    }

    private void update() {
        var selection = SelectionState.INSTANCE;
        var preview = current();
        if (scene != null) {
            if (mc.theWorld == null) {
                discard();
                return;
            }
            if (refresh) {
                scene.reset();
                refresh = false;
            }
            if (!scene.advance(mc.theWorld, preview, System.nanoTime())) return;
        }
        int size = scene != null ? scene.occupied.size() : preview == null ? selection.size() : preview.proposed.size();
        if (scene == null
                && !refresh
                && displayed == preview
                && count == size
                && revision == selection.renderVersion
                && materials == TileVisuals.INSTANCE.revision()) return;
        discard();
        refresh = false;
        displayed = preview;
        count = size;
        revision = selection.renderVersion;
        materials = TileVisuals.INSTANCE.revision();
        message = I18n.format("dimensium.window.empty");
        if (size < 1 || mc.theWorld == null) return;
        if (size > LIMIT) {
            message = I18n.format("dimensium.window.limit", LIMIT);
            return;
        }
        var cells = new HashMap<Long, int[]>();
        var access = new ViewAccess(cells);
        var points = new ArrayList<Vec3DInt>();
        int loX = Integer.MAX_VALUE, loY = Integer.MAX_VALUE, loZ = Integer.MAX_VALUE;
        int hiX = Integer.MIN_VALUE, hiY = Integer.MIN_VALUE, hiZ = Integer.MIN_VALUE;
        Iterable<Long> keys = scene != null
                ? scene.occupied.keySet()
                : preview == null ? selection.getSelectedBlocks() : preview.proposed.keySet();
        for (long key : keys) {
            var p = scene == null && preview == null ? SelectionState.unpack(key) : ChangeProposal.unpackKey(key);
            int x = p.x(), y = p.y(), z = p.z();
            int[] data = preview == null ? null : preview.proposed.get(key);
            if (data == null) {
                Block block;
                if (scene != null) {
                    data = scene.occupied.get(key);
                    block = Block.getBlockById(data[0]);
                } else {
                    if (!mc.theWorld.blockExists(x, y, z)) continue;
                    block = mc.theWorld.getBlock(x, y, z);
                    data = new int[] {Block.getIdFromBlock(block), mc.theWorld.getBlockMetadata(x, y, z)};
                }
                if (block != null && block.hasTileEntity(data[1]) && mc.theWorld.blockExists(x, y, z)) {
                    var tile = mc.theWorld.getTileEntity(x, y, z);
                    if (tile != null) access.live.put(ChangeProposal.packKey(p), TileVisuals.describe(tile));
                }
            }
            if (data == null || data.length < 2 || data[0] <= 0) continue;
            cells.put(ChangeProposal.packKey(p), data);
            points.add(p);
            loX = Math.min(loX, x);
            loY = Math.min(loY, y);
            loZ = Math.min(loZ, z);
            hiX = Math.max(hiX, x);
            hiY = Math.max(hiY, y);
            hiZ = Math.max(hiZ, z);
        }
        if (points.isEmpty()) return;
        if (scene != null) {
            loX = scene.corner().x();
            loY = scene.corner().y();
            loZ = scene.corner().z();
            hiX = loX + LocalScene.SIDE - 1;
            hiY = loY + LocalScene.SIDE - 1;
            hiZ = loZ + LocalScene.SIDE - 1;
        }
        double w = hiX - loX + 1, h = hiY - loY + 1, d = hiZ - loZ + 1;
        radius = Math.sqrt(w * w + h * h + d * d);
        list = GL11.glGenLists(1);
        if (list == 0) return;
        var t = Tessellator.instance;
        GL11.glNewList(list, GL11.GL_COMPILE);
        try {
            t.setTranslation(-loX - w / 2, -loY - h / 2, -loZ - d / 2);
            GhostRenderer.renderBlocksPass(t, access, points);
        } catch (RuntimeException | LinkageError e) {
            try {
                t.draw();
            } catch (IllegalStateException idle) {
            }
            throw e;
        } finally {
            t.setTranslation(0, 0, 0);
            GL11.glEndList();
        }
        message = "";
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            GL11.glDepthMask(false);
            drawRect(0, 0, width, height, 0xff1d212b);
            GL11.glDepthMask(true);
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glColor4f(1, 1, 1, 1);
            update();
            if (list != 0) {
                double scale = .9 * zoom * Math.min(width, Math.max(1, height - 22)) / radius;
                GL11.glTranslated(width * .5 + panX, height * .5 + panY - 6, 100);
                // Preserve the GUI depth range when zoomed into a large model.
                GL11.glScaled(scale, -scale, Math.min(scale, 600 / radius));
                GL11.glRotatef(pitch, 1, 0, 0);
                GL11.glRotatef(yaw, 0, 1, 0);
                GL11.glCallList(list);
            }
        } catch (RuntimeException | LinkageError unavailable) {
            discard();
            message = I18n.format("dimensium.window.failed");
            Dimensium.logger.warn("Cannot draw detached selection", unavailable);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
        if (!message.isEmpty()) drawCenteredString(fontRendererObj, message, width / 2, height / 2, 0xffcb77);
        drawCenteredString(
                fontRendererObj,
                I18n.format(scene == null ? "dimensium.window.scene" : "dimensium.window.sceneKeys"),
                width / 2,
                5,
                0xffcb77);
        drawCenteredString(fontRendererObj, I18n.format("dimensium.window.controls"), width / 2, height - 14, 0xdddddd);
    }

    @Override
    protected void keyTyped(char ch, int key) {
        if (key == Keyboard.KEY_V) {
            if (scene == null) {
                scene = new LocalScene();
                focusScene();
            } else scene = null;
            refresh = true;
            return;
        }
        if (scene != null) {
            int step = isShiftKeyDown() ? 8 : 2;
            switch (key) {
                case Keyboard.KEY_HOME -> focusScene();
                case Keyboard.KEY_W -> scene.move(0, 0, -step);
                case Keyboard.KEY_S -> scene.move(0, 0, step);
                case Keyboard.KEY_D -> scene.move(step, 0, 0);
                case Keyboard.KEY_A -> scene.move(-step, 0, 0);
                case Keyboard.KEY_SPACE -> scene.move(0, step, 0);
                case Keyboard.KEY_C -> scene.move(0, -step, 0);
                default -> {}
            }
        }
        if (key == Keyboard.KEY_ESCAPE)
            github.thehighcruw.dimensium.editor.window.DetachedWindow.SELECTION.requestClose();
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        startX = x;
        startY = y;
        if (button == 1) {
            panX = panY = 0;
            zoom = 1;
            pitch = 26;
            yaw = -36;
            refresh = true;
        }
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long held) {
        if (button == 2 || isShiftKeyDown()) {
            panX += x - startX;
            panY += y - startY;
        } else if (button == 0) {
            yaw += (x - startX) * .6f;
            pitch = Math.min(90, Math.max(-90, pitch + (y - startY) * .6f));
        }
        startX = x;
        startY = y;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) zoom = Math.max(.1f, Math.min(8f, zoom * (wheel > 0 ? 1.15f : 1 / 1.15f)));
    }
}
