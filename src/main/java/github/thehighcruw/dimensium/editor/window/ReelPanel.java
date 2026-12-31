/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import io.github.crazerium.blockreel.ReelCatalog;
import io.github.crazerium.blockreel.ReelSession;
import io.github.crazerium.blockreel.ReelThumbnails;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;

/** Instantiated only with a compatible optional Block Reel JAR on the client. */
public final class ReelPanel {

    private ReelPanel() {}

    private static final ImBoolean open = new ImBoolean(false);
    private static final ImString name = new ImString("animation", 49);
    private static ReelSession timeline;
    private static ReelSession.Recording recording;
    private static final io.github.crazerium.blockreel.ReelMotion motion =
            new io.github.crazerium.blockreel.ReelMotion();
    private static boolean hovered, overStrip;
    private static float stripLeft, stripWidth;
    private static float cursor;
    private static boolean bounds = true;
    private static ReelCatalog catalog;
    private static final ImString title = new ImString(384), folder = new ImString(384), tags = new ImString(1024);
    private static String editing, requestOpen;
    private static int view;
    private static boolean requestInfo;
    private static List<String> files;
    private static final java.util.Set<String> packed = new java.util.LinkedHashSet<>();
    private static final ImString query = new ImString(64);
    private static final int[] resolution = {256};
    private static java.util.concurrent.CompletableFuture<java.nio.file.Path> export;
    private static String message = "";
    private static Vec3DInt origin;
    private static int shown = -1;
    private static boolean ghost, focused;
    private static int mark = -1, unit;
    private static int dragKey = -1, dragStart, dragTick;
    private static float dragMouse;
    private static final String[] MODES = {"hold", "linear", "easeIn", "easeOut", "easeBoth"};
    private static final String[] UNITS = {"t", "s", "min"};
    private static ChangeProposal[] previews;
    private static final ImString partName = new ImString(193);
    private static final int[] scrub = {0};

    public static void menu() {
        if (ImGui.menuItem("Block Reel", "", open.get())) toggle();
    }

    private static void toggle() {
        open.set(!open.get());
        files = null;
    }

    static void toolButton(float size) {
        float x = ImGui.getCursorScreenPosX() + DeferredItemRender.ITEM_PAD;
        float y = ImGui.getCursorScreenPosY() + DeferredItemRender.ITEM_PAD;
        if (DeferredItemRender.placeIconButton("##animation-tool", 0, size, open.get())) toggle();
        var d = ImGui.getWindowDrawList();
        int fg = ImGui.getColorU32(imgui.flag.ImGuiCol.Text);
        for (float v = .06f; v < 1; v += .75f)
            for (int i = 0; i < 4; i++) {
                float u = .03f + .25f * i;
                d.addRectFilled(x + size * u, y + size * v, x + size * (u + .19f), y + size * (v + .13f), fg);
            }
        d.addTriangleFilled(
                x + size * .32f,
                y + size * .24f,
                x + size * .76f,
                y + size * .5f,
                x + size * .32f,
                y + size * .76f,
                fg);
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.tool"));
    }

    public static int previewCount() {
        return open.get()
                        && !DetachedWindow.TIMELINE.active()
                        && ghost
                        && shown >= 0
                        && previews != null
                        && timeline != null
                        && previews.length == timeline.partCount() + 1
                ? previews.length
                : 0;
    }

    public static ChangeProposal preview(int part) {
        return previews[part];
    }

    public static void closeWorld() {
        reset();
        ReelThumbnails.clear();
        files = null;
        catalog = null;
        editing = requestOpen = null;
        requestInfo = false;
    }

    public static void reset() {
        motion.cancel();
        recording = null;
        hovered = false;
        mark = -1;
        focused = false;
        dragKey = -1;
        origin = null;
        previews = null;
        shown = -1;
        ghost = false;
        if (timeline != null) timeline.play(0, System.nanoTime());
    }

    private static boolean button(String label) {
        return ImGui.smallButton(I18n.format("dimensium.reel." + label));
    }

    private static void frame(Minecraft mc, boolean replace, boolean live) throws IOException {
        var sel = SelectionState.INSTANCE;
        if (!sel.hasSelection()
                || sel.width() > 64
                || sel.height() > 64
                || sel.depth() > 64
                || (long) sel.width() * sel.height() * sel.depth() > 4096)
            throw new IOException(I18n.format("dimensium.reel.bounds"));
        var mask = new boolean[sel.width() * sel.height() * sel.depth()];
        for (long key : sel.getSelectedBlocks()) {
            var p = SelectionState.unpack(key).minus(sel.min());
            mask[(p.y() * sel.depth() + p.z()) * sel.width() + p.x()] = true;
        }
        mark = -1;
        Vec3DInt captured = sel.min();
        if (live) {
            ghost = false;
            previews = null;
            recording = timeline.record(
                    mc.theWorld,
                    sel.min().x(),
                    sel.min().y(),
                    sel.min().z(),
                    sel.width(),
                    sel.height(),
                    sel.depth(),
                    mask);
        } else
            timeline.capture(
                    mc.theWorld,
                    sel.min().x(),
                    sel.min().y(),
                    sel.min().z(),
                    sel.width(),
                    sel.height(),
                    sel.depth(),
                    mask,
                    replace);
        origin = captured;
        shown = -1;
        message = "";
    }

