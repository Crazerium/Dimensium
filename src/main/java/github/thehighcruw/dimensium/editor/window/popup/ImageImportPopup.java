/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.clipboard.GlbModel;
import github.thehighcruw.dimensium.editor.clipboard.ImageMosaic;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.history.LittlePixels;
import github.thehighcruw.dimensium.editor.history.TileMaterial;
import github.thehighcruw.dimensium.editor.history.TileVisuals;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.tool.state.PaletteRegistry;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.network.PacketTileArchive;
import github.thehighcruw.dimensium.network.PacketTileCapture;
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
    private boolean useLittleTiles;
    private final int[] densityStep = {0};

    private int density() {
        return useLittleTiles && !modelMode ? 1 << densityStep[0] : 1;
    }

    private boolean modelMode, solidModel;
    private GlbModel model;
    private CompletableFuture<GlbModel> readingModel;
    private final int[] side = {64};
    private BufferedImage image;
    private CompletableFuture<File> choosing;
    private CompletableFuture<BufferedImage> reading;
    private CompletableFuture<List<ClipboardBlock>> mapping;
    private List<ClipboardBlock> placed;

    public void open() {
        open(false);
    }

    public void open(boolean loadModel) {
        if (modelMode != loadModel) {
            close();
            path.set("");
        }
        modelMode = loadModel;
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
        readingModel = null;
        model = null;
        mapping = null;
        placed = null;
        image = null;
    }

    public void cancelPlacement() {
        if (placed != null && ClipboardPlacementState.INSTANCE.offsets == placed) open(modelMode);
        placed = null;
    }

    private static File nativeDialog(boolean model) throws ReflectiveOperationException {
        var stackClass = Class.forName("org.lwjgl.system.MemoryStack");
        var pointers = Class.forName("org.lwjgl.PointerBuffer");
        var tiny = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
        var stack = stackClass.getMethod("stackPush").invoke(null);
        try {
            String[] patterns = model ? new String[] {"*.glb"} : new String[] {"*.png", "*.jpg", "*.jpeg", "*.svg"};
            Object filters = stackClass.getMethod("mallocPointer", int.class).invoke(stack, patterns.length);
            for (String pattern : patterns) {
                Object text = stackClass.getMethod("UTF8", CharSequence.class).invoke(stack, pattern);
                pointers.getMethod("put", java.nio.ByteBuffer.class).invoke(filters, text);
            }
            pointers.getMethod("flip").invoke(filters);
            String title = model ? "GLB" : "PNG / JPEG / SVG";
            String path = (String) tiny.getMethod(
                            "tinyfd_openFileDialog",
                            CharSequence.class,
                            CharSequence.class,
                            pointers,
                            CharSequence.class,
                            boolean.class)
                    .invoke(null, title, "", filters, title, false);
            return path == null ? null : new File(path);
        } finally {
            stackClass.getMethod("close").invoke(stack);
        }
    }

    private void choose() {
        boolean chooseModel = modelMode;
        var choice = new CompletableFuture<File>();
        choosing = choice;
        java.awt.EventQueue.invokeLater(() -> {
            try {
                choice.complete(nativeDialog(chooseModel));
                return;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // Older LWJGL installations still have the JDK chooser.
            }
            try {
                var dialog = new FileDialog(
                        (java.awt.Frame) null, chooseModel ? "GLB" : "PNG / JPEG / SVG", FileDialog.LOAD);
                try {
                    dialog.setFilenameFilter((directory, name) -> name.toLowerCase(java.util.Locale.ROOT)
                            .matches(chooseModel ? ".*\\.glb" : ".*\\.(png|jpe?g|svg)"));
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
        model = null;
        if (modelMode) {
            readingModel = CompletableFuture.supplyAsync(() -> {
                try {
                    return GlbModel.read(file);
                } catch (IOException e) {
                    throw new CompletionException(e);
                }
            });
            return;
        }
        reading = CompletableFuture.supplyAsync(() -> {
            try {
                return ImageMosaic.load(file);
            } catch (IOException error) {
                throw new CompletionException(error);
            }
        });
    }

    private void map(int w, int h) {
        boolean little = useLittleTiles && restricted == null;
        var colors = new ArrayList<ImageMosaic.Material>();
        if (!little) {
            var cache = BlockColorCache.INSTANCE;
            cache.init();
            if (restricted != null) {
                for (var item : restricted.blocks) {
                    var data = TileMaterial.data(item);
                    if (data == null || data.length < 3 || data.length == 3 && data[2] <= 0) continue;
                    var name = Block.blockRegistry.getNameForObject(Block.getBlockById(data[0]));
                    if (name == null) continue;
                    int rgb = cache.materialColor(data);
                    colors.add(new ImageMosaic.Material(name, data[1], rgb, data[2], data.length == 4 ? data[3] : 0));
                }
            }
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
        }
        var mesh = model;
        boolean fillModel = solidModel;
        if (mesh != null) {
            mapping = CompletableFuture.supplyAsync(() -> {
                try {
                    return mesh.voxelize(w, colors, little, fillModel);
                } catch (IOException ex) {
                    throw new CompletionException(ex);
                }
            });
            return;
        }
        var pixels = image;
        boolean clear = erase;
        failed = false;
        mapping = CompletableFuture.supplyAsync(() -> ImageMosaic.convert(pixels, w, h, clear, colors, little));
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
            if (readingModel != null && readingModel.isDone()) {
                model = readingModel.join();
                readingModel = null;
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
                var size = model != null
                        ? model.size(side[0])
                        : ImageMosaic.faceCamera(
                                placed, scaled(width), scaled(height), FreecamState.INSTANCE.cameraEntity.rotationYaw);
                if (density() > 1) {
                    boolean alongZ = (Math.round(FreecamState.INSTANCE.cameraEntity.rotationYaw / 90f) & 1) != 0;
                    var pixels = ImageMosaic.pack(placed, size, density(), alongZ);
                    size = pixels.size();
                    placed = pixels.air();
                    int count = pixels.grids().size();
                    if (count != 0) {
                        int first = PacketTileCapture.reserve(count);
                        byte[] bytes = LittlePixels.encode(pixels.grids(), density(), alongZ);
                        TileVisuals.INSTANCE.load(first, count, bytes);
                        PacketTileArchive.upload(first, count, bytes);
                        for (int i = 0; i < count; i++)
                            placed.add(
                                    new ClipboardBlock(pixels.hosts().get(i), TileMaterial.LITTLE_BLOCK, 0, first + i));
                    }
                }
                var origin = CameraTarget.pastePosition(size);
                origin = origin.withAxis(1, Math.max(0, Math.min(256 - size.y(), origin.y())));
                if (model != null) ClipboardPlacementState.INSTANCE.startVolume(placed, size, origin, mc.theWorld);
                else ClipboardPlacementState.INSTANCE.startImage(placed, size, origin, mc.theWorld);
                open = false;
                return true;
            }
        } catch (CompletionException error) {
            choosing = null;
            reading = null;
            readingModel = null;
            mapping = null;
            failed = true;
            Dimensium.logger.warn("Image import failed", error.getCause());
        }
        return false;
    }

    private void paletteSelector() {
        var palettes = PaletteRegistry.INSTANCE.getCategories();
        if (!palettes.contains(restricted)) restricted = null;
        String all = I18n.format("dimensium.image.all");
        String label = restricted == null ? all : restricted.name + " (" + restricted.blocks.size() + ")";
        ImGui.textUnformatted(I18n.format("dimensium.image.palette"));
        boolean choose = ImGui.button(label + "###imagePalette", -1, 0);
        if (ImGui.isItemClicked(1)) {
            if (restricted == null) choose = true;
            else restricted = null;
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.image.palette_hint"));
        if (choose) ImGui.openPopup("##imagePaletteChoices");
        if (ImGui.beginPopup("##imagePaletteChoices")) {
            if (ImGui.selectable(all, restricted == null)) restricted = null;
            int index = 0;
            for (var item : palettes) {
                ImGui.pushID(index++);
                ImGui.beginDisabled(item.blocks.isEmpty());
                if (ImGui.selectable(item.name + " (" + item.blocks.size() + ")", restricted == item))
                    restricted = item;
                ImGui.endDisabled();
                ImGui.popID();
            }
            ImGui.endPopup();
        }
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
        String id = I18n.format(modelMode ? "dimensium.model.title" : "dimensium.image.title") + "###imageImport";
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
        boolean busy = choosing != null || reading != null || readingModel != null || mapping != null;
        ImGui.beginDisabled(busy);
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint(
                "##local_path", I18n.format(modelMode ? "dimensium.model.path" : "dimensium.image.path"), path);
        ImGui.button(I18n.format(modelMode ? "dimensium.model.select" : "dimensium.image.select"));
        if (!busy && ImGui.isItemActivated()) choose();
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.image.load")))
            read(new File(path.get().trim()));
        paletteSelector();
        if (restricted != null) useLittleTiles = false;
        ImGui.beginDisabled(restricted != null || !Block.blockRegistry.containsKey(TileMaterial.LITTLE_BLOCK));
        if (ImGui.checkbox(I18n.format("dimensium.image.little"), useLittleTiles)) useLittleTiles = !useLittleTiles;
        ImGui.endDisabled();
        if (!modelMode && ImGui.checkbox(I18n.format("dimensium.image.original"), original)) original = !original;
        if (!modelMode && ImGui.checkbox(I18n.format("dimensium.image.erase"), erase)) erase = !erase;
        if (failed) ImGui.textWrapped(I18n.format(modelMode ? "dimensium.model.failed" : "dimensium.image.failed"));
        if (model != null) {
            EditorSlider.sliderInt(I18n.format("dimensium.model.side"), side, 1, ImageMosaic.MAX_SIDE);
            if (ImGui.checkbox(I18n.format("dimensium.model.solid"), solidModel)) solidModel = !solidModel;
            var dim = model.size(side[0]);
            ImGui.textWrapped(I18n.format("dimensium.model.info", model.count(), dim.x(), dim.y(), dim.z()));
            if (ImGui.button(I18n.format("dimensium.model.preview"))) map(side[0], 0);
            ImGui.sameLine();
        }
        if (image != null) {
            if (useLittleTiles) {
                EditorSlider.sliderInt(
                        I18n.format("dimensium.image.density", density()) + "###density", densityStep, 0, 4);
            }
            EditorSlider.sliderInt(I18n.format("dimensium.image.width"), width, 1, ImageMosaic.MAX_SIDE);
            EditorSlider.sliderInt(I18n.format("dimensium.image.height"), height, 1, ImageMosaic.MAX_SIDE);
            float max = (float) ImageMosaic.MAX_SIDE / Math.max(width[0], height[0]);
            scale[0] = Math.min(max, scale[0]);
            EditorSlider.sliderFloat(I18n.format("dimensium.image.scale"), scale, .01f, max, "%.2fx");
            int w = scaled(width), h = scaled(height);
            if (useLittleTiles)
                ImGui.text(I18n.format(
                        "dimensium.image.blocks",
                        (w + density() - 1) / density(),
                        (h + density() - 1) / density(),
                        density()));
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
