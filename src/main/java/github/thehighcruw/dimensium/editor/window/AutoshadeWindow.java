/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.overlay.OverlayRenderer;
import github.thehighcruw.dimensium.editor.tool.state.PaletteState;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.EditorSlider;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ToggleableWindow;
import github.thehighcruw.dimensium.editor.window.popup.PaletteBrowser;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import imgui.ImGui;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

@SideOnly(Side.CLIENT)
public class AutoshadeWindow extends ToggleableWindow {

    public static final AutoshadeWindow INSTANCE = new AutoshadeWindow();

    private static final String WINDOW_ID = "###autoshade_window";

    private static final int LIGHT_MODE_PLAYER = 0;
    private static final int LIGHT_MODE_SUN = 1;

    private boolean useSun = true;
    private final ImInt lightMode = new ImInt(LIGHT_MODE_PLAYER);
    private final float[] sunYaw = {45f};
    private final float[] sunElevation = {45f};
    private final float[] aoStrength = {0.8f};
    private final float[] giStrength = {0.2f};
    private boolean useDither = false;

    private final List<ItemStack> palette = new ArrayList<>();
    private final List<float[]> weights = new ArrayList<>();

    private final Map<String, List<ItemStack>> presets = new HashMap<>();
    private final ImString presetName = new ImString(64);

    private AutoshadeWindow() {}

    public void setOpen(boolean value) {
        open = value;
        DimensiumConfig.setWindowAutoshadeOpen(value);
    }

    public void open() {
        setOpen(true);
    }

    public void renderImGui() {
        if (!open) return;

        float scale = ImGuiManager.INSTANCE.getUIScale();
        ImBoolean pOpen = new ImBoolean(true);
        boolean visible =
                ImGui.begin(I18n.format("dimensium.op.autoshade.title") + WINDOW_ID, pOpen, ImGuiWindowFlags.None);
        captureBounds();
        if (visible && pOpen.get()) {
            if (!SelectionState.INSTANCE.hasSelection()) {
                ImGui.textDisabled(I18n.format("dimensium.ui.hint.no_selection"));
                ImGui.end();
                if (!pOpen.get()) setOpen(false);
                return;
            }

            // Sun checkbox
            ImBoolean cbSun = new ImBoolean(useSun);
            if (ImGui.checkbox(I18n.format("dimensium.op.autoshade.sun") + "##as_sun", cbSun)) useSun = cbSun.get();

            if (useSun) {
                float comboW = 160f * scale;
                ImGui.text(I18n.format("dimensium.op.autoshade.light_from") + ":");
                ImGui.sameLine();
                ImGui.setNextItemWidth(comboW);
                String[] lightModes = {
                    I18n.format("dimensium.op.autoshade.player_pos"), I18n.format("dimensium.op.autoshade.sun_angle")
                };
                ImGui.combo("##as_lightmode", lightMode, lightModes, lightModes.length);

                if (lightMode.get() == LIGHT_MODE_SUN) {
                    ImGui.setNextItemWidth(comboW);
                    EditorSlider.sliderFloat(
                            I18n.format("dimensium.ui.distort.distance_x") + "##as_yaw", sunYaw, 0f, 360f);
                    ImGui.setNextItemWidth(comboW);
                    EditorSlider.sliderFloat(
                            I18n.format("dimensium.ui.distort.distance_y") + "##as_elev", sunElevation, 0f, 90f);
                }
            }

            float sliderW = 160f * scale;
            ImGui.setNextItemWidth(sliderW);
            EditorSlider.sliderFloat(I18n.format("dimensium.op.autoshade.ao") + "##as_ao", aoStrength, 0f, 1f);
            ImGui.setNextItemWidth(sliderW);
            EditorSlider.sliderFloat(I18n.format("dimensium.op.autoshade.gi") + "##as_gi", giStrength, 0f, 1f);

            ImBoolean cbDither = new ImBoolean(useDither);
            if (ImGui.checkbox(I18n.format("dimensium.op.autoshade.dither") + "##as_dither", cbDither))
                useDither = cbDither.get();

            ImGui.separator();
            ImGui.text(I18n.format("dimensium.op.autoshade.palette"));
            if (ImGui.button(I18n.format("dimensium.palette.browse") + "##as_load")) {
                PaletteState current = new PaletteState();
                current.palette.addAll(palette);
                for (int i = 0; i < weights.size(); i++) current.setWeight(i, Math.round(100 * weights.get(i)[0]));
                PaletteBrowser.INSTANCE.open(current, category -> {
                    palette.clear();
                    weights.clear();
                    for (int i = 0; i < category.blocks.size(); i++) {
                        palette.add(category.blocks.get(i).copy());
                        weights.add(new float[] {category.weight(i) / 100f});
                    }
                });
            }

            if (!palette.isEmpty()) {
                ImGui.sameLine();
                if (ImGui.button(I18n.format("dimensium.palette.clear_items") + "##as_clear")) {
                    palette.clear();
                    weights.clear();
                }
            }
            float cellSize = 20f * scale;
            for (int i = 0; i < palette.size(); i++) {
                DeferredItemRender.placeButton("##as_pal_" + i, palette.get(i), cellSize * 0.5f, false);
                ImGui.sameLine();
                ImGui.setNextItemWidth(120f * scale);
                EditorSlider.sliderFloat("##as_w_" + i, weights.get(i), 0f, 1f);
                ImGui.sameLine();
                if (ImGui.button("X##as_rem_" + i)) {
                    palette.remove(i);
                    weights.remove(i);
                    break;
                }
            }
            if (ImGui.button(I18n.format("dimensium.op.autoshade.add_block") + "##as_add")) {
                OverlayRenderer.picker.open(stack -> {
                    palette.add(stack);
                    weights.add(new float[] {1f});
                });
            }

            ImGui.separator();
            ImGui.text(I18n.format("dimensium.op.autoshade.presets"));

            ImGui.setNextItemWidth(120f * scale);
            ImGui.inputText("##as_preset_name", presetName);
            ImGui.sameLine();
            if (ImGui.button(I18n.format("dimensium.op.autoshade.save_preset") + "##as_save")) {
                String name = presetName.get().trim();
                if (!name.isEmpty()) {
                    presets.put(name, new ArrayList<>(palette));
                }
            }

            for (Map.Entry<String, List<ItemStack>> entry : new ArrayList<>(presets.entrySet())) {
                ImGui.text(entry.getKey());
                ImGui.sameLine();
                if (ImGui.button("Load##as_load_" + entry.getKey())) {
                    palette.clear();
                    weights.clear();
                    for (ItemStack s : entry.getValue()) {
                        palette.add(s);
                        weights.add(new float[] {1f});
                    }
                }
                ImGui.sameLine();
                if (ImGui.button("Del##as_del_" + entry.getKey())) {
                    presets.remove(entry.getKey());
                    break;
                }
            }

            ImGui.separator();

            boolean canApply = !palette.isEmpty() && SelectionState.INSTANCE.hasSelection();
            if (!canApply) ImGui.beginDisabled();
            if (ImGui.button(I18n.format("dimensium.op.autoshade.do") + "##as_apply")) {
                applyAutoshade(null);
            }
            if (!canApply) ImGui.endDisabled();
        }
        ImGui.end();
        if (!pOpen.get()) setOpen(false);
    }

