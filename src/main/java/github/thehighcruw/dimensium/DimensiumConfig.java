/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium;

import com.gtnewhorizon.gtnhlib.config.Config;
import com.gtnewhorizon.gtnhlib.config.ConfigurationManager;
import org.lwjgl.input.Keyboard;

@Config(modid = Dimensium.MODID)
public class DimensiumConfig {

    @Config.Comment("Teleport to camera on editor exit")
    public static boolean exitAtCamera = true;

    @Config.Comment("Keep settings open after Apply")
    public static boolean keepSettings = false;

    @Config.Comment("Apply Edit / Move Selection on release")
    public static boolean commitSelectionDrag = true;

    @Config.Comment("Ctrl+D clears selection")
    public static boolean clearSelectionShortcut = true;

    @Config.Comment("Ctrl+D clears a Path draft")
    public static boolean clearPathShortcut = true;

    @Config.Comment("G / R / S in selection tools")
    public static boolean selectionTransforms = false;

    @Config.Comment("S scales instead of moving backward")
    public static boolean scaleOverridesMotion = true;

    @Config.Comment("Commit a Move after a handle drag or a valid numeric transform")
    public static boolean moveAutoConfirm = true;

    @Config.Comment("Start Box Select with RMB in an empty Move tool.")
    public static boolean moveBox = true;

    @Config.Comment("Keep the active G/R/S handles until the end of the drag.")
    public static boolean keepTransformHandles = true;

    @Config.Comment("Allow resampling of captured tiles with the nearest supported orientation")
    public static boolean approximateTiles;

    @Config.Comment("Re-submit a known signed archive once if the server lost its snapshot. The user retries the edit.")
    public static boolean recoverTileArchives = true;

    @Config.Comment("Enable additional decorative tiles from extraTileBlocks. Both peers must opt in.")
    public static boolean extraDecorations;

    @Config.Comment(
            "Operator-only snapshot fallback for unknown tile classes. Opt in on both sides. Test copies in a backup first.")
    public static boolean trustedTileNbt;

    @Config.Comment(
            "Server limit in KiB for uncompressed tile data per chunk, including existing tiles. Excludes entities and terrain.")
    @Config.RangeInt(min = 64, max = 16384)
    public static int editChunkNbtKiB = 4096;

    @Config.Comment(
            "Operator fallback for tested, EMPTY inventory or tank blocks. Server-side comma-separated registry names. Requires trustedTileNbt.")
    public static String trustedEmptyContainers = "";

    @Config.Comment(
            "Full machine NBT including contents, Creative operators only. Requires trustedTileNbt. Comma-separated exact block registry names for supported AE2 or independent tiles, registry:name@mID for GT machines, controllers, hatches and pipes. Empty disables.")
    public static String trustedMachineBlocks = "";

    @Config.Comment(
            "Optional server rules for unknown tiles only. Forge sides 0..5 or names. Comma-separated mod:block=facing|nested/side|ports[]/side|axis@vector|ports@mask|colors@sides. Grants no permissions.")
    public static String tileDirectionFields = "";

    @Config.Comment(
            "Comma-separated registry names of tested decorative blocks. No wildcards. Also configure on the server.")
    public static String extraTileBlocks = "";

    @Config.Comment(
            "Additional tested cosmetic field names on extraTileBlocks only. Comma-separated mod:block=finish|trim. No wildcards. Both sides must opt in.")
    public static String extraVisualFields = "";

    public static boolean clearAfterMove = false;

    @Config.Comment("Stay in Move after a successful operation. When disabled, return to Box Select.")
    public static boolean keepMoving = true;

    @Config.Comment("Show the experimental MiEx export in Operations.")
    public static boolean enableMiEx;

    @Config.Comment("Also write a standalone OBJ, its textures and Blender scripts when exporting to MiEx.")
    public static boolean miexIncludeObj;

    @Config.Comment(
            "Default to partial copies and placements. Allow forced plain edits after a server backup for creative operators.")
    public static boolean forceErase;

    @Config.Comment("Allow incomplete blueprints and safe default fixtures without confirming omissions each time.")
    public static boolean partialBlueprints;

    public static boolean partialByDefault() {
        return forceErase || partialBlueprints;
    }

    @Config.Comment("Omit covered faces of selected opaque cubes and rectangular LittleTiles parts in OBJ exports.")
    public static boolean optimisedExport = true;

    public static boolean openAfterExport;
    public static String metallicBlocks = "";

    @Config.Comment("Minimum emission of coil blocks in OBJ exports. Zero keeps native emission.")
    @Config.RangeInt(min = 0, max = 15)
    public static int coilEmission;

    @Config.Comment("Use transmissive materials for glass in Blender imports.")
    public static boolean exportGlass;

    @Config.Comment(
            "Ticks of visible lamp and smoke activity to capture at the end of OBJ export. Zero disables capture.")
    @Config.RangeInt(min = 0, max = 600)
    public static int exportEffectTicks;

