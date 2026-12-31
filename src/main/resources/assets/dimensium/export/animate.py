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


def connect_alpha(tree, shader, node, folder, name):
    alpha = shader.inputs["Alpha"]
    output = node.outputs["Alpha"]
    if alpha.is_linked:
        link = alpha.links[0]
        if link.from_socket == output:
            return True
        # Repair importer-generated links only. Leave custom masks and shader networks alone.
        old = link.from_node
        if old.type != "TEX_IMAGE" or not old.image:
            return False
        if old.image != node.image:
            path = Path(bpy.path.abspath(old.image.filepath)).resolve()
            if path not in (folder / (name + ".png"), folder / (name + "_opacity.png")):
                return False
    tree.links.new(output, alpha)
    return True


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


# Coordinates are in Minecraft space. The low two metadata bits point to the
# INPUT side of repeaters and comparators in 1.7.10.
CARDINAL = ((0, 0, 1), (-1, 0, 0), (0, 0, -1), (1, 0, 0))
DOWN, UP = (0, -1, 0), (0, 1, 0)
NEIGHBOURS = CARDINAL + (DOWN, UP)
MOUNT = (UP, CARDINAL[1], CARDINAL[3], CARDINAL[2], CARDINAL[0], DOWN, DOWN, UP)
DIODES = ('repeater', 'comparator')


def offset(p, d):
    return p[0]+d[0], p[1]+d[1], p[2]+d[2]


