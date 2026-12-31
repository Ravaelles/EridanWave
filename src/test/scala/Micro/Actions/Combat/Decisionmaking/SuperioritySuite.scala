package Micro.Actions.Combat.Decisionmaking

import org.scalatest.funsuite.AnyFunSuite

class SuperioritySuite extends AnyFunSuite {

  test("one verdict owns every super-strong stand-down (owner order 2026-12-31)") {
    // The army is crush-strong, twenty-fold fielded at ASU
    // 600+, or bank-rich past fifteen hundred minerals: no
    // formations, no WalkToSlot dressing, no pack rally -
    // the march goes straight at the terminus. One class
    // owns the verdict (mirror of RetreatExceptions on the
    // retreat side); legs read it instead of re-deriving
    // crush/rich conditions at every call site.
    assert(Superiority.noFormationsApplies(crushFormation = true, noWalkToSlot = false, richMineralBan = false, absoluteSuperiority = false))
    assert(Superiority.noFormationsApplies(crushFormation = false, noWalkToSlot = true, richMineralBan = false, absoluteSuperiority = false))
    assert(Superiority.noFormationsApplies(crushFormation = false, noWalkToSlot = false, richMineralBan = true, absoluteSuperiority = false))
    assert(Superiority.noFormationsApplies(crushFormation = false, noWalkToSlot = false, richMineralBan = false, absoluteSuperiority = true))
    assert( ! Superiority.noFormationsApplies(crushFormation = false, noWalkToSlot = false, richMineralBan = false, absoluteSuperiority = false))
  }

  test("no-WalkToSlot lines: twenty combat units at ASU 600 (moved from Combat, owner order 2026-12-30)") {
    def gate(combatUnits: Int = 20, armyStrengthUnits: Double = 600.0): Boolean =
      Superiority.noWalkToSlotApplies(combatUnits, armyStrengthUnits)
    assert(Superiority.noWalkToSlotMinCombatUnits == 20)
    assert(Superiority.noWalkToSlotMinArmyStrengthUnits == 600.0)
    assert(gate())
    assert(gate(combatUnits = 40, armyStrengthUnits = 1000.0))
    assert( ! gate(combatUnits = 19))
    assert( ! gate(armyStrengthUnits = 599.9))
  }

  test("past fifteen hundred banked minerals nobody dresses (moved from FormationExempt, owner order 2026-12-31)") {
    def rich(minerals: Int = 1501): Boolean =
      Superiority.richMineralBanApplies(minerals)
    assert(Superiority.formationBanMinMinerals == 1500)
    assert(rich())
    assert(rich(minerals = 5000))
    assert( ! rich(minerals = 1500))
    assert( ! rich(minerals = 0))
  }

  test("past seven hundred ASU with thirty-five combat units nothing evades and nothing dresses (owner order 2026-12-31)") {
    def absolute(asu: Double = 700.1, combatUnits: Int = 35): Boolean =
      Superiority.absoluteSuperiorityApplies(asu, combatUnits)
    assert(Superiority.absoluteSuperiorityMinArmyStrengthUnits == 700.0)
    assert(Superiority.absoluteSuperiorityMinCombatUnits == 35)
    assert(absolute())
    assert(absolute(asu = 1000.0, combatUnits = 60))
    assert( ! absolute(asu = 700.0))
    assert( ! absolute(asu = 699.9))
    assert( ! absolute(combatUnits = 34))
    assert( ! absolute(asu = 699.9, combatUnits = 34))
  }
}
