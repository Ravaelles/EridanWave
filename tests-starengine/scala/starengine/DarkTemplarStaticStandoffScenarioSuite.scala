package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.DarkTemplar.{DarkTemplarEvade, DarkTemplarStaticPush, DarkTemplarStaticStandoff}
import Micro.Targeting.DarkTemplarTargets
import ProxyBwapi.Races.{Protoss, Terran}
import ProxyBwapi.UnitClasses.UnitClass
import org.scalatest.funsuite.AnyFunSuite

/**
 * DT static-gun standoff: a Templar raiding past a remembered Cannon must
 * never walk into its reach. The ladder bill is two Templars feeding one
 * guarded Cannon one after another: the detector arm never fires on an
 * unseen eye, the reveal only fires once the tile already burns - inside
 * gun reach, eating the guard volley the whole way out, and the hunt
 * re-grabs the covered prey on the next frame. The standoff owns the
 * approach first: a hull inside the band HOLDS at the edge (owner
 * order) - no two-tile stride out, only a tenth-of-a-tile nudge
 * deeper than the inside edge. The stride was half of the in-out
 * oscillation that killed raiders at Photon Cannons. Speeds,
 * reaches, damage and sights are the real UnitType numbers;
 * both pilots call the shipped kernels, the engine owns the loop only.
 * The band sits
 * deliberately inside the Cannon's eleven-tile eyes: verification by
 * approach - a real gun reveals the hull and the evade legs own those
 * frames, a stale memory lets it straight through.
 */
class DarkTemplarStaticStandoffScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Detector.name) }

  private def sightPx(kind: UnitClass): Double =
    kind.sightPixels.toDouble

  private def away(me: Body, x: Double, y: Double): (Double, Double) = {
    val dx = me.x - x
    val dy = me.y - y
    val dist = Math.sqrt(dx * dx + dy * dy)
    if (dist > 0) (dx / dist, dy / dist) else (0.0, 1.0)
  }

  private def pixelOf(b: Body): Pixel = new Pixel(b.x.toInt, b.y.toInt)

  /**
   * Production order, stripped to the raid: standoff, latched detector
   * evade, reveal withdraw, hunt. Knowledge is modeled, not omniscient:
   * only foes inside our own sight are known (mirrors per-unit matchups),
   * the remembered gun list stands in for With.units.enemy memory, and
   * the ground-truth reveal comes from the world (mirrors
   * tile.enemyDetected). Approaching reads the closing distance (mirrors
   * isOtherUnitFacingUs); the engine stops instantly, like the game.
   */
  private class RaidPilot(
    id: Int,
    goal: (Double, Double),
    safety: (Double, Double),
    remembered: Seq[Body],
    useStandoff: Boolean,
    usePush: Boolean) extends Pilot {

    var standoffFires: Int = 0
    var holdFires: Int = 0
    var pushMoves: Int = 0
    var pushSwipes: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val dtSight = me.kind.sightPixels.toDouble
      val guns = remembered.filter(_.alive)
      // Push, the unseen raid: no burn, no shots landed - walk straight
      // at the remembered gun, swiping the weakest hittable in reach
      // plus the margin, masonry included.
      if (usePush && guns.nonEmpty
        && world.detectorsRevealing(me).isEmpty && ! world.underAttack(me)) {
        val gun = guns.minBy(me.dist)
        val near = world.foes.filter(f =>
          f.alive && me.dist(f) <= dtSight && me.canHit(f)
            && me.dist(f) <= me.rangeAgainst(f) + DarkTemplarStaticPush.attackMarginTiles * 32.0)
        near.sortBy(me.dist).headOption match {
          case Some(prey) =>
            pushSwipes += 1

            return Chase(prey)

          case None =>
            pushMoves += 1

            return MoveTo(gun.x, gun.y)
        }
      }

      if (guns.nonEmpty) {
        val dist = guns.map(me.dist).min
        val gun = guns.minBy(me.dist)
        // Gun-relative band, mirroring the shipped standoff: the gun's
        // current reach plus the wound-scaled band, never a fixed radius.
        val gunRangeTiles = gun.rangeAgainst(me) / 32.0
        val woundBonusTiles = (1.0 - me.hp / me.kind.maxTotalHealth) * 7.0
        val approachTiles = DarkTemplarStaticStandoff.approachTiles(gunRangeTiles, woundBonusTiles)
        val releaseTiles = DarkTemplarStaticStandoff.releaseTiles(gunRangeTiles, woundBonusTiles)
        // Real retreat, production gate (owner order): only a burning
        // tile or landed shots, and only when an attacker can actually
        // punish the reveal - proximity to eyes or guns never runs the
        // hull off anymore; those frames belong to the hold below.
        val revealed = world.detectorsRevealing(me).nonEmpty
        val shotAt = world.underAttack(me)
        val punishable = shotAt || world.foes.exists(f =>
          f.alive && f.canHit(me) && me.dist(f) <= f.rangeAgainst(me) && revealed && me.dist(f) / 32.0 < DarkTemplarEvade.holdVsDetectorTiles)
        if (punishable) {
          val threat = world.foes.filter(_.alive).sortBy(me.dist).headOption.getOrElse(gun)
          val (dx, dy) = away(me, threat.x, threat.y)

          return MoveTo(me.x + dx * 5.0 * 32.0, me.y + dy * 5.0 * 32.0)
        }

        if (useStandoff && DarkTemplarStaticStandoff.standoffLatched(
          id, dist / 32.0, releaseTiles)) {
          standoffFires += 1
          // Prey in reach dies from the hold and from the nudge alike.
          val open = world.foes.filter(f =>
            f.alive && me.dist(f) <= dtSight && DarkTemplarTargets.isPrey(f.kind) && me.dist(f) <= me.rangeAgainst(f))
          open.sortBy(me.dist).headOption match {
            case Some(prey) =>
              return Chase(prey)

            case None =>
          }

          if (DarkTemplarStaticStandoff.shouldNudge(dist / 32.0, gunRangeTiles, woundBonusTiles)) {
            val (dx, dy) = away(me, gun.x, gun.y)
            val nudgePx = DarkTemplarStaticStandoff.nudgeTiles * 32.0

            return MoveTo(me.x + dx * nudgePx, me.y + dy * nudgePx)
          }

          holdFires += 1

          return Hold
        }
      }

      val knownEyes = world.foes.filter(f => f.alive && f.kind.isDetector && me.dist(f) <= dtSight)

      val open = world.foes.filter(f =>
        f.alive && me.dist(f) <= dtSight && DarkTemplarTargets.isPrey(f.kind)
          && ! knownEyes.exists(e => DarkTemplarEvade.underDetection(
            pixelOf(f), Seq((pixelOf(e), e.kind.sightPixels.toDouble)))))
      open.sortBy(me.dist).headOption match {
        case Some(prey) => Chase(prey)
        case None       => MoveTo(goal._1, goal._2)
      }
    }
  }

  private def runRaid(useStandoff: Boolean, usePush: Boolean, dtStart: (Double, Double), frames: Int, liveGun: Boolean = true, guards: Boolean = true, woundedHp: Double = Protoss.DarkTemplar.maxTotalHealth): (Body, RaidPilot, Double) = {
    val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
    val goons = if (guards) Seq(
      new Body(Protoss.Dragoon, -100.0, 120.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 100.0, 120.0, Protoss.Dragoon.maxTotalHealth)) else Seq.empty
    val dt = new Body(Protoss.DarkTemplar, dtStart._1, dtStart._2, woundedHp)
    dt.cloaked = true
    // Stale memory: the remembered gun has no live body in the world,
    // so the tile never burns and the push walks the pixel down.
    val remembered = Seq(cannon)
    val foes = (if (liveGun) Seq(cannon) else Seq.empty) ++ goons
    val pilot = new RaidPilot(11, (0.0, 600.0), (0.0, -500.0), remembered, useStandoff, usePush)
    val pilots: Map[Body, Pilot] = Map(dt -> pilot) ++ foes.map(_ -> new Pilots.Hold)
    val world = new World(Seq(dt), foes, pilots, Seq.empty)
    var f = 0
    var minGun = Double.PositiveInfinity
    while (f < frames && dt.alive) {
      world.step()
      minGun = Math.min(minGun, Math.hypot(dt.x - cannon.x, dt.y - cannon.y))
      f += 1
    }
    (dt, pilot, minGun)
  }

  test("a stale memory lets the raid straight through, never holding at the band") {
    // Owner order (7.25/7.35): a remembered gun with no live body never
    // burns, so the push walks the pixel down instead of cowering at
    // the old twelve-tile line.
    DarkTemplarEvade.reset()
    DarkTemplarStaticStandoff.reset()
    val (ghost, ghostPilot, ghostMin) = runRaid(useStandoff = true, usePush = true, dtStart = (0.0, -448.0), frames = 1500, liveGun = false, guards = false)
    println(s"DIAG ghost alive=${ghost.alive} hp=${ghost.hp.toInt} push=${ghostPilot.pushMoves}+${ghostPilot.pushSwipes} standoff=${ghostPilot.standoffFires} minGun=${ghostMin.toInt}px")
    assert(ghostPilot.pushMoves > 0, "the push never walked the unseen approach straight at the memory")
    assert(ghostPilot.standoffFires == 0, "the standoff held empty ground - verified-empty pixels belong to the hunt, never to the hold")
    assert(ghostMin < 3.0 * 32.0, "the raid never walked the stale memory down")
    assert(ghost.alive, "the Templar died walking at a ghost")
    assert(ghost.hp == Protoss.DarkTemplar.maxTotalHealth, "the Templar took fire it should never have met")

  }

  test("a Templar caught inside the band holds at the edge instead of striding out") {
    // Band geometry follows the shipped gun-relative math: a fresh hull
    // holds at the gun's own reach, so a full-health start just outside
    // reach never trips the hold - the wound-scaled band is what holds a
    // holed hull further out. Start wounded inside the widened band but
    // outside reach: the hold owns the frame where the hull stands,
    // and the guns never touch it.
    val cannonRange = Protoss.PhotonCannon.pixelRangeMax.toDouble
    DarkTemplarEvade.reset()
    DarkTemplarStaticStandoff.reset()
    val woundHp = Protoss.DarkTemplar.maxTotalHealth - 40.0
    val woundTiles = (1.0 - woundHp / Protoss.DarkTemplar.maxTotalHealth) * 7.0
    val releasePx = (cannonRange / 32.0 + woundTiles + 0.1) * 32.0
    val (dt, pilot, minGun) = runRaid(useStandoff = true, usePush = true, dtStart = (0.0, -290.0), frames = 800, woundedHp = woundHp)
    println(s"DIAG inside alive=${dt.alive} hp=${dt.hp.toInt} holds=${pilot.holdFires} standoff=${pilot.standoffFires} minGun=${minGun.toInt}px")
    assert(pilot.holdFires > 0, "the hold never owned the frame inside the band")
    assert(minGun > cannonRange, "the Templar entered gun reach it must never touch")
    assert(minGun < releasePx, "the Templar never pressed into the band it must own")
    assert(dt.alive, "the Templar died inside the band")
    assert(dt.hp == woundHp, "the Templar took fire it should never have met")
  }

  test("an unseen Templar walks straight at the gun and swipes the masonry") {
    val dtSight = Protoss.DarkTemplar.sightPixels.toDouble

    def runPush(usePush: Boolean): (Body, Body, Body, RaidPilot) = {
      val dt = new Body(Protoss.DarkTemplar, 0.0, -448.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      val bunker = new Body(Terran.Bunker, 0.0, 0.0, Terran.Bunker.maxTotalHealth)
      val depot = new Body(Terran.SupplyDepot, 0.0, -100.0, Terran.SupplyDepot.maxTotalHealth)
      DarkTemplarEvade.reset()
      DarkTemplarStaticStandoff.reset()
      val pilot = new RaidPilot(13, (0.0, 600.0), (0.0, -900.0), Seq(bunker), useStandoff = true, usePush)
      val pilots: Map[Body, Pilot] = Map(dt -> pilot, bunker -> new Pilots.Hold, depot -> new Pilots.Hold)
      val world = new World(Seq(dt), Seq(bunker, depot), pilots, Seq.empty)
      var f = 0
      while (f < 1500 && dt.alive && (bunker.alive || depot.alive)) { world.step(); f += 1 }
      (dt, bunker, depot, pilot)
    }

    val (dt, bunker, depot, pilot) = runPush(usePush = true)
    println(s"DIAG push alive=${dt.alive} hp=${dt.hp.toInt} moves=${pilot.pushMoves} swipes=${pilot.pushSwipes} bunker=${bunker.hp.toInt} depot=${depot.hp.toInt}")
    assert(pilot.pushSwipes > 0, "the push never swiped on the way in - the widened reach buys nothing")
    assert(depot.hp < Terran.SupplyDepot.maxTotalHealth, "the Templar walked past masonry it was ordered to swipe")
    assert(dt.alive, "the unseen Templar died where nothing could see it")
    assert(dt.hp == Protoss.DarkTemplar.maxTotalHealth, "the unseen Templar took fire it should never have met")

    val (oldDt, oldBunker, oldDepot, oldPilot) = runPush(usePush = false)
    println(s"DIAG nopush alive=${oldDt.alive} bunker=${oldBunker.hp.toInt} depot=${oldDepot.hp.toInt}")
    assert(oldPilot.pushSwipes == 0, "the push swiped with its flag off")
    assert(oldDepot.hp == Terran.SupplyDepot.maxTotalHealth, "the old brain swipes masonry it should walk past - nothing to fix here")
  }
}
