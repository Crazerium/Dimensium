/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.window.popup;

import codechicken.nei.CollapsibleItems;
import codechicken.nei.ItemList;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.DimensiumConfig;
import github.thehighcruw.dimensium.editor.overlay.I18n;
import github.thehighcruw.dimensium.editor.tool.state.PaletteTiles;
import github.thehighcruw.dimensium.editor.window.RecentBlockHistory;
import github.thehighcruw.dimensium.editor.window.imgui.DeferredItemRender;
import github.thehighcruw.dimensium.editor.window.imgui.ImGuiManager;
import github.thehighcruw.dimensium.editor.window.imgui.ItemGrid;
import github.thehighcruw.dimensium.shared.util.BlockUtils;
import github.thehighcruw.dimensium.shared.util.RenderUtils;
import imgui.ImGui;
import imgui.ImVec2;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

@SideOnly(Side.CLIENT)
public class BlockPickerPopup {

    private static final String POPUP_ID = "##block_picker";

    // ── State ─────────────────────────────────────────────────────────────────
    private boolean open = false;
    private boolean inventoryOpen, pickingWorld;
    private int indexing;
    private int searchCursor;
    private long searchNanos;
    private String indexedLanguage;
    private WeakReference<List<ItemStack>> catalogItems = new WeakReference<>(null);
    private final Map<Integer, String> searchNames = new HashMap<>();
    private boolean pendingOpen = false;
    private Consumer<ItemStack> callback = null;
    private ItemStack initialSelection = null;
    private boolean initialIsAir = false;
    private final ImBoolean rememberInput = new ImBoolean(true);
    private final ImString searchBuf = new ImString(256);

    // ── Layout ────────────────────────────────────────────────────────────────
    private int cols() {
        int fit = (int) ((ImGui.getIO().getDisplaySizeX() - 50) / (itemSize() + ITEM_GAP));
        return Math.max(1, Math.min(fit, DimensiumConfig.pickerColumns));
    }

    private static final float CELL_BASE = 20f;
    private static final float ITEM_GAP = 3f;
    private static final int VIS_ROWS = 6;
    private static final int RECENT_ROWS = 2;

    private float cell() {
        return CELL_BASE * ImGuiManager.INSTANCE.getUIScale();
    }

    private float itemSize() {
        return cell() * 2f + DeferredItemRender.ITEM_PAD * 2f;
    }

    private float gridW() {
        return ItemGrid.width(Math.max(9, cols()), cell(), ITEM_GAP);
    }

    // 16 = 2×windowPadding(8), 14 = scrollbar width, 4 = extra margin
    private float popupW() {
        return gridW() + 16f * ImGuiManager.INSTANCE.getUIScale() + 14f * ImGuiManager.INSTANCE.getUIScale() + 4f;
    }

    // ── Search / block cache ──────────────────────────────────────────────────
    private int pageSize() {
        return cols() * VIS_ROWS;
    }

    private int page;
    private int selectedIndex;
    // NEI's cache is keyed by its own ItemStack instances. Match the picker's independent
    // stacks by item and metadata, without modifying NEI's global collapsed/expanded state.
    private final Map<Integer, Integer> groupByBlock = new HashMap<>();
    private WeakReference<List<ItemStack>> indexedItems = new WeakReference<>(null);
    private final ImBoolean grouping = new ImBoolean(true);
    private final Set<Integer> expanded = new HashSet<>();
    private final Map<Integer, List<ItemStack>> variants = new LinkedHashMap<>();
    private List<ItemStack> grid = Collections.emptyList();
    private boolean gridDirty;

    private static int familyFor(Map<Integer, Integer> groups, ItemStack stack) {
        // Use the NEI category when configured. Otherwise group metadata variants of the same block.
        return groups.getOrDefault(blockKey(stack), -1 - Item.getIdFromItem(stack.getItem()));
    }

