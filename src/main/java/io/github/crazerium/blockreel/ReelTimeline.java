/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

final class ReelTimeline extends GuiScreen {

    private final ReelSession session;
    private final ReelStudio thumbnails = new ReelStudio();
    private boolean confirmClose;
    private int mark = -1;
    private static final String[] MODES = {"Hold", "Linear", "Ease in", "Ease out", "Ease in/out"};
    private final String source;
    private final Runnable returnToEditor;
    private GuiTextField name, ticks;
    private String message = "";
    private float yaw = 38, pitch = 25, zoom = 1, panX, panY;
    private int mx, prevX, prevY;
    private final ReelCamera camera = new ReelCamera();
    private boolean onStrip, selecting;
    private final ReelMotion motion = new ReelMotion();

    ReelTimeline(Path directory, String source, Reel reel) throws IOException {
        this(source, new ReelSession(directory, reel), null);
    }

    ReelTimeline(String source, ReelSession session) {
        this(source, session, null);
    }

    ReelTimeline(String source, ReelSession session, Runnable returnToEditor) {
        this.returnToEditor = returnToEditor;
        this.source = source;
        this.session = session;
    }

    @Override
    public String toString() {
        return "Block Reel";
    }

    private String duration() {
        return Integer.toString(session.ticks());
    }

