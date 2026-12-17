package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Corsair.{CorsairHuntKnownOverlords, CorsairScoutExpansions}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair expansion scout (owner order, Steamhammer hunt flap):
 * with the only known Overlord hugged by a Spore Colony, the
 * hull hunts nothing and mills - the old chain fell through to
 * the march. The shipped leg now scouts instead: the four
 * enemy bases nearest the enemy main, undefended and unseen
 * ones first, in the hope of an expansion Overlord - and finds
 * one. The pilot mirrors the chain stripped to the raid:
 * spore-clear known Overlord hunts, else the kernel pick over
 * the modeled base list, else hold. The control is the old
 * hunt: nearest known Overlord whatever covers it.
 * Sight and speeds are the real UnitType numbers.
 */
class CorsairScoutScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Scout.name) }

  private class ScoutPilot(
      knownOverlords: Seq[Body],
      knownSpores: Seq[Body],
      bases: Seq[(Double, Double)],
      mainHeart: (Double, Double),
      hiddenOverlord: Body) extends Pilot {

    private var chosen: Option[Int] = None
    private var chosenFrame: Int = -100000
    var switches: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val attackable = knownOverlords.filter(o => o.alive &&
        knownSpores.forall(s => CorsairHuntKnownOverlords.sporeClear(s.dist(o) / 32.0)))
      attackable.sortBy(me.dist).headOption match {
        case Some(target) => return Chase(target)
        case None         =>
      }
      if (me.dist(hiddenOverlord) <= me.kind.sightPixels.toDouble) return Chase(hiddenOverlord)

      val candidates = bases.zipWithIndex.map { case ((x, y), i) =>
        val distToMain = math.hypot(x - mainHeart._1, y - mainHeart._2) / 32.0
        val defended = knownSpores.exists(s => math.hypot(s.x - x, s.y - y) / 32.0 < CorsairScoutExpansions.defenseRingTiles)
        val stale = if (i == 0) 10 else 9999
        CorsairScoutExpansions.Candidate(i, distToMain, defended, stale)
      }
      // Sticky target (owner order): re-pick only after arrival
      // within eight tiles and the ten-second cooldown - mid-flight
      // re-picks paralyzed the hull between bases.
      val arrived = chosen.exists(i =>
        math.hypot(me.x - bases(i)._1, me.y - bases(i)._2) <= CorsairScoutExpansions.arrivalTiles * 32.0)
      val cooled = world.frame - chosenFrame >= CorsairScoutExpansions.retargetFrames
      if (chosen.isDefined && !(arrived && cooled)) {
        val i = chosen.get

        return MoveTo(bases(i)._1, bases(i)._2)
      }


      CorsairScoutExpansions.pickBase(candidates) match {
        case Some(i) =>
          if (chosen.exists(_ != i)) switches += 1
          chosen = Some(i)
          chosenFrame = world.frame
          MoveTo(bases(i)._1, bases(i)._2)
        case None    => Hold
      }
    }
  }

  private class OldHuntPilot(knownOverlords: Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      knownOverlords.filter(_.alive).sortBy(me.dist).headOption match {
        case Some(target) => Chase(target)
        case None         => Hold
      }
  }

  private def run(scout: Boolean): (Body, Body, Body, Int) = {
    val corsair = new Body(Protoss.Corsair, 0.0, 0.0, Protoss.Corsair.maxTotalHealth)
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
    val knownOverlords = Seq(coveredOverlord)
    val knownSpores = Seq(mainSpore, exp2Spore)
    val pilot: Pilot = if (scout) new ScoutPilot(knownOverlords, knownSpores, bases, mainHeart, hiddenOverlord)
      else new OldHuntPilot(knownOverlords)
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      corsair -> pilot,
      hatch -> new Pilots.Hold,
      mainSpore -> new Pilots.Hold,
      coveredOverlord -> new Pilots.Hold,
      exp2Spore -> new Pilots.Hold,
      hiddenOverlord -> new Pilots.Hold)
    val world = new World(
      Seq(corsair),
      Seq(hatch, mainSpore, coveredOverlord, exp2Spore, hiddenOverlord),
      pilots, Seq.empty)
    var f = 0
    while (f < 1500 && hiddenOverlord.alive) { world.step(); f += 1 }
    val switches = pilot match {
      case p: ScoutPilot => p.switches
      case _             => 0
    }
    (corsair, hiddenOverlord, hatch, switches)
  }

  test("with only a spore-covered Overlord known, the Corsair scouts expansions and finds one") {
    val (scoutCorsair, scoutOverlord, _, scoutSwitches) = run(scout = true)
    val (controlCorsair, controlOverlord, _, _) = run(scout = false)
    println(s"DIAG scout corsairAlive=${scoutCorsair.alive} distExpansion=${scoutCorsair.dist(scoutOverlord).toInt} overlordHp=${scoutOverlord.hp.toInt}")
    println(s"DIAG control corsairAlive=${controlCorsair.alive} distExpansion=${controlCorsair.dist(controlOverlord).toInt} overlordHp=${controlOverlord.hp.toInt}")
    assert(scoutOverlord.hp < Zerg.Overlord.maxTotalHealth, "the scout never found or shot the expansion Overlord")
    assert(scoutSwitches == 0, "the scout retargeted mid-flight instead of finishing the base it picked")
    assert(scoutCorsair.dist(scoutOverlord) < 300.0, "the scout never reached the expansion it picked")
    assert(controlOverlord.hp == Zerg.Overlord.maxTotalHealth, "the old hunt reached the hidden Overlord - the scenario does not discriminate")
    assert(controlCorsair.dist(controlOverlord) > 500.0, "the old hunt scouted the expansion anyway - the scenario does not discriminate")
  }
}
