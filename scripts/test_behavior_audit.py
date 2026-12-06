"""Tests for behavior_audit.py: forensics on fake unit histories.

Run: python3 scripts/test_behavior_audit.py
"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import behavior_audit as ba


class AliasTest(unittest.TestCase):

    def test_attack_orders_collapse_to_one_token(self):
        self.assertEqual(ba.normalize_chain("Attack"), "attack")
        self.assertEqual(ba.normalize_chain("AttackUnit"), "attack")
        self.assertEqual(ba.normalize_chain("#AttackUnit"), "attack")
        self.assertEqual(ba.normalize_chain("Kite/AttackUnit"), "Kite/attack")
        self.assertEqual(ba.normalize_chain("Kite/Attack"), "Kite/attack")

    def test_force_attack_stays_distinct(self):
        # Different leg, different doctrine question - never merge.
        self.assertNotEqual(ba.normalize_chain("ForceAttack"), ba.normalize_chain("Attack"))
        self.assertEqual(ba.normalize_chain("Kite/KiteAway"), "Kite/KiteAway")

    def test_consecutive_duplicates_collapse(self):
        chains = ["Kite/Attack", "Kite/AttackUnit", "Kite/Attack", "Kite/AttackUnit"]
        self.assertEqual(ba.compress([ba.normalize_chain(c) for c in chains]), ["Kite/attack"])


class StripPrefixTest(unittest.TestCase):

    def test_dash_timestamps_compare_equal(self):
        # Owner order: "11-Attack" and "12-Attack" are one and the same
        # Attack - the timestamp prefix never splits a behavior.
        self.assertEqual(ba.strip_frame_prefix("11-Attack"), (11, "Attack"))
        self.assertEqual(ba.strip_frame_prefix("12-Attack"), (12, "Attack"))

    def test_framed_and_focus_lines(self):
        self.assertEqual(ba.strip_frame_prefix("f654 Kite/KiteAway"), (654, "Kite/KiteAway"))
        self.assertEqual(ba.strip_frame_prefix("654 Kite/Attack"), (654, "Kite/Attack"))
        self.assertEqual(ba.strip_frame_prefix("89 74 Kite/KiteAway"), (89, "Kite/KiteAway"))

    def test_bare_message_passes_through(self):
        self.assertEqual(ba.strip_frame_prefix("Kite/Attack"), (None, "Kite/Attack"))


class CycleTest(unittest.TestCase):

    def test_clean_alternation_reports(self):
        chains = ["Kite/Attack", "Attack", "Kite/Attack", "Attack"]
        runs = ba.find_cycles(chains)
        self.assertEqual(len(runs), 1)
        first, second, alternations = runs[0]
        self.assertEqual((first, second), ("Kite/attack", "attack"))
        self.assertEqual(alternations, 3)

    def test_healthy_cadence_stays_quiet(self):
        chains = ["Kite/KiteAway", "Volley/KiteAway/Kite", "Kite/Volley",
                  "Kite/KiteAway", "Volley/KiteAway/Kite", "Kite/Volley"]
        self.assertEqual(ba.find_cycles(chains), [])

    def test_two_alternations_are_not_a_cycle(self):
        self.assertEqual(ba.find_cycles(["A", "B", "A"]), [])

    def test_window_keeps_only_last_thirty(self):
        flap = (["X", "Y"] * 10)[:20]
        clean = (["Kite/KiteAway", "Volley/KiteAway/Kite"] * 10)[:30]
        # Last 30 of 40 events: 10 flap events plus the whole clean
        # cadence. Both bidirectional runs report, most alternations
        # first - a human judges which one killed the hull.
        self.assertEqual(ba.find_cycles((flap + clean)[-ba.CYCLE_WINDOW:]),
                         [("Kite/KiteAway", "Volley/KiteAway/Kite", 19), ("X", "Y", 9)])


class StillnessTest(unittest.TestCase):

    def test_trail_stillness_reports(self):
        trail = [(871, 2930, 2130), (895, 2940, 2132)]
        rep = ba.check_stillness("Dragoon", 130, 919, (2943, 2135), trail)
        self.assertIsNotNone(rep)
        self.assertIn("24f", rep)
        self.assertIn("4px", rep)

    def test_boundary_sixteen_is_quiet(self):
        self.assertIsNone(ba.check_stillness("Dragoon", 130, 100, (0, 0), [(80, 16, 0)]))

    def test_just_inside_reports(self):
        rep = ba.check_stillness("Dragoon", 130, 100, (0, 0), [(80, 15, 0)])
        self.assertIsNotNone(rep)
        self.assertIn("20f", rep)

    def test_mover_is_quiet(self):
        self.assertIsNone(ba.check_stillness("Dragoon", 130, 100, (0, 0), [(80, 200, 0)]))

    def test_short_life_stays_quiet(self):
        # No sample old enough to judge a 20f window - not evidence.
        self.assertIsNone(ba.check_stillness("Dragoon", 130, 30, (0, 0), [(25, 0, 0)]))

    def test_melee_is_exempt(self):
        self.assertIsNone(ba.check_stillness("Zealot", 7, 900, (0, 0), [(800, 0, 0)]))

    def test_workers_are_exempt(self):
        self.assertIsNone(ba.check_stillness("Probe", 9, 900, (0, 0), [(800, 0, 0)]))


class EndToEndTest(unittest.TestCase):

    # Real DeathWatch triple from Drag_v_Zeal (dragoon #130, died f919):
    # the Kite/Attack flap interleaved with three-chain variants, plus
    # a position trail proving the 24-frame stillness before death.
    # (The trail lines are the new format; the orders/behaved above are
    # verbatim from the game log.)
    LOG = """DEATHWATCH Our Dragoon #130 3/100 (1/80) [2943, 2135](91, 66) died f919 at [2943, 2135](91, 66)