    public static void playOption() {
        if (ImGui.checkbox(I18n.format("dimensium.reel.playAll"), DimensiumConfig.playReelPreviews)) {
            DimensiumConfig.playReelPreviews = !DimensiumConfig.playReelPreviews;
            DimensiumConfig.save();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.hoverHint"));
    }

    private static void infoDialog() throws IOException {
        if (requestInfo) {
            requestInfo = false;
            ImGui.openPopup("###reelInfo");
        }
        if (!ImGui.beginPopupModal(
                I18n.format("dimensium.reel.info") + "###reelInfo", imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            editing = null;
            return;
        }
        try {
            if (editing == null) {
                ImGui.closeCurrentPopup();
                return;
            }
            ImGui.textDisabled(editing);
            float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
            ImGui.dummy(176, 176);
            int texture = ReelThumbnails.show(timeline, editing, true, resolution[0], view);
            if (texture > 0) ImGui.getWindowDrawList().addImage(texture, x, y, x + 176, y + 176, 0, 0, 1, 1);
            if (ImGui.smallButton("<##angle")) view = (view + 3) % 4;
            ImGui.sameLine();
            ImGui.text(view * 90 + "°");
            ImGui.sameLine();
            if (ImGui.smallButton(">##angle")) view = (view + 1) % 4;
            ImGui.inputText(I18n.format("dimensium.reel.title"), title);
            ImGui.inputText(I18n.format("dimensium.reel.folder"), folder);
            ImGui.inputText(I18n.format("dimensium.reel.tags"), tags);
            if (button("saveInfo")) {
                catalog.update(new ReelCatalog.Info(editing, title.get(), folder.get(), tags.get(), view));
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.smallButton(I18n.format("dimensium.popup.conflict.cancel"))) ImGui.closeCurrentPopup();
        } finally {
            ImGui.endPopup();
        }
    }

    private static void card(ReelCatalog.Info info, float size) throws IOException {
        String value = info.key;
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY(), height = size + ImGui.getFrameHeight();
        if (ImGui.button("##record_" + value, size, height) && !packed.remove(value)) packed.add(value);
        if (!ImGui.isItemVisible()) return;
        boolean hover = ImGui.isItemHovered();
        boolean play = hover || DimensiumConfig.playReelPreviews;
        var draw = ImGui.getWindowDrawList();
        int texture = value.equals(editing)
                ? ReelThumbnails.current(value)
                : ReelThumbnails.show(timeline, value, play, resolution[0], info.turn);
        if (texture > 0) draw.addImage(texture, x, y, x + size, y + size, 0, 0, 1, 1);
        else draw.addText(x + size / 2, y + size / 2, 0xffcccccc, texture < 0 ? "!" : "...");
        draw.pushClipRect(x, y, x + size, y + height, true);
        draw.addText(x + 3, y + size, 0xffeeeeee, info.label());
        draw.popClipRect();
        if (packed.contains(value)) draw.addRect(x + 1, y + 1, x + size - 1, y + height - 1, 0xff77c9ff);
        if (hover) {
            ImGui.setTooltip(info.label() + "\n" + value + "\n" + info.tags);
            if (!timeline.dirty() && ImGui.isMouseDoubleClicked(0)) requestOpen = value;
        }
        if (ImGui.beginPopupContextItem("##manage_" + value)) {
            try {
                ImGui.beginDisabled(timeline.dirty());
                if (button("edit")) {
                    requestOpen = value;
                    ImGui.closeCurrentPopup();
                }
                ImGui.endDisabled();
                if (button("info")) {
                    editing = value;
                    view = info.turn;
                    title.set(info.title);
                    folder.set(info.folder);
                    tags.set(info.tags);
                    requestInfo = true;
                    ImGui.closeCurrentPopup();
                }
                if (button("duplicate")) {
                    message = timeline.duplicate(value);
                    files = null;
                    ImGui.closeCurrentPopup();
                }
                if (ImGui.smallButton("PNG")) {
                    message =
                            timeline.exportPng(value, resolution[0], info.turn).toString();
                    ImGui.closeCurrentPopup();
                }
            } finally {
                ImGui.endPopup();
            }
        }
    }

    private static void recordings() throws IOException {
        if (export != null && export.isDone()) {
            var finished = export;
            export = null;
            try {
                message = finished.join().toString();
            } catch (java.util.concurrent.CompletionException error) {
                throw new IOException("Cannot export recording archive", error);
            }
        }
        if (!ImGui.collapsingHeader(I18n.format("dimensium.reel.manage"))) return;
        ImGui.inputTextWithHint("##reelSearch", I18n.format("dimensium.reel.search"), query);
        if (ImGui.sliderInt("##coverPixels", resolution, 64, 512, "%d px"))
            resolution[0] = Math.max(64, Math.min(512, resolution[0]));
        var filter = query.get().trim().toLowerCase(java.util.Locale.ROOT);
        if (catalog == null)
            catalog =
                    new ReelCatalog(Minecraft.getMinecraft().mcDataDir.toPath().resolve("blockreels"));
        playOption();
        var groups = new java.util.TreeMap<String, List<ReelCatalog.Info>>();
        for (String f : files) {
            var info = catalog.get(f);
            if (info.matches(filter))
                groups.computeIfAbsent(info.folder, k -> new ArrayList<>()).add(info);
        }
        ImGui.beginChild("##reelList", 0, ImGui.getFrameHeightWithSpacing() * 9, true);
        try {
            float w = ImGui.getContentRegionAvailX();
            int columns = Math.max(1, (int) ((w + 4) / 112));
            float edge = Math.max(60, Math.min(160, (w + 4) / columns - 4));
            for (var entry : groups.entrySet()) {
                String group = entry.getKey();
                if (!group.isEmpty() && !ImGui.collapsingHeader(group)) continue;
                int i = 0;
                for (var info : entry.getValue()) {
                    if (i++ % columns != 0) ImGui.sameLine(0, 4);
                    card(info, edge);
                }
            }
        } finally {
            ImGui.endChild();
        }
        infoDialog();
        ImGui.beginDisabled(packed.isEmpty() || export != null);
        if (ImGui.smallButton("ZIP (" + packed.size() + ")")) export = timeline.exportSelection(packed);
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.textDisabled(I18n.format("dimensium.reel.manageHint"));
    }

    private static boolean[] selectionMask() throws IOException {
        var sel = SelectionState.INSTANCE;
        var mask = new boolean[timeline.volume()];
        int n = 0;
        for (int i = 0; i < mask.length; i++) {
            var p = origin.plus(
                    i % timeline.width(),
                    i / (timeline.width() * timeline.depth()),
                    i / timeline.width() % timeline.depth());
            if (sel.contains(p)) {
                mask[i] = true;
                n++;
            }
        }
        if (n == 0) throw new IOException(I18n.format("dimensium.reel.noOverlap"));
        return mask;
    }

    private static void patch(Minecraft mc, boolean remove) throws IOException {
        timeline.patch(mc.theWorld, origin.x(), origin.y(), origin.z(), selectionMask(), remove);
        shown = mark = -1;
        ghost = true;
        message = "";
    }

    private static void library(Minecraft mc) throws IOException {
        if (timeline == null) timeline = new ReelSession(mc.mcDataDir.toPath().resolve("blockreels"));
        if (button("refresh") || files == null) {
            files = timeline.names();
            ReelThumbnails.clear();
            packed.retainAll(files);
        }
        ImGui.sameLine();
        if (timeline.dirty()) {
            if (button("discard")) ImGui.openPopup("##reelDiscard");
            if (ImGui.beginPopup("##reelDiscard")) {
                if (button("confirmDiscard")) {
                    timeline = new ReelSession(mc.mcDataDir.toPath().resolve("blockreels"));
                    reset();
                    message = "";
                    ImGui.closeCurrentPopup();
                }
                ImGui.sameLine();
                if (ImGui.smallButton(I18n.format("dimensium.popup.conflict.cancel"))) ImGui.closeCurrentPopup();
                ImGui.endPopup();
            }
            ImGui.sameLine();
        }
        ImGui.beginDisabled(timeline.dirty());
        String selected = requestOpen;
        requestOpen = null;
        if (button("new")) {
            timeline = new ReelSession(mc.mcDataDir.toPath().resolve("blockreels"));
            reset();
        }
        if (ImGui.beginCombo("##recordings", I18n.format("dimensium.reel.library"))) {
            for (var value : files) if (ImGui.selectable(value)) selected = value;
            ImGui.endCombo();
        }
        ImGui.endDisabled();
        if (selected != null && !timeline.dirty()) {
            timeline.open(selected);
            int dot = selected.indexOf('.');
            name.set(selected.substring(0, Math.min(dot < 0 ? selected.length() : dot, 43)) + "_edit");
            reset();
            ghost = true;
            message = "";
        }
        recordings();
        ImGui.inputText("##reelName", name);
        if (timeline.size() > 0) {
            if (button("save")) {
                name.set(timeline.saveCopy(name.get()));
                files = null;
                message = I18n.format("dimensium.reel.saved");
            }
            ImGui.sameLine();
            if (timeline.dirty()) ImGui.textDisabled("*");
        }
        if (ReelSession.copied() > 0 && button("paste")) {
            timeline.pasteFrames();
            shown = mark = -1;
            message = "";
        }
        if (button("capture")) frame(mc, false, false);
        if (timeline.size() > 0) {
            ImGui.sameLine();
            if (button("replace")) frame(mc, true, false);
            if (origin != null) {
                ImGui.beginDisabled(timeline.playing() || !SelectionState.INSTANCE.hasSelection());
                boolean update = button("updateCells");
                if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.patch"));
                ImGui.sameLine();
                boolean remove = button("removeCells");
                if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.patch"));
                ImGui.endDisabled();
                if (update || remove) patch(mc, remove);
            }
        }
        if (button("record")) frame(mc, false, true);
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.recordHint"));
    }

    public static boolean transforming() {
        return motion.active() && open.get() && !DetachedWindow.TIMELINE.active();
    }

    public static boolean key(int code, int mods, boolean repeat) {
        if (recording != null
                || !open.get()
                || DetachedWindow.TIMELINE.active()
                || timeline == null
                || timeline.size() == 0) return false;
        if (!motion.active()
                && focused
                && hovered
                && mods == github.thehighcruw.dimensium.Dimensium.MOD_CTRL
                && (code == org.lwjgl.input.Keyboard.KEY_C || code == org.lwjgl.input.Keyboard.KEY_V)) {
            if (repeat) return true;
            try {
                if (code == org.lwjgl.input.Keyboard.KEY_C) {
                    int pos = timeline.index(), from = mark < 0 || mark >= timeline.size() ? pos : mark;
                    timeline.copyFrames(Math.min(pos, from), Math.max(pos, from));
                } else if (ReelSession.copied() > 0) {
                    timeline.pasteFrames();
                    shown = mark = -1;
                }
            } catch (IOException invalid) {
                message = invalid.getMessage();
            }
            return true;
        }
        if (!motion.active() && (!focused || !hovered || mods != 0)) return false;
        if (repeat) return motion.active();
        try {
            if (overStrip && dragKey < 0 && motion.timeKey(timeline, code, mark, cursor, stripLeft, stripWidth))
                return true;
            if (!motion.active() && code == org.lwjgl.input.Keyboard.KEY_I) {
                timeline.insertKey();
                shown = mark = -1;
                return true;
            }
            if (!motion.key(timeline, code, cursor)) return false;
            if (motion.active()) {
                if (!motion.timing()) ghost = true;
            } else shown = mark = -1;
        } catch (IOException invalid) {
            message = invalid.getMessage();
        }
        return true;
    }

    public static void applyTransform(Vec3DInt renderOrigin, int part) {
        if (origin == null || timeline == null || timeline.size() == 0) return;
        var delta = origin.minus(renderOrigin);
        double x = delta.x() + timeline.width() * .5,
                y = delta.y() + timeline.height() * .5,
                z = delta.z() + timeline.depth() * .5;
        io.github.crazerium.blockreel.ReelMotion.applyAround(motion.value(timeline, 0), x, y, z);
        if (part != 0) {
            var p = timeline.pivot(part);
            io.github.crazerium.blockreel.ReelMotion.applyAround(
                    motion.value(timeline, part), delta.x() + p[0], delta.y() + p[1], delta.z() + p[2]);
        }
    }

    public static boolean showBounds() {
        return bounds;
    }

    public static boolean useHistory() {
        return !DetachedWindow.TIMELINE.active() && open.get() && focused && timeline != null && timeline.size() > 0;
    }

    public static int historyIndex() {
        return timeline.historyIndex();
    }

    public static int historySize() {
        return timeline.historySize();
    }

    public static String historyLabel(int step) {
        var action = timeline.historyAction(step);
        return action == null ? null : I18n.format("dimensium.reel." + action);
    }

    public static boolean history(boolean redo) {
        if (!useHistory()) return false;
        if (recording != null || motion.active()) return true;
        try {
            timeline.step(redo);
            shown = mark = -1;
        } catch (IOException invalid) {
            message = invalid.getMessage();
        }
        return true;
    }

    private static void modeMenu(int key) throws IOException {
        int mode = timeline.interpolation(key);
        var title = I18n.format(key < 0 ? "dimensium.reel.defaultMode" : "dimensium.reel.mode");
        if (!ImGui.beginCombo(title, I18n.format("dimensium.reel." + MODES[mode]))) return;
        try {
            for (int i = 0; i < MODES.length; i++)
                if (ImGui.selectable(I18n.format("dimensium.reel." + MODES[i]), mode == i))
                    timeline.interpolation(key, i);
        } finally {
            ImGui.endCombo();
        }
    }

    private static boolean editStrip(float x, float w, float h) throws IOException {
        float mouse = ImGui.getMousePosX();
        if (ImGui.isItemHovered() && ImGui.isMouseClicked(1)) {
            timeline.seek((int) ((mouse - x) / w * timeline.duration()));
            mark = dragKey = -1;
            ImGui.openPopup("##reelInterpolation");
        }
        if (ImGui.isItemActivated() && !ImGui.getIO().getKeyShift()) {
            for (int i = 1; i < timeline.size(); i++) {
                float left = x + w * timeline.start(i) / timeline.duration();
                float size = Math.min(.56f * h, w * (timeline.start(i + 1) - timeline.start(i)) / timeline.duration());
                if (mouse < left || mouse > left + size) continue;
                dragMouse = mouse;
                dragKey = i;
                dragTick = dragStart = timeline.start(i);
                timeline.seek(dragStart);
                mark = -1;
                break;
            }
        }
        if (dragKey < 0) return false;
        if (!ImGui.isMouseDown(0)) {
            int key = dragKey;
            dragKey = -1;
            if (ImGui.isMouseReleased(0)) timeline.retime(key, dragTick);
        } else if (ImGui.isItemActive() && dragKey < timeline.size()) {
            dragTick = Math.max(
                    timeline.start(dragKey - 1) + 1,
                    Math.min(
                            timeline.start(dragKey + 1) - 1,
                            dragStart + Math.round((mouse - dragMouse) * timeline.duration() / w)));
        } else dragKey = -1;
        return true;
    }

    private static void strip() throws IOException {
        if (ImGui.smallButton(UNITS[unit] + "###reelUnit")) unit = (unit + 1) % UNITS.length;
        ImGui.sameLine();
        double factor = unit == 0 ? 1 : unit == 1 ? 20 : 1200;
        ImGui.text(String.format(
                java.util.Locale.ROOT,
                "%.3f / %.3f %s",
                timeline.tick() / factor,
                timeline.duration() / factor,
                UNITS[unit]));
        float x = ImGui.getCursorScreenPosX(), y = ImGui.getCursorScreenPosY();
        float w = Math.max(1, ImGui.getContentRegionAvailX()), h = ImGui.getFrameHeight();
        ImGui.invisibleButton("##reelFrames", w, h);
        overStrip = ImGui.isItemHovered();
        stripLeft = x;
        stripWidth = w;
        if (overStrip && !motion.active() && org.lwjgl.input.Mouse.isButtonDown(2)) {
            int delta = Math.round(ImGui.getIO().getMouseDeltaX() * timeline.duration() / w);
            timeline.seek(timeline.tick() - delta);
        }
        if (overStrip && !ImGui.isMouseDown(0)) ImGui.setTooltip(I18n.format("dimensium.reel.timing"));
        if (ImGui.isItemHovered() && ImGui.getIO().getMouseWheel() != 0) {
            int next = timeline.index() - (int) Math.signum(ImGui.getIO().getMouseWheel());
            timeline.seek(timeline.start(Math.max(0, Math.min(timeline.size() - 1, next))));
            mark = -1;
        }
        if (!motion.active() && !editStrip(x, w, h) && ImGui.isItemActive() && ImGui.isMouseDown(0)) {
            int previous = timeline.index();
            timeline.seek((int) ((ImGui.getMousePosX() - x) / w * timeline.duration()));
            if (ImGui.isItemActivated()) mark = ImGui.getIO().getKeyShift() ? previous : timeline.index();
        }
        if (mark >= timeline.size() || timeline.playing()) mark = -1;
        var draw = ImGui.getWindowDrawList();
        int frame = timeline.index();
        int first = mark < 0 ? frame : Math.min(frame, mark);
        int last = mark < 0 ? frame : Math.max(frame, mark);
        for (int i = 0; i < timeline.size(); i++) {
            float x0 = x + w * motion.boundary(timeline, i) / timeline.duration();
            float x1 = x + w * motion.boundary(timeline, i + 1) / timeline.duration();
            draw.addRectFilled(
                    x0, y, Math.max(x0 + 1, x1 - 1), y + h, i >= first && i <= last ? 0xff986233 : 0xff47382a);
            if (!motion.timing() && timeline.interpolation(i) != 0) {
                float split = x + w * (timeline.start(i) + timeline.transition(i)) / timeline.duration();
                if (split < x1 - 1) draw.addRectFilled(split, y + h * .8f, x1 - 1, y + h, 0xff7cc984);
            }
            float mid = y + h * .5f, d = Math.min(h * .28f, (x1 - x0) * .5f);
            draw.addTriangleFilled(x0, mid, x0 + d, mid - d, x0 + d, mid + d, 0xff80cdff);
            draw.addTriangleFilled(x0 + d, mid - d, x0 + 2 * d, mid, x0 + d, mid + d, 0xff80cdff);
        }
        float cursor = x + w * timeline.tick() / timeline.duration();
        draw.addLine(cursor, y, cursor, y + h, 0xffffffff, 1);
        if (dragKey >= 0) {
            float pos = x + w * dragTick / timeline.duration();
            draw.addLine(pos, y, pos, y + h, 0xff80cdff, 2);
            ImGui.setTooltip(dragTick + " t");
        }
        if (ImGui.beginPopup("##reelInterpolation")) {
            try {
                modeMenu(timeline.index());
                modeMenu(-1);
            } finally {
                ImGui.endPopup();
            }
        }
        if (button("copyRange")) timeline.copyFrames(first, last);
        ImGui.sameLine();
        ImGui.text((first + 1) + " - " + (last + 1));
    }

    private static final ImString frameName = new ImString(193);
    private static int renameFrame = -1;

    private static String timecode(int tick) {
        return unit == 0
                ? tick + " t"
                : String.format(
                        java.util.Locale.ROOT,
                        "%02d:%02d:%02d.%03d",
                        tick / 72000,
                        tick / 1200 % 60,
                        tick / 20 % 60,
                        tick % 20 * 50);
    }

    private static void frameList() throws IOException {
        if (!ImGui.collapsingHeader(I18n.format("dimensium.reel.frames"))) return;
        ImGui.beginChild("##frameRows", 0, ImGui.getFrameHeightWithSpacing() * 6, true);
        try {
            hovered |= ImGui.isWindowHovered();
            focused |= ImGui.isWindowFocused();
            int rename = -1;
            for (int i = 0; i < timeline.size(); i++) {
                ImGui.pushID(i);
                try {
                    String command = null;
                    for (int j = 0; j < 4; j++) {
                        if (ImGui.smallButton(ROW_BUTTONS[j])) command = ROW_ACTIONS[j];
                        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel." + ROW_ACTIONS[j]));
                        ImGui.sameLine();
                    }
                    if (command != null) {
                        timeline.seek(timeline.start(i));
                        timeline.edit(command, 0);
                        mark = shown = -1;
                        break;
                    }
                    String label = timeline.frameLabel(i);
                    if (ImGui.selectable(
                            (i + 1) + "  "
                                    + timecode(timeline.start(i))
                                    + "  ["
                                    + timeline.blockCount(i)
                                    + "]  "
                                    + label.replace("##", "# #")
                                    + "###frame",
                            i == timeline.index())) {
                        mark = ImGui.getIO().getKeyShift() ? timeline.index() : -1;
                        timeline.seek(timeline.start(i));
                    }
                    if (ImGui.isItemHovered()) {
                        if (ImGui.isMouseDoubleClicked(0)) rename = i;
                        ImGui.setTooltip(label);
                    }
                    if (ImGui.beginDragDropSource()) {
                        ImGui.setDragDropPayload("DM_REEL_FRAME", Integer.valueOf(i), ImGuiCond.Always);
                        ImGui.text(label);
                        ImGui.endDragDropSource();
                    }
                    if (ImGui.beginDragDropTarget()) {
                        Integer from = ImGui.acceptDragDropPayload("DM_REEL_FRAME");
                        ImGui.endDragDropTarget();
                        if (from != null && from != i) {
                            timeline.range(from, from, i - from);
                            mark = shown = -1;
                            break;
                        }
                    }
                } finally {
                    ImGui.popID();
                }
            }
            if (rename >= 0) {
                renameFrame = rename;
                frameName.set(timeline.frameLabel(rename));
                ImGui.openPopup("##nameFrame");
            }
            if (ImGui.beginPopup("##nameFrame")) {
                try {
                    if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere();
                    if (ImGui.inputText("##frameName", frameName, imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue)
                            || button("rename")) {
                        timeline.rename(renameFrame, frameName.get());
                        ImGui.closeCurrentPopup();
                    }
                } finally {
                    ImGui.endPopup();
                }
            }
        } finally {
            ImGui.endChild();
        }
    }

    private static final String[] ROW_BUTTONS = {"^", "v", "+", "x"};
    private static final String[] ROW_ACTIONS = {"left", "right", "copy", "delete"};

    private static String trackLabel(int id) {
        return id == 0
                ? I18n.format("dimensium.reel.whole")
                : id + "  " + timeline.partName(id).replace("##", "# #");
    }

    private static void tracks() throws IOException {
        int part = timeline.activePart();
        if (ImGui.beginCombo(I18n.format("dimensium.reel.target"), trackLabel(part))) {
            for (int i = 0; i <= timeline.partCount(); i++) {
                if (ImGui.selectable(trackLabel(i) + "###part" + i, part == i)) timeline.selectPart(i);
            }
            ImGui.endCombo();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.partHint"));
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * .45f);
        ImGui.inputText("##partName", partName);
        ImGui.sameLine();
        ImGui.beginDisabled(origin == null || timeline.playing() || !SelectionState.INSTANCE.hasSelection());
        boolean create = button("newPart");
        ImGui.endDisabled();
        if (create) {
            timeline.createPart(partName.get(), selectionMask());
            partName.set("");
            ghost = true;
            shown = -1;
        }
        if (timeline.activePart() == 0) return;
        if (button("removePart")) {
            timeline.removePart();
            shown = -1;
            return;
        }
        ImGui.sameLine();
        if (button("insertKey")) timeline.insertKey();
        int mode = timeline.partMode();
        if (mode >= 0) {
            ImGui.sameLine();
            if (button("removeKey")) {
                timeline.editKey(-1, timeline.tick());
                return;
            }
            if (ImGui.beginCombo(
                    I18n.format("dimensium.reel.mode") + "##part", I18n.format("dimensium.reel." + MODES[mode]))) {
                try {
                    for (int i = 0; i < MODES.length; i++)
                        if (ImGui.selectable(I18n.format("dimensium.reel." + MODES[i]), mode == i))
                            timeline.editKey(i, timeline.tick());
                } finally {
                    ImGui.endCombo();
                }
            }
            var tick = new ImInt(timeline.tick());
            if (ImGui.inputInt(
                    I18n.format("dimensium.reel.keyTick"),
                    tick,
                    1,
                    10,
                    imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue)) timeline.editKey(timeline.partMode(), tick.get());
        }
        float x = ImGui.getCursorScreenPosX(),
                y = ImGui.getCursorScreenPosY(),
                w = Math.max(1, ImGui.getContentRegionAvailX()),
                h = ImGui.getFrameHeight();
        ImGui.invisibleButton("##partKeys", w, h);
        var draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + w, y + h, 0xff33271f);
        int pick = Math.max(
                0, Math.min(timeline.duration() - 1, Math.round((ImGui.getMousePosX() - x) * timeline.duration() / w)));
        float distance = 6;
        for (int tick : timeline.partTicks()) {
            float pos = x + w * tick / timeline.duration();
            float delta = Math.abs(ImGui.getMousePosX() - pos);
            if (delta < distance) {
                distance = delta;
                pick = tick;
            }
            draw.addRectFilled(pos, y + 2, pos + 3, y + h - 2, 0xffedc87f);
        }
        float cursorX = x + w * timeline.tick() / timeline.duration();
        draw.addLine(cursorX, y, cursorX, y + h, 0xff43ceff, 2);
        if (ImGui.isItemHovered()) ImGui.setTooltip(timecode(pick));
        if (ImGui.isItemClicked(0)) timeline.seek(pick);
    }

    private static void controls() throws IOException {
        timeline.advance(System.nanoTime());
        int frame = timeline.index();
        if (ImGui.smallButton("<<")) timeline.seek(timeline.start(Math.max(0, frame - 1)));
        ImGui.sameLine();
        if (ImGui.smallButton("<")) timeline.play(-1, System.nanoTime());
        ImGui.sameLine();
        if (ImGui.smallButton("||")) timeline.play(0, System.nanoTime());
        ImGui.sameLine();
        if (ImGui.smallButton(">")) timeline.play(1, System.nanoTime());
        ImGui.sameLine();
        if (ImGui.smallButton(">>")) timeline.seek(timeline.start(Math.min(frame + 1, timeline.size() - 1)));
        ImGui.sameLine();
        ImGui.text((frame + 1) + " / " + timeline.size() + "  [" + timeline.blockCount() + "]");
        ImGui.pushID("partTracks");
        try {
            tracks();
        } finally {
            ImGui.popID();
        }
        strip();
        frameList();
        scrub[0] = timeline.tick();
        if (ImGui.sliderInt("##reelTick", scrub, 0, timeline.duration() - 1, "%d t")) timeline.seek(scrub[0]);
        ImInt length = new ImInt(timeline.ticks());
        if (ImGui.inputInt(I18n.format("dimensium.reel.duration"), length)) timeline.edit("ticks", length.get());
        for (String key : new String[] {"left", "right", "copy", "delete"}) {
            if (button(key)) {
                if (mark >= 0 && mark != timeline.index() && !"copy".equals(key)) {
                    int first = Math.min(mark, timeline.index()), last = Math.max(mark, timeline.index());
                    int delta = "left".equals(key) ? -1 : "right".equals(key) ? 1 : 0;
                    timeline.range(first, last, delta);
                    mark = delta == 0 ? -1 : timeline.index() + last - first;
                } else {
                    timeline.edit(key, 0);
                    mark = -1;
                }
                shown = -1;
            }
            if (!key.equals("delete")) ImGui.sameLine();
        }
        if (button("undo")) {
            timeline.step(false);
            shown = mark = -1;
        }
        ImGui.sameLine();
        if (button("redo")) {
            timeline.step(true);
            shown = mark = -1;
        }
        for (int i = 0; i < 3; i++) {
            if (ImGui.smallButton("GRS".substring(i, i + 1) + "##reelMotion")) {
                motion.start(timeline, i, cursor);
                ghost = true;
            }
            if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.reel.motion"));
            ImGui.sameLine();
        }
        if (button("insertKey")) {
            timeline.insertKey();
            shown = mark = -1;
        }
        ImGui.sameLine();
        if (button("resetPose")) {
            timeline.transform(null);
            shown = mark = -1;
        }
        if (motion.active()) {
            motion.update(cursor);
            ImGui.text(motion.label());
            ImGui.textWrapped(I18n.format(motion.timing() ? "dimensium.reel.timing" : "dimensium.reel.motion"));
        }
        if (ImGui.checkbox(I18n.format("dimensium.reel.show"), ghost)) ghost = !ghost;
        if (ghost) {
            ImGui.sameLine();
            if (ImGui.checkbox(I18n.format("dimensium.reel.boundsLabel"), bounds)) bounds = !bounds;
        }
        if (!ghost) return;
        if (button("anchor") || origin == null) {
            origin = CameraTarget.pastePosition(Vec3DInt.from(timeline.width(), timeline.height(), timeline.depth()));
            origin = origin.withAxis(1, Math.max(0, Math.min(origin.y(), 256 - timeline.height())));
            shown = -1;
        }
        int active = timeline.visibleFrame();
        if (shown == active) return;
        List<List<int[]>> groups = new ArrayList<>();
        for (int id = 0; id <= timeline.partCount(); id++) groups.add(new ArrayList<>());
        int[] owners = timeline.owners();
        int w = timeline.width(), d = timeline.depth();
        for (int i = 0; i < timeline.volume(); i++) {
            int id = Block.getIdFromBlock(timeline.block(active, i));
            if (id > 0)
                groups.get(owners[i])
                        .add(origin.plus(i % w, i / (w * d), i / w % d).toBlockOp(id, timeline.meta(active, i)));
        }
        previews = new ChangeProposal[groups.size()];
        for (int i = 0; i < previews.length; i++)
            previews[i] = groups.get(i).isEmpty() ? null : ChangeProposal.fromBlockList(groups.get(i));
        shown = active;
    }

    public static void render() {
        overStrip = false;
        if (!open.get()) {
            motion.cancel();
            recording = null;
            focused = hovered = false;
            ReelThumbnails.clear();
            return;
        }
        ReelThumbnails.begin();
        ImGui.setNextWindowSize(350, 440, ImGuiCond.FirstUseEver);
        boolean visible = ImGui.begin("Block Reel###reeltimeline", open);
        focused = visible && ImGui.isWindowFocused();
        hovered = visible && ImGui.isWindowHovered();
        cursor = ImGui.getMousePosX();
        if (!visible) motion.cancel();
        try {
            if (recording != null) {
                boolean stop = !visible || button("stopRecord");
                try {
                    if (recording.sample(Minecraft.getMinecraft().theWorld, stop)) shown = -1;
                } catch (IOException | RuntimeException | LinkageError invalid) {
                    recording = null;
                    throw new IOException(invalid.getMessage(), invalid);
                }
                if (stop) recording = null;
                else {
                    ImGui.sameLine();
                    ImGui.text(timeline.size() + " / 64");
                    ImGui.textWrapped(I18n.format("dimensium.reel.recordHint"));
                    return;
                }
            }
            if (visible) {
                boolean editing = motion.active();
                if (editing) motion.update(cursor);
                if (motion.active() && ImGui.isMouseClicked(1)) motion.cancel();
                if (motion.active() && hovered && ImGui.isMouseClicked(0)) {
                    motion.update(cursor);
                    motion.accept();
                    shown = mark = -1;
                }
                if (!editing && timeline != null && timeline.size() > 0 && DetachedWindow.available()) {
                    if (button(DetachedWindow.TIMELINE.active() ? "attach" : "detach"))
                        DetachedWindow.TIMELINE.toggle(
                                () -> timeline.timelineScreen(name.get(), DetachedWindow.TIMELINE::requestClose));
                    if (DetachedWindow.TIMELINE.active()) {
                        motion.cancel();
                        focused = false;
                        shown = dragKey = mark = -1;
                        files = null;
                        return;
                    }
                }
                ImGui.beginDisabled(editing);
                try {
                    library(Minecraft.getMinecraft());
                    if (timeline.size() > 0 && recording == null) controls();
                } finally {
                    ImGui.endDisabled();
                }
                if (!message.isEmpty()) ImGui.textWrapped(message);
            }
        } catch (IOException | IllegalArgumentException | com.google.gson.JsonParseException invalid) {
            message = invalid.getMessage() == null ? "Invalid recording" : invalid.getMessage();
            ImGui.textWrapped(message);
        } finally {
            ImGui.end();
        }
    }
}
