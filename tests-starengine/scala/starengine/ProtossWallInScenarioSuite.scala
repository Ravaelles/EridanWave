package starengine

import Micro.Targeting.ProtossWallIn
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Protoss wall-in, in the engine: dragoons meet Protoss masonry with an
 * enemy warrior behind it. The pilot mirrors the shipped check order -
 * outgunned stands the mission down (retreat owns the frame, the duel
 * kites), a hittable warrior in range outranks the masonry, otherwise
 * the nearest wall piece in reach gets chewed. Engine approximations,
 * all documented: the mission is always on (no choke geometry, the
 * scenario IS the wall); local skim reads whole-side pooled HP instead
 * of subjectiveValue (the scenario fits the twelve-tile push band, so
 * the whole side is the locality); hulls are fresh (the wound band is
 * pinned in the unit suite, this suite pins the two new kernels -
 * units-first and no-grind-without-edge).
 */
class ProtossWallInScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Wall.name + StarEngineTags.Dragoon.name + StarEngineTags.PvP.name) }

  /**
   * Wall pilot, production order: the shipped check, thin engine seam.
   * Outgunned flees (the mission stands down for the retreat instead
   * of planting into a losing grind); a hittable warrior in range is
   * chased before any masonry; otherwise the nearest wall piece inside
   * nine tiles is chewed. Maxed/banked brute force is scenario-fixed
   * off (small wallets, small lines). Picks are recorded: designation
   * is the doctrine, damage is its echo (a kill-frame overkill volley
   * still spends on the nearest hittable - the gun, not the pick).
   */
  private class WallPilot extends Pilot {
    val picks = new scala.collection.mutable.ArrayBuffer[String]()

    override def direct(me: Body, world: World): Directive = {
      val us = world.ours.filter(_.alive).map(_.maxHp).sum
      val foe = world.foes.filter(f => f.alive && f.kind.isWarrior).map(_.maxHp).sum
      if (ProtossWallIn.outgunned(us, foe)) {
        picks += "flee"

        return new Pilots.Flee(w => w.foes).direct(me, world)
      }

      world.foes.filter(f =>
        f.alive && f.kind.isWarrior && me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
        .sortBy(me.dist).headOption match {
          case Some(warrior) =>
            picks += "warrior"

            Chase(warrior)
          case None =>
            world.foes.filter(f =>
              f.alive && f.kind.isBuilding && me.dist(f) <= ProtossWallIn.maxEngageTiles * 32.0)
              .sortBy(me.dist).headOption match {
                case Some(piece) =>
                  picks += "piece"

                  Chase(piece)
                case None =>
                  picks += "hold"

                  Hold
              }
        }
    }
  }

  private def dragoon(x: Double, y: Double): Body =
    new Body(Protoss.Dragoon, x, y, Protoss.Dragoon.maxTotalHealth)

  test("a hittable warrior outranks the masonry") {
    // Owner order: contact answers first - the line designates the
    // nearest warrior in range instead of chewing past it. The guard
    // must die with the wall untouched; the chew resumes after.
    val ours = Seq(dragoon(130.0, 500.0), dragoon(160.0, 500.0))
    val pylon = new Body(Protoss.Pylon, 210.0, 480.0, Protoss.Pylon.maxTotalHealth)
    val gateway = new Body(Protoss.Gateway, 270.0, 520.0, Protoss.Gateway.maxTotalHealth)
    val guard = dragoon(250.0, 500.0)
    val wallPilots = ours.map(_ => new WallPilot)
    val pilots: Map[Body, Pilot] = Map(
      ours(0) -> wallPilots(0),
      ours(1) -> wallPilots(1),
      pylon -> new Pilots.Hold,
      gateway -> new Pilots.Hold,
      guard -> new Pilots.ZombieAttack(w => w.ours, (250.0, 500.0)))
    val world = new World(ours, Seq(pylon, gateway, guard), pilots, Seq.empty)

    while (world.frame < 8000 && guard.alive && ours.exists(_.alive)) {
      world.step()
    }

    println(s"DIAG units-first frames=${world.frame} guard=${guard.hp.toInt} pylon=${pylon.hp.toInt} gateway=${gateway.hp.toInt}")
    assert( ! guard.alive, "the line chewed past the guard instead of answering contact")
    assert(wallPilots.forall(_.picks.forall(_ == "warrior")), "masonry was designated while a warrior stood in range - contact owns the pick")
    assert( ! wallPilots.exists(_.picks.contains("piece")), "the chew owned a frame before contact cleared")

    while (world.frame < 16000 && pylon.alive && ours.exists(_.alive)) {
      world.step()
    }

    println(s"DIAG chew-resumes frames=${world.frame} pylon=${pylon.hp.toInt}")
    assert( ! pylon.alive, "the line never chewed the wall after contact cleared")
  }

  test("without a local edge the mission stands down") {
    // Owner order: one gun into two plus masonry is a donation - the
    // mission stands the frame down and the retreat owns it outright.
    // The wall must stay untouched and the hull alive: fleeing keeps
    // the 400-pixel head start at equal speed forever.
    val lone = dragoon(0.0, 500.0)
    val pylon = new Body(Protoss.Pylon, 200.0, 500.0, Protoss.Pylon.maxTotalHealth)
    val gateway = new Body(Protoss.Gateway, 260.0, 500.0, Protoss.Gateway.maxTotalHealth)
    val guards = Seq(dragoon(400.0, 500.0), dragoon(440.0, 500.0))
    val lonePilot = new WallPilot
    val pilots: Map[Body, Pilot] = Map(lone -> lonePilot) ++
      Seq(pylon, gateway).map(_ -> new Pilots.Hold) ++
      guards.map(_ -> new Pilots.ZombieAttack(w => w.ours, (0.0, 500.0)))
    val world = new World(Seq(lone), Seq(pylon, gateway) ++ guards, pilots.toMap, Seq.empty)

    while (world.frame < 2000 && lone.alive) {
      world.step()
    }

    println(s"DIAG outgunned frames=${world.frame} lone=${lone.hp.toInt} pylon=${pylon.hp.toInt} gateway=${gateway.hp.toInt}")
    assert(lone.alive, "the hull planted into a losing grind instead of standing down")
    assert(lonePilot.picks.forall(_ == "flee"), "the mission owned a frame without a local edge - retreat owns them all")
    assert(pylon.hp == pylon.maxHp, "the mission chewed without a local edge")
    assert(gateway.hp == gateway.maxHp, "the mission chewed without a local edge")
  }

  test("with the edge the wall gets chewed") {
    // Three fresh guns over unguarded masonry: nobody to answer, edge
    // everywhere - the nearest piece dies and the line lives.
    val ours = Seq(dragoon(100.0, 500.0), dragoon(140.0, 500.0), dragoon(180.0, 500.0))
    val pylon = new Body(Protoss.Pylon, 220.0, 500.0, Protoss.Pylon.maxTotalHealth)
    val gateway = new Body(Protoss.Gateway, 280.0, 500.0, Protoss.Gateway.maxTotalHealth)
    val forge = new Body(Protoss.Forge, 340.0, 500.0, Protoss.Forge.maxTotalHealth)
    val pilots: Map[Body, Pilot] = ours.map(_ -> new WallPilot).toMap ++
      Seq(pylon, gateway, forge).map(_ -> new Pilots.Hold)
    val world = new World(ours, Seq(pylon, gateway, forge), pilots.toMap, Seq.empty)

    while (world.frame < 8000 && pylon.alive && ours.exists(_.alive)) {
      world.step()
    }

    println(s"DIAG edge-chew frames=${world.frame} pylon=${pylon.hp.toInt} ours=${ours.map(_.hp.toInt).mkString(",")}")
    assert( ! pylon.alive, "the line never chewed the nearest wall piece with nobody to answer")
    assert(ours.forall(_.alive), "the line donated hulls chewing unguarded masonry")
  }
}
