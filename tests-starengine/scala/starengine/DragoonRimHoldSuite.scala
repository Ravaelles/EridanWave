package starengine

import Micro.Actions.Combat.Decisioning.Kiting.{KiteEscape, KiteProfiles, KiteVolley}
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Dragoon rim hold in PvZ: a cooling hull whose victim sits inside its
 * own reach holds the firing position instead of yielding it - past
 * the rim the yielded ground buys no safety, only a walk back into
 * the same shot. The pin composes the shipped kernels in shipped
 * order (rim, then plant, then the press kite); the control kites
 * whenever cooling, rim or not. A hydra victim stays hittable while
 * a ling closes from outside the rim band, so the rim owns the
 * opening frames while the yielder is already walking.
 */
class DragoonRimHoldSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Ling.name + StarEngineTags.Hydra.name + StarEngineTags.PvZ.name) }

  private val profile = KiteProfiles.DragoonVsZerg

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  /** Shipped order, verbatim: rim holds, loaded volleys plant, pressed cooling hulls kite. */
  private class RimPilot(val useRim: Boolean) extends Pilot {
    var holds = 0
    var yields = 0
    var first: Option[Directive] = None

    override def direct(me: Body, world: World): Directive = {
      val live = foesOf(me, world).filter(_.alive)
      val foe = live.sortBy(me.dist).headOption.getOrElse(return Hold)
      val out =
        if (useRim) rimOrKite(me, live, foe)
        else kiteFrom(me, live, foe)
      if (first.isEmpty) first = Some(out)

      out
    }

    private def rimOrKite(me: Body, live: Seq[Body], foe: Body): Directive = {
      val pvz = me.kind == Protoss.Dragoon && live.exists(_.kind.isZerg) && ! live.exists(_.kind.isProtoss)
      val meleeWithinRim = live.exists(f => f.kind.melee && me.dist(f) <= profile.rimMeleeTiles * 32.0)
      val nothingReaches = ! live.exists(f => f.damageAgainst(me) > 0 && f.rangeAgainst(me) > 0 &&
        me.dist(f) <= f.rangeAgainst(me) + profile.rimBonusTiles * 32.0)
      val victimInRange = me.damageAgainst(foe) > 0 && me.rangeAgainst(foe) > 0 && me.dist(foe) <= me.rangeAgainst(foe)
      if (KiteVolley.holdsRim(profile, pvz, meleeWithinRim, me.hp.toInt, nothingReaches, victimInRange)) {
        holds += 1

        return Hold
      }

      kiteFrom(me, live, foe)
    }

    private def kiteFrom(me: Body, live: Seq[Body], foe: Body): Directive = {
      val hittable = me.dist(foe) <= me.rangeAgainst(foe)
      if (me.cooldownLeft <= profile.loadedCooldownFrames && hittable) return Hold

      val meleeNear = live.exists(f => f.kind.melee && me.dist(f) <= profile.enemyMarginTiles * 32.0)
      val woundWant = (1.0 - me.hp / me.maxHp) * profile.maxOffsetTiles * 32.0
      val walkback = math.max(0, me.cooldownLeft - 2) * me.speed
      val step =
        if (meleeNear) {
          val contact = me.dist(foe) <= profile.holdContactTiles * 32.0
          val edged = KiteEscape.edgeCappedYield(
            KiteEscape.contactYield(woundWant, walkback),
            me.dist(foe) / 32.0, me.rangeAgainst(foe) / 32.0, profile.kiteEdgeTiles)
          if (! contact) edged else KiteEscape.escapeYield(edged, profile.meleeEscapeTiles)
        } else math.min(woundWant, walkback)
      if (step <= 0) return Hold

      yields += 1
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val d = math.sqrt(dx * dx + dy * dy)
      if (d > 0) MoveTo(me.x + dx / d * step, me.y + dy / d * step) else Hold
    }
  }

  private case class Outcome(dealt: Double, maxDriftPx: Double, holds: Int, yields: Int, first: Option[Directive], frames: Int, alive: Boolean)

  private def grind(useRim: Boolean): Outcome = {
    val dragoon = new Body(Protoss.Dragoon, 600.0, 900.0, 140.0)
    dragoon.cooldownLeft = 20
    val hydra = new Body(Zerg.Hydralisk, 600.0, 900.0 - 3.5 * 32.0, Zerg.Hydralisk.maxTotalHealth)
    val ling = new Body(Zerg.Zergling, 600.0, 900.0 - 6.0 * 32.0, Zerg.Zergling.maxTotalHealth)
    val foes = Seq(hydra, ling)
    val pilot = new RimPilot(useRim)
    val world = new World(Seq(dragoon), foes, (Seq(dragoon).map(o => o -> pilot) ++ foes.map(f => f -> new Pilots.ZombieAttack(w => w.ours, (600.0, 1400.0)))).toMap, Seq.empty)
    val total = foes.map(_.hp).sum
    var drift = 0.0
    var f = 0
    while (f < 100 && dragoon.alive) {
      world.step()
      f += 1
      drift = math.max(drift, math.hypot(dragoon.x - 600.0, dragoon.y - 900.0))
    }
    Outcome(total - foes.map(_.hp).sum, drift, pilot.holds, pilot.yields, pilot.first, f, dragoon.alive)
  }

  test("a sturdy cooling hull holds the rim instead of yielding it") {
    val rim = grind(useRim = true)
    println(s"DIAG rim dealt=${rim.dealt.toInt} drift=${rim.maxDriftPx.toInt}px holds=${rim.holds} yields=${rim.yields} frames=${rim.frames} alive=${rim.alive} first=${rim.first}")
    assert(rim.holds > 0, "the rim never owned a frame - the hull yielded ground it could fight from")
    assert(rim.first.contains(Hold), "the opening frame must hold the firing position, not walk it")
  }

  test("holding the rim keeps the gun in range on the same press") {
    val rim = grind(useRim = true)
    val kite = grind(useRim = false)
    println(s"DIAG rim dealt=${rim.dealt.toInt} drift=${rim.maxDriftPx.toInt}px; kite dealt=${kite.dealt.toInt} drift=${kite.maxDriftPx.toInt}px")
    assert(kite.yields > 0, "the control never yielded - the scenario presses nothing")
    assert(kite.first.exists(_ != Hold), "the control must walk the opening frame the rim holds")
    assert(rim.dealt >= kite.dealt, "yielding the rim donated volleys instead of buying safety")
    assert(rim.maxDriftPx < kite.maxDriftPx, "the rim holder must move less than the yielder")
  }
}