    private List<ItemStack> blocks;
    private final Map<String, String> modNames = new HashMap<>();
    private List<ItemStack> cachedResults = Collections.emptyList();
    private String cachedQuery = null;
    private long searchChanged;
    private static final Pattern ID_QUERY = Pattern.compile("([0-9]+|[a-z0-9_.-]+:[^:]+)(?::([0-9]+))?");

    // ── Public API ────────────────────────────────────────────────────────────

    private boolean multi;
    private final Map<Integer, ItemStack> marked = new LinkedHashMap<>();

    public void openPalette(Consumer<ItemStack> cb) {
        open(cb);
        multi = true;
    }

    private void toggle(ItemStack stack) {
        int key = blockKey(stack);
        if (marked.remove(key) == null) marked.put(key, stack);
    }

    public void open(Consumer<ItemStack> cb) {
        open(cb, null);
    }

    public void open(Consumer<ItemStack> cb, ItemStack initial) {
        expanded.clear();
        marked.clear();
        multi = false;
        open = true;
        pendingOpen = true;
        callback = cb;
        initialSelection = initial;
        initialIsAir = false;
        if (!rememberInput.get()) {
            searchBuf.set("");
            searchChanged = 0;
            page = 0;
            resetFilter();
        }
        gridDirty = true;
    }

    /** Open the picker with Air pre-selected. */
    public void openSelectAir(Consumer<ItemStack> cb) {
        open(cb, null);
        initialIsAir = true;
    }

    private void resetFilter() {
        searchCursor = 0;
        cachedQuery = null;
        cachedResults = Collections.emptyList();
    }

    public void close() {
        open = false;
        pickingWorld = false;
        if (!ItemList.loadFinished) blocks = null;
        variants.clear();
        grid = Collections.emptyList();
        pendingOpen = false;
        callback = null;
        marked.clear();
        multi = false;
        initialSelection = null;
        initialIsAir = false;
        if (!rememberInput.get() || blocks == null) resetFilter();
    }

    public boolean isOpen() {
        return open;
    }

    // ── Instance render ───────────────────────────────────────────────────────

