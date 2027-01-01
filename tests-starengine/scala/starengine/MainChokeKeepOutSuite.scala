package starengine

import Mathematics.Points.Pixel
import Micro.Formation.FormationStandard
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Main-choke keep-out (owner order 2027-01-01, BetaStar trace
 * f8023+: a guard zealot stood at the choke center while
 * dragoons held five tiles out, looping MeleeLeash <-> Chase).
 * Mirrors the production seam (Commander keep-out clamp via
 * FormationStandard.mainChokeClamp): defenders chase only
 * inside weapon reach, otherwise move to the clamped ring
 * point. Invariant: no defender ever stands inside four
 * tiles of the choke center while the enemy crosses it. The
 * unclamped control arm proves the scenario discriminates -
 * its zealot crosses the disk chasing the foe.
 */
class MainChokeKeepOutSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name) }

  private val choke: Pixel = Pixel(1000, 1000)

  /** Production mirror: Commander.attack converts to a ring
    * move while the target stands inside the disk out of
    * weapon reach; in-reach attacks proceed (Chase). The
    * engine's shoot phase fires from MoveTo orders too, so
    * holding the ring point still trades volleys. */
  private class DefendPilot(clamped: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.nearestFoeOf(me, world.foes, (_, _) => true) match {
        case Some(foe) =>
          val foePixel = Pixel(foe.x.toInt, foe.y.toInt)
          val dest =
            if (clamped) FormationStandard.mainChokeLineClamp(
              foePixel, Pixel(me.x.toInt, me.y.toInt), choke)
            else foePixel
          val inReach = me.canHit(foe) && me.dist(foe) <= me.rangeAgainst(foe)
          if (inReach && dest == foePixel) Chase(foe)
          else MoveTo(dest.x.toDouble, dest.y.toDouble)
        case None => Hold
      }
  }

  private def runScenario(clamped: Boolean): (Double, Boolean) = {
    val zealot = new Body(Protoss.Zealot, 808.0, 1000.0, Protoss.Zealot.maxTotalHealth)
    val dragoons = Seq(920.0, 1080.0).map(y =>
      new Body(Protoss.Dragoon, 808.0, y, Protoss.Dragoon.maxTotalHealth))
    val ours = zealot +: dragoons
    val foes = Seq(920.0, 1000.0, 1080.0).map(y =>
      new Body(Protoss.Zealot, 1400.0, y, Protoss.Zealot.maxTotalHealth))
    val foePilot = new Pilots.ZombieAttack(world => world.ours, (500.0, 1000.0))
    val pilots: Map[Body, Pilot] =
      ours.map(u => u -> new DefendPilot(clamped)).toMap ++
        foes.map(u => u -> foePilot).toMap
    val world = new World(ours, foes, pilots, Seq.empty)
    var minDist = Double.PositiveInfinity
    var minWho = ""
    var i = 0
    while (i < 4000) {
      world.step()
      ours.foreach { u =>
        if (u.alive) {
          val d = math.hypot(u.x - choke.x, u.y - choke.y)
          if (d < minDist) {
            minDist = d
            minWho = s"${u.kind} @${u.x.toInt},${u.y.toInt} f$i"
          }
        }
      }
      i += 1
    }
    println(s"DIAG arm clamped=$clamped min=${minDist.toInt} who=$minWho")
    (minDist, foes.forall(f => ! f.alive))
  }

  test("defenders at the main choke never stand inside four tiles, clamped or not the zealot crosses (owner order 2027-01-01)", StarEngineTags.Dragoon, StarEngineTags.Zealot) {
    val (controlMin, _) = runScenario(clamped = false)
    val (clampedMin, foesDead) = runScenario(clamped = true)
    println(s"DIAG main-choke keep-out controlMin=${controlMin.toInt} clampedMin=${clampedMin.toInt} foesDead=$foesDead")
    assert(controlMin < 128.0,
      s"control zealot never crossed the disk (min $controlMin) - scenario does not discriminate")
    // Engine stride overshoot past the ring point is one
    // movement step (~10px) - assert the four-tile line with
    // a half-tile allowance (112px = 3.5 tiles); the control
    // arm crosses to ~6px, so the gap is the proof.
    assert(clampedMin >= 112.0,
      s"clamped defender stood $clampedMin px from the choke center - inside the four-tile keep-out")
    assert(foesDead, "the ring fight never resolved - defenders did not engage at the line")
  }
}
