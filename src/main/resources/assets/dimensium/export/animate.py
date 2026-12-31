# SPDX-License-Identifier: MIT
# Run import_selection.py in Blender for automatic import, or animate.py after manual import.
# Only texture nodes which use this export's textures are updated. Re-run after reopening Blender.
import json
import math
from bisect import bisect_right
from pathlib import Path

import bpy


def frame_id(sequence, ticks):
    phase = ticks % sum(duration for _, duration in sequence)
    for index, duration in sequence:
        if phase < duration:
            return index
        phase -= duration
    raise ValueError("Empty animation")


def surface_settings(root):
    # Read the keys emitted alongside the OBJ. Blender importers differ on PBR extensions.
    source = root / "selection.mtl"
    settings = {}
    if not source.is_file():
        return settings
    current = None
    with source.open(encoding="utf-8") as stream:
        for line in stream:
            fields = line.strip().split(None, 1)
            if len(fields) != 2:
                continue
            name, value = fields
            if name == "newmtl":
                current = settings.setdefault(value, {})
            elif current is not None and name in ("Pm", "Pr"):
                current["Metallic" if name == "Pm" else "Roughness"] = float(value)
            elif current is not None and name == "Ni":
                current["IOR"] = float(value)
                current["Transmission Weight"] = 1.0
            elif current is not None and name == "Ke":
                current["Emission Strength"] = max(map(float, value.split()))
    return settings


def connect_normal(tree, shader, folder, name):
    socket = shader.inputs.get("Normal")
    path = folder / (name + "_normal.png")
    if socket is None or socket.is_linked or not path.is_file():
        return
    texture = tree.nodes.new("ShaderNodeTexImage")
    texture.image = bpy.data.images.load(str(path), check_existing=True)
    texture.image.colorspace_settings.name = 'Non-Color'
    texture.interpolation = 'Closest'
    texture.location = (shader.location.x - 540, shader.location.y - 480)
    normal = tree.nodes.new("ShaderNodeNormalMap")
    normal.location = (shader.location.x - 260, shader.location.y - 480)
    tree.links.new(texture.outputs["Color"], normal.inputs["Color"])
    tree.links.new(normal.outputs["Normal"], socket)


def powered(track, tick, length):
    return (bisect_right(track["toggles"], tick % length) & 1) != 0


def smoke_pose(outlet, tick, slot, source=None):
    # OBJ's Y-up coordinates become Z-up in the default Blender importer.
    x, y, z, dx, dy, dz = outlet
    age = (tick + slot * 6) % 30
    distance = 0.62 + age * (0.044 if source == "muffler" else 0.024)
    phase = x * 2.1 + z * 1.7 + slot * 1.4 + age * 0.2
    drift = (0.003 if source == "smoker" else 0.005) * age
    position = (x + 0.5 + dx * distance + math.sin(phase) * drift,
                -(z + 0.5 + dz * distance + math.cos(phase) * drift),
                y + 0.5 + dy * distance + age * 0.042)
    return position, age, (0.09 + age * 0.005) * min(1, (30 - age) / 8)


def smoke_objects(folder, tracks):
    # Share geometry across all outlets and reuse this export's particles on repeated runs.
    emitters = [t for t in tracks if t.get("outlet") and t["toggles"]][:128]
    if not emitters:
        return []
    existing = {o.get("dimensium_puff"): o for o in bpy.context.scene.objects
                if o.get("dimensium_source") == str(folder)}
    mesh = next((obj.data for obj in existing.values()), None)
    if mesh is None:
        mesh = bpy.data.meshes.new("Dimensium smoke")
        verts = [(x, y, z) for z in (-0.5, 0.5) for y in (-0.5, 0.5) for x in (-0.5, 0.5)]
        faces = [(0, 2, 3, 1), (4, 5, 7, 6), (0, 1, 5, 4),
                 (2, 6, 7, 3), (0, 4, 6, 2), (1, 3, 7, 5)]
        mesh.from_pydata(verts, [], faces)
        mesh.update()
        mat = bpy.data.materials.new("Dimensium smoke")
        mat.diffuse_color = (0.31, 0.33, 0.36, 1)
        mesh.materials.append(mat)
    result = []
    for i, track in enumerate(emitters):
        for slot in range(5):
            key = i * 5 + slot
            obj = existing.get(key)
            if obj is None:
                obj = bpy.data.objects.new("Smoke", mesh)
                obj["dimensium_source"] = str(folder)
                obj["dimensium_puff"] = key
                bpy.context.scene.collection.objects.link(obj)
            result.append((obj, track, slot))
    return result


