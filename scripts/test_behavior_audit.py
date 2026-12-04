"""Tests for behavior_audit.py: forensics on fake unit histories.

Run: python3 scripts/test_behavior_audit.py
"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import behavior_audit as ba


def orders(*pairs):
    return list(pairs)


def behaved(*pairs):
    return list(pairs)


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

    def test_ranged_death_without_recent_move_reports(self):
        o = orders((800, "#AttackUnit"), (857, "#Move"), (887, "#AttackUnit"))
        rep = ba.check_stillness("Dragoon", 130, 919, o)
        self.assertIsNotNone(rep)
        self.assertIn("62f", rep)

    def test_boundary_twenty_is_quiet(self):
        o = orders((880, "#Move"), (887, "#AttackUnit"))
        self.assertIsNone(ba.check_stillness("Dragoon", 130, 900, o))

    def test_twenty_one_reports(self):
        o = orders((879, "#Move"), (887, "#AttackUnit"))
        self.assertIsNotNone(ba.check_stillness("Dragoon", 130, 900, o))

    def test_melee_is_exempt(self):
        o = orders((800, "#AttackUnit"))
        self.assertIsNone(ba.check_stillness("Zealot", 7, 900, o))

    def test_never_moved_reports(self):
        o = orders((800, "#AttackUnit"), (850, "#Guard"))
        rep = ba.check_stillness("Dragoon", 131, 900, o)
        self.assertIsNotNone(rep)
        self.assertIn("never moved", rep)

    def test_moving_to_the_end_is_quiet(self):
        o = orders((880, "#Move"), (895, "#Move"))
        self.assertIsNone(ba.check_stillness("Dragoon", 131, 900, o))

    def test_workers_are_exempt(self):
        o = orders((800, "#HoldPosition"))
        self.assertIsNone(ba.check_stillness("Probe", 9, 900, o))


class EndToEndTest(unittest.TestCase):

    # Real DeathWatch triple from Drag_v_Zeal (dragoon #130, died f919):
    # the Kite/Attack flap interleaved with three-chain variants, plus
    # a 62-frame stillness before death.
    LOG = """DEATHWATCH Our Dragoon #130 3/100 (1/80) [2943, 2135](91, 66) died f919 at [2943, 2135](91, 66)
DEATHWATCH orders: f544 #AttackUnit; f554 #Move; f578 #AttackUnit; f588 #Move; f642 #AttackUnit; f654 #Move; f672 #Guard; f673 #PlayerGuard; f674 #Move; f676 #AttackUnit; f686 #Move; f716 #AttackUnit; f726 #Move; f728 #AttackUnit; f763 #Move; f771 #AttackUnit; f790 #Move; f798 #AttackUnit; f857 #Move; f887 #AttackUnit
DEATHWATCH behaved: f654 Kite/KiteAway; f674 Kite/Volley; f684 Volley/KiteAway/Kite; f686 Kite/KiteAway; f714 Kite/Attack; f724 Attack/KiteAway/Kite; f726 Kite/Attack; f729 Attack; f761 Attack/KiteAway/Kite; f763 Kite/KiteAway; f769 Kite/Attack; f772 Attack; f788 Attack/KiteAway/Kite; f790 Kite/KiteAway; f796 Kite/Attack; f799 Attack; f855 Attack/KiteAway/Kite; f857 Kite/KiteAway; f885 Kite/Attack; f895 Attack
919 | 0:38 | DEBUG | DEATHWATCH Our Dragoon #130 3/100 (1/80) [2943, 2135](91, 66) died f919 at [2943, 2135](91, 66)
"""

    def test_parses_duplicate_blocks_once(self):
        deaths = ba.parse_deaths(self.LOG)
        self.assertEqual(len(deaths), 1)
        self.assertEqual(deaths[0].unit_id, 130)
        self.assertEqual(deaths[0].frame, 919)
        self.assertEqual([f for f, _ in deaths[0].orders][-2:], [857, 887])
        self.assertEqual(len(deaths[0].behaved), 20)

    def test_real_flap_names_its_edges(self):
        out = ba.audit_text(self.LOG)
        self.assertIn("### Abnormal behavior cycles: Dragoon #130 "
                      "[Kite/KiteAway->Kite/attack x4, "
                      "Kite/attack->attack x4, "
                      "attack->attack/KiteAway/Kite x3]", out)
        self.assertIn("Dragoon #130 died f919, no move since f857 (62f gap)", out)


if __name__ == "__main__":
    unittest.main(verbosity=2)
