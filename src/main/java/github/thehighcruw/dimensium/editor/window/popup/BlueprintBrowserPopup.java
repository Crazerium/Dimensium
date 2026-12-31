/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintThumbnailCache;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintThumbnails;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintUsage;
import github.thehighcruw.dimensium.editor.handler.EditorActions;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.shared.InputHandler;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@SideOnly(Side.CLIENT)
public class BlueprintBrowserPopup {

    private final ImInt sort = new ImInt();
    private boolean groupedFolders = true;

    private final Map<File, Long> timestamps = new HashMap<>();

    java.util.Comparator<Map.Entry<File, Blueprint>> sortOrder() {
        return switch (sort.get()) {
            case 1 -> java.util.Comparator.comparing(e -> e.getValue().name(), String.CASE_INSENSITIVE_ORDER);
            case 2 ->
                java.util.Comparator.comparingLong(e -> {
                    var d = e.getValue().clipDim();
                    return -(long) d.x() * d.y() * d.z();
                });
            case 3 ->
                java.util.Comparator.comparingLong(
                        e -> -BlueprintUsage.count(e.getValue().name()));
            default ->
                java.util.Comparator.comparingLong(e -> -timestamps.computeIfAbsent(e.getKey(), File::lastModified));
        };
    }

    private static final Logger LOGGER = LogManager.getLogger(BlueprintBrowserPopup.class);

    public static final BlueprintBrowserPopup INSTANCE = new BlueprintBrowserPopup();

    private static final String POPUP_ID = "bp_browser_modal";
    private static final String DELETE_CONFIRM_POPUP_ID = "bp_delete_confirm";
    private static final String TAGS_POPUP_ID = "bp_tags";
    private long tagRevision = -1;
    private long nextRefresh;
    private ImString editTags;
    private final LibraryCompletion tagSearch = new LibraryCompletion(), tagEdit = new LibraryCompletion();
    private final ImString folder = new ImString(1024);
    private java.nio.file.Path library;

    private String folderName(File file) {
        // The docked shelf can edit tags without ever opening the full browser.
        if (library == null)
            library = BlueprintIO.getBlueprintsDir().toPath().toAbsolutePath().normalize();
        return library.relativize(file.toPath().toAbsolutePath().normalize().getParent())
                .toString()
                .replace('\\', '/');
    }

    private boolean focusTags;
    private boolean tagsFailed;
    private static final String RENAME_POPUP_ID = "bp_rename";

    private boolean open = false;
    private boolean pendingOpen = false;
    private final ImString nameSearchBuf = new ImString(256);
    private final ImString tagSearchBuf = new ImString(256);

    private File actionFile;
    private String actionName;
    private final ImString renameField = new ImString(256);
    private String renameError;
    private boolean focusRename;

    int thumbnail(File file, float x, float size) {
        return thumbCache.hover(file, ImGui.isItemHovered() ? (ImGui.getMousePosX() - x) / size : 0);
    }

    int sortMode() {
        return sort.get();
    }

    boolean sortControls() {
        return ImGui.combo(I18n.format("dimensium.library.sort"), sort, new String[] {
            I18n.format("dimensium.library.recent"),
            I18n.format("dimensium.library.name"),
            I18n.format("dimensium.library.size"),
            I18n.format("dimensium.library.frequency")
        });
    }

    void prepareShelf(java.nio.file.Path root) {
        library = root;
        if (!open && tagRevision != BlueprintRegistry.INSTANCE.revision()) {
            timestamps.clear();
            buildTagCloud();
        }
        if (!open) generated.tick();
    }

    private final BlueprintThumbnails generated = new BlueprintThumbnails();
    private final BlueprintThumbnailCache thumbCache = new BlueprintThumbnailCache();

    // Weak identity keys avoid hashing potentially millions of offsets or retaining closed tool drafts.
    private final Map<Blueprint, File> toolFiles =
            new com.google.common.collect.MapMaker().weakKeys().makeMap();