    @Config.Comment("Export a local vanilla redstone circuit for Blender simulation in addition to recorded effects.")
    public static boolean exportRedstoneCircuit;

    public static boolean playReelPreviews;

    @Config.Comment("Opacity multiplier for water textures in model exports.")
    @Config.RangeFloat(min = 0f, max = 1f)
    public static float exportWaterOpacity = .65f;

    public static boolean countStampOnce;
    public static boolean countPathOnce;

    @Config.Comment("Build placement geometry immediately. This can stall large transforms.")
    public static boolean immediatePreviews;

    @Config.Comment("Show warnings above the viewport instead of replacing the status bar.")
    public static boolean viewportWarnings = true;

    public static boolean stickyWarnings = true;

    @Config.RangeFloat(min = 0.5f, max = 30f)
    public static float statusSeconds = 3f;

    public static boolean deselectAfterStack;
    public static boolean showMeasurements;

    @Config.RangeInt(min = 1, max = 4096)
    public static int stampOffsetLimit = 100;

    public static boolean rmbConfirmPaste = true;
    public static boolean cancelOperatorShortcut;

    @Config.Comment("Apply an active selection operation before a different, non-conflicting operator shortcut.")
    public static boolean chainOperators;

    @Config.Comment("Also submit the sole open block operator when switching shortcuts. Changes the world.")
    public static boolean chainBlockOperators;

    public static boolean hideOnScreenshot;
    public static boolean swapCameraDrag;

    @Config.Comment("Zoom toward the numpad view target")
    public static boolean zoomToView = true;

    public static boolean arrowsFaceCamera = true;
    public static boolean blueprintMiniatures = true;
    public static boolean fineNumpadTurns;
    public static boolean orbitExitsOrtho;

    @Config.RangeFloat(min = -256f, max = 16f)
    public static float orthoNear = 0.01f;

    @Config.RangeInt(min = 32, max = 4096)
    public static int orthoFar = 512;

    @Config.Comment("Show hovered block mod in status bar")
    public static boolean hoveredMod = false;

    @Config.Comment("Show mirror planes")
    public static boolean showMirrorPlane = true;

    @Config.Comment("Fit planes to the mirrored object")
    public static boolean fitMirrorPlane = true;

    @Config.Comment("One undo step per freehand selection stroke")
    public static boolean groupFreehand = true;

    @Config.Comment("History progress bar height as a fraction of text height")
    @Config.RangeFloat(min = 0.1f, max = 3f)
    public static float progressBarHeight = 0.45f;

    public static boolean syncMaskEditor = true;
    public static boolean selectAfterModelling;

    @Config.RangeInt(min = 0, max = 3)
    public static int keyPressCorner = 0;

    @Config.RangeInt(min = 1, max = 100)
    public static int mirrorSize = 5;

    @Config.RangeInt(min = 1, max = 256)
    public static int pickerColumnLimit = 21;

    @Config.RangeInt(min = 1, max = 100)
    public static int paletteHistoryMax = 10;

    @Config.RangeInt(min = 1, max = 100)
    public static int paletteHistory = 5;

    @Config.RangeInt(min = 5000)
    public static int blueprintPreviewMax = 500000;

    @Config.RangeInt(min = 5000)
    public static int blueprintPreviewLimit = 100000;

    @Config.Comment("Editor language code, blank to follow Minecraft. Add translations in config/dimensium/lang.")
    public static String editorLanguage = "";

    @Config.Comment("Player body follows editor camera")
    public static boolean followCamera = false;

    @Config.Comment("Remember last tool")
    public static boolean rememberTool = true;

    @Config.Comment("Center history conflicts vertically")
    public static boolean centerConflict = true;

    @Config.Comment("Show key presses")
    public static boolean showPressedKeys = false;

    @Config.Comment("Gizmo size up close")
    @Config.RangeFloat(min = 0.1f, max = 5f)
    public static float gizmoNear = 1f;

    @Config.Comment("Gizmo size at a distance")
    @Config.RangeFloat(min = 0.1f, max = 5f)
    public static float gizmoFar = 1f;

    @Config.Comment("Gizmo hit radius")
    @Config.RangeFloat(min = 1f, max = 5f)
    public static float gizmoHit = 1f;

    @Config.Comment("Directional camera radius")
    @Config.RangeInt(min = 1, max = 10000)
    public static int directionalRadius = 20;

    @Config.Comment("Confirm Stack on release")
    public static boolean stackConfirmRelease = true;

    @Config.Comment("Live preview copy limit")
    @Config.RangeInt(min = 1, max = 1024)
    public static int stackPreviewCopies = 32;

    @Config.Comment("Manual input delay (s)")
    @Config.RangeFloat(min = 0.1f, max = 5f)
    public static float stackDelay = 1f;

