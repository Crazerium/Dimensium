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

final class ReelTimeline extends GuiScreen {

    private final Reel reel;
    private final Path directory;
    private final String source;
    private GuiTextField name, ticks;
    private String message = "";
    private int index;

    ReelTimeline(Path directory, String source, Reel reel) {
        this.directory = directory;
        this.source = source;
        this.reel = reel;
    }

    private String duration() {
        return Integer.toString(reel.frames.get(index).ticks);
    }

    @Override
    public void initGui() {
        int x = width / 2 - 145;
        int y = height / 2 - 75;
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
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    protected void keyTyped(char c, int code) {
        if (code == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(null);
            return;
        }
        if (code == Keyboard.KEY_RETURN) {
            save();
            return;
        }
        if (!name.textboxKeyTyped(c, code)) ticks.textboxKeyTyped(c, code);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        name.mouseClicked(x, y, button);
        ticks.mouseClicked(x, y, button);
        int start = width / 2 - 145;
        if (button == 0 && y >= height / 2 + 39 && y < height / 2 + 59 && x >= start && x < start + 290 && commit()) {
            index = (x - start) * reel.frames.size() / 290;
            ticks.setText(duration());
        }
        super.mouseClicked(x, y, button);
    }

    private boolean commit() {
        try {
            int value = Integer.parseInt(ticks.getText());
            if (value < 1 || value > Reel.MAX_TICKS) throw new NumberFormatException();
            reel.frames.get(index).ticks = value;
            message = "";
            return true;
        } catch (NumberFormatException e) {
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
            ReelFiles.export(directory.resolve(name.getText() + ".json"), reel);
            message = "Saved in blockreels";
        } catch (IOException e) {
            message = "Choose a new name and check the folder";
        }
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!commit()) return;
        int last = reel.frames.size() - 1;
        var current = reel.frames.get(index);
        switch (b.id) {
            case 0 -> save();
            case 1 -> index = Math.max(0, index - 1);
            case 2 -> index = Math.min(last, index + 1);
            case 3, 4 -> {
                int t = current.ticks;
                int step = t < 20 ? 1 : t < 1200 ? 20 : t < 72000 ? 1200 : 72000;
                if (b.id == 3 && (t == 20 || t == 1200 || t == 72000)) step = t == 20 ? 1 : t == 1200 ? 20 : 1200;
                current.ticks = Math.max(1, Math.min(Reel.MAX_TICKS, t + (b.id == 3 ? -step : step)));
            }
            case 5, 6 -> {
                int next = Math.min(last, Math.max(0, index + (b.id == 5 ? -1 : 1)));
                java.util.Collections.swap(reel.frames, index, next);
                index = next;
            }
            case 7 -> {
                if (last + 1 < Reel.MAX_FRAMES) reel.frames.add(++index, new Reel.Frame(current.ticks, current.cells));
            }
            case 8 -> {
                if (last > 0) {
                    reel.frames.remove(index);
                    index = Math.min(index, last - 1);
                }
            }
            default -> {}
        }
        ticks.setText(duration());
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        int x = width / 2 - 145, y = height / 2 - 75;
        drawString(fontRendererObj, "Block Reel    " + source, x, y, 0xffffff);
        drawString(fontRendererObj, "Save as", x, y + 24, 0xacc5da);
        drawString(fontRendererObj, "Ticks", x + 66, y + 59, 0xacc5da);
        drawString(fontRendererObj, "#" + (index + 1) + "/" + reel.frames.size(), x + 239, y + 59, 0xffffff);
        name.drawTextBox();
        ticks.drawTextBox();
        for (int i = 0; i < reel.frames.size(); i++) {
            int left = x + i * 290 / reel.frames.size(), right = x + (i + 1) * 290 / reel.frames.size();
            drawRect(left, y + 114, right - 1, y + 134, index == i ? 0xff66cfaf : 0xff405977);
            if (right - left >= 26) drawString(fontRendererObj, Integer.toString(i + 1), left + 4, y + 119, 0xffffff);
        }
        drawString(
                fontRendererObj,
                message.isEmpty() ? "Cycle    " + reel.duration() + " ticks" : message,
                x,
                y + 143,
                0xacc5da);
        super.drawScreen(mx, my, partial);
    }
}
