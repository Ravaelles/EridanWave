package starengine

import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Protoss.Detector.BeDetector
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Observer driver completeness (owner order 2026-12-23): eyes run
 * ONLY under BeDetector - never the standard Idle/Fight chain -
 * and the movement tail owns every frame the survival/escort legs
 * do not claim (scout tiles from the squad intent first, so an
 * expansion site gets checked for burrowed defenders before a
 * probe walks in). The pilot mirrors the production leg order
 * stripped to the raid: static-gun keep-off and hunter legs have
 * no actors here, so the contest is fleeAttackers (shipped
 * fleeMarginTiles kernel over class-pooled anti-air guns) above
 * the movement tail (shipped nearestScoutPixel kernel). The
 * controls are the pre-fix shapes: straight-line destination
 * flight through the guns, and Spot-only fallthrough (hold).
 */
class ObserverDriverSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Observer.name + StarEngineTags.Detector.name) }

  private class DriverPilot(dest: (Double, Double), fleeEnabled: Boolean, scoutTiles: Seq[Tile]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      if (fleeEnabled) {
        // Shipped shape (review fix): per-attacker margins, deepest
        // violator steers, dest on THAT attacker's margin ring.
        val violators = world.foes.view
          .filter(f => f.alive && f.kind.canAttack(me.kind))
          .flatMap(attacker => {
            val marginTiles = BeDetector.fleeMarginTiles(me.lossFraction, attacker.rangeAgainst(me) / 32.0)
            val distTiles = me.dist(attacker) / 32.0
            if (distTiles <= marginTiles) Some((attacker, marginTiles, distTiles)) else None
          })
        violators.reduceOption((a, b) => if (a._3 - a._2 <= b._3 - b._2) a else b).foreach { case (attacker, marginTiles, distTiles) =>
          val d = BeDetector.mobileGunDest(
            attacker = Pixel(attacker.x.toInt, attacker.y.toInt),
            own = Pixel(me.x.toInt, me.y.toInt),
            marginTiles = marginTiles, distTiles = distTiles)

          return MoveTo(d.x.toDouble, d.y.toDouble)
        }
      }

      // Scenario scout tiles are unexplored by construction (the
      // engine has no BWAPI explored grid; production passes the
      // live flag from the seam).
      BeDetector.nearestScoutPixel(Pixel(me.x.toInt, me.y.toInt), scoutTiles.map(t => (t.center, false))) match {
        case Some(pixel) => MoveTo(pixel.x.toDouble, pixel.y.toDouble)
        case None        => MoveTo(dest._1, dest._2)
      }
    }
  }

  test("an eye fleeing mobile guns keeps outside their reach while the destination stays east") {
    def run(fleeEnabled: Boolean): (Body, Seq[Body], Double) = {
      val eye = new Body(Protoss.Observer, 0.0, 0.0, Protoss.Observer.maxTotalHealth)
      eye.cloaked = true
      val marines = Seq(
        new Body(Terran.Marine, 200.0, 0.0, Terran.Marine.maxTotalHealth),
        new Body(Terran.Marine, 260.0, 40.0, Terran.Marine.maxTotalHealth))
      val world = new World(Seq(eye), marines,
        Map(eye -> new DriverPilot((600.0, 0.0), fleeEnabled, Seq.empty),
          marines(0) -> new Pilots.Hold,
          marines(1) -> new Pilots.Hold), Seq.empty)
      var minDist = Double.PositiveInfinity
      while (world.frame < 600 && eye.alive) {
        world.step()
        marines.filter(_.alive).foreach(m => minDist = math.min(minDist, eye.dist(m)))
      }
      (eye, marines, minDist)
    }

    val (eye, _, minDist) = run(fleeEnabled = true)
    val (controlEye, controlMarines, controlMin) = run(fleeEnabled = false)
    val marineRange = controlMarines.head.rangeAgainst(controlEye)
    println(s"DIAG flee: eyeHp=${eye.hp.toInt} minDist=${minDist.toInt}px marineRange=${marineRange.toInt}px")
    println(s"DIAG control: eyeHp=${controlEye.hp.toInt} minDist=${controlMin.toInt}px")
    assert(eye.alive && eye.hp == Protoss.Observer.maxTotalHealth, "the fleeing eye took fire inside the gun margin")
    assert(minDist > marineRange, "the fleeing eye closed inside marine reach")
    assert(controlMin <= marineRange, "the straight-line control never entered marine reach - the scenario does not discriminate")
  }

  test("the movement tail scouts the expansion tile and reveals the burrowed defenders") {
    def run(withTail: Boolean): (Body, World, Body, Body) = {
      val eye = new Body(Protoss.Observer, 0.0, 0.0, Protoss.Observer.maxTotalHealth)
      eye.cloaked = true
      val scoutTile = Tile(20, 25)
      val ling = new Body(Zerg.Zergling, scoutTile.center.x.toDouble, scoutTile.center.y.toDouble, Zerg.Zergling.maxTotalHealth)
      ling.burrowed = true
      ling.passive = true
      val mine = new Body(Terran.SpiderMine, scoutTile.center.x + 64.0, scoutTile.center.y, Terran.SpiderMine.maxTotalHealth)
      mine.burrowed = true
      mine.passive = true
      // A tracked enemy warrior far away: overmind stays off (production gate), the tail owns the frame.
      val farMarine = new Body(Terran.Marine, 3000.0, 0.0, Terran.Marine.maxTotalHealth)
      farMarine.seenByOpponent = true
      farMarine.passive = true
      val pilot: Pilot = if (withTail) new DriverPilot((0.0, 0.0), fleeEnabled = false, scoutTiles = Seq(scoutTile)) else new Pilots.Hold
      val world = new World(Seq(eye), Seq(ling, mine, farMarine),
        Map(eye -> pilot, ling -> new Pilots.Hold, mine -> new Pilots.Hold, farMarine -> new Pilots.Hold), Seq.empty)
      while (world.frame < 600 && eye.alive) world.step()
      (eye, world, ling, mine)
    }

    val (eye, world, ling, mine) = run(withTail = true)
    val (_, controlWorld, controlLing, controlMine) = run(withTail = false)
    val known = world.knownFoes
    println(s"DIAG tail: eyeAt=${eye.x.toInt},${eye.y.toInt} lingKnown=${known.contains(ling)} mineKnown=${known.contains(mine)}")
    println(s"DIAG control: lingKnown=${controlWorld.knownFoes.contains(controlLing)} mineKnown=${controlWorld.knownFoes.contains(controlMine)}")
    assert(known.contains(ling), "the burrowed zergling at the scout tile was never revealed")
    assert(known.contains(mine), "the burrowed mine at the scout tile was never revealed")
    assert(! controlWorld.knownFoes.contains(controlLing), "the hold control revealed the ling anyway - the scenario does not discriminate")
  }
}
