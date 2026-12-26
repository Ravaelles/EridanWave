package starengine

import Micro.Actions.Combat.Decisionmaking.Combat
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Endless kite chase (review fix 2026-12-27, PurpleWave traces:
 * slotless dragoons attack-ordered a same-speed kiting dragoon
 * for minutes - distance never shrank while the perch recomputed
 * after the fleeing target every cycle). The treated pilot gates
 * the attack order on Combat.approachAttackApplies and marches to
 * the squad terminus instead; the control chases unconditionally.
 * The foe dragoon flees straight away at full speed whenever the
 * hunter is inside 20 tiles.
 */
class DragoonKiteChaseSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Hunt.name) }

  private val terminusX = 1200.0

  private class FleePilot(hunter: => Body) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      if (me.dist(hunter) < 20 * 32.0) MoveTo(me.x + 2000.0, me.y)
      else Hold
  }

  private class HunterPilot(target: => Body, treated: Boolean) extends Pilot {
    private var prevTargetX = 0.0
    private var firstFrame = true

    override def direct(me: Body, world: World): Directive = {
      val dist = me.dist(target)
      val movingAway = !firstFrame && (target.x - prevTargetX) * (target.x - me.x) > 0 && math.abs(target.x - prevTargetX) > 0.0
      prevTargetX = target.x
      firstFrame = false
      if ( ! treated) return Chase(target)

      val applies = Combat.approachAttackApplies(
        distPx = dist,
        weaponRangePx = me.rangeAgainst(target),
        sightPx = me.kind.sightPixels.toDouble,
        targetVisible = dist < me.kind.sightPixels,
        targetMovingAway = movingAway,
        targetAtLeastAsFast = target.kind.topSpeed >= me.kind.topSpeed)
      if (applies) Chase(target) else MoveTo(terminusX, me.y)
    }
  }

  private def run(treated: Boolean): (Body, Body, Double) = {
    val hunter = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val target = new Body(Protoss.Dragoon, 300.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    def hpilot = new HunterPilot(target, treated)
    def tpilot = new FleePilot(hunter)
    val world = new World(Seq(hunter), Seq(target),
      Map(hunter -> hpilot, target -> tpilot), Seq.empty)
    var minDist = Double.PositiveInfinity
    var i = 0
    while (i < 3000) {
      world.step()
      minDist = math.min(minDist, hunter.dist(target))
      i += 1
    }
    (hunter, target, minDist)
  }

  test("a same-speed kiting target is marched past, not chased forever") {
    val (treatedHunter, _, treatedMinDist) = run(treated = true)
    val (controlHunter, controlTarget, controlMinDist) = run(treated = false)
    println(s"DIAG treated hunterX=${treatedHunter.x.toInt} minDist=${treatedMinDist.toInt}; " +
      s"control hunterX=${controlHunter.x.toInt} minDist=${controlMinDist.toInt}")
    // Treated: marches to the squad terminus and settles there
    // instead of chasing the kite past it forever. (Collinear
    // same-speed geometry: the gap to the fleeing target never
    // shrinks in either arm - the terminus settle is the verdict.)
    assert(math.abs(treatedHunter.x - terminusX) <= 32.0,
      s"treated hunter did not settle at the terminus (x=${treatedHunter.x.toInt}) - it kept chasing the kite")
    // Control: unconditional chase never closes (same speed) and
    // blows straight past the terminus after the kite.
    assert(controlMinDist >= 256.0,
      "unconditional chase closed on the kite anyway - the scenario does not discriminate")
    assert(controlHunter.x > terminusX + 32.0,
      "control chase stopped at the terminus anyway - the scenario does not discriminate")
  }
}