    boolean applyAutoshade(Runnable after) {
        SelectionState sel = SelectionState.INSTANCE;
        if (!sel.hasSelection() || palette.isEmpty()) return false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null) return false;

        Set<Long> selected = sel.getSelectedBlocks();

        // Build sun direction
        Vec3DDouble sunDir;
        if (useSun && lightMode.get() == LIGHT_MODE_SUN) {
            double yawRad = Math.toRadians(sunYaw[0]);
            double elevRad = Math.toRadians(sunElevation[0]);
            sunDir = Vec3DDouble.from(
                    Math.cos(elevRad) * Math.sin(yawRad), Math.sin(elevRad), Math.cos(elevRad) * Math.cos(yawRad));
        } else if (useSun) {
            EntityPlayer p = mc.thePlayer;
            if (p == null) return false;
            double yawRad = Math.toRadians(p.rotationYaw);
            double elevRad = Math.toRadians(-p.rotationPitch);
            sunDir = Vec3DDouble.from(
                    Math.cos(elevRad) * -Math.sin(yawRad), Math.sin(elevRad), Math.cos(elevRad) * Math.cos(yawRad));
        } else {
            sunDir = Vec3DDouble.from(0, 1, 0);
        }

        // Build cumulative weights for palette mapping
        float totalWeight = 0f;
        for (float[] w : weights) totalWeight += w[0];
        if (totalWeight <= 0f) return false;

        float[] cumulative = new float[weights.size()];
        float running = 0f;
        for (int i = 0; i < weights.size(); i++) {
            running += weights.get(i)[0] / totalWeight;
            cumulative[i] = running;
        }

        List<int[]> ops = new ArrayList<>();

        for (long key : selected) {
            SelectionState.BlockInfo info = SelectionState.unpackBlock(key);
            if (info == null || info.block() == Blocks.air) continue;

            // Compute surface normal from empty face-neighbors
            Vec3DInt coord = info.coord();
            Vec3DDouble normal = Vec3DDouble.ZERO;
            for (Vec3DInt f : BlockUtils.NEIGHBOUR_OFFSETS) {
                long neighborKey = SelectionState.pack(coord.plus(f));
                if (!selected.contains(neighborKey)) {
                    normal = normal.plus(f.toDouble());
                }
            }
            if (normal.length() > 0) normal = normal.normalize();

            // Diffuse lighting
            double diffuse = Math.max(0, normal.dot(sunDir)) * aoStrength[0];

            // Ambient occlusion: fraction of 26 neighbors that are empty in selection
            int emptyNeighbors = 0;
            for (Vec3DInt nb : BlockUtils.NEIGHBOURS_26_OFFSETS) {
                if (!selected.contains(SelectionState.pack(coord.plus(nb)))) {
                    emptyNeighbors++;
                }
            }
            double ao = (double) emptyNeighbors / BlockUtils.NEIGHBOURS_26_OFFSETS.length;

            double shade = diffuse + (1.0 - diffuse) * giStrength[0] * ao;
            shade = Math.max(0.0, Math.min(1.0, shade));

            // Map shade to palette block
            int paletteIdx = palette.size() - 1;
            for (int i = 0; i < cumulative.length; i++) {
                if (shade <= cumulative[i]) {
                    paletteIdx = i;
                    break;
                }
            }

            ItemStack chosenStack = palette.get(paletteIdx);
            Block chosenBlock = Block.getBlockFromItem(chosenStack.getItem());
            if (chosenBlock == null) continue;
            int[] row = github.thehighcruw.dimensium.editor.history.TileMaterial.palette(coord, chosenStack);
            if (row == null) {
                github.thehighcruw.dimensium.editor.overlay.StatusBar.INSTANCE.showMessage(
                        "dimensium.work.tile_archive");
                return false;
            }
            ops.add(row);
        }

        return BlockSender.submitOperator(ops, I18n.format("dimensium.op.autoshade.do"), after);
    }
}
