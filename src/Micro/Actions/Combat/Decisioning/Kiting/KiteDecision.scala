package Micro.Actions.Combat.Decisioning.Kiting

import Micro.Actions.Combat.Decisioning.VolleyDiscipline
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Lifecycle.{Enemy, With}
import Mathematics.Maff

/**
 * Kite verdict (owner order, rule 11): one place that answers whether
 * THIS hull kites THIS frame, and as what. The legs only execute.
 *
 * - Kite(packMelee): fighting withdrawal; true when the press sits on
 *   the pack, false when this hull alone is chased.
 * - HoldVolley: plant the loaded (or dying) volley instead of yielding.
 * - HoldGround: hold the firing position at the rim.
 * - HoldShot: a committed chaser met with a nearly-ready gun is a free
 *   shot, never a reason to yield.
 * - StandDown: no kite leg owns the frame; the next stage decides.
 */
sealed trait KiteVerdict

final case class Kite(packMeleeNearby: Boolean) extends KiteVerdict

case object HoldVolley extends KiteVerdict

case object HoldGround extends KiteVerdict

case object HoldShot extends KiteVerdict

case object StandDown extends KiteVerdict

/**
 * Kite situation: everything the verdict reads, as plain values. The
 * behavior feeds it once per frame from live game objects (thin seam
 * below); the kernel never touches the game. Mirrors the old run()
 * ladder field for field, so the move is reviewable line by line.
 */
final case class KiteSituation(
  isDragoon: Boolean,
  isMelee: Boolean,
  raceZerg: Boolean,
  raceTerran: Boolean,
  foeZergUnits: Boolean,
  foeProtossDuelists: Boolean,
  pureProtossLobby: Boolean,
  meleeChase: Boolean,
  gunsNear: Boolean,
  hydraClosing: Boolean,
  meleeNearMargin: Boolean,
  hasMeleeNearby: Boolean,
  enemyInMargin: Boolean,
  meleeContactHold: Boolean,
  meleeWithinRim: Boolean,
  meleeWithin2Tiles: Boolean,
  contactCloseKite: Boolean,
  meleeClose27: Boolean,
  meleeVeryClose25: Boolean,
  meleeInContactRadius: Boolean,
  lingClose33: Boolean = false,
  meleeClose34: Boolean = false,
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
  framesSinceDamage: Int,
  zealotPackHpTotal: Int,
  zealotPackCount: Int)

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
    ownRangeVsChaserPx: Double,
    brakingGlidePx: Double,
    latencyFrames: Int)

  /** Chaser read (owner order): the designated pursuer, if the duel
    * named one - gap, reach, closure and facing travel together so the
    * hold-to-shoot gate reads one vintage, never three framings. */
  private def readChaser(unit: FriendlyUnitInfo, matchupThreats: Seq[UnitInfo], target: Option[UnitInfo]): ChaserRead = {
    val chaser = Maff.minBy(matchupThreats.view.filter(_.likelyStillThere))(_.pixelDistanceEdge(unit))
    ChaserRead(
      hasDesignatedChaser = chaser.exists(c => target.forall(_.id == c.id)),
      chaserGapPx = chaser.map(unit.pixelDistanceEdge).getOrElse(Double.PositiveInfinity),
      chaserRangePx = chaser.map(_.pixelRangeAgainst(unit)).getOrElse(0.0),
      chaserClosingPxPerFrame = chaser.map(_.speedApproaching(unit.pixel)).getOrElse(0.0),
      chaserFacingUs = chaser.exists(c => FacingAway.facingUs(c.angleRadians, c.pixel.radiansTo(unit.pixel))),
      isVultureChaser = chaser.exists(Terran.Vulture),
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
    meleeVeryClose25: Boolean,
    meleeInContactRadius: Boolean,
    lingClose33: Boolean,
    meleeClose34: Boolean,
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
    attackingMelee: Boolean)

  /** Victim read (owner order): what the duel picked and whether the
    * gun answers it - hittable, designated, in range, prey, outranged
    * and masonry travel together so plant and hold-shot never split
    * the pick from the reach. */
  private def readVictim(unit: FriendlyUnitInfo, target: Option[UnitInfo]): VictimRead = {
    VictimRead(
      hasHittable = unit.matchups.targetsInRange.nonEmpty,
      hasVictim = unit.matchups.targetNearest.nonEmpty,
      victimInRange = target.exists(t =>
        unit.inRangeToAttack(t) && VolleyDiscipline.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t))),
      preyVictim = target.exists(Zerg.Scourge),
      outrangedVictim = target.exists(t =>
        ! t.unitClass.isBuilding && unit.pixelRangeAgainst(t) < t.pixelRangeAgainst(unit)),
      anchorIsBuilding = unit.matchups.targetNearest.exists(_.unitClass.isBuilding),
      attackingMelee = unit.matchups.targetNearest.exists(_.unitClass.melee))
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
      fullyHealthy = KiteEngine.isFullyHealthy(unit.shieldWound, unit.hitPoints, unit.unitClass.maxHitPoints, dragoon.zergShieldWound),
      shieldWound = unit.shieldWound,
      shieldPoints = unit.shieldPoints,
      maxShields = unit.unitClass.maxShields,
      totalHealth = unit.totalHealth,
      hitPoints = unit.hitPoints,
      cooldownLeft = unit.cooldownLeft,
      framesSinceDamage = With.framesSince(unit.lastFrameTakingDamage))
  }

  /** Thin game seam: reads live objects into plain values, decides nothing. */
  def read(unit: FriendlyUnitInfo, combat: Micro.Actions.Combat.Decisioning.Combat, dragoon: DragoonDuel): KiteSituation = {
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

    KiteSituation(
      isDragoon = Protoss.Dragoon(unit),
      isMelee = unit.unitClass.melee,
      raceZerg = lobby.raceZerg,
      raceTerran = lobby.raceTerran,
      foeZergUnits = lobby.foeZergUnits,
      foeProtossDuelists = lobby.foeProtossDuelists,
      pureProtossLobby = lobby.pureProtossLobby,
      meleeChase = chase.meleeChase,
      gunsNear = chase.gunsNear,
      hydraClosing = chase.hydraClosing,
      meleeNearMargin = margin.meleeNearMargin,
      hasMeleeNearby = margin.hasMeleeNearby,
      enemyInMargin = margin.enemyInMargin,
      meleeContactHold = contact.meleeContactHold,
      meleeWithinRim = contact.meleeWithinRim,
      meleeWithin2Tiles = contact.meleeWithin2Tiles,
      contactCloseKite = contact.contactCloseKite,
      meleeClose27 = contact.meleeClose27,
      meleeVeryClose25 = contact.meleeVeryClose25,
      meleeInContactRadius = contact.meleeInContactRadius,
      lingClose33 = contact.lingClose33,
      meleeClose34 = contact.meleeClose34,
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
      framesSinceDamage = health.framesSinceDamage,
      zealotPackHpTotal = pack.zealotPackHpTotal,
      zealotPackCount = pack.zealotPackCount)
  }
}

