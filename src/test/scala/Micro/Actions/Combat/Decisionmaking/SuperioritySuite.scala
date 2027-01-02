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
    assert(Superiority.noFormationsApplies(crushFormation = true, richMineralBan = false))
    assert(Superiority.noFormationsApplies(crushFormation = false, richMineralBan = true))
    assert( ! Superiority.noFormationsApplies(crushFormation = false, richMineralBan = false))
  }

  test("at a thousand banked minerals nobody dresses (owner order 2027-01-01, was 1500+") {
    def rich(minerals: Int = 1000): Boolean =
      Superiority.richMineralBanApplies(minerals)
    assert(Superiority.formationBanMinMinerals == 1000)
    assert(rich())
    assert(rich(minerals = 1500))
    assert(rich(minerals = 5000))
    assert( ! rich(minerals = 999))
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
    // Reachable traces only (review fix): with the foe skim at
    // or past the floor, display and reliable are the same
    // score() call - a 700-799 reliable with display 1000 does
    // not occur; a real contest (reliable 111-799) releases.
    // The measured-crush disjunct (review fix 2027-01-01): a
    // reachable crush reads display == reliable (800/800,
    // 900/900) and holds - the old pins only covered
    // unreachable mixed pairs.
    assert( ! never(displayAsu = 1000.0, reliableAsu = 300.0))
    assert( ! never(displayAsu = 1000.0, reliableAsu = 700.0))
    assert(never(displayAsu = 800.0, reliableAsu = 800.0))
    assert(never(displayAsu = 900.0, reliableAsu = 900.0))
    assert(never(displayAsu = 1000.0, reliableAsu = 900.0))
    assert( ! never(displayAsu = 799.9))
    assert( ! never(displayAsu = 600.0))
    assert( ! never(displayAsu = 100.0))
  }

  test("one formation-skip seam: every skip exception in one place (owner order 2027-01-02 third pass)") {
    // The slot-skip exceptions (crush formation, rich bank,
    // strong advantage) used to be OR-ed ad hoc at five Combat
    // gates, each drifting from the others. FormationSkip is
    // THE verdict every slot gate reads; new skip reasons join
    // here only.
    def skip(noFormations: Boolean = false, strong: Boolean = false): Boolean =
      Superiority.formationSkipApplies(noFormations, strong)
    assert( ! skip())
    assert(skip(noFormations = true))
    assert(skip(strong = true))
    assert(skip(noFormations = true, strong = true))
  }
}
