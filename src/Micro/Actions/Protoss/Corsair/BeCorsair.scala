package Micro.Actions.Protoss.Corsair

import Lifecycle.With
import Mathematics.{Maff, Separation}
import Mathematics.Points.Pixel
import Micro.Agency.Commander
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import ProxyBwapi.UnitTracking.AliveEnemyTargets
import Utilities.Latch

/**
 * Corsair survival driver (hybrid per STATUS4): the Agent-level
 * claims that must outrank Combat - ranged-threat flee, wing
 * spread, the overlord dance standoff, anti-idle relocation -
 * live here below Combat.tryDodge. Hunting moved to intent legs
 * in SquadAcePilots.run so Combat executes its own Dogfight/
 * Reposition micro on the chosen prey instead of a bypassing
 * attackMove (the slice that shipped before STATUS4 did exactly
 * that wrong thing; F3 in the f/i review caught it).
 */
object BeCorsair {

  /** Flee focus collection radius, in tiles. */
  val fleeFocusTiles: Double = 10.0

  /** Flee focus hull count: the three nearest guns set the run. */
  val fleeFocusFoes: Int = 3

  /** Turn distance by hull state: dying hulls turn at ten tiles,
    * fresh ones skate at three. */
  def fleeTurnTiles(healthFraction: Double): Double =
    if (healthFraction < 0.35) 10.0 else 3.0

  def fleeApplies(healthFraction: Double, nearestThreatTiles: Double): Boolean =
    nearestThreatTiles <= fleeTurnTiles(healthFraction)

  /** Flee focus (pure pixels for the suite): centroid of the
    * three nearest foes inside ten tiles; none in range, no flee. */
  def fleeFocus(ownPixel: Pixel, foePixels: Seq[Pixel]): Option[Pixel] = {
    val near = foePixels
      .filter(p => ownPixel.pixelDistance(p) <= fleeFocusTiles * 32.0)
      .sortBy(p => ownPixel.pixelDistance(p))
      .take(fleeFocusFoes)
    if (near.isEmpty) None else Some(Maff.centroid(near))
  }

  /** Dance cooldown line: at most this many frames left on the gun,
    * the corsair goes for the kill instead of holding standoff. */
  val danceCooldown: Int = 11

  /** Static AA cover radius around an overlord, in center tiles. */
  val sporeCoverTiles: Double = 9.0

  /** Spore clearance for hunting (pure tiles for the suite): an
    * overlord at least this far from the nearest spore is attackable. */
  val sporeClearTiles: Double = 4.0

  def sporeClear(distToNearestSporeTiles: Double): Boolean =
    distToNearestSporeTiles >= sporeClearTiles

  /** Wing spacing, in edge tiles: closer wings turn as one wide target. */
  val spreadMinTiles: Double = 5.0

  /** Deterministic relocate offset (pure ints for the suite):
    * smooth within a six-second bucket, re-rolled across buckets,
    * no cross-game state to reset. */
  def relocateOffset(id: Int, bucket: Int, delta: Int): (Int, Int) = {
    val span = 2 * delta + 1
    val dx = -delta + ((id * 31 + bucket * 17) % span + span) % span
    val dy = -delta + ((id * 57 + bucket * 29) % span + span) % span
    (dx, dy)
  }

  /** Dance predicate (pure flags for the suite): cooling long
    * enough, far enough out, spore-covered overlord. */
  def shouldDance(cooldownLeft: Int, distTiles: Double, wound01: Double, sporeCover: Boolean): Boolean =
    sporeCover && cooldownLeft >= danceCooldown && distTiles >= 3.0 + wound01 * 2.0

  /** A duel is on while cooling or within three seconds of a shot. */
  def dueling(cooldownLeft: Int, framesSinceAttack: Int): Boolean =
    cooldownLeft > 0 || framesSinceAttack <= 3 * 24

  private val dancing = new Latch