object KiteDecision {

  /**
   * Kite verdict, verbatim from the old run() ladder (moved, not
   * reinterpreted): permission-free press/wound/volley ladder, plant
   * and hold-shot before the yield, masonry never chases. Duel
   * permission (reach, arrival, outlier, drill, screen) and the worth
   * veto stay in the stage gate; this answers only whether THIS hull
   * yields THIS frame, and as what. Every branch below is one old
   * `if ... return` in the same order.
   */
  def decide(dragoon: DragoonDuel, zealot: ZealotDuel, f: KiteSituation): KiteVerdict = {
    val scope = DuelScope.read(f.raceZerg, f.raceTerran, f.foeZergUnits, f.foeProtossDuelists)
    val zergRules = scope.zergRules
    val pvpRules = scope.pvpRules
    val terranPure = scope.terranPure
    val shielded = f.maxShields > 0
    val cooling = ! dragoon.holdsForVolley(f.cooldownLeft)
    val pvzKite = f.isDragoon && zergRules &&
      KiteEngine.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)
    val coolingEarly = KiteEngine.pressesEarly(zergRules, cooling, f.meleeChase)
    val hydraPress = f.isDragoon &&
      KiteEngine.fleesHydras(zergRules, f.shieldPoints, f.cooldownLeft, f.hydraClosing)
    val terranPress = f.isDragoon &&
      KiteEngine.pressesTerran(terranPure, cooling, f.gunsNear)
    val pressExempt = pvzKite || (f.isDragoon && (coolingEarly || terranPress)) || hydraPress
    // PvZ long-empty gun (owner order, 2DragUpg_v_3HydraUpg): a PvZ
    // dragoon with a long-empty gun always yields while cooling -
    // standing the trade against closing hydras donates the hull.
    // Sits above the lobby and steady holds on purpose: those pin
    // fresh shields for the mirror, and the bar overrules them in PvZ.
    // Templar proximity keeps the pack shape, like the absolute below.
    // Exceptions only: an AlwaysAttack prey on the pick, a victim
    // that outranges us, and masonry (unless dying).
    if (KiteEngine.yieldsCooldownGun(
      dragoon, f.isDragoon, zergRules, f.hasVictim, f.cooldownLeft,
      f.preyVictim, f.outrangedVictim, f.fullyHealthy, f.meleeContactHold, f.anchorIsBuilding,
      f.meleeChase, f.hydraClosing, f.gunsNear, f.totalHealth))
      return Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear)
    // Ling press (owner order, Drag_v_LingsUpg): a PvZ dragoon with
    // seven-plus frames on the gun and a Zergling inside 3.3 tiles
    // always yields - standing the trade against closing speedlings
    // donates the hull one volley at a time. Sits with the cooldown
    // bar above: lobby, steady ground, plants and the rim never stand
    // a pressed hull down. No health, facing or chase gates.
    if (f.isDragoon && KiteEngine.pressesLings(dragoon, zergRules, f.cooldownLeft, f.lingClose33))
      return Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear)
    // Mirror press (owner order, Dragoons_v_Zealots): a PvP dragoon
    // with seven-plus frames on the gun and enemy melee inside 3.4
    // tiles always yields - standing lets blades close for free.
    // Same seat as the ling press above: above lobby, steady holds,
    // plants and the rim, no gates.
    if (f.isDragoon && KiteEngine.pressesPvp(dragoon, pvpRules, f.cooldownLeft, f.meleeClose34))
      return Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear)
    // Fresh shields hold their ground in PvP (lobby read, verbatim).
    if (f.pureProtossLobby && f.isDragoon &&
      ((f.shieldPoints >= 5 && ! f.meleeClose27) ||
        (f.shieldPoints >= 20 && ! f.meleeVeryClose25))) return StandDown
    // Steady ground: fresh shields or above the pack average never move backward.
    if ( ! pressExempt && SteadyGround.standsFirm(
      dragoon,
      f.isDragoon,
      f.shieldWound,
      f.totalHealth,
      f.dragoonMatesHpTotal,
      f.dragoonMatesCount)) return StandDown
    if ( ! f.hasVictim) return StandDown
    // Absolute templar hide-away: a cooling dragoon with templars pressing always yields.
    if (f.isDragoon && dragoon.mustHideFromTemplar(
      f.cooldownLeft,
      f.templarNear)) return Kite(packMeleeNearby = true)
    // Absolute contact rule: a cooling dragoon with blades on top always yields.
    if (f.isDragoon && dragoon.mustFleeContact(
      f.cooldownLeft,
      f.meleeInContactRadius,
      f.totalHealth)) return Kite(packMeleeNearby = true)
    // Pure-Terran non-dragoons keep the old stand-down.
    if (terranPure && ! f.isDragoon) return StandDown
    // Fresh, loaded and clear PvP hulls hold their fire.
    if (pvpRules && shielded && dragoon.holdsFire(f.cooldownLeft, f.hitPoints, f.meleeContactHold) && (f.gunsNear || ! f.meleeChase)) return StandDown
    // Cooling-but-healthy PvP hulls hold their volleys in range.
    if (pvpRules && dragoon.holdsVolley(f.cooldownLeft, f.totalHealth) && f.hasHittable) return StandDown
    // Loaded-enough hulls plant the volley instead of entering the kite.
    if (dragoon.shouldPlant(f.cooldownLeft, f.hasHittable, f.shieldPoints, f.maxShields, f.hasMeleeNearby) &&
      dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) &&
      dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, f.atEdge) &&
      (f.gunsNear || f.atEdge)) return HoldVolley
    // Dying volley first: spend the loaded shot, then run.
    if (dragoon.isNearDead(f.shieldPoints, f.maxShields) &&
      dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) &&
      dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, f.atEdge) &&
      VolleyDiscipline.shouldVolley(retreating = false, f.cooldownLeft, f.hasHittable)) return HoldVolley
    // Rim hold: a PvZ dragoon whose victim sits inside its own reach
    // holds the firing position instead of yielding it.
    if (f.isDragoon && KiteEngine.holdsRim(
      dragoon, zergRules, f.meleeWithinRim, f.totalHealth, f.nothingReachesWithBonus, f.victimInRange)) return HoldGround
    // Kite while cooling: melee pressing a ranged hull inside our reach means distance is life.
    val meleeNear = f.meleeNearMargin
    val meleePressing = ! f.isMelee && (meleeNear || (! f.gunsNear && f.meleeChase) || coolingEarly || hydraPress || terranPress)
    val zergFresh = zergRules && shielded && f.shieldWound <= dragoon.zergShieldWound && ! pressExempt
    if ((pvpRules || zergRules || terranPure) && ! zergFresh && meleePressing &&
      ! dragoon.isNearDead(f.shieldPoints, f.maxShields) &&
      ! (zergRules && KiteEngine.holdsHealthyGround(f.fullyHealthy, f.meleeContactHold))) {
      val edge = dragoon.holdsTheEdge(f.nearestMeleeTiles, f.edgeTiles)
      val loadedVolley = dragoon.holdsForVolley(f.cooldownLeft)
      val fastestBlade = f.fastestBladeSpeed
      val hasHittable = f.hasHittable
      if (hasHittable && dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) && dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, edge) && ((edge && (f.gunsNear || loadedVolley)) || (f.gunsNear && loadedVolley) ||
        (loadedVolley && KiteEngine.shouldTradeContact(f.unitTopSpeed, fastestBlade)))) return HoldVolley

      return Kite(packMeleeNearby = f.hasMeleeNearby)
    }

    if ( ! shouldKite(f, dragoon, zealot, pressExempt, zergRules, pvpRules)) return StandDown
    // Bleeding hulls never hold-to-shoot into blades.
    if (dragoon.holdsShot(f.totalHealth, f.nearestMeleeTiles) && dragoon.plantsFromEdge(f.totalHealth, f.nearestMeleeTiles, dragoon.holdsTheEdge(f.nearestMeleeTiles, f.edgeTiles)) && holdingShot(f, dragoon)) return HoldShot
    // Masonry never chases: a building anchor holds instead of yielding.
    if (KiteEngine.holdAgainstBuildings(f.anchorIsBuilding)) return StandDown

    Kite(packMeleeNearby = f.hasMeleeNearby)
  }

  private def shouldKite(f: KiteSituation, dragoon: DragoonDuel, zealot: ZealotDuel, pressExempt: Boolean, zergRules: Boolean, pvpRules: Boolean): Boolean = {
    if (f.isMelee) return shouldKiteMelee(f, zealot, zergRules, pvpRules)
    // Healthy hulls with nothing close hold the line.
    if (f.maxShields > 0 && f.shieldWound == 0 && f.clearWithin2Tiles) return false
    // Zerg fresh hulls hold: the classic ladder owns the rest.
    if (zergRules && f.maxShields > 0 && f.shieldWound <= dragoon.zergShieldWound && ! KiteEngine.kitesZergDuel(f.shieldWound, f.meleeWithin2Tiles)) return false
    // Fresh PvP hulls hold their loaded volleys, contact or not.
    if (pvpRules && f.maxShields > 0) {
      if ( ! dragoon.shouldKite(f.shieldWound, f.contactCloseKite) && dragoon.holdsForVolley(f.cooldownLeft)) return false
    }
    // Near-dead hulls kite on melee contact alone.
    if (dragoon.shouldFleeNearDead(f.shieldPoints, f.maxShields, f.enemyInMargin, f.hasMeleeNearby)) return true
    // PvP cooling allowance: 18+ frames of wait with the enemy pressing.
    if (dragoon.kitesWhileCooling(pvpRules, f.cooldownLeft, f.enemyInMargin)) return true
    if ( ! dragoon.shouldRetreatRanged(f.totalHealth, f.cooldownLeft, f.enemyInMargin, f.hasMeleeNearby)) return false

    true
  }

  private def shouldKiteMelee(f: KiteSituation, zealot: ZealotDuel, zergRules: Boolean, pvpRules: Boolean): Boolean = {
    if (zergRules && f.maxShields > 0 && f.shieldWound <= zealot.zergShieldWound) return false

    val foeIsLing = f.foeSlowLingInMargin || f.foeSpeedLingInMargin
    if ( ! MaintainRangeFromYourTarget.mayYield(
      MaintainRangeFromYourTarget.stance(isDragoon = false, foeIsLing))) return false
    if (pvpRules) {
      if (zealot.holdsWhenCalm(f.framesSinceDamage, f.totalHealth)) return false

      if (KiteEngine.standsWithWeakerPack(f.zealotPackHpTotal, f.zealotPackCount, f.totalHealth)) return false
    }

    zealot.shouldRetreatMelee(
      totalHp = f.totalHealth,
      coolingDown = f.cooldownLeft > 0,
      hasSlowLingNearby = f.foeSlowLingInMargin,
      hasSpeedlingNearby = f.foeSpeedLingInMargin,
      packIntact = f.packIntact,
      outnumberedByZealots = f.foeZealotsInMargin > f.matesInMargin + 1,
      attackingMelee = f.attackingMelee)
  }

  private def holdingShot(f: KiteSituation, dragoon: DragoonDuel): Boolean = {
    if ( ! f.hasDesignatedChaser) return false

    if (f.isVultureChaser) {
      HoldToShoot.shouldStandVsVulture(
        f.chaserGapPx,
        f.ownRangeVsChaserPx,
        f.cooldownLeft,
        f.latencyFrames,
        f.chaserClosingPxPerFrame,
        f.chaserFacingUs)
    } else {
      HoldToShoot.shouldStand(
        f.chaserGapPx,
        HoldToShoot.effectiveRange(f.chaserRangePx, f.chaserClosingPxPerFrame, windupFrames = 0, f.brakingGlidePx),
        f.cooldownLeft,
        f.latencyFrames,
        f.chaserClosingPxPerFrame,
        HoldToShoot.holdMarginFrames)
    }
  }
}
