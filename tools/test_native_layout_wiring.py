"""Guard Xposed wiring which cannot execute in a local Android unit test.

Run: python3 -m unittest discover -s tools -p 'test_*.py' -v
Window behavior itself is covered by NativeVideoLayoutTest and device comparison.
"""
from pathlib import Path
import re
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
from hook_sources import read_hooks

SOURCE = read_hooks(Path(__file__).resolve().parents[1] /
                    "app/src/main/kotlin/xyz/kejiyu/hongguo/hooks")


def function_body(name):
    match = re.search(r"^[ \t]*(?:private|internal) fun (?:Hooks\.)?" + re.escape(name) + r"\(",
                      SOURCE, re.M)
    if not match:
        raise AssertionError("missing function: " + name)
    start = match.start()
    depth = 0
    opened = False
    for index in range(SOURCE.index('{', start), len(SOURCE)):
        if SOURCE[index] == '{':
            depth += 1
            opened = True
        elif SOURCE[index] == '}':
            depth -= 1
            if opened and depth == 0:
                return SOURCE[start:index + 1]
    raise AssertionError("incomplete function: " + name)


class NativeLayoutWiringTest(unittest.TestCase):
    def test_status_toggle_does_not_reconfigure_the_host_player(self):
        for name in ("applyCleanTop", "showStatusBar", "applyNavBar", "showNavBar"):
            body = function_body(name)
            self.assertNotIn("refreshShortVideoWindowLayout", body)
            self.assertNotIn("refreshOneShortVideoHolder", body)

    def test_status_restore_does_not_clear_native_edge_to_edge(self):
        body = function_body("showStatusBar")
        for mutation in ("clearFlags", "systemUiVisibility", "layoutInDisplayCutoutMode", "setDecorFitsSystemWindows"):
            self.assertNotIn(mutation, body)

    def test_navigation_hide_does_not_change_bottom_content_fitting(self):
        self.assertNotIn("applyBottomEdgeToEdge", function_body("applyNavBar"))

    def test_normal_bar_toggles_never_set_player_scaling(self):
        for name in ("applyCleanTop", "showStatusBar", "applyNavBar", "showNavBar"):
            self.assertNotRegex(function_body(name), r"setTextureLayout|applyVideoScale|\.layoutParams\s*=")


if __name__ == "__main__":
    unittest.main()