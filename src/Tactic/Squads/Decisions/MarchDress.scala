package Tactic.Squads.Decisions

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.Latch

/**
 * March dressing: leaders wait for the pack before first contact.
 *
 * FormationApproach dresses the line once the enemy is known, but at game
 * start nobody has seen anything yet, so the whole squad used to sprint at
 * full speed and arrive as a trickle. Instead compare each unit's distance to
 * the march goal against the pack mean: a unit running ahead of the mean
 * holds position until the pack catches up. Self-regulating (the mean moves
 * with the pack, so nobody waits long) and deadlock-free (units within
 * tolerance always march). SquadRally gathers radial stragglers; this holds
 * axial leaders. Pure decision so it stays unit-testable without a game.
 */
object MarchDress {

  /** Leaders this far ahead of the pack mean (tiles) wait instead of running on. */
  val waitAheadTiles: Double = 2.0

  /**
   * Latched dress wait (LoneMarch shape): the pack mean breathes a tile
   * or two every frame, so a sharp two-tile gate holds and releases the
   * same leader every few frames - a live UMS game showed Engage/Dress
   * alternating every other frame for eighty frames. Latch on past 2.5,
   * march on below 1.5, hold the side inside the band. Per-unit state,
   * reset per game like the other march watches.
   */
  val dressEnterTiles: Double = 2.5
  val dressExitTiles: Double = 1.5

  private val dressing = new Latch

  def reset(): Unit = { dressing.reset(); outlier.reset(); farWaiting.reset() }

  def holdDress(unitId: Int, aheadTiles: Double): Boolean =
    dressing(
      unitId,
      fires    = aheadTiles > dressEnterTiles,
      releases = aheadTiles < dressExitTiles,
      initial  = aheadTiles > waitAheadTiles)

  /**
   * Outlier latch (same band shape as the dress wait, separate home):
   * a hull far ahead of the pack holds its side instead of flip-flopping
   * between rejoining and dueling as the pack breathes. Per-unit state,
   * reset per game like the other march watches. Reads foe-axis
   * distances exclusively - ground pixels to a guessed map goal
   * explode on baseless maps, while tiles to a seen enemy never lie.
   */
  private val outlier = new Latch

  def outlierHold(unitId: Int, aheadTiles: Double): Boolean =
    outlier(
      unitId,
      fires    = aheadTiles > dressEnterTiles,
      releases = aheadTiles < dressExitTiles,
      initial  = aheadTiles > waitAheadTiles)

  /** No dressing without contact: enemies this close, in tiles, justify it. */
  val dressEnemyRadiusTiles: Double = 20.0

  def enemyNear(distTiles: Double): Boolean =
    distTiles <= dressEnemyRadiusTiles

  /**
   * Formation skip horizon, in tiles (owner order): with no visible
   * enemy warrior inside this, nothing dresses, drills or slots - the
   * march owns the walk out instead of posing at nothing. Fifteen
   * matches the retreat no-contact bar, one number for both.
   */
  val formationSkipTiles: Double = 15.0

  /** Skip the formation while the nearest visible warrior stands past the horizon. */
  def skipsFormation(nearestFoeTiles: Double): Boolean =
    nearestFoeTiles > formationSkipTiles

  /**
   * Fighting-squad window, in frames (owner order, Drag_v_LingsUpg):
   * attacked or fired inside this window the squad is fighting, not
   * forming - half the pack must never dress while the other half
   * duels. Cooling guns are the exception below: a hull that cannot
   * shoot yet may still adjust while the line fights.
   */
  val fightingFrames: Int = 30

  /** Cooling guns may still dress while the squad fights, in frames. */
  val fightingCooldownFrames: Int = 10

  /**
   * Recent fight (pure frames for the suite): attacked or fired this
   * recently means contact, not parade ground.
   */
  def foughtRecently(framesSinceDamage: Int, framesSinceFired: Int): Boolean =
    framesSinceDamage <= fightingFrames || framesSinceFired <= fightingFrames

  /** Guns that can walk us down, in tiles past their reach: a leader a
    * threat can hit after two tiles never poses for the pack - holding
    * still under incoming fire donates the hull. */
  val threatReachTiles: Double = 2.0