    @Config.Comment("Disable Ctrl + left click to subtract")
    public static boolean blockCtrlSelect = false;

    @Config.Comment("Disable Ctrl + left click to invert")
    public static boolean blockCtrlSculpt = false;

    @Config.Comment("Point distance from camera")
    @Config.RangeInt(min = 1, max = 10000)
    public static int pathRadius = 20;

    @Config.Comment("Random stamp offset limits on a path.")
    public static int pathPositionMin = -100, pathPositionMax = 100;
    @Config.Comment("Random stamp scale limits on a path.")
    public static int pathScaleMin = -256, pathScaleMax = 256;

    @Config.Comment("Show hotbar above inventory")
    public static boolean hotbarFirst = true;

    @Config.Comment("Block columns")
    @Config.RangeInt(min = 1, max = 256)
    public static int pickerColumns = 9;

    @Config.RangeInt(min = 0, max = 2)
    public static int axisConvention = 0;

    // Swap labels only. The Minecraft world and serialized coordinates always use Y up.
    public static int mapAxis(int axis) {
        int up = axisConvention == 1 ? 2 : axisConvention == 2 ? 0 : 1;
        return axis == 1 ? up : axis == up ? 1 : axis;
    }

    public static void resetBindings() {
        defaultBindings();
        save();
    }

    public static void defaultBindings() {
        keyToolSelect = Keyboard.KEY_B;
        modsToolSelect = 0;
        keyToolDraw = Keyboard.KEY_G;
        modsToolDraw = 0;
        keyToolNoise = Keyboard.KEY_O;
        modsToolNoise = 0;
        keyToolSmooth = Keyboard.KEY_U;
        modsToolSmooth = 0;
        keyToolExtrude = Keyboard.KEY_Z;
        modsToolExtrude = 0;
        keyToolPointer = Keyboard.KEY_NONE;
        modsToolPointer = 0;
        keyToolMagicSelect = Keyboard.KEY_M;
        modsToolMagicSelect = 0;
        keyToolFreehandSelect = Keyboard.KEY_N;
        modsToolFreehandSelect = 0;
        keyToolLassoSelect = Keyboard.KEY_L;
        modsToolLassoSelect = 0;
        keyToolSculptDraw = Keyboard.KEY_NONE;
        modsToolSculptDraw = 0;
        keyToolShape = Keyboard.KEY_NONE;
        modsToolShape = 0;
        keyToolStamp = Keyboard.KEY_NONE;
        modsToolStamp = 0;
        keyToolFill = Keyboard.KEY_NONE;
        modsToolFill = 0;
        keyToolPainter = Keyboard.KEY_P;
        modsToolPainter = 0;
        keyToolRock = Keyboard.KEY_H;
        modsToolRock = 0;
        keyToolGradient = Keyboard.KEY_NONE;
        modsToolGradient = 0;
        keyToolMove = Keyboard.KEY_NONE;
        modsToolMove = 0;
        keyToolPath = Keyboard.KEY_NONE;
        modsToolPath = 0;
        keyToolElevation = Keyboard.KEY_E;
        modsToolElevation = 0;
        keyToolDistort = Keyboard.KEY_NONE;
        modsToolDistort = 0;
        keyToolWeld = Keyboard.KEY_J;
        modsToolWeld = 0;
        keyToolMelt = Keyboard.KEY_K;
        modsToolMelt = 0;
        keyToolRoughen = Keyboard.KEY_NONE;
        modsToolRoughen = 0;
        keyToolShatter = Keyboard.KEY_NONE;
        modsToolShatter = 0;
        keyToolRuler = Keyboard.KEY_NONE;
        modsToolRuler = 0;
        keyToolModelling = Keyboard.KEY_NONE;
        modsToolModelling = 0;
        keyToolModify = Keyboard.KEY_NONE;
        modsToolModify = 0;
        keyActionUndo = Keyboard.KEY_Z;
        modsActionUndo = 1;
        keyActionRedo = Keyboard.KEY_Y;
        modsActionRedo = 1;
        keyActionCopy = Keyboard.KEY_C;
        modsActionCopy = 1;
        keyActionCut = Keyboard.KEY_X;
        modsActionCut = 1;
        keyActionPaste = Keyboard.KEY_V;
        modsActionPaste = 1;
        keyActionFocus = Keyboard.KEY_DECIMAL;
        modsActionFocus = 0;
        keyActionFill = Keyboard.KEY_F;
        modsActionFill = 1;
        keyActionErase = Keyboard.KEY_DELETE;
        modsActionErase = 0;
        keyActionConfirm = Keyboard.KEY_RETURN;
        modsActionConfirm = 0;
        keyActionSaveBlueprint = Keyboard.KEY_P;
        modsActionSaveBlueprint = 1;
        keyActionBlueprintBrowser = Keyboard.KEY_B;
        modsActionBlueprintBrowser = 1;
        keyActionSettings = Keyboard.KEY_PERIOD;
        modsActionSettings = 1;
        keyGizmoNudgeForward = Keyboard.KEY_UP;
        modsGizmoNudgeForward = 0;
        keyGizmoNudgeBackward = Keyboard.KEY_DOWN;
        modsGizmoNudgeBackward = 0;
        keyGizmoNudgeRight = Keyboard.KEY_RIGHT;
        modsGizmoNudgeRight = 0;
        keyGizmoNudgeLeft = Keyboard.KEY_LEFT;
        modsGizmoNudgeLeft = 0;
        keyGizmoNudgeUp = Keyboard.KEY_PRIOR;
        modsGizmoNudgeUp = 0;
        keyGizmoNudgeDown = Keyboard.KEY_NEXT;
        modsGizmoNudgeDown = 0;
        sidebarBindings = "";
        Dimensium.applyKeybinds();
    }

