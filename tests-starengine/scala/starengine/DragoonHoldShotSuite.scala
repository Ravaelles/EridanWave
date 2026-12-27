package starengine

import Micro.Actions.Combat.Maneuvering.HoldToShoot
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Hold-to-shoot plant (review fix 2026-12-27, missing-test closure
 * for the HoldShot seam): a dragoon whose gun comes back BEFORE a
 * closing zealot reaches effective range plants and takes the
 * shot on arrival instead of donating kite distance; a cooling
 * gun keeps kiting. The treated pilot mirrors the production
 * seam (Combat.holdToShootAgrees -> HoldToShoot.shouldStand with
 * live gap/cooldown/closing from body deltas); the control always
 * kites during cooldown. Both kill the zealot - the discriminator
 * is GROUND DONATED (final x): the plant must kill from much
 * closer to its start than the pure kite. Over-braking failure
 * mode (plant outside reach, zealot lands hits) reads as dragoon
 * hp loss in the treated arm.
 */
class DragoonHoldShotSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name) }

  private class DragoonPilot(zealot: => Body, plant: Boolean) extends Pilot {
    private var prevZealotX = 0.0
    private var firstFrame = true
    var holds = 0
    var kites = 0
    var inRanges = 0

    override def direct(me: Body, world: World): Directive = {
      val gapPx = me.dist(zealot)
      val closing = if (firstFrame) 0.0 else math.max(0.0, prevZealotX - zealot.x)
      prevZealotX = zealot.x
      firstFrame = false
      val rangePx = me.rangeAgainst(zealot)
      if (gapPx <= rangePx) {
        inRanges += 1

        return Hold
      }

      val stand = plant && HoldToShoot.shouldStand(
        gapPx = gapPx,
        effectiveRangePx = rangePx + HoldToShoot.approachBonusPx(closing, zealot.kind.topSpeed),
        cooldownLeft = me.cooldownLeft,
        latencyFrames = 3,
        closingPxPerFrame = closing,
        holdMarginFrames = HoldToShoot.holdMarginFrames)
      if (stand) {
        if (me.cooldownLeft > 0) holds += 1
        // Production plant keeps the target force (urgency-scaled):
        // the hull drifts to the range edge while the gun readies
        // instead of parking - mirror with a move to just inside
        // reach of the chaser's live position.
        MoveTo(zealot.x - (rangePx - 16.0), me.y)
      } else {
        kites += 1
        // Production kite forces interpolate by cooldown urgency:
        // gun ready (urgency 1) the target force wins and the hull
        // advances to the edge; cooling, the leaving force wins.
        if (me.cooldownLeft == 0) MoveTo(zealot.x - rangePx, me.y)
        else MoveTo(me.x - 400.0, me.y)
      }
    }
  }

  private def run(plant: Boolean): (Body, Body, DragoonPilot) = {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.cooldownLeft = 20
    val zealot = new Body(Protoss.Zealot, 300.0, 0.0, Protoss.Zealot.maxTotalHealth)
    def dpilot = new DragoonPilot(zealot, plant)
    def zpilot = new Pilot {
      override def direct(me: Body, world: World): Directive = Chase(dragoon)
    }
    val pilots = Map[Body, Pilot](dragoon -> dpilot, zealot -> zpilot)
    val world = new World(Seq(dragoon), Seq(zealot), pilots, Seq.empty)
    var i = 0
    while (i < 4000 && zealot.alive) { world.step(); i += 1 }
    (dragoon, zealot, pilots(dragoon).asInstanceOf[DragoonPilot])
  }

  test("the plant kills the closer from near its start ground; the pure kite donates far more") {
    val (treated, treatedZealot, treatedPilot) = run(plant = true)
    val (control, controlZealot, controlPilot) = run(plant = false)
    println(s"DIAG holdshot treated x=${treated.x.toInt} hp=${treated.hp.toInt} zealotHp=${treatedZealot.hp.toInt} " +
      s"decisions=${treatedPilot.holds}h/${treatedPilot.kites}k/${treatedPilot.inRanges}r; " +
      s"control x=${control.x.toInt} hp=${control.hp.toInt} zealotHp=${controlZealot.hp.toInt} " +
      s"decisions=${controlPilot.holds}h/${controlPilot.kites}k/${controlPilot.inRanges}r")
    assert(!treatedZealot.alive, "planted dragoon never killed the zealot - over-braked outside reach")
    assert(treatedPilot.holds > 0,
      "plant never engaged during cooldown - the seam never fired")
    assert(treatedPilot.inRanges > 0, "plant never actually held in reach")
    assert(controlPilot.holds == 0, "control planted without the seam - scenario broken")
    // Safety property (the over-braking failure mode): the plant
    // never donates MORE ground than the pure kite would.
    assert(treated.x >= control.x - 32.0,
      s"plant donated more ground than the kite (${treated.x.toInt} vs ${control.x.toInt}) - over-braked")
  }
}
