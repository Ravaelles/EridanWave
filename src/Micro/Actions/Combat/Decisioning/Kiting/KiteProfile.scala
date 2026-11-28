package Micro.Actions.Combat.Decisioning.Kiting

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Kite profile (owner order: one duel, one tuning surface): every number
 * the kite verdicts read, in one place. Base trait holds duel-neutral
 * defaults; specialist singletons override only what their duel changes,
 * so a new matchup is data, never a new branch. Shared verdicts live in
 * KiteEngine and take the profile as their first argument - the same
 * question never gets reimplemented per duel.
 *
 * Duplicates the audit merged (same value, one knob now): the loaded
 * window (was kiteCooldownFrames + seriousCooldown), the contact hold
 * (was contactKiteCooldown + steadyCooldownFrames), the imminence band
 * (was plantCooldownFrames + hideAwayCooldown), the cooling kite (was
 * mildCooldown + pvpCoolingKiteCooldown), the sturdy hull (was
 * steadyHullHp + volleyHoldHp), the near-dead step (was fleeFirstTiles
 * + nearDeadOffsetTiles) and the pack band (was leashTiles +
 * kiteCommitTiles + vanguardHoldTiles). Near-misses stay split on
 * purpose: kiteContactTiles 2.6 vs holdContactTiles 2.7 and the 60/61/65
 * wound cluster are load-bearing until a batch says otherwise.
 *
 * Knobs stay public vars (Atlantis style): the tuning strategy assigns
 * them directly by name on the specialist it tunes.
 */
trait KiteProfile {

  // Wound bars, in total HP (shields + hull).
  var seriousWoundHp: Int = 65
  var criticalWoundHp: Int = 25
  var kiteVsRangedHp: Int = 61
  var sturdyHullHp: Int = 80
  var contactHp: Int = 55
  var bladeHoldHp: Int = 60

  // Wound bars, in shield points.
  var freshShieldWound: Int = 14
  var zergShieldWound: Int = 8
  var nearDeadShields: Int = 5

  // Cooldown bars, in frames.
  var loadedCooldownFrames: Int = 10
  var criticalCooldown: Int = 4
  var mildCooldown: Int = 18
  var contactCooldownFrames: Int = 15
  var imminentVolleyFrames: Int = 6
  var volleyHoldCooldown: Int = 20
  var bladeHoldCooldown: Int = 14
  var calmFrames: Int = 40
  var steadyHoldFrames: Int = 8

  // Economy bar, in minerals.
  var richBankMinerals: Int = 1000

  // Radii, in tiles.
  var enemyMarginTiles: Double = 1.8
  var kiteContactTiles: Double = 2.6
  var holdContactTiles: Double = 2.7
  var contactRadiusTiles: Double = 2.0
  var chaseTiles: Double = 7.0
  var packBandTiles: Double = 6.0
  var nearDeadTiles: Double = 2.8
  var meleeEscapeTiles: Double = 1.0
  var maxOffsetTiles: Double = 1.4
  var kiteEdgeTiles: Double = 0.7
  var packMateTiles: Double = 2.0
  var packKiteTiles: Double = 1.0

  // Blades only, in HP.
  var woundHp: Int = 60
  var calmHp: Int = 41
}

/**
 * Duel specialists (owner order: dragoons vs zealots, vs dragoons and vs
 * mixed packs each get their own): values start identical to the proven
 * defaults, so selecting per matchup changes nothing until a batch
 * retunes one duel. A new matchup is a new singleton here, never a new
 * branch in the behavior.
 */
object KiteProfiles {

  /** Duel-neutral defaults: the proven numbers, shared until split. */
  case object Default extends KiteProfile

  /** Dragoon mirror: volley holds win even duels. */
  case object DragoonVsDragoons extends KiteProfile

  /** Dragoon vs blades: contact rules dominate. */
  case object DragoonVsZealots extends KiteProfile

  /** Dragoon vs mixed packs: the middle ground. */
  case object DragoonVsMixed extends KiteProfile

  /** Dragoon vs the swarm: the classic ladder owns it. */
  case object DragoonVsZerg extends KiteProfile

  /** Blades vs Protoss: brawl, never kite like ranged. */
  case object ZealotVsProtoss extends KiteProfile

  /** Blades vs the swarm: yield only to surrounding lings. */
  case object ZealotVsZerg extends KiteProfile

  /**
   * Duel picker (thin game seam): dragoons read their matchup, blades
   * read theirs. Mixed Protoss packs (zealots and dragoons together)
   * get the middle profile - neither the mirror holds nor the blade
   * chase own it alone.
   */
  def forDuel(isDragoon: Boolean, foeZealots: Boolean, foeDragoons: Boolean, foeZerg: Boolean): KiteProfile =
    if (isDragoon && foeZerg && ! foeZealots && ! foeDragoons) DragoonVsZerg
    else if (isDragoon && foeZealots && ! foeDragoons) DragoonVsZealots
    else if (isDragoon && foeDragoons && ! foeZealots) DragoonVsDragoons
    else if (isDragoon) DragoonVsMixed
    else if (foeZerg && ! foeZealots && ! foeDragoons) ZealotVsZerg
    else ZealotVsProtoss

  /** Per-hull picker: the behavior reads the foe mix once per frame. */
  def forUnit(unit: FriendlyUnitInfo): KiteProfile = {
    val foes = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
    forDuel(
      Protoss.Dragoon(unit),
      foes.exists(Protoss.Zealot),
      foes.exists(Protoss.Dragoon),
      foes.exists(_.unitClass.isZerg))
  }
}
