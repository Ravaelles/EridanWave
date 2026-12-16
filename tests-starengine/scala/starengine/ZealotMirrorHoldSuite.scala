package starengine

import Micro.Actions.Protoss.Zealot.DuelDecision
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealot mirror hold (owner order, DuelDecision unification):
 * even zealots, baseless mirror. The shipped pilot feeds the
 * real DuelDecision kernel engine reads - one margin set on
 * every map, fallbacks floor-gated while the army share holds
 * - and executes its verdicts. The legacy pilot plays the
 * pre-unification ladder numbers (rout at two attackers, die
 * at 14hp, fallback always allowed) against identical sparring foes.
 */
class ZealotMirrorHoldSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Targeting.name + StarEngineTags.PvP.name) }

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  private def matesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.ours else world.foes

  /** Shipped verdict: DuelDecision decides, the pilot executes.
    * Home is the rear rally ground behind the contact line -
    * a fallback verdict walks there and stops fighting. */
  private class UnifiedPilot extends Pilot {
    var home: (Double, Double) = (0.0, 0.0)
    var fallbacksAboveFloor = 0

    override def direct(me: Body, world: World): Directive = {
      if (home == (0.0, 0.0)) home = (me.x, if (world.ours.contains(me)) -200.0 else 500.0)
      val foes = foesOf(me, world).filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      val attackers = foes.count(f => me.dist(f) <= 48.0)
      val ourHp = matesOf(me, world).filter(_.alive).map(_.hp).sum
      val foeHp = foes.map(_.hp).sum
      val share = ourHp / math.max(1.0, ourHp + foeHp)
      val verdict = DuelDecision.decide(DuelDecision.DuelFacts(
        outnumbered = DuelDecision.outnumberedBy(attackers),
        dying = me.hp < DuelDecision.dyingBelowHp && foes.exists(f => f.hp > 14 || f.cooldownLeft < me.cooldownLeft),
        duelling = me.dist(nearest) <= me.rangeAgainst(nearest) + 32.0 && me.hp >= nearest.hp,
        outnumbering = attackers == 0 && me.hp > nearest.hp,
        baselessDuel = true,
        armyShare = share))
      verdict match {
        case DuelDecision.FallbackOutnumbered | DuelDecision.FallbackDying =>
          if (share >= DuelDecision.fightShareFloor) fallbacksAboveFloor += 1

          MoveTo(home._1, home._2)
        case _ =>
          if (me.dist(nearest) <= me.rangeAgainst(nearest)) Hold else Chase(nearest)
      }
    }
  }

  /** Pre-unification ladder numbers, inline: rout at two, die at
    * fourteen, fallback always allowed - the routing blade. */
  private class LegacyPilot extends Pilot {
    var home: (Double, Double) = (0.0, 0.0)

    override def direct(me: Body, world: World): Directive = {
      if (home == (0.0, 0.0)) home = (me.x, if (world.ours.contains(me)) -200.0 else 500.0)
      val foes = foesOf(me, world).filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      val attackers = foes.count(f => me.dist(f) <= 48.0)
      val dying = me.hp < 14 && foes.exists(f => f.hp > 14 || f.cooldownLeft < me.cooldownLeft)
      if (attackers > 1 || dying) MoveTo(home._1, home._2)
      else if (me.dist(nearest) <= me.rangeAgainst(nearest)) Hold
      else Chase(nearest)
    }
  }

  private def zealots(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Protoss.Zealot, 600.0 + i * 32.0, y, Protoss.Zealot.maxTotalHealth))

  /** Opening damage from contact (house pattern): lines start a
    * blade apart against identical sparring foes, so only the
    * fallback verdicts differ - routers leave the grind and
    * their damage stops, holders keep swinging. */
  private def openingDamage(pilot: Pilot, frames: Int = 400): Double = {
    val ours = zealots(3, 100.0)
    val foes = zealots(3, 132.0)
    val total = foes.map(_.hp).sum
    val world = new World(ours, foes,
      (ours.map(o => o -> pilot) ++ foes.map(f => f -> new Pilots.ZombieAttack(w => w.ours, (700.0, 900.0)))).toMap, Seq.empty)
    world.run(frames)
    total - foes.map(_.hp).sum
  }

  test("baseless blades hold the line and out-damage routing in the opening") {
    val unified = new UnifiedPilot
    val unifiedDamage = openingDamage(unified)
    val legacyDamage = openingDamage(new LegacyPilot)

    println(s"DIAG zealot-hold unifiedDamage=$unifiedDamage legacyDamage=$legacyDamage aboveFloor=${unified.fallbacksAboveFloor}")
    assert(unified.fallbacksAboveFloor == 0, "no baseless blade falls back while the army share holds the floor")
    assert(unifiedDamage > legacyDamage, "holding the line must out-damage routing from contact")
  }
}