    @Config.Comment(
            "Maximum side length (per dimension) of a selection that can be copied. Sparse storage — only non-air blocks are held in memory.")
    @Config.RangeInt(min = 1, max = 4096)
    public static int maxCopyVolume = 512;

    @Config.Comment("Maximum number of new blocks in one Stack operation.")
    @Config.RangeInt(min = 1000, max = 16777216)
    public static int maxStackBlocks = 1048576;

    @Config.Comment("Maximum emitted cells per Stamp stroke or Path before overlap filtering.")
    @Config.RangeInt(min = 1000, max = 16777216)
    public static int maxStampBlocks = 1048576;

    @Config.Comment("Stop extending a held Extrude stroke above this many face blocks times layers.")
    @Config.RangeInt(min = 1600000, max = 16777216)
    public static int maxExtrudeBlocks = 2000000;

    @Config.Comment("Maximum brush radius.")
    @Config.RangeInt(min = 1, max = 100)
    public static int maxBrushRadius = 100;

    @Config.Comment(
            "Maximum raycast distance in blocks for all editor tools (block picking, brush preview, selection).")
    @Config.RangeInt(min = 64, max = 4096)
    public static int raycastDistance = 1024;

    @Config.Comment(
            "Near-clip offset in blocks applied to the raycast start to avoid hitting the block the camera is inside.")
    @Config.RangeFloat(min = 0.01f, max = 1.0f)
    public static float raycastNearClip = 0.1f;

    @Config.Comment("Ghost-block count threshold above which the shape preview falls back to bounding-box rendering.")
    @Config.RangeInt(min = 1000, max = 500000)
    public static int maxGhostBlocks = 100000;

    @Config.Comment("Maximum number of blocks placed per smear step before the operation is cut off.")
    @Config.RangeInt(min = 1024, max = 1048576)
    public static int smearBlockCap = 65536;

    @Config.Comment("Per-block selection rendering switches to bounding-box outline above this count.")
    @Config.RangeInt(min = 256, max = 500000)
    public static int maxSelectionRenderBlocks = 100000;

    @Config.Comment("Maximum on-disk size of the per-player editing history, in megabytes.")
    @Config.RangeInt(min = 1, max = 1024)
    public static int editHistoryMaxMb = 10;

    @Config.Comment("ImGui UI scale factor.")
    @Config.RangeFloat(min = 0.5f, max = 3.0f)
    public static float uiScale = 1.0f;

    @Config.Comment("Editor theme, either a built-in name or a directory under dimensium/themes.")
    public static String editorTheme = "Dimensium";

    @Config.Comment("Keep the editor open without opening the pause menu when Minecraft loses focus (Alt+Tab).")
    public static boolean keepEditorOpenOnFocusLoss = false;

    @Config.Comment("Log editor focus changes, toggle attempts and disconnects to the client log.")
    public static boolean logEditorFocus = false;

    @Config.Comment("Delay before showing tool descriptions in milliseconds.")
    @Config.RangeInt(min = 0, max = 2000)
    public static int toolDescriptionDelayMs = 500;

    @Config.Comment("Wait for a pause in typing before searching the block picker. Zero enables instant search.")
    @Config.RangeInt(min = 0, max = 1000)
    public static int blockSearchDelayMs = 0;

    @Config.Comment(
            "Middle drag orbits, Shift+middle pans, wheel zooms towards the cursor. Middle click frames the target.")
    public static boolean blenderNavigation = true;

    @Config.Comment("In Blender navigation, use this key to descend when Sneak is bound to Shift.")
    public static int keyBlenderDescend = Keyboard.KEY_C;

    @Config.Comment("Allow Escape to close the editor. Popups and active previews take priority.")
    public static boolean escapeClosesEditor = true;

    @Config.Comment("Add boxes to the selection on release.")
    public static boolean autoConfirmBox = true;

    @Config.Comment("Tool selected when the editor opens")
    public static String defaultTool = "FREEHAND_DRAW";

