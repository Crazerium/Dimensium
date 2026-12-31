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
    private GuiTextField dimensions;

    ReelLibrary(Path directory, int x, int y, int z) {
        this.directory = directory;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public void initGui() {
        String old = dimensions == null ? "1 1 1" : dimensions.getText();
        int left = width / 2 - 140, top = height / 2 - 92;
        dimensions = new GuiTextField(fontRendererObj, left, top + 22, 112, 18);
        dimensions.setText(old);
        try {
            files = new ReelSession(directory).names();
        } catch (IOException error) {
            status = "Cannot list blockreels";
        }
        page = Math.max(0, Math.min(page, (files.size() - 1) / 5));
        buttonList.clear();
        buttonList.add(new GuiButton(0, left + 118, top + 21, 162, 20, "Capture W H D"));
        for (int i = 0; i < 5 && page * 5 + i < files.size(); i++)
            buttonList.add(new GuiButton(10 + i, left, top + 47 + i * 21, 280, 20, files.get(page * 5 + i)));
        buttonList.add(new GuiButton(1, left, top + 155, 45, 20, "<"));
        buttonList.add(new GuiButton(2, left + 235, top + 155, 45, 20, ">"));
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 1 || button.id == 2) {
            page += button.id == 1 ? -1 : 1;
            initGui();
            return;
        }
        try {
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
                String name = files.get(page * 5 + button.id - 10);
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
            mc.displayGuiScreen(null);
            return;
        }
        dimensions.textboxKeyTyped(c, key);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        dimensions.mouseClicked(x, y, button);
        super.mouseClicked(x, y, button);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        int top = height / 2 - 92;
        drawCenteredString(fontRendererObj, "Block Reel    " + x + ", " + y + ", " + z, width / 2, top + 4, 0xffffff);
        dimensions.drawTextBox();
        drawCenteredString(
                fontRendererObj,
                (page + 1) + " / " + Math.max(1, (files.size() + 4) / 5),
                width / 2,
                top + 161,
                0xbacfe8);
        drawCenteredString(
                fontRendererObj, fontRendererObj.trimStringToWidth(status, width - 16), width / 2, top + 180, 0xffb083);
        super.drawScreen(mx, my, partial);
    }
}
