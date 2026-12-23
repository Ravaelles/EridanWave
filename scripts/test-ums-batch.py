#!/usr/bin/env python3
"""Acceptance tests for ums-batch.sh pre-flight behavior (queue item 8).

The batch game path itself stays live-run verified (attach flake makes
CI-style game launches nondeterministic), but everything before the
first launch is deterministic and pinned here:
- unknown args, --filter/--maps conflicts, invalid or wine-overwritten
  --ab env names exit 2 with a reason, launching nothing;
- an ambiguous --maps name aborts before any game with the candidate
  list, instead of playing the wrong map.

Run: python3 scripts/test-ums-batch.py
"""
import os
import subprocess
import sys
import tempfile
import unittest

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def run_batch(args, timeout=30):
    env = dict(os.environ)
    for k in ("ERIDANWAVE_AB_CHILD",):
        env.pop(k, None)
    return subprocess.run(
        ["bash", "scripts/ums-batch.sh", *args], cwd=REPO, env=env,
        capture_output=True, text=True, timeout=timeout)


class PreflightTest(unittest.TestCase):
    def test_unknown_arg_exits_2(self):
        r = run_batch(["--bogus"])
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("unknown arg", r.stderr)

    def test_filter_and_maps_conflict_exits_2(self):
        r = run_batch(["--filter=x", "--maps=y"])
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("pick one of", r.stderr)

    def test_ab_reserved_name_exits_2(self):
        r = run_batch(["--ab=ERIDANWAVE_FRAMESKIP"])
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("overwritten by wine-run", r.stderr)

    def test_ab_invalid_name_exits_2(self):
        r = run_batch(["--ab=9bad"])
        self.assertEqual(r.returncode, 2, r.stderr)
        self.assertIn("valid env name", r.stderr)

    def test_ambiguous_map_aborts_before_launch_with_candidates(self):
        with tempfile.TemporaryDirectory() as d:
            r = run_batch(["--maps=1Drag_v_1Zeal", f"--log-dir={d}/out"])
            self.assertNotEqual(r.returncode, 0, r.stdout + r.stderr)
            self.assertIn("matches", r.stderr)
            self.assertIn("1Drag_v_1Zeal.scm", r.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