    @Override
    public void initGui() {
        int x = width / 2 - 145;
        int y = height - 187;
        var filename = name == null ? source + "_edit" : name.getText();
        name = new GuiTextField(fontRendererObj, x + 66, y + 19, 148, 18);
        name.setMaxStringLength(48);
        name.setText(filename);
        ticks = new GuiTextField(fontRendererObj, x + 96, y + 54, 68, 18);
        ticks.setText(duration());
        buttonList.clear();
        buttonList.add(new GuiButton(0, x + 218, y + 18, 72, 20, "Save copy"));
        buttonList.add(new GuiButton(1, x, y + 53, 30, 20, "<"));
        buttonList.add(new GuiButton(2, x + 34, y + 53, 30, 20, ">"));
        buttonList.add(new GuiButton(3, x + 168, y + 53, 30, 20, "-"));
        buttonList.add(new GuiButton(4, x + 202, y + 53, 30, 20, "+"));
        buttonList.add(new GuiButton(5, x, y + 83, 62, 20, "Earlier"));
        buttonList.add(new GuiButton(6, x + 66, y + 83, 62, 20, "Later"));
        buttonList.add(new GuiButton(7, x + 132, y + 83, 76, 20, "Duplicate"));
        buttonList.add(new GuiButton(8, x + 212, y + 83, 78, 20, "Delete"));
        String[] labels = {"Reverse", "Pause", "Play", "Undo", "Redo"};
        for (int i = 0; i < labels.length; i++)
            buttonList.add(new GuiButton(9 + i, x + 59 * i, y + 140, 54, 20, labels[i]));
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    protected void keyTyped(char c, int code) {
        if (motion.active() || (!name.isFocused() && !ticks.isFocused() && !isCtrlKeyDown())) {
            try {
                if (onStrip && motion.timeKey(session, code, mark, mx, width / 2 - 145, 290)) return;
                if (!motion.active() && code == Keyboard.KEY_F) {
                    if (!Keyboard.isRepeatEvent()) {
                        camera.active = !camera.active;
                        camera.home(session, yaw, pitch);
                    }
                    return;
                }
                if (camera.active && !motion.active() && !onStrip && code == Keyboard.KEY_S) return;
                if (motion.key(session, code, mx)) {
                    ticks.setText(duration());
                    return;
                }
                if (code == Keyboard.KEY_I) {
                    session.insertKey();
                    ticks.setText(duration());
                    return;
                }
                if (code == Keyboard.KEY_HOME) {
                    panX = panY = 0;
                    zoom = 1;
                    yaw = 38;
                    pitch = 25;
                    camera.home(session, yaw, pitch);
                    return;
                }
            } catch (IOException e) {
                message = e.getMessage();
                return;
            }
        }
        if (code == Keyboard.KEY_ESCAPE) {
            if (returnToEditor != null) {
                returnToEditor.run();
                return;
            }
            if (session.dirty() && !confirmClose) {
                confirmClose = true;
                message = "Press Esc again to discard changes";
            } else mc.displayGuiScreen(null);
            return;
        }
        confirmClose = false;
        if (isCtrlKeyDown() && (code == Keyboard.KEY_Z || code == Keyboard.KEY_Y)) {
            change(code == Keyboard.KEY_Y || isShiftKeyDown() ? 13 : 12);
            return;
        }
        if (isCtrlKeyDown()
                && !name.isFocused()
                && !ticks.isFocused()
                && (code == Keyboard.KEY_C || code == Keyboard.KEY_V)) {
            int active = session.index(), anchor = mark < 0 ? active : mark;
            if (code == Keyboard.KEY_C) {
                session.copyFrames(Math.min(anchor, active), Math.max(anchor, active));
                message = "Copied frames: " + ReelSession.copied();
            } else change(14);
            return;
        }
        if (code == Keyboard.KEY_RETURN) {
            save();
            return;
        }
        if (!name.textboxKeyTyped(c, code)) ticks.textboxKeyTyped(c, code);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int button) {
        if (button == 0) selecting = false;
        super.mouseMovedOrUp(x, y, button);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (selecting && button == 0 && !motion.active()) {
            if (mark < 0) mark = session.index();
            long pos = (long) (x - (width / 2 - 145)) * session.duration() / 290;
            session.seek((int) Math.max(0, Math.min(session.duration() - 1, pos)));
            ticks.setText(duration());
        } else super.mouseClickMove(x, y, button, elapsed);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        selecting = false;
        prevX = x;
        prevY = y;
        if (motion.active()) {
            try {
                motion.update(x);
                if (button == 0) motion.accept();
                else if (button == 1) motion.cancel();
                ticks.setText(duration());
            } catch (IOException e) {
                message = e.getMessage();
            }
            return;
        }
        name.mouseClicked(x, y, button);
        ticks.mouseClicked(x, y, button);
        int start = width / 2 - 145;
        confirmClose = false;
        if ((button == 0 || button == 1)
                && y >= height - 73
                && y < height - 53
                && x >= start
                && x < start + 290
                && commit()) {
            selecting = button == 0;
            mark = isShiftKeyDown() ? session.index() : -1;
            session.seek((int) ((long) (x - start) * session.duration() / 290));
            if (button == 1) {
                int key = isShiftKeyDown() ? -1 : session.index();
                try {
                    session.interpolation(key, (session.interpolation(key) + 1) % MODES.length);
                    message = (key < 0 ? "Default " : "#" + (key + 1) + " ") + MODES[session.interpolation(key)];
                } catch (IOException e) {
                    message = "Cannot change interpolation";
                }
            }
            ticks.setText(duration());
        }
        if (ticks.isFocused()) session.play(0, System.nanoTime());
        super.mouseClicked(x, y, button);
    }

    private boolean commit() {
        try {
            int value = Integer.parseInt(ticks.getText());
            if (value < 1 || value > Reel.MAX_TICKS) throw new NumberFormatException();
            if (value != session.ticks()) session.edit("ticks", value);
            message = "";
            return true;
        } catch (IOException | NumberFormatException e) {
            message = "Use 1 to 1728000 ticks";
            return false;
        }
    }

    private void save() {
        if (!commit()) return;
        if (!name.getText().matches("[a-zA-Z0-9_-]{1,48}")) {
            message = "Choose a valid recording name";
            return;
        }
        try {
            name.setText(session.saveCopy(name.getText()));
            message = "Saved in blockreels";
        } catch (IOException e) {
            message = "Choose a new name and check the folder";
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        change(b.id);
    }

    private void change(int action) {
        if ((action < 12 || action == 14) && !commit()) return;
        int index = session.index();
        try {
            switch (action) {
                case 0 -> save();
                case 1, 2 ->
                    session.seek(
                            session.start(Math.max(0, Math.min(session.size() - 1, index + (action == 1 ? -1 : 1)))));
                case 3, 4 -> {
                    int t = session.ticks();
                    int step = t < 20 ? 1 : t < 1200 ? 20 : t < 72000 ? 1200 : 72000;
                    if (action == 3 && (t == 20 || t == 1200 || t == 72000)) step = t == 20 ? 1 : t == 1200 ? 20 : 1200;
                    session.edit("ticks", t + (action == 3 ? -step : step));
                }
                case 5, 6, 7, 8 -> session.edit(new String[] {"left", "right", "copy", "delete"}[action - 5], 0);
                case 9, 10, 11 -> session.play(action - 10, System.nanoTime());
                case 12, 13 -> session.step(action == 13);
                case 14 -> session.pasteFrames();
                default -> {}
            }
            mark = -1;
        } catch (IOException invalid) {
            message = "Cannot edit frame. Check recording limits";
        }
        ticks.setText(duration());
    }

    @Override
    public void onGuiClosed() {
        motion.cancel();
        thumbnails.stop();
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int delta = org.lwjgl.input.Mouse.getEventDWheel();
        if (delta != 0 && !motion.active()) {
            if (camera.active && prevY < height - 187) camera.move(yaw, pitch, 0, 0, Math.signum(delta));
            else if (prevY < height - 187) zoom = Math.max(.1f, Math.min(12, zoom * (delta > 0 ? 1.15f : 1 / 1.15f)));
            else {
                session.seek(session.tick() + Integer.signum(delta));
                ticks.setText(duration());
            }
        }
    }

    private final java.nio.IntBuffer viewport = org.lwjgl.BufferUtils.createIntBuffer(16);

    private void preview(int mx, int my) {
        int space = height - 187;
        if (space < 24) return;
        motion.update(mx);
        if (onStrip && !motion.active() && org.lwjgl.input.Mouse.isButtonDown(2)) {
            session.seek(session.tick() - (int) ((long) (mx - prevX) * session.duration() / 290));
            ticks.setText(duration());
        } else if (my < space && !motion.active() && org.lwjgl.input.Mouse.isButtonDown(2)) {
            if (isShiftKeyDown() && !camera.active) {
                panX += mx - prevX;
                panY += my - prevY;
            } else {
                yaw += (mx - prevX) * .7f;
                pitch = Math.max(-90, Math.min(90, pitch + (my - prevY) * .7f));
            }
        }
        prevX = mx;
        prevY = my;
        var gl = session.model();
        var data = gl.reel;
        double unit = (space - 6) / Math.sqrt(data.w * data.w + data.h * data.h + data.d * data.d);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
            int cut = (int) Math.ceil(viewport.get(3) * 187.0 / height);
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(viewport.get(0), viewport.get(1) + cut, viewport.get(2), viewport.get(3) - cut);
            mc.getTextureManager().bindTexture(net.minecraft.client.renderer.texture.TextureMap.locationBlocksTexture);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glColor4f(1, 1, 1, 1);
            if (camera.active)
                camera.view(
                        viewport,
                        Math.max(1, viewport.get(3) - cut),
                        yaw,
                        pitch,
                        my < space && !motion.active() && !ticks.isFocused() && !name.isFocused(),
                        isCtrlKeyDown());
            else {
                GL11.glTranslated(width * .5 + panX, space * .5 + panY, 100);
                GL11.glScaled(unit * zoom, -unit * zoom, unit * .1);
                GL11.glRotatef(pitch, 1, 0, 0);
                GL11.glRotatef(yaw, 0, 1, 0);
            }
            ReelMotion.apply(motion.value(session));
            GL11.glTranslated(0, -data.h * .5, 0);
            thumbnails.draw(gl, data.frames.get(session.visibleFrame()));
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopAttrib();
        }
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        int x = width / 2 - 145, y = height - 187;
        if (session.playing()) {
            session.advance(System.nanoTime());
            ticks.setText(duration());
        }
        this.mx = mx;
        onStrip = mx >= x && mx < x + 290 && my >= y + 114 && my < y + 134;
        preview(mx, my);
        if (y > 24)
            drawCenteredString(
                    fontRendererObj,
                    motion.active()
                            ? motion.label() + (motion.timing() ? "" : "   Enter / Esc")
                            : onStrip
                                    ? "G Move keys   S Scale time   Drag to select"
                                    : camera.active
                                            ? "F Orbit   WASD   Space/C   Ctrl Fast   Home"
                                            : "G Move   R Rotate   S Scale   I Key   F Fly",
                    width / 2,
                    5,
                    0xffcf76);
        drawString(fontRendererObj, "Block Reel    " + source, x, y, 0xffffff);
        drawString(fontRendererObj, "Save as", x, y + 24, 0xacc5da);
        drawString(fontRendererObj, "Ticks", x + 66, y + 59, 0xacc5da);
        drawString(fontRendererObj, "#" + (session.index() + 1) + "/" + session.size(), x + 239, y + 59, 0xffffff);
        name.drawTextBox();
        ticks.drawTextBox();
        for (int i = 0; i < session.size(); i++) {
            int left = x + (int) (290L * motion.boundary(session, i) / session.duration());
            int right = x + (int) (290L * motion.boundary(session, i + 1) / session.duration());
            drawRect(
                    left,
                    y + 114,
                    Math.max(left + 1, right - 1),
                    y + 134,
                    i == session.index()
                            ? 0xff376899
                            : mark >= 0 && i >= Math.min(mark, session.index()) && i <= Math.max(mark, session.index())
                                    ? 0xff35536f
                                    : 0xff28394b);
            if (!motion.timing() && session.interpolation(i) != 0) {
                int transition = x + (int) (290L * (session.start(i) + session.transition(i)) / session.duration());
                if (transition < right) drawRect(transition, y + 130, right, y + 134, 0xff84c97c);
            }
            if (right - left > 18) drawString(fontRendererObj, Integer.toString(i + 1), left + 3, y + 119, 0xffffff);
        }
        int head = x + (int) (290L * session.tick() / session.duration());
        drawRect(head, y + 111, head + 1, y + 136, 0xffffcd65);
        drawString(
                fontRendererObj,
                message.isEmpty()
                        ? "Cycle    " + session.duration() + " ticks    " + session.duration() / 20f + " s"
                        : message,
                x,
                y + 165,
                0xacc5da);
        super.drawScreen(mx, my, partial);
    }
}