    public void renderImGui() {
        // Trigger the ImGui popup open mechanism from within the frame.
        if (pendingOpen) {
            ImGui.openPopup(POPUP_ID);
            pendingOpen = false;
        }

        if (!open || pickingWorld) return;

        List<ItemStack> recent = RecentBlockHistory.get();

        float padY = 8f; // windowPadding.y
        float frameH = ImGui.getFrameHeight(); // input field: font + framePadding*2
        float spacing = ImGui.getStyle().getItemSpacingY(); // 4px
        float sepH = 1f + spacing; // separator line + trailing spacing

        float _cell = cell();
        float _itemSz = itemSize();
        float _popupW = popupW();
        float _padX = 8f * ImGuiManager.INSTANCE.getUIScale();

        // Each grid row is _itemSz tall + ItemSpacing.y gap between rows.
        float gridChildH = VIS_ROWS * _itemSz + (VIS_ROWS - 1) * spacing;
        float recentChildH = RECENT_ROWS * _itemSz + (RECENT_ROWS - 1) * spacing;

        // windowPadding + input + spacing + separator + spacing before grid
        float headerH = padY + frameH + spacing + sepH + spacing;
        // air button row: btnSz + spacing + separator + spacing
        float airBtnH = _itemSz + spacing + sepH + spacing;
        // separator + spacing + "Recent" label + spacing before child
        float recentLabelH = sepH + spacing + ImGui.getTextLineHeight() + spacing;
        float recentH = recentLabelH + recentChildH;

        float windowH = headerH + airBtnH + gridChildH + recentH + padY + frameH + 3 * spacing;
        if (inventoryOpen) windowH += 4 * (_itemSz + spacing) + 2 * spacing;

        ImVec2 display = new ImVec2();
        ImGui.getIO().getDisplaySize(display);
        windowH = Math.min(windowH, display.y - 10);
        ImGui.setNextWindowPos((display.x - _popupW) * 0.5f, (display.y - windowH) * 0.5f, ImGuiCond.Always);
        ImGui.setNextWindowSize(_popupW, windowH, ImGuiCond.Always);

        int flags = ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove;

        if (!ImGui.beginPopupModal(POPUP_ID, flags)) {
            // ImGui closed it (e.g. ESC)
            close();
            return;
        }

        if (ImGui.isKeyPressed(ImGuiKey.Escape)) {
            close();
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }

        // Search field
        String language = Minecraft.getMinecraft().gameSettings.language;
        if (!language.equals(indexedLanguage) || catalogItems.get() != ItemList.items) {
            indexedLanguage = language;
            catalogItems = new WeakReference<>(ItemList.items);
            blocks = null;
            cachedQuery = null;
            searchNames.clear();
        }
        if (grouping.get()) indexGroups();
        String rememberLabel = I18n.format("dimensium.picker.remember");
        float lineWidth = _popupW - _padX * 2f;
        String groupToggle = I18n.format("dimensium.ui.block_picker.groups");
        ImGui.setNextItemWidth(Math.max(
                60,
                lineWidth - ImGui.calcTextSizeX(groupToggle) - ImGui.calcTextSizeX(rememberLabel) - 2 * frameH - 36));
        if (ImGui.inputText("##bp_search", searchBuf)) {
            gridDirty = true;
            searchChanged = System.nanoTime();
            page = 0;
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.ui.block_picker.search_hint"));
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere(-1);
        ImGui.sameLine();
        if (ImGui.checkbox(groupToggle, grouping)) {
            page = 0;
            gridDirty = true;
        }
        ImGui.sameLine();
        ImGui.checkbox(rememberLabel, rememberInput);
        List<ItemStack> matches = getPickerResults();
        if (gridDirty) rebuildGrid(matches);
        List<ItemStack> results = grid;

        ImGui.separator();

        // Air button — always first, no ItemStack required
        float btnSz = _cell * 2f + DeferredItemRender.ITEM_PAD * 2f;
        boolean airSelected = initialIsAir;
        if (airSelected) ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.5f, 0.2f, 1f);
        if (ImGui.button(
                I18n.format("dimensium.ui.block_picker.air") + "##air_btn",
                Math.max(btnSz, ImGui.calcTextSizeX(I18n.format("dimensium.ui.block_picker.air")) + 10),
                btnSz)) {
            if (callback != null) callback.accept(null); // null = air
            ImGui.closeCurrentPopup();
            close();
            if (airSelected) ImGui.popStyleColor();
            ImGui.endPopup();
            return;
        }
        if (airSelected) ImGui.popStyleColor();

        int pages = Math.max(1, (results.size() + pageSize() - 1) / pageSize());
        page = Math.min(page, pages - 1);
        ImGui.sameLine();
        ImGui.beginDisabled(page == 0);
        if (ImGui.button("<##bp_prev", btnSz, btnSz)) page--;
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(page + 1 >= pages);
        if (ImGui.button(">##bp_next", btnSz, btnSz)) page++;
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.textDisabled(I18n.format("dimensium.ui.block_picker.page", page + 1, pages, matches.size())
                + (blocks != null && searchCursor < blocks.size() ? " …" : ""));
        ImGui.separator();

        // Only submit the visible page to the item renderer. Selection uses the index in the full result.
        int first = page * pageSize();
        List<ItemStack> visible = results.subList(first, Math.min(results.size(), first + pageSize()));
        ImGui.beginChild("##bp_grid", _popupW - _padX * 2f, gridChildH, false);
        int clicked = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (i % cols() != 0) ImGui.sameLine(0, ITEM_GAP);
            ItemStack stack = visible.get(i);
            int id = familyFor(groupByBlock, stack);
            List<ItemStack> family = variants.get(id);
            boolean grouped = family != null && family.size() > 1;
            boolean showing = expanded.contains(id);
            String hint = grouped
                    ? I18n.format(
                            showing ? "dimensium.ui.block_picker.collapse" : "dimensium.ui.block_picker.expand",
                            family.size())
                    : null;
            if (multi && grouped && !showing) hint += "\n" + I18n.format("dimensium.picker.group_all");
            boolean pick = DeferredItemRender.placeButton(
                    "##bpg_" + (first + i),
                    stack,
                    _cell,
                    selectedIndex == first + i || marked.containsKey(blockKey(stack)),
                    hint,
                    showing);
            if (pick && multi && ImGui.getIO().getKeyCtrl()) {
                if (grouped && ImGui.getIO().getKeyShift()) {
                    boolean remove = family.stream().allMatch(s -> marked.containsKey(blockKey(s)));
                    for (var member : family)
                        if (remove) marked.remove(blockKey(member));
                        else marked.put(blockKey(member), member);
                } else toggle(stack);
            } else if (grouped && (ImGui.isItemClicked(1) || (pick && !showing))) {
                if (showing) expanded.remove(id);
                else expanded.add(id);
                gridDirty = true;
                // Keep the toggled group on screen even when it spanned multiple pages.
                if (showing) page = results.indexOf(family.get(0)) / pageSize();
            } else if (pick) clicked = i;
        }
        if (ImGui.isWindowHovered() && ImGui.getIO().getMouseWheel() != 0) {
            page = Math.max(0, Math.min(pages - 1, page + (ImGui.getIO().getMouseWheel() < 0 ? 1 : -1)));
        }
        ImGui.endChild();

