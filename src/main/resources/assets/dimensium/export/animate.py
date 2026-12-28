# SPDX-License-Identifier: MIT
# After importing selection.obj, run this text in Blender to preview Minecraft sprite timing.
# Only texture nodes which use this export's textures are updated. Re-run after reopening Blender.
import json
from pathlib import Path

import bpy


def frame_id(sequence, ticks):
    phase = ticks % sum(duration for _, duration in sequence)
    for index, duration in sequence:
        if phase < duration:
            return index
        phase -= duration
    raise ValueError("Empty animation")


def setup(root):
    with (root / "animations.json").open(encoding="utf-8") as file:
        animations = json.load(file)
    folder = (root / "textures").resolve()
    targets = []
    for material in bpy.data.materials:
        if not material.use_nodes or not material.node_tree:
            continue
        for node in material.node_tree.nodes:
            if node.type != "TEX_IMAGE" or not node.image:
                continue
            source = Path(bpy.path.abspath(node.image.filepath)).resolve()
            if source.parent != folder:
                continue
            name = node.get("dimensium_animation", source.stem)
            suffix = "_alpha" if name.endswith("_alpha") else ""
            key = name[:-6] if suffix else name
            if key not in animations:
                continue
            images = {}
            sequence = animations[key]
            for index, duration in sequence:
                if not isinstance(index, int) or index < 1 or not isinstance(duration, int) or duration < 1:
                    raise ValueError("Invalid frame in animations.json")
                path = folder / f"t{index}{suffix}.png"
                if path.is_file():
                    images[index] = bpy.data.images.load(str(path), check_existing=True)
                    if suffix:
                        images[index].colorspace_settings.name = "Non-Color"
            node["dimensium_animation"] = name
            targets.append((node, sequence, images, node.image))

    def update(scene, *_):
        ticks = int((scene.frame_current - scene.frame_start) * 20 * scene.render.fps_base / scene.render.fps)
        for node, sequence, images, original in targets:
            try:
                image = images.get(frame_id(sequence, ticks), original)
                if node.image != image:
                    node.image = image
            except ReferenceError:
                continue

    handlers = bpy.app.handlers.frame_change_pre
    for handler in list(handlers):
        if getattr(handler, "dimensium_folder", None) == str(folder):
            handlers.remove(handler)
    if targets:
        update.dimensium_folder = str(folder)
        handlers.append(update)
        update(bpy.context.scene)
    print(f"Dimensium animated texture nodes: {len(targets)}")


if __name__ == "__main__":
    text = getattr(getattr(bpy.context, "space_data", None), "text", None)
    path = getattr(text, "filepath", "") or globals().get("__file__")
    if not path:
        raise RuntimeError("Open the exported animate.py file in Blender's Text Editor first.")
    setup(Path(bpy.path.abspath(path)).resolve().parent)
