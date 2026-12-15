package Tactic.Squads.Decisions

import org.scalatest.funsuite.AnyFunSuite

class SlotDisciplineSuite extends AnyFunSuite {

  private def slot(
    firing: Boolean = false,
    sinceDamage: Int = 1000,
    verdict: Boolean = false): Boolean =
    SlotDiscipline.maySlot(firing, sinceDamage, verdict)

  private def dress(
    firing: Boolean = false,
    sinceDamage: Int = 1000,
    verdict: Boolean = false,
    nearBuilding: Double = Double.PositiveInfinity,
    melee: Boolean = false,
    nearEnemy: Double = Double.PositiveInfinity): Boolean =
    SlotDiscipline.mayDress(firing, sinceDamage, verdict, nearBuilding, melee, nearEnemy)

  test("an idle untouched unit may dress") {
    assert(slot())
  }

  test("contact alone never vetoes the slot") {
    // A target on the ladder, a cooling weapon or a distant threat used
    // to veto; now only an actual shot does.
    assert(slot())
  }

  test("a firing gun, fresh wounds or a held retreat vetoes the slot") {
    assert( ! slot(firing = true))
    assert( ! slot(sinceDamage = 0))
    assert( ! slot(sinceDamage = 59))
    assert( ! slot(verdict = true))
  }

  test("old damage stops vetoing after a minute of silence") {
    assert(slot(sinceDamage = 60))
  }

  test("dressing stops inside eight tiles of an enemy building") {
    assert( ! dress(nearBuilding = 8.0))
    assert( ! dress(nearBuilding = 0.0))
    assert(dress(nearBuilding = 8.01))
  }

  test("the eight-tile wall veto lives in one place, not two") {
    // MarchDress owns the wall distances; SlotDiscipline reads them.
    // One test, many asserts: value, predicate and the local-odds window.
    assert(SlotDiscipline.buildingVetoTiles == MarchDress.staticDressTiles)
    assert(SlotDiscipline.buildingVetoTiles == 8.0)
    assert(SlotDiscipline.nearBuilding(0.0))
    assert(SlotDiscipline.nearBuilding(8.0))
    assert( ! SlotDiscipline.nearBuilding(8.01))
    assert(SlotDiscipline.nearBuilding(0.0) == MarchDress.staticNear(0.0))
    assert(SlotDiscipline.nearBuilding(8.0) == MarchDress.staticNear(8.0))
    assert(SlotDiscipline.nearBuilding(8.01) == MarchDress.staticNear(8.01))
    assert(SlotDiscipline.nearBuilding(Double.PositiveInfinity) == MarchDress.staticNear(Double.PositiveInfinity))
    assert(MarchDress.pushLocalTiles == 12.0)
    assert(SuicideAssault.localRadiusTiles == MarchDress.pushLocalTiles)
    assert(Micro.Actions.Combat.Decisioning.Formation.ZealotsBehindGoons.packRadiusTiles == MarchDress.pushLocalTiles)
  }

  test("rallying and joining ignore the dress veto") {
    assert(slot())
    assert(slot(sinceDamage = 0) == false)
  }

  test("a blade never dresses inside four tiles of an enemy") {
    assert( ! dress(melee = true, nearEnemy = 4.0))
    assert( ! dress(melee = true, nearEnemy = 0.0))
    assert(dress(melee = true, nearEnemy = 4.01))
    assert(dress(melee = false, nearEnemy = 0.0))
  }

  test("a dueling hull never walks its slot inside two tiles of it") {
    // Owner order (BetaStar dress/attack flap): a hull with a live
    // victim inside two tiles of its formation slot keeps the duel
    // instead of dressing sideways into the slot - victimless walks
    // still arrive.
    assert(SlotDiscipline.nearSlotTiles == 2.0)
    assert(SlotDiscipline.holdsNearSlot(distSlotTiles = 0.0, hasVictim = true))
    assert(SlotDiscipline.holdsNearSlot(distSlotTiles = 2.0, hasVictim = true))
    assert( ! SlotDiscipline.holdsNearSlot(distSlotTiles = 2.01, hasVictim = true))
    assert( ! SlotDiscipline.holdsNearSlot(distSlotTiles = 0.0, hasVictim = false))
    assert( ! SlotDiscipline.holdsNearSlot(distSlotTiles = 100.0, hasVictim = true))
  }
}