        if (clicked >= 0 && clicked < visible.size()) {
            confirmSelection(results, first + clicked);
            ImGui.endPopup();
            return;
        }

        ImGui.separator();
        if (multi && !marked.isEmpty()) {
            if (ImGui.smallButton(I18n.format("dimensium.picker.multi", marked.size()))) {
                for (var value : marked.values()) callback.accept(value.copy());
                ImGui.closeCurrentPopup();
                close();
                ImGui.endPopup();
                return;
            }
            ImGui.sameLine();
        }
        ImGui.textDisabled(I18n.format("dimensium.ui.block_picker.recent"));

        // Recent blocks grid
        ImGui.beginChild("##bp_recent", _popupW - _padX * 2f, recentChildH, false);
        int recentClicked = ItemGrid.render("##bpr_", recent, RECENT_ROWS * cols(), cols(), _cell, ITEM_GAP);
        ImGui.endChild();

        if (recentClicked >= 0 && recentClicked < recent.size()) {
            confirmSelection(recent, recentClicked);
            ImGui.endPopup();
            return;
        }

        ImGui.separator();
        if (ImGui.button((inventoryOpen ? "- " : "+ ") + I18n.format("dimensium.ui.block_picker.inventory")))
            inventoryOpen = !inventoryOpen;
        ImGui.sameLine();
        if (ImGui.button(I18n.format("dimensium.ui.block_picker.pick"))) {
            pickingWorld = true;
            ImGui.closeCurrentPopup();
        }
        if (ImGui.isItemHovered()) ImGui.setTooltip(I18n.format("dimensium.picker.pick_hint"));
        if (inventoryOpen) {
            for (int section = 0; section < 2; section++) {
                boolean hotbar = (section == 0) == DimensiumConfig.hotbarFirst;
                List<ItemStack> available = new ArrayList<>();
                for (int slot = hotbar ? 0 : 9; slot < (hotbar ? 9 : 36); slot++) {
                    ItemStack entry =
                            Minecraft.getMinecraft().thePlayer.inventory.getStackInSlot(slot);
                    available.add(
                            entry != null && entry.getItem() instanceof ItemBlock
                                    ? PaletteTiles.fromInventory(entry)
                                    : null);
                }
                if (section == 1) ImGui.spacing();
                int chosen =
                        ItemGrid.render(hotbar ? "##bph_" : "##bpi_", available, available.size(), 9, _cell, ITEM_GAP);
                if (chosen >= 0) confirmSelection(available, chosen);
            }
        }
        ImGui.endPopup();
    }

    public boolean pickingWorld() {
        return pickingWorld;
    }

    public void finishPick(boolean accept) {
        if (!pickingWorld) return;
        pickingWorld = false;
        if (!accept) {
            pendingOpen = true;
            return;
        }
        var cb = callback;
        close();
        PaletteTiles.pick(RenderUtils.raycastAtCursor(), picked -> {
            if (picked != null) {
                RecentBlockHistory.add(picked);
                if (cb != null) cb.accept(picked);
            } else if (cb != null) open(cb);
        });
    }

    private void confirmSelection(List<ItemStack> results, int clicked) {
        ItemStack picked = results.get(clicked).copy();
        RecentBlockHistory.add(picked);
        if (callback != null) callback.accept(picked);
        ImGui.closeCurrentPopup();
        close();
    }

    // ── Search ────────────────────────────────────────────────────────────────

    private void rebuildGrid(List<ItemStack> matches) {
        gridDirty = false;
        variants.clear();
        selectedIndex = -1;
        if (!grouping.get()) {
            grid = matches;
        } else {
            for (ItemStack stack : matches) {
                variants.computeIfAbsent(familyFor(groupByBlock, stack), k -> new ArrayList<>())
                        .add(stack);
            }
            grid = new ArrayList<>(matches.size());
            for (Map.Entry<Integer, List<ItemStack>> entry : variants.entrySet()) {
                List<ItemStack> family = entry.getValue();
                if (expanded.contains(entry.getKey())) grid.addAll(family);
                else grid.add(family.get(0));
            }
        }
        if (initialSelection == null) return;
        for (int i = 0; i < grid.size(); i++) {
            if (stacksSameBlock(grid.get(i), initialSelection)) {
                selectedIndex = i;
                break;
            }
        }
    }

    private static int blockKey(ItemStack stack) {
        return (Item.getIdFromItem(stack.getItem()) << 16) | (stack.getItemDamage() & 0xffff);
    }

    private void indexGroups() {
        List<ItemStack> items = ItemList.items;
        if (!ItemList.loadFinished || items == null || CollapsibleItems.isEmpty()) {
            if (indexedItems.get() != null || !groupByBlock.isEmpty()) {
                indexedItems.clear();
                groupByBlock.clear();

                gridDirty = true;
            }
            return;
        }
        // Reopening the picker should not rescan the entire modpack. NEI replaces the list on reload.
        if (indexedItems.get() != items) {
            indexedItems = new WeakReference<>(items);
            groupByBlock.clear();
            indexing = 0;
            gridDirty = true;
        }
        if (indexing >= items.size()) return;

        long deadline = System.nanoTime() + 1500000L;
        while (indexing < items.size()) {
            ItemStack stack = items.get(indexing++);
            if (stack != null && stack.getItem() instanceof ItemBlock) {
                int id = CollapsibleItems.getGroupIndex(stack);
                if (id >= 0) groupByBlock.put(blockKey(stack), id);
            }
            if ((indexing & 127) == 0 && System.nanoTime() >= deadline) break;
        }
        // Avoid rebuilding a full modpack grid for every indexing slice.
        if (indexing >= items.size()) gridDirty = true;
    }

    List<ItemStack> getPickerResults() {
        String query = searchBuf.get();
        if (!query.equals(cachedQuery)) gridDirty = true;
        if (query.equals(cachedQuery) && blocks != null && searchCursor >= blocks.size()) return cachedResults;
        if (!query.isEmpty()
                && searchChanged != 0
                && System.nanoTime() - searchChanged < DimensiumConfig.blockSearchDelayMs * 1_000_000L) {
            return Collections.emptyList();
        }
        boolean firstOpen = cachedQuery == null;
        if (!query.equals(cachedQuery)) {
            cachedQuery = query;
            searchNanos = 0;
            cachedResults = new ArrayList<>();
            searchCursor = 0;
        }
        gridDirty = true;
        String q = query.toLowerCase(Locale.ROOT).trim();
        String mod = "";
        if (q.startsWith("@")) {
            int space = q.indexOf(' ');
            mod = q.substring(1, space < 0 ? q.length() : space);
            q = space < 0 ? "" : q.substring(space + 1).trim();
            if (modNames.isEmpty()) {
                for (ModContainer container : Loader.instance().getActiveModList()) {
                    modNames.put(
                            container.getModId().toLowerCase(Locale.ROOT),
                            container.getName() == null
                                    ? ""
                                    : container.getName().toLowerCase(Locale.ROOT));
                }
            }
        }
        Matcher matcher = ID_QUERY.matcher(q);
        String[] terms = q.split("\\s+");
        String id = matcher.matches() ? matcher.group(1) : null;
        String meta = id == null ? null : matcher.group(2);
        if (blocks == null) blocks = BlockUtils.collectPlaceableBlocks();
        selectedIndex = -1;
        // Modded names and ore dictionary entries are expensive and must be read on the client thread.
        long started = System.nanoTime();
        long deadline = started + 2_000_000L;
        int start = searchCursor;
        while (searchCursor < blocks.size()) {
            if (!query.isEmpty() && searchCursor != start && (searchCursor & 63) == 0 && System.nanoTime() >= deadline)
                break;
            ItemStack stack = blocks.get(searchCursor++);
            if (!mod.isEmpty()) {
                String name = Block.blockRegistry.getNameForObject(Block.getBlockFromItem(stack.getItem()));
                if (name == null) continue;
                int colon = name.indexOf(':');
                String domain =
                        colon < 0 ? "minecraft" : name.substring(0, colon).toLowerCase(Locale.ROOT);
                if (!domain.contains(mod) && !modNames.getOrDefault(domain, "").contains(mod)) continue;
            }
            if (id != null) {
                if (meta != null && !meta.equals(Integer.toString(stack.getItemDamage()))) continue;
                Block block = Block.getBlockFromItem(stack.getItem());
                if (block == null) continue;
                if (id.indexOf(':') < 0) {
                    if (!id.equals(Integer.toString(Block.getIdFromBlock(block)))) continue;
                } else {
                    String name = Block.blockRegistry.getNameForObject(block);
                    if (name == null || !name.toLowerCase(Locale.ROOT).contains(id)) continue;
                }
            }
            if (id != null || q.isEmpty() || matchesStack(stack, terms)) {
                cachedResults.add(stack);
            }
        }
        searchNanos += System.nanoTime() - started;
        if (searchCursor == blocks.size() && searchNanos > 150_000_000L) {
            Dimensium.logger.info(
                    "Dimensium picker filter took {} ms over {} variants", searchNanos / 1_000_000L, blocks.size());
        }
        if (firstOpen && initialSelection != null && query.isEmpty()) {
            expanded.add(familyFor(groupByBlock, initialSelection));
            rebuildGrid(cachedResults);
            if (selectedIndex >= 0) page = selectedIndex / pageSize();
        }
        return cachedResults;
    }

    private static boolean stacksSameBlock(ItemStack a, ItemStack b) {
        if (a == null || b == null) return a == b;
        if (a.getItem() != b.getItem()) return false;
        return a.getItemDamage() == b.getItemDamage() && ItemStack.areItemStackTagsEqual(a, b);
    }

    static boolean containsTerms(String name, String[] terms) {
        for (String term : terms) if (!name.contains(term)) return false;
        return true;
    }

    private boolean matchesStack(ItemStack stack, String[] terms) {
        String searchable = searchNames.computeIfAbsent(blockKey(stack), ignored -> {
            StringBuilder name = new StringBuilder(stack.getDisplayName());
            Block block = Block.getBlockFromItem(stack.getItem());
            if (block != null) name.append(' ').append(block.getUnlocalizedName());
            for (int ore : OreDictionary.getOreIDs(stack)) name.append(' ').append(OreDictionary.getOreName(ore));
            return name.toString().toLowerCase(Locale.ROOT);
        });
        return containsTerms(searchable, terms);
    }
}
