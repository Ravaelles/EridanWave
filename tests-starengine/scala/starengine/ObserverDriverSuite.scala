package starengine

import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Maneuvering.AirFlee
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
 * AirFlee reach-margin kernel over class-pooled anti-air guns) above
 * the movement tail (shipped nearestScoutPixel kernel). The
 * controls are the pre-fix shapes: straight-line destination
 * flight through the guns, and Spot-only fallthrough (hold).
 */
class ObserverDriverSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Observer.name + StarEngineTags.Detector.name) }

  private class DriverPilot(dest: (Double, Double), fleeEnabled: Boolean, scoutTiles: Seq[Tile],
                            squadAnchor: Option[Pixel] = None) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      if (fleeEnabled) {
        // Shipped shape (fleeAttackers): wound margin off the worst
        // answering reach, scored flee off the worst penetration,
        // blended toward the squad anchor (3 away : 3 squad).
        // Map bounds are unbounded in the engine (corner guard passes).
        val foes = world.foes.view.filter(f => f.alive && f.kind.canAttack(me.kind)).toSeq
        val marginTiles = AirFlee.reachMarginTiles(
          me.lossFraction,
          BeDetector.marginLowTiles,
          BeDetector.marginHighTiles,
          foes.map(_.rangeAgainst(me) / 32.0).reduceOption(_ max _).getOrElse(0.0))
        AirFlee.fleeScored(
          Pixel(me.x.toInt, me.y.toInt),
          foes.map(t => (Pixel(t.x.toInt, t.y.toInt), AirFlee.triggerTiles * 32.0 - me.dist(t))),
          _ > 0.0,
          marginTiles * 32.0,
          4096,
          4096,
          awayWeight = BeDetector.fleeAwayWeight,
          anchors = squadAnchor.map(a => (a, BeDetector.fleeSquadWeight)).toSeq).foreach(dest => {

          return MoveTo(dest.x.toDouble, dest.y.toDouble)
        })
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
    // Both arms walk the same east tail destination: treatment eye
    // must survive on the flee leg alone (review fix - the pre-fix
    // scenario confounded flee-leg-off with a westward tail).
    def run(fleeEnabled: Boolean): (Body, Seq[Body], Double) = {
      // Mid-map spawn (2000,2000): clear of the corner-guard squares
      // at both edges, so the scored flee dest is the plain away-ray.
      val eye = new Body(Protoss.Observer, 2000.0, 2000.0, Protoss.Observer.maxTotalHealth)
      eye.cloaked = true
      val marines = Seq(
        new Body(Terran.Marine, 2200.0, 2000.0, Terran.Marine.maxTotalHealth),
        new Body(Terran.Marine, 2260.0, 2040.0, Terran.Marine.maxTotalHealth))
      // SAME east destination in both arms (review fix): the old
      // scenario sent the flee arm west, so it passed even if the
      // flee leg never fired. Now the tail walks east through the
      // marine line in both arms; only the scored flee leg keeps
      // the treatment eye out of reach (it shuttles around the
      // trigger ring instead of crossing the guns).
      val dest = (2600.0, 2000.0)
      val world = new World(Seq(eye), marines,
        Map(eye -> new DriverPilot(dest, fleeEnabled, Seq.empty),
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

  test("an eye with the enemy between it and its squad flees back around the flank to the squad") {
    // Owner order 2026-12-26 (DaQin trace: ObserverSpot <->
    // ObserverFlee yo-yo while enemy DTs killed the squad unseen):
    // the eye sits EAST of the enemy guns, its squad WEST beyond
    // them. Pure away-flee runs it further east (no detection for
    // the squad); the blended run (3 away : 3 squad) slides it
    // around the marine flank squad-ward, inside detection of the
    // squad front, with the army between eye and guns.
    def run(blended: Boolean): (Body, Double, Double) = {
      val eye = new Body(Protoss.Observer, 2600.0, 2000.0, Protoss.Observer.maxTotalHealth)
      eye.cloaked = true
      val marines = Seq(
        new Body(Terran.Marine, 2400.0, 2000.0, Terran.Marine.maxTotalHealth),
        new Body(Terran.Marine, 2460.0, 2040.0, Terran.Marine.maxTotalHealth))
      val squadAnchor = Pixel(1200, 2200)
      val pilot = new DriverPilot((3400.0, 2000.0), fleeEnabled = true, Seq.empty,
        squadAnchor = if (blended) Some(squadAnchor) else None)
      val world = new World(Seq(eye), marines,
        Map(eye -> pilot,
          marines(0) -> new Pilots.Hold,
          marines(1) -> new Pilots.Hold), Seq.empty)
      var minSquadDist = Double.PositiveInfinity
      var i = 0
      while (i < 600 && eye.alive) {
        world.step()
        minSquadDist = math.min(minSquadDist, math.hypot(eye.x - squadAnchor.x, eye.y - squadAnchor.y))
        i += 1
      }
      (eye, minSquadDist, math.hypot(eye.x - squadAnchor.x, eye.y - squadAnchor.y))
    }
    val startDist = math.hypot(2600.0 - 1200.0, 2000.0 - 2200.0)
    val (treated, treatedMin, treatedEnd) = run(blended = true)
    val (control, controlMin, _) = run(blended = false)
    println(s"DIAG flank treated x=${treated.x.toInt} hp=${treated.hp.toInt} minSquadDist=${treatedMin.toInt} endDist=${treatedEnd.toInt}; " +
      s"control x=${control.x.toInt} hp=${control.hp.toInt} minSquadDist=${controlMin.toInt} startDist=${startDist.toInt}")
    assert(treated.hp == Protoss.Observer.maxTotalHealth, "blended eye took marine fire on the flank run")
    assert(treatedMin < startDist - 100.0, "blended eye never moved squad-ward around the flank")
    assert(controlMin >= startDist - 10.0, "pure-away control approached the squad anyway - the scenario does not discriminate")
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