def simulate(circuit):
    """Build a finite, seekable animation from discrete redstone updates."""
    from collections import deque
    length = max(1, min(1200, int(circuit['ticks'])))
    rows = circuit['nodes']
    if len(rows) > 4096:
        raise ValueError('Circuit exceeds 4096 cells')
    nodes = {tuple(n['pos']): n for n in rows}
    kind = {p: n['kind'] for p, n in nodes.items()}
    meta = {p: n['meta'] for p, n in nodes.items()}
    power = {p: min(15, max(0, int(n['level']))) for p, n in nodes.items()}
    outputs = {p: [] for p in nodes if nodes[p].get('label')}
    contacts = {p: [offset(p, d) for d in NEIGHBOURS if offset(p, d) in nodes] for p in nodes}
    solids = [p for p in nodes if kind[p] == 'solid']
    wires = {p for p in nodes if kind[p] == 'wire'}
    links = {p: [] for p in wires}
    for p in wires:
        for direction in CARDINAL:
            q = offset(p, direction)
            if q in wires:
                links[p].append(q)
            elif kind.get(q) == 'solid' and offset(p, UP) not in nodes and offset(q, UP) in wires:
                links[p].append(offset(q, UP))
            elif q not in nodes and offset(q, DOWN) in wires:
                links[p].append(offset(q, DOWN))

    # A straight run powers its ends and support, not lamps along its sides.
    dust_outputs = {}
    for p in wires:
        connected = set()
        for i, direction in enumerate(CARDINAL):
            q = offset(p, direction)
            if (kind.get(q) in ('source', 'constant', 'torch', 'wire')
                    or kind.get(q) in DIODES and (meta[q] & 1) == (i & 1)
                    or any(v[0] == q[0] and v[2] == q[2] for v in links[p])):
                connected.add(i)
        dust_outputs[p] = {offset(p, DOWN)}
        for i, direction in enumerate(CARDINAL):
            if not connected or ((i+2) % 4 in connected and all((a & 1) == (i & 1) for a in connected)):
                dust_outputs[p].add(offset(p, direction))

    events = {}
    for p, n in nodes.items():
        if kind[p] == 'source':
            for t, value in n.get('events', ()):
                if 0 <= t < length:
                    events.setdefault(int(t), {})[p] = max(0, min(15, int(value)))
    changes = sorted(events, reverse=True)
    pending = {}
    devices = [p for p in nodes if kind[p] in ('torch', 'lamp') + DIODES]

    def signal(q, receiver):
        k = kind.get(q)
        if k is None or k == 'lamp':
            return 0
        if k == 'wire' and receiver not in dust_outputs[q] and kind.get(receiver) not in DIODES:
            return 0
        if k in DIODES and offset(q, CARDINAL[(meta[q]+2) & 3]) != receiver:
            return 0
        if k == 'torch' and offset(q, MOUNT[meta[q] & 7]) == receiver:
            return 0
        return power[q]

    def conductor(p, dust):
        level = 0
        for q in contacts[p]:
            k = kind[q]
            if k == 'wire' and dust and p in dust_outputs[q]:
                level = max(level, power[q])
            elif k in DIODES or k == 'constant' or (k == 'torch' and offset(q, UP) == p):
                level = max(level, signal(q, p))
            elif k == 'source' and offset(q, MOUNT[meta[q] & 7]) == p:
                level = max(level, power[q])
        return level

    def settle():
        for p in solids:
            power[p] = conductor(p, False)
        queue = deque()
        for p in wires:
            power[p] = max((signal(q, p) for q in contacts[p] if q not in wires), default=0)
            if power[p]:
                queue.append(p)
        while queue:
            p = queue.popleft()
            for q in links[p]:
                if power[q] < power[p]-1:
                    power[q] = power[p]-1
                    queue.append(q)
        for p in solids:
            power[p] = conductor(p, True)

    def desired(p):
        k, m = kind[p], meta[p]
        if k == 'lamp':
            return (15, 0) if any(signal(q, p) for q in contacts[p]) else (0, 4)
        if k == 'torch':
            base = offset(p, MOUNT[m & 7])
            driven = signal(base, p)
            return (0 if driven else 15), 2
        rear = signal(offset(p, CARDINAL[m & 3]), p)
        sides = [offset(p, CARDINAL[(m + i) & 3]) for i in (1, 3)]
        if k == 'repeater':
            if any(kind.get(q) in DIODES and signal(q, p) for q in sides):
                return power[p], 0
            return (15 if rear else 0), 2 + 2 * ((m >> 2) & 3)
        side = max(signal(q, p) for q in sides)
        value = max(0, rear-side) if m & 4 else (rear if rear >= side else 0)
        return value, 2

    tick = 0
    while tick < length:
        if changes and changes[-1] == tick:
            power.update(events[changes.pop()])
        for p, (due, value) in list(pending.items()):
            if due == tick:
                power[p] = value
                del pending[p]
        settle()
        for p in devices:
            value, delay = desired(p)
            if power[p] == value:
                # A short pulse still triggers a repeater for its selected delay.
                if kind[p] != 'repeater' or not pending.get(p, (0, 0))[1] or delay == 0:
                    pending.pop(p, None)
            elif delay == 0:
                pending.pop(p, None)
                power[p] = value
            elif p not in pending or pending[p][1] != value:
                pending[p] = tick + delay, value
        for p, toggles in outputs.items():
            if bool(power[p]) != bool(len(toggles) & 1):
                toggles.append(tick)
        tick = min([length, changes[-1] if changes else length] + [item[0] for item in pending.values()])
    return length, {nodes[p]['label']: v for p, v in outputs.items()}


def powered(track, tick, length):
    return (bisect_right(track["toggles"], tick % track.get("period", length)) & 1) != 0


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
    circuit_path = root / "circuit.json"
    if circuit_path.is_file():
        try:
            circuit = json.loads(circuit_path.read_text(encoding="utf-8"))
            if circuit.get("enabled"):
                period, pulses = simulate(circuit)
                if not tracks:
                    tracks = effects.get("tracks", [])
                    length = period
                for track in tracks:
                    if track.get("label") in pulses:
                        track["toggles"] = pulses[track["label"]]
                        track["period"] = period
            elif circuit.get("warning"):
                print("Dimensium:", circuit["warning"])
        except (OSError, TypeError, ValueError, IndexError, KeyError, AttributeError) as error:
            print("Dimensium circuit ignored:", error)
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
                if not connect_alpha(material.node_tree, shader, node, folder, name):
                    continue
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