    public static void miniatureSetting() {
        if (ImGui.checkbox(I18n.format("dimensium.settings.miniatures"), DimensiumConfig.blueprintMiniatures)) {
            DimensiumConfig.blueprintMiniatures = !DimensiumConfig.blueprintMiniatures;
            DimensiumConfig.save();
        }
    }

    public static void stampOptions() {
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.stamp.partialHint"));
        miniatureSetting();
    }

    public void miniature(Blueprint blueprint) {
        if (!DimensiumConfig.blueprintMiniatures || blueprint == null) return;
        File file = toolFiles.get(blueprint);
        if (file == null) return;
        float size = ImGui.getTextLineHeightWithSpacing() * 2.5f;
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        ImGui.dummy(size, size);
        if (ImGui.isItemVisible()) {
            int id = thumbCache.get(file);
            if (id != -1) ImGui.getWindowDrawList().addImage(id, x, y, x + size, y + size);
        }
        ImGui.sameLine();
    }

    private final List<File> staleThumbnails = new ArrayList<>();

    /** Tag counts computed on open, sorted by count desc. */
    private final List<String> tagCloud = new ArrayList<>();

    private final Map<String, Integer> tagCounts = new HashMap<>();

    private static final float POPUP_W = 760f;
    private static final float POPUP_H = 540f;
    private static final float PAD = 8f;
    private final BlueprintTransfers transfers = new BlueprintTransfers();
    private boolean selecting;

    private static final char[] SPINNER_CHARS = {'|', '/', '-', '\\'};

    /**
     * When set, called instead of loading the blueprint into the clipboard.
     * Cleared after each selection or close.
     */
    private Consumer<List<Blueprint>> multi;

    public void openMany(Consumer<List<Blueprint>> callback) {
        open(bp -> callback.accept(java.util.Collections.singletonList(bp)));
        multi = callback;
    }

    private void addSelected() {
        var loaded = new ArrayList<Blueprint>();
        try {
            for (File file : transfers.selected) {
                Blueprint bp = BlueprintIO.load(file);
                toolFiles.put(bp, file);
                loaded.add(bp);
            }
        } catch (IOException | RuntimeException error) {
            transfers.failure(error);
            return;
        }
        multi.accept(loaded);
        ImGui.closeCurrentPopup();
        close();
    }

    private Consumer<Blueprint> selectionCallback = null;

    // ── Open / close ──────────────────────────────────────────────────────────

    public void open() {
        open(null);
    }

    /** Opens the browser; {@code callback} receives the selected blueprint instead of loading it to clipboard. */
    public void open(Consumer<Blueprint> callback) {
        timestamps.clear();
        library = BlueprintIO.getBlueprintsDir().toPath().toAbsolutePath().normalize();
        open = true;
        pendingOpen = true;
        multi = null;
        selectionCallback = callback;
        selecting = false;
        transfers.selected.clear();
        nextRefresh = 0;
        actionFile = null;
        nameSearchBuf.set("");
        tagSearchBuf.set("");
        BlueprintRegistry.INSTANCE.refresh();
        generated.reset();
        buildTagCloud();
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
        pendingOpen = false;
        multi = null;
        selectionCallback = null;
        actionFile = null;
    }

    // ── Render ────────────────────────────────────────────────────────────────