    @Config.Comment("Include selections in undo history.")
    public static boolean selectionHistory = true;

    @Config.Comment("Apply Stack after a direction and optional gap.")
    public static boolean stackAutoApply = true;

    @Config.Comment("Sprint speed multiplier")
    @Config.RangeFloat(min = 1f, max = 20f)
    public static float fastMovementSpeed = 5f;

    @Config.Comment("Gizmo size")
    @Config.RangeFloat(min = 0.5f, max = 5f)
    public static float gizmoSize = 1f;

    @Config.Comment("Display rotation angle while dragging")
    public static boolean showRotationDelta = true;

    @Config.Comment("Select blocks after Paste")
    public static boolean selectOnPaste = false;

    @Config.Comment("Add stacked copies to the selection")
    public static boolean selectOnStack = false;

    public static boolean stackIncludeAir;
    public static boolean stackKeep;
    public static boolean stackUndoResets;
    public static boolean stackSingleLayer;
    public static boolean keepExpanding = true;

    @Config.Comment("Apply axis expansion on release")
    public static boolean expandOnRelease = true;

    @Config.Comment("Allow edits to remove shared blocks from earlier selections")
    public static boolean postTypeSelectionEditing = false;

    @Config.Comment("Edit corners after adding a box")
    public static boolean editBoxOnRelease = true;

    @Config.Comment("Hide single-step Expand and Shrink")
    public static boolean compactSelection = true;

    @Config.Comment("Preview small stacks while dragging")
    public static boolean liveStackPreview = true;

    @Config.Comment("Invert the background under selection outlines")
    public static boolean contrastSelection = true;

    @Config.Comment("Reserve unmodified movement and navigation keys.")
    public static boolean reserveMovementKeys = true;

    @Config.Comment("Restrict brushes to the current selection.")
    public static boolean limitBrushToSelection = true;

    @Config.Comment("Brush tools that may paint outside the selection")
    public static String unrestrictedBrushes = "";

    @Config.Comment("Hide living entities only while the editor is open.")
    public static boolean hideEditorEntities = false;

    @Config.Comment("Number of columns in the tool icon grid.")
    @Config.RangeInt(min = 3, max = 256)
    public static int toolGridColumns = 9;

    @Config.Comment("Upper limit of the tool column slider")
    @Config.RangeInt(min = 3, max = 256)
    public static int toolGridColumnsMax = 20;

    @Config.Comment("Rotation gizmo snap increment in degrees. Set to 0 to disable snapping.")
    @Config.RangeFloat(min = 0.0f, max = 45.0f)
    public static float rotationSnapDegrees = 1.0f;

    @Config.Comment(
            "Surface inclusion threshold for curved shapes (sphere, cylinder, etc.). 1.0 = exact mathematical surface. Lower values crop voxels at the surface boundary.")
    @Config.RangeFloat(min = 0.0f, max = 1.0f)
    public static float shapeThreshold = 0.75f;

    @Config.Comment("Scroll speed multiplier applied to brush-radius scrolling and freecam zoom scrolling.")
    @Config.RangeFloat(min = 0.1f, max = 10.0f)
    public static float worldScrollSpeedModifier = 1.0f;

    @Config.Comment("Scroll speed multiplier applied to UI scrollbars.")
    @Config.RangeFloat(min = 0.1f, max = 10.0f)
    public static float uiScrollSpeedModifier = 1.0f;

    public static void setShapeThreshold(float value) {
        shapeThreshold = value;
        save();
    }

    public static void setWorldScrollSpeedModifier(float value) {
        worldScrollSpeedModifier = value;
    }

    public static void setUiScrollSpeedModifier(float value) {
        uiScrollSpeedModifier = value;
    }

    public static void setRotationSnapDegrees(float value) {
        rotationSnapDegrees = value;
        save();
    }

    public static void setToolGridColumns(int value) {
        toolGridColumns = value;
        save();
    }

    // ── Editor view keybinds — key codes (LWJGL) and modifier masks (MOD_CTRL=1, MOD_SHIFT=2, MOD_ALT=4) ──
    @Config.Comment("Editor: Select tool — key code")
    public static int keyToolSelect = Keyboard.KEY_B;

    @Config.Comment("Editor: Select tool — modifier mask")
    public static int modsToolSelect = 0;

    @Config.Comment("Editor: Draw tool — key code")
    public static int keyToolDraw = Keyboard.KEY_G;

    @Config.Comment("Editor: Draw tool — modifier mask")
    public static int modsToolDraw = 0;

    @Config.Comment("Editor: Noise tool — key code")
    public static int keyToolNoise = Keyboard.KEY_O;

    @Config.Comment("Editor: Noise tool — modifier mask")
    public static int modsToolNoise = 0;

    @Config.Comment("Editor: Smooth tool — key code")
    public static int keyToolSmooth = Keyboard.KEY_U;

    @Config.Comment("Editor: Smooth tool — modifier mask")
    public static int modsToolSmooth = 0;

