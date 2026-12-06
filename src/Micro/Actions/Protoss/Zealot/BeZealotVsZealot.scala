package Micro.Actions.Protoss.Zealot

import Micro.Actions.UnitControl
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.SquadState
import Utilities.Time.Minutes

import scala.language.postfixOps

object BeZealotVsZealot extends Action {
  override def unitSubset: Micro.Actions.UnitSubset = Micro.Actions.UnitSubsets.AllUnits
  // Pick only: the mirror duel vote moved to FightRules.zealotDuel (same
  // strings) - this brain keeps the obvious-target pick until the target
  // stage owns picks (Etap 3, Q8). Issues no orders itself, so the claim
  // stays with whoever moves.
  override def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    Protoss.Zealot(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    With.frame < Minutes(5)()
      && Protoss.Zealot(unit)
      && With.enemies.exists(_.isProtoss)
      && unit.matchups.threatsInPixels(128).forall(_.isAny(Protoss.Zealot, Protoss.Probe)))

  override def perform(unit: FriendlyUnitInfo): UnitControl = {
    // Commander's permission (owner order): while the squad drills
    // pre-contact its soldiers cast no fight votes - no EngageAsNumerous
    // charge overrides the forming line. Squadless hulls decide alone.
    if ( ! unit.squad.map(s => SquadState.mayFight(s, With.frame)).getOrElse(true)) return UnitControl.Declined

    // Focused designation (owner order, 4+3Zeal): cooling blades join
    // the pack on time-to-kill instead of splitting volleys, nearly
    // loaded ones spend their own volley first - the kernel owns the
    // pick, this seam only feeds it live rows. Same toAttack write as
    // the obvious target above, widened from sixteen pixels to the
    // focus band; designation only, the duel still owns the feet.
    val focusFoes = unit.matchups.targets.view.filter(t => t.alive && t.visible)
    val focusPick = ZealotFocus.pickBest(
      focusFoes.map(t => ZealotFocus.FocusRow(
        foeId = t.id,
        distTiles = unit.pixelDistanceEdge(t) * Maff.inv32,
        totalHp = t.totalHealth,
        focusedBy = t.matchups.threatsInRange.count(unit !=))).toSeq,
      unit.cooldownLeft).flatMap(row => focusFoes.find(_.id == row.foeId))
    unit.agent.toAttack = focusPick
    val target = focusPick.orElse(unit.matchups.targetNearest)

    // Army share for the UMS fallback floor (owner order,
    // 4+3Zeal_v_4+3Zeal): the local grind's skim split - the same
    // vintage FightOrFlee reads, so the brain and the vote agree.
    // Duels without a local battle read the global grind instead.
    val duelBattle = unit.battle.getOrElse(With.battles.globalAttack)
    val duelUs = duelBattle.us.skimStrengthUnits
    val duelFoe = duelBattle.enemy.skimStrengthUnits
    DuelDecision.decide(DuelDecision.DuelFacts(
      outnumbered = DuelDecision.outnumberedBy(
        unit.matchups.threatsInPixels(24).filter(Protoss.Zealot).count(_.presumptiveTarget.contains(unit)),
        With.umsMode),
      dying       = unit.totalHealth < DuelDecision.dyingBelowHp(With.umsMode) && unit.matchups.threatsInPixels(64).exists(t => t.totalHealth > 14 || t.cooldownLeft < unit.cooldownLeft),
      duelling    = target.exists(t => unit.matchups.threatsInPixels(unit.pixelsToGetInRange(t) + 32).forall(t==) && unit.totalHealth * (1 + unit.confidence11) > t.totalHealth),
      outnumbering = ! unit.matchups.threatsInPixels(64).exists(_.presumptiveTarget.contains(unit))
        && target.exists(enemy =>
        enemy.presumptiveTarget.exists(ally =>
          ally.friendly.exists(_.agent.shouldFight)
          || unit.totalHealth * (1 + unit.confidence11) > enemy.totalHealth)),
      umsDuel = With.umsMode,
      armyShare = Maff.nanToZero(duelUs / Math.max(1, duelUs + duelFoe)))) match {
      case DuelDecision.FallbackOutnumbered =>
        return UnitControl.Declined

      case DuelDecision.FallbackDying =>
        return UnitControl.Declined

      case DuelDecision.EngageEven =>
        unit.agent.toAttack    = target

        return UnitControl.Declined

      case DuelDecision.EngageAsNumerous =>
        unit.agent.toAttack    = target
      case DuelDecision.Undecided =>
    }
    UnitControl.Declined
  }
}


