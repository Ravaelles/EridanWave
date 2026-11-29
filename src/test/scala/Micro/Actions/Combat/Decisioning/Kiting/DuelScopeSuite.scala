package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

/**
 * Duel scope, one verdict per matchup question (owner order, rule 11):
 * the behavior, the close/kite gate and the decline tripwire used to
 * recompute the same race-plus-field read three times per frame - lobby
 * races plus the field the profile picker already reads (Zerg if
 * either says Zerg, Protoss only if protoss dragoons or blades stand
 * on it). Every reader below must agree, so the verdict lives here
 * once and the call sites only feed it game reads.
 */
class DuelScopeSuite extends AnyFunSuite {

  test("ladder mirror stays a mirror: protoss duelists, nothing else") {
    val scope = DuelScope.read(raceZerg = false, raceTerran = false, foeZergUnits = false, foeProtossDuelists = true)
    assert( ! scope.zergRules)
    assert(scope.pvpRules)
    assert( ! scope.terranPure)
  }

  test("ladder PvZ reads the swarm off either the lobby or the field") {
    val lobby = DuelScope.read(raceZerg = true, raceTerran = false, foeZergUnits = false, foeProtossDuelists = false)
    assert(lobby.zergRules)
    assert( ! lobby.pvpRules)
    assert( ! lobby.terranPure)
    val field = DuelScope.read(raceZerg = false, raceTerran = false, foeZergUnits = true, foeProtossDuelists = false)
    assert(field.zergRules)
    assert( ! field.pvpRules)
    assert( ! field.terranPure)
  }

  test("ladder PvT stays pure Terran while the field shows no swarm and no blades") {
    val scope = DuelScope.read(raceZerg = false, raceTerran = true, foeZergUnits = false, foeProtossDuelists = false)
    assert( ! scope.zergRules)
    assert( ! scope.pvpRules)
    assert(scope.terranPure)
  }

  test("cross-race UMS map reads the field: zerg warriors under a mixed lobby kite like a swarm") {
    val scope = DuelScope.read(raceZerg = true, raceTerran = true, foeZergUnits = true, foeProtossDuelists = false)
    assert(scope.zergRules)
    assert( ! scope.pvpRules)
    assert( ! scope.terranPure)
  }

  test("protoss duelists on the field veto the swarm read even when the lobby disagrees") {
    val scope = DuelScope.read(raceZerg = true, raceTerran = false, foeZergUnits = true, foeProtossDuelists = true)
    assert( ! scope.zergRules)
    assert(scope.pvpRules)
    assert( ! scope.terranPure)
  }

  test("terran lobby with a zerg field is never pure") {
    val scope = DuelScope.read(raceZerg = false, raceTerran = true, foeZergUnits = true, foeProtossDuelists = false)
    assert(scope.zergRules)
    assert( ! scope.pvpRules)
    assert( ! scope.terranPure)
  }
}