  /**
   * The dress wait itself (pure flags for the suite): leaders hold for
   * the pack only while the squad fights, contact is near, nothing
   * skips the wait, no gun can touch them yet - and never while the
   * hull has a shot right now. A Dragoon holding its slot instead of
   * firing the Vulture in reach mills the whole column: the shot
   * outranks the line, always. A hull an enemy can already walk down
   * (+2 tiles past its reach) never poses either: holding still under
   * incoming fire donates the hull, so the line walks instead.
   */
  def shouldHoldForPack(
    fightConsensus: Boolean,
    enemyNear: Boolean,
    skipCompactStrong: Boolean,
    staticNear: Boolean,
    massed: Boolean,
    holdDress: Boolean,
    targetsInRange: Boolean,
    threatInReach: Boolean = false): Boolean =
    fightConsensus &&
      enemyNear &&
      ! skipCompactStrong &&
      ! staticNear &&
      ! massed &&
      holdDress &&
      ! targetsInRange &&
      ! threatInReach

  /**
   * No dressing while the pack fights (owner order): a mate fighting
   * means the line joins instead of posing - no drill slots, no dress
   * holds, the duel owns the feet. Pure flags for the suite.
   */
  def noDressWhilePackFights(mateFighting: Boolean): Boolean =
    ! mateFighting

  /** A pack this strong marches through instead of dressing, in value. */
  val strongArmyStrength: Double = 150.0

  /** A pack this compact marches through instead of dressing, in tiles. */
  val compactAllyTiles: Double = 3.0

  /**
   * Compact-strong-unopposed skip (pure numbers for the suite): with no
   * armed enemy in sight, a strong pack marching elbow-to-elbow never
   * dresses - waiting only accordion-marches a formation nobody threatens.
   * The caller feeds live visibility, strength and spacing; this only
   * combines them.
   */
  def shouldSkipWait(strength: Double, nearestAllyTiles: Double, armedEnemyVisible: Boolean): Boolean =
    ! armedEnemyVisible && strength >= strongArmyStrength && nearestAllyTiles <= compactAllyTiles

  /** A crowd this big never waits for a line that already stands. */
  val massedFriendlies: Int = 6
  /** The radius that counts as company, in tiles. */
  val massedTiles: Double = 4.0

  /**
   * Massed skip (pure count for the suite): with this many friendlies
   * inside the company radius the line is already formed, so a leader
   * marches instead of posing for stragglers that are not straggling.
   * The caller counts live bodies inside massedTiles; this only draws
   * the line.
   */
  def isMassed(nearbyFriendlies: Int): Boolean =
    nearbyFriendlies >= massedFriendlies

  /** Never dress under static guns, in tiles: a leader holding inside their reach trades the line for nothing. */
  val staticDressTiles: Double = 8.0

  def staticNear(distTiles: Double): Boolean =
    distTiles <= staticDressTiles

  /** Far dress-and-wait (UMS duels): stop this far outside gun reach and dress instead of marching in piecemeal. */
  val waitFarTiles: Double = 5.0

  /** The wait releases once the gap reopens past this: the 5/6 band never flaps. */
  val resumeFarTiles: Double = 6.0

  /** Creep forward this far per step while waiting, in tiles. */
  val creepTiles: Double = 0.2

  /** One creep step every this many frames: mostly waiting, barely walking. */
  val creepEveryFrames: Int = 24

  /**
   * Creep cadence (pure frames for the suite): a window of consecutive
   * move frames every cycle. A single creep frame after holds never
   * moves - the order-change skips movement (Stardust one-order rule),
   * so the window re-issues until the hull actually steps.
   */
  val creepFrames: Int = 2

  def creepNow(frame: Int): Boolean =
    frame % creepEveryFrames < creepFrames

  /**
   * Contact hold (owner order, Steamhammer grind): a hull with something
   * hittable or something shooting it never walks a slot or the squad
   * goal through the contact - the duel owns those feet, the march holds
   * its own. Far contact still forms (slots, dress, goal); only the
   * in-range band holds. Pure flags for the suite; the leg feeds live
   * reads.
   */
  def holdForContact(hasHittable: Boolean, threatInRange: Boolean): Boolean =
    hasHittable || threatInRange

  /**
   * PvZ Dragoon carve-out (owner order): Dragoons in PvZ never take the
   * contact hold - a planted gun under closing lings donates the hull
   * instead of kiting it. Every other matchup and unit keeps the hold.
   * Pure flags for the suite; the leg feeds live race and class reads.
   */
  def holdsContactVsZerg(isDragoon: Boolean, vsZerg: Boolean): Boolean =
    ! (isDragoon && vsZerg)

  /**
   * Near-foe release (owner order): an armed enemy inside six tiles is
   * contact, never patience - the line joins instead of posing while
   * the duel closes, or it stands through the only volleys it will
   * ever get. The first engager breaks the wait for the rest: nobody
   * has fired yet, so the recent-fire reads stay clean and the line
   * would pose forever. Pure tiles for the suite; the legs feed live
   * warrior reads, fresh like the dress vintage.
   */
  val duelEngageTiles: Double = 6.0