    @Config.Comment("Editor: Extrude tool — key code")
    public static int keyToolExtrude = Keyboard.KEY_Z;

    @Config.Comment("Editor: Extrude tool — modifier mask")
    public static int modsToolExtrude = 0;

    @Config.Comment("Editor: Pointer tool — key code")
    public static int keyToolPointer = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Pointer tool — modifier mask")
    public static int modsToolPointer = 0;

    @Config.Comment("Editor: Magic Select tool — key code")
    public static int keyToolMagicSelect = Keyboard.KEY_M;

    @Config.Comment("Editor: Magic Select tool — modifier mask")
    public static int modsToolMagicSelect = 0;

    @Config.Comment("Editor: Freehand Select tool — key code")
    public static int keyToolFreehandSelect = Keyboard.KEY_N;

    @Config.Comment("Editor: Freehand Select tool — modifier mask")
    public static int modsToolFreehandSelect = 0;

    @Config.Comment("Editor: Lasso Select tool — key code")
    public static int keyToolLassoSelect = Keyboard.KEY_L;

    @Config.Comment("Editor: Lasso Select tool — modifier mask")
    public static int modsToolLassoSelect = 0;

    @Config.Comment("Editor: Sculpt Draw tool — key code")
    public static int keyToolSculptDraw = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Sculpt Draw tool — modifier mask")
    public static int modsToolSculptDraw = 0;

    @Config.Comment("Editor: Shape tool — key code")
    public static int keyToolShape = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Shape tool — modifier mask")
    public static int modsToolShape = 0;

    @Config.Comment("Editor: Stamp tool — key code")
    public static int keyToolStamp = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Stamp tool — modifier mask")
    public static int modsToolStamp = 0;

    @Config.Comment("Editor: Fill tool — key code")
    public static int keyToolFill = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Fill tool — modifier mask")
    public static int modsToolFill = 0;

    @Config.Comment("Editor: Painter tool — key code")
    public static int keyToolPainter = Keyboard.KEY_P;

    @Config.Comment("Editor: Painter tool — modifier mask")
    public static int modsToolPainter = 0;

    @Config.Comment("Editor: Rock tool — key code")
    public static int keyToolRock = Keyboard.KEY_H;

    @Config.Comment("Editor: Rock tool — modifier mask")
    public static int modsToolRock = 0;

    @Config.Comment("Editor: Gradient tool — key code")
    public static int keyToolGradient = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Gradient tool — modifier mask")
    public static int modsToolGradient = 0;

    @Config.Comment("Editor: Move tool — key code")
    public static int keyToolMove = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Move tool — modifier mask")
    public static int modsToolMove = 0;

    @Config.Comment("Editor: Path tool — key code")
    public static int keyToolPath = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Path tool — modifier mask")
    public static int modsToolPath = 0;

    @Config.Comment("Editor: Elevation tool — key code")
    public static int keyToolElevation = Keyboard.KEY_E;

    @Config.Comment("Editor: Elevation tool — modifier mask")
    public static int modsToolElevation = 0;

    @Config.Comment("Editor: Distort tool — key code")
    public static int keyToolDistort = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Distort tool — modifier mask")
    public static int modsToolDistort = 0;

    @Config.Comment("Editor: Weld tool — key code")
    public static int keyToolWeld = Keyboard.KEY_J;

    @Config.Comment("Editor: Weld tool — modifier mask")
    public static int modsToolWeld = 0;

    @Config.Comment("Editor: Melt tool — key code")
    public static int keyToolMelt = Keyboard.KEY_K;

    @Config.Comment("Editor: Melt tool — modifier mask")
    public static int modsToolMelt = 0;

    @Config.Comment("Editor: Roughen tool — key code")
    public static int keyToolRoughen = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Roughen tool — modifier mask")
    public static int modsToolRoughen = 0;

    @Config.Comment("Editor: Shatter tool — key code")
    public static int keyToolShatter = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Shatter tool — modifier mask")
    public static int modsToolShatter = 0;

    @Config.Comment("Editor: Ruler tool — key code")
    public static int keyToolRuler = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Ruler tool — modifier mask")
    public static int modsToolRuler = 0;

    @Config.Comment("Editor: Modelling tool — key code")
    public static int keyToolModelling = Keyboard.KEY_NONE;

    @Config.Comment("Editor: Modelling tool — modifier mask")
    public static int modsToolModelling = 0;

    @Config.Comment("Modify tool shortcut and modifier mask.")
    public static int keyToolModify = Keyboard.KEY_NONE;

    public static int modsToolModify = 0;

    @Config.Comment("Editor sidebar keyboard bindings. Configure these in Help > Keybinds.")
    public static String sidebarBindings = "";

    @Config.Comment("Editor: Undo — key code")
    public static int keyActionUndo = Keyboard.KEY_Z;

