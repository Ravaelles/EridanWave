package starengine

import Mathematics.Points.Pixel
import Micro.Formation.FormationStandard
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import org.scalatest.funsuite.AnyFunSuite

/**
 * Formation arc dress check (owner order 2026-12-27): settled
 * units must stand in a crescent - every hull within +-5% of the
 * median distance to the face (the arc center the shipped
 * generator radiates from) - not in a snake (a column whose
 * distances run away along the march direction). The pilot
 * mirrors FormationStandard.arcSlots faithfully (same radius
 * increment, angle step, halt band and rect-overlap placement
 * rule over class dimensions) on open ground, so the measured
 * spread is the shipped generator's own geometry, then lets the
 * bodies actually walk to their slots and dress.
 */
class FormationArcSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name) }

  private case class Placed(kind: UnitClass, pixel: Pixel)

  /** Rect-overlap mirror of GridFormationSlots.tryPlace (open field:
    * global check instead of the 3x3 tile neighborhood). */
  private def rectFree(placed: Seq[Placed], kind: UnitClass, p: Pixel): Boolean = {
    val x0 = p.x - kind.dimensionLeft - 2
    val x1 = p.x + kind.dimensionRightExclusive + 2
    val y0 = p.y - kind.dimensionUp - 2
    val y1 = p.y + kind.dimensionDownExclusive + 2
    !placed.exists { case Placed(u, q) =>
      x0 < q.x + u.dimensionRightExclusive && x1 > q.x - u.dimensionLeft &&
        y0 < q.y + u.dimensionDownExclusive && y1 > q.y - u.dimensionUp
    }
  }

  /** Faithful arcSlots mirror (FormationStandard.arcSlots): rows of
    * radiusIncrement 4px, angular step radiusIncrement/radius,
    * alternating sides from rowSlot 0, halt past +-90 degrees,
    * classes in ascending formation-range order. */
  private def mirrorArcSlots(apex: Pixel, face: Pixel, classes: Seq[UnitClass]): Seq[Pixel] = {
    val radiusIncrement = 4.0
    var radius = 32.0 + apex.pixelDistance(face) - radiusIncrement
    var angleIncrement = 0.0
    var rowSlot = -1
    val angleCenter = face.radiansToSlow(apex)
    def nextRow(): Unit = {
      radius += radiusIncrement
      angleIncrement = radiusIncrement / radius
      rowSlot = -1
    }
    nextRow()
    val placed = scala.collection.mutable.ArrayBuffer.empty[Placed]
    val ordered = classes.groupBy(_.baseClass).toVector
      .map { case (cls, bodies) => (cls, bodies.size) }
      .sortBy { case (cls, _) => cls.pixelRangeGround }
    var evaluated = 0
    ordered.foreach { case (cls, count) =>
      var j = 0
      while (j < count) {
        var proceed = true
        while (proceed) {
          evaluated += 1
          if (evaluated > 10000) proceed = false
          else {
            rowSlot += 1
            val s = if (rowSlot % 2 == 0) 1 else -1
            val m = s * (rowSlot / 2)
            val angleDelta = angleIncrement * m
            if (angleDelta > Mathematics.Maff.halfPi) {
              nextRow()
            } else {
              val p = face.radiateRadians(angleCenter + angleDelta, radius)
              if (rectFree(placed.toSeq, cls, p)) {
                placed += Placed(cls, p)
                proceed = false
              }
            }
          }
        }
        j += 1
      }
    }
    placed.map(_.pixel).toSeq
  }

  private class SlotPilot(slot: Pixel) extends Pilot {
    override def direct(me: Body, world: World): Directive = MoveTo(slot.x.toDouble, slot.y.toDouble)
  }

  test("settled units stand within five percent of the median face distance (the arc center)", StarEngineTags.Dragoon, StarEngineTags.Zealot) {
    // Pack at origin, enemy mass 900px east: apex per the shipped
    // kernel (enemy mean at the pack's current gap minus a tile).
    val enemyMean = Pixel(900, 0)
    val packCentroid = Pixel(150, 0)
    val gapPx = packCentroid.pixelDistance(enemyMean)
    val apex = FormationStandard.apexPointAtRadius(enemyMean, packCentroid, math.max(gapPx - 32.0, 96.0))
    val face = enemyMean

    val zealots = (0 until 24).map(i =>
      new Body(Protoss.Zealot, (i % 8) * 40.0 - 140.0, (i / 8) * 40.0 - 40.0, Protoss.Zealot.maxTotalHealth))
    val dragoons = (0 until 8).map(i =>
      new Body(Protoss.Dragoon, (i % 8) * 40.0 - 140.0, 80.0 + (i / 8) * 40.0, Protoss.Dragoon.maxTotalHealth))
    val units = zealots ++ dragoons
    val slots = mirrorArcSlots(apex, face, units.map(_.kind))
    assert(slots.size == units.size, s"mirror generated ${slots.size} slots for ${units.size} units")
    val slotOf: Map[Body, Pixel] = units.zip(slots).toMap

    val pilots: Map[Body, Pilot] = units.map(u => u -> new SlotPilot(slotOf(u))).toMap
    val world = new World(units, Seq.empty, pilots, Seq.empty)
    var i = 0
    while (i < 3000) {
      world.step()
      i += 1
    }

    val arrived = units.count(u => u.dist(new Body(Protoss.Zealot, slotOf(u).x.toDouble, slotOf(u).y.toDouble, 1.0)) <= 48.0)
    // The shipped arc is centered on FACE (the enemy mean): slots
    // radiate from face at the apex radius, so the crescent
    // invariant is constant distance to FACE. Apex distances vary
    // by chord geometry by design - printed for the record.
    val faceDists = units.map(u => math.hypot(u.x - face.x, u.y - face.y)).sorted
    val apexDists = units.map(u => math.hypot(u.x - apex.x, u.y - apex.y)).sorted
    val median = faceDists(faceDists.size / 2)
    val minD = faceDists.head
    val maxD = faceDists.last
    println(s"DIAG arc apex=$apex face=$face arrived=$arrived/${units.size} " +
      s"faceDist min=${minD.toInt} median=${median.toInt} max=${maxD.toInt} spreadPct=${(maxD - minD) / median * 100.0}%% " +
      s"apexDist min=${apexDists.head.toInt} max=${apexDists.last.toInt}")
    assert(arrived == units.size, s"only $arrived/${units.size} hulls dressed onto their slots")
    assert(maxD <= median * 1.05 && minD >= median * 0.95,
      f"settled formation is not a crescent: face distances $minD-$maxD around median $median (allowed +-5%%)")
  }
}
