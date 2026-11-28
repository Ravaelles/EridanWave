package Micro.Actions.Combat.Decisioning.Kiting

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Duel specialists and selection (owner order): one singleton per matchup, each starting from proven defaults. A new matchup is a new singleton here, never a new branch in the behavior.
 */
object KiteProfiles {

  /** Duel-neutral defaults: the proven numbers, shared until split. */
  case object Default extends KiteProfile

  /** Dragoon mirror: volley holds win even duels. */
  case object DragoonVsDragoons extends DragoonDuel

  /** Dragoon vs blades: contact rules dominate. */
  case object DragoonVsZealots extends DragoonDuel

  /** Dragoon vs mixed packs: the middle ground. */
  case object DragoonVsMixed extends DragoonDuel

  /** Dragoon vs the swarm: the classic ladder owns it. */
  case object DragoonVsZerg extends DragoonDuel

  /** Blades vs Protoss: brawl, never kite like ranged. */
  case object ZealotVsProtoss extends ZealotDuel

  /** Blades vs the swarm: yield only to surrounding lings. */
  case object ZealotVsZerg extends ZealotDuel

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

  /**
   * Typed downcasts (total functions): dragoon verdicts need a
   * DragoonDuel, blade verdicts a ZealotDuel. Kinds agree by
   * construction - the behavior only asks for its own kind - and the
   * fallback carries identical values today, so it can never change
   * behavior, only keep the types honest.
   */
  def asDragoon(profile: KiteProfile): DragoonDuel = profile match {
    case d: DragoonDuel => d
    case _              => DragoonVsMixed
  }

  def asZealot(profile: KiteProfile): ZealotDuel = profile match {
    case z: ZealotDuel => z
    case _             => ZealotVsProtoss
  }
}
