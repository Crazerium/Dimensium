/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.overlay;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.DimensiumEditorMode;
import github.thehighcruw.dimensium.editor.freecam.CameraTarget;
import github.thehighcruw.dimensium.editor.handler.EditorWork;
import github.thehighcruw.dimensium.editor.history.ClientEditHistory;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMask;
import github.thehighcruw.dimensium.editor.tool.mask.ToolMaskRegistry;
import github.thehighcruw.dimensium.editor.tool.selecting.magic.MagicSelectToolState;
import github.thehighcruw.dimensium.editor.tool.state.ClipboardPlacementState;
import github.thehighcruw.dimensium.editor.window.BrushLimits;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.popup.SettingsModal;
import github.thehighcruw.dimensium.editor.window.viewport.ViewportRegistry;
import github.thehighcruw.dimensium.shared.BlockSender;
import github.thehighcruw.dimensium.shared.SelectionState;
import github.thehighcruw.dimensium.shared.math.Vec3DDouble;
import github.thehighcruw.dimensium.shared.math.Vec3DInt;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import github.thehighcruw.dimensium.shared.util.WorldUtils;
import github.thehighcruw.dimensium.tool.ChangeProposal;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;

@SideOnly(Side.CLIENT)
public final class StatusBar {

    public static final StatusBar INSTANCE = new StatusBar();

    private static final int FLAGS = ImGuiWindowFlags.NoDecoration
            | ImGuiWindowFlags.NoInputs
            | ImGuiWindowFlags.NoNav
            | ImGuiWindowFlags.NoMove
            | ImGuiWindowFlags.NoBringToFrontOnFocus
            | ImGuiWindowFlags.NoFocusOnAppearing
            | ImGuiWindowFlags.NoScrollbar
            | ImGuiWindowFlags.NoScrollWithMouse;

    private static final float PAD_V = 3f;
    private static final float PAD_H = 8f;

    /** Actual rendered height in physical pixels, captured each frame. Zero before first frame. */
    private float renderedHeight = 0f;

    private String message;
    private long messageUntil;
    private boolean warning;
    private String heldWarning;

    public void clearWarning() {
        heldWarning = null;
        if (warning) {
            message = null;
            warning = false;
        }
    }

    private String chord(net.minecraft.client.settings.KeyBinding binding, int mods) {
        return SettingsModal.INSTANCE.buttonName(binding.getKeyCode(), mods | Dimensium.MOD_SHIFT);
    }

    static boolean useViewport(boolean enabled, float width, float height) {
        return enabled && width >= 100 && height >= 48;
    }

