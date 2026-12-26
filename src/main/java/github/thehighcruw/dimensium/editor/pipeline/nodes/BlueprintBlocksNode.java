/*
 * Copyright (c) 2026 TheHighcruw
 * SPDX-License-Identifier: MIT
 */
package github.thehighcruw.dimensium.editor.pipeline.nodes;

import com.github.bsideup.jabel.Desugar;
import github.thehighcruw.dimensium.Dimensium;
import github.thehighcruw.dimensium.editor.blueprint.Blueprint;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintIO;
import github.thehighcruw.dimensium.editor.blueprint.BlueprintRegistry;
import github.thehighcruw.dimensium.editor.clipboard.ClipboardBlock;
import github.thehighcruw.dimensium.editor.pipeline.BlockMap;
import github.thehighcruw.dimensium.editor.pipeline.NodeParams;
import github.thehighcruw.dimensium.editor.pipeline.NodeSchema;
import github.thehighcruw.dimensium.editor.pipeline.PipelineContext;
import github.thehighcruw.dimensium.editor.pipeline.PipelineNode;
import github.thehighcruw.dimensium.editor.pipeline.PortType;
import github.thehighcruw.dimensium.editor.pipeline.PortValues;
import java.io.File;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;

/** Loads a saved blueprint and outputs its blocks as a BlockMap. */
public class BlueprintBlocksNode implements PipelineNode {

    public static final String ID = "blueprint_blocks";

    private static final String PARAM_FILE = "blueprintFile";

    private static final NodeSchema SCHEMA = new NodeSchema()
            .description("dimensium.ui.pipeline.node.blueprint_blocks.desc")
            .blueprintParam(PARAM_FILE, "dimensium.ui.pipeline.node.blueprint_blocks.param.file")
            .outputPort("blocks", PortType.BLOCK_MAP);

    @Override
    public void apply(PortValues inputs, PortValues outputs, NodeParams params, PipelineContext context) {
        String filename = params.getString(PARAM_FILE, "");
        if (filename.isEmpty()) {
            outputs.set("blocks", new BlockMap());
            return;
        }

        Blueprint blueprint = resolveBlueprint(filename);
        if (blueprint == null) {
            outputs.set("blocks", new BlockMap());
            return;
        }

        BlockMap blockMap = new BlockMap();
        var offsets = blueprint.placementOffsets();
        if (offsets == null) {
            outputs.set("blocks", blockMap);
            return;
        }
        var copy = context.copyMaterials(null, 0);
        for (ClipboardBlock clipboardBlock : offsets) {
            Block block = Block.getBlockFromName(clipboardBlock.registryName());
            if (block == null || block == Blocks.air) continue;
            blockMap.put(
                    context.origin.plus(clipboardBlock.offset()),
                    copy.apply(clipboardBlock.blockData(Block.getIdFromBlock(block))));
        }
        outputs.set("blocks", blockMap);
    }

    private static final Map<File, java.lang.ref.SoftReference<Cached>> cache = new java.util.WeakHashMap<>();

    @Desugar
    private record Cached(Blueprint header, long modified, Blueprint body) {}

    private static synchronized Blueprint resolveBlueprint(String name) {
        List<Map.Entry<File, Blueprint>> all = BlueprintRegistry.INSTANCE.getAll();
        for (Map.Entry<File, Blueprint> entry : all) {
            if (entry.getValue().name().equals(name)) {
                try {
                    var header = entry.getValue();
                    var file = entry.getKey();
                    var ref = cache.get(file);
                    var cached = ref == null ? null : ref.get();
                    if (cached == null || cached.header() != header || cached.modified() != file.lastModified()) {
                        cached = new Cached(header, file.lastModified(), BlueprintIO.load(file));
                        cache.put(file, new java.lang.ref.SoftReference<>(cached));
                    }
                    return cached.body();
                } catch (Exception exception) {
                    Dimensium.logger.warn("BlueprintBlocksNode: failed to load blueprint '{}'", name, exception);
                    return null;
                }
            }
        }
        return null;
    }

    @Override
    public NodeSchema schema() {
        return SCHEMA;
    }
}
