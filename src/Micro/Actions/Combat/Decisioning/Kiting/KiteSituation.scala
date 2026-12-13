package Micro.Actions.Combat.Decisioning.Kiting

import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Debugging.Probe
import Lifecycle.{Enemy, With}
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.Shared.{VolleyHold}

import scala.collection.mutable

/**
 * Kite situation: everything the verdict reads, as plain values. The
 * behavior feeds it once per frame from live game objects (thin seam
 * below); the kernel never touches the game. Mirrors the old run()
 * ladder field for field, so the move is reviewable line by line.
 */
final case class KiteSituation(
  unitId: Int,
  isDragoon: Boolean,
  isMelee: Boolean,
  raceZerg: Boolean,
  raceTerran: Boolean,
  foeZergUnits: Boolean,
  foeProtossDuelists: Boolean,
  pureProtossLobby: Boolean,
  meleeChase: Boolean,
  lingChase: Boolean = false,
  gunsNear: Boolean,
  /** Ranged pressers inside the chase band (owner order, 16Drag mirror):
    * ranged guns able to hit us - the mirror-duel stand counts them,
    * not merely their presence somewhere on the map. */
  rangedAttackers: Int = 0,
  hydraClosing: Boolean,
  meleeNearMargin: Boolean,
  hasMeleeNearby: Boolean,
  enemyInMargin: Boolean,
  meleeContactHold: Boolean,
  meleeWithinRim: Boolean,
  meleeWithin2Tiles: Boolean,
  contactCloseKite: Boolean,
  meleeClose27: Boolean,
  meleeClose28: Boolean = false,
  meleeVeryClose25: Boolean,
  meleeInContactRadius: Boolean,
  lingClose33: Boolean = false,
  meleeClose34: Boolean = false,
  meleeClose37: Boolean = false,
  nearestEnemyTiles: Double,
  enemyCanAttackWithBonus: Boolean,
  /** Own reach against the nearest presser, in tiles (owner order,
    * Drag_v_HydraUpg): the wounded bar yields until the press falls
    * past this minus three tenths - always read, never a lobby number. */
  ownRangeTiles: Double,
  noFriendlyZealots: Boolean,
  clearWithin2Tiles: Boolean,
  nothingReachesWithBonus: Boolean,
  victimInRange: Boolean,
  /**
   * AlwaysAttack prey on the pick (PvZ row: Scourge): the crucial
   * victim dies first, never kited away from. Read off the designated
   * target, not the lobby - mixed maps field several races.
   */
  preyVictim: Boolean,
  /**
   * Designated victim outranges us (but is no building): closing
   * donates worse than standing, so the duel stands. Masonry reads
   * its own bar below instead - even buildings release dying hulls.
   */
  outrangedVictim: Boolean,
  /**
   * Fully healthy hull (shields untouched, hull whole): with nothing
   * inside the contact band it holds instead of kiting - a fresh hull
   * keeps its volleys and its ground. Computed in the seam; the bar
   * below reads it, never recomputes it.
   */
  fullyHealthy: Boolean,
  cooldownLeft: Int,
  shieldWound: Int,
  shieldPoints: Int,
  maxShields: Int,
  totalHealth: Int,
  hitPoints: Int,
  hasHittable: Boolean,
  hasVictim: Boolean,
  /**
   * Killing volley (owner order, Drag_v_Zeal grind): the designated
   * victim dies to the next volley - a dead foe answers nothing, so
   * the plant spends through the margin and the crowd instead of
   * kiting the kill away (shields regen, the cycle never reopens).
   * Computed in the seam off the nearest pick; the gate below reads
   * it, never recomputes it.
   */
  finisherReady: Boolean = false,
  /**
   * Slowlot safety margin (owner order, 1Drag_v_1Zeal, PurpleWave
   * BeDragoonVsSlowlot port): the nearest slow blade dictates - yield
   * while its margin falls under the HP-scaled required. Written once
   * per frame by the seam below through the shared KiteSlowlot latch;
   * every shooting leg reads it through VolleyHold.isAllowedToVolley
   * or directly, never recomputes it.
   */
  marginHold: Boolean = false,
  /**
   * Slowlot crowd (owner order, Drag_v_Zeal): more than three slow
   * blades inside three tiles keep the hull yielding until at most
   * two stay inside three-two. Written once per frame by the seam
   * below through the shared KiteCrowd latch, read by the cooldown
   * bar and the volley gate beside the margin.
   */
  crowdedHold: Boolean = false,
  nearestMeleeTiles: Double,
  edgeTiles: Double,
  atEdge: Boolean,
  fastestBladeSpeed: Double,
  unitTopSpeed: Double,
  dragoonMatesHpTotal: Int,
  dragoonMatesCount: Int,
  hasDesignatedChaser: Boolean,
  chaserGapPx: Double,
  chaserRangePx: Double,
  chaserClosingPxPerFrame: Double,
  chaserFacingUs: Boolean,
  isVultureChaser: Boolean,
  chaserTopSpeedPxPerFrame: Double,
  ownRangeVsChaserPx: Double,
  brakingGlidePx: Double,
  latencyFrames: Int,
  templarNear: Boolean,
  anchorIsBuilding: Boolean,
  foeSlowLingInMargin: Boolean,
  foeSpeedLingInMargin: Boolean,
  foeZealotsInMargin: Int,
  matesInMargin: Int,
  packIntact: Boolean,
  attackingMelee: Boolean,
  victimStill: Boolean,
  victimFacingAway: Boolean,
  framesSinceDamage: Int,
  zealotPackHpTotal: Int,
  zealotPackCount: Int,
  /**
   * Squad kite order (owner order, 10Zeal_v_Lings): the pack clock
   * fires every blade at once and releases every blade at once, so
   * the line volleys together and yields together instead of
   * donating one by one. Read-only here - the SquadKite bus owns
   * the clock, this only carries it into the verdict.
   */
  squadKiteOrdered: Boolean = false,
  /**
   * Local skim ratio (owner order, Drag_v_LingsUpg): our local battle
   * skim over the foe's, zero with no measured enemy - unknown
   * strength never stands a press down. Read-only here; the seam
   * below reads the forecast once, the ling absolute gates on it.
   */
  localSkimRatio: Double = 0.0)

