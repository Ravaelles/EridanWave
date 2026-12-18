package starengine

import Micro.Actions.Combat.Decisioning.Combat.Shared.EngageCore
import ProxyBwapi.Races.{Protoss, Zerg}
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
        cooldownLeft = me.cooldownLeft,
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

  test("a wounded cooling zealot kites the ling instead of trading through its cooldown") {
    // Owner order (Steamhammer lings): wounded PvZ zealot with
    // cooldown>=7 vs melee always kite-aways. Pilot mirrors
    // EngageCore.decide on engine reads; control is the old
    // melee read (always chase/trade). The ling hunts either way.
    class BladePilot(withKite: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val ling = world.foes.view.filter(f => f.alive && me.canHit(f)).sortBy(me.dist).headOption.getOrElse(return Hold)
        if ( ! withKite) return Chase(ling)

        val move = EngageCore.decide(
          hasTarget = true,
          inReach = me.dist(ling) <= me.rangeAgainst(ling),
          cooldownLeft = me.cooldownLeft,
          targetFleeing = false,
          rangedGround = false,
          isZealot = true,
          wounded = me.hp < me.maxHp,
          vsZerg = true,
          targetMelee = ling.kind.melee)
        move match {
          case EngageCore.Move.KiteBlade =>
            val dx = me.x - ling.x
            val dy = me.y - ling.y
            val d = math.max(1.0, math.hypot(dx, dy))
            val away = me.dist(ling) + 64.0
            MoveTo(ling.x + dx / d * away, ling.y + dy / d * away)
          case EngageCore.Move.Pass => Hold
          case _                    => Chase(ling)
        }
      }
    }

    def runBlade(withKite: Boolean): (Double, Double) = {
      val zealot = new Body(Protoss.Zealot, 0.0, 0.0, 60.0)
      zealot.cooldownLeft = 40
      val ling = new Body(Zerg.Zergling, 24.0, 0.0, Zerg.Zergling.maxTotalHealth)
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        zealot -> new BladePilot(withKite),
        ling -> new Pilots.AttackMove(w => w.ours, (_, _) => true, (0.0, 0.0)))
      val world = new World(Seq(zealot), Seq(ling), pilots, Seq.empty)
      world.run(1500)
      (zealot.hp, ling.hp)
    }

    val (treatedZealot, treatedLing) = runBlade(withKite = true)
    val (controlZealot, _) = runBlade(withKite = false)
    println(s"DIAG engagecore-blade treatedZealot=$treatedZealot treatedLing=$treatedLing controlZealot=$controlZealot")
    assert(treatedLing <= 0.0, "the kiting zealot never killed the ling - step-back mirror broken")
    assert(treatedZealot > 0.0, "the kiting zealot died anyway")
    assert(treatedZealot > controlZealot, "the kite bought no ground over trading through the cooldown")
  }
}
