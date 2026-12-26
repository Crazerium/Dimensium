/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.ImageMosaic;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.shared.BlockColorCache;
import imgui.ImGui;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.awt.FileDialog;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.client.Minecraft;

public final class ImageImportPopup {

    public static final ImageImportPopup INSTANCE = new ImageImportPopup();

    private ImageImportPopup() {}

    private final ImString path = new ImString(4096);
    private final int[] width = {100}, height = {100};
    private final float[] scale = {1};
    private boolean original, erase, open, pending, failed;
    private PaletteRegistry.PaletteCategory restricted;
    private BufferedImage image;
    private CompletableFuture<File> choosing;
    private CompletableFuture<BufferedImage> reading;
    private CompletableFuture<List<ClipboardBlock>> mapping;
    private List<ClipboardBlock> placed;

    public void open() {
        open = pending = true;
        failed = false;
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = pending = false;
        choosing = null;
        reading = null;
        mapping = null;
        placed = null;
        image = null;
    }

    public void cancelPlacement() {
        if (placed != null && ClipboardPlacementState.INSTANCE.offsets == placed) open();
        placed = null;
    }

    private void choose() {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            failed = true;
            return;
        }
        var choice = new CompletableFuture<File>();
        choosing = choice;
        java.awt.EventQueue.invokeLater(() -> {
            try {
                var dialog = new FileDialog((java.awt.Frame) null, "PNG / JPEG", FileDialog.LOAD);
                try {
                    dialog.setFilenameFilter((directory, name) ->
                            name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(png|jpe?g)"));
                    if (dialog.isAlwaysOnTopSupported()) dialog.setAlwaysOnTop(true);
                    dialog.setVisible(true);
                    choice.complete(
                            dialog.getFile() == null ? null : new File(dialog.getDirectory(), dialog.getFile()));
                } finally {
                    dialog.dispose();
                }
            } catch (RuntimeException error) {
                choice.completeExceptionally(error);
            }
        });
    }

