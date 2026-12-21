"""The overlay must reject source drift before editing either native file."""
import importlib.util
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('alpha_tracking', ROOT / 'scripts/patch_replacement_alpha_tracking.py')
patcher = importlib.util.module_from_spec(spec)
spec.loader.exec_module(patcher)


class ReplacementAlphaTrackingTest(unittest.TestCase):
    def test_rejects_missing_body(self):
        with self.assertRaises(RuntimeError):
            patcher.patch(patcher.CALL, patcher.DECL)

    def test_rejects_extra_caller(self):
        with self.assertRaises(RuntimeError):
            patcher.patch(patcher.OLD + patcher.CALL + patcher.CALL, patcher.DECL)

    def test_rejects_header_drift(self):
        with self.assertRaises(RuntimeError):
            patcher.patch(patcher.OLD + patcher.CALL, '')