def setup(root):
    metadata = root / "animations.json"
    animations = json.loads(metadata.read_text(encoding="utf-8")) if metadata.is_file() else {}
    folder = (root / "textures").resolve()
    settings = surface_settings(root)
    targets = []
    activity = root / "effects.json"
    effects = json.loads(activity.read_text(encoding="utf-8")) if activity.is_file() else {}
    length = effects.get("ticks", 0)
    tracks = effects.get("tracks", []) if 0 < length <= 600 else []
    smoke = smoke_objects(folder, tracks)
    lamps = {track["label"]: track for track in tracks if track.get("label")}
    images_by_state = {}
    for key in ("off", "on"):
        index = effects.get(key, 0)
        if lamps and isinstance(index, int) and index > 0:
            path = folder / f"t{index}.png"
            if path.is_file():
                images_by_state[key == "on"] = bpy.data.images.load(str(path), check_existing=True)
    image_pairs = {}
    lamp_nodes = []
    for material in bpy.data.materials:
        if not material.use_nodes or not material.node_tree:
            continue
        for node in list(material.node_tree.nodes):
            if node.type != "TEX_IMAGE" or not node.image:
                continue
            source = Path(bpy.path.abspath(node.image.filepath)).resolve()
            if source.parent != folder:
                continue
            node.interpolation = "Closest"
            name = node.get("dimensium_animation", source.stem)
            for shader in list(material.node_tree.nodes):
                if shader.type != "BSDF_PRINCIPLED":
                    continue
                base = shader.inputs["Base Color"]
                if not any(link.from_node == node for link in base.links):
                    continue
                label = material.name
                if label not in settings and label[-4:-3] == "." and label[-3:].isdigit():
                    label = label[:-4]
                lamp = lamps.get(label.partition("_")[0] + "_")
                props = settings.get(label, {}).copy()
                if props.get("Metallic"):
                    connect_normal(material.node_tree, shader, folder, name)
                if label.startswith("DMFloor_") and hasattr(material, "use_backface_culling"):
                    material.use_backface_culling = True
                if lamp:
                    states = images_by_state
                    gate = lamp.get("source") in ("repeater", "comparator")
                    pair = tuple(lamp.get("images") or ())
                    if len(pair) == 2:
                        if pair not in image_pairs:
                            image_pairs[pair] = {}
                            for state, index in enumerate(pair):
                                path = folder / f"t{index}.png"
                                if isinstance(index, int) and index > 0 and path.is_file():
                                    image_pairs[pair][bool(state)] = bpy.data.images.load(str(path), check_existing=True)
                        states = image_pairs[pair]
                    # Only animate a gate's top plate. Its base and support have independent materials.
                    if not gate or source.stem in {f"t{i}" for i in pair}:
                        props["Emission Strength"] = 0
                        lamp_nodes.append((node, shader.inputs.get("Emission Strength"), lamp, states))
                for key, value in props.items():
                    socket = shader.inputs.get(key)
                    if socket is None and key == "Transmission Weight":
                        socket = shader.inputs.get("Transmission")
                    if key == "Emission Strength":
                        emission = shader.inputs.get("Emission Color") or shader.inputs.get("Emission")
                        if emission is not None and not emission.is_linked:
                            material.node_tree.links.new(node.outputs["Color"], emission)
                    if socket is not None and not socket.is_linked:
                        socket.default_value = value
                alpha = shader.inputs["Alpha"]
                # Some importers create a second image node for transparency.
                # Preserve hand-authored procedural alpha masks.
                if alpha.is_linked:
                    old = alpha.links[0].from_node
                    if old.type != "TEX_IMAGE" or not old.image:
                        continue
                    if old.image != node.image:
                        mask_path = Path(bpy.path.abspath(old.image.filepath)).resolve()
                        if mask_path != folder / (name + "_opacity.png"):
                            continue
                if not alpha.is_linked or alpha.links[0].from_node != node:
                    material.node_tree.links.new(node.outputs["Alpha"], alpha)
                if hasattr(material, "blend_method") and material.blend_method == "OPAQUE":
                    material.blend_method = "HASHED"
            if name not in animations:
                continue
            images = {}
            sequence = animations[name]
            for index, duration in sequence:
                if not isinstance(index, int) or index < 1 or not isinstance(duration, int) or duration < 1:
                    raise ValueError("Invalid frame in animations.json")
                path = folder / f"t{index}.png"
                if path.is_file():
                    images[index] = bpy.data.images.load(str(path), check_existing=True)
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

        for node, strength, track, states in lamp_nodes:
            try:
                active = powered(track, ticks, length)
                if active in states and node.image != states[active]:
                    node.image = states[active]
                if strength is not None and not strength.is_linked:
                    strength.default_value = float(active) * {"torch": 7 / 15, "repeater": 0, "comparator": 0}.get(track.get("source"), 1)
            except ReferenceError:
                continue
        for obj, track, slot in smoke:
            try:
                obj.location, age, scale = smoke_pose(track["outlet"], ticks, slot, track.get("source"))
                obj.scale = (scale if powered(track, ticks - age, length) else 0,) * 3
            except ReferenceError:
                continue

    handlers = bpy.app.handlers.frame_change_pre
    for handler in list(handlers):
        if getattr(handler, "dimensium_folder", None) == str(folder):
            handlers.remove(handler)
    if targets or lamp_nodes or smoke:
        update.dimensium_folder = str(folder)
        handlers.append(update)
        update(bpy.context.scene)
    print(f"Dimensium animated texture nodes: {len(targets)}")


if __name__ == "__main__":
    text = getattr(getattr(bpy.context, "space_data", None), "text", None)
    path = getattr(text, "filepath", "") or globals().get("__file__")
    if not path:
        raise RuntimeError("Open the exported animate.py file in Blender's Text Editor first.")
    script = Path(bpy.path.abspath(path)).resolve()
    save = script.name == "save_selection.py"
    if save:
        import sys
        if not bpy.app.background or "--factory-startup" not in sys.argv:
            raise RuntimeError("Use blender --background --factory-startup --python save_selection.py")
        output = script.with_name("selection.blend")
        if output.exists():
            raise FileExistsError(output)
        bpy.ops.wm.read_factory_settings(use_empty=True)
    if save or script.name == "import_selection.py":
        model = script.parent / "selection.obj"
        if not model.is_file():
            raise FileNotFoundError(model)
        if hasattr(bpy.ops.wm, "obj_import"):
            bpy.ops.wm.obj_import(filepath=str(model), use_split_objects=True)
        else:
            bpy.ops.import_scene.obj(filepath=str(model))
    setup(script.parent)
    if save:
        bpy.ops.file.pack_all()
        bpy.ops.wm.save_as_mainfile(filepath=str(output), check_existing=True)
