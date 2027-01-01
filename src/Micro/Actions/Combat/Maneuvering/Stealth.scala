package Micro.Actions.Combat.Maneuvering

import Lifecycle.With
import Micro.Actions.Action
import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import Micro.Actions.Combat.Tactics.Potshot
import Micro.Actions.Combat.Decisionmaking.RetreatExceptions
import Micro.Actions.Combat.Decisionmaking.Superiority
import Micro.Formation.FormationExempt
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Utilities.Time.Seconds

object Stealth extends Action {
  
  // Brain-owned hulls never enter (owner order 2026-12-30):
  // a Dark Templar inside cannon sight is detected-but-
  // outranged and its own ring/evade legs own that ground -
  // the delegate's generic Retreat overwrote their slide
  // every cycle (BetaStar Fight/Stealth/Retreat loop).
  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    unit.cloaked
    && ! FormationExempt.brainOwned(unit)
    && unit.canMove
    && unit.intent.canFlee
    && ! With.yolo.active
    && ! unit.presumptiveTarget.exists(_.base.exists(_.owner.isUs))
    && ! unit.alliesBattle.exists(Protoss.Arbiter)
    && unit.matchups.enemies.exists(e => e.complete && ! e.isWorker && e.attacksAgainst(unit) > 0))
  
  override protected def perform(unit: FriendlyUnitInfo): Unit = {

    // Rich-army no-retreat (owner order 2026-12-25): at 190+ supply
    // and 1200+ banked minerals a cloaked hull holds too - this
    // delegate bypasses the FightOrFlee verdict entirely, so the
    // gate lives here as well as in the decider.
    if (Superiority.richArmyHold(unit) || Superiority.crushHold(unit) || Superiority.neverRetreat || Superiority.absoluteSuperiority || RetreatExceptions.crushingEvalHold(unit) || RetreatExceptions.pvtHealthyDragoonHold(unit)) return

    lazy val impendingTurret = unit.matchups.enemies.exists(e =>
      Protoss.PhotonCannon(e)
      && unit.pixelDistanceEdge(e) + unit.topSpeed * e.remainingCompletionFrames < e.unitClass.sightPixels + 48
      && unit.pixelDistanceEdge(e) > Protoss.Probe.dimensionMax)
    lazy val nearDetectionRange = unit.tileArea.expand(2, 2).tiles.exists(With.grids.enemyDetection.inRange)
    lazy val nearMobileDetector = unit.matchups.groupVs.detectors.exists(u => u.pixelDistanceEdge(unit) < u.sightPixels + u.topSpeed * Seconds(8)())
    if ( ! unit.effectivelyCloaked || nearDetectionRange || nearMobileDetector || impendingTurret) {
      Potshot.delegate(unit)
      Retreat.delegate(unit)
    }
  }
}