    @Config.Comment("Editor: Undo — modifier mask")
    public static int modsActionUndo = 1; // MOD_CTRL

    @Config.Comment("Editor: Redo — key code")
    public static int keyActionRedo = Keyboard.KEY_Y;

    @Config.Comment("Editor: Redo — modifier mask")
    public static int modsActionRedo = 1; // MOD_CTRL

    @Config.Comment("Editor: Copy — key code")
    public static int keyActionCopy = Keyboard.KEY_C;

    @Config.Comment("Editor: Copy — modifier mask")
    public static int modsActionCopy = 1; // MOD_CTRL

    @Config.Comment("Editor: Cut — key code")
    public static int keyActionCut = Keyboard.KEY_X;

    @Config.Comment("Editor: Cut — modifier mask")
    public static int modsActionCut = 1; // MOD_CTRL

    @Config.Comment("Editor: Paste — key code")
    public static int keyActionPaste = Keyboard.KEY_V;

    @Config.Comment("Editor: Paste — modifier mask")
    public static int modsActionPaste = 1; // MOD_CTRL

    @Config.Comment("Editor: Frame selection or target block — key code")
    public static int keyActionFocus = Keyboard.KEY_DECIMAL;

    @Config.Comment("Editor: Frame selection or target block — modifier mask")
    public static int modsActionFocus = 0;

    @Config.Comment("Editor: Fill — key code")
    public static int keyActionFill = Keyboard.KEY_F;

    @Config.Comment("Editor: Fill — modifier mask")
    public static int modsActionFill = 1; // MOD_CTRL

    @Config.Comment("Editor: Erase — key code")
    public static int keyActionErase = Keyboard.KEY_DELETE;

    @Config.Comment("Editor: Erase — modifier mask")
    public static int modsActionErase = 0;

    @Config.Comment("Editor: Confirm placement — key code")
    public static int keyActionConfirm = Keyboard.KEY_RETURN;

    @Config.Comment("Editor: Confirm placement — modifier mask")
    public static int modsActionConfirm = 0;

    @Config.Comment("Editor: Save blueprint — key code")
    public static int keyActionSaveBlueprint = Keyboard.KEY_P;

    @Config.Comment("Editor: Save blueprint — modifier mask")
    public static int modsActionSaveBlueprint = 1; // MOD_CTRL

    @Config.Comment("Editor: Blueprint browser — key code")
    public static int keyActionBlueprintBrowser = Keyboard.KEY_B;

    @Config.Comment("Editor: Blueprint browser — modifier mask")
    public static int modsActionBlueprintBrowser = 1; // MOD_CTRL

    @Config.Comment("Editor: Open settings — key code")
    public static int keyActionSettings = Keyboard.KEY_PERIOD;

    @Config.Comment("Editor: Open settings — modifier mask")
    public static int modsActionSettings = 1; // MOD_CTRL

    @Config.Comment("Gizmo: Nudge forwards — key code")
    public static int keyGizmoNudgeForward = Keyboard.KEY_UP;

    @Config.Comment("Gizmo: Nudge forwards — modifier mask")
    public static int modsGizmoNudgeForward = 0;

    @Config.Comment("Gizmo: Nudge backwards — key code")
    public static int keyGizmoNudgeBackward = Keyboard.KEY_DOWN;

    @Config.Comment("Gizmo: Nudge backwards — modifier mask")
    public static int modsGizmoNudgeBackward = 0;

    @Config.Comment("Gizmo: Nudge right — key code")
    public static int keyGizmoNudgeRight = Keyboard.KEY_RIGHT;

    @Config.Comment("Gizmo: Nudge right — modifier mask")
    public static int modsGizmoNudgeRight = 0;

    @Config.Comment("Gizmo: Nudge left — key code")
    public static int keyGizmoNudgeLeft = Keyboard.KEY_LEFT;

    @Config.Comment("Gizmo: Nudge left — modifier mask")
    public static int modsGizmoNudgeLeft = 0;

    @Config.Comment("Gizmo: Nudge up (+Y) — key code")
    public static int keyGizmoNudgeUp = Keyboard.KEY_PRIOR;

    @Config.Comment("Gizmo: Nudge up (+Y) — modifier mask")
    public static int modsGizmoNudgeUp = 0;

    @Config.Comment("Gizmo: Nudge down (-Y) — key code")
    public static int keyGizmoNudgeDown = Keyboard.KEY_NEXT;

    @Config.Comment("Gizmo: Nudge down (-Y) — modifier mask")
    public static int modsGizmoNudgeDown = 0;

    @Config.Comment("Camera movement speed multiplier. 1.0 = 8.6 blocks per second at 20 TPS.")
    @Config.RangeFloat(min = 0.1f, max = 20.0f)
    public static float movementSpeedMultiplier = 1.0f;

    public static void setMovementSpeedMultiplier(float value) {
        movementSpeedMultiplier = value;
    }

