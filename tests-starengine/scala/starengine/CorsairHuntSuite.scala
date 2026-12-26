package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Corsair.BeCorsair
import ProxyBwapi.Races.{Protoss, Zerg}
import Utilities.Latch
import org.scalatest.funsuite.AnyFunSuite

/**
 * Corsair hunts (owner spec 2026-12-23, adapted from the f/dropped
 * CorsairHuntSuite to this tree's kernels): a fresh Corsair must
 * close on the nearest known Overlord and kill it - harmless eyes
 * never trigger the flee, while real guns (Hydralisks) are not
 * flown inside their reach. The pilot mirrors the production
 * order stripped to the raid: BeCorsair flee claims first
 * (shipped fleeApplies/fleeFocus kernels), then the overlord
 * dance latch, then the hunt pick (known Overlords clear of
 * spore cover - BeCorsair.sporeClear - the SquadAcePilots intent
 * leg's pick shape). Body.dist is center-based in the engine, so
 * kernel tile inputs are center tiles (production reads edge
 * tiles; the scenarios keep margins wide enough that the
 * approximation cannot flip a verdict).
 */
class CorsairHuntSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Hunt.name) }

  /** Production order mirror: flee -> dance -> hunt chase. */
  private class CorsairPilot extends Pilot {
    var flees = 0
    private val dancing = new Latch
    private var lastShotFrame = -100000

    override def direct(me: Body, world: World): Directive = {
      if (me.cooldownLeft > 0) lastShotFrame = world.frame
      val threats = world.foes.view.filter(f => f.alive && f.kind.canAttack(me.kind)).toSeq
      val nearestThreatTiles = threats.map(me.dist).reduceOption(_ min _).getOrElse(Double.PositiveInfinity) / 32.0
      // Shipped trigger shape (review fix: this pilot called
      // fleeApplies(healthFraction, nearestThreatTiles) - arguments
      // swapped vs the shipped (nearestThreatTiles, triggerTiles)
      // signature, so the scenario never exercised the trigger):
      // worst answering gun's reach + wound-scaled margin, latched.
      val worstRangeTiles = threats.map(f => f.rangeAgainst(me) / 32.0).reduceOption(_ max _).getOrElse(0.0)
      val triggerTiles = BeCorsair.fleeTriggerTiles(worstRangeTiles, me.lossFraction * 10.0)
      BeCorsair.fleeFocus(Pixel(me.x.toInt, me.y.toInt), threats.map(f => Pixel(f.x.toInt, f.y.toInt))).foreach(focus => {
        if (BeCorsair.fleeLatched(me.hashCode, nearestThreatTiles, triggerTiles)) {
          flees += 1
          val dx = me.x - focus.x
          val dy = me.y - focus.y
          val dist = math.sqrt(dx * dx + dy * dy)
          if (dist > 0) return MoveTo(me.x + dx / dist * 320.0, me.y + dy / dist * 320.0)
        }
      })

      huntPick(me, world).foreach { prey =>
        // Dance: cooling duel against a spore-covered overlord holds the ring.
        if (prey.kind == Zerg.Overlord) {
          val distTiles = me.dist(prey) / 32.0
          val sporeCover = world.foes.exists(e =>
            e.alive && e.kind.isStaticDefense && e.canHit(me) && e.dist(prey) <= BeCorsair.sporeCoverTiles * 32.0)
          val duelingNow = BeCorsair.dueling(me.cooldownLeft, world.frame - lastShotFrame)
          val dance = dancing(me.hashCode,
            fires    = duelingNow && BeCorsair.shouldDance(me.cooldownLeft, distTiles, me.lossFraction, sporeCover),
            releases = me.cooldownLeft == 0 || ! duelingNow)
          if (dance) {
            val minTiles = 3.0 + me.lossFraction * 2.0
            if (distTiles < minTiles) {
              val dx = me.x - prey.x
              val dy = me.y - prey.y
              val dist = math.sqrt(dx * dx + dy * dy)
              if (dist > 0) {
                val destX = me.x + dx / dist * (minTiles - distTiles) * 32.0
                val destY = me.y + dy / dist * (minTiles - distTiles) * 32.0

                return MoveTo(destX, destY)
              }

            }

            return Hold
          }
        }

        return Chase(prey)
      }

      Hold
    }

    /** Hunt pick mirror: known Mutalisks (hull > 42) first, else known spore-clear Overlords on cold hulls. */
    private def huntPick(me: Body, world: World): Option[Body] = {
      val known = world.knownFoes
      val mutas = known.filter(m => m.alive && m.kind == Zerg.Mutalisk)
      if (me.hp > 42 && mutas.nonEmpty) return Some(mutas.minBy(me.dist))

      if (world.frame - math.max(me.lastDamageFrame, 0) <= 3 * 24 && me.lastDamageFrame >= 0) return None

      val overlords = known.filter(o => o.alive && o.kind == Zerg.Overlord && {
        val spores = world.foes.view.filter(e => e.alive && e.kind == Zerg.SporeColony)
        val nearest = spores.map(_.dist(o)).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
        BeCorsair.sporeClear(nearest / 32.0)
      })
      overlords.reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
    }
  }

  private def seeded(b: Body): Body = { b.seenByOpponent = true; b }

  test("corsairs close harmless overlords instead of turning away") {
    val corsairs = Seq(
      new Body(Protoss.Corsair, 0.0, 500.0, Protoss.Corsair.maxTotalHealth),
      new Body(Protoss.Corsair, 80.0, 500.0, Protoss.Corsair.maxTotalHealth))
    val overlords = Seq(
      seeded(new Body(Zerg.Overlord, 0.0, 100.0, Zerg.Overlord.maxTotalHealth)),
      seeded(new Body(Zerg.Overlord, 120.0, 80.0, Zerg.Overlord.maxTotalHealth)),
      seeded(new Body(Zerg.Overlord, -120.0, 80.0, Zerg.Overlord.maxTotalHealth)))
    val pilotsByCorsair = corsairs.map(c => c -> new CorsairPilot).toMap
    val pilot = pilotsByCorsair.values.head
    val pilots: Map[Body, Pilot] = pilotsByCorsair ++ overlords.map(_ -> new Pilots.Hold).toMap
    val world = new World(corsairs, overlords, pilots, Seq.empty)

    println(s"DIAG corsair speed=${corsairs.head.speed} range=${corsairs.head.rangeAgainst(overlords.head)} " +
      s"dmg=${corsairs.head.damageAgainst(overlords.head)} overlord hp=${Zerg.Overlord.maxTotalHealth}")
    while (world.frame < 4000 && overlords.exists(_.alive) && corsairs.exists(_.alive)) world.step()

    val flees = pilotsByCorsair.values.map(_.flees).sum
    println(s"DIAG overlordsLeft=${overlords.count(_.alive)} fled=$flees frames=${world.frame}")
    assert(overlords.forall(! _.alive), "corsairs never finished the known overlords")
    assert(corsairs.forall(_.alive), "corsairs died to harmless eyes")
    assert(flees == 0, "flee fired with nothing that can hit back")
  }

  test("corsairs kill overlords beside hydralisks without flying into their reach") {
    val corsairs = Seq(new Body(Protoss.Corsair, 0.0, 500.0, Protoss.Corsair.maxTotalHealth))
    val overlords = Seq(
      seeded(new Body(Zerg.Overlord, 0.0, 100.0, Zerg.Overlord.maxTotalHealth)),
      seeded(new Body(Zerg.Overlord, 120.0, 80.0, Zerg.Overlord.maxTotalHealth)))
    val hydras = Seq(
      new Body(Zerg.Hydralisk, 400.0, 100.0, Zerg.Hydralisk.maxTotalHealth),
      new Body(Zerg.Hydralisk, 460.0, 100.0, Zerg.Hydralisk.maxTotalHealth),
      new Body(Zerg.Hydralisk, 520.0, 100.0, Zerg.Hydralisk.maxTotalHealth))
    val pilot = new CorsairPilot
    val foes = overlords ++ hydras
    val pilots: Map[Body, Pilot] = Map(corsairs.head -> pilot) ++ foes.map(_ -> new Pilots.Hold).toMap
    val world = new World(corsairs, foes, pilots, Seq.empty)

    val hydraRange = hydras.head.rangeAgainst(corsairs.head)
    var minDist = Double.PositiveInfinity
    while (world.frame < 4000 && overlords.exists(_.alive) && corsairs.exists(_.alive)) {
      world.step()
      corsairs.foreach(c => hydras.foreach(h => if (h.alive) minDist = math.min(minDist, c.dist(h))))
    }

    println(s"DIAG hydra range=$hydraRange minDist=${minDist.toInt}px overlordsLeft=${overlords.count(_.alive)} fled=${pilot.flees}")
    assert(overlords.forall(! _.alive), "covered overlords survived")
    assert(corsairs.forall(_.alive), "hydras caught a corsair")
    assert(minDist > hydraRange, "corsairs flew inside hydra reach")
  }
}