  def yieldsNearFoe(nearestFoeTiles: Double): Boolean =
    nearestFoeTiles <= duelEngageTiles

  private val farWaiting = new Latch

  /**
   * Far wait latch (holdDress shape): on baseless mirrors with no
   * reavers the line dresses five tiles outside gun reach and waits
   * for the enemy ball instead of trickling into it - first volley
   * plus concave beats a meeting engagement. Fires arriving (gap at
   * or inside five out), holds through the creep, releases on
   * contact (the duel takes over) or once the gap reopens past six.
   * Per-unit state, reset per game with the latch family. PvP-only:
   * reavers punish a waiting line. The baseless flag is the
   * situation read (conventions rule 31): nowhere to advance to.
   */
  def holdFarWait(
    unitId: Int,
    isWarrior: Boolean,
    baselessMap: Boolean,
    enemyProtoss: Boolean,
    enemyReaverKnown: Boolean,
    gapTiles: Double,
    rangeTiles: Double): Boolean =
    farWaiting(
      unitId,
      fires    = isWarrior && baselessMap && enemyProtoss && ! enemyReaverKnown && gapTiles > rangeTiles && gapTiles <= rangeTiles + waitFarTiles,
      releases = gapTiles <= rangeTiles || gapTiles > rangeTiles + resumeFarTiles || ! baselessMap || ! enemyProtoss || enemyReaverKnown,
      initial  = false)

  /** Never rally or slot under static guns, in tiles: a pack milling in their reach trades the line for nothing. */
  val staticPushTiles: Double = 10.0

  def shouldPushPastStatics(distTiles: Double): Boolean =
    distTiles <= staticPushTiles

  /**
   * Wall scan (thin game read, no suite - like KiteSituation.read): the
   * nearest live enemy building plus the local warrior skim in the push
   * window, one implementation for every wall leg (AdjustLine fallback,
   * behind-goons hold, standoff hold, dress veto). Same filters the legs
   * already ran separately, so behavior is identical by construction -
   * the UMS wall batch (not a suite) proves the texture holds. Legs keep
   * their question (push, hold, veto, dress); this only draws the shared
   * numbers, so the duel, the formation and the march never disagree
   * about who stands where at the wall. The skim universe stays per-leg
   * (pack-local odds stay pack-local); the building scan is global.
   */
  def nearestEnemyBuildingTiles(unit: FriendlyUnitInfo): Double =
    Maff.minBy(With.units.enemy.view.filter(e =>
      e.alive && e.likelyStillThere && e.unitClass.isBuilding))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  def localSkim(unit: FriendlyUnitInfo, allies: Iterable[UnitInfo]): (Double, Double) = {
    val us = allies.view.filter(o => o.alive && o.unitClass.isWarrior &&
      unit.pixelDistanceEdge(o) <= pushLocalTiles * 32.0).map(_.subjectiveValue).sum
    val foe = With.units.enemy.view.filter(e => e.alive && e.unitClass.isWarrior &&
      unit.pixelDistanceEdge(e) <= pushLocalTiles * 32.0).map(_.subjectiveValue).sum
    (us, foe)
  }

  /** Push bar, in score: even odds push through statics instead of
    * dressing for them - a stronger pack fights, a weaker one still
    * dresses. No foe in the window reads as even, never as won. */
  val pushAdvantageScore: Double = 100.0

  /** Local window for the push odds, in tiles: the pack that would
    * answer at the wall. Twelve like the behind-goons hold - one
    * window for every local-odds read at the wall. */
  val pushLocalTiles: Double = 12.0

  /**
   * Static push (pure numbers for the suite): inside ten tiles of guns
   * the pack pushes with local advantage instead of falling back,
   * holding or dressing. One decider for every fallback leg, so the
   * duel, the formation and the march never disagree about who owns
   * the frame at the wall.
   */
  def shouldPushThrough(distTiles: Double, usSkim: Double, foeSkim: Double): Boolean =
    shouldPushPastStatics(distTiles) &&
      Information.Battles.ArmyStrength.score(usSkim, foeSkim) >= pushAdvantageScore

  /**
   * Static-push band (pure predicate for the posture vote): a pack inside
   * ten tiles of guns it can be hit by pushes through instead of milling
   * in their reach. The posture deadband absorbs the boundary breathing -
   * buildings do not move, so the set only flips when one dies.
   */}
