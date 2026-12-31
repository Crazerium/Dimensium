"""Headless tests for the Blender script shipped with the OBJ exporter."""
import runpy
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

with patch.dict(sys.modules, {"bpy": SimpleNamespace(path=SimpleNamespace(abspath=str))}):
    script = runpy.run_path(str(Path(__file__).resolve().parents[1] /
                                "src/main/resources/assets/dimensium/export/animate.py"))
    simulate = script["simulate"]


class AlphaTest(unittest.TestCase):
    def test_imported_alpha_uses_the_alpha_socket_and_preserves_custom_masks(self):
        folder = Path("textures").resolve()
        image = SimpleNamespace(filepath=folder / "t1.png")
        node = SimpleNamespace(type="TEX_IMAGE", image=image, outputs={"Alpha": object()})
        mask = SimpleNamespace(type="TEX_IMAGE", image=SimpleNamespace(filepath=folder / "t1_opacity.png"))
        custom = SimpleNamespace(type="TEX_IMAGE", image=SimpleNamespace(filepath=folder / "custom.png"))
        for old, socket, change in ((None, None, True), (node, object(), True), (mask, object(), True),
                                    (node, node.outputs["Alpha"], False), (custom, object(), False),
                                    (SimpleNamespace(type="MATH"), object(), False)):
            with self.subTest(old=old, socket=socket):
                link = SimpleNamespace(from_node=old, from_socket=socket)
                alpha = SimpleNamespace(is_linked=old is not None, links=[link])
                tree = Mock()
                shader = SimpleNamespace(inputs={"Alpha": alpha})
                script["connect_alpha"](tree, shader, node, folder, "t1")
                if change:
                    tree.links.new.assert_called_once_with(node.outputs["Alpha"], alpha)
                else:
                    tree.links.new.assert_not_called()


def node(pos, kind, meta=0, level=0, **extra):
    return dict(pos=pos, kind=kind, meta=meta, level=level, **extra)


def run(*nodes):
    return simulate(dict(nodes=nodes, ticks=30))[1]


class RedstoneTest(unittest.TestCase):
    def test_wire_delay_and_lamp_decay(self):
        self.assertEqual(run(
            node((0, 0, 0), "source", events=[[1, 15], [7, 0]]),
            node((1, 0, 0), "wire"),
            node((2, 0, 0), "repeater", 5, label="gate"),
            node((3, 0, 0), "lamp", label="lamp")),
            {"gate": [5, 11], "lamp": [5, 15]})

    def test_repeater_lock(self):
        self.assertEqual(run(
            node((0, 0, 0), "constant", level=15),
            node((1, 0, 0), "repeater", 1, label="gate"),
            node((1, 0, 1), "repeater", 0, 15),
            node((1, 0, 2), "constant", level=15)), {"gate": []})

    def test_torch_inverts_support(self):
        self.assertEqual(run(
            node((0, 0, 0), "source", 2, 15, events=[[3, 0]]),
            node((1, 0, 0), "solid"),
            node((1, 1, 0), "torch", 5, label="torch"),
            node((2, 1, 0), "lamp", label="light")),
            {"torch": [5], "light": [5]})

    def test_wire_attenuation(self):
        for n in (15, 16):
            self.assertEqual(run(node((0, 0, 0), "constant", level=15),
                                 *(node((x, 0, 0), "wire") for x in range(1, n+1)),
                                 node((n+1, 0, 0), "lamp", label="end")),
                             {"end": [0] if n == 15 else []})

    def test_wire_does_not_light_adjacent_parallel_lamps(self):
        self.assertEqual(run(node((0, 0, 0), "source", level=15),
                             node((1, 0, 0), "wire"),
                             node((1, 0, 1), "lamp", label="side"),
                             node((2, 0, 0), "lamp", label="end")),
                         {"side": [], "end": [0]})

    def test_comparator_subtract_and_compare(self):
        inputs = [node((0, 0, 0), "source", level=6),
                  node((1, 0, 1), "source", level=6, events=[[5, 1]])]
        self.assertEqual(run(*inputs, node((1, 0, 0), "comparator", 1, label="c")), {"c": [2]})
        self.assertEqual(run(*inputs, node((1, 0, 0), "comparator", 5, label="c")), {"c": [7]})

    def test_torch_feedback_clock(self):
        # Wall torch powers an upper block. The adjacent wire feeds its support.
        trace = run(node((0, 0, 0), "solid"),
                    node((1, 0, 0), "torch", 1, label="osc"),
                    node((1, 1, 0), "solid"),
                    node((0, 1, 0), "wire"))
        self.assertEqual(trace["osc"][:5], [2, 4, 6, 8, 10])


if __name__ == "__main__":
    unittest.main()
