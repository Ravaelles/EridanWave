package starengine

import Micro.Actions.Combat.Decisioning.Combat.Kernels.ChargeVote
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Charge edge discipline (owner order), mechanism scenario: one
 * dragoon against a passive target standing inside gun range.
 * The shipped pilot feeds ChargeVote engine reads and executes
 * its steps - a cooling gun holds the edge and keeps cycling
 * volleys from the same ground. The legacy pilot plays the
 * pre-change branch (volley when loaded, walk the slot while
 * cooling): the slot sits outside the band, so the hull leaves
 * range and its damage stops after the first volleys.
 */
class ChargeEdgeHoldSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Targeting.name + StarEngineTags.PvP.name) }

  private val profile = KiteProfiles.DragoonVsDragoons

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  /** Shipped branch: ChargeVote decides, the pilot only executes. */
  private class ChargePilot extends Pilot {
    var holdEdgeFrames = 0
    var pushFrames = 0
    var slotFrames = 0

    override def direct(me: Body, world: World): Directive = {
      val foes = foesOf(me, world).filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      val targetsInRange = foes.exists(f => me.dist(f) <= me.rangeAgainst(f))
      ChargeVote.decide(
        cooldownLeft = me.cooldownLeft,
        targetsInRange = targetsInRange,
        marginHold = false,
        crowdedHold = false,
        totalHp = me.hp.toInt,
        nearestMeleeTiles = Double.PositiveInfinity,
        atEdge = me.dist(nearest) >= me.rangeAgainst(nearest) - profile.kiteEdgeTiles * 32.0,
        dogfightingAir = false,
        melee = false,
        masonryHittable = false,
        sliding = false,
        breakFormation = false,
        dragoon = profile,
        isDragoon = true,
        hasLiveDuel = foes.nonEmpty) match {
        case ChargeVote.Plant => Hold
        case ChargeVote.HoldEdge =>
          holdEdgeFrames += 1

          Hold
        case ChargeVote.Push =>
          pushFrames += 1

          val dx = me.x - nearest.x
          val dy = me.y - nearest.y
          val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
          val stand = me.rangeAgainst(nearest) - profile.kiteEdgeTiles * 32.0

          MoveTo(nearest.x + dx / d * stand, nearest.y + dy / d * stand)
        case ChargeVote.Slot =>
          slotFrames += 1

          MoveTo(me.x, me.y)
        case _ => Hold
      }
    }
  }

  /** Pre-change branch: volley when loaded, walk the slot while
    * cooling. The slot stands outside gun range of the target. */
  private class LegacyPilot(slot: (Double, Double)) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = foesOf(me, world).filter(_.alive)
      val hittable = foes.exists(f => me.dist(f) <= me.rangeAgainst(f))
      if (me.cooldownLeft <= 0 && hittable) Hold else MoveTo(slot._1, slot._2)
    }
  }

  private def runScenario(pilot: Pilot): (Double, Body, Body) = {
    val shooter = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val dummy = new Body(Protoss.Dragoon, 0.0, 110.0, 10000.0)
    dummy.passive = true
    val world = new World(Seq(shooter), Seq(dummy), Map(shooter -> pilot), Seq.empty)
    world.run(1200)

    (10000.0 - dummy.hp, shooter, dummy)
  }

  test("a cooling gun holds the edge and keeps firing from the same ground") {
    val chargePilot = new ChargePilot
    val (chargeDamage, shooter, dummy) = runScenario(chargePilot)
    val (legacyDamage, legacyShooter, _) = runScenario(new LegacyPilot((200.0, 0.0)))

    println(s"DIAG charge-edge chargeDamage=$chargeDamage legacyDamage=$legacyDamage holdEdge=${chargePilot.holdEdgeFrames} push=${chargePilot.pushFrames} slot=${chargePilot.slotFrames} endDist=${shooter.dist(dummy)}")
    assert(chargePilot.holdEdgeFrames > 0, "cooling frames must hold the edge")
    assert(chargePilot.slotFrames == 0, "the shipped branch must never slot-walk a live duel")
    assert(shooter.dist(dummy) <= shooter.rangeAgainst(dummy), "the hull ends the scenario inside its own gun range")
    assert(chargeDamage > legacyDamage * 3, "holding the edge must out-damage the slot walk by a wide margin")
    assert(legacyShooter.dist(dummy) > legacyShooter.rangeAgainst(dummy), "the legacy hull ends outside range at its slot")
  }
}
