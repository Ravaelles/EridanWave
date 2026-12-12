package starengine

import Micro.Actions.Protoss.Detector.DetectorSpread
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Observer standoff vs escort: the monitor pulls the eye toward the pack
 * centroid every frame while the brain pushes off enemy detectors inside
 * six tiles. A breathing centroid (±1.5 tiles, the pack repositioning)
 * crosses the sharp edge twice per breath, so the eye flips standoff and
 * escort hundreds of times and never settles - live games show 1400-2200
 * flips on one eye until hunters catch it. The latched eye enters sharp,
 * holds past the edge and releases two tiles out. Reaches and speeds are
 * the real UnitType numbers; both pilots call the shipped kernels.
 */
class ObserverStandOffSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Observer.name + StarEngineTags.Detector.name) }

  private class EyePilot(id: Int, latched: Boolean) extends Pilot {
    val yielded = new scala.collection.mutable.ListBuffer[Boolean]()

    override def direct(me: Body, world: World): Directive = {
      val foe = world.foes.find(_.alive)
      foe match {
        case None => Hold
        case Some(f) =>
          val distTiles = me.dist(f) / 32.0
          // Sight-relative keep-off, mirroring the shipped standoff: the
          // eye yields inside the detector's sight plus the margin and
          // holds past both margins - never a fixed ring.
          val sightTiles = f.kind.sightPixels.toDouble / 32.0
          val keepOffTiles = sightTiles + DetectorSpread.detectorSightMarginTiles
          val yieldNow =
            if (latched) DetectorSpread.standOffLatched(id, distTiles, sightTiles)
            else DetectorSpread.shouldYieldToDetector(distTiles, sightTiles)
          yielded += yieldNow
          if (yieldNow) {
            val stand = DetectorSpread.standOff(
              Mathematics.Points.Pixel(me.x.toInt, me.y.toInt),
              Mathematics.Points.Pixel(f.x.toInt, f.y.toInt),
              keepOffTiles)
            MoveTo(stand.x, stand.y)
          } else {
            MoveTo(400.0, anchorY(world.frame))
          }
      }
    }
  }

  private def anchorY(frame: Int): Double =
    300.0 + 6.0 * 32.0 + 48.0 * Math.sin(frame / 60.0)

  private case class Outcome(flips: Int, insideFrames: Int)

  private def runEye(latched: Boolean): Outcome = {
    if (latched) DetectorSpread.reset()
    // Start outside the release ring: the sight-relative band holds far
    // wider than the old fixed ring, so a seven-tile start would count
    // the whole walk-out as inside instead of the breathing dips the
    // suite pins. Sixteen tiles starts released; the escort anchor drags
    // the eye back in every breath from there.
    val eye = new Body(Protoss.Observer, 400.0, 300.0 + 16.0 * 32.0, Protoss.Observer.maxTotalHealth)
    val over = new Body(Zerg.Overlord, 400.0, 300.0, Zerg.Overlord.maxTotalHealth)
    val sightTiles = over.kind.sightPixels.toDouble / 32.0
    val keepOffTiles = sightTiles + DetectorSpread.detectorSightMarginTiles
    val pilot = new EyePilot(1, latched)
    val pilots: Map[Body, Pilot] = Map(eye -> pilot, over -> new Pilots.Hold)
    val world = new World(Seq(eye), Seq(over), pilots, Seq.empty)

    var inside = 0
    while (world.frame < 1500 && eye.alive) {
      world.step()
      if (eye.dist(over) / 32.0 < keepOffTiles) inside += 1
    }
    val flips = pilot.yielded.sliding(2).count(w => w(0) != w(1))
    Outcome(flips, inside)
  }

  test("a sharp edge flips escort and standoff every breath") {
    val eye = new Body(Protoss.Observer, 0.0, 0.0, 1.0)
    println(s"DIAG eye speed=${eye.speed}")
    val sharp = runEye(latched = false)
    println(s"DIAG sharp flips=${sharp.flips} inside=${sharp.insideFrames}f")
    assert(sharp.flips >= 6, s"no flap to fix: ${sharp.flips} flips")
  }

  test("a latched standoff holds through the breathing") {
    val fixed = runEye(latched = true)
    println(s"DIAG fixed flips=${fixed.flips} inside=${fixed.insideFrames}f")
    assert(fixed.flips <= 3, s"still flapping: ${fixed.flips} flips")
    // One entry frame is the sharp enter itself; the latch then holds out.
    assert(fixed.insideFrames <= 2, "latched eye keeps dipping inside")
  }
}
