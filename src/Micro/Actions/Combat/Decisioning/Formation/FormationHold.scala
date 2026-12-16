package Micro.Actions.Combat.Decisioning.Formation

/**
 * When to hold the engagement formation instead of breaking it to chase.
 *
 * Stardust forms its arc before contact and only switches to per-unit micro
 * once something is actually in range. Our equivalent: while the enemy is
 * still beyond our firing range, ranged units keep their formation slots and
 * let the enemy come to us. The line steps forward only once every unit sits
 * in its slot.
 *
 * Pure decisions on numbers so they stay unit-testable without a game;
 * Combat supplies the game-aware seam (distances, slots, flags).
 */
object FormationHold {

  /** A unit counts as "in formation" inside one tile of its slot. */
  val slotTolerancePixels: Double = 32.0

  /**
   * How far beyond our firing range, in tiles (1 tile = 32 px, as in Atlantis),
   * we still hold the line. Inside this band the unit steps in and shoots
   * instead of posing: at dragoon scale one game step covers it.
   */
  val holdReleaseTiles: Double = 1.1

  /** Fraction of slot distances inside tolerance. Empty means nobody is missing, so fully formed. */
  def fractionInSlot(distancesToSlot: Iterable[Double], tolerancePixels: Double = slotTolerancePixels): Double = {
    val distances = distancesToSlot.toSeq
    if (distances.isEmpty) return 1.0

    distances.count(_ <= tolerancePixels).toDouble / distances.size
  }

  /**
   * Hold the line while the target is well beyond our range, in tiles.
   * Inside the release band (<= 1.1 tiles beyond range) the fight starts:
   * the unit steps in and shoots. The hold also releases when the fight is
   * already on for this unit: an enemy in range whose weapon is cooling down
   * (it opened fire), or this unit itself in an enemy's range. A cluster mate
   * engaging elsewhere does not release the line: in a mass drag fight the
   * first shooter would otherwise push every formed unit into a charge and
   * the arc dies before it is ever used. Melee must still close (it cannot
   * fight from a slot), flankers must still circle, and without a formation
   * there is nothing to hold.
   * The hold applies only to holdable targets (isHoldableTarget): what
   * can shoot back on the ground. Air-only statics like Turrets and
   * Spores, unarmed units and non-combat buildings are always attacked
   * normally instead of being posed against.
   */
  /**
   * Holdable targets (pure class flags for the suite): the line forms
   * only against what can shoot back on the ground - an air-only static
   * like a Missile Turret or a Spore is marched down, never posed
   * against, even though it counts as a combat building.
   */
  def isHoldableTarget(
    isWarrior     : Boolean,
    attacksGround : Boolean,
    isBuilding    : Boolean,
    isCombatBuilding: Boolean): Boolean =
    isWarrior && attacksGround && (! isBuilding || isCombatBuilding)

  def shouldHoldLine(
    tilesBeyondRange  : Double,
    melee             : Boolean,
    hasFormation      : Boolean,
    flanking          : Boolean,
    unitEngaged       : Boolean,
    enemyFired        : Boolean,
    targetHoldable    : Boolean = true,
    enemyOutranges    : Boolean = true): Boolean = {
    hasFormation && ! melee && ! flanking && ! unitEngaged && ! enemyFired && targetHoldable && enemyOutranges && tilesBeyondRange > holdReleaseTiles && tilesBeyondRange <= holdPursuitTiles
  }

  /** Step the line forward only once every unit sits in its slot. */
  def shouldAdvanceInFormation(fractionUnitsInSlot: Double): Boolean = {
    fractionUnitsInSlot >= 1.0
  }

  /**
   * Advance pace from the local duel (owner order, mighty architecture):
   * the line hurries a won fight and crawls a lost one - same slots,
   * different feet. ArmyStrength points, 100 is even.
   */
  /** Local advantage at or above which the line doubles its pace. */
  val strongAdvanceAdvantage: Double = 250.0

  /** Local advantage of an even duel: the line steps at three-fifths. */
  val evenAdvanceAdvantage: Double = 100.0

  /** Local advantage at or below which the line crawls: one fifth. */
  val weakAdvanceAdvantage: Double = 50.0

  /** Pace factor at/above the strong line: twice today's step. */
  val fastAdvanceFactor: Double = 2.0

  /** Pace factor of an even duel: forty percent slower than today. */
  val evenAdvanceFactor: Double = 0.6

  /** Pace factor at/below the weak line: eighty percent slower. */
  val slowAdvanceFactor: Double = 0.2

  /** Step cadence against static defense, in frames: masonry is never
    * rushed, whatever the odds - Cannons and Sunkens punish the eager. */
  val staticCrawlFrames: Int = 8

  /** Fraction of the line that may step while crushing: half-formed
    * advances at double pace, the missing wait is the speedup. */
  val halfFormedAdvanceFraction: Double = 0.5

  /**
   * Advance factor from the local duel (pure numbers for the suite):
   * piecewise linear through weak (50 -> 0.2), even (100 -> 0.6) and
   * strong (250 -> 2.0), clamped both ends. Orientational numbers -
   * tune here, the cadence below follows.
   */
  def advanceFactor(localAdvantage: Double): Double = {
    if (localAdvantage >= strongAdvanceAdvantage) fastAdvanceFactor
    else if (localAdvantage <= weakAdvanceAdvantage) slowAdvanceFactor
    else if (localAdvantage <= evenAdvanceAdvantage)
      slowAdvanceFactor + (localAdvantage - weakAdvanceAdvantage) *
        (evenAdvanceFactor - slowAdvanceFactor) / (evenAdvanceAdvantage - weakAdvanceAdvantage)
    else
      evenAdvanceFactor + (localAdvantage - evenAdvanceAdvantage) *
        (fastAdvanceFactor - evenAdvanceFactor) / (strongAdvanceAdvantage - evenAdvanceAdvantage)
  }

  /**
   * Step cadence from the factor (pure numbers for the suite): the
   * rounded reciprocal, so the pace stays monotonic in the odds - a
   * hotter duel never steps less often. Static defense always crawls.
   */
  def advanceCadenceFrames(factor: Double, vsStaticDefense: Boolean): Int =
    if (vsStaticDefense) staticCrawlFrames
    else Math.min(5, Math.max(1, Math.round(1.0 / factor).toInt))

  /** Step due this frame: the whole line steps together, frame-synced,
    * never staggered per hull - a staggered line is not a line. */
  def advanceStepDue(frame: Int, cadenceFrames: Int): Boolean =
    cadenceFrames <= 1 || frame % cadenceFrames == 0

  /** Step the line forward once formed - or half-formed while crushing. */
  def shouldAdvanceInFormation(fractionUnitsInSlot: Double, localAdvantage: Double): Boolean =
    fractionUnitsInSlot >= (if (localAdvantage >= strongAdvanceAdvantage) halfFormedAdvanceFraction else 1.0)

  /**
   * Pursuit horizon, in tiles beyond our range: past dragoon sight plus a
   * margin a standoff is either a retreat (handled by the chase) or a
   * dummy (marched down) - no living enemy holds still that far out while
   * staying a threat. The UMS duels froze here: four Dragoons held a
   * twenty-tile standoff against two passive hulls until the timeout
   * because nothing ever fired, closed or released the line.
   */
  val holdPursuitTiles: Double = 12.0
}

