package Gameplans.Eridan.PvZ

import Gameplans.Protoss.PvZ.policy.EarlyPressure
import Lifecycle.With
import Macro.Actions.{Compositor, MacroActions}
import Macro.Facts.UnitArchive
import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Missions.evaluation.DarkTemplarEffectiveness
import Utilities.?
import Utilities.UnitFilters.IsWarrior

/**
 * Gateway production policy: hold early Zergling pressure with Zealots,
 * then switch to Dragoons once the Zealot wall stands.
 *
 * Rule: always want 2 Zealots, plus one more per 4 scouted (visible) enemy
 * Zerglings, up to 6 Zealots; Dragoons only after the Zealot target is met
 * and the Cybernetics Core exists (Pump drops requests whose tech is
 * missing anyway, so an early Dragoon need is harmless).
 *
 * Not a Modal mode and not an Opening queue: call produce() from a
 * gameplan's buildArmy() and return early, replacing its own unit mix.
 * Selected by default in every PvZ1BaseReactive branch (see its addChoice);
 * see PvZ1BaseReactive.buildArmy for the wiring.
 */
object ZealotIntoGoon extends MacroActions {

  def zealotTarget: Int = Math.min(6, 2 + enemies(Zerg.Zergling) / 4)

  private val compositor = new Compositor

  /** Order gas and the Core once the line stands: Dragoons flow from the
   * first completion instead of waiting for the ten-warrior generic
   * floor. That wait plus uncapped banked pumping is how the column
   * floods to eighteen Zealots before the first Dragoon; teching at the
   * line puts the first Dragoon around a dozen hulls. */
  def shouldTechUp(zealots: Int, target: Int, hasCore: Boolean): Boolean =
    ! hasCore && zealots >= target

  /** Dragoon-only army bar, in army-units skim (owner order):
    * at or past this the blend drops Zealots entirely - unless
    * fewer than two stand, the minimum ling wall stays queued. */
  val dragoonOnlyArmyUnits: Double = 120.0

  /** Zealots still wanted (pure numbers for the suite). */
  def zealotsWanted(armyUnits: Double, zealots: Int): Boolean =
    armyUnits < dragoonOnlyArmyUnits || zealots < 2

  /** Live read for the gate above: our skim-units strength
    * against the standing zealot count. */
  private def zealotsStillWanted: Boolean =
    zealotsWanted(With.battles.globalAttack.us.skimStrengthUnits, units(Protoss.Zealot))

  def produce(): Unit = {
    compositor.reset()
    queueZealots()
    queueDragoons()
    if (shouldTechUp(units(Protoss.Zealot), zealotTarget, have(Protoss.CyberneticsCore))) {
      get(Protoss.Assimilator)
      get(Protoss.CyberneticsCore)
    }
    if (supplyUsed200 >= 85) {
      produceAdvanced()
    }
    compositor.produceAndPump()
    pumpBankedZealotsWhenAllowed()
    status(f"ZealotIntoGoon: want $zealotTarget zealots vs ${enemies(Zerg.Zergling)} lings")

    directPosture()
    ensureLurkerDetection()
    expandWhenAhead()
  }

  // The line first: Zealots until the count fits the Ling pack.
  // Dragoons always outrank Zealots (see queueDragoons), so the line
  // takes the smaller need; past 190 supply it stands down entirely.
  private def queueZealots(): Unit = {
    if (supplyCapped) return
    // Dragoon-only past the bar (owner order): at 120+ skim the
    // line queues no Zealots - dragoons only, unless fewer than
    // two blades stand.
    if ( ! zealotsStillWanted) return

    compositor.setNeed(Protoss.Zealot, 2.0)
    compositor.setGoal(Protoss.Zealot, zealotTarget)
  }

  // Dragoons once the line stands: Zealots at count, Core up, bank allows.
  // The top need, so production fills Dragoons before more Zealots.
  private def queueDragoons(): Unit = {
    if ( ! zealotLineStands && ! dragoonPressure(
      gas,
      upgradeStarted(Protoss.ZealotSpeed),
      upgradeStarted(Protoss.GroundDamage))) return
    if ( ! have(Protoss.CyberneticsCore)) return
    if ( ! Gameplans.Protoss.PvZ.policy.GasBank.allowsDragoon(units(Protoss.Dragoon), gas, With.units.ours.count(_.unitClass.isWarrior))) return

    compositor.setNeed(Protoss.Dragoon, 4.0)
    compositor.setGoal(Protoss.Dragoon, 6 + enemies(Zerg.Mutalisk) + enemies(Zerg.Hydralisk))
  }

  /** Dragoon pressure, in gas (owner order, Crona): banked gas with
    * Zealot legs or +1 done means the Zealot line is funded - queue
    * Dragoons even while the line still bleeds, instead of flooding
    * Zealots forever on a 500 bank with one Dragoon out. Pure numbers
    * and flags for the suite; researching counts as done (gas already
    * committed, mid-game either way). */
  val pressureGas: Int = 250

  def dragoonPressure(gas: Int, legsUp: Boolean, attackUp: Boolean): Boolean =
    gas >= pressureGas && (legsUp || attackUp)

  private def supplyCapped: Boolean =
    supplyUsed200 >= ZealotBank.maxSupply

