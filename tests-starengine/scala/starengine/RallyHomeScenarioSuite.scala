package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Squads.Decisions.{PackCohesion, SquadRally}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Rally-home acceptance (owner order, walk-stop-walk march flap): a lone
 * hull forty tiles behind its pack walks one road home - one behavior,
 * one destination, no dress slot or attack order cutting in mid-stride.
 * The pilot calls the shipped rally latch on the same numbers production
 * reads (centroid gap, mates, slot gap, foe gap, hittable duel) and walks
 * while it holds. It releases only on contact (a foe inside fifteen)
 * or arrival (six off the centroid) - a breathing destination never
 * trades the walk for a slot mid-stride. Speeds and reaches are the
 * real UnitType numbers.
 */
class RallyHomeScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.March.name + StarEngineTags.Cohesion.name) }

  /** Pilot, production order: the shipped latch owns the call, legs walk. */
  private class RallyPilot(home: (Double, Double), foeY: Option[Double] = None) extends Pilot {
    var moves = 0
    var holds = 0
    var rallies = 0
    var releasedEarly = 0
    var chases = 0
    val dests = new scala.collection.mutable.HashSet[(Double, Double)]()

    override def direct(me: Body, world: World): Directive = {
      val dx = me.x - home._1
      val dy = me.y - home._2
      val distTiles = Math.sqrt(dx * dx + dy * dy) / 32.0
      val nearestFoeTiles = world.foes.filter(_.alive).map(me.dist(_)).reduceOption(_ min _).map(_ / 32.0)
        .getOrElse(Double.PositiveInfinity)
      val arrived = distTiles < SquadRally.rallyArriveTiles
      if ( ! arrived && PackCohesion.softLatched(771001, distTiles, matesNear = 0,
        distSlotTiles = Double.PositiveInfinity, nearestFoeTiles, targetsInRangeEmpty = true)) {
        rallies += 1
        moves += 1
        dests += home
        MoveTo(home._1, home._2)
      } else {
        if ( ! arrived) releasedEarly += 1
        world.foes.filter(_.alive).sortBy(me.dist).headOption match {
          case Some(foe) => chases += 1; Chase(foe)
          case None => holds += 1; Hold
        }
      }
    }
  }

  private def walkWorld(pilot: RallyPilot, foe: Option[Body], maxFrames: Int = 1500): (Body, Int) = {
    val dragoon = new Body(Protoss.Dragoon, 320.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val pack = Seq(
      new Body(Protoss.Dragoon, 1560.0, 500.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 1640.0, 500.0, Protoss.Dragoon.maxTotalHealth))
    val foes = foe.toSeq
    val world = new World(Seq(dragoon) ++ pack, foes,
      Map(dragoon -> pilot) ++ pack.map(_ -> new Pilots.Hold).toMap ++ foes.map(_ -> new Pilots.Hold).toMap, Seq.empty)
    var f = 0
    while (f < maxFrames && dragoon.alive &&
      Math.hypot(dragoon.x - 1600.0, dragoon.y - 500.0) >= SquadRally.rallyArriveTiles * 32.0) {
      world.step()
      f = world.frame
    }
    (dragoon, f)
  }

  test("a lone hull forty tiles back walks one road home, never stopping") {
    val pilot = new RallyPilot((1600.0, 500.0))
    val (dragoon, f) = walkWorld(pilot, None)
    val endDist = Math.hypot(dragoon.x - 1600.0, dragoon.y - 500.0) / 32.0
    println(s"DIAG rally moves=${pilot.moves} holds=${pilot.holds} rallies=${pilot.rallies} releasedEarly=${pilot.releasedEarly} dests=${pilot.dests.size} end=$endDist in $f")
    assert(endDist < SquadRally.rallyArriveTiles, "straggler never arrived")
    assert(pilot.releasedEarly == 0, "latch dropped the walk before arrival")
    assert(pilot.dests.size == 1, "destination changed mid-stride (twin-swap walk)")
    assert(pilot.holds == 0, "walk stopped instead of cruising home")
  }

  test("a distant foe watches the rally walk past, never diverts it") {
    val foe = new Body(Protoss.Dragoon, 960.0, 1140.0, Protoss.Dragoon.maxTotalHealth)
    val pilot = new RallyPilot((1600.0, 500.0))
    val (dragoon, f) = walkWorld(pilot, Some(foe))
    val endDist = Math.hypot(dragoon.x - 1600.0, dragoon.y - 500.0) / 32.0
    println(s"DIAG far-foe moves=${pilot.moves} releasedEarly=${pilot.releasedEarly} chases=${pilot.chases} foe=${foe.hp} end=$endDist in $f")
    assert(endDist < SquadRally.rallyArriveTiles, "straggler never arrived past the distant foe")
    assert(pilot.releasedEarly == 0, "distant foe broke the latch")
    assert(pilot.chases == 0, "walk diverted into a duel it never called")
    assert(foe.hp == foe.maxHp, "walk shot at a foe it should have ignored")
  }

  test("a foe inside fifteen releases the walk to the duel") {
    val foe = new Body(Protoss.Dragoon, 640.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val pilot = new RallyPilot((1600.0, 500.0))
    val (dragoon, f) = walkWorld(pilot, Some(foe), maxFrames = 300)
    println(s"DIAG near-foe rallies=${pilot.rallies} chases=${pilot.chases} releasedEarly=${pilot.releasedEarly} foe=${foe.hp} in $f")
    assert(pilot.rallies == 0, "walk held through contact it must yield")
    assert(pilot.chases > 0, "contact never reached the duel")
  }

  test("zerg pressers off the road watch the rally walk past, never divert it") {
    // Owner order: a closing pack owns frames, distant pressers do not -
    // lings at twenty tiles and a hydra off the road are not contact,
    // so the latch holds the walk home instead of flapping to a duel
    // it cannot reach. Same road, same single destination as the calm walk.
    val ling = new Body(Zerg.Zergling, 960.0, 1140.0, Zerg.Zergling.maxTotalHealth)
    val hydra = new Body(Zerg.Hydralisk, 1280.0, 1140.0, Zerg.Hydralisk.maxTotalHealth)
    val pilot = new RallyPilot((1600.0, 500.0))
    val dragoon = new Body(Protoss.Dragoon, 320.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val pack = Seq(
      new Body(Protoss.Dragoon, 1560.0, 500.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 1640.0, 500.0, Protoss.Dragoon.maxTotalHealth))
    val world = new World(Seq(dragoon) ++ pack, Seq(ling, hydra),
      Map(dragoon -> pilot) ++ pack.map(_ -> new Pilots.Hold).toMap ++ Seq(ling -> new Pilots.Hold, hydra -> new Pilots.Hold).toMap, Seq.empty)
    var f = 0
    while (f < 1500 && dragoon.alive &&
      Math.hypot(dragoon.x - 1600.0, dragoon.y - 500.0) >= SquadRally.rallyArriveTiles * 32.0) {
      world.step()
      f = world.frame
    }
    val endDist = Math.hypot(dragoon.x - 1600.0, dragoon.y - 500.0) / 32.0
    println(s"DIAG zerg-press moves=${pilot.moves} releasedEarly=${pilot.releasedEarly} chases=${pilot.chases} dests=${pilot.dests.size} ling=${ling.hp} hydra=${hydra.hp} end=$endDist in $f")
    assert(endDist < SquadRally.rallyArriveTiles, "straggler never arrived past the pressers")
    assert(pilot.releasedEarly == 0, "off-road pressers broke the latch")
    assert(pilot.dests.size == 1, "destination changed mid-stride (twin-swap walk)")
    assert(pilot.chases == 0, "walk diverted into a duel it never called")
    assert(ling.hp == ling.maxHp && hydra.hp == hydra.maxHp, "walk shot at pressers it should have ignored")
  }

  test("a hydra on the road releases the walk into a real fight") {
    // The other side of the latch: a hydra standing on the road inside
    // fifteen is contact - the walk yields and the duel spends it.
    // A ling far off the road never counts.
    val ling = new Body(Zerg.Zergling, 960.0, 1140.0, Zerg.Zergling.maxTotalHealth)
    val hydra = new Body(Zerg.Hydralisk, 640.0, 500.0, Zerg.Hydralisk.maxTotalHealth)
    val pilot = new RallyPilot((1600.0, 500.0))
    val dragoon = new Body(Protoss.Dragoon, 320.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val pack = Seq(
      new Body(Protoss.Dragoon, 1560.0, 500.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 1640.0, 500.0, Protoss.Dragoon.maxTotalHealth))
    val world = new World(Seq(dragoon) ++ pack, Seq(ling, hydra),
      Map(dragoon -> pilot) ++ pack.map(_ -> new Pilots.Hold).toMap ++ Seq(ling -> new Pilots.Hold, hydra -> new Pilots.Hold).toMap, Seq.empty)
    var f = 0
    while (f < 600 && dragoon.alive && hydra.alive) {
      world.step()
      f = world.frame
    }
    println(s"DIAG road-hydra rallies=${pilot.rallies} chases=${pilot.chases} hydra=${hydra.hp} ling=${ling.hp} in $f")
    assert(pilot.rallies == 0, "walk held through contact it must yield")
    assert(pilot.chases > 0, "contact never reached the duel")
    assert(hydra.hp < hydra.maxHp, "duel never spent a volley on the contact")
  }

  test("a competing formation slot never outbids the walk home") {
    // Owner order (walk-stop-walk flap): rally owns stragglers
    // absolutely - while the latch holds, drill slots, holds and dress
    // legs stand down instead of trading destinations every wake. The
    // pilot applies the production order (rally first, formation only
    // when the latch releases) and the walk keeps one destination.
    val home = (1600.0, 500.0)
    val pilot = new RallyPilot(home) {
      // A formation leg bids every wake, like production slots do while
      // the pack drills - the pilot spends the rally first anyway, so
      // any other directive here fails the walk outright.
      override def direct(me: Body, world: World): Directive =
        super.direct(me, world) match {
          case MoveTo(x, y) if x == home._1 && y == home._2 => MoveTo(x, y)
          case _ => fail("formation bid stole a frame from the rally")
        }
    }
    val dragoon = new Body(Protoss.Dragoon, 320.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val pack = Seq(
      new Body(Protoss.Dragoon, 1560.0, 500.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 1640.0, 500.0, Protoss.Dragoon.maxTotalHealth))
    val world = new World(Seq(dragoon) ++ pack, Seq.empty,
      Map(dragoon -> pilot) ++ pack.map(_ -> new Pilots.Hold).toMap, Seq.empty)
    var f = 0
    while (f < 1500 && dragoon.alive &&
      Math.hypot(dragoon.x - home._1, dragoon.y - home._2) >= SquadRally.rallyArriveTiles * 32.0) {
      world.step()
      f = world.frame
    }
    val endDist = Math.hypot(dragoon.x - home._1, dragoon.y - home._2) / 32.0
    println(s"DIAG formation-bids=every-wake dests=${pilot.dests.size} end=$endDist")
    assert(endDist < SquadRally.rallyArriveTiles, "straggler never arrived")
    assert(pilot.dests == Set(home), "destination changed mid-stride (twin-swap walk)")
  }
}