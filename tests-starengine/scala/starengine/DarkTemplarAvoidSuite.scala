package starengine

import Micro.Actions.Protoss.DarkTemplar.{DarkTemplarEvade, DarkTemplarStaticPush, DarkTemplarStaticStandoff}
import Micro.Targeting.DarkTemplarTargets
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitClasses.UnitClass
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT cannon edge (owner order): a Templar raiding past a remembered
 * Cannon HOLDS at the band edge and keeps swiping safe prey in reach -
 * the old raid escape flee fought the brain's hold for the same band
 * every other frame and donated the hull (BetaStar f13749-f13848).
 * Real retreat runs only on a burning tile or landed shots with an
 * attacker able to punish. The pilot mirrors the shipped brain order
 * (unseen push, punishable-reveal retreat, standoff hold/nudge): the
 * hold owns the band, the push still chews the free lone gun.
 * Speeds, reaches, damage and sights are the real UnitType numbers; the
 * engine owns the loop only. Detectors burn through cloak by range, like
 * the game.
 */
class DarkTemplarAvoidSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Detector.name) }

  private class AvoidPilot(
    id: Int,
    goal: (Double, Double),
    remembered: Seq[Body]) extends Pilot {

    var holdFires: Int = 0
    var pushMoves: Int = 0
    var minGunDist: Double = Double.PositiveInfinity

    override def direct(me: Body, world: World): Directive = {
      val guns = remembered.filter(_.alive)
      if (guns.nonEmpty) {
        val gun = guns.minBy(me.dist)
        val dist = me.dist(gun)
        minGunDist = Math.min(minGunDist, dist)
        // Gun-relative band, mirroring the shipped brain: the gun's
        // current reach plus the wound-scaled band, never a fixed radius.
        val gunRangeTiles = gun.rangeAgainst(me) / 32.0
        val woundBonusTiles = (1.0 - me.hp / me.kind.maxTotalHealth) * 0.3
        val releaseTiles = DarkTemplarStaticStandoff.releaseTiles(gunRangeTiles, woundBonusTiles)
        val revealed = world.detectorsRevealing(me).nonEmpty
        val shotAt = world.underAttack(me)
        // Punishable reveal (production gate): burning tile or landed
        // shots AND an attacker that can actually hit the hull now.
        // Proximity to the gun's eyes alone never retreats it.
        val attackerNear = revealed && world.foes.exists(f =>
          f.alive && f.canHit(me) && me.dist(f) <= f.rangeAgainst(me) && me.dist(f) / 32.0 < DarkTemplarEvade.holdVsDetectorTiles)
        if (shotAt || attackerNear) {
          val threat = world.foes.filter(_.alive).sortBy(me.dist).headOption.getOrElse(gun)
          val dx = me.x - threat.x
          val dy = me.y - threat.y
          val len = Math.max(0.001, Math.hypot(dx, dy))

          return MoveTo(me.x + dx / len * 5.0 * 32.0, me.y + dy / len * 5.0 * 32.0)
        }
        // Unseen push, stripped to the raid: no burn, no shots landed.
        // Warrior prey is excluded here - production gates those duels
        // through bravery and the raid leash; the push chews masonry.
        if (! revealed && ! shotAt) {
          val near = world.foes.filter(f =>
            f.alive && ! f.kind.isWarrior && me.dist(f) <= me.kind.sightPixels.toDouble && me.canHit(f)
              && me.dist(f) <= me.rangeAgainst(f) + DarkTemplarStaticPush.attackMarginTiles * 32.0)
          near.sortBy(me.dist).headOption match {
            case Some(prey) => return Chase(prey)
            case None =>
              pushMoves += 1

              return MoveTo(gun.x, gun.y)
          }
        }
        // Standoff hold (owner order): inside the release band the
        // hull keeps its ground - prey in reach dies, deeper than
        // the inside edge a tenth-of-a-tile nudge, else a plain hold.
        if (dist / 32.0 <= releaseTiles) {
          val prey = world.foes.filter(f =>
            f.alive && DarkTemplarTargets.isPrey(f.kind) && me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
          prey.sortBy(me.dist).headOption match {
            case Some(p) => return Chase(p)
            case None =>
          }
          holdFires += 1
          if (DarkTemplarStaticStandoff.shouldNudge(dist / 32.0, gunRangeTiles, woundBonusTiles)) {
            val dx = me.x - gun.x
            val dy = me.y - gun.y
            val len = Math.max(0.001, Math.hypot(dx, dy))
            val nudgePx = DarkTemplarStaticStandoff.nudgeTiles * 32.0

            return MoveTo(me.x + dx / len * nudgePx, me.y + dy / len * nudgePx)
          }

          return Hold
        }
      }

      MoveTo(goal._1, goal._2)
    }
  }

  private case class Outcome(alive: Boolean, hpEnd: Double, holdFires: Int, pushMoves: Int, minGunDist: Double)

  private def runRaid(dtStart: (Double, Double), guards: Boolean, observer: Boolean, gunKind: UnitClass): Outcome = {
    val gun = new Body(gunKind, 0.0, 0.0, gunKind.maxTotalHealth)
    val goons = if (guards) Seq(
      new Body(Protoss.Dragoon, -100.0, 120.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 100.0, 120.0, Protoss.Dragoon.maxTotalHealth)) else Seq.empty
    val eyes = if (observer) Seq(new Body(Protoss.Observer, 250.0, -150.0, Protoss.Observer.maxTotalHealth)) else Seq.empty
    val dt = new Body(Protoss.DarkTemplar, dtStart._1, dtStart._2, Protoss.DarkTemplar.maxTotalHealth)
    dt.cloaked = true
    val pilot = new AvoidPilot(21, (0.0, 600.0), Seq(gun))
    val pilots: Map[Body, Pilot] = Map(dt -> pilot, gun -> new Pilots.Hold) ++
      goons.map(_ -> new Pilots.Hold) ++ eyes.map(_ -> new Pilots.Hold)
    val world = new World(Seq(dt), gun +: goons ++: eyes, pilots, Seq.empty)
    var f = 0
    while (f < 1500 && dt.alive) { world.step(); f += 1 }
    Outcome(dt.alive, dt.hp, pilot.holdFires, pilot.pushMoves, pilot.minGunDist)
  }

  test("a revealed Templar holds at the guarded gun's edge instead of yo-yoing out") {
    val cannonRange = Protoss.PhotonCannon.pixelRangeMax.toDouble
    val guarded = runRaid(dtStart = (0.0, -448.0), guards = true, observer = true, gunKind = Protoss.PhotonCannon)
    println(s"DIAG guarded alive=${guarded.alive} hp=${guarded.hpEnd.toInt} hold=${guarded.holdFires} push=${guarded.pushMoves} minGun=${guarded.minGunDist.toInt}px")
    assert(guarded.holdFires > 0, "the hold never owned the band against a guarded gun")
    assert(guarded.minGunDist > cannonRange, "the Templar entered gun reach it must never touch")
    assert(guarded.alive, "the Templar died holding at the gun")
    assert(guarded.hpEnd == Protoss.DarkTemplar.maxTotalHealth, "the Templar took fire it should never have met")
  }

  test("an exposed morphing cannon is rushed down instead of ring-held") {
    // Owner order: an unfinished Photon Cannon with no completed
    // cannon covering it (nearest completed over eight tiles
    // away) is rushed from any range - it cannot fire yet. The
    // rush pilot mirrors snipeUnfinishedCannon on engine reads;
    // the control holds the avoid ring and lets it complete.
    class RushPilot extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val completed = world.foes.view.filter(f => f.alive && f.kind == Protoss.PhotonCannon && f.complete)
        def nearestCompleted(e: Body): Double =
          completed.view.map(g => (e.dist(g) - Constraints.PushApart.radiusOf(e) - Constraints.PushApart.radiusOf(g)) / 32.0)
            .foldLeft(Double.PositiveInfinity)((a, d) => math.min(a, d))
        val exposed = world.foes.view.filter(f =>
          f.alive && f.kind == Protoss.PhotonCannon && ! f.complete &&
            DarkTemplarEvade.cannonExposed(nearestCompleted(f))).sortBy(me.dist).headOption
        exposed match {
          case Some(cannon) => Chase(cannon)
          case None         => Hold
        }
      }
    }

    class RingHoldPilot extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val cannon = world.foes.view.filter(f => f.alive && f.kind == Protoss.PhotonCannon).sortBy(me.dist).headOption.getOrElse(return Hold)
        val want = Constraints.PushApart.radiusOf(cannon) + Constraints.PushApart.radiusOf(me) + 7.5 * 32.0
        if (me.dist(cannon) < want) {
          val dx = me.x - cannon.x
          val dy = me.y - cannon.y
          val d = math.max(1.0, math.hypot(dx, dy))
          MoveTo(cannon.x + dx / d * want, cannon.y + dy / d * want)
        } else Hold
      }
    }

    def runRush(rush: Boolean): (Double, Boolean) = {
      val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
      cannon.remainingBuildFrames = Protoss.PhotonCannon.buildFramesFull
      val pylon = new Body(Protoss.Pylon, 120.0, 0.0, Protoss.Pylon.maxTotalHealth)
      val dt = new Body(Protoss.DarkTemplar, 0.0, -448.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      val pilot: Pilot = if (rush) new RushPilot else new RingHoldPilot
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        dt -> pilot,
        cannon -> new Pilots.Hold,
        pylon -> new Pilots.Hold)
      val world = new World(Seq(dt), Seq(cannon, pylon), pilots, Seq.empty)
      var f = 0
      while (f < 2000 && cannon.alive) { world.step(); f += 1 }
      (cannon.hp, dt.alive)
    }

    val (treatedCannon, treatedAlive) = runRush(rush = true)
    val (controlCannon, _) = runRush(rush = false)
    println(s"DIAG cannon-rush treatedCannonHp=$treatedCannon treatedAlive=$treatedAlive controlCannonHp=$controlCannon")
    assert(treatedCannon <= 0.0, "the exposed morphing cannon was never destroyed")
    assert(treatedAlive, "the rushing blade died on a cannon that cannot fire")
    assert(controlCannon == Protoss.PhotonCannon.maxTotalHealth, "the ring-held cannon took damage without the rush - the scenario does not discriminate")
  }

  test("a lone blind gun is still chewed, never held at edge") {
    val free = runRaid(dtStart = (0.0, -448.0), guards = false, observer = false, gunKind = Terran.Bunker)
    println(s"DIAG free alive=${free.alive} hp=${free.hpEnd.toInt} hold=${free.holdFires} push=${free.pushMoves}")
    assert(free.holdFires == 0, "the hold owned a blind gun the push already chews")
    assert(free.pushMoves > 0, "the push never walked the unseen approach at the gun")
  }
}
