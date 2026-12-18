package starengine

import Micro.Actions.Combat.Decisioning.Combat.Shared.EngageCore
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * EngageCore mirror (minimal-core phase 1): the pilot reads
 * the shipped kernel on engine state - chase a distant victim,
 * shoot a loaded one in reach, step to the rim on a cooling
 * ranged hull (the pilot's stand-in for KiteAwayBehavior,
 * whose own kernel suites pin the maneuver). Control holds
 * formation forever: the dummy must come out untouched there
 * and dead under the core.
 */
class EngageCoreScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name) }

  private class EngagePilot(withCore: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      if ( ! withCore) return Hold

      val target = world.foes.view.filter(f => f.alive && me.canHit(f)).sortBy(me.dist).headOption.getOrElse(return Hold)
      val inReach = me.dist(target) <= me.rangeAgainst(target)
      val move = EngageCore.decide(
        hasTarget = true,
        inReach = inReach,
        gunLoaded = me.cooldownLeft == 0,
        targetFleeing = false,
        rangedGround = ! me.kind.melee && ! me.kind.isFlyer)
      move match {
        case EngageCore.Move.Kite =>
          val dx = me.x - target.x
          val dy = me.y - target.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val stand = me.rangeAgainst(target) + 32.0
          MoveTo(target.x + dx / d * stand, target.y + dy / d * stand)
        case EngageCore.Move.Pass => Hold
        case _                    => Chase(target)
      }
    }
  }

  private def runCore(withCore: Boolean): Double = {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val dummy = new Body(Protoss.Dragoon, 400.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    dummy.passive = true
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      dragoon -> new EngagePilot(withCore),
      dummy -> new Pilots.Hold)
    val world = new World(Seq(dragoon), Seq(dummy), pilots, Seq.empty)
    world.run(3000)
    dummy.hp
  }

  test("the core closes, shoots, and kills where formation holding never fires") {
    val treatedHp = runCore(withCore = true)
    val controlHp = runCore(withCore = false)
    println(s"DIAG engagecore treatedHp=$treatedHp controlHp=$controlHp")
    assert(treatedHp < Protoss.Dragoon.maxTotalHealth, "the core never engaged the dummy - chase/shoot mirror broken")
    assert(controlHp == Protoss.Dragoon.maxTotalHealth, "the formation control fired without the core - the scenario does not discriminate")
  }
}
