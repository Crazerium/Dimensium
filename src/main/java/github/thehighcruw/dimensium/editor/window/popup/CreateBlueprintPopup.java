/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintFrames;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.viewport.world.ClipboardRenderer;
import github.thehighcruw.dimensium.shared.SelectionState;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiMouseButton;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.ArrayList;
import java.util.List;

@SideOnly(Side.CLIENT)
public class CreateBlueprintPopup {

    public static final CreateBlueprintPopup INSTANCE = new CreateBlueprintPopup();

    private boolean pendingOpen = false;
    private boolean focusName;
    private final List<byte[]> frames = new ArrayList<>();
    private final int[] resolution = {512};
    private final ClipboardRenderer editRenderer = new ClipboardRenderer();
    private File editing;
    private boolean replaceCover;
    private SelectionState previewSelection;

    public void edit(File file) throws IOException {
        var blueprint = BlueprintIO.load(file, 1000000);
        var preview = new SelectionState();
        var stored = BlueprintIO.previewFile(file);
        var images =
                stored.exists() ? BlueprintFrames.split(BlueprintIO.previewBytes(stored)) : new ArrayList<byte[]>();
        int size = images.isEmpty() ? 512 : BlueprintFrames.size(images.get(0));
        if (!blueprint.copyToClipboard(preview, preview)) throw new IOException("No blocks available for preview");
        if (preview.clipboard.isEmpty()) {
            EditorActions.previewClipboard(preview);
            return;
        }
        open(editRenderer);
        editing = file;
        replaceCover = true;
        previewSelection = preview;
        frames.addAll(images);
        resolution[0] = size;
        nameField.set(blueprint.name());
        focusName = false;
        editRenderer.resetCamera();
    }

    public void prebake() {
        if (!open || clipRenderer == null) return;
        clipRenderer.resolution(resolution[0]);
        clipRenderer.maybeRebake(previewSelection);
    }

