package Micro.Actions.Combat.Decisioning

import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.{DuelOrder, FightFlow, FightPhase, UnitState}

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

  test("every table phase has a kernel row and a family (F7)") {
    // The dead CrucialShoot/Search phases are gone from the vocabulary:
    // every phase the table walks must be predicted by the kernel and
    // owned by exactly one family, so no phase can exist in one place only.
    val phases = FightFlow.order.map(_._1)
    // Dodge is the survival pre-gate: it belongs to the Fleeing family,
    // but stateOfPhase/fromPhase deliberately throw for it - survival
    // preempts states and orders, so it owns neither.
    assert(UnitState.family(UnitState.Fleeing).contains(FightPhase.Dodge))
    val mapped = phases.filter(_ != FightPhase.Dodge)
    mapped.foreach(p =>
      assert(UnitState.family(UnitState.stateOfPhase(p)).contains(p), s"$p needs a family")
    )
    mapped.foreach(p =>
      assert(DuelOrder.fromPhase(p) != null, s"$p needs an order"))
  }

  test("close never preempts shoot or kite: the table shoots, then yields, then closes") {
    val phases = FightFlow.order.map(_._1)
    assert(phases.indexOf(FightPhase.Shoot) < phases.indexOf(FightPhase.Kite))
    assert(phases.indexOf(FightPhase.Kite) < phases.indexOf(FightPhase.Close))
  }

  test("kite yields, then dances") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Kite)
    assert(stages.map(_._1.name) == Vector("EngageCore"))
  }

  test("retreat walks, then force-rallies") {
    // Owner order (Crona scatter): the scatter walk rides second in
    // the retreat phase - survival first, cohesion before any attack.
    val stages = FightFlow.order.toMap.apply(FightPhase.Retreat)
    assert(stages.map(_._1.name) == Vector("Retreat", "ForceRally"))
  }

  test("shoot aims, stands, contains and volleys") {
    // Minimal-core phase 2: one core stage owns the shoot slot.
    val stages = FightFlow.order.toMap.apply(FightPhase.Shoot)
    assert(stages.map(_._1.name) == Vector("EngageCore"))
  }

  test("dress forms and rejoins before any close") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dress)
    assert(stages.map(_._1.name) == Vector("Formation", "ClusterRejoin"))
  }

  test("close charges, then forces") {
    // Minimal-core phase 2: the core stage owns the close slot too.
    val stages = FightFlow.order.toMap.apply(FightPhase.Close)
    assert(stages.map(_._1.name) == Vector("EngageCore"))
    assert(stages.map(_._2) == Vector(true))
  }

  test("the march walks") {
    assert(FightFlow.order.toMap.apply(FightPhase.March).map(_._1.name) == Vector("Walk"))
  }
}
