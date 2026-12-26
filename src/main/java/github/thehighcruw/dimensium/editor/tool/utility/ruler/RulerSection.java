/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.tool.utility.ruler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.freecam.FreecamState;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.ToolSection;
import github.thehighcruw.dimensium.editor.tool.utility.ruler.RulerToolState.Mode;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.Locale;

@SideOnly(Side.CLIENT)
public class RulerSection implements ToolSection {

    private final RulerToolState state;
    private int hovered = -1;
    private double since;
    private final Mode[] modes = Mode.values();
    private final ImString search = new ImString(128);
    private final ImString rename = new ImString(256);
    private final ImInt[] position = {new ImInt(), new ImInt(), new ImInt()};

    public RulerSection(RulerToolState state) {
        this.state = state;
    }

    @Override
    public void render() {
        ImGui.separator();
        ImGui.text(I18n.format("dimensium.ui.section.ruler"));
        ImGui.setNextItemWidth(Math.max(60, ImGui.getContentRegionAvailX() - ImGui.getFrameHeight() - 10));
        if (ImGui.beginCombo("##ruler_mode", I18n.format(state.mode.label))) {
            int current = -1;
            for (Mode mode : modes) {
                if (ImGui.selectable(I18n.format(mode.label), state.mode == mode)) {
                    state.pin();
                    state.mode = mode;
                }
                if (ImGui.isItemHovered()) {
                    current = mode.ordinal();
                    if (current != hovered) since = ImGui.getTime();
                    if (ImGui.getTime() - since >= DimensiumConfig.toolDescriptionDelayMs / 1000d)
                        ImGui.setTooltip(
                                I18n.format(mode == Mode.DEFAULT ? "dimensium.ui.ruler.hint" : mode.label + ".hint"));
                }
            }
            hovered = current;
            ImGui.endCombo();
        } else hovered = -1;
        ImGui.sameLine();
        if (ImGui.button("+##addGuide")) {
            var camera = FreecamState.INSTANCE.cameraEntity;
            if (camera != null) {
                var hit = RenderUtils.raycastAtCursor();
                var point =
                        hit == null || hit.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK
                                ? CameraTarget.pointAtDistance(camera, DimensiumConfig.directionalRadius)
                                : Vec3DInt.from(hit.blockX, hit.blockY, hit.blockZ);
                state.spawn(point);
            }
        }
        ImGui.textWrapped(
                I18n.format(state.mode == Mode.DEFAULT ? "dimensium.ui.ruler.hint" : state.mode.label + ".hint"));
        var pts = state.points;
        if (!pts.isEmpty()) {
            if (ImGui.button(I18n.format("dimensium.ui.ruler.undo"))) state.removeLast();
            if (ImGui.button(I18n.format("dimensium.ui.ruler.clear_points"))) {
                state.remember();
                pts.clear();
            }
            if (pts.size() >= 2) {
                ImGui.text(I18n.format("dimensium.ui.ruler.distance") + "  "
                        + String.format("%.2f", RulerToolState.distance(pts)));
                if (ImGui.button(I18n.format("dimensium.ui.ruler.pin"))) state.pin();
            }
        }
        if (ImGui.smallButton("Undo##guides")) state.step(false);
        ImGui.sameLine();
        if (ImGui.smallButton("Redo##guides")) state.step(true);
        if (state.pinned.isEmpty()) return;
        ImGui.textWrapped(I18n.format("dimensium.ruler.transform"));
        ImGui.separator();
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint("##ruler_find", I18n.format("dimensium.ruler.search"), search);
        String query = search.get().trim().toLowerCase(Locale.ROOT);
        RulerToolState.Guide remove = null;
        for (var guide : state.pinned) {
            String type = I18n.format(guide.mode.label);
            String label = guide.name.isEmpty() ? type + " " + guide.id : guide.name + " (" + type + ")";
            if (!label.toLowerCase(Locale.ROOT).contains(query)) continue;
            ImGui.pushID(guide.id);
            if (ImGui.selectable(
                    (guide.name.isEmpty() ? label : guide.name) + "###guide",
                    state.active == guide,
                    imgui.flag.ImGuiSelectableFlags.None,
                    guide.name.isEmpty() ? 0 : ImGui.calcTextSizeX(guide.name) + 4,
                    0)) state.active = state.active == guide ? null : guide;
            if (ImGui.beginPopupContextItem("renameGuide")) {
                if (ImGui.isWindowAppearing()) rename.set(guide.name);
                boolean enter = ImGui.inputText("##newName", rename, imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
                if (ImGui.button(I18n.format("dimensium.library.save")) || enter) {
                    state.remember();
                    guide.name = rename.get().trim();
                    ImGuiManager.INSTANCE.requestGlyphs(guide.name);
                    ImGui.closeCurrentPopup();
                }
                if (ImGui.button(I18n.format("dimensium.library.delete"))) {
                    remove = guide;
                    ImGui.closeCurrentPopup();
                }
                ImGui.endPopup();
            }
            if (!guide.name.isEmpty()) {
                ImGui.sameLine();
                ImGui.textDisabled("(" + type + ")");
            }
            if (state.active == guide) {
                if (ImGui.checkbox(I18n.format("dimensium.ruler.lock"), guide.locked)) {
                    state.remember();
                    guide.locked = !guide.locked;
                }
                ImGui.beginDisabled(guide.locked);
                if (guide.mode != Mode.PROTRACTOR) worldControls(guide);
                if (ImGui.smallButton(I18n.format("dimensium.library.delete"))) remove = guide;
                ImGui.endDisabled();
            }
            ImGui.popID();
        }
        if (remove != null) state.remove(remove);
        if (ImGui.button(I18n.format("dimensium.ui.ruler.remove_all"))) {
            state.remember();
            state.pinned.clear();
            state.active = null;
        }
    }

    private void worldControls(RulerToolState.Guide guide) {
        Vec3DInt center = guide.points.get(0);
        for (int i = 0; i < 3; i++) {
            int axis = DimensiumConfig.mapAxis(i);
            position[i].set(center.get(axis));
            if (ImGui.inputInt("XYZ".substring(i, i + 1), position[i])) {
                RulerToolState.INSTANCE.remember();
                int delta = position[i].get() - center.get(axis);
                for (int p = 0; p < guide.points.size(); p++) {
                    var old = guide.points.get(p);
                    guide.points.set(p, old.withAxis(axis, old.get(axis) + delta));
                }
            }
        }
        if (guide.mode == Mode.CIRCLE) {
            var radii = guide.radii.clone();
            if (ImGui.inputFloat2(I18n.format("dimensium.ruler.radii"), radii)) {
                RulerToolState.INSTANCE.remember();
                System.arraycopy(radii, 0, guide.radii, 0, 2);
                for (int i = 0; i < 2; i++) guide.radii[i] = Math.max(.5f, Math.min(30000000, guide.radii[i]));
            }
            var angles = guide.rotation.clone();
            if (ImGui.inputFloat3(I18n.format("dimensium.ruler.rotation"), angles)) {
                RulerToolState.INSTANCE.remember();
                System.arraycopy(angles, 0, guide.rotation, 0, 3);
            }
        } else ImGui.text(String.format("%.2f", RulerToolState.distance(guide.points)));
    }
}
