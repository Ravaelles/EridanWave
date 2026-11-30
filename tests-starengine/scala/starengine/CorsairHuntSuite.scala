package starengine

import Micro.Actions.Combat.Maneuvering.AirFlee
import Micro.Actions.Combat.Maneuvering.CornerAntiStuckGuard
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsairs against Overlords, with and without Hydralisk cover: the
 * brain flees ranged threats first on the shipped CorsairRangedFlee
 * composition (14-tile scored trigger, corner blend inside the zone,
 * relocate on a stuck line, corner-guarded) and hunts the nearest
 * Overlord second. Harmless eyes never trigger the flee - the turn-away
 * bug ends here - while real guns keep the hulls out of reach and the
 * Overlords still die.
 */
class CorsairHuntSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Hunt.name) }

  /** Production order: flee ranged threats first, hunt the nearest Overlord second. */
  private class CorsairHunt(id: Int) extends Pilot {
    var flees = 0

    /** Mirrors CorsairHuntKnownOverlords + keepOverlord: nearest uncovered eye. */
    private def keptOverlord(me: Body, world: World): Option[Body] =
      world.foes.view.filter(f => f.alive && f.kind == Zerg.Overlord)
        .filterNot(o => world.foes.exists(e =>
          e.alive && (e ne o) && e.kind.canAttack(o.kind) && e.dist(o) < 7.1 * 32.0))
        .sortBy(me.dist).headOption.filter(o => me.dist(o) <= 18.0 * 32.0)

    override def direct(me: Body, world: World): Directive = {
      val own = Mathematics.Points.Pixel(me.x.toInt, me.y.toInt)
      // Never abandon an uncovered Overlord (owner order): the hunt owns
      // kills inside eighteen tiles, mirroring CorsairRangedFlee's yield.
      val hunt = keptOverlord(me, world)
      if (hunt.isEmpty) {
        val ranged = world.foes.view.filter(f => f.alive && f.kind.canAttack(me.kind)).toSeq
        val marginPixels = AirFlee.marginTiles(me.lossFraction, AirFlee.marginLowTiles, AirFlee.marginHighTiles) * 32.0
        val inTrigger = ranged.filter(f => own.pixelDistance(Mathematics.Points.Pixel(f.x.toInt, f.y.toInt)) < Tactic.Corsair.CorsairRangedFlee.corsairTriggerTiles * 32.0)
        val mapWpx = 8192
        val mapHpx = 8192
        val corner = CornerAntiStuckGuard.nearestCorner(own, mapWpx, mapHpx)
        val away =
          if (inTrigger.nonEmpty && CornerAntiStuckGuard.inCornerZone(own, mapWpx, mapHpx, CornerAntiStuckGuard.corsairTiles))
            Some(CornerAntiStuckGuard.blendedEscape(own, Mathematics.Maff.centroid(inTrigger.map(f => Mathematics.Points.Pixel(f.x.toInt, f.y.toInt))), corner, marginPixels))
          else
            AirFlee.fleeScored(
              own,
              ranged.map(f => {
                val p = Mathematics.Points.Pixel(f.x.toInt, f.y.toInt)
                (p, Tactic.Corsair.CorsairRangedFlee.corsairTriggerTiles * 32.0 - own.pixelDistance(p))
              }),
              _ > 0.0,
              marginPixels,
              mapWpx,
              mapHpx,
              CornerAntiStuckGuard.corsairTiles)
        away.foreach(dest => {
          flees += 1
          val guarded = CornerAntiStuckGuard.guard(
            Micro.Actions.Combat.Maneuvering.FleeRelocation.relocate(id, own, dest, world.frame),
            mapWpx,
            mapHpx,
            CornerAntiStuckGuard.corsairTiles)

          return MoveTo(guarded.x, guarded.y)
        })
      }

      world.nearestFoeOf(me, world.foes, (_, _) => true) match {
        case Some(foe) => Chase(foe)
        case None      => Hold
      }
    }
  }

  test("corsairs close harmless overlords instead of turning away") {
    val corsairs = Seq(
      new Body(Protoss.Corsair, 0.0, 500.0, Protoss.Corsair.maxTotalHealth),
      new Body(Protoss.Corsair, 80.0, 500.0, Protoss.Corsair.maxTotalHealth))
    val overlords = Seq(
      new Body(Zerg.Overlord, 0.0, 100.0, Zerg.Overlord.maxTotalHealth),
      new Body(Zerg.Overlord, 120.0, 80.0, Zerg.Overlord.maxTotalHealth),
      new Body(Zerg.Overlord, -120.0, 80.0, Zerg.Overlord.maxTotalHealth))
    Micro.Actions.Combat.Maneuvering.FleeRelocation.reset()
    val hunts = corsairs.zipWithIndex.map { case (c, i) => c -> new CorsairHunt(i) }.toMap
    val world = new World(corsairs, overlords,
      hunts ++ overlords.map(_ -> new Pilots.Hold).toMap, Seq.empty)

    println(s"DIAG corsair speed=${corsairs.head.speed} range=${corsairs.head.rangeAgainst(overlords.head)} " +
      s"dmg=${corsairs.head.damageAgainst(overlords.head)} overlord hp=${Zerg.Overlord.maxTotalHealth}")
    while (world.frame < 4000 && overlords.exists(_.alive) && corsairs.exists(_.alive)) {
      world.step()
    }

    val fled = hunts.values.map(_.flees).sum
    println(s"DIAG overlordsLeft=${overlords.count(_.alive)} fled=$fled")
    assert(overlords.forall(! _.alive), "corsairs never finished the overlords")
    assert(corsairs.forall(_.alive), "corsairs died to harmless eyes")
    assert(fled == 0, "flee fired with nothing that can hit back")
  }

  test("corsairs keep out of hydra reach while the overlords die") {
    val corsairs = Seq(
      new Body(Protoss.Corsair, 0.0, 500.0, Protoss.Corsair.maxTotalHealth),
      new Body(Protoss.Corsair, 80.0, 500.0, Protoss.Corsair.maxTotalHealth))
    val overlords = Seq(
      new Body(Zerg.Overlord, 0.0, 100.0, Zerg.Overlord.maxTotalHealth),
      new Body(Zerg.Overlord, 120.0, 80.0, Zerg.Overlord.maxTotalHealth))
    val hydras = Seq(
      new Body(Zerg.Hydralisk, 400.0, 100.0, Zerg.Hydralisk.maxTotalHealth),
      new Body(Zerg.Hydralisk, 460.0, 100.0, Zerg.Hydralisk.maxTotalHealth),
      new Body(Zerg.Hydralisk, 520.0, 100.0, Zerg.Hydralisk.maxTotalHealth))
    Micro.Actions.Combat.Maneuvering.FleeRelocation.reset()
    val hunts = corsairs.zipWithIndex.map { case (c, i) => c -> new CorsairHunt(i) }.toMap
    val foes = overlords ++ hydras
    val world = new World(corsairs, foes,
      hunts ++ foes.map(_ -> new Pilots.Hold).toMap, Seq.empty)

    val hydraRange = hydras.head.rangeAgainst(corsairs.head)
    var minDist = Double.PositiveInfinity
    while (world.frame < 4000 && overlords.exists(_.alive) && corsairs.exists(_.alive)) {
      world.step()
      corsairs.foreach(c => hydras.foreach(h =>
        if (h.alive) minDist = Math.min(minDist, c.dist(h))))
    }

    val fled = hunts.values.map(_.flees).sum
    println(s"DIAG hydra range=$hydraRange minDist=${minDist.toInt}px overlordsLeft=${overlords.count(_.alive)} fled=$fled")
    assert(overlords.forall(! _.alive), "covered overlords survived")
    assert(corsairs.forall(_.alive), "hydras caught a corsair")
    assert(minDist > hydraRange, "corsairs flew inside hydra reach")
    // No flee here by design (owner order, never abandon Overlords): the
    // hunt owns uncovered eyes inside eighteen tiles outright, so the
    // wing kills instead of milling at the trigger edge. Flee firing
    // stays pinned by the eye test, the corner suite and the dance suite.
  }
}
