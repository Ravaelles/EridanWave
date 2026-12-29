package starengine

import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Reaver hold vs statics-only opposition (owner order
 * 2026-12-23): a healthy-shield Reaver standing within four
 * tiles of a friendly combat unit, with no enemy ground unit
 * (buildings excluded) within fifteen tiles, does not retreat -
 * it outranges the statics and shells them. The pilot mirrors
 * the FightOrFlee verdict on the shipped reaverHoldApplies
 * kernel (stand and fire vs step-home retreat with potshots);
 * the control is the retreat mirror with the hold disabled.
 * Engine distances are center-based; ground tiles in the kernel
 * read stands in as center tiles on this open field.
 */
class ReaverHoldSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Reaver.name + StarEngineTags.Static.name) }

  private class ReaverPilot(holdEnabled: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val nearestFriendlyCombatTiles = world.ours.view
        .filter(u => u.alive && u.kind.isWarrior && ! u.kind.isWorker && (u ne me))
        .map(u => me.dist(u) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val nearestEnemyGroundTiles = world.foes.view
        .filter(f => f.alive && ! f.kind.isFlyer && ! f.kind.isBuilding)
        .map(f => me.dist(f) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val hold = holdEnabled && me.kind == Protoss.Reaver && FightOrFlee.reaverHoldApplies(
        shieldsHealthy = me.shields >= me.kind.maxShields,
        nearestFriendlyCombatTiles = nearestFriendlyCombatTiles,
        nearestEnemyGroundTiles = nearestEnemyGroundTiles)
      val target = world.foes.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      target match {
        case None => Hold
        case Some(foe) =>
          if (hold) {
            if (me.dist(foe) <= me.rangeAgainst(foe)) Hold else Chase(foe)
          } else if (me.cooldownLeft == 0 && me.dist(foe) <= me.rangeAgainst(foe)) {
            Hold // potshot mirror: fire, then step home next frames
          } else {
            MoveTo(-300.0, me.y)
          }
      }
    }
  }

  private def run(withGroundThreat: Boolean, holdEnabled: Boolean): (Body, Seq[Body], Double) = {
    val reaver = new Body(Protoss.Reaver, 0.0, 0.0, Protoss.Reaver.maxTotalHealth)
    val dragoon = new Body(Protoss.Dragoon, 60.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.passive = true
    val cannons = Seq(
      new Body(Protoss.PhotonCannon, 256.0, 0.0, Protoss.PhotonCannon.maxTotalHealth),
      new Body(Protoss.PhotonCannon, 256.0, 80.0, Protoss.PhotonCannon.maxTotalHealth))
    cannons.foreach(_.passive = true)
    val ling = new Body(Zerg.Zergling, 320.0, 0.0, Zerg.Zergling.maxTotalHealth)
    ling.passive = true
    val foes = if (withGroundThreat) cannons ++ Seq(ling) else cannons
    val world = new World(Seq(reaver, dragoon), foes,
      Map(reaver -> new ReaverPilot(holdEnabled), dragoon -> new Pilots.Hold) ++ foes.map(_ -> new Pilots.Hold).toMap, Seq.empty)
    world.splitShields = true
    var maxWest = 0.0
    while (world.frame < 1200 && cannons.exists(_.alive)) {
      world.step()
      maxWest = math.max(maxWest, 0.0 - reaver.x)
    }
    (reaver, cannons, maxWest)
  }

  test("a supported healthy reaver shells statics instead of retreating") {
    val (reaver, cannons, west) = run(withGroundThreat = false, holdEnabled = true)
    val (_, _, controlWest) = run(withGroundThreat = false, holdEnabled = false)
    println(s"DIAG hold: cannonsAlive=${cannons.count(_.alive)} maxWest=${west.toInt}px reaverHp=${reaver.hp.toInt}")
    println(s"DIAG control: maxWest=${controlWest.toInt}px")
    assert(cannons.forall(! _.alive), "the holding reaver never killed the statics")
    assert(west < 64.0, "the supported reaver retreated from statics anyway")
    assert(controlWest > 192.0, "the retreat control never withdrew - the scenario does not discriminate")
  }

  // Reaver stand (owner order 2026-12-29, BetaStar trace
  // GAME_BFD717E5): a near-whole ready Reaver that nothing is
  // shooting at and no enemy weapon reaches (enemy dragoons at
  // 7 tiles: their 6-tile guns do not reach, our scarabs do),
  // with a friendly warrior one tile behind it, stands and
  // shells even though it IS the foremost hull - the term
  // ReaverReady stands down on. Control is the retreat mirror.
  private class ReaverStandPilot(standEnabled: Boolean) extends Pilot {
    // Pilot latch mirrors the shipped machine: the kernel reads
    // cooldown==0, so the verdict blinks off every shot; Combat's
    // fight latch + holdsGround keep the stand through the
    // cooldown window (the latch releases when an enemy gun
    // actually reaches the hull).
    private var latched: Boolean = false
    override def direct(me: Body, world: World): Directive = {
      val allyTiles = world.ours.view
        .filter(u => u.alive && u.kind.isWarrior && ! u.kind.isWorker && (u ne me))
        .map(u => me.dist(u) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val inRange = world.foes.view.filter(_.alive).exists(f => me.dist(f) <= f.rangeAgainst(me))
      val stand = standEnabled && me.kind == Protoss.Reaver && FightOrFlee.reaverStandApplies(
        isReaver = true,
        shieldWound = (me.kind.maxShields - me.shields).toInt,
        cooldownLeft = me.cooldownLeft,
        hasScarabs = true,
        underAttack = inRange,
        enemyInRange = inRange,
        nearestFriendlyCombatTiles = allyTiles)
      if (stand) latched = true
      if (inRange) latched = false
      val target = world.foes.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      target match {
        case None => Hold
        case Some(foe) =>
          if (stand || (standEnabled && latched)) {
            if (me.dist(foe) <= me.rangeAgainst(foe)) Hold else Chase(foe)
          } else if (me.cooldownLeft == 0 && me.dist(foe) <= me.rangeAgainst(foe)) {
            Hold // potshot mirror: fire, then step home next frames
          } else {
            MoveTo(-300.0, me.y)
          }
      }
    }
  }

  private def runStand(standEnabled: Boolean): (Body, Seq[Body], Double) = {
    val reaver = new Body(Protoss.Reaver, 0.0, 0.0, Protoss.Reaver.maxTotalHealth)
    val dragoon = new Body(Protoss.Dragoon, -32.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.passive = true
    val foes = Seq(
      new Body(Protoss.Dragoon, 224.0, 0.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 224.0, 80.0, Protoss.Dragoon.maxTotalHealth))
    foes.foreach(_.passive = true)
    val world = new World(Seq(reaver, dragoon), foes,
      Map(reaver -> new ReaverStandPilot(standEnabled), dragoon -> new Pilots.Hold) ++ foes.map(_ -> new Pilots.Hold).toMap, Seq.empty)
    world.splitShields = true
    var maxWest = 0.0
    while (world.frame < 3600 && foes.exists(_.alive)) {
      world.step()
      maxWest = math.max(maxWest, 0.0 - reaver.x)
    }
    (reaver, foes, maxWest)
  }

  test("a foremost ready reaver with an ally one tile back and no enemy gun in range stands and shells") {
    val (reaver, foes, west) = runStand(standEnabled = true)
    val (_, _, controlWest) = runStand(standEnabled = false)
    println(s"DIAG stand: foesAlive=${foes.count(_.alive)} maxWest=${west.toInt}px reaverHp=${reaver.hp.toInt}")
    println(s"DIAG stand-control: maxWest=${controlWest.toInt}px")
    assert(foes.forall(! _.alive), "the standing reaver never killed the dragoons")
    assert(west < 64.0, "the foremost reaver retreated anyway")
    assert(controlWest > 192.0, "the retreat control never withdrew - the scenario does not discriminate")
  }

  test("an enemy ground unit inside fifteen tiles releases the hold: the reaver steps home") {
    val (reaver, _, west) = run(withGroundThreat = true, holdEnabled = true)
    println(s"DIAG ground-threat: maxWest=${west.toInt}px reaverAlive=${reaver.alive}")
    assert(west > 192.0, "the reaver held ground with a ground threat inside fifteen tiles")
  }
}
