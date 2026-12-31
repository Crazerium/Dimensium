/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package io.github.crazerium.blockreel;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

/** Client-only library. Creating a frame reads a cuboid starting at the crosshair block. */
final class ReelLibrary extends GuiScreen {

    private final Path directory;
    private final int x, y, z;
    private int page;
    private String status = "Shift-click a recording to append a frame at this corner";
    private List<String> files = Collections.emptyList();
    private GuiTextField dimensions, search;
    private final ReelSession library;
    private ReelCatalog catalog;
    private List<String> all = Collections.emptyList();
    private String editing;
    private int turn;
    private final GuiTextField[] fields = new GuiTextField[3];
    private static final int ROWS = 4;

    ReelLibrary(Path directory, int x, int y, int z) {
        this.directory = directory;
        library = new ReelSession(directory);
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public void initGui() {
        int left = width / 2 - 144, top = height / 2 - 108;
        dimensions = field(dimensions, left, top + 16, 96, 18);
        if (dimensions.getText().isEmpty()) dimensions.setText("1 1 1");
        search = field(search, left + 44, top + 39, 240, 96);
        for (int i = 0; i < 3; i++) fields[i] = field(fields[i], left + 58, top + 39 + i * 24, 226, i == 2 ? 256 : 96);
        try {
            all = library.names();
            catalog = new ReelCatalog(directory);
        } catch (IOException | RuntimeException invalid) {
            all = Collections.emptyList();
            status = "Cannot read the recording library";
        }
        buttons();
    }

    private GuiTextField field(GuiTextField old, int x, int y, int w, int length) {
        var f = new GuiTextField(fontRendererObj, x, y, w, 17);
        f.setMaxStringLength(length);
        if (old != null) f.setText(old.getText());
        return f;
    }

    private void buttons() {
        buttonList.clear();
        int left = width / 2 - 144, top = height / 2 - 108;
        if (editing != null) {
            buttonList.add(new GuiButton(3, left, top + 114, 96, 20, "View " + (turn + 1) + "/4"));
            buttonList.add(new GuiButton(4, left + 100, top + 114, 88, 20, "Save info"));
            buttonList.add(new GuiButton(5, left + 192, top + 114, 96, 20, "Back"));
            buttonList.add(new GuiButton(6, left, top + 140, 142, 20, "Edit animation"));
            buttonList.add(new GuiButton(7, left + 146, top + 140, 142, 20, "Export PNG"));
            return;
        }
        var query = search.getText().trim().toLowerCase(java.util.Locale.ROOT);
        files = new java.util.ArrayList<>();
        for (String key : all) if (catalog.get(key).matches(query)) files.add(key);
        page = Math.max(0, Math.min(page, (files.size() - 1) / ROWS));
        buttonList.add(new GuiButton(0, left + 102, top + 15, 186, 20, "Capture W H D"));
        for (int i = 0; i < ROWS && page * ROWS + i < files.size(); i++) {
            var info = catalog.get(files.get(page * ROWS + i));
            String title = (info.folder.isEmpty() ? "" : info.folder + " / ") + info.label();
            buttonList.add(new GuiButton(
                    10 + i, left + 32, top + 60 + i * 29, 256, 26, fontRendererObj.trimStringToWidth(title, 244)));
        }
        buttonList.add(new GuiButton(1, left, top + 178, 45, 20, "<"));
        buttonList.add(new GuiButton(2, left + 243, top + 178, 45, 20, ">"));
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1 || button.id == 2) {
            page += button.id == 1 ? -1 : 1;
            buttons();
            return;
        }
        try {
            if (button.id >= 3 && button.id <= 7) {
                if (button.id == 3) turn = (turn + 1) % 4;
                if (button.id == 4) {
                    catalog.update(new ReelCatalog.Info(
                            editing, fields[0].getText(), fields[1].getText(), fields[2].getText(), turn));
                    editing = null;
                }
                if (button.id == 5) editing = null;
                if (button.id == 6) {
                    var session = new ReelSession(directory);
                    session.open(editing);
                    mc.displayGuiScreen(new ReelTimeline(editing.replace(ReelArchive.EXT, ""), session));
                    return;
                }
                if (button.id == 7)
                    status = library.exportPng(editing, 256, turn).getFileName().toString();
                buttons();
                return;
            }
            if (button.id == 0) {
                String[] size = dimensions.getText().trim().split("\\s+");
                if (size.length != 3) throw new IOException("Enter width, height, depth");
                var session = new ReelSession(directory);
                session.capture(
                        mc.theWorld,
                        x,
                        y,
                        z,
                        Integer.parseInt(size[0]),
                        Integer.parseInt(size[1]),
                        Integer.parseInt(size[2]),
                        null,
                        false);
                mc.displayGuiScreen(new ReelTimeline("new", session));
            } else if (button.id >= 10) {
                String name = files.get(page * ROWS + button.id - 10);
                var session = new ReelSession(directory);
                session.open(name);
                if (isShiftKeyDown()) {
                    session.seek(session.duration() - 1);
                    session.capture(
                            mc.theWorld, x, y, z, session.width(), session.height(), session.depth(), null, false);
                }
                mc.displayGuiScreen(new ReelTimeline(name.replace(ReelArchive.EXT, ""), session));
            }
        } catch (IOException | RuntimeException invalid) {
            status = invalid instanceof IOException && invalid.getMessage() != null
                    ? invalid.getMessage()
                    : "Invalid recording or dimensions";
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (editing != null) {
                editing = null;
                buttons();
                return;
            }
            mc.displayGuiScreen(null);
            return;
        }
        if (editing != null) {
            for (var field : fields) field.textboxKeyTyped(c, key);
        } else {
            dimensions.textboxKeyTyped(c, key);
            if (search.textboxKeyTyped(c, key)) {
                page = 0;
                buttons();
            }
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (editing != null) for (var field : fields) field.mouseClicked(x, y, button);
        else {
            int local = y - (height / 2 - 108 + 60);
            if (local >= 0
                    && local < ROWS * 29
                    && Math.abs(x - width / 2) <= 144
                    && page * ROWS + local / 29 < files.size()
                    && button == 1) {
                editing = files.get(page * ROWS + local / 29);
                var info = catalog.get(editing);
                turn = info.turn;
                fields[0].setText(info.title);
                fields[1].setText(info.folder);
                fields[2].setText(info.tags);
                for (var field : fields) field.setFocused(false);
                buttons();
                return;
            }
            search.mouseClicked(x, y, button);
            dimensions.mouseClicked(x, y, button);
        }
        super.mouseClicked(x, y, button);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        int top = height / 2 - 108, left = width / 2 - 144;
        drawCenteredString(
                fontRendererObj,
                editing != null ? editing : "Block Reel    " + x + ", " + y + ", " + z,
                width / 2,
                top + 2,
                0xffffff);
        ReelThumbnails.begin();
        if (editing == null) {
            dimensions.drawTextBox();
            search.drawTextBox();
            drawString(fontRendererObj, "Search", left, top + 44, 0xdddddd);
            for (int i = 0; i < ROWS && page * ROWS + i < files.size(); i++) {
                String key = files.get(page * ROWS + i);
                int y = top + 60 + i * 29;
                boolean hover = mx >= left && mx < left + 288 && my >= y && my < y + 27;
                cover(key, hover, catalog.get(key).turn, left, y, 26);
            }
            drawCenteredString(
                    fontRendererObj,
                    (page + 1) + " / " + Math.max(1, (files.size() + ROWS - 1) / ROWS) + "   RMB for info",
                    width / 2,
                    top + 184,
                    0xbacfe8);
        } else {
            var labels = new String[] {"Name", "Folder", "Tags"};
            for (int i = 0; i < fields.length; i++) {
                drawString(fontRendererObj, labels[i], left, top + 43 + i * 24, 0xdddddd);
                fields[i].drawTextBox();
            }
            cover(editing, true, turn, width / 2 - 18, top + 162, 36);
        }
        drawCenteredString(
                fontRendererObj, fontRendererObj.trimStringToWidth(status, width - 16), width / 2, top + 201, 0xffb083);
        super.drawScreen(mx, my, partial);
    }

    private void cover(String key, boolean play, int turn, int left, int y, int size) {
        int texture = ReelThumbnails.show(library, key, play, 128, turn);
        if (texture <= 0) return;
        org.lwjgl.opengl.GL11.glPushAttrib(org.lwjgl.opengl.GL11.GL_ALL_ATTRIB_BITS);
        try {
            org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_BLEND);
            org.lwjgl.opengl.GL11.glBlendFunc(
                    org.lwjgl.opengl.GL11.GL_SRC_ALPHA, org.lwjgl.opengl.GL11.GL_ONE_MINUS_SRC_ALPHA);
            org.lwjgl.opengl.GL11.glColor4f(1, 1, 1, 1);
            org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, texture);
            var t = net.minecraft.client.renderer.Tessellator.instance;
            t.startDrawingQuads();
            t.addVertexWithUV(left, y + size, 0, 0, 1);
            t.addVertexWithUV(left + size, y + size, 0, 1, 1);
            t.addVertexWithUV(left + size, y, 0, 1, 0);
            t.addVertexWithUV(left, y, 0, 0, 0);
            t.draw();
        } finally {
            org.lwjgl.opengl.GL11.glPopAttrib();
        }
    }

    @Override
    public void onGuiClosed() {
        ReelThumbnails.clear();
    }
}
