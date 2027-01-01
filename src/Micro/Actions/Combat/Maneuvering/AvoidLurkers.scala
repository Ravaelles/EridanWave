package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Latch

/**
 * Burrowed-Lurker dodge (thin child of the shared back): a remembered
 * Lurker that cannot be seen cannot be shot, and its spines outrange
 * every ground duel - so the line steps around the memory instead of
 * rallying or engaging through it. A single VISIBLE lurker is fought,
 * not fled - but a FIELD of them is never walked into (owner order
 * 2026-12-29: zealots/archons marched across many-lurker fields and
 * only remembered-memory frames dodged, flapping Push<->Avoid at the
 * edge): two or more burrowed lurkers inside the band claim the dodge
 * regardless of visibility, and the dodge LATCHES until the nearest
 * lurker (seen or remembered) stands a release margin past the band.
 * Wired at the top of Fight.perform: claims the frame only while
 * entered/latched (act returns false otherwise). Reavers are
 * exempt (owner order 2027-01-01): the normal ranged-flee
 * machinery suffices for them, and a visible lurker with the
 * gun ready is shot (ReaverAlwaysAttackInRange) - the dodge
 * never claims a Reaver frame.
 */
object AvoidLurkers {

  /** Dodge eligibility kernel (pure flags for the suite):
    * ground warriors dodge; Reavers never do (owner order
    * 2027-01-01 - the normal ranged-flee machinery suffices
    * for them, and a visible lurker with the gun ready is
    * shot by ReaverAlwaysAttackInRange instead). */
  def dodgeApplies(isFlying: Boolean, isWarrior: Boolean, isReaver: Boolean): Boolean =
    ! isFlying && isWarrior && ! isReaver

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    dodgeApplies(unit.flying, unit.unitClass.isWarrior, Protoss.Reaver(unit))

  /** Maxed-army stand-down lines (owner order 2027-01-01):
    * supply used (200-scale) at/above which Protoss hulls stop
    * dodging lurker fields, and the shield wound at/below
    * which a hull still counts whole enough to press. */
  val maxedSupplyUsed: Int = 190
  val maxedShieldWoundMax: Int = 18

  /** Maxed stand-down kernel (pure flags/numbers for the suite). */
  def maxedArmyStandDownApplies(isProtoss: Boolean, supplyUsed200: Int, shieldWound: Int): Boolean =
    isProtoss && supplyUsed200 >= maxedSupplyUsed && shieldWound <= maxedShieldWoundMax

  /** Lurker-field quorum (owner order 2026-12-29): this many visible
    * burrowed lurkers inside the band make the ground a field to
    * step around, not a duel to take. */
  val lurkerFieldMinCount: Int = 2

  def lurkerFieldApplies(countInBand: Int): Boolean =
    countInBand >= lurkerFieldMinCount

  /** Latch release margin, in tiles (owner order 2026-12-29): the
    * dodge holds until the nearest lurker stands this far past the
    * entry band - Push/Chase legs must not re-enter the field the
    * moment the entry read flickers. */
  val releaseMarginTiles: Double = 2.0

  /** Latch release read (pure tiles for the suite). */
  def lurkerReleased(nearestTiles: Double, bandTiles: Double): Boolean =
    nearestTiles > bandTiles + releaseMarginTiles

  private val avoidLatch = new Latch

  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    appliesToUnit(unit) &&
      AvoidUnseenKillers.nearestKiller(unit, Zerg.Lurker(_)).exists(killer =>
        unit.tileDistanceEdge(killer) < avoidTiles)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Lurker spines reach six tiles; the dodge starts three and a
    * half outside that (owner order 2026-12-27: +1.5 over the old
    * 8.0 - units kept stepping out of the band, re-entering spine
    * range on the march back, and dying in the cycle). */
  val avoidTiles: Double = 9.5

  /** Escape stride, in tiles: straight out, no pathing detours. */
  val fleeTiles: Double = 10.0

  def act(unit: FriendlyUnitInfo): Boolean = {
    if ( ! appliesToUnit(unit)) return false

    // Maxed Protoss press (owner order 2027-01-01): at 190+
    // supply used, a hull whose shields stand (nearly) whole
    // does not dodge - the maxed army trades through the
    // field instead of milling at its edge. The latch is not
    // voted while stood down (the touching-exemption shape):
    // a hull battered past the shield line dodges again with
    // its latch state intact.
    if (maxedArmyStandDownApplies(With.self.isProtoss, With.self.supplyUsed200, unit.shieldWound)) return false

    val band = avoidTiles
    // Release pool is freshness-bounded like the entry pool
    // (review fix): a stale unseen memory (lurker unburrowed and
    // gone, tracker still believing the spot) must not hold the
    // latch forever when the flee stride cannot clear band+margin
    // at a cliff/corner. Visible lurkers refresh lastSeen on sight.
    val lurkers = unit.matchups.threats.filter(t =>
      t.likelyStillThere && Zerg.Lurker(t) &&
        (t.visible || AvoidUnseenKillers.memoryFresh(t.lastSeen, With.frame))).toSeq
    val nearest = Maff.minBy(lurkers)(t => unit.tileDistanceEdge(t))
    val nearestTiles = nearest.map(unit.tileDistanceEdge(_)).getOrElse(Double.PositiveInfinity)

    // Entry: unseen memory inside the band (the shared back's rule),
    // or a visible burrowed FIELD inside it (owner order above).
    val unseenNear = AvoidUnseenKillers.nearestKiller(unit, Zerg.Lurker(_))
      .exists(killer => unit.tileDistanceEdge(killer) < band)
    val fieldCount = lurkers.count(t =>
      t.visible && t.burrowed && unit.tileDistanceEdge(t) < band)
    val fires = unseenNear || lurkerFieldApplies(fieldCount)

    // Latch (owner order 2026-12-29): once entered, the dodge holds
    // until every lurker (seen or remembered) stands a release
    // margin past the band - no Push/Scout re-entry flapping at the
    // field edge. The flee radius while latched is band + margin,
    // so the stride keeps claiming re-evaluated frames until clear.
    val latched = avoidLatch(
      unit.id,
      fires = fires,
      releases = lurkerReleased(nearestTiles, band),
      initial = false)
    latched && nearest.exists(killer =>
      AvoidUnseenKillers.fleeFrom(unit, killer, band + releaseMarginTiles, fleeTiles, "AvoidLurkers"))
  }
}
