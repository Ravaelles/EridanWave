package Micro.Actions.Combat.Decisioning

import Utilities.DispatchBand.{High, Low, Medium}
import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.{DuelOrder, FightFlow, FightPhase, FightPhaseKernel}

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

  test("dodge runs effects, killers, shells, then the dance") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dodge)
    assert(stages.map(_._1.name) == Vector("AvoidEffects", "Avoid", "StaticKeepOff", "Dodge"))
    assert(stages.map(_._1.band) == Vector(High, High, High, Medium))
  }

  test("crucial victims shoot even while leaving") {
    val stages = FightFlow.order.toMap.apply(FightPhase.CrucialShoot)
    assert(stages.map(_._1.name) == Vector("AlwaysAttack"))
  }

  test("the order hint starts the walk at its first phase, pre-gates always first") {
    // Survival, crucial and retreat never skip: they are today's top
    // three either way. Below them the walk starts where the kernel
    // points - Fight loses nothing (Shoot is fourth), Engage skips
    // Shoot, Kite skips Shoot and Search, Move skips down to Dress.
    assert(FightPhaseKernel.hintStart(Some(DuelOrder.Fight)) == FightPhase.Shoot)
    assert(FightPhaseKernel.hintStart(Some(DuelOrder.Engage)) == FightPhase.Search)
    assert(FightPhaseKernel.hintStart(Some(DuelOrder.Kite)) == FightPhase.Kite)
    assert(FightPhaseKernel.hintStart(Some(DuelOrder.Move)) == FightPhase.Dress)
    assert(FightPhaseKernel.hintStart(Some(DuelOrder.Retreat)) == FightPhase.Shoot)
    assert(FightPhaseKernel.hintStart(None) == FightPhase.Shoot)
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
    assert(stages.map(_._1.name) == Vector("Kite", "SuperKite"))
  }

  test("dress pokes, forms, leashes and rejoins before any close") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Dress)
    assert(stages.map(_._1.name) == Vector("Abuse", "Formation", "ZealotLeash", "ClusterRejoin"))
  }

  test("close answers carriers and mines, brawls, pushes, scavenges, then charges") {
    val stages = FightFlow.order.toMap.apply(FightPhase.Close)
    assert(stages.map(_._1.name) == Vector("DragoonCarrier", "DragoonMineDefuse", "Brawl", "Push", "Scavenge", "Close"))
  }

  test("search hunts templars, then ghosts, then marches") {
    assert(FightFlow.order.toMap.apply(FightPhase.Search).map(_._1.name) == Vector("DarkTemplarHunt", "Hunt"))
    assert(FightFlow.order.toMap.apply(FightPhase.March).map(_._1.name) == Vector("Walk", "AdvanceGate"))
  }
}