  def run(unit: FriendlyUnitInfo): Boolean = {
    if ( ! Protoss.Corsair(unit) || ! unit.ready || ! unit.intent.canFight) return false

    val healthFraction = unit.totalHealth.toDouble / Math.max(1, unit.unitClass.maxTotalHealth)

    // Ranged-threat flee first: break off inside gun reach. The
    // claim fires only with a focus to run from - never claim
    // without issuing an order.
    val threats = unit.matchups.enemies.view.filter(e =>
      e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && e.canAttack(unit)).toSeq
    val nearestThreatTiles = threats.view
      .map(e => unit.pixelDistanceEdge(e) * Maff.inv32)
      .reduceOption((a: Double, b: Double) => Math.min(a, b)).getOrElse(Double.PositiveInfinity)
    val focus = fleeFocus(unit.pixel, threats.map(_.pixel))
    if (fleeApplies(healthFraction, nearestThreatTiles) && focus.isDefined) {
      val dest = focus.get.project(unit.pixel, focus.get.pixelDistance(unit.pixel) + 10 * 32.0).clamp(32)
      unit.agent.act("BeCorsair")
      unit.agent.decision.set(dest)
      Commander.move(unit)

      return true
    }

    // Spread: the newer wing slides off the older neighbor's ray;
    // a wing already dueling holds its firing line instead.
    val spreadDest =
      if (Separation.holdForAttack(unit.agent.toAttack.isDefined, unit.cooldownLeft > 0)) None
      else {
        val partners = With.units.ours.view
          .filter(u => u.alive && Protoss.Corsair(u) && u.id != unit.id)
          .map(u => Separation.Neighbor(u.id, u.pixel, unit.pixelDistanceEdge(u) * Maff.inv32)).toSeq
        Separation.partner(unit.id, partners)
          .filter(older => Separation.shouldSpread(unit.id, older.id, older.distTiles, spreadMinTiles))
          .map(older => Separation.awayFrom(unit.pixel, older.pixel, spreadMinTiles).clamp(32))
      }
    if (spreadDest.isDefined) {
      unit.agent.act("BeCorsair")
      unit.agent.decision.set(spreadDest.get)
      Commander.move(unit)

      return true
    }

    // Overlord dance: cooling corsair holds standoff instead of
    // closing into the static AA covering its duel overlord.
    var claimed = false
    duelOverlord(unit).foreach(overlord => {
      val distTiles = unit.pixelDistanceCenter(overlord.pixel) * Maff.inv32
      val sporeCover = unit.matchups.enemies.exists(e =>
        e.alive && e.unitClass.isStaticDefense && e.canAttackAir
          && e.pixelDistanceCenter(overlord.pixel) <= sporeCoverTiles * 32.0)
      val duelingNow = dueling(unit.cooldownLeft, With.framesSince(unit.lastFrameStartingAttack))
      val dance = dancing(
        unit.id,
        fires = duelingNow && shouldDance(unit.cooldownLeft, distTiles, unit.woundPercent(), sporeCover),
        releases = unit.cooldownLeft == 0 || ! duelingNow)
      if (dance) {
        claimed = true
        unit.agent.act("BeCorsair")
        val minTiles = 3.0 + unit.woundPercent() * 2.0
        if (distTiles < minTiles) {
          val dest = overlord.pixel.project(unit.pixel,
            overlord.pixel.pixelDistance(unit.pixel) + (minTiles - distTiles) * 32.0).clamp(32)
          unit.agent.decision.set(dest)
          Commander.move(unit)
        } else {
          Commander.hold(unit)
        }
      }
    })
    if (claimed) return true

    // Anti-idle relocation: a corsair that fired nothing for a while
    // goes elsewhere instead of holding its pose. Never abandons an
    // uncovered overlord within eighteen tiles (the hunt owns it).
    if (relocateApplies(unit)) {
      val delta = 12 + unit.id % 7
      val (dx, dy) = relocateOffset(unit.id, With.frame / (24 * 6), delta)
      unit.agent.act("BeCorsair")
      unit.agent.decision.set(unit.pixel.add(dx * 32, dy * 32).clamp(32))
      Commander.move(unit)

      return true
    }

    false
  }

  private def relocateApplies(unit: FriendlyUnitInfo): Boolean = {
    if (unit.agent.toAttack.isDefined) return false
    if (With.framesSince(unit.lastFrameStartingAttack) <= 7 * 24) return false

    val near = With.units.enemy.view.filter(e => e.alive && e.likelyStillThere)
    val airNear = near.exists(e => e.flying && unit.pixelDistanceCenter(e.pixel) <= 14 * 32.0)
    val overlordNear = near.exists(e => Zerg.Overlord(e) && unit.pixelDistanceCenter(e.pixel) <= 18 * 32.0)
    ! airNear && ! overlordNear
  }

  /** Duel overlord (seam): committed intent target first, else the
    * nearest valid overlord in matchups. */
  private def duelOverlord(unit: FriendlyUnitInfo): Option[UnitInfo] =
    unit.intent.toAttack.filter(Zerg.Overlord(_))
      .orElse(Maff.minBy(unit.matchups.enemies.view.filter(e =>
        e.alive && AliveEnemyTargets.isValidTargetFor(unit, e) && Zerg.Overlord(e)))(e => unit.pixelDistanceEdge(e)))
}
