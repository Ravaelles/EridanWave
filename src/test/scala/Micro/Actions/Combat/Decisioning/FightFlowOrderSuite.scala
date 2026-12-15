package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.{FightFlow, FightPhase}

/**
 * FightFlow order: one ordered table of phases instead of the four
 * pipeline vectors plus the nested Charge order. Reorder by moving a
 * row or a stage inside its phase; the behavior lives in the stages
 * and their helpers, this suite owns the arbitration. The registry
 * suite pins every stage to a gate suite; this one pins the sequence.
 */
class FightFlowOrderSuite extends AnyFunSuite {

  test("the flow dodges, retreats, shoots, then dresses and closes") {
    assert(FightFlow.order.map(_._1) == Vector(
      FightPhase.Dodge,
      FightPhase.Retreat,
      FightPhase.Shoot,
      FightPhase.Kite,
      FightPhase.Dress,
      FightPhase.Close,
      FightPhase.March))
  }

  test("dodge runs the top-priority reflexes") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dodge)
    assert(stages.map(_._1.name) == Vector("TopPriority"))
  }

  test("the cut phases are gone from the table, not just empty") {
    val phases = FightFlow.order.map(_._1)
    assert( ! phases.contains(FightPhase.CrucialShoot))
    assert( ! phases.contains(FightPhase.Search))
  }

  test("close never preempts shoot or kite: the table shoots, then yields, then closes") {
    val phases = FightFlow.order.map(_._1)
    assert(phases.indexOf(FightPhase.Shoot) < phases.indexOf(FightPhase.Kite))
    assert(phases.indexOf(FightPhase.Kite) < phases.indexOf(FightPhase.Close))
  }

  test("kite yields, then dances") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Kite)
    assert(stages.map(_._1.name) == Vector("Kite"))
  }

  test("retreat walks, then force-rallies") {
    // Owner order (Crona scatter): the scatter walk rides second in
    // the retreat phase - survival first, cohesion before any attack.
    val stages = FightFlow.order.toMap.apply(FightPhase.Retreat)
    assert(stages.map(_._1.name) == Vector("Retreat", "ForceRally"))
  }

  test("shoot aims, stands, contains and volleys") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Shoot)
    assert(stages.map(_._1.name) == Vector("Aim", "DragoonStand", "ContainFire", "Volley"))
  }

  test("dress forms and rejoins before any close") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dress)
    assert(stages.map(_._1.name) == Vector("Formation", "ClusterRejoin"))
  }

  test("close charges, then forces") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Close)
    assert(stages.map(_._1.name) == Vector("Close", "ForceAttack"))
    assert(stages.map(_._2) == Vector(true, true))
  }

  test("the march walks") {
    assert(FightFlow.order.toMap.apply(FightPhase.March).map(_._1.name) == Vector("Walk"))
  }
}
