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

final class ReelRouteScreen extends GuiScreen {

    private final ReelStudio studio;
    private final Path dir;
    private final ReelRoute data;
    private final String initial;
    private final GuiTextField[] fields = new GuiTextField[8];
    private int index;
    private String message = "Add points at your feet or enter coordinates.";

    ReelRouteScreen(ReelStudio studio, Path dir, ReelRoute route, String name) {
        this.studio = studio;
        this.dir = dir;
        data = route;
        initial = name;
        index = Math.max(0, data.points.size() - 1);
    }

    private void field(int id, int dx, int dy, int w, int max, String text) {
        var old = fields[id];
        var f = new GuiTextField(fontRendererObj, width / 2 - 145 + dx, height / 2 - 96 + dy, w, 16);
        f.setMaxStringLength(max);
        f.setText(old == null ? text : old.getText());
        fields[id] = f;
    }

    private void button(int id, int dx, int dy, int w, String label) {
        buttonList.add(new GuiButton(id, width / 2 - 145 + dx, height / 2 - 96 + dy, w, 20, label));
    }

    @Override
    public void initGui() {
        buttonList.clear();
        field(0, 50, 16, 145, 48, initial);
        field(1, 50, 40, 239, 391, data.recordings);
        field(2, 34, 64, 53, 8, Integer.toString(data.ticks));
        field(3, 136, 64, 26, 2, Integer.toString(data.copies));
        field(4, 200, 64, 89, 20, Long.toString(data.seed));
        boolean first = fields[5] == null;
        for (int i = 0; i < 3; i++) field(5 + i, 12 + 98 * i, 115, 81, 32, "");
        button(0, 200, 14, 90, "Save copy");
        button(1, 0, 89, 24, "<");
        button(2, 80, 89, 24, ">");
        button(3, 108, 89, 60, "At feet");
        button(4, 172, 89, 55, "Add");
        button(5, 231, 89, 59, "Delete");
        button(6, 0, 138, 88, "Set point");
        button(7, 92, 138, 64, "Play");
        button(8, 160, 138, 62, "Stop");
        button(9, 226, 138, 64, "Done");
        if (first) select(index);
    }

    private void coords(double[] xyz) {
        for (int i = 0; i < 3; i++) fields[5 + i].setText(Double.toString(xyz[i]));
    }

    private void feet() {
        var p = mc.thePlayer;
        coords(new double[] {p.posX, p.boundingBox.minY, p.posZ});
    }

    private void select(int idx) {
        index = Math.max(0, Math.min(idx, data.points.size() - 1));
        if (data.points.isEmpty()) feet();
        else coords(data.points.get(index));
    }

    private double[] point() throws IOException {
        double[] xyz = new double[3];
        for (int i = 0; i < 3; i++) {
            xyz[i] = Double.parseDouble(fields[5 + i].getText());
            if (!Double.isFinite(xyz[i]) || Math.abs(xyz[i]) > 30000000) throw new IOException("Invalid coordinate");
        }
        return xyz;
    }

    private void settings() {
        data.recordings = fields[1].getText().trim();
        data.ticks = Integer.parseInt(fields[2].getText());
        data.copies = Integer.parseInt(fields[3].getText());
        data.seed = Long.parseLong(fields[4].getText());
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        try {
            message = "";
            switch (b.id) {
                case 0 -> {
                    settings();
                    data.save(dir, fields[0].getText().trim());
                    message = "Saved to blockreels/routes";
                }
                case 1 -> select(index - 1);
                case 2 -> select(index + 1);
                case 3 -> feet();
                case 4 -> {
                    if (data.points.size() >= 128) throw new IOException("Path is full");
                    data.points.add(index + Math.min(1, data.points.size()), point());
                    select(index + 1);
                }
                case 5 -> {
                    if (!data.points.isEmpty()) data.points.remove(index);
                    select(index);
                }
                case 6 -> {
                    if (data.points.isEmpty()) data.points.add(point());
                    else data.points.set(index, point());
                    message = "Updated point";
                }
                case 7 -> {
                    settings();
                    studio.play(dir, data, mc.theWorld.getTotalWorldTime());
                    message = "Playing local preview";
                }
                case 8 -> studio.stop();
                case 9 -> mc.displayGuiScreen(null);
                default -> {}
            }
        } catch (java.nio.file.FileAlreadyExistsException exists) {
            message = "Name already in use. Choose another name.";
        } catch (IOException | RuntimeException e) {
            message = String.valueOf(e.getMessage());
        }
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
        for (var f : fields) if (f.textboxKeyTyped(c, code)) return;
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        for (var f : fields) f.mouseClicked(x, y, button);
        super.mouseClicked(x, y, button);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        int x = width / 2 - 145, y = height / 2 - 96;
        drawString(fontRendererObj, "Block Reel    Route", x, y, 0xffffff);
        drawString(fontRendererObj, "Name", x, y + 20, 0xacc5da);
        drawString(fontRendererObj, "Models", x, y + 44, 0xacc5da);
        drawString(fontRendererObj, "Ticks", x, y + 68, 0xacc5da);
        drawString(fontRendererObj, "Copies", x + 92, y + 68, 0xacc5da);
        drawString(fontRendererObj, "Seed", x + 168, y + 68, 0xacc5da);
        drawCenteredString(
                fontRendererObj,
                (data.points.isEmpty() ? 0 : index + 1) + "/" + data.points.size(),
                x + 52,
                y + 95,
                0xffffff);
        for (int i = 0; i < 3; i++)
            drawString(fontRendererObj, "XYZ".substring(i, i + 1), x + 98 * i, y + 119, 0xacc5da);
        for (var f : fields) f.drawTextBox();
        fontRendererObj.drawSplitString(message, x, y + 165, 290, 0xacc5da);
        super.drawScreen(mx, my, partial);
    }
}