    public void renderImGui() {
        // The previous frame's draw list may still reference a texture when its file is renamed or deleted.
        for (File file : staleThumbnails) thumbCache.invalidate(file);
        staleThumbnails.clear();
        if (pendingOpen) {
            ImGui.openPopup(POPUP_ID);
            pendingOpen = false;
        }

        if (!open) return;

        ImVec2 display = new ImVec2();
        ImGui.getIO().getDisplaySize(display);
        ImGui.setNextWindowPos((display.x - POPUP_W) * 0.5f, (display.y - POPUP_H) * 0.5f, ImGuiCond.Appearing);
        ImGui.setNextWindowSize(POPUP_W, POPUP_H, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSizeConstraints(360, 260, Math.max(360, display.x), Math.max(260, display.y));

        int flags = 0;

        if (!ImGui.beginPopupModal(I18n.format("dimensium.blueprint.browser.title") + "###" + POPUP_ID, flags)) {
            open = false;
            return;
        }

        if (actionFile == null && ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            close();
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }

        long now = System.nanoTime();
        if (now >= nextRefresh) {
            nextRefresh = now + 1_000_000_000L;
            BlueprintRegistry.INSTANCE.refresh();
            transfers.refresh();
        }
        if (tagRevision != BlueprintRegistry.INSTANCE.revision()) {
            timestamps.clear();
            buildTagCloud();
            var present = new java.util.HashSet<File>();
            for (var entry : BlueprintRegistry.INSTANCE.getAll()) present.add(entry.getKey());
            transfers.selected.retainAll(present);
        }
        var imported = actionFile == null ? transfers.poll() : null;
        if (imported != null && useFile(imported, true)) {
            ImGui.endPopup();
            return;
        }
        generated.tick();
        renderSearchBar();
        ImGui.setNextItemWidth(160);
        sortControls();
        if (ImGui.checkbox(I18n.format("dimensium.library.groupFolders"), groupedFolders))
            groupedFolders = !groupedFolders;
        renderTagCloud();
        ImGui.separator();

        List<Map.Entry<File, Blueprint>> filtered = getFiltered();
        boolean registryLoading = BlueprintRegistry.INSTANCE.isLoading();
        String dialogToOpen = null;

        if (ImGui.checkbox(I18n.format("dimensium.library.packSelect"), selecting)) {
            selecting = !selecting;
            transfers.selected.clear();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.library.packHint"));
        if (selecting) {
            ImGui.sameLine();
            if (ImGui.smallButton(I18n.format("dimensium.library.packVisible"))) {
                var files = new ArrayList<File>();
                for (var entry : filtered) files.add(entry.getKey());
                transfers.toggleGroup(files);
            }
            ImGui.sameLine();
            if (ImGui.smallButton(I18n.format("dimensium.palette.unmark"))) transfers.selected.clear();
        }
        ImGui.beginChild("##bb_grid", 0, -transfers.height(), false);

        if (filtered.isEmpty()) {
            if (registryLoading) {
                ImGui.textDisabled(spinner() + " " + I18n.format("dimensium.blueprint.browser.loading"));
            } else {
                List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
                String msg = all.isEmpty()
                        ? I18n.format("dimensium.blueprint.browser.empty")
                        : I18n.format("dimensium.blueprint.browser.noresults");
                ImGui.textDisabled(msg);
            }
        } else {
            float width = ImGui.getContentRegionAvailX();
            int columns = BlueprintTransfers.columns(width);
            float cell = BlueprintTransfers.cellSize(width, columns);
            float cellHeight = cell + ImGui.getTextLineHeight();
            String previous = null;
            boolean expanded = true;
            int column = 0;
            var grouped = new ArrayList<>(filtered);
            grouped.sort(sortOrder());
            if (groupedFolders) grouped.sort(java.util.Comparator.comparing(entry -> folderName(entry.getKey())));
            for (int i = 0; i < grouped.size(); i++) {
                Map.Entry<File, Blueprint> entry = grouped.get(i);
                File file = entry.getKey();
                Blueprint meta = entry.getValue();

                String group = groupedFolders ? folderName(file) : "";
                if (!group.equals(previous)) {
                    column = 0;
                    previous = group;
                    ImGuiManager.INSTANCE.requestGlyphs(group);
                    expanded = group.isEmpty();
                    if (!expanded
                            && (!tagSearchBuf.get().isEmpty()
                                    || !nameSearchBuf.get().isEmpty())) {
                        ImGui.textUnformatted(group);
                        expanded = true;
                    } else if (!expanded) expanded = ImGui.collapsingHeader(group + "##bpFolder");
                }
                if (!expanded) continue;
                int col = column++ % columns;
                if (col != 0) ImGui.sameLine(0, BlueprintTransfers.GAP);

                ImVec2 pos = new ImVec2();
                ImGui.getCursorScreenPos(pos);

                ImGui.invisibleButton("##bb_cell_" + i, cell, cellHeight);
                boolean clicked = ImGui.isItemClicked();
                boolean hovered = ImGui.isItemHovered();

                ImGui.getWindowDrawList()
                        .addRectFilled(
                                pos.x, pos.y, pos.x + cell - 2, pos.y + cell - 2, hovered ? 0xFF444433 : 0xFF332222);

                int texId = ImGui.isItemVisible() ? thumbnail(file, pos.x, cell) : -1;
                if (texId != -1) {
                    ImGui.getWindowDrawList().addImage(texId, pos.x + 1, pos.y + 1, pos.x + cell - 3, pos.y + cell - 3);
                } else {
                    String spin = String.valueOf(spinner());
                    ImGui.getWindowDrawList()
                            .addText(pos.x + cell * 0.5f - 4, pos.y + cell * 0.5f - 8, 0xFF888877, spin);
                }

                String label = meta.name();
                ImGuiManager.INSTANCE.requestGlyphs(label);
                ImGui.getWindowDrawList()
                        .pushClipRect(pos.x + 2, pos.y + cell, pos.x + cell - 2, pos.y + cellHeight, true);
                ImGui.getWindowDrawList().addText(pos.x + 2, pos.y + cell, hovered ? 0xFFFFEEDD : 0xFFAA9988, label);
                ImGui.getWindowDrawList().popClipRect();

                if (clicked && (selecting || InputHandler.isCtrlDown())) {
                    selecting = true;
                    transfers.select(file, true);
                } else if (clicked) {
                    ImGui.endChild();
                    useFile(file, false);
                    ImGui.endPopup();
                    return;
                }
                if (transfers.selected.contains(file)) {
                    ImGui.getWindowDrawList()
                            .addRect(pos.x, pos.y, pos.x + cell - 2, pos.y + cellHeight - 1, 0xff40cef9);
                    ImGui.getWindowDrawList().addRectFilled(pos.x + 3, pos.y + 3, pos.x + 13, pos.y + 13, 0xff40cef9);
                }

                dialogToOpen = context(file, meta, dialogToOpen);
                if (hovered && (!groupedFolders || sort.get() == 3 || ImGui.calcTextSizeX(label) > cell - 4)) {
                    ImGui.beginTooltip();
                    ImGui.pushTextWrapPos(ImGui.getFontSize() * 22f);
                    ImGui.textUnformatted(label);
                    if (!groupedFolders && !folderName(file).isEmpty()) ImGui.textDisabled(folderName(file));
                    if (sort.get() == 3)
                        ImGui.textDisabled(
                                I18n.format("dimensium.library.usage") + " " + BlueprintUsage.count(meta.name()));
                    ImGui.popTextWrapPos();
                    ImGui.endTooltip();
                }
            }
        }

        ImGui.endChild();

        // Modal IDs are scoped to the current ImGui window. Open them on the browser, outside the grid/context menu.
        if (multi != null) {
            ImGui.beginDisabled(transfers.selected.isEmpty());
            if (ImGui.button(I18n.format("dimensium.library.add") + " (" + transfers.selected.size() + ")"))
                addSelected();
            ImGui.endDisabled();
        } else
            transfers.renderActions(() -> useFile(transfers.selected.iterator().next(), false));
        dialogs(dialogToOpen);

        ImGui.endPopup();
    }

    // ── Search bar ────────────────────────────────────────────────────────────

    String context(File file, Blueprint meta, String dialogToOpen) {
        if (ImGui.beginPopupContextItem("##bb_ctx_" + file.getAbsolutePath())) {
            if (ImGui.menuItem(I18n.format("dimensium.blueprint.browser.rename"))) {
                actionFile = file;
                renameField.set(meta.name());
                renameError = null;
                focusRename = true;
                dialogToOpen = RENAME_POPUP_ID;
            }
            if (ImGui.menuItem(I18n.format("dimensium.blueprint.browser.tags"))) {
                actionFile = file;
                folder.set(folderName(file));
                String value = String.join(", ", meta.tags());
                editTags = new ImString(value, value.getBytes(StandardCharsets.UTF_8).length + 512);
                focusTags = true;
                tagsFailed = false;
                dialogToOpen = TAGS_POPUP_ID;
            }
            if (ImGui.menuItem(I18n.format("dimensium.library.frames"))) {
                actionFile = file;
                dialogToOpen = "editFrames";
            }
            if (ImGui.menuItem(I18n.format("dimensium.blueprint.browser.delete"))) {
                actionFile = file;
                actionName = meta.name();
                dialogToOpen = DELETE_CONFIRM_POPUP_ID;
            }
            ImGui.endPopup();
        }
        return dialogToOpen;
    }

    void refreshPreview(File file) {
        staleThumbnails.add(file);
    }

    void dialogs(String request) {
        if ("editFrames".equals(request)) {
            try {
                CreateBlueprintPopup.INSTANCE.edit(actionFile);
                if (open) {
                    ImGui.closeCurrentPopup();
                    close();
                }
            } catch (IOException | RuntimeException failure) {
                transfers.failure(failure);
            }
            actionFile = null;
            return;
        }
        if (request != null) ImGui.openPopup(request);
        renderRenameModal();
        renderTagsModal();
        renderDeleteConfirmModal();
    }

    private void renderSearchBar() {
        float halfW = (ImGui.getContentRegionAvailX() - 8f) * 0.5f;
        ImGui.setNextItemWidth(halfW);
        if (ImGui.inputText("##bb_name", nameSearchBuf)) ImGuiManager.INSTANCE.requestGlyphs(nameSearchBuf.get());
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.blueprint.browser.search.name.tip"));
        ImGui.sameLine(0, 8f);
        ImGui.setNextItemWidth(halfW);
        if (tagSearch.input("##bb_tag", I18n.format("dimensium.library.tags"), tagSearchBuf, tagCloud, true, false))
            ImGuiManager.INSTANCE.requestGlyphs(tagSearchBuf.get());
        if (!ImGui.isItemActive() && ImGui.isItemHovered())
            ImGui.setTooltip(I18n.format("dimensium.blueprint.browser.search.tag.tip"));
        ImGui.separator();
    }

    // ── Tag cloud ─────────────────────────────────────────────────────────────

    private void renderTagCloud() {
        if (tagCloud.isEmpty()) return;
        ImGui.beginChild(
                "##browserTags", 0, ImGui.getFrameHeightWithSpacing() * 2, false, ImGuiWindowFlags.HorizontalScrollbar);
        if (ImGui.isWindowHovered())
            ImGui.setScrollX(ImGui.getScrollX() - ImGui.getIO().getMouseWheel() * ImGui.getFontSize() * 3);
        var activeTags = TagQuery.parse(tagSearchBuf.get());
        for (String tag : tagCloud) {
            int count = tagCounts.getOrDefault(tag, 0);
            boolean isActive = activeTags.stream().anyMatch(tag::equalsIgnoreCase);
            String label = tag + " (" + count + ")##tc_" + tag;
            if (isActive) {
                ImGui.pushStyleColor(ImGuiCol.Button, 0.24f, 0.50f, 1.00f, 0.85f);
            }
            if (ImGui.smallButton(label)) {
                tagSearchBuf.set(TagQuery.toggle(
                        tagSearchBuf.get(),
                        tag,
                        InputHandler.isCtrlDown() || ImGui.getIO().getKeyShift()));
            }
            if (isActive) {
                ImGui.popStyleColor();
            }
            ImGui.sameLine(0, 4f);
        }
        ImGui.newLine();
        ImGui.endChild();
    }

    // ── Filtering ─────────────────────────────────────────────────────────────

    private List<Map.Entry<File, Blueprint>> getFiltered() {
        List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
        String nameQ = nameSearchBuf.get().toLowerCase().trim();
        var tagQ = TagQuery.parse(tagSearchBuf.get());
        if (nameQ.isEmpty() && tagQ.isEmpty()) return all;

        List<Map.Entry<File, Blueprint>> result = new ArrayList<>();
        for (Map.Entry<File, Blueprint> e : all) {
            Blueprint meta = e.getValue();
            boolean nameOk = nameQ.isEmpty()
                    || (meta.name() + " " + folderName(e.getKey()))
                            .toLowerCase()
                            .contains(nameQ);
            boolean tagOk = TagQuery.matches(tagQ, meta.tags());
            if (nameOk && tagOk) result.add(e);
        }
        return result;
    }

    // ── Tag cloud builder ─────────────────────────────────────────────────────

    private void buildTagCloud() {
        tagRevision = BlueprintRegistry.INSTANCE.revision();
        tagCloud.clear();
        tagCounts.clear();
        List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
        for (Map.Entry<File, Blueprint> e : all) {
            for (String tag : e.getValue().tags()) {
                ImGuiManager.INSTANCE.requestGlyphs(tag);
                tagCounts.put(tag, tagCounts.getOrDefault(tag, 0) + 1);
            }
        }
        tagCloud.addAll(tagCounts.keySet());
        tagCloud.sort((a, b) -> tagCounts.get(b) - tagCounts.get(a));
    }

    private void renderTagsModal() {
        if (!ImGui.beginPopupModal(
                I18n.format("dimensium.blueprint.browser.tags") + "###" + TAGS_POPUP_ID,
                ImGuiWindowFlags.AlwaysAutoResize)) return;
        ImGui.textDisabled(I18n.format("dimensium.blueprint.create.tags.hint"));
        if (focusTags) {
            ImGui.setKeyboardFocusHere();
            focusTags = false;
        }
        ImGui.setNextItemWidth(420f);
        if (tagEdit.input("##edit_tags", "", editTags, tagCloud, true, false))
            ImGuiManager.INSTANCE.requestGlyphs(editTags.get());
        CreateBlueprintPopup.renderSuggestedTags(editTags, tagCloud);
        ImGui.setNextItemWidth(420f);
        if (ImGui.inputTextWithHint("##folder", I18n.format("dimensium.library.folder"), folder))
            ImGuiManager.INSTANCE.requestGlyphs(folder.get());
        if (tagsFailed) ImGui.textColored(1f, 0.4f, 0.26f, 1f, I18n.format("dimensium.blueprint.create.error.save"));
        if (ImGui.button(I18n.format("dimensium.blueprint.create.save")) || CreateBlueprintPopup.submitPressed()) {
            try {
                File target = BlueprintIO.organize(
                        actionFile,
                        BlueprintIO.getBlueprintsDir(),
                        folder.get(),
                        CreateBlueprintPopup.parseTags(editTags.get()));
                staleThumbnails.add(actionFile);
                staleThumbnails.add(target);
                BlueprintRegistry.INSTANCE.forceReload();
                actionFile = null;
                ImGui.closeCurrentPopup();
            } catch (IOException | RuntimeException ex) {
                LOGGER.warn("Could not save tags for {}", actionFile, ex);
                tagsFailed = true;
            }
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.blueprint.create.cancel"))
                || ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            actionFile = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void renderRenameModal() {
        if (!ImGui.beginPopupModal(
                I18n.format("dimensium.blueprint.browser.rename.title") + "###" + RENAME_POPUP_ID,
                ImGuiWindowFlags.AlwaysAutoResize)) return;

        ImGui.text(I18n.format("dimensium.blueprint.create.name"));
        if (focusRename) {
            ImGui.setKeyboardFocusHere();
            focusRename = false;
        }
        ImGui.setNextItemWidth(340f);
        if (ImGui.inputText("##bp_rename_name", renameField, ImGuiInputTextFlags.AutoSelectAll)) {
            ImGuiManager.INSTANCE.requestGlyphs(renameField.get());
            renameError = null;
        }
        if (renameError != null) ImGui.textColored(1f, 0.4f, 0.26f, 1f, renameError);
        if (ImGui.button(I18n.format("dimensium.blueprint.browser.rename")) || CreateBlueprintPopup.submitPressed()) {
            tryRename();
        }
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.blueprint.create.cancel"))
                || ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            actionFile = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void tryRename() {
        String name = renameField.get().trim();
        if (name.isEmpty()) {
            renameError = I18n.format("dimensium.blueprint.create.error.noname");
            focusRename = true;
            return;
        }
        try {
            File renamed = BlueprintIO.rename(actionFile, name);
            staleThumbnails.add(actionFile);
            staleThumbnails.add(renamed);
            BlueprintRegistry.INSTANCE.forceReload();
            actionFile = null;
            ImGui.closeCurrentPopup();
        } catch (FileAlreadyExistsException e) {
            renameError = I18n.format("dimensium.blueprint.create.error.exists");
            focusRename = true;
        } catch (IOException e) {
            LOGGER.warn("Could not rename blueprint {}", actionFile, e);
            renameError = I18n.format("dimensium.blueprint.browser.rename.error");
        }
    }

    // ── Delete confirm modal ──────────────────────────────────────────────────

    private void renderDeleteConfirmModal() {
        if (!ImGui.beginPopupModal(
                I18n.format("dimensium.blueprint.browser.delete.confirm.title") + "###" + DELETE_CONFIRM_POPUP_ID,
                ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }

        ImGui.textUnformatted(I18n.format("dimensium.blueprint.browser.delete.confirm.msg", actionName));
        ImGui.spacing();

        if (ImGui.button(I18n.format("dimensium.blueprint.browser.delete.confirm.yes"))) {
            if (actionFile != null) deleteBlueprint(actionFile);
            actionFile = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.sameLine(0, 8f);
        if (ImGui.button(I18n.format("dimensium.blueprint.browser.delete.confirm.no"))
                || ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            actionFile = null;
            ImGui.closeCurrentPopup();
        }

        ImGui.endPopup();
    }

    private void deleteBlueprint(File file) {
        File sidecar = BlueprintIO.sidecarFor(file);
        if (!file.delete()) {
            LOGGER.warn("Failed to delete blueprint file: {}", file);
            return;
        }
        if (!BlueprintIO.previewFile(file).equals(file) && sidecar.exists() && !sidecar.delete()) {
            LOGGER.warn("Failed to delete blueprint sidecar: {}", sidecar);
        }
        staleThumbnails.add(file);
        BlueprintRegistry.INSTANCE.forceReload();
        buildTagCloud();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static char spinner() {
        int frame = (int) (System.currentTimeMillis() / 150) & 3;
        return SPINNER_CHARS[frame];
    }

    private boolean useFile(File file, boolean dropped) {
        try {
            var bp = dropped ? BlueprintIO.load(file, 1000000) : BlueprintIO.load(file);
            boolean preview = dropped && selectionCallback == null && !ClipboardPlacementState.INSTANCE.active;
            if (selectionCallback != null) {
                Consumer<Blueprint> cb = selectionCallback;
                selectionCallback = null;
                toolFiles.put(bp, file);
                cb.accept(bp);
            } else if (!EditorActions.loadBlueprint(bp, preview)) return false;
            ImGui.closeCurrentPopup();
            close();
            return true;
        } catch (IOException | RuntimeException error) {
            transfers.failure(error);
            return false;
        }
    }
}
