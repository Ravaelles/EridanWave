package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Corsair.{CorsairHuntKnownOverlords, CorsairScoutExpansions}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable

/**
 * Corsair scouting under fog of war (owner order): the engine
 * now tracks who has seen whom - sticky sighting memory stamped
 * from real sight ranges every step, read through knownFoes /
 * visibleFoes. Setup: our scout probe sits at the enemy main,
 * so the main's Overlord is KNOWN and spore-covered; one
 * expansion is defended, one is empty but for an Overlord
 * nobody has ever seen. The scout pilot mirrors the shipped
 * chain on knowledge reads only: spore-clear known Overlord
 * hunts, otherwise the kernel pick over bases stamped by real
 * sightings. The control hunts the known covered Overlord
 * like the old chain and never finds the expansion.
 */
class CorsairScoutFogScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Scout.name) }

  private class ScoutPilot(
      bases: Seq[(Double, Double)],
      mainHeart: (Double, Double)) extends Pilot {

    private val lastScouted = mutable.Map.empty[Int, Int]
    private var chosen: Option[Int] = None
    private var chosenFrame: Int = -100000

    override def direct(me: Body, world: World): Directive = {
      bases.zipWithIndex.foreach { case ((x, y), i) =>
        if (world.ours.exists(o => o.alive && math.hypot(o.x - x, o.y - y) <= o.kind.sightPixels.toDouble))
          lastScouted(i) = world.frame
      }
      val knownOverlords = world.knownFoes.filter(_.kind == Zerg.Overlord)
      val knownSpores = world.knownFoes.filter(_.kind == Zerg.SporeColony)
      val attackable = knownOverlords.filter(o =>
        knownSpores.forall(s => CorsairHuntKnownOverlords.sporeClear(s.dist(o) / 32.0)))
      attackable.sortBy(me.dist).headOption match {
        case Some(target) => return Chase(target)
        case None         =>
      }
      val candidates = bases.zipWithIndex.map { case ((x, y), i) =>
        CorsairScoutExpansions.Candidate(
          index = i,
          distToMainTiles = math.hypot(x - mainHeart._1, y - mainHeart._2) / 32.0,
          hasDefense = knownSpores.exists(s =>
            math.hypot(s.x - x, s.y - y) / 32.0 < CorsairScoutExpansions.defenseRingTiles),
          framesSinceScouted = world.frame - lastScouted.getOrElse(i, -100000))
      }
      // Sticky target (owner order): re-pick only after arrival
      // within eight tiles and the ten-second cooldown elapsed.
      val arrived = chosen.exists(i =>
        math.hypot(me.x - bases(i)._1, me.y - bases(i)._2) <= CorsairScoutExpansions.arrivalTiles * 32.0)
      val cooled = world.frame - chosenFrame >= CorsairScoutExpansions.retargetFrames
      if (chosen.isDefined && !(arrived && cooled)) {
        val i = chosen.get

        return MoveTo(bases(i)._1, bases(i)._2)
      }


      CorsairScoutExpansions.pickBase(candidates) match {
        case Some(i) =>
          chosen = Some(i)
          chosenFrame = world.frame
          MoveTo(bases(i)._1, bases(i)._2)
        case None    => Hold
      }
    }
  }

  private class OldHuntPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.knownFoes.filter(_.kind == Zerg.Overlord).sortBy(me.dist).headOption match {
        case Some(target) => Chase(target)
        case None         => Hold
      }
  }

  private def run(scout: Boolean): (Body, Body, Body, Boolean) = {
    val corsair = new Body(Protoss.Corsair, 0.0, 0.0, Protoss.Corsair.maxTotalHealth)
    val scoutProbe = new Body(Protoss.Probe, 1950.0, 0.0, Protoss.Probe.maxTotalHealth)
    scoutProbe.passive = true
    val mainHeart = (2000.0, 0.0)
    val hatch = new Body(Zerg.Hatchery, mainHeart._1, mainHeart._2, Zerg.Hatchery.maxTotalHealth)
    hatch.passive = true
    val mainSpore = new Body(Zerg.SporeColony, 2050.0, 0.0, Zerg.SporeColony.maxTotalHealth)
    mainSpore.passive = true
    val coveredOverlord = new Body(Zerg.Overlord, 2040.0, 50.0, Zerg.Overlord.maxTotalHealth)
    coveredOverlord.passive = true
    val exp2Spore = new Body(Zerg.SporeColony, 950.0, 300.0, Zerg.SporeColony.maxTotalHealth)
    exp2Spore.passive = true
    val hiddenOverlord = new Body(Zerg.Overlord, 650.0, 800.0, Zerg.Overlord.maxTotalHealth)
    hiddenOverlord.passive = true
    val bases = Seq(mainHeart, (600.0, 800.0), (900.0, 300.0))
    val pilot: Pilot = if (scout) new ScoutPilot(bases, mainHeart) else new OldHuntPilot
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      corsair -> pilot,
      scoutProbe -> new Pilots.Hold,
      hatch -> new Pilots.Hold,
      mainSpore -> new Pilots.Hold,
      coveredOverlord -> new Pilots.Hold,
      exp2Spore -> new Pilots.Hold,
      hiddenOverlord -> new Pilots.Hold)
    val world = new World(
      Seq(corsair, scoutProbe),
      Seq(hatch, mainSpore, coveredOverlord, exp2Spore, hiddenOverlord),
      pilots, Seq.empty)
    val initiallyUnseen = ! hiddenOverlord.seenByOpponent
    var f = 0
    while (f < 2500 && hiddenOverlord.alive) { world.step(); f += 1 }
    (corsair, hiddenOverlord, coveredOverlord, initiallyUnseen)
  }

  test("fog first: covered main Overlord known, expansion Overlord unknown until scouted") {
    val (scoutShip, scoutOverlord, scoutCovered, scoutInitiallyUnseen) = run(scout = true)
    val (controlShip, controlOverlord, controlCovered, controlInitiallyUnseen) = run(scout = false)
    println(s"DIAG fog scout corsairAlive=${scoutShip.alive} x=${scoutShip.x.toInt} y=${scoutShip.y.toInt} hiddenHp=${scoutOverlord.hp.toInt} hiddenSeen=${scoutOverlord.seenByOpponent} coveredSeen=${scoutCovered.seenByOpponent}")
    println(s"DIAG fog control corsairAlive=${controlShip.alive} x=${controlShip.x.toInt} y=${controlShip.y.toInt} hiddenHp=${controlOverlord.hp.toInt} hiddenSeen=${controlOverlord.seenByOpponent} coveredSeen=${controlCovered.seenByOpponent}")
    assert(scoutInitiallyUnseen && controlInitiallyUnseen, "the expansion Overlord started seen - the fog model is broken")
    assert(scoutCovered.seenByOpponent && controlCovered.seenByOpponent, "the main Overlord was never sighted by the scout probe")
    assert(scoutOverlord.seenByOpponent, "the scout never sighted the expansion Overlord it was sent to find")
    assert(scoutOverlord.hp < Zerg.Overlord.maxTotalHealth, "the scout found the expansion Overlord but never shot it")
    assert( ! controlOverlord.seenByOpponent, "the old hunt learned of the expansion Overlord without scouting - the scenario does not discriminate")
    assert(controlOverlord.hp == Zerg.Overlord.maxTotalHealth, "the old hunt reached the hidden Overlord - the scenario does not discriminate")
  }
}
