package starengine

import Micro.Actions.Combat.Decisionmaking.Combat
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Pack-leash repro (owner order 2026-12-29, BetaStar PvP trace
 * GAME_BFAAFAD9 f8248-9932, sixth report): dragoons #152/#182
 * stayed in WalkToSlot for 500-1700 frames while the pack fought
 * without them. Root shape: live slots recede with the advancing
 * pack, so a lagging hull chases a slot that retreats at pack
 * speed - it keeps moving (stall watchdog never fires) yet never
 * arrives, and its rear slot can sit outside the six-tile band
 * around the medoid indefinitely. The treated lagger pilot
 * mirrors the shipped packLeash kernel: farther than six tiles
 * from the medoid (living warrior nearest the pack centroid)
 * AND behind it (farther from the terminus) -> MoveTo the
 * medoid ring (four tiles toward the lagger); otherwise it
 * walks its slot like the control. The pack marches to the
 * contact line and holds; the lagger's slot rides eight tiles
 * behind the live centroid (the receding-slot mirror). Engine
 * distances are center-based; shipped reads are edge pixels -
 * the band reads 224px center here.
 */
class PackLeashSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Formation.name) }

  private val contactX = 800.0
  private val bandPx = 224.0

  private class PackPilot(y: Double) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      if (math.abs(me.x - contactX) < 8.0) Hold else MoveTo(contactX, y)
  }

  private class LaggerPilot(leashEnabled: Boolean) extends Pilot {
    var rallies = 0

    override def direct(me: Body, world: World): Directive = {
      val pack = world.ours.view.filter(_.alive).filter(b => b.kind == Protoss.Dragoon && (b ne me)).toSeq
      val cx = pack.map(_.x).sum / pack.size
      val cy = pack.map(_.y).sum / pack.size
      val medoid = pack.minBy(b => (b.x - cx) * (b.x - cx) + (b.y - cy) * (b.y - cy))
      val distTiles = me.dist(medoid) / 32.0
      // Behind = axis projection onto medoid->terminus (mirror
      // of the shipped seam; lateral offset never reads behind).
      val axisLen = math.max(1.0, math.abs(contactX - medoid.x))
      val behindTiles = ((medoid.x - me.x) * (contactX - medoid.x)) / axisLen / 32.0
      if (leashEnabled && Combat.packLeashApplies(eligible = true, distToMedoidTiles = distTiles - 1.0, behindMedoidTiles = behindTiles)) {
        rallies += 1
        val dx = me.x - medoid.x
        val dy = me.y - medoid.y
        val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
        MoveTo(medoid.x + dx / d * Combat.packLeashHoldTiles * 32.0, medoid.y + dy / d * Combat.packLeashHoldTiles * 32.0)
      } else {
        // Receding rear slot: eight tiles behind the live centroid.
        MoveTo(cx - 256.0, me.y)
      }
    }
  }

  private def run(leashEnabled: Boolean): (Int, Int, Double) = {
    val ys = Seq(-160.0, -80.0, 0.0, 80.0, 160.0)
    val pack = ys.map(y => new Body(Protoss.Dragoon, 0.0, y, Protoss.Dragoon.maxTotalHealth))
    val lagger = new Body(Protoss.Dragoon, -600.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val laggerPilot = new LaggerPilot(leashEnabled)
    val pilots: Map[Body, Pilot] =
      pack.zip(ys).map { case (b, y) => b -> new PackPilot(y) }.toMap + (lagger -> laggerPilot)
    val world = new World(pack :+ lagger, Seq.empty, pilots, Seq.empty)
    var enteredFrame = -1
    var f = 0
    while (world.frame < 2500) {
      world.step()
      f = world.frame
      if (enteredFrame < 0) {
        val cx = pack.map(_.x).sum / pack.size
        val cy = pack.map(_.y).sum / pack.size
        val medoid = pack.minBy(b => (b.x - cx) * (b.x - cx) + (b.y - cy) * (b.y - cy))
        if (lagger.dist(medoid) <= bandPx) enteredFrame = f
      }
    }
    (enteredFrame, laggerPilot.rallies, lagger.dist(pack(2)))
  }

  // Flank acceptance (review 2026-12-29, the owed scenario):
  // a wide-arc pack marches east; the flank hull sits >6 tiles
  // from the medoid laterally with only epsilon behind-distance
  // from arc geometry. It must NOT rally - it dresses to its
  // flank contact point. The rear lagger in the test below
  // (collinear behind) still must.
  private class FlankPilot(y: Double) extends Pilot {
    var rallies = 0

    override def direct(me: Body, world: World): Directive = {
      val pack = world.ours.view.filter(_.alive).filter(b => b.kind == Protoss.Dragoon && (b ne me)).toSeq
      val cx = pack.map(_.x).sum / pack.size
      val cy = pack.map(_.y).sum / pack.size
      val medoid = pack.minBy(b => (b.x - cx) * (b.x - cx) + (b.y - cy) * (b.y - cy))
      val distTiles = me.dist(medoid) / 32.0
      val axisLen = math.max(1.0, math.abs(contactX - medoid.x))
      val behindTiles = ((medoid.x - me.x) * (contactX - medoid.x)) / axisLen / 32.0
      if (Combat.packLeashApplies(eligible = true, distToMedoidTiles = distTiles - 1.0, behindMedoidTiles = behindTiles)) {
        rallies += 1
        val dx = me.x - medoid.x
        val dy = me.y - medoid.y
        val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
        MoveTo(medoid.x + dx / d * Combat.packLeashHoldTiles * 32.0, medoid.y + dy / d * Combat.packLeashHoldTiles * 32.0)
      } else if (math.abs(me.x - contactX) < 8.0) {
        Hold
      } else {
        MoveTo(contactX, y)
      }
    }
  }

  test("a wide-arc flank hull >6 tiles from the medoid laterally never rallies") {
    val ys = Seq(-300.0, -150.0, 0.0, 150.0, 300.0)
    val pack = ys.map(y => new Body(Protoss.Dragoon, 0.0, y, Protoss.Dragoon.maxTotalHealth))
    val flankPilot = new FlankPilot(-300.0)
    val pilots: Map[Body, Pilot] =
      pack.zip(ys).map { case (b, y) => b -> (if (y == -300.0) flankPilot else new PackPilot(y)) }.toMap
    val world = new World(pack, Seq.empty, pilots, Seq.empty)
    while (world.frame < 1500) world.step()
    val flank = pack.head
    println(s"DIAG flank rallies=${flankPilot.rallies} flankX=${flank.x.toInt} flankY=${flank.y.toInt}")
    assert(flankPilot.rallies == 0, s"the flank hull rallied ${flankPilot.rallies} times - PackLeash collapses wide arcs")
    assert(math.abs(flank.x - contactX) < 16.0, "the flank hull never dressed to its contact point")
  }

  test("a lagger chasing the receding rear slot never joins; the pack leash rallies it in") {
    val (treatedEntered, treatedRallies, treatedFinalDist) = run(leashEnabled = true)
    val (controlEntered, controlRallies, controlFinalDist) = run(leashEnabled = false)
    println(s"DIAG treated enteredF=$treatedEntered rallies=$treatedRallies finalDistToMedoid=${treatedFinalDist.toInt}px " +
      s"control enteredF=$controlEntered rallies=$controlRallies finalDistToMedoid=${controlFinalDist.toInt}px")
    assert(treatedRallies >= 5, s"the pack leash fired only $treatedRallies times - the scenario does not exercise it")
    assert(controlRallies == 0, "the control rallied - the scenario does not discriminate")
    assert(treatedEntered >= 0, "the rallied lagger never entered the six-tile medoid band")
    assert(controlEntered == -1 || treatedEntered < controlEntered,
      s"treated lagger entered at f$treatedEntered, no earlier than the slot-chasing control at f$controlEntered")
  }
}