    private void read(File file) {
        failed = false;
        image = null;
        reading = CompletableFuture.supplyAsync(() -> {
            try {
                return ImageMosaic.load(file);
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        });
    }

    private void map(int w, int h) {
        var cache = BlockColorCache.INSTANCE;
        cache.init();
        var colors = new ArrayList<ImageMosaic.Material>();
        for (int[] row : cache.getColourFieldCandidates()) {
            if (row[3] != BlockColorCache.CAT_SOLID) continue;
            if (restricted != null
                    && restricted.blocks.stream()
                            .noneMatch(s -> Block.getIdFromBlock(Block.getBlockFromItem(s.getItem())) == row[0]
                                    && s.getItemDamage() == row[1])) continue;
            Block block = Block.getBlockById(row[0]);
            if (block == null || block instanceof BlockFalling || block.hasTileEntity(row[1])) continue;
            String name = Block.blockRegistry.getNameForObject(block);
            if (name != null) colors.add(new ImageMosaic.Material(name, row[1], row[2]));
        }
        var pixels = image;
        boolean clear = erase;
        failed = false;
        mapping = CompletableFuture.supplyAsync(() -> ImageMosaic.convert(pixels, w, h, clear, colors));
    }

    private boolean poll() {
        try {
            if (choosing != null && choosing.isDone()) {
                File file = choosing.join();
                choosing = null;
                if (file != null) {
                    path.set(file.getPath());
                    read(file);
                }
            }
            if (reading != null && reading.isDone()) {
                image = reading.join();
                reading = null;
                scale[0] = 1;
                int longest = Math.max(image.getWidth(), image.getHeight());
                int side = original ? Math.min(longest, ImageMosaic.MAX_SIDE) : 100;
                width[0] = ImageMosaic.fit(image.getWidth(), longest, side);
                height[0] = ImageMosaic.fit(image.getHeight(), longest, side);
            }
            if (mapping != null && mapping.isDone()) {
                placed = mapping.join();
                mapping = null;
                if (placed.isEmpty()) {
                    failed = true;
                    return false;
                }
                var mc = Minecraft.getMinecraft();
                if (mc.theWorld == null
                        || FreecamState.INSTANCE.cameraEntity == null
                        || ClipboardPlacementState.INSTANCE.active) {
                    failed = true;
                    return false;
                }
                var size = ImageMosaic.faceCamera(
                        placed, scaled(width), scaled(height), FreecamState.INSTANCE.cameraEntity.rotationYaw);
                var origin = CameraTarget.pastePosition(size);
                origin = origin.withAxis(1, Math.max(0, Math.min(256 - size.y(), origin.y())));
                ClipboardPlacementState.INSTANCE.startImage(placed, size, origin, mc.theWorld);
                open = false;
                return true;
            }
        } catch (CompletionException error) {
            choosing = null;
            reading = null;
            mapping = null;
            failed = true;
            Dimensium.logger.warn("Image import failed", error.getCause());
        }
        return false;
    }

    private int scaled(int[] side) {
        return Math.max(1, Math.round(side[0] * scale[0]));
    }

    private void preview(int w, int h) {
        float space = ImGui.getContentRegionAvailX();
        float side =
                Math.max(1, Math.min(space, ImGui.getContentRegionAvailY() - ImGui.getFrameHeightWithSpacing() * 2));
        int longest = Math.max(w, h);
        float factor = side / longest;
        float left = ImGui.getCursorScreenPosX() + (space - w * factor) / 2;
        float top = ImGui.getCursorScreenPosY() + (side - h * factor) / 2;
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(left, top, left + w * factor, top + h * factor, 0xff333333);
        int nx = Math.min(w, 96), ny = Math.min(h, 96);
        float dx = w * factor / nx, dy = h * factor / ny;
        for (int y = 0; y < ny; y++)
            for (int x = 0; x < nx; x++) {
                int c = image.getRGB(
                        (2 * x + 1) * image.getWidth() / (2 * nx), (2 * y + 1) * image.getHeight() / (2 * ny));
                if ((c >>> 24) < 128) continue;
                int color = 0xff000000 | (c & 255) << 16 | (c & 0xff00) | (c >> 16 & 255);
                draw.addRectFilled(left + x * dx, top + y * dy, left + (x + 1) * dx, top + (y + 1) * dy, color);
            }
        ImGui.dummy(space, side);
    }

    public void render() {
        if (!open) {
            if (placed != null && ClipboardPlacementState.INSTANCE.offsets != placed) close();
            return;
        }
        String id = I18n.format("dimensium.image.title") + "###imageImport";
        if (pending) {
            ImGui.openPopup(id);
            pending = false;
        }
        float font = ImGui.getFontSize();
        ImGui.setNextWindowSize(
                Math.min(36 * font, ImGui.getIO().getDisplaySizeX() - 10),
                Math.min(38 * font, ImGui.getIO().getDisplaySizeY() - 10));
        if (!ImGui.beginPopupModal(id, ImGuiWindowFlags.NoResize)) {
            close();
            return;
        }
        if (poll()) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        boolean busy = choosing != null || reading != null || mapping != null;
        ImGui.beginDisabled(busy);
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint("##local_path", I18n.format("dimensium.image.path"), path);
        if (ImGui.button(I18n.format("dimensium.image.select"))) choose();
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.image.load")))
            read(new File(path.get().trim()));
        var palettes = PaletteRegistry.INSTANCE.getCategories();
        if (!palettes.contains(restricted)) restricted = null;
        if (ImGui.beginCombo(
                I18n.format("dimensium.image.palette"),
                restricted == null
                        ? I18n.format("dimensium.image.all")
                        : restricted.name + " (" + restricted.blocks.size() + ")")) {
            if (ImGui.selectable(I18n.format("dimensium.image.all"), restricted == null)) restricted = null;
            for (var item : palettes)
                if (ImGui.selectable(item.name + " (" + item.blocks.size() + ")", restricted == item))
                    restricted = item;
            ImGui.endCombo();
        }
        if (ImGui.isItemClicked(1)) restricted = null;
        if (ImGui.checkbox(I18n.format("dimensium.image.original"), original)) original = !original;
        if (ImGui.checkbox(I18n.format("dimensium.image.erase"), erase)) erase = !erase;
        if (failed) ImGui.textWrapped(I18n.format("dimensium.image.failed"));
        if (image != null) {
            EditorSlider.sliderInt(I18n.format("dimensium.image.width"), width, 1, ImageMosaic.MAX_SIDE);
            EditorSlider.sliderInt(I18n.format("dimensium.image.height"), height, 1, ImageMosaic.MAX_SIDE);
            float max = (float) ImageMosaic.MAX_SIDE / Math.max(width[0], height[0]);
            scale[0] = Math.min(max, scale[0]);
            EditorSlider.sliderFloat(I18n.format("dimensium.image.scale"), scale, .01f, max, "%.2fx");
            int w = scaled(width), h = scaled(height);
            preview(w, h);
            if (ImGui.button(I18n.format("dimensium.image.preview", w, h))) map(w, h);
            ImGui.sameLine();
        }
        ImGui.endDisabled();
        if (ImGui.button(I18n.format("dimensium.preview.cancel"))
                || (!ImGui.isWindowAppearing() && ImGui.isKeyPressed(ImGuiKey.Escape, false))) {
            close();
            ImGui.closeCurrentPopup();
        }
        if (busy) {
            ImGui.sameLine();
            ImGui.textDisabled("...");
        }
        ImGui.endPopup();
    }
}
