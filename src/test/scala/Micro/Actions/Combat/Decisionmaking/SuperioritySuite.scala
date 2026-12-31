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

  test("at display ASU eight hundred retreat is literally impossible (owner order 2026-12-31)") {
    // Total-victory trace: board 1000 (foe dark after defeat -
    // reliable reads collapse to even-100 exactly then, so
    // every reliability gate stands down while hulls still
    // Retreat). The display read past the 600 sentinel is a
    // measured crush by construction: at 800+ nothing retreats.
    def never(displayAsu: Double = 800.0, reliableAsu: Double = 100.0): Boolean =
      Superiority.absoluteNoRetreatApplies(displayAsu, reliableAsu)
    assert(Superiority.absoluteNoRetreatMinArmyStrengthUnits == 800.0)
    assert(Superiority.absoluteNoRetreatDarkArmyStrengthUnits == 110.0)
    // Foe dark after defeat: reliable collapsed to the even
    // floor - the won-game case this gate exists for.
    assert(never())
    assert(never(reliableAsu = 110.0))
    // Measured crush on both vintages.
    assert(never(displayAsu = 1000.0, reliableAsu = 700.0))
    assert(never(displayAsu = 1000.0, reliableAsu = 900.0))
    // Rebuilt foe contesting (Iron collapse trace): display
    // still reads the remembered peak crush while reliable
    // shows a real fight - retreat gates own the hull again.
    assert( ! never(displayAsu = 1000.0, reliableAsu = 300.0))
    assert( ! never(displayAsu = 1000.0, reliableAsu = 699.0))
    assert( ! never(displayAsu = 799.9))
    assert( ! never(displayAsu = 600.0))
    assert( ! never(displayAsu = 100.0))
  }
}
