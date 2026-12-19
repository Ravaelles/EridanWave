package Tactic.Squads.Decisions

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Protoss.ReaverShuttle.ReaverShuttleFlight
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Squad

/**
 * Per-unit facts the march gates read, measured once per unit instead of
 * once per gate: the same nearest-warrior scan, home distance and static
 * scan used to run inside every gate that wanted them. Reads relocate
 * here verbatim - distances keep their original metric (centers for the
 * pack, edges for the guns) - so the gates decide on numbers, never on
 * the game.
 */
final case class MarchUnit(
  unitId              : Int,
  isDarkTemplar       : Boolean,
  isCorsair           : Boolean,
  isDragoon           : Boolean,
  isHighTemplar       : Boolean,
  isWarrior           : Boolean,
  isLoadedShuttle     : Boolean,
  isSuicide           : Boolean,
  shouldFight         : Boolean,
  verdictRetreat      : Boolean,
  verdictDuel         : Boolean,
  hasDuel             : Boolean,
  nearestWarriorTiles : Option[Double],
  distHomeTiles       : Option[Double],
  nearestArmedTiles   : Double,
  nearestStaticTiles  : Option[Double],
  nearestVisibleArmedTiles : Double,
  behindAlphaTiles    : Double,
  hasContact          : Boolean,
  /** Far-pack pull (owner order, ladder stragglers): past eight tiles
   * from the centroid the hull joins at full speed whatever the
   * anchor says - computed beside behindAlphaTiles so the gate and
   * the verdict read one vintage like it. Defaults off so suites pin
   * the old rows unchanged; the reader always writes it. */
  catchUpFar          : Boolean = false,
  /** Scourge inside the shuttle flee band (owner order, BetaStar
   * f24970): the PairRide gate stands down on it - the march must
   * never pull a loaded ride goal-ward between flee ticks.
   * Defaults off so suites pin the old rows unchanged; the reader
   * always writes it. */
  scourgeNear         : Boolean = false)

object MarchUnit {

  def read(squad: Squad, unit: FriendlyUnitInfo, facts: MarchFacts, verdictRetreat: Boolean, verdictDuel: Boolean = false): MarchUnit =
    MarchUnit(
      unitId              = unit.id,
      isDarkTemplar       = Protoss.DarkTemplar(unit),
      isCorsair           = Protoss.Corsair(unit),
      isDragoon           = Protoss.Dragoon(unit),
      isHighTemplar       = Protoss.HighTemplar(unit),
      isWarrior           = unit.unitClass.isWarrior,
      isLoadedShuttle     = Protoss.Shuttle(unit) && unit.loadedUnitCount > 0,
      isSuicide           = SuicideMission.held(unit),
      shouldFight         = unit.agent.shouldFight,
      verdictRetreat      = verdictRetreat,
      verdictDuel         = verdictDuel,
      // The duel the legs would hold, read here so the gate and the legs
      // agree by construction: a hittable target even with detection on,
      // or incoming fire. Ghosts never qualify (recall horizon drops
      // them before they arm), unhittable watchers neither. Ghost
      // contact (owner order, 4Drag_v_Lings endgame): engagedUpon fires
      // on unseen memories too - a hull stepping on a stale ghost
      // flipped the Motion want to Duel for two frames every ~28f, and
      // the latch wedged on the blips until timeout. A live press is
      // always visible, so unseen memories never duel.
      hasDuel             = unit.agent.toAttack.exists(t =>
        Micro.Targeting.Target.holdsDuelTarget(unit.unitClass.isWarrior, unit.canAttack(t, assumeDetection = true))) ||
        (unit.matchups.engagedUpon && unit.matchups.threatDeepest.exists(_.visible)),
      nearestWarriorTiles = Maff.minBy(squad.units.view.filter(u => u != unit && u.unitClass.isWarrior))(_.pixelDistanceCenter(unit.pixel))
        .map(a => unit.pixelDistanceCenter(a.pixel) * Maff.inv32),
      distHomeTiles       = facts.home.map(h => unit.pixel.groundPixels(h) * Maff.inv32),
      nearestArmedTiles   = Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && e.unitClass.canAttack(unit) &&
        ! Micro.Targeting.StaticPower.unpowered(e.isEnemy, e.unitClass.isBuilding, e.unitClass.isProtoss, e.powered)))(_.pixelDistanceCenter(unit.pixel))
        .map(e => e.pixelDistanceCenter(unit.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      nearestStaticTiles  = Maff.minBy(unit.matchups.enemies.view.filter(e =>
        e.likelyStillThere
        && e.unitClass.isStaticDefense
        && e.unitClass.canAttack(unit)))(unit.tileDistanceEdge).map(unit.tileDistanceEdge),
      // Visible guns that could hit this hull, in tiles, edge to edge
      // like the sibling gun scans: centers overstate clearance by up
      // to a tile against big hulls, and the cordon band is only two.
      // Reads only what the hull sees, so fogged memories never pin it
      // (ghosts own the recall horizon instead).
      nearestVisibleArmedTiles = Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.visible && e.unitClass.canAttack(unit.unitClass)))(_.pixelDistanceEdge(unit.pixel))
        .map(e => unit.pixelDistanceEdge(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity),
      // Trail behind the alpha, in tiles, to the shared anchor: positive
      // means joining from behind. No anchor, no trail - negative
      // infinity never clears the margin.
      behindAlphaTiles = CatchUpMarch.behindAlphaTiles(unit, facts.catchUpAnchor, facts.alphaAnchorTiles),
      // Far-pack pull (owner order, stragglers): the centroid
      // only walks while the anchor breathes with the fight, so a hull
      // past eight tiles from the pack joins at full speed even when
      // the anchor band would flap it.
      catchUpFar = CatchUpMarch.catchUpFar(
        unit.id,
        unit.pixelDistanceCenter(if (unit.flying) squad.centroidAir else squad.centroidGround) * Maff.inv32),
      // Teeth, not paperwork: a hittable target in reach or incoming fire
      // owns the frame even behind the alpha - a far assigned target with
      // clear skies is a march, never a duel. Unseen memories are no
      // teeth (owner order, 4Drag_v_Lings endgame): a stale
      // ghost blocked the catch-up the same way it wedged the duel.
      hasContact = unit.matchups.targetsInRange.nonEmpty ||
        (unit.matchups.engagedUpon && unit.matchups.threatDeepest.exists(_.visible)),
      // Scourge band (owner order, BetaStar f24970): the same read
      // the shuttle brain flees on - nearest enemy scourge edge
      // distance inside the flee trigger. Only loaded shuttles
      // spend the scan; everyone else reads false.
      scourgeNear = Protoss.Shuttle(unit) && With.units.enemy.exists(e =>
        e.alive && Zerg.Scourge(e) && ReaverShuttleFlight.scourgeNear(unit.pixelDistanceEdge(e))))
}