    @Config.Comment(
            "When true, Ctrl/Option+LMB orbits around the block under the cursor. When false, orbits around the block at the crosshair (screen center).")
    public static boolean orbitUseCursor = true;

    public static void setOrbitUseCursor(boolean value) {
        orbitUseCursor = value;
    }

    // ── Window open state — persisted across restarts ──
    @Config.Comment("History window open state.")
    public static boolean windowHistoryOpen = true;

    @Config.Comment("Tool Mask List window open state.")
    public static boolean windowToolMaskListOpen = true;

    @Config.Comment("Tool Mask Editor window open state.")
    public static boolean windowToolMaskEditorOpen = true;

    @Config.Comment("Palette window open state.")
    public static boolean windowPaletteOpen = true;

    @Config.Comment("Blueprint library window open state.")
    public static boolean shelfOpen = true;

    @Config.Comment("Hold time before moving palette entries in milliseconds.")
    public static int paletteDragMs = 1000;

    @Config.Comment("Palette Editor window open state.")
    public static boolean windowPaletteEditorOpen = true;

    @Config.Comment("Analyze window open state.")
    public static boolean windowAnalyzeOpen = false;

    @Config.Comment("Autoshade window open state.")
    public static boolean windowAutoshadeOpen = false;

    @Config.Comment("Tool panel open state.")
    public static boolean windowToolPanelOpen = true;

    @Config.Comment("Tool Options panel open state.")
    public static boolean windowToolOptionsPanelOpen = true;

    @Config.Comment("Block info window open state.")
    public static boolean windowBlockInfoOpen = true;

    @Config.Comment("Selection window open state.")
    public static boolean windowSelectionOpen = true;

    @Config.Comment("Operations window open state.")
    public static boolean windowOperationsOpen = true;

    @Config.Comment("Clipboard window open state.")
    public static boolean windowClipboardOpen = true;

    @Config.Comment("Pipeline Manage window open state.")
    public static boolean windowPipelineManageOpen = false;

    @Config.Comment("Pipeline Editor window open state.")
    public static boolean windowPipelineEditorOpen = false;

    @Config.Comment("Pipeline Preview window open state.")
    public static boolean windowPipelinePreviewOpen = false;

    @Config.Comment("Pipeline Node Details window open state.")
    public static boolean windowPipelineNodeDetailsOpen = false;

    @Config.Comment("Viewport window open state.")
    public static boolean windowViewportOpen = true;

    // ── Window state setters — call these instead of writing fields directly ──

    public static void setWindowHistoryOpen(boolean v) {
        windowHistoryOpen = v;
        save();
    }

    public static void setWindowToolMaskListOpen(boolean v) {
        windowToolMaskListOpen = v;
        save();
    }

    public static void setWindowToolMaskEditorOpen(boolean v) {
        windowToolMaskEditorOpen = v;
        save();
    }

    public static void setWindowPaletteOpen(boolean v) {
        windowPaletteOpen = v;
        save();
    }

    public static void setWindowPaletteEditorOpen(boolean v) {
        windowPaletteEditorOpen = v;
        save();
    }

    public static void setWindowAnalyzeOpen(boolean v) {
        windowAnalyzeOpen = v;
        save();
    }

    public static void setWindowAutoshadeOpen(boolean v) {
        windowAutoshadeOpen = v;
        save();
    }

    public static void setWindowToolPanelOpen(boolean v) {
        windowToolPanelOpen = v;
        save();
    }

    public static void setWindowToolOptionsPanelOpen(boolean v) {
        windowToolOptionsPanelOpen = v;
        save();
    }

    public static void setWindowBlockInfoOpen(boolean v) {
        windowBlockInfoOpen = v;
        save();
    }

    public static void setWindowSelectionOpen(boolean v) {
        windowSelectionOpen = v;
        save();
    }

    public static void setWindowOperationsOpen(boolean v) {
        windowOperationsOpen = v;
        save();
    }

    public static void setWindowClipboardOpen(boolean v) {
        windowClipboardOpen = v;
        save();
    }

    public static void setWindowPipelineManageOpen(boolean v) {
        windowPipelineManageOpen = v;
        save();
    }

    public static void setWindowPipelineEditorOpen(boolean v) {
        windowPipelineEditorOpen = v;
        save();
    }

    public static void setWindowPipelinePreviewOpen(boolean v) {
        windowPipelinePreviewOpen = v;
        save();
    }

    public static void setWindowPipelineNodeDetailsOpen(boolean v) {
        windowPipelineNodeDetailsOpen = v;
        save();
    }

    public static void setWindowViewportOpen(boolean v) {
        windowViewportOpen = v;
        save();
    }

    public static void setLimitBrushToSelection(boolean value) {
        limitBrushToSelection = value;
        save();
    }

    public static void save() {
        ConfigurationManager.save(DimensiumConfig.class);
    }
}
