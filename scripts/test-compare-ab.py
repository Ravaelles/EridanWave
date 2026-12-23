#!/usr/bin/env python3
"""Acceptance tests for compare-ab.py (ums-batch --ab rollup).

Run: python3 scripts/test-compare-ab.py
Synthetic summary.tsv fixtures: infra rows (TIMEOUT/NOATTACH/
UNKNOWN) must never enter averages, waste parses the VolleyWaste
"NNf total" tail, missing files exit 2 instead of nan-averaging.
"""
import importlib.util
import os
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
_spec = importlib.util.spec_from_file_location("compare_ab", os.path.join(os.path.dirname(os.path.abspath(__file__)), "compare-ab.py"))
compare_ab = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(compare_ab)

# Mirrors the real ums-batch.sh summary header, so a producer-side
# column rename breaks these fixtures instead of passing silently.
HEADER = "map\tgame\tresult\tkilled\tlost\thits\tflap\twaste\tframes\tseconds\n"


def write_tsv(path, rows):
    with open(path, "w", newline="") as fh:
        fh.write(HEADER)
        for row in rows:
            fh.write("\t".join(str(x) for x in row) + "\n")


class NumTest(unittest.TestCase):
    def test_finite_only(self):
        self.assertEqual(compare_ab.num("12"), 12.0)
        self.assertEqual(compare_ab.num("12.5"), 12.5)
        self.assertIsNone(compare_ab.num("nan"))
        self.assertIsNone(compare_ab.num("inf"))
        self.assertIsNone(compare_ab.num(""))
        self.assertIsNone(compare_ab.num(None))
        self.assertIsNone(compare_ab.num("abc"))


class AggregateTest(unittest.TestCase):
    def rows(self):
        return [
            {"map": "m1", "result": "VICTORY", "killed": "10", "lost": "2", "hits": "5", "waste": "117f total"},
            {"map": "m1", "result": "DEFEAT", "killed": "8", "lost": "9", "hits": "3", "waste": "40"},
            {"map": "m1", "result": "TIMEOUT", "killed": "99", "lost": "99", "hits": "99", "waste": "99"},
            {"map": "m1", "result": "UNKNOWN", "killed": "99", "lost": "99", "hits": "99", "waste": "99"},
            {"map": "m2", "result": "NOATTACH", "killed": "?", "lost": "?", "hits": "?", "waste": "?"},
        ]

    def test_counts_and_infra_exclusion(self):
        per_map, total = compare_ab.aggregate(self.rows())
        m1 = per_map["m1"]
        self.assertEqual((m1["W"], m1["L"], m1["T"], m1["infra"]), (1, 1, 0, 2))
        # infra row values never enter the averages
        self.assertEqual(m1["killed"], [10.0, 8.0])
        self.assertEqual(m1["lost"], [2.0, 9.0])
        # waste: summary-tail regex and plain numbers both parse
        self.assertEqual(m1["waste"], [117.0, 40.0])
        self.assertEqual(per_map["m2"]["infra"], 1)
        self.assertEqual(per_map["m2"]["killed"], [])
        self.assertEqual(total["W"], 1)

    def test_empty_rows_aggregate_to_zero(self):
        per_map, total = compare_ab.aggregate([])
        self.assertEqual(per_map, {})
        self.assertEqual((total["W"], total["L"], total["T"], total["infra"]), (0, 0, 0, 0))
        self.assertEqual(total["killed"], [])

    def test_avg_text_empty_is_dash(self):
        self.assertEqual(compare_ab.avg_text([]), "-")
        self.assertEqual(compare_ab.avg_text([2.0, 4.0]), "3.0")


class CliTest(unittest.TestCase):
    def test_side_by_side_output_and_missing_file(self):
        with tempfile.TemporaryDirectory() as d:
            a = os.path.join(d, "A.tsv")
            b = os.path.join(d, "B.tsv")
            write_tsv(a, [("m1", 1, "VICTORY", 10, 2, 5, "-", 100, "?", 25), ("m1", 2, "DEFEAT", 8, 9, 3, "-", 40, "?", 25)])
            write_tsv(b, [("m1", 1, "VICTORY", 16, 0, 7, "-", 10, "?", 25), ("m1", 2, "VICTORY", 16, 1, 7, "-", 20, "?", 25)])
            repo = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
            r = subprocess.run([sys.executable, os.path.join(repo, "scripts/compare-ab.py"), a, b, "ERIDANWAVE_TEST"],
                               capture_output=True, text=True, timeout=30)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertIn("TOTAL", r.stdout)
            self.assertIn("2W-0L", r.stdout)
            self.assertIn("+7.0", r.stdout)  # killed delta: B avg 16 - A avg 9
            missing = subprocess.run([sys.executable, os.path.join(repo, "scripts/compare-ab.py"), a, os.path.join(d, "nope.tsv"), "X"],
                                     capture_output=True, text=True, timeout=30)
            self.assertEqual(missing.returncode, 2)


if __name__ == "__main__":
    unittest.main(verbosity=2)