    private void frameControls() {
        ImGui.setNextItemWidth(FORM_W);
        ImGui.beginDisabled(!frames.isEmpty());
        EditorSlider.sliderInt(I18n.format("dimensium.library.resolution"), resolution, 16, 1024);
        resolution[0] = Math.max(16, Math.min(1024, resolution[0]));
        ImGui.endDisabled();
        if (ImGui.button(I18n.format("dimensium.library.addFrame") + " (" + frames.size() + ")")) {
            clipRenderer.capturePng();
            byte[] png = clipRenderer.getLatestPng();
            if (png != null && BlueprintFrames.fits(frames, png)) {
                frames.add(png);
                replaceCover = false;
                statusMsg = null;
            } else statusMsg = I18n.format("dimensium.library.frameLimit");
        }
        if (!frames.isEmpty()) {
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.library.removeFrame"))) {
                frames.remove(frames.size() - 1);
                replaceCover = false;
            }
        }
        ImGui.textDisabled(I18n.format(replaceCover ? "dimensium.library.coverHint" : "dimensium.library.frameHint"));
    }

    private final LibraryCompletion nameCompletion = new LibraryCompletion(), tagCompletion = new LibraryCompletion();
    private final List<String> names = new ArrayList<>();
    private boolean open = false;
    private final ImString nameField = new ImString(256);
    private final ImString tagsField = new ImString(512);
    private String statusMsg = null;

    private ClipboardRenderer clipRenderer = null;
    private float previewAzim = 225f;
    private float previewElev = 28f;
    private float previewZoom = 1.0f;

    private List<String> suggestedTags = new ArrayList<>();

    private static final float THUMB_SIZE = 220f;
    private static final float FORM_W = 240f;

    public void open(ClipboardRenderer renderer) {
        open = true;
        pendingOpen = true;
        focusName = true;
        nameField.set("");
        tagsField.set("");
        statusMsg = null;
        clipRenderer = renderer;
        previewSelection = SelectionState.INSTANCE;
        frames.clear();
        resolution[0] = 512;
        editing = null;
        replaceCover = false;
        previewAzim = 225f;
        previewElev = 28f;
        previewZoom = 1.0f;
        suggestedTags = loadSuggestedTags();
        names.clear();
        for (var entry : BlueprintRegistry.INSTANCE.getAll())
            names.add(entry.getValue().name());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        for (String tag : suggestedTags) ImGuiManager.INSTANCE.requestGlyphs(tag);
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
        pendingOpen = false;
        clipRenderer = null;
        previewSelection = null;
        frames.clear();
        editing = null;
        statusMsg = null;
    }

    // ── Render ────────────────────────────────────────────────────────────────

    public void renderImGui() {
        if (!open) return;

        if (pendingOpen) {
            ImGui.openPopup("create_blueprint_modal");
            pendingOpen = false;
        }

        ImBoolean pOpen = new ImBoolean(true);
        if (ImGui.beginPopupModal(
                I18n.format("dimensium.blueprint.create.title") + "###create_blueprint_modal",
                pOpen,
                ImGuiWindowFlags.AlwaysAutoResize)) {

            if (ImGui.isKeyPressed(ImGuiKey.Escape)) {
                close();
                ImGui.closeCurrentPopup();
                ImGui.endPopup();
                return;
            }

            // ── Left column: thumbnail viewport ──────────────────────────────
            int texId = clipRenderer != null ? clipRenderer.getTexture(previewSelection) : -1;

            ImVec2 thumbPos = new ImVec2();
            ImGui.getCursorScreenPos(thumbPos);

            // invisibleButton owns the active/hover state so LMB drag works
            ImGui.invisibleButton("##thumb_interact", THUMB_SIZE, THUMB_SIZE);
            boolean thumbHovered = ImGui.isItemHovered();
            boolean thumbActive = ImGui.isItemActive();

            // Draw image or placeholder on top of the invisible button
            if (texId != -1) {
                ImGui.getWindowDrawList()
                        .addImage(
                                texId,
                                thumbPos.x,
                                thumbPos.y,
                                thumbPos.x + THUMB_SIZE,
                                thumbPos.y + THUMB_SIZE,
                                0f,
                                1f,
                                1f,
                                0f);
            } else {
                ImGui.getWindowDrawList()
                        .addRectFilled(
                                thumbPos.x, thumbPos.y, thumbPos.x + THUMB_SIZE, thumbPos.y + THUMB_SIZE, 0xFF222233);
            }

            // Rotate hint overlay
            ImGui.getWindowDrawList()
                    .addText(
                            thumbPos.x + 4f,
                            thumbPos.y + THUMB_SIZE - ImGui.getTextLineHeight(),
                            0xAAFFFFFF,
                            I18n.format("dimensium.blueprint.create.thumb.hint"));

            // ── Mouse input ───────────────────────────────────────────────────
            if (thumbActive && ImGui.isMouseDragging(ImGuiMouseButton.Left, 1f)) {
                float dx = ImGui.getIO().getMouseDeltaX();
                float dy = ImGui.getIO().getMouseDeltaY();
                previewAzim += dx * 0.5f;
                previewElev = Math.max(-89f, Math.min(89f, previewElev + dy * 0.5f));
                if (clipRenderer != null) {
                    clipRenderer.setCamera(previewAzim, previewElev, previewZoom);
                    replaceCover = editing != null;
                }
            }

            if (thumbHovered) {
                float wheel = ImGui.getIO().getMouseWheel();
                if (wheel != 0f) {
                    previewZoom = Math.max(0.2f, Math.min(5f, previewZoom + wheel * 0.1f));
                    if (clipRenderer != null) {
                        clipRenderer.setCamera(previewAzim, previewElev, previewZoom);
                        replaceCover = editing != null;
                    }
                }
            }

            // ── Right column: form ────────────────────────────────────────────
            ImGui.sameLine();

            ImVec2 formStart = new ImVec2();
            ImGui.getCursorScreenPos(formStart);
            // Push cursor to top of thumbnail row
            ImGui.setCursorScreenPos(formStart.x, thumbPos.y);

            ImGui.beginGroup();

            if (editing != null) ImGui.textUnformatted(nameField.get());
            else {
                ImGui.text(I18n.format("dimensium.blueprint.create.name"));
                ImGui.setNextItemWidth(FORM_W);
                if (focusName) {
                    ImGui.setKeyboardFocusHere();
                    focusName = false;
                }
                if (nameCompletion.input("##bp_name", "", nameField, names, false, false)) {
                    ImGuiManager.INSTANCE.requestGlyphs(nameField.get());
                    statusMsg = null;
                }
                ImGui.spacing();

                ImGui.text(I18n.format("dimensium.blueprint.create.tags"));
                ImGui.setNextItemWidth(FORM_W);
                if (tagCompletion.input("##bp_tags", "", tagsField, suggestedTags, true, false))
                    ImGuiManager.INSTANCE.requestGlyphs(tagsField.get());
                ImGui.textDisabled(I18n.format("dimensium.blueprint.create.tags.hint"));
            }
            frameControls();
            if (statusMsg != null) {
                ImGui.textColored(1.0f, 0.4f, 0.26f, 1.0f, statusMsg);
            }

            ImGui.endGroup();

            // ── Suggested tag toggles ─────────────────────────────────────────
            if (editing == null) renderSuggestedTags(tagsField, suggestedTags);

            ImGui.separator();

            if (ImGui.button(I18n.format("dimensium.blueprint.create.save") + "##bp_save") || submitPressed()) {
                trySave();
            }
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.blueprint.create.cancel") + "##bp_cancel")) {
                close();
                ImGui.closeCurrentPopup();
            }

            ImGui.endPopup();
        }

        if (!pOpen.get()) {
            close();
        }
    }

    // ── Save logic ────────────────────────────────────────────────────────────

    // EnterReturnsTrue only syncs ImString on Enter in imgui-java. Keep text live for Tab and mouse submission.
    static boolean submitPressed() {
        return ImGui.isWindowFocused()
                && !ImGui.isWindowAppearing()
                && (ImGui.isKeyPressed(ImGuiKey.Enter, false) || ImGui.isKeyPressed(ImGuiKey.KeypadEnter, false));
    }

    private void trySave() {
        String name = nameField.get().trim();
        if (name.isEmpty()) {
            statusMsg = I18n.format("dimensium.blueprint.create.error.noname");
            focusName = true;
            return;
        }
        SelectionState sel = previewSelection;
        if (sel.clipboard == null || sel.clipboard.isEmpty()) {
            statusMsg = I18n.format("dimensium.blueprint.create.error.noclipboard");
            return;
        }

        if (editing == null && sel.tileCount > 0 && (sel.tileArchive == null || sel.tileArchive.length == 0)) {
            statusMsg = I18n.format("dimensium.blueprint.create.error.tile");
            return;
        }
        byte[] thumbnail;
        try {
            if (frames.isEmpty() || replaceCover) {
                clipRenderer.capturePng();
                byte[] png = clipRenderer.getLatestPng();
                thumbnail = editing == null ? png : BlueprintFrames.withCover(frames, png);
            } else thumbnail = BlueprintFrames.join(frames);
            if (editing != null) {
                BlueprintIO.replacePreview(editing, thumbnail);
                BlueprintBrowserPopup.INSTANCE.refreshPreview(editing);
                BlueprintRegistry.INSTANCE.forceReload();
                close();
                ImGui.closeCurrentPopup();
                return;
            }
        } catch (IOException failed) {
            statusMsg = I18n.format("dimensium.blueprint.create.error.save");
            return;
        }

        List<String> tags = parseTags(tagsField.get().trim());

        name = BlueprintIO.availableName(BlueprintIO.getBlueprintsDir(), name);
        Blueprint bp = Blueprint.fromClipboard(name, tags, sel.clipboard, sel.clipDim, thumbnail);

        try {
            BlueprintIO.save(bp, BlueprintIO.getBlueprintsDir());
            BlueprintRegistry.INSTANCE.forceReload();
            close();
            ImGui.closeCurrentPopup();
        } catch (FileAlreadyExistsException ex) {
            statusMsg = I18n.format("dimensium.blueprint.create.error.exists");
            focusName = true;
        } catch (Exception ex) {
            Dimensium.logger.warn("Could not save blueprint {}", name, ex);
            statusMsg = I18n.format("dimensium.blueprint.create.error.save");
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    static void renderSuggestedTags(ImString tagsField, List<String> suggestedTags) {
        if (!suggestedTags.isEmpty()) {
            ImGui.separator();
            ImGui.textDisabled(I18n.format("dimensium.blueprint.create.tags.suggest"));
            List<String> activeTags = parseTags(tagsField.get());
            float lineStart = ImGui.getCursorPosX();
            float rightEdge = lineStart + 440f;
            boolean first = true;
            for (String tag : suggestedTags) {
                if (!first
                        && ImGui.getItemRectMaxX() - ImGui.getWindowPosX() + ImGui.calcTextSizeX(tag) + 22f
                                < rightEdge) {
                    ImGui.sameLine(0, 4f);
                }
                first = false;
                boolean active = activeTags.contains(tag);
                if (active) {
                    ImGui.pushStyleColor(ImGuiCol.Button, 0.24f, 0.50f, 1.00f, 0.85f);
                }
                if (ImGui.smallButton(tag + "##suggest_" + tag)) {
                    toggleTag(tagsField, tag);
                }
                if (active) {
                    ImGui.popStyleColor();
                }
            }
        }
    }

    private static void toggleTag(ImString tagsField, String tag) {
        List<String> current = parseTags(tagsField.get());
        if (current.contains(tag)) {
            current.remove(tag);
        } else {
            current.add(tag);
        }
        tagsField.set(String.join(", ", current));
    }

    static List<String> parseTags(String raw) {
        List<String> result = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return result;
        for (String t : raw.split(",")) {
            String trimmed = t.trim();
            if (!trimmed.isEmpty() && !result.contains(trimmed)) result.add(trimmed);
        }
        return result;
    }

    private static List<String> loadSuggestedTags() {
        try {
            return BlueprintIO.collectAllTags(BlueprintIO.getBlueprintsDir());
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
}
