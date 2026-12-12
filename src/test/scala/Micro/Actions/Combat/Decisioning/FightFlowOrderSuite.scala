package Micro.Actions.Combat.Decisioning

import Utilities.DispatchBand.{High, Low, Medium}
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

  test("the flow dodges, shoots the crucial, retreats, shoots, then searches") {
    assert(FightFlow.order.map(_._1) == Vector(
      FightPhase.Dodge,
      FightPhase.CrucialShoot,
      FightPhase.Retreat,
      FightPhase.Shoot,
      FightPhase.Search,
      FightPhase.Kite,
      FightPhase.Dress,
      FightPhase.Close,
      FightPhase.March))
  }

  test("dodge runs effects, killers, shells, the dance, then the slot walk home") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dodge)
    assert(stages.map(_._1.name) == Vector("AvoidEffects", "Avoid", "StaticKeepOff", "Dodge", "SlotReturn"))
    assert(stages.map(_._1.band) == Vector(High, High, High, Medium, Medium))
  }

  test("crucial victims shoot even while leaving") {
    val stages = FightFlow.order.toMap.apply(FightPhase.CrucialShoot)
    assert(stages.map(_._1.name) == Vector("AlwaysAttack"))
  }

  test("close never preempts shoot or kite: the table shoots, then yields, then closes") {
    val phases = FightFlow.order.map(_._1)
    assert(phases.indexOf(FightPhase.Shoot) < phases.indexOf(FightPhase.Kite))
    assert(phases.indexOf(FightPhase.Kite) < phases.indexOf(FightPhase.Close))
  }

  test("retreat potshots, covers, then walks") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Retreat)
    assert(stages.map(_._1.name) == Vector("Potshot", "Rearguard", "Retreat"))
  }

  test("shoot aims, stands, volleys, then kites") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Shoot)
    assert(stages.map(_._1.name) == Vector("Aim", "DragoonStand", "ContainFire", "Volley"))
  }

  test("kite yields, then dances") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Kite)
    assert(stages.map(_._1.name) == Vector("Kite"))
  }

  test("dress pokes, forms and rejoins before any close") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dress)
    assert(stages.map(_._1.name) == Vector("Abuse", "Formation", "ClusterRejoin"))
  }

  test("close answers carriers and mines, leashes, retreats, brawls, pushes, scavenges, rejoins cooling vanguards, charges, then forces") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Close)
    assert(stages.map(_._1.name) == Vector("DragoonCarrier", "DragoonMineDefuse", "ZealotLeash", "ZealotRetreat", "Brawl", "Push", "Scavenge", "CooldownToSlot", "Close", "ForceAttack"))
    assert(stages.map(_._2) == Vector(false, false, true, true, false, true, true, true, true, true))
  }

  test("search hunts templars, then ghosts, then marches") {
    assert(FightFlow.order.toMap.apply(FightPhase.Search).map(_._1.name) == Vector("DarkTemplarHunt", "Hunt"))
    assert(FightFlow.order.toMap.apply(FightPhase.March).map(_._1.name) == Vector("Walk", "AdvanceGate"))
  }
}