object KiteSituation {

  /** Thin game seam: reads live objects into plain values, decides nothing. */
  private final case class LobbyRead(
    raceZerg: Boolean,
    raceTerran: Boolean,
    foeZergUnits: Boolean,
    foeProtossDuelists: Boolean,
    pureProtossLobby: Boolean)

  /** Lobby read (owner order): whose duel this is, read off the field -
    * lobby races plus the live foe mix, never one without the other. */
  private def readLobby(): LobbyRead = {
    val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
    LobbyRead(
      raceZerg = With.enemies.exists(_.isZerg),
      raceTerran = With.enemies.exists(_.isTerran),
      foeZergUnits = foeWarriors.exists(_.unitClass.isZerg),
      foeProtossDuelists = foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u)),
      pureProtossLobby = Enemy.protoss() && ! Enemy.terran() && ! Enemy.zerg())
  }

  private final case class ChaseRead(
    meleeChase: Boolean,
    lingChase: Boolean,
    gunsNear: Boolean,
    hydraClosing: Boolean,
    fastestBladeSpeed: Double,
    templarNear: Boolean)

  /** Chase read (owner order): what is closing on this hull through the
    * chase band - melee dismissal, gun reach and hydra pressure share
    * one pass so three readers never recompute the band. */
  private def readChase(unit: FriendlyUnitInfo, matchupThreats: Seq[UnitInfo], profile: KiteProfile): ChaseRead = {
    val inChase = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0)
    ChaseRead(
      meleeChase = inChase.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel)))),
      lingChase = inChase.exists(t =>
        t.likelyStillThere && Zerg.Zergling(t) &&
          ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel)))),
      gunsNear = matchupThreats.exists(t =>
        t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles),
      hydraClosing = inChase.exists(t =>
        t.likelyStillThere && Zerg.Hydralisk(t)),
      fastestBladeSpeed = inChase.view
        .filter(t => t.likelyStillThere && t.unitClass.melee)
        .map(_.topSpeed).foldLeft(0.0)(_ max _),
      templarNear = inChase.exists(t =>
        t.likelyStillThere && Protoss.DarkTemplar(t)))
  }

  private final case class ChaserRead(
    hasDesignatedChaser: Boolean,
    chaserGapPx: Double,
    chaserRangePx: Double,
    chaserClosingPxPerFrame: Double,
    chaserFacingUs: Boolean,
    isVultureChaser: Boolean,
    chaserTopSpeedPxPerFrame: Double,
    ownRangeVsChaserPx: Double,
    brakingGlidePx: Double,
    latencyFrames: Int)

  /** Chaser read (owner order): the designated pursuer, if the duel
    * named one - gap, reach, closure, facing and its own top speed
    * travel together so the hold-to-shoot gate reads one vintage, never
    * three framings. Top speed is upgrade-aware (legs, boosters and
    * thrusters already ride it), so faster chasers earn more lead. */
  private def readChaser(unit: FriendlyUnitInfo, matchupThreats: Seq[UnitInfo], target: Option[UnitInfo]): ChaserRead = {
    val chaser = Maff.minBy(matchupThreats.view.filter(_.likelyStillThere))(_.pixelDistanceEdge(unit))
    ChaserRead(
      hasDesignatedChaser = chaser.exists(c => target.forall(_.id == c.id)),
      chaserGapPx = chaser.map(unit.pixelDistanceEdge).getOrElse(Double.PositiveInfinity),
      chaserRangePx = chaser.map(_.pixelRangeAgainst(unit)).getOrElse(0.0),
      chaserClosingPxPerFrame = chaser.map(_.speedApproaching(unit.pixel)).getOrElse(0.0),
      chaserFacingUs = chaser.exists(c => FacingAway.facingUs(c.angleRadians, c.pixel.radiansTo(unit.pixel))),
      isVultureChaser = chaser.exists(Terran.Vulture),
      chaserTopSpeedPxPerFrame = chaser.map(_.topSpeed).getOrElse(0.0),
      ownRangeVsChaserPx = chaser.map(unit.pixelRangeAgainst).getOrElse(0.0),
      brakingGlidePx = unit.topSpeed * unit.unitClass.accelerationFrames / 2.0,
      latencyFrames = With.latency.latencyFrames)
  }

  /** Margin read (owner order): the pack's shared dismissal band - one
    * filtered read per hull, existence and melee answered together. */
  private def inMargin(u: FriendlyUnitInfo, marginPixels: Double) =
    u.matchups.threatsInPixels(marginPixels).filter(t =>
      t.likelyStillThere &&
        ! FacingAway.dismissMelee(t.unitClass.melee,
          FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(u.pixel))))

  private final case class MarginRead(
    enemyInMargin: Boolean,
    hasMeleeNearby: Boolean,
    meleeNearMargin: Boolean)

  private def readMargin(unit: FriendlyUnitInfo, squadUnits: Seq[FriendlyUnitInfo], marginPixels: Double): MarginRead = {
    MarginRead(
      enemyInMargin = squadUnits.exists(u => inMargin(u, marginPixels).nonEmpty),
      hasMeleeNearby = squadUnits.exists(u => inMargin(u, marginPixels).exists(_.unitClass.melee)),
      meleeNearMargin = inMargin(unit, marginPixels).exists(_.unitClass.melee))
  }

  private final case class PackRead(
    dragoonMatesHpTotal: Int,
    dragoonMatesCount: Int,
    matesInMargin: Int,
    foeZealotsInMargin: Int,
    foeSlowLingInMargin: Boolean,
    foeSpeedLingInMargin: Boolean,
    packIntact: Boolean,
    zealotPackHpTotal: Int,
    zealotPackCount: Int)

  /** Pack read (owner order): mates and the foe mix around them - dragoon
    * mates for the steady ground, the live margin for zealot pack rules,
    * the blade ball for the intact-pack gate. One pass per question. */
  private def readPack(unit: FriendlyUnitInfo, profile: KiteProfile, zealot: ZealotDuel): PackRead = {
    val dragoonMates = unit.squad.map(_.units).getOrElse(Seq(unit)).view.filter(m =>
      m.id != unit.id && m.alive && Protoss.Dragoon(m))
    val liveMargin = unit.matchups.threatsInPixels(zealot.enemyMarginTiles * 32).filter(_.likelyStillThere)
    val packMates = unit.matchups.allies.view.filter(a =>
      a.alive && Protoss.Zealot(a) && a.id != unit.id && unit.pixelDistanceEdge(a) <= zealot.packMateTiles * 32.0)
    PackRead(
      dragoonMatesHpTotal = dragoonMates.map(_.totalHealth).sum,
      dragoonMatesCount = dragoonMates.size,
      matesInMargin = unit.matchups.allies.count(a =>
        a.alive && a.unitClass.isWarrior && a.pixelDistanceEdge(unit) <= zealot.enemyMarginTiles * 32),
      foeZealotsInMargin = liveMargin.count(Protoss.Zealot),
      foeSlowLingInMargin = liveMargin.exists(Utilities.UnitFilters.IsSlowling),
      foeSpeedLingInMargin = liveMargin.exists(Utilities.UnitFilters.IsSpeedling),
      packIntact = Maff.minBy(unit.matchups.allies.view.filter(a =>
        a.alive && Protoss.Zealot(a) && a.id != unit.id))(_.pixelDistanceCenter(unit.pixel))
        .exists(mate => unit.pixelDistanceCenter(mate.pixel) * Maff.inv32 <= zealot.packKiteTiles),
      zealotPackHpTotal = packMates.map(_.totalHealth).sum,
      zealotPackCount = packMates.size)
  }

  private final case class ContactRead(
    meleeContactHold: Boolean,
    meleeWithinRim: Boolean,
    meleeWithin2Tiles: Boolean,
    contactCloseKite: Boolean,
    meleeClose27: Boolean,
    meleeClose28: Boolean,
    meleeVeryClose25: Boolean,
    meleeInContactRadius: Boolean,
    lingClose33: Boolean,
    meleeClose34: Boolean,
    meleeClose37: Boolean,
    clearWithin2Tiles: Boolean,
    nothingReachesWithBonus: Boolean,
    nearestMeleeTiles: Double,
    edgeTiles: Double,
    atEdge: Boolean)

  /** Contact read (owner order): every distance band the ladder gates
    * on - contact, rim, two tiles, chase margins and both press radii -
    * measured once off one min-search, never re-walked per branch. */
  private def readContact(unit: FriendlyUnitInfo, matchupThreats: Seq[UnitInfo], dragoon: DragoonDuel, profile: KiteProfile): ContactRead = {
    val nearestMeleeTiles = Maff.minBy(
      matchupThreats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      t => unit.pixelDistanceEdge(t))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val edgeTiles = unit.pixelRangeMax * Maff.inv32 - profile.kiteEdgeTiles
    ContactRead(
      meleeContactHold = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(_.likelyStillThere),
      meleeWithinRim = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= dragoon.rimMeleeTiles),
      meleeWithin2Tiles = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= 2.0),
      contactCloseKite = unit.matchups.threatsInPixels(dragoon.kiteContactTiles * 32.0).exists(_.likelyStillThere),
      meleeClose27 = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) <= 2.7 * 32.0),
      meleeClose28 = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) <= 2.8 * 32.0),
      meleeVeryClose25 = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) <= 2.5 * 32.0),
      meleeInContactRadius = unit.matchups.threatsInPixels(dragoon.contactRadiusTiles * 32.0).exists(t =>
        t.likelyStillThere && t.unitClass.melee),
      lingClose33 = matchupThreats.exists(t =>
        t.likelyStillThere && Zerg.Zergling(t) &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= dragoon.lingPressTiles),
      meleeClose34 = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= dragoon.pvpPressTiles),
      meleeClose37 = matchupThreats.exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= KiteWounds.woundedMeleeTiles),
      clearWithin2Tiles = ! unit.matchups.threatsInPixels(64.0).exists(_.likelyStillThere),
      nothingReachesWithBonus = ! matchupThreats.exists(t =>
        t.likelyStillThere && t.canAttackWithBonus(dragoon.rimBonusTiles, unit)),
      nearestMeleeTiles = nearestMeleeTiles,
      edgeTiles = edgeTiles,
      atEdge = profile.holdsTheEdge(nearestMeleeTiles, edgeTiles))
  }

  private final case class VictimRead(
    hasHittable: Boolean,
    hasVictim: Boolean,
    victimInRange: Boolean,
    preyVictim: Boolean,
    outrangedVictim: Boolean,
    anchorIsBuilding: Boolean,
    attackingMelee: Boolean,
    victimStill: Boolean,
    victimFacingAway: Boolean)

  /** Victim read (owner order): what the duel picked and whether the
    * gun answers it - hittable, designated, in range, prey, outranged,
    * masonry and melee travel together so plant and hold-shot never
    * split the pick from the reach. Stillness and facing ride along
    * for the unthreatening hold: a blade that stands still or looks
    * away is not pressing, so the duel owns that frame instead of
    * yielding it. */
  private def readVictim(unit: FriendlyUnitInfo, target: Option[UnitInfo]): VictimRead = {
    VictimRead(
      hasHittable = unit.matchups.targetsInRange.nonEmpty,
      hasVictim = unit.matchups.targetNearest.nonEmpty,
      victimInRange = target.exists(t =>
        unit.inRangeToAttack(t) && VolleyHold.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t))),
      preyVictim = target.exists(Zerg.Scourge),
      outrangedVictim = target.exists(t =>
        ! t.unitClass.isBuilding && unit.pixelRangeAgainst(t) < t.pixelRangeAgainst(unit)),
      anchorIsBuilding = unit.matchups.targetNearest.exists(_.unitClass.isBuilding),
      attackingMelee = unit.matchups.targetNearest.exists(_.unitClass.melee),
      victimStill = unit.matchups.targetNearest.exists(_.speed < KiteEscape.unthreateningStillPx),
      victimFacingAway = unit.matchups.targetNearest.exists(t => ! FacingAway.facingUs(t.angleRadians, t.pixel.radiansTo(unit.pixel))))
  }

  private final case class HealthRead(
    fullyHealthy: Boolean,
    shieldWound: Int,
    shieldPoints: Int,
    maxShields: Int,
    totalHealth: Int,
    hitPoints: Int,
    cooldownLeft: Int,
    framesSinceDamage: Int)

  /** Health read (owner order): the hull's own numbers - wounds, shields
    * and the gun clock the wound ladder and the volley gates bill. */
  private def readHealth(unit: FriendlyUnitInfo, dragoon: DragoonDuel): HealthRead = {
    HealthRead(
      fullyHealthy = KiteWounds.isFullyHealthy(unit.shieldWound, unit.hitPoints, unit.unitClass.maxHitPoints, dragoon.zergShieldWound),
      shieldWound = unit.shieldWound,
      shieldPoints = unit.shieldPoints,
      maxShields = unit.unitClass.maxShields,
      totalHealth = unit.totalHealth,
      hitPoints = unit.hitPoints,
      cooldownLeft = unit.cooldownLeft,
      framesSinceDamage = With.framesSince(unit.lastFrameTakingDamage))
  }

  /** Thin game seam: reads live objects into plain values, decides nothing. */
  def read(unit: FriendlyUnitInfo, combat: Micro.Actions.Combat.Decisioning.Combat.Combat, dragoon: DragoonDuel): KiteSituation = {
    if (sightFrame != With.frame) {
      sightCache.clear()
      sightFrame = With.frame
    }
    val key = (With.frame, unit.id, dragoon, combat.target.map(_.id), System.identityHashCode(combat))
    sightCache.getOrElseUpdate(key, readUncached(unit, combat, dragoon))
  }

  /**
   * One sight per unit per frame (owner order, ZDLH slowdown): the
   * snapshot, the verdict and the legs each read the same sight, and
   * the uncached build scans every threat three times over. The key
   * names every input that can move mid-frame (target id, combat
   * instance, duel profile) - a changed input recomputes exactly like
   * today, an unchanged one shares. Frame rollover clears the map, so
   * nothing crosses a game boundary.
   */
  private val sightCache = mutable.HashMap[(Int, Int, DragoonDuel, Option[Int], Int), KiteSituation]()
  private var sightFrame: Int = -1

  private def readUncached(unit: FriendlyUnitInfo, combat: Micro.Actions.Combat.Decisioning.Combat.Combat, dragoon: DragoonDuel): KiteSituation = {
    val profile = KiteProfiles.forUnit(unit)
    val matchupThreats = unit.matchups.threats
    val zealot = KiteProfiles.asZealot(profile)
    val target = combat.target
    val squadUnits = unit.squad.map(_.units).getOrElse(Seq(unit))
    val marginPixels = profile.enemyMarginTiles * 32.0
    val lobby = readLobby()
    val chase = readChase(unit, matchupThreats, profile)
    val chaser = readChaser(unit, matchupThreats, target)
    val margin = readMargin(unit, squadUnits, marginPixels)
    val pack = readPack(unit, profile, zealot)
    val contact = readContact(unit, matchupThreats, dragoon, profile)
    val victim = readVictim(unit, target)
    val health = readHealth(unit, dragoon)
    // Confirmed press (owner order): the nearest live enemy by edge,
    // and whether any of them answers us with the bonus - unthreatening
    // proximity never owns a kite frame.
    val liveEnemies = unit.matchups.enemies.view.filter(e => e.alive && e.likelyStillThere)
    val nearestFoe = Maff.minBy(liveEnemies)(unit.pixelDistanceEdge(_))
    val nearestEnemyTiles = nearestFoe
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Our reach against the same presser (owner order, Drag_v_HydraUpg):
    // a wounded gun yields until the press falls past its own reach,
    // so the bar below reads the gun it owns, never a lobby number.
    val ownRangeTiles = nearestFoe
      .map(foe => unit.pixelRangeAgainst(foe) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val enemyCanAttackWithBonus = liveEnemies.exists(_.canAttackWithBonus(KitePress.confirmedPressTiles, unit))
    // Lone-gun support (owner order): no friendly blade this close
    // means the guns fight alone.
    val noFriendlyZealots = ! With.units.ours.view.exists(o =>
      o.alive && o != unit && Protoss.Zealot(o) &&
      unit.pixelDistanceEdge(o) <= KiteRetreat.loneGunZealotTiles * 32.0)
    // Local eval (owner order, Drag_v_LingsUpg): our battle skim over
    // the foe's for the ling absolute - zero with no measured enemy,
    // so unknown strength never stands a press down.
    val (usSkim, foeSkim) = unit.combatForecast
      .map(battle => (battle.us.skimStrengthTotal, battle.enemy.skimStrengthTotal))
      .getOrElse((0.0, 0.0))
    val localSkimRatio = if (foeSkim > 0) usSkim / foeSkim else 0.0

    // Slowlot safety margin (owner order, PurpleWave port): the
    // nearest slow blade dictates - a fast one mixed in bills the
    // volley now, never later. Single latch update per frame (rule 11).
    val slowlotBlade = Maff.minBy(matchupThreats.view.filter(t =>
      t.likelyStillThere && t.unitClass.melee && Utilities.UnitFilters.IsSlowlot(t)))(
      unit.pixelDistanceEdge(_))
    val slowlotGapTiles = slowlotBlade.map(b =>
      KiteSlowlot.slowlotMarginTiles(
        walkTiles = b.pixelsToGetInRange(unit) / 32.0,
        targeted = b.presumptiveTarget.contains(unit),
        closingDot = b.dot(unit.pixel))).getOrElse(Double.PositiveInfinity)
    val marginHold = KiteSlowlot.updateSlowlotHold(unit.id, slowlotGapTiles, health.totalHealth,
      Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.Place.boxed(unit.id) ||
        KiteEscape.stuckToPlant(unit.agent.tryingToMove, unit.lastChangedPosition))

    // Slowlot crowd (owner order, Drag_v_Zeal): more than three slow
    // blades inside three tiles keep the hull yielding until at most
    // two stay inside three-two. Single latch update per frame.
    // Visible only, like the crowd valve below - a stale memory never
    // holds the pack while the valve sees nothing to walk from.
    val slowlotNear3 = matchupThreats.count(t =>
      t.likelyStillThere && t.visible && Utilities.UnitFilters.IsSlowlot(t) &&
      unit.pixelDistanceEdge(t) <= 3.0 * 32.0)
    val slowlotNear32 = matchupThreats.count(t =>
      t.likelyStillThere && t.visible && Utilities.UnitFilters.IsSlowlot(t) &&
      unit.pixelDistanceEdge(t) <= 3.2 * 32.0)
    val crowdedHold = KiteCrowd.updateCrowdedHold(unit.id, slowlotNear3, slowlotNear32,
      Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.Place.boxed(unit.id) ||
        KiteEscape.stuckToPlant(unit.agent.tryingToMove, unit.lastChangedPosition))
    if (crowdedHold) Probe.note("KiteGate", unit.id, s"crowd holds ${slowlotNear3} inside 3")

    KiteSituation(
      unitId = unit.id,
      isDragoon = Protoss.Dragoon(unit),
      isMelee = unit.unitClass.melee,
      raceZerg = lobby.raceZerg,
      raceTerran = lobby.raceTerran,
      foeZergUnits = lobby.foeZergUnits,
      foeProtossDuelists = lobby.foeProtossDuelists,
      pureProtossLobby = lobby.pureProtossLobby,
      meleeChase = chase.meleeChase,
      lingChase = chase.lingChase,
      gunsNear = chase.gunsNear,
      rangedAttackers = matchupThreats.count(t =>
        t.likelyStillThere && t.canAttack(unit) && t.unitClass.ranged &&
          unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles),
      hydraClosing = chase.hydraClosing,
      meleeNearMargin = margin.meleeNearMargin,
      hasMeleeNearby = margin.hasMeleeNearby,
      enemyInMargin = margin.enemyInMargin,
      meleeContactHold = contact.meleeContactHold,
      meleeWithinRim = contact.meleeWithinRim,
      meleeWithin2Tiles = contact.meleeWithin2Tiles,
      contactCloseKite = contact.contactCloseKite,
      meleeClose27 = contact.meleeClose27,
      meleeClose28 = contact.meleeClose28,
      meleeVeryClose25 = contact.meleeVeryClose25,
      meleeInContactRadius = contact.meleeInContactRadius,
      lingClose33 = contact.lingClose33,
      meleeClose34 = contact.meleeClose34,
      meleeClose37 = contact.meleeClose37,
      nearestEnemyTiles = nearestEnemyTiles,
      enemyCanAttackWithBonus = enemyCanAttackWithBonus,
      ownRangeTiles = ownRangeTiles,
      noFriendlyZealots = noFriendlyZealots,
      clearWithin2Tiles = contact.clearWithin2Tiles,
      nothingReachesWithBonus = contact.nothingReachesWithBonus,
      victimInRange = victim.victimInRange,
      preyVictim = victim.preyVictim,
      outrangedVictim = victim.outrangedVictim,
      fullyHealthy = health.fullyHealthy,
      cooldownLeft = health.cooldownLeft,
      shieldWound = health.shieldWound,
      shieldPoints = health.shieldPoints,
      maxShields = health.maxShields,
      totalHealth = health.totalHealth,
      hitPoints = health.hitPoints,
      hasHittable = victim.hasHittable,
      hasVictim = victim.hasVictim,
      finisherReady = unit.matchups.targetNearest.exists(t =>
        t.alive && KiteVolley.finisherKills(t.totalHealth, unit.damageOnNextHitAgainst(t))),
      marginHold = marginHold,
      crowdedHold = crowdedHold,
      nearestMeleeTiles = contact.nearestMeleeTiles,
      edgeTiles = contact.edgeTiles,
      atEdge = contact.atEdge,
      fastestBladeSpeed = chase.fastestBladeSpeed,
      unitTopSpeed = unit.topSpeed,
      dragoonMatesHpTotal = pack.dragoonMatesHpTotal,
      dragoonMatesCount = pack.dragoonMatesCount,
      hasDesignatedChaser = chaser.hasDesignatedChaser,
      chaserGapPx = chaser.chaserGapPx,
      chaserRangePx = chaser.chaserRangePx,
      chaserClosingPxPerFrame = chaser.chaserClosingPxPerFrame,
      chaserFacingUs = chaser.chaserFacingUs,
      isVultureChaser = chaser.isVultureChaser,
      chaserTopSpeedPxPerFrame = chaser.chaserTopSpeedPxPerFrame,
      ownRangeVsChaserPx = chaser.ownRangeVsChaserPx,
      brakingGlidePx = chaser.brakingGlidePx,
      latencyFrames = chaser.latencyFrames,
      templarNear = chase.templarNear,
      anchorIsBuilding = victim.anchorIsBuilding,
      foeSlowLingInMargin = pack.foeSlowLingInMargin,
      foeSpeedLingInMargin = pack.foeSpeedLingInMargin,
      foeZealotsInMargin = pack.foeZealotsInMargin,
      matesInMargin = pack.matesInMargin,
      packIntact = pack.packIntact,
      attackingMelee = victim.attackingMelee,
      victimStill = victim.victimStill,
      victimFacingAway = victim.victimFacingAway,
      framesSinceDamage = health.framesSinceDamage,
      zealotPackHpTotal = pack.zealotPackHpTotal,
      zealotPackCount = pack.zealotPackCount,
      squadKiteOrdered = SquadKite.ordered(unit),
      localSkimRatio = localSkimRatio)
  }
}

