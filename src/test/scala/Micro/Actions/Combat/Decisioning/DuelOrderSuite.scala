package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.{DuelOrder, FightPhase}

/**
 * One order per duel frame (owner order): every duel behavior groups
 * under exactly one of Kite / Fight / Engage / Move / Retreat, and the
 * order owns the execution form - the legs never decide. Rows pin the
 * grouping against the shipped phase table, so the per-order migrations
 * below cannot silently regreen the vocabulary: Retreat leaves (with
 * gun, covered, or walking home), Fight kills what is in reach, Engage
 * closes to kill, Kite yields while cooling, Move owns the feet.
 * Dodge never reaches an order: survival preempts before the duel.
 */
class DuelOrderSuite extends AnyFunSuite {

  test("retreat leaves, in every form") {
    assert(DuelOrder.fromPhase(FightPhase.Retreat) == DuelOrder.Retreat)
  }

  test("spending the volley is fighting") {
    assert(DuelOrder.fromPhase(FightPhase.Shoot) == DuelOrder.Fight)
    assert(DuelOrder.fromPhase(FightPhase.CrucialShoot) == DuelOrder.Fight)
  }

  test("seeking contact is engaging") {
    assert(DuelOrder.fromPhase(FightPhase.Search) == DuelOrder.Engage)
    assert(DuelOrder.fromPhase(FightPhase.Close) == DuelOrder.Engage)
  }

  test("cooling yields are kites") {
    assert(DuelOrder.fromPhase(FightPhase.Kite) == DuelOrder.Kite)
  }

  test("feet own the dress and the march") {
    // Dress holds the poke beside the dress: the feet own the frame,
    // the gun only positions. Revisit if Abuse earns its own order.
    assert(DuelOrder.fromPhase(FightPhase.Dress) == DuelOrder.Move)
    assert(DuelOrder.fromPhase(FightPhase.March) == DuelOrder.Move)
  }

  test("survival never reads an order") {
    assertThrows[IllegalArgumentException] {
      DuelOrder.fromPhase(FightPhase.Dodge)
    }
  }
}