    private boolean warningWindow(float sw, float sh, float barH, String notice) {
        var vp = ViewportRegistry.INSTANCE.active();
        float width = Math.min(sw, vp == null ? sw : vp.contentW);
        if (!useViewport(DimensiumConfig.viewportWarnings, width, vp == null ? sh - barH : vp.contentH)) return false;
        float x = vp == null ? 0 : vp.contentX,
                y = vp == null ? sh - barH : Math.min(sh - barH, vp.contentY + vp.contentH);
        ImGui.setNextWindowPos(x + width * .5f, y - 4, imgui.flag.ImGuiCond.Always, .5f, 1f);
        ImGui.setNextWindowSize(Math.min(width - 4, ImGui.calcTextSizeX(notice) + 70), 0);
        ImGui.begin(
                "##dimensium_warning",
                ImGuiWindowFlags.NoDecoration
                        | ImGuiWindowFlags.NoFocusOnAppearing
                        | ImGuiWindowFlags.NoNav
                        | ImGuiWindowFlags.AlwaysAutoResize);
        if (ImGui.smallButton("x##dismiss")) clearWarning();
        else {
            ImGui.sameLine();
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, .8f, .4f, 1f);
            ImGui.textWrapped(notice);
            ImGui.popStyleColor();
        }
        ImGui.end();
        return true;
    }

    static boolean isWarning(String key) {
        return key.contains(".error")
                || key.contains("invalid")
                || key.contains("unsupported")
                || key.contains("unloaded")
                || key.contains("missing")
                || key.contains("rejected")
                || key.contains("conflict")
                || key.contains("failed")
                || key.contains("special_transform")
                || key.contains("tile_archive")
                || switch (key) {
                    case "dimensium.work.tile_retry",
                            "dimensium.terrain.blocked",
                            "dimensium.terrain.full",
                            "dimensium.terrain.refused",
                            "dimensium.work.cpu_at",
                            "dimensium.work.bound_device_at",
                            "dimensium.work.nbt_limit_at",
                            "dimensium.work.nbt_reverted",
                            "dimensium.work.reverted",
                            "dimensium.stack.limit",
                            "dimensium.stack.overlap",
                            "dimensium.stack.mask_changed",
                            "dimensium.stack.remote_mask",
                            "dimensium.stack.skipped",
                            "dimensium.stack.empty",
                            "dimensium.mirror.invalid",
                            "dimensium.move.masked",
                            "dimensium.move.invalid",
                            "dimensium.move.skipped",
                            "dimensium.obj.limit",
                            "dimensium.work.filtered",
                            "dimensium.clipboard.unavailable",
                            "dimensium.stamp.limit",
                            "dimensium.stamp.overlap",
                            "dimensium.clipboard.too_large",
                            "dimensium.clipboard.height",
                            "dimensium.clipboard.box_height",
                            "dimensium.stamp.approximate" -> true;
                    default -> false;
                };
    }

    public void showOmissions(ClipboardPlacementState placement) {
        if (placement.offsets.isEmpty()) showMessage("dimensium.clipboard.unavailable", placement.missingTiles);
        else showMessage("dimensium.clipboard.missingTiles", placement.remainingGaps(), placement.report.reset());
    }

    public void showMessage(String key, Object... args) {
        message = I18n.format(key, args);
        warning = isWarning(key);
        if (key.startsWith("dimensium.work.unsupported"))
            message += " "
                    + I18n.format(
                            "dimensium.work.force_hint",
                            chord(Dimensium.actionCopy, Dimensium.actionCopyMods),
                            chord(Dimensium.actionCut, Dimensium.actionCutMods),
                            SettingsModal.INSTANCE.shortcut("dimensium.settings.keybind.forceDelete"));
        if (warning) heldWarning = DimensiumConfig.stickyWarnings ? message : null;
        messageUntil = System.nanoTime() + (long) (DimensiumConfig.statusSeconds * 1_000_000_000L);
    }

    /** Height in physical pixels — used by callers to shrink the dock area. */
    public float height() {
        return renderedHeight;
    }

    public void render(int sw, int sh) {
        float scale = ImGuiManager.INSTANCE.getUIScale();
        float padH = PAD_V * scale;
        float padW = PAD_H * scale;

        // Size: use renderedHeight if known, else ImGui's frame height as bootstrap estimate.
        float barH = renderedHeight > 0 ? renderedHeight : ImGui.getFrameHeight();

        if (!DimensiumConfig.stickyWarnings) heldWarning = null;
        boolean visible = System.nanoTime() < messageUntil;
        String notice = heldWarning != null ? heldWarning : warning && visible ? message : null;
        boolean inline = notice != null && !warningWindow(sw, sh, barH, notice);
        ImGui.setNextWindowPos(0, sh - barH);
        ImGui.setNextWindowSize(sw, barH);
        ImGui.pushStyleColor(ImGuiCol.WindowBg, 0.13f, 0.13f, 0.13f, 1.0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, padW, padH);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f);
        ImGui.begin("##status_bar", inline ? FLAGS & ~ImGuiWindowFlags.NoMouseInputs : FLAGS);

        renderedHeight = ImGui.getWindowHeight();

        int pending = BlockSender.pendingCount();
        var drag = ChangeProposal.getActiveDrag();
        boolean staged = drag != null && !drag.proposed.isEmpty();
        if (inline) {
            if (ImGui.smallButton("x##dismiss")) clearWarning();
            ImGui.sameLine();
            ImGui.textColored(1f, 0.8f, 0.4f, 1f, notice);
            if (ImGui.isItemHovered()) ImGui.setTooltip(notice);
        } else if (EditorWork.active() || ClientEditHistory.INSTANCE.busy() || pending > 0 || staged) {
            String progress = EditorWork.active()
                    ? I18n.format("dimensium.work.preparing") + "  " + EditorWork.progress()
                    : ClientEditHistory.INSTANCE.busy()
                            ? ClientEditHistory.INSTANCE.progressText()
                            : pending > 0
                                    ? I18n.format("dimensium.work.waiting", pending)
                                    : I18n.format("dimensium.work.staged", drag.proposed.size());
            ImGui.setCursorPosX(Math.max(padW, sw - padW - ImGui.calcTextSizeX(progress)));
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, progress);
        } else if (!warning && visible && message != null) {
            ImGui.textColored(1f, 0.8f, 0.4f, 1f, message);
        } else {
            if (ClientEditHistory.INSTANCE.showCompletion())
                ImGui.textDisabled(ClientEditHistory.INSTANCE.progressText());
            else renderContents(scale);
        }

        ImGui.end();
        ImGui.popStyleVar(2);
        ImGui.popStyleColor();
    }

    private static void renderContents(float scale) {
        float dimColor = 0.5f;
        float sep = 14f * scale;

        // ── Tool ─────────────────────────────────────────────────────────────
        String toolName = I18n.format(DimensiumEditorMode.INSTANCE.getSelectedTool().label);
        if (MagicSelectToolState.INSTANCE.picking) toolName = I18n.format("dimensium.magic_compare.pick");
        else if (OverlayRenderer.picker.pickingWorld()) toolName = I18n.format("dimensium.status.picker");
        else if (BrushLimits.restricted() && SelectionState.INSTANCE.hasSelection())
            toolName += " (" + I18n.format("dimensium.status.limited") + ")";
        ImGui.text(toolName);

        divider(sep);

        // ── Selection ────────────────────────────────────────────────────────
        SelectionState sel = SelectionState.INSTANCE;
        if (sel.hasSelection()) {
            int w = sel.width(), h = sel.height(), d = sel.depth();
            int n = sel.size();
            ImGui.text(w + "×"
                    + h
                    + "×"
                    + d
                    + "  "
                    + n
                    + " blk"
                    + (ViewState.INSTANCE.showSelection
                            ? ""
                            : " (" + I18n.format("dimensium.select.hiddenLabel") + ")"));
        } else {
            ImGui.pushStyleColor(ImGuiCol.Text, dimColor, dimColor, dimColor, 1f);
            ImGui.text(I18n.format("dimensium.status.no_selection"));
            ImGui.popStyleColor();
        }

        divider(sep);

        // ── Clipboard ────────────────────────────────────────────────────────
        if (sel.clipboard != null) {
            ImGui.text(I18n.format("dimensium.status.clipboard") + " "
                    + sel.clipDim.x()
                    + "×"
                    + sel.clipDim.y()
                    + "×"
                    + sel.clipDim.z());
        } else {
            ImGui.pushStyleColor(ImGuiCol.Text, dimColor, dimColor, dimColor, 1f);
            ImGui.text(I18n.format("dimensium.status.no_clipboard"));
            ImGui.popStyleColor();
        }

        divider(sep);

        // ── Tool mask ────────────────────────────────────────────────────────
        ToolMask mask = ToolMaskRegistry.INSTANCE.getActiveMask();
        if (mask != null) {
            ImGui.pushStyleColor(ImGuiCol.Text, 0.55f, 0.85f, 1.0f, 1f);
            ImGui.text(I18n.format("dimensium.status.mask") + " " + mask.getName());
            ImGui.popStyleColor();
        } else {
            ImGui.pushStyleColor(ImGuiCol.Text, dimColor, dimColor, dimColor, 1f);
            ImGui.text(I18n.format("dimensium.status.no_mask"));
            ImGui.popStyleColor();
        }

        divider(sep);

        // ── Camera XYZ ───────────────────────────────────────────────────────
        EntityLivingBase cam = Minecraft.getMinecraft().renderViewEntity;
        if (cam != null) {
            Vec3DInt camPos = Vec3DInt.floor(Vec3DDouble.from(cam.posX, cam.posY, cam.posZ));
            ImGui.text(camPos.x() + ", " + camPos.y() + ", " + camPos.z());
        }

        divider(sep);

        // ── Undo history ──────────────────────────────────────────────────────
        ClientEditHistory hist = ClientEditHistory.INSTANCE;
        ClipboardPlacementState preview = ClipboardPlacementState.INSTANCE;
        String undoAction = preview.active ? preview.stepName(preview.currentStep()) : hist.peekUndoName();
        if (undoAction != null) {
            ImGui.pushStyleColor(ImGuiCol.Text, dimColor + 0.1f, dimColor + 0.1f, dimColor + 0.1f, 1f);
            ImGui.text(I18n.format("dimensium.status.undo") + " " + undoAction);
            ImGui.popStyleColor();
        } else {
            ImGui.pushStyleColor(ImGuiCol.Text, dimColor, dimColor, dimColor, 1f);
            ImGui.text(I18n.format("dimensium.status.no_undo"));
            ImGui.popStyleColor();
        }
        renderHover(sep);
    }

    private static void renderHover(float sep) {
        var world = Minecraft.getMinecraft().theWorld;
        if (world == null) return;
        var hit = RenderUtils.raycastAtCursor();
        var paste = ClipboardPlacementState.INSTANCE;
        var previewHit = paste.active && paste.showPreview && paste.preview != null
                ? CameraTarget.previewHit(paste.preview, hit)
                : null;
        var pos = previewHit == null ? null : previewHit.position();
        if (pos == null
                && (hit == null || hit.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK))
            return;
        var data = pos == null ? null : paste.preview.proposed.get(ChangeProposal.packKey(pos));
        Block block = data == null ? world.getBlock(hit.blockX, hit.blockY, hit.blockZ) : Block.getBlockById(data[0]);
        if (block == null || block == Blocks.air) return;
        var part = previewHit == null ? null : previewHit.part();
        int meta = data == null ? 0 : data[1];
        String host = Block.blockRegistry.getNameForObject(block);
        if (part != null && part.material() != null && !part.material().isEmpty()) {
            Block material = Block.getBlockFromName(part.material());
            if (material != null && material != Blocks.air) {
                block = material;
                meta = part.meta();
            }
        }
        String id = Block.blockRegistry.getNameForObject(block);
        String label = id;
        try {
            var stack = data == null
                    ? WorldUtils.blockStackFromMop(world, hit)
                    : new net.minecraft.item.ItemStack(block, 1, meta);
            label = stack != null ? stack.getDisplayName() : block.getLocalizedName();
        } catch (RuntimeException ignored) {
            // Some modded blocks don't have a usable item for their world metadata.
        }
        divider(sep);
        ImGui.textUnformatted(label == null ? "?" : label);
        if (DimensiumConfig.hoveredMod && id != null && id.contains(":")) {
            String mod = id.substring(0, id.indexOf(':'));
            var owner = Loader.instance().getIndexedModList().get(mod);
            ImGui.sameLine();
            ImGui.textDisabled("(" + (owner == null ? mod : owner.getName()) + ")");
        }
        ImGui.sameLine();
        if (pos != null) {
            String detail = part != null && part.rgb() >= 0 ? String.format(" #%06X", part.rgb() & 0xffffff) : "";
            if (part != null && !java.util.Objects.equals(host, id)) detail += " [" + host + "]";
            ImGui.textUnformatted(id + ":" + meta + detail + "  " + pos.x() + ", " + pos.y() + ", " + pos.z());
        } else ImGui.text(hit.blockX + ", " + hit.blockY + ", " + hit.blockZ);
    }

    private static void divider(float sep) {
        ImGui.sameLine(0, sep);
        ImGui.pushStyleColor(ImGuiCol.Text, 0.35f, 0.35f, 0.35f, 1f);
        ImGui.text("|");
        ImGui.popStyleColor();
        ImGui.sameLine(0, sep);
    }
}