  private def zealotLineStands: Boolean =
    units(Protoss.Zealot) >= zealotTarget

  // Banked minerals plus idle Gates means the line is starving, not the
  // bank: past the bank with two free Gates, queue Zealots uncapped.
  private def pumpBankedZealotsWhenAllowed(): Unit = {
    if (supplyCapped) return
    if ( ! zealotsStillWanted) return
    if ( ! ZealotBank.allowsExtraZealots(minerals, freeGateways)) return

    pump(Protoss.Zealot)
  }

  private def freeGateways: Int =
    With.units.ours.count(u => Protoss.Gateway(u) && u.complete && u.trainingQueue.isEmpty)

  private def expandWhenAhead(): Unit = {
    // Second base at 75 supply, but only from a commanding position
    // (owner order): the reactive veto owns the bar now - at or below
    // +15% global the line builds warriors, not bases. Planned
    // openers never read this gate.
    if (supplyUsed200 >= 75 && ! Macro.Actions.ExpandForbidden.forbidWeakReactive(
      With.frame / 24.0 / 60.0,
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits))) {
      requireMiningBases(2, "Ahead at 75 supply")
      status(f"ZealotIntoGoonExpand at strength ${armyStrength.toInt}")
    }
  }

  private def produceAdvanced(): Unit = {
    // Late-game mix, mirroring PvZ1BaseReactive.buildArmy: pump whatever
    // advanced tech the composition opened, so production keeps scaling
    // after the Zealot/Dragoon core is up. The tech buildings themselves
    // still follow composition (scouting decides Robo vs Archives vs
    // Stargate); without the tech these needs stay unfulfilled.
    if (have(Protoss.RoboticsSupportBay) && Gameplans.Protoss.PvZ.policy.ReaverGas.allowsReaver(units(Protoss.Reaver), gas)) {
      // PvZ deathball cap (owner order): at most two Reavers at once -
      // the policy sink vetoes the third, the goal never asks for it.
      compositor.setNeed(Protoss.Reaver, 3.0)
      compositor.setGoal(Protoss.Reaver, 2)
    }
    // A Shuttle for the ferry always queues; one only for Reavers waits on gas.
    if (canProduceShuttle() && have(Protoss.RoboticsSupportBay) && (With.blackboard.ferry() || Gameplans.Protoss.PvZ.policy.ReaverGas.allowsReaver(units(Protoss.Reaver), gas))) {
      compositor.setNeed(Protoss.Shuttle, 3.0)
      compositor.capGoal(Protoss.Shuttle, units(Protoss.Reaver) / 2)
    }
    if (have(Protoss.TemplarArchives)) {
      // High Templars only at 150+ supply, and four Dark Templars before
      // them (lifetime count), unless Mutalisks force faster Archons.
      if (supplyUsed200 >= 150 && (UnitArchive.producedTotal(Protoss.DarkTemplar) >= 4 || enemies(Zerg.Mutalisk) >= 5)) {
        compositor.setNeed(Protoss.HighTemplar, 2.0)
        compositor.setGoal(Protoss.HighTemplar, 4)
        pump(Protoss.HighTemplar)
      }
      if (DarkTemplarEffectiveness.allows(
        UnitArchive.producedTotal(Protoss.DarkTemplar),
        units(Protoss.DarkTemplar),
        gas)) {
        pump(Protoss.DarkTemplar, 4)
      }
    }
    val airThreat = enemies(Zerg.Mutalisk, Zerg.Scourge)
    if (have(Protoss.Stargate) && airThreat > 0) {
      compositor.setNeed(Protoss.Corsair, 3.0)
      compositor.setGoal(Protoss.Corsair, 2 * airThreat)
    }
    if ( ! enemyHydralisksLikely) {
      pump(Protoss.Scout)
    }
  }

  private def directPosture(): Unit = {
    // Constant early pressure; pull back only on evidence we'd lose.
    // attack() only votes yes, so set the blackboard directly: produce()
    // runs after the gameplan's own attack vote and the last write wins.
    // Broke without Dragoons falls back to defense, whatever earlier votes say.
    val tooWeakToFight = ! EarlyPressure.mayPush(unitsComplete(IsWarrior)) || confidenceAttacking11 < 0 ||
      Gameplans.Protoss.PvZ.policy.DefenseWithoutDragoons.shouldDefend(
        With.enemies.exists(_.isZerg),
        units(Protoss.Dragoon),
        units(Protoss.Zealot),
        With.battles.globalAttack.us.skimStrengthTotal,
        With.battles.globalAttack.enemy.skimStrengthTotal)
    With.blackboard.wantToAttack.set(! tooWeakToFight)
    With.blackboard.aggressionRatio.set(?(tooWeakToFight, 0.75, 1.5))
    status(tooWeakToFight, "ZealotIntoGoonRetreat")
  }

  private def ensureLurkerDetection(): Unit = {
    // Mirrors detectionVsLurker (which also runs): duplicate get()/pump()
    // requests are harmless - they all say "want N total", never "build N more".
    if (enemyHasShown(Zerg.Lurker, Zerg.LurkerEgg)) {
      get(Protoss.RoboticsFacility, Protoss.Observatory)
      pump(Protoss.Observer, 2)
      status("ZealotIntoGoonVsLurker")
    }
  }
}