DEATHWATCH orders: f544 #AttackUnit; f554 #Move; f578 #AttackUnit; f588 #Move; f642 #AttackUnit; f654 #Move; f672 #Guard; f673 #PlayerGuard; f674 #Move; f676 #AttackUnit; f686 #Move; f716 #AttackUnit; f726 #Move; f728 #AttackUnit; f763 #Move; f771 #AttackUnit; f790 #Move; f798 #AttackUnit; f857 #Move; f887 #AttackUnit
DEATHWATCH behaved: f654 Kite/KiteAway; f674 Kite/Volley; f684 Volley/KiteAway/Kite; f686 Kite/KiteAway; f714 Kite/Attack; f724 Attack/KiteAway/Kite; f726 Kite/Attack; f729 Attack; f761 Attack/KiteAway/Kite; f763 Kite/KiteAway; f769 Kite/Attack; f772 Attack; f788 Attack/KiteAway/Kite; f790 Kite/KiteAway; f796 Kite/Attack; f799 Attack; f855 Attack/KiteAway/Kite; f857 Kite/KiteAway; f885 Kite/Attack; f895 Attack
DEATHWATCH trail: f823 [2890, 2105]; f847 [2915, 2118]; f871 [2930, 2130]; f895 [2940, 2132]
919 | 0:38 | DEBUG | DEATHWATCH Our Dragoon #130 3/100 (1/80) [2943, 2135](91, 66) died f919 at [2943, 2135](91, 66)
"""

    def test_parses_duplicate_blocks_once(self):
        deaths = ba.parse_deaths(self.LOG)
        self.assertEqual(len(deaths), 1)
        self.assertEqual(deaths[0].unit_id, 130)
        self.assertEqual(deaths[0].frame, 919)
        self.assertEqual([f for f, _ in deaths[0].orders][-2:], [857, 887])
        self.assertEqual(len(deaths[0].behaved), 20)
        self.assertEqual(deaths[0].trail[-1], (895, 2940, 2132))

    def test_real_flap_names_its_edges(self):
        out = ba.audit_text(self.LOG)
        self.assertIn("### Abnormal behavior cycles: Dragoon #130 "
                      "[Kite/KiteAway->Kite/attack x4, "
                      "Kite/attack->attack x4, "
                      "attack->attack/KiteAway/Kite x3]", out)
        self.assertIn("Dragoon #130 died f919, moved 4px in last 24f (f895)", out)

    def test_old_logs_without_trails_stay_quiet_on_stillness(self):
        out = ba.audit_text(self.LOG.split("DEATHWATCH trail:")[0])
        self.assertIn("### Abnormal stillness: none (no position trails logged)", out)


class TopTransitionsTest(unittest.TestCase):

    def test_prefixed_chains_group_by_behavior(self):
        # Frame prefixes never split a behavior: "11-Attack" and
        # "12-Attack" count one edge, not two singletons below min_count.
        chains = ["11-Attack", "12-Kite/KiteAway", "13-Attack",
                  "14-Kite/KiteAway", "15-Attack", "16-Kite/KiteAway"]
        trans = ba.top_transitions(chains)
        self.assertIn(("attack", "Kite/KiteAway", 3), trans)
        # The reverse edge fires only twice - below min_count it stays
        # quiet instead of naming half a rotation.
        self.assertNotIn(("Kite/KiteAway", "attack", 2), trans)

    def test_rare_edges_stay_quiet(self):
        chains = ["Attack", "Kite/KiteAway", "Attack"]
        self.assertEqual(ba.top_transitions(chains), [])


if __name__ == "__main__":
    unittest.main(verbosity=2)
