package Gameplans.All

import Gameplans.Protoss.PvZ.policy.StormResearch
import Gameplans.Protoss.PvZ.policy.PvZStallExpand
import Gameplans.Protoss.PvP.PvPStallExpand
import Information.Battles.ArmyStrength
import Lifecycle.With
import Macro.Actions.MacroActions
import Macro.Facts.UnitArchive
import Mathematics.Maff
import Placement.Access.PlaceLabels
import ProxyBwapi.Races.{Protoss, Zerg}

/**
 * Cross-cutting tech and expansion intents, evaluated for every gameplan
 * every game: the "don't forget" invariants no single opening owns. Each
 * rule carries its own conservative kernel gate, production dedups
 * repeated requests, and UMS micro maps opt out (no economy to spend).
 * Add rules here, never by copying them into twenty gameplans.
 */
object GlobalTech extends MacroActions {

  def run(): Unit = {
    if (With.umsMode) return

    stormForTemplars()
    baseCannonFloor()
    cannonsVsMutalisks()
    batteriesForCarriers()
    stallExpandVsZerg()
    stallExpandVsProtoss()
  }

  private def stormForTemplars(): Unit = {
    if ( ! With.self.isProtoss) return

    if ( ! have(Protoss.TemplarArchives)) return

    if (StormResearch.shouldResearch(
      UnitArchive.producedTotal(Protoss.HighTemplar),
      unitsComplete(Protoss.HighTemplar),
      units(Protoss.HighTemplar),
      gas)) {
      get(Protoss.PsionicStorm)
    }
  }

  // Cannon floor at every base (owner order): two Photon Cannons
  // per base always, three once the bank passes a thousand -
  // expansions stood cannonless at six thousand banked while the
  // floor rules below never fired without a specific threat.
  // Count is the per-base total; production dedups standing guns.
  private def baseCannonFloor(): Unit = {
    if ( ! With.self.isProtoss) return

    buildCannonsAtBases(BaseCannonFloor.wanted(With.self.minerals), PlaceLabels.DefendEntrance)
  }

  // Shown Mutalisks kill unguarded naturals: Forge plus two-to-five
  // DefendAir cannons at every base, scaled with the flock. Prerequisites
  // and repeat requests dedup in production; shown (not likely) fires it.
  private def cannonsVsMutalisks(): Unit = {
    if ( ! With.self.isProtoss) return
    if ( ! With.enemies.exists(_.isZerg)) return
    if ( ! enemyHasShown(Zerg.Mutalisk)) return

    buildCannonsAtBases(Maff.clamp(1 + enemies(Zerg.Mutalisk) / 3, 2, 5), PlaceLabels.DefendAir)
  }

  // Carrier wings recharge at home: eight interceptors earn a battery,
  // twenty earn a second. First ideally at a third mining base, else at
  // the main; the second takes the main when the third already holds one.
  // Prerequisites and repeat requests dedup in production.
  private def batteriesForCarriers(): Unit = {
    if ( ! With.self.isProtoss) return

    val want = CarrierBatteryDemand.wantBatteries(units(Protoss.Interceptor))
    if (want == 0) return

    val main = With.geography.ourMain
    val third = With.geography.ourMiningBases.find(b => ! b.isOurMain && ! b.isOurNatural)
    val spots = third.toSeq :+ main
    val have = With.units.ours.count(u => u.alive && Protoss.ShieldBattery(u) && u.base.exists(spots.contains))
    spots
      .find(spot => With.units.ours.count(u => u.alive && Protoss.ShieldBattery(u) && u.base.contains(spot)) == 0)
      .takeWhile(_ => have < want)
      .foreach(spot => buildDefensesAt(1, Protoss.ShieldBattery, Seq(PlaceLabels.DefendHall), Seq(spot)))
  }

  // Stalled-surge expansion (owner order): a strong Protoss army that
  // cannot break two Sunkens outgrows them instead of grinding into
  // them - past two hundred skim and fifteen warriors at or below 115
  // with two or three mining bases the line takes the next one and
  // holds the middle. One base at a time: a morphing hall stands the
  // rule down until it completes. Prerequisites and repeat requests
  // dedup in production.
  private def stallExpandVsZerg(): Unit = {
    if ( ! With.self.isProtoss) return
    if ( ! With.enemies.exists(_.isZerg)) return

    val morphing = With.units.ours.exists(u => u.alive && u.unitClass.isTownHall && ! u.complete)
    val mobileScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)
    val totalScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthTotal,
      With.battles.globalAttack.enemy.skimStrengthTotal)
    if (PvZStallExpand.shouldExpand(
      vsZerg = true,
      miningBases,
      With.battles.globalAttack.us.skimStrengthUnits,
      With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
      mobileScore,
      enemies(Zerg.SunkenColony),
      morphing) ||
      PvZStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases, totalScore, mobileScore, morphing)) {
      requireMiningBases(miningBases + 1)
    }
  }

  // Stalled-surge expansion vs Protoss (owner order): the mirror read of
  // the Zerg rule - a strong army that cannot break two Photon Cannons
  // outgrows them. Same verdict shape, separate bars: tuning the mirror
  // never moves Zerg.
  private def stallExpandVsProtoss(): Unit = {
    if ( ! With.self.isProtoss) return
    if ( ! With.enemies.exists(_.isProtoss)) return

    val morphing = With.units.ours.exists(u => u.alive && u.unitClass.isTownHall && ! u.complete)
    val mobileScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.battles.globalAttack.enemy.skimStrengthUnits)
    val totalScore = ArmyStrength.score(
      With.battles.globalAttack.us.skimStrengthTotal,
      With.battles.globalAttack.enemy.skimStrengthTotal)
    if (PvPStallExpand.shouldExpand(
      vsProtoss = true,
      miningBases,
      With.battles.globalAttack.us.skimStrengthUnits,
      With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
      mobileScore,
      enemies(Protoss.PhotonCannon),
      morphing) ||
      PvPStallExpand.expandBecauseArmyStrongButNotStrongEnoughToBreakDefences(miningBases, totalScore, mobileScore, morphing)) {
      requireMiningBases(miningBases + 1)
    }
  }

}
